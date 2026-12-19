// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Reads the schema and the batch headers of Arrow IPC files and streams (buffers are never read). */
final class ArrowInspectionScanner implements InspectionScanner {
    private static final byte[] MAGIC = { 'A', 'R', 'R', 'O', 'W', '1' };
    private static final int TAIL_READ = 64 * 1024;
    private static final int MAX_DEPTH = 16;
    private static final String[] UNITS = { "s", "ms", "us", "ns" };

    private final int maxFooter = ColumnarSource.cnf("arrowMaxFooterBytes", 4 * 1024 * 1024, 1024, 64 * 1024 * 1024);
    private final int maxMessage = ColumnarSource.cnf("arrowMaxMessageBytes", 1024 * 1024, 1024, 64 * 1024 * 1024);
    private final int maxFields = ColumnarSource.cnf("arrowMaxFields", 10_000, 1, 1_000_000);
    private final int maxBatches = ColumnarSource.cnf("arrowMaxBatches", 1000, 0, 10_000_000);
    private final int maxStreamMessages = ColumnarSource.cnf("arrowMaxStreamMessages", 10_000, 1, 10_000_000);
    private final long maxFetched = ColumnarSource.cnf("arrowMaxFetchedBytes", 16L * 1024 * 1024, 65536,
            1024L * 1024 * 1024);
    private final int maxKeyValues = ColumnarSource.cnf("arrowMaxKeyValues", 100, 0, 10_000);

    /** Bounds-checked FlatBuffers reader on a window of an array. */
    static final class Fb {
        final byte[] b;
        final int s;
        final int end;

        Fb(final byte[] b, final int s, final int end) {
            this.b = b;
            this.s = s;
            this.end = end;
        }

        InvalidFormat bad() {
            return new InvalidFormat("Malformed Arrow metadata");
        }

        void check(final long pos, final long n) throws InvalidFormat {
            if (n < 0 || pos < s || pos > end - n) {
                throw bad();
            }
        }

        int u8(final long pos) throws InvalidFormat {
            check(pos, 1);
            return b[(int) pos] & 0xff;
        }

        int u16(final long pos) throws InvalidFormat {
            check(pos, 2);
            return b[(int) pos] & 0xff | (b[(int) pos + 1] & 0xff) << 8;
        }

        int i32(final long pos) throws InvalidFormat {
            check(pos, 4);
            final int p = (int) pos;
            return b[p] & 0xff | (b[p + 1] & 0xff) << 8 | (b[p + 2] & 0xff) << 16 | (b[p + 3] & 0xff) << 24;
        }

        long i64(final long pos) throws InvalidFormat {
            return Integer.toUnsignedLong(i32(pos)) | (long) i32(pos + 4) << 32;
        }

        /** Follows the unsigned offset stored at pos. */
        int indirect(final long pos) throws InvalidFormat {
            final long target = pos + Integer.toUnsignedLong(i32(pos));
            check(target, 0);
            return (int) target;
        }

        int root() throws InvalidFormat {
            return indirect(s);
        }

        /** Position of field i of the table, or -1 if absent. */
        int field(final int table, final int i) throws InvalidFormat {
            final long vt = (long) table - i32(table);
            check(vt, 4);
            final int vsize = u16(vt);
            check(vt, vsize);
            final int entry = 4 + 2 * i;
            if (entry + 2 > vsize) {
                return -1;
            }
            final int offset = u16(vt + entry);
            if (offset == 0) {
                return -1;
            }
            check((long) table + offset, 1);
            return table + offset;
        }

        int tableField(final int table, final int i) throws InvalidFormat {
            final int f = field(table, i);
            return f < 0 ? -1 : indirect(f);
        }

        long longField(final int table, final int i, final long def) throws InvalidFormat {
            final int f = field(table, i);
            return f < 0 ? def : i64(f);
        }

        int intField(final int table, final int i, final int def) throws InvalidFormat {
            final int f = field(table, i);
            return f < 0 ? def : i32(f);
        }

