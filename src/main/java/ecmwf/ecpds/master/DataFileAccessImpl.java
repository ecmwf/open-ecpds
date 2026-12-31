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

package ecmwf.ecpds.master;

/**
 * ECMWF Product Data Store (OpenECPDS) Project
 *
 * @author Laurent Gougeon - syi@ecmwf.int, ECMWF.
 * @version 6.7.7
 * @since 2024-07-01
 */

import static ecmwf.common.ectrans.ECtransGroups.Module.DESTINATION_INCOMING;
import static ecmwf.ecpds.master.OperationalEvents.field;
import static ecmwf.common.text.Util.isNotEmpty;
import static ecmwf.common.ectrans.ECtransGroups.Module.DESTINATION_SCHEDULER;
import static ecmwf.common.ectrans.ECtransGroups.Module.USER_PORTAL;
import static ecmwf.common.ectrans.ECtransOptions.DESTINATION_INCOMING_DOWNLOAD_PERIOD;
import static ecmwf.common.ectrans.ECtransOptions.DESTINATION_INCOMING_MAX_BYTES_PER_SEC_FOR_INPUT;
import static ecmwf.common.ectrans.ECtransOptions.DESTINATION_INCOMING_MAX_BYTES_PER_SEC_FOR_OUTPUT;
import static ecmwf.common.ectrans.ECtransOptions.DESTINATION_INCOMING_MAX_DOWNLOAD_BYTES;
import static ecmwf.common.ectrans.ECtransOptions.DESTINATION_INCOMING_STANDBY;
import static ecmwf.common.ectrans.ECtransOptions.DESTINATION_INCOMING_TMP_PATTERN;
import static ecmwf.common.ectrans.ECtransOptions.DESTINATION_INCOMING_TMP_DETECT;
import static ecmwf.common.ectrans.ECtransOptions.DESTINATION_SCHEDULER_STANDBY;
import static ecmwf.common.ectrans.ECtransOptions.USER_PORTAL_RECORD_HISTORY;
import static ecmwf.common.ectrans.ECtransOptions.USER_PORTAL_RECORD_SPLUNK;

import static ecmwf.common.text.Util.nullToNone;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.rmi.RemoteException;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.StringTokenizer;
import java.util.concurrent.ConcurrentHashMap;

import javax.management.timer.Timer;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import ecmwf.common.callback.CallBackObject;
import ecmwf.common.database.DataBaseException;
import ecmwf.common.database.DataFile;
import ecmwf.common.database.DataFileVersion;
import ecmwf.common.database.DataTransfer;
import ecmwf.common.database.Destination;
import ecmwf.common.database.ECpdsBase;
import ecmwf.common.database.GribSnapshotStore;
import ecmwf.ecpds.mover.MoverInterface;
import ecmwf.common.database.IncomingHistory;
import ecmwf.common.database.IncomingUser;
import ecmwf.common.database.PortalTraffic;
import ecmwf.common.ectrans.ECtransSetup;
import ecmwf.common.rmi.SocketConfig;
import ecmwf.common.technical.CloseableIterator;
import ecmwf.common.technical.Cnf;
import ecmwf.common.technical.ProxyEvent;
import ecmwf.common.technical.ProxySocket;
import ecmwf.common.technical.ByteSize;
import ecmwf.common.text.Format;
import ecmwf.common.ecaccess.FileListElement;
import ecmwf.common.ecaccess.UserSession.DownloadRange;
import ecmwf.common.telemetry.TransferTracing;
import ecmwf.ecpds.master.plugin.ecpds.ECpdsClient;
import ecmwf.ecpds.master.transfer.AliasesParser;
import ecmwf.ecpds.master.transfer.DestinationOption;
import ecmwf.ecpds.master.transfer.StatusFactory;
import ecmwf.ecpds.master.transfer.TransferScheduler;
import ecmwf.ecpds.master.transfer.TransferServerProvider.TransferServerException;

/**
 * The Class DataFileAccessImpl.
 */
final class DataFileAccessImpl extends CallBackObject implements DataAccessInterface {
    /** The Constant serialVersionUID. */
    private static final long serialVersionUID = 2481520751862793055L;

    /** The Constant _log. */
    private static final transient Logger _log = LogManager.getLogger(DataFileAccessImpl.class);

    /** Operational event outputs. */
    private static final OperationalEvents _operationalEvents = OperationalEvents.getInstance();

    /** The Constant ECPDS_MKDIR_FILE. */
    private static final transient String ECPDS_MKDIR_FILE = "/.ecpds_mkdir";

    /**
     * In-memory buffer for portal traffic, flushed every minute by PortalTrafficScheduler. Key: "user|YYYY-MM-DDTHH:mm"
     */
    static final ConcurrentHashMap<String, PortalTraffic> PORTAL_TRAFFIC_BUFFER = new ConcurrentHashMap<>();

    /** The master. */
    private final transient MasterServer master;

    @Override
    public GribSnapshotStore.Generation getGribSnapshot(final String id) throws IOException, MasterException {
        if (id == null || !id.matches("[0-9a-f]{32}")) {
            return null;
        }
        final var generation = new GribSnapshotStore(master.getECpdsBase()).get(id, System.currentTimeMillis());
        if (generation != null) {
            final var destination = getDestination(generation.owner().destination());
            checkDownloadQuota(destination.getName(), DESTINATION_INCOMING.getECtransSetup(destination.getData()));
        }
        return generation;
    }

    @Override
    public String getLatestGribSnapshot(final String destination, final long transfer, final long file,
            final int instance) throws IOException {
        return new GribSnapshotStore(master.getECpdsBase()).latest(
                new GribSnapshotStore.Owner(destination, transfer, file, instance, 0), System.currentTimeMillis());
    }

    @Override
    public List<GribSnapshotStore.Generation> getLatestGribSnapshots(final List<Long> transfers)
            throws IOException, MasterException {
        final var generations = new GribSnapshotStore(master.getECpdsBase()).latestBatch(transfers,
                System.currentTimeMillis());
        final var allowed = new java.util.HashSet<String>();
        final var denied = new java.util.HashSet<String>();
        final var result = new ArrayList<GribSnapshotStore.Generation>();
        for (final var generation : generations) {
            final var name = generation.owner().destination();
            if (!allowed.contains(name) && !denied.contains(name)) {
                try {
                    final var destination = getDestination(name);
                    checkDownloadQuota(destination.getName(),
                            DESTINATION_INCOMING.getECtransSetup(destination.getData()));
                    allowed.add(name);
                } catch (final MasterException e) {
                    denied.add(name);
                }
            }
            if (allowed.contains(name)) {
                result.add(generation);
            }
        }
        return result;
    }

    @Override
    public ProxySocket openGribSnapshot(final String id, final boolean index, final long offset, final long length)
            throws IOException, MasterException {
        final var generation = getGribSnapshot(id);
        if (generation == null || offset < 0 || length < 0) {
            throw new IOException("GRIB snapshot not available");
        }
        final long size = index ? generation.indexSize() : generation.sourceSize();
        if (size < 0 || offset > size || length > size - offset) {
            throw new IOException("Invalid GRIB snapshot range");
        }
        final var mover = master.getDataMoverInterface(generation.mover());
        if (mover == null) {
            throw new IOException("GRIB snapshot storage mover unavailable");
        }
        final var proxy = mover.openGribSnapshot(generation.artifact(), index, offset, length);
        if (proxy == null) {
            throw new IOException("GRIB snapshot storage mover returned no stream");
        }
        proxy.addObject(MoverInterface.class.getName(), generation.mover());
        return proxy;
    }

    @Override
    public long getGribSnapshotRate(final String name) throws MasterException {
        final var destination = getDestination(name);
        return DESTINATION_INCOMING.getECtransSetup(destination.getData())
                .getOptionalByteSize(DESTINATION_INCOMING_MAX_BYTES_PER_SEC_FOR_INPUT).map(ByteSize::size).orElse(0L);
    }

