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

package ecmwf.ecpds.mover;

/**
 * ECMWF Product Data Store (OpenECPDS) Project
 *
 * @author Laurent Gougeon - syi@ecmwf.int, ECMWF.
 * @version 6.7.7
 * @since 2024-07-01
 */

import static ecmwf.common.ectrans.ECtransGroups.Module.HOST_ECTRANS;
import static ecmwf.common.ectrans.ECtransOptions.HOST_ACQUISITION_ALLOW_SOURCE_SIZE_MISMATCH_PATTERN;
import static ecmwf.common.ectrans.ECtransOptions.HOST_ACQUISITION_SKIP_POST_RETRIEVAL_SIZE_CHECK_PATTERN;
import static ecmwf.common.text.Util.isNotEmpty;
import static ecmwf.ecpds.master.DataFilePath.getPath;

import java.io.BufferedReader;
import java.util.Set;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.InterruptedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import ecmwf.common.database.DataFile;
import ecmwf.common.database.Host;
import ecmwf.common.ecaccess.StarterServer;
import ecmwf.common.ectrans.ECtransOptions;
import ecmwf.common.ectrans.RangeNotSupportedException;
import ecmwf.common.technical.Cnf;
import ecmwf.common.technical.CleanableSupport;
import ecmwf.common.technical.GenericFile;
import ecmwf.common.technical.GenericFile.ReceiveCompletion;
import ecmwf.common.technical.GenericFile.StagedReceive;
import ecmwf.common.technical.PipedInputStream;
import ecmwf.common.technical.PipedOutputStream;
import ecmwf.common.technical.StreamPlugThread;
import ecmwf.common.technical.ThreadService.ConfigurableRunnable;
import ecmwf.common.text.Format;
import ecmwf.ecpds.master.transfer.HostOption;
import ecmwf.ecpds.mover.MoverServer.ECproxyCallback;

/**
 * The Class ECtransInputStream.
 */
final class ECtransInputStream extends InputStream implements AutoCloseable {
    /** The Constant _log. */
    private static final Logger _log = LogManager.getLogger(ECtransInputStream.class);

    /** The Constant mover. */
    private static final MoverServer MOVER = StarterServer.getInstance(MoverServer.class);
    private static final AtomicLong FAILURE_ORDER = new AtomicLong();

    private record ObservedFailure(IOException error, long order) {
    }

    private static ObservedFailure firstFailure(final ObservedFailure first, final ObservedFailure second) {
        return first == null ? second : second == null || first.order() <= second.order() ? first : second;
    }

    /** The Constant ECAUTH_USER. */
    private static final String ECAUTH_USER = "$dataFile[ecauthUser]";

    /** The Constant ECAUTH_HOST. */
    private static final String ECAUTH_HOST = "$dataFile[ecauthHost]";

    /** Cleaner support for resource cleanup. */
    private final CleanableSupport cleaner;
    private final AtomicReference<SourceInputStream> cleanupInput = new AtomicReference<>();
    private boolean verificationRequested;

    /** The host for source. */
    private Host hostForSource = null;

    /** The source file name. */
    private String sourceFileName;

    /** The source file size. */
    private long sourceFileSize;

    private boolean sizeVerificationBypassed;

    public boolean isSizeVerificationBypassed() {
        return sizeVerificationBypassed;
    }

    /** The in. */
    private SourceInputStream in = null;

    /**
     * Instantiates a new ectrans input stream.
     *
     * @param hostsForSource
     *            the hosts for source
     * @param dataFile
     *            the data file
     * @param posn
     *            the posn
     *
     * @throws SourceNotAvailableException
     *             the source not available exception
     */
    public ECtransInputStream(final Host[] hostsForSource, final DataFile dataFile, final long posn)
            throws SourceNotAvailableException {
        this(hostsForSource, dataFile, posn, null);
    }

