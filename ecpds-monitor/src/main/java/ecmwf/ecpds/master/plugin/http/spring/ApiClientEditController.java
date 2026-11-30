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
import java.sql.Timestamp;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.util.UriUtils;

import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.dao.Util;
import ecmwf.ecpds.master.plugin.http.home.ecuser.ApiClientHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.CountryHome;
import ecmwf.ecpds.master.plugin.http.model.ecuser.ApiClient;
import ecmwf.ecpds.master.plugin.http.model.transfer.Country;
import ecmwf.ecpds.master.plugin.http.model.users.User;

@Controller
public class ApiClientEditController {
    private final Backend backend;

    interface Backend {
        ApiClient client(String id) throws Exception;

        Collection<Country> countries() throws Exception;

        void insert(String id, String comment, boolean active, String country, String hash, User user) throws Exception;

        void update(String id, String comment, boolean active, String country, User user) throws Exception;
    }

    @Autowired
    public ApiClientEditController() {
        this(new Backend() {
            public ApiClient client(final String id) throws Exception {
                return ApiClientHome.findByPrimaryKey(id);
            }

            public Collection<Country> countries() throws Exception {
                return CountryHome.findAll();
            }

            public void insert(final String id, final String comment, final boolean active, final String country,
                    final String hash, final User user) throws Exception {
                final var client = new ecmwf.common.database.ApiClient();
                client.setId(id);
                client.setComment(comment);
                client.setActive(active);
                client.setCountryIso(country);
                client.setSecretHash(hash);
                client.setCreated(new Timestamp(System.currentTimeMillis()));
                MasterManager.getDB().insert(Util.getECpdsSessionFromObject(user), client, true);
            }

            public void update(final String id, final String comment, final boolean active, final String country,
                    final User user) throws Exception {
                final var db = MasterManager.getDB();
                final var client = db.getApiClient(id);
                client.setComment(comment);
                client.setActive(active);
                client.setCountryIso(country);
                db.update(Util.getECpdsSessionFromObject(user), client);
            }
        });
    }

    ApiClientEditController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping("/user/api/edit/insert_form")
    public ModelAndView insertForm(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        return form(request, true, Map.of("id", "", "comment", "", "active", "true", "countryIso", ""), null);
    }

    @GetMapping("/user/api/{id}/edit/update_form")
    public ModelAndView updateForm(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        try {
            final var client = backend.client(id);
            return form(request, false, Map.of("id", client.getId(), "comment", value(client.getComment()), "active",
                    Boolean.toString(client.getActive()), "countryIso", value(client.getCountryIso())), null);
        } catch (final Exception e) {
            throw new ECMWFException("Error loading API client", e);
        }
    }

    @PostMapping("/user/api/edit/insert")
    public ModelAndView insert(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        return save(null, request, response);
    }

    @PostMapping("/user/api/{id}/edit/update")
    public ModelAndView update(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        return save(id, request, response);
    }

    private ModelAndView save(final String existingId, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        if (!HostActionController.validToken(request)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        final var insert = existingId == null;
        final var values = new LinkedHashMap<String, String>();
        values.put("id", insert ? value(request.getParameter("id")).trim() : existingId);
        values.put("comment", value(request.getParameter("comment")).trim());
        values.put("countryIso", value(request.getParameter("countryIso")).trim());
        values.put("active", Boolean.toString("true".equals(request.getParameter("active"))));
        if (request.getParameter("comment") == null || request.getParameter("countryIso") == null
                || request.getParameter("activePresent") == null)
            return form(request, insert, values, "The form is incomplete.");
        if (insert && !values.get("id").matches("[\\w\\-]{1,64}"))
            return form(request, true, values,
                    "Client ID must be 1–64 characters (letters, digits, hyphens, underscores).");
        if (values.get("comment").length() > 512)
            return form(request, insert, values, "Comment must be at most 512 characters.");
        final var id = values.get("id");
        final var country = values.get("countryIso").isBlank() ? null : values.get("countryIso");
        final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
        try {
            if (insert) {
                final var secret = ecmwf.common.database.ApiClient.generateSecret();
                backend.insert(id, values.get("comment"), Boolean.parseBoolean(values.get("active")), country,
                        ecmwf.common.database.ApiClient.sha256Hex(secret), user);
                request.getSession().setAttribute("pendingApiSecret", secret);
                request.getSession().setAttribute("pendingApiClientId", id);
            } else {
                backend.update(id, values.get("comment"), Boolean.parseBoolean(values.get("active")), country, user);
            }
        } catch (final Exception e) {
            throw new ECMWFException("Error saving API client", e);
        }
        return new ModelAndView("redirect:/do/user/api/" + UriUtils.encodePathSegment(id, StandardCharsets.UTF_8));
    }

    private ModelAndView form(final HttpServletRequest request, final boolean insert, final Map<String, String> values,
            final String error) {
        final var view = new ModelAndView("user/api-client-edit");
        view.addObject("title", insert ? "Create API Client" : "Edit API Client");
        view.addObject("apiClientInsert", insert);
        view.addObject("fields", values);
        view.addObject("apiClientError", error);
        view.addObject("apiClientCsrf", HostActionController.token(request.getSession()));
        try {
            view.addObject("countries", backend.countries());
        } catch (final Exception ignored) {
            view.addObject("countries", java.util.List.of());
        }
        return view;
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
