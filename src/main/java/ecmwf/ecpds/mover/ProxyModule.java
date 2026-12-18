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

package ecmwf.ecpds.mover;

/**
 * ECMWF Product Data Store (OpenECPDS) Project
 *
 * @author Laurent Gougeon - syi@ecmwf.int, ECMWF.
 * @version 6.7.7
 * @since 2024-07-01
 */

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.management.timer.Timer;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import ecmwf.common.ecaccess.StarterServer;
import ecmwf.common.ectrans.TransferModule;
import ecmwf.common.rmi.SocketConfig;
import ecmwf.common.technical.ProxySocket;
import ecmwf.common.technical.ThreadService.ConfigurableRunnable;

/**
 * The Class ProxyModule.
 */
public abstract class ProxyModule extends TransferModule implements ECpdsProxy {
    /** The Constant _log. */
    private static final Logger _log = LogManager.getLogger(ProxyModule.class);

    /** The Constant _mover. */
    private static final MoverServer _mover = StarterServer.getInstance(MoverServer.class);

    /** The _in. */
    private InputStream _in = null;

    /** The _out. */
    private OutputStream _out = null;

    /** The _ticket. */
    private ECaccessTicket _ticket = null;

    /** The _closed. */
    private final AtomicBoolean _closed = new AtomicBoolean(false);

    /** The _thread. */
    private ConfigurableRunnable _thread = null;

    /**
     * {@inheritDoc}
     *
     * Sets the output stream.
     */
    @Override
    public void setOutputStream(final OutputStream out) {
        _out = out;
    }

    /**
     * {@inheritDoc}
     *
     * Sets the input stream.
     */
    @Override
    public void setInputStream(final InputStream in) {
        _in = in;
    }

    /**
     * Puts the.
     *
     * @param name
     *            the name
     * @param posn
     *            the posn
     * @param size
     *            the size
     * @param socket
     *            the socket
     *
     * @throws java.lang.Exception
     *             the exception
     */
    public abstract void put(String name, long posn, long size, ProxySocket socket) throws Exception;

    /**
     * {@inheritDoc}
     *
     * Put.
     */
    @Override
    public OutputStream put(final String name, final long posn, final long size) throws IOException {
        _ticket = _mover.getTicketRepository().add(new ECaccessTicket(ProxyModule.this, ECaccessTicket.OUTPUT));
        final var put = new PutThread(name, posn, size);
        put.execute(true);
        _log.debug("Wait for 2mn (put)");
        final var current = System.currentTimeMillis();
        while (!_closed.get() && !_ticket.hasError() && _out == null
                && System.currentTimeMillis() - current < 2 * Timer.ONE_MINUTE) {
            try {
                Thread.sleep(10);
            } catch (final InterruptedException e) {
                Thread.currentThread().interrupt();
                _ticket.setError("Upload data-channel startup interrupted", e);
                break;
            }
        }
        var hasError = false;
        if (_closed.get() || (hasError = _ticket.hasError()) || _out == null) {
            if (!_ticket.hasError()) {
                _ticket.setError(_closed.get() ? "Upload cancelled: module closed"
                        : "Upload data channel did not connect within 120 seconds");
            }
            if (put.isAlive()) {
                _log.warn("Interrupt PutThread (closed=" + _closed.get() + ",hasError=" + hasError + ")");
                put.interrupt();
                try {
                    _log.debug("Wait for 5s");
                    put.join(5 * Timer.ONE_SECOND);
                    _log.debug("Wakeup");
                } catch (final Exception e) {
                }
            }
            throw new IOException(_closed.get() ? "Module closed" : _ticket.getError());
        }
        _thread = put;
        return _out;
    }

    /**
     * Gets the.
     *
     * @param name
     *            the name
     * @param posn
     *            the posn
     * @param socket
     *            the socket
     *
     * @throws java.lang.Exception
     *             the exception
     */
    public abstract void get(String name, long posn, ProxySocket socket) throws Exception;

    /**
     * Sends length bytes of the file starting at posn to the data channel. Only implemented by the modules supporting
     * the retrieval of a range of a file (e.g. ecauth, when the remote server is recent enough).
     *
     * @param name
     *            the name
     * @param posn
     *            the posn
     * @param length
     *            the number of bytes to send
     * @param socket
     *            the socket
     *
     * @throws Exception
     *             the exception (RangeNotSupportedException if not supported)
     */
    public void get(final String name, final long posn, final long length, final ProxySocket socket) throws Exception {
        throw new ecmwf.common.ectrans.RangeNotSupportedException(
                "Range get not implemented by the " + getClass().getSimpleName() + " module");
    }