    /**
     * Instantiates a new ectrans input stream which can retrieve the file by chunks (see the retrieval.chunk* options
     * of the host). Only the data retrieval should use it.
     *
     * @param hostsForSource
     *            the hosts for source
     * @param dataFile
     *            the data file
     * @param posn
     *            the posn
     * @param chunksTarget
     *            the file in which the retrieved file will be stored, allowing to retrieve it by chunks written at
     *            their position in a staging file (see {@link #getStagedReceive()}), or null if the file must never be
     *            retrieved by chunks
     *
     * @throws SourceNotAvailableException
     *             the source not available exception
     */
    public ECtransInputStream(final Host[] hostsForSource, final DataFile dataFile, final long posn,
            final GenericFile chunksTarget) throws SourceNotAvailableException {
        try {
            final var fileSize = dataFile.getSize();
            final var hostsList = new StringBuilder();
            Throwable throwable = null;
            for (var i = 0; i < hostsForSource.length; i++) {
                hostForSource = hostsForSource[i];
                final var login = hostForSource.getLogin();
                final var host = hostForSource.getHost();
                // Is it a generic host for source?
                if ((dataFile.getEcauthUser() == null || dataFile.getEcauthHost() == null)
                        && (login.indexOf(ECAUTH_USER) != -1 || host.indexOf(ECAUTH_HOST) != -1)) {
                    _log.debug("Discarding generic source host {} (file was pushed through the data portal)",
                            hostForSource.getNickname());
                    continue;
                }
                _log.debug("Trying getting source from {}", hostForSource.getNickname());
                if (isNotEmpty(login)) {
                    hostForSource.setLogin(Format.replaceAll(login, ECAUTH_USER, dataFile.getEcauthUser()));
                    _log.debug("Using login: {}", hostForSource.getLogin());
                }
                if (isNotEmpty(host)) {
                    hostForSource.setHost(Format.replaceAll(host, ECAUTH_HOST, dataFile.getEcauthHost()));
                    _log.debug("Using host: {}", hostForSource.getHost());
                }
                final var copy = (Host) hostForSource.clone();
                final var acquisition = HostOption.ACQUISITION.equals(copy.getType());
                final var backup = HostOption.BACKUP.equals(copy.getType());
                if (!backup && (copy.getUseSourcePath() || acquisition)) {
                    // This is either a source host or a host for acquisition so we
                    // have to set the source with the full original path
                    sourceFileName = dataFile.getSource();
                    copy.setDir("");
                } else {
                    // This is a backup host on a data mover host so we have to find
                    // the correct path on the mover
                    sourceFileName = getPath(dataFile);
                }
                hostsList.append(hostsList.isEmpty() ? "" : ", ").append("Host=").append(copy.getName()).append(" (")
                        .append(copy.getNickname()).append(")");
                final var setup = HOST_ECTRANS.getECtransSetup(copy.getData());
                final var module = copy.getTransferMethod().getECtransModuleName();
                final var index = dataFile.getIndex();
                try {
                    if (index > 0 && !backup && copy.getUseSourcePath()) {
                        // This is an index file
                        sourceFileSize = fileSize;
                        if (setup.getBoolean(ECtransOptions.HOST_ECTRANS_USEMGET)) {
                            copy.setName(null); // Prevent it to be updated on the master!
                            // This is a source host and the file is an index but
                            // the list of files will be processed by the transfer
                            // module directly!
                            setup.set(ECtransOptions.HOST_ECTRANS_USEMGET, true);
                            copy.setData(setup.getData());
                            final var out = new PipedOutputStream();
                            this.in = new SimpleInputStream(
                                    MOVER.get(out, copy, sourceFileName, posn, dataFile,
                                            dataFile.getRetrievalWeatherContext()),
                                    new PipedInputStream(out, StreamPlugThread.DEFAULT_BUFF_SIZE), copy,
                                    sourceFileName);
                            _log.info("Files in {} will be retrieved from {} (index managed by transfer module {})",
                                    sourceFileName, copy.getNickname(), module);
                            return;
                        }
                        // This is a source host and the file is an index so we
                        // have to retrieve the list of files first!
                        try {
                            final var fileNames = loadFileListFor(copy, sourceFileName);
                            final var size = fileNames.size();
                            if (size != index) {
                                throw new IOException("Wrong number of files in index (" + size + "!=" + index + ")");
                            }
                            _log.info("Index file {} contains {} name(s)", sourceFileName, index);
                            this.in = new MultipleInputStream(copy, fileNames, posn, dataFile);
                            _log.info("Files in {} will be retrieved from {}", sourceFileName, copy.getNickname());
                            return;
                        } catch (final Throwable t) {
                            if (i == hostsForSource.length - 1) {
                                throw new SourceNotAvailableException("Could not load index file on "
                                        + hostsList.toString() + " from DataMover=" + MOVER.getRoot(), t);
                            } else {
                                _log.warn("Could not load index file ({}) on {}", sourceFileName, hostsList, t);
                            }
                        }
                    } else {
                        // This is not an index so we try to get the file directly!
                        final var skipRemoteSize = setup
                                .matches(HOST_ACQUISITION_SKIP_POST_RETRIEVAL_SIZE_CHECK_PATTERN, sourceFileName);
                        sourceFileSize = skipRemoteSize ? -1 : MOVER.size(copy, sourceFileName);
                        if (skipRemoteSize) {
                            _log.info("Skipping remote size query and expected-size validation for {}", sourceFileName);
                        }
                        final var fifo = sourceFileSize == 0 && fileSize == -1;
                        final var link = sourceFileSize >= 0 && fileSize == -1;
                        if (skipRemoteSize || fifo || link
                                || (sourceFileSize == -1 && acquisition && i == hostsForSource.length - 1)
                                || (sourceFileSize != fileSize && setup
                                        .matches(HOST_ACQUISITION_ALLOW_SOURCE_SIZE_MISMATCH_PATTERN, sourceFileName))
                                || sourceFileSize == fileSize) {
                            if (fifo) {
                                _log.debug("Fifo detected on the remote host (removing {}.hostList)", module);
                                // We have to make sure there is no
                                // ecauth.hostList defined in the Host as with the
                                // fifo we have to connect to the original node (the
                                // fifo are not shared among nodes)!
                                setup.remove(ECtransOptions.HOST_ECAUTH_HOST_LIST);
                                copy.setData(setup.getData());
                            }
                            final var plan = chunksTarget == null || !chunksTarget.supportsStagedReceive()
                                    || skipRemoteSize || fifo || link ? null
                                            : ChunkPlan.of(setup, module, sourceFileName, sourceFileSize, posn,
                                                    dataFile);
                            if (plan != null) {
                                final var chunkHost = copy;
                                final var chunkName = sourceFileName;
                                // Reserve the space of the file (or check it) before retrieving anything!
                                final var stage = chunksTarget.openStagedReceive(sourceFileSize,
                                        Cnf.at("ChunkedRetrieval", "preallocate", true));
                                try {
                                    this.in = new ChunkedInputStream(new ChunkedInputStream.ChunkFetcher() {
                                        @Override
                                        public ChunkedInputStream.ChunkTransfer start(final java.io.OutputStream out,
                                                final long from, final long count, final boolean first)
                                                throws IOException {
                                            final MoverServer.ECproxyCallback callback;
                                            try {
                                                callback = MOVER.get(out, chunkHost, chunkName, from, count, dataFile,
                                                        first ? dataFile.getRetrievalWeatherContext() : null);
                                            } catch (final ecmwf.common.ectrans.ECtransException e) {
                                                throw new IOException(e.getMessage(), e);
                                            }
                                            return new ChunkedInputStream.ChunkTransfer() {
                                                @Override
                                                public void check() throws IOException {
                                                    callback.check();
                                                }

                                                @Override
                                                public void cancel() {
                                                    callback.cancel();
                                                }

                                                @Override
                                                public String remoteHostName() {
                                                    return callback.getRemoteHostName();
                                                }
                                            };
                                        }

                                        @Override
                                        public SourceInputStream openWhole() throws IOException {
                                            final var out = new PipedOutputStream();
                                            try {
                                                return new SimpleInputStream(
                                                        MOVER.get(out, chunkHost, chunkName, 0, dataFile,
                                                                dataFile.getRetrievalWeatherContext()),
                                                        new PipedInputStream(out, StreamPlugThread.DEFAULT_BUFF_SIZE),
                                                        chunkHost, chunkName);
                                            } catch (final ecmwf.common.ectrans.ECtransException e) {
                                                throw new IOException(e.getMessage(), e);
                                            }
                                        }
                                    }, sourceFileName, sourceFileSize, plan, stage);
                                } catch (final Throwable t) {
                                    stage.close();
                                    throw t;
                                }
                                sizeVerificationBypassed = skipRemoteSize;
                                _log.info(
                                        "File {} will be retrieved from {} by chunks of {} ({} connection(s), space {})",
                                        sourceFileName, copy.getNickname(), Format.formatSize(plan.chunkSize()),
                                        plan.connections(), stage.reservation());
                                return;
                            }
                            final var out = new PipedOutputStream();
                            this.in = new SimpleInputStream(
                                    MOVER.get(out, copy, sourceFileName, posn, dataFile,
                                            dataFile.getRetrievalWeatherContext()),
                                    new PipedInputStream(out, StreamPlugThread.DEFAULT_BUFF_SIZE), copy,
                                    sourceFileName);
                            sizeVerificationBypassed = skipRemoteSize;
                            _log.info("File {} will be retrieved from {}", sourceFileName, copy.getNickname());
                            return;
                        }
                        if (i == hostsForSource.length - 1) {
                            throw new SourceNotAvailableException("Incorrect size (" + sourceFileSize + " bytes) on "
                                    + hostsList.toString() + " from DataMover=" + MOVER.getRoot());
                        } else {
                            _log.warn("Incorrect size ({} bytes) on {}", sourceFileSize, hostsList);
                        }
                    }
                } catch (final SourceNotAvailableException t) {
                    throwable = t;
                    throw t;
                } catch (final Throwable t) {
                    throwable = t;
                    _log.warn("File {} not retrieved from {}", sourceFileName, copy.getNickname(), t);
                }
            }
            final var authHost = dataFile.getEcauthHost();
            final var snae = new SourceNotAvailableException(
                    "Not retrieved " + (!hostsList.isEmpty() ? "using " + hostsList + " on DataMover=" + MOVER.getRoot()
                            : "(hosts list empty)") + (isNotEmpty(authHost) ? " with source " + authHost : ""));
            snae.initCause(throwable);
            throw snae;
        } finally {
            final var inRef = this.in;
            if (inRef != null) {
                final var cleanupRef = cleanupInput;
                cleanupRef.set(inRef);
                this.cleaner = new CleanableSupport(this, () -> {
                    final var source = cleanupRef.getAndSet(null);
                    if (source != null)
                        source.close();
                });
            } else {
                this.cleaner = null;
            }
        }
    }

