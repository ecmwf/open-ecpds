/*
 * Licensed under the Apache License, Version 2.0.
 * ECMWF does not waive its privileges or immunities.
 */
package ecmwf.ecpds.master;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.AlgorithmParameters;
import java.security.KeyFactory;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.ECParameterSpec;
import java.security.spec.ECPoint;
import java.security.spec.ECPublicKeySpec;
import java.time.Clock;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Base64;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.crypto.Cipher;
import javax.crypto.KDF;
import javax.crypto.KeyAgreement;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.HKDFParameterSpec;

import ecmwf.common.technical.Cnf;
import ecmwf.ecpds.api.OperationalApi.ApiException;
import ecmwf.ecpds.api.OperationalApi.Error;
import ecmwf.ecpds.api.Pairing.Description;
import ecmwf.ecpds.api.Pairing.Outcome;
import ecmwf.ecpds.api.Pairing.Started;
import ecmwf.ecpds.api.PersonalTokens;

/**
 * Pairing of a mobile application with a web user, by device code.
 *
 * <p>
 * The application asks for a request (a short user code, a hash of a device secret, a P-256 public key). The user signs
 * in to the Monitor, types the code shown in the application and approves; an ordinary personal token is then created
 * for that user and sealed (ECDH P-256, HKDF-SHA256, AES-256-GCM) to the application's public key, so that nothing but
 * the application can read it. The application collects it once with its device secret. Requests live in memory for a
 * few minutes only; the token is never kept in clear.
 */
final class PairingService {
    private static final org.apache.logging.log4j.Logger AUDIT = org.apache.logging.log4j.LogManager
            .getLogger("ecmwf.ecpds.operations.audit");
    private static final SecureRandom RANDOM = new SecureRandom();
    /** Domain separation of the key derivation and the encryption. */
    static final String INFO = "ecpds-pairing-v1";
    /** No 0, O, 1, I, L or U: the code is read from a screen and typed. */
    static final String ALPHABET = "23456789ABCDEFGHJKMNPQRSTVWXYZ";
    private static final int CODE_LENGTH = 8;
    /** The shortest time between two polls of an application, in seconds. */
    static final int INTERVAL = 3;
    private static final int WRONG_SECRETS = 3;
    private static final int WRONG_CODES = 5;
    private static final long CODE_WINDOW_MS = 10 * 60_000L;
    private static final long HOUR_MS = 3_600_000L;

    /** The settings, read from {@code [OperationalApi]}. */
    record Settings(boolean enabled, int seconds, int maxPending, int days, int perAddressPerHour) {
        static Settings configured() {
            return new Settings(PersonalTokenService.operationalEnabled() && Cnf.at("OperationalApi", "pairingEnabled",
                    false), Math.clamp(Cnf.at("OperationalApi", "pairingSeconds", 300), 60, 900),
                    Math.clamp(Cnf.at("OperationalApi", "pairingMaxPending", 200), 1, 10_000),
                    Math.clamp(Cnf.at("OperationalApi", "pairingTokenDays", 60), 1, 365),
                    Math.clamp(Cnf.at("OperationalApi", "pairingPerAddressPerHour", 10), 1, 1000));
        }
    }

    /** Creates the personal token of the approving user (the ordinary creation, with all its limits). */
    interface Issuer {
        PersonalTokens.Issued issue(String owner, String name, int days, String resource) throws Exception;
    }

    /** Revokes a token that was issued but never collected. */
    interface Revoker {
        void revoke(String owner, String tokenId) throws Exception;
    }

    private enum State {
        PENDING, APPROVED, DENIED
    }

    private static final class Request {
        final String id, code, address, resource, deviceName, platform, appVersion;
        final byte[] secretHash;
        final ECPublicKey key;
        final long created;
        long expires;
        State state = State.PENDING;
        String actor, tokenId, name, tokenExpires;
        Map<String, Object> sealed;
        int wrong;
        long lastPoll;

        Request(final String id, final String code, final String address, final String resource,
                final String deviceName, final String platform, final String appVersion, final byte[] secretHash,
                final ECPublicKey key, final long created, final long expires) {
            this.id = id;
            this.code = code;
            this.address = address;
            this.resource = resource;
            this.deviceName = deviceName;
            this.platform = platform;
            this.appVersion = appVersion;
            this.secretHash = secretHash;
            this.key = key;
            this.created = created;
            this.expires = expires;
        }
    }

