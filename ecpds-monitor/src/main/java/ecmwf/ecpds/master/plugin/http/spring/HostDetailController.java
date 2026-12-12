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
import java.util.List;
import java.util.Set;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.servlet.ModelAndView;

import ecmwf.common.technical.Cnf;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.home.transfer.EcTransModuleHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.HostHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.Destination;
import ecmwf.ecpds.master.plugin.http.model.transfer.Host;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.services.transfer.HostPropertyValidation;

@Controller
public class HostDetailController {
    interface Backend {
        Host host(String id) throws ECMWFException;

        List<String> moduleNames() throws ECMWFException;
    }

    private final Backend backend;
    private final MessageSource messages;

    @Autowired
    public HostDetailController(final MessageSource messages) {
        this(messages, new Backend() {
            public Host host(final String id) throws ECMWFException {
                return HostHome.findByPrimaryKey(id);
            }

            public List<String> moduleNames() throws ECMWFException {
                return EcTransModuleHome.findAll().stream().map(module -> module.getName()).toList();
            }
        });
    }

    HostDetailController(final MessageSource messages, final Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    @GetMapping(value = "/transfer/host/{id}", params = { "!json", "mode!=changelog" })
    public ModelAndView detail(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return switch (authorization) {
            case LOGIN -> new ModelAndView("forward:/do/login");
            case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
            case UNAUTHORIZED, ALLOWED -> null;
            };
        response.setHeader("Cache-Control", "no-store");
        final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
        final var host = backend.host(id);
        host.setUser(user);
        final var destBase = messages.getMessage("destination.basepath", null, "", request.getLocale());
        final var historyBase = messages.getMessage("transferhistory.basepath", null, "", request.getLocale());
        final var full = access(user, request, historyBase, "/");
        final var visible = new ArrayList<Destination>();
        final var destinations = host.getDestinations();
        for (final var destination : destinations)
            if (access(user, request, destBase, "/" + destination.getName()))
                visible.add(destination);
        if (!access(user, request, destBase, "/") && (full || visible.isEmpty())) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return null;
        }
        final var view = new ModelAndView("transfer/host-detail");
        view.addObject("title", "Host " + host.getNickName());
        view.addObject("host", host);
        if (full && "Acquisition".equals(host.getType()))
            view.addObject("formattedHostOutput",
                    HostFormattedOutput.render(host.getFormattedLastOutput(), request.getContextPath()));
        view.addObject("hostRestricted", !full);
        view.addObject("visibleDestinations", visible);
        view.addObject("hostRotationReason", HostRotationEligibility.reason(host, null));
        final var rotationEnabled = Cnf.at("HostPasswordRotation", "monitorEnabled", true) && request.isSecure();
        view.addObject("rotationDestinations", rotationDestinations(user, visible, request, destBase,
                rotationEnabled ? HostRotationGrants.forUser(user) : Set.of()));
        view.addObject("hostCsrf", HostActionController.token(request.getSession()));
        final var groupBase = messages.getMessage("transfergroup.basepath", null, "", request.getLocale());
        view.addObject("canViewHostGroup", access(user, request, groupBase, "/" + host.getTransferGroupName()));
        try {
            view.addObject("moduleNamesJson", new ObjectMapper().writeValueAsString(backend.moduleNames()));
        } catch (final Exception ignored) {
        }
        try {
            view.addObject("hostPropErrors", HostPropertyValidation.hasPropertyErrors(host));
        } catch (final Exception ignored) {
        }
        try {
            view.addObject("acquisitionNote", HostOutputController.acquisitionNote(host));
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

    private static boolean access(final User user, final HttpServletRequest request, final String base,
            final String suffix) {
        return !base.isEmpty() && MonitorNavigation.canAccess(user, request.getServerName(), base + suffix);
    }

    static List<String> rotationDestinations(final User user, final List<Destination> visible,
            final HttpServletRequest request, final String base, final Set<String> grants) {
        final var result = new ArrayList<String>();
        if (request.isSecure()) {
            for (final var destination : visible) {
                if (grants.contains(destination.getName())
                        && access(user, request, base, "/operations/" + destination.getName() + "/"))
                    result.add(destination.getName());
            }
        }
        return result;
    }
}
