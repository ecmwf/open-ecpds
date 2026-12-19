// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

import ecmwf.common.technical.Cnf;

/**
 * Reads the metadata of a PDF file: header, cross-reference chain, trailer, Info dictionary, catalog and page tree.
 * Only the head, the tail and the objects needed are read; no text, content stream, font or image is decoded.
 */
final class PdfInspectionScanner implements InspectionScanner {
    private static final int HEAD_BYTES = 1024;
    private static final int TAIL_BYTES = 4096;
    private static final int RECOVERY_BYTES = 1024 * 1024;
    private static final int FIRST_WINDOW = 4096;
    private static final int MAX_WINDOW = 1024 * 1024;
    private static final int MAX_DEPTH = 32;
    private static final int MAX_ITEMS = 4096;
    private static final int MAX_STRING = 64 * 1024;
    private static final int MAX_TEXT = 300;
    private static final int MAX_TOKENS = 200_000;
    private static final int MAX_OBJSTM_OBJECTS = 20_000;
    private static final int MAX_RECOVERED = 50_000;

    private record Name(String v) {
    }

    private record PStr(byte[] b) {
    }

    private record Ref(int num, int gen) {
    }

    private record Kw(String s) {
    }

    private record Indirect(Object value, long streamStart) {
    }

    private record ObjStm(int num, int[] nums, int[] offs, int first, byte[] data) {
    }

    /** The buffer ended before the value did. */
    private static final class Eof extends IOException {
        @Override
        public synchronized Throwable fillInStackTrace() {
            return this;
        }

        private static final long serialVersionUID = 1L;

        Eof() {
            super("Truncated PDF object");
        }
    }

    @FunctionalInterface
    private interface Parse<T> {
        T apply(Lex lex) throws IOException;
    }

    @FunctionalInterface
    private interface Stage {
        void run() throws IOException;
    }

    /* ------------------------------------------------------------------ source */

    private static final class Src {
        private final InputStream in;
        private final InspectionSeekable seek;
        private final long total;
        private final long fetchCap;
        private final long requestCap;
        private byte[] data;
        private boolean limited;
        private long base;
        private long requested;

        Src(final InputStream in, final long fetchCap) throws IOException {
            this.in = in;
            this.fetchCap = fetchCap;
            this.requestCap = fetchCap * 4;
            if (in instanceof InspectionSeekable s) {
                seek = s;
                total = s.length();
            } else {
                seek = null;
                final var all = in.readNBytes((int) Math.min(Integer.MAX_VALUE - 16, fetchCap + 1));
                limited = all.length > fetchCap;
                data = limited ? Arrays.copyOf(all, (int) fetchCap) : all;
                total = data.length;
            }
        }

        long size() {
            return total - base;
        }

        void base(final long value) {
            base = Math.max(0, Math.min(value, total));
        }

        byte[] read(final long offset, final int length) throws IOException {
            if (offset < 0 || length < 0 || offset > size()) {
                throw new InvalidFormat("PDF offset outside file");
            }
            final int n = (int) Math.min(length, size() - offset);
            requested += n;
            if (requested > requestCap || seek != null && seek.fetched() > fetchCap) {
                throw new Partial("PDF inspection read limit reached");
            }
            if (seek == null) {
                return Arrays.copyOfRange(data, (int) (base + offset), (int) (base + offset) + n);
            }
            final var result = new byte[n];
            if (n == 0) {
                return result;
            }
            seek.seek(base + offset);
            int done = 0;
            while (done < n) {
                final int r = in.read(result, done, n - done);
                if (r < 0) {
                    throw new InvalidFormat("Truncated PDF file");
                }
                done += r;
            }
            return result;
        }
    }

    /* ------------------------------------------------------------------ lexer */

    private static boolean ws(final int c) {
        return c == 32 || c == 10 || c == 13 || c == 9 || c == 12 || c == 0;
    }

    private static boolean delim(final int c) {
        return c == '(' || c == ')' || c == '<' || c == '>' || c == '[' || c == ']' || c == '{' || c == '}' || c == '/'
                || c == '%';
    }

    private static int hex(final int c) {
        if (c >= '0' && c <= '9') {
            return c - '0';
        }
        if (c >= 'a' && c <= 'f') {
            return c - 'a' + 10;
        }
        if (c >= 'A' && c <= 'F') {
            return c - 'A' + 10;
        }
        return -1;
    }

    private static final class Lex {
        final byte[] b;
        final long base;
        final int end;
        final boolean complete;
        int pos;
        int tokens;

        Lex(final byte[] b, final long base, final boolean complete) {
            this.b = b;
            this.base = base;
            this.end = b.length;
            this.complete = complete;
        }

        void skip() {
            while (pos < end) {
                final int c = b[pos] & 255;
                if (ws(c)) {
                    pos++;
                } else if (c == '%') {
                    while (pos < end && b[pos] != '\n' && b[pos] != '\r') {
                        pos++;
                    }
                } else {
                    break;
                }
            }
        }

        boolean startsWith(final String s) {
            if (pos + s.length() > end) {
                return false;
            }
            for (int i = 0; i < s.length(); i++) {
                if (b[pos + i] != s.charAt(i)) {
                    return false;
                }
            }
            return true;
        }

        Object value(final int depth) throws IOException {
            if (depth > MAX_DEPTH) {
                throw new InvalidFormat("PDF object nesting too deep");
            }
            if (++tokens > MAX_TOKENS) {
                throw new InvalidFormat("PDF object too complex");
            }
            skip();
            if (pos >= end) {
                throw new Eof();
            }
            final int c = b[pos] & 255;
            switch (c) {
            case '/':
                return name();
            case '(':
                return literal();
            case '<':
                if (pos + 1 >= end) {
                    throw new Eof();
                }
                return b[pos + 1] == '<' ? dict(depth) : hexString();
            case '[':
                return array(depth);
            default:
                if (c >= '0' && c <= '9' || c == '+' || c == '-' || c == '.') {
                    return number();
                }
                final int s = pos;
                while (pos < end && !ws(b[pos] & 255) && !delim(b[pos] & 255)) {
                    pos++;
                }
                if (pos == s) {
                    throw new InvalidFormat("Unexpected PDF delimiter");
                }
                if (pos == end && !complete) {
                    throw new Eof();
                }
                final var word = new String(b, s, Math.min(pos - s, 32), StandardCharsets.ISO_8859_1);
                return switch (word) {
                case "true" -> Boolean.TRUE;
                case "false" -> Boolean.FALSE;
                case "null" -> null;
                default -> new Kw(word);
                };
            }
        }

        Name name() throws IOException {
            pos++;
            final var sb = new StringBuilder();
            while (pos < end && !ws(b[pos] & 255) && !delim(b[pos] & 255)) {
                int c = b[pos++] & 255;
                if (c == '#' && pos + 1 < end && hex(b[pos]) >= 0 && hex(b[pos + 1]) >= 0) {
                    c = hex(b[pos]) * 16 + hex(b[pos + 1]);
                    pos += 2;
                }
                if (sb.length() < 256) {
                    sb.append((char) c);
                }
            }
            if (pos == end && !complete) {
                throw new Eof();
            }
            return new Name(sb.toString());
        }

        Object number() throws IOException {
            final int s = pos;
            boolean real = false;
            if (b[pos] == '+' || b[pos] == '-') {
                pos++;
            }
            while (pos < end) {
                final int c = b[pos];
                if (c >= '0' && c <= '9' || c == '-') {
                    pos++;
                } else if (c == '.') {
                    real = true;
                    pos++;
                } else {
                    break;
                }
            }
            if (pos == end && !complete) {
                throw new Eof();
            }
            final var t = new String(b, s, pos - s, StandardCharsets.ISO_8859_1);
            if (real || t.length() > 18) {
                try {
                    return Double.parseDouble(t);
                } catch (final NumberFormatException e) {
                    return 0.0;
                }
            }
            final long v;
            try {
                v = Long.parseLong(t.startsWith("+") ? t.substring(1) : t);
            } catch (final NumberFormatException e) {
                return 0L;
            }
            if (v >= 0 && v <= Integer.MAX_VALUE) {
                int p = pos;
                final int g0 = skipBlank(p);
                int g = g0;
                while (g < end && b[g] >= '0' && b[g] <= '9') {
                    g++;
                }
                if (g > g0 && g - g0 <= 6 && g0 > p) {
                    final int r = skipBlank(g);
                    if (r > g && r < end && b[r] == 'R'
                            && (r + 1 >= end || ws(b[r + 1] & 255) || delim(b[r + 1] & 255))) {
                        final int gen = Integer.parseInt(new String(b, g0, g - g0, StandardCharsets.ISO_8859_1));
                        pos = r + 1;
                        return new Ref((int) v, gen);
                    }
                }
                p = pos;
            }
            return v;
        }

