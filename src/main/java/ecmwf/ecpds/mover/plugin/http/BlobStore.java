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

package ecmwf.ecpds.mover.plugin.http;

/**
 * ECMWF Product Data Store (OpenECPDS) Project
 *
 * @author Laurent Gougeon - syi@ecmwf.int, ECMWF.
 * @version 6.7.7
 * @since 2024-07-01
 */

import java.io.Closeable;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import ecmwf.common.ecaccess.EccmdException;
import ecmwf.common.ecaccess.FileListElement;
import ecmwf.common.ecaccess.StarterServer;
import ecmwf.common.ecaccess.UserSession;
import ecmwf.common.technical.Cnf;
import ecmwf.common.technical.ProxyEvent;
import ecmwf.common.technical.ProxySocket;
import ecmwf.common.technical.StreamPlugThread;
import ecmwf.common.text.Format;
import ecmwf.ecpds.mover.MoverServer;

/**
 * The Class BlobStore.
 */
public class BlobStore implements Closeable {

    /** The Constant logger. */
    private static final Logger logger = LogManager.getLogger(BlobStore.class);

    /** The Constant _mover. */
    private static final MoverServer _mover = StarterServer.getInstance(MoverServer.class);

    /** The remote address. */
    final String _remoteAddress;

    /** The session. */
    final UserSession _session;

    /**
     * Instantiates a new blob store.
     *
     * @param remoteAddress
     *            the remote address
     * @param session
     *            the session
     */
    BlobStore(final String remoteAddress, final UserSession session) {
        _remoteAddress = remoteAddress;
        _session = session;
    }

    /**
     * Container exists.
     *
     * @param containerName
     *            the container name
     *
     * @return true, if successful
     */
    public boolean containerExists(final String containerName) throws S3Exception {
        logger.debug("containerExists: " + containerName);
        try {
            final var path = _getFilename(containerName);
            return path.getKey() && _session.getFileListElement(path.getValue()).isDirectory();
        } catch (final S3Exception e) {
            throw e;
        } catch (final Throwable t) {
            logger.warn("containerExists", t);
            if (!isMissingOrDenied(t)) {
                // Not a "no such bucket": the backend failed, so let the client retry
                throw new S3Exception(S3ErrorCode.SERVICE_UNAVAILABLE, "Service temporarily unavailable", t);
            }
        }
        return false;
    }

    /**
     * Tells whether a failure only means that the entry is missing or not accessible, as opposed to a backend failure
     * (database error, unreachable Master, timeout...) that must not be reported to the client as an empty result.
     */
    private static boolean isMissingOrDenied(final Throwable t) {
        if (t instanceof FileNotFoundException) {
            return true;
        }
        final var message = t.getMessage();
        if (message == null) {
            return false;
        }
        final var text = message.toLowerCase(Locale.ROOT);
        return text.contains("not found") || text.contains("no such") || text.contains("not exist")
                || text.contains("permission") || text.contains("not allowed") || text.contains("denied")
                || text.contains("forbidden");
    }

    /**
     * Gets the container access.
     *
     * @param containerName
     *            the container name
     *
     * @return the container access
     */
    public ContainerAccess getContainerAccess(final String containerName) {
        logger.debug("getContainerAccess: " + containerName);
        return ContainerAccess.PRIVATE;
    }

    /**
     * Lists the containers (the destinations of the user).
     *
     * @return the containers
     *
     * @throws S3Exception
     *             the S3 exception
     */
    public List<StorageMetadata> list() throws S3Exception {
        logger.debug("list");
        final List<StorageMetadata> result = new ArrayList<>();
        try {
            for (final FileListElement element : _session.getFileList(_getFilename("/").getValue())) {
                result.add(new StorageMetadata(true, element));
            }
        } catch (final S3Exception e) {
            throw e;
        } catch (final Throwable t) {
            logger.warn("list", t);
            if (!isMissingOrDenied(t)) {
                throw new S3Exception(S3ErrorCode.SERVICE_UNAVAILABLE, "Directory listing failed", t);
            }
        }
        return result;
    }

    /** One page of an object listing. */
    public record ListPage(List<StorageMetadata> entries, boolean truncated, String nextMarker) {
    }

    /** A key of a listing: a blob, or a common prefix (synthetic folder) if folder is true. */
    private record Entry(String key, FileListElement element, boolean folder) {
    }

