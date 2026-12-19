// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * ODIM_H5 radar metadata, derived from the structural metadata returned by the isolated HDF5 worker; no dataset values
 * are read and no second extraction mechanism is used.
 */
final class OdimInspectionScanner implements InspectionScanner {
    private static final byte[] SIGNATURE = { (byte) 0x89, 'H', 'D', 'F', 13, 10, 26, 10 };
    private static final int MAX_TEXT = 256;
    private static final int MAX_LIST = 16;
    private static final int MAX_HOW = 64;
    private static final int MAX_DATASETS = 512;
    private static final int MAX_ARRAYS = 64;
    private static final Map<String, String> OBJECTS = Map.ofEntries(Map.entry("PVOL", "Polar volume"),
            Map.entry("CVOL", "Cartesian volume"), Map.entry("SCAN", "Polar scan"),
            Map.entry("RAY", "Single polar ray"), Map.entry("AZIM", "Azimuthal object"),
            Map.entry("ELEV", "Elevational object"), Map.entry("IMAGE", "2-D cartesian image"),
            Map.entry("COMP", "Cartesian composite image(s)"), Map.entry("XSEC", "2-D vertical cross section(s)"),
            Map.entry("VP", "1-D vertical profile"), Map.entry("PIC", "Embedded graphical image"));

    @Override
    public void scan(final InputStream input, final Consumer consumer) throws IOException {
        if (!(input instanceof InspectionSeekable seekable)) {
            throw new UnsupportedFormat("ODIM inspection requires a seekable source");
        }
        if (!java.util.Arrays.equals(input.readNBytes(SIGNATURE.length), SIGNATURE)
                && !HdfInspectionScanner.hasUserBlock(input, seekable)) {
            throw new UnsupportedFormat("Not an HDF5 file");
        }
        HdfInspectionScanner.scan(input, (record, observations) -> transform(record, observations, consumer));
    }

