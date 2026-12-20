/*
 * Licensed under the Apache License, Version 2.0.
 * ECMWF does not waive its privileges or immunities.
 */
package ecmwf.ecpds.mcp;

import java.net.URI;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashSet;
import java.util.Properties;
import java.util.Set;

import ecmwf.ecpds.api.OperationalApi;
import ecmwf.ecpds.api.PersonalTokens;

/**
 * Settings of the MCP service. Only personal access tokens (and the short-lived tokens of assistant sessions) are
 * accepted; each call is limited by the Master to the destinations the token owner can already access.
 */
final class Settings {
    static final String KNOWLEDGE_SCOPE = "ecpds:knowledge:read";
    static final String PERSONAL_CLIENT = "monitor-personal-tokens";
    private static final Set<String> READ_SCOPES = Set.of(OperationalApi.DESTINATION_SCOPE,
            OperationalApi.FAILURE_SCOPE);

    /** An authenticated caller; the bearer itself never appears here. */
    record Principal(String subject, String clientId, String tokenId, String binding, Set<String> scopes,
            Instant expiresAt, boolean assistant) {
        Principal {
            scopes = Set.copyOf(scopes);
        }
    }

    final String publicUrl, resource, authority;
    final boolean knowledgeEnabled, assistantEnabled;
    final String knowledgeFile, knowledgeRevision, knowledgeDigest;
    final int maxSessions, maxConcurrent, timeout, maxBytes, idle, assistantSeconds;
    final McpHost host;
    final AssistantSessions assistantSessions = new AssistantSessions();
    private final OperationalApi operations;

    Settings(Properties properties, McpHost host, OperationalApi operations) throws Exception {
        if (operations == null)
            throw new IllegalArgumentException("Master verification is required");
        this.host = host;
        this.operations = operations;
        publicUrl = required(properties, "publicUrl");
        URI url = URI.create(publicUrl);
        if (!"https".equals(url.getScheme()) || url.getHost() == null || url.getUserInfo() != null
                || url.getRawQuery() != null || url.getRawFragment() != null
                || (url.getRawPath() != null && !url.getRawPath().isEmpty()) || url.getPort() == 0
                || url.getPort() > 65535 || url.getPort() == 443 || url.getRawAuthority().endsWith(":")
                || !url.toASCIIString().equals(publicUrl)) {
            throw new IllegalArgumentException("publicUrl must be an HTTPS origin without a path");
        }
        authority = url.getRawAuthority();
        resource = publicUrl + "/mcp/";
        idle = number(properties, "idleTimeoutSeconds", 300, 1, 86400);
        maxSessions = number(properties, "maxSessions", 32, 1, 10000);
        maxConcurrent = number(properties, "maxConcurrent", 4, 1, 256);
        timeout = number(properties, "requestTimeoutSeconds", 10, 1, 300);
        maxBytes = number(properties, "maxRequestBytes", 65536, 1024, 1048576);
        assistantSeconds = number(properties, "assistantSessionSeconds", 900, 60, 3600);
        assistantEnabled = bool(properties, "assistant.enabled");
        knowledgeEnabled = bool(properties, "knowledge.enabled");
        if (knowledgeEnabled) {
            if (!"operator-verified-deployed-build".equals(required(properties, "knowledge.attestation")))
                throw new IllegalArgumentException("Knowledge build attestation required");
            knowledgeFile = required(properties, "knowledge.indexFile");
            knowledgeRevision = required(properties, "knowledge.trustedRevision");
            knowledgeDigest = required(properties, "knowledge.trustedSha256");
            if (!Path.of(knowledgeFile).isAbsolute() || !knowledgeRevision.matches("[0-9a-f]{40}")
                    || !knowledgeDigest.matches("[0-9a-f]{64}"))
                throw new IllegalArgumentException("Invalid knowledge provenance configuration");
        } else {
            knowledgeFile = knowledgeRevision = knowledgeDigest = null;
        }
    }

    /**
     * Verifies a personal token or an assistant-session token with the Master. Assistant-session tokens must also be
     * known to this Monitor and bound to a web session that is still signed in.
     */
    Principal authenticate(String token) {
        if (token == null || !token.matches("ecpds_pat_[A-Za-z0-9_-]{22}\\.[A-Za-z0-9_-]{43}"))
            throw new IllegalArgumentException("Invalid token");
        var identity = operations.authenticatePersonalToken(token);
        var now = Instant.now();
        boolean assistant = identity != null && PersonalTokens.ASSISTANT_CLIENT.equals(identity.clientId());
        if (identity == null || !identifier(identity.subject())
                || !(assistant || PERSONAL_CLIENT.equals(identity.clientId())) || !resource.equals(identity.resource())
                || identity.tokenId() == null
                || !identity.tokenId().equals(token.substring(PersonalTokens.PREFIX.length(), token.indexOf('.')))
                || identity.expiresAt() == null || !identity.expiresAt().isAfter(now) || identity.scopes() == null
                || identity.scopes().isEmpty() || !READ_SCOPES.containsAll(identity.scopes()))
            throw new IllegalArgumentException("Invalid token identity");
        var scopes = new HashSet<>(identity.scopes());
        if (!assistant)
            return new Principal(identity.subject(), identity.clientId(), identity.tokenId(),
                    "personal-token:" + identity.tokenId(), scopes, identity.expiresAt(), false);
        var entry = assistantEnabled ? assistantSessions.get(identity.tokenId()) : null;
        if (entry == null || !entry.subject().equals(identity.subject())
                || !host.isSessionActive(entry.subject(), entry.binding()))
            throw new IllegalArgumentException("Inactive assistant session");
        if (knowledgeEnabled)
            scopes.add(KNOWLEDGE_SCOPE);
        return new Principal(identity.subject(), identity.clientId(), identity.tokenId(), entry.binding(), scopes,
                identity.expiresAt(), true);
    }

    static boolean identifier(String value) {
        return value != null && value.matches("[A-Za-z0-9_.@:-]{1,128}");
    }

    private static boolean bool(Properties properties, String key) {
        String value = properties.getProperty(key, "false").trim();
        if (!value.equals("true") && !value.equals("false"))
            throw new IllegalArgumentException("Invalid " + key);
        return Boolean.parseBoolean(value);
    }

    private static String required(Properties properties, String key) {
        var value = properties.getProperty(key);
        if (value == null || value.isBlank())
            throw new IllegalArgumentException("Missing " + key);
        return value.trim();
    }

    private static int number(Properties properties, String name, int defaultValue, int min, int max) {
        var text = properties.getProperty(name);
        int value = text == null || text.isBlank() ? defaultValue : Integer.parseInt(text.trim());
        if (value < min || value > max)
            throw new IllegalArgumentException("Invalid " + name);
        return value;
    }
}
