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

package ecmwf.common.ssh;

/**
 * ECMWF Product Data Store (OpenECPDS) Project
 *
 * @author Laurent Gougeon - syi@ecmwf.int, ECMWF.
 * @version 6.7.9
 * @since 2025-07-23
 */

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.FilterInputStream;
import java.io.FilterOutputStream;
import java.io.FileNotFoundException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Hashtable;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.apache.sshd.common.session.Session;
import org.apache.sshd.scp.common.ScpFileOpener;
import org.apache.sshd.scp.common.ScpSourceStreamResolver;
import org.apache.sshd.scp.common.ScpTargetStreamResolver;
import org.apache.sshd.scp.common.helpers.ScpTimestampCommandDetails;

import ecmwf.common.ecaccess.EccmdException;
import ecmwf.common.ecaccess.FileListElement;
import ecmwf.common.ecaccess.UserSession;
import ecmwf.common.ectrans.ECtransOptions;
import ecmwf.common.technical.Cnf;
import ecmwf.common.technical.ProxyEvent;
import ecmwf.common.technical.ProxySocket;

/**
 * SCP file-opener that routes all I/O through the virtual ECPDS user session. This enables SCP downloads and uploads
 * via the same backend as SFTP, using {@link UserSession#getProxySocketInput} and
 * {@link UserSession#getProxySocketOutput} for streaming, and {@link UserSession#getFileListElement} for metadata.
 */
public final class MinaScpFileOpener implements ScpFileOpener {

    /** Default permissions: rw-r--r-- (regular file). */
    private static final Set<PosixFilePermission> DEFAULT_FILE_PERMS = Collections
            .unmodifiableSet(EnumSet.of(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE,
                    PosixFilePermission.GROUP_READ, PosixFilePermission.OTHERS_READ));

    /** Default permissions: rwxr-xr-x (directory). */
    private static final Set<PosixFilePermission> DEFAULT_DIR_PERMS = Collections.unmodifiableSet(EnumSet.of(
            PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE,
            PosixFilePermission.GROUP_READ, PosixFilePermission.GROUP_EXECUTE, PosixFilePermission.OTHERS_READ,
            PosixFilePermission.OTHERS_EXECUTE));

    /**
     * Resolves the SCP command path to a NIO {@link Path}. The returned path is always absolute and is used only as a
     * virtual-path carrier — it is never opened on the real local filesystem.
     */
    @Override
    public Path resolveLocalPath(final Session session, final FileSystem fileSystem, final String path)
            throws IOException {
        return new VirtualEcpdsPath(path.startsWith("/") ? path : "/" + path);
    }

    @Override
    public Path resolveOutgoingFilePath(final Session session, final Path path, final LinkOption... options)
            throws IOException {
        try {
            element(session, path);
            return path;
        } catch (final EccmdException e) {
            throw new IOException(e.getMessage(), e);
        }
    }

    @Override
    public boolean sendAsDirectory(final Session session, final Path path, final LinkOption... options)
            throws IOException {
        try {
            return element(session, path).isDirectory();
        } catch (final EccmdException e) {
            return false;
        }
    }

    @Override
    public boolean sendAsRegularFile(final Session session, final Path path, final LinkOption... options)
            throws IOException {
        try {
            return !element(session, path).isDirectory();
        } catch (final EccmdException e) {
            return false;
        }
    }

    @Override
    public BasicFileAttributes getLocalBasicFileAttributes(final Session session, final Path path,
            final LinkOption... options) throws IOException {
        try {
            return new VirtualFileAttributes(element(session, path));
        } catch (final EccmdException e) {
            throw new NoSuchFileException(virtualPath(path), null, e.getMessage());
        }
    }

    @Override
    public Set<PosixFilePermission> getLocalFilePermissions(final Session session, final Path path,
            final LinkOption... options) throws IOException {
        try {
            return element(session, path).isDirectory() ? DEFAULT_DIR_PERMS : DEFAULT_FILE_PERMS;
        } catch (final EccmdException e) {
            return DEFAULT_FILE_PERMS;
        }
    }

