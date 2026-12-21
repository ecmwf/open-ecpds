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
package ecmwf.common.ftpd;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import org.apache.ftpserver.ftplet.DataType;
import org.apache.ftpserver.ftplet.FileSystemView;
import org.apache.ftpserver.ftplet.FtpException;
import org.apache.ftpserver.ftplet.FtpFile;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import ecmwf.common.ecaccess.EccmdException;
import ecmwf.common.ecaccess.FileListElement;
import ecmwf.common.ecaccess.NativeAuthenticationProvider;
import ecmwf.common.ectrans.ECtransOptions;
import ecmwf.common.technical.ProxyEvent;
import ecmwf.common.technical.ProxySocket;
import ecmwf.common.text.Format;

final class NativeFtpFileSystem implements FileSystemView {
    private static final Logger LOG = LogManager.getLogger(NativeFtpFileSystem.class);
    final CurrentContext context;
    // Mutations must also work for accounts without read/list permissions.
    String mutation;
    private final String protocol;
    private final String home;
    private final AtomicBoolean closed = new AtomicBoolean();
    private final Set<Transfer> transfers = ConcurrentHashMap.newKeySet();
    /** Listing fetched ahead of the LIST/NLST/MLSD command that is about to format it. */
    private volatile Prefetched prefetched;

    private record Prefetched(String path, List<FtpFile> files) {
    }

    /**
     * Lists the directory before the FTP server formats it, so that a backend failure can be reported to the client
     * instead of being sent as an empty (but successful) listing. The result is consumed by the next
     * {@link File#listFiles()} on the same path.
     */
    void prefetch(final File directory) throws EccmdException, IOException {
        prefetched = new Prefetched(directory.getAbsolutePath(), directory.list());
    }

    void clearPrefetch() {
        prefetched = null;
    }

    NativeFtpFileSystem(final CurrentContext context, final String protocol) {
        this.context = context;
        this.protocol = protocol;
        home = workingPath();
    }

    static String invoke(final CurrentContext context, final Consumer<CurrentContext> command) {
        final var text = new StringWriter();
        context.out = new PrintWriter(text);
        command.accept(context);
        context.out.flush();
        return text.toString();
    }

    private String workingPath() {
        final var path = context.getPath();
        return context.browser && !"*".equals(context.domainName)
                ? "/" + context.domainName.toUpperCase(java.util.Locale.ROOT) + ("/".equals(path) ? "" : path) : path;
    }

    @Override
    public FtpFile getHomeDirectory() throws FtpException {
        return currentDirectory(home);
    }

    @Override
    public FtpFile getWorkingDirectory() throws FtpException {
        return currentDirectory(workingPath());
    }

    private FtpFile currentDirectory(final String path) throws FtpException {
        try {
            return new File(path, Util.getPath(context, path, false, false), directory(path), false);
        } catch (final FileNotFoundException e) {
            if ("*".equals(e.getMessage())) {
                return new File(path, null, directory(path), true);
            }
            throw new FtpException("Virtual directory is unavailable", e);
        }
    }

    @Override
    public boolean changeWorkingDirectory(final String path) {
        return invoke(context, ctx -> new CWD(ctx, path)).startsWith("250");
    }

    @Override
    public FtpFile getFile(final String requested) throws FtpException {
        if (closed.get() || requested == null || requested.indexOf('\r') >= 0 || requested.indexOf('\n') >= 0
                || requested.indexOf('\0') >= 0) {
            throw new FtpException("Invalid or closed virtual path");
        }
        try {
            final var path = Format
                    .normalizePath(requested.startsWith("/") ? requested : workingPath() + "/" + requested);
            final String backend;
            try {
                backend = Util.getPath(context, path, false, false);
            } catch (final FileNotFoundException e) {
                if ("*".equals(e.getMessage())) {
                    return new File(path, null, directory(path), true);
                }
                throw e;
            }
            FileListElement element;
            try {
                element = context.session.getFileListElement(backend);
                if (mutation == null) {
                    context.session.checkFileMetadataPermission(backend, element);
                }
            } catch (final FileNotFoundException e) {
                element = null;
            }
            return new File(path, backend, element, false);
        } catch (final EccmdException | IOException e) {
            throw new FtpException("Virtual path is unavailable", e);
        }
    }

