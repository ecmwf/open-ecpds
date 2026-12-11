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

/**
 * ECMWF Product Data Store (OpenECPDS) Project
 *
 * @author Laurent Gougeon - syi@ecmwf.int, ECMWF.
 * @version 6.7.7
 * @since 2024-07-01
 */

import java.io.Closeable;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Scanner;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import javax.net.ssl.SSLSocket;

import org.apache.logging.log4j.LogManager;

import org.apache.logging.log4j.Logger;

import ecmwf.common.technical.ThreadService.ConfigurableRunnable;
import ecmwf.common.text.Format;

/**
 * The Class StreamPlugThread.
 */
public final class StreamPlugThread extends ConfigurableRunnable implements Closeable {

    /** The Constant _log. */
    private static final Logger _log = LogManager.getLogger(StreamPlugThread.class);

    /** The Constant DEFAULT_BUFF_SIZE. */
    public static final int DEFAULT_BUFF_SIZE = Cnf.at("StreamPlug", "buffSize", 65536);

    /** The _id. */
    private static int _id = 0;

    /** The Constant _idSynchro. */
    private static final Object _idSynchro = new Object();

    /** The _to close. */
    private final List<Closeable> _toClose = Collections.synchronizedList(new ArrayList<>());

    /** The _buff size. */
    private int _buffSize = -1;

    /** The _in. */
    private final InputStream _in;

    /** The _out. */
    private final OutputStream _out;

    /** The _closed. */
    private boolean _closed = false;

    /** The _count. */
    private int _count = 0;

    /** The _so timeout. */
    private int _soTimeout = -1;

    /** The _timeout. */
    private int _timeout = -1;

    /** The _message. */
    private String _message = null;

    /** The _flush. */
    private boolean _flush = false;

    /** The _read fully. */
    private boolean _readFully = false;

    /**
     * Instantiates a new stream plug thread.
     *
     * @param in
     *            the in
     * @param out
     *            the out
     */
    public StreamPlugThread(final InputStream in, final OutputStream out) {
        _buffSize = DEFAULT_BUFF_SIZE;
        _timeout = 0;
        _soTimeout = 0;
        _in = in;
        _out = out;
    }

    /**
     * Instantiates a new stream plug thread.
     *
     * @param in
     *            the in
     * @param out
     *            the out
     * @param timeout
     *            the timeout
     * @param soTimeout
     *            the so timeout
     */
    private StreamPlugThread(final InputStream in, final OutputStream out, final int timeout, final int soTimeout) {
        _buffSize = DEFAULT_BUFF_SIZE;
        _soTimeout = soTimeout;
        _timeout = timeout;
        _in = in;
        _out = out;
    }

    /**
     * _update.
     *
     * @param value
     *            the value
     *
     * @return the int
     */
    private static int _update(final int value) {
        synchronized (_idSynchro) {
            _id += value;
            return _id;
        }
    }

    /**
     * Sets the buff size.
     *
     * @param buffSize
     *            the new buff size
     */
    public void setBuffSize(final int buffSize) {
        _buffSize = buffSize;
    }

    /**
     * Gets the buff size.
     *
     * @return the buff size
     */
    public int getBuffSize() {
        return _buffSize;
    }

    private static final ClassValue<Boolean> DEFAULT_BULK_READ = new ClassValue<>() {
        @Override
        protected Boolean computeValue(final Class<?> type) {
            try {
                return type.getMethod("read", byte[].class, int.class, int.class)
                        .getDeclaringClass() == InputStream.class;
            } catch (final NoSuchMethodException impossible) {
                throw new AssertionError(impossible);
            }
        }
    };

    /**
     * Protect a module input before decorators can invoke the JDK's exception-suppressing default bulk read.
     *
     * @param input
     *            the module input
     *
     * @return the protected input
     */
    public static InputStream checkedInput(final InputStream input) {
        if (!DEFAULT_BULK_READ.get(input.getClass()))
            return input;
        return new FailureAwareInputStream(input);
    }

    /** Fail if a decoder completed without consuming an already-observed scalar source failure. */
    public static void checkInputFailure(final InputStream input) throws IOException {
        if (input instanceof final FailureAwareInputStream checked) {
            final var failure = checked.pendingFailure;
            if (failure != null) {
                preserveInterruption(failure);
                throw failure;
            }
        }
    }