    private final java.util.function.Supplier<Settings> source;
    private final Issuer issuer;
    private final Revoker revoker;
    private final Clock clock;
    private final Map<String, Request> byId = new HashMap<>();
    private final Map<String, Request> byCode = new HashMap<>();
    private final Map<String, Deque<Long>> byAddress = new HashMap<>();
    private final Map<String, Deque<Long>> wrongCodes = new HashMap<>();

    PairingService(final java.util.function.Supplier<Settings> source, final Issuer issuer, final Revoker revoker,
            final Clock clock) {
        this.source = source;
        this.issuer = issuer;
        this.revoker = revoker;
        this.clock = clock;
    }

    private Settings settings() {
        return source.get();
    }

    boolean enabled() {
        return settings().enabled();
    }

    // ---- the application (no user session: the Monitor calls on behalf of the device)

    synchronized Started start(final String address, final String resource, final String deviceName,
            final String platform, final String appVersion, final String secretHash, final String publicKey) {
        requireEnabled();
        if (deviceName == null || deviceName.isBlank() || deviceName.length() > 80
                || deviceName.codePoints().anyMatch(Character::isISOControl) || platform == null
                || !(platform.equals("ios") || platform.equals("android")) || appVersion == null
                || !appVersion.matches("[0-9A-Za-z._+-]{1,32}") || resource == null || resource.isEmpty()
                || resource.length() > 2048)
            throw new ApiException(Error.INVALID_ARGUMENT);
        final var hash = decode(secretHash, 32);
        final var key = publicKey(decode(publicKey, 65));
        final var now = clock.millis();
        sweep(now);
        final var addressKey = address == null || address.length() > 64 ? "unknown" : address;
        final var attempts = byAddress.computeIfAbsent(addressKey, k -> new ArrayDeque<>());
        while (!attempts.isEmpty() && now - attempts.peekFirst() > HOUR_MS)
            attempts.pollFirst();
        if (attempts.size() >= settings().perAddressPerHour() || byId.size() >= settings().maxPending())
            throw new ApiException(Error.RATE_LIMITED);
        if (byAddress.size() > 10_000)
            byAddress.values().removeIf(Deque::isEmpty);
        attempts.addLast(now);
        final var id = random(16);
        String code;
        do {
            final var characters = new StringBuilder();
            for (int i = 0; i < CODE_LENGTH; i++)
                characters.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
            code = characters.toString();
        } while (byCode.containsKey(code));
        final var request = new Request(id, code, addressKey, resource, deviceName.strip(), platform, appVersion, hash,
                key, now, now + settings().seconds() * 1000L);
        byId.put(id, request);
        byCode.put(code, request);
        AUDIT.info("Pairing requested: request={} device={} platform={} app={} address={}", id, deviceName.strip(),
                platform, appVersion, addressKey);
        return new Started(id, code.substring(0, 4) + "-" + code.substring(4), settings().seconds(), INTERVAL);
    }

    /** The result of a request: still pending, denied, or the sealed token (once). Anything else is {@code NOT_FOUND}. */
    synchronized Outcome redeem(final String requestId, final String secret) {
        requireEnabled();
        final var request = authenticated(requestId, secret);
        final var now = clock.millis();
        switch (request.state) {
        case PENDING -> {
            if (request.lastPoll != 0 && now - request.lastPoll < INTERVAL * 1000L - 500)
                throw new ApiException(Error.RATE_LIMITED);
            request.lastPoll = now;
            return new Outcome("pending", null, null, null, null);
        }
        case DENIED -> {
            remove(request);
            return new Outcome("denied", null, null, null, null);
        }
        default -> {
            remove(request);
            AUDIT.info("Pairing redeemed: request={} user={} tokenId={}", request.id, request.actor, request.tokenId);
            return new Outcome("approved", request.sealed, request.tokenId, request.tokenExpires, request.name);
        }
        }
    }

    /** The application gives up. A token that was already issued for it is revoked. */
    synchronized void cancel(final String requestId, final String secret) {
        requireEnabled();
        final var request = authenticated(requestId, secret);
        discard(request);
        AUDIT.info("Pairing cancelled: request={}", request.id);
    }

    // ---- the user (signed in to the Monitor; the actor is verified by the caller)

    /** Looks a request up by the code the user typed; wrong codes are counted. */
    synchronized Description describe(final String actor, final String typedCode) {
        final var request = lookup(actor, typedCode);
        return new Description(request.deviceName, request.platform, request.appVersion, request.address,
                request.created, (int) Math.max(0, (request.expires - clock.millis()) / 1000), settings().days());
    }