    /**
     * Returns the virtual children of a directory. Uses {@link UserSession#getFileList} to enumerate entries and maps
     * each name to a child path under {@code path}.
     */
    @Override
    public DirectoryStream<Path> getLocalFolderChildren(final Session session, final Path path) throws IOException {
        try {
            final var user = userSession(session);
            final FileListElement[] elements;
            if (MinaFileSystemAccessor.isVirtualRoot(user, virtualPath(path))) {
                final var domains = new ArrayList<FileListElement>();
                final var hidden = Cnf.listAt("SshPlugin", "hidden");
                for (final var domain : Cnf.at("FtpDomainList", new Hashtable<>()).keySet()) {
                    if (!"*".equals(domain) && !hidden.contains(domain)) {
                        final var entry = directory(user, domain.toUpperCase());
                        domains.add(entry);
                    }
                }
                elements = domains.toArray(FileListElement[]::new);
            } else {
                elements = user.getFileList(backendPath(session, path));
            }
            final List<Path> children = new ArrayList<>();
            if (elements != null) {
                for (final var e : elements) {
                    children.add(path.resolve(checkedName(path, e.getName())));
                }
            }
            return new ListDirectoryStream(children);
        } catch (final EccmdException e) {
            throw new IOException("Cannot list directory: " + virtualPath(path), e);
        }
    }

    /**
     * Returns virtual paths whose names match {@code pattern} inside the directory at {@code path}. If {@code path}
     * points to a regular file, returns it directly.
     */
    @Override
    public Iterable<Path> getMatchingFilesToSend(final Session session, final Path path, final String pattern)
            throws IOException {
        if (pattern == null || pattern.isEmpty()) {
            return Collections.emptyList();
        }
        // Resolve through the virtual filesystem first
        try {
            final var element = element(session, path);
            if (!element.isDirectory()) {
                return Collections.singletonList(path);
            }
        } catch (final EccmdException e) {
            // Path not found — return empty
            return Collections.emptyList();
        }
        // Directory: list children and apply glob pattern
        final PathMatcher matcher = FileSystems.getDefault().getPathMatcher("glob:" + pattern);
        final List<Path> result = new ArrayList<>();
        try (final var children = getLocalFolderChildren(session, path)) {
            for (final var child : children) {
                if (matcher.matches(FileSystems.getDefault().getPath(child.getFileName().toString()))) {
                    result.add(child);
                }
            }
        }
        return result;
    }

    /**
     * Resolves the incoming target path for an SCP upload. If the target path is an existing virtual directory the
     * uploaded file is placed inside it (as {@code path/name}); otherwise the file is created at {@code path} directly.
     */
    @Override
    public Path resolveIncomingFilePath(final Session session, final Path path, final String name,
            final boolean recursive, final Set<PosixFilePermission> perms, final ScpTimestampCommandDetails time)
            throws IOException {
        final var checkedName = checkedName(path, name);
        Path target = path;
        try {
            if (elementUnchecked(session, path).isDirectory()) {
                target = path.resolve(checkedName);
            }
        } catch (final FileNotFoundException | NoSuchFileException ignored) {
            // A new directory may be the requested target.
        } catch (final EccmdException e) {
            throw new IOException(e.getMessage(), e);
        }
        try {
            if (!elementUnchecked(session, target).isDirectory()) {
                throw new IOException("Target is not a directory: " + target);
            }
        } catch (final FileNotFoundException | NoSuchFileException e) {
            try {
                userSession(session).mkdir(backendPath(session, target));
            } catch (final EccmdException failure) {
                throw new IOException(failure.getMessage(), failure);
            }
        } catch (final EccmdException e) {
            throw new IOException(e.getMessage(), e);
        }
        return target;
    }

    /**
     * Resolves the root receive location for an SCP upload. Returns {@code path} unchanged; directory creation, if
     * needed, is handled by the backend.
     */
    @Override
    public Path resolveIncomingReceiveLocation(final Session session, final Path path, final boolean recursive,
            final boolean shouldBeDir, final boolean preserve) throws IOException {
        if (shouldBeDir) {
            try {
                if (!elementUnchecked(session, path).isDirectory()) {
                    throw new IOException("Target is not a directory: " + path);
                }
            } catch (final EccmdException e) {
                throw new IOException(e.getMessage(), e);
            }
        }
        return path;
    }

