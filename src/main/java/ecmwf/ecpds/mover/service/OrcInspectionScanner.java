// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/** Reads the PostScript and Footer of Apache ORC files (never a stripe) with a minimal protobuf reader. */
final class OrcInspectionScanner implements InspectionScanner {
    private static final String[] KINDS = { "BOOLEAN", "BYTE", "SHORT", "INT", "LONG", "FLOAT", "DOUBLE", "STRING",
            "BINARY", "TIMESTAMP", "LIST", "MAP", "STRUCT", "UNION", "DECIMAL", "DATE", "VARCHAR", "CHAR",
            "TIMESTAMP_INSTANT" };
    private static final String[] COMPRESSIONS = { "NONE", "ZLIB", "SNAPPY", "LZO", "LZ4", "ZSTD" };
    private static final String[] WRITERS = { "ORC_JAVA", "ORC_CPP", "PRESTO", "SCRITCHLEY_GO", "TRINO" };
    private static final int TAIL_READ = 64 * 1024;
    private static final int MAX_DEPTH = 32;
    private static final int TEXT = 200;

    private final int maxFooter = ColumnarSource.cnf("orcMaxFooterBytes", 4 * 1024 * 1024, 1024, 64 * 1024 * 1024);
    private final int maxTypes = ColumnarSource.cnf("orcMaxColumns", 20_000, 1, 200_000);
    private final int maxStripes = ColumnarSource.cnf("orcMaxStripeDetails", 100, 0, 100_000);
    private final int maxKeyValues = ColumnarSource.cnf("orcMaxKeyValues", 100, 0, 10_000);

    private static String name(final String[] names, final long value) {
        return value >= 0 && value < names.length ? names[(int) value] : "UNKNOWN(" + value + ")";
    }

    /** Protobuf reader on a bounded window of an array. */
    static final class Proto {
        final byte[] b;
        int p;
        final int end;
        int field;
        int wire;
        long value;
        int start;
        int length;

        Proto(final byte[] b, final int start, final int end) {
            this.b = b;
            this.p = start;
            this.end = end;
        }

        InvalidFormat bad() {
            return new InvalidFormat("Malformed ORC metadata");
        }

        long varint() throws InvalidFormat {
            long result = 0;
            for (int shift = 0; shift < 70; shift += 7) {
                if (p >= end) {
                    throw bad();
                }
                final int v = b[p++] & 0xff;
                if (shift < 64) {
                    result |= (long) (v & 0x7f) << shift;
                }
                if ((v & 0x80) == 0) {
                    return result;
                }
            }
            throw bad();
        }

        /** Reads the next tag; value holds varint/fixed values, start/length the delimited ones. */
        boolean next() throws InvalidFormat {
            if (p >= end) {
                return false;
            }
            final long tag = varint();
            field = (int) (tag >>> 3);
            wire = (int) (tag & 7);
            if (field <= 0 || tag >>> 3 > Integer.MAX_VALUE) {
                throw bad();
            }
            switch (wire) {
            case 0 -> value = varint();
            case 1 -> {
                if (end - p < 8) {
                    throw bad();
                }
                value = ByteBuffer.wrap(b, p, 8).order(ByteOrder.LITTLE_ENDIAN).getLong();
                p += 8;
            }
            case 5 -> {
                if (end - p < 4) {
                    throw bad();
                }
                value = Integer.toUnsignedLong(ByteBuffer.wrap(b, p, 4).order(ByteOrder.LITTLE_ENDIAN).getInt());
                p += 4;
            }
            case 2 -> {
                final long len = varint();
                if (len < 0 || len > end - p) {
                    throw bad();
                }
                start = p;
                length = (int) len;
                p += length;
            }
            default -> throw bad();
            }
            return true;
        }

        Proto sub() {
            return new Proto(b, start, start + length);
        }

        String text(final int max) {
            return ColumnarSource.text(b, start, Math.min(length, max * 4), max);
        }

        static long zigzag(final long v) {
            return v >>> 1 ^ -(v & 1);
        }

        double dbl() {
            return Double.longBitsToDouble(value);
        }

        /** Adds the value(s) of a repeated unsigned field, packed or not. */
        void addTo(final List<Long> target, final int cap) throws InvalidFormat {
            if (wire == 0) {
                if (target.size() < cap) {
                    target.add(value);
                }
            } else if (wire == 2) {
                final var packed = sub();
                while (packed.p < packed.end) {
                    final long v = packed.varint();
                    if (target.size() < cap) {
                        target.add(v);
                    }
                }
            }
        }
    }