    private static void preserveInterruption(final IOException failure) {
        if (failure instanceof InterruptedIOException && !(failure instanceof SocketTimeoutException))
            Thread.currentThread().interrupt();
    }

    private static final class FailureAwareInputStream extends FilterInputStream {
        private volatile IOException pendingFailure;
        private boolean timeoutDelivered;

        FailureAwareInputStream(final InputStream input) {
            super(input);
        }

        private void checkPendingFailure() throws IOException {
            final var failure = pendingFailure;
            if (failure != null) {
                if (failure instanceof SocketTimeoutException) {
                    if (timeoutDelivered)
                        return;
                    timeoutDelivered = true;
                }
                preserveInterruption(failure);
                throw failure;
            }
        }

        private int sourceAvailable() throws IOException {
            try {
                final var available = in.available();
                if (available < 0)
                    throw new IOException("Source returned invalid availability");
                return available;
            } catch (final IOException failure) {
                timeoutDelivered = true;
                pendingFailure = failure;
                preserveInterruption(failure);
                throw failure;
            }
        }

        @Override
        public int read() throws IOException {
            checkPendingFailure();
            try {
                final var next = in.read();
                if (pendingFailure instanceof SocketTimeoutException) {
                    pendingFailure = null;
                    timeoutDelivered = false;
                }
                return next;
            } catch (final IOException failure) {
                timeoutDelivered = true;
                pendingFailure = failure;
                preserveInterruption(failure);
                throw failure;
            }
        }

        @Override
        public int read(final byte[] bytes, final int offset, final int length) throws IOException {
            Objects.checkFromIndexSize(offset, length, bytes.length);
            if (length == 0)
                return 0;
            checkPendingFailure();
            final var source = in;
            final var available = sourceAvailable();
            // Zero is also the default "no hint": preserve legacy scalar full-batch behavior.
            final var limit = available == 0 ? length : Math.min(length, available);
            var next = read();
            if (next < 0)
                return -1;
            bytes[offset] = (byte) next;
            var count = 1;
            try {
                for (; count < limit; count++) {
                    next = source.read();
                    if (next < 0)
                        break;
                    bytes[offset + count] = (byte) next;
                }
                return count;
            } catch (final IOException failure) {
                timeoutDelivered = false;
                pendingFailure = failure;
                preserveInterruption(failure);
                if (Thread.currentThread().isInterrupted()
                        || failure instanceof InterruptedIOException && !(failure instanceof SocketTimeoutException)
                        || failure instanceof final InterruptedIOException interrupted
                                && interrupted.bytesTransferred != 0) {
                    timeoutDelivered = true;
                    throw failure;
                }
                return count;
            }
        }

        @Override
        public int read(final byte[] bytes) throws IOException {
            return read(bytes, 0, bytes.length);
        }

        @Override
        public int available() throws IOException {
            if (pendingFailure == null)
                sourceAvailable();
            // Prevent a decorator from extending this partial read and losing progress on a later timeout.
            return 0;
        }

        @Override
        public void close() throws IOException {
            var failure = pendingFailure;
            try {
                super.close();
            } catch (final IOException closeFailure) {
                if (failure == null)
                    failure = closeFailure;
                else if (failure != closeFailure)
                    failure.addSuppressed(closeFailure);
            }
            pendingFailure = failure;
            if (failure != null) {
                preserveInterruption(failure);
                throw failure;
            }
        }
    }

