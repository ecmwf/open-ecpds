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
import java.util.List;
import java.util.Map;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import ecmwf.common.ecaccess.EccmdException;
import ecmwf.common.ecaccess.FileListElement;
import ecmwf.common.ecaccess.StarterServer;
import ecmwf.common.ecaccess.UserSession;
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
    public boolean containerExists(final String containerName) {
        logger.debug("containerExists: " + containerName);
        try {
            final var path = _getFilename(containerName);
            return path.getKey() && _session.getFileListElement(path.getValue()).isDirectory();
        } catch (final Throwable t) {
            logger.warn("containerExists", t);
        }
        return false;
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
     * List.
     *
     * @return the list
     *
     * @throws ecmwf.ecpds.mover.plugin.http.S3Exception
     *             the s 3 exception
     */
    public List<StorageMetadata> list() throws S3Exception {
        logger.debug("list");
        return list("", new ListContainerOptions(), "", 1000);
    }

    /**
     * List.
     *
     * @param containerName
     *            the container name
     * @param options
     *            the options
     * @param prefix
     *            the prefix
     * @param maxKeys
     *            the max keys
     *
     * @return the list
     *
     * @throws ecmwf.ecpds.mover.plugin.http.S3Exception
     *             the s 3 exception
     */
    public List<StorageMetadata> list(final String containerName, final ListContainerOptions options,
            final String prefix, final int maxKeys) throws S3Exception {
        final var path = _getFilename(containerName + "/" + prefix);
        final List<StorageMetadata> result = new ArrayList<>();
        logger.debug("list: bucket=" + containerName + ", maxKeys=" + maxKeys + ": " + path);
        try {
            for (final FileListElement element : _session.getFileList(path.getValue())) {
                if (options.isRecursive() && element.isDirectory()) {
                    // This is a new directory and the request is recursive so let's call this
                    // method recursively, unless we have already reached the maximum number of keys
                    final var newMaxKeys = maxKeys - result.size();
                    if (newMaxKeys > 0) {
                        for (final StorageMetadata metadata : list(containerName, options,
                                prefix + "/" + element.getName(), newMaxKeys)) {
                            if (_isTruncated(result, newMaxKeys, metadata)) {
                                break;
                            }
                        }
                    }
                } else if (_isTruncated(result, maxKeys, new StorageMetadata("".equals(containerName), element))) {
                    break;
                }
            }
        } catch (final EccmdException t) {
            final var message = t.getMessage();
            if (message != null && message.startsWith("Destination not found")) {
                throw new S3Exception(S3ErrorCode.NO_SUCH_BUCKET);
            }
            logger.warn("list", t);
        } catch (final Throwable t) {
            logger.warn("list", t);
        }
        return result;
    }

    /**
     * Checks if is truncated.
     *
     * Add the metadata to the list and check if the listing should be stopped there (meaning we have reached the limit
     * specified by the max keys parameter).
     *
     * @param result
     *            the result
     * @param maxKeys
     *            the max keys
     * @param metadata
     *            the metadata
     *
     * @return true, if successful
     */
    private static boolean _isTruncated(final List<StorageMetadata> result, final int maxKeys,
            final StorageMetadata metadata) {
        logger.debug("add" + metadata.getType() + ": " + metadata.getName());
        result.add(metadata);
        final var truncated = maxKeys > 0 && result.size() >= maxKeys;
        metadata.setTruncated(truncated);
        return truncated;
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