        int shortField(final int table, final int i, final int def) throws InvalidFormat {
            final int f = field(table, i);
            return f < 0 ? def : u16(f);
        }

        int byteField(final int table, final int i, final int def) throws InvalidFormat {
            final int f = field(table, i);
            return f < 0 ? def : u8(f);
        }

        /** Vector length of the field (0 if absent); start receives the first element. */
        int vector(final int table, final int i, final int elementSize) throws InvalidFormat {
            final int f = field(table, i);
            if (f < 0) {
                vectorStart = -1;
                return 0;
            }
            final int v = indirect(f);
            final long n = Integer.toUnsignedLong(i32(v));
            if (n > (end - (long) v - 4) / elementSize) {
                throw bad();
            }
            vectorStart = v + 4;
            return (int) n;
        }

        int vectorStart;

        String string(final int table, final int i, final int max) throws InvalidFormat {
            final int f = field(table, i);
            if (f < 0) {
                return null;
            }
            final int v = indirect(f);
            final long n = Integer.toUnsignedLong(i32(v));
            check(v + 4L, n);
            return ColumnarSource.text(b, v + 4, (int) Math.min(n, max * 4L), max);
        }
    }

    private record Message(Fb fb, int type, int header, long bodyLength) {
    }

    private static Message message(final byte[] data, final int start, final int end) throws IOException {
        final var fb = new Fb(data, start, end);
        final int root = fb.root();
        final int type = fb.byteField(root, 1, 0);
        final int header = fb.tableField(root, 2);
        final long body = fb.longField(root, 3, 0);
        if (body < 0) {
            throw fb.bad();
        }
        return new Message(fb, type, header, body);
    }

    private static final class Counts {
        long batches;
        long dictionaries;
        long rows;
        String compression;
        boolean rowsApproximate;
    }

    @Override
    public void scan(final InputStream input, final Consumer consumer) throws IOException {
        try {
            scan0(input, consumer);
        } catch (final ArithmeticException | IndexOutOfBoundsException | NegativeArraySizeException invalid) {
            throw new InvalidFormat("Malformed file structure");
        }
    }

    private void scan0(final InputStream input, final Consumer consumer) throws IOException {
        final var source = ColumnarSource.of(input);
        final long length = source.length();
        if (length < 16) {
            throw new UnsupportedFormat("Not an Arrow IPC file");
        }
        final byte[] head = source.read(0, 8);
        boolean file = true;
        for (int i = 0; i < MAGIC.length; i++) {
            file &= head[i] == MAGIC[i];
        }
        final boolean stream = (head[0] & 0xff) == 0xff && (head[1] & 0xff) == 0xff && (head[2] & 0xff) == 0xff
                && (head[3] & 0xff) == 0xff;
        if (!file && !stream) {
            throw new UnsupportedFormat("Not an Arrow IPC file");
        }
        boolean footerPresent = false;
        byte[] tail = null;
        int tailLength = 0;
        if (file) {
            tailLength = (int) Math.min(length, TAIL_READ);
            tail = source.read(length - tailLength, tailLength);
            footerPresent = tailLength >= 10;
            for (int i = 0; i < MAGIC.length && footerPresent; i++) {
                footerPresent = tail[tailLength - 6 + i] == MAGIC[i];
            }
        }
        final Map<String, Object> metadata = new LinkedHashMap<>();
        final var ctx = new Context();
        final var counts = new Counts();
        String problem = null;
        if (file && footerPresent) {
            metadata.put("format", "arrow");
            metadata.put("container", "file");
            problem = scanFile(source, tail, tailLength, metadata, ctx, counts);
        } else {
            metadata.put("format", "arrow");
            metadata.put("container", file ? "file without footer" : "stream");
            problem = scanStream(source, file ? 8 : 0, metadata, ctx, counts);
            if (file && problem == null) {
                problem = "Arrow footer is missing";
            }
        }
        metadata.put("fileBytes", length);
        metadata.put("recordBatches", counts.batches);
        metadata.put("dictionaryBatches", counts.dictionaries);
        metadata.put("rows", counts.rows);
        if (counts.rowsApproximate || problem != null && counts.batches > 0) {
            metadata.put("rowsApproximate", true);
        }
        if (counts.compression != null) {
            metadata.put("compression", counts.compression);
        }
        metadata.put("fetchedBytes", source.fetched());
        metadata.put("scope", "schema and message headers only; buffers are not read");
        final var fields = new ArrayList<Map<String, Object>>();
        final var observations = new ArrayList<Observation>();
        final String status = problem == null && !ctx.truncated && !counts.rowsApproximate ? "supported" : "unknown";
        int index = 0;
        for (final var f : ctx.top) {
            index++;
            final Map<String, Object> field = new LinkedHashMap<>();
            field.put("index", index);
            field.put("metadata", f);
            fields.add(field);
            observations.add(new Observation(
                    Map.of("format", "arrow", "kind", "column", "type", String.valueOf(f.get("kind"))), status));
        }
        if (observations.isEmpty()) {
            observations.add(new Observation(Map.of("format", "arrow", "kind", "file"), status));
        }
        final Map<String, Object> record = new LinkedHashMap<>();
        record.put("metadata", metadata);
        record.put("fields", fields);
        consumer.accept(record, observations);
        if (problem != null) {
            throw new Partial(problem);
        }
        if (ctx.truncated) {
            throw new Partial("Arrow schema exceeds inspection field limit");
        }
        if (counts.rowsApproximate) {
            throw new Partial("Arrow row count limited to the first record batches");
        }
    }

