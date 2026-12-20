// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.JsonNode;

import ecmwf.common.technical.Cnf;

/**
 * Computes the geographic extent of a Zarr store from its one-dimensional latitude and longitude arrays (as written by
 * Anemoi, xarray and others) for the map viewer. This is the only place where the Zarr inspection reads chunks: a few
 * chunks of two small arrays, within byte limits, with the codecs of {@link ZarrCodecs}. Whatever cannot be read or
 * decoded gives no extent and never fails the inspection.
 */
final class ZarrCoordinates {
    /** An array of the store. */
    record Array(String path, JsonNode definition, JsonNode attributes) {
    }

    private static final Pattern V2_TYPE = Pattern.compile("^([<>|=])([fi])([248])$");
    private static final int MAX_CHUNKS = 16;
    private static final int MAX_DECODED_BYTES = 8 * 1024 * 1024;

    private final InspectionStore store;
    private final int version;
    private final long compressedLimit = Math.max(1024L,
            Cnf.at("Inspection", "zarrMaxCoordinateBytes", 4L * 1024 * 1024));
    private long compressed;

    private ZarrCoordinates(final InspectionStore store, final int version) {
        this.store = store;
        this.version = version;
    }

    /**
     * Computes the extent.
     *
     * @param store
     *            the store
     * @param version
     *            the Zarr format version (2 or 3)
     * @param arrays
     *            the arrays of the store
     *
     * @return the extent as in {@link CoordinateExtent#result}, or null
     */
    static Map<String, Object> extent(final InspectionStore store, final int version, final List<Array> arrays) {
        Array latitude = null;
        Array longitude = null;
        for (final var array : arrays) {
            if (candidate(array) == CoordinateExtent.Role.LATITUDE && latitude == null) {
                latitude = array;
            }
        }
        if (latitude == null) {
            return null;
        }
        for (final var array : arrays) {
            if (candidate(array) == CoordinateExtent.Role.LONGITUDE
                    && parent(array.path()).equals(parent(latitude.path()))) {
                longitude = array;
                break;
            }
        }
        if (longitude == null) {
            return null;
        }
        final var reader = new ZarrCoordinates(store, version);
        try {
            return CoordinateExtent.result(reader.axis(latitude), reader.axis(longitude));
        } catch (final IOException | RuntimeException unavailable) {
            return null;
        }
    }

    private static String parent(final String path) {
        final var slash = path.lastIndexOf('/');
        return slash < 0 ? "" : path.substring(0, slash);
    }

    private static String text(final JsonNode attributes, final String name) {
        return attributes != null && attributes.path(name).isTextual() ? attributes.path(name).asText() : null;
    }

    private static double number(final JsonNode attributes, final String name, final double fallback) {
        return attributes != null && attributes.path(name).isNumber() ? attributes.path(name).asDouble() : fallback;
    }

    private static CoordinateExtent.Role candidate(final Array array) {
        final var shape = array.definition().path("shape");
        if (!shape.isArray() || shape.size() != 1 || shape.get(0).asLong() <= 0
                || shape.get(0).asLong() > CoordinateExtent.MAX_VALUES) {
            return null;
        }
        final var name = array.path().substring(array.path().lastIndexOf('/') + 1);
        return CoordinateExtent.role(name, text(array.attributes(), "units"),
                text(array.attributes(), "standard_name"));
    }

