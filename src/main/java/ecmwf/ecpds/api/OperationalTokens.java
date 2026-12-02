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

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.SignedJWT;

/** Independent backend verification; a Monitor-supplied user name is not authority. */
public final class OperationalTokens {
    private final String issuer;
    private final String audience;
    private final boolean external;
    private final Path keys;
    private final Path clients;
    private final Clock clock;

    public OperationalTokens(final String issuer, final String audience, final boolean external, final Path keys,
            final Path clients, final Clock clock) {
        if (issuer == null || !issuer.startsWith("https://") || audience == null || !audience.startsWith("https://"))
            throw new IllegalArgumentException("Canonical HTTPS issuer and audience are required");
        this.issuer = issuer;
        this.audience = audience;
        this.external = external;
        this.keys = keys;
        this.clients = clients;
        this.clock = clock;
    }

    public OperationalApi.Caller verify(final String bearer, final String correlationId) {
        try {
            if (bearer == null || bearer.length() > 16384)
                throw denied();
            final var jwt = SignedJWT.parse(bearer);
            if (!JWSAlgorithm.RS256.equals(jwt.getHeader().getAlgorithm()) || jwt.getHeader().getKeyID() == null)
                throw denied();
            final var set = JWKSet.parse(new String(readBounded(keys), StandardCharsets.UTF_8));
            final var key = set.getKeyByKeyId(jwt.getHeader().getKeyID());
            if (!(key instanceof RSAKey rsa) || rsa.isPrivate() || rsa.size() < 2048
                    || !jwt.verify(new RSASSAVerifier(rsa.toRSAPublicKey())))
                throw denied();
            final var claims = jwt.getJWTClaimsSet();
            final var now = clock.instant();
            final var expiry = claims.getExpirationTime();
            final var issued = claims.getIssueTime();
            if (!issuer.equals(claims.getIssuer()) || !claims.getAudience().contains(audience) || expiry == null
                    || issued == null || !expiry.toInstant().isAfter(now)
                    || issued.toInstant().isAfter(now.plusSeconds(30))
                    || expiry.toInstant().isAfter(issued.toInstant().plusSeconds(300))
                    || claims.getNotBeforeTime() != null
                            && claims.getNotBeforeTime().toInstant().isAfter(now.plusSeconds(30)))
                throw denied();
            var client = claims.getStringClaim("azp");
            final var clientId = claims.getStringClaim("client_id");
            if (client == null)
                client = clientId;
            if (!identifier(client) || clientId != null && !client.equals(clientId))
                throw denied();
            final var approved = new Properties();
            approved.load(new ByteArrayInputStream(readBounded(clients)));
            final var prefix = "client." + client + ".";
            final var permitted = values(approved.getProperty(prefix + "scopes"));
            final var scopes = values(claims.getStringClaim("scope"));
            final var destinations = values(approved.getProperty(prefix + "destinations"));
            if (scopes.isEmpty() || !permitted.containsAll(scopes) || destinations.isEmpty())
                throw denied();
            final var subject = claims.getSubject();
            final var mapped = external ? approved.getProperty("subject." + subject) : subject;
            if (!identifier(subject) || !identifier(mapped))
                throw denied();
            return new OperationalApi.Caller(issuer, mapped, client, scopes, destinations, expiry.toInstant(),
                    correlationId != null && correlationId.matches("[A-Za-z0-9._-]{1,64}") ? correlationId
                            : UUID.randomUUID().toString());
        } catch (final OperationalApi.ApiException e) {
            throw e;
        } catch (final Exception e) {
            throw denied();
        }
    }

    private static boolean identifier(final String value) {
        return value != null && value.matches("[A-Za-z0-9_.@:-]{1,128}");
    }

    private static Set<String> values(final String value) {
        return value == null ? Set.of()
                : Arrays.stream(value.trim().split("[,\\s]+")).filter(s -> !s.isEmpty()).collect(Collectors.toSet());
    }

    private static byte[] readBounded(final Path file) throws java.io.IOException {
        try (var input = Files.newInputStream(file)) {
            final var bytes = input.readNBytes(65537);
            if (bytes.length > 65536)
                throw new java.io.IOException("Operational configuration is too large");
            return bytes;
        }
    }

    private static OperationalApi.ApiException denied() {
        return new OperationalApi.ApiException(OperationalApi.Error.FORBIDDEN);
    }
}
