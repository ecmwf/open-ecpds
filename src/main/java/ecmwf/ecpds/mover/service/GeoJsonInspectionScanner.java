// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PushbackInputStream;
import java.io.Reader;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import com.fasterxml.jackson.core.JsonParseException;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.core.exc.StreamConstraintsException;
import com.fasterxml.jackson.core.io.JsonEOFException;

import ecmwf.common.technical.Cnf;

/**
 * Streaming GeoJSON (RFC 7946) summary: top-level type, geometry histogram, property keys, declared and computed
 * bounding boxes and a small preview of feature bounding boxes. Nothing is buffered except the counters.
 */
final class GeoJsonInspectionScanner implements InspectionScanner {
    private static final Set<String> GEOMETRIES = Set.of("Point", "MultiPoint", "LineString", "MultiLineString",
            "Polygon", "MultiPolygon", "GeometryCollection");
    private static final String[] TYPES = { "string", "number", "boolean", "null", "object", "array" };
    private static final int MAX_LEVEL = 8;
    private static final int MAX_FOREIGN = 50;
    private static final int MAX_GEOMETRY_TYPES = 20;
    private static final int NAME_CHARS = 80;

    record Limits(long maxBytes, long maxCoordinates, int maxProperties, int maxPreview, int maxNesting,
            int maxString) {
        static Limits fromConfiguration() {
            return new Limits(Math.max(1024L, Cnf.at("Inspection", "geojsonMaxBytes", 64L * 1024 * 1024)),
                    Math.max(1L, Cnf.at("Inspection", "geojsonMaxCoordinates", 5_000_000L)),
                    Math.max(1, Cnf.at("Inspection", "geojsonMaxProperties", 500)),
                    Math.max(0, Math.min(1000, Cnf.at("Inspection", "geojsonMaxPreview", 200))),
                    Math.max(1, Math.min(1000, Cnf.at("Inspection", "geojsonMaxNesting", 100))),
                    Math.max(1000, Cnf.at("Inspection", "geojsonMaxStringLength", 1_000_000)));
        }
    }

    private final Limits limits;

    GeoJsonInspectionScanner() {
        this(Limits.fromConfiguration());
    }

    GeoJsonInspectionScanner(final Limits limits) {
        this.limits = limits;
    }

    /** Raised when the coordinate budget is exhausted. */
    private static final class BudgetExhausted extends IOException {
        private static final long serialVersionUID = 1L;

        BudgetExhausted() {
            super("budget");
        }
    }

    private static final class Acc {
        long count;
        double minX = Double.POSITIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY;
        double maxY = Double.NEGATIVE_INFINITY;

        void add(final double x, final double y) {
            count++;
            if (x < minX) {
                minX = x;
            }
            if (x > maxX) {
                maxX = x;
            }
            if (y < minY) {
                minY = y;
            }
            if (y > maxY) {
                maxY = y;
            }
        }

        void merge(final Acc other) {
            if (other.count > 0) {
                count += other.count;
                minX = Math.min(minX, other.minX);
                minY = Math.min(minY, other.minY);
                maxX = Math.max(maxX, other.maxX);
                maxY = Math.max(maxY, other.maxY);
            }
        }

        String box() {
            return StructuredText.num(minX) + "," + StructuredText.num(minY) + "," + StructuredText.num(maxX) + ","
                    + StructuredText.num(maxY);
        }
    }

    private record Obj(String type, Acc acc, String geometryType) {
    }

    private enum Ctx {
        ROOT, FEATURE, GEOMETRY
    }

    /** State of one scan. */
    private final class Run {
        final JsonParser p;
        final Acc global = new Acc();
        final Map<String, Long> geometries = new TreeMap<>();
        final Map<String, long[]> properties = new LinkedHashMap<>();
        final Set<String> foreign = new LinkedHashSet<>();
        final List<Map<String, Object>> preview = new ArrayList<>();
        long features;
        long nullGeometries;
        long ids;
        long invalidFeatures;
        boolean propertiesTruncated;
        boolean geometryTypesTruncated;
        boolean outOfRange;
        String rootType;
        String declaredBbox;
        String crs;
        long tick;

