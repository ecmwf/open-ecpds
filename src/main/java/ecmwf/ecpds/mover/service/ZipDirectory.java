// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

import ecmwf.ecpds.mover.service.InspectionScanner.InvalidFormat;
import ecmwf.ecpds.mover.service.InspectionScanner.UnsupportedFormat;

/**
 * Reads the central directory of a ZIP archive (including ZIP64) with random access. Only the tail of the file and the
 * central directory are read, never the local headers nor the entry data (except through {@link #open}, which is
 * bounded and used for small parts only).
 */
final class ZipDirectory {
    static final int MAX_NAME_DISPLAY = 512;
    private static final int SIG_CEN = 0x02014b50;
    private static final int SIG_EOCD = 0x06054b50;
    private static final int SIG_EOCD64 = 0x06064b50;
    private static final int SIG_LOC64 = 0x07064b50;
    private static final int SIG_DIGITAL = 0x05054b50;
    private static final int SIG_LOCAL = 0x04034b50;
    private static final int TAIL = 22 + 65535 + 20 + 56;
    private static final Charset CP437 = charset();

    /** One central directory entry; the name is truncated to 512 characters. */
    record Entry(String name, boolean nameTruncated, boolean unsafePath, int flags, int method, int time, int date,
            long crc, long compressed, long size, long offset, int madeBy, long externalAttributes) {
        boolean encrypted() {
            return (flags & 1) != 0;
        }

        boolean directory() {
            return name.endsWith("/") && !nameTruncated;
        }

        boolean symlink() {
            return (madeBy >>> 8) == 3 && ((externalAttributes >>> 16) & 0xF000) == 0xA000;
        }
    }

    interface Visitor {
        void entry(Entry entry) throws IOException;
    }

    /** The archive level information. */
    record Info(long entries, long declaredEntries, boolean zip64, String comment, long directoryBytes, long shift,
            long length, boolean partial, String reason) {
    }

    private ZipDirectory() {
    }

    private static Charset charset() {
        try {
            return Charset.forName("IBM437");
        } catch (final RuntimeException _) {
            return StandardCharsets.ISO_8859_1;
        }
    }

    private static int u16(final byte[] b, final int i) {
        return (b[i] & 0xff) | (b[i + 1] & 0xff) << 8;
    }

    private static long u32(final byte[] b, final int i) {
        return u16(b, i) | (long) u16(b, i + 2) << 16;
    }

    private static long u64(final byte[] b, final int i) {
        return u32(b, i) | u32(b, i + 4) << 32;
    }

    private static void interrupted() throws IOException {
        if (Thread.currentThread().isInterrupted()) {
            throw new IOException("Inspection interrupted");
        }
    }