    // ---- Stream openers ------------------------------------------------------------------

    @Override
    public InputStream openRead(final Session session, final Path file, final long size,
            final Set<PosixFilePermission> permissions, final OpenOption... options) throws IOException {
        try {
            final var user = userSession(session);
            final var proxy = user.getProxySocketInput(backendPath(session, file), 0);
            final var transfer = new Transfer(session, proxy, false, size);
            return new FilterInputStream(transfer.input()) {
                @Override
                public int read() throws IOException {
                    final var value = in.read();
                    if (value >= 0) {
                        transfer.count(1);
                    }
                    return value;
                }

                @Override
                public int read(final byte[] bytes, final int offset, final int length) throws IOException {
                    final var count = in.read(bytes, offset, length);
                    if (count > 0) {
                        transfer.count(count);
                    }
                    return count;
                }

                @Override
                public void close() throws IOException {
                    transfer.close();
                }
            };
        } catch (final EccmdException e) {
            throw new IOException("Cannot open " + virtualPath(file) + " for reading: " + e.getMessage(), e);
        }
    }

    @Override
    public OutputStream openWrite(final Session session, final Path file, final long size,
            final Set<PosixFilePermission> permissions, final OpenOption... options) throws IOException {
        try {
            final var user = userSession(session);
            // MINA closes the target stream and sends its reply before reading the
            // sender's final SCP status. Retain the relay until that ordering is fixed.
            final var proxy = user.getProxySocketOutput(backendPath(session, file), 0, 0640);
            final var transfer = new Transfer(session, proxy, true, size);
            return new FilterOutputStream(transfer.output()) {
                @Override
                public void write(final int value) throws IOException {
                    out.write(value);
                    transfer.count(1);
                }

                @Override
                public void write(final byte[] bytes, final int offset, final int length) throws IOException {
                    out.write(bytes, offset, length);
                    transfer.count(length);
                }

                @Override
                public void close() throws IOException {
                    transfer.close();
                }
            };
        } catch (final EccmdException e) {
            throw new IOException("Cannot open " + virtualPath(file) + " for writing: " + e.getMessage(), e);
        }
    }

    // ---- Resolver factories --------------------------------------------------------------

    @Override
    public ScpSourceStreamResolver createScpSourceStreamResolver(final Session session, final Path path)
            throws IOException {
        final FileListElement element;
        try {
            element = element(session, path);
        } catch (final EccmdException e) {
            throw new NoSuchFileException(virtualPath(path), null, e.getMessage());
        }
        return new VirtualScpSourceStreamResolver(path, element, this, session);
    }

    @Override
    public ScpTargetStreamResolver createScpTargetStreamResolver(final Session session, final Path path)
            throws IOException {
        return new VirtualScpTargetStreamResolver(path, this, session);
    }

    // ---- Helpers -------------------------------------------------------------------------

    /**
     * Extracts the {@link UserSession} from the MINA SSH session attributes.
     *
     * @throws IOException
     *             if the session has not been authenticated
     */
    static UserSession userSession(final Session session) throws IOException {
        final var info = session.getAttribute(AuthenticationInfo.AUTHENTICATION_INFO);
        if (info == null) {
            throw new IOException("SCP session not authenticated");
        }
        return info.session();
    }

    /**
     * Returns the virtual path string (always absolute) encoded in a NIO {@link Path}.
     */
    static String virtualPath(final Path path) {
        final var s = path.toString();
        return s.startsWith("/") ? s : "/" + s;
    }

    private static String backendPath(final Session session, final Path path) throws IOException {
        return MinaFileSystemAccessor.getBackendPath(userSession(session), virtualPath(path));
    }

    private String checkedName(final Path parent, final String name) throws IOException {
        if (name == null || name.indexOf('\\') >= 0) {
            throw new IOException("Invalid SCP file name");
        }
        return checkRemoteFileName(parent.getFileSystem(), name);
    }

