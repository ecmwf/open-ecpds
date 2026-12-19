// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import ecmwf.common.grib.GribIndexWriter.PayloadSkipper;

/** Reads classic NetCDF headers or delegates HDF5 metadata to the isolated worker. */
final class NetcdfInspectionScanner implements InspectionScanner {
    private static final int MAX_ITEMS = 4096;
    private static final int MAX_NAME_BYTES = 4096;
    private static final int MAX_ATTRIBUTE_BYTES = 16384;
    private static final int MAX_VALUES = 1024;
    private static final long MAX_READ_BYTES = 8L * 1024 * 1024;
    private static final long MAX_CAPTURE_BYTES = 1024 * 1024;

    @Override
    public void scan(final InputStream input, final Consumer consumer) throws IOException {
        final var reader = new Reader(input);
        final byte[] magic = reader.bytes(4);
        if (magic[0] == (byte) 0x89 && magic[1] == 'H' && magic[2] == 'D' && magic[3] == 'F') {
            final byte[] rest = reader.bytes(4);
            if (rest[0] == 13 && rest[1] == 10 && rest[2] == 26 && rest[3] == 10) {
                HdfInspectionScanner.scan(input, consumer);
                return;
            }
        }
        if (magic[0] != 'C' || magic[1] != 'D' || magic[2] != 'F') {
            if (input instanceof InspectionSeekable seekable && HdfInspectionScanner.hasUserBlock(input, seekable)) {
                HdfInspectionScanner.scan(input, consumer);
                return;
            }
            throw new UnsupportedFormat("Unrecognized NetCDF or HDF5 format");
        }
        final int version = Byte.toUnsignedInt(magic[3]);
        if (version != 1 && version != 2 && version != 5) {
            throw new UnsupportedFormat("Unsupported NetCDF classic format version");
        }
        reader.wide = version == 5;
        final String format = switch (version) {
        case 1 -> "CDF-1";
        case 2 -> "CDF-2";
        default -> "CDF-5";
        };
        final long records = reader.number(true);
        final var dimensions = new ArrayList<Map<String, Object>>();
        final int dimensionCount = reader.listCount(10);
        boolean unlimitedSeen = false;
        for (int i = 0; i < dimensionCount; i++) {
            final String name = reader.name();
            final long size = reader.number(false);
            final boolean unlimited = size == 0;
            if (unlimited && unlimitedSeen) {
                throw new InvalidFormat("Multiple unlimited NetCDF dimensions");
            }
            unlimitedSeen |= unlimited;
            final Map<String, Object> dimension = new LinkedHashMap<>();
            dimension.put("name", name);
            dimension.put("length", unlimited ? (records < 0 ? null : records) : size);
            dimension.put("unlimited", unlimited);
            dimensions.add(dimension);
        }
        final var globalAttributes = reader.attributes();
        final int variableCount = reader.listCount(11);
        final var variables = new ArrayList<Map<String, Object>>();
        final var observations = new ArrayList<Observation>();
        final var coordinates = new ArrayList<Coordinate>();
        for (int i = 0; i < variableCount; i++) {
            final String name = reader.name();
            final int rank = reader.count();
            final var shape = new ArrayList<String>(rank);
            long elements = 1;
            boolean record = false;
            for (int j = 0; j < rank; j++) {
                final long index = reader.number(false);
                if (index >= dimensionCount) {
                    throw new InvalidFormat("Invalid NetCDF dimension reference");
                }
                final var dimension = dimensions.get((int) index);
                if (j != 0 && Boolean.TRUE.equals(dimension.get("unlimited"))) {
                    throw new InvalidFormat("Unlimited dimension is not first");
                }
                shape.add((String) dimension.get("name"));
                if (dimension.get("length") instanceof Long length
                        && !Boolean.TRUE.equals(dimension.get("unlimited"))) {
                    elements = elements > CoordinateExtent.MAX_VALUES ? elements : elements * length;
                } else {
                    record = true;
                }
            }
            final var attributes = reader.attributes();
            final Type type = reader.type();
            final long size = reader.number(false);
            final long begin = version == 1 ? reader.u32() : reader.nonNegative64();
            final Map<String, Object> metadata = new LinkedHashMap<>();
            metadata.put("name", name);
            metadata.put("type", type.label);
            metadata.put("dimensions", shape);
            metadata.put("attributes", attributes);
            metadata.put("storedSize", size);
            metadata.put("dataOffset", begin);
            final var role = CoordinateExtent.role(name, text(attributes, "units"), text(attributes, "standard_name"));
            if (role != null && !record && rank >= 1 && rank <= 2 && elements <= CoordinateExtent.MAX_VALUES) {
                coordinates.add(new Coordinate(role, name, type, elements, attributes, begin));
            }
            final Map<String, Object> variable = new LinkedHashMap<>();
            variable.put("index", i + 1);
            variable.put("metadata", metadata);
            variables.add(variable);
            observations.add(new Observation(
                    Map.of("format", format, "kind", "variable", "name", name, "type", type.label), "supported"));
        }
        final Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("format", format);
        metadata.put("recordCount", records < 0 ? null : records);
        metadata.put("streamingRecordCount", records < 0);
        metadata.put("dimensions", dimensions);
        metadata.put("attributes", globalAttributes);
        metadata.put("headerBytes", reader.position);
        metadata.put("scope", "header metadata and the latitude and longitude coordinate variables; other variable data"
                + " are not inspected");
        if (!coordinates.isEmpty() && input instanceof InspectionSeekable seekable) {
            final var extent = coordinateExtent(input, seekable, coordinates);
            if (extent != null) {
                metadata.put("coordinateExtent", extent);
            }
        }
        final Map<String, Object> record = new LinkedHashMap<>();
        record.put("metadata", metadata);
        record.put("fields", variables);
        if (observations.isEmpty()) {
            observations.add(new Observation(Map.of("format", format, "kind", "dataset"), "supported"));
        }
        if (reader.omittedAttribute || records < 0) {
            observations.replaceAll(item -> new Observation(item.identity(), "unknown"));
        }
        consumer.accept(record, observations);
        if (reader.omittedAttribute) {
            throw new Partial("Some NetCDF attributes exceed inspection capture limits");
        }
        if (records < 0) {
            throw new Partial("Streaming NetCDF record count is not available from the header");
        }
    }

