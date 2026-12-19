// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PushbackInputStream;
import java.io.Reader;
import java.nio.charset.CodingErrorAction;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.core.JsonParseException;
import com.fasterxml.jackson.core.io.JsonEOFException;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.core.exc.StreamConstraintsException;

import ecmwf.common.technical.Cnf;

/**
 * Streaming JSON / JSON Lines structure summary: key paths with types, counts and ranges. The file is never loaded into
 * a tree; memory is bounded by the number of distinct paths.
 */
final class JsonInspectionScanner implements InspectionScanner {
    private static final String[] TYPES = { "object", "array", "string", "integer", "number", "boolean", "null" };
    private static final int MAX_SAMPLES = 3;
    private static final int SAMPLE_CHARS = 80;
    private static final int KEY_CHARS = 80;
    private static final int DUPLICATE_TRACKING = 64;

    record Limits(long maxBytes, int maxPaths, int maxPathDepth, int maxNesting, int maxString) {
        static Limits fromConfiguration() {
            return new Limits(Math.max(1024L, Cnf.at("Inspection", "jsonMaxBytes", 64L * 1024 * 1024)),
                    Math.max(1, Cnf.at("Inspection", "jsonMaxPaths", 2000)),
                    Math.max(1, Math.min(100, Cnf.at("Inspection", "jsonMaxPathDepth", 8))),
                    Math.max(1, Math.min(1000, Cnf.at("Inspection", "jsonMaxNesting", 100))),
                    Math.max(1000, Cnf.at("Inspection", "jsonMaxStringLength", 1_000_000)));
        }
    }

    private final Limits limits;

    JsonInspectionScanner() {
        this(Limits.fromConfiguration());
    }

    JsonInspectionScanner(final Limits limits) {
        this.limits = limits;
    }

    /** One key path of the structure. */
    private static final class Node {
        final Node parent;
        final String segment;
        final int depth;
        final long[] types = new long[TYPES.length];
        long arrays;
        long minLength = Long.MAX_VALUE;
        long maxLength = -1;
        long numbers;
        double min = Double.POSITIVE_INFINITY;
        double max = Double.NEGATIVE_INFINITY;
        final List<String> samples = new ArrayList<>(MAX_SAMPLES);
        Map<String, Node> children;
        Node element;

        Node(final Node parent, final String segment, final int depth) {
            this.parent = parent;
            this.segment = segment;
            this.depth = depth;
        }

        String path() {
            if (parent == null) {
                return "$";
            }
            final String base = parent.path();
            if (segment == null) {
                return base + "[]";
            }
            return "$".equals(base) ? segment : base + "." + segment;
        }
    }

    private static final class Frame {
        boolean array;
        Node node;
        Node current;
        long length;
        final Set<String> keys = new HashSet<>();
        boolean track;
    }

    private final class State {
        int nodes = 1;
        boolean pathsTruncated;
        boolean depthTruncated;
        boolean duplicateKeys;

        Node child(final Node parent, final String key) {
            if (parent == null) {
                return null;
            }
            if (parent.children == null) {
                parent.children = new LinkedHashMap<>();
            }
            final String k = StructuredText.clip(key, KEY_CHARS);
            Node node = parent.children.get(k);
            if (node == null) {
                node = create(parent, k);
                if (node != null) {
                    parent.children.put(k, node);
                }
            }
            return node;
        }

        Node element(final Node parent) {
            if (parent == null) {
                return null;
            }
            if (parent.element == null) {
                parent.element = create(parent, null);
            }
            return parent.element;
        }

        private Node create(final Node parent, final String segment) {
            if (parent.depth + 1 > limits.maxPathDepth()) {
                depthTruncated = true;
                return null;
            }
            if (nodes >= limits.maxPaths()) {
                pathsTruncated = true;
                return null;
            }
            nodes++;
            return new Node(parent, segment, parent.depth + 1);
        }
    }

