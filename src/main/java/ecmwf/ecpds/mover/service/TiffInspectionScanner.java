// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;

import ecmwf.common.technical.Cnf;

/**
 * TIFF, BigTIFF, GeoTIFF and Cloud Optimized GeoTIFF structure. Only the IFD chain and small tag values are read; pixel
 * data and the strip/tile offset arrays are never read (only their counts and first/last values).
 */
final class TiffInspectionScanner implements InspectionScanner {
    private static final int MAX_IFDS = Math.max(1, Math.min(4096, Cnf.at("Inspection", "tiffMaxIfds", 64)));
    private static final int MAX_TAGS = Math.max(1, Math.min(65535, Cnf.at("Inspection", "tiffMaxTags", 512)));
    private static final int MAX_TAG_BYTES = Math.max(16,
            Math.min(RasterSource.MAX_READ, Cnf.at("Inspection", "tiffMaxTagBytes", 65536)));
    private static final long MAX_TOTAL_BYTES = Math.max(1024, Cnf.at("Inspection", "tiffMaxTotalBytes", 4L << 20));
    private static final int MAX_SUB_IFDS = Math.max(0, Math.min(256, Cnf.at("Inspection", "tiffMaxSubIfds", 16)));
    private static final int MAX_ITEMS = Math.max(1, Math.min(1000, Cnf.at("Inspection", "tiffMaxMetadataItems", 50)));
    private static final long MAX_BUFFER = Math.max(1024, Cnf.at("Inspection", "tiffMaxBuffer", 8L << 20));
    private static final int TEXT = 200;
    private static final int[] SIZE = { 0, 1, 1, 2, 4, 8, 1, 1, 2, 4, 8, 4, 8, 4, 0, 0, 8, 8, 8 };

    private record Entry(int tag, int type, long count, byte[] inline, long offset, long bytes, long end) {
    }

    private static final class Ifd {
        long offset;
        long end; // end of the IFD structure
        long metaEnd; // end of the IFD and of its external tag values
        long dataStart = Long.MAX_VALUE;
        long width, height;
        boolean tiled, reduced, mask;
        long tileWidth, tileHeight;
        int kind; // 0 image, 1 overview, 2 mask
        String type;
        final Map<String, Object> metadata = new LinkedHashMap<>();
        final Map<Integer, Entry> tags = new HashMap<>();
        long next;
        boolean partial;
    }

    private static final int PREVIEW_SIZE = Math.max(64, Math.min(1024, Cnf.at("Inspection", "tiffPreviewSize", 512)));
    private static final long PREVIEW_BYTES = Math.max(1L << 16, Cnf.at("Inspection", "tiffPreviewMaxBytes", 8L << 20));
    private static final long PREVIEW_PIXELS = Math.max(1L << 16,
            Cnf.at("Inspection", "tiffPreviewMaxPixels", 32L << 20));
    private static final int PREVIEW_PNG = Math.max(1 << 16, Cnf.at("Inspection", "tiffPreviewMaxPngBytes", 1 << 20));

    private final boolean preview;
    private RasterSource src;
    private boolean big;
    private ByteOrder order;
    private long totalRead;
    private boolean partial;
    private final List<String> warnings = new ArrayList<>();

    TiffInspectionScanner() {
        this(false);
    }

    /**
     * @param preview
     *            true to return a small picture of the raster instead of its structure
     */
    TiffInspectionScanner(final boolean preview) {
        this.preview = preview;
    }

    @Override
    public InspectionScanner instance() {
        return new TiffInspectionScanner(preview);
    }

    @Override
    public void scan(final InputStream input, final Consumer consumer) throws IOException {
        src = RasterSource.open(input, MAX_BUFFER);
        try {
            run(consumer);
        } catch (final RasterSource.Outside outside) {
            throw new InvalidFormat("Truncated TIFF");
        }
    }

