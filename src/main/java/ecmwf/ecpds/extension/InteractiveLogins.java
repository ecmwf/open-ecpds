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

package ecmwf.ecpds.extension;

import java.io.IOException;
import java.io.Serializable;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;

import ecmwf.ecpds.extension.InteractiveLoginProvider.ExternalIdentity;

/**
 * Bounded, single-use login transactions owned by the Master. No tokens or identities come from the browser.
 */
public final class InteractiveLogins implements AutoCloseable {
    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager
            .getLogger(InteractiveLogins.class);
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final long LIFETIME = Duration.ofMinutes(5).toMillis();
    private static final int CAPACITY = 1000;

    private final InteractiveLoginProvider provider;
    private final Map<ExternalIdentity, String> users = new HashMap<>();
    private final Map<String, Attempt> pending = new HashMap<>();
    private final Clock clock;

    public record Challenge(String state, String authorizationUri) implements Serializable {
        private static final long serialVersionUID = 1L;
    }

    public enum RotationPolicy {
        LOCAL_PASSWORD, FRESH_MFA
    }

    private record Attempt(String binding, String origin, String nonce, String verifier, Instant started,
            RotationActivation rotation, RotationPolicy policy) {
    }

    public record RotationActivation(String user, long host, String destination, UUID reference, String endpoint,
            String configuration) {
        public RotationActivation(final String user, final long host, final String destination, final UUID reference) {
            this(user, host, destination, reference, null, null);
        }

        public RotationActivation {
            if (user == null || user.isBlank() || host <= 0 || destination == null || destination.isBlank()
                    || reference == null || (endpoint == null) != (configuration == null) || endpoint != null
                            && (!endpoint.matches("[0-9a-f]{64}") || !configuration.matches("[0-9a-f]{64}"))) {
                throw new IllegalArgumentException("Invalid rotation activation");
            }
        }
    }

    public static InteractiveLogins load(final String root, final Map<String, String> options,
            final Map<String, String> mappings) throws IOException {
        final var context = new ExtensionContext(root, options);
        final var configured = context.option("class");
        if (configured == null || configured.isBlank()) {
            return new InteractiveLogins(null, Map.of());
        }
        InteractiveLoginProvider provider = null;
        try {
            provider = Class.forName(configured.trim(), false, InteractiveLogins.class.getClassLoader())
                    .asSubclass(InteractiveLoginProvider.class).getConstructor().newInstance();
            if (provider.apiVersion() != Extension.API_VERSION) {
                throw new IOException("Incompatible interactive login extension API");
            }
            provider.start(context);
            final var logins = new InteractiveLogins(provider, mappings);
            LOG.info("Started InteractiveLoginProvider: {}", configured.trim());
            return logins;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError | IOException e) {
            if (provider != null) {
                closeProvider(provider);
            }
            throw new IOException("Cannot load interactive login extension: " + configured.trim(), e);
        }
    }

    public InteractiveLogins(final InteractiveLoginProvider provider, final Map<String, String> mappings)
            throws IOException {
        this(provider, mappings, Clock.systemUTC());
    }

    InteractiveLogins(final InteractiveLoginProvider provider, final Map<String, String> mappings, final Clock clock)
            throws IOException {
        this.provider = provider;
        this.clock = clock;
        users.putAll(parseMappings(mappings));
    }

    /**
     * Parses the {@code [InteractiveLoginMapping]} entries (local user to issuer and subject), refusing blank or
     * duplicate ones. Shared by the interactive login and the validation of OAuth access tokens.
     */
    public static Map<ExternalIdentity, String> parseMappings(final Map<String, String> mappings) throws IOException {
        final var result = new HashMap<ExternalIdentity, String>();
        final var json = new ObjectMapper();
        for (final var entry : mappings.entrySet()) {
            try {
                final var identity = json.readValue(entry.getValue(), ExternalIdentity.class);
                final var mappingIdentity = identity == null ? null
                        : new ExternalIdentity(identity.issuer(), identity.subject());
                if (entry.getKey().isBlank() || mappingIdentity == null
                        || result.put(mappingIdentity, entry.getKey()) != null) {
                    throw new IOException("Invalid or duplicate interactive login identity mapping");
                }
            } catch (IllegalArgumentException e) {
                throw new IOException("Invalid interactive login identity mapping", e);
            }
        }
        return result;
    }

    public String displayName() {
        return provider == null ? null : provider.displayName();
    }

    public Challenge begin(final String binding, final String origin) throws IOException {
        return begin(binding, origin, null, null);
    }

    public Challenge beginRotation(final String binding, final String origin, final RotationActivation activation,
            final RotationPolicy policy) throws IOException {
        if (activation == null || policy == null || origin == null || origin.isBlank()) {
            throw new IOException("Invalid rotation activation");
        }
        if (policy == RotationPolicy.FRESH_MFA && !users.containsValue(activation.user())) {
            throw new IOException("Fresh MFA requires an explicit identity mapping");
        }
        return begin(binding, origin, activation, policy);
    }

