// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

import ecmwf.common.technical.Cnf;

/**
 * Reads the properties of OOXML (docx, xlsx, pptx) and OpenDocument (odt, ods, odp) packages. Only the package index
 * and a few small metadata parts are read; the document body is never parsed.
 */
final class OfficeInspectionScanner implements InspectionScanner {
    private static final long MAX_PART = Math.max(1024, Cnf.at("Inspection", "officeMaxPartBytes", 1048576L));
    private static final long MAX_RATIO = Math.max(2, Cnf.at("Inspection", "officeMaxRatio", 1000L));
    private static final int MAX_SHEETS = (int) Math.max(1, Cnf.at("Inspection", "officeMaxSheets", 1000L));
    private static final long MAX_ENTRIES = Math.max(1, Cnf.at("Inspection", "officeMaxEntries", 1_000_000L));
    private static final long MAX_DIRECTORY = Math.max(1024,
            Cnf.at("Inspection", "officeMaxDirectoryBytes", 64L * 1024 * 1024));
    private static final int MAX_EVENTS = (int) Math.max(1000, Cnf.at("Inspection", "officeMaxXmlEvents", 200000L));
    private static final int MAX_TEXT = 512;
    private static final int MAX_DEPTH = 64;

    private static final class Package {
        final Map<String, ZipDirectory.Entry> wanted = new LinkedHashMap<>();
        long entries;
        long slides;
        long embedded;
        long media;
        long encryptedEntries;
        boolean macros;
        boolean encryptedPackage;
        boolean hasContentTypes;
        boolean hasWord;
        boolean hasExcel;
        boolean hasPowerPoint;
        boolean hasMimetype;
        boolean hasOdfMeta;
    }

    private static final java.util.Set<String> PARTS = java.util.Set.of("[Content_Types].xml", "docProps/core.xml",
            "docProps/app.xml", "xl/workbook.xml", "mimetype", "meta.xml");

    private static XMLInputFactory factory() {
        final XMLInputFactory f = XMLInputFactory.newFactory();
        f.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        f.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        f.setProperty(XMLInputFactory.IS_NAMESPACE_AWARE, true);
        f.setProperty(XMLInputFactory.IS_REPLACING_ENTITY_REFERENCES, false);
        try {
            f.setProperty("http://javax.xml.XMLConstants/property/accessExternalDTD", "");
        } catch (final IllegalArgumentException _) {
            // not supported by this implementation
        }
        return f;
    }

    private static String trunc(final String s) {
        final var c = ZipDirectory.clean(s.strip());
        return c.length() > MAX_TEXT ? c.substring(0, MAX_TEXT) : c;
    }

    /** Collects the text of the current element, bounded. */
    private static String text(final XMLStreamReader r) throws XMLStreamException {
        final var sb = new StringBuilder();
        int depth = 1;
        int events = 0;
        while (depth > 0 && r.hasNext() && events++ < 1000) {
            switch (r.next()) {
            case XMLStreamConstants.START_ELEMENT -> depth++;
            case XMLStreamConstants.END_ELEMENT -> depth--;
            case XMLStreamConstants.CHARACTERS, XMLStreamConstants.CDATA -> {
                if (sb.length() < MAX_TEXT + 1) {
                    sb.append(r.getText(), 0, Math.min(r.getTextLength(), MAX_TEXT + 1 - sb.length()));
                }
            }
            default -> {
            }
            }
        }
        return trunc(sb.toString());
    }

    private interface XmlHandler {
        /** Called on every start element; returns after consuming it if it consumed the element's content. */
        void start(XMLStreamReader r, int depth) throws XMLStreamException;
    }

    private static void parse(final InputStream part, final XmlHandler handler) throws IOException {
        XMLStreamReader r = null;
        try {
            r = factory().createXMLStreamReader(part);
            int depth = 0;
            int events = 0;
            while (r.hasNext()) {
                if (events++ > MAX_EVENTS) {
                    throw new IOException("XML part exceeds the inspection limits");
                }
                if ((events & 1023) == 0 && Thread.currentThread().isInterrupted()) {
                    throw new IOException("Inspection interrupted");
                }
                final int e = r.next();
                if (e == XMLStreamConstants.START_ELEMENT) {
                    if (++depth > MAX_DEPTH) {
                        throw new IOException("XML part exceeds the inspection limits");
                    }
                    handler.start(r, depth);
                    if (r.getEventType() == XMLStreamConstants.END_ELEMENT) {
                        depth--; // the handler consumed the whole element
                    }
                } else if (e == XMLStreamConstants.END_ELEMENT) {
                    depth--;
                }
            }
        } catch (final XMLStreamException _) {
            throw new IOException("Invalid XML part");
        } finally {
            if (r != null) {
                try {
                    r.close();
                } catch (final XMLStreamException _) {
                    // ignore
                }
            }
        }
    }