    private void run(final Consumer consumer) throws IOException {
        if (src.length() < 8) {
            throw new UnsupportedFormat("Unrecognized TIFF signature");
        }
        final byte[] head = src.read(0, (int) Math.min(16, src.length()));
        if (head[0] == 'I' && head[1] == 'I') {
            order = ByteOrder.LITTLE_ENDIAN;
        } else if (head[0] == 'M' && head[1] == 'M') {
            order = ByteOrder.BIG_ENDIAN;
        } else {
            throw new UnsupportedFormat("Unrecognized TIFF signature");
        }
        final var bb = ByteBuffer.wrap(head).order(order);
        final int version = bb.getShort(2) & 0xffff;
        final long firstIfd;
        if (version == 42) {
            big = false;
            firstIfd = bb.getInt(4) & 0xffffffffL;
        } else if (version == 43) {
            big = true;
            if (head.length < 16 || bb.getShort(4) != 8 || bb.getShort(6) != 0) {
                throw new InvalidFormat("Invalid BigTIFF header");
            }
            firstIfd = bb.getLong(8);
        } else {
            throw new UnsupportedFormat("Unrecognized TIFF signature");
        }
        final List<Ifd> ifds = new ArrayList<>();
        final Set<Long> seen = new HashSet<>();
        final ArrayDeque<long[]> subs = new ArrayDeque<>(); // {offset, parentIndex}
        long next = firstIfd;
        boolean chain = true;
        while (ifds.size() < MAX_IFDS && (chain && next != 0 || !subs.isEmpty())) {
            final long offset;
            final int parent;
            if (chain && next != 0) {
                offset = next;
                parent = -1;
            } else {
                final long[] sub = subs.poll();
                offset = sub[0];
                parent = (int) sub[1];
            }
            if (offset <= 0 || !seen.add(offset) || !src.has(offset, big ? 8 : 2)) {
                if (ifds.isEmpty()) {
                    throw new InvalidFormat("Invalid first TIFF directory offset");
                }
                warnings.add(parent < 0 ? "Invalid or repeated directory offset in the IFD chain"
                        : "Invalid or repeated SubIFD offset");
                partial = true;
                if (parent < 0) {
                    chain = false;
                }
                continue;
            }
            final Ifd ifd;
            try {
                ifd = parseIfd(offset, ifds.size());
            } catch (final RasterSource.Outside outside) {
                if (ifds.isEmpty()) {
                    throw new InvalidFormat("Truncated TIFF directory");
                }
                warnings.add("Truncated directory");
                partial = true;
                if (parent < 0) {
                    chain = false;
                }
                continue;
            }
            ifd.metadata.put("ifdOffset", offset);
            if (parent >= 0) {
                ifd.metadata.put("subIfdOf", parent);
                if (ifd.kind == 0) {
                    ifd.kind = 1;
                }
            }
            final var sub = ifd.tags.get(330);
            if (sub != null && parent < 0) {
                final long[] values = ints(sub, MAX_SUB_IFDS);
                for (final long v : values) {
                    subs.add(new long[] { v, ifds.size() });
                }
                if (sub.count() > MAX_SUB_IFDS) {
                    partial = true;
                    warnings.add("SubIFD list truncated");
                }
            }
            ifds.add(ifd);
            if (parent < 0) {
                next = ifd.next;
                if (next == 0) {
                    chain = false;
                }
            }
        }
        if (ifds.size() >= MAX_IFDS && (chain && next != 0 || !subs.isEmpty())) {
            partial = true;
            warnings.add("Directory limit reached");
        }
        // kind: the first main-chain IFD is the image, reduced ones are overviews
        final Map<String, Object> metadata = new LinkedHashMap<>();
        final boolean isBig = big;
        metadata.put("format", isBig ? "BigTIFF" : "TIFF");
        metadata.put("byteOrder", order == ByteOrder.LITTLE_ENDIAN ? "little-endian" : "big-endian");
        metadata.put("fileSize", src.length());
        metadata.put("directories", ifds.size());
        final Ifd main = ifds.get(0);
        fileLevel(main, metadata);
        geo(main, metadata);
        final var cog = cog(ifds, metadata);
        metadata.put("cogLayout", cog.get("layout"));
        metadata.put("cogAssessment", cog);
        metadata.put("fetchedBytes", src.fetched());
        if (!warnings.isEmpty()) {
            metadata.put("warnings", new ArrayList<>(warnings));
        }
        final List<Object> fields = new ArrayList<>();
        final List<Observation> observations = new ArrayList<>();
        for (int i = 0; i < ifds.size(); i++) {
            final Ifd ifd = ifds.get(i);
            final String kind = i == 0 ? "image" : ifd.kind == 2 ? "mask" : ifd.kind == 1 ? "overview" : "image";
            ifd.metadata.put("kind", kind);
            fields.add(Map.of("index", i, "metadata", ifd.metadata));
            final boolean known = !"unknown".equals(ifd.metadata.get("compressionKnown"));
            ifd.metadata.remove("compressionKnown");
            observations.add(new Observation(Map.of("format", "tiff", "kind", kind, "type", ifd.type),
                    known && !ifd.partial ? "supported" : "unknown"));
        }
        if (preview) {
            preview(ifds, metadata, consumer);
            return;
        }
        final Map<String, Object> record = new LinkedHashMap<>();
        record.put("metadata", metadata);
        record.put("fields", fields);
        consumer.accept(record, observations);
        if (partial) {
            throw new Partial("TIFF inspection limits were reached or part of the structure is unreadable");
        }
    }

    // ---- preview ----

    /**
     * Returns a small picture of the raster: the smallest directory (overview) that is large enough for the map, or the
     * main image if it is the only one that is small enough.
     */
    private void preview(final List<Ifd> ifds, final Map<String, Object> metadata, final Consumer consumer)
            throws IOException {
        @SuppressWarnings("unchecked")
        final var geo = (Map<String, Object>) metadata.get("geo");
        final String crs = geo == null ? null : (String) geo.get("crs");
        if (geo == null || !(geo.get("lonLatBbox") instanceof List<?>) || crs == null
                || !("EPSG:4326".equals(crs) || "EPSG:3857".equals(crs) || "EPSG:900913".equals(crs))) {
            throw new UnsupportedFormat("Only rasters in EPSG:4326 or EPSG:3857 can be drawn");
        }
        Ifd chosen = null;
        for (final Ifd ifd : ifds) {
            if (ifd.kind == 2 || ifd.width <= 0 || ifd.height <= 0 || ifd.partial) {
                continue;
            }
            final long side = Math.max(ifd.width, ifd.height);
            if (chosen == null) {
                chosen = ifd;
            } else {
                final long best = Math.max(chosen.width, chosen.height);
                final boolean fits = side >= PREVIEW_SIZE;
                final boolean bestFits = best >= PREVIEW_SIZE;
                if (fits && (!bestFits || side < best) || !bestFits && side > best) {
                    chosen = ifd;
                }
            }
        }
        if (chosen == null) {
            throw new UnsupportedFormat("No directory can be drawn");
        }
        final var layout = layout(chosen);
        final var raster = new TiffRaster(src, PREVIEW_BYTES, PREVIEW_PIXELS);
        final var picture = raster.render(layout, PREVIEW_SIZE);
        if (picture.png().length > PREVIEW_PNG) {
            throw new UnsupportedFormat("The preview is too large");
        }
        final Map<String, Object> image = new LinkedHashMap<>();
        image.put("mime", "image/png");
        image.put("width", picture.width());
        image.put("height", picture.height());
        image.put("sourceWidth", chosen.width);
        image.put("sourceHeight", chosen.height);
        image.put("decimation", picture.step());
        image.put("imageWidth", ifds.get(0).width);
        image.put("imageHeight", ifds.get(0).height);
        image.put("crs", crs);
        image.put("bbox", geo.get("bbox"));
        image.put("lonLatBbox", geo.get("lonLatBbox"));
        if (picture.stretched()) {
            image.put("stretch", List.of(picture.low(), picture.high()));
        }
        image.put("data", java.util.Base64.getEncoder().encodeToString(picture.png()));
        final Map<String, Object> record = new LinkedHashMap<>();
        record.put("metadata", Map.of("format", "TIFF", "preview", image));
        record.put("fields", List.of());
        consumer.accept(record,
                List.of(new Observation(Map.of("format", "tiff", "kind", "preview", "type", "png"), "supported")));
    }