        private int skipBlank(int p) {
            while (p < end && (b[p] == ' ' || b[p] == '\t' || b[p] == '\r' || b[p] == '\n')) {
                p++;
            }
            return p;
        }

        PStr literal() throws IOException {
            pos++;
            final var out = new ByteArrayOutputStream();
            int depth = 1;
            while (true) {
                if (pos >= end) {
                    throw new Eof();
                }
                int c = b[pos++] & 255;
                if (c == '\\') {
                    if (pos >= end) {
                        throw new Eof();
                    }
                    c = b[pos++] & 255;
                    switch (c) {
                    case 'n' -> c = '\n';
                    case 'r' -> c = '\r';
                    case 't' -> c = '\t';
                    case 'b' -> c = '\b';
                    case 'f' -> c = '\f';
                    case '\r' -> {
                        if (pos < end && b[pos] == '\n') {
                            pos++;
                        }
                        continue;
                    }
                    case '\n' -> {
                        continue;
                    }
                    default -> {
                        if (c >= '0' && c <= '7') {
                            int v = c - '0';
                            for (int i = 0; i < 2 && pos < end && b[pos] >= '0' && b[pos] <= '7'; i++) {
                                v = v * 8 + (b[pos++] - '0');
                            }
                            c = v & 255;
                        }
                    }
                    }
                } else if (c == '(') {
                    depth++;
                } else if (c == ')') {
                    if (--depth == 0) {
                        return new PStr(out.toByteArray());
                    }
                }
                if (out.size() < MAX_STRING) {
                    out.write(c);
                }
            }
        }

        PStr hexString() throws IOException {
            pos++;
            final var out = new ByteArrayOutputStream();
            int high = -1;
            while (true) {
                if (pos >= end) {
                    throw new Eof();
                }
                final int c = b[pos++] & 255;
                if (c == '>') {
                    if (high >= 0 && out.size() < MAX_STRING) {
                        out.write(high << 4);
                    }
                    return new PStr(out.toByteArray());
                }
                final int h = hex(c);
                if (h < 0) {
                    continue;
                }
                if (high < 0) {
                    high = h;
                } else {
                    if (out.size() < MAX_STRING) {
                        out.write(high << 4 | h);
                    }
                    high = -1;
                }
            }
        }

        List<Object> array(final int depth) throws IOException {
            pos++;
            final var list = new ArrayList<Object>();
            while (true) {
                skip();
                if (pos >= end) {
                    throw new Eof();
                }
                if (b[pos] == ']') {
                    pos++;
                    return list;
                }
                final var v = value(depth + 1);
                if (v instanceof Kw) {
                    throw new InvalidFormat("Unexpected PDF token in array");
                }
                if (list.size() < MAX_ITEMS) {
                    list.add(v);
                }
            }
        }

        Map<String, Object> dict(final int depth) throws IOException {
            pos += 2;
            final var map = new LinkedHashMap<String, Object>();
            while (true) {
                skip();
                if (pos + 1 >= end) {
                    throw new Eof();
                }
                if (b[pos] == '>' && b[pos + 1] == '>') {
                    pos += 2;
                    return map;
                }
                if (b[pos] != '/') {
                    throw new InvalidFormat("Invalid PDF dictionary key");
                }
                final var key = name().v();
                skip();
                if (pos < end && b[pos] == '>' && pos + 1 < end && b[pos + 1] == '>') {
                    continue;
                }
                final var v = value(depth + 1);
                if (v instanceof Kw) {
                    throw new InvalidFormat("Unexpected PDF token in dictionary");
                }
                if (map.size() < MAX_ITEMS) {
                    map.put(key, v);
                }
            }
        }
    }

    /* ------------------------------------------------------------------ cross-reference sections */

    private static final class Section {
        boolean stream;
        boolean hybrid;
        Map<String, Object> trailer;
        long[] sub = new long[0];
        byte[] data;
        int w0;
        int w1;
        int w2;
        long[] index;
    }

    /* ------------------------------------------------------------------ the scan */

    @Override
    public void scan(final InputStream input, final Consumer consumer) throws IOException {
        final var doc = new Doc(input);
        doc.run(consumer);
    }

    private static int cap(final String key, final int def, final int min, final int max) {
        return Math.max(min, Math.min(max, Cnf.at("Inspection", key, def)));
    }

    private static final class Doc {
        private final int maxObjects = cap("pdfMaxObjects", 300, 1, 100_000);
        private final int maxFetch = cap("pdfMaxFetchBytes", 8 * 1024 * 1024, 64 * 1024, 256 * 1024 * 1024);
        private final int maxInflate = cap("pdfMaxInflateBytes", 4 * 1024 * 1024, 4096, 64 * 1024 * 1024);
        private final int maxSections = cap("pdfMaxXrefSections", 64, 1, 1024);
        private final Src src;
        private final List<Section> sections = new ArrayList<>();
        private final Map<Integer, Object> cache = new HashMap<>();
        private final Set<Integer> loading = new HashSet<>();
        private Map<Integer, Long> recovered;
        private ObjStm lastStm;
        private Map<String, Object> trailer = new LinkedHashMap<>();
        private int loads;
        private long retained;
        private boolean encrypted;
        private boolean damaged;
        private boolean encryptedStreams;
        private boolean chainLoop;
        private String partial;
        private boolean reconstructed;

        Doc(final InputStream input) throws IOException {
            src = new Src(input, maxFetch);
        }

        void note(final String message) {
            if (partial == null) {
                partial = message;
            }
        }

        void stage(final Stage s) throws IOException {
            try {
                s.run();
            } catch (final Partial e) {
                note(e.getMessage());
            } catch (final InvalidFormat e) {
                damaged = true;
                note(e.getMessage());
            }
        }

        /* ---------------------------------------------------- run */

        void run(final Consumer consumer) throws IOException {
            if (src.size() < 8) {
                throw new UnsupportedFormat("Not a PDF file");
            }
            final var head = src.read(0, HEAD_BYTES);
            final int h = indexOf(head, "%PDF-", 0);
            if (h < 0) {
                throw new UnsupportedFormat("Not a PDF file");
            }
            src.base(h);
            final var meta = new LinkedHashMap<String, Object>();
            final var document = new LinkedHashMap<String, Object>();
            final var catalog = new LinkedHashMap<String, Object>();
            final var security = new LinkedHashMap<String, Object>();
            final var pages = new LinkedHashMap<String, Object>();
            String ver = null;
            if (h + 8 <= head.length && head[h + 6] == '.' && head[h + 5] >= '0' && head[h + 5] <= '9'
                    && head[h + 7] >= '0' && head[h + 7] <= '9') {
                ver = (char) head[h + 5] + "." + (char) head[h + 7];
            }
            final String version = ver;
            meta.put("format", "PDF");
            put(meta, "version", version);
            meta.put("fileSize", src.size());
            if (h > 0) {
                meta.put("headerOffset", h);
            }
            meta.put("binaryMarker", binaryMarker(head, h));
            final var linear = linearized(head, h);
            if (linear != null) {
                meta.put("linearized", linear);
            } else {
                meta.put("linearized", false);
            }
            meta.put("scope", "document structure metadata only; no text, content stream, font, image or XMP packet is"
                    + " decoded");
            meta.put("sensitive", "Info dictionary strings (title, author, ...) may contain personal data");
            if (src.limited) {
                note("PDF too large for sequential inspection");
            } else {
                stage(this::structure);
                stage(() -> security(security));
                stage(() -> document(document, version, linear));
                stage(() -> catalog(catalog));
                stage(() -> pages(pages, linear));
            }
            crossReference(meta);
            if (encryptedStreams) {
                note("Encrypted PDF object streams are not decoded");
            }
            if (damaged) {
                note("Some PDF objects could not be parsed");
            }
            meta.put("objectsRead", loads);
            meta.put("bytesRequested", src.requested);
            if (partial != null) {
                meta.put("partial", true);
            }
            final var fields = new ArrayList<Map<String, Object>>();
            final var obs = new ArrayList<Observation>();
            final String label = version == null ? "PDF" : "PDF " + version;
            final String status = partial == null ? "supported" : "unknown";
            final String[] names = { "document", "catalog", "security", "pages" };
            final List<Map<String, Object>> contents = List.of(document, catalog, security, pages);
            for (int i = 0; i < names.length; i++) {
                final var m = new LinkedHashMap<String, Object>();
                m.put("section", names[i]);
                m.putAll(contents.get(i));
                final var f = new LinkedHashMap<String, Object>();
                f.put("index", i + 1);
                f.put("metadata", m);
                fields.add(f);
                obs.add(new Observation(Map.of("format", label, "kind", "section", "name", names[i]), status));
            }
            final var record = new LinkedHashMap<String, Object>();
            record.put("metadata", meta);
            record.put("fields", fields);
            consumer.accept(record, obs);
            if (partial != null) {
                throw new Partial(partial);
            }
        }

