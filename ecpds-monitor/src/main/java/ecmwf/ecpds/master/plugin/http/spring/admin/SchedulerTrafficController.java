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
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.services.monitoring.SchedulerTrafficService;
import ecmwf.ecpds.master.plugin.http.spring.MonitorAuthorization;

/** Read-only administration view of the Master's background traffic workers. */
@Controller
public class SchedulerTrafficController {
    private static final String PATH = "/admin/schedulertraffic";
    private static final Logger LOG = LogManager.getLogger(SchedulerTrafficController.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private final MessageSource messages;
    private final SchedulerTrafficService.Backend backend;

    @Autowired
    public SchedulerTrafficController(final MessageSource messages) {
        this(messages, type -> MasterManager.getMI().getSchedulerTraffic(type));
    }

    SchedulerTrafficController(final MessageSource messages, final SchedulerTrafficService.Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    @RequestMapping(PATH)
    public ModelAndView handle(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException, IOException {
        switch (MonitorAuthorization.check(request, response, PATH)) {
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
        final var requested = request.getParameter("type");
        final var type = requested == null ? "Proxy" : requested;
        final var json = "list".equals(request.getParameter("json"));
        response.setHeader("Cache-Control", "no-store");
        if (!SchedulerTrafficService.isValidType(type)) {
            LOG.warn("Invalid scheduler traffic type: {}", type);
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            if (json) {
                writeJson(response, MAPPER.createObjectNode().put("error", "Select Proxy, Backup or Replication."));
            } else {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Select Proxy, Backup or Replication.");
            }
            return null;
        }
        if (!json) {
            final var view = new ModelAndView("admin/schedulertraffic");
            view.addObject("title", "Scheduler Traffic");
            view.addObject("schedulerTrafficType", type);
            return view;
        }
        final ObjectNode root;
        try {
            final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
            root = SchedulerTrafficService.snapshot(type, user,
                    key -> messages.getMessage(key, null, null, request.getLocale()), backend);
        } catch (final Exception e) {
            LOG.warn("Cannot retrieve {} scheduler traffic", type, e);
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            writeJson(response, MAPPER.createObjectNode().put("error",
                    "Unable to retrieve scheduler traffic from the Master. Refresh to retry."));
            return null;
        }
        writeJson(response, root);
        return null;
    }

    private static void writeJson(final HttpServletResponse response, final ObjectNode root) throws ECMWFException {
        response.setContentType("application/json; charset=UTF-8");
        response.setCharacterEncoding("UTF-8");
        try {
            MAPPER.writeValue(response.getWriter(), root);
        } catch (final IOException e) {
            LOG.warn("Cannot write scheduler traffic response", e);
            throw new ECMWFException("Cannot write scheduler traffic response: " + e.getMessage());
        }
    }
}
