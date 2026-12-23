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
import java.util.LinkedHashMap;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.fasterxml.jackson.databind.ObjectMapper;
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
public class DestinationTrafficController {
    interface Backend {
        Destination find(String id) throws ECMWFException;
    }

    private final MessageSource messages;
    private final Backend backend;
    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired
    public DestinationTrafficController(final MessageSource messages) {
        this(messages, DestinationHome::findByPrimaryKey);
    }

    DestinationTrafficController(final MessageSource messages, final Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    @GetMapping(value = "/transfer/destination/{id}", params = { "mode=traffic", "!json" })
    public ModelAndView traffic(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return switch (auth) {
            case LOGIN -> new ModelAndView("forward:/do/login");
            case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
            case UNAUTHORIZED, ALLOWED -> null;
            };
        response.setHeader("Cache-Control", "no-store");
        final var destination = backend.find(id);
        final var view = new ModelAndView("transfer/destination-traffic");
        view.addObject("title", "Destination " + destination.getName());
        view.addObject("destination", destination);
        final var base = messages.getMessage("datarates.basepath", null, "", request.getLocale());
        final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
        view.addObject("canViewDataRates",
                !base.isEmpty() && MonitorNavigation.canAccess(user, request.getServerName(), base));
        try {
            final var rows = new ArrayList<java.util.Map<String, Object>>();
            for (final var traffic : destination.getTrafficList()) {
                final var row = new LinkedHashMap<String, Object>();
                row.put("date", traffic.getDate());
                row.put("bytes", traffic.getBytes());
                row.put("rate", traffic.getRate());
                row.put("files", traffic.getFiles());
                row.put("formattedBytes", traffic.getFormattedBytes());
                row.put("formattedRate", traffic.getFormattedRate());
                row.put("formattedDuration", traffic.getFormattedDuration());
                row.put("duration", traffic.getDuration());
                rows.add(row);
            }
            view.addObject("hasTraffic", !rows.isEmpty());
            view.addObject("trafficJson", JSON.writeValueAsString(rows).replace("<", "\\u003c").replace(">", "\\u003e")
                    .replace("&", "\\u0026"));
        } catch (final Exception e) {
            view.addObject("trafficError", QueryFailure.message(e, "Could not load destination traffic."));
        }
        return view;
    }
}
