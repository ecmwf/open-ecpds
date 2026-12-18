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

import java.nio.charset.StandardCharsets;
import java.util.Collection;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.util.UriUtils;

import ecmwf.common.database.ApiPermission;
import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.dao.Util;
import ecmwf.ecpds.master.plugin.http.home.ecuser.ApiClientHome;
import ecmwf.ecpds.master.plugin.http.model.ecuser.ApiClient;
import ecmwf.ecpds.master.plugin.http.model.users.User;

@Controller
public class ApiClientDetailController {
    private final Backend backend;

    interface Backend {
        ApiClient client(String id) throws Exception;

        Collection<ApiPermission> permissions(String id) throws Exception;

        void resetSecret(String id, String hash, User user) throws Exception;

        void addPermission(String id, String pattern, User user) throws Exception;

        void deletePermission(String id, String pattern, User user) throws Exception;
    }

    @Autowired
    public ApiClientDetailController() {
        this(new Backend() {
            public ApiClient client(final String id) throws Exception {
                return ApiClientHome.findByPrimaryKey(id);
            }

            public Collection<ApiPermission> permissions(final String id) throws Exception {
                return java.util.List.of(MasterManager.getDB().getApiPermissionsForClient(id));
            }

            public void resetSecret(final String id, final String hash, final User user) throws Exception {
                final var db = MasterManager.getDB();
                final var client = db.getApiClient(id);
                client.setSecretHash(hash);
                db.update(Util.getECpdsSessionFromObject(user), client);
            }

            public void addPermission(final String id, final String pattern, final User user) throws Exception {
                final var db = MasterManager.getDB();
                for (final var permission : db.getApiPermissionsForClient(id))
                    if (pattern.equals(permission.getPattern()))
                        return;
                db.insert(Util.getECpdsSessionFromObject(user), new ApiPermission(id, pattern), true);
            }

            public void deletePermission(final String id, final String pattern, final User user) throws Exception {
                MasterManager.getDB().remove(Util.getECpdsSessionFromObject(user), new ApiPermission(id, pattern));
            }
        });
    }

    ApiClientDetailController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping("/user/api/{id}")
    public ModelAndView detail(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        try {
            final var view = new ModelAndView("user/api-client-detail");
            view.addObject("title", "API Client");
            view.addObject("apiClient", backend.client(id));
            view.addObject("permissions", backend.permissions(id));
            view.addObject("apiClientCsrf", HostActionController.token(request.getSession()));
            final var session = request.getSession();
            if (id.equals(session.getAttribute("pendingApiErrorClientId"))) {
                view.addObject("apiClientError", session.getAttribute("pendingApiError"));
                session.removeAttribute("pendingApiError");
                session.removeAttribute("pendingApiErrorClientId");
            }
            if (id.equals(session.getAttribute("pendingApiClientId"))) {
                view.addObject("generatedSecret", session.getAttribute("pendingApiSecret"));
                session.removeAttribute("pendingApiSecret");
                session.removeAttribute("pendingApiClientId");
            }
            return view;
        } catch (final Exception e) {
            throw new ECMWFException("Error loading API client", e);
        }
    }

    @PostMapping("/user/api/{id}/edit/{operation:reset_secret|add_permission|delete_permission}")
    public ModelAndView change(@PathVariable("id") final String id, @PathVariable("operation") final String operation,
            final HttpServletRequest request, final HttpServletResponse response) throws ECMWFException {
        return change(id, operation, null, request, response);
    }

    @PostMapping("/user/api/{id}/edit/delete_permission/{pathPattern}")
    public ModelAndView deleteByPath(@PathVariable("id") final String id,
            @PathVariable("pathPattern") final String pathPattern, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        return change(id, "delete_permission", pathPattern, request, response);
    }

    private ModelAndView change(final String id, final String operation, final String pathPattern,
            final HttpServletRequest request, final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        if (!HostActionController.validToken(request)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
        try {
            if ("reset_secret".equals(operation)) {
                final var secret = ecmwf.common.database.ApiClient.generateSecret();
                backend.resetSecret(id, ecmwf.common.database.ApiClient.sha256Hex(secret), user);
                request.getSession().setAttribute("pendingApiSecret", secret);
                request.getSession().setAttribute("pendingApiClientId", id);
            } else {
                var pattern = request.getParameter("pattern");
                if ((pattern == null || pattern.isBlank()) && pathPattern != null && !"_".equals(pathPattern))
                    pattern = pathPattern;
                if (pattern == null || pattern.isBlank()) {
                    response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                    return null;
                }
                final var tooLong = "add_permission".equals(operation)
                        ? FieldLimits.check("The permission pattern", pattern.trim(), "API_PERMISSION.APP_PATTERN")
                        : null;
                if (tooLong != null) {
                    request.getSession().setAttribute("pendingApiError", tooLong);
                    request.getSession().setAttribute("pendingApiErrorClientId", id);
                } else if ("add_permission".equals(operation))
                    backend.addPermission(id, pattern.trim(), user);
                else
                    backend.deletePermission(id, pattern.trim(), user);
            }
        } catch (final Exception e) {
            throw new ECMWFException("Error updating API client", e);
        }
        return new ModelAndView("redirect:/do/user/api/" + UriUtils.encodePathSegment(id, StandardCharsets.UTF_8));
    }

    private static ModelAndView denial(final MonitorAuthorization.Result result) {
        return switch (result) {
        case LOGIN -> new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
        case UNAUTHORIZED, ALLOWED -> null;
        };
    }
}
