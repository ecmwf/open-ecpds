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

import static ecmwf.common.text.Util.isEmpty;
import static ecmwf.common.text.Util.isNotEmpty;

import java.io.File;
import java.io.IOException;
import java.rmi.RemoteException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import ecmwf.common.callback.CallBackObject;
import ecmwf.common.database.AiApiTraffic;
import ecmwf.common.database.Alias;
import ecmwf.common.database.ApiClient;
import ecmwf.common.database.ApiEvent;
import ecmwf.common.database.ApiPermission;
import ecmwf.common.database.Association;
import ecmwf.common.database.CatUrl;
import ecmwf.common.database.Category;
import ecmwf.common.database.ChangeLog;
import ecmwf.common.database.Feedback;
import ecmwf.common.database.Country;
import ecmwf.common.database.DataBaseCursor;
import ecmwf.common.database.DataBaseException;
import ecmwf.common.database.DataBaseObject;
import ecmwf.common.database.DataFile;
import ecmwf.common.database.DataTransfer;
import ecmwf.common.database.Destination;
import ecmwf.common.database.DestinationBackup;
import ecmwf.common.database.DestinationECUser;
import ecmwf.common.database.DestinationList;
import ecmwf.common.database.ECUser;
import ecmwf.common.database.ECpdsBase;
import ecmwf.common.database.ECtransModule;
import ecmwf.common.database.Event;
import ecmwf.common.database.Host;
import ecmwf.common.database.HostECUser;
import ecmwf.common.database.HostLocation;
import ecmwf.common.database.GeoIpData;
import ecmwf.common.database.HostMapData;
import ecmwf.common.database.HostOutput;
import ecmwf.common.database.HostStats;
import ecmwf.common.database.IncomingAssociation;
import ecmwf.common.database.IncomingHistory;
import ecmwf.common.database.IncomingPermission;
import ecmwf.common.database.IncomingPolicy;
import ecmwf.common.database.IncomingUser;
import ecmwf.common.database.MetadataAttribute;
import ecmwf.common.database.MetadataValue;
import ecmwf.common.database.DestinationMetaField;
import ecmwf.common.database.DestinationMetaValue;
import ecmwf.common.database.Operation;
import ecmwf.common.database.PolicyAssociation;
import ecmwf.common.database.PolicyUser;
import ecmwf.common.database.PortalSubscriber;
import ecmwf.common.database.PortalTraffic;
import ecmwf.common.database.ProductStatus;
import ecmwf.common.database.Rates;
import ecmwf.common.database.SQLParameterParser;
import ecmwf.common.database.SchedulerValue;
import ecmwf.common.database.Traffic;
import ecmwf.common.database.TransferGroup;
import ecmwf.common.database.TransferHistory;
import ecmwf.common.database.TransferMethod;
import ecmwf.common.database.TransferServer;
import ecmwf.common.database.TransferStatistics;
import ecmwf.common.database.TransferTrace;
import ecmwf.common.database.Url;
import ecmwf.common.database.WebUser;
import ecmwf.common.database.WeuCat;
import ecmwf.common.ectrans.ECtransGroups;
import ecmwf.common.ectrans.ECtransOptions;
import ecmwf.common.ectrans.GeoLocationHint;
import ecmwf.common.ectrans.ECtransSetup;
import ecmwf.common.ectrans.RemoteProvider;
import ecmwf.common.ectrans.TransferModule;
import ecmwf.common.monitor.MonitorManager;
import ecmwf.common.technical.Cnf;
import ecmwf.common.technical.GeoIP2Helper;
import ecmwf.common.text.Format;
import ecmwf.ecpds.master.plugin.ecpds.ECpdsClient;
import ecmwf.ecpds.master.transfer.DestinationOption;
import ecmwf.ecpds.master.transfer.DestinationOption.TypeEntry;
import ecmwf.ecpds.master.transfer.HostComparator;
import ecmwf.ecpds.master.transfer.StatusFactory;

/**
 * The Class DataBaseImpl.
 */
final class DataBaseImpl extends CallBackObject implements DataBaseInterface {
    /** The Constant serialVersionUID. */
    private static final long serialVersionUID = -3297971691860632524L;

    /** The Constant _log. */
    private static final transient Logger _log = LogManager.getLogger(DataBaseImpl.class);

    /** The email pattern **/
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");

    /** Cached GeoIP result (latitude, longitude, textual description, continent, country, city). */
    record GeoIpResult(Double latitude, Double longitude, String description, String continent, String country,
            String city) {
    }

    /**
     * GeoIP cache: hostname → resolved coordinates and description. Entries expire after 24 hours so stale results
     * don't persist indefinitely. Max 5 000 entries covers any realistic fleet size.
     */
    private static final Cache<String, GeoIpResult> GEOIP_CACHE = CacheBuilder.newBuilder().maximumSize(5_000)
            .expireAfterWrite(24, TimeUnit.HOURS).build();

    /** Approximate coordinates for cloud-provider regions; these are not intended as precise facility locations. */
    private static final Map<String, GeoIpResult> CLOUD_REGIONS = Map.ofEntries(
            Map.entry("aws:us-east-1",
                    cloudLocation(38.95, -77.45, "AWS region us-east-1", "North America", "US", "Virginia")),
            Map.entry("aws:us-east-2",
                    cloudLocation(40.0, -83.0, "AWS region us-east-2", "North America", "US", "Ohio")),
            Map.entry("aws:us-west-1",
                    cloudLocation(37.35, -121.95, "AWS region us-west-1", "North America", "US", "California")),
            Map.entry("aws:us-west-2",
                    cloudLocation(45.6, -122.6, "AWS region us-west-2", "North America", "US", "Oregon")),
            Map.entry("aws:ca-central-1",
                    cloudLocation(45.5, -73.6, "AWS region ca-central-1", "North America", "CA", "Montreal")),
            Map.entry("aws:eu-west-1", cloudLocation(53.35, -6.25, "AWS region eu-west-1", "Europe", "IE", "Dublin")),
            Map.entry("aws:eu-west-2", cloudLocation(51.5, -0.1, "AWS region eu-west-2", "Europe", "GB", "London")),
            Map.entry("aws:eu-west-3", cloudLocation(48.86, 2.35, "AWS region eu-west-3", "Europe", "FR", "Paris")),
            Map.entry("aws:eu-central-1",
                    cloudLocation(50.1, 8.7, "AWS region eu-central-1", "Europe", "DE", "Frankfurt")),
            Map.entry("aws:eu-north-1",
                    cloudLocation(59.33, 18.07, "AWS region eu-north-1", "Europe", "SE", "Stockholm")),
            Map.entry("aws:ap-southeast-1",
                    cloudLocation(1.35, 103.82, "AWS region ap-southeast-1", "Asia", "SG", "Singapore")),
            Map.entry("aws:ap-southeast-2",
                    cloudLocation(-33.87, 151.2, "AWS region ap-southeast-2", "Oceania", "AU", "Sydney")),
            Map.entry("aws:ap-northeast-1",
                    cloudLocation(35.68, 139.69, "AWS region ap-northeast-1", "Asia", "JP", "Tokyo")),
            Map.entry("aws:ap-south-1", cloudLocation(19.08, 72.88, "AWS region ap-south-1", "Asia", "IN", "Mumbai")),
            Map.entry("aws:sa-east-1",
                    cloudLocation(-23.55, -46.63, "AWS region sa-east-1", "South America", "BR", "Sao Paulo")),
            Map.entry("gcs:us-central1",
                    cloudLocation(41.26, -95.86, "GCS region us-central1", "North America", "US", "Iowa")),
            Map.entry("gcs:us-east1",
                    cloudLocation(33.2, -80.0, "GCS region us-east1", "North America", "US", "South Carolina")),
            Map.entry("gcs:us-west1",
                    cloudLocation(45.84, -119.7, "GCS region us-west1", "North America", "US", "Oregon")),
            Map.entry("gcs:europe-west1",
                    cloudLocation(50.45, 3.82, "GCS region europe-west1", "Europe", "BE", "St. Ghislain")),
            Map.entry("gcs:europe-west2",
                    cloudLocation(51.5, -0.1, "GCS region europe-west2", "Europe", "GB", "London")),
            Map.entry("gcs:europe-west4",
                    cloudLocation(53.44, 6.84, "GCS region europe-west4", "Europe", "NL", "Eemshaven")),
            Map.entry("gcs:asia-east1",
                    cloudLocation(24.05, 120.5, "GCS region asia-east1", "Asia", "TW", "Changhua County")),
            Map.entry("gcs:asia-southeast1",
                    cloudLocation(1.35, 103.82, "GCS region asia-southeast1", "Asia", "SG", "Singapore")),
            Map.entry("gcs:us", cloudLocation(39.5, -98.35, "GCS location US", "North America", "US", "United States")),
            Map.entry("gcs:eu", cloudLocation(50.45, 3.82, "GCS location EU", "Europe", "BE", "Western Europe")),
            Map.entry("gcs:asia", cloudLocation(1.35, 103.82, "GCS location ASIA", "Asia", "SG", "Singapore")),
            Map.entry("gcs:northamerica-northeast1",
                    cloudLocation(45.5, -73.6, "GCS region northamerica-northeast1", "North America", "CA",
                            "Montreal")),
            Map.entry("gcs:southamerica-east1",
                    cloudLocation(-23.55, -46.63, "GCS region southamerica-east1", "South America", "BR", "Sao Paulo")),
            Map.entry("gcs:asia-northeast1",
                    cloudLocation(35.68, 139.69, "GCS region asia-northeast1", "Asia", "JP", "Tokyo")),
            Map.entry("gcs:asia-south1", cloudLocation(19.08, 72.88, "GCS region asia-south1", "Asia", "IN", "Mumbai")),
            Map.entry("azure:eastus",
                    cloudLocation(37.37, -79.82, "Azure region eastus", "North America", "US", "Virginia")),
            Map.entry("azure:eastus2",
                    cloudLocation(36.67, -78.39, "Azure region eastus2", "North America", "US", "Virginia")),
            Map.entry("azure:westus",
                    cloudLocation(37.35, -121.95, "Azure region westus", "North America", "US", "California")),
            Map.entry("azure:westus2",
                    cloudLocation(47.23, -119.85, "Azure region westus2", "North America", "US", "Washington")),
            Map.entry("azure:centralus",
                    cloudLocation(41.88, -93.1, "Azure region centralus", "North America", "US", "Iowa")),
            Map.entry("azure:northeurope",
                    cloudLocation(53.35, -6.25, "Azure region northeurope", "Europe", "IE", "Dublin")),
            Map.entry("azure:westeurope",
                    cloudLocation(52.37, 4.9, "Azure region westeurope", "Europe", "NL", "Amsterdam")),
            Map.entry("azure:uksouth", cloudLocation(51.5, -0.1, "Azure region uksouth", "Europe", "GB", "London")),
            Map.entry("azure:francecentral",
                    cloudLocation(46.2, 6.15, "Azure region francecentral", "Europe", "FR", "Paris")),
            Map.entry("azure:germanywestcentral",
                    cloudLocation(50.1, 8.7, "Azure region germanywestcentral", "Europe", "DE", "Frankfurt")),
            Map.entry("azure:japaneast", cloudLocation(35.68, 139.69, "Azure region japaneast", "Asia", "JP", "Tokyo")),
            Map.entry("azure:southeastasia",
                    cloudLocation(1.35, 103.82, "Azure region southeastasia", "Asia", "SG", "Singapore")),
            Map.entry("azure:australiaeast",
                    cloudLocation(-33.87, 151.2, "Azure region australiaeast", "Oceania", "AU", "Sydney")));

    /** Thread pool for parallel GeoIP lookups (shared by getHostsForMap and pre-warm). */
    private static final ExecutorService GEOIP_EXECUTOR = Executors
            .newFixedThreadPool(Math.min(32, Runtime.getRuntime().availableProcessors() * 4), r -> {
                final var t = new Thread(r, "GeoIP-lookup");
                t.setDaemon(true);
                return t;
            });

    /** The _ecpds. */
    private final transient ECpdsBase ecpds;

    /** The _master. */
    private final transient MasterServer master;
    private transient volatile OperationalService operationalService;

    private OperationalService operationalService() {
        if (!PersonalTokenService.operationalEnabled())
            throw new ecmwf.ecpds.api.OperationalApi.ApiException(ecmwf.ecpds.api.OperationalApi.Error.UNAVAILABLE);
        var result = operationalService;
        if (result == null) {
            synchronized (this) {
                if ((result = operationalService) == null) {
                    try {
                        result = new OperationalService(new OperationalService.Backend() {
                            public boolean active(final String subject) throws Exception {
                                return ecpds.isOperationalSubjectActive(subject);
                            }

                            public boolean permitted(final String subject, final String path) throws Exception {
                                return ecpds.hasOperationalAccess(subject, path);
                            }

                            public String properties(final String subject) throws Exception {
                                return ecpds.getOperationalSubjectProperties(subject);
                            }

                            public ecmwf.ecpds.api.OperationalApi.DestinationStatus status(final String destination,
                                    final java.time.Instant observedAt) throws Exception {
                                return ecpds.getOperationalDestination(destination, observedAt);
                            }

                            public java.util.List<ecmwf.ecpds.api.OperationalApi.DestinationEntry> destinations(
                                    final String subject, final ecmwf.ecpds.api.OperationalApi.DestinationFilter filter,
                                    final String after, final int offset, final int limit, final long now)
                                    throws Exception {
                                return ecpds.getOperationalDestinations(subject, filter, after, offset, limit, now);
                            }

                            public long destinationCount(final String subject,
                                    final ecmwf.ecpds.api.OperationalApi.DestinationFilter filter, final long now)
                                    throws Exception {
                                return ecpds.getOperationalDestinationCount(subject, filter, now);
                            }

                            public java.util.List<HostMapData> hostLocations() throws Exception {
                                return DataBaseImpl.this.getHostsForMap("All", "All", "All", "All", "");
                            }

                            public java.util.List<java.util.Map<String, Object>> rows(final String query,
                                    final java.util.Map<String, Object> values) throws Exception {
                                return ecpds.getOperationalRows(query, values);
                            }

                            public java.util.Map<String, Object> topology() throws Exception {
                                return master.getManagementInterface().getSystemTopology();
                            }

                            public java.util.Map<String, Object> liveKpis() throws Exception {
                                final var kpis = new java.util.LinkedHashMap<String, Object>();
                                kpis.put("traffic24h", master.getActualTrafficTotals());
                                final var portal = master.getManagementInterface().getDataPortalActivity();
                                if (portal != null && portal.length == 3) {
                                    kpis.put("portalSessions", portal[0]);
                                    kpis.put("portalBytesInPerSecond", portal[1]);
                                    kpis.put("portalBytesOutPerSecond", portal[2]);
                                }
                                var used = 0L;
                                var capacity = 0L;
                                var movers = 0L;
                                for (final var volumes : master.getMoverVolumeSnapshot(null).values()) {
                                    if (volumes == null || volumes.length != 2 || volumes[0] == null
                                            || volumes[1] == null)
                                        continue;
                                    movers++;
                                    final var count = Math.min(volumes[0].length, volumes[1].length);
                                    for (var index = 0; index < count; index++) {
                                        if (volumes[0][index] >= 0)
                                            used = Math.addExact(used, volumes[0][index]);
                                        if (volumes[1][index] >= 0)
                                            capacity = Math.addExact(capacity, volumes[1][index]);
                                    }
                                }
                                kpis.put("storageUsed", used);
                                kpis.put("storageCapacity", capacity);
                                kpis.put("storageMovers", movers);
                                // Never touch() the registry: that would switch the sampling on for every Data Mover.
                                final var registry = LiveTransferRegistry.getInstance();
                                if (registry.isEnabled()) {
                                    final var active = new java.util.LinkedHashMap<String, long[]>();
                                    for (final var sample : registry.getActiveTransfers()) {
                                        final var pair = active.computeIfAbsent(
                                                sample.getHostType() == null ? "Unknown" : sample.getHostType(),
                                                type -> new long[2]);
                                        pair[0]++;
                                        pair[1] += Math.max(0L, Math.round(sample.getRateBitsPerSecond()));
                                    }
                                    kpis.put("active", active);
                                }
                                return kpis;
                            }

                            public java.util.Map<String, long[][]> volumes(final String group) {
                                return ecmwf.ecpds.master.transfer.TransferServerProvider.getVolumeSnapshot(group);
                            }

                            public java.util.List<ecmwf.ecpds.api.OperationalApi.TransferProblem> failures(
                                    final String destination, final long from, final long until, final long beforeTime,
                                    final long beforeId, final int limit) throws Exception {
                                return ecpds.getOperationalFailures(destination, from, until, beforeTime, beforeId,
                                        limit);
                            }
                        }, (bearer, correlation) -> {
                            // Personal and assistant-session tokens, and OAuth access tokens: anything else is refused.
                            if (bearer == null || !bearer.startsWith(ecmwf.ecpds.api.PersonalTokens.PREFIX)
                                    && !ecmwf.ecpds.extension.oidc.OAuthAccessTokenVerifier.looksLikeJwt(bearer))
                                throw new ecmwf.ecpds.api.OperationalApi.ApiException(
                                        ecmwf.ecpds.api.OperationalApi.Error.FORBIDDEN);
                            return master.personalTokens().caller(bearer, correlation);
                        }, java.time.Clock.systemUTC());
                        operationalService = result;
                    } catch (final Exception e) {
                        throw new ecmwf.ecpds.api.OperationalApi.ApiException(
                                ecmwf.ecpds.api.OperationalApi.Error.UNAVAILABLE);
                    }
                }
            }
        }
        return result;
    }

    @Override
    public ecmwf.ecpds.api.OperationalApi.DestinationStatus getOperationalDestination(final String bearerToken,
            final String destination, final String correlationId) {
        rejectDisabledPersonalToken(bearerToken);
        return operationalService().destinationStatus(bearerToken, destination, correlationId);
    }

    @Override
    public ecmwf.ecpds.api.OperationalApi.FailurePage getOperationalFailures(final String bearerToken,
            final String destination, final java.time.Instant from, final java.time.Instant until, final int limit,
            final String cursor, final String correlationId) {
        rejectDisabledPersonalToken(bearerToken);
        return operationalService().recentFailures(bearerToken, destination, from, until, limit, cursor, correlationId);
    }

    @Override
    public java.util.Map<String, Object> getOperationalQuery(final String bearerToken, final String operation,
            final java.util.HashMap<String, Object> arguments, final String correlationId) {
        rejectDisabledPersonalToken(bearerToken);
        return new java.util.LinkedHashMap<>(
                operationalService().query(bearerToken, operation, arguments, correlationId));
    }

    @Override
    public ecmwf.ecpds.api.OperationalApi.DestinationPage getOperationalDestinations(final String bearerToken,
            final ecmwf.ecpds.api.OperationalApi.DestinationFilter filter, final int limit, final String cursor,
            final String correlationId) {
        rejectDisabledPersonalToken(bearerToken);
        return operationalService().listDestinations(bearerToken, filter, limit, cursor, correlationId);
    }

    private static void rejectDisabledPersonalToken(final String bearer) {
        if (bearer != null && bearer.startsWith(ecmwf.ecpds.api.PersonalTokens.PREFIX)
                && !PersonalTokenService.enabled())
            throw new ecmwf.ecpds.api.OperationalApi.ApiException(ecmwf.ecpds.api.OperationalApi.Error.FORBIDDEN);
    }

    @Override
    public ecmwf.ecpds.api.PersonalTokens.Identity authenticatePersonalToken(final String bearer) {
        return master.personalTokens().authenticate(bearer);
    }

    @Override
    public ecmwf.ecpds.api.PersonalTokens.Issued issueAssistantSession(final String subject, final int ttlSeconds,
            final String resource) {
        try {
            return master.personalTokens().createSession(subject, ttlSeconds, resource);
        } catch (final ecmwf.ecpds.api.OperationalApi.ApiException e) {
            throw e;
        } catch (final Exception e) {
            throw new ecmwf.ecpds.api.OperationalApi.ApiException(ecmwf.ecpds.api.OperationalApi.Error.UNAVAILABLE);
        }
    }