    @Override
    public void recordGribSnapshotDownload(final String id, final ProxySocket proxy, final boolean success)
            throws MasterException, IOException {
        final var generation = (GribSnapshotStore.Generation) proxy
                .getObject(GribSnapshotStore.Generation.class.getName());
        if (generation == null || !generation.id().equals(id)) {
            throw new MasterException("Invalid GRIB snapshot download event");
        }
        final var transfer = master.getDataTransfer(generation.owner().transfer());
        final boolean matchingTransfer = transfer != null && !transfer.getDeleted()
                && transfer.getDataFileId() == generation.owner().file()
                && generation.owner().destination().equals(transfer.getDestinationName())
                && generation.target().equals(transfer.getTarget()) && transfer.getTimeBase() != null
                && transfer.getTimeBase().getTime() == generation.timeBase();
        if (matchingTransfer) {
            proxy.addObject(DataTransfer.class.getName(), transfer);
        }
        check(proxy, success);
        if (!matchingTransfer) {
            final var event = (ProxyEvent) proxy.getObject(ProxyEvent.class.getName());
            if (event != null && (success || event.getSent() > 0)) {
                MasterServer.recordDestinationBytes(generation.owner().destination(), false, event.getSent());
            }
        }
    }

    /**
     * Instantiates a new data file access impl.
     *
     * @param master
     *            the master
     *
     * @throws RemoteException
     *             the remote exception
     */
    DataFileAccessImpl(final MasterServer master) throws RemoteException {
        this.master = master;
    }

    /**
     * Make sure the file is available?
     *
     * @param currentTransfer
     *            the current transfer
     *
     * @return true, if successful
     */
    private static boolean isAvailable(final DataTransfer currentTransfer) {
        final var file = currentTransfer.getDataFile();
        return file.getDownloaded() && !currentTransfer.getDeleted() && !file.getDeleted()
                && !StatusFactory.INIT.equals(currentTransfer.getStatusCode());
    }

    /**
     * Gets the Destination object.
     *
     * @param destinationName
     *            the destination name
     *
     * @return destination, if successful
     *
     * @throws MasterException
     *             the master exception
     */
    private Destination getDestination(final String destinationName) throws MasterException {
        final var destination = master.getDestination(destinationName);
        if (destination == null) {
            throw new MasterException("Destination + " + destinationName + " does not exists");
        }
        return destination;
    }

    /**
     * Gets the data transfers.
     *
     * @param destinationName
     *            the destination name
     * @param target
     *            the target
     * @param specifiedTime
     *            the specified time
     * @param sort
     *            the sort
     * @param order
     *            the order
     *
     * @return the collection
     *
     * @throws MasterException
     *             the master exception
     */
    private CloseableIterator<DataTransfer> getDataTransfers(final String destinationName, final String target,
            final long specifiedTime, final int sort, final int order) throws MasterException {
        final var from = new Date(specifiedTime);
        final var to = new Date(specifiedTime + Timer.ONE_DAY);
        final var base = master.getDataBase(ECpdsBase.class);
        try {
            return base.getDataTransfersByDestinationAndTargetOnDateIterator2(destinationName, target, from, to, sort,
                    order);
        } catch (IOException | SQLException e) {
            _log.warn(e);
            throw new MasterException("DataBase error");
        }
    }

    /**
     * Gets the data transfers.
     *
     * @param destinationName
     *            the destination name
     * @param target
     *            the target
     * @param sort
     *            the sort
     * @param order
     *            the order
     *
     * @return the iterator
     *
     * @throws MasterException
     *             the master exception
     */
    private CloseableIterator<DataTransfer> getDataTransfers(final String destinationName, final String target,
            final int sort, final int order) throws MasterException {
        return getDataTransfers(destinationName, target, sort, order, null);
    }

    /**
     * Gets the data transfers, optionally leaving out those in a sub-directory.
     *
     * @param destinationName
     *            the destination name
     * @param target
     *            the target
     * @param sort
     *            the sort
     * @param order
     *            the order
     * @param deep
     *            when not null, the LIKE pattern of the targets in a sub-directory, which are left out
     *
     * @return the iterator
     *
     * @throws MasterException
     *             the master exception
     */
    private CloseableIterator<DataTransfer> getDataTransfers(final String destinationName, final String target,
            final int sort, final int order, final String deep) throws MasterException {
        final var base = master.getDataBase(ECpdsBase.class);
        try {
            return base.getDataTransfersByDestinationAndTargetIterator2(destinationName,
                    "%".equals(target) ? "" : target, true, sort, order, deep);
        } catch (IOException | SQLException e) {
            _log.warn(e);
            throw new MasterException("DataBase error");
        }
    }

    /**
     * Gets the data transfer.
     *
     * @param destination
     *            the destination
     * @param source
     *            the source
     *
     * @return the data transfer
     *
     * @throws MasterException
     *             the master exception
     */
    private DataTransfer getDataTransfer(final Destination destination, final String source) throws MasterException {
        if (source.startsWith("DataTransferId=")) {
            // The DataTransfer id is provided directly for better performance!
            return checkDestination(destination, getDataTransfer(source.substring(15)));
        }
        final var tokenizer = new StringTokenizer(source, "/");
        if (destination.getGroupByDate()) {
            // The files are grouped in directories named by date!
            if (tokenizer.countTokens() == 2) {
                // The first token is supposed to be the date!
                final var date = tokenizer.nextToken();
                // Is it a valid date (check against the date format)?
                final var specifiedTime = DestinationOption.parseDate(destination, date);
                if (specifiedTime == -1) {
                    // The date was not recognized!
                    throw new MasterException("Invalid date: " + date);
                }
                // The next token is supposed to be the name of the data
                // file! sort=DAT_SCHEDULED_TIME & order=DESC
                try (var transfers = getDataTransfers(destination.getName(), tokenizer.nextToken(), specifiedTime, 3,
                        2)) {
                    if (transfers.hasNext()) {
                        try {
                            return checkDestination(destination,
                                    master.getDataBase(ECpdsBase.class).getDataTransfer(transfers.next().getId()));
                        } catch (final DataBaseException e) {
                            _log.warn(e);
                            throw new MasterException("DataBase error");
                        }
                    }
                }
                // File not found!
            } else if (tokenizer.countTokens() == 1) {
                // This is supposed to be the DataTransfer id!
                return checkDestination(destination, getDataTransfer(source));
            } else {
                // This is not a valid path!
                throw new MasterException("Invalid path: " + source);
            }
        } else // The files are grouped by names and sub-directories as defined in
        // the path of the source!
        if (!source.endsWith("/")) {
            try (var transfers = getDataTransfers(destination.getName(), source, -1, -1)) {
                if (transfers.hasNext()) {
                    try {
                        return checkDestination(destination,
                                master.getDataBase(ECpdsBase.class).getDataTransfer(transfers.next().getId()));
                    } catch (final DataBaseException e) {
                        _log.warn(e);
                        throw new MasterException("DataBase error");
                    }
                }
            }
        }
        // We couldn't find the file!
        throw new MasterException("File not found: " + source);
    }

    private static DataTransfer checkDestination(final Destination destination, final DataTransfer transfer)
            throws MasterException {
        if (transfer == null || !destination.getName().equals(transfer.getDestinationName())) {
            throw new MasterException("DataTransfer not found in destination: " + destination.getName());
        }
        return transfer;
    }

    /**
     * Gets the data transfer.
     *
     * @param dataTransferId
     *            the data transfer id
     *
     * @return the data transfer
     *
     * @throws MasterException
     *             the master exception
     */
    private DataTransfer getDataTransfer(final String dataTransferId) throws MasterException {
        final long id;
        try {
            id = Long.parseLong(dataTransferId);
        } catch (final NumberFormatException e) {
            throw new MasterException("Invalid id supplied for DataTransfer: " + dataTransferId);
        }
        final var transfer = master.getDataTransfer(id);
        if (transfer == null) {
            throw new MasterException("DataTransfer not found: " + id);
        }
        if (!isAvailable(transfer)) {
            throw new MasterException("DataTransfer not available: " + id);
        }
        return transfer;
    }