    private FileListElement directory(final String name) {
        final var element = new FileListElement();
        element.setName(name);
        element.setRight("drwxr-x---");
        element.setUser(context.user);
        element.setGroup(context.session.getDefaultGroup());
        element.setSize("0");
        element.setTime(0);
        return element;
    }

    @Override
    public boolean isRandomAccessible() {
        return true;
    }

    @Override
    public void dispose() {
        final List<Transfer> pending;
        synchronized (transfers) {
            if (!closed.compareAndSet(false, true)) {
                return;
            }
            pending = List.copyOf(transfers);
        }
        // The session must always be closed, whatever happens to the unfinished transfers or to the logout
        // event: closing it releases the user's connection slot. This method runs only once, so nothing else
        // would release it.
        try {
            for (final var transfer : pending) {
                try {
                    transfer.proxy.close();
                    transfer.close();
                } catch (final IOException | RuntimeException e) {
                    LOG.debug("Closing unfinished FTP transfer", e);
                }
            }
            context.newEvent("logout", null, false);
        } catch (final RuntimeException e) {
            LOG.debug("Closing FTP session", e);
        } finally {
            context.session.close(true);
        }
    }

    final class File implements FtpFile {
        private final String path;
        final String backend;
        private final FileListElement element;
        private final boolean domains;

        File(final String path, final String backend, final FileListElement element, final boolean domains) {
            this.path = path;
            this.backend = backend;
            this.element = element;
            this.domains = domains;
        }

        @Override
        public String getAbsolutePath() {
            return path;
        }

        @Override
        public String getName() {
            return path.substring(path.lastIndexOf('/') + 1);
        }

        @Override
        public boolean isHidden() {
            // Nothing is hidden: the library leaves the hidden files out of the listings (unless the client sends -a),
            // and the clients upload to a temporary name starting with a dot and check or rename it afterwards.
            return false;
        }

        @Override
        public boolean isDirectory() {
            return element != null && element.isDirectory();
        }

        @Override
        public boolean isFile() {
            return element != null && !element.isDirectory();
        }

        @Override
        public boolean doesExist() {
            return element != null;
        }

        @Override
        public boolean isReadable() {
            return domains || context.session.hasPermission(isDirectory() ? "dir" : "get");
        }

        @Override
        public boolean isWritable() {
            if ("RNTO".equals(mutation)) {
                return !domains && context.session.hasPermission("rename");
            }
            return !domains && (context.session.hasPermission("put") || context.session.hasPermission("mkdir"));
        }

        @Override
        public boolean isRemovable() {
            return !domains && context.session.hasPermission(isDirectory() ? "rmdir" : "delete");
        }

        @Override
        public String getOwnerName() {
            return element == null || element.getUser() == null ? context.user : element.getUser();
        }

        @Override
        public String getGroupName() {
            return element == null || element.getGroup() == null ? context.session.getDefaultGroup()
                    : element.getGroup();
        }

        @Override
        public int getLinkCount() {
            return 1;
        }

        @Override
        public long getLastModified() {
            return element == null ? 0 : Math.max(0, element.getTime());
        }

        @Override
        public boolean setLastModified(final long time) {
            return false;
        }

        @Override
        public long getSize() {
            if (element == null || element.getSize() == null) {
                return 0;
            }
            try {
                return Long.parseLong(element.getSize());
            } catch (final NumberFormatException e) {
                return 0;
            }
        }

        @Override
        public Object getPhysicalFile() {
            return null;
        }

        @Override
        public boolean mkdir() {
            try {
                context.session.mkdir(backend);
                return true;
            } catch (final EccmdException | IOException e) {
                return false;
            }
        }

        @Override
        public boolean delete() {
            try {
                if (isDirectory()) {
                    context.session.rmdir(backend);
                } else {
                    context.session.deleteFile(backend, false);
                }
                return true;
            } catch (final EccmdException | IOException e) {
                return false;
            }
        }