    private static FileListElement directory(final UserSession user, final String name) {
        final var element = new FileListElement();
        element.setName(name);
        element.setRight("drwxr-x---");
        element.setUser(user.getUser());
        element.setGroup("ecpds");
        element.setSize("2048");
        element.setTime(System.currentTimeMillis());
        return element;
    }

    private static FileListElement element(final Session session, final Path path) throws EccmdException, IOException {
        final var user = userSession(session);
        if (MinaFileSystemAccessor.isVirtualRoot(user, virtualPath(path))) {
            return directory(user, virtualPath(path));
        }
        final var backend = backendPath(session, path);
        final var element = user.getFileListElement(backend);
        user.checkFileMetadataPermission(backend, element);
        return element;
    }

    private static FileListElement elementUnchecked(final Session session, final Path path)
            throws EccmdException, IOException {
        final var user = userSession(session);
        return MinaFileSystemAccessor.isVirtualRoot(user, virtualPath(path)) ? directory(user, virtualPath(path))
                : user.getFileListElement(backendPath(session, path));
    }

    private static final class Transfer {
        private final Session session;
        private final UserSession user;
        private final ProxySocket proxy;
        private final boolean upload;
        private final long expected;
        private final long start = System.currentTimeMillis();
        private final InputStream input;
        private final OutputStream output;
        private final AtomicBoolean closed = new AtomicBoolean();
        private long bytes;

        Transfer(final Session session, final ProxySocket proxy, final boolean upload, final long expected)
                throws IOException {
            this.session = session;
            this.user = userSession(session);
            this.proxy = proxy;
            this.upload = upload;
            this.expected = expected;
            try {
                input = upload ? null : proxy.getDataInputStream();
                output = upload ? proxy.getDataOutputStream() : null;
            } catch (final IOException | RuntimeException e) {
                proxy.close();
                throw e;
            }
            if (upload) {
                user.startStreamIn();
            } else {
                user.startStreamOut();
            }
        }

        InputStream input() {
            return input;
        }

        OutputStream output() {
            return output;
        }

        void count(final int n) {
            bytes += n;
            if (upload) {
                user.addBytesIn(n);
            } else {
                user.addBytesOut(n);
            }
        }

        void close() throws IOException {
            if (!closed.compareAndSet(false, true)) {
                return;
            }
            IOException failure = null;
            try {
                try {
                    if (upload) {
                        output.close();
                    } else {
                        input.close();
                    }
                } catch (final IOException e) {
                    failure = e;
                }
                proxy.close();
                final var info = session.getAttribute(AuthenticationInfo.AUTHENTICATION_INFO);
                final var setup = user.getECtransSetup();
                ProxyEvent event = null;
                if (setup == null || setup.getBoolean(ECtransOptions.USER_PORTAL_TRIGGER_EVENT)) {
                    event = new ProxyEvent(proxy);
                    event.setProtocol("scp");
                    event.setLocalHost(MinaFileSystemAccessor.localHost());
                    event.setRemoteHost(info.host());
                    event.setUserType(ProxyEvent.UserType.DATA_USER);
                    event.setUserName(info.user());
                    event.setStartTime(start);
                    event.setDuration(System.currentTimeMillis() - start);
                    event.setSent(bytes);
                    event.setUpload(upload);
                }
                try {
                    if (!upload && (failure != null || expected >= 0 && bytes != expected)) {
                        user.cancelDownloads(List.of(proxy));
                        if (event != null) {
                            user.recordDownloadEvent(proxy, event, false);
                        }
                    } else {
                        user.check(proxy);
                    }
                } catch (final EccmdException | IOException e) {
                    if (failure == null) {
                        failure = new IOException("SCP transfer failed", e);
                    } else {
                        failure.addSuppressed(e);
                    }
                }
                if (expected >= 0 && bytes != expected && failure == null) {
                    failure = new IOException("Incomplete SCP transfer");
                }
                if (failure != null) {
                    throw failure;
                }
            } finally {
                proxy.close();
                if (upload) {
                    user.endStreamIn();
                } else {
                    user.endStreamOut();
                }
            }
        }
    }