        Run(final JsonParser p) {
            this.p = p;
        }

        void skip(final JsonToken t) throws IOException {
            if (t == JsonToken.START_OBJECT || t == JsonToken.START_ARRAY) {
                p.skipChildren();
            }
        }

        Obj object(final Ctx ctx, final int level) throws IOException {
            final Acc acc = new Acc();
            String type = null;
            String geometryType = null;
            for (JsonToken t = p.nextToken(); t != JsonToken.END_OBJECT; t = p.nextToken()) {
                if (t != JsonToken.FIELD_NAME) {
                    throw new JsonParseException(p, "Unexpected token");
                }
                if ((++tick & 1023) == 0) {
                    StructuredText.checkInterrupt();
                }
                final String name = p.currentName();
                final JsonToken v = p.nextToken();
                switch (name) {
                case "type" -> {
                    if (v == JsonToken.VALUE_STRING) {
                        type = StructuredText.clip(p.getText(), 40);
                        if (ctx == Ctx.ROOT) {
                            rootType = type;
                            if (!"Feature".equals(type) && !"FeatureCollection".equals(type)
                                    && !GEOMETRIES.contains(type)) {
                                throw new UnsupportedFormat("Not a GeoJSON document: unknown top-level type");
                            }
                        }
                    } else {
                        skip(v);
                    }
                }
                case "coordinates" -> {
                    if (v == JsonToken.START_ARRAY) {
                        coordinates(acc);
                    } else {
                        skip(v);
                    }
                }
                case "geometries" -> {
                    if (v == JsonToken.START_ARRAY) {
                        for (JsonToken g = p.nextToken(); g != JsonToken.END_ARRAY; g = p.nextToken()) {
                            if (g == JsonToken.START_OBJECT && level < MAX_LEVEL) {
                                acc.merge(object(Ctx.GEOMETRY, level + 1).acc());
                            } else {
                                skip(g);
                            }
                        }
                    } else {
                        skip(v);
                    }
                }
                case "geometry" -> {
                    if (v == JsonToken.VALUE_NULL) {
                        nullGeometries++;
                    } else if (v == JsonToken.START_OBJECT && level < MAX_LEVEL) {
                        final Obj g = object(Ctx.GEOMETRY, level + 1);
                        acc.merge(g.acc());
                        geometryType = g.type();
                    } else {
                        skip(v);
                    }
                }
                case "features" -> {
                    if (v == JsonToken.START_ARRAY) {
                        for (JsonToken f = p.nextToken(); f != JsonToken.END_ARRAY; f = p.nextToken()) {
                            if (f == JsonToken.START_OBJECT && level < MAX_LEVEL) {
                                final Obj feature = object(Ctx.FEATURE, level + 1);
                                features++;
                                if (!"Feature".equals(feature.type())) {
                                    invalidFeatures++;
                                }
                                acc.merge(feature.acc());
                                if (preview.size() < limits.maxPreview() && feature.acc().count > 0) {
                                    preview.add(previewOf(feature.geometryType(), feature.acc()));
                                }
                            } else {
                                invalidFeatures++;
                                skip(f);
                            }
                        }
                    } else {
                        skip(v);
                    }
                }
                case "properties" -> {
                    if (v == JsonToken.START_OBJECT) {
                        properties();
                    } else {
                        skip(v);
                    }
                }
                case "bbox" -> {
                    if (v == JsonToken.START_ARRAY && ctx == Ctx.ROOT) {
                        declaredBbox = bbox();
                    } else {
                        skip(v);
                    }
                }
                case "crs" -> crs(v);
                case "id" -> {
                    ids++;
                    skip(v);
                }
                default -> {
                    if (foreign.size() < MAX_FOREIGN) {
                        foreign.add(StructuredText.clip(name, NAME_CHARS));
                    }
                    skip(v);
                }
                }
            }
            if (ctx == Ctx.GEOMETRY && type != null) {
                count(type);
            }
            return new Obj(type, acc, geometryType);
        }

