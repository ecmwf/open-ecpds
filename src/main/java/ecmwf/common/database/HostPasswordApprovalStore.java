/*
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at http://www.apache.org/licenses/LICENSE-2.0
 */
package ecmwf.common.database;

import java.io.IOException;
import java.io.Serializable;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.SQLException;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import ecmwf.common.ectrans.PasswordRotation;
import ecmwf.common.ectrans.PasswordRotation.Approved;
import ecmwf.common.ectrans.ECtransSetup;
import ecmwf.common.ectrans.ECtransOptions;
import ecmwf.common.ectrans.module.JSftpModule;

/** Transactional, append-only endpoint approvals and active-credential bindings. */
public final class HostPasswordApprovalStore {
    private static final String SFTP = "ecmwf.common.ectrans.module.JSftpModule";
    private static final String METHOD = "$msuser[login]:$msuser[passwd]@$msuser[host]/$msuser[dir]$target";
    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager
            .getLogger(HostPasswordApprovalStore.class);
    private final HostPasswordRotationStore rotations;

    private static final class IneligibleHost extends SQLException {
        private final String reason;

        private IneligibleHost(final String reason) {
            super("Host is ineligible");
            this.reason = reason;
        }
    }

    public record View(String address, int port, String login, String moduleClass, String fingerprint, String directory,
            String snapshot, boolean available) implements Serializable {
    }

    public record Pinned(UUID revision, Approved endpoint) {
    }

    public record Active(UUID reference, Pinned approval) {
    }

    private record Current(String revision, String fingerprint, String directory, String configuration) {
    }

    private record HostData(String address, String login, String directory, String method, String destination,
            String moduleClass, String archive, String methodValue, String hostData, String moduleName) {
    }

    HostPasswordApprovalStore(final ECpdsBase database) {
        rotations = database.getHostPasswordRotationStore();
    }

    public View read(final String user, final String destination, final long host) throws IOException {
        validateIdentity(user, destination, host);
        return rotations.work(tx -> {
            try {
                return view(tx, user, destination, host, null, null, null);
            } catch (final IneligibleHost failure) {
                LOG.warn("Host password approval unavailable: Host={}, reason={}", host, failure.reason);
                throw failure;
            }
        });
    }

    static boolean hasEligibleHost(final DataBase.ScriptTransaction tx, final String destination) throws SQLException {
        final var candidates = new java.util.ArrayList<Long>();
        try (final var query = tx.prepare("listHostPasswordGrantCandidates", Map.of("destination", destination));
                final var rows = query.executeQuery()) {
            while (rows.next()) {
                final var host = rows.getLong(1);
                if (host > 0)
                    candidates.add(host);
            }
        }
        for (final var host : candidates) {
            try {
                host(tx, host, destination);
                return true;
            } catch (final IneligibleHost ignored) {
                // Other Hosts may be eligible for this destination.
            }
        }
        return false;
    }

    public View approve(final String user, final String destination, final long host, final String expectedSnapshot,
            final String fingerprint, final String directory) throws IOException {
        validateIdentity(user, destination, host);
        if (expectedSnapshot == null || !expectedSnapshot.matches("[0-9a-f]{64}")) {
            throw new IOException("Invalid approval snapshot");
        }
        validateEndpoint(fingerprint, directory);
        return rotations.work(tx -> view(tx, user, destination, host, expectedSnapshot, fingerprint, directory));
    }

    public Optional<Pinned> currentForRotation(final String user, final String destination, final long host)
            throws IOException {
        validateIdentity(user, destination, host);
        return rotations.work(tx -> {
            authorize(tx, user, destination, host);
            return currentForRotation(tx, destination, host);
        });
    }

    static Optional<Pinned> currentForRotation(final DataBase.ScriptTransaction tx, final String destination,
            final long host) throws SQLException {
        final var current = current(tx, host);
        return current == null ? Optional.empty() : pin(host(tx, host, destination), host, current);
    }

    /**
     * Resolve only the revision attached to the active credential. It deliberately does not require the approver's
     * current grant. A null result denotes a pre-existing, statically configured active credential.
     */
    public Optional<Pinned> activeForDelivery(final String destination, final long host, final UUID reference)
            throws IOException {
        if (reference == null || destination == null || destination.isBlank() || destination.length() > 32
                || host <= 0) {
            throw new IOException("Invalid active approval request");
        }
        return rotations.work(tx -> {
            if (!HostPasswordRotationStore.lockHost(tx, host)) {
                throw new SQLException("Host is unavailable");
            }
            return activeForDelivery(tx, destination, host, reference);
        });
    }

