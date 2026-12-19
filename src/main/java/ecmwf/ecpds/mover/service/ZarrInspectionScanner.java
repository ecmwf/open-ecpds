// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigInteger;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import ecmwf.common.technical.Cnf;

/**
 * Inspects a Zarr store (version 2 or 3) from its metadata files: the only chunks read are those of the small latitude
 * and longitude coordinate arrays (see {@link ZarrCoordinates}), and the directories of the arrays are never listed (a
 * store can have hundreds of thousands of chunk files). The groups and arrays are discovered with the consolidated
 * metadata when the store has it, otherwise by walking the groups: each child directory of a group is probed for its
 * metadata file.
 */
final class ZarrInspectionScanner implements InspectionScanner {
    /** The files identifying a store, in order of preference. */
    private static final List<String> MARKERS = List.of("zarr.json", ".zgroup", ".zarray");

    /** The names of the metadata files of a store. */
    static final Set<String> METADATA_NAMES = Set.of(".zgroup", ".zarray", ".zattrs", ".zmetadata", "zarr.json");

    private static final ObjectMapper JSON = new ObjectMapper(JsonFactory.builder().streamReadConstraints(
            StreamReadConstraints.builder().maxNestingDepth(64).maxStringLength(1_000_000).maxNumberLength(100).build())
            .build());

    private static final Pattern V2_TYPE = Pattern.compile("^[<>|=]?([a-zA-Z])(\\d+)(\\[.*])?$");

    private static final Map<String, Integer> V3_SIZES = Map.ofEntries(Map.entry("bool", 1), Map.entry("int8", 1),
            Map.entry("uint8", 1), Map.entry("int16", 2), Map.entry("uint16", 2), Map.entry("float16", 2),
            Map.entry("int32", 4), Map.entry("uint32", 4), Map.entry("float32", 4), Map.entry("int64", 8),
            Map.entry("uint64", 8), Map.entry("float64", 8), Map.entry("complex64", 8), Map.entry("complex128", 16));

    @Override
    public boolean usesStore() {
        return true;
    }

    @Override
    public List<String> versionMarkers() {
        return MARKERS;
    }

    @Override
    public String storeRoot(final String path) {
        return root(path);
    }

    @Override
    public void scan(final InputStream input, final Consumer consumer) throws IOException {
        throw new UnsupportedFormat("A Zarr store needs access to its metadata files");
    }

    @Override
    public void scan(final InputStream input, final InspectionStore store, final Consumer consumer) throws IOException {
        new Walk(store, consumer).run();
    }

    /**
     * Finds the root of the store from the path selected by the user: the first directory named *.zarr, otherwise the
     * directory itself or, for a metadata file, the directory holding it.
     *
     * @param path
     *            the path of the selected directory or file
     *
     * @return the root of the store without trailing separator, or null if the path is not valid
     */
    static String root(final String path) {
        if (path == null) {
            return null;
        }
        final var segments = new ArrayList<String>();
        for (final var segment : path.replace('\\', '/').split("/")) {
            if (segment.isEmpty() || ".".equals(segment)) {
                continue;
            }
            if ("..".equals(segment) || segment.chars().anyMatch(c -> c < 32 || c == 127)) {
                return null;
            }
            segments.add(segment);
        }
        if (segments.isEmpty()) {
            return null;
        }
        for (var i = 0; i < segments.size(); i++) {
            if (segments.get(i).toLowerCase(Locale.ROOT).endsWith(".zarr")) {
                return String.join("/", segments.subList(0, i + 1));
            }
        }
        final var last = segments.size() - 1;
        if (METADATA_NAMES.contains(segments.get(last))) {
            segments.remove(last);
        }
        return segments.isEmpty() ? null : String.join("/", segments);
    }

