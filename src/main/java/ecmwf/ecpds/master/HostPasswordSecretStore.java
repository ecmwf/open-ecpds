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

interface HostPasswordSecretStore extends AutoCloseable {
    interface External extends HostPasswordSecretStore {
        void stage(UUID reference, String password) throws IOException;
    }

    String read(UUID reference) throws IOException;

    void destroy(UUID reference) throws IOException;

    @Override
    void close();
}