    private TiffRaster.Layout layout(final Ifd ifd) throws IOException {
        final long spp = Math.max(1, one(ifd, 277, 1));
        final long[] bits = ints(ifd.tags.get(258), 64);
        final long[] fmts = ifd.tags.get(339) == null ? new long[] { 1 } : ints(ifd.tags.get(339), 64);
        for (final long b : bits) {
            if (b != bits[0]) {
                throw new UnsupportedFormat("Mixed sample sizes are not supported for a preview");
            }
        }
        for (final long f : fmts) {
            if (f != fmts[0]) {
                throw new UnsupportedFormat("Mixed sample types are not supported for a preview");
            }
        }
        final boolean tiled = ifd.tiled;
        final var offsets = ifd.tags.get(tiled ? 324 : 273);
        final var counts = ifd.tags.get(tiled ? 325 : 279);
        if (offsets == null || counts == null || bits.length == 0 || spp > 64) {
            throw new UnsupportedFormat("The layout is not supported for a preview");
        }
        final long[] o = ints(offsets, MAX_TAG_BYTES / 4);
        final long[] c = ints(counts, MAX_TAG_BYTES / 4);
        if (o.length < offsets.count() || c.length < counts.count()) {
            throw new UnsupportedFormat("The directory is too large for a preview");
        }
        final long tw = tiled ? ifd.tileWidth : ifd.width;
        final long th = tiled ? ifd.tileHeight : Math.min(one(ifd, 278, 0xffffffffL), ifd.height);
        int[] map = null;
        final var mapEntry = ifd.tags.get(320);
        if (mapEntry != null && one(ifd, 262, -1) == 3) {
            final long[] raw = ints(mapEntry, 3 * 65536);
            if (raw.length >= 3 && raw.length % 3 == 0) {
                map = new int[raw.length];
                for (int i = 0; i < raw.length; i++) {
                    map[i] = (int) raw[i];
                }
            }
        }
        byte[] tables = null;
        final var tableEntry = ifd.tags.get(347);
        if (tableEntry != null && tableEntry.count() > 0 && tableEntry.count() <= MAX_TAG_BYTES) {
            tables = tableEntry.inline() != null ? tableEntry.inline()
                    : readTag(tableEntry.offset(), (int) tableEntry.count());
        }
        Double nodata = null;
        final String nd = ascii(ifd, 42113, 64);
        if (nd != null) {
            try {
                nodata = Double.valueOf(nd.strip());
            } catch (final NumberFormatException e) {
                nodata = null;
            }
        }
        final long[] extra = ifd.tags.get(338) == null ? new long[0] : ints(ifd.tags.get(338), 8);
        final boolean alpha = extra.length > 0 && (extra[0] == 1 || extra[0] == 2);
        return new TiffRaster.Layout(ifd.width, ifd.height, tw, th, tiled, o, c, (int) bits[0], (int) fmts[0],
                (int) spp, (int) one(ifd, 262, 1), (int) one(ifd, 259, 1), (int) one(ifd, 317, 1),
                one(ifd, 284, 1) == 2, map, tables, nodata, alpha, order);
    }

    // ---- low level ----

    private int u16(final byte[] b, final int off) {
        return ByteBuffer.wrap(b).order(order).getShort(off) & 0xffff;
    }

    private long u32(final byte[] b, final int off) {
        return ByteBuffer.wrap(b).order(order).getInt(off) & 0xffffffffL;
    }

    private Ifd parseIfd(final long offset, final int index) throws IOException {
        final Ifd ifd = new Ifd();
        ifd.offset = offset;
        final int head = big ? 8 : 2;
        final int entrySize = big ? 20 : 12;
        final byte[] c = src.read(offset, head);
        final long count = big ? ByteBuffer.wrap(c).order(order).getLong() : u16(c, 0);
        if (count < 0 || count > (src.length() - offset) / entrySize + 1) {
            throw new RasterSource.Outside();
        }
        final int n = (int) Math.min(count, MAX_TAGS);
        if (count > MAX_TAGS) {
            partial = true;
            ifd.partial = true;
            warnings.add("Directory tag limit reached");
        }
        final byte[] raw = src.read(offset + head, n * entrySize);
        final var bb = ByteBuffer.wrap(raw).order(order);
        final int inlineSize = big ? 8 : 4;
        long metaEnd = 0;
        int bad = 0;
        for (int i = 0; i < n; i++) {
            final int p = i * entrySize;
            final int tag = bb.getShort(p) & 0xffff;
            final int type = bb.getShort(p + 2) & 0xffff;
            final long cnt = big ? bb.getLong(p + 4) : bb.getInt(p + 4) & 0xffffffffL;
            if (type < 1 || type > 18 || SIZE[type] == 0 || cnt < 0) {
                bad++;
                continue;
            }
            final long bytes;
            try {
                bytes = Math.multiplyExact(cnt, (long) SIZE[type]);
            } catch (final ArithmeticException e) {
                bad++;
                continue;
            }
            final int vp = p + (big ? 12 : 8);
            if (bytes <= inlineSize) {
                final byte[] inline = new byte[(int) bytes];
                System.arraycopy(raw, vp, inline, 0, inline.length);
                ifd.tags.putIfAbsent(tag, new Entry(tag, type, cnt, inline, -1, bytes, 0));
            } else {
                final long off = big ? bb.getLong(vp) : bb.getInt(vp) & 0xffffffffL;
                if (off < 0 || !src.has(off, bytes)) {
                    bad++;
                    continue;
                }
                final long end = off + bytes;
                metaEnd = Math.max(metaEnd, end);
                ifd.tags.putIfAbsent(tag, new Entry(tag, type, cnt, null, off, bytes, end));
            }
        }
        if (bad > 0) {
            warnings.add("Some tags are invalid or point outside the file");
            ifd.partial = true;
        }
        final long nextPos = offset + head + count * entrySize;
        ifd.end = nextPos + inlineSize;
        ifd.metaEnd = Math.max(ifd.end, metaEnd);
        if (count <= MAX_TAGS || src.has(nextPos, inlineSize)) {
            final byte[] nb = src.read(nextPos, inlineSize);
            ifd.next = big ? ByteBuffer.wrap(nb).order(order).getLong() : u32(nb, 0);
        }
        interpret(ifd, index);
        return ifd;
    }

