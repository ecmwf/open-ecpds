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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.services.users.MonitorAccess;

/**
 * Preserves the Monitor's existing login and URL authorization behavior.
 */
public final class MonitorAuthorization {

    public enum Result {
        ALLOWED, LOGIN, LOGIN_NOAUTO, UNAUTHORIZED
    }

    private MonitorAuthorization() {
    }

    public static Result check(final HttpServletRequest request, final HttpServletResponse response,
            final String mappingPath) throws ECMWFException {
        return check(request, response, mappingPath, (user, currentPath) -> user.hasAccess(currentPath));
    }

    @FunctionalInterface
    public interface AccessCheck {
        boolean isAllowed(User user, String currentPath) throws ECMWFException;
    }

    public static Result check(final HttpServletRequest request, final HttpServletResponse response,
            final String mappingPath, final AccessCheck accessCheck) throws ECMWFException {
        final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
        final var currentPath = request.getContextPath() + request.getServletPath() + mappingPath;
        final var backgroundRequest = MonitorAccess.isBackground(request.getHeader("X-Requested-With"),
                request.getHeader("Sec-Fetch-Mode"));
        if (MonitorAccess.isAnonymous(user)) {
            response.setHeader("X-ECPDS-Session-Expired", "true");
            response.setHeader("Cache-Control", "no-store");
            if (backgroundRequest) {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                return Result.UNAUTHORIZED;
            }
            request.getSession().setAttribute(MonitorAccess.RETURN_AFTER_LOGIN_KEY, currentPath);
            return Result.LOGIN;
        }
        if (!accessCheck.isAllowed(user, currentPath)) {
            if (!backgroundRequest) {
                request.getSession().setAttribute(MonitorAccess.RETURN_AFTER_LOGIN_KEY, currentPath);
            }
            if (user.getCategories().isEmpty()) {
                request.setAttribute(MonitorMessages.ERRORS, MonitorMessages.error("errors.noAccess", user.getUid()));
            } else {
                request.setAttribute(MonitorMessages.ERRORS,
                        MonitorMessages.error("errors.accessDenied", user.getUid(), currentPath));
            }
            return Result.LOGIN_NOAUTO;
        }
        return Result.ALLOWED;
    }

    /**
     * Answers a page request that has no signed-in user: a browser navigation is sent to the login page (and returns
     * to {@code mappingPath} afterwards), a background request gets a 401.
     */
    public static org.springframework.web.servlet.ModelAndView signIn(final HttpServletRequest request,
            final HttpServletResponse response, final String mappingPath) {
        try {
            return check(request, response, mappingPath, (user, currentPath) -> false) == Result.LOGIN
                    ? new org.springframework.web.servlet.ModelAndView("forward:/do/login")
                    : null;
        } catch (final ECMWFException e) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            return null;
        }
    }
}
