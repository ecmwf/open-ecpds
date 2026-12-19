// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.PushbackInputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.StreamReadConstraints;

/** Shared helpers of the structured text inspectors (JSON, GeoJSON, XML): bounded input, sniffing, formatting. */
final class StructuredText {
    static final String UNICODE_SCOPE = "Sample values are real content of the file and may be sensitive";

    private StructuredText() {
    }

    static void checkInterrupt() throws IOException {
        if (Thread.currentThread().isInterrupted()) {
            throw new IOException("Inspection interrupted");
        }
    }

    /**
     * Byte-capped stream: reports end of input once the cap is reached (capped is then true if more data existed).
     * Optionally guards the size of a single markup construct (tag, attribute list, comment) for XML.
     */
    static final class Counted extends InputStream {
        private final InputStream in;
        private final long cap;
        private final long maxMarkup;
        private long read;
        boolean capped;
        boolean markupTooLong;
        // XML markup guard: 0 text, 1 in tag, 2 in CDATA
        private int state;
        private long run;
        private final byte[] head = new byte[8];
        private int cdataMatch;
        private int dashes;

        Counted(final InputStream in, final long cap, final long maxMarkup) {
            this.in = in;
            this.cap = cap;
            this.maxMarkup = maxMarkup;
        }

        long bytes() {
            return read;
        }

        boolean stopped() {
            return capped || markupTooLong;
        }

        @Override
        public int read() throws IOException {
            final byte[] one = new byte[1];
            final int n = read(one, 0, 1);
            return n <= 0 ? -1 : one[0] & 0xff;
        }

        @Override
        public int read(final byte[] b, final int off, final int len) throws IOException {
            checkInterrupt();
            if (len == 0) {
                return 0;
            }
            if (stopped()) {
                return -1;
            }
            final long remaining = cap - read;
            if (remaining <= 0) {
                if (in.read() >= 0) {
                    capped = true;
                }
                return -1;
            }
            int n = in.read(b, off, (int) Math.min(len, Math.min(remaining, 65536)));
            if (n <= 0) {
                return n;
            }
            if (maxMarkup > 0) {
                n = guard(b, off, n);
                if (n <= 0) {
                    return -1;
                }
            }
            read += n;
            return n;
        }

        private int guard(final byte[] b, final int off, final int n) {
            for (int i = off; i < off + n; i++) {
                final byte c = b[i];
                if (state == 0) {
                    if (c == '<') {
                        state = 1;
                        run = 0;
                        dashes = 0;
                    }
                } else if (state == 1) {
                    if (run < head.length) {
                        head[(int) run] = c;
                    }
                    run++;
                    final int d = dashes;
                    dashes = c == '-' ? d + 1 : 0;
                    final boolean comment = run >= 3 && head[0] == '!' && head[1] == '-' && head[2] == '-';
                    if (run == 8 && head[0] == '!' && head[1] == '[' && head[2] == 'C' && head[3] == 'D'
                            && head[4] == 'A' && head[5] == 'T' && head[6] == 'A' && head[7] == '[') {
                        state = 2;
                        cdataMatch = 0;
                    } else if (c == '>' && (!comment || d >= 2)) {
                        state = 0;
                    } else if (run > maxMarkup) {
                        markupTooLong = true;
                        return i - off;
                    }
                } else {
                    if (c == ']') {
                        cdataMatch = Math.min(2, cdataMatch + 1);
                    } else if (c == '>' && cdataMatch >= 2) {
                        state = 0;
                        cdataMatch = 0;
                    } else {
                        cdataMatch = 0;
                    }
                }
            }
            return n;
        }
    }

    /** Result of the sniffing of the beginning of a text file. */
    record Sniff(Charset charset, boolean bom, String encoding, int first, boolean supported) {
    }

    static final int SAMPLE = 4096;

    /** Reads (and pushes back) the beginning of the stream. */
    static byte[] peek(final PushbackInputStream in) throws IOException {
        final byte[] sample = new byte[SAMPLE];
        int size = 0;
        while (size < sample.length) {
            final int n = in.read(sample, size, sample.length - size);
            if (n < 0) {
                break;
            }
            size += n;
        }
        if (size > 0) {
            in.unread(sample, 0, size);
        }
        final byte[] result = new byte[size];
        System.arraycopy(sample, 0, result, 0, size);
        return result;
    }

