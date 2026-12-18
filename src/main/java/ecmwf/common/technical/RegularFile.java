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

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;
import java.nio.channels.FileChannel;
import java.nio.channels.ReadableByteChannel;
import java.nio.channels.WritableByteChannel;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.TimeUnit;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import ecmwf.common.text.Format;

/**
 * The Class RegularFile.
 */
public final class RegularFile extends GenericFile {
    /** The Constant _log. */
    private static final Logger _log = LogManager.getLogger(RegularFile.class);

    private static final SecureRandom STAGING_RANDOM = new SecureRandom();

    /** The Constant FD_SYNC. */
    private static final boolean FD_SYNC = Cnf.at("IO", "fdSync", true);

    /** The Constant CHANNEL_FORCE. */
    private static final boolean CHANNEL_FORCE = Cnf.at("IO", "channelForce", true);

    /** The Constant BYTE_BUFFER_POOL. */
    private static final boolean BYTE_BUFFER_POOL = Cnf.at("IO", "byteBufferPool", true);

    /** The Constant BYTE_BUFFER_USE. */
    private static final boolean BYTE_BUFFER_USE = Cnf.at("IO", "byteBufferUse", true);

    /** The Constant BYTE_BUFFER_DIRECT. */
    private static final boolean BYTE_BUFFER_DIRECT = Cnf.at("IO", "byteBufferDirect", true);

    /** The Constant BYTE_BUFFER_SIZE_IN_BYTES. */
    private static final int BYTE_BUFFER_SIZE_IN_BYTES = 1024 * 1024 * Cnf.at("IO", "byteBufferSizeInMb", 1);

    /** The Constant CHANNEL_FORCE_METADATA. */
    private static final boolean CHANNEL_FORCE_METADATA = Cnf.at("IO", "channelForceMetadata", true);

    /** The Constant pool. */
    private static final DirectByteBufferPool pool = new DirectByteBufferPool(BYTE_BUFFER_SIZE_IN_BYTES,
            TimeUnit.SECONDS.toSeconds(Cnf.at("IO", "byteBufferPoolMaxIdleSec", 60)));

    /** The underlyingFile. */
    private final File underlyingFile;

    /**
     * Whether the underlying filesystem supports POSIX unlink-while-open semantics.
     */
    private static final boolean SUPPORTS_UNLINK_WHILE_OPEN;

    static {
        var supported = false;
        Path testDir = null;
        Path testFile = null;
        try {
            // Ensure the test runs on the actual data filesystem
            final var baseDir = Paths.get(Cnf.at("ECproxyPlugin", "repository", "/tmp")).toAbsolutePath();
            testDir = Files.createTempDirectory(baseDir, ".fs-unlink-test-");
            testFile = Files.createTempFile(testDir, "unlink-test", ".dat");
            Files.writeString(testFile, "test");
            try (var in = Files.newInputStream(testFile)) {
                // Delete while file is still open
                Files.delete(testFile);
                // Try reading after deletion
                supported = (in.read() != -1);
            }
            if (supported) {
                _log.info("Filesystem supports unlink-while-open semantics");
            } else {
                _log.warn("Filesystem does NOT support unlink-while-open semantics. "
                        + "Cleanup operations may interfere with active transfers.");
            }
        } catch (final Exception e) {
            _log.warn("Failed to determine filesystem unlink-while-open behavior; " + "assuming unsupported", e);
            supported = false;
        } finally {
            // Best-effort cleanup
            try {
                if (testFile != null)
                    Files.deleteIfExists(testFile);
                if (testDir != null)
                    Files.deleteIfExists(testDir);
            } catch (final IOException ignored) {
            }
        }
        SUPPORTS_UNLINK_WHILE_OPEN = supported;
    }

    /**
     * Instantiates a new regular file.
     *
     * @param path
     *            the path
     */
    RegularFile(final String path) {
        underlyingFile = new File(path);
    }

    /**
     * Instantiates a new regular file.
     *
     * @param parent
     *            the parent
     * @param name
     *            the name
     */
    RegularFile(final String parent, final String name) {
        underlyingFile = new File(parent, name);
    }

