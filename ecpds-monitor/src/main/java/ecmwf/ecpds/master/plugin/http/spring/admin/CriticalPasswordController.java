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
import java.util.HexFormat;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;

import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.spring.MonitorAuthorization;

@Controller
public class CriticalPasswordController {
    private static final Logger log = LogManager.getLogger(CriticalPasswordController.class);
    private static final String PATH = "/admin/criticalpassword";
    private static final String TOKEN = CriticalPasswordController.class.getName() + ".csrf";
    private final Backend backend;

    interface Backend {
        boolean hasPassword() throws Exception;

        boolean validate(String password) throws Exception;

        void store(String hash) throws Exception;
    }

    @Autowired
    public CriticalPasswordController() {
        this(new Backend() {
            public boolean hasPassword() throws Exception {
                return MasterManager.getDB().hasCriticalActionPassword();
            }

            public boolean validate(final String password) throws Exception {
                return MasterManager.getDB().validateCriticalActionPassword(password);
            }

            public void store(final String hash) throws Exception {
                MasterManager.getDB().setCriticalActionPasswordHash(hash);
            }
        });
    }

    CriticalPasswordController(final Backend backend) {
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
            return switch (authorization) {
            case LOGIN -> new ModelAndView("forward:/do/login");
            case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
            case UNAUTHORIZED, ALLOWED -> null;
            };
        response.setHeader("Cache-Control", "no-store");
        final var session = request.getSession();
        final String token;
        synchronized (session) {
            if (!(session.getAttribute(TOKEN) instanceof String))
                session.setAttribute(TOKEN, UUID.randomUUID().toString());
            token = (String) session.getAttribute(TOKEN);
        }
        if (post) {
            final var submitted = request.getParameter("csrf");
            if (submitted == null || submitted.length() > 128 || !MessageDigest
                    .isEqual(token.getBytes(StandardCharsets.UTF_8), submitted.getBytes(StandardCharsets.UTF_8))) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                return null;
            }
        }
        final var view = new ModelAndView("admin/criticalpassword");
        view.addObject("title", "Critical Password");
        view.addObject("capCsrf", token);
        final boolean hasPassword;
        try {
            hasPassword = backend.hasPassword();
        } catch (final Exception e) {
            view.addObject("capError", "Unable to connect to the database: " + e.getMessage());
            view.addObject("capUnavailable", true);
            return view;
        }
        view.addObject("hasPassword", hasPassword);
        if (!post)
            return view;
        final var password = request.getParameter("newPassword");
        final var confirmation = request.getParameter("confirmPassword");
        if (password == null || password.length() < 12) {
            view.addObject("capError", "New password must be at least 12 characters.");
            return view;
        }
        if (!password.equals(confirmation)) {
            view.addObject("capError", "New password and confirmation do not match.");
            return view;
        }
        if (hasPassword) {
            try {
                if (!backend.validate(request.getParameter("currentPassword"))) {
                    view.addObject("capError", "Current password is incorrect.");
                    return view;
                }
            } catch (final Exception e) {
                view.addObject("capError", "Validation failed: " + e.getMessage());
                return view;
            }
        }
        try {
            final var hash = HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(password.getBytes(StandardCharsets.UTF_8)));
            backend.store(hash);
            final var user = (User) session.getAttribute(User.SESSION_KEY);
            log.warn("Critical Password {} by user '{}'", hasPassword ? "renewed" : "set for the first time",
                    user.getUid());
            view.addObject("capSuccess",
                    hasPassword ? "Critical Password renewed successfully." : "Critical Password set successfully.");
            view.addObject("hasPassword", true);
        } catch (final Exception e) {
            log.error("Failed to store critical password", e);
            view.addObject("capError", "Failed to store the password: " + e.getMessage());
        }
        return view;
    }
}