    /**
     * Get the staging file of the retrieved file when it is retrieved by chunks. The content is written to it while the
     * stream is read, the stream has then to be consumed with {@link StagedReceive#receive} which publishes the file.
     *
     * @return the staged receive, or null if the file is retrieved as a normal stream
     */
    public GenericFile.StagedReceive getStagedReceive() {
        return in instanceof final ChunkedInputStream chunked ? chunked.getStagedReceive() : null;
    }

    /**
     * Get the source file name used when downloading from the source (either the original source name when downloaded
     * from an acquisition host, or the ECPDS data mover path when downloaded from a source host).
     *
     * @return the source file name
     */
    public String getSourceFileName() {
        return sourceFileName;
    }

    /**
     * Get the source file size from the remote host, or -1 when the query is skipped or the size is unknown.
     *
     * @return the source file size
     */
    public long getSourceFileSize() {
        return sourceFileSize;
    }

    /**
     * Select full-object verification before any reads or decorators are installed. Ordinary close remains cancellation
     * for cached/range consumers; only this handle may certify a successful full receive. A module/filter that
     * suppresses its own errors can still report a false successful callback.
     */
    ReceiveCompletion receiveCompletion(final long expectedSize) throws IOException {
        if (verificationRequested || cleaner.isCleaned())
            throw new IOException("Source verification already selected or stream closed");
        verificationRequested = true;
        if (in instanceof final SimpleInputStream simple) {
            in = new CachedInputStream(simple, StreamPlugThread.DEFAULT_BUFF_SIZE);
            cleanupInput.set(in);
        }
        final var source = in;
        try {
            source.expect(expectedSize);
        } catch (final IOException failure) {
            source.abort();
            throw failure;
        }
        final var outcome = new AtomicInteger();
        return new ReceiveCompletion() {
            @Override
            public void complete() throws IOException {
                try {
                    source.awaitCompletion();
                    if (!outcome.compareAndSet(0, 1) && outcome.get() == 2)
                        throw new IOException("Source transfer cancelled");
                } catch (final IOException failure) {
                    abort();
                    throw failure;
                }
            }

            @Override
            public void abort() {
                if (outcome.compareAndSet(0, 2) || outcome.get() == 2)
                    source.abort();
            }
        };
    }

    /**
     * Load the list of fileNames for the given index.
     *
     * @param host
     *            the host
     * @param indexFileName
     *            the index file name
     *
     * @return the vector
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private static List<String> loadFileListFor(final Host host, final String indexFileName) throws IOException {
        final List<String> result = new ArrayList<>();
        ECproxyCallback callback = null;
        BufferedReader reader = null;
        PipedOutputStream out = null;
        PipedInputStream in = null;
        try {
            out = new PipedOutputStream();
            in = new PipedInputStream(out, StreamPlugThread.DEFAULT_BUFF_SIZE);
            reader = new BufferedReader(new InputStreamReader(in));
            callback = MOVER.get(out, host, indexFileName, 0, null);
            try {
                String line;
                // Read the file in the format:
                // filename
                while ((line = reader.readLine()) != null) {
                    line = line.trim();
                    // The end of the line might include a comment?
                    final var index = line.indexOf("#");
                    if (index != -1) {
                        line = line.substring(0, index).trim();
                    }
                    // Skip the empty lines!
                    if (line.isEmpty()) {
                        continue;
                    }
                    // We have a new file!
                    _log.debug("For index {} -> {}", indexFileName, line);
                    result.add(line);
                }
            } finally {
                // Let's check if the target host didn't report any problem
                // during the upload?
                callback.check();
            }
        } catch (final Throwable t) {
            throw new IOException("Loading index file (" + result.size() + " entries)", t);
        } finally {
            StreamPlugThread.closeQuietly(reader);
            StreamPlugThread.closeQuietly(in);
            StreamPlugThread.closeQuietly(out);
        }
        return result;
    }

    /**
     * Gets the remote host name.
     *
     * @return the remote host name
     */
    String getRemoteHostName() {
        return in.getRemoteHostName();
    }

    /**
     * Gets the host.
     *
     * @return the host
     */
    public Host getHost() {
        return hostForSource;
    }

    /**
     * Available.
     *
     * @return the int
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public int available() throws IOException {
        if (cleaner.isCleaned()) {
            throw new IOException("Stream closed");
        }
        return in.available();
    }

    /**
     * Read.
     *
     * @return the int
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public int read() throws IOException {
        in.checkReadable(cleaner.isCleaned());
        return in.read();
    }

    /**
     * Read.
     *
     * @param b
     *            the b
     *
     * @return the int
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public int read(final byte[] b) throws IOException {
        in.checkReadable(cleaner.isCleaned());
        return in.read(b);
    }

    /**
     * Read.
     *
     * @param b
     *            the b
     * @param off
     *            the off
     * @param len
     *            the len
     *
     * @return the int
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public int read(final byte[] b, final int off, final int len) throws IOException {
        in.checkReadable(cleaner.isCleaned());
        return in.read(b, off, len);
    }

    /**
     * Closes this stream and performs all associated cleanup.
     *
     * @throws IOException
     *             If an error occurs during closing.
     */
    @Override
    public void close() throws IOException {
        cleaner.close();
    }

    /**
     * The Class SourceInputStream. A class to allow getting the name of the source file. This interface is implemented
     * by the various input streams.
     */
    abstract static class SourceInputStream extends InputStream {
        volatile IOException exception;
        private long failureOrder;
        private volatile ObservedFailure retainedFailure;
        private int producers;
        private long expected = -1;
        private long produced;
        private boolean cancelled;

        SourceInputStream() {
            this(1);
        }

        SourceInputStream(final int producers) {
            this.producers = producers;
        }

        final synchronized void recordFailure(final Throwable failure) {
            final var error = failure instanceof final IOException io ? io : new IOException(failure);
            if (exception == null) {
                failureOrder = FAILURE_ORDER.incrementAndGet();
                exception = error;
            } else if (exception != error && exception.getSuppressed().length < 8)
                exception.addSuppressed(error);
            notifyAll();
        }

