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
package ecmwf.ecpds.master.plugin.http.spring.monitoring;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.controller.monitoring.DelayNotificationService;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.spring.MonitorAuthorization;

@Controller
public class DelayNotificationController {
    private static final String TOKEN = DelayNotificationController.class.getName() + ".csrf";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Logger LOG = LogManager.getLogger(DelayNotificationController.class);
    private final Backend backend;

    @FunctionalInterface
    interface Backend {
        Map<String, Object> execute(String action, Map<String, Object> body, String user) throws Exception;
    }

    @Autowired
    public DelayNotificationController() {
        this(new DelayNotificationService()::execute);
    }

    DelayNotificationController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping("/monitoring/delaynotification")
    public ModelAndView page(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var result = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (result != MonitorAuthorization.Result.ALLOWED)
            return denial(result);
        final var session = request.getSession();
        final var user = (User) session.getAttribute(User.SESSION_KEY);
        final var view = new ModelAndView("monitoring/delay-notification");
        view.addObject("title", "Delay Notification");
        view.addObject("dnPreferenceUser", user.getUid());
        view.addObject("dnCsrf", token(session));
        response.setHeader("Cache-Control", "no-store");
        return view;
    }

    @PostMapping("/monitoring/delaynotification/{action}")
    public ModelAndView action(final HttpServletRequest request, final HttpServletResponse response,
            @PathVariable("action") final String action) throws IOException, ECMWFException {
        final var result = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (result != MonitorAuthorization.Result.ALLOWED)
            return denial(result);
        response.setHeader("Cache-Control", "no-store");
        final var session = request.getSession();
        final var expected = session.getAttribute(TOKEN);
        final var submitted = request.getHeader("X-CSRF-Token");
        if (!(expected instanceof String) || submitted == null || submitted.length() > 128
                || !MessageDigest.isEqual(((String) expected).getBytes(StandardCharsets.UTF_8),
                        submitted.getBytes(StandardCharsets.UTF_8))) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "The form expired or is invalid; reload the page.");
            return null;
        }
        response.setContentType("application/json;charset=UTF-8");
        try {
            final Map<String, Object> body = JSON.readValue(request.getInputStream(), new TypeReference<>() {
            });
            final var user = (User) session.getAttribute(User.SESSION_KEY);
            response.getWriter().write(JSON.writeValueAsString(backend.execute(action, body, user.getName())));
        } catch (final Exception e) {
            LOG.warn("Delay notification operation {}", action, e);
            response.getWriter().write(JSON.writeValueAsString(
                    Map.of("success", false, "error", e.getMessage() == null ? e.toString() : e.getMessage())));
        }
        return null;
    }

    public static String token(final HttpSession session) {
        synchronized (session) {
            if (!(session.getAttribute(TOKEN) instanceof String))
                session.setAttribute(TOKEN, UUID.randomUUID().toString());
            return (String) session.getAttribute(TOKEN);
        }
    }

    private static ModelAndView denial(final MonitorAuthorization.Result result) {
        return switch (result) {
        case LOGIN -> new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
        case ALLOWED, UNAUTHORIZED -> null;
        };
    }
}