    /** The limits of an inspection. */
    private record Limits(int nodes, int fileBytes, long totalBytes, int attributeBytes, long totalAttributeBytes,
            int depth, int listing) {
        static Limits get() {
            return new Limits(Math.max(1, Cnf.at("Inspection", "zarrMaxNodes", 1000)),
                    Math.max(1024, Cnf.at("Inspection", "zarrMaxFileBytes", 1024 * 1024)),
                    Math.max(1024L, Cnf.at("Inspection", "zarrMaxTotalBytes", 16L * 1024 * 1024)),
                    Math.max(1024, Cnf.at("Inspection", "zarrMaxAttributeBytes", 256 * 1024)),
                    Math.max(1024L, Cnf.at("Inspection", "zarrMaxTotalAttributeBytes", 4L * 1024 * 1024)),
                    Math.max(1, Cnf.at("Inspection", "zarrMaxDepth", 16)),
                    Math.max(1, Cnf.at("Inspection", "zarrMaxListing", 10_000)));
        }
    }

    /** A node (group or array) found in the store. */
    private record Node(String path, JsonNode definition, JsonNode attributes, boolean array) {
    }

    private static final class Walk {
        private final InspectionStore store;
        private final Consumer consumer;
        private final Limits limits = Limits.get();
        /** The root markers only: they are read to detect the version and again to build the root node. */
        private final Map<String, InspectionStore.Content> cache = new LinkedHashMap<>();
        private final Set<String> missing = new java.util.HashSet<>();
        private long bytesRead;
        private long attributeBytes;
        private boolean limited;
        private boolean degraded;
        private int version;
        private boolean consolidated;

        Walk(final InspectionStore store, final Consumer consumer) {
            this.store = store;
            this.consumer = consumer;
        }

        /** Reads and parses a metadata file, null if it does not exist or cannot be used. */
        private JsonNode json(final String path, final int maxBytes) throws IOException {
            var content = cache.get(path);
            if (content == null) {
                if (missing.contains(path)) {
                    return null;
                }
                if (bytesRead >= limits.totalBytes) {
                    limited = true;
                    return null;
                }
                content = store.read(path, (int) Math.min(maxBytes, limits.totalBytes - bytesRead));
                if (content == null) {
                    missing.add(path);
                    return null;
                }
                bytesRead += content.bytes().length;
                if (MARKERS.contains(path)) {
                    cache.put(path, content);
                }
            }
            if (content.truncated()) {
                limited = true;
                degraded = true;
                return null;
            }
            try {
                return JSON.readTree(content.bytes());
            } catch (final IOException failure) {
                degraded = true;
                return null;
            }
        }

        private JsonNode json(final String path) throws IOException {
            return json(path, limits.fileBytes);
        }

        private static String join(final String directory, final String name) {
            return directory.isEmpty() ? name : directory + "/" + name;
        }

        void run() throws IOException {
            final var nodes = new ArrayList<Node>();
            final var v3 = json("zarr.json");
            if (v3 != null) {
                if (v3.path("zarr_format").asInt() != 3) {
                    throw new InvalidFormat("Unsupported Zarr metadata version");
                }
                version = 3;
                discoverV3(v3, nodes);
            } else {
                final var group = json(".zgroup");
                final var array = group == null ? json(".zarray") : null;
                if (group == null && array == null) {
                    if (degraded) {
                        throw new InvalidFormat("Invalid Zarr metadata");
                    }
                    throw new UnsupportedFormat("Not a Zarr store");
                }
                version = 2;
                final var format = (group != null ? group : array).path("zarr_format").asInt();
                if (format != 2) {
                    throw new InvalidFormat("Unsupported Zarr metadata version");
                }
                discoverV2(group != null, nodes);
            }
            emit(nodes);
        }

        // ---------------------------------------------------------------- version 3

        private void discoverV3(final JsonNode root, final List<Node> nodes) throws IOException {
            final var consolidatedNode = root.path("consolidated_metadata");
            if (consolidatedNode.isObject() && "inline".equals(consolidatedNode.path("kind").asText("inline"))
                    && consolidatedNode.path("metadata").isObject()) {
                consolidated = true;
                final var sorted = new TreeMap<String, JsonNode>();
                consolidatedNode.path("metadata").fields().forEachRemaining(e -> sorted.put(e.getKey(), e.getValue()));
                nodes.add(v3Node("", root));
                for (final var entry : sorted.entrySet()) {
                    if (nodes.size() >= limits.nodes || !validPath(entry.getKey())) {
                        limited |= nodes.size() >= limits.nodes;
                        continue;
                    }
                    nodes.add(v3Node(entry.getKey(), entry.getValue()));
                }
                return;
            }
            final var queue = new ArrayDeque<Object[]>();
            queue.add(new Object[] { "", root, 0 });
            while (!queue.isEmpty()) {
                final var item = queue.poll();
                final var path = (String) item[0];
                final var definition = (JsonNode) item[1];
                final var depth = (int) item[2];
                final var node = v3Node(path, definition);
                nodes.add(node);
                if (node.array() || !"group".equals(definition.path("node_type").asText())) {
                    continue;
                }
                for (final var child : children(path, depth)) {
                    if (nodes.size() + queue.size() >= limits.nodes) {
                        limited = true;
                        break;
                    }
                    final var childPath = join(path, child);
                    final var childDefinition = json(join(childPath, "zarr.json"));
                    if (childDefinition != null && childDefinition.isObject()) {
                        queue.add(new Object[] { childPath, childDefinition, depth + 1 });
                    }
                }
            }
        }

