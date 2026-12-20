// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import ecmwf.common.technical.Cnf;

/** ESRI shapefile main file (.shp): header and per-type record tally. Attributes, CRS and index files are not read. */
final class ShapefileInspectionScanner implements InspectionScanner {
    private static final long SEEK_THRESHOLD = 64 * 1024;

    static String typeName(final int type) {
        return switch (type) {
        case 0 -> "Null";
        case 1 -> "Point";
        case 3 -> "PolyLine";
        case 5 -> "Polygon";
        case 8 -> "MultiPoint";
        case 11 -> "PointZ";
        case 13 -> "PolyLineZ";
        case 15 -> "PolygonZ";
        case 18 -> "MultiPointZ";
        case 21 -> "PointM";
        case 23 -> "PolyLineM";
        case 25 -> "PolygonM";
        case 28 -> "MultiPointM";
        case 31 -> "MultiPatch";
        default -> null;
        };
    }

    private static int minContent(final int type) {
        return switch (type) {
        case 1 -> 20;
        case 21 -> 28;
        case 11 -> 36;
        case 8, 18, 28 -> 40;
        case 3, 5, 23, 25, 13, 15 -> 44;
        default -> 4;
        };
    }

    private static Object coordinate(final double v) {
        return Double.isNaN(v) || Double.isInfinite(v) || v < -1e38 ? null : (Object) v;
    }

    private InputStream in;
    private long position;

    private boolean fill(final byte[] target, final int length) throws IOException {
        int done = 0;
        while (done < length) {
            if (Thread.currentThread().isInterrupted()) {
                throw new IOException("Inspection interrupted");
            }
            final int n = in.read(target, done, length - done);
            if (n < 0) {
                return false;
            }
            done += n;
        }
        position += length;
        return true;
    }

    @Override
    public InspectionScanner instance() {
        return new ShapefileInspectionScanner();
    }

