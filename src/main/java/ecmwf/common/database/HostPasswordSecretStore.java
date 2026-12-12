/*
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * In applying the License, ECMWF does not waive the privileges and immunities
 * granted to it by virtue of its status as an inter-governmental organization
 * nor does it submit to any jurisdiction.
 */

package ecmwf.common.database;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;

/** Persistent immutable values and destruction markers for Host credentials. */
public final class HostPasswordSecretStore {
    private final HostPasswordRotationStore rotations;

    public HostPasswordSecretStore(final ECpdsBase database) {
        rotations = database.getHostPasswordRotationStore();
    }

    public String read(final UUID reference) throws IOException {
        return rotations.work(transaction -> {
            try (final var query = transaction.prepare("getHostPasswordSecret",
                    Map.of("reference", reference.toString())); final var rows = query.executeQuery()) {
                if (!rows.next() || rows.getBoolean(2) || rows.getString(1) == null) {
                    throw new java.sql.SQLException("Host password secret is unavailable");
                }
                return rows.getString(1);
            }
        });
    }

    public void destroy(final UUID reference) throws IOException {
        rotations.work(transaction -> {
            try (final var update = transaction.prepare("destroyHostPasswordSecret",
                    Map.of("reference", reference.toString()))) {
                update.executeUpdate();
            }
            try (final var query = transaction.prepare("getHostPasswordSecret",
                    Map.of("reference", reference.toString())); final var rows = query.executeQuery()) {
                if (!rows.next() || !rows.getBoolean(2) || rows.getString(1) != null) {
                    throw new java.sql.SQLException("Host password destruction could not be confirmed");
                }
            }
            return null;
        });
    }
}
