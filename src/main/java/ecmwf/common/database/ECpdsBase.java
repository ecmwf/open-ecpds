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

package ecmwf.common.database;

/**
 * ECMWF Product Data Store (OpenECPDS) Project
 *
 * @author Laurent Gougeon - syi@ecmwf.int, ECMWF.
 * @version 6.7.7
 * @since 2024-07-01
 */

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import javax.management.timer.Timer;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import ecmwf.common.technical.CloseableIterator;
import ecmwf.common.technical.Cnf;
import ecmwf.common.technical.SessionCache;
import ecmwf.common.text.DateUtil;

/**
 * The Class ECpdsBase.
 */
public final class ECpdsBase extends DataBase {
    @FunctionalInterface
    public interface GribAdmissionWork {
        void run() throws Exception;
    }

    private static final ThreadLocal<AdmissionContext> GRIB_ADMISSION = new ThreadLocal<>();

    private record AdmissionContext(ScriptTransaction transaction, java.util.Set<String> destinations) {
    }

    public void withGribAdmission(final java.util.Map<String, String> targets, final GribAdmissionWork work)
            throws java.io.IOException {
        if (GRIB_ADMISSION.get() != null) {
            throw new java.io.IOException("Nested GRIB admission is not supported");
        }
        final java.util.Set<String> indexes;
        try {
            final var candidates = gribAdmissionTargets(targets);
            indexes = candidates.isEmpty() ? java.util.Set.of()
                    : scriptTransactionOnce("ECpdsBase", tx -> gribIndexTargets(tx, candidates));
        } catch (final java.sql.SQLException | RuntimeException failure) {
            throw new java.io.IOException("GRIB admission failed", failure);
        }
        if (indexes.isEmpty()) {
            GRIB_ADMISSION.set(new AdmissionContext(null, java.util.Set.of()));
            try {
                work.run();
            } catch (final Exception failure) {
                throw new java.io.IOException("GRIB admission failed", failure);
            } finally {
                GRIB_ADMISSION.remove();
            }
            return;
        }
        try {
            scriptTransactionOnce("ECpdsBase", tx -> {
                final java.util.Map<String, String> guarded = new java.util.HashMap<>();
                for (final var name : indexes) {
                    guarded.put(name, targets.get(name));
                }
                gribIndexTargets(tx, guarded);
                GRIB_ADMISSION.set(new AdmissionContext(tx, indexes));
                try {
                    work.run();
                    return null;
                } catch (final Exception failure) {
                    throw new java.sql.SQLException("GRIB admission failed", failure);
                } finally {
                    GRIB_ADMISSION.remove();
                }
            });
        } catch (final java.sql.SQLException | RuntimeException failure) {
            throw new java.io.IOException("GRIB admission failed", failure);
        }
    }

    public void validateGribAdmission(final java.util.Map<String, String> targets) throws java.io.IOException {
        final var admission = GRIB_ADMISSION.get();
        if (admission == null) {
            throw new java.io.IOException("Destination aliases changed during GRIB admission");
        }
        try {
            final var candidates = gribAdmissionTargets(targets);
            if (candidates.isEmpty()) {
                return;
            }
            final var indexes = scriptTransactionOnce("ECpdsBase", tx -> gribIndexTargets(tx, candidates));
            if (!admission.destinations().containsAll(indexes)) {
                throw new java.io.IOException("Destination aliases changed during GRIB admission");
            }
        } catch (final java.sql.SQLException | RuntimeException failure) {
            throw new java.io.IOException("Cannot validate GRIB admission", failure);
        }
    }

    private static java.util.Map<String, String> gribAdmissionTargets(final java.util.Map<String, String> targets) {
        final java.util.Map<String, String> candidates = new java.util.HashMap<>();
        targets.forEach((destination, target) -> {
            // Only printable ASCII has an unambiguous suffix under the database collation.
            if (target == null || target.chars().anyMatch(c -> c < 32 || c > 126)
                    || target.regionMatches(true, target.length() - 6, ".index", 0, 6)) {
                candidates.put(destination, target);
            }
        });
        return candidates;
    }

    private static java.util.Set<String> gribIndexTargets(final ScriptTransaction tx,
            final java.util.Map<String, String> targets) throws java.sql.SQLException {
        final java.util.Set<String> indexes = new java.util.TreeSet<>();
        for (final var name : new java.util.TreeSet<>(targets.keySet())) {
            try (var statement = tx.prepare("gribAdmissionLock",
                    java.util.Map.of("destination", name, "target", targets.get(name)));
                    var result = statement.executeQuery()) {
                if (!result.next()) {
                    throw new java.sql.SQLException("Destination admission state not found: " + name);
                }
                if (result.getBoolean(2)) {
                    if (result.getBoolean(1)) {
                        throw new java.sql.SQLException("Index namespace is reserved in destination " + name);
                    }
                    indexes.add(name);
                }
            }
        }
        return indexes;
    }

    public static final int TRANSFER_DESTINATION_BATCH_SIZE = 256;

