/*
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * In applying the License, ECMWF does not waive the privileges and immunities
 * granted to it by virtue of its status as an inter-governmental organization
 * nor does it submit to any jurisdiction.
 */

package ecmwf.common.technical;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;

/**
 * Streaming framing for the negotiated ECproxy VERIFIED1 upload protocol.
 */
public final class VerifiedUpload {
    public static final String CAPABILITY = "1 VERIFIED1";
    private static final int FRAME_SIZE = 65536;

    private VerifiedUpload() {
    }

    private static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (final NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private static boolean needsSingleByteReads(final InputStream source) {
        // InputStream's default bulk read suppresses an IOException after the first byte.
        try {
            return source.getClass().getMethod("read", byte[].class, int.class, int.class)
                    .getDeclaringClass() == InputStream.class;
        } catch (final ReflectiveOperationException | SecurityException e) {
            return true;
        }
    }

    private static int readSource(final InputStream source, final byte[] buffer, final boolean singleByteReads)
            throws IOException {
        if (!singleByteReads) {
            return source.read(buffer, 4, FRAME_SIZE);
        }
        int value = source.read();
        if (value == -1) {
            return -1;
        }
        buffer[4] = (byte) value;
        int count = 1;
        // This is only a batching hint. A zero estimate never means EOF.
        final int ready = Math.min(FRAME_SIZE - 1, source.available());
        while (count <= ready) {
            value = source.read();
            if (value == -1) {
                break;
            }
            buffer[4 + count++] = (byte) value;
        }
        return count;
    }

    /**
     * Sends until source EOF without verifying asynchronous producer completion or closing the source.
     */
    public static long send(final InputStream source, final OutputStream destination, final long expected)
            throws IOException {
        if (expected < -1) {
            throw new IOException("Invalid upload size");
        }
        final var out = new DataOutputStream(destination);
        final var hash = digest();
        final var buffer = new byte[FRAME_SIZE + 4];
        final boolean singleByteReads = needsSingleByteReads(source);
        long total = 0;
        int count;
        while ((count = readSource(source, buffer, singleByteReads)) != -1) {
            if (count == 0) {
                final int value = source.read();
                if (value == -1) {
                    break;
                }
                buffer[4] = (byte) value;
                count = 1;
            }
            if (total > Long.MAX_VALUE - count || (expected >= 0 && count > expected - total)) {
                throw new IOException("Upload exceeds declared size");
            }
            buffer[0] = (byte) (count >>> 24);
            buffer[1] = (byte) (count >>> 16);
            buffer[2] = (byte) (count >>> 8);
            buffer[3] = (byte) count;
            out.write(buffer, 0, count + 4);
            out.flush();
            hash.update(buffer, 4, count);
            total += count;
        }
        if (expected >= 0 && total != expected) {
            throw new IOException("Upload shorter than declared size");
        }
        out.writeInt(0);
        out.writeLong(total);
        out.write(hash.digest());
        out.flush();
        return total;
    }

    /**
     * Creates a sender that borrows, but never closes, the destination. An expected size of -1 means unknown. Call
     * {@link Sender#finish()} only after the producer has succeeded; otherwise close or abort the sender and terminate
     * the transport so that the receiver can detect the missing terminal record.
     */
    public static Sender sender(final OutputStream destination, final long expected) throws IOException {
        return new Sender(destination, expected);
    }

    /**
     * Bounded-memory VERIFIED1 sender. Operations are serialized, but the caller must coordinate producer completion
     * before calling finish. A size or transport failure permanently fails the sender; later operations, including
     * close and abort, report that failure. A transport failure during finish can leave a complete terminal record on
     * the wire; finish returning successfully is not a receiver acknowledgement.
     */
    public static final class Sender extends OutputStream {
        /** Evidence for a terminal write attempt, not proof that the receiver accepted it. */
        public record TerminalEvidence(long bytes, String sha256) {
        }

        private final OutputStream out;
        private final long expected;
        private final MessageDigest hash = digest();
        private final byte[] buffer = new byte[FRAME_SIZE + 4];
        private long total;
        private int buffered;
        private boolean finished;
        private boolean closed;
        private IOException failure;
        private byte[] finishedDigest;

        private Sender(final OutputStream destination, final long expected) throws IOException {
            if (expected < -1) {
                throw new IOException("Invalid upload size");
            }
            out = Objects.requireNonNull(destination);
            this.expected = expected;
        }

        private void checkWritable() throws IOException {
            if (failure != null) {
                throw new IOException("Upload previously failed", failure);
            }
            if (closed || finished) {
                throw new IOException("Upload is no longer writable");
            }
        }

        private void failed(final Throwable cause) {
            failure = cause instanceof IOException ? (IOException) cause : new IOException("Upload failed", cause);
        }

        private void emitFrame() throws IOException {
            if (buffered == 0) {
                return;
            }
            buffer[0] = (byte) (buffered >>> 24);
            buffer[1] = (byte) (buffered >>> 16);
            buffer[2] = (byte) (buffered >>> 8);
            buffer[3] = (byte) buffered;
            out.write(buffer, 0, buffered + 4);
            buffered = 0;
        }

        @Override
        public synchronized void write(final int value) throws IOException {
            checkWritable();
            if (total == Long.MAX_VALUE || (expected >= 0 && total == expected)) {
                failure = new IOException("Upload exceeds declared size");
                throw failure;
            }
            buffer[4 + buffered++] = (byte) value;
            hash.update((byte) value);
            total++;
            try {
                if (buffered == FRAME_SIZE) {
                    emitFrame();
                }
            } catch (final IOException | RuntimeException | Error e) {
                failed(e);
                throw e;
            }
        }

        @Override
        public synchronized void write(final byte[] bytes, final int offset, final int length) throws IOException {
            Objects.checkFromIndexSize(offset, length, bytes.length);
            checkWritable();
            if (total > Long.MAX_VALUE - length || (expected >= 0 && length > expected - total)) {
                failure = new IOException("Upload exceeds declared size");
                throw failure;
            }
            try {
                int position = offset;
                int remaining = length;
                while (remaining > 0) {
                    final int count = Math.min(remaining, FRAME_SIZE - buffered);
                    System.arraycopy(bytes, position, buffer, 4 + buffered, count);
                    hash.update(bytes, position, count);
                    buffered += count;
                    total += count;
                    position += count;
                    remaining -= count;
                    if (buffered == FRAME_SIZE) {
                        emitFrame();
                    }
                }
            } catch (final IOException | RuntimeException | Error e) {
                failed(e);
                throw e;
            }
        }

        @Override
        public synchronized void flush() throws IOException {
            checkWritable();
            try {
                emitFrame();
                out.flush();
            } catch (final IOException | RuntimeException | Error e) {
                failed(e);
                throw e;
            }
        }

        /**
         * Emits the terminal record and flushes the borrowed destination. Repeated successful calls return the same
         * size without writing again, including after close.
         */
        public synchronized long finish() throws IOException {
            if (failure != null) {
                throw new IOException("Upload previously failed", failure);
            }
            if (finished) {
                return total;
            }
            checkWritable();
            if (expected >= 0 && total != expected) {
                failure = new IOException("Upload shorter than declared size");
                throw failure;
            }
            try {
                emitFrame();
                final var terminal = new byte[44];
                for (int i = 0; i < 8; i++) {
                    terminal[4 + i] = (byte) (total >>> (56 - 8 * i));
                }
                final var digest = hash.digest();
                System.arraycopy(digest, 0, terminal, 12, 32);
                finishedDigest = digest;
                out.write(terminal);
                out.flush();
                finished = true;
                return total;
            } catch (final IOException | RuntimeException | Error e) {
                failed(e);
                throw e;
            }
        }

        /** Returns the digest of the successfully emitted terminal. */
        public synchronized String sha256() throws IOException {
            if (!finished) {
                throw new IOException("Upload terminal has not been emitted");
            }
            return HexFormat.of().formatHex(finishedDigest);
        }

        /** Returns evidence once a terminal write has been attempted, even if its outcome is uncertain. */
        public synchronized TerminalEvidence attemptedTerminal() {
            return finishedDigest == null ? null
                    : new TerminalEvidence(total, HexFormat.of().formatHex(finishedDigest));
        }

        /** Discards buffered data without writing a terminal or closing the destination. */
        public synchronized void abort() throws IOException {
            closed = true;
            buffered = 0;
            if (failure != null) {
                throw new IOException("Upload previously failed", failure);
            }
        }

        /** Equivalent to abort unless finish has succeeded; never closes the destination. */
        @Override
        public synchronized void close() throws IOException {
            abort();
        }
    }

    public static InputStream receive(final InputStream source, final long expected) throws IOException {
        if (expected < -1) {
            throw new IOException("Invalid upload size");
        }
        return new InputStream() {
            private final DataInputStream in = new DataInputStream(source);
            private final MessageDigest hash = digest();
            private final byte[] header = new byte[4];
            private long total;
            private int remaining;
            private boolean complete;

            @Override
            public int read() throws IOException {
                final var one = new byte[1];
                return read(one, 0, 1) == -1 ? -1 : one[0] & 0xff;
            }

            @Override
            public int read(final byte[] bytes, final int offset, final int length) throws IOException {
                java.util.Objects.checkFromIndexSize(offset, length, bytes.length);
                if (length == 0) {
                    return 0;
                }
                if (complete) {
                    return -1;
                }
                if (remaining == 0) {
                    in.readFully(header);
                    final int frame = (header[0] & 0xff) << 24 | (header[1] & 0xff) << 16 | (header[2] & 0xff) << 8
                            | header[3] & 0xff;
                    if (frame == 0) {
                        final long declared = in.readLong();
                        final var actualHash = new byte[32];
                        in.readFully(actualHash);
                        if (declared != total || (expected >= 0 && expected != total)
                                || !MessageDigest.isEqual(actualHash, hash.digest())) {
                            throw new IOException("Upload completion verification failed");
                        }
                        complete = true;
                        return -1;
                    }
                    if (frame < 0 || frame > FRAME_SIZE || total > Long.MAX_VALUE - frame
                            || (expected >= 0 && frame > expected - total)) {
                        throw new IOException("Invalid upload frame length");
                    }
                    remaining = frame;
                }
                final int count = in.read(bytes, offset, Math.min(length, remaining));
                if (count < 0) {
                    throw new EOFException("Incomplete upload frame");
                }
                if (count == 0) {
                    throw new IOException("Upload stream made no progress");
                }
                hash.update(bytes, offset, count);
                total += count;
                remaining -= count;
                return count;
            }
        };
    }
}