    public Optional<Active> activeForDelivery(final String destination, final long host) throws IOException {
        if (destination == null || destination.isBlank() || destination.length() > 32 || host <= 0) {
            throw new IOException("Invalid active approval request");
        }
        return rotations.work(tx -> {
            if (!HostPasswordRotationStore.lockHost(tx, host)) {
                throw new SQLException("Host is unavailable");
            }
            final UUID reference;
            try (final var query = tx.prepare("getHostPasswordApprovedActive", Map.of("host", host));
                    final var rows = query.executeQuery()) {
                if (!rows.next()) {
                    return Optional.empty();
                }
                if (!destination.equals(rows.getString(2))) {
                    throw new SQLException("Active approval destination changed");
                }
                reference = UUID.fromString(rows.getString(1));
            }
            return Optional.of(new Active(reference, activeForDelivery(tx, destination, host, reference).orElse(null)));
        });
    }

    static Optional<Pinned> activeForDelivery(final DataBase.ScriptTransaction tx, final String destination,
            final long host, final UUID reference) throws SQLException {
        final Current bound;
        try (final var query = tx.prepare("getHostPasswordActiveApproval",
                Map.of("host", host, "reference", reference.toString())); final var rows = query.executeQuery()) {
            if (!rows.next()) {
                throw new SQLException("Active credential changed");
            }
            bound = rows.getString(1) == null ? null
                    : new Current(rows.getString(1), rows.getString(2), rows.getString(3), rows.getString(4));
            if (rows.next() || bound != null
                    && (bound.fingerprint() == null || bound.directory() == null || bound.configuration() == null)) {
                throw new SQLException("Invalid active approval binding");
            }
        }
        return bound == null ? Optional.empty() : pin(host(tx, host, destination), host, bound);
    }

    private static Optional<Pinned> pin(final HostData data, final long host, final Current current)
            throws SQLException {
        if (current == null) {
            return Optional.empty();
        }
        if (!snapshot(host, data, null).equals(current.configuration())) {
            throw new SQLException("Host approval no longer matches the Host");
        }
        try {
            validateEndpoint(current.fingerprint(), current.directory());
            final var endpoint = new Approved(SFTP, data.archive(), new JSftpModule().passwordRotation().orElseThrow(),
                    new JSftpModule.PasswordProbeEndpoint(data.address(), port(data), data.login(),
                            current.fingerprint(), current.directory()),
                    data.hostData());
            return Optional.of(new Pinned(UUID.fromString(current.revision()), endpoint));
        } catch (final IOException | IllegalArgumentException failure) {
            throw new SQLException("Invalid stored Host approval");
        }
    }

    static void recordTestedRevision(final DataBase.ScriptTransaction tx, final long host, final String destination,
            final UUID reference, final UUID revision, final String endpoint) throws SQLException {
        requireCurrentRevision(tx, host, destination, revision, endpoint);
        try (final var update = tx.prepare("setHostPasswordApprovalProbe",
                Map.of("host", host, "reference", reference.toString(), "revision", revision.toString()))) {
            update.executeUpdate();
        }
        try (final var query = tx.prepare("getHostPasswordApprovalProbe",
                Map.of("host", host, "reference", reference.toString())); final var rows = query.executeQuery()) {
            if (!rows.next() || !revision.toString().equals(rows.getString(1)) || rows.next()) {
                throw new SQLException("Approval probe binding could not be recorded");
            }
        }
    }

    static void bindTestedRevision(final DataBase.ScriptTransaction tx, final long host, final String destination,
            final UUID reference, final UUID revision, final String endpoint) throws SQLException {
        requireCurrentRevision(tx, host, destination, revision, endpoint);
        try (final var query = tx.prepare("getHostPasswordApprovalProbe",
                Map.of("host", host, "reference", reference.toString())); final var rows = query.executeQuery()) {
            if (!rows.next() || !revision.toString().equals(rows.getString(1)) || rows.next()) {
                throw new SQLException("Approval revision was not tested");
            }
        }
        try (final var update = tx.prepare("bindHostPasswordActivationApproval", Map.of("host", host, "reference",
                reference.toString(), "revision", revision.toString(), "endpoint", endpoint))) {
            if (update.executeUpdate() != 1) {
                throw new SQLException("Approval revision could not be bound to activation");
            }
        }
        try (final var delete = tx.prepare("deleteHostPasswordApprovalProbe",
                Map.of("host", host, "reference", reference.toString()))) {
            if (delete.executeUpdate() != 1) {
                throw new SQLException("Approval probe binding changed");
            }
        }
    }