    /**
     * Whether the underlying filesystem supports POSIX unlink-while-open semantics
     *
     * @param path
     *            the path
     *
     * @return true, if supported unlink while open
     */
    @Override
    public boolean supportsUnlinkWhileOpen() {
        return SUPPORTS_UNLINK_WHILE_OPEN;
    }

    /**
     * Rename to.
     *
     * @param path
     *            the path
     *
     * @return true, if successful
     */
    @Override
    public boolean renameTo(final String path) {
        return underlyingFile.renameTo(new File(path));
    }

    /**
     * Gets the parent.
     *
     * @return the parent
     */
    @Override
    public String getParent() {
        return underlyingFile.getParent();
    }

    /**
     * Gets the name.
     *
     * @return the name
     */
    @Override
    public String getName() {
        return underlyingFile.getName();
    }

    /**
     * Checks if is directory.
     *
     * @return true, if is directory
     */
    @Override
    public boolean isDirectory() {
        return underlyingFile.isDirectory();
    }

    /**
     * Checks if is file.
     *
     * @return true, if is file
     */
    @Override
    public boolean isFile() {
        return underlyingFile.isFile();
    }

    /**
     * Exists.
     *
     * @return true, if successful
     */
    @Override
    public boolean exists() {
        return underlyingFile.exists();
    }

    /**
     * Gets the path.
     *
     * @return the path
     */
    @Override
    public String getPath() {
        return underlyingFile.getPath();
    }

    /**
     * Gets the absolute path.
     *
     * @return the absolute path
     */
    @Override
    public String getAbsolutePath() {
        return underlyingFile.getAbsolutePath();
    }

    /**
     * Gets the parent file.
     *
     * @return the parent file
     */
    @Override
    public GenericFile getParentFile() {
        final var parent = underlyingFile.getParentFile();
        if (parent != null) {
            return new RegularFile(parent.getAbsolutePath());
        }
        return null;
    }

    /**
     * Delete.
     *
     * @return true, if successful
     */
    @Override
    public boolean delete() {
        return deleteIfExists(underlyingFile);
    }

    /**
     * Can read.
     *
     * @return true, if successful
     */
    @Override
    public boolean canRead() {
        return underlyingFile.canRead();
    }

    /**
     * Can write.
     *
     * @return true, if successful
     */
    @Override
    public boolean canWrite() {
        return underlyingFile.canWrite();
    }

    /**
     * Length.
     *
     * @return the long
     */
    @Override
    public long length() {
        return underlyingFile.length();
    }

    /**
     * Last modified.
     *
     * @return the long
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public long lastModified() throws IOException {
        return underlyingFile.lastModified();
    }

    /**
     * Sets the last modified.
     *
     * @param time
     *            the time
     *
     * @return true, if successful
     */
    @Override
    public boolean setLastModified(final long time) {
        return underlyingFile.setLastModified(time);
    }

    /**
     * Sets the read only.
     *
     * @return true, if successful
     */
    @Override
    public boolean setReadOnly() {
        return underlyingFile.setReadOnly();
    }

    /**
     * Gets the underlying file system identifier.
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public String getFileSystemId() throws IOException {
        final var p = Paths.get(underlyingFile.getPath()).toRealPath(); // resolves symlinks
        final var fs = Files.getFileStore(p);
        return fs.name() + "|" + fs.type();
    }

    /**
     * Gets the total space.
     *
     * @return the total space
     */
    @Override
    public long getTotalSpace() {
        return underlyingFile.getTotalSpace();
    }

    /**
     * Gets the free space.
     *
     * @return the free space
     */
    @Override
    public long getFreeSpace() {
        return underlyingFile.getFreeSpace();
    }

    /**
     * Mkdir.
     *
     * @return true, if successful
     */
    @Override
    public boolean mkdir() {
        return underlyingFile.mkdir();
    }

    /**
     * Mkdirs.
     *
     * @return true, if successful
     */
    @Override
    public boolean mkdirs() {
        return underlyingFile.mkdirs();
    }

