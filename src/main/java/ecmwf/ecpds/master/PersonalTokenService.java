/*
 * Licensed under the Apache License, Version 2.0.
 * ECMWF does not waive its privileges or immunities.
 */
package ecmwf.ecpds.master;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import ecmwf.common.database.ECpdsBase;
import ecmwf.common.database.ECpdsBase.PersonalTokenRow;
import ecmwf.common.technical.Cnf;
import ecmwf.ecpds.api.OperationalApi;
import ecmwf.ecpds.api.PersonalTokens;
import ecmwf.ecpds.extension.InteractiveLogins;
import ecmwf.ecpds.extension.oidc.OAuthAccessTokenVerifier;

/** Persistent personal credentials; only complete-token digests reach storage. */
final class PersonalTokenService {
    private static final org.apache.logging.log4j.Logger AUDIT = org.apache.logging.log4j.LogManager
            .getLogger("ecmwf.ecpds.operations.audit");
    private static final SecureRandom RANDOM = new SecureRandom();
    static final int MIN_SESSION_SECONDS = 60;
    static final int MAX_SESSION_SECONDS = 3600;
    private static final int MAX_LIVE_SESSIONS = 50;
    /** Fixed policy of assistant-session tokens: read-only, narrowed per call by the owner's own permissions. */
    private static final ClientPolicy SESSION_POLICY = new ClientPolicy(PersonalTokens.ASSISTANT_CLIENT,
            Set.of(OperationalApi.DESTINATION_SCOPE, OperationalApi.FAILURE_SCOPE), Set.of("*"));
    private static final Object[] LOCKS = new Object[64];
    static {
        Arrays.setAll(LOCKS, i -> new Object());
    }

    interface Store {
        void checkSchema() throws Exception;

        List<PersonalTokenRow> list(String owner) throws Exception;

        PersonalTokenRow get(String id) throws Exception;

        void insert(PersonalTokenRow row) throws Exception;

        boolean revoke(String owner, String id) throws Exception;

        void purge(String owner, long now) throws Exception;

        /** Brings the expiry of an active token forward (never later); false when nothing changed. */
        default boolean shorten(String owner, String id, long expires) throws Exception {
            return false;
        }

        void touch(String id, long now, long before) throws Exception;

        boolean active(String owner) throws Exception;

        /** The properties of the web user, where its access token limits are set. */
        default String properties(final String owner) throws Exception {
            return "";
        }
    }

    private final Store store;
    private final Clock clock;
    private final java.util.function.Supplier<PersonalTokens.Policy> policySource;
    private final java.util.concurrent.Callable<ClientPolicy> clientSource;
    private final java.util.function.UnaryOperator<String> issuerSource;
    private volatile boolean schemaChecked;
    private volatile java.util.function.BooleanSupplier oauthSwitch = PersonalTokenService::oauthEnabled;
    private volatile OAuthSource oauthSource = PersonalTokenService::configuredOAuthVerifier;
    private volatile OAuthChecker oauthVerifier;

    PersonalTokenService(final ECpdsBase base, final Clock clock) {
        this(new Store() {
            public void checkSchema() throws Exception {
                base.checkPersonalTokenStore();
            }

            public List<PersonalTokenRow> list(final String owner) throws Exception {
                return base.listPersonalTokenRows(owner);
            }

            public PersonalTokenRow get(final String id) throws Exception {
                return base.getPersonalTokenRow(id);
            }

            public void insert(final PersonalTokenRow row) throws Exception {
                base.insertPersonalToken(row);
            }

            public boolean revoke(final String owner, final String id) throws Exception {
                return base.revokePersonalToken(owner, id);
            }

            public boolean shorten(final String owner, final String id, final long expires) throws Exception {
                return base.shortenPersonalToken(owner, id, expires);
            }

            public void purge(final String owner, final long now) throws Exception {
                base.purgePersonalTokens(owner, now);
            }

            public void touch(final String id, final long now, final long before) throws Exception {
                base.touchPersonalToken(id, now, before);
            }

            public boolean active(final String owner) throws Exception {
                return base.isOperationalSubjectActive(owner);
            }

            public String properties(final String owner) throws Exception {
                return base.getOperationalSubjectProperties(owner);
            }
        }, clock, PersonalTokenService::configuredPolicy, PersonalTokenService::configuredClientPolicy,
                PersonalTokenService::configuredIssuer);
    }

