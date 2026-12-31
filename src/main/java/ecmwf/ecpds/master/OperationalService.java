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

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

import org.apache.logging.log4j.LogManager;

import com.fasterxml.jackson.databind.ObjectMapper;

import ecmwf.common.database.OperationalMasking;
import ecmwf.common.technical.Cnf;
import ecmwf.ecpds.api.OperationalApi;
import io.opentelemetry.api.GlobalOpenTelemetry;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.common.AttributeKey;

/** Rechecks identity and resource policy on Master before bounded observation. */
public final class OperationalService implements OperationalApi {
    public interface Backend {
        boolean active(String subject) throws Exception;

        boolean permitted(String subject, String path) throws Exception;

        /** The properties of the web user, where its access token limits are set. */
        default String properties(final String subject) throws Exception {
            return "";
        }

        DestinationStatus status(String destination, Instant observedAt) throws Exception;

        List<TransferProblem> failures(String destination, long from, long until, long beforeTime, long beforeId,
                int limit) throws Exception;

        /**
         * The destinations the subject may read: after the given name for a plain filter, or from the offset in the
         * order of the filter when it is ranked; at most {@code limit} of them.
         */
        List<DestinationEntry> destinations(String subject, DestinationFilter filter, String after, int offset,
                int limit, long now) throws Exception;

        long destinationCount(String subject, DestinationFilter filter, long now) throws Exception;

        /** The hosts that have a location, as the Monitor's host map shows them. */
        default List<ecmwf.common.database.HostMapData> hostLocations() throws Exception {
            return List.of();
        }

        /** Runs one of the fixed operational queries; see {@code ECpdsBase.getOperationalRows}. */
        List<Map<String, Object>> rows(String query, Map<String, Object> values) throws Exception;

        /** The used and total bytes of the storage volumes of the transfer groups (all, or the one given). */
        default Map<String, long[][]> volumes(final String group) throws Exception {
            return Map.of();
        }

        /** The live topology of the system, as the Monitor's System Topology page shows it. */
        default Map<String, Object> topology() throws Exception {
            return Map.of();
        }

        /**
         * The live figures of the Live Earth page, read from what the Master already keeps in memory: "traffic24h"
         * (bytes by host type), "portalSessions", "portalBytesInPerSecond", "portalBytesOutPerSecond",
         * "storageUsed", "storageCapacity", "storageMovers" and "active" (the count and the bits per second of the
         * active transfers by host type, or null while no Live Earth page keeps the sampling on).
         */
        default Map<String, Object> liveKpis() throws Exception {
            return Map.of();
        }
    }

    @FunctionalInterface
    public interface Verifier {
        Caller verify(String bearer, String correlation);
    }

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final org.apache.logging.log4j.Logger AUDIT = LogManager.getLogger("ecmwf.ecpds.operations.audit");
    /** Calls running at the same time on the whole Master, for all users and Monitors ({@code [OperationalApi]}). */
    private final Semaphore slots;
    /** How long a call may wait for a free place before it is refused. */
    private final long maxWaitNanos;
    private final Backend backend;
    private final Verifier verifier;
    private final Clock clock;
    private final ConcurrentHashMap<String, Gate> gates = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, KnownLimits> limits = new ConcurrentHashMap<>();

    /** The limits of a web user, kept for a few seconds so that a change of its properties is taken into account. */
    private record KnownLimits(WebUserApiLimits value, long until) {
    }

    /** The calls of one user that are running; they are counted here whichever Monitor they come through. */
    private static final class Gate {
        private int running;

        synchronized boolean enter(final int max, final long waitNanos) throws InterruptedException {
            final var deadline = System.nanoTime() + waitNanos;
            while (running >= max) {
                final var left = deadline - System.nanoTime();
                if (left <= 0)
                    return false;
                TimeUnit.NANOSECONDS.timedWait(this, left);
            }
            running++;
            return true;
        }

        synchronized void leave() {
            running--;
            notifyAll();
        }
    }

    public OperationalService(final Backend backend, final Verifier verifier, final Clock clock) {
        this(backend, verifier, clock, Math.clamp(Cnf.at("OperationalApi", "maxConcurrent", 32), 1, 1024),
                Math.clamp(Cnf.at("OperationalApi", "maxWaitSeconds", 3), 0, 8));
    }

    public OperationalService(final Backend backend, final Verifier verifier, final Clock clock,
            final int maxConcurrent, final int maxWaitSeconds) {
        this.backend = backend;
        this.verifier = verifier;
        this.clock = clock;
        this.slots = new Semaphore(maxConcurrent, true);
        this.maxWaitNanos = TimeUnit.SECONDS.toNanos(maxWaitSeconds);
    }

    private WebUserApiLimits limitsOf(final String subject) {
        final var now = System.nanoTime();
        final var known = limits.get(subject);
        if (known != null && now < known.until())
            return known.value();
        WebUserApiLimits value;
        try {
            value = WebUserApiLimits.of(backend.properties(subject));
        } catch (final Exception e) {
            value = WebUserApiLimits.DEFAULT;
        }
        if (limits.size() > 10_000)
            limits.clear();
        limits.put(subject, new KnownLimits(value, now + 10_000_000_000L));
        return value;
    }

    @Override
    public DestinationStatus destinationStatus(final String bearer, final String destination,
            final String correlation) {
        return execute(bearer, destination, correlation, DESTINATION_SCOPE, caller -> {
            try {
                final var result = backend.status(destination, clock.instant());
                if (result == null)
                    throw new ApiException(Error.NOT_FOUND);
                return result;
            } catch (final ApiException e) {
                throw e;
            } catch (final Exception e) {
                throw new ApiException(Error.UNAVAILABLE);
            }
        });
    }

    @Override
    public FailurePage recentFailures(final String bearer, final String destination, final Instant from,
            final Instant until, final int limit, final String cursor, final String correlation) {
        return execute(bearer, destination, correlation, FAILURE_SCOPE, caller -> {
            final var now = clock.instant();
            if (from == null || until == null || limit < 1 || limit > 100 || !from.isBefore(until)
                    || Duration.between(from, until).compareTo(Duration.ofDays(1)) > 0
                    || from.isBefore(now.minus(Duration.ofDays(7))) || until.isAfter(now.plusSeconds(30)))
                throw new ApiException(Error.INVALID_ARGUMENT);
            final var position = position(destination, from, until, cursor);
            try {
                if (backend.status(destination, now) == null)
                    throw new ApiException(Error.NOT_FOUND);
                final var rows = backend.failures(destination, from.toEpochMilli(), until.toEpochMilli(), position[0],
                        position[1], limit + 1);
                if (rows.size() > limit + 1)
                    throw new ApiException(Error.UNAVAILABLE);
                final var truncated = rows.size() > limit;
                final var page = rows.subList(0, Math.min(limit, rows.size()));
                final var last = page.isEmpty() ? null : page.getLast();
                final var next = truncated ? Base64.getUrlEncoder().withoutPadding()
                        .encodeToString((destination + "|" + from.toEpochMilli() + "|" + until.toEpochMilli() + "|"
                                + last.lastProblemAt().toEpochMilli() + "|" + last.transferId())
                                        .getBytes(StandardCharsets.UTF_8))
                        : null;
                return new FailurePage(destination, from, until, now, page, next, truncated,
                        "Latest recorded problem per retained transfer; not a complete attempt history",
                        ecmwf.common.version.Version.getFullVersion());
            } catch (final ApiException e) {
                throw e;
            } catch (final Exception e) {
                throw new ApiException(Error.UNAVAILABLE);
            }
        });
    }

    /** Most destinations in one page. */
    static final int MAX_LIST = 500;

    @Override
    public DestinationPage listDestinations(final String bearer, final DestinationFilter requested, final int limit,
            final String cursor, final String correlation) {
        return executeAll(bearer, correlation, "destination.list.read", caller -> {
            final var any = requested == null ? DestinationFilter.ANY : requested;
            if (limit < 1 || limit > MAX_LIST || !any.contains().matches("[A-Za-z0-9._-]{0,64}")
                    || !any.status().matches("[A-Za-z]{0,16}") || !any.country().matches("[A-Za-z]{0,2}")
                    || any.country().length() == 1 || any.minQueued() < 0 || any.minQueued() > 10_000_000
                    || any.stuckMinutes() < 0 || any.stuckMinutes() > 525_600)
                throw new ApiException(Error.INVALID_ARGUMENT);
            final var filter = new DestinationFilter(any.contains(), any.country().toUpperCase(Locale.ROOT),
                    any.active(), any.status().toUpperCase(Locale.ROOT), any.badTransfers(), any.minQueued(),
                    any.stuckMinutes(), any.sort());
            final var ranked = filter.ranked();
            final var position = position(cursor, ranked);
            try {
                final var now = clock.instant();
                final var rows = backend.destinations(caller.subject(), filter, ranked ? "" : position.after(),
                        position.offset(), limit + 1, now.toEpochMilli());
                if (rows.size() > limit + 1)
                    throw new ApiException(Error.UNAVAILABLE);
                final var truncated = rows.size() > limit;
                final var page = rows.subList(0, Math.min(limit, rows.size()));
                final var next = !truncated ? null
                        : Base64.getUrlEncoder().withoutPadding().encodeToString(
                                (ranked ? "#" + (position.offset() + limit) : page.getLast().destination())
                                        .getBytes(StandardCharsets.UTF_8));
                return new DestinationPage(page, backend.destinationCount(caller.subject(), filter, now.toEpochMilli()),
                        next, truncated, now, ecmwf.common.version.Version.getFullVersion());
            } catch (final ApiException e) {
                throw e;
            } catch (final Exception e) {
                throw new ApiException(Error.UNAVAILABLE);
            }
        });
    }

    private record Position(String after, int offset) {
    }

    /** A plain list continues after a destination name; a ranked one at a row number ({@code #} and the number). */
    private static Position position(final String cursor, final boolean ranked) {
        if (cursor == null || cursor.isEmpty())
            return new Position("", 0);
        try {
            if (cursor.length() > 512 || !cursor.matches("[A-Za-z0-9_-]+"))
                throw new IllegalArgumentException();
            final var text = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            if (ranked) {
                if (!text.matches("#[0-9]{1,7}"))
                    throw new IllegalArgumentException();
                return new Position("", Integer.parseInt(text.substring(1)));
            }
            if (!text.matches("[A-Za-z0-9_][A-Za-z0-9_.-]{0,127}"))
                throw new IllegalArgumentException();
            return new Position(text, 0);
        } catch (final IllegalArgumentException e) {
            throw new ApiException(Error.INVALID_ARGUMENT);
        }
    }

    /** Labels of the transfer status codes, as the Monitor shows them. */
    private static final Map<String, String> STATUS_LABELS = Map.ofEntries(Map.entry("INIT", "Arriving"),
            Map.entry("SCHE", "Preset"), Map.entry("FETC", "Fetching"), Map.entry("HOLD", "StandBy"),
            Map.entry("WAIT", "Queued"), Map.entry("EXEC", "Transferring"), Map.entry("DONE", "Done"),
            Map.entry("RETR", "ReQueued"), Map.entry("STOP", "Stopped"), Map.entry("FAIL", "Failed"),
            Map.entry("INTR", "Interrupted"));

    /** The longest period a transfer search may cover, and how far back it may start. */
    private static final Duration MAX_SEARCH_WINDOW = Duration.ofDays(7);
    private static final Duration MAX_SEARCH_AGE = Duration.ofDays(90);
    private static final int MAX_SEARCH_PAGE = 100;
    private static final int OVERVIEW_STUCK_MINUTES = 60;
    /** The longest script returned, in characters. */
    private static final int MAX_SCRIPT = 20_000;

    @Override
    public Map<String, Object> query(final String bearer, final String operation, final Map<String, Object> arguments,
            final String correlation) {
        final var args = arguments == null ? Map.<String, Object> of() : arguments;
        if (operation == null)
            throw new ApiException(Error.INVALID_ARGUMENT);
        return switch (operation) {
        case CAPABILITIES -> executeAny(bearer, correlation, "capabilities.read", this::capabilities);
        case OVERVIEW -> executeAll(bearer, correlation, "destination.overview.read", this::overview);
        case QUEUE -> execute(bearer, destination(args), correlation, DESTINATION_SCOPE, "destination.queue.read",
                caller -> queue(destination(args)));
        case TRANSFERS -> execute(bearer, destination(args), correlation, DESTINATION_SCOPE, "transfer.search.read",
                caller -> transfers(caller, destination(args), args));
        case TRANSFER -> execute(bearer, destination(args), correlation, DESTINATION_SCOPE, "transfer.read",
                caller -> transfer(caller, destination(args), args));
        case HOSTS -> execute(bearer, destination(args), correlation, FAILURE_SCOPE, "destination.hosts.read",
                caller -> hosts(destination(args)));
        case FAILURE_ANALYSIS -> execute(bearer, destination(args), correlation, FAILURE_SCOPE,
                "destination.failure-analysis.read", caller -> failureAnalysis(destination(args), args));
        case DELIVERY_TRACE -> execute(bearer, destination(args), correlation, FAILURE_SCOPE,
                "destination.delivery-trace.read", caller -> deliveryTrace(destination(args), args));
        case PROPERTIES -> execute(bearer, destination(args), correlation, DESTINATION_SCOPE,
                "destination.properties.read", caller -> destinationProperties(destination(args)));
        case HOST_PROPERTIES -> execute(bearer, destination(args), correlation, DESTINATION_SCOPE,
                "host.properties.read", caller -> hostProperties(caller, destination(args)));
        case DESTINATION_TRAFFIC -> execute(bearer, destination(args), correlation, DESTINATION_SCOPE,
                "destination.traffic.read", caller -> destinationTraffic(destination(args), args));
        case CHANGES -> execute(bearer, destination(args), correlation, DESTINATION_SCOPE, "destination.changes.read",
                caller -> changes(caller, destination(args), args));
        case ACQUISITION -> execute(bearer, destination(args), correlation, DESTINATION_SCOPE,
                "destination.acquisition.read", caller -> acquisition(caller, destination(args), args));
        case PORTAL_TRAFFIC -> executeAll(bearer, correlation, "portal.traffic.read",
                caller -> portalTraffic(caller, args));
        case DATA_USER -> executeAll(bearer, correlation, "data.user.read", caller -> dataUser(caller, args));
        case GLOBAL_TRAFFIC -> executeAll(bearer, correlation, "traffic.global.read",
                caller -> globalTraffic(caller, args));
        case DATA_USERS -> executeAll(bearer, correlation, "data.users.read", caller -> dataUsers(caller, args));
        case DATA_USER_PROPERTIES -> executeAll(bearer, correlation, "data.user.properties.read",
                caller -> dataUserProperties(caller, args));
        case WEB_USERS -> executeAll(bearer, correlation, "web.users.read", caller -> webUsers(caller, args));
        case WEB_USER -> executeAll(bearer, correlation, "web.user.read", caller -> webUser(caller, args));
        case API_CLIENTS -> executeAll(bearer, correlation, "api.clients.read", caller -> apiClients(caller, args));
        case API_CLIENT -> executeAll(bearer, correlation, "api.client.read", caller -> apiClient(caller, args));
        case WEB_USER_EVENTS -> executeAll(bearer, correlation, "web.user.events.read",
                caller -> webUserEvents(caller, args));
        case WEB_USER_EVENT_RANKING -> executeAll(bearer, correlation, "web.user.events.ranking.read",
                caller -> webUserEventRanking(caller, args));
        case DATA_EVENTS -> executeAll(bearer, correlation, "data.events.read", caller -> dataEvents(caller, args));
        case DATA_EVENT_RANKING -> executeAll(bearer, correlation, "data.events.ranking.read",
                caller -> dataEventRanking(caller, args));
        case API_EVENTS -> executeAll(bearer, correlation, "api.events.read", caller -> apiEvents(caller, args));
        case API_EVENT_RANKING -> executeAll(bearer, correlation, "api.events.ranking.read",
                caller -> apiEventRanking(caller, args));
        case PRODUCT_STEPS -> executeAll(bearer, correlation, "product.steps.read",
                caller -> productSteps(caller, args));
        case PRODUCT_SUMMARY -> executeAll(bearer, correlation, "product.summary.read",
                caller -> productSummary(caller, args));
        case TRANSFER_METHODS -> executeAll(bearer, correlation, "transfer.methods.read",
                caller -> transferMethods(caller, args));
        case TRANSFER_MODULES -> executeAll(bearer, correlation, "transfer.modules.read",
                caller -> transferModules(caller, args));
        case POLICIES -> executeAll(bearer, correlation, "policies.read", caller -> policies(caller, args));
        case CATEGORIES -> executeAll(bearer, correlation, "categories.read", caller -> categories(caller, args));
        case DATA_FILE -> executeAll(bearer, correlation, "data.file.read", caller -> dataFile(caller, args));
        case DESTINATION_METADATA -> execute(bearer, destination(args), correlation, DESTINATION_SCOPE,
                "destination.metadata.read", caller -> destinationMetadata(caller, destination(args)));
        case TOPOLOGY -> executeAll(bearer, correlation, "topology.read", caller -> topology(caller));
        case LIVE_KPIS -> executeAll(bearer, correlation, "live.kpis.read", caller -> liveKpis(caller));
        case MOVERS -> executeAll(bearer, correlation, "movers.read", caller -> movers(caller, args));
        case HOST_LIST -> executeAll(bearer, correlation, "hosts.read", caller -> hostList(caller, args));
        case HOST_SETTINGS -> executeAll(bearer, correlation, "host.settings.read", caller -> hostSettings(caller, args));
        case HOST_DESTINATIONS -> executeAll(bearer, correlation, "host.destinations.read",
                caller -> hostDestinations(caller, args));
        case OPTION_HELP -> executeAny(bearer, correlation, "option.help.read", caller -> optionHelp(args));
        case TRANSFER_GROUPS -> executeAll(bearer, correlation, "transfer.groups.read",
                caller -> transferGroups(caller, args));
        default -> throw new ApiException(Error.INVALID_ARGUMENT);
        };
    }

    private static String destination(final Map<String, Object> args) {
        return args.get("destination") instanceof String text ? text : null;
    }

    private Map<String, Object> observed(final Map<String, Object> body) {
        body.put("observedAt", clock.instant().toString());
        body.put("build", ecmwf.common.version.Version.getFullVersion());
        return body;
    }

    private <T> T unavailable(final Callable<T> work) {
        try {
            return work.call();
        } catch (final ApiException e) {
            throw e;
        } catch (final Exception e) {
            throw new ApiException(Error.UNAVAILABLE);
        }
    }

    private static long number(final Map<String, Object> row, final String column) {
        return row.get(column) instanceof Number value ? value.longValue() : 0;
    }

    private static String instant(final Map<String, Object> row, final String column) {
        return row.get(column) instanceof Number value && value.longValue() > 0
                ? Instant.ofEpochMilli(value.longValue()).toString() : null;
    }

    /** Text that came from a remote system or an operator: printable, one line, short. */
    static String text(final Object value, final int max) {
        if (!(value instanceof String raw))
            return null;
        final var clean = raw.replaceAll("[\\p{Cntrl}\\s]+", " ").trim();
        if (clean.isEmpty())
            return null;
        return clean.length() > max ? clean.substring(0, max - 1) + "…" : clean;
    }

    /** Whether the caller may also read what went wrong: comments and hosts. */
    private boolean mayReadProblems(final Caller caller, final String destination) {
        try {
            return caller.scopes().contains(FAILURE_SCOPE)
                    && backend.permitted(caller.subject(), "/do/monitoring/unsuccessful/" + destination);
        } catch (final Exception e) {
            throw new ApiException(Error.UNAVAILABLE);
        }
    }