    private record Type(String label, int size) {
    }

    /** A latitude or longitude variable stored in the data section, small enough to be read. */
    private record Coordinate(CoordinateExtent.Role role, String name, Type type, long elements,
            List<Map<String, Object>> attributes, long begin) {
    }

    /** The largest number of bytes read for one coordinate variable. */
    private static final int MAX_COORDINATE_BYTES = 2 * 1024 * 1024;

    private static Object attribute(final List<Map<String, Object>> attributes, final String name) {
        for (final var attribute : attributes) {
            if (name.equals(attribute.get("name"))) {
                if (attribute.get("value") instanceof String text) {
                    return text.trim();
                }
                if (attribute.get("values") instanceof List<?> values && !values.isEmpty()) {
                    return values.get(0);
                }
            }
        }
        return null;
    }

    private static String text(final List<Map<String, Object>> attributes, final String name) {
        return attribute(attributes, name) instanceof String text ? text : null;
    }

    private static double number(final List<Map<String, Object>> attributes, final String name, final double fallback) {
        return attribute(attributes, name) instanceof Number number ? number.doubleValue() : fallback;
    }

    /**
     * Reads the first latitude and longitude variables of the data section (unpacked with scale_factor and add_offset,
     * fill values skipped) and computes the extent they cover. Anything unusual gives no extent, never an error.
     */
    private static Map<String, Object> coordinateExtent(final InputStream input, final InspectionSeekable seekable,
            final List<Coordinate> candidates) {
        try {
            CoordinateExtent.Axis latitude = null;
            CoordinateExtent.Axis longitude = null;
            for (final var candidate : candidates) {
                final boolean isLatitude = candidate.role() == CoordinateExtent.Role.LATITUDE;
                if (isLatitude ? latitude != null : longitude != null) {
                    continue;
                }
                final var axis = read(input, seekable, candidate);
                if (isLatitude) {
                    latitude = axis;
                } else {
                    longitude = axis;
                }
            }
            return CoordinateExtent.result(latitude, longitude);
        } catch (final IOException | RuntimeException unavailable) {
            return null;
        }
    }