    private long valueAt(final Entry e, final long index) throws IOException {
        final int size = SIZE[e.type()];
        if (index < 0 || index >= e.count()) {
            throw new RasterSource.Outside();
        }
        final byte[] b;
        if (e.inline() != null) {
            b = e.inline();
        } else {
            b = null;
        }
        final byte[] data;
        int pos;
        if (b != null) {
            data = b;
            pos = (int) (index * size);
        } else {
            data = readTag(e.offset() + index * size, size);
            pos = 0;
        }
        final var bb = ByteBuffer.wrap(data).order(order);
        return switch (e.type()) {
        case 1, 2, 7 -> bb.get(pos) & 0xffL;
        case 6 -> bb.get(pos);
        case 3 -> bb.getShort(pos) & 0xffffL;
        case 8 -> bb.getShort(pos);
        case 4, 13 -> bb.getInt(pos) & 0xffffffffL;
        case 9 -> bb.getInt(pos);
        case 16, 17, 18 -> bb.getLong(pos);
        default -> throw new RasterSource.Outside();
        };
    }

    private boolean integral(final Entry e) {
        return e != null && (e.type() == 1 || e.type() == 3 || e.type() == 4 || e.type() == 6 || e.type() == 8
                || e.type() == 9 || e.type() == 13 || e.type() == 16 || e.type() == 17 || e.type() == 18);
    }

    private byte[] readTag(final long offset, final int length) throws IOException {
        totalRead += length;
        if (totalRead > MAX_TOTAL_BYTES) {
            partial = true;
            throw new RasterSource.Outside();
        }
        return src.read(offset, length);
    }

    /** First values of an integer tag. */
    private long[] ints(final Entry e, final int max) throws IOException {
        if (!integral(e)) {
            return new long[0];
        }
        final int n = (int) Math.min(Math.min(e.count(), max), MAX_TAG_BYTES / SIZE[e.type()]);
        final long[] out = new long[n];
        if (e.inline() != null) {
            for (int i = 0; i < n; i++) {
                out[i] = valueAt(e, i);
            }
            return out;
        }
        final byte[] data = readTag(e.offset(), n * SIZE[e.type()]);
        final var bb = ByteBuffer.wrap(data).order(order);
        for (int i = 0; i < n; i++) {
            final int p = i * SIZE[e.type()];
            out[i] = switch (e.type()) {
            case 1 -> bb.get(p) & 0xffL;
            case 6 -> bb.get(p);
            case 3 -> bb.getShort(p) & 0xffffL;
            case 8 -> bb.getShort(p);
            case 4, 13 -> bb.getInt(p) & 0xffffffffL;
            case 9 -> bb.getInt(p);
            default -> bb.getLong(p);
            };
        }
        return out;
    }

    private long one(final Ifd ifd, final int tag, final long fallback) {
        final var e = ifd.tags.get(tag);
        if (e == null || !integral(e) || e.count() < 1) {
            return fallback;
        }
        try {
            return valueAt(e, 0);
        } catch (final IOException ex) {
            return fallback;
        }
    }

    private double[] doubles(final Entry e, final int max) throws IOException {
        if (e == null) {
            return new double[0];
        }
        if (integral(e)) {
            final long[] v = ints(e, max);
            final double[] d = new double[v.length];
            for (int i = 0; i < v.length; i++) {
                d[i] = v[i];
            }
            return d;
        }
        final int size = SIZE[e.type()];
        if (e.type() != 11 && e.type() != 12 && e.type() != 5 && e.type() != 10) {
            return new double[0];
        }
        final int n = (int) Math.min(Math.min(e.count(), max), MAX_TAG_BYTES / size);
        final byte[] data = e.inline() != null ? e.inline() : readTag(e.offset(), n * size);
        final var bb = ByteBuffer.wrap(data).order(order);
        final double[] out = new double[Math.min(n, data.length / size)];
        for (int i = 0; i < out.length; i++) {
            final int p = i * size;
            out[i] = switch (e.type()) {
            case 11 -> bb.getFloat(p);
            case 12 -> bb.getDouble(p);
            case 5 -> bb.getInt(p + 4) == 0 ? Double.NaN
                    : (bb.getInt(p) & 0xffffffffL) / (double) (bb.getInt(p + 4) & 0xffffffffL);
            default -> bb.getInt(p + 4) == 0 ? Double.NaN : bb.getInt(p) / (double) bb.getInt(p + 4);
            };
        }
        return out;
    }

    private String ascii(final Ifd ifd, final int tag, final int limit) {
        final var e = ifd.tags.get(tag);
        if (e == null || e.type() != 2 && e.type() != 1 && e.type() != 7) {
            return null;
        }
        try {
            final int n = (int) Math.min(e.count(), Math.min(MAX_TAG_BYTES, limit + 1L));
            final byte[] data = e.inline() != null ? e.inline() : readTag(e.offset(), n);
            return RasterSource.text(data, limit);
        } catch (final IOException ex) {
            return null;
        }
    }

    // ---- per IFD ----

    private static String compression(final long c) {
        return switch ((int) Math.min(c, Integer.MAX_VALUE)) {
        case 1 -> "none";
        case 2 -> "CCITT RLE";
        case 3 -> "CCITT Group 3";
        case 4 -> "CCITT Group 4";
        case 5 -> "LZW";
        case 6 -> "JPEG (old)";
        case 7 -> "JPEG";
        case 8, 32946 -> "Deflate";
        case 32773 -> "PackBits";
        case 34712 -> "JPEG 2000";
        case 34887 -> "LERC";
        case 34925 -> "LZMA";
        case 50000 -> "ZSTD";
        case 50001 -> "WebP";
        case 52546 -> "JPEG XL";
        default -> null;
        };
    }

