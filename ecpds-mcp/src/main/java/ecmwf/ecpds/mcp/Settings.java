/*
 * Licensed under the Apache License, Version 2.0.
 * ECMWF does not waive its privileges or immunities.
 */
package ecmwf.ecpds.mcp;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.proc.SecurityContext;

import ecmwf.ecpds.api.OperationalApi;
import ecmwf.ecpds.api.PersonalTokens;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

final class Settings {
    static final String ASSISTANT_SCOPE = "ecpds:assistant:chat";
    static final String KNOWLEDGE_SCOPE = "ecpds:knowledge:read";
    final String publicUrl, issuer, resource, authority, mode;
    final boolean knowledgeEnabled;
    final boolean personalTokensEnabled;
    final String personalTokenClientId;
    final String knowledgeFile, knowledgeRevision, knowledgeDigest;
    final int maxSessions, maxConcurrent, timeout, maxBytes, idle;
    final Map<String, Set<String>> clientScopes;
    final Map<String, Set<String>> clientRedirects;
    final Map<String, String> assistantResources;
    final Map<String, String> subjects;
    final NimbusJwtDecoder decoder;
    final ImmutableJWKSet<SecurityContext> signingKeys;
    final String signingKeyId;
    final McpHost host;
    private final OperationalApi operations;

    Settings(Properties properties, McpHost host) throws Exception {
        this(properties, host, null);
    }

