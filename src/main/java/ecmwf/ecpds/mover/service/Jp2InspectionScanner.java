// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import ecmwf.common.technical.Cnf;

/** JPEG 2000 (JP2, JPX, raw codestream): box structure and codestream main header only; no tile data is read. */
final class Jp2InspectionScanner implements InspectionScanner {
    private static final int MAX_BOXES = Math.max(1, Math.min(1_000_000, Cnf.at("Inspection", "jp2MaxBoxes", 10_000)));
    private static final int MAX_DEPTH = Math.max(1, Math.min(32, Cnf.at("Inspection", "jp2MaxDepth", 6)));
    private static final long MAX_HEADER = Math.max(1024, Cnf.at("Inspection", "jp2MaxHeaderBytes", 1L << 20));
    private static final int MAX_MARKERS = Math.max(8, Math.min(100_000, Cnf.at("Inspection", "jp2MaxMarkers", 4096)));
    private static final int MAX_COMPONENTS = Math.max(1, Math.min(1024, Cnf.at("Inspection", "jp2MaxComponents", 16)));
    private static final int MAX_COMMENTS = Math.max(0, Math.min(100, Cnf.at("Inspection", "jp2MaxComments", 8)));
    private static final int MAX_BODY = Math.max(64, Math.min(1 << 20, Cnf.at("Inspection", "jp2MaxBoxBody", 4096)));
    private static final long MAX_BUFFER = Math.max(1024, Cnf.at("Inspection", "jp2MaxBuffer", 8L << 20));
    private static final int TEXT = 200;
    private static final byte[] SIGNATURE = { 0, 0, 0, 12, 'j', 'P', ' ', ' ', 13, 10, (byte) 0x87, 10 };
    private static final Map<String, String> UUIDS = Map.of("b14bf8bd083d4b43a5ae8cd7d5a6ce03", "GeoJP2",
            "be7acfcb97a942e89c71999491e3afac", "XMP", "4a707467696666457869662d3e4a5032", "Exif",
            "3a0d0218ae42119c0000080020c0d10d", "MSI Pix4D");
    private static final String[] PROGRESSION = { "LRCP", "RLCP", "RPCL", "PCRL", "CPRL" };

    private RasterSource src;
    private boolean partial;
    private int boxes;
    private final List<String> warnings = new ArrayList<>();
    private final Map<String, Object> file = new LinkedHashMap<>();
    private final Map<String, Object> header = new LinkedHashMap<>();
    private final Map<String, Object> structure = new LinkedHashMap<>();
    private final List<Object> uuids = new ArrayList<>();
    private int codestreams;
    private long codestreamStart = -1;
    private long codestreamEnd;
    private Map<String, Object> codestream;
    private int ihdrComponents = -1;
    private long ihdrWidth = -1;
    private long ihdrHeight = -1;

    @Override
    public InspectionScanner instance() {
        return new Jp2InspectionScanner();
    }

    @Override
    public void scan(final InputStream input, final Consumer consumer) throws IOException {
        src = RasterSource.open(input, MAX_BUFFER);
        try {
            run(consumer);
        } catch (final RasterSource.Outside outside) {
            throw new InvalidFormat("Truncated JPEG 2000 file");
        }
    }