    private CoordinateExtent.Axis axis(final Array array) throws IOException {
        final var definition = array.definition();
        final long length = definition.path("shape").get(0).asLong();
        final long chunkLength = version == 2 ? definition.path("chunks").path(0).asLong(0)
                : definition.path("chunk_grid").path("configuration").path("chunk_shape").path(0).asLong(0);
        if (chunkLength <= 0 || (length + chunkLength - 1) / chunkLength > MAX_CHUNKS) {
            return null;
        }
        final var layout = layout(definition);
        if (layout == null) {
            return null;
        }
        final var attributes = array.attributes();
        final var scale = number(attributes, "scale_factor", 1);
        final var offset = number(attributes, "add_offset", 0);
        // Only an explicit _FillValue attribute masks values: the fill_value of the array metadata (0 by default) only
        // stands for chunks that were never written.
        final var fill = number(attributes, "_FillValue", Double.NaN);
        final var missing = number(attributes, "missing_value", Double.NaN);
        final var axis = new CoordinateExtent.Axis(array.path());
        final long expected = chunkLength * layout.size;
        if (expected > MAX_DECODED_BYTES) {
            return null;
        }
        for (long chunk = 0; chunk * chunkLength < length; chunk++) {
            final var content = store.read(key(array.path(), definition, chunk),
                    (int) Math.min(expected + 65536, compressedLimit));
            if (content == null || content.truncated()) {
                return null;
            }
            compressed += content.bytes().length;
            if (compressed > compressedLimit) {
                return null;
            }
            final var data = decode(content.bytes(), definition, (int) expected);
            if (data.length != expected) {
                return null;
            }
            final var buffer = ByteBuffer.wrap(data).order(layout.order);
            final long count = Math.min(chunkLength, length - chunk * chunkLength);
            for (long i = 0; i < count; i++) {
                final double raw = layout.floating ? (layout.size == 4 ? buffer.getFloat() : buffer.getDouble())
                        : layout.size == 2 ? buffer.getShort() : layout.size == 4 ? buffer.getInt() : buffer.getLong();
                axis.add(raw == fill || raw == missing ? Double.NaN : raw * scale + offset);
            }
        }
        return axis;
    }

    /** The element type of an array. */
    private record Layout(boolean floating, int size, ByteOrder order) {
    }

    private Layout layout(final JsonNode definition) {
        if (version == 2) {
            final var matcher = V2_TYPE.matcher(definition.path("dtype").asText(""));
            if (!matcher.matches()) {
                return null;
            }
            final var size = Integer.parseInt(matcher.group(3));
            final var floating = "f".equals(matcher.group(2));
            if (floating && size == 2) {
                return null;
            }
            return new Layout(floating, size,
                    ">".equals(matcher.group(1)) ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN);
        }
        final var type = definition.path("data_type").asText("");
        var order = ByteOrder.LITTLE_ENDIAN;
        for (final var codec : definition.path("codecs")) {
            if ("bytes".equals(codec.path("name").asText())
                    && "big".equals(codec.path("configuration").path("endian").asText("little"))) {
                order = ByteOrder.BIG_ENDIAN;
            }
        }
        return switch (type) {
        case "float32" -> new Layout(true, 4, order);
        case "float64" -> new Layout(true, 8, order);
        case "int16" -> new Layout(false, 2, order);
        case "int32" -> new Layout(false, 4, order);
        default -> null;
        };
    }

    /** The key of a chunk of a one-dimensional array. */
    private String key(final String path, final JsonNode definition, final long chunk) {
        final var prefix = path.isEmpty() ? "" : path + "/";
        if (version == 2) {
            return prefix + chunk;
        }
        final var encoding = definition.path("chunk_key_encoding");
        if ("v2".equals(encoding.path("name").asText())) {
            return prefix + chunk;
        }
        final var separator = encoding.path("configuration").path("separator").asText("/");
        return prefix + "c" + ("/".equals(separator) || ".".equals(separator) ? separator : "/") + chunk;
    }

    private byte[] decode(final byte[] data, final JsonNode definition, final int expected) throws IOException {
        if (version == 2) {
            final var filters = definition.path("filters");
            if (filters.isArray() && !filters.isEmpty()) {
                throw new ZarrCodecs.CodecException("Zarr filters are not supported");
            }
            final var compressor = definition.path("compressor");
            if (compressor.isNull() || compressor.isMissingNode()) {
                return data;
            }
            return switch (compressor.path("id").asText("")) {
            case "blosc" -> ZarrCodecs.blosc(data, expected);
            case "zlib" -> ZarrCodecs.zlib(data, expected);
            case "gzip" -> ZarrCodecs.gunzip(data, expected);
            case "zstd" -> ZarrCodecs.zstd(data, expected);
            default -> throw new ZarrCodecs.CodecException("Compressor is not supported");
            };
        }
        var current = data;
        final var codecs = definition.path("codecs");
        for (var i = codecs.size() - 1; i >= 0; i--) {
            current = switch (codecs.get(i).path("name").asText("")) {
            case "bytes" -> current;
            case "crc32c" -> java.util.Arrays.copyOf(current, Math.max(0, current.length - 4));
            case "blosc" -> ZarrCodecs.blosc(current, expected);
            case "gzip" -> ZarrCodecs.gunzip(current, expected);
            case "zstd" -> ZarrCodecs.zstd(current, expected);
            default -> throw new ZarrCodecs.CodecException("Codec is not supported");
            };
        }
        return current;
    }
}
