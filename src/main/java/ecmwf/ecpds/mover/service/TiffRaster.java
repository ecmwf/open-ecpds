// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

import javax.imageio.ImageIO;

/**
 * Bounded decoder producing a small picture from one directory (preferably an overview) of a TIFF file. It handles
 * uncompressed, Deflate, LZW, PackBits, Zstandard and JPEG tiles or strips of 8, 16 and 32 bit integer and 32 and 64
 * bit floating point samples, and nothing else: the caller reports anything unsupported without a picture.
 */
final class TiffRaster {
    /** What the decoder needs to know about a directory. */
    record Layout(long width, long height, long tileWidth, long tileHeight, boolean tiled, long[] offsets,
            long[] counts, int bits, int format, int samples, int photometric, int compression, int predictor,
            boolean separate, int[] colorMap, byte[] jpegTables, Double noData, boolean alpha, ByteOrder order) {
    }

    /** The picture. */
    record Picture(byte[] png, int width, int height, int step, double low, double high, boolean stretched) {
    }

    private static final int MAX_TILES = 4096;

    private final RasterSource src;
    private final long maxBytes;
    private final long maxPixels;
    private long read;

    TiffRaster(final RasterSource src, final long maxBytes, final long maxPixels) {
        this.src = src;
        this.maxBytes = maxBytes;
        this.maxPixels = maxPixels;
    }

    static boolean supported(final int compression) {
        return switch (compression) {
        case 1, 5, 7, 8, 32773, 32946, 50000 -> true;
        default -> false;
        };
    }

    /**
     * Cost check made before any pixel is read.
     *
     * @param l
     *            the layout
     *
     * @throws InspectionScanner.UnsupportedFormat
     *             if the directory is too large or not supported
     */
    void check(final Layout l) throws InspectionScanner.UnsupportedFormat {
        if (!supported(l.compression())) {
            throw new InspectionScanner.UnsupportedFormat("The compression is not supported for a preview");
        }
        if (l.predictor() == 3 || l.predictor() > 3) {
            throw new InspectionScanner.UnsupportedFormat("The predictor is not supported for a preview");
        }
        final boolean floating = l.format() == 3;
        if (!(l.bits() == 8 || l.bits() == 16 || l.bits() == 32 || floating && l.bits() == 64) || l.format() == 4
                || l.format() > 3) {
            throw new InspectionScanner.UnsupportedFormat("The sample type is not supported for a preview");
        }
        if (floating && l.bits() < 32 || l.compression() == 7 && l.bits() != 8) {
            throw new InspectionScanner.UnsupportedFormat("The sample type is not supported for a preview");
        }
        if (l.photometric() > 3 && l.photometric() != 2) {
            throw new InspectionScanner.UnsupportedFormat("The color model is not supported for a preview");
        }
        if (l.photometric() == 3 && (l.colorMap() == null || l.samples() != 1)) {
            throw new InspectionScanner.UnsupportedFormat("The color table is not readable");
        }
        if (l.photometric() == 2 && l.samples() < 3) {
            throw new InspectionScanner.UnsupportedFormat("The color model is not supported for a preview");
        }
        if (l.tileWidth() <= 0 || l.tileHeight() <= 0 || l.width() <= 0 || l.height() <= 0 || l.tileWidth() > 8192
                || l.tileHeight() > 8192) {
            throw new InspectionScanner.UnsupportedFormat("Invalid tile size");
        }
        final long across = (l.width() + l.tileWidth() - 1) / l.tileWidth();
        final long down = (l.height() + l.tileHeight() - 1) / l.tileHeight();
        final long perPlane = across * down;
        final long needed = perPlane * (l.separate() ? l.samples() : 1);
        if (needed > MAX_TILES || l.offsets().length < needed || l.counts().length < needed) {
            throw new InspectionScanner.UnsupportedFormat("The directory is too large for a preview");
        }
        if (l.width() * l.height() > maxPixels) {
            throw new InspectionScanner.UnsupportedFormat("The file has no overview small enough for a preview");
        }
        long bytes = 0;
        for (int i = 0; i < needed; i++) {
            bytes += l.counts()[i];
        }
        if (bytes > maxBytes) {
            throw new InspectionScanner.UnsupportedFormat("The file has no overview small enough for a preview");
        }
    }

