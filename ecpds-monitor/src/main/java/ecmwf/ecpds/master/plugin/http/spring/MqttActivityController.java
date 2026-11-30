/*
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in in writing, software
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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Controller;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.ModelAndView;

import com.fasterxml.jackson.databind.ObjectMapper;

import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.dao.Util;
import ecmwf.ecpds.master.plugin.http.model.users.User;

/** Read-only MQTT activity with the existing monitoring permission rule. */
@Controller
public class MqttActivityController {
    private static final String PATH = "/monitoring/mqtt";
    private static final Logger LOG = LogManager.getLogger(MqttActivityController.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private final MessageSource messages;
    private final Backend backend;

    @Autowired
    public MqttActivityController(final MessageSource messages) {
        this(messages, (user, since, destination, topic, status, offset) -> MasterManager.getMI()
                .getMQTTActivity(Util.getECpdsSessionFromObject(user), since, destination, topic, status, offset));
    }

    MqttActivityController(final MessageSource messages, final Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    @FunctionalInterface
    interface Backend {
        Object get(User user, long since, String destination, String topic, String status, int offset) throws Exception;
    }

    @RequestMapping(PATH)
    public ModelAndView handle(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var result = MonitorAuthorization.check(request, response, PATH, (user, path) -> {
            final var base = messages.getMessage("monitoring.basepath", null, "", request.getLocale());
            return !base.isEmpty() && user.hasAccess(base + "/");
        });
        switch (result) {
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
        final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
        if (!"data".equals(request.getParameter("view"))) {
            final var view = new ModelAndView("monitoring/mqtt");
            view.addObject("title", "MQTT Activity");
            if ((user.hasAccess("/do/monitoring") || user.hasAccess("/do/monitoring/"))
                    && user.hasAccess("/do/transfer/history/")) {
                final var model = new ExtendedModelMap();
                MonitorPageData.journal(model, user);
                view.addAllObjects(model);
            }
            return view;
        }
        response.setContentType("application/json;charset=UTF-8");
        try {
            final var minutes = Math.max(0, Math.min(1440, number(request, "minutes", 60)));
            final var snapshot = backend.get(user, minutes == 0 ? 0 : System.currentTimeMillis() - minutes * 60000L,
                    text(request, "destination"), text(request, "topic"), text(request, "status"),
                    number(request, "offset", 0));
            JSON.writeValue(response.getWriter(), snapshot);
        } catch (final Exception e) {
            LOG.warn("Retrieving MQTT activity", e);
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        }
        return null;
    }

    private static int number(final HttpServletRequest request, final String name, final int fallback) {
        try {
            return Integer.parseInt(request.getParameter(name));
        } catch (final RuntimeException e) {
            return fallback;
        }
    }

    private static String text(final HttpServletRequest request, final String name) {
        final var value = request.getParameter(name);
        return value == null ? "" : value.substring(0, Math.min(1024, value.length()));
    }
}