    private static final class Context {
        final List<Map<String, Object>> top = new ArrayList<>();
        int fields;
        boolean truncated;
    }

    /** Returns a problem text (partial result) or null. */
    private String scanFile(final ColumnarSource source, final byte[] tail, final int tailLength,
            final Map<String, Object> metadata, final Context ctx, final Counts counts) throws IOException {
        final long length = source.length();
        final long footerLength = Integer
                .toUnsignedLong(tail[tailLength - 10] & 0xff | (tail[tailLength - 9] & 0xff) << 8
                        | (tail[tailLength - 8] & 0xff) << 16 | (tail[tailLength - 7] & 0xff) << 24);
        if (footerLength < 8 || footerLength > length - 16 - 10) {
            throw new InvalidFormat("Invalid Arrow footer length");
        }
        metadata.put("footerBytes", footerLength);
        if (footerLength > maxFooter) {
            return "Arrow footer exceeds inspection limit";
        }
        final byte[] data;
        final int start;
        if (footerLength + 10 <= tailLength) {
            data = tail;
            start = (int) (tailLength - 10 - footerLength);
        } else {
            data = source.read(length - 10 - footerLength, (int) footerLength);
            start = 0;
        }
        final long footerStart = length - 10 - footerLength;
        final var fb = new Fb(data, start, start + (int) footerLength);
        final int root = fb.root();
        final int version = fb.shortField(root, 0, 0);
        metadata.put("version", "V" + (version + 1));
        final int schema = fb.tableField(root, 1);
        if (schema < 0) {
            throw new InvalidFormat("Arrow footer has no schema");
        }
        schema(fb, schema, metadata, ctx);
        final int dictionaries = fb.vector(root, 2, 24);
        counts.dictionaries = dictionaries;
        final int batches = fb.vector(root, 3, 24);
        counts.batches = batches;
        final int blockStart = fb.vectorStart;
        keyValues(fb, root, 4, metadata, "footerMetadata");
        long fetchedLimit = maxFetched;
        final int limit = Math.min(batches, maxBatches);
        for (int i = 0; i < limit; i++) {
            if (source.fetched() > fetchedLimit) {
                counts.rowsApproximate = true;
                break;
            }
            final int at = blockStart + 24 * i;
            final long offset = fb.i64(at);
            final int metaLength = fb.i32(at + 8);
            final long bodyLength = fb.i64(at + 16);
            if (offset < 8 || metaLength < 8 || metaLength > maxMessage || bodyLength < 0
                    || Math.addExact(Math.addExact(offset, metaLength), bodyLength) < 0
                    || Math.addExact(Math.addExact(offset, metaLength), bodyLength) > footerStart) {
                throw new InvalidFormat("Invalid Arrow record batch block");
            }
            final byte[] block = source.read(offset, metaLength);
            readBatch(block, counts);
        }
        if (limit < batches) {
            counts.rowsApproximate = true;
        }
        return null;
    }

