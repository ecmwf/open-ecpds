// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Reads the footer of Apache Parquet files (never a data page) with a minimal Thrift compact protocol reader. */
final class ParquetInspectionScanner implements InspectionScanner {
    private static final String[] TYPES = { "BOOLEAN", "INT32", "INT64", "INT96", "FLOAT", "DOUBLE", "BYTE_ARRAY",
            "FIXED_LEN_BYTE_ARRAY" };
    private static final String[] REPETITIONS = { "REQUIRED", "OPTIONAL", "REPEATED" };
    private static final String[] CODECS = { "UNCOMPRESSED", "SNAPPY", "GZIP", "LZO", "BROTLI", "LZ4", "ZSTD",
            "LZ4_RAW" };
    private static final String[] ENCODINGS = { "PLAIN", "GROUP_VAR_INT", "PLAIN_DICTIONARY", "RLE", "BIT_PACKED",
            "DELTA_BINARY_PACKED", "DELTA_LENGTH_BYTE_ARRAY", "DELTA_BYTE_ARRAY", "RLE_DICTIONARY",
            "BYTE_STREAM_SPLIT" };
    private static final String[] CONVERTED = { "UTF8", "MAP", "MAP_KEY_VALUE", "LIST", "ENUM", "DECIMAL", "DATE",
            "TIME_MILLIS", "TIME_MICROS", "TIMESTAMP_MILLIS", "TIMESTAMP_MICROS", "UINT_8", "UINT_16", "UINT_32",
            "UINT_64", "INT_8", "INT_16", "INT_32", "INT_64", "JSON", "BSON", "INTERVAL" };
    private static final int MAX_STRING = 1024 * 1024;
    private static final int MAX_DEPTH = 16;
    private static final int TAIL_READ = 64 * 1024;
    private static final int STAT_BYTES = 128;
    private static final int MAX_SCHEMA_DEPTH = 32;
    private static final int KEY_VALUE_CHARS = 200;

    private final int maxFooter = ColumnarSource.cnf("parquetMaxFooterBytes", 8 * 1024 * 1024, 1024, 64 * 1024 * 1024);
    private final int maxList = ColumnarSource.cnf("parquetMaxListItems", 100_000, 16, 1_000_000);
    private final int maxColumns = ColumnarSource.cnf("parquetMaxColumns", 20_000, 1, 200_000);
    private final int maxRowGroups = ColumnarSource.cnf("parquetMaxRowGroupDetails", 20, 0, 1000);
    private final int maxGroupColumns = ColumnarSource.cnf("parquetMaxRowGroupColumns", 64, 0, 10_000);
    private final int maxKeyValues = ColumnarSource.cnf("parquetMaxKeyValues", 100, 0, 10_000);

    private static String name(final String[] names, final long value) {
        return value >= 0 && value < names.length ? names[(int) value] : "UNKNOWN(" + value + ")";
    }

    /** Compact protocol reader on a bounded array. */
    static final class Thrift {
        final byte[] b;
        int p;
        final int end;
        int type;
        int id;

        Thrift(final byte[] b, final int start, final int end) {
            this.b = b;
            this.p = start;
            this.end = end;
        }

        InvalidFormat bad() {
            return new InvalidFormat("Malformed Parquet footer");
        }

        int u8() throws InvalidFormat {
            if (p >= end) {
                throw bad();
            }
            return b[p++] & 0xff;
        }

        long varint() throws InvalidFormat {
            long result = 0;
            for (int shift = 0; shift < 70; shift += 7) {
                final int v = u8();
                if (shift < 64) {
                    result |= (long) (v & 0x7f) << shift;
                }
                if ((v & 0x80) == 0) {
                    return result;
                }
            }
            throw bad();
        }

        long zigzag() throws InvalidFormat {
            final long v = varint();
            return v >>> 1 ^ -(v & 1);
        }

        int i32() throws InvalidFormat {
            final long v = zigzag();
            if (v < Integer.MIN_VALUE || v > Integer.MAX_VALUE) {
                throw bad();
            }
            return (int) v;
        }

        boolean header(final int last) throws InvalidFormat {
            final int h = u8();
            if (h == 0) {
                return false;
            }
            type = h & 15;
            final int delta = h >>> 4;
            id = delta == 0 ? (int) zigzag() : last + delta;
            return true;
        }

