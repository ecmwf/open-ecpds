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
import static ecmwf.common.ectrans.ECtransGroups.Module.HOST_PROXY;
import static ecmwf.common.ectrans.ECtransOptions.HOST_ECTRANS_CHECKFILTERSIZE;
import static ecmwf.common.ectrans.ECtransOptions.HOST_ECTRANS_FILTERPATTERN;
import static ecmwf.common.ectrans.ECtransOptions.HOST_ECTRANS_FILTER_MINIMUM_SIZE;
import static ecmwf.common.ectrans.ECtransOptions.HOST_ECTRANS_INITIAL_INPUT_FILTER;
import static ecmwf.common.ectrans.ECtransOptions.HOST_ECTRANS_INITIAL_INPUT_SIZE;
import static ecmwf.common.ectrans.ECtransOptions.HOST_PROXY_HTTP_MOVER_URL;
import static ecmwf.common.ectrans.ECtransOptions.HOST_PROXY_HTTP_PROXY_URL;
import static ecmwf.common.ectrans.ECtransOptions.HOST_PROXY_MODULO;
import static ecmwf.common.ectrans.ECtransOptions.HOST_PROXY_TIMEOUT;
import static ecmwf.common.text.Util.isNotEmpty;
import static ecmwf.ecpds.master.DataFilePath.getPath;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.rmi.RemoteException;
import java.security.DigestInputStream;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.zip.Deflater;
import java.util.zip.GZIPOutputStream;

import javax.management.AttributeNotFoundException;
import javax.management.InstanceAlreadyExistsException;
import javax.management.InstanceNotFoundException;
import javax.management.InvalidAttributeValueException;
import javax.management.MBeanAttributeInfo;
import javax.management.MBeanException;
import javax.management.MBeanInfo;
import javax.management.MBeanOperationInfo;
import javax.management.MBeanParameterInfo;
import javax.management.MBeanRegistrationException;
import javax.management.MalformedObjectNameException;
import javax.management.NotCompliantMBeanException;
import javax.management.timer.Timer;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.logging.log4j.util.Supplier;

import ecmwf.common.callback.RemoteInputStream;
import ecmwf.common.callback.RemoteInputStreamImp;
import ecmwf.common.checksum.Checksum.Algorithm;
import ecmwf.common.checksum.Checksum;
import ecmwf.common.database.DataFile;
import ecmwf.common.database.DataTransfer;
import ecmwf.common.database.ExistingStorageDirectory;
import ecmwf.common.database.Host;
import ecmwf.common.database.IncomingConnection;
import ecmwf.common.database.StorageVolumeInfo;
import ecmwf.common.ecaccess.ConnectionException;
import ecmwf.common.ecaccess.ECauthToken;
import ecmwf.common.ecaccess.MBeanRepository;
import ecmwf.common.ecaccess.NativeAuthenticationProvider;
import ecmwf.common.ecaccess.StarterServer;
import ecmwf.common.ecaccess.TicketRepository;
import ecmwf.common.ectrans.DefaultCallback;
import ecmwf.common.ectrans.ECtransContainer;
import ecmwf.common.ectrans.PasswordRotation.Approved;
import ecmwf.common.ectrans.ECtransDel;
import ecmwf.common.ectrans.ECtransException;
import ecmwf.common.ectrans.ECtransGet;
import ecmwf.common.ectrans.ECtransList;
import ecmwf.common.ectrans.ECtransMkdir;
import ecmwf.common.ectrans.ECtransMove;
import ecmwf.common.ectrans.ECtransPut;
import ecmwf.common.ectrans.ECtransRmdir;
import ecmwf.common.ectrans.ECtransSetup;
import ecmwf.common.ectrans.ECtransSize;
import ecmwf.common.ectrans.TransferModule;
import ecmwf.common.ectrans.notification.AcquisitionNotification.Integrity;
import ecmwf.common.mbean.MBeanManager;
import ecmwf.common.monitor.MonitorManager;
import ecmwf.common.rmi.ClientSocketStatistics;
import ecmwf.common.rmi.SocketConfig;
import ecmwf.common.rmi.interruptible.InterruptibleInputStream;
import ecmwf.common.security.HttpCertificateProvider;
import ecmwf.common.starter.Starter;
import ecmwf.common.technical.Cnf;
import ecmwf.common.technical.GenericFile;
import ecmwf.common.technical.MonitoredInputStream;
import ecmwf.common.technical.PipedInputStream;
import ecmwf.common.technical.PipedOutputStream;
import ecmwf.common.technical.ProgressHandler;
import ecmwf.common.technical.ProgressInterface;
import ecmwf.common.technical.ProxySocket;
import ecmwf.common.technical.ScriptManager;
import ecmwf.common.technical.StreamManager;
import ecmwf.common.technical.StreamManagerImp;
import ecmwf.common.technical.StreamPlugThread;
import ecmwf.common.technical.Synchronized;
import ecmwf.common.technical.ThreadService;
import ecmwf.common.telemetry.MoverTracing;
import ecmwf.common.text.Format;
import ecmwf.common.text.Options;
import ecmwf.common.version.Version;
import ecmwf.ecpds.master.DataAccessInterface;
import ecmwf.ecpds.master.DownloadProgress;
import ecmwf.ecpds.master.MasterException;
import ecmwf.ecpds.master.MasterInterface;
import ecmwf.ecpds.master.transfer.HostOption;

/**
 * The Class MoverServer.
 */
public final class MoverServer extends StarterServer implements MoverInterface {
    private volatile GribFileStore gribFiles;

    private GribFileStore gribFiles() throws IOException {
        var files = gribFiles;
        if (files == null) {
            synchronized (this) {
                files = gribFiles;
                if (files == null)
                    gribFiles = files = new GribFileStore(java.nio.file.Path.of(getRepository()), true);
            }
        }
        return files;
    }

    @Override
    public ecmwf.common.database.GribSnapshotStore.Artifact prepareGribSnapshot(final DataFile file,
            final String expectedSha256, final long expiry) throws RemoteException {
        try (final var lease = ecmwf.ecpds.master.storage.StorageFileLocks.read(file.getId())) {
            if (!file.getDownloaded() || file.getFileSystem() == null
                    || !expectedSha256.equals(ecmwf.common.checksum.Checksum.acquiredSha256(file.getChecksum())))
                throw new IOException("GRIB source is not an acquired local file");
            final var path = GenericFile.getGenericFile(getRepository(), getPath(file)).getFile().toPath();
            return gribFiles().prepare(path, file.getId(), file.getFileInstance() == null ? -1 : file.getFileInstance(),
                    file.getSize(), expectedSha256, expiry);
        } catch (final Exception failure) {
            throw Format.getRemoteException("Cannot prepare Mover GRIB index", failure);
        }
    }

    @Override
    public ProxySocket openGribSnapshot(final String artifactId, final boolean index, final long offset,
            final long length) throws RemoteException {
        try {
            final var input = gribFiles().open(artifactId, index, offset, length);
            try {
                final var ticket = getTicketRepository().add(new GribFileTicket(input));
                final var socketConfig = new SocketConfig("ECproxyPlugin");
                return new ProxySocket(ticket.getId(), socketConfig.getPublicAddress(), socketConfig.getPort(), true);
            } catch (final Exception failure) {
                input.close();
                throw failure;
            }
        } catch (final Exception failure) {
            throw Format.getRemoteException("Cannot open Mover GRIB artifact", failure);
        }
    }

    private final Object storageReplicaLock = new Object();
    private final Map<FileDescriptor, Boolean> storageReaders = new java.util.WeakHashMap<>();
    /** The Constant serialVersionUID. */
    private static final long serialVersionUID = -8236856567764955573L;

    /** The Constant _log. */
    static final transient Logger _log = LogManager.getLogger(MoverServer.class);

    /** The Constant operational. */
    static final transient boolean OPERATIONAL = Cnf.at("Mover", "operational", true);

    /** The _algorithm used for the hash of the files. */
    static final Algorithm _algorithm = Algorithm.ADLER32;

    /** The ectrans. */
    private final transient ECtransContainer ectrans;

    /** The masterManager. */
    final transient MasterManager masterManager;

    /** The transferRepository. */
    final transient TransferRepository transferRepository;

    /** The downloadRepository. */
    private final transient DownloadRepository downloadRepository;

    /** The liveStatsRepository (Live ECPDS Earth - Phase 0). */
    final transient LiveStatsRepository liveStatsRepository;

    final transient ecmwf.ecpds.master.TrafficAccounting trafficAccounting = new ecmwf.ecpds.master.TrafficAccounting();
    final transient java.nio.file.Path trafficAccountingPath = java.nio.file.Path
            .of(Cnf.at("Server", "trafficAccountingFile",
                    java.nio.file.Path.of(System.getProperty("mover.tmp", System.getProperty("java.io.tmpdir")),
                            "traffic-accounting.json").toString()));
    private final transient TrafficAccountingScheduler trafficAccountingScheduler;
    final transient WeatherNegotiationScheduler weatherNegotiationScheduler;
    private final transient MoverPasswordProbe passwordProbe;
    private final transient MoverPasswordDelivery passwordDelivery;
    final transient MoverLegacySessions legacySessions;
    private final transient MoverPasswordDrain passwordDrain;

    @Override
    public MoverPasswordDrain.Challenge beginLegacyPasswordFence(final long host) throws RemoteException {
        return beginLegacyPasswordFence(MoverPasswordEnvelope.Route.DIRECT_RMI, host);
    }

    public MoverPasswordDrain.Challenge beginLegacyPasswordFence(final MoverPasswordEnvelope.Route route,
            final long host) throws RemoteException {
        try {
            requirePasswordProbe(route);
            if (passwordDrain == null) {
                throw new IOException("Session tracking is disabled");
            }
            return passwordDrain.challenge(route, host);
        } catch (final IOException _) {
            throw new RemoteException("Legacy session fence unavailable");
        }
    }

    @Override
    public String fenceLegacyPassword(final long host, final java.util.UUID cutover,
            final MoverPasswordDrain.Challenge challenge, final String command) throws RemoteException {
        return fenceLegacyPassword(MoverPasswordEnvelope.Route.DIRECT_RMI, host, cutover, challenge, command);
    }

    public String fenceLegacyPassword(final MoverPasswordEnvelope.Route route, final long host,
            final java.util.UUID cutover, final MoverPasswordDrain.Challenge challenge, final String command)
            throws RemoteException {
        try {
            requirePasswordProbe(route);
            if (passwordDrain == null) {
                throw new IOException("Session tracking is disabled");
            }
            return passwordDrain.fence(route, host, cutover, challenge, command);
        } catch (final IOException | RuntimeException _) {
            throw new RemoteException("Legacy session fence unavailable");
        }
    }

    @Override
    public MoverPasswordDrain.Challenge beginContinentalLegacyPasswordFence(final long proxy, final long host)
            throws RemoteException {
        try {
            return passwordProbeRelay(proxy).beginLegacyPasswordFence(host);
        } catch (final Exception _) {
            throw new RemoteException("Continental legacy session fence unavailable");
        }
    }

    @Override
    public String fenceContinentalLegacyPassword(final long proxy, final long host, final java.util.UUID cutover,
            final MoverPasswordDrain.Challenge challenge, final String command) throws RemoteException {
        try {
            return passwordProbeRelay(proxy).fenceLegacyPassword(host, cutover, challenge, command);
        } catch (final Exception _) {
            throw new RemoteException("Continental legacy session fence unavailable");
        }
    }

    private record PinnedPassword(Approved endpoint, java.util.concurrent.atomic.AtomicReference<String> secret,
            long host, java.util.UUID nonce, MoverPasswordEnvelope.Delivery delivery) {
        String consume() {
            return secret.getAndSet(null);
        }

        @Override
        public String toString() {
            return "PinnedPassword";
        }
    }

    @Override
    public java.util.UUID beginPinnedPassword(final long host, final MoverPasswordEnvelope.Delivery delivery)
            throws RemoteException {
        return beginPinnedPassword(MoverPasswordEnvelope.Route.DIRECT_RMI, host, delivery);
    }

    public java.util.UUID beginPinnedPassword(final MoverPasswordEnvelope.Route route, final long host,
            final MoverPasswordEnvelope.Delivery delivery) throws RemoteException {
        try {
            return requirePasswordDelivery(route).challenge(route, host, delivery);
        } catch (final IOException _) {
            throw new RemoteException("Vault-backed password delivery not permitted");
        }
    }

    @Override
    public long sizePinnedPassword(final long host, final java.util.UUID nonce,
            final MoverPasswordEnvelope.Delivery delivery, final String ciphertext, final DataTransfer transfer)
            throws RemoteException {
        return sizePinnedPassword(MoverPasswordEnvelope.Route.DIRECT_RMI, host, nonce, delivery, ciphertext, transfer);
    }

    public long sizePinnedPassword(final MoverPasswordEnvelope.Route route, final long host, final java.util.UUID nonce,
            final MoverPasswordEnvelope.Delivery delivery, final String ciphertext, final DataTransfer transfer)
            throws RemoteException {
        final var pinned = receivePinnedPassword(route, host, nonce, delivery, ciphertext, transfer,
                MoverPasswordEnvelope.Operation.SIZE);
        try {
            return size(transfer, delivery.target(), pinned);
        } finally {
            pinned.consume();
        }
    }

    @Override
    public DataTransfer putPinnedPassword(final long host, final java.util.UUID nonce,
            final MoverPasswordEnvelope.Delivery delivery, final String ciphertext, final Host[] hostsForSource,
            final DataTransfer transfer) throws RemoteException {
        return putPinnedPassword(MoverPasswordEnvelope.Route.DIRECT_RMI, host, nonce, delivery, ciphertext,
                hostsForSource, transfer);
    }

    public DataTransfer putPinnedPassword(final MoverPasswordEnvelope.Route route, final long host,
            final java.util.UUID nonce, final MoverPasswordEnvelope.Delivery delivery, final String ciphertext,
            final Host[] hostsForSource, final DataTransfer transfer) throws RemoteException {
        final var pinned = receivePinnedPassword(route, host, nonce, delivery, ciphertext, transfer,
                MoverPasswordEnvelope.Operation.PUT);
        try {
            return put(hostsForSource, transfer, delivery.target(), delivery.localOffset(), delivery.remoteOffset(),
                    pinned);
        } catch (final RemoteException | RuntimeException e) {
            pinned.consume();
            throw e;
        }
    }

    @Override
    public java.util.UUID beginContinentalPinnedPassword(final long proxy, final long host,
            final MoverPasswordEnvelope.Delivery delivery) throws RemoteException {
        try {
            return passwordProbeRelay(proxy).beginPinnedPassword(host, delivery);
        } catch (final Exception _) {
            throw new RemoteException("Continental vault-backed password delivery unavailable");
        }
    }

    @Override
    public long sizeContinentalPinnedPassword(final long proxy, final long host, final java.util.UUID nonce,
            final MoverPasswordEnvelope.Delivery delivery, final String ciphertext, final DataTransfer transfer)
            throws RemoteException {
        try {
            requirePinnedRelayTransfer(proxy, transfer);
            return passwordProbeRelay(proxy).sizePinnedPassword(host, nonce, delivery, ciphertext, transfer);
        } catch (final Exception _) {
            throw new RemoteException("Continental vault-backed password size unavailable");
        }
    }

    @Override
    public DataTransfer putContinentalPinnedPassword(final long proxy, final long host, final java.util.UUID nonce,
            final MoverPasswordEnvelope.Delivery delivery, final String ciphertext, final DataTransfer transfer)
            throws RemoteException {
        try {
            requirePinnedRelayTransfer(proxy, transfer);
            transfer.setMoverName(
                    passwordProbeRelay(proxy).putPinnedPassword(host, nonce, delivery, ciphertext, transfer));
            return transfer;
        } catch (final Exception _) {
            throw new RemoteException("Continental vault-backed password dispatch could not be confirmed");
        }
    }

    private static void requirePinnedRelayTransfer(final long proxy, final DataTransfer transfer) throws IOException {
        final var host = transfer.getProxyHost();
        if (host == null || !host.getActive() || !HostOption.PROXY.equals(host.getType())
                || !Long.toString(proxy).equals(host.getName())
                || !host.getName().equals(transfer.getProxyHostName())) {
            throw new IOException("Unexpected Continental password relay");
        }
    }

    private MoverECtransProvider pinnedProvider(final Host host) {
        return new MoverECtransProvider(this, new LocalRepository(this, host), false, true);
    }

    private MoverPasswordDelivery requirePasswordDelivery(final MoverPasswordEnvelope.Route route) throws IOException {
        if (passwordDelivery == null) {
            throw new IOException("Vault-backed password delivery disabled");
        }
        requirePasswordProbe(route);
        return passwordDelivery;
    }

    private PinnedPassword receivePinnedPassword(final MoverPasswordEnvelope.Route route, final long hostId,
            final java.util.UUID nonce, final MoverPasswordEnvelope.Delivery delivery, final String ciphertext,
            final DataTransfer transfer, final MoverPasswordEnvelope.Operation operation) throws RemoteException {
        try {
            final var receiver = requirePasswordDelivery(route);
            final var endpoint = receiver.endpoint(route, hostId, delivery);
            final var host = transfer.getHost();
            final var file = transfer.getDataFile();
            final var hostConfig = ecmwf.common.database.HostPasswordRotationStore.ProbeHost
                    .of(transfer.getDestinationName(), host);
            if (delivery.credentialReference() == null || delivery.operation() != operation
                    || delivery.transferId() != transfer.getId() || delivery.fileId() != file.getId()
                    || delivery.fileSize() != file.getSize()
                    || !delivery.destination().equals(transfer.getDestinationName())
                    || !Long.toString(hostId).equals(host.getName()) || !host.getName().equals(transfer.getHostName())
                    || !HostOption.DISSEMINATION.equals(host.getType()) || !host.getActive()
                    || host.getAutomaticLocation() || !endpoint.matches(hostConfig.moduleClass(), hostConfig.archive())
                    || !endpoint.capability().supports(hostConfig.methodValue(), hostConfig.hostData(), endpoint.port())
                    || !endpoint.host().equals(host.getHost()) || !endpoint.login().equals(host.getLogin())
                    || !delivery.hostConfiguration().equals(hostConfig.fingerprint())) {
                throw new IOException("Vault-backed password transfer context changed");
            }
            return new PinnedPassword(endpoint, new java.util.concurrent.atomic.AtomicReference<>(
                    receiver.open(route, hostId, nonce, delivery, ciphertext)), hostId, nonce, delivery);
        } catch (final IOException | RuntimeException _) {
            throw new RemoteException("Vault-backed password delivery not permitted");
        }
    }

    @Override
    public java.util.UUID beginPasswordProbe(final long host) throws RemoteException {
        return beginPasswordProbe(MoverPasswordEnvelope.Route.DIRECT_RMI, host);
    }

    @Override
    public MoverPasswordEnvelope.ProbeReceipt runPasswordProbe(final long host, final java.util.UUID nonce,
            final String envelope) throws RemoteException {
        return runPasswordProbe(MoverPasswordEnvelope.Route.DIRECT_RMI, host, nonce, envelope);
    }

