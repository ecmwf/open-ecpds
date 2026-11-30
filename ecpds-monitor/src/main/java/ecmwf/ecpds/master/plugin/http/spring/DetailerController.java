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
import java.util.Collection;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.ModelAndView;

import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.controller.ECMWFActionFormException;
import ecmwf.ecpds.master.plugin.http.home.users.ResourceHome;
import ecmwf.ecpds.master.plugin.http.home.users.UserHome;
import ecmwf.ecpds.master.plugin.http.model.users.Resource;
import ecmwf.ecpds.master.plugin.http.model.users.User;

@Controller
public class DetailerController {
    private static final String PATH = "/user/detailer";
    private final Backend backend;

    interface Backend {
        Resource resource(String path) throws ECMWFException;

        Collection<User> users() throws ECMWFException;
    }

    @Autowired
    public DetailerController() {
        this(new Backend() {
            public Resource resource(final String path) throws ECMWFException {
                return ResourceHome.findByURI(path);
            }

            @SuppressWarnings("unchecked")
            public Collection<User> users() throws ECMWFException {
                return UserHome.findAll();
            }
        });
    }

    DetailerController(final Backend backend) {
        this.backend = backend;
    }

    @RequestMapping(PATH)
    public ModelAndView page(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        switch (MonitorAuthorization.check(request, response, PATH)) {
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
        var url = request.getParameter("page");
        if (url == null) {
            url = request.getHeader("referer");
        }
        if (url == null) {
            throw new ECMWFActionFormException(
                    "Expected URL information in 'page' parameter or 'referer' header: (Headers:"
                            + request.getHeaderNames() + ")");
        }
        if (url.startsWith("http://")) {
            url = url.substring(url.indexOf('/', 8));
        } else if (url.startsWith("https://")) {
            url = url.substring(url.indexOf('/', 9));
        }
        final var context = request.getContextPath();
        if (!context.isEmpty() && (url.equals(context) || url.startsWith(context + "/"))) {
            url = url.substring(context.length());
        }
        final var resource = backend.resource(url);
        final var categories = resource.getCategories();
        final var users = new ArrayList<User>();
        for (final var user : backend.users()) {
            if (user.hasAccess(resource)) {
                users.add(user);
            }
        }
        final var view = new ModelAndView("user/detailer");
        view.addObject("title", "Access Detailer");
        view.addObject("resource", resource);
        view.addObject("categories", categories);
        view.addObject("users", users);
        view.addObject("user", request.getSession().getAttribute(User.SESSION_KEY));
        final var ref = request.getParameter("ref");
        if (ref != null && ref.startsWith("/") && !ref.startsWith("//") && !ref.contains("\\")
                && ref.chars().noneMatch(Character::isISOControl)) {
            view.addObject("detailerBackPath", ref);
        }
        return view;
    }
}