    /**
     * Copy a full retrieval without hiding health or interruption failures. A retry budget bounds repeated socket
     * timeouts, not an underlying read or write that never returns.
     *
     * @param input
     *            the source, protected before any buffering with {@link #checkedInput(InputStream)}
     * @param output
     *            the destination
     * @param bufferSize
     *            the buffer size
     * @param flush
     *            whether to flush every buffer
     * @param readFully
     *            whether to fill buffers before writing
     * @param retryTimeoutMillis
     *            the maximum period without source progress while retrying socket timeouts
     *
     * @throws IOException
     *             if copying, health checks or interruption fail
     */
    public static void copyChecked(final InputStream input, final OutputStream output, final int bufferSize,
            final boolean flush, final boolean readFully, final long retryTimeoutMillis) throws IOException {
        if (bufferSize <= 0 || retryTimeoutMillis < 0)
            throw new IllegalArgumentException("Invalid retrieval buffer size or retry timeout");
        final var source = checkedInput(input);
        final var buffer = new byte[bufferSize];
        final var retryTimeout = TimeUnit.MILLISECONDS.toNanos(retryTimeoutMillis);
        var retrying = false;
        var retryStarted = 0L;
        try {
            if (Thread.currentThread().isInterrupted())
                throw new InterruptedIOException("Retrieval interrupted");
            output.flush();
            if (source.available() < 0)
                throw new IOException("Source returned invalid availability");
            var eof = false;
            while (!eof) {
                var count = 0;
                do {
                    if (Thread.currentThread().isInterrupted())
                        throw new InterruptedIOException("Retrieval interrupted");
                    final int read;
                    try {
                        read = source.read(buffer, count, buffer.length - count);
                    } catch (final SocketTimeoutException timeout) {
                        if (Thread.currentThread().isInterrupted() || timeout.bytesTransferred != 0)
                            throw timeout;
                        if (!retrying) {
                            retrying = true;
                            retryStarted = System.nanoTime();
                        }
                        final var remaining = retryTimeout - (System.nanoTime() - retryStarted);
                        if (remaining <= 0) {
                            final var failure = new SocketTimeoutException("Timed out retrying source reads");
                            failure.initCause(timeout);
                            throw failure;
                        }
                        try {
                            TimeUnit.NANOSECONDS.sleep(Math.min(remaining, TimeUnit.MILLISECONDS.toNanos(10)));
                        } catch (final InterruptedException interrupted) {
                            Thread.currentThread().interrupt();
                            final var failure = new InterruptedIOException("Retrieval interrupted");
                            failure.initCause(interrupted);
                            throw failure;
                        }
                        final var healthStarted = System.nanoTime();
                        try {
                            output.flush();
                            if (source.available() < 0)
                                throw new IOException("Source returned invalid availability");
                        } finally {
                            retryStarted += System.nanoTime() - healthStarted;
                        }
                        continue;
                    }
                    if (read < 0) {
                        eof = true;
                        break;
                    }
                    if (read == 0)
                        throw new IOException("Source stream made no progress");
                    retrying = false;
                    count += read;
                } while (readFully && count < buffer.length);
                if (count > 0) {
                    output.write(buffer, 0, count);
                    if (flush)
                        output.flush();
                }
            }
            output.flush();
        } catch (final InterruptedIOException failure) {
            if (!(failure instanceof SocketTimeoutException))
                Thread.currentThread().interrupt();
            throw failure;
        }
    }

    /**
     * Sets the flush.
     *
     * @param flush
     *            the new flush
     */
    public void setFlush(final boolean flush) {
        _flush = flush;
    }

    /**
     * Gets the flush.
     *
     * @return the flush
     */
    public boolean getFlush() {
        return _flush;
    }

    /**
     * Sets the read fully.
     *
     * @param readFully
     *            the new read fully
     */
    public void setReadFully(final boolean readFully) {
        _readFully = readFully;
    }

    /**
     * Gets the read fully.
     *
     * @return the read fully
     */
    public boolean getReadFully() {
        return _readFully;
    }

    /**
     * Alive.
     *
     * @return true, if successful
     */
    public boolean alive() {
        if (_closed) {
            return false;
        }
        try {
            _out.flush();
            return _count >= 0 && _in.available() >= 0;
        } catch (final Throwable t) {
            return false;
        }
    }

    /**
     * {@inheritDoc}
     *
     * Close.
     */
    @Override
    public void close() {
        _closed = true;
    }

    /**
     * Gets the message.
     *
     * @return the message
     */
    public String getMessage() {
        return _message;
    }

