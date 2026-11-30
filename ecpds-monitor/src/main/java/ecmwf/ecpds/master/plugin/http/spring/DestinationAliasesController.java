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
public class DestinationAliasesController {
    interface Backend {
        Destination find(String id) throws ECMWFException;
    }

    private final MessageSource messages;
    private final Backend backend;

    @Autowired
    public DestinationAliasesController(final MessageSource messages) {
        this(messages, DestinationHome::findByPrimaryKey);
    }

    DestinationAliasesController(final MessageSource messages, final Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    @GetMapping(value = "/transfer/destination/{id}", params = { "mode=aliasesfrom", "!json" })
    public ModelAndView from(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        return aliases(id, request, response, true);
    }

    @GetMapping(value = "/transfer/destination/{id}", params = { "mode=aliasesto", "!json" })
    public ModelAndView to(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        return aliases(id, request, response, false);
    }

    private ModelAndView aliases(final String id, final HttpServletRequest request, final HttpServletResponse response,
            final boolean from) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return switch (auth) {
            case LOGIN -> new ModelAndView("forward:/do/login");
            case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
            case UNAUTHORIZED, ALLOWED -> null;
            };
        response.setHeader("Cache-Control", "no-store");
        final var destination = backend.find(id);
        final var base = messages.getMessage("destination.basepath", null, "", request.getLocale());
        final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
        final var rows = new ArrayList<java.util.Map<String, Object>>();
        for (final var alias : from ? destination.getAliasedFrom() : destination.getAliases()) {
            final var row = new LinkedHashMap<String, Object>();
            row.put("destination", alias);
            row.put("accessible", !base.isEmpty()
                    && MonitorNavigation.canAccess(user, request.getServerName(), base + "/" + alias.getName()));
            rows.add(row);
        }
        final var view = new ModelAndView("transfer/destination-aliases");
        view.addObject("title", "Destination " + destination.getName());
        view.addObject("destination", destination);
        view.addObject("aliases", rows);
        view.addObject("aliasesFrom", from);
        return view;
    }
}