        ObservedFailure observedFailure() {
            final var failure = exception;
            return firstFailure(failure == null ? null : new ObservedFailure(failure, failureOrder), retainedFailure);
        }

        final synchronized void rememberFailure(final ObservedFailure failure) {
            retainedFailure = firstFailure(retainedFailure, failure);
            notifyAll();
        }

        final synchronized void expect(final long size) throws IOException {
            expected = size;
            if (size >= 0 && produced > size)
                recordFailure(new IOException("Source supplied more than " + size + " expected bytes"));
            if (exception != null)
                throw exception;
        }

        final synchronized void produced(final int count) throws IOException {
            if (count > Long.MAX_VALUE - produced)
                throw new IOException("Source byte count overflow");
            produced += count;
            if (expected >= 0 && produced > expected)
                throw new IOException("Source supplied more than " + expected + " expected bytes");
        }

        final synchronized void producerDone() {
            producers--;
            notifyAll();
        }

        final synchronized boolean cancel() {
            if (cancelled)
                return false;
            if (producers == 0 && exception == null && !cancelled)
                return false;
            cancelled = true;
            notifyAll();
            return true;
        }

        final synchronized void awaitCompletion() throws IOException {
            final var deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
            InterruptedException interruption = null;
            try {
                while (producers != 0 && exception == null && !cancelled) {
                    final var remaining = deadline - System.nanoTime();
                    if (remaining <= 0) {
                        recordFailure(new IOException("Timed out waiting for source completion"));
                        break;
                    }
                    TimeUnit.NANOSECONDS.timedWait(this, remaining);
                }
            } catch (final InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                interruption = interrupted;
            }
            final var failure = observedFailure();
            if (failure != null)
                throw failure.error();
            if (Thread.currentThread().isInterrupted()) {
                final var interrupted = new InterruptedIOException("Interrupted waiting for source completion");
                interrupted.initCause(interruption);
                throw interrupted;
            }
            if (cancelled)
                throw new IOException("Source transfer cancelled");
            if (expected >= 0 && produced != expected)
                throw new IOException("Source supplied " + produced + " bytes instead of " + expected);
        }

        final int checkedRead(final int count) throws IOException {
            checkReadable(false);
            if (count < 0)
                awaitCompletion();
            return count;
        }

        final void checkReadable(final boolean closed) throws IOException {
            final var failure = observedFailure();
            if (failure != null)
                throw failure.error();
            if (closed)
                throw new IOException("Stream closed");
        }

        final int readPipe(final PipedInputStream pipe, final byte[] bytes, final int offset, final int length)
                throws IOException {
            try {
                return checkedRead(bytes == null ? pipe.read() : pipe.read(bytes, offset, length));
            } catch (final IOException failure) {
                final var observed = observedFailure();
                throw observed != null ? observed.error() : failure;
            }
        }

        abstract void abort();

        /** The _source. */
        private String source;

        /**
         * Sets the source.
         *
         * @param source
         *            the new source
         */
        void setSource(final String source) {
            this.source = source;
        }

        /**
         * Gets the source.
         *
         * @return the source
         */
        String getSource() {
            return source;
        }

        /**
         * Gets the remote host name.
         *
         * @return the remote host name
         */
        String getRemoteHostName() {
            return null;
        }
    }

    /**
     * The Class SimpleInputStream. This stream is used when only one file is to be retrieved (no index).
     */
    private static final class SimpleInputStream extends SourceInputStream {
        /** The host. */
        private final Host host;

        /** The sourceIn. */
        private final InputStream sourceIn;

        /** The closed. */
        private final AtomicBoolean closed = new AtomicBoolean(false);

        /** The callback. */
        private final ECproxyCallback callback;

        /**
         * Instantiates a new simple input stream.
         *
         * @param callback
         *            the callback
         * @param in
         *            the in
         * @param host
         *            the host
         * @param source
         *            the source
         */
        SimpleInputStream(final ECproxyCallback callback, final InputStream in, final Host host, final String source) {
            setSource(source);
            this.callback = callback;
            this.sourceIn = in;
            this.host = host;
        }

        /**
         * Gets the remote host name.
         *
         * @return the remote host name
         */
        @Override
        String getRemoteHostName() {
            return callback.getRemoteHostName();
        }

        /**
         * Available.
         *
         * @return the int
         *
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        @Override
        public int available() throws IOException {
            checkReadable(closed.get());
            return sourceIn.available();
        }

        /**
         * Read.
         *
         * @return the int
         *
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        @Override
        public int read() throws IOException {
            checkReadable(closed.get());
            try {
                return validateEof(sourceIn.read());
            } catch (final IOException failure) {
                recordFailure(failure);
                throw failure;
            }
        }

        /**
         * Read.
         *
         * @param b
         *            the b
         *
         * @return the int
         *
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        @Override
        public int read(final byte[] b) throws IOException {
            checkReadable(closed.get());
            try {
                return validateEof(sourceIn.read(b));
            } catch (final IOException failure) {
                recordFailure(failure);
                throw failure;
            }
        }

        /**
         * Read.
         *
         * @param b
         *            the b
         * @param off
         *            the off
         * @param len
         *            the len
         *
         * @return the int
         *
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        @Override
        public int read(final byte[] b, final int off, final int len) throws IOException {
            checkReadable(closed.get());
            try {
                return validateEof(sourceIn.read(b, off, len));
            } catch (final IOException failure) {
                recordFailure(failure);
                throw failure;
            }
        }

        private int validateEof(final int count) throws IOException {
            if (count < 0)
                callback.check();
            return count;
        }

        @Override
        void abort() {
            if (cancel()) {
                closed.set(true);
                try {
                    sourceIn.close();
                } catch (final Throwable failure) {
                    recordFailure(failure);
                }
                callback.cancel();
            }
        }

        /**
         * Close.
         *
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        @Override
        public void close() throws IOException {
            if (closed.compareAndSet(false, true)) {
                try {
                    try {
                        sourceIn.close();
                    } catch (final Throwable failure) {
                        recordFailure(failure);
                    }
                    try {
                        callback.check();
                    } catch (final Throwable failure) {
                        recordFailure(new IOException("Could not get source from Host=" + host.getName() + " ("
                                + host.getNickname() + ") : " + failure.getMessage(), failure));
                    }
                } finally {
                    producerDone();
                }
            }
            awaitCompletion();
        }
    }

    /**
     * The Class CachedInputStream. This class is used for each new input stream added to the queue of the multiple
     * input stream class to read data in advance and populate a cache.
     */
    /**
     * This Class is used when a large file is retrieved by chunks: several chunks are retrieved in parallel (each one
     * with its own connection) and written at their position in the staging file of the final file, whose space was
     * reserved beforehand. The stream gives the content in order while it is written (it follows the bytes already
     * received), so that the checksums and the other processing of the content can be done on the fly. A failing chunk
     * is retried from where it stopped. If the source cannot provide a range of the file, and nothing was returned yet,
     * the file is retrieved in one piece and written to the same staging file.
     */
    static final class ChunkedInputStream extends SourceInputStream {
        /** One request for a range of the file. */
        interface ChunkTransfer {
            /** Waits for the end of the transfer and throws an exception if it failed. */
            void check() throws IOException;