    /** Converts the HDF5 worker result into the ODIM record. */
    static void transform(final Map<String, Object> record, final List<Observation> observations,
            final Consumer consumer) throws IOException {
        if (!(record.get("metadata") instanceof Map<?, ?> root)) {
            throw new InvalidFormat("Invalid HDF5 metadata");
        }
        final Map<String, Map<String, Object>> groups = new HashMap<>();
        groups.put("/", attributes(root.get("attributes")));
        if (root.get("groups") instanceof List<?> list) {
            for (final Object item : list) {
                if (item instanceof Map<?, ?> group && group.get("path") instanceof String path) {
                    groups.put(path, attributes(group.get("attributes")));
                }
            }
        }
        final Map<String, Object> rootAttributes = groups.get("/");
        final String conventions = text(rootAttributes.get("Conventions"));
        final Map<String, Object> what = groups.getOrDefault("/what", Map.of());
        if (!(conventions != null && conventions.startsWith("ODIM_H5")) && !what.containsKey("object")) {
            throw new UnsupportedFormat("The HDF5 file is not an ODIM_H5 radar file");
        }
        final Map<String, String> metadata = new LinkedHashMap<>();
        metadata.put("format", "ODIM_H5");
        if (conventions != null) {
            metadata.put("conventions", conventions);
            final int slash = conventions.indexOf('/');
            if (slash >= 0 && conventions.length() > slash + 2 && conventions.charAt(slash + 1) == 'V') {
                metadata.put("conventionsVersion", conventions.substring(slash + 2).replace('_', '.'));
            }
        }
        final String object = text(what.get("object"));
        if (object != null) {
            metadata.put("object", object);
            if (OBJECTS.containsKey(object)) {
                metadata.put("objectDescription", OBJECTS.get(object));
            }
        }
        put(metadata, "odimVersion", what.get("version"));
        final String source = text(what.get("source"));
        if (source != null) {
            metadata.put("source", source);
            int parts = 0;
            for (final String part : source.split(",", 17)) {
                final int colon = part.indexOf(':');
                if (colon > 0 && colon < 12 && parts++ < 16) {
                    metadata.put("source." + part.substring(0, colon).trim(), part.substring(colon + 1).trim());
                }
            }
        }
        final String nominal = iso(text(what.get("date")), text(what.get("time")));
        if (nominal != null) {
            metadata.put("nominalTime", nominal);
        }
        final Map<String, Object> where = groups.getOrDefault("/where", Map.of());
        for (final String key : List.of("lat", "lon", "height")) {
            put(metadata, key, where.get(key));
        }
        for (final String key : List.of("xsize", "ysize", "xscale", "yscale", "projdef")) {
            put(metadata, key, where.get(key));
        }
        // Corner coordinates of a cartesian image or composite (used by the map viewer).
        for (final String corner : List.of("LL", "UL", "UR", "LR")) {
            put(metadata, corner + "_lon", where.get(corner + "_lon"));
            put(metadata, corner + "_lat", where.get(corner + "_lat"));
        }
        final Map<String, Object> how = groups.getOrDefault("/how", Map.of());
        int taken = 0;
        for (final var entry : how.entrySet()) {
            if (taken++ >= MAX_HOW) {
                metadata.put("howTruncated", "true");
                break;
            }
            put(metadata, "how." + entry.getKey(), entry.getValue());
        }
        // Datasets and their data arrays.
        final TreeMap<Integer, String> datasets = new TreeMap<>();
        for (final String path : groups.keySet()) {
            final int number = indexed(path, "/dataset");
            if (number >= 0 && path.equals("/dataset" + number)) {
                datasets.put(number, path);
            }
        }
        final Map<Integer, Map<String, List<String>>> arrays = new HashMap<>();
        final List<?> variables = record.get("fields") instanceof List<?> f ? f : List.of();
        for (final Object item : variables) {
            if (item instanceof Map<?, ?> field && field.get("metadata") instanceof Map<?, ?> info
                    && info.get("name") instanceof String name && name.startsWith("/dataset")) {
                final String[] parts = name.split("/", 5);
                final int number = parts.length > 2 ? indexed("/" + parts[1], "/dataset") : -1;
                if (number >= 0) {
                    final StringBuilder dims = new StringBuilder();
                    if (info.get("dimensions") instanceof List<?> list) {
                        for (final Object d : list) {
                            if (d instanceof Map<?, ?> dm) {
                                dims.append(dims.length() > 0 ? "x" : "").append(dm.get("length"));
                            }
                        }
                    }
                    final String key = parts.length > 3 ? parts[2] : "(dataset)";
                    arrays.computeIfAbsent(number, n -> new TreeMap<>()).computeIfAbsent(key, k -> new ArrayList<>())
                            .add(limit(name.substring(name.lastIndexOf('/') + 1) + " " + info.get("type") + " [" + dims
                                    + "]"));
                }
            }
        }
        final List<Map<String, Object>> fields = new ArrayList<>();
        final List<Observation> result = new ArrayList<>();
        final boolean certain = observations.stream().noneMatch(o -> "unknown".equals(o.status()));
        final String status = certain ? "supported" : "unknown";
        metadata.put("datasetCount", Integer.toString(datasets.size()));
        for (final var dataset : datasets.entrySet()) {
            if (fields.size() >= MAX_DATASETS) {
                metadata.put("datasetsTruncated", "true");
                break;
            }
            final String base = dataset.getValue();
            final Map<String, String> info = new LinkedHashMap<>();
            info.put("name", base.substring(1));
            final Map<String, Object> dwhat = groups.getOrDefault(base + "/what", Map.of());
            final Map<String, Object> dwhere = groups.getOrDefault(base + "/where", Map.of());
            for (final String key : List.of("product", "prodpar")) {
                put(info, key, dwhat.get(key));
            }
            final String start = iso(text(dwhat.get("startdate")), text(dwhat.get("starttime")));
            final String endTime = iso(text(dwhat.get("enddate")), text(dwhat.get("endtime")));
            if (start != null) {
                info.put("start", start);
            }
            if (endTime != null) {
                info.put("end", endTime);
            }
            for (final String key : List.of("elangle", "nbins", "nrays", "rscale", "rstart", "a1gate", "xsize", "ysize",
                    "xscale", "yscale", "lat", "lon", "height")) {
                put(info, key, dwhere.get(key));
            }
            final List<String> quantities = new ArrayList<>();
            final Map<Integer, String> dataGroups = new TreeMap<>();
            for (final String path : groups.keySet()) {
                if (path.startsWith(base + "/data")) {
                    final String rest = path.substring(base.length());
                    final int number = indexed(rest, "/data");
                    if (number >= 0 && (rest.equals("/data" + number) || rest.startsWith("/data" + number + "/"))) {
                        dataGroups.put(number, base + "/data" + number);
                    }
                }
            }
            int shown = 0;
            for (final var data : dataGroups.entrySet()) {
                final Map<String, Object> dataWhat = groups.getOrDefault(data.getValue() + "/what", Map.of());
                final String quantity = text(dataWhat.get("quantity"));
                if (quantity != null && !quantities.contains(quantity) && quantities.size() < MAX_ARRAYS) {
                    quantities.add(quantity);
                    result.add(new Observation(identity(object, text(dwhat.get("product")), quantity), status));
                }
                if (shown++ < MAX_ARRAYS) {
                    final StringBuilder line = new StringBuilder();
                    for (final String key : List.of("quantity", "gain", "offset", "nodata", "undetect")) {
                        final String value = text(dataWhat.get(key));
                        if (value != null) {
                            line.append(line.length() > 0 ? " " : "").append(key).append('=').append(value);
                        }
                    }
                    final List<String> described = arrays.getOrDefault(dataset.getKey(), Map.of())
                            .getOrDefault("data" + data.getKey(), List.of());
                    line.append(line.length() > 0 ? "; " : "").append(String.join(", ", described));
                    info.put("data" + data.getKey(), limit(line.toString()));
                }
            }
            info.put("dataCount", Integer.toString(dataGroups.size()));
            if (!quantities.isEmpty()) {
                info.put("quantities", String.join(",", quantities));
            }
            if (quantities.isEmpty()) {
                result.add(new Observation(identity(object, text(dwhat.get("product")), null), status));
            }
            final Map<String, Object> field = new LinkedHashMap<>();
            field.put("index", dataset.getKey());
            field.put("metadata", info);
            fields.add(field);
        }
        if (result.isEmpty()) {
            result.add(new Observation(identity(object, null, null), status));
        }
        metadata.put("limitations", "Structural metadata only (attributes and array shapes); data values are not "
                + "read; at most 4096 HDF5 elements are captured");
        final Map<String, Object> out = new LinkedHashMap<>();
        out.put("metadata", metadata);
        out.put("fields", fields);
        consumer.accept(out, result);
    }