        private static Node v3Node(final String path, final JsonNode definition) {
            return new Node(path, definition, definition.path("attributes"),
                    "array".equals(definition.path("node_type").asText()));
        }

        // ---------------------------------------------------------------- version 2

        private void discoverV2(final boolean rootIsGroup, final List<Node> nodes) throws IOException {
            if (rootIsGroup) {
                final var meta = json(".zmetadata", Math.max(limits.fileBytes, 8 * 1024 * 1024));
                if (meta != null && meta.path("metadata").isObject()) {
                    consolidated = true;
                    consolidatedV2(meta.path("metadata"), nodes);
                    return;
                }
            }
            final var queue = new ArrayDeque<Object[]>();
            queue.add(new Object[] { "", 0 });
            while (!queue.isEmpty()) {
                final var item = queue.poll();
                final var path = (String) item[0];
                final var depth = (int) item[1];
                final var array = json(join(path, ".zarray"));
                if (array != null) {
                    nodes.add(new Node(path, array, json(join(path, ".zattrs")), true));
                    continue;
                }
                final var group = json(join(path, ".zgroup"));
                if (group == null) {
                    if (path.isEmpty()) {
                        nodes.add(new Node(path, null, null, false));
                    }
                    continue;
                }
                nodes.add(new Node(path, group, json(join(path, ".zattrs")), false));
                for (final var child : children(path, depth)) {
                    if (nodes.size() + queue.size() >= limits.nodes) {
                        limited = true;
                        break;
                    }
                    queue.add(new Object[] { join(path, child), depth + 1 });
                }
            }
        }

        private void consolidatedV2(final JsonNode metadata, final List<Node> nodes) {
            final var definitions = new TreeMap<String, JsonNode>();
            final var arrays = new TreeMap<String, Boolean>();
            final var attributes = new TreeMap<String, JsonNode>();
            metadata.fields().forEachRemaining(entry -> {
                final var key = entry.getKey();
                final var slash = key.lastIndexOf('/');
                final var directory = slash < 0 ? "" : key.substring(0, slash);
                final var name = slash < 0 ? key : key.substring(slash + 1);
                if (!directory.isEmpty() && !validPath(directory)) {
                    return;
                }
                switch (name) {
                case ".zarray" -> {
                    definitions.put(directory, entry.getValue());
                    arrays.put(directory, true);
                }
                case ".zgroup" -> {
                    definitions.putIfAbsent(directory, entry.getValue());
                    arrays.putIfAbsent(directory, false);
                }
                case ".zattrs" -> attributes.put(directory, entry.getValue());
                default -> {
                }
                }
            });
            if (!definitions.containsKey("")) {
                degraded = true;
            }
            for (final var entry : definitions.entrySet()) {
                if (nodes.size() >= limits.nodes) {
                    limited = true;
                    break;
                }
                nodes.add(new Node(entry.getKey(), entry.getValue(), attributes.get(entry.getKey()),
                        arrays.get(entry.getKey())));
            }
        }

        // ---------------------------------------------------------------- common

        /** The sorted names of the directories of a group (never called for an array). */
        private List<String> children(final String path, final int depth) throws IOException {
            if (depth >= limits.depth) {
                limited = true;
                return List.of();
            }
            final var listing = store.list(path, limits.listing);
            if (listing == null) {
                return List.of();
            }
            if (listing.truncated()) {
                limited = true;
            }
            final var names = new ArrayList<String>();
            for (final var entry : listing.entries()) {
                if (entry.directory() && validName(entry.name())) {
                    names.add(entry.name());
                }
            }
            names.sort(Comparator.naturalOrder());
            return names;
        }