    private static CoordinateExtent.Axis read(final InputStream input, final InspectionSeekable seekable,
            final Coordinate candidate) throws IOException {
        final var type = candidate.type().label();
        if (!List.of("short", "int", "float", "double").contains(type)
                || candidate.elements() * candidate.type().size() > MAX_COORDINATE_BYTES) {
            return null;
        }
        seekable.seek(candidate.begin());
        final byte[] data = input.readNBytes((int) (candidate.elements() * candidate.type().size()));
        if (data.length != candidate.elements() * candidate.type().size()) {
            return null;
        }
        final var scale = number(candidate.attributes(), "scale_factor", 1);
        final var offset = number(candidate.attributes(), "add_offset", 0);
        final var fill = number(candidate.attributes(), "_FillValue", Double.NaN);
        final var missing = number(candidate.attributes(), "missing_value", Double.NaN);
        final var axis = new CoordinateExtent.Axis(candidate.name());
        final var buffer = ByteBuffer.wrap(data);
        for (long i = 0; i < candidate.elements(); i++) {
            final double raw = switch (type) {
            case "short" -> buffer.getShort();
            case "int" -> buffer.getInt();
            case "float" -> buffer.getFloat();
            default -> buffer.getDouble();
            };
            axis.add(raw == fill || raw == missing ? Double.NaN : raw * scale + offset);
        }
        return axis;
    }

    private static final class Reader {
        private final InputStream input;
        private long position;
        private long readBytes;
        private long capturedBytes;
        private int items;
        private boolean wide;
        private boolean omittedAttribute;

        Reader(final InputStream input) {
            this.input = input;
        }

        byte[] bytes(final int count) throws IOException {
            if (count < 0 || count > MAX_READ_BYTES - readBytes) {
                throw new Partial("NetCDF header exceeds inspection read limit");
            }
            final byte[] result = new byte[count];
            int done = 0;
            while (done < count) {
                final int n = input.read(result, done, count - done);
                if (n < 0) {
                    throw new InvalidFormat("Truncated NetCDF header");
                }
                if (n == 0) {
                    final int value = input.read();
                    if (value < 0) {
                        throw new InvalidFormat("Truncated NetCDF header");
                    }
                    result[done++] = (byte) value;
                    position++;
                    readBytes++;
                } else {
                    done += n;
                    position += n;
                    readBytes += n;
                }
            }
            return result;
        }

        long u32() throws IOException {
            return Integer.toUnsignedLong(ByteBuffer.wrap(bytes(4)).getInt());
        }

        long nonNegative64() throws IOException {
            final long value = ByteBuffer.wrap(bytes(8)).getLong();
            if (value < 0) {
                throw new Partial("NetCDF header value exceeds supported 64-bit range");
            }
            return value;
        }

        long number(final boolean streaming) throws IOException {
            if (!wide) {
                final long value = u32();
                return streaming && value == 0xffff_ffffL ? -1 : value;
            }
            final long value = ByteBuffer.wrap(bytes(8)).getLong();
            if (streaming && value == -1) {
                return -1;
            }
            if (value < 0) {
                throw new Partial("NetCDF header value exceeds supported 64-bit range");
            }
            return value;
        }

        int count() throws IOException {
            final long value = number(false);
            if (value > MAX_ITEMS || value > MAX_ITEMS - items) {
                throw new Partial("NetCDF header has too many elements");
            }
            items += (int) value;
            return (int) value;
        }

        int listCount(final int tag) throws IOException {
            final long actual = u32();
            if (actual == 0) {
                if (number(false) != 0) {
                    throw new InvalidFormat("Invalid absent NetCDF list");
                }
                return 0;
            }
            if (actual != tag) {
                throw new InvalidFormat("Invalid NetCDF list tag");
            }
            return count();
        }

