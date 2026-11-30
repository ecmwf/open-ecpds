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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.servlet.ModelAndView;

import ecmwf.ecpds.master.MasterManager;
import ecmwf.common.database.DataBaseException;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.home.transfer.DestinationHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.Destination;
import ecmwf.ecpds.master.plugin.http.services.monitoring.DestinationDataUsers;
import ecmwf.ecpds.master.plugin.http.spring.MonitorAuthorization;
import ecmwf.ecpds.master.plugin.http.spring.DestinationSelectionController;

@Controller
public class DestinationBadgeController {
    private final Backend backend;
    private final MessageSource messages;

    interface Backend {
        Destination find(String name) throws Exception;

        boolean exists(String name) throws Exception;

        int dataUsers(Destination destination) throws Exception;

        int badTransfers(Destination destination) throws Exception;
    }

    @Autowired
    public DestinationBadgeController(final MessageSource messages) {
        this(messages, new Backend() {
            public Destination find(final String name) throws Exception {
                return DestinationHome.findByPrimaryKey(name);
            }

            public boolean exists(final String name) throws Exception {
                try {
                    return MasterManager.getDB().getDestination(name, false) != null;
                } catch (final DataBaseException e) {
                    if (isMissingDestination(e, name))
                        return false;
                    throw e;
                }
            }

            public int dataUsers(final Destination destination) throws Exception {
                final var users = DestinationDataUsers.find(destination);
                return users.get("direct").size() + users.get("policy").size();
            }

            public int badTransfers(final Destination destination) throws Exception {
                return MasterManager.getDB().getBadDataTransfersByDestinationCount(destination.getName());
            }
        });
    }

    DestinationBadgeController(final MessageSource messages, final Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    static boolean isMissingDestination(final DataBaseException error, final String name) {
        // DataBase.get documents this message as the stable missing-entity contract.
        return error.getClass() == DataBaseException.class && error.getCause() == null
                && ("Destination not found: {" + name + "}").equals(error.getOriginalMessage());
    }

    @GetMapping(value = "/transfer/destination/{destination}", params = { "json=dataUsersCount" })
    public ModelAndView dataUsers(final HttpServletRequest request, final HttpServletResponse response,
            @PathVariable("destination") final String name) throws ECMWFException, IOException {
        return handle(request, response, name, "dataUsersCount");
    }

    @GetMapping(value = "/transfer/destination/{destination}", params = { "json=badTransfersCount" })
    public ModelAndView badTransfers(final HttpServletRequest request, final HttpServletResponse response,
            @PathVariable("destination") final String name) throws ECMWFException, IOException {
        return handle(request, response, name, "badTransfersCount");
    }

    @GetMapping(value = "/transfer/destination/{destination}", params = { "json=checkId" })
    public ModelAndView exists(final HttpServletRequest request, final HttpServletResponse response,
            @PathVariable("destination") final String name) throws ECMWFException, IOException {
        return handle(request, response, name, "checkId");
    }

    private ModelAndView handle(final HttpServletRequest request, final HttpServletResponse response, final String name,
            final String mode) throws ECMWFException, IOException {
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
        response.setContentType("application/json; charset=UTF-8");
        if ("checkId".equals(mode)) {
            try {
                final var exists = name != null && !name.isBlank() && backend.exists(name);
                response.getWriter().write("{\"exists\":" + exists + "}");
            } catch (final Exception e) {
                response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            }
            return null;
        }
        if (!DestinationSelectionController.canRead(name, request, messages)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        final Destination destination;
        try {
            destination = backend.find(name);
        } catch (final Exception e) {
            throw new ECMWFException("Error retrieving destination", e);
        }
        final int count;
        try {
            count = "dataUsersCount".equals(mode) ? backend.dataUsers(destination) : backend.badTransfers(destination);
        } catch (final Exception e) {
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            return null;
        }
        response.getWriter().write("{\"count\":" + count + "}");
        return null;
    }
}
