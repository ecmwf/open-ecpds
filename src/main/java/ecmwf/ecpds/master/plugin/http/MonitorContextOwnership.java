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
package ecmwf.ecpds.master.plugin.http;

import java.util.concurrent.atomic.AtomicBoolean;

/** Exclusive ownership of the Monitor's process-wide configuration and status services. */
public final class MonitorContextOwnership {
    private static final AtomicBoolean ACTIVE = new AtomicBoolean();

    private MonitorContextOwnership() {
    }

    public static Lease acquire() {
        if (!ACTIVE.compareAndSet(false, true))
            throw new IllegalStateException("A Monitor context is already active or did not stop");
        return new Lease();
    }

    public static final class Lease implements AutoCloseable {
        private final AtomicBoolean released = new AtomicBoolean();

        private Lease() {
        }

        @Override
        public void close() {
            if (released.compareAndSet(false, true))
                ACTIVE.set(false);
        }
    }
}
