/*
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at http://www.apache.org/licenses/LICENSE-2.0
 */
package ecmwf.ecpds.mover.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

final class GribSnapshotHttpSupport {
    private GribSnapshotHttpSupport() {
    }

    record Range(long start, long end, boolean partial) {
    }

    static boolean noneMatch(final String header, final String etag) {
        if (header == null) {
            return false;
        }
        for (final var value : header.split(",")) {
            final var candidate = value.trim();
            if ("*".equals(candidate) || etag.equals(candidate)
                    || candidate.startsWith("W/") && etag.equals(candidate.substring(2))) {
                return true;
            }
        }
        return false;
    }

    static Range range(final String header, final String ifRange, final String etag, final long size) {
        if (size < 0) {
            throw new IllegalArgumentException("Invalid snapshot size");
        }
        if (header == null || header.contains(",") || ifRange != null && !etag.equals(ifRange)) {
            return new Range(0, size - 1, false);
        }
        if (!header.matches("bytes=\\d*-\\d*") || size == 0) {
            throw new IllegalArgumentException("Range Not Satisfiable");
        }
        final var value = header.substring(6).split("-", -1);
        long start;
        long end = size - 1;
        if (value[0].isEmpty()) {
            final long suffix = Long.parseLong(value[1]);
            if (suffix <= 0) {
                throw new IllegalArgumentException("Range Not Satisfiable");
            }
            start = suffix >= size ? 0 : size - suffix;
        } else {
            start = Long.parseLong(value[0]);
            if (!value[1].isEmpty()) {
                end = Math.min(end, Long.parseLong(value[1]));
            }
        }
        if (start >= size || start > end) {
            throw new IllegalArgumentException("Range Not Satisfiable");
        }
        return new Range(start, end, true);
    }

    static void copy(final InputStream input, final OutputStream output, final long length) throws IOException {
        final var buffer = new byte[128 * 1024];
        long remaining = length;
        while (remaining > 0) {
            final int count = input.read(buffer, 0, (int) Math.min(buffer.length, remaining));
            if (count < 0) {
                throw new IOException("Incomplete GRIB snapshot");
            }
            if (count == 0) {
                final int value = input.read();
                if (value < 0) {
                    throw new IOException("Incomplete GRIB snapshot");
                }
                output.write(new byte[] { (byte) value }, 0, 1);
                remaining--;
            } else {
                output.write(buffer, 0, count);
                remaining -= count;
            }
        }
    }
}
