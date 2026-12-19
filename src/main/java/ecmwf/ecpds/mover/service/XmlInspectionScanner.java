// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.PushbackInputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.xml.XMLConstants;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

import ecmwf.common.technical.Cnf;

/**
 * Streaming XML structure summary using StAX with DTDs and external entities disabled. Schema locations are reported as
 * text and never fetched; a DOCTYPE is only reported.
 */
final class XmlInspectionScanner implements InspectionScanner {
    private static final String XSI = "http://www.w3.org/2001/XMLSchema-instance";
    private static final int MAX_SAMPLES = 3;
    private static final int SAMPLE_CHARS = 80;
    private static final int MAX_NAMESPACES = 100;
    private static final int MAX_ATTRIBUTES = 50;
    private static final int MAX_SCHEMA_LOCATIONS = 20;

    record Limits(long maxBytes, int maxPaths, int maxPathDepth, int maxDepth, long maxMarkup) {
        static Limits fromConfiguration() {
            return new Limits(Math.max(1024L, Cnf.at("Inspection", "xmlMaxBytes", 64L * 1024 * 1024)),
                    Math.max(1, Cnf.at("Inspection", "xmlMaxPaths", 5000)),
                    Math.max(1, Math.min(1000, Cnf.at("Inspection", "xmlMaxPathDepth", 12))),
                    Math.max(1, Math.min(10000, Cnf.at("Inspection", "xmlMaxDepth", 1000))),
                    Math.max(1024L, Cnf.at("Inspection", "xmlMaxMarkupBytes", 1024L * 1024)));
        }
    }

    private final Limits limits;

    XmlInspectionScanner() {
        this(Limits.fromConfiguration());
    }

    XmlInspectionScanner(final Limits limits) {
        this.limits = limits;
    }

    private static final class Node {
        final Node parent;
        final String name;
        final int depth;
        long count;
        long leaves;
        boolean hasChildren;
        final Map<String, Long> attributes = new LinkedHashMap<>();
        final List<String> samples = new ArrayList<>(MAX_SAMPLES);
        final Map<String, Node> children = new LinkedHashMap<>();

        Node(final Node parent, final String name, final int depth) {
            this.parent = parent;
            this.name = name;
            this.depth = depth;
        }

        String path() {
            return parent == null ? "/" + name : parent.path() + "/" + name;
        }
    }

