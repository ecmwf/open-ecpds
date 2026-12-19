// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.IOException;
import java.util.List;

/**
 * Read-only access to the files of a multi-file object (e.g. a Zarr store) for a scanner. Every path is relative to the
 * root of the object, uses '/' and never contains '.' or '..'. An implementation applies the same permissions, quotas
 * and accounting as the inspection of a single file, and every read is bounded by the caller.
 */
interface InspectionStore extends AutoCloseable {
    /** The content of a file: at most the bytes asked for, and the real size of the file. */
    record Content(byte[] bytes, long size) {
        boolean truncated() {
            return bytes.length < size;
        }
    }

    /** One entry of a directory. */
    record Entry(String name, boolean directory) {
    }

    /** The entries of a directory (the first ones if there are more than the limit). */
    record Listing(List<Entry> entries, boolean truncated) {
    }

    /**
     * Gets the version tag of a file.
     *
     * @param path
     *            the path of the file
     *
     * @return the version tag, or null if there is no such file
     *
     * @throws IOException
     *             if the file cannot be looked up
     */
    String etag(String path) throws IOException;

    /**
     * Reads the beginning of a file.
     *
     * @param path
     *            the path of the file
     * @param maxBytes
     *            the maximum number of bytes to read
     *
     * @return the content, or null if there is no such file
     *
     * @throws IOException
     *             if the file cannot be read
     */
    Content read(String path, int maxBytes) throws IOException;

    /**
     * Lists a directory.
     *
     * @param path
     *            the path of the directory ("" for the root)
     * @param maxEntries
     *            the maximum number of entries to return
     *
     * @return the entries, or null if there is no such directory
     *
     * @throws IOException
     *             if the directory cannot be listed
     */
    Listing list(String path, int maxEntries) throws IOException;

    /**
     * Gets the number of bytes fetched so far.
     *
     * @return the number of bytes
     */
    long fetched();

    @Override
    void close() throws IOException;
}
