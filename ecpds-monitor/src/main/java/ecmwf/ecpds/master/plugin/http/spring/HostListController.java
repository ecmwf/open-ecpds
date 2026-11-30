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

import java.util.Collection;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.servlet.ModelAndView;

import com.fasterxml.jackson.databind.ObjectMapper;

import ecmwf.common.database.DataBaseCursor;
import ecmwf.common.technical.StreamManager;
import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.transfer.HostOption;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.home.transfer.DestinationHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.HostHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.TransferMethodHome;
import ecmwf.ecpds.master.plugin.http.home.datafile.TransferGroupHome;
import ecmwf.ecpds.master.plugin.http.model.datafile.TransferGroup;
import ecmwf.ecpds.master.plugin.http.model.transfer.Host;
import ecmwf.ecpds.master.plugin.http.model.transfer.TransferMethod;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.util.bean.Pair;

@Controller
public class HostListController {
    private static final String PATH = "/transfer/host/list";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Set<String> FILTERS = Set.of("label", "hostFilter", "network", "hostType", "hostSearch",
            "propErrors", "dirNonEmpty", "jsNonEmpty");
    private final MessageSource messages;
    private final HostListService.Backend backend;

    @Autowired
    public HostListController(final MessageSource messages) {
        this(messages, new HostListService.Backend() {
            public Collection<Host> filtered(final String label, final String filter, final String network,
                    final String type, final String search, final DataBaseCursor cursor) throws Exception {
                return HostHome.findByCriteria(label, filter, network, type, search, cursor);
            }

            public List<String> authorizedHosts(final String user) throws Exception {
                return MasterManager.getDB().getAuthorisedHosts(user);
            }

            public Host host(final String name) throws Exception {
                return HostHome.findByPrimaryKey(name);
            }

            public Map<String, List<String>> destinations(final String user, final boolean full) throws Exception {
                return full ? DestinationHome.getNamesByHost()
                        : MasterManager.getDB().getAuthorisedHostsAndDestinations(user);
            }

            public Collection<Host> allHosts() throws Exception {
                return HostHome.findAll();
            }

            public Collection<TransferMethod> methods() throws Exception {
                return TransferMethodHome.findAll();
            }

            public Collection<TransferGroup> groups() throws Exception {
                return TransferGroupHome.findAll();
            }
        });
    }

    HostListController(final MessageSource messages, final HostListService.Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    @GetMapping("/transfer/host")
    public ModelAndView page(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, "/transfer/host");
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return denial(authorization);
        response.setHeader("Cache-Control", "no-store");
        final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
        final var full = fullAccess(request, user);
        final var view = new ModelAndView("transfer/host-list");
        view.addObject("title", "Hosts");
        view.addObject("hostFullAccess", full);
        for (final var filter : FILTERS)
            view.addObject(filter, parameter(request, filter));
        if (full) {
            final var types = new ArrayList<Pair>();
            types.add(new Pair("All", "All Types"));
            for (final var type : HostOption.type)
                types.add(new Pair(type, type));
            view.addObject("typeOptions", types);
            final var labels = new ArrayList<Pair>();
            labels.add(new Pair("All", "All Labels"));
            for (var i = 0; i < HostOption.networkCode.length; i++)
                labels.add(new Pair(HostOption.networkCode[i], HostOption.networkName[i]));
            view.addObject("labelOptions", labels);
            final var filters = new ArrayList<Pair>();
            filters.add(new Pair("All", "All Compressions"));
            for (final var mode : StreamManager.modes)
                filters.add(new Pair(mode, mode));
            view.addObject("filterOptions", filters);
            final var groups = new ArrayList<Pair>();
            groups.add(new Pair("All", "All Groups"));
            try {
                for (final var group : backend.groups())
                    groups.add(new Pair(group.getName(), group.getName()));
            } catch (final Exception ignored) {
            }
            view.addObject("networkOptions", groups);
            try {
                view.addObject("transferMethodOptions", backend.methods());
            } catch (final Exception ignored) {
            }
            try {
                final var nickNames = new TreeSet<String>();
                final var hostNames = new TreeSet<String>();
                for (final var host : backend.allHosts()) {
                    if (host.getNickName() != null)
                        nickNames.add(host.getNickName());
                    if (host.getHost() != null && !host.getHost().isBlank())
                        hostNames.add(host.getHost());
                }
                view.addObject("hostNickNames", nickNames);
                view.addObject("hostHostNames", hostNames);
            } catch (final Exception ignored) {
            }
        }
        return view;
    }

    @GetMapping(PATH)
    public ModelAndView data(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, PATH);
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return denial(authorization);
        response.setHeader("Cache-Control", "no-store");
        final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
        final var full = fullAccess(request, user);
        final var snapshot = HostListService.snapshot(name -> parameter(request, name), request.getContextPath(),
                user.getId(), full, backend);
        try {
            response.setContentType("application/json; charset=UTF-8");
            response.setCharacterEncoding("UTF-8");
            JSON.writeValue(response.getWriter(), snapshot);
        } catch (final Exception e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
        return null;
    }

    private boolean fullAccess(final HttpServletRequest request, final User user) {
        final var path = messages.getMessage("transferhistory.basepath", null, "", request.getLocale());
        try {
            return !path.isEmpty() && user.hasAccess(path);
        } catch (final Exception e) {
            return false;
        }
    }

    private static ModelAndView denial(final MonitorAuthorization.Result authorization) {
        return switch (authorization) {
        case LOGIN -> new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
        case UNAUTHORIZED, ALLOWED -> null;
        };
    }

    private static String parameter(final HttpServletRequest request, final String name) {
        final var value = request.getParameter(name);
        if (!FILTERS.contains(name))
            return value;
        final var session = request.getSession();
        final var stored = value == null ? session.getAttribute(name) : value.trim();
        final var fallback = Set.of("label", "hostFilter", "network", "hostType").contains(name) ? "All" : "";
        final var result = stored instanceof String && !((String) stored).isEmpty() ? (String) stored : fallback;
        session.setAttribute(name, result);
        return result;
    }
}