        /* ---------------------------------------------------- structure */

        void structure() throws IOException {
            if (src.limited) {
                return;
            }
            final long size = src.size();
            final int n = (int) Math.min(TAIL_BYTES, size);
            var tail = src.read(size - n, n);
            int at = lastIndexOf(tail, "startxref");
            if (at < 0 && size > n) {
                final int m = (int) Math.min(RECOVERY_BYTES, size);
                tail = src.read(size - m, m);
                at = lastIndexOf(tail, "startxref");
            }
            long start = -1;
            if (at >= 0) {
                final var lex = new Lex(tail, 0, true);
                lex.pos = at + 9;
                try {
                    lex.skip();
                    if (lex.pos < lex.end && lex.b[lex.pos] >= '0' && lex.b[lex.pos] <= '9') {
                        final var v = lex.number();
                        if (v instanceof Long l && l >= 0 && l < size) {
                            start = l;
                        }
                    }
                } catch (final IOException e) {
                    start = -1;
                }
            }
            if (start >= 0) {
                try {
                    chain(start);
                } catch (final InvalidFormat | Partial e) {
                    if (sections.isEmpty()) {
                        sections.clear();
                        cache.clear();
                        recover();
                        return;
                    }
                    throw e;
                }
                if (!sections.isEmpty()) {
                    mergeTrailers();
                    return;
                }
            }
            recover();
        }

        void chain(final long first) throws IOException {
            final var visited = new HashSet<Long>();
            long next = first;
            boolean firstSection = true;
            while (next >= 0) {
                if (!visited.add(next)) {
                    chainLoop = true;
                    throw new Partial("PDF cross-reference chain loops");
                }
                if (sections.size() >= maxSections) {
                    throw new Partial("PDF cross-reference chain too long");
                }
                final Section s;
                try {
                    s = section(next);
                } catch (final InvalidFormat e) {
                    if (firstSection) {
                        throw e;
                    }
                    damaged = true;
                    throw new Partial("PDF cross-reference chain broken");
                }
                firstSection = false;
                sections.add(s);
                final var xs = s.trailer.get("XRefStm");
                if (!s.stream && xs instanceof Number x && x.longValue() >= 0 && visited.add(x.longValue())
                        && sections.size() < maxSections) {
                    try {
                        final var h = section(x.longValue());
                        h.hybrid = true;
                        sections.add(h);
                    } catch (final InvalidFormat e) {
                        damaged = true;
                    }
                }
                final var prev = s.trailer.get("Prev");
                next = prev instanceof Number p && p.longValue() >= 0 && p.longValue() < src.size() ? p.longValue()
                        : -1;
            }
        }

        Section section(final long off) throws IOException {
            final var probe = src.read(off, 32);
            int p = 0;
            while (p < probe.length && ws(probe[p] & 255)) {
                p++;
            }
            if (p + 4 <= probe.length && probe[p] == 'x' && probe[p + 1] == 'r' && probe[p + 2] == 'e'
                    && probe[p + 3] == 'f') {
                return table(off + p + 4);
            }
            if (p < probe.length && probe[p] >= '0' && probe[p] <= '9') {
                return xrefStream(off);
            }
            throw new InvalidFormat("Invalid PDF cross-reference section");
        }

        Section table(final long afterKeyword) throws IOException {
            final var s = new Section();
            final var subs = new ArrayList<Long>();
            long pos = afterKeyword;
            for (int i = 0; i < 10_000; i++) {
                final var w = src.read(pos, 256);
                final var lex = new Lex(w, pos, true);
                lex.skip();
                if (lex.startsWith("trailer")) {
                    final long at = pos + lex.pos + 7;
                    s.trailer = dictAt(at);
                    s.sub = subs.stream().mapToLong(Long::longValue).toArray();
                    return s;
                }
                final var a = lex.pos < lex.end ? lex.value(0) : null;
                final var b = lex.pos < lex.end ? lex.value(0) : null;
                if (!(a instanceof Long start) || !(b instanceof Long count) || start < 0 || count < 0
                        || count > Integer.MAX_VALUE) {
                    throw new InvalidFormat("Invalid PDF cross-reference subsection");
                }
                lex.skip();
                final long entries = pos + lex.pos;
                subs.add(start);
                subs.add(count);
                subs.add(entries);
                pos = entries + 20 * count;
                if (pos > src.size()) {
                    throw new InvalidFormat("Truncated PDF cross-reference table");
                }
            }
            throw new InvalidFormat("Too many PDF cross-reference subsections");
        }

        Map<String, Object> dictAt(final long off) throws IOException {
            final Object v = parseAt(off, lex -> lex.value(0));
            if (v instanceof Map<?, ?> m) {
                @SuppressWarnings("unchecked")
                final var r = (Map<String, Object>) m;
                return r;
            }
            throw new InvalidFormat("PDF trailer is not a dictionary");
        }

        Section xrefStream(final long off) throws IOException {
            final var obj = readIndirect(off, -1);
            if (!(obj.value() instanceof Map<?, ?> m) || obj.streamStart() < 0) {
                throw new InvalidFormat("Invalid PDF cross-reference stream");
            }
            @SuppressWarnings("unchecked")
            final var dict = (Map<String, Object>) m;
            if (!(dict.get("Type") instanceof Name t) || !"XRef".equals(t.v())) {
                throw new InvalidFormat("Invalid PDF cross-reference stream");
            }
            final var s = new Section();
            s.stream = true;
            s.trailer = dict;
            final var w = dict.get("W") instanceof List<?> l ? l : List.of();
            if (w.size() != 3) {
                throw new InvalidFormat("Invalid PDF cross-reference widths");
            }
            final int[] ws3 = new int[3];
            for (int i = 0; i < 3; i++) {
                final int v = intOf(w.get(i), -1);
                if (v < 0 || v > 8) {
                    throw new InvalidFormat("Invalid PDF cross-reference widths");
                }
                ws3[i] = v;
            }
            s.w0 = ws3[0];
            s.w1 = ws3[1];
            s.w2 = ws3[2];
            if (s.w0 + s.w1 + s.w2 == 0) {
                throw new InvalidFormat("Invalid PDF cross-reference widths");
            }
            final long size = intOf(dict.get("Size"), 0);
            if (dict.get("Index") instanceof List<?> idx && idx.size() % 2 == 0 && idx.size() <= 2 * MAX_ITEMS) {
                s.index = new long[idx.size()];
                for (int i = 0; i < s.index.length; i++) {
                    s.index[i] = intOf(idx.get(i), -1);
                    if (s.index[i] < 0) {
                        throw new InvalidFormat("Invalid PDF cross-reference index");
                    }
                }
            } else {
                s.index = new long[] { 0, size };
            }
            final var raw = streamData(dict, obj.streamStart());
            s.data = decode(dict, raw);
            retained += s.data.length;
            if (retained > 2L * maxInflate) {
                throw new Partial("PDF cross-reference streams exceed inspection limit");
            }
            return s;
        }