    PersonalTokenService(final Store store, final Clock clock,
            final java.util.function.Supplier<PersonalTokens.Policy> policySource,
            final java.util.concurrent.Callable<ClientPolicy> clientSource,
            final java.util.function.UnaryOperator<String> issuerSource) {
        this.store = store;
        this.clock = clock;
        this.policySource = policySource;
        this.clientSource = clientSource;
        this.issuerSource = issuerSource;
    }

    /** Client recorded with every user-created personal token. */
    static final String PERSONAL_CLIENT = "monitor-personal-tokens";

    /**
     * The MCP resource URLs the Master accepts, one per Monitor public address: the configured
     * {@code [OperationalApi] audience} (a comma or space separated list of full resource URLs), or the Monitor public
     * URLs (system property {@code monitor.publicUrl}, from {@code MONITOR_PUBLIC_URL}, also a list) each followed by
     * {@code /mcp/}. Empty when neither is set, which keeps the feature off.
     */
    static List<String> audiences() {
        final var configured = Cnf.at("OperationalApi", "audience", "").trim();
        if (!configured.isEmpty())
            return parseAudiences(configured, false);
        return parseAudiences(System.getProperty("monitor.publicUrl", ""), true);
    }

    /** Splits a list of URLs and drops duplicates; with {@code origins} each one gets {@code /mcp/} appended. */
    static List<String> parseAudiences(final String value, final boolean origins) {
        final var result = new java.util.LinkedHashSet<String>();
        for (final var item : value == null ? new String[0] : value.trim().split("[,\\s]+")) {
            if (!item.isEmpty())
                result.add(
                        origins ? (item.endsWith("/") ? item.substring(0, item.length() - 1) : item) + "/mcp/" : item);
        }
        return List.copyOf(result);
    }

    /** True when the read-only operational API is on (the default) and the Monitor's public URL is known. */
    static boolean operationalEnabled() {
        return Cnf.at("OperationalApi", "enabled", true) && !audiences().isEmpty();
    }

    static boolean enabled() {
        return operationalEnabled() && Cnf.at("OperationalApi", "personalTokensEnabled", true);
    }

    /** The issuer recorded with a token: the origin of its audience (empty when that is not a valid URL). */
    static String configuredIssuer(final String audience) {
        try {
            final var uri = java.net.URI.create(audience);
            return uri.getScheme() == null || uri.getRawAuthority() == null ? ""
                    : uri.getScheme() + "://" + uri.getRawAuthority();
        } catch (final RuntimeException e) {
            return "";
        }
    }

    PersonalTokens.Policy policy() {
        var current = policySource.get();
        while (current.enabled() && !schemaChecked) {
            checkSchema();
            current = policySource.get();
        }
        return current;
    }

    /**
     * The policy for one web user: the Master defaults, overridden by the {@code monitor.api*} properties of the user
     * (within hard ceilings). Disabled when the user may not use access tokens.
     */
    PersonalTokens.Policy policy(final String owner) {
        final var base = policy();
        var limits = WebUserApiLimits.DEFAULT;
        try {
            limits = WebUserApiLimits.of(store.properties(owner));
        } catch (final Exception e) {
            // The defaults apply when the properties cannot be read.
        }
        final var max = WebUserApiLimits.effective(limits.maxTokenDays(), base.maxDays(),
                WebUserApiLimits.MAX_TOKEN_DAYS);
        return new PersonalTokens.Policy(base.enabled() && limits.enabled(), Math.min(base.defaultDays(), max), max,
                WebUserApiLimits
                        .effective(limits.maxActiveTokens(), base.maxActive(), WebUserApiLimits.MAX_ACTIVE_TOKENS),
                base.resource(), base.resources(), limits.concurrent(),
                (limits.maxConcurrent() > 0 ? PersonalTokens.Policy.OWN_CONCURRENT : 0)
                        | (limits.maxActiveTokens() > 0 ? PersonalTokens.Policy.OWN_ACTIVE : 0)
                        | (limits.maxTokenDays() > 0 ? PersonalTokens.Policy.OWN_DAYS : 0));
    }