    private void requireDestination(final String destination) {
        try {
            if (backend.status(destination, clock.instant()) == null)
                throw new ApiException(Error.NOT_FOUND);
        } catch (final ApiException e) {
            throw e;
        } catch (final Exception e) {
            throw new ApiException(Error.UNAVAILABLE);
        }
    }

    private Map<String, Object> overview(final Caller caller) {
        return unavailable(() -> {
            final var subject = caller.subject();
            final var now = clock.instant();
            final var rows = backend.rows("getOperationalOverview",
                    Map.of("subject", subject, "stuck", OVERVIEW_STUCK_MINUTES * 60_000L, "now", now.toEpochMilli()));
            long total = 0, active = 0, bad = 0, withQueue = 0, stuck = 0, queued = 0, transferring = 0, standby = 0;
            final var byStatus = new ArrayList<Map<String, Object>>();
            for (final var row : rows) {
                total += number(row, "TOTAL");
                active += number(row, "ACTIVE");
                bad += number(row, "WITH_BAD");
                withQueue += number(row, "WITH_QUEUE");
                stuck += number(row, "STUCK");
                queued += number(row, "QUEUED");
                transferring += number(row, "TRANSFERRING");
                standby += number(row, "STANDBY");
                byStatus.add(
                        Map.of("status", String.valueOf(row.get("STA_CODE")), "destinations", number(row, "TOTAL")));
            }
            final var body = new LinkedHashMap<String, Object>();
            body.put("destinations", total);
            body.put("enabled", active);
            body.put("disabled", total - active);
            body.put("withBadTransfers", bad);
            body.put("withQueuedTransfers", withQueue);
            body.put("stuck", stuck);
            body.put("stuckMeans",
                    "oldest due queued transfer waiting for at least " + OVERVIEW_STUCK_MINUTES + " minutes");
            body.put("queuedTransfers", queued);
            body.put("runningTransfers", transferring);
            body.put("standbyTransfers", standby);
            body.put("bySchedulerStatus", byStatus);
            return observed(body);
        });
    }

    /** Text of an operator or a remote system that may span lines (a remote directory): printable and bounded. */
    static String block(final Object value, final int max) {
        if (!(value instanceof String raw))
            return null;
        final var clean = raw.replaceAll("[\\p{Cntrl}&&[^\\n]]", " ").replaceAll("[ \\t]+", " ").trim();
        if (clean.isEmpty())
            return null;
        return clean.length() > max ? clean.substring(0, max - 1) + "…" : clean;
    }

    /** A script: kept as written (indentation and lines), without control characters, bounded. */
    static String source(final Object value, final int max) {
        if (!(value instanceof String raw))
            return null;
        final var clean = raw.replace("\r", "").replaceAll("[\\p{Cntrl}&&[^\\n\\t]]", " ").stripTrailing();
        if (clean.isBlank())
            return null;
        return clean.length() > max ? clean.substring(0, max) + "\n… [truncated]" : clean;
    }

    /** A map that accepts null values (a database column may be unset). */
    private static Map<String, Object> fields(final Object... keysAndValues) {
        final var map = new LinkedHashMap<String, Object>();
        for (var i = 0; i < keysAndValues.length; i += 2)
            map.put((String) keysAndValues[i], keysAndValues[i + 1]);
        return map;
    }

    private static Object flag(final Map<String, Object> row, final String column) {
        return row.get(column) == null ? null : number(row, column) != 0;
    }

    /** A duration stored in milliseconds, in seconds. */
    private static Object seconds(final Map<String, Object> row, final String column) {
        return row.get(column) == null ? null : number(row, column) / 1000.0;
    }

    private static Object count(final Map<String, Object> row, final String column) {
        return row.get(column) == null ? null : number(row, column);
    }

    private Map<String, Object> destinationProperties(final String destination) {
        return unavailable(() -> {
            final var rows = backend.rows("getOperationalDestinationProperties", Map.of("destination", destination));
            if (rows.isEmpty())
                throw new ApiException(Error.NOT_FOUND);
            final var row = rows.getFirst();
            final var body = new LinkedHashMap<String, Object>();
            body.put("destination", destination);
            body.put("dataUser", text(row.get("ECU_NAME"), 64));
            body.put("country", text(row.get("COU_ISO"), 2));
            body.put("enabled", flag(row, "DES_ACTIVE"));
            body.put("schedulerStatus", text(row.get("STA_CODE"), 8));
            body.put("userStatus", text(row.get("DES_USER_STATUS"), 32));
            body.put("comment", block(row.get("DES_COMMENT"), 1000));
            body.put("type", count(row, "DES_TYPE"));
            final var scheduling = new LinkedHashMap<String, Object>();
            for (final var field : new String[][] { { "onHostFailure", "DES_ON_HOST_FAILURE" },
                    { "ifTargetExists", "DES_IF_TARGET_EXIST" }, { "maxConnections", "DES_MAX_CONNECTIONS" },
                    { "retryCount", "DES_RETRY_COUNT" }, { "retryFrequency", "DES_RETRY_FREQUENCY" },
                    { "maxStart", "DES_MAX_START" }, { "startFrequency", "DES_START_FREQUENCY" },
                    { "keepInSpool", "DES_KEEP_IN_SPOOL" }, { "resetFrequency", "DES_RESET_FREQUENCY" },
                    { "maxRequeue", "DES_MAX_REQUEUE" }, { "maxPending", "DES_MAX_PENDING" },
                    { "transferRate", "DES_TRANSFER_RATE" }, { "maxInactivity", "DES_MAX_INACTIVITY" },
                    { "maxFileSize", "DES_MAX_FILE_SIZE" } })
                scheduling.put(field[0], count(row, field[1]));
            for (final var field : new String[][] { { "stopIfDirty", "DES_STOP_IF_DIRTY" },
                    { "forceProxy", "DES_FORCE_PROXY" }, { "monitored", "DES_MONITOR" }, { "backup", "DES_BACKUP" },
                    { "groupByDate", "DES_GROUPBY_DATE" }, { "acquisition", "DES_ACQUISITION" } })
                scheduling.put(field[0], flag(row, field[1]));
            scheduling.put("dateFormat", text(row.get("DES_DATE_FORMAT"), 32));
            scheduling.put("filter", text(row.get("DES_FILTER_NAME"), 16));
            scheduling.put("transferGroup", text(row.get("TRG_NAME"), 32));
            scheduling.put("sourceHostId", count(row, "HOS_NAME_FOR_SOURCE"));
            scheduling.put("meaning", "Codes as stored; see docs/monitor-ui/destinations.md for onHostFailure and "
                    + "ifTargetExists, and the destination Parameters page for the units of the frequencies.");
            body.put("settings", scheduling);
            body.put("notifications",
                    fields("onUpdate", flag(row, "DES_MAIL_ON_UPDATE"), "onStart", flag(row, "DES_MAIL_ON_START"),
                            "onEnd", flag(row, "DES_MAIL_ON_END"), "onError", flag(row, "DES_MAIL_ON_ERROR")));
            body.put("lastUpdate", instant(row, "DES_UPDATE"));
            body.put("options", row.get("DES_OPTIONS"));
            body.put("optionsNote",
                    "Values shown as ******** are hidden (secured options and anything that looks like a "
                            + "credential).");
            body.put("script", source(row.get("DES_SCRIPT"), MAX_SCRIPT));
            return observed(body);
        });
    }

    private Map<String, Object> hostProperties(final Caller caller, final String destination) {
        requireDestination(destination);
        return unavailable(() -> {
            final var items = new ArrayList<Map<String, Object>>();
            final var rows = backend.rows("getOperationalHostProperties", Map.of("destination", destination));
            for (final var row : rows.subList(0, Math.min(50, rows.size()))) {
                final var id = number(row, "HOST_ID");
                final var host = new LinkedHashMap<String, Object>();
                host.put("role", row.get("HOST_ROLE"));
                host.put("priority", count(row, "PRIORITY"));
                host.put("hostId", id);
                host.put("name", text(row.get("HOS_NICKNAME"), 64));
                host.put("type", text(row.get("HOS_TYPE"), 32));
                host.put("enabled", flag(row, "HOS_ACTIVE"));
                // The Monitor shows a host's properties only to those allowed to open it: so does this.
                final var readable = backend.permitted(caller.subject(), "/do/transfer/host/" + id);
                host.put("propertiesReadable", readable);
                if (readable)
                    addHostProperties(host, row);
                items.add(host);
            }
            final var body = new LinkedHashMap<String, Object>();
            body.put("destination", destination);
            body.put("hosts", items);
            body.put("note", "role is delivery (hosts the destination sends to, in priority order) or source (where "
                    + "acquisition fetches from). Passwords are never shown; option values shown as ******** are hidden "
                    + "(secured options and anything that looks like a credential) script is the host's script as stored. "
                    + "A host with propertiesReadable=false is one the user may not open in the Monitor.");
            return observed(body);
        });
    }

    /** What a host's properties page shows, for a caller who may open the host. Never the password. */
    private static void addHostProperties(final Map<String, Object> host, final Map<String, Object> row) {
        host.put("address", text(row.get("HOS_HOST"), 255));
        host.put("login", text(row.get("HOS_LOGIN"), 128));
        host.put("directory", block(row.get("HOS_DIR"), 2000));
        host.put("maxConnections", count(row, "HOS_MAX_CONNECTIONS"));
        host.put("retryCount", count(row, "HOS_RETRY_COUNT"));
        host.put("retryFrequency", count(row, "HOS_RETRY_FREQUENCY"));
        host.put("connectionCheck",
                fields("enabled", flag(row, "HOS_CHECK"), "frequency", count(row, "HOS_CHECK_FREQUENCY"), "fileName",
                        text(row.get("HOS_CHECK_FILENAME"), 255) == null ? "" : text(row.get("HOS_CHECK_FILENAME"), 255)));
        host.put("notifications", fields("onceOnly", flag(row, "HOS_NOTIFY_ONCE"), "onError",
                flag(row, "HOS_MAIL_ON_ERROR"), "onSuccess", flag(row, "HOS_MAIL_ON_SUCCESS")));
        host.put("acquisitionFrequencySeconds", seconds(row, "HOS_ACQUISITION_FREQUENCY"));
        host.put("filter", text(row.get("HOS_FILTER_NAME"), 16));
        host.put("transferGroup", text(row.get("TRG_NAME"), 32));
        host.put("network", text(row.get("HOS_NETWORK_NAME"), 128));
        host.put("comment", block(row.get("HOS_COMMENT"), 1000));
        host.put("options", row.get("HOS_OPTIONS"));
        host.put("script", source(row.get("HOS_SCRIPT"), MAX_SCRIPT));
    }

    /** The destinations of one host that a user may read, kept a short while: each one costs a permission check. */
    private record HostDestinationsKey(String subject, long host) {
    }

    private final Map<HostDestinationsKey, HostListKept> hostDestinationLists = new LinkedHashMap<>();

    /** The most destinations of one host returned in one answer. */
    static final int HOST_DESTINATIONS_MAX = 200;

    /**
     * The destinations that use one host (as a delivery host, with its priority, or as the acquisition source), only
     * those the caller may read (/do/transfer/destination/&lt;name&gt;), and only for a host the caller may open
     * (/do/transfer/host/&lt;id&gt;). It never tells how many destinations were left out.
     */
    private Map<String, Object> hostDestinations(final Caller caller, final Map<String, Object> args) {
        if (!(args.get("host") instanceof Number number) || number.doubleValue() != number.longValue()
                || number.longValue() < 1 || number.longValue() > 999_999_999_999_999L)
            throw new ApiException(Error.INVALID_ARGUMENT);
        final var id = number.longValue();
        requirePath(caller, "/do/transfer/host/" + id);
        return unavailable(() -> {
            final var key = new HostDestinationsKey(caller.subject(), id);
            final var now = clock.millis();
            List<Map<String, Object>> open = null;
            synchronized (hostDestinationLists) {
                final var known = hostDestinationLists.get(key);
                if (known != null && now - known.at() < HOST_LIST_KEPT_MILLIS)
                    open = known.rows();
            }
            if (open == null) {
                final var kept = new ArrayList<Map<String, Object>>();
                for (final var row : backend.rows("getOperationalHostDestinations", Map.of("host", String.valueOf(id)))) {
                    if (backend.permitted(caller.subject(), "/do/transfer/destination/" + text(row.get("DES_NAME"), 64)))
                        kept.add(row);
                }
                open = List.copyOf(kept);
                synchronized (hostDestinationLists) {
                    hostDestinationLists.values().removeIf(old -> now - old.at() >= HOST_LIST_KEPT_MILLIS);
                    while (hostDestinationLists.size() >= HOST_LISTS_KEPT)
                        hostDestinationLists.remove(hostDestinationLists.keySet().iterator().next());
                    hostDestinationLists.put(key, new HostListKept(now, open));
                }
            }
            final var items = new ArrayList<Map<String, Object>>();
            for (final var row : open.subList(0, Math.min(HOST_DESTINATIONS_MAX, open.size()))) {
                final var item = new LinkedHashMap<String, Object>();
                item.put("destination", text(row.get("DES_NAME"), 64));
                item.put("role", text(row.get("DEST_ROLE"), 16));
                item.put("priority", row.get("PRIORITY") == null ? null : number(row, "PRIORITY"));
                item.put("enabled", flag(row, "DES_ACTIVE"));
                item.put("schedulerStatus", text(row.get("STA_CODE"), 16));
                item.put("userStatus", text(row.get("DES_USER_STATUS"), 64));
                items.add(item);
            }
            final var body = new LinkedHashMap<String, Object>();
            body.put("hostId", id);
            body.put("destinations", items);
            body.put("returned", items.size());
            body.put("truncated", open.size() > HOST_DESTINATIONS_MAX);
            body.put("note", "The destinations that use this host, as a delivery host (with its priority) or as the "
                    + "acquisition source, that the user may read. Others are not shown or counted.");
            return observed(body);
        });
    }

    private static final java.util.regex.Pattern OPTION_NAME = java.util.regex.Pattern
            .compile("[A-Za-z][A-Za-z0-9._-]{0,99}");

    /**
     * The help text of one option, as the Monitor's editors show it. It is documentation, the same for everyone: it
     * needs a valid token and nothing else, and it says nothing about any destination or host.
     */
    private Map<String, Object> optionHelp(final Map<String, Object> args) {
        if (!(args.get("option") instanceof String name) || !OPTION_NAME.matcher(name).matches())
            throw new ApiException(Error.INVALID_ARGUMENT);
        final var tips = ecmwf.common.ectrans.ECtransOption.tipsOf(name);
        if (tips == null)
            throw new ApiException(Error.NOT_FOUND);
        final var body = new LinkedHashMap<String, Object>();
        body.put("option", name);
        body.put("help", block(tips, 4000));
        final var dot = name.indexOf('.');
        body.put("group", dot > 0 ? name.substring(0, dot) : null);
        body.put("groupNote", block(ecmwf.common.ectrans.ECtransOption.groupCommentOf(dot > 0 ? name.substring(0, dot) : null), 600));
        return observed(body);
    }

    /**
     * One host by its identifier, with the same properties as {@code hostProperties} gives for the hosts of a
     * destination: only for a caller who may open the host in the Monitor ({@code /do/transfer/host/<id>}). A host
     * the caller may not open is refused as FORBIDDEN, and an unknown one is NOT_FOUND.
     */
    private Map<String, Object> hostSettings(final Caller caller, final Map<String, Object> args) {
        if (!(args.get("host") instanceof Number number) || number.doubleValue() != number.longValue()
                || number.longValue() < 1 || number.longValue() > 999_999_999_999_999L)
            throw new ApiException(Error.INVALID_ARGUMENT);
        final var id = number.longValue();
        requirePath(caller, "/do/transfer/host/" + id);
        return unavailable(() -> {
            final var found = backend.rows("getOperationalHostSettings", Map.of("host", String.valueOf(id)));
            if (found.isEmpty())
                throw new ApiException(Error.NOT_FOUND);
            final var row = found.getFirst();
            final var host = new LinkedHashMap<String, Object>();
            host.put("hostId", id);
            host.put("name", text(row.get("HOS_NICKNAME"), 64));
            host.put("type", text(row.get("HOS_TYPE"), 32));
            host.put("enabled", flag(row, "HOS_ACTIVE"));
            host.put("propertiesReadable", true);
            addHostProperties(host, row);
            host.put("transferMethod", text(row.get("TME_NAME"), 128));
            host.put("destinations", count(row, "DESTINATIONS"));
            host.put("note", "The settings of one host as the Monitor's host page shows them, for a user who may open "
                    + "the host. Passwords are never shown; option values shown as ******** are hidden (secured "
                    + "options and anything that looks like a credential). destinations is the number of destinations "
                    + "the host is allocated to; ecpds_get_host_properties shows the hosts of one destination.");
            return observed(host);
        });
    }

    // ---- traffic, change log, acquisition, data users

    /** A whole number argument, or its default when absent. */
    private static int number(final Map<String, Object> args, final String key, final int fallback, final int min,
            final int max) {
        final var value = args.get(key);
        if (value == null)
            return fallback;
        if (!(value instanceof Number number) || number.doubleValue() != number.intValue() || number.intValue() < min
                || number.intValue() > max)
            throw new ApiException(Error.INVALID_ARGUMENT);
        return number.intValue();
    }

    // The Monitor pages whose permission each family of operations needs (also used by the capabilities).
    private static final String PAGE_DATA_USERS = "/do/user/incoming";
    private static final String PAGE_WEB_USERS = "/do/user/user";
    private static final String PAGE_API_CLIENTS = "/do/user/api";
    private static final String PAGE_WEB_EVENTS = "/do/user/event";
    private static final String PAGE_DATA_EVENTS = "/do/user/history";
    private static final String PAGE_API_EVENTS = "/do/user/api/events";
    private static final String PAGE_TOPOLOGY = "/do/monitoring/topology";
    private static final String PAGE_LIVE_KPIS = "/do/monitoring/globe";
    private static final String PAGE_MOVERS = "/do/datafile/transferserver";
    private static final String PAGE_TRANSFER_GROUPS = "/do/datafile/transfergroup";
    private static final String PAGE_TRANSFER_METHODS = "/do/transfer/method";
    private static final String PAGE_TRANSFER_MODULES = "/do/transfer/module";
    private static final String PAGE_POLICIES = "/do/user/policy";
    private static final String PAGE_CATEGORIES = "/do/user/category";
    private static final String PAGE_PRODUCTS = "/do/monitoring/summary";
    private static final String PAGE_DATA_FILES = "/do/datafile/datafile/";
    private static final String PAGE_DISK_USAGE = "/do/datafile/diskusage";
    private static final String PAGE_DATA_RATES = "/do/datafile/datarates";
    private static final String PAGE_PORTAL_TRAFFIC = "/do/datafile/portaltraffic";

    /**
     * The operations that are about everything the user may read, each with the Monitor page whose permission it
     * needs. The calls themselves use the same constants, so what is reported here is what they will accept.
     */
    private static final Map<String, String> PAGE_FEATURES = orderedMap("dataUsers", PAGE_DATA_USERS, "webUsers",
            PAGE_WEB_USERS, "apiClients", PAGE_API_CLIENTS, "webUserEvents", PAGE_WEB_EVENTS, "dataEvents",
            PAGE_DATA_EVENTS, "apiEvents", PAGE_API_EVENTS, "products", PAGE_PRODUCTS, "dataMovers", PAGE_MOVERS,
            "transferGroups", PAGE_TRANSFER_GROUPS, "topology", PAGE_TOPOLOGY, "liveKpis", PAGE_LIVE_KPIS, "transferMethods",
            PAGE_TRANSFER_METHODS, "transferModules", PAGE_TRANSFER_MODULES, "policies", PAGE_POLICIES, "categories",
            PAGE_CATEGORIES, "dataFile", PAGE_DATA_FILES + "0");