        @Override
        public boolean move(final FtpFile destination) {
            if (!(destination instanceof final File target) || backend == null || target.backend == null) {
                return false;
            }
            try {
                context.session.moveFile(backend, target.backend);
                return true;
            } catch (final EccmdException | IOException e) {
                // The FTP server only sends a generic reply, so keep the reason in the log
                LOG.warn("FTP rename of {} to {} failed for user {}", backend, target.backend, context.user, e);
                return false;
            }
        }

        @Override
        public List<? extends FtpFile> listFiles() {
            final var ready = prefetched;
            if (ready != null && ready.path().equals(path)) {
                prefetched = null;
                return ready.files();
            }
            try {
                return list();
            } catch (final EccmdException | IOException e) {
                // The FTP server turns null into an empty listing, so make the failure visible
                LOG.warn("FTP listing of {} failed for user {}", path, context.user, e);
                return null;
            }
        }

        List<FtpFile> list() throws EccmdException, IOException {
            final var result = new ArrayList<FtpFile>();
            if (domains) {
                for (final var name : DOMAIN.getDomainsList().trim().split("\\s+")) {
                    if (!name.isEmpty()) {
                        result.add(new File("/" + name, Util.getPath(context, "/" + name, false, false),
                                directory(name), false));
                    }
                }
            } else {
                for (final var child : context.session.getFileList(backend)) {
                    final var name = child.getName();
                    if (name != null && !name.contains("/") && !name.contains("\r") && !name.contains("\n")
                            && !name.equals(".") && !name.equals("..")) {
                        result.add(new File(Format.normalizePath(path + "/" + name),
                                backend.replaceAll("/$", "") + "/" + name, child, false));
                    }
                }
            }
            result.sort(Comparator.comparing(FtpFile::getName));
            return List.copyOf(result);
        }

        @Override
        public OutputStream createOutputStream(final long offset) throws IOException {
            try {
                final var proxy = context.session.getPreparedProxySocketOutput(backend, offset, context.umask);
                final boolean direct = proxy.hasDirectUploadTransport();
                return new UploadOutput(open(proxy, true, direct));
            } catch (final EccmdException e) {
                throw new IOException("Upload is not permitted", e);
            }
        }

        @Override
        public InputStream createInputStream(final long offset) throws IOException {
            try {
                final var transfer = open(context.session.getProxySocketInput(backend, offset), false, false);
                return new InputStream() {
                    @Override
                    public int read() throws IOException {
                        final var buffer = new byte[1];
                        return read(buffer, 0, 1) < 0 ? -1 : buffer[0] & 0xff;
                    }

                    @Override
                    public int read(final byte[] bytes, final int from, final int length) throws IOException {
                        final var count = transfer.input.read(bytes, from, length);
                        if (count > 0) {
                            transfer.bytes += count;
                            context.session.addBytesOut(count);
                        }
                        return count;
                    }

                    @Override
                    public void close() throws IOException {
                        transfer.close();
                    }
                };
            } catch (final EccmdException e) {
                throw new IOException("Download is not permitted", e);
            }
        }

        private Transfer open(final ProxySocket proxy, final boolean upload, final boolean direct) throws IOException {
            try {
                final var transfer = new Transfer(proxy, upload, direct);
                synchronized (transfers) {
                    if (closed.get()) {
                        throw new IOException("Session closed");
                    }
                    if (upload) {
                        context.session.startStreamIn();
                    } else {
                        context.session.startStreamOut();
                    }
                    transfers.add(transfer);
                }
                return transfer;
            } catch (final IOException | RuntimeException e) {
                proxy.close();
                throw e;
            }
        }
    }

    private final class UploadOutput extends OutputStream {
        private final Transfer transfer;

        UploadOutput(final Transfer transfer) {
            this.transfer = transfer;
        }

        @Override
        public void write(final int value) throws IOException {
            write(new byte[] { (byte) value }, 0, 1);
        }

        @Override
        public void write(final byte[] bytes, final int from, final int length) throws IOException {
            transfer.output.write(bytes, from, length);
            transfer.bytes += length;
            context.session.addBytesIn(length);
        }

        @Override
        public void close() throws IOException {
            transfer.close();
        }
    }

    void finishUpload(final OutputStream output, final long acceptedBytes, final DataType dataType) throws IOException {
        if (!(output instanceof final UploadOutput upload)) {
            throw new IOException("Unexpected FTP upload stream");
        }
        upload.transfer.finishUpload(acceptedBytes, dataType);
    }