    /**
     * Plug together.
     *
     * @param source
     *            the source
     * @param target
     *            the target
     * @param toClose
     *            the to close
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public static void plugTogether(final Socket source, final Socket target, final Closeable... toClose)
            throws IOException {
        final var sourceTimeout = source.getSoTimeout();
        final var targetTimeout = target.getSoTimeout();
        final var timeout = sourceTimeout == 0 ? targetTimeout
                : targetTimeout == 0 ? sourceTimeout : sourceTimeout < targetTimeout ? sourceTimeout : targetTimeout;
        final var soTimeout = timeout > 0 && timeout < 1000 ? timeout : 1000;
        source.setSoTimeout(source instanceof SSLSocket ? 0 : soTimeout);
        target.setSoTimeout(target instanceof SSLSocket ? 0 : soTimeout);
        _log.debug("Plugging {}:{} to {}:{} for {}", source.getLocalAddress().getHostName(), source.getPort(),
                target.getInetAddress().getHostName(), target.getPort(), source.getInetAddress().getHostName());
        final var plugOut = new StreamPlugThread(source.getInputStream(), target.getOutputStream(), timeout,
                source.getSoTimeout());
        final var plugIn = new StreamPlugThread(target.getInputStream(), source.getOutputStream(), timeout,
                target.getSoTimeout());
        if (toClose != null) {
            plugOut.toClose(toClose);
        }
        plugOut.toClose(plugIn, source, target);
        plugIn.toClose(plugOut);
        plugOut.setPriority(Thread.MAX_PRIORITY);
        plugIn.setPriority(Thread.MAX_PRIORITY);
        plugOut.execute();
        plugIn.execute();
    }

    /**
     * Plug together.
     *
     * @param source
     *            the source
     * @param in
     *            the in
     * @param out
     *            the out
     * @param toClose
     *            the to close
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public static void plugTogether(final Socket source, final InputStream in, final OutputStream out,
            final Closeable toClose) throws IOException {
        final var sourceTimeout = source.getSoTimeout();
        final var timeout = sourceTimeout == 0 ? 0 : sourceTimeout;
        final var soTimeout = timeout > 0 && timeout < 1000 ? timeout : 1000;
        source.setSoTimeout(source instanceof SSLSocket ? 0 : soTimeout);
        _log.debug("Plugging {}:{} to in/out streams for {}", source.getLocalAddress().getHostName(), source.getPort(),
                source.getInetAddress().getHostName());
        final var plugOut = new StreamPlugThread(source.getInputStream(), out, timeout, source.getSoTimeout());
        final var plugIn = new StreamPlugThread(in, source.getOutputStream(), timeout, 0);
        if (toClose != null) {
            plugOut.toClose(toClose);
        }
        plugOut.toClose(plugIn, source, in, out);
        plugIn.toClose(plugOut);
        plugOut.setPriority(Thread.MAX_PRIORITY);
        plugIn.setPriority(Thread.MAX_PRIORITY);
        plugOut.execute();
        plugIn.execute();
    }

    /**
     * Read fully.
     *
     * @param in
     *            the in
     * @param b
     *            the b
     * @param off
     *            the off
     * @param len
     *            the len
     *
     * @return the int
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public static int readFully(final InputStream in, final byte[] b, final int off, final int len) throws IOException {
        var read = 0;
        while (read < len) {
            final var count = in.read(b, off + read, len - read);
            if (count < 0) {
                break;
            }
            read += count;
        }
        return read;
    }

    /**
     * Copy.
     *
     * @param out
     *            the out
     * @param in
     *            the in
     * @param bufferSize
     *            the buffer size
     *
     * @return the long
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public static long copy(final OutputStream out, final InputStream in, final int bufferSize) throws IOException {
        return copy(out, in, bufferSize, -1);
    }

    /**
     * Copy.
     *
     * @param out
     *            the out
     * @param in
     *            the in
     * @param bufferSize
     *            the buffer size
     * @param size
     *            the size
     *
     * @return the long
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public static long copy(final OutputStream out, final InputStream in, final int bufferSize, final long size)
            throws IOException {
        final var buf = new byte[bufferSize];
        var l = 0L;
        int n;
        while ((size == -1 || size > l) && (n = in.read(buf, 0, bufferSize)) > 0) {
            out.write(buf, 0, n);
            l += n;
        }
        return l;
    }

    /**
     * Just consume the input stream, but do nothing with it.
     *
     * @param in
     *            the in
     * @param bufferSize
     *            the buffer size
     *
     * @return the long
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public static long consume(final InputStream in, final int bufferSize) throws IOException {
        final var buf = new byte[bufferSize];
        var l = 0L;
        int n;
        while ((n = in.read(buf, 0, bufferSize)) > 0) {
            l += n;
        }
        return l;
    }

    /**
     * Close quietly.
     *
     * @param process
     *            the process
     */
    public static void closeQuietly(final Process process) {
        if (process != null) {
            closeQuietly(process.getErrorStream());
            closeQuietly(process.getInputStream());
            closeQuietly(process.getOutputStream());
            try {
                process.destroy();
            } catch (final Throwable t) {
                // Ignore
            }
        }
    }

