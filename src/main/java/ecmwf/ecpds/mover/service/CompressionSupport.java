// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Shared helpers of the compression container inspectors (gzip, bzip2, xz and zstd). Only headers/trailers are read.
 */
final class CompressionSupport {
    private CompressionSupport() {
    }

    /** Positioned reader over the input: random access when the input is seekable, forward skipping otherwise. */
    static final class Src {
        private final InputStream in;
        private final InspectionSeekable seekable;
        private long cur;

        Src(final InputStream in) {
            this.in = in;
            this.seekable = in instanceof InspectionSeekable s ? s : null;
        }

        boolean random() {
            return seekable != null;
        }

        /** The length of the input, or -1 if unknown. */
        long length() {
            return seekable != null ? seekable.length() : -1;
        }

        /** The number of bytes fetched from the source so far. */
        long fetched() {
            return seekable != null ? seekable.fetched() : cur;
        }

        long position() {
            return cur;
        }

        void seek(final long position) throws IOException {
            if (Thread.currentThread().isInterrupted()) {
                throw new InterruptedIOException("Inspection interrupted");
            }
            if (position == cur) {
                return;
            }
            final long length = length();
            if (position < 0 || (length >= 0 && position > length)) {
                throw new InspectionScanner.InvalidFormat("Invalid offset");
            }
            if (seekable != null) {
                seekable.seek(position);
            } else {
                if (position < cur) {
                    throw new InspectionScanner.Partial("Random access is required for this information");
                }
                try {
                    in.skipNBytes(position - cur);
                } catch (final EOFException eof) {
                    throw new InspectionScanner.InvalidFormat("Truncated file");
                }
            }
            cur = position;
        }

        /** Reads up to n bytes (fewer only at the end of the input). */
        byte[] some(final int n) throws IOException {
            if (n < 0) {
                throw new InspectionScanner.InvalidFormat("Invalid length");
            }
            final byte[] b = new byte[n];
            int done = 0;
            while (done < n) {
                final int r = in.read(b, done, n - done);
                if (r < 0) {
                    break;
                }
                done += r;
            }
            cur += done;
            return done == n ? b : java.util.Arrays.copyOf(b, done);
        }

        byte[] exact(final int n) throws IOException {
            final byte[] b = some(n);
            if (b.length != n) {
                throw new InspectionScanner.InvalidFormat("Truncated file");
            }
            return b;
        }

        byte[] exact(final long position, final int n) throws IOException {
            seek(position);
            return exact(n);
        }
    }

    static int u8(final byte[] b, final int o) {
        return b[o] & 255;
    }

    static long le(final byte[] b, final int o, final int n) {
        long v = 0;
        for (int i = n - 1; i >= 0; i--) {
            v = (v << 8) | (b[o + i] & 255);
        }
        return v;
    }

    static long be(final byte[] b, final int o, final int n) {
        long v = 0;
        for (int i = 0; i < n; i++) {
            v = (v << 8) | (b[o + i] & 255);
        }
        return v;
    }

    static String hex(final long v, final int digits) {
        return String.format("%0" + digits + "x", v);
    }

    /** Printable, bounded rendering of untrusted text. */
    static String text(final byte[] b, final int length, final int max) {
        final int n = Math.min(length, max);
        final var sb = new StringBuilder(n + 3);
        for (int i = 0; i < n; i++) {
            final int c = b[i] & 255;
            sb.append(c < 32 || c == 127 ? '?' : (char) c);
        }
        if (length > max) {
            sb.append("...");
        }
        return sb.toString();
    }

    static Double ratio(final long uncompressed, final long compressed) {
        return compressed <= 0 || uncompressed < 0 ? null
                : Math.round((double) uncompressed / compressed * 1000.0) / 1000.0;
    }

    static Map<String, Object> map() {
        return new LinkedHashMap<>();
    }

    static Map<String, Object> field(final int index, final Map<String, Object> metadata) {
        final Map<String, Object> f = map();
        f.put("index", index);
        f.put("metadata", metadata);
        return f;
    }

    static Map<String, Object> record(final Map<String, Object> metadata, final List<Map<String, Object>> fields) {
        final Map<String, Object> r = map();
        r.put("metadata", metadata);
        r.put("fields", new ArrayList<>(fields));
        return r;
    }

    static void emit(final InspectionScanner.Consumer consumer, final String format, final Map<String, Object> metadata,
            final List<Map<String, Object>> fields, final boolean supported) throws IOException {
        consumer.accept(record(metadata, fields),
                List.of(new InspectionScanner.Observation(Map.of("format", format, "kind", "container"),
                        supported ? "supported" : "unknown")));
    }

    static void interruptCheck() throws IOException {
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedIOException("Inspection interrupted");
        }
    }
}