    @Override
    public ecmwf.ecpds.api.PersonalTokens.Issued renewPersonalToken(final String bearer, final String resource) {
        try {
            return master.personalTokens().renew(bearer, resource);
        } catch (final ecmwf.ecpds.api.OperationalApi.ApiException e) {
            throw e;
        } catch (final Exception e) {
            throw new ecmwf.ecpds.api.OperationalApi.ApiException(ecmwf.ecpds.api.OperationalApi.Error.UNAVAILABLE);
        }
    }

    @Override
    public boolean pairingAvailable() {
        return master.pairing().enabled();
    }

    @Override
    public ecmwf.ecpds.api.Pairing.Started pairingStart(final String address, final String resource,
            final String deviceName, final String platform, final String appVersion, final String secretHash,
            final String publicKey) {
        return master.pairing().start(address, resource, deviceName, platform, appVersion, secretHash, publicKey);
    }

    @Override
    public ecmwf.ecpds.api.Pairing.Outcome pairingRedeem(final String requestId, final String secret) {
        return master.pairing().redeem(requestId, secret);
    }

    @Override
    public void pairingCancel(final String requestId, final String secret) {
        master.pairing().cancel(requestId, secret);
    }

    @Override
    public boolean revokeAssistantSession(final String subject, final String tokenId) {
        try {
            return master.personalTokens().revokeSession(subject, tokenId);
        } catch (final ecmwf.ecpds.api.OperationalApi.ApiException e) {
            throw e;
        } catch (final Exception e) {
            throw new ecmwf.ecpds.api.OperationalApi.ApiException(ecmwf.ecpds.api.OperationalApi.Error.UNAVAILABLE);
        }
    }

    @Override
    public boolean isOperationalSubjectActive(final String subject) {
        try {
            return PersonalTokenService.operationalEnabled() && subject != null && subject.length() <= 128
                    && ecpds.isOperationalSubjectActive(subject);
        } catch (final Exception e) {
            return false;
        }
    }

    /**
     * Instantiates a new data base impl.
     *
     * @param master
     *            the master
     * @param ecpds
     *            the ecpds
     *
     * @throws RemoteException
     *             the remote exception
     */
    DataBaseImpl(final MasterServer master, final ECpdsBase ecpds) throws RemoteException {
        this.master = master;
        this.ecpds = ecpds;
        final var migrationThread = new Thread(() -> {
            migrateApiClientsFromCnf();
        }, "ApiClient-cnf-migration");
        migrationThread.setDaemon(true);
        migrationThread.start();
        final var t = new Thread(() -> {
            try {
                Thread.sleep(30_000);
                _log.info("GeoIP pre-warm: starting");
                final var hosts = ecpds.getHostsForMap("All", "All", "All", "All", "");
                final var futures = new java.util.HashMap<String, CompletableFuture<GeoIpResult>>();
                for (final var host : hosts) {
                    if (Boolean.TRUE.equals(host.getAutomaticLocation())) {
                        final var hostName = host.getHost();
                        if (hostName != null && !hostName.isBlank() && GEOIP_CACHE.getIfPresent(hostName) == null
                                && !futures.containsKey(hostName)) {
                            futures.put(hostName,
                                    CompletableFuture.supplyAsync(() -> resolveGeoIp(hostName), GEOIP_EXECUTOR));
                        }
                    }
                }
                CompletableFuture.allOf(futures.values().toArray(new CompletableFuture[0])).join();
                futures.forEach((hn, f) -> {
                    try {
                        GEOIP_CACHE.put(hn, f.get());
                    } catch (final Exception ignored) {
                    }
                });
                _log.info("GeoIP pre-warm: complete ({} entries)", GEOIP_CACHE.size());
            } catch (final Exception e) {
                _log.warn("GeoIP pre-warm failed: {}", e.getMessage());
            }
        }, "GeoIP-prewarm");
        t.setDaemon(true);
        t.start();
    }

    /**
     * Insert.
     *
     * @param session
     *            the session
     * @param object
     *            the object
     * @param createPk
     *            the create pk
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public void insert(final ECpdsSession session, final DataBaseObject object, final boolean createPk)
            throws MasterException, DataBaseException, RemoteException {
        final var monitor = new MonitorCall("insert(" + session.getWebUser().getName() + ","
                + object.getClass().getSimpleName() + "," + createPk + ")");
        SchedulerValue value = null;
        Destination destination = null;
        HostOutput hostOutput = null;
        HostLocation hostLocation = null;
        HostStats hostStats = null;
        // Anything special to do?
        switch (object) {
        case final Destination theDestination -> {
            destination = theDestination;
            final var name = destination.getName();
            if (isEmpty(name)) {
                throw new MasterException("No name specified for the Destination");
            }
            // We have to create a scheduler value for the destination!
            value = new SchedulerValue();
            value.setHasRequeued(false);
            value.setStartCount(0);
            ecpds.insert(value, true);
            destination.setSchedulerValueId(value.getId());
            destination.setSchedulerValue(value);
            destination.setStatusCode(StatusFactory.INIT);
            try {
                AccessControl.insertAccessControl(ecpds, name);
            } catch (final Throwable e) {
                _log.warn("Could not add access control for Destination: {}", name, e);
                destination = null;
            }
        }
        case final Host theHost -> {
            final var host = theHost;
            final var nickName = host.getNickname();
            if (isEmpty(nickName)) {
                throw new MasterException("No Nickname specified for the Host");
            }
            // We have to create a host output for the host!
            ecpds.insert(hostOutput = new HostOutput(), true);
            host.setHostOutputId(hostOutput.getId());
            host.setHostOutput(hostOutput);
            // And a host location!
            ecpds.insert(hostLocation = new HostLocation(), true);
            host.setHostLocationId(hostLocation.getId());
            host.setHostLocation(hostLocation);
            // And a host stats!
            ecpds.insert(hostStats = new HostStats(), true);
            host.setHostStatsId(hostStats.getId());
            host.setHostStats(hostStats);
        }
        case final IncomingAssociation incomingAssociation -> ecpds
                .clearIncomingUserCache(incomingAssociation.getIncomingUserId());
        case final IncomingPermission incomingPermission -> ecpds
                .clearIncomingUserCache(incomingPermission.getIncomingUserId());
        case final PolicyUser policyUser -> ecpds.clearIncomingUserCache(policyUser.getIncomingUserId());
        case final TransferServer transferServer -> ecpds
                .clearTransferServerCache(transferServer.getTransferGroupName());
        case final TransferGroup transferGroup -> ecpds.clearIncomingUserCache(transferGroup.getName());
        case null, default -> {
        }
        }
        final var action = master.startECpdsAction(session, "insert", object);
        Exception exception = null;
        var inserted = false;
        try {
            ecpds.insert(object, createPk, true);
            inserted = true;
            refreshDestinationContacts(object);
            monitor.done();
        } catch (final DataBaseException e) {
            _log.warn(exception = e);
            throw e;
        } catch (final Exception e) {
            _log.warn(exception = e);
            throw new MasterException(e.getMessage());
        } finally {
            if (!inserted) {
                try {
                    ecpds.remove(new DataBaseObject[] { value, hostLocation, hostStats, hostOutput });
                } catch (final Throwable e) {
                }
                if (destination != null) {
                    try {
                        AccessControl.removeAccessControl(ecpds, destination.getName());
                    } catch (final Throwable e) {
                    }
                }
            } else // Force an update of the monitoring if required!
            if (destination != null && MonitorManager.isActivated()) {
                try {
                    master.getTransferScheduler().getMonitoringThread().wakeup();
                } catch (final Throwable t) {
                    _log.warn("Could not wakeup monitoring", t);
                }
            }
            master.logECpdsAction(action, null, exception);
        }
    }

    /**
     * Update.
     *
     * @param session
     *            the session
     * @param object
     *            the object
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public void update(final ECpdsSession session, final DataBaseObject object)
            throws MasterException, DataBaseException, RemoteException {
        final var monitor = new MonitorCall(
                "update(" + session.getWebUser().getName() + "," + object.getClass().getSimpleName() + ")");
        // Let's try to get the original DataBaseObject for the notification to
        // allow computing the differences!
        final DataBaseObject argument;
        switch (object) {
        case final Destination destination -> argument = ecpds.getDestinationObject(destination.getName());
        case final Host host -> argument = ecpds.getHost(host.getName());
        case final Association association -> argument = ecpds.getAssociation(association.getDestinationName(),
                association.getHostName());
        case final TransferServer transferServer -> {
            argument = ecpds.getTransferServerObject(transferServer.getName());
            ecpds.clearTransferServerCache(transferServer.getTransferGroupName());
        }
        case final TransferGroup transferGroup -> {
            argument = ecpds.getTransferGroupObject(transferGroup.getName());
            ecpds.clearIncomingUserCache(transferGroup.getName());
        }
        case final WebUser webUser -> argument = ecpds.getWebUserObject(webUser.getId());
        case final IncomingUser incomingUser -> {
            argument = ecpds.getIncomingUserObject(incomingUser.getId());
            ecpds.clearIncomingUserCache(incomingUser.getId());
        }
        case final TransferMethod transferMethod -> argument = ecpds.getTransferMethodObject(transferMethod.getName());
        case final ECtransModule ectransModule -> argument = ecpds.getECtransModuleObject(ectransModule.getName());
        case final DataTransfer dataTransfer -> argument = ecpds.getDataTransferObject(dataTransfer.getId());
        case final IncomingAssociation incomingAssociation -> {
            argument = null;
            ecpds.clearIncomingUserCache(incomingAssociation.getIncomingUserId());
        }
        case final IncomingPermission incomingPermission -> {
            argument = null;
            ecpds.clearIncomingUserCache(incomingPermission.getIncomingUserId());
        }
        case final PolicyUser policyUser -> {
            argument = null;
            ecpds.clearIncomingUserCache(policyUser.getIncomingUserId());
        }
        case null, default -> argument = null;
        }
        final var noArgs = argument == null;
        final var action = master.startECpdsAction(session, "update", noArgs ? object : argument);
        Exception exception = null;
        var updated = false;
        try {
            ecpds.update(object);
            updated = true;
            refreshDestinationContacts(object);
            monitor.done();
        } catch (final DataBaseException e) {
            _log.warn(exception = e);
            throw e;
        } catch (final Exception e) {
            _log.warn(exception = e);
            throw new MasterException(e.getMessage());
        } finally {
            if (object instanceof Destination && updated && MonitorManager.isActivated()) {
                // Force an update of the monitoring just in case the monitoring
                // flag have been changed!
                try {
                    master.getTransferScheduler().getMonitoringThread().wakeup();
                } catch (final Throwable t) {
                    _log.warn("Could not wakeup monitoring", t);
                }
            }
            master.logECpdsAction(action, null, noArgs ? null : object, exception);
        }
    }

    /**
     * Removes the.
     *
     * @param session
     *            the session
     * @param object
     *            the object
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public void remove(final ECpdsSession session, final DataBaseObject object)
            throws MasterException, DataBaseException, RemoteException {
        final var monitor = new MonitorCall(
                "remove(" + session.getWebUser().getName() + "," + object.getClass().getSimpleName() + ")");
        final var action = master.startECpdsAction(session, "remove", object);
        switch (object) {
        case final IncomingAssociation incomingAssociation -> ecpds
                .clearIncomingUserCache(incomingAssociation.getIncomingUserId());
        case final IncomingPermission incomingPermission -> ecpds
                .clearIncomingUserCache(incomingPermission.getIncomingUserId());
        case final PolicyUser policyUser -> ecpds.clearIncomingUserCache(policyUser.getIncomingUserId());
        case final TransferServer transferServer -> ecpds
                .clearTransferServerCache(transferServer.getTransferGroupName());
        case final TransferGroup transferGroup -> ecpds.clearIncomingUserCache(transferGroup.getName());
        case null, default -> {
        }
        }
        Exception exception = null;
        try {
            ecpds.remove(object);
            refreshDestinationContacts(object);
            monitor.done();
        } catch (final DataBaseException e) {
            _log.warn(exception = e);
            throw e;
        } catch (final Exception e) {
            _log.warn(exception = e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, null, exception);
        }
    }

    /**
     * Gets the initial data transfer events.
     *
     * @param target
     *            the target
     *
     * @return the initial data transfer events
     *
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public void getInitialDataTransferEvents(final String target) throws RemoteException {
        final var monitor = new MonitorCall("getInitialDataTransferEvents()");
        master.getInitialDataTransferEvents(target);
        monitor.done();
    }

    /**
     * Gets the initial product status events.
     *
     * @param target
     *            the target
     *
     * @return the initial product status events
     *
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public void getInitialProductStatusEvents(final String target) throws RemoteException {
        final var monitor = new MonitorCall("getInitialProductStatusEvents()");
        master.getInitialProductStatusEvents(target, null, null);
        monitor.done();
    }

    /**
     * Gets the initial change host events.
     *
     * @param target
     *            the target
     *
     * @return the initial change host events
     *
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public void getInitialChangeHostEvents(final String target) throws RemoteException {
        final var monitor = new MonitorCall("getInitialChangeHostEvents()");
        master.getInitialChangeHostEvents(target);
        monitor.done();
    }

    /**
     * Gets the data transfer count not done by product and time on date.
     *
     * @param destination
     *            the destination
     * @param product
     *            the product
     * @param time
     *            the time
     * @param from
     *            the from
     * @param to
     *            the to
     *
     * @return the data transfer count not done by product and time on date
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public int getDataTransferCountNotDoneByProductAndTimeOnDate(final String destination, final String product,
            final String time, final Date from, final Date to) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getDataTransferCountNotDoneByProductAndTimeOnDate(" + destination + ","
                + product + "," + time + "," + from + "," + to + ")");
        return monitor
                .done(ecpds.getDataTransferCountNotDoneByProductAndTimeOnDate(destination, product, time, from, to));
    }

    /**
     * Gets the product status.
     *
     * @param stream
     *            the stream
     * @param time
     *            the time
     * @param type
     *            the type
     * @param step
     *            the step
     * @param limit
     *            the limit
     *
     * @return the product status
     *
     * @throws RemoteException
     *             the remote exception
     * @throws DataBaseException
     *             the data base exception
     */
    @Override
    public ProductStatus[] getProductStatus(final String stream, final String time, final String type, final long step,
            final int limit) throws RemoteException, DataBaseException {
        final var monitor = new MonitorCall(
                "getProductStatus(" + stream + "," + time + "," + type + "," + step + "," + limit + ")");
        return monitor.done(ecpds.getProductStatus(stream, time, type, step, limit));
    }

