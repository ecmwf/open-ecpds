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

import ecmwf.ecpds.master.plugin.http.model.users.Category;
import ecmwf.ecpds.master.plugin.http.model.users.User;

/** Shared authorization rule for editing destination metadata. */
public final class MetadataPermissions {
    private static final Set<String> EDIT_CATEGORIES = Set.of("operations", "operator");

    private MetadataPermissions() {
    }

    public static boolean canEdit(final User user) {
        try {
            if (user.hasAccess("/do/admin/metafields"))
                return true;
        } catch (final Exception ignored) {
        }
        try {
            for (final Object category : user.getCategories()) {
                if (category instanceof Category c && EDIT_CATEGORIES.contains(c.getName()))
                    return true;
            }
        } catch (final Exception ignored) {
        }
        return false;
    }
}
