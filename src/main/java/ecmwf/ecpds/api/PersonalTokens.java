/*
 * Licensed under the Apache License, Version 2.0.
 * ECMWF does not waive its privileges or immunities.
 */
package ecmwf.ecpds.api;

import java.io.Serializable;
import java.time.Instant;
import java.util.Set;

/** Transport objects for Master-owned personal access tokens. */
public final class PersonalTokens {
    public static final String PREFIX = "ecpds_pat_";

    /** Client recorded on the short-lived tokens the Monitor mints for the signed-in web session. */
    public static final String ASSISTANT_CLIENT = "monitor-assistant-sessions";

    private PersonalTokens() {
    }

    public record Policy(boolean enabled, int defaultDays, int maxDays, int maxActive, String resource)
            implements Serializable {
    }

    public record Token(String id, String name, Instant createdAt, Instant expiresAt, Instant lastUsedAt,
            boolean revoked) implements Serializable {
    }

    public record Issued(Token token, String secret) implements Serializable {
        @Override
        public String toString() {
            return "Issued[token=" + token + ", secret=[REDACTED]]";
        }
    }

    public record Identity(String subject, String clientId, Set<String> scopes, Instant expiresAt, String tokenId,
            String resource) implements Serializable {
        public Identity {
            scopes = Set.copyOf(scopes);
        }
    }
}