    /**
     * Gets the transfer servers.
     *
     * @param groupName
     *            the group name
     *
     * @return the transfer servers
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public TransferServer[] getTransferServers(final String groupName) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getTransferServers(" + groupName + ")");
        final var movers = ecpds.getTransferServers(groupName);
        for (final TransferServer mover : movers) {
            mover.setLastUpdate(master.lastUpdateForClientInterface(mover.getName(), "DataMover"));
        }
        return monitor.done(movers);
    }

    /**
     * Gets the rates.
     *
     * @param fromDate
     *            the from date
     * @param toDate
     *            the to date
     * @param caller
     *            the caller
     * @param sourceHost
     *            the source host
     *
     * @return the rates
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Rates[] getRates(final Date fromDate, final Date toDate, final String caller, final String sourceHost)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall(
                "getRates(" + fromDate + "," + toDate + "," + caller + "," + sourceHost + ")");
        return monitor.done(ecpds.getRates(fromDate, toDate, caller, sourceHost));
    }

    /**
     * Gets the rates per transfer server.
     *
     * @param fromDate
     *            the from date
     * @param toDate
     *            the to date
     * @param caller
     *            the caller
     * @param sourceHost
     *            the source host
     *
     * @return the rates per transfer server
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Rates[] getRatesPerTransferServer(final Date fromDate, final Date toDate, final String caller,
            final String sourceHost) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall(
                "getRatesPerTransferServer(" + fromDate + "," + toDate + "," + caller + "," + sourceHost + ")");
        return monitor.done(ecpds.getRatesPerTransferServer(fromDate, toDate, caller, sourceHost));
    }

    /**
     * Gets the rates per file system.
     *
     * @param fromDate
     *            the from date
     * @param toDate
     *            the to date
     * @param transferServerName
     *            the transfer server name
     * @param caller
     *            the caller
     * @param sourceHost
     *            the source host
     *
     * @return the rates per file system
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Rates[] getRatesPerFileSystem(final Date fromDate, final Date toDate, final String transferServerName,
            final String caller, final String sourceHost) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getRatesPerFileSystem(" + fromDate + "," + toDate + ","
                + transferServerName + "," + caller + "," + sourceHost + ")");
        return monitor.done(ecpds.getRatesPerFileSystem(fromDate, toDate, transferServerName, caller, sourceHost));
    }

    /**
     * Gets the destination ecuser.
     *
     * @param destinationName
     *            the destination name
     *
     * @return the destination ecuser
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public ECUser[] getDestinationEcuser(final String destinationName) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getDestinationEcuser(" + destinationName + ")");
        return monitor.done(ecpds.getDestinationEcuser(destinationName));
    }

    /**
     * Gets the destination incoming policies.
     *
     * @param destinationName
     *            the destination name
     *
     * @return the destination incoming policies
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public IncomingPolicy[] getDestinationIncomingPolicies(final String destinationName)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getDestinationIncomingPolicies(" + destinationName + ")");
        return monitor.done(ecpds.getDestinationIncomingPolicy(destinationName));
    }

    /**
     * Gets the destination aliases.
     *
     * @param name
     *            the name
     * @param mode
     *            the mode
     *
     * @return the destination aliases
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Destination[] getDestinationAliases(final String name, final String mode)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getDestinationAliases(" + name + "," + mode + ")");
        return monitor.done(ecpds.getDestinationAliases(name, mode));
    }

    /**
     * Gets the aliases.
     *
     * @param name
     *            the name
     * @param mode
     *            the mode
     *
     * @return the aliases
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Alias[] getAliases(final String name, final String mode) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getAliases(" + name + "," + mode + ")");
        return monitor.done(ecpds.getAliases(name, mode));
    }

    /**
     * Gets the e cuser events.
     *
     * @param userName
     *            the user name
     * @param onIsoDate
     *            the on iso date
     * @param search
     *            the search
     * @param cursor
     *            the cursor
     *
     * @return the e cuser events
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Collection<Event> getECuserEvents(final String userName, final Date onIsoDate, final String search,
            final DataBaseCursor cursor) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getECuserEvents(" + userName + "," + onIsoDate + ")");
        return monitor.done(ecpds.getECuserEvents(userName, onIsoDate, search, cursor));
    }

    /**
     * Gets the incoming history.
     *
     * @param userName
     *            the user name
     * @param onIsoDate
     *            the on iso date
     * @param search
     *            the search
     * @param cursor
     *            the cursor
     *
     * @return the incoming history
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Collection<IncomingHistory> getIncomingHistory(final String userName, final Date onIsoDate,
            final String search, final DataBaseCursor cursor) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getIncomingHistory(" + userName + "," + onIsoDate + "," + search + ")");
        return monitor.done(ecpds.getIncomingHistory(userName, onIsoDate, search, cursor));
    }

    /**
     * Gets the data transfers by host name.
     *
     * @param name
     *            the name
     * @param from
     *            the from
     * @param to
     *            the to
     *
     * @return the data transfers by host name
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Collection<DataTransfer> getDataTransfersByHostName(final String name, final Date from, final Date to)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getDataTransfersByHostName(" + name + "," + from + "," + to + ")");
        return monitor.done(ecpds.getDataTransfersByHostName(master.dataCache, name, from, to));
    }

    /**
     * {@inheritDoc}
     *
     * Gets the last N data transfers by host name.
     */
    @Override
    public Collection<DataTransfer> getLastDataTransfersByHostName(final String name, final int limit)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getLastDataTransfersByHostName(" + name + "," + limit + ")");
        return monitor.done(ecpds.getLastDataTransfersByHostName(master.dataCache, name, limit));
    }

    /**
     * Gets the data transfers by transfer server name.
     *
     * @param name
     *            the name
     * @param from
     *            the from
     * @param to
     *            the to
     *
     * @return the data transfers by transfer server name
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Collection<DataTransfer> getDataTransfersByTransferServerName(final String name, final Date from,
            final Date to) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall(
                "getDataTransfersByTransferServerName(" + name + "," + from + "," + to + ")");
        return monitor.done(ecpds.getDataTransfersByTransferServerName(master.dataCache, name, from, to));
    }

    /**
     * Gets the data transfers by status code and date.
     *
     * @param status
     *            the status
     * @param from
     *            the from
     * @param to
     *            the to
     * @param search
     *            the search
     * @param type
     *            the type
     * @param cursor
     *            the cursor
     *
     * @return the data transfers by status code and date
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Collection<DataTransfer> getDataTransfersByStatusCodeAndDate(final String status, final Date from,
            final Date to, final String search, final String type, final DataBaseCursor cursor)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall(
                "getDataTransfersByStatusCodeAndDate(" + status + "," + from + "," + to + "," + type + ")");
        return monitor.done(ecpds.getSortedDataTransfersByStatusCodeAndDate(master.dataCache, status, from, to, search,
                type, cursor));
    }

    /**
     * Gets the data transfers by data file id.
     *
     * @param dataFileId
     *            the data file id
     * @param includeDeleted
     *            the include deleted
     *
     * @return the data transfers by data file id
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Collection<DataTransfer> getDataTransfersByDataFileId(final long dataFileId, final boolean includeDeleted)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getDataTransfersByDataFileId(" + dataFileId + "," + includeDeleted + ")");
        return monitor.done(ecpds.getDataTransfersByDataFileId(master.dataCache, dataFileId, includeDeleted));
    }

    /**
     * Gets the destinations by country ISO.
     *
     * @param isoCode
     *            the iso code
     *
     * @return the destinations by country ISO
     *
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Destination[] getDestinationsByCountryISO(final String isoCode) throws RemoteException {
        final var monitor = new MonitorCall("getDestinationsByCountryISO(" + isoCode + ")");
        return monitor.done(ecpds.getDestinationsByCountryISO(isoCode));
    }

    /**
     * Gets the destinations by user.
     *
     * @param uid
     *            the uid
     * @param search
     *            the search
     * @param fromToAliases
     *            the from to aliases
     * @param orderColumn
     *            the DataTables column index to sort by
     * @param ascending
     *            true for ascending sort
     * @param start
     *            the zero-based row offset for pagination (pass -1 for no limit)
     * @param length
     *            the maximum number of rows to return (pass -1 for no limit)
     * @param status
     *            the status
     * @param type
     *            the type
     * @param filter
     *            the filter
     *
     * @return the destinations by user
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public Destination[] getDestinationsByUser(final String uid, final String search, final String fromToAliases,
            final int orderColumn, final boolean ascending, final int start, final int length, final String status,
            final String type, final String filter) throws IOException {
        final String searchString = EMAIL_PATTERN.matcher(search).matches() ? "email=" + search : search;
        final var monitor = new MonitorCall(
                "getDestinationsByUser(" + uid + "," + searchString + "," + fromToAliases + "," + orderColumn + ","
                        + ascending + "," + start + "," + length + "," + status + "," + type + "," + filter + ")");
        final var options = new SQLParameterParser(searchString, "name", "comment", "country", "options", "enabled=?",
                "monitor=?", "backup=?", "forceproxy=?", "email");
        final var email = options.remove("email");
        final boolean hasEmail = email != null && !email.isEmpty();
        // When email filter is active, load all rows then filter and paginate in Java
        final int sqlStart = hasEmail ? 0 : start;
        final int sqlLength = hasEmail ? -1 : length;
        final var foundDestinations = ecpds.getDestinationsByUser(uid, options, fromToAliases, orderColumn, ascending,
                sqlStart, sqlLength, status, type, filter);
        if (hasEmail) {
            final var destinationNames = master.getManagementInterface().getDestinationNamesForContact(email,
                    options.isCaseSensitive());
            foundDestinations.removeIf(d -> !destinationNames.contains(d.getName()));
            if (length != -1 && (start > 0 || foundDestinations.size() > length)) {
                final int from = Math.min(start, foundDestinations.size());
                final int to = Math.min(from + length, foundDestinations.size());
                return monitor.done(foundDestinations.subList(from, to).toArray(new Destination[0]));
            }
        }
        return monitor.done(foundDestinations.toArray(new Destination[0]));
    }

    /**
     * {@inheritDoc}
     *
     * Gets the destinations by user.
     */
    @Override
    public Destination[] getDestinationsByUser(String uid, String search, String fromToAliases, boolean asc,
            String status, String type, String filter) throws IOException {
        return getDestinationsByUser(uid, search, fromToAliases, 1, asc, 0, -1, status, type, filter);
    }

    /**
     * {@inheritDoc}
     *
     * Gets the total count of destinations accessible by a given user.
     */
    @Override
    public int getDestinationsByUserCount(final String uid, final String search, final String fromToAliases,
            final String status, final String type, final String filter) throws IOException {
        final String searchString = EMAIL_PATTERN.matcher(search).matches() ? "email=" + search : search;
        final var monitor = new MonitorCall("getDestinationsByUserCount(" + uid + "," + searchString + "," + status
                + "," + type + "," + filter + ")");
        final var options = new SQLParameterParser(searchString, "name", "comment", "country", "options", "enabled=?",
                "monitor=?", "backup=?", "forceproxy=?", "email");
        final var email = options.remove("email");
        if (email != null && !email.isEmpty()) {
            // Email filter: load all, filter, count in Java
            final var foundDestinations = ecpds.getDestinationsByUser(uid, options, fromToAliases, 1, true, 0, -1,
                    status, type, filter);
            final var destinationNames = master.getManagementInterface().getDestinationNamesForContact(email,
                    options.isCaseSensitive());
            foundDestinations.removeIf(d -> !destinationNames.contains(d.getName()));
            return monitor.done(foundDestinations.size());
        }
        return monitor.done(ecpds.getDestinationsByUserCount(uid, options, fromToAliases, status, type, filter));
    }

    /**
     * {@inheritDoc}
     *
     * Gets the authorised hosts for a web user.
     */
    @Override
    public List<String> getAuthorisedHosts(final String uid) throws DataBaseException, IOException {
        final var monitor = new MonitorCall("getAuthorisedHosts(" + uid + ")");
        return monitor.done(ecpds.getAuthorisedHosts(uid));
    }

    /**
     * {@inheritDoc}
     *
     * Gets the authorised destinations for a web user.
     */
    @Override
    public List<String> getAuthorisedDestinations(final String uid) throws DataBaseException, IOException {
        final var monitor = new MonitorCall("getAuthorisedDestinations(" + uid + ")");
        return monitor.done(ecpds.getAuthorisedDestinations(uid));
    }

    /**
     * {@inheritDoc}
     *
     * Gets the destination names with proxy hosts.
     */
    @Override
    public Set<String> getDestinationNamesWithProxyHosts() throws DataBaseException, IOException {
        final var monitor = new MonitorCall("getDestinationNamesWithProxyHosts()");
        return monitor.done(ecpds.getDestinationNamesWithProxyHosts());
    }

    /**
     * {@inheritDoc}
     *
     * Gets the authorised hosts and destinations for a web user.
     */
    @Override
    public Map<String, List<String>> getAuthorisedHostsAndDestinations(final String uid)
            throws DataBaseException, IOException {
        final var monitor = new MonitorCall("getAuthorisedHostsAndDestinations(" + uid + ")");
        return monitor.done(ecpds.getAuthorisedHostsAndDestinations(uid));
    }

    /**
     * Gets the destinations by host name.
     *
     * @param hostName
     *            the host name
     *
     * @return the destinations by host name
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Destination[] getDestinationsByHostName(final String hostName) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getDestinationsByHostName(" + hostName + ")");
        return monitor.done(ecpds.getDestinationsByHostName(hostName));
    }

    /**
     * Gets the transfer history by data transfer id.
     *
     * @param dataTransferId
     *            the data transfer id
     *
     * @return the transfer history by data transfer id
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public TransferHistory[] getTransferHistoryByDataTransferId(final long dataTransferId)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getTransferHistoryByDataTransferId(" + dataTransferId + ")");
        return monitor.done(ecpds.getTransferHistoryByDataTransferId(dataTransferId));
    }

    /**
     * Gets the transfer history by data transfer id.
     *
     * @param dataTransferId
     *            the data transfer id
     * @param afterScheduleTime
     *            the after schedule time
     * @param cursor
     *            the cursor
     *
     * @return the transfer history by data transfer id
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public TransferHistory[] getTransferHistoryByDataTransferId(final long dataTransferId,
            final boolean afterScheduleTime, final DataBaseCursor cursor) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getTransferHistory(" + dataTransferId + ")");
        return monitor.done(ecpds.getSortedTransferHistory(dataTransferId, afterScheduleTime, cursor));
    }

    /**
     * Gets the categories per user id.
     *
     * @param userId
     *            the user id
     *
     * @return the categories per user id
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Collection<Category> getCategoriesPerUserId(final String userId) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getCategoriesPerUserId(" + userId + ")");
        return monitor.done(ecpds.getCategoriesPerUserId(userId));
    }

    /**
     * Gets the urls per category id.
     *
     * @param id
     *            the id
     *
     * @return the urls per category id
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Collection<Url> getUrlsPerCategoryId(final String id) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getUrlsPerCategoryId(" + id + ")");
        return monitor.done(ecpds.getUrlsPerCategoryId(id));
    }

    /**
     * Gets the categories per resource id.
     *
     * @param id
     *            the id
     *
     * @return the categories per resource id
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Collection<Category> getCategoriesPerResourceId(final String id) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getCategoriesPerResourceId(" + id + ")");
        return monitor.done(ecpds.getCategoriesPerResourceId(id));
    }

    /**
     * Gets the data files by meta data.
     *
     * @param name
     *            the name
     * @param value
     *            the value
     * @param from
     *            the from
     * @param to
     *            the to
     * @param cursor
     *            the cursor
     *
     * @return the data files by meta data
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Collection<DataFile> getDataFilesByMetaData(final String name, final String value, final String search,
            final Date from, final Date to, final DataBaseCursor cursor) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall(
                "getDataFilesByMetaData(" + name + "," + value + "," + from + "," + to + ")");
        return monitor.done(ecpds.getDataFilesByMetaData(name, value, search, from, to, cursor));
    }

    /**
     * Gets the data files by meta data.
     *
     * @param name
     *            the name
     * @param value
     *            the value
     * @param from
     *            the from
     * @param to
     *            the to
     * @param cursor
     *            the cursor
     *
     * @return the data files by meta data
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Collection<DataFile> getDataFilesByMetaData(final String name, final String value, final Date from,
            final Date to, final DataBaseCursor cursor) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall(
                "getDataFilesByMetaData(" + name + "," + value + "," + from + "," + to + ")");
        return monitor.done(ecpds.getDataFilesByMetaData(name, value, "", from, to, cursor));
    }

    /**
     * Gets the transfer count and meta data by filter.
     *
     * @param countBy
     *            the count by
     * @param destination
     *            the destination
     * @param target
     *            the target
     * @param stream
     *            the stream
     * @param time
     *            the time
     * @param status
     *            the status
     * @param fileName
     *            the file name
     * @param from
     *            the from
     * @param to
     *            the to
     * @param privilegedUser
     *            the privileged user
     * @param scheduledBefore
     *            the scheduled before
     *
     * @return the transfer count and meta data by filter
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Collection<List<String>> getTransferCountAndMetaDataByFilter(final String countBy, final String destination,
            final String target, final String stream, final String time, final String status, final String fileName,
            final Date from, final Date to, final String privilegedUser, final Date scheduledBefore)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getTransferCountAndMetaDataByFilter(" + countBy + "," + destination + ","
                + target + "," + stream + "," + time + "," + status + "," + fileName + "," + from + "," + to + ","
                + privilegedUser + "," + scheduledBefore + ")");
        return monitor.done(ecpds.getTransferCountAndMetaDataByFilter(countBy, destination, target, stream, time,
                status, fileName, from, to, privilegedUser, scheduledBefore));
    }

    /**
     * Gets the data transfers by filter.
     *
     * @param destination
     *            the destination
     * @param target
     *            the target
     * @param stream
     *            the stream
     * @param time
     *            the time
     * @param status
     *            the status
     * @param privilegedUser
     *            the privileged user
     * @param scheduledBefore
     *            the scheduled before
     * @param fileName
     *            the file name
     * @param from
     *            the from
     * @param to
     *            the to
     * @param cursor
     *            the cursor
     *
     * @return the data transfers by filter
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Collection<DataTransferWithPermissions> getDataTransfersByFilter(final String destination,
            final String target, final String stream, final String time, final String status,
            final String privilegedUser, final Date scheduledBefore, final String fileName, final Date from,
            final Date to, final DataBaseCursor cursor) throws MasterException, DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getDataTransfersByFilter(" + destination + "," + target + "," + stream
                + "," + time + "," + status + "," + fileName + "," + from + "," + to + ")");
        final var transfers = ecpds.getDataTransfersByFilter(master.dataCache, destination, target, stream, time,
                status, privilegedUser, scheduledBefore, fileName, from, to, cursor);
        final var array = new ArrayList<DataTransferWithPermissions>();
        for (final DataTransfer transfer : transfers) {
            array.add(
                    new DataTransferWithPermissions(transfer, master.updateTransferStatus(transfer, StatusFactory.STOP),
                            master.updateTransferStatus(transfer, StatusFactory.WAIT),
                            master.updateTransferStatus(transfer, StatusFactory.HOLD)));
        }
        return monitor.done(array);
    }

    /**
     * Gets the data transfers by filter.
     *
     * @param destination
     *            the destination
     * @param target
     *            the target
     * @param stream
     *            the stream
     * @param time
     *            the time
     * @param status
     *            the status
     * @param privilegedUser
     *            the privileged user
     * @param scheduledBefore
     *            the scheduled before
     * @param fileName
     *            the file name
     * @param from
     *            the from
     * @param to
     *            the to
     *
     * @return the data transfers by filter
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Collection<DataTransferWithPermissions> getDataTransfersByFilter(final String destination,
            final String target, final String stream, final String time, final String status,
            final String privilegedUser, final Date scheduledBefore, final String fileName, final Date from,
            final Date to) throws MasterException, DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getDataTransfersByFilter(" + destination + "," + target + "," + stream
                + "," + time + "," + status + "," + fileName + "," + from + "," + to + ")");
        final var transfers = ecpds.getDataTransfersByFilter(master.dataCache, destination, target, stream, time,
                status, privilegedUser, scheduledBefore, fileName, from, to);
        final var array = new ArrayList<DataTransferWithPermissions>();
        for (final DataTransfer transfer : transfers) {
            array.add(
                    new DataTransferWithPermissions(transfer, master.updateTransferStatus(transfer, StatusFactory.STOP),
                            master.updateTransferStatus(transfer, StatusFactory.WAIT),
                            master.updateTransferStatus(transfer, StatusFactory.HOLD)));
        }
        return monitor.done(array);
    }

    /**
     * Gets the filtered hosts.
     *
     * @param label
     *            the label
     * @param filter
     *            the filter
     * @param network
     *            the network
     * @param type
     *            the type
     * @param search
     *            the search
     * @param cursor
     *            the cursor
     *
     * @return the filtered hosts
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Collection<Host> getFilteredHosts(final String label, final String filter, final String network,
            final String type, final String search, final DataBaseCursor cursor)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall(
                "getFilteredHosts(" + label + "," + filter + "," + network + "," + type + "," + search + ")");
        return monitor.done(ecpds.getFilteredHosts(label, filter, network, type, search, cursor));
    }

    /**
     * Gets the hosts by destination id.
     *
     * @param destId
     *            the dest id
     *
     * @return the hosts by destination id
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Collection<Host> getHostsByDestinationId(final String destId) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getHostsByDestinationId(" + destId + ")");
        return monitor.done(ecpds.getHostsByDestinationId(destId));
    }

    /**
     * Gets the hosts by transfer method id.
     *
     * @param transferMethodId
     *            the transfer method id
     *
     * @return the hosts by transfer method id
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Collection<Host> getHostsByTransferMethodId(final String transferMethodId)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getHostsByTransferMethodId(" + transferMethodId + ")");
        return monitor.done(ecpds.getHostsByTransferMethodId(transferMethodId));
    }

    /**
     * Gets the transfer methods by ec trans module name.
     *
     * @param ecTransModuleName
     *            the ec trans module name
     *
     * @return the transfer methods by ec trans module name
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Collection<TransferMethod> getTransferMethodsByEcTransModuleName(final String ecTransModuleName)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getTransferMethodsByEcTransModuleName(" + ecTransModuleName + ")");
        return monitor.done(ecpds.getTransferMethodsByEcTransModuleName(ecTransModuleName));
    }

    /**
     * Gets the meta data by data file id.
     *
     * @param dataFileId
     *            the data file id
     *
     * @return the meta data by data file id
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Collection<MetadataValue> getMetaDataByDataFileId(final long dataFileId)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getMetaDataByDataFileId(" + dataFileId + ")");
        return monitor.done(ecpds.getMetaDataByDataFileId(dataFileId));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Collection<DestinationMetaField> getDestinationMetaFields() throws DataBaseException {
        final var monitor = new MonitorCall("getDestinationMetaFields()");
        return monitor.done(ecpds.getDestinationMetaFields());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Collection<DestinationMetaField> getDestinationMetaFields(final String user) throws DataBaseException {
        checkUser(user, "getDestinationMetaFields");
        return getDestinationMetaFields();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Collection<DestinationMetaField> getAllDestinationMetaFields() throws DataBaseException {
        final var monitor = new MonitorCall("getAllDestinationMetaFields()");
        return monitor.done(ecpds.getAllDestinationMetaFields());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void saveDestinationMetaField(final DestinationMetaField field) throws DataBaseException {
        final var monitor = new MonitorCall("saveDestinationMetaField()");
        ecpds.saveDestinationMetaField(field);
        refreshDestinationContacts();
        monitor.done();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void deleteDestinationMetaField(final DestinationMetaField field) throws DataBaseException {
        final var monitor = new MonitorCall("deleteDestinationMetaField()");
        ecpds.deleteDestinationMetaField(field);
        refreshDestinationContacts();
        monitor.done();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public java.util.Set<Integer> getUsedMetaFieldIds() throws DataBaseException {
        final var monitor = new MonitorCall("getUsedMetaFieldIds()");
        return monitor.done(ecpds.getUsedMetaFieldIds());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public java.util.Map<Integer, java.util.Set<Integer>> getDestinationMetaFieldTypeMap() throws DataBaseException {
        final var monitor = new MonitorCall("getDestinationMetaFieldTypeMap()");
        return monitor.done(ecpds.getDestinationMetaFieldTypeMap());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void setDestinationMetaFieldTypes(final int fieldId, final Collection<Integer> types)
            throws DataBaseException {
        final var monitor = new MonitorCall("setDestinationMetaFieldTypes(" + fieldId + ")");
        ecpds.setDestinationMetaFieldTypes(fieldId, types);
        refreshDestinationContacts();
        monitor.done();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Collection<DestinationMetaValue> getDestinationMetaValuesByDestination(final String destinationName)
            throws DataBaseException {
        final var monitor = new MonitorCall("getDestinationMetaValuesByDestination(" + destinationName + ")");
        return monitor.done(ecpds.getDestinationMetaValuesByDestination(destinationName));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Collection<DestinationMetaValue> getDestinationMetaValuesByDestination(final String user,
            final String destinationName) throws DataBaseException {
        checkUser(user, "getDestinationMetaValuesByDestination");
        return getDestinationMetaValuesByDestination(destinationName);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void saveDestinationMetaValue(final DestinationMetaValue value) throws DataBaseException {
        final var monitor = new MonitorCall("saveDestinationMetaValue()");
        ecpds.saveDestinationMetaValue(value);
        refreshDestinationContacts();
        monitor.done();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void deleteDestinationMetaValue(final long dmvId) throws DataBaseException {
        final var monitor = new MonitorCall("deleteDestinationMetaValue(" + dmvId + ")");
        ecpds.deleteDestinationMetaValue(dmvId);
        refreshDestinationContacts();
        monitor.done();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void setDestinationMetaValues(final String destinationName, final Collection<DestinationMetaValue> values)
            throws DataBaseException {
        final var monitor = new MonitorCall("setDestinationMetaValues(" + destinationName + ")");
        ecpds.setDestinationMetaValues(destinationName, values);
        refreshDestinationContacts();
        monitor.done();
    }

    @Override
    public String updateDestinationMetaValues(final String destinationName, final Collection<Integer> fields,
            final Collection<DestinationMetaValue> values, final String revision, final String key)
            throws DataBaseException {
        final var updated = ecpds.updateDestinationMetaValues(destinationName, fields, values, revision, key);
        if (updated != null) {
            refreshDestinationContacts();
        }
        return updated;
    }

    private void refreshDestinationContacts(final DataBaseObject object) throws DataBaseException {
        if (object instanceof Destination || object instanceof DestinationMetaField
                || object instanceof DestinationMetaValue) {
            refreshDestinationContacts();
        }
    }

    private void refreshDestinationContacts() throws DataBaseException {
        try {
            master.getManagementInterface().refreshContactsCache();
        } catch (final RemoteException e) {
            throw new DataBaseException("Cannot invalidate destination contacts", e);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void setDestinationMetaValues(final String user, final String destinationName,
            final Collection<DestinationMetaValue> values) throws DataBaseException {
        checkUser(user, "setDestinationMetaValues");
        setDestinationMetaValues(destinationName, values);
    }

    /**
     * Gets the meta data by attribute name.
     *
     * @param id
     *            the id
     *
     * @return the meta data by attribute name
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Collection<MetadataValue> getMetaDataByAttributeName(final String id)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getMetaDataByAttributeName(" + id + ")");
        return monitor.done(ecpds.getMetaDataByAttributeName(id));
    }

    /**
     * Gets the data transfers by destination and identity.
     *
     * @param destination
     *            the destination
     * @param identity
     *            the identity
     *
     * @return the data transfers by destination and identity
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Collection<DataTransfer> getDataTransfersByDestinationAndIdentity(final String destination,
            final String identity) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall(
                "getDataTransfersByDestinationAndIdentity(" + destination + "," + identity + ")");
        return monitor.done(ecpds.getDataTransfersByDestinationAndIdentity(master.dataCache, destination, identity));
    }

    /**
     * Gets the transfer count with destination and metadata value by metadata name.
     *
     * @param metadataName
     *            the metadata name
     *
     * @return the transfer count with destination and metadata value by metadata name
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Collection<List<String>> getTransferCountWithDestinationAndMetadataValueByMetadataName(
            final String metadataName) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall(
                "getTransferCountWithDestinationAndMetadataValueByMetadataName(" + metadataName + ")");
        return monitor.done(ecpds.getTransferCountWithDestinationAndMetadataValueByMetadataName(metadataName));
    }

    /**
     * Gets the data transfers by destination product and time on date.
     *
     * @param destinationName
     *            the destination name
     * @param product
     *            the product
     * @param time
     *            the time
     * @param fromIsoDate
     *            the from iso date
     * @param toIsoDate
     *            the to iso date
     *
     * @return the data transfers by destination product and time on date
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Collection<DataTransfer> getDataTransfersByDestinationProductAndTimeOnDate(final String destinationName,
            final String product, final String time, final Date fromIsoDate, final Date toIsoDate)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getDataTransfersByDestinationProductAndTimeOnDate(" + destinationName + ","
                + product + "," + time + "," + fromIsoDate + "," + toIsoDate + ")");
        return monitor.done(ecpds.getDataTransfersByDestinationProductAndTimeOnDate(master.dataCache, destinationName,
                product, time, fromIsoDate, toIsoDate));
    }

    /**
     * Gets the data transfers by destination on date.
     *
     * @param destinationName
     *            the destination name
     * @param fromIsoDate
     *            the from iso date
     * @param toIsoDate
     *            the to iso date
     *
     * @return the data transfers by destination on date
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Collection<DataTransfer> getDataTransfersByDestinationOnDate(final String destinationName,
            final Date fromIsoDate, final Date toIsoDate) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall(
                "getDataTransfersByDestinationOnDate(" + destinationName + "," + fromIsoDate + "," + toIsoDate + ")");
        return monitor.done(
                ecpds.getDataTransfersByDestinationOnDate(master.dataCache, destinationName, fromIsoDate, toIsoDate));
    }

    /**
     * Gets the data transfers by destination on transmission date.
     *
     * @param destinationName
     *            the destination name
     * @param fromIsoDate
     *            the from iso date
     * @param toIsoDate
     *            the to iso date
     *
     * @return the data transfers by destination on transmission date
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Collection<DataTransfer> getDataTransfersByDestinationOnTransmissionDate(final String destinationName,
            final Date fromIsoDate, final Date toIsoDate) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getDataTransfersByDestinationOnTransmissionDate(" + destinationName + ","
                + fromIsoDate + "," + toIsoDate + ")");
        return monitor.done(ecpds.getDataTransfersByDestinationOnTransmissionDate(master.dataCache, destinationName,
                fromIsoDate, toIsoDate));
    }

    /**
     * Gets the bad data transfers by destination.
     *
     * @param destinationName
     *            the destination name
     *
     * @return the bad data transfers by destination
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Collection<DataTransfer> getBadDataTransfersByDestination(final String destinationName)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getBadDataTransfersByDestination(" + destinationName + ")");
        return monitor.done(ecpds.getBadDataTransfersByDestination(master.dataCache, destinationName));
    }

    @Override
    public Collection<DataTransfer> getSortedBadDataTransfersByDestination(final String destinationName,
            final DataBaseCursor cursor) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getSortedBadDataTransfersByDestination(" + destinationName + ")");
        return monitor.done(ecpds.getSortedBadDataTransfersByDestination(master.dataCache, destinationName, cursor));
    }

    @Override
    public Collection<DataTransfer> getSortedBadDataTransfers(final DataBaseCursor cursor)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getSortedBadDataTransfers(" + cursor + ")");
        return monitor.done(ecpds.getSortedBadDataTransfers(master.dataCache, cursor));
    }

    /**
     * Gets the bad data transfers by destination count.
     *
     * @param destinationName
     *            the destination name
     *
     * @return the bad data transfers by destination count
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public int getBadDataTransfersByDestinationCount(final String destinationName)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getBadDataTransfersByDestinationCount(" + destinationName + ")");
        return monitor.done(ecpds.getBadDataTransfersByDestinationCount(destinationName));
    }

    /**
     * Gets the transfer history by destination on product date.
     *
     * @param destinationName
     *            the destination name
     * @param fromIsoDate
     *            the from iso date
     * @param toIsoDate
     *            the to iso date
     * @param cursor
     *            the cursor
     *
     * @return the transfer history by destination on product date
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Collection<TransferHistory> getTransferHistoryByDestinationOnProductDate(final String destinationName,
            final Date fromIsoDate, final Date toIsoDate, final boolean afterScheduleTime, final DataBaseCursor cursor)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getTransferHistoryByDestinationOnProductDate(" + destinationName + ","
                + fromIsoDate + "," + toIsoDate + ")");
        return monitor.done(ecpds.getSortedTransferHistoryByDestinationOnProductDate(destinationName, fromIsoDate,
                toIsoDate, afterScheduleTime, cursor));
    }

    /**
     * Gets the transfer history by destination on history date.
     *
     * @param destinationName
     *            the destination name
     * @param fromIsoDate
     *            the from iso date
     * @param toIsoDate
     *            the to iso date
     * @param cursor
     *            the cursor
     *
     * @return the transfer history by destination on history date
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Collection<TransferHistory> getTransferHistoryByDestinationOnHistoryDate(final String destinationName,
            final Date fromIsoDate, final Date toIsoDate, final boolean afterScheduleTime, final DataBaseCursor cursor)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getTransferHistoryByDestinationOnHistoryDate(" + destinationName + ","
                + fromIsoDate + "," + toIsoDate + ")");
        return monitor.done(ecpds.getSortedTransferHistoryByDestinationOnHistoryDate(destinationName, fromIsoDate,
                toIsoDate, afterScheduleTime, cursor));
    }

    /**
     * Gets the allowed ec users by host name.
     *
     * @param hostName
     *            the host name
     *
     * @return the allowed ec users by host name
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Collection<ECUser> getAllowedEcUsersByHostName(final String hostName)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getAllowedEcUsersByHostName(" + hostName + ")");
        return monitor.done(ecpds.getAllowedEcUsersByHostName(hostName));
    }

    /**
     * Gets the traffic by destination name.
     *
     * @param destinationName
     *            the destination name
     *
     * @return the traffic by destination name
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Collection<Traffic> getTrafficByDestinationName(final String destinationName)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getTrafficByDestinationName(" + destinationName + ")");
        final var trafficList = ecpds.getTrafficByDestinationName(destinationName);
        return monitor.done(trafficList);
    }

    /**
     * {@inheritDoc}
     *
     * Gets all traffic aggregated across all destinations.
     */
    @Override
    public Collection<Traffic> getAllTraffic() throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getAllTraffic()");
        return monitor.done(ecpds.getAllTraffic());
    }

    @Override
    public List<AiApiTraffic> getAllAiApiTraffic() throws DataBaseException {
        return ecpds.getAllAiApiTraffic();
    }

    @Override
    public List<AiApiTraffic> getAiApiTrafficByUser(final String userId) throws DataBaseException {
        return ecpds.getAiApiTrafficByUser(userId);
    }

    @Override
    public List<PortalTraffic> getAllPortalTraffic() throws DataBaseException {
        return ecpds.getAllPortalTraffic();
    }

    @Override
    public List<PortalTraffic> getPortalTrafficByUser(final String userId) throws DataBaseException {
        return ecpds.getPortalTrafficByUser(userId);
    }

    @Override
    public List<PortalTraffic> getRecentPortalTrafficByUser(final String userId, final int hours)
            throws DataBaseException {
        return ecpds.getRecentPortalTrafficByUser(userId, hours);
    }

    /**
     * {@inheritDoc}
     *
     * Gets the destination counts by host.
     */
    @Override
    public Map<String, Integer> getDestinationCountsByHost() throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getDestinationCountsByHost()");
        return monitor.done(ecpds.getDestinationCountsByHost());
    }

    /**
     * {@inheritDoc}
     *
     * Gets the destination names by host.
     */
    @Override
    public Map<String, List<String>> getDestinationNamesByHost() throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getDestinationNamesByHost()");
        return monitor.done(ecpds.getDestinationNamesByHost());
    }

    /**
     * Gets the change log by key.
     *
     * @param keyName
     *            the key name
     * @param keyValue
     *            the key value
     *
     * @return the change log by key
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Collection<ChangeLog> getChangeLogByKey(final String keyName, final String keyValue)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getChangeLogByKey(" + keyName + "," + keyValue + ")");
        final var changeLogList = ecpds.getChangeLogByKey(keyName, keyValue);
        return monitor.done(changeLogList);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<Feedback> getFeedbackList() throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getFeedbackList()");
        return monitor.done(ecpds.getFeedbackList());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean hasUnreviewedFeedback() throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("hasUnreviewedFeedback()");
        return monitor.done(ecpds.hasUnreviewedFeedback());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean tryInsertFeedback(final Feedback feedback) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("tryInsertFeedback()");
        return monitor.done(ecpds.tryInsertFeedback(feedback));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void removeFeedback(final Feedback feedback) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("removeFeedback(" + feedback.getId() + ")");
        ecpds.removeFeedback(feedback);
        monitor.done();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void markFeedbackReviewed(final Feedback feedback) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("markFeedbackReviewed(" + feedback.getId() + ")");
        ecpds.markFeedbackReviewed(feedback);
        monitor.done();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void removeAllReviewedFeedback() throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("removeAllReviewedFeedback()");
        ecpds.removeAllReviewedFeedback();
        monitor.done();
    }

    @Override
    public void removeAllFeedback() throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("removeAllFeedback()");
        ecpds.removeAllFeedback();
        monitor.done();
    }

    /**
     * Gets the data file.
     *
     * @param dataFileId
     *            the data file id
     *
     * @return the data file
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public DataFile getDataFile(final long dataFileId) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getDataFile(" + dataFileId + ")");
        return monitor.done(ecpds.getDataFile(dataFileId));
    }

    /**
     * Gets the transfer group.
     *
     * @param name
     *            the name
     *
     * @return the transfer group
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public TransferGroup getTransferGroup(final String name) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getTransferGroup(" + name + ")");
        return monitor.done(ecpds.getTransferGroup(name));
    }

    /**
     * Gets the metadata attribute.
     *
     * @param name
     *            the name
     *
     * @return the metadata attribute
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public MetadataAttribute getMetadataAttribute(final String name) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getMetadataAttribute(" + name + ")");
        return monitor.done(ecpds.getMetadataAttribute(name));
    }

    /**
     * Gets the metadata attribute array.
     *
     * @return the metadata attribute array
     *
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public MetadataAttribute[] getMetadataAttributeArray() throws RemoteException {
        final var monitor = new MonitorCall("getMetadataAttributeArray()");
        return monitor.done(ecpds.getMetadataAttributeArray());
    }

    /**
     * Gets the cat url array.
     *
     * @return the cat url array
     *
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public CatUrl[] getCatUrlArray() throws RemoteException {
        final var monitor = new MonitorCall("getCatUrlArray()");
        return monitor.done(ecpds.getCatUrlArray());
    }

    /**
     * Gets the transfer group array.
     *
     * @return the transfer group array
     *
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public TransferGroup[] getTransferGroupArray() throws RemoteException {
        final var monitor = new MonitorCall("getTransferGroupArray()");
        final List<TransferGroup> groups = new ArrayList<>();
        final var defaultGroup = Cnf.at("Server", "defaultTransferGroup");
        for (final TransferGroup group : ecpds.getTransferGroupArray()) {
            if (defaultGroup != null && defaultGroup.equals(group.getName())) {
                groups.add(0, group);
            } else {
                groups.add(group);
            }
        }
        return monitor.done(groups.toArray(new TransferGroup[groups.size()]));
    }

    /**
     * Gets the transfer server.
     *
     * @param name
     *            the name
     *
     * @return the transfer server
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public TransferServer getTransferServer(final String name) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getTransferServer(" + name + ")");
        final var mover = ecpds.getTransferServer(name);
        mover.setLastUpdate(master.lastUpdateForClientInterface(name, "DataMover"));
        return monitor.done(mover);
    }

    /**
     * Gets the transfer server array.
     *
     * @return the transfer server array
     *
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public TransferServer[] getTransferServerArray() throws RemoteException {
        final var monitor = new MonitorCall("getTransferServerArray()");
        final var movers = ecpds.getTransferServerArray();
        for (final TransferServer mover : movers) {
            mover.setLastUpdate(master.lastUpdateForClientInterface(mover.getName(), "DataMover"));
        }
        return monitor.done(movers);
    }

    /**
     * Gets the EC user.
     *
     * @param name
     *            the name
     *
     * @return the EC user
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public ECUser getECUser(final String name) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getECUser(" + name + ")");
        return monitor.done(ecpds.getECUser(name));
    }

    /**
     * Gets the incoming policy.
     *
     * @param name
     *            the name
     *
     * @return the incoming policy
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public IncomingPolicy getIncomingPolicy(final String name) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getIncomingPolicy(" + name + ")");
        return monitor.done(ecpds.getIncomingPolicy(name));
    }

    /**
     * Gets the operation.
     *
     * @param name
     *            the name
     *
     * @return the operation
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Operation getOperation(final String name) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getOperation(" + name + ")");
        return monitor.done(ecpds.getOperation(name));
    }

    /**
     * With incoming connections.
     *
     * @param user
     *            the user
     *
     * @return the incoming user
     *
     * @throws DataBaseException
     *             the data base exception
     */
    private IncomingUser withIncomingConnections(final IncomingUser user) throws DataBaseException {
        user.addConnections(master.getIncomingConnections().get(user.getId()));
        return user;
    }

    /**
     * With incoming connections.
     *
     * @param users
     *            the users
     *
     * @return the incoming user[]
     *
     * @throws DataBaseException
     *             the data base exception
     */
    private IncomingUser[] withIncomingConnections(final IncomingUser[] users) throws DataBaseException {
        final var connections = master.getIncomingConnections();
        for (final IncomingUser incomingUser : users) {
            incomingUser.addConnections(connections.get(incomingUser.getId()));
        }
        return users;
    }

    /**
     * Gets the incoming user.
     *
     * @param name
     *            the name
     *
     * @return the incoming user
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public IncomingUser getIncomingUser(final String name) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getIncomingUser(" + name + ")");
        return monitor.done(withIncomingConnections(ecpds.getIncomingUser(name)).withoutCredentials());
    }

    /**
     * Gets the incoming user array.
     *
     * @return the incoming user array
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public IncomingUser[] getIncomingUserArray() throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getIncomingUserArray()");
        return monitor.done(java.util.Arrays.stream(withIncomingConnections(ecpds.getIncomingUserArray()))
                .map(IncomingUser::withoutCredentials).toArray(IncomingUser[]::new));
    }

    @Override
    public ApiClient getApiClient(final String id) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getApiClient(" + id + ")");
        return monitor.done(ecpds.getApiClient(id));
    }

    @Override
    public ApiClient[] getApiClientArray() throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getApiClientArray()");
        return monitor.done(ecpds.getApiClientArray());
    }

    @Override
    public ApiPermission[] getApiPermissionsForClient(final String clientId) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getApiPermissionsForClient(" + clientId + ")");
        return monitor.done(ecpds.getApiPermissionsForClient(clientId));
    }

    @Override
    public void checkApiPermission(final String userNameAndPassword, final String service) throws DataBaseException {
        checkUser(userNameAndPassword, service);
    }

    @Override
    public boolean hasApiPermission(final String userNameAndPassword, final String service) throws DataBaseException {
        try {
            checkUser(userNameAndPassword, service);
            return true;
        } catch (final DataBaseException e) {
            return false;
        }
    }

    @Override
    public void addApiEvent(final ApiEvent event) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("addApiEvent()");
        ecpds.insert(event, false);
        monitor.done();
    }

    @Override
    public Collection<ApiEvent> getApiEventsFiltered(final String clientId, final java.util.Date date,
            final String search, final DataBaseCursor cursor) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getApiEventsFiltered()");
        return monitor.done(ecpds.getApiEventsFiltered(clientId, date, search, cursor));
    }

    /**
     * Gets the operation array.
     *
     * @return the operation array
     *
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Operation[] getOperationArray() throws RemoteException {
        final var monitor = new MonitorCall("getOperationArray()");
        return monitor.done(ecpds.getOperationArray());
    }

    /**
     * Gets the incoming users for incoming policy.
     *
     * @param policyId
     *            the policy id
     *
     * @return the incoming users for incoming policy
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public IncomingUser[] getIncomingUsersForIncomingPolicy(final String policyId)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getIncomingUsersForIncomingPolicy(" + policyId + ")");
        return monitor.done(java.util.Arrays.stream(ecpds.getIncomingUsersForIncomingPolicy(policyId))
                .map(IncomingUser::withoutCredentials).toArray(IncomingUser[]::new));
    }

    /**
     * {@inheritDoc}
     *
     * Gets the incoming users for destination.
     */
    @Override
    public IncomingUser[] getIncomingUsersForDestination(final String destinationName)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getIncomingUsersForDestination(" + destinationName + ")");
        return monitor.done(java.util.Arrays.stream(ecpds.getIncomingUsersForDestination(destinationName))
                .map(IncomingUser::withoutCredentials).toArray(IncomingUser[]::new));
    }

    /**
     * Gets the incoming policies for incoming user.
     *
     * @param userId
     *            the user id
     *
     * @return the incoming policies for incoming user
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public IncomingPolicy[] getIncomingPoliciesForIncomingUser(final String userId)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getIncomingPoliciesForIncomingUser(" + userId + ")");
        return monitor.done(ecpds.getIncomingPoliciesForIncomingUser(userId));
    }

    /**
     * Gets the operations for incoming user.
     *
     * @param userId
     *            the user id
     *
     * @return the operations for incoming user
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Operation[] getOperationsForIncomingUser(final String userId) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getOperationsForIncomingUser(" + userId + ")");
        return monitor.done(ecpds.getOperationsForIncomingUser(userId));
    }

    /**
     * Gets the destinations for incoming user.
     *
     * @param userId
     *            the user id
     *
     * @return the destinations for incoming user
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Destination[] getDestinationsForIncomingUser(final String userId) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getDestinationsForIncomingUser(" + userId + ")");
        return monitor.done(ecpds.getDestinationsForIncomingUser(userId));
    }

    /**
     * Gets the destinations for incoming policy.
     *
     * @param policyId
     *            the policy id
     *
     * @return the destinations for incoming policy
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Destination[] getDestinationsForIncomingPolicy(final String policyId)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getDestinationsForIncomingPolicy(" + policyId + ")");
        return monitor.done(ecpds.getDestinationsForIncomingPolicy(policyId));
    }

    /**
     * Gets the destination.
     *
     * @param name
     *            the name
     * @param useCache
     *            the use cache
     *
     * @return the destination
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Destination getDestination(final String name, final boolean useCache)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getDestination(" + name + "," + useCache + ")");
        return monitor.done(ecpds.getDestination(name));
    }

    /**
     * Gets the EC user array.
     *
     * @return the EC user array
     *
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public ECUser[] getECUserArray() throws RemoteException {
        final var monitor = new MonitorCall("getECUserArray()");
        return monitor.done(ecpds.getECUserArray());
    }

    /**
     * Gets the incoming policy array.
     *
     * @return the incoming policy array
     *
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public IncomingPolicy[] getIncomingPolicyArray() throws RemoteException {
        final var monitor = new MonitorCall("getIncomingPolicyArray()");
        return monitor.done(ecpds.getIncomingPolicyArray());
    }

    /**
     * Gets the country.
     *
     * @param iso
     *            the iso
     *
     * @return the country
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Country getCountry(final String iso) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getCountry(" + iso + ")");
        return monitor.done(ecpds.getCountry(iso));
    }

    /**
     * Gets the country array.
     *
     * @return the country array
     *
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Country[] getCountryArray() throws RemoteException {
        final var monitor = new MonitorCall("getCountryArray()");
        return monitor.done(ecpds.getCountryArray());
    }

    /**
     * Gets the data transfer.
     *
     * @param dataTransferId
     *            the data transfer id
     *
     * @return the data transfer
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public DataTransfer getDataTransfer(final long dataTransferId) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getDataTransfer(" + dataTransferId + ")");
        final var transfer = master.getDataTransferFromCache(dataTransferId);
        return monitor.done(transfer != null ? transfer : ecpds.getDataTransfer(dataTransferId));
    }

    @Override
    public String getDataTransferDestinationById(final long dataTransferId) throws DataBaseException, RemoteException {
        return ecpds.getDataTransferDestinationById(dataTransferId);
    }

    @Override
    public Map<Long, String> getDataTransferDestinationsByIds(final long[] dataTransferIds)
            throws DataBaseException, RemoteException {
        return ecpds.getDataTransferDestinationsByIds(dataTransferIds);
    }

    /**
     * Gets the destination array.
     *
     * @return the destination array
     *
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Destination[] getDestinationArray() throws RemoteException {
        final var monitor = new MonitorCall("getDestinationArray()");
        return monitor.done(ecpds.getDestinationArray());
    }

    /**
     * Gets the destination array.
     *
     * @param monitored
     *            the monitored
     *
     * @return the destination array
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Destination[] getDestinationArray(final boolean monitored) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getDestinationArray()");
        return monitor.done(ecpds.getDestinationArray(monitored));
    }

    /**
     * Gets the destination names and comments.
     *
     * @return the destination names and comments
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Set<Map.Entry<String, String>> getDestinationNamesAndComments() throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getDestinationNamesAndComments()");
        return monitor.done(ecpds.getDestinationNamesAndComments());
    }

    /**
     * Gets the destination EC user.
     *
     * @param destinationName
     *            the destination name
     * @param ecuserName
     *            the ecuser name
     *
     * @return the destination EC user
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public DestinationECUser getDestinationECUser(final String destinationName, final String ecuserName)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getDestinationECUser(" + destinationName + "," + ecuserName + ")");
        return monitor.done(ecpds.getDestinationECUser(destinationName, ecuserName));
    }

    /**
     * Gets the association.
     *
     * @param destinationName
     *            the destination name
     * @param hostName
     *            the host name
     *
     * @return the association
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Association getAssociation(final String destinationName, final String hostName)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getAssociation(" + destinationName + "," + hostName + ")");
        return monitor.done(ecpds.getAssociation(destinationName, hostName));
    }

    /**
     * Gets the policy association.
     *
     * @param destinationName
     *            the destination name
     * @param policyId
     *            the policy id
     *
     * @return the policy association
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public PolicyAssociation getPolicyAssociation(final String destinationName, final String policyId)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getPolicyAssociation(" + destinationName + "," + policyId + ")");
        return monitor.done(ecpds.getPolicyAssociation(destinationName, policyId));
    }

    /**
     * Gets the alias.
     *
     * @param desName
     *            the des name
     * @param destinationName
     *            the destination name
     *
     * @return the alias
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Alias getAlias(final String desName, final String destinationName)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getAlias(" + desName + "," + destinationName + ")");
        return monitor.done(ecpds.getAlias(desName, destinationName));
    }

    /**
     * Gets the ectrans module.
     *
     * @param name
     *            the name
     *
     * @return the ectrans module
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public ECtransModule getECtransModule(final String name) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getECtransModule(" + name + ")");
        return monitor.done(ecpds.getECtransModule(name));
    }

    /**
     * Gets the ectrans module array.
     *
     * @return the ectrans module array
     *
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public ECtransModule[] getECtransModuleArray() throws RemoteException {
        final var monitor = new MonitorCall("getECtransModuleArray()");
        return monitor.done(ecpds.getECtransModuleArray());
    }

    private static GeoIpResult cloudLocation(final double latitude, final double longitude, final String description,
            final String continent, final String country, final String city) {
        return new GeoIpResult(latitude, longitude, description, continent, country, city);
    }

    static GeoIpResult resolveConfiguredGeoLocation(final ECpdsBase database, final Host host) {
        try {
            var transferMethod = host.getTransferMethod();
            if (transferMethod == null) {
                transferMethod = database.getTransferMethodObject(host.getTransferMethodName());
            }
            if (transferMethod == null) {
                return null;
            }
            final var moduleDefinition = database.getECtransModuleObject(transferMethod.getECtransModuleName());
            if (moduleDefinition == null) {
                return null;
            }
            final var moduleClass = moduleDefinition.getClasse();
            // Only instantiate the built-in modules with configuration-only hooks. Third-party constructors are
            // arbitrary code and may perform work even though they are never connected here.
            if (!"ecmwf.common.ectrans.module.AmazonS3Module".equals(moduleClass)
                    && !"ecmwf.common.ectrans.module.GcsModule".equals(moduleClass)
                    && !"ecmwf.common.ectrans.module.AzureModule".equals(moduleClass)) {
                return null;
            }
            if (isNotEmpty(moduleDefinition.getArchive())) {
                return null;
            }
            final TransferModule module = RemoteProvider.createTransferModule(moduleDefinition);
            final var setup = new ECtransSetup(moduleDefinition.getName(), host.getData());
            final GeoLocationHint hint = module.getGeoLocationHint(setup);
            if (hint == null || isEmpty(hint.provider()) || isEmpty(hint.region())) {
                return null;
            }
            final var key = hint.provider().trim().toLowerCase(Locale.ROOT) + ":"
                    + hint.region().trim().toLowerCase(Locale.ROOT);
            final var region = CLOUD_REGIONS.get(key);
            if (region != null) {
                return region;
            }
            return isNotEmpty(hint.lookupHost()) ? resolveGeoIp(hint.lookupHost()) : null;
        } catch (final Exception e) {
            _log.debug("Unable to resolve configured cloud region for host {}: {}", host.getName(), e.getMessage());
            return null;
        }
    }

    /** Transfer method name to its module class, so the map does not query the database for every host. */
    private static final Cache<String, String> MODULE_CLASS_CACHE = CacheBuilder.newBuilder().maximumSize(500)
            .expireAfterWrite(5, TimeUnit.MINUTES).build();

    /**
     * Identifies hosts that are certainly served by the public Amazon, Google or Microsoft cloud. Custom endpoints (an
     * explicit URL, or a host name outside the provider's domains) are not reported, so S3-compatible services such as
     * MinIO or Ceph never get a provider icon.
     *
     * @param database
     *            the database
     * @param host
     *            the host
     *
     * @return {@code aws}, {@code gcs}, {@code azure} or an empty string
     */
    static String resolveCloudProvider(final ECpdsBase database, final Host host) {
        try {
            final var methodName = host.getTransferMethodName();
            if (isEmpty(methodName)) {
                return "";
            }
            var moduleClass = MODULE_CLASS_CACHE.getIfPresent(methodName);
            if (moduleClass == null) {
                final var transferMethod = database.getTransferMethodObject(methodName);
                final var moduleDefinition = transferMethod != null
                        ? database.getECtransModuleObject(transferMethod.getECtransModuleName()) : null;
                // Custom archives may replace a built-in class, so they are never trusted.
                moduleClass = moduleDefinition == null || isNotEmpty(moduleDefinition.getArchive()) ? ""
                        : moduleDefinition.getClasse();
                MODULE_CLASS_CACHE.put(methodName, moduleClass == null ? "" : moduleClass);
            }
            final var address = normalizeGeoAddress(host.getHost());
            final var setup = new ECtransSetup(methodName, host.getData());
            return switch (moduleClass) {
            case "ecmwf.common.ectrans.module.AmazonS3Module" -> isEmpty(setup.getString(ECtransOptions.HOST_S3_URL))
                    && (address.endsWith(".amazonaws.com") || address.endsWith(".amazonaws.com.cn")) ? "aws" : "";
            case "ecmwf.common.ectrans.module.GcsModule" ->
                    // Without gcs.url the SDK always talks to storage.googleapis.com.
                    isEmpty(setup.getString(ECtransOptions.HOST_GCS_URL)) ? "gcs" : "";
            case "ecmwf.common.ectrans.module.AzureModule" -> isEmpty(setup.getString(ECtransOptions.HOST_AZURE_URL))
                    && address.endsWith(".windows.net") ? "azure" : "";
            default -> "";
            };
        } catch (final Exception e) {
            _log.debug("Unable to determine cloud provider for host {}: {}", host.getName(), e.getMessage());
            return "";
        }
    }

    private GeoIpResult resolveConfiguredGeoLocation(final Host host) {
        return resolveConfiguredGeoLocation(ecpds, host);
    }

    static String normalizeGeoAddress(final String address) {
        if (address == null || address.isBlank()) {
            return "";
        }
        var value = address.trim();
        final var scheme = value.indexOf("://");
        if (scheme >= 0) {
            value = value.substring(scheme + 3);
        }
        final var slash = value.indexOf('/');
        if (slash >= 0) {
            value = value.substring(0, slash);
        }
        final var query = value.indexOf('?');
        if (query >= 0) {
            value = value.substring(0, query);
        }
        final var at = value.lastIndexOf('@');
        if (at >= 0) {
            value = value.substring(at + 1);
        }
        if (value.startsWith("[") && value.contains("]")) {
            value = value.substring(1, value.indexOf(']'));
        } else if (value.indexOf(':') == value.lastIndexOf(':') && value.indexOf(':') >= 0) {
            value = value.substring(0, value.indexOf(':'));
        }
        while (value.endsWith(".")) {
            value = value.substring(0, value.length() - 1);
        }
        return value.toLowerCase(Locale.ROOT);
    }

    /**
     * Gets the host.
     *
     * @param name
     *            the name
     *
     * @return the host
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Host getHost(final String name) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getHost(" + name + ")");
        final var host = ecpds.getHostWithOutput(name);
        final var hostName = host.getHost();
        var hostLocation = host.getHostLocation();
        if (hostLocation == null) {
            hostLocation = new HostLocation();
            host.setHostLocation(hostLocation);
        }
        try {
            if (Boolean.TRUE.equals(host.getAutomaticLocation())) {
                final var cloudLocation = resolveConfiguredGeoLocation(host);
                if (cloudLocation != null && cloudLocation.latitude() != null && cloudLocation.longitude() != null) {
                    hostLocation.setLatitude(cloudLocation.latitude());
                    hostLocation.setLongitude(cloudLocation.longitude());
                    host.setGeoIpLocation(cloudLocation.description());
                } else {
                    // For ordinary hosts, the DB-stored coordinates remain authoritative.
                    final var latitude = hostLocation.getLatitude();
                    final var longitude = hostLocation.getLongitude();
                    if (latitude != null && longitude != null) {
                        // Use the stored IP (set by updateLocation) to get a rich description
                        // (city/country/continent). For forced IPs this is a config lookup only;
                        // for others the result is cached by IP so subsequent calls are free.
                        final var ip = hostLocation.getIp();
                        if (ip != null && !ip.isBlank()) {
                            var cached = GEOIP_CACHE.getIfPresent(ip);
                            if (cached == null) {
                                cached = resolveGeoIp(ip);
                                GEOIP_CACHE.put(ip, cached);
                            }
                            host.setGeoIpLocation(cached.description());
                        } else {
                            host.setGeoIpLocation(
                                    String.format(Locale.ROOT, "Coordinates: %.4f / %.4f", latitude, longitude));
                        }
                    } else {
                        // No DB value yet — use configured region before hostname-based GeoIP.
                        var cached = GEOIP_CACHE.getIfPresent(hostName);
                        if (cached == null) {
                            cached = resolveGeoIp(hostName);
                            GEOIP_CACHE.put(hostName, cached);
                        }
                        hostLocation.setLatitude(cached.latitude());
                        hostLocation.setLongitude(cached.longitude());
                        host.setGeoIpLocation(cached.description());
                    }
                }
            } else {
                // Manual location - do NOT use GeoIP
                final var latitude = hostLocation.getLatitude();
                final var longitude = hostLocation.getLongitude();
                if (latitude != null && longitude != null) {
                    host.setGeoIpLocation(String.format(Locale.ROOT, "Coordinates: %.4f / %.4f", latitude, longitude));
                } else {
                    host.setGeoIpLocation("No geolocation available");
                }
            }
        } catch (final Exception e) {
            _log.warn("Unable to determine geolocation for host: {}", hostName, e);
            host.setGeoIpLocation("No geolocation available");
            hostLocation.setLatitude(null);
            hostLocation.setLongitude(null);
        }
        return monitor.done(host);
    }

    /**
     * Gets the host array.
     *
     * @return the host array
     *
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Host[] getHostArray() throws RemoteException {
        final var monitor = new MonitorCall("getHostArray()");
        return monitor.done(ecpds.getHostArray(new HostComparator()));
    }

    @Override
    public List<HostMapData> getHostsForMap(final String label, final String filter, final String network,
            final String hostType, final String hostSearch) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall(
                "getHostsForMap(" + label + "," + filter + "," + network + "," + hostType + ")");
        final List<Host> rawHosts = ecpds.getHostsForMap(label, filter, network, hostType, hostSearch);

        final var cloudLocations = new java.util.HashMap<String, GeoIpResult>();
        // Resolve explicit cloud regions first. Ordinary hostnames still use the parallel GeoIP lookup.
        final var futures = new java.util.HashMap<String, CompletableFuture<GeoIpResult>>();
        for (final var host : rawHosts) {
            if (Boolean.TRUE.equals(host.getAutomaticLocation())) {
                final var cloudLocation = resolveConfiguredGeoLocation(host);
                if (cloudLocation != null) {
                    cloudLocations.put(host.getName(), cloudLocation);
                    continue;
                }
                final var loc = host.getHostLocation();
                if (loc == null || loc.getLatitude() == null || loc.getLongitude() == null) {
                    final var hostName = host.getHost();
                    if (hostName != null && !hostName.isBlank() && GEOIP_CACHE.getIfPresent(hostName) == null
                            && !futures.containsKey(hostName)) {
                        futures.put(hostName,
                                CompletableFuture.supplyAsync(() -> resolveGeoIp(hostName), GEOIP_EXECUTOR));
                    }
                }
            }
        }
        if (!futures.isEmpty()) {
            CompletableFuture.allOf(futures.values().toArray(new CompletableFuture[0])).join();
            futures.forEach((hostName, f) -> {
                try {
                    GEOIP_CACHE.put(hostName, f.get());
                } catch (final Exception ignored) {
                }
            });
        }

        final List<HostMapData> result = new ArrayList<>();
        for (final var host : rawHosts) {
            try {
                double lat;
                double lon;
                String geo;
                if (Boolean.TRUE.equals(host.getAutomaticLocation())) {
                    final var cloudLocation = cloudLocations.get(host.getName());
                    if (cloudLocation != null && cloudLocation.latitude() != null
                            && cloudLocation.longitude() != null) {
                        lat = cloudLocation.latitude();
                        lon = cloudLocation.longitude();
                        geo = cloudLocation.description();
                    } else {
                        // Prefer DB-stored coordinates for ordinary hosts; fall back to GeoIP when unset.
                        final var loc = host.getHostLocation();
                        if (loc != null && loc.getLatitude() != null && loc.getLongitude() != null) {
                            lat = loc.getLatitude();
                            lon = loc.getLongitude();
                            final var ip = loc.getIp();
                            if (ip != null && !ip.isBlank()) {
                                var cached = GEOIP_CACHE.getIfPresent(ip);
                                if (cached == null) {
                                    cached = resolveGeoIp(ip);
                                    GEOIP_CACHE.put(ip, cached);
                                }
                                geo = cached.description();
                            } else {
                                geo = String.format(Locale.ROOT, "Coordinates: %.4f / %.4f", lat, lon);
                            }
                        } else {
                            final var cached = GEOIP_CACHE.getIfPresent(host.getHost());
                            if (cached == null || cached.latitude() == null || cached.longitude() == null) {
                                continue;
                            }
                            lat = cached.latitude();
                            lon = cached.longitude();
                            geo = cached.description();
                        }
                    }
                } else {
                    final var loc = host.getHostLocation();
                    if (loc == null || loc.getLatitude() == null || loc.getLongitude() == null) {
                        continue;
                    }
                    lat = loc.getLatitude();
                    lon = loc.getLongitude();
                    geo = String.format(Locale.ROOT, "Coordinates: %.4f / %.4f", lat, lon);
                }
                if (lat == 0.0 && lon == 0.0) {
                    continue;
                }
                result.add(new HostMapData(_safeStr(host.getName()), _safeStr(host.getNickname()),
                        _safeStr(host.getHost()), _safeStr(host.getType()), host.getActive(), lat, lon, _safeStr(geo),
                        _safeStr(host.getNetworkName()), _safeStr(host.getTransferMethodName()),
                        _safeStr(host.getComment()), resolveCloudProvider(ecpds, host)));
            } catch (final Exception e) {
                _log.debug("Skipping host {} in map: {}", host.getName(), e.getMessage());
            }
        }
        return monitor.done(result);
    }

    @Override
    public List<GeoIpData> geoLocateIps(final List<String> ips) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("geoLocateIps(" + ips.size() + " IPs)");
        final var unique = ips.stream().filter(ip -> ip != null && !ip.isBlank()).distinct()
                .collect(Collectors.toList());
        final var cloudLocations = new java.util.HashMap<String, GeoIpResult>();
        for (final var host : ecpds.getHostArray(new HostComparator())) {
            if (!Boolean.TRUE.equals(host.getAutomaticLocation())) {
                continue;
            }
            final var location = resolveConfiguredGeoLocation(host);
            if (location != null) {
                cloudLocations.put(normalizeGeoAddress(host.getHost()), location);
                final var hostLocation = host.getHostLocation();
                if (hostLocation != null && hostLocation.getIp() != null) {
                    cloudLocations.put(normalizeGeoAddress(hostLocation.getIp()), location);
                }
            }
        }
        final var futures = new java.util.HashMap<String, CompletableFuture<GeoIpResult>>();
        for (final var ip : unique) {
            if (!cloudLocations.containsKey(normalizeGeoAddress(ip)) && GEOIP_CACHE.getIfPresent(ip) == null) {
                futures.put(ip, CompletableFuture.supplyAsync(() -> resolveGeoIp(ip), GEOIP_EXECUTOR));
            }
        }
        if (!futures.isEmpty()) {
            CompletableFuture.allOf(futures.values().toArray(new CompletableFuture[0])).join();
            futures.forEach((ip, f) -> {
                try {
                    GEOIP_CACHE.put(ip, f.get());
                } catch (final Exception ignored) {
                }
            });
        }
        final List<GeoIpData> result = new ArrayList<>();
        for (final var ip : ips) {
            if (ip == null || ip.isBlank()) {
                continue;
            }
            final var configured = cloudLocations.get(normalizeGeoAddress(ip));
            final var cached = configured != null ? configured : GEOIP_CACHE.getIfPresent(ip);
            if (cached != null) {
                result.add(new GeoIpData(ip, cached.latitude(), cached.longitude(), cached.description()));
            } else {
                result.add(new GeoIpData(ip, null, null, "No geolocation available"));
            }
        }
        return monitor.done(result);
    }

    static GeoIpResult resolveGeoIp(final String hostName) {
        // Before calling GeoIP2, check the [GeoIP] config section for a forced
        // location. Keys are "forced.<ip-or-prefix>" and values are:
        // "lat,long[,continent,country,city]"
        // The continent/country/city fields are optional but required for geoblocking.
        // The most specific (longest) matching prefix wins, so "forced.1.2.3.4"
        // takes precedence over "forced.1.2" for the address 1.2.3.4.
        final var geoIpConfig = Cnf.at("GeoIP");
        if (geoIpConfig != null) {
            String bestPrefix = null;
            String bestValue = null;
            for (final var entry : geoIpConfig.entrySet()) {
                final var key = entry.getKey();
                if (!key.startsWith("forced.")) {
                    continue;
                }
                final var prefix = key.substring("forced.".length());
                if (hostName.equals(prefix) || hostName.startsWith(prefix + ".")) {
                    if (bestPrefix == null || prefix.length() > bestPrefix.length()) {
                        bestPrefix = prefix;
                        bestValue = entry.getValue();
                    }
                }
            }
            if (bestValue != null) {
                try {
                    final var parts = bestValue.split(",", 5);
                    final var latitude = Double.parseDouble(parts[0].trim());
                    final var longitude = Double.parseDouble(parts[1].trim());
                    final var continent = parts.length > 2 && !parts[2].isBlank() ? parts[2].trim() : null;
                    final var country = parts.length > 3 && !parts[3].isBlank() ? parts[3].trim() : null;
                    final var city = parts.length > 4 && !parts[4].isBlank() ? parts[4].trim() : null;
                    final var textualLocation = Stream.of(city, country, continent).filter(Objects::nonNull)
                            .collect(Collectors.joining(" / "));
                    final var description = !textualLocation.isEmpty() ? textualLocation
                            : String.format(Locale.ROOT, "Coordinates: %.4f / %.4f", latitude, longitude);
                    _log.debug("GeoIP forced location for {} (prefix {}): {}", hostName, bestPrefix, description);
                    return new GeoIpResult(latitude, longitude, description, continent, country, city);
                } catch (final Exception e) {
                    _log.warn("GeoIP forced location for {} is invalid ({}): {}", hostName, bestValue, e.getMessage());
                }
            }
        }
        try {
            final var response = GeoIP2Helper.getCityResponse(hostName);
            if (response == null) {
                return new GeoIpResult(null, null, "No geolocation available", null, null, null);
            }
            final var continent = response.getContinent() != null ? response.getContinent().getName() : null;
            final var country = response.getCountry() != null ? response.getCountry().getIsoCode() : null;
            final var city = response.getCity() != null ? response.getCity().getName() : null;
            final var textualLocation = Stream.of(city, country, continent).filter(Objects::nonNull)
                    .filter(s -> !s.isBlank()).collect(Collectors.joining(" / "));
            final var locationData = response.getLocation();
            final var latitude = locationData != null ? locationData.getLatitude() : null;
            final var longitude = locationData != null ? locationData.getLongitude() : null;
            final String description = !textualLocation.isEmpty() ? textualLocation
                    : (latitude != null && longitude != null)
                            ? String.format(Locale.ROOT, "Coordinates: %.4f / %.4f", latitude, longitude)
                            : "No geolocation available";
            return new GeoIpResult(latitude, longitude, description, continent, country, city);
        } catch (final Exception e) {
            _log.warn("GeoIP lookup failed for {}: {}", hostName, e.getMessage());
            return new GeoIpResult(null, null, "No geolocation available", null, null, null);
        }
    }

    /**
     * Puts a resolved {@link GeoIpResult} directly into the GeoIP cache under the given key (typically an IP address).
     * Called by {@code MasterServer.updateLocation()} after a successful DB write so that subsequent calls to
     * {@code getHost()} and {@code getHostsForMap()} immediately see the updated description without waiting for the
     * cache TTL to expire.
     *
     * @param key
     *            the cache key (IP address)
     * @param result
     *            the resolved GeoIP result
     */
    static void updateGeoIpCache(final String key, final GeoIpResult result) {
        GEOIP_CACHE.put(key, result);
    }

    private static String _safeStr(final String value) {
        return value != null ? value : "";
    }

    /**
     * Gets the transfer method.
     *
     * @param name
     *            the name
     *
     * @return the transfer method
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public TransferMethod getTransferMethod(final String name) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getTransferMethod(" + name + ")");
        return monitor.done(ecpds.getTransferMethod(name));
    }

    /**
     * Gets the host EC user.
     *
     * @param ecuserName
     *            the ecuser name
     * @param hostName
     *            the host name
     *
     * @return the host EC user
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public HostECUser getHostECUser(final String ecuserName, final String hostName)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getHostECUser(" + ecuserName + "," + hostName + ")");
        return monitor.done(ecpds.getHostECUser(ecuserName, hostName));
    }

    /**
     * Gets the transfer history.
     *
     * @param transferHistoryId
     *            the transfer history id
     *
     * @return the transfer history
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public TransferHistory getTransferHistory(final long transferHistoryId) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getTransferHistory(" + transferHistoryId + ")");
        return monitor.done(ecpds.getTransferHistory(transferHistoryId));
    }

    /**
     * Gets the transfer method array.
     *
     * @return the transfer method array
     *
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public TransferMethod[] getTransferMethodArray() throws RemoteException {
        final var monitor = new MonitorCall("getTransferMethodArray()");
        return monitor.done(ecpds.getTransferMethodArray());
    }

    /**
     * Gets the category.
     *
     * @param id
     *            the id
     *
     * @return the category
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Category getCategory(final long id) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getCategory(" + id + ")");
        return monitor.done(ecpds.getCategory(id));
    }

    /**
     * Gets the category array.
     *
     * @return the category array
     *
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Category[] getCategoryArray() throws RemoteException {
        final var monitor = new MonitorCall("getCategoryArray()");
        return monitor.done(ecpds.getCategoryArray());
    }

    /**
     * Gets the cat url.
     *
     * @param categoryId
     *            the category id
     * @param urlName
     *            the url name
     *
     * @return the cat url
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public CatUrl getCatUrl(final long categoryId, final String urlName) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getCatUrl(" + categoryId + "," + urlName + ")");
        return monitor.done(ecpds.getCatUrl(categoryId, urlName));
    }

    /**
     * Gets the url array.
     *
     * @return the url array
     *
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Url[] getUrlArray() throws RemoteException {
        final var monitor = new MonitorCall("getUrlArray()");
        return monitor.done(ecpds.getUrlArray());
    }

    /**
     * Gets the url.
     *
     * @param name
     *            the name
     *
     * @return the url
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Url getUrl(final String name) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getUrl(" + name + ")");
        return monitor.done(ecpds.getUrl(name));
    }

    /**
     * Gets the web user.
     *
     * @param id
     *            the id
     *
     * @return the web user
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public WebUser getWebUser(final String id) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getWebUser(" + id + ")");
        return monitor.done(ecpds.getWebUser(id).withoutCredentials());
    }

    /**
     * Gets the web user array.
     *
     * @return the web user array
     *
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public WebUser[] getWebUserArray() throws RemoteException {
        final var monitor = new MonitorCall("getWebUserArray()");
        return monitor.done(java.util.Arrays.stream(ecpds.getWebUserArray()).map(WebUser::withoutCredentials)
                .toArray(WebUser[]::new));
    }

    /**
     * Gets the weu cat.
     *
     * @param categoryId
     *            the category id
     * @param webuserId
     *            the webuser id
     *
     * @return the weu cat
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public WeuCat getWeuCat(final long categoryId, final String webuserId) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getWeuCat(" + categoryId + "," + webuserId + ")");
        return monitor.done(ecpds.getWeuCat(categoryId, webuserId));
    }

    /**
     * Gets the users per category id.
     *
     * @param categoryId
     *            the category id
     *
     * @return the users per category id
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Collection<WebUser> getUsersPerCategoryId(final String categoryId)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getUsersPerCategoryId(" + categoryId + ")");
        return monitor.done(ecpds.getUsersPerCategoryId(categoryId).stream().map(WebUser::withoutCredentials).toList());
    }

    /**
     * Web user del. Delete an existing web (admin console) user.
     *
     * @param user
     *            the user
     * @param id
     *            the id
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public void webUserDel(final String user, final String id) throws DataBaseException, RemoteException {
        checkUser(user, "webUserDel");
        final var monitor = new MonitorCall("webUserDel(" + user + "," + id + ")");
        final var webUser = ecpds.getWebUserObject(id);
        if (webUser == null) {
            throw new DataBaseException("User " + id + " not found");
        }
        ecpds.removeWebUser(webUser);
        monitor.done();
    }

    /**
     * Web user add. Create or update a web (admin console) user. Does not grant any ACL category - a fresh user cannot
     * access anything behind the console's Category/Resource ACL until an administrator assigns one via
     * {@code /do/user/user}.
     *
     * @param user
     *            the user
     * @param id
     *            the id
     * @param password
     *            the password
     * @param name
     *            the common name
     * @param active
     *            whether the user should be active; {@code null} or empty keeps the default (inactive) on creation, or
     *            leaves it unchanged on update
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public void webUserAdd(final String user, final String id, final String password, final String name,
            final String active) throws DataBaseException, RemoteException {
        checkUser(user, "webUserAdd");
        final var monitor = new MonitorCall("webUserAdd(" + id + ")");
        // Let's check if it is a valid user-id?
        if (!Format.isValidId(id, ".")) {
            throw new DataBaseException("Userid " + id + " not valid (only letters, digits and '.' are allowed)");
        }
        var webUser = ecpds.getWebUserObject(id);
        if (webUser == null) {
            // It does not exists yet so we create it with all the default values!
            if (password == null || password.isEmpty()) {
                throw new DataBaseException("Password is required to create user " + id);
            }
            webUser = new WebUser();
            webUser.setId(id);
            webUser.setPassword(password);
            webUser.setName(name);
            // It is not active yet by default, unless explicitly requested!
            webUser.setActive(active != null && !active.isEmpty() && Boolean.parseBoolean(active));
        } else {
            // We just update the info!
            if (password != null) {
                webUser.setPassword(password);
            }
            if (name != null) {
                webUser.setName(name);
            }
            if (active != null && !active.isEmpty()) {
                webUser.setActive(active);
            }
        }
        try {
            master.saveWebUser(webUser);
        } catch (final MasterException e) {
            throw new DataBaseException("saveWebUser", e);
        }
        monitor.done();
    }

    /**
     * Web user add 2. Create a new web (admin console) user with a generated password. Fails if the id already exists.
     * Does not grant any ACL category (see {@link #webUserAdd}).
     *
     * @param user
     *            the user
     * @param id
     *            the id
     * @param name
     *            the common name
     * @param active
     *            whether the user should be active; {@code null} or empty defaults to {@code false}
     *
     * @return the generated password
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public String webUserAdd2(final String user, final String id, final String name, final String active)
            throws DataBaseException, RemoteException {
        checkUser(user, "webUserAdd2");
        final var monitor = new MonitorCall("webUserAdd2(" + id + ")");
        // Let's check if it is a valid user-id?
        if (!Format.isValidId(id, ".")) {
            throw new DataBaseException("Userid " + id + " not valid (only letters, digits and '.' are allowed)");
        }
        if (ecpds.getWebUserObject(id) != null) {
            throw new DataBaseException("Id " + id + " already exists");
        }
        // We generate a password!
        final var password = ecmwf.common.security.LocalPassword.generate();
        final var webUser = new WebUser();
        webUser.setId(id);
        webUser.setPassword(password);
        webUser.setName(name);
        // Not active yet by default, unless explicitly requested - unlike incomingUserAdd2, since an admin console
        // account carries a higher blast radius than a data-portal one, even though it holds no ACL category yet!
        webUser.setActive(active != null && !active.isEmpty() && Boolean.parseBoolean(active));
        try {
            master.saveWebUser(webUser);
        } catch (final MasterException e) {
            throw new DataBaseException("saveWebUser", e);
        }
        monitor.done();
        return password;
    }

    /**
     * Web user list. List all active web (admin console) users, optionally filtered by ACL category id.
     *
     * @param user
     *            the user
     * @param category
     *            the category id filter; {@code null} or empty lists every active web user
     *
     * @return the collection
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Collection<WebUser> webUserList(final String user, final String category)
            throws DataBaseException, RemoteException {
        checkUser(user, "webUserList");
        final var monitor = new MonitorCall("webUserList");
        final Collection<WebUser> candidates = category != null && !category.isEmpty()
                ? ecpds.getUsersPerCategoryId(category) : List.of(ecpds.getWebUserArray());
        final List<WebUser> result = new ArrayList<>();
        for (final WebUser webUser : candidates) {
            if (webUser != null && webUser.getActive()) {
                result.add(webUser.withoutCredentials());
            }
        }
        return monitor.done(result);
    }

    @Override
    public String[] manageHostPasswordGrants(final String credentials, final String user, final String destination,
            final ecmwf.common.database.HostPasswordGrantStore.Operation operation) throws DataBaseException {
        if (operation == null)
            throw new DataBaseException("Invalid grant operation");
        var success = false;
        try {
            final var result = ecpds.getHostPasswordGrantStore().forApi(credentials, user, destination, operation);
            success = true;
            if (operation != ecmwf.common.database.HostPasswordGrantStore.Operation.LIST)
                _log.info("Host password rotation grant {}: API client={}, user={}, destination={}", operation,
                        credentials.substring(0, credentials.indexOf(':')), user, destination);
            return result;
        } catch (final Exception e) {
            throw new DataBaseException("Host password grant operation failed");
        } finally {
            recordHostPasswordGrantApiEvent(credentials, operation.service(), success);
        }
    }

    private void recordHostPasswordGrantApiEvent(final String credentials, final String service,
            final boolean success) {
        final var separator = credentials == null ? -1 : credentials.indexOf(':');
        if (separator <= 0 || separator > 64)
            return;
        try {
            final var event = new ApiEvent();
            event.setClientId(credentials.substring(0, separator));
            event.setService(service);
            event.setDate(new java.sql.Timestamp(System.currentTimeMillis()));
            event.setSuccess(success);
            event.setMessage(success ? null : "Grant administration denied");
            ecpds.insert(event, false);
        } catch (final Exception e) {
            _log.warn("Failed to record rotation grant API event");
        }
    }

    /**
     * Allow checking if the user is allowed to use the ECPDS API service.
     *
     * @param userNameAndPassword
     *            the user name and password
     * @param service
     *            the service
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public static String sha256Hex(final String input) {
        return ApiClient.sha256Hex(input);
    }

    public static String generateSecret() {
        return ApiClient.generateSecret();
    }

    /**
     * On startup, reads all entries from the [API] Cnf group and inserts any that are not already present in the
     * database. The Cnf format is: clientId = plainSecret:permissionPattern After migration each client is managed
     * exclusively through the database; the Cnf entries are kept for reference but are no longer authoritative.
     */
    private void migrateApiClientsFromCnf() {
        final var keys = Cnf.keysAt("API");
        if (keys.isEmpty()) {
            return;
        }
        _log.info("ApiClient Cnf migration: {} entry/entries found in [API]", keys.size());
        var migrated = 0;
        for (final var clientId : keys) {
            final var value = Cnf.at("API", clientId, "").split(":", 2);
            if (value.length != 2 || value[0].isBlank() || value[1].isBlank()) {
                _log.warn("ApiClient Cnf migration: skipping malformed entry for '{}' (expected secret:pattern)",
                        clientId);
                continue;
            }
            final var plainSecret = value[0];
            final var pattern = value[1];
            try {
                final var existing = ecpds.getApiClientObject(clientId);
                if (existing != null) {
                    _log.debug("ApiClient Cnf migration: '{}' already in DB – skipping", clientId);
                    continue;
                }
                // Insert the client
                final var client = new ApiClient();
                client.setId(clientId);
                client.setSecretHash(ApiClient.sha256Hex(plainSecret));
                client.setComment("Migrated from Cnf [API] on startup");
                client.setActive(true);
                client.setCreated(new java.sql.Timestamp(System.currentTimeMillis()));
                ecpds.insert(client, true);
                // Insert the permission
                final var perm = new ApiPermission();
                perm.setClientId(clientId);
                perm.setPattern(pattern);
                ecpds.insert(perm, false);
                _log.info("ApiClient Cnf migration: inserted client '{}' with permission pattern '{}'", clientId,
                        pattern);
                migrated++;
            } catch (final Exception e) {
                _log.warn("ApiClient Cnf migration: failed to migrate '{}': {}", clientId, e.getMessage(), e);
            }
        }
        if (migrated > 0) {
            _log.info("ApiClient Cnf migration: {} client(s) migrated to DB. "
                    + "Consider removing them from [API] in the Cnf file.", migrated);
        } else {
            _log.info("ApiClient Cnf migration: all [API] entries already present in DB – nothing to do.");
        }
    }

    private void checkUser(final String userNameAndPassword, final String service) throws DataBaseException {
        final var credentials = userNameAndPassword == null ? new String[0] : userNameAndPassword.split(":");
        if (credentials.length == 2) {
            final var clientId = credentials[0];
            final var secret = credentials[1];
            try {
                final var client = ecpds.getApiClientObject(clientId);
                if (client != null) {
                    final var event = new ApiEvent();
                    event.setClientId(clientId);
                    event.setService(service == null ? "authenticate" : service);
                    event.setDate(new java.sql.Timestamp(System.currentTimeMillis()));
                    boolean authorized = false;
                    String message = null;
                    if (!client.getActive()) {
                        message = "Client disabled";
                    } else if (!sha256Hex(secret).equals(client.getSecretHash())) {
                        message = "Invalid credentials";
                    } else {
                        authorized = service == null;
                        if (!authorized) {
                            final var perms = ecpds.getApiPermissionsForClient(clientId);
                            for (final var p : perms) {
                                try {
                                    if (service.matches(p.getPattern())) {
                                        authorized = true;
                                        break;
                                    }
                                } catch (final PatternSyntaxException e) {
                                    _log.warn("Pattern matching {} -> {}", service, p.getPattern(), e);
                                }
                            }
                        }
                        if (!authorized) {
                            message = "Service not permitted";
                        }
                    }
                    event.setSuccess(authorized);
                    event.setMessage(message);
                    try {
                        ecpds.insert(event, false);
                    } catch (final Exception logEx) {
                        _log.warn("Failed to log API event", logEx);
                    }
                    if (authorized) {
                        try {
                            ecpds.touchApiClientLastUsed(clientId, System.currentTimeMillis());
                        } catch (final Exception updateEx) {
                            _log.warn("Failed to update ApiClient last used", updateEx);
                        }
                        return;
                    }
                    throw new DataBaseException("User not authorized: " + (message != null ? message : "denied"));
                }
            } catch (final DataBaseException rethrow) {
                throw rethrow;
            } catch (final Exception dbEx) {
                _log.warn("DB lookup failed for API client {}, falling back to Cnf", clientId, dbEx);
            }
            // Legacy fallback: check Cnf [API] section.
            // This path is only reached when the DB lookup fails (e.g. DB unreachable)
            // or the client was never migrated. Entries are migrated to DB at startup.
            final var permissions = Cnf.at("API", clientId, "").split(":");
            if (permissions.length == 2 && permissions[0].equals(secret)) {
                _log.warn("ApiClient '{}' authenticated via Cnf fallback – entry should be in DB, not in [API] config",
                        clientId);
                try {
                    if (service == null || service.matches(permissions[1])) {
                        return;
                    }
                } catch (final PatternSyntaxException e) {
                    _log.warn("Pattern matching {} -> {}", service, permissions[1], e);
                }
            }
        }
        throw new DataBaseException("User not authorized");
    }

    /**
     * Incoming user del. Deactivate an existing incoming user.
     *
     * @param user
     *            the user
     * @param id
     *            the id
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public void incomingUserDel(final String user, final String id) throws DataBaseException, RemoteException {
        checkUser(user, "incomingUserDel");
        final var monitor = new MonitorCall("incomingUserDel(" + user + "," + id + ")");
        final var incomingUser = ecpds.getIncomingUserObject(id);
        if (incomingUser == null) {
            throw new DataBaseException("User " + id + " not found");
        }
        ecpds.removeIncomingUser(incomingUser);
        ecpds.clearIncomingUserCache(id);
        monitor.done();
    }

    /**
     * Incoming user add. Create or update an incoming user (this is for the Web Services team).
     *
     * @param user
     *            the user
     * @param id
     *            the id
     * @param password
     *            the password
     * @param email
     *            the email
     * @param iso
     *            the iso
     * @param portalService
     *            the portal service mode ("standard-login", "open-access" or "self-service"); {@code null} or empty
     *            keeps the default ("standard-login") on creation, or leaves it unchanged on update
     * @param active
     *            whether the user should be active; {@code null} or empty keeps the default (inactive) on creation, or
     *            leaves it unchanged on update
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public void incomingUserAdd(final String user, final String id, final String password, final String email,
            final String iso, final String portalService, final String active)
            throws DataBaseException, RemoteException {
        checkUser(user, "incomingUserAdd");
        final var monitor = new MonitorCall("incomingUserAdd(" + id + ")");
        if (iso != null) {
            // Let's check if it is a valid country!
            final var country = ecpds.getCountryObject(iso);
            if (country == null) {
                throw new DataBaseException("Country " + iso + " not found");
            }
        }
        // Let's check if it is a valid user-id?
        if (id == null || id.isEmpty()) {
            throw new DataBaseException("Userid " + id + " not valid (empty)");
        }
        if (id.indexOf("-") != -1) {
            throw new DataBaseException("Userid " + id + " not valid (contains '-')");
        }
        // Let's check if it is a valid portal service mode!
        checkPortalService(portalService);
        var incomingUser = ecpds.getIncomingUserObject(id);
        if (incomingUser == null) {
            // It does not exists yet so we create it with all the default
            // values!
            incomingUser = new IncomingUser();
            // It is not active yet by default, unless explicitly requested; the call to add a
            // category can also activate a user!
            incomingUser.setActive(active != null && !active.isEmpty() && Boolean.parseBoolean(active));
            incomingUser.setSynchronized(false);
            incomingUser.setComment(email);
            incomingUser.setData(null);
            incomingUser.setId(id);
            incomingUser.setLastLogin(null);
            incomingUser.setLastLoginHost(null);
            incomingUser.setPassword(password);
            incomingUser.setIso(iso);
            if (portalService != null && !portalService.isEmpty()) {
                incomingUser.setPortalService(portalService);
            }
            ecpds.insert(incomingUser, false);
            // Now we give him the standard read permissions!
            ecpds.insert(new IncomingPermission(incomingUser, ecpds.getOperation("dir")), false);
            ecpds.insert(new IncomingPermission(incomingUser, ecpds.getOperation("get")), false);
            ecpds.insert(new IncomingPermission(incomingUser, ecpds.getOperation("mtime")), false);
            ecpds.insert(new IncomingPermission(incomingUser, ecpds.getOperation("size")), false);
        } else {
            // We just update the info!
            if (password != null) {
                incomingUser.setPassword(password);
            }
            if (email != null) {
                incomingUser.setComment(email);
            }
            if (iso != null) {
                incomingUser.setIso(iso);
            }
            if (portalService != null && !portalService.isEmpty()) {
                incomingUser.setPortalService(portalService);
            }
            if (active != null && !active.isEmpty()) {
                incomingUser.setActive(active);
            }
            ecpds.update(incomingUser);
        }
        monitor.done();
    }

    /** The valid values for the Portal Service field on an IncomingUser. */
    private static final List<String> PORTAL_SERVICES = List.of("standard-login", "open-access", "self-service");

    /**
     * Check portal service. Validates the (optional) portal service mode passed to the REST API.
     *
     * @param portalService
     *            the portal service
     *
     * @throws DataBaseException
     *             the data base exception
     */
    private static void checkPortalService(final String portalService) throws DataBaseException {
        if (portalService != null && !portalService.isEmpty() && !PORTAL_SERVICES.contains(portalService)) {
            throw new DataBaseException(
                    "Portal service " + portalService + " not valid (expected one of " + PORTAL_SERVICES + ")");
        }
    }

    /** Allow generating a temporary password. */
    private static final String AB = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";

    /**
     * Random string.
     *
     * @param len
     *            the len
     *
     * @return the string
     */
    private static String randomString(final int len) {
        final var sb = new StringBuilder(len);
        for (var i = 0; i < len; i++) {
            sb.append(AB.charAt(ThreadLocalRandom.current().nextInt(AB.length())));
        }
        return sb.toString();
    }

    /**
     * Incoming user add 2. Create or update an incoming user (this is for the CAMS Production team).
     *
     * @param user
     *            the user
     * @param id
     *            the id
     * @param email
     *            the email
     * @param iso
     *            the iso
     * @param portalService
     *            the portal service mode ("standard-login", "open-access" or "self-service"); {@code null} or empty
     *            defaults to "standard-login"
     * @param active
     *            whether the user should be active; {@code null} or empty defaults to {@code true}
     *
     * @return the string
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public String incomingUserAdd2(final String user, final String id, final String email, final String iso,
            final String portalService, final String active) throws DataBaseException, RemoteException {
        checkUser(user, "incomingUserAdd2");
        final var monitor = new MonitorCall("incomingUserAdd2(" + id + ")");
        // Let's check if it is a valid country!
        final var country = ecpds.getCountryObject(iso);
        if (country == null) {
            throw new DataBaseException("Country " + iso + " not found");
        }
        // Let's check if it is a valid user-id?
        if (!Format.isValidId(id, "_.")) {
            throw new DataBaseException("Userid " + id + " not valid (only letters, digits, '_' and '.' are allowed)");
        }
        // Let's check if it is a valid portal service mode!
        checkPortalService(portalService);
        // We generate a password!
        final var password = ecmwf.common.security.LocalPassword.generate();
        var incomingUser = ecpds.getIncomingUserObject(id);
        if (incomingUser != null) {
            // The id is already registered!
            throw incomingUser.getActive() ? new DataBaseException("Id " + id + " already exists (active)")
                    : new DataBaseException("Id " + id + " aready exists (inactive)");
        }
        // It does not exists yet so we create it!
        incomingUser = new IncomingUser();
        incomingUser.setActive(active == null || active.isEmpty() || Boolean.parseBoolean(active));
        incomingUser.setSynchronized(false);
        incomingUser.setComment(email);
        incomingUser.setData(null);
        incomingUser.setId(id);
        incomingUser.setLastLogin(null);
        incomingUser.setLastLoginHost(null);
        incomingUser.setPassword(password);
        incomingUser.setIso(iso);
        if (portalService != null && !portalService.isEmpty()) {
            incomingUser.setPortalService(portalService);
        }
        ecpds.insert(incomingUser, false);
        // Now we give him the standard read permissions!
        ecpds.insert(new IncomingPermission(incomingUser, ecpds.getOperation("dir")), false);
        ecpds.insert(new IncomingPermission(incomingUser, ecpds.getOperation("get")), false);
        ecpds.insert(new IncomingPermission(incomingUser, ecpds.getOperation("mtime")), false);
        ecpds.insert(new IncomingPermission(incomingUser, ecpds.getOperation("size")), false);
        monitor.done();
        return password;
    }

    public String selfRegisterUser(final String id, final String name, final String email, final String iso)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("selfRegisterUser(" + id + "," + email + ")");
        final var incomingUser = ecpds.getIncomingUserObject(id);
        if (incomingUser == null || !incomingUser.getActive()) {
            throw new DataBaseException("Data user '" + id + "' not found or not active");
        }
        if (!"self-service".equals(incomingUser.getPortalService())) {
            throw new DataBaseException("Data user '" + id + "' does not accept self-service registrations");
        }
        final var existing = ecpds.getPortalSubscriberByEmailAndUser(email, id);
        if (existing != null) {
            throw new DataBaseException(existing.getPsbActive() ? "Email '" + email + "' is already registered"
                    : "Email '" + email + "' is already registered (pending verification)");
        }
        final var password = randomString(12);
        final var token = randomString(32);
        final var sub = new PortalSubscriber();
        sub.setPsbInuId(id);
        sub.setPsbEmail(email);
        sub.setPsbName(name);
        sub.setPsbIso(iso);
        sub.setPsbPassword(password);
        sub.setPsbActive(false);
        sub.setPsbVerifyToken(token);
        sub.setPsbCreatedTime(System.currentTimeMillis());
        ecpds.insert(sub, false);
        return monitor.done(token);
    }

    public String verifyRegistrationToken(final String token, final boolean autoApproveDefault)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("verifyRegistrationToken");
        if (token == null || token.isBlank() || "VERIFIED".equals(token)) {
            return monitor.done("invalid");
        }
        final var sub = ecpds.getPortalSubscriberByToken(token);
        if (sub == null) {
            return monitor.done("invalid");
        }
        // Resolve autoApprove from per-user ECtrans property, falling back to the provided default
        var autoApprove = autoApproveDefault;
        try {
            final var inuId = sub.getPsbInuId();
            if (inuId != null && !inuId.isBlank()) {
                final var incomingUser = ecpds.getIncomingUser(inuId);
                if (incomingUser != null && incomingUser.getData() != null) {
                    final var setup = ECtransGroups.Module.USER_PORTAL.getECtransSetup(incomingUser.getData());
                    autoApprove = setup.getBoolean(ECtransOptions.USER_PORTAL_REGISTRATION_AUTO_APPROVE);
                }
            }
        } catch (final Exception ignored) {
            // fall back to autoApproveDefault
        }
        if (autoApprove) {
            sub.setPsbActive(true);
            sub.setPsbVerifyToken(null);
            ecpds.update(sub);
            return monitor
                    .done("activated:" + sub.getPsbEmail() + ":" + sub.getPsbPassword() + ":" + sub.getPsbInuId());
        }
        sub.setPsbVerifyToken("VERIFIED");
        ecpds.update(sub);
        return monitor.done("verified:" + sub.getPsbEmail() + ":" + sub.getPsbInuId());
    }

    /**
     * Incoming user list. List all active incoming users.
     *
     * @param user
     *            the user
     * @param destination
     *            the destination
     *
     * @return the collection
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Collection<IncomingUser> incomingUserList(final String user, final String destination)
            throws DataBaseException, RemoteException {
        checkUser(user, "incomingUserList");
        final var monitor = new MonitorCall("incomingUserList");
        final List<IncomingUser> result = new ArrayList<>();
        if (isNotEmpty(destination)) {
            // Let's check if it is a valid Destination!
            if (ecpds.getDestinationObject(destination) == null) {
                throw new DataBaseException("Destination " + destination + " not found");
            }
            // We select the incoming users by destination!
            for (final IncomingAssociation association : ecpds.getIncomingAssociationArray()) {
                if (association.getDestinationName().equals(destination)) {
                    final var incomingUser = association.getIncomingUser();
                    if (incomingUser != null && incomingUser.getActive()) {
                        result.add(incomingUser.withoutCredentials());
                    }
                }
            }
        } else {
            // We take all the incoming users!
            for (final IncomingUser incomingUser : withIncomingConnections(ecpds.getIncomingUserArray())) {
                if (incomingUser != null && incomingUser.getActive()) {
                    result.add(incomingUser.withoutCredentials());
                }
            }
        }
        return monitor.done(result);
    }

    /**
     * Incoming category add.
     *
     * Activate a user if it is associated with an ECPDS category. If there is no ECPDS category then the user is
     * deactivated.
     *
     * @param user
     *            the user
     * @param id
     *            the id
     * @param categories
     *            the categories
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public void incomingCategoryAdd(final String user, final String id, final List<String> categories)
            throws DataBaseException, RemoteException {
        checkUser(user, "incomingCategoryAdd");
        final var monitor = new MonitorCall("incomingCategoryAdd(" + user + "," + id + "," + categories.size() + ")");
        final var incomingUser = ecpds.getIncomingUserObject(id);
        if (incomingUser == null) {
            throw new DataBaseException("User " + id + " not found");
        }
        // Let's assume it will not be allowed to use ecpds!
        incomingUser.setActive(false);
        for (final String category : categories) {
            if (category != null && category.toUpperCase().indexOf("ECPDS") != -1) {
                incomingUser.setActive(true);
                break;
            }
        }
        // Let's update the user!
        ecpds.update(incomingUser);
        ecpds.clearIncomingUserCache(id);
        monitor.done();
    }

    /**
     * Incoming association add. Create a new incoming association.
     *
     * @param user
     *            the user
     * @param id
     *            the id
     * @param destination
     *            the destination
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public void incomingAssociationAdd(final String user, final String id, final String destination)
            throws DataBaseException, RemoteException {
        checkUser(user, "incomingAssociationAdd");
        final var monitor = new MonitorCall("incomingAssociationAdd(" + user + "," + id + "," + destination + ")");
        final var incomingUser = ecpds.getIncomingUserObject(id);
        if (incomingUser == null || !incomingUser.getActive()) {
            throw new DataBaseException("User " + id + " not found/active");
        }
        final var targetDestination = ecpds.getDestinationObject(destination);
        if (targetDestination == null) {
            throw new DataBaseException("Destination " + destination + " not found");
        }
        final var association = new IncomingAssociation();
        association.setDestinationName(destination);
        association.setDestination(targetDestination);
        association.setIncomingUser(incomingUser);
        association.setIncomingUserId(id);
        ecpds.insert(association, false);
        ecpds.clearIncomingUserCache(id);
        monitor.done();
    }

    /**
     * Incoming association del. Delete an incoming association.
     *
     * @param user
     *            the user
     * @param id
     *            the id
     * @param destination
     *            the destination
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public void incomingAssociationDel(final String user, final String id, final String destination)
            throws DataBaseException, RemoteException {
        checkUser(user, "incomingAssociationDel");
        final var monitor = new MonitorCall("incomingAssociationDel(" + user + "," + id + "," + destination + ")");
        final var incomingUser = ecpds.getIncomingUserObject(id);
        if (incomingUser == null || !incomingUser.getActive()) {
            throw new DataBaseException("User " + id + " not found/active");
        }
        final var targetDestination = ecpds.getDestinationObject(destination);
        if (targetDestination == null) {
            throw new DataBaseException("Destination " + destination + " not found");
        }
        final var association = new IncomingAssociation();
        association.setDestinationName(destination);
        association.setDestination(targetDestination);
        association.setIncomingUser(incomingUser);
        association.setIncomingUserId(id);
        ecpds.remove(association);
        ecpds.clearIncomingUserCache(id);
        monitor.done();
    }

    /**
     * Incoming association list. List incoming associations for a user.
     *
     * @param user
     *            the user
     * @param id
     *            the id
     *
     * @return the string[]
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public String[] incomingAssociationList(final String user, final String id)
            throws DataBaseException, RemoteException {
        checkUser(user, "incomingAssociationList");
        final var monitor = new MonitorCall("incomingAssociationList(" + user + "," + id + ")");
        final var incomingUser = ecpds.getIncomingUserObject(id);
        if (incomingUser == null || !incomingUser.getActive()) {
            throw new DataBaseException("User " + id + " not found/active");
        }
        final List<String> result = new ArrayList<>();
        for (final Destination destination : ecpds.getDestinationsForIncomingUser(id)) {
            result.add(destination.getName());
        }
        return monitor.done(result.toArray(new String[result.size()]));
    }

    /**
     * Destination backup list.
     *
     * @param user
     *            the id
     * @param id
     *            the id
     * @param iso
     *            the iso
     * @param type
     *            the name
     * @param name
     *            the name
     *
     * @return the collection
     *
     * @throws DataBaseException
     *             the data base exception
     */
    @Override
    public DestinationBackup getDestinationBackup(final String user, final String id, final String iso,
            final Integer type, final String name) throws DataBaseException {
        checkUser(user, "destinationBackupList");
        final var monitor = new MonitorCall(
                "destinationBackupList(" + user + "," + id + "," + iso + "," + type + "," + name + ")");
        if (isNotEmpty(name)) {
            final var destination = ecpds.getDestinationObject(name);
            if (destination == null) {
                throw new DataBaseException("Destination " + name + " not found");
            }
        }
        if (isNotEmpty(iso)) {
            // Let's check if it is a valid country!
            final var country = ecpds.getCountryObject(iso);
            if (country == null) {
                throw new DataBaseException("Country " + iso + " not found");
            }
        }
        final var filterByWebUser = isNotEmpty(id);
        if (filterByWebUser) {
            // Let's check if it is a valid web user!
            final var webUser = ecpds.getWebUserObject(id);
            if (webUser == null) {
                throw new DataBaseException("Web User " + id + " not found");
            }
        }
        // Let's check if it is a valid type of Destination!
        if (type != null && !DestinationOption.exists(type)) {
            throw new DataBaseException("Type " + type + " not found");
        }
        final List<String> allowed = new ArrayList<>();
        if (filterByWebUser) {
            allowed.addAll(ecpds.getAuthorisedDestinations(id));
        }
        final var backup = new DestinationBackup();
        final var associationsArray = ecpds.getAssociationArray();
        final var aliasArray = ecpds.getAliasArray();
        for (final Destination destination : ecpds.getDestinationArray()) {
            final var destinationName = destination.getName();
            var selected = true;
            if (isNotEmpty(name)) {
                selected = selected && destinationName.equals(name);
            }
            if (isNotEmpty(iso)) {
                selected = selected && destination.getCountryIso().equalsIgnoreCase(iso);
            }
            if (type != null) {
                selected = selected && destination.getType() == type;
            }
            if (filterByWebUser) {
                selected = selected && allowed.contains(destinationName);
            }
            if (selected) {
                addToDestinationBackup(backup, destination, associationsArray, aliasArray);
            }
        }
        return monitor.done(backup);
    }

    /**
     * Add associations to a backup destination. Only select the associations and aliases which are linked with the
     * Destination!
     *
     * @param backup
     *            the backup
     * @param destination
     *            the destination
     * @param associationsArray
     *            the associations array
     * @param aliasArray
     *            the alias array
     */
    private static void addToDestinationBackup(final DestinationBackup backup, final Destination destination,
            final Association[] associationsArray, final Alias[] aliasArray) {
        final List<Association> associations = new ArrayList<>();
        for (final Association association : associationsArray) {
            if (destination.getName().equals(association.getDestinationName())) {
                associations.add(association);
            }
        }
        final List<Alias> aliases = new ArrayList<>();
        for (final Alias alias : aliasArray) {
            if (destination.getName().equals(alias.getDesName())) {
                aliases.add(alias);
            }
        }
        backup.add(destination, associations, aliases);
    }

    /**
     * Import the provided backup.
     *
     * @param user
     *            the user
     * @param backup
     *            the backup
     * @param copySharedHost
     *            copy the shared host
     *
     * @return number of destinations created
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws MasterException
     *             the master exception
     */
    @Override
    public int putDestinationBackup(final String user, final DestinationBackup backup, final boolean copySharedHost)
            throws DataBaseException, RemoteException {
        checkUser(user, "putDestinationBackup");
        final var monitor = new MonitorCall("putDestinationBackup(" + user + ")");
        // Make sure all the required ECusers are in the database
        for (final ECUser ecuser : backup.getECUsers()) {
            if (ecpds.getECUserObject(ecuser.getName()) == null) {
                ecpds.insert(ecuser, false);
            }
        }
        // Make sure all the required transfer methods and modules are in the database
        for (final TransferMethod method : backup.getMethods()) {
            final var module = method.getECtransModule();
            if (ecpds.getECtransModuleObject(module.getName()) == null) {
                ecpds.insert(module, false);
            }
            if (ecpds.getTransferMethodObject(method.getName()) == null) {
                ecpds.insert(method, false);
            }
        }
        var destinationCount = 0;
        // Now we can create the destinations!
        for (final DestinationList list : backup.getDestinations()) {
            final var destination = list.getDestination();
            final var destinationName = destination.getName();
            if (ecpds.getDestinationObject(destinationName) == null) {
                master.importDestination(list.getDestination(), list.getAssociations().toArray(new Association[0]),
                        copySharedHost);
                master.logDestinationHostAllocations("API/" + user.substring(0, user.indexOf(':')), "import",
                        destination);
                destinationCount++;
            }
        }
        // And the aliases if both destinations exists ...
        for (final Alias alias : backup.getAliases()) {
            if (ecpds.getAliasObject(alias.getDesName(), alias.getDestinationName()) == null
                    && ecpds.getDestinationObject(alias.getDesName()) != null
                    && ecpds.getDestinationObject(alias.getDestinationName()) != null) {
                ecpds.insert(alias, false);
            }
        }
        return monitor.done(destinationCount);
    }

    /**
     * Destination list.
     *
     * @param user
     *            the user
     * @param id
     *            the id
     * @param iso
     *            the iso
     * @param type
     *            the type
     *
     * @return the collection
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Collection<Destination> destinationList(final String user, final String id, final String iso,
            final Integer type) throws DataBaseException, RemoteException {
        checkUser(user, "destinationList");
        final var monitor = new MonitorCall("destinationList(" + user + "," + id + "," + iso + "," + type + ")");
        if (isNotEmpty(iso)) {
            // Let's check if it is a valid country!
            final var country = ecpds.getCountryObject(iso);
            if (country == null) {
                throw new DataBaseException("Country " + iso + " not found");
            }
        }
        final var filterByWebUser = isNotEmpty(id);
        if (filterByWebUser) {
            // Let's check if it is a valid web user!
            final var webUser = ecpds.getWebUserObject(id);
            if (webUser == null) {
                throw new DataBaseException("Web User " + id + " not found");
            }
        }
        // Let's check if it is a valid type of Destination!
        if (type != null && !DestinationOption.exists(type)) {
            throw new DataBaseException("Type " + type + " not found");
        }
        final List<String> allowed = new ArrayList<>();
        if (filterByWebUser) {
            allowed.addAll(ecpds.getAuthorisedDestinations(id));
        }
        final List<Destination> result = new ArrayList<>();
        for (final Destination destination : ecpds.getDestinationArray()) {
            var selected = true;
            if (isNotEmpty(iso)) {
                selected = selected && destination.getCountryIso().equalsIgnoreCase(iso);
            }
            if (type != null) {
                selected = selected && destination.getType() == type;
            }
            if (filterByWebUser) {
                selected = selected && allowed.contains(destination.getName());
            }
            if (selected) {
                result.add(destination);
            }
        }
        return monitor.done(result);
    }

    /**
     * List Destinations Countries.
     *
     * @param user
     *            the user
     *
     * @return the collection
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Collection<Country> destinationCountryList(final String user) throws DataBaseException, RemoteException {
        checkUser(user, "destinationCountryList");
        final var monitor = new MonitorCall("destinationCountryList(" + user + ")");
        final List<Country> result = new ArrayList<>();
        for (final Destination destination : ecpds.getDestinationArray()) {
            final var country = destination.getCountry();
            if (!result.contains(country)) {
                result.add(country);
            }
        }
        return monitor.done(result);
    }

    /**
     * Update the provided host option.
     *
     * @param user
     *            the user
     * @param hostid
     *            the hostid
     * @param module
     *            the module
     * @param name
     *            the name
     * @param value
     *            the value
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws MasterException
     *             the master exception
     */
    @Override
    public void updateHostOption(final String user, final String hostid, final String module, final String name,
            final String value) throws DataBaseException, RemoteException, MasterException {
        checkUser(user, "updateHostOption");
        final var monitor = new MonitorCall(
                "updateHostOption(" + user + "," + hostid + "," + module + "," + name + "," + value + ")");
        final var host = getHost(hostid);
        final var setup = new ECtransSetup(module, host.getData());
        setup.set(name, value);
        host.setData(setup.getData());
        ecpds.update(host);
        monitor.done();
    }

    /**
     * Gets the destination option list.
     *
     * @return the destination option list
     *
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public List<TypeEntry> getDestinationOptionList() throws RemoteException {
        final var monitor = new MonitorCall("getDestinationOptionList()");
        return monitor.done(DestinationOption.getList());
    }

    /**
     * Datafile put.
     *
     * @param user
     *            the user
     * @param remoteHost
     *            the remote host
     * @param destination
     *            the destination
     * @param metadata
     *            the metadata
     * @param source
     *            the source
     * @param uniqueName
     *            the unique name
     * @param target
     *            the target
     * @param priority
     *            the priority
     * @param lifeTime
     *            the life time
     * @param at
     *            the at
     * @param standby
     *            the standby
     * @param force
     *            the force
     *
     * @return the long
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public long datafilePut(final String user, final String remoteHost, final String destination, final String metadata,
            final String source, final String uniqueName, final String target, final Integer priority,
            final String lifeTime, final String at, final Boolean standby, final Boolean force)
            throws DataBaseException, RemoteException {
        checkUser(user, "datafilePut");
        final var monitor = new MonitorCall(
                "datafilePut(" + user + "," + destination + "," + metadata + "," + source + "," + uniqueName + ","
                        + target + "," + priority + "," + lifeTime + "," + standby + "," + force + ")");
        try {
            final var id = ECpdsClient.put("From the REST interface at " + remoteHost, user,
                    master.getDataBaseInterface().getDestination(destination, false), null, metadata, source,
                    uniqueName, target != null ? target : new File(source).getName(), System.currentTimeMillis(), -1,
                    false, priority != null ? priority : 99, lifeTime, at, standby != null && standby, "REST", false,
                    force != null && force, false, false, null);
            return monitor.done(id);
        } catch (final IOException e) {
            throw Format.getRemoteException("MasterServer=" + master.getRoot(), e);
        }
    }

    /**
     * Datafile size.
     *
     * @param user
     *            the user
     * @param dataFileId
     *            the data file id
     *
     * @return the long
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public long datafileSize(final String user, final Long dataFileId) throws DataBaseException, RemoteException {
        checkUser(user, "datafileSize");
        final var monitor = new MonitorCall("datafileSize(" + user + "," + dataFileId + ")");
        return monitor.done(ecpds.getDataFile(dataFileId).getSize());
    }

    /**
     * Datafile del.
     *
     * @param user
     *            the user
     * @param dataFileId
     *            the data file id
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public void datafileDel(final String user, final Long dataFileId)
            throws MasterException, DataBaseException, RemoteException {
        checkUser(user, "datafileDel");
        final var monitor = new MonitorCall("datafileDel(" + user + "," + dataFileId + ")");
        final var file = ecpds.getDataFile(dataFileId);
        if (file.getDeleted()) {
            throw new DataBaseException("Already deleted");
        }
        master.removeDataFileAndDataTransfers(file, user, "by DataUser=" + user + " from the REST interface");
        monitor.done();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<TransferStatistics> getTransferStatisticsByDataTransferId(final long dataTransferId)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getTransferStatisticsByDataTransferId(" + dataTransferId + ")");
        final var statistics = ecpds.getTransferStatisticsByDataTransferId(dataTransferId);
        try {
            ecmwf.common.database.WeatherSocketStore.decorate(dataTransferId, statistics);
        } catch (RuntimeException e) {
            _log.warn("Network Weather socket provenance could not be read for transfer {}", dataTransferId, e);
            statistics.forEach(row -> row.setWeatherProvenanceUnavailable(true));
        }
        return monitor.done(statistics);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<TransferTrace> getTransferTraceByDataTransferId(final long dataTransferId)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getTransferTraceByDataTransferId(" + dataTransferId + ")");
        return monitor.done(ecpds.getTransferTraceByDataTransferId(dataTransferId));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public int markAllDataTransfersForPurge() throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("markAllDataTransfersForPurge()");
        return monitor.done(ecpds.markAllDataTransfersForPurge());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public int markAllDataFilesForPurge() throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("markAllDataFilesForPurge()");
        return monitor.done(ecpds.markAllDataFilesForPurge());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void triggerAllPurge() throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("triggerAllPurge()");
        master.triggerAllPurge();
        monitor.done();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean hasCriticalActionPassword() throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("hasCriticalActionPassword()");
        return monitor.done(ecpds.getSysConfigValue("Master", "criticalActionPasswordHash") != null);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean validateCriticalActionPassword(final String attempt) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("validateCriticalActionPassword()");
        final var stored = ecpds.getSysConfigValue("Master", "criticalActionPasswordHash");
        if (stored == null || attempt == null) {
            return monitor.done(false);
        }
        return monitor.done(stored.equals(sha256Hex(attempt)));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void setCriticalActionPasswordHash(final String hash) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("setCriticalActionPasswordHash()");
        ecpds.setSysConfigValue("Master", "criticalActionPasswordHash", hash);
        monitor.done();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean isOriginLocationAutomatic() throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("isOriginLocationAutomatic()");
        return monitor.done(!"false".equals(ecpds.getSysConfigValue("Master", "originAutomatic")));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public double[] getOriginLocationOverride() throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getOriginLocationOverride()");
        if ("false".equals(ecpds.getSysConfigValue("Master", "originAutomatic"))) {
            final var latitude = ecpds.getSysConfigValue("Master", "originLatitude");
            final var longitude = ecpds.getSysConfigValue("Master", "originLongitude");
            if (latitude != null && longitude != null) {
                try {
                    return monitor.done(new double[] { Double.parseDouble(latitude), Double.parseDouble(longitude) });
                } catch (final NumberFormatException e) {
                    _log.warn("Invalid stored origin location override: {} / {}", latitude, longitude);
                }
            }
        }
        return monitor.done((double[]) null);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void setOriginLocationOverride(final double latitude, final double longitude)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("setOriginLocationOverride()");
        ecpds.setSysConfigValue("Master", "originAutomatic", "false");
        ecpds.setSysConfigValue("Master", "originLatitude", Double.toString(latitude));
        ecpds.setSysConfigValue("Master", "originLongitude", Double.toString(longitude));
        monitor.done();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void clearOriginLocationOverride() throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("clearOriginLocationOverride()");
        ecpds.setSysConfigValue("Master", "originAutomatic", "true");
        ecpds.deleteSysConfigValue("Master", "originLatitude");
        ecpds.deleteSysConfigValue("Master", "originLongitude");
        monitor.done();
    }

    /**
     * The set of recognized product status SYS_CONFIG names (defense-in-depth against arbitrary SYS_CONFIG writes): the
     * ungrouped and grouped-page variants of the two notification messages, plus the cycle-list compaction flag.
     */
    private static final Set<String> PRODUCT_STATUS_MESSAGE_NAMES = Set.of("productDelayMessage",
            "productResumedMessage", "productDelayMessageGrouped", "productResumedMessageGrouped", "compactCycleLists",
            "noticeToAddress", "noticeBccAddress", "noticeAllowCc", "noticeAllowBcc", "messagesMarkdown");

    /**
     * {@inheritDoc}
     */
    @Override
    public String getProductStatusMessage(final String name) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getProductStatusMessage(" + name + ")");
        if (!PRODUCT_STATUS_MESSAGE_NAMES.contains(name)) {
            throw new DataBaseException("Unknown product status message name: " + name);
        }
        return monitor.done(ecpds.getSysConfigValue("ProductStatus", name));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void setProductStatusMessage(final String name, final String value)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("setProductStatusMessage(" + name + ")");
        if (!PRODUCT_STATUS_MESSAGE_NAMES.contains(name)) {
            throw new DataBaseException("Unknown product status message name: " + name);
        }
        ecpds.setSysConfigValue("ProductStatus", name, value);
        monitor.done();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void resetProductStatusMessage(final String name) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("resetProductStatusMessage(" + name + ")");
        if (!PRODUCT_STATUS_MESSAGE_NAMES.contains(name)) {
            throw new DataBaseException("Unknown product status message name: " + name);
        }
        ecpds.deleteSysConfigValue("ProductStatus", name);
        monitor.done();
    }

    /** The SYS_CONFIG groups the Monitor UI may read and write through the generic monitor configuration methods. */
    private static final Set<String> MONITOR_CONFIG_GROUPS = Set.of("ProductModelName", "ProductModel",
            "DelayNoticeSettings", "MonitoringColors", ecmwf.common.text.LoginPageContent.GROUP,
            OperationalEventRouting.GROUP);

    /**
     * Checks that the group is one of the accepted Monitor UI configuration groups.
     *
     * @param group
     *            the group
     *
     * @throws DataBaseException
     *             if the group is not accepted
     */
    private static void checkMonitorConfigGroup(final String group) throws DataBaseException {
        if (!MONITOR_CONFIG_GROUPS.contains(group)) {
            throw new DataBaseException("Unknown monitor configuration group: " + group);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<Map<String, String>> getDelayNotices(final String refPattern, final int limit)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getDelayNotices(" + refPattern + "," + limit + ")");
        return monitor.done(ecpds.getDelayNotices(refPattern, limit));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<Map<String, String>> getDelayNoticesInPeriod(final String fromDate, final String toDate)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getDelayNoticesInPeriod(" + fromDate + "," + toDate + ")");
        return monitor.done(ecpds.getDelayNoticesInPeriod(fromDate, toDate));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String createDelayNotice(final int year, final String status, final String createdBy, final String content)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("createDelayNotice(" + year + ")");
        return monitor.done(ecpds.createDelayNotice(year, status, createdBy, content));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean updateDelayNotice(final String ref, final int version, final String status, final String content)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("updateDelayNotice(" + ref + ")");
        return monitor.done(ecpds.updateDelayNotice(ref, version, status, content));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void deleteDelayNotice(final String ref) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("deleteDelayNotice(" + ref + ")");
        ecpds.deleteDelayNotice(ref);
        monitor.done();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<Map<String, String>> getStoragePolicies() throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getStoragePolicies()");
        return monitor.done(ecpds.getStoragePolicies());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void insertStoragePolicy(final Map<String, String> policy, final String user)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("insertStoragePolicy(" + policy.get("name") + ")");
        ecpds.insertStoragePolicy(policy, user);
        monitor.done();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public boolean updateStoragePolicy(final Map<String, String> policy, final String user)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("updateStoragePolicy(" + policy.get("name") + ")");
        return monitor.done(ecpds.updateStoragePolicy(policy, user));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void deleteStoragePolicy(final String name) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("deleteStoragePolicy(" + name + ")");
        ecpds.deleteStoragePolicy(name);
        monitor.done();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void setStoragePolicyOrder(final List<String> names) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("setStoragePolicyOrder(" + names + ")");
        ecpds.setStoragePolicyOrder(names);
        monitor.done();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Map<String, String> getMonitorConfigGroup(final String group) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getMonitorConfigGroup(" + group + ")");
        checkMonitorConfigGroup(group);
        final var values = ecpds.getSysConfigValuesByGroup(group);
        if (OperationalEventRouting.GROUP.equals(group))
            values.putAll(OperationalEvents.routingOutputStatus());
        return monitor.done(values);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void setMonitorConfigValue(final String group, final String name, final String value)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("setMonitorConfigValue(" + group + "," + name + ")");
        checkMonitorConfigGroup(group);
        if (name == null || name.isBlank() || name.length() > 128) {
            throw new DataBaseException("Invalid parameter name: " + name);
        }
        if (OperationalEventRouting.GROUP.equals(group)) {
            if (!OperationalEventRouting.KEY.equals(name))
                throw new DataBaseException("Invalid event routing parameter");
            OperationalEvents.saveRouting(ecpds, value, false);
            monitor.done();
            return;
        }
        if (ecmwf.common.text.LoginPageContent.GROUP.equals(group)) {
            if (!ecmwf.common.text.LoginPageContent.KEY.equals(name)) {
                throw new DataBaseException("Invalid login content parameter");
            }
            try {
                ecmwf.common.text.LoginPageContent.parse(value);
            } catch (final IllegalArgumentException e) {
                throw new DataBaseException(e.getMessage(), e);
            }
        }
        ecpds.setSysConfigValue(group, name, value);
        monitor.done();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void deleteMonitorConfigValue(final String group, final String name)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("deleteMonitorConfigValue(" + group + "," + name + ")");
        checkMonitorConfigGroup(group);
        if (name == null || name.isBlank() || name.length() > 128) {
            throw new DataBaseException("Invalid parameter name: " + name);
        }
        if (OperationalEventRouting.GROUP.equals(group)) {
            if (!OperationalEventRouting.KEY.equals(name))
                throw new DataBaseException("Invalid event routing parameter");
            OperationalEvents.saveRouting(ecpds, null, true);
            monitor.done();
            return;
        }
        ecpds.deleteSysConfigValue(group, name);
        monitor.done();
    }

    /** Product names accepted for {@link #setProductMetadata}/{@link #deleteProductMetadata}. */
    private static final java.util.regex.Pattern PRODUCT_NAME_PATTERN = java.util.regex.Pattern
            .compile("[A-Za-z0-9_.-]{1,64}");

    /** Product types accepted for {@link #setProductMetadata}/{@link #deleteProductMetadata} (empty = generic). */
    private static final java.util.regex.Pattern PRODUCT_TYPE_PATTERN = java.util.regex.Pattern
            .compile("[A-Za-z0-9_.-]{0,32}");

    /**
     * {@inheritDoc}
     */
    @Override
    public List<ecmwf.common.database.ProductMetadata> getProductMetadata() throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getProductMetadata()");
        return monitor.done(ecpds.getAllProductMetadata());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<ecmwf.common.database.ProductMetadata> getProductMetadata(final String product)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getProductMetadata(" + product + ")");
        return monitor.done(ecpds.getProductMetadataByProduct(product));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void setProductMetadata(final String product, final String type, final String description, final String tips,
            final boolean groupTimes, final boolean delayNotification) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("setProductMetadata(" + product + "," + type + ")");
        if (product == null || !PRODUCT_NAME_PATTERN.matcher(product).matches()) {
            throw new DataBaseException("Invalid product name: " + product);
        }
        if (type == null || !PRODUCT_TYPE_PATTERN.matcher(type).matches()) {
            throw new DataBaseException("Invalid product type: " + type);
        }
        ecpds.setProductMetadata(product, type, description, tips, groupTimes, delayNotification);
        monitor.done();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void deleteProductMetadata(final String product, final String type)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("deleteProductMetadata(" + product + "," + type + ")");
        if (product == null || !PRODUCT_NAME_PATTERN.matcher(product).matches()) {
            throw new DataBaseException("Invalid product name: " + product);
        }
        if (type == null || !PRODUCT_TYPE_PATTERN.matcher(type).matches()) {
            throw new DataBaseException("Invalid product type: " + type);
        }
        ecpds.deleteProductMetadata(product, type);
        monitor.done();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public List<ecmwf.common.database.SystemMessage> getSystemMessages() throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getSystemMessages()");
        return monitor.done(ecpds.getSystemMessageList());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void saveSystemMessage(final ecmwf.common.database.SystemMessage message)
            throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("saveSystemMessage(" + message.getId() + ")");
        ecpds.saveSystemMessage(message);
        monitor.done();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void deleteSystemMessage(final long id) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("deleteSystemMessage(" + id + ")");
        ecpds.removeSystemMessage(id);
        monitor.done();
    }

    /**
     * Computes the SHA-256 hex digest of the given plaintext string (UTF-8 encoded).
     *
     * {@inheritDoc}
     */
    @Override
    public int deleteAllDataImmediately() throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("deleteAllDataImmediately()");
        return monitor.done(ecpds.deleteAllDataImmediately());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void deleteAllDataImmediatelyAsync() throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("deleteAllDataImmediatelyAsync()");
        master.deleteAllDataImmediatelyAsync();
        monitor.done();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void triggerAllMoverPurge() throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("triggerAllMoverPurge()");
        master.triggerAllMoverPurge();
        monitor.done();
    }
}