    static String clean(final String s) {
        final var sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            final char c = s.charAt(i);
            sb.append(c < 0x20 || c >= 0x7f && c < 0xa0 ? '?' : c);
        }
        return sb.toString();
    }

    static boolean unsafe(final String name) {
        if (name.isEmpty()) {
            return false;
        }
        final char first = name.charAt(0);
        if (first == '/' || first == '\\' || name.length() > 1 && name.charAt(1) == ':' && Character.isLetter(first)) {
            return true;
        }
        int start = 0;
        for (int i = 0; i <= name.length(); i++) {
            final char c = i < name.length() ? name.charAt(i) : '/';
            if (c < 0x20) {
                return true;
            }
            if (c == '/' || c == '\\') {
                if (i - start == 2 && name.charAt(start) == '.' && name.charAt(start + 1) == '.') {
                    return true;
                }
                start = i + 1;
            }
        }
        return false;
    }

    static String methodName(final int method) {
        return switch (method) {
        case 0 -> "stored";
        case 1 -> "shrunk";
        case 6 -> "imploded";
        case 8 -> "deflated";
        case 9 -> "deflate64";
        case 12 -> "bzip2";
        case 14 -> "lzma";
        case 93 -> "zstd";
        case 95 -> "xz";
        case 98 -> "ppmd";
        case 99 -> "aes-encrypted";
        default -> "method-" + method;
        };
    }

    /** Formats the MS-DOS date and time or returns null if they are not valid. */
    static String dosTime(final int date, final int time) {
        final int year = 1980 + (date >> 9);
        final int month = date >> 5 & 15;
        final int day = date & 31;
        final int hour = time >> 11;
        final int minute = time >> 5 & 63;
        final int second = (time & 31) * 2;
        if (month < 1 || month > 12 || day < 1 || day > 31 || hour > 23 || minute > 59 || second > 59) {
            return null;
        }
        return String.format("%04d-%02d-%02dT%02d:%02d:%02d", year, month, day, hour, minute, second);
    }

    /**
     * Reads the central directory.
     *
     * @param input
     *            the seekable input
     * @param seekable
     *            the same object as input
     * @param maxEntries
     *            the maximum number of entries to walk
     * @param maxBytes
     *            the maximum number of central directory bytes to read
     * @param visitor
     *            called for every entry
     *
     * @return the archive information
     *
     * @throws IOException
     *             if the archive is not valid or not supported
     */
    static Info read(final InputStream input, final InspectionSeekable seekable, final long maxEntries,
            final long maxBytes, final Visitor visitor) throws IOException {
        final long length = seekable.length();
        if (length < 22) {
            throw new UnsupportedFormat("Unrecognized ZIP format");
        }
        final int tailLength = (int) Math.min(length, TAIL);
        final long tailStart = length - tailLength;
        seekable.seek(tailStart);
        final byte[] tail = input.readNBytes(tailLength);
        if (tail.length != tailLength) {
            throw new InvalidFormat("Truncated ZIP archive");
        }
        int eocd = -1;
        for (int pass = 0; pass < 2 && eocd < 0; pass++) {
            for (int i = tailLength - 22; i >= 0; i--) {
                if (u32(tail, i) == SIG_EOCD) {
                    final int end = i + 22 + u16(tail, i + 20);
                    if (pass == 0 ? end == tailLength : end <= tailLength) {
                        eocd = i;
                        break;
                    }
                }
            }
        }
        if (eocd < 0) {
            throw new UnsupportedFormat("Unrecognized ZIP format");
        }
        final long eocdPos = tailStart + eocd;
        final int disk = u16(tail, eocd + 4);
        final int cdDisk = u16(tail, eocd + 6);
        final int entriesDisk = u16(tail, eocd + 8);
        final int total16 = u16(tail, eocd + 10);
        long cdSize = u32(tail, eocd + 12);
        long cdOffset = u32(tail, eocd + 16);
        long declared = total16;
        final int commentLength = u16(tail, eocd + 20);
        final String comment = clean(new String(tail, eocd + 22, Math.min(commentLength, 512), CP437));
        boolean zip64 = false;
        long cdEnd = eocdPos;
        final boolean saturated = disk == 0xffff || cdDisk == 0xffff || entriesDisk == 0xffff || total16 == 0xffff
                || cdSize == 0xffffffffL || cdOffset == 0xffffffffL;
        if (eocd >= 20 && u32(tail, eocd - 20) == SIG_LOC64) {
            final long locator = eocdPos - 20;
            if (u32(tail, eocd - 16) > 0 || u32(tail, eocd - 4) > 1) {
                throw new UnsupportedFormat("Multi-disk ZIP archives are not supported");
            }
            final long stated = u64(tail, eocd - 12);
            byte[] rec = null;
            long recPos = -1;
            for (final long candidate : new long[] { stated, locator - 56 }) {
                if (candidate < 0 || candidate > locator - 56) {
                    continue;
                }
                byte[] r;
                if (candidate >= tailStart) {
                    r = java.util.Arrays.copyOfRange(tail, (int) (candidate - tailStart),
                            (int) (candidate - tailStart) + 56);
                } else {
                    seekable.seek(candidate);
                    r = input.readNBytes(56);
                }
                if (r.length == 56 && u32(r, 0) == SIG_EOCD64) {
                    rec = r;
                    recPos = candidate;
                    break;
                }
            }
            if (rec != null) {
                zip64 = true;
                cdEnd = recPos;
                if (u32(rec, 16) != 0 || u32(rec, 20) != 0) {
                    throw new UnsupportedFormat("Multi-disk ZIP archives are not supported");
                }
                if (u64(rec, 24) != u64(rec, 32)) {
                    throw new UnsupportedFormat("Multi-disk ZIP archives are not supported");
                }
                declared = u64(rec, 32);
                cdSize = u64(rec, 40);
                cdOffset = u64(rec, 48);
            } else if (saturated) {
                throw new InvalidFormat("Invalid ZIP64 end of central directory");
            }
        }
        if (!zip64 && (disk != 0 || cdDisk != 0 || entriesDisk != total16)) {
            throw new UnsupportedFormat("Multi-disk ZIP archives are not supported");
        }
        if (cdSize < 0 || cdOffset < 0 || declared < 0 || cdSize > cdEnd) {
            throw new InvalidFormat("Invalid ZIP central directory location");
        }
        long start = cdOffset;
        long shift = 0;
        final boolean exact = cdOffset <= cdEnd && cdOffset + cdSize == cdEnd;
        if (cdSize > 0 && !exact) {
            final long alternative = cdEnd - cdSize;
            if (cdOffset <= cdEnd - cdSize && peek(input, seekable, tail, tailStart, cdOffset) == SIG_CEN) {
                start = cdOffset;
            } else if (peek(input, seekable, tail, tailStart, alternative) == SIG_CEN) {
                start = alternative;
                shift = alternative - cdOffset;
            } else {
                throw new InvalidFormat("Invalid ZIP central directory location");
            }
        } else if (cdSize == 0) {
            start = cdEnd;
        }
        final long readable = Math.min(cdSize, maxBytes);
        final InputStream cd;
        if (start >= tailStart && start + readable <= tailStart + tailLength) {
            cd = new ByteArrayInputStream(tail, (int) (start - tailStart), (int) readable);
        } else {
            seekable.seek(start);
            cd = input;
        }
        final var in = new Limited(cd, readable);
        final byte[] header = new byte[46];
        byte[] name = new byte[256];
        byte[] extra = new byte[64];
        long count = 0;
        boolean partial = readable < cdSize;
        String reason = partial ? "ZIP central directory exceeds the inspection read limit" : null;
        while (in.remaining >= 4) {
            if ((count & 255) == 0) {
                interrupted();
            }
            if (count >= maxEntries) {
                partial = true;
                reason = "ZIP entry count exceeds the inspection limit";
                break;
            }
            if (in.remaining < 46) {
                if (readable < cdSize) {
                    break;
                }
                throw new InvalidFormat("Truncated ZIP central directory");
            }
            in.readFully(header, 46);
            final int sig = (int) u32(header, 0);
            if (sig == SIG_DIGITAL || sig == SIG_EOCD) {
                break;
            }
            if (sig != SIG_CEN) {
                throw new InvalidFormat("Invalid ZIP central directory entry");
            }
            final int flags = u16(header, 8);
            final int method = u16(header, 10);
            final int time = u16(header, 12);
            final int date = u16(header, 14);
            final long crc = u32(header, 16);
            long compressed = u32(header, 20);
            long size = u32(header, 24);
            final int nameLength = u16(header, 28);
            final int extraLength = u16(header, 30);
            final int commentLen = u16(header, 32);
            long offset = u32(header, 42);
            if ((long) nameLength + extraLength + commentLen > in.remaining) {
                if (readable < cdSize) {
                    partial = true;
                    reason = "ZIP central directory exceeds the inspection read limit";
                    break;
                }
                throw new InvalidFormat("Truncated ZIP central directory");
            }
            if (name.length < nameLength) {
                name = new byte[nameLength];
            }
            in.readFully(name, nameLength);
            if (extra.length < extraLength) {
                extra = new byte[extraLength];
            }
            in.readFully(extra, extraLength);
            in.skipFully(commentLen);
            // ZIP64 extended information
            for (int p = 0; p + 4 <= extraLength;) {
                final int id = u16(extra, p);
                final int sz = u16(extra, p + 2);
                final int end = p + 4 + sz;
                if (end > extraLength) {
                    break;
                }
                if (id == 1) {
                    int q = p + 4;
                    if (size == 0xffffffffL && q + 8 <= end) {
                        size = u64(extra, q);
                        q += 8;
                    }
                    if (compressed == 0xffffffffL && q + 8 <= end) {
                        compressed = u64(extra, q);
                        q += 8;
                    }
                    if (offset == 0xffffffffL && q + 8 <= end) {
                        offset = u64(extra, q);
                    }
                }
                p = end;
            }
            if (size < 0 || compressed < 0 || offset < 0) {
                throw new InvalidFormat("Invalid ZIP64 value in central directory");
            }
            final String full = clean0(
                    new String(name, 0, nameLength, (flags & 0x800) != 0 ? StandardCharsets.UTF_8 : CP437));
            final boolean unsafe = unsafe(full);
            final boolean truncated = full.length() > MAX_NAME_DISPLAY;
            visitor.entry(new Entry(clean(truncated ? full.substring(0, MAX_NAME_DISPLAY) : full), truncated, unsafe,
                    flags, method, time, date, crc, compressed, size, offset, u16(header, 4), u32(header, 38)));
            count++;
        }
        return new Info(count, declared, zip64, comment, cdSize, shift, length, partial, reason);
    }

    private static String clean0(final String s) {
        // keep control characters so that unsafe() can see them; clean() is applied to the displayed part
        return s;
    }

    private static int peek(final InputStream input, final InspectionSeekable seekable, final byte[] tail,
            final long tailStart, final long position) throws IOException {
        if (position < 0 || position + 4 > seekable.length()) {
            return 0;
        }
        if (position >= tailStart) {
            return (int) u32(tail, (int) (position - tailStart));
        }
        seekable.seek(position);
        final byte[] b = input.readNBytes(4);
        return b.length == 4 ? (int) u32(b, 0) : 0;
    }

    /** Bounded reader over the central directory. */
    private static final class Limited {
        private final InputStream in;
        private long remaining;

        Limited(final InputStream in, final long remaining) {
            this.in = in;
            this.remaining = remaining;
        }

        void readFully(final byte[] b, final int n) throws IOException {
            if (n > remaining) {
                throw new InvalidFormat("Truncated ZIP central directory");
            }
            int done = 0;
            while (done < n) {
                final int r = in.read(b, done, n - done);
                if (r < 0) {
                    throw new InvalidFormat("Truncated ZIP archive");
                }
                done += r;
            }
            remaining -= n;
        }

        void skipFully(final long n) throws IOException {
            long left = n;
            final byte[] scratch = new byte[(int) Math.min(n, 4096)];
            while (left > 0) {
                final int r = in.read(scratch, 0, (int) Math.min(left, scratch.length));
                if (r < 0) {
                    throw new InvalidFormat("Truncated ZIP archive");
                }
                left -= r;
            }
            remaining -= n;
        }
    }

    /**
     * Opens one entry as an inflated stream, limited to maxBytes of output. The stream must be fully used and closed
     * before any other access to the input.
     *
     * @param shift
     *            the offset correction found by {@link #read}
     *
     * @throws IOException
     *             if the entry cannot be read within the limits
     */
    static InputStream open(final InputStream input, final InspectionSeekable seekable, final Entry entry,
            final long shift, final long maxBytes, final long maxRatio) throws IOException {
        if (entry.encrypted() || entry.method() != 0 && entry.method() != 8) {
            throw new IOException("Unsupported ZIP entry encoding");
        }
        if (entry.size() > maxBytes || entry.compressed() > maxBytes
                || entry.compressed() > 0 && entry.size() / entry.compressed() > maxRatio
                || entry.compressed() == 0 && entry.size() > 0) {
            throw new IOException("ZIP entry exceeds the inspection limits");
        }
        final long local = Math.addExact(entry.offset(), shift);
        if (local < 0 || local > seekable.length() - 30) {
            throw new IOException("Invalid ZIP local header offset");
        }
        seekable.seek(local);
        final byte[] header = input.readNBytes(30);
        if (header.length != 30 || u32(header, 0) != SIG_LOCAL) {
            throw new IOException("Invalid ZIP local header");
        }
        final long data = local + 30 + u16(header, 26) + u16(header, 28);
        if (data > seekable.length() || data + entry.compressed() > seekable.length()) {
            throw new IOException("Invalid ZIP entry data range");
        }
        seekable.seek(data);
        final InputStream raw = new InputStream() {
            private long left = entry.compressed();

            @Override
            public int read() throws IOException {
                final byte[] one = new byte[1];
                return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
            }

            @Override
            public int read(final byte[] b, final int off, final int len) throws IOException {
                if (left <= 0) {
                    return -1;
                }
                final int r = input.read(b, off, (int) Math.min(len, left));
                if (r < 0) {
                    throw new IOException("Truncated ZIP entry");
                }
                left -= r;
                return r;
            }
        };
        final Inflater inflater = entry.method() == 8 ? new Inflater(true) : null;
        final long limit = maxBytes;
        return new InputStream() {
            private final byte[] in = new byte[inflater == null ? 0 : 2048];
            private long produced;

            @Override
            public int read() throws IOException {
                final byte[] one = new byte[1];
                return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
            }

            @Override
            public int read(final byte[] b, final int off, final int len) throws IOException {
                if (len == 0) {
                    return 0;
                }
                int r;
                if (inflater == null) {
                    r = raw.read(b, off, len);
                } else {
                    r = 0;
                    try {
                        while (r == 0) {
                            if (inflater.finished()) {
                                return -1;
                            }
                            if (inflater.needsInput()) {
                                final int n = raw.read(in, 0, in.length);
                                if (n < 0) {
                                    throw new IOException("Truncated ZIP entry");
                                }
                                inflater.setInput(in, 0, n);
                            }
                            r = inflater.inflate(b, off, len);
                            if (r == 0 && inflater.needsDictionary()) {
                                throw new IOException("Invalid ZIP entry data");
                            }
                        }
                    } catch (final DataFormatException _) {
                        throw new IOException("Invalid ZIP entry data");
                    }
                }
                if (r > 0) {
                    produced += r;
                    if (produced > limit) {
                        throw new IOException("ZIP entry exceeds the inspection limits");
                    }
                }
                return r;
            }

            @Override
            public void close() {
                if (inflater != null) {
                    inflater.end();
                }
            }
        };
    }
}