    private void checkSchema() {
        if (schemaChecked)
            return;
        synchronized (this) {
            if (!schemaChecked && policySource.get().enabled()) {
                try {
                    store.checkSchema();
                    schemaChecked = true;
                } catch (final Exception e) {
                    throw new OperationalApi.ApiException(OperationalApi.Error.UNAVAILABLE);
                }
            }
        }
    }

    private static PersonalTokens.Policy configuredPolicy() {
        return boundedPolicy(enabled(), Cnf.at("OperationalApi", "personalTokenDefaultDays", 7),
                Cnf.at("OperationalApi", "personalTokenMaxDays", 30),
                Cnf.at("OperationalApi", "personalTokenMaxActive", 10), audiences());
    }

    static PersonalTokens.Policy boundedPolicy(final boolean enabled, final int configuredDefault,
            final int configuredMax, final int configuredActive, final List<String> resources) {
        final var max = Math.clamp(configuredMax, 1, 365);
        final var days = Math.clamp(configuredDefault, 1, max);
        final var active = Math.clamp(configuredActive, 1, 100);
        return new PersonalTokens.Policy(enabled, days, max, active, resources.isEmpty() ? "" : resources.getFirst(),
                resources);
    }

    List<PersonalTokens.Token> list(final String owner) throws Exception {
        requireEnabled();
        return store.list(owner).stream().filter(row -> !isSession(row)).map(PersonalTokenService::metadata).toList();
    }

    /** Selects the resource a new token is bound to: one of the configured ones (null: the first). */
    private static String resourceFor(final PersonalTokens.Policy policy, final String requested) {
        final var resource = requested == null || requested.isEmpty() ? policy.resource() : requested;
        if (resource == null || resource.isEmpty() || !policy.resources().contains(resource))
            throw new OperationalApi.ApiException(OperationalApi.Error.INVALID_ARGUMENT);
        return resource;
    }

    PersonalTokens.Issued create(final String owner, final String label, final int days, final String requested)
            throws Exception {
        return issue(owner, label, days, requested, null);
    }

    /** A token for a paired mobile application: the same token, marked with the start of its renewal chain. */
    PersonalTokens.Issued createMobile(final String owner, final String label, final int days, final String requested)
            throws Exception {
        return issue(owner, label, days, requested, clock.millis());
    }

    private PersonalTokens.Issued issue(final String owner, final String label, final int days, final String requested,
            final Long chain) throws Exception {
        requireEnabled();
        final var policy = policy(owner);
        if (!policy.enabled())
            throw forbidden();
        final var resource = resourceFor(policy, requested);
        final var name = label == null ? "" : label.strip();
        if (name.isEmpty() || name.length() > 100 || name.codePoints().anyMatch(Character::isISOControl) || days < 1
                || days > policy.maxDays())
            throw new OperationalApi.ApiException(OperationalApi.Error.INVALID_ARGUMENT);
        final var client = clientSource.call();
        synchronized (LOCKS[(owner.hashCode() & Integer.MAX_VALUE) % LOCKS.length]) {
            requireEnabled();
            final var now = clock.instant();
            store.purge(owner, now.toEpochMilli());
            if (store.list(owner).stream().filter(row -> !isSession(row)).count() >= policy.maxActive())
                throw new OperationalApi.ApiException(OperationalApi.Error.INVALID_ARGUMENT);
            return insert(owner, name, client, resource, now.toEpochMilli(),
                    now.plusSeconds(days * 86400L).toEpochMilli(), chain);
        }
    }

    private PersonalTokens.Issued insert(final String owner, final String name, final ClientPolicy client,
            final String resource, final long created, final long expires, final Long chain) throws Exception {
        final var id = random(16);
        final var secret = PersonalTokens.PREFIX + id + "." + random(32);
        final var scopes = new java.util.TreeSet<>(client.scopes());
        if (chain != null)
            scopes.add(MOBILE_SCOPE + chain);
        final var row = new PersonalTokenRow(id, owner, name, digest(secret), client.id(), String.join(" ", scopes),
                client.destinations().stream().sorted().collect(Collectors.joining(" ")), issuerSource.apply(resource),
                resource, created, expires, 0, false);
        store.insert(row);
        AUDIT.info("Personal token issued: subject={} tokenId={}", owner, id);
        return new PersonalTokens.Issued(metadata(row), secret);
    }

    /**
     * Marks the tokens of paired mobile applications in the scope field (which no other code reads as a scope, and
     * which only pairing and renewal can write): {@code mobile:<milliseconds at which the first pairing happened>}.
     */
    private static final String MOBILE_SCOPE = "mobile:";