        /** Bounds of a binary value, advancing past it. */
        int binary() throws InvalidFormat {
            final long len = varint();
            if (len < 0 || len > MAX_STRING || len > end - p) {
                throw bad();
            }
            final int start = p;
            p += (int) len;
            lastLength = (int) len;
            return start;
        }

        int lastLength;

        String string(final int max) throws InvalidFormat {
            final int start = binary();
            return ColumnarSource.text(b, start, lastLength, max);
        }

        int listSize;
        int listType;

        void list() throws InvalidFormat {
            final int h = u8();
            listType = h & 15;
            long size = h >>> 4;
            if (size == 15) {
                size = varint();
            }
            if (size < 0 || size > end - p) {
                // every element takes at least one byte
                throw bad();
            }
            listSize = (int) size;
        }

        void skip(final int t, final int depth, final boolean element) throws InvalidFormat {
            if (depth > MAX_DEPTH) {
                throw new InvalidFormat("Parquet footer nesting is too deep");
            }
            switch (t) {
            case 1, 2 -> {
                if (element) {
                    u8();
                }
            }
            case 3 -> u8();
            case 4, 5, 6 -> varint();
            case 7 -> {
                if (end - p < 8) {
                    throw bad();
                }
                p += 8;
            }
            case 8 -> binary();
            case 9, 10 -> {
                list();
                final int size = listSize;
                final int et = listType;
                for (int i = 0; i < size; i++) {
                    skip(et, depth + 1, true);
                }
            }
            case 11 -> {
                final long size = varint();
                if (size < 0 || size > end - p) {
                    throw bad();
                }
                if (size > 0) {
                    final int kv = u8();
                    for (long i = 0; i < size; i++) {
                        skip(kv >>> 4, depth + 1, true);
                        skip(kv & 15, depth + 1, true);
                    }
                }
            }
            case 12 -> {
                int last = 0;
                while (header(last)) {
                    last = id;
                    skip(type, depth + 1, false);
                }
            }
            default -> throw bad();
            }
        }

        void skip() throws InvalidFormat {
            skip(type, 0, false);
        }
    }

    private static final class Element {
        String name = "";
        int type = -1;
        int typeLength = -1;
        int repetition = -1;
        int children;
        int converted = -1;
        int scale = -1;
        int precision = -1;
        String logical;
        // computed
        String path = "";
        int depth;
        int maxDef;
        int maxRep;
        boolean leaf;
        long unsignedBits; // 0 if signed
    }

    private static final class Leaf {
        Element element;
        long chunks;
        long withStats;
        long compressed;
        long uncompressed;
        long values;
        long nulls;
        long nullChunks;
        long encodingMask;
        long codecMask;
        boolean encrypted;
        Object min;
        Object max;
    }

    private static final class Chunk {
        int type = -1;
        long encodings;
        int codec = -1;
        long values;
        long uncompressed;
        long compressed;
        boolean hasStats;
        long nulls = -1;
        long distinct = -1;
        byte[] min;
        byte[] max;
        boolean present;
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
        if (length < 12) {
            throw new UnsupportedFormat("Not a Parquet file");
        }
        final int tailLength = (int) Math.min(length, TAIL_READ);
        final byte[] tail = source.read(length - tailLength, tailLength);
        final boolean encrypted = tail[tailLength - 4] == 'P' && tail[tailLength - 3] == 'A'
                && tail[tailLength - 2] == 'R' && tail[tailLength - 1] == 'E';
        if (!encrypted && !(tail[tailLength - 4] == 'P' && tail[tailLength - 3] == 'A' && tail[tailLength - 2] == 'R'
                && tail[tailLength - 1] == '1')) {
            throw new UnsupportedFormat("Not a Parquet file");
        }
        final byte[] head = tailLength == length ? tail : source.read(0, 4);
        if (head[0] != 'P' || head[1] != 'A' || head[2] != 'R'
                || head[3] != (encrypted ? 'E' : '1') && head[3] != '1') {
            throw new UnsupportedFormat("Not a Parquet file");
        }
        final long footerLength = Integer
                .toUnsignedLong(ByteBuffer.wrap(tail, tailLength - 8, 4).order(ByteOrder.LITTLE_ENDIAN).getInt());
        if (footerLength < 1 || footerLength > length - 12) {
            throw new InvalidFormat("Invalid Parquet footer length");
        }
        final Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("format", "parquet");
        metadata.put("fileBytes", length);
        metadata.put("footerBytes", footerLength);
        if (footerLength > maxFooter) {
            metadata.put("scope", "footer exceeds the inspection limit; not decoded");
            emit(consumer, metadata, List.of(),
                    List.of(new Observation(Map.of("format", "parquet", "kind", "file"), "unknown")));
            throw new Partial("Parquet footer exceeds inspection limit");
        }
        if (encrypted) {
            metadata.put("encryptedFooter", true);
            metadata.put("scope", "footer is encrypted; schema and statistics are not readable");
            emit(consumer, metadata, List.of(),
                    List.of(new Observation(Map.of("format", "parquet", "kind", "file"), "unknown")));
            throw new Partial("Parquet footer is encrypted");
        }
        final byte[] footer;
        final int footerStart;
        if (footerLength + 8 <= tailLength) {
            footer = tail;
            footerStart = (int) (tailLength - 8 - footerLength);
        } else {
            footer = source.read(length - 8 - footerLength, (int) footerLength);
            footerStart = 0;
        }
        decode(new Thrift(footer, footerStart, footerStart + (int) footerLength), metadata, source, consumer);
    }