        private static boolean validName(final String name) {
            return name != null && !name.isEmpty() && name.length() <= 255 && !".".equals(name) && !"..".equals(name)
                    && name.chars().noneMatch(c -> c < 32 || c == 127 || c == '/' || c == '\\');
        }

        private static boolean validPath(final String path) {
            if (path.length() > 4096) {
                return false;
            }
            for (final var part : path.split("/", -1)) {
                if (!validName(part)) {
                    return false;
                }
            }
            return true;
        }

        private void emit(final List<Node> nodes) throws IOException {
            final var fields = new ArrayList<Map<String, Object>>();
            final var observations = new ArrayList<Observation>();
            var arrays = 0;
            var groups = 0;
            var chunkObjects = BigInteger.ZERO;
            var bytes = BigInteger.ZERO;
            var bytesComplete = true;
            Object rootAttributes = null;
            JsonNode rootAttributeNode = null;
            var index = 0;
            for (final var node : nodes) {
                if (node.definition() == null) {
                    continue;
                }
                final var metadata = new LinkedHashMap<String, Object>();
                final var shown = node.path().isEmpty() ? "/" : node.path();
                metadata.put("name", shown);
                metadata.put("nodeType", node.array() ? "array" : "group");
                metadata.put("zarrFormat", version);
                var codec = "-";
                var type = "-";
                var status = "supported";
                if (node.array()) {
                    arrays++;
                    final var detail = version == 2 ? arrayV2(node, metadata) : arrayV3(node, metadata);
                    type = detail.type;
                    codec = detail.codec;
                    if (detail.chunks != null) {
                        chunkObjects = chunkObjects.add(detail.chunks);
                    }
                    if (detail.bytes != null) {
                        bytes = bytes.add(detail.bytes);
                    } else {
                        bytesComplete = false;
                    }
                    if (!detail.complete) {
                        status = "unknown";
                    }
                } else {
                    groups++;
                }
                final var attributes = attributes(node, metadata);
                if (attributes == null && node.attributes() != null && !node.attributes().isEmpty()) {
                    status = "unknown";
                }
                if (node.path().isEmpty()) {
                    rootAttributeNode = node.attributes();
                    rootAttributes = metadata.get("attributes");
                }
                final var field = new LinkedHashMap<String, Object>();
                field.put("index", ++index);
                field.put("metadata", metadata);
                fields.add(field);
                observations.add(new Observation(Map.of("format", "zarr", "kind", node.array() ? "array" : "group",
                        "type", type, "codec", codec), status));
            }
            if (fields.isEmpty()) {
                throw new InvalidFormat("Invalid Zarr metadata");
            }
            final var metadata = new LinkedHashMap<String, Object>();
            metadata.put("format", "zarr");
            metadata.put("zarrFormat", version);
            metadata.put("consolidatedMetadata", consolidated);
            metadata.put("groups", groups);
            metadata.put("arrays", arrays);
            metadata.put("expectedChunkObjects", saturate(chunkObjects));
            metadata.put("uncompressedBytes", bytesComplete ? saturate(bytes) : null);
            metadata.put("metadataBytesRead", bytesRead);
            if (rootAttributes != null) {
                metadata.put("attributes", rootAttributes);
            }
            final var dataset = dataset(rootAttributeNode);
            if (dataset != null) {
                metadata.put("dataset", dataset);
            }
            final var coordinateArrays = new ArrayList<ZarrCoordinates.Array>();
            for (final var node : nodes) {
                if (node.array() && node.definition() != null) {
                    coordinateArrays.add(new ZarrCoordinates.Array(node.path(), node.definition(), node.attributes()));
                }
            }
            final var extent = ZarrCoordinates.extent(store, version, coordinateArrays);
            if (extent != null) {
                metadata.put("coordinateExtent", extent);
            }
            metadata.put("scope", "metadata files and the chunks of the latitude and longitude coordinate arrays"
                    + " (read within a small limit); other chunks are not read and array directories are not listed");
            final var record = new LinkedHashMap<String, Object>();
            record.put("metadata", metadata);
            record.put("fields", fields);
            if (degraded || limited) {
                observations.replaceAll(item -> new Observation(item.identity(), "unknown"));
            }
            consumer.accept(record, observations);
            if (limited) {
                throw new Partial("Zarr metadata limit reached");
            }
            if (degraded) {
                throw new Partial("Some Zarr metadata could not be read");
            }
        }

