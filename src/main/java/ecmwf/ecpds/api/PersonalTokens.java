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

    /** Client recorded for a caller who presents an OAuth access token from the identity provider of the Monitor. */
    public static final String OAUTH_CLIENT = "oauth-access-token";

    private PersonalTokens() {
    }

    /**
     * Token policy. {@code resources} lists the MCP resource URLs (one per Monitor public address) the Master accepts;
     * {@code resource} is the one this policy applies to: the first of the list, until {@link #forResource} narrows it
     * to the Monitor the user is on.
     */
    public record Policy(boolean enabled, int defaultDays, int maxDays, int maxActive, String resource,
            java.util.List<String> resources, int maxConcurrent, int own) implements Serializable {

        /** Bits of {@code own}: the limit comes from the properties of the user, not from the Master default. */
        public static final int OWN_CONCURRENT = 1, OWN_ACTIVE = 2, OWN_DAYS = 4;

        public Policy {
            resources = resources == null || resources.isEmpty()
                    ? (resource == null || resource.isEmpty() ? java.util.List.of() : java.util.List.of(resource))
                    : java.util.List.copyOf(resources);
        }

        public Policy(final boolean enabled, final int defaultDays, final int maxDays, final int maxActive,
                final String resource, final java.util.List<String> resources, final int maxConcurrent) {
            this(enabled, defaultDays, maxDays, maxActive, resource, resources, maxConcurrent, 0);
        }

        public Policy(final boolean enabled, final int defaultDays, final int maxDays, final int maxActive,
                final String resource, final java.util.List<String> resources) {
            this(enabled, defaultDays, maxDays, maxActive, resource, resources, 0, 0);
        }

        public Policy(final boolean enabled, final int defaultDays, final int maxDays, final int maxActive,
                final String resource) {
            this(enabled, defaultDays, maxDays, maxActive, resource, null, 0, 0);
        }

        /** The same policy, narrowed to one of its resources. */
        public Policy forResource(final String selected) {
            return new Policy(enabled, defaultDays, maxDays, maxActive, selected, java.util.List.of(selected),
                    maxConcurrent, own);
        }
    }

    /**
     * What the user did with its tokens during the last 24 hours, as counted by the Master since it started.
     *
     * @param calls
     *            the calls made
     * @param errors
     *            the calls that did not succeed (the refused ones included)
     * @param rateLimited
     *            the calls refused because the user or the system was too busy
     * @param since
     *            the start of the counting, in milliseconds since the epoch
     */
    public record Activity(int calls, int errors, int rateLimited, long since) implements Serializable {
    }

    public record Token(String id, String name, Instant createdAt, Instant expiresAt, Instant lastUsedAt,
            boolean revoked) implements Serializable {
    }

    /**
     * What an administrator sees of the access tokens of one web user: the limits that apply to the user, its calls of
     * the last 24 hours and the metadata of its tokens. Never a secret.
     */
    public record UserView(Policy policy, Activity activity, java.util.List<Token> tokens) implements Serializable {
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