    /**
     * Gets the file last modified.
     *
     * @param destinationName
     *            the destination name
     * @param source
     *            the source
     *
     * @return the file last modified
     *
     * @throws MasterException
     *             the master exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public long getFileLastModified(final String destinationName, final String source)
            throws MasterException, IOException {
        final var monitor = new MonitorCall("getFileLastModified(" + destinationName + "," + source + ")");
        return monitor.done(
                getDataTransfer(getDestination(destinationName), source).getDataFile().getArrivedTime().getTime());
    }

    /**
     * Size.
     *
     * @param destinationName
     *            the destination name
     * @param source
     *            the source
     *
     * @return the long
     *
     * @throws MasterException
     *             the master exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public long size(final String destinationName, final String source) throws MasterException, IOException {
        final var monitor = new MonitorCall("size(" + destinationName + "," + source + ")");
        return monitor.done(getDataTransfer(getDestination(destinationName), source).getSize());
    }

    /**
     * Gets the proxy socket input.
     *
     * @param destinationName
     *            the destination name
     * @param source
     *            the source
     * @param offset
     *            the offset
     *
     * @return the proxy socket input
     *
     * @throws MasterException
     *             the master exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public ProxySocket getProxySocketInput(final String destinationName, final String source, final long offset)
            throws MasterException, IOException {
        return getProxySocketInput(destinationName, source, offset, -1);
    }

    /**
     * Gets the proxy socket input.
     *
     * @param destinationName
     *            the destination name
     * @param source
     *            the source
     * @param offset
     *            the offset
     * @param length
     *            the length
     *
     * @return the proxy socket input
     *
     * @throws MasterException
     *             the master exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public ProxySocket getProxySocketInput(final String destinationName, final String source, final long offset,
            final long length) throws MasterException, IOException {
        return openProxySocketInput(destinationName, source, offset, length, false);
    }

    @Override
    public ProxySocket getStoredProxySocketInput(final String destinationName, final String source, final long offset,
            final long length) throws MasterException, IOException {
        return openProxySocketInput(destinationName, source, offset, length, true);
    }

    @Override
    public List<ProxySocket> getDownloadProxies(final String destinationName, final String transferId,
            final String etag, final List<DownloadRange> ranges, final boolean storedOnly) throws MasterException {
        final var destination = getDestination(destinationName);
        final var transfer = (DataTransfer) checkDestination(destination, getDataTransfer(transferId)).clone();
        final var file = (DataFile) transfer.getDataFile().clone();
        if (!DataFileVersion.etag(file).equals(etag)) {
            throw new MasterException("File version changed while opening the stream");
        }

        transfer.setDataFile(file);
        final var setup = DESTINATION_INCOMING.getECtransSetup(destination.getData());
        checkDownloadQuota(destinationName, setup);
        final var rate = setup.getOptionalByteSize(DESTINATION_INCOMING_MAX_BYTES_PER_SEC_FOR_INPUT);
        try {
            final var proxies = TransferScheduler.get(transfer, ranges, !storedOnly);
            rate.ifPresent(limit -> proxies.forEach(proxy -> proxy.setMaxBytesPerSec(limit.size())));
            return proxies;
        } catch (final DataBaseException e) {
            _log.warn(transferId, e);
            throw new MasterException("DataBase error");
        } catch (final TransferServerException e) {
            _log.warn(transferId, e);
            throw new MasterException("Master error");
        }
    }

    @Override
    public void cancelDownloadProxies(final List<ProxySocket> proxies) {
        TransferScheduler.cancelDownloads(proxies);
    }

    private ProxySocket openProxySocketInput(final String destinationName, final String source, final long offset,
            final long length, final boolean storedOnly) throws MasterException, IOException {
        final var monitor = new MonitorCall(
                "getProxySocketInput(" + destinationName + "," + source + "," + offset + "," + length + ")");
        final var destination = getDestination(destinationName);
        final var original = getDataTransfer(destination, source);
        final var transfer = original == null ? null : (DataTransfer) original.clone();
        if (transfer == null) {
            throw new MasterException("DataTransfer not found");
        }
        transfer.setDataFile((DataFile) transfer.getDataFile().clone());
        try {
            final var proxy = TransferScheduler.get(transfer, offset, length, !storedOnly);
            final var setup = DESTINATION_INCOMING.getECtransSetup(destination.getData());
            proxy.addObject(DataTransfer.class.getName(), transfer);
            setup.getOptionalByteSize(DESTINATION_INCOMING_MAX_BYTES_PER_SEC_FOR_INPUT)
                    .ifPresent(maxBytesPerSec -> proxy.setMaxBytesPerSec(maxBytesPerSec.size()));
            checkDownloadQuota(destinationName, setup);
            return monitor.done(proxy);
        } catch (final DataBaseException e) {
            _log.warn(source, e);
            throw new MasterException("DataBase error");
        } catch (final TransferServerException e) {
            _log.warn(source, e);
            throw new MasterException("Master error");
        } catch (final MasterException e) {
            _log.warn(source, e);
            throw e;
        }
    }

    private static void checkDownloadQuota(final String destinationName, final ECtransSetup setup)
            throws MasterException {
        final var maxDownloadBytes = setup.getByteSize(DESTINATION_INCOMING_MAX_DOWNLOAD_BYTES).size();
        final var downloadPeriodMs = setup.getOptionalDuration(DESTINATION_INCOMING_DOWNLOAD_PERIOD)
                .map(Duration::toMillis).orElse(0L);
        if (maxDownloadBytes > 0 && downloadPeriodMs > 0) {
            final var used = MasterServer._sumDestinationBytes(destinationName, false, downloadPeriodMs);
            if (used >= maxDownloadBytes) {
                throw new MasterException("Download quota exceeded for destination " + destinationName + " ("
                        + ByteSize.of(used).toApproximateSize() + " of "
                        + ByteSize.of(maxDownloadBytes).toApproximateSize() + " in the last "
                        + Format.formatDuration(downloadPeriodMs) + ")");
            }
        }
    }

    /**
     * Gets the proxy socket output.
     *
     * @param caller
     *            the caller
     * @param destinationName
     *            the destination name
     * @param target
     *            the target
     * @param offset
     *            the offset
     * @param umask
     *            the umask
     *
     * @return the proxy socket output
     *
     * @throws MasterException
     *             the master exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public ProxySocket getProxySocketOutput(final String caller, final String destinationName, String target,
            final long offset, final int umask) throws MasterException, IOException {
        final var monitor = new MonitorCall("getProxySocketOutput(" + caller + "," + destinationName + "," + target
                + "," + offset + "," + umask + ")");
        if (offset != 0) {
            throw new MasterException("Offset not supported");
        }
        final var destination = getDestination(destinationName);
        final var ticket = master.getTicketRepository()
                .add(UploadTicketFactory.create(caller, destination, target, offset, System.currentTimeMillis(),
                        (name, period) -> MasterServer._sumDestinationBytes(name, true, period)));
        final var socketConfig = new SocketConfig("ECpdsPlugin");
        final var proxy = new ProxySocket(ticket.getId(), socketConfig.getPublicAddress(), socketConfig.getPort(),
                true);
        final var setup = DESTINATION_INCOMING.getECtransSetup(destination.getData());
        proxy.addObject(MoverAccessTicket.class.getName(), Boolean.TRUE);
        setup.getOptionalByteSize(DESTINATION_INCOMING_MAX_BYTES_PER_SEC_FOR_OUTPUT)
                .ifPresent(maxBytesPerSec -> proxy.setMaxBytesPerSec(maxBytesPerSec.size()));
        return monitor.done(proxy);
    }

    @Override
    public DirectUploadPreflight preflightRestUpload(final String destinationName, final String target,
            final long offset) throws MasterException, IOException {
        if (!hasDirectUploadTransport()) {
            throw new IOException("Direct upload requires trusted callbacks or explicitly allowed plaintext callbacks");
        }
        final var result = UploadTicketFactory.normalize(getDestination(destinationName), target, offset,
                System.currentTimeMillis(), (name, period) -> MasterServer._sumDestinationBytes(name, true, period));
        final var socketConfig = new SocketConfig("ECpdsPlugin");
        return new DirectUploadPreflight(result.target(), result.timeFile(), result.timeBase(),
                Cnf.at("ECpdsPlugin", "port", Cnf.at("Ports", "ecpds", 6640)), socketConfig.getPublicAddress());
    }

    @Override
    public void recordRestUploadCompletion(final String user, final String destination, final long bytes,
            final long startTime, final long duration) throws IOException {
        if (!hasDirectUploadTransport()) {
            throw new IOException(
                    "Direct upload accounting requires trusted callbacks or explicitly allowed plaintext callbacks");
        }
        if (user == null || user.isBlank() || destination == null || destination.isBlank() || bytes < 0
                || startTime <= 0 || duration < 0) {
            throw new IOException("Invalid REST direct upload accounting");
        }
        recordPortalTraffic(user, true, bytes, startTime, duration);
        MasterServer.recordDestinationBytes(destination, true, bytes);
    }

    /**
     * Delete.
     *
     * @param destinationName
     *            the destination name
     * @param source
     *            the source
     * @param force
     *            the force
     *
     * @throws MasterException
     *             the master exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public void delete(final String destinationName, final String source, final boolean force)
            throws MasterException, IOException {
        delete(destinationName, source, force, null);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void delete(final String destinationName, final String source, final boolean force, final String byAndFrom)
            throws MasterException, IOException {
        final var monitor = new MonitorCall("delete(" + destinationName + "," + source + "," + force + ")");
        try {
            master.removeDataFileAndDataTransfers(
                    getDataTransfer(getDestination(destinationName), source).getDataFile(), null,
                    isNotEmpty(byAndFrom) ? byAndFrom : "from the incoming connection");
        } catch (final DataBaseException e) {
            throw new MasterException("DataBase error");
        }
        monitor.done();
    }

    /**
     * Mkdir.
     *
     * @param destinationName
     *            the destination name
     * @param path
     *            the path
     *
     * @throws MasterException
     *             the master exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public void mkdir(final String destinationName, final String path) throws MasterException, IOException {
        final var monitor = new MonitorCall("mkdir(" + destinationName + "," + path + ")");
        final var destination = getDestination(destinationName);
        // If it is group by date then we don't allow the creation of directories!
        if (destination.getGroupByDate()) {
            throw new MasterException("Permission denied");
        }
        // Let's make sure the directory does not already exists or there is no existing
        // file with this name?
        if (list(destinationName, path).length > 0) {
            throw new MasterException("Create directory operation failed");
        }
        _log.debug("Creating directory in Destination {}: {}", destinationName, path);
        // Let's create a mkdir file to register this new directory!
        final var currentTime = System.currentTimeMillis();
        ECpdsClient.put("From data portal", destination, path + ECPDS_MKDIR_FILE,
                new ByteArrayInputStream(("Directory created on: " + Format.formatTime(currentTime) + "\n").getBytes()),
                currentTime, currentTime);
        monitor.done();
    }

    /**
     * Rmdir.
     *
     * @param destinationName
     *            the destination name
     * @param path
     *            the path
     *
     * @throws MasterException
     *             the master exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public void rmdir(final String destinationName, final String path) throws MasterException, IOException {
        final var monitor = new MonitorCall("rmdir(" + destinationName + "," + path + ")");
        final var destination = getDestination(destinationName);
        // If it is group by date then we don't allow the deletion of directories to be
        // consistent with the directory creation!
        if (destination.getGroupByDate()) {
            throw new MasterException("Permission denied");
        }
        _log.debug("Deleting directory in Destination {}: {}", destinationName, path);
        // Let's remove the files/directories recursively from this directory!
        for (final FileListElement fle : list(destinationName, path)) {
            final var fullName = path + "/" + fle.getName();
            if (fle.isDirectory()) {
                rmdir(destinationName, fullName);
            } else {
                delete(destinationName, fullName, true);
            }
        }
        monitor.done();
    }

    /**
     * Gets the file list element.
     *
     * @param destination
     *            the destination
     * @param transfer
     *            the transfer
     * @param target
     *            the target
     *
     * @return the file list element
     */
    private static FileListElement getFileListElement(final Destination destination, final DataTransfer transfer,
            final String target) {
        final var element = new FileListElement();
        final var dataFile = transfer.getDataFile();
        if (dataFile != null) {
            final var file = (DataFile) dataFile.clone();
            element.setFileVersion(destination.getName(), transfer.getTarget(), file.getId(),
                    file.getFileInstance() == null ? 0 : file.getFileInstance(), DataFileVersion.etag(file));
            element.setSnapshotFileInstance(file.getFileInstance());
        }
        element.setComment(String.valueOf(transfer.getId()));
        element.setTransferTimeBase(transfer.getTimeBase() == null ? null : transfer.getTimeBase().getTime());
        element.setGroup(destination.getCountryIso());
        element.setName(target);
        final var time = transfer.getQueueTime();
        element.setTime((time != null ? time : transfer.getScheduledTime()).getTime());
        element.setSize(String.valueOf(transfer.getSize()));
        element.setUser(destination.getECUserName());
        element.setRight("-rw-r--r--");
        return element;
    }