    private void readBatch(final byte[] block, final Counts counts) throws IOException {
        int pos = 0;
        int size = intAt(block, 0);
        if (size == -1) {
            size = intAt(block, 4);
            pos = 8;
        } else {
            pos = 4;
        }
        if (size <= 0 || size > block.length - pos) {
            throw new InvalidFormat("Invalid Arrow message size");
        }
        final var m = message(block, pos, pos + size);
        if (m.type == 3 && m.header >= 0) {
            batch(m, counts);
        } else {
            throw new InvalidFormat("Arrow block is not a record batch");
        }
    }

    private void batch(final Message m, final Counts counts) throws IOException {
        final long rows = m.fb.longField(m.header, 0, 0);
        if (rows < 0) {
            throw m.fb.bad();
        }
        counts.rows = Math.addExact(counts.rows, rows);
        final int compression = m.fb.tableField(m.header, 3);
        if (compression >= 0 && counts.compression == null) {
            final int codec = m.fb.byteField(compression, 0, 0);
            counts.compression = codec == 0 ? "LZ4_FRAME" : codec == 1 ? "ZSTD" : "UNKNOWN(" + codec + ")";
        }
    }

    private static int intAt(final byte[] b, final int pos) throws InvalidFormat {
        if (pos < 0 || pos > b.length - 4) {
            throw new InvalidFormat("Truncated Arrow message");
        }
        return b[pos] & 0xff | (b[pos + 1] & 0xff) << 8 | (b[pos + 2] & 0xff) << 16 | (b[pos + 3] & 0xff) << 24;
    }

    private String scanStream(final ColumnarSource source, final long startAt, final Map<String, Object> metadata,
            final Context ctx, final Counts counts) throws IOException {
        final long length = source.length();
        long pos = startAt;
        boolean schemaSeen = false;
        int messages = 0;
        counts.batches = 0;
        while (pos < length) {
            if (messages >= maxStreamMessages) {
                counts.rowsApproximate = true;
                return "Arrow stream message limit reached";
            }
            if (source.fetched() > maxFetched) {
                counts.rowsApproximate = true;
                return "Arrow inspection read limit reached";
            }
            final int want = (int) Math.min(4096, length - pos);
            if (want < 8) {
                return "Arrow stream ends inside a message";
            }
            byte[] chunk = source.read(pos, want);
            if (intAt(chunk, 0) != -1) {
                if (schemaSeen) {
                    return "Arrow stream has trailing data that is not a message";
                }
                throw new InvalidFormat("Invalid Arrow stream continuation marker");
            }
            final int size = intAt(chunk, 4);
            if (size == 0) {
                break; // end of stream
            }
            if (size < 0 || size > maxMessage) {
                if (!schemaSeen) {
                    throw new InvalidFormat("Invalid Arrow message size");
                }
                return "Arrow message exceeds inspection limit";
            }
            if (8L + size > length - pos) {
                return "Arrow stream ends inside a message";
            }
            if (8 + size > chunk.length) {
                chunk = source.read(pos, 8 + size);
            }
            final var m = message(chunk, 8, 8 + size);
            if (!schemaSeen) {
                if (m.type != 1 || m.header < 0) {
                    throw new InvalidFormat("Arrow stream does not start with a schema");
                }
                schema(m.fb, m.header, metadata, ctx);
                schemaSeen = true;
            } else if (m.type == 3 && m.header >= 0) {
                counts.batches++;
                batch(m, counts);
            } else if (m.type == 2 && m.header >= 0) {
                counts.dictionaries++;
            }
            messages++;
            final long next = pos + 8 + size + m.bodyLength;
            if (m.bodyLength > length || next > length) {
                return "Arrow stream ends inside a message body";
            }
            pos = next;
        }
        if (!schemaSeen) {
            throw new InvalidFormat("Arrow stream has no schema");
        }
        return null;
    }