    private static String photometric(final long p) {
        return switch ((int) Math.min(p, Integer.MAX_VALUE)) {
        case 0 -> "WhiteIsZero";
        case 1 -> "BlackIsZero";
        case 2 -> "RGB";
        case 3 -> "Palette";
        case 4 -> "TransparencyMask";
        case 5 -> "CMYK";
        case 6 -> "YCbCr";
        case 8 -> "CIELab";
        case 9 -> "ICCLab";
        case 10 -> "ITULab";
        case 32803 -> "CFA";
        case 34892 -> "LinearRaw";
        default -> null;
        };
    }

    private void interpret(final Ifd ifd, final int index) throws IOException {
        final var m = ifd.metadata;
        ifd.width = one(ifd, 256, -1);
        ifd.height = one(ifd, 257, -1);
        m.put("width", ifd.width < 0 ? null : (Object) ifd.width);
        m.put("height", ifd.height < 0 ? null : (Object) ifd.height);
        final long spp = Math.max(1, Math.min(65535, one(ifd, 277, 1)));
        m.put("bands", spp);
        final var bitsEntry = ifd.tags.get(258);
        final long[] bits = bitsEntry == null ? new long[] { 1 } : ints(bitsEntry, 64);
        boolean uniform = true;
        for (final long b : bits) {
            uniform &= b == bits[0];
        }
        m.put("bitsPerSample", uniform && bits.length > 0 ? (Object) bits[0] : list(bits));
        final var fmtEntry = ifd.tags.get(339);
        final long[] fmts = fmtEntry == null ? new long[] { 1 } : ints(fmtEntry, 64);
        boolean funiform = true;
        for (final long f : fmts) {
            funiform &= f == fmts[0];
        }
        final long fmt = fmts.length > 0 ? fmts[0] : 1;
        final String[] fnames = { "?", "uint", "int", "float", "void", "cint", "cfloat" };
        m.put("sampleFormat", funiform ? (fmt >= 1 && fmt <= 6 ? fnames[(int) fmt] : "unknown") : "mixed");
        ifd.type = (funiform && fmt >= 1 && fmt <= 6 ? fnames[(int) fmt] : "mixed")
                + (uniform && bits.length > 0 ? Long.toString(bits[0]) : "") + "x" + spp;
        final long phot = one(ifd, 262, -1);
        if (phot >= 0) {
            final String name = photometric(phot);
            m.put("photometric", name != null ? name : "code " + phot);
        }
        final long comp = one(ifd, 259, 1);
        final String cname = compression(comp);
        m.put("compression", cname != null ? cname : "code " + comp);
        if (cname == null) {
            m.put("compressionKnown", "unknown");
        }
        final long planar = one(ifd, 284, 1);
        m.put("planarConfiguration", planar == 2 ? "separate" : "chunky");
        final long predictor = one(ifd, 317, 1);
        m.put("predictor", predictor == 2 ? "horizontal" : predictor == 3 ? "floating point" : "none");
        final long sub = one(ifd, 254, 0);
        ifd.reduced = (sub & 1) != 0;
        ifd.mask = (sub & 4) != 0;
        ifd.kind = ifd.mask ? 2 : ifd.reduced ? 1 : 0;
        if (sub != 0) {
            final var flags = new ArrayList<String>();
            if (ifd.reduced) {
                flags.add("reduced-resolution");
            }
            if ((sub & 2) != 0) {
                flags.add("page");
            }
            if (ifd.mask) {
                flags.add("mask");
            }
            m.put("newSubfileType", flags);
        }
        // layout
        final boolean tiled = ifd.tags.containsKey(322) && ifd.tags.containsKey(323);
        ifd.tiled = tiled;
        final long copies = planar == 2 ? spp : 1;
        Entry offsets;
        Entry counts;
        long expected = -1;
        if (tiled) {
            ifd.tileWidth = one(ifd, 322, 0);
            ifd.tileHeight = one(ifd, 323, 0);
            m.put("layout", "tiled");
            m.put("tileWidth", ifd.tileWidth);
            m.put("tileHeight", ifd.tileHeight);
            offsets = ifd.tags.get(324);
            counts = ifd.tags.get(325);
            if (ifd.tileWidth > 0 && ifd.tileHeight > 0 && ifd.width > 0 && ifd.height > 0) {
                try {
                    expected = Math.multiplyExact(Math.multiplyExact((ifd.width + ifd.tileWidth - 1) / ifd.tileWidth,
                            (ifd.height + ifd.tileHeight - 1) / ifd.tileHeight), copies);
                } catch (final ArithmeticException e) {
                    expected = -1;
                }
            }
        } else {
            final long rps = one(ifd, 278, 0xffffffffL);
            final long rows = ifd.height > 0 ? Math.min(rps, ifd.height) : rps;
            m.put("layout", "stripped");
            m.put("rowsPerStrip", rows);
            offsets = ifd.tags.get(273);
            counts = ifd.tags.get(279);
            if (rps > 0 && ifd.height > 0) {
                expected = ((ifd.height + rps - 1) / rps) * copies;
            }
        }
        if (offsets != null) {
            m.put(tiled ? "tileCount" : "stripCount", offsets.count());
            if (expected >= 0 && offsets.count() != expected) {
                m.put("layoutConsistent", false);
                warnings.add("Tile or strip count does not match the image size");
            }
            if (integral(offsets) && offsets.count() > 0) {
                try {
                    final long first = valueAt(offsets, 0);
                    final long last = offsets.count() > 1 ? valueAt(offsets, offsets.count() - 1) : first;
                    m.put("firstDataOffset", first);
                    m.put("lastDataOffset", last);
                    ifd.dataStart = Math.min(first, last);
                    if (counts != null && integral(counts) && counts.count() > 0) {
                        m.put("firstDataBytes", valueAt(counts, 0));
                    }
                } catch (final IOException e) {
                    ifd.partial = true;
                }
            }
        }
        if (ifd.tags.containsKey(338)) {
            final long[] extra = ints(ifd.tags.get(338), 16);
            final var names = new ArrayList<String>();
            for (final long x : extra) {
                names.add(x == 0 ? "unspecified"
                        : x == 1 ? "associated alpha" : x == 2 ? "unassociated alpha" : "code " + x);
            }
            m.put("extraSamples", names);
        }
        if (ifd.tags.containsKey(320)) {
            m.put("colorMap", true);
            m.put("colorMapEntries", ifd.tags.get(320).count() / 3);
        }
        if (ifd.tags.containsKey(330)) {
            m.put("subIfds", ifd.tags.get(330).count());
        }
        if (ifd.tags.containsKey(347)) {
            m.put("jpegTables", true);
        }
        if (ifd.tags.containsKey(34665)) {
            m.put("exifIfd", true);
        }
        if (ifd.tags.containsKey(34853)) {
            m.put("gpsIfd", true);
        }
        if (ifd.width > 0 && ifd.height > 0 && uniform && bits.length > 0 && bits[0] > 0 && bits[0] <= 128) {
            try {
                final long px = Math.multiplyExact(ifd.width, ifd.height);
                m.put("uncompressedBytes", Math.multiplyExact(px, (bits[0] * spp + 7) / 8));
            } catch (final ArithmeticException e) {
                // too large to report
            }
        }
    }

