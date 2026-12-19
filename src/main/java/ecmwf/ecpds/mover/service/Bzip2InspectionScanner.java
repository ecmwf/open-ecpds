// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

import ecmwf.ecpds.mover.service.CompressionSupport.Src;

/** Reads the bzip2 stream header and, when found, the combined CRC at the tail; the payload is never decoded. */
final class Bzip2InspectionScanner implements InspectionScanner {
    private static final long BLOCK = 0x314159265359L;
    private static final long END = 0x177245385090L;

    @Override
    public void scan(final InputStream input, final Consumer consumer) throws IOException {
        final var src = new Src(input);
        final byte[] h = src.some(10);
        if (h.length < 3 || h[0] != 'B' || h[1] != 'Z' || h[2] != 'h') {
            throw new UnsupportedFormat("Unrecognized bzip2 signature");
        }
        if (h.length < 4) {
            throw new InvalidFormat("Truncated bzip2 header");
        }
        final int level = h[3] - '0';
        if (level < 1 || level > 9) {
            throw new InvalidFormat("Invalid bzip2 block size");
        }
        final var md = CompressionSupport.map();
        md.put("format", "bzip2");
        md.put("blockSizeLevel", level);
        md.put("blockSizeKiB", level * 100);
        if (h.length < 10) {
            throw new InvalidFormat("Truncated bzip2 stream");
        }
        final long magic = CompressionSupport.be(h, 4, 6);
        if (magic == BLOCK) {
            md.put("firstBlock", "data");
        } else if (magic == END) {
            md.put("firstBlock", "empty stream");
        } else {
            throw new InvalidFormat("Invalid bzip2 first block signature");
        }
        md.put("uncompressedSize", null);
        md.put("note", "The uncompressed size is not stored in a bzip2 stream; concatenated streams are not detected");
        boolean partial = false;
        final long length = src.length();
        if (length >= 0) {
            md.put("compressedSize", length);
            if (length >= 14) {
                final byte[] t = src.exact(length - Math.min(16, length), (int) Math.min(16, length));
                final int bits = t.length * 8;
                // the end marker (48 bits) and CRC (32 bits) end at a byte boundary followed by 0..7 padding bits
                for (int pad = 0; pad < 8; pad++) {
                    final int start = bits - pad - 80;
                    if (start < 0) {
                        break;
                    }
                    if (bitsAt(t, start, 48) == END) {
                        md.put("combinedCrc", CompressionSupport.hex(bitsAt(t, start + 48, 32), 8));
                        break;
                    }
                }
                if (!md.containsKey("combinedCrc")) {
                    md.put("combinedCrc", null);
                }
            }
        } else {
            partial = true;
        }
        final var member = CompressionSupport.map();
        member.put("stream", 1);
        member.put("blockSizeKiB", level * 100);
        CompressionSupport.emit(consumer, "bzip2", md, List.of(CompressionSupport.field(1, member)), true);
        if (partial) {
            throw new Partial("bzip2 trailer requires random access");
        }
    }

    private static long bitsAt(final byte[] b, final int bit, final int n) {
        long v = 0;
        for (int i = 0; i < n; i++) {
            final int p = bit + i;
            v = (v << 1) | ((b[p >> 3] >> (7 - (p & 7))) & 1);
        }
        return v;
    }
}
