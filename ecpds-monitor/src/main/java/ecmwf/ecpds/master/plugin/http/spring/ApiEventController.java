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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.util.HtmlUtils;
import org.springframework.web.util.UriUtils;

import com.fasterxml.jackson.databind.ObjectMapper;

import ecmwf.common.database.ApiEvent;
import ecmwf.common.database.DataBaseCursor;
import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.dao.Util;

@Controller
public class ApiEventController {
    private static final String DATE_KEY = "ecpds_apiEvent_dateNow";
    private static final ObjectMapper JSON = new ObjectMapper();
    private final Backend backend;

    interface Backend {
        Collection<ApiEvent> events(String client, Date date, String search, DataBaseCursor cursor) throws Exception;
    }

    @Autowired
    public ApiEventController() {
        this((client, date, search, cursor) -> MasterManager.getDB().getApiEventsFiltered(client, date, search,
                cursor));
    }

    ApiEventController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping("/user/api/events")
    public ModelAndView page(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        final var view = new ModelAndView("user/api-events");
        view.addObject("title", "API Events Log");
        view.addObject("selectedDate", date(request));
        view.addObject("clientFilter", request.getParameter("clientId"));
        final var days = new ArrayList<String>();
        final var calendar = Calendar.getInstance();
        final var format = new SimpleDateFormat("yyyy-MM-dd");
        // The events are kept 14 days: today and the 14 days before.
        for (var i = 0; i < 15; i++) {
            days.add(format.format(calendar.getTime()));
            calendar.add(Calendar.DATE, -1);
        }
        view.addObject("dateOptions", days);
        return view;
    }

    @GetMapping("/user/api/events/list")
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
        final var sort = column >= 0 && column <= 3 ? column : 0;
        final var order = "asc".equalsIgnoreCase(request.getParameter("order[0][dir]")) ? "1" : "2";
        final var result = JSON.createObjectNode();
        result.put("draw", draw);
        final var rows = result.putArray("data");
        try {
            // The events are read for one day only (an invalid date means today): the whole table is never read.
            Date selected;
            try {
                selected = new SimpleDateFormat("yyyy-MM-dd").parse(date(request));
            } catch (final java.text.ParseException ignored) {
                selected = new Date();
            }
            final var events = backend.events(request.getParameter("clientId"), selected,
                    request.getParameter("search"),
                    new DataBaseCursor(String.valueOf(sort), order, start, start + length));
            final var count = Util.getCollectionFrom(events);
            result.put("recordsTotal", count);
            result.put("recordsFiltered", count);
            for (final var event : events) {
                final var row = rows.addArray();
                row.add(event.getDate() == null ? "" : new SimpleDateFormat("HH:mm:ss").format(event.getDate()));
                final var client = event.getClientId();
                row.add(client == null || client.isBlank() ? ""
                        : "<a href=\"" + escape(request.getContextPath()) + "/do/user/api/"
                                + escape(UriUtils.encodePathSegment(client, StandardCharsets.UTF_8)) + "\"><code>"
                                + escape(client) + "</code></a>");
                row.add("<code>" + escape(event.getService()) + "</code>");
                row.add(escape(event.getHost()));
                row.add(event.getSuccess() ? "<span class=\"badge bg-success\">OK</span>"
                        : "<span class=\"badge bg-danger\">FAIL</span>");
                row.add(escape(event.getMessage()));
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

    private static int integer(final String value, final int fallback) {
        try {
            return Integer.parseInt(value);
        } catch (final NumberFormatException e) {
            return fallback;
        }
    }

    private static String escape(final String value) {
        return HtmlUtils.htmlEscape(value == null ? "" : value);
    }

    private static ModelAndView denial(final MonitorAuthorization.Result result) {
        return switch (result) {
        case LOGIN -> new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
        case UNAUTHORIZED, ALLOWED -> null;
        };
    }
}