    private static final class Type {
        int kind = -1;
        final List<Long> subtypes = new ArrayList<>();
        final List<String> names = new ArrayList<>();
        long maxLength = -1;
        long precision = -1;
        long scale = -1;
        String path = "";
        int depth;
        boolean reached;
        Map<String, Object> stats;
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
        if (length < 5) {
            throw new UnsupportedFormat("Not an ORC file");
        }
        final int tailLength = (int) Math.min(length, TAIL_READ);
        final byte[] tail = source.read(length - tailLength, tailLength);
        final int psLength = tail[tailLength - 1] & 0xff;
        if (psLength == 0 || psLength + 1 > tailLength) {
            throw new UnsupportedFormat("Not an ORC file");
        }
        final int psStart = tailLength - 1 - psLength;
        long footerLength = -1;
        long metadataLength = -1;
        int compression = 0;
        long blockSize = 262144;
        final var version = new ArrayList<Long>();
        long writerVersion = -1;
        String magic = null;
        final var ps = new Proto(tail, psStart, tailLength - 1);
        try {
            while (ps.next()) {
                switch (ps.field) {
                case 1 -> footerLength = ps.value;
                case 2 -> compression = (int) Math.min(ps.value, 1000);
                case 3 -> blockSize = ps.value;
                case 4 -> ps.addTo(version, 8);
                case 5 -> metadataLength = ps.value;
                case 6 -> writerVersion = ps.value;
                case 8000 -> {
                    if (ps.wire == 2) {
                        magic = ps.text(8);
                    }
                }
                default -> {
                }
                }
            }
        } catch (final InvalidFormat notOrc) {
            throw new UnsupportedFormat("Not an ORC file");
        }
        if (!"ORC".equals(magic)) {
            throw new UnsupportedFormat("Not an ORC file");
        }
        final byte[] head = tailLength == length ? tail : source.read(0, 3);
        if (head[0] != 'O' || head[1] != 'R' || head[2] != 'C') {
            throw new UnsupportedFormat("Not an ORC file");
        }
        if (footerLength < 0 || footerLength > length - 1 - psLength - 3) {
            throw new InvalidFormat("Invalid ORC footer length");
        }
        final Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("format", "orc");
        metadata.put("fileBytes", length);
        metadata.put("compression", name(COMPRESSIONS, compression));
        if (compression != 0) {
            metadata.put("compressionBlockSize", blockSize);
        }
        metadata.put("version", version.stream().map(String::valueOf).reduce((a, b) -> a + "." + b).orElse(null));
        if (writerVersion >= 0) {
            metadata.put("writerVersion", writerVersion);
        }
        metadata.put("footerBytes", footerLength);
        if (metadataLength >= 0) {
            metadata.put("stripeStatisticsBytes", metadataLength);
        }
        if (compression > 1 || footerLength > maxFooter) {
            metadata.put("numberOfRows", null);
            metadata.put("scope", compression > 1 ? "footer compression is not supported; footer not decoded"
                    : "footer exceeds the inspection limit; not decoded");
            final Map<String, Object> record = new LinkedHashMap<>();
            record.put("metadata", metadata);
            record.put("fields", List.of());
            consumer.accept(record, List.of(new Observation(Map.of("format", "orc", "kind", "file"), "unknown")));
            throw new Partial(
                    compression > 1 ? "ORC footer compression not supported" : "ORC footer exceeds inspection limit");
        }
        final int fl = (int) footerLength;
        final byte[] raw;
        final int rawStart;
        if (fl + 1 + psLength <= tailLength) {
            raw = tail;
            rawStart = psStart - fl;
        } else {
            raw = source.read(length - 1 - psLength - fl, fl);
            rawStart = 0;
        }
        final byte[] footer;
        final int footerStart;
        final int footerEnd;
        if (compression == 0) {
            footer = raw;
            footerStart = rawStart;
            footerEnd = rawStart + fl;
        } else {
            footer = decompress(raw, rawStart, fl, blockSize);
            footerStart = 0;
            footerEnd = footer.length;
        }
        decode(new Proto(footer, footerStart, footerEnd), metadata, source, consumer);
    }

