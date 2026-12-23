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
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.util.HtmlUtils;
import org.springframework.web.util.UriUtils;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.dao.Util;
import ecmwf.ecpds.master.plugin.http.home.transfer.CountryHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.DestinationHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.IncomingPolicyHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.IncomingUserHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.Country;
import ecmwf.ecpds.master.plugin.http.model.transfer.IncomingPolicy;
import ecmwf.ecpds.master.plugin.http.model.transfer.IncomingUser;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.util.bean.Pair;

@Controller
public class IncomingUserListController {
    private static final ObjectMapper JSON = new ObjectMapper();

    interface Backend {
        Collection<IncomingUser> users() throws Exception;

        IncomingUser find(String id) throws Exception;

        Collection<Pair> destinations() throws Exception;

        Collection<IncomingPolicy> policies() throws Exception;

        Collection<Country> countries() throws Exception;
    }

    private final Backend backend;

    @Autowired
    public IncomingUserListController() {
        this(new Backend() {
            public Collection<IncomingUser> users() throws Exception {
                return IncomingUserHome.findAll();
            }

            public IncomingUser find(final String id) throws Exception {
                return IncomingUserHome.findByPrimaryKey(id);
            }

            public Collection<Pair> destinations() throws Exception {
                return DestinationHome.findAllNamesAndComments();
            }

            public Collection<IncomingPolicy> policies() throws Exception {
                return IncomingPolicyHome.findAll();
            }

            public Collection<Country> countries() throws Exception {
                return CountryHome.findAll();
            }
        });
    }

    IncomingUserListController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping("/user/incoming")
    public ModelAndView page(final HttpServletRequest request, final HttpServletResponse response) throws Exception {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        final var view = new ModelAndView("user/incoming-users");
        view.addObject("title", "Data Users");
        view.addObject("incomingCsrf", HostActionController.token(request.getSession()));
        final var destinations = new ArrayList<Pair>();
        destinations.add(new Pair("Any Destination", ""));
        destinations.addAll(Util.getDestinationPairList(backend.destinations(), List.of()));
        view.addObject("destinationOptions", destinations);
        final var selected = request.getParameter("destinationNameForSearch");
        view.addObject("selectedDestination", destinations.stream().filter(p -> p.getName().equals(selected))
                .findFirst().orElse(destinations.get(0)));
        final var policies = new ArrayList<String>();
        policies.add("Any Policy");
        try {
            backend.policies().stream().map(IncomingPolicy::getId).sorted().forEach(policies::add);
        } catch (final Exception ignored) {
        }
        view.addObject("policyOptions", policies);
        view.addObject("policyNameForSearch", request.getParameter("policyNameForSearch"));
        try {
            view.addObject("countryOptions", backend.countries());
        } catch (final Exception ignored) {
        }
        return view;
    }

