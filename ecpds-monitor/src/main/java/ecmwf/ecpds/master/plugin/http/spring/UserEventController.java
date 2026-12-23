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
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.util.HtmlUtils;
import org.springframework.web.util.UriUtils;

import com.fasterxml.jackson.databind.ObjectMapper;

import ecmwf.common.database.DataBaseCursor;
import ecmwf.common.database.Event;
import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.controller.user.user.PresentationEvent;
import ecmwf.ecpds.master.plugin.http.dao.Util;
import ecmwf.ecpds.master.plugin.http.home.users.UserHome;
import ecmwf.ecpds.master.plugin.http.model.users.User;

@Controller
public class UserEventController {
    private static final String DATE_KEY = "ecpds_user_dateNow";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Map<String, String> PATHS = Map.of("datatransfer", "/do/transfer/data", "datafile",
            "/do/datafile/datafile", "destination", "/do/transfer/destination", "host", "/do/transfer/host",
            "transferserver", "/do/datafile/transferserver", "transfergroup", "/do/datafile/transfergroup", "apiclient",
            "/do/user/api", "incominguser", "/do/user/incoming");
    private final Backend backend;

    interface Backend {
        Collection<Event> events(String user, Date date, String search, DataBaseCursor cursor) throws Exception;

        User user(String id) throws ECMWFException;
    }

    @Autowired
    public UserEventController() {
        this(new Backend() {
            public Collection<Event> events(final String user, final Date date, final String search,
                    final DataBaseCursor cursor) throws Exception {
                return MasterManager.getDB().getECuserEvents(user, date, search, cursor);
            }

            public User user(final String id) throws ECMWFException {
                return UserHome.findByPrimaryKey(id);
            }
        });
    }

    UserEventController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping("/user/event")
    public ModelAndView page(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        final var date = date(request);
        final var view = new ModelAndView("user/events");
        view.addObject("title", "Web User Events");
        view.addObject("selectedDate", date);
        view.addObject("dateOptions", dateOptions());
        return view;
    }

    @GetMapping("/user/event/{id}")
    public ModelAndView userPage(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        final var selected = date(request);
        final var view = new ModelAndView("user/user-events");
        view.addObject("title", "Web Event Log for " + id);
        view.addObject("user", backend.user(id));
        view.addObject("selectedDate", selected);
        view.addObject("dateOptions", dateOptions());
        try {
            final var events = backend.events(id, new SimpleDateFormat("yyyy-MM-dd").parse(selected),
                    request.getParameter("search"), new DataBaseCursor("0", "2", 0, 25));
            view.addObject("events", events.stream().map(PresentationEvent::new).toList());
        } catch (final Exception e) {
            throw new ECMWFException("Error getting history", e);
        }
        return view;
    }

