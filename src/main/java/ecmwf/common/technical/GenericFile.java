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
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * The Class GenericFile.
 */
public abstract class GenericFile {
    /**
     * Gets the generic file.
     *
     * @param parent
     *            the parent
     * @param child
     *            the child
     *
     * @return the generic file
     */
    public static GenericFile getGenericFile(final GenericFile parent, final String child) {
        return new RegularFile(parent.getPath(), child);
    }

    /**
     * Gets the generic file.
     *
     * @param parent
     *            the parent
     * @param child
     *            the child
     *
     * @return the generic file
     */
    public static GenericFile getGenericFile(final String parent, final String child) {
        return new RegularFile(parent, child);
    }

    /**
     * Gets the generic file.
     *
     * @param path
     *            the path
     *
     * @return the generic file
     */
    public static GenericFile getGenericFile(final String path) {
        return new RegularFile(path);
    }

    /**
     * Whether the underlying filesystem supports POSIX unlink-while-open semantics
     *
     * @return true, if supported unlink while open
     */
    public abstract boolean supportsUnlinkWhileOpen();

    /**
     * Exists.
     *
     * @return true, if successful
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public abstract boolean exists() throws IOException;

    /**
     * Gets the path.
     *
     * @return the path
     */
    public abstract String getPath();

    /**
     * Gets the absolute path.
     *
     * @return the absolute path
     */
    public abstract String getAbsolutePath();

    /**
     * Gets the parent.
     *
     * @return the parent
     */
    public abstract String getParent();

    /**
     * Gets the name.
     *
     * @return the name
     */
    public abstract String getName();

    /**
     * Rename to.
     *
     * @param path
     *            the path
     *
     * @return true, if successful
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public abstract boolean renameTo(String path) throws IOException;

    /**
     * Gets the file.
     *
     * @return the file
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public abstract File getFile() throws IOException;

    /**
     * Gets the parent file.
     *
     * @return the parent file
     */
    public abstract GenericFile getParentFile();

    /**
     * Delete.
     *
     * @return true, if successful
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public abstract boolean delete() throws IOException;

    /**
     * Delete.
     *
     * @param recursive
     *            the recursive
     *
     * @return true, if successful
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public boolean delete(final boolean recursive) throws IOException {
        if (recursive && isDirectory()) {
            for (final GenericFile file : listFiles()) {
                if (file.isDirectory()) {
                    file.delete(recursive);
                } else {
                    file.delete();
                }
            }
        }
        return delete();
    }

    /**
     * Mkdir.
     *
     * @return true, if successful
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public abstract boolean mkdir() throws IOException;

    /**
     * Mkdirs.
     *
     * @return true, if successful
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public abstract boolean mkdirs() throws IOException;

    /**
     * Can read.
     *
     * @return true, if successful
     */
    public abstract boolean canRead();

    /**
     * Can write.
     *
     * @return true, if successful
     */
    public abstract boolean canWrite();

    /**
     * Checks if is absolute.
     *
     * @return true, if is absolute
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public abstract boolean isAbsolute() throws IOException;

    /**
     * Last modified.
     *
     * @return the long
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public abstract long lastModified() throws IOException;

    /**
     * Sets the last modified.
     *
     * @param time
     *            the time
     *
     * @return true, if successful
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public abstract boolean setLastModified(long time) throws IOException;

    /**
     * Sets the read only.
     *
     * @return true, if successful
     */
    public abstract boolean setReadOnly();

    /**
     * Gets the underlying file system identifier.
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    public abstract String getFileSystemId() throws IOException;

    /**
     * Gets the total space.
     *
     * @return the total space
     */
    public abstract long getTotalSpace();

    /**
     * Gets the free space.
     *
     * @return the free space
     */
    public abstract long getFreeSpace();

