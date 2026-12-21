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
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.function.Function;

import org.apache.logging.log4j.LogManager;

import com.fasterxml.jackson.databind.ObjectMapper;

import ecmwf.ecpds.api.OperationalApi;
import io.opentelemetry.api.GlobalOpenTelemetry;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.common.AttributeKey;

/** Rechecks identity and resource policy on Master before bounded observation. */
public final class OperationalService implements OperationalApi {
    public interface Backend {
        boolean active(String subject) throws Exception;

        boolean permitted(String subject, String path) throws Exception;

        DestinationStatus status(String destination, Instant observedAt) throws Exception;

        List<TransferProblem> failures(String destination, long from, long until, long beforeTime, long beforeId,
                int limit) throws Exception;

        /** The destinations the subject may read, after the given name, at most {@code limit} of them. */
        List<DestinationEntry> destinations(String subject, String contains, String after, int limit) throws Exception;

        long destinationCount(String subject, String contains) throws Exception;
    }

    @FunctionalInterface
    public interface Verifier {
        Caller verify(String bearer, String correlation);
    }

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final org.apache.logging.log4j.Logger AUDIT = LogManager.getLogger("ecmwf.ecpds.operations.audit");
    private final Semaphore slots = new Semaphore(4);
    private final Backend backend;
    private final Verifier verifier;
    private final Clock clock;

    public OperationalService(final Backend backend, final Verifier verifier, final Clock clock) {
        this.backend = backend;
        this.verifier = verifier;
        this.clock = clock;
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
    public DestinationPage listDestinations(final String bearer, final String contains, final int limit,
            final String cursor, final String correlation) {
        return executeAll(bearer, correlation, caller -> {
            final var filter = contains == null ? "" : contains;
            if (limit < 1 || limit > MAX_LIST || !filter.matches("[A-Za-z0-9._-]{0,64}"))
                throw new ApiException(Error.INVALID_ARGUMENT);
            final var after = after(cursor);
            try {
                final var now = clock.instant();
                final var rows = backend.destinations(caller.subject(), filter, after, limit + 1);
                if (rows.size() > limit + 1)
                    throw new ApiException(Error.UNAVAILABLE);
                final var truncated = rows.size() > limit;
                final var page = rows.subList(0, Math.min(limit, rows.size()));
                final var next = truncated ? Base64.getUrlEncoder().withoutPadding()
                        .encodeToString(page.getLast().destination().getBytes(StandardCharsets.UTF_8)) : null;
                return new DestinationPage(page, backend.destinationCount(caller.subject(), filter), next, truncated,
                        now, ecmwf.common.version.Version.getFullVersion());
            } catch (final ApiException e) {
                throw e;
            } catch (final Exception e) {
                throw new ApiException(Error.UNAVAILABLE);
            }
        });
    }

    private static String after(final String cursor) {
        if (cursor == null || cursor.isEmpty())
            return "";
        try {
            if (cursor.length() > 512 || !cursor.matches("[A-Za-z0-9_-]+"))
                throw new IllegalArgumentException();
            final var name = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.UTF_8);
            if (!name.matches("[A-Za-z0-9_][A-Za-z0-9_.-]{0,127}"))
                throw new IllegalArgumentException();
            return name;
        } catch (final IllegalArgumentException e) {
            throw new ApiException(Error.INVALID_ARGUMENT);
        }
    }

    /**
     * Runs an operation that is not about one destination: it needs the destination scope and an unrestricted token.
     */
    private <T> T executeAll(final String bearer, final String correlation, final Function<Caller, T> operation) {
        return run(bearer, null, correlation, DESTINATION_SCOPE, "destination.list.read", operation);
    }

    private <T> T execute(final String bearer, final String destination, final String correlation, final String scope,
            final Function<Caller, T> operation) {
        return run(bearer, destination, correlation, scope,
                DESTINATION_SCOPE.equals(scope) ? "destination.status.read" : "destination.failures.read", operation);
    }

    /** {@code destination == null} means the operation covers every destination the owner may read. */
    private <T> T run(final String bearer, final String destination, final String correlation, final String scope,
            final String operationName, final Function<Caller, T> operation) {
        final var all = destination == null && "destination.list.read".equals(operationName);
        final var start = System.nanoTime();
        Caller caller = null;
        var outcome = "UNAVAILABLE";
        var acquired = false;
        try {
            caller = verifier.verify(bearer, correlation);
            if (!all && (destination == null || !destination.matches("[A-Za-z0-9_][A-Za-z0-9_.-]{0,127}")))
                throw new ApiException(Error.INVALID_ARGUMENT);
            if (!caller.expiresAt().isAfter(clock.instant()) || !caller.scopes().contains(scope)
                    || all && !caller.destinations().contains("*")
                    || !all && !caller.destinations().contains("*") && !caller.destinations().contains(destination))
                throw new ApiException(Error.FORBIDDEN);
            if (!(acquired = slots.tryAcquire()))
                throw new ApiException(Error.UNAVAILABLE);
            if (!backend.active(caller.subject()) || !all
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
        } catch (final Exception e) {
            throw new ApiException(Error.UNAVAILABLE);
        } finally {
            if (acquired)
                slots.release();
            try {
                final var elapsed = (System.nanoTime() - start) / 1_000_000.0;
                AUDIT.info(JSON.writeValueAsString(Map.of("operation", operationName, "subject",
                        caller == null ? "unverified" : caller.subject(), "client",
                        caller == null ? "unverified" : caller.clientId(), "correlation",
                        caller == null ? "unverified" : caller.correlationId(), "destination",
                        all ? "*"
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