    private void run(final Consumer consumer) throws IOException {
        if (src.length() < 4) {
            throw new UnsupportedFormat("Unrecognized JPEG 2000 signature");
        }
        final byte[] magic = src.read(0, (int) Math.min(12, src.length()));
        final boolean raw = (magic[0] & 255) == 0xff && (magic[1] & 255) == 0x4f && (magic[2] & 255) == 0xff
                && (magic[3] & 255) == 0x51;
        if (raw) {
            file.put("format", "JPEG 2000 codestream");
            codestreams = 1;
            parseCodestream(0, src.length());
        } else {
            if (magic.length < 12 || !java.util.Arrays.equals(magic, SIGNATURE)) {
                throw new UnsupportedFormat("Unrecognized JPEG 2000 signature");
            }
            file.put("format", "JPEG 2000");
            walk(12, src.length(), 0);
        }
        if (codestream == null) {
            throw new InvalidFormat("No JPEG 2000 codestream header found");
        }
        file.put("fileSize", src.length());
        final Map<String, Object> metadata = new LinkedHashMap<>(file);
        if (!header.isEmpty()) {
            metadata.put("header", header);
        }
        if (!structure.isEmpty()) {
            metadata.put("boxes", structure);
        }
        if (!uuids.isEmpty()) {
            metadata.put("uuidBoxes", uuids);
        }
        metadata.put("codestreams", codestreams);
        metadata.put("fetchedBytes", src.fetched());
        if (ihdrWidth >= 0 && codestream.get("width") instanceof Long w && codestream.get("height") instanceof Long h
                && (w != ihdrWidth || h != ihdrHeight)) {
            warnings.add("The image header dimensions differ from the codestream");
        }
        if (ihdrComponents >= 0 && codestream.get("components") instanceof Integer c && c != ihdrComponents) {
            warnings.add("The image header component count differs from the codestream");
        }
        if (!warnings.isEmpty()) {
            metadata.put("warnings", new ArrayList<>(warnings));
        }
        final String type = (String) codestream.remove("typeName");
        final Map<String, Object> record = new LinkedHashMap<>();
        record.put("metadata", metadata);
        record.put("fields", List.of(Map.of("index", 0, "metadata", codestream)));
        consumer.accept(record, List.of(new Observation(Map.of("format", "jp2", "kind", "codestream", "type", type),
                partial || codestream.containsKey("incomplete") ? "unknown" : "supported")));
        if (partial) {
            throw new Partial("JPEG 2000 inspection limits were reached or part of the structure is unreadable");
        }
    }

    private static String fourcc(final byte[] b, final int off) {
        final var sb = new StringBuilder(4);
        for (int i = 0; i < 4; i++) {
            final int c = b[off + i] & 255;
            sb.append(c >= 32 && c < 127 ? (char) c : '?');
        }
        return sb.toString();
    }

    private static boolean superbox(final String type) {
        return switch (type) {
        case "jp2h", "res ", "jpch", "jplh", "cgrp", "uinf", "asoc" -> true;
        default -> false;
        };
    }

    private void count(final String type) {
        structure.merge(type, 1, (a, b) -> (Integer) a + 1);
    }

