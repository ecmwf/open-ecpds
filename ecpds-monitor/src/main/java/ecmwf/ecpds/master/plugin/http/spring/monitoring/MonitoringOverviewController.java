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

import java.util.function.BooleanSupplier;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.ModelAndView;

import ecmwf.common.technical.Cnf;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.controller.monitoring.MonitoringRequest;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.model.users.UserException;
import ecmwf.ecpds.master.plugin.http.spring.MonitorAuthorization;
import ecmwf.ecpds.master.plugin.http.spring.MonitorRedirectView;

@Controller
public class MonitoringOverviewController {
    private static final String PATH = "/monitoring";
    private static final String SETTINGS = MonitoringOverviewController.class.getName() + ".settings";
    private final MessageSource messages;
    private final BooleanSupplier enabled;
    private final SnapshotFactory snapshots;

    @FunctionalInterface
    interface SnapshotFactory {
        Object create(String page, MonitoringSettings settings) throws ECMWFException;
    }

    @Autowired
    public MonitoringOverviewController(final MessageSource messages) {
        this(messages, () -> Cnf.at("MonitorPlugin", "statusCalculator", false),
                (page, settings) -> new MonitoringRequest(page, settings.getNetworksList(), settings.getTypesList(),
                        settings.getStatusList(), settings.getApplication()));
    }

    MonitoringOverviewController(final MessageSource messages, final BooleanSupplier enabled,
            final SnapshotFactory snapshots) {
        this.messages = messages;
        this.enabled = enabled;
        this.snapshots = snapshots;
    }

    @RequestMapping(PATH)
    public ModelAndView page(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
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
        final var session = request.getSession();
        final var settings = settings(request);
        if (!enabled.getAsBoolean()) {
            final var view = new ModelAndView("monitoring/overview-disabled");
            view.addObject("title", "Monitoring Disabled");
            return view;
        }
        final var user = (User) session.getAttribute(User.SESSION_KEY);
        final var history = messages.getMessage("transferhistory.basepath", null, "", request.getLocale());
        boolean historyAllowed = false;
        try {
            historyAllowed = !history.isEmpty() && user.hasAccess(request.getServerName(), history + "/");
        } catch (final UserException ignored) {
            // The legacy authorization tag treats lookup failures as denied.
        }
        if (!historyAllowed) {
            return new ModelAndView(new MonitorRedirectView("/do/start", true));
        }
        final var view = new ModelAndView("monitoring/overview");
        view.addObject("title", "Top Monitoring Display");
        view.addObject("monSesForm", settings);
        view.addObject("reqData", snapshots.create(request.getParameter("page"), settings));
        return view;
    }

    static MonitoringSettings settings(final HttpServletRequest request) {
        final var session = request.getSession();
        synchronized (session) {
            if (!(session.getAttribute(SETTINGS) instanceof MonitoringSettings)) {
                session.setAttribute(SETTINGS, new MonitoringSettings());
            }
            final var settings = (MonitoringSettings) session.getAttribute(SETTINGS);
            settings.update(request::getParameter);
            return settings;
        }
    }
}