    private static Map<String, String> orderedMap(final String... keysAndValues) {
        final var map = new LinkedHashMap<String, String>();
        for (int i = 0; i < keysAndValues.length; i += 2)
            map.put(keysAndValues[i], keysAndValues[i + 1]);
        return java.util.Collections.unmodifiableMap(map);
    }

    /**
     * What the caller may use, for an application that wants to show only what will work. It grants nothing: every
     * call checks its own permission again. A feature is {@code true} only if a call for it can succeed now.
     */
    private Map<String, Object> capabilities(final Caller caller) {
        final var everything = caller.destinations().contains("*");
        final var features = new LinkedHashMap<String, Object>();
        // Per destination: the list only shows the destinations the user may open.
        features.put("overview", everything);
        features.put("destinations", everything);
        // The list shows only the hosts the user may open, as the host pages do.
        features.put("hosts", everything);
        features.put("failures", caller.scopes().contains(FAILURE_SCOPE));
        features.put("traffic", everything
                && (permitted(caller, PAGE_DATA_RATES) || permitted(caller, PAGE_PORTAL_TRAFFIC)));
        for (final var entry : PAGE_FEATURES.entrySet())
            features.put(entry.getKey(), everything && permitted(caller, entry.getValue()));
        final var body = new LinkedHashMap<String, Object>();
        body.put("user", caller.subject());
        body.put("token", fields("expiresAt", caller.expiresAt().toString(), "allDestinations", everything));
        body.put("features", features);
        body.put("limits", fields("maxConcurrent", limitsOf(caller.subject()).maxConcurrent()));
        body.put("actions", fields("available", false));
        body.put("note", "A feature is true only if a call for it can succeed now. Operations on one destination "
                + "(status, queue, transfers) are checked for each destination: the list shows only those the user "
                + "may open. Nothing here grants access.");
        return observed(body);
    }

    /** The Monitor page the user must be allowed to open, as for the pages themselves: nothing more is shown. */
    private void requirePath(final Caller caller, final String path) {
        try {
            if (!backend.permitted(caller.subject(), path))
                throw new ApiException(Error.FORBIDDEN);
        } catch (final ApiException e) {
            throw e;
        } catch (final Exception e) {
            throw new ApiException(Error.UNAVAILABLE);
        }
    }

    /** A word to look for, at most 64 characters, or empty. */
    private static String search(final Map<String, Object> args, final String key) {
        final var value = args.get(key);
        if (value == null)
            return "";
        if (!(value instanceof String text) || !text.matches("[\\p{L}\\p{N} _.@+=:/-]{0,64}"))
            throw new ApiException(Error.INVALID_ARGUMENT);
        return text.strip();
    }

    private static String code(final Map<String, Object> args, final String key, final String pattern) {
        final var value = args.get(key);
        if (value == null)
            return "";
        if (!(value instanceof String text) || !text.matches(pattern))
            throw new ApiException(Error.INVALID_ARGUMENT);
        return text;
    }

    /** 1 or 0 for a given enabled flag, -1 for any. */
    private static int enabled(final Map<String, Object> args) {
        return triState(args, "enabled");
    }

    /** 1 or 0 for a true or false argument, -1 when it is not given. */
    private static int triState(final Map<String, Object> args, final String key) {
        final var value = args.get(key);
        if (value == null)
            return -1;
        if (!(value instanceof Boolean flag))
            throw new ApiException(Error.INVALID_ARGUMENT);
        return flag ? 1 : 0;
    }

    private static String identifier(final Map<String, Object> args, final String key) {
        if (!(args.get(key) instanceof String value) || !value.matches("[A-Za-z0-9_][A-Za-z0-9_.@+=-]{0,127}"))
            throw new ApiException(Error.INVALID_ARGUMENT);
        return value;
    }

    /**
     * One page of a list. The query is asked for one row more than the page to tell whether there is a next page, and
     * the values are the filters, the offset and that limit.
     */
    private Map<String, Object> page(final Map<String, Object> args, final String query,
            final Map<String, Object> filters,
            final java.util.function.Function<Map<String, Object>, Map<String, Object>> item) {
        final var limit = number(args, "limit", 50, 1, 100);
        final var offset = number(args, "offset", 0, 0, 100_000);
        final var values = new HashMap<>(filters);
        values.put("offset", offset);
        values.put("limit", limit + 1);
        return unavailable(() -> {
            final var rows = backend.rows(query, values);
            final var items = new ArrayList<Map<String, Object>>();
            for (final var row : rows.subList(0, Math.min(limit, rows.size())))
                items.add(item.apply(row));
            return observed(fields("items", items, "offset", offset, "limit", limit, "hasMore", rows.size() > limit));
        });
    }

    private Map<String, Object> dataUsers(final Caller caller, final Map<String, Object> args) {
        requirePath(caller, PAGE_DATA_USERS);
        final var filters = new HashMap<String, Object>();
        filters.put("search", search(args, "search"));
        filters.put("country", code(args, "country", "[A-Za-z]{2}"));
        filters.put("destination", code(args, "destination", "[A-Za-z0-9_][A-Za-z0-9._-]{0,127}"));
        filters.put("enabled", enabled(args));
        return page(args, "getOperationalDataUsers", filters,
                row -> fields("user", text(row.get("INU_ID"), 128), "enabled", flag(row, "INU_ACTIVE"), "comment",
                        block(row.get("INU_COMMENT"), 200), "country", text(row.get("COU_ISO"), 2), "portalService",
                        text(row.get("INU_PORTAL_SERVICE"), 16), "lastLoginAt", instant(row, "INU_LAST_LOGIN"),
                        "destinations", count(row, "DESTINATIONS")));
    }

    private Map<String, Object> dataUserProperties(final Caller caller, final Map<String, Object> args) {
        final var user = identifier(args, "user");
        requirePath(caller, "/do/user/incoming/" + user);
        return unavailable(() -> {
            final var found = backend.rows("getOperationalDataUserProperties", Map.of("user", user));
            if (found.isEmpty())
                throw new ApiException(Error.NOT_FOUND);
            final var row = found.getFirst();
            final var body = new LinkedHashMap<String, Object>();
            body.put("user", user);
            body.put("enabled", flag(row, "INU_ACTIVE"));
            body.put("portalService", text(row.get("INU_PORTAL_SERVICE"), 16));
            body.put("country", text(row.get("COU_ISO"), 2));
            body.put("synchronized", flag(row, "INU_SYNCHRONIZED"));
            body.put("authorizedKeyLines", count(row, "SSH_KEY_LINES"));
            body.put("options", row.get("INU_OPTIONS"));
            body.put("note",
                    "The options are the properties of the data user as the Monitor shows them. Option "
                            + "values shown as ******** are hidden (secured options and anything that looks like a "
                            + "credential). Passwords, secrets and the SSH keys themselves are never shown; "
                            + "authorizedKeyLines is the number of lines of the authorized keys.");
            return observed(body);
        });
    }

    private Map<String, Object> webUsers(final Caller caller, final Map<String, Object> args) {
        requirePath(caller, PAGE_WEB_USERS);
        final var filters = new HashMap<String, Object>();
        filters.put("search", search(args, "search"));
        filters.put("category", search(args, "category"));
        filters.put("enabled", enabled(args));
        return page(args, "getOperationalWebUsers", filters, row -> {
            final var categories = row.get("CATEGORIES") instanceof String list && !list.isEmpty()
                    ? List.of(list.split(",")) : List.<String> of();
            return fields("user", text(row.get("WEU_ID"), 32), "name", text(row.get("WEU_NAME"), 255), "enabled",
                    flag(row, "WEU_ACTIVE"), "lastLoginAt", instant(row, "WEU_LAST_LOGIN"), "categories", categories);
        });
    }

    private Map<String, Object> webUser(final Caller caller, final Map<String, Object> args) {
        final var user = identifier(args, "user");
        requirePath(caller, "/do/user/user/" + user);
        return unavailable(() -> {
            final var found = backend.rows("getOperationalWebUser", Map.of("user", user));
            if (found.isEmpty())
                throw new ApiException(Error.NOT_FOUND);
            final var row = found.getFirst();
            final var body = new LinkedHashMap<String, Object>();
            body.put("user", user);
            body.put("name", text(row.get("WEU_NAME"), 255));
            body.put("enabled", flag(row, "WEU_ACTIVE"));
            body.put("lastLoginAt", instant(row, "WEU_LAST_LOGIN"));
            final var categories = new ArrayList<Map<String, Object>>();
            final var rows = backend.rows("getOperationalWebUserCategories", Map.of("user", user));
            for (final var category : rows.subList(0, Math.min(100, rows.size())))
                categories.add(fields("name", text(category.get("CAT_NAME"), 255), "description",
                        block(category.get("CAT_DESCRIPTION"), 300), "enabled", flag(category, "CAT_ACTIVE"),
                        "resources", count(category, "RESOURCES")));
            body.put("categories", categories);
            body.put("categoriesTruncated", rows.size() > 100);
            final var resources = new ArrayList<String>();
            final var paths = backend.rows("getOperationalWebUserResources", Map.of("user", user));
            for (final var path : paths.subList(0, Math.min(300, paths.size())))
                resources.add(text(path.get("URL_NAME"), 255));
            body.put("resources", resources);
            body.put("resourcesTruncated", paths.size() > 300);
            body.put("options", row.get("WEU_OPTIONS"));
            body.put("note", "resources are the Monitor pages (paths) that the enabled categories give access to; a "
                    + "path ending with / covers everything below it. The options are the properties of the web "
                    + "user (limits of its access tokens, for example monitor.apiMaxConcurrent); values shown as "
                    + "******** are hidden. Passwords are never shown.");
            return observed(body);
        });
    }

    private Map<String, Object> apiClients(final Caller caller, final Map<String, Object> args) {
        requirePath(caller, PAGE_API_CLIENTS);
        final var filters = new HashMap<String, Object>();
        filters.put("search", search(args, "search"));
        filters.put("enabled", enabled(args));
        return page(args, "getOperationalApiClients", filters,
                row -> fields("client", text(row.get("APU_ID"), 64), "enabled", flag(row, "APU_ACTIVE"), "comment",
                        block(row.get("APU_COMMENT"), 200), "country", text(row.get("COU_ISO"), 2), "createdAt",
                        instant(row, "APU_CREATED"), "lastUsedAt", instant(row, "APU_LAST_USED"), "permissions",
                        count(row, "PERMISSIONS")));
    }

    private Map<String, Object> apiClient(final Caller caller, final Map<String, Object> args) {
        final var client = identifier(args, "client");
        requirePath(caller, "/do/user/api/" + client);
        return unavailable(() -> {
            final var found = backend.rows("getOperationalApiClient", Map.of("client", client));
            if (found.isEmpty())
                throw new ApiException(Error.NOT_FOUND);
            final var row = found.getFirst();
            final var body = new LinkedHashMap<String, Object>();
            body.put("client", client);
            body.put("enabled", flag(row, "APU_ACTIVE"));
            body.put("comment", block(row.get("APU_COMMENT"), 500));
            body.put("country", text(row.get("COU_ISO"), 2));
            body.put("createdAt", instant(row, "APU_CREATED"));
            body.put("lastUsedAt", instant(row, "APU_LAST_USED"));
            final var patterns = new ArrayList<String>();
            final var rows = backend.rows("getOperationalApiPermissions", Map.of("client", client));
            for (final var permission : rows.subList(0, Math.min(200, rows.size())))
                patterns.add(text(permission.get("APP_PATTERN"), 256));
            body.put("permissions", patterns);
            body.put("permissionsTruncated", rows.size() > 200);
            body.put("note", "permissions are the patterns of the operations the client may call. The secret of the "
                    + "client is never shown.");
            return observed(body);
        });
    }

    private static final Duration MAX_EVENT_WINDOW = Duration.ofDays(3);
    private static final Duration MAX_RANKING_WINDOW = Duration.ofDays(7);
    private static final java.time.format.DateTimeFormatter LOCAL_TIME = java.time.format.DateTimeFormatter
            .ofPattern("yyyy-MM-dd HH:mm:ss");

    private record EventWindow(Instant from, Instant until) {
    }