    private void walk(final long start, final long end, final int depth) throws IOException {
        long pos = start;
        while (pos < end) {
            if (boxes >= MAX_BOXES) {
                partial = true;
                warnings.add("Box limit reached");
                return;
            }
            if (end - pos < 8) {
                warnings.add("Trailing bytes after the last box");
                return;
            }
            final byte[] h = src.read(pos, (int) Math.min(16, end - pos));
            final var bb = ByteBuffer.wrap(h);
            long len = bb.getInt(0) & 0xffffffffL;
            final String type = fourcc(h, 4);
            long hdr = 8;
            if (len == 1) {
                if (h.length < 16) {
                    throw new InvalidFormat("Invalid JPEG 2000 box");
                }
                len = bb.getLong(8);
                hdr = 16;
                if (len < 0) {
                    throw new InvalidFormat("Invalid JPEG 2000 box length");
                }
            } else if (len == 0) {
                len = end - pos;
            }
            if (len < hdr) {
                throw new InvalidFormat("Invalid JPEG 2000 box length");
            }
            boxes++;
            long boxEnd;
            try {
                boxEnd = Math.addExact(pos, len);
            } catch (final ArithmeticException e) {
                throw new InvalidFormat("Invalid JPEG 2000 box length");
            }
            boolean truncated = false;
            if (boxEnd > end) {
                truncated = true;
                boxEnd = end;
                warnings.add("A box extends beyond its container or the file");
                partial = true;
            }
            final long bodyStart = pos + hdr;
            final long bodyLen = boxEnd - bodyStart;
            if (depth == 0 || !"jp2c".equals(type)) {
                count(type);
            }
            switch (type) {
            case "ftyp" -> ftyp(bodyStart, bodyLen);
            case "ihdr" -> ihdr(bodyStart, bodyLen);
            case "colr" -> colr(bodyStart, bodyLen);
            case "bpcc" -> {
                if (bodyLen > 0) {
                    final byte[] b = src.read(bodyStart, (int) Math.min(bodyLen, MAX_BODY));
                    final var l = new ArrayList<String>();
                    for (int i = 0; i < Math.min(b.length, MAX_COMPONENTS); i++) {
                        l.add(bitDepth(b[i] & 255));
                    }
                    header.put("bitsPerComponent", l);
                }
            }
            case "pclr" -> {
                if (bodyLen >= 3) {
                    final byte[] b = src.read(bodyStart, 3);
                    header.put("palette", Map.of("entries", ((b[0] & 255) << 8) | (b[1] & 255), "columns", b[2] & 255));
                }
            }
            case "cmap" -> header.put("componentMapping", true);
            case "cdef" -> cdef(bodyStart, bodyLen);
            case "resc", "resd" -> resolution(type, bodyStart, bodyLen);
            case "uuid" -> uuid(bodyStart, bodyLen);
            case "jp2c" -> {
                codestreams++;
                if (codestream == null && !truncated || codestream == null && bodyLen > 0) {
                    parseCodestream(bodyStart, boxEnd);
                }
            }
            case "xml " -> header.merge("xmlBoxes", 1, (a, b) -> (Integer) a + 1);
            case "lbl " -> {
                if (bodyLen > 0 && bodyLen <= 64) {
                    final String t = RasterSource.text(src.read(bodyStart, (int) bodyLen), 64);
                    if ("gml.data".equals(t) || "gml.root-instance".equals(t)) {
                        header.put("gmlJp2", true);
                    }
                }
            }
            default -> {
                // other boxes are only counted
            }
            }
            if (superbox(type)) {
                if (depth + 1 >= MAX_DEPTH) {
                    partial = true;
                    warnings.add("Box nesting limit reached");
                } else {
                    walk(bodyStart, boxEnd, depth + 1);
                }
            }
            if (truncated) {
                return;
            }
            pos = boxEnd;
        }
    }

    private void ftyp(final long start, final long len) throws IOException {
        if (len < 8) {
            throw new InvalidFormat("Invalid JPEG 2000 file type box");
        }
        final byte[] b = src.read(start, (int) Math.min(len, 8 + 4 * 16));
        final String brand = fourcc(b, 0);
        file.put("brand", brand);
        final var compat = new ArrayList<String>();
        for (int i = 8; i + 4 <= b.length; i += 4) {
            compat.add(fourcc(b, i));
        }
        file.put("compatibleBrands", compat);
        file.put("format", switch (brand) {
        case "jp2 " -> "JP2";
        case "jpx " -> "JPX";
        case "jpm " -> "JPM";
        default -> "JPEG 2000";
        });
    }

    private static String bitDepth(final int v) {
        return v == 255 ? "varies" : ((v & 0x80) != 0 ? "signed " : "unsigned ") + ((v & 0x7f) + 1) + "-bit";
    }

    private void ihdr(final long start, final long len) throws IOException {
        if (len != 14) {
            throw new InvalidFormat("Invalid JPEG 2000 image header box");
        }
        final var bb = ByteBuffer.wrap(src.read(start, 14));
        ihdrHeight = bb.getInt(0) & 0xffffffffL;
        ihdrWidth = bb.getInt(4) & 0xffffffffL;
        ihdrComponents = bb.getShort(8) & 0xffff;
        final int bpc = bb.get(10) & 255;
        header.put("width", ihdrWidth);
        header.put("height", ihdrHeight);
        header.put("components", ihdrComponents);
        header.put("bitsPerComponent", bitDepth(bpc));
        header.put("compression", (bb.get(11) & 255) == 7 ? "JPEG 2000" : "code " + (bb.get(11) & 255));
        header.put("colourspaceUnknown", (bb.get(12) & 255) != 0);
        header.put("intellectualProperty", (bb.get(13) & 255) != 0);
    }

