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

import static ecmwf.common.ectrans.ECtransGroups.Module.DESTINATION_NOTIFICATION;
import static ecmwf.ecpds.master.OperationalEvents.field;
import static ecmwf.common.ectrans.ECtransGroups.Module.HOST_ACQUISITION;
import static ecmwf.common.ectrans.ECtransGroups.Module.HOST_ECTRANS;
import static ecmwf.common.ectrans.ECtransGroups.Module.USER_PORTAL;
import static ecmwf.common.ectrans.ECtransOptions.DESTINATION_NOTIFICATION_CAPTURE_MODE;
import static ecmwf.common.ectrans.ECtransOptions.HOST_ACQUISITION_LIST_SYNCHRONOUS;
import static ecmwf.common.ectrans.ECtransOptions.HOST_ECTRANS_LASTUPDATE;
import static ecmwf.common.ectrans.ECtransOptions.USER_PORTAL_DOWNLOAD_PERIOD;
import static ecmwf.common.ectrans.ECtransOptions.USER_PORTAL_GEOBLOCLING;
import static ecmwf.common.ectrans.ECtransOptions.USER_PORTAL_MAX_CONNECTIONS;
import static ecmwf.common.ectrans.ECtransOptions.USER_PORTAL_MAX_CONNECTIONS_SCHEDULE;
import static ecmwf.common.ectrans.ECtransOptions.USER_PORTAL_MAX_DOWNLOAD_BYTES;
import static ecmwf.common.ectrans.ECtransOptions.USER_PORTAL_MAX_UPLOAD_BYTES;
import static ecmwf.common.ectrans.ECtransOptions.USER_PORTAL_UPDATE_LAST_LOGIN_INFORMATION;
import static ecmwf.common.ectrans.ECtransOptions.USER_PORTAL_UPLOAD_PERIOD;
import static ecmwf.common.text.Util.isEmpty;
import static ecmwf.common.text.Util.isNotEmpty;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.net.InetAddress;
import java.net.MalformedURLException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.rmi.Naming;
import java.rmi.NotBoundException;
import java.rmi.Remote;
import java.rmi.RemoteException;
import java.security.cert.CertificateException;
import java.security.cert.CertificateExpiredException;
import java.security.cert.CertificateNotYetValidException;
import java.sql.Date;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.text.SimpleDateFormat;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.CompletableFuture;
import java.util.regex.PatternSyntaxException;
import java.util.stream.Collectors;
import java.util.zip.Deflater;
import java.util.zip.GZIPOutputStream;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import javax.management.AttributeNotFoundException;
import javax.management.InstanceAlreadyExistsException;
import javax.management.InstanceNotFoundException;
import javax.management.InvalidAttributeValueException;
import javax.management.MBeanAttributeInfo;
import javax.management.MBeanConstructorInfo;
import javax.management.MBeanException;
import javax.management.MBeanInfo;
import javax.management.MBeanNotificationInfo;
import javax.management.MBeanOperationInfo;
import javax.management.MBeanParameterInfo;
import javax.management.MBeanRegistrationException;
import javax.management.MalformedObjectNameException;
import javax.management.NotCompliantMBeanException;
import javax.management.timer.Timer;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import ecmwf.common.callback.RemoteInputStreamImp;
import ecmwf.common.database.Alias;
import ecmwf.common.database.Association;
import ecmwf.common.database.ChangeLog;
import ecmwf.common.database.Country;
import ecmwf.common.database.DataBase;
import ecmwf.common.database.DataBaseException;
import ecmwf.common.database.DataBaseObject;
import ecmwf.common.database.DataFile;
import ecmwf.common.database.DataTransfer;
import ecmwf.common.database.Destination;
import ecmwf.common.database.DestinationECUser;
import ecmwf.common.database.ECUser;
import ecmwf.common.database.ECpdsBase;
import ecmwf.common.database.ECpdsBase.DataTransferCache;
import ecmwf.common.database.ExistingStorageDirectory;
import ecmwf.common.database.Host;
import ecmwf.common.database.HostLocation;
import ecmwf.common.database.HostOutput;
import ecmwf.common.database.HostStats;
import ecmwf.common.database.IncomingConnection;
import ecmwf.common.database.IncomingUser;
import ecmwf.common.database.PortalTraffic;
import ecmwf.common.database.SystemMessage;
import ecmwf.common.database.SchedulerValue;
import ecmwf.common.database.TransferGroup;
import ecmwf.common.database.TransferHistory;
import ecmwf.common.database.TransferServer;
import ecmwf.common.database.WebUser;
import ecmwf.common.ecaccess.AbstractTicket;
import ecmwf.common.ecaccess.ClientInterface;
import ecmwf.common.ecaccess.ConnectionException;
import ecmwf.common.ecaccess.ECaccessProvider;
import ecmwf.common.ecaccess.ECauthToken;
import ecmwf.common.ecaccess.ECauthTokenGenerator;
import ecmwf.common.ecaccess.EccmdException;
import ecmwf.common.ecaccess.HandlerInterface;
import ecmwf.common.ecaccess.MBeanScheduler;
import ecmwf.common.ecaccess.MailMBean;
import ecmwf.common.ecaccess.NativeAuthenticationProvider;
import ecmwf.common.ecaccess.TicketRepository;
import ecmwf.common.mbean.MBeanCenter;
import ecmwf.common.mbean.MBeanManager;
import ecmwf.common.mbean.MBeanService;
import ecmwf.common.mbean.ProfilerControl;
import ecmwf.common.monitor.MonitorException;
import ecmwf.common.plugin.PluginContainer;
import ecmwf.common.plugin.PluginEvent;
import ecmwf.common.security.LoginManagement;
import ecmwf.common.security.LocalPassword;
import ecmwf.common.security.S3SigningSecret;
import ecmwf.common.security.Tools;
import ecmwf.common.starter.Starter;
import ecmwf.common.technical.ByteSize;
import ecmwf.common.technical.Cnf;
import ecmwf.common.technical.MonitoredOutputStream;
import ecmwf.common.technical.StreamPlugThread;
import ecmwf.common.technical.Synchronized;
import ecmwf.common.technical.ThreadService.ConfigurableRunnable;
import ecmwf.common.technical.TimeRange;
import ecmwf.common.telemetry.TransferTracing;
import ecmwf.common.text.Format;
import ecmwf.common.version.Version;
import ecmwf.ecpds.extension.AuthenticationProvider;
import ecmwf.ecpds.extension.IdentityExtensions;
import ecmwf.ecpds.extension.InteractiveLogins.Challenge;
import ecmwf.ecpds.extension.InteractiveLogins.RotationActivation;
import ecmwf.ecpds.extension.InteractiveLogins.RotationPolicy;
import ecmwf.ecpds.extension.RemoteServices;
import ecmwf.ecpds.master.scheduler.AiApiTrafficScheduler;
import ecmwf.ecpds.master.scheduler.PortalTrafficScheduler;
import ecmwf.ecpds.master.scheduler.PortalBytesScheduler;
import ecmwf.ecpds.master.scheduler.MoverAvailabilityScheduler;
import ecmwf.ecpds.master.scheduler.TrafficAccountingMaintenance;
import ecmwf.ecpds.master.transfer.DestinationOption;
import ecmwf.ecpds.master.transfer.DirectoryTestVariables;
import ecmwf.ecpds.master.transfer.HostOption;
import ecmwf.ecpds.master.transfer.HostConnectionLimits;
import ecmwf.ecpds.master.transfer.StatusFactory;
import ecmwf.ecpds.master.transfer.TransferManagement;
import ecmwf.ecpds.master.transfer.TransferScheduler;
import ecmwf.ecpds.master.transfer.TransferScheduler.DestinationThread;
import ecmwf.ecpds.master.transfer.TransferScheduler.MonitoringThread;
import ecmwf.ecpds.master.transfer.TransferScheduler.PurgeResult;
import ecmwf.ecpds.master.transfer.TransferServerProvider;
import ecmwf.ecpds.master.transfer.TransferServerProvider.TransferServerException;
import ecmwf.ecpds.mover.MoverInterface;
import ecmwf.ecpds.mover.MQTTPublishResult;

/**
 * The Class MasterServer.
 */
public final class MasterServer extends ECaccessProvider
        implements HandlerInterface, MasterInterface, ECaccessInterface {
    public enum StrictCaptureResult {
        NOT_REQUIRED, COMMITTED, ALREADY_COMMITTED
    }

    private static final class AlreadyCapturedNotification extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    /** The Constant serialVersionUID. */
    private static final long serialVersionUID = 3373001425401551480L;

    /** The Constant _log. */
    static final transient Logger _log = LogManager.getLogger(MasterServer.class);

    private final IdentityExtensions identityExtensions;
    private RemoteServices remoteServices;
    private transient MQTTActivity mqttActivity;
    transient NotificationHistory notificationHistory;

    record MQTTMessage(String topic, int qos, long expiryInterval, String contentType, String clientId, String payload,
            boolean retain) {
    }

    synchronized MQTTActivity getMQTTActivity() {
        if (mqttActivity == null) {
            mqttActivity = new MQTTActivity(getECpdsBase(),
                    Cnf.at("MQTTActivity", "owner", Cnf.at("Login", "root", Cnf.at("Login", "hostName", "master"))));
        }
        return mqttActivity;
    }

    /** JSON mapper used by {@link #resolveManualValues(String, String)} to parse the supplied values map. */
    static final ObjectMapper _JSON_MAPPER = new ObjectMapper();

    /** The Constant host outputs. */
    private static final transient String HOST_OUTPUTS = Cnf.at("Server", "hostoutputs") + File.separator;

    /** Operational event outputs. */
    static final OperationalEvents _operationalEvents = OperationalEvents.getInstance();

    /** The Constant _events. */
    static final Logger _events = LogManager.getLogger("EventLogs");

    /** The transfer scheduler. */
    private final transient TransferScheduler theTransferScheduler;

    /** The transfer repository. */
    final transient TransferRepository theTransferRepository;

    /** The history repository. */
    private final transient HistoryRepository theHistoryRepository;

    /** The event repository. */
    private final transient EventRepository theEventRepository;

    /** The proxy host repository. */
    private final transient ProxyHostRepository theProxyHostRepository;

    /** The notification repository. */
    private final transient NotificationRepository theNotificationRepository;

    /** The ticket repository. */
    private final transient TicketRepository theTicketRepository;

    /** The mail repository. */
    private final transient MailMBean theMailRepository;

    /** The host check scheduler. */
    private final transient HostCheckScheduler theHostCheckScheduler;

    /** The replicate scheduler. */
    private final transient ReplicateScheduler theReplicateScheduler;

    /** The backup scheduler. */
    private final transient BackupScheduler theBackupScheduler;

    /** The proxy scheduler. */
    private final transient ProxyScheduler theProxyScheduler;

    /** The event scheduler. */
    private final transient EventScheduler theEventScheduler;

    /** The acquisition scheduler. */
    private final transient AcquisitionScheduler theAcquisitionScheduler;

    /** The purge scheduler. */
    private final transient PurgeScheduler thePurgeScheduler;

    /** The diss download scheduler. */
    private final transient DissDownloadScheduler theDissDownloadScheduler;

    /** The acq download scheduler. */
    private final transient AcqDownloadScheduler theAcqDownloadScheduler;

    /** The filter scheduler. */
    private final transient FilterScheduler theFilterScheduler;

    /** The portal traffic scheduler. */
    private final transient PortalTrafficScheduler thePortalTrafficScheduler;

    /** The AI and API traffic scheduler. */
    private final transient AiApiTrafficScheduler theAiApiTrafficScheduler;

    /** The portal bytes scheduler. */
    private final transient PortalBytesScheduler thePortalBytesScheduler;

    /** The mover availability scheduler. */
    private final transient MoverAvailabilityScheduler theMoverAvailabilityScheduler;

    /** The data transfer check. */
    private final transient DataTransferCheck theDataTransferCheck;

    /** The host mutex provider. */
    private final transient Synchronized hostMutexProvider = new Synchronized();

    final transient HostConnectionLimits hostConnectionLimits = new HostConnectionLimits();

    public HostConnectionLimits getHostConnectionLimits() {
        return hostConnectionLimits;
    }

    /** The host stats mutex provider. */
    private final transient Synchronized hostStatsMutexProvider = new Synchronized();

    /** The host location mutex provider. */
    private final transient Synchronized hostLocationMutexProvider = new Synchronized();

    /** The host output mutex provider. */
    private final transient Synchronized hostOutputMutexProvider = new Synchronized();

    /** The current transfers. */
    private final transient Map<String, ProgressInterface> currentTransfers = new ConcurrentHashMap<>();

    /** The current dataFiles. */
    private final transient Map<Long, ProgressInterface> currentDataFiles = new ConcurrentHashMap<>();

    private final transient ConcurrentHashMap<String, TrafficAccounting> actualTraffic = new ConcurrentHashMap<>();
    private volatile boolean actualTrafficReady;
    final transient ecmwf.ecpds.master.weather.WeatherAdministration weatherAdministration = new ecmwf.ecpds.master.weather.WeatherAdministration(
            new ecmwf.ecpds.master.weather.WeatherAdministration.Store() {
                @Override
                public String load() throws Exception {
                    return getECpdsBase().getSysConfigValue("NetworkWeather", "configuration");
                }

                @Override
                public void save(String document) throws Exception {
                    ecmwf.common.database.WeatherSocketStore.checkConfigurationCapacity(document);
                    getECpdsBase().setSysConfigValue("NetworkWeather", "configuration", document);
                }
            });

    ecmwf.ecpds.master.weather.WeatherAdministration getWeatherAdministration() {
        return weatherAdministration;
    }

    final transient ecmwf.ecpds.master.weather.WeatherAutomation weatherAutomation = new ecmwf.ecpds.master.weather.WeatherAutomation(
            new ecmwf.ecpds.master.weather.WeatherAutomation.Environment() {
                public String load() throws Exception {
                    return getECpdsBase().getSysConfigValue("NetworkWeather", "automation");
                }

                public void save(String document) throws Exception {
                    ecmwf.common.database.WeatherSocketStore.checkConfigurationCapacity(document);
                    getECpdsBase().setSysConfigValue("NetworkWeather", "automation", document);
                }

                public ecmwf.common.database.WeatherDiscoveryStore.Candidates candidates(
                        ecmwf.ecpds.master.weather.WeatherAutomation.Configuration policy) throws Exception {
                    return new ecmwf.common.database.WeatherDiscoveryStore(getECpdsBase()).candidates(policy.approved(),
                            policy.sourceGroups());
                }

                public void select(Set<ecmwf.ecpds.master.weather.WeatherObservation.Path> paths) throws Exception {
                    weatherAdministration.reconcile(paths);
                }

                public Set<ecmwf.ecpds.master.weather.WeatherObservation.Path> selected() {
                    return Set.copyOf(weatherAdministration.status().paths());
                }

                public void probes(boolean enabled, Set<ecmwf.ecpds.master.weather.WeatherProbe.Policy> policies) {
                    weatherAdministration.probes().configure(enabled, policies);
                }
            }, new ecmwf.common.database.WeatherDiscoveryStore(getECpdsBase()));

    ecmwf.ecpds.master.weather.WeatherAutomation getWeatherAutomation() {
        return weatherAutomation;
    }

    @Override
    public ecmwf.ecpds.master.weather.WeatherCapabilities getWeatherCapabilities(String sourceId)
            throws RemoteException {
        try {
            return weatherAdministration.capabilities(sourceId);
        } catch (final IllegalArgumentException | IllegalStateException e) {
            throw Format.getRemoteException("Network Weather capabilities", e);
        }
    }

    private final transient TrafficAccountingMaintenance trafficAccountingMaintenance;
    private final transient WeatherSourceScheduler weatherSourceScheduler;
    private final transient WeatherPersistenceScheduler weatherPersistenceScheduler;
    private final transient WeatherAutomationScheduler weatherAutomationScheduler;

    private transient volatile ecmwf.ecpds.master.location.PhysicalLocationService physicalLocations;
    private transient HostPasswordStaging hostPasswordStaging;
    private final transient RotationMonitorSessions rotationMonitorSessions = new RotationMonitorSessions(
            java.time.Clock.systemUTC());

    private transient volatile PersonalTokenService personalTokenService;

    synchronized PersonalTokenService personalTokens() {
        if (personalTokenService == null)
            personalTokenService = new PersonalTokenService(getECpdsBase(), java.time.Clock.systemUTC());
        return personalTokenService;
    }

    private transient volatile PairingService pairingService;

    /** The pairing of mobile applications; the tokens are the ordinary personal tokens. */
    synchronized PairingService pairing() {
        if (pairingService == null) {
            final var tokens = personalTokens();
            pairingService = new PairingService(PairingService.Settings::configured,
                    (owner, name, days, resource) -> tokens.createMobile(owner, name,
                            Math.min(days, tokens.policy(owner).maxDays()), resource),
                    (owner, tokenId) -> tokens.revoke(owner, tokenId), java.time.Clock.systemUTC());
        }
        return pairingService;
    }

    String personalTokenActor(final ECpdsSession session, final String origin) throws Exception {
        final var user = rotationMonitorSessions.verify(session, origin);
        if (!user.matches("[A-Za-z0-9_.@:-]{1,128}") || user.equals(Cnf.at("Server", "anonymousUser", "anonymous"))
                || !getECpdsBase().isOperationalSubjectActive(user))
            throw new ecmwf.ecpds.api.OperationalApi.ApiException(ecmwf.ecpds.api.OperationalApi.Error.FORBIDDEN);
        return user;
    }

    private transient MBeanScheduler physicalLocationScheduler;

    public Map<String, Object> getSystemPhysicalLocation(final String component) {
        final var service = physicalLocations;
        return service == null ? Map.of() : service.metadata(component);
    }

    private Map<String, String> physicalLocationInventory() throws DataBaseException {
        final Map<String, String> hosts = new HashMap<>();
        hosts.put("master", Cnf.at("Login", "hostName", getRoot()));
        for (final var server : getECpdsBase().getTransferServerArray()) {
            hosts.put("mover." + server.getName(), server.getHost());
        }
        for (final var root : getClientRoots("ECpdsMonitor")) {
            hosts.put("monitor." + root, getClientHost("ECpdsMonitor", root));
        }
        for (final var node : ManagementImpl
                .parseDatabaseNodes(Cnf.at("DataBase", "alias", System.getProperty("database.alias", "")))) {
            hosts.put("database." + node.get("host") + ":" + (node.get("port") != null ? node.get("port") : 3306),
                    (String) node.get("host"));
        }
        return hosts;
    }

    final transient ecmwf.ecpds.master.storage.StorageLifecycleScheduler storageLifecycle = new ecmwf.ecpds.master.storage.StorageLifecycleScheduler(
            this);
    private final transient ecmwf.ecpds.master.storage.DisabledStorageVolumes disabledStorageVolumes;

    public ecmwf.ecpds.master.storage.StorageLifecycleScheduler getStorageLifecycle() {
        return storageLifecycle;
    }

    public boolean isStorageVolumeDisabled(final String moverName, final int volume) {
        return disabledStorageVolumes.isDisabled(moverName, volume);
    }

    public boolean isReplicationVolumeDisabled(final String groupName, final int volume) throws DataBaseException {
        final var servers = getECpdsBase().getTransferServers(groupName);
        final var names = new String[servers.length];
        for (var i = 0; i < servers.length; i++) {
            names[i] = servers[i].getName();
        }
        return disabledStorageVolumes.isDisabledInGroup(names, volume);
    }

    public java.util.Set<String> getDisabledStorageVolumes() {
        return disabledStorageVolumes.snapshot();
    }

    public void setStorageVolumeDisabled(final String moverName, final int volume, final boolean value)
            throws DataBaseException {
        disabledStorageVolumes.setDisabled(moverName, volume, value);
    }

    public boolean isStorageFileBusy(final long id) {
        return getProgressInterface(id) != null
                || theFilterScheduler != null && theFilterScheduler._filterThreads.containsKey(id)
                || theReplicateScheduler != null && theReplicateScheduler._replicateThreads.containsKey(id)
                || theBackupScheduler != null && theBackupScheduler._backupThreads.containsKey(id)
                || theProxyScheduler != null && theProxyScheduler._proxyThreads.containsKey(id)
                || thePurgeScheduler != null && thePurgeScheduler._purgeThreads.containsKey(id);
    }

    @Override
    public ecmwf.ecpds.master.weather.WeatherAcknowledgement deliverWeatherObservations(
            ecmwf.ecpds.master.weather.WeatherBatch batch) throws RemoteException {
        try {
            final var callback = batch == null ? null : weatherSourceScheduler.registration(batch.sourceId());
            return weatherAdministration.receive(batch, callback);
        } catch (final IOException | IllegalArgumentException | IllegalStateException e) {
            throw Format.getRemoteException("Network Weather observations", e);
        }
    }

    private static String trafficSourceKey(String mover) {
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest(mover.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public void updateTrafficAccounting(String mover, Map<String, String> snapshot) throws RemoteException {
        if (mover == null || mover.isBlank() || mover.length() > 1024)
            throw new RemoteException("Invalid accounting mover identity");
        ensureActualTrafficReady();
        final var key = trafficSourceKey(mover);
        try {
            actualTraffic.compute(key, (_, existing) -> {
                final var counter = existing != null ? existing : new TrafficAccounting();
                final var previous = counter.snapshot();
                final var merged = new TrafficAccounting();
                merged.merge(previous);
                merged.merge(snapshot);
                merged.totals();
                final var state = merged.snapshot();
                for (final var entry : state.entrySet()) {
                    if (!entry.getValue().equals(previous.get(entry.getKey()))) {
                        try {
                            getECpdsBase().setSysConfigValue("ActualTraffic", key + "." + entry.getKey(),
                                    entry.getValue());
                        } catch (final DataBaseException e) {
                            throw new IllegalStateException("Cannot persist traffic bucket", e);
                        }
                    }
                }
                counter.merge(state);
                return counter;
            });
        } catch (final Exception e) {
            _log.warn("Cannot persist actual traffic accounting for {}", mover, e);
            throw Format.getRemoteException("Actual traffic accounting", e);
        }
    }

    @Override
    public void exportTransferSpans(java.util.List<ecmwf.common.telemetry.TransferSpan> spans) throws RemoteException {
        try {
            TransferTracing.accept(spans);
        } catch (final RuntimeException e) {
            throw Format.getRemoteException("Transfer trace admission failed", e);
        }
    }

    public Map<String, Long> getActualTrafficTotals() throws RemoteException {
        ensureActualTrafficReady();
        final Map<String, Long> result = new java.util.LinkedHashMap<>();
        for (final var type : TrafficAccounting.TYPES)
            result.put(type, 0L);
        for (final var counter : actualTraffic.values()) {
            counter.totals().forEach((type, value) -> result.merge(type, value, Math::addExact));
        }
        return result;
    }

    /** The incoming connection ids. */
    private final transient Map<String, List<IncomingConnection>> incomingConnectionIds = new ConcurrentHashMap<>();

    /**
     * Pre-computed per-user confirmed connection count, updated atomically on each heartbeat snapshot. Allows O(1)
     * lookup in {@code _getIncomingConnectionCountFor} instead of O(servers × connections). Written by
     * {@link #updateIncomingConnectionIds} (heartbeat thread, ~2/sec per server); read by {@link #getIncomingProfile}
     * (every client request, up to thousands/sec). The volatile reference ensures readers always see a fully-populated
     * map.
     */
    private volatile Map<String, Integer> _confirmedConnectionCounts = new ConcurrentHashMap<>();

    /**
     * Pending connection reservations: login approved but not yet confirmed by poll snapshot. Entries record their
     * creation time and identity. Ordinary reservations expire if the mover never confirms them; snapshot reservations
     * remain counted until their own token is released, even if a heartbeat also counts the stream. A lost release RPC
     * can leave an orphaned slot.
     */
    private static final long PENDING_CONNECTION_TTL_MS = 30_000L;

    private record PendingConnection(long created, String id, boolean snapshot) {
    }

    private final transient ConcurrentHashMap<String, LinkedList<PendingConnection>> _pendingConnections = new ConcurrentHashMap<>();

    /** Per-user interned locks used to make the check-and-reserve atomic. */
    private final transient ConcurrentHashMap<String, Object> _connLocks = new ConcurrentHashMap<>();

    /**
     * Rolling window of portal byte transfers per user, used to enforce upload/download quotas without hitting the DB.
     * Each entry is a long[3]: [timestampMs, uploadBytes, downloadBytes]. Entries are appended in time order and pruned
     * when they exceed PORTAL_BYTES_MAX_RETENTION_MS.
     */
    private static final long PORTAL_BYTES_MAX_RETENTION_MS = 7 * 24 * 3600_000L; // 7 days
    static final ConcurrentHashMap<String, ConcurrentLinkedDeque<long[]>> PORTAL_BYTES_WINDOW = new ConcurrentHashMap<>();

    /**
     * In-memory buffer for portal byte snapshots, flushed to the database by PortalBytesScheduler. Key:
     * "user|minuteEpochMs"; value: long[2] { uploadBytes, downloadBytes }.
     */
    static final ConcurrentHashMap<String, long[]> PORTAL_BYTES_FLUSH_BUFFER = new ConcurrentHashMap<>();

    /**
     * Rolling window of portal byte transfers per destination, used to enforce upload/download quotas at the
     * destination level. Key: destination name. Each long[3]: {timestampMs, uploadBytes, downloadBytes}.
     */
    static final ConcurrentHashMap<String, ConcurrentLinkedDeque<long[]>> DESTINATION_BYTES_WINDOW = new ConcurrentHashMap<>();

    /**
     * In-memory flush buffer for destination bytes, drained to DB every ~30 seconds by PortalBytesScheduler. Key:
     * "destinationName|YYYY-MM-DDTHH:mm". Value: long[2] {uploadBytes, downloadBytes}.
     */
    static final ConcurrentHashMap<String, long[]> DESTINATION_BYTES_FLUSH_BUFFER = new ConcurrentHashMap<>();

    /**
     * In-memory heartbeat buffer for mover availability, drained to DB every minute by MoverAvailabilityScheduler. Key:
     * "moverName|minuteEpochMs". Presence of a key means the mover was seen alive in that minute bucket.
     */
    static final ConcurrentHashMap<String, Boolean> MOVER_AVAILABILITY_BUFFER = new ConcurrentHashMap<>();

    /**
     * Per-DataMover volume usage cache, populated on every background polling cycle. Key: mover name; value:
     * {@code long[2][volumeCount]} where {@code [0][i]} is used bytes and {@code [1][i]} is total bytes for volume
     * {@code i}. Entries are overwritten on every poll and survive until the next poll even if the mover disconnects,
     * so the last known state is always available for display.
     */
    private final transient MoverStorageMonitor moverStorageMonitor = new MoverStorageMonitor();

    /** The management. */
    private final transient ManagementImpl management;

    /** The database access. */
    private final transient DataBaseImpl databaseAccess;

    /** The attachment access. */
    private final transient AttachmentAccessImpl attachmentAccess;

    /** The data access. */
    private final transient DataFileAccessImpl dataAccess;
    private transient Thread gribSnapshotThread;

    /** The event script content. */
    final StringBuffer eventScriptContent = new StringBuffer(Cnf.fileContentAt("Scheduler", "eventScriptFile", ""));

    /** The notify local container. */
    private final transient boolean notifyLocalContainer = Cnf.at("Server", "notifyLocalContainer", true);

    /**
     * The containers to notify. By default the ECpdsMonitor running on this server.
     */
    private final transient String containersToNotify = Cnf.at("Server", "containersToNotify",
            "ECpdsMonitor/" + getRoot());

    /** The allowed password on. By default the DNS or IP address of this server. */
    private final transient String allowedPasswordOn = Cnf.at("Server", "allowPasswordOn",
            "(" + getRoot() + "|" + Format.getHostAddress(getRoot()) + ")");

    private final transient String rotationReauthentication = Cnf.at("HostPasswordRotation", "reauthentication",
            "LOCAL_PASSWORD");

    /**
     * Optional password that must be supplied (in addition to the phrase confirmation) when triggering "Purge All Data"
     * from the monitoring interface. Null or empty means no extra password is required.
     */
    /** The local container. */
    private final transient PluginContainer localContainer;

    /** The schedule clone id. */
    private transient Integer scheduleCloneId = null;

    /** The send mail notifications for transfers. */
    private transient boolean sendMailNotificationsForTransfers = Cnf.at("Server", "sendMailNotificationsForTransfers",
            true);

    /** The mail subject tag. */
    private final transient String mailSubjectTag = Cnf.at("Server", "mailSubjectTag", getRoot());

    /** The MQTT token used in the connect parameters. */
    static final String MQTT_TOKEN = ";notification=mqtt";

    private static HostPasswordSecretStore configureHostPasswordStore(final ECpdsBase database) {
        return switch (Cnf.at("HostPasswordRotation", "secretStore", "database")) {
        case "openbao" -> OpenBaoPasswordStore.configured();
        case "database" -> new DatabaseHostPasswordStore(database);
        default -> throw new IllegalArgumentException("Invalid Host password secret store");
        };
    }

    /**
     * Instantiates a new master server.
     *
     * @param starter
     *            the starter
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     * @throws IllegalAccessException
     *             the illegal access exception
     * @throws InstantiationException
     *             the instantiation exception
     * @throws ClassNotFoundException
     *             the class not found exception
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
     * @throws DataBaseException
     *             the data base exception
     */
    public MasterServer(final Starter starter)
            throws SQLException, IOException, IllegalAccessException, InstantiationException, ClassNotFoundException,
            InstanceAlreadyExistsException, MBeanRegistrationException, NotCompliantMBeanException,
            MalformedObjectNameException, InstanceNotFoundException, ConnectionException, DataBaseException {
        super(new ECpdsBase(), starter);
        disabledStorageVolumes = new ecmwf.ecpds.master.storage.DisabledStorageVolumes(getECpdsBase());
        identityExtensions = IdentityExtensions.load(getRoot(), Cnf.at("AuthenticationExtension", Map.of()),
                Cnf.at("UserDirectoryExtension", Map.of()), Cnf.at("InteractiveLoginExtension", Map.of()),
                Cnf.at("InteractiveLoginMapping", Map.of()));
        try {
            final var passwordStore = configureHostPasswordStore(getDataBase(ECpdsBase.class));
            if (passwordStore != null) {
                hostPasswordStaging = new HostPasswordStaging(getDataBase(ECpdsBase.class), passwordStore);
            }

            remoteServices = RemoteServices.load(getRoot(), Cnf.at("RemoteServiceExtensions", Map.of()),
                    section -> Cnf.at(section, Map.of()));
            _log.info("MasterServer-version: {}", Version.getFullVersion());
            _loadActualTrafficFromDb();
            OpenTelemetryLogging.install();
            OperationalEvents.start(getECpdsBase());
            final var notificationHistoryEnabled = Cnf.at("NotificationHistory", "enabled", true);
            final var notificationRevisionFencing = Cnf.at("NotificationHistory", "revisionFencing", true);
            if (notificationRevisionFencing && !notificationHistoryEnabled) {
                throw new IllegalStateException("Notification revision fencing requires NotificationHistory.enabled");
            }
            if (notificationHistoryEnabled) {
                try {
                    notificationHistory = new NotificationHistory(this);
                    if (notificationRevisionFencing) {
                        notificationHistory.validateTransferRevisionSchema();
                    }
                } catch (final RuntimeException e) {
                    _log.error("Notification history is disabled because its configuration is invalid", e);
                    if (notificationRevisionFencing) {
                        if (notificationHistory != null) {
                            notificationHistory.close();
                            notificationHistory = null;
                        }
                        throw e;
                    }
                }
            }
            TransferTracing.start("master");
            TransferMetrics.start(this);
            NativeAuthenticationProvider.setProvider(MasterProvider.class);
            DestinationOption.getList(); // Make sure the list of options is loaded!
            // Live ECPDS Earth (Phase 0): allow forcing the live transfer monitoring feed on regardless of connected
            // WebSocket listeners (useful for backend testing before the frontend/websocket exists).
            LiveTransferRegistry.getInstance()
                    .setEnabled(Cnf.at("Server", "liveTransferMonitoringForceEnabled", false));
            if (Cnf.at("Server", "transferScheduler", true)) {
                _log.debug("Starting TransferScheduler");
                theTransferScheduler = new TransferScheduler("TransferScheduler");
                theTransferScheduler.start();
            } else {
                theTransferScheduler = null;
            }
            if (Cnf.at("Server", "ticketRepository", true)) {
                _log.debug("Starting TicketRepository");
                theTicketRepository = new TicketRepository("TicketRepository");
                theTicketRepository.start();
            } else {
                theTicketRepository = null;
            }
            if (Cnf.at("Server", "transferRepository", true)) {
                _log.debug("Starting TransferRepository");
                theTransferRepository = new TransferRepository(this, "TransferRepository");
                theTransferRepository.start();
            } else {
                theTransferRepository = null;
            }
            if (Cnf.at("Server", "proxyHostRepository", true)) {
                _log.debug("Starting ProxyHostRepository");
                theProxyHostRepository = new ProxyHostRepository(this, "ProxyHostRepository");
                theProxyHostRepository.start();
            } else {
                theProxyHostRepository = null;
            }
            if (Cnf.at("Server", "historyRepository", true)) {
                _log.debug("Starting HistoryRepository");
                theHistoryRepository = new HistoryRepository(this, "HistoryRepository");
                theHistoryRepository.start();
            } else {
                theHistoryRepository = null;
            }
            if (Cnf.at("Server", "eventRepository", true)) {
                _log.debug("Starting EventRepository");
                theEventRepository = new EventRepository(this, "EventRepository");
                theEventRepository.start();
                if (Cnf.at("Server", "eventScheduler", true)) {
                    _log.debug("Starting EventScheduler");
                    theEventScheduler = new EventScheduler(this, "EventScheduler");
                    theEventScheduler.start();
                } else {
                    theEventScheduler = null;
                }
            } else {
                theEventRepository = null;
                theEventScheduler = null;
            }
            if (Cnf.at("Server", "mailRepository", true)) {
                _log.debug("Starting MailRepository");
                theMailRepository = new MailMBean("MailRepository");
                theMailRepository.setPriority(Thread.MIN_PRIORITY);
                theMailRepository.start();
            } else {
                theMailRepository = null;
            }
            if (Cnf.at("Server", "notificationRepository", true)) {
                _log.debug("Starting NotificationRepository");
                theNotificationRepository = new NotificationRepository(this, "NotificationRepository");
                theNotificationRepository.start();
            } else {
                theNotificationRepository = null;
            }
            if (Cnf.at("Server", "hostCheckScheduler", true)) {
                _log.debug("Starting HostCheckScheduler");
                theHostCheckScheduler = new HostCheckScheduler(this, "HostCheckScheduler");
                theHostCheckScheduler.setPriority(Thread.MIN_PRIORITY);
                theHostCheckScheduler.start();
            } else {
                theHostCheckScheduler = null;
            }
            if (Cnf.at("Server", "dataTransferCheck", true)) {
                _log.debug("Starting DataTransferCheck");
                theDataTransferCheck = new DataTransferCheck("DataTransferCheck");
                theDataTransferCheck.start();
            } else {
                theDataTransferCheck = null;
            }
            management = new ManagementImpl(this);
            databaseAccess = new DataBaseImpl(this, getECpdsBase());
            attachmentAccess = new AttachmentAccessImpl(this);
            dataAccess = new DataFileAccessImpl(this);
            localContainer = getPluginContainer();
            localContainer.loadPlugins();
            try {
                new MBeanManager("ECaccess:service=ECUser", new ECUserMBean());
            } catch (final Exception e) {
                _log.warn("Starting MBeanManager", e);
            }
            if (Boolean.getBoolean("profiler.enabled")) {
                try {
                    MBeanCenter.getMBeanCenter().registerMBean(ProfilerControl.create(), ProfilerControl.OBJECT_NAME);
                } catch (final Exception | LinkageError e) {
                    _log.warn("Starting the profiler (PROFILER_ENABLED)", e);
                }
            }
            if (theTransferScheduler != null) {
                while (!theTransferScheduler.isInitialized()) {
                    _log.info("Wait for TransferScheduler to initialize");
                    try {
                        Thread.sleep(4 * Timer.ONE_SECOND);
                    } catch (final InterruptedException e) {
                    }
                }
            }
            if (Cnf.at("Server", "replicateScheduler", true)) {
                _log.debug("Starting ReplicateScheduler");
                theReplicateScheduler = new ReplicateScheduler(this, "ReplicateScheduler");
                theReplicateScheduler.start();
            } else {
                theReplicateScheduler = null;
            }
            if (Cnf.at("Server", "backupScheduler", true)) {
                _log.debug("Starting BackupScheduler");
                theBackupScheduler = new BackupScheduler(this, "BackupScheduler");
                theBackupScheduler.start();
            } else {
                theBackupScheduler = null;
            }
            if (Cnf.at("Server", "proxyScheduler", true)) {
                _log.debug("Starting ProxyScheduler");
                theProxyScheduler = new ProxyScheduler(this, "ProxyScheduler");
                theProxyScheduler.start();
            } else {
                theProxyScheduler = null;
            }
            if (Cnf.at("Server", "acquisitionScheduler", true)) {
                _log.debug("Starting AcquisitionScheduler");
                theAcquisitionScheduler = new AcquisitionScheduler(this, "AcquisitionScheduler");
                theAcquisitionScheduler.start();
            } else {
                theAcquisitionScheduler = null;
            }
            if (Cnf.at("Server", "purgeScheduler", true)) {
                _log.debug("Starting PurgeScheduler");
                thePurgeScheduler = new PurgeScheduler(this, "PurgeScheduler");
                thePurgeScheduler.start();
            } else {
                thePurgeScheduler = null;
            }
            if (Cnf.at("Server", "acqDownloadScheduler", true)) {
                _log.debug("Starting AcqDownloadScheduler");
                theAcqDownloadScheduler = new AcqDownloadScheduler(this, "AcqDownloadScheduler");
                theAcqDownloadScheduler.start();
            } else {
                theAcqDownloadScheduler = null;
            }
            if (Cnf.at("Server", "dissDownloadScheduler", true)) {
                _log.debug("Starting DissDownloadScheduler");
                theDissDownloadScheduler = new DissDownloadScheduler(this, "DissDownloadScheduler");
                theDissDownloadScheduler.start();
            } else {
                theDissDownloadScheduler = null;
            }
            if (Cnf.at("Server", "filterScheduler", true)) {
                _log.debug("Starting FilterScheduler");
                theFilterScheduler = new FilterScheduler(this, "FilterScheduler");
                theFilterScheduler.start();
            } else {
                theFilterScheduler = null;
            }
            if (Cnf.at("Server", "portalTrafficScheduler", true)) {
                _log.debug("Starting PortalTrafficScheduler");
                thePortalTrafficScheduler = new PortalTrafficScheduler("PortalTrafficScheduler", this::getECpdsBase,
                        DataFileAccessImpl.PORTAL_TRAFFIC_BUFFER);
                thePortalTrafficScheduler.start();
            } else {
                thePortalTrafficScheduler = null;
            }
            if (Cnf.at("Server", "aiApiTrafficScheduler", true)) {
                _log.debug("Starting AiApiTrafficScheduler");
                theAiApiTrafficScheduler = new AiApiTrafficScheduler("AiApiTrafficScheduler", this::getECpdsBase,
                        ApiUsage::drain, ApiUsage::restore);
                theAiApiTrafficScheduler.start();
            } else {
                theAiApiTrafficScheduler = null;
            }
            if (Cnf.at("Server", "portalBytesScheduler", true)) {
                _log.debug("Loading portal bytes snapshot from DB");
                _loadPortalBytesFromDb();
                _log.debug("Loading destination bytes snapshot from DB");
                _loadDestinationBytesFromDb();
                _log.debug("Starting PortalBytesScheduler");
                thePortalBytesScheduler = new PortalBytesScheduler("PortalBytesScheduler", this::getECpdsBase,
                        PORTAL_BYTES_FLUSH_BUFFER, DESTINATION_BYTES_FLUSH_BUFFER, PORTAL_BYTES_MAX_RETENTION_MS);
                thePortalBytesScheduler.start();
            } else {
                thePortalBytesScheduler = null;
            }
            if (Cnf.at("Server", "moverAvailabilityScheduler", true)) {
                _log.debug("Starting MoverAvailabilityScheduler");
                theMoverAvailabilityScheduler = new MoverAvailabilityScheduler("MoverAvailabilityScheduler",
                        this::getECpdsBase, MOVER_AVAILABILITY_BUFFER);
                theMoverAvailabilityScheduler.start();
            } else {
                theMoverAvailabilityScheduler = null;
            }
            ecmwf.ecpds.master.transfer.TransferServerProvider.getVolumeSnapshot(null);
            try {
                weatherAdministration.load();
            } catch (final Exception e) {
                _log.error("Network Weather control state unavailable; ordinary delivery is unaffected", e);
            }
            trafficAccountingMaintenance = new TrafficAccountingMaintenance(this::getECpdsBase, actualTraffic,
                    () -> actualTrafficReady);
            trafficAccountingMaintenance.start();
            weatherSourceScheduler = new WeatherSourceScheduler(this);
            weatherSourceScheduler.start();
            weatherPersistenceScheduler = new WeatherPersistenceScheduler(this);
            weatherPersistenceScheduler.start();
            try {
                weatherAutomation.load();
            } catch (Exception e) {
                _log.error("Weather automation configuration unavailable; discovery/probes remain disabled", e);
            }
            weatherAutomationScheduler = new WeatherAutomationScheduler(this);
            weatherAutomationScheduler.start();
            storageLifecycle.start();
            physicalLocations = ecmwf.ecpds.master.location.PhysicalLocationService
                    .configured(this::physicalLocationInventory);
            if (physicalLocations.enabled()) {
                physicalLocationScheduler = new MBeanScheduler("PhysicalLocationScheduler") {
                    @Override
                    public int nextStep() {
                        physicalLocations.tick();
                        return NEXT_STEP_DELAY;
                    }

                    @Override
                    public String getActivity() {
                        return physicalLocations.statistics();
                    }

                    @Override
                    public javax.management.MBeanInfo getMBeanInfo() {
                        final var base = super.getMBeanInfo();
                        final var attributes = new java.util.ArrayList<>(java.util.Arrays.asList(base.getAttributes()));
                        for (final var name : physicalLocations.measurements().keySet()) {
                            attributes.add(new javax.management.MBeanAttributeInfo(name, "java.lang.Long",
                                    "Physical location collector " + name, true, false, false));
                        }
                        return new javax.management.MBeanInfo(base.getClassName(), base.getDescription(),
                                attributes.toArray(javax.management.MBeanAttributeInfo[]::new), base.getConstructors(),
                                base.getOperations(), base.getNotifications());
                    }

                    @Override
                    public Object getAttribute(final String name)
                            throws javax.management.AttributeNotFoundException, javax.management.MBeanException {
                        final var value = physicalLocations.measurements().get(name);
                        return value != null ? value : super.getAttribute(name);
                    }
                };
                physicalLocationScheduler.setDelay(Timer.ONE_SECOND);
                physicalLocationScheduler.start();
            }
            _log.debug("Monitors to notify: {}", containersToNotify);
            _log.debug("Passwords allowed from: {}", allowedPasswordOn);
            localContainer.startPlugins();
            gribSnapshotThread = new Thread(new GribSnapshotWorker(this), "grib-snapshot-worker");
            gribSnapshotThread.setDaemon(true);
            gribSnapshotThread.start();
            // Trigger an initial forced host-location update in the background so that
            // forced GeoIP entries from the [GeoIP] config section are applied at startup.
            final var startupThread = new Thread(() -> {
                _log.info("Starting initial host location update");
                final var count = updateHostLocations();
                _log.info("Initial host location update completed ({} host(s) processed)", count);
            }, "startup-host-location-update");
            startupThread.setDaemon(true);
            startupThread.start();
        } catch (Exception | LinkageError e) {
            if (hostPasswordStaging != null) {
                hostPasswordStaging.close();
            }
            if (remoteServices != null) {
                remoteServices.close();
            }
            identityExtensions.close();
            throw e;
        }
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
     * Gets the management interface.
     *
     * @return the management interface
     */
    @Override
    public ManagementInterface getManagementInterface() {
        return management;
    }

    /**
     * Gets the data base interface.
     *
     * @return the data base interface
     */
    @Override
    public DataBaseInterface getDataBaseInterface() {
        return databaseAccess;
    }

    /**
     * Gets the attachment access interface.
     *
     * @return the attachment access interface
     */
    @Override
    public DataAccessInterface getAttachmentAccessInterface() {
        return attachmentAccess;
    }

    /**
     * Gets the data file access interface.
     *
     * @return the data file access interface
     */
    @Override
    public DataAccessInterface getDataFileAccessInterface() {
        return dataAccess;
    }

    /**
     * Gets the event script content.
     *
     * @return the event script content
     */
    public String getEventScriptContent() {
        return eventScriptContent.toString();
    }

    /**
     * Gets the destination.
     *
     * @param name
     *            the name
     *
     * @return the destination
     */
    @Override
    public Destination getDestination(final String name) {
        return getDataBase().getDestinationObject(name);
    }

    /**
     * Checks if is valid data file.
     *
     * This method is called by the cleaning scheduler on the DataMovers to check if a DataFile still exists and is
     * valid? Otherwise the DataFile is removed from the DataMover storage system. In case of error, the data file is
     * considered as valid to avoid its deletion.
     *
     * @param isProxy
     *            the is proxy
     * @param dataFileId
     *            the data file id
     *
     * @return true, if is valid data file
     */
    @Override
    public boolean isValidDataFile(final boolean isProxy, final long dataFileId) {
        try {
            // Should it be deleted already (after expiration)?
            return getECpdsBase().isValidDataFile(isProxy, dataFileId);
        } catch (final Throwable t) {
            // If we don't know let's keep it. For example we might have a
            // problem with the DataBase connection!
            _log.warn("No info for DataFile {}", dataFileId, t);
            return true;
        }
    }

    /**
     * The data cache. Allow getting latest update of the DataTransfer when calling method from The data cache!
     */
    public final transient DataTransferCache dataCache = transfer -> {
        final var fromCache = getDataTransferFromCache(transfer.getId());
        return fromCache != null ? fromCache : transfer;
    };

    /**
     * Gets the incoming user hash.
     *
     * @param incomingUser
     *            the incoming user
     *
     * @return the incoming user hash
     */
    @Override
    public String getIncomingUserHash(final String incomingUser) {
        try {
            final var user = getECpdsBase().getIncomingUser(incomingUser);
            return legacyIncomingUserHash(user, Cnf.at("LocalPasswords", "allowEmptyDataUserPasswords", false));
        } catch (final DataBaseException e) {
            return null;
        }
    }

    /**
     * Check whether an IncomingUser is configured for anonymous (password-free) access.
     *
     * @param incomingUser
     *            the incoming user name
     *
     * @return true if the user exists and has portal service set to open-access
     */
    @Override
    public boolean isAnonymousIncomingUser(final String incomingUser) {
        try {
            final var base = getECpdsBase();
            final var user = base.getIncomingUserObject(incomingUser);
            return user != null && "open-access".equals(user.getPortalService());
        } catch (final Throwable t) {
            _log.warn("isAnonymousIncomingUser", t);
            return false;
        }
    }

    /**
     * Get the current number of active connections for the specified incoming user across all data movers.
     *
     * @param incomingUser
     *            the incoming user name
     *
     * @return the active connection count
     */
    @Override
    public int getIncomingConnectionCount(final String incomingUser) {
        try {
            return _getIncomingConnectionCountFor(incomingUser);
        } catch (final Throwable t) {
            _log.warn("getIncomingConnectionCount", t);
            return -1;
        }
    }

    /**
     * Returns the total bytes transferred by the given portal user within the specified rolling window (milliseconds).
     *
     * @param userId
     *            the user id
     * @param upload
     *            true for upload bytes, false for download bytes
     * @param windowMs
     *            the rolling window in milliseconds
     *
     * @return total bytes within the window, or 0 if none recorded
     */
    @Override
    public long getPortalBytesUsed(final String userId, final boolean upload, final long windowMs)
            throws RemoteException {
        return _sumPortalBytes(userId, upload, windowMs);
    }

    @Override
    public List<PortalTraffic> getPortalTraffic(final String userId, final int hours) throws RemoteException {
        try {
            if (!isEmpty(userId) && hours > 0)
                return getECpdsBase().getRecentPortalTrafficByUser(userId, hours);
            return isEmpty(userId) ? getECpdsBase().getAllPortalTraffic()
                    : getECpdsBase().getPortalTrafficByUser(userId);
        } catch (final DataBaseException e) {
            _log.warn("getPortalTraffic userId={} hours={}", userId, hours, e);
            throw new RemoteException("getPortalTraffic", e);
        }
    }

    @Override
    public List<SystemMessage> getActiveSystemMessages() throws RemoteException {
        return getECpdsBase().getActiveSystemMessageList();
    }

    @Override
    public String getLoginPageContent() throws RemoteException {
        try {
            return getECpdsBase().getSysConfigValue(ecmwf.common.text.LoginPageContent.GROUP,
                    ecmwf.common.text.LoginPageContent.KEY);
        } catch (final Exception e) {
            throw new RemoteException("Unable to load login content", e);
        }
    }

    /**
     * Return a hash of the incoming user in the form user:password.
     *
     * @param user
     *            the user
     *
     * @return the string
     */
    private static String _getIncomingUserHash(final IncomingUser user) {
        return Format.getHash((user.getId() + ":" + user.legacyPassword()).getBytes(StandardCharsets.UTF_8));
    }

    static String legacyIncomingUserHash(final IncomingUser user, final boolean allowEmptyPassword) {
        final var legacy = user.legacyPassword();
        return user.passwordHash() == null && (LocalPassword.isSet(legacy) || allowEmptyPassword && "".equals(legacy))
                ? _getIncomingUserHash(user) : null;
    }

    static boolean matchesEmptyIncomingPassword(final IncomingUser user, final String submitted,
            final boolean allowEmptyPassword) {
        return allowEmptyPassword && user.passwordHash() == null && "".equals(user.legacyPassword())
                && ("".equals(submitted) || LocalPassword.equal(_getIncomingUserHash(user), submitted));
    }

    static boolean allowsEmptyLegacyS3Secret(final IncomingUser user, final boolean allowEmptyPassword) {
        return allowEmptyPassword && user.encryptedS3Secret() == null && "".equals(user.legacyPassword());
    }

    static boolean hasSignedS3Credential(final IncomingUser user, final boolean allowEmptyPassword) {
        return !"".equals(user.encryptedS3Secret())
                && (user.encryptedS3Secret() != null || LocalPassword.isSet(user.legacyPassword())
                        || allowsEmptyLegacyS3Secret(user, allowEmptyPassword))
                && ("open-access".equals(user.getPortalService())
                        || !user.getSynchronized() && !"self-service".equals(user.getPortalService()));
    }

    /**
     * Gets the s 3 authorization signature.
     *
     * @param incomingUser
     *            the incoming user
     * @param prefix
     *            the prefix
     * @param data
     *            the data
     * @param algorithm
     *            the algorithm
     *
     * @return the s 3 authorization signature
     */
    @Override
    public byte[] getS3AuthorizationSignature(final String incomingUser, final String prefix, final String data,
            final String algorithm) {
        try {
            final var user = getECpdsBase().getIncomingUser(incomingUser);
            if (!user.getActive()
                    || !hasSignedS3Credential(user, Cnf.at("LocalPasswords", "allowEmptyDataUserPasswords", false))) {
                return null;
            }
            final byte[] secret;
            if (user.encryptedS3Secret() != null) {
                secret = S3SigningSecret.decrypt(user.getId(), user.encryptedS3Secret());
            } else if (LocalPassword.isSet(user.legacyPassword()) || allowsEmptyLegacyS3Secret(user,
                    Cnf.at("LocalPasswords", "allowEmptyDataUserPasswords", false))) {
                secret = user.legacyPassword().getBytes(StandardCharsets.UTF_8);
            } else {
                return null;
            }
            final var prefixBytes = prefix.getBytes(StandardCharsets.UTF_8);
            final var key = Arrays.copyOf(prefixBytes, prefixBytes.length + secret.length);
            System.arraycopy(secret, 0, key, prefixBytes.length, secret.length);
            Arrays.fill(secret, (byte) 0);
            try {
                final var mac = Mac.getInstance(algorithm);
                mac.init(new SecretKeySpec(key, algorithm));
                return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            } finally {
                Arrays.fill(key, (byte) 0);
            }
        } catch (final Throwable t) {
            _log.warn("getS3AuthorizationSignature", t);
            return null;
        }
    }

    /**
     * Gets the incoming profile.
     *
     * @param incomingUser
     *            the incoming user
     * @param incomingPassword
     *            the incoming password
     * @param from
     *            the from
     *
     * @return the incoming profile
     *
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public void releaseConnectionSlot(final String incomingUser) throws RemoteException {
        synchronized (_connLockFor(incomingUser)) {
            final var deque = _pendingConnections.get(incomingUser);
            if (deque != null && !deque.isEmpty()) {
                final var iterator = deque.iterator();
                while (iterator.hasNext()) {
                    if (!iterator.next().snapshot()) {
                        iterator.remove();
                        break;
                    }
                }
                if (_log.isDebugEnabled())
                    _log.debug("releaseConnectionSlot for {}: pending={} confirmed={}", incomingUser, deque.size(),
                            _getIncomingConnectionCountFor(incomingUser));
            }
        }
    }

    @Override
    public String reserveGribSnapshotConnection(final String incomingUser) throws RemoteException {
        try {
            final var base = getECpdsBase();
            final var user = base.getIncomingUserObject(incomingUser);
            if (user == null || !user.getActive()) {
                throw new MasterException("Login failed");
            }
            final var setup = USER_PORTAL.getECtransSetup(base.getDataFromUserPolicies(user));
            final var limit = _getMaxConnectionsForSchedule(setup.getString(USER_PORTAL_MAX_CONNECTIONS_SCHEDULE),
                    LocalTime.now(ZoneOffset.UTC)).orElse(setup.getInteger(USER_PORTAL_MAX_CONNECTIONS));
            synchronized (_connLockFor(incomingUser)) {
                final var count = _getIncomingConnectionCountFor(incomingUser) + _countPendingFor(incomingUser);
                if (count >= limit) {
                    throw new MasterException("Maximum number of connections exceeded (" + count + ")");
                }
                final var token = java.util.UUID.randomUUID().toString();
                _pendingConnections.computeIfAbsent(incomingUser, _ -> new LinkedList<>())
                        .addLast(new PendingConnection(System.currentTimeMillis(), token, true));
                return token;
            }

        } catch (final Exception failure) {
            throw Format.getRemoteException("MasterServer=" + getRoot(), failure);
        }
    }

    @Override
    public void releaseGribSnapshotConnection(final String incomingUser, final String token) throws RemoteException {
        synchronized (_connLockFor(incomingUser)) {
            final var deque = _pendingConnections.get(incomingUser);
            if (deque != null && token != null) {
                deque.removeIf(reservation -> reservation.snapshot() && token.equals(reservation.id()));
            }
        }
    }

    /**
     * Gets the incoming profile.
     *
     * @param incomingUser
     *            the incoming user
     * @param incomingPassword
     *            the incoming password
     * @param from
     *            the from
     *
     * @return the incoming profile
     *
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public IncomingProfile getIncomingProfile(final String incomingUser, final String incomingPassword,
            final String from) throws RemoteException {
        return getIncomingProfile(incomingUser, incomingPassword, from, false);
    }

    @Override
    public IncomingProfile getSignedS3Profile(final String incomingUser, final String from) throws RemoteException {
        return getIncomingProfile(incomingUser, null, from, true);
    }

    private IncomingProfile getIncomingProfile(final String incomingUser, final String incomingPassword,
            final String from, final boolean signedS3) throws RemoteException {
        return getIncomingProfile(incomingUser, incomingPassword, from, signedS3, null);
    }

    record DirectSubscriberIdentity(long id, String actor, String email, Long createdTime, String credentialBinding) {
    }

    record DirectPasswordAdmission(IncomingProfile profile, String reservationId, DirectSubscriberIdentity subscriber,
            boolean externalAuthentication, boolean openAccountContext) {
        DirectPasswordAdmission(final IncomingProfile profile, final String reservationId) {
            this(profile, reservationId, null, false);
        }

        DirectPasswordAdmission(final IncomingProfile profile, final String reservationId,
                final DirectSubscriberIdentity subscriber) {
            this(profile, reservationId, subscriber, false);
        }

        DirectPasswordAdmission(final IncomingProfile profile, final String reservationId,
                final DirectSubscriberIdentity subscriber, final boolean externalAuthentication) {
            this(profile, reservationId, subscriber, externalAuthentication, false);
        }
    }

    /** Unselected local-password admission; never accepts context-only or source-verifier authentication. */
    DirectPasswordAdmission admitDirectPassword(final String user, final String password, final String from)
            throws RemoteException {
        final DirectPasswordAdmission[] admission = new DirectPasswordAdmission[1];
        getIncomingProfile(user, password, from, false, value -> admission[0] = value);
        return admission[0];
    }

    /** Captures the exact subscriber selected by actual completed Master password admission, never rediscovery. */
    DirectPasswordAdmission admitDirectSubscriber(final String user, final String password, final String from,
            final java.util.function.Function<ecmwf.common.database.PortalSubscriber, String> credentialBinding)
            throws RemoteException {
        final DirectPasswordAdmission[] admission = new DirectPasswordAdmission[1];
        getIncomingProfile(user, password, from, false, value -> admission[0] = value, true,
                java.util.Objects.requireNonNull(credentialBinding));
        return admission[0];
    }

    /** Captures one actual successful provider check; never replays the credential during authorization. */
    DirectPasswordAdmission admitDirectExternal(final String user, final String credentials, final String from)
            throws RemoteException {
        final DirectPasswordAdmission[] admission = new DirectPasswordAdmission[1];
        getIncomingProfile(user, credentials, from, false, value -> admission[0] = value, false, null, true);
        return admission[0];
    }

    /** Captures deliberate Master open-account admission, not authentication of an identified person. */
    DirectPasswordAdmission admitDirectOpenAccount(final String user, final String from) throws RemoteException {
        final DirectPasswordAdmission[] admission = new DirectPasswordAdmission[1];
        getIncomingProfile(user, "", from, false, value -> admission[0] = value, false, null, false, true);
        return admission[0];
    }

    IncomingProfile recheckDirectOpenAccount(final String actor, final String origin)
            throws RemoteException, MasterException {
        final var profile = getIncomingProfileNoAuth(actor);
        if (!actor.equals(profile.getIncomingUser().getId())
                || !"open-access".equals(profile.getIncomingUser().getPortalService())) {
            throw new MasterException("Open account admission unavailable");
        }
        checkIncomingOrigin(actor, origin, profile.getECtransSetup());
        return profile;
    }

    void releaseDirectPasswordAdmission(final String actor, final String reservationId) {
        synchronized (_connLockFor(actor)) {
            final var pending = _pendingConnections.get(actor);
            if (pending != null) {
                pending.removeIf(value -> !value.snapshot() && value.id().equals(reservationId));
            }
        }
    }

    private IncomingProfile getIncomingProfile(final String incomingUser, final String incomingPassword,
            final String from, final boolean signedS3,
            final java.util.function.Consumer<DirectPasswordAdmission> directAdmission) throws RemoteException {
        return getIncomingProfile(incomingUser, incomingPassword, from, signedS3, directAdmission, false, null);
    }

    private IncomingProfile getIncomingProfile(final String incomingUser, final String incomingPassword,
            final String from, final boolean signedS3,
            final java.util.function.Consumer<DirectPasswordAdmission> directAdmission, final boolean subscriberOnly,
            final java.util.function.Function<ecmwf.common.database.PortalSubscriber, String> credentialBinding)
            throws RemoteException {
        return getIncomingProfile(incomingUser, incomingPassword, from, signedS3, directAdmission, subscriberOnly,
                credentialBinding, false);
    }

    private IncomingProfile getIncomingProfile(final String incomingUser, final String incomingPassword,
            final String from, final boolean signedS3,
            final java.util.function.Consumer<DirectPasswordAdmission> directAdmission, final boolean subscriberOnly,
            final java.util.function.Function<ecmwf.common.database.PortalSubscriber, String> credentialBinding,
            final boolean externalOnly) throws RemoteException {
        return getIncomingProfile(incomingUser, incomingPassword, from, signedS3, directAdmission, subscriberOnly,
                credentialBinding, externalOnly, false);
    }

    private IncomingProfile getIncomingProfile(final String incomingUser, final String incomingPassword,
            final String from, final boolean signedS3,
            final java.util.function.Consumer<DirectPasswordAdmission> directAdmission, final boolean subscriberOnly,
            final java.util.function.Function<ecmwf.common.database.PortalSubscriber, String> credentialBinding,
            final boolean externalOnly, final boolean openOnly) throws RemoteException {
        final var _t0 = System.currentTimeMillis();
        String directReservation = null;
        PendingConnection reservedSlot = null;
        ecmwf.common.database.PortalSubscriber authenticatedSubscriber = null;
        boolean authenticatedExternal = false;
        boolean admittedOpenAccount = false;
        try {
            // Is it a valid user?
            final var base = getECpdsBase();
            final var user = base.getIncomingUserObject(incomingUser);
            if (user == null) {
                recordPortalAccessDenial(incomingUser, "Not found", from);
                throw new MasterException("Login failed");
            }
            if (directAdmission != null && (openOnly
                    ? !incomingUser.equals(user.getId()) || !"open-access".equals(user.getPortalService())
                    : incomingPassword == null || incomingPassword.isEmpty() || (externalOnly
                            ? !user.getSynchronized() || !"standard-login".equals(user.getPortalService())
                            : subscriberOnly ? !"self-service".equals(user.getPortalService())
                                    : user.getSynchronized() || !"standard-login".equals(user.getPortalService())))) {
                throw new MasterException("Direct password admission unavailable");
            }
            // Let's get the data from the user and the data policies!
            final var setup = USER_PORTAL.getECtransSetup(base.getDataFromUserPolicies(user));
            checkIncomingOrigin(incomingUser, from, setup);
            if (!user.getActive()) {
                recordPortalAccessDenial(incomingUser, "Disabled", from);
                throw new MasterException("Login failed");
            }
            if (signedS3) {
                if (!hasSignedS3Credential(user, Cnf.at("LocalPasswords", "allowEmptyDataUserPasswords", false))) {
                    throw new MasterException("Login failed");
                }
            } else if ("open-access".equals(user.getPortalService())) {
                // This is an open-access user so no authentication required!
                admittedOpenAccount = true;
            } else if (incomingPassword != null) {
                final var selfService = "self-service".equals(user.getPortalService());
                if (!selfService && user.getSynchronized()) {
                    // Auto-detect password versus one-time passcode, then delegate credential checks
                    // to the configured Master authentication extension.
                    boolean authenticated = false;
                    try {
                        authenticated = identityExtensions.authenticate(incomingUser, incomingPassword,
                                from) == AuthenticationProvider.Result.ACCEPTED;
                    } catch (IOException e) {
                        _log.warn("Incoming-user authentication provider unavailable");
                    }
                    if (!authenticated) {
                        recordPortalAccessDenial(incomingUser, "External authentication failed", from);
                        throw new MasterException("Login failed");
                    }
                    authenticatedExternal = true;
                } else {
                    // User/password authentication against the database
                    if (selfService) {
                        // For self-service users the IncomingUser's own password is NEVER accepted —
                        // only active subscriber passwords are valid. This ensures that switching a
                        // user's Portal Service to self-service takes effect immediately and that
                        // no admin password "back-door" can bypass the subscriber flow.
                        final var subscriber = base.findActiveSubscriberByPassword(incomingUser, incomingPassword);
                        if (subscriber == null) {
                            recordPortalAccessDenial(incomingUser, "Subscriber password authentication failed", from);
                            throw new MasterException("Login failed");
                        }
                        _log.debug("Subscriber {} authenticated as IncomingUser {}", subscriber.getPsbEmail(),
                                incomingUser);
                        if (subscriberOnly) {
                            final var matches = base.getPortalSubscribersByUser(incomingUser).stream().filter(
                                    value -> value.getPsbActive() && incomingPassword.equals(value.getPsbPassword()))
                                    .toList();
                            if (matches.size() != 1 || !java.util.Objects.equals(matches.getFirst().getPsbId(),
                                    subscriber.getPsbId())) {
                                throw new MasterException("Direct subscriber identity ambiguous");
                            }
                            authenticatedSubscriber = subscriber;
                        }
                    } else {
                        // Standard login: check the IncomingUser's own password
                        final var legacy = user.legacyPassword();
                        final var emptyPasswordMatches = matchesEmptyIncomingPassword(user, incomingPassword,
                                Cnf.at("LocalPasswords", "allowEmptyDataUserPasswords", false));
                        if (!user.hasPassword() && !emptyPasswordMatches) {
                            recordPortalAccessDenial(incomingUser, "Password not set", from);
                            _log.debug("Password not set for IncomingUser {}", incomingUser);
                            throw new MasterException("Login failed");
                        }
                        if (!emptyPasswordMatches
                                && LocalPassword.matches(user.passwordHash(), legacy, incomingPassword)) {
                            if (user.passwordHash() == null) {
                                migrateLocalPassword(base, user.getId(), legacy, true);
                            }
                        } else if (!emptyPasswordMatches && (user.passwordHash() != null || !LocalPassword.isSet(legacy)
                                || !LocalPassword.equal(_getIncomingUserHash(user), incomingPassword))) {
                            recordPortalAccessDenial(incomingUser, "Password authentication failed", from);
                            throw new MasterException("Login failed");
                        }
                    }
                }
            }
            // Let's check if the maximum number of connections have not been
            // reached for this user!
            final var maxConnections = _getMaxConnectionsForSchedule(
                    setup.getString(USER_PORTAL_MAX_CONNECTIONS_SCHEDULE), LocalTime.now(ZoneOffset.UTC))
                            .orElse(setup.getInteger(USER_PORTAL_MAX_CONNECTIONS));
            final PendingConnection reservation;
            synchronized (_connLockFor(incomingUser)) {
                final var confirmed = _getIncomingConnectionCountFor(incomingUser);
                final var pending = _countPendingFor(incomingUser);
                final var count = confirmed + pending;
                if (count >= maxConnections) {
                    final var message = "Maximum number of connections exceeded (" + count + ") [confirmed=" + confirmed
                            + ",pending=" + pending + "]";
                    recordPortalAccessDenial(incomingUser, message, from);
                    _log.warn("{} for IncomingUser {}", message, incomingUser);
                    throw new MasterException(message);
                }
                // Reserve a slot — will be released when the session appears in the next poll snapshot,
                // or will expire automatically after PENDING_CONNECTION_TTL_MS if the mover dies first
                reservation = new PendingConnection(System.currentTimeMillis(), java.util.UUID.randomUUID().toString(),
                        false);
                _pendingConnections.computeIfAbsent(incomingUser, _ -> new LinkedList<>()).addLast(reservation);
                directReservation = reservation.id();
                reservedSlot = reservation;
                if (_log.isDebugEnabled())
                    _log.debug("getIncomingProfile slot reserved for {}: confirmed={} pending={} (now {})",
                            incomingUser, confirmed, pending + 1, count + 1);
                final var minuteKey = incomingUser + "|"
                        + new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm").format(new java.util.Date());
                DataFileAccessImpl.PORTAL_TRAFFIC_BUFFER.computeIfAbsent(minuteKey, _ -> {
                    final var pt = new PortalTraffic();
                    pt.setUser(incomingUser);
                    pt.setTime(new java.sql.Timestamp((System.currentTimeMillis() / 60000L) * 60000L));
                    return pt;
                }).accumulate(1, 0, 0, 0, 0, 0);
            }
            // Check upload byte quota
            final var maxUploadBytes = setup.getByteSize(USER_PORTAL_MAX_UPLOAD_BYTES).size();
            final var uploadPeriod = setup.getOptionalDuration(USER_PORTAL_UPLOAD_PERIOD);
            final var uploadPeriodMs = uploadPeriod.map(Duration::toMillis).orElse(0L);
            if (maxUploadBytes > 0 && uploadPeriodMs > 0) {
                final var usedUpload = _sumPortalBytes(incomingUser, true, uploadPeriodMs);
                if (usedUpload >= maxUploadBytes) {
                    final var message = "Upload quota exceeded (" + ByteSize.of(usedUpload).toApproximateSize() + " of "
                            + ByteSize.of(maxUploadBytes).toApproximateSize() + " in the last "
                            + Format.formatDuration(uploadPeriodMs) + ")";
                    synchronized (_connLockFor(incomingUser)) {
                        final var pending = _pendingConnections.get(incomingUser);
                        if (pending != null)
                            pending.remove(reservation);
                    }
                    recordPortalAccessDenial(incomingUser, message, from);
                    _log.warn("{} for IncomingUser {}", message, incomingUser);
                    throw new MasterException(message);
                }
            }
            // Check download byte quota
            final var maxDownloadBytes = setup.getByteSize(USER_PORTAL_MAX_DOWNLOAD_BYTES).size();
            final var downloadPeriod = setup.getOptionalDuration(USER_PORTAL_DOWNLOAD_PERIOD);
            final var downloadPeriodMs = downloadPeriod.map(Duration::toMillis).orElse(0L);
            if (maxDownloadBytes > 0 && downloadPeriodMs > 0) {
                final var usedDownload = _sumPortalBytes(incomingUser, false, downloadPeriodMs);
                if (usedDownload >= maxDownloadBytes) {
                    final var message = "Download quota exceeded (" + ByteSize.of(usedDownload).toApproximateSize()
                            + " of " + ByteSize.of(maxDownloadBytes).toApproximateSize() + " in the last "
                            + Format.formatDuration(downloadPeriodMs) + ")";
                    synchronized (_connLockFor(incomingUser)) {
                        final var pending = _pendingConnections.get(incomingUser);
                        if (pending != null)
                            pending.remove(reservation);
                    }
                    recordPortalAccessDenial(incomingUser, message, from);
                    _log.warn("{} for IncomingUser {}", message, incomingUser);
                    throw new MasterException(message);
                }
            }
            // Look for the Destinations accessible to this user!
            final List<Destination> destinations = new ArrayList<>();
            Collections.addAll(destinations, base.getDestinationsForIncomingUser(incomingUser));
            for (final Destination destination : base.getDestinationsByUserPolicies(incomingUser)) {
                if (!destinations.contains(destination)) {
                    destinations.add(destination);
                }
            }
            if (destinations.isEmpty()) {
                recordPortalAccessDenial(incomingUser, "No associated Destinations", from);
                throw new MasterException("Login failed");
            }
            // Look for the Permissions associated to this user!
            final var permissions = base.getIncomingPermissionsForIncomingUser(incomingUser);
            if (permissions.isEmpty()) {
                recordPortalAccessDenial(incomingUser, "No associated Permissions", from);
                throw new MasterException("Login failed");
            }
            // Let's update with the last login informations!
            user.setLastLogin(new Timestamp(System.currentTimeMillis()));
            user.setLastLoginHost(from);
            if (setup.getBoolean(USER_PORTAL_UPDATE_LAST_LOGIN_INFORMATION)) { // Do we persist?
                base.update(user);
            }
            // Let's pass the data from data policies to the mover!
            user.setData(setup.getData());
            final var elapsed = System.currentTimeMillis() - _t0;
            if (elapsed > 100)
                _log.warn("getIncomingProfile for {} took {}ms (confirmed={} from={})", incomingUser, elapsed,
                        _getIncomingConnectionCountFor(incomingUser), from);
            final var profile = new IncomingProfile(user.withoutCredentials(), permissions, destinations);
            if (directAdmission != null) {
                if (externalOnly && !authenticatedExternal) {
                    throw new MasterException("Completed external authentication unavailable");
                }
                if (openOnly && !admittedOpenAccount) {
                    throw new MasterException("Completed open account admission unavailable");
                }
                final DirectSubscriberIdentity identity;
                if (subscriberOnly) {
                    if (authenticatedSubscriber == null || authenticatedSubscriber.getPsbId() == null
                            || authenticatedSubscriber.getPsbId() <= 0
                            || !incomingUser.equals(authenticatedSubscriber.getPsbInuId())
                            || !authenticatedSubscriber.getPsbActive()) {
                        throw new MasterException("Completed subscriber identity unavailable");
                    }
                    final var binding = credentialBinding.apply(authenticatedSubscriber);
                    if (binding == null || !binding.matches("[0-9a-f]{64}")) {
                        throw new MasterException("Completed subscriber binding unavailable");
                    }
                    identity = new DirectSubscriberIdentity(authenticatedSubscriber.getPsbId(), incomingUser,
                            authenticatedSubscriber.getPsbEmail(), authenticatedSubscriber.getPsbCreatedTime(),
                            binding);
                } else {
                    identity = null;
                }
                directAdmission.accept(new DirectPasswordAdmission(profile, reservation.id(), identity,
                        authenticatedExternal, admittedOpenAccount));
            }
            return profile;
        } catch (final Throwable t) {
            if (directAdmission != null && directReservation != null) {
                releaseDirectPasswordAdmission(incomingUser, directReservation);
            } else if (reservedSlot != null) {
                // The login failed after a slot was reserved: no session will ever release it, so give it back now
                // instead of letting it count against the user's limit until it expires.
                synchronized (_connLockFor(incomingUser)) {
                    final var pending = _pendingConnections.get(incomingUser);
                    if (pending != null)
                        pending.remove(reservedSlot);
                }
            }
            throw Format.getRemoteException("MasterServer=" + getRoot(), t);
        }
    }

    private void checkIncomingOrigin(final String incomingUser, final String from,
            final ecmwf.common.ectrans.ECtransSetup setup) throws MasterException {
        final var geoblocking = setup.getStringList(USER_PORTAL_GEOBLOCLING);
        var blocked = false;
        if (!geoblocking.isEmpty()) {
            blocked = true;
            if (isNotEmpty(from)) {
                final var ipAddress = from.split("@")[1];
                // Preserve the existing Master admission behavior, including unresolved/loopback origins.
                if (!"127.0.0.1".equals(ipAddress) && !"::1".equals(ipAddress)) {
                    try {
                        final var geo = DataBaseImpl.resolveGeoIp(ipAddress);
                        final var continent = geo.continent();
                        final var country = geo.country();
                        final var city = geo.city();
                        blocked = geoblocking.stream().anyMatch(str -> str.equalsIgnoreCase(continent)
                                || str.equalsIgnoreCase(country) || str.equalsIgnoreCase(city));
                        if (blocked) {
                            _log.warn("Geolocation restriction for incoming user {} ({}->{}->{})", incomingUser,
                                    continent, country, city);
                        }
                    } catch (final Throwable t) {
                        _log.warn("Getting location for {}", ipAddress, t);
                    }
                }
            }
        }
        if (blocked) {
            recordPortalAccessDenial(incomingUser, "Geolocation restriction", from);
            throw new MasterException("Login failed");
        }
    }

    private void recordPortalAccessDenial(final String userId, final String message, final String context) {
        DataFileAccessImpl.recordPortalAccessDenial(userId);
        if (_operationalEvents.isEnabled())
            _operationalEvents.emit("DEA", field("TimeStamp", Timestamp.from(Instant.now())), field("UserId", userId),
                    field("Message", message), field("Context", context));
    }

    /**
     * {@inheritDoc}
     *
     * Returns a fresh IncomingProfile for an already-authenticated user without re-running credential validation,
     * external authentication, connection-count checks, or last-login updates.
     */
    @Override
    public IncomingProfile getIncomingProfileNoAuth(final String incomingUser) throws RemoteException {
        try {
            final var base = getECpdsBase();
            final var user = base.getIncomingUserObject(incomingUser);
            if (user == null || !user.getActive()) {
                throw new MasterException("Login failed");
            }
            final var setup = USER_PORTAL.getECtransSetup(base.getDataFromUserPolicies(user));
            final List<Destination> destinations = new ArrayList<>();
            Collections.addAll(destinations, base.getDestinationsForIncomingUser(incomingUser));
            for (final Destination destination : base.getDestinationsByUserPolicies(incomingUser)) {
                if (!destinations.contains(destination)) {
                    destinations.add(destination);
                }
            }
            final var permissions = base.getIncomingPermissionsForIncomingUser(incomingUser);
            // Pass merged policy data to the profile (same as full auth path)
            user.setData(setup.getData());
            return new IncomingProfile(user.withoutCredentials(), permissions, destinations);
        } catch (final Throwable t) {
            throw Format.getRemoteException("MasterServer=" + getRoot(), t);
        }
    }

    @Override
    public NotificationHistory.Replay replayAvisoNotificationHistory(final String user, final String destination,
            final String target, final long after, final Long upper, final Long fromTime, final Long toTime,
            final int limit) throws RemoteException {
        if (notificationHistory == null) {
            throw new RemoteException("Notification history is disabled");
        }
        try {
            return notificationHistory.replayAviso(getIncomingProfileNoAuth(user), destination, target, after, upper,
                    fromTime, toTime, limit);
        } catch (final Exception e) {
            throw new RemoteException("Aviso notification replay failed", e);
        }
    }

    @Override
    public long currentAvisoNotificationSequence(final String user, final String destination) throws RemoteException {
        if (notificationHistory == null) {
            throw new RemoteException("Notification history is disabled");
        }
        try {
            return notificationHistory.currentAvisoSequence(getIncomingProfileNoAuth(user), destination);
        } catch (final Exception e) {
            throw new RemoteException("Aviso notification sequence unavailable", e);
        }
    }

    /**
     * Gets the transfer scheduler.
     *
     * @return the transfer scheduler
     *
     * @throws MasterException
     *             the master exception
     */
    public TransferScheduler getTransferScheduler() throws MasterException {
        if (theTransferScheduler == null) {
            throw new MasterException("TransferScheduler not started");
        }
        return theTransferScheduler;
    }

    /**
     * Check if a lock has not yet been set on the specific key. If the lock is not set then lock on behalf of the
     * object parameter otherwise return the object which has been used to lock the key. This method is dedicated to the
     * ECpdsPlugin which use it to avoid having parallel requests for the same transfer request.
     *
     * @param key
     *            the unique key
     * @param plugin
     *            the plugin
     *
     * @return the ecpds plugin interface
     */
    public ProgressInterface lockTransfer(final String key, final ProgressInterface plugin) {
        final ProgressInterface found;
        synchronized (currentTransfers) {
            if ((found = currentTransfers.get(key)) == null) {
                currentTransfers.put(key, plugin);
            }
        }
        return found;
    }

    /**
     * Lock a data file. This method is used by the ECpdsPlugin to record which DataFiles are in the process of being
     * retrieved without using a Download Scheduler.
     *
     * @param key
     *            the key
     */
    public void lockDataFile(final String key) {
        final var progress = currentTransfers.get(key);
        if (progress != null) {
            // The plugin is already registered.
            currentDataFiles.put(progress.getDataFileId(), progress);
        } else {
            // This shouldn't happen!
            _log.warn("Couldn't lock DataFile for key={}", key);
        }
    }

    /**
     * Unlock the data transfer and associated data file for the specified unique key, provided the caller is the one
     * who currently holds the lock. A caller whose own {@link #lockTransfer(String, ProgressInterface)} call was
     * rejected (i.e. someone else already held the key) must not be able to evict the actual owner's lock while it is
     * still in-flight - that race let two concurrent registrations for the same key both slip through and create
     * duplicate DataFile/DataTransfer rows.
     *
     * @param key
     *            the unique key of the data transfer
     * @param plugin
     *            the plugin releasing the lock; only removed if it is the current owner
     */
    public void unlockTransfer(final String key, final ProgressInterface plugin) {
        if (currentTransfers.remove(key, plugin)) {
            currentDataFiles.remove(plugin.getDataFileId());
        }
        if (currentTransfers.size() == 0) {
            // Just to make sure we don't have left over!
            _log.debug("DataTransfer lock queue size=0, DataFile lock queue size={}", currentDataFiles.size());
        }
    }

    /**
     * Check if the data transfer for the specified unique key is locked. This method is used by the DownloadScheduler
     * to avoid downloading a file which is still processed by the ECpdsPlugin.
     *
     * @param key
     *            the unique key of the data transfer
     *
     * @return true, if successful
     */
    public boolean transferIsLocked(final String key) {
        return currentTransfers.containsKey(key);
    }

    /**
     * Gets the download scheduler.
     *
     * @param acquisition
     *            the acquisition
     *
     * @return the download scheduler
     *
     * @throws MasterException
     *             the master exception
     */
    public DownloadScheduler getDownloadScheduler(final boolean acquisition) throws MasterException {
        final var downloadScheduler = acquisition ? theAcqDownloadScheduler : theDissDownloadScheduler;
        if (downloadScheduler == null) {
            throw new MasterException("DownloadScheduler not started");
        }
        return downloadScheduler;
    }

    /**
     * Gets the file in the host dir.
     *
     * @param host
     *            the host
     * @param temporary
     *            the temporary
     *
     * @return the file
     */
    static File _getHostOutputFile(final Host host, final boolean temporary) {
        final var setup = HOST_ACQUISITION.getECtransSetup(host.getData());
        final var fileName = new StringBuilder(HOST_OUTPUTS)
                .append(Format.formatValue(Integer.parseInt(host.getName()), 15));
        if (setup.getBoolean(HOST_ACQUISITION_LIST_SYNCHRONOUS)) {
            // The file if GZipped!
            fileName.append(temporary ? ".tmp" : "").append(".gz");
        } else {
            // This is a plain-text file
            fileName.append(".txt");
        }
        final var file = new File(fileName.toString());
        if (temporary) {
            final var parent = file.getParentFile();
            if (!parent.exists()) {
                parent.mkdirs();
            }
        }
        return file;
    }

    /**
     * Gets the transfer servers.
     *
     * @param file
     *            the file
     *
     * @return the transfer server[]
     *
     * @throws DataBaseException
     *             the data base exception
     */
    TransferServer[] _getTransferServers(final DataFile file) throws DataBaseException {
        return getECpdsBase().getTransferServersByDataFileId(file.getId());
    }

    /**
     * Gets the data transfers.
     *
     * @param dataFileId
     *            the data file id
     *
     * @return the data transfers
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public DataTransfer[] getDataTransfers(final long dataFileId) throws DataBaseException {
        return getECpdsBase().getDataTransfersByDataFileId(dataCache, dataFileId).toArray(new DataTransfer[0]);
    }

    /**
     * Gets the associations.
     *
     * @param associations
     *            the associations
     * @param destinationName
     *            the destination name
     *
     * @return the map
     */
    private static Map<String, Association> _getAssociations(final Association[] associations,
            final String destinationName) {
        final Map<String, Association> result = new ConcurrentHashMap<>();
        for (final Association association : associations) {
            if (destinationName.equals(association.getDestinationName())) {
                result.put(association.getHostName(), association);
            }
        }
        return result;
    }

    /**
     * Gets the aliases.
     *
     * @param aliases
     *            the aliases
     * @param destinationName
     *            the destination name
     *
     * @return the map
     */
    private static Map<String, Alias> _getAliases(final Alias[] aliases, final String destinationName) {
        final Map<String, Alias> result = new ConcurrentHashMap<>();
        for (final Alias alias : aliases) {
            if (destinationName.equals(alias.getDesName())) {
                result.put(alias.getDestinationName(), alias);
            }
        }
        return result;
    }

    /**
     * Gets the destination ecusers.
     *
     * @param ecusers
     *            the ecusers
     * @param destinationName
     *            the destination name
     *
     * @return the hashtable
     */
    private static Map<String, DestinationECUser> _getDestinationECUsers(final DestinationECUser[] ecusers,
            final String destinationName) {
        final Map<String, DestinationECUser> result = new ConcurrentHashMap<>();
        for (final DestinationECUser destinationECUser : ecusers) {
            if (destinationName.equals(destinationECUser.getDestinationName())) {
                result.put(destinationECUser.getECUserName(), destinationECUser);
            }
        }
        return result;
    }

    /**
     * Gets the destination scheduler cache.
     *
     * @param destinationName
     *            the destination name
     *
     * @return the destination scheduler cache
     *
     * @throws MonitorException
     *             the monitor exception
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     */
    public DestinationSchedulerCache getDestinationSchedulerCache(final String destinationName)
            throws MonitorException, MasterException, DataBaseException {
        return getDestinationSchedulerCache(destinationName, null);
    }

    /**
     * Gets the destination scheduler cache.
     *
     * @param destinationName
     *            the Destination name
     * @param statusCode
     *            the Status Code
     *
     * @return the destination scheduler cache
     *
     * @throws MonitorException
     *             the monitor exception
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     */
    public DestinationSchedulerCache getDestinationSchedulerCache(final String destinationName, final String statusCode)
            throws MonitorException, MasterException, DataBaseException {
        final var scheduler = getTransferScheduler();
        MonitoringThread monitoringThread;
        DestinationThread destinationThread;
        try {
            monitoringThread = scheduler.getMonitoringThread();
        } catch (final MasterException e) {
            monitoringThread = null;
        }
        try {
            destinationThread = scheduler.getDestinationThread(destinationName);
        } catch (final MasterException e) {
            destinationThread = null;
        }
        final var schedulerCache = new DestinationSchedulerCache();
        schedulerCache.setDestinationName(destinationName);
        schedulerCache.setPendingDataTransfersCount(scheduler.getPendingDataTransfersCount(destinationName));
        schedulerCache.setDestinationStatus(scheduler.getDestinationStatus(destinationName, statusCode));
        schedulerCache.setLastFailedTransfer(scheduler.getDestinationLastTransfer(destinationName, false));
        schedulerCache.setLastTransfer(scheduler.getDestinationLastTransfer(destinationName, true));
        if (monitoringThread != null) {
            schedulerCache.setMonitorManager(monitoringThread.getMonitorManager(destinationName));
        }
        if (destinationThread != null) {
            schedulerCache.setDestinationStep(destinationThread.getDestinationStep());
            schedulerCache.setDestinationSize(destinationThread.getSize());
            schedulerCache.setDestinationStartDate(destinationThread.getStartDate());
        }
        return schedulerCache;
    }

    /**
     * Gets the destination caches.
     *
     * @return the destination caches
     *
     * @throws MonitorException
     *             the monitor exception
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     */
    public Map<String, DestinationCache> getDestinationCaches()
            throws MonitorException, MasterException, DataBaseException {
        final var base = getECpdsBase();
        final var associations = base.getAssociationArray();
        final var ecusers = base.getDestinationECUserArray();
        final var aliases = base.getAliasArray();
        final var badDataTransfersCount = base.getBadDataTransfersCount();
        final var result = new HashMap<String, DestinationCache>();
        for (final Destination destination : base.getDestinationArray()) {
            final var destinationName = destination.getName();
            try {
                final var cache = new DestinationCache();
                cache.setDestination(destination);
                cache.setAssociations(_getAssociations(associations, destinationName));
                cache.setAliases(_getAliases(aliases, destinationName));
                cache.setDestinationECUsers(_getDestinationECUsers(ecusers, destinationName));
                cache.setBadDataTransfersCount(badDataTransfersCount.get(destinationName));
                cache.setDestinationSchedulerCache(
                        getDestinationSchedulerCache(destinationName, destination.getStatusCode()));
                result.put(destinationName, cache);
            } catch (final Throwable t) {
                _log.warn("Destination {} not added to DestinationCache", destinationName, t);
            }
        }
        return result;
    }

    /**
     * Gets the destination cache. This is called when a host or a destination is duplicated, so the calculation of the
     * number of bad data transfers is not relevant (0 if it is a new destination and same as before in the cache if it
     * is a new host).
     *
     * @param destinationName
     *            the destination name
     *
     * @return the destination cache
     *
     * @throws MonitorException
     *             the monitor exception
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     */
    public DestinationCache getDestinationCache(final String destinationName)
            throws MonitorException, MasterException, DataBaseException {
        final var base = getECpdsBase();
        final var destination = base.getDestination(destinationName);
        final var associations = base.getAssociationArray();
        final var ecusers = base.getDestinationECUserArray();
        final var aliases = base.getAliasArray();
        final var cache = new DestinationCache();
        cache.setDestination(destination);
        cache.setAssociations(_getAssociations(associations, destinationName));
        cache.setAliases(_getAliases(aliases, destinationName));
        cache.setDestinationECUsers(_getDestinationECUsers(ecusers, destinationName));
        cache.setBadDataTransfersCount(0);
        cache.setDestinationSchedulerCache(getDestinationSchedulerCache(destinationName, destination.getStatusCode()));
        return cache;
    }

    /**
     * Gets the ecpds base.
     *
     * @return the ecpds base
     */
    public ECpdsBase getECpdsBase() {
        return getDataBase(ECpdsBase.class);
    }

    /**
     * Gets the ticket repository.
     *
     * @return the ticket repository
     */
    public TicketRepository getTicketRepository() {
        return theTicketRepository;
    }

    /**
     * Purge data base.
     *
     * @param milliseconds
     *            the milliseconds
     */
    @Override
    public void purgeDataBase(final long milliseconds) {
        final var base = getECpdsBase();
        // DataBase maintenance (table optimization and generation of
        // statistics)!
        base.purgeDataBase(milliseconds);
        // Remove all the expired DataTransfers from the DataBase (delete
        // TransferHistory and DataTransfer elements and remove the links to the
        // IncomingHistory). If there are more than the specified number of
        // DataTransfer with the same Identity then the rest of the
        // DataTransfers are deleted. If the life time after expiration is more
        // than the one specified then the rest of the DataTransfers are deleted
        // as well. By default we keep all the files entries 210 days after
        // expiration and only 7 instances of the same file!
        final var removed = base.purgeExpiredDataTransfers(Cnf.at("DataBase", "maxIdentityCount", 7),
                Cnf.at("DataBase", "maxTransferLife", 210));
        _log.info("Removed {} DataTransfer(s) entries", removed);
        // Let's now purge all the active DataMovers!
        _purgeDataMovers();
        // And all ProxyHosts!
        _purgeProxyHosts();
    }

    /**
     * Immediately triggers both the database cleanup (purgeDataBase) and the physical-file purge scheduler
     * (PurgeScheduler). Intended to be called after a bulk mark-for-purge operation such as the test-environment reset.
     */
    public void triggerAllPurge() {
        _log.warn("triggerAllPurge: triggering purgeDataBase and PurgeScheduler immediately");
        purgeDataBase(System.currentTimeMillis());
        if (thePurgeScheduler != null) {
            thePurgeScheduler.wakeup();
        }
    }

    /**
     * Triggers a full disk scan on every connected data mover. Each mover will remove any files that are no longer
     * referenced in the database. Called after a bulk DB deletion so that orphaned files are cleaned up immediately
     * without waiting for the next scheduled scan cycle.
     */
    public void triggerAllMoverPurge() {
        _log.warn("triggerAllMoverPurge: triggering full disk scan on all data movers");
        for (final TransferServer server : getECpdsBase().getTransferServerArray()) {
            final var moverName = server.getName();
            final var mover = getDataMoverInterface(moverName);
            if (mover != null) {
                try {
                    _log.info("triggerAllMoverPurge: triggering purgeAll on DataMover {}", moverName);
                    mover.purgeAll();
                } catch (final Throwable t) {
                    _log.warn("triggerAllMoverPurge: failed to trigger purgeAll on DataMover {}", moverName, t);
                }
            }
        }
    }

    /**
     * Hard-deletes all DATA_TRANSFER, TRANSFER_HISTORY and DATA_FILE records from the database in a background thread,
     * then triggers a full disk scan on every data mover. Returns immediately so the caller (HTTP request) is not
     * blocked. Progress is visible in the MasterServer log.
     */
    public void deleteAllDataImmediatelyAsync() {
        _log.warn("deleteAllDataImmediatelyAsync: starting background hard-delete of all data records");
        CompletableFuture.runAsync(() -> {
            try {
                final var rows = getECpdsBase().deleteAllDataImmediately();
                _log.warn("deleteAllDataImmediatelyAsync: hard-deleted {} row(s) from database", rows);
                triggerAllMoverPurge();
                _log.warn("deleteAllDataImmediatelyAsync: completed — all data movers notified");
            } catch (final Throwable t) {
                _log.error("deleteAllDataImmediatelyAsync: failed", t);
            }
        });
    }

    /**
     * Go through every ProxyHost and check for the DataFiles which should be deleted.
     */
    private void _purgeProxyHosts() {
        _log.debug("Starting ProxyHosts purge");
        try (var it = getECpdsBase().getExistingStorageDirectoriesPerProxyHost()) {
            final List<ExistingStorageDirectory> directories = new ArrayList<>();
            String proxyHostName = null;
            while (it.hasNext()) {
                final var directory = it.next();
                // Do we process a new ProxyHostName?
                if (proxyHostName == null || !proxyHostName.equals(directory.getProxyHostName())) {
                    // Do we have any directories to process?
                    _processStorageDirectoriesOnProxyHosts(directories);
                    directories.clear();
                    // Let's add the current one and start with the new
                    // ProxyHostName!
                    proxyHostName = directory.getProxyHostName();
                }
                // Add the new directory to the list for the current
                // ProxyHost!
                directories.add(directory);
            }
            // Do we have directories left to process?
            _processStorageDirectoriesOnProxyHosts(directories);
        } catch (final Throwable t) {
            _log.warn("purgeProxyHosts", t);
        }
    }

    /**
     * _process storage directories on proxy hosts.
     *
     * @param directories
     *            the directories
     */
    private void _processStorageDirectoriesOnProxyHosts(final List<ExistingStorageDirectory> directories) {
        // Do we have anything to process?
        if (!directories.isEmpty()) {
            final var base = getECpdsBase();
            final var proxyHostName = directories.get(0).getProxyHostName();
            try {
                final var proxyHost = base.getHost(proxyHostName);
                TransferScheduler.purge(base.getTransferServers(proxyHost.getTransferGroupName()), proxyHost,
                        directories);
            } catch (final Throwable t) {
                if (Format.isRemoteException(t)) {
                    _log.warn("Purging ProxyHost {} - {}", proxyHostName, Format.getMessage(t));
                } else {
                    _log.warn("Purging ProxyHost {}", proxyHostName, t);
                }
            }
        }
    }

    /**
     * Go through every DataMover and check for the DataFiles which should be deleted.
     */
    private void _purgeDataMovers() {
        _log.debug("Starting DataMovers purge");
        try (var it = getECpdsBase().getExistingStorageDirectories()) {
            final List<ExistingStorageDirectory> directories = new ArrayList<>();
            String transferGroupName = null;
            while (it.hasNext()) {
                final var directory = it.next();
                // Do we process a new TransferGroupName?
                if (transferGroupName == null || !transferGroupName.equals(directory.getTransferGroupName())) {
                    // Do we have any directories to process?
                    _processStorageDirectoriesOnDataMovers(directories);
                    directories.clear();
                    // Let's add the current one and start with the new
                    // TransferGroupName!
                    transferGroupName = directory.getTransferGroupName();
                }
                // Add the new directory to the list for the current
                // TransferGroup!
                directories.add(directory);
            }
            // Do we have directories left to process?
            _processStorageDirectoriesOnDataMovers(directories);
        } catch (final Throwable t) {
            _log.warn("purgeDataMovers", t);
        }
    }

    /**
     * Publish MQTT message to all transfers servers from all transfer groups.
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
    public void publishToMQTTBroker(final String topic, final int qos, final long expiryInterval,
            final String contentType, final String clientId, final String payload, final boolean retain) {
        // Publish to all transfer servers from all transfer groups!
        for (final TransferServer server : getECpdsBase().getTransferServerArray()) {
            final var moverName = server.getName();
            final var mover = getDataMoverInterface(moverName);
            if (mover != null) {
                try {
                    _log.debug(
                            "Publish MQTT message on DataMover {} with topic {} (qos={},expiryInterval={},contentType={},clientId={},retain={})",
                            moverName, topic, qos, expiryInterval, contentType, clientId, retain);
                    mover.publishToMQTTBroker(topic, qos, expiryInterval, contentType, clientId, payload, retain);
                } catch (final Throwable t) {
                    _log.warn("Publishing MQTT message on DataMover {}", moverName, t);
                }
            }
        }
    }

    String publishToMQTTBrokerConfirmed(final DataTransfer transfer, final long publicationId, final String topic,
            final int qos, final long expiryInterval, final String contentType, final String clientId,
            final String payload, final boolean retain) {
        final var activity = getMQTTActivity();
        final var outcomes = new ArrayList<String>();
        activity.message(publicationId, topic, qos >= 0 && qos <= 2 ? qos : 1, retain, payload, contentType);
        for (final TransferServer server : getECpdsBase().getTransferServerArray()) {
            final var name = server.getName();
            final var mover = getDataMoverInterface(name);
            final MQTTPublishResult result;
            if (mover == null) {
                result = new MQTTPublishResult("FAILED", "Mover is not connected; publish was not attempted");
            } else {
                result = publishToMQTTMover(mover, name, topic, qos, expiryInterval, contentType, clientId, payload,
                        retain);
            }
            activity.broker(publicationId, name, result.status(), result.reason());
            outcomes.add(result.status());
            _operationalEvents.mqttNotification(transfer, publicationId, name, topic, qos, retain,
                    payload.getBytes(StandardCharsets.UTF_8).length, result.status());
        }
        if (outcomes.isEmpty()) {
            _operationalEvents.mqttNotification(transfer, publicationId, "", topic, qos, retain,
                    payload.getBytes(StandardCharsets.UTF_8).length, "FAILED");
        }
        activity.complete(publicationId);
        return MQTTActivity.transferHistorySummary(publicationId, outcomes);
    }

    private MQTTPublishResult publishToMQTTMover(final MoverInterface mover, final String name, final String topic,
            final int qos, final long expiryInterval, final String contentType, final String clientId,
            final String payload, final boolean retain) {
        try {
            return mover.publishToMQTTBrokerConfirmed(topic, qos, expiryInterval, contentType, clientId, payload,
                    retain);
        } catch (final Exception e) {
            if (MQTTPublishResult.unsupportedMethod(e)) {
                // This dispatch error proves the new method was never invoked.
                try {
                    mover.publishToMQTTBroker(topic, qos, expiryInterval, contentType, clientId, payload, retain);
                    return new MQTTPublishResult("UNCONFIRMED",
                            "Legacy Mover accepted the RPC but cannot report broker completion; upgrade this Mover");
                } catch (final Exception legacyFailure) {
                    _log.warn("Publishing MQTT notification through legacy DataMover {}", name, legacyFailure);
                    return new MQTTPublishResult("UNCONFIRMED", "Legacy Mover publish RPC failed");
                }
            }
            // A failed RPC cannot prove whether the broker accepted the message. Never retry here.
            _log.warn("Awaiting MQTT publication result from DataMover {}", name, e);
            return new MQTTPublishResult("UNCONFIRMED",
                    "Mover RPC did not return a broker result; check connectivity and Master/Mover versions");
        }
    }

    boolean publishNotificationOutbox(final ecmwf.common.database.NotificationOutboxStore.Delivery delivery) {
        final var mover = getDataMoverInterface(delivery.mover());
        if (mover == null) {
            return false;
        }
        try {
            final var result = mover.publishToMQTTBrokerConfirmed(delivery.topic(), 1, 0,
                    "application/cloudevents+json", "", delivery.payload(), false);
            if (!"ACCEPTED".equals(result.status())) {
                _log.warn("Notification outbox delivery {} to {} was {}", delivery.id(), delivery.mover(),
                        result.status());
                return false;
            }
            return true;
        } catch (final Exception e) {
            _log.warn("Notification outbox delivery {} to {} was unconfirmed", delivery.id(), delivery.mover(), e);
            return false;
        }
    }

    /**
     * Remove MQTT retain message from all transfers servers from all transfer groups.
     *
     * @param topic
     *            the topic
     */
    public void removeFromMQTTBroker(final String topic) {
        // Remove from all transfer servers from all transfer groups!
        for (final TransferServer server : getECpdsBase().getTransferServerArray()) {
            final var moverName = server.getName();
            final var mover = getDataMoverInterface(moverName);
            if (mover != null) {
                try {
                    _log.debug("Remove MQTT retain message on DataMover {} with topic {}", moverName, topic);
                    mover.removeFromMQTTBroker(topic);
                } catch (final Throwable t) {
                    _log.warn("Removing MQTT retain message on DataMover {}", moverName, t);
                }
            }
        }
    }

    /**
     * Get the number of clients connected to all the MQTT brokers.
     *
     * @return the MQTT clients count
     */
    public int getMQTTClientsCount() {
        // Remove from all transfer servers from all transfer groups!
        var count = 0;
        for (final TransferServer server : getECpdsBase().getTransferServerArray()) {
            final var moverName = server.getName();
            final var mover = getDataMoverInterface(moverName);
            if (mover != null) {
                try {
                    final var countFromMover = mover.getMQTTClientsCount();
                    if (countFromMover > 0) {
                        count += countFromMover;
                    }
                } catch (final Throwable t) {
                    if (Format.isRemoteException(t)) {
                        _log.warn("Getting MQTT clients count on DataMover {} - {}", moverName, Format.getMessage(t));
                    } else {
                        _log.warn("Getting MQTT clients count on DataMover {}", moverName, t);
                    }
                }
            }
        }
        return count;
    }

    /**
     * _process storage directories on data movers.
     *
     * @param directories
     *            the directories
     */
    private void _processStorageDirectoriesOnDataMovers(final List<ExistingStorageDirectory> directories) {
        // Do we have anything to process?
        if (!directories.isEmpty()) {
            final var base = getECpdsBase();
            final var transferGroupName = directories.get(0).getTransferGroupName();
            try {
                // For this group go through all its data movers!
                for (final TransferServer server : base.getTransferServers(transferGroupName)) {
                    final var moverName = server.getName();
                    final var mover = getDataMoverInterface(moverName);
                    if (mover != null) {
                        try {
                            // Purge on the data mover!
                            _log.debug("Starting purge activity on DataMover {} with {} directories to process",
                                    moverName, directories.size());
                            mover.purge(directories);
                        } catch (final Throwable t) {
                            if (Format.isRemoteException(t)) {
                                _log.warn("Starting purge on DataMover {} - {}", moverName, Format.getMessage(t));
                            } else {
                                _log.warn("Starting purge on DataMover {}", moverName, t);
                            }
                        }
                    }
                }
            } catch (final Throwable t) {
                _log.warn("Purging TransferGroup {}", transferGroupName, t);
            }
        }
    }

    /**
     * Delete data file.
     *
     * @param file
     *            the file
     *
     * @return true, if successful
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public boolean deleteDataFile(final DataFile file) throws DataBaseException {
        try (final var _ = ecmwf.ecpds.master.storage.StorageFileLocks.read(file.getId())) {
            return TransferScheduler.purge(_getTransferServers(file), file).complete;
        }
    }

    /**
     * Purge data file.
     *
     * @param file
     *            the file
     * @param byAndFrom
     *            the by and from
     *
     * @return the purge result
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public PurgeResult purgeDataFile(final DataFile file, final String byAndFrom) throws DataBaseException {
        try (final var _ = ecmwf.ecpds.master.storage.StorageFileLocks.read(file.getId())) {
            return purgeDataFileLocked(file, byAndFrom);
        }
    }

    private PurgeResult purgeDataFileLocked(final DataFile file, final String byAndFrom) throws DataBaseException {
        // Let's do the purge!
        final var start = System.currentTimeMillis();
        final var result = TransferScheduler.purge(_getTransferServers(file), file);
        if (result.complete) {
            _log.debug("DataFile-{} successfully deleted", file.getId());
            final var base = getECpdsBase();
            // Get all the DataTransfers related to this DataFile!
            final var relatedTransfers = base.getDataTransfersByDataFileId(dataCache, file.getId(), true);
            // Add a new history for every DataTransfer related to
            // this DataFile to inform about the purge!
            final var duration = Format.formatDuration(System.currentTimeMillis() - start);
            for (final DataTransfer transfer : relatedTransfers) {
                if (isNotEmpty(byAndFrom)) {
                    transfer.setComment("Purge completed in " + duration
                            + (!result.transferServers.isEmpty() ? " on " + Format.toList(result.transferServers) : "")
                            + " " + byAndFrom);
                    addTransferHistory(transfer);
                }
                // If this DataTransfer was transmitted to a ProxyHost then
                // we have to delete the DataFile on the ProxyHost as well!
                final var proxyHost = transfer.getProxyHost();
                if (proxyHost != null && proxyHost.getActive()) {
                    try {
                        final var purge = TransferScheduler
                                .purge(getECpdsBase().getTransferServers(file.getTransferGroupName()), proxyHost, file);
                        _log.debug("Deletion of DataFile-{} on ProxyHost-{}:{}", file.getId(), proxyHost.getName(),
                                purge.complete);
                    } catch (final Throwable t) {
                        _log.warn("Deletion of DataFile-{} on ProxyHost-{}: false", file.getId(), proxyHost.getName(),
                                t);
                    }
                }
            }
            // Now let's tag the DataFile as deleted!
            base.purgeDataFile(file.getId());
            // Make sure this file is not in the cache anymore as it was deleted from the
            // database!
            base.clearCache(DataFile.class, List.of(file.getId()));
        }
        return result;
    }

    /**
     * The Class FilterEfficiency.
     */
    private static final class FilterEfficiency {

        /** The destination name. */
        String destinationName = null;

        /** The pattern name. */
        String pattern = null;

        /** The date. */
        long date = -1;

        /** The count. */
        int totalNumberOfFiles = 0;

        /** The filter count. */
        int totalNumberOfProcessedFiles = 0;

        /** The size. */
        long totalSize = 0;

        /** The filter size. */
        long totalProcessedSize = 0;

        /**
         * To string.
         *
         * @return the string
         */
        @Override
        public String toString() {
            return destinationName + "|" + totalNumberOfFiles + "|" + totalSize + "|" + totalNumberOfProcessedFiles
                    + "|" + totalProcessedSize + "|"
                    + Format.formatPercentage(totalNumberOfFiles, totalNumberOfProcessedFiles) + "|"
                    + Format.formatPercentage(totalSize, totalSize - totalProcessedSize);
        }

        /**
         * Get the content specifically formated for the email.
         *
         * @return the email content
         */
        String getEmailContent() {
            return "Destination Name: " + destinationName + "\nDate: " + Format.formatTime(date) + "\nFile Pattern: "
                    + (isNotEmpty(pattern) ? pattern : "(.*)") + "\nTotal Number of Eligible Files: "
                    + totalNumberOfFiles + "\nTotal Size of Eligible Files: " + Format.formatSize(totalSize)
                    + "\nNumber of Eligible Files Processed: " + totalNumberOfProcessedFiles
                    + "\nTotal Size After Processing: " + Format.formatSize(totalProcessedSize) + "\n"
                    + Format.formatPercentage(totalNumberOfFiles, totalNumberOfProcessedFiles)
                    + " of Eligible Files Processed\nData Reduced by "
                    + Format.formatPercentage(totalSize, totalSize - totalProcessedSize);
        }
    }

    /**
     * Compute the filter efficiency. The result is sent to the specified email address.
     *
     * @param destinationName
     *            the destination name
     * @param email
     *            the email address
     * @param filter
     *            the filter
     * @param date
     *            the date
     * @param includeStdby
     *            specify if should include Stdby files or not?
     * @param pattern
     *            specify if should include Stdby files or not?
     *
     * @return the filter efficiency
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public String computeFilterEfficiency(final String destinationName, final String email, final String filter,
            final long date, final boolean includeStdby, final String pattern) throws DataBaseException {
        // Just make sure the Destination exists!
        getECpdsBase().getDestination(destinationName);
        final ConfigurableRunnable thread = new ConfigurableRunnable() {
            @Override
            public void configurableRun() {
                final var to = date + Timer.ONE_DAY;
                final var efficiency = new FilterEfficiency();
                efficiency.destinationName = destinationName;
                efficiency.pattern = pattern;
                efficiency.date = date;
                try (var it = getECpdsBase().getDataTransfersByDestinationAndTargetOnDateIterator(destinationName, null,
                        new Date(date), new Date(to))) {
                    _log.info("Processing Destination {} from {} to {}", () -> destinationName,
                            () -> Format.formatTime(date), () -> Format.formatTime(to));
                    var count = 0;
                    while (it.hasNext()) {
                        final var dataTransfer = it.next();
                        if (isNotEmpty(pattern)) {
                            final var target = dataTransfer.getTarget();
                            boolean selected;
                            try {
                                selected = target.matches(pattern);
                            } catch (final PatternSyntaxException e) {
                                _log.debug("Pattern matching {} -> {}", target, pattern, e);
                                selected = false;
                            }
                            if (!selected) {
                                _log.debug("NOT Processing DataTransfer-{}", dataTransfer.getId());
                                continue;
                            }
                        }
                        _log.debug("Processing DataTransfer-{} (count={})", dataTransfer.getId(), ++count);
                        var dataFile = dataTransfer.getDataFile();
                        if (dataFile.getFileSystem() == null || !dataFile.getDownloaded() || dataFile.getDeleted()
                                || !includeStdby && StatusFactory.HOLD.equals(dataTransfer.getStatusCode())) {
                            continue;
                        }
                        final var currentFilter = dataFile.getFilterName();
                        if (!filter.equalsIgnoreCase(currentFilter) || dataFile.getFilterSize() == -1) {
                            dataFile.setFilterName(filter);
                            dataFile = TransferScheduler.filter(_getTransferServers(dataFile), dataFile, true).dataFile;
                        }
                        efficiency.totalNumberOfFiles++;
                        efficiency.totalSize += dataFile.getSize();
                        if (dataFile.getFilterSize() == -1) {
                            efficiency.totalProcessedSize += dataFile.getSize();
                            _log.warn("Could not get filter size for DataFile {} in Destination {}", dataFile.getId(),
                                    destinationName);
                        } else if (dataFile.getSize() <= dataFile.getFilterSize()) {
                            efficiency.totalProcessedSize += dataFile.getSize();
                            if (_log.isWarnEnabled()) {
                                _log.warn("Original DataFile {} smaller than Filtered DataFile ({}<={})",
                                        dataFile.getId(), Format.formatSize(dataFile.getSize()),
                                        Format.formatSize(dataFile.getFilterSize()));
                            }
                        } else {
                            if (_log.isInfoEnabled()) {
                                _log.info("DataFile {} larger than Filtered DataFile ({}>{})", dataFile.getId(),
                                        Format.formatSize(dataFile.getSize()),
                                        Format.formatSize(dataFile.getFilterSize()));
                            }
                            efficiency.totalProcessedSize += dataFile.getFilterSize();
                            efficiency.totalNumberOfProcessedFiles++;
                        }
                    }
                } catch (final Throwable t) {
                    // If an error occurred then we send an email to the
                    // specified address and we stop the computation!
                    _log.warn("Error occurred while computing efficiency of {} on {}", filter, destinationName, t);
                    if (isNotEmpty(email))
                        sendECpdsMessage(email,
                                "Error occurred while computing efficiency of " + filter + " on " + destinationName,
                                Format.getMessage(t));
                    return;
                }
                // Record the result in the logs!
                _log.info(efficiency::toString);
                // Send the outcome at the specified email address!
                if (isNotEmpty(email))
                    sendECpdsMessage(email, "Efficiency of " + filter + " on " + destinationName,
                            efficiency.getEmailContent());
            }
        };
        thread.execute();
        // Message for the user!
        return "Task started on " + getRoot() + " to compute efficiency of " + filter + " on " + destinationName
                + ". Once completed, the outcome will be sent to " + email + ".";
    }

    /**
     * Gets the mover report.
     *
     * @param proxyHost
     *            the proxy host
     *
     * @return the mover report
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    public String getMoverReport(final Host proxyHost) throws DataBaseException, IOException {
        if (!HostOption.PROXY.equals(proxyHost.getType())) {
            throw new IOException(
                    "Report only available through a ProxyHost: " + proxyHost.getName() + " (not a ProxyHost)");
        }
        return TransferScheduler.getMoverReport(proxyHost);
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
     * @throws DataBaseException
     *             the data base exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    public String getHostReport(final Host proxyHost, final Host host) throws DataBaseException, IOException {
        if (!HostOption.PROXY.equals(proxyHost.getType())) {
            throw new IOException(
                    "Report only available through a ProxyHost: " + proxyHost.getName() + " (not a ProxyHost)");
        }
        final var hostName = host.getHost();
        if (hostName == null || hostName.isEmpty() || hostName.indexOf("$") != -1) {
            throw new IOException("Report not available for: " + hostName + " (name only resolved at runtime)");
        }
        return TransferScheduler.getHostReport(proxyHost, host);
    }

    /**
     * Clean the Data Window of the selected Host.
     *
     * @param host
     *            the host
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    public void cleanDataWindow(final Host host) throws DataBaseException, IOException {
        HostCleaning.cleanHost(getECpdsBase(), host);
    }

    /**
     * Reset the host stats of the selected Host.
     *
     * @param host
     *            the host
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public void resetHostStats(final Host host) throws DataBaseException {
        final var hostId = host.getName();
        try (final var mutex = hostStatsMutexProvider.getMutex(hostId)) {
            synchronized (mutex.lock()) {
                try {
                    _log.debug("Resetting HostStats for Host-{}", hostId);
                    getDataBase().update(new HostStats(host.getHostStatsId()));
                } catch (final Throwable e) {
                    _log.warn("Resetting HostStats for Host-{}", hostId, e);
                }
            }
        }
    }

    /**
     * Get a report for the specified Host.
     *
     * @param host
     *            the host
     *
     * @return the report
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     * @throws TransferServerException
     */
    public String getReport(final Host host) throws DataBaseException, IOException, TransferServerException {
        final var hostName = host.getHost();
        if (hostName == null || hostName.isEmpty() || hostName.indexOf("$") != -1) {
            throw new IOException("Report not available for: " + hostName + " (name only resolved at runtime)");
        }
        Throwable throwable = null;
        for (final TransferServer current : new TransferServerProvider("report", host.getTransferGroupName())
                .getTransferServersByLeastActivity()) {
            final var moverName = current.getName();
            final MoverInterface mover;
            if ((mover = getDataMoverInterface(moverName)) == null) {
                _log.warn("DataMover {} NOT available for report", moverName);
                continue;
            }
            try {
                _log.debug("Getting report for {} on {}", host.getName(), moverName);
                return mover.getReport(host);
            } catch (final Throwable t) {
                throwable = t;
                continue;
            }
        }
        throw new IOException(throwable != null ? "Failed on all " + host.getTransferGroupName() + " DataMover(s)"
                : "No " + host.getTransferGroupName() + " DataMover available", throwable);
    }

    /**
     * Check whether the acquisition scheduler currently has a live thread running for the specified Host.
     *
     * @param host
     *            the host
     *
     * @return true if an acquisition thread for this host is active right now
     */
    public boolean isAcquisitionRunning(final Host host) {
        if (theAcquisitionScheduler == null) {
            return false;
        }
        final var thread = theAcquisitionScheduler._acquisitionThreads.get(host.getName());
        return thread != null && !theAcquisitionScheduler._toRemove.contains(host.getName()) && thread.isAlive();
    }

    /**
     * Trigger acquisition for the specified Host immediately by resetting the acquisition time, causing the
     * AcquisitionScheduler to pick it up on its next cycle. Does nothing if the host is already running.
     *
     * @param host
     *            the host
     *
     * @throws DataBaseException
     *             if the database update fails
     */
    public void triggerAcquisition(final Host host) throws DataBaseException {
        if (isAcquisitionRunning(host)) {
            _log.debug("Trigger acquisition skipped — Host-{} is already running", host.getName());
            return;
        }
        _log.debug("Triggering acquisition for Host-{}", host.getName());
        getDataBase().update(new HostOutput(host.getHostOutputId()));
    }

    /**
     * Get the output for the specified Host. This is used by the monitoring interface.
     *
     * @param host
     *            the host
     *
     * @return the output
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    public RemoteInputStreamImp getOutput(final Host host) throws IOException {
        final var path = Paths.get(_getHostOutputFile(host, false).getAbsolutePath());
        final var file = path.toFile();
        if (!file.exists() || !file.canRead() || (file.length() <= 0)) {
            // There is no such file yet!
            final var out = new ByteArrayOutputStream();
            final var gzip = new GZIPOutputStream(out, Deflater.NO_COMPRESSION);
            gzip.write("[n/a]".getBytes());
            gzip.close();
            return new RemoteInputStreamImp(new ByteArrayInputStream(out.toByteArray()));
        }
        // The file exits, is readable and is not empty so let's send its content!
        if (path.toFile().getName().endsWith(".gz")) {
            // This is a compressed file, so nothing to do
            return new RemoteInputStreamImp(Files.newInputStream(path));
        } else {
            // We have to compress the file content
            final var os = new ByteArrayOutputStream();
            try (final var gos = new GZIPOutputStream(os); final var in = Files.newInputStream(path)) {
                in.transferTo(gos);
            }
            return new RemoteInputStreamImp(new ByteArrayInputStream(os.toByteArray()));
        }
    }

    /**
     * Execute a Directory script on the appropriate DataMover and return the GZIPped result.
     *
     * @param host
     *            the host whose transfer group is used to select a DataMover
     * @param script
     *            the script content (e.g. "python:..." or "js:...")
     *
     * @return a GZIPped input stream containing the script output
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     * @throws TransferServerException
     *             if no DataMover is available in the host's transfer group
     * @throws DataBaseException
     *             the data base exception
     */
    public String execDirScript(final Host host, final String script)
            throws IOException, TransferServerException, DataBaseException {
        // Resolve all variables that are available at test time (same substitutions as production).
        // Transfer-specific variables ($dataFile[...], $dataTransfer[...], etc.) require a live
        // DataTransfer and are left unreplaced — acceptable in a test context.
        final var sb = new StringBuilder(script);
        Format.replaceAll(sb, "$host[name]", host.getName());
        Format.replaceAll(sb, "$host[comment]", host.getComment());
        Format.replaceAll(sb, "$host[data]", host.getData());
        Format.replaceAll(sb, "$host[checkFilename]", host.getCheckFilename());
        Format.replaceAll(sb, "$host[host]", host.getHost());
        Format.replaceAll(sb, "$host[login]", host.getLogin());
        Format.replaceAll(sb, "$host[passwd]", host.getPasswd());
        Format.replaceAll(sb, "$host[userMail]", host.getUserMail());
        Format.replaceAll(sb, "$host[networkCode]", host.getNetworkCode());
        Format.replaceAll(sb, "$host[networkName]", host.getNetworkName());
        Format.replaceAll(sb, "$host[nickname]", host.getNickname());
        final var method = host.getTransferMethod();
        Format.replaceAll(sb, "$transferMethod[name]", method.getName());
        Format.replaceAll(sb, "$transferMethod[comment]", method.getComment());
        Format.replaceAll(sb, "$transferMethod[value]", method.getValue());
        final var module = method.getECtransModule();
        Format.replaceAll(sb, "$ectransModule[name]", module.getName());
        Format.replaceAll(sb, "$ectransModule[classe]", module.getClasse());
        Format.replaceAll(sb, "$ectransModule[archive]", module.getArchive());
        final var resolvedScript = sb.toString();
        final var er = TransferScheduler.execution(new StatusUpdate() {
            @Override
            public void info(final String... messages) {
            }

            @Override
            public void warn(final String... messages) {
            }
        }, "", host, resolvedScript);
        if (!er.complete) {
            throw new IOException(er.message != null ? er.message
                    : "No DataMover available in transfer group '" + host.getTransferGroupName() + "'");
        }
        // Eagerly read and decode all bytes from the DataMover stream on the MasterServer.
        // Returning a String (not a RemoteInputStream) avoids nested RMI stream lifecycle issues.
        final var baos = new ByteArrayOutputStream();
        er.in.transferTo(baos);
        try {
            er.in.close();
        } catch (final IOException ignored) {
            // DataMover RMI stream may already be unregistered once all bytes are consumed.
        }
        return baos.toString(StandardCharsets.UTF_8);
    }

    /**
     * Resolve all static placeholder tokens in a plain-text Directory field and return the resolved text. Substitutes
     * $host[...], $transferMethod[...], $ectransModule[...] and $date/$dirdate date tokens using the current date. Does
     * not require a DataMover — runs entirely on the MasterServer.
     *
     * @param host
     *            the host whose fields are used for substitution
     * @param text
     *            the plain-text directory content
     *
     * @return the resolved text
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public String resolveDirText(final Host host, final String text) throws DataBaseException {
        final var sb = new StringBuilder(text);
        Format.replaceAll(sb, "$host[name]", host.getName());
        Format.replaceAll(sb, "$host[comment]", host.getComment());
        Format.replaceAll(sb, "$host[data]", host.getData());
        Format.replaceAll(sb, "$host[checkFilename]", host.getCheckFilename());
        Format.replaceAll(sb, "$host[host]", host.getHost());
        Format.replaceAll(sb, "$host[login]", host.getLogin());
        Format.replaceAll(sb, "$host[passwd]", host.getPasswd());
        Format.replaceAll(sb, "$host[userMail]", host.getUserMail());
        Format.replaceAll(sb, "$host[networkCode]", host.getNetworkCode());
        Format.replaceAll(sb, "$host[networkName]", host.getNetworkName());
        Format.replaceAll(sb, "$host[nickname]", host.getNickname());
        final var method = host.getTransferMethod();
        Format.replaceAll(sb, "$transferMethod[name]", method.getName());
        Format.replaceAll(sb, "$transferMethod[comment]", method.getComment());
        Format.replaceAll(sb, "$transferMethod[value]", method.getValue());
        final var module = method.getECtransModule();
        Format.replaceAll(sb, "$ectransModule[name]", module.getName());
        Format.replaceAll(sb, "$ectransModule[classe]", module.getClasse());
        Format.replaceAll(sb, "$ectransModule[archive]", module.getArchive());
        // Strip [options] prefix, resolve $date/$dirdate, strip {regex} suffix per line.
        return resolveAcqOutput(sb.toString());
    }

    /**
     * Resolve acquisition-format output for preview. Processes each line by:
     * <ol>
     * <li>Stripping a leading {@code [key=value;...]} options block and extracting {@code dateformat} /
     * {@code datedelta} from it.</li>
     * <li>Resolving {@code $date} / {@code $dirdate} tokens using those per-line options (with token-level inline
     * params taking precedence).</li>
     * <li>Stripping a trailing {@code {regex}} filter suffix — it is the filename filter used by the
     * AcquisitionScheduler and is not part of the path.</li>
     * </ol>
     * Called by {@code resolveDirText} (Directory field preview) and by {@code TestScriptAction} (Python/JS script
     * output preview).
     *
     * @param text
     *            the raw multi-line acquisition output
     *
     * @return the cleaned, date-resolved text ready for the Preview mechanism
     */
    public static String resolveAcqOutput(final String text) {
        return ecmwf.common.text.AcquisitionOutput.resolve(text);
    }

    /**
     * Same as {@link #resolveDirText(Host, String)}, but also substitutes transfer-specific placeholders
     * ($dataFile[...], $dataTransfer[...], $destination[...], $country[...], $transferServer[...], $transferGroup[...],
     * $moverName, $metadata[...]) — the token families a Dissemination host's Directory field template is built from
     * (see the Directory Guide), which the host-only substitutions above never touch. Without either {@code transferId}
     * or {@code valuesJson}, behaves exactly like the two-argument overload.
     *
     * @param host
     *            the host whose fields are used for substitution
     * @param text
     *            the plain-text directory content
     * @param transferId
     *            optional id of a DataTransfer whose fields should be substituted; ignored if {@code valuesJson} is
     *            also supplied
     * @param valuesJson
     *            optional JSON object of explicit placeholder to value overrides (e.g. {"$dataFile[original]":
     *            "myfile.grib"}), used instead of {@code transferId} when supplied
     *
     * @return the resolved text
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public String resolveDirText(final Host host, final String text, final String transferId, final String valuesJson)
            throws DataBaseException {
        final var resolved = resolveDirText(host, text);
        if (valuesJson != null && !valuesJson.isBlank()) {
            return resolveManualValues(resolved, valuesJson);
        }
        if (transferId != null && !transferId.isBlank()) {
            return resolveTransferPlaceholders(resolved, transferId);
        }
        return resolved;
    }

    /**
     * Resolves all transfer-specific placeholders by loading the DataTransfer with the given id and substituting
     * $dataFile[...], $dataTransfer[...], $destination[...], $country[...], $transferGroup[...], $transferServer[...],
     * $moverName, and $metadata[...] for a Directory field preview.
     *
     * @param text
     *            the text containing placeholder tokens
     * @param transferId
     *            the DataTransfer id to resolve placeholders from
     *
     * @return the text with every resolvable placeholder substituted; returned unchanged (logged, not thrown) if the
     *         transfer cannot be loaded
     */
    public String resolveTransferPlaceholders(final String text, final String transferId) {
        try {
            final var transfer = getDataTransfer(Long.parseLong(transferId.trim()));
            final var target = new File(_dirTextNullSafe(transfer.getTarget()));
            final var status = StatusFactory.getDataTransferStatusName(false, transfer.getStatusCode());
            final var sb = new StringBuilder(text);

            // $moverName — use transfer server name as proxy (actual mover is allocated at runtime)
            try {
                final var server = transfer.getTransferServer();
                Format.replaceAll(sb, "$moverName", server.getName());
                Format.replaceAll(sb, "$transferServer[name]", server.getName());
                Format.replaceAll(sb, "$transferServer[host]", server.getHost());
                Format.replaceAll(sb, "$transferServer[port]", server.getPort());
                try {
                    final var group = server.getTransferGroup();
                    Format.replaceAll(sb, "$transferGroup[name]", group.getName());
                    Format.replaceAll(sb, "$transferGroup[comment]", group.getComment());
                } catch (final Exception ignored) {
                }
            } catch (final Exception ignored) {
                Format.replaceAll(sb, "$moverName", "");
            }

            try {
                final var dest = transfer.getDestination();
                Format.replaceAll(sb, "$destination[name]", dest.getName());
                Format.replaceAll(sb, "$destination[comment]", dest.getComment());
                Format.replaceAll(sb, "$destination[userMail]", dest.getUserMail());
                try {
                    final Country country = dest.getCountry();
                    Format.replaceAll(sb, "$country[name]", country.getName());
                    Format.replaceAll(sb, "$country[iso]", country.getIso());
                } catch (final Exception ignored) {
                }
            } catch (final Exception ignored) {
            }

            try {
                final var file = transfer.getDataFile();
                Format.replaceAll(sb, "$dataFile[timeStep]", file.getTimeStep());
                Format.replaceAll(sb, "$dataFile[arrivedTime]", _dirTextToString(file.getArrivedTime()));
                Format.replaceAll(sb, "$dataFile[id]", Long.toString(transfer.getDataFileId()));
                Format.replaceAll(sb, "$dataFile[original]", file.getOriginal());
                Format.replaceAll(sb, "$dataFile[source]", file.getSource());
                Format.replaceAll(sb, "$dataFile[formatSize]", Format.formatSize(file.getSize()));
                Format.replaceAll(sb, "$dataFile[size]", file.getSize());
                Format.replaceAll(sb, "$dataFile[timeBase]", _dirTextToString(file.getTimeBase()));
                Format.replaceAll(sb, "$dataFile[timeFile]", _dirTextToString(file.getTimeFile()));
                Format.replaceAll(sb, "$dataFile[metaTime]", file.getMetaTime());
                Format.replaceAll(sb, "$dataFile[metaStream]", file.getMetaStream());
                Format.replaceAll(sb, "$dataFile[checksum]", _dirTextNullSafe(file.getChecksum()));
            } catch (final Exception ignored) {
            }

            Format.replaceAll(sb, "$dataTransfer[target]", _dirTextNullSafe(transfer.getTarget()));
            Format.replaceAll(sb, "$dataTransfer[id]", transferId);
            Format.replaceAll(sb, "$dataTransfer[comment]", _dirTextNullSafe(transfer.getComment()));
            Format.replaceAll(sb, "$dataTransfer[identity]", _dirTextNullSafe(transfer.getIdentity()));
            Format.replaceAll(sb, "$dataTransfer[priority]", transfer.getPriority());
            Format.replaceAll(sb, "$dataTransfer[scheduled]", _dirTextToString(transfer.getScheduledTime()));
            Format.replaceAll(sb, "$dataTransfer[statusCode]", _dirTextNullSafe(status));
            Format.replaceAll(sb, "$dataTransfer[name]", target.getName());
            Format.replaceAll(sb, "$dataTransfer[path]", _dirTextNullSafe(target.getPath()));
            Format.replaceAll(sb, "$dataTransfer[parent]", _dirTextNullSafe(target.getParent()));
            Format.replaceAll(sb, "$dataTransfer[asap]", transfer.getAsap());
            if (sb.indexOf("$metadata[") != -1) {
                DirectoryTestVariables.resolveMetadata(sb,
                        getECpdsBase().getMetaDataByDataFileId(transfer.getDataFileId()));
            }
            return sb.toString();
        } catch (final Exception e) {
            _log.warn("Could not resolve transfer placeholders for transferId={}: {}", transferId, e.getMessage());
            return text;
        }
    }

    /**
     * Resolves manually supplied placeholder values from a JSON map. Expects JSON like: {"$dataFile[original]":
     * "myfile.grib", "$dataTransfer[target]": "out.grib"}. Shared by
     * {@link #resolveDirText(Host, String, String, String)} and {@code TestScriptAction}.
     *
     * @param text
     *            the text containing placeholder tokens
     * @param valuesJson
     *            JSON object mapping placeholder tokens to their literal replacement values
     *
     * @return the text with every supplied placeholder substituted; returned unchanged (logged, not thrown) if
     *         {@code valuesJson} cannot be parsed
     */
    public static String resolveManualValues(final String text, final String valuesJson) {
        try {
            final Map<String, String> values = _JSON_MAPPER.readValue(valuesJson,
                    new TypeReference<Map<String, String>>() {
                    });
            final var sb = new StringBuilder(text);
            for (final var entry : values.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    Format.replaceAll(sb, entry.getKey(), entry.getValue());
                }
            }
            return sb.toString();
        } catch (final Exception e) {
            _log.warn("Could not apply manual placeholder values: {}", e.getMessage());
            return text;
        }
    }

    /**
     * Null-safe {@link Object#toString()}, returning {@code ""} for a {@code null} value. Used by
     * {@link #resolveTransferPlaceholders(String, String)}.
     */
    private static String _dirTextNullSafe(final Object v) {
        return v != null ? v.toString() : "";
    }

    /**
     * Null-safe epoch milliseconds, returning {@code ""} for a {@code null} value. Used by
     * {@link #resolveTransferPlaceholders(String, String)}.
     */
    private static String _dirTextToString(final java.util.Date d) {
        return DirectoryTestVariables.timestamp(d);
    }

    /**
     * Fetch the raw content of a remote URL/path via the host's configured ECtrans module on a DataMover. Routes
     * through TransferScheduler to pick a DataMover from the host's transfer group — same path as production retrieval.
     *
     * @param host
     *            the host whose ECtrans module is used for retrieval
     * @param source
     *            the remote URL or path to retrieve
     * @param maxBytes
     *            maximum number of bytes to return
     *
     * @return the content as a UTF-8 string (truncated if needed)
     *
     * @throws IOException
     *             if no DataMover is available or retrieval fails
     * @throws TransferServerException
     *             the transfer server exception
     * @throws DataBaseException
     *             the data base exception
     */
    public String fetchUrlContent(final Host host, final String source, final int maxBytes)
            throws IOException, TransferServerException, DataBaseException {
        return TransferScheduler.fetchContent(host, source, maxBytes);
    }

    /**
     * Get a report for the specified TransferServer.
     *
     * @param server
     *            the server
     *
     * @return the report
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    public String getReport(final TransferServer server) throws IOException {
        final var moverName = server.getName();
        final MoverInterface mover;
        if ((mover = getDataMoverInterface(moverName)) != null) {
            _log.debug("Getting report for {}", moverName);
            return mover.getReport();
        }
        throw new IOException("DataMover " + moverName + " not available");
    }

    /**
     * Update incoming connection ids.
     *
     * @param serverName
     *            the server name
     * @param incomingConnections
     *            the incoming connections
     */
    @Override
    public void updateIncomingConnectionIds(final String serverName,
            final List<IncomingConnection> incomingConnections) {
        final var previous = incomingConnectionIds.put(serverName, incomingConnections);
        DataPortalActivityRegistry.getInstance().recordConnections(serverName, incomingConnections);
        if (isNotEmpty(incomingConnections)) {
            final var newCounts = new HashMap<String, Integer>();
            for (final IncomingConnection c : incomingConnections) {
                newCounts.merge(c.getLogin(), 1, Integer::sum);
            }
            final var oldCounts = new HashMap<String, Integer>();
            if (isNotEmpty(previous)) {
                for (final IncomingConnection c : previous) {
                    oldCounts.merge(c.getLogin(), 1, Integer::sum);
                }
            }
            for (final var entry : newCounts.entrySet()) {
                final var uid = entry.getKey();
                final var gained = entry.getValue() - oldCounts.getOrDefault(uid, 0);
                if (gained > 0) {
                    final var deque = _pendingConnections.get(uid);
                    if (deque != null) {
                        synchronized (_connLockFor(uid)) {
                            var released = 0;
                            final var iterator = deque.iterator();
                            while (iterator.hasNext() && released < gained) {
                                if (!iterator.next().snapshot()) {
                                    iterator.remove();
                                    released++;
                                }
                            }
                            if (released > 0 && _log.isDebugEnabled())
                                _log.debug("updateIncomingConnectionIds[{}]: gained={} released={} pending={} for {}",
                                        serverName, gained, released, deque.size(), uid);
                        }
                    }
                }
            }
        }
        // Rebuild the O(1) confirmed-count snapshot from all server snapshots.
        // This runs on the heartbeat thread (~2/sec per server), NOT on every client request.
        _rebuildConfirmedConnectionCounts();
    }

    /**
     * Get all incoming connections from all data movers per user.
     *
     * @return the incoming connections per user
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public Map<String, ArrayList<IncomingConnection>> getIncomingConnections() throws DataBaseException {
        final var result = new HashMap<String, ArrayList<IncomingConnection>>();
        for (final TransferGroup group : getECpdsBase().getTransferGroupArray()) {
            for (final TransferServer server : getECpdsBase().getTransferServers(group.getName())) {
                final var serverName = server.getName();
                // Is it still connected?
                if (getDataMoverInterface(serverName) != null) {
                    final var list = incomingConnectionIds.get(serverName);
                    if (list != null) {
                        for (final IncomingConnection incomingConnection : list) {
                            final var login = incomingConnection.getLogin();
                            var current = result.get(login);
                            if (current == null) {
                                result.put(login, current = new ArrayList<>());
                            }
                            current.add(incomingConnection);
                        }
                    }
                } else {
                    // Just to make sure we don't keep some old data!
                    incomingConnectionIds.remove(serverName);
                    _rebuildConfirmedConnectionCounts();
                }
            }
        }
        return result;
    }

    /**
     * Retrieves information about the data volumes for all transfer servers, grouped by transfer group.
     * <p>
     * For each transfer group, it computes the total used and max capacity per volume, calculates the percentage used,
     * and then appends the per-server volume usage.
     *
     * @return a human-readable string containing the volume usage information for all active transfer servers, grouped
     *         by transfer group
     *
     * @throws RemoteException
     *             if there is an error communicating with any remote transfer server
     */
    private String getDataVolumeInformations() throws RemoteException {
        final var result = new StringBuilder();
        for (final TransferGroup group : getECpdsBase().getTransferGroupArray()) {
            final var groupName = group.getName();
            final var volumeCount = group.getVolumeCount();
            final var groupUsed = new long[volumeCount];
            final var groupMax = new long[volumeCount];
            final var moverOutputs = new StringBuilder();
            var hasData = false;
            for (final TransferServer server : getECpdsBase().getTransferServers(groupName)) {
                final var mover = getDataMoverInterface(server.getName());
                if (mover == null)
                    continue;
                final var usage = mover.computeVolumeUsage(volumeCount - 1);
                if (usage == null || usage.length != 2 || usage[0].length != volumeCount
                        || usage[1].length != volumeCount) {
                    _log.warn("Invalid volume usage returned by mover {}", server.getName());
                    continue;
                }
                hasData = true;
                for (var i = 0; i < volumeCount; i++) {
                    groupUsed[i] += usage[0][i];
                    groupMax[i] += usage[1][i];
                }
                moverOutputs.append(formatLongMatrix(server.getName(), usage));
            }
            if (hasData) {
                // Compute % used per volume
                final var percentUsed = new StringBuilder();
                percentUsed.append("  used% [");
                for (var i = 0; i < volumeCount; i++) {
                    final var perc = (groupMax[i] > 0) ? (groupUsed[i] * 100.0 / groupMax[i]) : 0.0;
                    percentUsed.append(String.format("%.1f%%", perc));
                    if (i < volumeCount - 1)
                        percentUsed.append(", ");
                }
                percentUsed.append("]\n");
                // Append group-level totals
                result.append(groupName).append(" [\n");
                result.append("  used   [").append(Arrays.stream(groupUsed).mapToObj(ByteSize::of)
                        .map(ByteSize::toApproximateSize).collect(Collectors.joining(", "))).append("]\n");
                result.append("  max    [").append(Arrays.stream(groupMax).mapToObj(ByteSize::of)
                        .map(ByteSize::toApproximateSize).collect(Collectors.joining(", "))).append("]\n");
                result.append(percentUsed);
                // Append all movers of the group
                result.append(moverOutputs);
                result.append("]\n");
            }
        }
        return result.toString();
    }

    /**
     * Formats a 2D long array (matrix) representing volume usage into a human-readable string.
     * <p>
     * The first row of the matrix is labeled as "used" and the second row as "max". Each value is converted to a
     * human-readable size using {@link ByteSize#toApproximateSize()}. The resulting string is structured with the given
     * name as the top-level identifier, followed by the formatted rows.
     *
     * <pre>
     * Example output:
     * serverName [
     *   used [123.4GB, 456.7GB, ...],
     *   max  [1.61TB, 1.61TB, ...]
     * ]
     * </pre>
     *
     * @param name
     *            the name of the entity (e.g., server or group) to include as the top-level label
     * @param matrix
     *            a 2D array of longs where row 0 is "used" and row 1 is "max" per volume
     *
     * @return a formatted, human-readable string representing the matrix
     */
    private static String formatLongMatrix(final String name, final long[][] matrix) {
        final var sb = new StringBuilder();
        sb.append(name).append(" [\n");
        for (var i = 0; i < matrix.length; i++) {
            sb.append(" ").append(i == 0 ? "used" : " max").append(" [");
            final var rowValues = Arrays.stream(matrix[i]).mapToObj(v -> ByteSize.of(v).toApproximateSize())
                    .collect(Collectors.joining(", "));
            sb.append(rowValues).append("]");
            if (i < matrix.length - 1)
                sb.append(",");
            sb.append("\n");
        }
        sb.append("]\n");
        return sb.toString();
    }

    /**
     * Holds the result of a combined volume usage computation.
     * <p>
     * This object contains:
     * <ul>
     * <li>Aggregated volume usage information across all queried data movers, where the first dimension represents used
     * space and total capacity.</li>
     * <li>The list of data mover names sorted by ascending usage for a specific volume.</li>
     * </ul>
     */
    public static final class VolumeUsageResult {

        /**
         * Aggregated volume usage across all data movers.
         * <p>
         * Index {@code [0]} contains the used space per volume, and index {@code [1]} contains the total capacity per
         * volume.
         */
        public final long[][] aggregatedUsage;

        /**
         * Names of data movers sorted by ascending used space for the selected volume.
         */
        public final String[] moversSortedByUsage;

        /**
         * Creates a new {@code VolumeUsageResult}.
         *
         * @param aggregatedUsage
         *            the aggregated volume usage across all data movers
         * @param moversSortedByUsage
         *            the list of mover names sorted by increasing usage for the selected volume
         */
        public VolumeUsageResult(final long[][] aggregatedUsage, final String[] moversSortedByUsage) {
            this.aggregatedUsage = aggregatedUsage;
            this.moversSortedByUsage = moversSortedByUsage;
        }
    }

    /**
     * Computes aggregated volume usage for the given transfer group in a <em>single</em> pass over all data movers,
     * returning one {@link VolumeUsageResult} per volume index.
     *
     * <p>
     * Schedules at most one background poll per data mover and builds all per-volume sorted-mover lists from recent
     * cached samples. Slow Movers cannot block group aggregation. The result is a {@code VolumeUsageResult[]} where
     * index {@code i} contains the aggregated usage and the movers sorted by ascending used space on volume {@code i}.
     * </p>
     *
     * <p>
     * All returned {@link VolumeUsageResult} entries share the same {@code aggregatedUsage} array reference — it is
     * safe to read but must not be mutated by callers.
     * </p>
     *
     * @param group
     *            the transfer group whose data movers are queried
     *
     * @return an array of {@link VolumeUsageResult} with one entry per volume index; may be empty if no movers
     *         responded with valid data
     *
     * @throws RemoteException
     *             if a remote communication error occurs while querying a data mover
     */
    public VolumeUsageResult[] computeAllVolumeUsageAndMovers(final TransferGroup group) throws RemoteException {
        final var volumeCount = group.getVolumeCount();
        final var volumeUsage = new long[2][volumeCount];
        var initialised = false;

        // Schedule polling without waiting for remote calls, then aggregate recent samples.
        // moversRaw[v] holds (moverName, usedOnVolume[v]) entries for sorting.
        @SuppressWarnings("unchecked")
        final var moversRaw = (ArrayList<Map.Entry<String, Long>>[]) new ArrayList[volumeCount];
        for (var v = 0; v < volumeCount; v++)
            moversRaw[v] = new ArrayList<>();

        for (final TransferServer server : getECpdsBase().getTransferServers(group.getName())) {
            final var name = server.getName();
            moverStorageMonitor.refresh(name, volumeCount, () -> getDataMoverInterface(name));
            final var usage = getStorageVolumeUsage(name);
            if (usage == null || usage.length != 2 || usage[0] == null || usage[1] == null
                    || usage[0].length != volumeCount || usage[1].length != volumeCount) {
                continue;
            }
            final var used = usage[0];
            final var total = usage[1];
            if (!initialised) {
                System.arraycopy(used, 0, volumeUsage[0], 0, volumeCount);
                System.arraycopy(total, 0, volumeUsage[1], 0, volumeCount);
                initialised = true;
            } else {
                for (var v = 0; v < volumeCount; v++) {
                    volumeUsage[0][v] = Math.max(volumeUsage[0][v], used[v]);
                    volumeUsage[1][v] = Math.min(volumeUsage[1][v], total[v]);
                }
            }
            for (var v = 0; v < volumeCount; v++)
                moversRaw[v].add(Map.entry(server.getName(), used[v]));
        }

        // Build one VolumeUsageResult per volume, sorting movers by that volume's usage.
        // All results share the same aggregatedUsage array (read-only for callers).
        final var results = new VolumeUsageResult[volumeCount];
        for (var v = 0; v < volumeCount; v++) {
            final var sortedMovers = moversRaw[v].stream().sorted(Comparator.comparingLong(Map.Entry::getValue))
                    .map(Map.Entry::getKey).toArray(String[]::new);
            results[v] = new VolumeUsageResult(volumeUsage, sortedMovers);
        }
        return results;
    }

    /**
     * Returns a snapshot of the per-volume disk usage for one or all DataMovers, sourced from the in-memory cache
     * populated by the background polling cycle.
     *
     * <p>
     * Each entry maps a DataMover name to the {@code long[2][volumeCount]} array last received from that mover:
     * {@code [0][i]} = used bytes on volume {@code i}, {@code [1][i]} = total bytes.
     * </p>
     *
     * @param moverName
     *            the DataMover name to query, or {@code null} for all movers
     *
     * @return a map of mover name to {@code long[2][volumeCount]}; never {@code null}
     */
    public Map<String, long[][]> getMoverVolumeSnapshot(final String moverName) {
        return moverStorageMonitor.usage(moverName);
    }

    public Map<String, Long> getMoverVolumeUpdated(final String moverName) {
        return moverStorageMonitor.updated(moverName);
    }

    public Map<String, List<ecmwf.common.database.StorageVolumeInfo>> getMoverStorageVolumeSnapshot(
            final String moverName) {
        return moverStorageMonitor.details(moverName);
    }

    public long[][] getStorageVolumeUsage(final String moverName) {
        final var updated = moverStorageMonitor.updated(moverName).get(moverName);
        return updated != null
                && System.currentTimeMillis() - updated <= Cnf.durationAt("StoragePolicy", "maxUsageAge", 120_000)
                        ? moverStorageMonitor.usage(moverName).get(moverName) : null;
    }

    /**
     * Get all incoming connections from all data movers.
     *
     * @return the incoming connection ids
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public String getIncomingConnectionIds() {
        final var result = new StringBuilder();
        for (final TransferGroup group : getECpdsBase().getTransferGroupArray()) {
            for (final TransferServer server : getECpdsBase().getTransferServers(group.getName())) {
                final var serverName = server.getName();
                // Is it still connected?
                if (getDataMoverInterface(serverName) != null) {
                    final var list = incomingConnectionIds.get(serverName);
                    if (list != null) {
                        for (final IncomingConnection incomingConnection : list) {
                            result.append(!result.isEmpty() ? "\n" : "").append(incomingConnection.getId()).append("=")
                                    .append(incomingConnection.getProtocol()).append(":")
                                    .append(incomingConnection.getLogin()).append("@")
                                    .append(incomingConnection.getRemoteIpAddress());
                        }
                    }
                } else {
                    // Just to make sure we don't keep some old data!
                    incomingConnectionIds.remove(serverName);
                    _rebuildConfirmedConnectionCounts();
                }
            }
        }
        return result.toString();
    }

    /**
     * Record bytes transferred by a portal user. Called from DataFileAccessImpl on successful transfer completion.
     * Entries are pruned when older than PORTAL_BYTES_MAX_RETENTION_MS.
     *
     * @param userId
     *            the user
     * @param upload
     *            true for upload (bytes in), false for download (bytes out)
     * @param bytes
     *            number of bytes transferred
     */
    static void recordPortalBytes(final String userId, final boolean upload, final long bytes) {
        if (isEmpty(userId) || bytes <= 0)
            return;
        final var now = System.currentTimeMillis();
        final var minute = (now / 60000L) * 60000L;
        final var retentionCutoff = now - PORTAL_BYTES_MAX_RETENTION_MS;
        final var deque = PORTAL_BYTES_WINDOW.computeIfAbsent(userId, _ -> new ConcurrentLinkedDeque<>());
        while (!deque.isEmpty() && deque.peekFirst()[0] < retentionCutoff) {
            deque.pollFirst();
        }
        deque.addLast(new long[] { now, upload ? bytes : 0L, upload ? 0L : bytes });
        PORTAL_BYTES_FLUSH_BUFFER.compute(userId + "|" + minute, (_, existing) -> {
            if (existing == null)
                return new long[] { upload ? bytes : 0L, upload ? 0L : bytes };
            if (upload)
                existing[0] += bytes;
            else
                existing[1] += bytes;
            return existing;
        });
    }

    /**
     * Record bytes transferred via a destination. Called from DataFileAccessImpl on successful transfer completion.
     *
     * @param destinationName
     *            the destination name
     * @param upload
     *            true for upload (push to portal), false for download (pull from portal)
     * @param bytes
     *            number of bytes transferred
     */
    static void recordDestinationBytes(final String destinationName, final boolean upload, final long bytes) {
        if (isEmpty(destinationName) || bytes <= 0)
            return;
        final var now = System.currentTimeMillis();
        final var retentionCutoff = now - PORTAL_BYTES_MAX_RETENTION_MS;
        final var deque = DESTINATION_BYTES_WINDOW.computeIfAbsent(destinationName, _ -> new ConcurrentLinkedDeque<>());
        while (!deque.isEmpty() && deque.peekFirst()[0] < retentionCutoff) {
            deque.pollFirst();
        }
        deque.addLast(new long[] { now, upload ? bytes : 0L, upload ? 0L : bytes });
        final var minute = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm").format(new Date(now));
        DESTINATION_BYTES_FLUSH_BUFFER.compute(destinationName + "|" + minute, (_, existing) -> {
            if (existing == null)
                return new long[] { upload ? bytes : 0L, upload ? 0L : bytes };
            if (upload)
                existing[0] += bytes;
            else
                existing[1] += bytes;
            return existing;
        });
    }

    /**
     * Load portal bytes snapshots from the database into the in-memory rolling window so quota enforcement survives
     * MasterServer restarts.
     */
    private void _loadPortalBytesFromDb() {
        final var base = getECpdsBase();
        if (base == null) {
            _log.warn("Skipping portal bytes snapshot load because ECpdsBase is not available yet");
            return;
        }
        try {
            final var retentionHours = (int) (PORTAL_BYTES_MAX_RETENTION_MS / Timer.ONE_HOUR);
            final var snapshots = base.getRecentPortalBytesSnapshots(retentionHours);
            var entries = 0;
            for (final var userEntry : snapshots.entrySet()) {
                final var deque = PORTAL_BYTES_WINDOW.computeIfAbsent(userEntry.getKey(),
                        _ -> new ConcurrentLinkedDeque<>());
                for (final var entry : userEntry.getValue()) {
                    deque.addLast(entry);
                    entries++;
                }
            }
            _log.info("Loaded {} portal bytes snapshot entries from DB for {} users", entries, snapshots.size());
        } catch (final DataBaseException e) {
            _log.warn("Failed to load portal bytes snapshots from DB", e);
        }
    }

    /**
     * Load destination bytes snapshots from the database into the in-memory rolling window so quota enforcement
     * survives MasterServer restarts.
     */
    private void _loadDestinationBytesFromDb() {
        try {
            final var retentionHours = (int) (PORTAL_BYTES_MAX_RETENTION_MS / 3_600_000L);
            final var snapshots = getECpdsBase().getRecentDestinationBytesSnapshots(retentionHours);
            var total = 0;
            for (final var entry : snapshots.entrySet()) {
                final var destName = entry.getKey();
                final var deque = DESTINATION_BYTES_WINDOW.computeIfAbsent(destName,
                        _ -> new ConcurrentLinkedDeque<>());
                for (final var row : entry.getValue()) {
                    deque.addLast(row);
                    total++;
                }
            }
            _log.info("Loaded {} destination bytes snapshot entries from DB for {} destinations", total,
                    snapshots.size());
        } catch (final DataBaseException e) {
            _log.warn("Failed to load destination bytes snapshots from DB", e);
        }
    }

    /**
     * Restores authoritative per-producer stream counters before accepting accounting updates.
     */
    private void ensureActualTrafficReady() throws RemoteException {
        if (!actualTrafficReady) {
            _loadActualTrafficFromDb();
            if (!actualTrafficReady)
                throw new RemoteException("Actual traffic history is unavailable; restoration will be retried");
        }
    }

    private synchronized void _loadActualTrafficFromDb() {
        if (actualTrafficReady)
            return;
        final var base = getECpdsBase();
        if (base == null) {
            _log.warn("Cannot restore actual traffic because ECpdsBase is not available");
            return;
        }
        try {
            final Map<String, TrafficAccounting> restored = new java.util.HashMap<>();
            for (final var entry : base.getSysConfigValuesByGroup("ActualTraffic").entrySet()) {
                final var separator = entry.getKey().lastIndexOf('.');
                if (separator <= 0)
                    throw new IllegalArgumentException("Invalid traffic accounting key: " + entry.getKey());
                restored.computeIfAbsent(entry.getKey().substring(0, separator), _ -> new TrafficAccounting())
                        .merge(Map.of(entry.getKey().substring(separator + 1), entry.getValue()));
            }
            actualTraffic.putAll(restored);
            actualTrafficReady = true;
        } catch (final DataBaseException | RuntimeException e) {
            _log.warn("Failed to restore actual traffic; accounting updates and totals will retry restoration", e);
        }
    }

    /**
     * Sum bytes transferred by a portal user within the given rolling window.
     *
     * @param uid
     *            the user id
     * @param upload
     *            true for upload bytes, false for download bytes
     * @param windowMs
     *            the rolling window size in milliseconds
     *
     * @return total bytes within the window
     */
    private static long _sumPortalBytes(final String uid, final boolean upload, final long windowMs) {
        if (isEmpty(uid) || windowMs <= 0)
            return 0L;
        final var deque = PORTAL_BYTES_WINDOW.get(uid);
        if (deque == null || deque.isEmpty())
            return 0L;
        final var cutoff = System.currentTimeMillis() - windowMs;
        return deque.stream().filter(e -> e[0] >= cutoff).mapToLong(e -> e[upload ? 1 : 2]).sum();
    }

    /**
     * Sum bytes transferred via a destination within the given rolling window.
     *
     * @param destinationName
     *            the destination name
     * @param upload
     *            true for upload bytes, false for download bytes
     * @param windowMs
     *            the rolling window size in milliseconds
     *
     * @return total bytes within the window
     */
    static long _sumDestinationBytes(final String destinationName, final boolean upload, final long windowMs) {
        if (isEmpty(destinationName) || windowMs <= 0)
            return 0L;
        final var deque = DESTINATION_BYTES_WINDOW.get(destinationName);
        if (deque == null || deque.isEmpty())
            return 0L;
        final var cutoff = System.currentTimeMillis() - windowMs;
        return deque.stream().filter(e -> e[0] >= cutoff).mapToLong(e -> e[upload ? 1 : 2]).sum();
    }

    private Object _connLockFor(final String uid) {
        return _connLocks.computeIfAbsent(uid, _ -> new Object());
    }

    /**
     * Count pending connection slots for the given user, pruning ordinary entries that have exceeded
     * PENDING_CONNECTION_TTL_MS. Must be called within the per-user lock (_connLockFor).
     *
     * @param uid
     *            the uid
     *
     * @return the number of live pending slots
     */
    private int _countPendingFor(final String uid) {
        final var list = _pendingConnections.get(uid);
        if (list == null || list.isEmpty())
            return 0;
        // Timestamps are ordered, but snapshot reservations must not expire.
        final var cutoff = System.currentTimeMillis() - PENDING_CONNECTION_TTL_MS;
        var expired = 0;
        final var iterator = list.iterator();
        while (iterator.hasNext()) {
            final var reservation = iterator.next();
            if (reservation.created() >= cutoff) {
                break;
            }
            if (!reservation.snapshot()) {
                iterator.remove();
                expired++;
            }
        }
        if (expired > 0 && _log.isDebugEnabled())
            _log.debug("_countPendingFor {}: expired {} TTL slots, {} remaining", uid, expired, list.size());
        return list.size(); // O(1) for LinkedList
    }

    /**
     * Rebuild the per-user confirmed connection count snapshot from all server snapshots. Called on the heartbeat
     * thread after each {@link #updateIncomingConnectionIds} or when a server is removed. O(total active connections),
     * but only runs ~2/sec per server — never on the client request path.
     * <p>
     * Also evicts entries for any MoverServer that is no longer connected, so that a disconnected server's stale
     * connection list does not permanently inflate the per-user counts.
     */
    private void _rebuildConfirmedConnectionCounts() {
        // Evict stale entries for servers that have disconnected since their last heartbeat, also pruning their
        // per-connection byte-rate tracking state from DataPortalActivityRegistry so it does not linger forever.
        final var staleServers = new ArrayList<String>();
        incomingConnectionIds.keySet().removeIf(serverName -> {
            final var stale = getDataMoverInterface(serverName) == null;
            if (stale) {
                staleServers.add(serverName);
            }
            return stale;
        });
        for (final var serverName : staleServers) {
            DataPortalActivityRegistry.getInstance().removeServer(serverName);
        }
        final var totals = new HashMap<String, Integer>();
        for (final var list : incomingConnectionIds.values()) {
            if (isNotEmpty(list)) {
                for (final var conn : list) {
                    totals.merge(conn.getLogin(), 1, Integer::sum);
                }
            }
        }
        // Atomic volatile reference swap — readers see either the old or the new complete map.
        _confirmedConnectionCounts = new ConcurrentHashMap<>(totals);
    }

    /**
     * Gets the total number of currently open incoming (Data Portal) connections across every connected DataMover, i.e.
     * every FTP/HTTP/SFTP/S3/WebDAV session currently open on the Data Portal. Used by the "Live ECPDS Earth" globe
     * visualisation's Data Portal activity KPIs. Cheap: just sums the sizes of the already-maintained per-DataMover
     * snapshots, no DataMover RMI calls at query time.
     *
     * @return the total number of currently open incoming connections
     */
    public int getIncomingConnectionsCount() {
        var total = 0;
        for (final var list : incomingConnectionIds.values()) {
            if (isNotEmpty(list)) {
                total += list.size();
            }
        }
        return total;
    }

    /**
     * Get the number of confirmed connections for the specified user-id. Returns O(1) from the pre-computed snapshot
     * maintained by {@link #_rebuildConfirmedConnectionCounts}.
     *
     * @param uid
     *            the uid
     *
     * @return the confirmed incoming connection count
     */
    private int _getIncomingConnectionCountFor(final String uid) {
        return _confirmedConnectionCounts.getOrDefault(uid, 0);
    }

    /**
     * Returns the maximum connections from a time-based schedule for the given UTC time. The schedule is a
     * comma-separated list of entries in the format {@code HH:MM-HH:MM=N} (e.g.
     * {@code "00:00-08:00=200,08:00-20:00=50,20:00-24:00=100"}). The first matching range wins. Returns
     * {@link OptionalInt#empty()} when the schedule is blank or no range matches the current time, so the caller can
     * fall back to the default maxConnections value.
     *
     * @param schedule
     *            the schedule string (may be null or blank)
     * @param now
     *            the current UTC time to evaluate against
     *
     * @return the matching maximum, or empty if none matched
     */
    private static OptionalInt _getMaxConnectionsForSchedule(final String schedule, final LocalTime now) {
        if (schedule == null || schedule.isBlank())
            return OptionalInt.empty();
        for (final var entry : schedule.split(",")) {
            final var trimmed = entry.trim();
            final var eqIdx = trimmed.lastIndexOf('=');
            if (eqIdx < 0)
                continue;
            try {
                final var range = TimeRange.parse(trimmed.substring(0, eqIdx).trim());
                if (range.within(now))
                    return OptionalInt.of(Integer.parseInt(trimmed.substring(eqIdx + 1).trim()));
            } catch (final Exception e) {
                _log.warn("Invalid maxConnectionsSchedule entry: {}", trimmed, e);
            }
        }
        return OptionalInt.empty();
    }

    /**
     * Close all incoming connections from all data movers.
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public void closeAllIncomingConnections() throws DataBaseException {
        var numberProcessed = 0;
        for (final TransferGroup group : getECpdsBase().getTransferGroupArray()) {
            for (final TransferServer server : getECpdsBase().getTransferServers(group.getName())) {
                final var serverName = server.getName();
                final var mover = getDataMoverInterface(serverName);
                if (mover != null) {
                    _log.debug("Closing all incoming connections for {}", serverName);
                    try {
                        mover.closeAllIncomingConnections();
                        numberProcessed++;
                    } catch (final Throwable t) {
                        _log.warn("Closing all incoming connections from {}", serverName, t);
                    }
                } else {
                    _log.warn("Data Mover {} not found/running?", serverName);
                }
            }
        }
        _log.debug("Closing every incoming connection for {} Data Mover(s)", numberProcessed);
    }

    /**
     * Close an incoming connection from its identifier.
     *
     * @param id
     *            the id in the format dataMoverName_id
     *
     * @return true, if successful
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    public boolean closeIncomingConnection(final String id) throws IOException {
        final var index = id.indexOf("_");
        if (index == -1) {
            _log.warn("Bad format for connection identifier: {}", id);
            return false;
        }
        final var moverName = id.substring(0, index);
        final var mover = getDataMoverInterface(moverName);
        if (mover != null) {
            return mover.closeIncomingConnection(id);
        }
        _log.warn("Mover not found/connected: {}", moverName);
        return false;
    }

    /**
     * Close all incoming connections on a data mover.
     *
     * @param transferServerName
     *            the transfer server name
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    public void closeAllIncomingConnections(final String transferServerName) throws IOException {
        final var mover = getDataMoverInterface(transferServerName);
        if (mover != null) {
            mover.closeAllIncomingConnections();
        }
    }

    /**
     * Update transfer status.
     *
     * @param transfer
     *            the transfer
     * @param code
     *            the code
     *
     * @return true, if successful
     *
     * @throws MasterException
     *             the master exception
     */
    public boolean updateTransferStatus(final DataTransfer transfer, final String code) throws MasterException {
        return updateTransferStatus(getDataTransfer(transfer), code, false, null, null, true, false, true);
    }

    /**
     * Update transfer status.
     *
     * @param id
     *            the id
     * @param code
     *            the code
     * @param commit
     *            the commit
     * @param username
     *            the username
     * @param byAndFrom
     *            the comment
     * @param synchronous
     *            the synchronous
     * @param reset
     *            the reset
     * @param addHistory
     *            the add history
     *
     * @return true, if successful
     *
     * @throws MasterException
     *             the master exception
     */
    public boolean updateTransferStatus(final long id, final String code, final boolean commit, final String username,
            final String byAndFrom, final boolean synchronous, final boolean reset, final boolean addHistory)
            throws MasterException {
        final var transfer = getDataTransfer(id);
        if (transfer == null) {
            throw new MasterException("DataTransfer not found: " + id);
        }
        return updateTransferStatus(transfer, code, commit, username, byAndFrom, synchronous, reset, addHistory);
    }

    /**
     * Update transfer status.
     *
     * @param transfer
     *            the transfer
     * @param code
     *            the code
     * @param commit
     *            the commit
     * @param username
     *            the username
     * @param byAndFrom
     *            the comment
     * @param synchronous
     *            the synchronous
     * @param reset
     *            the reset
     * @param addHistory
     *            the add history
     *
     * @return true, if successful
     *
     * @throws MasterException
     *             the master exception
     */
    public boolean updateTransferStatus(final DataTransfer transfer, String code, final boolean commit,
            final String username, final String byAndFrom, final boolean synchronous, final boolean reset,
            final boolean addHistory) throws MasterException {
        try (final var _ = ecmwf.ecpds.master.storage.StorageFileLocks.read(transfer.getDataFileId())) {
            return updateTransferStatusLocked(transfer, code, commit, username, byAndFrom, synchronous, reset,
                    addHistory);
        }
    }

    private boolean updateTransferStatusLocked(final DataTransfer transfer, String code, final boolean commit,
            final String username, final String byAndFrom, final boolean synchronous, final boolean reset,
            final boolean addHistory) throws MasterException {
        final var file = transfer.getDataFile();
        final var expiry = transfer.getExpiryTime();
        if ((transfer.getDeleted() || file != null && file.getDeleted()
                || expiry != null && expiry.before(new Date(System.currentTimeMillis())))
                && !StatusFactory.STOP.equals(code)) {
            // Only allow if it is to be stopped!
            return false;
        }
        final var orig = transfer.getStatusCode();
        code = code.toUpperCase();
        if (orig.equals(code)
                || (StatusFactory.EXEC.equals(orig) || StatusFactory.RETR.equals(orig)
                        || StatusFactory.SCHE.equals(orig) || StatusFactory.FETC.equals(orig))
                        && StatusFactory.WAIT.equals(code)
                || StatusFactory.DONE.equals(orig) && StatusFactory.STOP.equals(code)) {
            return false;
        }
        if (!StatusFactory.HOLD.equals(code) && !StatusFactory.INIT.equals(code) && !StatusFactory.SCHE.equals(code)
                && !StatusFactory.FETC.equals(code) && !StatusFactory.STOP.equals(code)
                && !StatusFactory.WAIT.equals(code)) {
            _log.warn("DataTransfer status update refused (uid={},id={},orig={},code={})", username, transfer.getId(),
                    orig, code);
            return false;
        }
        if (commit) {
            final boolean stopped;
            code = StatusFactory.WAIT.equals(code) ? StatusFactory.RETR : code;
            if (StatusFactory.EXEC.equals(orig) && getDataTransferFromCache(transfer.getId()) != null) {
                final var ticket = new PendingUpdateTicket(username, code, byAndFrom);
                theTicketRepository.add(ticket, transfer.getId());
                if (!(stopped = _closeDataTransfer(transfer))) {
                    _log.warn("DataTransfer {} could not be stopped on DataMover", transfer.getId());
                }
                if (addHistory && !StatusFactory.STOP.equals(code)) {
                    addTransferHistory(transfer, StatusFactory.STOP, byAndFrom);
                }
                for (var i = 0; synchronous && i < 5; i++) {
                    try {
                        if (ticket.isCompleted()) {
                            break;
                        }
                        Thread.sleep(Timer.ONE_SECOND);
                    } catch (final InterruptedException e) {
                    }
                }
                if (synchronous && !ticket.isCompleted()) {
                    _log.warn("Ticket {} not completed yet ({})", ticket.getId(), code);
                }
                if (!ticket.isCompleted() && !stopped) {
                    // Let's force an update of the DataTransfer because we
                    // couldn't stop it on the DataMover!
                    _log.warn("Force STOP of DataTransfer");
                    checkPendingTicket(transfer, false);
                    theTransferScheduler.notifyCompletion(transfer);
                    if (addHistory)
                        addTransferHistory(transfer, StatusFactory.STOP, byAndFrom);
                }
            } else {
                transfer.setStatusCode(code);
                transfer.setUserStatus(username);
                transfer.setComment(byAndFrom);
                transfer.setDuration(0);
                transfer.setSent(0);
                transfer.setPutTime(null);
                stopped = false;
                if (StatusFactory.RETR.equals(code) && reset) {
                    transfer.setRequeueCount(0);
                    transfer.setStartCount(0);
                }
                if (StatusFactory.RETR.equals(code)) {
                    // A lifecycle policy may have removed the previous replicas.
                    transfer.setReplicated(false);
                    transfer.setReplicateTime(null);
                    transfer.setReplicateCount(0);
                }
                if (addHistory && !StatusFactory.STOP.equals(code)) {
                    addTransferHistory(transfer);
                }
                try {
                    getDataBase().update(transfer);
                } catch (final DataBaseException e) {
                    _log.warn("Updating DataTransfer {}", transfer.getId(), e);
                    throw new MasterException(e.getMessage());
                }
                if (StatusFactory.RETR.equals(code) && theTransferScheduler != null) {
                    theTransferScheduler.notifyRequeue(transfer);
                    _log.debug("Requeue notification sent to TransferScheduler");
                }
            }
            _log.info("DataTransfer status updated (uid={},id={},orig={},code={}){}", username, transfer.getId(), orig,
                    code, stopped ? " (stopped)" : "");
        }
        return true;
    }

    /**
     * _update transfer status.
     *
     * @param transfer
     *            the transfer
     * @param code
     *            the code
     * @param comment
     *            the comment
     * @param dataBaseUpdate
     *            the data base update
     *
     * @throws DataBaseException
     *             the data base exception
     */
    private void _updateTransferStatus(final DataTransfer transfer, final String code, final String comment,
            final boolean dataBaseUpdate) throws DataBaseException {
        transfer.setStatusCode(code);
        transfer.setComment(comment);
        transfer.setDuration(0);
        transfer.setSent(0);
        transfer.setPutTime(null);
        if (!StatusFactory.STOP.equals(code) && !StatusFactory.FAIL.equals(code)) {
            addTransferHistory(transfer);
        }
        if (dataBaseUpdate) {
            try {
                getDataBase().update(transfer);
            } catch (final DataBaseException e) {
                _log.warn("Updating DataTransfer {}", transfer.getId(), e);
                throw e;
            }
        }
    }

    /**
     * Reload destination.
     *
     * @param transfer
     *            the transfer
     *
     * @return true, if successful
     *
     * @throws MasterException
     *             the master exception
     */
    public boolean reloadDestination(final DataTransfer transfer) throws MasterException {
        var result = true;
        if (transfer.getRetryTime().getTime() > new Timestamp(System.currentTimeMillis() + 10 * Timer.ONE_MINUTE)
                .getTime()) {
            return result;
        }
        if (theTransferScheduler == null) {
            throw new MasterException("Scheduler not started");
        }
        try {
            theTransferScheduler.getDestinationThread(transfer.getDestinationName()).reset();
        } catch (final MasterException e) {
            result = false;
        }
        return result;
    }

    /**
     * Transfer.
     *
     * @param bytes
     *            the bytes
     * @param server
     *            the server
     * @param host
     *            the host
     * @param target
     *            the target
     * @param remotePosn
     *            the remote posn
     * @param size
     *            the size
     *
     * @return the long
     *
     * @throws MasterException
     *             the master exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    public long transfer(final byte[] bytes, final TransferServer server, final Host host, final String target,
            final long remotePosn, final long size) throws MasterException, IOException {
        final var proxy = TransferScheduler.put(server, host, target, remotePosn, size);
        MonitoredOutputStream out = null;
        var success = false;
        Socket socket = null;
        try {
            socket = proxy.getDataSocket();
            out = new MonitoredOutputStream(socket.getOutputStream());
            final var plug = new StreamPlugThread(new ByteArrayInputStream(bytes), out);
            plug.configurableRun();
            out.close();
            socket.close();
            plug.close();
            success = true;
        } finally {
            if (!success) {
                StreamPlugThread.closeQuietly(out);
                StreamPlugThread.closeQuietly(socket);
            }
        }
        final var byteSent = out.getByteSent();
        if (_log.isDebugEnabled() && byteSent > 0) {
            _log.debug("Transfer rate: {}", out.getSimplifiedRate());
        }
        TransferScheduler.check(server, proxy.getTicket());
        return byteSent;
    }

    /**
     * Gets the client interface.
     *
     * @param name
     *            the name
     *
     * @return the client interface
     */
    public MoverInterface getDataMoverInterface(final String name) {
        return getClientInterface(name, "DataMover", MoverInterface.class);
    }

    /**
     * Gets the monitor interface for the connected ECpds Monitor identified by {@code name} (the hostname / root of
     * that monitor).
     *
     * @param name
     *            the monitor hostname / root
     *
     * @return the handler interface, or {@code null} if the monitor is not connected
     */
    public ecmwf.ecpds.monitor.MonitorInterface getMonitorInterface(final String name) {
        return getClientInterface(name, "ECpdsMonitor", ecmwf.ecpds.monitor.MonitorInterface.class);
    }

    /**
     * _close data transfer.
     *
     * @param transfer
     *            the transfer
     *
     * @return true, if successful
     */
    private boolean _closeDataTransfer(final DataTransfer transfer) {
        var result = false;
        final var serverName = transfer.getTransferServerName();
        _log.debug("Close DataTransfer {} on DataMover {}", transfer.getId(), serverName);
        try {
            final var mover = getDataMoverInterface(serverName);
            if (mover != null) {
                result = mover.close(transfer);
            } else {
                _log.warn("DataTransfer {} not closed (DataMover {} not available)", transfer.getId(), serverName);
            }
        } catch (final Throwable t) {
            _log.warn("Could not close DataTransfer {} on DataMover {}", transfer.getId(), serverName, t);
        }
        return result;
    }

    /**
     * Reset transfer server.
     *
     * @param root
     *            the root
     * @param comment
     *            the comment
     */
    public void resetTransferServer(final String root, final String comment) {
        if (theTransferRepository == null) {
            return;
        }
        _log.debug("Reset {}: {}", root, comment);
        final List<String> affectedDestinations = new ArrayList<>();
        // Find all the affected DataTransfers, stop them and notify the
        // Transfer Scheduler!
        for (final DataTransfer cached : theTransferRepository.getList()) {
            if ((root.equals(cached.getMoverName()) || root.equals(cached.getTransferServerName()))
                    && !StatusFactory.INTR.equals(cached.getStatusCode())) {
                // Do not expire the cached instance before completion accounting runs.
                final var transfer = (DataTransfer) cached.clone();
                final var destination = transfer.getDestinationName();
                _log.debug("Reset DataTransfer {} for Destination {} ({})", transfer.getId(), destination, comment);
                transfer.setStatusCode(StatusFactory.INTR);
                transfer.setFailedTime(new Timestamp(System.currentTimeMillis()));
                transfer.setComment(comment);
                transfer.setFinishTime(null);
                transfer.setSent(0);
                transfer.setDuration(0);
                transfer.setPutTime(null);
                updateDataTransfer(transfer);
                if (!affectedDestinations.contains(destination)) {
                    affectedDestinations.add(destination);
                }
            }
        }
        // Restart all the affected Destinations to avoid them getting stuck
        // with pending connections to/from the Transfer Servers!
        for (final String destination : affectedDestinations) {
            try {
                theTransferScheduler.restartDestination(null, comment, destination, false, false);
            } catch (final Throwable t) {
                _log.warn("Restarting destination: {}", destination, t);
            }
        }
    }

    /**
     * Reset destination.
     *
     * @param destination
     *            the destination
     * @param comment
     *            the comment
     */
    public void resetDestination(final Destination destination, final String comment) {
        if (theTransferRepository == null) {
            return;
        }
        _log.debug("Reset Destination {}", destination.getName());
        final var name = destination.getName();
        for (final DataTransfer transfer : theTransferRepository.getList()) {
            if (name.equals(transfer.getDestinationName()) && StatusFactory.EXEC.equals(transfer.getStatusCode())) {
                theTransferScheduler.releaseHostReservation(transfer);
                theTransferRepository.removeValue(transfer);
                _closeDataTransfer(transfer);
                transfer.setStatusCode(StatusFactory.INTR);
                transfer.setFailedTime(new Timestamp(System.currentTimeMillis()));
                transfer.setComment(comment);
                transfer.setFinishTime(null);
                transfer.setSent(0);
                transfer.setDuration(0);
                transfer.setPutTime(null);
                getDataBase().tryUpdate(transfer);
                addTransferHistory(transfer);
            }
        }
    }

    /**
     * Called when a ProxyHost sends an update to the Master.
     *
     * @param name
     *            the name
     *
     * @return the long
     */
    @Override
    public long proxyHostIsAlive(final String name) {
        if (theProxyHostRepository != null) {
            // Let's add this ProxyHost to the repository. If it is there
            // already it will be simply updated!
            if (!theProxyHostRepository.containsKey(name)) {
                _log.debug("ProxyHost was not registered yet: {}", name);
            }
            theProxyHostRepository.put(new ProxyHostRepository.ProxyHost(name));
        }
        // Return the start time to allow the ProxyHost to check if the
        // MasterServer was restarted. If it was the case then it would have to
        // reset all its transmissions!
        return getStartDate().getTime();
    }

    /**
     * Gets the names of every currently active (non-expired) ProxyHost, i.e. every Data Mover which reaches the
     * MasterServer only through the REST interface (see {@link #proxyHostIsAlive(String)}) rather than a direct RMI
     * connection. Used by the "Live ECPDS Earth" globe visualisation to show a distinct marker only for ProxyHosts, not
     * for every ordinary, directly-connected Data Mover.
     *
     * @return the active ProxyHost names, or an empty array if the ProxyHostRepository is disabled
     */
    public String[] getActiveProxyHostNames() {
        if (theProxyHostRepository == null) {
            return new String[0];
        }
        return theProxyHostRepository.getList().stream().map(proxyHost -> proxyHost._name).toArray(String[]::new);
    }

    /**
     * Registers a new service root.
     *
     * <p>
     * If the service is a DataMover or DataProxy, the corresponding TransferServer is reset to reflect a potential
     * restart.
     * </p>
     *
     * <p>
     * For DataMover services, this method also verifies the ECproxy address and port advertised by the mover and
     * optionally updates the database entry if a change is detected.
     * </p>
     *
     * @param access
     *            the client interface used to communicate with the service
     * @param host
     *            the hostname from which the service is connecting
     * @param root
     *            the logical root name identifying the TransferServer
     * @param service
     *            the service type (e.g. "DataMover", "DataProxy")
     */
    @Override
    public void addRoot(final ClientInterface access, final String host, final String root, final String service) {
        final var type = ServiceType.from(service);
        if (type.isMover() || type.isProxy()) {
            resetTransferServer(root, service + " " + root + " restarted");
        }
        if (type.isMover()) {
            handleDataMoverRegistration(access, host, root);
        }
        super.addRoot(access, host, root, service);
    }

    /**
     * Handles additional registration logic specific to DataMover services.
     *
     * <p>
     * This method retrieves the ECproxy address exposed by the mover, resolves the effective host to use (especially in
     * the case of wildcard bindings such as 0.0.0.0 or ::), and checks whether the stored TransferServer configuration
     * needs updating.
     * </p>
     *
     * @param access
     *            the client interface, expected to implement {@link MoverInterface}
     * @param host
     *            the hostname used to connect to the mover
     * @param root
     *            the logical root name identifying the TransferServer
     */
    private void handleDataMoverRegistration(final ClientInterface access, final String host, final String root) {
        final var transport = ecmwf.common.rmi.RmiStubTransport.inspect(access);
        switch (transport) {
        case NON_TLS_FACTORY -> _log.warn("DataMover {} registered an RMI callback without a TLS socket factory", root);
        case UNKNOWN -> _log.warn("Cannot identify the RMI callback socket factory for DataMover {}", root);
        case TLS_FACTORY, MUTUAL_TLS_FACTORY, TRUSTED_TLS_FACTORY -> _log
                .debug("DataMover {} registered an RMI callback with a recognized TLS socket factory", root);
        }
        final var base = getDataBase();
        final var server = base.getTransferServerObject(root);
        if (server == null) {
            _log.warn("TransferServer {} not registered in the database", root);
            return;
        }
        try {
            final var group = base.getTransferGroupObject(server.getTransferGroupName());
            if (group != null) {
                TransferScheduler.registerMoverMetrics(server.getTransferGroupName(), root, group.getVolumeCount());
            }
        } catch (final Throwable t) {
            _log.debug("Could not pre-register download metrics for DataMover {}", root, t);
        }
        try {
            final var mover = MoverInterface.class.cast(access);
            final var address = mover.getECproxyAddressAndPort();
            _log.debug("Checking ECproxy for TransferServer {}: {} (host={})", root, address, host);
            final var parsed = parseAddress(address);
            final var resolvedHost = resolveHost(parsed.host(), host, root);
            final var resolvedPort = parsed.port();
            updateServerIfChanged(base, server, resolvedHost, resolvedPort);
        } catch (final Throwable t) {
            _log.warn("Failed updating TransferServer {}", root, t);
        }
    }

    private record HostPort(String host, int port) {
    }

    /**
     * Parses an address string in the format "host:port".
     *
     * <p>
     * This method extracts the host and port components and returns them as a {@code HostPort} record.
     * </p>
     *
     * @param address
     *            the address string returned by the DataMover
     *
     * @return a {@code HostPort} containing the parsed host and port
     *
     * @throws IllegalArgumentException
     *             if the address format is invalid
     */
    private HostPort parseAddress(final String address) {
        final var index = address.lastIndexOf(':');
        if (index < 0) {
            throw new IllegalArgumentException("Invalid address format: " + address);
        }
        final var host = address.substring(0, index);
        final var port = Integer.parseInt(address.substring(index + 1));
        return new HostPort(host, port);
    }

    /**
     * Resolves the effective host address to use for a DataMover.
     *
     * <p>
     * If the mover advertises an empty or wildcard binding (e.g. 0.0.0.0 or ::), this method attempts to determine a
     * more suitable externally reachable address using the connection host or root name.
     * </p>
     *
     * @param listenAddress
     *            the host address advertised by the mover
     * @param connectionHost
     *            the hostname used to connect to the mover
     * @param root
     *            the logical root name
     *
     * @return the resolved host address to store in the database
     */
    private String resolveHost(final String listenAddress, final String connectionHost, final String root) {
        if (!isEmpty(listenAddress) && !isWildcardAddress(listenAddress)) {
            return listenAddress;
        }
        if (isLocalHost(connectionHost)) {
            return root;
        }
        return connectionHost;
    }

    /**
     * Determines whether the provided address represents a wildcard binding (i.e. listening on all interfaces).
     *
     * @param address
     *            the address to check
     *
     * @return true if the address is a wildcard binding, false otherwise
     */
    private boolean isWildcardAddress(final String address) {
        return "0.0.0.0".equals(address) || "::".equals(address);
    }

    /**
     * Determines whether the provided hostname represents a local loopback address.
     *
     * @param host
     *            the hostname to evaluate
     *
     * @return true if the host refers to the local machine
     */
    private boolean isLocalHost(final String host) {
        return "localhost".equalsIgnoreCase(host) || "127.0.0.1".equals(host) || "::1".equals(host);
    }

    /**
     * Updates the TransferServer configuration if the ECproxy host or port differs from the stored values.
     *
     * <p>
     * The update is performed only if the configuration flag "Master.updateECproxyAddressAndPort" is enabled.
     * </p>
     *
     * @param base
     *            the database instance
     * @param server
     *            the TransferServer object to update
     * @param newHost
     *            the newly resolved host
     * @param newPort
     *            the newly resolved port
     */
    private void updateServerIfChanged(final DataBase base, final TransferServer server, final String newHost,
            final int newPort) {
        final var currentHost = server.getHost();
        final var hostChanged = !Objects.equals(newHost, currentHost);
        final var portChanged = newPort != server.getPort();
        if (!hostChanged && !portChanged) {
            return;
        }
        _log.info("ECproxy address change detected for TransferServer {}: {}:{} -> {}:{}", server.getName(),
                currentHost, server.getPort(), newHost, newPort);
        if (isEmpty(currentHost) || Cnf.at("Master", "updateECproxyAddressAndPort", false)) {
            server.setHost(newHost);
            server.setPort(newPort);
            base.tryUpdate(server);
        } else {
            _log.warn("Automatic update disabled (Master.updateECproxyAddressAndPort=no)");
        }
    }

    /**
     * Removes the expired.
     *
     * @param root
     *            the root
     * @param service
     *            the service
     */
    @Override
    public void removeExpired(final String root, final String service) {
        super.removeExpired(root, service);
        if ("DataMover".equals(service) || "DataProxy".equals(service)) {
            resetTransferServer(root, service + " " + root + " interrupted");
        }
    }

    /**
     * {@inheritDoc}
     *
     * Records a heartbeat for DataMover services in the in-memory availability buffer so the MoverAvailabilityScheduler
     * can persist per-minute availability to the database.
     */
    @Override
    public long isRegistred(final String root, final String service) {
        final var result = super.isRegistred(root, service);
        if (result > 0 && "DataMover".equals(service)) {
            final var minute = (result / 60_000L) * 60_000L;
            MOVER_AVAILABILITY_BUFFER.put(root + "|" + minute, Boolean.TRUE);
        }
        return result;
    }

    /**
     * Import EC user.
     *
     * @param uid
     *            the uid
     *
     * @return the EC user
     *
     * @throws EccmdException
     *             the eccmd exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public ECUser importECUser(final String uid) throws EccmdException, RemoteException {
        try {
            return identityExtensions.lookup(uid);
        } catch (IOException | RuntimeException e) {
            throw new EccmdException("External user directory lookup failed");
        }
    }

    /**
     * Handle E cuser update.
     *
     * This method is called when an ECUser change is detected (when the database has just been updated with a new
     * version from NIS).
     *
     * @param ecuser
     *            the ecuser
     */
    @Override
    public void handleECuserUpdate(final ECUser ecuser) {
        final var name = ecuser.getName();
        _log.debug("Update detected for ecuser: " + name);
        var webUser = getDataBase().getWebUserObject(name);
        if (webUser == null) {
            // The Webuser does not exists!
            _log.debug("Creating Webuser: " + name);
            webUser = new WebUser(name);
            webUser.setName(ecuser.getComment());
            webUser.setActive(true);
            try {
                getDataBase().insert(webUser, false);
            } catch (final DataBaseException e) {
                _log.warn("Error inserting Webuser: " + name, e);
            }
        } else {
            // Update the id and name fields only!
            _log.debug("Updating Webuser: " + name);
            webUser.setId(name);
            webUser.setName(ecuser.getComment());
            getDataBase().tryUpdate(webUser);
        }
    }

    /**
     * Gets the MBean info.
     *
     * @return the MBean info
     */
    @Override
    public MBeanInfo getMBeanInfo() {
        return MBeanManager.addMBeanInfo(super.getMBeanInfo(), "The ECpds MasterServer deals with data transfers",
                new MBeanAttributeInfo[] { new MBeanAttributeInfo("SendMailForTransfersEnabled", "java.lang.Boolean",
                        "SendMailForTransfersEnabled: global switch for the per-Destination MailOnEnd/MailOnError transfer-completion emails.",
                        true, true, false),
                        new MBeanAttributeInfo("TraceEnabled", "java.lang.Boolean",
                                "TraceEnabled: logs each monitoring-interface call's duration, result and caller stack at debug level.",
                                true, true, false),
                        new MBeanAttributeInfo("SynchronizedCount", "java.lang.Long",
                                "SynchronizedCount: number of keyed locks currently held across all Synchronized lock registries (JVM-wide, diagnostic).",
                                true, false, false) },
                new MBeanOperationInfo[] { new MBeanOperationInfo("computeFilterEfficiency",
                        "computeFilterEfficiency(destination,email,filter,date,includeStdby): check the efficiency of filtering",
                        new MBeanParameterInfo[] {
                                new MBeanParameterInfo("destination", "java.lang.String", "target destination"),
                                new MBeanParameterInfo("email", "java.lang.String", "email to receive the results"),
                                new MBeanParameterInfo("filter", "java.lang.String", "filter to be used"),
                                new MBeanParameterInfo("date", "java.lang.String", "in the form yyyy-MM-dd"),
                                new MBeanParameterInfo("includeStdby", "java.lang.Boolean",
                                        "should we include standby files?"),
                                new MBeanParameterInfo("pattern", "java.lang.String", "pattern for file selection") },
                        "java.lang.String", MBeanOperationInfo.ACTION),
                        new MBeanOperationInfo("exportDestinationsAndHosts",
                                "exportDestinationsAndHosts(dir,type): export destinations, hosts and association to backup files in dir",
                                new MBeanParameterInfo[] {
                                        new MBeanParameterInfo("dir", "java.lang.String",
                                                "dir where to export backup files"),
                                        new MBeanParameterInfo("type", "java.lang.Integer",
                                                "type of Destinations to export (-1 == all)") },
                                "void", MBeanOperationInfo.ACTION),
                        new MBeanOperationInfo("cleanHost",
                                "cleanHost(hostId): remove unused parameters in data window for selected Host",
                                new MBeanParameterInfo[] {
                                        new MBeanParameterInfo("hostId", "java.lang.String", "Host identifier") },
                                "void", MBeanOperationInfo.ACTION),
                        new MBeanOperationInfo("cleanHosts",
                                "cleanHosts(hostType): remove unused parameters in data window for Host of the selected Type",
                                new MBeanParameterInfo[] { new MBeanParameterInfo("hostType", "java.lang.String",
                                        "Host type (e.g. Dissemination, Acquisition ...)") },
                                "void", MBeanOperationInfo.ACTION),
                        new MBeanOperationInfo("cleanHosts",
                                "cleanHosts(): remove unused parameters in data window for each Host",
                                new MBeanParameterInfo[0], "void", MBeanOperationInfo.ACTION),
                        new MBeanOperationInfo("importDestinationsAndHosts",
                                "importDestinationsAndHosts(dir): import destinations, hosts and association from backup files in dir",
                                new MBeanParameterInfo[] { new MBeanParameterInfo("dir", "java.lang.String",
                                        "dir where to import backup files") },
                                "void", MBeanOperationInfo.ACTION),
                        new MBeanOperationInfo("purgeProxyHosts",
                                "purgeProxyHosts: purge the storage filesystem on every ProxyHost",
                                new MBeanParameterInfo[0], "void", MBeanOperationInfo.ACTION),
                        new MBeanOperationInfo("purgeDataMovers",
                                "purgeDataMovers: purge the storage filesystem on every DataMover",
                                new MBeanParameterInfo[0], "void", MBeanOperationInfo.ACTION),
                        new MBeanOperationInfo("restartAllDestinations",
                                "restartAllDestinations(graceful): restart all the destinations",
                                new MBeanParameterInfo[] {
                                        new MBeanParameterInfo("graceful", "java.lang.Boolean", "graceful restart") },
                                "java.lang.Boolean", MBeanOperationInfo.ACTION),
                        new MBeanOperationInfo("updateHostLocations",
                                "updateHostLocations(): update the latitude/longitude for the hosts configured for automatic location",
                                new MBeanParameterInfo[0], "java.lang.Integer", MBeanOperationInfo.ACTION),
                        new MBeanOperationInfo("cleanAccessControl",
                                "cleanAccessControl(): remove the access control for the destinations which have already been removed",
                                new MBeanParameterInfo[0], "java.lang.Integer", MBeanOperationInfo.ACTION),
                        new MBeanOperationInfo("holdAllDestinations",
                                "holdAllDestinations(graceful): stop all the destinations",
                                new MBeanParameterInfo[] {
                                        new MBeanParameterInfo("graceful", "java.lang.Boolean", "graceful restart") },
                                "java.lang.Boolean", MBeanOperationInfo.ACTION),
                        new MBeanOperationInfo("getTargetName", "getTargetName(dataTransferId): get the target name",
                                new MBeanParameterInfo[] { new MBeanParameterInfo("dataTransferId", "java.lang.Long",
                                        "id of the data transfer") },
                                "java.lang.String", MBeanOperationInfo.ACTION),
                        new MBeanOperationInfo("updateTransferStatus",
                                "updateTransferStatus(transferId,status,commit): update the status of the data transfer",
                                new MBeanParameterInfo[] {
                                        new MBeanParameterInfo("transferId", "java.lang.Integer",
                                                "the transfer identifier"),
                                        new MBeanParameterInfo("status", "java.lang.String", "the status code"),
                                        new MBeanParameterInfo("commit", "java.lang.Boolean", "commit the change"),
                                        new MBeanParameterInfo("user", "java.lang.String", "the user name") },
                                "java.lang.Boolean", MBeanOperationInfo.ACTION),
                        new MBeanOperationInfo("mqttPublish",
                                "mqttPublish(topic,qos,expiryInterval,contentType,clientId,payload,retain): publish event to all transfer servers from all transfer groups",
                                new MBeanParameterInfo[] {
                                        new MBeanParameterInfo("topic", "java.lang.String", "the topic"),
                                        new MBeanParameterInfo("qos", "java.lang.Integer", "the qos"),
                                        new MBeanParameterInfo("expiryInterval", "java.lang.Long",
                                                "the expiry interval"),
                                        new MBeanParameterInfo("contentType", "java.lang.String", "the content type"),
                                        new MBeanParameterInfo("clientId", "java.lang.String", "the client id"),
                                        new MBeanParameterInfo("payload", "java.lang.String", "the payload"),
                                        new MBeanParameterInfo("retain", "java.lang.Boolean", "the retain flag") },
                                "java.lang.Boolean", MBeanOperationInfo.ACTION),
                        new MBeanOperationInfo("getMqttClientsCount",
                                "getMqttClientsCount(): get total number of mqtt clients across all mqtt brokers",
                                new MBeanParameterInfo[0], "java.lang.Integer", MBeanOperationInfo.ACTION),
                        new MBeanOperationInfo("mqttRemoveTopic",
                                "mqttRemoveTopic(topic): remove retain message from all mqtt brokers",
                                new MBeanParameterInfo[] { new MBeanParameterInfo("topic", "java.lang.String",
                                        "topic associated to the retain message") },
                                "java.lang.Integer", MBeanOperationInfo.ACTION),
                        new MBeanOperationInfo("getIncomingConnectionIds",
                                "getIncomingConnectionIds(): get all incoming connections on all data movers",
                                new MBeanParameterInfo[0], "java.lang.String", MBeanOperationInfo.ACTION),
                        new MBeanOperationInfo("getDataVolumeInformations",
                                "getDataVolumeInformations(): get data volume informations from all data movers",
                                new MBeanParameterInfo[0], "java.lang.String", MBeanOperationInfo.ACTION),
                        new MBeanOperationInfo("getContacts", "getContacts(): get contact details for each destination",
                                new MBeanParameterInfo[0], "java.lang.String", MBeanOperationInfo.ACTION),
                        new MBeanOperationInfo("closeAllIncomingConnections",
                                "closeAllIncomingConnections(): close all incoming connections on all data movers",
                                new MBeanParameterInfo[0], "java.lang.Boolean", MBeanOperationInfo.ACTION),
                        new MBeanOperationInfo("closeAllIncomingConnections",
                                "closeAllIncomingConnections(dataMoverName): close all incoming connections for the specified data mover",
                                new MBeanParameterInfo[] { new MBeanParameterInfo("dataMoverName", "java.lang.String",
                                        "data mover to close all the incoming connections") },
                                "java.lang.Boolean", MBeanOperationInfo.ACTION),
                        new MBeanOperationInfo("insertAccessControl",
                                "insertAccessControl(destinationName): recover/create permissions for the specified destination",
                                new MBeanParameterInfo[] { new MBeanParameterInfo("destinationName", "java.lang.String",
                                        "destination name to recover the permissions") },
                                "java.lang.Boolean", MBeanOperationInfo.ACTION),
                        new MBeanOperationInfo("closeIncomingConnection",
                                "closeIncomingConnection(id): close specified incoming connection",
                                new MBeanParameterInfo[] { new MBeanParameterInfo("id", "java.lang.String",
                                        "id to close in the form dataMoverName_identifier as shown in getIncomingConnectionIds") },
                                "java.lang.Boolean", MBeanOperationInfo.ACTION) });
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
            if ("SendMailForTransfersEnabled".equals(attributeName)) {
                return sendMailNotificationsForTransfers;
            }
            if ("TraceEnabled".equals(attributeName)) {
                return MonitorCall.getTrace();
            }
        } catch (final Exception e) {
            _log.warn("Getting an MBean attribute", e);
            throw new MBeanException(e);
        }
        return super.getAttribute(attributeName);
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
        if ("SendMailForTransfersEnabled".equals(name)) {
            sendMailNotificationsForTransfers = (Boolean) value;
            return true;
        }
        if ("TraceEnabled".equals(name)) {
            MonitorCall.setTrace((Boolean) value);
            return true;
        }
        return super.setAttribute(name, value);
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
            if ("computeFilterEfficiency".equals(operationName) && signature.length == 5
                    && "java.lang.String".equals(signature[0]) && "java.lang.String".equals(signature[1])
                    && "java.lang.String".equals(signature[2]) && "java.lang.String".equals(signature[3])
                    && "java.lang.Boolean".equals(signature[4]) && "java.lang.String".equals(signature[5])) {
                return computeFilterEfficiency((String) params[0], (String) params[1], (String) params[2],
                        Format.toTime("yyyy-MM-dd", (String) params[3]), (Boolean) params[4], (String) params[5]);
            }
            if ("cleanHost".equals(operationName) && signature.length == 1 && "java.lang.String".equals(signature[0])) {
                final var base = getECpdsBase();
                final var host = base.getHost((String) params[0]);
                HostCleaning.cleanHost(base, host);
                return true;
            }
            if ("cleanHosts".equals(operationName) && signature.length == 1
                    && "java.lang.String".equals(signature[0])) {
                final var base = getECpdsBase();
                return HostCleaning.cleanHosts(base, (String) params[0]) + " Host(s) processed";
            }
            if ("cleanHosts".equals(operationName) && signature.length == 0) {
                return HostCleaning.cleanHosts(getECpdsBase()) + " Host(s) processed";
            }
            if ("updateHostLocations".equals(operationName) && signature.length == 0) {
                return updateHostLocations();
            }
            if ("purgeDataMovers".equals(operationName) && signature.length == 0) {
                _purgeDataMovers();
                return true;
            }
            if ("purgeProxyHosts".equals(operationName) && signature.length == 0) {
                _purgeProxyHosts();
                return true;
            }
            if ("cleanAccessControl".equals(operationName) && signature.length == 0) {
                return AccessControl.cleanAccessControl(getECpdsBase());
            }
            if ("getTargetName".equals(operationName) && signature.length == 1
                    && "java.lang.Long".equals(signature[0])) {
                final var transfer = getDataBase().getDataTransfer((Long) params[0]);
                return TransferManagement.getTargetName(transfer, transfer.getHost().getDir());
            }
            if ("updateTransferStatus".equals(operationName) && signature.length == 4
                    && "java.lang.Integer".equals(signature[0]) && "java.lang.String".equals(signature[1])
                    && "java.lang.Boolean".equals(signature[2]) && "java.lang.String".equals(signature[3])) {
                return updateTransferStatus(((Integer) params[0]).intValue(), (String) params[1], ((Boolean) params[2]),
                        (String) params[3], "By JMX client from the JMX management interface", true, true, true);
            }
            if ("mqttPublish".equals(operationName) && signature.length == 7 && "java.lang.String".equals(signature[0])
                    && "java.lang.Integer".equals(signature[1]) && "java.lang.Long".equals(signature[2])
                    && "java.lang.String".equals(signature[3]) && "java.lang.String".equals(signature[4])
                    && "java.lang.String".equals(signature[5]) && "java.lang.Boolean".equals(signature[6])) {
                publishToMQTTBroker((String) params[0], (Integer) params[1], (Long) params[2], (String) params[3],
                        (String) params[4], (String) params[5], ((Boolean) params[6]));
                return true;
            }
            if ("mqttRemoveTopic".equals(operationName) && signature.length == 1
                    && "java.lang.String".equals(signature[0])) {
                removeFromMQTTBroker((String) params[0]);
                return true;
            }
            if ("getMqttClientsCount".equals(operationName) && signature.length == 0) {
                return getMQTTClientsCount();
            }
            if ("exportDestinationsAndHosts".equals(operationName) && signature.length == 2
                    && "java.lang.String".equals(signature[0]) && "java.lang.Integer".equals(signature[1])) {
                _exportDestinationsAndHosts((String) params[0], (Integer) params[1]);
                return true;
            }
            if ("importDestinationsAndHosts".equals(operationName) && signature.length == 1
                    && "java.lang.String".equals(signature[0])) {
                _importDestinationsAndHosts((String) params[0]);
                return true;
            }
            if ("restartAllDestinations".equals(operationName) && signature.length == 1
                    && "java.lang.Boolean".equals(signature[0])) {
                getTransferScheduler().restartAllDestinations(null, ((Boolean) params[0]));
                return true;
            }
            if ("holdAllDestinations".equals(operationName) && signature.length == 1
                    && "java.lang.Boolean".equals(signature[0])) {
                getTransferScheduler().holdAllDestinations(null, StatusFactory.STOP, ((Boolean) params[0]));
                return true;
            }
            if ("closeIncomingConnection".equals(operationName) && signature.length == 1
                    && "java.lang.String".equals(signature[0])) {
                return closeIncomingConnection((String) params[0]);
            }
            if ("closeAllIncomingConnections".equals(operationName) && signature.length == 1
                    && "java.lang.String".equals(signature[0])) {
                closeAllIncomingConnections((String) params[0]);
                return true;
            }
            if ("closeAllIncomingConnections".equals(operationName) && signature.length == 0) {
                closeAllIncomingConnections();
                return true;
            }
            if ("getIncomingConnectionIds".equals(operationName) && signature.length == 0) {
                return getIncomingConnectionIds();
            }
            if ("getDataVolumeInformations".equals(operationName) && signature.length == 0) {
                return getDataVolumeInformations();
            }
            if ("getContacts".equals(operationName) && signature.length == 0) {
                final var result = new StringBuilder();
                final var contacts = management.getContacts(true);
                for (final String destination : contacts.keySet()) {
                    result.append("Destination " + destination + ": " + contacts.get(destination) + "\n");
                }
                return result.isEmpty() ? "No contact found" : result.toString();
            }
            if ("insertAccessControl".equals(operationName) && signature.length == 1
                    && "java.lang.String".equals(signature[0])) {
                AccessControl.insertAccessControl(getDataBase(ECpdsBase.class), (String) params[0]);
                return true;
            }
        } catch (final Exception e) {
            _log.warn("Invoking the {} MBean method", operationName, e);
            throw new MBeanException(e);
        }
        return super.invoke(operationName, params, signature);
    }

    /**
     * Update data transfers.
     *
     * @param transfers
     *            the transfers
     *
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public void updateDataTransfers(final DataTransfer[] transfers) throws RemoteException {
        try {
            for (DataTransfer transfer : transfers) {
                final var id = transfer.getId();
                if (!getHostConnectionLimits().isCurrentTransferAttempt(transfer)
                        || TransferTracing.isStale(getDataTransferFromCache(id), transfer)) {
                    _log.warn("Ignoring outdated transfer {} update from trace attempt {}", id,
                            transfer.getTraceAttemptId());
                    continue;
                }
                HostPasswordDeliveryDispatch.recordSuccess(getDataBase(ECpdsBase.class), transfer);
                if (transfer.getDestination() == null && getDataTransferFromCache(id) != null) {
                    // This update comes from a ProxyHost and it is being processed
                    // on the Master, so we only take the relevant information (the
                    // full Destination object is not set in the JSON request)!
                    _log.debug("Received update from Proxy Host-{}: {} (found in cache)", transfer.getProxyHostName(),
                            transfer);
                    // We have to create a clone otherwise the TransferRepository
                    // will detect the status change and if the file is DONE then it
                    // will be removed from the repository too soon!
                    final var found = getDataTransfer(id);
                    if (found != null && found.clone() instanceof final DataTransfer local) {
                        try {
                            local.setFinishTime(transfer.getFinishTime());
                            local.setFailedTime(transfer.getFailedTime());
                            local.setPutTime(transfer.getPutTime());
                            local.setSent(transfer.getSent());
                            local.setDuration(transfer.getDuration());
                            local.setDurationOnClose(transfer.getDurationOnClose());
                            local.setComment(transfer.getComment());
                            local.setDeliveredName(transfer.getDeliveredName());
                            local.setStatusCode(transfer.getStatusCode());
                            local.setRatio(transfer.getRatio());
                            local.setCompressed(transfer.getCompressed());
                            local.setCompressedOnTheFly(transfer.getCompressedOnTheFly());
                            local.setStatistics(transfer.getStatistics());
                            local.setDeliveryTrace(transfer.getDeliveryTrace());
                            local.setWeatherExecutionId(transfer.getWeatherExecutionId());
                            TransferTracing.copy(transfer, local);
                            local.setProxyName(transfer.getProxyHostName());
                            final var hostName = transfer.getHostName();
                            if (hostName != null) {
                                local.setHost(getECpdsBase().getHost(hostName));
                                local.setHostName(hostName);
                            }
                            // We want now to update the updated local object!
                            _log.debug("Local DataTransfer-{} updated", id);
                            transfer = local;
                        } catch (final Throwable t) {
                            _log.warn("Couldn't update DataTransfer-{} from remote DataMover", id, t);
                            continue;
                        }
                    } else {
                        _log.warn("Couldn't find/clone DataTransfer-{}", id);
                    }
                }
                // Let's update the DataTransfer!
                updateDataTransfer(transfer);
            }
        } catch (final Throwable t) {
            throw Format.getRemoteException("MasterServer=" + getRoot(), t);
        }
    }

    /**
     * Update download progress.
     *
     * @param progress
     *            the progress
     *
     * @return the download progress[]
     *
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public DownloadProgress[] updateDownloadProgress(final DownloadProgress[] progress) throws RemoteException {
        try {
            final List<DownloadProgress> toInterrupt = new ArrayList<>();
            for (final DownloadProgress aProgress : progress) {
                final var dataFileId = aProgress.getDataFileId();
                final var root = aProgress.getRoot();
                final var byteSent = aProgress.getByteSent();
                final var progressInterface = getProgressInterface(dataFileId);
                if (progressInterface != null) {
                    // We found it!
                    progressInterface.update(root, byteSent);
                    _offerAcquisitionLiveSample(progressInterface, root, byteSent, LiveTransferSample.STATUS_ACTIVE);
                } else {
                    // Not found so it should be interrupted on the Mover (e.g. the
                    // retrieval has been interrupted because it was too slow)!
                    _log.warn("DownloadProgress not found/ignored - " + aProgress.toString());
                    toInterrupt.add(aProgress);
                }
            }
            // Return all the DownloadProgress not found so that the Mover can
            // interrupt them!
            return toInterrupt.toArray(new DownloadProgress[toInterrupt.size()]);
        } catch (final Throwable t) {
            throw Format.getRemoteException("MasterServer=" + getRoot(), t);
        }
    }

    /**
     * Feeds an Acquisition retrieval's progress - or its terminal outcome - into the {@link LiveTransferRegistry}, for
     * the "Live ECPDS Earth" globe visualisation, when the given {@link ProgressInterface} is a genuine Acquisition
     * retrieval (see {@link ProgressInterface#isAcquisition()}) and the registry currently has at least one interested
     * listener (see {@link LiveTransferRegistry#isEnabled()}). Best-effort: any error is logged and swallowed, since
     * this is purely a visualisation feed and must never affect the retrieval itself. Uses the negated
     * {@code dataFileId} as the sample's transfer id, since Acquisition retrieval is tracked per-DataFile (not
     * per-DataTransfer) and this keeps it from colliding with genuine DataTransfer ids (always positive) used by
     * Dissemination samples in the same registry.
     *
     * <p>
     * Sending the terminal ({@link LiveTransferSample#STATUS_DONE}/{@link LiveTransferSample#STATUS_FAILED}) call once
     * the retrieval finishes (see the {@code DownloadThread.configurableRun()} {@code finally} block) - mirroring what
     * the DataMover-side {@code MoverServer} already does for Dissemination samples - matters for more than tidying up
     * the "Active Transfers" marker promptly: without it, {@link LiveTransferRegistry}'s per-transfer last-known-bytes
     * baseline for this id is never reset, so a retried Acquisition of the same DataFile would have its already-
     * counted bytes subtracted from (and therefore silently missing from) the rolling 24h total once the retry's
     * cumulative count re-passes the previous attempt's high-water mark.
     *
     * @param progressInterface
     *            the progress interface for the retrieval this update relates to
     * @param root
     *            the name of the DataMover performing the retrieval
     * @param byteSent
     *            the number of bytes retrieved so far
     * @param status
     *            one of {@link LiveTransferSample#STATUS_ACTIVE}, {@link LiveTransferSample#STATUS_DONE} or
     *            {@link LiveTransferSample#STATUS_FAILED}
     */
    void _offerAcquisitionLiveSample(final ProgressInterface progressInterface, final String root, final long byteSent,
            final String status) {
        if (!progressInterface.isAcquisition() || !LiveTransferRegistry.getInstance().isEnabled()) {
            return;
        }
        try {
            final var source = progressInterface.getSourceHost();
            final var duration = progressInterface.getDuration();
            final var rate = duration > 0 ? (double) byteSent * 8000 / duration : -1;
            LiveTransferRegistry.getInstance()
                    .update(new LiveTransferSample[] { new LiveTransferSample(-progressInterface.getDataFileId(), root,
                            progressInterface.getDestinationName(), source != null ? source.getName() : null,
                            source != null ? source.getNickname() : null, source != null ? source.getHost() : null,
                            source != null ? source.getTransferMethodName() : null, progressInterface.getFileSize(),
                            byteSent, duration, rate, status, LiveTransferSample.DIRECTION_ACQUISITION,
                            source != null ? source.getType() : null)
                                    .withAttempt(progressInterface instanceof DownloadScheduler.DownloadThread thread
                                            ? thread._liveAttemptId : null) });
        } catch (final Throwable t) {
            _log.debug("Building LiveTransferSample for Acquisition DataFile-{}", progressInterface.getDataFileId(), t);
        }
    }

    /**
     * Update live transfer statistics. Feeds the in-memory {@link LiveTransferRegistry} used by the "Live ECPDS Earth"
     * globe visualisation.
     *
     * @param samples
     *            the samples
     *
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public void updateLiveTransferStatistics(final LiveTransferSample[] samples) throws RemoteException {
        try {
            LiveTransferRegistry.getInstance().update(samples);
        } catch (final Throwable t) {
            throw Format.getRemoteException("MasterServer=" + getRoot(), t);
        }
    }

    /**
     * Whether live transfer monitoring is currently wanted (Live ECPDS Earth - Phase 0).
     *
     * @return true, if enabled
     *
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public boolean isLiveTransferMonitoringEnabled() throws RemoteException {
        return LiveTransferRegistry.getInstance().isEnabled();
    }

    /**
     * Check pending ticket.
     *
     * @param transfer
     *            the transfer
     * @param updateRepository
     *            the update repository
     */
    public void checkPendingTicket(final DataTransfer transfer, final boolean updateRepository) {
        checkPendingTicket(transfer, updateRepository, null);
    }

    private void checkPendingTicket(final DataTransfer transfer, final boolean updateRepository,
            final Runnable beforeRemove) {
        final var ticket = (PendingUpdateTicket) theTicketRepository.removeAfter(transfer.getId(), current -> {
            if (current != null) {
                applyPendingTicket(transfer, (PendingUpdateTicket) current);
            }
            if (beforeRemove != null) {
                beforeRemove.run();
            }
        });
        if (ticket != null) {
            ticket.completed();
            final var code = ticket.getStatusCode();
            if (!StatusFactory.STOP.equals(code) && !StatusFactory.FAIL.equals(code) && !StatusFactory.INIT.equals(code)
                    && !StatusFactory.SCHE.equals(code) && !StatusFactory.FETC.equals(code)) {
                addTransferHistory(transfer);
            }
            if (updateRepository) {
                addDataTransfer(transfer);
            }
        }
    }

    private void applyPendingTicket(final DataTransfer transfer, final PendingUpdateTicket ticket) {
        transfer.setStatusCode(ticket.getStatusCode());
        transfer.setUserStatus(ticket.getUserName());
        transfer.setComment(ticket.getByAndFrom());
        transfer.setDuration(0);
        transfer.setSent(0);
        transfer.setPutTime(null);
    }

    /**
     * Update data transfer.
     *
     * @param transfer
     *            the transfer
     */
    public void updateDataTransfer(final DataTransfer transfer) {
        final var code = transfer.getStatusCode();
        if (StatusFactory.DONE.equals(code) || StatusFactory.STOP.equals(code) || StatusFactory.FAIL.equals(code)
                || StatusFactory.RETR.equals(code) || StatusFactory.INTR.equals(code)) {
            try (final var trace = TransferTracing.completion(transfer); final var scope = trace.makeCurrent()) {
                try {
                    updateDataTransferState(transfer);
                    trace.finish(transfer, StatusFactory.DONE.equals(code));
                    final var outcome = StatusFactory.DONE.equals(code) ? "success"
                            : StatusFactory.RETR.equals(code) || StatusFactory.INTR.equals(code) ? "retry" : "failure";
                    TransferMetrics.transferCompleted(outcome, transfer.getDuration(), transfer.getSent(),
                            io.opentelemetry.context.Context.current());
                } catch (final RuntimeException | Error e) {
                    trace.failed();
                    throw e;
                }
            }
        } else {
            updateDataTransferState(transfer);
        }
    }

    private void updateDataTransferState(final DataTransfer transfer) {
        final var id = transfer.getId();
        if (!getHostConnectionLimits().isCurrentTransferAttempt(transfer)) {
            _log.debug("DataTransfer-{} update from an outdated attempt (ignored)", id);
            return;
        }
        if (getDataTransferFromCache(id) == null) {
            final var code = transfer.getStatusCode();
            if (StatusFactory.DONE.equals(code) || StatusFactory.STOP.equals(code) || StatusFactory.FAIL.equals(code)
                    || StatusFactory.RETR.equals(code) || StatusFactory.INTR.equals(code)) {
                getHostConnectionLimits().releaseTransfer(transfer);
            }
            _log.debug("DataTransfer-" + id + " not in cache (ignored): " + transfer);
            return;
        }
        final var local = getDataTransfer(id);
        if (local != null) {
            transfer.setPriority(local.getPriority());
            // Preserve userStatus from the cached object — the data mover does not know about
            // user-initiated actions (e.g. manual requeue) and always sends userStatus=null.
            if (transfer.getUserStatus() == null) {
                transfer.setUserStatus(local.getUserStatus());
            }
        }
        final var code = transfer.getStatusCode();
        var done = StatusFactory.DONE.equals(code);
        var stop = StatusFactory.STOP.equals(code) || StatusFactory.FAIL.equals(code);
        var retr = StatusFactory.RETR.equals(code) || StatusFactory.INTR.equals(code);
        if (done || stop || retr) {
            final var strictCapture = done && isStrictNotificationCapture(transfer);
            final var retryTime = transfer.getRetryTime();
            final var finishTime = transfer.getFinishTime();
            final var time = new Timestamp(retryTime != null && finishTime != null
                    ? retryTime.getTime() + finishTime.getTime() : System.currentTimeMillis());
            transfer.setFinishTime(time);
            if (done && transfer.getFirstFinishTime() == null) {
                transfer.setFirstFinishTime(time);
            }
            if (strictCapture) {
                try {
                    checkPendingTicket(transfer, false, () -> {
                        if (!StatusFactory.DONE.equals(transfer.getStatusCode())) {
                            return;
                        }
                        if (transfer.getDuration() == 0) {
                            _log.debug("0ms duration detected for DataTransfer-{} push (forcing 1ms)", id);
                            transfer.setDuration(1);
                        }
                        transfer.setNotify(true);
                        transfer.setRecordUPH(true);
                        if (captureStrictNotification(transfer,
                                strictNotificationEventId(transfer)) == StrictCaptureResult.ALREADY_COMMITTED) {
                            throw new AlreadyCapturedNotification();
                        }
                    });
                } catch (final AlreadyCapturedNotification duplicate) {
                    return;
                }
                final var effectiveCode = transfer.getStatusCode();
                done = StatusFactory.DONE.equals(effectiveCode);
                stop = StatusFactory.STOP.equals(effectiveCode) || StatusFactory.FAIL.equals(effectiveCode);
                retr = StatusFactory.RETR.equals(effectiveCode) || StatusFactory.INTR.equals(effectiveCode);
            } else {
                checkPendingTicket(transfer, false);
            }
            theTransferScheduler.notifyCompletion(transfer);
            if (done && transfer.getDuration() == 0) {
                _log.debug("0ms duration detected for DataTransfer-{} push (forcing 1ms)", id);
                transfer.setDuration(1);
            }
            if (done) {
                if (!strictCapture) {
                    transfer.setNotify(true);
                }
                transfer.setRecordUPH(true);
            }
            try {
                final var destination = getDataBase().getDestination(transfer.getDestinationName());
                final var firstRetry = transfer.getRequeueCount() == 0 && transfer.getFailedTime() == null;
                if (done && destination.getMailOnEnd()
                        || (stop || retr && !firstRetry) && destination.getMailOnError()) {
                    sendECpdsMessage(transfer);
                }
                if (done && new DestinationOption(destination).deleteFromSpoolOnSuccess()) {
                    addTransferHistory(transfer);
                    transfer.setDeleted(true);
                    addTransferHistory(transfer, null, code, "Deleted on successful data transmission", false);
                }
            } catch (final DataBaseException e) {
                _log.debug(e);
            }
        }
        addDataTransfer(transfer);
    }

    /**
     * Adds the data transfer.
     *
     * @param transfer
     *            the transfer
     */
    public void addDataTransfer(final DataTransfer transfer) {
        theTransferRepository.put(transfer);
    }

    /**
     * Removes the data transfer.
     *
     * @param transfer
     *            the transfer
     */
    public void removeDataTransfer(final DataTransfer transfer) {
        theTransferRepository.removeValue(transfer);
    }

    /**
     * Removes the data file and data transfers.
     *
     * @param file
     *            the file
     * @param username
     *            the username
     * @param byAndFrom
     *            the comment
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     */
    public void removeDataFileAndDataTransfers(final DataFile file, final String username, final String byAndFrom)
            throws MasterException, DataBaseException {
        for (final DataTransfer transfer : getDataTransfers(file.getId())) {
            // Let's make sure the file is not in EXEC mode!
            updateTransferStatus(transfer.getId(), StatusFactory.STOP, true, username, "Deleted " + byAndFrom, true,
                    false, true);
            // Remove it from the Transfer Repository!
            if (theTransferRepository != null) {
                removeDataTransfer(transfer);
            }
            // Make sure it is stopped
            transfer.setStatusCode(StatusFactory.STOP);
            transfer.setDeleted(true);
            getECpdsBase().update(transfer);
        }
        purgeDataFile(file, byAndFrom);
    }

    /**
     * Adds the transfer history.
     *
     * @param transfer
     *            the transfer
     */
    public void addTransferHistory(final DataTransfer transfer) {
        addTransferHistory(transfer, transfer.getStatusCode(), transfer.getComment());
    }

    /**
     * Adds the transfer history.
     *
     * @param transfer
     *            the transfer
     * @param code
     *            the code
     * @param comment
     *            the comment
     */
    public void addTransferHistory(final DataTransfer transfer, final String code, final String comment) {
        addTransferHistory(transfer, null, code, comment, false);
    }

    /**
     * Adds the transfer history.
     *
     * @param transfer
     *            the transfer
     * @param source
     *            source host
     * @param code
     *            the code
     * @param comment
     *            the comment
     * @param error
     *            is it an error?
     */
    public void addTransferHistory(final DataTransfer transfer, final Host source, final String code,
            final String comment, final boolean error) {
        if (theHistoryRepository == null) {
            return;
        }
        final var history = new TransferHistory();
        history.setDataTransfer(transfer);
        history.setDataTransferId(transfer.getId());
        history.setDestinationName(transfer.getDestinationName());
        history.setError(error || StatusFactory.STOP.equals(code) || StatusFactory.FAIL.equals(code)
                || StatusFactory.INTR.equals(code));
        // If it is retrieval then we should have a source host and if it is
        // dissemination then we should have a dissemination host. Otherwise we don't
        // display any host.
        final var host = source != null ? source : transfer.getHost();
        if (host != null) {
            history.setHost(host);
            history.setHostName(host.getName());
        }
        // The transfer server running the transfer now, which is the one of this attempt.
        history.setTransferServerName(transfer.getTransferServerName());
        history.setSent(transfer.getSent());
        history.setStatusCode(code);
        history.setTime(new Timestamp(System.currentTimeMillis()));
        if (StatusFactory.EXEC.equals(code) && host != null && (comment == null || comment.isEmpty())) {
            final var method = host.getTransferMethod();
            final var groupName = transfer.getTransferServer().getTransferGroupName();
            final var originalTransferServer = transfer.getOriginalTransferServer();
            final var originalName = originalTransferServer != null ? originalTransferServer.getTransferGroupName()
                    : null;
            history.setComment("Trying TransferMethod=" + method.getName() + " (" + method.getECtransModuleName()
                    + ") from TransferGroup=" + groupName + (originalName != null && !groupName.equals(originalName)
                            ? " (data on TransferGroup=" + originalName + ")" : ""));
        } else {
            history.setComment(comment);
        }
        history.setUserStatus(transfer.getUserStatus());
        final var message = history.getComment();
        if (isNotEmpty(message)) {
            _log.debug("Add TransferHistory " + transfer.getId() + "=" + code + ": " + message);
            theHistoryRepository.put(history);
        } else {
            _log.warn("TransferHistory " + transfer.getId() + "=" + code + " not added (no message specified)");
        }
        if (transfer.getNotify()) {
            final var strictCapturePending = transfer.getEvent() && isStrictNotificationCapture(transfer);
            // Is global notification enabled ?
            // Transfer is completed or file is available for download, so we might want to
            // trigger an external event!
            if (!strictCapturePending && (theEventRepository != null) && transfer.getEvent()) {
                NotificationHistory.Event nativeEvent = null;
                if (notificationHistory != null) {
                    try {
                        nativeEvent = notificationHistory.event(transfer);
                    } catch (final Exception e) {
                        _log.error("Notification history event was not prepared for transfer {}", transfer.getId(), e);
                    }
                }
                final var event = new EventRepository.QueuedTransferEvent(transfer, nativeEvent);
                queueTransferEvent(event);
            }
            if (!strictCapturePending) {
                // No need to notify again!
                transfer.setNotify(false);
            }
        }
    }

    public boolean isStrictNotificationCapture(final DataTransfer transfer) {
        if (!NotificationHistory.isCaptureEnabled(transfer)) {
            return false;
        }
        final var mode = DESTINATION_NOTIFICATION.getECtransSetup(transfer.getDestination().getData())
                .getString(DESTINATION_NOTIFICATION_CAPTURE_MODE);
        if (!"strict".equalsIgnoreCase(mode)) {
            return false;
        }
        if (!Cnf.at("NotificationHistory", "revisionFencing", true) || notificationHistory == null
                || theEventRepository == null) {
            throw new IllegalStateException(
                    "Strict notification capture requires NotificationHistory, revisionFencing, and EventRepository");
        }
        return true;
    }

    public StrictCaptureResult captureStrictNotification(final DataTransfer transfer) {
        return captureStrictNotification(transfer, null);
    }

    public String strictNotificationEventId(final DataTransfer transfer) {
        if (!isStrictNotificationCapture(transfer)) {
            return null;
        }
        return notificationHistory.strictEventId(transfer);
    }

    public StrictCaptureResult captureStrictNotification(final DataTransfer transfer, final String eventId) {
        if (!transfer.getNotify() || !isStrictNotificationCapture(transfer)) {
            return StrictCaptureResult.NOT_REQUIRED;
        }
        try {
            final var duplicate = notificationHistory.captureWithTransfer(transfer,
                    eventId == null ? notificationHistory.strictEventId(transfer) : eventId);
            if (duplicate) {
                transfer.setNotify(false);
                return StrictCaptureResult.ALREADY_COMMITTED;
            }
            if (theEventRepository != null && transfer.getEvent()) {
                try {
                    queueTransferEvent(new EventRepository.QueuedTransferEvent(transfer, null));
                } catch (final RuntimeException failure) {
                    _log.warn("Firing event after strict notification capture for transfer {}", transfer.getId(),
                            failure);
                }
            }
            transfer.setNotify(false);
            return StrictCaptureResult.COMMITTED;
        } catch (final Exception e) {
            throw new IllegalStateException("Strict notification capture failed for transfer " + transfer.getId(), e);
        }
    }

    private void queueTransferEvent(final EventRepository.QueuedTransferEvent event) {
        if (theEventRepository.getThreadsSize() > 0) {
            theEventRepository.put(event);
        } else {
            try {
                theEventRepository.update(event);
            } catch (final Exception e) {
                _log.warn("Firing event", e);
            }
        }
    }

    /**
     * Gets the progress interface either from the download schedulers or the ecpds plugin (depending on how the data
     * file is retrieved).
     *
     * @param dataFileId
     *            the data file id
     *
     * @return the progress interface
     */
    public ProgressInterface getProgressInterface(final long dataFileId) {
        // Is it on the AcquisitionScheduler?
        var progress = theAcqDownloadScheduler != null ? theAcqDownloadScheduler.getProgressInterface(dataFileId)
                : null;
        if (progress == null) {
            // Is it on the DisseminationScheduler?
            progress = theDissDownloadScheduler != null ? theDissDownloadScheduler.getProgressInterface(dataFileId)
                    : null;
        }
        if (progress == null) {
            // Is it on the ECpdsPlugin?
            progress = currentDataFiles.get(dataFileId);
        }
        return progress;
    }

    /**
     * Gets the number of bytes retrieved. If the thread is not found on both download schedulers then -1 is returned.
     *
     * @param dataFileId
     *            the data file id
     *
     * @return the retrieved
     */
    public long getRetrieved(final long dataFileId) {
        final var progress = getProgressInterface(dataFileId);
        if (progress != null) {
            return progress.getByteSent();
        }
        return 0;
    }

    /**
     * Gets the transfer server name.
     *
     * @param dataFileId
     *            the data file id
     *
     * @return the transfer server name
     */
    public String getTransferServerName(final long dataFileId) {
        final var progress = getProgressInterface(dataFileId);
        if (progress != null) {
            return progress.getRoot();
        }
        return null;
    }

    /**
     * Gets the data transfer from cache.
     *
     * @param id
     *            the id
     *
     * @return the data transfer from cache
     */
    public DataTransfer getDataTransferFromCache(final long id) {
        return theTransferRepository != null ? theTransferRepository.getDataTransfer(id) : null;
    }

    /**
     * Gets the status.
     *
     * @param destinationName
     *            the Destination name
     *
     * @return the status
     */
    public String getStatus(final String destinationName) {
        return theTransferRepository != null ? theTransferRepository.getStatus(destinationName) : null;
    }

    /**
     * Gets the data transfers.
     *
     * @param destinationName
     *            the destination name
     *
     * @return the data transfers
     */
    public DataTransfer[] getDataTransfers(final String destinationName) {
        return theTransferRepository != null ? theTransferRepository.getDataTransfers(destinationName)
                : new DataTransfer[0];
    }

    /**
     * Gets the data transfer.
     *
     * @param id
     *            the id
     *
     * @return the data transfer
     */
    public DataTransfer getDataTransfer(final long id) {
        final var transfer = getDataTransferFromCache(id);
        if (transfer == null) {
            return getDataBase().getDataTransferObject(id);
        }
        return transfer;
    }

    /**
     * Gets the data transfer.
     *
     * @param transfer
     *            the transfer
     *
     * @return the data transfer
     */
    public DataTransfer getDataTransfer(final DataTransfer transfer) {
        final var result = getDataTransferFromCache(transfer.getId());
        return result != null ? result : transfer;
    }

    /**
     * Sends the ecpds message.
     *
     * @param transfer
     *            the transfer
     */
    public void sendECpdsMessage(final DataTransfer transfer) {
        if (sendMailNotificationsForTransfers) {
            final var destination = transfer.getDestination();
            final var mailto = destination.getUserMail();
            if (isNotEmpty(mailto)) {
                final var comment = transfer.getComment();
                final var file = transfer.getDataFile();
                final var ecuser = destination.getECUser();
                sendECpdsMessage(mailto,
                        "request: " + file.getId() + " " + transfer.getStatusCode() + " (" + destination.getName()
                                + ")",
                        "Message concerning ECpds request: " + file.getId() + "\nRequest status: "
                                + transfer.getStatusCode() + (isNotEmpty(comment) ? "\nComment: " + comment : "")
                                + "\nRequest owner: " + ecuser.getName() + "\nTarget destination: "
                                + destination.getName() + "\nOriginal file: " + file.getOriginal() + "\nFile size: "
                                + file.getSize() + "\nTarget file: " + transfer.getTarget() + "\nMail sent at: "
                                + Format.formatCurrentTime());
            } else {
                _log.warn("Invalid address for DataTransfer {} (mail not sent): to='{}'", transfer.getId(), mailto);
            }
        }
    }

    /**
     * Sends the ecpds message.
     *
     * @param to
     *            the to
     * @param cc
     *            the cc
     * @param subject
     *            the subject
     * @param content
     *            the content
     * @param attachmentName
     *            the attachment name
     * @param attachmentContent
     *            the attachment content
     */
    public void sendECpdsMessage(final String to, final String cc, final String subject, final String content,
            final String attachmentName, final String attachmentContent) {
        if (theMailRepository != null) {
            theMailRepository.sendMail(null, to, cc, "[" + mailSubjectTag + "] " + subject, content, attachmentName,
                    attachmentContent);
        } else {
            _log.warn("Mail not sent: to={}, cc={}, subject={}, attachment={}\n{} (email service disabled)", to, cc,
                    subject, attachmentName, content);
        }
    }

    /**
     * Queues a notification with optional CC and BCC recipients through the Master mail service.
     *
     * @param to
     *            the recipient(s)
     * @param cc
     *            the CC recipient(s)
     * @param bcc
     *            the BCC recipient(s)
     * @param subject
     *            the subject
     * @param content
     *            the message content
     */
    public void sendECpdsNotificationEmail(final String from, final String to, final String cc, final String bcc,
            final String subject, final String content) {
        if (theMailRepository == null) {
            throw new IllegalStateException("Mail service is disabled");
        }
        theMailRepository.sendMail(from, to, cc, bcc, "[" + mailSubjectTag + "] " + subject, content, null, null);
    }

    /**
     * Sends the ecpds message.
     *
     * @param to
     *            the to
     * @param subject
     *            the subject
     * @param content
     *            the content
     */
    public void sendECpdsMessage(final String to, final String subject, final String content) {
        sendECpdsMessage(to, null, subject, content, null, null);
    }

    @Override
    public String selfRegisterUser(final String id, final String name, final String email, final String iso)
            throws DataBaseException, RemoteException {
        return databaseAccess.selfRegisterUser(id, name, email, iso);
    }

    @Override
    public String verifyRegistrationToken(final String token, final boolean autoApprove)
            throws DataBaseException, RemoteException {
        return databaseAccess.verifyRegistrationToken(token, autoApprove);
    }

    @Override
    public boolean isSubscriberActive(final long psbId) throws RemoteException {
        try {
            final var sub = getECpdsBase().getPortalSubscriberById(psbId);
            return sub != null && sub.getPsbActive();
        } catch (final Throwable t) {
            throw Format.getRemoteException("MasterServer=" + getRoot(), t);
        }
    }

    @Override
    public long findSubscriberIdByPassword(final String inuId, final String password) throws RemoteException {
        try {
            final var sub = getECpdsBase().findActiveSubscriberByPassword(inuId, password);
            return sub != null && sub.getPsbId() != null ? sub.getPsbId() : -1L;
        } catch (final Throwable t) {
            throw Format.getRemoteException("MasterServer=" + getRoot(), t);
        }
    }

    @Override
    public String getPortalSubscriberEmail(final long psbId) throws RemoteException {
        try {
            final var sub = getECpdsBase().getPortalSubscriberById(psbId);
            final var email = sub != null ? sub.getPsbEmail() : null;
            return email != null ? email : "";
        } catch (final Throwable t) {
            throw Format.getRemoteException("MasterServer=" + getRoot(), t);
        }
    }

    @Override
    public void sendNotificationEmail(final String to, final String subject, final String body) throws RemoteException {
        sendECpdsMessage(to, null, subject, body, null, null);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void invalidatePortalSessionsForUser(final String user) throws RemoteException {
        for (final var server : getECpdsBase().getTransferServerArray()) {
            final var mover = getDataMoverInterface(server.getName());
            if (mover != null) {
                try {
                    final var count = mover.invalidatePortalSessionsForUser(user);
                    if (count > 0) {
                        _log.info("Invalidated {} portal session(s) for user {} on mover {}", count, user,
                                server.getName());
                    }
                } catch (final Exception e) {
                    _log.warn("Could not invalidate portal sessions on mover {}: {}", server.getName(), e.getMessage());
                }
            }
        }
    }

    /**
     * {@inheritDoc}
     *
     * Searches all active data movers (except the calling one) in parallel for the given portal session token. Returns
     * the first serialised entry found, or {@code null}.
     */
    @Override
    public String resolvePortalSessionAcrossMovers(final String token, final String excludeMoverName)
            throws RemoteException {
        final var servers = getECpdsBase().getTransferServerArray();
        // Use a CompletableFuture-based parallel scan so a slow/unresponsive mover does not block others.
        final var futures = new java.util.ArrayList<java.util.concurrent.CompletableFuture<String>>();
        for (final var server : servers) {
            if (excludeMoverName != null && excludeMoverName.equals(server.getName())) {
                continue;
            }
            final var mover = getDataMoverInterface(server.getName());
            if (mover == null) {
                continue;
            }
            futures.add(java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                try {
                    return mover.resolvePortalSession(token);
                } catch (final Exception e) {
                    _log.debug("resolvePortalSession on mover {} failed: {}", server.getName(), e.getMessage());
                    return null;
                }
            }));
        }
        for (final var future : futures) {
            try {
                final var result = future.get(5, java.util.concurrent.TimeUnit.SECONDS);
                if (result != null) {
                    return result;
                }
            } catch (final java.util.concurrent.TimeoutException e) {
                _log.debug("resolvePortalSessionAcrossMovers: timeout waiting for a mover response");
            } catch (final Exception e) {
                _log.debug("resolvePortalSessionAcrossMovers: future failed", e);
            }
        }
        return null;
    }

    /**
     * {@inheritDoc}
     *
     * Broadcast a portal session token invalidation to all connected data movers except the calling one. Each mover is
     * called in parallel (best-effort); failures are logged but do not propagate so a single unreachable mover does not
     * prevent the others from being notified.
     */
    @Override
    public void invalidatePortalSessionAcrossMovers(final String token, final String excludeMoverName)
            throws RemoteException {
        final var servers = getECpdsBase().getTransferServerArray();
        for (final var server : servers) {
            if (excludeMoverName != null && excludeMoverName.equals(server.getName())) {
                continue;
            }
            final var mover = getDataMoverInterface(server.getName());
            if (mover == null) {
                continue;
            }
            java.util.concurrent.CompletableFuture.runAsync(() -> {
                try {
                    mover.invalidatePortalSession(token);
                } catch (final Exception e) {
                    _log.debug("invalidatePortalSession on mover {} failed: {}", server.getName(), e.getMessage());
                }
            });
        }
    }

    /**
     * Checks if is available.
     *
     * @return the long
     */
    @Override
    public long isAvailable() {
        return System.currentTimeMillis();
    }

    /**
     * This method is called to interrupt the acquisition thread activity for the specified host.
     *
     * @param host
     *            the host
     *
     * @return the host
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public void interruptAquisitionFor(final Host host) throws DataBaseException {
        if (HostOption.ACQUISITION.equals(host.getType())) {
            final var hostName = host.getName();
            try (final var mutex = hostMutexProvider.getMutex(hostName)) {
                synchronized (mutex.lock()) {
                    try {
                        // If there is an acquisition thread running for this Host then let's kill it!
                        if (theAcquisitionScheduler != null) {
                            if (theAcquisitionScheduler.interruptAcquisitionFor(host)) {
                                _log.debug("Acquisition Thread interrupted for Host-{}", host.getName());
                            } else {
                                _log.debug("Acquisition Thread NOT interrupted for Host-{}", host.getName());
                            }
                        }
                        // Reset the host output so that the thread will be restarted as soon as
                        // possible!
                        _log.debug("Reset Host output for Host-{}", host.getName());
                        getDataBase().update(new HostOutput(host.getHostOutputId()));
                    } catch (final Throwable t) {
                        _log.warn("Interrupting Acquisition Host-{}", hostName, t);
                    }
                }
            }
        }
    }

    /**
     * This method is called from the Web monitoring.
     *
     * @param host
     *            the host
     *
     * @return the host
     *
     * @throws DataBaseException
     *             the data base exception
     */
    Host updateHost(final Host host) throws DataBaseException {
        final var hostName = host.getName();
        try (final var mutex = hostMutexProvider.getMutex(hostName)) {
            synchronized (mutex.lock()) {
                try {
                    // Update the data time-stamp for the updateData method!
                    final var setup = HOST_ECTRANS.getECtransSetup(host.getData());
                    setup.set(HOST_ECTRANS_LASTUPDATE, System.currentTimeMillis());
                    host.setData(setup.getData());
                    _log.debug("Data update requested for Host-{} (monitoring)", hostName);
                    getDataBase().update(host);
                } catch (final DataBaseException e) {
                    throw e;
                } catch (final Throwable t) {
                    _log.warn("Updating Host-{}", hostName, t);
                    return host;
                }
                try {
                    // Deal with the Acquisition only after the update has succeeded.
                    interruptAquisitionFor(host);
                    if (theTransferScheduler != null) {
                        // The configuration might have been changed by the user, so
                        // the update must be propagated to the transfer scheduler!
                        theTransferScheduler.updateHost(host);
                    }
                    // The location might have changed? Force re-resolution so that saving a host
                    // with automaticLocation=true always overwrites any manual coordinates with the
                    // GeoIP-authoritative values (including any forced entries from [GeoIP] config).
                    updateLocation(host, true);
                } catch (final Throwable t) {
                    _log.warn("Updating Host-{}", hostName, t);
                }
            }
        }
        return host;
    }

    /**
     * This method is only updating the statistics for the Host. This is called once a file has been uploaded either
     * from the history repository or the host check scheduler.
     *
     * @param host
     *            the host
     * @param connections
     *            the connections
     * @param sent
     *            the sent
     * @param duration
     *            the duration
     * @param valid
     *            the valid
     * @param checkTime
     *            the check time
     *
     * @throws DataBaseException
     *             the data base exception
     */
    void _updateHostStats(final Host host, final int connections, final long sent, final long duration,
            final boolean valid, final Timestamp checkTime) throws DataBaseException {
        final var hostStats = host.getHostStats();
        final var hostStatsId = hostStats.getId();
        try (final var mutex = hostStatsMutexProvider.getMutex(hostStatsId)) {
            synchronized (mutex.lock()) {
                try {
                    hostStats.setConnections(hostStats.getConnections() + connections);
                    hostStats.setSent(hostStats.getSent() + sent);
                    hostStats.setDuration(hostStats.getDuration() + duration);
                    hostStats.setValid(valid);
                    hostStats.setCheckTime(checkTime);
                    getDataBase().update(hostStats);
                } catch (final Throwable e) {
                    _log.warn("Updating HostStats-" + hostStatsId, e);
                }
            }
        }
    }

    /**
     * This method is only updating the output for the Host. This is called from the acquisition scheduler.
     *
     * @param host
     *            the host
     * @param output
     *            the output
     */
    void _updateHostOutput(final Host host, final String output) {
        final var hostId = host.getName();
        try (final var mutex = hostOutputMutexProvider.getMutex(hostId)) {
            synchronized (mutex.lock()) {
                try {
                    final var hostOutput = new HostOutput(host.getHostOutputId());
                    hostOutput.setOutput(output);
                    hostOutput.setAcquisitionTime(new Timestamp(System.currentTimeMillis()));
                    getDataBase().update(hostOutput);
                } catch (final Throwable t) {
                    _log.warn("Updating output for Host-" + hostId, t);
                }
            }
        }
    }

    /**
     * Update data.
     *
     * This method is used from the MoverProvider on the MoverServer (updateMSUser) to update the Host. The method will
     * make sure the Host was not updated by a newer version. If a newer version exists then this update will not be
     * done. The only field updated in this method is the DATA.
     *
     * @param host
     *            the host
     *
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public void updateData(final Host host) throws RemoteException {
        try {
            updateData(host.getName(), host.getData());
        } catch (final Throwable t) {
            throw Format.getRemoteException("MasterServer=" + getRoot(), t);
        }
    }

    /**
     * Update data.
     *
     * This method is used from the MoverProvider on the MoverServer (updateMSUser) to update the Host. The method will
     * make sure the Host was not updated by a newer version. If a newer version exists then this update will not be
     * done. The only field updated in this method is the DATA.
     *
     * @param hostId
     *            the host id
     * @param data
     *            the data
     *
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public void updateData(final String hostId, final String data) throws RemoteException {
        final var base = getDataBase();
        try (final var mutex = hostMutexProvider.getMutex(hostId)) {
            synchronized (mutex.lock()) {
                try {
                    final var initialHost = base.getHost(hostId);
                    final var initialData = initialHost.getData();
                    // Check if the Host was updated since the host object was initially retrieved
                    // from the database!
                    if (Objects.equals(HOST_ECTRANS.getECtransSetup(initialData).getLong(HOST_ECTRANS_LASTUPDATE),
                            HOST_ECTRANS.getECtransSetup(data).getLong(HOST_ECTRANS_LASTUPDATE))) {
                        // The timestamp is the same so we can safely update the data!
                        initialHost.setData(data);
                        _log.debug("Data update requested for Host-" + hostId);
                        base.update(initialHost);
                    } else {
                        _log.debug("Out of sync for data update request on Host-" + hostId);
                    }
                } catch (final Throwable t) {
                    _log.warn("Updating data for Host-" + hostId, t);
                }
            }
        } catch (final Throwable t) {
            throw Format.getRemoteException("MasterServer=" + getRoot(), t);
        }
    }

    /**
     * Update location.
     *
     * This method is used from the MoverProvider on the MoverServer (getMSUser) to update the Host location. This is
     * triggered when the MoverServer has detected a change in the IP address. It is also called from the Web monitoring
     * and JMX interface.
     *
     * @param host
     *            the host
     */
    @Override
    public void updateLocation(final Host host) {
        updateLocation(host, false);
    }

    /**
     * Update location.
     *
     * @param host
     *            the host
     * @param force
     *            when {@code true}, re-resolve GeoIP even if the IP address has not changed since the last update (e.g.
     *            to pick up a newly forced location from the {@code [GeoIP]} config section)
     */
    private void updateLocation(final Host host, final boolean force) {
        final var hostLocation = host.getHostLocation();
        if (hostLocation == null) {
            _log.debug("No HostLocation record for Host-{}, skipping location update", host.getName());
            return;
        }
        final var hostId = host.getName();
        try (final var mutex = hostLocationMutexProvider.getMutex(hostId)) {
            synchronized (mutex.lock()) {
                try {
                    // A Proxy-type Host fronts a Continental Data Mover, typically reachable only by a short,
                    // non-FQDN root identifier (see proxy.root/ECtransOptions#HOST_PROXY_ROOT) that plain DNS/GeoIP
                    // can never place - so automatic (DNS/GeoIP-based) location discovery never applies to it,
                    // regardless of its own automaticLocation setting, which is only meaningful for an ordinary,
                    // directly-addressable Host. Without this, automaticLocation=true (the default for a newly
                    // created Host) silently discards any manually-entered coordinates on every save/restart: the
                    // DNS lookup below throws UnknownHostException, which is caught and merely logged, so nothing
                    // is ever persisted - see ManagementImpl#_resolveProxyHostLocation's own javadoc for why a
                    // manual override exists specifically for this case.
                    final var isProxyHost = HostOption.PROXY.equals(host.getType());
                    // Is it configured for automatic location discovery?
                    if (host.getAutomaticLocation() && !isProxyHost) {
                        // Update geolocation. If the IP is not defined then use the hostName to find
                        // the IP.
                        final var dnsName = host.getHost();
                        var hostIp = hostLocation.getIp();
                        try {
                            final var latestHostIp = InetAddress.getByName(dnsName).getHostAddress();
                            final var ipChanged = isEmpty(hostIp) || !hostIp.equals(latestHostIp);
                            if (ipChanged) {
                                hostIp = latestHostIp;
                                // No IP address defined, or IP updated!
                                hostLocation.setIp(hostIp);
                            }
                            // Resolve GeoIP when the IP has changed or a forced refresh is requested.
                            if ((force || ipChanged) && !"127.0.0.1".equals(hostIp) && !"::1".equals(hostIp)) {
                                final var start = System.currentTimeMillis();
                                final var geo = DataBaseImpl.resolveGeoIp(hostIp);
                                final var latitude = geo.latitude();
                                final var longitude = geo.longitude();
                                if (latitude == null || longitude == null) {
                                    _log.warn("Could not get geolocation for Host-{}: {}", hostId, hostIp);
                                } else {
                                    if (_log.isDebugEnabled()) {
                                        _log.debug(
                                                "New location found for Host-{} ({}): latitude={}, longitude={} ({})",
                                                hostId, hostIp, latitude, longitude,
                                                Format.formatDuration(System.currentTimeMillis() - start));
                                    }
                                    hostLocation.setLatitude(latitude);
                                    hostLocation.setLongitude(longitude);
                                    getDataBase().update(hostLocation);
                                    // Keep the GeoIP cache in sync so getHost()/getHostsForMap()
                                    // immediately see the new description without waiting for TTL expiry.
                                    DataBaseImpl.updateGeoIpCache(hostIp, geo);
                                }
                            }
                        } catch (final java.net.UnknownHostException e) {
                            // DNS resolution failed (no reverse DNS or unreachable) — not unexpected,
                            // log at DEBUG to avoid noisy WARN on every location refresh cycle.
                            _log.debug("Could not resolve hostname for Host-{} ({}): no DNS record", hostId, dnsName);
                        } catch (final Throwable t) {
                            _log.warn("Could not get geolocation for Host-{}: {}", hostId, hostIp, t);
                        }
                    } else {
                        // Automatic location discovery disabled (or not applicable to this Host type) - persist
                        // whatever is currently set, i.e. an administrator's manually-entered coordinates.
                        try {
                            getDataBase().update(hostLocation);
                        } catch (final Throwable t) {
                            _log.warn("Updating location for Host-{}", hostId, t);
                        }
                    }
                } catch (final Throwable t) {
                    _log.warn("Updating location for Host-{}", hostId, t);
                }
            }
        }
    }

    /**
     * This method is updating the locations for every Host in the database (called from the JMX interface and at
     * startup). It always forces a GeoIP re-resolution regardless of whether the IP has changed, so that any forced
     * locations added to the {@code [GeoIP]} config section are picked up immediately.
     *
     * @return the number of hosts processed
     */
    public int updateHostLocations() {
        var update = 0;
        for (final Host host : getDataBase().getHostArray()) {
            updateLocation(host, true);
            update++;
        }
        return update;
    }

    @Override
    public Remote getExtensionService(final String service, final String target) throws RemoteException {
        try {
            return remoteServices.open(service, target);
        } catch (IOException | RuntimeException e) {
            throw new RemoteException("Remote extension service is unavailable");
        }
    }

    /**
     * Gets the ecauth token.
     *
     * @param user
     *            the user
     *
     * @return the ecauth token
     *
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public ECauthToken getECauthToken(final String user) throws RemoteException {
        try {
            return ECauthTokenGenerator.getInstance().getECauthToken(user);
        } catch (final Throwable t) {
            throw Format.getRemoteException("MasterServer=" + getRoot(), t);
        }
    }

    /**
     * Gets the e tag.
     *
     * @param dataTransferId
     *            the data transfer id
     *
     * @return the e tag
     *
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public String getETag(final long dataTransferId) throws RemoteException {
        try {
            return TransferManagement.getETag(getDataTransfer(dataTransferId).getDataFile());
        } catch (final Throwable t) {
            throw Format.getRemoteException("MasterServer=" + getRoot(), t);
        }
    }

    /**
     * Gets the ecpds session.
     *
     * @param user
     *            the user
     * @param password
     *            the password
     * @param root
     *            the root
     * @param host
     *            the host
     * @param agent
     *            the agent
     * @param comment
     *            the comment
     *
     * @return the ecpds session
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    ECpdsSession getECpdsSession(final String user, final String password, final String root, final String host,
            final String agent, final String comment) throws MasterException, DataBaseException, RemoteException {
        checkLoginOrigin(user, root);
        return createWebSession(getWebUser(user, password, root), root, host, agent, comment);
    }

    private void checkLoginOrigin(final String user, final String root) throws MasterException {
        final var restricted = Cnf.stringListAt("Restricted", user);
        if (restricted.length > 0) {
            var allowed = false;
            final var dns = Format.getHostName(root);
            for (var i = 0; !allowed && i < restricted.length; i++) {
                allowed = dns.matches(restricted[i]);
            }
            if (!allowed) {
                _log.warn("User " + user + " not allowed to connect from " + dns);
                throw new MasterException("User " + user + " not allowed to connect from " + dns);
            }
        }
    }

    private ECpdsSession createWebSession(final WebUser webUser, final String root, final String host,
            final String agent, final String comment) throws DataBaseException {
        final var base = getDataBase();
        final var ecuser = base.getECUser(webUser.getId());
        final var activity = Cnf.at("Server", "anonymousUser", "anonymous").equals(webUser.getId()) ? null
                : newActivity(ecuser, "MonitorPlugin", host, agent, "login", comment, false);
        webUser.setLastLogin(new Timestamp(System.currentTimeMillis()));
        webUser.setLastLoginHost(host);
        base.update(webUser);
        final var token = activity != null ? rotationMonitorSessions.issue(webUser.getId(), root) : null;
        return new ECpdsSession(webUser.withoutCredentials(), root, activity, token);
    }

    private boolean rotationMonitorEnabled() {
        return Cnf.at("HostPasswordRotation", "monitorEnabled", true) && hasPasswordRotationTransport();
    }

    ecmwf.common.database.HostPasswordApprovalStore.View getHostPasswordApproval(final ECpdsSession session,
            final String origin, final String destination, final long host) throws MasterException {
        if (!rotationMonitorEnabled()) {
            _log.warn("Host password approval unavailable: Monitor rotation or callback transport is disabled");
            throw new MasterException("Host approval is unavailable");
        }
        try {
            final var user = rotationMonitorSessions.verify(session, origin);
            checkLoginOrigin(user, origin);
            return approvalAvailability(getECpdsBase().getHostPasswordApprovalStore().read(user, destination, host),
                    Cnf.at("HostPasswordRotation", "selfServiceApprovalEnabled", true));
        } catch (final IOException | MasterException | RuntimeException failure) {
            _log.warn("Host password approval unavailable: Host={}, failure={}; check Host eligibility and grants",
                    host, failure.getClass().getSimpleName());
            throw new MasterException("Host approval was denied or could not be read");
        }
    }

    ecmwf.common.database.HostPasswordApprovalStore.View approveHostPasswordEndpoint(final ECpdsSession session,
            final String origin, final String destination, final long host, final String snapshot,
            final String fingerprint, final String directory) throws MasterException {
        if (!rotationMonitorEnabled() || !Cnf.at("HostPasswordRotation", "selfServiceApprovalEnabled", true)) {
            throw new MasterException("Host approval is unavailable");
        }
        try {
            final var user = rotationMonitorSessions.verify(session, origin);
            checkLoginOrigin(user, origin);
            final var approved = getECpdsBase().getHostPasswordApprovalStore().approve(user, destination, host,
                    snapshot, fingerprint, directory);
            _log.info("Host endpoint approval updated: Host={}, account={}", host, user);
            return approvalAvailability(approved, true);
        } catch (final IOException | MasterException | RuntimeException _) {
            throw new MasterException("Host approval was denied or could not be updated");
        }
    }

    private static ecmwf.common.database.HostPasswordApprovalStore.View approvalAvailability(
            final ecmwf.common.database.HostPasswordApprovalStore.View view, final boolean available) {
        return new ecmwf.common.database.HostPasswordApprovalStore.View(view.address(), view.port(), view.login(),
                view.moduleClass(), view.fingerprint(), view.directory(), view.snapshot(), available);
    }

    String[] getOwnHostPasswordGrants(final ECpdsSession session, final String origin) throws MasterException {
        if (!rotationMonitorEnabled())
            throw new MasterException("Host password rotation is unavailable");
        try {
            final var user = rotationMonitorSessions.verify(session, origin);
            checkLoginOrigin(user, origin);
            return getECpdsBase().getHostPasswordGrantStore().forSelf(user);
        } catch (final IOException | MasterException | RuntimeException failure) {
            _log.warn("Unable to read current user's rotation grants: {}", failure.getClass().getSimpleName());
            throw new MasterException("Host password grants are unavailable");
        }
    }

    String[] manageHostPasswordGrants(final ECpdsSession session, final String origin, final String user,
            final String destination, final ecmwf.common.database.HostPasswordGrantStore.Operation operation)
            throws MasterException {
        if (!hasPasswordRotationTransport()) {
            _log.warn("Grant management unavailable: an approved rotation callback transport is required");
            throw new MasterException("Grant management requires a configured rotation callback transport");
        }
        final String actor;
        try {
            actor = rotationMonitorSessions.verify(session, origin);
        } catch (final MasterException e) {
            _log.warn("Grant management unavailable: a fresh authenticated Monitor session is required");
            throw e;
        }
        try {
            checkLoginOrigin(actor, origin);
            final var result = getECpdsBase().getHostPasswordGrantStore().forMonitor(actor, user, destination,
                    operation);
            if (operation != ecmwf.common.database.HostPasswordGrantStore.Operation.LIST
                    && operation != ecmwf.common.database.HostPasswordGrantStore.Operation.AVAILABLE)
                _log.info("Host password rotation grant {}: actor={}, user={}, destination={}", operation, actor, user,
                        destination);
            return result;
        } catch (final Exception e) {
            logHostPasswordGrantFailure(e);
            throw new MasterException("Host password grant operation failed");
        }
    }

    private static void logHostPasswordGrantFailure(final Exception exception) {
        Throwable cause = exception;
        for (int depth = 0; cause != null && !(cause instanceof java.sql.SQLException) && depth < 16; depth++) {
            cause = cause.getCause();
        }
        if (cause instanceof final java.sql.SQLException sql) {
            if ("ECP02".equals(sql.getSQLState())) {
                _log.warn("Host password grant rejected: destination has no eligible dedicated SFTP Host");
            } else if ("42S02".equals(sql.getSQLState()) || "ECP01".equals(sql.getSQLState())
                    || sql.getErrorCode() == 1146 || sql.getErrorCode() == 1305) {
                _log.warn("Host password grant operation failed: database schema missing or incomplete "
                        + "(SQLState {}, code {})", sql.getSQLState(), sql.getErrorCode());
            } else {
                _log.warn("Host password grant operation failed: database error (SQLState {}, code {}): {}",
                        sql.getSQLState(), sql.getErrorCode(), sql.getMessage());
            }
        } else {
            _log.warn("Host password grant operation failed: {}: {}", exception.getClass().getSimpleName(),
                    exception.getMessage());
        }
    }

    HostPasswordActivation activateHostPassword(final ECpdsSession session, final String origin,
            final String destination, final long host, final HostPasswordActivation.Request request)
            throws MasterException {
        if (!rotationMonitorEnabled() || hostPasswordStaging == null
                || !Cnf.at("HostPasswordRotation", "activationEnabled", true)
                || !Cnf.at("HostPasswordRotation", "retirementEnabled", true)
                || !Cnf.at("HostPasswordRotation", "deliveryEnabled", true)) {
            throw new MasterException("Password activation is disabled");
        }
        final var user = rotationMonitorSessions.verify(session, origin);
        try {
            checkLoginOrigin(user, origin);
            if (destination == null || destination.isBlank() || destination.length() > 32
                    || destination.indexOf('/') >= 0 || host <= 0 || request == null || request.reference() == null
                    || request.state() != null && !request.state().matches("[A-Za-z0-9_-]{43,128}")
                    || request.code() != null && request.code().length() > 8192
                    || request.localPassword() != null && request.localPassword().length() > 4096) {
                throw new IllegalArgumentException();
            }
            final var approval = Cnf.at("HostPasswordRotation", "selfServiceApprovalEnabled", true) ? getECpdsBase()
                    .getHostPasswordApprovalStore().currentForRotation(user, destination, host).orElse(null) : null;
            final var endpoint = approval == null ? HostPasswordStaging.approvedEndpoint(host) : approval.endpoint();
            final var access = new ecmwf.common.database.HostPasswordRotationStore.Access(host, destination, user,
                    endpoint.host(), endpoint.port(), endpoint.login());
            final var journal = getDataBase(ECpdsBase.class).getHostPasswordRotationStore();
            final var snapshot = journal.activationSnapshot(access, request.reference(), endpoint.fingerprint());
            final var activation = new RotationActivation(user, host, destination, request.reference(),
                    endpoint.fingerprint(), snapshot.fingerprint());
            if (request.state() == null) {
                if (request.code() != null || request.localPassword() != null) {
                    throw new IllegalArgumentException();
                }
                final var challenge = beginRotationReauthentication(session.rotationToken(), origin, activation);
                final var account = getDataBase().getWebUserObject(user);
                return new HostPasswordActivation(challenge.state(), challenge.authorizationUri(),
                        account != null && account.hasPassword(), false);
            }
            verifyRotationReauthentication(request.state(), session.rotationToken(), origin, request.code(), activation,
                    request.localPassword());
            // Confirm the immutable secret still exists; do not promote an unconfirmed reference.
            hostPasswordStaging.vault().read(request.reference());
            getTransferScheduler().withStoppedDestination(destination, () -> {
                if (approval == null) {
                    journal.activateTested(access, request.reference(), endpoint.fingerprint(), snapshot.fingerprint());
                } else {
                    journal.activateTested(access, request.reference(), approval, snapshot.fingerprint());
                }
            });
            _log.info("Host password activation completed: Host={}, account={}, reference={}", host, user,
                    request.reference());
            return new HostPasswordActivation(null, null, false, true);
        } catch (final IOException | MasterException | RuntimeException _) {
            throw new MasterException("Password activation was denied or could not be confirmed; refresh its status");
        }
    }

    HostPasswordRotationStatus pendingHostPassword(final ECpdsSession session, final String origin,
            final String destination, final long host, final HostPasswordRotationStatus.Operation operation,
            final java.util.UUID reference, final String password, final long retirementGraceSeconds)
            throws MasterException {
        if (!rotationMonitorEnabled() || hostPasswordStaging == null) {
            _log.warn(
                    "Pending Host password unavailable: Monitor rotation, callback transport, or secret store is disabled");
            throw new MasterException("Pending password workflow is disabled");
        }
        final var user = rotationMonitorSessions.verify(session, origin);
        try {
            checkLoginOrigin(user, origin);
            if (destination == null || destination.isBlank() || destination.length() > 32
                    || destination.indexOf('/') >= 0 || host <= 0 || operation == null
                    || (operation == HostPasswordRotationStatus.Operation.STAGE) != (password != null)
                    || (operation != HostPasswordRotationStatus.Operation.STATUS
                            && operation != HostPasswordRotationStatus.Operation.STAGE) != (reference != null)) {
                throw new IllegalArgumentException();
            }
            final var approval = Cnf.at("HostPasswordRotation", "selfServiceApprovalEnabled", true) ? getECpdsBase()
                    .getHostPasswordApprovalStore().currentForRotation(user, destination, host).orElse(null) : null;
            if (approval == null && Cnf.at("PasswordProbeHosts", Long.toString(host), "").isBlank()) {
                _log.warn("Pending Host password unavailable: Host={} has no approved endpoint", host);
                throw new IOException("Host endpoint approval required");
            }
            final var endpoint = approval == null ? HostPasswordStaging.approvedEndpoint(host) : approval.endpoint();
            final var access = new ecmwf.common.database.HostPasswordRotationStore.Access(host, destination, user,
                    endpoint.host(), endpoint.port(), endpoint.login());
            ecmwf.common.ectrans.CredentialProbe.Result result = null;
            java.util.UUID expectedReference = null;
            switch (operation) {
            case STATUS -> {
            }
            case STAGE -> expectedReference = hostPasswordStaging.stage(access, password, retirementGraceSeconds);
            case DISCARD -> hostPasswordStaging.discard(access, reference);
            case RECONCILE -> hostPasswordStaging.reconcile(access, reference);
            case PROBE -> {
                final var route = HostPasswordProbeDispatch.route(host, destination, getECpdsBase());
                result = hostPasswordStaging.probe(access, reference, endpoint, approval,
                        getDataMoverInterface(route.mover()), route.recipient(), route.proxy());
                expectedReference = reference;
            }
            }
            final var status = hostPasswordStaging.status(access, expectedReference, result);
            if (operation != HostPasswordRotationStatus.Operation.STATUS) {
                _log.info("Pending password operation completed: operation={}, Host={}, account={}", operation, host,
                        user);
            }
            return status;
        } catch (final IOException | MasterException | RuntimeException failure) {
            _log.warn("Pending Host password operation failed: Host={}, operation={}, failure={}", host, operation,
                    failure.getClass().getSimpleName());
            throw new MasterException("Pending password operation was denied or could not be completed");
        }
    }

    String getInteractiveLoginName() {
        return identityExtensions.interactive().displayName();
    }

    boolean hasAuthenticationProvider() {
        return identityExtensions.hasAuthenticationProvider();
    }

    ecmwf.ecpds.extension.InteractiveLogins.Challenge beginInteractiveLogin(final String binding, final String origin)
            throws MasterException {
        try {
            return identityExtensions.interactive().begin(binding, origin);
        } catch (IOException | RuntimeException e) {
            throw new MasterException("Cannot start interactive login");
        }
    }

    ECpdsSession completeInteractiveLogin(final String state, final String binding, final String code,
            final String origin, final String host, final String agent) throws MasterException, DataBaseException {
        final String user;
        try {
            user = identityExtensions.interactive().complete(state, binding, origin, code);
        } catch (IOException | RuntimeException e) {
            _log.warn("Interactive login validation failed");
            throw new MasterException("Interactive login failed");
        }
        checkLoginOrigin(user, origin);
        final var webUser = getDataBase().getWebUserObject(user);
        if (getDataBase().getECUserObject(user) == null || webUser == null || !webUser.getActive()
                || Cnf.at("Server", "anonymousUser", "anonymous").equals(user)) {
            throw new MasterException("Interactive login requires an existing active local account");
        }
        return createWebSession(webUser, origin, host, agent, "Interactive login");
    }

    Challenge beginRotationReauthentication(final String binding, final String origin,
            final RotationActivation activation) throws MasterException {
        try {
            checkLoginOrigin(activation.user(), origin);
            return identityExtensions.interactive().beginRotation(binding, origin, activation,
                    RotationPolicy.valueOf(rotationReauthentication));
        } catch (final IOException | MasterException | RuntimeException _) {
            throw new MasterException("Cannot start rotation reauthentication");
        }
    }

    public DataTransfer putPinnedPasswordIfActive(final String moverName, final MoverInterface mover,
            final Host[] sources, final DataTransfer transfer) throws IOException, DataBaseException {
        return HostPasswordDeliveryDispatch.putIfActive(getDataBase(ECpdsBase.class), moverName, mover, sources,
                transfer, hostPasswordStaging == null ? null : hostPasswordStaging.vault());
    }

    public static final class PinnedPasswordDispatchUnconfirmed extends RuntimeException {
        PinnedPasswordDispatchUnconfirmed() {
            super("Rotated password dispatch could not be confirmed; reconcile before retrying");
        }
    }

    void verifyRotationReauthentication(final String state, final String binding, final String origin,
            final String code, final RotationActivation activation, final String localPassword) throws MasterException {
        try {
            final var policy = RotationPolicy.valueOf(rotationReauthentication);
            identityExtensions.interactive().completeRotation(state, binding, origin, code, activation, policy);
            final var user = activation.user();
            checkLoginOrigin(user, origin);
            final var base = getDataBase();
            final var webUser = base.getWebUserObject(user);
            if (base.getECUserObject(user) == null || webUser == null || !webUser.getActive()
                    || Cnf.at("Server", "anonymousUser", "anonymous").equals(user)
                    || !meetsRotationLocalPasswordRequirement(webUser.passwordHash(), webUser.legacyPassword(),
                            localPassword, origin, allowedPasswordOn, policy)) {
                throw new IOException("Rotation account or local password verification failed");
            }
        } catch (final IOException | MasterException | RuntimeException _) {
            throw new MasterException("Rotation reauthentication failed");
        }
    }

    static boolean meetsRotationLocalPasswordRequirement(final String stored, final String submitted,
            final String origin, final String allowedPasswordOn, final RotationPolicy policy) {
        return meetsRotationLocalPasswordRequirement(null, stored, submitted, origin, allowedPasswordOn, policy);
    }

    private static boolean meetsRotationLocalPasswordRequirement(final String hash, final String legacy,
            final String submitted, final String origin, final String allowedPasswordOn, final RotationPolicy policy) {
        if (origin == null || origin.isBlank()) {
            return false;
        }
        if (hash == null && !LocalPassword.isSet(legacy)) {
            return policy == RotationPolicy.FRESH_MFA;
        }
        return origin.matches(allowedPasswordOn) && LocalPassword.matches(hash, legacy, submitted);
    }

    /**
     * Write a Serial DataBaseObject to the disk!.
     *
     * @param object
     *            the object
     * @param file
     *            the file
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private static void _writeObject(final DataBaseObject object, final File file) throws IOException {
        final var fos = new FileOutputStream(file);
        final var oos = new ObjectOutputStream(fos);
        oos.writeObject(object);
        oos.close();
    }

    /**
     * Read a Serial DataBaseObject from the disk!.
     *
     * @param file
     *            the file
     *
     * @return the object
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     * @throws ClassNotFoundException
     *             the class not found exception
     */
    private static Object _readObject(final File file) throws IOException, ClassNotFoundException {
        final var fis = new FileInputStream(file);
        final var ois = new ObjectInputStream(fis);
        final var object = (DataBaseObject) ois.readObject();
        ois.close();
        return object;
    }

    /**
     * Import Destinations, Hosts and ECUsers, and Transfer Methods and ECtrans Modules from the disk!.
     *
     * @param dir
     *            the dir
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private void _importDestinationsAndHosts(final String dir) throws IOException {
        final var destinations = new HashMap<String, ArrayList<Association>>();
        final var base = getDataBase();
        try (final var paths = Files.walk(Paths.get(dir))) {
            paths.forEach(path -> {
                if (!Files.isDirectory(path)) {
                    final var fileName = path.toFile().getName();
                    if (fileName.matches("(.*)_Association_\\d+")) { // The Associations includes all the Objects
                        try {
                            final var association = (Association) _readObject(path.toFile());
                            final var destinationName = association.getDestinationName();
                            if (base.getDestinationObject(destinationName) == null) {
                                var associations = destinations.get(destinationName);
                                if (associations == null) {
                                    destinations.put(destinationName, associations = new ArrayList<>());
                                }
                                associations.add(association);
                            }
                        } catch (ClassNotFoundException | IOException e) {
                            _log.warn("Processing association: {}", fileName, e);
                        }
                    }
                }
            });
        }
        // Now let's go through the list and import the Destinations!
        for (final ArrayList<Association> associations : destinations.values()) {
            importDestination(associations.get(0).getDestination(), associations.toArray(new Association[0]), false);
        }
    }

    /**
     * Export destinations, hosts, associations, ecusers, transfer methods, ectrans modules to the disk!.
     *
     * @param dir
     *            the dir
     * @param type
     *            the type
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private void _exportDestinationsAndHosts(final String dir, final Integer type) throws IOException {
        final var directory = new File(dir);
        final var base = getDataBase();
        final var associations = base.getAssociationArray();
        for (final Destination destination : base.getDestinationArray()) {
            if (type == null || type == -1 || type == destination.getType()) {
                // Dump Destination
                _log.debug("Dumping Destination: " + destination);
                _writeObject(destination, new File(directory, destination.getName() + "_Destination"));
                for (final Association association : associations) {
                    if (association.getDestinationName().equals(destination.getName())) {
                        final var host = association.getHost();
                        // Dump host
                        _log.debug("Dumping Host: " + host);
                        _writeObject(host, new File(directory, destination.getName() + "_Host_" + host.getName()));
                        // Dump association
                        _log.debug("Dumping Association: " + association);
                        _writeObject(association,
                                new File(directory, destination.getName() + "_Association_" + host.getName()));
                    }
                }
            }
        }
    }

    /**
     * Check if the specified Host is a shared Host? Meaning, used in more than one association. If the call is remote
     * and a shared Host is found then the name of the target Host is updated with the name of the local host.
     *
     * @param associationsList
     *            the associations list
     * @param host
     *            the host
     * @param remoteRequest
     *            the remote request
     *
     * @return true if is a shared host
     */
    private static boolean _isSharedHost(final Association[] associationsList, final Host host,
            final boolean remoteRequest) {
        final var nickName = host.getNickname();
        final var hostId = host.getName();
        var count = 0;
        for (final Association association : associationsList) {
            if (remoteRequest) {
                // This request comes from an external master server so we have
                // to check on the nick-name instead of the name which cannot be
                // synchronized!
                if (association.getHost().getNickname().equals(nickName)) {
                    host.setName(association.getHostName());
                    return true;
                }
            } else if (association.getHostName().equals(hostId) && ++count > 1) {
                return true;
            }
        }
        return false;
    }

    /**
     * Copy a Host within the same Destination.
     *
     * @param destinationName
     *            the destination name
     * @param hostName
     *            the host name
     *
     * @return the host
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public Host copyHost(final String destinationName, final String hostName, final String nickName)
            throws DataBaseException {
        final var base = getDataBase(ECpdsBase.class);
        // Look up any existing Association so we can copy its priority. If the source
        // host is not yet attached to this destination (e.g. duplicating a host that
        // was never part of this destination) the association won't exist — use 0.
        final var existingAssociation = base.getAssociationObject(destinationName, hostName);
        final var inheritedPriority = existingAssociation != null ? existingAssociation.getPriority() : 0;
        // Let's create the new Host!
        final var host = (Host) base.getHost(hostName).clone();
        host.setName(null);
        if (nickName != null && !nickName.isBlank()) {
            host.setNickname(nickName.strip());
        }
        // Remove the acquisition output and the timestamp from
        // the user editing!
        final var setup = HOST_ECTRANS.getECtransSetup(host.getData());
        setup.remove(HOST_ECTRANS_LASTUPDATE);
        host.setData(setup.getData());
        final List<DataBaseObject> toRemove = new ArrayList<>();
        try {
            // We have to create a host output for the host!
            final var hostOutput = new HostOutput();
            base.insert(hostOutput, true);
            toRemove.add(hostOutput);
            host.setHostOutputId(hostOutput.getId());
            host.setHostOutput(hostOutput);
            // And a host location!
            final var hostLocation = new HostLocation();
            base.insert(hostLocation, true);
            toRemove.add(hostLocation);
            host.setHostLocationId(hostLocation.getId());
            host.setHostLocation(hostLocation);
            // And a host stats!
            final var hostStats = new HostStats();
            base.insert(hostStats, true);
            toRemove.add(hostStats);
            host.setHostStatsId(hostStats.getId());
            host.setHostStats(hostStats);
            base.insert(host, true);
            toRemove.add(host);
            // And now the new Association!
            final var newAssociation = new Association(destinationName, host.getName());
            newAssociation.setPriority(inheritedPriority);
            base.insert(newAssociation, true);
            toRemove.add(newAssociation);
            return host;
        } catch (final DataBaseException e) {
            Collections.reverse(toRemove);
            base.remove(toRemove.toArray(new DataBaseObject[toRemove.size()]));
            throw e;
        }
    }

    /**
     * Clone a host without associating it to any destination. Used to duplicate Proxy hosts and any host directly from
     * its own page.
     *
     * @param hostName
     *            the name of the host to clone
     *
     * @return the new cloned host
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public Host cloneHost(final String hostName, final String nickName) throws DataBaseException {
        final var base = getDataBase(ECpdsBase.class);
        final var host = (Host) base.getHost(hostName).clone();
        host.setName(null);
        if (nickName != null && !nickName.isBlank()) {
            host.setNickname(nickName.strip());
        }
        // If TRG_NAME is stale (transfer group deleted), clear it to avoid FK constraint failure on INSERT.
        if (host.getTransferGroup() == null) {
            host.setTransferGroupName(null);
        }
        final var setup = HOST_ECTRANS.getECtransSetup(host.getData());
        setup.remove(HOST_ECTRANS_LASTUPDATE);
        host.setData(setup.getData());
        final List<DataBaseObject> toRemove = new ArrayList<>();
        try {
            final var hostOutput = new HostOutput();
            base.insert(hostOutput, true);
            toRemove.add(hostOutput);
            host.setHostOutputId(hostOutput.getId());
            host.setHostOutput(hostOutput);
            final var hostLocation = new HostLocation();
            base.insert(hostLocation, true);
            toRemove.add(hostLocation);
            host.setHostLocationId(hostLocation.getId());
            host.setHostLocation(hostLocation);
            final var hostStats = new HostStats();
            base.insert(hostStats, true);
            toRemove.add(hostStats);
            host.setHostStatsId(hostStats.getId());
            host.setHostStats(hostStats);
            base.insert(host, true);
            return host;
        } catch (final DataBaseException e) {
            Collections.reverse(toRemove);
            base.remove(toRemove.toArray(new DataBaseObject[toRemove.size()]));
            throw e;
        }
    }

    /**
     * Copy a destination.
     *
     * @param fromDestinationName
     *            the from destination name
     * @param toDestinationName
     *            the target destination name
     * @param comment
     *            the comment
     * @param copySharedHost
     *            the copy shared host
     *
     * @return the destination
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     */
    public Destination copyDestination(final String fromDestinationName, final String toDestinationName,
            final String comment, final boolean copySharedHost) throws MasterException, DataBaseException {
        final var base = getDataBase(ECpdsBase.class);
        // Does the source Destination exists?
        final var fromDestination = base.getDestinationObject(fromDestinationName);
        if (fromDestination == null) {
            throw new MasterException("Can't process further (original Destination not found)");
        }
        // We only select the associations which are linked with the source
        // Destination!
        final List<Association> associations = new ArrayList<>();
        for (final Association assoc : base.getAssociationArray()) {
            if (fromDestinationName.equals(assoc.getDestinationName())) {
                associations.add(assoc);
            }
        }
        // Now we forward it to the create method.
        return _createDestination(fromDestination, associations.toArray(new Association[associations.size()]),
                toDestinationName, comment, copySharedHost, false);
    }

    /**
     * Import destination.
     *
     * @param fromDestination
     *            the from destination
     * @param linkedAssociations
     *            the linked associations
     * @param copySharedHost
     *            the copy shared host
     *
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public void importDestination(final Destination fromDestination, final Association[] linkedAssociations,
            final boolean copySharedHost) throws RemoteException {
        try {
            // Let's create a new Destination with the same name, comment and hosts!
            _createDestination(fromDestination, linkedAssociations, fromDestination.getName(),
                    fromDestination.getComment(), copySharedHost, true);
        } catch (final Throwable t) {
            throw Format.getRemoteException("MasterServer=" + getRoot(), t);
        }
    }

    /**
     * Export destination.
     *
     * @param targetMaster
     *            the target master in the form host:<port>
     * @param fromDestination
     *            the from destination
     * @param toDestinationName
     *            the optional alternative name for the destination on the target master (empty or null to keep the
     *            source name)
     * @param copySharedHost
     *            the copy shared host
     *
     * @throws RemoteException
     *             the remote exception
     * @throws DataBaseException
     *             the data base exception
     * @throws MalformedURLException
     *             the malformed URL exception
     * @throws NotBoundException
     *             the not bound exception
     */
    public void exportDestination(final String targetMaster, final String fromDestination,
            final String toDestinationName, final boolean copySharedHost)
            throws RemoteException, DataBaseException, MalformedURLException, NotBoundException {
        final var base = getDataBase(ECpdsBase.class);
        final var destination = base.getDestination(fromDestination);
        // Apply optional alternative name before exporting
        if (toDestinationName != null && !toDestinationName.isBlank()) {
            destination.setName(toDestinationName);
        }
        // We only select the associations which are linked with the source
        // Destination!
        final List<Association> associations = new ArrayList<>();
        for (final Association assoc : base.getAssociationArray()) {
            if (fromDestination.equals(assoc.getDestinationName())) {
                associations.add(assoc);
            }
        }
        // RMI call to the remote importDestination of the target Master!
        final var master = (MasterInterface) Naming.lookup("//" + targetMaster + "/MasterServer");
        master.importDestination(destination, associations.toArray(new Association[associations.size()]),
                copySharedHost);
    }

    /**
     * Create a destination.
     *
     * @param fromDestination
     *            the from destination
     * @param linkedAssociations
     *            the linked associations list
     * @param toDestinationName
     *            the target destination name
     * @param comment
     *            the comment
     * @param copySharedHost
     *            the copy shared host
     * @param importRequest
     *            the remote request
     *
     * @return the destination
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     */
    private Destination _createDestination(final Destination fromDestination, final Association[] linkedAssociations,
            final String toDestinationName, final String comment, final boolean copySharedHost,
            final boolean importRequest) throws MasterException, DataBaseException {
        final var fromDestinationName = fromDestination.getName();
        _log.debug("Create Destination: {} -> {} (copySharedHost={})", fromDestinationName, toDestinationName,
                copySharedHost);
        if (getDestination(toDestinationName) != null) {
            throw new MasterException("Destination already exists: " + toDestinationName);
        }
        final var newDes = (Destination) fromDestination.clone();
        newDes.setName(toDestinationName);
        newDes.setComment(comment);
        newDes.setUserStatus(null);
        final var value = new SchedulerValue();
        value.setHasRequeued(false);
        value.setStartCount(0);
        final List<DataBaseObject> toRemove = new ArrayList<>();
        final var base = getDataBase(ECpdsBase.class);
        try {
            base.insert(value, true);
            toRemove.add(value);
            newDes.setSchedulerValueId(value.getId());
            newDes.setSchedulerValue(value);
            newDes.setStatusCode(StatusFactory.INIT);
            // Setting TransferGroup for Destination!
            var transferGroup = _getTransferGroup(base, newDes.getTransferGroupName());
            if (transferGroup != null) {
                newDes.setTransferGroupName(transferGroup.getName());
                newDes.setTransferGroup(transferGroup);
            } else {
                newDes.setTransferGroupName(null);
                newDes.setTransferGroup(null);
            }
            if (base.getHostObject(newDes.getHostForSourceName()) == null) {
                newDes.setHostForSourceName(null);
                newDes.setHostForSource(null);
            }
            if (base.getECUserObject(newDes.getECUserName()) == null) {
                base.insert(newDes.getECUser(), false);
            }
            _log.debug("Adding Destination {}: {}", newDes.getName(), newDes);
            base.insert(newDes, false);
            toRemove.add(newDes);
            var i = 0;
            final var localAssociations = base.getAssociationArray();
            for (final Association assoc : linkedAssociations) {
                var host = assoc.getHost();
                // If the Host is part of more than one Association then
                // this is a shared Host (use this one in the Association).
                if (!_isSharedHost(localAssociations, host, importRequest) || copySharedHost) {
                    // We have to create a host output for the host!
                    final var hostOutput = new HostOutput();
                    base.insert(hostOutput, true);
                    toRemove.add(hostOutput);
                    host.setHostOutputId(hostOutput.getId());
                    host.setHostOutput(hostOutput);
                    // And a host location!
                    final var hostLocation = new HostLocation();
                    base.insert(hostLocation, true);
                    toRemove.add(hostLocation);
                    host.setHostLocationId(hostLocation.getId());
                    host.setHostLocation(hostLocation);
                    // And a host stats!
                    final var hostStats = new HostStats();
                    base.insert(hostStats, true);
                    toRemove.add(hostStats);
                    host.setHostStatsId(hostStats.getId());
                    host.setHostStats(hostStats);
                    // We create a new host!
                    host = (Host) host.clone();
                    host.setName(null);
                    host.setNickname(host.getNickname().replaceAll(fromDestinationName, toDestinationName));
                    host.setComment(host.getComment().replaceAll(fromDestinationName, toDestinationName));
                    // Setting TransferGroup for host!
                    transferGroup = _getTransferGroup(base, host.getTransferGroupName());
                    if (transferGroup != null) {
                        host.setTransferGroupName(transferGroup.getName());
                        host.setTransferGroup(transferGroup);
                    } else {
                        host.setTransferGroupName(null);
                        host.setTransferGroup(null);
                    }
                    if (base.getECUserObject(host.getECUserName()) == null) {
                        base.insert(host.getECUser(), false);
                    }
                    if (base.getTransferMethodObject(host.getTransferMethodName()) == null) {
                        final var method = host.getTransferMethod();
                        if (base.getECtransModuleObject(method.getECtransModuleName()) == null) {
                            base.insert(method.getECtransModule(), false);
                        }
                        base.insert(method, false);
                    }
                    _log.debug("Adding Host/Association {}: {}", host.getNickname(), host);
                    // Remove the acquisition output and the timestamp from
                    // the user editing!
                    final var setup = HOST_ECTRANS.getECtransSetup(host.getData());
                    setup.remove(HOST_ECTRANS_LASTUPDATE);
                    host.setData(setup.getData());
                    base.insert(host, true);
                    toRemove.add(host);
                } else {
                    // We are using a shared Host (if the call was remote then
                    // the name (HOS_NAME) has been updated with the name found
                    // in the local database (with the same nick-name).
                    _log.debug("Using shared Host {}: {}", host.getNickname(), host);
                }
                // Let's create the association if it is missing!
                if (base.getAssociationObject(toDestinationName, host.getName()) == null) {
                    final var a = new Association(toDestinationName, host.getName());
                    a.setDestination(newDes);
                    a.setPriority(assoc.getPriority());
                    base.insert(a, false);
                    toRemove.add(a);
                }
                i++;
            }
            try {
                AccessControl.insertAccessControl(base, toDestinationName);
            } catch (final Throwable e) {
                _log.warn("Could not add access control for Destination: {}", toDestinationName, e);
            }
            _log.warn("Done for {} ({} Host(s))", toDestinationName, i);
            return newDes;
        } catch (final Throwable t) {
            if (newDes != null) {
                try {
                    AccessControl.removeAccessControl(base, newDes.getName());
                } catch (final Throwable e) {
                }
                Collections.reverse(toRemove);
                base.remove(toRemove.toArray(new DataBaseObject[toRemove.size()]));
            }
            _log.warn("Create Destination", t);
            throw new MasterException("Couldn't create Destination");
        }
    }

    /**
     * Gets the transfer group.
     *
     * @param base
     *            the base
     * @param transferGroupName
     *            the transfer group name
     *
     * @return the transfer group
     */
    private static TransferGroup _getTransferGroup(final ECpdsBase base, String transferGroupName) {
        if (transferGroupName == null) {
            // Not name defined
            return null;
        }
        // Do we need to translate group names ?
        for (final String replaceEntry : Cnf.listAt("Server", "groupNameTranslationList")) {
            final var replace = replaceEntry.split("=");
            if (replace.length == 2) {
                transferGroupName = transferGroupName.replace(replace[0], replace[1]);
            }
        }
        // Does it exists?
        final var transferGroup = base.getTransferGroupObject(transferGroupName);
        if (transferGroup != null) {
            _log.debug("Updating transfer group name to: " + transferGroupName);
            return transferGroup;
        } else {
            // Transfer group not found so let's take the first one in the list!
            _log.warn("Transfer group not found: " + transferGroupName);
            final var transferGroups = base.getTransferGroupArray();
            if (transferGroups.length > 0) {
                return transferGroups[0];
            } else {
                // No transfer group defined?
                return null;
            }
        }
    }

    /**
     * Update data transfer status to another Master Server.
     *
     * @param remoteMaster
     *            the remote master
     * @param standby
     *            the standby flag
     * @param destination
     *            the destination name
     * @param target
     *            the target name
     * @param uniqueKey
     *            the unique key
     * @param status
     *            the status
     *
     * @return true, if successful
     *
     * @throws RemoteException
     *             the remote exception
     * @throws MalformedURLException
     *             the malformed URL exception
     * @throws NotBoundException
     *             the not bound exception
     */
    public boolean updateRemoteTransferStatus(final String remoteMaster, final boolean standby,
            final String destination, final String target, final String uniqueKey, final String status)
            throws RemoteException, MalformedURLException, NotBoundException {
        // RMI call to the remote updateDataTransferStatus of the target Master!
        final var master = (MasterInterface) Naming.lookup("//" + remoteMaster + "/MasterServer");
        return master.updateLocalTransferStatus(getRoot(), standby, destination, target, uniqueKey, status);
    }

    /**
     * Update local transfer status.
     *
     * @param remoteMaster
     *            the remote master
     * @param standby
     *            the standby
     * @param destination
     *            the destination
     * @param target
     *            the target
     * @param uniqueKey
     *            the unique key
     * @param status
     *            the status
     *
     * @return true, if successful
     *
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public boolean updateLocalTransferStatus(final String remoteMaster, final boolean standby, final String destination,
            final String target, final String uniqueKey, final String status) throws RemoteException {
        try {
            var result = false;
            for (final DataTransfer transfer : getECpdsBase().getScheduledDataTransfer(uniqueKey, destination)) {
                // We don't stop Aliased data transfers, hence the check on the Destination!
                if (transfer.getDestinationName().equals(destination)) {
                    result = updateTransferStatus(transfer.getId(), status, true, null,
                            "Update from Master: " + remoteMaster, true, false, true);
                    if (result) {
                        reloadDestination(transfer);
                    }
                    break;
                }
            }
            return result;
        } catch (final Throwable t) {
            throw Format.getRemoteException("MasterServer=" + getRoot(), t);
        }
    }

    /**
     * Start ecpds action.
     *
     * @param ecpds
     *            the ecpds
     * @param action
     *            the action
     *
     * @return the ecpds action
     *
     * @throws MasterException
     *             the master exception
     */
    ECpdsAction startECpdsAction(final ECpdsSession ecpds, final String action) throws MasterException {
        return startECpdsAction(ecpds, action, null);
    }

    /**
     * Start ecpds action.
     *
     * @param ecpds
     *            the ecpds
     * @param action
     *            the action
     * @param argument
     *            the argument
     *
     * @return the ecpds action
     *
     * @throws MasterException
     *             the master exception
     */
    ECpdsAction startECpdsAction(final ECpdsSession ecpds, final String action, final DataBaseObject argument)
            throws MasterException {
        if (isEmpty(action)) {
            throw new MasterException("Invalid action");
        }
        if (ecpds == null) {
            throw new MasterException("ECpdsSession required");
        }
        try {
            final var audit = shouldRecordECpdsAction(ecpds.getWebUser().getId(), action)
                    ? DestinationHostAudit.capture(getECpdsBase(), action, argument)
                    : new DestinationHostAudit(action, List.of(), null);
            return new ECpdsAction(ecpds, action, argument, audit);
        } catch (final DataBaseException e) {
            _log.warn("Cannot capture Destination Host history before {}", action, e);
            throw new MasterException("Cannot capture Destination Host history: " + e.getMessage());
        }
    }

    /**
     * Gets the object link.
     *
     * @param object
     *            the object
     *
     * @return the string
     */
    private static String _getObjectLink(final Object object) {
        final var ref = Cnf.at("Server", "monitoring", "");
        return switch (object) {
        case final DataFile dataFile -> ref + "/do/datafile/datafile/" + dataFile.getId();
        case final DataTransfer dataTransfer -> ref + "/do/transfer/data/" + dataTransfer.getId();
        case final Destination destination -> ref + "/do/transfer/destination/" + destination.getName();
        case final Host host -> ref + "/do/transfer/host/" + host.getName();
        case null, default -> null;
        };
    }

    /**
     * Log ecpds action.
     *
     * @param action
     *            the action
     * @param comment
     *            the comment
     * @param exception
     *            the exception
     */
    void logECpdsAction(final ECpdsAction action, final String comment, final Exception exception) {
        logECpdsAction(action, comment, null, exception);
    }

    /**
     * Log ecpds action.
     *
     * @param action
     *            the action
     * @param comment
     *            the comment
     * @param object
     *            the object
     * @param exception
     *            the exception
     */
    void logECpdsAction(final ECpdsAction action, final String comment, final DataBaseObject object,
            final Exception exception) {
        try {
            if (Cnf.at("Server", "anonymousUser", "anonymous").equals(action.getWebUserId())) {
                // We don't want to log any anonymous activity. This is internal to ECPDS only.
                return;
            }
            if (shouldRecordECpdsAction(action.getWebUserId(), action.getAction())) {
                for (final ChangeLog change : action.getDestinationHostAudit().complete(object, action.getWebUserId(),
                        exception == null)) {
                    getDataBase().tryInsert(change, true);
                }
                if (exception == null && "duplicate".equals(action.getAction())) {
                    logDestinationHostAllocations(action.getWebUserId(), "duplicate", object);
                }
            }
            final var argument = action.getArgument();
            final var operation = new StringBuilder(action.getAction());
            final var keyValues = new StringBuilder();
            final String link;
            if (argument != null) {
                // Let's build the link URL and the operation!
                operation.append(Format.getClassName(argument));
                link = _getObjectLink(argument);
                for (final Object value : getDataBase().getPrimaryKeyValues(argument)) {
                    keyValues.append(keyValues.length() > 1 ? "," : "").append(value);
                }
                if (keyValues.length() > 0) {
                    keyValues.insert(0, "(");
                    keyValues.append(")");
                }
            } else {
                // No argument specified!
                link = null;
            }
            final var emails = new StringBuilder(Cnf.at("Server", "email", ""));
            var isDataTransfer = false;
            var isDestination = false;
            var isHost = false;
            // Do we have to send a notification to the Destination owner?
            if (argument != null) {
                // For the Destinations, DataTransfers, Associations and Aliases let's get the
                // Destinations involved and build the list of user-mail to notify!
                final List<Destination> destinations = new ArrayList<>();
                if (argument instanceof final Destination destination) {
                    destinations.add(destination);
                    isDestination = true;
                }
                if (argument instanceof final Host host) {
                    Collections.addAll(destinations, getECpdsBase().getDestinationsByHostName(host.getName()));
                    isHost = true;
                }
                if (argument instanceof final DataTransfer dataTransfer) {
                    destinations.add(dataTransfer.getDestination());
                    isDataTransfer = true;
                }
                if (argument instanceof final Association association) {
                    destinations.add(association.getDestination());
                }
                if (argument instanceof final Alias alias) {
                    destinations.add(alias.getDestination());
                }
                // Let's build the list of email addresses!
                for (final Destination destination : destinations) {
                    if (destination != null && destination.getMailOnUpdate()) {
                        final var email = destination.getUserMail();
                        if (isNotEmpty(email) && emails.indexOf(email) == -1) {
                            _log.debug("Adding email address: " + email);
                            emails.append(";").append(email);
                        }
                    }
                }
            }
            final var session = action.getECpdsSession();
            final var webUser = session.getWebUser();
            final var activity = session.getActivity();
            final var success = exception == null;
            final var statusMessage = success ? "SUCCESSFUL" : "NOT-SUCCESSFUL";
            // Record a new event in the DataBase!
            newEvent(activity, operation.toString(),
                    operation.append(keyValues).toString() + ": " + (isNotEmpty(comment) ? comment : statusMessage)
                            + (!success ? " <- " + Format.getMessage(exception) : ""),
                    !success);
            // Should we record the change?
            if (shouldRecordECpdsAction(action.getWebUserId(), action.getAction())
                    && !(Cnf.at("Server", "dontRecordTransferActions", true) && isDataTransfer)) {
                final var content = new StringBuilder("Message concerning ECpds action: ").append(operation);
                if (isNotEmpty(comment)) {
                    content.append("\nAction comment: ").append(comment);
                }
                content.append("\nExecution status: ").append(statusMessage);
                if (link != null) {
                    content.append("\nReference: ").append(link);
                }
                content.append("\nMaster server: ").append(getRoot()).append("\nOwner identifier: ")
                        .append(webUser.getId()).append("\nOwner name: ").append(webUser.getName());
                content.append("\nOwner gateway: ")
                        .append(session.getRoot() == null ? "local" : Format.getHostName(session.getRoot()));
                if (activity != null) {
                    content.append("\nPlugin name: ").append(activity.getPlugin()).append("\nOwner agent: ")
                            .append(activity.getAgent());
                }
                if (webUser.getLastLoginHost() != null && webUser.getLastLogin() != null) {
                    content.append("\nLogin from: ").append(Format.getHostName(webUser.getLastLoginHost()))
                            .append("\nLogin time: ").append(Format.formatTime(webUser.getLastLogin().getTime()));
                }
                content.append("\nMail sent at: ").append(Format.formatCurrentTime());
                if (argument != null) {
                    content.append("\n\nOriginal Content\n===============================\n")
                            .append(DataBaseObject.toString(argument)).append("\n===============================");
                }
                if (object != null) {
                    content.append("\n\nTarget Content\n===============================\n")
                            .append(DataBaseObject.toString(object)).append("\n===============================");
                }
                if (success && argument != null && object != null && (isDestination || isHost)) {
                    final var changeLog = new ChangeLog();
                    changeLog.setWebUserId(webUser.getId());
                    changeLog.setTime(new Timestamp(System.currentTimeMillis()));
                    changeLog.setOldObject(argument.toString(false));
                    changeLog.setNewObject(object.toString(false));
                    if (argument instanceof final Destination destination) {
                        changeLog.setKeyName("DES_NAME");
                        changeLog.setKeyValue(destination.getName());
                    }
                    if (argument instanceof final Host host) {
                        changeLog.setKeyName("HOS_NAME");
                        changeLog.setKeyValue(host.getName());
                    }
                    getDataBase().tryInsert(changeLog, true);
                }
                if (argument != null && object != null && argument.getClass().equals(object.getClass())) {
                    // If one of the Object is null or they are not from the same
                    // Class then we can't do any comparison!
                    final var compare = argument.compare(object, true);
                    if (isNotEmpty(compare)) {
                        content.append("\n\nDifference(s)\n===============================\n").append(compare)
                                .append("\n===============================");
                    }
                }
                if (!success) {
                    content.append("\n\nError message:\n===============================\n")
                            .append(Format.getMessage(exception)).append("\n===============================");
                }
                // Send a notification email!
                if (!emails.isEmpty())
                    sendECpdsMessage(
                            emails.toString(), new StringBuilder(operation).append(" initiated by ")
                                    .append(webUser.getId()).append(": ").append(statusMessage).toString(),
                            content.toString());
            }
        } catch (final Exception e) {
            _log.warn("Failed to log ECpdsAction", e);
        }
    }

    private static boolean shouldRecordECpdsAction(final String user, final String action) {
        return !Cnf.at("Server", "anonymousUser", "anonymous").equals(user) && Arrays
                .stream(Cnf.stringListAt("Server", "dontRecordActions", "output", "report")).noneMatch(action::equals);
    }

    void logDestinationHostAllocations(final String user, final String action, final DataBaseObject object) {
        if (!shouldRecordECpdsAction(user, action)) {
            return;
        }
        try {
            if (object instanceof final Host host) {
                for (final var state : DestinationHostAudit.allocations(getECpdsBase(), host)) {
                    getDataBase().tryInsert(DestinationHostAudit.allocation(state, user), true);
                }
            } else if (object instanceof final Destination destination) {
                for (final Host host : getECpdsBase().getHostsByDestinationId(destination.getName())) {
                    final var association = getECpdsBase().getAssociation(destination.getName(), host.getName());
                    getDataBase().tryInsert(
                            DestinationHostAudit.allocation(DestinationHostAudit.State.of(association, host), user),
                            true);
                }
            }
        } catch (final DataBaseException e) {
            _log.warn("Failed to log Destination Host allocations for {}", user, e);
        }
    }

    /**
     * Close ecpds session.
     *
     * @param session
     *            the session
     * @param expired
     *            the expired
     */
    void closeECpdsSession(final ECpdsSession session, final boolean expired) {
        rotationMonitorSessions.close(session);
        newEvent(session.getActivity(), "login", expired ? "Session expired" : null, false);
    }

    /**
     * Allow getting a Web User. The credentials are checked before returning the Web User.
     *
     * @param user
     *            the user
     * @param credentials
     *            the credentials
     * @param root
     *            the root
     *
     * @return the web user
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    public WebUser getWebUser(final String user, final String credentials, final String root) throws MasterException {
        if (!Cnf.at("Server", "anonymousUser", "anonymous").equals(user)) { // No need to log anonymous requests!
            _log.debug("Authentication request for " + user + " from " + root);
        }
        // Are the credentials valid?
        if (isEmpty(credentials)) {
            throw new MasterException("Empty password not allowed");
        }
        // Is it a valid ECUser ?
        final var ecuser = getECUser(user, true);
        if (ecuser == null) {
            throw new MasterException("User not found (ECUser)");
        }
        // Is it a valid Web User?
        final var webUser = getDataBase().getWebUserObject(user);
        if (webUser == null) {
            throw new MasterException("User not found (WebUser)");
        }
        if (!webUser.getActive()) {
            throw new MasterException("User disabled");
        }
        // Is it the anonymous user or a user with a static password?
        if (Cnf.at("Roots", user, "").equals(credentials) || Cnf.at("Server", "anonymousUser", "anonymous").equals(user)
                && Cnf.at("Server", "anonymousPass", "anonymous").equals(credentials)) {
            _log.debug("Static authentication successful for " + user + " (Cnf)");
            return webUser;
        }
        final var isPasscode = LoginManagement.isPasscode(credentials);
        if (!isPasscode) {
            // Is it a Certificate authentication or a password?
            try {
                final var certificate = Tools.fromPEM(credentials);
                final var userId = certificate.getSubjectX500Principal().getName();
                _log.debug("Certificate authentication successful for " + userId);
                return webUser;
            } catch (final CertificateExpiredException e) {
                _log.error("Certificate authentication failed: expired", e);
                throw new MasterException("Certificate expired");
            } catch (final CertificateNotYetValidException e) {
                _log.error("Certificate authentication failed: not yet valid", e);
                throw new MasterException("Certificate not yet valid");
            } catch (final CertificateException e) {
                // Can only be a password, so let's continue if we are allowed from this place?
                if (!root.matches(allowedPasswordOn)) {
                    _log.error("Password authentication failed for " + user + " (password refused from " + root + ")");
                    throw new MasterException("Authentication failed");
                }
            } catch (final Exception e) {
                _log.error("Certificate authentication failed for {}", user);
                throw new MasterException("Authentication failed");
            }
        }
        if (identityExtensions.hasAuthenticationProvider()) {
            final var mode = isPasscode ? "passcode" : "password";
            final AuthenticationProvider.Authentication authentication;
            try {
                authentication = identityExtensions.authenticateIdentity(user, credentials, root);
            } catch (IOException | RuntimeException e) {
                _log.warn("External authentication unavailable for {} ({})", user, mode, e);
                throw new MasterException("Authentication failed");
            }
            if (authentication.result() != AuthenticationProvider.Result.ACCEPTED) {
                throw new MasterException("Authentication failed");
            }
            if (authentication.user() != null) {
                try {
                    getDataBase().update(authentication.user());
                } catch (DataBaseException | RuntimeException e) {
                    _log.warn("Could not update user after external authentication for {} ({})", user, mode, e);
                    throw new MasterException("Authentication failed");
                }
            }
        } else if (!LocalPassword.matches(webUser.passwordHash(), webUser.legacyPassword(), credentials)) {
            _log.error("Static authentication failed for " + user);
            throw new MasterException("Authentication failed");
        } else {
            if (webUser.passwordHash() == null) {
                migrateLocalPassword(getECpdsBase(), webUser.getId(), webUser.legacyPassword(), false);
            }
            _log.debug("Static authentication successful for " + user + " (WebUser)");
        }
        return webUser;
    }

    private static void migrateLocalPassword(final ECpdsBase base, final String user, final String legacy,
            final boolean incoming) {
        if (Cnf.at("LocalPasswords", "hashWritesEnabled", true)) {
            try {
                base.migrateLocalPassword(user, legacy, LocalPassword.hash(legacy), incoming);
            } catch (final Exception _) {
                _log.warn("Could not migrate local password for {}", user);
            }
        }
    }

    /**
     * Creates the web user.
     *
     * @param webUser
     *            the web user
     *
     * @return the web user
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     */
    public void saveWebUser(final WebUser webUser) throws MasterException, DataBaseException {
        final var base = getDataBase();
        final var user = webUser.getId();
        // Is it the anonymous user?
        if (Cnf.at("Server", "anonymousUser", "anonymous".equals(user))) {
            throw new MasterException("User " + user + " is reserved");
        }
        // Do we have an existing entry with the same name?
        if (base.getWebUserObject(user) != null) {
            // This is an update
            base.update(webUser);
        } else {
            // Do we have an existing ECuser?
            var ecuser = getECUser(user, true);
            if (ecuser == null) {
                // The ECuser does not exists so let's create a new one!
                ecuser = new ECUser(webUser.getId());
                ecuser.setUid(-1);
                ecuser.setGid(-1);
                ecuser.setDir("");
                ecuser.setShell("");
                ecuser.setComment(webUser.getName());
                base.insert(ecuser, false);
            }
            // Now let's create the web user
            base.insert(webUser, false);
        }
    }

    /**
     * Shutdown.
     */
    @Override
    public void shutdown() {
        if (gribSnapshotThread != null) {
            gribSnapshotThread.interrupt();
        }
        if (hostPasswordStaging != null) {
            hostPasswordStaging.close();
        }
        moverStorageMonitor.close();
        if (notificationHistory != null) {
            notificationHistory.close();
        }
        if (theTransferScheduler != null) {
            theTransferScheduler.shutdown(getGraceful());
        }
        if (theNotificationRepository != null) {
            theNotificationRepository.shutdown();
        }
        if (theTicketRepository != null) {
            theTicketRepository.shutdown();
        }
        if (theTransferRepository != null) {
            theTransferRepository.shutdown();
        }
        if (theMailRepository != null) {
            theMailRepository.shutdown(getGraceful());
        }
        if (theTransferRepository != null) {
            theTransferRepository.shutdown();
        }
        if (theHistoryRepository != null) {
            theHistoryRepository.shutdown();
        }
        if (theProxyHostRepository != null) {
            theProxyHostRepository.shutdown();
        }
        if (theHostCheckScheduler != null) {
            theHostCheckScheduler.shutdown();
        }
        if (theFilterScheduler != null) {
            theFilterScheduler.shutdown();
        }
        if (thePortalTrafficScheduler != null) {
            thePortalTrafficScheduler.shutdown();
        }
        if (theAiApiTrafficScheduler != null) {
            theAiApiTrafficScheduler.shutdown();
            try {
                theAiApiTrafficScheduler.flush();
            } catch (final Exception e) {
                _log.warn("AiApiTrafficScheduler: final write failed", e);
            }
        }
        if (thePortalBytesScheduler != null) {
            thePortalBytesScheduler.shutdown();
        }
        if (theMoverAvailabilityScheduler != null) {
            theMoverAvailabilityScheduler.shutdown();
        }
        trafficAccountingMaintenance.shutdown();
        weatherAdministration.sources().close();
        weatherSourceScheduler.shutdown();
        weatherAdministration.persistence().close();
        weatherPersistenceScheduler.shutdown();
        weatherAutomationScheduler.shutdown();
        storageLifecycle.shutdown();
        if (physicalLocationScheduler != null) {
            physicalLocationScheduler.shutdown();
        }
        if (physicalLocations != null) {
            physicalLocations.close();
        }
        if (theDissDownloadScheduler != null) {
            theDissDownloadScheduler.shutdown();
        }
        if (theAcqDownloadScheduler != null) {
            theAcqDownloadScheduler.shutdown();
        }
        if (theReplicateScheduler != null) {
            theReplicateScheduler.shutdown();
        }
        if (theBackupScheduler != null) {
            theBackupScheduler.shutdown();
        }
        if (theProxyScheduler != null) {
            theProxyScheduler.shutdown();
        }
        if (scheduleCloneId != null) {
            try {
                getMBeanCenter().removeNotifications(scheduleCloneId);
            } catch (final InstanceNotFoundException e) {
                _log.warn("Removing notifications", e);
            }
        }
        OperationalEvents.shutdown();
        TransferTracing.shutdown();
        TransferMetrics.shutdown();
        remoteServices.close();
        identityExtensions.close();
        super.shutdown();
        if (mqttActivity != null) {
            mqttActivity.close();
        }
    }

    /**
     * Check if the DataTransfer associated with this event is worth being sent to the monitoring interface.
     *
     * @param event
     *            the event
     *
     * @return true, if successful
     */
    private static boolean _isValidDataTransferEvent(final DataTransferEvent event) {
        final var transfer = event.getDataTransfer();
        // If the DataTransfer is in STDBY then don't send it!
        if (StatusFactory.HOLD.equals(transfer.getStatusCode())) {
            return false;
        }
        // Is there an identity to the DataTransfer?
        if (transfer.getIdentity() == null) {
            _log.warn("Cannot handle DataTransfer with no identity: " + transfer);
            return false;
        }
        final var dataFile = transfer.getDataFile();
        // Is there any DataFile defined?
        if (dataFile == null) {
            _log.warn("Cannot handle DataTransfer with no DataFile specified: " + transfer);
            return false;
        }
        // Only send the notification if the Destination is monitored and is a
        // dissemination destination!
        final var destination = transfer.getDestination();
        if (destination != null
                && (!destination.getMonitor() || !DestinationOption.isDissemination(destination.getType()))) {
            return false;
        }
        return dataFile.getMetaType() != null && dataFile.getMetaStream() != null && dataFile.getTimeStep() != -1
                && dataFile.getMetaTime() != null && dataFile.getMonitoringValue() != null
                && transfer.getMonitoringValue() != null;
    }

    /**
     * Handle.
     *
     * @param event
     *            the event
     */
    @Override
    public void handle(final PluginEvent<?> event) {
        if (event instanceof final DataTransferEvent dataTransferEvent
                && !_isValidDataTransferEvent(dataTransferEvent)) {
            return;
        }
        if (theNotificationRepository != null) {
            theNotificationRepository.put(event); // Send it asynchronously!
        }
    }

    /**
     * Handle.
     *
     * @param events
     *            the events
     */
    @Override
    public void handle(final PluginEvent<?>[] events) {
        // If the NotificationRepository is not activated then we don't do
        // notifications at all!
        if (theNotificationRepository != null) {
            // Send it synchronously (we don't use the repository for the array
            // of events)!
            try {
                updatePluginEvents(events);
            } catch (final Throwable t) {
                _log.warn("Handling events", t);
            }
        }
    }

    /**
     * Update plugin events.
     *
     * Process the events in the list only if the specified limit is reached. This allow triggering events in bulk
     * rather than one after the other. Once the events are processed the list is emptied.
     *
     * @param events
     *            the events
     * @param limit
     *            the limit
     *
     * @throws Exception
     *             the exception
     */
    private void _updatePluginEvents(final List<PluginEvent<?>> events, final int limit) throws Exception {
        if (events.size() > limit) {
            updatePluginEvents(events.toArray(new PluginEvent[0]));
            events.clear();
        }
    }

    /**
     * Submit the initial data transfer events to the handler specified by its target name.
     *
     * @param target
     *            the target
     *
     * @return the initial data transfer events
     */
    public void getInitialDataTransferEvents(final String target) {
        final var current = System.currentTimeMillis();
        var i = 0;
        try (var it = getECpdsBase().getInitialDataTransferEventsIterator(new Date(current - 30 * Timer.ONE_DAY),
                new Date(current))) {
            final List<PluginEvent<?>> events = new ArrayList<>();
            while (it.hasNext()) {
                final var event = new DataTransferEvent(it.next());
                event.setSource("MasterServer.getInitialDataTransferEvents");
                event.setTarget(target);
                events.add(event);
                _updatePluginEvents(events, 100);
                i++;
            }
            _updatePluginEvents(events, 0);
        } catch (final Throwable e) {
            _log.warn("DataTransferEvents cache not initialized for " + target, e);
        }
        _log.debug("DataTransferEvent(s) notified with " + i + " element(s)");
    }

    /**
     * Submit the initial product status events to the handler specified by its target name and optionally stream and/or
     * time.
     *
     * @param target
     *            the target
     * @param stream
     *            the stream
     * @param time
     *            the time
     *
     * @return the initial product status events
     */
    public void getInitialProductStatusEvents(final String target, final String stream, final String time) {
        var i = 0;
        try (var it = getECpdsBase().getInitialProductStatusEventsIterator()) {
            final List<PluginEvent<?>> events = new ArrayList<>();
            while (it.hasNext()) {
                final var ps = it.next();
                if ((stream == null || stream.equals(ps.getStream())) && (time == null || time.equals(ps.getTime()))) {
                    final var event = new ProductStatusEvent(ps);
                    event.setTarget(target);
                    events.add(event);
                    _updatePluginEvents(events, 100);
                    i++;
                }
            }
            _updatePluginEvents(events, 0);
        } catch (final Throwable e) {
            _log.warn("ProductStatusEvents cache not initialized for " + target, e);
        }
        _log.debug("ProductStatusEvent(s) notified with " + i + " element(s)");
    }

    /**
     * Submit the initial change host events to the handler specified by its target name.
     *
     * @param target
     *            the target
     *
     * @return the initial change host events
     */
    public void getInitialChangeHostEvents(final String target) {
        var i = 0;
        try {
            final List<PluginEvent<?>> events = new ArrayList<>();
            for (final Destination destination : theTransferScheduler.getDestinations()) {
                final var event = new ChangeHostEvent(destination);
                event.setTarget(target);
                events.add(event);
                _updatePluginEvents(events, 100);
                i++;
            }
            _updatePluginEvents(events, 0);
        } catch (final Throwable e) {
            _log.warn("ChangeHostEvent cache not initialized for " + target, e);
        }
        _log.debug("ChangeHostEvent(s) notified with " + i + " element(s)");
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
        return "MasterServer";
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
     * The Class ECUserMBean.
     */
    private final class ECUserMBean implements MBeanService {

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
                if ("ECUsersCount".equals(attributeName)) {
                    return getDataBase(ECpdsBase.class).getECUserCount();
                }
            } catch (final Exception e) {
                _log.warn("Getting an MBean attribute", e);
                throw new MBeanException(e);
            }
            throw new AttributeNotFoundException(
                    "Cannot find " + attributeName + " attribute in " + this.getClass().getName());
        }

        /**
         * Gets the MBean info.
         *
         * @return the MBean info
         */
        @Override
        public MBeanInfo getMBeanInfo() {
            return new MBeanInfo(this.getClass().getName(),
                    "The uid authenticate the local Member State user. This MBean provides "
                            + "operations to monitor such information.",
                    new MBeanAttributeInfo[] { new MBeanAttributeInfo("ECUsersCount", "java.lang.Integer",
                            "ECUsersCount: number of ECUsers in the database.", true, false, false) },
                    new MBeanConstructorInfo[0],
                    new MBeanOperationInfo[] {
                            new MBeanOperationInfo("importRegisteredUser",
                                    "importRegisteredUser(ecuser): import a ECMWF registered user in the database",
                                    new MBeanParameterInfo[] { new MBeanParameterInfo("ecuser", "java.lang.String",
                                            "ECMWF user identifier") },
                                    "java.lang.Boolean", MBeanOperationInfo.ACTION),
                            new MBeanOperationInfo("getWebUser",
                                    "getWebUser(ecuser,password,root): import a Web user in the database",
                                    new MBeanParameterInfo[] {
                                            new MBeanParameterInfo("ecuser", "java.lang.String",
                                                    "ECMWF user identifier"),
                                            new MBeanParameterInfo("password", "java.lang.String",
                                                    "Associated password"),
                                            new MBeanParameterInfo("root", "java.lang.String", "Associated root") },
                                    "ecmwf.common.database.WebUser", MBeanOperationInfo.ACTION) },
                    new MBeanNotificationInfo[0]);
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
                if ("importRegisteredUser".equals(operationName) && signature.length == 1
                        && "java.lang.String".equals(signature[0])) {
                    return isRegistredUser((String) params[0]);
                }
                if ("getWebUser".equals(operationName) && signature.length == 3
                        && "java.lang.String".equals(signature[0]) && "java.lang.String".equals(signature[1])
                        && "java.lang.String".equals(signature[2])) {
                    return getWebUser((String) params[0], (String) params[1], (String) params[2]);
                }
            } catch (final Exception e) {
                _log.warn("Invoking the {} MBean method", operationName, e);
                throw new MBeanException(e);
            }
            throw new NoSuchMethodException(operationName);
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
            return false;
        }
    }

    /**
     * _select events.
     *
     * @param events
     *            the events
     * @param root
     *            the root
     *
     * @return the plugin event[]
     */
    private static PluginEvent<?>[] _selectEvents(final PluginEvent<?>[] events, final String root) {
        final List<PluginEvent<?>> array = new ArrayList<>();
        for (final PluginEvent<?> event : events) {
            final var target = event.getTarget();
            if (target == null || target.equals(root)) {
                array.add(event);
            }
        }
        return array.toArray(new PluginEvent[array.size()]);
    }

    /**
     * Update plugin events.
     *
     * @param events
     *            the events
     *
     * @throws Exception
     *             the exception
     */
    public void updatePluginEvents(final PluginEvent<?>[] events) throws Exception {
        if (notifyLocalContainer && localContainer != null) {
            localContainer.notify(events);
        }
        for (final String root : getClientRoots()) {
            if (root.matches(containersToNotify)) {
                final var client = getClientInterface(root, ClientInterface.class);
                if (client instanceof final HandlerInterface monitoring) {
                    final var selectedEvents = _selectEvents(events, root);
                    if (selectedEvents.length > 0) {
                        final var processed = selectedEvents.length + "/" + events.length;
                        try {
                            final var start = System.currentTimeMillis();
                            monitoring.handle(selectedEvents);
                            _log.debug(processed + " event(s) sent to " + root + " in "
                                    + Format.formatDuration(start, System.currentTimeMillis()));
                        } catch (final Throwable t) {
                            _log.error(processed + " event(s) lost", t);
                        }
                    }
                } else {
                    _log.warn("Container " + root + " not valid for notifications (" + client + ")");
                }
            }
        }
    }

    /**
     * The Class PendingUpdateTicket.
     */
    private final class PendingUpdateTicket extends AbstractTicket {

        /** The Constant serialVersionUID. */
        private static final long serialVersionUID = 1741226363537549612L;

        /** The _status. */
        private final String _status;

        /** The _user name. */
        private final String _userName;

        /** The _comment. */
        private final String _byAndFrom;

        /**
         * Instantiates a new pending update ticket.
         *
         * @param userName
         *            the user name
         * @param status
         *            the status
         * @param byAndFrom
         *            the comment
         */
        private PendingUpdateTicket(final String userName, final String status, final String byAndFrom) {
            _userName = userName;
            _status = status;
            _byAndFrom = byAndFrom;
        }

        /**
         * Expired.
         */
        @Override
        public void expired() {
            try {
                _updateTransferStatus(getDataTransfer(getId()), _status, _byAndFrom, true);
            } catch (final Exception e) {
                _log.debug(e);
            }
        }

        /**
         * Gets the status.
         *
         * @return the status
         */
        @Override
        public String getStatus() {
            return _status;
        }

        /**
         * Gets the status code.
         *
         * @return the status code
         */
        public String getStatusCode() {
            return _status;
        }

        /**
         * Gets the user name.
         *
         * @return the user name
         */
        public String getUserName() {
            return _userName;
        }

        /**
         * Gets the comment.
         *
         * @return the comment
         */
        public String getByAndFrom() {
            return _byAndFrom;
        }
    }

    /**
     * The Class DataTransferCheck.
     */
    private final class DataTransferCheck extends MBeanScheduler {

        /**
         * Instantiates a new data transfer check.
         *
         * @param name
         *            the name
         */
        private DataTransferCheck(final String name) {
            super(name);
            setDelay(Cnf.durationAt("Scheduler", "dataTransferCheck", 5 * Timer.ONE_MINUTE));
            setJammedTimeout(Cnf.durationAt("Scheduler", "dataTransferCheckJammedTimeout", 10 * Timer.ONE_MINUTE));
            setTimeRanges(Cnf.listOfTimeRangesAt("Scheduler", "dataTransferCheckTimeRanges"));
        }

        /**
         * Next step.
         *
         * @return the int
         */
        @Override
        public int nextStep() {
            final List<DataTransferEvent> transferEvents = new ArrayList<>();
            try {
                for (final DataTransfer transfer : getECpdsBase().getDataTransferNotDoneOnDate()) {
                    final var event = new DataTransferEvent(transfer);
                    if (_isValidDataTransferEvent(event)) {
                        event.setSource("DataTransferCheck");
                        transferEvents.add(event);
                    }
                }
                handle(transferEvents.toArray(new DataTransferEvent[transferEvents.size()]));
            } catch (final DataBaseException e) {
                _log.warn("nextStep", e);
            }
            if (!transferEvents.isEmpty()) {
                _log.debug("Number of DataTransfer(s) handled: " + transferEvents.size());
            }
            return NEXT_STEP_DELAY;
        }
    }

    /**
     * Return detached worker snapshots without consulting the database or Data Movers.
     */
    public SchedulerTrafficSnapshot getSchedulerTraffic(final String type) {
        final List<SchedulerTrafficSnapshot.Transfer> transfers = new ArrayList<>();
        final MBeanScheduler scheduler;
        switch (type) {
        case "Proxy":
            scheduler = theProxyScheduler;
            if (theProxyScheduler != null) {
                final java.util.Set<Long> removed;
                synchronized (theProxyScheduler._toRemove) {
                    removed = new java.util.HashSet<>(theProxyScheduler._toRemove);
                }
                theProxyScheduler._proxyThreads.forEach((key, thread) -> {
                    if (!removed.contains(key)) {
                        final var host = thread._hostForProxy;
                        transfers.add(schedulerTransfer(thread._transfer, thread._time, thread._phase, "", host != null
                                ? host.getNickname() + " (Host " + host.getName() + ")" : "Selecting host"));
                    }
                });
            }
            break;
        case "Backup":
            scheduler = theBackupScheduler;
            if (theBackupScheduler != null) {
                final java.util.Set<Long> removed;
                synchronized (theBackupScheduler._toRemove) {
                    removed = new java.util.HashSet<>(theBackupScheduler._toRemove);
                }
                theBackupScheduler._backupThreads.forEach((key, thread) -> {
                    if (!removed.contains(key)) {
                        final var host = thread._hostForBackup;
                        transfers.add(schedulerTransfer(thread._transfer, thread._time, thread._phase, "",
                                host.getNickname() + " (Host " + host.getName() + ")"));
                    }
                });
            }
            break;
        case "Replication":
            scheduler = theReplicateScheduler;
            if (theReplicateScheduler != null) {
                final java.util.Set<Long> removed;
                synchronized (theReplicateScheduler._toRemove) {
                    removed = new java.util.HashSet<>(theReplicateScheduler._toRemove);
                }
                theReplicateScheduler._replicateThreads.forEach((key, thread) -> {
                    if (!removed.contains(key)) {
                        transfers.add(schedulerTransfer(thread._transfer, thread._time, thread._phase,
                                thread._sourceMover, "Replication group"));
                    }
                });
            }
            break;
        default:
            throw new IllegalArgumentException("Unknown scheduler traffic type: " + type);
        }
        return new SchedulerTrafficSnapshot(type, scheduler != null,
                scheduler != null ? scheduler.getActivity() : "Scheduler disabled", transfers);
    }

    private static SchedulerTrafficSnapshot.Transfer schedulerTransfer(final DataTransfer transfer, final long started,
            final String phase, final String sourceMover, final String targetHost) {
        return new SchedulerTrafficSnapshot.Transfer(transfer.getId(), transfer.getDataFileId(),
                transfer.getDestinationName(), transfer.getTarget(), transfer.getStatusCode(), phase, sourceMover,
                targetHost, transfer.getSize(), started);
    }

}