    static Map<String, Object> parameters(final Object... pairs) {
        if (pairs.length % 2 != 0) {
            throw new IllegalArgumentException("Expected parameter name/value pairs");
        }
        final Map<String, Object> values = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            final var name = (String) pairs[i];
            if (values.containsKey(name)) {
                throw new IllegalArgumentException("Duplicate parameter: " + name);
            }
            values.put(name, pairs[i + 1]);
        }
        return values;
    }

    public record PersonalTokenRow(String id, String owner, String name, String digest, String client, String scopes,
            String destinations, String issuer, String resource, long created, long expires, long lastUsed,
            boolean revoked) {
    }

    public void checkPersonalTokenStore() throws SQLException, IOException {
        try (var rows = executeSelect("ECpdsBase", "getPersonalTokenStoreCapability")) {
            if (!rows.next() || rows.getLong("MATCH_COUNT") != 1)
                throw new SQLException("Personal token account-deletion protection is unavailable");
        }
    }

    static PersonalTokenRow personalTokenRow(final DBResultSet rows) throws SQLException {
        return new PersonalTokenRow(rows.getString("PAT_ID"), rows.getString("PAT_OWNER"), rows.getString("PAT_NAME"),
                rows.getString("PAT_DIGEST"), rows.getString("PAT_CLIENT"), rows.getString("PAT_SCOPES"),
                rows.getString("PAT_DESTINATIONS"), rows.getString("PAT_ISSUER"), rows.getString("PAT_RESOURCE"),
                rows.getLong("PAT_CREATED"), rows.getLong("PAT_EXPIRES"), rows.getLong("PAT_LAST_USED"),
                rows.getBoolean("PAT_REVOKED"));
    }

    public List<PersonalTokenRow> listPersonalTokenRows(final String owner) throws SQLException, IOException {
        final var result = new ArrayList<PersonalTokenRow>();
        try (var rows = executeSelect("ECpdsBase", "listPersonalTokens", parameters("owner", owner))) {
            while (rows.next())
                result.add(personalTokenRow(rows));
        }
        return result;
    }

    public PersonalTokenRow getPersonalTokenRow(final String id) throws SQLException, IOException {
        return transaction(current -> {
            final var token = current.get(new PersonalToken(id));
            return token == null ? null : token.row();
        });
    }

    public void insertPersonalToken(final PersonalTokenRow row) throws SQLException, IOException {
        transaction(current -> {
            current.persist(new PersonalToken(row));
            return null;
        });
    }

    public boolean revokePersonalToken(final String owner, final String id) throws SQLException, IOException {
        return executeUpdate("ECpdsBase", "revokePersonalToken", parameters("owner", owner, "id", id)) > 0;
    }

    /** Brings the expiry of an active token forward (never later). */
    public boolean shortenPersonalToken(final String owner, final String id, final long expires)
            throws SQLException, IOException {
        return executeUpdate("ECpdsBase", "shortenPersonalToken",
                parameters("owner", owner, "id", id, "expires", expires)) > 0;
    }

    public void purgePersonalTokens(final String owner, final long now) throws SQLException, IOException {
        executeUpdate("ECpdsBase", "purgePersonalTokens", parameters("owner", owner, "now", now));
    }

    public void touchPersonalToken(final String id, final long now, final long before)
            throws SQLException, IOException {
        executeUpdate("ECpdsBase", "touchPersonalToken", parameters("id", id, "now", now, "before", before));
    }

    public void touchApiClientLastUsed(final String client, final long used) throws SQLException, IOException {
        executeUpdate("ECpdsBase", "touchApiClientLastUsed", parameters("client", client, "used", used));
    }

    public boolean isOperationalSubjectActive(final String subject) throws SQLException, IOException {
        try (var rows = executeSelect("ECpdsBase", "getOperationalSubject", parameters("subject", subject))) {
            return rows.next() && rows.getBoolean("WEU_ACTIVE");
        }
    }

    /** The properties of the web user, where its access token limits are set; empty for an unknown user. */
    public String getOperationalSubjectProperties(final String subject) throws SQLException, IOException {
        try (var rows = executeSelect("ECpdsBase", "getOperationalSubject", parameters("subject", subject))) {
            final var value = rows.next() ? rows.getString("WEU_ENVIRONMENT") : null;
            return value == null ? "" : value;
        }
    }

    public boolean hasOperationalAccess(final String subject, final String path) throws SQLException, IOException {
        try (var rows = executeSelect("ECpdsBase", "getOperationalResource",
                parameters("subject", subject, "path", path))) {
            return rows.next() && rows.getBoolean("PERMITTED");
        }
    }

    public ecmwf.ecpds.api.OperationalApi.DestinationStatus getOperationalDestination(final String destination,
            final java.time.Instant observedAt) throws SQLException, IOException {
        try (var rows = executeSelect("ECpdsBase", "getOperationalDestination",
                parameters("destination", destination))) {
            return rows.next()
                    ? new ecmwf.ecpds.api.OperationalApi.DestinationStatus(destination, rows.getBoolean("DES_ACTIVE"),
                            rows.getString("STA_CODE"), observedAt, ecmwf.common.version.Version.getFullVersion())
                    : null;
        }
    }

    /**
     * Destinations the subject may read that match the filter: in name order after the given name (empty for the first
     * page) for a plain filter, or in the order of the filter, skipping {@code offset} rows, when it needs the
     * per-destination counters.
     */
    public List<ecmwf.ecpds.api.OperationalApi.DestinationEntry> getOperationalDestinations(final String subject,
            final ecmwf.ecpds.api.OperationalApi.DestinationFilter filter, final String after, final int offset,
            final int limit, final long now) throws SQLException, IOException {
        if (limit < 1 || limit > 501 || offset < 0 || offset > 1_000_000)
            throw new IllegalArgumentException("Operational query limit");
        final var result = new ArrayList<ecmwf.ecpds.api.OperationalApi.DestinationEntry>();
        final var ranked = filter.ranked();
        try (var rows = executeSelect("ECpdsBase",
                ranked ? "getOperationalDestinationsRanked" : "getOperationalDestinations",
                filterParameters(subject, filter, now, "after", after, "offset", offset, "limit", limit))) {
            while (rows.next()) {
                final var permitted = rows.getBoolean("FAILURES_PERMITTED");
                final var oldest = rows.getObject("OLDEST_DUE");
                result.add(new ecmwf.ecpds.api.OperationalApi.DestinationEntry(rows.getString("DES_NAME"),
                        rows.getBoolean("DES_ACTIVE"), rows.getString("STA_CODE"), rows.getString("DES_USER_STATUS"),
                        rows.getString("COU_ISO"), permitted,
                        permitted ? rows.getLong("BAD_COUNT") : 0, rows.getLong("QUEUED"), rows.getLong("TRANSFERRING"),
                        oldest == null ? -1 : Math.max(0, (now - ((Number) oldest).longValue()) / 1000)));
            }
        }
        return List.copyOf(result);
    }

    private static Map<String, Object> filterParameters(final String subject,
            final ecmwf.ecpds.api.OperationalApi.DestinationFilter filter, final long now, final Object... more) {
        final var all = new ArrayList<Object>(List.of("subject", subject, "contains", filter.contains(), "country",
                filter.country(), "active", filter.active() == null ? -1 : filter.active() ? 1 : 0, "status",
                filter.status(), "bad", filter.badTransfers() ? 1 : 0, "minQueued", filter.minQueued(), "stuck",
                filter.stuckMinutes() * 60_000L, "now", now, "metrics",
                filter.ranked() || filter.badTransfers() ? 1 : 0, "sort", filter.sort().ordinal()));
        all.addAll(List.of(more));
        return parameters(all.toArray());
    }

    /** Number of destinations the subject may read that match the filter. */
    public long getOperationalDestinationCount(final String subject,
            final ecmwf.ecpds.api.OperationalApi.DestinationFilter filter, final long now)
            throws SQLException, IOException {
        try (var rows = executeSelect("ECpdsBase", "getOperationalDestinationCount",
                filterParameters(subject, filter, now))) {
            return rows.next() ? rows.getLong("TOTAL") : 0;
        }
    }

    /** The queries {@link #getOperationalRows} may run: each one only reads and is bound to its declared values. */
    private static final java.util.Set<String> OPERATIONAL_ROWS = java.util.Set.of("getOperationalOverview",
            "getOperationalQueue", "getOperationalQueueDone", "getOperationalTransfers", "getOperationalTransfer",
            "getOperationalTransferHistory", "getOperationalHosts", "getOperationalDestinationProperties",
            "getOperationalHostProperties", "getOperationalHostSettings", "getOperationalHostDestinations", "getOperationalDestinationTraffic", "getOperationalGlobalTraffic",
            "getOperationalPortalTraffic", "getOperationalGlobalPortalTraffic", "getOperationalChangeLog",
            "getOperationalAcquisition", "getOperationalAcquisitionFiles", "getOperationalDataUser",
            "getOperationalDataUserDestinations", "getOperationalDataUserPolicies", "getOperationalDataUserPermissions",
            "getOperationalDataUsers", "getOperationalDataUserProperties", "getOperationalWebUsers",
            "getOperationalWebUser", "getOperationalWebUserCategories", "getOperationalWebUserResources",
            "getOperationalApiClients", "getOperationalApiClient", "getOperationalApiPermissions",
            "getOperationalWebUserEvents", "getOperationalWebUserEventRanking", "getOperationalDataEvents",
            "getOperationalDataEventRanking", "getOperationalApiEvents", "getOperationalApiEventRanking",
            "getOperationalProductSteps", "getOperationalProductSummary", "getOperationalFailureHosts",
            "getOperationalFailurePatterns", "getOperationalFailureServers", "getOperationalDeliveryTraces",
            "getOperationalMovers", "getOperationalHostList", "getOperationalHostErrors", "getOperationalTransferGroups", "getOperationalTransferMethods",
            "getOperationalTransferModules", "getOperationalPolicies", "getOperationalCategories",
            "getOperationalDestinationMetadata", "getOperationalDataFile", "getOperationalDataFileMetadata",
            "getOperationalDataFileTransfers");

    /**
     * Runs one of the fixed operational queries and returns its rows as column name to value (strings, numbers or
     * null); the caller has already checked the permissions.
     */
    public List<Map<String, Object>> getOperationalRows(final String name, final Map<String, Object> values)
            throws SQLException, IOException {
        if (!OPERATIONAL_ROWS.contains(name))
            throw new IllegalArgumentException("Operational query name");
        final var result = new ArrayList<Map<String, Object>>();
        try (var rows = executeSelect("ECpdsBase", name, values)) {
            final var meta = rows.getResultSet().getMetaData();
            while (rows.next()) {
                final var row = new java.util.LinkedHashMap<String, Object>();
                for (var column = 1; column <= meta.getColumnCount(); column++) {
                    final var value = rows.getObject(column);
                    row.put(meta.getColumnLabel(column),
                            value instanceof java.math.BigDecimal number ? (Object) number.longValue()
                                    : value instanceof Number || value instanceof String ? value
                                            : value == null ? null : value.toString());
                }
                OperationalMasking.protect(row);
                result.add(row);
            }
        }
        return List.copyOf(result);
    }

    public List<ecmwf.ecpds.api.OperationalApi.TransferProblem> getOperationalFailures(final String destination,
            final long from, final long until, final long beforeTime, final long beforeId, final int limit)
            throws SQLException, IOException {
        if (limit < 1 || limit > 101)
            throw new IllegalArgumentException("Operational query limit");
        final var result = new ArrayList<ecmwf.ecpds.api.OperationalApi.TransferProblem>();
        try (var rows = executeSelect("ECpdsBase", "getOperationalFailures", parameters("destination", destination,
                "from", from, "until", until, "beforeTime", beforeTime, "beforeId", beforeId, "limit", limit))) {
            while (rows.next()) {
                result.add(new ecmwf.ecpds.api.OperationalApi.TransferProblem(rows.getLong("DAT_ID"),
                        java.time.Instant.ofEpochMilli(rows.getLong("DAT_FAILED_TIME")), rows.getString("STA_CODE")));
            }
        }
        return List.copyOf(result);
    }

    public void migrateLocalPassword(final String user, final String legacy, final String hash, final boolean incoming)
            throws SQLException, IOException {
        executeUpdate("ECpdsBase", incoming ? "migrateIncomingUserPassword" : "migrateWebUserPassword",
                parameters("id", user, "legacy", legacy, "hash", hash));
    }

    /** Serializes the allocation of the delay notice references. */
    private static final Object DELAY_NOTICE_LOCK = new Object();

    /** The Constant _log. */
    private static final Logger _log = LogManager.getLogger(ECpdsBase.class);

    /** The Constant CACHE_TIMEOUT. */
    private static final long CACHE_TIMEOUT = Cnf.durationAt("ECpdsBase", "cacheTimeout", Timer.ONE_MINUTE);

    /** The Constant CACHE_PAUSE. */
    private static final long CACHE_PAUSE = Cnf.durationAt("ECpdsBase", "cachePause", 5 * Timer.ONE_SECOND);

    private static final long RESULT_CACHE_TIMEOUT = TimeUnit.MILLISECONDS
            .toNanos(Math.max(0, Cnf.durationAt("ECpdsBase", "resultCacheTimeout", 30 * Timer.ONE_SECOND)));

    private final Object systemMessageCacheLock = new Object();
    private List<SystemMessage> systemMessageCache;
    private long systemMessageCacheLoaded;
    private final Object metadataCatalogLock = new Object();
    private DestinationMetadataCatalog metadataCatalog;

    private record DestinationMetadataCatalog(List<DestinationMetaField> fields, Map<Integer, Set<Integer>> types,
            long loadedAt) {
    }

    /** The operationsCache. */
    private final SessionCache<String, List<Operation>> operationsCache = new SessionCache<>("operations", CACHE_PAUSE);

    /** The destinationsCache. */
    private final SessionCache<String, List<Destination>> destinationsCache = new SessionCache<>("destinations",
            CACHE_PAUSE);

    /** The policyUserCache. */
    private final SessionCache<String, List<PolicyUser>> policyUserCache = new SessionCache<>("policyUsers",
            CACHE_PAUSE);

    /** The transferServersCache. */
    private final SessionCache<String, List<TransferServer>> transferServersCache = new SessionCache<>(
            "transferServers", CACHE_PAUSE);

    /** The incomingPermissionCache. */
    private final SessionCache<String, List<IncomingPermission>> incomingPermissionCache = new SessionCache<>(
            "incomingPermissions", CACHE_PAUSE);

    /** The ecpds. */
    private final ECpdsGet ecpds = new ECpdsGet(this);

    private final HostPasswordRotationStore hostPasswordRotations = new HostPasswordRotationStore(this);
    private final HostPasswordRetirementStore hostPasswordRetirements = new HostPasswordRetirementStore(this);
    private final HostPasswordGrantStore hostPasswordGrants = new HostPasswordGrantStore(this);
    private final HostPasswordApprovalStore hostPasswordApprovals = new HostPasswordApprovalStore(this);

    public HostPasswordRotationStore getHostPasswordRotationStore() {
        return hostPasswordRotations;
    }

    public HostPasswordRetirementStore getHostPasswordRetirementStore() {
        return hostPasswordRetirements;
    }

    public HostPasswordGrantStore getHostPasswordGrantStore() {
        return hostPasswordGrants;
    }

    public HostPasswordApprovalStore getHostPasswordApprovalStore() {
        return hostPasswordApprovals;
    }

    /** Load bounded MQTT dashboard metadata, newest first; independent of publication processing. */
    public List<String> getMQTTActivity(final String owner, final int limit, final long maxBytes)
            throws SQLException, IOException {
        final var entries = new ArrayList<String>();
        long bytes = 0;
        try (var rs = executeSelect("ECpdsBase", "getMQTTActivity",
                parameters("owner", owner, "limit", Math.max(1, limit)))) {
            while (rs.next()) {
                final var payload = rs.getString("MQA_PAYLOAD");
                bytes += payload.getBytes(StandardCharsets.UTF_8).length;
                if (bytes > maxBytes) {
                    break;
                }
                entries.add(payload);
            }
        }
        return entries;
    }

    public void saveMQTTActivity(final String owner, final long id, final long updatedAt, final long expiresAt,
            final String payload) throws SQLException, IOException {
        executeUpdate("ECpdsBase", "saveMQTTActivity", parameters("owner", owner, "id", id, "updatedAt", updatedAt,
                "expiresAt", expiresAt, "payload", payload));
    }

    /** One active Master per owner; retain only its bounded dashboard snapshot. */
    public void retainMQTTActivity(final String owner, final Set<Long> ids, final long cutoff)
            throws SQLException, IOException {
        final var retained = new ArrayList<>(ids);
        final var sql = new StringBuilder();
        final Map<String, SQLBindings.Type> types = new LinkedHashMap<>();
        final Map<String, Object> values = new LinkedHashMap<>();
        for (int offset = 0; offset < retained.size(); offset += 1000) {
            if (!sql.isEmpty()) {
                sql.append(" AND ");
            }
            final var name = "batch" + types.size();
            sql.append("MQA_ID NOT IN (:").append(name).append(')');
            types.put(name, SQLBindings.Type.LONG_LIST);
            values.put(name, retained.subList(offset, Math.min(offset + 1000, retained.size())));
        }
        final var exclusions = SQLBindings.fragment(sql.isEmpty() ? "1=1" : sql.toString(), types, values);
        executeUpdate("ECpdsBase", "retainMQTTActivity",
                parameters("owner", owner, "cutoff", cutoff, "ids", exclusions, "empty", (ids.isEmpty() ? 1 : 0)));
    }

    /** Persist an operational event independently of the business operation. */
    public void insertOperationalEvent(final String owner, final String id, final String payload)
            throws SQLException, IOException {
        executeUpdate("ECpdsBase", "insertOperationalEvent", parameters("owner", owner, "id", id, "payload", payload));
    }

    /** Read the oldest unacknowledged events belonging to one Master. */
    public Map<String, String> getOperationalEvents(final String owner, final int limit)
            throws SQLException, IOException {
        final Map<String, String> events = new LinkedHashMap<>();
        try (var rs = executeSelect("ECpdsBase", "getOperationalEvents",
                parameters("owner", owner, "limit", Math.max(1, limit)))) {
            while (rs.next()) {
                events.put(rs.getString("OEV_ID"), rs.getString("OEV_PAYLOAD"));
            }
        }
        return events;
    }

    /** Delete only records acknowledged by the configured OTLP endpoint. */
    public void deleteOperationalEvent(final String owner, final String id) throws SQLException, IOException {
        executeUpdate("ECpdsBase", "deleteOperationalEvent", parameters("owner", owner, "id", id));
    }

    /** Explicit operator discard, scoped to one Master journal owner. */
    public long discardOperationalEvents(final String owner) throws SQLException, IOException {
        return executeUpdate("ECpdsBase", "discardOperationalEvents", parameters("owner", owner));
    }

    public record OperationalEventAdmissionStatistics(long pendingCount, long payloadBytes, Long oldestAdmissionAt) {
    }

    public OperationalEventAdmissionStatistics getOperationalEventAdmissionStatistics(final String owner,
            final int limit) throws SQLException, IOException {
        try (var rs = executeSelect("ECpdsBase", "getOperationalEventAdmissionStatistics",
                parameters("owner", owner, "limit", Math.max(1, limit)))) {
            if (!rs.next()) {
                throw new SQLException("Operational event admission statistics query returned no result");
            }
            final var oldest = rs.getTimestamp("OLDEST_ADMISSION");
            return new OperationalEventAdmissionStatistics(rs.getLong("PENDING_COUNT"), rs.getLong("PAYLOAD_BYTES"),
                    oldest == null ? null : oldest.getTime());
        }
    }

    /**
     * Allow clearing the cache for an IncomingUser.
     *
     * @param userId
     *            user identifier
     */
    public void clearIncomingUserCache(final String userId) {
        operationsCache.delete(userId);
        destinationsCache.delete("BUP$" + userId);
        destinationsCache.delete("FIU$" + userId);
        policyUserCache.delete(userId);
        incomingPermissionCache.delete(userId);
    }

    /**
     * Allow clearing the cache for an TransferGroup.
     *
     * @param groupName
     *            the group name
     */
    public void clearTransferServerCache(final String groupName) {
        transferServersCache.delete(groupName);
    }

    /**
     * Gets the transfer servers.
     *
     * @param groupName
     *            the group name
     *
     * @return the transfer servers
     */
    public TransferServer[] getTransferServers(final String groupName) {
        try (final var mutex = transferServersCache.getMutex(groupName)) {
            synchronized (mutex.lock()) {
                final var list = transferServersCache.computeIfAbsent(groupName, k -> {
                    final List<TransferServer> defaultList = new ArrayList<>();
                    try (var it = ecpds.getTransferServers(k, TransferServer.class)) {
                        while (it.hasNext()) {
                            defaultList.add(it.next());
                        }
                    } catch (SQLException | IOException e) {
                        _log.warn("getTransferServers", e);
                    }
                    transferServersCache.put(k, defaultList, CACHE_TIMEOUT);
                    return defaultList;
                });
                logSqlRequest("getTransferServers", list.size());
                return list.toArray(new TransferServer[list.size()]);
            }
        }
    }

    /**
     * Gets the authorised destinations.
     *
     * @param user
     *            the user
     *
     * @return the authorised destinations
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public List<String> getAuthorisedDestinations(final String user) throws DataBaseException {
        try (var rs = ecpds.getAuthorizedDestinations(user)) {
            final List<String> destinationList = new ArrayList<>();
            while (rs.next()) {
                destinationList.add(rs.getString("DES_NAME"));
            }
            logSqlRequest("getAuthorisedDestinations", destinationList.size());
            return destinationList;
        } catch (SQLException | IOException e) {
            _log.warn("getAuthorisedDestinations", e);
            throw new DataBaseException("getAuthorisedDestinations", e);
        }
    }

    /**
     * Gets the set of destination names that have at least one active proxy host assigned.
     *
     * @return the set of destination names with proxy hosts
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public Set<String> getDestinationNamesWithProxyHosts() throws DataBaseException {
        try (var rs = ecpds.getDestinationNamesWithProxyHosts()) {
            final Set<String> names = new java.util.HashSet<>();
            while (rs.next()) {
                names.add(rs.getString("DES_NAME"));
            }
            logSqlRequest("getDestinationNamesWithProxyHosts", names.size());
            return names;
        } catch (SQLException | IOException e) {
            _log.warn("getDestinationNamesWithProxyHosts", e);
            throw new DataBaseException("getDestinationNamesWithProxyHosts", e);
        }
    }

    /**
     * Gets the authorised hosts.
     *
     * @param user
     *            the user
     *
     * @return the authorised hosts
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public List<String> getAuthorisedHosts(final String user) throws DataBaseException {
        try (var rs = ecpds.getAuthorizedHosts(user)) {
            final List<String> hostList = new ArrayList<>();
            while (rs.next()) {
                hostList.add(rs.getString("HOS_NAME"));
            }
            logSqlRequest("getAuthorisedHosts", hostList.size());
            return hostList;
        } catch (SQLException | IOException e) {
            _log.warn("getAuthorisedHosts", e);
            throw new DataBaseException("getAuthorisedHosts", e);
        }
    }

    /**
     * Gets all (host, destination) pairs the user is authorised to access in a single combined query, avoiding two
     * separate round trips against the same permission tables.
     *
     * @param user
     *            the web user id
     *
     * @return map of host name → sorted list of authorised destination names
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public Map<String, List<String>> getAuthorisedHostsAndDestinations(final String user) throws DataBaseException {
        try (var rs = ecpds.getAuthorizedHostsAndDestinations(user)) {
            final Map<String, List<String>> result = new HashMap<>();
            while (rs.next()) {
                result.computeIfAbsent(rs.getString("HOS_NAME"), _ -> new ArrayList<>()).add(rs.getString("DES_NAME"));
            }
            logSqlRequest("getAuthorisedHostsAndDestinations", result.size());
            return result;
        } catch (SQLException | IOException e) {
            _log.warn("getAuthorisedHostsAndDestinations", e);
            throw new DataBaseException("getAuthorisedHostsAndDestinations", e);
        }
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
     */
    public Rates[] getRates(final Date fromDate, final Date toDate, final String caller, final String sourceHost)
            throws DataBaseException {
        try (var rs = ecpds.getRates(new Timestamp(fromDate.getTime()), new Timestamp(toDate.getTime()), caller,
                sourceHost)) {
            final List<Rates> list = new ArrayList<>();
            while (rs.next()) {
                final var rates = new Rates();
                rates.setDate(rs.getString("DATE"));
                rates.setTransferGroupName(rs.getString("TRG_NAME"));
                rates.setCount(rs.getLong("COUNT"));
                rates.setSize(rs.getLong("SIZE"));
                rates.setGetDuration(rs.getLong("DURATION"));
                list.add(rates);
            }
            logSqlRequest("getRates", list.size());
            return list.toArray(new Rates[list.size()]);
        } catch (SQLException | IOException e) {
            _log.warn("getRates", e);
            throw new DataBaseException("getRates", e);
        }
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
     */
    public Rates[] getRatesPerTransferServer(final Date fromDate, final Date toDate, final String caller,
            final String sourceHost) throws DataBaseException {
        try (var rs = ecpds.getRatesPerTransferServer(new Timestamp(fromDate.getTime()),
                new Timestamp(toDate.getTime()), caller, sourceHost)) {
            final List<Rates> list = new ArrayList<>();
            while (rs.next()) {
                final var rates = new Rates();
                rates.setDate(rs.getString("DATE"));
                rates.setTransferGroupName(rs.getString("TRG_NAME"));
                rates.setGetHost(rs.getString("DAF_GET_HOST"));
                rates.setCount(rs.getLong("COUNT"));
                rates.setSize(rs.getLong("SIZE"));
                rates.setGetDuration(rs.getLong("DURATION"));
                list.add(rates);
            }
            logSqlRequest("getRatesPerTransferServer", list.size());
            return list.toArray(new Rates[list.size()]);
        } catch (SQLException | IOException e) {
            _log.warn("getRatesPerTransferServer", e);
            throw new DataBaseException("getRatesPerTransferServer", e);
        }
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
     */
    public Rates[] getRatesPerFileSystem(final Date fromDate, final Date toDate, final String transferServerName,
            final String caller, final String sourceHost) throws DataBaseException {
        try (var rs = ecpds.getRatesPerFileSystem(new Timestamp(fromDate.getTime()), new Timestamp(toDate.getTime()),
                transferServerName, caller, sourceHost)) {
            final List<Rates> list = new ArrayList<>();
            while (rs.next()) {
                final var rates = new Rates();
                rates.setDate(rs.getString("DATE"));
                rates.setTransferGroupName(rs.getString("TRG_NAME"));
                rates.setGetHost(rs.getString("DAF_GET_HOST"));
                rates.setFileSystem(rs.getInteger("DAF_FILE_SYSTEM"));
                rates.setCount(rs.getLong("COUNT"));
                rates.setSize(rs.getLong("SIZE"));
                rates.setGetDuration(rs.getLong("DURATION"));
                list.add(rates);
            }
            logSqlRequest("getRatesPerFileSystem", list.size());
            return list.toArray(new Rates[list.size()]);
        } catch (SQLException | IOException e) {
            _log.warn("getRatesPerFileSystem", e);
            throw new DataBaseException("getRatesPerFileSystem", e);
        }
    }

    /**
     * Gets the transfer servers by data file id.
     *
     * @param dataFileId
     *            the data file id
     *
     * @return the transfer servers by data file id
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public TransferServer[] getTransferServersByDataFileId(final long dataFileId) throws DataBaseException {
        try (var it = ecpds.getTransferServersByDataFileId(dataFileId, TransferServer.class)) {
            final List<TransferServer> list = new ArrayList<>();
            while (it.hasNext()) {
                list.add(it.next());
            }
            logSqlRequest("getTransferServersByDataFileId", list.size());
            return list.toArray(new TransferServer[list.size()]);
        } catch (SQLException | IOException e) {
            _log.warn("getTransferServersByDataFileId", e);
            throw new DataBaseException("getTransferServersByDataFileId", e);
        }
    }

    /**
     * Gets the EC user count.
     *
     * @return the EC user count
     */
    public int getECUserCount() {
        try {
            return ecpds.getECUserCount();
        } catch (SQLException | IOException e) {
            _log.warn("getECUserCount", e);
        }
        return -1;
    }

    /**
     * Gets the destinations and hosts for type.
     *
     * @param type
     *            the type
     * @param paramLimit
     *            the param limit
     *
     * @return the destinations and hosts for type
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public Map<String, List<Host>> getDestinationsAndHostsForType(final String type, final int paramLimit)
            throws DataBaseException {
        try (var rs = ecpds.getDestinationsAndHostsForType(type, paramLimit)) {
            final var result = new HashMap<String, List<Host>>();
            List<Host> array = new ArrayList<>();
            String current = null;
            while (rs.next()) {
                final var desName = rs.getString("DES_NAME");
                if (current == null || !current.equals(desName)) {
                    result.put(current = desName, array = new ArrayList<>());
                }
                final var host = new Host();
                host.setType(rs.getString("HOS_TYPE"));
                host.setData(rs.getString("HOS_DATA"));
                host.setDir(rs.getString("HOS_DIR"));
                host.setHost(rs.getString("HOS_HOST"));
                host.setLogin(rs.getString("HOS_LOGIN"));
                host.setName(rs.getString("HOS_NAME"));
                host.setNetworkCode(rs.getString("HOS_NETWORK_CODE"));
                host.setNetworkName(rs.getString("HOS_NETWORK_NAME"));
                host.setNickname(rs.getString("HOS_NICKNAME"));
                host.setPasswd(rs.getString("HOS_PASSWD"));
                host.setTransferGroupName(rs.getString("TRG_NAME"));
                array.add(host);
            }
            logSqlRequest("getDestinationsAndHostsForType", result.size());
            return result;
        } catch (SQLException | IOException e) {
            _log.warn("getDestinationsAndHostsForType", e);
            throw new DataBaseException("getDestinationsAndHostsForType", e);
        }
    }

    /**
     * Gets the destination host.
     *
     * @param dest
     *            the dest
     * @param type
     *            the type
     *
     * @return the destination host
     */
    public Host[] getDestinationHost(final Destination dest, final String type) {
        return getDestinationHost(dest.getName(), type);
    }

    /**
     * Gets the destination host.
     *
     * @param dest
     *            the dest
     * @param type
     *            the type
     *
     * @return the destination host
     */
    public Host[] getDestinationHost(final String dest, final String type) {
        final List<Host> list = new ArrayList<>();
        try (var it = ecpds.getDestinationHost(dest, Host.class)) {
            while (it.hasNext()) {
                final var host = it.next();
                if (host.getActive() && (type == null || type.equals(host.getType()))) {
                    list.add(host);
                }
            }
        } catch (SQLException | IOException e) {
            _log.warn("getDestinationHost", e);
        }
        logSqlRequest("getDestinationHost", list.size());
        return list.toArray(new Host[list.size()]);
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
     */
    public ECUser[] getDestinationEcuser(final String destinationName) throws DataBaseException {
        try (var it = ecpds.getDestinationEcuser(destinationName, ECUser.class)) {
            final List<ECUser> list = new ArrayList<>();
            while (it.hasNext()) {
                list.add(it.next());
            }
            logSqlRequest("getDestinationEcuser", list.size());
            return list.toArray(new ECUser[list.size()]);
        } catch (SQLException | IOException e) {
            _log.warn("getDestinationEcuser", e);
            throw new DataBaseException("getDestinationEcuser", e);
        }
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
     */
    public IncomingPolicy[] getDestinationIncomingPolicy(final String destinationName) throws DataBaseException {
        try (var it = ecpds.getDestinationIncomingPolicy(destinationName, IncomingPolicy.class)) {
            final List<IncomingPolicy> list = new ArrayList<>();
            while (it.hasNext()) {
                list.add(it.next());
            }
            logSqlRequest("getDestinationIncomingPolicy", list.size());
            return list.toArray(new IncomingPolicy[list.size()]);
        } catch (SQLException | IOException e) {
            _log.warn("getDestinationIncomingPolicy", e);
            throw new DataBaseException("getDestinationIncomingPolicy", e);
        }
    }

    /**
     * Gets the incoming users for an incoming policy.
     *
     * @param policyId
     *            the policy id
     *
     * @return the incoming users
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public IncomingUser[] getIncomingUsersForIncomingPolicy(final String policyId) throws DataBaseException {
        try (var it = ecpds.getIncomingUsersForIncomingPolicy(policyId, IncomingUser.class)) {
            final List<IncomingUser> list = new ArrayList<>();
            while (it.hasNext()) {
                list.add(it.next());
            }
            logSqlRequest("getIncomingUsersForIncomingPolicy", list.size());
            return list.toArray(new IncomingUser[list.size()]);
        } catch (SQLException | IOException e) {
            _log.warn("getIncomingUsersForIncomingPolicy", e);
            throw new DataBaseException("getIncomingUsersForIncomingPolicy", e);
        }
    }

    /**
     * Gets the incoming users directly associated to a destination.
     *
     * @param destinationName
     *            the destination name
     *
     * @return the incoming users
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public IncomingUser[] getIncomingUsersForDestination(final String destinationName) throws DataBaseException {
        try (var it = ecpds.getIncomingUsersForDestination(destinationName, IncomingUser.class)) {
            final List<IncomingUser> list = new ArrayList<>();
            while (it.hasNext()) {
                list.add(it.next());
            }
            logSqlRequest("getIncomingUsersForDestination", list.size());
            return list.toArray(new IncomingUser[list.size()]);
        } catch (SQLException | IOException e) {
            _log.warn("getIncomingUsersForDestination", e);
            throw new DataBaseException("getIncomingUsersForDestination", e);
        }
    }

    public PortalSubscriber getPortalSubscriberByToken(final String token) {
        try (final var iterator = ecpds.getPortalSubscriberByToken(PortalSubscriber.class, token)) {
            return iterator.hasNext() ? iterator.next() : null;
        } catch (final Exception e) {
            _log.warn("getPortalSubscriberByToken({})", token, e);
            return null;
        }
    }

    public PortalSubscriber getPortalSubscriberByEmailAndUser(final String email, final String inuId) {
        try (final var iterator = ecpds.getPortalSubscriberByEmailAndUser(PortalSubscriber.class, email, inuId)) {
            return iterator.hasNext() ? iterator.next() : null;
        } catch (final Exception e) {
            _log.warn("getPortalSubscriberByEmailAndUser({}, {})", email, inuId, e);
            return null;
        }
    }

    public PortalSubscriber findActiveSubscriberByPassword(final String inuId, final String password) {
        try (final var iterator = ecpds.getPortalSubscribersByIncomingUser(PortalSubscriber.class, inuId)) {
            while (iterator.hasNext()) {
                final var sub = iterator.next();
                if (sub.getPsbActive() && password.equals(sub.getPsbPassword())) {
                    return sub;
                }
            }
        } catch (final Exception e) {
            _log.warn("findActiveSubscriberByPassword({})", inuId, e);
        }
        return null;
    }

    public List<PortalSubscriber> getPortalSubscribersByUser(final String inuId) {
        final var list = new ArrayList<PortalSubscriber>();
        try (final var iterator = ecpds.getPortalSubscribersByIncomingUser(PortalSubscriber.class, inuId)) {
            while (iterator.hasNext()) {
                list.add(iterator.next());
            }
        } catch (final Exception e) {
            _log.warn("getPortalSubscribersByUser({})", inuId, e);
        }
        return list;
    }

    public PortalSubscriber getPortalSubscriberById(final long id) {
        try {
            final var sub = new PortalSubscriber();
            sub.setPsbId(id);
            return get(sub);
        } catch (final Exception e) {
            _log.warn("getPortalSubscriberById({})", id, e);
            return null;
        }
    }

    /**
     * Gets the incoming policies for an incoming user.
     *
     * @param userId
     *            the user id
     *
     * @return the incoming policies
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public IncomingPolicy[] getIncomingPoliciesForIncomingUser(final String userId) throws DataBaseException {
        try (var it = ecpds.getIncomingPoliciesForIncomingUser(userId, IncomingPolicy.class)) {
            final List<IncomingPolicy> list = new ArrayList<>();
            while (it.hasNext()) {
                list.add(it.next());
            }
            logSqlRequest("getIncomingPoliciesForIncomingUser", list.size());
            return list.toArray(new IncomingPolicy[list.size()]);
        } catch (SQLException | IOException e) {
            _log.warn("getIncomingPoliciesForIncomingUser", e);
            throw new DataBaseException("getIncomingPoliciesForIncomingUser", e);
        }
    }

    /**
     * Gets the operations for an incoming user.
     *
     * @param userId
     *            the user id
     *
     * @return the operations
     */
    public Operation[] getOperationsForIncomingUser(final String userId) {
        try (final var mutex = operationsCache.getMutex(userId)) {
            synchronized (mutex.lock()) {
                final var list = operationsCache.computeIfAbsent(userId, k -> {
                    final List<Operation> defaultList = new ArrayList<>();
                    try (var it = ecpds.getIncomingPermissionsForIncomingUser(k, IncomingPermission.class)) {
                        while (it.hasNext()) {
                            defaultList.add(it.next().getOperation());
                        }
                    } catch (SQLException | IOException e) {
                        _log.warn("getOperationsForIncomingUser", e);
                    }
                    operationsCache.put(k, defaultList, CACHE_TIMEOUT);
                    return defaultList;
                });
                logSqlRequest("getOperationsForIncomingUser", list.size());
                return list.toArray(new Operation[list.size()]);
            }
        }
    }

    /**
     * Gets the destinations for an incoming policy.
     *
     * @param policyId
     *            the policy id
     *
     * @return the destinations
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public Destination[] getDestinationsForIncomingPolicy(final String policyId) throws DataBaseException {
        try (var it = ecpds.getDestinationsForIncomingPolicy(policyId, Destination.class)) {
            final List<Destination> list = new ArrayList<>();
            while (it.hasNext()) {
                list.add(it.next());
            }
            logSqlRequest("getDestinationsForIncomingPolicy", list.size());
            return list.toArray(new Destination[list.size()]);
        } catch (SQLException | IOException e) {
            _log.warn("getDestinationsForIncomingPolicy", e);
            throw new DataBaseException("getDestinationsForIncomingPolicy", e);
        }
    }

    /**
     * Gets the destinations.
     *
     * @param name
     *            the name
     *
     * @return the destinations
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public Destination[] getDestinations(final String name) throws DataBaseException {
        try (var it = ecpds.getDestinations(name, Destination.class)) {
            final List<Destination> list = new ArrayList<>();
            while (it.hasNext()) {
                final var destination = it.next();
                if (name != null && name.equals(destination.getName())) {
                    // Let's put the initial Destination at the top of the list!
                    list.add(0, destination);
                } else {
                    list.add(destination);
                }
            }
            logSqlRequest("getDestinations", list.size());
            return list.toArray(new Destination[list.size()]);
        } catch (SQLException | IOException e) {
            _log.warn("getDestinations", e);
            throw new DataBaseException("getDestinations", e);
        }
    }

    /**
     * Gets the destinations.
     *
     * @param monitored
     *            only monitored destinations?
     *
     * @return the destinations
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public Destination[] getDestinationArray(final boolean monitored) throws DataBaseException {
        try (var it = ecpds.getDestinationArray(monitored, Destination.class)) {
            final List<Destination> list = new ArrayList<>();
            while (it.hasNext()) {
                list.add(it.next());
            }
            logSqlRequest("getDestinationArray", list.size());
            return list.toArray(new Destination[list.size()]);
        } catch (SQLException | IOException e) {
            _log.warn("getDestinationArray", e);
            throw new DataBaseException("getDestinationArray", e);
        }
    }

    /**
     * Gets the destinations for incoming user.
     *
     * @param userId
     *            the uid
     *
     * @return the destinations for incoming user
     */
    public Destination[] getDestinationsForIncomingUser(final String userId) {
        final var key = "FIU$" + userId;
        try (final var mutex = destinationsCache.getMutex(key)) {
            synchronized (mutex.lock()) {
                final var list = destinationsCache.computeIfAbsent(key, k -> {
                    final List<Destination> defaultList = new ArrayList<>();
                    try (var it = ecpds.getDestinationsForIncomingUser(userId, Destination.class)) {
                        while (it.hasNext()) {
                            defaultList.add(it.next());
                        }
                    } catch (SQLException | IOException e) {
                        _log.warn("getDestinationsForIncomingUser", e);
                    }
                    destinationsCache.put(k, defaultList, CACHE_TIMEOUT);
                    return defaultList;
                });
                logSqlRequest("getDestinationsForIncomingUser", list.size());
                return list.toArray(new Destination[list.size()]);
            }
        }
    }

    /**
     * Gets the destinations by user policies.
     *
     * @param userId
     *            the user id
     *
     * @return the destinations by user policies
     */
    public Destination[] getDestinationsByUserPolicies(final String userId) {
        final var key = "BUP$" + userId;
        try (final var mutex = destinationsCache.getMutex(key)) {
            synchronized (mutex.lock()) {
                final var list = destinationsCache.computeIfAbsent(key, k -> {
                    final List<Destination> defaultList = new ArrayList<>();
                    try (var it = ecpds.getDestinationsByUserPolicies(userId, Destination.class)) {
                        while (it.hasNext()) {
                            defaultList.add(it.next());
                        }
                    } catch (SQLException | IOException e) {
                        _log.warn("getDestinationsByUserPolicies", e);
                    }
                    destinationsCache.put(k, defaultList, CACHE_TIMEOUT);
                    return defaultList;
                });
                logSqlRequest("getDestinationsByUserPolicies", list.size());
                return list.toArray(new Destination[list.size()]);
            }
        }
    }

    /**
     * Gets the incoming permissions for incoming user.
     *
     * @param userId
     *            the user id
     *
     * @return the incoming permissions for incoming user
     */
    public List<IncomingPermission> getIncomingPermissionsForIncomingUser(final String userId) {
        try (final var mutex = incomingPermissionCache.getMutex(userId)) {
            synchronized (mutex.lock()) {
                final var list = incomingPermissionCache.computeIfAbsent(userId, k -> {
                    final List<IncomingPermission> defaultList = new ArrayList<>();
                    try (var it = ecpds.getIncomingPermissionsForIncomingUser(k, IncomingPermission.class)) {
                        while (it.hasNext()) {
                            defaultList.add(it.next());
                        }
                    } catch (SQLException | IOException e) {
                        _log.warn("getIncomingPermissionsForIncomingUser", e);
                    }
                    incomingPermissionCache.put(k, defaultList, CACHE_TIMEOUT);
                    return defaultList;
                });
                logSqlRequest("getIncomingPermissionsForIncomingUser", list.size());
                return list;
            }
        }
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
     */
    public Destination[] getDestinationAliases(final String name, final String mode) throws DataBaseException {
        try (var it = ecpds.getDestinationAliases(name, mode, Destination.class)) {
            final List<Destination> list = new ArrayList<>();
            while (it.hasNext()) {
                list.add(it.next());
            }
            logSqlRequest("getDestinationAliases", list.size());
            return list.toArray(new Destination[list.size()]);
        } catch (SQLException | IOException e) {
            _log.warn("getDestinationAliases", e);
            throw new DataBaseException("getDestinationAliases", e);
        }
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
     */
    public Alias[] getAliases(final String name, final String mode) throws DataBaseException {
        try (var it = ecpds.getDestinationAliases(name, mode, Alias.class)) {
            final List<Alias> list = new ArrayList<>();
            while (it.hasNext()) {
                list.add(it.next());
            }
            logSqlRequest("getAliases", list.size());
            return list.toArray(new Alias[list.size()]);
        } catch (SQLException | IOException e) {
            _log.warn("getAliases", e);
            throw new DataBaseException("getAliases", e);
        }
    }

    /**
     * Purge data base.
     *
     * @param milliseconds
     *            the milliseconds
     *
     * @return the int
     */
    public int purgeDataBase(final long milliseconds) {
        final var purgeTime = System.currentTimeMillis() - milliseconds;
        try {
            return ecpds.purgeDataBase(new Timestamp(System.currentTimeMillis()), new java.sql.Date(purgeTime),
                    new java.sql.Time(purgeTime));
        } catch (SQLException | IOException e) {
            _log.warn("purgeDataBase", e);
        }
        return -1;
    }

    /**
     * Reschedule all data transfers belonging to a specific group to the current time.
     *
     * @param groupBy
     *            the group by
     *
     * @return the int
     */
    public int resetDataTransferSchedulesByGroup(final String groupBy) {
        try {
            return ecpds.resetDataTransferSchedulesByGroup(groupBy);
        } catch (SQLException | IOException e) {
            _log.warn("resetDataTransferSchedulesByGroup", e);
        }
        return -1;
    }

    /**
     * Purge data files.
     *
     * @param dataFileId
     *            the data file id
     *
     * @return the int
     */
    public int purgeDataFile(final long dataFileId) {
        try {
            return ecpds.purgeDataFile(dataFileId);
        } catch (SQLException | IOException e) {
            _log.warn("purgeDataFile", e);
        }
        return -1;
    }

    /**
     * Gets the bad data transfers count.
     *
     * @return the bad data transfers count
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public Map<String, Integer> getBadDataTransfersCount() throws DataBaseException {
        try (var rs = ecpds.getBadDataTransfersCount()) {
            final var result = new HashMap<String, Integer>();
            while (rs.next()) {
                result.put(rs.getString("DES_NAME"), rs.getInteger("COUNT"));
            }
            logSqlRequest("getBadDataTransfersCount", result.size());
            return result;
        } catch (SQLException | IOException e) {
            _log.warn("getBadDataTransfersCount", e);
            throw new DataBaseException("getBadDataTransfersCount", e);
        }
    }

    /**
     * Allow getting a value cached by the caller.
     *
     * @author Laurent_Gougeon
     *
     */
    public interface DataTransferCache {
        /**
         * Try getting the DataTransfer from the cache. If it is not in the cache then the original DataTransfer should
         * be returned.
         *
         * @param transfer
         *            the data transfer
         *
         * @return the data transfer
         */
        DataTransfer getFromCache(DataTransfer transfer);
    }

    /**
     * Gets the data transfers by host name.
     *
     * @param cache
     *            the data transfer cache
     * @param hostName
     *            the host name
     * @param from
     *            the from
     * @param to
     *            the to
     *
     * @return the data transfers by host name
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public Collection<DataTransfer> getDataTransfersByHostName(final DataTransferCache cache, final String hostName,
            final Date from, final Date to) throws DataBaseException {
        try (var rs = ecpds.getDataTransfersByHostName(hostName, new Timestamp(from.getTime()),
                new Timestamp(to.getTime()))) {
            final var hosts = new HashMap<String, Host>();
            final List<DataTransfer> array = new ArrayList<>();
            while (rs.next()) {
                final var file = new DataFile();
                file.setId(rs.getLong("DAF_ID"));
                file.setSize(rs.getLong("DAT_SIZE"));
                file.setTimeStep(rs.getLong("DAT_TIME_STEP"));
                final var transfer = new DataTransfer();
                transfer.setId(rs.getLong("DAT_ID"));
                transfer.setDataFileId(file.getId());
                transfer.setDataFile(file);
                transfer.setSize(rs.getLong("DAT_SIZE"));
                transfer.setTimeStep(rs.getLong("DAT_TIME_STEP"));
                transfer.setDestinationName(rs.getString("DES_NAME"));
                transfer.setTransferServerName(rs.getString("TRS_NAME"));
                transfer.setTarget(rs.getString("DAT_TARGET"));
                transfer.setStatusCode(rs.getString("STA_CODE"));
                transfer.setUserStatus(rs.getString("DAT_USER_STATUS"));
                transfer.setSent(rs.getLong("DAT_SENT"));
                transfer.setDuration(rs.getLong("DAT_DURATION"));
                transfer.setPriority(rs.getInt("DAT_PRIORITY"));
                transfer.setRetryTime(rs.getTimestamp("DAT_RETRY_TIME"));
                transfer.setQueueTime(rs.getTimestamp("DAT_QUEUE_TIME"));
                transfer.setScheduledTime(rs.getTimestamp("DAT_SCHEDULED_TIME"));
                _setHost(this, transfer, rs.getString("HOS_NAME"), hosts);
                array.add(cache.getFromCache(transfer));
            }
            logSqlRequest("getDataTransfersByHostName", array.size());
            return array;
        } catch (SQLException | IOException e) {
            _log.warn("getDataTransfersByHostName", e);
            throw new DataBaseException("getDataTransfersByHostName", e);
        }
    }

    /**
     * Gets the last N data transfers for the given host, ordered by most recent first (no date filter).
     *
     * @param cache
     *            the data transfer cache
     * @param hostName
     *            the host name
     * @param limit
     *            maximum number of rows to return
     *
     * @return collection of DataTransfer objects
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public Collection<DataTransfer> getLastDataTransfersByHostName(final DataTransferCache cache, final String hostName,
            final int limit) throws DataBaseException {
        try (var rs = ecpds.getLastDataTransfersByHostName(hostName, limit)) {
            final var hosts = new HashMap<String, Host>();
            final List<DataTransfer> array = new ArrayList<>();
            while (rs.next()) {
                final var file = new DataFile();
                file.setId(rs.getLong("DAF_ID"));
                file.setSize(rs.getLong("DAT_SIZE"));
                file.setTimeStep(rs.getLong("DAT_TIME_STEP"));
                final var transfer = new DataTransfer();
                transfer.setId(rs.getLong("DAT_ID"));
                transfer.setDataFileId(file.getId());
                transfer.setDataFile(file);
                transfer.setSize(rs.getLong("DAT_SIZE"));
                transfer.setTimeStep(rs.getLong("DAT_TIME_STEP"));
                transfer.setDestinationName(rs.getString("DES_NAME"));
                transfer.setTransferServerName(rs.getString("TRS_NAME"));
                transfer.setTarget(rs.getString("DAT_TARGET"));
                transfer.setStatusCode(rs.getString("STA_CODE"));
                transfer.setUserStatus(rs.getString("DAT_USER_STATUS"));
                transfer.setSent(rs.getLong("DAT_SENT"));
                transfer.setDuration(rs.getLong("DAT_DURATION"));
                transfer.setPriority(rs.getInt("DAT_PRIORITY"));
                transfer.setRetryTime(rs.getTimestamp("DAT_RETRY_TIME"));
                transfer.setQueueTime(rs.getTimestamp("DAT_QUEUE_TIME"));
                transfer.setScheduledTime(rs.getTimestamp("DAT_SCHEDULED_TIME"));
                _setHost(this, transfer, rs.getString("HOS_NAME"), hosts);
                array.add(cache.getFromCache(transfer));
            }
            logSqlRequest("getLastDataTransfersByHostName", array.size());
            return array;
        } catch (SQLException | IOException e) {
            _log.warn("getLastDataTransfersByHostName", e);
            throw new DataBaseException("getLastDataTransfersByHostName", e);
        }
    }

    /**
     * Gets the data transfers by destination and meta data.
     *
     * @param from
     *            the from
     * @param to
     *            the to
     * @param destinationName
     *            the destination name
     * @param metaStream
     *            the meta stream
     * @param metaTime
     *            the meta time
     *
     * @return the data transfers by destination and meta data
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public Map<Long, DataTransfer> getDataTransfersByDestinationAndMetaData(final Date from, final Date to,
            final String destinationName, final String metaStream, final String metaTime) throws DataBaseException {
        try (var rs = ecpds.getDataTransfersByDestinationAndMetaData(new Timestamp(from.getTime()),
                new Timestamp(to.getTime()), destinationName, metaStream, metaTime)) {
            final var hashtable = new HashMap<Long, DataTransfer>();
            final var hosts = new HashMap<String, Host>();
            while (rs.next()) {
                final var file = new DataFile();
                file.setId(rs.getLong("DAF_ID"));
                file.setSize(rs.getLong("DAF_SIZE"));
                file.setTimeStep(rs.getLong("DAF_TIME_STEP"));
                file.setMetaStream(rs.getString("DAF_META_STREAM"));
                file.setMetaTarget(rs.getString("DAF_META_TARGET"));
                file.setMetaTime(rs.getString("DAF_META_TIME"));
                file.setMetaType(rs.getString("DAF_META_TYPE"));
                file.setArrivedTime(rs.getTimestamp("DAF_ARRIVED_TIME"));
                file.setTimeBase(rs.getTimestamp("DAF_TIME_BASE"));
                final var transfer = new DataTransfer();
                transfer.setId(rs.getLong("DAT_ID"));
                transfer.setDataFileId(file.getId());
                transfer.setDataFile(file);
                transfer.setDestinationName(rs.getString("DES_NAME"));
                transfer.setTransferServerName(rs.getString("TRS_NAME"));
                transfer.setTarget(rs.getString("DAT_TARGET"));
                transfer.setStatusCode(rs.getString("STA_CODE"));
                transfer.setUserStatus(rs.getString("DAT_USER_STATUS"));
                transfer.setSent(rs.getLong("DAT_SENT"));
                transfer.setDuration(rs.getLong("DAT_DURATION"));
                transfer.setPriority(rs.getInt("DAT_PRIORITY"));
                transfer.setRetryTime(rs.getTimestamp("DAT_RETRY_TIME"));
                transfer.setQueueTime(rs.getTimestamp("DAT_QUEUE_TIME"));
                transfer.setScheduledTime(rs.getTimestamp("DAT_SCHEDULED_TIME"));
                transfer.setFinishTime(rs.getTimestamp("DAT_FINISH_TIME"));
                transfer.setFirstFinishTime(rs.getTimestamp("DAT_FIRST_FINISH_TIME"));
                transfer.setIdentity(rs.getString("DAT_IDENTITY"));
                final Long dafMoveId = rs.getLong("DAF_MOV_ID");
                if (dafMoveId != null) {
                    final var dafMov = getMonitoringValue(dafMoveId);
                    file.setMonitoringValueId(dafMov.getId());
                    file.setMonitoringValue(dafMov);
                }
                final Long datMoveId = rs.getLong("DAT_MOV_ID");
                if (datMoveId != null) {
                    final var datMov = getMonitoringValue(datMoveId);
                    transfer.setMonitoringValueId(datMov.getId());
                    transfer.setMonitoringValue(datMov);
                }
                _setHost(this, transfer, rs.getString("HOS_NAME"), hosts);
                hashtable.put(transfer.getId(), transfer);
            }
            logSqlRequest("getDataTransfersByDestinationAndMetaData", hashtable.size());
            return hashtable;
        } catch (SQLException | IOException e) {
            _log.warn("getDataTransfersByDestinationAndMetaData", e);
            throw new DataBaseException("getDataTransfersByDestinationAndMetaData", e);
        }
    }

    /** The Constant _SET_HOS_NAME. */
    private static final int _SET_HOS_NAME = 0;

    /** The Constant _SET_HOS_NAME_BACKUP. */
    private static final int _SET_HOS_NAME_BACKUP = 1;

    /** The Constant _SET_HOS_NAME_PROXY. */
    private static final int _SET_HOS_NAME_PROXY = 2;

    /**
     * Sets the host.
     *
     * @param db
     *            the db
     * @param object
     *            the object
     * @param hostName
     *            the host name
     * @param hosts
     *            the hosts
     *
     * @throws DataBaseException
     *             the data base exception
     */
    private static void _setHost(final DataBase db, final Object object, final String hostName,
            final HashMap<String, Host> hosts) throws DataBaseException {
        _setHost(db, object, hostName, hosts, _SET_HOS_NAME);
    }

    /**
     * Sets the host.
     *
     * @param db
     *            the db
     * @param object
     *            the object
     * @param hostName
     *            the host name
     * @param hosts
     *            the hosts
     * @param option
     *            the option
     *
     * @throws DataBaseException
     *             the data base exception
     */
    private static void _setHost(final DataBase db, final Object object, final String hostName,
            final HashMap<String, Host> hosts, final int option) throws DataBaseException {
        Host host = null;
        if (hostName != null && (host = hosts.get(hostName)) == null && (host = db.getHost(hostName)) != null) {
            hosts.put(hostName, host);
        }
        if (object instanceof final TransferHistory history) {
            history.setHostName(hostName);
            history.setHost(host);
        } else if (object instanceof final DataTransfer transfer) {
            switch (option) {
            case _SET_HOS_NAME:
                transfer.setHostName(hostName);
                transfer.setHost(host);
                break;
            case _SET_HOS_NAME_BACKUP:
                transfer.setBackupHostName(hostName);
                transfer.setBackupHost(host);
                break;
            case _SET_HOS_NAME_PROXY:
                transfer.setProxyHostName(hostName);
                transfer.setProxyHost(host);
                break;
            default:
                break;
            }
        }
    }

    /**
     * Gets the data transfer not done on date.
     *
     * @return the data transfer not done on date
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public Collection<DataTransfer> getDataTransferNotDoneOnDate() throws DataBaseException {
        try (var rs = ecpds.getDataTransferNotDoneOnDate(new Timestamp(System.currentTimeMillis()))) {
            final var hosts = new HashMap<String, Host>();
            final List<DataTransfer> array = new ArrayList<>();
            while (rs.next()) {
                final var file = new DataFile();
                file.setId(rs.getLong("DAF_ID"));
                file.setSize(rs.getLong("DAF_SIZE"));
                file.setTimeStep(rs.getLong("DAF_TIME_STEP"));
                file.setMetaStream(rs.getString("DAF_META_STREAM"));
                file.setMetaTarget(rs.getString("DAF_META_TARGET"));
                file.setMetaTime(rs.getString("DAF_META_TIME"));
                file.setMetaType(rs.getString("DAF_META_TYPE"));
                file.setArrivedTime(rs.getTimestamp("DAF_ARRIVED_TIME"));
                file.setTimeBase(rs.getTimestamp("DAF_TIME_BASE"));
                final var transfer = new DataTransfer();
                transfer.setId(rs.getLong("DAT_ID"));
                transfer.setIdentity(rs.getString("DAT_IDENTITY"));
                transfer.setDataFileId(file.getId());
                transfer.setDataFile(file);
                transfer.setDestinationName(rs.getString("DES_NAME"));
                transfer.setTransferServerName(rs.getString("TRS_NAME"));
                transfer.setTarget(rs.getString("DAT_TARGET"));
                transfer.setStatusCode(rs.getString("STA_CODE"));
                transfer.setUserStatus(rs.getString("DAT_USER_STATUS"));
                transfer.setSent(rs.getLong("DAT_SENT"));
                transfer.setDuration(rs.getLong("DAT_DURATION"));
                transfer.setPriority(rs.getInt("DAT_PRIORITY"));
                transfer.setRetryTime(rs.getTimestamp("DAT_RETRY_TIME"));
                transfer.setQueueTime(rs.getTimestamp("DAT_QUEUE_TIME"));
                transfer.setScheduledTime(rs.getTimestamp("DAT_SCHEDULED_TIME"));
                transfer.setFinishTime(rs.getTimestamp("DAT_FINISH_TIME"));
                transfer.setFirstFinishTime(rs.getTimestamp("DAT_FIRST_FINISH_TIME"));
                final Long dafMoveId = rs.getLong("DAF_MOV_ID");
                if (dafMoveId != null) {
                    final var dafMov = getMonitoringValue(dafMoveId);
                    file.setMonitoringValueId(dafMov.getId());
                    file.setMonitoringValue(dafMov);
                }
                final Long datMoveId = rs.getLong("DAT_MOV_ID");
                if (datMoveId != null) {
                    final var datMov = getMonitoringValue(datMoveId);
                    transfer.setMonitoringValueId(datMov.getId());
                    transfer.setMonitoringValue(datMov);
                }
                _setHost(this, transfer, rs.getString("HOS_NAME"), hosts);
                array.add(transfer);
            }
            logSqlRequest("getDataTransferNotDoneOnDate", array.size());
            return array;
        } catch (SQLException | IOException e) {
            _log.warn("getDataTransferNotDoneOnDate", e);
            throw new DataBaseException("getDataTransferNotDoneOnDate", e);
        }
    }

    /**
     * Gets the data transfers by transfer server name.
     *
     * @param cache
     *            the data transfer cache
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
     */
    public Collection<DataTransfer> getDataTransfersByTransferServerName(final DataTransferCache cache,
            final String name, final Date from, final Date to) throws DataBaseException {
        try (var rs = ecpds.getDataTransfersPerTransferServer(name, new Timestamp(from.getTime()),
                new Timestamp(to.getTime()))) {
            final var hosts = new HashMap<String, Host>();
            final List<DataTransfer> array = new ArrayList<>();
            while (rs.next()) {
                final var file = new DataFile();
                file.setId(rs.getLong("DAF_ID"));
                file.setSize(rs.getLong("DAT_SIZE"));
                file.setTimeStep(rs.getLong("DAT_TIME_STEP"));
                final var transfer = new DataTransfer();
                transfer.setId(rs.getLong("DAT_ID"));
                transfer.setDataFileId(file.getId());
                transfer.setDataFile(file);
                transfer.setSize(rs.getLong("DAT_SIZE"));
                transfer.setTimeStep(rs.getLong("DAT_TIME_STEP"));
                transfer.setDestinationName(rs.getString("DES_NAME"));
                transfer.setTransferServerName(rs.getString("TRS_NAME"));
                transfer.setTarget(rs.getString("DAT_TARGET"));
                transfer.setStatusCode(rs.getString("STA_CODE"));
                transfer.setUserStatus(rs.getString("DAT_USER_STATUS"));
                transfer.setSent(rs.getLong("DAT_SENT"));
                transfer.setDuration(rs.getLong("DAT_DURATION"));
                transfer.setPriority(rs.getInt("DAT_PRIORITY"));
                transfer.setRetryTime(rs.getTimestamp("DAT_RETRY_TIME"));
                transfer.setQueueTime(rs.getTimestamp("DAT_QUEUE_TIME"));
                transfer.setScheduledTime(rs.getTimestamp("DAT_SCHEDULED_TIME"));
                _setHost(this, transfer, rs.getString("HOS_NAME"), hosts);
                array.add(cache.getFromCache(transfer));
            }
            logSqlRequest("getDataTransfersByTransferServerName", array.size());
            return array;
        } catch (SQLException | IOException e) {
            _log.warn("getDataTransfersByTransferServerName", e);
            throw new DataBaseException("getDataTransfersByTransferServerName", e);
        }
    }

    /**
     * Gets the sql like formatted string.
     *
     * @param search
     *            the search
     *
     * @return the string
     */
    private static String getSQLLikeFormattedString(final String search) {
        if (search == null || "".equals(search.trim())) {
            return "%";
        }
        final var result = new StringBuilder();
        for (final char c : search.toCharArray()) {
            switch (c) {
            case '%':
                result.append("\\%");
                break;
            case '_':
                result.append("\\_");
                break;
            case '*':
                result.append('%');
                break;
            case '?':
                result.append('_');
                break;
            default:
                result.append(c);
                break;
            }
        }
        return result.toString();
    }

    /**
     * Gets the initial data transfer events.
     *
     * @param from
     *            the from
     * @param to
     *            the to
     *
     * @return the initial data transfer events
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    public CloseableIterator<DataTransfer> getInitialDataTransferEventsIterator(final Date from, final Date to)
            throws DataBaseException, SQLException, IOException {
        return new CloseableIterator<>() {
            final HashMap<String, Host> hosts = new HashMap<>();
            final DBResultSet rs = ecpds.getInitialDataTransferEvents(new Timestamp(from.getTime()),
                    new Timestamp(to.getTime()));

            @Override
            public boolean hasNext() {
                try {
                    return rs.next();
                } catch (final SQLException _) {
                    return false;
                }
            }

            @Override
            public DataTransfer next() {
                DataTransfer transfer = null;
                try {
                    final var identity = rs.getString("DAT_IDENTITY");
                    if (identity != null) {
                        final var file = new DataFile();
                        file.setId(rs.getLong("DAF_ID"));
                        file.setSize(rs.getLong("DAF_SIZE"));
                        file.setTimeStep(rs.getLong("DAF_TIME_STEP"));
                        file.setMetaStream(rs.getString("DAF_META_STREAM"));
                        file.setMetaTarget(rs.getString("DAF_META_TARGET"));
                        file.setMetaTime(rs.getString("DAF_META_TIME"));
                        file.setMetaType(rs.getString("DAF_META_TYPE"));
                        file.setArrivedTime(rs.getTimestamp("DAF_ARRIVED_TIME"));
                        file.setTimeBase(rs.getTimestamp("DAF_TIME_BASE"));
                        transfer = new DataTransfer();
                        transfer.setIdentity(identity);
                        transfer.setId(rs.getLong("DAT_ID"));
                        transfer.setDataFileId(file.getId());
                        transfer.setDataFile(file);
                        transfer.setDestinationName(rs.getString("DES_NAME"));
                        transfer.setTransferServerName(rs.getString("TRS_NAME"));
                        transfer.setTarget(rs.getString("DAT_TARGET"));
                        transfer.setStatusCode(rs.getString("STA_CODE"));
                        transfer.setUserStatus(rs.getString("DAT_USER_STATUS"));
                        transfer.setSent(rs.getLong("DAT_SENT"));
                        transfer.setDuration(rs.getLong("DAT_DURATION"));
                        transfer.setPriority(rs.getInt("DAT_PRIORITY"));
                        transfer.setRetryTime(rs.getTimestamp("DAT_RETRY_TIME"));
                        transfer.setQueueTime(rs.getTimestamp("DAT_QUEUE_TIME"));
                        transfer.setScheduledTime(rs.getTimestamp("DAT_SCHEDULED_TIME"));
                        transfer.setFinishTime(rs.getTimestamp("DAT_FINISH_TIME"));
                        transfer.setFirstFinishTime(rs.getTimestamp("DAT_FIRST_FINISH_TIME"));
                        final Long dafMoveId = rs.getLong("DAF_MOV_ID");
                        if (dafMoveId != null) {
                            final var dafMov = getMonitoringValue(dafMoveId);
                            file.setMonitoringValueId(dafMov.getId());
                            file.setMonitoringValue(dafMov);
                        }
                        final Long datMoveId = rs.getLong("DAT_MOV_ID");
                        if (datMoveId != null) {
                            final var datMov = getMonitoringValue(datMoveId);
                            transfer.setMonitoringValueId(datMov.getId());
                            transfer.setMonitoringValue(datMov);
                        }
                        _setHost(ECpdsBase.this, transfer, rs.getString("HOS_NAME"), hosts);
                    }
                } catch (final Throwable e) {
                    _log.warn("getInitialDataTransferEventsIterator", e);
                }
                return transfer;
            }

            @Override
            public void close() {
                if (rs != null) {
                    rs.close();
                }
            }
        };
    }

    /**
     * Gets the initial data transfer events.
     *
     * @param from
     *            the from
     * @param to
     *            the to
     *
     * @return the initial data transfer events
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public Collection<DataTransfer> getInitialDataTransferEvents(final Date from, final Date to)
            throws DataBaseException {
        try (var rs = ecpds.getInitialDataTransferEvents(new Timestamp(from.getTime()), new Timestamp(to.getTime()))) {
            final var hosts = new HashMap<String, Host>();
            final var hashtable = new HashMap<String, DataTransfer>();
            while (rs.next()) {
                final var identity = rs.getString("DAT_IDENTITY");
                if (identity != null && !hashtable.containsKey(identity)) {
                    final var file = new DataFile();
                    file.setId(rs.getLong("DAF_ID"));
                    file.setSize(rs.getLong("DAF_SIZE"));
                    file.setTimeStep(rs.getLong("DAF_TIME_STEP"));
                    file.setMetaStream(rs.getString("DAF_META_STREAM"));
                    file.setMetaTarget(rs.getString("DAF_META_TARGET"));
                    file.setMetaTime(rs.getString("DAF_META_TIME"));
                    file.setMetaType(rs.getString("DAF_META_TYPE"));
                    file.setArrivedTime(rs.getTimestamp("DAF_ARRIVED_TIME"));
                    file.setTimeBase(rs.getTimestamp("DAF_TIME_BASE"));
                    final var transfer = new DataTransfer();
                    transfer.setIdentity(identity);
                    transfer.setId(rs.getLong("DAT_ID"));
                    transfer.setDataFileId(file.getId());
                    transfer.setDataFile(file);
                    transfer.setDestinationName(rs.getString("DES_NAME"));
                    transfer.setTransferServerName(rs.getString("TRS_NAME"));
                    transfer.setTarget(rs.getString("DAT_TARGET"));
                    transfer.setStatusCode(rs.getString("STA_CODE"));
                    transfer.setUserStatus(rs.getString("DAT_USER_STATUS"));
                    transfer.setSent(rs.getLong("DAT_SENT"));
                    transfer.setDuration(rs.getLong("DAT_DURATION"));
                    transfer.setPriority(rs.getInt("DAT_PRIORITY"));
                    transfer.setRetryTime(rs.getTimestamp("DAT_RETRY_TIME"));
                    transfer.setQueueTime(rs.getTimestamp("DAT_QUEUE_TIME"));
                    transfer.setScheduledTime(rs.getTimestamp("DAT_SCHEDULED_TIME"));
                    transfer.setFinishTime(rs.getTimestamp("DAT_FINISH_TIME"));
                    transfer.setFirstFinishTime(rs.getTimestamp("DAT_FIRST_FINISH_TIME"));
                    final Long dafMoveId = rs.getLong("DAF_MOV_ID");
                    if (dafMoveId != null) {
                        final var dafMov = getMonitoringValue(dafMoveId);
                        file.setMonitoringValueId(dafMov.getId());
                        file.setMonitoringValue(dafMov);
                    }
                    final Long datMoveId = rs.getLong("DAT_MOV_ID");
                    if (datMoveId != null) {
                        final var datMov = getMonitoringValue(datMoveId);
                        transfer.setMonitoringValueId(datMov.getId());
                        transfer.setMonitoringValue(datMov);
                    }
                    _setHost(this, transfer, rs.getString("HOS_NAME"), hosts);
                    hashtable.put(identity, transfer);
                }
            }
            logSqlRequest("getInitialDataTransferEvents", hashtable.size());
            return hashtable.values();
        } catch (SQLException | IOException e) {
            _log.warn("getInitialDataTransferEvents", e);
            throw new DataBaseException("getInitialDataTransferEvents", e);
        }
    }

    /**
     * Gets the sorted data transfers by status code and date. This is used on the transfer page!
     *
     * @param cache
     *            the data transfer cache
     * @param status
     *            the status
     * @param from
     *            the from
     * @param to
     *            the to
     * @param fileName
     *            the search
     * @param type
     *            the type
     * @param cursor
     *            the cursor
     *
     * @return the sorted data transfers by status code and date
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public Collection<DataTransfer> getSortedDataTransfersByStatusCodeAndDate(final DataTransferCache cache,
            final String status, final Date from, final Date to, final String fileName, final String type,
            final DataBaseCursor cursor) throws DataBaseException {
        try {
            final var options = parseDataTransferSearch(fileName);
            // Extract the method filter early so indexed get() calls remain stable.
            final var methodOps = options.has(15) ? options.remove(15) : null;
            final var methodValue = methodOps != null && !methodOps.isEmpty() ? methodOps.get(0).getValue() : "";
            final List<DataTransfer> array = new ArrayList<>();
            DataTransfer initialTransfer = null; // The first DataTransfer will contain the collection size (total)!
            try (var rs = ecpds.getSortedDataTransfersByStatusOnDate(status, new Timestamp(from.getTime()),
                    new Timestamp(to.getTime()),
                    options.getCombined(new String[] { "target", "delivered" }, new String[][] { { "DAT_TARGET" }, {
                            "CASE WHEN STA_CODE = 'DONE' THEN COALESCE(DAT_DELIVERED_NAME, DAT_TARGET) ELSE NULL END" } }),
                    options.get(1, "DAF_ORIGINAL"), options.get(2, "DAT_TIME_STEP"), options.get(3, "DAT_PRIORITY"),
                    options.get(4, "DAF_CHECKSUM"), options.get(5, "DAF_GROUP_BY"), options.get(6, "DAT_IDENTITY"),
                    options.get(7, "DAT_SIZE"), options.get(8, "DAT_REPLICATED"), options.get(9, "DAT_ASAP"),
                    options.get(10, "DAT_EVENT"), options.get(11, "DAT_DELETED"),
                    options.get(12, "DAT_EXPIRY_TIME < UNIX_TIMESTAMP() * 1000"),
                    options.get(13, "HOS_NAME_PROXY is not null"), options.get(14, "TRS_NAME"), methodValue, type,
                    cursor.getSort(), cursor.getOrder(), cursor.getStart(), cursor.getLength(),
                    options.has(1) || options.has(4) || options.has(5) || options.hasMetadata())) {
                final var hosts = new HashMap<String, Host>();
                while (rs.next()) {
                    final var file = new DataFile();
                    file.setId(rs.getLong("DAF_ID"));
                    file.setSize(rs.getLong("DAT_SIZE"));
                    file.setTimeStep(rs.getLong("DAT_TIME_STEP"));
                    final var transfer = new DataTransfer();
                    transfer.setId(rs.getLong("DAT_ID"));
                    transfer.setDataFileId(file.getId());
                    transfer.setDataFile(file);
                    transfer.setSize(rs.getLong("DAT_SIZE"));
                    transfer.setTimeStep(rs.getLong("DAT_TIME_STEP"));
                    transfer.setDestinationName(rs.getString("DES_NAME"));
                    transfer.setTransferServerName(rs.getString("TRS_NAME"));
                    transfer.setTarget(rs.getString("DAT_TARGET"));
                    transfer.setStatusCode(rs.getString("STA_CODE"));
                    transfer.setUserStatus(rs.getString("DAT_USER_STATUS"));
                    transfer.setSent(rs.getLong("DAT_SENT"));
                    transfer.setDuration(rs.getLong("DAT_DURATION"));
                    transfer.setDeleted(rs.getBoolean("DAT_DELETED"));
                    transfer.setPriority(rs.getInt("DAT_PRIORITY"));
                    transfer.setRetryTime(rs.getTimestamp("DAT_RETRY_TIME"));
                    transfer.setQueueTime(rs.getTimestamp("DAT_QUEUE_TIME"));
                    transfer.setStartTime(rs.getTimestamp("DAT_START_TIME"));
                    transfer.setFinishTime(rs.getTimestamp("DAT_FINISH_TIME"));
                    transfer.setScheduledTime(rs.getTimestamp("DAT_SCHEDULED_TIME"));
                    transfer.setFailedTime(rs.getTimestamp("DAT_FAILED_TIME"));
                    transfer.setDeliveredName(rs.getString("DAT_DELIVERED_NAME"));
                    _setHost(this, transfer, rs.getString("HOS_NAME"), hosts);
                    final var used = cache.getFromCache(transfer);
                    if (initialTransfer == null) {
                        initialTransfer = used;
                    }

                    array.add(used);
                }
                // Let's set the full size of the Collection in the first
                // DataTransfer (if we have any)!
                if (initialTransfer != null) {
                    initialTransfer.setCollectionSize(rs.getFoundRows(cursor));
                }
                logSqlRequest("getSortedDataTransfersByStatusCodeAndDate(" + cursor + ")", array.size());
                return array;
            }
        } catch (SQLException | IOException e) {
            _log.warn("getSortedDataTransfersByStatusCodeAndDate", e);
            throw new DataBaseException("getSortedDataTransfersByStatusCodeAndDate", e);
        }
    }

    /**
     * Parses the search language used by the global transfer list.
     *
     * @param search
     *            the search expression
     *
     * @return the parsed options
     *
     * @throws IOException
     *             if the expression is invalid
     */
    private static SQLParameterParser parseDataTransferSearch(final String search) throws IOException {
        return new SQLParameterParser(search, "target", "source", "ts=d", "priority=d", "checksum", "groupby",
                "identity", "size=b", "replicated=?", "asap=?", "event=?", "deleted=?", "expired=?", "proxy=?", "mover",
                "method", "delivered");
    }

    /**
     * Validates the same rules and operators used when executing a transfer search.
     *
     * @param search
     *            the search expression
     *
     * @throws IOException
     *             if the expression is invalid
     */
    public static void validateDataTransferSearch(final String search) throws IOException {
        final var options = parseDataTransferSearch(search);
        for (var index = 0; index <= 16; index++) {
            // The method filter is extracted as a value rather than an SQL comparison.
            if (index != 15)
                options.get(index, "field");
        }
    }

    /**
     * Validates a search typed in the destination page: the rules and operators of the transfers, plus the
     * <code>meta.&lt;name&gt;</code> rules on the metadata of the data files.
     *
     * @param search
     *            the search expression
     *
     * @throws IOException
     *             if the expression is invalid (the message says which rule)
     */
    public static void validateDestinationTransferSearch(final String search) throws IOException {
        final var options = new SQLParameterParser(search, "target", "source", "ts=d", "priority=d", "checksum",
                "groupby", "identity", "size=b", "replicated=?", "asap=?", "event=?", "deleted=?", "expired=?",
                "proxy=?", "mover", "delivered", SQLParameterParser.METADATA_OPTION);
        for (var index = 0; index <= 15; index++) {
            options.get(index, "field");
        }
        options.getMetadata("DF");
    }

    /**
     * Gets the sorted destination names and comments.
     *
     * @return the sorted destination names and comments
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public Set<Map.Entry<String, String>> getDestinationNamesAndComments() throws DataBaseException {
        final Set<Map.Entry<String, String>> list = new LinkedHashSet<>();
        try (var rs = ecpds.getDestinationNamesAndComments()) {
            while (rs.next()) {
                list.add(new AbstractMap.SimpleEntry<>(rs.getString("DES_NAME"), rs.getString("DES_COMMENT")));
            }
        } catch (SQLException | IOException e) {
            _log.warn("getDestinationNamesAndComments", e);
        }
        logSqlRequest("getDestinationNamesAndComments", list.size());
        return list;
    }

    /**
     * Gets the destination exts.
     *
     * @return the destination exts
     */
    public DestinationExt[] getDestinationExts() {
        final List<DestinationExt> list = new ArrayList<>();
        try (var rs = ecpds.getDestinationExts()) {
            while (rs.next()) {
                final var destination = new DestinationExt(rs.getString("DES_NAME"));
                destination.pendingTransfersCount = rs.getInt("PENDING_COUNT");
                destination.setResetFrequency(rs.getLong("DES_RESET_FREQUENCY"));
                destination.setStopIfDirty(rs.getBoolean("DES_STOP_IF_DIRTY"));
                destination.setUpdate(rs.getTimestamp("DES_UPDATE"));
                destination.minQueueTime = rs.getTimestamp("MIN_QUEUE_TIME");
                destination.setStatusCode(rs.getString("STA_CODE"));
                final var value = new SchedulerValue(rs.getInt("SCV_ID"));
                value.setHostName(rs.getString("HOS_NAME"));
                value.setStartCount(rs.getInt("SCV_START_COUNT"));
                value.setResetTime(rs.getTimestamp("SCV_RESET_TIME"));
                destination.setSchedulerValueId(value.getId());
                destination.setSchedulerValue(value);
                list.add(destination);
            }
        } catch (SQLException | IOException e) {
            _log.warn("getDestinationExts", e);
        }
        logSqlRequest("getDestinationExts", list.size());
        return list.toArray(new DestinationExt[list.size()]);
    }

    /**
     * Gets the pending data transfers.
     *
     * @param destination
     *            the destination
     * @param limit
     *            the limit
     *
     * @return the pending data transfers
     */
    public List<DataTransfer> getPendingDataTransfers(final Destination destination, final int limit) {
        final List<DataTransfer> list = new ArrayList<>();
        try (var rs = ecpds.getPendingDataTransfers(destination.getName(), new Timestamp(System.currentTimeMillis()),
                limit)) {
            while (rs.next()) {
                final var transfer = new DataTransfer(rs.getLong("DAT_ID"));
                transfer.setStatusCode(rs.getString("STA_CODE"));
                transfer.setUserStatus(rs.getString("DAT_USER_STATUS"));
                transfer.setRetryTime(rs.getTimestamp("DAT_RETRY_TIME"));
                transfer.setQueueTime(rs.getTimestamp("DAT_QUEUE_TIME"));
                list.add(transfer);
            }
        } catch (SQLException | IOException e) {
            _log.warn("getPendingDataTransfers", e);
        }
        logSqlRequest("getPendingDataTransfers", list.size());
        return list;
    }

    /**
     * Gets the data files by group by.
     *
     * @return the data files by group by
     */
    @SuppressWarnings("null")
    public Map<String, List<Long>> getDataFilesByGroupBy() {
        final var files = new HashMap<String, List<Long>>();
        String groupBy = null;
        List<Long> vector = null;
        try (var rs = ecpds.getDataFilesByGroupBy()) {
            while (rs.next()) {
                final var current = rs.getString("DAF_GROUP_BY");
                if (!current.equals(groupBy)) {
                    files.put(groupBy = current, vector = new ArrayList<>());
                }
                vector.add(rs.getLong("DAF_ID"));
            }
        } catch (SQLException | IOException e) {
            _log.warn("getDataFilesByGroupBy", e);
        }
        logSqlRequest("getDataFilesByGroupBy", files.size());
        return files;
    }

    /**
     * Gets the failed data transfers by group by (up to 10 entries). Each returned {@link DataTransfer} has its
     * {@link DataFile} populated with the original path, size, and ecauth user/host.
     *
     * @param groupBy
     *            the group by identifier
     *
     * @return list of failed data transfers (at most 10)
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public List<DataTransfer> getFailedDataTransfersByGroupBy(final String groupBy) throws DataBaseException {
        try (var rs = ecpds.getFailedDataTransfersByGroupBy(groupBy)) {
            final List<DataTransfer> list = new ArrayList<>();
            while (rs.next()) {
                final var file = new DataFile();
                file.setId(rs.getLong("DAF_ID"));
                file.setOriginal(rs.getString("DAF_ORIGINAL"));
                file.setSize(rs.getLong("DAF_SIZE"));
                file.setEcauthHost(rs.getString("DAF_ECAUTH_HOST"));
                file.setEcauthUser(rs.getString("DAF_ECAUTH_USER"));
                final var transfer = new DataTransfer();
                transfer.setId(rs.getLong("DAT_ID"));
                transfer.setDataFileId(file.getId());
                transfer.setDataFile(file);
                transfer.setDestinationName(rs.getString("DES_NAME"));
                transfer.setComment(rs.getString("DAT_COMMENT"));
                transfer.setStatusCode(rs.getString("STA_CODE"));
                list.add(transfer);
            }
            logSqlRequest("getFailedDataTransfersByGroupBy", list.size());
            return list;
        } catch (final Exception e) {
            _log.warn("getFailedDataTransfersByGroupBy", e);
            throw new DataBaseException("getFailedDataTransfersByGroupBy", e);
        }
    }

    /**
     * Gets retrying data transfers by group by (up to 10 entries). Returns transfers in RETR or WAIT status that have
     * already been attempted at least once — i.e. acquisition has failed and is pending retry. Each returned
     * {@link DataTransfer} has its {@link DataFile} populated with original path, size and ecauth user/host.
     *
     * @param groupBy
     *            the group by identifier
     *
     * @return list of retrying data transfers (at most 10)
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public List<DataTransfer> getRetryingDataTransfersByGroupBy(final String groupBy) throws DataBaseException {
        try (var rs = ecpds.getRetryingDataTransfersByGroupBy(groupBy)) {
            final List<DataTransfer> list = new ArrayList<>();
            while (rs.next()) {
                final var file = new DataFile();
                file.setId(rs.getLong("DAF_ID"));
                file.setOriginal(rs.getString("DAF_ORIGINAL"));
                file.setSize(rs.getLong("DAF_SIZE"));
                file.setEcauthHost(rs.getString("DAF_ECAUTH_HOST"));
                file.setEcauthUser(rs.getString("DAF_ECAUTH_USER"));
                final var transfer = new DataTransfer();
                transfer.setId(rs.getLong("DAT_ID"));
                transfer.setDataFileId(file.getId());
                transfer.setDataFile(file);
                transfer.setDestinationName(rs.getString("DES_NAME"));
                transfer.setComment(rs.getString("DAT_COMMENT"));
                transfer.setStatusCode(rs.getString("STA_CODE"));
                transfer.setReplicateCount(rs.getInt("DAT_REPLICATE_COUNT"));
                list.add(transfer);
            }
            logSqlRequest("getRetryingDataTransfersByGroupBy", list.size());
            return list;
        } catch (final Exception e) {
            _log.warn("getRetryingDataTransfersByGroupBy", e);
            throw new DataBaseException("getRetryingDataTransfersByGroupBy", e);
        }
    }

    /**
     * Gets the data files by group by count.
     *
     * @param groupBy
     *            the group by
     *
     * @return the data files by group by count
     */
    public long getDataFilesByGroupByCount(final String groupBy) {
        try {
            return ecpds.getDataFilesByGroupByCount(groupBy);
        } catch (SQLException | IOException e) {
            _log.warn("getDataFilesByGroupByCount", e);
        }
        return -1;
    }

    /**
     * Gets the data transfers by data file id.
     *
     * @param cache
     *            the data transfer cache
     * @param dataFileId
     *            the dataFile id
     *
     * @return the data transfers by data file id
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public List<DataTransfer> getDataTransfersByDataFileId(final DataTransferCache cache, final long dataFileId)
            throws DataBaseException {
        return getDataTransfersByDataFileId(cache, dataFileId, false);
    }

    /**
     * Gets the data transfers by data file id.
     *
     * @param cache
     *            the data transfer cache
     * @param dataFileId
     *            the id
     * @param includeDeleted
     *            the include deleted
     *
     * @return the data transfers by data file id
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public List<DataTransfer> getDataTransfersByDataFileId(final DataTransferCache cache, final long dataFileId,
            final boolean includeDeleted) throws DataBaseException {
        try (var it = ecpds.getDataTransfersByDataFile(dataFileId, includeDeleted, DataTransfer.class)) {
            final List<DataTransfer> vector = new ArrayList<>();
            while (it.hasNext()) {
                vector.add(cache.getFromCache(it.next()));
            }
            logSqlRequest("getDataTransfersByDataFileId", vector.size());
            return vector;
        } catch (SQLException | IOException e) {
            _log.warn("getDataTransfersByDataFileId", e);
            throw new DataBaseException("getDataTransfersByDataFileId", e);
        }
    }

    /**
     * Gets the destinations by country iso.
     *
     * @param isoCode
     *            the iso code
     *
     * @return the destinations by country iso
     */
    public Destination[] getDestinationsByCountryISO(final String isoCode) {
        final List<Destination> list = new ArrayList<>();
        try (var it = ecpds.getDestinationsByCountry(isoCode, Destination.class)) {
            while (it.hasNext()) {
                list.add(it.next());
            }
        } catch (SQLException | IOException e) {
            _log.warn("getDestinationsByCountryISO", e);
        }
        logSqlRequest("getDestinationsByCountryISO", list.size());
        return list.toArray(new Destination[list.size()]);
    }

    /**
     * Gets the destinations by user.
     *
     * @param uid
     *            the uid
     * @param options
     *            the options
     * @param fromToAliases
     *            the from to aliases
     * @param asc
     *            the asc
     * @param status
     *            the status
     * @param type
     *            the type
     * @param filter
     *            the filter
     *
     * @return the destinations by user
     */
    public List<Destination> getDestinationsByUser(final String uid, final SQLParameterParser options,
            final String fromToAliases, final int orderColumn, final boolean ascending, final int start,
            final int length, final String status, final String type, final String filter) {
        final List<Destination> list = new ArrayList<>();
        try (var it = ecpds.getDestinationsByUser(uid, options.get(0, "DES_NAME"), options.get(1, "DES_COMMENT"),
                options.get(2, "COUNTRY.COU_ISO", "COUNTRY.COU_NAME"), options.get(3, "DES_DATA"),
                options.get(4, "DES_ACTIVE"), options.get(5, "DES_MONITOR"), options.get(6, "DES_BACKUP"),
                options.get(7, "DES_FORCE_PROXY"), fromToAliases, orderColumn, ascending, start, length, status, type,
                filter, Destination.class)) {
            while (it.hasNext()) {
                list.add(it.next());
            }
        } catch (SQLException | IOException e) {
            _log.warn("getDestinationsByUser", e);
        }
        logSqlRequest("getDestinationsByUser", list.size());
        return list;
    }

    /**
     * Gets the number of destinations accessible by a given user matching the supplied filters.
     *
     * @param uid
     *            the web-user id
     * @param options
     *            the parsed SQL search options
     * @param fromToAliases
     *            the from/to aliases filter
     * @param status
     *            the status filter
     * @param type
     *            the type filter
     * @param filter
     *            the filter name filter
     *
     * @return the total count of matching destinations
     */
    public int getDestinationsByUserCount(final String uid, final SQLParameterParser options,
            final String fromToAliases, final String status, final String type, final String filter) {
        try {
            return ecpds.getDestinationsByUserCount(uid, options.get(0, "DES_NAME"), options.get(1, "DES_COMMENT"),
                    options.get(2, "COUNTRY.COU_ISO", "COUNTRY.COU_NAME"), options.get(3, "DES_DATA"),
                    options.get(4, "DES_ACTIVE"), options.get(5, "DES_MONITOR"), options.get(6, "DES_BACKUP"),
                    options.get(7, "DES_FORCE_PROXY"), fromToAliases, status, type, filter);
        } catch (SQLException | IOException e) {
            _log.warn("getDestinationsByUserCount", e);
            return 0;
        }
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
     */
    public Destination[] getDestinationsByHostName(final String hostName) throws DataBaseException {
        try (var it = ecpds.getDestinationsByHostName(hostName, Destination.class)) {
            final List<Destination> list = new ArrayList<>();
            while (it.hasNext()) {
                list.add(it.next());
            }
            logSqlRequest("getDestinationsByHostName", list.size());
            return list.toArray(new Destination[list.size()]);
        } catch (SQLException | IOException e) {
            _log.warn("getDestinationsByHostName", e);
            throw new DataBaseException("getDestinationsByHostName", e);
        }
    }

    /**
     * Gets the transfer history.
     *
     * @param dataTransferId
     *            the data transfer id
     *
     * @return the transfer history
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public TransferHistory[] getTransferHistoryByDataTransferId(final long dataTransferId) throws DataBaseException {
        try (var rs = ecpds.getTransferHistoryPerDataTransfer(dataTransferId)) {
            final List<TransferHistory> list = new ArrayList<>();
            final var hosts = new HashMap<String, Host>();
            while (rs.next()) {
                final var history = new TransferHistory();
                history.setId(rs.getLong("TRH_ID"));
                history.setDestinationName(rs.getString("DES_NAME"));
                history.setComment(rs.getString("TRH_COMMENT"));
                history.setDataTransferId(rs.getLong("DAT_ID"));
                history.setError(rs.getBoolean("TRH_ERROR"));
                history.setSent(rs.getLong("TRH_SENT"));
                history.setTime(rs.getTimestamp("TRH_TIME"));
                history.setStatusCode(rs.getString("STA_CODE"));
                _setHost(this, history, rs.getString("HOS_NAME"), hosts);
                list.add(history);
            }
            logSqlRequest("getTransferHistoryByDataTransferId", list.size());
            return list.toArray(new TransferHistory[list.size()]);
        } catch (SQLException | IOException e) {
            _log.warn("getTransferHistoryByDataTransferId", e);
            throw new DataBaseException("getTransferHistoryByDataTransferId", e);
        }
    }

    /**
     * Gets the sorted transfer history.
     *
     * @param dataTransferId
     *            the data transfer id
     * @param afterScheduleTime
     *            the after schedule time
     * @param cursor
     *            the cursor
     *
     * @return the sorted transfer history
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public TransferHistory[] getSortedTransferHistory(final long dataTransferId, final boolean afterScheduleTime,
            final DataBaseCursor cursor) throws DataBaseException {
        try (var rs = ecpds.getSortedTransferHistoryPerDataTransfer(dataTransferId, afterScheduleTime, cursor.getSort(),
                cursor.getOrder(), cursor.getStart(), cursor.getLength())) {
            final var hosts = new HashMap<String, Host>();
            final List<TransferHistory> list = new ArrayList<>();
            TransferHistory initialHistory = null; // In the first TransferHistory we set the collection size (total)!
            while (rs.next()) {
                final var history = new TransferHistory();
                if (initialHistory == null) {
                    initialHistory = history;
                }
                history.setId(rs.getLong("TRH_ID"));
                history.setDestinationName(rs.getString("DES_NAME"));
                history.setComment(rs.getString("TRH_COMMENT"));
                history.setDataTransferId(rs.getLong("DAT_ID"));
                history.setError(rs.getBoolean("TRH_ERROR"));
                history.setSent(rs.getLong("TRH_SENT"));
                history.setTime(rs.getTimestamp("TRH_TIME"));
                history.setStatusCode(rs.getString("STA_CODE"));
                history.setUserStatus(rs.getString("TRH_USER_STATUS"));
                _setHost(this, history, rs.getString("HOS_NAME"), hosts);
                list.add(history);
            }
            // Let's set the full size of the Collection in the first
            // TransferHistory (if we have any)!
            if (initialHistory != null) {
                initialHistory.setCollectionSize(rs.getFoundRows(cursor));
            }
            logSqlRequest("getSortedTransferHistory(" + cursor + ")", list.size());
            return list.toArray(new TransferHistory[list.size()]);
        } catch (SQLException | IOException e) {
            _log.warn("getSortedTransferHistory", e);
            throw new DataBaseException("getSortedTransferHistory", e);
        }
    }

    /**
     * Gets the scheduled data transfer.
     *
     * @param uniqueKey
     *            the unique key
     * @param destinationName
     *            the destination name
     *
     * @return the scheduled data transfer
     */
    public DataTransfer[] getScheduledDataTransfer(final String uniqueKey, final String destinationName) {
        final List<DataTransfer> list = new ArrayList<>();
        try (var it = ecpds.getScheduledDataTransfer(uniqueKey, destinationName, DataTransfer.class)) {
            while (it.hasNext()) {
                list.add(it.next());
            }
        } catch (SQLException | IOException e) {
            _log.warn("getScheduledDataTransfer", e);
        }
        logSqlRequest("getScheduledDataTransfer", list.size());
        return list.toArray(new DataTransfer[list.size()]);
    }

    /**
     * Gets the existing storage directories.
     *
     * @return the existing storage directories
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     * @throws SQLException
     *             the SQL exception
     */
    public CloseableIterator<ExistingStorageDirectory> getExistingStorageDirectories()
            throws IOException, SQLException {
        return new CloseableIterator<>() {
            final DBResultSet rs = ecpds.getExistingStorageDirectories();

            @Override
            public boolean hasNext() {
                try {
                    return rs.next();
                } catch (final SQLException _) {
                    return false;
                }
            }

            @Override
            public ExistingStorageDirectory next() {
                ExistingStorageDirectory file = null;
                try {
                    file = new ExistingStorageDirectory();
                    file.setArrivedTime(rs.getDate("DAF_ARRIVED_DATE").getTime());
                    file.setTransferGroupName(rs.getString("TRG_NAME"));
                    file.setFileSystem(rs.getInt("DAF_FILE_SYSTEM"));
                    file.setFilesCount(rs.getInt("FILES_COUNT"));
                    file.setFilesSize(rs.getLong("FILES_SIZE"));
                } catch (final SQLException e) {
                    _log.warn("getExistingStorageDirectories", e);
                }
                return file;
            }

            @Override
            public void close() {
                if (rs != null) {
                    rs.close();
                }
            }
        };
    }

    /**
     * Gets the existing storage directories per proxy host.
     *
     * @return the existing storage directories per proxy host
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     * @throws SQLException
     *             the SQL exception
     */
    public CloseableIterator<ExistingStorageDirectory> getExistingStorageDirectoriesPerProxyHost()
            throws IOException, SQLException {
        return new CloseableIterator<>() {
            final DBResultSet rs = ecpds.getExistingStorageDirectoriesPerProxyHost();

            @Override
            public boolean hasNext() {
                try {
                    return rs.next();
                } catch (final SQLException _) {
                    return false;
                }
            }

            @Override
            public ExistingStorageDirectory next() {
                ExistingStorageDirectory file = null;
                try {
                    file = new ExistingStorageDirectory();
                    file.setArrivedTime(rs.getDate("DAF_ARRIVED_DATE").getTime());
                    file.setProxyHostName(rs.getString("HOS_NAME_PROXY"));
                    file.setFileSystem(rs.getInt("DAF_FILE_SYSTEM"));
                } catch (final SQLException e) {
                    _log.warn("getExistingStorageDirectoriesPerProxyHost", e);
                }
                return file;
            }

            @Override
            public void close() {
                if (rs != null) {
                    rs.close();
                }
            }
        };
    }

    /**
     * Gets the expired data files iterator. Avoid getting a large array of DataFiles!
     *
     * @param limit
     *            the limit
     *
     * @return the expired data files iterator
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     * @throws SQLException
     *             the SQL exception
     */
    public CloseableIterator<DataFile> getExpiredDataFilesIterator(final int limit) throws IOException, SQLException {
        return new CloseableIterator<>() {
            final DBResultSet rs = ecpds.getExpiredDataFiles(limit);

            @Override
            public boolean hasNext() {
                try {
                    return rs.next();
                } catch (final SQLException _) {
                    return false;
                }
            }

            @Override
            public DataFile next() {
                DataFile file = null;
                try {
                    file = new DataFile();
                    file.setId(rs.getLong("DAF_ID"));
                    file.setTransferGroupName(rs.getString("TRG_NAME"));
                    file.setTransferGroup(new TransferGroup(rs.getString("TRG_NAME")));
                    final Long monitoringValueId = rs.getLong("MOV_ID");
                    if (monitoringValueId != null) {
                        file.setMonitoringValueId(monitoringValueId);
                        file.setMonitoringValue(new MonitoringValue(monitoringValueId));
                    }
                    file.setArrivedTime(rs.getTimestamp("DAF_ARRIVED_TIME"));
                    file.setOriginal(rs.getString("DAF_ORIGINAL"));
                    file.setSource(rs.getString("DAF_SOURCE"));
                    file.setSize(rs.getLong("DAF_SIZE"));
                    file.setMetaStream(rs.getString("DAF_META_STREAM"));
                    file.setMetaTarget(rs.getString("DAF_META_TARGET"));
                    file.setMetaTime(rs.getString("DAF_META_TIME"));
                    file.setMetaType(rs.getString("DAF_META_TYPE"));
                    file.setDeleteOriginal(rs.getBoolean("DAF_DELETE_ORIGINAL"));
                    file.setTimeStep(rs.getLong("DAF_TIME_STEP"));
                    file.setTimeBase(rs.getTimestamp("DAF_TIME_BASE"));
                    file.setTimeFile(rs.getTimestamp("DAF_TIME_FILE"));
                    file.setDeleted(rs.getBoolean("DAF_DELETED"));
                    file.setRemoved(rs.getBoolean("DAF_REMOVED"));
                    file.setFileSystem(rs.getInteger("DAF_FILE_SYSTEM"));
                    file.setFileInstance(rs.getInteger("DAF_FILE_INSTANCE"));
                } catch (final SQLException e) {
                    _log.warn("getExpiredDataFilesIterator", e);
                }
                return file;
            }

            @Override
            public void close() {
                if (rs != null) {
                    rs.close();
                }
            }
        };
    }

    /**
     * Gets the data files to filter iterator. Avoid getting a large array of DataFiles!
     *
     * @param limit
     *            the limit
     *
     * @return the data files to filter iterator
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     * @throws SQLException
     *             the SQL exception
     */
    public CloseableIterator<DataFile> getDataFilesToFilterIterator(final int limit) throws IOException, SQLException {
        return new CloseableIterator<>() {
            final DBResultSet rs = ecpds.getDataFilesToFilter(limit);

            @Override
            public boolean hasNext() {
                try {
                    return rs.next();
                } catch (final SQLException _) {
                    return false;
                }
            }

            @Override
            public DataFile next() {
                DataFile file = null;
                try {
                    file = new DataFile();
                    file.setId(rs.getLong("DAF_ID"));
                    file.setTransferGroupName(rs.getString("TRG_NAME"));
                    final var group = new TransferGroup(rs.getString("TRG_NAME"));
                    group.setMinFilteringCount(rs.getInteger("TRG_MIN_FILTERING_COUNT"));
                    group.setMinReplicationCount(rs.getInteger("TRG_MIN_REPLICATION_COUNT"));
                    file.setTransferGroup(group);
                    file.setArrivedTime(rs.getTimestamp("DAF_ARRIVED_TIME"));
                    file.setGetHost(rs.getString("DAF_GET_HOST"));
                    file.setOriginal(rs.getString("DAF_ORIGINAL"));
                    file.setTimeStep(rs.getLong("DAF_TIME_STEP"));
                    file.setFilterTime(rs.getTimestamp("DAF_FILTER_TIME"));
                    file.setFilterName(rs.getString("DES_FILTER_NAME"));
                    file.setChecksum(rs.getString("DAF_CHECKSUM"));
                    file.setFileSystem(rs.getInteger("DAF_FILE_SYSTEM"));
                    file.setFileInstance(rs.getInteger("DAF_FILE_INSTANCE"));
                    file.setSize(rs.getLong("DAF_SIZE"));
                } catch (final SQLException e) {
                    _log.warn("getDataFilesToFilterIterator", e);
                }
                return file;
            }

            @Override
            public void close() {
                if (rs != null) {
                    rs.close();
                }
            }
        };
    }

    /**
     * Gets the publications to process iterator. Avoid getting a large array of Publications!
     *
     * @param limit
     *            the limit
     *
     * @return the publications to process iterator
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     * @throws SQLException
     *             the SQL exception
     */
    public CloseableIterator<Publication> getPublicationIterator(final int limit) throws IOException, SQLException {
        return new CloseableIterator<>() {
            final DBResultSet rs = ecpds.getPublicationsToProcess(limit);

            @Override
            public boolean hasNext() {
                try {
                    return rs.next();
                } catch (final SQLException _) {
                    return false;
                }
            }

            @Override
            public Publication next() {
                Publication publication = null;
                try {
                    publication = new Publication();
                    publication.setId(rs.getLong("PUB_ID"));
                    publication.setDataTransferId(rs.getLong("DAT_ID"));
                    publication.setScheduledTime(rs.getTimestamp("PUB_SCHEDULED_TIME"));
                    publication.setProcessedTime(rs.getTimestamp("PUB_PROCESSED_TIME"));
                    publication.setDone(rs.getBoolean("PUB_DONE"));
                    publication.setOptions(rs.getString("PUB_OPTIONS"));
                } catch (final SQLException e) {
                    _log.warn("getPublicationIterator", e);
                }
                return publication;
            }

            @Override
            public void close() {
                if (rs != null) {
                    rs.close();
                }
            }
        };
    }

    /**
     * Gets the data transfers to replicate iterator. Get an iterator to avoid having a large array of DataTransfers!
     *
     * @param limit
     *            the limit
     *
     * @return the data transfers to replicate iterator
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     * @throws SQLException
     *             the SQL exception
     */
    public DBIterator<DataTransfer> getDataTransfersToReplicateIterator(final int limit)
            throws IOException, SQLException {
        return getDataTransfersToReplicateIterator(limit, ReplicationCursor.empty());
    }

    public record ReplicationCursor(long id, int held, int priority, long queued) {
        public static ReplicationCursor empty() {
            return new ReplicationCursor(0, 0, 0, 0);
        }

        public static ReplicationCursor after(final DataTransfer transfer) {
            return new ReplicationCursor(transfer.getId(), "HOLD".equals(transfer.getStatusCode()) ? 1 : 0,
                    transfer.getPriority(), transfer.getQueueTime() == null ? 0 : transfer.getQueueTime().getTime());
        }
    }

    public DBIterator<DataTransfer> getDataTransfersToReplicateIterator(final int limit, final ReplicationCursor cursor)
            throws IOException, SQLException {
        return ecpds.getDataTransfersToReplicate(limit, cursor, DataTransfer.class);
    }

    /**
     * Gets the data transfers to backup iterator. Avoid getting a large array of DataTransfers!
     *
     * @param limit
     *            the limit
     *
     * @return the data transfers to backup iterator
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     * @throws SQLException
     *             the SQL exception
     */
    public DBIterator<DataTransfer> getDataTransfersToBackupIterator(final int limit) throws IOException, SQLException {
        return ecpds.getDataTransfersToBackup(limit, DataTransfer.class);
    }

    /**
     * Gets the data transfers to proxy iterator. Avoid getting a large array of DataTransfers!
     *
     * @param limit
     *            the limit
     *
     * @return the data transfers to proxy iterator
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     * @throws SQLException
     *             the SQL exception
     */
    public DBIterator<DataTransfer> getDataTransfersToProxyIterator(final int limit) throws IOException, SQLException {
        return ecpds.getDataTransfersToProxy(limit, DataTransfer.class);
    }

    /**
     * Gets the acquisition data transfers to download iterator. Avoid caching the DataTransfers in an array!
     *
     * @param limit
     *            the limit
     *
     * @return the acquisition data transfers to download iterator
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    public DBIterator<DataTransfer> getAcquisitionDataTransfersToDownloadIterator(final int limit)
            throws SQLException, IOException {
        return ecpds.getAcquisitionDataTransfersToDownload(limit, DataTransfer.class);
    }

    /**
     * Gets the dissemination data transfers to download iterator. Avoid caching the DataTransfers in an array!
     *
     * @param limit
     *            the limit
     *
     * @return the dissemination data transfers to download iterator
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    public DBIterator<DataTransfer> getDisseminationDataTransfersToDownloadIterator(final int limit)
            throws SQLException, IOException {
        return ecpds.getDisseminationDataTransfersToDownload(limit, DataTransfer.class);
    }

    /**
     * Purge expired data transfers.
     *
     * @param maxIdentityCount
     *            the max identity count
     * @param maxTransferLife
     *            the max transfer life
     *
     * @return the long
     */
    public long purgeExpiredDataTransfers(final int maxIdentityCount, final int maxTransferLife) {
        String currentIdentity = null;
        var entries = 0L;
        var removed = 0L;
        try (var rs = ecpds.getExpiredDataTransfers()) {
            var count = 0;
            while (rs.next()) {
                var transferRemoved = false;
                entries++;
                final var newIdentity = rs.getString("DAT_IDENTITY");
                if (currentIdentity == null || !currentIdentity.equals(newIdentity)) {
                    currentIdentity = newIdentity;
                    count = 1;
                } else {
                    count++;
                    if (count > maxIdentityCount) {
                        ecpds.removeDataTransfer(rs.getLong("DAT_ID"));
                        transferRemoved = true;
                        removed++;
                    }
                }
                if (!transferRemoved) {
                    final var expiryTime = rs.getTimestamp("DAT_EXPIRY_TIME");
                    if (expiryTime != null
                            && System.currentTimeMillis() - expiryTime.getTime() > Timer.ONE_DAY * maxTransferLife) {
                        ecpds.removeDataTransfer(rs.getLong("DAT_ID"));
                        removed++;
                    }
                }
            }
        } catch (SQLException | IOException e) {
            _log.warn("purgeExpiredDataTransfers", e);
        }
        logSqlRequest("purgeExpiredDataTransfers", entries);
        return removed;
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
     */
    public Collection<Category> getCategoriesPerUserId(final String userId) throws DataBaseException {
        try (var it = ecpds.getCategoriesPerUser(userId, Category.class)) {
            final List<Category> array = new ArrayList<>();
            while (it.hasNext()) {
                array.add(it.next());
            }
            logSqlRequest("getCategoriesPerUserId", array.size());
            return array;
        } catch (SQLException | IOException e) {
            _log.warn("getCategoriesPerUserId", e);
            throw new DataBaseException("getCategoriesPerUserId", e);
        }
    }

    /**
     * Gets the incoming user object with the data field populated with the data from the associated data policies. Not
     * meant to be saved to the database by the caller!
     *
     * @param user
     *            the user
     *
     * @return the incoming user object
     */
    public String getDataFromUserPolicies(final IncomingUser user) {
        final var sb = new StringBuilder();
        // Do we have some data policies associated with this user?
        for (final PolicyUser policyUser : getPolicyUserList(user.getId())) {
            final var policyData = policyUser.getIncomingPolicy().getData();
            if (policyData != null && !policyData.isEmpty()) {
                sb.append(policyData).append("\n");
            }
        }
        final var userData = user.getData();
        if (userData != null && !userData.isEmpty()) {
            sb.append(userData);
        }
        return sb.toString();
    }

    /**
     * Gets the user policies per user id.
     *
     * @param userId
     *            the user id
     *
     * @return the user policies per user id
     */
    public List<PolicyUser> getPolicyUserList(final String userId) {
        try (final var mutex = policyUserCache.getMutex(userId)) {
            synchronized (mutex.lock()) {
                final var list = policyUserCache.computeIfAbsent(userId, k -> {
                    final List<PolicyUser> defaultList = new ArrayList<>();
                    try (var it = ecpds.getPolicyUserList(k, PolicyUser.class)) {
                        while (it.hasNext()) {
                            defaultList.add(it.next());
                        }
                    } catch (SQLException | IOException e) {
                        _log.warn("getPolicyUserList", e);
                    }
                    policyUserCache.put(k, defaultList, CACHE_TIMEOUT);
                    return defaultList;
                });
                logSqlRequest("getPolicyUserList", list.size());
                return list;
            }
        }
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
     */
    public Collection<WebUser> getUsersPerCategoryId(final String categoryId) throws DataBaseException {
        try (var it = ecpds.getUsersPerCategory(categoryId, WebUser.class)) {
            final List<WebUser> array = new ArrayList<>();
            while (it.hasNext()) {
                array.add(it.next());
            }
            logSqlRequest("getUsersPerCategoryId", array.size());
            return array;
        } catch (SQLException | IOException e) {
            _log.warn("getUsersPerCategoryId", e);
            throw new DataBaseException("getUsersPerCategoryId", e);
        }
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
     */
    public Collection<Url> getUrlsPerCategoryId(final String id) throws DataBaseException {
        try (var rs = ecpds.getUrlsPerCategory(id)) {
            final List<Url> array = new ArrayList<>();
            while (rs.next()) {
                array.add(new Url(rs.getString("URL_NAME")));
            }
            logSqlRequest("getUrlsPerCategoryId", array.size());
            return array;
        } catch (SQLException | IOException e) {
            _log.warn("getUrlsPerCategoryId", e);
            throw new DataBaseException("getUrlsPerCategoryId", e);
        }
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
     */
    public Collection<Category> getCategoriesPerResourceId(final String id) throws DataBaseException {
        try (var it = ecpds.getCategoriesPerUrl(id, Category.class)) {
            final List<Category> array = new ArrayList<>();
            while (it.hasNext()) {
                array.add(it.next());
            }
            logSqlRequest("getCategoriesPerResourceId", array.size());
            return array;
        } catch (SQLException | IOException e) {
            _log.warn("getCategoriesPerResourceId", e);
            throw new DataBaseException("getCategoriesPerResourceId", e);
        }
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
     */
    public Collection<DataFile> getDataFilesByMetaData(final String name, final String value, final String search,
            final Date from, final Date to, final DataBaseCursor cursor) throws DataBaseException {
        try (var rs = ecpds.getDataFilesByMetaData(name, value, search, new Timestamp(from.getTime()),
                new Timestamp(to.getTime()), cursor.getSort(), cursor.getOrder(), cursor.getStart(),
                cursor.getLength())) {
            final List<DataFile> array = new ArrayList<>();
            DataFile initialFile = null; // The first DataFile will contain the collection size (total)!
            while (rs.next()) {
                final var file = new DataFile();
                file.setId(rs.getLong("DAF_ID"));
                file.setSize(rs.getLong("DAF_SIZE"));
                file.setTimeStep(rs.getLong("DAF_TIME_STEP"));
                file.setTimeBase(rs.getTimestamp("DAF_TIME_BASE"));
                file.setOriginal(rs.getString("DAF_ORIGINAL"));
                if (initialFile == null) {
                    initialFile = file;
                }
                array.add(file);
            }
            // Let's set the full size of the Collection in the first
            // DataTransfer (if we have any)!
            if (initialFile != null) {
                initialFile.setCollectionSize(rs.getFoundRows(cursor));
            }
            logSqlRequest("getDataFilesByMetaData(" + cursor + ")", array.size());
            return array;
        } catch (SQLException | IOException e) {
            _log.warn("getDataFilesByMetaData", e);
            throw new DataBaseException("getDataFilesByMetaData", e);
        }
    }

    /**
     * Gets the transfer count and meta data by filter. This is used on the destination page to show the number of
     * transfers per stream, target of status!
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
     */
    public Collection<List<String>> getTransferCountAndMetaDataByFilter(final String countBy, final String destination,
            final String target, final String stream, final String time, final String status, final String fileName,
            final Date from, final Date to, final String privilegedUser, final Date scheduledBefore)
            throws DataBaseException {
        try {
            final var options = new SQLParameterParser(fileName, "target", "source", "ts=d", "priority=d", "checksum",
                    "groupby", "identity", "size=b", "replicated=?", "asap=?", "event=?", "deleted=?", "expired=?",
                    "proxy=?", "mover", "delivered", SQLParameterParser.METADATA_OPTION);
            final List<List<String>> results = new ArrayList<>();
            try (var rs = ecpds.getDataTransferCountAndMetaDataByFilter(destination, countBy, target, stream, time,
                    status,
                    options.getCombined(new String[] { "target", "delivered" }, new String[][] { { "DAT_TARGET" }, {
                            "CASE WHEN STA_CODE = 'DONE' THEN COALESCE(DAT_DELIVERED_NAME, DAT_TARGET) ELSE NULL END" } }),
                    options.get(1, "DAF_ORIGINAL"), options.get(2, "DAT_TIME_STEP"), options.get(3, "DAT_PRIORITY"),
                    options.get(4, "DAF_CHECKSUM"), options.get(5, "DAF_GROUP_BY"), options.get(6, "DAT_IDENTITY"),
                    options.get(7, "DAT_SIZE"), options.get(8, "DAT_REPLICATED"), options.get(9, "DAT_ASAP"),
                    options.get(10, "DAT_EVENT"), options.get(11, "DAT_DELETED"),
                    options.get(12, "DAT_EXPIRY_TIME < UNIX_TIMESTAMP() * 1000"),
                    options.get(13, "HOS_NAME_PROXY is not null"), options.get(14, "TRS_NAME"),
                    options.getMetadata("DF"), new Timestamp(from.getTime()), new Timestamp(to.getTime()),
                    privilegedUser, new Timestamp(scheduledBefore.getTime()),
                    options.has(1) || options.has(4) || options.has(5))) {
                var total = 0L;
                var size = 0L;
                final var addSize = "stream2".equals(countBy) || "target2".equals(countBy) || "status2".equals(countBy);
                while (rs.next()) {
                    final List<String> p = new ArrayList<>(2);
                    p.add(rs.getString("name") != null ? rs.getString("name") : "None");
                    if (addSize) {
                        p.add(rs.getString("count") + ";" + rs.getLong("size"));
                        total += rs.getInt("count");
                        size += rs.getLong("size");
                    } else {
                        p.add(rs.getString("count"));
                        total += rs.getInt("count");
                    }
                    results.add(p);
                }
                final List<String> p = new ArrayList<>(2);
                p.add("All");
                if (addSize) {
                    p.add(total + ";" + size);
                } else {
                    p.add(Long.toString(total));
                }
                results.add(0, p);
            }
            logSqlRequest("getTransferCountAndMetaDataByFilter", results.size());
            return results;
        } catch (IOException | SQLException e) {
            _log.warn("getTransferCountAndMetaDataByFilter", e);
            throw new DataBaseException("getTransferCountAndMetaDataByFilter", e);
        }
    }

    /**
     * Gets the sorted data transfers by filter. This is used on the destination page, to filter the transfers!
     *
     * @param cache
     *            the data transfer cache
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
     * @return the sorted data transfers by filter
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public Collection<DataTransfer> getDataTransfersByFilter(final DataTransferCache cache, final String destination,
            final String target, final String stream, final String time, final String status,
            final String privilegedUser, final Date scheduledBefore, final String fileName, final Date from,
            final Date to, final DataBaseCursor cursor) throws DataBaseException {
        try {
            final var options = new SQLParameterParser(fileName, "target", "source", "ts=d", "priority=d", "checksum",
                    "groupby", "identity", "size=b", "replicated=?", "asap=?", "event=?", "deleted=?", "expired=?",
                    "proxy=?", "mover", "delivered", SQLParameterParser.METADATA_OPTION);
            try (var rs = ecpds.getSortedDataTransfersByFilter(destination, target, stream, time, status,
                    privilegedUser, new Timestamp(scheduledBefore.getTime()),
                    options.getCombined(new String[] { "target", "delivered" }, new String[][] { { "DAT_TARGET" }, {
                            "CASE WHEN STA_CODE = 'DONE' THEN COALESCE(DAT_DELIVERED_NAME, DAT_TARGET) ELSE NULL END" } }),
                    options.get(1, "DAF_ORIGINAL"), options.get(2, "DAT_TIME_STEP"), options.get(3, "DAT_PRIORITY"),
                    options.get(4, "DAF_CHECKSUM"), options.get(5, "DAF_GROUP_BY"), options.get(6, "DAT_IDENTITY"),
                    options.get(7, "DAT_SIZE"), options.get(8, "DAT_REPLICATED"), options.get(9, "DAT_ASAP"),
                    options.get(10, "DAT_EVENT"), options.get(11, "DAT_DELETED"),
                    options.get(12, "DAT_EXPIRY_TIME < UNIX_TIMESTAMP() * 1000"),
                    options.get(13, "HOS_NAME_PROXY is not null"), options.get(14, "TRS_NAME"),
                    options.getMetadata("DF"), new Timestamp(from.getTime()), new Timestamp(to.getTime()),
                    cursor.getSort(), cursor.getOrder(), cursor.getStart(), cursor.getLength())) {
                final List<DataTransfer> array = new ArrayList<>();
                DataTransfer initialTransfer = null; // The first DataTransfer we have the collection size (total)!
                final var hosts = new HashMap<String, Host>();
                while (rs.next()) {
                    final var file = new DataFile();
                    file.setOriginal(rs.getString("DAF_ORIGINAL"));
                    file.setId(rs.getLong("DAF_ID"));
                    file.setSize(rs.getString("DAT_SIZE"));
                    file.setTimeStep(rs.getLong("DAT_TIME_STEP"));
                    final var transfer = new DataTransfer();
                    transfer.setId(rs.getLong("DAT_ID"));
                    transfer.setDataFileId(file.getId());
                    transfer.setDataFile(file);
                    transfer.setSize(rs.getString("DAT_SIZE"));
                    transfer.setTimeStep(rs.getLong("DAT_TIME_STEP"));
                    transfer.setDestinationName(rs.getString("DES_NAME"));
                    transfer.setTransferServerName(rs.getString("TRS_NAME"));
                    transfer.setTarget(rs.getString("DAT_TARGET"));
                    transfer.setStatusCode(rs.getString("STA_CODE"));
                    transfer.setUserStatus(rs.getString("DAT_USER_STATUS"));
                    transfer.setSent(rs.getString("DAT_SENT"));
                    transfer.setDuration(rs.getString("DAT_DURATION"));
                    transfer.setPriority(rs.getString("DAT_PRIORITY"));
                    transfer.setRetryTime(rs.getTimestamp("DAT_RETRY_TIME"));
                    transfer.setQueueTime(rs.getTimestamp("DAT_QUEUE_TIME"));
                    transfer.setStartTime(rs.getTimestamp("DAT_START_TIME"));
                    transfer.setFinishTime(rs.getTimestamp("DAT_FINISH_TIME"));
                    transfer.setFailedTime(rs.getTimestamp("DAT_FAILED_TIME"));
                    transfer.setScheduledTime(rs.getTimestamp("DAT_SCHEDULED_TIME"));
                    transfer.setDeleted(rs.getBoolean("DAT_DELETED"));
                    transfer.setReplicated(rs.getBoolean("DAT_REPLICATED"));
                    transfer.setExpiryTime(rs.getTimestamp("DAT_EXPIRY_TIME"));
                    transfer.setDeliveredName(rs.getString("DAT_DELIVERED_NAME"));
                    transfer.setRequeueHistory(rs.getInt("DAT_REQUEUE_HISTORY"));
                    _setHost(this, transfer, rs.getString("HOS_NAME_BACKUP"), hosts, _SET_HOS_NAME_BACKUP);
                    _setHost(this, transfer, rs.getString("HOS_NAME_PROXY"), hosts, _SET_HOS_NAME_PROXY);
                    _setHost(this, transfer, rs.getString("HOS_NAME"), hosts);
                    final var used = cache.getFromCache(transfer);
                    if (initialTransfer == null) {
                        initialTransfer = used;
                    }
                    array.add(used);
                }
                // Let's set the full size of the Collection in the first
                // DataTransfer (if we have any)!
                if (initialTransfer != null) {
                    initialTransfer.setCollectionSize(rs.getFoundRows(cursor));
                }
                logSqlRequest("getSortedDataTransfersByFilter(" + cursor + ")", array.size());
                return array;
            }
        } catch (IOException | SQLException e) {
            _log.warn("getSortedDataTransfersByFilter", e);
            throw new DataBaseException("getSortedDataTransfersByFilter", e);
        }
    }

    /**
     * Gets the data transfers by filter. This is used on the destination page, to filter the transfers!
     *
     * @param cache
     *            the data transfer cache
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
     * @throws DataBaseException
     *             the data base exception
     */
    public Collection<DataTransfer> getDataTransfersByFilter(final DataTransferCache cache, final String destination,
            final String target, final String stream, final String time, final String status,
            final String privilegedUser, final Date scheduledBefore, final String fileName, final Date from,
            final Date to) throws DataBaseException {
        try {
            final var options = new SQLParameterParser(fileName, "target", "source", "ts=d", "priority=d", "checksum",
                    "groupby", "identity", "size=b", "replicated=?", "asap=?", "event=?", "deleted=?", "expired=?",
                    "proxy=?", "mover", "delivered");
            try (var rs = ecpds.getDataTransfersByFilter(destination, target, stream, time, status, privilegedUser,
                    new Timestamp(scheduledBefore.getTime()),
                    options.getCombined(new String[] { "target", "delivered" }, new String[][] { { "DAT_TARGET" }, {
                            "CASE WHEN STA_CODE = 'DONE' THEN COALESCE(DAT_DELIVERED_NAME, DAT_TARGET) ELSE NULL END" } }),
                    options.get(1, "DAF_ORIGINAL"), options.get(2, "DAT_TIME_STEP"), options.get(3, "DAT_PRIORITY"),
                    options.get(4, "DAF_CHECKSUM"), options.get(5, "DAF_GROUP_BY"), options.get(6, "DAT_IDENTITY"),
                    options.get(7, "DAT_SIZE"), options.get(8, "DAT_REPLICATED"), options.get(9, "DAT_ASAP"),
                    options.get(10, "DAT_EVENT"), options.get(11, "DAT_DELETED"),
                    options.get(12, "DAT_EXPIRY_TIME < UNIX_TIMESTAMP() * 1000"),
                    options.get(13, "HOS_NAME_PROXY is not null"), options.get(14, "TRS_NAME"),
                    new Timestamp(from.getTime()), new Timestamp(to.getTime()))) {
                final List<DataTransfer> array = new ArrayList<>();
                final var hosts = new HashMap<String, Host>();
                while (rs.next()) {
                    final var file = new DataFile();
                    file.setOriginal(rs.getString("DAF_ORIGINAL"));
                    file.setId(rs.getLong("DAF_ID"));
                    file.setSize(rs.getString("DAT_SIZE"));
                    file.setTimeStep(rs.getLong("DAT_TIME_STEP"));
                    final var transfer = new DataTransfer();
                    transfer.setId(rs.getLong("DAT_ID"));
                    transfer.setDataFileId(file.getId());
                    transfer.setDataFile(file);
                    transfer.setSize(rs.getString("DAT_SIZE"));
                    transfer.setTimeStep(rs.getLong("DAT_TIME_STEP"));
                    transfer.setDestinationName(rs.getString("DES_NAME"));
                    transfer.setTransferServerName(rs.getString("TRS_NAME"));
                    transfer.setTarget(rs.getString("DAT_TARGET"));
                    transfer.setStatusCode(rs.getString("STA_CODE"));
                    transfer.setUserStatus(rs.getString("DAT_USER_STATUS"));
                    transfer.setSent(rs.getString("DAT_SENT"));
                    transfer.setDuration(rs.getString("DAT_DURATION"));
                    transfer.setPriority(rs.getString("DAT_PRIORITY"));
                    transfer.setRetryTime(rs.getTimestamp("DAT_RETRY_TIME"));
                    transfer.setQueueTime(rs.getTimestamp("DAT_QUEUE_TIME"));
                    transfer.setStartTime(rs.getTimestamp("DAT_START_TIME"));
                    transfer.setFinishTime(rs.getTimestamp("DAT_FINISH_TIME"));
                    transfer.setFailedTime(rs.getTimestamp("DAT_FAILED_TIME"));
                    transfer.setScheduledTime(rs.getTimestamp("DAT_SCHEDULED_TIME"));
                    transfer.setDeleted(rs.getBoolean("DAT_DELETED"));
                    transfer.setReplicated(rs.getBoolean("DAT_REPLICATED"));
                    transfer.setExpiryTime(rs.getTimestamp("DAT_EXPIRY_TIME"));
                    transfer.setDeliveredName(rs.getString("DAT_DELIVERED_NAME"));
                    _setHost(this, transfer, rs.getString("HOS_NAME_BACKUP"), hosts, _SET_HOS_NAME_BACKUP);
                    _setHost(this, transfer, rs.getString("HOS_NAME_PROXY"), hosts, _SET_HOS_NAME_PROXY);
                    _setHost(this, transfer, rs.getString("HOS_NAME"), hosts);
                    array.add(cache.getFromCache(transfer));
                }
                logSqlRequest("getDataTransfersByFilter", array.size());
                return array;
            }
        } catch (IOException | SQLException e) {
            _log.warn("getDataTransfersByFilter", e);
            throw new DataBaseException("getDataTransfersByFilter", e);
        }
    }

    /**
     * Gets the hosts with the provided criteria.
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
     * @return the hosts
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public Collection<Host> getFilteredHosts(final String label, final String filter, final String network,
            final String type, final String search, final DataBaseCursor cursor) throws DataBaseException {
        try {
            final var options = new SQLParameterParser(search, "nickname", "id=d", "login", "comment", "options", "dir",
                    "hostname", "enabled=?", "method", "email", "password");
            try (var rs = ecpds.getFilteredHosts(label, filter, network, type, options.get(1, "HOS_NAME"),
                    options.get(2, "HOS_LOGIN"), options.get(0, "HOS_NICKNAME"), options.get(3, "HOS_COMMENT"),
                    options.get(4, "HOS_DATA"), options.get(5, "HOS_DIR"), options.get(6, "HOS_HOST"),
                    options.get(7, "HOS_ACTIVE"), options.get(8, "TME_NAME"), options.get(9, "HOS_USER_MAIL"),
                    options.get(10, "HOS_PASSWD"), cursor.getSort(), cursor.getOrder(), cursor.getStart(),
                    cursor.getLength())) {
                final List<Host> array = new ArrayList<>();
                Host initialHost = null; // In the first Host we set the collection size (total)!
                while (rs.next()) {
                    final var host = new Host();
                    if (initialHost == null) {
                        initialHost = host;
                    }
                    host.setHost(rs.getString("HOS_HOST"));
                    host.setName(rs.getString("HOS_NAME"));
                    host.setType(rs.getString("HOS_TYPE"));
                    host.setActive(rs.getBoolean("HOS_ACTIVE"));
                    host.setTransferGroupName(rs.getString("TRG_NAME"));
                    host.setTransferMethodName(rs.getString("TME_NAME"));
                    host.setNetworkName(rs.getString("HOS_NETWORK_NAME"));
                    host.setNickname(rs.getString("HOS_NICKNAME"));
                    host.setComment(rs.getString("HOS_COMMENT"));
                    host.setData(rs.getString("HOS_DATA"));
                    host.setDir(rs.getString("HOS_DIR"));
                    array.add(host);
                }
                // Let's set the full size of the Collection in the first
                // TransferHistory (if we have any)!
                if (initialHost != null) {
                    initialHost.setCollectionSize(rs.getFoundRows(cursor));
                }
                logSqlRequest("getFilteredHosts(" + cursor + ")", array.size());
                return array;
            }
        } catch (IOException | SQLException e) {
            _log.warn("getFilteredHosts", e);
            throw new DataBaseException("getFilteredHosts", e);
        }
    }

    public List<Host> getHostsForMap(final String label, final String filter, final String network, final String type,
            final String search) throws DataBaseException {
        try {
            final var options = new SQLParameterParser(search, "nickname", "id=d", "login", "comment", "options", "dir",
                    "hostname", "enabled=?", "method", "email", "password");
            try (var rs = ecpds.getHostsForMap(label, filter, network, type, options.get(1, "HOS_NAME"),
                    options.get(2, "HOS_LOGIN"), options.get(0, "HOS_NICKNAME"), options.get(3, "HOS_COMMENT"),
                    options.get(4, "HOS_DATA"), options.get(5, "HOS_DIR"), options.get(6, "HOS_HOST"),
                    options.get(7, "HOS_ACTIVE"), options.get(8, "TME_NAME"), options.get(9, "HOS_USER_MAIL"),
                    options.get(10, "HOS_PASSWD"))) {
                final List<Host> list = new ArrayList<>();
                while (rs.next()) {
                    final var host = new Host();
                    host.setName(rs.getString("HOS_NAME"));
                    host.setNickname(rs.getString("HOS_NICKNAME"));
                    host.setHost(rs.getString("HOS_HOST"));
                    host.setType(rs.getString("HOS_TYPE"));
                    host.setActive(rs.getBoolean("HOS_ACTIVE"));
                    host.setAutomaticLocation(rs.getBoolean("HOS_AUTOMATIC_LOCATION"));
                    host.setNetworkName(rs.getString("HOS_NETWORK_NAME"));
                    host.setTransferMethodName(rs.getString("TME_NAME"));
                    host.setComment(rs.getString("HOS_COMMENT"));
                    final var latObj = rs.getObject("HLO_LATITUDE");
                    final var lonObj = rs.getObject("HLO_LONGITUDE");
                    if (latObj != null && lonObj != null) {
                        final var loc = new HostLocation();
                        loc.setLatitude(((Number) latObj).doubleValue());
                        loc.setLongitude(((Number) lonObj).doubleValue());
                        loc.setIp(rs.getString("HLO_IP"));
                        host.setHostLocation(loc);
                    }
                    list.add(host);
                }
                logSqlRequest("getHostsForMap", list.size());
                return list;
            }
        } catch (IOException | SQLException e) {
            _log.warn("getHostsForMap", e);
            throw new DataBaseException("getHostsForMap", e);
        }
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
     */
    public Collection<Host> getHostsByDestinationId(final String destId) throws DataBaseException {
        try (var it = ecpds.getDestinationHost(destId, Host.class)) {
            final List<Host> array = new ArrayList<>();
            while (it.hasNext()) {
                array.add(it.next());
            }
            logSqlRequest("getHostsByDestinationId", array.size());
            return array;
        } catch (IOException | SQLException e) {
            _log.warn("getHostsByDestinationId", e);
            throw new DataBaseException("getHostsByDestinationId", e);
        }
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
     */
    public Collection<Host> getHostsByTransferMethodId(final String transferMethodId) throws DataBaseException {
        try (var it = ecpds.getHostsByTransferMethodId(transferMethodId, Host.class)) {
            final List<Host> array = new ArrayList<>();
            while (it.hasNext()) {
                array.add(it.next());
            }
            logSqlRequest("getHostsByTransferMethodId", array.size());
            return array;
        } catch (IOException | SQLException e) {
            _log.warn("getHostsByTransferMethodId", e);
            throw new DataBaseException("getHostsByTransferMethodId", e);
        }
    }

    /**
     * Gets the hosts to check.
     *
     * @return the hosts to check
     */
    public Host[] getHostsToCheck() {
        final List<Host> list = new ArrayList<>();
        try (var it = ecpds.getHostsToCheck(Host.class)) {
            while (it.hasNext()) {
                list.add(it.next());
            }
        } catch (IOException | SQLException e) {
            _log.warn("getHostsToCheck", e);
        }
        logSqlRequest("getHostsToCheck", list.size());
        return list.toArray(new Host[list.size()]);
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
     */
    public Collection<TransferMethod> getTransferMethodsByEcTransModuleName(final String ecTransModuleName)
            throws DataBaseException {
        try (var it = ecpds.getTransferMethodsByEcTransModuleName(ecTransModuleName, TransferMethod.class)) {
            final List<TransferMethod> array = new ArrayList<>();
            while (it.hasNext()) {
                array.add(it.next());
            }
            logSqlRequest("getTransferMethodsByEcTransModuleName", array.size());
            return array;
        } catch (IOException | SQLException e) {
            _log.warn("getTransferMethodsByEcTransModuleName", e);
            throw new DataBaseException("getTransferMethodsByEcTransModuleName", e);
        }
    }

    /**
     * Gets the meta data by data file id.
     *
     * @param dataFileId
     *            the dataFile id
     *
     * @return the meta data by data file id
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public Collection<MetadataValue> getMetaDataByDataFileId(final long dataFileId) throws DataBaseException {
        try (var it = ecpds.getMetaDataByDataFile(dataFileId, MetadataValue.class)) {
            final List<MetadataValue> array = new ArrayList<>();
            while (it.hasNext()) {
                array.add(it.next());
            }
            Collections.sort(array, (o1, o2) -> Integer.compare(o2.getMetadataAttributeName().length(),
                    o1.getMetadataAttributeName().length()));
            logSqlRequest("getMetaDataByDataFileId", array.size());
            return array;
        } catch (IOException | SQLException e) {
            _log.warn("getMetaDataByDataFileId", e);
            throw new DataBaseException("getMetaDataByDataFileId", e);
        }
    }

    /**
     * Gets all active destination metadata field definitions.
     *
     * @return the destination meta fields
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public Collection<DestinationMetaField> getDestinationMetaFields() throws DataBaseException {
        final List<DestinationMetaField> list = new ArrayList<>();
        for (final var field : destinationMetadataCatalog().fields()) {
            if (field.getActive()) {
                list.add((DestinationMetaField) field.clone());
            }
        }
        return list;
    }

    /**
     * Gets ALL destination metadata field definitions including inactive fields.
     *
     * @return all fields
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public Collection<DestinationMetaField> getAllDestinationMetaFields() throws DataBaseException {
        final List<DestinationMetaField> list = new ArrayList<>();
        for (final var field : destinationMetadataCatalog().fields()) {
            list.add((DestinationMetaField) field.clone());
        }
        return list;
    }

    private DestinationMetadataCatalog destinationMetadataCatalog() throws DataBaseException {
        synchronized (metadataCatalogLock) {
            final var now = System.nanoTime();
            if (metadataCatalog != null && now - metadataCatalog.loadedAt() < RESULT_CACHE_TIMEOUT) {
                return metadataCatalog;
            }
            final List<DestinationMetaField> fields = new ArrayList<>();
            final Map<Integer, Set<Integer>> types = new HashMap<>();
            try {
                try (var it = ecpds.getAllDestinationMetaFields(DestinationMetaField.class)) {
                    while (it.hasNext()) {
                        fields.add((DestinationMetaField) it.next().clone());
                    }
                }
                try (var rs = executeSelect("ECpdsBase", "getDestinationMetaFieldTypes")) {
                    while (rs.next()) {
                        types.computeIfAbsent(rs.getInt("DMF_ID"), _ -> new LinkedHashSet<>())
                                .add(rs.getInt("DES_TYPE"));
                    }
                }
            } catch (final Exception e) {
                throw new DataBaseException(e.getMessage(), e);
            }
            metadataCatalog = new DestinationMetadataCatalog(fields, types, now);
            return metadataCatalog;
        }
    }

    private void invalidateMetadataCatalog() {
        synchronized (metadataCatalogLock) {
            metadataCatalog = null;
        }
    }

    @Override
    public void clearCache() {
        super.clearCache();
        synchronized (systemMessageCacheLock) {
            systemMessageCache = null;
        }
        invalidateMetadataCatalog();
    }

    /**
     * Inserts or updates a destination metadata field definition. If DMF_ID > 0 it updates; otherwise it inserts (ID
     * auto-generated).
     *
     * @param field
     *            the field definition
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public void saveDestinationMetaField(final DestinationMetaField field) throws DataBaseException {
        try {
            if (field.DMF_ID != null && field.DMF_ID > 0) {
                update(field);
            } else {
                insert(field, true);
            }
        } finally {
            invalidateMetadataCatalog();
        }
    }

    /**
     * Deletes a destination metadata field definition (and cascades to values and type rows via DB FK).
     *
     * @param field
     *            the field to delete
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public void deleteDestinationMetaField(final DestinationMetaField field) throws DataBaseException {
        try {
            remove(field);
        } catch (final Exception e) {
            throw new DataBaseException(e.getMessage(), e);
        } finally {
            invalidateMetadataCatalog();
        }
    }

    /**
     * Gets a map of fieldId → set of allowed DES_TYPE values. An empty set for a given fieldId means "applies to all
     * types".
     *
     * @return the field type map
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public java.util.Map<Integer, java.util.Set<Integer>> getDestinationMetaFieldTypeMap() throws DataBaseException {
        final var map = new java.util.HashMap<Integer, java.util.Set<Integer>>();
        destinationMetadataCatalog().types().forEach((id, types) -> map.put(id, new LinkedHashSet<>(types)));
        return map;
    }

    /**
     * Replaces the DES_TYPE restrictions for a single field. An empty/null collection means "applies to all types"
     * (removes all rows for this field).
     *
     * @param fieldId
     *            the field id
     * @param types
     *            the allowed DES_TYPE values (empty = all)
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public void setDestinationMetaFieldTypes(final int fieldId, final java.util.Collection<Integer> types)
            throws DataBaseException {
        try {
            executeUpdate("ECpdsBase", "deleteDestinationMetaFieldTypes", parameters("fieldId", fieldId));
            if (types != null) {
                for (final int desType : types) {
                    executeUpdate("ECpdsBase", "insertDestinationMetaFieldType",
                            parameters("fieldId", fieldId, "desType", desType));
                }
            }
        } catch (final Exception e) {
            throw new DataBaseException(e.getMessage(), e);
        } finally {
            invalidateMetadataCatalog();
        }
    }

    /**
     * Gets all metadata values for a destination.
     *
     * @param destinationName
     *            the destination name
     *
     * @return the destination meta values by destination
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public Collection<DestinationMetaValue> getDestinationMetaValuesByDestination(final String destinationName)
            throws DataBaseException {
        try (var it = ecpds.getDestinationMetaValuesByDestination(destinationName, DestinationMetaValue.class)) {
            final List<DestinationMetaValue> list = new ArrayList<>();
            while (it.hasNext()) {
                list.add(it.next());
            }
            _log.debug("getDestinationMetaValuesByDestination({}): {} value(s)", destinationName, list.size());
            return list;
        } catch (final Exception e) {
            throw new DataBaseException(e.getMessage(), e);
        }
    }

    /**
     * Inserts or updates a destination metadata value. If DMV_ID > 0 it updates; otherwise it inserts (ID
     * auto-generated).
     *
     * @param value
     *            the destination meta value
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public void saveDestinationMetaValue(final DestinationMetaValue value) throws DataBaseException {
        value.setUpdated(new java.sql.Timestamp(System.currentTimeMillis()));
        if (value.DMV_ID != null && value.DMV_ID > 0) {
            update(value);
        } else {
            insert(value, true);
        }
    }

    /**
     * Deletes a destination metadata value by its PK.
     *
     * @param dmvId
     *            the dmv id
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public void deleteDestinationMetaValue(final long dmvId) throws DataBaseException {
        final var v = new DestinationMetaValue();
        v.setId(dmvId);
        remove(v);
    }

    /**
     * Atomically replaces all metadata values for a destination with the given list.
     *
     * @param destinationName
     *            the destination name
     * @param values
     *            the new values
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public void setDestinationMetaValues(final String destinationName, final Collection<DestinationMetaValue> values)
            throws DataBaseException {
        try {
            scriptTransaction("ECpdsBase", transaction -> {
                replaceDestinationMetaValues(transaction, destinationName, values);
                return null;
            });
        } catch (final RuntimeException failure) {
            throw DataBaseException.withCause("Unable to replace destination metadata values", failure);
        }
    }

    static void replaceDestinationMetaValues(final ScriptTransaction transaction, final String destinationName,
            final Collection<DestinationMetaValue> values) throws SQLException {
        replaceDestinationMetaValues(transaction, destinationName, values, null, null, null);
    }

    public String updateDestinationMetaValues(final String destinationName, final Collection<Integer> fields,
            final Collection<DestinationMetaValue> values, final String revision, final String key)
            throws DataBaseException {
        try {
            return scriptTransaction("ECpdsBase", transaction -> replaceDestinationMetaValues(transaction,
                    destinationName, values, new java.util.HashSet<>(fields), revision, key));
        } catch (final RuntimeException failure) {
            throw DataBaseException.withCause("Unable to update destination metadata values", failure);
        }
    }

    static String replaceDestinationMetaValues(final ScriptTransaction transaction, final String destinationName,
            final Collection<DestinationMetaValue> values, final Set<Integer> fields, final String revision,
            final String key) throws SQLException {
        try (var query = transaction.prepare("lockDestinationMetadata", parameters("destination", destinationName));
                var rows = query.executeQuery()) {
            if (!rows.next())
                throw new SQLException("Destination not found");
        }
        final var ids = new ArrayList<Long>();
        try (var query = transaction.prepare("getDestinationMetadataValueIds",
                parameters("destination", destinationName)); var rows = query.executeQuery()) {
            while (rows.next())
                ids.add(rows.getLong(1));
        }
        final var current = new ArrayList<DestinationMetaValue>();
        for (final var id : ids) {
            final var recordKey = new DestinationMetaValue();
            recordKey.setId(id);
            final var existing = transaction.get(recordKey);
            if (existing == null)
                throw new SQLException("Destination metadata changed during replacement");
            current.add(existing);
        }
        if (fields != null && !java.security.MessageDigest.isEqual(
                DestinationMetadataRevision.of(destinationName, current, key)
                        .getBytes(java.nio.charset.StandardCharsets.US_ASCII),
                revision.getBytes(java.nio.charset.StandardCharsets.US_ASCII)))
            return null;
        if (fields != null && values.stream().anyMatch(value -> !fields.contains(value.getFieldId())))
            throw new SQLException("Invalid metadata fields");
        final var kept = new ArrayList<DestinationMetaValue>();
        for (final var existing : current) {
            if (fields == null || fields.contains(existing.getFieldId()))
                transaction.remove(existing);
            else
                kept.add(existing);
        }
        final var now = new java.sql.Timestamp(System.currentTimeMillis());
        for (final var value : values) {
            final var replacement = new DestinationMetaValue();
            replacement.setDestinationName(destinationName);
            replacement.setFieldId(value.getFieldId());
            replacement.setValue(value.getValue());
            replacement.setPosition(value.getPosition());
            replacement.setUpdated(value.getUpdated() == null ? now : value.getUpdated());
            replacement.setBy(value.getBy());
            replacement.setIncludeInNotes(value.getIncludeInNotes());
            transaction.persist(replacement);
            kept.add(replacement);
        }
        return fields == null ? null : DestinationMetadataRevision.of(destinationName, kept, key);
    }

    /**
     * Returns the set of DMF_IDs that have at least one value assigned to any destination.
     *
     * @return set of used field ids
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public java.util.Set<Integer> getUsedMetaFieldIds() throws DataBaseException {
        final var ids = new java.util.HashSet<Integer>();
        try (var rs = executeSelect("ECpdsBase", "getUsedMetaFieldIds")) {
            while (rs.next()) {
                ids.add(rs.getInt("DMF_ID"));
            }
        } catch (final Exception e) {
            throw new DataBaseException(e.getMessage(), e);
        }
        return ids;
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
     */
    public Collection<MetadataValue> getMetaDataByAttributeName(final String id) throws DataBaseException {
        try (var rs = ecpds.getMetaDataByAttribute(id)) {
            final List<MetadataValue> array = new ArrayList<>();
            while (rs.next()) {
                final var val = new MetadataValue();
                val.setValue(rs.getString("MEV_VALUE"));
                val.setMetadataAttributeName(id);
                array.add(val);
            }
            logSqlRequest("getMetaDataByAttributeName", array.size());
            return array;
        } catch (IOException | SQLException e) {
            _log.warn("getMetaDataByAttributeName", e);
            throw new DataBaseException("getMetaDataByAttributeName", e);
        }
    }

    /**
     * Gets the data transfers by destination.
     *
     * @param destinationName
     *            the Destination name
     *
     * @return the data transfers by destination
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public DBIterator<DataTransfer> getDataTransfersByDestination(final String destinationName)
            throws DataBaseException {
        try {
            return ecpds.getDataTransfersByDestination(destinationName, DataTransfer.class);
        } catch (IOException | SQLException e) {
            _log.warn("getDataTransfersByDestination", e);
            throw new DataBaseException("getDataTransfersByDestination", e);
        }
    }

    /**
     * Reset the re-queued transfers per destination.
     *
     * @param destination
     *            the destination
     *
     * @return the int
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public int resetRequeuedTransfersPerDestination(final Destination destination) throws DataBaseException {
        try {
            return ecpds.resetDataTransferQueueAndRetryTimeToScheduledTime(destination.getName());
        } catch (IOException | SQLException e) {
            _log.warn("resetRequeuedTransfersPerDestination", e);
            throw new DataBaseException("resetRequeuedTransfersPerDestination", e);
        }
    }

    /**
     * Gets the data transfers by transfer server.
     *
     * @param server
     *            the server
     *
     * @return the data transfers by transfer server
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public DBIterator<DataTransfer> getDataTransfersByTransferServer(final TransferServer server)
            throws DataBaseException {
        try {
            return ecpds.getDataTransfersByTransferServer(server.getName(), DataTransfer.class);
        } catch (IOException | SQLException e) {
            _log.warn("getDataTransfersByTransferServer", e);
            throw new DataBaseException("getDataTransfersByTransferServer", e);
        }
    }

    /**
     * Gets the data transfers by destination and identity.
     *
     * @param cache
     *            the data transfer cache
     * @param destination
     *            the destination
     * @param identity
     *            the identity
     *
     * @return the data transfers by destination and identity
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public Collection<DataTransfer> getDataTransfersByDestinationAndIdentity(final DataTransferCache cache,
            final String destination, final String identity) throws DataBaseException {
        try (var it = ecpds.getDataTransfersByDestinationAndIdentity(destination, identity, DataTransfer.class)) {
            final List<DataTransfer> array = new ArrayList<>();
            while (it.hasNext()) {
                array.add(cache.getFromCache(it.next()));
            }
            logSqlRequest("getDataTransfersByDestinationAndIdentity", array.size());
            return array;
        } catch (IOException | SQLException e) {
            _log.warn("getDataTransfersByDestinationAndIdentity", e);
            throw new DataBaseException("getDataTransfersByDestinationAndIdentity", e);
        }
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
     */
    public Collection<List<String>> getTransferCountWithDestinationAndMetadataValueByMetadataName(
            final String metadataName) throws DataBaseException {
        try (var rs = ecpds.getDataTransferCountDestinationAndMetadataValueByMetadataName(metadataName)) {
            final List<List<String>> results = new ArrayList<>();
            while (rs.next()) {
                final List<String> p = new ArrayList<>(3);
                p.add(rs.getString("destination"));
                p.add(rs.getString("value"));
                p.add(rs.getString("count"));
                results.add(p);
            }
            logSqlRequest("getTransferCountWithDestinationAndMetadataValueByMetadataName", results.size());
            return results;
        } catch (IOException | SQLException e) {
            _log.warn("getTransferCountWithDestinationAndMetadataValueByMetadataName");
            throw new DataBaseException("getTransferCountWithDestinationAndMetadataValueByMetadataName", e);
        }
    }

    /**
     * Gets the data transfers by destination product and time on date.
     *
     * @param cache
     *            the data transfer cache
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
     */
    public Collection<DataTransfer> getDataTransfersByDestinationProductAndTimeOnDate(final DataTransferCache cache,
            final String destinationName, final String product, final String time, final Date fromIsoDate,
            final Date toIsoDate) throws DataBaseException {
        try (var it = ecpds.getDataTransfersByDestinationProductAndTimeOnDate(destinationName, product, time,
                new Timestamp(fromIsoDate.getTime()), new Timestamp(toIsoDate.getTime()), DataTransfer.class)) {
            final List<DataTransfer> array = new ArrayList<>();
            while (it.hasNext()) {
                array.add(cache.getFromCache(it.next()));
            }
            logSqlRequest("getDataTransfersByDestinationProductAndTimeOnDate", array.size());
            return array;
        } catch (IOException | SQLException e) {
            _log.warn("getDataTransfersByDestinationProductAndTimeOnDate", e);
            throw new DataBaseException("getDataTransfersByDestinationProductAndTimeOnDate", e);
        }
    }

    /**
     * Gets the data transfers by destination on date.
     *
     * @param cache
     *            the data transfer cache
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
     */
    public Collection<DataTransfer> getDataTransfersByDestinationOnDate(final DataTransferCache cache,
            final String destinationName, final Date fromIsoDate, final Date toIsoDate) throws DataBaseException {
        try (var it = ecpds.getDataTransfersByDestinationAndTargetOnDate(destinationName, null,
                new Timestamp(fromIsoDate.getTime()), new Timestamp(toIsoDate.getTime()), DataTransfer.class)) {
            final List<DataTransfer> array = new ArrayList<>();
            while (it.hasNext()) {
                array.add(cache.getFromCache(it.next()));
            }
            logSqlRequest("getDataTransfersByDestinationOnDate", array.size());
            return array;
        } catch (IOException | SQLException e) {
            _log.warn("getDataTransfersByDestinationOnDate", e);
            throw new DataBaseException("getDataTransfersByDestinationOnDate", e);
        }
    }

    /**
     * Gets the data transfers by destination on date iterator.
     *
     * @param destinationName
     *            the destination name
     * @param target
     *            the target
     * @param fromIsoDate
     *            the from iso date
     * @param toIsoDate
     *            the to iso date
     *
     * @return the data transfers by destination on date iterator
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public DBIterator<DataTransfer> getDataTransfersByDestinationAndTargetOnDateIterator(final String destinationName,
            final String target, final Date fromIsoDate, final Date toIsoDate) throws DataBaseException {
        try {
            return ecpds.getDataTransfersByDestinationAndTargetOnDate(destinationName, target,
                    new Timestamp(fromIsoDate.getTime()), new Timestamp(toIsoDate.getTime()), DataTransfer.class);
        } catch (IOException | SQLException e) {
            _log.warn("getDataTransfersByDestinationAndTargetOnDateIterator", e);
            throw new DataBaseException("getDataTransfersByDestinationAndTargetOnDateIterator", e);
        }
    }

    /**
     * Gets the data transfers by destination on date iterator (v2).
     *
     * @param destinationName
     *            the destination name
     * @param target
     *            the target
     * @param fromIsoDate
     *            the from iso date
     * @param toIsoDate
     *            the to iso date
     * @param sort
     *            the sort
     * @param order
     *            the order
     *
     * @return the data transfers by destination on date iterator
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     * @throws SQLException
     *             the SQL exception
     */
    public CloseableIterator<DataTransfer> getDataTransfersByDestinationAndTargetOnDateIterator2(
            final String destinationName, final String target, final Date fromIsoDate, final Date toIsoDate,
            final int sort, final int order) throws IOException, SQLException {
        return new CloseableIterator<>() {
            final DBResultSet rs = ecpds.getDataTransfersByDestinationAndTargetOnDate2(destinationName, target,
                    new Timestamp(fromIsoDate.getTime()), new Timestamp(toIsoDate.getTime()), sort, order);

            @Override
            public boolean hasNext() {
                try {
                    return rs.next();
                } catch (final SQLException e) {
                    // Do not pretend that the end of the data was reached: the caller would
                    // return a truncated listing as if it was complete.
                    _log.warn("getDataTransfersByDestinationAndTargetOnDateIterator2: reading the next row failed", e);
                    throw new IllegalStateException("Database listing failed", e);
                }
            }

            @Override
            public DataTransfer next() {
                final DataTransfer transfer;
                try {
                    transfer = new DataTransfer();
                    transfer.setId(rs.getLong("DAT_ID"));
                    transfer.setSize(rs.getString("DAT_SIZE"));
                    transfer.setTarget(rs.getString("DAT_TARGET"));
                    transfer.setScheduledTime(rs.getTimestamp("DAT_SCHEDULED_TIME"));
                    transfer.setQueueTime(rs.getTimestamp("DAT_QUEUE_TIME"));
                    transfer.setTimeBase(rs.getTimestamp("DAT_TIME_BASE"));
                    setListingDataFile(transfer, rs);
                } catch (final SQLException e) {
                    _log.warn("getDataTransfersByDestinationAndTargetOnDateIterator2: reading a row failed", e);
                    throw new IllegalStateException("Database listing failed", e);
                }
                return transfer;
            }

            @Override
            public void close() {
                if (rs != null) {
                    rs.close();
                }
            }
        };
    }

    /**
     * Gets the data transfers by destination on transmission date.
     *
     * @param cache
     *            the data transfer cache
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
     */
    public Collection<DataTransfer> getDataTransfersByDestinationOnTransmissionDate(final DataTransferCache cache,
            final String destinationName, final Date fromIsoDate, final Date toIsoDate) throws DataBaseException {
        try (var it = ecpds.getDataTransfersByDestinationAndTargetOnTransmissionDate(destinationName, null,
                new Timestamp(fromIsoDate.getTime()), new Timestamp(toIsoDate.getTime()), DataTransfer.class)) {
            final List<DataTransfer> array = new ArrayList<>();
            while (it.hasNext()) {
                array.add(cache.getFromCache(it.next()));
            }
            logSqlRequest("getDataTransfersByDestinationOnTransmissionDate", array.size());
            return array;
        } catch (SQLException | IOException e) {
            _log.warn("getDataTransfersByDestinationOnTransmissionDate", e);
            throw new DataBaseException("getDataTransfersByDestinationOnTransmissionDate", e);
        }
    }

    /**
     * Gets the dates by destination and target on date.
     *
     * @param destinationName
     *            the destination name
     * @param order
     *            the order
     *
     * @return the dates by destination and target on date
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public Long[] getDatesByDestinationAndTargetOnDate(final String destinationName, final int order)
            throws DataBaseException {
        try (var rs = ecpds.getDatesByDestinationAndTargetOnDate(destinationName, order)) {
            final List<Long> list = new ArrayList<>();
            while (rs.next()) {
                list.add(rs.getLong("DAF_TIME_BASE"));
            }
            logSqlRequest("getDatesByDestinationAndTargetOnDate", list.size());
            return list.toArray(new Long[list.size()]);
        } catch (SQLException | IOException e) {
            _log.warn("getDatesByDestinationAndTargetOnDate", e);
            throw new DataBaseException("getDatesByDestinationAndTargetOnDate", e);
        }
    }

    /**
     * Gets the data transfers by destination and target iterator.
     *
     * @param destinationName
     *            the destination name
     * @param target
     *            the target
     * @param runnable
     *            the runnable
     *
     * @return the data transfers by destination and target iterator
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public DBIterator<DataTransfer> getDataTransfersByDestinationAndTargetIterator(final String destinationName,
            final String target, final boolean runnable) throws DataBaseException {
        try {
            return ecpds.getDataTransfersByDestinationAndTarget(destinationName, target, runnable, DataTransfer.class);
        } catch (SQLException | IOException e) {
            _log.warn("getDataTransfersByDestinationAndTargetIterator", e);
            throw new DataBaseException("getDataTransfersByDestinationAndTargetIterator", e);
        }
    }

    /**
     * Gets the data transfers by destination and target iterator (v2).
     *
     * @param destinationName
     *            the destination name
     * @param target
     *            the target
     * @param runnable
     *            the runnable
     * @param sort
     *            the sort
     * @param order
     *            the order
     *
     * @return the data transfers by destination and target iterator
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     * @throws SQLException
     *             the SQL exception
     */
    public CloseableIterator<DataTransfer> getDataTransfersByDestinationAndTargetIterator2(final String destinationName,
            final String target, final boolean runnable, final int sort, final int order)
            throws IOException, SQLException {
        return getDataTransfersByDestinationAndTargetIterator2(destinationName, target, runnable, sort, order, null);
    }

    /**
     * Gets the data transfers by destination and target iterator (v2), optionally leaving out the transfers that are in
     * a sub-directory (see {@link #getDirectoriesByDestinationAndTarget}).
     *
     * @param destinationName
     *            the destination name
     * @param target
     *            the target
     * @param runnable
     *            the runnable
     * @param sort
     *            the sort
     * @param order
     *            the order
     * @param deep
     *            when not null, the LIKE pattern of the targets in a sub-directory, which are left out
     *
     * @return the data transfers by destination and target iterator
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     * @throws SQLException
     *             the SQL exception
     */
    public CloseableIterator<DataTransfer> getDataTransfersByDestinationAndTargetIterator2(final String destinationName,
            final String target, final boolean runnable, final int sort, final int order, final String deep)
            throws IOException, SQLException {
        return listingIterator(
                ecpds.getDataTransfersByDestinationAndTarget2(destinationName, target, runnable, sort, order, deep),
                "getDataTransfersByDestinationAndTargetIterator2");
    }

    /**
     * Regular expression of the targets that cannot be handled by SQL when listing directories (empty names, '.' or
     * '..' elements, back-slashes, trailing slash). They are always returned one by one and normalized in Java.
     */
    public static final String IRREGULAR_TARGETS = "(^|/)[.]{1,2}(/|$)|//|[\\\\]|/$";

    /**
     * A sub-directory with the most recent time of the runnable transfers below it.
     *
     * @param name
     *            the name
     * @param time
     *            the most recent scheduled time
     * @param id
     *            the most recent data transfer id
     */
    public record DirectoryEntry(String name, long time, long id) {
    }

    /**
     * Gets the sub-directories directly below a path in one request instead of reading all the transfers below it.
     *
     * @param destinationName
     *            the destination name
     * @param target
     *            the LIKE pattern of the targets below the path
     * @param deep
     *            the LIKE pattern of the targets that are in a sub-directory
     * @param skip
     *            the position of the sub-directory name in the target (starting at 1)
     *
     * @return the sub-directories
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public List<DirectoryEntry> getDirectoriesByDestinationAndTarget(final String destinationName, final String target,
            final String deep, final int skip) throws DataBaseException {
        try (var rs = ecpds.getDirectoriesByDestinationAndTarget(destinationName, target, deep, skip,
                System.currentTimeMillis())) {
            final List<DirectoryEntry> list = new ArrayList<>();
            while (rs.next()) {
                list.add(new DirectoryEntry(rs.getString("DIR_NAME"), rs.getLong("DIR_TIME"), rs.getLong("DIR_ID")));
            }
            logSqlRequest("getDirectoriesByDestinationAndTarget", list.size());
            return list;
        } catch (SQLException | IOException e) {
            _log.warn("getDirectoriesByDestinationAndTarget", e);
            throw new DataBaseException("getDirectoriesByDestinationAndTarget", e);
        }
    }

    /**
     * Searches the data transfers that are listed for a destination by the metadata of their data files. The rules are
     * written like the ones of the destination page, e.g. meta.stream=oper meta.step&gt;=24; all must match.
     *
     * @param destinationName
     *            the destination
     * @param rules
     *            the rules on the metadata
     * @param from
     *            the start of the period (time base)
     * @param to
     *            the end of the period (time base)
     * @param limit
     *            the maximum number of rows, the most recent first
     *
     * @return the iterator, to be closed by the caller
     *
     * @throws IOException
     *             if the rules are not valid
     * @throws SQLException
     *             the SQL exception
     */
    public CloseableIterator<DataTransfer> searchDataTransfersByMetadata(final String destinationName,
            final String rules, final Date from, final Date to, final int limit) throws IOException, SQLException {
        final var options = new SQLParameterParser(rules, "target", SQLParameterParser.METADATA_OPTION);
        if (!options.hasMetadata() || options.has("target")) {
            throw new IOException("Only meta.<name> rules are accepted");
        }
        return listingIterator(
                ecpds.searchDataTransfersByMetadata(destinationName, options.getMetadata("DF"),
                        new Timestamp(from.getTime()), new Timestamp(to.getTime()), System.currentTimeMillis(), limit),
                "searchDataTransfersByMetadata");
    }

    private static CloseableIterator<DataTransfer> listingIterator(final DBResultSet rs, final String label) {
        return new CloseableIterator<>() {
            @Override
            public boolean hasNext() {
                try {
                    return rs.next();
                } catch (final SQLException e) {
                    // Do not pretend that the end of the data was reached: the caller would
                    // return a truncated listing as if it was complete.
                    _log.warn("{}: reading the next row failed", label, e);
                    throw new IllegalStateException("Database listing failed", e);
                }
            }

            @Override
            public DataTransfer next() {
                final DataTransfer transfer;
                try {
                    transfer = new DataTransfer();
                    transfer.setId(rs.getLong("DAT_ID"));
                    transfer.setSize(rs.getString("DAT_SIZE"));
                    transfer.setTarget(rs.getString("DAT_TARGET"));
                    transfer.setScheduledTime(rs.getTimestamp("DAT_SCHEDULED_TIME"));
                    transfer.setTimeBase(rs.getTimestamp("DAT_TIME_BASE"));
                    setListingDataFile(transfer, rs);
                } catch (final SQLException e) {
                    _log.warn("{}: reading a row failed", label, e);
                    throw new IllegalStateException("Database listing failed", e);
                }
                return transfer;
            }

            @Override
            public void close() {
                if (rs != null) {
                    rs.close();
                }
            }
        };
    }

    private static void setListingDataFile(final DataTransfer transfer, final DBResultSet rs) throws SQLException {
        final var id = rs.getLong("FILE_VERSION_ID");
        if (!rs.wasNull()) {
            final var file = new DataFile(id);
            file.setFileInstance(rs.getInteger("DAF_FILE_INSTANCE"));
            transfer.setDataFile(file);
        }
    }

    /**
     * Gets the bad data transfers by destination.
     *
     * @param cache
     *            the data transfer cache
     * @param destinationName
     *            the destination name
     *
     * @return the bad data transfers by destination
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public Collection<DataTransfer> getBadDataTransfersByDestination(final DataTransferCache cache,
            final String destinationName) throws DataBaseException {
        try (var it = ecpds.getBadDataTransfersByDestination(destinationName, DataTransfer.class)) {
            final List<DataTransfer> array = new ArrayList<>();
            while (it.hasNext()) {
                array.add(cache.getFromCache(it.next()));
            }
            logSqlRequest("getBadDataTransfersByDestination", array.size());
            return array;
        } catch (SQLException | IOException e) {
            _log.warn("getBadDataTransfersByDestination", e);
            throw new DataBaseException("getBadDataTransfersByDestination", e);
        }
    }

    public Collection<DataTransfer> getSortedBadDataTransfersByDestination(final DataTransferCache cache,
            final String destinationName, final DataBaseCursor cursor) throws DataBaseException {
        try (var rs = ecpds.getSortedBadDataTransfersByDestination(destinationName, cursor.getSort(), cursor.getOrder(),
                cursor.getStart(), cursor.getLength(), cursor.getSearch())) {
            final List<DataTransfer> array = new ArrayList<>();
            final var hosts = new HashMap<String, Host>();
            DataTransfer initialTransfer = null;
            while (rs.next()) {
                final var transfer = new DataTransfer();
                transfer.setId(rs.getLong("DAT_ID"));
                transfer.setDestinationName(rs.getString("DES_NAME"));
                transfer.setTarget(rs.getString("DAT_TARGET"));
                transfer.setStatusCode(rs.getString("STA_CODE"));
                transfer.setUserStatus(rs.getString("DAT_USER_STATUS"));
                transfer.setSent(rs.getLong("DAT_SENT"));
                transfer.setSize(rs.getLong("DAT_SIZE"));
                transfer.setDuration(rs.getLong("DAT_DURATION"));
                transfer.setPriority(rs.getInt("DAT_PRIORITY"));
                transfer.setComment(rs.getString("DAT_COMMENT"));
                transfer.setScheduledTime(rs.getTimestamp("DAT_SCHEDULED_TIME"));
                transfer.setFailedTime(rs.getTimestamp("DAT_FAILED_TIME"));
                transfer.setStartCount(rs.getInt("DAT_START_COUNT"));
                _setHost(this, transfer, rs.getString("HOS_NAME"), hosts);
                final var used = cache.getFromCache(transfer);
                if (initialTransfer == null) {
                    initialTransfer = used;
                }
                array.add(used);
            }
            if (initialTransfer != null) {
                initialTransfer.setCollectionSize(rs.getFoundRows(cursor));
            }
            logSqlRequest("getSortedBadDataTransfersByDestination(" + cursor + ")", array.size());
            return array;
        } catch (SQLException | IOException e) {
            _log.warn("getSortedBadDataTransfersByDestination", e);
            throw new DataBaseException("getSortedBadDataTransfersByDestination", e);
        }
    }

    public Collection<DataTransfer> getSortedBadDataTransfers(final DataTransferCache cache,
            final DataBaseCursor cursor) throws DataBaseException {
        try (var rs = ecpds.getSortedBadDataTransfers(cursor.getSort(), cursor.getOrder(), cursor.getStart(),
                cursor.getLength(), cursor.getSearch())) {
            final List<DataTransfer> array = new ArrayList<>();
            final var hosts = new HashMap<String, Host>();
            DataTransfer initialTransfer = null;
            while (rs.next()) {
                final var transfer = new DataTransfer();
                transfer.setId(rs.getLong("DAT_ID"));
                transfer.setDestinationName(rs.getString("DES_NAME"));
                transfer.setTarget(rs.getString("DAT_TARGET"));
                transfer.setStatusCode(rs.getString("STA_CODE"));
                transfer.setUserStatus(rs.getString("DAT_USER_STATUS"));
                transfer.setSent(rs.getLong("DAT_SENT"));
                transfer.setSize(rs.getLong("DAT_SIZE"));
                transfer.setDuration(rs.getLong("DAT_DURATION"));
                transfer.setPriority(rs.getInt("DAT_PRIORITY"));
                transfer.setComment(rs.getString("DAT_COMMENT"));
                transfer.setScheduledTime(rs.getTimestamp("DAT_SCHEDULED_TIME"));
                transfer.setFailedTime(rs.getTimestamp("DAT_FAILED_TIME"));
                transfer.setStartCount(rs.getInt("DAT_START_COUNT"));
                _setHost(this, transfer, rs.getString("HOS_NAME"), hosts);
                final var used = cache.getFromCache(transfer);
                if (initialTransfer == null) {
                    initialTransfer = used;
                }
                array.add(used);
            }
            if (initialTransfer != null) {
                initialTransfer.setCollectionSize(rs.getFoundRows(cursor));
            }
            logSqlRequest("getSortedBadDataTransfers(" + cursor + ")", array.size());
            return array;
        } catch (SQLException | IOException e) {
            _log.warn("getSortedBadDataTransfers", e);
            throw new DataBaseException("getSortedBadDataTransfers", e);
        }
    }

    /**
     * Gets the bad data transfers by destination count.
     *
     * @param destinationName
     *            the destination name
     *
     * @return the bad data transfers by destination count
     */
    public int getBadDataTransfersByDestinationCount(final String destinationName) {
        try {
            return ecpds.getBadDataTransfersByDestinationCount(destinationName);
        } catch (SQLException | IOException e) {
            _log.warn("getBadDataTransfersByDestinationCount", e);
        }
        return -1;
    }

    /**
     * Gets the valid data transfers by data file id count.
     *
     * @param isProxy
     *            the is proxy
     * @param dataFileId
     *            the data file id
     *
     * @return the valid data transfers by data file id count
     */
    public boolean isValidDataFile(final boolean isProxy, final long dataFileId) {
        try {
            return ecpds.getValidDataTransfersCount(isProxy, dataFileId) > 0;
        } catch (SQLException | IOException e) {
            _log.warn("isValidDataFile", e);
            return true; // By default let's make it as a valid data file to avoid its deletion.
        }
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
     */
    public int getDataTransferCountNotDoneByProductAndTimeOnDate(final String destination, final String product,
            final String time, final Date from, final Date to) throws DataBaseException {
        try {
            return ecpds.getDataTransferCountNotDoneByDestinationProductAndTimeOnDate(destination, product, time,
                    new Timestamp(System.currentTimeMillis()), new Timestamp(from.getTime()),
                    new Timestamp(to.getTime()));
        } catch (SQLException | IOException e) {
            _log.warn("getDataTransferCountNotDoneByProductAndTimeOnDate", e);
            throw new DataBaseException(e.getMessage());
        }
    }

    /**
     * Gets the sorted transfer history by destination on product date.
     *
     * @param destinationName
     *            the destination name
     * @param fromIsoDate
     *            the from iso date
     * @param toIsoDate
     *            the to iso date
     * @param afterScheduleTime
     *            the after schedule time
     * @param cursor
     *            the cursor
     *
     * @return the sorted transfer history by destination on product date
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public Collection<TransferHistory> getSortedTransferHistoryByDestinationOnProductDate(final String destinationName,
            final Date fromIsoDate, final Date toIsoDate, final boolean afterScheduleTime, final DataBaseCursor cursor)
            throws DataBaseException {
        try (var rs = ecpds.getSortedTransferHistoryPerDestinationOnProductDate(destinationName,
                new Timestamp(fromIsoDate.getTime()), new Timestamp(toIsoDate.getTime()), afterScheduleTime,
                cursor.getSort(), cursor.getOrder(), cursor.getStart(), cursor.getLength())) {
            final var hosts = new HashMap<String, Host>();
            final List<TransferHistory> array = new ArrayList<>();
            TransferHistory initialHistory = null; // In the first TransferHistory we set the collection size (total)!
            while (rs.next()) {
                final var history = new TransferHistory();
                if (initialHistory == null) {
                    initialHistory = history;
                }
                history.setId(rs.getLong("TRH_ID"));
                history.setDestinationName(rs.getString("DES_NAME"));
                history.setComment(rs.getString("TRH_COMMENT"));
                history.setDataTransferId(rs.getLong("DAT_ID"));
                history.setError(rs.getBoolean("TRH_ERROR"));
                history.setSent(rs.getLong("TRH_SENT"));
                history.setTime(rs.getTimestamp("TRH_TIME"));
                history.setStatusCode(rs.getString("STA_CODE"));
                _setHost(this, history, rs.getString("HOS_NAME"), hosts);
                array.add(history);
            }
            // Let's set the full size of the Collection in the first
            // TransferHistory (if we have any)!
            if (initialHistory != null) {
                initialHistory.setCollectionSize(rs.getFoundRows(cursor));
            }
            logSqlRequest("getSortedTransferHistoryByDestinationOnProductDate(" + cursor + ")", array.size());
            return array;
        } catch (SQLException | IOException e) {
            _log.warn("getSortedTransferHistoryByDestinationOnProductDate", e);
            throw new DataBaseException("getSortedTransferHistoryByDestinationOnProductDate", e);
        }
    }

    /**
     * Gets the sorted transfer history by destination on history date.
     *
     * @param destinationName
     *            the destination name
     * @param fromIsoDate
     *            the from iso date
     * @param toIsoDate
     *            the to iso date
     * @param afterScheduleTime
     *            the after schedule time
     * @param cursor
     *            the cursor
     *
     * @return the sorted transfer history by destination on history date
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public Collection<TransferHistory> getSortedTransferHistoryByDestinationOnHistoryDate(final String destinationName,
            final Date fromIsoDate, final Date toIsoDate, final boolean afterScheduleTime, final DataBaseCursor cursor)
            throws DataBaseException {
        try (var rs = ecpds.getSortedTransferHistoryPerDestinationOnHistoryDate(destinationName,
                new Timestamp(fromIsoDate.getTime()), new Timestamp(toIsoDate.getTime()), afterScheduleTime,
                cursor.getSort(), cursor.getOrder(), cursor.getStart(), cursor.getLength())) {
            final var hosts = new HashMap<String, Host>();
            final List<TransferHistory> array = new ArrayList<>();
            TransferHistory initialHistory = null; // In the first TransferHistory we set the collection size (total)!
            while (rs.next()) {
                final var history = new TransferHistory();
                if (initialHistory == null) {
                    initialHistory = history;
                }
                history.setId(rs.getLong("TRH_ID"));
                history.setDestinationName(rs.getString("DES_NAME"));
                history.setComment(rs.getString("TRH_COMMENT"));
                history.setDataTransferId(rs.getLong("DAT_ID"));
                history.setError(rs.getBoolean("TRH_ERROR"));
                history.setSent(rs.getLong("TRH_SENT"));
                history.setTime(rs.getTimestamp("TRH_TIME"));
                history.setStatusCode(rs.getString("STA_CODE"));
                _setHost(this, history, rs.getString("HOS_NAME"), hosts);
                array.add(history);
            }
            // Let's set the full size of the Collection in the first
            // TransferHistory (if we have any)!
            if (initialHistory != null) {
                initialHistory.setCollectionSize(rs.getFoundRows(cursor));
            }
            logSqlRequest("getSortedTransferHistoryByDestinationOnHistoryDate(" + cursor + ")", array.size());
            return array;
        } catch (SQLException | IOException e) {
            _log.warn("getSortedTransferHistoryByDestinationOnHistoryDate", e);
            throw new DataBaseException("getSortedTransferHistoryByDestinationOnHistoryDate", e);
        }
    }

    /**
     * Gets the ecuser events.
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
     * @return the ecuser events
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public Collection<Event> getECuserEvents(final String userName, final Date onIsoDate, final String search,
            final DataBaseCursor cursor) throws DataBaseException {
        final var date = new java.sql.Date(onIsoDate.getTime());
        try (var rs = ecpds.getECUserEvents(getSQLLikeFormattedString(userName), date,
                getSQLLikeFormattedString(search), cursor.getSort(), cursor.getOrder(), cursor.getStart(),
                cursor.getEnd(), cursor.getLength())) {
            Event initialEvent = null; // In the first Event we set the collection size (total)!
            final List<Event> array = new ArrayList<>();
            while (rs.next()) {
                final var event = new Event();
                if (initialEvent == null) {
                    initialEvent = event;
                }
                event.setDate(date);
                event.setTime(rs.getTime("EVE_TIME"));
                event.setAction(rs.getString("EVE_ACTION"));
                event.setComment(rs.getString("EVE_COMMENT"));
                final var activity = new Activity();
                activity.setPlugin(rs.getString("ACT_PLUGIN"));
                activity.setHost(rs.getString("ACT_HOST"));
                activity.setAgent(rs.getString("ACT_AGENT"));
                activity.setECUser(new ECUser(rs.getString("ECU_NAME")));
                event.setActivity(activity);
                array.add(event);
            }
            // Let's set the full size of the Collection in the first Event (if we have
            // any)!
            if (initialEvent != null) {
                initialEvent.setCollectionSize(rs.getFoundRows(cursor));
            }
            logSqlRequest("getECuserEvents(" + cursor + ")", array.size());
            return array;
        } catch (SQLException | IOException e) {
            _log.warn("getECuserEvents", e);
            throw new DataBaseException("getECuserEvents", e);
        }
    }

    /**
     * Gets the API events of a day, filtered, sorted and paged by the database (the date index limits the rows read to
     * the day). The collection size (total) is set in the first event.
     *
     * @param clientId
     *            the API client to show (null or blank for all)
     * @param onDate
     *            the day
     * @param search
     *            the text to look for in client, service, host and message
     * @param cursor
     *            the cursor (sort: 0 date, 1 client, 2 service, 3 host; order: 1 ascending, 2 descending)
     *
     * @return the API events
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public Collection<ApiEvent> getApiEventsFiltered(final String clientId, final Date onDate, final String search,
            final DataBaseCursor cursor) throws DataBaseException {
        final var like = getSQLLikeFormattedString(search);
        final var sort = cursor.getSort() == null || cursor.getSort().length() != 1
                || "0123".indexOf(cursor.getSort().charAt(0)) < 0 ? "0" : cursor.getSort();
        final var orderBy = sort + ("1".equals(cursor.getOrder()) ? "A" : "D");
        try (var rs = ecpds.getApiEvents(clientId, new Timestamp(DateUtil.getStartOfDay(onDate).getTime()),
                new Timestamp(DateUtil.getEndOfDay(onDate).getTime()), "%".equals(like) ? null : like, orderBy,
                cursor.getStart(), cursor.getLength())) {
            ApiEvent first = null; // In the first ApiEvent we set the collection size (total)!
            final List<ApiEvent> array = new ArrayList<>();
            while (rs.next()) {
                final var event = new ApiEvent();
                if (first == null) {
                    first = event;
                }
                event.setEventId(rs.getLong("APE_ID"));
                event.setClientId(rs.getString("APU_ID"));
                event.setService(rs.getString("APE_SERVICE"));
                event.setHost(rs.getString("APE_HOST"));
                event.setDate(new Timestamp(rs.getLong("APE_DATE")));
                event.setSuccess(rs.getBoolean("APE_SUCCESS"));
                event.setMessage(rs.getString("APE_MESSAGE"));
                array.add(event);
            }
            if (first != null) {
                first.setCollectionSize(rs.getFoundRows(cursor));
            }
            logSqlRequest("getApiEventsFiltered(" + cursor + ")", array.size());
            return array;
        } catch (SQLException | IOException e) {
            _log.warn("getApiEventsFiltered", e);
            throw new DataBaseException("getApiEventsFiltered", e);
        }
    }

    /**
     * Gets the incoming history list.
     *
     * @param incomingUserName
     *            the incoming user name
     * @param onIsoDate
     *            the on iso date
     * @param search
     *            the search
     * @param cursor
     *            the cursor
     *
     * @return the incoming history list
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public Collection<IncomingHistory> getIncomingHistory(final String incomingUserName, final Date onIsoDate,
            final String search, final DataBaseCursor cursor) throws DataBaseException {
        try (var rs = ecpds.getIncomingHistory(getSQLLikeFormattedString(incomingUserName),
                new Timestamp(DateUtil.getStartOfDay(onIsoDate).getTime()),
                new Timestamp(DateUtil.getEndOfDay(onIsoDate).getTime()), getSQLLikeFormattedString(search),
                cursor.getSort(), cursor.getOrder(), cursor.getStart(), cursor.getEnd(), cursor.getLength())) {
            IncomingHistory initialHistory = null; // In the first IncomingHistory we set the collection size (total)!
            final List<IncomingHistory> array = new ArrayList<>();
            while (rs.next()) {
                final var event = new IncomingHistory();
                if (initialHistory == null) {
                    initialHistory = event;
                }
                event.setUserName(rs.getString("INH_USER_NAME"));
                event.setStartTime(rs.getTimestamp("INH_START_TIME"));
                event.setDataTransferId(rs.getLong("DAT_ID"));
                event.setDestination(rs.getString("INH_DESTINATION"));
                event.setFileName(rs.getString("INH_FILE_NAME"));
                event.setFileSize(rs.getLong("INH_FILE_SIZE"));
                event.setDuration(rs.getLong("INH_DURATION"));
                event.setSent(rs.getLong("INH_SENT"));
                event.setProtocol(rs.getString("INH_PROTOCOL"));
                event.setTransferServer(rs.getString("INH_TRANSFER_SERVER"));
                event.setHostAddress(rs.getString("INH_HOST_ADDRESS"));
                event.setUpload(rs.getBoolean("INH_UPLOAD"));
                array.add(event);
            }
            // Let's set the full size of the Collection in the first
            // IncomingHistory (if we have any)!
            if (initialHistory != null) {
                initialHistory.setCollectionSize(rs.getFoundRows(cursor));
            }
            logSqlRequest("getIncomingHistory(" + cursor + ")", array.size());
            return array;
        } catch (SQLException | IOException e) {
            _log.warn("getIncomingHistory", e);
            throw new DataBaseException("getIncomingHistory", e);
        }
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
     */
    public Collection<ECUser> getAllowedEcUsersByHostName(final String hostName) throws DataBaseException {
        try (var it = ecpds.getAllowedEcUsersByHostName(hostName, ECUser.class)) {
            final List<ECUser> array = new ArrayList<>();
            while (it.hasNext()) {
                array.add(it.next());
            }
            logSqlRequest("getAllowedEcUsersByHostName", array.size());
            return array;
        } catch (SQLException | IOException e) {
            _log.warn("getAllowedEcUsersByHostName", e);
            throw new DataBaseException("getAllowedEcUsersByHostName", e);
        }
    }

    /**
     * Gets the traffic by destination name.
     *
     * @param destinationName
     *            the destination name
     *
     * @return the traffic
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public List<Traffic> getTrafficByDestinationName(final String destinationName) throws DataBaseException {
        try (var rs = ecpds.getTrafficByDestinationName(destinationName)) {
            final List<Traffic> array = new ArrayList<>();
            while (rs.next()) {
                final var traffic = new Traffic();
                traffic.setDate(rs.getString("DATE"));
                traffic.setBytes(rs.getLong("BYTES"));
                traffic.setDuration(rs.getLong("DURATION"));
                traffic.setFiles(rs.getInt("FILES"));
                array.add(traffic);
            }
            logSqlRequest("getTrafficByDestinationName", array.size());
            return array;
        } catch (SQLException | IOException e) {
            _log.warn("getTrafficByDestinationName", e);
            throw new DataBaseException("getTrafficByDestinationName", e);
        }
    }

    /**
     * Gets the traffic aggregated across all destinations, grouped by date.
     *
     * @return a list of traffic entries (one per date)
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public List<Traffic> getAllTraffic() throws DataBaseException {
        try (var rs = ecpds.getAllTraffic()) {
            final List<Traffic> array = new ArrayList<>();
            while (rs.next()) {
                final var traffic = new Traffic();
                traffic.setDate(rs.getString("DATE"));
                traffic.setBytes(rs.getLong("BYTES"));
                traffic.setDuration(rs.getLong("DURATION"));
                traffic.setFiles(rs.getInt("FILES"));
                array.add(traffic);
            }
            logSqlRequest("getAllTraffic", array.size());
            return array;
        } catch (SQLException | IOException e) {
            _log.warn("getAllTraffic", e);
            throw new DataBaseException("getAllTraffic", e);
        }
    }

    private static AiApiTraffic aiApiTraffic(final DBResultSet rs, final String user) throws Exception {
        final var t = new AiApiTraffic();
        if (user != null) {
            t.setUser(user);
        }
        t.setTime(rs.getTimestamp("TIME"));
        t.setCalls(rs.getLong("CALLS"));
        t.setErrors(rs.getLong("ERRORS"));
        t.setLimited(rs.getLong("LIMITED"));
        t.setDuration(rs.getLong("DURATION"));
        return t;
    }

    /**
     * Gets the AI and API traffic (calls made with personal access tokens) of all the web users, one entry per day.
     *
     * @return the traffic, newest day first
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public List<AiApiTraffic> getAllAiApiTraffic() throws DataBaseException {
        try (var rs = ecpds.getAllAiApiTraffic()) {
            final List<AiApiTraffic> array = new ArrayList<>();
            while (rs.next()) {
                array.add(aiApiTraffic(rs, null));
            }
            logSqlRequest("getAllAiApiTraffic", array.size());
            return array;
        } catch (final Exception e) {
            _log.warn("getAllAiApiTraffic", e);
            throw new DataBaseException("getAllAiApiTraffic", e);
        }
    }

    /**
     * Gets the AI and API traffic of one web user, one entry per day.
     *
     * @param userId
     *            the web user name
     *
     * @return the traffic, newest day first
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public List<AiApiTraffic> getAiApiTrafficByUser(final String userId) throws DataBaseException {
        try (var rs = ecpds.getAiApiTrafficByUser(userId)) {
            final List<AiApiTraffic> array = new ArrayList<>();
            while (rs.next()) {
                array.add(aiApiTraffic(rs, userId));
            }
            logSqlRequest("getAiApiTrafficByUser", array.size());
            return array;
        } catch (final Exception e) {
            _log.warn("getAiApiTrafficByUser", e);
            throw new DataBaseException("getAiApiTrafficByUser", e);
        }
    }

    /**
     * Adds the given counts to the hour of the given web user.
     *
     * @param t
     *            the traffic to add
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public void upsertAiApiTraffic(final AiApiTraffic t) throws DataBaseException {
        try {
            ecpds.upsertAiApiTraffic(t.getTime(), t.getUser(), t.getCalls(), t.getErrors(), t.getLimited(),
                    t.getDuration());
        } catch (final Exception e) {
            _log.warn("upsertAiApiTraffic", e);
            throw new DataBaseException("upsertAiApiTraffic", e);
        }
    }

    public List<PortalTraffic> getAllPortalTraffic() throws DataBaseException {
        try (var rs = ecpds.getAllPortalTraffic()) {
            final List<PortalTraffic> array = new ArrayList<>();
            while (rs.next()) {
                final var pt = new PortalTraffic();
                pt.setTime(rs.getTimestamp("TIME"));
                pt.setConnections(rs.getInt("CONNECTIONS"));
                pt.setDenials(rs.getLong("DENIALS"));
                pt.setBytesIn(rs.getLong("BYTES_IN"));
                pt.setBytesOut(rs.getLong("BYTES_OUT"));
                pt.setDurationIn(rs.getLong("DURATION_IN"));
                pt.setDurationOut(rs.getLong("DURATION_OUT"));
                array.add(pt);
            }
            logSqlRequest("getAllPortalTraffic", array.size());
            return array;
        } catch (final Exception e) {
            _log.warn("getAllPortalTraffic", e);
            throw new DataBaseException("getAllPortalTraffic", e);
        }
    }

    public List<PortalTraffic> getPortalTrafficByUser(final String userId) throws DataBaseException {
        try (var rs = ecpds.getPortalTrafficByUser(userId)) {
            final List<PortalTraffic> array = new ArrayList<>();
            while (rs.next()) {
                final var pt = new PortalTraffic();
                pt.setUser(userId);
                pt.setTime(rs.getTimestamp("TIME"));
                pt.setConnections(rs.getInt("CONNECTIONS"));
                pt.setDenials(rs.getLong("DENIALS"));
                pt.setBytesIn(rs.getLong("BYTES_IN"));
                pt.setBytesOut(rs.getLong("BYTES_OUT"));
                pt.setDurationIn(rs.getLong("DURATION_IN"));
                pt.setDurationOut(rs.getLong("DURATION_OUT"));
                array.add(pt);
            }
            logSqlRequest("getPortalTrafficByUser", array.size());
            return array;
        } catch (final Exception e) {
            _log.warn("getPortalTrafficByUser", e);
            throw new DataBaseException("getPortalTrafficByUser", e);
        }
    }

    public List<PortalTraffic> getRecentPortalTrafficByUser(final String userId, final int hours)
            throws DataBaseException {
        try (var rs = ecpds.getRecentPortalTrafficByUser(userId, hours)) {
            final List<PortalTraffic> array = new ArrayList<>();
            while (rs.next()) {
                final var pt = new PortalTraffic();
                pt.setUser(userId);
                pt.setTime(rs.getTimestamp("TIME"));
                pt.setConnections(rs.getInt("CONNECTIONS"));
                pt.setDenials(rs.getLong("DENIALS"));
                pt.setBytesIn(rs.getLong("BYTES_IN"));
                pt.setBytesOut(rs.getLong("BYTES_OUT"));
                pt.setDurationIn(rs.getLong("DURATION_IN"));
                pt.setDurationOut(rs.getLong("DURATION_OUT"));
                array.add(pt);
            }
            logSqlRequest("getRecentPortalTrafficByUser", array.size());
            return array;
        } catch (final Exception e) {
            _log.warn("getRecentPortalTrafficByUser", e);
            throw new DataBaseException("getRecentPortalTrafficByUser", e);
        }
    }

    public void upsertPortalTraffic(final PortalTraffic pt) throws DataBaseException {
        try {
            ecpds.upsertPortalTraffic(pt.getTime(), pt.getUser(), pt.getConnections(), pt.getDenials(), pt.getBytesIn(),
                    pt.getBytesOut(), pt.getDurationIn(), pt.getDurationOut());
        } catch (final Exception e) {
            _log.warn("upsertPortalTraffic", e);
            throw new DataBaseException("upsertPortalTraffic", e);
        }
    }

    /**
     * Upsert a portal bytes snapshot (minute-bucket aggregate) for a user.
     *
     * @param minute
     *            truncated-to-minute timestamp
     * @param user
     *            the user id
     * @param uploadBytes
     *            bytes uploaded in this bucket
     * @param downloadBytes
     *            bytes downloaded in this bucket
     *
     * @throws DataBaseException
     *             on DB error
     */
    public void upsertPortalBytesSnapshot(final Timestamp minute, final String user, final long uploadBytes,
            final long downloadBytes) throws DataBaseException {
        try {
            ecpds.upsertPortalBytesSnapshot(minute, user, uploadBytes, downloadBytes);
        } catch (final Exception e) {
            _log.warn("upsertPortalBytesSnapshot", e);
            throw new DataBaseException("upsertPortalBytesSnapshot", e);
        }
    }

    /**
     * Load all portal bytes snapshots within the given retention window for startup repopulation.
     *
     * @param retentionHours
     *            how many hours back to fetch
     *
     * @return map keyed by user id; each value contains long[] { minuteMs, uploadBytes, downloadBytes }
     *
     * @throws DataBaseException
     *             on DB error
     */
    public Map<String, List<long[]>> getRecentPortalBytesSnapshots(final int retentionHours) throws DataBaseException {
        try (var rs = ecpds.getRecentPortalBytesSnapshots(retentionHours)) {
            final Map<String, List<long[]>> result = new HashMap<>();
            var rows = 0;
            while (rs.next()) {
                final var user = rs.getString("PBS_USER");
                final var minuteTs = rs.getTimestamp("PBS_MINUTE");
                if (user != null && minuteTs != null) {
                    result.computeIfAbsent(user, _ -> new ArrayList<>()).add(new long[] { minuteTs.getTime(),
                            rs.getLong("PBS_UPLOAD_BYTES"), rs.getLong("PBS_DOWNLOAD_BYTES") });
                    rows++;
                }
            }
            logSqlRequest("getRecentPortalBytesSnapshots", rows);
            return result;
        } catch (final Exception e) {
            _log.warn("getRecentPortalBytesSnapshots", e);
            throw new DataBaseException("getRecentPortalBytesSnapshots", e);
        }
    }

    /**
     * Delete portal bytes snapshots older than the configured retention window.
     *
     * @param retentionHours
     *            number of hours to retain
     *
     * @throws DataBaseException
     *             on DB error
     */
    public void deleteOldPortalBytesSnapshots(final int retentionHours) throws DataBaseException {
        try {
            ecpds.deleteOldPortalBytesSnapshots(retentionHours);
        } catch (final Exception e) {
            _log.warn("deleteOldPortalBytesSnapshots", e);
            throw new DataBaseException("deleteOldPortalBytesSnapshots", e);
        }
    }

    public void upsertDestinationBytesSnapshot(final Timestamp minute, final String destination, final long uploadBytes,
            final long downloadBytes) throws DataBaseException {
        try {
            ecpds.upsertDestinationBytesSnapshot(minute, destination, uploadBytes, downloadBytes);
        } catch (final Exception e) {
            _log.warn("upsertDestinationBytesSnapshot", e);
            throw new DataBaseException("upsertDestinationBytesSnapshot", e);
        }
    }

    public Map<String, List<long[]>> getRecentDestinationBytesSnapshots(final int retentionHours)
            throws DataBaseException {
        try (var rs = ecpds.getRecentDestinationBytesSnapshots(retentionHours)) {
            final var result = new java.util.LinkedHashMap<String, List<long[]>>();
            while (rs.next()) {
                final var dest = rs.getString("DBS_DESTINATION");
                final var minuteTs = rs.getTimestamp("DBS_MINUTE");
                final var uploadBytes = rs.getLong("DBS_UPLOAD_BYTES");
                final var downloadBytes = rs.getLong("DBS_DOWNLOAD_BYTES");
                if (dest != null && minuteTs != null) {
                    result.computeIfAbsent(dest, _ -> new ArrayList<>())
                            .add(new long[] { minuteTs.getTime(), uploadBytes, downloadBytes });
                }
            }
            logSqlRequest("getRecentDestinationBytesSnapshots", result.size());
            return result;
        } catch (final Exception e) {
            _log.warn("getRecentDestinationBytesSnapshots", e);
            throw new DataBaseException("getRecentDestinationBytesSnapshots", e);
        }
    }

    public void deleteOldDestinationBytesSnapshots(final int retentionHours) throws DataBaseException {
        try {
            ecpds.deleteOldDestinationBytesSnapshots(retentionHours);
        } catch (final Exception e) {
            _log.warn("deleteOldDestinationBytesSnapshots", e);
            throw new DataBaseException("deleteOldDestinationBytesSnapshots", e);
        }
    }

    /**
     * Upsert a mover availability snapshot for a given minute bucket.
     *
     * @param minute
     *            the truncated-to-minute timestamp
     * @param mover
     *            the data mover name
     * @param available
     *            {@code true} if the mover sent a heartbeat during this minute
     *
     * @throws DataBaseException
     *             on DB error
     */
    public void upsertMoverAvailabilitySnapshot(final Timestamp minute, final String mover, final boolean available)
            throws DataBaseException {
        try {
            ecpds.upsertMoverAvailabilitySnapshot(minute, mover, available);
        } catch (final Exception e) {
            _log.warn("upsertMoverAvailabilitySnapshot", e);
            throw new DataBaseException("upsertMoverAvailabilitySnapshot", e);
        }
    }

    /**
     * Load mover availability snapshots within the given retention window.
     *
     * @param mover
     *            the data mover name
     * @param retentionHours
     *            how many hours back to fetch
     *
     * @return list of {@code long[2]} entries where {@code [0]} is the minute epoch-ms and {@code [1]} is 1 (up) or 0
     *         (down)
     *
     * @throws DataBaseException
     *             on DB error
     */
    public List<long[]> getMoverAvailabilitySnapshots(final String mover, final int retentionHours)
            throws DataBaseException {
        try (var rs = ecpds.getMoverAvailabilitySnapshots(mover, retentionHours)) {
            final List<long[]> result = new ArrayList<>();
            var rows = 0;
            while (rs.next()) {
                final var minuteTs = rs.getTimestamp("MAS_MINUTE");
                if (minuteTs != null) {
                    result.add(new long[] { minuteTs.getTime(), rs.getLong("MAS_AVAILABLE") });
                    rows++;
                }
            }
            logSqlRequest("getMoverAvailabilitySnapshots", rows);
            return result;
        } catch (final Exception e) {
            _log.warn("getMoverAvailabilitySnapshots", e);
            throw new DataBaseException("getMoverAvailabilitySnapshots", e);
        }
    }

    /**
     * Delete mover availability snapshots older than the configured retention window.
     *
     * @param retentionHours
     *            number of hours to retain
     *
     * @throws DataBaseException
     *             on DB error
     */
    public void deleteOldMoverAvailabilitySnapshots(final int retentionHours) throws DataBaseException {
        try {
            ecpds.deleteOldMoverAvailabilitySnapshots(retentionHours);
        } catch (final Exception e) {
            _log.warn("deleteOldMoverAvailabilitySnapshots", e);
            throw new DataBaseException("deleteOldMoverAvailabilitySnapshots", e);
        }
    }

    /**
     * Gets a map of host name to destination count using a single GROUP BY query on the ASSOCIATION table.
     *
     * @return map of host name → destination count
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public Map<String, Integer> getDestinationCountsByHost() throws DataBaseException {
        try (var rs = ecpds.getDestinationCountsByHost()) {
            final Map<String, Integer> counts = new HashMap<>();
            while (rs.next()) {
                counts.put(rs.getString("HOS_NAME"), rs.getInt("CNT"));
            }
            logSqlRequest("getDestinationCountsByHost", counts.size());
            return counts;
        } catch (SQLException | IOException e) {
            _log.warn("getDestinationCountsByHost", e);
            throw new DataBaseException("getDestinationCountsByHost", e);
        }
    }

    /**
     * Gets a map of host name to sorted list of destination names using a single ASSOCIATION table query.
     *
     * @return map of host name → sorted list of destination names
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public Map<String, List<String>> getDestinationNamesByHost() throws DataBaseException {
        try (var rs = ecpds.getDestinationNamesByHost()) {
            final Map<String, List<String>> names = new HashMap<>();
            while (rs.next()) {
                names.computeIfAbsent(rs.getString("HOS_NAME"), _ -> new ArrayList<>()).add(rs.getString("DES_NAME"));
            }
            logSqlRequest("getDestinationNamesByHost", names.size());
            return names;
        } catch (SQLException | IOException e) {
            _log.warn("getDestinationNamesByHost", e);
            throw new DataBaseException("getDestinationNamesByHost", e);
        }
    }

    /**
     * Gets the change log by key.
     *
     * @param keyName
     *            the key name
     * @param keyValue
     *            the key value
     *
     * @return the change log
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public List<ChangeLog> getChangeLogByKey(final String keyName, final String keyValue) throws DataBaseException {
        final List<ChangeLog> list = new ArrayList<>();
        try (var it = ecpds.getChangeLogByKey(keyName, keyValue, ChangeLog.class)) {
            while (it.hasNext()) {
                list.add(it.next());
            }
        } catch (SQLException | IOException e) {
            _log.warn("getChangeLogByKey", e);
        }
        logSqlRequest("getChangeLogByKey", list.size());
        return list;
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
     * @throws DataBaseException
     *             the data base exception
     */
    public ProductStatus[] getProductStatus(final String stream, final String time, final String type, final long step,
            final int limit) throws DataBaseException {
        final List<ProductStatus> list = new ArrayList<>();
        try (var rs = ecpds.getProductStatus(stream, time, type, step, limit)) {
            while (rs.next()) {
                final var product = new ProductStatus();
                product.setId(rs.getLong("PRS_ID"));
                product.setStream(rs.getString("PRS_STREAM"));
                product.setStep(rs.getInt("PRS_STEP"));
                product.setType(rs.getString("PRS_TYPE"));
                product.setTime(rs.getString("PRS_TIME"));
                product.setBuffer(rs.getLong("PRS_BUFFER"));
                product.setScheduleTime(rs.getTimestamp("PRS_SCHEDULE_TIME"));
                product.setLastUpdate(rs.getTimestamp("PRS_LAST_UPDATE"));
                product.setTimeBase(rs.getTimestamp("PRS_TIME_BASE"));
                product.setStatusCode(rs.getString("STA_CODE"));
                list.add(product);
            }
        } catch (SQLException | IOException e) {
            _log.warn("getProductStatus", e);
        }
        logSqlRequest("getProductStatus", list.size());
        return list.toArray(new ProductStatus[list.size()]);
    }

    /**
     * Gets the initial product status events.
     *
     * @return the initial product status events iterator
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    public DBIterator<ProductStatus> getInitialProductStatusEventsIterator() throws SQLException, IOException {
        return ecpds.getInitialProductStatusEvents(ProductStatus.class);
    }

    /**
     * Gets the initial product status events.
     *
     * @return the initial product status events
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public ProductStatus[] getInitialProductStatusEvents() throws DataBaseException {
        try (var it = ecpds.getInitialProductStatusEvents(ProductStatus.class)) {
            final List<ProductStatus> list = new ArrayList<>();
            while (it.hasNext()) {
                list.add(it.next());
            }
            logSqlRequest("getInitialProductStatusEvents", list.size());
            return list.toArray(new ProductStatus[list.size()]);
        } catch (SQLException | IOException e) {
            _log.warn("getInitialProductStatusEvents", e);
            throw new DataBaseException("getInitialProductStatusEvents", e);
        }
    }

    /**
     * Gets the interrupted transfers.
     *
     * @return the interrupted transfers
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public DataTransfer[] getInterruptedTransfers() throws DataBaseException {
        final List<DataTransfer> list = new ArrayList<>();
        try (var it = ecpds.getInterruptedTransfers(DataTransfer.class)) {
            while (it.hasNext()) {
                list.add(it.next());
            }
        } catch (SQLException | IOException e) {
            _log.warn("getInterruptedTransfers", e);
        }
        logSqlRequest("getInterruptedTransfers", list.size());
        return list.toArray(new DataTransfer[list.size()]);
    }

    /**
     * Gets the interrupted transfers per destination.
     *
     * @param destination
     *            the destination
     *
     * @return the interrupted transfers per destination
     */
    public DataTransfer[] getInterruptedTransfersPerDestination(final Destination destination) {
        final List<DataTransfer> list = new ArrayList<>();
        try (var it = ecpds.getInterruptedTransfersPerDestination(destination.getName(), DataTransfer.class)) {
            while (it.hasNext()) {
                list.add(it.next());
            }
        } catch (SQLException | IOException e) {
            _log.warn("getInterruptedTransfersPerDestination", e);
        }
        logSqlRequest("getInterruptedTransfersPerDestination", list.size());
        return list.toArray(new DataTransfer[list.size()]);
    }

    /**
     * Reset product status.
     *
     * @param metaStream
     *            the meta stream
     * @param metaTime
     *            the meta time
     * @param timeStep
     *            the time step
     *
     * @return the int
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public int resetProductStatus(final String metaStream, final String metaTime, final long timeStep)
            throws DataBaseException {
        try {
            return ecpds.resetProductStatus(metaStream, metaTime, timeStep);
        } catch (SQLException | IOException e) {
            _log.warn("resetProductStatus", e);
            throw new DataBaseException("resetProductStatus", e);
        }
    }

    /**
     * Removes the destination.
     *
     * @param destinationName
     *            the Destination name
     * @param remove
     *            the remove
     *
     * @return the int
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public int removeDestination(final String destinationName, final boolean remove) throws DataBaseException {
        try {
            return ecpds.removeDestination(destinationName, remove);
        } catch (SQLException | IOException e) {
            _log.warn("removeDestination", e);
            throw new DataBaseException("removeDestination", e);
        }
    }

    /**
     * Removes the host.
     *
     * @param host
     *            the host
     *
     * @return the int
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public int removeHost(final Host host) throws DataBaseException {
        final var wasActive = host.getActive();
        final Integer changed;
        try {
            final var id = Long.parseLong(host.getName());
            // First a short check, before anything is changed: the removal is refused while a password rotation or
            // other credential work is active or pending
            if (hostDeletionBlocked(id)) {
                throw new HostDeletionBlockedException();
            }
            // The Host is not used any more by the Scheduler while it is removed
            host.setActive(false);
            // An old Host can be referenced by millions of rows: they are detached in chunks (one transaction for each
            // chunk) and not in the final transaction, which would hold the locks of all of them until its end
            ecpds.detachHost(host.getName());
            // The final removal is atomic and short, and the check is done again (it can have changed meanwhile)
            changed = scriptTransactionOnce("ECpdsBase", transaction -> {
                if (!HostPasswordRotationStore.lockHost(transaction, id)) {
                    throw new SQLException("Host not found");
                }
                if (hostDeletionBlocked(transaction, id)) {
                    return null;
                }
                return transaction.executeUpdates("removeHost", parameters("hostName", id));
            });
        } catch (final HostDeletionBlockedException e) {
            host.setActive(wasActive);
            throw e;
        } catch (SQLException | IOException | RuntimeException e) {
            host.setActive(wasActive);
            _log.warn("removeHost", e);
            throw DataBaseException.withCause("Host deletion failed; check password rotation and related records", e);
        }
        if (changed == null) {
            host.setActive(wasActive);
            throw new HostDeletionBlockedException();
        }
        clearCache();
        return changed;
    }

    /**
     * Checks if a password rotation or other credential work prevents the removal of the host.
     *
     * @param id
     *            the host id
     *
     * @return true, if the host cannot be removed now
     *
     * @throws SQLException
     *             the SQL exception
     */
    private boolean hostDeletionBlocked(final long id) throws SQLException {
        final Boolean blocked = scriptTransactionOnce("ECpdsBase", transaction -> {
            if (!HostPasswordRotationStore.lockHost(transaction, id)) {
                throw new SQLException("Host not found");
            }
            return hostDeletionBlocked(transaction, id);
        });
        return blocked;
    }

    private static boolean hostDeletionBlocked(final ScriptTransaction transaction, final long id) throws SQLException {
        try (final var query = transaction.prepare("getHostPasswordDeletionBlocker", parameters("host", id));
                final var rows = query.executeQuery()) {
            return rows.next();
        }
    }

    /**
     * Removes the transfer group (nullifies TRG_NAME in DATA_FILE, HOST and DESTINATION before deletion).
     *
     * @param group
     *            the transfer group
     *
     * @return the int
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public int removeTransferGroup(final TransferGroup group) throws DataBaseException {
        try {
            return ecpds.removeTransferGroup(group.getName());
        } catch (SQLException | IOException e) {
            _log.warn("removeTransferGroup", e);
            throw new DataBaseException("removeTransferGroup", e);
        }
    }

    /**
     * Removes the web user.
     *
     * @param user
     *            the web user
     *
     * @return the int
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public int removeWebUser(final WebUser user) throws DataBaseException {
        try {
            return ecpds.removeWebUser(user.getId());
        } catch (SQLException | IOException e) {
            _log.warn("removeWebUser", e);
            throw new DataBaseException("removeWebUser", e);
        }
    }

    /**
     * Removes the category.
     *
     * @param category
     *            the category
     *
     * @return the int
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public int removeCategory(final Category category) throws DataBaseException {
        try {
            return ecpds.removeCategory(String.valueOf(category.getId()));
        } catch (SQLException | IOException e) {
            _log.warn("removeCategory", e);
            throw new DataBaseException("removeCategory", e);
        }
    }

    /**
     * Removes the url.
     *
     * @param url
     *            the url
     *
     * @return the int
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public int removeUrl(final Url url) throws DataBaseException {
        try {
            return ecpds.removeUrl(url.getName());
        } catch (SQLException | IOException e) {
            _log.warn("removeUrl", e);
            throw new DataBaseException("removeUrl", e);
        }
    }

    /**
     * Removes the IncomingUser.
     *
     * @param user
     *            the incoming user
     *
     * @return the int
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public int removeIncomingUser(final IncomingUser user) throws DataBaseException {
        try {
            return ecpds.removeIncomingUser(user.getId());
        } catch (SQLException | IOException e) {
            _log.warn("removeIncomingUser", e);
            throw new DataBaseException("removeIncomingUser", e);
        }
    }

    /**
     * Removes the IncomingPolicy.
     *
     * @param policy
     *            the incoming policy
     *
     * @return the int
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public int removeIncomingPolicy(final IncomingPolicy policy) throws DataBaseException {
        try {
            return ecpds.removeIncomingPolicy(policy.getId());
        } catch (SQLException | IOException e) {
            _log.warn("removeIncomingPolicy", e);
            throw new DataBaseException("removeIncomingPolicy", e);
        }
    }

    /**
     * Gets all feedback entries, most recent first.
     *
     * @return the feedback list
     */
    public List<Feedback> getFeedbackList() {
        final List<Feedback> list = new ArrayList<>();
        try (var it = getAll(Feedback.class)) {
            while (it.hasNext()) {
                list.add(it.next());
            }
            list.sort((a, b) -> b.getTime().compareTo(a.getTime()));
        } catch (final Exception e) {
            _log.warn("getFeedbackList", e);
        }
        logSqlRequest("getFeedbackList", list.size());
        return list;
    }

    /**
     * Returns true if there is at least one feedback entry that has not been reviewed.
     *
     * @return true if unreviewed feedback exists
     */
    public boolean hasUnreviewedFeedback() {
        try (var it = getAll(Feedback.class)) {
            while (it.hasNext()) {
                if (!it.next().isReviewed()) {
                    return true;
                }
            }
        } catch (final Exception e) {
            _log.warn("hasUnreviewedFeedback", e);
        }
        return false;
    }

    /**
     * Inserts a feedback entry.
     *
     * @param feedback
     *            the feedback
     *
     * @return true if inserted successfully
     */
    public boolean tryInsertFeedback(final Feedback feedback) {
        return tryInsert(feedback, true);
    }

    /**
     * Deletes a feedback entry by id.
     *
     * @param feedback
     *            the feedback
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public void removeFeedback(final Feedback feedback) throws DataBaseException {
        try {
            remove(feedback);
        } catch (final Exception e) {
            _log.warn("removeFeedback", e);
            throw new DataBaseException("removeFeedback", e);
        }
    }

    /**
     * Marks a feedback entry as reviewed.
     *
     * @param feedback
     *            the feedback
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public void markFeedbackReviewed(final Feedback feedback) throws DataBaseException {
        try {
            update(feedback);
        } catch (final Exception e) {
            _log.warn("markFeedbackReviewed", e);
            throw new DataBaseException("markFeedbackReviewed", e);
        }
    }

    /**
     * Deletes all feedback entries that have been marked as reviewed.
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public void removeAllReviewedFeedback() throws DataBaseException {
        try {
            executeUpdate("ECpdsBase", "removeAllReviewedFeedback", Map.of());
        } catch (final Exception e) {
            _log.warn("removeAllReviewedFeedback", e);
            throw new DataBaseException("removeAllReviewedFeedback", e);
        }
    }

    /**
     * Removes all feedback entries.
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public void removeAllFeedback() throws DataBaseException {
        try {
            executeUpdate("ECpdsBase", "removeAllFeedback", Map.of());
        } catch (final Exception e) {
            _log.warn("removeAllFeedback", e);
            throw new DataBaseException("removeAllFeedback", e);
        }
    }

    /**
     * Gets all configured system messages (warning/maintenance banners), most recently created first.
     *
     * @return the system message list
     */
    public List<SystemMessage> getSystemMessageList() {
        synchronized (systemMessageCacheLock) {
            final var now = System.nanoTime();
            if (systemMessageCache == null || now - systemMessageCacheLoaded >= RESULT_CACHE_TIMEOUT) {
                final List<SystemMessage> loaded = new ArrayList<>();
                try (var it = executeQuery("ECpdsBase", "getSystemMessages", SystemMessage.class)) {
                    while (it.hasNext()) {
                        loaded.add((SystemMessage) it.next().clone());
                    }
                    loaded.sort((a, b) -> Long.compare(b.getCreatedAt(), a.getCreatedAt()));
                } catch (final Exception e) {
                    _log.warn("getSystemMessageList", e);
                    return new ArrayList<>();
                }
                systemMessageCache = loaded;
                systemMessageCacheLoaded = now;
            }
            final List<SystemMessage> list = new ArrayList<>();
            for (final var message : systemMessageCache) {
                list.add((SystemMessage) message.clone());
            }
            return list;
        }
    }

    /**
     * Gets the system messages currently displayed (i.e. whose end time has not yet passed, including those whose start
     * time is still in the future), most recently created first.
     *
     * @return the active system message list
     */
    public List<SystemMessage> getActiveSystemMessageList() {
        final var now = System.currentTimeMillis();
        final List<SystemMessage> list = new ArrayList<>();
        for (final var message : getSystemMessageList()) {
            if (message.isActiveAt(now)) {
                list.add(message);
            }
        }
        return list;
    }

    /**
     * Inserts or updates a system message. If the message has no id (id &lt;= 0) it is inserted (a new id is
     * generated); otherwise the existing row with that id is updated.
     *
     * @param message
     *            the system message
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public void saveSystemMessage(final SystemMessage message) throws DataBaseException {
        try {
            if (message.getId() <= 0) {
                tryInsert(message, true);
            } else {
                update(message);
            }
        } catch (final Exception e) {
            _log.warn("saveSystemMessage", e);
            throw new DataBaseException("saveSystemMessage", e);
        } finally {
            synchronized (systemMessageCacheLock) {
                systemMessageCache = null;
            }
        }
    }

    /**
     * Deletes a system message by id. Does nothing if no such message exists.
     *
     * @param id
     *            the message id
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public void removeSystemMessage(final long id) throws DataBaseException {
        try {
            final var message = new SystemMessage();
            message.setId(id);
            remove(message);
        } catch (final Exception e) {
            _log.warn("removeSystemMessage", e);
            throw new DataBaseException("removeSystemMessage", e);
        } finally {
            synchronized (systemMessageCacheLock) {
                systemMessageCache = null;
            }
        }
    }

    /**
     * Marks all non-deleted DATA_TRANSFER rows as deleted and eligible for purge (both expiry thresholds satisfied).
     * Used by the test-environment reset feature to prepare all transfers for removal by purgeDataBase.
     *
     * @return the number of rows updated
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public int markAllDataTransfersForPurge() throws DataBaseException {
        try {
            return executeUpdate("ECpdsBase", "markAllDataTransfersForPurge");
        } catch (final Exception e) {
            _log.warn("markAllDataTransfersForPurge", e);
            throw new DataBaseException("markAllDataTransfersForPurge", e);
        }
    }

    /**
     * Marks all non-deleted DATA_FILE rows as deleted so the ExpiredDataFileScheduler picks them up and physically
     * removes files from data mover disks on its next cycle. Used by the test-environment reset feature.
     *
     * @return the number of rows updated
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public int markAllDataFilesForPurge() throws DataBaseException {
        try {
            return executeUpdate("ECpdsBase", "markAllDataFilesForPurge");
        } catch (final Exception e) {
            _log.warn("markAllDataFilesForPurge", e);
            throw new DataBaseException("markAllDataFilesForPurge", e);
        }
    }

    /**
     * Hard-deletes all DATA_TRANSFER, TRANSFER_HISTORY and DATA_FILE records from the database immediately, without
     * waiting for the scheduled purge cycle. Intended for full system resets where files have already been (or are
     * being) removed from the data movers. Handles FK dependencies in the correct order.
     *
     * @return the number of rows affected
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public int deleteAllDataImmediately() throws DataBaseException {
        try {
            return executeUpdate("ECpdsBase", "deleteAllDataImmediately");
        } catch (final Exception e) {
            _log.warn("deleteAllDataImmediately", e);
            throw new DataBaseException("deleteAllDataImmediately", e);
        }
    }

    /**
     * Reads a transfer's destination directly from the database, bypassing entity caches.
     *
     * @param id
     *            the data transfer id
     *
     * @return the destination name, or {@code null} if no transfer exists
     *
     * @throws DataBaseException
     *             if the database query fails
     */
    public String getDataTransferDestinationById(final long id) throws DataBaseException {
        try (var rs = executeSelect("ECpdsBase", "getDataTransferDestinationById", parameters("id", id))) {
            return rs.next() ? rs.getString("DES_NAME") : null;
        } catch (final Exception e) {
            throw new DataBaseException("getDataTransferDestinationById", e);
        }
    }

    /**
     * Reads a bounded batch of transfer destinations without entity caches. Missing transfers are omitted.
     *
     * @param ids
     *            the data transfer ids
     *
     * @return the current destinations by transfer id
     *
     * @throws DataBaseException
     *             if the batch is invalid or the database query fails
     */
    public Map<Long, String> getDataTransferDestinationsByIds(final long[] ids) throws DataBaseException {
        if (ids == null || ids.length > TRANSFER_DESTINATION_BATCH_SIZE || Arrays.stream(ids).anyMatch(id -> id < 0)) {
            throw new DataBaseException("Invalid parameter(s) for getDataTransferDestinationsByIds");
        }
        final Map<Long, String> destinations = new HashMap<>();
        if (ids.length == 0) {
            return destinations;
        }
        try (var rs = executeSelect("ECpdsBase", "getDataTransferDestinationsByIds", parameters("ids", ids))) {
            while (rs.next()) {
                destinations.put(rs.getLong("DAT_ID"), rs.getString("DES_NAME"));
            }
            return destinations;
        } catch (final Exception e) {
            throw new DataBaseException("getDataTransferDestinationsByIds", e);
        }
    }

    /**
     * Retrieves a single string value from the SYS_CONFIG table. Returns {@code null} if no row exists for the given
     * group and parameter name.
     *
     * @param group
     *            the configuration group (e.g. {@code "Master"})
     * @param name
     *            the parameter name (e.g. {@code "criticalActionPasswordHash"})
     *
     * @return the stored value, or {@code null} if not found
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public String getSysConfigValue(final String group, final String name) throws DataBaseException {
        try (var rs = executeSelect("ECpdsBase", "getSysConfigValue", parameters("group", group, "name", name))) {
            return rs.next() ? rs.getString("SCF_PARAM_VALUE") : null;
        } catch (final Exception e) {
            _log.warn("getSysConfigValue({},{})", group, name, e);
            throw new DataBaseException("getSysConfigValue", e);
        }
    }

    /**
     * Retrieves all name/value pairs stored under a given SYS_CONFIG group, ordered by parameter name.
     *
     * @param group
     *            the configuration group (e.g. {@code "ProductDescription"})
     *
     * @return an ordered map of parameter name to value (empty if no rows exist for the group)
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public Map<String, String> getSysConfigValuesByGroup(final String group) throws DataBaseException {
        final Map<String, String> result = new LinkedHashMap<>();
        try (var rs = executeSelect("ECpdsBase", "getSysConfigValuesByGroup", parameters("group", group))) {
            while (rs.next()) {
                result.put(rs.getString("SCF_PARAM_NAME"), rs.getString("SCF_PARAM_VALUE"));
            }
        } catch (final Exception e) {
            _log.warn("getSysConfigValuesByGroup({})", group, e);
            throw new DataBaseException("getSysConfigValuesByGroup", e);
        }
        return result;
    }

    /**
     * Inserts or updates (UPSERT) a value in the SYS_CONFIG table. The {@code SCF_UPDATED_AT} timestamp is set to the
     * current database time.
     *
     * @param group
     *            the configuration group
     * @param name
     *            the parameter name
     * @param value
     *            the value to store
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public void setSysConfigValue(final String group, final String name, final String value) throws DataBaseException {
        try {
            executeUpdate("ECpdsBase", "setSysConfigValue", parameters("group", group, "name", name, "value", value));
        } catch (final Exception e) {
            _log.warn("setSysConfigValue({},{})", group, name, e);
            throw new DataBaseException("setSysConfigValue", e);
        }
    }

    /**
     * Deletes a row from the SYS_CONFIG table. Does nothing if no row exists.
     *
     * @param group
     *            the configuration group
     * @param name
     *            the parameter name
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public void deleteSysConfigValue(final String group, final String name) throws DataBaseException {
        try {
            executeUpdate("ECpdsBase", "deleteSysConfigValue", parameters("group", group, "name", name));
        } catch (final Exception e) {
            _log.warn("deleteSysConfigValue({},{})", group, name, e);
            throw new DataBaseException("deleteSysConfigValue", e);
        }
    }

    /**
     * Gets the most recent delay notices.
     *
     * @param refPattern
     *            the SQL LIKE pattern of the references ("%" for all)
     * @param limit
     *            the maximum number of notices
     *
     * @return the rows (keys: ref, status, createdAt, createdBy, updatedAt, version, content), newest first
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public List<Map<String, String>> getDelayNotices(final String refPattern, final int limit)
            throws DataBaseException {
        final List<Map<String, String>> result = new ArrayList<>();
        try (var rs = executeSelect("ECpdsBase", "getDelayNotices",
                parameters("ref", refPattern, "limit", Math.max(1, limit)))) {
            while (rs.next()) {
                final Map<String, String> row = new LinkedHashMap<>();
                row.put("ref", rs.getString("DLN_REF"));
                row.put("status", rs.getString("DLN_STATUS"));
                row.put("createdAt", String.valueOf(rs.getTimestamp("DLN_CREATED_AT")));
                row.put("createdBy", rs.getString("DLN_CREATED_BY"));
                row.put("updatedAt", String.valueOf(rs.getTimestamp("DLN_UPDATED_AT")));
                row.put("version", String.valueOf(rs.getInt("DLN_VERSION")));
                row.put("content", rs.getString("DLN_CONTENT"));
                result.add(row);
            }
        } catch (final Exception e) {
            _log.warn("getDelayNotices()", e);
            throw new DataBaseException("getDelayNotices", e);
        }
        return result;
    }

    /**
     * Gets delay notices created within a date range, inclusive of both dates.
     *
     * @param fromDate
     *            the start date (yyyy-MM-dd)
     * @param toDate
     *            the end date (yyyy-MM-dd)
     *
     * @return matching rows, newest first
     *
     * @throws DataBaseException
     *             if the notices cannot be read
     */
    public List<Map<String, String>> getDelayNoticesInPeriod(final String fromDate, final String toDate)
            throws DataBaseException {
        final List<Map<String, String>> result = new ArrayList<>();
        try (var rs = executeSelect("ECpdsBase", "getDelayNoticesInPeriod",
                parameters("fromDate", fromDate, "toDate", toDate))) {
            while (rs.next()) {
                final Map<String, String> row = new LinkedHashMap<>();
                row.put("ref", rs.getString("DLN_REF"));
                row.put("status", rs.getString("DLN_STATUS"));
                row.put("createdAt", String.valueOf(rs.getTimestamp("DLN_CREATED_AT")));
                row.put("createdBy", rs.getString("DLN_CREATED_BY"));
                row.put("updatedAt", String.valueOf(rs.getTimestamp("DLN_UPDATED_AT")));
                row.put("version", String.valueOf(rs.getInt("DLN_VERSION")));
                row.put("content", rs.getString("DLN_CONTENT"));
                result.add(row);
            }
        } catch (final Exception e) {
            _log.warn("getDelayNoticesInPeriod()", e);
            throw new DataBaseException("getDelayNoticesInPeriod", e);
        }
        return result;
    }

    /**
     * Creates a delay notice with the next reference of the year (DLY-YYYY-NNNN). Allocating and inserting is
     * serialized here, so Monitors registering notices at the same time always get distinct references; the primary key
     * is the safeguard should another writer be involved, in which case the allocation is retried.
     *
     * @param year
     *            the year
     * @param status
     *            the initial status
     * @param createdBy
     *            the user
     * @param content
     *            the JSON content
     *
     * @return the new reference
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public String createDelayNotice(final int year, final String status, final String createdBy, final String content)
            throws DataBaseException {
        synchronized (DELAY_NOTICE_LOCK) {
            DataBaseException last = null;
            for (var attempt = 0; attempt < 5; attempt++) {
                var next = 1;
                try (var rs = executeSelect("ECpdsBase", "getNextDelayNoticeNumber", parameters("year", year))) {
                    if (rs.next()) {
                        next = rs.getInt("NEXT_NUMBER");
                    }
                } catch (final Exception e) {
                    _log.warn("getNextDelayNoticeNumber()", e);
                    throw new DataBaseException("getNextDelayNoticeNumber", e);
                }
                final var ref = String.format("DLY-%d-%04d", year, next);
                try {
                    executeUpdate("ECpdsBase", "insertDelayNotice",
                            parameters("ref", ref, "status", status, "createdBy", createdBy, "content", content));
                    return ref;
                } catch (final Exception e) {
                    // Most likely a duplicate reference: retry with a fresh number.
                    _log.warn("insertDelayNotice({}), attempt {}", ref, attempt + 1, e);
                    last = new DataBaseException("insertDelayNotice", e);
                }
            }
            throw last;
        }
    }

    /**
     * Updates a delay notice only if nobody else changed it since it was read (optimistic locking).
     *
     * @param ref
     *            the reference
     * @param version
     *            the version that was read
     * @param status
     *            the new status
     * @param content
     *            the new JSON content
     *
     * @return false if the notice was modified or deleted in the meantime
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public boolean updateDelayNotice(final String ref, final int version, final String status, final String content)
            throws DataBaseException {
        try {
            return executeUpdate("ECpdsBase", "updateDelayNotice",
                    parameters("ref", ref, "version", version, "status", status, "content", content)) == 1;
        } catch (final Exception e) {
            _log.warn("updateDelayNotice({})", ref, e);
            throw new DataBaseException("updateDelayNotice", e);
        }
    }

    /**
     * Deletes a delay notice.
     *
     * @param ref
     *            the reference
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public void deleteDelayNotice(final String ref) throws DataBaseException {
        try {
            executeUpdate("ECpdsBase", "deleteDelayNotice", parameters("ref", ref));
        } catch (final Exception e) {
            _log.warn("deleteDelayNotice({})", ref, e);
            throw new DataBaseException("deleteDelayNotice", e);
        }
    }

    /**
     * Gets all the storage lifecycle policies ordered by their order.
     *
     * @return the rows (keys: name, comment, active, mode, order, destinations, types, groups, pattern, window,
     *         restart, drop, dropAfter, updatedAt, updatedBy)
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public List<Map<String, String>> getStoragePolicies() throws DataBaseException {
        final List<Map<String, String>> result = new ArrayList<>();
        try (var rs = executeSelect("ECpdsBase", "getStoragePolicies", Map.of())) {
            while (rs.next()) {
                final Map<String, String> row = new LinkedHashMap<>();
                row.put("name", rs.getString("SPO_NAME"));
                row.put("comment", rs.getString("SPO_COMMENT"));
                row.put("active", String.valueOf(rs.getInt("SPO_ACTIVE")));
                row.put("mode", rs.getString("SPO_MODE"));
                row.put("order", String.valueOf(rs.getInt("SPO_ORDER")));
                row.put("destinations", rs.getString("SPO_DESTINATIONS"));
                row.put("types", rs.getString("SPO_DESTINATION_TYPES"));
                row.put("groups", rs.getString("SPO_TRANSFER_GROUPS"));
                row.put("pattern", rs.getString("SPO_FILE_PATTERN"));
                row.put("window", String.valueOf(rs.getLong("SPO_REQUEUE_WINDOW_MS")));
                row.put("restart", String.valueOf(rs.getInt("SPO_RESTART_ON_REQUEUE")));
                row.put("drop", String.valueOf(rs.getInt("SPO_DROP_REPLICAS")));
                row.put("dropAfter", String.valueOf(rs.getLong("SPO_DROP_REPLICAS_AFTER_MS")));
                row.put("minRetention", String.valueOf(rs.getLong("SPO_MIN_RETENTION_MS")));
                row.put("grace", String.valueOf(rs.getLong("SPO_GRACE_MS")));
                row.put("lazy", String.valueOf(rs.getLong("SPO_LAZY_REPLICATION_MS")));
                row.put("high", String.valueOf(rs.getInt("SPO_HIGH_WATERMARK")));
                row.put("low", String.valueOf(rs.getInt("SPO_LOW_WATERMARK")));
                row.put("updatedAt", String.valueOf(rs.getTimestamp("SPO_UPDATED_AT")));
                row.put("updatedBy", rs.getString("SPO_UPDATED_BY"));
                result.add(row);
            }
        } catch (final Exception e) {
            _log.warn("getStoragePolicies()", e);
            throw new DataBaseException("getStoragePolicies", e);
        }
        return result;
    }

    /**
     * Builds the parameters of the insert and update requests of a storage policy.
     *
     * @param policy
     *            the policy
     * @param user
     *            the user
     *
     * @return the parameters
     */
    private static Map<String, Object> storagePolicyParameters(final Map<String, String> policy, final String user) {
        return parameters("name", policy.get("name"), "comment", nullToEmpty(policy.get("comment")), "active",
                Long.parseLong(policy.get("active")), "mode", policy.get("mode"), "destinations",
                nullToEmpty(policy.get("destinations")), "types", nullToEmpty(policy.get("types")), "groups",
                nullToEmpty(policy.get("groups")), "pattern", nullToEmpty(policy.get("pattern")), "window",
                Long.parseLong(policy.get("window")), "restart", Long.parseLong(policy.get("restart")), "dropReplicas",
                Long.parseLong(policy.get("drop")), "dropDelay", Long.parseLong(policy.get("dropAfter")),
                "minimumRetention", Long.parseLong(policy.getOrDefault("minRetention", "0")), "extraGrace",
                Long.parseLong(policy.getOrDefault("grace", "0")), "lazyDelay",
                Long.parseLong(policy.getOrDefault("lazy", "0")), "highWatermark",
                Long.parseLong(policy.getOrDefault("high", "0")), "lowWatermark",
                Long.parseLong(policy.getOrDefault("low", "0")), "user", user);
    }

    private static String nullToEmpty(final String value) {
        return value == null ? "" : value;
    }

    /**
     * Inserts a storage lifecycle policy (placed last in the order).
     *
     * @param policy
     *            the policy (same keys as {@link #getStoragePolicies()})
     * @param user
     *            the user
     *
     * @throws DataBaseException
     *             the data base exception (e.g. the name already exists)
     */
    public void insertStoragePolicy(final Map<String, String> policy, final String user) throws DataBaseException {
        try {
            executeUpdate("ECpdsBase", "insertStoragePolicy", storagePolicyParameters(policy, user));
        } catch (final Exception e) {
            _log.warn("insertStoragePolicy({})", policy.get("name"), e);
            throw new DataBaseException("insertStoragePolicy", e);
        }
    }

    /**
     * Updates a storage lifecycle policy.
     *
     * @param policy
     *            the policy (same keys as {@link #getStoragePolicies()})
     * @param user
     *            the user
     *
     * @return false if the policy does not exist anymore
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public boolean updateStoragePolicy(final Map<String, String> policy, final String user) throws DataBaseException {
        try {
            return executeUpdate("ECpdsBase", "updateStoragePolicy", storagePolicyParameters(policy, user)) > 0;
        } catch (final Exception e) {
            _log.warn("updateStoragePolicy({})", policy.get("name"), e);
            throw new DataBaseException("updateStoragePolicy", e);
        }
    }

    /**
     * Deletes a storage lifecycle policy.
     *
     * @param name
     *            the name
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public void deleteStoragePolicy(final String name) throws DataBaseException {
        try {
            for (final var destination : getDestinationArray(false)) {
                final var setup = ecmwf.common.ectrans.ECtransGroups.Module.DESTINATION_SCHEDULER
                        .getECtransSetup(destination.getData());
                if (name.equals(
                        setup.getString(ecmwf.common.ectrans.ECtransOptions.DESTINATION_SCHEDULER_STORAGEPOLICY))) {
                    throw new DataBaseException("Policy is referenced by destination " + destination.getName());
                }
            }
            executeUpdate("ECpdsBase", "deleteStoragePolicy", parameters("name", name));
        } catch (final Exception e) {
            _log.warn("deleteStoragePolicy({})", name, e);
            throw new DataBaseException("deleteStoragePolicy", e);
        }
    }

    /**
     * Sets the order of the storage lifecycle policies: the n-th name gets the order (n + 1) * 10.
     *
     * @param names
     *            the policy names in the wanted order
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public void setStoragePolicyOrder(final List<String> names) throws DataBaseException {
        try {
            var order = 10;
            for (final var name : names) {
                executeUpdate("ECpdsBase", "setStoragePolicyOrder", parameters("name", name, "order", order));
                order += 10;
            }
        } catch (final Exception e) {
            _log.warn("setStoragePolicyOrder()", e);
            throw new DataBaseException("setStoragePolicyOrder", e);
        }
    }

    /**
     * Retrieves all rows from the PRODUCT_METADATA table, ordered by product then type.
     *
     * @return the list of all configured product metadata entries (empty if none)
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public List<ProductMetadata> getAllProductMetadata() throws DataBaseException {
        final List<ProductMetadata> result = new ArrayList<>();
        try (var rs = executeSelect("ECpdsBase", "getAllProductMetadata")) {
            while (rs.next()) {
                result.add(new ProductMetadata(rs.getString("PRM_PRODUCT"), rs.getString("PRM_TYPE"),
                        rs.getString("PRM_DESCRIPTION"), rs.getString("PRM_TIPS"), rs.getBoolean("PRM_GROUP_TIMES"),
                        rs.getBoolean("PRM_DELAY_NOTIFICATION")));
            }
        } catch (final Exception e) {
            _log.warn("getAllProductMetadata()", e);
            throw new DataBaseException("getAllProductMetadata", e);
        }
        return result;
    }

    /**
     * Retrieves all PRODUCT_METADATA rows for a given product (one per configured type, plus the generic entry if
     * configured), ordered by type.
     *
     * @param product
     *            the product name (e.g. {@code "GOPER"})
     *
     * @return the list of product metadata entries for the product (empty if none configured)
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public List<ProductMetadata> getProductMetadataByProduct(final String product) throws DataBaseException {
        final List<ProductMetadata> result = new ArrayList<>();
        try (var rs = executeSelect("ECpdsBase", "getProductMetadataByProduct", parameters("product", product))) {
            while (rs.next()) {
                result.add(new ProductMetadata(rs.getString("PRM_PRODUCT"), rs.getString("PRM_TYPE"),
                        rs.getString("PRM_DESCRIPTION"), rs.getString("PRM_TIPS"), rs.getBoolean("PRM_GROUP_TIMES"),
                        rs.getBoolean("PRM_DELAY_NOTIFICATION")));
            }
        } catch (final Exception e) {
            _log.warn("getProductMetadataByProduct({})", product, e);
            throw new DataBaseException("getProductMetadataByProduct", e);
        }
        return result;
    }

    /**
     * Inserts or updates (UPSERT) the description, tips, "group times" and "delay notification" flags for a (product,
     * type) pair. The {@code PRM_UPDATED_AT} timestamp is set to the current database time.
     *
     * @param product
     *            the product name
     * @param type
     *            the product type, or an empty string for the generic (all-types) entry
     * @param description
     *            the description text
     * @param tips
     *            the tips text
     * @param groupTimes
     *            whether all cycles/times of this product should be grouped into a single monitoring page (only
     *            meaningful on the generic, all-types entry)
     * @param delayNotification
     *            whether this product is listed in the Delay Notification matrix (only meaningful on the generic,
     *            all-types entry)
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public void setProductMetadata(final String product, final String type, final String description, final String tips,
            final boolean groupTimes, final boolean delayNotification) throws DataBaseException {
        try {
            executeUpdate("ECpdsBase", "setProductMetadata",
                    parameters("product", product, "type", type, "description", description, "tips", tips, "groupTimes",
                            (groupTimes ? "1" : "0"), "delayNotification", (delayNotification ? "1" : "0")));
        } catch (final Exception e) {
            _log.warn("setProductMetadata({},{})", product, type, e);
            throw new DataBaseException("setProductMetadata", e);
        }
    }

    /**
     * Deletes a row from the PRODUCT_METADATA table. Does nothing if no row exists.
     *
     * @param product
     *            the product name
     * @param type
     *            the product type, or an empty string for the generic (all-types) entry
     *
     * @throws DataBaseException
     *             the data base exception
     */
    public void deleteProductMetadata(final String product, final String type) throws DataBaseException {
        try {
            executeUpdate("ECpdsBase", "deleteProductMetadata", parameters("product", product, "type", type));
        } catch (final Exception e) {
            _log.warn("deleteProductMetadata({},{})", product, type, e);
            throw new DataBaseException("deleteProductMetadata", e);
        }
    }

    /**
     * Inserts a TransferStatistics record. Uses auto-increment for the primary key.
     *
     * @param stats
     *            the statistics record to insert
     *
     * @return true if the insert succeeded
     */
    public boolean tryInsertTransferStatistics(final TransferStatistics stats) {
        return tryInsert(stats, true);
    }

    /**
     * Gets all TransferStatistics records for the given data transfer id.
     *
     * @param dataTransferId
     *            the data transfer id
     *
     * @return list of statistics (may be empty, never null)
     */
    public List<TransferStatistics> getTransferStatisticsByDataTransferId(final long dataTransferId) {
        final List<TransferStatistics> list = new ArrayList<>();
        try (var it = ecpds.getTransferStatisticsByDataTransferId(dataTransferId, TransferStatistics.class)) {
            while (it.hasNext()) {
                list.add(it.next());
            }
        } catch (SQLException | IOException e) {
            _log.warn("getTransferStatisticsByDataTransferId", e);
        }
        logSqlRequest("getTransferStatisticsByDataTransferId", list.size());
        return list;
    }

    /**
     * Gets the delivery traces of a data transfer (the most recent first).
     *
     * @param dataTransferId
     *            the data transfer id
     *
     * @return the traces (may be empty, never null)
     */
    public List<TransferTrace> getTransferTraceByDataTransferId(final long dataTransferId) {
        final List<TransferTrace> list = new ArrayList<>();
        try (var it = ecpds.getTransferTraceByDataTransferId(dataTransferId, TransferTrace.class)) {
            while (it.hasNext()) {
                list.add(it.next());
            }
        } catch (SQLException | IOException e) {
            // Not hidden as an empty list: the Monitor then tells the user that the traces could not be loaded.
            _log.warn("getTransferTraceByDataTransferId({}) failed", dataTransferId, e);
            throw new IllegalStateException("Unable to read the delivery traces: " + e.getMessage(), e);
        }
        logSqlRequest("getTransferTraceByDataTransferId", list.size());
        return list;
    }

    record WeatherHost(String name, String target, String method, String nickname, String group, String type) {
    }

    record WeatherUpload(long time, long id, String target, long bytes) {
    }

    record WeatherTransfer(String host, long time, boolean error) {
    }

    List<WeatherHost> getWeatherSuccessfulHosts(final String protocol, final long since, final long until,
            final long limit) throws DataBaseException {
        return getWeatherHosts("getWeatherSuccessfulHosts",
                parameters("protocol", protocol, "since", since, "until", until, "limit", limit));
    }

    List<WeatherHost> getWeatherApprovedHosts(final List<String> hosts) throws DataBaseException {
        if (hosts.isEmpty())
            return List.of();
        final var unique = new ArrayList<>(new LinkedHashSet<>(hosts));
        final List<WeatherHost> result = new ArrayList<>();
        for (int offset = 0; offset < unique.size(); offset += 1000) {
            result.addAll(getWeatherHosts("getWeatherApprovedHosts",
                    parameters("hosts", unique.subList(offset, Math.min(offset + 1000, unique.size())))));
        }
        return List.copyOf(result);
    }

    List<WeatherHost> getWeatherGroupHosts(final String group, final long limit) throws DataBaseException {
        return getWeatherHosts("getWeatherGroupHosts", parameters("group", group, "limit", limit));
    }

    private List<WeatherHost> getWeatherHosts(final String name, final Map<String, Object> parameters)
            throws DataBaseException {
        final var hosts = new ArrayList<WeatherHost>();
        try (final var rows = executeSelect("ECpdsBase", name, parameters)) {
            while (rows.next()) {
                hosts.add(new WeatherHost(rows.getString("HOS_NAME"), rows.getString("HOS_HOST"),
                        rows.getString("TME_NAME"), rows.getString("HOS_NICKNAME"), rows.getString("TRG_NAME"),
                        rows.getString("HOS_TYPE")));
            }
            logSqlRequest(name, hosts.size());
            return List.copyOf(hosts);
        } catch (SQLException | IOException e) {
            _log.warn(name, e);
            throw new DataBaseException(name, e);
        }
    }

    List<WeatherUpload> getWeatherRetrievalHistory(final String host, final long since, final long until,
            final int limit) throws DataBaseException {
        final var retrievals = new ArrayList<WeatherUpload>();
        try (final var rows = executeSelect("ECpdsBase", "getWeatherRetrievalHistory",
                parameters("host", host, "since", since, "until", until, "limit", limit))) {
            while (rows.next())
                retrievals.add(new WeatherUpload(rows.getLong("DAF_GET_TIME"), rows.getLong("DAF_ID"), host,
                        rows.getLong("DAF_SIZE")));
            logSqlRequest("getWeatherRetrievalHistory", retrievals.size());
            return List.copyOf(retrievals);
        } catch (SQLException | IOException e) {
            _log.warn("getWeatherRetrievalHistory", e);
            throw new DataBaseException("getWeatherRetrievalHistory", e);
        }
    }

    List<WeatherUpload> getWeatherUploads(final long since, final long until, final long cursorTime,
            final long cursorId) throws DataBaseException {
        final var uploads = new ArrayList<WeatherUpload>();
        try (final var rows = executeSelect("ECpdsBase", "getWeatherUploads", parameters("since", since, "until", until,
                "cursorTime", Math.max(cursorTime, since), "cursorId", cursorId))) {
            while (rows.next()) {
                uploads.add(new WeatherUpload(rows.getLong("DAT_QUEUE_TIME"), rows.getLong("DAT_ID"),
                        rows.getString("HOS_HOST"), rows.getLong("DAF_SIZE")));
            }
            logSqlRequest("getWeatherUploads", uploads.size());
            return List.copyOf(uploads);
        } catch (SQLException | IOException e) {
            _log.warn("getWeatherUploads", e);
            throw new DataBaseException("getWeatherUploads", e);
        }
    }

    List<String> getWeatherDestinations(final List<String> hosts, final String cursor) throws DataBaseException {
        if (hosts.isEmpty())
            return List.of();
        final var unique = new ArrayList<>(new LinkedHashSet<>(hosts));
        final var destinations = new java.util.TreeSet<String>();
        try {
            for (int offset = 0; offset < unique.size(); offset += 1000) {
                try (final var rows = executeSelect("ECpdsBase", "getWeatherDestinations", parameters("hosts",
                        unique.subList(offset, Math.min(offset + 1000, unique.size())), "cursor", cursor))) {
                    while (rows.next()) {
                        destinations.add(rows.getString("DES_NAME"));
                    }
                }
            }
            logSqlRequest("getWeatherDestinations", destinations.size());
            return destinations.stream().limit(101).toList();
        } catch (SQLException | IOException e) {
            _log.warn("getWeatherDestinations", e);
            throw new DataBaseException("getWeatherDestinations", e);
        }
    }

    List<WeatherTransfer> getWeatherTransferHistory(final String destination, final long since, final long until,
            final int limit) throws DataBaseException {
        final var transfers = new ArrayList<WeatherTransfer>();
        try (final var rows = executeSelect("ECpdsBase", "getWeatherTransferHistory",
                parameters("destination", destination, "since", since, "until", until, "limit", limit))) {
            while (rows.next()) {
                transfers.add(new WeatherTransfer(rows.getString("HOS_NAME"), rows.getLong("TRH_TIME"),
                        rows.getBoolean("TRH_ERROR")));
            }
            logSqlRequest("getWeatherTransferHistory", transfers.size());
            return List.copyOf(transfers);
        } catch (SQLException | IOException e) {
            _log.warn("getWeatherTransferHistory", e);
            throw new DataBaseException("getWeatherTransferHistory", e);
        }
    }
}
