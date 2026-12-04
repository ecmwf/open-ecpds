// SPDX-License-Identifier: Apache-2.0
package ecmwf.fdb.internal;

import ecmwf.fdb.Endpoint;
import ecmwf.fdb.FdbException;
import java.io.EOFException;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.SocketChannel;
import java.time.Duration;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;

/** Separate selectors allow concurrent response consumption and deadline-bounded writes. */
final class Peer implements AutoCloseable {
    private final SocketChannel channel;
    private final Selector reads;
    private final Selector writes;
    private final long timeout;

    Peer(Endpoint endpoint, Duration timeout) throws IOException {
        this.timeout = timeout.toNanos();
        channel = SocketChannel.open();
        reads = Selector.open();
        writes = Selector.open();
        try {
            channel.configureBlocking(false);
            channel.register(reads, SelectionKey.OP_READ);
            channel.register(writes, SelectionKey.OP_CONNECT);
            if (!channel.connect(new InetSocketAddress(endpoint.host(), endpoint.port()))) {
                long deadline = deadline();
                while (!channel.finishConnect())
                    ready(writes, deadline);
            }
            channel.keyFor(writes).interestOps(SelectionKey.OP_WRITE);
            channel.socket().setTcpNoDelay(true);
        } catch (IOException | RuntimeException ex) {
            close();
            throw ex;
        }
    }

    private long deadline() {
        return System.nanoTime() + timeout;
    }

    private static void ready(Selector selector, long deadline) throws IOException {
        long remaining = deadline == Long.MAX_VALUE ? TimeUnit.SECONDS.toNanos(1) : deadline - System.nanoTime();
        if (remaining <= 0)
            throw new FdbException(FdbException.Kind.TIMEOUT, "FDB socket deadline expired");
        selector.select(Math.max(1, Math.min(1000, TimeUnit.NANOSECONDS.toMillis(remaining))));
        selector.selectedKeys().clear();
        if (Thread.currentThread().isInterrupted())
            throw new IOException("FDB socket operation interrupted");
    }

    private void read(ByteBuffer buffer, long deadline) throws IOException {
        while (buffer.hasRemaining()) {
            int count = channel.read(buffer);
            if (count < 0)
                throw new EOFException("FDB peer closed before completing its response");
            if (count == 0)
                ready(reads, deadline);
            if (deadline != Long.MAX_VALUE && System.nanoTime() >= deadline) {
                throw new FdbException(FdbException.Kind.TIMEOUT, "FDB frame deadline expired");
            }
        }
    }

    Frame receive(boolean startup) throws IOException {
        byte[] header = new byte[36];
        read(ByteBuffer.wrap(header, 0, 1), startup ? deadline() : Long.MAX_VALUE);
        long deadline = deadline();
        read(ByteBuffer.wrap(header, 1, 35), deadline);
        Frame frame = Frame.header(header, startup ? 65536 : Frame.MAX_PAYLOAD);
        read(ByteBuffer.wrap(frame.payload()), deadline);
        byte[] tail = new byte[4];
        read(ByteBuffer.wrap(tail), deadline);
        if (!Arrays.equals(tail, new byte[] { 'E', 'F', 'D', 'B' }))
            throw Wire.protocol("Invalid frame trailer");
        return frame;
    }

    synchronized void send(Frame frame) throws IOException {
        long deadline = deadline();
        for (byte[] bytes : new byte[][] { frame.header(), frame.payload(), { 'E', 'F', 'D', 'B' } }) {
            ByteBuffer data = ByteBuffer.wrap(bytes);
            while (data.hasRemaining()) {
                if (channel.write(data) == 0)
                    ready(writes, deadline);
                if (System.nanoTime() >= deadline) {
                    throw new FdbException(FdbException.Kind.TIMEOUT, "FDB write deadline expired");
                }
            }
        }
    }

    @Override
    public void close() {
        try {
            channel.close();
        } catch (IOException ignored) {
        }
        try {
            reads.close();
        } catch (IOException ignored) {
        }
        try {
            writes.close();
        } catch (IOException ignored) {
        }
    }
}