    @GetMapping("/user/incoming/list")
    public ModelAndView list(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        if ("checkId".equals(request.getParameter("json"))) {
            final var id = request.getParameter("id");
            boolean exists = false;
            if (id != null && !id.isBlank())
                try {
                    exists = backend.find(id) != null;
                } catch (final Exception ignored) {
                }
            final var result = JSON.createObjectNode();
            result.put("exists", exists);
            write(response, result);
            return null;
        }
        final var result = JSON.createObjectNode();
        result.put("draw", integer(request.getParameter("draw"), 1));
        final var rows = result.putArray("data");
        try {
            final var users = filter(backend.users(), request, true);
            final var actor = actor(request);
            final var base = escape(request.getContextPath()) + "/do/user/incoming";
            final var canEdit = actor.hasAccess(request.getContextPath() + "/do/user/incoming/edit/update");
            result.put("canDelete", actor.hasAccess(request.getContextPath() + "/do/user/incoming/edit/delete"));
            result.put("recordsTotal", users.size());
            result.put("recordsFiltered", users.size());
            for (final var user : users) {
                final var id = escape(user.getId());
                final var segment = escape(UriUtils.encodePathSegment(user.getId(), StandardCharsets.UTF_8));
                final var row = rows.addArray();
                row.add("<a href=\"" + base + "/" + segment + "\">" + id + "</a>"
                        + (IncomingUserFilters.hasPropertyErrors(user)
                                ? " <span title=\"Properties editor has errors\" style=\"color:#dc3545;font-size:0.85em\">&#9888;</span>"
                                : ""));
                row.add(escape(user.getComment()));
                row.add(country(user));
                row.add(badge(user.getActive()));
                row.add("standard-login".equals(user.getPortalService()) ? badge(user.getIsSynchronized())
                        : "<span class=\"text-muted\" title=\"Not applicable for this portal service\">N/A</span>");
                row.add(service(user.getPortalService()));
                final int count = user.getIncomingConnections().size();
                row.add(count);
                row.add(actions(base, segment, id, count, canEdit));
                row.add(user.getActive() ? 1 : 0);
                row.add(user.getIsSynchronized() ? 1 : 0);
                row.add(user.getPortalService());
            }
        } catch (final Exception e) {
            rows.removeAll();
            result.put("recordsTotal", 0);
            result.put("recordsFiltered", 0);
            result.put("error", QueryFailure.message(e, "Unable to load Data Users"));
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
        write(response, result);
        return null;
    }

    @PostMapping("/user/incoming/edit/deleteAllUnassigned")
    public ModelAndView deleteUnassigned(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        if (!HostActionController.validToken(request)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        int deleted = 0, errors = 0;
        final var result = JSON.createObjectNode();
        try {
            final var search = request.getParameter("search");
            for (final var user : filter(backend.users(), request, false)) {
                try {
                    if (search != null && !search.isEmpty() && !contains(user.getId(), search)
                            && !contains(user.getComment(), search))
                        continue;
                    if (IncomingUserFilters.isUnassigned(user)) {
                        user.delete(actor(request));
                        deleted++;
                    }
                } catch (final Exception e) {
                    errors++;
                }
            }
        } catch (final Exception e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            result.put("errorMessage", "Unable to load Data Users");
        }
        result.put("deleted", deleted);
        result.put("errors", errors);
        write(response, result);
        return null;
    }

    private static Collection<IncomingUser> filter(Collection<IncomingUser> users, final HttpServletRequest request,
            final boolean includeUnassigned) {
        final var dest = request.getParameter("destinationNameForSearch");
        if (dest != null && !dest.isBlank() && !"Any Destination".equals(dest))
            users = IncomingUserFilters.filterByDestination(users, dest);
        final var policy = request.getParameter("policyNameForSearch");
        if (policy != null && !policy.isBlank() && !"Any Policy".equals(policy))
            users = IncomingUserFilters.filterByPolicy(users, policy);
        if (includeUnassigned && "true".equals(request.getParameter("unassigned")))
            users = IncomingUserFilters.filterUnassigned(users);
        final var protocol = request.getParameter("protocol");
        if (protocol != null && !protocol.isBlank())
            users = IncomingUserFilters.filterByProtocol(users, protocol);
        return IncomingUserFilters.filterByQB(users, request.getParameter("enabled"), request.getParameter("anonymous"),
                request.getParameter("service"), request.getParameter("totp"),
                "yes".equals(request.getParameter("propErrors")), request.getParameter("country"),
                request.getParameter("comment"));
    }

    private static String actions(final String base, final String segment, final String id, final int count,
            final boolean canEdit) {
        final var result = new StringBuilder("<div class=\"d-inline-flex gap-1\"><a href=\"").append(base)
                .append("/edit/update_form/").append(segment)
                .append("\" class=\"btn btn-sm btn-outline-primary\" title=\"Edit\"><i class=\"bi bi-pencil\"></i></a><a href=\"")
                .append(base).append("/edit/delete_form/").append(segment)
                .append("\" class=\"btn btn-sm btn-outline-danger\" title=\"Delete\"><i class=\"bi bi-trash\"></i></a>");
        if (canEdit && count > 0)
            result.append(
                    "<button type=\"button\" class=\"btn btn-sm btn-outline-warning close-user-sessions\" data-id=\"")
                    .append(id).append("\" data-count=\"").append(count)
                    .append("\" title=\"Close all sessions\"><i class=\"bi bi-plug-fill\"></i></button>");
        else
            result.append(
                    "<button type=\"button\" class=\"btn btn-sm btn-outline-warning\" disabled title=\"No active sessions\"><i class=\"bi bi-plug\"></i></button>");
        return result.append("</div>").toString();
    }

    private static String country(final IncomingUser user) {
        try {
            final var country = user.getCountry();
            if (country == null)
                return "";
            final var iso = country.getIso();
            final var name = escape(country.getName());
            final var icon = "ex".equals(iso) ? "<i class=\"bi bi-globe\" title=\"" + name + "\"></i>"
                    : iso != null && iso.length() == 2 ? "<span class=\"fi fi-" + escape(iso.toLowerCase(Locale.ROOT))
                            + "\" title=\"" + name + "\"></span>" : "";
            return "<span class=\"d-inline-flex align-items-center gap-1\">" + icon + "<span>" + name
                    + "</span></span>";
        } catch (final Exception e) {
            return "";
        }
    }

    private static String badge(final boolean value) {
        final var color = value ? "success" : "secondary";
        return "<span class=\"badge rounded-pill border fw-normal bg-" + color + "-subtle text-" + color
                + "-emphasis\"><i class=\"bi bi-" + (value ? "check" : "x") + "-circle-fill me-1\"></i>"
                + (value ? "Yes" : "No") + "</span>";
    }

    private static String service(final String value) {
        final var open = "open-access".equals(value);
        final var self = "self-service".equals(value);
        final var color = open ? "warning" : self ? "info" : "secondary";
        return "<span class=\"badge rounded-pill bg-" + color + "-subtle text-" + color + "-emphasis border border-"
                + color + "-subtle fw-normal\"><i class=\"bi bi-"
                + (open ? "unlock-fill" : self ? "person-plus-fill" : "lock-fill") + " me-1\"></i>"
                + (open ? "Open Access" : self ? "Self-Service" : "Standard") + "</span>";
    }

    private static boolean contains(final String value, final String search) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(search.toLowerCase(Locale.ROOT));
    }

    private static String escape(final String value) {
        return HtmlUtils.htmlEscape(value == null ? "" : value);
    }

    private static int integer(final String value, final int fallback) {
        try {
            return Integer.parseInt(value);
        } catch (final NumberFormatException e) {
            return fallback;
        }
    }

    private static User actor(final HttpServletRequest request) {
        return (User) request.getSession().getAttribute(User.SESSION_KEY);
    }

    private static void write(final HttpServletResponse response, final ObjectNode result) {
        try {
            response.setContentType("application/json; charset=UTF-8");
            JSON.writeValue(response.getWriter(), result);
        } catch (final java.io.IOException e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
    }

    private static ModelAndView denial(final MonitorAuthorization.Result result) {
        return switch (result) {
        case LOGIN -> new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
        case UNAUTHORIZED, ALLOWED -> null;
        };
    }
}