    private static Map<String, String> identity(final String object, final String product, final String quantity) {
        final Map<String, String> identity = new LinkedHashMap<>();
        identity.put("format", "ODIM_H5");
        if (object != null) {
            identity.put("object", object);
        }
        if (product != null) {
            identity.put("product", product);
        }
        if (quantity != null) {
            identity.put("quantity", quantity);
        }
        return identity;
    }

    /** Parses the digits following the prefix in "/prefixN" (optionally followed by more path); -1 if none. */
    private static int indexed(final String path, final String prefix) {
        if (!path.startsWith(prefix)) {
            return -1;
        }
        int end = prefix.length();
        int value = 0;
        while (end < path.length() && path.charAt(end) >= '0' && path.charAt(end) <= '9' && end - prefix.length() < 6) {
            value = value * 10 + path.charAt(end) - '0';
            end++;
        }
        return end == prefix.length() ? -1 : value;
    }

    private static Map<String, Object> attributes(final Object list) {
        final Map<String, Object> result = new LinkedHashMap<>();
        if (list instanceof List<?> items) {
            for (final Object item : items) {
                if (item instanceof Map<?, ?> attribute && attribute.get("name") instanceof String name
                        && attribute.get("values") instanceof List<?> values && !values.isEmpty()) {
                    result.put(name, values.size() == 1 ? values.get(0) : values);
                }
            }
        }
        return result;
    }

    private static String text(final Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof List<?> list) {
            final StringBuilder out = new StringBuilder();
            int count = 0;
            for (final Object item : list) {
                if (count++ == MAX_LIST) {
                    out.append(",...");
                    break;
                }
                out.append(count > 1 ? "," : "").append(item);
            }
            return limit(out.toString());
        }
        return limit(String.valueOf(value));
    }

    private static String limit(final String value) {
        return value.length() <= MAX_TEXT ? value : value.substring(0, MAX_TEXT);
    }

    private static void put(final Map<String, String> target, final String key, final Object value) {
        final String text = text(value);
        if (text != null) {
            target.put(key, text);
        }
    }

    private static boolean digits(final String value, final int length) {
        if (value == null || value.length() != length) {
            return false;
        }
        for (int i = 0; i < length; i++) {
            if (value.charAt(i) < '0' || value.charAt(i) > '9') {
                return false;
            }
        }
        return true;
    }

    /** ODIM date (YYYYMMDD) and time (HHMMSS) as an ISO-8601 UTC timestamp, or null. */
    private static String iso(final String date, final String time) {
        if (!digits(date, 8)) {
            return null;
        }
        final String day = date.substring(0, 4) + "-" + date.substring(4, 6) + "-" + date.substring(6, 8);
        return digits(time, 6)
                ? day + "T" + time.substring(0, 2) + ":" + time.substring(2, 4) + ":" + time.substring(4, 6) + "Z"
                : day;
    }
}