    public java.util.UUID beginPasswordProbe(final MoverPasswordEnvelope.Route route, final long host)
            throws RemoteException {
        try {
            return requirePasswordProbe(route).challenge(route, host);
        } catch (final IOException _) {
            throw new RemoteException("Password probe not permitted");
        }
    }

    public MoverPasswordEnvelope.ProbeReceipt runPasswordProbe(final MoverPasswordEnvelope.Route route, final long host,
            final java.util.UUID nonce, final String envelope) throws RemoteException {
        try {
            return requirePasswordProbe(route).probe(route, host, nonce, envelope);
        } catch (final IOException _) {
            throw new RemoteException("Password probe not permitted");
        }
    }

    private MoverPasswordProbe requirePasswordProbe(final MoverPasswordEnvelope.Route route) throws IOException {
        if (passwordProbe == null
                || route == MoverPasswordEnvelope.Route.DIRECT_RMI && !Cnf.at("CallBack", "requireMutualTls", false)) {
            throw new IOException("Password probe transport is disabled");
        }
        return passwordProbe;
    }

    @Override
    public ecmwf.ecpds.master.weather.WeatherSourceIdentity getWeatherSourceIdentity(java.util.UUID challenge)
            throws RemoteException {
        final var scheduler = weatherNegotiationScheduler;
        if (scheduler == null || scheduler.closed) {
            throw new RemoteException("Network Weather source registration is disabled");
        }
        try {
            return scheduler.signer.identify(challenge);
        } catch (final java.security.GeneralSecurityException | IllegalArgumentException e) {
            throw Format.getRemoteException("Network Weather source identity", e);
        }
    }

    @Override
    public ecmwf.ecpds.master.weather.WeatherSourceIdentity getWeatherSourceIdentity(Host proxyHost, String sourceId,
            java.util.UUID challenge) throws RemoteException {
        try {
            ecmwf.ecpds.master.weather.WeatherCapabilities.validateSource(sourceId);
            if (proxyHost == null || !HostOption.PROXY.equals(proxyHost.getType()) || !proxyHost.getActive()) {
                throw new IllegalArgumentException("Network Weather requires an active approved Proxy Host");
            }
            final var setup = HOST_PROXY.getECtransSetup(proxyHost.getData());
            final var url = setup.getString(HOST_PROXY_HTTP_PROXY_URL);
            final var target = setup.get(HOST_PROXY_HTTP_MOVER_URL, "https://" + proxyHost.getHost());
            final var identity = getRESTInterface(url, target, 3000).getWeatherSourceIdentity(challenge);
            identity.verify(sourceId, challenge);
            return identity;
        } catch (final ecmwf.ecpds.master.weather.WeatherUnsupportedException e) {
            throw new RemoteException("Continental Mover does not support Network Weather source identity", e);
        } catch (final Exception e) {
            throw Format.getRemoteException("Network Weather Continental source identity", e);
        }
    }

    @Override
    public java.util.UUID beginContinentalPasswordProbe(final long proxyHost, final long host) throws RemoteException {
        try {
            return passwordProbeRelay(proxyHost).beginPasswordProbe(host);
        } catch (final Exception _) {
            throw new RemoteException("Continental password probe unavailable");
        }
    }

    @Override
    public MoverPasswordEnvelope.ProbeReceipt runContinentalPasswordProbe(final long proxyHost, final long host,
            final java.util.UUID nonce, final String ciphertext) throws RemoteException {
        try {
            return passwordProbeRelay(proxyHost).runPasswordProbe(host, nonce, ciphertext);
        } catch (final Exception _) {
            throw new RemoteException("Continental password probe unavailable");
        }
    }

    private RESTInterface passwordProbeRelay(final long proxyHost) throws Exception {
        if (masterManager == null || !Cnf.at("PasswordProbe", "relayEnabled", false)
                || !Cnf.at("CallBack", "requireMutualTls", false) || proxyHost <= 0) {
            throw new IOException("Continental password probe relay disabled");
        }
        final var origin = Cnf.at("PasswordProbeRelayOrigins", Long.toString(proxyHost), "");
        if (origin.isBlank()) {
            throw new IOException("Continental password probe relay not approved");
        }
        return getRESTInterface(null, origin, 3000);
    }

    /** The ticketRepository. */
    private final transient TicketRepository ticketRepository;

    /** The moverRepository. */
    private final transient MoverRepository moverRepository;

    /** The dataTransferMutexProvider. */
    final transient Synchronized dataTransferMutexProvider = new Synchronized();

    /** The fileCheckerMonitor. */
    private final transient FileCheckerMonitor fileCheckerMonitor;

    /** The masterSynch. */
    private final transient Object masterSynch = new Object();

    /** The masterSynch. */
    private final transient MoverTokenGenerator tokenGenerator;

    /** The errorsSync. */
    private final transient Object errorsSync = new Object();

    /** The errorsFrequency. */
    private final transient Integer errorsFrequency = Cnf.at("TestModule", "errorsFrequency", 1000);

    /** The restProvider. */
    transient RESTProvider restProvider = null;

    /** The mqttInterface. */
    private transient MQTTInterface mqttInterface = null;

    /** The masterProxy. */
    private transient MasterProxy masterProxy = null;

    /** The purgeThread. */
    private transient PurgeThread purgeThread = null;

    /** The incomingUsersManagementThread. */
    private transient IncomingUsersManagementThread incomingUsersManagementThread = null;

    /** The errors. */
    private int errors = 0;

    /**
     * Compute the used and total capacity for each volume in the data repository.
     *
     * <p>
     * Returns two parallel arrays of length {@code volumeIndexMax + 1}:
     * <ul>
     * <li>{@code result[0][i]} — bytes used in volume {@code i}</li>
     * <li>{@code result[1][i]} — total bytes available for volume {@code i}</li>
     * </ul>
     * </p>
     *
     * <p>
     * <b>Dedicated-disk volumes</b> (the volume directory resides on a filesystem shared with no other volume): raw
     * {@code statvfs} stats are used — O(1) per volume.
     * </p>
     *
     * <p>
     * <b>Shared-disk volumes</b> (two or more volume directories reside on the same physical filesystem, e.g. a
     * single-machine test setup or a small production environment where all volumes live on one disk): a virtual
     * per-volume quota is applied to give the load balancer meaningful differentiation:
     * <ul>
     * <li>virtual total per volume = {@code diskTotal / numberOfVolumesOnThisDisk}</li>
     * <li>virtual used per volume = recursive byte sum of the volume directory ({@code listSize()})</li>
     * </ul>
     * This makes the WeightedAllocator aware of which volumes actually hold more data even though the underlying
     * filesystem reports identical free space for all of them.
     * </p>
     *
     * @param volumeIndexMax
     *            highest volume index to include (inclusive); volumes 0..volumeIndexMax are reported
     *
     * @return a 2-element array: {@code [usedPerVolume[], maxCapacityPerVolume[]]} each of length
     *         {@code volumeIndexMax + 1}
     *
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public long[][] computeVolumeUsage(final int volumeIndexMax) throws RemoteException {
        try {
            final var n = volumeIndexMax + 1;
            final var usedPerVolume = new long[n];
            final var maxCapacityPerVolume = new long[n];

            final var repository = GenericFile.getGenericFile(getRepository());
            final var volumes = repository.listFiles(new VolumeFilter(volumeIndexMax));
            if (volumes == null) {
                _log.warn("Repository {} not a directory?", repository.getAbsolutePath());
                return new long[][] { usedPerVolume, maxCapacityPerVolume };
            }

            // Build map: volume index → directory
            final var indexToVolume = new HashMap<Integer, GenericFile>();
            for (final var vol : volumes) {
                if (!vol.isDirectory())
                    continue;
                indexToVolume.put(Integer.parseInt(vol.getName().substring("volume".length())), vol);
            }

            // Group volume indices by filesystem ID to detect shared physical disks
            final var fsIdToIndices = new HashMap<String, List<Integer>>();
            for (final var entry : indexToVolume.entrySet()) {
                try {
                    fsIdToIndices.computeIfAbsent(entry.getValue().getFileSystemId(), _ -> new ArrayList<>())
                            .add(entry.getKey());
                } catch (final IOException e) {
                    _log.warn("Cannot determine filesystem ID for {}: {}", entry.getValue().getAbsolutePath(),
                            e.getMessage());
                }
            }

            // Populate per-volume stats based on disk topology
            for (final var fsEntry : fsIdToIndices.entrySet()) {
                final var indices = fsEntry.getValue();
                final var rep = indexToVolume.get(indices.get(0));
                final var diskTotal = rep.getTotalSpace();
                if (indices.size() == 1) {
                    // Dedicated disk: use raw statvfs stats (O(1), always fast)
                    final var idx = indices.get(0);
                    maxCapacityPerVolume[idx] = diskTotal;
                    usedPerVolume[idx] = diskTotal - rep.getFreeSpace();
                } else {
                    // Shared disk: use virtual per-volume quota so the load balancer can
                    // differentiate volumes that hold different amounts of data.
                    // virtualTotal = diskTotal / numberOfVolumesOnThisDisk
                    // virtualUsed = actual bytes stored in this volume directory (recursive scan)
                    final var virtualTotal = diskTotal / indices.size();
                    for (final var idx : indices) {
                        final var vol = indexToVolume.get(idx);
                        maxCapacityPerVolume[idx] = virtualTotal;
                        try {
                            synchronized (sharedVolumeUsage) {
                                final var path = vol.getAbsolutePath();
                                final var cached = sharedVolumeUsage.get(path);
                                final var now = System.currentTimeMillis();
                                if (cached == null || now - cached[0] >= 30_000) {
                                    final var size = GribFileStore.volumeSize(vol);
                                    sharedVolumeUsage.put(path, new long[] { System.currentTimeMillis(), size });
                                    usedPerVolume[idx] = size;
                                } else {
                                    usedPerVolume[idx] = cached[1];
                                }
                            }
                        } catch (final IOException e) {
                            throw new IOException("Cannot compute content size for " + vol.getAbsolutePath(), e);
                        }
                    }
                }
            }
            return new long[][] { usedPerVolume, maxCapacityPerVolume };
        } catch (final Throwable t) {
            throw Format.getRemoteException("DataMover=" + getRoot(), t);
        }
    }

    private final Map<String, long[]> sharedVolumeUsage = new HashMap<>();

    @Override
    public List<StorageVolumeInfo> getStorageVolumeInfo(final int volumeIndexMax) throws RemoteException {
        final List<StorageVolumeInfo> result = new ArrayList<>();
        final var repository = GenericFile.getGenericFile(getRepository());
        for (var volume = 0; volume <= volumeIndexMax; volume++) {
            final var directory = GenericFile.getGenericFile(repository, "volume" + volume);
            try {
                if (!directory.exists() || !directory.isDirectory()) {
                    continue;
                }
                final var path = java.nio.file.Paths.get(directory.getAbsolutePath()).toRealPath();
                final var mount = findMount(path, Path.of("/proc/self/mountinfo"));
                result.add(new StorageVolumeInfo(volume, path.toString(), mount.device(), mount.mountPoint(),
                        directory.getFileSystemId()));
            } catch (final IOException e) {
                _log.warn("Cannot inspect storage volume {} on {}", volume, getRoot(), e);
            }
        }
        return result;
    }

    private record MountInfo(String device, String mountPoint) {
    }

    private static MountInfo findMount(final java.nio.file.Path path, final Path mountInfoFile) throws IOException {
        final List<String> lines;
        try {
            lines = Files.readAllLines(mountInfoFile);
        } catch (final NoSuchFileException e) {
            return new MountInfo("", "");
        }
        java.nio.file.Path bestMount = null;
        var bestDevice = "";
        for (final var line : lines) {
            final var sections = line.split(" - ", 2);
            if (sections.length != 2) {
                continue;
            }
            final var left = sections[0].split(" ");
            final var right = sections[1].split(" ");
            if (left.length < 5 || right.length < 2) {
                continue;
            }
            final var mountPoint = java.nio.file.Path.of(unescapeMountInfo(left[4])).normalize();
            if (path.startsWith(mountPoint)
                    && (bestMount == null || mountPoint.getNameCount() > bestMount.getNameCount())) {
                bestMount = mountPoint;
                bestDevice = unescapeMountInfo(right[1]);
            }
        }
        return bestMount == null ? new MountInfo("", "") : new MountInfo(bestDevice, bestMount.toString());
    }

    private static String unescapeMountInfo(final String value) {
        return value.replace("\\040", " ").replace("\\011", "\t").replace("\\012", "\n").replace("\\134", "\\");
    }

    /**
     * Is called whenever the DataMover lost the connection with its MasterServer. This method can be called from the
     * MasterManager if it is connected through RMI or from MasterREST if it is connected through the REST interface.
     */
    public void resetDataMover() {
        _log.warn("Reseting current DataMover");
        try {
            ectrans.abortOnReset();
        } catch (final Throwable e) {
            _log.warn(e);
        }
        try {
            ectrans.close();
        } catch (final Throwable e) {
            _log.warn(e);
        }
        _log.debug("Reset transfer(s)");
        if (transferRepository != null)
            transferRepository.clear();
        _log.debug("Reset download(s)");
        if (downloadRepository != null)
            downloadRepository.clear();
        if (masterManager != null) {
            _log.debug("Close incoming connection(s)");
            try {
                closeAllIncomingConnections();
            } catch (final Throwable e) {
                _log.warn(e);
            }
        }
    }

    /**
     * Sets the REST provider.
     *
     * @param restProvider
     *            the new REST provider
     */
    public void setRESTProvider(final RESTProvider restProvider) {
        _log.debug("RESTProvider registered: {}", restProvider.getClass().getCanonicalName());
        this.restProvider = restProvider;
    }

    /**
     * Gets the REST interface.
     *
     * @param httpProxy
     *            the http proxy
     * @param httpMover
     *            the http mover
     * @param connectTimeout
     *            the connect timeout
     *
     * @return the REST interface
     *
     * @throws MoverException
     *             the mover exception
     */
    public RESTInterface getRESTInterface(final String httpProxy, final String httpMover, final int connectTimeout)
            throws MoverException {
        if (restProvider == null) {
            throw new MoverException("No RESTProvider available");
        }
        return restProvider.getRESTInterface(httpProxy, httpMover, connectTimeout);
    }

    /**
     * Sets the MQTT interface.
     *
     * @param mqttInterface
     *            the new MQTT interface
     */
    public void setMQTTInterface(final MQTTInterface mqttInterface) {
        if (mqttInterface != null) {
            _log.debug("MQTTInterface registered: {}", mqttInterface.getClass().getCanonicalName());
        }
        this.mqttInterface = mqttInterface;
    }

    /**
     * Gets the MQTT interface.
     *
     * @return the MQTT interface
     *
     * @throws MoverException
     *             the mover exception
     */
    public MQTTInterface getMQTTInterface() throws MoverException {
        if (mqttInterface == null) {
            throw new MoverException("No MQTTInterface available");
        }
        return mqttInterface;
    }

    /**
     * Gets the generic file.
     *
     * @param path
     *            the path
     *
     * @return the generic file
     */
    public GenericFile getGenericFile(final String path) {
        return new FileChecker(GenericFile.getGenericFile(getRepository(), path));
    }

    @Override
    public String getDirectUploadAvailability() {
        return "UNAVAILABLE: direct upload requires authenticated control and a verified all-writer publication fence";
    }

    /**
     * Gets the cookie.
     *
     * @param transfer
     *            the transfer
     * @param startCount
     *            the start count
     * @param action
     *            the action
     *
     * @return the string
     */
    private static String _getCookie(final DataTransfer transfer, final int startCount, final String action) {
        final var actionSpecified = isNotEmpty(action);
        return (actionSpecified ? action + "(" : "") + "DataTransfer-" + transfer.getId() + "." + startCount
                + (actionSpecified ? ")" : "");
    }

    /**
     * Gets the cookie.
     *
     * @param transfer
     *            the transfer
     * @param action
     *            the action
     *
     * @return the string
     */
    private static String _getCookie(final DataTransfer transfer, final String action) {
        return _getCookie(transfer, transfer.getStartCount(), action);
    }

    /**
     * Gets the cookie.
     *
     * @param file
     *            the file
     * @param action
     *            the action
     *
     * @return the string
     */
    private static String _getCookie(final DataFile file, final String action) {
        final var instance = file.getFileInstance();
        final var actionSpecified = isNotEmpty(action);
        return (actionSpecified ? action + "(" : "") + "DataFile-" + file.getId()
                + (instance != null ? "." + instance : "") + (actionSpecified ? ")" : "");
    }

    /**
     * Gets the data file access interface.
     *
     * @return the data file access interface
     *
     * @throws MasterException
     *             the master exception
     */
    public DataAccessInterface getDataFileAccessInterface() throws MasterException {
        try {
            return getMasterProxy().getDataFileAccessInterface();
        } catch (final Throwable t) {
            throw new MasterException(t.getMessage());
        }
    }