        void count(final String type) {
            final String key = geometries.containsKey(type) || geometries.size() < MAX_GEOMETRY_TYPES ? type
                    : "(other)";
            if (key.equals("(other)")) {
                geometryTypesTruncated = true;
            }
            geometries.merge(key, 1L, Long::sum);
        }

        Map<String, Object> previewOf(final String type, final Acc acc) {
            final Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("type", type == null ? "unknown" : type);
            entry.put("bbox", List.of(acc.minX, acc.minY, acc.maxX, acc.maxY));
            return entry;
        }

        void properties() throws IOException {
            for (JsonToken t = p.nextToken(); t != JsonToken.END_OBJECT; t = p.nextToken()) {
                final String name = StructuredText.clip(p.currentName(), NAME_CHARS);
                final JsonToken v = p.nextToken();
                long[] counts = properties.get(name);
                if (counts == null && properties.size() < limits.maxProperties()) {
                    counts = new long[TYPES.length];
                    properties.put(name, counts);
                } else if (counts == null) {
                    propertiesTruncated = true;
                }
                if (counts != null) {
                    counts[switch (v) {
                    case VALUE_STRING -> 0;
                    case VALUE_NUMBER_INT, VALUE_NUMBER_FLOAT -> 1;
                    case VALUE_TRUE, VALUE_FALSE -> 2;
                    case VALUE_NULL -> 3;
                    case START_OBJECT -> 4;
                    default -> 5;
                    }]++;
                }
                skip(v);
            }
        }

        String bbox() throws IOException {
            final List<String> numbers = new ArrayList<>();
            for (JsonToken t = p.nextToken(); t != JsonToken.END_ARRAY; t = p.nextToken()) {
                if (t.isNumeric() && numbers.size() < 6) {
                    numbers.add(StructuredText.num(p.getDoubleValue()));
                } else {
                    skip(t);
                }
            }
            return String.join(",", numbers);
        }

        void crs(final JsonToken v) throws IOException {
            if (v == JsonToken.VALUE_NULL) {
                crs = "null";
                return;
            }
            if (v != JsonToken.START_OBJECT) {
                skip(v);
                return;
            }
            for (JsonToken t = p.nextToken(); t != JsonToken.END_OBJECT; t = p.nextToken()) {
                final String name = p.currentName();
                final JsonToken value = p.nextToken();
                if ("properties".equals(name) && value == JsonToken.START_OBJECT) {
                    for (JsonToken q = p.nextToken(); q != JsonToken.END_OBJECT; q = p.nextToken()) {
                        final String inner = p.currentName();
                        final JsonToken iv = p.nextToken();
                        if ("name".equals(inner) && iv == JsonToken.VALUE_STRING) {
                            crs = StructuredText.clip(p.getText(), 120);
                        } else {
                            skip(iv);
                        }
                    }
                } else {
                    skip(value);
                }
            }
        }

        /** Walks the nested arrays of a "coordinates" member; the opening bracket has been consumed. */
        void coordinates(final Acc acc) throws IOException {
            int depth = 1;
            JsonToken pending = p.nextToken();
            if (pending != null && pending.isNumeric()) {
                position(acc);
                return;
            }
            while (depth > 0) {
                final JsonToken t = pending != null ? pending : p.nextToken();
                pending = null;
                if (t == null) {
                    throw new JsonEOFException(p, null, "end");
                }
                switch (t) {
                case START_ARRAY -> {
                    final JsonToken n = p.nextToken();
                    if (n != null && n.isNumeric()) {
                        position(acc);
                    } else {
                        depth++;
                        pending = n;
                    }
                }
                case END_ARRAY -> depth--;
                case START_OBJECT -> p.skipChildren();
                default -> {
                    // scalar in coordinates: ignored
                }
                }
            }
        }

        /** Current token is the first number of a position. */
        void position(final Acc acc) throws IOException {
            if (global.count >= limits.maxCoordinates()) {
                throw new BudgetExhausted();
            }
            if ((++tick & 4095) == 0) {
                StructuredText.checkInterrupt();
            }
            final double x = p.getDoubleValue();
            JsonToken t = p.nextToken();
            if (t != null && t.isNumeric()) {
                final double y = p.getDoubleValue();
                if (Math.abs(x) > 180 || Math.abs(y) > 90) {
                    outOfRange = true;
                }
                acc.add(x, y);
                global.add(x, y);
                t = p.nextToken();
            }
            while (t != JsonToken.END_ARRAY) {
                if (t == null) {
                    throw new JsonEOFException(p, null, "end");
                }
                skip(t);
                t = p.nextToken();
            }
        }
    }

