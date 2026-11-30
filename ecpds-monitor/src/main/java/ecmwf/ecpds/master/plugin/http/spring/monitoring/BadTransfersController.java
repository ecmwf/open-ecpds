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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.ModelAndView;

import com.fasterxml.jackson.databind.ObjectMapper;

import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.home.transfer.DataTransferHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.DestinationHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.Destination;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.services.monitoring.BadTransfersService;
import ecmwf.ecpds.master.plugin.http.spring.MonitorAuthorization;
import ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation;

@Controller
public class BadTransfersController {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final BadTransfersService.Provider provider;
    private final DestinationLookup destinations;
    private final MessageSource messages;

    @FunctionalInterface
    interface DestinationLookup {
        Destination find(String name) throws ECMWFException;
    }

    @Autowired
    public BadTransfersController(final MessageSource messages) {
        this(messages, DestinationHome::findByPrimaryKey, (name, cursor) -> DataTransferHome
                .findSortedBadByDestination(DestinationHome.findByPrimaryKey(name), cursor));
    }

    BadTransfersController(final MessageSource messages, final DestinationLookup destinations,
            final BadTransfersService.Provider provider) {
        this.messages = messages;
        this.destinations = destinations;
        this.provider = provider;
    }

    @RequestMapping("/monitoring/unsuccessful/{destination}")
    public ModelAndView page(final HttpServletRequest request, final HttpServletResponse response,
            @PathVariable("destination") final String name) throws ECMWFException {
        return handle(request, response, name, false);
    }

    @RequestMapping("/monitoring/unsuccessful/list/{destination}")
    public ModelAndView data(final HttpServletRequest request, final HttpServletResponse response,
            @PathVariable("destination") final String destination) throws ECMWFException {
        return handle(request, response, destination, true);
    }

    private ModelAndView handle(final HttpServletRequest request, final HttpServletResponse response, final String name,
            final boolean data) throws ECMWFException {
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
        if (data) {
            return writeData(request, response, name);
        }
        final var destination = destinations.find(name);
        final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
        final var view = new ModelAndView("monitoring/unsuccessful");
        view.addObject("title", "Outstanding Transfers for " + destination.getName());
        view.addObject("destination", destination);
        view.addObject("destinationAuthorized", destinationAuthorized(messages, request, user, destination));
        view.addObject("badTransfersCsrf", BadTransferOperationsController.token(request.getSession()));
        return view;
    }

    static boolean destinationAuthorized(final MessageSource messages, final HttpServletRequest request,
            final User user, final Destination destination) {
        final var host = request.getServerName();
        final var base = messages.getMessage("destination.basepath", null, "", request.getLocale());
        final var history = messages.getMessage("transferhistory.basepath", null, "", request.getLocale());
        final var global = !base.isEmpty() && MonitorNavigation.canAccess(user, host, base + "/");
        final var historyAccess = !history.isEmpty() && MonitorNavigation.canAccess(user, host, history + "/");
        final var specific = !global && !historyAccess && !base.isEmpty()
                && MonitorNavigation.canAccess(user, host, base + "/" + destination.getName());
        return global || !historyAccess && specific;
    }

    private ModelAndView writeData(final HttpServletRequest request, final HttpServletResponse response,
            final String destination) {
        final var root = BadTransfersService.snapshot(request::getParameter, destination, request.getContextPath(),
                provider);
        try {
            response.setContentType("application/json; charset=UTF-8");
            response.setCharacterEncoding("UTF-8");
            JSON.writeValue(response.getWriter(), root);
        } catch (final Exception e) {
            try {
                response.setContentType("application/json; charset=UTF-8");
                response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
                final var error = JSON.createObjectNode();
                error.put("draw", root.path("draw").asInt());
                error.put("recordsTotal", 0);
                error.put("recordsFiltered", 0);
                error.putArray("data");
                error.put("error", "Error building bad transfers list: " + e.getMessage());
                JSON.writeValue(response.getWriter(), error);
            } catch (final Exception ignored) {
            }
        }
        return null;
    }

}
