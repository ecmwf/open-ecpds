// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

import ecmwf.common.ecaccess.UserSession.DownloadRange;
import ecmwf.common.database.DataFileVersion;
import ecmwf.common.database.DataTransfer;
import ecmwf.common.grib.GribIndexWriter.PayloadSkipper;
import ecmwf.common.technical.Cnf;
import ecmwf.common.technical.ProxyEvent;
import ecmwf.common.technical.ProxySocket;
import ecmwf.ecpds.master.DataAccessInterface;

/** Monitor's read-only, version-pinned access to the shared inspection engine. */
public final class MonitorInspection {
    private MonitorInspection() {
    }

    public static boolean supports(final String scanner) {
        // A multi-file object (e.g. a Zarr store) can only be inspected from the Data Portal.
        return InspectionService.supports(scanner) && !InspectionService.usesStore(scanner);
    }

    public static boolean reserve() {
        return InspectionService.reserve();
    }

    /** Caller must reserve a slot immediately before invoking this method. */
    public static void stream(final OutputStream output, final DataAccessInterface access, final String destination,
            final String transfer, final String scanner, final long from, final int count, final String ifMatch,
            final String user, final String scheme, final String local, final String remote) throws IOException {
        final var seconds = Math.max(1, Math.min(3600, Cnf.at("Inspection", "monitorMaxSeconds", 60)));
        final var maxMessages = Math.max(1, Cnf.at("Inspection", "monitorMaxMessages", 100000));
        InspectionService.stream(output, scanner, from, count, maxMessages, Duration.ofSeconds(seconds), control -> {
            final var path = "DataTransferId=" + transfer;
            final var element = access.get(destination, path);
            if (element == null || element.isDirectory() || element.getETag() == null || element.getSize() == null) {
                throw new IOException("Not a regular versioned file");
            }
            final var etag = element.getETag();
            if (ifMatch != null && !"*".equals(ifMatch) && Arrays.stream(ifMatch.split(","))
                    .noneMatch(value -> etag.equals(value.trim()) || ("\"" + etag + "\"").equals(value.trim()))) {
                throw new InspectionService.VersionChanged();
            }
            final long size = Long.parseLong(element.getSize());
            if (size < 0) {
                throw new IOException("Invalid file size");
            }
            final var input = new RangeInput(access, destination, transfer, etag, size, control, user, scheme, local,
                    remote);
            return new InspectionService.Source(input, etag, () -> {
                final var current = access.get(destination, path);
                if (current == null || current.isDirectory() || !etag.equals(current.getETag())
                        || !element.getSize().equals(current.getSize())) {
                    throw new InspectionService.VersionChanged();
                }
            });
        }, () -> {
        });
    }

    private static final class RangeInput extends InputStream implements PayloadSkipper, InspectionSeekable {
        private final DataAccessInterface access;
        private final String destination, transfer, etag, user, scheme, local, remote;
        private final long size;
        private final InspectionService.Control control;
        private final byte[] buffer = new byte[65536];
        private long position, bufferStart = -1, fetched;
        private int bufferLength;

        RangeInput(final DataAccessInterface access, final String destination, final String transfer, final String etag,
                final long size, final InspectionService.Control control, final String user, final String scheme,
                final String local, final String remote) {
            this.access = access;
            this.destination = destination;
            this.transfer = transfer;
            this.etag = etag;
            this.size = size;
            this.control = control;
            this.user = user;
            this.scheme = scheme;
            this.local = local;
            this.remote = remote;
        }

        @Override
        public int read() throws IOException {
            final byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : Byte.toUnsignedInt(one[0]);
        }

        @Override
        public int read(final byte[] target, final int offset, final int length) throws IOException {
            java.util.Objects.checkFromIndexSize(offset, length, target.length);
            control.check();
            if (length == 0)
                return 0;
            if (position == size)
                return -1;
            if (position < bufferStart || position >= bufferStart + bufferLength)
                fill();
            final int index = (int) (position - bufferStart);
            final int n = Math.min(length, bufferLength - index);
            System.arraycopy(buffer, index, target, offset, n);
            position += n;
            return n;
        }