    private Challenge begin(final String binding, final String origin, final RotationActivation rotation,
            final RotationPolicy policy) throws IOException {
        final var local = policy == RotationPolicy.LOCAL_PASSWORD;
        if ((!local && provider == null) || binding == null || !binding.matches("[A-Za-z0-9_-]{43,128}")) {
            throw new IOException("Interactive login unavailable");
        }
        final var state = random();
        final var attempt = new Attempt(binding, origin, local ? null : random(), local ? null : random(),
                clock.instant(), rotation, policy);
        synchronized (pending) {
            pending.values().removeIf(this::expired);
            if (pending.size() >= CAPACITY) {
                throw new IOException("Too many pending interactive logins");
            }
            pending.put(state, attempt);
        }
        if (local) {
            return new Challenge(state, null);
        }
        try {
            final var pkce = challenge(attempt.verifier());
            final var uri = rotation == null ? provider.authorizationUri(state, attempt.nonce(), pkce)
                    : provider.freshMfaAuthorizationUri(state, attempt.nonce(), pkce);
            requireHttps(uri);
            return new Challenge(state, uri.toASCIIString());
        } catch (IOException | RuntimeException e) {
            synchronized (pending) {
                pending.remove(state);
            }
            throw new IOException("Cannot start interactive login");
        }
    }

    public String complete(final String state, final String binding, final String origin, final String code)
            throws IOException {
        final var attempt = consume(state, binding, origin, null, null);
        requireCode(code);
        final var identity = provider.authenticate(code, attempt.nonce(), attempt.verifier());
        final var mappedUser = users.get(new ExternalIdentity(identity.issuer(), identity.subject()));
        final var user = mappedUser == null ? identity.userId() : mappedUser;
        if (user == null) {
            throw new IOException("External identity is not mapped to a local account");
        }
        return user;
    }

    /**
     * Consumes the matching activation challenge and verifies fresh MFA when required. The caller must verify the
     * account, local password policy, and delegation before promoting the credential in the same request.
     */
    public void completeRotation(final String state, final String binding, final String origin, final String code,
            final RotationActivation activation, final RotationPolicy policy) throws IOException {
        if (activation == null || policy == null) {
            throw new IOException("Invalid rotation activation");
        }
        final var attempt = consume(state, binding, origin, activation, policy);
        if (policy == RotationPolicy.LOCAL_PASSWORD) {
            if (code != null) {
                throw new IOException("Unexpected authorization code");
            }
            return;
        }
        requireCode(code);
        final var identity = provider.authenticateFreshMfa(code, attempt.nonce(), attempt.verifier(),
                attempt.started());
        if (expired(attempt) || !attempt.rotation().user()
                .equals(users.get(new ExternalIdentity(identity.issuer(), identity.subject())))) {
            throw new IOException("Fresh MFA does not match the current account");
        }
    }

    private boolean expired(final Attempt attempt) {
        return attempt.started().plusMillis(LIFETIME).compareTo(clock.instant()) <= 0;
    }

    private Attempt consume(final String state, final String binding, final String origin,
            final RotationActivation rotation, final RotationPolicy policy) throws IOException {
        final Attempt attempt;
        synchronized (pending) {
            attempt = pending.get(state);
            if (attempt == null || expired(attempt) || attempt.policy() != policy
                    || !java.util.Objects.equals(attempt.rotation(), rotation)
                    || !java.util.Objects.equals(attempt.origin(), origin) || binding == null
                    || !MessageDigest.isEqual(attempt.binding().getBytes(StandardCharsets.UTF_8),
                            binding.getBytes(StandardCharsets.UTF_8))) {
                throw new IOException("Invalid or expired interactive login");
            }
            pending.remove(state);
        }
        return attempt;
    }

    private static void requireCode(final String code) throws IOException {
        if (code == null || code.isBlank() || code.length() > 8192) {
            throw new IOException("Invalid interactive login response");
        }
    }

    public void clear() {
        synchronized (pending) {
            pending.clear();
        }
    }

    @Override
    public void close() {
        clear();
        if (provider != null) {
            closeProvider(provider);
        }
    }

    private static void closeProvider(final InteractiveLoginProvider provider) {
        try {
            provider.close();
        } catch (IOException | RuntimeException e) {
            LOG.warn("Could not close interactive login extension {}", provider.getClass().getName());
        }
    }

    public static String random() {
        final var bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static String challenge(final String verifier) {
        try {
            return Base64.getUrlEncoder().withoutPadding().encodeToString(
                    MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public static void requireHttps(final URI uri) throws IOException {
        if (uri == null || !"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null
                || uri.getUserInfo() != null || uri.getFragment() != null) {
            throw new IOException("Interactive login requires an absolute HTTPS URL without user info or fragment");
        }
    }
}