    /**
     * Decodes the directory into a picture no larger than the limit.
     *
     * @param l
     *            the layout, already checked
     * @param limit
     *            the largest side of the picture
     *
     * @return the picture
     *
     * @throws IOException
     *             if the data is invalid or unsupported
     */
    Picture render(final Layout l, final int limit) throws IOException {
        check(l);
        final int w = (int) l.width();
        final int h = (int) l.height();
        final int step = Math.max(1, (Math.max(w, h) + limit - 1) / limit);
        final int ow = (w + step - 1) / step;
        final int oh = (h + step - 1) / step;
        final int bands = l.photometric() == 3 ? 1
                : Math.min(l.samples(), l.photometric() == 2 || l.samples() > 2 ? 4 : 2);
        final int outBands = Math.min(bands, 4);
        final float[][] values = new float[outBands][ow * oh];
        final boolean[] filled = new boolean[ow * oh];
        final int across = (int) ((l.width() + l.tileWidth() - 1) / l.tileWidth());
        final int down = (int) ((l.height() + l.tileHeight() - 1) / l.tileHeight());
        final int planes = l.separate() ? l.samples() : 1;
        final int bytes = l.bits() / 8;
        for (int plane = 0; plane < planes; plane++) {
            if (l.separate() && plane >= outBands) {
                break;
            }
            for (int ty = 0; ty < down; ty++) {
                for (int tx = 0; tx < across; tx++) {
                    final int index = plane * across * down + ty * across + tx;
                    final int tw = (int) l.tileWidth();
                    final int th = l.tiled() ? (int) l.tileHeight()
                            : (int) Math.min(l.tileHeight(), l.height() - (long) ty * l.tileHeight());
                    final int perPixel = l.separate() ? 1 : l.samples();
                    final byte[] raw = tile(l, index, (long) tw * th * perPixel * bytes);
                    final int x0 = tx * (int) l.tileWidth();
                    final int y0 = ty * (int) l.tileHeight();
                    final byte[] samples = l.compression() == 7 ? jpeg(l, raw, tw, th, perPixel) : raw;
                    if (l.compression() != 7 && l.predictor() == 2) {
                        differences(samples, tw, th, perPixel, bytes, l.order());
                    }
                    for (int y = 0; y < th; y++) {
                        final int gy = y0 + y;
                        if (gy >= h || gy % step != 0) {
                            continue;
                        }
                        for (int x = 0; x < tw; x++) {
                            final int gx = x0 + x;
                            if (gx >= w || gx % step != 0) {
                                continue;
                            }
                            final int o = (gy / step) * ow + gx / step;
                            filled[o] = true;
                            final int base = (y * tw + x) * perPixel;
                            if (l.separate()) {
                                values[plane][o] = sample(samples, base, l, bytes);
                            } else {
                                for (int b = 0; b < outBands; b++) {
                                    values[b][o] = sample(samples, base + b, l, bytes);
                                }
                            }
                        }
                    }
                }
            }
        }
        return colorize(l, values, filled, ow, oh, step, outBands);
    }

    private static float sample(final byte[] data, final int index, final Layout l, final int bytes) {
        final int p = index * bytes;
        if (p + bytes > data.length) {
            return Float.NaN;
        }
        final var bb = ByteBuffer.wrap(data).order(l.order());
        return switch (l.bits()) {
        case 8 -> l.format() == 2 ? data[p] : data[p] & 0xff;
        case 16 -> l.format() == 2 ? bb.getShort(p) : bb.getShort(p) & 0xffff;
        case 32 -> l.format() == 3 ? bb.getFloat(p) : l.format() == 2 ? bb.getInt(p) : bb.getInt(p) & 0xffffffffL;
        default -> (float) bb.getDouble(p);
        };
    }

    private static void differences(final byte[] d, final int w, final int h, final int spp, final int bytes,
            final ByteOrder order) {
        final var bb = ByteBuffer.wrap(d).order(order);
        for (int y = 0; y < h; y++) {
            for (int x = 1; x < w; x++) {
                for (int s = 0; s < spp; s++) {
                    final int p = ((y * w + x) * spp + s) * bytes;
                    final int q = p - spp * bytes;
                    if (p + bytes > d.length) {
                        return;
                    }
                    switch (bytes) {
                    case 1 -> d[p] = (byte) (d[p] + d[q]);
                    case 2 -> bb.putShort(p, (short) (bb.getShort(p) + bb.getShort(q)));
                    default -> bb.putInt(p, bb.getInt(p) + bb.getInt(q));
                    }
                }
            }
        }
    }

    // ---- tile access ----

    private byte[] tile(final Layout l, final int index, final long expected) throws IOException {
        final long offset = l.offsets()[index];
        final long count = l.counts()[index];
        if (count <= 0 || expected <= 0 || expected > (64L << 20)) {
            throw new InspectionScanner.InvalidFormat("Invalid tile");
        }
        read += count;
        if (read > maxBytes) {
            throw new InspectionScanner.UnsupportedFormat("The preview needs more data than allowed");
        }
        final var in = new ByteArrayOutputStream((int) Math.min(count, 1 << 20));
        long done = 0;
        while (done < count) {
            final int n = (int) Math.min(RasterSource.MAX_READ, count - done);
            in.write(src.read(offset + done, n));
            done += n;
        }
        final byte[] data = in.toByteArray();
        final int size = (int) expected;
        return switch (l.compression()) {
        case 1 -> Arrays.copyOf(data, size);
        case 8, 32946 -> inflate(data, size);
        case 5 -> lzw(data, size);
        case 32773 -> packBits(data, size);
        case 50000 -> zstd(data, size);
        case 7 -> data;
        default -> throw new InspectionScanner.UnsupportedFormat("The compression is not supported for a preview");
        };
    }