    static void requireCurrentRevision(final DataBase.ScriptTransaction tx, final long host, final String destination,
            final UUID revision, final String endpoint) throws SQLException {
        if (referenceInvalid(host, destination, revision, endpoint) || !HostPasswordRotationStore.lockHost(tx, host)) {
            throw new SQLException("Invalid Host approval binding");
        }
        final var current = pin(host(tx, host, destination), host, current(tx, host))
                .orElseThrow(() -> new SQLException("Host approval is unavailable"));
        if (!revision.equals(current.revision()) || !endpoint.equals(current.endpoint().fingerprint())) {
            throw new SQLException("Host approval revision changed");
        }
    }

    private static boolean referenceInvalid(final long host, final String destination, final UUID revision,
            final String endpoint) {
        return host <= 0 || destination == null || destination.isBlank() || revision == null || endpoint == null
                || !endpoint.matches("[0-9a-f]{64}");
    }

    private static View view(final DataBase.ScriptTransaction tx, final String user, final String destination,
            final long host, final String expected, final String fingerprint, final String directory)
            throws SQLException {
        authorize(tx, user, destination, host);
        final var data = host(tx, host, destination);
        var current = current(tx, host);
        final var snapshot = snapshot(host, data, current);
        if (expected != null) {
            if (!MessageDigest.isEqual(snapshot.getBytes(StandardCharsets.US_ASCII),
                    expected.getBytes(StandardCharsets.US_ASCII))) {
                throw new SQLException("Host approval snapshot changed");
            }
            final var revision = UUID.randomUUID().toString();
            final var values = Map.<String, Object> ofEntries(Map.entry("host", host), Map.entry("revision", revision),
                    Map.entry("destination", destination), Map.entry("user", user),
                    Map.entry("address", data.address()), Map.entry("login", data.login()),
                    Map.entry("port", port(data)), Map.entry("module", data.moduleClass()),
                    Map.entry("archive", data.archive()), Map.entry("fingerprint", fingerprint),
                    Map.entry("directory", directory), Map.entry("configuration", snapshot(host, data, null)));
            try (final var insert = tx.prepare("insertHostPasswordApproval", values)) {
                if (insert.executeUpdate() != 1) {
                    throw new SQLException("Host approval could not be recorded");
                }
            }
            try (final var update = tx.prepare("setHostPasswordApprovalCurrent",
                    Map.of("host", host, "revision", revision))) {
                if (update.executeUpdate() < 1) {
                    throw new SQLException("Host approval pointer could not be updated");
                }
            }
            current = new Current(revision, fingerprint, directory, snapshot(host, data, null));
        }
        final var matches = current != null && snapshot(host, data, null).equals(current.configuration());
        return new View(data.address(), port(data), data.login(), data.moduleClass(),
                matches ? current.fingerprint() : null, matches ? current.directory() : null,
                snapshot(host, data, current), false);
    }

    private static void authorize(final DataBase.ScriptTransaction tx, final String user, final String destination,
            final long host) throws SQLException {
        if (!HostPasswordRotationStore.lockHost(tx, host)
                || !exists(tx, "getHostPasswordRotationGrant", Map.of("user", user, "destination", destination))
                || !exists(tx, "getHostPasswordOperationsGrant",
                        Map.of("user", user, "url", "/do/transfer/destination/operations/" + destination + "/"))) {
            throw new SQLException("Host approval not permitted");
        }
    }