    /** A sorted listing kept for a few seconds, so that paging through a directory does not re-read it. */
    private record Cached(long expires, NavigableMap<String, Entry> entries) {
    }

    /** How long (ms) a sorted listing is kept: 0 disables the cache. */
    private static final long LIST_CACHE_TIMEOUT = Math.max(0, Cnf.at("HttpPlugin", "s3ListCacheTimeout", 5000L));

    /** The maximum number of listings kept. */
    private static final int LIST_CACHE_SIZE = Math.max(1, Cnf.at("HttpPlugin", "s3ListCacheSize", 16));

    /** The listings with more entries than this are not kept (memory). */
    private static final int LIST_CACHE_MAX_ENTRIES = Cnf.at("HttpPlugin", "s3ListCacheMaxEntries", 250_000);

    /** The cache, least recently used first. */
    private static final Map<String, Cached> LIST_CACHE = new LinkedHashMap<>(32, 0.75f, true) {
        private static final long serialVersionUID = 1L;

        @Override
        protected boolean removeEldestEntry(final Map.Entry<String, Cached> eldest) {
            return size() > LIST_CACHE_SIZE;
        }
    };

    /**
     * S3 keys are ordered by their UTF-8 bytes, which is the order of their code points. Compared in place, without
     * allocating, as it is called a lot of times to sort the large directories.
     */
    private static int compareKeys(final String a, final String b) {
        var i = 0;
        var j = 0;
        while (i < a.length() && j < b.length()) {
            final var x = a.codePointAt(i);
            final var y = b.codePointAt(j);
            if (x != y) {
                return x < y ? -1 : 1;
            }
            i += Character.charCount(x);
            j += Character.charCount(y);
        }
        return Integer.compare(a.length() - i, b.length() - j);
    }

    /**
     * Lists one page of the objects of a container, following the S3 ListObjects semantics: the keys are sorted, the
     * prefix is a prefix of the key (not necessarily a directory), the delimiter folds the keys into common prefixes,
     * the marker (after marker) skips everything up to and including it, and the page holds at most max-keys entries.
     * The sorted listing is kept for a few seconds (per user), so that paging through a large directory reads it once.
     *
     * @param containerName
     *            the container name
     * @param options
     *            the options (prefix, delimiter, marker, max keys)
     *
     * @return the page, with the marker to use for the next one if it is truncated
     *
     * @throws S3Exception
     *             the S3 exception
     */
    public ListPage listPage(final String containerName, final ListContainerOptions options) throws S3Exception {
        final var prefix = options.getPrefix() == null ? "" : options.getPrefix();
        final var delimiter = options.getDelimiter() == null ? "" : options.getDelimiter();
        final var marker = options.getMarker() == null ? "" : options.getMarker();
        final var maxKeys = options.getMaxKeys();
        logger.debug("listPage: bucket=" + containerName + ", prefix=" + prefix + ", delimiter=" + delimiter
                + ", marker=" + marker + ", maxKeys=" + maxKeys);
        if (maxKeys <= 0) {
            return new ListPage(List.of(), false, null);
        }
        final var entries = _sortedEntries(containerName, prefix, delimiter);
        // Everything after the marker (a key or a common prefix), already sorted: only the page is walked
        final var remaining = marker.isEmpty() ? entries : entries.tailMap(marker, false);
        final List<StorageMetadata> page = new ArrayList<>();
        var truncated = false;
        String nextMarker = null;
        for (final var entry : remaining.values()) {
            if (page.size() >= maxKeys) {
                // There is at least one more entry after this page
                truncated = true;
                break;
            }
            page.add(entry.folder()
                    ? new StorageMetadata(entry.key(), entry.element(), StorageMetadata.Type.RELATIVE_PATH)
                    : new StorageMetadata(entry.key(), entry.element(), StorageMetadata.Type.BLOB));
            nextMarker = entry.key();
        }
        return new ListPage(page, truncated, truncated ? nextMarker : null);
    }