            /** Cancels the transfer. */
            void cancel();

            /** The name of the remote host. */
            String remoteHostName();
        }

        /** How the ranges (and the whole file) are retrieved. */
        interface ChunkFetcher {
            /**
             * Starts the retrieval of length bytes from posn, written to out (which has to be closed when done).
             *
             * @param first
             *            true for the very first request of the file
             */
            ChunkTransfer start(java.io.OutputStream out, long posn, long length, boolean first) throws IOException;

            /** Starts the retrieval of the whole file in one piece. */
            SourceInputStream openWhole() throws IOException;
        }

        private final ChunkFetcher fetcher;

        private final String sourceName;

        private final long size;

        private final long chunkSize;

        private final int chunkCount;

        private final int attempts;

        private final StagedReceive stage;

        private final java.nio.channels.FileChannel reader;

        private final Object lock = new Object();

        /** The number of bytes written at the start of each chunk (guarded by lock). */
        private final long[] written;

        private final Set<ChunkTransfer> active = ConcurrentHashMap.newKeySet();

        private final AtomicBoolean closed = new AtomicBoolean(false);

        private final AtomicBoolean readerDone = new AtomicBoolean(false);

        // Guarded by lock!
        private int nextChunk = 0;

        // Guarded by lock!
        private boolean started = false;

        private volatile SourceInputStream plain = null;

        private volatile String remoteHostName = null;

        // Only used by the reader!
        private long position = 0;

        ChunkedInputStream(final ChunkFetcher fetcher, final String sourceName, final long size, final ChunkPlan plan,
                final StagedReceive stage) throws IOException {
            super(Math.min(plan.connections(), (int) ((size + plan.chunkSize() - 1) / plan.chunkSize())) + 1);
            setSource(sourceName);
            this.fetcher = fetcher;
            this.sourceName = sourceName;
            this.size = size;
            this.chunkSize = plan.chunkSize();
            this.chunkCount = (int) ((size + chunkSize - 1) / chunkSize);
            this.stage = stage;
            this.attempts = Math.max(1, Cnf.at("ChunkedRetrieval", "retries", 3));
            this.written = new long[chunkCount];
            this.reader = java.nio.channels.FileChannel.open(stage.file().toPath(),
                    java.nio.file.StandardOpenOption.READ);
            final var count = Math.min(plan.connections(), chunkCount);
            for (var i = 0; i < count; i++) {
                new ChunkWorker().execute();
            }
        }

        /** The staging file, to be published when the content was consumed. */
        StagedReceive getStagedReceive() {
            return stage;
        }

        private long chunkLength(final int index) {
            return Math.min(chunkSize, size - index * chunkSize);
        }

        @Override
        String getRemoteHostName() {
            final var simple = plain;
            return simple != null ? simple.getRemoteHostName() : remoteHostName;
        }

        private void produced(final long count) throws IOException {
            var remaining = count;
            while (remaining > 0) {
                final var step = (int) Math.min(remaining, Integer.MAX_VALUE);
                produced(step);
                remaining -= step;
            }
        }

        private void wakeUp() {
            synchronized (lock) {
                lock.notifyAll();
            }
        }

        private void cancelActive() {
            for (final var transfer : active) {
                try {
                    transfer.cancel();
                } catch (final RuntimeException e) {
                    _log.debug("Cancelling chunk retrieval", e);
                }
            }
        }

        /** Returns the next chunk to retrieve, or -1 if there is nothing more to do. */
        private int claim() {
            synchronized (lock) {
                if (closed.get() || plain != null || exception != null || nextChunk >= chunkCount) {
                    return -1;
                }
                return nextChunk++;
            }
        }

        /** Writes at a position of the staging file, counting what is written for the chunk. */
        private final class ChunkOutput extends java.io.OutputStream {
            private final int index;

            private long position;

            ChunkOutput(final int index, final long position) {
                this.index = index;
                this.position = position;
            }

            @Override
            public void write(final int b) throws IOException {
                write(new byte[] { (byte) b }, 0, 1);
            }

            @Override
            public void write(final byte[] b, final int off, final int len) throws IOException {
                if (closed.get() || plain != null) {
                    throw new IOException("Chunked retrieval closed");
                }
                final var buffer = java.nio.ByteBuffer.wrap(b, off, len);
                while (buffer.hasRemaining()) {
                    final var count = stage.channel().write(buffer, position);
                    position += count;
                    synchronized (lock) {
                        written[index] += count;
                        lock.notifyAll();
                    }
                }
            }

            @Override
            public void close() {
                // The channel is shared and closed when the file is published or discarded!
            }
        }

        private void fetch(final int index) throws IOException {
            final var start = index * chunkSize;
            final var length = chunkLength(index);
            for (var attempt = 1;; attempt++) {
                final long have;
                synchronized (lock) {
                    have = written[index];
                }
                if (have == length) {
                    break;
                }
                if (attempt > attempts) {
                    throw new IOException("Chunk " + (index + 1) + "/" + chunkCount + " of " + sourceName
                            + " incomplete after " + attempts + " attempt(s) (" + have + "/" + length + " bytes)");
                }
                if (closed.get() || plain != null) {
                    throw new IOException("Chunked retrieval closed");
                }
                ChunkTransfer transfer = null;
                try (final var out = new ChunkOutput(index, start + have)) {
                    // Only the very first request carries the network weather scope of the retrieval!
                    transfer = fetcher.start(out, start + have, length - have, index == 0 && attempt == 1);
                    active.add(transfer);
                    transfer.check();
                    if (remoteHostName == null) {
                        remoteHostName = transfer.remoteHostName();
                    }
                } catch (final Throwable t) {
                    if (RangeNotSupportedException.isRangeNotSupported(t) || closed.get() || plain != null
                            || attempt >= attempts) {
                        throw t instanceof final IOException io ? io : new IOException(t);
                    }
                    final long now;
                    synchronized (lock) {
                        now = written[index];
                    }
                    _log.warn("Chunk {}/{} of {} failed (attempt {}/{}), resuming from {} bytes", index + 1, chunkCount,
                            sourceName, attempt, attempts, now, t);
                    try {
                        Thread.sleep(Math.min(5_000L, 500L * attempt));
                    } catch (final InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new InterruptedIOException("Interrupted while retrying chunk " + (index + 1));
                    }
                } finally {
                    if (transfer != null) {
                        active.remove(transfer);
                    }
                }
            }
            produced(length);
        }

        /** Switch to a retrieval in one piece, if nothing was returned yet. */
        private boolean fallBack(final Throwable cause) {
            synchronized (lock) {
                if (plain != null) {
                    return true;
                }
                if (started || closed.get() || exception != null) {
                    return false;
                }
                for (var i = 0; i < chunkCount; i++) {
                    if (written[i] == chunkLength(i)) {
                        return false; // Some bytes were already accounted for!
                    }
                }
                try {
                    _log.warn("Range retrieval not available for {}, retrieving the file in one piece: {}", sourceName,
                            cause.getMessage());
                    plain = fetcher.openWhole();
                } catch (final Throwable t) {
                    recordFailure(t);
                    return false;
                } finally {
                    lock.notifyAll();
                }
            }
            cancelActive();
            return true;
        }

