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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.servlet.ModelAndView;

import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.home.users.UserHome;
import ecmwf.ecpds.master.plugin.http.model.users.User;

@Controller
public class WebUserDetailController {
    @FunctionalInterface
    interface Backend {
        User find(String id) throws ECMWFException;
    }

    private final Backend backend;

    @Autowired
    public WebUserDetailController() {
        this(UserHome::findByPrimaryKey);
    }

    WebUserDetailController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping("/user/user/{id}")
    public ModelAndView detail(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return switch (auth) {
            case LOGIN -> new ModelAndView("forward:/do/login");
            case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
            case UNAUTHORIZED, ALLOWED -> null;
            };
        response.setHeader("Cache-Control", "no-store");
        final var view = new ModelAndView("user/web-user-detail");
        view.addObject("title", "Web User");
        view.addObject("user", backend.find(id));
        final var actor = (User) request.getSession().getAttribute(User.SESSION_KEY);
        view.addObject("canCreateWebUser",
                actor.hasAccess(request.getContextPath() + "/do/user/user/edit/insert_form"));
        view.addObject("canViewUserEvents", actor.hasAccess(request.getContextPath() + "/do/user/event/" + id));
        return view;
    }
}