    // The command marks completion only after the client's data channel finishes.
    void completeTransfers() {
        transfers.forEach(transfer -> transfer.complete = true);
    }

    long transferredBytes() {
        return transfers.stream().mapToLong(transfer -> transfer.bytes).sum();
    }

    final class Transfer implements AutoCloseable {
        final ProxySocket proxy;
        final boolean upload;
        final boolean direct;
        final InputStream input;
        final OutputStream output;
        final long start = System.currentTimeMillis();
        final AtomicBoolean finished = new AtomicBoolean();
        volatile long bytes;
        boolean complete;
        volatile boolean directFinished;

        Transfer(final ProxySocket proxy, final boolean upload, final boolean direct) throws IOException {
            this.proxy = proxy;
            this.upload = upload;
            this.direct = direct;
            input = upload ? null : new java.io.BufferedInputStream(proxy.getDataInputStream(), context.buffer);
            if (upload) {
                final var stream = proxy.getDataOutputStream();
                // Closing an outer buffer would flush the direct sender after its terminal record.
                output = direct ? stream : new java.io.BufferedOutputStream(stream, context.buffer);
            } else {
                output = null;
            }
        }

        void finishUpload(final long acceptedBytes, final DataType dataType) throws IOException {
            if (!direct) {
                return;
            }
            // FTPServer returns wire bytes, while TYPE A writes converted bytes to the backend.
            if (finished.get() || acceptedBytes < 0 || dataType != DataType.BINARY && dataType != DataType.ASCII
                    || dataType == DataType.BINARY && bytes != acceptedBytes) {
                throw new IOException("FTP upload did not complete");
            }
            output.flush();
            if (finished.get()) {
                throw new IOException("FTP upload was cancelled");
            }
            proxy.finishUpload();
            if (finished.get()) {
                throw new IOException("FTP upload was cancelled during completion");
            }
            directFinished = true;
        }

        @Override
        public void close() throws IOException {
            if (!finished.compareAndSet(false, true)) {
                return;
            }
            IOException failure = null;
            try {
                if (direct && !directFinished) {
                    proxy.close();
                }
                try {
                    if (upload) {
                        output.close();
                    } else {
                        input.close();
                    }
                } catch (final IOException e) {
                    complete = false;
                    failure = e;
                }
                final var setup = context.session.getECtransSetup();
                ProxyEvent event = null;
                if (!direct && (setup == null || setup.getBoolean(ECtransOptions.USER_PORTAL_TRIGGER_EVENT))) {
                    event = new ProxyEvent(proxy);
                    event.setProtocol(protocol);
                    event.setLocalHost(NativeAuthenticationProvider.getInstance().getRoot());
                    event.setRemoteHost(context.remoteIP.getHostAddress());
                    event.setUserType(ProxyEvent.UserType.DATA_USER);
                    event.setUserName(context.user);
                    event.setStartTime(start);
                    event.setDuration(System.currentTimeMillis() - start);
                    event.setSent(bytes);
                    event.setUpload(upload);
                }
                if (!direct) {
                    if (!complete && !upload) {
                        context.session.cancelDownloads(List.of(proxy));
                        if (event != null) {
                            context.session.recordDownloadEvent(proxy, event, false);
                        }
                    } else {
                        context.session.check(proxy);
                    }
                }
                if (!complete) {
                    throw failure == null ? new IOException("Transfer aborted") : failure;
                }
                if (!direct) {
                    context.newEvent(upload ? "put " + context.domainName : "get " + context.domainName, null, false);
                }
            } catch (final EccmdException e) {
                throw new IOException("Backend transfer failed", e);
            } catch (final Exception e) {
                if (failure != null && failure != e) {
                    e.addSuppressed(failure);
                }
                if (e instanceof final IOException io) {
                    throw io;
                }
                throw new IOException("Backend transfer failed", e);
            } finally {
                transfers.remove(this);
                proxy.close();
                if (upload) {
                    context.session.endStreamIn();
                } else {
                    context.session.endStreamOut();
                }
            }
        }
    }
}