        private final class ChunkWorker extends ConfigurableRunnable {
            @Override
            public void configurableRun() {
                try {
                    int index;
                    while ((index = claim()) >= 0) {
                        fetch(index);
                    }
                } catch (final Throwable t) {
                    if (!(RangeNotSupportedException.isRangeNotSupported(t) && fallBack(t)) && plain == null
                            && !closed.get()) {
                        recordFailure(t);
                        cancelActive();
                    }
                    if (t instanceof InterruptedException) {
                        Thread.currentThread().interrupt();
                    }
                } finally {
                    producerDone();
                    wakeUp();
                }
            }
        }

        private void readerFinished() {
            if (readerDone.compareAndSet(false, true)) {
                producerDone();
            }
        }

        @Override
        public int available() throws IOException {
            checkReadable(closed.get());
            final var simple = plain;
            return simple != null ? simple.available() : 0;
        }

        @Override
        public int read() throws IOException {
            final var one = new byte[1];
            final int count = read(one, 0, 1);
            return count < 0 ? -1 : one[0] & 0xff;
        }

        @Override
        public int read(final byte[] b) throws IOException {
            return read(b, 0, b.length);
        }

        @Override
        public int read(final byte[] b, final int off, final int len) throws IOException {
            checkReadable(closed.get());
            if (len == 0) {
                return 0;
            }
            try {
                final var simple = plain;
                if (simple != null) {
                    return readPlain(simple, b, off, len);
                }
                if (position >= size) {
                    readerFinished();
                    return checkedRead(-1);
                }
                final var index = (int) (position / chunkSize);
                final var offset = position - index * chunkSize;
                final var available = awaitBytes(index, offset);
                if (plain != null) {
                    return read(b, off, len);
                }
                final var count = (int) Math.min(len, available);
                final var buffer = java.nio.ByteBuffer.wrap(b, off, count);
                var done = 0;
                while (buffer.hasRemaining()) {
                    final var n = reader.read(buffer, position + done);
                    if (n < 0) {
                        throw new IOException("Unexpected end of the staging file at " + (position + done));
                    }
                    done += n;
                }
                position += done;
                return done;
            } catch (final IOException failure) {
                recordFailure(failure);
                throw failure;
            }
        }

        /** The one piece retrieval is also written to the staging file. */
        private int readPlain(final SourceInputStream simple, final byte[] b, final int off, final int len)
                throws IOException {
            final var count = simple.read(b, off, len);
            if (count > 0) {
                final var buffer = java.nio.ByteBuffer.wrap(b, off, count);
                var at = position;
                while (buffer.hasRemaining()) {
                    at += stage.channel().write(buffer, at);
                }
                position = at;
                produced(count);
            } else if (count < 0) {
                readerFinished();
            }
            return checkedRead(count);
        }

        /** Waits until some bytes are available at the offset of the chunk and returns how many. */
        private long awaitBytes(final int index, final long offset) throws IOException {
            synchronized (lock) {
                try {
                    while (written[index] <= offset && plain == null && exception == null && !closed.get()) {
                        lock.wait(250);
                    }
                } catch (final InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new InterruptedIOException("Interrupted waiting for chunk " + (index + 1));
                }
                if (written[index] > offset && plain == null) {
                    started = true;
                }
                checkReadable(closed.get());
                return plain != null ? 0 : written[index] - offset;
            }
        }

        @Override
        void abort() {
            if (cancel()) {
                shutdown();
            }
        }

        private void shutdown() {
            closed.set(true);
            cancelActive();
            final var simple = plain;
            if (simple != null) {
                simple.abort();
            }
            StreamPlugThread.closeQuietly(reader);
            // Remove the staging file if the file was not published!
            stage.close();
            wakeUp();
        }

        @Override
        public void close() throws IOException {
            if (closed.compareAndSet(false, true)) {
                shutdown();
                final var simple = plain;
                if (simple != null) {
                    try {
                        simple.close();
                    } catch (final IOException failure) {
                        recordFailure(failure);
                    }
                }
                readerFinished();
                // Remove the staging file if the file was not published!
                stage.close();
            }
            awaitCompletion();
        }
    }

    private static final class CachedInputStream extends SourceInputStream {
        /** The input. */
        private final SimpleInputStream input;

        /** The pipeOutput. */
        private final PipedOutputStream pipeOutput;

        /** The pipeInput. */
        private final PipedInputStream pipeInput;

        /** The closed. */
        private final AtomicBoolean closed = new AtomicBoolean(false);
        private final CopyManager manager;

        /**
         * Instantiates a new cached input stream.
         *
         * @param in
         *            the in
         * @param bufferSize
         *            the buffer size
         *
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        CachedInputStream(final SimpleInputStream in, final int bufferSize) throws IOException {
            setSource(in.getSource());
            this.input = in;
            this.pipeInput = new PipedInputStream(bufferSize);
            this.pipeOutput = new PipedOutputStream(pipeInput);
            (this.manager = new CopyManager()).execute();
        }

        @Override
        String getRemoteHostName() {
            return input.getRemoteHostName();
        }

        @Override
        ObservedFailure observedFailure() {
            return firstFailure(super.observedFailure(), input.observedFailure());
        }

        /**
         * Available.
         *
         * @return the int
         *
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        @Override
        public int available() throws IOException {
            checkReadable(closed.get());
            return pipeInput.available();
        }

        /**
         * Read.
         *
         * @return the int
         *
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        @Override
        public int read() throws IOException {
            checkReadable(closed.get());
            return readPipe(pipeInput, null, 0, 0);
        }

        /**
         * Read.
         *
         * @param b
         *            the b
         *
         * @return the int
         *
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        @Override
        public int read(final byte[] b) throws IOException {
            checkReadable(closed.get());
            return readPipe(pipeInput, b, 0, b.length);
        }

        /**
         * Read.
         *
         * @param b
         *            the b
         * @param off
         *            the off
         * @param len
         *            the len
         *
         * @return the int
         *
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        @Override
        public int read(final byte[] b, final int off, final int len) throws IOException {
            checkReadable(closed.get());
            return readPipe(pipeInput, b, off, len);
        }

        /**
         * Close.
         *
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        @Override
        public void close() throws IOException {
            final var failure = observedFailure();
            abort();
            if (failure != null)
                throw failure.error();
        }

        @Override
        void abort() {
            if (!closed.compareAndSet(false, true)) {
                return;
            }
            final var cancelling = cancel();
            StreamPlugThread.closeQuietly(pipeInput);
            StreamPlugThread.closeQuietly(pipeOutput);
            if (cancelling) {
                input.abort();
                manager.interrupt();
            }
        }

        /**
         * The Class CopyManager.
         */
        private final class CopyManager extends ConfigurableRunnable {