    private static String local(final XMLStreamReader r) {
        return r.getLocalName();
    }

    private static String attr(final XMLStreamReader r, final String name) {
        for (int i = 0; i < r.getAttributeCount(); i++) {
            if (r.getAttributeLocalName(i).equals(name)) {
                return r.getAttributeValue(i);
            }
        }
        return null;
    }

    private static Long number(final String v) {
        if (v == null || v.isEmpty() || v.length() > 15) {
            return null;
        }
        try {
            final long l = Long.parseLong(v.strip());
            return l < 0 ? null : l;
        } catch (final NumberFormatException _) {
            return null;
        }
    }

    private static boolean slide(final String name) {
        if (!name.startsWith("ppt/slides/slide") || !name.endsWith(".xml")) {
            return false;
        }
        final int end = name.length() - 4;
        if (end == 16) {
            return false;
        }
        for (int i = 16; i < end; i++) {
            if (name.charAt(i) < '0' || name.charAt(i) > '9') {
                return false;
            }
        }
        return true;
    }

    @Override
    public void scan(final InputStream input, final Consumer consumer) throws IOException {
        if (!(input instanceof InspectionSeekable seekable)) {
            throw new UnsupportedFormat("Office inspection requires random access to the file");
        }
        final var pkg = new Package();
        final ZipDirectory.Info info;
        try {
            info = ZipDirectory.read(input, seekable, MAX_ENTRIES, MAX_DIRECTORY, e -> {
                pkg.entries++;
                final String n = e.name();
                if (e.encrypted()) {
                    pkg.encryptedEntries++;
                }
                if (PARTS.contains(n)) {
                    pkg.wanted.putIfAbsent(n, e);
                    switch (n) {
                    case "[Content_Types].xml" -> pkg.hasContentTypes = true;
                    case "mimetype" -> pkg.hasMimetype = true;
                    case "meta.xml" -> pkg.hasOdfMeta = true;
                    default -> {
                    }
                    }
                }
                if (n.startsWith("word/")) {
                    pkg.hasWord = true;
                } else if (n.startsWith("xl/")) {
                    pkg.hasExcel = true;
                } else if (n.startsWith("ppt/")) {
                    pkg.hasPowerPoint = true;
                }
                if (slide(n)) {
                    pkg.slides++;
                }
                if (n.endsWith("vbaProject.bin") || n.startsWith("Basic/") || n.startsWith("Scripts/")) {
                    pkg.macros = true;
                }
                if (n.equals("EncryptedPackage") || n.endsWith("/EncryptedPackage")) {
                    pkg.encryptedPackage = true;
                }
                if (!e.directory()) {
                    if (n.contains("/embeddings/") || n.startsWith("Object ") && n.endsWith("/content.xml")) {
                        pkg.embedded++;
                    }
                    if (n.contains("/media/") || n.startsWith("Pictures/")) {
                        pkg.media++;
                    }
                }
            });
        } catch (final UnsupportedFormat e) {
            seekable.seek(0);
            final byte[] head = input.readNBytes(8);
            if (head.length == 8 && (head[0] & 0xff) == 0xD0 && (head[1] & 0xff) == 0xCF && head[2] == 0x11
                    && (head[3] & 0xff) == 0xE0) {
                throw new UnsupportedFormat("Legacy or encrypted binary Office document (OLE2) is not supported");
            }
            throw e;
        }
        final boolean ooxml = pkg.hasContentTypes && (pkg.hasWord || pkg.hasExcel || pkg.hasPowerPoint);
        final boolean odf = pkg.hasMimetype && pkg.hasOdfMeta
                || pkg.hasMimetype && pkg.wanted.get("mimetype") != null && !ooxml;
        if (!ooxml && !odf && !pkg.encryptedPackage) {
            throw new UnsupportedFormat("The ZIP package is not an Office or OpenDocument document");
        }
        final var state = new State(input, seekable, info.shift());
        final Map<String, Object> metadata = new LinkedHashMap<>();
        final var sheets = new ArrayList<Map<String, Object>>();
        String family = "Office";
        String type = null;
        String content = null;
        if (ooxml) {
            final var stats = new LinkedHashMap<String, Object>();
            final var props = new LinkedHashMap<String, Object>();
            final String[] contentType = new String[1];
            state.run("[Content_Types].xml", pkg, (r, d) -> {
                if (local(r).equals("Override") && contentType[0] == null) {
                    final String part = attr(r, "PartName");
                    if ("/word/document.xml".equals(part) || "/xl/workbook.xml".equals(part)
                            || "/ppt/presentation.xml".equals(part)) {
                        contentType[0] = attr(r, "ContentType");
                    }
                }
            });
            content = contentType[0] == null ? null : trunc(contentType[0]);
            final String ct = contentType[0] == null ? "" : contentType[0];
            if (ct.contains("wordprocessingml") || contentType[0] == null && pkg.hasWord) {
                family = "Word";
                type = ct.contains("macroEnabled") ? (ct.contains("template") ? "dotm" : "docm")
                        : ct.contains("template") ? "dotx" : "docx";
            } else if (ct.contains("spreadsheetml") || contentType[0] == null && pkg.hasExcel) {
                family = "Excel";
                type = ct.contains("macroEnabled") ? (ct.contains("template") ? "xltm" : "xlsm")
                        : ct.contains("template") ? "xltx" : ct.contains("addin") ? "xlam" : "xlsx";
            } else if (ct.contains("presentationml") || contentType[0] == null && pkg.hasPowerPoint) {
                family = "PowerPoint";
                type = ct.contains("macroEnabled")
                        ? (ct.contains("template") ? "potm" : ct.contains("slideshow") ? "ppsm" : "pptm")
                        : ct.contains("template") ? "potx" : ct.contains("slideshow") ? "ppsx" : "pptx";
            }
            if (ct.contains("macroEnabled")) {
                pkg.macros = true;
            }
            state.run("docProps/core.xml", pkg, (r, d) -> {
                final String n = local(r);
                switch (n) {
                case "title", "subject", "creator", "lastModifiedBy", "created", "modified", "revision", "language", "category", "keywords" -> props
                        .put(n, text(r));
                default -> {
                }
                }
            });
            state.run("docProps/app.xml", pkg, (r, d) -> {
                final String n = local(r);
                switch (n) {
                case "Application", "AppVersion", "Company", "Template" -> props
                        .put(Character.toLowerCase(n.charAt(0)) + n.substring(1), text(r));
                case "Pages", "Words", "Characters", "Lines", "Paragraphs", "Slides", "Notes", "HiddenSlides", "TotalTime" -> {
                    final Long v = number(text(r));
                    if (v != null) {
                        stats.put(Character.toLowerCase(n.charAt(0)) + n.substring(1), v);
                    }
                }
                default -> {
                }
                }
            });
            if ("Excel".equals(family)) {
                state.run("xl/workbook.xml", pkg, (r, d) -> {
                    if (local(r).equals("sheet")) {
                        if (sheets.size() >= MAX_SHEETS) {
                            state.incomplete = true;
                            return;
                        }
                        final var m = new LinkedHashMap<String, Object>();
                        final String name = attr(r, "name");
                        m.put("name", name == null ? "" : trunc(name));
                        final String st = attr(r, "state");
                        m.put("state", st == null ? "visible" : trunc(st));
                        sheets.add(Map.of("index", sheets.size() + 1, "metadata", m));
                    }
                });
                stats.put("sheets", (long) sheets.size());
            }
            if ("PowerPoint".equals(family)) {
                stats.put("slides", pkg.slides);
            }
            metadata.put("properties", props);
            metadata.put("statistics", stats);
        } else if (odf) {
            final String[] mime = new String[1];
            final var stats = new LinkedHashMap<String, Object>();
            final var props = new LinkedHashMap<String, Object>();
            final var entry = pkg.wanted.get("mimetype");
            if (entry != null) {
                try (var part = state.open(entry, 256)) {
                    mime[0] = trunc(new String(part.readNBytes(257), StandardCharsets.UTF_8));
                } catch (final IOException e) {
                    state.incomplete = true;
                }
            }
            content = mime[0];
            final String m = mime[0] == null ? "" : mime[0];
            final String sub = m.startsWith("application/vnd.oasis.opendocument.")
                    ? m.substring("application/vnd.oasis.opendocument.".length()) : "";
            final boolean template = sub.endsWith("-template");
            final String base = template ? sub.substring(0, sub.length() - 9) : sub;
            switch (base) {
            case "text" -> {
                family = "OpenDocument Text";
                type = template ? "ott" : "odt";
            }
            case "spreadsheet" -> {
                family = "OpenDocument Spreadsheet";
                type = template ? "ots" : "ods";
            }
            case "presentation" -> {
                family = "OpenDocument Presentation";
                type = template ? "otp" : "odp";
            }
            case "graphics" -> {
                family = "OpenDocument Drawing";
                type = template ? "otg" : "odg";
            }
            case "formula" -> {
                family = "OpenDocument Formula";
                type = "odf";
            }
            default -> {
                if (!ooxml && m.isEmpty() && !pkg.hasOdfMeta) {
                    throw new UnsupportedFormat("The ZIP package is not an Office or OpenDocument document");
                }
                family = "OpenDocument";
            }
            }
            state.run("meta.xml", pkg, (r, d) -> {
                final String n = local(r);
                switch (n) {
                case "title", "subject", "creator", "date", "language" -> props.put(n, text(r));
                case "initial-creator", "creation-date", "generator", "editing-cycles", "editing-duration" -> props.put(
                        n.equals(
                                "initial-creator")
                                        ? "initialCreator"
                                        : n.equals("creation-date") ? "created"
                                                : n.equals("editing-cycles") ? "revision"
                                                        : n.equals("editing-duration") ? "editingDuration" : n,
                        text(r));
                case "document-statistic" -> {
                    for (int i = 0; i < r.getAttributeCount(); i++) {
                        final String a = r.getAttributeLocalName(i);
                        final Long v = number(r.getAttributeValue(i));
                        if (v != null && a.endsWith("-count") && stats.size() < 16) {
                            final String[] p = a.substring(0, a.length() - 6).split("-");
                            final var key = new StringBuilder(p[0]);
                            for (int j = 1; j < p.length; j++) {
                                key.append(p[j].isEmpty() ? ""
                                        : Character.toUpperCase(p[j].charAt(0)) + p[j].substring(1));
                            }
                            stats.put(key + "s".substring(0, key.toString().endsWith("s") ? 0 : 1), v);
                        }
                    }
                }
                default -> {
                }
                }
            });
            if (props.containsKey("date")) {
                props.put("modified", props.remove("date"));
            }
            metadata.put("properties", props);
            metadata.put("statistics", stats);
        } else {
            family = "Office (encrypted)";
        }
        metadata.put("family", family);
        if (type != null) {
            metadata.put("type", type);
        }
        if (content != null) {
            metadata.put("contentType", content);
        }
        metadata.put("macros", pkg.macros);
        metadata.put("encrypted", pkg.encryptedPackage || pkg.encryptedEntries > 0);
        metadata.put("embeddedObjects", pkg.embedded);
        metadata.put("mediaFiles", pkg.media);
        metadata.put("packageEntries", pkg.entries);
        metadata.put("archiveSize", info.length());
        metadata.put("scope", "package index and metadata parts only; document content is not read");
        final Map<String, Object> record = new LinkedHashMap<>();
        record.put("metadata", metadata);
        record.put("fields", sheets);
        final var observations = new ArrayList<Observation>();
        observations.add(new Observation(Map.of("format", "Office", "kind", "document", "family", family),
                state.incomplete || info.partial() ? "unknown" : "supported"));
        for (final var s : sheets) {
            @SuppressWarnings("unchecked")
            final var md = (Map<String, Object>) s.get("metadata");
            observations.add(new Observation(
                    Map.of("format", "Office", "kind", "sheet", "state", String.valueOf(md.get("state"))),
                    "supported"));
        }
        consumer.accept(record, List.copyOf(observations));
        if (info.partial()) {
            throw new Partial(info.reason());
        }
        if (state.incomplete) {
            throw new Partial("Some document properties could not be read within the inspection limits");
        }
    }

    /** Opens the small parts, one at a time. */
    private static final class State {
        private final InputStream input;
        private final InspectionSeekable seekable;
        private final long shift;
        boolean incomplete;

        State(final InputStream input, final InspectionSeekable seekable, final long shift) {
            this.input = input;
            this.seekable = seekable;
            this.shift = shift;
        }

        InputStream open(final ZipDirectory.Entry e, final long max) throws IOException {
            return ZipDirectory.open(input, seekable, e, shift, Math.min(max, MAX_PART), MAX_RATIO);
        }

        void run(final String name, final Package pkg, final XmlHandler handler) {
            final var e = pkg.wanted.get(name);
            if (e == null) {
                return;
            }
            try (var part = open(e, MAX_PART)) {
                parse(part, handler);
            } catch (final IOException | RuntimeException x) {
                if (Thread.currentThread().isInterrupted()) {
                    throw new IllegalStateException("Inspection interrupted");
                }
                incomplete = true;
            }
        }
    }
}