    private void emit(final Consumer consumer, final Map<String, Object> metadata, final List<?> fields,
            final List<Observation> observations) throws IOException {
        final Map<String, Object> record = new LinkedHashMap<>();
        record.put("metadata", metadata);
        record.put("fields", fields);
        consumer.accept(record, observations);
    }

    private void decode(final Thrift t, final Map<String, Object> metadata, final ColumnarSource source,
            final Consumer consumer) throws IOException {
        int version = -1;
        long numRows = -1;
        String createdBy = null;
        boolean columnOrders = false;
        boolean encryptionAlgorithm = false;
        boolean truncated = false;
        final var elements = new ArrayList<Element>();
        long schemaCount = 0;
        final var keyValues = new ArrayList<Map<String, Object>>();
        long keyValueCount = 0;
        List<Leaf> leaves = new ArrayList<>();
        final var rowGroups = new ArrayList<Map<String, Object>>();
        long rowGroupCount = 0;
        long totalRowGroupBytes = 0;
        boolean schemaReady = false;
        boolean mismatch = false;

        int last = 0;
        while (t.header(last)) {
            last = t.id;
            switch (t.id) {
            case 1 -> version = t.i32();
            case 2 -> {
                if (t.type != 9) {
                    t.skip();
                    break;
                }
                t.list();
                final int schemaSize = t.listSize;
                schemaCount = schemaSize;
                for (int i = 0; i < schemaSize; i++) {
                    if (elements.size() < maxColumns) {
                        elements.add(element(t));
                    } else {
                        t.skip(12, 1, true);
                        truncated = true;
                    }
                }
            }
            case 3 -> numRows = t.zigzag();
            case 4 -> {
                if (t.type != 9) {
                    t.skip();
                    break;
                }
                if (!schemaReady) {
                    leaves = buildSchema(elements);
                    schemaReady = true;
                }
                t.list();
                final int count = t.listSize;
                for (int i = 0; i < count; i++) {
                    final var group = rowGroup(t, leaves, rowGroupCount < maxRowGroups);
                    if (group.get("columnMismatch") != null) {
                        mismatch = true;
                    }
                    totalRowGroupBytes += ((Number) group.getOrDefault("totalByteSize", 0L)).longValue();
                    if (rowGroupCount < maxRowGroups) {
                        rowGroups.add(group);
                    }
                    rowGroupCount++;
                }
            }
            case 5 -> {
                if (t.type != 9) {
                    t.skip();
                    break;
                }
                t.list();
                final int kvSize = t.listSize;
                for (int i = 0; i < kvSize; i++) {
                    final var kv = keyValue(t);
                    keyValueCount++;
                    if (keyValues.size() < maxKeyValues) {
                        keyValues.add(kv);
                    }
                }
            }
            case 6 -> {
                if (t.type == 8) {
                    createdBy = t.string(200);
                } else {
                    t.skip();
                }
            }
            case 7 -> {
                columnOrders = true;
                t.skip();
            }
            case 8 -> {
                encryptionAlgorithm = true;
                t.skip();
            }
            default -> t.skip();
            }
        }
        if (!schemaReady) {
            leaves = buildSchema(elements);
        }

        metadata.put("version", version);
        metadata.put("createdBy", createdBy);
        metadata.put("numRows", numRows);
        metadata.put("rowGroupCount", rowGroupCount);
        metadata.put("columnCount", leaves.size());
        metadata.put("schemaElements", schemaCount);
        metadata.put("columnOrders", columnOrders);
        if (encryptionAlgorithm) {
            metadata.put("encryption", "footer is readable; some columns may be encrypted");
        }
        long compressed = 0;
        long uncompressed = 0;
        long codecs = 0;
        long encodings = 0;
        for (final var leaf : leaves) {
            compressed += leaf.compressed;
            uncompressed += leaf.uncompressed;
            codecs |= leaf.codecMask;
            encodings |= leaf.encodingMask;
        }
        metadata.put("compressedBytes", compressed);
        metadata.put("uncompressedBytes", uncompressed);
        metadata.put("rowGroupBytes", totalRowGroupBytes);
        metadata.put("codecs", names(codecs, CODECS));
        metadata.put("encodings", names(encodings, ENCODINGS));
        final var schema = new ArrayList<Map<String, Object>>();
        for (final var element : elements) {
            if (element.depth == 0 && element.path.isEmpty() && element == elements.get(0)) {
                continue;
            }
            final Map<String, Object> m = new LinkedHashMap<>();
            m.put("path", element.path);
            m.put("kind", element.leaf ? "column" : "group");
            put(m, "type", element.type >= 0 ? name(TYPES, element.type) : null);
            put(m, "repetition", element.repetition >= 0 ? name(REPETITIONS, element.repetition) : null);
            put(m, "logicalType", logicalLabel(element));
            put(m, "numChildren", element.children > 0 ? element.children : null);
            schema.add(m);
        }
        metadata.put("schema", schema);
        metadata.put("rowGroups", rowGroups);
        if (rowGroupCount > rowGroups.size()) {
            metadata.put("rowGroupsOmitted", rowGroupCount - rowGroups.size());
        }
        metadata.put("keyValueMetadata", keyValues);
        if (keyValueCount > keyValues.size()) {
            metadata.put("keyValueMetadataOmitted", keyValueCount - keyValues.size());
        }
        for (final var kv : keyValues) {
            final Object key = kv.get("key");
            if ("pandas".equals(key)) {
                metadata.put("pandasMetadata", true);
            } else if ("ARROW:schema".equals(key)) {
                metadata.put("arrowSchema", true);
            }
        }
        metadata.put("fetchedBytes", source.fetched());
        metadata.put("scope", "footer metadata only; data pages are not read");

        final var fields = new ArrayList<Map<String, Object>>();
        final var observations = new ArrayList<Observation>();
        int index = 0;
        for (final var leaf : leaves) {
            index++;
            final var e = leaf.element;
            final Map<String, Object> m = new LinkedHashMap<>();
            m.put("path", e.path);
            m.put("type", name(TYPES, e.type));
            put(m, "repetition", e.repetition >= 0 ? name(REPETITIONS, e.repetition) : null);
            put(m, "logicalType", logicalLabel(e));
            put(m, "typeLength", e.typeLength >= 0 ? e.typeLength : null);
            put(m, "precision", e.precision >= 0 ? e.precision : null);
            put(m, "scale", e.precision >= 0 && e.scale >= 0 ? e.scale : null);
            m.put("maxDefinitionLevel", e.maxDef);
            m.put("maxRepetitionLevel", e.maxRep);
            m.put("chunks", leaf.chunks);
            m.put("values", leaf.values);
            m.put("compressedBytes", leaf.compressed);
            m.put("uncompressedBytes", leaf.uncompressed);
            m.put("codecs", names(leaf.codecMask, CODECS));
            m.put("encodings", names(leaf.encodingMask, ENCODINGS));
            if (leaf.encrypted) {
                m.put("encrypted", true);
            }
            if (leaf.chunks > 0 && leaf.nullChunks == leaf.chunks) {
                m.put("nullCount", leaf.nulls);
            }
            if (leaf.chunks > 0 && leaf.withStats == leaf.chunks && leaf.min != null && leaf.max != null) {
                m.put("min", render(e, leaf.min));
                m.put("max", render(e, leaf.max));
            }
            final Map<String, Object> field = new LinkedHashMap<>();
            field.put("index", index);
            field.put("metadata", m);
            fields.add(field);
            final var identity = new LinkedHashMap<String, String>();
            identity.put("format", "parquet");
            identity.put("kind", "column");
            identity.put("type", name(TYPES, e.type));
            observations.add(new Observation(identity, "supported"));
        }
        if (observations.isEmpty()) {
            observations.add(new Observation(Map.of("format", "parquet", "kind", "file"), "supported"));
        }
        final boolean partial = truncated || mismatch;
        if (partial) {
            observations.replaceAll(o -> new Observation(o.identity(), "unknown"));
        }
        emit(consumer, metadata, fields, observations);
        if (truncated) {
            throw new Partial("Parquet schema exceeds inspection column limit");
        }
        if (mismatch) {
            throw new Partial("Parquet row groups do not match the schema");
        }
    }

