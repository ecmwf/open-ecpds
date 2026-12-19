// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Bounded random access used by the raster inspectors (TIFF, JPEG 2000). Seekable inputs are read through ranges; other
 * inputs are buffered up to a small cap.
 */
final class RasterSource {
    /** Thrown when a requested range lies outside the file. */
    static final class Outside extends IOException {
        private static final long serialVersionUID = 1L;

        Outside() {
            super("Range outside the file");
        }
    }

    static final int MAX_READ = 1 << 20;
    private final InputStream input;
    private final InspectionSeekable seekable;
    private final byte[] memory;
    private final long length;

    private RasterSource(final InputStream input, final InspectionSeekable seekable, final byte[] memory,
            final long length) {
        this.input = input;
        this.seekable = seekable;
        this.memory = memory;
        this.length = length;
    }

    static RasterSource open(final InputStream input, final long maxBuffered) throws IOException {
        if (input instanceof InspectionSeekable seekable) {
            return new RasterSource(input, seekable, null, Math.max(0, seekable.length()));
        }
        final var out = new java.io.ByteArrayOutputStream();
        final byte[] buffer = new byte[8192];
        long total = 0;
        int count;
        while ((count = input.read(buffer)) >= 0) {
            total += count;
            if (total > maxBuffered) {
                throw new InspectionScanner.UnsupportedFormat("Random access is required for a file of this size");
            }
            out.write(buffer, 0, count);
        }
        final byte[] bytes = out.toByteArray();
        return new RasterSource(null, null, bytes, bytes.length);
    }

    long length() {
        return length;
    }

    long fetched() {
        return seekable != null ? seekable.fetched() : length;
    }

    boolean has(final long offset, final long count) {
        return offset >= 0 && count >= 0 && offset <= length && count <= length - offset;
    }

    byte[] read(final long offset, final int count) throws IOException {
        if (count < 0 || count > MAX_READ || !has(offset, count)) {
            throw new Outside();
        }
        if (Thread.currentThread().isInterrupted()) {
            throw new java.io.InterruptedIOException("Inspection interrupted");
        }
        if (memory != null) {
            return java.util.Arrays.copyOfRange(memory, (int) offset, (int) offset + count);
        }
        final byte[] out = new byte[count];
        seekable.seek(offset);
        int got = 0;
        while (got < count) {
            final int n = input.read(out, got, count - got);
            if (n < 0) {
                throw new Outside();
            }
            got += n;
        }
        return out;
    }

    /** Printable ASCII/Latin-1 text with control characters replaced, cut at the limit. */
    static String text(final byte[] bytes, final int limit) {
        int end = 0;
        while (end < bytes.length && bytes[end] != 0) {
            end++;
        }
        final String s = new String(bytes, 0, Math.min(end, limit), StandardCharsets.ISO_8859_1);
        final var sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            final char c = s.charAt(i);
            sb.append(c < 32 && c != '\n' || c == 127 ? ' ' : c);
        }
        return sb.toString().strip();
    }
}
