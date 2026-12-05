// SPDX-License-Identifier: Apache-2.0
package ecmwf.fdb.internal;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Set;

public record Frame(int message, boolean control, int client, int request, byte[] payload) {

    public static final int MAX_PAYLOAD = 32 * 1024 * 1024;
    private static final Set<Integer> MESSAGES = Set.of(0, 1, 2, 3, 4, 5, 6, 100, 101, 102, 103, 104, 105, 106, 107,
            108, 109, 110, 111, 112, 113, 114, 115, 116, 150, 151, 152, 153, 154, 200, 201, 202, 300, 301);

    public byte[] header() throws IOException {
        if (!MESSAGES.contains(message) || client < 0 || payload.length > MAX_PAYLOAD) {
            throw Wire.protocol("Invalid frame");
        }
        return ByteBuffer.allocate(36).order(ByteOrder.LITTLE_ENDIAN).put(new byte[] { 'S', 'F', 'D', 'B' })
                .putShort((short) 12).putShort((short) message).putInt((client << 1) | (control ? 1 : 0))
                .putInt(request).putInt(payload.length).put(new byte[16]).array();
    }

    public static Frame header(byte[] bytes, int limit) throws IOException {
        if (bytes.length != 36 || !Arrays.equals(Arrays.copyOf(bytes, 4), new byte[] { 'S', 'F', 'D', 'B' })) {
            throw Wire.protocol("Invalid FDB frame marker");
        }
        ByteBuffer data = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        if (data.getShort(4) != 12)
            throw Wire.protocol("Unsupported FDB frame version");
        int message = Short.toUnsignedInt(data.getShort(6));
        if (!MESSAGES.contains(message))
            throw Wire.protocol("Unknown FDB message");
        for (int i = 20; i < 36; i++) {
            if (bytes[i] != 0)
                throw Wire.protocol("Unsupported FDB frame hash");
        }
        int packed = data.getInt(8);
        int size = data.getInt(16);
        if (size < 0 || size > limit || size > MAX_PAYLOAD)
            throw Wire.protocol("Oversized FDB frame");
        return new Frame(message, (packed & 1) != 0, packed >>> 1, data.getInt(12), new byte[size]);
    }
}