    /**
     * List.
     *
     * @param destinationName
     *            the destination name
     * @param path
     *            the path
     *
     * @return the file list element[]
     *
     * @throws MasterException
     *             the master exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public FileListElement[] list(final String destinationName, final String path) throws MasterException, IOException {
        return list(destinationName, path, -1, -1);
    }

    /**
     * List.
     *
     * @param destinationName
     *            the destination name
     * @param path
     *            the path
     * @param sort
     *            the sort
     * @param order
     *            the order
     *
     * @return the file list element[]
     *
     * @throws MasterException
     *             the master exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public FileListElement[] list(final String destinationName, String path, final int sort, final int order)
            throws MasterException, IOException {
        final var monitor = new MonitorCall("list(" + destinationName + "," + path + ")");
        final var destination = getDestination(destinationName);
        final List<FileListElement> elements = new ArrayList<>();
        final Set<String> keys = new HashSet<>();
        final var base = master.getDataBase(ECpdsBase.class);
        if (destination.getGroupByDate()) {
            // The files are grouped in directories named by date!
            if (path == null || path.isEmpty()) {
                // This is the root directory of the Destination. Let's list the
                // dates with data available for download!
                final Long[] dates;
                try {
                    dates = base.getDatesByDestinationAndTargetOnDate(destinationName, order);
                } catch (final DataBaseException e) {
                    _log.warn(e);
                    throw new MasterException("DataBase error");
                }
                for (final Long date : dates) {
                    final var element = new FileListElement();
                    element.setComment(destination.getComment());
                    element.setGroup(destination.getCountryIso());
                    element.setName(DestinationOption.formatDate(destination, date));
                    element.setPath(element.getName());
                    element.setTime(date);
                    element.setUser(destination.getECUserName());
                    element.setRight("drwxr-x---");
                    element.setSize("2048");
                    elements.add(element);
                }
            } else {
                // This is a sub-directory of the Destination so let's get the
                // date!
                final var tokenizer = new StringTokenizer(path, "/");
                final var date = tokenizer.nextToken();
                final var specifiedTime = DestinationOption.parseDate(destination, date);
                if (specifiedTime == -1) {
                    throw new MasterException("Invalid date: " + date);
                }
                // We have at least one directory specified so let's check if
                // there are wild-cards or not?
                var target = tokenizer.hasMoreTokens() ? tokenizer.nextToken() : null;
                if (target != null) {
                    // Converting Unix wild-cards into SQL wild-cards!
                    target = Format.unix2sqlWildcards(target);
                }
                try (var transfers = getDataTransfers(destinationName, target, specifiedTime, sort, order)) {
                    while (transfers.hasNext()) {
                        final var currentTransfer = transfers.next();
                        final var name = new File(currentTransfer.getTarget()).getName();
                        if (!keys.contains(name)) {
                            final var element = getFileListElement(destination, currentTransfer, name);
                            element.setPath(date + "/" + name);
                            elements.add(element);
                            keys.add(name);
                        }
                    }
                } catch (final IllegalStateException e) {
                    // A database error while reading the rows must not return a truncated listing
                    _log.warn("List({}|{}) failed after {} entries", destinationName, path, elements.size(), e);
                    throw new MasterException("DataBase error");
                }
            }
        } else {
            // The files are grouped by names and sub-directories as defined in
            // the path of the source!
            if (path == null) {
                path = "";
            }
            final var level = new StringTokenizer(path, "/").countTokens();
            // The sub-directories are read with one request (instead of reading all the transfers below them) when
            // the path is a plain directory
            final var deep = isPlainDirectory(path) ? Format.unix2sqlWildcards(path) + (path.isEmpty() ? "%/%" : "/%/%")
                    : null;
            if (deep != null) {
                final var prefix = path.isEmpty() ? "%" : Format.unix2sqlWildcards(path) + "/%";
                final List<ECpdsBase.DirectoryEntry> directories;
                try {
                    directories = base.getDirectoriesByDestinationAndTarget(destinationName, prefix, deep,
                            path.isEmpty() ? 1 : path.length() + 2);
                } catch (final DataBaseException e) {
                    _log.warn(e);
                    throw new MasterException("DataBase error");
                }
                directories.sort(directoryComparator(sort, order));
                for (final var directory : directories) {
                    if (keys.add(directory.name())) {
                        final var element = new FileListElement();
                        element.setComment(destination.getComment());
                        element.setGroup(destination.getCountryIso());
                        element.setName(directory.name());
                        element.setPath(directory.name());
                        element.setTime(directory.time());
                        element.setUser(destination.getECUserName());
                        element.setRight("drwxr-x---");
                        element.setSize("2048");
                        elements.add(element);
                    }
                }
            }
            try (var transfers = getDataTransfers(destinationName, Format.unix2sqlWildcards(path) + "%", sort, order,
                    deep)) {
                while (transfers.hasNext()) {
                    final var currentTransfer = transfers.next();
                    var target = Format.normalizePath(currentTransfer.getTarget());
                    if (target.startsWith("/")) {
                        target = target.substring(1);
                    }
                    final var token = new StringTokenizer(target, "/");
                    if (token.countTokens() > level) {
                        // Let's remove the unused path!
                        for (var i = 0; i < level; i++) {
                            token.nextToken();
                        }
                        // Now we have the relative name!
                        var relative = token.nextToken("\0");
                        if (relative.startsWith("/")) {
                            relative = relative.substring(1);
                        }
                        final var index = relative.indexOf("/");
                        if (index == -1) {
                            // This file is in the current directory so let's
                            // add it to the list!
                            final var length = path.length();
                            if (length == 0 || length > 0 && target.startsWith(path + "/")) {
                                final var name = new File(relative).getName();
                                if (!keys.contains(name)) {
                                    final var element = getFileListElement(destination, currentTransfer, name);
                                    element.setPath(target);
                                    elements.add(element);
                                    keys.add(name);
                                }
                            }
                        } else {
                            // This file is in a sub-directory so let's add a
                            // new directory!
                            final var name = relative.substring(0, index);
                            if (!keys.contains(name)) {
                                // This directory does not exists yet!
                                final var element = new FileListElement();
                                element.setComment(destination.getComment());
                                element.setGroup(destination.getCountryIso());
                                element.setName(name);
                                element.setPath(name);
                                element.setTime(currentTransfer.getScheduledTime().getTime());
                                element.setUser(destination.getECUserName());
                                element.setRight("drwxr-x---");
                                element.setSize("2048");
                                elements.add(element);
                                keys.add(name);
                            }
                        }
                    } else if (Format.matches(path, target)) {
                        // This file is in the current directory so let's
                        // add it to the list!
                        final var name = new File(target).getName();
                        if (!keys.contains(name)) {
                            final var element = getFileListElement(destination, currentTransfer, name);
                            element.setPath(target);
                            elements.add(element);
                            keys.add(name);
                        }
                    }
                }
            } catch (final IllegalStateException e) {
                // A database error while reading the rows must not return a truncated listing
                _log.warn("List({}|{}) failed after {} entries", destinationName, path, elements.size(), e);
                throw new MasterException("DataBase error");
            }
        }
        final var size = elements.size();
        _log.debug("List({}|{}|{})", destinationName, path, size);
        return monitor.done(elements.toArray(new FileListElement[size]));
    }

    /**
     * Checks if a path can be listed by reading the sub-directories separately: it is empty (root) or is made of plain
     * names (no wild-cards, no '.' or '..', no empty names).
     *
     * @param path
     *            the path
     *
     * @return true, if it is a plain directory
     */
    private static boolean isPlainDirectory(final String path) {
        if (path.isEmpty()) {
            return true;
        }
        if (path.indexOf('*') != -1 || path.indexOf('?') != -1 || path.startsWith("/") || path.endsWith("/")) {
            return false;
        }
        try {
            return Format.normalizePath(path).equals("/" + path);
        } catch (final IOException e) {
            return false;
        }
    }