    private static void put(final Map<String, Object> m, final String key, final Object value) {
        if (value != null) {
            m.put(key, value);
        }
    }

    private static List<String> names(final long mask, final String[] names) {
        final var result = new ArrayList<String>();
        for (int i = 0; i < 64; i++) {
            if ((mask >>> i & 1) != 0) {
                result.add(name(names, i));
            }
        }
        return result;
    }

    private Element element(final Thrift t) throws IOException {
        final var e = new Element();
        int last = 0;
        while (t.header(last)) {
            last = t.id;
            switch (t.id) {
            case 1 -> e.type = t.i32();
            case 2 -> e.typeLength = t.i32();
            case 3 -> e.repetition = t.i32();
            case 4 -> e.name = t.string(256);
            case 5 -> e.children = t.i32();
            case 6 -> e.converted = t.i32();
            case 7 -> e.scale = t.i32();
            case 8 -> e.precision = t.i32();
            case 10 -> logical(t, e);
            default -> t.skip();
            }
        }
        if (e.converted >= 11 && e.converted <= 14) {
            e.unsignedBits = 8L << e.converted - 11;
        }
        return e;
    }

    private void logical(final Thrift t, final Element e) throws IOException {
        if (t.type != 12) {
            t.skip();
            return;
        }
        int last = 0;
        while (t.header(last)) {
            last = t.id;
            final int kind = t.id;
            final String label = switch (kind) {
            case 1 -> "STRING";
            case 2 -> "MAP";
            case 3 -> "LIST";
            case 4 -> "ENUM";
            case 5 -> "DECIMAL";
            case 6 -> "DATE";
            case 7 -> "TIME";
            case 8 -> "TIMESTAMP";
            case 10 -> "INTEGER";
            case 11 -> "UNKNOWN";
            case 12 -> "JSON";
            case 13 -> "BSON";
            case 14 -> "UUID";
            case 15 -> "FLOAT16";
            default -> "UNKNOWN(" + kind + ")";
            };
            if (t.type != 12) {
                t.skip();
                e.logical = label;
                continue;
            }
            final var detail = new StringBuilder(label);
            int bits = -1;
            boolean signed = true;
            int inner = 0;
            while (t.header(inner)) {
                inner = t.id;
                if (kind == 5 && t.id == 1 && t.type == 5 || kind == 5 && t.id == 2 && t.type == 5) {
                    final int v = t.i32();
                    if (t.id == 1) {
                        e.scale = v;
                    } else {
                        e.precision = v;
                    }
                } else if ((kind == 7 || kind == 8) && t.id == 2 && t.type == 12) {
                    int unitLast = 0;
                    while (t.header(unitLast)) {
                        unitLast = t.id;
                        detail.append('(').append(switch (t.id) {
                        case 1 -> "MILLIS";
                        case 2 -> "MICROS";
                        case 3 -> "NANOS";
                        default -> "?";
                        }).append(')');
                        t.skip();
                    }
                } else if (kind == 10 && t.id == 1) {
                    bits = t.type == 3 ? t.u8() : 0;
                } else if (kind == 10 && t.id == 2) {
                    signed = t.type == 1;
                } else {
                    t.skip();
                }
            }
            if (kind == 10 && bits > 0) {
                detail.append('(').append(bits).append(signed ? ",signed)" : ",unsigned)");
                if (!signed) {
                    e.unsignedBits = bits;
                }
            }
            e.logical = detail.toString();
        }
    }

