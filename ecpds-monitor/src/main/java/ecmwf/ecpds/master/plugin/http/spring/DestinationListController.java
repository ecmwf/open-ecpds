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

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.servlet.ModelAndView;

import ecmwf.common.technical.StreamManager;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.home.transfer.CountryHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.DestinationHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.IncomingPolicyHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.IncomingUserHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.Destination;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.util.bean.Pair;
import ecmwf.ecpds.master.transfer.DestinationOption;
import ecmwf.ecpds.master.transfer.StatusFactory;

@Controller
public class DestinationListController {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final MessageSource messages;
    private final Backend backend;

    record Query(String search, String aliases, String status, String type, String filter) {
    }

    interface Backend {
        Collection<Destination> find(User user, Query query, int order, boolean ascending, int start, int length)
                throws Exception;

        int count(User user, Query query) throws Exception;

        Set<String> proxies() throws Exception;

        Set<String> withDataUsers() throws Exception;

        Collection<?> countries() throws Exception;

        Collection<Pair> names() throws Exception;
    }

    @Autowired
    public DestinationListController(final MessageSource messages) {
        this(messages, new Backend() {
            public Collection<Destination> find(final User user, final Query q, final int order,
                    final boolean ascending, final int start, final int length) throws Exception {
                return DestinationHome.findByUser(user, q.search(), q.aliases(), order, ascending, start, length,
                        StatusFactory.getDestinationStatusCode(q.status()), DestinationOption.getTypeIds(q.type()),
                        q.filter());
            }

            public int count(final User user, final Query q) throws Exception {
                return DestinationHome.countByUser(user, q.search(), q.aliases(),
                        StatusFactory.getDestinationStatusCode(q.status()), DestinationOption.getTypeIds(q.type()),
                        q.filter());
            }

            public Set<String> proxies() throws Exception {
                return DestinationHome.findNamesWithProxyHosts();
            }

            public Set<String> withDataUsers() throws Exception {
                final Set<String> names = new HashSet<>();
                for (final var policy : IncomingPolicyHome.findAll())
                    if (!IncomingUserHome.findAssociatedToIncomingPolicy(policy).isEmpty())
                        for (final var destination : policy.getAssociatedDestinations())
                            names.add(destination.getName());
                for (final var user : IncomingUserHome.findAll())
                    for (final var destination : user.getAssociatedDestinations())
                        names.add(destination.getName());
                return names;
            }

            public Collection<?> countries() throws Exception {
                return CountryHome.findAll();
            }

            public Collection<Pair> names() throws Exception {
                return DestinationHome.findAllNamesAndComments();
            }
        });
    }