    /**
     * The window of an event query: the last 24 hours unless given, never longer than {@code max}. A page after the
     * first one without a window of its own continues the window of its cursor.
     */
    private EventWindow eventWindow(final Map<String, Object> args, final Duration max) {
        final var now = clock.instant();
        try {
            final Instant from;
            final Instant until;
            if (args.get("cursor") instanceof String cursor && args.get("from") == null && args.get("until") == null) {
                if (cursor.length() > 512 || !cursor.matches("[A-Za-z0-9_-]+"))
                    throw new ApiException(Error.INVALID_ARGUMENT);
                final var fields = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8)
                        .split("\\|", -1);
                if (fields.length != 6)
                    throw new ApiException(Error.INVALID_ARGUMENT);
                from = Instant.ofEpochMilli(Long.parseLong(fields[1]));
                until = Instant.ofEpochMilli(Long.parseLong(fields[2]));
            } else {
                until = args.get("until") == null ? now : Instant.parse((String) args.get("until"));
                from = args.get("from") == null ? until.minus(Duration.ofHours(24))
                        : Instant.parse((String) args.get("from"));
            }
            if (!from.isBefore(until) || Duration.between(from, until).compareTo(max) > 0
                    || until.isAfter(now.plus(Duration.ofDays(1))))
                throw new ApiException(Error.INVALID_ARGUMENT);
            return new EventWindow(from, until);
        } catch (final ClassCastException | IllegalArgumentException | java.time.DateTimeException e) {
            throw new ApiException(Error.INVALID_ARGUMENT);
        }
    }

    /** The web user events are stored with the local date and time of the Master. */
    private static String localTime(final Instant instant) {
        return LOCAL_TIME.format(java.time.LocalDateTime.ofInstant(instant, java.time.ZoneId.systemDefault()));
    }

    private static String localInstant(final Object value) {
        if (!(value instanceof String text) || text.isBlank())
            return null;
        try {
            return java.time.LocalDateTime.parse(text.trim().replace(' ', 'T')).atZone(java.time.ZoneId.systemDefault())
                    .toInstant().toString();
        } catch (final RuntimeException e) {
            return null;
        }
    }

    private static String choice(final Map<String, Object> args, final String key, final List<String> allowed) {
        final var value = args.get(key);
        if (value == null)
            return allowed.getFirst();
        if (!(value instanceof String text) || !allowed.contains(text))
            throw new ApiException(Error.INVALID_ARGUMENT);
        return text;
    }

    /** The position after which the next page starts: {time, id}, or the newest possible one for a first page. */
    private static String[] eventPosition(final Object cursor, final String kind, final EventWindow window,
            final String filters, final boolean local) {
        final var first = new String[] { local ? "9999-12-31 23:59:59" : String.valueOf(Long.MAX_VALUE),
                String.valueOf(Long.MAX_VALUE) };
        if (cursor == null || "".equals(cursor))
            return first;
        try {
            final var text = (String) cursor;
            if (text.length() > 512 || !text.matches("[A-Za-z0-9_-]+"))
                throw new IllegalArgumentException();
            final var fields = new String(Base64.getUrlDecoder().decode(text), StandardCharsets.UTF_8).split("\\|", -1);
            if (fields.length != 6 || !kind.equals(fields[0])
                    || Long.parseLong(fields[1]) != window.from().toEpochMilli()
                    || Long.parseLong(fields[2]) != window.until().toEpochMilli()
                    || Integer.parseInt(fields[3]) != filters.hashCode() || Long.parseLong(fields[5]) <= 0)
                throw new IllegalArgumentException();
            if (local ? !fields[4].matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}")
                    : Long.parseLong(fields[4]) <= 0)
                throw new IllegalArgumentException();
            return new String[] { fields[4], fields[5] };
        } catch (final RuntimeException e) {
            throw new ApiException(Error.INVALID_ARGUMENT);
        }
    }

    /**
     * One page of an event log, newest first. {@code time} gives the position text of a row and {@code id} its
     * identifier column; the queries are asked for one row more than the page to know whether another one follows.
     */
    private Map<String, Object> eventLog(final String kind, final String query, final EventWindow window,
            final Map<String, Object> filters, final Map<String, Object> args, final boolean local,
            final java.util.function.Function<Map<String, Object>, Map<String, Object>> item,
            final java.util.function.Function<Map<String, Object>, String> time, final String id, final String note) {
        return eventLog(kind, query, window, filters, Map.of(), args, local, item, time, id, note);
    }

    /** Like the other one, with values the query needs but that do not belong to the position (the current time). */
    private Map<String, Object> eventLog(final String kind, final String query, final EventWindow window,
            final Map<String, Object> filters, final Map<String, Object> extra, final Map<String, Object> args,
            final boolean local, final java.util.function.Function<Map<String, Object>, Map<String, Object>> item,
            final java.util.function.Function<Map<String, Object>, String> time, final String id, final String note) {
        final var limit = number(args, "limit", 50, 1, 100);
        final var key = String.join("|", filters.values().stream().map(String::valueOf).toList());
        final var after = eventPosition(args.get("cursor"), kind, window, key, local);
        return unavailable(() -> {
            final var values = new HashMap<>(filters);
            values.putAll(extra);
            values.put("since", local ? localTime(window.from()) : window.from().toEpochMilli());
            values.put("upTo", local ? localTime(window.until()) : window.until().toEpochMilli());
            values.put("beforeTime", local ? after[0] : Long.parseLong(after[0]));
            values.put("beforeId", Long.parseLong(after[1]));
            values.put("limit", limit + 1);
            final var rows = backend.rows(query, values);
            final var more = rows.size() > limit;
            final var page = rows.subList(0, Math.min(limit, rows.size()));
            final var items = new ArrayList<Map<String, Object>>();
            for (final var row : page)
                items.add(item.apply(row));
            final var body = new LinkedHashMap<String, Object>();
            body.put("from", window.from().toString());
            body.put("until", window.until().toString());
            body.put("events", items);
            body.put("returned", items.size());
            body.put("truncated", more);
            if (more) {
                final var last = page.getLast();
                body.put("nextCursor", Base64.getUrlEncoder().withoutPadding()
                        .encodeToString((kind + "|" + window.from().toEpochMilli() + "|" + window.until().toEpochMilli()
                                + "|" + key.hashCode() + "|" + time.apply(last) + "|" + number(last, id))
                                        .getBytes(StandardCharsets.UTF_8)));
            }
            body.put("note", note);
            return observed(body);
        });
    }

    /** The first rows of a ranking of the events of a window, in the order the query gives them. */
    private Map<String, Object> eventRanking(final String query, final EventWindow window,
            final Map<String, Object> filters, final Map<String, Object> args, final boolean local,
            final java.util.function.Function<Map<String, Object>, Map<String, Object>> item, final String by,
            final String note) {
        final var limit = number(args, "limit", 10, 1, 50);
        return unavailable(() -> {
            final var values = new HashMap<>(filters);
            values.put("since", local ? localTime(window.from()) : window.from().toEpochMilli());
            values.put("upTo", local ? localTime(window.until()) : window.until().toEpochMilli());
            values.put("limit", limit);
            final var rows = backend.rows(query, values);
            final var items = new ArrayList<Map<String, Object>>();
            for (final var row : rows)
                items.add(item.apply(row));
            final var body = new LinkedHashMap<String, Object>();
            body.put("from", window.from().toString());
            body.put("until", window.until().toString());
            body.put("by", by);
            body.put("ranking", items);
            body.put("returned", items.size());
            body.put("note", note);
            return observed(body);
        });
    }

    private static final String LOCAL_NOTE = " Times are exact to the second for web user events (the Master's clock).";
    private static final String MASK_NOTE = " Addresses are shown with their identifying part hidden (192.168.*.*, "
            + "*.example.org) and texts are shortened with anything that looks like a credential hidden.";

    private Map<String, Object> webUserEvents(final Caller caller, final Map<String, Object> args) {
        requirePath(caller, PAGE_WEB_EVENTS);
        final var window = eventWindow(args, MAX_EVENT_WINDOW);
        final var filters = new LinkedHashMap<String, Object>();
        filters.put("user", code(args, "user", "[A-Za-z0-9_][A-Za-z0-9_.@+=-]{0,31}"));
        filters.put("search", search(args, "search"));
        filters.put("failed", triState(args, "failed"));
        return eventLog("web", "getOperationalWebUserEvents", window, filters, args, true,
                row -> fields("eventId", number(row, "EVE_ID"), "time",
                        localInstant(row.get("EVE_DATE") + " " + row.get("EVE_TIME")), "user",
                        text(row.get("ECU_NAME"), 32), "service", text(row.get("ACT_PLUGIN"), 64), "host",
                        OperationalMasking.host(row.get("ACT_HOST")), "action",
                        OperationalMasking.scrub(row.get("EVE_ACTION"), 100), "comment",
                        OperationalMasking.scrub(row.get("EVE_COMMENT"), 200), "failed", flag(row, "EVE_ERROR")),
                row -> row.get("EVE_DATE") + " " + row.get("EVE_TIME"), "EVE_ID",
                "Actions of the web users in the Monitor, newest first, as the Web User Events page shows them "
                        + "(logins and logouts are not listed)." + LOCAL_NOTE + MASK_NOTE);
    }

    private Map<String, Object> webUserEventRanking(final Caller caller, final Map<String, Object> args) {
        requirePath(caller, PAGE_WEB_EVENTS);
        final var window = eventWindow(args, MAX_RANKING_WINDOW);
        final var by = choice(args, "by", List.of("user", "action"));
        final var filters = new LinkedHashMap<String, Object>();
        filters.put("by", by);
        filters.put("user", code(args, "user", "[A-Za-z0-9_][A-Za-z0-9_.@+=-]{0,31}"));
        return eventRanking("getOperationalWebUserEventRanking", window, filters, args, true,
                row -> fields("name", text(row.get("NAME"), 100), "events", count(row, "EVENTS"), "failed",
                        count(row, "FAILED"), "lastAt", localInstant(row.get("LAST_AT"))),
                by, "The web users, or the actions, with the most events in the window, most first (logins and "
                        + "logouts are not counted).");
    }

    private Map<String, Object> dataEventFilters(final Map<String, Object> args) {
        final var filters = new LinkedHashMap<String, Object>();
        filters.put("user", code(args, "user", "[A-Za-z0-9_][A-Za-z0-9_.@+=-]{0,127}"));
        filters.put("destination", code(args, "destination", "[A-Za-z0-9_][A-Za-z0-9._-]{0,127}"));
        filters.put("protocol", code(args, "protocol", "[A-Za-z0-9_-]{1,16}"));
        filters.put("upload", triState(args, "upload"));
        return filters;
    }

    private Map<String, Object> dataEvents(final Caller caller, final Map<String, Object> args) {
        requirePath(caller, PAGE_DATA_EVENTS);
        final var window = eventWindow(args, MAX_EVENT_WINDOW);
        final var filters = dataEventFilters(args);
        filters.put("search", search(args, "search"));
        return eventLog("data", "getOperationalDataEvents", window, filters, args, false,
                row -> fields("eventId", number(row, "INH_ID"), "startedAt", instant(row, "INH_START_TIME"), "user",
                        text(row.get("INH_USER_NAME"), 128), "direction",
                        number(row, "INH_UPLOAD") != 0 ? "upload" : "download", "destination",
                        text(row.get("INH_DESTINATION"), 128), "file", text(row.get("INH_FILE_NAME"), 256), "size",
                        count(row, "INH_FILE_SIZE"), "sent", count(row, "INH_SENT"), "durationSeconds",
                        seconds(row, "INH_DURATION"), "protocol", text(row.get("INH_PROTOCOL"), 16), "server",
                        text(row.get("INH_TRANSFER_SERVER"), 128), "host",
                        OperationalMasking.host(row.get("INH_HOST_ADDRESS")), "transferId", count(row, "DAT_ID")),
                row -> String.valueOf(number(row, "INH_START_TIME")), "INH_ID",
                "Files that data users uploaded to or downloaded from the Data Portal and the transfer servers, "
                        + "newest first, as the Data User History page shows them." + MASK_NOTE);
    }

    private Map<String, Object> dataEventRanking(final Caller caller, final Map<String, Object> args) {
        requirePath(caller, PAGE_DATA_EVENTS);
        final var window = eventWindow(args, MAX_EVENT_WINDOW);
        final var by = choice(args, "by", List.of("user", "destination", "protocol", "server", "direction"));
        final var metric = choice(args, "metric", List.of("files", "bytes"));
        final var filters = dataEventFilters(args);
        filters.put("by", by);
        filters.put("metric", metric);
        return eventRanking("getOperationalDataEventRanking", window, filters, args, false, row -> {
            final var bytes = number(row, "BYTES");
            final var millis = number(row, "DURATION");
            return fields("name", text(row.get("NAME"), 128), "files", count(row, "FILES"), "bytes", bytes,
                    "transferSeconds", millis / 1000.0, "averageBytesPerSecond",
                    millis > 0 ? Math.round(bytes * 1000.0 / millis) : null, "lastAt", instant(row, "LAST_AT"));
        }, by, "The data users, destinations, protocols, transfer servers or directions with the most files "
                + "(or bytes, as asked) in the window, most first. Bytes are the bytes actually sent; the average "
                + "rate is bytes over the summed transfer time.");
    }

    private Map<String, Object> apiEventFilters(final Map<String, Object> args) {
        final var filters = new LinkedHashMap<String, Object>();
        filters.put("client", code(args, "client", "[A-Za-z0-9_][A-Za-z0-9_.@+=-]{0,63}"));
        filters.put("success", triState(args, "success"));
        filters.put("service", search(args, "service"));
        return filters;
    }

    private Map<String, Object> apiEvents(final Caller caller, final Map<String, Object> args) {
        requirePath(caller, PAGE_API_EVENTS);
        final var window = eventWindow(args, MAX_EVENT_WINDOW);
        final var filters = apiEventFilters(args);
        filters.put("search", search(args, "search"));
        return eventLog("api", "getOperationalApiEvents", window, filters, args, false,
                row -> fields("eventId", number(row, "APE_ID"), "time", instant(row, "APE_DATE"), "client",
                        text(row.get("APU_ID"), 64), "service", text(row.get("APE_SERVICE"), 255), "host",
                        OperationalMasking.host(row.get("APE_HOST")), "success", flag(row, "APE_SUCCESS"), "message",
                        OperationalMasking.scrub(row.get("APE_MESSAGE"), 200)),
                row -> String.valueOf(number(row, "APE_DATE")), "APE_ID",
                "Calls of the command-line and REST API clients, newest first, as the API Events page shows them."
                        + MASK_NOTE);
    }

    private Map<String, Object> apiEventRanking(final Caller caller, final Map<String, Object> args) {
        requirePath(caller, PAGE_API_EVENTS);
        final var window = eventWindow(args, MAX_RANKING_WINDOW);
        final var by = choice(args, "by", List.of("client", "service", "outcome"));
        final var filters = apiEventFilters(args);
        filters.put("by", by);
        return eventRanking("getOperationalApiEventRanking", window, filters, args, false,
                row -> fields("name", text(row.get("NAME"), 255), "events", count(row, "EVENTS"), "refused",
                        count(row, "REFUSED"), "lastAt", instant(row, "LAST_AT")),
                by, "The API clients, services or outcomes with the most calls in the window, most first.");
    }

    private static final Map<String, String> PRODUCT_STATUS_NAMES = Map.of("expected", "INIT", "started", "EXEC",
            "completed", "DONE");

    /** The Monitor page of the products a caller must be allowed to open for what it asks. */
    private static String productPath(final Map<String, Object> filters, final boolean withStep) {
        final var path = new StringBuilder(PAGE_PRODUCTS);
        final var product = (String) filters.get("product");
        if (!product.isEmpty()) {
            path.append('/').append(product);
            final var time = (String) filters.get("time");
            if (!time.isEmpty()) {
                path.append('/').append(time);
                final var type = (String) filters.get("type");
                if (withStep && (long) filters.get("step") >= 0 && !type.isEmpty())
                    path.append('/').append(filters.get("step")).append('/').append(type);
            }
        }
        return path.toString();
    }

    private Map<String, Object> productFilters(final Map<String, Object> args) {
        final var filters = new LinkedHashMap<String, Object>();
        filters.put("product", code(args, "product", "[A-Za-z0-9_][A-Za-z0-9_.+=-]{0,63}"));
        filters.put("time", code(args, "time", "[A-Za-z0-9_.:-]{1,16}"));
        filters.put("type", code(args, "type", "[A-Za-z0-9_.-]{1,32}"));
        return filters;
    }

    /** The colour of the Monitor for a step: the minutes ahead of the schedule, and whether it was received. */
    private static String productBand(final String status, final long minutesAhead) {
        if (minutesAhead >= 30)
            return "moreThan30MinutesAhead";
        if (minutesAhead >= 15)
            return "30to15MinutesAhead";
        if (minutesAhead >= 0)
            return "15to0MinutesAhead";
        return minutesAhead < -15 && "INIT".equals(status) ? "notReceived" : "late";
    }

    private Map<String, Object> productSteps(final Caller caller, final Map<String, Object> args) {
        final var filters = productFilters(args);
        final var step = number(args, "step", -1, 0, 1_000_000);
        filters.put("step", (long) step);
        final var status = args.get("status") == null ? ""
                : choice(args, "status", List.copyOf(PRODUCT_STATUS_NAMES.keySet()));
        filters.put("status", status.isEmpty() ? "" : PRODUCT_STATUS_NAMES.get(status));
        filters.put("late", triState(args, "late"));
        requirePath(caller, productPath(filters, true));
        final var window = eventWindow(args, MAX_EVENT_WINDOW);
        final var now = clock.instant().toEpochMilli();
        return eventLog("product", "getOperationalProductSteps", window, filters, Map.of("now", now), args, false,
                row -> {
                    final var code = String.valueOf(row.get("STA_CODE"));
                    final var done = "DONE".equals(code);
                    final var ahead = number(row, "MINUTES_AHEAD");
                    return fields("product", text(row.get("PRS_STREAM"), 64), "time", text(row.get("PRS_TIME"), 16),
                            "step", number(row, "PRS_STEP"), "type", text(row.get("PRS_TYPE"), 32), "status",
                            switch (code) {
                            case "INIT" -> "expected";
                            case "EXEC" -> "started";
                            case "DONE" -> "completed";
                            default -> code;
                            }, "scheduledAt", instant(row, "PRS_SCHEDULE_TIME"), "arrivedAt",
                            done ? instant(row, "PRS_LAST_UPDATE") : null, "lastUpdateAt",
                            instant(row, "PRS_LAST_UPDATE"), "productTime", instant(row, "PRS_TIME_BASE"),
                            "minutesAheadOfSchedule", ahead, "band", productBand(code, ahead), "bufferMinutes",
                            number(row, "PRS_BUFFER") / 60000, "comment",
                            OperationalMasking.scrub(row.get("PRS_COMMENT"), 200), "userStatus",
                            text(row.get("PRS_USER_STATUS"), 32));
                }, row -> String.valueOf(number(row, "PRS_SCHEDULE_TIME")), "PRS_ID", PRODUCT_NOTE);
    }

    private static final String PRODUCT_NOTE = "The steps of the products as the Monitor's product pages see them, "
            + "the latest scheduled first. minutesAheadOfSchedule is how many minutes before its scheduled time a step "
            + "arrived (or, for one that has not arrived, is still expected), counting its buffer: negative means late. "
            + "band is the colour of the Monitor: moreThan30MinutesAhead (green), 30to15MinutesAhead (yellow), "
            + "15to0MinutesAhead (orange), late (purple) and notReceived (red: still expected more than 15 minutes "
            + "after its time). The window is on the scheduled time.";

    private Map<String, Object> productSummary(final Caller caller, final Map<String, Object> args) {
        final var filters = productFilters(args);
        requirePath(caller, productPath(filters, false));
        final var window = eventWindow(args, MAX_RANKING_WINDOW);
        filters.put("since", window.from().toEpochMilli());
        filters.put("upTo", window.until().toEpochMilli());
        filters.put("now", clock.instant().toEpochMilli());
        final var body = new LinkedHashMap<String, Object>(page(args, "getOperationalProductSummary", filters, row -> {
            final var steps = number(row, "STEPS");
            final var completed = number(row, "COMPLETED");
            return fields("product", text(row.get("PRS_STREAM"), 64), "time", text(row.get("PRS_TIME"), 16),
                    "productTime", instant(row, "TIME_BASE"), "steps", steps, "completed", completed, "started",
                    number(row, "STARTED"), "expected", number(row, "EXPECTED"), "late", number(row, "LATE"),
                    "notReceived", number(row, "NOT_RECEIVED"), "complete", steps == completed,
                    "worstMinutesAheadOfSchedule", count(row, "WORST_MINUTES_AHEAD"), "firstScheduledAt",
                    instant(row, "FIRST_SCHEDULED"), "lastScheduledAt", instant(row, "LAST_SCHEDULED"),
                    "firstArrivalAt", instant(row, "FIRST_ARRIVAL"), "lastArrivalAt", instant(row, "LAST_ARRIVAL"));
        }));
        body.put("from", window.from().toString());
        body.put("until", window.until().toString());
        body.put("note", "One row per run of a product (a product at a cycle time, for a product time), the latest "
                + "first, over the steps scheduled in the window. late counts the steps that arrived after their time "
                + "or are overdue; notReceived the steps still expected more than 15 minutes after their time; "
                + "worstMinutesAheadOfSchedule is the most negative one. Use the steps tool to see which.");
        return observed(body);
    }

    /** A list of configuration entries filtered by a word and the enabled flag, under the permission of its page. */
    private Map<String, Object> configurationList(final Caller caller, final Map<String, Object> args,
            final String path, final String query, final String note,
            final java.util.function.Function<Map<String, Object>, Map<String, Object>> item) {
        requirePath(caller, path);
        final var filters = new HashMap<String, Object>();
        filters.put("search", search(args, "search"));
        filters.put("enabled", enabled(args));
        final var body = new LinkedHashMap<String, Object>(page(args, query, filters, item));
        body.put("note", note);
        return body;
    }

    private Map<String, Object> transferMethods(final Caller caller, final Map<String, Object> args) {
        return configurationList(caller, args, PAGE_TRANSFER_METHODS, "getOperationalTransferMethods",
                "The transfer methods as the Monitor's Transfer Methods page shows them: how a host is reached, "
                        + "through a transfer module. The options of a method are not shown here. hosts is the "
                        + "number of hosts that use it.",
                row -> fields("name", text(row.get("TME_NAME"), 128), "module", text(row.get("ECM_NAME"), 128),
                        "enabled", flag(row, "TME_ACTIVE"), "restrict", flag(row, "TME_RESTRICT"), "resolve",
                        flag(row, "TME_RESOLVE"), "comment", block(row.get("TME_COMMENT"), 300), "hosts",
                        count(row, "HOSTS")));
    }

    private Map<String, Object> transferModules(final Caller caller, final Map<String, Object> args) {
        return configurationList(caller, args, PAGE_TRANSFER_MODULES, "getOperationalTransferModules",
                "The transfer modules as the Monitor's Transfer Modules page shows them: the code that a transfer "
                        + "method uses to move files. methods is the number of transfer methods that use it.",
                row -> fields("name", text(row.get("ECM_NAME"), 128), "class", text(row.get("ECM_CLASSE"), 256),
                        "enabled", flag(row, "ECM_ACTIVE"), "methods", count(row, "METHODS")));
    }

    private Map<String, Object> policies(final Caller caller, final Map<String, Object> args) {
        return configurationList(caller, args, PAGE_POLICIES, "getOperationalPolicies",
                "The policies of the data users as the Monitor's Policies page shows them. The rules themselves "
                        + "are not shown here. destinations and users are the numbers it is associated with.",
                row -> fields("policy", text(row.get("INP_ID"), 32), "enabled", flag(row, "INP_ACTIVE"), "comment",
                        block(row.get("INP_COMMENT"), 300), "destinations", count(row, "DESTINATIONS"), "users",
                        count(row, "USERS")));
    }

    private Map<String, Object> categories(final Caller caller, final Map<String, Object> args) {
        return configurationList(caller, args, PAGE_CATEGORIES, "getOperationalCategories",
                "The categories of the web users as the Monitor's Categories page shows them: a category gives "
                        + "access to a set of Monitor pages (resources). Use the web user tool to see what a user "
                        + "may open.",
                row -> fields("id", count(row, "CAT_ID"), "name", text(row.get("CAT_NAME"), 255), "enabled",
                        flag(row, "CAT_ACTIVE"), "description", block(row.get("CAT_DESCRIPTION"), 300), "resources",
                        count(row, "RESOURCES"), "webUsers", count(row, "WEB_USERS")));
    }

    private Map<String, Object> destinationMetadata(final Caller caller, final String destination) {
        requirePath(caller, "/do/transfer/destination/metadata/" + destination);
        return unavailable(() -> {
            final var rows = backend.rows("getOperationalDestinationMetadata", Map.of("destination", destination));
            final var fields = new LinkedHashMap<String, Map<String, Object>>();
            for (final var row : rows.subList(0, Math.min(500, rows.size()))) {
                final var name = text(row.get("DMF_NAME"), 64);
                final var type = text(row.get("DMF_TYPE"), 32);
                final var field = fields.computeIfAbsent(name,
                        key -> fields("name", key, "label", text(row.get("DMF_LABEL"), 128), "type", type, "category",
                                text(row.get("DMF_CATEGORY"), 64), "values", new ArrayList<Map<String, Object>>()));
                @SuppressWarnings("unchecked")
                final var values = (List<Map<String, Object>>) field.get("values");
                // A value of the password type is never returned, whoever asks.
                final var value = "password".equals(type) ? (row.get("DMV_VALUE") == null ? null : "********")
                        : block(row.get("DMV_VALUE"), 2000);
                values.add(fields("value", value, "position", count(row, "DMV_POSITION"), "includeInNotes",
                        flag(row, "DMV_INCLUDE_IN_NOTES")));
            }
            final var body = new LinkedHashMap<String, Object>();
            body.put("destination", destination);
            body.put("fields", List.copyOf(fields.values()));
            body.put("truncated", rows.size() > 500);
            body.put("note", "The metadata of the destination as the Monitor's destination Metadata page shows it "
                    + "(contract, contacts, comments and notes), grouped by field, only the fields that have a value "
                    + "and apply to the type of the destination. Values of the password type are shown as ********. "
                    + "Contacts and comments are text entered by operators.");
            return observed(body);
        });
    }

    /**
     * One data file as its Monitor page shows it, with the transfers that belong to destinations the caller may read:
     * for each destination the token must cover it and the user must be allowed to open its page, and the comments of a
     * transfer follow the rule of the transfer tool. The other transfers are only counted.
     */
    private Map<String, Object> dataFile(final Caller caller, final Map<String, Object> args) {
        if (!(args.get("file") instanceof Number number) || number.doubleValue() != number.longValue()
                || number.longValue() < 1 || number.longValue() > 9_999_999_999L)
            throw new ApiException(Error.INVALID_ARGUMENT);
        final var id = number.longValue();
        requirePath(caller, PAGE_DATA_FILES + id);
        return unavailable(() -> {
            final var found = backend.rows("getOperationalDataFile", Map.of("file", id));
            if (found.isEmpty())
                throw new ApiException(Error.NOT_FOUND);
            final var row = found.getFirst();
            final var file = new LinkedHashMap<String, Object>();
            file.put("id", id);
            file.put("name", text(row.get("DAF_ORIGINAL"), 255));
            file.put("source", text(row.get("DAF_SOURCE"), 256));
            file.put("size", row.get("DAF_SIZE") == null ? null : number(row, "DAF_SIZE"));
            file.put("checksum", text(row.get("DAF_CHECKSUM"), 255));
            file.put("transferGroup", text(row.get("TRG_NAME"), 32));
            file.put("arrivedAt", instant(row, "DAF_ARRIVED_TIME"));
            file.put("productTime", instant(row, "DAF_TIME_BASE"));
            file.put("fileTime", instant(row, "DAF_TIME_FILE"));
            file.put("timeStep", number(row, "DAF_TIME_STEP"));
            file.put("stream", text(row.get("DAF_META_STREAM"), 32));
            file.put("type", text(row.get("DAF_META_TYPE"), 32));
            file.put("time", text(row.get("DAF_META_TIME"), 16));
            file.put("target", text(row.get("DAF_META_TARGET"), 32));
            file.put("deleted", flag(row, "DAF_DELETED"));
            file.put("removed", flag(row, "DAF_REMOVED"));
            file.put("downloaded", flag(row, "DAF_DOWNLOADED"));
            file.put("deleteOriginal", flag(row, "DAF_DELETE_ORIGINAL"));
            file.put("standby", flag(row, "DAF_STANDBY"));
            file.put("groupBy", text(row.get("DAF_GROUP_BY"), 64));
            file.put("submittedFrom", text(row.get("DAF_ECAUTH_HOST"), 32));
            file.put("submittedBy", text(row.get("DAF_ECAUTH_USER"), 32));
            file.put("remoteHost", text(row.get("DAF_REMOTE_HOST"), 32));
            file.put("retrievedFrom", text(row.get("DAF_GET_HOST"), 32));
            file.put("retrievedAt", instant(row, "DAF_GET_TIME"));
            file.put("retrievalSeconds", seconds(row, "DAF_GET_DURATION"));
            file.put("retrievalCompleteSeconds", seconds(row, "DAF_GET_COMPLETE_DURATION"));
            file.put("filteredAt", instant(row, "DAF_FILTER_TIME"));
            file.put("filter", text(row.get("DAF_FILTER_NAME"), 16));
            file.put("filteredSize", row.get("DAF_FILTER_SIZE") == null ? null : number(row, "DAF_FILTER_SIZE"));
            final var metadata = new ArrayList<Map<String, Object>>();
            final var values = backend.rows("getOperationalDataFileMetadata", Map.of("file", id));
            for (final var value : values.subList(0, Math.min(100, values.size())))
                metadata.add(
                        fields("name", text(value.get("MEA_NAME"), 26), "value", text(value.get("MEV_VALUE"), 256)));
            final var allowed = new HashMap<String, Boolean>();
            final var problems = new HashMap<String, Boolean>();
            final var transfers = new ArrayList<Map<String, Object>>();
            final var rows = backend.rows("getOperationalDataFileTransfers", Map.of("file", id));
            var hidden = 0;
            for (final var transfer : rows.subList(0, Math.min(300, rows.size()))) {
                final var destination = String.valueOf(transfer.get("DES_NAME"));
                if (!allowed.computeIfAbsent(destination,
                        name -> name.matches("[A-Za-z0-9_][A-Za-z0-9_.-]{0,127}")
                                && (caller.destinations().contains("*") || caller.destinations().contains(name))
                                && permitted(caller, "/do/transfer/destination/" + name))) {
                    hidden++;
                    continue;
                }
                final var detail = problems.computeIfAbsent(destination, name -> mayReadProblems(caller, name));
                final var item = transferItem(transfer, detail);
                item.put("destination", destination);
                transfers.add(item);
            }
            final var body = new LinkedHashMap<String, Object>();
            body.put("file", file);
            body.put("metadata", metadata);
            body.put("metadataTruncated", values.size() > 100);
            body.put("transfers", transfers);
            body.put("transfersNotShown", hidden);
            body.put("transfersTruncated", rows.size() > 300);
            body.put("note", "A data file as the Monitor's Data File page shows it: where it came from, its product "
                    + "metadata and what happened to it. transfers lists the transfers of the file to the "
                    + "destinations the caller may read; transfersNotShown counts those to other destinations. Comments "
                    + "of a transfer appear only if the caller may read failures for its destination. Use "
                    + "ecpds_get_transfer with a destination and transferId for the history of one transfer.");
            return observed(body);
        });
    }

    private static final int TOPOLOGY_MOVERS = 300;

    /** A value of the topology kept as data: texts printable and bounded, lists and maps limited in size and depth. */
    private static Object topologyValue(final Object value, final int depth) {
        if (value == null || value instanceof Number || value instanceof Boolean)
            return value;
        if (value instanceof String text)
            return text(text, 256);
        if (depth >= 5)
            return null;
        if (value instanceof Map<?, ?> map) {
            final var result = new LinkedHashMap<String, Object>();
            map.entrySet().stream().sorted(java.util.Comparator.comparing(entry -> String.valueOf(entry.getKey())))
                    .limit(40).forEach(entry -> result.put(String.valueOf(entry.getKey()),
                            topologyValue(entry.getValue(), depth + 1)));
            return result;
        }
        if (value instanceof Iterable<?> items) {
            final var result = new ArrayList<Object>();
            for (final var item : items) {
                if (result.size() >= 100)
                    break;
                result.add(topologyValue(item, depth + 1));
            }
            return result;
        }
        return text(String.valueOf(value), 256);
    }

    private Map<String, Object> topology(final Caller caller) {
        requirePath(caller, PAGE_TOPOLOGY);
        return unavailable(() -> {
            final var raw = backend.topology();
            final var body = new LinkedHashMap<String, Object>();
            for (final var part : new String[] { "master", "monitors", "database" })
                body.put(part, topologyValue(raw.get(part), 0));
            final var movers = new ArrayList<Object>();
            var total = 0;
            if (raw.get("movers") instanceof Iterable<?> items)
                for (final var item : items) {
                    if (total++ < TOPOLOGY_MOVERS)
                        movers.add(topologyValue(item, 0));
                }
            body.put("movers", movers);
            body.put("moversTotal", total);
            body.put("note", "The system as the Monitor's System Topology page shows it, read live by the Master: "
                    + "the Master, the connected Monitors, the database nodes and the Data Movers, each with its host, "
                    + "its network services (plugins with their ports and status) and, where configured, its "
                    + "physical location. rmiConnected tells whether the component is connected to the Master now; "
                    + "for a Data Mover, up is its availability (or, without a snapshot, its enabled flag). The "
                    + "Movers are limited to " + TOPOLOGY_MOVERS + "; use the Movers tool for the list.");
            return observed(body);
        });
    }

    /** The most host types reported by the live figures: the Master knows six. */
    private static final int KPI_HOST_TYPES = 16;

    private static long nonNegative(final Object value) {
        return value instanceof Number number ? Math.max(0L, number.longValue()) : 0L;
    }

    private static long saturatedSum(final long first, final long second) {
        return first > Long.MAX_VALUE - second ? Long.MAX_VALUE : first + second;
    }

    /**
     * The figures of the Live Earth page that say how the system is doing now: the bytes of the last 24 hours, the Data
     * Portal activity, the storage of the Data Movers and, when a Live Earth page keeps the sampling on, the transfers
     * in progress. Everything is read from memory by the Master: no query, and the sampling is never switched on by
     * this call.
     */
    private Map<String, Object> liveKpis(final Caller caller) {
        requirePath(caller, PAGE_LIVE_KPIS);
        return unavailable(() -> {
            final var raw = backend.liveKpis();
            if (raw == null || raw.isEmpty())
                throw new ApiException(Error.UNAVAILABLE);
            final var byType = new LinkedHashMap<String, Object>();
            var total = 0L;
            if (raw.get("traffic24h") instanceof Map<?, ?> traffic)
                for (final var entry : traffic.entrySet()) {
                    if (byType.size() >= KPI_HOST_TYPES)
                        break;
                    final var bytes = nonNegative(entry.getValue());
                    byType.put(text(String.valueOf(entry.getKey()), 32), bytes);
                    total = saturatedSum(total, bytes);
                }
            final var used = nonNegative(raw.get("storageUsed"));
            final var capacity = nonNegative(raw.get("storageCapacity"));
            final var storage = new LinkedHashMap<String, Object>(fields("usedBytes", used, "capacityBytes", capacity,
                    "percentUsed", capacity > 0 ? Math.round(used * 1000.0 / capacity) / 10.0 : null,
                    "dataMoversReporting", nonNegative(raw.get("storageMovers"))));
            Object active = null;
            if (raw.get("active") instanceof Map<?, ?> samples) {
                final var types = new LinkedHashMap<String, Object>();
                var count = 0L;
                var rate = 0L;
                for (final var entry : samples.entrySet()) {
                    if (!(entry.getValue() instanceof long[] pair) || pair.length != 2)
                        continue;
                    count = saturatedSum(count, Math.max(0L, pair[0]));
                    rate = saturatedSum(rate, Math.max(0L, pair[1]));
                    if (types.size() < KPI_HOST_TYPES)
                        types.put(text(String.valueOf(entry.getKey()), 32),
                                fields("count", Math.max(0L, pair[0]), "bitsPerSecond", Math.max(0L, pair[1])));
                }
                active = fields("total", count, "bitsPerSecond", rate, "byHostType", types);
            }
            final var body = new LinkedHashMap<String, Object>();
            body.put("bytesLast24Hours", fields("total", total, "byHostType", byType));
            body.put("dataPortal", fields("openSessions", nonNegative(raw.get("portalSessions")),
                    "uploadBytesPerSecond", nonNegative(raw.get("portalBytesInPerSecond")), "downloadBytesPerSecond",
                    nonNegative(raw.get("portalBytesOutPerSecond"))));
            body.put("storage", storage);
            body.put("activeTransfers", active);
            body.put("note", "The figures of the Live Earth page, read from the Master's memory. bytesLast24Hours counts "
                    + "the bytes actually transferred in the rolling last 24 hours by host type (a retried transfer "
                    + "is not counted twice). dataPortal is what users do on the Data Portal now (rates are averaged "
                    + "over a few seconds). storage is the last report of the Data Movers. activeTransfers is null "
                    + "when no Live Earth page is open, because the transfers in progress are only sampled while "
                    + "one is: null does not mean that nothing is transferring.");
            return observed(body);
        });
    }

    private static final String MOVER_NAME = "[A-Za-z0-9_][A-Za-z0-9_.-]{0,31}";

    private Map<String, Object> movers(final Caller caller, final Map<String, Object> args) {
        requirePath(caller, PAGE_MOVERS);
        final var filters = new HashMap<String, Object>();
        filters.put("search", search(args, "search"));
        filters.put("group", code(args, "group", MOVER_NAME));
        filters.put("enabled", enabled(args));
        final var body = new LinkedHashMap<String, Object>(page(args, "getOperationalMovers", filters, row -> {
            final var available = row.get("AVAILABLE") == null ? null : number(row, "AVAILABLE") == 1;
            return fields("name", text(row.get("TRS_NAME"), 32), "group", text(row.get("TRG_NAME"), 32), "host",
                    text(row.get("TRS_HOST"), 255), "port", count(row, "TRS_PORT"), "enabled", flag(row, "TRS_ACTIVE"),
                    "replicate", flag(row, "TRS_REPLICATE"), "check", flag(row, "TRS_CHECK"), "maxTransfers",
                    count(row, "TRS_MAX_TRANSFERS"), "lastUpdateAt", instant(row, "TRS_LAST_UPDATE"), "available",
                    available, "availabilityAt", instant(row, "AVAILABLE_AT"), "availabilityLast24HoursPercent",
                    row.get("UPTIME_24H") instanceof Number value ? value.doubleValue() : null);
        }));
        body.put("note", "The Data Movers as the Monitor's Data Movers page shows them, by transfer group and name. "
                + "enabled is the configuration; available is the latest availability snapshot of the Master (one "
                + "per minute: true when the Mover was connected to it) at availabilityAt, with the share of the last "
                + "24 hours it was available. A Mover that is enabled but not available cannot receive transfers.");
        return observed(body);
    }

    /** How many hosts one call looks at; the hosts the caller may not open are skipped among them. */
    private static final int HOST_CANDIDATES = 5000;
    /** The largest page of the host list: the whole list of a big site takes a handful of calls. */
    static final int HOST_PAGE_MAX = 500;
    /** How long the hosts a user may open are kept, so that the pages of one list do not repeat the work. */
    private static final long HOST_LIST_KEPT_MILLIS = 30_000;
    private static final int HOST_LISTS_KEPT = 32;

    private record HostListKey(String subject, Object search, Object type, Object network, Object enabled) {
    }

    private record HostListKept(long at, List<Map<String, Object>> rows) {
    }

    private final Map<HostListKey, HostListKept> hostLists = new LinkedHashMap<>();

    /**
     * The hosts that match the filter and that the subject may open, in name order. Each host costs one permission
     * query, so the answer is kept for a short time: the next pages of the same list (and a refresh) are then served
     * without asking the database again. A change of rights is therefore seen after at most
     * {@value #HOST_LIST_KEPT_MILLIS} milliseconds on this list.
     */
    private List<Map<String, Object>> openHosts(final String subject, final Map<String, Object> values)
            throws Exception {
        final var key = new HostListKey(subject, values.get("search"), values.get("type"), values.get("network"),
                values.get("enabled"));
        final var now = clock.millis();
        synchronized (hostLists) {
            final var known = hostLists.get(key);
            if (known != null && now - known.at() < HOST_LIST_KEPT_MILLIS)
                return known.rows();
        }
        final var open = new ArrayList<Map<String, Object>>();
        for (final var row : backend.rows("getOperationalHostList", values)) {
            if (backend.permitted(subject, "/do/transfer/host/" + number(row, "HOST_ID")))
                open.add(row);
        }
        final var kept = new HostListKept(now, List.copyOf(open));
        synchronized (hostLists) {
            hostLists.values().removeIf(old -> now - old.at() >= HOST_LIST_KEPT_MILLIS);
            while (hostLists.size() >= HOST_LISTS_KEPT)
                hostLists.remove(hostLists.keySet().iterator().next());
            hostLists.put(key, kept);
        }
        return kept.rows();
    }

    /** What the Master knows about all hosts at one time, kept for a minute: places and the errors of the day. */
    private record HostFacts(long at, Map<String, ecmwf.common.database.HostMapData> places,
            Map<String, Map<String, Object>> recent) {
    }

    private volatile HostFacts hostFacts;

    private HostFacts hostFacts() {
        final var known = hostFacts;
        final var now = clock.millis();
        if (known != null && now - known.at() < 60_000)
            return known;
        final var places = new HashMap<String, ecmwf.common.database.HostMapData>();
        try {
            for (final var place : backend.hostLocations())
                places.put(place.id(), place);
        } catch (final Exception e) {
            // Without places the list is still useful: the hosts just have no coordinates.
        }
        Map<String, Map<String, Object>> recent = null;
        try {
            final var found = new HashMap<String, Map<String, Object>>();
            for (final var row : backend.rows("getOperationalHostErrors",
                    Map.of("since", clock.instant().minus(Duration.ofHours(24)).toEpochMilli())))
                found.put(String.valueOf(number(row, "HOST_ID")), fields("historyEntries", number(row, "ENTRIES"),
                        "errors", number(row, "ERRORS"), "lastErrorAt", instant(row, "LAST_ERROR_TIME")));
            recent = found;
        } catch (final Exception e) {
            // The count of a busy day can take too long: the list then says nothing about errors.
        }
        final var facts = new HostFacts(now, places, recent);
        hostFacts = facts;
        return facts;
    }

    /** The errors of the last 24 hours of a host of the list, 0 when none were counted. */
    private static long errorsOf(final HostFacts facts, final Map<String, Object> row) {
        final var recent = facts.recent() == null ? null : facts.recent().get(String.valueOf(number(row, "HOST_ID")));
        return recent != null && recent.get("errors") instanceof Number errors ? errors.longValue() : 0L;
    }

    /**
     * The hosts the caller may open in the Monitor, a page at a time: the same rule as the host properties, so a host
     * that is listed has its address shown. Hosts without a location are listed too, with no coordinates.
     */
    private Map<String, Object> hostList(final Caller caller, final Map<String, Object> args) {
        final var limit = number(args, "limit", 50, 1, HOST_PAGE_MAX);
        final var offset = number(args, "offset", 0, 0, 100_000);
        final var located = triState(args, "hasLocation");
        final var failing = triState(args, "withErrors") == 1;
        final var values = new HashMap<String, Object>();
        values.put("search", search(args, "search"));
        values.put("type", code(args, "type", "[A-Za-z]{1,32}"));
        values.put("network", search(args, "network"));
        values.put("enabled", enabled(args));
        values.put("limit", HOST_CANDIDATES);
        return unavailable(() -> {
            final var rows = openHosts(caller.subject(), values);
            final var facts = hostFacts();
            var source = rows;
            if (failing) {
                // Only the hosts with errors in the last 24 hours, the worst first: from the counts already made for
                // the whole list, so this costs nothing more. Without the counts, the filter cannot be applied.
                if (facts.recent() == null)
                    throw new ApiException(Error.UNAVAILABLE);
                source = rows.stream().filter(row -> errorsOf(facts, row) > 0)
                        .sorted(java.util.Comparator.comparingLong((Map<String, Object> row) -> errorsOf(facts, row))
                                .reversed())
                        .toList();
            }
            final var items = new ArrayList<Map<String, Object>>();
            var skipped = 0;
            var more = false;
            for (final var row : source) {
                final var id = String.valueOf(number(row, "HOST_ID"));
                final var place = facts.places().get(id);
                if (located >= 0 && (place != null) != (located == 1))
                    continue;
                if (skipped < offset) {
                    skipped++;
                    continue;
                }
                if (items.size() == limit) {
                    more = true;
                    break;
                }
                final var host = new LinkedHashMap<String, Object>();
                host.put("hostId", id);
                host.put("name", text(row.get("HOS_NICKNAME"), 64));
                host.put("type", text(row.get("HOS_TYPE"), 32));
                host.put("enabled", flag(row, "HOS_ACTIVE"));
                host.put("address", text(row.get("HOS_HOST"), 255));
                host.put("network", text(row.get("HOS_NETWORK_NAME"), 128));
                host.put("transferMethod", text(row.get("TME_NAME"), 128));
                host.put("cloud", place == null || place.cloud() == null || place.cloud().isBlank() ? null
                        : text(place.cloud(), 64));
                host.put("comment", block(row.get("HOS_COMMENT"), 200));
                host.put("destinations", count(row, "DESTINATIONS"));
                host.put("latitude", place == null ? null : place.lat());
                host.put("longitude", place == null ? null : place.lon());
                host.put("place", place == null ? null : text(place.geo(), 200));
                final var recent = facts.recent() == null ? null
                        : facts.recent().getOrDefault(id,
                                fields("historyEntries", 0L, "errors", 0L, "lastErrorAt", null));
                host.put("last24Hours", recent);
                items.add(host);
            }
            final var body = new LinkedHashMap<String, Object>(
                    fields("items", items, "offset", offset, "limit", limit, "hasMore", more));
            body.put("note", "The hosts the user may open in the Monitor, by name; a host the user may not open is not "
                    + "listed. latitude, longitude and place are those of the Monitor's host map and are null for a "
                    + "host without a known location. last24Hours counts the history entries of the host over all "
                    + "destinations, and is null when the count could not be made in time. destinations is the "
                    + "number of destinations the host is allocated to. Use hasLocation to list only the hosts "
                    + "that can be put on a map, and withErrors=true to list only the hosts that had errors in the "
                    + "last 24 hours, the worst first.");
            return observed(body);
        });
    }

    private Map<String, Object> transferGroups(final Caller caller, final Map<String, Object> args) {
        requirePath(caller, PAGE_TRANSFER_GROUPS);
        final var filters = new HashMap<String, Object>();
        filters.put("search", search(args, "search"));
        filters.put("enabled", enabled(args));
        final var withDisk = triState(args, "disk") != 0 && permitted(caller, PAGE_DISK_USAGE);
        final var body = new LinkedHashMap<String, Object>(page(args, "getOperationalTransferGroups", filters, row -> {
            final var names = text(row.get("MOVER_NAMES"), 1000);
            final var group = text(row.get("TRG_NAME"), 32);
            final var item = fields("name", group, "comment", block(row.get("TRG_COMMENT"), 200), "enabled",
                    flag(row, "TRG_ACTIVE"), "replicate", flag(row, "TRG_REPLICATE"), "filter", flag(row, "TRG_FILTER"),
                    "backup", flag(row, "TRG_BACKUP"), "volumeCount", count(row, "TRG_VOLUME_COUNT"),
                    "minFilteringCount", count(row, "TRG_MIN_FILTERING_COUNT"), "minReplicationCount",
                    count(row, "TRG_MIN_REPLICATION_COUNT"), "cluster", text(row.get("TRG_CLUSTER_NAME"), 32),
                    "clusterWeight", count(row, "TRG_CLUSTER_WEIGHT"), "movers", count(row, "MOVERS"), "moversEnabled",
                    count(row, "MOVERS_ENABLED"), "moverNames", names == null ? List.of() : List.of(names.split(",")));
            if (withDisk)
                item.put("volumes", volumesOf(group));
            return item;
        }));
        body.put("note", "The Transfer Groups as the Monitor's Transfer Groups page shows them: a group distributes "
                + "the data files over its Data Movers. replicate, filter and backup are the group's roles; "
                + "minFilteringCount and minReplicationCount are the numbers of Movers a file needs for them. "
                + (withDisk ? "volumes gives, for each storage volume of the group, the bytes used, the total and the "
                        + "percentage used, as last seen by the Master (null when it has no value for the group). "
                        : "")
                + "Use the Movers tool for the Movers of a group.");
        return observed(body);
    }

    private boolean permitted(final Caller caller, final String path) {
        try {
            return backend.permitted(caller.subject(), path);
        } catch (final Exception e) {
            return false;
        }
    }

    private List<Map<String, Object>> volumesOf(final String group) {
        try {
            final var rows = backend.volumes(group).get(group);
            if (rows == null)
                return null;
            final var result = new ArrayList<Map<String, Object>>();
            for (var i = 0; i < rows.length; i++) {
                final var used = rows[i][0];
                final var total = rows[i][1];
                result.add(fields("volume", i, "usedBytes", used, "totalBytes", total, "percentUsed",
                        total > 0 ? Math.round(1000.0 * used / total) / 10.0 : null));
            }
            return result;
        } catch (final Exception e) {
            return null;
        }
    }

    private static String user(final Map<String, Object> args) {
        if (!(args.get("user") instanceof String value) || !value.matches("[A-Za-z0-9_][A-Za-z0-9_.@+=-]{0,127}"))
            throw new ApiException(Error.INVALID_ARGUMENT);
        return value;
    }

    private String today() {
        return java.time.LocalDate.ofInstant(clock.instant(), java.time.ZoneOffset.UTC).toString();
    }

    private String firstDay(final int days) {
        return java.time.LocalDate.ofInstant(clock.instant(), java.time.ZoneOffset.UTC).minusDays(days - 1L).toString();
    }

    private static double mbps(final long bytes, final long duration) {
        return Math.round(ecmwf.common.text.Format.getMBitsPerSeconds(bytes, duration) * 100.0) / 100.0;
    }

    /**
     * Compares the latest complete day with the average of the days before it: a hint, not a verdict. Today is left out
     * because it is not over. {@code dates} and {@code values} are newest first.
     */
    /** Says in words what an open section holds, so that an empty one is not taken for a refusal. */
    private static void describe(final Map<String, Object> section, final int daysWithTraffic, final int period,
            final Map<String, Object> trend) {
        section.put("summary", daysWithTraffic == 0
                ? "Open to this user. No traffic was recorded in the last " + period + " days."
                : "Open to this user. Traffic was recorded on " + daysWithTraffic + " of the last " + period
                        + " days.");
        if (trend == null)
            section.put("trendNote", "No trend: it needs at least 4 days with traffic and earlier days to compare "
                    + "with. This is not a lack of access.");
    }

    private Map<String, Object> trend(final List<String> dates, final List<Long> values) {
        final var start = !dates.isEmpty() && today().equals(dates.getFirst()) ? 1 : 0;
        if (dates.size() - start < 4)
            return null;
        final var previous = values.subList(start + 1, Math.min(values.size(), start + 8));
        final var average = previous.stream().mapToLong(Long::longValue).average().orElse(0);
        if (average <= 0)
            return null;
        final var latest = values.get(start);
        final var change = Math.round((latest - average) / average * 100.0);
        final var result = new LinkedHashMap<String, Object>();
        result.put("day", dates.get(start));
        result.put("bytes", latest);
        result.put("averageBytesOfPreviousDays", Math.round(average));
        result.put("previousDays", previous.size());
        result.put("changePercent", change);
        result.put("assessment", change <= -50 ? "much lower than the previous days"
                : change >= 100 ? "much higher than the previous days" : "within the usual range");
        return result;
    }

    private Map<String, Object> destinationTraffic(final String destination, final Map<String, Object> args) {
        final var days = number(args, "days", 30, 1, 365);
        requireDestination(destination);
        return unavailable(() -> {
            final var rows = backend.rows("getOperationalDestinationTraffic",
                    Map.of("destination", destination, "since", firstDay(days), "limit", days));
            final var items = new ArrayList<Map<String, Object>>();
            final var dates = new ArrayList<String>();
            final var bytes = new ArrayList<Long>();
            for (final var row : rows) {
                final var item = new LinkedHashMap<String, Object>();
                item.put("date", text(row.get("DAY"), 10));
                item.put("bytes", number(row, "BYTES"));
                item.put("files", number(row, "FILES"));
                item.put("rateMbps", mbps(number(row, "BYTES"), number(row, "DURATION")));
                items.add(item);
                dates.add(String.valueOf(item.get("date")));
                bytes.add(number(row, "BYTES"));
            }
            final var body = new LinkedHashMap<String, Object>();
            body.put("destination", destination);
            body.put("days", days);
            body.put("traffic", items);
            body.put("trend", trend(dates, bytes));
            body.put("note", "Newest day first; a day without transfers has no entry. rateMbps is the average "
                    + "transfer rate while transferring, not the volume over the day. The trend compares the latest "
                    + "complete day with the average of the days before it.");
            return observed(body);
        });
    }

    private List<Map<String, Object>> portalItems(final List<Map<String, Object>> rows, final List<String> dates,
            final List<Long> totals) {
        final var items = new ArrayList<Map<String, Object>>();
        for (final var row : rows) {
            final var item = new LinkedHashMap<String, Object>();
            item.put("date", text(row.get("DAY"), 10));
            item.put("connections", number(row, "CONNECTIONS"));
            item.put("denials", number(row, "DENIALS"));
            item.put("bytesIn", number(row, "BYTES_IN"));
            item.put("bytesOut", number(row, "BYTES_OUT"));
            item.put("rateInMbps", mbps(number(row, "BYTES_IN"), number(row, "DURATION_IN")));
            item.put("rateOutMbps", mbps(number(row, "BYTES_OUT"), number(row, "DURATION_OUT")));
            items.add(item);
            dates.add(String.valueOf(item.get("date")));
            totals.add(number(row, "BYTES_IN") + number(row, "BYTES_OUT"));
        }
        return items;
    }

    private static final String PORTAL_NOTE = "Newest day first. bytesIn is what users uploaded to the Data Portal, "
            + "bytesOut what they downloaded; denials are refused access attempts. The trend compares the latest "
            + "complete day (uploads plus downloads) with the average of the days before it.";

    private Map<String, Object> portalTraffic(final Caller caller, final Map<String, Object> args) {
        final var user = user(args);
        final var days = number(args, "days", 30, 1, 365);
        try {
            if (!backend.permitted(caller.subject(), "/do/user/incoming/portaltraffic/" + user))
                throw new ApiException(Error.FORBIDDEN);
        } catch (final ApiException e) {
            throw e;
        } catch (final Exception e) {
            throw new ApiException(Error.UNAVAILABLE);
        }
        return unavailable(() -> {
            if (backend.rows("getOperationalDataUser", Map.of("user", user)).isEmpty())
                throw new ApiException(Error.NOT_FOUND);
            final var dates = new ArrayList<String>();
            final var totals = new ArrayList<Long>();
            final var items = portalItems(backend.rows("getOperationalPortalTraffic",
                    Map.of("user", user, "since", firstDay(days), "limit", days)), dates, totals);
            final var body = new LinkedHashMap<String, Object>();
            body.put("user", user);
            body.put("days", days);
            body.put("traffic", items);
            body.put("trend", trend(dates, totals));
            body.put("note", PORTAL_NOTE);
            return observed(body);
        });
    }

    private Map<String, Object> globalTraffic(final Caller caller, final Map<String, Object> args) {
        final var days = number(args, "days", 14, 1, 90);
        final boolean rates;
        final boolean portal;
        try {
            rates = backend.permitted(caller.subject(), PAGE_DATA_RATES);
            portal = backend.permitted(caller.subject(), PAGE_PORTAL_TRAFFIC);
        } catch (final Exception e) {
            throw new ApiException(Error.UNAVAILABLE);
        }
        if (!rates && !portal)
            throw new ApiException(Error.FORBIDDEN);
        return unavailable(() -> {
            final var body = new LinkedHashMap<String, Object>();
            final var notOpen = new ArrayList<String>();
            body.put("days", days);
            if (rates) {
                final var items = new ArrayList<Map<String, Object>>();
                final var dates = new ArrayList<String>();
                final var bytes = new ArrayList<Long>();
                for (final var row : backend.rows("getOperationalGlobalTraffic",
                        Map.of("since", firstDay(days), "limit", days))) {
                    final var item = new LinkedHashMap<String, Object>();
                    item.put("date", text(row.get("DAY"), 10));
                    item.put("bytes", number(row, "BYTES"));
                    item.put("files", number(row, "FILES"));
                    item.put("rateMbps", mbps(number(row, "BYTES"), number(row, "DURATION")));
                    items.add(item);
                    dates.add(String.valueOf(item.get("date")));
                    bytes.add(number(row, "BYTES"));
                }
                final var section = new LinkedHashMap<String, Object>();
                section.put("days", items);
                final var trend = trend(dates, bytes);
                section.put("trend", trend);
                describe(section, items.size(), days, trend);
                body.put("dissemination", section);
            } else {
                body.put("dissemination", null);
                notOpen.add("dissemination");
            }
            if (portal) {
                final var dates = new ArrayList<String>();
                final var totals = new ArrayList<Long>();
                final var items = portalItems(backend.rows("getOperationalGlobalPortalTraffic",
                        Map.of("since", firstDay(days), "limit", days)), dates, totals);
                final var section = new LinkedHashMap<String, Object>();
                section.put("days", items);
                final var trend = trend(dates, totals);
                section.put("trend", trend);
                describe(section, items.size(), days, trend);
                body.put("dataPortal", section);
            } else {
                body.put("dataPortal", null);
                notOpen.add("dataPortal");
            }
            body.put("sectionsNotOpen", notOpen);
            body.put("note", "Totals over every destination (dissemination) and every data user (Data Portal), as "
                    + "the Monitor's Data Rates and Portal Traffic pages. A section that is null (listed in "
                    + "sectionsNotOpen) is not open to this user. A section that is present with no days is open: "
                    + "nothing was recorded in the period, which is not a lack of access. Newest day first. "
                    + PORTAL_NOTE);
            return observed(body);
        });
    }

    private Map<String, Object> changes(final Caller caller, final String destination, final Map<String, Object> args) {
        final var days = number(args, "days", 30, 1, 365);
        final var limit = number(args, "limit", 20, 1, 50);
        requireDestination(destination);
        return unavailable(() -> {
            final var since = clock.instant().minus(Duration.ofDays(days)).toEpochMilli();
            final var rows = backend.rows("getOperationalChangeLog",
                    Map.of("destination", destination, "since", since, "limit", limit + 1));
            final var allowed = new HashMap<String, Boolean>();
            final var items = new ArrayList<Map<String, Object>>();
            var hidden = 0;
            for (final var row : rows.subList(0, Math.min(limit, rows.size()))) {
                if ("HOS_NAME".equals(row.get("CHL_KEY_NAME"))) {
                    // The change log of a host is part of the host's page: only for those who may open it.
                    final var id = String.valueOf(row.get("CHL_KEY_VALUE"));
                    if (!allowed.computeIfAbsent(id, key -> {
                        try {
                            return backend.permitted(caller.subject(), "/do/transfer/host/" + key);
                        } catch (final Exception e) {
                            throw new ApiException(Error.UNAVAILABLE);
                        }
                    })) {
                        hidden++;
                        continue;
                    }
                }
                final var item = new LinkedHashMap<String, Object>();
                item.put("changeId", number(row, "CHL_ID"));
                item.put("at", instant(row, "CHL_TIME"));
                item.put("by", text(row.get("WEU_ID"), 32));
                item.putAll(OperationalChangeLog.describe((String) row.get("CHL_OLD_OBJECT"),
                        (String) row.get("CHL_NEW_OBJECT")));
                items.add(item);
            }
            final var body = new LinkedHashMap<String, Object>();
            body.put("destination", destination);
            body.put("days", days);
            body.put("changes", items);
            body.put("truncated", rows.size() > limit);
            body.put("entriesHiddenForHosts", hidden);
            body.put("note", "Newest first: changes to the destination, to its hosts (only the hosts the user may "
                    + "open in the Monitor) and the allocation, enabling or removal of its hosts. Passwords are never "
                    + "shown, only that they were modified; option values shown as ******** are hidden, so such an "
                    + "option appearing with ******** on both sides means its value changed. A script change is only "
                    + "reported as modified: read the current script with ecpds_get_host_properties.");
            return observed(body);
        });
    }

    private Map<String, Object> acquisition(final Caller caller, final String destination,
            final Map<String, Object> args) {
        final var limit = number(args, "limit", 20, 1, 100);
        requireDestination(destination);
        return unavailable(() -> {
            final var found = backend.rows("getOperationalAcquisition", Map.of("destination", destination));
            if (found.isEmpty())
                throw new ApiException(Error.NOT_FOUND);
            final var row = found.getFirst();
            final var body = new LinkedHashMap<String, Object>();
            body.put("destination", destination);
            body.put("acquisitionEnabled", flag(row, "DES_ACQUISITION"));
            if (row.get("HOST_ID") == null) {
                body.put("sourceHost", null);
                body.put("note", "The destination has no source host: nothing is acquired for it.");
                return observed(body);
            }
            final var id = number(row, "HOST_ID");
            final var readable = backend.permitted(caller.subject(), "/do/transfer/host/" + id);
            final var host = new LinkedHashMap<String, Object>();
            host.put("hostId", id);
            host.put("name", text(row.get("HOS_NICKNAME"), 64));
            host.put("type", text(row.get("HOS_TYPE"), 32));
            host.put("enabled", flag(row, "HOS_ACTIVE"));
            host.put("propertiesReadable", readable);
            body.put("sourceHost", host);
            if (!readable) {
                body.put("note", "The files acquired from the source host are shown only to users who may open the "
                        + "host in the Monitor.");
                return observed(body);
            }
            host.put("acquisitionFrequencySeconds", seconds(row, "HOS_ACQUISITION_FREQUENCY"));
            host.put("connectionCheck", fields("lastCheckAt", instant(row, "HST_CHECK_TIME"), "reachable",
                    row.get("HST_VALID") == null ? null : number(row, "HST_VALID") != 0));
            final var files = backend.rows("getOperationalAcquisitionFiles", Map.of("host", id, "limit", 100));
            final var now = clock.instant().toEpochMilli();
            var recentCount = 0L;
            var recentBytes = 0L;
            var recentDuration = 0L;
            final var items = new ArrayList<Map<String, Object>>();
            for (final var file : files) {
                final var at = number(file, "DAF_GET_TIME");
                if (at > 0 && now - at <= 86_400_000L) {
                    recentCount++;
                    recentBytes += number(file, "DAF_SIZE");
                    recentDuration += number(file, "DAF_GET_DURATION");
                }
                if (items.size() < limit) {
                    final var item = new LinkedHashMap<String, Object>();
                    item.put("fileId", number(file, "DAF_ID"));
                    item.put("name", text(file.get("DAF_ORIGINAL"), 256));
                    item.put("size", file.get("DAF_SIZE") == null ? null : number(file, "DAF_SIZE"));
                    item.put("productTime", instant(file, "DAF_TIME_BASE"));
                    item.put("acquiredAt", instant(file, "DAF_GET_TIME"));
                    item.put("dataMover", text(file.get("DAF_GET_HOST"), 32));
                    item.put("downloadSeconds",
                            file.get("DAF_GET_DURATION") == null ? null : number(file, "DAF_GET_DURATION") / 1000.0);
                    item.put("totalSeconds", file.get("DAF_GET_COMPLETE_DURATION") == null ? null
                            : number(file, "DAF_GET_COMPLETE_DURATION") / 1000.0);
                    item.put("transferGroup", text(file.get("TRG_NAME"), 32));
                    item.put("deleted", flag(file, "DAF_DELETED"));
                    items.add(item);
                }
            }
            final var latest = files.isEmpty() ? 0 : number(files.getFirst(), "DAF_GET_TIME");
            body.put("latestAcquiredAt", latest > 0 ? Instant.ofEpochMilli(latest).toString() : null);
            body.put("secondsSinceLatest", latest > 0 && latest <= now ? (now - latest) / 1000 : null);
            body.put("last24Hours",
                    fields("files", recentCount, "bytes", recentBytes, "averageDownloadSeconds",
                            recentCount == 0 ? null : Math.round(recentDuration / (double) recentCount) / 1000.0,
                            "among", "the latest " + Math.min(files.size(), 100) + " files acquired from this host"));
            body.put("recentFiles", items);
            body.put("note", "Files fetched from the source host, newest first (a source host may serve several "
                    + "destinations). If nothing recent was acquired, compare secondsSinceLatest with the "
                    + "acquisitionFrequencySeconds and check the host with ecpds_get_hosts and ecpds_get_host_properties.");
            return observed(body);
        });
    }

    private Map<String, Object> dataUser(final Caller caller, final Map<String, Object> args) {
        final var user = user(args);
        final boolean traffic;
        try {
            if (!backend.permitted(caller.subject(), "/do/user/incoming/" + user))
                throw new ApiException(Error.FORBIDDEN);
            traffic = backend.permitted(caller.subject(), "/do/user/incoming/portaltraffic/" + user);
        } catch (final ApiException e) {
            throw e;
        } catch (final Exception e) {
            throw new ApiException(Error.UNAVAILABLE);
        }
        return unavailable(() -> {
            final var found = backend.rows("getOperationalDataUser", Map.of("user", user));
            if (found.isEmpty())
                throw new ApiException(Error.NOT_FOUND);
            final var row = found.getFirst();
            final var body = new LinkedHashMap<String, Object>();
            body.put("user", user);
            body.put("enabled", flag(row, "INU_ACTIVE"));
            body.put("comment", block(row.get("INU_COMMENT"), 500));
            body.put("country", text(row.get("COU_ISO"), 2));
            body.put("portalService", text(row.get("INU_PORTAL_SERVICE"), 16));
            body.put("lastLoginAt", instant(row, "INU_LAST_LOGIN"));
            body.put("lastLoginFrom", text(row.get("INU_LAST_LOGIN_HOST"), 128));
            final var destinations = backend.rows("getOperationalDataUserDestinations", Map.of("user", user));
            final var names = new ArrayList<Map<String, Object>>();
            for (final var destination : destinations.subList(0, Math.min(100, destinations.size())))
                names.add(fields("destination", text(destination.get("DES_NAME"), 64), "enabled",
                        flag(destination, "DES_ACTIVE"), "schedulerStatus", text(destination.get("STA_CODE"), 8)));
            body.put("destinations", names);
            body.put("destinationsTruncated", destinations.size() > 100);
            final var policies = backend.rows("getOperationalDataUserPolicies", Map.of("user", user));
            final var list = new ArrayList<Map<String, Object>>();
            for (final var policy : policies.subList(0, Math.min(50, policies.size())))
                list.add(fields("policy", text(policy.get("INP_ID"), 32), "enabled", flag(policy, "INP_ACTIVE"),
                        "comment", block(policy.get("INP_COMMENT"), 300)));
            body.put("policies", list);
            final var permissions = backend.rows("getOperationalDataUserPermissions", Map.of("user", user));
            final var operations = new ArrayList<String>();
            for (final var permission : permissions.subList(0, Math.min(100, permissions.size())))
                operations.add(text(permission.get("OPE_NAME"), 128));
            body.put("permissions", operations);
            if (traffic) {
                var connections = 0L;
                var denials = 0L;
                var in = 0L;
                var out = 0L;
                for (final var day : backend.rows("getOperationalPortalTraffic",
                        Map.of("user", user, "since", firstDay(7), "limit", 7))) {
                    connections += number(day, "CONNECTIONS");
                    denials += number(day, "DENIALS");
                    in += number(day, "BYTES_IN");
                    out += number(day, "BYTES_OUT");
                }
                body.put("portalLast7Days",
                        fields("connections", connections, "denials", denials, "bytesIn", in, "bytesOut", out));
            } else
                body.put("portalLast7Days", null);
            body.put("note",
                    "Passwords, keys and secrets of a data user are never shown. portalLast7Days is null "
                            + "if the user may not open the Portal Traffic page of this data user; for more days use "
                            + "ecpds_get_portal_traffic.");
            return observed(body);
        });
    }

    private Map<String, Object> queue(final String destination) {
        requireDestination(destination);
        return unavailable(() -> {
            final var now = clock.instant();
            final var states = new ArrayList<Map<String, Object>>();
            long waiting = 0;
            String oldestDue = null;
            for (final var row : backend.rows("getOperationalQueue", Map.of("destination", destination))) {
                final var code = String.valueOf(row.get("STA_CODE"));
                final var state = new LinkedHashMap<String, Object>();
                state.put("status", code);
                state.put("label", STATUS_LABELS.getOrDefault(code, code));
                state.put("transfers", number(row, "N"));
                state.put("bytes", number(row, "BYTES"));
                state.put("oldestScheduledAt", instant(row, "OLDEST"));
                states.add(state);
                if ("WAIT".equals(code)) {
                    waiting = number(row, "N");
                    final var oldest = number(row, "OLDEST");
                    if (oldest > 0 && oldest <= now.toEpochMilli())
                        oldestDue = Duration.ofMillis(now.toEpochMilli() - oldest).toSeconds() + "";
                }
            }
            final var since = now.minus(Duration.ofHours(24)).toEpochMilli();
            final var done = backend.rows("getOperationalQueueDone",
                    Map.of("destination", destination, "since", since));
            final var finished = new LinkedHashMap<String, Object>();
            finished.put("meaning", "Done transfers that were scheduled during the last 24 hours");
            if (!done.isEmpty()) {
                finished.put("transfers", number(done.getFirst(), "N"));
                finished.put("bytes", number(done.getFirst(), "BYTES"));
                finished.put("latestFinishedAt", instant(done.getFirst(), "LATEST"));
            }
            final var body = new LinkedHashMap<String, Object>();
            body.put("destination", destination);
            body.put("queued", waiting);
            body.put("oldestDueQueuedSeconds", oldestDue == null ? null : Long.parseLong(oldestDue));
            body.put("statuses", states);
            body.put("doneLast24Hours", finished);
            body.put("note",
                    "Counts cover the transfers that are not final, whatever their age, plus the Done window.");
            return observed(body);
        });
    }

    private Map<String, Object> transfers(final Caller caller, final String destination,
            final Map<String, Object> args) {
        final var now = clock.instant();
        final Instant from;
        final Instant until;
        try {
            from = Instant.parse((String) args.get("from"));
            until = Instant.parse((String) args.get("until"));
        } catch (final RuntimeException e) {
            throw new ApiException(Error.INVALID_ARGUMENT);
        }
        final var target = args.get("target") == null ? "" : args.get("target");
        final var status = args.get("status") == null ? "" : args.get("status");
        final var limitValue = args.get("limit");
        if (!from.isBefore(until) || Duration.between(from, until).compareTo(MAX_SEARCH_WINDOW) > 0
                || from.isBefore(now.minus(MAX_SEARCH_AGE)) || until.isAfter(now.plus(Duration.ofDays(1)))
                || !(target instanceof String targetText) || !targetText.matches("[A-Za-z0-9._/@=+,:~ -]{0,128}")
                || !(status instanceof String statusText)
                || !(statusText.isEmpty() || STATUS_LABELS.containsKey(statusText))
                || !(limitValue instanceof Number limitNumber) || limitNumber.intValue() < 1
                || limitNumber.intValue() > MAX_SEARCH_PAGE)
            throw new ApiException(Error.INVALID_ARGUMENT);
        final var limit = limitNumber.intValue();
        final var cursor = args.get("cursor") instanceof String c ? c : null;
        final var after = searchPosition(destination, from, until, targetText, statusText, cursor);
        requireDestination(destination);
        final var detail = mayReadProblems(caller, destination);
        return unavailable(() -> {
            final var values = new HashMap<String, Object>();
            values.put("destination", destination);
            values.put("from", from.toEpochMilli());
            values.put("until", until.toEpochMilli());
            values.put("target", targetText);
            values.put("status", statusText);
            values.put("beforeTime", after[0]);
            values.put("beforeId", after[1]);
            values.put("limit", limit + 1);
            final var rows = backend.rows("getOperationalTransfers", values);
            if (rows.size() > limit + 1)
                throw new ApiException(Error.UNAVAILABLE);
            final var truncated = rows.size() > limit;
            final var page = rows.subList(0, Math.min(limit, rows.size()));
            final var items = new ArrayList<Map<String, Object>>();
            for (final var row : page)
                items.add(transferItem(row, detail));
            final var body = new LinkedHashMap<String, Object>();
            body.put("destination", destination);
            body.put("from", from.toString());
            body.put("until", until.toString());
            body.put("windowIs", "product time of the transfer (the Monitor's date), not the delivery time");
            body.put("transfers", items);
            body.put("returned", items.size());
            if (truncated) {
                final var last = page.getLast();
                body.put("nextCursor", Base64.getUrlEncoder().withoutPadding()
                        .encodeToString((destination + "|" + from.toEpochMilli() + "|" + until.toEpochMilli() + "|"
                                + targetText.hashCode() + "|" + statusText + "|" + number(last, "DAT_TIME_BASE") + "|"
                                + number(last, "DAT_ID")).getBytes(StandardCharsets.UTF_8)));
            }
            body.put("truncated", truncated);
            body.put("commentsIncluded", detail);
            return observed(body);
        });
    }

    private static Map<String, Object> transferItem(final Map<String, Object> row, final boolean detail) {
        final var code = String.valueOf(row.get("STA_CODE"));
        final var item = new LinkedHashMap<String, Object>();
        item.put("transferId", number(row, "DAT_ID"));
        item.put("target", text(row.get("DAT_TARGET"), 256));
        item.put("status", code);
        item.put("statusLabel", STATUS_LABELS.getOrDefault(code, code));
        item.put("size", row.get("DAT_SIZE") == null ? null : number(row, "DAT_SIZE"));
        item.put("sent", number(row, "DAT_SENT"));
        item.put("productTime", instant(row, "DAT_TIME_BASE"));
        item.put("scheduledAt", instant(row, "DAT_SCHEDULED_TIME"));
        item.put("startedAt", instant(row, "DAT_START_TIME"));
        item.put("finishedAt", instant(row, "DAT_FINISH_TIME"));
        item.put("starts", number(row, "DAT_START_COUNT"));
        item.put("requeues", number(row, "DAT_REQUEUE_COUNT"));
        if (detail) {
            item.put("comment", text(row.get("DAT_COMMENT"), 200));
            item.put("userStatus", text(row.get("DAT_USER_STATUS"), 32));
        }
        return item;
    }

    private static long[] searchPosition(final String destination, final Instant from, final Instant until,
            final String target, final String status, final String cursor) {
        if (cursor == null || cursor.isEmpty())
            return new long[] { until.toEpochMilli(), Long.MAX_VALUE };
        try {
            if (cursor.length() > 512 || !cursor.matches("[A-Za-z0-9_-]+"))
                throw new IllegalArgumentException();
            final var fields = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8).split("\\|",
                    -1);
            if (fields.length != 7 || !destination.equals(fields[0]) || Long.parseLong(fields[1]) != from.toEpochMilli()
                    || Long.parseLong(fields[2]) != until.toEpochMilli()
                    || Integer.parseInt(fields[3]) != target.hashCode() || !status.equals(fields[4]))
                throw new IllegalArgumentException();
            final var time = Long.parseLong(fields[5]);
            final var id = Long.parseLong(fields[6]);
            if (time < from.toEpochMilli() || time >= until.toEpochMilli() || id <= 0)
                throw new IllegalArgumentException();
            return new long[] { time, id };
        } catch (final Exception e) {
            throw new ApiException(Error.INVALID_ARGUMENT);
        }
    }

    private Map<String, Object> transfer(final Caller caller, final String destination,
            final Map<String, Object> args) {
        if (!(args.get("transfer") instanceof Number id) || id.longValue() < 1 || id.doubleValue() != id.longValue())
            throw new ApiException(Error.INVALID_ARGUMENT);
        requireDestination(destination);
        final var detail = mayReadProblems(caller, destination);
        return unavailable(() -> {
            final var found = backend.rows("getOperationalTransfer",
                    Map.of("destination", destination, "transfer", id.longValue()));
            if (found.isEmpty())
                throw new ApiException(Error.NOT_FOUND);
            final var row = found.getFirst();
            final var item = transferItem(row, detail);
            item.put("queuedAt", instant(row, "DAT_QUEUE_TIME"));
            item.put("lastFailureAt", instant(row, "DAT_FAILED_TIME"));
            if (detail)
                item.put("host", text(row.get("HOS_NICKNAME"), 64));
            final var history = new ArrayList<Map<String, Object>>();
            final var rows = backend.rows("getOperationalTransferHistory",
                    Map.of("destination", destination, "transfer", id.longValue(), "limit", 51));
            for (final var entry : rows.subList(0, Math.min(50, rows.size()))) {
                final var code = String.valueOf(entry.get("STA_CODE"));
                final var step = new LinkedHashMap<String, Object>();
                step.put("at", instant(entry, "TRH_TIME"));
                step.put("status", code);
                step.put("statusLabel", STATUS_LABELS.getOrDefault(code, code));
                step.put("sent", number(entry, "TRH_SENT"));
                step.put("error", number(entry, "TRH_ERROR") != 0);
                if (detail) {
                    step.put("host", text(entry.get("HOS_NICKNAME"), 64));
                    step.put("server", text(entry.get("TRS_NAME"), 64));
                    step.put("comment", text(entry.get("TRH_COMMENT"), 200));
                }
                history.add(step);
            }
            final var body = new LinkedHashMap<String, Object>();
            body.put("destination", destination);
            body.put("transfer", item);
            body.put("history", history);
            body.put("historyTruncated", rows.size() > 50);
            body.put("historyOrder", "newest first");
            body.put("commentsIncluded", detail);
            return observed(body);
        });
    }

    private Map<String, Object> hosts(final String destination) {
        requireDestination(destination);
        return unavailable(() -> {
            final var now = clock.instant();
            final var values = new HashMap<String, Object>();
            values.put("destination", destination);
            values.put("since", now.minus(Duration.ofHours(24)).toEpochMilli());
            values.put("sinceError", now.minus(Duration.ofDays(7)).toEpochMilli());
            final var items = new ArrayList<Map<String, Object>>();
            for (final var row : backend.rows("getOperationalHosts", values)) {
                final var host = new LinkedHashMap<String, Object>();
                host.put("priority", number(row, "ASO_PRIORITY"));
                host.put("hostId", number(row, "HOST_ID"));
                host.put("name", text(row.get("HOS_NICKNAME"), 64));
                host.put("type", text(row.get("HOS_TYPE"), 32));
                host.put("enabled", number(row, "HOS_ACTIVE") != 0);
                final var check = new LinkedHashMap<String, Object>();
                check.put("lastCheckAt", instant(row, "HST_CHECK_TIME"));
                check.put("reachable", row.get("HST_VALID") == null ? null : number(row, "HST_VALID") != 0);
                host.put("connectionCheck", check);
                final var recent = new LinkedHashMap<String, Object>();
                recent.put("historyEntries", number(row, "ENTRIES"));
                recent.put("errors", number(row, "ERRORS"));
                recent.put("lastErrorAt", instant(row, "LAST_ERROR_TIME"));
                host.put("last24Hours", recent);
                host.put("lastError", text(row.get("LAST_ERROR"), 200));
                items.add(host);
            }
            final var body = new LinkedHashMap<String, Object>();
            body.put("destination", destination);
            body.put("hosts", items);
            body.put("note", "Hosts in order of priority; errors are history entries flagged as errors. "
                    + "Addresses, logins and options are in the host properties; lastError looks back seven days.");
            return observed(body);
        });
    }

    /** The longest period the failure analysis covers. */
    private static final Duration MAX_ANALYSIS_WINDOW = Duration.ofDays(3);

    /** A host or a server needs this many history entries before its error ratio is called anything. */
    private static final long ANALYSIS_MINIMUM_ENTRIES = 5;

    /** Accumulates the history entries of a host over the window. */
    private static final class HostTally {
        String name;
        long entries;
        long errors;
        long done;
        long firstError;
        long lastError;
        long lastDone;
    }

    /** Accumulates the entries of an error text, after the parts that vary have been replaced. */
    private static final class PatternTally {
        String example;
        long exampleErrors;
        long errors;
        long first = Long.MAX_VALUE;
        long last;
        final java.util.Set<String> hosts = new java.util.LinkedHashSet<>();
    }

    /**
     * Replaces what changes from one error to the next (numbers, addresses, paths, identifiers) so that the same error
     * with another file or port is counted once.
     */
    static String errorPattern(final Object comment) {
        final var clean = text(comment, 400);
        if (clean == null)
            return "(no comment)";
        final var pattern = clean.replaceAll("(?i)\\b[0-9a-f]{8,}\\b", "<id>")
                .replaceAll("\\b\\d{1,3}(\\.\\d{1,3}){3}\\b", "<ip>").replaceAll("(?<![\\w])/[\\w./@+=~,-]+", "<path>")
                .replaceAll("\\d+", "#").replaceAll("\\s+", " ");
        return pattern.length() > 160 ? pattern.substring(0, 159) + "…" : pattern;
    }

    private static String percent(final long part, final long whole) {
        return whole <= 0 ? "0%" : Math.round(100.0 * part / whole) + "%";
    }

    /**
     * Analyses the failures of a destination over a period (the last 24 hours unless given, at most 3 days): where they
     * are, when they started, what the error texts are and whether one transfer server stands out. It states what the
     * history shows and never a cause.
     */
    private Map<String, Object> deliveryTrace(final String destination, final Map<String, Object> args) {
        requireDestination(destination);
        final var window = eventWindow(args, MAX_ANALYSIS_WINDOW);
        final var hostName = args.get("host") instanceof String host ? host.trim() : null;
        if (args.get("host") != null && (hostName == null || !hostName.matches("[\\p{L}\\p{N}_.:@=+ -]{1,64}")))
            throw new ApiException(Error.INVALID_ARGUMENT);
        final long transferId;
        final int limit;
        try {
            transferId = args.get("transfer") == null ? 0 : Long.parseLong(String.valueOf(args.get("transfer")));
            limit = args.get("limit") == null ? 3 : Integer.parseInt(String.valueOf(args.get("limit")));
        } catch (final NumberFormatException e) {
            throw new ApiException(Error.INVALID_ARGUMENT);
        }
        if (transferId < 0 || limit < 1 || limit > 10)
            throw new ApiException(Error.INVALID_ARGUMENT);
        return unavailable(() -> {
            final var values = new HashMap<String, Object>();
            values.put("destination", destination);
            values.put("from", window.from().toEpochMilli());
            values.put("until", window.until().toEpochMilli());
            values.put("transferId", transferId);
            values.put("host", hostName == null ? "" : hostName);
            final var traces = new ArrayList<Map<String, Object>>();
            for (final var row : backend.rows("getOperationalDeliveryTraces", values)) {
                if (traces.size() >= limit)
                    break;
                final var item = new LinkedHashMap<String, Object>();
                item.put("at", instant(row, "TRT_TIME"));
                item.put("transfer", number(row, "DAT_ID"));
                item.put("host", text(row.get("HOS_NICKNAME"), 64));
                item.put("server", text(row.get("TRS_NAME"), 64));
                item.put("protocol", text(row.get("TRT_PROTOCOL"), 16));
                item.put("failed", number(row, "TRT_ERROR") != 0);
                item.put("trace", block(row.get("TRT_TEXT"), 6000));
                traces.add(item);
            }
            final var body = new LinkedHashMap<String, Object>();
            body.put("destination", destination);
            body.put("from", window.from().toString());
            body.put("until", window.until().toString());
            body.put("traces", traces);
            body.put("limitations", List.of(
                    "A trace is what the transfer module reported during one attempt: the lines of the protocol "
                            + "library (versions, algorithms, authentication methods), the steps with the time in "
                            + "milliseconds since the start, how it ended and the socket statistics. Only the first "
                            + "and the last lines are kept when it is long.",
                    "Traces are recorded for the failed attempts (host option ectrans.trace: off, failures, all) "
                            + "and kept 14 days. Only the SFTP, FTP, FTPS, S3, HTTP, WebDAV, GCS, Azure, FDB, Exec and ECauth modules record one.",
                    "It never holds a password or a key. Compare it with ecpds_get_host_properties to see which "
                            + "option explains it."));
            if (traces.isEmpty())
                body.put("observation", "NO_TRACE_RECORDED");
            return observed(body);
        });
    }

    private Map<String, Object> failureAnalysis(final String destination, final Map<String, Object> args) {
        requireDestination(destination);
        final var window = eventWindow(args, MAX_ANALYSIS_WINDOW);
        final var focusName = args.get("host") instanceof String host ? host.trim() : null;
        if (args.get("host") != null && (focusName == null || !focusName.matches("[\\p{L}\\p{N}_.:@=+ -]{1,64}")))
            throw new ApiException(Error.INVALID_ARGUMENT);
        return unavailable(() -> {
            final var values = new HashMap<String, Object>();
            values.put("destination", destination);
            values.put("from", window.from().toEpochMilli());
            values.put("until", window.until().toEpochMilli());
            // Per host and hour: the whole window is read once.
            final var hosts = new java.util.TreeMap<Long, HostTally>();
            final var hours = new java.util.TreeMap<Long, long[]>();
            long focusId = 0;
            final var rows = backend.rows("getOperationalFailureHosts", values);
            for (final var row : rows) {
                final var id = row.get("HOST_ID") instanceof Number value ? value.longValue() : -1L;
                final var tally = hosts.computeIfAbsent(id, k -> new HostTally());
                if (tally.name == null)
                    tally.name = id < 0 ? null : text(row.get("HOS_NICKNAME"), 64);
                tally.entries += number(row, "ENTRIES");
                tally.errors += number(row, "ERRORS");
                tally.done += number(row, "DONE_ENTRIES");
                final var firstError = number(row, "FIRST_ERROR");
                if (firstError > 0 && (tally.firstError == 0 || firstError < tally.firstError))
                    tally.firstError = firstError;
                tally.lastError = Math.max(tally.lastError, number(row, "LAST_ERROR"));
                tally.lastDone = Math.max(tally.lastDone, number(row, "LAST_DONE"));
            }
            if (focusName != null) {
                for (final var entry : hosts.entrySet()) {
                    if (focusName.equalsIgnoreCase(entry.getValue().name))
                        focusId = entry.getKey();
                }
                if (focusId == 0)
                    throw new ApiException(Error.NOT_FOUND);
            }
            for (final var row : rows) {
                final var id = row.get("HOST_ID") instanceof Number value ? value.longValue() : -1L;
                if (focusId != 0 && id != focusId)
                    continue;
                final var hour = hours.computeIfAbsent(number(row, "HOUR_BUCKET"), k -> new long[3]);
                hour[0] += number(row, "ENTRIES");
                hour[1] += number(row, "ERRORS");
                hour[2] += number(row, "DONE_ENTRIES");
            }
            long totalEntries = 0;
            long totalErrors = 0;
            for (final var entry : hosts.entrySet()) {
                if (focusId != 0 && entry.getKey() != focusId)
                    continue;
                totalEntries += entry.getValue().entries;
                totalErrors += entry.getValue().errors;
            }
            values.put("hostId", focusId);
            // The error texts, merged once what varies is replaced.
            final var patterns = new HashMap<String, PatternTally>();
            long coveredErrors = 0;
            if (totalErrors > 0) {
                final var names = new HashMap<Long, String>();
                hosts.forEach((id, tally) -> names.put(id, tally.name));
                for (final var row : backend.rows("getOperationalFailurePatterns", values)) {
                    final var tally = patterns.computeIfAbsent(errorPattern(row.get("COMMENT")),
                            k -> new PatternTally());
                    final var errors = number(row, "ERRORS");
                    coveredErrors += errors;
                    tally.errors += errors;
                    if (errors > tally.exampleErrors) {
                        tally.exampleErrors = errors;
                        tally.example = text(row.get("EXAMPLE"), 200);
                    }
                    final var first = number(row, "FIRST_AT");
                    if (first > 0)
                        tally.first = Math.min(tally.first, first);
                    tally.last = Math.max(tally.last, number(row, "LAST_AT"));
                    final var name = row.get("HOST_ID") instanceof Number value ? names.get(value.longValue()) : null;
                    if (name != null && tally.hosts.size() < 5)
                        tally.hosts.add(name);
                }
            }
            final var servers = new ArrayList<Map<String, Object>>();
            long serverEntries = 0;
            long serverRecorded = 0;
            final var serverRows = backend.rows("getOperationalFailureServers", values);
            for (final var row : serverRows) {
                serverEntries += number(row, "ENTRIES");
                serverRecorded += number(row, "RECORDED");
            }
            for (final var row : serverRows) {
                final var server = new LinkedHashMap<String, Object>();
                server.put("server", text(row.get("SERVER"), 64));
                server.put("historyEntries", number(row, "ENTRIES"));
                server.put("errors", number(row, "ERRORS"));
                server.put("deliveries", number(row, "DONE_ENTRIES"));
                servers.add(server);
            }
            servers.sort((x, y) -> Long.compare((Long) y.get("errors"), (Long) x.get("errors")));
            final var observations = new ArrayList<Map<String, Object>>();
            if (totalErrors == 0) {
                observations.add(Map.of("code", "NO_ERRORS_RECORDED", "text",
                        "No history entry is flagged as an error in this period"
                                + (focusName != null ? " for host " + focusName : "") + "."));
            }
            final var hostItems = new ArrayList<Map<String, Object>>();
            final var sorted = new ArrayList<Map.Entry<Long, HostTally>>(hosts.entrySet());
            sorted.sort((x, y) -> Long.compare(y.getValue().errors, x.getValue().errors));
            long hostsWithEntries = 0;
            long hostsFailing = 0;
            for (final var entry : sorted) {
                final var tally = entry.getValue();
                if (entry.getKey() < 0 || tally.name == null)
                    continue;
                final var host = new LinkedHashMap<String, Object>();
                host.put("name", tally.name);
                host.put("historyEntries", tally.entries);
                host.put("errors", tally.errors);
                host.put("deliveries", tally.done);
                host.put("errorRatio", percent(tally.errors, tally.entries));
                host.put("firstErrorAt",
                        tally.firstError > 0 ? Instant.ofEpochMilli(tally.firstError).toString() : null);
                host.put("lastErrorAt", tally.lastError > 0 ? Instant.ofEpochMilli(tally.lastError).toString() : null);
                host.put("lastDeliveryAt", tally.lastDone > 0 ? Instant.ofEpochMilli(tally.lastDone).toString() : null);
                final var state = tally.errors == 0 ? "NO_ERRORS" : tally.lastDone > tally.lastError
                        ? "DELIVERING_AFTER_LAST_ERROR" : "LAST_RECORDED_ERROR_AFTER_LAST_DELIVERY";
                host.put("state", state);
                if (hostItems.size() < 50)
                    hostItems.add(host);
                if (tally.entries >= ANALYSIS_MINIMUM_ENTRIES) {
                    hostsWithEntries++;
                    if (tally.errors * 2 >= tally.entries)
                        hostsFailing++;
                }
                if (tally.errors >= 3 && "LAST_RECORDED_ERROR_AFTER_LAST_DELIVERY".equals(state)) {
                    observations.add(Map.of("code", "HOST_NOT_DELIVERING_SINCE_LAST_ERROR", "text",
                            "Host " + tally.name + ": the last recorded error (" + Instant.ofEpochMilli(tally.lastError)
                                    + ") is after the last recorded delivery"
                                    + (tally.lastDone > 0 ? " (" + Instant.ofEpochMilli(tally.lastDone) + ")"
                                            : " (none in the period)")
                                    + "; first error " + Instant.ofEpochMilli(tally.firstError) + "."));
                }
            }
            if (focusId == 0 && sorted.size() > 1 && totalErrors >= ANALYSIS_MINIMUM_ENTRIES) {
                final var top = sorted.getFirst().getValue();
                if (top.name != null && top.errors * 10 >= totalErrors * 8) {
                    observations.add(Map.of("code", "ERRORS_CONCENTRATED_ON_ONE_HOST", "text",
                            "Host " + top.name + " holds " + top.errors + " of the " + totalErrors + " errors ("
                                    + percent(top.errors, totalErrors) + ")."));
                }
            }
            if (focusId == 0 && hostsWithEntries >= 2 && hostsFailing == hostsWithEntries) {
                observations.add(Map.of("code", "EVERY_HOST_AFFECTED", "text",
                        "Every host with at least " + ANALYSIS_MINIMUM_ENTRIES
                                + " history entries has errors on half or more of them; look at what the hosts share "
                                + "(the destination settings, the network, the transfer servers) before one host."));
            }
            final var patternItems = new ArrayList<Map<String, Object>>();
            final var patternList = new ArrayList<Map.Entry<String, PatternTally>>(patterns.entrySet());
            patternList.sort((x, y) -> Long.compare(y.getValue().errors, x.getValue().errors));
            for (final var entry : patternList) {
                if (patternItems.size() >= 10)
                    break;
                final var tally = entry.getValue();
                final var item = new LinkedHashMap<String, Object>();
                item.put("pattern", entry.getKey());
                item.put("example", tally.example);
                item.put("errors", tally.errors);
                item.put("share", percent(tally.errors, coveredErrors));
                item.put("hosts", new ArrayList<>(tally.hosts));
                item.put("firstAt",
                        tally.first == Long.MAX_VALUE ? null : Instant.ofEpochMilli(tally.first).toString());
                item.put("lastAt", tally.last > 0 ? Instant.ofEpochMilli(tally.last).toString() : null);
                patternItems.add(item);
            }
            if (!patternList.isEmpty() && coveredErrors > 0) {
                final var top = patternList.getFirst();
                if (patternList.size() > 1 && top.getValue().errors * 10 >= coveredErrors * 6) {
                    observations.add(Map.of("code", "ONE_ERROR_DOMINATES", "text", "\"" + top.getKey() + "\" is "
                            + percent(top.getValue().errors, coveredErrors) + " of the errors."));
                }
            }
            if (servers.size() > 1 && totalErrors >= ANALYSIS_MINIMUM_ENTRIES) {
                final var top = servers.getFirst();
                final var errors = (Long) top.get("errors");
                final var entries = (Long) top.get("historyEntries");
                if (errors * 10 >= totalErrors * 8 && entries * 10 <= serverEntries * 6) {
                    observations.add(Map.of("code", "ERRORS_CONCENTRATED_ON_ONE_SERVER", "text",
                            "Transfer server " + top.get("server") + " holds " + percent(errors, totalErrors)
                                    + " of the errors but only " + percent(entries, serverEntries)
                                    + " of the history entries."));
                }
            }
            // The first hour from which at least half of the entries are errors, after an hour that was not.
            String onset = null;
            double previous = -1;
            for (final var hour : hours.entrySet()) {
                final var ratio = hour.getValue()[0] == 0 ? 0 : (double) hour.getValue()[1] / hour.getValue()[0];
                if (onset == null && hour.getValue()[0] >= ANALYSIS_MINIMUM_ENTRIES && ratio >= 0.5
                        && (previous >= 0 && previous < 0.2)) {
                    onset = Instant.ofEpochMilli(hour.getKey() * 3600_000L).toString();
                }
                previous = hour.getValue()[0] >= ANALYSIS_MINIMUM_ENTRIES ? ratio : previous;
            }
            if (onset != null) {
                observations.add(Map.of("code", "ERROR_RATIO_ROSE", "text",
                        "The share of errors rose from under 20% to 50% or more in the hour starting " + onset + "."));
            }
            final var timeline = new ArrayList<Map<String, Object>>();
            for (final var hour : hours.entrySet()) {
                final var item = new LinkedHashMap<String, Object>();
                item.put("hour", Instant.ofEpochMilli(hour.getKey() * 3600_000L).toString());
                item.put("historyEntries", hour.getValue()[0]);
                item.put("errors", hour.getValue()[1]);
                item.put("deliveries", hour.getValue()[2]);
                timeline.add(item);
            }
            final var body = new LinkedHashMap<String, Object>();
            body.put("destination", destination);
            body.put("from", window.from().toString());
            body.put("until", window.until().toString());
            if (focusName != null)
                body.put("host", focusName);
            body.put("historyEntries", totalEntries);
            body.put("errors", totalErrors);
            body.put("observations", observations);
            body.put("hostsNote", focusName == null ? "Every host with history entries in the period."
                    : "Every host with history entries in the period, for comparison; the totals, the error texts, "
                            + "the transfer servers and the timeline are for " + focusName + " only.");
            body.put("hosts", hostItems);
            body.put("errorTexts", patternItems);
            body.put("errorTextsCoverage", totalErrors == 0 ? "complete"
                    : coveredErrors >= totalErrors ? "complete" : coveredErrors + " of " + totalErrors + " errors");
            body.put("transferServers", servers.size() > 10 ? new ArrayList<>(servers.subList(0, 10)) : servers);
            body.put("transferServersRecorded", serverEntries == 0 ? "no entries"
                    : serverRecorded >= serverEntries ? "all entries" : percent(serverRecorded, serverEntries)
                            + " of the entries (the others are attributed to the server their transfer was last "
                            + "given to)");
            body.put("timeline", timeline);
            body.put("next", List.of(
                    "ecpds_get_host_properties and ecpds_get_destination_properties show how the host is set up "
                            + "(protocol, options, limits); ecpds_search_source finds in the code what produces an error "
                            + "text.",
                    "ecpds_get_delivery_trace shows what the transfer module reported about the recent failed attempts "
                            + "of a host (SFTP: versions, algorithms, authentication, step timing, socket statistics).",
                    "ecpds_get_change_log shows what was changed recently; ecpds_get_transfer shows the history of one "
                            + "transfer; ecpds_get_hosts shows the last connection check."));
            body.put("limitations", List.of(
                    "These are history entries (one transfer attempt can write several), flagged as errors by the "
                            + "transfer service; they describe what was recorded, not the cause.",
                    "Each history entry records the transfer server that ran the attempt since the release that "
                            + "added it; for older entries the server is the one the transfer was last given to, "
                            + "which may differ from the one that ran an earlier attempt (see "
                            + "transferServersRecorded).",
                    "Error texts are grouped after numbers, addresses and paths are replaced; only the most frequent "
                            + "400 groups in total are read (see errorTextsCoverage).",
                    "A host or server with fewer than " + ANALYSIS_MINIMUM_ENTRIES + " entries is not compared."));
            return observed(body);
        });
    }

    /**
     * Runs an operation that is not about one destination: it needs the destination scope and an unrestricted token.
     */
    private <T> T executeAll(final String bearer, final String correlation, final String operationName,
            final Function<Caller, T> operation) {
        return run(bearer, null, correlation, DESTINATION_SCOPE, operationName, true, false, operation);
    }

    /** Runs an operation about the caller itself: it needs the destination scope, but no destination at all. */
    private <T> T executeAny(final String bearer, final String correlation, final String operationName,
            final Function<Caller, T> operation) {
        return run(bearer, null, correlation, DESTINATION_SCOPE, operationName, false, true, operation);
    }

    private <T> T execute(final String bearer, final String destination, final String correlation, final String scope,
            final Function<Caller, T> operation) {
        return execute(bearer, destination, correlation, scope,
                DESTINATION_SCOPE.equals(scope) ? "destination.status.read" : "destination.failures.read", operation);
    }

    private <T> T execute(final String bearer, final String destination, final String correlation, final String scope,
            final String operationName, final Function<Caller, T> operation) {
        return run(bearer, destination, correlation, scope, operationName, false, false, operation);
    }

    /**
     * {@code all} means the operation covers every destination the owner may read (and has no destination); {@code any}
     * means it is about the caller and needs neither.
     */
    private <T> T run(final String bearer, final String destination, final String correlation, final String scope,
            final String operationName, final boolean all, final boolean any, final Function<Caller, T> operation) {
        final var start = System.nanoTime();
        Caller caller = null;
        var outcome = "UNAVAILABLE";
        var acquired = false;
        Gate gate = null;
        try {
            caller = verifier.verify(bearer, correlation);
            if (!all && !any && (destination == null || !destination.matches("[A-Za-z0-9_][A-Za-z0-9_.-]{0,127}")))
                throw new ApiException(Error.INVALID_ARGUMENT);
            if (!caller.expiresAt().isAfter(clock.instant()) || !caller.scopes().contains(scope)
                    || all && !caller.destinations().contains("*")
                    || !all && !any && !caller.destinations().contains("*")
                            && !caller.destinations().contains(destination))
                throw new ApiException(Error.FORBIDDEN);
            final var userLimits = limitsOf(caller.subject());
            if (!userLimits.enabled())
                throw new ApiException(Error.FORBIDDEN);
            // Each user has its own number of places, so that one user cannot take them all; then the shared places.
            final var wait = Math.max(0, maxWaitNanos - (System.nanoTime() - start));
            final var own = gates.computeIfAbsent(caller.subject(), k -> new Gate());
            if (!own.enter(userLimits.concurrent(), wait))
                throw new ApiException(Error.RATE_LIMITED);
            gate = own;
            if (!(acquired = slots.tryAcquire(Math.max(0, maxWaitNanos - (System.nanoTime() - start)),
                    TimeUnit.NANOSECONDS)))
                throw new ApiException(Error.UNAVAILABLE);
            if (!backend.active(caller.subject()) || !all && !any
                    && (!backend.permitted(caller.subject(), "/do/transfer/destination/" + destination) || FAILURE_SCOPE
                            .equals(scope)
                            && !backend.permitted(caller.subject(), "/do/monitoring/unsuccessful/" + destination)))
                throw new ApiException(Error.FORBIDDEN);
            if (Thread.currentThread().isInterrupted() || System.nanoTime() - start > Duration.ofSeconds(8).toNanos())
                throw new ApiException(Error.TIMEOUT);
            final var result = operation.apply(caller);
            if (System.nanoTime() - start > Duration.ofSeconds(15).toNanos())
                throw new ApiException(Error.TIMEOUT);
            outcome = "OK";
            return result;
        } catch (final ApiException e) {
            outcome = e.error().name();
            throw e;
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            outcome = "TIMEOUT";
            throw new ApiException(Error.TIMEOUT);
        } catch (final Exception e) {
            throw new ApiException(Error.UNAVAILABLE);
        } finally {
            if (acquired)
                slots.release();
            if (gate != null)
                gate.leave();
            if (caller != null)
                ApiUsage.record(caller.subject(), outcome, (System.nanoTime() - start) / 1_000_000L);
            try {
                final var elapsed = (System.nanoTime() - start) / 1_000_000.0;
                AUDIT.info(JSON.writeValueAsString(Map.of("operation", operationName, "subject",
                        caller == null ? "unverified" : caller.subject(), "client",
                        caller == null ? "unverified" : caller.clientId(), "correlation",
                        caller == null ? "unverified" : caller.correlationId(), "destination",
                        all ? "*" : any ? "-"
                                : destination != null && destination.matches("[A-Za-z0-9_.-]{1,128}") ? destination
                                        : "invalid",
                        "result", outcome, "at", clock.instant().toString(), "issuer",
                        caller == null ? "unverified" : caller.issuer(), "durationMs", elapsed)));
                final var attributes = Attributes.of(AttributeKey.stringKey("operation"), operationName,
                        AttributeKey.stringKey("result"), outcome);
                GlobalOpenTelemetry.getMeter("ecpds.operations").counterBuilder("ecpds.operational.requests").build()
                        .add(1, attributes);
                GlobalOpenTelemetry.getMeter("ecpds.operations").histogramBuilder("ecpds.operational.duration")
                        .setUnit("ms").build().record(elapsed, attributes);
            } catch (final Exception ignored) {
                AUDIT.error("Operational audit serialization failed");
            }
        }
    }

    private static long[] position(final String destination, final Instant from, final Instant until,
            final String cursor) {
        if (cursor == null || cursor.isEmpty())
            return new long[] { until.toEpochMilli(), Long.MAX_VALUE };
        try {
            if (cursor.length() > 512 || !cursor.matches("[A-Za-z0-9_-]+"))
                throw new IllegalArgumentException();
            final var fields = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8).split("\\|");
            if (fields.length != 5 || !destination.equals(fields[0]) || Long.parseLong(fields[1]) != from.toEpochMilli()
                    || Long.parseLong(fields[2]) != until.toEpochMilli())
                throw new IllegalArgumentException();
            final var time = Long.parseLong(fields[3]);
            final var id = Long.parseLong(fields[4]);
            if (time < from.toEpochMilli() || time >= until.toEpochMilli() || id <= 0)
                throw new IllegalArgumentException();
            return new long[] { time, id };
        } catch (final Exception e) {
            throw new ApiException(Error.INVALID_ARGUMENT);
        }
    }
}
