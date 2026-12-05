/*
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at http://www.apache.org/licenses/LICENSE-2.0
 */
package ecmwf.common.ectrans.module;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.Inflater;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Bounded parsing and stable identities for ECMWF JSON Lines indexes. */
final class GribIndex {
    static final int MAX_BYTES = 16 * 1024 * 1024;
    private static final int MAX_RECORDS = 100000;
    private static final int MAX_PATH = 4096;
    private static final ObjectMapper JSON = new ObjectMapper().enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    record Entry(String source, long offset, long length, Map<String, JsonNode> fields) {
    }

    private static String encodedPath(final String path) throws IOException {
        if (path.length() > MAX_PATH) {
            throw new IOException("GRIB index path exceeds 4096 bytes");
        }
        final var deflater = new Deflater(Deflater.BEST_COMPRESSION, true);
        final var bytes = new ByteArrayOutputStream();
        try (var compressed = new DeflaterOutputStream(bytes, deflater)) {
            compressed.write(path.getBytes(StandardCharsets.US_ASCII));
        } finally {
            deflater.end();
        }
        return "z" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.toByteArray());
    }

    static String sourcePath(final String source) throws IOException {
        if (source.length() > 232
                || !source.matches("/grib-index/z[A-Za-z0-9_-]+/[A-Za-z0-9_-]{1,32}-[0-9a-f]{64}\\.grib2")) {
            throw new IOException("Invalid GRIB index source identity");
        }
        final var start = "/grib-index/z".length();
        final var end = source.indexOf('/', start);
        final byte[] compressed;
        try {
            compressed = Base64.getUrlDecoder().decode(source.substring(start, end));
        } catch (final IllegalArgumentException e) {
            throw new IOException("Invalid GRIB index source path", e);
        }
        final var inflater = new Inflater(true);
        try {
            inflater.setInput(compressed);
            final var bytes = new ByteArrayOutputStream();
            final byte[] buffer = new byte[512];
            while (!inflater.finished()) {
                final var count = inflater.inflate(buffer);
                if (count == 0) {
                    throw new IOException("Invalid compressed GRIB index source path");
                }
                if (bytes.size() + count > MAX_PATH) {
                    throw new IOException("GRIB index source path exceeds 4096 bytes");
                }
                bytes.write(buffer, 0, count);
            }
            if (inflater.getRemaining() != 0) {
                throw new IOException("Trailing compressed GRIB index source path data");
            }
            for (final byte b : bytes.toByteArray()) {
                if (b < 0) {
                    throw new IOException("Non-ASCII GRIB index source path");
                }
            }
            return bytes.toString(StandardCharsets.US_ASCII);
        } catch (final DataFormatException e) {
            throw new IOException("Invalid compressed GRIB index source path", e);
        } finally {
            inflater.end();
        }
    }

    static URI dataUri(final String indexUrl) throws IOException {
        try {
            final var uri = URI.create(indexUrl);
            final var path = uri.getRawPath();
            if (!uri.isAbsolute() || uri.getHost() == null || uri.getRawUserInfo() != null || uri.getRawQuery() != null
                    || uri.getRawFragment() != null
                    || !("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                    || path == null || !path.matches("/[A-Za-z0-9._~/-]+\\.index") || path.contains("//")
                    || path.contains("/../") || path.contains("/./")) {
                throw new IOException(
                        "GRIB index URL must be an absolute HTTP(S) .index URL without query or encoding");
            }
            return URI.create(indexUrl.substring(0, indexUrl.length() - 6) + ".grib2");
        } catch (final IllegalArgumentException e) {
            throw new IOException("Invalid GRIB index URL", e);
        }
    }

    static Map<String, List<String>> criteria(final String text) throws IOException {
        if (text == null || text.length() > 16384) {
            throw new IOException("Invalid GRIB index selection");
        }
        final var node = JSON.readTree(text);
        if (node == null || !node.isObject() || node.size() > 32) {
            throw new IOException("GRIB index selection must be a JSON object with at most 32 keys");
        }
        final Map<String, List<String>> result = new TreeMap<>();
        final var fields = node.fields();
        while (fields.hasNext()) {
            final var field = fields.next();
            if (!field.getKey().matches("[A-Za-z][A-Za-z0-9_]{0,63}")) {
                throw new IOException("Invalid GRIB index selection key");
            }
            final var values = new ArrayList<String>();
            final var value = field.getValue();
            if (value.isTextual()) {
                values.add(value.textValue());
            } else if (value.isArray() && value.size() > 0 && value.size() <= 256) {
                for (final var item : value) {
                    if (!item.isTextual()) {
                        throw new IOException("GRIB index criteria must contain only strings");
                    }
                    values.add(item.textValue());
                }
            } else {
                throw new IOException("GRIB index criteria must be strings or non-empty string arrays");
            }
            if (values.stream().anyMatch(v -> v.length() > 4096)) {
                throw new IOException("GRIB index criterion too long");
            }
            result.put(field.getKey(), List.copyOf(values));
        }
        return result;
    }

    static List<Entry> read(final String indexUrl, final InputStream input, final long maxBytes,
            final boolean embeddedPath) throws IOException {
        return read(indexUrl, input, maxBytes, embeddedPath, null);
    }

    static List<Entry> read(final String indexUrl, final InputStream input, final long maxBytes,
            final boolean embeddedPath, final String retainedSource) throws IOException {
        dataUri(indexUrl);
        final String pathToken;
        if (!embeddedPath) {
            pathToken = null;
        } else if (retainedSource == null) {
            pathToken = encodedPath(URI.create(indexUrl).getRawPath());
        } else {
            if (!sourcePath(retainedSource).equals(URI.create(indexUrl).getRawPath())) {
                throw new IOException("GRIB index source path does not match URL");
            }
            pathToken = retainedSource.substring("/grib-index/".length(), retainedSource.lastIndexOf('/'));
        }
        if (maxBytes <= 0 || maxBytes > MAX_BYTES) {
            throw new IOException("GRIB index maximum size must be between 1 byte and 16 MiB");
        }
        final var bytes = new ByteArrayOutputStream();
        final byte[] buffer = new byte[8192];
        long count = 0;
        int n;
        while ((n = input.read(buffer)) != -1) {
            count += n;
            if (count > maxBytes) {
                throw new IOException("GRIB index exceeds maximum size");
            }
            bytes.write(buffer, 0, n);
        }
        final String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes.toByteArray()))
                    .toString();
        } catch (final java.nio.charset.CharacterCodingException e) {
            throw new IOException("Invalid UTF-8 GRIB index", e);
        }
        final var entries = new ArrayList<Entry>();
        final var identities = new java.util.HashSet<String>();
        for (final var line : text.split("\\n", -1)) {
            if (line.isBlank()) {
                continue;
            }
            if (line.length() > 65536 || entries.size() >= MAX_RECORDS) {
                throw new IOException("GRIB index record limit exceeded");
            }
            final var record = JSON.readTree(line);
            if (record == null || !record.isObject() || record.size() > 128) {
                throw new IOException("Invalid GRIB index record");
            }
            final var offsetNode = record.get("_offset");
            final var lengthNode = record.get("_length");
            if (offsetNode == null || lengthNode == null || !offsetNode.isIntegralNumber()
                    || !lengthNode.isIntegralNumber() || !offsetNode.canConvertToLong()
                    || !lengthNode.canConvertToLong()) {
                throw new IOException("Invalid GRIB index bounds");
            }
            final long offset = offsetNode.longValue();
            final long length = lengthNode.longValue();
            if (offset < 0 || length <= 0 || offset > Long.MAX_VALUE - length) {
                throw new IOException("Invalid GRIB index bounds");
            }
            final Map<String, JsonNode> fields = new TreeMap<>();
            final var iterator = record.fields();
            while (iterator.hasNext()) {
                final var field = iterator.next();
                if (field.getKey().length() > 128 || !field.getValue().isValueNode()
                        || field.getValue().toString().length() > 4096) {
                    throw new IOException("Invalid GRIB index metadata");
                }
                fields.put(field.getKey(), field.getValue());
            }
            final String hash;
            try {
                final var digest = MessageDigest.getInstance("SHA-256");
                digest.update(indexUrl.getBytes(StandardCharsets.UTF_8));
                digest.update((byte) 0);
                hash = HexFormat.of().formatHex(digest.digest(JSON.writeValueAsBytes(fields)));
            } catch (final NoSuchAlgorithmException e) {
                throw new IOException("SHA-256 unavailable", e);
            }
            final var param = fields.get("param");
            final var label = param != null && param.isTextual() && param.textValue().matches("[A-Za-z0-9_-]{1,32}")
                    ? param.textValue() : "field";
            final var source = "/grib-index/" + (pathToken != null ? pathToken + "/" : "") + label + "-" + hash
                    + ".grib2";
            if (source.length() > 232) {
                throw new IOException("GRIB index source identity exceeds 232 characters");
            }
            if (!identities.add(source)) {
                throw new IOException("Duplicate GRIB index record");
            }
            entries.add(new Entry(source, offset, length, fields));
        }
        final var sorted = new ArrayList<>(entries);
        sorted.sort(Comparator.comparingLong(Entry::offset));
        long end = 0;
        for (final var entry : sorted) {
            if (entry.offset() < end) {
                throw new IOException("Overlapping GRIB index records");
            }
            end = entry.offset() + entry.length();
        }
        return entries;
    }

    static boolean matches(final Entry entry, final Map<String, List<String>> criteria) {
        return criteria.entrySet().stream().allMatch(c -> {
            final var value = entry.fields().get(c.getKey());
            return value != null && value.isTextual() && c.getValue().contains(value.textValue());
        });
    }

    private GribIndex() {
    }
}
