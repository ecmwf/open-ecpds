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
public class PurgeController {
    private static final Logger log = LogManager.getLogger(PurgeController.class);
    private static final String PATH = "/admin/purge";
    private static final String TOKEN = PurgeController.class.getName() + ".csrf";
    private static final String CONFIRM = PurgeController.class.getName() + ".confirmation";
    private final Backend backend;

    record Result(int transfers, int files) {
    }

    interface Backend {
        boolean hasPassword() throws Exception;

        boolean validate(String password) throws Exception;

        Result purge(User user, boolean trigger, boolean force) throws Exception;
    }

    @Autowired
    public PurgeController() {
        this(new Backend() {
            public boolean hasPassword() throws Exception {
                return MasterManager.getDB().hasCriticalActionPassword();
            }

            public boolean validate(final String password) throws Exception {
                return MasterManager.getDB().validateCriticalActionPassword(password);
            }

            public Result purge(final User user, final boolean trigger, final boolean force) throws Exception {
                final var db = MasterManager.getDB();
                final var transfers = db.markAllDataTransfersForPurge();
                final var files = db.markAllDataFilesForPurge();
                log.warn("PURGE ALL DATA triggered by user '{}' - {} transfer(s) and {} file(s) marked "
                        + "(triggerNow={}, forceDeleteDB={})", user.getId(), transfers, files, trigger, force);
                if (trigger)
                    db.triggerAllPurge();
                if (force)
                    db.deleteAllDataImmediatelyAsync();
                return new Result(transfers, files);
            }
        });
    }

    PurgeController(final Backend backend) {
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
        final String csrf;
        synchronized (session) {
            if (!(session.getAttribute(TOKEN) instanceof String))
                session.setAttribute(TOKEN, UUID.randomUUID().toString());
            csrf = (String) session.getAttribute(TOKEN);
        }
        if (!post)
            return view("index", csrf);
        if (!matches(csrf, request.getParameter("csrf"))) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        final var step = request.getParameter("step");
        if ("1".equals(step)) {
            if (!"true".equals(request.getParameter("acknowledge"))) {
                final var result = view("index", csrf);
                result.addObject("purgeError", "Please acknowledge the warning before continuing.");
                return result;
            }
            final var confirmation = UUID.randomUUID().toString();
            synchronized (session) {
                session.setAttribute(CONFIRM, confirmation);
            }
            return confirm(csrf, confirmation, null);
        }
        if (!"2".equals(step)) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        final var supplied = request.getParameter("confirmation");
        synchronized (session) {
            if (!(session.getAttribute(CONFIRM) instanceof String expected) || !matches(expected, supplied)) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                return null;
            }
        }
        if (!"PURGE ALL DATA".equals(request.getParameter("phrase")))
            return confirm(csrf, supplied, "Confirmation phrase did not match. No data was deleted. Please try again.");
        try {
            if (backend.hasPassword() && !backend.validate(request.getParameter("purgePassword")))
                return confirm(csrf, supplied, "Server password incorrect. No data was deleted. Please try again.");
            synchronized (session) {
                if (!matches((String) session.getAttribute(CONFIRM), supplied)) {
                    response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                    return null;
                }
                session.removeAttribute(CONFIRM);
            }
            final var trigger = "true".equals(request.getParameter("triggerNow"));
            final var force = "true".equals(request.getParameter("forceDeleteDB"));
            final var result = backend.purge((User) session.getAttribute(User.SESSION_KEY), trigger, force);
            final var view = view("done", csrf);
            view.addObject("purgedTransfers", result.transfers());
            view.addObject("purgedFiles", result.files());
            view.addObject("triggered", trigger);
            view.addObject("forceDeleteDB", force);
            return view;
        } catch (final Exception e) {
            log.error("Purge failed", e);
            final var view = view("index", csrf);
            view.addObject("purgeError", "Purge failed: " + e.getMessage());
            return view;
        }
    }

    private ModelAndView confirm(final String csrf, final String confirmation, final String error) {
        final var view = view("confirm2", csrf);
        view.addObject("confirmation", confirmation);
        try {
            view.addObject("requiresPassword", backend.hasPassword());
        } catch (final Exception e) {
            view.addObject("purgeError", "Unable to check the critical password: " + e.getMessage());
            view.addObject("purgeUnavailable", true);
            return view;
        }
        if (error != null)
            view.addObject("purgeError", error);
        return view;
    }

    private static ModelAndView view(final String step, final String csrf) {
        final var view = new ModelAndView("admin/purge-" + step);
        view.addObject("title", "Purge All Data");
        view.addObject("purgeCsrf", csrf);
        return view;
    }

    private static boolean matches(final String expected, final String submitted) {
        return expected != null && submitted != null && submitted.length() <= 128 && MessageDigest
                .isEqual(expected.getBytes(StandardCharsets.UTF_8), submitted.getBytes(StandardCharsets.UTF_8));
    }
}