    /** ORC chunked stream (3-byte headers) with raw deflate chunks; the output is capped. */
    private byte[] decompress(final byte[] data, final int offset, final int length, final long blockSize)
            throws IOException {
        final var out = new ByteArrayOutputStream(Math.min(length * 3, 65536));
        final long chunkMax = blockSize > 0 && blockSize <= maxFooter ? blockSize : maxFooter;
        final byte[] buffer = new byte[8192];
        int p = offset;
        final int end = offset + length;
        final var inflater = new Inflater(true);
        try {
            while (p < end) {
                if (end - p < 3) {
                    throw new InvalidFormat("Malformed ORC compressed footer");
                }
                final int header = data[p] & 0xff | (data[p + 1] & 0xff) << 8 | (data[p + 2] & 0xff) << 16;
                p += 3;
                final int size = header >>> 1;
                if (size > end - p) {
                    throw new InvalidFormat("Malformed ORC compressed footer");
                }
                if ((header & 1) != 0) {
                    if (size > chunkMax || out.size() + size > maxFooter) {
                        throw new Partial("ORC footer exceeds inspection limit");
                    }
                    out.write(data, p, size);
                } else {
                    inflater.reset();
                    inflater.setInput(data, p, size);
                    long chunkOut = 0;
                    while (!inflater.finished()) {
                        final int n = inflater.inflate(buffer);
                        if (n == 0) {
                            if (inflater.needsInput() || inflater.needsDictionary()) {
                                throw new InvalidFormat("Malformed ORC compressed footer");
                            }
                            continue;
                        }
                        chunkOut += n;
                        if (chunkOut > chunkMax || out.size() + n > maxFooter) {
                            throw new Partial("ORC footer exceeds inspection limit");
                        }
                        out.write(buffer, 0, n);
                    }
                }
                p += size;
            }
        } catch (final DataFormatException invalid) {
            throw new InvalidFormat("Malformed ORC compressed footer");
        } finally {
            inflater.end();
        }
        return out.toByteArray();
    }

    private void decode(final Proto f, final Map<String, Object> metadata, final ColumnarSource source,
            final Consumer consumer) throws IOException {
        long headerLength = -1;
        long contentLength = -1;
        long rows = -1;
        long stride = -1;
        long writer = -1;
        String software = null;
        long stripeCount = 0;
        long stripeRows = 0;
        long typeCount = 0;
        long statCount = 0;
        long keyValueCount = 0;
        boolean truncated = false;
        final var stripes = new ArrayList<Map<String, Object>>();
        final var types = new ArrayList<Type>();
        final var keyValues = new ArrayList<Map<String, Object>>();
        final var stats = new ArrayList<Map<String, Object>>();
        while (f.next()) {
            switch (f.field) {
            case 1 -> headerLength = f.value;
            case 2 -> contentLength = f.value;
            case 3 -> {
                if (f.wire != 2) {
                    break;
                }
                final var s = stripe(f.sub());
                stripeCount++;
                stripeRows += ((Number) s.get("numberOfRows")).longValue();
                if (stripes.size() < maxStripes) {
                    stripes.add(s);
                }
            }
            case 4 -> {
                if (f.wire != 2) {
                    break;
                }
                typeCount++;
                if (types.size() < maxTypes) {
                    types.add(type(f.sub()));
                } else {
                    truncated = true;
                }
            }
            case 5 -> {
                if (f.wire != 2) {
                    break;
                }
                keyValueCount++;
                if (keyValues.size() < maxKeyValues) {
                    keyValues.add(keyValue(f.sub()));
                }
            }
            case 6 -> rows = f.value;
            case 7 -> {
                if (f.wire != 2) {
                    break;
                }
                statCount++;
                if (stats.size() < maxTypes) {
                    stats.add(statistics(f.sub()));
                }
            }
            case 8 -> stride = f.value;
            case 9 -> writer = f.value;
            case 12 -> {
                if (f.wire == 2) {
                    software = f.text(TEXT);
                }
            }
            default -> {
            }
            }
        }
        for (int i = 0; i < types.size() && i < stats.size(); i++) {
            types.get(i).stats = stats.get(i);
        }
        metadata.put("headerBytes", headerLength);
        metadata.put("contentBytes", contentLength);
        metadata.put("numberOfRows", rows);
        metadata.put("stripeCount", stripeCount);
        metadata.put("stripeRowsTotal", stripeRows);
        metadata.put("rowIndexStride", stride);
        if (writer >= 0) {
            metadata.put("writer", name(WRITERS, writer));
        }
        if (software != null) {
            metadata.put("softwareVersion", software);
        }
        metadata.put("stripes", stripes);
        if (stripeCount > stripes.size()) {
            metadata.put("stripesOmitted", stripeCount - stripes.size());
        }
        metadata.put("userMetadata", keyValues);
        if (keyValueCount > keyValues.size()) {
            metadata.put("userMetadataOmitted", keyValueCount - keyValues.size());
        }
        final var leaves = tree(types);
        metadata.put("typeCount", typeCount);
        metadata.put("columnCount", leaves.size());
        final var schema = new ArrayList<Map<String, Object>>();
        for (int i = 0; i < types.size(); i++) {
            final var t = types.get(i);
            if (!t.reached) {
                continue;
            }
            final Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", i);
            m.put("path", t.path);
            m.put("kind", name(KINDS, t.kind));
            if (!t.subtypes.isEmpty()) {
                m.put("numChildren", t.subtypes.size());
            }
            schema.add(m);
        }
        metadata.put("schema", schema);
        metadata.put("fetchedBytes", source.fetched());
        metadata.put("scope", "footer metadata only; stripes are not read");

        final var fields = new ArrayList<Map<String, Object>>();
        final var observations = new ArrayList<Observation>();
        int index = 0;
        for (final int id : leaves) {
            final var t = types.get(id);
            index++;
            final Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", id);
            m.put("path", t.path);
            m.put("type", name(KINDS, t.kind));
            if (t.maxLength >= 0 && (t.kind == 16 || t.kind == 17)) {
                m.put("maxLength", t.maxLength);
            }
            if (t.kind == 14) {
                m.put("precision", t.precision);
                m.put("scale", t.scale);
            }
            if (t.stats != null) {
                m.putAll(t.stats);
            }
            final Map<String, Object> field = new LinkedHashMap<>();
            field.put("index", index);
            field.put("metadata", m);
            fields.add(field);
            observations.add(new Observation(Map.of("format", "orc", "kind", "column", "type", name(KINDS, t.kind)),
                    truncated ? "unknown" : "supported"));
        }
        if (observations.isEmpty()) {
            observations
                    .add(new Observation(Map.of("format", "orc", "kind", "file"), truncated ? "unknown" : "supported"));
        }
        final Map<String, Object> record = new LinkedHashMap<>();
        record.put("metadata", metadata);
        record.put("fields", fields);
        consumer.accept(record, observations);
        if (truncated) {
            throw new Partial("ORC schema exceeds inspection column limit");
        }
        if (statCount < 0) {
            throw new Partial("ORC statistics unavailable");
        }
    }