    private static HostData host(final DataBase.ScriptTransaction tx, final long host, final String destination)
            throws SQLException {
        try (final var query = tx.prepare("getHostPasswordEligibleProbeHost", Map.of("host", host));
                final var rows = query.executeQuery()) {
            if (!rows.next()) {
                throw new IneligibleHost("inactive, unassociated, or unsupported Host or method");
            }
            final var data = new HostData(rows.getString(1), rows.getString(2), rows.getString(3), rows.getString(4),
                    rows.getString(5), rows.getString(7), value(rows.getString(8)), rows.getString(9),
                    value(rows.getString(10)), rows.getString(11));
            final var activeDestination = rows.getInt(6) == 1;
            if (rows.next()) {
                throw new IneligibleHost("Host is shared by multiple destinations");
            }
            if (!activeDestination || !destination.equals(data.destination()) || !SFTP.equals(data.moduleClass())
                    || !METHOD.equals(data.methodValue())
                    || !new JSftpModule().passwordRotation().orElseThrow().supports(data.methodValue(), data.hostData(),
                            port(data))
                    || data.address() == null || !data.address().matches("[A-Za-z0-9.:-]{1,253}")
                    || data.login() == null || !data.login().matches("[!-~]{1,255}")) {
                throw new IneligibleHost("inactive destination or unsupported SFTP configuration");
            }

            return data;
        }
    }

    private static int port(final HostData data) throws SQLException {
        try {
            return new ECtransSetup(data.moduleName(), data.hostData()).getInteger(ECtransOptions.HOST_SFTP_PORT);
        } catch (final RuntimeException failure) {
            throw new IneligibleHost("invalid SFTP port");
        }
    }

    private static Current current(final DataBase.ScriptTransaction tx, final long host) throws SQLException {
        try (final var query = tx.prepare("getHostPasswordApprovalCurrent", Map.of("host", host));
                final var rows = query.executeQuery()) {
            if (!rows.next()) {
                return null;
            }
            final var current = new Current(rows.getString(1), rows.getString(2), rows.getString(3), rows.getString(4));
            if (rows.next() || current.revision() == null || current.fingerprint() == null
                    || current.directory() == null || current.configuration() == null) {
                throw new SQLException("Invalid Host approval pointer");
            }
            return current;
        }
    }

    private static boolean exists(final DataBase.ScriptTransaction tx, final String name, final Map<String, ?> args)
            throws SQLException {
        try (final var query = tx.prepare(name, args); final var rows = query.executeQuery()) {
            return rows.next();
        }
    }

    private static String snapshot(final long host, final HostData data, final Current current) throws SQLException {
        try {
            final var digest = MessageDigest.getInstance("SHA-256");
            for (final var field : new String[] { Long.toString(host), data.address(), data.login(), data.directory(),
                    data.method(), data.destination(), data.moduleClass(), data.archive(), data.methodValue(),
                    data.hostData(), data.moduleName(), current == null ? "" : current.revision() }) {
                final var bytes = value(field).getBytes(StandardCharsets.UTF_8);
                digest.update(Integer.toString(bytes.length).getBytes(StandardCharsets.US_ASCII));
                digest.update((byte) ':');
                digest.update(bytes);
            }
            if (port(data) != 22) {
                final var bytes = Integer.toString(port(data)).getBytes(StandardCharsets.US_ASCII);
                digest.update(Integer.toString(bytes.length).getBytes(StandardCharsets.US_ASCII));
                digest.update((byte) ':');
                digest.update(bytes);
            }
            return HexFormat.of().formatHex(digest.digest());
        } catch (final NoSuchAlgorithmException failure) {
            throw new IllegalStateException(failure);
        }
    }

    private static String value(final String value) {
        return value == null ? "" : value;
    }

    private static void validateIdentity(final String user, final String destination, final long host)
            throws IOException {
        if (host <= 0 || user == null || user.isBlank() || user.length() > 32 || destination == null
                || destination.isBlank() || destination.length() > 32 || destination.indexOf('/') >= 0) {
            throw new IOException("Invalid Host approval request");
        }
    }

    static void validateEndpoint(final String fingerprint, final String directory) throws IOException {
        if (fingerprint == null || !fingerprint.matches("SHA256:[A-Za-z0-9+/]{43}") || directory == null
                || directory.length() > 1024 || !directory.matches("(?:/[A-Za-z0-9_.-]+)+")
                || directory.matches(".*/\\.{1,2}(?:/.*)?")) {
            throw new IOException("Invalid SSH fingerprint or probe directory");
        }
        try {
            final var encoded = fingerprint.substring(7);
            final var bytes = Base64.getDecoder().decode(encoded);
            if (bytes.length != 32 || !Base64.getEncoder().withoutPadding().encodeToString(bytes).equals(encoded)) {
                throw new IOException("Invalid SSH fingerprint");
            }
        } catch (final IllegalArgumentException failure) {
            throw new IOException("Invalid SSH fingerprint");
        }
    }
}