            /**
             * Configurable run.
             */
            @Override
            public void configurableRun() {
                var success = false;
                try {
                    final var buffer = new byte[StreamPlugThread.DEFAULT_BUFF_SIZE];
                    while (!closed.get()) {
                        final var count = input.read(buffer);
                        if (count < 0) {
                            input.close();
                            success = true;
                            break;
                        }
                        if (count == 0)
                            throw new IOException("Source stream made no progress");
                        produced(count);
                        pipeOutput.write(buffer, 0, count);
                    }
                } catch (final Throwable t) {
                    recordFailure(t);
                } finally {
                    if (!success)
                        input.abort();
                    producerDone();
                    StreamPlugThread.closeQuietly(pipeOutput);
                }
            }
        }
    }

    /**
     * The Class MultipleInputStream. This Class is used when the source is an index file (multiple files will be
     * retrieved).
     */
    private static final class MultipleInputStream extends SourceInputStream {
        /** The inputs. */
        private final ArrayBlockingQueue<SourceInputStream> inputs;

        /** The closed. */
        private final AtomicBoolean closed = new AtomicBoolean(false);
        private final AtomicReference<SourceInputStream> activeInput = new AtomicReference<>();
        private final java.util.Set<SourceInputStream> ownedInputs = ConcurrentHashMap.newKeySet();
        private volatile SourceInputStream failedInput;

        @FunctionalInterface
        private interface SourceOpener {
            SimpleInputStream open(String source, int index) throws Exception;
        }

        private final SourceOpener opener;

        @FunctionalInterface
        private interface SourceDeleter {
            void delete(String source) throws Exception;
        }

        private final SourceDeleter deleter;

        /** The host. */
        private final Host host;

        /** The dataFile. */
        private final DataFile dataFile; //

        /** The list of data files to retrieve. */
        private final List<String> fileNames;

        /** The pipe output. */
        private final PipedOutputStream pipeOutput;

        /** The aggregated input stream to read data from. */
        private final PipedInputStream pipeInput;

        /** The nick name. */
        private final String nickName;

        /**
         * The thread which read from the various input streams and populate the main input stream.
         */
        private final TransferManager manager;

        /** The thread which create the list of input streams. */
        private final ConnectionsPool pool;

        /** The _retry count. */
        private final int retryCount;

        /** The _retry frequency. */
        private final int retryFrequency;

        /** The _use cache. */
        private final boolean useCache;

        /** The _cache size. */
        private final int cacheSize;

        /** The _cache size. */
        private final int total;

        /**
         * Instantiates a new multiple input stream.
         *
         * @param host
         *            the host
         * @param fileNames
         *            the file names
         * @param posn
         *            the posn
         * @param dataFile
         *            the data file
         *
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        MultipleInputStream(final Host host, final List<String> fileNames, final long posn, final DataFile dataFile)
                throws IOException {
            super(2);
            final var options = HOST_ECTRANS.getECtransSetup(host.getData())
                    .getOptions(ECtransOptions.HOST_ECTRANS_MULTIPLE_INPUT_STREAM);
            this.retryCount = options.get("retryCount", 1);
            this.retryFrequency = options.get("retryFrequency", 1000);
            this.useCache = options.get("useCache", false);
            this.cacheSize = options.get("cacheSize", 10 * StreamPlugThread.DEFAULT_BUFF_SIZE);
            this.inputs = new ArrayBlockingQueue<>(options.get("queueSize", 3), true);
            this.dataFile = dataFile;
            this.pipeOutput = new PipedOutputStream();
            this.pipeInput = new PipedInputStream(pipeOutput, StreamPlugThread.DEFAULT_BUFF_SIZE);
            this.host = host;
            this.fileNames = fileNames;
            this.nickName = host.getNickname();
            this.total = fileNames.size();
            this.deleter = source -> MOVER.del(host, source);
            this.opener = (source, index) -> {
                final var pout = new PipedOutputStream();
                final var pin = new PipedInputStream(pout, StreamPlugThread.DEFAULT_BUFF_SIZE);
                try {
                    return new SimpleInputStream(MOVER.get(pout, host, source, 0,
                            index == fileNames.size() ? dataFile : null, dataFile.getRetrievalWeatherContext()), pin,
                            host, source);
                } catch (final Exception failure) {
                    StreamPlugThread.closeQuietly(pin);
                    StreamPlugThread.closeQuietly(pout);
                    throw failure;
                }
            };
            this.pool = new ConnectionsPool();
            this.manager = new TransferManager();
            try {
                pool.execute();
                manager.execute();
                if (posn > 0 && skip(posn) != posn)
                    throw new IOException("Could not skip " + posn + " source bytes");
            } catch (final Throwable failure) {
                abort();
                throw failure instanceof final IOException io ? io : new IOException(failure);
            }
        }

        /**
         * The Class ConnectionsPool. The purpose of this Thread is to populate the inputs queue with all the input
         * streams required to retrieve the chunks of the file.
         */
        private final class ConnectionsPool extends ConfigurableRunnable {

            /**
             * Configurable run.
             */
            @Override
            public void configurableRun() {
                var success = false;
                var index = 0;
                try {
                    // Let's go through each file in the index file and create
                    // the input stream for the retrieval!
                    for (final String source : fileNames) {
                        // New file!
                        SimpleInputStream in;
                        var start = System.currentTimeMillis();
                        var retry = 0;
                        index++;
                        while (true) {
                            // Let's check if the TransferManager did not set an
                            // error?
                            if (exception != null) {
                                _log.warn("TransferManager failed", exception);
                                return;
                            }
                            // If we are closed then let's end the Thread!
                            if (closed.get()) {
                                _log.warn("ConnectionsPool ends (stream is closed)");
                                return;
                            }
                            // Now we try to create the simple input stream!
                            _log.info("Create stream for file {} {} on {}", index, source, nickName);
                            try {
                                in = opener.open(source, index);
                                ownedInputs.add(in);
                                break;
                            } catch (final Throwable t) {
                                if (closed.get() || retry++ >= retryCount) {
                                    // We have done all the retry requested
                                    // without success!
                                    _log.warn("Every retry failed");
                                    throw t;
                                }
                                // Let's wait for some time and then retry!
                                _log.warn("Retry in {}", Format.formatDuration(retryFrequency), t);
                                Thread.sleep(retryFrequency);
                            }
                        }
                        if (_log.isInfoEnabled())
                            _log.info("Add {}stream for file {} {} on {} to the queue (wait: {})",
                                    (useCache ? "cached " : ""), index, source, nickName,
                                    Format.formatDuration(start, System.currentTimeMillis()));
                        // Push it into the queue!
                        start = System.currentTimeMillis();
                        SourceInputStream queued = in;
                        try {
                            if (useCache) {
                                queued = new CachedInputStream(in, cacheSize);
                                ownedInputs.add(queued);
                                ownedInputs.remove(in);
                            }
                            inputs.put(queued);
                            if (closed.get() && inputs.remove(queued)) {
                                rememberFailure(queued.observedFailure());
                                queued.abort();
                                rememberFailure(queued.observedFailure());
                                ownedInputs.remove(queued);
                            }
                        } catch (final Throwable failure) {
                            rememberFailure(queued.observedFailure());
                            queued.abort();
                            rememberFailure(queued.observedFailure());
                            ownedInputs.remove(queued);
                            throw failure;
                        }
                        if (_log.isDebugEnabled())
                            _log.debug("Queued (wait: {}, size: {})",
                                    Format.formatDuration(start, System.currentTimeMillis()), inputs.size());
                    }
                    // We have opened all the streams available!
                    success = true;
                } catch (final Throwable t) {
                    _log.warn("Could not create all input streams using {}", nickName, t);
                    recordFailure(t);
                    abort();
                } finally {
                    producerDone();
                    if (success) {
                        _log.info("{} input stream(s) created using {}", index, nickName);
                    } else {
                        _log.warn("Only {}/{} input stream(s) created using {}", index, total, nickName);
                    }
                }
            }
        }