    /**
     * List.
     *
     * @param filter
     *            the filter
     *
     * @return the string[]
     */
    @Override
    public String[] list(final GenericFileFilter filter) {
        final var dirPath = underlyingFile.toPath();
        final List<String> result = new ArrayList<>();
        // Fast pre-check: avoid NotDirectoryException entirely
        if (!Files.isDirectory(dirPath)) {
            return result.toArray(String[]::new);
        }
        try (var stream = Files.newDirectoryStream(dirPath, entry -> {
            final var fileName = entry.getFileName();
            return fileName != null && filter.accept(new RegularFile(dirPath.toString()), fileName.toString());
        })) {
            for (final Path entry : stream) {
                result.add(entry.getFileName().toString());
            }
        } catch (final IOException e) {
            // Swallow and continue execution
        }
        return result.toArray(String[]::new);
    }

    /**
     * List files.
     *
     * @param filter
     *            the filter
     *
     * @return the generic file[]
     */
    @Override
    public GenericFile[] listFiles(final GenericFileFilter filter) throws IOException {
        final var files = list(filter);
        final var list = new ArrayList<>(files.length);
        final var parent = getPath();
        for (final String file : files) {
            list.add(new RegularFile(parent, file));
        }
        return list.toArray(new GenericFile[list.size()]);
    }

    /**
     * Checks if is absolute.
     *
     * @return true, if is absolute
     */
    @Override
    public boolean isAbsolute() {
        return underlyingFile.isAbsolute();
    }

    /**
     * Gets the file.
     *
     * @return the file
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public File getFile() throws IOException {
        return underlyingFile;
    }

    /**
     * List.
     *
     * @return the string[]
     */
    @Override
    public String[] list() {
        final var dirPath = underlyingFile.toPath();
        final List<String> result = new ArrayList<>();
        // Fast pre-check: avoid NotDirectoryException entirely
        if (Files.isDirectory(dirPath)) {
            try (var stream = Files.newDirectoryStream(dirPath)) {
                for (final Path entry : stream) {
                    result.add(entry.getFileName().toString());
                }
            } catch (final IOException e) {
                // Swallow and continue execution
            }
        }
        return result.toArray(String[]::new);
    }

    /**
     * List count.
     *
     * @return the long
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public long listCount() throws IOException {
        try (final var paths = Files.walk(Paths.get(getAbsolutePath()))) {
            return paths.parallel().filter(p -> p.toFile().isFile()).count();
        }
    }

    /**
     * List size.
     *
     * @return the long
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public long listSize() throws IOException {
        try (var paths = Files.walk(Paths.get(getAbsolutePath()))) {
            return paths.filter(p -> p.toFile().isFile()).mapToLong(p -> p.toFile().length()).sum();
        }
    }

    /**
     * List files.
     *
     * @return the generic file[]
     */
    @Override
    public GenericFile[] listFiles() throws IOException {
        final var files = list();
        final var list = new ArrayList<>(files.length);
        final var parent = getPath();
        for (final String file : files) {
            list.add(new RegularFile(parent, file));
        }
        return list.toArray(new GenericFile[list.size()]);
    }

    /**
     * Gets the input stream.
     *
     * @return the input stream
     *
     * @throws FileNotFoundException
     *             the file not found exception
     */
    @Override
    public InputStream getInputStream() throws FileNotFoundException {
        return new FileInputStream(underlyingFile);
    }

    /**
     * Gets the output stream.
     *
     * @return the output stream
     *
     * @throws FileNotFoundException
     *             the file not found exception
     */
    @Override
    public OutputStream getOutputStream() throws FileNotFoundException {
        return new FileOutputStream(underlyingFile);
    }

    /**
     * Gets the output stream.
     *
     * @param append
     *            the append
     *
     * @return the output stream
     *
     * @throws FileNotFoundException
     *             the file not found exception
     */
    @Override
    public OutputStream getOutputStream(final boolean append) throws FileNotFoundException {
        return new FileOutputStream(underlyingFile, append);
    }

