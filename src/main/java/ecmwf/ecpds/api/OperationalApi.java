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
package ecmwf.ecpds.api;

import java.io.Serializable;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Read-only operations shared by authenticated HTTP adapters. */
public interface OperationalApi {
    String DESTINATION_SCOPE = "ecpds:destination:read";
    String FAILURE_SCOPE = "ecpds:failure:read";

    record Caller(String issuer, String subject, String clientId, Set<String> scopes, Set<String> destinations,
            Instant expiresAt, String correlationId) implements Serializable {
        public Caller {
            scopes = Set.copyOf(scopes);
            destinations = Set.copyOf(destinations);
        }
    }

    record DestinationStatus(String destination, boolean active, String schedulerStatus, Instant observedAt,
            String build) implements Serializable {
    }

    /**
     * One destination of the caller's list. {@code failuresReadable} tells if its recent failures may be read too;
     * {@code badTransferCount} counts the transfers the Monitor lists as bad (waiting after a start, requeued, stopped
     * or failed) and is always 0 when the failures are not readable. {@code queued} and {@code transferring} count the
     * waiting and the running transfers; {@code oldestDueSeconds} is the age of the oldest waiting transfer whose
     * scheduled time has passed (-1 if there is none). {@code userStatus} is the label an operator set by hand (null if
     * none); the Monitor shows it after the status name, for example "Stopped-admin".
     */
    record DestinationEntry(String destination, boolean active, String schedulerStatus, String userStatus,
            String country, boolean failuresReadable, long badTransferCount, long queued, long transferring, long oldestDueSeconds)
            implements Serializable {
        public boolean badTransfers() {
            return badTransferCount > 0;
        }
    }

    /** The order of a destination list. */
    enum Sort {
        NAME, BAD, QUEUED, STUCK
    }

    /**
     * What to keep from the caller's destinations, and in which order: {@code contains} is a part of the name (empty
     * for any), {@code country} a two-letter country code (empty for any), {@code active} the enabled state wanted
     * (null for any), {@code status} the scheduler status code wanted (empty for any), {@code badTransfers} restricts
     * the list to the destinations having bad transfers, {@code minQueued} to those with at least that many waiting
     * transfers and {@code stuckMinutes} to those whose oldest due waiting transfer is at least that old (0 for no
     * restriction).
     */
    record DestinationFilter(String contains, String country, Boolean active, String status, boolean badTransfers,
            int minQueued, int stuckMinutes, Sort sort) implements Serializable {

        public static final DestinationFilter ANY = new DestinationFilter("", "", null, "", false, 0, 0, Sort.NAME);

        public DestinationFilter {
            contains = contains == null ? "" : contains;
            country = country == null ? "" : country;
            status = status == null ? "" : status;
            sort = sort == null ? Sort.NAME : sort;
        }

        /** True when the per-destination counters have to be aggregated: the plain name order does not need them. */
        public boolean ranked() {
            return sort != Sort.NAME || minQueued > 0 || stuckMinutes > 0;
        }
    }

    /** A page of the destinations the caller may read, in name order; {@code total} counts all of them. */
    record DestinationPage(List<DestinationEntry> destinations, long total, String nextCursor, boolean truncated,
            Instant observedAt, String build) implements Serializable {
        public DestinationPage {
            destinations = List.copyOf(destinations);
        }
    }

    record TransferProblem(long transferId, Instant lastProblemAt, String currentStatus) implements Serializable {
    }

    record FailurePage(String destination, Instant from, Instant until, Instant observedAt,
            List<TransferProblem> problems, String nextCursor, boolean truncated, String coverage, String build)
            implements Serializable {
        public FailurePage {
            problems = List.copyOf(problems);
        }
    }

    enum Error {
        INVALID_ARGUMENT, FORBIDDEN, NOT_FOUND, UNAVAILABLE, TIMEOUT, RATE_LIMITED
    }

    final class ApiException extends RuntimeException {
        private final Error error;

        public ApiException(final Error error) {
            super(switch (error) {
            case INVALID_ARGUMENT -> "Invalid operational request";
            case FORBIDDEN -> "Operation not permitted";
            case NOT_FOUND -> "Destination not found";
            case UNAVAILABLE -> "Operational service unavailable";
            case TIMEOUT -> "Operational request timed out";
            case RATE_LIMITED -> "Too many operational requests";
            });
            this.error = error;
        }

        public Error error() {
            return error;
        }
    }

    DestinationStatus destinationStatus(String bearerToken, String destination, String correlationId);

    FailurePage recentFailures(String bearerToken, String destination, Instant from, Instant until, int limit,
            String cursor, String correlationId);

    /**
     * Lists the destinations the token's owner may read, in name order and matching the filter; {@code cursor} is the
     * {@code nextCursor} of the previous page.
     */
    DestinationPage listDestinations(String bearerToken, DestinationFilter filter, int limit, String cursor,
            String correlationId);

