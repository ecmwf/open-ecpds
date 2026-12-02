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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.ModelAndView;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.OperationalEventJournalStatus;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.dao.Util;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.services.users.StartPageAccess;

@Controller
public class OperationalEventJournalController {
    private static final String TOKEN = OperationalEventJournalController.class.getName() + ".csrf";
    private static final Logger LOG = LogManager.getLogger(OperationalEventJournalController.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private final MessageSource messages;
    private final Backend backend;

    interface Backend {
        OperationalEventJournalStatus status(User user, boolean full) throws Exception;

        void collection(User user, boolean paused) throws Exception;

        void delivery(User user, boolean paused) throws Exception;

        long discard(User user) throws Exception;
    }

    @Autowired
    public OperationalEventJournalController(final MessageSource messages) {
        this(messages, new Backend() {
            public OperationalEventJournalStatus status(final User user, final boolean full) throws Exception {
                return MasterManager.getMI().getOperationalEventJournalStatus(Util.getECpdsSessionFromObject(user),
                        full);
            }

            public void collection(final User user, final boolean paused) throws Exception {
                MasterManager.getMI().setOperationalEventCollectionPaused(Util.getECpdsSessionFromObject(user), paused);
            }

            public void delivery(final User user, final boolean paused) throws Exception {
                MasterManager.getMI().setOperationalEventDeliveryPaused(Util.getECpdsSessionFromObject(user), paused);
            }

            public long discard(final User user) throws Exception {
                return MasterManager.getMI().discardOperationalEventJournal(Util.getECpdsSessionFromObject(user));
            }
        });
    }

    OperationalEventJournalController(final MessageSource messages, final Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    @RequestMapping({ "/monitoring/eventjournal", "/admin/eventjournal" })
    public ModelAndView handle(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        switch (MonitorAuthorization.check(request, response, request.getPathInfo(), (user, path) -> StartPageAccess
                .canAccessOperations(user, key -> messages.getMessage(key, null, "", request.getLocale())))) {
        case LOGIN:
            return new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO:
            return new ModelAndView("forward:/do/login?auto=false");
        case UNAUTHORIZED:
            return null;
        case ALLOWED:
            break;
        default:
            throw new IllegalStateException("Unknown authorization result");
        }
        response.setHeader("Cache-Control", "no-store");
        final var session = request.getSession();
        final String token;
        synchronized (session) {
            if (!(session.getAttribute(TOKEN) instanceof String)) {
                session.setAttribute(TOKEN, UUID.randomUUID().toString());
            }
            token = (String) session.getAttribute(TOKEN);
        }
        final var user = (User) session.getAttribute(User.SESSION_KEY);
        if ("POST".equalsIgnoreCase(request.getMethod())) {
            final var submitted = request.getParameter("csrf");
            if (submitted == null || submitted.length() > 128 || !MessageDigest
                    .isEqual(token.getBytes(StandardCharsets.UTF_8), submitted.getBytes(StandardCharsets.UTF_8))) {
                return error(response, 403, "The form expired or is invalid; reload the page.");
            }
            try {
                final var operation = request.getParameter("op");
                if ("discard".equals(operation)) {
                    if (!"discard".equals(request.getParameter("confirmation"))) {
                        throw new IllegalArgumentException("Confirm permanent deletion of pending journal events.");
                    }
                    return status(response, user, true, backend.discard(user));
                }
                final var state = request.getParameter("state");
                final boolean paused;
                if ("paused".equals(state)) {
                    paused = true;
                } else if ("resumed".equals(state)) {
                    paused = false;
                } else {
                    throw new IllegalArgumentException("Unknown journal control state");
                }
                if ("collection".equals(operation)) {
                    backend.collection(user, paused);
                } else if ("delivery".equals(operation)) {
                    backend.delivery(user, paused);
                } else {
                    throw new IllegalArgumentException("Unknown journal control");
                }
                return status(response, user, true, null);
            } catch (final IllegalStateException e) {
                return error(response, 409, e.getMessage());
            } catch (final IllegalArgumentException e) {
                LOG.warn("Invalid operational event journal control request", e);
                return error(response, 400, e.getMessage());
            } catch (final Exception e) {
                LOG.warn("Operational event journal control failed", e);
                return error(response, 503, "Unable to update operational event journal controls.");
            }
        }
        if (!"status".equals(request.getParameter("json"))) {
            final var view = new ModelAndView("monitoring/eventjournal");
            view.addObject("title", "OpenTelemetry Journal");
            view.addObject("journalCsrf", token);
            try {
                final var status = backend.status(user, false);
                view.addObject("journalStatus", status);
                view.addObject("journalEnabled", status.enabled());
                view.addObject("journalDanger", status.danger());
                view.addObject("journalAttention", status.attention());
                view.addObject("journalHadPersistenceFailures", status.hasUnacknowledgedPersistenceFailures());
            } catch (final Exception e) {
                LOG.warn("Cannot retrieve operational event journal runtime status", e);
                view.addObject("journalUnavailable", true);
            }
            return view;
        }
        try {
            return status(response, user, false, null);
        } catch (final Exception e) {
            LOG.warn("Cannot retrieve operational event journal monitoring data", e);
            return error(response, 503,
                    "Journal status unavailable. Unable to retrieve monitoring data from the Master.");
        }
    }

    private ModelAndView status(final HttpServletResponse response, final User user, final boolean changed,
            final Long discarded) throws Exception {
        final var status = backend.status(user, true);
        final var root = JSON.createObjectNode();
        root.set("journal", JSON.valueToTree(status));
        root.put("state", status.state());
        root.put("danger", status.danger());
        root.put("attention", status.attention());
        root.put("changed", changed);
        if (discarded != null) {
            root.put("discarded", discarded);
        }
        writeJson(response, root);
        return null;
    }

    private ModelAndView error(final HttpServletResponse response, final int status, final String message)
            throws ECMWFException {
        response.setStatus(status);
        final var root = JSON.createObjectNode();
        root.put("error", message);
        try {
            writeJson(response, root);
        } catch (final IOException e) {
            throw new ECMWFException("Cannot write operational event journal response");
        }
        return null;
    }

    private static void writeJson(final HttpServletResponse response, final ObjectNode root) throws IOException {
        response.setContentType("application/json; charset=UTF-8");
        response.setCharacterEncoding("UTF-8");
        JSON.writeValue(response.getWriter(), root);
    }
}