    /**
     * Instantiates a new mover server.
     *
     * @param starter
     *            the starter
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     * @throws InstanceAlreadyExistsException
     *             the instance already exists exception
     * @throws MBeanRegistrationException
     *             the MBean registration exception
     * @throws NotCompliantMBeanException
     *             the not compliant m bean exception
     * @throws MalformedObjectNameException
     *             the malformed object name exception
     * @throws InstanceNotFoundException
     *             the instance not found exception
     * @throws ConnectionException
     *             the connection exception
     */
    public MoverServer(final Starter starter)
            throws IOException, InstanceAlreadyExistsException, MBeanRegistrationException, NotCompliantMBeanException,
            MalformedObjectNameException, InstanceNotFoundException, ConnectionException {
        super(starter);
        passwordProbe = MoverPasswordProbe.configured(getRoot(), Cnf.has("MasterServer")
                ? MoverPasswordEnvelope.Route.DIRECT_RMI : MoverPasswordEnvelope.Route.CONTINENTAL_HTTPS);
        if (Cnf.at("PasswordDelivery", "trackLegacySessions", false) && passwordProbe == null) {
            throw new IOException("Legacy session tracking requires configured password probe identity keys");
        }
        legacySessions = MoverLegacySessions.configured();
        passwordDelivery = passwordProbe != null && Cnf.at("PasswordDelivery", "enabled", false)
                ? passwordProbe.delivery() : null;
        passwordDrain = legacySessions == null ? null : passwordProbe.drain(legacySessions);
        MoverTracing.start(spans -> getMasterProxy().exportTransferSpans(spans), getRoot());
        trafficAccounting.load(trafficAccountingPath);
        _log.info("MoverServer-version: {}", (Supplier<Object>) Version::getFullVersion);
        if (!OPERATIONAL) {
            _log.warn("!!!!! THIS IS NOT AN OPERATIONAL DATA-MOVER !!!!!");
        }
        tokenGenerator = new MoverTokenGenerator(MoverServer.this);
        NativeAuthenticationProvider.setProvider(ecmwf.ecpds.mover.MoverProvider.class);
        if (Cnf.has("MasterServer")) {
            // The DataMover is connected directly to the MasterServer!
            _log.debug("Direct connection to MasterServer requested");
            masterManager = new MasterManager(MoverServer.this, Cnf.at("MasterServer", "host"),
                    Cnf.at("MasterServer", "port", (short) 6601), this);
        } else {
            masterManager = null;
            // The DataMover is connecting with a REST interface so the
            // Monitor messages must be sent as a JSON message to one of the
            // RMI data-mover available!
            MonitorManager.setProvider(
                    (name, service, status, message) -> getMasterProxy().sendMessage(name, service, status, message));
        }
        if (Cnf.at("Server", "ticketRepository", true)) {
            _log.debug("Starting TicketRepository");
            ticketRepository = new TicketRepository("TicketRepository");
            ticketRepository.setTimeOut(Timer.ONE_DAY);
            ticketRepository.start();
        } else {
            ticketRepository = null;
        }
        final var repository = getRepository();
        if (repository != null && java.nio.file.Files
                .isDirectory(java.nio.file.Path.of(repository).resolve(GribFileStore.DIRECTORY))) {
            try {
                gribFiles();
            } catch (final IOException failure) {
                _log.warn("Cannot resume GRIB artifact cleanup", failure);
            }
        }
        if (Cnf.at("Server", "transferRepository", true)) {
            _log.debug("Starting TransferRepository");
            transferRepository = new TransferRepository(MoverServer.this, "TransferRepository");
            transferRepository.start();
        } else {
            transferRepository = null;
        }
        if (Cnf.at("Server", "downloadRepository", true)) {
            _log.debug("Starting DownloadRepository");
            downloadRepository = new DownloadRepository("DownloadRepository");
            downloadRepository.start();
        } else {
            downloadRepository = null;
        }
        trafficAccountingScheduler = new TrafficAccountingScheduler(MoverServer.this);
        trafficAccountingScheduler.start();
        if (Cnf.at("Server", "networkWeatherNegotiation", true)) {
            weatherNegotiationScheduler = new WeatherNegotiationScheduler(MoverServer.this);
            weatherNegotiationScheduler.start();
        } else {
            weatherNegotiationScheduler = null;
        }
        if (Cnf.at("Server", "liveStatsRepository", true)) {
            _log.debug("Starting LiveStatsRepository");
            liveStatsRepository = new LiveStatsRepository(MoverServer.this, "LiveStatsRepository");
            liveStatsRepository.start();
        } else {
            liveStatsRepository = null;
        }
        moverRepository = new MoverRepository(MoverServer.this);
        ectrans = new ECtransContainer(new MoverECtransProvider(MoverServer.this, moverRepository, false));
        try {
            new MBeanManager("ECaccess:service=ECTrans", ectrans);
        } catch (final Exception e) {
            _log.debug(e);
        }
        final var container = getPluginContainer();
        container.loadPlugins();
        container.startPlugins();
        fileCheckerMonitor = new FileCheckerMonitor();
        fileCheckerMonitor.start();
        if (masterManager != null) {
            // Directly connected to the MasterServer!
            masterManager.setStarted(true);
            incomingUsersManagementThread = new IncomingUsersManagementThread(MoverServer.this);
            incomingUsersManagementThread.execute();
        }
    }

    /**
     * Gets the ECproxy plugging listen address and port. This is used by the Master Server to update the
     * "TransferServer" entry in the database when the Mover subscribe. This address and port are used when the Master
     * Server send the address of the allocated Mover to the ecpds command.
     *
     * @return the ECproxyPlugin address and port
     */
    @Override
    public String getECproxyAddressAndPort() {
        final var socketConfig = new SocketConfig("ECproxyPlugin");
        return socketConfig.getPublicAddress() + ":" + socketConfig.getPort();
    }

    /**
     * {@inheritDoc}
     *
     * Lists every network plugin currently loaded in this Data Mover's own JVM, read directly from its own plugin
     * container (no RMI involved on this end - the caller, the Master Server, reaches this over the existing
     * MoverInterface RMI connection).
     */
    @Override
    public List<Map<String, Object>> getNetworkPluginInfos() {
        final List<Map<String, Object>> pluginInfos = new ArrayList<>();
        try {
            for (final var info : getPluginContainer().getPluginInfos()) {
                final Map<String, Object> pluginInfo = new HashMap<>();
                pluginInfo.put("ref", info.getRef());
                pluginInfo.put("name", info.getName());
                final var plugin = getPluginContainer().getPlugin(info.getRef());
                final var status = getPluginContainer().getPluginStatus(info.getRef());
                final List<Integer> ports = plugin != null && "ON".equals(status) ? plugin.getListeningPorts()
                        : List.of();
                pluginInfo.put("port", ports.size() == 1 ? ports.get(0) : null);
                pluginInfo.put("ports", ports);
                pluginInfo.put("status", status);
                pluginInfos.add(pluginInfo);
            }
        } catch (final Throwable t) {
            _log.warn("getNetworkPluginInfos: listing Data Mover plugins", t);
        }
        return pluginInfos;
    }

    /**
     * {@inheritDoc}
     *
     * Deploys a new TLS certificate to this Data Mover. The PKCS#12 bytes are written to the keystore path that the
     * running HttpPlugin already uses, then the HTTP SSL context is hot-reloaded. The FTP/FTPS listeners restart,
     * closing their active sessions. MQTT is also redeployed when present.
     */
    @Override
    public void deployHttpCertificate(final byte[] pkcs12Bytes, final String keystorePassword) throws RemoteException {
        // Deploy to http plugin
        deploy(getPluginContainer().getPlugin("http"), "http", pkcs12Bytes, keystorePassword);
        // Also deploy to mqtt plugin (shares same keystore; requires a restart)
        final var mqtt = getPluginContainer().getPlugin("mqtt");
        if (mqtt != null) {
            try {
                deploy(mqtt, "mqtt", pkcs12Bytes, keystorePassword);
            } catch (final RemoteException e) {
                _log.warn("deployHttpCertificate: mqtt plugin deployment failed (non-fatal): {}", e.getMessage());
            }
        }
        reloadFtpCertificate();
    }

    private static void deploy(final Object plugin, final String ref, final byte[] pkcs12Bytes,
            final String keystorePassword) throws RemoteException {
        if (!(plugin instanceof final HttpCertificateProvider provider)) {
            throw new RemoteException("Plugin '" + ref + "' is not running or does not support certificate deployment");
        }
        try {
            provider.deployCertificate(pkcs12Bytes, keystorePassword);
        } catch (final Exception e) {
            throw new RemoteException("Certificate deployment failed on '" + ref + "': " + e.getMessage(), e);
        }
    }

    /**
     * {@inheritDoc}
     *
     * Hot-reloads the TLS certificate from the keystore file currently on disk on this Data Mover. Also reloads the
     * MQTT plugin if present. FTP/FTPS listeners restart and close their active sessions.
     */
    @Override
    public void reloadHttpCertificate() throws RemoteException {
        reload(getPluginContainer().getPlugin("http"), "http");
        final var mqtt = getPluginContainer().getPlugin("mqtt");
        if (mqtt != null) {
            try {
                reload(mqtt, "mqtt");
            } catch (final RemoteException e) {
                _log.warn("reloadHttpCertificate: mqtt plugin reload failed (non-fatal): {}", e.getMessage());
            }
        }
        reloadFtpCertificate();
    }

    private void reloadFtpCertificate() throws RemoteException {
        if (getPluginContainer().getPlugin("ftp") instanceof final ecmwf.common.ftpd.FtpPlugin ftp) {
            try {
                ftp.reloadCertificate();
            } catch (final Exception e) {
                throw new RemoteException("FTP certificate reload failed", e);
            }
        }
    }

    private static void reload(final Object plugin, final String ref) throws RemoteException {
        if (!(plugin instanceof final HttpCertificateProvider provider)) {
            throw new RemoteException("Plugin '" + ref + "' is not running or does not support certificate reload");
        }
        try {
            provider.reloadCertificate();
        } catch (final Exception e) {
            throw new RemoteException("Certificate reload failed on '" + ref + "': " + e.getMessage(), e);
        }
    }

    /**
     * {@inheritDoc}
     *
     * Returns a JSON-encoded snapshot of the certificate currently loaded in the Data Mover HTTPS server.
     */
    @Override
    public String getHttpCertificateJson() throws RemoteException {
        final var plugin = getPluginContainer().getPlugin("http");
        if (!(plugin instanceof final HttpCertificateProvider provider)) {
            _log.warn(
                    "getHttpCertificateJson: 'http' plugin not found or does not implement HttpCertificateProvider (found: {})",
                    plugin == null ? "null" : plugin.getClass().getName());
            return "{}";
        }
        final var json = provider.buildCertificateJson();
        if ("{}".equals(json)) {
            _log.warn("getHttpCertificateJson: buildCertificateJson() returned empty");
        }
        return json;
    }

    /**
     * _check in progress.
     *
     * @param transfer
     *            the transfer
     *
     * @throws ECtransException
     *             the ectrans exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private void _checkInProgress(final DataTransfer transfer) throws ECtransException, IOException {
        for (var i = 0; i < 5; i++) {
            if (transferRepository.delDataTransfer(i == 4, transfer.getId())) {
                return;
            }
            _log.warn("Try to close transfer {}", transfer.getId());
            closeDataTransfer(transfer);
            try {
                Thread.sleep(Timer.ONE_SECOND);
            } catch (final InterruptedException e) {
            }
        }
        _log.warn("Transfer {} already in progress", transfer.getId());
        throw new ECtransException("Transfer " + transfer.getId() + " already in progress");
    }

    /**
     * Gets the incoming connection ids.
     *
     * @return the incoming connection ids
     */
    @Override
    public String[] getIncomingConnectionIds() {
        return ecmwf.ecpds.mover.MoverProvider.getIncomingConnectionIds();
    }

    /**
     * Gets the incoming connections.
     *
     * @return the incoming connections
     */
    @Override
    public List<IncomingConnection> getIncomingConnections() {
        return ecmwf.ecpds.mover.MoverProvider.getIncomingConnections();
    }