        private void fill() throws IOException {
            final int wanted = (int) Math.min(buffer.length, size - position);
            ProxySocket proxy = null;
            int received = 0;
            final long started = System.currentTimeMillis();
            final long nanos = System.nanoTime();
            boolean success = false;
            try {
                control.check();
                try {
                    final var proxies = access.getDownloadProxies(destination, transfer, etag,
                            List.of(new DownloadRange(position, wanted)), true);
                    if (proxies.size() != 1) {
                        access.cancelDownloadProxies(proxies);
                        throw new IOException("Unexpected number of inspection tickets");
                    }
                    proxy = proxies.getFirst();
                } catch (final ecmwf.ecpds.master.MasterException failure) {
                    if (failure.getMessage() != null && failure.getMessage().contains("File version changed")) {
                        throw new InspectionService.VersionChanged();
                    }
                    throw new IOException("Cannot open inspection range", failure);
                }
                final var routed = proxy.getObject(DataTransfer.class.getName());
                if (!(routed instanceof DataTransfer dataTransfer) || dataTransfer.getDataFile() == null
                        || !etag.equals(DataFileVersion.etag(dataTransfer.getDataFile()))
                        || !destination.equals(dataTransfer.getDestinationName())
                        || Long.parseLong(transfer) != dataTransfer.getId()) {
                    throw new InspectionService.VersionChanged();
                }
                control.check();
                try (var input = proxy.getDataInputStream(control::attach)) {
                    final long rate = proxy.getMaxBytesPerSec();
                    while (received < wanted) {
                        control.check();
                        if (rate > 0) {
                            final long due = (long) ((double) received * 1_000_000_000d / rate);
                            final long delay = due - (System.nanoTime() - nanos);
                            if (delay > 0) {
                                try {
                                    TimeUnit.NANOSECONDS.sleep(Math.min(delay, 50_000_000L));
                                } catch (final InterruptedException e) {
                                    Thread.currentThread().interrupt();
                                    throw new IOException("Inspection interrupted", e);
                                }
                                continue;
                            }
                        }
                        final int n = input.read(buffer, received,
                                rate > 0 ? (int) Math.min(wanted - received, Math.min(rate, 8192)) : wanted - received);
                        if (n < 0)
                            throw new EOFException("Truncated inspection range");
                        received += n;
                        fetched += n;
                    }
                }
                bufferStart = position;
                bufferLength = wanted;
                success = true;
            } finally {
                if (proxy != null) {
                    try {
                        access.cancelDownloadProxies(List.of(proxy));
                    } catch (final Exception failure) {
                        success = false;
                        throw new IOException("Cannot cancel inspection ticket", failure);
                    } finally {
                        if (received > 0) {
                            final var event = new ProxyEvent(proxy);
                            event.setUserType(ProxyEvent.UserType.WEB_USER);
                            event.setUserName(user);
                            event.setProtocol(scheme);
                            event.setLocalHost(local);
                            event.setRemoteHost(remote);
                            event.setStartTime(started);
                            event.setDuration(System.currentTimeMillis() - started);
                            event.setSent(received);
                            proxy.addObject(ProxyEvent.INSPECTION, Boolean.TRUE);
                            try {
                                access.recordDownloadEvent(proxy, success && !control.stopped());
                            } catch (final Exception failure) {
                                throw new IOException("Cannot record inspection traffic", failure);
                            }
                        }
                    }
                }
            }
        }

        @Override
        public long skip(final long n) throws IOException {
            control.check();
            final long amount = Math.min(Math.max(0, n), size - position);
            position += amount;
            return amount;
        }

        @Override
        public long skipPayload(final long n) throws IOException {
            return skip(n);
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
            if (offset < 0 || offset > size)
                throw new IOException("Invalid inspection offset");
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
    }
}