    @Override
    public void scan(final InputStream input, final Consumer consumer) throws IOException {
        final StructuredText.Counted counted = new StructuredText.Counted(input, limits.maxBytes(), 0);
        final PushbackInputStream source = new PushbackInputStream(counted, StructuredText.SAMPLE);
        final StructuredText.Sniff sniff = StructuredText.sniff(StructuredText.peek(source));
        if (!sniff.supported()) {
            throw new UnsupportedFormat("JSON inspection supports UTF-8 and UTF-16 text only");
        }
        if (sniff.first() != '{' && sniff.first() != '[') {
            throw new UnsupportedFormat("Not a JSON document: it must start with an object or an array");
        }
        final Reader reader = sniff.charset() == java.nio.charset.StandardCharsets.UTF_8 ? null
                : new InputStreamReader(skipBom(source, sniff), sniff.charset().newDecoder()
                        .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT));
        final State state = new State();
        final Node root = new Node(null, null, 0);
        final Frame[] stack = new Frame[limits.maxNesting() + 2];
        long roots = 0;
        long tokens = 0;
        int depth = 0;
        String problem = null;
        boolean constraint = false;
        try (JsonParser p = reader == null
                ? StructuredText.jsonFactory(limits.maxNesting(), limits.maxString()).createParser(source)
                : StructuredText.jsonFactory(limits.maxNesting(), limits.maxString()).createParser(reader)) {
            JsonToken t;
            while ((t = p.nextToken()) != null) {
                if ((++tokens & 4095) == 0) {
                    StructuredText.checkInterrupt();
                }
                if (t == JsonToken.END_OBJECT || t == JsonToken.END_ARRAY) {
                    final Frame f = stack[--depth];
                    if (f.array && f.node != null) {
                        f.node.arrays++;
                        f.node.minLength = Math.min(f.node.minLength, f.length);
                        f.node.maxLength = Math.max(f.node.maxLength, f.length);
                    }
                    continue;
                }
                final Frame top = depth == 0 ? null : stack[depth - 1];
                if (t == JsonToken.FIELD_NAME) {
                    final String key = p.currentName();
                    if (top.track) {
                        if (top.keys.size() >= DUPLICATE_TRACKING) {
                            top.track = false;
                        } else if (key.length() <= 64 && !top.keys.add(key)) {
                            state.duplicateKeys = true;
                        }
                    }
                    top.current = state.child(top.node, key);
                    continue;
                }
                final Node target;
                if (top == null) {
                    roots++;
                    target = root;
                } else if (top.array) {
                    top.length++;
                    target = state.element(top.node);
                } else {
                    target = top.current;
                }
                if (t == JsonToken.START_OBJECT || t == JsonToken.START_ARRAY) {
                    final boolean array = t == JsonToken.START_ARRAY;
                    if (target != null) {
                        target.types[array ? 1 : 0]++;
                    }
                    Frame f = stack[depth];
                    if (f == null) {
                        f = new Frame();
                        stack[depth] = f;
                    }
                    f.array = array;
                    f.node = target;
                    f.current = null;
                    f.length = 0;
                    f.keys.clear();
                    f.track = !array;
                    depth++;
                    continue;
                }
                if (target == null) {
                    continue;
                }
                switch (t) {
                case VALUE_STRING -> {
                    target.types[2]++;
                    if (target.samples.size() < MAX_SAMPLES) {
                        sample(target, p.getText());
                    }
                }
                case VALUE_NUMBER_INT, VALUE_NUMBER_FLOAT -> {
                    target.types[t == JsonToken.VALUE_NUMBER_INT ? 3 : 4]++;
                    final double v = p.getDoubleValue();
                    target.numbers++;
                    if (v < target.min) {
                        target.min = v;
                    }
                    if (v > target.max) {
                        target.max = v;
                    }
                    if (target.samples.size() < MAX_SAMPLES) {
                        sample(target, p.getText());
                    }
                }
                case VALUE_TRUE, VALUE_FALSE -> {
                    target.types[5]++;
                    if (target.samples.size() < MAX_SAMPLES) {
                        sample(target, t == JsonToken.VALUE_TRUE ? "true" : "false");
                    }
                }
                case VALUE_NULL -> target.types[6]++;
                default -> {
                    // embedded objects and similar are not produced by the streaming parser
                }
                }
            }
        } catch (final StreamConstraintsException limit) {
            constraint = true;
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
            problem = "Invalid UTF-16 text in JSON";
        } catch (final IOException io) {
            if (!counted.stopped() || Thread.currentThread().isInterrupted()) {
                throw io;
            }
        }
        if (roots == 0 && problem != null) {
            throw new InvalidFormat(problem);
        }
        final boolean partial = counted.capped || constraint || depth > 0 && problem == null;
        final Map<String, Object> record = record(root, state, roots, counted.bytes(), sniff.encoding(), partial);
        @SuppressWarnings("unchecked")
        final List<Observation> observations = (List<Observation>) record.remove("#observations");
        consumer.accept(record, observations);
        if (problem != null) {
            throw new InvalidFormat(problem);
        }
        if (constraint) {
            throw new Partial("JSON value exceeds the nesting, string or number length limit; structure so far");
        }
        if (counted.capped) {
            throw new Partial("JSON inspection stopped at the input size limit; structure so far");
        }
        if (depth > 0) {
            throw new Partial("JSON document is incomplete; structure so far");
        }
    }

    private static InputStream skipBom(final PushbackInputStream source, final StructuredText.Sniff sniff)
            throws IOException {
        if (sniff.bom()) {
            source.skipNBytes(2);
        }
        return source;
    }

    private static void sample(final Node node, final String value) {
        final String s = StructuredText.clip(value, SAMPLE_CHARS);
        if (!node.samples.contains(s)) {
            node.samples.add(s);
        }
    }

    private Map<String, Object> record(final Node root, final State state, final long roots, final long bytes,
            final String encoding, final boolean partial) {
        final List<Map<String, Object>> fields = new ArrayList<>();
        final List<Observation> observations = new ArrayList<>();
        final List<Node> order = new ArrayList<>();
        final List<Node> pending = new ArrayList<>();
        pending.add(root);
        // pre-order traversal without recursion
        while (!pending.isEmpty()) {
            final Node n = pending.remove(pending.size() - 1);
            order.add(n);
            final List<Node> kids = new ArrayList<>();
            if (n.children != null) {
                kids.addAll(n.children.values());
            }
            if (n.element != null) {
                kids.add(n.element);
            }
            for (int i = kids.size() - 1; i >= 0; i--) {
                pending.add(kids.get(i));
            }
        }
        int index = 0;
        for (final Node n : order) {
            long total = 0;
            final List<String> types = new ArrayList<>();
            for (int i = 0; i < TYPES.length; i++) {
                if (n.types[i] > 0) {
                    total += n.types[i];
                    types.add(TYPES[i] + ":" + n.types[i]);
                }
            }
            if (total == 0) {
                continue;
            }
            index++;
            final Map<String, String> meta = new LinkedHashMap<>();
            meta.put("path", n.path());
            meta.put("types", String.join(", ", types));
            meta.put("count", Long.toString(total));
            if (n.arrays > 0) {
                meta.put("arrayLength", StructuredText.num(n.minLength) + ".." + StructuredText.num(n.maxLength) + " ("
                        + n.arrays + " arrays)");
            }
            if (n.numbers > 0) {
                meta.put("range", StructuredText.num(n.min) + ".." + StructuredText.num(n.max));
            }
            if (!n.samples.isEmpty()) {
                meta.put("samples", String.join(" | ", n.samples));
            }
            final Map<String, Object> field = new LinkedHashMap<>();
            field.put("index", index);
            field.put("metadata", meta);
            fields.add(field);
            for (int i = 0; i < TYPES.length; i++) {
                if (n.types[i] > 0) {
                    observations.add(new Observation(StructuredText.identity("json", "path", TYPES[i]), "supported",
                            index, null, null));
                }
            }
        }
        final List<String> rootTypes = new ArrayList<>();
        for (int i = 0; i < TYPES.length; i++) {
            if (root.types[i] > 0) {
                rootTypes.add(TYPES[i] + ":" + root.types[i]);
            }
        }
        final Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("format", "JSON");
        metadata.put("encoding", encoding);
        metadata.put("layout", roots > 1 ? "JSON Lines / NDJSON (sequence of root values)" : "single document");
        metadata.put("rootValues", Long.toString(roots));
        metadata.put("rootType", rootTypes.size() == 1 ? rootTypes.get(0).substring(0, rootTypes.get(0).indexOf(':'))
                : "mixed (" + String.join(", ", rootTypes) + ")");
        metadata.put("paths", Integer.toString(state.nodes));
        metadata.put("bytesRead", Long.toString(bytes));
        if (state.duplicateKeys) {
            metadata.put("duplicateKeys", "true");
        }
        if (state.pathsTruncated) {
            metadata.put("pathsTruncated", "true");
        }
        if (state.depthTruncated) {
            metadata.put("depthTruncated", "true");
        }
        if (partial) {
            metadata.put("partial", "true");
        }
        metadata.put("scope", StructuredText.UNICODE_SCOPE + "; structure limited to " + limits.maxPathDepth()
                + " levels and " + limits.maxPaths() + " paths, at most 3 sample values of 80 characters per path");
        final Map<String, Object> record = new LinkedHashMap<>();
        record.put("metadata", metadata);
        record.put("fields", fields);
        record.put("#observations", observations);
        return record;
    }
}
