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

import java.text.SimpleDateFormat;
import java.util.Collection;
import java.util.Locale;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.util.HtmlUtils;

import com.fasterxml.jackson.databind.ObjectMapper;

import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.dao.Util;
import ecmwf.ecpds.master.plugin.http.home.ecuser.ApiClientHome;
import ecmwf.ecpds.master.plugin.http.model.ecuser.ApiClient;
import ecmwf.ecpds.master.plugin.http.model.users.User;

@Controller
public class ApiClientController {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final Backend backend;

    interface Backend {
        Collection<ApiClient> clients() throws Exception;

        void delete(String id, User user) throws Exception;
    }

    @Autowired
    public ApiClientController() {
        this(new Backend() {
            public Collection<ApiClient> clients() throws Exception {
                return ApiClientHome.findAll();
            }

            public void delete(final String id, final User user) throws Exception {
                final var db = MasterManager.getDB();
                db.remove(Util.getECpdsSessionFromObject(user), db.getApiClient(id));
            }
        });
    }

    ApiClientController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping("/user/api")
    public ModelAndView page(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        if ("checkId".equals(request.getParameter("json"))) {
            try {
                final var id = request.getParameter("id");
                final var exists = id != null && !id.isBlank()
                        && backend.clients().stream().anyMatch(client -> id.equals(client.getId()));
                response.setContentType("application/json; charset=UTF-8");
                JSON.writeValue(response.getWriter(), java.util.Map.of("exists", exists));
            } catch (final Exception e) {
                response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            }
            return null;
        }
        final var view = new ModelAndView("user/api-clients");
        view.addObject("title", "API Clients");
        view.addObject("apiClientCsrf", HostActionController.token(request.getSession()));
        return view;
    }

    @GetMapping("/user/api/list")
    public ModelAndView list(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        final var root = JSON.createObjectNode();
        final var rows = root.putArray("data");
        final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
        root.put("canEdit", access(user, request.getContextPath() + "/do/user/api/x/edit/update"));
        root.put("canDelete", access(user, request.getContextPath() + "/do/user/api/x/edit/delete"));
        try {
            final var rawSearch = request.getParameter("search");
            final var search = rawSearch == null ? "" : rawSearch.trim().toLowerCase(Locale.ROOT);
            final var noPermissions = "true".equals(request.getParameter("noPerms"));
            final var format = new SimpleDateFormat("dd/MM/yyyy HH:mm");
            for (final var client : backend.clients()) {
                final var id = value(client.getId());
                final var comment = value(client.getComment());
                final var empty = client.getPermissions() == null || client.getPermissions().isEmpty();
                if ((!id.toLowerCase(Locale.ROOT).contains(search)
                        && !comment.toLowerCase(Locale.ROOT).contains(search)) || (noPermissions && !empty))
                    continue;
                final var row = rows.addObject();
                row.put("id", id);
                row.put("comment", comment);
                row.put("active", client.getActive());
                row.put("created", client.getCreated() == null ? "" : format.format(client.getCreated()));
                row.put("lastUsed", client.getLastUsed() == null ? "" : format.format(client.getLastUsed()));
                row.put("lastUsedHost", value(client.getLastUsedHost()));
                row.put("noPerms", empty);
                row.put("countryHtml", country(client));
                row.put("countryIso", value(client.getCountryIso()));
            }
            root.put("recordsTotal", rows.size());
            root.put("recordsFiltered", rows.size());
        } catch (final Exception e) {
            rows.removeAll();
            root.put("recordsTotal", 0);
            root.put("recordsFiltered", 0);
            root.put("error", QueryFailure.message(e, e.getMessage() == null ? "Unable to load API clients" : e.getMessage()));
        }
        try {
            response.setContentType("application/json; charset=UTF-8");
            response.setCharacterEncoding("UTF-8");
            JSON.writeValue(response.getWriter(), root);
        } catch (final java.io.IOException e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
        return null;
    }

    @PostMapping("/user/api/{id}/edit/delete")
    public ModelAndView delete(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        if (!HostActionController.validToken(request)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        try {
            backend.delete(id, (User) request.getSession().getAttribute(User.SESSION_KEY));
        } catch (final Exception e) {
            throw new ECMWFException("Error deleting API client", e);
        }
        return new ModelAndView("redirect:/do/user/api");
    }

    private static String country(final ApiClient client) {
        try {
            final var country = client.getCountry();
            if (country == null)
                return "";
            final var iso = value(country.getIso()).toLowerCase(Locale.ROOT);
            final var name = HtmlUtils.htmlEscape(value(country.getName()));
            final var icon = "ex".equals(iso)
                    ? "<i class=\"bi bi-globe\" title=\"" + name + "\" style=\"font-size:1.1em\"></i>"
                    : iso.matches("[a-z]{2}") ? "<span class=\"fi fi-" + iso + "\" title=\"" + name
                            + "\" style=\"font-size:1.1em;border-radius:2px\"></span>" : "";
            return "<span class=\"d-inline-flex align-items-center gap-1\">" + icon + "<span>" + name
                    + "</span></span>";
        } catch (final Exception e) {
            return "";
        }
    }

    private static boolean access(final User user, final String path) {
        try {
            return user.hasAccess(path);
        } catch (final Exception e) {
            return false;
        }
    }

    private static String value(final String value) {
        return value == null ? "" : value;
    }

    private static ModelAndView denial(final MonitorAuthorization.Result result) {
        return switch (result) {
        case LOGIN -> new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
        case UNAUTHORIZED, ALLOWED -> null;
        };
    }
}
