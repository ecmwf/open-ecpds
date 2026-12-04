// SPDX-License-Identifier: Apache-2.0
package ecmwf.fdb;

import ecmwf.fdb.internal.Frame;
import ecmwf.fdb.internal.GribMetadata;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Objects;

/** Bounded GRIB1/2 framing and characterized ECMWF metadata, without unpacking values. */
public final class GribReader {
    public record Message(Key metadata, byte[] bytes) {
        public Message {
            Objects.requireNonNull(metadata);
            bytes = bytes.clone();
        }

        @Override
        public byte[] bytes() {
            return bytes.clone();
        }
    }

    private final InputStream input;

    /** The caller retains ownership of the stream. Zero padding between messages is permitted. */
    public GribReader(InputStream input) {
        this.input = Objects.requireNonNull(input);
    }

    /** Returns null at EOF; malformed or unsupported messages are never silently skipped. */
    public Message next() throws IOException {
        int first = input.read();
        int padding = 0;
        while (first == 0) {
            if (++padding > 1024 * 1024)
                throw invalid("GRIB zero padding exceeds one MiB");
            first = input.read();
        }
        if (first < 0)
            return null;
        byte[] header = new byte[16];
        header[0] = (byte) first;
        exact(header, 1, 7);
        if (header[0] != 'G' || header[1] != 'R' || header[2] != 'I' || header[3] != 'B') {
            throw invalid("Expected GRIB identifier");
        }
        int edition = Byte.toUnsignedInt(header[7]);
        long length;
        int headerLength;
        if (edition == 1) {
            headerLength = 8;
            length = (Byte.toUnsignedInt(header[4]) << 16) | (Byte.toUnsignedInt(header[5]) << 8)
                    | Byte.toUnsignedInt(header[6]);
            if ((length & 0x800000) != 0) {
                throw new FdbException(FdbException.Kind.UNSUPPORTED,
                        "GRIB1 large-block length encoding is not supported");
            }
        } else if (edition == 2) {
            headerLength = 16;
            exact(header, 8, 8);
            length = java.nio.ByteBuffer.wrap(header, 8, 8).getLong();
        } else {
            throw new FdbException(FdbException.Kind.UNSUPPORTED, "Only GRIB editions 1 and 2 are supported");
        }
        if (length < headerLength + 4 || length > Frame.MAX_PAYLOAD) {
            throw invalid("GRIB message length is outside the bounded archive limit");
        }
        byte[] bytes = Arrays.copyOf(header, (int) length);
        exact(bytes, headerLength, bytes.length - headerLength);
        for (int i = bytes.length - 4; i < bytes.length; i++) {
            if (bytes[i] != '7')
                throw invalid("Missing GRIB end marker");
        }
        return new Message(GribMetadata.read(bytes), bytes);
    }

    private void exact(byte[] bytes, int start, int count) throws IOException {
        if (input.readNBytes(bytes, start, count) != count)
            throw invalid("Truncated GRIB message");
    }

    private static FdbException invalid(String message) {
        return new FdbException(FdbException.Kind.VALIDATION, message);
    }
}