    private static XMLInputFactory factory() {
        final XMLInputFactory f = XMLInputFactory.newFactory();
        set(f, XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        set(f, XMLInputFactory.SUPPORT_DTD, false);
        set(f, XMLInputFactory.IS_NAMESPACE_AWARE, true);
        set(f, XMLInputFactory.IS_REPLACING_ENTITY_REFERENCES, false);
        set(f, XMLInputFactory.IS_COALESCING, false);
        set(f, XMLConstants.ACCESS_EXTERNAL_DTD, "");
        set(f, XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        set(f, "http://javax.xml.XMLConstants/feature/secure-processing", true);
        set(f, "jdk.xml.entityExpansionLimit", "100");
        set(f, "jdk.xml.maxGeneralEntitySizeLimit", "10000");
        set(f, "jdk.xml.totalEntitySizeLimit", "100000");
        set(f, "jdk.xml.elementAttributeLimit", "1000");
        return f;
    }

    private static void set(final XMLInputFactory f, final String name, final Object value) {
        try {
            f.setProperty(name, value);
        } catch (final IllegalArgumentException unsupported) {
            // property not known by this implementation
        }
    }

    @Override
    public void scan(final InputStream input, final Consumer consumer) throws IOException {
        final StructuredText.Counted counted = new StructuredText.Counted(input, limits.maxBytes(), limits.maxMarkup());
        final PushbackInputStream source = new PushbackInputStream(counted, StructuredText.SAMPLE);
        final StructuredText.Sniff sniff = StructuredText.sniff(StructuredText.peek(source));
        if (!sniff.supported()) {
            throw new UnsupportedFormat("XML inspection supports UTF-8 and UTF-16 text only");
        }
        if (sniff.first() != '<') {
            throw new UnsupportedFormat("Not an XML document: it must start with a tag");
        }
        final Map<String, String> namespaces = new LinkedHashMap<>();
        final List<String> schemaLocations = new ArrayList<>();
        final Map<String, Node> roots = new LinkedHashMap<>();
        final Node[] stack = new Node[limits.maxDepth() + 2];
        final boolean[] leaf = new boolean[limits.maxDepth() + 2];
        final StringBuilder text = new StringBuilder();
        String version = null;
        String declared = null;
        String standalone = null;
        boolean doctype = false;
        long elements = 0;
        long comments = 0;
        long instructions = 0;
        long entities = 0;
        int depth = 0;
        int maxDepth = 0;
        int nodes = 0;
        boolean pathsTruncated = false;
        boolean depthTruncated = false;
        boolean namespacesTruncated = false;
        boolean tooDeep = false;
        String rootName = null;
        String rootNamespace = null;
        String problem = null;
        long events = 0;
        boolean complete = false;
        XMLStreamReader r = null;
        try {
            r = factory().createXMLStreamReader(source);
            version = r.getVersion();
            declared = r.getCharacterEncodingScheme();
            standalone = r.standaloneSet() ? Boolean.toString(r.isStandalone()) : null;
            loop: while (r.hasNext()) {
                if ((++events & 1023) == 0) {
                    StructuredText.checkInterrupt();
                }
                switch (r.next()) {
                case XMLStreamConstants.START_ELEMENT -> {
                    elements++;
                    final String qname = qualified(r.getPrefix(), r.getLocalName());
                    if (depth == 0) {
                        rootName = qname;
                        rootNamespace = r.getNamespaceURI();
                    }
                    if (depth >= limits.maxDepth()) {
                        tooDeep = true;
                        break loop;
                    }
                    for (int i = 0; i < r.getNamespaceCount(); i++) {
                        final String prefix = r.getNamespacePrefix(i) == null ? "" : r.getNamespacePrefix(i);
                        if (namespaces.containsKey(prefix)) {
                            continue;
                        }
                        if (namespaces.size() < MAX_NAMESPACES) {
                            namespaces.put(prefix, StructuredText.clip(r.getNamespaceURI(i), 200));
                        } else {
                            namespacesTruncated = true;
                        }
                    }
                    for (int i = 0; i < r.getAttributeCount(); i++) {
                        if (XSI.equals(r.getAttributeNamespace(i))
                                && ("schemaLocation".equals(r.getAttributeLocalName(i))
                                        || "noNamespaceSchemaLocation".equals(r.getAttributeLocalName(i)))
                                && schemaLocations.size() < MAX_SCHEMA_LOCATIONS) {
                            schemaLocations.add(StructuredText.clip(r.getAttributeValue(i), 500));
                        }
                    }
                    Node node = null;
                    final Node parent = depth == 0 ? null : stack[depth - 1];
                    if (depth == 0 || parent != null) {
                        final Map<String, Node> siblings = depth == 0 ? roots : parent.children;
                        node = siblings.get(qname);
                        if (node == null) {
                            if (depth + 1 > limits.maxPathDepth()) {
                                depthTruncated = true;
                            } else if (nodes >= limits.maxPaths()) {
                                pathsTruncated = true;
                            } else {
                                node = new Node(parent, StructuredText.clip(qname, 120), depth + 1);
                                siblings.put(qname, node);
                                nodes++;
                            }
                        }
                    }
                    if (parent != null) {
                        parent.hasChildren = true;
                    }
                    if (depth > 0) {
                        leaf[depth - 1] = false;
                    }
                    leaf[depth] = true;
                    text.setLength(0);
                    if (node != null) {
                        node.count++;
                        for (int i = 0; i < r.getAttributeCount(); i++) {
                            final String an = qualified(r.getAttributePrefix(i), r.getAttributeLocalName(i));
                            if (node.attributes.containsKey(an)) {
                                node.attributes.merge(an, 1L, Long::sum);
                            } else if (node.attributes.size() < MAX_ATTRIBUTES) {
                                node.attributes.put(StructuredText.clip(an, 80), 1L);
                            }
                        }
                    }
                    stack[depth++] = node;
                    maxDepth = Math.max(maxDepth, depth);
                }
                case XMLStreamConstants.END_ELEMENT -> {
                    depth--;
                    final Node node = stack[depth];
                    if (node != null && leaf[depth]) {
                        node.leaves++;
                        final String value = text.toString().strip();
                        if (!value.isEmpty() && node.samples.size() < MAX_SAMPLES) {
                            final String s = StructuredText.clip(value, SAMPLE_CHARS);
                            if (!node.samples.contains(s)) {
                                node.samples.add(s);
                            }
                        }
                    }
                    text.setLength(0);
                    if (depth == 0) {
                        complete = true;
                    }
                }
                case XMLStreamConstants.CHARACTERS, XMLStreamConstants.CDATA, XMLStreamConstants.SPACE -> {
                    if (depth > 0 && leaf[depth - 1] && text.length() <= SAMPLE_CHARS * 2) {
                        text.append(r.getTextCharacters(), r.getTextStart(),
                                Math.min(r.getTextLength(), SAMPLE_CHARS * 2 + 1));
                    }
                }
                case XMLStreamConstants.COMMENT -> comments++;
                case XMLStreamConstants.PROCESSING_INSTRUCTION -> instructions++;
                case XMLStreamConstants.DTD -> doctype = true;
                case XMLStreamConstants.ENTITY_REFERENCE -> entities++;
                default -> {
                    // nothing to report
                }
                }
                if (complete && depth == 0) {
                    // the rest (comments, processing instructions) is not needed
                    break;
                }
            }
        } catch (final XMLStreamException | RuntimeException invalid) {
            if (!counted.stopped()) {
                if (rootName == null && elements == 0) {
                    throw new UnsupportedFormat("Not a well-formed XML document");
                }
                final var location = invalid instanceof XMLStreamException x ? x.getLocation() : null;
                problem = "Malformed XML near line " + (location == null ? 0 : location.getLineNumber()) + ", column "
                        + (location == null ? 0 : location.getColumnNumber());
            }
        } finally {
            if (r != null) {
                try {
                    r.close();
                } catch (final XMLStreamException ignore) {
                    // closing a stopped reader
                }
            }
        }
        if (rootName == null && problem == null && !counted.stopped()) {
            throw new UnsupportedFormat("Not an XML document: no root element");
        }
        final boolean partial = !complete && problem == null;
        final Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("format", "XML");
        metadata.put("encoding", sniff.encoding());
        if (version != null) {
            metadata.put("xmlVersion", version);
        }
        if (declared != null) {
            metadata.put("declaredEncoding", declared);
        }
        if (standalone != null) {
            metadata.put("standalone", standalone);
        }
        metadata.put("doctype", Boolean.toString(doctype));
        if (rootName != null) {
            metadata.put("rootElement", StructuredText.clip(rootName, 120));
            if (rootNamespace != null && !rootNamespace.isEmpty()) {
                metadata.put("rootNamespace", StructuredText.clip(rootNamespace, 200));
            }
            final String dialect = dialect(rootName, rootNamespace);
            if (dialect != null) {
                metadata.put("dialect", dialect);
            }
        }
        if (!namespaces.isEmpty()) {
            final List<String> list = new ArrayList<>();
            namespaces.forEach((k, v) -> list.add((k.isEmpty() ? "(default)" : k) + "=" + v));
            metadata.put("namespaces", String.join(" ; ", list));
        }
        if (namespacesTruncated) {
            metadata.put("namespacesTruncated", "true");
        }
        if (!schemaLocations.isEmpty()) {
            metadata.put("schemaLocations", String.join(" ; ", schemaLocations) + " (text only, never fetched)");
        }
        metadata.put("elements", Long.toString(elements));
        metadata.put("paths", Integer.toString(nodes));
        metadata.put("maxDepth", Integer.toString(maxDepth));
        metadata.put("comments", Long.toString(comments));
        metadata.put("processingInstructions", Long.toString(instructions));
        if (entities > 0) {
            metadata.put("entityReferences", Long.toString(entities));
        }
        metadata.put("bytesRead", Long.toString(counted.bytes()));
        if (pathsTruncated) {
            metadata.put("pathsTruncated", "true");
        }
        if (depthTruncated) {
            metadata.put("depthTruncated", "true");
        }
        if (partial) {
            metadata.put("partial", "true");
        }
        metadata.put("scope",
                StructuredText.UNICODE_SCOPE + "; DTDs and external entities are never processed; "
                        + "structure limited to " + limits.maxPathDepth() + " levels and " + limits.maxPaths()
                        + " paths, at most 3 sample values of 80 characters per leaf path");
        final List<Map<String, Object>> fields = new ArrayList<>();
        final List<Observation> observations = new ArrayList<>();
        final List<Node> pending = new ArrayList<>(roots.values());
        java.util.Collections.reverse(pending);
        int index = 0;
        while (!pending.isEmpty()) {
            final Node n = pending.remove(pending.size() - 1);
            index++;
            final Map<String, String> meta = new LinkedHashMap<>();
            meta.put("path", n.path());
            meta.put("count", Long.toString(n.count));
            meta.put("depth", Integer.toString(n.depth));
            if (!n.attributes.isEmpty()) {
                final List<String> a = new ArrayList<>();
                n.attributes.forEach((k, v) -> a.add(k + ":" + v));
                meta.put("attributes", String.join(", ", a));
            }
            if (!n.samples.isEmpty()) {
                meta.put("samples", String.join(" | ", n.samples));
            }
            final Map<String, Object> field = new LinkedHashMap<>();
            field.put("index", index);
            field.put("metadata", meta);
            fields.add(field);
            observations.add(
                    new Observation(StructuredText.identity("xml", "element", n.hasChildren ? "container" : "leaf"),
                            "supported", index, null, null));
            final List<Node> kids = new ArrayList<>(n.children.values());
            for (int i = kids.size() - 1; i >= 0; i--) {
                pending.add(kids.get(i));
            }
        }
        final Map<String, Object> record = new LinkedHashMap<>();
        record.put("metadata", metadata);
        record.put("fields", fields);
        consumer.accept(record, observations);
        if (problem != null) {
            throw new InvalidFormat(problem);
        }
        if (tooDeep) {
            throw new Partial("XML nesting exceeds the depth limit; structure so far");
        }
        if (counted.markupTooLong) {
            throw new Partial("XML markup construct exceeds the size limit; structure so far");
        }
        if (counted.capped) {
            throw new Partial("XML inspection stopped at the input size limit; structure so far");
        }
        if (partial) {
            throw new Partial("XML document is incomplete; structure so far");
        }
    }

    private static String qualified(final String prefix, final String local) {
        return prefix == null || prefix.isEmpty() ? local : prefix + ":" + local;
    }

    private static String dialect(final String root, final String namespace) {
        final String local = root.contains(":") ? root.substring(root.indexOf(':') + 1) : root;
        final String ns = namespace == null ? "" : namespace;
        if (ns.contains("topografix.com/GPX") || "gpx".equals(local)) {
            return "GPX";
        }
        if (ns.contains("opengis.net/kml") || ns.contains("earth.google.com/kml") || "kml".equals(local)) {
            return "KML";
        }
        if (ns.contains("opengis.net/gml")) {
            return "GML";
        }
        if (ns.equals("http://www.w3.org/2001/XMLSchema") || "schema".equals(local) && ns.contains("XMLSchema")) {
            return "XML Schema";
        }
        if ("rss".equals(local)) {
            return "RSS";
        }
        if ("feed".equals(local) && ns.contains("Atom")) {
            return "Atom";
        }
        return null;
    }
}
