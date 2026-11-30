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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.util.UriUtils;

import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.home.transfer.IncomingUserHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.IncomingUser;
import ecmwf.ecpds.master.plugin.http.model.users.User;

@Controller
public class IncomingUserDetailController {
    private static final Logger LOG = LogManager.getLogger(IncomingUserDetailController.class);

    @FunctionalInterface
    interface Backend {
        IncomingUser find(String id) throws ECMWFException;
    }

    private final Backend backend;

    @Autowired
    public IncomingUserDetailController() {
        this(IncomingUserHome::findByPrimaryKey);
    }

    IncomingUserDetailController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping("/user/incoming/{id}")
    public ModelAndView detail(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        final var view = new ModelAndView("user/incoming-detail");
        view.addObject("title", "Data User");
        view.addObject("incoming", backend.find(id));
        final var actor = (User) request.getSession().getAttribute(User.SESSION_KEY);
        view.addObject("canCreateIncomingUser",
                actor.hasAccess(request.getContextPath() + "/do/user/incoming/edit/insert_form"));
        view.addObject("canUpdateIncomingUser",
                actor.hasAccess(request.getContextPath() + "/do/user/incoming/edit/update"));
        view.addObject("incomingCsrf", HostActionController.token(request.getSession()));
        return view;
    }

    @PostMapping("/user/incoming/edit/update/{id}/{operation:closeSession|closeAllSessions}/{value}")
    public ModelAndView closeSessions(@PathVariable("id") final String id,
            @PathVariable("operation") final String operation, @PathVariable("value") final String pathValue,
            final HttpServletRequest request, final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        if (!HostActionController.validToken(request)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        final var incoming = backend.find(id);
        final var actor = (User) request.getSession().getAttribute(User.SESSION_KEY);
        if ("closeSession".equals(operation)) {
            final var supplied = request.getParameter("session");
            final var session = (supplied == null || supplied.isBlank()) && !"_".equals(pathValue) ? pathValue
                    : supplied;
            if (session == null
                    || incoming.getIncomingConnections().stream().noneMatch(c -> session.equals(c.getId()))) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return null;
            }
            incoming.closeSession(actor, session);
        } else {
            for (final var connection : new ArrayList<>(incoming.getIncomingConnections())) {
                try {
                    incoming.closeSession(actor, connection.getId());
                } catch (final Exception e) {
                    LOG.warn("Could not close session {} for user {}: {}", connection.getId(), id, e.getMessage());
                }
            }
        }
        if ("XMLHttpRequest".equalsIgnoreCase(request.getHeader("X-Requested-With"))) {
            response.setStatus(HttpServletResponse.SC_NO_CONTENT);
            return null;
        }
        return new ModelAndView("redirect:/do/user/incoming/" + UriUtils.encodePathSegment(id, StandardCharsets.UTF_8));
    }

    private static ModelAndView denial(final MonitorAuthorization.Result result) {
        return switch (result) {
        case LOGIN -> new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
        case UNAUTHORIZED, ALLOWED -> null;
        };
    }
}