    @GetMapping("/user/event/list")
    public ModelAndView list(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        final var draw = integer(request.getParameter("draw"), 1);
        final var start = Math.max(0, Math.min(integer(request.getParameter("start"), 0), Integer.MAX_VALUE - 250));
        final var length = Math.max(1, Math.min(integer(request.getParameter("length"), 25), 250));
        final var column = integer(request.getParameter("order[0][column]"), 0);
        final var sort = column >= 0 && column <= 2 ? column : 0;
        final var order = "asc".equalsIgnoreCase(request.getParameter("order[0][dir]")) ? "1" : "2";
        final var result = JSON.createObjectNode();
        result.put("draw", draw);
        final var rows = result.putArray("data");
        try {
            final var events = backend.events(request.getParameter("webuser"),
                    new SimpleDateFormat("yyyy-MM-dd").parse(date(request)), request.getParameter("search"),
                    new DataBaseCursor(String.valueOf(sort), order, start, start + length));
            final var count = Util.getCollectionFrom(events);
            result.put("recordsTotal", count);
            result.put("recordsFiltered", count);
            for (final var raw : events) {
                final var event = new PresentationEvent(raw);
                final var type = event.getType();
                final var row = rows.addArray();
                final var time = event.getTime() == null ? event.getDate() : event.getTime();
                row.add(time == null ? "" : new SimpleDateFormat("HH:mm:ss").format(time));
                row.add(userHtml(event, request.getContextPath()));
                row.add(escape(event.getAction()));
                row.add(commentHtml(event.getComment()));
                row.add(entityHtml(event, type, request.getContextPath()));
                row.add(event.getFileName() == null || event.getFileName().isBlank()
                        || "N/A".equals(event.getFileName()) ? "<span class=\"text-muted\">—</span>"
                                : escape(event.getFileName()));
                row.add(linkHtml(event, type, request.getContextPath()));
            }
        } catch (final Exception e) {
            rows.removeAll();
            result.put("recordsTotal", 0);
            result.put("recordsFiltered", 0);
            result.put("error", QueryFailure.message(e, e.getMessage() == null ? "Unable to load events" : e.getMessage()));
        }
        try {
            response.setContentType("application/json; charset=UTF-8");
            response.setCharacterEncoding("UTF-8");
            JSON.writeValue(response.getWriter(), result);
        } catch (final java.io.IOException e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
        return null;
    }

    private static String date(final HttpServletRequest request) {
        var date = request.getParameter("date");
        if (date == null || date.isBlank()) {
            final var stored = request.getSession().getAttribute(DATE_KEY);
            date = stored == null ? new SimpleDateFormat("yyyy-MM-dd").format(new Date()) : stored.toString();
        }
        request.getSession().setAttribute(DATE_KEY, date);
        return date;
    }

    private static List<String> dateOptions() {
        final var format = new SimpleDateFormat("yyyy-MM-dd");
        final var days = new ArrayList<String>();
        final var calendar = Calendar.getInstance();
        // The events are kept 14 days: today and the 14 days before.
        for (var i = 0; i < 15; i++) {
            days.add(format.format(calendar.getTime()));
            calendar.add(Calendar.DATE, -1);
        }
        return days;
    }

    private static String userHtml(final PresentationEvent event, final String context) {
        if (event.getActivity() == null || event.getActivity().getECUser() == null)
            return "";
        final var name = event.getActivity().getECUser().getName();
        final var host = event.getActivity().getHost();
        final var title = host == null || host.isEmpty() ? ""
                : " title=\"Web User logged in from " + escape(host) + "\"";
        return "<a href=\"" + escape(context) + "/do/user/event/" + segment(name) + "\"" + title + ">" + escape(name)
                + "</a>";
    }

    private static String entityHtml(final PresentationEvent event, final String type, final String context) {
        final var name = event.getName();
        if (name == null || name.isBlank())
            return "";
        final var path = PATHS.get(type);
        if (path == null || event.getLinkId() == null || event.getLinkId().isBlank())
            return escape(name);
        return "<a href=\"" + escape(context) + path + "/" + segment(event.getLinkId()) + "\">" + escape(name) + "</a>";
    }

    private static String linkHtml(final PresentationEvent event, final String type, final String context) {
        if ("lost".equals(type))
            return escape(event.getName() == null || event.getName().isBlank() ? event.getLinkId() : event.getName());
        final var path = PATHS.get(type);
        if (path == null || event.getLinkId() == null || event.getLinkId().isBlank())
            return "";
        return "<a href=\"" + escape(context) + path + "/" + segment(event.getLinkId())
                + "\" title=\"View related object\"><i class=\"bi bi-arrow-right-square\"></i></a>";
    }

    private static String commentHtml(final String comment) {
        if (comment == null || comment.isBlank())
            return "";
        final var trimmed = comment.trim();
        if ("SUCCESSFUL".equals(trimmed))
            return "<i class=\"bi bi-check-circle-fill text-success\" title=\"SUCCESSFUL\"></i>";
        if (trimmed.startsWith("NOT-SUCCESSFUL")) {
            final var rest = trimmed.substring("NOT-SUCCESSFUL".length()).trim();
            final var detail = rest.startsWith("<-") ? rest.substring(2).trim() : rest;
            final var icon = "<i class=\"bi bi-x-circle-fill text-danger\" title=\"NOT-SUCCESSFUL\"></i>";
            return detail.isEmpty() ? icon : icon + " <span class=\"text-danger\">" + escape(detail) + "</span>";
        }
        return escape(trimmed);
    }

    private static String segment(final String value) {
        return escape(UriUtils.encodePathSegment(value == null ? "" : value, StandardCharsets.UTF_8));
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

    private static ModelAndView denial(final MonitorAuthorization.Result result) {
        return switch (result) {
        case LOGIN -> new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
        case UNAUTHORIZED, ALLOWED -> null;
        };
    }
}