    /**
     * Checks if is directory.
     *
     * @return true, if is directory
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public abstract boolean isDirectory() throws IOException;

    /**
     * Checks if is file.
     *
     * @return true, if is file
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public abstract boolean isFile() throws IOException;

    /**
     * Length.
     *
     * @return the long
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public abstract long length() throws IOException;

    /**
     * List.
     *
     * @param filter
     *            the filter
     *
     * @return the string[]
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public abstract String[] list(GenericFileFilter filter) throws IOException;

    /**
     * List.
     *
     * @return the string[]
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public abstract String[] list() throws IOException;

    /**
     * Gives the number of files included in the specified directory and sub-directories.
     *
     * @return the long
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public abstract long listCount() throws IOException;

    /**
     * Gives the total size of the files included in the specified directory and sub-directories.
     *
     * @return the long
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public abstract long listSize() throws IOException;

    /**
     * List files.
     *
     * @param filter
     *            the filter
     *
     * @return the generic file[]
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public abstract GenericFile[] listFiles(GenericFileFilter filter) throws IOException;

    /**
     * List files.
     *
     * @return the generic file[]
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public abstract GenericFile[] listFiles() throws IOException;

    /**
     * Gets the input stream.
     *
     * @return the input stream
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public abstract InputStream getInputStream() throws IOException;

    /**
     * Gets the output stream.
     *
     * @return the output stream
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public abstract OutputStream getOutputStream() throws IOException;

    /**
     * Gets the output stream.
     *
     * @param append
     *            the append
     *
     * @return the output stream
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public abstract OutputStream getOutputStream(boolean append) throws IOException;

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
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public abstract long transmitFile(OutputStream out, long offset) throws IOException;

    /**
     * Receive file.
     *
     * @param in
     *            the in
     * @param size
     *            the size
     *
     * @return the long
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public abstract long receiveFile(InputStream in, long size) throws IOException;

    /**
     * Receives a full transfer, verifying its source before closing the input or publishing the destination. The
     * completion handle is separate from the input so buffering and other decorators cannot hide it. The two-argument
     * overload retains its bounded-prefix semantics.
     */
    public long receiveFile(final InputStream in, final long size, final ReceiveCompletion completion)
            throws IOException {
        if (completion == null)
            return receiveFile(in, size);
        completion.abort();
        throw new IOException("Verified receiving is not supported by " + getClass().getName());
    }

    /**
     * A file being received in a staging file, written by the caller at any position (e.g. by several threads each
     * retrieving a chunk of the file). The staging file only becomes the file when {@link #receive} succeeds; closing
     * it before removes it.
     */
    public interface StagedReceive extends AutoCloseable {
        /** The channel on the staging file, to write at a position (it already has the expected size). */
        java.nio.channels.FileChannel channel();

        /** The staging file. */
        java.io.File file();

        /** How the space of the file was ensured: "reserved" (allocated on the disk) or "checked" (free space only). */
        String reservation();

        /**
         * Completes the reception: the content of the staging file has already been written, the stream only gives the
         * same content to be consumed (e.g. to compute checksums) and is read until its end. Then the size is checked,
         * the completion is called and the staging file is atomically published as the file.
         *
         * @param in
         *            the stream of the content, in order
         * @param expectedBytesCount
         *            the size of the file
         * @param completion
         *            the completion, or null
         *
         * @return the duration in milliseconds
         *
         * @throws IOException
         *             Signals that an I/O exception has occurred
         */
        long receive(InputStream in, long expectedBytesCount, ReceiveCompletion completion) throws IOException;

        @Override
        void close();
    }

    /**
     * Checks if the file can be received in a staging file written at any position.
     *
     * @return true, if {@link #openStagedReceive(long, boolean)} is supported
     */
    public boolean supportsStagedReceive() {
        return false;
    }

    /**
     * Creates the staging file of a file received at any position. The space is reserved (or at least checked) for the
     * expected size.
     *
     * @param expectedBytesCount
     *            the size of the file
     * @param preallocate
     *            true to reserve the space on the disk if the file system allows it
     *
     * @return the staged receive
     *
     * @throws IOException
     *             if the staging file cannot be created or there is not enough space
     */
    public StagedReceive openStagedReceive(final long expectedBytesCount, final boolean preallocate)
            throws IOException {
        throw new UnsupportedOperationException("Staged receive not supported");
    }

    /** A transfer's verification and cancellation, not ordinary stream cleanup. */
    public interface ReceiveCompletion {
        /** Irrevocably permits publication after terminal source success; fails if abort wins or on timeout. */
        void complete() throws IOException;

        /** Cancels outstanding work unless complete has already succeeded. Must be idempotent. */
        void abort();
    }

    /** A source stream failure, not a failure of the destination filesystem. */
    public static class SourceStreamException extends IOException {
        private static final long serialVersionUID = 1L;

        SourceStreamException(final IOException cause) {
            super(cause.getMessage(), cause);
        }
    }

    /**
     * The Class UnexpectedFileSize.
     */
    public static class UnexpectedFileSize extends IOException {
        /** The Constant serialVersionUID. */
        private static final long serialVersionUID = 592271106715542861L;

        /**
         * Instantiates a new unexpected file size.
         *
         * @param message
         *            the message
         */
        UnexpectedFileSize(final String message) {
            super(message);
        }
    }

    /**
     * The Class IncorrectFileSize.
     */
    public static class IncorrectFileSize extends IOException {
        /** The Constant serialVersionUID. */
        private static final long serialVersionUID = -6172969978336110154L;

        /**
         * Instantiates a new incorrect file size.
         *
         * @param message
         *            the message
         */
        IncorrectFileSize(final String message) {
            super(message);
        }
    }

    /**
     * The Class IncorrectTransmittedSize.
     */
    public static class IncorrectTransmittedSize extends IOException {
        /** The Constant serialVersionUID. */
        private static final long serialVersionUID = -8890786604865606805L;

        /**
         * Instantiates a new incorrect transmitted size.
         *
         * @param message
         *            the message
         */
        IncorrectTransmittedSize(final String message) {
            super(message);
        }
    }
}
