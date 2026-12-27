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
 */
package ecmwf.common.database;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Map;
import java.util.regex.PatternSyntaxException;

/** Transactional administration of destination-specific rotation grants. */
public final class HostPasswordGrantStore {
    public enum Operation {
        LIST("hostPasswordGrantList"), AVAILABLE("hostPasswordGrantList"), ADD("hostPasswordGrantAdd"),
        ADD_ALL("hostPasswordGrantAdd"), DELETE("hostPasswordGrantDelete"), DELETE_ALL("hostPasswordGrantDelete");

        private final String service;

        Operation(final String service) {
            this.service = service;
        }

        public String service() {
            return service;
        }
    }

    private final HostPasswordRotationStore rotations;

    HostPasswordGrantStore(final ECpdsBase database) {
        rotations = database.getHostPasswordRotationStore();
    }

    public String[] forSelf(final String user) throws IOException {
        validate(user, 32);
        return rotations.grantWork(transaction -> {
            final var result = new ArrayList<String>();
            try (final var query = transaction.prepare("listOwnHostPasswordGrants", Map.of("user", user));
                    final var rows = query.executeQuery()) {
                while (rows.next())
                    result.add(rows.getString(1));
            }
            return result.toArray(String[]::new);
        });
    }

    public String[] forMonitor(final String actor, final String user, final String destination,
            final Operation operation) throws IOException {
        validate(actor, 32);
        return manage(user, destination, operation, transaction -> {
            if (!exists(transaction, "lockHostPasswordGrantManager", Map.of("user", actor)))
                throw new SQLException("Grant administration not permitted");
        });
    }

    public String[] forApi(final String credentials, final String user, final String destination,
            final Operation operation) throws IOException {
        final var parts = credentials == null ? new String[0] : credentials.split(":", -1);
        if (parts.length != 2 || parts[0].isBlank() || parts[1].isBlank())
            throw new IOException("Grant administration not permitted");
        return manage(user, destination, operation, transaction -> {
            final var parameters = Map.of("client", parts[0]);
            try (final var query = transaction.prepare("lockHostPasswordGrantApiClient", parameters);
                    final var rows = query.executeQuery()) {
                if (!rows.next() || rows.getInt(2) != 1
                        || !MessageDigest.isEqual(rows.getString(1).getBytes(StandardCharsets.US_ASCII),
                                ApiClient.sha256Hex(parts[1]).getBytes(StandardCharsets.US_ASCII)))
                    throw new SQLException("Grant administration not permitted");
            }
            boolean permitted = false;
            try (final var query = transaction.prepare("lockHostPasswordGrantApiPermissions", parameters);
                    final var rows = query.executeQuery()) {
                while (rows.next()) {
                    try {
                        permitted |= operation.service().matches(rows.getString(1));
                    } catch (final PatternSyntaxException ignored) {
                        // Invalid permission patterns never grant access.
                    }
                }
            }
            if (!permitted)
                throw new SQLException("Grant administration not permitted");
            try (final var update = transaction.prepare("touchApiClientLastUsed",
                    Map.of("client", parts[0], "used", System.currentTimeMillis()))) {
                update.executeUpdate();
            }
        });
    }

    @FunctionalInterface
    private interface Authorization {
        void check(DataBase.ScriptTransaction transaction) throws SQLException;
    }

    private String[] manage(final String user, final String destination, final Operation operation,
            final Authorization authorization) throws IOException {
        validate(user, 32);
        if (operation == null)
            throw new IOException("Invalid grant operation");
        if (operation == Operation.ADD || operation == Operation.DELETE)
            validate(destination, 32);
        return rotations.grantWork(transaction -> {
            authorization.check(transaction);
            if (!exists(transaction, "lockHostPasswordGrantUser", Map.of("user", user)))
                throw new SQLException("Web User not found");
            if (!exists(transaction, "lockHostPasswordGrantVisibility", Map.of()))
                throw new SQLException("Rotation grant visibility enforcement is unavailable", "ECP01");
            if (operation == Operation.AVAILABLE || operation == Operation.ADD_ALL) {
                final var visible = new ArrayList<String>();
                try (final var query = transaction.prepare("listHostPasswordVisibleDestinations", Map.of("user", user));
                        final var rows = query.executeQuery()) {
                    while (rows.next())
                        visible.add(rows.getString(1));
                }
                final var eligible = new ArrayList<String>();
                for (final var name : visible) {
                    if (HostPasswordApprovalStore.hasEligibleHost(transaction, name))
                        eligible.add(name);
                }
                if (operation == Operation.ADD_ALL) {
                    for (final var name : eligible) {
                        final var parameters = Map.of("user", user, "destination", name);
                        if (!exists(transaction, "lockHostPasswordGrant", parameters)) {
                            try (final var update = transaction.prepare("insertHostPasswordGrant", parameters)) {
                                if (update.executeUpdate() != 1)
                                    throw new SQLException("Grant changed concurrently");
                            }
                        }
                    }
                }
                return eligible.toArray(String[]::new);
            }
            if (operation == Operation.DELETE_ALL) {
                // Revokes every grant of the user, in the same transaction that lists them.
                final var granted = new ArrayList<String>();
                try (final var query = transaction.prepare("listHostPasswordGrants", Map.of("user", user));
                        final var rows = query.executeQuery()) {
                    while (rows.next())
                        granted.add(rows.getString(1));
                }
                for (final var name : granted) {
                    try (final var update = transaction.prepare("deleteHostPasswordGrant",
                            Map.of("user", user, "destination", name))) {
                        if (update.executeUpdate() != 1)
                            throw new SQLException("Grant changed concurrently");
                    }
                }
                return new String[0];
            }
            if (operation != Operation.LIST) {
                if (!exists(transaction, "lockHostPasswordGrantDestination", Map.of("destination", destination)))
                    throw new SQLException("Destination not found");
                final var parameters = Map.of("user", user, "destination", destination);
                if (operation == Operation.ADD
                        && !exists(transaction, "getHostPasswordDestinationVisibility", parameters))
                    throw new SQLException("Rotation grant requires destination visibility");
                if (operation == Operation.ADD && !HostPasswordApprovalStore.hasEligibleHost(transaction, destination))
                    throw new SQLException("Rotation grant requires an eligible dedicated SFTP Host", "ECP02");
                final var present = exists(transaction, "lockHostPasswordGrant", parameters);
                if (operation == Operation.ADD && !present || operation == Operation.DELETE && present) {
                    try (final var update = transaction.prepare(
                            operation == Operation.ADD ? "insertHostPasswordGrant" : "deleteHostPasswordGrant",
                            parameters)) {
                        if (update.executeUpdate() != 1)
                            throw new SQLException("Grant changed concurrently");
                    }
                }
                return new String[0];
            }
            final var result = new ArrayList<String>();
            try (final var query = transaction.prepare("listHostPasswordGrants", Map.of("user", user));
                    final var rows = query.executeQuery()) {
                while (rows.next())
                    result.add(rows.getString(1));
            }
            return result.toArray(String[]::new);
        });
    }

    private static boolean exists(final DataBase.ScriptTransaction transaction, final String script,
            final Map<String, String> parameters) throws SQLException {
        try (final var query = transaction.prepare(script, parameters); final var rows = query.executeQuery()) {
            return rows.next();
        }
    }

    private static void validate(final String value, final int maximum) throws IOException {
        if (value == null || value.isBlank() || value.length() > maximum)
            throw new IOException("Invalid grant identifier");
    }
}
