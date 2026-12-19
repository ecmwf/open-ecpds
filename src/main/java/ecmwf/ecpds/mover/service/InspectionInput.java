// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;

import ecmwf.common.ecaccess.EccmdException;
import ecmwf.common.ecaccess.UserSession;
import ecmwf.common.ecaccess.UserSession.DownloadFile;
import ecmwf.common.ecaccess.UserSession.DownloadRange;
import ecmwf.common.grib.GribIndexWriter.PayloadSkipper;
import ecmwf.common.technical.ProxyEvent;
import ecmwf.common.technical.ProxySocket;

/** Range-backed input: every ticket is version checked and never refetches an unversioned original. */
final class InspectionInput extends InputStream implements PayloadSkipper, InspectionSeekable {
    private static final int BUFFER_SIZE = 64 * 1024;
    private final UserSession session;
    private final DownloadFile download;
    private final String etag;
    private final long size;
    private final InspectionService.Control control;
    private final String scheme;
    private final String localHost;
    private final String remoteHost;
    private final long started = System.currentTimeMillis();
    private final long startedNanos = System.nanoTime();
    private final byte[] buffer = new byte[BUFFER_SIZE];
    private long position;
    private long bufferStart = -1;
    private int bufferLength;
    private long fetched;
    private ProxySocket firstProxy;
    private boolean failed;
    private final Accounting accounting;

    /** Receives the traffic of an input used among others for one inspection, which records a single event. */
    interface Accounting {
        void closed(ProxySocket firstProxy, long fetched, boolean failed);
    }

    InspectionInput(final UserSession session, final DownloadFile download, final String etag, final long size,
            final InspectionService.Control control, final String scheme, final String localHost,
            final String remoteHost) {
        this(session, download, etag, size, control, scheme, localHost, remoteHost, null);
    }

    /**
     * Same as above, but the traffic is reported to the accounting when the input is closed (and no event is recorded
     * by the input itself).
     */
    InspectionInput(final UserSession session, final DownloadFile download, final String etag, final long size,
            final InspectionService.Control control, final String scheme, final String localHost,
            final String remoteHost, final Accounting accounting) {
        this.accounting = accounting;
        this.session = session;
        this.download = download;
        this.etag = etag;
        this.size = size;
        this.control = control;
        this.scheme = scheme;
        this.localHost = localHost;
        this.remoteHost = remoteHost;
        if (accounting == null) {
            session.startStreamOut();
        }
    }

    @Override
    public int read() throws IOException {
        control.check();
        if (position == size) {
            return -1;
        }
        if (position < bufferStart || position >= bufferStart + bufferLength) {
            fill();
        }
        control.check();
        return Byte.toUnsignedInt(buffer[(int) (position++ - bufferStart)]);
    }

    @Override
    public int read(final byte[] target, final int offset, final int length) throws IOException {
        java.util.Objects.checkFromIndexSize(offset, length, target.length);
        control.check();
        if (length == 0) {
            return 0;
        }
        if (position == size) {
            return -1;
        }
        if (position < bufferStart || position >= bufferStart + bufferLength) {
            fill();
        }
        control.check();
        final int index = (int) (position - bufferStart);
        final int count = Math.min(length, bufferLength - index);
        System.arraycopy(buffer, index, target, offset, count);
        position += count;
        return count;
    }

    @Override
    public long skipPayload(final long length) throws IOException {
        return skip(length);
    }

    @Override
    public long skip(final long length) throws IOException {
        control.check();
        if (length <= 0) {
            return 0;
        }
        final long count = Math.min(length, size - position);
        position += count;
        return count;
    }

    @Override
    public long length() {
        return size;
    }

    @Override
    public long fetched() {
        return fetched;
    }

    @Override
    public void seek(final long offset) throws IOException {
        control.check();
        if (offset < 0 || offset > size) {
            throw new IOException("Invalid inspection offset");
        }
        position = offset;
    }

    @Override
    public void attach(final Process process) throws IOException {
        control.attach(process);
    }

    @Override
    public void detach(final Process process) {
        control.detach(process);
    }

    private void fill() throws IOException {
        final int wanted = (int) Math.min(buffer.length, size - position);
        ProxySocket proxy = null;
        try {
            control.check();
            RESTServer.checkGribDownloadQuota(session);
            control.check();
            proxy = RESTServer.openDownload(session, download, etag, true, List.of(new DownloadRange(position, wanted)))
                    .getFirst();
            if (firstProxy == null) {
                firstProxy = proxy;
            }
            control.check();
            try (var input = proxy.getDataInputStream(control::attach)) {
                int received = 0;
                final long rate = proxy.getMaxBytesPerSec();
                while (received < wanted) {
                    control.check();
                    pace(rate);
                    final int request = rate > 0 ? (int) Math.min(wanted - received, Math.min(rate, 8192))
                            : wanted - received;
                    final int count = input.read(buffer, received, request);
                    if (count < 0) {
                        throw new EOFException("Truncated inspection range");
                    }
                    if (count > 0) {
                        received += count;
                        fetched += count;
                        session.addBytesOut(count);
                    }
                    control.check();
                }
            }
            bufferStart = position;
            bufferLength = wanted;
        } catch (final EccmdException failure) {
            failed = true;
            if (failure.getMessage() != null && failure.getMessage().contains("File version changed")) {
                throw new InspectionService.VersionChanged();
            }
            throw new IOException("Cannot open inspection range", failure);
        } catch (final IOException | RuntimeException failure) {
            failed = true;
            throw failure;
        } finally {
            if (proxy != null) {
                try {
                    session.cancelDownloads(List.of(proxy));
                } catch (final EccmdException failure) {
                    failed = true;
                    throw new IOException("Cannot cancel inspection range", failure);
                } catch (final IOException | RuntimeException failure) {
                    failed = true;
                    throw failure;
                }
            }
        }
    }

    private void pace(final long rate) throws IOException {
        if (rate <= 0) {
            return;
        }
        final long due = (long) Math.min(Long.MAX_VALUE, (double) fetched * 1_000_000_000d / rate);
        for (;;) {
            control.check();
            final long delay = due - (System.nanoTime() - startedNanos);
            if (delay <= 0) {
                return;
            }
            try {
                java.util.concurrent.TimeUnit.NANOSECONDS.sleep(Math.min(delay, 50_000_000L));
            } catch (final InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IOException("Inspection interrupted", interrupted);
            }
        }
    }

    @Override
    public void close() throws IOException {
        if (accounting != null) {
            accounting.closed(firstProxy, fetched, failed);
            return;
        }
        try {
            if (firstProxy != null && fetched > 0) {
                final var event = new ProxyEvent(firstProxy);
                event.setProtocol(scheme);
                event.setLocalHost(localHost);
                event.setRemoteHost(remoteHost);
                event.setUserType(ProxyEvent.UserType.DATA_USER);
                event.setUserName(session.getUser());
                event.setStartTime(started);
                event.setDuration(System.currentTimeMillis() - started);
                event.setSent(fetched);
                try {
                    firstProxy.addObject(ProxyEvent.INSPECTION, Boolean.TRUE);
                    session.recordDownloadEvent(firstProxy, event, !failed && !control.stopped());
                } catch (final EccmdException failure) {
                    throw new IOException("Cannot record inspection traffic", failure);
                }
            }
        } finally {
            session.endStreamOut();
        }
    }
}