    /** Approves or denies the request with this code; an approval creates the token and seals it. */
    synchronized void decide(final String actor, final String typedCode, final boolean approve) throws Exception {
        final var request = lookup(actor, typedCode);
        if (!approve) {
            request.state = State.DENIED;
            request.actor = actor;
            AUDIT.info("Pairing denied: request={} user={} device={}", request.id, actor, request.deviceName);
            return;
        }
        final var name = ("Mobile: " + request.deviceName);
        final var issued = issuer.issue(actor, name.length() > 100 ? name.substring(0, 100) : name, settings().days(),
                request.resource);
        try {
            request.sealed = seal(issued.secret(), request.key, request.id);
        } catch (final Exception e) {
            // Nobody can ever read this token: do not leave it behind.
            revoker.revoke(actor, issued.token().id());
            throw new ApiException(Error.UNAVAILABLE);
        }
        request.actor = actor;
        request.tokenId = issued.token().id();
        request.name = issued.token().name();
        request.tokenExpires = issued.token().expiresAt().toString();
        request.state = State.APPROVED;
        // The application needs time to poll: an approval in the last seconds must not be revoked unread.
        request.expires = Math.max(request.expires, clock.millis() + 60_000L);
        AUDIT.info("Pairing approved: request={} user={} device={} tokenId={}", request.id, actor, request.deviceName,
                request.tokenId);
    }

    // ---- internals

    private void requireEnabled() {
        if (!settings().enabled())
            throw new ApiException(Error.NOT_FOUND);
    }

    /** The pending request of this code, or a counted refusal. */
    private Request lookup(final String actor, final String typedCode) {
        requireEnabled();
        final var now = clock.millis();
        sweep(now);
        final var failures = wrongCodes.computeIfAbsent(actor, k -> new ArrayDeque<>());
        while (!failures.isEmpty() && now - failures.peekFirst() > CODE_WINDOW_MS)
            failures.pollFirst();
        if (failures.size() >= WRONG_CODES) {
            AUDIT.info("Pairing code rejected: user={} reason=too-many-attempts", actor);
            throw new ApiException(Error.RATE_LIMITED);
        }
        final var code = normalize(typedCode);
        final var request = code == null ? null : byCode.get(code);
        if (request == null || request.state != State.PENDING) {
            failures.addLast(now);
            if (wrongCodes.size() > 10_000)
                wrongCodes.values().removeIf(Deque::isEmpty);
            AUDIT.info("Pairing code rejected: user={} reason=unknown-code", actor);
            throw new ApiException(Error.NOT_FOUND);
        }
        return request;
    }

    /** The request of this id, if the device secret matches; three wrong secrets destroy it. */
    private Request authenticated(final String requestId, final String secret) {
        sweep(clock.millis());
        final var request = requestId == null || !requestId.matches("[A-Za-z0-9_-]{22}") ? null : byId.get(requestId);
        if (request == null)
            throw new ApiException(Error.NOT_FOUND);
        byte[] candidate;
        try {
            candidate = MessageDigest.getInstance("SHA-256")
                    .digest(decode(secret, 32));
        } catch (final Exception e) {
            candidate = new byte[32];
        }
        if (!MessageDigest.isEqual(candidate, request.secretHash)) {
            if (++request.wrong >= WRONG_SECRETS) {
                AUDIT.info("Pairing destroyed: request={} reason=wrong-secret", request.id);
                discard(request);
            }
            throw new ApiException(Error.NOT_FOUND);
        }
        return request;
    }

    private void remove(final Request request) {
        byId.remove(request.id);
        byCode.remove(request.code);
    }

    /** Removes a request; a token issued for it and never collected is revoked. */
    private void discard(final Request request) {
        remove(request);
        if (request.state == State.APPROVED && request.tokenId != null) {
            try {
                revoker.revoke(request.actor, request.tokenId);
            } catch (final Exception e) {
                AUDIT.warn("Pairing token could not be revoked: request={} tokenId={}", request.id, request.tokenId);
            }
        }
    }

    private void sweep(final long now) {
        for (final Iterator<Request> it = byId.values().iterator(); it.hasNext();) {
            final var request = it.next();
            if (request.expires <= now) {
                it.remove();
                byCode.remove(request.code);
                if (request.state == State.APPROVED && request.tokenId != null) {
                    AUDIT.info("Pairing expired without collection: request={} tokenId={}", request.id,
                            request.tokenId);
                    try {
                        revoker.revoke(request.actor, request.tokenId);
                    } catch (final Exception e) {
                        AUDIT.warn("Pairing token could not be revoked: request={}", request.id);
                    }
                }
            }
        }
    }

