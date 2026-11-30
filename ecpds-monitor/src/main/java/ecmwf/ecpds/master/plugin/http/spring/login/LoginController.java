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

package ecmwf.ecpds.master.plugin.http.spring.login;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.ModelAndView;

import ecmwf.common.technical.Cnf;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.model.users.UserException;
import ecmwf.ecpds.master.plugin.http.services.users.MonitorAccess;
import ecmwf.ecpds.master.plugin.http.services.users.MonitorAuthentication;
import ecmwf.ecpds.master.plugin.http.spring.MonitorMessages;
import ecmwf.ecpds.master.plugin.http.spring.MonitorRedirectView;
import ecmwf.ecpds.master.plugin.http.spring.monitoring.MonitorSocketSessions;

/**
 * Login and logout for the Jakarta Monitor.
 */
@Controller
public final class LoginController {
    private static final Logger LOG = LogManager.getLogger(LoginController.class);
    private final InteractiveLoginController interactive;
    private final Authenticator authenticator;

    @Autowired
    public LoginController(final InteractiveLoginController interactive) {
        this(interactive, request -> MonitorAuthentication.authenticate(request::getParameter, request::getAttribute,
                request::getRemoteHost, () -> request.getHeader("User-Agent")));
    }

    LoginController(final InteractiveLoginController interactive, final Authenticator authenticator) {
        this.interactive = interactive;
        this.authenticator = authenticator;
    }

    @FunctionalInterface
    interface Authenticator {
        User authenticate(HttpServletRequest request) throws UserException;
    }

    @RequestMapping("/login")
    public ModelAndView login(final HttpServletRequest request, final HttpServletResponse response) {
        attributes(request, response);
        try {
            if ("false".equals(request.getParameter("auto"))) {
                return loginView(request);
            }
            final var user = authenticator.authenticate(request);
            interactive.clear(request);
            MonitorSocketSessions.setUser(request.getSession(), user);
            LOG.debug("Login success for user '{}'", user.getUid());
            final var after = request.getSession().getAttribute(MonitorAccess.RETURN_AFTER_LOGIN_KEY);
            return after != null ? new ModelAndView(new MonitorRedirectView(after.toString(), false))
                    : new ModelAndView(new MonitorRedirectView("/do/start", true));
        } catch (final UserException e) {
            if (request.getParameter(MonitorAuthentication.USER_PARAMETER) != null
                    || request.getParameter(MonitorAuthentication.PASS_PARAMETER) != null
                    || request.getAttribute(MonitorAuthentication.USER_REQUEST_KEY) != null) {
                final var showPassword = Boolean.TRUE.equals(request.getAttribute("showPassword"));
                final var showOtp = Boolean.TRUE.equals(request.getAttribute("showOtp"));
                final var errorKey = showPassword && !showOtp ? "errors.loginFailedPasswordOnly"
                        : !showPassword && showOtp ? "errors.loginFailedOtpOnly" : "errors.loginFailed";
                request.getSession().setAttribute(MonitorMessages.ERRORS, MonitorMessages.error(errorKey, ""));
                return new ModelAndView(new MonitorRedirectView("/do/login", true));
            }
            return loginView(request);
        }
    }

    @RequestMapping("/logout")
    public ModelAndView logout(final HttpServletRequest request, final HttpServletResponse response) {
        setDisplayAttributes(request);
        interactive.clear(request);
        interactive.attributes(request, response);
        MonitorSocketSessions.setUser(request.getSession(), null);
        request.getSession().setAttribute(MonitorAccess.RETURN_AFTER_LOGIN_KEY, null);
        request.getSession().setAttribute(MonitorMessages.ERRORS, null);
        return loginView(request);
    }

    private void attributes(final HttpServletRequest request, final HttpServletResponse response) {
        setDisplayAttributes(request);
        interactive.attributes(request, response);
    }

    private static ModelAndView loginView(final HttpServletRequest request) {
        final var session = request.getSession(false);
        if (session != null) {
            final var errors = session.getAttribute(MonitorMessages.ERRORS);
            if (errors != null) {
                request.setAttribute(MonitorMessages.ERRORS, errors);
                session.removeAttribute(MonitorMessages.ERRORS);
            }
        }
        return new ModelAndView("login");
    }

    private static void setDisplayAttributes(final HttpServletRequest request) {
        request.setAttribute("title", System.getProperty("monitor.title"));
        request.setAttribute("loginAnimatedBackground", Cnf.at("MonitorPlugin", "loginAnimatedBackground", true));
        final var mode = MonitorAuthentication.authMode(Cnf.at("MonitorPlugin", "authMode", "password,otp"));
        request.setAttribute("showPassword", mode.showPassword());
        request.setAttribute("showOtp", mode.showOtp());
    }
}
