// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;

import ecmwf.common.technical.Cnf;
import ecmwf.ecpds.mover.service.CompressionSupport.Src;

/** Walks the zstd frame and block headers (never the block payloads) to report the frames of the file. */
final class ZstdInspectionScanner implements InspectionScanner {
    private static final long MAGIC = 0xFD2FB528L;
    private static final int MAX_BLOCK = 128 * 1024;

    private final long maxBlocks;
    private final long maxFetched;
    private final long maxFrames;
    private final int shownFrames;

    ZstdInspectionScanner() {
        this(Math.max(1, Cnf.at("Inspection", "zstdMaxBlocks", 2_000_000L)),
                Math.max(1, Cnf.at("Inspection", "zstdMaxFetchedBytes", 64L * 1024 * 1024)),
                Math.max(1, Cnf.at("Inspection", "zstdMaxFrames", 1_000_000L)),
                Math.max(0, Math.min(1000, Cnf.at("Inspection", "zstdMaxFrameDetails", 20))));
    }

    ZstdInspectionScanner(final long maxBlocks, final long maxFetched, final long maxFrames, final int shownFrames) {
        this.maxBlocks = maxBlocks;
        this.maxFetched = maxFetched;
        this.maxFrames = maxFrames;
        this.shownFrames = shownFrames;
    }