    /**
     * Transmit file.
     *
     * @param out
     *            the out
     * @param offset
     *            the offset
     *
     * @return the long
     *
     * @throws FileNotFoundException
     *             the file not found exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public long transmitFile(final OutputStream out, final long offset) throws IOException {
        return BYTE_BUFFER_USE ? transmitFileWithByteBuffer(out, offset) : transmitFileStandard(out, offset);
    }

    /**
     * Transmit file standard.
     *
     * @param out
     *            the out
     * @param offset
     *            the offset
     *
     * @return the long
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private long transmitFileStandard(final OutputStream out, final long offset) throws IOException {
        var closeCompleted = false;
        FileChannel inChannel = null;
        WritableByteChannel outChannel = null;
        FileInputStream file = null;
        try {
            file = new FileInputStream(underlyingFile);
            inChannel = file.getChannel();
            outChannel = Channels.newChannel(out);
            final var start = System.currentTimeMillis();
            final var expectedBytesCount = underlyingFile.length() - offset;
            final var transmittedBytesCount = inChannel.transferTo(offset, expectedBytesCount, outChannel);
            outChannel.close();
            inChannel.close();
            file.close();
            closeCompleted = true;
            final var duration = System.currentTimeMillis() - start;
            if (_log.isInfoEnabled())
                _log.info("File {} transmitted: {}", underlyingFile,
                        Format.formatRate(transmittedBytesCount, duration));
            if (transmittedBytesCount != expectedBytesCount) {
                throw new IncorrectTransmittedSize("Incorrect transmitted size: " + transmittedBytesCount
                        + " byte(s) (instead of " + expectedBytesCount + " expected byte(s))");
            }
            return duration;
        } finally {
            if (!closeCompleted) {
                StreamPlugThread.closeQuietly(outChannel);
                StreamPlugThread.closeQuietly(inChannel);
                StreamPlugThread.closeQuietly(file);
            }
        }
    }

    /**
     * Transmit file with byte buffer.
     *
     * @param out
     *            the out
     * @param offset
     *            the offset
     *
     * @return the long
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private long transmitFileWithByteBuffer(final OutputStream out, final long offset) throws IOException {
        final var count = underlyingFile.length() - offset;
        final var buffer = getByteBuffer(count);
        try (final var inFile = new FileInputStream(underlyingFile); final var inChannel = inFile.getChannel();
                final var outChannel = Channels.newChannel(out)) {
            var position = offset;
            final var start = System.currentTimeMillis();
            while (position - offset < count) {
                buffer.clear(); // Prepare buffer for writing
                buffer.limit((int) Math.min(buffer.capacity(), count - (position - offset)));
                final var bytesRead = inChannel.read(buffer, position);
                if (bytesRead == -1)
                    break; // End of file
                buffer.flip(); // Prepare buffer for reading
                while (buffer.hasRemaining())
                    position += outChannel.write(buffer);
            }
            final var duration = System.currentTimeMillis() - start;
            if (_log.isInfoEnabled())
                _log.info("File {} transmitted: {}", underlyingFile, Format.formatRate(position - offset, duration));
            if (position - offset != count)
                throw new IncorrectTransmittedSize("Incorrect transmitted size: " + (position - offset)
                        + " byte(s) (instead of " + count + " expected byte(s))");
            return duration;
        } finally {
            // Important: release buffer to the pool
            release(buffer);
        }
    }

    /**
     * Receive file.
     *
     * @param in
     *            the in
     * @param expectedBytesCount
     *            the expected bytes count
     *
     * @return the long
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public long receiveFile(final InputStream in, final long expectedBytesCount) throws IOException {
        return receiveFile(in, expectedBytesCount, null);
    }

    @Override
    public long receiveFile(final InputStream in, final long expectedBytesCount, final ReceiveCompletion completion)
            throws IOException {
        final var source = new ReceiveSource(in, completion);
        try {
            return BYTE_BUFFER_USE ? receiveFileWithByteBuffer(source, expectedBytesCount)
                    : receiveFileStandard(source, expectedBytesCount);
        } finally {
            source.abort();
        }
    }

    private static final class ReceiveSource extends FilterInputStream {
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

        private final ReceiveCompletion completion;
        private final boolean scalarReads;
        private boolean completed;

        ReceiveSource(final InputStream input, final ReceiveCompletion completion) {
            super(input);
            this.completion = completion;
            this.scalarReads = DEFAULT_BULK_READ.get(input.getClass());
        }

        void complete() throws IOException {
            try {
                if (completion != null)
                    completion.complete();
                completed = true;
            } catch (final IOException e) {
                throw e instanceof SourceStreamException source ? source : new SourceStreamException(e);
            }
        }

        void abort() {
            if (!completed && completion != null)
                completion.abort();
        }

        @Override
        public int read() throws IOException {
            try {
                return in.read();
            } catch (final IOException e) {
                throw e instanceof SourceStreamException source ? source : new SourceStreamException(e);
            }
        }

        @Override
        public int read(final byte[] bytes, final int offset, final int length) throws IOException {
            try {
                final int count;
                if (scalarReads) {
                    // InputStream's default bulk read suppresses an IOException after its first byte.
                    java.util.Objects.checkFromIndexSize(offset, length, bytes.length);
                    var received = 0;
                    while (received < length) {
                        final var next = in.read();
                        if (next < 0)
                            break;
                        bytes[offset + received++] = (byte) next;
                    }
                    count = received == 0 && length > 0 ? -1 : received;
                } else {
                    count = in.read(bytes, offset, length);
                }
                if (length > 0 && count == 0)
                    throw new IOException("Source stream made no progress");
                return count;
            } catch (final IOException e) {
                throw e instanceof SourceStreamException source ? source : new SourceStreamException(e);
            }
        }

        @Override
        public int available() throws IOException {
            try {
                return in.available();
            } catch (final IOException e) {
                throw e instanceof SourceStreamException source ? source : new SourceStreamException(e);
            }
        }

        @Override
        public void close() throws IOException {
            try {
                if (!completed)
                    abort();
                super.close();
            } catch (final IOException e) {
                throw e instanceof SourceStreamException source ? source : new SourceStreamException(e);
            }
        }
    }

    private static long receiveBytes(final ReadableByteChannel input, final WritableByteChannel output, final long size,
            final ByteBuffer buffer) throws IOException {
        final long limit = size < 0 ? Long.MAX_VALUE : size;
        long count = 0;
        while (count < limit) {
            buffer.clear();
            buffer.limit((int) Math.min(buffer.capacity(), limit - count));
            final int read = input.read(buffer);
            if (read < 0)
                break;
            if (read == 0)
                throw new SourceStreamException(new IOException("Source stream made no progress"));
            buffer.flip();
            while (buffer.hasRemaining()) {
                final int written = output.write(buffer);
                if (written == 0)
                    throw new IOException("Destination stream made no progress");
                count += written;
            }
        }
        return count;
    }

    /**
     * Receive file standard.
     *
     * @param in
     *            the in
     * @param expectedBytesCount
     *            the expected bytes count
     *
     * @return the long
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private long receiveFileStandard(final ReceiveSource in, final long expectedBytesCount) throws IOException {
        var closeCompleted = false;
        var fileAvailable = false;
        var synchronised = false;
        ReadableByteChannel inChannel = null;
        FileChannel outChannel = null;
        File tmpFile = null;
        try {
            inChannel = Channels.newChannel(in);
            final var parent = underlyingFile.getParentFile();
            if ((parent != null && !parent.exists() && !parent.mkdirs()) && !parent.exists()) {
                throw new IOException("Couldn't mkdirs: " + parent.getAbsolutePath());
            }
            final var stage = createReceiveStage(parent, underlyingFile.getName(), true);
            tmpFile = stage.file();
            outChannel = stage.channel();
            if (expectedBytesCount >= 0) {
                _log.info("Waiting for {} byte(s) for file {}", expectedBytesCount, tmpFile.getAbsolutePath());
            } else {
                _log.info("Waiting byte(s) for file {}", tmpFile.getAbsolutePath());
            }
            if (CHANNEL_FORCE) {
                outChannel.force(CHANNEL_FORCE_METADATA);
                synchronised = true;
            }
            final var start = System.currentTimeMillis();
            // transferFrom can suppress either read or write errors after partial progress.
            final var receivedBytesCount = receiveBytes(inChannel, outChannel, expectedBytesCount,
                    ByteBuffer.allocate(64 * 1024));
            if (_log.isInfoEnabled())
                _log.debug("Transfer duration: {}", Format.formatDuration(start, System.currentTimeMillis()));
            final var fdstart = System.currentTimeMillis();
            if (!synchronised && FD_SYNC) {
                outChannel.force(true);
                if (_log.isInfoEnabled())
                    _log.debug("Sync: {}", Format.formatDuration(fdstart, System.currentTimeMillis()));
            }
            outChannel.close();
            final var duration = System.currentTimeMillis() - start;
            if (_log.isInfoEnabled())
                _log.info("File {} downloaded: {}", underlyingFile, Format.formatRate(receivedBytesCount, duration));
            final var length = tmpFile.length();
            if (receivedBytesCount != length) {
                throw new IncorrectFileSize("Incorrect file size: " + length + " byte(s) (instead of "
                        + receivedBytesCount + " received byte(s))");
            }
            if (expectedBytesCount >= 0 && receivedBytesCount != expectedBytesCount) {
                throw new UnexpectedFileSize("Unexpected file size: " + length + " byte(s) (instead of "
                        + expectedBytesCount + " expected byte(s))");
            } else {
                in.complete();
                inChannel.close();
                closeCompleted = true;
                publish(tmpFile);
            }
            fileAvailable = true;
            return duration;
        } finally {
            if (!closeCompleted) {
                StreamPlugThread.closeQuietly(outChannel);
                StreamPlugThread.closeQuietly(inChannel);
            }
            if (!fileAvailable)
                deleteIfExists(tmpFile);
        }
    }

    /**
     * Receive file with byte buffer.
     *
     * @param in
     *            the in
     * @param expectedBytesCount
     *            the expected bytes count
     *
     * @return the long
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private long receiveFileWithByteBuffer(final ReceiveSource in, final long expectedBytesCount) throws IOException {
        var fileAvailable = false;
        try (final var inChannel = Channels.newChannel(in)) {
            final var parent = underlyingFile.getParentFile();
            if ((parent != null && !parent.exists() && !parent.mkdirs()) && !parent.exists()) {
                throw new IOException("Couldn't mkdirs: " + parent.getAbsolutePath());
            }
            final var buffer = getByteBuffer(expectedBytesCount);
            File tmpFile = null;
            try {
                final var stage = createReceiveStage(parent, underlyingFile.getName(), false);
                tmpFile = stage.file();
                final long position;
                final var start = System.currentTimeMillis();
                try (final var outChannel = stage.channel()) {
                    if (expectedBytesCount >= 0) {
                        _log.info("Waiting for {} byte(s) for file {}", expectedBytesCount, tmpFile.getAbsolutePath());
                    } else {
                        _log.info("Waiting byte(s) for file {}", tmpFile.getAbsolutePath());
                    }
                    if (CHANNEL_FORCE)
                        outChannel.force(CHANNEL_FORCE_METADATA);
                    position = receiveBytes(inChannel, outChannel, expectedBytesCount, buffer);
                    if (_log.isDebugEnabled())
                        _log.debug("Transfer duration: {}", Format.formatDuration(start, System.currentTimeMillis()));
                    if (FD_SYNC) {
                        final var fdstart = System.currentTimeMillis();
                        outChannel.force(true);
                        if (_log.isDebugEnabled())
                            _log.debug("Sync: {}", Format.formatDuration(fdstart, System.currentTimeMillis()));
                    }
                }
                final var duration = System.currentTimeMillis() - start;
                if (_log.isInfoEnabled())
                    _log.info("File {} downloaded: {}", underlyingFile, Format.formatRate(position, duration));
                final var length = tmpFile.length();
                if (position != length)
                    throw new IncorrectFileSize("Incorrect file size: " + length + " byte(s) (instead of " + position
                            + " received byte(s))");
                if (expectedBytesCount >= 0 && position != expectedBytesCount) {
                    throw new UnexpectedFileSize("Unexpected file size: " + length + " byte(s) (instead of "
                            + expectedBytesCount + " expected byte(s))");
                } else {
                    in.complete();
                    inChannel.close();
                    publish(tmpFile);
                }
                fileAvailable = true;
                return duration;
            } finally {
                // Return buffer to pool even in case of exception
                release(buffer);
                // Clean up temp file if download failed
                if (!fileAvailable)
                    deleteIfExists(tmpFile);
            }
        }
    }

    @Override
    public boolean supportsStagedReceive() {
        return true;
    }

    @Override
    public StagedReceive openStagedReceive(final long expectedBytesCount, final boolean preallocate)
            throws IOException {
        if (expectedBytesCount <= 0) {
            throw new IOException("A staged receive needs the size of the file");
        }
        final var parent = underlyingFile.getParentFile();
        if ((parent != null && !parent.exists() && !parent.mkdirs()) && !parent.exists()) {
            throw new IOException("Couldn't mkdirs: " + parent.getAbsolutePath());
        }
        final var stage = createReceiveStage(parent, underlyingFile.getName(), true);
        try {
            var reservation = "checked";
            if (preallocate && FilePreallocation.reserve(stage.file().toPath(),
                    expectedBytesCount) == FilePreallocation.Result.RESERVED) {
                reservation = "reserved";
            } else {
                // Nothing reserved: at least make sure there is enough space, and give the file its final size.
                FilePreallocation.checkFreeSpace(stage.file().toPath(), expectedBytesCount);
                stage.channel().write(ByteBuffer.wrap(new byte[1]), expectedBytesCount - 1);
            }
            _log.info("Space {} for {} byte(s) in file {}", reservation, expectedBytesCount,
                    stage.file().getAbsolutePath());
            return new Staged(stage, expectedBytesCount, reservation);
        } catch (final IOException | RuntimeException failure) {
            StreamPlugThread.closeQuietly(stage.channel());
            deleteIfExists(stage.file());
            throw failure;
        }
    }

    /** The file received in a staging file. */
    private final class Staged implements StagedReceive {
        private final ReceiveStage stage;
        private final long expected;
        private final String reservation;
        private boolean published;
        private boolean discarded;