    private static String colourspace(final long c) {
        return switch ((int) Math.min(c, Integer.MAX_VALUE)) {
        case 0 -> "bilevel (white is 1)";
        case 1 -> "YCbCr(1)";
        case 3 -> "YCbCr(2)";
        case 4 -> "YCbCr(3)";
        case 9 -> "PhotoYCC";
        case 11 -> "CMY";
        case 12 -> "CMYK";
        case 13 -> "YCCK";
        case 14 -> "CIELab";
        case 15 -> "bilevel (white is 0)";
        case 16 -> "sRGB";
        case 17 -> "greyscale";
        case 18 -> "sYCC";
        case 19 -> "CIEJab";
        case 20 -> "e-sRGB";
        case 21 -> "ROMM-RGB";
        case 22 -> "YPbPr(1125/60)";
        case 23 -> "YPbPr(1250/50)";
        case 24 -> "e-sYCC";
        default -> "code " + c;
        };
    }

    private void colr(final long start, final long len) throws IOException {
        if (len < 3) {
            throw new InvalidFormat("Invalid JPEG 2000 colour specification box");
        }
        final byte[] b = src.read(start, (int) Math.min(len, 7));
        final int method = b[0] & 255;
        final Map<String, Object> c = new LinkedHashMap<>();
        c.put("method", method == 1 ? "enumerated"
                : method == 2 ? "restricted ICC" : method == 3 ? "any ICC" : method == 4 ? "vendor" : "code " + method);
        if (method == 1 && b.length >= 7) {
            c.put("colourspace", colourspace(ByteBuffer.wrap(b).getInt(3) & 0xffffffffL));
        } else if (method == 2 || method == 3) {
            c.put("iccProfileBytes", len - 3);
        }
        if (!header.containsKey("colour")) {
            header.put("colour", c);
        } else {
            header.merge("additionalColourSpecs", 1, (x, y) -> (Integer) x + 1);
        }
    }

    private void cdef(final long start, final long len) throws IOException {
        if (len < 2) {
            return;
        }
        final byte[] b = src.read(start, (int) Math.min(len, 2 + 6 * 64));
        final int n = ((b[0] & 255) << 8) | (b[1] & 255);
        final var channels = new ArrayList<Map<String, Object>>();
        for (int i = 0; i < Math.min(n, 64) && 2 + i * 6 + 6 <= b.length; i++) {
            final int p = 2 + i * 6;
            final int typ = ((b[p + 2] & 255) << 8) | (b[p + 3] & 255);
            final int asoc = ((b[p + 4] & 255) << 8) | (b[p + 5] & 255);
            channels.add(Map.of("channel", ((b[p] & 255) << 8) | (b[p + 1] & 255), "type",
                    typ == 0 ? "colour" : typ == 1 ? "opacity" : typ == 2 ? "premultiplied opacity" : "unspecified",
                    "association", asoc == 0 ? "whole image" : asoc == 65535 ? "none" : "colour " + asoc));
        }
        header.put("channelDefinitions", channels);
    }

    private void resolution(final String type, final long start, final long len) throws IOException {
        if (len < 10) {
            return;
        }
        final var bb = ByteBuffer.wrap(src.read(start, 10));
        final double v = scaled(bb.getShort(0) & 0xffff, bb.getShort(2) & 0xffff, bb.get(8));
        final double h = scaled(bb.getShort(4) & 0xffff, bb.getShort(6) & 0xffff, bb.get(9));
        if (Double.isFinite(v) && Double.isFinite(h)) {
            header.put("resc".equals(type) ? "captureResolution" : "displayResolution",
                    Map.of("horizontalPixelsPerMetre", h, "verticalPixelsPerMetre", v));
        }
    }