        void mergeTrailers() {
            for (final var s : sections) {
                if (s.hybrid) {
                    continue;
                }
                for (final var e : s.trailer.entrySet()) {
                    final var k = e.getKey();
                    if (List.of("Root", "Info", "ID", "Encrypt", "Size").contains(k)) {
                        trailer.putIfAbsent(k, e.getValue());
                    }
                }
            }
        }

        /** Bounded reconstruction from the last megabyte of the file. */
        void recover() throws IOException {
            reconstructed = true;
            sections.clear();
            final long size = src.size();
            final int n = (int) Math.min(RECOVERY_BYTES, size);
            final long from = size - n;
            final var buf = src.read(from, n);
            recovered = new HashMap<>();
            int xrefObject = -1;
            long xrefOffset = -1;
            Integer catalog = null;
            for (int i = 0; i + 3 <= buf.length; i++) {
                if (buf[i] != 'o' || buf[i + 1] != 'b' || buf[i + 2] != 'j' || i == 0 || !ws(buf[i - 1] & 255)
                        || i + 3 < buf.length && !ws(buf[i + 3] & 255) && !delim(buf[i + 3] & 255)) {
                    continue;
                }
                int p = i - 1;
                while (p >= 0 && ws(buf[p] & 255)) {
                    p--;
                }
                final int ge = p + 1;
                while (p >= 0 && buf[p] >= '0' && buf[p] <= '9') {
                    p--;
                }
                if (p + 1 == ge || p < 0 || !ws(buf[p] & 255)) {
                    continue;
                }
                while (p >= 0 && ws(buf[p] & 255)) {
                    p--;
                }
                final int ne = p + 1;
                while (p >= 0 && buf[p] >= '0' && buf[p] <= '9') {
                    p--;
                }
                if (p + 1 == ne || ne - (p + 1) > 9 || p >= 0 && !ws(buf[p] & 255) && !delim(buf[p] & 255)) {
                    continue;
                }
                final int num = Integer.parseInt(new String(buf, p + 1, ne - (p + 1), StandardCharsets.ISO_8859_1));
                if (recovered.size() < MAX_RECOVERED || recovered.containsKey(num)) {
                    recovered.put(num, from + p + 1);
                }
                final int lim = Math.min(buf.length, i + 300);
                final int q = indexOf(buf, "/Type", i);
                if (q > 0 && q < lim) {
                    final var ahead = new String(buf, q, Math.min(40, buf.length - q), StandardCharsets.ISO_8859_1);
                    if (ahead.replaceAll("\\s+", "").startsWith("/Type/XRef")) {
                        xrefObject = num;
                        xrefOffset = from + p + 1;
                    } else if (ahead.replaceAll("\\s+", "").startsWith("/Type/Catalog")) {
                        catalog = num;
                    }
                }
            }
            final var merged = new LinkedHashMap<String, Object>();
            int at = buf.length;
            for (int k = 0; k < 16; k++) {
                at = lastIndexOf(buf, "trailer", at - 1);
                if (at < 0) {
                    break;
                }
                final var lex = new Lex(buf, from, true);
                lex.pos = at + 7;
                try {
                    if (lex.value(0) instanceof Map<?, ?> m) {
                        for (final var e : m.entrySet()) {
                            merged.putIfAbsent((String) e.getKey(), e.getValue());
                        }
                    }
                } catch (final IOException e) {
                    // damaged trailer: try the previous one
                }
            }
            if (!merged.containsKey("Root") && xrefOffset >= 0) {
                try {
                    final var x = readIndirect(xrefOffset, xrefObject);
                    if (x.value() instanceof Map<?, ?> m) {
                        for (final var e : m.entrySet()) {
                            merged.putIfAbsent((String) e.getKey(), e.getValue());
                        }
                    }
                } catch (final InvalidFormat e) {
                    // ignore
                }
            }
            if (!merged.containsKey("Root") && catalog != null) {
                merged.put("Root", new Ref(catalog, 0));
            }
            if (!merged.containsKey("Root")) {
                throw new InvalidFormat("PDF cross-reference data not found");
            }
            trailer = merged;
            note("PDF cross-reference data damaged; metadata reconstructed from the end of the file");
        }

        /* ---------------------------------------------------- objects */

        <T> T parseAt(final long off, final Parse<T> p) throws IOException {
            int w = FIRST_WINDOW;
            while (true) {
                final long avail = src.size() - off;
                if (avail <= 0) {
                    throw new InvalidFormat("PDF offset outside file");
                }
                final int n = (int) Math.min(w, avail);
                final var buf = src.read(off, n);
                try {
                    return p.apply(new Lex(buf, off, n >= avail));
                } catch (final Eof e) {
                    if (n >= avail) {
                        throw new InvalidFormat("Truncated PDF object");
                    }
                    if (w >= MAX_WINDOW) {
                        throw new Partial("PDF object exceeds inspection limit");
                    }
                    w = Math.min(w * 4, MAX_WINDOW);
                }
            }
        }

        Indirect readIndirect(final long off, final int expected) throws IOException {
            return parseAt(off, lex -> {
                lex.skip();
                final var a = lex.value(0);
                final var b = lex.value(0);
                final var k = lex.value(0);
                if (!(a instanceof Long num) || !(b instanceof Long) || !(k instanceof Kw kw)
                        || !"obj".equals(kw.s())) {
                    throw new InvalidFormat("PDF object not found at offset");
                }
                if (expected >= 0 && num != expected) {
                    throw new InvalidFormat("PDF object number mismatch");
                }
                final var v = lex.value(0);
                if (v instanceof Kw) {
                    return new Indirect(null, -1);
                }
                long streamStart = -1;
                if (v instanceof Map) {
                    lex.skip();
                    if (!lex.complete && lex.pos + 8 > lex.end) {
                        throw new Eof();
                    }
                    if (lex.startsWith("stream")) {
                        int p = lex.pos + 6;
                        if (p < lex.end && lex.b[p] == '\r') {
                            p++;
                            if (p < lex.end && lex.b[p] == '\n') {
                                p++;
                            }
                        } else if (p < lex.end && lex.b[p] == '\n') {
                            p++;
                        }
                        streamStart = lex.base + p;
                    }
                }
                return new Indirect(v, streamStart);
            });
        }

        long[] lookup(final int num) throws IOException {
            if (recovered != null) {
                final var off = recovered.get(num);
                return off == null ? null : new long[] { 1, off, 0 };
            }
            for (final var s : sections) {
                final var e = s.stream ? streamEntry(s, num) : tableEntry(s, num);
                if (e != null) {
                    return e;
                }
            }
            return null;
        }

        long[] tableEntry(final Section s, final int num) throws IOException {
            for (int i = 0; i + 2 < s.sub.length; i += 3) {
                final long start = s.sub[i];
                final long count = s.sub[i + 1];
                if (num >= start && num < start + count) {
                    final var e = src.read(s.sub[i + 2] + 20 * (num - start), 20);
                    final var lex = new Lex(e, 0, true);
                    final var off = lex.value(0);
                    final var gen = lex.value(0);
                    lex.skip();
                    if (!(off instanceof Long o) || !(gen instanceof Long) || lex.pos >= lex.end) {
                        throw new InvalidFormat("Malformed PDF cross-reference entry");
                    }
                    final int type = e[lex.pos];
                    if (type == 'n') {
                        return new long[] { 1, o, 0 };
                    }
                    if (type == 'f') {
                        return new long[] { 0, 0, 0 };
                    }
                    throw new InvalidFormat("Malformed PDF cross-reference entry");
                }
            }
            return null;
        }

        long[] streamEntry(final Section s, final int num) {
            final int width = s.w0 + s.w1 + s.w2;
            long ord = 0;
            for (int i = 0; i + 1 < s.index.length; i += 2) {
                final long start = s.index[i];
                final long count = s.index[i + 1];
                if (num >= start && num < start + count) {
                    final long at = (ord + num - start) * width;
                    if (at + width > s.data.length) {
                        return null;
                    }
                    final long type = s.w0 == 0 ? 1 : field(s.data, (int) at, s.w0);
                    final long a = field(s.data, (int) at + s.w0, s.w1);
                    final long b = field(s.data, (int) at + s.w0 + s.w1, s.w2);
                    return new long[] { type, a, b };
                }
                ord += count;
            }
            return null;
        }

