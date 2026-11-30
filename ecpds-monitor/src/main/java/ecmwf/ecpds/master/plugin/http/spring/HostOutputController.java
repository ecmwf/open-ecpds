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

import java.util.ArrayList;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.servlet.ModelAndView;

import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.home.transfer.HostHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.Host;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.services.transfer.HostPropertyValidation;
import ecmwf.ecpds.master.transfer.HostOption;

@Controller
public class HostOutputController {
    interface Backend {
        Host find(String id) throws ECMWFException;
    }

    private final Backend backend;
    private final MessageSource messages;

    @Autowired
    public HostOutputController(final MessageSource messages) {
        this(messages, HostHome::findByPrimaryKey);
    }

    HostOutputController(final MessageSource messages, final Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    @GetMapping("/transfer/host/edit/getOutput/view/{id}")
    public ModelAndView view(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return switch (authorization) {
            case LOGIN -> new ModelAndView("forward:/do/login");
            case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
            case UNAUTHORIZED, ALLOWED -> null;
            };
        response.setHeader("Cache-Control", "no-store");
        final var host = backend.find(id);
        host.setUser((User) request.getSession().getAttribute(User.SESSION_KEY));
        final var view = new ModelAndView("transfer/host-output");
        view.addObject("title", "Acquisition Console");
        view.addObject("host", host);
        final var historyPath = messages.getMessage("transferhistory.basepath", null, "", request.getLocale());
        if (!historyPath.isEmpty() && MonitorNavigation.canAccess(
                (User) request.getSession().getAttribute(User.SESSION_KEY), request.getServerName(), historyPath + "/"))
            view.addObject("formattedHostOutput",
                    HostFormattedOutput.render(host.getFormattedLastOutput(), request.getContextPath()));
        view.addObject("hostCsrf", HostActionController.token(request.getSession()));
        view.addObject("hostPropErrors", HostPropertyValidation.hasPropertyErrors(host));
        try {
            view.addObject("acquisitionNote", acquisitionNote(host));
        } catch (final Exception ignored) {
        }
        try {
            final var guide = TransferMethodController.guide(request, host.getTransferMethod().getModuleGuide());
            if (guide != null)
                view.addObject("moduleGuide", guide);
        } catch (final Exception ignored) {
        }
        return view;
    }

    static String acquisitionNote(final Host host) throws ECMWFException {
        if (!HostOption.ACQUISITION.equals(host.getType()))
            return "";
        final var reasons = new ArrayList<String>();
        for (final var destination : host.getDestinations()) {
            if (!destination.getActive())
                reasons.add(destination.getName() + " is disabled");
            else if (!destination.getAcquisition())
                reasons.add(destination.getName() + " has acquisition disabled");
            else {
                final var status = destination.getStatusCode();
                if (!"STOP".equals(status) && !"INIT".equals(status) && !"FAIL".equals(status))
                    return "";
                reasons.add(destination.getName() + " is "
                        + ("STOP".equals(status) ? "stopped" : "INIT".equals(status) ? "not yet started" : "failed"));
            }
        }
        if (reasons.isEmpty())
            return "";
        return reasons.size() == 1 ? reasons.get(0) + " \u2014 start it to allow the listing to run"
                : "none of the " + reasons.size() + " associated destinations is eligible: "
                        + String.join(", ", reasons) + " \u2014 start at least one to allow the listing to run";
    }
}
