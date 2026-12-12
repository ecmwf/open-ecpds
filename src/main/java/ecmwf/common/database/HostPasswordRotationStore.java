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

package ecmwf.common.database;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Persistent, secret-free state for Host password rotation. */
public final class HostPasswordRotationStore {
    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager
            .getLogger(HostPasswordRotationStore.class);
    private final ECpdsBase database;

    HostPasswordRotationStore(final ECpdsBase database) {
        this.database = Objects.requireNonNull(database);
    }

    public enum State {
        STAGING, STAGED, TESTED, DISCARDING
    }

    public record Pending(UUID reference, State state, Instant createdAt, String testedEndpoint, Instant testedAt,
            String testedHostConfiguration, long retirementGraceSeconds) {
    }

    public record Access(long host, String destination, String user, String address, int port, String login) {
    }

    public ProbeHost activationSnapshot(final Access access, final UUID reference, final String endpoint)
            throws IOException {
        return work(transaction -> {
            final var snapshot = requireAccess(transaction, access);
            if (!hasActivationPrerequisites(transaction, access.host(), reference, access.destination(), access.user(),
                    endpoint, access.address(), access.port(), access.login(), Duration.ofMinutes(5))) {
                throw new SQLException("A current tested password is required for activation");
            }
            return snapshot;
        });
    }

    public void activateTested(final Access access, final UUID reference, final String endpoint,
            final String expectedConfiguration) throws IOException {
        work(transaction -> {
            activateTested(transaction, access, reference, endpoint, expectedConfiguration);
            return null;
        });
    }

    public void activateTested(final Access access, final UUID reference,
            final HostPasswordApprovalStore.Pinned approval, final String expectedConfiguration) throws IOException {
        work(transaction -> {
            final var snapshot = requireAccess(transaction, access, approval);
            if (!snapshot.fingerprint().equals(expectedConfiguration)) {
                throw new SQLException("Host configuration changed during activation");
            }
            try (final var query = transaction.prepare("lockHostPasswordStoppedDestination",
                    Map.of("destination", access.destination())); final var rows = query.executeQuery()) {
                if (!rows.next()) {
                    throw new SQLException("Destination is not stopped");
                }
            }
            final var endpoint = approval.endpoint().fingerprint();
            if (!promoteTestedPassword(transaction, access.host(), reference, access.destination(), access.user(),
                    endpoint, access.address(), access.port(), access.login(), Duration.ofMinutes(5), approval)) {
                throw new SQLException("Tested password could not be activated");
            }
            HostPasswordApprovalStore.bindTestedRevision(transaction, access.host(), access.destination(), reference,
                    approval.revision(), endpoint);
            return null;
        });
    }

    static void activateTested(final DataBase.ScriptTransaction transaction, final Access access, final UUID reference,
            final String endpoint, final String expectedConfiguration) throws SQLException {
        final var snapshot = requireAccess(transaction, access);
        if (!snapshot.fingerprint().equals(expectedConfiguration)) {
            throw new SQLException("Host configuration changed during activation");
        }
        try (final var query = transaction.prepare("lockHostPasswordStoppedDestination",
                Map.of("destination", access.destination()))) {
            try (final var rows = query.executeQuery()) {
                if (!rows.next()) {
                    throw new SQLException("Destination is not stopped");
                }
            }
        }
        if (!promoteTestedPassword(transaction, access.host(), reference, access.destination(), access.user(), endpoint,
                access.address(), access.port(), access.login(), Duration.ofMinutes(5))) {
            throw new SQLException("Tested password could not be activated");
        }
    }

