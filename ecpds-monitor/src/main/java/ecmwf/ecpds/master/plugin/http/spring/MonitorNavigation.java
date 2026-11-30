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

package ecmwf.ecpds.master.plugin.http.spring;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.web.util.HtmlUtils;

import ecmwf.ecpds.master.plugin.http.model.users.User;

/**
 * Fail-closed navigation checks matching the Monitor's authorization tags.
 */
public final class MonitorNavigation {
    private static final Logger LOG = LogManager.getLogger(MonitorNavigation.class);

    private MonitorNavigation() {
    }

    public static boolean canAccess(final User user, final String host, final String path) {
        if (user == null || path == null || path.isEmpty()) {
            return false;
        }
        try {
            return user.hasAccess(host, path);
        } catch (final Exception e) {
            LOG.warn("Cannot check navigation permission", e);
            return false;
        }
    }

    /** Returns an escaped link URL only when the user can access its path. */
    public static String link(final User user, final String host, final String contextPath, final String base,
            final String suffix) {
        if (base == null || base.isEmpty() || suffix == null) {
            return null;
        }
        final var target = base + suffix;
        final var query = target.indexOf('?');
        final var path = query > 0 ? target.substring(0, query) : target;
        return canAccess(user, host, path) ? HtmlUtils.htmlEscape(contextPath + target) : null;
    }
}