        Staged(final ReceiveStage stage, final long expected, final String reservation) {
            this.stage = stage;
            this.expected = expected;
            this.reservation = reservation;
        }

        @Override
        public FileChannel channel() {
            return stage.channel();
        }

        @Override
        public File file() {
            return stage.file();
        }

        @Override
        public String reservation() {
            return reservation;
        }

        @Override
        public long receive(final InputStream in, final long expectedBytesCount, final ReceiveCompletion completion)
                throws IOException {
            if (expectedBytesCount != expected) {
                throw new IOException(
                        "Unexpected size for the staged file: " + expectedBytesCount + " instead of " + expected);
            }
            final var source = new ReceiveSource(in, completion);
            final var start = System.currentTimeMillis();
            try {
                // The content is already in the staging file, we only have to consume it!
                var received = 0L;
                final var buffer = new byte[64 * 1024];
                int count;
                while ((count = source.read(buffer, 0, buffer.length)) >= 0) {
                    received += count;
                }
                if (FD_SYNC) {
                    stage.channel().force(true);
                }
                stage.channel().close();
                final var length = stage.file().length();
                if (received != length) {
                    throw new IncorrectFileSize("Incorrect file size: " + length + " byte(s) (instead of " + received
                            + " received byte(s))");
                }
                if (received != expected) {
                    throw new UnexpectedFileSize("Unexpected file size: " + length + " byte(s) (instead of " + expected
                            + " expected byte(s))");
                }
                source.complete();
                publish(stage.file());
                published = true;
                final var duration = System.currentTimeMillis() - start;
                _log.info("File {} downloaded in chunks: {}", underlyingFile, Format.formatSize(received));
                return duration;
            } finally {
                source.abort();
                if (!published) {
                    close();
                }
            }
        }