    private static Long mobileChain(final PersonalTokenRow row) {
        for (final var scope : values(row.scopes()))
            if (scope.startsWith(MOBILE_SCOPE) && scope.substring(MOBILE_SCOPE.length()).matches("[0-9]{1,15}"))
                return Long.parseLong(scope.substring(MOBILE_SCOPE.length()));
        return null;
    }

    /** The time an old token keeps working after it was renewed, so that an interrupted answer can be retried. */
    static final long RENEWAL_GRACE_MILLIS = 10 * 60_000L;

    /**
     * Renews the token of a paired mobile application: a new token replaces the presented one, which stops working
     * after a short grace. Only a valid token of a pairing chain can be renewed, only in the last part of its life
     * ({@code [OperationalApi] mobileRenewPercent}, default 30), and a chain ends after {@code mobileChainDays}
     * (default 365) in total; then the user pairs again. A refusal means "pair again" ({@code FORBIDDEN}) or "too
     * early" ({@code INVALID_ARGUMENT}).
     *
     * @param bearer
     *            the token to renew
     * @param resource
     *            the MCP address of the Monitor asking; the token must be bound to it
     */
    PersonalTokens.Issued renew(final String bearer, final String resource) throws Exception {
        requireEnabled();
        final var identity = verify(bearer).identity();
        final var old = store.get(identity.tokenId());
        final var chain = old == null ? null : mobileChain(old);
        if (old == null || chain == null || !PERSONAL_CLIENT.equals(old.client()) || resource == null
                || !resource.equals(old.resource()))
            throw forbidden();
        final var owner = old.owner();
        final var policy = policy(owner);
        if (!policy.enabled())
            throw forbidden();
        final var percent = Math.clamp(Cnf.at("OperationalApi", "mobileRenewPercent", 30), 1, 90);
        final var chainEnd = chain
                + Math.clamp(Cnf.at("OperationalApi", "mobileChainDays", 365), 30, 1095) * 86_400_000L;
        final var client = clientSource.call();
        synchronized (LOCKS[(owner.hashCode() & Integer.MAX_VALUE) % LOCKS.length]) {
            requireEnabled();
            final var now = clock.millis();
            if (chainEnd - now < 86_400_000L)
                throw forbidden();
            if ((old.expires() - now) * 100 > (old.expires() - old.created()) * percent)
                throw new OperationalApi.ApiException(OperationalApi.Error.INVALID_ARGUMENT);
            store.purge(owner, now);
            // Answers lost in transit leave tokens of the same chain behind: the new one replaces them all.
            for (final var other : store.list(owner))
                if (!other.id().equals(old.id()) && !other.revoked() && other.name().equals(old.name())
                        && chain.equals(mobileChain(other)))
                    store.revoke(owner, other.id());
            if (store.list(owner).stream().filter(row -> !isSession(row) && !row.id().equals(old.id()))
                    .count() >= policy.maxActive())
                throw new OperationalApi.ApiException(OperationalApi.Error.INVALID_ARGUMENT);
            final var days = Math.min(policy.maxDays(), PairingService.Settings.configured().days());
            final var issued = insert(owner, old.name(), client, old.resource(), now,
                    Math.min(now + days * 86_400_000L, chainEnd), chain);
            store.shorten(owner, old.id(), now + RENEWAL_GRACE_MILLIS);
            AUDIT.info("Personal token renewed: subject={} oldTokenId={} tokenId={}", owner, old.id(),
                    issued.token().id());
            return issued;
        }
    }

