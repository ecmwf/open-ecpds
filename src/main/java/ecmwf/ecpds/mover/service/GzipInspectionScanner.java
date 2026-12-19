// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;

import ecmwf.common.technical.Cnf;
import ecmwf.ecpds.mover.service.CompressionSupport.Src;

/** Reads the gzip member header and trailer only; the deflate payload is never inflated. */
final class GzipInspectionScanner implements InspectionScanner {
    private static final String[] OS = { "FAT", "Amiga", "VMS", "Unix", "VM/CMS", "Atari TOS", "HPFS", "Macintosh",
            "Z-System", "CP/M", "TOPS-20", "NTFS", "QDOS", "Acorn RISCOS" };
    private static final byte[] BGZF_EOF = { 0x1f, (byte) 0x8b, 8, 4, 0, 0, 0, 0, 0, (byte) 0xff, 6, 0, 'B', 'C', 2, 0,
            0x1b, 0, 3, 0, 0, 0, 0, 0, 0, 0, 0, 0 };
    private static final int SHOWN_STRING = 1024;
    private static final int TAIL = 28;

    private final int maxSubfields;
    private final int maxStringBytes;

    GzipInspectionScanner() {
        this(Math.max(1, Cnf.at("Inspection", "gzipMaxSubfields", 256)),
                Math.max(1, Math.min(1 << 20, Cnf.at("Inspection", "gzipMaxStringBytes", 65536))));
    }

    GzipInspectionScanner(final int maxSubfields, final int maxStringBytes) {
        this.maxSubfields = maxSubfields;
        this.maxStringBytes = maxStringBytes;
    }