        @Override
        public void close() {
            if (!published && !discarded) {
                discarded = true;
                StreamPlugThread.closeQuietly(stage.channel());
                deleteIfExists(stage.file());
            }
        }
    }

    private record ReceiveStage(File file, FileChannel channel) {
    }

    private static ReceiveStage createReceiveStage(final File parent, final String targetName, final boolean retry)
            throws IOException {
        final var directory = parent == null ? Path.of(".") : parent.toPath();
        var failures = 0;
        for (var attempt = 0; attempt < 10; attempt++) {
            final var random = new byte[32];
            STAGING_RANDOM.nextBytes(random);
            final var name = ".ecpds-receive-" + HexFormat.of().formatHex(random);
            if (name.equals(targetName))
                continue;
            final var path = directory.resolve(name);
            try {
                // CREATE_NEW both reserves the name and opens the file; default creation permissions match
                // FileOutputStream (0666 filtered by the process umask and inherited ACLs).
                return new ReceiveStage(path.toFile(),
                        FileChannel.open(path, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE));
            } catch (final FileAlreadyExistsException collision) {
                // A pre-existing path, including a symlink, must never be removed or opened.
            } catch (final IOException failure) {
                if (!retry || ++failures == 3)
                    throw failure;
                try {
                    Thread.sleep(1000);
                } catch (final InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IOException("Interrupted creating receive staging file", interrupted);
                }
            }
        }
        throw new IOException("Could not reserve a unique receive staging file");
    }