    private void keyValues(final Fb fb, final int table, final int index, final Map<String, Object> metadata,
            final String name) throws IOException {
        final int n = fb.vector(table, index, 4);
        final int start = fb.vectorStart;
        final var list = new ArrayList<Map<String, Object>>();
        for (int i = 0; i < n && list.size() < maxKeyValues; i++) {
            final int kv = fb.indirect(start + 4L * i);
            final Map<String, Object> m = new LinkedHashMap<>();
            m.put("key", fb.string(kv, 0, 200));
            m.put("value", fb.string(kv, 1, 200));
            list.add(m);
            if ("pandas".equals(m.get("key"))) {
                metadata.put("pandasMetadata", true);
            }
        }
        if (!list.isEmpty()) {
            metadata.put(name, list);
            if (n > list.size()) {
                metadata.put(name + "Omitted", n - list.size());
            }
        }
    }

    private void schema(final Fb fb, final int schema, final Map<String, Object> metadata, final Context ctx)
            throws IOException {
        metadata.put("endianness", fb.shortField(schema, 0, 0) == 0 ? "little" : "big");
        final int n = fb.vector(schema, 1, 4);
        final int start = fb.vectorStart;
        for (int i = 0; i < n; i++) {
            if (ctx.fields >= maxFields) {
                ctx.truncated = true;
                break;
            }
            ctx.top.add(field(fb, fb.indirect(start + 4L * i), 0, ctx));
        }
        metadata.put("fieldCount", n);
        keyValues(fb, schema, 2, metadata, "schemaMetadata");
    }

    private Map<String, Object> field(final Fb fb, final int table, final int depth, final Context ctx)
            throws IOException {
        ctx.fields++;
        final Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", fb.string(table, 0, 256));
        m.put("nullable", fb.byteField(table, 1, 0) != 0);
        final int typeType = fb.byteField(table, 2, 0);
        final int type = fb.tableField(table, 3);
        final String[] label = type(fb, typeType, type);
        m.put("kind", label[0]);
        m.put("type", label[1]);
        final int dictionary = fb.tableField(table, 4);
        if (dictionary >= 0) {
            final Map<String, Object> d = new LinkedHashMap<>();
            d.put("id", fb.longField(dictionary, 0, 0));
            final int index = fb.tableField(dictionary, 1);
            d.put("indexType", index >= 0 ? type(fb, 2, index)[1] : "int32");
            d.put("ordered", fb.byteField(dictionary, 2, 0) != 0);
            m.put("dictionary", d);
        }
        final int children = fb.vector(table, 5, 4);
        final int start = fb.vectorStart;
        if (children > 0) {
            if (depth + 1 >= MAX_DEPTH) {
                ctx.truncated = true;
                m.put("childrenOmitted", children);
            } else {
                final var list = new ArrayList<Map<String, Object>>();
                for (int i = 0; i < children; i++) {
                    if (ctx.fields >= maxFields) {
                        ctx.truncated = true;
                        break;
                    }
                    list.add(field(fb, fb.indirect(start + 4L * i), depth + 1, ctx));
                }
                m.put("children", list);
            }
        }
        final int meta = fb.vector(table, 6, 4);
        final int mstart = fb.vectorStart;
        if (meta > 0) {
            final var list = new ArrayList<Map<String, Object>>();
            for (int i = 0; i < meta && i < 10; i++) {
                final int kv = fb.indirect(mstart + 4L * i);
                final Map<String, Object> e = new LinkedHashMap<>();
                e.put("key", fb.string(kv, 0, 100));
                e.put("value", fb.string(kv, 1, 200));
                list.add(e);
            }
            m.put("metadata", list);
        }
        return m;
    }

