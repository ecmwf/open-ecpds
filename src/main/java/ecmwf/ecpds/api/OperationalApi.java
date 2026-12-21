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

    /** One destination of the caller's list; {@code failuresReadable} tells if its recent failures may be read too. */
    record DestinationEntry(String destination, boolean active, String schedulerStatus, boolean failuresReadable)
            implements Serializable {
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
        INVALID_ARGUMENT, FORBIDDEN, NOT_FOUND, UNAVAILABLE, TIMEOUT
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
     * Lists the destinations the token's owner may read, in name order. {@code contains} is an optional
     * case-insensitive part of the name; {@code cursor} is the {@code nextCursor} of the previous page.
     */
    DestinationPage listDestinations(String bearerToken, String contains, int limit, String cursor,
            String correlationId);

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

    /** Revokes an assistant-session token of the subject; false when there is none. */
    default boolean revokeAssistantSession(String subject, String tokenId) {
        throw new ApiException(Error.FORBIDDEN);
    }
}