        /**
         * The Class TransferManager. The purpose of this Thread is to process all the input streams created by the
         * connections pool Thread.
         */
        private final class TransferManager extends ConfigurableRunnable {

            /**
             * Configurable run.
             */
            @Override
            public void configurableRun() {
                var success = false;
                var count = 0;
                var length = 0L;
                try {
                    final var start = System.currentTimeMillis();
                    final var buffer = new byte[StreamPlugThread.DEFAULT_BUFF_SIZE];
                    // Let's go through each input stream to retrieve the full
                    // content of the target file!
                    for (var index = 1; index <= total; index += 1) {
                        // Let's check if the ConnectionsPool did not set an
                        // error?
                        if (exception != null) {
                            _log.debug("ConnectionsPool failed", exception);
                            return;
                        }
                        // If we are closed then let's end the Thread!
                        if (closed.get()) {
                            _log.warn("TransferManager ends (stream is closed)");
                            return;
                        }
                        // Let's take a new stream from the queue!
                        final var taketime = System.currentTimeMillis();
                        final var in = inputs.take();
                        activeInput.set(in);
                        if (closed.get()) {
                            rememberFailure(in.observedFailure());
                            in.abort();
                            rememberFailure(in.observedFailure());
                            ownedInputs.remove(in);
                            return;
                        }
                        if (_log.isInfoEnabled())
                            _log.info("Retrieve file {} {} from {} (wait: {})", index, in.getSource(), nickName,
                                    Format.formatDuration(taketime, System.currentTimeMillis()));
                        var completed = false;
                        try {
                            // Now we read all the data from this file!
                            int read;
                            while ((read = in.read(buffer)) >= 0) {
                                if (read == 0)
                                    throw new IOException("Source stream made no progress");
                                produced(read);
                                pipeOutput.write(buffer, 0, read);
                                length += read;
                            }
                            in.close();
                            completed = true;
                            count++;
                        } finally {
                            if (!completed) {
                                failedInput = in;
                                rememberFailure(in.observedFailure());
                                // Either the copy or the close have failed, but
                                // by using the quiet close we make sure that we
                                // keep the initial exception!
                                in.abort();
                                rememberFailure(in.observedFailure());
                            }
                            activeInput.compareAndSet(in, null);
                            ownedInputs.remove(in);
                        }
                        if (_log.isInfoEnabled())
                            _log.info("File {} {} retrieved from {} in {}", index, in.getSource(), nickName,
                                    Format.formatDuration(start, System.currentTimeMillis()));
                    }
                    // Release readers before best-effort deletion; full-object consumers still await producerDone.
                    StreamPlugThread.closeQuietly(pipeOutput);
                    success = true;
                    if (dataFile.getDeleteOriginal()) {
                        for (final String source : fileNames) {
                            if (closed.get())
                                break;
                            try {
                                deleter.delete(source);
                            } catch (final Throwable failure) {
                                if (failure instanceof InterruptedException)
                                    Thread.currentThread().interrupt();
                                _log.warn("Could not delete file {} from {}", source, nickName, failure);
                            }
                        }
                    }
                } catch (final Throwable t) {
                    _log.warn("Could not read all files using {}", nickName, t);
                    recordFailure(t);
                } finally {
                    if (success) {
                        _log.info("{} file(s) retrieved from {} ({} bytes)", total, nickName, length);
                    } else {
                        _log.warn("Only {}/{} file(s) retrieved from {} ({} bytes)", count, total, nickName, length);
                        abort();
                    }
                    producerDone();
                    StreamPlugThread.closeQuietly(pipeOutput);
                }
            }
        }

        @Override
        ObservedFailure observedFailure() {
            var failure = super.observedFailure();
            for (final var owned : ownedInputs)
                failure = firstFailure(failure, owned.observedFailure());
            final var active = activeInput.get();
            if (active != null)
                failure = firstFailure(failure, active.observedFailure());
            final var failed = failedInput;
            return failed == null ? failure : firstFailure(failure, failed.observedFailure());
        }

        /**
         * Available.
         *
         * @return the int
         *
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        @Override
        public int available() throws IOException {
            checkReadable(closed.get());
            return pipeInput.available();
        }

        /**
         * Read.
         *
         * @return the int
         *
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        @Override
        public int read() throws IOException {
            checkReadable(closed.get());
            return readPipe(pipeInput, null, 0, 0);
        }

        /**
         * Read.
         *
         * @param b
         *            the b
         *
         * @return the int
         *
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        @Override
        public int read(final byte[] b) throws IOException {
            checkReadable(closed.get());
            return readPipe(pipeInput, b, 0, b.length);
        }

        /**
         * Read.
         *
         * @param b
         *            the b
         * @param off
         *            the off
         * @param len
         *            the len
         *
         * @return the int
         *
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        @Override
        public int read(final byte[] b, final int off, final int len) throws IOException {
            checkReadable(closed.get());
            return readPipe(pipeInput, b, off, len);
        }

        /**
         * Close.
         *
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        @Override
        public void close() throws IOException {
            final var failure = observedFailure();
            abort();
            if (failure != null)
                throw failure.error();
        }

        @Override
        void abort() {
            if (!closed.compareAndSet(false, true)) {
                return;
            }
            final var cancelling = cancel();
            StreamPlugThread.closeQuietly(pipeOutput);
            StreamPlugThread.closeQuietly(pipeInput);
            if (cancelling) {
                pool.interrupt();
                manager.interrupt();
                for (final var owned : ownedInputs) {
                    rememberFailure(owned.observedFailure());
                    owned.abort();
                    rememberFailure(owned.observedFailure());
                }
                SourceInputStream queued;
                while ((queued = inputs.poll()) != null) {
                    rememberFailure(queued.observedFailure());
                    queued.abort();
                    rememberFailure(queued.observedFailure());
                    ownedInputs.remove(queued);
                }
            }
        }
    }
}