    /** The code as stored: upper case, without spaces or a hyphen; null if it cannot be a code. */
    static String normalize(final String typed) {
        if (typed == null || typed.length() > 32)
            return null;
        final var code = typed.replace("-", "").replace(" ", "").toUpperCase(java.util.Locale.ROOT);
        return code.length() == CODE_LENGTH && code.chars().allMatch(c -> ALPHABET.indexOf(c) >= 0) ? code : null;
    }

    private static String random(final int bytes) {
        final var value = new byte[bytes];
        RANDOM.nextBytes(value);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value);
    }

    private static byte[] decode(final String value, final int length) {
        try {
            final var bytes = Base64.getUrlDecoder().decode(value);
            if (bytes.length != length)
                throw new IllegalArgumentException();
            return bytes;
        } catch (final RuntimeException e) {
            throw new ApiException(Error.INVALID_ARGUMENT);
        }
    }

    // ---- sealing: ECDH P-256, HKDF-SHA256, AES-256-GCM

    private static final ECParameterSpec P256;
    static {
        try {
            final var parameters = AlgorithmParameters.getInstance("EC");
            parameters.init(new ECGenParameterSpec("secp256r1"));
            P256 = parameters.getParameterSpec(ECParameterSpec.class);
        } catch (final Exception e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    /** A public key from its uncompressed point (65 bytes); a point that is not on the curve is refused. */
    static ECPublicKey publicKey(final byte[] point) {
        try {
            if (point.length != 65 || point[0] != 4)
                throw new IllegalArgumentException();
            final var x = new BigInteger(1, Arrays.copyOfRange(point, 1, 33));
            final var y = new BigInteger(1, Arrays.copyOfRange(point, 33, 65));
            final var p = ((java.security.spec.ECFieldFp) P256.getCurve().getField()).getP();
            if (x.compareTo(p) >= 0 || y.compareTo(p) >= 0)
                throw new IllegalArgumentException();
            final var left = y.multiply(y).mod(p);
            final var right = x.multiply(x).multiply(x).add(P256.getCurve().getA().multiply(x))
                    .add(P256.getCurve().getB()).mod(p);
            if (!left.equals(right))
                throw new IllegalArgumentException();
            return (ECPublicKey) KeyFactory.getInstance("EC")
                    .generatePublic(new ECPublicKeySpec(new ECPoint(x, y), P256));
        } catch (final Exception e) {
            throw new ApiException(Error.INVALID_ARGUMENT);
        }
    }

    /** The uncompressed point of a public key. */
    static byte[] point(final ECPublicKey key) {
        final var result = new byte[65];
        result[0] = 4;
        copy(key.getW().getAffineX(), result, 1);
        copy(key.getW().getAffineY(), result, 33);
        return result;
    }

    private static void copy(final BigInteger value, final byte[] target, final int offset) {
        final var bytes = value.toByteArray();
        final var start = Math.max(0, bytes.length - 32);
        System.arraycopy(bytes, start, target, offset + 32 - (bytes.length - start), bytes.length - start);
    }

    /** Seals a token to the application's public key; see the contract design for the format. */
    static Map<String, Object> seal(final String token, final ECPublicKey recipient, final String requestId)
            throws Exception {
        final var generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        final var ephemeral = generator.generateKeyPair();
        final var agreement = KeyAgreement.getInstance("ECDH");
        agreement.init(ephemeral.getPrivate());
        agreement.doPhase(recipient, true);
        final var shared = agreement.generateSecret();
        final var key = KDF.getInstance("HKDF-SHA256").deriveKey("AES", HKDFParameterSpec.ofExtract()
                .addIKM(shared)
                .addSalt(requestId.getBytes(StandardCharsets.UTF_8)).thenExpand(INFO.getBytes(StandardCharsets.UTF_8),
                        32));
        Arrays.fill(shared, (byte) 0);
        final var nonce = new byte[12];
        RANDOM.nextBytes(nonce);
        final var cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, nonce));
        cipher.updateAAD((INFO + "|" + requestId).getBytes(StandardCharsets.UTF_8));
        final var encoder = Base64.getUrlEncoder().withoutPadding();
        final var sealed = new LinkedHashMap<String, Object>();
        sealed.put("v", 1);
        sealed.put("ephemeralKey", encoder.encodeToString(point((ECPublicKey) ephemeral.getPublic())));
        sealed.put("nonce", encoder.encodeToString(nonce));
        sealed.put("ciphertext", encoder.encodeToString(cipher.doFinal(token.getBytes(StandardCharsets.UTF_8))));
        return sealed;
    }
}