        static long field(final byte[] d, final int at, final int w) {
            long v = 0;
            for (int i = 0; i < w; i++) {
                v = v << 8 | d[at + i] & 255;
            }
            return v;
        }

        Object load(final int num) throws IOException {
            if (cache.containsKey(num)) {
                return cache.get(num);
            }
            if (!loading.add(num)) {
                throw new InvalidFormat("PDF reference loop");
            }
            try {
                if (++loads > maxObjects) {
                    throw new Partial("PDF object limit reached");
                }
                Object v = null;
                try {
                    final var e = lookup(num);
                    if (e != null && e[0] == 1) {
                        v = readIndirect(e[1], num).value();
                    } else if (e != null && e[0] == 2) {
                        v = fromStream((int) e[1], (int) e[2], num);
                    }
                } catch (final InvalidFormat e) {
                    damaged = true;
                }
                cache.put(num, v);
                return v;
            } finally {
                loading.remove(num);
            }
        }

        Object fromStream(final int stm, final int index, final int num) throws IOException {
            if (encrypted) {
                encryptedStreams = true;
                return null;
            }
            if (lastStm == null || lastStm.num() != stm) {
                lastStm = null;
                final var e = lookup(stm);
                if (e == null || e[0] != 1) {
                    throw new InvalidFormat("Invalid PDF object stream");
                }
                final var obj = readIndirect(e[1], stm);
                if (!(obj.value() instanceof Map<?, ?> m) || obj.streamStart() < 0) {
                    throw new InvalidFormat("Invalid PDF object stream");
                }
                @SuppressWarnings("unchecked")
                final var dict = (Map<String, Object>) m;
                final int count = intOf(dict.get("N"), -1);
                final int first = intOf(dict.get("First"), -1);
                if (count < 0 || count > MAX_OBJSTM_OBJECTS || first < 0) {
                    throw new InvalidFormat("Invalid PDF object stream");
                }
                final var data = decode(dict, streamData(dict, obj.streamStart()));
                if (first > data.length) {
                    throw new InvalidFormat("Invalid PDF object stream");
                }
                final var lex = new Lex(data, 0, true);
                final int[] nums = new int[count];
                final int[] offs = new int[count];
                for (int i = 0; i < count; i++) {
                    final var a = lex.value(0);
                    final var b = lex.value(0);
                    if (!(a instanceof Long x) || !(b instanceof Long y) || x > Integer.MAX_VALUE
                            || y > Integer.MAX_VALUE || lex.pos > first) {
                        throw new InvalidFormat("Invalid PDF object stream header");
                    }
                    nums[i] = (int) (long) x;
                    offs[i] = (int) (long) y;
                }
                lastStm = new ObjStm(stm, nums, offs, first, data);
            }
            final var s = lastStm;
            int i = index >= 0 && index < s.nums().length && s.nums()[index] == num ? index : -1;
            for (int k = 0; i < 0 && k < s.nums().length; k++) {
                if (s.nums()[k] == num) {
                    i = k;
                }
            }
            if (i < 0) {
                throw new InvalidFormat("PDF object missing from object stream");
            }
            final long at = (long) s.first() + s.offs()[i];
            if (at >= s.data().length) {
                throw new InvalidFormat("Invalid PDF object stream offset");
            }
            final var lex = new Lex(s.data(), 0, true);
            lex.pos = (int) at;
            try {
                final var v = lex.value(0);
                return v instanceof Kw ? null : v;
            } catch (final Eof e) {
                throw new InvalidFormat("Truncated PDF object in stream");
            }
        }

        Object resolve(Object v) throws IOException {
            for (int i = 0; i < 8 && v instanceof Ref r; i++) {
                v = load(r.num());
            }
            return v instanceof Ref ? null : v;
        }

        @SuppressWarnings("unchecked")
        Map<String, Object> dict(final Object v) throws IOException {
            return resolve(v) instanceof Map<?, ?> m ? (Map<String, Object>) m : null;
        }

        List<Object> list(final Object v) throws IOException {
            @SuppressWarnings("unchecked")
            final var l = resolve(v) instanceof List<?> x ? (List<Object>) x : null;
            return l;
        }

        /* ---------------------------------------------------- streams */

        byte[] streamData(final Map<String, Object> dict, final long start) throws IOException {
            final var l = dict.get("Length");
            long len = -1;
            if (l instanceof Long x) {
                len = x;
            } else if (l instanceof Ref && resolve(l) instanceof Long x) {
                len = x;
            }
            if (len > maxInflate) {
                throw new Partial("PDF stream exceeds inspection limit");
            }
            if (len >= 0 && start + len <= src.size()) {
                final var raw = src.read(start, (int) len);
                final var after = src.read(start + len, 24);
                int p = 0;
                while (p < after.length && ws(after[p] & 255)) {
                    p++;
                }
                if (indexOf(after, "endstream", p) == p) {
                    return raw;
                }
            }
            // length missing or wrong: look for the end marker
            final var out = new ByteArrayOutputStream();
            long pos = start;
            while (out.size() <= maxInflate && pos < src.size()) {
                final var chunk = src.read(pos, 64 * 1024 + 16);
                final int at = indexOf(chunk, "endstream", 0);
                if (at >= 0) {
                    out.write(chunk, 0, at);
                    final var all = out.toByteArray();
                    int e = all.length;
                    if (e > 0 && all[e - 1] == '\n') {
                        e--;
                    }
                    if (e > 0 && all[e - 1] == '\r') {
                        e--;
                    }
                    return Arrays.copyOf(all, e);
                }
                if (chunk.length <= 16 || chunk.length < 64 * 1024 + 16) {
                    break;
                }
                out.write(chunk, 0, 64 * 1024);
                pos += 64 * 1024;
            }
            throw new Partial("PDF stream exceeds inspection limit");
        }

        byte[] decode(final Map<String, Object> dict, byte[] raw) throws IOException {
            var f = resolve(dict.get("Filter"));
            var parms = resolve(dict.containsKey("DecodeParms") ? dict.get("DecodeParms") : dict.get("DP"));
            final var filters = new ArrayList<Object>();
            if (f instanceof List<?> l) {
                filters.addAll(l);
            } else if (f != null) {
                filters.add(f);
            }
            for (int i = 0; i < filters.size() && i < 4; i++) {
                final var name = resolve(filters.get(i));
                if (!(name instanceof Name n) || !"FlateDecode".equals(n.v()) && !"Fl".equals(n.v())) {
                    throw new Partial("Unsupported PDF stream filter");
                }
                Object p = parms instanceof List<?> pl ? (i < pl.size() ? pl.get(i) : null) : parms;
                final var pd = dict(p);
                raw = inflate(raw);
                raw = predictor(raw, pd);
            }
            return raw;
        }

        byte[] inflate(final byte[] in) throws IOException {
            final var inflater = new Inflater();
            try {
                inflater.setInput(in);
                var out = new byte[(int) Math.min(maxInflate, Math.max(1024, in.length * 4L))];
                int total = 0;
                final long ratio = 4096L * in.length + 65536;
                while (!inflater.finished()) {
                    if (total == out.length) {
                        if (total >= maxInflate) {
                            throw new Partial("PDF stream expands beyond inspection limit");
                        }
                        out = Arrays.copyOf(out, (int) Math.min(maxInflate, out.length * 2L));
                    }
                    final int n = inflater.inflate(out, total, out.length - total);
                    if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) {
                        break;
                    }
                    total += n;
                    if (total > ratio) {
                        throw new InvalidFormat("PDF stream compression ratio suspicious");
                    }
                }
                return Arrays.copyOf(out, total);
            } catch (final DataFormatException e) {
                throw new InvalidFormat("Corrupt PDF compressed stream");
            } finally {
                inflater.end();
            }
        }