    /**
     * Short-lived token bound to a web session of the owner (assistant widget). It is a normal personal-token row but
     * is neither listed nor counted against the per-user maximum.
     */
    PersonalTokens.Issued createSession(final String owner, final int ttlSeconds, final String requested)
            throws Exception {
        requireEnabled();
        final var resource = resourceFor(policy(), requested);
        if (owner == null || !owner.matches("[A-Za-z0-9_.@:-]{1,128}") || ttlSeconds < MIN_SESSION_SECONDS
                || ttlSeconds > MAX_SESSION_SECONDS)
            throw new OperationalApi.ApiException(OperationalApi.Error.INVALID_ARGUMENT);
        if (!store.active(owner) || !policy(owner).enabled())
            throw forbidden();
        synchronized (LOCKS[(owner.hashCode() & Integer.MAX_VALUE) % LOCKS.length]) {
            requireEnabled();
            final var now = clock.instant();
            store.purge(owner, now.toEpochMilli());
            if (store.list(owner).stream().filter(PersonalTokenService::isSession).count() >= MAX_LIVE_SESSIONS)
                throw new OperationalApi.ApiException(OperationalApi.Error.INVALID_ARGUMENT);
            final var id = random(16);
            final var secret = PersonalTokens.PREFIX + id + "." + random(32);
            final var row = new PersonalTokenRow(id, owner, "Assistant session", digest(secret),
                    PersonalTokens.ASSISTANT_CLIENT,
                    SESSION_POLICY.scopes().stream().sorted().collect(Collectors.joining(" ")), "*",
                    issuerSource.apply(resource), resource, now.toEpochMilli(),
                    now.plusSeconds(ttlSeconds).toEpochMilli(), 0, false);
            store.insert(row);
            AUDIT.info("Assistant session issued: subject={} tokenId={}", owner, id);
            return new PersonalTokens.Issued(metadata(row), secret);
        }
    }

    /** Revokes an assistant-session token of the owner; user-created tokens are never touched here. */
    boolean revokeSession(final String owner, final String id) throws Exception {
        requireEnabled();
        if (owner == null || id == null || !id.matches("[A-Za-z0-9_-]{22}"))
            return false;
        final var row = store.get(id);
        if (row == null || !isSession(row) || !owner.equals(row.owner()))
            return false;
        final var revoked = store.revoke(owner, id);
        if (revoked)
            AUDIT.info("Assistant session revoked: subject={} tokenId={}", owner, id);
        return revoked;
    }

    private static boolean isSession(final PersonalTokenRow row) {
        return PersonalTokens.ASSISTANT_CLIENT.equals(row.client());
    }

    boolean revoke(final String owner, final String id) throws Exception {
        requireEnabled();
        if (id == null || !id.matches("[A-Za-z0-9_-]{22}"))
            return false;
        final var revoked = store.revoke(owner, id);
        if (revoked)
            AUDIT.info("Personal token revoked: subject={} tokenId={}", owner, id);
        return revoked;
    }

    /**
     * Revokes the tokens of {@code owner} on behalf of the administrator {@code actor}: the one named by {@code id}, or
     * all the active ones when {@code id} is empty. Each revocation is audited with both names.
     *
     * @return the number of tokens revoked
     */
    int revokeFor(final String actor, final String owner, final String id) throws Exception {
        requireEnabled();
        var count = 0;
        if (id == null || id.isEmpty()) {
            final var now = System.currentTimeMillis();
            for (final var row : store.list(owner)) {
                if (!isSession(row) && !row.revoked() && row.expires() > now && store.revoke(owner, row.id())) {
                    count++;
                    AUDIT.info("Personal token revoked by an administrator: subject={} tokenId={} actor={}", owner,
                            row.id(), actor);
                }
            }
        } else if (id.matches("[A-Za-z0-9_-]{22}") && store.revoke(owner, id)) {
            count = 1;
            AUDIT.info("Personal token revoked by an administrator: subject={} tokenId={} actor={}", owner, id, actor);
        }
        return count;
    }

    PersonalTokens.Identity authenticate(final String bearer) {
        try {
            return verify(bearer).identity();
        } catch (final OperationalApi.ApiException e) {
            throw e;
        } catch (final Exception e) {
            throw new OperationalApi.ApiException(OperationalApi.Error.UNAVAILABLE);
        }
    }

    OperationalApi.Caller caller(final String bearer, final String correlation) {
        try {
            final var verified = verify(bearer);
            final var identity = verified.identity();
            return new OperationalApi.Caller(issuerSource.apply(identity.resource()), identity.subject(),
                    identity.clientId(), identity.scopes(), verified.destinations(), identity.expiresAt(),
                    correlation != null && correlation.matches("[A-Za-z0-9._-]{1,64}") ? correlation
                            : UUID.randomUUID().toString());
        } catch (final OperationalApi.ApiException e) {
            throw e;
        } catch (final Exception e) {
            throw new OperationalApi.ApiException(OperationalApi.Error.UNAVAILABLE);
        }
    }

