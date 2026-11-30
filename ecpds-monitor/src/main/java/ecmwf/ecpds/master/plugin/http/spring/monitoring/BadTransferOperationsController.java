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
import java.util.Collection;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.util.UriUtils;

import ecmwf.common.database.DataBaseCursor;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.home.transfer.DataTransferHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.DestinationHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.DataTransfer;
import ecmwf.ecpds.master.plugin.http.model.transfer.Destination;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.spring.MonitorAuthorization;
import ecmwf.ecpds.master.plugin.http.spring.MonitorRedirectView;

@Controller
public class BadTransferOperationsController {
    private static final String TOKEN = BadTransferOperationsController.class.getName() + ".csrf";
    private static final Logger LOG = LogManager.getLogger(BadTransferOperationsController.class);
    private final Backend backend;

    interface Backend {
        Destination destination(String name) throws Exception;

        Collection<DataTransfer> find(Destination destination, DataBaseCursor cursor) throws Exception;
    }

    @Autowired
    public BadTransferOperationsController() {
        this(new Backend() {
            public Destination destination(final String name) throws Exception {
                return DestinationHome.findByPrimaryKey(name);
            }

            public Collection<DataTransfer> find(final Destination destination, final DataBaseCursor cursor)
                    throws Exception {
                return DataTransferHome.findSortedBadByDestination(destination, cursor);
            }
        });
    }

    BadTransferOperationsController(final Backend backend) {
        this.backend = backend;
    }

    static String token(final HttpSession session) {
        synchronized (session) {
            if (!(session.getAttribute(TOKEN) instanceof String)) {
                session.setAttribute(TOKEN, UUID.randomUUID().toString());
            }
            return (String) session.getAttribute(TOKEN);
        }
    }

    @PostMapping("/admin/requeue/{destination}")
    public ModelAndView requeue(final HttpServletRequest request, final HttpServletResponse response,
            @PathVariable("destination") final String destination) throws ECMWFException, IOException {
        return handle(request, response, destination, false);
    }

    @PostMapping("/admin/delete/{destination}")
    public ModelAndView delete(final HttpServletRequest request, final HttpServletResponse response,
            @PathVariable("destination") final String destination) throws ECMWFException, IOException {
        return handle(request, response, destination, true);
    }

    private ModelAndView handle(final HttpServletRequest request, final HttpServletResponse response, final String name,
            final boolean delete) throws ECMWFException, IOException {
        switch (MonitorAuthorization.check(request, response, request.getPathInfo())) {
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
        final var submitted = request.getParameter("csrf");
        final var expected = request.getSession().getAttribute(TOKEN);
        if (!(expected instanceof String) || submitted == null || submitted.length() > 128
                || !MessageDigest.isEqual(((String) expected).getBytes(StandardCharsets.UTF_8),
                        submitted.getBytes(StandardCharsets.UTF_8))) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "The form expired or is invalid; reload the page.");
            return null;
        }
        if (!"true".equals(request.getParameter(delete ? "delete" : "restart"))) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Missing operation confirmation.");
            return null;
        }
        final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
        try {
            final var destination = backend.destination(name);
            final var rawSearch = request.getParameter("search");
            final var search = rawSearch == null ? "" : rawSearch.replace("'", "").replace("\\", "").trim();
            final var cursor = new DataBaseCursor("0", "1", 0, 100, search);
            int count = 0;
            int failed = 0;
            Collection<DataTransfer> batch;
            do {
                batch = backend.find(destination, cursor);
                var processed = 0;
                for (final var transfer : batch) {
                    try {
                        if (delete) {
                            transfer.delete(user);
                        } else {
                            transfer.requeue(user);
                        }
                        count++;
                        processed++;
                    } catch (final Exception e) {
                        failed++;
                        LOG.warn("Problem {} Data Transfer '{}'", delete ? "deleting" : "requeuing", transfer.getId(),
                                e);
                    }
                }
                if (processed == 0) {
                    break;
                }
            } while (!batch.isEmpty());
            LOG.info("{} {} outstanding transfer(s) for destination '{}' ({} failed)", delete ? "Deleted" : "Requeued",
                    count, name, failed);
        } catch (final Exception e) {
            LOG.warn("Unable to process outstanding transfers for destination '{}'", name, e);
            response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE,
                    "Unable to process outstanding transfers; some transfers may already have been processed.");
            return null;
        }
        final var target = "/do/monitoring/unsuccessful/" + UriUtils.encodePathSegment(name, StandardCharsets.UTF_8);
        return new ModelAndView(new MonitorRedirectView(target, true));
    }
}