    /**
     * Gets the order of the sub-directories: by name or by most recent time when requested, the most recent transfer
     * first otherwise (like the files).
     *
     * @param sort
     *            the sort (2=name, 3=time)
     * @param order
     *            the order (2=descending)
     *
     * @return the comparator
     */
    private static Comparator<ECpdsBase.DirectoryEntry> directoryComparator(final int sort, final int order) {
        final Comparator<ECpdsBase.DirectoryEntry> comparator = switch (sort) {
        case 2 -> Comparator.comparing(ECpdsBase.DirectoryEntry::name);
        case 3 -> Comparator.comparingLong(ECpdsBase.DirectoryEntry::time);
        default -> Comparator.comparingLong(ECpdsBase.DirectoryEntry::id);
        };
        return sort == 2 || sort == 3 ? order == 2 ? comparator.reversed() : comparator : comparator.reversed();
    }

    /** The largest number of files returned by a search on the metadata. */
    private static final int SEARCH_MAX_RESULTS = Math.max(1,
            Math.min(10000, Cnf.at("DataFileAccess", "searchMaxResults", 1000)));

    /** The longest period covered by a search on the metadata, in days. */
    private static final int SEARCH_MAX_DAYS = Math.max(1,
            Math.min(366, Cnf.at("DataFileAccess", "searchMaxDays", 31)));

    /**
     * {@inheritDoc}
     *
     * Search the files of a destination by the metadata of the data files.
     */
    @Override
    public FileListElement[] search(final String destinationName, final String rules, final long fromTime,
            final long toTime, final int limit) throws MasterException, IOException {
        final var monitor = new MonitorCall("search(" + destinationName + ")");
        final var destination = getDestination(destinationName);
        if (rules == null || rules.isBlank() || rules.length() > 2048) {
            throw new MasterException("Invalid search rules");
        }
        if (fromTime < 0 || toTime <= fromTime) {
            throw new MasterException("The end of the period must be after its start");
        }
        if (toTime - fromTime > SEARCH_MAX_DAYS * Timer.ONE_DAY) {
            throw new MasterException("The period cannot be longer than " + SEARCH_MAX_DAYS + " days");
        }
        final var max = Math.max(1, Math.min(limit, SEARCH_MAX_RESULTS));
        final var base = master.getDataBase(ECpdsBase.class);
        final List<FileListElement> elements = new ArrayList<>();
        final Set<String> keys = new HashSet<>();
        try (var transfers = base.searchDataTransfersByMetadata(destinationName, rules, new Date(fromTime),
                new Date(toTime), max)) {
            while (transfers.hasNext()) {
                final var transfer = transfers.next();
                var target = Format.normalizePath(transfer.getTarget());
                if (target.startsWith("/")) {
                    target = target.substring(1);
                }
                final var name = new File(target).getName();
                final var path = destination.getGroupByDate() && transfer.getTimeBase() != null
                        ? DestinationOption.formatDate(destination, transfer.getTimeBase().getTime()) + "/" + name
                        : target;
                if (keys.add(path)) {
                    final var element = getFileListElement(destination, transfer, name);
                    element.setPath(path);
                    elements.add(element);
                }
            }
        } catch (final IllegalStateException | SQLException e) {
            _log.warn("Search({}) failed after {} entries", destinationName, elements.size(), e);
            throw new MasterException("DataBase error");
        } catch (final IOException e) {
            // The rules are not valid (the message tells which one)
            throw new MasterException(e.getMessage());
        }
        return monitor.done(elements.toArray(new FileListElement[0]));
    }

