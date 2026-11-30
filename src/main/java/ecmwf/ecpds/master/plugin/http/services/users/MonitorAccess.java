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

import ecmwf.common.technical.Cnf;
import ecmwf.ecpds.master.plugin.http.model.users.User;

/**
 * Authentication and request classification shared by Monitor controllers.
 */
public final class MonitorAccess {

    public static final String RETURN_AFTER_LOGIN_KEY = "ecmwf.ecpds.RETURN_AFTER_LOGIN";

    private MonitorAccess() {
    }

    public static boolean isAnonymous(final User user) {
        return user == null || Cnf.at("Server", "anonymousUser", "anonymous").equals(user.getUid());
    }

    public static boolean isBackground(final String requestedWith, final String fetchMode) {
        return "XMLHttpRequest".equalsIgnoreCase(requestedWith) || fetchMode != null && !"navigate".equals(fetchMode);
    }
}
