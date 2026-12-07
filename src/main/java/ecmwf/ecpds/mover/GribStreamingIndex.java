// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

import ecmwf.common.grib.GribIndexWriter;

/** Bounded, zero-copy handoff from the storage reader to the metadata parser. */
final class GribStreamingIndex extends FilterInputStream {
    private static final java.util.concurrent.Semaphore PARSERS = new java.util.concurrent.Semaphore(
            Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors())));
    private final Handoff handoff;
    private final Thread parser;
    private volatile IOException failure;
    private boolean closed;

    GribStreamingIndex(InputStream input, OutputStream index) throws IOException {
        this(input, index, waitBudgetMillis());
    }

    static long waitBudgetMillis() {
        return ecmwf.common.technical.Cnf.durationAt("GribIndex", "inlineWaitBudget", 50L);
    }

    GribStreamingIndex(InputStream input, OutputStream index, long waitBudgetMillis) throws IOException {
        super(input);
        handoff = new Handoff(java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(Math.max(0, waitBudgetMillis)));
        if (!PARSERS.tryAcquire()) {
            index.close();
            throw new IOException("Inline GRIB index capacity is busy");
        }
        try {
            parser = Thread.ofVirtual().name("grib-stream-index").unstarted(() -> {
                try (index) {
                    GribIndexWriter.write(handoff, index);
                } catch (Throwable exception) {
                    failure = exception instanceof IOException io ? io
                            : new IOException("GRIB index failed", exception);
                    if (exception instanceof Error error)
                        throw error;
                } finally {
                    handoff.stop();
                    PARSERS.release();
                }
            });
            parser.start();
        } catch (RuntimeException | Error failure) {
            PARSERS.release();
            try {
                index.close();
            } catch (IOException close) {
                failure.addSuppressed(close);
            }
            throw failure;
        }
    }

    @Override
    public int read() throws IOException {
        byte[] one = new byte[1];
        int count = read(one, 0, 1);
        return count < 0 ? -1 : Byte.toUnsignedInt(one[0]);
    }

    @Override
    public int read(byte[] bytes, int offset, int length) throws IOException {
        int count = in.read(bytes, offset, length);
        if (count > 0) {
            if (!handoff.offer(bytes, offset, count))
                abandon();
        } else if (count < 0)
            handoff.end();
        return count;
    }

    @Override
    public long skip(long count) throws IOException {
        byte[] buffer = new byte[8192];
        long skipped = 0;
        while (skipped < count) {
            int read = read(buffer, 0, (int) Math.min(buffer.length, count - skipped));
            if (read < 0)
                break;
            skipped += read;
        }
        return skipped;
    }

    void finish() throws IOException {
        handoff.end();
        await();
        if (failure != null)
            throw failure;
    }

    private void await() throws IOException {
        if (failure != null)
            return;
        try {
            if (parser.isAlive()) {
                long remaining = handoff.remaining();
                if (remaining > 0)
                    java.util.concurrent.TimeUnit.NANOSECONDS.timedJoin(parser, remaining);
                if (parser.isAlive())
                    abandon();
            }
        } catch (InterruptedException interrupted) {
            handoff.stop();
            parser.interrupt();
            Thread.currentThread().interrupt();
            throw new IOException("GRIB indexing interrupted", interrupted);
        }
    }

    private void abandon() {
        failure = new IOException("Inline GRIB index wait budget exceeded; local recovery required");
        handoff.stop();
        parser.interrupt();
    }

    @Override
    public void close() throws IOException {
        if (closed)
            return;
        closed = true;
        handoff.end();
        try {
            await();
        } finally {
            in.close();
        }
    }

    private static final class Handoff extends InputStream implements GribIndexWriter.PayloadSkipper {
        private final long budget;
        private long waited;
        private byte[] bytes;
        private int position, end;
        private boolean eof, stopped;
        private long skipping;

        Handoff(long budget) {
            this.budget = budget;
        }

        synchronized long remaining() {
            return Math.max(0, budget - waited);
        }

        synchronized boolean offer(byte[] buffer, int offset, int length) throws IOException {
            if (stopped)
                return true;
            if (skipping > 0) {
                int count = (int) Math.min(skipping, length);
                skipping -= count;
                offset += count;
                length -= count;
                if (skipping > 0)
                    return true;
            }
            bytes = buffer;
            position = offset;
            end = offset + length;
            notifyAll();
            while (position < end && !stopped) {
                long remaining = remaining();
                if (remaining == 0) {
                    stop();
                    return false;
                }
                long start = System.nanoTime();
                try {
                    java.util.concurrent.TimeUnit.NANOSECONDS.timedWait(this, remaining);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IOException("GRIB stream interrupted", interrupted);
                } finally {
                    waited += System.nanoTime() - start;
                }
            }
            bytes = null;
            return true;
        }

        synchronized void end() {
            eof = true;
            notifyAll();
        }

        synchronized void stop() {
            stopped = true;
            bytes = null;
            position = end;
            notifyAll();
        }

        private void waitForData() throws IOException {
            try {
                wait();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IOException("GRIB stream interrupted", interrupted);
            }
        }

        private boolean availableChunk() throws IOException {
            while (position == end && !eof && !stopped)
                waitForData();
            return position < end && !stopped;
        }

        @Override
        public synchronized int read() throws IOException {
            if (!availableChunk())
                return -1;
            int value = Byte.toUnsignedInt(bytes[position++]);
            notifyAll();
            return value;
        }

        @Override
        public synchronized int read(byte[] buffer, int offset, int length) throws IOException {
            java.util.Objects.checkFromIndexSize(offset, length, buffer.length);
            if (length == 0)
                return 0;
            if (!availableChunk())
                return -1;
            int count = Math.min(length, end - position);
            System.arraycopy(bytes, position, buffer, offset, count);
            position += count;
            notifyAll();
            return count;
        }

        @Override
        public synchronized long skipPayload(long length) throws IOException {
            int count = (int) Math.min(length, end - position);
            position += count;
            skipping = length - count;
            notifyAll();
            while (skipping > 0 && !eof && !stopped)
                waitForData();
            long skipped = length - skipping;
            skipping = 0;
            return skipped;
        }
    }
}