    private static double scaled(final int n, final int d, final int exp) {
        return d == 0 ? Double.NaN : n / (double) d * Math.pow(10, Math.max(-20, Math.min(20, exp)));
    }

    private void uuid(final long start, final long len) throws IOException {
        if (len < 16) {
            return;
        }
        final byte[] b = src.read(start, 16);
        final var hex = new StringBuilder();
        for (final byte x : b) {
            hex.append(String.format("%02x", x & 255));
        }
        final String name = UUIDS.get(hex.toString());
        if (uuids.size() < 32) {
            uuids.add(Map.of("kind", name != null ? name : "unknown", "bytes", len - 16));
        }
    }

    // ---- codestream ----

    private int u16(final byte[] b, final int p) {
        return ((b[p] & 255) << 8) | (b[p + 1] & 255);
    }

    private long u32(final byte[] b, final int p) {
        return ByteBuffer.wrap(b).getInt(p) & 0xffffffffL;
    }

    private void parseCodestream(final long start, final long end) throws IOException {
        final Map<String, Object> cs = new LinkedHashMap<>();
        codestreamStart = start;
        codestreamEnd = end;
        long pos = start;
        if (end - pos < 4 || (src.read(pos, 2)[0] & 255) != 0xff || (src.read(pos, 2)[1] & 255) != 0x4f) {
            throw new InvalidFormat("Invalid JPEG 2000 codestream");
        }
        pos += 2;
        final var comments = new ArrayList<String>();
        boolean siz = false;
        boolean cod = false;
        boolean finished = false;
        int coc = 0, qcc = 0, markers = 0, rgn = 0;
        boolean tlm = false, plm = false, ppm = false, poc = false, crg = false, cap = false;
        try {
            while (markers++ < MAX_MARKERS) {
                if (pos - start > MAX_HEADER) {
                    partial = true;
                    warnings.add("Codestream main header limit reached");
                    break;
                }
                if (end - pos < 4) {
                    throw new RasterSource.Outside();
                }
                final byte[] mh = src.read(pos, 4);
                final int marker = u16(mh, 0);
                if (marker == 0xff90 || marker == 0xff93 || marker == 0xffd9) {
                    finished = true;
                    break;
                }
                if ((marker & 0xff00) != 0xff00 || marker < 0xff30) {
                    throw new InvalidFormat("Invalid JPEG 2000 marker");
                }
                final int length = u16(mh, 2);
                if (length < 2 || end - pos - 2 < length) {
                    throw new RasterSource.Outside();
                }
                final int body = length - 2;
                final long bodyPos = pos + 4;
                switch (marker) {
                case 0xff51 -> {
                    if (siz) {
                        throw new InvalidFormat("Duplicate JPEG 2000 SIZ marker");
                    }
                    siz(cs, bodyPos, body);
                    siz = true;
                }
                case 0xff52 -> {
                    if (!siz) {
                        throw new InvalidFormat("JPEG 2000 COD precedes SIZ");
                    }
                    cod(cs, bodyPos, body);
                    cod = true;
                }
                case 0xff5c -> {
                    if (body >= 1) {
                        final int s = src.read(bodyPos, 1)[0] & 255;
                        final int style = s & 31;
                        cs.put("quantization", style == 0 ? "none (reversible)"
                                : style == 1 ? "scalar derived" : style == 2 ? "scalar expounded" : "code " + style);
                        cs.put("guardBits", s >> 5);
                    }
                }
                case 0xff53 -> coc++;
                case 0xff5d -> qcc++;
                case 0xff5e -> rgn++;
                case 0xff5f -> poc = true;
                case 0xff55 -> tlm = true;
                case 0xff57, 0xff58 -> plm = true;
                case 0xff60 -> ppm = true;
                case 0xff63 -> crg = true;
                case 0xff50 -> cap = true;
                case 0xff64 -> {
                    if (comments.size() < MAX_COMMENTS && body >= 2) {
                        final byte[] c = src.read(bodyPos, Math.min(body, TEXT + 2));
                        final int reg = u16(c, 0);
                        comments.add(reg == 1 ? RasterSource.text(java.util.Arrays.copyOfRange(c, 2, c.length), TEXT)
                                : "(binary comment, " + (body - 2) + " bytes)");
                    } else if (body >= 2) {
                        cs.merge("commentsOmitted", 1, (a, b) -> (Integer) a + 1);
                    }
                }
                default -> {
                    // other markers are skipped
                }
                }
                pos += 2L + length;
            }
            if (!finished && !partial) {
                partial = true;
                warnings.add("Codestream marker limit reached");
            }
        } catch (final RasterSource.Outside outside) {
            if (!siz) {
                throw new InvalidFormat("Truncated JPEG 2000 codestream header");
            }
            partial = true;
            cs.put("incomplete", true);
            warnings.add("The codestream main header is truncated");
        }
        if (!siz) {
            throw new InvalidFormat("JPEG 2000 codestream has no SIZ marker");
        }
        if (!cod && !partial) {
            warnings.add("The codestream main header has no COD marker");
        }
        if (!finished && !cs.containsKey("incomplete") && !partial) {
            warnings.add("The codestream has no tile part");
        }
        cs.put("optionalMarkers", markersSummary(coc, qcc, rgn, tlm, plm, ppm, poc, crg, cap));
        if (!comments.isEmpty()) {
            cs.put("comments", comments);
        }
        codestream = cs;
    }