    private static byte[] zstd(final byte[] data, final int size) throws IOException {
        try {
            return Arrays.copyOf(ZstdDecoder.decompress(data, 0, data.length, size), size);
        } catch (final ZarrCodecs.CodecException e) {
            throw new InspectionScanner.InvalidFormat("Invalid Zstandard tile");
        }
    }

    private static byte[] inflate(final byte[] data, final int size) throws IOException {
        final var inflater = new Inflater();
        try {
            inflater.setInput(data);
            final byte[] out = new byte[size];
            int n = 0;
            while (n < size && !inflater.finished()) {
                final int got = inflater.inflate(out, n, size - n);
                if (got == 0 && (inflater.needsInput() || inflater.needsDictionary())) {
                    break;
                }
                n += got;
            }
            return out;
        } catch (final DataFormatException e) {
            throw new InspectionScanner.InvalidFormat("Invalid Deflate tile");
        } finally {
            inflater.end();
        }
    }

    private static byte[] packBits(final byte[] in, final int size) {
        final byte[] out = new byte[size];
        int i = 0;
        int o = 0;
        while (i < in.length && o < size) {
            final int n = in[i++];
            if (n >= 0) {
                final int len = Math.min(n + 1, Math.min(in.length - i, size - o));
                System.arraycopy(in, i, out, o, len);
                i += n + 1;
                o += len;
            } else if (n != -128 && i < in.length) {
                final int len = Math.min(1 - n, size - o);
                Arrays.fill(out, o, o + len, in[i++]);
                o += len;
            }
        }
        return out;
    }

    /** TIFF flavour of LZW: most significant bit first, with the early change of the code width. */
    private static byte[] lzw(final byte[] in, final int size) throws IOException {
        final byte[] out = new byte[size];
        final int[] prefix = new int[4096];
        final byte[] suffix = new byte[4096];
        final int[] length = new int[4096];
        for (int i = 0; i < 256; i++) {
            suffix[i] = (byte) i;
            length[i] = 1;
        }
        int next = 258;
        int bits = 9;
        int previous = -1;
        int o = 0;
        long buffer = 0;
        int have = 0;
        int i = 0;
        while (o < size) {
            while (have < bits && i < in.length) {
                buffer = buffer << 8 | in[i++] & 0xff;
                have += 8;
            }
            if (have < bits) {
                break;
            }
            final int code = (int) (buffer >> have - bits & (1 << bits) - 1);
            have -= bits;
            if (code == 257) {
                break;
            }
            if (code == 256) {
                next = 258;
                bits = 9;
                previous = -1;
                continue;
            }
            if (previous >= 0) {
                if (code > next) {
                    throw new InspectionScanner.InvalidFormat("Invalid LZW tile");
                }
                int c = code < next ? code : previous;
                while (length[c] > 1) {
                    c = prefix[c];
                }
                if (next < 4096) {
                    prefix[next] = previous;
                    suffix[next] = suffix[c];
                    length[next] = length[previous] + 1;
                    next++;
                }
            } else if (code > 255) {
                throw new InspectionScanner.InvalidFormat("Invalid LZW tile");
            }
            final int n = length[code];
            int c = code;
            for (int k = n - 1; k >= 0; k--) {
                if (o + k < size) {
                    out[o + k] = suffix[c];
                }
                c = prefix[c];
            }
            o += n;
            previous = code;
            bits = next >= 2047 ? 12 : next >= 1023 ? 11 : next >= 511 ? 10 : 9;
        }
        return out;
    }