    private static List<Object> list(final long[] values) {
        final var out = new ArrayList<Object>(values.length);
        for (final long v : values) {
            out.add(v);
        }
        return out;
    }

    // ---- file level ----

    private void fileLevel(final Ifd main, final Map<String, Object> m) throws IOException {
        for (final var item : new Object[][] { { 270, "description" }, { 305, "software" }, { 306, "dateTime" },
                { 315, "artist" } }) {
            final String s = ascii(main, (Integer) item[0], TEXT);
            if (s != null && !s.isEmpty()) {
                m.put((String) item[1], s);
            }
        }
        final var icc = main.tags.get(34675);
        if (icc != null) {
            final Map<String, Object> p = new LinkedHashMap<>();
            p.put("bytes", icc.count());
            if (icc.count() >= 24 && icc.offset() >= 0) {
                try {
                    final byte[] h = readTag(icc.offset(), 24);
                    p.put("colorSpace", RasterSource.text(java.util.Arrays.copyOfRange(h, 16, 20), 4));
                } catch (final IOException e) {
                    // header not readable
                }
            }
            m.put("iccProfile", p);
        }
        final var xmp = main.tags.get(700);
        if (xmp != null) {
            m.put("xmp", xmp.count());
        }
        final String nodata = ascii(main, 42113, 64);
        if (nodata != null) {
            m.put("noData", nodata);
        }
        final var gm = main.tags.get(42112);
        if (gm != null) {
            gdalMetadata(gm, m);
        }
        structural(m);
    }

    private void gdalMetadata(final Entry e, final Map<String, Object> m) {
        try {
            final int n = (int) Math.min(e.count(), MAX_TAG_BYTES);
            final byte[] data = e.inline() != null ? e.inline() : readTag(e.offset(), n);
            if (e.count() > MAX_TAG_BYTES) {
                partial = true;
                warnings.add("GDAL metadata truncated");
            }
            int len = data.length;
            while (len > 0 && data[len - 1] == 0) {
                len--;
            }
            final var factory = XMLInputFactory.newFactory();
            factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
            factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
            factory.setProperty(XMLInputFactory.IS_REPLACING_ENTITY_REFERENCES, false);
            factory.setProperty("javax.xml.stream.isSupportingExternalEntities", false);
            final var reader = factory.createXMLStreamReader(new java.io.ByteArrayInputStream(data, 0, len));
            final Map<String, Object> items = new LinkedHashMap<>();
            int bands = 0;
            String name = null;
            boolean dataset = false;
            StringBuilder text = null;
            boolean more = false;
            int events = 0;
            try {
                while (reader.hasNext() && events++ < 20000) {
                    final int ev = reader.next();
                    if (ev == XMLStreamConstants.START_ELEMENT && "Item".equals(reader.getLocalName())) {
                        name = reader.getAttributeValue(null, "name");
                        dataset = reader.getAttributeValue(null, "sample") == null
                                && reader.getAttributeValue(null, "role") == null;
                        if (reader.getAttributeValue(null, "sample") != null) {
                            bands++;
                        }
                        text = new StringBuilder();
                    } else if (ev == XMLStreamConstants.CHARACTERS && text != null && text.length() < TEXT) {
                        text.append(reader.getText(), 0, Math.min(reader.getTextLength(), TEXT));
                    } else if (ev == XMLStreamConstants.END_ELEMENT && "Item".equals(reader.getLocalName())
                            && text != null) {
                        if (dataset && name != null) {
                            if (items.size() < MAX_ITEMS) {
                                items.put(clip(name, 64), clip(text.toString(), TEXT));
                            } else {
                                more = true;
                            }
                        }
                        text = null;
                    }
                }
            } finally {
                reader.close();
            }
            if (!items.isEmpty()) {
                m.put("gdalMetadata", items);
            }
            if (bands > 0) {
                m.put("gdalBandMetadataItems", bands);
            }
            if (more) {
                partial = true;
                warnings.add("GDAL metadata item limit reached");
            }
        } catch (final IOException | javax.xml.stream.XMLStreamException | RuntimeException ex) {
            warnings.add("GDAL metadata is not readable");
        }
    }

    private static String clip(final String s, final int n) {
        final String t = s.replace('\n', ' ').replace('\r', ' ').replace('\t', ' ').strip();
        return t.length() > n ? t.substring(0, n) : t;
    }