    /**
     * Close quietly.
     *
     * @param scanner
     *            the scanner
     */
    public static void closeQuietly(final Scanner scanner) {
        if (scanner != null) {
            try {
                scanner.close();
            } catch (final Throwable t) {
                // Ignore
            }
        }
    }

    /**
     * Close quietly.
     *
     * @param closeable
     *            the closeable
     */
    public static void closeQuietly(final AutoCloseable closeable) {
        if (closeable != null) {
            try {
                closeable.close();
            } catch (final Throwable t) {
                // Ignore
            }
        }
    }

    /**
     * Close quietly.
     *
     * @param closeable
     *            the closeable
     */
    public static void closeQuietly(final Closeable closeable) {
        if (closeable != null) {
            try {
                closeable.close();
            } catch (final Throwable t) {
                // Ignore
            }
        }
    }

    /**
     * Close quietly.
     *
     * @param socket
     *            the socket
     */
    public static void closeQuietly(final Socket socket) {
        if (socket != null) {
            try {
                socket.close();
            } catch (final Throwable t) {
                // Ignore
            }
        }
    }

    /**
     * Close quietly.
     *
     * @param serverSocket
     *            the server socket
     */
    public static void closeQuietly(final ServerSocket serverSocket) {
        if (serverSocket != null) {
            try {
                serverSocket.close();
            } catch (final Throwable t) {
                // Ignore
            }
        }
    }

    /**
     * Flush the underlying output stream.
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public void flush() throws IOException {
        _out.flush();
    }

    /**
     * {@inheritDoc}
     *
     * Configurable run.
     */
    @Override
    public void configurableRun() {
        _log.debug("{} stream(s) plugged (+1)", _update(1));
        try {
            final var buf = new byte[_buffSize];
            var interrupted = 0;
            while (alive()) {
                try {
                    while (!_closed && (_count = _readFully ? readFully(_in, buf, 0, _buffSize)
                            : _in.read(buf, 0, _buffSize)) > 0) {
                        interrupted = 0;
                        _out.write(buf, 0, _count);
                        if (_flush) {
                            _out.flush();
                        }
                    }
                } catch (final InterruptedIOException e) {
                    if (_timeout > 0) {
                        interrupted += _soTimeout;
                        if (interrupted > _timeout) {
                            _log.debug("Timeout occured ({}ms)", interrupted);
                            _message = "timeout";
                            break;
                        }
                    }
                } catch (final Throwable t) {
                    _message = getExceptionMessage(Format.getMessage(t));
                    _log.warn("Stream failed", t);
                    break;
                }
            }
            _closed = true;
            synchronized (_toClose) {
                for (final Closeable toClose : _toClose) {
                    if (!this.equals(toClose)) {
                        closeQuietly(toClose);
                    }
                }
            }
        } finally {
            _log.debug("{} stream(s) plugged (-1)", _update(-1));
        }
    }

    /**
     * Gets the exception message. Allow showing better message for sftp errors in the form '4: '.
     *
     * @param input
     *            the input
     *
     * @return the exception message
     */
    public static String getExceptionMessage(final String input) {
        final var matcher = Pattern.compile("^(\\d+): $").matcher(input);
        if (matcher.matches()) {
            return "Stream failed (error code: " + matcher.group(1) + ")";
        }
        return input;
    }

    /**
     * Specify which Closeable objects should be closed when the plug is closed.
     *
     * @param toClose
     *            the close
     */
    public void toClose(final Closeable... toClose) {
        for (final Closeable object : toClose) {
            toClose(object);
        }
    }

    /**
     * Specify which Closeable object should be closed when the plug is closed.
     *
     * @param toClose
     *            the to close
     */
    public void toClose(final Closeable toClose) {
        if (toClose instanceof final StreamCloseable closeable) {
            closeable.setStreamPlugThread(this);
        }
        _toClose.add(toClose);
    }

    /**
     * The Class StreamCloseable.
     */
    public interface StreamCloseable extends Closeable {

        /**
         * Set the StreamPlugThread.
         *
         * @param plug
         *            the plug
         */
        void setStreamPlugThread(StreamPlugThread plug);
    }
}
