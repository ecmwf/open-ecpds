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

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;

import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.controller.admin.NetworkWeatherService;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.spring.MonitorAuthorization;

@Controller
public class NetworkWeatherController {
    private static final String PATH = "/admin/networkweather";
    private static final String TOKEN = NetworkWeatherController.class.getName() + ".csrf";
    private final NetworkWeatherService service;

    @Autowired
    public NetworkWeatherController() {
        this(new NetworkWeatherService());
    }

    NetworkWeatherController(final NetworkWeatherService service) {
        this.service = service;
    }

    @GetMapping(PATH)
    public ModelAndView page(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        return handle(request, response, false);
    }

    @PostMapping(PATH)
    public ModelAndView post(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        return handle(request, response, true);
    }

    private ModelAndView handle(final HttpServletRequest request, final HttpServletResponse response,
            final boolean post) throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, PATH,
                (user, path) -> user.hasAccess(path) && user.hasAccess("/do/admin/"));
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return switch (authorization) {
            case LOGIN -> new ModelAndView("forward:/do/login");
            case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
            case UNAUTHORIZED, ALLOWED -> null;
            };
        response.setHeader("Cache-Control", "no-store");
        final var session = request.getSession();
        final String token;
        synchronized (session) {
            if (!(session.getAttribute(TOKEN) instanceof String))
                session.setAttribute(TOKEN, UUID.randomUUID().toString());
            token = (String) session.getAttribute(TOKEN);
        }
        final var submitted = request.getParameter("csrf");
        if (post && (submitted == null || submitted.length() > 128 || !MessageDigest
                .isEqual(token.getBytes(StandardCharsets.UTF_8), submitted.getBytes(StandardCharsets.UTF_8)))) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        final var handled = service.process(new NetworkWeatherService.Request() {
            public String getParameter(final String name) {
                return request.getParameter(name);
            }

            public String getMethod() {
                return post ? "POST" : "GET";
            }

            public Object getAttribute(final String name) {
                return request.getAttribute(name);
            }

            public void setAttribute(final String name, final Object value) {
                request.setAttribute(name, value);
            }
        }, new NetworkWeatherService.Response() {
            public void setStatus(final int status) {
                response.setStatus(status);
            }

            public void setContentType(final String type) {
                response.setContentType(type);
            }

            public java.io.PrintWriter getWriter() throws java.io.IOException {
                return response.getWriter();
            }
        }, (User) session.getAttribute(User.SESSION_KEY), token);
        if (handled)
            return null;
        final var view = new ModelAndView("admin/networkweather");
        view.addObject("title", "Network Weather");
        return view;
    }
}