        byte[] predictor(final byte[] d, final Map<String, Object> p) {
            if (p == null) {
                return d;
            }
            final int pred = intOf(p.get("Predictor"), 1);
            if (pred <= 1) {
                return d;
            }
            final int colors = Math.max(1, Math.min(32, intOf(p.get("Colors"), 1)));
            final int bpc = intOf(p.get("BitsPerComponent"), 8);
            final int columns = Math.max(1, Math.min(1 << 20, intOf(p.get("Columns"), 1)));
            if (bpc != 8 && bpc != 1 && bpc != 2 && bpc != 4 && bpc != 16) {
                return d;
            }
            final int bpp = Math.max(1, colors * bpc / 8);
            final long rowL = ((long) colors * bpc * columns + 7) / 8;
            if (rowL > (1 << 24)) {
                return d;
            }
            final int row = (int) rowL;
            if (pred == 2) {
                if (bpc == 8) {
                    final var o = d.clone();
                    for (int r = 0; r + row <= o.length; r += row) {
                        for (int i = bpp; i < row; i++) {
                            o[r + i] = (byte) (o[r + i] + o[r + i - bpp]);
                        }
                    }
                    return o;
                }
                return d;
            }
            final int stride = row + 1;
            final int rows = d.length / stride + (d.length % stride > 1 ? 1 : 0);
            final var o = new byte[rows * row];
            for (int r = 0; r < rows; r++) {
                final int in = r * stride;
                final int tag = d[in] & 255;
                final int len = Math.min(row, d.length - in - 1);
                final int out = r * row;
                final int up = out - row;
                for (int i = 0; i < len; i++) {
                    final int x = d[in + 1 + i] & 255;
                    final int a = i >= bpp ? o[out + i - bpp] & 255 : 0;
                    final int b = r > 0 ? o[up + i] & 255 : 0;
                    final int c = r > 0 && i >= bpp ? o[up + i - bpp] & 255 : 0;
                    final int v = switch (tag) {
                    case 1 -> x + a;
                    case 2 -> x + b;
                    case 3 -> x + (a + b) / 2;
                    case 4 -> x + paeth(a, b, c);
                    default -> x;
                    };
                    o[out + i] = (byte) v;
                }
            }
            return o;
        }

        static int paeth(final int a, final int b, final int c) {
            final int p = a + b - c;
            final int pa = Math.abs(p - a);
            final int pb = Math.abs(p - b);
            final int pc = Math.abs(p - c);
            return pa <= pb && pa <= pc ? a : pb <= pc ? b : c;
        }

        /* ---------------------------------------------------- sections of the report */

        void crossReference(final Map<String, Object> meta) {
            final var x = new LinkedHashMap<String, Object>();
            if (reconstructed) {
                x.put("reconstructed", true);
            }
            int tables = 0;
            int streams = 0;
            int hybrids = 0;
            for (final var s : sections) {
                if (s.hybrid) {
                    hybrids++;
                } else if (s.stream) {
                    streams++;
                } else {
                    tables++;
                }
            }
            if (!sections.isEmpty()) {
                x.put("kind", sections.get(0).stream ? "stream" : tables > 0 && hybrids > 0 ? "hybrid" : "table");
                x.put("sections", tables + streams);
                x.put("tableSections", tables);
                x.put("streamSections", streams);
                x.put("hybridSections", hybrids);
                final boolean lin = meta.get("linearized") instanceof Map;
                x.put("incrementalUpdates", Math.max(0, tables + streams - (lin ? 2 : 1)));
            }
            if (chainLoop) {
                x.put("loop", true);
            }
            if (trailer.get("Size") instanceof Long size) {
                x.put("size", size);
            }
            meta.put("crossReference", x);
        }

        void security(final Map<String, Object> out) throws IOException {
            if (!trailer.containsKey("Encrypt")) {
                out.put("encrypted", false);
                return;
            }
            encrypted = true;
            out.put("encrypted", true);
            out.put("note", "strings are encrypted: Info and catalog strings are not decoded");
            final var e = dict(trailer.get("Encrypt"));
            if (e == null) {
                return;
            }
            put(out, "filter", nameOf(e.get("Filter")));
            put(out, "subFilter", nameOf(e.get("SubFilter")));
            final int v = intOf(e.get("V"), 0);
            final int r = intOf(e.get("R"), 0);
            out.put("v", v);
            out.put("r", r);
            String method = null;
            int bits = e.containsKey("Length") ? intOf(e.get("Length"), 40) : 40;
            if (v >= 4) {
                final var cf = dict(e.get("CF"));
                final var stm = nameOf(e.get("StmF"));
                put(out, "streamFilter", stm);
                put(out, "stringFilter", nameOf(e.get("StrF")));
                final var f = cf == null || stm == null ? null : dict(cf.get(stm));
                if (f != null) {
                    method = nameOf(f.get("CFM"));
                    put(out, "cryptFilterMethod", method);
                    if (f.get("Length") != null) {
                        final int l = intOf(f.get("Length"), 0);
                        bits = l >= 40 ? l : l * 8;
                    }
                }
                if (v == 5 || "AESV3".equals(method)) {
                    bits = 256;
                } else if ("AESV2".equals(method) || bits == 40) {
                    bits = 128;
                }
            }
            out.put("keyLengthBits", bits);
            final String algorithm;
            if ("AESV3".equals(method) || v == 5) {
                algorithm = "AES-256";
            } else if ("AESV2".equals(method)) {
                algorithm = "AES-128";
            } else {
                algorithm = "RC4-" + bits;
            }
            out.put("algorithm", algorithm);
            if (e.get("EncryptMetadata") instanceof Boolean b) {
                out.put("encryptMetadata", b);
            }
            if (e.get("P") instanceof Number pn) {
                final int p = (int) pn.longValue();
                out.put("permissionBits", String.format("0x%08x", p));
                final var perms = new LinkedHashMap<String, Object>();
                perms.put("print", (p & 1 << 2) != 0);
                perms.put("modify", (p & 1 << 3) != 0);
                perms.put("copyOrExtract", (p & 1 << 4) != 0);
                perms.put("annotate", (p & 1 << 5) != 0);
                perms.put("fillForms", (p & 1 << 8) != 0);
                perms.put("accessibilityExtract", (p & 1 << 9) != 0);
                perms.put("assemble", (p & 1 << 10) != 0);
                perms.put("printHighQuality", (p & 1 << 11) != 0);
                out.put("permissions", perms);
            }
        }

        void document(final Map<String, Object> out, final String version, final Map<String, Object> linear)
                throws IOException {
            put(out, "version", version);
            out.put("linearized", linear != null);
            final var ids = list(trailer.get("ID"));
            if (ids != null && !ids.isEmpty()) {
                final var l = new ArrayList<String>();
                for (int i = 0; i < Math.min(2, ids.size()); i++) {
                    if (resolve(ids.get(i)) instanceof PStr s) {
                        final var sb = new StringBuilder();
                        for (int k = 0; k < Math.min(16, s.b().length); k++) {
                            sb.append(String.format("%02x", s.b()[k] & 255));
                        }
                        l.add(sb + (s.b().length > 16 ? "..." : ""));
                    }
                }
                out.put("id", l);
                if (l.size() == 2) {
                    out.put("modifiedSinceCreation", !l.get(0).equals(l.get(1)));
                }
            }
            final var info = trailer.containsKey("Info") ? dict(trailer.get("Info")) : null;
            if (info == null) {
                out.put("info", null);
                return;
            }
            final var m = new LinkedHashMap<String, Object>();
            if (encrypted) {
                m.put("keys", new ArrayList<>(info.keySet().stream().limit(20).map(k -> clean(k, 64)).toList()));
                m.put("decoded", false);
                out.put("info", m);
                return;
            }
            for (final var k : List.of("Title", "Author", "Subject", "Keywords", "Creator", "Producer")) {
                if (resolve(info.get(k)) instanceof PStr s) {
                    m.put(k.toLowerCase(java.util.Locale.ROOT), text(s.b()));
                }
            }
            for (final var k : List.of("CreationDate", "ModDate")) {
                if (resolve(info.get(k)) instanceof PStr s) {
                    final var t = text(s.b());
                    final var iso = isoDate(t);
                    m.put(Character.toLowerCase(k.charAt(0)) + k.substring(1), iso != null ? iso : t);
                    if (iso == null) {
                        m.put(Character.toLowerCase(k.charAt(0)) + k.substring(1) + "Valid", false);
                    }
                }
            }
            put(m, "trapped", nameOf(resolve(info.get("Trapped")) instanceof PStr s ? new Name(text(s.b()))
                    : resolve(info.get("Trapped"))));
            final var custom = info.keySet().stream().filter(k -> !List.of("Title", "Author", "Subject", "Keywords",
                    "Creator", "Producer", "CreationDate", "ModDate", "Trapped").contains(k)).count();
            if (custom > 0) {
                m.put("customKeys", custom);
            }
            out.put("info", m);
            final var hint = generator(m);
            if (hint != null) {
                out.put("generatorHint", hint);
            }
        }

