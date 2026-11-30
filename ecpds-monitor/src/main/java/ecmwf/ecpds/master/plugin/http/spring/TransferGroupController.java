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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.servlet.ModelAndView;

import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.home.datafile.TransferGroupHome;
import ecmwf.ecpds.master.plugin.http.model.datafile.TransferGroup;

@Controller
public class TransferGroupController {
    interface Backend {
        Collection<TransferGroup> all() throws ECMWFException;

        TransferGroup find(String id) throws ECMWFException;
    }

    private final Backend backend;

    @Autowired
    public TransferGroupController() {
        this(new Backend() {
            public Collection<TransferGroup> all() throws ECMWFException {
                return TransferGroupHome.findAll();
            }

            public TransferGroup find(final String id) throws ECMWFException {
                return TransferGroupHome.findByPrimaryKey(id);
            }
        });
    }

    TransferGroupController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping("/datafile/transfergroup")
    public ModelAndView list(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return switch (authorization) {
            case LOGIN -> new ModelAndView("forward:/do/login");
            case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
            case UNAUTHORIZED, ALLOWED -> null;
            };
        response.setHeader("Cache-Control", "no-store");
        if (checkId(request, response))
            return null;
        final var view = new ModelAndView("datafile/transfergroup-list");
        view.addObject("title", "Transfer Groups");
        view.addObject("transfergroups", backend.all());
        return view;
    }

    @GetMapping("/datafile/transfergroup/{id}")
    public ModelAndView detail(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return switch (authorization) {
            case LOGIN -> new ModelAndView("forward:/do/login");
            case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
            case UNAUTHORIZED, ALLOWED -> null;
            };
        response.setHeader("Cache-Control", "no-store");
        if (checkId(request, response))
            return null;
        final var group = backend.find(id);
        final var view = new ModelAndView("datafile/transfergroup-detail");
        view.addObject("title", "Show Transfer Group");
        view.addObject("transfergroup", group);
        return view;
    }

    private boolean checkId(final HttpServletRequest request, final HttpServletResponse response) {
        if ("checkId".equals(request.getParameter("json"))) {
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
        return false;
    }
}