    /**
     * Other read-only operations, by name; the arguments and the result are plain values (strings, numbers, booleans,
     * lists and maps). Operations: {@link #OVERVIEW}, {@link #QUEUE}, {@link #TRANSFERS}, {@link #TRANSFER},
     * {@link #HOSTS}, {@link #PROPERTIES}, {@link #HOST_PROPERTIES}, {@link #DESTINATION_TRAFFIC}, {@link #CHANGES} and
     * {@link #ACQUISITION} (about the destination given as the {@code destination} argument), {@link #PORTAL_TRAFFIC}
     * and {@link #DATA_USER} (about the data user given as {@code user}) and {@link #GLOBAL_TRAFFIC}.
     */
    Map<String, Object> query(String bearerToken, String operation, Map<String, Object> arguments,
            String correlationId);

    /** What the caller may use; about the caller only. */
    String CAPABILITIES = "capabilities";
    String OVERVIEW = "overview";
    String QUEUE = "queue";
    String TRANSFERS = "transfers";
    String TRANSFER = "transfer";
    String HOSTS = "hosts";

    /** The analysis of the failures of a destination over a period: by host, hour, error text and transfer server. */
    String FAILURE_ANALYSIS = "failureAnalysis";
    /** What the transfer modules reported about the recent delivery attempts of a destination (SFTP first). */
    String DELIVERY_TRACE = "deliveryTrace";
    String PROPERTIES = "properties";
    String HOST_PROPERTIES = "hostProperties";
    String DESTINATION_TRAFFIC = "destinationTraffic";
    String PORTAL_TRAFFIC = "portalTraffic";
    String GLOBAL_TRAFFIC = "globalTraffic";
    String CHANGES = "changes";
    String ACQUISITION = "acquisition";
    String DATA_USER = "dataUser";
    String DATA_USERS = "dataUsers";
    String DATA_USER_PROPERTIES = "dataUserProperties";
    String WEB_USERS = "webUsers";
    String WEB_USER = "webUser";
    String API_CLIENTS = "apiClients";
    String API_CLIENT = "apiClient";
    String WEB_USER_EVENTS = "webUserEvents";
    String WEB_USER_EVENT_RANKING = "webUserEventRanking";
    String DATA_EVENTS = "dataEvents";
    String DATA_EVENT_RANKING = "dataEventRanking";
    String API_EVENTS = "apiEvents";
    String API_EVENT_RANKING = "apiEventRanking";
    String PRODUCT_STEPS = "productSteps";
    String PRODUCT_SUMMARY = "productSummary";
    String MOVERS = "movers";
    String HOST_LIST = "hostList";
    String HOST_SETTINGS = "hostSettings";
    String HOST_DESTINATIONS = "hostDestinations";
    String OPTION_HELP = "optionHelp";
    String TOPOLOGY = "topology";
    String LIVE_KPIS = "liveKpis";
    String TRANSFER_METHODS = "transferMethods";
    String TRANSFER_MODULES = "transferModules";
    String POLICIES = "policies";
    String CATEGORIES = "categories";
    String DESTINATION_METADATA = "destinationMetadata";
    String DATA_FILE = "dataFile";
    String TRANSFER_GROUPS = "transferGroups";

    default PersonalTokens.Identity authenticatePersonalToken(String bearerToken) {
        throw new ApiException(Error.FORBIDDEN);
    }

    /**
     * Mints a short-lived token for an assistant session of an active web user (Monitor only), bound to the MCP
     * resource URL of the Monitor that asks.
     */
    default PersonalTokens.Issued issueAssistantSession(String subject, int ttlSeconds, String resource) {
        throw new ApiException(Error.FORBIDDEN);
    }

    /** Whether applications may pair with this Monitor (the Monitor only). */
    default boolean pairingAvailable() {
        return false;
    }

    /** Renews the token of a paired application (the Monitor only); see the design of the mobile contract. */
    default PersonalTokens.Issued renewPersonalToken(String bearer, String resource) {
        throw new ApiException(Error.FORBIDDEN);
    }

    /** Starts the pairing of an application; see {@link Pairing}. */
    default Pairing.Started pairingStart(String address, String resource, String deviceName, String platform,
            String appVersion, String secretHash, String publicKey) {
        throw new ApiException(Error.NOT_FOUND);
    }

    /** The result of a pairing request, for the application that made it. */
    default Pairing.Outcome pairingRedeem(String requestId, String secret) {
        throw new ApiException(Error.NOT_FOUND);
    }

    /** The application gives up its pairing request. */
    default void pairingCancel(String requestId, String secret) {
        throw new ApiException(Error.NOT_FOUND);
    }

    /** Revokes an assistant-session token of the subject; false when there is none. */
    default boolean revokeAssistantSession(String subject, String tokenId) {
        throw new ApiException(Error.FORBIDDEN);
    }
}
