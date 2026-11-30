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
package ecmwf.ecpds.master.plugin.http.spring.admin;

import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;

import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.controller.admin.StoragePoliciesService;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.spring.MonitorAuthorization;

/** Storage lifecycle policy administration. */
@Controller
public class StoragePoliciesController {
    private static final String PATH = "/admin/storagepolicies";
    private static final String TOKEN = StoragePoliciesController.class.getName() + ".csrf";
    private final StoragePoliciesService service;

    @Autowired
    public StoragePoliciesController() {
        this(new StoragePoliciesService());
    }

    StoragePoliciesController(final StoragePoliciesService service) {
        this.service = service;
    }

    @GetMapping(PATH)
    public String page(final HttpServletRequest request, final HttpServletResponse response, final Model model)
            throws ECMWFException {
        return handle(request, response, model, false);
    }

    @PostMapping(PATH)
    public String post(final HttpServletRequest request, final HttpServletResponse response, final Model model)
            throws ECMWFException {
        return handle(request, response, model, true);
    }

    private String handle(final HttpServletRequest request, final HttpServletResponse response, final Model model,
            final boolean post) throws ECMWFException {
        switch (MonitorAuthorization.check(request, response, PATH,
                (user, path) -> user.hasAccess(path) && user.hasAccess("/do/admin/"))) {
        case LOGIN:
            return "forward:/do/login";
        case LOGIN_NOAUTO:
            return "forward:/do/login?auto=false";
        case UNAUTHORIZED:
            return null;
        case ALLOWED:
            break;
        default:
            throw new IllegalStateException("Unknown authorization result");
        }
        response.setHeader("Cache-Control", "no-store");
        final var session = request.getSession();
        final String token;
        synchronized (session) {
            if (!(session.getAttribute(TOKEN) instanceof String))
                session.setAttribute(TOKEN, UUID.randomUUID().toString());
            token = (String) session.getAttribute(TOKEN);
        }
        model.addAttribute("title", "Storage Lifecycle Policies");
        service.process(new StoragePoliciesService.Request() {
            public String getParameter(final String name) {
                return request.getParameter(name);
            }

            public String[] getParameterValues(final String name) {
                return request.getParameterValues(name);
            }

            public Object getAttribute(final String name) {
                return request.getAttribute(name);
            }

            public void setAttribute(final String name, final Object value) {
                request.setAttribute(name, value);
            }

            public void removeAttribute(final String name) {
                request.removeAttribute(name);
            }
        }, (User) session.getAttribute(User.SESSION_KEY), token, post);
        return "admin/storagepolicies";
    }
}
