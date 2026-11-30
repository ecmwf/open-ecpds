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

import java.util.Collection;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.servlet.ModelAndView;

import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.home.datafile.TransferServerHome;
import ecmwf.ecpds.master.plugin.http.model.datafile.TransferServer;

@Controller
public class MoverController {
    interface Backend {
        Collection<TransferServer> all() throws ECMWFException;

        TransferServer find(String id) throws ECMWFException;

        Map<String, Object> physicalLocation(String id) throws Exception;
    }

    private final Backend backend;

    @Autowired
    public MoverController() {
        this(new Backend() {
            public Collection<TransferServer> all() throws ECMWFException {
                return TransferServerHome.findAll();
            }

            public TransferServer find(final String id) throws ECMWFException {
                return TransferServerHome.findByPrimaryKey(id);
            }

            public Map<String, Object> physicalLocation(final String id) throws Exception {
                return MasterManager.getMI().getSystemPhysicalLocation("mover." + id);
            }
        });
    }

    MoverController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping("/datafile/transferserver")
    public ModelAndView list(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        if (checkId(request, response))
            return null;
        final var view = new ModelAndView("datafile/mover-list");
        view.addObject("title", "Data Movers");
        view.addObject("transferservers", backend.all());
        return view;
    }

    @GetMapping("/datafile/transferserver/{id}")
    public ModelAndView detail(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        if (checkId(request, response))
            return null;
        final var server = backend.find(id);
        final var view = new ModelAndView("datafile/mover-detail");
        view.addObject("title", "Data Mover " + server.getName());
        view.addObject("transferserver", server);
        try {
            view.addObject("physicalLocation", backend.physicalLocation(server.getName()));
        } catch (final Exception ignored) {
        }
        return view;
    }

    private boolean checkId(final HttpServletRequest request, final HttpServletResponse response) {
        if (!"checkId".equals(request.getParameter("json")))
            return false;
        var exists = false;
        final var id = request.getParameter("id");
        if (id != null && !id.isBlank())
            try {
                backend.find(id);
                exists = true;
            } catch (final Exception ignored) {
            }
        try {
            response.setContentType("application/json; charset=UTF-8");
            final var writer = response.getWriter();
            writer.write("{\"exists\":" + exists + "}");
            writer.flush();
        } catch (final java.io.IOException e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
        return true;
    }

    private static ModelAndView denial(final MonitorAuthorization.Result auth) {
        return switch (auth) {
        case LOGIN -> new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
        case UNAUTHORIZED, ALLOWED -> null;
        };
    }
}
