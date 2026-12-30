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

package ecmwf.ecpds.extension.oidc;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.ParseException;
import java.time.Instant;
import java.util.Collection;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.DefaultJOSEObjectTypeVerifier;
import com.nimbusds.jose.proc.JWSVerificationKeySelector;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.util.Resource;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.proc.DefaultJWTClaimsVerifier;
import com.nimbusds.jwt.proc.DefaultJWTProcessor;

import ecmwf.ecpds.extension.InteractiveLoginProvider.ExternalIdentity;

/**
 * Validates an OAuth 2.0 access token (a signed JWT, RFC 9068 style) presented to the MCP and operations endpoints, and
 * names the local web user it stands for.
 * <p>
 * The token must be signed (RS256) by the configured issuer, be addressed to one of the MCP resource URLs of this
 * installation (its {@code aud} claim), not be expired, live no longer than the configured maximum, and carry the
 * required scope. An ID token is therefore never accepted, as its audience is the client. The local user comes from the
 * same account matching as the interactive login: an exact issuer/subject mapping first, then the configured user ID
 * claim. Nothing is created and no permission is granted here: the caller still gets only what the local account may
 * already see.
 */
public final class OAuthAccessTokenVerifier implements AutoCloseable {
    private static final int TOKEN_LIMIT = 8192;
    private static final int RESPONSE_LIMIT = 524288;
    private static final java.util.regex.Pattern JWT = java.util.regex.Pattern
            .compile("[A-Za-z0-9_-]{1,8192}\\.[A-Za-z0-9_-]{1,8192}\\.[A-Za-z0-9_-]{1,8192}");

    /**
     * The settings of the verifier.
     *
     * @param issuer
     *            the exact expected {@code iss} value
     * @param jwksUri
     *            the HTTPS address of the signing keys of the issuer
     * @param userIdClaim
     *            the claim naming the local account when no exact mapping applies (may be null)
     * @param scope
     *            the scope the token must carry
     * @param maxTokenSeconds
     *            the longest accepted life of a token ({@code exp} minus {@code iat})
     * @param mappings
     *            the exact issuer/subject to local user mappings
     */
    public record Config(String issuer, String jwksUri, String userIdClaim, String scope, int maxTokenSeconds,
            Map<ExternalIdentity, String> mappings) {
    }

    /** The outcome of a successful validation. */
    public record Verified(String user, String tokenId, Instant expiresAt, String audience) {
    }

    /** A refusal, with a fixed reason that is safe to log: it never contains any part of the token. */
    public static final class Rejected extends IOException {
        private static final long serialVersionUID = 1L;

        public Rejected(final String reason) {
            super(reason);
        }
    }

    private final Config config;
    private final DefaultJWTProcessor<SecurityContext> processor = new DefaultJWTProcessor<>();
    private AutoCloseable keys;

    /** Fetches the keys of the issuer over HTTPS, as the interactive login does. */
    public OAuthAccessTokenVerifier(final Config config) throws IOException {
        this(config, source(config));
    }

    OAuthAccessTokenVerifier(final Config config, final JWKSource<SecurityContext> source) throws IOException {
        this.config = config;
        if (config.issuer() == null || config.issuer().isBlank() || config.scope() == null
                || !config.scope().matches("[\\x21\\x23-\\x5B\\x5D-\\x7E]{1,255}") || config.maxTokenSeconds() < 60) {
            throw new IOException("Invalid OAuth access token configuration");
        }
        if (source instanceof AutoCloseable closeable) {
            keys = closeable;
        }
        processor.setJWSTypeVerifier(
                new DefaultJOSEObjectTypeVerifier<>(new JOSEObjectType("at+jwt"), JOSEObjectType.JWT, null));
        processor.setJWSKeySelector(new JWSVerificationKeySelector<>(JWSAlgorithm.RS256, source));
        final var verifier = new DefaultJWTClaimsVerifier<SecurityContext>(null,
                new JWTClaimsSet.Builder().issuer(config.issuer()).build(), Set.of("iss", "sub", "aud", "exp", "iat"));
        verifier.setMaxClockSkew(60);
        processor.setJWTClaimsSetVerifier(verifier);
    }

    private static JWKSource<SecurityContext> source(final Config config) throws IOException {
        final var jwks = endpoint(config.jwksUri());
        try {
            return JWKSourceBuilder
                    .<SecurityContext> create(jwks.toURL(),
                            url -> new Resource(get(URI.create(url.toString())), "application/json"))
                    .refreshAheadCache(false).build();
        } catch (final java.net.MalformedURLException e) {
            throw new IOException("Invalid OAuth signing key address");
        }
    }

    /** True for a string shaped like a compact JWT, whatever its content: a cheap test to route a bearer token. */
    public static boolean looksLikeJwt(final String bearer) {
        return bearer != null && bearer.length() <= TOKEN_LIMIT && JWT.matcher(bearer).matches();
    }

