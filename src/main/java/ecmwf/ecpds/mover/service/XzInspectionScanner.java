// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;

import ecmwf.common.technical.Cnf;
import ecmwf.ecpds.mover.service.CompressionSupport.Src;

/** Reads the xz stream headers, footers and indexes (walking backwards over the streams); never decompresses. */
final class XzInspectionScanner implements InspectionScanner {
    private static final byte[] MAGIC = { (byte) 0xfd, '7', 'z', 'X', 'Z', 0 };
    private static final int CHUNK = 8192;
    private static final int SHOWN_STREAMS = 16;

    private final int maxStreams;
    private final long maxRecords;
    private final long maxIndexBytes;
    private final long maxPaddingBytes;

    XzInspectionScanner() {
        this(Math.max(1, Cnf.at("Inspection", "xzMaxStreams", 16)),
                Math.max(1, Cnf.at("Inspection", "xzMaxRecords", 1_000_000L)),
                Math.max(1, Cnf.at("Inspection", "xzMaxIndexBytes", 16L * 1024 * 1024)),
                Math.max(0, Cnf.at("Inspection", "xzMaxPaddingBytes", 1024L * 1024)));
    }

    XzInspectionScanner(final int maxStreams, final long maxRecords, final long maxIndexBytes,
            final long maxPaddingBytes) {
        this.maxStreams = maxStreams;
        this.maxRecords = maxRecords;
        this.maxIndexBytes = maxIndexBytes;
        this.maxPaddingBytes = maxPaddingBytes;
    }

    private static String check(final int id) {
        return switch (id) {
        case 0 -> "none";
        case 1 -> "CRC32";
        case 4 -> "CRC64";
        case 10 -> "SHA-256";
        default -> "reserved-" + id;
        };
    }

    private static boolean magicAt(final byte[] b) {
        for (int i = 0; i < 6; i++) {
            if (b[i] != MAGIC[i]) {
                return false;
            }
        }
        return true;
    }

    private static long crc(final byte[] b, final int o, final int n) {
        final var c = new CRC32();
        c.update(b, o, n);
        return c.getValue();
    }

