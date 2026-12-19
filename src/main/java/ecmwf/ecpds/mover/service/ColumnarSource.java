// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import ecmwf.common.technical.Cnf;

/**
 * Bounds-checked random access to the input used by the columnar scanners (Parquet, ORC, Avro, Arrow). A seekable input
 * is read by ranges (every new window is a network fetch); a plain stream is buffered up to a small cap.
 */
final class ColumnarSource {
    private static final int BUFFER_CAP = Math.max(1024,
            Cnf.at("Inspection", "columnarMaxBufferedBytes", 8 * 1024 * 1024));

    private final InputStream input;
    private final InspectionSeekable seekable;
    private final byte[] memory;
    private final long length;

    private ColumnarSource(final InputStream input, final InspectionSeekable seekable, final byte[] memory,
            final long length) {
        this.input = input;
        this.seekable = seekable;
        this.memory = memory;
        this.length = length;
    }

    static ColumnarSource of(final InputStream input) throws IOException {
        if (input instanceof InspectionSeekable seekable) {
            return new ColumnarSource(input, seekable, null, Math.max(0, seekable.length()));
        }
        final byte[] data = input.readNBytes(BUFFER_CAP + 1);
        if (data.length > BUFFER_CAP) {
            throw new InspectionScanner.UnsupportedFormat("Random access is required to inspect this large file");
        }
        return new ColumnarSource(input, null, data, data.length);
    }

    long length() {
        return length;
    }

    long fetched() {
        return seekable != null ? seekable.fetched() : length;
    }

    /** Reads exactly len bytes at pos; len must have been capped by the caller. */
    byte[] read(final long pos, final int len) throws IOException {
        if (pos < 0 || len < 0 || pos > length || len > length - pos) {
            throw new InspectionScanner.InvalidFormat("Truncated file or invalid offset");
        }
        final byte[] result = new byte[len];
        if (len == 0) {
            return result;
        }
        if (memory != null) {
            System.arraycopy(memory, (int) pos, result, 0, len);
            return result;
        }
        seekable.seek(pos);
        int done = 0;
        while (done < len) {
            final int n = input.read(result, done, len - done);
            if (n < 0) {
                throw new InspectionScanner.InvalidFormat("Truncated file");
            }
            done += n;
        }
        return result;
    }

    static int cnf(final String key, final int defaultValue, final int min, final int max) {
        return Math.max(min, Math.min(max, Cnf.at("Inspection", key, defaultValue)));
    }

    static long cnf(final String key, final long defaultValue, final long min, final long max) {
        return Math.max(min, Math.min(max, Cnf.at("Inspection", key, defaultValue)));
    }

    /** Text of at most max characters, never cutting a surrogate pair. */
    static String text(final byte[] data, final int offset, final int length, final int max) {
        final String full = new String(data, offset, length, StandardCharsets.UTF_8);
        return clip(full, max);
    }

    static String clip(final String value, final int max) {
        if (value.length() <= max) {
            return value;
        }
        int end = max;
        if (end > 0 && Character.isHighSurrogate(value.charAt(end - 1))) {
            end--;
        }
        return value.substring(0, end) + "…";
    }

    static String hex(final byte[] data, final int offset, final int length, final int maxBytes) {
        final int n = Math.min(length, maxBytes);
        final var sb = new StringBuilder("0x");
        for (int i = 0; i < n; i++) {
            final int v = data[offset + i] & 0xff;
            sb.append(Character.forDigit(v >> 4, 16)).append(Character.forDigit(v & 15, 16));
        }
        if (n < length) {
            sb.append('…');
        }
        return sb.toString();
    }

    /** Printable text if the bytes are valid UTF-8 without control characters, hexadecimal otherwise. */
    static String textOrHex(final byte[] data, final int maxBytes) {
        final int n = Math.min(data.length, maxBytes);
        boolean printable = true;
        for (int i = 0; i < n && printable; i++) {
            final int v = data[i] & 0xff;
            printable = v >= 32 && v != 127;
        }
        if (printable) {
            final String s = new String(data, 0, n, StandardCharsets.UTF_8);
            if (s.indexOf('�') < 0 || n < data.length) {
                return s.indexOf('�') < 0 ? (n < data.length ? s + "…" : s) : hex(data, 0, data.length, maxBytes);
            }
        }
        return hex(data, 0, data.length, maxBytes);
    }

    static boolean printable(final String s) {
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) < 32) {
                return false;
            }
        }
        return true;
    }
}