    // ---- Inner types ---------------------------------------------------------------------

    /**
     * Exposes {@link FileListElement} metadata as {@link BasicFileAttributes}.
     */
    private static final class VirtualFileAttributes implements BasicFileAttributes {

        private final FileListElement element;

        VirtualFileAttributes(final FileListElement element) {
            this.element = element;
        }

        @Override
        public FileTime lastModifiedTime() {
            return FileTime.fromMillis(element.getTime());
        }

        @Override
        public FileTime lastAccessTime() {
            return lastModifiedTime();
        }

        @Override
        public FileTime creationTime() {
            return lastModifiedTime();
        }

        @Override
        public boolean isRegularFile() {
            return !element.isDirectory();
        }

        @Override
        public boolean isDirectory() {
            return element.isDirectory();
        }

        @Override
        public boolean isSymbolicLink() {
            return false;
        }

        @Override
        public boolean isOther() {
            return false;
        }

        @Override
        public long size() {
            try {
                return Long.parseLong(element.getSize().trim());
            } catch (final NumberFormatException e) {
                return 0L;
            }
        }

        @Override
        public Object fileKey() {
            return null;
        }
    }

    /**
     * SCP source resolver for a virtual file (download).
     */
    private record VirtualScpSourceStreamResolver(Path path, FileListElement element, MinaScpFileOpener opener,
            Session session) implements ScpSourceStreamResolver {

        @Override
        public String getFileName() {
            return path.getFileName().toString();
        }

        @Override
        public Path getEventListenerFilePath() {
            return path;
        }

        @Override
        public Collection<PosixFilePermission> getPermissions() {
            return DEFAULT_FILE_PERMS;
        }

        @Override
        public ScpTimestampCommandDetails getTimestamp() {
            // ScpTimestampCommandDetails expects seconds since epoch
            final long secs = TimeUnit.MILLISECONDS.toSeconds(element.getTime());
            return new ScpTimestampCommandDetails(secs, secs);
        }

        @Override
        public long getSize() {
            try {
                return Long.parseLong(element.getSize().trim());
            } catch (final NumberFormatException e) {
                return 0L;
            }
        }

        @Override
        public InputStream resolveSourceStream(final Session session, final long size,
                final Set<PosixFilePermission> perms, final OpenOption... options) throws IOException {
            return opener.openRead(session, path, size, perms, options);
        }
    }

    /**
     * SCP target resolver for a virtual file (upload).
     */
    private record VirtualScpTargetStreamResolver(Path path, MinaScpFileOpener opener, Session session)
            implements ScpTargetStreamResolver {

        @Override
        public Path getEventListenerFilePath() {
            return path;
        }

        @Override
        public OutputStream resolveTargetStream(final Session session, final String name, final long length,
                final Set<PosixFilePermission> perms, final OpenOption... options) throws IOException {
            // If target is an existing virtual directory, place the file inside it
            Path target = path;
            try {
                if (elementUnchecked(session, path).isDirectory()) {
                    target = path.resolve(opener.checkedName(path, name));
                }
            } catch (final FileNotFoundException | NoSuchFileException ignored) {
                // Target does not exist — use it as the destination filename directly
            } catch (final EccmdException e) {
                throw new IOException(e.getMessage(), e);
            }
            return opener.openWrite(session, target, length, perms, options);
        }

        @Override
        public void postProcessReceivedData(final String fileName, final boolean preserve,
                final Set<PosixFilePermission> perms, final ScpTimestampCommandDetails timestamp) {
            // No post-processing needed: the backend handles data persistence
        }
    }

    /**
     * Simple {@link DirectoryStream} backed by a pre-populated {@link List}.
     */
    private static final class ListDirectoryStream implements DirectoryStream<Path> {

        private final List<Path> paths;

        ListDirectoryStream(final List<Path> paths) {
            this.paths = paths;
        }

        @Override
        public Iterator<Path> iterator() {
            return paths.iterator();
        }

        @Override
        public void close() {
            // Nothing to close
        }
    }
}
