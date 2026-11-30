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
import org.springframework.web.bind.annotation.RequestMapping;

import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.services.users.LoginPageContentService;
import ecmwf.ecpds.master.plugin.http.spring.MonitorAuthorization;

/** Administration of public login page content. */
@Controller
public class LoginPageContentController {
    private static final String PATH = "/admin/logincontent";
    private static final String TOKEN = LoginPageContentController.class.getName() + ".csrf";
    private final LoginPageContentService.Database database;

    @Autowired
    public LoginPageContentController() {
        this(MasterManager::getDB);
    }

    LoginPageContentController(final LoginPageContentService.Database database) {
        this.database = database;
    }

    @RequestMapping(PATH)
    public String handle(final HttpServletRequest request, final HttpServletResponse response, final Model model)
            throws ECMWFException {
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
        final String token;
        synchronized (request.getSession()) {
            if (!(request.getSession().getAttribute(TOKEN) instanceof String)) {
                request.getSession().setAttribute(TOKEN, UUID.randomUUID().toString());
            }
            token = (String) request.getSession().getAttribute(TOKEN);
        }
        model.addAttribute("title", "Login Page Content");
        model.addAttribute("loginContentCsrf", token);
        final var result = LoginPageContentService.process(database, "POST".equalsIgnoreCase(request.getMethod()),
                token, request::getParameter, request::getParameterValues);
        if (result.preview() != null) {
            try {
                response.setContentType("text/html;charset=UTF-8");
                response.getWriter().write(LoginPageContentService.previewPage(result.preview()));
                return null;
            } catch (final Exception e) {
                model.addAttribute("loginContentError", e.getMessage());
            }
        }
        if (result.error() != null) {
            model.addAttribute("loginContentError", result.error());
        }
        if (result.success() != null) {
            model.addAttribute("loginContentSuccess", result.success());
        }
        model.addAttribute("loginContent", result.config());
        model.addAttribute("loginContentMessages", result.config().messages());
        return "admin/logincontent";
    }
}