    @Override
    public void scan(final InputStream input, final Consumer consumer) throws IOException {
        final long maxRecords = Math.max(1, Cnf.at("Inspection", "shapefileMaxRecords", 5_000_000L));
        final long maxFetch = Math.max(1024, Cnf.at("Inspection", "shapefileMaxFetchBytes", 32L * 1024 * 1024));
        in = input;
        position = 0;
        final var seekable = input instanceof InspectionSeekable s ? s : null;
        final byte[] head = new byte[100];
        if (!fill(head, 4) || head[0] != 0 || head[1] != 0 || head[2] != 0x27 || head[3] != 0x0A) {
            throw new UnsupportedFormat("Not a shapefile (missing file code 9994)");
        }
        final byte[] rest = new byte[96];
        if (!fill(rest, 96)) {
            throw new InvalidFormat("Truncated shapefile header");
        }
        System.arraycopy(rest, 0, head, 4, 96);
        final var be = ByteBuffer.wrap(head).order(ByteOrder.BIG_ENDIAN);
        final var le = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN);
        final long declared = Integer.toUnsignedLong(be.getInt(24)) * 2;
        final int version = le.getInt(28);
        final int shapeType = le.getInt(32);
        if (version != 1000) {
            throw new UnsupportedFormat("Unsupported shapefile version");
        }
        final String typeName = typeName(shapeType);
        if (typeName == null) {
            throw new InvalidFormat("Unknown shapefile shape type");
        }
        final long actual = seekable != null && seekable.length() > 0 ? seekable.length() : -1;
        long limit = declared;
        boolean lengthMismatch = false;
        if (declared < 100) {
            throw new InvalidFormat("Invalid shapefile length");
        }
        if (actual >= 0 && actual != declared) {
            lengthMismatch = true;
            limit = Math.min(declared, actual);
        }
        final Map<Integer, long[]> tally = new TreeMap<>();
        long records = 0;
        long sequenceErrors = 0;
        long typeMismatches = 0;
        long shortRecords = 0;
        String stop = null; // "records", "fetch", "invalid", "truncated"
        final byte[] rec = new byte[12];
        while (position < limit) {
            if ((records & 1023) == 0 && Thread.currentThread().isInterrupted()) {
                throw new IOException("Inspection interrupted");
            }
            if (records >= maxRecords) {
                stop = "records";
                break;
            }
            final long used = seekable != null ? seekable.fetched() : position;
            if (used > maxFetch) {
                stop = "fetch";
                break;
            }
            if (limit - position < 12) {
                stop = "invalid";
                break;
            }
            if (!fill(rec, 12)) {
                stop = "truncated";
                break;
            }
            final var r = ByteBuffer.wrap(rec).order(ByteOrder.BIG_ENDIAN);
            final long number = Integer.toUnsignedLong(r.getInt(0));
            final long words = Integer.toUnsignedLong(r.getInt(4));
            final long content = words * 2;
            final int type = ByteBuffer.wrap(rec, 8, 4).order(ByteOrder.LITTLE_ENDIAN).getInt();
            final long end = Math.addExact(position - 4, content);
            if (content < 4 || end > limit) {
                stop = "invalid";
                break;
            }
            if (number != records + 1) {
                sequenceErrors++;
            }
            if (typeName(type) == null || type != 0 && type != shapeType) {
                typeMismatches++;
            }
            if (content < minContent(type)) {
                shortRecords++;
            }
            tally.computeIfAbsent(type, k -> new long[1])[0]++;
            records++;
            final long skip = end - position;
            if (skip > 0) {
                if (seekable != null && skip > SEEK_THRESHOLD) {
                    seekable.seek(end);
                    position = end;
                } else {
                    final byte[] sink = new byte[(int) Math.min(skip, 8192)];
                    long left = skip;
                    while (left > 0) {
                        final int n = (int) Math.min(left, sink.length);
                        if (!fill(sink, n)) {
                            stop = "truncated";
                            break;
                        }
                        left -= n;
                    }
                    if (stop != null) {
                        break;
                    }
                }
            }
        }
        if (stop == null && actual >= 0 && actual < declared) {
            stop = "truncated";
        }
        final boolean complete = stop == null;
        final Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("format", "ESRI Shapefile");
        metadata.put("version", version);
        metadata.put("shapeType", typeName);
        metadata.put("fileBytesDeclared", declared);
        if (actual >= 0) {
            metadata.put("fileBytes", actual);
        }
        metadata.put("lengthMismatch", lengthMismatch);
        final Map<String, Object> bbox = new LinkedHashMap<>();
        bbox.put("xmin", coordinate(le.getDouble(36)));
        bbox.put("ymin", coordinate(le.getDouble(44)));
        bbox.put("xmax", coordinate(le.getDouble(52)));
        bbox.put("ymax", coordinate(le.getDouble(60)));
        bbox.put("zmin", coordinate(le.getDouble(68)));
        bbox.put("zmax", coordinate(le.getDouble(76)));
        bbox.put("mmin", coordinate(le.getDouble(84)));
        bbox.put("mmax", coordinate(le.getDouble(92)));
        metadata.put("bbox", bbox);
        metadata.put("recordCount", records);
        metadata.put("recordCountExact", complete);
        if (!complete && "records".equals(stop) || "fetch".equals(stop)) {
            if (position > 100 && limit > 100) {
                metadata.put("recordCountEstimate", records * (limit - 100) / (position - 100));
            }
        }
        metadata.put("sequenceErrors", sequenceErrors);
        metadata.put("typeMismatches", typeMismatches);
        metadata.put("shortRecords", shortRecords);
        if (stop != null) {
            metadata.put("stoppedBecause", stop);
        }
        metadata.put("fetchedBytes", seekable != null ? seekable.fetched() : position);
        metadata.put("scope", "main .shp file only; attributes (.dbf), CRS (.prj) and index (.shx) are separate files "
                + "that are not read by this inspector");
        final var fields = new ArrayList<Map<String, Object>>();
        final var observations = new ArrayList<Observation>();
        int index = 0;
        final boolean unsure = !complete || sequenceErrors > 0 || typeMismatches > 0 || shortRecords > 0
                || lengthMismatch;
        for (final var e : tally.entrySet()) {
            final String name = typeName(e.getKey()) == null ? "Invalid" : typeName(e.getKey());
            final Map<String, Object> meta = new LinkedHashMap<>();
            meta.put("shapeType", name);
            meta.put("records", e.getValue()[0]);
            final Map<String, Object> field = new LinkedHashMap<>();
            field.put("index", ++index);
            field.put("metadata", meta);
            fields.add(field);
            observations.add(new Observation(Map.of("format", "shapefile", "shapeType", name),
                    unsure ? "unknown" : "supported"));
        }
        if (observations.isEmpty()) {
            observations.add(new Observation(Map.of("format", "shapefile", "shapeType", typeName),
                    unsure ? "unknown" : "supported"));
        }
        final Map<String, Object> record = new LinkedHashMap<>();
        record.put("metadata", metadata);
        record.put("fields", fields);
        consumer.accept(record, observations);
        if ("records".equals(stop) || "fetch".equals(stop)) {
            throw new Partial("Shapefile exceeds inspection limits; counts are partial");
        }
        if ("invalid".equals(stop) || "truncated".equals(stop)) {
            throw new InvalidFormat("Shapefile records are truncated or have invalid lengths");
        }
    }
}
