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
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.servlet.ModelAndView;

import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.controller.transfer.destination.DetailActionDestinationCache;
import ecmwf.ecpds.master.plugin.http.home.transfer.DestinationHome;
import ecmwf.ecpds.master.plugin.http.home.datafile.TransferServerHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.Destination;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.util.bean.Pair;
import ecmwf.ecpds.master.transfer.DestinationOption;
import ecmwf.common.technical.Cnf;

@Controller
public class DestinationMainController {
    private static final String FILTERS = DestinationMainController.class.getName() + ".filters";

    record Options(Collection<?> dissemination, Collection<?> streams, Collection<?> times, Collection<?> statuses) {
    }

    interface Backend {
        Destination destination(String id) throws Exception;

        Options options(DetailActionDestinationCache cache, Destination destination) throws Exception;

        List<String> movers() throws Exception;
    }

    private final MessageSource messages;
    private final Backend backend;

    @Autowired
    public DestinationMainController(final MessageSource messages) {
        this(messages, new Backend() {
            public Destination destination(final String id) throws Exception {
                return DestinationHome.findByPrimaryKey(id);
            }

            public Options options(final DetailActionDestinationCache cache, final Destination destination)
                    throws Exception {
                if (!DestinationOption.isDissemination(destination.getType()))
                    return new Options(List.of(), List.of(), List.of(), cache.getStatusOptionsWithSizes());
                final var data = cache.getDataOptionsWithSizes();
                return new Options(cache.getDisseminationStreamOptionsWithSizes(), data.getDataStreamOptionsWithSizes(),
                        data.getDataTimeOptionsWithSizes(), cache.getStatusOptionsWithSizes());
            }

            public List<String> movers() throws Exception {
                return TransferServerHome.findAll().stream().map(mover -> mover.getName()).sorted().toList();
            }
        });
    }

    DestinationMainController(final MessageSource messages, final Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    @GetMapping(value = "/transfer/destination/{id}", params = "!json")
    public ModelAndView main(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException, java.io.IOException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return switch (auth) {
            case LOGIN -> new ModelAndView("forward:/do/login");
            case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
            case UNAUTHORIZED, ALLOWED -> null;
            };
        response.setHeader("Cache-Control", "no-store");
        if (!DestinationSelectionController.canRead(id, request, messages)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
        final var nonmember = messages.getMessage("nonmemberstate.basepath", null, "", request.getLocale());
        final var member = nonmember.isEmpty()
                || !MonitorNavigation.canAccess(user, request.getServerName(), nonmember);
        final var context = new DetailActionDestinationCache.Context() {
            public String getId() {
                return id;
            }

            public boolean isMemberState() {
                return member;
            }
        };
        final var cache = new DetailActionDestinationCache(context, id);
        final var fields = filters(request, id, cache);
        cache.setDisseminationStream(fields.get("disseminationStream"));
        cache.setDataStream(fields.get("dataStream"));
        cache.setDataTime(fields.get("dataTime"));
        cache.setStatus(fields.get("status"));
        cache.setDate(fields.get("date"));
        cache.setFileNameSearch(fields.get("fileNameSearch"));
        try {
            final var destination = backend.destination(id);
            final var options = backend.options(cache, destination);
            final var view = new ModelAndView("transfer/destination-main");
            view.addObject("title", "Destination " + destination.getName());
            view.addObject("destination", destination);
            view.addObject("destinationDetailActionForm", fields);
            view.addObject("disseminationStreamOptionsWithSizes", options.dissemination());
            view.addObject("dataStreamOptionsWithSizes", options.streams());
            view.addObject("dataTimeOptionsWithSizes", options.times());
            view.addObject("statusOptionsWithSizes", options.statuses());
            view.addObject("dateOptions", dateOptions());
            view.addObject("csrf", HostActionController.token(request.getSession()));
            final var base = messages.getMessage("destination.basepath", null, "", request.getLocale());
            view.addObject("ecpdsCanHandleQueue", !base.isEmpty() && MonitorNavigation.canAccess(user,
                    request.getServerName(), base + "/operations/" + id + "/requeue/"));
            view.addObject("ecpdsCanHandleHosts", !base.isEmpty() && MonitorNavigation.canAccess(user,
                    request.getServerName(), base + "/operations/" + id + "/activateHost/"));
            view.addObject("ecpdsCanOpenPendingPassword",
                    request.isSecure() && Cnf.at("HostPasswordRotation", "monitorEnabled", true)
                            && user.hasAccess("/do/transfer/destination/operations/" + id + "/")
                            && HostRotationGrants.forUser(user).contains(destination.getName()));
            try {
                view.addObject("transferServerNames", backend.movers());
            } catch (final Exception e) {
                view.addObject("transferServerNames", List.of());
            }
            return view;
        } catch (final Exception e) {
            if (MonitorErrorController.isMissingNamedRecord(e, "Destination", id)) {
                request.setAttribute(MonitorErrorController.NOT_FOUND_DETAIL,
                        "The destination " + id + " does not exist. It may have been removed or its name may be misspelled.");
                response.sendError(HttpServletResponse.SC_NOT_FOUND);
                return null;
            }
            throw new ECMWFException("Could not load destination", e);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String> filters(final HttpServletRequest request, final String id,
            final DetailActionDestinationCache defaults) {
        final var session = request.getSession();
        synchronized (session) {
            var all = (Map<String, Map<String, String>>) session.getAttribute(FILTERS);
            if (all == null) {
                all = new LinkedHashMap<>();
                session.setAttribute(FILTERS, all);
            }
            final var state = all.computeIfAbsent(id, _ -> {
                final var initial = new LinkedHashMap<String, String>();
                initial.put("id", id);
                initial.put("disseminationStream", defaults.getDisseminationStream());
                initial.put("dataStream", defaults.getDataStream());
                initial.put("dataTime", defaults.getDataTime());
                initial.put("status", defaults.getStatus());
                initial.put("date", defaults.getDate());
                initial.put("fileNameSearch", defaults.getFileNameSearch());
                initial.put("refreshPeriod", "0");
                return initial;
            });
            for (final var name : List.of("disseminationStream", "dataStream", "dataTime", "status", "date",
                    "fileNameSearch")) {
                final var input = request.getParameter(name);
                if (input != null)
                    state.put(name, input.trim());
            }
            final var requestedRefresh = request.getParameter("refreshPeriod");
            if (requestedRefresh != null) {
                try {
                    final var refresh = Integer.parseInt(requestedRefresh.trim());
                    state.put("refreshPeriod", refresh == 0 ? "0" : Integer.toString(Math.max(10, refresh)));
                } catch (final NumberFormatException ignored) {
                }
            }
            return new LinkedHashMap<>(state);
        }
    }

    private static List<Pair> dateOptions() {
        final var dates = new ArrayList<Pair>();
        final var calendar = Calendar.getInstance();
        final var iso = new SimpleDateFormat("yyyy-MM-dd");
        final var display = new SimpleDateFormat("EEE'_'dd");
        dates.add(new Pair("All", "All"));
        for (var i = 0; i < 7; i++) {
            dates.add(new Pair(iso.format(calendar.getTime()), display.format(calendar.getTime())));
            calendar.add(Calendar.DATE, -1);
        }
        return dates;
    }
}