    /** Assigns the dotted paths from the root (iteratively, each type once) and returns the primitive types. */
    private List<Integer> tree(final List<Type> types) {
        final var leaves = new ArrayList<Integer>();
        if (types.isEmpty()) {
            return leaves;
        }
        final var seen = new BitSet(types.size());
        final var stack = new ArrayList<Integer>();
        stack.add(0);
        seen.set(0);
        types.get(0).reached = true;
        while (!stack.isEmpty()) {
            final int id = stack.remove(stack.size() - 1);
            final var t = types.get(id);
            if (t.subtypes.isEmpty() || t.depth >= MAX_DEPTH) {
                if (t.subtypes.isEmpty() && id != 0) {
                    leaves.add(id);
                }
                continue;
            }
            for (int i = t.subtypes.size() - 1; i >= 0; i--) {
                final long childId = t.subtypes.get(i);
                if (childId <= 0 || childId >= types.size() || seen.get((int) childId)) {
                    continue;
                }
                seen.set((int) childId);
                final var child = types.get((int) childId);
                child.reached = true;
                child.depth = t.depth + 1;
                final String part = t.kind == 12 && i < t.names.size() ? t.names.get(i)
                        : t.kind == 10 ? "_elem" : t.kind == 11 ? i == 0 ? "_key" : "_value" : "_u" + i;
                child.path = t.path.isEmpty() ? part : t.path + "." + part;
                if (child.path.length() > 4096) {
                    child.path = ColumnarSource.clip(child.path, 4096);
                }
                stack.add((int) childId);
            }
        }
        leaves.sort(null);
        return leaves;
    }

    private Map<String, Object> stripe(final Proto s) throws IOException {
        long offset = 0;
        long index = 0;
        long data = 0;
        long footer = 0;
        long rows = 0;
        while (s.next()) {
            switch (s.field) {
            case 1 -> offset = s.value;
            case 2 -> index = s.value;
            case 3 -> data = s.value;
            case 4 -> footer = s.value;
            case 5 -> rows = s.value;
            default -> {
            }
            }
        }
        final Map<String, Object> m = new LinkedHashMap<>();
        m.put("offset", offset);
        m.put("indexLength", index);
        m.put("dataLength", data);
        m.put("footerLength", footer);
        m.put("numberOfRows", rows);
        return m;
    }