    DestinationListController(final MessageSource messages, final Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    @GetMapping(value = "/transfer/destination", params = "!json")
    public ModelAndView page(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        final var view = new ModelAndView("transfer/destination-list");
        view.addObject("title", "Destinations");
        final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
        final var history = messages.getMessage("transferhistory.basepath", null, "", request.getLocale());
        final var full = !history.isEmpty()
                && MonitorNavigation.canAccess(user, request.getServerName(), history + "/");
        view.addObject("destinationFullAccess", full);
        for (final var entry : Map.of("destinationSearch", "", "sortDirection", "asc", "aliases", "All",
                "destinationStatus", "All Status", "destinationType", "-1", "destinationFilter", "All", "datausers",
                "any", "propErrors", "", "jsNonEmpty", "").entrySet())
            view.addObject(entry.getKey(), value(request, entry.getKey(), entry.getValue()));
        if (full) {
            final var types = new ArrayList<Pair>();
            for (final var entry : DestinationOption.getTypes(true))
                types.add(new Pair(String.valueOf(entry.getKey()), entry.getValue()));
            view.addObject("typeOptions", types);
            final var statuses = new ArrayList<String>();
            statuses.add("All Status");
            statuses.addAll(List.of(StatusFactory.getDestinationStatusNames()));
            view.addObject("statusOptions", statuses);
            final var filters = new ArrayList<Pair>();
            filters.add(new Pair("All", "All Compressions"));
            for (final var mode : StreamManager.modes)
                filters.add(new Pair(mode, mode));
            view.addObject("filterOptions", filters);
            try {
                view.addObject("countryOptions", backend.countries());
            } catch (final Exception ignored) {
            }
            try {
                view.addObject("destinationNames", backend.names());
            } catch (final Exception ignored) {
            }
        }
        return view;
    }

    @GetMapping(value = "/transfer/destination", params = "json=list")
    public ModelAndView list(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException, IOException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        response.setContentType("application/json; charset=UTF-8");
        final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
        final var q = new Query(value(request, "destinationSearch", ""), value(request, "aliases", "All"),
                value(request, "destinationStatus", "All Status"), value(request, "destinationType", "-1"),
                value(request, "destinationFilter", "All"));
        final var dataUsers = value(request, "datausers", "any");
        final var propertyErrors = "yes".equalsIgnoreCase(value(request, "propErrors", ""));
        final var javascript = "yes".equalsIgnoreCase(value(request, "jsNonEmpty", ""));
        final var start = Math.max(0, number(request.getParameter("start"), 0));
        final var length = number(request.getParameter("length"), 25);
        final var draw = Math.max(0, number(request.getParameter("draw"), 1));
        final var order = Math.max(0, Math.min(9, number(request.getParameter("order[0][column]"), 1)));
        final var direction = request.getParameter("order[0][dir]");
        final var ascending = "asc".equals(direction == null ? value(request, "sortDirection", "asc") : direction);
        final var root = JSON.createObjectNode();
        root.put("draw", draw);
        final var data = root.putArray("data");
        try {
            final var usersFilter = "yes".equals(dataUsers) || "no".equals(dataUsers);
            final var filteredInJava = usersFilter || propertyErrors || javascript;
            final var total = backend.count(user, q);
            Collection<Destination> page = backend.find(user, q, order, ascending, filteredInJava ? 0 : start,
                    filteredInJava ? -1 : length);
            int filtered = total;
            if (filteredInJava) {
                final var withUsers = usersFilter ? backend.withDataUsers() : Set.<String> of();
                final var matches = new ArrayList<Destination>();
                for (final var d : page) {
                    if (usersFilter && ("yes".equals(dataUsers) != withUsers.contains(d.getName())))
                        continue;
                    if (propertyErrors && !DestinationListSupport.hasPropertyErrors(d))
                        continue;
                    if (javascript && !DestinationListSupport.hasJavascript(d))
                        continue;
                    matches.add(d);
                }
                filtered = matches.size();
                final var end = length < 0 ? filtered : (int) Math.min((long) start + length, filtered);
                page = start < filtered ? matches.subList(start, end) : List.of();
            }
            final var proxies = backend.proxies();
            root.put("recordsTotal", total);
            root.put("recordsFiltered", filtered);
            for (final var d : page) {
                final var row = data.addArray();
                row.add(DestinationListSupport.buildFlagHtml(d));
                row.add(DestinationListSupport.buildNameHtml(d, proxies, DestinationListSupport.hasPropertyErrors(d),
                        DestinationListSupport.hasJavascript(d), request.getContextPath()));
                row.add(DestinationListSupport.escapeHtml(d.getId()));
                row.add(DestinationListSupport.buildStatusHtml(d));
                row.add(DestinationListSupport.buildAliasesHtml(d, request.getContextPath()));
                row.add(DestinationListSupport.buildCategoryHtml(d));
                row.add(DestinationListSupport.buildCompressionHtml(d));
                row.add(DestinationListSupport.buildEnabledHtml(d));
                row.add(DestinationListSupport.buildAcquisitionHtml(d));
                row.add(DestinationListSupport.buildShowInMonitorsHtml(d));
            }
        } catch (final Exception e) {
            root.put("recordsTotal", 0);
            root.put("recordsFiltered", 0);
            root.put("queryError", QueryFailure.message(e, "Could not load destinations."));
            data.removeAll();
        }
        JSON.writeValue(response.getWriter(), root);
        return null;
    }

    private static int number(final String value, final int fallback) {
        try {
            return Integer.parseInt(value);
        } catch (final NumberFormatException e) {
            return fallback;
        }
    }

    private static String value(final HttpServletRequest request, final String name, final String fallback) {
        final var session = request.getSession();
        final var input = request.getParameter(name);
        final var previous = input == null ? (String) session.getAttribute(name) : input.trim();
        final var result = previous == null || previous.isEmpty() ? fallback : previous;
        session.setAttribute(name, result);
        return result;
    }

    private static ModelAndView denial(final MonitorAuthorization.Result auth) {
        return switch (auth) {
        case LOGIN -> new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
        case UNAUTHORIZED, ALLOWED -> null;
        };
    }
}
