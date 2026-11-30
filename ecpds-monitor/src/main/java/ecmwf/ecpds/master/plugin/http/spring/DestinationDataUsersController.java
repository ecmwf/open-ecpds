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

import java.util.List;
import java.util.Map;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.servlet.ModelAndView;

import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.home.transfer.DestinationHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.Destination;
import ecmwf.ecpds.master.plugin.http.model.transfer.IncomingUser;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.services.monitoring.DestinationDataUsers;

@Controller
public class DestinationDataUsersController {
    interface Backend {
        Destination destination(String id) throws ECMWFException;

        Map<String, List<IncomingUser>> users(Destination destination) throws Exception;
    }

    private final Backend backend;
    private final MessageSource messages;

    @Autowired
    public DestinationDataUsersController(final MessageSource messages) {
        this(messages, new Backend() {
            public Destination destination(final String id) throws ECMWFException {
                return DestinationHome.findByPrimaryKey(id);
            }

            public Map<String, List<IncomingUser>> users(final Destination destination) throws Exception {
                return DestinationDataUsers.find(destination);
            }
        });
    }

    DestinationDataUsersController(final MessageSource messages, final Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    @GetMapping(value = "/transfer/destination/{id}", params = { "mode=datausers", "!json" })
    public ModelAndView dataUsers(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return switch (auth) {
            case LOGIN -> new ModelAndView("forward:/do/login");
            case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
            case UNAUTHORIZED, ALLOWED -> null;
            };
        response.setHeader("Cache-Control", "no-store");
        final var destination = backend.destination(id);
        final var view = new ModelAndView("transfer/destination-datausers");
        view.addObject("title", "Data Users for " + destination.getName());
        view.addObject("destination", destination);
        final var base = messages.getMessage("incoming.basepath", null, "", request.getLocale());
        final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
        view.addObject("canManageUsers",
                !base.isEmpty() && MonitorNavigation.canAccess(user, request.getServerName(), base + "/"));
        try {
            final var users = backend.users(destination);
            view.addObject("directUsers", users.get("direct"));
            view.addObject("policyUsers", users.get("policy"));
        } catch (final Exception e) {
            view.addObject("usersError", "Could not load associated data users.");
        }
        return view;
    }
}