    public record ProbeHost(String destination, String directory, String transferMethod, String moduleName,
            String moduleClass, String archive, String methodValue, String hostData) {
        public ProbeHost {
            archive = archive == null ? "" : archive;
            hostData = hostData == null ? "" : hostData;
        }

        public static ProbeHost of(final String destination, final Host host) {
            final var method = host.getTransferMethod();
            final var module = method == null ? null : method.getECtransModule();
            var data = host.getData();
            if (module != null) {
                try {
                    final var approved = ecmwf.common.ectrans.PasswordRotation.approved(Long.parseLong(host.getName()));
                    if (approved.matches(module.getClasse(), module.getArchive())) {
                        data = approved.capability().snapshotHostData(data);
                    }
                } catch (final IllegalArgumentException unapproved) {
                    // Legacy/unapproved Hosts retain their ordinary fingerprint; eligibility is checked separately.
                }
            }
            return new ProbeHost(destination, host.getDir(), host.getTransferMethodName(),
                    module == null ? "" : module.getName(), module == null ? "" : module.getClasse(),
                    module == null ? "" : module.getArchive(), method == null ? "" : method.getValue(), data);
        }

        public String fingerprint() {
            try {
                final var digest = MessageDigest.getInstance("SHA-256");
                for (final var value : new String[] { destination, directory, transferMethod, moduleName, moduleClass,
                        archive, methodValue, hostData }) {
                    final var bytes = value.getBytes(StandardCharsets.UTF_8);
                    digest.update(Integer.toString(bytes.length).getBytes(StandardCharsets.US_ASCII));
                    digest.update((byte) ':');
                    digest.update(bytes);
                }
                return HexFormat.of().formatHex(digest.digest());
            } catch (final NoSuchAlgorithmException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    public ProbeHost reserveEligibleProbe(final Access access, final UUID reference) throws IOException {
        final var result = work(transaction -> {
            final var snapshot = requireAccess(transaction, access);
            return reserveProbe(transaction, access.host(), reference) ? snapshot : null;
        });
        if (result == null) {
            throw new IOException("Host is ineligible or its probe limit was reached");
        }
        return result;
    }

    public ProbeHost reserveEligibleProbe(final Access access, final UUID reference,
            final HostPasswordApprovalStore.Pinned approval) throws IOException {
        final var result = work(transaction -> {
            final var snapshot = requireAccess(transaction, access, approval);
            return reserveProbe(transaction, access.host(), reference) ? snapshot : null;
        });
        if (result == null) {
            throw new IOException("Host is ineligible or its probe limit was reached");
        }
        return result;
    }

    static ProbeHost requireAccess(final DataBase.ScriptTransaction transaction, final Access access)
            throws SQLException {
        final var snapshot = eligibleProbeHost(transaction, access.host(), access.address(), access.port(),
                access.login());
        if (snapshot == null || !snapshot.destination().equals(access.destination())
                || !hasRotationGrant(transaction, access.destination(), access.user())
                || !hasDestinationOperations(transaction, access.destination(), access.user())) {
            throw new SQLException("Host rotation not permitted");
        }
        return snapshot;
    }

    static ProbeHost requireAccess(final DataBase.ScriptTransaction transaction, final Access access,
            final HostPasswordApprovalStore.Pinned approval) throws SQLException {
        HostPasswordApprovalStore.requireCurrentRevision(transaction, access.host(), access.destination(),
                approval.revision(), approval.endpoint().fingerprint());
        final var snapshot = eligibleProbeHostLocked(transaction, access.host(), access.address(), access.port(),
                access.login(), approval.endpoint());
        if (snapshot == null || !snapshot.destination().equals(access.destination())
                || !hasRotationGrant(transaction, access.destination(), access.user())
                || !hasDestinationOperations(transaction, access.destination(), access.user())) {
            throw new SQLException("Host rotation not permitted");
        }
        return snapshot;
    }

    /**
     * An empty result means the Host has never been activated. An activated Host whose approval no longer matches must
     * fail delivery rather than use its legacy password.
     */
    public Optional<UUID> findActiveForDelivery(final long host, final String destination, final String endpoint,
            final String address, final int port, final String login) throws IOException {
        return work(
                transaction -> findActiveForDelivery(transaction, host, destination, endpoint, address, port, login));
    }

    public Optional<UUID> findActiveForDispatch(final long host, final ProbeHost selectedHost, final String endpoint,
            final String address, final int port, final String login) throws IOException {
        return work(
                transaction -> findActiveForDispatch(transaction, host, selectedHost, endpoint, address, port, login));
    }

    static Optional<UUID> findActiveForDispatch(final DataBase.ScriptTransaction transaction, final long host,
            final ProbeHost selectedHost, final String endpoint, final String address, final int port,
            final String login) throws SQLException {
        if (!hasActive(transaction, host, false)) {
            return Optional.empty();
        }
        return findActiveForDelivery(transaction, host, selectedHost.destination(), endpoint, address, port, login,
                selectedHost);
    }

    public void requireLegacyDispatchAllowed(final long host, final boolean allowUnmigrated) throws IOException {
        if (work(transaction -> rejectsLegacyDispatch(transaction, host, allowUnmigrated))) {
            throw new IOException("Legacy credential dispatch is blocked for this Host");
        }
    }

    public Set<Long> blockedLegacyDispatchHosts(final List<Long> hosts, final boolean allowUnmigrated)
            throws IOException {
        if (hosts.isEmpty()) {
            return Set.of();
        }
        hosts.forEach(Objects::requireNonNull);
        return work(transaction -> {
            final Set<Long> blocked = new HashSet<>();
            try {
                for (int offset = 0; offset < hosts.size();) {
                    final int end = offset + Math.min(1000, hosts.size() - offset);
                    try (final var query = transaction.prepare("getHostPasswordLegacyDispatchBlocks",
                            Map.of("hosts", hosts.subList(offset, end))); final var rows = query.executeQuery()) {
                        while (rows.next()) {
                            blocked.add(rows.getLong(1));
                        }
                    }
                    offset = end;
                }
                return blocked;
            } catch (final SQLException e) {
                if (!allowUnmigrated || !isMissingTable(e)) {
                    throw e;
                }
                return Set.of();
            }
        });
    }

    static boolean rejectsLegacyDispatch(final DataBase.ScriptTransaction transaction, final long host,
            final boolean allowUnmigrated) throws SQLException {
        return hasHostMarker(transaction, host, allowUnmigrated, "getHostPasswordLegacyDispatchBlock");
    }

    private static boolean hasActive(final DataBase.ScriptTransaction transaction, final long host,
            final boolean allowUnmigrated) throws SQLException {
        return hasHostMarker(transaction, host, allowUnmigrated, "getHostPasswordActiveMarker");
    }

    private static boolean hasHostMarker(final DataBase.ScriptTransaction transaction, final long host,
            final boolean allowUnmigrated, final String queryName) throws SQLException {
        try (final var query = transaction.prepare(queryName, Map.of("host", host))) {
            try (final var rows = query.executeQuery()) {
                return rows.next();
            }
        } catch (final SQLException e) {
            if (allowUnmigrated && isMissingTable(e)) {
                return false;
            }
            throw e;
        }
    }

    private static boolean isMissingTable(final SQLException e) {
        return e.getErrorCode() == 1146 && "42S02".equals(e.getSQLState());
    }

    static Optional<UUID> findActiveForDelivery(final DataBase.ScriptTransaction transaction, final long host,
            final String destination, final String endpoint, final String address, final int port, final String login)
            throws SQLException {
        return findActiveForDelivery(transaction, host, destination, endpoint, address, port, login, null);
    }

    static Optional<UUID> findActiveForDelivery(final DataBase.ScriptTransaction transaction, final long host,
            final String destination, final String endpoint, final String address, final int port, final String login,
            final ProbeHost selectedHost) throws SQLException {
        if (!lockHost(transaction, host)) {
            throw new SQLException("Delivery Host is unavailable");
        }
        try (final var query = transaction.prepare("getHostPasswordApprovedActive", Map.of("host", host))) {
            try (final var rows = query.executeQuery()) {
                if (!rows.next()) {
                    return Optional.empty();
                }
                final var reference = UUID.fromString(rows.getString(1));
                final var bound = ecmwf.common.technical.Cnf
                        .at("HostPasswordRotation", "selfServiceApprovalEnabled", true)
                                ? HostPasswordApprovalStore.activeForDelivery(transaction, destination, host, reference)
                                        .orElse(null)
                                : null;
                final var current = address == null || login == null ? null
                        : bound == null ? eligibleProbeHostStatic(transaction, host, address, port, login)
                                : eligibleProbeHostLocked(transaction, host, address, port, login, bound.endpoint());
                if (current == null || !current.destination().equals(destination)
                        || !current.destination().equals(rows.getString(2)) || endpoint == null
                        || !endpoint.equals(rows.getString(3)) || !current.fingerprint().equals(rows.getString(4))
                        || selectedHost != null && !selectedHost.equals(current)) {
                    throw new SQLException("Activated credential does not match the delivery configuration");
                }
                return Optional.of(reference);
            }
        }
    }

    static ProbeHost eligibleProbeHost(final DataBase.ScriptTransaction transaction, final long host,
            final String address, final int port, final String login) throws SQLException {
        if (!lockHost(transaction, host)) {
            return null;
        }
        return eligibleProbeHostLocked(transaction, host, address, port, login);
    }

    private static ProbeHost eligibleProbeHostLocked(final DataBase.ScriptTransaction transaction, final long host,
            final String address, final int port, final String login) throws SQLException {
        if (ecmwf.common.technical.Cnf.at("HostPasswordRotation", "selfServiceApprovalEnabled", true)) {
            try (final var query = transaction.prepare("getHostPasswordEligibleProbeHost", Map.of("host", host));
                    final var rows = query.executeQuery()) {
                if (!rows.next()) {
                    return null;
                }
                final var destination = rows.getString(5);
                final var approval = HostPasswordApprovalStore.currentForRotation(transaction, destination, host)
                        .orElse(null);
                if (approval != null) {
                    return eligibleProbeHostLocked(transaction, host, address, port, login, approval.endpoint());
                }
            }
        }
        return eligibleProbeHostStatic(transaction, host, address, port, login);
    }

    private static ProbeHost eligibleProbeHostStatic(final DataBase.ScriptTransaction transaction, final long host,
            final String address, final int port, final String login) throws SQLException {
        final ecmwf.common.ectrans.PasswordRotation.Approved approved;
        try {
            approved = ecmwf.common.ectrans.PasswordRotation.approved(host);
        } catch (final IllegalArgumentException failure) {
            return null;
        }
        return eligibleProbeHostLocked(transaction, host, address, port, login, approved);
    }

    private static ProbeHost eligibleProbeHostLocked(final DataBase.ScriptTransaction transaction, final long host,
            final String address, final int port, final String login,
            final ecmwf.common.ectrans.PasswordRotation.Approved approved) throws SQLException {
        try (final var query = transaction.prepare("getHostPasswordEligibleProbeHost", Map.of("host", host))) {
            try (final var rows = query.executeQuery()) {
                if (!rows.next() || !address.equals(rows.getString(1)) || !login.equals(rows.getString(2))
                        || rows.getInt(6) != 1) {
                    return null;
                }
                if (!approved.matches(rows.getString(7), rows.getString(8)) || !address.equals(approved.host())
                        || port != approved.port() || !login.equals(approved.login())
                        || !approved.capability().supports(rows.getString(9), rows.getString(10), port)) {
                    return null;
                }
                final var snapshot = new ProbeHost(rows.getString(5), rows.getString(3), rows.getString(4),
                        rows.getString(11), rows.getString(7), rows.getString(8), rows.getString(9),
                        approved.capability().snapshotHostData(rows.getString(10)));
                return rows.next() ? null : snapshot;
            }
        }
    }

    <T> T work(final DataBase.ScriptWork<T> work) throws IOException {
        try {
            return database.scriptTransaction("ECpdsBase", work);
        } catch (final RuntimeException failure) {
            Throwable cause = failure;
            for (var depth = 0; cause != null && !(cause instanceof SQLException) && depth < 16; depth++)
                cause = cause.getCause();
            if (cause instanceof final SQLException sql && sql.getSQLState() != null)
                LOG.warn("Host password rotation database operation failed: SQLState {}, code {}", sql.getSQLState(),
                        sql.getErrorCode());
            else
                LOG.warn("Host password rotation operation failed; check Host eligibility, grants and configuration");
            throw new IOException("Host password rotation database operation failed");
        }
    }

    <T> T grantWork(final DataBase.ScriptWork<T> work) throws IOException {
        try {
            return database.scriptTransaction("ECpdsBase", work);
        } catch (final RuntimeException failure) {
            throw new IOException("Host password grant database operation failed", failure);
        }
    }

    public boolean reserve(final Access access, final UUID reference) throws IOException {
        return reserve(access, reference, 86400);
    }

    public boolean reserve(final Access access, final UUID reference, final long retirementGraceSeconds)
            throws IOException {
        validateRetirementGrace(retirementGraceSeconds);
        return work(transaction -> {
            requireAccess(transaction, access);
            if (!reserve(transaction, access.host(), reference)) {
                return false;
            }
            try (final var update = transaction.prepare("updateHostPasswordRetirementGrace", Map.of("graceSeconds",
                    retirementGraceSeconds, "host", access.host(), "reference", reference.toString()))) {
                return update.executeUpdate() == 1;
            }
        });
    }

    public void stageDatabaseSecret(final Access access, final UUID reference, final long retirementGraceSeconds,
            final String secret) throws IOException {
        validateRetirementGrace(retirementGraceSeconds);
        work(transaction -> {
            requireAccess(transaction, access);
            if (!reserve(transaction, access.host(), reference)) {
                throw new SQLException("Host password reservation is unavailable");
            }
            try (final var grace = transaction.prepare("updateHostPasswordRetirementGrace",
                    Map.of("graceSeconds", retirementGraceSeconds, "host", access.host(), "reference",
                            reference.toString()));
                    final var insert = transaction.prepare("insertHostPasswordSecret",
                            Map.of("reference", reference.toString(), "secret", secret))) {
                if (grace.executeUpdate() != 1 || insert.executeUpdate() != 1
                        || !transition(transaction, access.host(), reference, State.STAGING, State.STAGED)) {
                    throw new SQLException("Host password secret could not be staged");
                }
            }
            return null;
        });
    }

    public static void validateRetirementGrace(final long seconds) {
        if (seconds < 3600 || seconds > 30 * 86400 || seconds % 3600 != 0) {
            throw new IllegalArgumentException("Retirement grace must be a whole number of hours from 1 to 720");
        }
    }

    static boolean reserve(final DataBase.ScriptTransaction transaction, final long host, final UUID reference)
            throws SQLException {
        Objects.requireNonNull(reference);
        if (!lockHost(transaction, host) || find(transaction, host).isPresent()) {
            return false;
        }
        try (final var insert = transaction.prepare("insertHostPasswordRotation",
                Map.of("host", host, "reference", reference.toString()))) {
            return insert.executeUpdate() == 1;
        }
    }

    public Optional<Pending> find(final Access access) throws IOException {
        return work(transaction -> {
            requireAccess(transaction, access);
            return find(transaction, access.host());
        });
    }

    static Optional<Pending> find(final DataBase.ScriptTransaction transaction, final long host) throws SQLException {
        try (final var query = transaction.prepare("getHostPasswordRotation", Map.of("host", host))) {
            try (final var rows = query.executeQuery()) {
                if (!rows.next()) {
                    return Optional.empty();
                }
                final var testedAt = rows.getTimestamp(5);
                return Optional.of(new Pending(UUID.fromString(rows.getString(1)), State.valueOf(rows.getString(2)),
                        rows.getTimestamp(3).toInstant(), rows.getString(4),
                        testedAt == null ? null : testedAt.toInstant(), rows.getString(6), rows.getLong(7)));
            }
        }
    }

    public boolean markStaged(final long host, final UUID reference) throws IOException {
        return work(transaction -> transition(transaction, host, reference, State.STAGING, State.STAGED));
    }

    static boolean hasActivationPrerequisites(final DataBase.ScriptTransaction transaction, final long host,
            final UUID reference, final String destination, final String user, final String endpoint,
            final String address, final int port, final String login, final Duration maxAge) throws SQLException {
        return hasCurrentProbeProof(transaction, host, reference, destination, endpoint, address, port, login, maxAge)
                && hasRotationGrant(transaction, destination, user)
                && hasDestinationOperations(transaction, destination, user);
    }

    /**
     * Promotes a tested reference after Master step-up verification. The caller must commit or roll back the entire
     * transaction. Deliberately not exposed until delivery can consume the active reference.
     */
    static boolean promoteTestedPassword(final DataBase.ScriptTransaction transaction, final long host,
            final UUID reference, final String destination, final String user, final String endpoint,
            final String address, final int port, final String login, final Duration maxAge) throws SQLException {
        return promoteTestedPassword(transaction, host, reference, destination, user, endpoint, address, port, login,
                maxAge, null);
    }

    private static boolean promoteTestedPassword(final DataBase.ScriptTransaction transaction, final long host,
            final UUID reference, final String destination, final String user, final String endpoint,
            final String address, final int port, final String login, final Duration maxAge,
            final HostPasswordApprovalStore.Pinned approval) throws SQLException {
        final var eligible = approval == null
                ? hasActivationPrerequisites(transaction, host, reference, destination, user, endpoint, address, port,
                        login, maxAge)
                : hasCurrentProbeProof(transaction, host, reference, destination, endpoint, address, port, login,
                        maxAge, approval) && hasRotationGrant(transaction, destination, user)
                        && hasDestinationOperations(transaction, destination, user);
        if (!eligible) {
            return false;
        }
        final String active;
        try (final var query = transaction.prepare("lockHostPasswordPointers", Map.of("host", host))) {
            try (final var rows = query.executeQuery()) {
                if (rows.next()) {
                    if (rows.getString(2) != null) {
                        // Never lose track of a reference that has not been retired.
                        return false;
                    }
                    active = rows.getString(1);
                } else {
                    active = null;
                }
            }
        }
        try (final var audit = transaction.prepare("insertHostPasswordActivation",
                Map.of("destination", destination, "user", user, "host", host, "reference", reference.toString(),
                        "ageOffsetSeconds", -maxAge.toSeconds()))) {
            if (audit.executeUpdate() != 1) {
                return false;
            }
        }
        try (final var pointers = active == null
                ? transaction.prepare("insertHostPasswordActive",
                        Map.of("reference", reference.toString(), "host", host))
                : transaction.prepare("updateHostPasswordActive",
                        Map.of("reference", reference.toString(), "host", host, "activeReference", active))) {
            if (pointers.executeUpdate() != 1) {
                throw new SQLException("Password activation pointers changed");
            }
        }
        try (final var consume = transaction.prepare("deleteHostPasswordTestedRotation",
                Map.of("host", host, "reference", reference.toString()))) {
            if (consume.executeUpdate() != 1) {
                throw new SQLException("Tested password reference changed");
            }
        }
        return true;
    }

    private static boolean hasRotationGrant(final DataBase.ScriptTransaction transaction, final String destination,
            final String user) throws SQLException {
        try (final var query = transaction.prepare("getHostPasswordRotationGrant",
                Map.of("destination", destination, "user", user))) {
            try (final var rows = query.executeQuery()) {
                return rows.next();
            }
        }
    }

    private static boolean hasDestinationOperations(final DataBase.ScriptTransaction transaction,
            final String destination, final String user) throws SQLException {
        // Check the destination-specific Operations ACL, not a parent URL or a cached session category.
        try (final var query = transaction.prepare("getHostPasswordOperationsGrant",
                Map.of("user", user, "url", "/do/transfer/destination/operations/" + destination + "/"))) {
            try (final var rows = query.executeQuery()) {
                return rows.next();
            }
        }
    }

    static boolean hasCurrentProbeProof(final DataBase.ScriptTransaction transaction, final long host,
            final UUID reference, final String destination, final String endpoint, final String address, final int port,
            final String login, final Duration maxAge) throws SQLException {
        return hasCurrentProbeProof(transaction, host, reference, destination, endpoint, address, port, login, maxAge,
                null);
    }

    private static boolean hasCurrentProbeProof(final DataBase.ScriptTransaction transaction, final long host,
            final UUID reference, final String destination, final String endpoint, final String address, final int port,
            final String login, final Duration maxAge, final HostPasswordApprovalStore.Pinned approval)
            throws SQLException {
        final long seconds = maxAge.toSeconds();
        if (seconds <= 0) {
            throw new IllegalArgumentException("Invalid probe proof lifetime");
        }
        final var current = approval == null ? eligibleProbeHost(transaction, host, address, port, login)
                : eligibleProbeHostLocked(transaction, host, address, port, login, approval.endpoint());
        if (current == null || !current.destination().equals(destination)) {
            return false;
        }
        // Keep these locks until the enclosing activation transaction commits.
        try (final var query = transaction.prepare("getHostPasswordProbeProof",
                Map.of("host", host, "reference", reference.toString(), "configuration", current.fingerprint(),
                        "endpoint", endpoint, "ageOffsetSeconds", -seconds))) {
            try (final var rows = query.executeQuery()) {
                return rows.next();
            }
        }
    }

    public boolean recordPassedProbe(final long host, final UUID reference, final String endpoint,
            final ProbeHost expected, final String address, final int port, final String login) throws IOException {
        return work(transaction -> recordPassedProbe(transaction, host, reference, endpoint, expected, address, port,
                login));
    }

    public boolean recordPassedProbe(final Access access, final UUID reference,
            final HostPasswordApprovalStore.Pinned approval, final ProbeHost expected) throws IOException {
        return work(transaction -> {
            if (!expected.equals(requireAccess(transaction, access, approval))) {
                return false;
            }
            final var endpoint = approval.endpoint().fingerprint();
            try (final var update = transaction.prepare("updateHostPasswordPassedProbe",
                    Map.of("endpoint", endpoint, "configuration", expected.fingerprint(), "host", access.host(),
                            "reference", reference.toString()))) {
                if (update.executeUpdate() != 1) {
                    return false;
                }
            }
            HostPasswordApprovalStore.recordTestedRevision(transaction, access.host(), access.destination(), reference,
                    approval.revision(), endpoint);
            return true;
        });
    }

    static boolean recordPassedProbe(final DataBase.ScriptTransaction transaction, final long host,
            final UUID reference, final String endpoint, final ProbeHost expected, final String address, final int port,
            final String login) throws SQLException {
        if (endpoint == null || !endpoint.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("Invalid probe endpoint fingerprint");
        }
        if (!expected.equals(eligibleProbeHost(transaction, host, address, port, login))) {
            return false;
        }
        try (final var update = transaction.prepare("updateHostPasswordPassedProbe", Map.of("endpoint", endpoint,
                "configuration", expected.fingerprint(), "host", host, "reference", reference.toString()))) {
            return update.executeUpdate() == 1;
        }
    }

    static boolean reserveProbe(final DataBase.ScriptTransaction transaction, final long host, final UUID reference)
            throws SQLException {
        if (!lockHost(transaction, host)) {
            return false;
        }
        try (final var check = transaction.prepare("lockHostPasswordProbeCandidate",
                Map.of("host", host, "reference", reference.toString()))) {
            try (final var rows = check.executeQuery()) {
                if (!rows.next()) {
                    return false;
                }
            }
        }
        try (final var expire = transaction.prepare("deleteHostPasswordExpiredProbes", Map.of("host", host))) {
            expire.executeUpdate();
        }
        try (final var count = transaction.prepare("getHostPasswordProbeAttempts", Map.of("host", host))) {
            try (final var rows = count.executeQuery()) {
                if (rows.next() && rows.next() && rows.next()) {
                    return false;
                }
            }
        }
        try (final var insert = transaction.prepare("insertHostPasswordProbeAttempt", Map.of("host", host))) {
            if (insert.executeUpdate() != 1) {
                return false;
            }
        }
        try (final var update = transaction.prepare("updateHostPasswordProbeReset",
                Map.of("host", host, "reference", reference.toString()))) {
            return update.executeUpdate() == 1;
        }
    }

    static boolean lockHost(final DataBase.ScriptTransaction transaction, final long host) throws SQLException {
        try (final var lock = transaction.prepare("lockHostPasswordHost", Map.of("host", host))) {
            try (final var rows = lock.executeQuery()) {
                return rows.next();
            }
        }
    }

    static void requireLegacyPasswordWriteAllowed(final DataBase.ScriptTransaction transaction, final Host host)
            throws SQLException {
        final long id;
        try {
            id = Long.parseLong(host.getName());
        } catch (final RuntimeException invalid) {
            throw new SQLException("Host is unavailable for update", invalid);
        }
        if (!lockHost(transaction, id)) {
            throw new SQLException("Host is unavailable for update");
        }
        final var current = transaction.get(new Host(host.getName()));
        if (current == null) {
            throw new SQLException("Host is unavailable for update");
        }
        if (!Objects.equals(current.getPasswd(), host.getPasswd())
                && (hasHostMarker(transaction, id, false, "getHostPasswordActiveMarker")
                        || hasHostMarker(transaction, id, false, "getHostPasswordRotation"))) {
            throw new SQLException("Host password cannot be changed while rotation is active or in progress");
        }
    }

    public boolean beginDiscard(final Access access, final UUID reference) throws IOException {
        return work(transaction -> {
            requireAccess(transaction, access);
            final var host = access.host();
            try (final var update = transaction.prepare("updateHostPasswordDiscarding",
                    Map.of("host", host, "reference", reference.toString()))) {
                return update.executeUpdate() == 1 || find(transaction, host)
                        .filter(p -> p.reference().equals(reference) && p.state() == State.DISCARDING).isPresent();
            }
        });
    }

    public void finishDiscard(final long host, final UUID reference) throws IOException {
        work(transaction -> {
            try (final var delete = transaction.prepare("deleteHostPasswordDiscardedRotation",
                    Map.of("host", host, "reference", reference.toString()))) {
                delete.executeUpdate();
            }
            if (ecmwf.common.technical.Cnf.at("HostPasswordRotation", "selfServiceApprovalEnabled", true)) {
                try (final var delete = transaction.prepare("deleteHostPasswordApprovalProbe",
                        Map.of("host", host, "reference", reference.toString()))) {
                    delete.executeUpdate();
                }
            }
            return null;
        });
    }

    static boolean transition(final DataBase.ScriptTransaction transaction, final long host, final UUID reference,
            final State expected, final State next) throws SQLException {
        try (final var update = transaction.prepare("updateHostPasswordRotationState", Map.of("state", next.name(),
                "host", host, "reference", reference.toString(), "expectedState", expected.name()))) {
            return update.executeUpdate() == 1;
        }
    }
}