    private void structural(final Map<String, Object> m) {
        try {
            final int start = big ? 16 : 8;
            final String prefix = "GDAL_STRUCTURAL_METADATA_SIZE=";
            if (!src.has(start, prefix.length() + 13)) {
                return;
            }
            final byte[] p = src.read(start, prefix.length() + 13);
            final String s = new String(p, StandardCharsets.ISO_8859_1);
            if (!s.startsWith(prefix)) {
                return;
            }
            final String digits = s.substring(prefix.length(), prefix.length() + 6);
            int size = 0;
            for (final char c : digits.toCharArray()) {
                if (c < '0' || c > '9') {
                    return;
                }
                size = size * 10 + (c - '0');
            }
            final int total = Math.min(size, 2048);
            if (total <= 0 || !src.has(start + prefix.length() + 13L, 0)) {
                return;
            }
            final long from = start + prefix.length() + 13L;
            final int rest = (int) Math.min(total, src.length() - from);
            final Map<String, Object> out = new LinkedHashMap<>();
            if (rest > 0) {
                final String body = new String(src.read(from, rest), StandardCharsets.ISO_8859_1);
                for (final String line : body.split("\n", 32)) {
                    final int eq = line.indexOf('=');
                    if (eq > 0 && eq < 48) {
                        final String key = line.substring(0, eq).trim();
                        if (key.matches("[A-Z_]{1,40}")) {
                            out.put(key, clip(line.substring(eq + 1), 40));
                        }
                    }
                }
            }
            // the size line itself is part of the first line
            m.put("gdalStructuralMetadata", out);
        } catch (final IOException e) {
            // optional information
        }
    }

    // ---- geo ----

    private static String unit(final long code) {
        return switch ((int) Math.min(code, Integer.MAX_VALUE)) {
        case 9001 -> "metre";
        case 9002 -> "foot";
        case 9003 -> "US survey foot";
        case 9101 -> "radian";
        case 9102 -> "degree";
        case 9105 -> "grad";
        default -> "code " + code;
        };
    }

    private void geo(final Ifd main, final Map<String, Object> m) throws IOException {
        final var dir = main.tags.get(34735);
        final Map<String, Object> g = new LinkedHashMap<>();
        long model = 0;
        long geographic = 0;
        long projected = 0;
        long raster = 1;
        if (dir != null && dir.type() == 3) {
            final long[] k = ints(dir, 4 + 4 * 256);
            double[] dparams = null;
            String aparams = null;
            if (k.length >= 4) {
                final int keys = (int) Math.min(k[3], Math.min(256, (k.length - 4) / 4));
                if (k[3] > 256) {
                    warnings.add("GeoKey directory truncated");
                    partial = true;
                }
                g.put("keyDirectoryVersion", k[0] + "." + k[1] + "." + k[2]);
                for (int i = 0; i < keys; i++) {
                    final int p = 4 + i * 4;
                    final int id = (int) k[p];
                    final int loc = (int) k[p + 1];
                    final int cnt = (int) k[p + 2];
                    final long val = k[p + 3];
                    if (loc == 0) {
                        switch (id) {
                        case 1024 -> model = val;
                        case 1025 -> raster = val;
                        case 2048 -> geographic = val;
                        case 3072 -> projected = val;
                        case 2052, 2054 -> g.put(id == 2052 ? "geographicLinearUnits" : "angularUnits", unit(val));
                        case 3076 -> g.put("linearUnits", unit(val));
                        default -> {
                            // other keys are not reported
                        }
                        }
                    } else if (loc == 34737 && (id == 1026 || id == 2049 || id == 3073)) {
                        if (aparams == null) {
                            final String a = ascii(main, 34737, 4096);
                            aparams = a == null ? "" : a;
                        }
                        final String name = id == 1026 ? "citation"
                                : id == 2049 ? "geographicCitation" : "projectedCitation";
                        if (val >= 0 && val < aparams.length() && cnt > 0) {
                            final String t = aparams.substring((int) val, (int) Math.min(aparams.length(), val + cnt));
                            g.put(name, clip(t.replace("|", " "), TEXT));
                        }
                    } else if (loc == 34736 && (id == 2057 || id == 2059 || id == 2061)) {
                        if (dparams == null) {
                            dparams = doubles(main.tags.get(34736), 64);
                        }
                        if (val >= 0 && val < dparams.length && Double.isFinite(dparams[(int) val])) {
                            g.put(id == 2057 ? "semiMajorAxis" : id == 2059 ? "inverseFlattening" : "semiMinorAxis",
                                    dparams[(int) val]);
                        }
                    }
                }
            }
            g.put("modelType", model == 1 ? "projected" : model == 2 ? "geographic"
                    : model == 3 ? "geocentric" : model == 0 ? "undefined" : "code " + model);
            g.put("rasterType", raster == 2 ? "PixelIsPoint" : "PixelIsArea");
            if (geographic > 0 && geographic != 32767) {
                g.put("geographicType", "EPSG:" + geographic);
            }
            if (projected > 0 && projected != 32767) {
                g.put("projectedCSType", "EPSG:" + projected);
            } else if (projected == 32767) {
                g.put("projectedCSType", "user-defined");
            }
            final long epsg = projected > 0 && projected != 32767 ? projected
                    : geographic > 0 && geographic != 32767 ? geographic : 0;
            if (epsg > 0) {
                g.put("crs", "EPSG:" + epsg);
            }
        }
        final double[] scale = doubles(main.tags.get(33550), 3);
        final double[] tie = doubles(main.tags.get(33922), 6 * 4);
        final double[] matrix = doubles(main.tags.get(34264), 16);
        double[] gt = null; // x0, dx, rx, y0, ry, dy
        if (matrix.length == 16) {
            gt = new double[] { matrix[3], matrix[0], matrix[1], matrix[7], matrix[4], matrix[5] };
        } else if (scale.length >= 2 && tie.length >= 6) {
            final double x0 = tie[3] - tie[0] * scale[0];
            final double y0 = tie[4] + tie[1] * scale[1];
            gt = new double[] { x0, scale[0], 0, y0, 0, -scale[1] };
        }
        if (tie.length > 6 && matrix.length != 16 && scale.length < 2) {
            g.put("controlPoints", tie.length / 6);
        }
        if (scale.length >= 2) {
            g.put("pixelSize", List.of(scale[0], scale[1]));
        }
        if (gt != null) {
            for (final double v : gt) {
                if (!Double.isFinite(v)) {
                    gt = null;
                    break;
                }
            }
        }
        if (gt != null) {
            if (raster == 2) { // PixelIsPoint: the tiepoint is the pixel centre, report the area edges
                gt[0] -= (gt[1] + gt[2]) / 2;
                gt[3] -= (gt[4] + gt[5]) / 2;
            }
            g.put("geoTransform", List.of(gt[0], gt[1], gt[2], gt[3], gt[4], gt[5]));
            if (main.width > 0 && main.height > 0) {
                double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY;
                double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;
                for (int c = 0; c < 4; c++) {
                    final double px = (c & 1) == 0 ? 0 : main.width;
                    final double py = (c & 2) == 0 ? 0 : main.height;
                    final double x = gt[0] + px * gt[1] + py * gt[2];
                    final double y = gt[3] + px * gt[4] + py * gt[5];
                    minX = Math.min(minX, x);
                    maxX = Math.max(maxX, x);
                    minY = Math.min(minY, y);
                    maxY = Math.max(maxY, y);
                }
                if (Double.isFinite(minX + maxX + minY + maxY)) {
                    g.put("bbox", List.of(minX, minY, maxX, maxY));
                    final boolean geographicCrs = model == 2 || model == 0 && geographic > 0 && projected == 0;
                    if (geographicCrs && Math.abs(minX) <= 360 && Math.abs(maxX) <= 361 && Math.abs(minY) <= 90
                            && Math.abs(maxY) <= 90) {
                        g.put("lonLatBbox", List.of(minX, minY, maxX, maxY));
                    } else if (projected == 3857 || projected == 900913) {
                        final double r = 6378137.0;
                        final double west = Math.toDegrees(minX / r);
                        final double east = Math.toDegrees(maxX / r);
                        final double south = Math.toDegrees(2 * Math.atan(Math.exp(minY / r)) - Math.PI / 2);
                        final double north = Math.toDegrees(2 * Math.atan(Math.exp(maxY / r)) - Math.PI / 2);
                        if (Double.isFinite(west + east + south + north)) {
                            g.put("lonLatBbox", List.of(west, south, east, north));
                        }
                    }
                }
            }
        }
        m.put("geoTiff", dir != null || gt != null);
        if (!g.isEmpty()) {
            m.put("geo", g);
        }
    }

