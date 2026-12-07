// SPDX-License-Identifier: Apache-2.0
package ecmwf.common.grib;

import ecmwf.common.grib.internal.GribMetadata;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Bounded GRIB1/2 framing and characterized ECMWF metadata, without unpacking values. */
public final class GribReader {
    public static final int MAX_MESSAGE_SIZE = 32 * 1024 * 1024;

    public record Message(Map<String, String> metadata, byte[] bytes) {
        public Message {
            metadata = Collections.unmodifiableMap(new LinkedHashMap<>(metadata));
            bytes = bytes.clone();
        }

        @Override
        public byte[] bytes() {
            return bytes.clone();
        }
    }

    private final InputStream input;
    private final ArrayDeque<Message> pending = new ArrayDeque<>();

    /** The caller retains ownership of the stream. Zero padding between messages is permitted. */
    public GribReader(InputStream input) {
        this.input = Objects.requireNonNull(input);
    }

    /** Returns null at EOF; mixed-key GRIB2 physical messages can produce multiple standalone messages. */
    public Message next() throws IOException {
        if (pending.isEmpty()) {
            List<Message> batch = readPhysical();
            if (batch == null)
                return null;
            pending.addAll(batch);
        }
        return pending.removeFirst();
    }

    /**
     * Returns the validated fields from one physical message, or null at EOF. A split batch contains at most 256 fields
     * and at most {@link #MAX_MESSAGE_SIZE} reconstructed bytes in total. Archive callers must validate
     * schema-normalized keys for the whole batch before sending any field. If mixed with {@link #next()}, returns the
     * remaining fields from its current physical message before reading another.
     */
    public List<Message> nextBatch() throws IOException {
        if (pending.isEmpty())
            return readPhysical();
        List<Message> result = List.copyOf(pending);
        pending.clear();
        return result;
    }

    private List<Message> readPhysical() throws IOException {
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
                return List.of(largeGrib1(header, length));
            }
        } else if (edition == 2) {
            headerLength = 16;
            exact(header, 8, 8);
            length = java.nio.ByteBuffer.wrap(header, 8, 8).getLong();
        } else {
            throw new GribException(GribException.Kind.UNSUPPORTED, "Only GRIB editions 1 and 2 are supported");
        }
        if (length < headerLength + 4 || length > MAX_MESSAGE_SIZE) {
            throw invalid("GRIB message length is outside the bounded archive limit");
        }
        byte[] bytes = Arrays.copyOf(header, (int) length);
        exact(bytes, headerLength, bytes.length - headerLength);
        for (int i = bytes.length - 4; i < bytes.length; i++) {
            if (bytes[i] != '7')
                throw invalid("Missing GRIB end marker");
        }
        if (edition == 1)
            return List.of(new Message(GribMetadata.read(bytes), bytes));
        return GribMetadata.splitGrib2(bytes).stream().map(field -> new Message(field.key(), field.bytes())).toList();
    }

    private Message largeGrib1(byte[] header, long encodedLength) throws IOException {
        ByteArrayOutputStream prefix = new ByteArrayOutputStream();
        prefix.write(header, 0, 8);
        byte[] pds = readSection(prefix, 8);
        int flags = Byte.toUnsignedInt(pds[7]);
        if ((flags & 128) != 0)
            readSection(prefix, 6);
        if ((flags & 64) != 0)
            readSection(prefix, 6);

        if (prefix.size() > MAX_MESSAGE_SIZE - 7)
            throw invalid("GRIB message length is outside the bounded archive limit");
        byte[] section4Length = new byte[3];
        exact(section4Length, 0, section4Length.length);
        prefix.write(section4Length);
        long encodedSection4Length = (Byte.toUnsignedInt(section4Length[0]) << 16)
                | (Byte.toUnsignedInt(section4Length[1]) << 8) | Byte.toUnsignedInt(section4Length[2]);
        int section4Offset = prefix.size() - section4Length.length;
        long messageLength = encodedSection4Length < 120 ? (encodedLength & 0x7fffffL) * 120 - encodedSection4Length + 4
                : encodedLength;
        if (messageLength < prefix.size() + 4 || messageLength > MAX_MESSAGE_SIZE) {
            throw invalid("GRIB message length is outside the bounded archive limit");
        }
        long actualSection4Length = messageLength - section4Offset - 4;
        if (encodedSection4Length >= 120 && encodedSection4Length != actualSection4Length)
            throw invalid("Invalid GRIB1 large-block section length");

        byte[] bytes = new byte[(int) messageLength];
        byte[] initial = prefix.toByteArray();
        System.arraycopy(initial, 0, bytes, 0, initial.length);
        exact(bytes, initial.length, bytes.length - initial.length);

        for (int i = bytes.length - 4; i < bytes.length; i++) {
            if (bytes[i] != '7')
                throw invalid("Missing GRIB end marker");
        }
        return new Message(GribMetadata.read(bytes), bytes);
    }

    private byte[] readSection(ByteArrayOutputStream prefix, int minimum) throws IOException {
        if (prefix.size() > MAX_MESSAGE_SIZE - 7)
            throw invalid("GRIB message length is outside the bounded archive limit");
        byte[] header = new byte[3];
        exact(header, 0, header.length);
        int length = (Byte.toUnsignedInt(header[0]) << 16) | (Byte.toUnsignedInt(header[1]) << 8)
                | Byte.toUnsignedInt(header[2]);
        if (length < minimum || length > MAX_MESSAGE_SIZE - prefix.size() - 4)
            throw invalid("Invalid GRIB1 section length");
        byte[] section = new byte[length];
        System.arraycopy(header, 0, section, 0, header.length);
        exact(section, header.length, section.length - header.length);
        prefix.write(section);
        return section;
    }

    private void exact(byte[] bytes, int start, int count) throws IOException {
        if (input.readNBytes(bytes, start, count) != count)
            throw invalid("Truncated GRIB message");
    }

    private static GribException invalid(String message) {
        return new GribException(GribException.Kind.VALIDATION, message);
    }
}