    private static String logicalLabel(final Element e) {
        if (e.logical != null) {
            return e.logical;
        }
        return e.converted >= 0 ? name(CONVERTED, e.converted) : null;
    }

    /** Flattens the schema (iteratively) into dotted paths and returns the leaves. */
    private List<Leaf> buildSchema(final List<Element> elements) throws IOException {
        final var leaves = new ArrayList<Leaf>();
        if (elements.isEmpty()) {
            return leaves;
        }
        final int[] remaining = new int[MAX_SCHEMA_DEPTH + 1];
        final String[] names = new String[MAX_SCHEMA_DEPTH + 1];
        final int[] def = new int[MAX_SCHEMA_DEPTH + 1];
        final int[] rep = new int[MAX_SCHEMA_DEPTH + 1];
        int depth = 0;
        final var root = elements.get(0);
        root.path = "";
        root.depth = 0;
        remaining[0] = Math.max(0, root.children);
        names[0] = "";
        for (int i = 1; i < elements.size(); i++) {
            while (depth > 0 && remaining[depth] == 0) {
                depth--;
            }
            if (remaining[depth] == 0) {
                break; // surplus elements are ignored
            }
            remaining[depth]--;
            final var e = elements.get(i);
            final int level = depth + 1;
            if (level > MAX_SCHEMA_DEPTH) {
                throw new InvalidFormat("Parquet schema nesting is too deep");
            }
            e.depth = level;
            e.path = depth == 0 ? e.name : names[depth] + "." + e.name;
            if (e.path.length() > 4096) {
                e.path = ColumnarSource.clip(e.path, 4096);
            }
            int d = def[depth];
            int r = rep[depth];
            if (e.repetition == 1) {
                d++;
            } else if (e.repetition == 2) {
                d++;
                r++;
            }
            if (e.children > 0) {
                depth = level;
                remaining[depth] = e.children;
                names[depth] = e.path;
                def[depth] = d;
                rep[depth] = r;
            } else {
                e.leaf = e.type >= 0;
                e.maxDef = d;
                e.maxRep = r;
                if (e.leaf) {
                    final var leaf = new Leaf();
                    leaf.element = e;
                    leaves.add(leaf);
                }
            }
        }
        return leaves;
    }