    @Override
    public void scan(final InputStream input, final Consumer consumer) throws IOException {
        final var src = new Src(input);
        final byte[] head = src.some(12);
        if (head.length < 6 || !magicAt(head.length >= 6 ? head : new byte[6])) {
            throw new UnsupportedFormat("Unrecognized xz signature");
        }
        if (head.length < 12) {
            throw new InvalidFormat("Truncated xz header");
        }
        if (head[6] != 0 || (head[7] & 0xf0) != 0 || crc(head, 6, 2) != CompressionSupport.le(head, 8, 4)) {
            throw new InvalidFormat("Invalid xz stream header");
        }
        final var md = CompressionSupport.map();
        md.put("format", "xz");
        md.put("check", check(head[7] & 15));
        final long length = src.length();
        if (length < 0) {
            CompressionSupport.emit(consumer, "xz", md, List.of(), true);
            throw new Partial("xz sizes require random access");
        }
        md.put("compressedSize", length);
        final var fields = new ArrayList<Map<String, Object>>();
        long pos = length;
        int streams = 0;
        long blocks = 0;
        long records = 0;
        long compressed = 0;
        long uncompressed = 0;
        String partial = null;
        boolean mixedChecks = false;
        final String firstCheck = check(head[7] & 15);
        try {
            while (pos > 0) {
                if (streams >= maxStreams) {
                    partial = "xz file has more streams than the inspection limit";
                    break;
                }
                CompressionSupport.interruptCheck();
                // stream padding: zero bytes, multiple of four
                long padding = 0;
                while (true) {
                    final int n = (int) Math.min(pos, CHUNK);
                    if (n == 0) {
                        throw new InvalidFormat("Truncated xz stream");
                    }
                    final byte[] chunk = src.exact(pos - n, n);
                    int z = 0;
                    while (z < n && chunk[n - 1 - z] == 0) {
                        z++;
                    }
                    padding += z;
                    pos -= z;
                    if (padding > maxPaddingBytes) {
                        partial = "xz stream padding exceeds inspection limit";
                        break;
                    }
                    if (z < n) {
                        break;
                    }
                }
                if (partial != null) {
                    break;
                }
                if (padding % 4 != 0 || pos < 12) {
                    throw new InvalidFormat("Invalid xz stream padding");
                }
                final byte[] foot = src.exact(pos - 12, 12);
                if (foot[10] != 'Y' || foot[11] != 'Z' || foot[8] != 0 || (foot[9] & 0xf0) != 0
                        || crc(foot, 4, 6) != CompressionSupport.le(foot, 0, 4)) {
                    throw new InvalidFormat("Invalid xz stream footer");
                }
                final long footerStart = pos - 12;
                final long backward = Math.multiplyExact(CompressionSupport.le(foot, 4, 4) + 1, 4L);
                final long indexStart = footerStart - backward;
                if (backward > maxIndexBytes) {
                    partial = "xz index exceeds inspection limit";
                    break;
                }
                if (indexStart < 12) {
                    throw new InvalidFormat("Invalid xz index size");
                }
                // stream the index: indicator, number of records, (unpadded, uncompressed) pairs, padding, CRC32
                final var ix = new IndexReader(src, indexStart, backward);
                if (ix.byteAt() != 0) {
                    throw new InvalidFormat("Invalid xz index indicator");
                }
                final long count = ix.vli();
                if (count > backward / 2) {
                    throw new InvalidFormat("Invalid xz record count");
                }
                long sCompressed = 0;
                long sUncompressed = 0;
                long sBlocksBytes = 0;
                long walked = 0;
                for (long i = 0; i < count; i++) {
                    if (records >= maxRecords) {
                        partial = "xz index has more records than the inspection limit";
                        break;
                    }
                    final long unpadded = ix.vli();
                    final long un = ix.vli();
                    if (unpadded < 5) {
                        throw new InvalidFormat("Invalid xz record");
                    }
                    final long padded = Math.addExact(unpadded, (4 - unpadded % 4) % 4);
                    sBlocksBytes = Math.addExact(sBlocksBytes, padded);
                    sCompressed = Math.addExact(sCompressed, unpadded);
                    sUncompressed = Math.addExact(sUncompressed, un);
                    walked++;
                    records++;
                }
                if (partial != null) {
                    break;
                }
                ix.finish(walked == count);
                final long streamStart = indexStart - sBlocksBytes - 12;
                if (streamStart < 0) {
                    throw new InvalidFormat("Invalid xz stream size");
                }
                final byte[] sh = src.exact(streamStart, 12);
                if (!magicAt(sh) || sh[6] != foot[8] || sh[7] != foot[9]
                        || crc(sh, 6, 2) != CompressionSupport.le(sh, 8, 4)) {
                    throw new InvalidFormat("xz stream header does not match its footer");
                }
                streams++;
                blocks += count;
                compressed = Math.addExact(compressed, sCompressed);
                uncompressed = Math.addExact(uncompressed, sUncompressed);
                final String chk = check(foot[9] & 15);
                mixedChecks |= !chk.equals(firstCheck);
                if (fields.size() < SHOWN_STREAMS) {
                    final var s = CompressionSupport.map();
                    s.put("stream", 0); // renumbered below (streams are walked from the end)
                    s.put("check", chk);
                    s.put("blocks", count);
                    s.put("uncompressedSize", sUncompressed);
                    s.put("compressedBlocksSize", sCompressed);
                    s.put("offset", streamStart);
                    s.put("streamSize", footerStart + 12 - streamStart);
                    s.put("paddingAfter", padding);
                    fields.add(0, CompressionSupport.field(0, s));
                }
                pos = streamStart;
            }
        } catch (final ArithmeticException overflow) {
            throw new InvalidFormat("Invalid xz size");
        }
        for (int i = 0; i < fields.size(); i++) {
            @SuppressWarnings("unchecked")
            final var m = (Map<String, Object>) fields.get(i).get("metadata");
            m.put("stream", i + 1);
            fields.set(i, CompressionSupport.field(i + 1, m));
        }
        md.put("streams", streams);
        md.put("multiStream", streams > 1);
        md.put("mixedChecks", mixedChecks);
        md.put("blockCount", blocks);
        md.put("indexRecords", records);
        md.put("uncompressedSize", partial == null ? uncompressed : null);
        md.put("uncompressedSizeKnown", uncompressed);
        md.put("blocksCompressedSize", compressed);
        if (partial == null) {
            md.put("ratio", CompressionSupport.ratio(uncompressed, length));
        }
        md.put("indexChecksVerified", "stream header, footer and index CRC32");
        if (streams > SHOWN_STREAMS) {
            md.put("streamsShown", SHOWN_STREAMS);
        }
        CompressionSupport.emit(consumer, "xz", md, fields, partial == null);
        if (partial != null) {
            throw new Partial(partial);
        }
    }

    /** Streams the index in small chunks while computing its CRC32. */
    private static final class IndexReader {
        private final Src src;
        private final long end;
        private long pos;
        private final CRC32 crc = new CRC32();
        private byte[] buf = new byte[0];
        private int at;

        IndexReader(final Src src, final long start, final long size) {
            this.src = src;
            this.pos = start;
            this.end = start + size;
        }

        int byteAt() throws IOException {
            if (at >= buf.length) {
                if (pos >= end - 4) {
                    throw new InvalidFormat("Truncated xz index");
                }
                final int n = (int) Math.min(CHUNK, end - 4 - pos);
                buf = src.exact(pos, n);
                crc.update(buf);
                pos += n;
                at = 0;
            }
            return buf[at++] & 255;
        }

        long vli() throws IOException {
            long v = 0;
            for (int i = 0; i < 9; i++) {
                final int b = byteAt();
                v |= (long) (b & 0x7f) << (7 * i);
                if ((b & 0x80) == 0) {
                    if (b == 0 && i > 0) {
                        throw new InvalidFormat("Invalid xz number");
                    }
                    if (v < 0) {
                        throw new InvalidFormat("Invalid xz number");
                    }
                    return v;
                }
            }
            throw new InvalidFormat("Invalid xz number");
        }

        /** Checks the padding and the CRC32 once all the records are read. */
        void finish(final boolean complete) throws IOException {
            if (!complete) {
                return;
            }
            // consume the rest (padding) of the index body
            while (true) {
                while (at < buf.length) {
                    if (buf[at++] != 0) {
                        throw new InvalidFormat("Invalid xz index padding");
                    }
                }
                if (pos >= end - 4) {
                    break;
                }
                final int n = (int) Math.min(CHUNK, end - 4 - pos);
                buf = src.exact(pos, n);
                crc.update(buf);
                pos += n;
                at = 0;
            }
            final byte[] c = src.exact(end - 4, 4);
            if (CompressionSupport.le(c, 0, 4) != crc.getValue()) {
                throw new InvalidFormat("Invalid xz index checksum");
            }
        }
    }
}