    private Map<String, Object> markersSummary(final int coc, final int qcc, final int rgn, final boolean tlm,
            final boolean plm, final boolean ppm, final boolean poc, final boolean crg, final boolean cap) {
        final Map<String, Object> m = new LinkedHashMap<>();
        m.put("COC", coc);
        m.put("QCC", qcc);
        m.put("RGN", rgn);
        m.put("TLM", tlm);
        m.put("PLM_PLT", plm);
        m.put("PPM", ppm);
        m.put("POC", poc);
        m.put("CRG", crg);
        m.put("CAP", cap);
        return m;
    }

    private void siz(final Map<String, Object> cs, final long pos, final int body) throws IOException {
        if (body < 36 + 3) {
            throw new InvalidFormat("Invalid JPEG 2000 SIZ marker");
        }
        final byte[] b = src.read(pos, Math.min(body, 36 + 3 * 16384));
        final int rsiz = u16(b, 0);
        final long xsiz = u32(b, 2), ysiz = u32(b, 6), xo = u32(b, 10), yo = u32(b, 14);
        final long xt = u32(b, 18), yt = u32(b, 22), xto = u32(b, 26), yto = u32(b, 30);
        final int csiz = u16(b, 34);
        if (csiz < 1 || csiz > 16384 || body != 36 + 3 * csiz || xsiz <= xo || ysiz <= yo || xt == 0 || yt == 0
                || xto > xo || yto > yo || xto + xt <= xo || yto + yt <= yo) {
            throw new InvalidFormat("Invalid JPEG 2000 SIZ values");
        }
        cs.put("width", xsiz - xo);
        cs.put("height", ysiz - yo);
        cs.put("gridSize", List.of(xsiz, ysiz));
        if (xo != 0 || yo != 0) {
            cs.put("imageOffset", List.of(xo, yo));
        }
        cs.put("tileSize", List.of(xt, yt));
        final long tiles = ((xsiz - xto + xt - 1) / xt) * ((ysiz - yto + yt - 1) / yt);
        cs.put("tiles", tiles);
        if (tiles > 65535) {
            warnings.add("The tile count exceeds the JPEG 2000 limit");
        }
        cs.put("components", csiz);
        final String profile = (rsiz & 0x4000) != 0 ? "HTJ2K (Part 15)" : switch (rsiz & 0x3fff) {
        case 0 -> "none";
        case 1 -> "Profile 0";
        case 2 -> "Profile 1";
        case 3 -> "Cinema 2K";
        case 4 -> "Cinema 4K";
        case 5 -> "Scalable Cinema 2K";
        case 6 -> "Scalable Cinema 4K";
        case 7 -> "Long-term storage";
        default -> "code " + rsiz;
        };
        cs.put("profile", profile);
        final var comps = new ArrayList<Map<String, Object>>();
        boolean uniform = true;
        int first = -1;
        for (int i = 0; i < csiz; i++) {
            final int s = b[36 + 3 * i] & 255;
            final int dx = b[37 + 3 * i] & 255, dy = b[38 + 3 * i] & 255;
            if (i == 0) {
                first = s;
            }
            uniform &= s == first;
            if (comps.size() < MAX_COMPONENTS) {
                final Map<String, Object> c = new LinkedHashMap<>();
                c.put("precision", (s & 0x7f) + 1);
                c.put("signed", (s & 0x80) != 0);
                c.put("subsampling", List.of(dx, dy));
                comps.add(c);
            }
        }
        if (csiz > MAX_COMPONENTS) {
            cs.put("componentsListed", comps.size());
        }
        cs.put("componentList", comps);
        cs.put("typeName",
                (uniform ? ((first & 0x80) != 0 ? "int" : "uint") + ((first & 0x7f) + 1) : "mixed") + "x" + csiz);
    }