    private Map<String, Object> keyValue(final Thrift t) throws IOException {
        String key = null;
        String value = null;
        boolean valueTruncated = false;
        int last = 0;
        while (t.header(last)) {
            last = t.id;
            if (t.id == 1 && t.type == 8) {
                key = t.string(200);
            } else if (t.id == 2 && t.type == 8) {
                final int start = t.binary();
                final int len = t.lastLength;
                value = ColumnarSource.text(t.b, start, Math.min(len, KEY_VALUE_CHARS * 4), KEY_VALUE_CHARS);
                valueTruncated = len > KEY_VALUE_CHARS * 4 || value.endsWith("…");
            } else {
                t.skip();
            }
        }
        final Map<String, Object> m = new LinkedHashMap<>();
        m.put("key", key);
        m.put("value", value);
        if (valueTruncated) {
            m.put("truncated", true);
        }
        return m;
    }

    private Map<String, Object> rowGroup(final Thrift t, final List<Leaf> leaves, final boolean detail)
            throws IOException {
        final Map<String, Object> group = new LinkedHashMap<>();
        long rows = -1;
        long bytes = 0;
        long compressedTotal = -1;
        final var columns = new ArrayList<Map<String, Object>>();
        int columnCount = 0;
        int last = 0;
        while (t.header(last)) {
            last = t.id;
            switch (t.id) {
            case 1 -> {
                if (t.type != 9) {
                    t.skip();
                    break;
                }
                t.list();
                final int chunkSize = t.listSize;
                for (int i = 0; i < chunkSize; i++) {
                    final var chunk = columnChunk(t);
                    final Leaf leaf = i < leaves.size() ? leaves.get(i) : null;
                    if (leaf != null) {
                        merge(leaf, chunk);
                    }
                    if (detail && leaf != null && columns.size() < maxGroupColumns) {
                        final Map<String, Object> c = new LinkedHashMap<>();
                        c.put("path", leaf.element.path);
                        if (chunk.present) {
                            c.put("type", name(TYPES, chunk.type));
                            c.put("codec", name(CODECS, chunk.codec));
                            c.put("encodings", names(chunk.encodings, ENCODINGS));
                            c.put("values", chunk.values);
                            c.put("compressedBytes", chunk.compressed);
                            c.put("uncompressedBytes", chunk.uncompressed);
                            if (chunk.nulls >= 0) {
                                c.put("nullCount", chunk.nulls);
                            }
                            if (chunk.distinct >= 0) {
                                c.put("distinctCount", chunk.distinct);
                            }
                            if (chunk.min != null) {
                                c.put("min", render(leaf.element, decode(leaf.element, chunk.min)));
                            }
                            if (chunk.max != null) {
                                c.put("max", render(leaf.element, decode(leaf.element, chunk.max)));
                            }
                        } else {
                            c.put("encrypted", true);
                        }
                        columns.add(c);
                    }
                    columnCount++;
                }
            }
            case 2 -> bytes = t.zigzag();
            case 3 -> rows = t.zigzag();
            case 6 -> compressedTotal = t.zigzag();
            default -> t.skip();
            }
        }
        group.put("numRows", rows);
        group.put("totalByteSize", bytes);
        if (compressedTotal >= 0) {
            group.put("totalCompressedSize", compressedTotal);
        }
        group.put("columnChunks", columnCount);
        if (columnCount != leaves.size()) {
            group.put("columnMismatch", true);
        }
        if (detail) {
            group.put("columns", columns);
            if (columnCount > columns.size()) {
                group.put("columnsOmitted", columnCount - columns.size());
            }
        }
        return group;
    }