    @Override
    public void scan(final InputStream input, final Consumer consumer) throws IOException {
        final var src = new Src(input);
        final byte[] fixed = src.some(10);
        if (fixed.length < 3 || (fixed[0] & 255) != 0x1f || (fixed[1] & 255) != 0x8b || fixed[2] != 8) {
            if (fixed.length >= 2 && (fixed[0] & 255) == 0x1f && (fixed[1] & 255) == 0x8b) {
                throw new UnsupportedFormat("Unsupported gzip compression method");
            }
            throw new UnsupportedFormat("Unrecognized gzip signature");
        }
        if (fixed.length < 10) {
            throw new InvalidFormat("Truncated gzip header");
        }
        final int flags = fixed[3] & 255;
        if ((flags & 0xe0) != 0) {
            throw new InvalidFormat("Invalid gzip header flags");
        }
        final var crc = new CRC32();
        crc.update(fixed);
        final var md = CompressionSupport.map();
        md.put("format", "gzip");
        md.put("method", "deflate");
        final var names = new ArrayList<String>();
        for (final var entry : new int[][] { { 1, 0 }, { 2, 0 }, { 4, 0 }, { 8, 0 }, { 16, 0 } }) {
            if ((flags & entry[0]) != 0) {
                names.add(switch (entry[0]) {
                case 1 -> "text";
                case 2 -> "headerCrc";
                case 4 -> "extra";
                case 8 -> "name";
                default -> "comment";
                });
            }
        }
        md.put("flags", names);
        final long mtime = CompressionSupport.le(fixed, 4, 4);
        md.put("modified", mtime == 0 ? null : Instant.ofEpochSecond(mtime).toString());
        final int xfl = fixed[8] & 255;
        md.put("extraFlags", xfl == 2 ? "maximum compression" : xfl == 4 ? "fastest" : xfl == 0 ? "none" : "other");
        final int os = fixed[9] & 255;
        md.put("os", os < OS.length ? OS[os] : os == 255 ? "unknown" : "other");
        boolean bgzf = false;
        long bgzfBlock = -1;
        long headerBytes = 10;
        if ((flags & 4) != 0) {
            final byte[] xl = src.exact(2);
            crc.update(xl);
            final int xlen = (int) CompressionSupport.le(xl, 0, 2);
            final byte[] extra = src.exact(xlen);
            crc.update(extra);
            headerBytes += 2 + xlen;
            final var subs = new ArrayList<Map<String, Object>>();
            int o = 0;
            int count = 0;
            boolean capped = false;
            while (o + 4 <= xlen) {
                final int len = (int) CompressionSupport.le(extra, o + 2, 2);
                if (o + 4 + len > xlen) {
                    throw new InvalidFormat("Invalid gzip extra field");
                }
                final boolean bc = extra[o] == 'B' && extra[o + 1] == 'C' && len == 2;
                if (bc) {
                    bgzf = true;
                    bgzfBlock = CompressionSupport.le(extra, o + 4, 2) + 1;
                }
                if (count < maxSubfields) {
                    final var s = CompressionSupport.map();
                    final boolean printable = Character.isLetterOrDigit(extra[o])
                            && Character.isLetterOrDigit(extra[o + 1]);
                    s.put("id", printable ? "" + (char) extra[o] + (char) extra[o + 1]
                            : CompressionSupport.hex(CompressionSupport.be(extra, o, 2), 4));
                    s.put("length", len);
                    subs.add(s);
                } else {
                    capped = true;
                }
                count++;
                o += 4 + len;
            }
            if (o != xlen) {
                throw new InvalidFormat("Invalid gzip extra field");
            }
            md.put("extraSubfields", subs);
            if (capped) {
                md.put("extraSubfieldsTotal", count);
            }
        }
        for (final String key : new String[] { "name", "comment" }) {
            if ((flags & (key.equals("name") ? 8 : 16)) == 0) {
                continue;
            }
            final byte[] buf = new byte[Math.min(maxStringBytes, SHOWN_STRING * 4)];
            int n = 0;
            int total = 0;
            while (true) {
                final byte[] b = src.some(1);
                if (b.length == 0) {
                    throw new InvalidFormat("Truncated gzip header");
                }
                crc.update(b);
                headerBytes++;
                if (b[0] == 0) {
                    break;
                }
                if (++total > maxStringBytes) {
                    throw new Partial("gzip header text exceeds inspection limit");
                }
                if (n < buf.length) {
                    buf[n++] = b[0];
                }
                if ((total & 0xfff) == 0) {
                    CompressionSupport.interruptCheck();
                }
            }
            md.put(key.equals("name") ? "originalName" : "comment", CompressionSupport.text(buf, total, SHOWN_STRING));
        }
        if ((flags & 2) != 0) {
            final byte[] h = src.exact(2);
            headerBytes += 2;
            md.put("headerCrcValid", (CompressionSupport.le(h, 0, 2)) == (crc.getValue() & 0xffff));
        }
        md.put("headerBytes", headerBytes);
        md.put("bgzf", bgzf);
        if (bgzf) {
            md.put("bgzfFirstBlockSize", bgzfBlock);
        }
        final long length = src.length();
        boolean partial = false;
        if (length >= 0) {
            md.put("compressedSize", length);
            if (length < headerBytes + 8) {
                throw new InvalidFormat("Truncated gzip file");
            }
            final byte[] tail = src.exact(Math.max(headerBytes, length - TAIL),
                    (int) Math.min(TAIL, length - headerBytes));
            final int t = tail.length;
            if (bgzf) {
                md.put("bgzfEofMarker", t == TAIL && Arrays.equals(tail, BGZF_EOF));
                md.put("note", "BGZF: concatenated blocks; the uncompressed size is not available from the last block");
            } else {
                final long isize = CompressionSupport.le(tail, t - 4, 4);
                md.put("crc32", CompressionSupport.hex(CompressionSupport.le(tail, t - 8, 4), 8));
                // deflate cannot exceed about 1032:1, so ISIZE is exact when the compressed file is small enough
                final boolean exact = length < (1L << 32) / 1032;
                md.put(exact ? "uncompressedSize" : "uncompressedSizeModulo2p32", isize);
                if (exact) {
                    md.put("ratio", CompressionSupport.ratio(isize, length));
                } else {
                    md.put("note", "ISIZE is stored modulo 2^32; the real size may be larger");
                }
                md.put("multiMember", "unknown: only the first member header and the last trailer are read");
            }
        } else {
            partial = true;
        }
        final var fields = List.of(CompressionSupport.field(1, memberOf(md)));
        CompressionSupport.emit(consumer, "gzip", md, fields, true);
        if (partial) {
            throw new Partial("gzip trailer requires random access");
        }
    }

    private static Map<String, Object> memberOf(final Map<String, Object> md) {
        final var m = CompressionSupport.map();
        m.put("member", 1);
        for (final String k : new String[] { "originalName", "modified", "bgzf" }) {
            if (md.containsKey(k)) {
                m.put(k, md.get(k));
            }
        }
        return m;
    }
}