    /**
     * Gets the sorted listing for the user, from the cache if it is recent enough.
     */
    private NavigableMap<String, Entry> _sortedEntries(final String containerName, final String prefix,
            final String delimiter) throws S3Exception {
        // The listing depends on what the user is allowed to see: never shared between users
        final var cacheKey = _session.getUser() + '\0' + containerName + '\0' + prefix + '\0' + delimiter;
        final var now = System.currentTimeMillis();
        if (LIST_CACHE_TIMEOUT > 0) {
            synchronized (LIST_CACHE) {
                final var cached = LIST_CACHE.get(cacheKey);
                if (cached != null) {
                    if (cached.expires() > now) {
                        return cached.entries();
                    }
                    LIST_CACHE.remove(cacheKey);
                }
            }
        }
        // The part of the prefix up to its last '/' is the directory to read first
        final var slash = prefix.lastIndexOf('/');
        final var baseDirectory = slash < 0 ? "" : prefix.substring(0, slash);
        // With the "/" delimiter everything below a sub-directory folds into one common prefix, so only the base
        // directory has to be read. In all the other cases the sub-directories have to be read as well.
        final var shallow = "/".equals(delimiter);
        final NavigableMap<String, Entry> entries = new TreeMap<>(BlobStore::compareKeys);
        _collect(containerName, baseDirectory, prefix, delimiter, shallow, entries);
        // Failures throw: a failed (or partial) listing is never kept
        if (LIST_CACHE_TIMEOUT > 0 && entries.size() <= LIST_CACHE_MAX_ENTRIES) {
            synchronized (LIST_CACHE) {
                LIST_CACHE.put(cacheKey, new Cached(System.currentTimeMillis() + LIST_CACHE_TIMEOUT, entries));
            }
        }
        return entries;
    }

    /**
     * Reads a directory (and its sub-directories if required) and adds the matching keys to the entries.
     */
    private void _collect(final String containerName, final String directory, final String prefix,
            final String delimiter, final boolean shallow, final Map<String, Entry> entries) throws S3Exception {
        final FileListElement[] children;
        try {
            children = _session.getFileList(_getFilename(containerName + "/" + directory).getValue());
        } catch (final S3Exception e) {
            throw e;
        } catch (final Throwable t) {
            final var message = t.getMessage();
            if (t instanceof EccmdException && message != null && message.startsWith("Destination not found")) {
                throw new S3Exception(S3ErrorCode.NO_SUCH_BUCKET);
            }
            logger.warn("list", t);
            if (!isMissingOrDenied(t)) {
                throw new S3Exception(S3ErrorCode.SERVICE_UNAVAILABLE, "Directory listing failed", t);
            }
            return; // The directory does not exist (or is not accessible): nothing to list
        }
        for (final FileListElement child : children) {
            final var name = child.getName();
            if (name == null || name.isEmpty() || name.equals(".") || name.equals("..") || name.contains("/")) {
                continue;
            }
            final var key = directory.isEmpty() ? name : directory + "/" + name;
            if (child.isDirectory()) {
                final var folder = key + "/";
                if (shallow) {
                    if (folder.startsWith(prefix)) {
                        _add(entries, folder, child, prefix, delimiter);
                    }
                } else if (folder.startsWith(prefix) || prefix.startsWith(folder)) {
                    _collect(containerName, key, prefix, delimiter, shallow, entries);
                }
            } else if (key.startsWith(prefix)) {
                _add(entries, key, child, prefix, delimiter);
            }
        }
    }

    /**
     * Adds a key to the entries, folded into a common prefix if the delimiter is found after the prefix.
     */
    private static void _add(final Map<String, Entry> entries, final String key, final FileListElement element,
            final String prefix, final String delimiter) {
        final var index = delimiter.isEmpty() ? -1 : key.indexOf(delimiter, prefix.length());
        if (index >= 0) {
            final var commonPrefix = key.substring(0, index + delimiter.length());
            if (!entries.containsKey(commonPrefix)) {
                final var folder = new FileListElement();
                folder.setName(commonPrefix);
                folder.setPath(commonPrefix);
                folder.setRight("drwxr-x---");
                folder.setSize("2048");
                folder.setTime(element.getTime());
                entries.put(commonPrefix, new Entry(commonPrefix, folder, true));
            }
        } else {
            entries.put(key, new Entry(key, element, false));
        }
    }

    /**
     * Removes the blobs.
     *
     * @param containerName
     *            the container name
     * @param blobNames
     *            the blob names
     *
     * @throws ecmwf.ecpds.mover.plugin.http.S3Exception
     *             the s 3 exception
     */
    public void removeBlobs(final String containerName, final Collection<String> blobNames) throws S3Exception {
        logger.debug("removeBlobs: " + containerName + ", " + blobNames);
        for (final String blobName : blobNames) {
            final var path = _getFilename(containerName + "/" + blobName);
            logger.debug("removeBlobs: bucket=" + containerName + ": " + path);
            try {
                _session.deleteFile(path.getValue(), true);
            } catch (final Throwable t) {
                logger.warn("removeBlobs", t);
            }
        }
    }