    private record Verified(PersonalTokens.Identity identity, Set<String> destinations) {
    }

    private Verified verify(final String bearer) throws Exception {
        if (bearer != null && !bearer.startsWith(PersonalTokens.PREFIX)
                && OAuthAccessTokenVerifier.looksLikeJwt(bearer))
            return verifyOAuth(bearer);
        requireEnabled();
        if (bearer == null || !bearer.matches("ecpds_pat_[A-Za-z0-9_-]{22}\\.[A-Za-z0-9_-]{43}"))
            throw forbidden();
        final var id = bearer.substring(PersonalTokens.PREFIX.length(), PersonalTokens.PREFIX.length() + 22);
        final var row = store.get(id);
        if (row == null || row.revoked() || row.expires() <= clock.millis() || !MessageDigest
                .isEqual(HexFormat.of().parseHex(row.digest()), HexFormat.of().parseHex(digest(bearer))))
            throw forbidden();
        final var client = PersonalTokens.ASSISTANT_CLIENT.equals(row.client()) ? SESSION_POLICY : clientSource.call();
        if (!client.id().equals(row.client()) || !row.issuer().equals(issuerSource.apply(row.resource()))
                || !policy().resources().contains(row.resource()) || !store.active(row.owner())
                // monitor.apiEnabled="no" in the properties of the user: its tokens stop working, but are kept.
                || !WebUserApiLimits.of(store.properties(row.owner())).enabled())
            throw forbidden();
        final var scopes = values(row.scopes()).stream().filter(client.scopes()::contains).collect(Collectors.toSet());
        if (scopes.isEmpty())
            throw forbidden();
        final var now = clock.millis();
        if (row.lastUsed() < now - 60_000)
            store.touch(id, now, now - 60_000);
        final var original = values(row.destinations());
        final var destinations = original.contains("*") ? client.destinations() : client.destinations().contains("*")
                ? original : original.stream().filter(client.destinations()::contains).collect(Collectors.toSet());
        if (destinations.isEmpty())
            throw forbidden();
        return new Verified(new PersonalTokens.Identity(row.owner(), row.client(), scopes,
                Instant.ofEpochMilli(row.expires()), id, row.resource()), destinations);
    }

    /** Builds the verifier of OAuth access tokens; replaced in tests. */
    interface OAuthSource {
        OAuthChecker create() throws Exception;
    }

    /** Validates an OAuth access token for one of the resources; the real one is {@link OAuthAccessTokenVerifier}. */
    interface OAuthChecker {
        OAuthAccessTokenVerifier.Verified verify(String bearer, java.util.Collection<String> audiences)
                throws java.io.IOException;
    }

    /** Replaces the switch and the way the verifier of OAuth access tokens is built (tests). */
    void oauthSource(final java.util.function.BooleanSupplier enabled, final OAuthSource source) {
        oauthSwitch = enabled;
        oauthSource = source;
        oauthVerifier = null;
    }

    /**
     * True when OAuth access tokens are accepted: the operational API is on and {@code [OperationalApi] oauthEnabled}
     * is set. Independent of personal tokens, so an installation can accept only the tokens of its identity provider.
     */
    static boolean oauthEnabled() {
        return operationalEnabled() && Cnf.at("OperationalApi", "oauthEnabled", false);
    }

    /**
     * The verifier configured in {@code [OperationalApi]}, completed by the options of the interactive login
     * ({@code [InteractiveLoginExtension]} issuer, jwksUri and userIdClaim), so that the Monitor login and the tokens
     * presented to the MCP endpoint trust exactly the same identity provider and match the same accounts.
     */
    private static OAuthChecker configuredOAuthVerifier() throws Exception {
        final var login = Cnf.at("InteractiveLoginExtension", java.util.Map.<String, String> of());
        final var userClaim = firstNonBlank(Cnf.at("OperationalApi", "oauthUserIdClaim", ""),
                login.getOrDefault("userIdClaim", ""));
        final var verifier = new OAuthAccessTokenVerifier(new OAuthAccessTokenVerifier.Config(
                firstNonBlank(Cnf.at("OperationalApi", "oauthIssuer", ""), login.getOrDefault("issuer", "")),
                firstNonBlank(Cnf.at("OperationalApi", "oauthJwksUri", ""), login.getOrDefault("jwksUri", "")),
                userClaim.isEmpty() ? null : userClaim, Cnf.at("OperationalApi", "oauthScope", "ecpds:read").trim(),
                Math.clamp(Cnf.at("OperationalApi", "oauthMaxTokenSeconds", 3600), 60, 86400), InteractiveLogins
                        .parseMappings(Cnf.at("InteractiveLoginMapping", java.util.Map.<String, String> of()))));
        return verifier::verify;
    }