    private Chunk columnChunk(final Thrift t) throws IOException {
        final var chunk = new Chunk();
        int last = 0;
        while (t.header(last)) {
            last = t.id;
            if (t.id == 3 && t.type == 12) {
                columnMeta(t, chunk);
                chunk.present = true;
            } else {
                t.skip();
            }
        }
        return chunk;
    }

    private void columnMeta(final Thrift t, final Chunk c) throws IOException {
        int last = 0;
        while (t.header(last)) {
            last = t.id;
            switch (t.id) {
            case 1 -> c.type = t.i32();
            case 2 -> {
                if (t.type != 9) {
                    t.skip();
                    break;
                }
                t.list();
                final int encSize = t.listSize;
                for (int i = 0; i < encSize; i++) {
                    final int v = t.i32();
                    if (v >= 0 && v < 64) {
                        c.encodings |= 1L << v;
                    }
                }
            }
            case 4 -> c.codec = t.i32();
            case 5 -> c.values = t.zigzag();
            case 6 -> c.uncompressed = t.zigzag();
            case 7 -> c.compressed = t.zigzag();
            case 12 -> {
                if (t.type != 12) {
                    t.skip();
                    break;
                }
                statistics(t, c);
            }
            default -> t.skip();
            }
        }
    }

    private void statistics(final Thrift t, final Chunk c) throws IOException {
        byte[] oldMax = null;
        byte[] oldMin = null;
        byte[] newMax = null;
        byte[] newMin = null;
        int last = 0;
        while (t.header(last)) {
            last = t.id;
            switch (t.id) {
            case 1, 2, 5, 6 -> {
                if (t.type != 8) {
                    t.skip();
                    break;
                }
                final int start = t.binary();
                final int len = t.lastLength;
                // statistics of long values are cut: a truncated bound is only a bound
                final byte[] value = java.util.Arrays.copyOfRange(t.b, start, start + Math.min(len, STAT_BYTES));
                switch (t.id) {
                case 1 -> oldMax = value;
                case 2 -> oldMin = value;
                case 5 -> newMax = value;
                default -> newMin = value;
                }
            }
            case 3 -> c.nulls = t.zigzag();
            case 4 -> c.distinct = t.zigzag();
            default -> t.skip();
            }
        }
        c.min = newMin != null ? newMin : oldMin;
        c.max = newMax != null ? newMax : oldMax;
        c.hasStats = true;
        // deprecated min/max have unspecified order for byte arrays: keep them only for fixed-width types
        if (newMin == null && oldMin != null && (c.type == 6 || c.type == 7)) {
            c.min = null;
            c.max = null;
        }
    }

