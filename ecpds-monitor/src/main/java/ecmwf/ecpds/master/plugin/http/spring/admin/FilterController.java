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
package ecmwf.ecpds.master.plugin.http.spring.admin;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.management.timer.Timer;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;

import ecmwf.common.technical.StreamManager;
import ecmwf.common.text.Format;
import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.dao.Util;
import ecmwf.ecpds.master.plugin.http.home.transfer.DestinationHome;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.spring.MonitorAuthorization;
import ecmwf.ecpds.master.plugin.http.util.bean.Pair;

/** Compression efficiency simulation. */
@Controller
public class FilterController {
    private static final String PATH = "/admin/filter";
    private static final String TOKEN = FilterController.class.getName() + ".csrf";
    private final Backend backend;

    interface Backend {
        List<Pair> destinations() throws Exception;

        String simulate(User user, String destination, String email, String filter, long date, boolean standby,
                String pattern) throws Exception;
    }

    @Autowired
    public FilterController() {
        this(new Backend() {
            public List<Pair> destinations() throws Exception {
                return Util.getDestinationPairList(DestinationHome.findAllNamesAndComments(), List.of());
            }

            public String simulate(final User user, final String destination, final String email, final String filter,
                    final long date, final boolean standby, final String pattern) throws Exception {
                return MasterManager.getMI().computeFilterEfficiency(Util.getECpdsSessionFromObject(user), destination,
                        email, filter, date, standby, pattern);
            }
        });
    }

    FilterController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping(PATH)
    public ModelAndView page(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        return handle(request, response, false);
    }

    @PostMapping(PATH)
    public ModelAndView post(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        return handle(request, response, true);
    }

    private ModelAndView handle(final HttpServletRequest request, final HttpServletResponse response,
            final boolean post) throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, PATH);
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return denial(authorization);
        response.setHeader("Cache-Control", "no-store");
        final var session = request.getSession();
        final String token;
        synchronized (session) {
            if (!(session.getAttribute(TOKEN) instanceof String))
                session.setAttribute(TOKEN, UUID.randomUUID().toString());
            token = (String) session.getAttribute(TOKEN);
        }
        final var user = (User) session.getAttribute(User.SESSION_KEY);
        final var userId = user.getId();
        final var email = userId != null && !userId.isBlank() ? userId + "@ecmwf.int" : value(request, "email", "");
        final var destination = value(request, "destination", "");
        final var filter = value(request, "filter", "");
        final var date = value(request, "date",
                Format.formatTime("yyyy-MM-dd", System.currentTimeMillis() - Timer.ONE_DAY));
        final var pattern = value(request, "pattern", "");
        final var standby = value(request, "includeStdby", "off");
        String error = null;
        if (post) {
            final var submitted = request.getParameter("csrf");
            if (submitted == null || submitted.length() > 128 || !MessageDigest
                    .isEqual(token.getBytes(StandardCharsets.UTF_8), submitted.getBytes(StandardCharsets.UTF_8))) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                return null;
            }
            try {
                if (destination.isBlank() || email.isBlank() || filter.isBlank() || date.isBlank())
                    throw new IllegalArgumentException("Complete the destination, email, compression and date.");
                if (StreamManager.NONE.equals(filter) || !Arrays.asList(StreamManager.modes).contains(filter))
                    throw new IllegalArgumentException("Select a valid compression algorithm.");
                try {
                    if (!LocalDate.parse(date).toString().equals(date))
                        throw new IllegalArgumentException("Enter a valid date (yyyy-MM-dd).");
                } catch (final java.time.DateTimeException e) {
                    throw new IllegalArgumentException("Enter a valid date (yyyy-MM-dd).", e);
                }
                final var enabled = "on".equalsIgnoreCase(standby) || "true".equalsIgnoreCase(standby)
                        || "yes".equalsIgnoreCase(standby);
                final var message = backend.simulate(user, destination, email, filter,
                        Format.toTime("yyyy-MM-dd", date), enabled, pattern);
                final var view = new ModelAndView("admin/filter-success");
                view.addObject("title", "Compress Files");
                view.addObject("message", message);
                return view;
            } catch (final Exception e) {
                error = e.getMessage() != null ? e.getMessage() : "Simulation failed.";
            }
        }
        final var view = new ModelAndView("admin/filter");
        view.addObject("title", "Compress Files");
        view.addObject("filterCsrf", token);
        view.addObject("filterSubmitted", post);
        view.addObject("filterActionForm", Map.of("destination", destination, "email", email, "filter", filter, "date",
                date, "pattern", pattern, "includeStdby", standby));
        final var filters = new ArrayList<String>();
        for (final var mode : StreamManager.modes)
            if (!StreamManager.NONE.equals(mode))
                filters.add(mode);
        view.addObject("filters", filters);
        try {
            view.addObject("destinations", backend.destinations());
        } catch (final Exception e) {
            view.addObject("destinations", List.of());
            if (error == null)
                error = "Unable to load destinations: " + e.getMessage();
        }
        if (error != null)
            view.addObject("filterError", error);
        return view;
    }

    private static String value(final HttpServletRequest request, final String name, final String fallback) {
        final var value = request.getParameter(name);
        return value != null ? value : fallback;
    }

    private static ModelAndView denial(final MonitorAuthorization.Result authorization) {
        return switch (authorization) {
        case LOGIN -> new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
        case UNAUTHORIZED, ALLOWED -> null;
        };
    }
}
