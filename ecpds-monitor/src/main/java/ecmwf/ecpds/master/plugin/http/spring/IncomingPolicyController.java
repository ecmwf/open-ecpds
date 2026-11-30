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
import java.util.Locale;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.servlet.ModelAndView;

import com.fasterxml.jackson.databind.ObjectMapper;

import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.home.transfer.IncomingPolicyHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.IncomingPolicy;
import ecmwf.ecpds.master.plugin.http.model.users.User;

@Controller
public class IncomingPolicyController {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final Backend backend;

    interface Backend {
        Collection<IncomingPolicy> all() throws ECMWFException;

        IncomingPolicy find(String id) throws ECMWFException;
    }

    @Autowired
    public IncomingPolicyController() {
        this(new Backend() {
            public Collection<IncomingPolicy> all() throws ECMWFException {
                return IncomingPolicyHome.findAll();
            }

            public IncomingPolicy find(final String id) throws ECMWFException {
                return IncomingPolicyHome.findByPrimaryKey(id);
            }
        });
    }

    IncomingPolicyController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping("/user/policy")
    public ModelAndView list(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        final var policies = backend.all();
        if ("checkId".equals(request.getParameter("json"))) {
            final var id = request.getParameter("id");
            try {
                response.setContentType("application/json; charset=UTF-8");
                JSON.writeValue(response.getWriter(), Map.of("exists", id != null && !id.isBlank()
                        && policies.stream().anyMatch(policy -> id.equals(policy.getId()))));
            } catch (final java.io.IOException e) {
                response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            }
            return null;
        }
        final var search = request.getParameter("search");
        final var view = new ModelAndView("user/policy-list");
        view.addObject("title", "Data Policies");
        view.addObject("policies", search == null || search.isBlank() ? policies : policies.stream().filter(
                policy -> policy.getId().toLowerCase(Locale.ROOT).contains(search.trim().toLowerCase(Locale.ROOT)))
                .toList());
        return view;
    }

    @GetMapping("/user/policy/{id}")
    public ModelAndView detail(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        final var view = new ModelAndView("user/policy-detail");
        view.addObject("title", "Data Policy");
        view.addObject("policy", backend.find(id));
        final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
        view.addObject("canCreatePolicy",
                user.hasAccess(request.getContextPath() + "/do/user/policy/edit/insert_form"));
        return view;
    }

    private static ModelAndView denial(final MonitorAuthorization.Result result) {
        return switch (result) {
        case LOGIN -> new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
        case UNAUTHORIZED, ALLOWED -> null;
        };
    }
}