    private void merge(final Leaf leaf, final Chunk chunk) {
        leaf.chunks++;
        if (!chunk.present) {
            leaf.encrypted = true;
            return;
        }
        leaf.compressed += Math.max(0, chunk.compressed);
        leaf.uncompressed += Math.max(0, chunk.uncompressed);
        leaf.values += Math.max(0, chunk.values);
        if (chunk.codec >= 0 && chunk.codec < 64) {
            leaf.codecMask |= 1L << chunk.codec;
        }
        leaf.encodingMask |= chunk.encodings;
        if (chunk.nulls >= 0) {
            leaf.nulls += chunk.nulls;
            leaf.nullChunks++;
        }
        if (chunk.min != null && chunk.max != null) {
            final Object min = decode(leaf.element, chunk.min);
            final Object max = decode(leaf.element, chunk.max);
            if (min != null && max != null) {
                leaf.withStats++;
                if (leaf.min == null || compare(min, leaf.min) < 0) {
                    leaf.min = min;
                }
                if (leaf.max == null || compare(max, leaf.max) > 0) {
                    leaf.max = max;
                }
            }
        }
    }

    // Value decoding: Long, BigInteger (unsigned 64), Double, BigDecimal or byte[]; null if unusable.
    private static Object decode(final Element e, final byte[] v) {
        final boolean unsigned = e.unsignedBits > 0;
        final boolean decimal = e.precision > 0
                && (e.converted == 5 || e.logical != null && e.logical.startsWith("DECIMAL"));
        try {
            switch (e.type) {
            case 0:
                return v.length == 1 ? (Object) (long) (v[0] & 1) : null;
            case 1: {
                if (v.length != 4) {
                    return null;
                }
                final int i = ByteBuffer.wrap(v).order(ByteOrder.LITTLE_ENDIAN).getInt();
                final Object n = unsigned ? (Object) Integer.toUnsignedLong(i) : (Object) (long) i;
                return decimal ? new BigDecimal(BigInteger.valueOf((Long) n), Math.max(0, e.scale)) : n;
            }
            case 2: {
                if (v.length != 8) {
                    return null;
                }
                final long l = ByteBuffer.wrap(v).order(ByteOrder.LITTLE_ENDIAN).getLong();
                if (decimal) {
                    return new BigDecimal(BigInteger.valueOf(l), Math.max(0, e.scale));
                }
                return unsigned && l < 0 ? new BigInteger(Long.toUnsignedString(l)) : (Object) l;
            }
            case 4:
                return v.length == 4 ? (Object) (double) ByteBuffer.wrap(v).order(ByteOrder.LITTLE_ENDIAN).getFloat()
                        : null;
            case 5:
                return v.length == 8 ? (Object) ByteBuffer.wrap(v).order(ByteOrder.LITTLE_ENDIAN).getDouble() : null;
            case 6, 7:
                if (decimal && v.length > 0 && v.length <= 32 && e.type == 7) {
                    return new BigDecimal(new BigInteger(v), Math.max(0, e.scale));
                }
                return v;
            default:
                return null;
            }
        } catch (final RuntimeException invalid) {
            return null;
        }
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    private static int compare(final Object a, final Object b) {
        if (a instanceof byte[] x && b instanceof byte[] y) {
            return java.util.Arrays.compareUnsigned(x, y);
        }
        if (a instanceof Long x && b instanceof Long y) {
            return Long.compare(x, y);
        }
        if (a instanceof Double x && b instanceof Double y) {
            return Double.compare(x, y);
        }
        if (a instanceof BigDecimal x && b instanceof BigDecimal y) {
            return x.compareTo(y);
        }
        final BigInteger x = a instanceof Long l ? BigInteger.valueOf(l) : a instanceof BigInteger g ? g : null;
        final BigInteger y = b instanceof Long l ? BigInteger.valueOf(l) : b instanceof BigInteger g ? g : null;
        if (x != null && y != null) {
            return x.compareTo(y);
        }
        return 0;
    }

    private static Object render(final Element e, final Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof byte[] b) {
            final boolean text = e.type == 6
                    && (e.converted == 0 || e.converted == 4 || e.converted == 19 || e.logical != null
                            && (e.logical.equals("STRING") || e.logical.equals("ENUM") || e.logical.equals("JSON")));
            return text ? ColumnarSource.textOrHex(b, 64) : ColumnarSource.hex(b, 0, b.length, 32);
        }
        if (v instanceof Double d) {
            return Double.isFinite(d) ? (Object) d : d.toString();
        }
        if (v instanceof BigDecimal d) {
            return d.toPlainString();
        }
        if (v instanceof BigInteger g) {
            return g.toString();
        }
        return v;
    }
}