    static Sniff sniff(final byte[] s) {
        final int n = s.length;
        Charset cs = StandardCharsets.UTF_8;
        int skip = 0;
        boolean bom = false;
        String name = "UTF-8";
        if (n >= 3 && (s[0] & 0xff) == 0xEF && (s[1] & 0xff) == 0xBB && (s[2] & 0xff) == 0xBF) {
            skip = 3;
            bom = true;
        } else if (n >= 4 && (s[0] & 0xff) == 0xFF && (s[1] & 0xff) == 0xFE && s[2] == 0 && s[3] == 0
                || n >= 4 && s[0] == 0 && s[1] == 0 && (s[2] & 0xff) == 0xFE && (s[3] & 0xff) == 0xFF
                || n >= 4 && s[0] == 0 && s[1] == 0 && s[2] == 0 && s[3] != 0
                || n >= 4 && s[0] != 0 && s[1] == 0 && s[2] == 0 && s[3] == 0) {
            return new Sniff(null, false, "UTF-32", -1, false);
        } else if (n >= 2 && (s[0] & 0xff) == 0xFE && (s[1] & 0xff) == 0xFF) {
            cs = StandardCharsets.UTF_16BE;
            skip = 2;
            bom = true;
        } else if (n >= 2 && (s[0] & 0xff) == 0xFF && (s[1] & 0xff) == 0xFE) {
            cs = StandardCharsets.UTF_16LE;
            skip = 2;
            bom = true;
        } else if (n >= 2 && s[0] == 0 && s[1] != 0) {
            cs = StandardCharsets.UTF_16BE;
        } else if (n >= 2 && s[0] != 0 && s[1] == 0) {
            cs = StandardCharsets.UTF_16LE;
        }
        name = cs.name().replace("-", "-") + (bom ? " (BOM)" : "");
        int first = -1;
        if (cs == StandardCharsets.UTF_8) {
            for (int i = skip; i < n; i++) {
                final int c = s[i] & 0xff;
                if (c != ' ' && c != '\t' && c != '\n' && c != '\r') {
                    first = c < 0x80 ? c : 0x80;
                    break;
                }
            }
        } else {
            final boolean be = cs == StandardCharsets.UTF_16BE;
            for (int i = skip; i + 1 < n; i += 2) {
                final int c = be ? (s[i] & 0xff) << 8 | s[i + 1] & 0xff : (s[i + 1] & 0xff) << 8 | s[i] & 0xff;
                if (c != ' ' && c != '\t' && c != '\n' && c != '\r') {
                    first = c;
                    break;
                }
            }
        }
        return new Sniff(cs, bom, name, first, true);
    }

    static JsonFactory jsonFactory(final int maxNesting, final int maxString) {
        final JsonFactory factory = new JsonFactory();
        factory.setStreamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(maxNesting)
                .maxStringLength(maxString).maxNumberLength(100).maxNameLength(1000).build());
        factory.disable(com.fasterxml.jackson.core.JsonParser.Feature.AUTO_CLOSE_SOURCE);
        return factory;
    }

    /** Printable, bounded copy of a value. */
    static String clip(final String value, final int max) {
        if (value == null) {
            return "";
        }
        final int limit = Math.min(value.length(), max);
        final StringBuilder out = new StringBuilder(limit + 1);
        for (int i = 0; i < limit; i++) {
            final char c = value.charAt(i);
            out.append(c < 0x20 || c == 0x7f ? ' ' : c);
        }
        if (value.length() > max) {
            if (out.length() > 0 && Character.isHighSurrogate(out.charAt(out.length() - 1))) {
                out.setLength(out.length() - 1);
            }
            out.append('…');
        } else if (out.length() > 0 && Character.isHighSurrogate(out.charAt(out.length() - 1))) {
            out.setLength(out.length() - 1);
        }
        return out.toString();
    }

    static String num(final double v) {
        if (v == Math.rint(v) && Math.abs(v) < 1e15) {
            return Long.toString((long) v);
        }
        return Double.toString(v);
    }

    static String join(final List<String> values, final String separator) {
        return String.join(separator, values);
    }

    static Map<String, String> identity(final String format, final String kind, final String type) {
        final Map<String, String> identity = new java.util.LinkedHashMap<>();
        identity.put("format", format);
        identity.put("kind", kind);
        identity.put("type", type);
        return identity;
    }
}
