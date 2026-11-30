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

import java.util.LinkedHashMap;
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
import ecmwf.ecpds.master.plugin.http.model.users.User;

@Controller
public class DestinationBasketController {
    interface Backend {
        Destination destination(String id) throws Exception;
    }

    private final MessageSource messages;
    private final Backend backend;

    @Autowired
    public DestinationBasketController(final MessageSource messages) {
        this(messages, DestinationHome::findByPrimaryKey);
    }

    DestinationBasketController(final MessageSource messages, final Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    @GetMapping("/transfer/destination/operations/{id}/validate")
    public ModelAndView basket(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return switch (auth) {
            case LOGIN -> new ModelAndView("forward:/do/login");
            case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
            case UNAUTHORIZED, ALLOWED -> null;
            };
        response.setHeader("Cache-Control", "no-store");
        if (!DestinationSelectionController.canRead(id, request, messages)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        try {
            final var view = new ModelAndView("transfer/destination-basket");
            final var destination = backend.destination(id);
            view.addObject("title", "Destination " + destination.getName());
            view.addObject("destination", destination);
            view.addObject("csrf", HostActionController.token(request.getSession()));
            final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
            final var base = messages.getMessage("destination.basepath", null, "", request.getLocale());
            final Map<String, Boolean> permitted = new LinkedHashMap<>();
            for (final var action : new String[] { "requeue", "stop", "increaseTransferPriority",
                    "decreaseTransferPriority", "setTransferPriority", "extendLifetime" }) {
                permitted.put(action, !base.isEmpty() && MonitorNavigation.canAccess(user, request.getServerName(),
                        base + "/operations/" + id + "/" + action));
            }
            permitted.put("delete", !base.isEmpty() && MonitorNavigation.canAccess(user, request.getServerName(),
                    base + "/deletions/" + id + "/delete"));
            view.addObject("permitted", permitted);
            return view;
        } catch (final Exception e) {
            throw new ECMWFException("Could not load destination selection", e);
        }
    }
}