        void catalog(final Map<String, Object> out) throws IOException {
            final var root = dict(trailer.get("Root"));
            if (root == null) {
                out.put("present", false);
                return;
            }
            out.put("present", true);
            put(out, "version", nameOf(root.get("Version")));
            put(out, "pageLayout", nameOf(root.get("PageLayout")));
            put(out, "pageMode", nameOf(root.get("PageMode")));
            if (root.containsKey("Lang")) {
                if (encrypted) {
                    out.put("lang", null);
                } else if (resolve(root.get("Lang")) instanceof PStr s) {
                    out.put("lang", text(s.b()));
                }
            }
            out.put("hasXmpMetadata", root.containsKey("Metadata"));
            out.put("hasOutlines", root.containsKey("Outlines"));
            out.put("hasLayers", root.containsKey("OCProperties"));
            final var mark = dict(root.get("MarkInfo"));
            final boolean marked = mark != null && Boolean.TRUE.equals(mark.get("Marked"));
            out.put("tagged", root.containsKey("StructTreeRoot") || marked);
            out.put("hasOpenAction", root.containsKey("OpenAction"));
            out.put("hasAdditionalActions", root.containsKey("AA"));
            out.put("hasPermissions", root.containsKey("Perms"));
            out.put("hasValidationInfo", root.containsKey("DSS"));
            out.put("isPortfolio", root.containsKey("Collection"));
            final var ext = root.get("Extensions") instanceof Map<?, ?> em ? em : null;
            if (ext != null) {
                out.put("extensions", ext.keySet().stream().limit(10).map(k -> clean(String.valueOf(k), 32)).toList());
            }
            if (root.containsKey("AcroForm")) {
                final var form = dict(root.get("AcroForm"));
                final var f = new LinkedHashMap<String, Object>();
                f.put("present", true);
                if (form != null) {
                    final var fields = list(form.get("Fields"));
                    if (fields != null) {
                        f.put("fieldCount", fields.size());
                        if (fields.size() >= MAX_ITEMS) {
                            f.put("fieldCountCapped", true);
                        }
                    }
                    f.put("hasXfa", form.containsKey("XFA"));
                    if (form.get("NeedAppearances") instanceof Boolean b) {
                        f.put("needAppearances", b);
                    }
                    if (form.get("SigFlags") instanceof Long s) {
                        f.put("signed", (s & 1) != 0);
                    }
                }
                out.put("acroForm", f);
            } else {
                out.put("acroForm", null);
            }
            if (root.containsKey("Names")) {
                final var names = dict(root.get("Names"));
                if (names != null) {
                    final var keys = names.keySet().stream().limit(20).map(k -> clean(k, 32)).toList();
                    out.put("names", keys);
                    out.put("hasJavaScript", names.containsKey("JavaScript"));
                    out.put("hasEmbeddedFiles", names.containsKey("EmbeddedFiles"));
                } else {
                    out.put("names", List.of());
                }
            }
        }

