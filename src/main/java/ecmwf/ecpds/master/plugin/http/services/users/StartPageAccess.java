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

package ecmwf.ecpds.master.plugin.http.services.users;

import java.util.function.Function;

import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.model.users.UserException;

/** Determines the landing-page sections using the Monitor's existing permission rules. */
public final class StartPageAccess {
    public record Sections(boolean dataStorage, boolean transmission, boolean accessControl, boolean admin,
            boolean operations) {
    }

    private StartPageAccess() {
    }

    public static Sections sections(final User user, final Function<String, String> resource) throws UserException {
        final var data = any(user, resource, "datafile", "metadata", "transfergroup", "transferserver",
                "retrievalmonitoring", "datarates");
        final var transmission = any(user, resource, "datatransfer", "destination", "host", "transferhistory", "method",
                "module");
        final var access = any(user, resource, "user", "category", "resource", "event", "incoming", "policy",
                "history");
        final var admin = user.hasAccess(resource.apply("admin.basepath"));
        final var operations = canAccessOperations(user, resource);
        return new Sections(data, transmission, access, admin, operations);
    }

    public static boolean canAccessOperations(final User user, final Function<String, String> resource)
            throws UserException {
        final var monitoring = resource.apply("monitoring.basepath");
        final var history = resource.apply("transferhistory.basepath");
        if (monitoring == null || monitoring.isEmpty() || history == null || history.isEmpty()) {
            return false;
        }
        return (user.hasAccess(monitoring) || user.hasAccess(monitoring + "/")) && user.hasAccess(history + "/");
    }

    private static boolean any(final User user, final Function<String, String> resource, final String... keys)
            throws UserException {
        for (final var key : keys) {
            if (user.hasAccess(resource.apply(key + ".basepath"))) {
                return true;
            }
        }
        return false;
    }
}