    /**
     * {@inheritDoc}
     *
     * Gets the.
     */
    @Override
    public InputStream get(final String name, final long posn) throws IOException {
        return openGet(name, posn, -1);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public InputStream getRange(final String name, final long posn, final long length) throws IOException {
        return openGet(name, posn, length);
    }

    private InputStream openGet(final String name, final long posn, final long length) throws IOException {
        _ticket = _mover.getTicketRepository().add(new ECaccessTicket(ProxyModule.this, ECaccessTicket.INPUT));
        final var get = new GetThread(name, posn, length);
        get.execute(true);
        _log.debug("Wait for 2mn (get)");
        final var current = System.currentTimeMillis();
        while (!_closed.get() && !_ticket.hasError() && _in == null
                && System.currentTimeMillis() - current < 2 * Timer.ONE_MINUTE) {
            try {
                Thread.sleep(10);
            } catch (final InterruptedException e) {
                Thread.currentThread().interrupt();
                _ticket.setError("Download data-channel startup interrupted", e);
                break;
            }
        }
        var hasError = false;
        if (_closed.get() || (hasError = _ticket.hasError()) || _in == null) {
            if (!_ticket.hasError()) {
                _ticket.setError(_closed.get() ? "Download cancelled: module closed"
                        : "Download data channel did not connect within 120 seconds");
            }
            if (get.isAlive()) {
                _log.warn("Interrupt GetThread (closed=" + _closed.get() + ",hasError=" + hasError + ")");
                get.interrupt();
                try {
                    _log.debug("Wait for 5s");
                    get.join(5 * Timer.ONE_SECOND);
                    _log.debug("Wakeup");
                } catch (final Exception e) {
                }
            }
            throw new IOException(_closed.get() ? "Module closed" : _ticket.getError());
        }
        _thread = get;
        return _in;
    }

    /**
     * Removes the.
     *
     * @param closedOnError
     *            the closed on error
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public abstract void remove(boolean closedOnError) throws IOException;

    /**
     * {@inheritDoc}
     *
     * Close.
     */
    @Override
    public void close() throws IOException {
        if (_closed.compareAndSet(false, true)) {
            if (_ticket != null) {
                _mover.getTicketRepository().remove(_ticket.getId());
            }
            remove(getClosedOnError());
        } else {
            _log.debug("Already closed");
        }
    }

    /**
     * {@inheritDoc}
     *
     * Check.
     */
    @Override
    public void check(final long sent, final String checksum, final boolean error) throws IOException {
        if (_thread != null) {
            _log.debug("Waiting for ECtransGet/ECtransPut Thread to complete");
            try {
                _thread.join(5 * Timer.ONE_MINUTE);
            } catch (final Throwable t) {
            }
        }
        if (_ticket != null) {
            _mover.getTicketRepository().check(_ticket.getId(), true);
            _ticket = null;
        }
    }

    /**
     * The Class PutThread.
     */
    private final class PutThread extends ConfigurableRunnable {
        /** The _name. */
        private final String _name;

        /** The _posn. */
        private final long _posn;

        /** The _size. */
        private final long _size;

        /**
         * Instantiates a new puts the thread.
         *
         * @param name
         *            the name
         * @param posn
         *            the posn
         * @param size
         *            the size
         */
        private PutThread(final String name, final long posn, final long size) {
            _name = name;
            _posn = posn;
            _size = size;
        }

        /**
         * Configurable run.
         */
        @Override
        public void configurableRun() {
            try {
                final var socketConfig = new SocketConfig("ECproxyPlugin");
                put(_name, _posn, _size, new ProxySocket(_ticket.getId(), socketConfig.getPublicAddress(),
                        socketConfig.getPort(), true));
            } catch (final Throwable t) {
                if (_ticket != null) {
                    _ticket.setError("PutThread", t);
                    _log.warn("PutThread: " + _ticket.getError(), t);
                } else {
                    _log.warn("PutThread", t);
                }
            }
            if (_ticket != null) {
                _ticket.completed();
            }
        }
    }

    /**
     * The Class GetThread.
     */
    private final class GetThread extends ConfigurableRunnable {
        /** The _name. */
        private final String _name;

        /** The _posn. */
        private final long _posn;

        /** The number of bytes to get (-1 for up to the end of the file). */
        private final long _length;

        /**
         * Instantiates a new gets the thread.
         *
         * @param name
         *            the name
         * @param posn
         *            the posn
         */
        private GetThread(final String name, final long posn, final long length) {
            _name = name;
            _posn = posn;
            _length = length;
        }

        /**
         * Configurable run.
         */
        @Override
        public void configurableRun() {
            try {
                final var socketConfig = new SocketConfig("ECproxyPlugin");
                final var socket = new ProxySocket(_ticket.getId(), socketConfig.getPublicAddress(),
                        socketConfig.getPort(), true);
                if (_length >= 0) {
                    get(_name, _posn, _length, socket);
                } else {
                    get(_name, _posn, socket);
                }
            } catch (final Throwable t) {
                if (_ticket != null) {
                    _ticket.setError("GetThread", t);
                    _log.warn("GetThread: " + _ticket.getError(), t);
                } else {
                    _log.warn("GetThread", t);
                }
            }
            if (_ticket != null) {
                _ticket.completed();
            }
        }
    }
}