    /**
     * Blob metadata.
     *
     * @param containerName
     *            the container name
     * @param blobName
     *            the blob name
     *
     * @return the blob metadata
     *
     * @throws ecmwf.ecpds.mover.plugin.http.S3Exception
     *             the s 3 exception
     */
    public BlobMetadata blobMetadata(final String containerName, final String blobName) throws S3Exception {
        logger.debug("blobMetadata: " + containerName + ", " + blobName);
        final var path = _getFilename(containerName + "/" + blobName);
        logger.debug("blobMetadata: bucket=" + containerName + ": " + path);
        try {
            return new BlobMetadata(_session.getFileListElement(path.getValue()), path.getValue());
        } catch (final Throwable t) {
            logger.warn("blobMetadata", t);
        }
        throw new S3Exception(S3ErrorCode.NO_SUCH_KEY);
    }

    /**
     * Gets the blob.
     *
     * @param containerName
     *            the container name
     * @param blobName
     *            the blob name
     * @param options
     *            the options
     *
     * @return the blob
     *
     * @throws ecmwf.ecpds.mover.plugin.http.S3Exception
     *             the s 3 exception
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public Blob getBlob(final String containerName, final String blobName, final GetOptions options)
            throws S3Exception, IOException {
        logger.debug("getBlob: " + containerName + ", " + blobName + ", " + options);
        return new Blob(_remoteAddress, _session, blobMetadata(containerName, blobName), options);
    }

    /**
     * Gets the filename.
     *
     * Return a boolean to indicate if this is a container (destination) and the normalized internal path in ECPDS.
     *
     * @param filename
     *            the filename
     *
     * @return the map. entry
     *
     * @throws S3Exception
     *             the s 3 exception
     */
    private final Map.Entry<Boolean, String> _getFilename(final String filename) throws S3Exception {
        try {
            // When the bucket name equals the session username (used for anonymous / self-named
            // bucket access), strip that leading segment so the path maps to the root of the
            // user's data space — mirroring the HTTPS home endpoint behaviour.
            final var user = _session.getUser();
            final var userPrefix = user + "/";
            final var effective = filename.startsWith(userPrefix) ? filename.substring(userPrefix.length())
                    : filename.equals(user) ? "" : filename;
            final var path = Format.normalizePath(effective);
            return new AbstractMap.SimpleEntry<>(path.startsWith("/") && path.split("/").length == 2,
                    "[" + user + "]DATA:" + path);
        } catch (final FileNotFoundException e) {
            throw new S3Exception(S3ErrorCode.NO_SUCH_BUCKET);
        }
    }

