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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

import ecmwf.ecpds.master.plugin.http.home.transfer.IncomingPolicyHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.IncomingUserHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.Destination;
import ecmwf.ecpds.master.plugin.http.model.transfer.IncomingUser;

/** Resolves the distinct data users associated with a destination. */
public final class DestinationDataUsers {
    private DestinationDataUsers() {
    }

    public static Map<String, List<IncomingUser>> find(final Destination destination) throws Exception {
        final var seen = new LinkedHashSet<String>();
        final List<IncomingUser> policyUsers = new ArrayList<>();
        for (final var policy : IncomingPolicyHome.findAssociatedToDestination(destination)) {
            try {
                for (final var user : IncomingUserHome.findAssociatedToIncomingPolicy(policy)) {
                    if (seen.add(user.getId())) {
                        policyUsers.add(user);
                    }
                }
            } catch (final Exception ignored) {
            }
        }
        final List<IncomingUser> directUsers = new ArrayList<>();
        for (final var user : IncomingUserHome.findDirectlyAssociatedToDestination(destination)) {
            if (seen.add(user.getId())) {
                directUsers.add(user);
            }
        }
        final Map<String, List<IncomingUser>> result = new LinkedHashMap<>();
        result.put("direct", directUsers);
        result.put("policy", policyUsers);
        return result;
    }
}