    // ---- COG ----

    private Map<String, Object> cog(final List<Ifd> ifds, final Map<String, Object> file) {
        final Ifd main = ifds.get(0);
        final List<String> reasons = new ArrayList<>();
        final Map<String, Object> out = new LinkedHashMap<>();
        int overviews = 0;
        boolean ordered = true;
        boolean allTiled = true;
        long pw = main.width;
        long ph = main.height;
        long metaEnd = 0;
        long dataStart = Long.MAX_VALUE;
        for (int i = 0; i < ifds.size(); i++) {
            final Ifd f = ifds.get(i);
            metaEnd = Math.max(metaEnd, f.metaEnd);
            dataStart = Math.min(dataStart, f.dataStart);
            if (i > 0 && f.kind == 1 && !f.metadata.containsKey("subIfdOf")) {
                overviews++;
                ordered &= f.width > 0 && f.height > 0 && f.width <= pw && f.height <= ph
                        && (f.width < pw || f.height < ph);
                allTiled &= f.tiled;
                pw = f.width;
                ph = f.height;
            }
        }
        final boolean subOverviews = ifds.stream().anyMatch(f -> f.metadata.containsKey("subIfdOf"));
        final boolean tiled = main.tiled;
        final boolean before = dataStart == Long.MAX_VALUE || metaEnd <= dataStart;
        if (tiled) {
            reasons.add("The main image is tiled (" + main.tileWidth + "x" + main.tileHeight + ")");
        } else {
            reasons.add("The main image is stripped, not tiled");
        }
        if (overviews > 0) {
            reasons.add(overviews + " overview(s) in the IFD chain"
                    + (ordered ? ", by decreasing size" : ", not ordered by decreasing size"));
            if (!allTiled) {
                reasons.add("Some overviews are not tiled");
            }
        } else if (subOverviews) {
            reasons.add("Overviews are stored as SubIFDs (not a COG layout)");
        } else {
            reasons.add("No overviews");
        }
        reasons.add(before ? "IFDs and their tag values are located before the image data"
                : "Image data precedes some IFDs or tag values");
        final boolean small = tiled && Math.max(main.width, main.height) <= Math.max(main.tileWidth, main.tileHeight);
        if (small) {
            reasons.add("The image fits in a single tile, overviews are not needed");
        }
        final var gdal = file.get("gdalStructuralMetadata");
        if (gdal instanceof Map<?, ?> gm) {
            if ("IFDS_BEFORE_DATA".equals(gm.get("LAYOUT"))) {
                reasons.add("GDAL structural metadata declares LAYOUT=IFDS_BEFORE_DATA");
            }
            if ("YES".equals(gm.get("KNOWN_INCOMPATIBLE_EDITION"))) {
                reasons.add("The file was edited after creation (KNOWN_INCOMPATIBLE_EDITION)");
            }
        }
        final boolean ovOk = overviews > 0 && ordered && allTiled;
        String layout;
        if (!tiled) {
            layout = "no";
        } else if (before && (ovOk || small)) {
            layout = "yes";
        } else if (ovOk || before) {
            layout = "likely";
        } else {
            layout = "no";
        }
        if (partial && "yes".equals(layout)) {
            layout = "likely";
            reasons.add("The inspection was partial");
        }
        if (gdal instanceof Map<?, ?> gm && "YES".equals(gm.get("KNOWN_INCOMPATIBLE_EDITION"))
                && "yes".equals(layout)) {
            layout = "likely";
        }
        out.put("layout", layout);
        out.put("reasons", reasons);
        out.put("overviews", overviews);
        out.put("firstIfdOffset", main.offset);
        if (tiled) {
            out.put("blockSize", main.tileWidth + "x" + main.tileHeight);
        }
        out.put("ifdsBeforeData", before);
        return out;
    }
}
