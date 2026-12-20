// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.zip.DataFormatException;
import java.util.zip.GZIPInputStream;
import java.util.zip.Inflater;

/**
 * The decompressors needed to read a small Zarr coordinate chunk: gzip, zlib, Zstandard and Blosc (LZ4, zlib or
 * Zstandard inside, with or without byte shuffle). Every output is bounded by the size the caller expects, so a hostile
 * chunk cannot expand beyond it. Anything else (Blosclz, Snappy, bit shuffle, delta) is reported as unsupported.
 */
final class ZarrCodecs {
    private ZarrCodecs() {
    }

    /** Thrown for a codec or option that is not supported, or data that cannot be decoded. */
    static final class CodecException extends IOException {
        private static final long serialVersionUID = 1L;

        CodecException(final String message) {
            super(message);
        }
    }

    static byte[] gunzip(final byte[] data, final int limit) throws IOException {
        try (var in = new GZIPInputStream(new java.io.ByteArrayInputStream(data))) {
            return bounded(in.readNBytes(limit + 1), limit);
        }
    }

    static byte[] zlib(final byte[] data, final int limit) throws IOException {
        final var inflater = new Inflater();
        try {
            inflater.setInput(data);
            final var out = new ByteArrayOutputStream(Math.min(limit, 1 << 16));
            final var buffer = new byte[8192];
            while (!inflater.finished()) {
                final int n = inflater.inflate(buffer);
                if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) {
                    throw new CodecException("Truncated zlib data");
                }
                if (out.size() + n > limit) {
                    throw new CodecException("Chunk is larger than expected");
                }
                out.write(buffer, 0, n);
            }
            return out.toByteArray();
        } catch (final DataFormatException invalid) {
            throw new CodecException("Invalid zlib data");
        } finally {
            inflater.end();
        }
    }

    static byte[] zstd(final byte[] data, final int limit) throws IOException {
        return ZstdDecoder.decompress(data, 0, data.length, limit);
    }

    private static byte[] bounded(final byte[] data, final int limit) throws CodecException {
        if (data.length > limit) {
            throw new CodecException("Chunk is larger than expected");
        }
        return data;
    }

    /**
     * Decompresses one LZ4 block (the raw block format, without frame).
     *
     * @return the number of bytes written to {@code out} at {@code outOffset}
     */
    static int lz4(final byte[] in, final int inOffset, final int inLength, final byte[] out, final int outOffset,
            final int outLimit) throws CodecException {
        int ip = inOffset;
        final int end = inOffset + inLength;
        int op = outOffset;
        try {
            while (ip < end) {
                final int token = in[ip++] & 0xff;
                int literals = token >>> 4;
                if (literals == 15) {
                    int extra;
                    do {
                        extra = in[ip++] & 0xff;
                        literals += extra;
                    } while (extra == 255);
                }
                if (literals < 0 || literals > end - ip || literals > outLimit - op) {
                    throw new CodecException("Invalid LZ4 literal run");
                }
                System.arraycopy(in, ip, out, op, literals);
                ip += literals;
                op += literals;
                if (ip >= end) {
                    break;
                }
                final int offset = (in[ip] & 0xff) | (in[ip + 1] & 0xff) << 8;
                ip += 2;
                int length = token & 15;
                if (length == 15) {
                    int extra;
                    do {
                        extra = in[ip++] & 0xff;
                        length += extra;
                    } while (extra == 255);
                }
                length += 4;
                if (offset == 0 || offset > op - outOffset || length < 0 || length > outLimit - op) {
                    throw new CodecException("Invalid LZ4 match");
                }
                for (int i = 0; i < length; i++, op++) {
                    out[op] = out[op - offset];
                }
            }
        } catch (final ArrayIndexOutOfBoundsException truncated) {
            throw new CodecException("Truncated LZ4 data");
        }
        return op - outOffset;
    }

    /** Decompresses a Blosc 1 buffer (the container used by zarr-python and numcodecs). */
    static byte[] blosc(final byte[] data, final int limit) throws IOException {
        if (data.length < 16) {
            throw new CodecException("Truncated Blosc header");
        }
        final var header = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        final int flags = data[2] & 0xff;
        final int typesize = Math.max(1, data[3] & 0xff);
        final long nbytesLong = Integer.toUnsignedLong(header.getInt(4));
        final long blocksizeLong = Integer.toUnsignedLong(header.getInt(8));
        if (nbytesLong > limit) {
            throw new CodecException("Chunk is larger than expected");
        }
        final int nbytes = (int) nbytesLong;
        if ((flags & 0x2) != 0) {
            // Stored without compression.
            if (data.length < 16 + nbytes) {
                throw new CodecException("Truncated Blosc data");
            }
            return java.util.Arrays.copyOfRange(data, 16, 16 + nbytes);
        }
        if ((flags & 0x4) != 0 || (flags & 0x8) != 0) {
            throw new CodecException("Blosc bit shuffle and delta are not supported");
        }
        final int format = flags >>> 5;
        if (format != 1 && format != 3 && format != 4) {
            throw new CodecException("Blosc compressor " + format + " is not supported");
        }
        if (blocksizeLong <= 0 || blocksizeLong > Integer.MAX_VALUE) {
            throw new CodecException("Invalid Blosc block size");
        }
        final int blocksize = (int) blocksizeLong;
        final int blocks = (nbytes + blocksize - 1) / blocksize;
        if (data.length < 16 + 4L * blocks) {
            throw new CodecException("Truncated Blosc block table");
        }
        final var out = new byte[nbytes];
        final boolean shuffle = (flags & 0x1) != 0;
        final boolean dontSplit = (flags & 0x10) != 0;
        for (int block = 0; block < blocks; block++) {
            final int start = header.getInt(16 + 4 * block);
            final int size = Math.min(blocksize, nbytes - block * blocksize);
            final boolean leftover = size != blocksize;
            final boolean split = !dontSplit && !leftover && typesize <= 16 && blocksize / typesize >= 128;
            final int splits = split ? typesize : 1;
            final int each = size / splits;
            final var raw = new byte[size];
            int position = start;
            int written = 0;
            for (int s = 0; s < splits; s++) {
                if (position < 16 || position + 4 > data.length) {
                    throw new CodecException("Invalid Blosc block offset");
                }
                final int compressed = header.getInt(position);
                position += 4;
                if (compressed < 0 || compressed > data.length - position) {
                    throw new CodecException("Invalid Blosc stream size");
                }
                if (compressed == each) {
                    System.arraycopy(data, position, raw, written, each);
                } else if (format == 1) {
                    if (lz4(data, position, compressed, raw, written, written + each) != each) {
                        throw new CodecException("Invalid LZ4 block length");
                    }
                } else if (format == 4) {
                    final var inflated = ZstdDecoder.decompress(data, position, compressed, each);
                    if (inflated.length != each) {
                        throw new CodecException("Invalid Zstandard block length");
                    }
                    System.arraycopy(inflated, 0, raw, written, each);
                } else {
                    final var inflated = zlib(java.util.Arrays.copyOfRange(data, position, position + compressed),
                            each);
                    if (inflated.length != each) {
                        throw new CodecException("Invalid zlib block length");
                    }
                    System.arraycopy(inflated, 0, raw, written, each);
                }
                position += compressed;
                written += each;
            }
            if (shuffle && typesize > 1) {
                unshuffle(raw, out, block * blocksize, typesize);
            } else {
                System.arraycopy(raw, 0, out, block * blocksize, size);
            }
        }
        return out;
    }

    /**
     * Reverses the Blosc byte shuffle: byte b of element e is stored at b * elements + e; a remainder is stored as is.
     */
    private static void unshuffle(final byte[] shuffled, final byte[] out, final int offset, final int typesize) {
        final int elements = shuffled.length / typesize;
        for (int b = 0; b < typesize; b++) {
            for (int e = 0; e < elements; e++) {
                out[offset + e * typesize + b] = shuffled[b * elements + e];
            }
        }
        final int rest = shuffled.length - elements * typesize;
        System.arraycopy(shuffled, elements * typesize, out, offset + elements * typesize, rest);
    }
}