    private static byte[] jpeg(final Layout l, final byte[] tile, final int w, final int h, final int spp)
            throws IOException {
        byte[] data = tile;
        final byte[] tables = l.jpegTables();
        if (tables != null && tables.length > 4 && tile.length > 4) {
            data = new byte[tables.length - 2 + tile.length - 2];
            System.arraycopy(tables, 0, data, 0, tables.length - 2);
            System.arraycopy(tile, 2, data, tables.length - 2, tile.length - 2);
        }
        final BufferedImage image = ImageIO.read(new ByteArrayInputStream(data));
        if (image == null) {
            throw new InspectionScanner.InvalidFormat("Invalid JPEG tile");
        }
        final byte[] out = new byte[w * h * spp];
        final int iw = Math.min(w, image.getWidth());
        final int ih = Math.min(h, image.getHeight());
        for (int y = 0; y < ih; y++) {
            for (int x = 0; x < iw; x++) {
                final int rgb = image.getRGB(x, y);
                final int p = (y * w + x) * spp;
                if (spp == 1) {
                    out[p] = (byte) (rgb & 0xff);
                } else {
                    out[p] = (byte) (rgb >> 16);
                    out[p + 1] = (byte) (rgb >> 8);
                    out[p + 2] = (byte) rgb;
                }
            }
        }
        return out;
    }

    // ---- colors ----

    private Picture colorize(final Layout l, final float[][] v, final boolean[] filled, final int w, final int h,
            final int step, final int bands) throws IOException {
        final int n = w * h;
        final boolean direct = l.bits() == 8 && l.format() != 3 && l.photometric() != 3;
        final boolean rgb = l.photometric() == 2 || l.samples() >= 3 && l.photometric() != 3;
        final int colors = rgb ? 3 : 1;
        final double[] low = new double[colors];
        final double[] high = new double[colors];
        boolean stretched = false;
        if (l.photometric() != 3) {
            for (int c = 0; c < colors; c++) {
                if (direct) {
                    low[c] = 0;
                    high[c] = 255;
                    continue;
                }
                final float[] sorted = new float[n];
                int m = 0;
                for (int i = 0; i < n; i++) {
                    final float x = v[c][i];
                    if (filled[i] && Float.isFinite(x) && !missing(x, l)) {
                        sorted[m++] = x;
                    }
                }
                Arrays.sort(sorted, 0, m);
                if (m == 0) {
                    low[c] = 0;
                    high[c] = 1;
                } else {
                    low[c] = sorted[(int) (m * 0.02)];
                    high[c] = sorted[Math.min(m - 1, (int) (m * 0.98))];
                    if (high[c] <= low[c]) {
                        low[c] = sorted[0];
                        high[c] = sorted[m - 1];
                    }
                    if (high[c] <= low[c]) {
                        high[c] = low[c] + 1;
                    }
                }
                stretched = true;
            }
        }
        final var image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        final int[] argb = new int[n];
        final int mapSize = l.colorMap() == null ? 0 : l.colorMap().length / 3;
        for (int i = 0; i < n; i++) {
            if (!filled[i]) {
                continue;
            }
            final float first = v[0][i];
            boolean valid = !Float.isNaN(first);
            if (valid && missing(first, l) && (colors == 1 || missing(v[1][i], l))) {
                valid = false;
            }
            if (!valid) {
                continue;
            }
            int r;
            int g;
            int b;
            if (l.photometric() == 3) {
                final int idx = (int) first;
                if (idx < 0 || idx >= mapSize) {
                    continue;
                }
                r = l.colorMap()[idx] >> 8 & 0xff;
                g = l.colorMap()[mapSize + idx] >> 8 & 0xff;
                b = l.colorMap()[2 * mapSize + idx] >> 8 & 0xff;
            } else if (rgb) {
                r = scale(v[0][i], low[0], high[0]);
                g = scale(v[1][i], low[1], high[1]);
                b = scale(v[2][i], low[2], high[2]);
            } else {
                r = scale(first, low[0], high[0]);
                if (l.photometric() == 0) {
                    r = 255 - r;
                }
                g = r;
                b = r;
            }
            int a = 255;
            if (l.alpha() && bands > colors && l.bits() == 8) {
                a = Math.max(0, Math.min(255, (int) v[colors][i]));
            }
            argb[i] = a << 24 | r << 16 | g << 8 | b;
        }
        image.setRGB(0, 0, w, h, argb, 0, w);
        final var out = new ByteArrayOutputStream();
        if (!ImageIO.write(image, "png", out)) {
            throw new InspectionScanner.UnsupportedFormat("No PNG writer is available");
        }
        return new Picture(out.toByteArray(), w, h, step, low[0], high[0], stretched);
    }

    /** The value declared as nodata, or one of the fill values commonly used without being declared. */
    private static boolean missing(final float x, final Layout l) {
        if (l.noData() != null) {
            return x == l.noData().floatValue();
        }
        if (l.format() == 1 && l.bits() <= 16) {
            return false;
        }
        return Math.abs(x) >= 1e8f || x == -9999f || x == -999f || x == -999.9f || x == -99999f || x == -32768f
                || x == -32767f;
    }

    private static int scale(final float value, final double low, final double high) {
        if (Float.isNaN(value)) {
            return 0;
        }
        return (int) Math.max(0, Math.min(255, Math.round((value - low) / (high - low) * 255)));
    }
}