    /**
     * Close incoming connection.
     *
     * @param id
     *            the id
     *
     * @return true, if successful
     */
    @Override
    public boolean closeIncomingConnection(final String id) {
        _log.debug("Closing incoming connections: {}", id);
        final var result = ecmwf.ecpds.mover.MoverProvider.closeIncomingConnection(id);
        // Notify the MasterServer to clear the list!
        if (incomingUsersManagementThread != null) {
            incomingUsersManagementThread.configurableLoopRun();
        }
        return result;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public int invalidatePortalSessionsForUser(final String user) {
        _log.debug("Invalidating portal sessions for user: {}", user);
        return ecmwf.ecpds.mover.MoverProvider.invalidatePortalSessionsForUser(user);
    }

    /**
     * {@inheritDoc}
     *
     * Invalidate a single portal session token in the local cache. Called by the Master when the user logs out on
     * another mover that previously exported the token to this one via cross-mover session migration.
     */
    @Override
    public void invalidatePortalSession(final String token) {
        _log.debug("Invalidating imported portal session token");
        ecmwf.ecpds.mover.MoverProvider.invalidatePortalSession(token);
    }

    /**
     * {@inheritDoc}
     *
     * Serialise a local portal session entry so the Master can migrate it to another mover after a load-balancer
     * failover.
     */
    @Override
    public String resolvePortalSession(final String token) {
        return ecmwf.ecpds.mover.MoverProvider.exportPortalSession(token);
    }

    /**
     * Close all incoming connections.
     */
    @Override
    public void closeAllIncomingConnections() {
        _log.debug("Closing all incoming connections");
        ecmwf.ecpds.mover.MoverProvider.closeAllIncomingConnections();
        // Notify the MasterServer to clear the list!
        if (incomingUsersManagementThread != null) {
            incomingUsersManagementThread.configurableLoopRun();
        }
    }

    /**
     * Publish a notification to the registered MQTT service (if any).
     *
     * @param topic
     *            the topic
     * @param qos
     *            the qos
     * @param expiryInterval
     *            the expiry interval
     * @param contentType
     *            the content type
     * @param clientId
     *            the client id
     * @param payload
     *            the payload
     * @param retain
     *            the retain
     */
    @Override
    public void publishToMQTTBroker(final String topic, final int qos, final long expiryInterval,
            final String contentType, final String clientId, final String payload, final boolean retain) {
        if (mqttInterface != null) {
            mqttInterface.publish(topic, qos, expiryInterval, contentType, clientId, payload, retain);
        }
    }

    /**
     * Remove a retained notification from the MQTT broker.
     *
     * @param topic
     *            the topic
     */
    @Override
    public void removeFromMQTTBroker(final String topic) {
        if (mqttInterface != null) {
            mqttInterface.remove(topic);
        }

    }

    @Override
    public MQTTPublishResult publishToMQTTBrokerConfirmed(final String topic, final int qos, final long expiryInterval,
            final String contentType, final String clientId, final String payload, final boolean retain) {
        final var service = mqttInterface;
        if (service == null) {
            return new MQTTPublishResult("FAILED", "MQTT service is not running on this Mover");
        }
        try {
            return MQTTPublishResult.await(
                    service.publishAsync(topic, qos, expiryInterval, contentType, clientId, payload, retain), 10000);
        } catch (final RuntimeException e) {
            _log.warn("MQTT publication failed for topic {}", topic, e);
            return new MQTTPublishResult("FAILED", "MQTT publish invocation failed: " + e.getClass().getSimpleName());
        }
    }

    /**
     * Get the number of client connected to the MQTT broker.
     *
     * @return the MQTT clients count
     */
    @Override
    public int getMQTTClientsCount() {
        return mqttInterface != null ? mqttInterface.clientsCount() : 0;
    }

    /**
     * Gets the repository.
     *
     * @return the repository
     */
    public static String getRepository() {
        return Cnf.at("ECproxyPlugin", "repository");
    }

    /**
     * Gets the filter generic file.
     *
     * @param file
     *            the file
     * @param filter
     *            the filter
     *
     * @return the generic file
     */
    private static GenericFile _getFilterGenericFile(final GenericFile file, final String filter) {
        return new FileChecker(GenericFile.getGenericFile(file.getParent(),
                file.getName() + "." + filter.toLowerCase().replace(',', '-')));
    }

    /**
     * Gets the root.
     *
     * @return the root
     */
    @Override
    public String getRoot() {
        return Cnf.at("Login", "root", Cnf.at("Login", "hostName"));
    }

    /**
     * Gets the service.
     *
     * @return the service
     */
    @Override
    public String getService() {
        if (Cnf.has("MasterServer")) {
            // The DataMover is connected directly to the MasterServer!
            return "DataMover";
        }
        // The DataMover is connecting with a REST interface!
        return "DataProxy";
    }

    /**
     * Gets the password.
     *
     * @return the password
     */
    @Override
    public String getPassword() {
        return Cnf.at("Login", "password");
    }

    /**
     * Gets the version.
     *
     * @return the version
     */
    @Override
    public String getVersion() {
        return Version.getFullVersion();
    }

    /**
     * Gets the MBean info.
     *
     * @return the MBean info
     */
    @Override
    public MBeanInfo getMBeanInfo() {
        return MBeanManager.addMBeanInfo(super.getMBeanInfo(), "The ECpds MoverServer deals with data transfers",
                new MBeanAttributeInfo[] { new MBeanAttributeInfo("MonitorDebugEnabled", "java.lang.Boolean",
                        "MonitorDebugEnabled: allow debugging the MonitorManager (e.g. Opsview).", true, true, false),
                        new MBeanAttributeInfo("IsMonitorActivated", "java.lang.Boolean",
                                "IsMonitorActivated: whether external monitoring (e.g. Opsview) integration is enabled via configuration.",
                                true, false, false),
                        new MBeanAttributeInfo("IsConnected", "java.lang.Boolean",
                                "IsConnected: connected to the MasterServer.", true, false, false),
                        new MBeanAttributeInfo("Root", "java.lang.String",
                                "Root: this Data Mover's own reference name (hostname), as known to the MasterServer.",
                                true, false, false),
                        new MBeanAttributeInfo("IncomingConnections", "java.lang.String",
                                "IncomingConnections: space-separated IDs of all incoming connections currently open on this Data Mover.",
                                true, false, false),
                        new MBeanAttributeInfo("IncomingConnectionsCount", "java.lang.Integer",
                                "IncomingConnectionsCount: number of incoming connections currently open on this Data Mover.",
                                true, false, false),
                        new MBeanAttributeInfo("SynchronizedCount", "java.lang.Long",
                                "SynchronizedCount: total number of locked-key entries held across all Synchronized lock registries in this JVM (not mover-specific).",
                                true, false, false) },
                new MBeanOperationInfo[] {
                        new MBeanOperationInfo("purgeAllDirectories",
                                "purgeAllDirectories(): remove expired files from all directories",
                                new MBeanParameterInfo[0], "java.lang.Boolean", MBeanOperationInfo.ACTION),
                        new MBeanOperationInfo("closeIncomingConnection",
                                "closeIncomingConnection(id): close incoming connection",
                                new MBeanParameterInfo[] {
                                        new MBeanParameterInfo("id", "java.lang.String", "id to close") },
                                "java.lang.Boolean", MBeanOperationInfo.ACTION),
                        new MBeanOperationInfo("closeAllIncomingConnections",
                                "closeAllIncomingConnections: close all incoming connections",
                                new MBeanParameterInfo[0], "java.lang.Boolean", MBeanOperationInfo.ACTION) });
    }

    /**
     * Sets the attribute.
     *
     * @param name
     *            the name
     * @param value
     *            the value
     *
     * @return true, if successful
     *
     * @throws InvalidAttributeValueException
     *             the invalid attribute value exception
     * @throws MBeanException
     *             the MBean exception
     */
    @Override
    public boolean setAttribute(final String name, final Object value)
            throws InvalidAttributeValueException, MBeanException {
        if ("MonitorDebugEnabled".equals(name)) {
            MonitorManager.setDebug(((Boolean) value));
            return true;
        }
        return super.setAttribute(name, value);
    }

    /**
     * Gets the attribute.
     *
     * @param attributeName
     *            the attribute name
     *
     * @return the attribute
     *
     * @throws AttributeNotFoundException
     *             the attribute not found exception
     * @throws MBeanException
     *             the MBean exception
     */
    @Override
    public Object getAttribute(final String attributeName) throws AttributeNotFoundException, MBeanException {
        try {
            if ("SynchronizedCount".equals(attributeName)) {
                return Synchronized.getSize();
            }
            if ("MonitorDebugEnabled".equals(attributeName)) {
                return MonitorManager.isDebug();
            }
            if ("IsMonitorActivated".equals(attributeName)) {
                return MonitorManager.isActivated();
            }
            if ("Root".equals(attributeName)) {
                return getRoot();
            }
            if ("IncomingConnections".equals(attributeName)) {
                final var result = new StringBuilder();
                for (final String id : getIncomingConnectionIds()) {
                    result.append(result.length() > 0 ? " " : "").append(id);
                }
                return result.toString();
            }
            if ("IncomingConnectionsCount".equals(attributeName)) {
                return getIncomingConnectionIds().length;
            }
            if ("IsConnected".equals(attributeName)) {
                return masterManager != null && masterManager.isConnected();
            }
        } catch (final Exception e) {
            _log.warn("Getting an MBean attribute", e);
            throw new MBeanException(e);
        }
        return super.getAttribute(attributeName);
    }

    /**
     * Invoke.
     *
     * @param operationName
     *            the operation name
     * @param params
     *            the params
     * @param signature
     *            the signature
     *
     * @return the object
     *
     * @throws NoSuchMethodException
     *             the no such method exception
     * @throws MBeanException
     *             the MBean exception
     */
    @Override
    public Object invoke(final String operationName, final Object[] params, final String[] signature)
            throws NoSuchMethodException, MBeanException {
        try {
            if ("purgeAllDirectories".equals(operationName) && signature.length == 0) {
                purge();
                return Boolean.TRUE;
            }
            if ("closeIncomingConnection".equals(operationName) && signature.length == 1
                    && "java.lang.String".equals(signature[0])) {
                return closeIncomingConnection((String) params[0]);
            }
            if ("closeAllIncomingConnections".equals(operationName) && signature.length == 0) {
                closeAllIncomingConnections();
                return Boolean.TRUE;
            }
        } catch (final Exception e) {
            _log.warn("Invoking the {} MBean method", operationName, e);
            throw new MBeanException(e);
        }
        return super.invoke(operationName, params, signature);
    }

    /**
     * Check.
     *
     * @param ticket
     *            the ticket
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public void check(final long ticket) throws RemoteException {
        try {
            // By the time this is called, the actual byte transfer through ECproxyPlugin's ticket-based data
            // channel has already happened (or failed) - this just waits for that already-in-flight/just-finished
            // connection to mark the ticket completed. The data connection itself is bounded by a much shorter
            // socket timeout (ECproxyPlugin's ticketReq(), 60s by default), so this only needs enough margin over
            // that to account for cleanup/scheduling latency - not the 20 minutes it defaulted to before, which
            // just meant a wedged/failed ticket (e.g. no completion signal ever arriving) hung every caller up the
            // chain - the RMI caller, and whatever originally triggered it - for that whole time instead of failing
            // fast.
            ticketRepository.check(ticket, Cnf.at("Other", "ticketWaitDuration", 2 * Timer.ONE_MINUTE));
        } catch (final Throwable t) {
            throw Format.getRemoteException("DataMover=" + getRoot(), t);
        }
    }

    @Override
    public void cancelDownload(final long ticket) throws RemoteException {
        try {
            ticketRepository.removeAfter(ticket, current -> {
                if (current != null && !(current instanceof FileDescriptorTicket)) {
                    throw new IllegalArgumentException("Not a download ticket");
                }
            });
        } catch (final Throwable t) {
            throw Format.getRemoteException("DataMover=" + getRoot(), t);
        }
    }

    /**
     * Size.
     *
     * @param transfer
     *            the transfer
     * @param fileName
     *            the file name
     *
     * @return the long
     *
     * @throws ECtransException
     *             the ectrans exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public long size(final DataTransfer transfer, final String fileName) throws RemoteException {
        return size(transfer, fileName, null);
    }

    private long size(final DataTransfer transfer, final String fileName, final PinnedPassword pinned)
            throws RemoteException {
        final var cookieSet = ThreadService.setCookieIfNotAlreadySet(_getCookie(transfer, "size"));
        try {
            _checkInProgress(transfer);
            final var host = transfer.getHost();
            final var size = new ECtransSize(fileName);
            transferRepository.put(transfer);
            try {
                final var association = host.getName() + "@" + host.getTransferMethodName();
                final var callback = new DefaultCallback(HOST_ECTRANS.getECtransSetup(host.getData()));
                if (pinned == null) {
                    ectrans.syncExec(size, _getCookie(transfer, null), host.getECUserName(), association, null,
                            callback, true);
                } else {
                    ectrans.pinnedPasswordSize(pinnedProvider(host), size, host.getECUserName(), association, callback,
                            pinned.endpoint(), pinned::consume);
                }
            } finally {
                transferRepository.removeValue(transfer);
            }
            return size.getSize();
        } catch (final Throwable t) {
            throw Format.getRemoteException("DataMover=" + getRoot(), t);
        } finally {
            if (cookieSet) {
                ThreadService.removeCookie();
            }
        }
    }

    /**
     * Del.
     *
     * @param transfer
     *            the transfer
     * @param fileName
     *            the file name
     *
     * @throws ECtransException
     *             the ectrans exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public void del(final DataTransfer transfer, final String fileName) throws RemoteException {
        final var cookieSet = ThreadService.setCookieIfNotAlreadySet(_getCookie(transfer, "del"));
        try {
            _checkInProgress(transfer);
            final var host = transfer.getHost();
            transferRepository.put(transfer);
            try {
                ectrans.syncExec(new ECtransDel(fileName, true), _getCookie(transfer, null), host.getECUserName(),
                        host.getName() + "@" + host.getTransferMethodName(), null,
                        new DefaultCallback(HOST_ECTRANS.getECtransSetup(host.getData())), true);
            } finally {
                transferRepository.removeValue(transfer);
            }
        } catch (final Throwable t) {
            throw Format.getRemoteException("DataMover=" + getRoot(), t);
        } finally {
            if (cookieSet) {
                ThreadService.removeCookie();
            }
        }
    }

    /**
     * Filter.
     *
     * @param dataFile
     *            the data file
     * @param remove
     *            the remove
     *
     * @return the data file
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public DataFile filter(final DataFile dataFile, final boolean remove) throws RemoteException {
        try (final var _ = ecmwf.ecpds.master.storage.StorageFileLocks.read(dataFile.getId())) {
            return filterWithStorageLease(dataFile, remove);
        }
    }

    private DataFile filterWithStorageLease(final DataFile dataFile, final boolean remove) throws RemoteException {
        final var cookieSet = ThreadService.setCookieIfNotAlreadySet(_getCookie(dataFile, "filter"));
        try {
            final var filter = StreamManagerImp.getFilters(dataFile.getFilterName(), dataFile.getSize());
            if (!StreamManagerImp.isFiltered(filter)) {
                _log.warn("DataFile {} has no valid filter specified ({})", dataFile.getId(), filter);
                return dataFile;
            }
            final GenericFile in = new FileChecker(GenericFile.getGenericFile(getRepository(), getPath(dataFile)));
            if (!in.exists() || !in.canRead()) {
                throw new FileNotFoundException("File to filter not on DataMover " + getRoot()
                        + " (not replicated yet?): " + in.getAbsolutePath());
            }
            final var out = _getFilterGenericFile(in, filter);
            final var tmp = _getFilterGenericFile(in, filter + ".tmp");
            final var outFileName = out.getAbsolutePath();
            final var tmpFileName = tmp.getAbsolutePath();
            if (tmp.delete()) {
                _log.warn("DataFile {} temporary filtered file removed: {}", dataFile.getId(), tmpFileName);
            }
            if (out.exists()) {
                _log.warn("DataFile {} already filtered: {}", dataFile.getId(), outFileName);
                dataFile.setFilterSize(out.length());
                return dataFile;
            }
            _log.info("Filtering DataFile {} with filter {}: {}", dataFile.getId(), filter, tmpFileName);
            InputStream fis = null;
            OutputStream fos = null;
            var success = false;
            final var fileSize = dataFile.getSize();
            final var checksum = dataFile.getChecksum();
            final var processChecksum = !"none".equalsIgnoreCase(checksum);
            final var originalExpected = Checksum.original(checksum);
            final Checksum.Algorithm algorithm;
            try {
                algorithm = Checksum.getAlgorithm(originalExpected, _algorithm);
            } catch (final java.security.NoSuchAlgorithmException e) {
                throw new IOException("Invalid original checksum", e);
            }
            final var cheksumAlgorithm = algorithm.getName();
            Checksum checksumOriginal = null;
            Checksum checksumFiltered = null;
            dataFile.setChecksum(null);
            var size = 0L;
            try {
                fis = in.getInputStream();
                fos = tmp.getOutputStream();
                if (processChecksum) {
                    _log.debug("Processing {} hash on input (original)", cheksumAlgorithm);
                    try {
                        checksumOriginal = Checksum.getChecksum(algorithm, fis);
                        fis = checksumOriginal.getInputStream();
                    } catch (final Throwable t) {
                        throw new IOException("Cannot initialize original checksum", t);
                    }
                    _log.debug("Processing {} hash on output (filtered)", cheksumAlgorithm);
                    try {
                        checksumFiltered = Checksum.getChecksum(algorithm, fos);
                        fos = checksumFiltered.getOutputStream();
                    } catch (final Throwable t) {
                        throw new IOException("Cannot initialize filtered checksum", t);
                    }
                }
                fos = StreamManagerImp.getFilters(fos, filter, 0);
                size = StreamPlugThread.copy(fos, fis, StreamPlugThread.DEFAULT_BUFF_SIZE);
                fos.close();
                fis.close();
                // Check the integrity of the file
                if (fileSize != size) {
                    // Not the expected size!
                    throw new IOException("Size error (" + fileSize + " != " + size + ")");
                }
                _log.debug("Size is valid");
                final String valueOriginal;
                if (checksumOriginal != null) {
                    valueOriginal = Checksum.format(originalExpected, checksumOriginal.getValue());
                    _log.debug("{}: {} -> {} (original)", cheksumAlgorithm, in.getAbsolutePath(), valueOriginal);
                    if (checksum != null) {
                        // There was already a checksum so let's check if it is
                        // the same (in the form 'checksum' or 'checksum1/filter=checksum2')?
                        if (!originalExpected.equals(valueOriginal)) {
                            // Not the expected checksum!
                            throw new IOException("Checksum error (" + checksum + " != " + valueOriginal + ")");
                        }
                        _log.debug("Checksum valid");
                    } else {
                        // There was not checksum yet so we want to save it!
                        _log.debug("No initial checksum found");
                        dataFile.setChecksum(valueOriginal);
                    }
                } else {
                    valueOriginal = "";
                }
                if (checksumFiltered != null) {
                    final var valueFiltered = Checksum.format(originalExpected, checksumFiltered.getValue());
                    _log.debug("{}: {} -> {} (filtered)", cheksumAlgorithm, outFileName, valueFiltered);
                    final var marker = "/" + filter + "=";
                    final var index = checksum == null ? -1 : checksum.indexOf(marker);
                    if (index >= 0 && !checksum.substring(index + marker.length()).equals(valueFiltered)) {
                        throw new IOException("Filtered checksum error");
                    }
                    dataFile.setChecksum(valueOriginal + "/" + filter + "=" + valueFiltered);
                }
                success = true;
            } catch (final IOException e) {
                _log.warn("Filtering DataFile {}", dataFile.getId(), e);
                throw e;
            } finally {
                if (!success || !tmp.renameTo(outFileName)) {
                    dataFile.setChecksum(checksum);
                    if (!tmp.delete()) {
                        _log.warn("DataFile {} temporary filtered file NOT deleted: {}", dataFile.getId(), tmpFileName);
                    }
                    if (success) {
                        throw new IOException("Couldn't rename temporary file");
                    }
                    StreamPlugThread.closeQuietly(fis);
                    StreamPlugThread.closeQuietly(fos);
                } else {
                    _log.info("DataFile {} filtered: {}{}", dataFile.getId(), outFileName,
                            remove ? " (to be removed)" : "");
                    dataFile.setFilterSize(out.length());
                    if (remove && !out.delete()) {
                        _log.warn("DataFile {} filtered file NOT deleted as requested: {}", dataFile.getId(),
                                outFileName);
                    }
                }
            }
            _log.debug("Filtering completed successfully ({} byte(s))", size);
            return dataFile;
        } catch (final Throwable t) {
            throw Format.getRemoteException("DataMover=" + getRoot(), t);
        } finally {
            if (cookieSet) {
                ThreadService.removeCookie();
            }
        }
    }

    /**
     * Replicate.
     *
     * @param dataFile
     *            the data file
     * @param targetHost
     *            the target host
     * @param hostsForSource
     *            the hosts for source
     *
     * @return the data file
     *
     * @throws ECtransException
     *             the ectrans exception
     * @throws SourceNotAvailableException
     *             the source not available exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public DataFile replicate(final DataFile dataFile, final Host targetHost, final Host[] hostsForSource)
            throws RemoteException {
        try (final var gribLock = GribFileStore.lockFile(dataFile.getId());
                final var _ = ecmwf.ecpds.master.storage.StorageFileLocks.read(dataFile.getId())) {
            return replicateWithStorageLease(dataFile, targetHost, hostsForSource);
        }
    }

    private DataFile replicateWithStorageLease(final DataFile dataFile, final Host targetHost,
            final Host[] hostsForSource) throws RemoteException {
        final var operation = HostOption.BACKUP.equals(targetHost.getType()) ? "backup"
                : HostOption.PROXY.equals(targetHost.getType()) ? "proxy" : "replicate";
        final var cookieSet = ThreadService.setCookieIfNotAlreadySet(_getCookie(dataFile, operation));
        try {
            final var fileName = getPath(dataFile);
            final GenericFile file = new FileChecker(GenericFile.getGenericFile(getRepository(), fileName));
            final var fileSize = dataFile.getSize();
            _log.info("File {} to {} from here to {}", fileName, operation, targetHost.getNickname());
            // Let's check if the original DataFile (e.g. uncompressed) is on the current
            // DataMover? If not we retrieve it from the source if possible!
            if (!file.canRead() || file.length() != fileSize) {
                _log.warn("File to {} not on DataMover: {}", operation, file.getAbsolutePath());
                final var ectransGet = new ECtransInputStream(hostsForSource, dataFile, 0);
                InputStream get = ectransGet;
                try {
                    final var receiveCompletion = ectransGet.receiveCompletion(fileSize);
                    if (Cnf.at("RetrievalInputStream", "buffered", false)) {
                        _log.debug("Using BufferedInputStream for donwload");
                        get = new BufferedInputStream(get);
                    }
                    if (Cnf.at("RetrievalInputStream", "interruptible", false)) {
                        _log.debug("Using InterruptibleInputStream for donwload");
                        get = new InterruptibleInputStream(get);
                    }
                    receiveRetrievedFile(file, get, fileSize, receiveCompletion, dataFile, null, null);
                } finally {
                    StreamPlugThread.closeQuietly(get);
                }
                dataFile.setDownloaded(true);
                if (targetHost.getName().equals(ectransGet.getHost().getName())) {
                    _log.info("No file to {} (already on target)", operation);
                    return dataFile;
                }
            }
            final boolean toFilter;
            if (HostOption.PROXY.equals(targetHost.getType())) {
                // Do we have to compress to the proxy?
                final var setup = HOST_ECTRANS.getECtransSetup(targetHost.getData());
                final String filter;
                // We check the filterpattern against the original filename, this is different
                // from the dissemination host where we check against the target name. However
                // we can only check with the original file name as we don't know about the
                // target here (we might have multiple data transfers for this data file with
                // different target names)!
                if (setup.matches(HOST_ECTRANS_FILTERPATTERN, new File(dataFile.getOriginal()).getName())
                        && fileSize >= setup.getByteSize(HOST_ECTRANS_FILTER_MINIMUM_SIZE).size()) {
                    filter = StreamManagerImp.getFilters(targetHost.getFilterName(), fileSize);
                } else {
                    filter = StreamManager.NONE;
                }
                if (toFilter = StreamManagerImp.isFiltered(filter)) {
                    _log.warn("DataFile {}: force {} (will filter while transfering)", dataFile.getId(), filter);
                    setup.set(HOST_ECTRANS_INITIAL_INPUT_FILTER, filter);
                    setup.set(HOST_ECTRANS_INITIAL_INPUT_SIZE, fileSize);
                    targetHost.setData(setup.getData());
                } else {
                    _log.debug("DataFile {}: no filtering required", dataFile.getId());
                }
            } else {
                // We only compress when we send to a proxy!
                toFilter = false;
                // Is it on the target host already or not?
                try {
                    if (size(targetHost, fileName) == fileSize) {
                        return dataFile;
                    }
                } catch (final IOException e) {
                }
            }
            // Now we process the transmission synchronously!
            final var descriptor = new FileDescriptor(null, dataFile, file, fileSize, 0, -1, null, null);
            try {
                final var put = new ECtransPut(fileName, descriptor, 0, fileSize, toFilter, null);
                final var accountingCallback = new DefaultCallback(HOST_ECTRANS.getECtransSetup(targetHost.getData()));
                accountingCallback.setByteCounter(bytes -> trafficAccounting.add(targetHost.getType(), bytes));
                new ECtransContainer(
                        new MoverECtransProvider(MoverServer.this, new LocalRepository(MoverServer.this, targetHost)),
                        false).syncExec(put, null, targetHost.getECUserName(),
                                targetHost.getName() + "@" + targetHost.getTransferMethodName(), null,
                                accountingCallback, true);
            } finally {
                descriptor.releaseStorageReader();
            }
            _log.info("File {} successfully transmitted on {}", fileName, targetHost.getNickname());
            return dataFile;
        } catch (final Throwable t) {
            throw Format.getRemoteException("DataMover=" + getRoot(), t);
        } finally {
            if (cookieSet) {
                ThreadService.removeCookie();
            }
        }
    }

    /**
     * Gets the mover report.
     *
     * @param proxyHost
     *            the proxy host
     *
     * @return the mover report
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public String getMoverReport(final Host proxyHost) throws RemoteException {
        final var setup = HOST_PROXY.getECtransSetup(proxyHost.getData());
        final var url = setup.getString(HOST_PROXY_HTTP_PROXY_URL);
        final var mover = setup.get(HOST_PROXY_HTTP_MOVER_URL, "https://" + proxyHost.getHost());
        try {
            final var rest = getRESTInterface(url, mover, (int) setup.getDuration(HOST_PROXY_TIMEOUT).toMillis());
            return rest.getMoverReport();
        } catch (final Throwable t) {
            throw Format.getRemoteException("DataMover=" + getRoot(),
                    "Error occurred on remote proxy (proxy=" + url + ",mover=" + mover + ")", t);
        }
    }

    /**
     * Gets the host report.
     *
     * @param proxyHost
     *            the proxy host
     * @param host
     *            the host
     *
     * @return the host report
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public String getHostReport(final Host proxyHost, final Host host) throws RemoteException {
        final var setup = HOST_PROXY.getECtransSetup(proxyHost.getData());
        final var url = setup.getString(HOST_PROXY_HTTP_PROXY_URL);
        final var mover = setup.get(HOST_PROXY_HTTP_MOVER_URL, "https://" + proxyHost.getHost());
        try {
            final var rest = getRESTInterface(url, mover, (int) setup.getDuration(HOST_PROXY_TIMEOUT).toMillis());
            return rest.getHostReport(host);
        } catch (final Throwable t) {
            throw Format.getRemoteException("DataMover=" + getRoot(),
                    "Error occurred on remote proxy (proxy=" + url + ",mover=" + mover + ")", t);
        }
    }

    /**
     * Gets the report.
     *
     * @return the report
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public String getReport() throws RemoteException {
        try {
            return _exec(Cnf.notEmptyStringAt("ReportCommand", "mover", "mover-report"));
        } catch (final Throwable t) {
            throw Format.getRemoteException("DataMover=" + getRoot(), t);
        }
    }

    /**
     * Gets the report.
     *
     * @param host
     *            the host
     *
     * @return the report
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public String getReport(final Host host) throws RemoteException {
        // Load the TransferModule to get the port number!
        try {
            final int port;
            final String listenAddress;
            try {
                final var ectransModule = host.getTransferMethod().getECtransModule();
                final var provider = new MoverECtransProvider(MoverServer.this, new ECproxyRepository(host));
                final var transferModule = provider.loadTransferModule(ectransModule);
                final var setup = new ECtransSetup(ectransModule.getName(), host.getData());
                port = transferModule.getPort(setup);
                listenAddress = setup.get("listenAddress", null);
            } catch (final Throwable t) {
                throw new IOException(
                        "Could not load the " + host.getTransferMethod().getECtransModuleName() + " module", t);
            }
            // Find the command to process the Host report!
            final var c = Cnf.notEmptyStringAt("ReportCommand", "host", "host-report");
            // Let's fill the parameters with the proper values from the Host
            // object!
            final var sb = new StringBuilder(c);
            Format.replaceAll(sb, "$name", host.getName());
            Format.replaceAll(sb, "$method", host.getTransferMethodName());
            Format.replaceAll(sb, "$host", host.getHost());
            Format.replaceAll(sb, "$port", port);
            Format.replaceAll(sb, "$login", host.getLogin());
            Format.replaceAll(sb, "$mail", host.getUserMail());
            Format.replaceAll(sb, "$networkCode", host.getNetworkCode());
            Format.replaceAll(sb, "$networkName", host.getNetworkName());
            Format.replaceAll(sb, "$nickname", host.getNickname());
            Format.replaceAll(sb, "$listenAddress", listenAddress == null ? "" : listenAddress);
            // Remove $passwd placeholder from command — password is passed via env var
            // ECPDS_PASSWD to avoid exposure in the process list.
            Format.replaceAll(sb, "$passwd", "");
            // Build token list for safe execution (no shell interpretation)
            final var cmd = Arrays.stream(sb.toString().trim().split("\\s+")).filter(t -> !t.isEmpty())
                    .collect(java.util.stream.Collectors.toList());
            final var passwd = host.getPasswd();
            final var env = passwd != null && !passwd.isEmpty() ? java.util.Map.of("ECPDS_PASSWD", passwd)
                    : java.util.Collections.<String, String> emptyMap();
            // Run the report! If this Data Mover is running inside a virtualized/user-mode
            // Docker networking stack (e.g. Docker Desktop for macOS/Windows), prepend a
            // warning so the Monitor UI can inform the user that the mtr/traceroute (and
            // "ss"-based socket statistics) results below are not representative of the real
            // network path.
            final var report = _exec(cmd, env);
            return _isVirtualizedNetworkDetected() ? _virtualizedNetworkWarning() + report : report;
        } catch (final Throwable t) {
            throw Format.getRemoteException("DataMover=" + getRoot(), t);
        }
    }

    /** Cached result of {@link #_isVirtualizedNetworkDetected()} (computed once per JVM). */
    private static Boolean _virtualizedNetworkDetected;

    /**
     * Detects whether this Data Mover is running inside a virtualized/user-mode Docker networking stack, such as Docker
     * Desktop for macOS/Windows, which runs containers inside a LinuxKit Linux VM. In that case, the ICMP "TTL
     * Exceeded" replies used by mtr/traceroute are not relayed back into the container beyond the first (docker0/bridge
     * gateway) hop, and "ss"-based TCP socket statistics (rtt/cwnd) reflect the virtualized network path rather than
     * the real one to the remote host. On a native Linux Docker host both work correctly, since containers sit on a
     * real bridge with normal kernel routing.
     * <p>
     * Detection is based on the kernel release reported in {@code /proc/version}, which for a Docker Desktop LinuxKit
     * VM contains the string {@code linuxkit} (e.g. {@code 6.10.14-linuxkit}). The result is computed once and cached,
     * since the kernel does not change while the JVM is running.
     *
     * @return true if a LinuxKit-based virtualized network stack is detected
     */
    private static synchronized boolean _isVirtualizedNetworkDetected() {
        if (_virtualizedNetworkDetected == null) {
            var detected = false;
            try {
                final var version = Files.readString(Path.of("/proc/version"));
                detected = version.toLowerCase().contains("linuxkit");
            } catch (final IOException e) {
                _log.debug("Could not read /proc/version to detect a virtualized network stack", e);
            }
            _virtualizedNetworkDetected = detected;
        }
        return _virtualizedNetworkDetected;
    }

    /**
     * Builds the HTML warning banner prepended to the Host network report when a virtualized network stack is detected
     * (see {@link #_isVirtualizedNetworkDetected()}).
     *
     * @return the warning banner, as an HTML fragment
     */
    private static String _virtualizedNetworkWarning() {
        return "<div style='color:#8a6100;background:#fff8e1;border:1px solid #ffd54f;border-radius:4px;"
                + "padding:6px 10px;margin-bottom:8px;font-family:sans-serif;'>"
                + "<b>&#9888; Limited network diagnostics:</b> this Data Mover appears to be running inside a "
                + "virtualized Docker networking stack (e.g. Docker Desktop for macOS/Windows). The mtr/traceroute "
                + "results below will typically only show the first hop, and TCP socket statistics (\"ss\"-based "
                + "RTT/cwnd) reflect the virtualized network path rather than the real one. Run this Data Mover on "
                + "a native Linux Docker host to get accurate results.</div>\r\n\r\n";
    }

    /**
     * Run a command on the server and return the output (e.g. process a report for a Host from the TransferServer).
     *
     * @param c
     *            the c
     *
     * @return the string
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private static String _exec(final String c) throws IOException {
        // Split config command string into tokens for safe execution (no shell)
        if (c == null || c.isBlank()) {
            throw new IOException("Command is empty");
        }
        final var tokens = Arrays.stream(c.trim().split("\\s+")).filter(t -> !t.isEmpty())
                .collect(java.util.stream.Collectors.toList());
        return _exec(tokens, java.util.Collections.emptyMap());
    }

    private static String _exec(final List<String> cmd, final java.util.Map<String, String> extraEnv)
            throws IOException {
        // Find the command to process the report!
        if (cmd.isEmpty() || !new File(cmd.get(0)).canExecute()) {
            throw new IOException("Command " + (cmd.isEmpty() ? "(empty)" : cmd.get(0)) + " not available");
        }
        final var result = new StringBuilder();
        _log.debug("Starting command: {}", cmd.get(0));
        // The process which starts the command!
        Process process = null;
        BufferedReader stdIn = null;
        BufferedReader stdErr = null;
        final int returnCode;
        try {
            final var pb = new ProcessBuilder(cmd);
            pb.environment().putAll(extraEnv);
            process = pb.start();
            stdIn = new BufferedReader(new InputStreamReader(process.getInputStream()));
            stdErr = new BufferedReader(new InputStreamReader(process.getErrorStream()));
            // Use arrays to hold references to stdIn and stdErr
            final var stdInHolder = new BufferedReader[] { stdIn };
            final var stdErrHolder = new BufferedReader[] { stdErr };
            // Thread to read stdout
            final var outputThread = new Thread(() -> {
                try {
                    String line;
                    while ((line = stdInHolder[0].readLine()) != null) {
                        synchronized (result) {
                            result.append("<font color='green'>").append(line).append("</font>").append("\r\n");
                        }
                    }
                } catch (final IOException e) {
                    _log.error("Error reading stdout", e);
                }
            });
            // Thread to read stderr
            final var errorThread = new Thread(() -> {
                try {
                    String line;
                    while ((line = stdErrHolder[0].readLine()) != null) {
                        synchronized (result) {
                            result.append("<font color='red'>").append(line).append("</font>").append("\r\n");
                        }
                    }
                } catch (final IOException e) {
                    _log.error("Error reading stderr", e);
                }
            });
            outputThread.start();
            errorThread.start();
            // Wait for both threads to finish
            outputThread.join();
            errorThread.join();
            returnCode = process.waitFor();
        } catch (final InterruptedException _) {
            _log.debug("Interrupted while waiting for process completion");
            throw new IOException("Interrupted while waiting");
        } finally {
            StreamPlugThread.closeQuietly(stdIn);
            StreamPlugThread.closeQuietly(stdErr);
            StreamPlugThread.closeQuietly(process);
        }
        _log.debug("Completed with exit code: {}", returnCode);
        // Let's check the return code from the execution!
        if (returnCode != 0) {
            // We are expecting 0 so there was an error while executing the
            // command
            throw new IOException("Unexpected return: " + returnCode);
        }
        // We can now return the result
        return result.toString();
    }

    /**
     * Download.
     *
     * @param dataFile
     *            the data file
     * @param hostForSource
     *            the host for source
     *
     * @return the data file
     *
     * @throws SourceNotAvailableException
     *             the source not available exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public DataFile download(final DataFile dataFile, final Host hostForSource) throws RemoteException {
        dataFile.setRetrievalSizeVerificationBypassed(false);
        try (final var gribLock = GribFileStore.lockFile(dataFile.getId());
                final var trace = MoverTracing.retrieval(dataFile, hostForSource)) {
            try (final var _ = ecmwf.ecpds.master.storage.StorageFileLocks.read(dataFile.getId())) {
                final var result = downloadWithStorageLease(dataFile, hostForSource);
                trace.finish(result, true);
                return result;
            } catch (final RemoteException | RuntimeException | Error e) {
                trace.failed();
                throw e;
            }
        }
    }

    private DataFile downloadWithStorageLease(final DataFile dataFile, final Host hostForSource)
            throws RemoteException {
        final var cookieSet = ThreadService.setCookieIfNotAlreadySet(_getCookie(dataFile, "download"));
        GenericFile file = null;
        try {
            final var fileName = getPath(dataFile);
            file = GenericFile.getGenericFile(getRepository(), fileName);
            if (!OPERATIONAL) {
                if (dataFile.getRetrievalIntegrityMethod() != null || dataFile.getRetrievalIntegrityValue() != null)
                    throw new IOException("Cannot verify notification integrity in simulated retrieval mode");
                // This is NOT an operational mover. First check if we should
                // not simulate an error!
                if (errorsFrequency > 0) {
                    synchronized (errorsSync) {
                        if (errors++ > errorsFrequency) {
                            errors = 0;
                            throw new IOException("Simulated error on download");
                        }
                    }
                }
                // Let's wait to simulate a transfer rate and then return the
                // DataFile to the MasterServer as if the download was
                // successful!
                final var start = System.currentTimeMillis();
                var fileSize = dataFile.getSize();
                if (fileSize == -1) {
                    // This is an Acquisition file and it was a symbolic link so
                    // let's set a random file size between 10B and 10MB!
                    dataFile.setSize(fileSize = 10 * (ThreadLocalRandom.current().nextInt(1024 * 1024) + 1));
                }
                final var delay = Cnf.at("TestModule", "initialDownloadDelay", 15L)
                        + fileSize / Cnf.at("TestModule", "downloadedBytesPerSecond", 1024L * 1024L);
                if (_log.isWarnEnabled()) {
                    _log.warn("Simulating file download: {} (waiting for {} - {})", file.getAbsolutePath(),
                            Format.formatDuration(delay), Format.formatSize(fileSize));
                }
                try {
                    Thread.sleep(delay);
                } catch (final InterruptedException e) {
                }
                final var stop = System.currentTimeMillis();
                dataFile.setRemoteHost(getRoot()); // Generated from here!
                dataFile.setGetHost(getRoot());
                dataFile.setGetTime(new Timestamp(stop));
                dataFile.setGetDuration(stop - start);
                dataFile.setDownloaded(true);
                return dataFile;
            }
            // This is an operational system, let's process the download of the
            // DataFile!
            _log.debug("File to download: {}", file.getAbsolutePath());
            final var integrity = dataFile.getRetrievalIntegrityMethod() == null
                    && dataFile.getRetrievalIntegrityValue() == null ? null
                            : new Integrity(dataFile.getRetrievalIntegrityMethod(),
                                    dataFile.getRetrievalIntegrityValue());
            final var expectedDigest = integrity == null ? null : integrity.newDigest();
            final var ectransIn = new ECtransInputStream(new Host[] { hostForSource }, dataFile, 0);
            final var sourceFileSize = ectransIn.getSourceFileSize();
            InputStream get = ectransIn; // We need to have a standard input stream for buffering and more!
            Checksum checksum = null;
            String checksumValue = null;
            GribFileStore.Receipt gribReceipt = null;
            String cheksumAlgorithm = null;
            final var start = System.currentTimeMillis();
            try {
                final var receiveCompletion = ectransIn.receiveCompletion(sourceFileSize);
                if (Cnf.at("RetrievalInputStream", "buffered", false)) {
                    _log.debug("Using BufferedInputStream for donwload");
                    get = new BufferedInputStream(get);
                }
                if (Cnf.at("RetrievalInputStream", "interruptible", false)) {
                    _log.debug("Using InterruptibleInputStream for donwload");
                    get = new InterruptibleInputStream(get);
                }
                final var downloadAlgorithm = dataFile.isGribDigestRequested() ? Checksum.Algorithm.SHA256 : _algorithm;
                cheksumAlgorithm = downloadAlgorithm.getName();
                if (dataFile.isGribDigestRequested() || !"none".equalsIgnoreCase(dataFile.getChecksum())) {
                    _log.debug("Processing {} hash", cheksumAlgorithm);
                    try {
                        checksum = Checksum.getChecksum(downloadAlgorithm, get);
                        get = checksum.getInputStream();
                    } catch (final Throwable t) {
                        if (dataFile.isGribDigestRequested()) {
                            throw new IOException("Cannot initialize acquired SHA256", t);
                        }
                        _log.warn("Cannot init {}", cheksumAlgorithm, t);
                    }
                }
                if (expectedDigest != null)
                    get = new DigestInputStream(get, expectedDigest);
                final var completed = new StringBuilder("0");
                final long delta;
                if ((delta = Cnf.durationAt("RetrievalInputStream", "monitored", -1)) > 0) {
                    if (_log.isDebugEnabled()) {
                        _log.debug("Using MonitoredInputStream for donwload (delta={})", Format.formatDuration(delta));
                    }
                    get = new MonitoredInputStream(get, delta, new ProgressHandler() {
                        @Override
                        public long getDelay() {
                            return 2 * Timer.ONE_SECOND;
                        }

                        @Override
                        public void update(final ProgressInterface monitor) {
                            final var dataFileId = dataFile.getId();
                            // If the current thread is completed then we don't need
                            // to store the download progress in the repository!
                            if (completed.charAt(0) == '1') {
                                _log.debug("Retrieval for DataFile-{} completed", dataFileId);
                                downloadRepository.removeKey(dataFile);
                                return;
                            }
                            // It is still running!
                            final var progress = downloadRepository.getValue(dataFileId);
                            if (progress != null) {
                                progress.setDuration(monitor.getDuration());
                                progress.setByteSent(monitor.getByteSent());
                            } else {
                                // We need to record it!
                                downloadRepository.put(new DownloadProgress(getRoot(), dataFile.getId(),
                                        dataFile.getSize(), monitor.getDuration(), monitor.getByteSent(), () -> {
                                            // If the receiving is completed
                                            // then no need to interrupt! This
                                            // method is called when the
                                            // Download repository is cleared
                                            // (e.g. when the Data Mover
                                            // disconnect from the Master).
                                            if (completed.charAt(0) == '0') {
                                                _log.debug("Still receiving data (interrupt)");
                                                monitor.closeAndInterruptIfRequired();
                                            } else {
                                                _log.debug("No interrupt required");
                                            }
                                        }));
                            }
                        }
                    });
                }
                if (dataFile.isGribDigestRequested()) {
                    try {
                        gribReceipt = gribFiles().receive(get);
                        get = gribReceipt.stream();
                    } catch (final IOException | RuntimeException failure) {
                        _log.debug("Deferring GRIB indexing for DataFile {}", dataFile.getId(), failure);
                    }
                }
                receiveRetrievedFile(file, get, sourceFileSize, receiveCompletion, dataFile, integrity, expectedDigest);
                if (checksum != null)
                    checksumValue = checksum.getValue();
                if (gribReceipt != null) {
                    try {
                        gribReceipt.complete(file.getFile().toPath(), dataFile.getId(),
                                dataFile.getFileInstance() == null ? -1 : dataFile.getFileInstance(), file.length(),
                                checksumValue);
                    } catch (final IOException | RuntimeException failure) {
                        _log.debug("Deferring GRIB indexing for DataFile {}", dataFile.getId(), failure);
                    }
                }
                completed.setCharAt(0, '1');
            } finally {
                if (gribReceipt != null)
                    StreamPlugThread.closeQuietly(gribReceipt);
                // Let's make sure the download is removed from the download
                // repository and the monitored stream is closed properly!
                StreamPlugThread.closeQuietly(get);
                downloadRepository.removeKey(dataFile);
            }
            // The master is still waiting!
            // TODO: could remove the file on source if
            // dataFile.getDeleteOriginal()
            final var stop = System.currentTimeMillis();
            // Use the downloaded length when the remote size query was skipped or returned an unknown size.
            dataFile.setSize(sourceFileSize != -1 ? sourceFileSize : file.length());
            dataFile.setRetrievalSizeVerificationBypassed(ectransIn.isSizeVerificationBypassed());
            // Let's set all other parameters on the DataFile
            dataFile.setRemoteHost(ectransIn.getRemoteHostName());
            dataFile.setGetHost(getRoot());
            dataFile.setGetTime(new Timestamp(stop));
            dataFile.setGetDuration(stop - start);
            dataFile.setDownloaded(true);
            dataFile.setChecksum(null);
            if (checksum != null) {
                // A Checksum was requested!
                final var value = dataFile.isGribDigestRequested() ? "sha256:" + checksumValue : checksumValue;
                dataFile.setChecksum(value);
                _log.debug("{}: {} -> {}", cheksumAlgorithm, fileName, value);
            }
            _log.debug("Download completed successfully");
            return dataFile;
        } catch (final Throwable t) {
            throw Format.getRemoteException("DataMover=" + getRoot(), t);
        } finally {
            if (cookieSet) {
                ThreadService.removeCookie();
            }
        }
    }

    private void receiveRetrievedFile(final GenericFile file, final InputStream input, final long size,
            final GenericFile.ReceiveCompletion source, final DataFile dataFile, final Integrity integrity,
            final java.security.MessageDigest digest) throws IOException {
        file.receiveFile(input, size, new GenericFile.ReceiveCompletion() {
            @Override
            public void complete() throws IOException {
                source.complete();
                if (integrity != null)
                    integrity.verify(digest.digest());
            }

            @Override
            public void abort() {
                source.abort();
            }

        });
        try {
            invalidateRelatedFiles(dataFile, file, true);
        } catch (final Throwable failure) {
            _log.warn("Couldn't invalidate files related to DataFile {}", dataFile.getId(), failure);
        }
    }

    /**
     * Purge.
     *
     * @param proxyHost
     *            the proxy host
     * @param directories
     *            the directories
     *
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public void purge(final Host proxyHost, final List<ExistingStorageDirectory> directories) {
        _log.info("Request to purge on ProxyHost-{} (found {} existing directories)", proxyHost.getName(),
                directories.size());
        final var setup = HOST_PROXY.getECtransSetup(proxyHost.getData());
        final var url = setup.getString(HOST_PROXY_HTTP_PROXY_URL);
        final var mover = setup.get(HOST_PROXY_HTTP_MOVER_URL, "https://" + proxyHost.getHost());
        try {
            final var rest = getRESTInterface(url, mover, (int) setup.getDuration(HOST_PROXY_TIMEOUT).toMillis());
            rest.purge(directories);
        } catch (final Throwable t) {
            _log.warn("Error occurred on remote proxy (proxy={},mover={})", url, mover, t);
        }
    }

    /**
     * Purge.
     *
     * @param directories
     *            the directories
     *
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public void purge(final List<ExistingStorageDirectory> directories) {
        _log.info("Request to purge (found {} existing directories)", directories.size());
        synchronized (this) {
            if (purgeThread != null && purgeThread.isAlive()) {
                // Make sure we don't have 2 purge running at the same time!
                _log.debug("Previous purge still alive (kill it)");
                purgeThread.stop();
            }
            purgeThread = new PurgeThread(MoverServer.this, directories);
            purgeThread.execute();
        }
    }

    /**
     * Request from the JMX interface.
     */
    public void purge() {
        _log.info("Request to purge all directories");
        synchronized (this) {
            if (purgeThread != null && purgeThread.isAlive()) {
                // Make sure we don't have 2 purge running at the same time!
                _log.debug("Previous purge still alive (kill it)");
                purgeThread.stop();
            }
            purgeThread = new PurgeThread(MoverServer.this);
            purgeThread.execute();
        }
    }

    /**
     * {@inheritDoc}
     *
     * Force a full disk scan, removing any files that are no longer referenced in the database. Called via RMI by the
     * MasterServer after a bulk database deletion (e.g. Purge All Data admin action).
     */
    @Override
    public void purgeAll() {
        _log.info("purgeAll: RMI request to force full disk scan on this data mover");
        purge();
    }

    /**
     * Del.
     *
     * @param proxyHost
     *            the proxy host
     * @param dataFile
     *            the data file
     *
     * @return true, if successful
     *
     * @throws ECtransException
     *             the ectrans exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public boolean del(final Host proxyHost, final DataFile dataFile) throws RemoteException {
        final var cookieSet = ThreadService.setCookieIfNotAlreadySet(_getCookie(dataFile, "del"));
        try {
            final var setup = HOST_PROXY.getECtransSetup(proxyHost.getData());
            final var url = setup.getString(HOST_PROXY_HTTP_PROXY_URL);
            final var mover = setup.get(HOST_PROXY_HTTP_MOVER_URL, "https://" + proxyHost.getHost());
            try {
                final var rest = getRESTInterface(url, mover, (int) setup.getDuration(HOST_PROXY_TIMEOUT).toMillis());
                rest.del(dataFile);
                return true;
            } catch (final Throwable t) {
                _log.warn("Error occurred on remote proxy (proxy={},mover={})", url, mover, t);
            }
            return false;
        } catch (final Throwable t) {
            throw Format.getRemoteException("DataMover=" + getRoot(), t);
        } finally {
            if (cookieSet) {
                ThreadService.removeCookie();
            }
        }
    }

    /**
     * Del.
     *
     * @param dataFile
     *            the data file
     *
     * @return true, if successful
     *
     * @throws ECtransException
     *             the ectrans exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public long inspectStorageReplica(final DataFile dataFile) throws RemoteException {
        try (final var lease = ecmwf.ecpds.master.storage.StorageFileLocks.tryWrite(dataFile.getId())) {
            if (lease == null) {
                return -2;
            }
            synchronized (storageReplicaLock) {
                try {
                    return storageReplicaBytes(dataFile);
                } catch (final IOException e) {
                    throw Format.getRemoteException("Inspect storage replica on " + getRoot(), e);
                }
            }
        }
    }

    private long storageReplicaBytes(final DataFile dataFile) throws IOException {
        if (!OPERATIONAL || dataFile.getFileSystem() == null) {
            throw new IOException("Storage lifecycle requires operational filesystem-backed storage");
        }
        for (final var descriptor : storageReaders.keySet()) {
            if (descriptor.getDataFile().getId() == dataFile.getId()) {
                return -2;
            }
        }
        final GenericFile file = new FileChecker(GenericFile.getGenericFile(getRepository(), getPath(dataFile)));
        if (!file.exists()) {
            return -1;
        }
        if (!file.canRead() || file.length() != dataFile.getSize()) {
            return -2;
        }
        long bytes = file.length();
        final var directory = file.getParentFile();
        final var related = directory.list(new DataFileFilter(file));
        if (related == null) {
            throw new IOException("Cannot list replica directory for DataFile " + dataFile.getId());
        }
        for (final var name : related) {
            final var filtered = GenericFile.getGenericFile(directory, name);
            if (!filtered.getAbsolutePath().equals(file.getAbsolutePath())) {
                bytes = Math.addExact(bytes, filtered.length());
            }
        }
        return bytes;
    }

    @Override
    public long dropStorageReplica(final DataFile dataFile) throws RemoteException {
        try (final var lease = ecmwf.ecpds.master.storage.StorageFileLocks.tryWrite(dataFile.getId())) {
            if (lease == null) {
                return -2;
            }
            synchronized (storageReplicaLock) {
                try {
                    final long bytes = storageReplicaBytes(dataFile);
                    if (bytes < 0) {
                        return bytes;
                    }
                    final GenericFile file = new FileChecker(
                            GenericFile.getGenericFile(getRepository(), getPath(dataFile)));
                    final var directory = file.getParentFile();
                    final var related = directory.list(new DataFileFilter(file));
                    if (related == null) {
                        throw new IOException("Cannot list replica directory for DataFile " + dataFile.getId());
                    }
                    for (final var name : related) {
                        final var filtered = GenericFile.getGenericFile(directory, name);
                        if (!filtered.getAbsolutePath().equals(file.getAbsolutePath()) && !filtered.delete()) {
                            throw new IOException("Cannot remove filtered replica " + filtered.getAbsolutePath());
                        }
                    }
                    if (!file.delete()) {
                        throw new IOException("Cannot remove replica " + file.getAbsolutePath());
                    }
                    _log.info("Storage lifecycle dropped DataFile {} instance={} bytes={}", dataFile.getId(),
                            dataFile.getFileInstance(), bytes);
                    return bytes;
                } catch (final IOException | ArithmeticException e) {
                    throw Format.getRemoteException("Drop storage replica on " + getRoot(), e);
                }
            }
        }
    }

    @Override
    public boolean del(final DataFile dataFile) throws RemoteException {
        if (dataFile.getFileSystem() == null) {
            // There is no file system allocated which means the file was not retrieved on
            // the
            // mover. We can just return true as the file do not need to be deleted anyway.
            _log.debug("DataFile {} has no file instance, nothing to delete", dataFile.getId());
            return true;
        }
        final var cookieSet = ThreadService.setCookieIfNotAlreadySet(_getCookie(dataFile, "del"));
        try {
            GenericFile file = new FileChecker(GenericFile.getGenericFile(getRepository(), getPath(dataFile)));
            final var doNotExists = !file.exists();
            final var deleted = doNotExists || file.delete();
            final var instance = dataFile.getFileInstance();
            if (deleted) {
                _log.info("DataFile {}{}{}{}: {}", dataFile.getId(),
                        instance != null ? " (instance " + instance.intValue() + ")" : "",
                        doNotExists ? " do not exists" : " deleted",
                        dataFile.getArrivedTime() != null
                                ? " (" + Format.formatTime(dataFile.getArrivedTime().getTime()) + ")" : "",
                        file.getAbsolutePath());
            } else {
                _log.warn("DataFile {}{} NOT deleted ({}): {}", dataFile.getId(),
                        instance != null ? " (instance " + instance.intValue() + ")" : "",
                        file.exists() ? "exist" : "not found", file.getAbsolutePath());
            }
            invalidateRelatedFiles(dataFile, file, false);
            var checkDirectory = true;
            for (var i = 0; i < 2 && checkDirectory && (file = file.getParentFile()) != null && file.exists(); i++) {
                final var list = file.list();
                if (list != null && list.length == 0 && (checkDirectory = file.delete())) {
                    _log.info("Directory deleted: {}", file.getAbsolutePath());
                }
            }
            return !OPERATIONAL || deleted;
        } catch (final Throwable t) {
            throw Format.getRemoteException("DataMover=" + getRoot(), t);
        } finally {
            if (cookieSet) {
                ThreadService.removeCookie();
            }
        }
    }

    private void invalidateRelatedFiles(final DataFile dataFile, final GenericFile file, final boolean preserveTarget)
            throws IOException {
        if (dataFile.getFileSystem() == null)
            return;
        final var dir = file.getParentFile();
        if (dir == null || !dir.exists())
            return;
        final var instance = dataFile.getFileInstance();
        final var count = instance == null ? 0 : instance;
        for (var j = 0; j <= count; j++) {
            final GenericFile currentFile = new FileChecker(
                    GenericFile.getGenericFile(getRepository(), getPath(dataFile, j == 0 ? null : j)));
            final var ls = dir.list(new DataFileFilter(currentFile));
            if (ls != null) {
                for (final String fileName : ls) {
                    final GenericFile related = new FileChecker(GenericFile.getGenericFile(dir, fileName));
                    if (preserveTarget && related.getAbsolutePath().equals(file.getAbsolutePath()))
                        continue;
                    if (related.delete())
                        _log.info("File related to DataFile {} deleted: {}", dataFile.getId(),
                                related.getAbsolutePath());
                    else
                        _log.warn("File related to DataFile {} NOT deleted ({}): {}", dataFile.getId(),
                                related.exists() ? "exist" : "not found", related.getAbsolutePath());
                }
            }
        }
    }

    /**
     * Sets the ectrans setup.
     *
     * @param callBack
     *            the call back
     * @param dataFile
     *            the data file
     * @param filter
     *            the filter
     * @param size
     *            the size
     */
    private static void _setECtransSetup(final MoverCallback callBack, final DataFile dataFile, final String filter,
            final long size) {
        final var setup = callBack.getECtransSetup();
        setup.set(HOST_ECTRANS_INITIAL_INPUT_FILTER, filter);
        setup.set(HOST_ECTRANS_INITIAL_INPUT_SIZE, size);
        callBack.setFileSize(filter, size);
        // TODO: If the md5 sum is available then we should set it here:
        // -----------------------------------------------
        // final String md5 = dataFile.getChecksum();
        // if (md5 != null)
        // setup.set(COMMON_ECTRANS_INITIAL_INPUT_MD5, md5);
        // -----------------------------------------------
        // However we cannot use the dataFile checksum as it might not be md5!
    }

    /**
     * Puts the.
     *
     * @param hostsForSource
     *            the hosts for source
     * @param transfer
     *            the transfer
     * @param targetName
     *            the target name
     * @param localPosn
     *            the local posn
     * @param remotePosn
     *            the remote posn
     *
     * @return the data transfer
     *
     * @throws ECtransException
     *             the ectrans exception
     * @throws SourceNotAvailableException
     *             the source not available exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public DataTransfer put(final Host[] hostsForSource, final DataTransfer transfer, final String targetName,
            final long localPosn, final long remotePosn) throws RemoteException {
        return put(hostsForSource, transfer, targetName, localPosn, remotePosn, null);
    }

    private DataTransfer put(final Host[] hostsForSource, final DataTransfer transfer, final String targetName,
            final long localPosn, final long remotePosn, final PinnedPassword pinned) throws RemoteException {
        final var cookieSet = ThreadService.setCookieIfNotAlreadySet(_getCookie(transfer, "put"));
        MoverCallback callBack = null;
        final var trace = MoverTracing.execution(transfer);
        var submitted = false;
        try {
            _checkInProgress(transfer);
            final var proxyHost = transfer.getProxyHost();
            if (pinned == null && masterManager != null && proxyHost != null) {
                if (proxyHost.getActive()) {
                    // The DataTransfer was transmitted to a ProxyHost so we
                    // have to check if we cannot send the DataTransfer from
                    // this ProxyHost instead? We know we are not on a ProxyHost
                    // already because we have an RMI interface defined to the
                    // MasterServer!
                    final var setup = HOST_PROXY.getECtransSetup(proxyHost.getData());
                    final var url = setup.getString(HOST_PROXY_HTTP_PROXY_URL);
                    final var mover = setup.get(HOST_PROXY_HTTP_MOVER_URL, "https://" + proxyHost.getHost());
                    final int modulo = setup.getInteger(HOST_PROXY_MODULO);
                    // Did we have too many retries on the Proxy? If not then
                    // let's send the request, otherwise we try to transmit the
                    // file from the current DataMover!
                    if (transfer.getStartCount() % modulo > 0) {
                        // We are not on the ProxyHost yet so we can call the
                        // REST interface to it!
                        _log.debug("Trying on remote proxy (proxy={},mover={})", url, mover);
                        try {
                            final var rest = getRESTInterface(url, mover,
                                    (int) setup.getDuration("timeout", Duration.ofSeconds(10)).toMillis());
                            final var moverName = rest.put(transfer, targetName, localPosn, remotePosn);
                            // This is to inform the MasterServer that the
                            // DataTransfer has been launched on a ProxyHost!
                            transfer.setMoverName(moverName);
                            return transfer;
                        } catch (final Throwable t) {
                            // Error occurred on remote proxy!
                            _log.warn(
                                    "Error occurred on remote proxy (proxy={},mover={}) - will use current DataMover instead",
                                    url, mover, t);
                        }
                    } else {
                        // Too many retries on remote proxy!
                        _log.warn(
                                "Too many retries on remote proxy (proxy={},mover={}) - will use current DataMover instead",
                                url, mover);
                    }
                } else {
                    // Remote proxy not activated!
                    _log.warn("Remote proxy not active - will use current DataMover instead");
                }
            } else {
                _log.debug("Use current DataMover");
            }
            final var host = transfer.getHost();
            final var dataFile = transfer.getDataFile();
            if (!dataFile.getDownloaded()) {
                _log.warn("DataFile not yet imported: will use source hosts");
            }
            GenericFile file = dataFile.getFileSystem() == null ? null
                    : new FileChecker(GenericFile.getGenericFile(getRepository(), getPath(dataFile)));
            var size = dataFile.getSize();
            callBack = new MoverCallback(MoverServer.this, transfer, targetName, trace);
            if (pinned != null) {
                transfer.setPasswordDeliveryReceipt(null);
                callBack.setConfirmedPasswordDelivery(successful -> {
                    try {
                        transfer.setPasswordDeliveryReceipt(passwordDelivery.successful(pinned.host(), pinned.nonce(),
                                pinned.delivery(), successful));
                    } catch (final IOException _) {
                        _log.warn("Could not certify password delivery for transfer {}", transfer.getId());
                    }
                });
            }
            final var setup = HOST_ECTRANS.getECtransSetup(host.getData());
            // Do we have to compress the file?
            final String filter;
            if (setup.matches(HOST_ECTRANS_FILTERPATTERN, new File(dataFile.getOriginal()).getName())
                    && size >= setup.getByteSize(HOST_ECTRANS_FILTER_MINIMUM_SIZE).size()) {
                filter = StreamManagerImp.getFilters(host.getFilterName(), size);
            } else {
                filter = StreamManager.NONE;
            }
            var toFilter = StreamManagerImp.isFiltered(filter);
            var useFilteredFile = false;
            if (toFilter) {
                if (file != null) {
                    // Try to reuse an existing compressed file
                    final var tmp1 = _getFilterGenericFile(file, StreamManagerImp.getExtension(filter).substring(1));
                    final var tmp = tmp1.exists() ? tmp1 : _getFilterGenericFile(file, filter);
                    if (tmp.canRead()) {
                        // The compressed file exists!
                        toFilter = false;
                        if (setup.getBoolean(HOST_ECTRANS_CHECKFILTERSIZE) && tmp.length() >= size) {
                            _log.info("DataFile {} SMALLER than compressed file: use original file", dataFile.getId());
                        } else {
                            _log.info("DataFile {}: use {} file", dataFile.getId(), filter);
                            _setECtransSetup(callBack, dataFile, filter, size = tmp.length());
                            useFilteredFile = true;
                            file = tmp;
                        }
                    } else {
                        // Compress on the fly (filesystem present but no usable compressed file)
                        _log.warn("DataFile {}: {} file not found/readable (will filter while transferring) - {}",
                                dataFile.getId(), filter, tmp.getAbsolutePath());
                        _setECtransSetup(callBack, dataFile, filter, size);
                    }
                } else {
                    // Compress on the fly (no filesystem-backed file)
                    _log.warn("DataFile {}: {} file not on filesystem (will filter while transferring)",
                            dataFile.getId(), filter);
                    _setECtransSetup(callBack, dataFile, filter, size);
                }
            }
            var inputFilter = StreamManager.NONE;
            if (file != null && !useFilteredFile && !file.exists()) {
                // The original Data File is not there! e.g. we could be on a remote data mover
                // and the file might only exists in one of its compressed form?
                var found = false;
                for (final String mode : StreamManager.modes) {
                    if (found) {
                        break;
                    }
                    if (!StreamManager.NONE.equals(mode)) {
                        // The file could have the normal or full extension (e.g. bz2 or lbzip2)?
                        for (final GenericFile tmp : Arrays.asList(
                                _getFilterGenericFile(file, StreamManagerImp.getExtension(mode).substring(1)),
                                _getFilterGenericFile(file, mode))) {
                            if (tmp.exists()) { // We found one source!
                                _log.info("DataFile {}: use {} file", dataFile.getId(), mode);
                                if (filter.equals(mode)) {
                                    // We found the file with the requested compression!
                                    _setECtransSetup(callBack, dataFile, filter, size = tmp.length());
                                    useFilteredFile = true;
                                    toFilter = false;
                                } else {
                                    // This is different from the requested compression, so we will have to
                                    // uncompress on the fly!
                                    _log.debug("Different from requested compression ({})", filter);
                                    inputFilter = mode;
                                }
                                file = tmp;
                                found = true;
                                break;
                            }
                        }
                    }
                }
            }
            // Now let's process the transmission!
            transferRepository.put(transfer);
            var successful = false;
            try {
                final var descriptor = new FileDescriptor(hostsForSource, dataFile, file, size, localPosn, -1,
                        useFilteredFile ? filter : null, inputFilter);
                callBack.setFileDescriptor(descriptor);
                final var connectOptions = transfer.getConnectOptions();
                _log.debug("ConnectOptions for {}: {}", targetName, connectOptions);
                // If connectOptions is empty let's add "ectransAction=put" to allow the
                // transfer module to set the socket statistics if requested
                final var action = new ECtransPut(targetName, descriptor, remotePosn, size, toFilter, callBack);
                final var association = host.getName() + "@" + host.getTransferMethodName();
                final var options = new Options(connectOptions != null ? connectOptions : "ectransAction=put", ";\n");
                if (pinned == null) {
                    ectrans.asyncExec(action, _getCookie(transfer, null), host.getECUserName(), association, null,
                            options, callBack);
                } else {
                    ectrans.asyncPinnedPasswordPut(pinnedProvider(host), action, host.getECUserName(), association,
                            options, callBack, pinned.endpoint(), pinned::consume);
                }
                transfer.setMoverName(getRoot());
                transfer.setComment("Trying from " + (masterManager != null ? "DataMover=" + getRoot() : "Proxy Host="
                        + transfer.getProxyHostName() + " (" + transfer.getProxyHost().getNickname() + ")"));
                successful = true;
                submitted = true;
                return transfer;
            } finally {
                if (!successful) {
                    _log.warn("Transfer {} not submitted (removed from repository)", transfer.getId());
                    transferRepository.removeValue(transfer);
                }
            }
        } catch (final Throwable t) {
            trace.failed();
            if (callBack != null) {
                callBack.captureWeather(null, false);
            }
            throw Format.getRemoteException("DataMover=" + getRoot(), t);
        } finally {
            if (!submitted) {
                trace.close();
            }
            if (cookieSet) {
                ThreadService.removeCookie();
            }
        }
    }

    /**
     * Allow getting a ProxySocket to upload a file on a target host. This method should be used only when the file is
     * to be uploaded from a different data mover than the current one.
     *
     * @param host
     *            the host
     * @param target
     *            the target
     * @param remotePosn
     *            the remote posn
     * @param size
     *            the size
     *
     * @return the proxy socket
     *
     * @throws ECtransException
     *             the ectrans exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public ProxySocket put(final Host host, final String target, final long remotePosn, final long size)
            throws RemoteException {
        try {
            final var repository = new ECproxyRepository(host);
            final var ticket = getTicketRepository().add(new ECaccessTicket(repository, ECaccessTicket.INPUT));
            new ECtransContainer(new MoverECtransProvider(MoverServer.this, repository), false).asyncExec(
                    new ECtransPut(target, ticket, remotePosn, size), null, host.getECUserName(),
                    host.getName() + "@" + host.getTransferMethodName(), null,
                    new ECproxyCallback(ticket, host.getData()));
            final var socketConfig = new SocketConfig("ECproxyPlugin");
            return new ProxySocket(ticket.getId(), socketConfig.getPublicAddress(), socketConfig.getPort(), true);
        } catch (final Throwable t) {
            throw Format.getRemoteException("DataMover=" + getRoot(), t);
        }
    }

    /**
     * Allow getting a ProxySocket to retrieve a file on a target host. This method should be used only when the file is
     * to be retrieved from a different data mover than the current one.
     *
     * @param host
     *            the host
     * @param source
     *            the source
     * @param remotePosn
     *            the remote posn
     * @param removeOriginal
     *            the remove original
     *
     * @return the proxy socket
     *
     * @throws ECtransException
     *             the ectrans exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public ProxySocket get(final Host host, final String source, final long remotePosn, final boolean removeOriginal)
            throws RemoteException {
        try {
            final var repository = new ECproxyRepository(host);
            final var ticket = getTicketRepository().add(new ECaccessTicket(repository, ECaccessTicket.OUTPUT));
            new ECtransContainer(new MoverECtransProvider(MoverServer.this, repository), false).asyncExec(
                    new ECtransGet(source, ticket, remotePosn, removeOriginal), null, host.getECUserName(),
                    host.getName() + "@" + host.getTransferMethodName(), null,
                    new ECproxyCallback(ticket, host.getData()));
            final var socketConfig = new SocketConfig("ECproxyPlugin");
            return new ProxySocket(ticket.getId(), socketConfig.getPublicAddress(), socketConfig.getPort(), true);
        } catch (final Throwable t) {
            throw Format.getRemoteException("DataMover=" + getRoot(), t);
        }
    }

    /**
     * Allow providing an output stream to retrieve a file. This method should only be used when it is called from the
     * current data mover. The retrieval is done asynchronously. If the retrieval fail then the provided Output Stream
     * is closed.
     *
     * @param out
     *            the output stream
     * @param host
     *            the host
     * @param source
     *            the source
     * @param remotePosn
     *            the remote posn
     * @param dataFile
     *            the data file
     *
     * @return the ecproxy callback for checking the outcome of the transmission
     *
     * @throws ECtransException
     *             the ectrans exception
     */
    public ECproxyCallback get(final OutputStream out, final Host host, final String source, final long remotePosn,
            final DataFile dataFile) throws ECtransException {
        return get(out, host, source, remotePosn, dataFile,
                dataFile == null ? null : dataFile.getRetrievalWeatherContext());
    }

    ECproxyCallback get(final OutputStream out, final Host host, final String source, final long remotePosn,
            final DataFile dataFile, final DataFile.RetrievalWeatherContext context) throws ECtransException {
        final var deleteOriginal = dataFile != null && dataFile.getDeleteOriginal();
        final var ecproxyCallback = new ECproxyCallback(new ECaccessTicket(ECaccessTicket.OUTPUT), host.getData(), out);
        if (context != null && HostOption.ACQUISITION.equals(host.getType()) && weatherNegotiationScheduler != null) {
            try {
                ecproxyCallback.weather = weatherNegotiationScheduler.capture.start(context.transferId(),
                        context.destination(), host.getName() == null && dataFile != null
                                ? dataFile.getHostForAcquisitionName() : host.getName(),
                        host.getHost(), host.getTransferMethodName(), "ACQUISITION");
            } catch (final RuntimeException e) {
                _log.warn("Network Weather could not freeze retrieval scope for transfer {}", context.transferId(), e);
            }
        }
        ecproxyCallback.setByteCounter(
                bytes -> trafficAccounting.add(host.getType() != null ? host.getType() : HostOption.PROXY, bytes));
        new ECtransContainer(new MoverECtransProvider(MoverServer.this, new StreamRepository(host, out)), false)
                .asyncExec(new ECtransGet(source, null, remotePosn, deleteOriginal), null, host.getECUserName(),
                        host.getName() + "@" + host.getTransferMethodName(), null,
                        HostOption.ACQUISITION.equals(host.getType()) ? new Options("ectransAction=get", ";\n") : null,
                        ecproxyCallback);
        return ecproxyCallback;
    }

    /**
     * Gets the.
     *
     * @param dataFile
     *            the data file
     * @param hostForSource
     *            the host for source
     * @param remotePosn
     *            the remote posn
     *
     * @return the proxy socket
     *
     * @throws SourceNotAvailableException
     *             the source not available exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public ProxySocket get(final DataFile dataFile, final Host hostForSource, final long remotePosn)
            throws RemoteException {
        try {
            return get(dataFile, new Host[] { hostForSource }, remotePosn, -1);
        } catch (final Throwable t) {
            throw Format.getRemoteException("DataMover=" + getRoot(), t);
        }
    }

    /**
     * Gets the.
     *
     * @param dataFile
     *            the data file
     * @param hostsForSource
     *            the hosts for source
     * @param remotePosn
     *            the remote posn
     * @param length
     *            the length
     *
     * @return the proxy socket
     *
     * @throws SourceNotAvailableException
     *             the source not available exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public ProxySocket get(final DataFile dataFile, final Host[] hostsForSource, final long remotePosn,
            final long length) throws RemoteException {
        final var cookieSet = ThreadService.setCookieIfNotAlreadySet(_getCookie(dataFile, "get"));
        try {
            final GenericFile file = dataFile.getFileSystem() == null ? null
                    : new FileChecker(GenericFile.getGenericFile(getRepository(), getPath(dataFile)));
            final var descriptor = new FileDescriptor(hostsForSource, dataFile, file, dataFile.getSize(), remotePosn,
                    length, null, null);
            final var ticket = getTicketRepository().add(new FileDescriptorTicket(descriptor));
            final var socketConfig = new SocketConfig("ECproxyPlugin");
            return new ProxySocket(ticket.getId(), socketConfig.getPublicAddress(), socketConfig.getPort(), true);
        } catch (final Throwable t) {
            throw Format.getRemoteException("DataMover=" + getRoot(), t);
        } finally {
            if (cookieSet) {
                ThreadService.removeCookie();
            }
        }
    }

    /**
     * Size.
     *
     * @param host
     *            the host
     * @param source
     *            the source
     *
     * @return the long
     *
     * @throws ECtransException
     *             the ectrans exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public long size(final Host host, final String source) throws RemoteException {
        try {
            final var size = new ECtransSize(source);
            new ECtransContainer(new MoverECtransProvider(MoverServer.this, new ECproxyRepository(host)), false)
                    .syncExec(size, null, host.getECUserName(), host.getName() + "@" + host.getTransferMethodName(),
                            null, new DefaultCallback(HOST_ECTRANS.getECtransSetup(host.getData())), true);
            return size.getSize();
        } catch (final Throwable t) {
            throw Format.getRemoteException("DataMover=" + getRoot(), t);
        }
    }

    /**
     * List as string array.
     *
     * @param host
     *            the host
     * @param directory
     *            the directory
     * @param pattern
     *            the pattern
     *
     * @return the string[]
     *
     * @throws ECtransException
     *             the ectrans exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public String[] listAsStringArray(final Host host, final String directory, final String pattern)
            throws RemoteException {
        try {
            final var list = new ECtransList(directory, pattern, true);
            new ECtransContainer(new MoverECtransProvider(MoverServer.this, new ECproxyRepository(host)), false)
                    .syncExec(list, null, host.getECUserName(), host.getName() + "@" + host.getTransferMethodName(),
                            null, new DefaultCallback(HOST_ECTRANS.getECtransSetup(host.getData())), true);
            return list.getListAsStringArray();
        } catch (final Throwable t) {
            throw Format.getRemoteException("DataMover=" + getRoot(), t);
        }
    }

    /**
     * List as byte array.
     *
     * @param host
     *            the host
     * @param directory
     *            the directory
     * @param pattern
     *            the pattern
     * @param synchronous
     *            the synchronous
     *
     * @return the remote input stream
     *
     * @throws ECtransException
     *             the ectrans exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public RemoteInputStream listAsByteArray(final Host host, final String directory, final String pattern,
            final boolean synchronous) throws RemoteException {
        try {
            final var container = new ECtransContainer(
                    new MoverECtransProvider(MoverServer.this, new ECproxyRepository(host)), false);
            final InputStream in;
            if (synchronous) {
                // We are sending back the result AFTER the exec is completed. This is GZipped!
                final var list = new ECtransList(directory, pattern, false);
                container.syncExec(list, null, host.getECUserName(),
                        host.getName() + "@" + host.getTransferMethodName(), null,
                        new DefaultCallback(HOST_ECTRANS.getECtransSetup(host.getData())), true);
                in = new ByteArrayInputStream(list.getListAsByteArray());
            } else {
                // We are sending back the result BEFORE the exec is completed. This is
                // not compressed!
                final var out = new PipedOutputStream();
                container.asyncExec(new ECtransList(directory, pattern, out), null, host.getECUserName(),
                        host.getName() + "@" + host.getTransferMethodName(), null,
                        new DefaultCallback(HOST_ECTRANS.getECtransSetup(host.getData())));
                in = new PipedInputStream(out, StreamPlugThread.DEFAULT_BUFF_SIZE);
            }
            return new RemoteInputStreamImp(in);
        } catch (final Throwable t) {
            throw Format.getRemoteException("DataMover=" + getRoot(), t);
        }
    }

    /**
     * Execute.
     *
     * @param script
     *            the script
     *
     * @return the remote input stream
     *
     * @throws ScriptException
     *             the script exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public RemoteInputStream execute(final String script) throws RemoteException {
        try {
            final var value = ScriptManager.exec(String.class, ScriptManager.JS, script);
            final var out = new ByteArrayOutputStream();
            final var gzip = new GZIPOutputStream(out, Deflater.BEST_COMPRESSION);
            gzip.write(value.getBytes());
            gzip.close();
            return new RemoteInputStreamImp(new ByteArrayInputStream(out.toByteArray()));
        } catch (final Throwable t) {
            throw Format.getRemoteException("DataMover=" + getRoot(), t);
        }
    }

    /**
     * {@inheritDoc}
     *
     * Fetch the raw content of a remote URL/path via the host's configured ECtrans module. Uses the same
     * ECtransContainer/StreamRepository path as production file retrieval.
     */
    @Override
    public String fetchUrlContent(final Host host, final String source, final int maxBytes) throws RemoteException {
        try {
            final var rawOut = new ByteArrayOutputStream();
            final var limitedOut = new OutputStream() {
                private int _written = 0;
                private boolean _truncated = false;

                @Override
                public void write(final int b) throws IOException {
                    if (_written < maxBytes) {
                        rawOut.write(b);
                        _written++;
                    } else if (!_truncated) {
                        rawOut.write("\n[... truncated ...]".getBytes(StandardCharsets.UTF_8));
                        _truncated = true;
                    }
                }

                @Override
                public void write(final byte[] b, final int off, final int len) throws IOException {
                    if (_truncated)
                        return;
                    final var canWrite = Math.min(len, maxBytes - _written);
                    if (canWrite > 0) {
                        rawOut.write(b, off, canWrite);
                        _written += canWrite;
                    }
                    if (_written >= maxBytes && !_truncated) {
                        rawOut.write("\n[... truncated ...]".getBytes(StandardCharsets.UTF_8));
                        _truncated = true;
                    }
                }
            };
            new ECtransContainer(new MoverECtransProvider(MoverServer.this, new StreamRepository(host, limitedOut)),
                    false).syncExec(new ECtransGet(source, null, 0L, false), null, host.getECUserName(),
                            host.getName() + "@" + host.getTransferMethodName(), null, true);
            return rawOut.toString(StandardCharsets.UTF_8);
        } catch (final Throwable t) {
            throw Format.getRemoteException("DataMover=" + getRoot(), t);
        }
    }

    /**
     * Del.
     *
     * @param host
     *            the host
     * @param source
     *            the source
     *
     * @throws ECtransException
     *             the ectrans exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public void del(final Host host, final String source) throws RemoteException {
        try {
            new ECtransContainer(new MoverECtransProvider(MoverServer.this, new ECproxyRepository(host)), false)
                    .syncExec(new ECtransDel(source), null, host.getECUserName(),
                            host.getName() + "@" + host.getTransferMethodName(), null,
                            new DefaultCallback(HOST_ECTRANS.getECtransSetup(host.getData())), true);
        } catch (final Throwable t) {
            throw Format.getRemoteException("DataMover=" + getRoot(), t);
        }
    }

    /**
     * Mkdir.
     *
     * @param host
     *            the host
     * @param dir
     *            the dir
     *
     * @throws ECtransException
     *             the ectrans exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public void mkdir(final Host host, final String dir) throws RemoteException {
        try {
            new ECtransContainer(new MoverECtransProvider(MoverServer.this, new ECproxyRepository(host)), false)
                    .syncExec(new ECtransMkdir(dir), null, host.getECUserName(),
                            host.getName() + "@" + host.getTransferMethodName(), null,
                            new DefaultCallback(HOST_ECTRANS.getECtransSetup(host.getData())), true);
        } catch (final Throwable t) {
            throw Format.getRemoteException("DataMover=" + getRoot(), t);
        }
    }

    /**
     * Rmdir.
     *
     * @param host
     *            the host
     * @param dir
     *            the dir
     *
     * @throws ECtransException
     *             the ectrans exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public void rmdir(final Host host, final String dir) throws RemoteException {
        try {
            new ECtransContainer(new MoverECtransProvider(MoverServer.this, new ECproxyRepository(host)), false)
                    .syncExec(new ECtransRmdir(dir), null, host.getECUserName(),
                            host.getName() + "@" + host.getTransferMethodName(), null,
                            new DefaultCallback(HOST_ECTRANS.getECtransSetup(host.getData())), true);
        } catch (final Throwable t) {
            throw Format.getRemoteException("DataMover=" + getRoot(), t);
        }
    }

    /**
     * Move.
     *
     * @param host
     *            the host
     * @param source
     *            the source
     * @param target
     *            the target
     *
     * @throws ECtransException
     *             the ectrans exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public void move(final Host host, final String source, final String target) throws RemoteException {
        try {
            new ECtransContainer(new MoverECtransProvider(MoverServer.this, new ECproxyRepository(host)), false)
                    .syncExec(new ECtransMove(source, target), null, host.getECUserName(),
                            host.getName() + "@" + host.getTransferMethodName(), null,
                            new DefaultCallback(HOST_ECTRANS.getECtransSetup(host.getData())), true);
        } catch (final Throwable t) {
            throw Format.getRemoteException("DataMover=" + getRoot(), t);
        }
    }

    /**
     * Close.
     *
     * @param transfer
     *            the transfer
     *
     * @return true, if successful
     *
     * @throws ECtransException
     *             the ectrans exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    public boolean closeDataTransfer(final DataTransfer transfer) throws IOException {
        return closeDataTransfer(transfer, false);
    }

    private boolean closeDataTransfer(final DataTransfer transfer, final boolean cancellationRequested)
            throws IOException {
        final var cookieSet = ThreadService.setCookieIfNotAlreadySet(_getCookie(transfer, "close"));
        try {
            // We first try to stop it on the current DataMover, just in case it
            // couldn't be started on the remote proxy (this is fast)!
            final var host = transfer.getHost();
            final var startCount = transfer.getStartCount();
            for (var i = startCount; i >= 1; i--) {
                final var id = _getCookie(transfer, i, null);
                if (ectrans.close(id, host.getECUserName(), host.getName() + "@" + host.getTransferMethodName(), null,
                        cancellationRequested)) {
                    _log.info("Transfer {} successfuly closed ({})", transfer.getId(), id);
                    return true;
                }
            }
            _log.debug("Transfer {} was not found on current DataMover", transfer.getId());
            // We couldn't stop it on the current DataMover so let's check if it
            // was submitted on a ProxyHost?
            final var proxyHost = transfer.getProxyHost();
            if (masterManager != null && proxyHost != null && proxyHost.getActive()) {
                // We are not on the ProxyHost yet and we have a ProxyHost
                // defined so we can call the REST interface to it!
                final var setup = HOST_PROXY.getECtransSetup(proxyHost.getData());
                final var url = setup.getString(HOST_PROXY_HTTP_PROXY_URL);
                final var mover = setup.get(HOST_PROXY_HTTP_MOVER_URL, "https://" + proxyHost.getHost());
                try {
                    final var rest = getRESTInterface(url, mover,
                            (int) setup.getDuration(HOST_PROXY_TIMEOUT).toMillis());
                    rest.close(transfer);
                    return true;
                } catch (final Throwable t) {
                    _log.warn("Error occurred on remote proxy (proxy={},mover={})", url, mover, t);
                }
            }
            _log.warn("Transfer {} not found/closed", transfer.getId());
            return false;
        } finally {
            if (cookieSet) {
                ThreadService.removeCookie();
            }
        }
    }

    /**
     * Close.
     *
     * @param transfer
     *            the transfer
     *
     * @return true, if successful
     *
     * @throws ECtransException
     *             the ectrans exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public boolean close(final DataTransfer transfer) throws RemoteException {
        try {
            return closeDataTransfer(transfer, true);
        } catch (final Throwable t) {
            throw Format.getRemoteException("DataMover=" + getRoot(), t);
        }
    }

    /**
     * If the data mover is connected directly to its MasterServer then return a RMI interface to the Master, if the
     * data mover is connected through a delegate data mover then return a REST interface, otherwise through an
     * exception.
     *
     * @return the master proxy
     *
     * @throws MoverException
     *             the mover exception
     */
    public MasterProxy getMasterProxy() throws MoverException {
        synchronized (masterSynch) {
            if (masterProxy == null) {
                // First call to this method!
                if (masterManager != null) {
                    // We have a RMI interface to the MasterServer
                    _log.debug("RMI interface to the MasterServer");
                    masterProxy = new MasterRMI(this);
                } else if (restProvider != null && Cnf.has("MoverProxy")) {
                    // We have a REST interface to the MasterServer
                    _log.debug("REST interface to the MasterServer");
                    masterProxy = new MasterREST(this,
                            restProvider.getRESTInterface(Cnf.at("MoverProxy", "httpProxy", ""),
                                    Cnf.at("MoverProxy", "httpMover", ""), Cnf.at("MoverProxy", "connectTimeout", -1)));
                } else {
                    // We have no interface to the MasterServer
                    throw new MoverException("No MasterProxy available (cannot connect to MasterServer)");
                }
            }
        }
        // Return the current interface
        return masterProxy;
    }

    /**
     * Gets the master interface.
     *
     * @return the master interface
     *
     * @throws ConnectionException
     *             the connection exception
     */
    public MasterInterface getMasterInterface() throws ConnectionException {
        return (MasterInterface) masterManager.getConnection();
    }

    /**
     * Gets the ecauth token.
     *
     * @param user
     *            the user
     *
     * @return the ecauth token
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    public ECauthToken getECauthToken(final String user) throws IOException {
        return tokenGenerator.getECauthToken(user);
    }

    /**
     * Gets the ticket repository.
     *
     * @return the ticket repository
     */
    public TicketRepository getTicketRepository() {
        return ticketRepository;
    }

    /**
     * Gets the download repository.
     *
     * @return the download repository
     */
    public DownloadRepository getDownloadRepository() {
        return downloadRepository;
    }

    /**
     * Shutdown.
     */
    @Override
    public synchronized void shutdown() {
        if (gribFiles != null)
            gribFiles.close();
        if (ectrans != null) {
            try {
                ectrans.close();
            } catch (final Throwable t) {
                _log.warn("Closing ectrans container", t);
            }
        }
        if (fileCheckerMonitor != null) {
            fileCheckerMonitor.stop();
        }
        if (masterManager != null) {
            masterManager.shutdown();
        }
        if (transferRepository != null) {
            transferRepository.shutdown();
        }
        if (downloadRepository != null) {
            downloadRepository.shutdown();
        }
        if (trafficAccountingScheduler != null) {
            trafficAccountingScheduler.shutdown();
            try {
                trafficAccounting.checkpoint(trafficAccountingPath);
            } catch (final IOException e) {
                _log.warn("Final traffic accounting checkpoint failed", e);
            }
        }
        if (weatherNegotiationScheduler != null) {
            weatherNegotiationScheduler.closed = true;
            weatherNegotiationScheduler.negotiation.close();
            weatherNegotiationScheduler.probes.close();
            weatherNegotiationScheduler.outbox.clear();
            weatherNegotiationScheduler.shutdown();
        }
        if (ticketRepository != null) {
            ticketRepository.shutdown();
        }
        if (masterProxy != null) {
            masterProxy.shutdown();
        }
        MoverTracing.shutdown();
        if (legacySessions != null) {
            try {
                legacySessions.close();
            } catch (final IOException e) {
                _log.warn("Legacy session tracking remains locked until process exit", e);
            }
        }
        super.shutdown();
    }

    /**
     * The Class FileDescriptor.
     */
    public final class FileDescriptor {
        /** The _hosts for source. */
        private final Host[] _hostsForSource;

        /** The _selected source host. */
        private Host _selectedSourceHost = null;

        /** The _data file. */
        private final DataFile _dataFile;

        /** The _file. */
        private final GenericFile _file;

        /** The _length. */
        private final long _size;

        /** The _posn. */
        private final long _posn;

        /** The _length. */
        private final long _length;

        /** The _filter. */
        private final String _filter;

        /** The _inputFilter. */
        private final String _inputFilter;

        /** The _local. */
        private boolean _local = true;

        /**
         * Instantiates a new file descriptor.
         *
         * @param hostsForSource
         *            the hosts for source
         * @param dataFile
         *            the data file
         * @param file
         *            the file
         * @param size
         *            the size
         * @param posn
         *            the posn
         * @param length
         *            the length
         * @param filter
         *            the filter
         * @param inputFilter
         *            the input filter (if the source file is filtered)
         *
         * @throws SourceNotAvailableException
         *             the source not available exception
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        private FileDescriptor(final Host[] hostsForSource, final DataFile dataFile, final GenericFile file,
                final long size, final long posn, final long length, final String filter, final String inputFilter)
                throws SourceNotAvailableException, IOException {
            synchronized (storageReplicaLock) {
                final boolean exists;
                final boolean readable;
                final boolean lengthOk;
                if (file != null) {
                    exists = file.exists();
                    readable = file.canRead();
                    if (StreamManager.NONE.equals(inputFilter)) {
                        lengthOk = exists && file.length() == size;
                    } else {
                        lengthOk = true;
                    }
                } else {
                    exists = false;
                    readable = false;
                    lengthOk = !StreamManager.NONE.equals(inputFilter);
                }
                if (OPERATIONAL && (!exists || !lengthOk || !readable)) {
                    final var path = file != null ? file.getAbsolutePath() : "(no filesystem)";
                    if (!exists) {
                        _log.debug("DataFile {} not found locally (path={}, exists=false)", dataFile.getId(), path);
                    } else if (!readable) {
                        _log.debug("DataFile {} not found locally (path={}, exists=true, readable=false)",
                                dataFile.getId(), path);
                    } else {
                        _log.debug("DataFile {} not found locally (path={}, exists=true, size={}, expected={})",
                                dataFile.getId(), path, file.length(), size);
                    }
                    _local = false;
                    if (hostsForSource == null || hostsForSource.length == 0) {
                        throw new SourceNotAvailableException("DataFile " + dataFile.getId() + " not found on "
                                + getRoot()
                                + (!exists ? " (path not found: " + path + ")"
                                        : !readable ? " (not readable: " + path + ")" : " (size mismatch: actual="
                                                + file.length() + ", expected=" + size + ", path=" + path + ")"));
                    }
                }
                _hostsForSource = hostsForSource;
                _dataFile = dataFile;
                _file = file;
                _size = size;
                _posn = posn;
                _length = length;
                _filter = filter;
                _inputFilter = inputFilter;
                storageReaders.put(this, Boolean.TRUE);
            }
        }

        public void releaseStorageReader() {
            synchronized (storageReplicaLock) {
                storageReaders.remove(this);
            }
        }

        /**
         * Gets the file.
         *
         * @param localOnly
         *            the local only
         *
         * @return the file
         *
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        GenericFile getFile(final boolean localOnly) throws IOException {
            if (localOnly && !_local) {
                throw new IOException("Not supported for files stored remotely");
            }
            return _file;
        }

        /**
         * Gets the input stream.
         *
         * @return the input stream
         *
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        public InputStream getInputStream() throws IOException {
            return moverRepository.getDataInputStream(FileDescriptor.this);
        }

        /**
         * Gets the selected source host.
         *
         * @return the selected source host
         */
        Host getSelectedSourceHost() {
            return _selectedSourceHost;
        }

        /**
         * Sets the selected source host.
         *
         * @param host
         *            the new selected source host
         */
        void setSelectedSourceHost(final Host host) {
            _selectedSourceHost = host;
        }

        /**
         * Gets the hosts for source.
         *
         * @return the hosts for source
         */
        Host[] getHostsForSource() {
            return _hostsForSource;
        }

        /**
         * Gets the data file.
         *
         * @return the data file
         */
        DataFile getDataFile() {
            return _dataFile;
        }

        /**
         * Gets the posn.
         *
         * @return the posn
         */
        long getPosn() {
            return _posn;
        }

        /**
         * Gets the length.
         *
         * @return the length
         */
        long getLength() {
            return _length;
        }

        /**
         * Gets the filter.
         *
         * @return the filter
         */
        String getFilter() {
            return _filter;
        }

        /**
         * Gets the input filter.
         *
         * @return the input filter
         */
        String getInputFilter() {
            return _inputFilter;
        }

        /**
         * Gets the size.
         *
         * @return the size
         */
        long getSize() {
            return _size;
        }

        /**
         * Checks if is local.
         *
         * @return true, if is local
         */
        boolean isLocal() {
            return _local;
        }
    }

    /**
     * The Class ECproxyCallback.
     */
    public final class ECproxyCallback extends DefaultCallback {
        private ecmwf.ecpds.master.weather.WeatherCapture.Execution weather;

        @Override
        public void connected(final TransferModule module) {
            if (weather != null) {
                final var statistics = module.getAttribute(ClientSocketStatistics.class);
                if (statistics != null)
                    statistics.setSnapshotListener(weather::supplement);
            }
        }

        @Override
        public void executionFinished(final TransferModule module, final boolean successful) {
            if (weather == null)
                return;
            try {
                final var statistics = module == null ? null : module.getAttribute(ClientSocketStatistics.class);
                final var cancelled = !successful && module != null
                        && Boolean.TRUE.equals(module.getAttribute("ectrans.cancellationRequested"));
                weather.finish(
                        cancelled ? ecmwf.ecpds.master.weather.WeatherObservation.Outcome.CANCELLED
                                : !successful ? ecmwf.ecpds.master.weather.WeatherObservation.Outcome.FAILURE
                                        : module == null || module.getAvailable()
                                                ? ecmwf.ecpds.master.weather.WeatherObservation.Outcome.UNKNOWN
                                                : ecmwf.ecpds.master.weather.WeatherObservation.Outcome.SUCCESS,
                        cancelled ? ecmwf.ecpds.master.weather.WeatherObservation.Category.CANCELLED
                                : ecmwf.ecpds.master.weather.WeatherObservation.Category.UNCLASSIFIED,
                        statistics == null ? null : statistics.snapshot());
            } catch (final RuntimeException e) {
                _log.warn("Network Weather retrieval capture failed; retrieval processing continues", e);
            }
        }

        /** The _ticket. */
        private final ECaccessTicket _ticket;

        /** The _closeable. */
        private final Closeable _closeable;

        /** The _remoteHostName. */
        private String _remoteHostName;

        /** The _remoteFileName. */
        private String _remoteFileName;

        /**
         * Instantiates a new ecproxy callback.
         *
         * @param ticket
         *            the ticket
         * @param data
         *            the data
         * @param closeable
         *            something to close in case of failure of the transmission
         */
        private ECproxyCallback(final ECaccessTicket ticket, final String data, final Closeable closeable) {
            super(HOST_ECTRANS.getECtransSetup(data));
            _closeable = closeable;
            _ticket = ticket;
        }

        /**
         * Instantiates a new ecproxy callback.
         *
         * @param ticket
         *            the ticket
         * @param data
         *            the data
         */
        private ECproxyCallback(final ECaccessTicket ticket, final String data) {
            this(ticket, data, null);
        }

        /**
         * Completed.
         *
         * @param module
         *            the module
         */
        @Override
        public void completed(final TransferModule module) {
            try {
                _remoteHostName = (String) module.getAttribute("remote.hostName");
                _remoteFileName = (String) module.getAttribute("remote.fileName");
            } finally {
                _ticket.completed();
            }
            _log.debug("Retrieval of file {} completed from {}", _remoteFileName, _remoteHostName);
        }

        /**
         * Failed.
         *
         * @param module
         *            the module
         * @param comment
         *            the comment
         */
        @Override
        public void failed(final TransferModule module, final String comment) {
            _ticket.setError(comment);
            _ticket.completed();
            // If a close-able was provided then close it!
            StreamPlugThread.closeQuietly(_closeable);
        }

        /**
         * Check if the transmission was successful?.
         *
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        public void check() throws IOException {
            try {
                final var start = System.currentTimeMillis();
                final var deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(30);
                synchronized (_ticket) {
                    while (!_ticket.isCompleted() && !_ticket.isClosed()) {
                        final var remaining = deadline - System.nanoTime();
                        if (remaining <= 0)
                            break;
                        _ticket.wait(Math.max(1,
                                Math.min(250, java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(remaining))));
                    }
                }
                if (Thread.currentThread().isInterrupted())
                    throw new java.io.InterruptedIOException("Interrupted waiting for source callback");
                // Closing a ticket can time out or cancel it without a terminal callback.
                if (!_ticket.isCompleted()) {
                    throw new IOException(_ticket.hasError() ? _ticket.getError()
                            : "Source transfer completion was not confirmed (timed out or cancelled)");
                }
                if (_log.isDebugEnabled()) {
                    _log.debug("Duration on check: {}", Format.formatDuration(start, System.currentTimeMillis()));
                }
                if (_ticket.hasError()) {
                    throw new IOException(_ticket.getError());
                }
            } catch (final InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                final var failure = new java.io.InterruptedIOException("Interrupted waiting for source callback");
                failure.initCause(interrupted);
                throw Format.getRemoteException("DataMover=" + getRoot(), failure);
            } catch (final Throwable t) {
                throw Format.getRemoteException("DataMover=" + getRoot(), t);
            } finally {
                _ticket.close(0);
            }
        }

        void cancel() {
            _ticket.close(0);
            synchronized (_ticket) {
                _ticket.notifyAll();
            }
            StreamPlugThread.closeQuietly(_closeable);
        }

        /**
         * Gets the remote host name.
         *
         * @return the remote host name
         */
        String getRemoteHostName() {
            return _remoteHostName;
        }

        /**
         * Gets the remote file name.
         *
         * @return the remote file name
         */
        String getRemoteFileName() {
            return _remoteFileName;
        }
    }

    /**
     * The Class DownloadRepository.
     */
    public final class DownloadRepository extends MBeanRepository<DownloadProgress> {
        /** The _list. */
        private final List<DownloadProgress> _list = new ArrayList<>();

        /**
         * Instantiates a new download repository.
         *
         * @param name
         *            the name
         */
        private DownloadRepository(final String name) {
            super(name);
            setDelay(Cnf.durationAt("Scheduler", "downloadRepository", 5 * Timer.ONE_SECOND));
            setJammedTimeout(Cnf.durationAt("Scheduler", "downloadRepositoryJammedTimeout", 5 * Timer.ONE_MINUTE));
        }

        /**
         * Gets the key.
         *
         * @param dataFileId
         *            the data file id
         *
         * @return the string
         */
        private String _getKey(final long dataFileId) {
            return Format.formatLong(dataFileId, 10, true);
        }

        /**
         * Gets the key.
         *
         * @param progress
         *            the progress
         *
         * @return the key
         */
        @Override
        public String getKey(final DownloadProgress progress) {
            return _getKey(progress.getDataFileId());
        }

        /**
         * Removes the key.
         *
         * @param dataFileId
         *            the data file id
         *
         * @return the download progress
         */
        public DownloadProgress removeKey(final long dataFileId) {
            return removeKey(_getKey(dataFileId));
        }

        /**
         * Get the DownloadProgress using the key.
         *
         * @param dataFileId
         *            the data file id
         *
         * @return the download progress
         */
        public DownloadProgress getValue(final long dataFileId) {
            return getValue(_getKey(dataFileId));
        }

        /**
         * Removes the key.
         *
         * @param dataFile
         *            the data file
         *
         * @return the download progress
         */
        public DownloadProgress removeKey(final DataFile dataFile) {
            return removeKey(_getKey(dataFile.getId()));
        }

        /**
         * Gets the status.
         *
         * @param progress
         *            the progress
         *
         * @return the status
         */
        @Override
        public String getStatus(final DownloadProgress progress) {
            final var fileSize = progress.getSize();
            final var byteSent = progress.getByteSent();
            return ("DataFile " + progress.getDataFileId() + " (" + Format.formatDuration(progress.getDuration()) + "/"
                    + (fileSize != -1 ? Format.formatPercentage(fileSize, byteSent) : Format.formatSize(byteSent))
                    + ")").replace(' ', '_').replace('-', '_');
        }

        /**
         * Clear.
         */
        @Override
        public void clear() {
            // Interrupt all the download Threads!
            for (final DownloadProgress progress : getList()) {
                _log.debug("Closing DownloadProgress for DataFile-{}", progress.getDataFileId());
                progress.close();
            }
            // They should clear themselves but let's make sure the list is
            // empty!
            super.clear();
        }

        /**
         * Next step.
         *
         * @return the int
         */
        @Override
        public int nextStep() {
            if (masterManager != null && !masterManager.isConnected()) {
                return NEXT_STEP_DELAY;
            }
            for (final DownloadProgress progress : getList()) {
                if (!_list.contains(progress)) {
                    _list.add(progress);
                }
            }
            if (_list.isEmpty()) {
                return NEXT_STEP_DELAY;
            }
            final var array = _list.toArray(new DownloadProgress[_list.size()]);
            final DownloadProgress[] toInterrupt;
            synchronized (downloadRepository) {
                try {
                    toInterrupt = getMasterProxy().updateDownloadProgress(array);
                    _list.clear();
                } catch (final Exception e) {
                    _log.warn("updateDownloadProgress", e);
                    return NEXT_STEP_DELAY;
                }
            }
            // Let's check if we have some retrievals which should be
            // interrupted (because not found on the Master Server)?
            for (final DownloadProgress progress : toInterrupt) {
                final var localProgress = getValue(progress.getDataFileId());
                if (localProgress != null) {
                    _log.debug("Interrupting DownloadProgress - {}", localProgress);
                    localProgress.close();
                } else {
                    _log.debug("DownloadProgress not found for interruption - {}", progress);
                }
            }
            // Let's check if we have some remaining progress in the list which
            // should be removed?
            for (final DownloadProgress progress : array) {
                final var fileSize = progress.getSize();
                final var closed = progress.isClosed();
                final var completed = fileSize != -1 && progress.getByteSent() >= fileSize;
                if ((closed || completed) && removeKey(_getKey(progress.getDataFileId())) == null) {
                    _log.warn("DownloadProgress NOT removed - {}", progress);
                }
            }
            // Now we can wait for the next loop!
            return NEXT_STEP_DELAY;
        }
    }

}
