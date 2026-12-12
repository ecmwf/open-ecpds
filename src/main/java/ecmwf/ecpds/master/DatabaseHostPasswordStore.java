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

package ecmwf.ecpds.master;

import java.io.IOException;
import java.util.UUID;

import ecmwf.common.database.ECpdsBase;
import ecmwf.common.database.HostPasswordRotationStore.Access;

final class DatabaseHostPasswordStore implements HostPasswordSecretStore {
    private final ecmwf.common.database.HostPasswordSecretStore secrets;
    private final ecmwf.common.database.HostPasswordRotationStore rotations;

    DatabaseHostPasswordStore(final ECpdsBase database) {
        secrets = new ecmwf.common.database.HostPasswordSecretStore(database);
        rotations = database.getHostPasswordRotationStore();
    }

    UUID stageNew(final Access access, final String password, final long grace) throws IOException {
        final var reference = UUID.randomUUID();
        OpenBaoPasswordStore.validatePassword(password);
        rotations.stageDatabaseSecret(access, reference, grace, password);
        return reference;
    }

    @Override
    public String read(final UUID reference) throws IOException {
        return secrets.read(reference);
    }

    @Override
    public void destroy(final UUID reference) throws IOException {
        secrets.destroy(reference);
    }

    @Override
    public void close() {
    }
}