    /**
     * Validates the token.
     *
     * @param bearer
     *            the compact JWT
     * @param audiences
     *            the MCP resource URLs of this installation; the token must be addressed to one of them
     *
     * @return the local user, an opaque identifier of the token, its expiry and the matching audience
     *
     * @throws Rejected
     *             when the token is not acceptable
     * @throws IOException
     *             when the signing keys of the issuer cannot be read: an outage, not a fault of the token
     */
    public Verified verify(final String bearer, final Collection<String> audiences) throws IOException {
        if (!looksLikeJwt(bearer)) {
            throw new Rejected("not a JWT");
        }
        final JWTClaimsSet claims;
        try {
            claims = processor.process(bearer, null);
        } catch (final com.nimbusds.jose.KeySourceException e) {
            throw new IOException("the signing keys of the issuer cannot be read");
        } catch (final com.nimbusds.jose.JOSEException | com.nimbusds.jose.proc.BadJOSEException | ParseException
                | RuntimeException e) {
            // The library message may quote parts of the token: report the class of failure only.
            throw new Rejected("signature, issuer or time check failed (" + e.getClass().getSimpleName() + ")");
        }
        try {
            final var subject = claims.getSubject();
            if (subject == null || subject.isBlank() || subject.length() > 255) {
                throw new Rejected("invalid subject");
            }
            final var audience = claims.getAudience() == null ? null
                    : claims.getAudience().stream().filter(audiences::contains).findFirst().orElse(null);
            if (audience == null) {
                throw new Rejected("the token is not addressed to this server");
            }
            final var issued = claims.getIssueTime().toInstant();
            final var expires = claims.getExpirationTime().toInstant();
            if (issued.isAfter(Instant.now().plusSeconds(60)) || !expires.isAfter(issued)
                    || expires.getEpochSecond() - issued.getEpochSecond() > config.maxTokenSeconds()) {
                throw new Rejected("the token lives longer than allowed");
            }
            if (!scopes(claims).contains(config.scope())) {
                throw new Rejected("the required scope is missing");
            }
            final var mapped = config.mappings().get(new ExternalIdentity(claims.getIssuer(), subject));
            final String user;
            if (mapped != null) {
                user = mapped;
            } else {
                final var claim = config.userIdClaim() == null ? null : claims.getClaim(config.userIdClaim());
                user = claim instanceof String value && !value.isBlank() && value.length() <= 255 ? value : null;
            }
            if (user == null) {
                throw new Rejected("the identity is not mapped to a local account");
            }
            return new Verified(user, "oauth-" + digest(bearer).substring(0, 16), expires, audience);
        } catch (final ParseException | IllegalArgumentException e) {
            throw new Rejected("invalid claims");
        }
    }

    /** The scopes of the token: the space separated {@code scope} claim and, as some providers send it, {@code scp}. */
    private static Set<String> scopes(final JWTClaimsSet claims) throws ParseException {
        final var result = new java.util.HashSet<String>();
        final var scope = claims.getClaim("scope");
        if (scope instanceof String text) {
            result.addAll(List.of(text.trim().split("\\s+")));
        }
        final var list = claims.getClaim("scp");
        if (list instanceof String text) {
            result.addAll(List.of(text.trim().split("\\s+")));
        } else if (list instanceof Collection<?> items) {
            items.stream().filter(String.class::isInstance).map(String.class::cast).forEach(result::add);
        }
        return result;
    }

    private static String digest(final String value) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (final java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Fixed HTTPS address, no redirects, bounded response size and socket waits. */
    private static String get(final URI uri) throws IOException {
        final var connection = (HttpURLConnection) uri.toURL().openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(10000);
        connection.setRequestProperty("Accept", "application/json");
        try {
            if (connection.getResponseCode() != 200) {
                throw new IOException("OAuth signing key request failed");
            }
            try (final var in = connection.getInputStream()) {
                final var bytes = in.readNBytes(RESPONSE_LIMIT + 1);
                if (bytes.length > RESPONSE_LIMIT) {
                    throw new IOException("OAuth signing key response too large");
                }
                return new String(bytes, StandardCharsets.UTF_8);
            }
        } finally {
            connection.disconnect();
        }
    }

    private static URI endpoint(final String value) throws IOException {
        try {
            final var uri = URI.create(value == null ? "" : value);
            ecmwf.ecpds.extension.InteractiveLogins.requireHttps(uri);
            if (uri.getQuery() != null) {
                throw new IOException("OAuth signing key address must not contain query parameters");
            }
            return uri;
        } catch (final IllegalArgumentException e) {
            throw new IOException("Invalid OAuth signing key address");
        }
    }

    @Override
    public void close() throws IOException {
        if (keys != null) {
            try {
                keys.close();
            } catch (final Exception e) {
                throw new IOException("OAuth signing key cache did not close", e);
            }
        }
    }
}