    Settings(Properties properties, McpHost host, OperationalApi operations) throws Exception {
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
        issuer = required(properties, "issuer");
        URI issuerUri = URI.create(issuer);
        if (!"https".equals(issuerUri.getScheme()) || issuerUri.getHost() == null || issuerUri.getUserInfo() != null
                || issuerUri.getRawFragment() != null || issuerUri.getRawQuery() != null) {
            throw new IllegalArgumentException("issuer must be an HTTPS URL");
        }
        resource = publicUrl + "/mcp/";
        mode = required(properties, "issuerMode");
        if (!mode.equals("external") && !mode.equals("builtin"))
            throw new IllegalArgumentException("Invalid issuerMode");
        if (mode.equals("builtin") && !issuer.equals(publicUrl)) {
            throw new IllegalArgumentException("Builtin issuer must equal publicUrl");
        }
        personalTokenClientId = properties.getProperty("personalTokens.clientId", "monitor-personal-tokens");
        var clients = new Properties();
        try (var in = new java.io.ByteArrayInputStream(readBounded(required(properties, "clientsFile")))) {
            clients.load(in);
        }
        boolean personalDefault = mode.equals("builtin")
                && clients.containsKey("client." + personalTokenClientId + ".scopes")
                && csv(clients.getProperty("client." + personalTokenClientId + ".redirectUris", "")).isEmpty();
        String personalEnabled = properties.getProperty("personalTokens.enabled", Boolean.toString(personalDefault));
        if (!personalEnabled.equals("true") && !personalEnabled.equals("false"))
            throw new IllegalArgumentException("Invalid personalTokens.enabled");
        personalTokensEnabled = Boolean.parseBoolean(personalEnabled);
        if (!identifier(personalTokenClientId)
                || personalTokensEnabled && (!mode.equals("builtin") || operations == null))
            throw new IllegalArgumentException("Personal tokens require the builtin issuer and Master verification");
        idle = number(properties, "idleTimeoutSeconds", 1, 86400);
        maxSessions = number(properties, "maxSessions", 1, 10000);
        maxConcurrent = number(properties, "maxConcurrent", 1, 256);
        timeout = number(properties, "requestTimeoutSeconds", 1, 300);
        maxBytes = number(properties, "maxRequestBytes", 1024, 1048576);
        String enabled = properties.getProperty("knowledge.enabled", "false");
        if (!enabled.equals("true") && !enabled.equals("false"))
            throw new IllegalArgumentException("Invalid knowledge.enabled");
        knowledgeEnabled = Boolean.parseBoolean(enabled);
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

        var scopes = new HashMap<String, Set<String>>();
        var redirects = new HashMap<String, Set<String>>();
        var assistants = new HashMap<String, String>();
        var mappings = new HashMap<String, String>();
        for (String key : clients.stringPropertyNames()) {
            if (key.startsWith("client.") && key.endsWith(".scopes")) {
                String id = key.substring(7, key.length() - 7);
                var allowed = csv(clients.getProperty(key));
                String assistant = clients.getProperty("client." + id + ".assistantResource");
                if (assistant != null) {
                    URI uri = URI.create(assistant);
                    if (!mode.equals("builtin") || !"https".equals(uri.getScheme()) || uri.getHost() == null
                            || uri.getUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null
                            || !"/api/".equals(uri.getRawPath()) || uri.getPort() == 0 || uri.getPort() > 65535
                            || uri.getPort() == 443 || uri.getRawAuthority().endsWith(":")
                            || !uri.toASCIIString().equals(assistant) || assistant.equals(resource)) {
                        throw new IllegalArgumentException("Invalid assistant resource");
                    }
                    assistants.put(id, assistant);
                }
                if (!identifier(id) || allowed.isEmpty()
                        || !Set.of(OperationalApi.DESTINATION_SCOPE, OperationalApi.FAILURE_SCOPE, ASSISTANT_SCOPE,
                                KNOWLEDGE_SCOPE).containsAll(allowed)
                        || (allowed.contains(KNOWLEDGE_SCOPE) && !knowledgeEnabled)
                        || (allowed.contains(ASSISTANT_SCOPE) && assistant == null)
                        || ((allowed.contains(OperationalApi.DESTINATION_SCOPE)
                                || allowed.contains(OperationalApi.FAILURE_SCOPE) || !allowed.contains(KNOWLEDGE_SCOPE))
                                && csv(clients.getProperty("client." + id + ".destinations", "")).isEmpty())) {
                    throw new IllegalArgumentException("Invalid client configuration");
                }
                scopes.put(id, allowed);
                var uris = csv(clients.getProperty("client." + id + ".redirectUris", ""));
                if (mode.equals("builtin")) {
                    boolean personal = id.equals(personalTokenClientId) && (personalTokensEnabled || uris.isEmpty());
                    if (personal && (!uris.isEmpty() || assistant != null || !Set
                            .of(OperationalApi.DESTINATION_SCOPE, OperationalApi.FAILURE_SCOPE).containsAll(allowed)))
                        throw new IllegalArgumentException("Personal token client must be read-only without redirects");
                    if (!personal && uris.isEmpty())
                        throw new IllegalArgumentException("Client redirect URIs required");
                    for (String redirect : uris) {
                        URI uri = URI.create(redirect);
                        if (uri.getHost() == null || uri.getRawFragment() != null || uri.getUserInfo() != null
                                || !("https".equals(uri.getScheme()) || ("http".equals(uri.getScheme())
                                        && ("127.0.0.1".equals(uri.getHost()) || "[::1]".equals(uri.getHost()))))) {
                            throw new IllegalArgumentException("Invalid client redirect URI");
                        }
                    }
                }
                redirects.put(id, uris);
            } else if (key.startsWith("subject.")) {
                String subject = key.substring(8);
                String local = clients.getProperty(key).trim();
                if (!identifier(subject) || !identifier(local))
                    throw new IllegalArgumentException("Invalid subject mapping");
                mappings.put(subject, local);
            }
        }
        for (String key : clients.stringPropertyNames()) {
            if (key.startsWith("client.") && key.endsWith(".assistantResource")) {
                String id = key.substring(7, key.length() - ".assistantResource".length());
                if (!scopes.containsKey(id))
                    throw new IllegalArgumentException("Invalid assistant client");
            }
        }
        if (scopes.isEmpty() || (mode.equals("external") && mappings.isEmpty()))
            throw new IllegalArgumentException("No clients or subject mappings");
        if (personalTokensEnabled && !scopes.containsKey(personalTokenClientId))
            throw new IllegalArgumentException("Personal token client is not approved");
        clientScopes = Map.copyOf(scopes);
        clientRedirects = Map.copyOf(redirects);
        assistantResources = Map.copyOf(assistants);
        subjects = Map.copyOf(mappings);
        var jwks = JWKSet.parse(
                new String(readBounded(required(properties, "jwkSetFile")), java.nio.charset.StandardCharsets.UTF_8));
        if (jwks.getKeys().isEmpty()
                || jwks.getKeys().stream()
                        .anyMatch(key -> key.isPrivate() || !(key instanceof RSAKey rsa) || rsa.size() < 2048
                                || key.getKeyID() == null || key.getKeyID().isBlank())
                || jwks.getKeys().stream().map(key -> key.getKeyID()).distinct().count() != jwks.getKeys().size()) {
            throw new IllegalArgumentException("Expected public RSA JWKS with keys of at least 2048 bits");
        }
        decoder = NimbusJwtDecoder.withJwkSource(new ImmutableJWKSet<>(jwks)).build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(issuer));
        if (mode.equals("builtin")) {
            signingKeyId = required(properties, "signingKeyId");
            var privateSet = JWKSet.parse(new String(readBounded(required(properties, "signingKeyFile")),
                    java.nio.charset.StandardCharsets.UTF_8));
            var key = privateSet.getKeyByKeyId(signingKeyId);
            var publicKey = jwks.getKeyByKeyId(signingKeyId);
            if (!(key instanceof RSAKey rsa) || !key.isPrivate() || rsa.size() < 2048
                    || !(publicKey instanceof RSAKey publicRsa) || !rsa.getModulus().equals(publicRsa.getModulus())
                    || !rsa.getPublicExponent().equals(publicRsa.getPublicExponent())) {
                throw new IllegalArgumentException("Signing key does not match pinned public JWKS");
            }
            var probe = new com.nimbusds.jose.JWSObject(
                    new com.nimbusds.jose.JWSHeader(com.nimbusds.jose.JWSAlgorithm.RS256),
                    new com.nimbusds.jose.Payload("ecpds-mcp-key-check"));
            probe.sign(new com.nimbusds.jose.crypto.RSASSASigner(rsa));
            if (!probe.verify(new com.nimbusds.jose.crypto.RSASSAVerifier(publicRsa))) {
                throw new IllegalArgumentException("Signing key verification failed");
            }
            signingKeys = new ImmutableJWKSet<>(new JWKSet(key));
        } else {
            signingKeys = null;
            signingKeyId = null;
        }
    }

    Jwt authenticate(String token) {
        return authenticate(token, false);
    }

    boolean isPersonalTokenClient(String clientId) {
        return mode.equals("builtin") && personalTokenClientId.equals(clientId)
                && clientRedirects.getOrDefault(clientId, Set.of()).isEmpty();
    }

    Jwt authenticateAssistant(String token) {
        if (!mode.equals("builtin"))
            throw new IllegalArgumentException("Assistant disabled");
        return authenticate(token, true);
    }

    private Jwt authenticate(String token, boolean assistant) {
        if (token != null && token.startsWith(PersonalTokens.PREFIX)) {
            if (assistant || !personalTokensEnabled
                    || !token.matches("ecpds_pat_[A-Za-z0-9_-]{22}\\.[A-Za-z0-9_-]{43}"))
                throw new IllegalArgumentException("Invalid personal token");
            var identity = operations.authenticatePersonalToken(token);
            var allowed = clientScopes.get(personalTokenClientId);
            var now = java.time.Instant.now();
            if (identity == null || !identifier(identity.subject())
                    || !personalTokenClientId.equals(identity.clientId()) || !resource.equals(identity.resource())
                    || identity.tokenId() == null
                    || !identity.tokenId().equals(token.substring(PersonalTokens.PREFIX.length(), token.indexOf('.')))
                    || identity.expiresAt() == null || !identity.expiresAt().isAfter(now) || identity.scopes() == null
                    || identity.scopes().isEmpty() || allowed == null || !allowed.containsAll(identity.scopes())
                    || !Set.of(OperationalApi.DESTINATION_SCOPE, OperationalApi.FAILURE_SCOPE)
                            .containsAll(identity.scopes()))
                throw new IllegalArgumentException("Invalid personal token identity");
            return Jwt.withTokenValue(token).header("alg", "opaque").subject(identity.subject()).issuer(issuer)
                    .audience(java.util.List.of(resource)).issuedAt(now).expiresAt(identity.expiresAt())
                    .claim("azp", personalTokenClientId).claim("client_id", personalTokenClientId)
                    .claim("session_binding", "personal-token:" + identity.tokenId())
                    .claim("scope", String.join(" ", identity.scopes())).build();
        }
        Jwt jwt = decoder.decode(token);
        String sub = jwt.getSubject();
        String azp = jwt.getClaimAsString("azp");
        String clientId = jwt.getClaimAsString("client_id");
        if (azp == null)
            azp = clientId;
        if (isPersonalTokenClient(azp))
            throw new IllegalArgumentException("Personal token client cannot use OAuth tokens");
        if (!identifier(azp) || (clientId != null && !clientId.equals(azp)) || !identifier(sub)
                || (mode.equals("external") && !subjects.containsKey(sub)) || jwt.getExpiresAt() == null
                || jwt.getIssuedAt() == null || jwt.getIssuedAt().isAfter(java.time.Instant.now().plusSeconds(30))
                || !jwt.getExpiresAt().isAfter(jwt.getIssuedAt())
                || java.time.Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt()).getSeconds() > 300
                || !(jwt.getHeaders().get("kid") instanceof String kid) || kid.isBlank()
                || !"RS256".equals(jwt.getHeaders().get("alg"))
                || (jwt.getNotBefore() != null && jwt.getNotBefore().isAfter(java.time.Instant.now().plusSeconds(30)))
                || !jwt.getExpiresAt().isAfter(java.time.Instant.now())) {
            throw new IllegalArgumentException("Invalid token claims");
        }
        if (mode.equals("builtin")) {
            String binding = jwt.getClaimAsString("session_binding");
            if (binding == null || binding.isBlank() || !host.isSessionActive(sub, binding))
                throw new IllegalArgumentException("Inactive login");
        }
        Object scopeClaim = jwt.getClaims().get("scope");
        if (!(scopeClaim instanceof String scope))
            throw new IllegalArgumentException("Invalid token scope");
        Set<String> tokenScopes = new HashSet<>(Arrays.asList(scope.trim().split("\\s+")));
        Set<String> allowed = clientScopes.get(azp);
        String expectedResource = assistant ? assistantResources.get(azp) : resource;
        if (tokenScopes.isEmpty() || allowed == null || !allowed.containsAll(tokenScopes)
                || (assistant ? !tokenScopes.equals(Set.of(ASSISTANT_SCOPE)) : tokenScopes.contains(ASSISTANT_SCOPE))
                || expectedResource == null || !jwt.getAudience().contains(expectedResource)
                || (mode.equals("builtin") && !jwt.getAudience().equals(java.util.List.of(expectedResource)))) {
            throw new IllegalArgumentException("Invalid token client or scope");
        }
        return jwt;
    }

    static Set<String> csv(String value) {
        var result = new HashSet<String>();
        for (var item : value.split(","))
            if (!item.isBlank())
                result.add(item.trim());
        return Set.copyOf(result);
    }

    private static boolean identifier(String value) {
        return value != null && value.matches("[A-Za-z0-9_.@:-]{1,128}");
    }

    private static byte[] readBounded(String path) throws java.io.IOException {
        try (var input = Files.newInputStream(Path.of(path))) {
            byte[] bytes = input.readNBytes(65537);
            if (bytes.length > 65536)
                throw new IllegalArgumentException("Configuration file is too large");
            return bytes;
        }
    }

    private static String required(Properties properties, String key) {
        var value = properties.getProperty(key);
        if (value == null || value.isBlank())
            throw new IllegalArgumentException("Missing " + key);
        return value.trim();
    }

    private static int number(Properties properties, String name, int min, int max) {
        int value = Integer.parseInt(required(properties, name));
        if (value < min || value > max)
            throw new IllegalArgumentException("Invalid " + name);
        return value;
    }
}