    private Type type(final Proto s) throws IOException {
        final var t = new Type();
        while (s.next()) {
            switch (s.field) {
            case 1 -> t.kind = (int) Math.min(s.value, 1000);
            case 2 -> s.addTo(t.subtypes, 100_000);
            case 3 -> {
                if (s.wire == 2 && t.names.size() < 100_000) {
                    t.names.add(s.text(256));
                }
            }
            case 4 -> t.maxLength = s.value;
            case 5 -> t.precision = s.value;
            case 6 -> t.scale = s.value;
            default -> {
            }
            }
        }
        return t;
    }

    private Map<String, Object> keyValue(final Proto s) throws IOException {
        String key = null;
        String value = null;
        while (s.next()) {
            if (s.field == 1 && s.wire == 2) {
                key = s.text(TEXT);
            } else if (s.field == 2 && s.wire == 2) {
                final var bytes = java.util.Arrays.copyOfRange(s.b, s.start, s.start + Math.min(s.length, TEXT * 2));
                value = ColumnarSource.textOrHex(bytes, TEXT) + (s.length > bytes.length ? "…" : "");
            }
        }
        final Map<String, Object> m = new LinkedHashMap<>();
        m.put("key", key);
        m.put("value", value);
        return m;
    }

    private Map<String, Object> statistics(final Proto s) throws IOException {
        final Map<String, Object> m = new LinkedHashMap<>();
        while (s.next()) {
            switch (s.field) {
            case 1 -> m.put("numberOfValues", s.value);
            case 2 -> {
                if (s.wire == 2) {
                    final var x = s.sub();
                    while (x.next()) {
                        switch (x.field) {
                        case 1 -> m.put("min", Proto.zigzag(x.value));
                        case 2 -> m.put("max", Proto.zigzag(x.value));
                        case 3 -> m.put("sum", Proto.zigzag(x.value));
                        default -> {
                        }
                        }
                    }
                }
            }
            case 3 -> {
                if (s.wire == 2) {
                    final var x = s.sub();
                    while (x.next()) {
                        if (x.wire == 1 && x.field >= 1 && x.field <= 3) {
                            final double d = x.dbl();
                            m.put(x.field == 1 ? "min" : x.field == 2 ? "max" : "sum",
                                    Double.isFinite(d) ? (Object) d : Double.toString(d));
                        }
                    }
                }
            }
            case 4, 6 -> {
                if (s.wire == 2) {
                    final var x = s.sub();
                    while (x.next()) {
                        if (x.wire == 2 && x.field == 1) {
                            m.put("min", x.text(TEXT));
                        } else if (x.wire == 2 && x.field == 2) {
                            m.put("max", x.text(TEXT));
                        } else if (x.wire == 2 && x.field == 3) {
                            m.put("sum", x.text(TEXT));
                        } else if (x.wire == 0 && x.field == 3) {
                            m.put("sum", x.value);
                        }
                    }
                }
            }
            case 7 -> {
                if (s.wire == 2) {
                    final var x = s.sub();
                    while (x.next()) {
                        if (x.field == 1 || x.field == 2) {
                            final long day = Proto.zigzag(x.value);
                            String text;
                            try {
                                text = LocalDate.ofEpochDay((int) day).toString();
                            } catch (final RuntimeException range) {
                                text = Long.toString(day);
                            }
                            m.put(x.field == 1 ? "min" : "max", text);
                        }
                    }
                }
            }
            case 8 -> {
                if (s.wire == 2) {
                    final var x = s.sub();
                    while (x.next()) {
                        if (x.field == 1) {
                            m.put("totalBytes", Proto.zigzag(x.value));
                        }
                    }
                }
            }
            case 9 -> {
                if (s.wire == 2) {
                    final var x = s.sub();
                    while (x.next()) {
                        if (x.field == 1 || x.field == 2) {
                            final long ms = Proto.zigzag(x.value);
                            String text;
                            try {
                                text = Instant.ofEpochMilli(ms).toString();
                            } catch (final RuntimeException range) {
                                text = Long.toString(ms);
                            }
                            m.put(x.field == 1 ? "min" : "max", text);
                        }
                    }
                }
            }
            case 10 -> m.put("hasNull", s.value != 0);
            case 11 -> m.put("bytesOnDisk", s.value);
            default -> {
            }
            }
        }
        return m;
    }
}
