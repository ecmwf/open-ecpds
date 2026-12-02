package ecmwf.ecpds.assistant;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.SignedJWT;

final class AssistantCredentials {
    static final String CHAT_SCOPE = "ecpds:assistant:chat";
    static final String KNOWLEDGE_SCOPE = "ecpds:knowledge:read";
    private final AssistantSettings settings;
    private final Map<String, RSAKey> keys;

    record Identity(String issuer, String subject, String client, String binding, Instant expiresAt) {
        boolean sameOwner(Identity other) {
            return issuer.equals(other.issuer) && subject.equals(other.subject) && client.equals(other.client)
                    && binding.equals(other.binding);
        }

        String owner() {
            return issuer + "\n" + subject + "\n" + client + "\n" + binding;
        }
    }

    AssistantCredentials(AssistantSettings settings) throws Exception {
        this.settings = settings;
        var result = new HashMap<String, RSAKey>();
        for (var key : JWKSet.parse(new String(AssistantSettings.read(settings.jwkSetFile(), 65536),
                java.nio.charset.StandardCharsets.UTF_8)).getKeys()) {
            if (!(key instanceof RSAKey rsa) || rsa.isPrivate() || rsa.size() < 2048 || rsa.getKeyID() == null
                    || result.putIfAbsent(rsa.getKeyID(), rsa) != null)
                throw new IllegalArgumentException("Pin uniquely identified public RSA signing keys only");
        }
        if (result.isEmpty() || result.size() > 8)
            throw new IllegalArgumentException("Invalid pinned key set");
        keys = Map.copyOf(result);
    }

    Identity chat(String token) {
        return verify(token, settings.audience(), Set.of(CHAT_SCOPE));
    }

    Identity mcp(String token) {
        return verify(token, settings.mcpAudience(), settings.knowledgeOnly() ? Set.of(KNOWLEDGE_SCOPE)
                : Set.of("ecpds:destination:read", "ecpds:failure:read"));
    }

    private Identity verify(String token, String audience, Set<String> scopes) {
        try {
            if (token == null || token.length() > 16384)
                throw new IllegalArgumentException();
            var jwt = SignedJWT.parse(token);
            var key = keys.get(jwt.getHeader().getKeyID());
            if (!JWSAlgorithm.RS256.equals(jwt.getHeader().getAlgorithm()) || key == null
                    || !jwt.verify(new RSASSAVerifier(key)))
                throw new IllegalArgumentException();
            var claims = jwt.getJWTClaimsSet();
            var now = Instant.now();
            var issued = claims.getIssueTime().toInstant();
            var expires = claims.getExpirationTime().toInstant();
            var actualScopes = Set.of(claims.getStringClaim("scope").split(" "));
            var subject = claims.getSubject();
            var client = claims.getStringClaim("client_id");
            var azp = claims.getStringClaim("azp");
            var binding = claims.getStringClaim("session_binding");
            if (!settings.monitorUrl().toString().equals(claims.getIssuer())
                    || !List.of(audience).equals(claims.getAudience()) || !actualScopes.equals(scopes)
                    || !settings.clientId().equals(client == null ? azp : client)
                    || client != null && azp != null && !client.equals(azp) || subject == null
                    || !subject.matches("[A-Za-z0-9._:@-]{1,128}") || binding == null
                    || !binding.matches("[A-Za-z0-9-]{16,128}") || issued.isAfter(now.plusSeconds(5))
                    || !expires.isAfter(now) || expires.isAfter(issued.plusSeconds(300)) || !expires.isAfter(issued)
                    || claims.getNotBeforeTime() != null && claims.getNotBeforeTime().toInstant().isAfter(now))
                throw new IllegalArgumentException();
            return new Identity(claims.getIssuer(), subject, settings.clientId(), binding, expires);
        } catch (Exception exception) {
            throw new IllegalArgumentException("Assistant authorization is invalid or expired");
        }
    }
}