    @Override
    public void scan(final InputStream input, final Consumer consumer) throws IOException {
        final StructuredText.Counted counted = new StructuredText.Counted(input, limits.maxBytes(), 0);
        final PushbackInputStream source = new PushbackInputStream(counted, StructuredText.SAMPLE);
        final StructuredText.Sniff sniff = StructuredText.sniff(StructuredText.peek(source));
        if (!sniff.supported()) {
            throw new UnsupportedFormat("GeoJSON inspection supports UTF-8 and UTF-16 text only");
        }
        if (sniff.first() != '{') {
            throw new UnsupportedFormat("Not a GeoJSON document: it must start with an object");
        }
        Reader reader = null;
        if (sniff.charset() != StandardCharsets.UTF_8) {
            if (sniff.bom()) {
                source.skipNBytes(2);
            }
            reader = new InputStreamReader(source, sniff.charset().newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT));
        }
        String problem = null;
        boolean constraint = false;
        boolean budget = false;
        boolean complete = false;
        final Run run;
        try (JsonParser p = reader == null
                ? StructuredText.jsonFactory(limits.maxNesting(), limits.maxString()).createParser(source)
                : StructuredText.jsonFactory(limits.maxNesting(), limits.maxString()).createParser(reader)) {
            run = new Run(p);
            try {
                if (p.nextToken() != JsonToken.START_OBJECT) {
                    throw new UnsupportedFormat("Not a GeoJSON document: it must start with an object");
                }
                final Obj root = run.object(Ctx.ROOT, 0);
                complete = true;
                if (root.type() == null) {
                    throw new UnsupportedFormat("Not a GeoJSON document: the top-level type is missing");
                }
                if (GEOMETRIES.contains(root.type())) {
                    run.count(root.type());
                    if (run.preview.size() < limits.maxPreview() && root.acc().count > 0) {
                        run.preview.add(run.previewOf(root.type(), root.acc()));
                    }
                } else if ("Feature".equals(root.type())) {
                    run.features++;
                    if (run.preview.size() < limits.maxPreview() && root.acc().count > 0) {
                        run.preview.add(run.previewOf(root.geometryType(), root.acc()));
                    }
                }
            } catch (final StreamConstraintsException limit) {
                constraint = true;
            } catch (final BudgetExhausted exhausted) {
                budget = true;
            } catch (final JsonEOFException eof) {
                if (!counted.stopped()) {
                    problem = "JSON document is truncated";
                }
            } catch (final JsonParseException invalid) {
                if (!counted.stopped()) {
                    final var location = invalid.getLocation();
                    problem = "Malformed JSON near line " + (location == null ? 0 : location.getLineNr()) + ", column "
                            + (location == null ? 0 : location.getColumnNr());
                }
            } catch (final java.nio.charset.CharacterCodingException invalid) {
                problem = "Invalid UTF-16 text in GeoJSON";
            } catch (final UnsupportedFormat e) {
                throw e;
            } catch (final IOException io) {
                if (!counted.stopped() || Thread.currentThread().isInterrupted()) {
                    throw io;
                }
            }
        }
        if (run.rootType == null && !complete) {
            if (problem != null) {
                throw new InvalidFormat(problem);
            }
            throw new UnsupportedFormat("Not a GeoJSON document: the top-level type is missing");
        }
        final boolean partial = !complete && problem == null;
        emit(run, counted.bytes(), sniff.encoding(), partial, consumer);
        if (problem != null) {
            throw new InvalidFormat(problem);
        }
        if (budget) {
            throw new Partial("GeoJSON coordinate limit reached; summary so far");
        }
        if (constraint) {
            throw new Partial("GeoJSON value exceeds the nesting, string or number length limit; summary so far");
        }
        if (counted.capped) {
            throw new Partial("GeoJSON inspection stopped at the input size limit; summary so far");
        }
        if (partial) {
            throw new Partial("GeoJSON document is incomplete; summary so far");
        }
    }

    private void emit(final Run run, final long bytes, final String encoding, final boolean partial,
            final Consumer consumer) throws IOException {
        final List<Map<String, Object>> fields = new ArrayList<>();
        final List<Observation> observations = new ArrayList<>();
        int index = 0;
        for (final var e : run.geometries.entrySet()) {
            index++;
            final Map<String, String> meta = new LinkedHashMap<>();
            meta.put("kind", "geometryType");
            meta.put("name", e.getKey());
            meta.put("count", Long.toString(e.getValue()));
            fields.add(field(index, meta));
            observations.add(new Observation(StructuredText.identity("geojson", "geometry", e.getKey()), "supported",
                    index, null, null));
        }
        for (final var e : run.properties.entrySet()) {
            index++;
            final List<String> types = new ArrayList<>();
            long total = 0;
            for (int i = 0; i < TYPES.length; i++) {
                if (e.getValue()[i] > 0) {
                    types.add(TYPES[i] + ":" + e.getValue()[i]);
                    total += e.getValue()[i];
                }
            }
            final Map<String, String> meta = new LinkedHashMap<>();
            meta.put("kind", "property");
            meta.put("name", e.getKey());
            meta.put("types", String.join(", ", types));
            meta.put("count", Long.toString(total));
            fields.add(field(index, meta));
            for (int i = 0; i < TYPES.length; i++) {
                if (e.getValue()[i] > 0) {
                    observations.add(new Observation(StructuredText.identity("geojson", "property", TYPES[i]),
                            "supported", index, null, null));
                }
            }
        }
        final Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("format", "GeoJSON");
        metadata.put("encoding", encoding);
        metadata.put("topLevelType", run.rootType == null ? "unknown" : run.rootType);
        metadata.put("features", Long.toString(run.features));
        if (run.invalidFeatures > 0) {
            metadata.put("invalidFeatures", Long.toString(run.invalidFeatures));
        }
        final List<String> histogram = new ArrayList<>();
        run.geometries.forEach((k, v) -> histogram.add(k + ":" + v));
        metadata.put("geometryTypes", String.join(", ", histogram));
        metadata.put("nullGeometries", Long.toString(run.nullGeometries));
        metadata.put("coordinates", Long.toString(run.global.count));
        if (run.declaredBbox != null) {
            metadata.put("declaredBbox", run.declaredBbox);
        }
        if (run.global.count > 0) {
            metadata.put("computedBbox", run.global.box());
        }
        if (run.outOfRange) {
            metadata.put("coordinatesOutsideWgs84Range", "true");
        }
        if (run.crs != null) {
            metadata.put("crs", run.crs);
        }
        metadata.put("featuresWithId", Long.toString(run.ids));
        if (!run.foreign.isEmpty()) {
            metadata.put("foreignMembers", String.join(", ", run.foreign));
        }
        metadata.put("propertyKeys", Integer.toString(run.properties.size()));
        if (run.propertiesTruncated) {
            metadata.put("propertiesTruncated", "true");
        }
        if (run.geometryTypesTruncated) {
            metadata.put("geometryTypesTruncated", "true");
        }
        metadata.put("previewFeatures", Integer.toString(run.preview.size()));
        metadata.put("bytesRead", Long.toString(bytes));
        if (partial) {
            metadata.put("partial", "true");
        }
        metadata.put("scope",
                "Property and member names, the CRS name and coordinate extents are shown; "
                        + "property values are not. Preview limited to " + limits.maxPreview() + " features; at most "
                        + limits.maxCoordinates() + " coordinates are processed");
        final Map<String, Object> record = new LinkedHashMap<>();
        record.put("metadata", metadata);
        record.put("fields", fields);
        record.put("preview", run.preview);
        consumer.accept(record, observations);
    }

    private static Map<String, Object> field(final int index, final Map<String, String> meta) {
        final Map<String, Object> field = new LinkedHashMap<>();
        field.put("index", index);
        field.put("metadata", meta);
        return field;
    }
}
