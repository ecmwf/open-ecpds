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
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.servlet.ModelAndView;

import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.dao.transfer.ChangeLogBean;
import ecmwf.ecpds.master.plugin.http.home.transfer.DestinationHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.Destination;

@Controller
public class DestinationChangeLogController {
    interface Backend {
        Destination find(String id) throws ECMWFException;
    }

    private final Backend backend;

    @Autowired
    public DestinationChangeLogController() {
        this(DestinationHome::findByPrimaryKey);
    }

    DestinationChangeLogController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping(value = "/transfer/destination/{id}", params = { "mode=changelog", "!json" })
    public ModelAndView changelog(@PathVariable("id") final String id, final HttpServletRequest request,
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
        final var changes = new ArrayList<java.util.Map<String, Object>>();
        for (final var change : destination.getChangeLogList()) {
            final var row = new LinkedHashMap<String, Object>();
            row.put("id", change.getChangeLogId());
            row.put("date", change.getDate());
            row.put("user", change.getWebUserId());
            row.put("previous", HostChangeLogController.clean(change.getDifferences()));
            row.put("current", HostChangeLogController.clean(change.getDifferencesFromCurrent()));
            if (change instanceof final ChangeLogBean bean) {
                row.put("hostEvent", bean.isHostEvent());
                row.put("type", bean.getChangeType());
                row.put("hostIdentity", bean.getHostIdentity());
            } else {
                row.put("hostEvent", false);
                row.put("type", "Destination settings");
                row.put("hostIdentity", "");
            }
            changes.add(row);
        }
        final var view = new ModelAndView("transfer/destination-changelog");
        view.addObject("title", "Destination " + destination.getName());
        view.addObject("destination", destination);
        view.addObject("changes", changes);
        return view;
    }
}
