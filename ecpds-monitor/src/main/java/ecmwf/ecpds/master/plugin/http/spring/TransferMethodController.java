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
import java.util.HashMap;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.servlet.ModelAndView;

import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.home.transfer.TransferMethodHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.TransferMethod;

@Controller
public class TransferMethodController {
    private final Backend backend;

    interface Backend {
        Collection<TransferMethod> all() throws ECMWFException;

        TransferMethod find(String id) throws ECMWFException;
    }

    @Autowired
    public TransferMethodController() {
        this(new Backend() {
            public Collection<TransferMethod> all() throws ECMWFException {
                return TransferMethodHome.findAll();
            }

            public TransferMethod find(final String id) throws ECMWFException {
                return TransferMethodHome.findByPrimaryKey(id);
            }
        });
    }

    TransferMethodController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping("/transfer/method")
    public ModelAndView list(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return denial(authorization);
        response.setHeader("Cache-Control", "no-store");
        if (checkId(request, response))
            return null;
        final var methods = backend.all();
        final var guides = new HashMap<String, String>();
        for (final var method : methods) {
            final var guide = guide(request, method.getModuleGuide());
            if (guide != null)
                guides.put(method.getId(), guide);
        }
        final var view = new ModelAndView("transfer/method-list");
        view.addObject("title", "Transfer Methods");
        view.addObject("methods", methods);
        view.addObject("methodGuides", guides);
        return view;
    }

    @GetMapping("/transfer/method/{id}")
    public ModelAndView detail(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return denial(authorization);
        response.setHeader("Cache-Control", "no-store");
        if (checkId(request, response))
            return null;
        final var method = backend.find(id);
        final var view = new ModelAndView("transfer/method-detail");
        view.addObject("title", "Show Transfer Method " + method.getName());
        view.addObject("method", method);
        final var guide = guide(request, method.getModuleGuide());
        if (guide != null)
            view.addObject("moduleGuide", guide);
        return view;
    }

    static String guide(final HttpServletRequest request, final String guide) {
        if (guide == null || !guide.matches("/WEB-INF/jsp/pds/transfer/module/guide/[A-Za-z0-9_-]+\\.jsp"))
            return null;
        try {
            return request.getServletContext().getResource(guide) != null ? guide : null;
        } catch (final Exception e) {
            return null;
        }
    }

    private boolean checkId(final HttpServletRequest request, final HttpServletResponse response) {
        if (!"checkId".equals(request.getParameter("json")))
            return false;
        boolean exists = false;
        final var id = request.getParameter("id");
        if (id != null && !id.isBlank())
            try {
                backend.find(id);
                exists = true;
            } catch (final Exception ignored) {
            }
        try {
            response.setContentType("application/json; charset=UTF-8");
            response.getWriter().write("{\"exists\":" + exists + "}");
        } catch (final java.io.IOException e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
        return true;
    }

    private static ModelAndView denial(final MonitorAuthorization.Result authorization) {
        return switch (authorization) {
        case LOGIN -> new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
        case UNAUTHORIZED, ALLOWED -> null;
        };
    }
}
