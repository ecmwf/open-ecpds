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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.home.transfer.DestinationHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.Destination;
import ecmwf.ecpds.master.plugin.http.model.users.User;

@Controller
public class DestinationDeleteController {
    interface Backend {
        Destination find(String id) throws ECMWFException;
    }

    private final MessageSource messages;
    private final Backend backend;

    @Autowired
    public DestinationDeleteController(final MessageSource messages) {
        this(messages, DestinationHome::findByPrimaryKey);
    }

    DestinationDeleteController(final MessageSource messages, final Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    @GetMapping("/transfer/destination/edit/delete_form/{id}")
    public ModelAndView form(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var auth = authorize(id, request, response);
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        final var view = new ModelAndView("transfer/destination-delete");
        view.addObject("title", "Delete Destination");
        view.addObject("destination", backend.find(id));
        view.addObject("csrf", HostActionController.token(request.getSession()));
        return view;
    }

    @PostMapping("/transfer/destination/edit/delete/{id}")
    public ModelAndView delete(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var auth = authorize(id, request, response);
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        if (!HostActionController.validToken(request)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        backend.find(id).delete((User) request.getSession().getAttribute(User.SESSION_KEY));
        return new ModelAndView("redirect:/do/transfer/destination");
    }

    private MonitorAuthorization.Result authorize(final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return auth;
        response.setHeader("Cache-Control", "no-store");
        if (!DestinationSelectionController.canRead(id, request, messages)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return MonitorAuthorization.Result.UNAUTHORIZED;
        }
        return auth;
    }

    private static ModelAndView denial(final MonitorAuthorization.Result auth) {
        return switch (auth) {
        case LOGIN -> new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
        case UNAUTHORIZED, ALLOWED -> null;
        };
    }
}
