// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.ArrayList;

import ecmwf.common.ecaccess.EccmdException;
import ecmwf.common.ecaccess.UserSession;
import ecmwf.common.ecaccess.UserSession.DownloadFile;
import ecmwf.common.technical.ProxyEvent;
import ecmwf.common.technical.ProxySocket;

/**
 * The files of a multi-file object (e.g. a Zarr store) of the Data Portal. Every file is looked up and downloaded
 * through the session of the user, so the permissions of each path apply, and the traffic of all the reads is recorded
 * as one inspection event, as for the inspection of a single file.
 */
final class PortalInspectionStore implements InspectionStore, InspectionInput.Accounting {
    private final UserSession session;
    private final String root;
    private final InspectionService.Control control;
    private final String scheme;
    private final String localHost;
    private final String remoteHost;
    private final long started = System.currentTimeMillis();
    private ProxySocket firstProxy;
    private long fetched;
    private boolean failed;
    private boolean closed;

    /**
     * Instantiates a new portal inspection store.
     *
     * @param session
     *            the session of the user
     * @param root
     *            the name of the root directory as known by the session
     * @param control
     *            the control of the inspection
     * @param scheme
     *            the scheme of the request
     * @param localHost
     *            the local host
     * @param remoteHost
     *            the remote host
     */
    PortalInspectionStore(final UserSession session, final String root, final InspectionService.Control control,
            final String scheme, final String localHost, final String remoteHost) {
        this.session = session;
        this.root = root;
        this.control = control;
        this.scheme = scheme;
        this.localHost = localHost;
        this.remoteHost = remoteHost;
        session.startStreamOut();
    }

    /** An empty stream whose closing releases the store. */
    static final class Input extends java.io.InputStream {
        private final PortalInspectionStore store;

        Input(final PortalInspectionStore store) {
            this.store = store;
        }

        @Override
        public int read() {
            return -1;
        }

        @Override
        public void close() throws IOException {
            store.close();
        }
    }

    private static void check(final String path) throws IOException {
        if (path == null || path.startsWith("/") || path.endsWith("/")
                || path.chars().anyMatch(c -> c < 32 || c == 127 || c == '\\')) {
            throw new IOException("Invalid inspection path");
        }
        for (final var part : path.split("/", -1)) {
            if (!path.isEmpty() && (part.isEmpty() || ".".equals(part) || "..".equals(part))) {
                throw new IOException("Invalid inspection path");
            }
        }
    }

    private String name(final String path) throws IOException {
        check(path);
        return path.isEmpty() ? root : root + "/" + path;
    }

    private DownloadFile prepare(final String path) throws IOException {
        control.check();
        try {
            return session.prepareDownload(name(path));
        } catch (final FileNotFoundException absent) {
            return null;
        } catch (final EccmdException failure) {
            throw new IOException(
                    "Cannot access " + (failure.getMessage() == null ? "file" : "file: " + failure.getMessage()),
                    failure);
        }
    }

    @Override
    public String etag(final String path) throws IOException {
        final var download = prepare(path);
        if (download == null || download.element().isDirectory()) {
            return null;
        }
        return download.element().getETag();
    }

    @Override
    public Content read(final String path, final int maxBytes) throws IOException {
        final var download = prepare(path);
        if (download == null || download.element().isDirectory()) {
            return null;
        }
        final var element = download.element();
        if (element.getSize() == null || element.getComment() == null || element.getETag() == null
                || download.opener() == null) {
            throw new IOException("Not a regular versioned file");
        }
        final long size = Long.parseLong(element.getSize());
        if (size < 0) {
            throw new IOException("Invalid file size");
        }
        final var wanted = (int) Math.min(size, Math.max(0, maxBytes));
        if (wanted == 0) {
            return new Content(new byte[0], size);
        }
        try (var input = new InspectionInput(session, download, element.getETag(), size, control, scheme, localHost,
                remoteHost, this)) {
            final var bytes = input.readNBytes(wanted);
            if (bytes.length != wanted) {
                throw new IOException("Truncated inspection file");
            }
            return new Content(bytes, size);
        }
    }

    @Override
    public Listing list(final String path, final int maxEntries) throws IOException {
        control.check();
        try {
            final var elements = session.getFileList(name(path));
            if (elements == null) {
                return null;
            }
            final var entries = new ArrayList<Entry>();
            var truncated = false;
            for (final var element : elements) {
                if (entries.size() >= maxEntries) {
                    truncated = true;
                    break;
                }
                if (element.getName() != null) {
                    entries.add(new Entry(element.getName(), element.isDirectory()));
                }
            }
            return new Listing(entries, truncated);
        } catch (final FileNotFoundException absent) {
            return null;
        } catch (final EccmdException failure) {
            throw new IOException("Cannot list directory", failure);
        }
    }

    @Override
    public synchronized long fetched() {
        return fetched;
    }

    @Override
    public synchronized void closed(final ProxySocket proxy, final long bytes, final boolean failure) {
        if (firstProxy == null) {
            firstProxy = proxy;
        }
        fetched += bytes;
        failed |= failure;
    }

    @Override
    public void close() throws IOException {
        final ProxySocket proxy;
        final long total;
        final boolean failure;
        synchronized (this) {
            if (closed) {
                return;
            }
            closed = true;
            proxy = firstProxy;
            total = fetched;
            failure = failed;
        }
        try {
            if (proxy != null && total > 0) {
                final var event = new ProxyEvent(proxy);
                event.setProtocol(scheme);
                event.setLocalHost(localHost);
                event.setRemoteHost(remoteHost);
                event.setUserType(ProxyEvent.UserType.DATA_USER);
                event.setUserName(session.getUser());
                event.setStartTime(started);
                event.setDuration(System.currentTimeMillis() - started);
                event.setSent(total);
                try {
                    proxy.addObject(ProxyEvent.INSPECTION, Boolean.TRUE);
                    session.recordDownloadEvent(proxy, event, !failure && !control.stopped());
                } catch (final EccmdException failureToRecord) {
                    throw new IOException("Cannot record inspection traffic", failureToRecord);
                }
            }
        } finally {
            session.endStreamOut();
        }
    }
}