    /**
     * Find a filename. The files are grouped by names and sub-directories as defined in the path of the source (no
     * groupByDates).
     *
     * @param destination
     *            the destination
     * @param path
     *            the path
     * @param filename
     *            the filename
     *
     * @return the file list element
     *
     * @throws MasterException
     *             the master exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private FileListElement find(final Destination destination, final String path, final String filename)
            throws MasterException, IOException {
        final var currentTime = System.currentTimeMillis();
        final var currentPath = path == null ? "" : path;
        final var level = new StringTokenizer(currentPath, "/").countTokens();
        try (var transfers = getDataTransfers(destination.getName(), Format.unix2sqlWildcards(currentPath) + "%", -1,
                -1)) {
            while (transfers.hasNext()) {
                final var currentTransfer = transfers.next();
                var target = Format.normalizePath(currentTransfer.getTarget());
                if (target.startsWith("/")) {
                    target = target.substring(1);
                }
                final var token = new StringTokenizer(target, "/");
                if (token.countTokens() > level) {
                    // Let's remove the unused path!
                    for (var i = 0; i < level; i++) {
                        token.nextToken();
                    }
                    // Now we have the relative name!
                    var relative = token.nextToken("\0");
                    if (relative.startsWith("/")) {
                        relative = relative.substring(1);
                    }
                    final var index = relative.indexOf("/");
                    if (index == -1) {
                        // This file is in the current directory!
                        final var length = currentPath.length();
                        if (length == 0 || length > 0 && target.startsWith(currentPath + "/")) {
                            final var name = new File(relative).getName();
                            if (filename.equals(name)) {
                                return getFileListElement(destination, currentTransfer, name);
                            }
                        }
                    } else {
                        // This file is in a sub-directory!
                        final var name = relative.substring(0, index);
                        if (filename.equals(name)) {
                            final var element = new FileListElement();
                            element.setComment(destination.getComment());
                            element.setGroup(destination.getCountryIso());
                            element.setName(name);
                            element.setTime(currentTime);
                            element.setUser(destination.getECUserName());
                            element.setRight("drwxr-x---");
                            element.setSize("2048");
                            return element;
                        }
                    }
                } else if (Format.matches(currentPath, target)) {
                    // This file is in the current directory!
                    final var name = new File(target).getName();
                    if (filename.equals(name)) {
                        return getFileListElement(destination, currentTransfer, name);
                    }
                }
            }
        }
        return null;
    }

    /**
     * Gets the.
     *
     * @param destinationName
     *            the destination name
     * @param path
     *            the path
     *
     * @return the file list element
     *
     * @throws MasterException
     *             the master exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @SuppressWarnings("null")
    @Override
    public FileListElement get(final String destinationName, final String path) throws MasterException, IOException {
        final var monitor = new MonitorCall("get(" + destinationName + "," + path + ")");
        final var destination = getDestination(destinationName);
        final var size = path != null ? path.length() : 0;
        // The DataTransfer id is provided directly for better performance!
        if (size > 0 && path.startsWith("DataTransferId=")) {
            final var transfer = getDataTransfer(destination, path);
            return getFileListElement(destination, transfer, new File(transfer.getTarget()).getName());
        }
        final var currentTime = System.currentTimeMillis();
        FileListElement element = null;
        if (destination.getGroupByDate()) {
            // The files are grouped in directories named by date!
            if (size == 0) {
                // This is the root directory of the Destination!
                element = new FileListElement();
                element.setComment(destination.getComment());
                element.setGroup(destination.getCountryIso());
                element.setName(destination.getName());
                element.setTime(currentTime);
                element.setUser(destination.getECUserName());
                element.setRight("drwxr-x---");
                element.setSize("2048");
            } else {
                // This is a sub-directory of the Destination so let's get the
                // date!
                final var tokenizer = new StringTokenizer(path, "/");
                final var date = tokenizer.nextToken();
                final var specifiedTime = DestinationOption.parseDate(destination, date);
                if (specifiedTime == -1) {
                    // It's not a date so it should be a filename and it does
                    // not exists as the files in the destination directory are
                    // automatically sent to the current date directory!
                    if (tokenizer.hasMoreTokens()) {
                        // We don't allow sub-directories!
                        throw new MasterException("Permission denied");
                    }
                } else {
                    // Do we have a file name specified as well?
                    final var target = tokenizer.hasMoreTokens() ? tokenizer.nextToken() : null;
                    if (target == null) {
                        // This is a date directory (no file name specified)!
                        element = new FileListElement();
                        element.setComment(destination.getComment());
                        element.setGroup(destination.getCountryIso());
                        element.setName(date);
                        element.setTime(currentTime);
                        element.setUser(destination.getECUserName());
                        element.setRight("drwxr-x---");
                        element.setSize("2048");
                    } else {
                        // This is a data transfer!
                        try {
                            element = getFileListElement(destination, getDataTransfer(destination, path),
                                    new File(target).getName());
                        } catch (final MasterException e) {
                            // File not found!
                        }
                    }
                }
            }
        } else {
            // We have to list all the files! (could be improved)
            final var file = new File(path);
            element = find(destination, file.getParent(), file.getName());
        }
        return monitor.done(element);
    }

    /**
     * Move.
     *
     * @param destinationName
     *            the destination name
     * @param source
     *            the source
     * @param target
     *            the target
     *
     * @throws MasterException
     *             the master exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public void move(final String destinationName, final String source, final String target)
            throws MasterException, IOException {
        move(destinationName, source, target, null);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void move(final String destinationName, final String source, final String target, final String byAndFrom)
            throws MasterException, IOException {
        final var monitor = new MonitorCall("move(" + destinationName + "," + source + "," + target + ")");
        final var destination = getDestination(destinationName);
        try {
            final var file = getDataTransfer(destination, source).getDataFile();
            final var original = file.getOriginal();
            final var setup = DESTINATION_INCOMING.getECtransSetup(destination.getData());
            // We check if it is a rename from a temporary name to a definitive
            // name?
            final var tmpToDefinitive = setup.getBoolean(DESTINATION_INCOMING_TMP_DETECT)
                    && (setup.matches(DESTINATION_INCOMING_TMP_PATTERN, original)
                            && !setup.matches(DESTINATION_INCOMING_TMP_PATTERN, target));
            final var aliases = new AliasesParser(destination, target, null, 0, -1, false, false);
            final var dataBase = master.getDataBase();
            final java.util.Map<String, String> admissionTargets = new java.util.HashMap<>();
            final java.util.Map<DataTransfer, String> renameTargets = new java.util.LinkedHashMap<>();
            for (final DataTransfer transfer : master.getDataTransfers(file.getId())) {
                final var currentDestination = transfer.getDestination();
                final var currentDestinationName = currentDestination.getName();
                final var options = aliases.getAliasOptions(currentDestinationName);
                if (options == null) {
                    // It might be that the Aliasing configuration has
                    // changed since the initial submission of the DataFile?
                    _log.warn("No options for Destination {} (leave DataTransfer {} unchanged)", currentDestinationName,
                            transfer.getId());
                    continue;
                }
                var newTarget = options.getTarget();
                if (destination.getGroupByDate()) {
                    // We group by date so we remove the directory name from the
                    // target name!
                    final var tokenizer = new StringTokenizer(newTarget, "/");
                    final var date = tokenizer.nextToken();
                    final var specifiedTime = DestinationOption.parseDate(destination, date);
                    if (specifiedTime == -1) {
                        throw new MasterException("Invalid date: " + date);
                    }
                    final var transferDate = DestinationOption.formatDate(destination,
                            transfer.getTimeBase().getTime());
                    if (!date.equals(transferDate)) {
                        // We cannot change the date of the product!
                        throw new MasterException("Cannot change product date to " + date);
                    }
                    // Let's set the new target name!
                    if (tokenizer.hasMoreTokens()) {
                        newTarget = tokenizer.nextToken();
                        if (tokenizer.hasMoreTokens()) {
                            // We don't do with sub-directories!
                            throw new MasterException("Sub-directory not allowed here");
                        }
                    } else {
                        // We couldn't find a target name!
                        newTarget = null;
                    }
                }
                if (newTarget == null || newTarget.isEmpty()) {
                    // We should have a proper target!
                    throw new MasterException("No target name specified");
                }
                admissionTargets.put(currentDestinationName, newTarget);
                renameTargets.put(transfer, newTarget);
            }
            master.getECpdsBase().withGribAdmission(admissionTargets, () -> {
                for (final var entry : renameTargets.entrySet()) {
                    final var transfer = entry.getKey();
                    final var currentDestination = transfer.getDestination();
                    final var oldTarget = transfer.getTarget();
                    final var newTarget = entry.getValue();
                    transfer.setTarget(newTarget);
                    final var data = currentDestination.getData();
                    // What else to do?
                    if (tmpToDefinitive
                            && !DESTINATION_INCOMING.getECtransSetup(data).getBoolean(DESTINATION_INCOMING_STANDBY)
                            && !DESTINATION_SCHEDULER.getECtransSetup(data).getBoolean(DESTINATION_SCHEDULER_STANDBY)
                            && StatusFactory.HOLD.equals(transfer.getStatusCode())) {
                        // The file was a temporary file and the new name is not a
                        // temporary file so we have to process the Aliases and
                        // queue it!
                        final var status = StatusFactory.WAIT;
                        transfer.setStatusCode(status);
                        transfer.setComment(
                                "Renamed from " + oldTarget + " to " + newTarget + " and scheduled for no sooner than "
                                        + Format.formatTime("MMM dd HH:mm:ss", transfer.getScheduledTime().getTime())
                                        + (isNotEmpty(byAndFrom) ? " " + byAndFrom : ""));
                        _log.debug("DataTransfer {} renamed from {} to {} and queued", transfer.getId(), oldTarget,
                                newTarget);
                    } else {
                        // It was not a temporary file or the new name is still a
                        // temporary file or the DataTransfer is not in Standby so
                        // there is nothing to do!
                        transfer.setComment("Renamed from " + oldTarget + " to " + newTarget
                                + (isNotEmpty(byAndFrom) ? " " + byAndFrom : ""));
                        _log.debug("DataTransfer {} renamed from {} to {}", transfer.getId(), oldTarget, newTarget);
                    }
                    dataBase.update(transfer);
                    master.addTransferHistory(transfer);
                    final var currentStatus = transfer.getStatusCode();
                    // If the file is now queued then we might want to reload the
                    // Destination to flush the cache!
                    if (StatusFactory.WAIT.equals(currentStatus) || StatusFactory.RETR.equals(currentStatus)) {
                        master.reloadDestination(transfer);
                    }
                }
            });
        } catch (final DataBaseException e) {
            throw new MasterException("DataBase error");
        }
        monitor.done();
    }

    /**
     * Check.
     *
     * @param proxy
     *            the proxy
     *
     * @throws MasterException
     *             the master exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public void check(final ProxySocket proxy) throws MasterException, IOException {
        check(proxy, null);
    }

    @Override
    public void recordDownloadEvent(final ProxySocket proxy, final boolean success)
            throws MasterException, IOException {
        check(proxy, success);
    }

    private void check(final ProxySocket proxy, final Boolean eventOnly) throws MasterException, IOException {
        final var monitor = new MonitorCall(
                "check(" + proxy.getDataHost() + ":" + proxy.getDataPort() + "->" + proxy.getTicket() + ")");
        final List<DataTransfer> transfers = new ArrayList<>();
        var success = false;
        try {
            if (proxy.getObject(MoverAccessTicket.class.getName()) != null) {
                // There is a MoverAccessTicket ticket so the operation is an
                // upload operation and we have to wait for the ECpdsClient to
                // complete!
                final var repository = master.getTicketRepository();
                final var moverTicket = (MoverAccessTicket) repository.get(proxy.getTicket());
                repository.check(proxy.getTicket(), true);
                try {
                    // Let's try to find the DataTransfer(s) from the
                    // MoverTicket!
                    transfers.addAll(master.getECpdsBase().getDataTransfersByDataFileId(master.dataCache,
                            moverTicket.getDataFileId(), false));
                } catch (final Throwable t) {
                    _log.warn(t);
                    // We forget about the history!
                }
            } else if (eventOnly != null) {
                final var transfer = (DataTransfer) proxy.getObject(DataTransfer.class.getName());
                if (transfer != null) {
                    transfers.add(transfer);
                }
                success = eventOnly;
            } else {
                // This is a download operation so we have to check on the
                // remote data mover!
                // Now we get the DataTransfer for the history!
                final var transfer = (DataTransfer) proxy.getObject(DataTransfer.class.getName());
                if (transfer != null) {
                    transfers.add(transfer);
                }
                TransferScheduler.check(proxy);
            }
            if (eventOnly == null) {
                success = true;
            }
        } finally {
            final var event = (ProxyEvent) proxy.getObject(ProxyEvent.class.getName());
            if (event != null) {
                final var inspection = Boolean.TRUE.equals(proxy.getObject(ProxyEvent.INSPECTION));
                final var base = event.getUserType() == ProxyEvent.UserType.DATA_USER ? master.getECpdsBase() : null;
                final IncomingUser incomingUser;
                final ECtransSetup setup;
                if (event.getUserType() == ProxyEvent.UserType.DATA_USER) {
                    incomingUser = base.getIncomingUserObject(event.getUserName());
                    setup = incomingUser != null
                            ? USER_PORTAL.getECtransSetup(base.getDataFromUserPolicies(incomingUser)) : null;
                } else {
                    incomingUser = null;
                    setup = null;
                }
                if (inspection && event.getUserType() == ProxyEvent.UserType.WEB_USER && !event.getUpload()
                        && event.getSent() > 0) {
                    final var destinations = new java.util.HashSet<String>();
                    for (final DataTransfer transfer : transfers) {
                        if (transfer.getDestinationName() != null && destinations.add(transfer.getDestinationName())) {
                            MasterServer.recordDestinationBytes(transfer.getDestinationName(), false, event.getSent());
                        }
                    }
                }
                if (incomingUser != null) {
                    final var portalContext = transfers.isEmpty() ? null
                            : TransferTracing.portalTransfer(transfers.get(0), event, success);
                    TransferMetrics.portalTransfer(event.getUpload(), success, event.getDuration(), event.getSent(),
                            portalContext);
                    final var transferRate = Format.formatMBitsPerSecond(event.getSent(), event.getDuration());
                    final var mover = master.getDataBase(ECpdsBase.class).getTransferServerObject(event.getLocalHost());
                    final var message = event.getSent() + " byte(s) "
                            + (inspection ? "inspected" : event.getUpload() ? "uploaded" : "downloaded")
                            + " by DataUser=" + event.getUserName() + " from " + event.getRemoteHost() + " using "
                            + event.getProtocol()
                            + (mover != null ? " on DataMover=" + mover.getName() : " through " + event.getLocalHost())
                            + " (" + transferRate + " Mbits/s)";
                    for (final DataTransfer transfer : transfers) {
                        // We found also a profile, so let's add something in the
                        // transfer history!
                        if (setup != null && setup.getBoolean(USER_PORTAL_RECORD_HISTORY)) {
                            master.addTransferHistory(transfer, null,
                                    success ? event.getUpload() ? transfer.getStatusCode() : StatusFactory.DONE
                                            : StatusFactory.STOP,
                                    message, !success);
                        }
                        // If this is a download and the DataTransfer is in Standby
                        // mode then we should set it to Done!
                        if (success && !inspection && !event.getUpload()
                                && StatusFactory.HOLD.equals(transfer.getStatusCode())) {
                            final var strictCapture = transfer.getNotify()
                                    && master.isStrictNotificationCapture(transfer);
                            final var strictEventId = strictCapture ? master.strictNotificationEventId(transfer) : null;
                            if (event.getDuration() == 0) {
                                _log.debug("0ms duration detected for DataTransfer-{} download (forcing 1ms)",
                                        transfer.getId());
                                event.setDuration(1);
                            }
                            transfer.setComment(message);
                            transfer.setStatusCode(StatusFactory.DONE);
                            transfer.setDuration(event.getDuration());
                            transfer.setStartTime(new Timestamp(event.getStartTime()));
                            transfer.setSent(event.getSent());
                            transfer.setStartCount(transfer.getStartCount() + 1);
                            final var finishTime = new Timestamp(event.getStartTime() + event.getDuration());
                            transfer.setFinishTime(finishTime);
                            if (transfer.getFirstFinishTime() == null) {
                                transfer.setFirstFinishTime(finishTime);
                            }
                            var captured = false;
                            try {
                                final var destination = base.getDestination(transfer.getDestinationName());
                                final var options = new DestinationOption(destination);
                                final var deleteOnSuccess = options.deleteFromSpoolOnSuccess();
                                final var value = destination.getSchedulerValue();
                                value.setLastTransferOk(transfer.getId());
                                if (strictCapture) {
                                    final var captureResult = master.captureStrictNotification(transfer, strictEventId);
                                    if (captureResult == MasterServer.StrictCaptureResult.ALREADY_COMMITTED) {
                                        continue;
                                    }
                                    if (captureResult != MasterServer.StrictCaptureResult.COMMITTED) {
                                        throw new IllegalStateException("Strict notification was not captured");
                                    }
                                    captured = true;
                                    if (deleteOnSuccess) {
                                        transfer.setDeleted(true);
                                        base.update(transfer);
                                    }
                                    if (destination.getMailOnEnd()) {
                                        master.sendECpdsMessage(transfer);
                                    }
                                    base.update(value);
                                } else {
                                    if (destination.getMailOnEnd()) {
                                        master.sendECpdsMessage(transfer);
                                    }
                                    if (deleteOnSuccess) {
                                        transfer.setDeleted(true);
                                    }
                                    base.update(value);
                                    base.update(transfer);
                                }
                            } catch (final Throwable t) {
                                if (strictCapture && !captured) {
                                    throw new MasterException(
                                            "Strict notification capture failed for transfer " + transfer.getId());
                                }
                                _log.error("Updating DataTransfer-{} status", transfer.getId(), t);
                            }
                        }
                        try {
                            final var file = transfer.getDataFile();
                            final var history = new IncomingHistory();
                            history.setDataTransfer(transfer);
                            history.setDataTransferId(transfer.getId());
                            history.setDestination(transfer.getDestinationName());
                            history.setFileName(transfer.getTarget());
                            history.setFileSize(file.getSize());
                            history.setScheduledTime(transfer.getScheduledTime());
                            history.setStartTime(new Timestamp(event.getStartTime()));
                            history.setMetaStream(file.getMetaStream());
                            history.setMetaType(file.getMetaType());
                            history.setMetaTime(file.getMetaTime());
                            history.setTimeBase(file.getTimeBase());
                            history.setTimeStep(file.getTimeStep());
                            history.setDuration(event.getDuration());
                            history.setUserName(event.getUserName());
                            history.setSent(event.getSent());
                            history.setProtocol(event.getProtocol());
                            history.setTransferServer(event.getLocalHost());
                            history.setHostAddress(event.getRemoteHost());
                            history.setUpload(event.getUpload());
                            // Create a new IncomingHistory?
                            if (setup != null && setup.getBoolean(USER_PORTAL_RECORD_HISTORY)) {
                                _log.debug("IncomingHistory created for DataTransfer {}", transfer.getId());
                                base.insert(history, true);
                            }
                            // Emit an incoming operational event to the enabled outputs.
                            if (_operationalEvents.isEnabled() && setup != null
                                    && setup.getBoolean(USER_PORTAL_RECORD_SPLUNK)) {
                                final var destination = transfer.getDestination();
                                _operationalEvents.emit(portalContext, null, "INH",
                                        field("Monitored", destination.getMonitor()),
                                        field("TimeStamp", Timestamp.from(Instant.now())),
                                        field("DataTransferId", history.getDataTransferId()),
                                        field("DestinationName", destination.getName()),
                                        field("DestinationType", DestinationOption.getLabel(destination.getType())),
                                        field("FileName", history.getFileName()),
                                        field("FileSize", history.getFileSize()),
                                        field("ScheduledTime", history.getScheduledTime()),
                                        field("StartTime", history.getStartTime()),
                                        field("MetaStream", nullToNone(history.getMetaStream())),
                                        field("MetaType", nullToNone(history.getMetaType())),
                                        field("MetaTime", history.getMetaTime()),
                                        field("TimeBase", history.getTimeBase()),
                                        field("TimeStep", history.getTimeStep()),
                                        field("Duration", history.getDuration()), field("UserId", incomingUser.getId()),
                                        field("CountryCode", incomingUser.getIso()),
                                        field("UserDescription", incomingUser.getComment()),
                                        field("BytesSent", history.getSent()),
                                        field("TransferProtocol", history.getProtocol()),
                                        field("TransferServer", history.getTransferServer()),
                                        field("HostAddress", history.getHostAddress()),
                                        field("Caller", nullToNone(file.getCaller())),
                                        field("ExpiryTime", transfer.getExpiryTime()),
                                        field("FileSystem", file.getFileSystem()),
                                        field("Action", (history.getUpload() ? "upload" : "download")));
                            }
                        } catch (final Throwable t) {
                            _log.error("Creating IncomingHistory", t);
                        }
                    }
                    if (success || !event.getUpload() && event.getSent() > 0) {
                        recordPortalTraffic(event.getUserName(), event.getUpload(), event.getSent(),
                                event.getStartTime(), event.getDuration());
                        final var recordedDestinations = new java.util.HashSet<String>();
                        for (final DataTransfer transfer : transfers) {
                            final var destinationName = transfer.getDestinationName();
                            if (destinationName != null && recordedDestinations.add(destinationName)) {
                                MasterServer.recordDestinationBytes(destinationName, event.getUpload(),
                                        event.getSent());
                            }
                        }
                    }
                }
            }
        }
        monitor.done();
    }

    private static void recordPortalTraffic(final String user, final boolean upload, final long bytes,
            final long startTime, final long duration) {
        final var minuteKey = user + "|"
                + new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm").format(new java.util.Date(startTime));
        final var entry = PORTAL_TRAFFIC_BUFFER.computeIfAbsent(minuteKey, _ -> {
            final var pt = new PortalTraffic();
            pt.setUser(user);
            pt.setTime(new Timestamp((startTime / 60000L) * 60000L));
            return pt;
        });
        if (upload) {
            entry.accumulate(0, 0, bytes, 0, duration, 0);
        } else {
            entry.accumulate(0, 0, 0, bytes, 0, duration);
        }
        MasterServer.recordPortalBytes(user, upload, bytes);
    }

    static void recordPortalAccessDenial(final String userId) {
        final var now = System.currentTimeMillis();
        final var user = userId == null || userId.length() > 64
                || !java.nio.charset.Charset.forName("windows-1252").newEncoder().canEncode(userId)
                || userId.chars().anyMatch(Character::isISOControl) ? "" : userId;
        final var minuteKey = user + "|"
                + new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm").format(new java.util.Date(now));
        PORTAL_TRAFFIC_BUFFER.computeIfAbsent(minuteKey, _ -> {
            final var pt = new PortalTraffic();
            pt.setUser(user);
            pt.setTime(new Timestamp((now / 60000L) * 60000L));
            return pt;
        }).accumulate(0, 1, 0, 0, 0, 0);
    }
}