        private static Object saturate(final BigInteger value) {
            return value.bitLength() < 63 ? (Object) value.longValue() : null;
        }

        /** Bounded attributes of a node, null if omitted. */
        private Map<String, Object> attributes(final Node node, final Map<String, Object> metadata) {
            final var attributes = node.attributes();
            if (attributes == null || attributes.isMissingNode() || attributes.isNull() || attributes.isEmpty()) {
                return Map.of();
            }
            final var size = attributes.toString().length();
            if (size > limits.attributeBytes || attributeBytes + size > limits.totalAttributeBytes) {
                degraded = true;
                final var omitted = new LinkedHashMap<String, Object>();
                omitted.put("omitted", "attributes exceed the inspection capture limit");
                omitted.put("bytes", size);
                metadata.put("attributes", omitted);
                return null;
            }
            attributeBytes += size;
            final var converted = JSON.convertValue(attributes,
                    new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {
                    });
            metadata.put("attributes", converted);
            return converted;
        }

        /** What is known of an array. */
        private static final class Detail {
            String type = "-";
            String codec = "-";
            BigInteger chunks;
            BigInteger bytes;
            boolean complete = true;
        }

        private Detail arrayV2(final Node node, final Map<String, Object> metadata) {
            final var definition = node.definition();
            final var detail = new Detail();
            final var shape = longs(definition.path("shape"));
            final var chunks = longs(definition.path("chunks"));
            metadata.put("shape", shape);
            metadata.put("chunks", chunks);
            detail.type = definition.path("dtype").isTextual() ? definition.path("dtype").asText()
                    : definition.path("dtype").toString();
            metadata.put("dtype", detail.type);
            metadata.put("order", definition.path("order").asText(null));
            metadata.put("fillValue", scalar(definition.path("fill_value")));
            final var compressor = definition.path("compressor");
            detail.codec = compressor.isObject() ? compressor.path("id").asText("unknown") : "none";
            metadata.put("compressor", compressor.isNull() || compressor.isMissingNode() ? null
                    : JSON.convertValue(compressor, Object.class));
            metadata.put("filters", definition.path("filters").isArray() && !definition.path("filters").isEmpty()
                    ? JSON.convertValue(definition.path("filters"), Object.class) : "none");
            if (definition.has("dimension_separator")) {
                metadata.put("dimensionSeparator", definition.path("dimension_separator").asText());
            }
            final var dimensions = node.attributes() == null ? null : node.attributes().path("_ARRAY_DIMENSIONS");
            if (dimensions != null && dimensions.isArray()) {
                metadata.put("dimensions", JSON.convertValue(dimensions, Object.class));
            }
            detail.chunks = chunkCount(shape, chunks);
            metadata.put("expectedChunkObjects", detail.chunks == null ? null : saturate(detail.chunks));
            final var size = itemSizeV2(detail.type);
            detail.bytes = size == null ? null : product(shape, size);
            metadata.put("uncompressedBytes", detail.bytes == null ? null : saturate(detail.bytes));
            detail.complete = shape != null && chunks != null;
            return detail;
        }