    private void cod(final Map<String, Object> cs, final long pos, final int body) throws IOException {
        if (body < 10) {
            throw new InvalidFormat("Invalid JPEG 2000 COD marker");
        }
        final byte[] b = src.read(pos, Math.min(body, 10 + 33));
        final int scod = b[0] & 255;
        final int prog = b[1] & 255;
        final int layers = u16(b, 2);
        final int mct = b[4] & 255;
        final int levels = b[5] & 255;
        if (levels > 32 || layers == 0) {
            throw new InvalidFormat("Invalid JPEG 2000 COD values");
        }
        final int xcb = (b[6] & 15) + 2, ycb = (b[7] & 15) + 2;
        if (xcb > 10 || ycb > 10 || xcb + ycb > 12) {
            warnings.add("Invalid code-block size");
        }
        final int style = b[8] & 255;
        final int transform = b[9] & 255;
        cs.put("progressionOrder", prog < PROGRESSION.length ? PROGRESSION[prog] : "code " + prog);
        cs.put("layers", layers);
        cs.put("multipleComponentTransform", mct != 0);
        cs.put("decompositionLevels", levels);
        cs.put("resolutionLevels", levels + 1);
        cs.put("codeBlock", List.of(1 << Math.min(xcb, 20), 1 << Math.min(ycb, 20)));
        cs.put("transform",
                transform == 0 ? "9-7 irreversible" : transform == 1 ? "5-3 reversible" : "code " + transform);
        cs.put("lossless", transform == 1);
        final var styles = new ArrayList<String>();
        final String[] names = { "selective arithmetic bypass", "reset context probabilities",
                "termination on each pass", "vertically causal context", "predictable termination",
                "segmentation symbols", "high throughput" };
        for (int i = 0; i < names.length; i++) {
            if ((style & (1 << i)) != 0) {
                styles.add(names[i]);
            }
        }
        cs.put("codeBlockStyle", styles);
        cs.put("userDefinedPrecincts", (scod & 1) != 0);
        cs.put("sop", (scod & 2) != 0);
        cs.put("eph", (scod & 4) != 0);
        if ((scod & 1) != 0 && body >= 10 + levels + 1 && b.length >= 10 + levels + 1) {
            final int p = b[10] & 255;
            cs.put("precinctSizeLowestResolution", List.of(1 << (p & 15), 1 << (p >> 4)));
        }
        if ((style & 0x40) != 0 && cs.get("profile") instanceof String s && !s.startsWith("HTJ2K")) {
            cs.put("profile", s + " (HT code-blocks)");
        }
    }
}