    private void publish(final File staged) throws IOException {
        // Never delete the previous target or fall back to a potentially destructive non-atomic move.
        Files.move(staged.toPath(), underlyingFile.toPath(), StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING);
    }

    /**
     * Attempts to delete a file using NIO, with detailed logging on failure.
     *
     * @param file
     *            the file to delete
     *
     * @return true if the file was successfully deleted or did not exist, false otherwise
     */
    public static boolean deleteIfExists(final File file) {
        if (file == null)
            return false;
        final var path = file.toPath();
        try {
            final var deleted = Files.deleteIfExists(path);
            if (deleted && _log.isDebugEnabled()) {
                _log.debug("Deleted file: {}", path);
            } else if (!deleted) {
                _log.warn("File did not exist: {}", path);
            }
            return deleted;
        } catch (final NoSuchFileException e) {
            _log.warn("File not found during deletion: {}", path);
        } catch (final DirectoryNotEmptyException e) {
            _log.warn("Directory not empty: {}", path);
        } catch (final IOException e) {
            _log.warn("I/O error while deleting file {}: {}", path, e.toString());
        }
        return false;
    }

    /**
     * Gets the byte buffer.
     *
     * @param length
     *            the length
     *
     * @return the byte buffer
     */
    private static ByteBuffer getByteBuffer(final long length) {
        // Only use the pool if the file is large enough and the pool is enabled
        if (BYTE_BUFFER_POOL && length >= BYTE_BUFFER_SIZE_IN_BYTES)
            return pool.acquire(); // Uses a pooled buffer
        // For small files or when pool is disabled, allocate a new buffer
        final var bufferSize = (int) Math.min(BYTE_BUFFER_SIZE_IN_BYTES, length < 0 ? Long.MAX_VALUE : length);
        return BYTE_BUFFER_DIRECT ? ByteBuffer.allocateDirect(bufferSize) : ByteBuffer.allocate(bufferSize);
    }

    /**
     * Release.
     *
     * @param buffer
     *            the buffer
     */
    private static void release(final ByteBuffer buffer) {
        if (BYTE_BUFFER_POOL)
            pool.release(buffer);
    }

}
