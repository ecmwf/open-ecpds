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

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.servlet.ModelAndView;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.dao.transfer.StatusBean;
import ecmwf.ecpds.master.plugin.http.home.datafile.TransferServerHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.TransferMethodHome;
import ecmwf.ecpds.master.plugin.http.util.bean.Pair;
import ecmwf.ecpds.master.transfer.DestinationOption;

/** Global transfer list page, enabled with the transfer list endpoint. */
@Controller
public class TransferListPageController {
    private static final Set<String> STATUSES = Set.of("INIT", "SCHE", "FETC", "HOLD", "WAIT", "EXEC", "DONE", "RETR",
            "STOP", "FAIL", "INTR");

    interface Backend {
        List<?> movers() throws Exception;

        List<?> methods() throws Exception;
    }

    private final Backend backend;

    @Autowired
    public TransferListPageController() {
        this(new Backend() {
            public List<?> movers() throws Exception {
                return new ArrayList<>(TransferServerHome.findAll());
            }

            public List<?> methods() throws Exception {
                return new ArrayList<>(TransferMethodHome.findAll());
            }
        });
    }

    TransferListPageController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping(value = "/transfer/data", params = "!json")
    public ModelAndView page(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return switch (auth) {
            case LOGIN -> new ModelAndView("forward:/do/login");
            case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
            case UNAUTHORIZED, ALLOWED -> null;
            };
        response.setHeader("Cache-Control", "no-store");
        final var savedStatus = value(request, "transferStatus", "EXEC");
        final var savedType = value(request, "transferType", "");
        final var validStatus = STATUSES.contains(savedStatus);
        final var validType = savedType.isEmpty() || DestinationOption.getTypes(true).stream()
                .anyMatch(entry -> savedType.equals(entry.getKey().toString()));
        if ((!validStatus && request.getParameter("transferStatus") != null)
                || (!validType && request.getParameter("transferType") != null)) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        final var status = validStatus ? savedStatus : "EXEC";
        final var type = validType ? savedType : "";
        LocalDate date;
        try {
            final var raw = value(request, "date", LocalDate.now().toString());
            date = "All".equals(raw) ? LocalDate.now() : LocalDate.parse(raw);
        } catch (final DateTimeParseException e) {
            if (request.getParameter("date") != null) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return null;
            }
            date = LocalDate.now();
        }
        final var search = value(request, "transferSearch", "");
        synchronized (request.getSession()) {
            request.getSession().setAttribute("transferStatus", status);
            request.getSession().setAttribute("transferType", type);
            request.getSession().setAttribute("date", date.toString());
            request.getSession().setAttribute("transferSearch", search);
        }
        final var view = new ModelAndView("transfer/data-list");
        view.addObject("title", "Data Transfers");
        view.addObject("selectedDate", date.toString());
        final var today = LocalDate.now();
        view.addObject("dateOptions",
                java.util.stream.IntStream.range(0, 9).mapToObj(i -> today.minusDays(i).toString()).toList());
        view.addObject("currentTransferStatus", new StatusBean(status));
        view.addObject("transferSearch", search);
        view.addObject("transferType", type);
        view.addObject("currentRefresh", refresh(request.getParameter("refreshPeriod")));
        view.addObject("monitorNickname", System.getProperty("monitor.nickName", "Monitor"));
        view.addObject("transferTypeOptions", DestinationOption.getTypes(true).stream()
                .map(entry -> new Pair(String.valueOf(entry.getKey()), entry.getValue())).toList());
        try {
            view.addObject("transferServerOptions", backend.movers());
        } catch (final Exception ignored) {
            view.addObject("transferServerOptions", List.of());
        }
        try {
            view.addObject("transferMethodOptions", backend.methods());
        } catch (final Exception ignored) {
            view.addObject("transferMethodOptions", List.of());
        }
        return view;
    }

    private static String value(final HttpServletRequest request, final String name, final String fallback) {
        final var session = request.getSession();
        synchronized (session) {
            final var value = request.getParameter(name);
            if (value != null)
                return value;
            final var saved = session.getAttribute(name);
            return saved instanceof String text ? text : fallback;
        }
    }

    private static int refresh(final String raw) {
        try {
            final var value = Integer.parseInt(raw);
            return Set.of(0, 30, 60, 300, 600).contains(value) ? value : 0;
        } catch (final NumberFormatException e) {
            return 0;
        }
    }
}