        private Detail arrayV3(final Node node, final Map<String, Object> metadata) {
            final var definition = node.definition();
            final var detail = new Detail();
            final var shape = longs(definition.path("shape"));
            metadata.put("shape", shape);
            final var grid = definition.path("chunk_grid");
            final var chunks = "regular".equals(grid.path("name").asText())
                    ? longs(grid.path("configuration").path("chunk_shape")) : null;
            metadata.put("chunks", chunks);
            if (chunks == null) {
                metadata.put("chunkGrid", grid.path("name").asText(null));
            }
            final var dataType = definition.path("data_type");
            detail.type = dataType.isTextual() ? dataType.asText() : dataType.path("name").asText("-");
            metadata.put("dtype", detail.type);
            metadata.put("fillValue", scalar(definition.path("fill_value")));
            final var names = new ArrayList<String>();
            final var codecs = new ArrayList<Object>();
            for (final var codec : definition.path("codecs")) {
                names.add(codec.isTextual() ? codec.asText() : codec.path("name").asText("unknown"));
                codecs.add(JSON.convertValue(codec, Object.class));
            }
            metadata.put("codecs", codecs);
            detail.codec = names.isEmpty() ? "none" : String.join("+", names);
            if (detail.codec.length() > 64) {
                detail.codec = detail.codec.substring(0, 64);
            }
            final var keys = definition.path("chunk_key_encoding");
            if (keys.isObject()) {
                metadata.put("chunkKeyEncoding", JSON.convertValue(keys, Object.class));
            }
            if (definition.path("dimension_names").isArray()) {
                metadata.put("dimensions", JSON.convertValue(definition.path("dimension_names"), Object.class));
            }
            detail.chunks = chunkCount(shape, chunks);
            metadata.put("expectedChunkObjects", detail.chunks == null ? null : saturate(detail.chunks));
            final var size = V3_SIZES.get(detail.type);
            detail.bytes = size == null ? null : product(shape, size);
            metadata.put("uncompressedBytes", detail.bytes == null ? null : saturate(detail.bytes));
            detail.complete = shape != null && chunks != null;
            return detail;
        }

        private static List<Long> longs(final JsonNode node) {
            if (!node.isArray()) {
                return null;
            }
            final var values = new ArrayList<Long>();
            for (final var value : node) {
                if (!value.canConvertToLong() || value.asLong() < 0) {
                    return null;
                }
                values.add(value.asLong());
            }
            return values;
        }

        private static Object scalar(final JsonNode node) {
            if (node.isMissingNode() || node.isNull()) {
                return null;
            }
            if (node.isNumber() || node.isBoolean() || node.isTextual()) {
                return JSON.convertValue(node, Object.class);
            }
            return node.toString().length() > 200 ? "(too large)" : node.toString();
        }

        private static BigInteger chunkCount(final List<Long> shape, final List<Long> chunks) {
            if (shape == null || chunks == null || shape.size() != chunks.size()) {
                return null;
            }
            var count = BigInteger.ONE;
            for (var i = 0; i < shape.size(); i++) {
                if (chunks.get(i) <= 0) {
                    return null;
                }
                count = count.multiply(BigInteger.valueOf((shape.get(i) + chunks.get(i) - 1) / chunks.get(i)));
            }
            return count;
        }

        private static BigInteger product(final List<Long> shape, final long itemSize) {
            if (shape == null) {
                return null;
            }
            var total = BigInteger.valueOf(itemSize);
            for (final var value : shape) {
                total = total.multiply(BigInteger.valueOf(value));
            }
            return total;
        }

        private static Integer itemSizeV2(final String type) {
            final var match = V2_TYPE.matcher(type);
            if (!match.matches()) {
                return null;
            }
            final var size = Integer.parseInt(match.group(2));
            return switch (match.group(1)) {
            case "b", "i", "u", "f", "c", "S", "V", "M", "m" -> size;
            case "U" -> size * 4;
            default -> null;
            };
        }

        /** A few well known attributes of the datasets written by Anemoi, when the root has them. */
        private static Map<String, Object> dataset(final JsonNode attributes) {
            if (attributes == null || !attributes.has("start_date") || !attributes.has("end_date")
                    || !attributes.path("variables").isArray()) {
                return null;
            }
            final var dataset = new LinkedHashMap<String, Object>();
            for (final var key : List.of("start_date", "end_date", "frequency", "resolution", "licence", "attribution",
                    "version", "uuid")) {
                final var value = attributes.path(key);
                if (value.isTextual() && value.asText().length() <= 200) {
                    dataset.put(key, value.asText());
                }
            }
            dataset.put("variables", attributes.path("variables").size());
            if (attributes.path("missing_dates").isArray()) {
                dataset.put("missing_dates", attributes.path("missing_dates").size());
            }
            dataset.put("source", "declared in the attributes of the store, not verified");
            return dataset;
        }
    }
}
