// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Reads the header of Avro object container files and walks the block headers (blocks are never decoded). */
final class AvroInspectionScanner implements InspectionScanner {
    private static final ObjectMapper JSON = new ObjectMapper(
            JsonFactory.builder().streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(64)
                    .maxStringLength(1 << 20).maxNumberLength(64).maxNameLength(4096).build()).build());
    private static final int CHUNK = 64 * 1024;
    private static final int SYNC = 16;
    private static final int MAX_VARINT = 10;
    private static final int MAX_DEPTH = 20;
    private static final List<String> CODECS = List.of("null", "deflate", "snappy", "bzip2", "xz", "zstandard");
    private static final int MAX_ENTRIES = 1000;

    private final int maxHeader = ColumnarSource.cnf("avroMaxHeaderBytes", 2 * 1024 * 1024, 1024, 32 * 1024 * 1024);
    private final int maxSchema = ColumnarSource.cnf("avroMaxSchemaBytes", 1024 * 1024, 1024, 16 * 1024 * 1024);
    private final int maxBlocks = ColumnarSource.cnf("avroMaxBlocks", 200_000, 1, 10_000_000);
    private final long maxFetched = ColumnarSource.cnf("avroMaxFetchedBytes", 16L * 1024 * 1024, CHUNK,
            1024L * 1024 * 1024);
    private final int maxNodes = ColumnarSource.cnf("avroMaxSchemaNodes", 20_000, 16, 1_000_000);
    private final int maxMetadata = ColumnarSource.cnf("avroMaxMetadataEntries", 100, 0, MAX_ENTRIES);

    /** Growable window over the head of the file. */
    private final class Head {
        final ColumnarSource source;
        byte[] buf = new byte[0];
        int len;
        int pos;

        Head(final ColumnarSource source) {
            this.source = source;
        }

        void need(final long n) throws IOException {
            if (n < 0 || n > maxHeader - pos) {
                throw new InvalidFormat("Avro header exceeds inspection limit");
            }
            final long target = pos + n;
            while (len < target) {
                final long remaining = source.length() - len;
                if (remaining <= 0) {
                    throw new InvalidFormat("Truncated Avro header");
                }
                final int add = (int) Math.min(remaining, Math.max(CHUNK, target - len));
                final byte[] data = source.read(len, add);
                if (buf.length < len + add) {
                    buf = Arrays.copyOf(buf, Math.max(len + add, Math.min(maxHeader, buf.length * 2)));
                }
                System.arraycopy(data, 0, buf, len, add);
                len += add;
            }
        }

        long zigzag() throws IOException {
            long result = 0;
            for (int i = 0; i < MAX_VARINT; i++) {
                need(1);
                final int v = buf[pos++] & 0xff;
                result |= (long) (v & 0x7f) << 7 * i;
                if ((v & 0x80) == 0) {
                    return result >>> 1 ^ -(result & 1);
                }
            }
            throw new InvalidFormat("Malformed Avro header");
        }

        int bytes(final int max) throws IOException {
            final long n = zigzag();
            if (n < 0 || n > max) {
                throw new InvalidFormat("Avro header value exceeds inspection limit");
            }
            need(n);
            final int start = pos;
            pos += (int) n;
            lastLength = (int) n;
            return start;
        }

        int lastLength;
    }

    private static final class Summary {
        int nodes;
        boolean truncated;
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
        if (length < 4 + 1 + SYNC) {
            throw new UnsupportedFormat("Not an Avro container file");
        }
        final var head = new Head(source);
        head.need(4);
        if (head.buf[0] != 'O' || head.buf[1] != 'b' || head.buf[2] != 'j' || head.buf[3] != 1) {
            throw new UnsupportedFormat("Not an Avro container file");
        }
        head.pos = 4;
        String schemaText = null;
        String codec = null;
        final var entries = new ArrayList<Map<String, Object>>();
        int entryCount = 0;
        for (;;) {
            long count = head.zigzag();
            if (count == 0) {
                break;
            }
            if (count < 0) {
                if (count == Long.MIN_VALUE) {
                    throw new InvalidFormat("Malformed Avro header");
                }
                count = -count;
                head.zigzag(); // byte size of the block
            }
            if (count > MAX_ENTRIES - entryCount) {
                throw new InvalidFormat("Avro header has too many metadata entries");
            }
            for (long i = 0; i < count; i++) {
                final int keyStart = head.bytes(4096);
                final String key = ColumnarSource.text(head.buf, keyStart, head.lastLength, 200);
                final boolean schema = head.lastLength == 11 && "avro.schema".equals(key);
                final int valueStart = head.bytes(schema ? maxSchema : maxHeader);
                final int valueLength = head.lastLength;
                entryCount++;
                if (schema) {
                    schemaText = new String(head.buf, valueStart, valueLength, java.nio.charset.StandardCharsets.UTF_8);
                } else if ("avro.codec".equals(key)) {
                    codec = ColumnarSource.text(head.buf, valueStart, Math.min(valueLength, 64), 32);
                } else if (entries.size() < maxMetadata) {
                    final Map<String, Object> m = new LinkedHashMap<>();
                    m.put("key", key);
                    m.put("value", ColumnarSource.textOrHex(
                            Arrays.copyOfRange(head.buf, valueStart, valueStart + Math.min(valueLength, 400)), 200));
                    entries.add(m);
                }
            }
        }
        head.need(SYNC);
        final byte[] sync = Arrays.copyOfRange(head.buf, head.pos, head.pos + SYNC);
        head.pos += SYNC;
        final long dataStart = head.pos;

        final Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("format", "avro");
        metadata.put("fileBytes", length);
        metadata.put("codec", codec == null ? "null" : codec);
        if (codec != null && !CODECS.contains(codec)) {
            metadata.put("codecKnown", false);
        }
        metadata.put("headerBytes", dataStart);
        metadata.put("syncMarker", ColumnarSource.hex(sync, 0, SYNC, SYNC));

        // the schema
        final var summary = new Summary();
        Map<String, Object> schemaTree = null;
        List<Map<String, Object>> topFields = null;
        String topType = null;
        if (schemaText == null) {
            metadata.put("schemaMissing", true);
        } else {
            try {
                final JsonNode root = JSON.readTree(schemaText);
                schemaTree = summarize(root, 0, summary, new ArrayList<>());
                topType = String.valueOf(schemaTree.get("type"));
                if (schemaTree.get("fields") instanceof List<?> list) {
                    topFields = new ArrayList<>();
                    for (final Object o : list) {
                        @SuppressWarnings("unchecked")
                        final var m = (Map<String, Object>) o;
                        topFields.add(m);
                    }
                }
            } catch (final IOException | RuntimeException invalid) {
                metadata.put("schemaInvalid", true);
            }
        }
        if (schemaTree != null) {
            metadata.put("schema", schemaTree);
            if (schemaTree.get("name") != null) {
                metadata.put("schemaName", schemaTree.get("name"));
            }
            if (summary.truncated) {
                metadata.put("schemaTruncated", true);
            }
        }
        metadata.put("userMetadata", entries);
        if (entryCount - (codec != null ? 1 : 0) - (schemaText != null ? 1 : 0) > entries.size()) {
            metadata.put("userMetadataOmitted", true);
        }

        // the blocks
        long p = dataStart;
        long blocks = 0;
        long records = 0;
        long dataBytes = 0;
        long minBlock = Long.MAX_VALUE;
        long maxBlock = 0;
        String problem = null;
        boolean partial = false;
        byte[] chunk = null;
        long chunkAt = -1;
        final int probe = SYNC + 2 * MAX_VARINT;
        // First block header: read only the header; later ones come with the preceding sync marker.
        long expectSync = -1;
        while (p < length) {
            if (blocks >= maxBlocks) {
                partial = true;
                problem = "Avro block limit reached";
                break;
            }
            if (source.fetched() > maxFetched) {
                partial = true;
                problem = "Avro inspection read limit reached";
                break;
            }
            final long at = expectSync >= 0 ? expectSync : p;
            final int want = (int) Math.min(probe, length - at);
            chunk = source.read(at, want);
            chunkAt = at;
            int q = 0;
            if (expectSync >= 0) {
                if (want < SYNC) {
                    partial = true;
                    problem = "Avro file ends inside a block";
                    break;
                }
                for (int i = 0; i < SYNC; i++) {
                    if (chunk[i] != sync[i]) {
                        problem = "Avro sync marker mismatch";
                        break;
                    }
                }
                if (problem != null) {
                    break;
                }
                q = SYNC;
                p = at + SYNC;
                if (p == length) {
                    break;
                }
            }
            final long[] header = new long[2];
            int used = 0;
            boolean ok = true;
            for (int k = 0; k < 2 && ok; k++) {
                long v = 0;
                boolean done = false;
                for (int i = 0; i < MAX_VARINT; i++) {
                    if (q >= chunk.length) {
                        break;
                    }
                    final int b = chunk[q++] & 0xff;
                    v |= (long) (b & 0x7f) << 7 * i;
                    if ((b & 0x80) == 0) {
                        done = true;
                        break;
                    }
                }
                if (!done) {
                    ok = false;
                } else {
                    header[k] = v >>> 1 ^ -(v & 1);
                }
            }
            used = q - (expectSync >= 0 ? SYNC : 0);
            if (!ok) {
                if (length - p <= 2 * MAX_VARINT) {
                    partial = true;
                    problem = "Avro file ends inside a block header";
                } else {
                    problem = "Malformed Avro block header";
                }
                break;
            }
            final long count = header[0];
            final long size = header[1];
            if (count < 0 || size < 0) {
                problem = "Invalid Avro block header";
                break;
            }
            final long bodyStart = p + used;
            if (size > length - bodyStart) {
                partial = true;
                problem = "Avro file ends inside a block";
                break;
            }
            try {
                records = Math.addExact(records, count);
            } catch (final ArithmeticException overflow) {
                problem = "Invalid Avro record count";
                break;
            }
            blocks++;
            dataBytes += size;
            minBlock = Math.min(minBlock, size);
            maxBlock = Math.max(maxBlock, size);
            p = bodyStart + size;
            // The block is followed by its sync marker (possibly missing at the very end of a truncated file).
            if (p == length) {
                partial = true;
                problem = "Avro file ends before the final sync marker";
                break;
            }
            expectSync = p;
        }
        if (chunk == null && chunkAt < 0) {
            // no data block
            metadata.put("emptyDataSection", true);
        }
        metadata.put("blockCount", blocks);
        metadata.put("recordCount", records);
        metadata.put("dataBytes", dataBytes);
        if (blocks > 0) {
            metadata.put("minBlockBytes", minBlock);
            metadata.put("maxBlockBytes", maxBlock);
        }
        metadata.put("complete", problem == null);
        metadata.put("fetchedBytes", source.fetched());
        metadata.put("scope", "header and block headers only; records are not decoded");
        if (problem != null) {
            metadata.put("recordCountApproximate", true);
        }

        final var fields = new ArrayList<Map<String, Object>>();
        final var observations = new ArrayList<Observation>();
        final String status = problem == null && !summary.truncated && schemaTree != null ? "supported" : "unknown";
        if (topFields != null) {
            int index = 0;
            for (final var f : topFields) {
                index++;
                final Map<String, Object> field = new LinkedHashMap<>();
                field.put("index", index);
                field.put("metadata", f);
                fields.add(field);
                observations
                        .add(new Observation(Map.of("format", "avro", "kind", "field", "type", baseType(f)), status));
            }
        }
        if (observations.isEmpty()) {
            observations.add(new Observation(
                    Map.of("format", "avro", "kind", "schema", "type", topType == null ? "unknown" : topType), status));
        }
        final Map<String, Object> record = new LinkedHashMap<>();
        record.put("metadata", metadata);
        record.put("fields", fields);
        consumer.accept(record, observations);
        if (partial) {
            throw new Partial(problem);
        }
        if (problem != null) {
            throw new InvalidFormat(problem);
        }
    }

    private static String baseType(final Map<String, Object> field) {
        final Object type = field.get("type");
        if (type instanceof String s) {
            return ColumnarSource.clip(s, 64);
        }
        if (type instanceof Map<?, ?> m && m.get("type") instanceof String s) {
            return ColumnarSource.clip(s, 64);
        }
        return "unknown";
    }

    /**
     * Summarizes an Avro schema: a primitive is its name, a union has branches, a field has a compact type. Depth, node
     * count and enum symbols are bounded.
     */
    private Map<String, Object> summarize(final JsonNode n, final int depth, final Summary s,
            final List<String> names) {
        final Map<String, Object> m = new LinkedHashMap<>();
        if (++s.nodes > maxNodes || depth > MAX_DEPTH) {
            s.truncated = true;
            m.put("type", "...");
            m.put("truncated", true);
            return m;
        }
        if (n.isTextual()) {
            m.put("type", ColumnarSource.clip(n.asText(), 200));
            return m;
        }
        if (n.isArray()) {
            m.put("type", "union");
            final var branches = new ArrayList<Object>();
            for (final JsonNode b : n) {
                if (branches.size() >= 64) {
                    s.truncated = true;
                    break;
                }
                branches.add(compact(summarize(b, depth + 1, s, names)));
            }
            m.put("branches", branches);
            return m;
        }
        if (!n.isObject()) {
            m.put("type", "invalid");
            return m;
        }
        final JsonNode type = n.get("type");
        if (type != null && !type.isTextual()) {
            final var inner = summarize(type, depth + 1, s, names);
            inner.putIfAbsent("name", text(n, "name"));
            inner.values().removeIf(v -> v == null);
            return inner;
        }
        final String t = type == null ? "invalid" : ColumnarSource.clip(type.asText(), 200);
        m.put("type", t);
        put(m, "name", text(n, "name"));
        put(m, "namespace", text(n, "namespace"));
        put(m, "doc", text(n, "doc"));
        put(m, "logicalType", text(n, "logicalType"));
        if (n.has("precision") && n.get("precision").isIntegralNumber()) {
            m.put("precision", n.get("precision").asLong());
        }
        if (n.has("scale") && n.get("scale").isIntegralNumber()) {
            m.put("scale", n.get("scale").asLong());
        }
        switch (t) {
        case "record", "error" -> {
            final var fields = new ArrayList<Map<String, Object>>();
            final JsonNode list = n.get("fields");
            if (list != null && list.isArray()) {
                for (final JsonNode f : list) {
                    if (s.nodes > maxNodes) {
                        s.truncated = true;
                        break;
                    }
                    if (!f.isObject()) {
                        continue;
                    }
                    final Map<String, Object> field = new LinkedHashMap<>();
                    field.put("name", text(f, "name"));
                    final JsonNode ft = f.get("type");
                    final var sub = ft == null ? Map.<String, Object> of("type", "invalid")
                            : summarize(ft, depth + 1, s, names);
                    field.put("type", compact(sub));
                    final Object logical = sub.get("logicalType");
                    if (logical != null) {
                        field.put("logicalType", logical);
                    }
                    field.put("nullable", nullable(sub));
                    if (f.has("default")) {
                        field.put("hasDefault", true);
                    }
                    put(field, "doc", text(f, "doc"));
                    fields.add(field);
                }
            }
            m.put("fields", fields);
        }
        case "enum" -> {
            final JsonNode sym = n.get("symbols");
            if (sym != null && sym.isArray()) {
                m.put("symbolCount", sym.size());
                final var first = new ArrayList<String>();
                for (final JsonNode e : sym) {
                    if (first.size() >= 20) {
                        break;
                    }
                    first.add(ColumnarSource.clip(e.asText(), 100));
                }
                m.put("symbols", first);
            }
        }
        case "fixed" -> {
            if (n.has("size") && n.get("size").isIntegralNumber()) {
                m.put("size", n.get("size").asLong());
            }
        }
        case "array" -> {
            if (n.has("items")) {
                m.put("items", compact(summarize(n.get("items"), depth + 1, s, names)));
            }
        }
        case "map" -> {
            if (n.has("values")) {
                m.put("values", compact(summarize(n.get("values"), depth + 1, s, names)));
            }
        }
        default -> {
        }
        }
        return m;
    }

    private static boolean nullable(final Map<String, Object> sub) {
        if ("null".equals(sub.get("type"))) {
            return true;
        }
        if ("union".equals(sub.get("type")) && sub.get("branches") instanceof List<?> list) {
            for (final Object o : list) {
                if ("null".equals(o) || o instanceof Map<?, ?> m && "null".equals(m.get("type"))) {
                    return true;
                }
            }
        }
        return false;
    }

    /** A bare name for plain types, the summary otherwise. */
    private static Object compact(final Map<String, Object> sub) {
        if (sub.size() == 1 && sub.get("type") instanceof String t) {
            return t;
        }
        return sub;
    }

    private static String text(final JsonNode n, final String key) {
        final JsonNode v = n.get(key);
        return v != null && v.isTextual() ? ColumnarSource.clip(v.asText(), 500) : null;
    }

    private static void put(final Map<String, Object> m, final String key, final Object value) {
        if (value != null) {
            m.put(key, value);
        }
    }
}