    @Override
    public void scan(final InputStream input, final Consumer consumer) throws IOException {
        final var src = new Src(input);
        final byte[] first = src.some(4);
        if (first.length < 4) {
            throw new UnsupportedFormat("Unrecognized zstd signature");
        }
        final long m0 = CompressionSupport.le(first, 0, 4);
        if (m0 != MAGIC && (m0 & 0xfffffff0L) != 0x184D2A50L) {
            throw new UnsupportedFormat("Unrecognized zstd signature");
        }
        final long length = src.length();
        final var fields = new ArrayList<java.util.Map<String, Object>>();
        long pos = 0;
        long frames = 0;
        long skippable = 0;
        long blocks = 0;
        long declared = 0;
        long undeclared = 0;
        long checksums = 0;
        long dictionaries = 0;
        long trailing = 0;
        long maxWindow = 0;
        String partial = null;
        boolean legacy = false;
        while (length < 0 || pos < length) {
            CompressionSupport.interruptCheck();
            if (frames + skippable >= maxFrames) {
                partial = "zstd file has more frames than the inspection limit";
                break;
            }
            if (length >= 0 && src.fetched() > maxFetched) {
                partial = "zstd frame walk exceeds the inspection fetch limit";
                break;
            }
            final byte[] mg;
            if (pos == 0) {
                mg = first;
                src.seek(4);
            } else if (length >= 0 && length - pos < 4) {
                trailing = length - pos;
                break;
            } else {
                mg = src.exact(pos, 4);
            }
            final long magic = CompressionSupport.le(mg, 0, 4);
            final long frameStart = pos;
            if ((magic & 0xfffffff0L) == 0x184D2A50L) {
                final long size = CompressionSupport.le(src.exact(pos + 4, 4), 0, 4);
                final long end = pos + 8 + size;
                if (length >= 0 && end > length) {
                    throw new InvalidFormat("Truncated zstd skippable frame");
                }
                skippable++;
                pos = end;
                continue;
            }
            if (magic != MAGIC) {
                if (frames == 0) {
                    throw new UnsupportedFormat("Unrecognized zstd signature");
                }
                legacy = true;
                trailing = length >= 0 ? length - pos : 0;
                break;
            }
            // frame header: descriptor, window descriptor, dictionary id, content size (14 bytes at most)
            final byte[] d0 = src.exact(1);
            final int fhd = d0[0] & 255;
            if ((fhd & 8) != 0) {
                throw new InvalidFormat("Invalid zstd frame header");
            }
            final int rest = ((fhd & 32) != 0 ? 0 : 1) + new int[] { 0, 1, 2, 4 }[fhd & 3]
                    + ((fhd >> 6) == 0 ? ((fhd & 32) != 0 ? 1 : 0) : 1 << (fhd >> 6));
            final byte[] hd = join(d0, src.exact(rest));
            final int fcsFlag = fhd >> 6;
            final boolean single = (fhd & 32) != 0;
            final boolean checksum = (fhd & 4) != 0;
            final int didSize = new int[] { 0, 1, 2, 4 }[fhd & 3];
            final int fcsSize = fcsFlag == 0 ? (single ? 1 : 0) : 1 << fcsFlag;
            int o = 1;
            long window = -1;
            if (!single) {
                if (hd.length < 2) {
                    throw new InvalidFormat("Truncated zstd frame header");
                }
                final int wd = hd[o++] & 255;
                final int exp = 10 + (wd >> 3);
                final long base = 1L << exp;
                window = base + base / 8 * (wd & 7);
            }
            if (hd.length < o + didSize + fcsSize) {
                throw new InvalidFormat("Truncated zstd frame header");
            }
            final long dictId = didSize == 0 ? 0 : CompressionSupport.le(hd, o, didSize);
            o += didSize;
            long fcs = -1;
            if (fcsSize > 0) {
                fcs = CompressionSupport.le(hd, o, fcsSize);
                if (fcsSize == 2) {
                    fcs += 256;
                }
                if (fcs < 0) {
                    throw new InvalidFormat("Invalid zstd content size");
                }
                if (single) {
                    window = fcs;
                }
            }
            o += fcsSize;
            long p = pos + 4 + o;
            long frameBlocks = 0;
            long regenerated = 0;
            while (true) {
                if (blocks >= maxBlocks) {
                    partial = "zstd file has more blocks than the inspection limit";
                    break;
                }
                if (length >= 0 && (blocks & 0xff) == 0 && src.fetched() > maxFetched) {
                    partial = "zstd frame walk exceeds the inspection fetch limit";
                    break;
                }
                CompressionSupport.interruptCheck();
                if (length >= 0 && p + 3 > length) {
                    throw new InvalidFormat("Truncated zstd frame");
                }
                final long bh = CompressionSupport.le(src.exact(p, 3), 0, 3);
                final int type = (int) (bh >> 1) & 3;
                final long size = bh >> 3;
                if (type == 3 || size > MAX_BLOCK) {
                    throw new InvalidFormat("Invalid zstd block");
                }
                if (type != 2) {
                    regenerated += size;
                }
                p += 3 + (type == 1 ? 1 : size);
                blocks++;
                frameBlocks++;
                if ((bh & 1) != 0) {
                    break;
                }
            }
            if (partial != null) {
                break;
            }
            if (checksum) {
                p += 4;
            }
            if (length >= 0 && p > length) {
                throw new InvalidFormat("Truncated zstd frame");
            }
            frames++;
            if (fcs >= 0) {
                declared = Math.addExact(declared, fcs);
            } else {
                undeclared++;
            }
            if (checksum) {
                checksums++;
            }
            if (dictId != 0) {
                dictionaries++;
            }
            maxWindow = Math.max(maxWindow, window);
            if (fields.size() < shownFrames) {
                final var f = CompressionSupport.map();
                f.put("frame", frames);
                f.put("offset", frameStart);
                f.put("compressedSize", p - frameStart);
                f.put("blocks", frameBlocks);
                f.put("singleSegment", single);
                f.put("windowSize", window);
                f.put("contentSize", fcs >= 0 ? (Object) fcs : null);
                f.put("contentChecksum", checksum);
                f.put("dictionaryId", dictId == 0 ? null : (Object) dictId);
                if (fcs < 0) {
                    f.put("rawBlocksBytes", regenerated);
                }
                fields.add(CompressionSupport.field(fields.size() + 1, f));
            }
            pos = p;
            if (length < 0) {
                // unknown length: continue only while another frame follows
                src.seek(p);
                final byte[] peek = src.some(1);
                if (peek.length == 0) {
                    break;
                }
                partial = "zstd frame walk requires random access for several frames";
                break;
            }
        }
        final var md = CompressionSupport.map();
        md.put("format", "zstd");
        if (length >= 0) {
            md.put("compressedSize", length);
        }
        md.put("frames", frames);
        md.put("skippableFrames", skippable);
        md.put("blocksWalked", blocks);
        md.put("contentChecksumFrames", checksums);
        md.put("dictionaryFrames", dictionaries);
        md.put("dictionaryRequired", dictionaries > 0);
        md.put("maxWindowSize", maxWindow);
        md.put("declaredContentSize", declared);
        md.put("allContentSizesDeclared", undeclared == 0 && frames > 0);
        if (undeclared == 0 && frames > 0 && partial == null) {
            md.put("uncompressedSize", declared);
            md.put("ratio", CompressionSupport.ratio(declared, length));
        } else {
            md.put("uncompressedSize", null);
        }
        if (trailing > 0) {
            md.put("trailingBytes", trailing);
        }
        if (legacy) {
            md.put("note", "Data after the last zstd frame is not a recognized frame");
        }
        if (frames > fields.size()) {
            md.put("framesShown", fields.size());
        }
        CompressionSupport.emit(consumer, "zstd", md, fields, partial == null);
        if (partial != null) {
            throw new Partial(partial);
        }
    }

    private static byte[] join(final byte[] a, final byte[] b) {
        final byte[] r = java.util.Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, r, a.length, b.length);
        return r;
    }
}