    /** Returns {base kind, full label}. */
    private String[] type(final Fb fb, final int t, final int table) throws IOException {
        final boolean has = table >= 0;
        switch (t) {
        case 1:
            return new String[] { "null", "null" };
        case 2: {
            final int bits = has ? fb.intField(table, 0, 0) : 0;
            final boolean signed = has && fb.byteField(table, 1, 0) != 0;
            final String s = (signed ? "int" : "uint") + bits;
            return new String[] { s, s };
        }
        case 3: {
            final int p = has ? fb.shortField(table, 0, 0) : 0;
            final String s = p == 0 ? "float16" : p == 1 ? "float32" : p == 2 ? "float64" : "float?";
            return new String[] { s, s };
        }
        case 4:
            return new String[] { "binary", "binary" };
        case 5:
            return new String[] { "utf8", "utf8" };
        case 6:
            return new String[] { "bool", "bool" };
        case 7: {
            final int p = has ? fb.intField(table, 0, 0) : 0;
            final int sc = has ? fb.intField(table, 1, 0) : 0;
            final int w = has ? fb.intField(table, 2, 128) : 128;
            return new String[] { "decimal", "decimal" + w + "(" + p + "," + sc + ")" };
        }
        case 8: {
            final int u = has ? fb.shortField(table, 0, 1) : 1;
            return new String[] { "date", u == 0 ? "date32[day]" : "date64[ms]" };
        }
        case 9: {
            final int u = has ? fb.shortField(table, 0, 1) : 1;
            final int w = has ? fb.intField(table, 1, 32) : 32;
            return new String[] { "time", "time" + w + "[" + unit(u) + "]" };
        }
        case 10: {
            final int u = has ? fb.shortField(table, 0, 0) : 0;
            final String tz = has ? fb.string(table, 1, 64) : null;
            return new String[] { "timestamp", "timestamp[" + unit(u) + (tz != null ? ", " + tz : "") + "]" };
        }
        case 11: {
            final int u = has ? fb.shortField(table, 0, 0) : 0;
            return new String[] { "interval", "interval["
                    + (u == 0 ? "year_month" : u == 1 ? "day_time" : u == 2 ? "month_day_nano" : "?") + "]" };
        }
        case 12:
            return new String[] { "list", "list" };
        case 13:
            return new String[] { "struct", "struct" };
        case 14: {
            final int mode = has ? fb.shortField(table, 0, 0) : 0;
            return new String[] { "union", mode == 0 ? "sparse_union" : "dense_union" };
        }
        case 15: {
            final int w = has ? fb.intField(table, 0, 0) : 0;
            return new String[] { "fixed_size_binary", "fixed_size_binary[" + w + "]" };
        }
        case 16: {
            final int w = has ? fb.intField(table, 0, 0) : 0;
            return new String[] { "fixed_size_list", "fixed_size_list[" + w + "]" };
        }
        case 17:
            return new String[] { "map", "map" };
        case 18: {
            final int u = has ? fb.shortField(table, 0, 1) : 1;
            return new String[] { "duration", "duration[" + unit(u) + "]" };
        }
        case 19:
            return new String[] { "large_binary", "large_binary" };
        case 20:
            return new String[] { "large_utf8", "large_utf8" };
        case 21:
            return new String[] { "large_list", "large_list" };
        case 22:
            return new String[] { "run_end_encoded", "run_end_encoded" };
        case 23:
            return new String[] { "binary_view", "binary_view" };
        case 24:
            return new String[] { "utf8_view", "utf8_view" };
        case 25:
            return new String[] { "list_view", "list_view" };
        case 26:
            return new String[] { "large_list_view", "large_list_view" };
        default:
            return new String[] { "unknown", "unknown(" + t + ")" };
        }
    }

    private static String unit(final int u) {
        return u >= 0 && u < UNITS.length ? UNITS[u] : "?";
    }
}