    private static String firstNonBlank(final String first, final String second) {
        return first != null && !first.isBlank() ? first.trim() : second == null ? "" : second.trim();
    }

    private synchronized OAuthChecker oauthVerifier() throws Exception {
        if (oauthVerifier == null)
            oauthVerifier = oauthSource.create();
        return oauthVerifier;
    }

    /**
     * An OAuth access token from the identity provider of the Monitor: valid when the issuer signed it for this
     * installation and it names an active local account. The caller gets the read-only scopes of personal tokens, still
     * narrowed on every call by what the account itself may see.
     */
    private Verified verifyOAuth(final String bearer) throws Exception {
        if (!oauthSwitch.getAsBoolean())
            throw forbidden();
        final OAuthAccessTokenVerifier.Verified token;
        try {
            token = oauthVerifier().verify(bearer, policySource.get().resources());
        } catch (final OAuthAccessTokenVerifier.Rejected e) {
            AUDIT.info("OAuth access token refused: {}", e.getMessage());
            throw forbidden();
        } catch (final java.io.IOException e) {
            // The configuration or the signing keys cannot be used: an outage, not a refusal of the caller.
            AUDIT.warn("OAuth access tokens cannot be verified: {}", e.getMessage());
            throw new OperationalApi.ApiException(OperationalApi.Error.UNAVAILABLE);
        }
        final var plain = clientSource.call();
        final var client = new ClientPolicy(PersonalTokens.OAUTH_CLIENT, plain.scopes(), plain.destinations());
        if (!policySource.get().resources().contains(token.audience()) || !store.active(token.user())
                || !WebUserApiLimits.of(store.properties(token.user())).enabled()) {
            AUDIT.info("OAuth access token refused: the local account is not active or may not use the API");
            throw forbidden();
        }
        if (client.scopes().isEmpty() || client.destinations().isEmpty())
            throw forbidden();
        return new Verified(new PersonalTokens.Identity(token.user(), client.id(), client.scopes(), token.expiresAt(),
                token.tokenId(), token.audience()), client.destinations());
    }

    record ClientPolicy(String id, Set<String> scopes, Set<String> destinations) {
    }

    private static ClientPolicy configuredClientPolicy() {
        final var audiences = audiences();
        if (audiences.isEmpty() || audiences.stream().anyMatch(audience -> {
            final var issuer = configuredIssuer(audience);
            return !issuer.startsWith("https://") || issuer.length() > 2048 || !audience.startsWith("https://")
                    || audience.length() > 2048;
        }))
            throw forbidden();
        // Read-only access to the destinations the token's owner can already access: "*" is narrowed on every call
        // by the owner's own permissions, so there is no destination list to maintain.
        return new ClientPolicy(PERSONAL_CLIENT, Set.of(OperationalApi.DESTINATION_SCOPE, OperationalApi.FAILURE_SCOPE),
                Set.of("*"));
    }

    private static Set<String> values(final String value) {
        return value == null ? Set.of()
                : Arrays.stream(value.trim().split("[,\\s]+")).filter(s -> !s.isEmpty()).collect(Collectors.toSet());
    }

    private static String random(final int bytes) {
        final var value = new byte[bytes];
        RANDOM.nextBytes(value);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
    }

    private static String digest(final String value) throws Exception {
        return HexFormat.of()
                .formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.US_ASCII)));
    }

    private static PersonalTokens.Token metadata(final PersonalTokenRow row) {
        return new PersonalTokens.Token(row.id(), row.name(), Instant.ofEpochMilli(row.created()),
                Instant.ofEpochMilli(row.expires()), row.lastUsed() == 0 ? null : Instant.ofEpochMilli(row.lastUsed()),
                row.revoked());
    }

    private void requireEnabled() {
        if (!policy().enabled())
            throw forbidden();
    }

    private static OperationalApi.ApiException forbidden() {
        return new OperationalApi.ApiException(OperationalApi.Error.FORBIDDEN);
    }
}