        String name() throws IOException {
            final long length = number(false);
            if (length == 0) {
                throw new InvalidFormat("Empty NetCDF name");
            }
            if (length > MAX_NAME_BYTES || length > MAX_CAPTURE_BYTES - capturedBytes) {
                throw new Partial("NetCDF names exceed inspection limit");
            }
            capturedBytes += length;
            final String value;
            try {
                value = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                        .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes((int) length)))
                        .toString();
            } catch (final CharacterCodingException invalid) {
                throw new InvalidFormat("Invalid UTF-8 in NetCDF name");
            }
            padding(length);
            return value;
        }

        Type type() throws IOException {
            final long code = u32();
            if (!wide && code > 6) {
                throw new UnsupportedFormat("Unsupported NetCDF classic data type");
            }
            return switch ((int) code) {
            case 1 -> new Type("byte", 1);
            case 2 -> new Type("char", 1);
            case 3 -> new Type("short", 2);
            case 4 -> new Type("int", 4);
            case 5 -> new Type("float", 4);
            case 6 -> new Type("double", 8);
            case 7 -> new Type("ubyte", 1);
            case 8 -> new Type("ushort", 2);
            case 9 -> new Type("uint", 4);
            case 10 -> new Type("int64", 8);
            case 11 -> new Type("uint64", 8);
            default -> throw new UnsupportedFormat("Unsupported NetCDF data type");
            };
        }

        List<Map<String, Object>> attributes() throws IOException {
            final int count = listCount(12);
            final var attributes = new ArrayList<Map<String, Object>>(count);
            for (int i = 0; i < count; i++) {
                final String name = name();
                final Type type = type();
                final long values = number(false);
                if (values > (Long.MAX_VALUE - 3) / type.size) {
                    throw new Partial("NetCDF attribute size exceeds supported range");
                }
                final long length = values * type.size;
                final Map<String, Object> attribute = new LinkedHashMap<>();
                attribute.put("name", name);
                attribute.put("type", type.label);
                attribute.put("count", values);
                if (length > MAX_ATTRIBUTE_BYTES || values > MAX_VALUES && !type.label.equals("char")
                        || length > MAX_CAPTURE_BYTES - capturedBytes) {
                    skip(length);
                    attribute.put("omitted", "attribute exceeds inspection capture limit");
                    omittedAttribute = true;
                } else {
                    capturedBytes += length;
                    final byte[] data = bytes((int) length);
                    if (type.label.equals("char")) {
                        // NC_CHAR may use an encoding other than UTF-8.
                        attribute.put("value", new String(data, StandardCharsets.ISO_8859_1));
                        attribute.put("encoding", "ISO-8859-1 byte mapping");
                    } else {
                        final var result = new ArrayList<Object>((int) values);
                        final ByteBuffer buffer = ByteBuffer.wrap(data);
                        for (int j = 0; j < values; j++) {
                            result.add(value(buffer, type.label));
                        }
                        attribute.put("values", result);
                    }
                }
                padding(length);
                attributes.add(attribute);
            }
            return attributes;
        }

        Object value(final ByteBuffer buffer, final String type) {
            return switch (type) {
            case "byte" -> buffer.get();
            case "ubyte" -> Byte.toUnsignedInt(buffer.get());
            case "short" -> buffer.getShort();
            case "ushort" -> Short.toUnsignedInt(buffer.getShort());
            case "int" -> buffer.getInt();
            case "uint" -> Integer.toUnsignedLong(buffer.getInt());
            case "int64" -> buffer.getLong();
            case "uint64" -> Long.toUnsignedString(buffer.getLong());
            case "float" -> {
                final float number = buffer.getFloat();
                yield Float.isFinite(number) ? number : Float.toString(number);
            }
            default -> {
                final double number = buffer.getDouble();
                yield Double.isFinite(number) ? number : Double.toString(number);
            }
            };
        }

        void padding(final long length) throws IOException {
            bytes((int) ((4 - (length & 3)) & 3));
        }

        void skip(final long length) throws IOException {
            long remaining = length;
            if (input instanceof PayloadSkipper skipper) {
                int attempts = 0;
                while (remaining > 0) {
                    if (++attempts > MAX_ITEMS) {
                        throw new Partial("NetCDF attribute skip exceeds inspection limit");
                    }
                    final long skipped = skipper.skipPayload(remaining);
                    if (skipped <= 0 || skipped > remaining) {
                        throw new InvalidFormat("Truncated NetCDF attribute");
                    }
                    if (skipped > Long.MAX_VALUE - position) {
                        throw new Partial("NetCDF header offset exceeds supported range");
                    }
                    remaining -= skipped;
                    position += skipped;
                }
                return;
            }
            while (remaining > 0) {
                final int n = (int) Math.min(remaining, 8192);
                bytes(n);
                remaining -= n;
            }
        }
    }
}
