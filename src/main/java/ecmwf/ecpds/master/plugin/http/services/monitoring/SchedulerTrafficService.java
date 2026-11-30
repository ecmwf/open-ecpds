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

package ecmwf.ecpds.master.plugin.http.services.monitoring;

import java.util.Set;
import java.util.function.Function;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.model.users.User;

/** Builds permission-filtered scheduler traffic snapshots. */
public final class SchedulerTrafficService {
    private static final Set<String> TYPES = Set.of("Proxy", "Backup", "Replication");
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private SchedulerTrafficService() {
    }

    public static boolean isValidType(final String type) {
        return TYPES.contains(type);
    }

    @FunctionalInterface
    public interface Backend {
        Object get(String type) throws Exception;
    }

    public static ObjectNode snapshot(final String type, final User user, final Function<String, String> resource)
            throws Exception {
        return snapshot(type, user, resource, requested -> MasterManager.getMI().getSchedulerTraffic(requested));
    }

    public static ObjectNode snapshot(final String type, final User user, final Function<String, String> resource,
            final Backend backend) throws Exception {
        final ObjectNode root = MAPPER.valueToTree(backend.get(type));
        root.put("observedAt", System.currentTimeMillis());
        for (final var row : root.withArray("transfers")) {
            final var item = (ObjectNode) row;
            item.put("canViewTransfer",
                    user.hasAccess(resource.apply("datatransfer.basepath") + "/" + row.get("transferId").asLong()));
            item.put("canViewDataFile",
                    user.hasAccess(resource.apply("datafile.basepath") + "/" + row.get("dataFileId").asLong()));
            item.put("canViewDestination",
                    user.hasAccess(resource.apply("destination.basepath") + "/" + row.get("destination").asText()));
        }
        return root;
    }
}
