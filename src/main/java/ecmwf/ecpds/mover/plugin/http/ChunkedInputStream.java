/*
 * Copyright 2014-2020 Andrew Gaul <andrew@gaul.org>
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package ecmwf.ecpds.mover.plugin.http;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import com.google.common.io.ByteStreams;

/**
 * Parse an AWS v4 signature chunked stream. Reference:
 * https://docs.aws.amazon.com/AmazonS3/latest/API/sigv4-streaming.html
 */
final class ChunkedInputStream extends FilterInputStream {

    /** The chunk. */
    private byte[] chunk;

    /** The current index. */
    private int currentIndex;

    /** The current length. */
    private int currentLength;

    /** Whether the terminal chunk and its terminating blank line were received. */
    private boolean complete;

    private final long expectedLength;

    private long decodedLength;

    /** The current signature. */
    @SuppressWarnings("unused")
    private String currentSignature;

    /**
     * Instantiates a new chunked input stream.
     *
     * @param is
     *            the is
     */
    ChunkedInputStream(final InputStream is) {
        this(is, -1);
    }

    ChunkedInputStream(final InputStream is, final long expectedLength) {
        super(is);
        this.expectedLength = expectedLength;
    }

    /**
     * {@inheritDoc}
     *
     * Read.
     */
    @Override
    public int read() throws IOException {
        if (complete) {
            return -1;
        }
        while (currentIndex == currentLength) {
            final var line = readLine(in);
            if ("".equals(line)) {
                throw new IOException("Missing AWS terminal chunk");
            }
            final var parts = line.split(";", 2);
            try {
                currentLength = Integer.parseInt(parts[0].trim(), 16);
            } catch (final NumberFormatException e) {
                throw new IOException("Invalid AWS chunk length", e);
            }
            if (currentLength < 0) {
                throw new IOException("Invalid AWS chunk length");
            }
            // Signed format: "{hex};chunk-signature={sig}" — parts[1] has the signature.
            // Unsigned format: "{hex}" — no semicolon, parts.length == 1.
            currentSignature = parts.length > 1 ? parts[1] : null;
            chunk = new byte[currentLength];
            currentIndex = 0;
            if (currentLength == 0) {
                // Terminal chunk. For STREAMING-UNSIGNED-PAYLOAD-TRAILER the trailer headers
                // (e.g. "x-amz-checksum-crc64nvme:…") follow before the blank line.
                // Drain them so the HTTP layer sees a clean end-of-stream.
                String trailer;
                while (!(trailer = readLine(in)).isEmpty()) {
                    // discard trailer header line (checksum etc.) — not verified here
                    currentSignature = trailer;
                }
                if (in.read() != -1) {
                    throw new IOException("Unexpected data after AWS terminal chunk");
                }
                if (expectedLength >= 0 && decodedLength != expectedLength) {
                    throw new IOException("AWS decoded content length does not match");
                }
                complete = true;
                return -1;
            }
            ByteStreams.readFully(in, chunk);
            // TODO: check currentSignature for signed payloads
            if (!readLine(in).isEmpty()) {
                throw new IOException("Invalid AWS chunk terminator");
            }
        }
        if (decodedLength == Long.MAX_VALUE || (expectedLength >= 0 && decodedLength >= expectedLength)) {
            throw new IOException("AWS decoded content length exceeded");
        }
        decodedLength++;
        return chunk[currentIndex++] & 0xFF;
    }

    /**
     * {@inheritDoc}
     *
     * Read.
     */
    @Override
    public int read(final byte[] b, final int off, final int len) throws IOException {
        Objects.checkFromIndexSize(off, len, b.length);
        if (len == 0) {
            return 0;
        }
        int i;
        for (i = 0; i < len; ++i) {
            final var ch = read();
            if (ch == -1) {
                break;
            }
            b[off + i] = (byte) ch;
        }
        if (i == 0) {
            return -1;
        }
        return i;
    }

    /**
     * Read a \r\n terminated line from an InputStream.
     *
     * @param is
     *            the is
     *
     * @return line without the newline
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private static String readLine(final InputStream is) throws IOException {
        final var builder = new StringBuilder();
        while (true) {
            var ch = is.read();
            if (ch == '\r') {
                ch = is.read();
                if (ch == '\n') {
                    break;
                } else {
                    throw new IOException("unexpected char after \\r: " + ch);
                }
            }
            if (ch == -1) {
                throw new IOException("unexpected end of stream");
            }
            builder.append((char) ch);
        }
        return builder.toString();
    }
}