        void pages(final Map<String, Object> out, final Map<String, Object> linear) throws IOException {
            if (linear != null && linear.get("pageCount") != null) {
                out.put("pageCountHint", linear.get("pageCount"));
            }
            final var root = dict(trailer.get("Root"));
            final var tree = root == null ? null : dict(root.get("Pages"));
            if (tree == null) {
                return;
            }
            final var count = resolve(tree.get("Count"));
            if (count instanceof Long c) {
                out.put("pageCount", c);
            }
            Map<String, Object> node = tree;
            Object mediaBox = node.get("MediaBox");
            Object rotate = node.get("Rotate");
            final var seen = new HashSet<Object>();
            for (int depth = 0; depth < 24; depth++) {
                final var kids = list(node.get("Kids"));
                if (kids == null || kids.isEmpty()) {
                    break;
                }
                final var first = kids.get(0);
                if (first instanceof Ref r && !seen.add(r.num())) {
                    break;
                }
                final var next = dict(first);
                if (next == null) {
                    break;
                }
                node = next;
                if (node.containsKey("MediaBox")) {
                    mediaBox = node.get("MediaBox");
                }
                if (node.containsKey("Rotate")) {
                    rotate = node.get("Rotate");
                }
            }
            final var box = list(mediaBox);
            if (box != null && box.size() == 4) {
                final double[] v = new double[4];
                for (int i = 0; i < 4; i++) {
                    v[i] = num(resolve(box.get(i)));
                }
                final var page = new LinkedHashMap<String, Object>();
                page.put("mediaBox", List.of(round(v[0]), round(v[1]), round(v[2]), round(v[3])));
                final double unit = resolve(node.get("UserUnit")) instanceof Number u && u.doubleValue() > 0
                        && u.doubleValue() < 1e6 ? u.doubleValue() : 1.0;
                final double w = Math.abs(v[2] - v[0]) * unit;
                final double h = Math.abs(v[3] - v[1]) * unit;
                int rot = intOf(resolve(rotate), 0) % 360;
                if (rot < 0) {
                    rot += 360;
                }
                page.put("widthPt", round(w));
                page.put("heightPt", round(h));
                page.put("widthMm", round(w * 25.4 / 72));
                page.put("heightMm", round(h * 25.4 / 72));
                page.put("rotate", rot);
                if (unit != 1.0) {
                    page.put("userUnit", round(unit));
                }
                final boolean swap = rot == 90 || rot == 270;
                page.put("orientation", (swap ? w > h : h > w) ? "portrait" : w == h ? "square" : "landscape");
                put(page, "paperSize", paper(w, h));
                out.put("firstPage", page);
            }
        }
    }

    /* ------------------------------------------------------------------ helpers */

    private static void put(final Map<String, Object> m, final String k, final Object v) {
        if (v != null) {
            m.put(k, v);
        }
    }

    private static Object round(final double d) {
        return Math.round(d * 100.0) / 100.0;
    }

    private static double num(final Object o) {
        return o instanceof Number n && Double.isFinite(n.doubleValue()) ? n.doubleValue() : 0;
    }

    private static int intOf(final Object o, final int def) {
        return o instanceof Number n ? (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, n.longValue()))
                : def;
    }

    private static String nameOf(final Object o) {
        return o instanceof Name n ? clean(n.v(), 64) : null;
    }

    private static String clean(final String s, final int max) {
        final var sb = new StringBuilder(Math.min(s.length(), max));
        for (int i = 0; i < s.length() && sb.length() < max; i++) {
            final char c = s.charAt(i);
            sb.append(c < 32 || c == 127 ? ' ' : c);
        }
        return sb.toString();
    }

    private static int indexOf(final byte[] b, final String s, final int from) {
        final int n = s.length();
        outer: for (int i = Math.max(0, from); i + n <= b.length; i++) {
            for (int k = 0; k < n; k++) {
                if (b[i + k] != s.charAt(k)) {
                    continue outer;
                }
            }
            return i;
        }
        return -1;
    }

    private static int lastIndexOf(final byte[] b, final String s) {
        return lastIndexOf(b, s, b.length - 1);
    }

    private static int lastIndexOf(final byte[] b, final String s, final int from) {
        final int n = s.length();
        outer: for (int i = Math.min(from, b.length - n); i >= 0; i--) {
            for (int k = 0; k < n; k++) {
                if (b[i + k] != s.charAt(k)) {
                    continue outer;
                }
            }
            return i;
        }
        return -1;
    }

    private static boolean binaryMarker(final byte[] head, final int h) {
        int i = h;
        while (i < head.length && head[i] != '\n' && head[i] != '\r') {
            i++;
        }
        while (i < head.length && (head[i] == '\n' || head[i] == '\r')) {
            i++;
        }
        if (i >= head.length || head[i] != '%') {
            return false;
        }
        int high = 0;
        for (int k = i + 1; k < Math.min(head.length, i + 9) && head[k] != '\n' && head[k] != '\r'; k++) {
            if ((head[k] & 128) != 0) {
                high++;
            }
        }
        return high >= 4;
    }

    private static Map<String, Object> linearized(final byte[] head, final int h) {
        final int at = indexOf(head, "/Linearized", h);
        if (at < 0) {
            return null;
        }
        final int start = lastIndexOf(head, "<<", at);
        if (start < 0) {
            return null;
        }
        try {
            final var lex = new Lex(head, 0, true);
            lex.pos = start;
            if (!(lex.value(0) instanceof Map<?, ?> m)) {
                return null;
            }
            final var out = new LinkedHashMap<String, Object>();
            out.put("version", m.get("Linearized") instanceof Number n ? n.doubleValue() : null);
            if (m.get("N") instanceof Long n) {
                out.put("pageCount", n);
            }
            if (m.get("L") instanceof Long l) {
                out.put("declaredLength", l);
            }
            if (m.get("O") instanceof Long o) {
                out.put("firstPageObject", o);
            }
            return out;
        } catch (final IOException e) {
            return null;
        }
    }

    private static final char[] PDFDOC_LOW = { '˘', 'ˇ', 'ˆ', '˙', '˝', '˛', '˚', '˜' };
    private static final char[] PDFDOC_HIGH = { '•', '†', '‡', '…', '—', '–', 'ƒ', '⁄', '‹', '›', '−', '‰', '„', '“',
            '”', '‘', '’', '‚', '™', 'ﬁ', 'ﬂ', 'Ł', 'Œ', 'Š', 'Ÿ', 'Ž', 'ı', 'ł', 'œ', 'š', 'ž' };

    /** Decodes a text string (UTF-16BE or UTF-8 with BOM, otherwise PDFDocEncoding), truncated to 300 characters. */
    static String text(final byte[] b) {
        final String s;
        if (b.length >= 2 && (b[0] & 255) == 0xFE && (b[1] & 255) == 0xFF) {
            s = new String(b, 2, Math.min(b.length - 2, 2 * (MAX_TEXT + 2)) & ~1, StandardCharsets.UTF_16BE);
        } else if (b.length >= 2 && (b[0] & 255) == 0xFF && (b[1] & 255) == 0xFE) {
            s = new String(b, 2, Math.min(b.length - 2, 2 * (MAX_TEXT + 2)) & ~1, StandardCharsets.UTF_16LE);
        } else if (b.length >= 3 && (b[0] & 255) == 0xEF && (b[1] & 255) == 0xBB && (b[2] & 255) == 0xBF) {
            s = new String(b, 3, Math.min(b.length - 3, 4 * (MAX_TEXT + 2)), StandardCharsets.UTF_8);
        } else {
            final var sb = new StringBuilder();
            for (int i = 0; i < b.length && sb.length() < MAX_TEXT + 1; i++) {
                final int c = b[i] & 255;
                if (c >= 0x18 && c <= 0x1f) {
                    sb.append(PDFDOC_LOW[c - 0x18]);
                } else if (c >= 0x80 && c <= 0x9e) {
                    sb.append(PDFDOC_HIGH[c - 0x80]);
                } else if (c == 0xa0) {
                    sb.append('€');
                } else if (c == 0x9f || c == 0xad) {
                    sb.append(' ');
                } else {
                    sb.append((char) c);
                }
            }
            s = sb.toString();
        }
        final var cleaned = clean(s, MAX_TEXT);
        return s.length() > MAX_TEXT ? cleaned + "..." : cleaned;
    }

    /** Converts a PDF date (D:YYYYMMDDHHmmSSOHH'mm') to ISO 8601, or returns null. */
    static String isoDate(final String raw) {
        var s = raw.trim();
        if (s.startsWith("D:")) {
            s = s.substring(2);
        }
        final int[] def = { 0, 1, 1, 0, 0, 0 };
        final int[] len = { 4, 2, 2, 2, 2, 2 };
        int p = 0;
        for (int i = 0; i < 6; i++) {
            if (p + len[i] > s.length() || !isDigits(s, p, len[i])) {
                if (i == 0) {
                    return null;
                }
                break;
            }
            def[i] = Integer.parseInt(s.substring(p, p + len[i]));
            p += len[i];
        }
        if (def[1] < 1 || def[1] > 12 || def[2] < 1 || def[2] > 31 || def[3] > 23 || def[4] > 59 || def[5] > 60) {
            return null;
        }
        var zone = "";
        if (p < s.length()) {
            final char o = s.charAt(p);
            if (o == 'Z') {
                zone = "Z";
            } else if (o == '+' || o == '-') {
                final var rest = s.substring(p + 1).replace("'", "");
                final int hh = rest.length() >= 2 && isDigits(rest, 0, 2) ? Integer.parseInt(rest.substring(0, 2)) : 0;
                final int mm = rest.length() >= 4 && isDigits(rest, 2, 2) ? Integer.parseInt(rest.substring(2, 4)) : 0;
                if (hh > 23 || mm > 59) {
                    return null;
                }
                zone = String.format("%c%02d:%02d", o, hh, mm);
            }
        }
        return String.format("%04d-%02d-%02dT%02d:%02d:%02d%s", def[0], def[1], def[2], def[3], def[4], def[5], zone);
    }

    private static boolean isDigits(final String s, final int at, final int n) {
        for (int i = at; i < at + n; i++) {
            if (s.charAt(i) < '0' || s.charAt(i) > '9') {
                return false;
            }
        }
        return true;
    }

    private static String generator(final Map<String, Object> info) {
        final var all = (String.valueOf(info.getOrDefault("producer", "")) + " "
                + String.valueOf(info.getOrDefault("creator", ""))).toLowerCase(java.util.Locale.ROOT);
        final String[][] known = { { "pdftex", "LaTeX (pdfTeX)" }, { "xetex", "LaTeX (XeTeX)" },
                { "luatex", "LaTeX (LuaTeX)" }, { "latex", "LaTeX" }, { "microsoft", "Microsoft Office" },
                { "acrobat distiller", "Adobe Acrobat Distiller" }, { "adobe pdf library", "Adobe PDF Library" },
                { "indesign", "Adobe InDesign" }, { "ghostscript", "Ghostscript" }, { "cairo", "Cairo" },
                { "skia/pdf", "Chrome/Skia" }, { "itext", "iText" }, { "reportlab", "ReportLab" },
                { "libreoffice", "LibreOffice" }, { "openoffice", "OpenOffice" },
                { "quartz pdfcontext", "macOS Quartz" }, { "wkhtmltopdf", "wkhtmltopdf" }, { "tcpdf", "TCPDF" },
                { "fpdf", "FPDF" }, { "prince", "Prince" }, { "apache fop", "Apache FOP" },
                { "pdfbox", "Apache PDFBox" }, { "matplotlib", "Matplotlib" }, { "weasyprint", "WeasyPrint" },
                { "pdfium", "PDFium" } };
        for (final var k : known) {
            if (all.contains(k[0])) {
                return k[1];
            }
        }
        return null;
    }

    private static String paper(final double w, final double h) {
        final double[][] sizes = { { 2384, 3370 }, { 1684, 2384 }, { 1191, 1684 }, { 842, 1191 }, { 595, 842 },
                { 420, 595 }, { 298, 420 }, { 612, 792 }, { 612, 1008 }, { 792, 1224 }, { 522, 756 }, { 709, 1001 },
                { 499, 709 } };
        final String[] names = { "A0", "A1", "A2", "A3", "A4", "A5", "A6", "Letter", "Legal", "Tabloid", "Executive",
                "B4", "B5" };
        final double lo = Math.min(w, h);
        final double hi = Math.max(w, h);
        for (int i = 0; i < sizes.length; i++) {
            if (Math.abs(lo - sizes[i][0]) <= 3 && Math.abs(hi - sizes[i][1]) <= 3) {
                return names[i];
            }
        }
        return null;
    }
}
