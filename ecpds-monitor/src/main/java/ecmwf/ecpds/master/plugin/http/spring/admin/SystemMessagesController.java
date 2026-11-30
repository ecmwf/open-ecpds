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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.services.monitoring.SystemMessagesService;
import ecmwf.ecpds.master.plugin.http.spring.MonitorAuthorization;

/** System message administration. */
@Controller
public class SystemMessagesController {
    private static final String PATH = "/admin/systemmessages";
    private static final String TOKEN = SystemMessagesController.class.getName() + ".csrf";
    private static final Set<String> OPERATIONS = Set.of("save", "delete", "preview");
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Logger LOG = LogManager.getLogger(SystemMessagesController.class);
    private final SystemMessagesService service;

    @Autowired
    public SystemMessagesController() {
        this(new SystemMessagesService());
    }

    SystemMessagesController(final SystemMessagesService service) {
        this.service = service;
    }

    @GetMapping(PATH)
    public String page(final HttpServletRequest request, final HttpServletResponse response, final Model model)
            throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, request.getPathInfo());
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
        model.addAttribute("title", "System Messages");
        model.addAttribute("smCsrf", token);
        model.addAllAttributes(service.page());
        return "admin/systemmessages";
    }

    @PostMapping(PATH + "/{action}")
    public String operation(final HttpServletRequest request, final HttpServletResponse response,
            @PathVariable("action") final String action) throws ECMWFException, IOException {
        final var authorization = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return denial(authorization);
        response.setHeader("Cache-Control", "no-store");
        if (!OPERATIONS.contains(action)) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return null;
        }
        final var session = request.getSession();
        final var expected = session.getAttribute(TOKEN);
        final var submitted = request.getHeader("X-CSRF-Token");
        if (!(expected instanceof String) || submitted == null || submitted.length() > 128
                || !MessageDigest.isEqual(((String) expected).getBytes(StandardCharsets.UTF_8),
                        submitted.getBytes(StandardCharsets.UTF_8))) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        response.setContentType("application/json;charset=UTF-8");
        try {
            final Map<String, Object> body = JSON.readValue(request.getInputStream(), new TypeReference<>() {
            });
            final var user = (User) session.getAttribute(User.SESSION_KEY);
            response.getWriter().write(JSON.writeValueAsString(service.execute(action, body, user.getName())));
        } catch (final Exception e) {
            LOG.warn("System message operation {}", action, e);
            response.getWriter().write(JSON.writeValueAsString(
                    Map.of("success", false, "error", e.getMessage() != null ? e.getMessage() : "error")));
        }
        return null;
    }

    private static String denial(final MonitorAuthorization.Result authorization) {
        return switch (authorization) {
        case LOGIN -> "forward:/do/login";
        case LOGIN_NOAUTO -> "forward:/do/login?auto=false";
        case UNAUTHORIZED, ALLOWED -> null;
        };
    }
}