    /**
     * Put blob.
     *
     * Upload data from the given input stream and store it at containerName/blobName. Mirrors the write path used by
     * the REST server (RESTServer.dataFilePost). After the transfer completes a ProxyEvent is recorded so the upload
     * appears in the transfer history, and the ECPDS-assigned ETag is returned.
     *
     * @param containerName
     *            the container name
     * @param blobName
     *            the blob name
     * @param is
     *            the input stream supplying the object data
     *
     * @return the ETag string assigned by ECPDS for the stored object
     *
     * @throws ecmwf.ecpds.mover.plugin.http.S3Exception
     *             the s 3 exception
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public String putBlob(final String containerName, final String blobName, final InputStream is)
            throws S3Exception, IOException {
        final var path = _getFilename(containerName + "/" + blobName);
        logger.debug("putBlob: bucket=" + containerName + ", blob=" + blobName + ": " + path);
        ProxySocket proxy = null;
        OutputStream out = null;
        StreamPlugThread plug = null;
        final var startTime = System.currentTimeMillis();
        // Wrap to count bytes uploaded
        final long[] bytesSent = { 0 };
        final boolean[] eof = { false };
        final Throwable[] healthFailure = { null };
        final var checkedInput = StreamPlugThread.checkedInput(is);
        final var countingIs = new java.io.FilterInputStream(checkedInput) {
            @Override
            public int read() throws IOException {
                final int b;
                try {
                    b = super.read();
                } catch (final InterruptedIOException failure) {
                    throw new IOException("Upload read interrupted", failure);
                }
                if (b != -1) {
                    bytesSent[0]++;
                    _session.addBytesIn(1);
                } else {
                    eof[0] = true;
                }
                return b;
            }

            @Override
            public int read(final byte[] b, final int off, final int len) throws IOException {
                final int n;
                try {
                    n = super.read(b, off, len);
                } catch (final InterruptedIOException failure) {
                    throw new IOException("Upload read interrupted", failure);
                }
                if (n > 0) {
                    bytesSent[0] += n;
                    _session.addBytesIn(n);
                } else if (n == -1) {
                    eof[0] = true;
                } else if (len > 0) {
                    throw new IOException("Upload source made no progress");
                }
                return n;
            }

            @Override
            public int available() throws IOException {
                try {
                    final int n = super.available();
                    if (n < 0) {
                        throw new IOException("Upload source returned invalid availability");
                    }
                    return n;
                } catch (final Throwable failure) {
                    healthFailure[0] = failure;
                    throw failure;
                }
            }
        };
        _session.startStreamIn();
        try {
            proxy = _session.getPreparedProxySocketOutput(path.getValue(), 0, 640);
            out = proxy.getDataOutputStream();
            final var monitoredOut = new java.io.FilterOutputStream(out) {
                @Override
                public void write(final byte[] bytes, final int offset, final int length) throws IOException {
                    try {
                        this.out.write(bytes, offset, length);
                    } catch (final InterruptedIOException failure) {
                        throw new IOException("Upload write interrupted", failure);
                    }
                }

                @Override
                public void flush() throws IOException {
                    try {
                        super.flush();
                    } catch (final Throwable failure) {
                        healthFailure[0] = failure;
                        throw failure;
                    }
                }
            };
            plug = new StreamPlugThread(countingIs, monitoredOut);
            plug.configurableRun();
            final var message = plug.getMessage();
            plug.close();
            IOException producerFailure = null;
            if (message != null) {
                producerFailure = new IOException("Upload failed: " + message);
            } else {
                try {
                    StreamPlugThread.checkInputFailure(checkedInput);
                    if (healthFailure[0] != null) {
                        throw new IOException("Upload stream health check failed", healthFailure[0]);
                    }
                    if (!eof[0]) {
                        throw new IOException("Upload failed before end of input");
                    }
                    if (Thread.currentThread().isInterrupted()) {
                        throw new IOException("Upload interrupted");
                    }
                } catch (final IOException failure) {
                    producerFailure = failure;
                }
            }
            if (producerFailure == null) {
                proxy.finishUpload();
            }
            out.close();
            out = null;
            proxy.close();
            // Record the transfer event BEFORE check() so DataFileAccessImpl picks it up
            final var setup = _session.getECtransSetup();
            if (!proxy.hasDirectUploadTransport() && (setup == null
                    || setup.getBoolean(ecmwf.common.ectrans.ECtransOptions.USER_PORTAL_TRIGGER_EVENT))) {
                final var event = new ProxyEvent(proxy); // constructor attaches event to proxy
                event.setProtocol("s3");
                event.setLocalHost(_mover.getRoot());
                event.setRemoteHost(_remoteAddress);
                event.setUserType(ProxyEvent.UserType.DATA_USER);
                event.setUserName(_session.getUser());
                event.setUpload(true);
                event.setStartTime(startTime);
                event.setDuration(System.currentTimeMillis() - startTime);
                event.setSent(bytesSent[0]);
            }
            if (!proxy.hasDirectUploadTransport() || proxy.isDirectUploadFinished()) {
                _session.check(proxy);
            }
            if (producerFailure != null) {
                throw producerFailure;
            }
            // Return the ECPDS ETag for the uploaded object
            final var element = _session.getFileListElement(path.getValue());
            return _mover.getMasterInterface().getETag(Long.parseLong(element.getComment().trim()));
        } catch (final IOException ioe) {
            throw ioe;
        } catch (final Throwable t) {
            throw new IOException("putBlob failed: " + Format.getMessage(t), t);
        } finally {
            _session.endStreamIn();
            StreamPlugThread.closeQuietly(plug);
            StreamPlugThread.closeQuietly(out);
            StreamPlugThread.closeQuietly(proxy);
        }
    }

    /**
     * {@inheritDoc}
     *
     * Close.
     */
    @Override
    public void close() throws IOException {
        _session.close(false);
    }
}
