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

import java.util.function.Supplier;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.ModelAndView;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.services.monitoring.SystemTopologyService;
import ecmwf.ecpds.master.plugin.http.spring.MonitorAuthorization;
import ecmwf.ecpds.master.plugin.http.spring.MonitorPageData;

/** System topology page and authenticated snapshot. */
@Controller
public class SystemTopologyController {
    private static final String PAGE = "/monitoring/topology";
    private static final String DATA = PAGE + "/data";
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private final Supplier<ObjectNode> snapshot;

    @Autowired
    public SystemTopologyController() {
        this(SystemTopologyService::snapshot);
    }

    SystemTopologyController(final Supplier<ObjectNode> snapshot) {
        this.snapshot = snapshot;
    }

    @RequestMapping(PAGE)
    public ModelAndView page(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        return handle(request, response, PAGE, false);
    }

    @RequestMapping(DATA)
    public ModelAndView data(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        return handle(request, response, DATA, true);
    }

    private ModelAndView handle(final HttpServletRequest request, final HttpServletResponse response, final String path,
            final boolean data) throws ECMWFException {
        switch (MonitorAuthorization.check(request, response, path)) {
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
        if (!data) {
            final var view = new ModelAndView("monitoring/topology");
            view.addObject("title", "System Topology");
            final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
            if ((user.hasAccess("/do/monitoring") || user.hasAccess("/do/monitoring/"))
                    && user.hasAccess("/do/transfer/history/")) {
                final var model = new ExtendedModelMap();
                MonitorPageData.journal(model, user);
                view.addAllObjects(model);
            }
            return view;
        }
        final var root = snapshot.get();
        try {
            response.setContentType("application/json; charset=UTF-8");
            response.setCharacterEncoding("UTF-8");
            MAPPER.writeValue(response.getWriter(), root);
        } catch (final Exception e) {
            // The response may already be committed.
        }
        return null;
    }

}
