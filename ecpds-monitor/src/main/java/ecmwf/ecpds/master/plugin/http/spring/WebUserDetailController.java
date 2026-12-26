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

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;

import ecmwf.ecpds.api.PersonalTokens;
import ecmwf.ecpds.extension.InteractiveLogins;
import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.dao.Util;
import ecmwf.ecpds.master.plugin.http.home.users.UserHome;
import ecmwf.ecpds.master.plugin.http.model.users.User;

@Controller
public class WebUserDetailController {
    @FunctionalInterface
    interface Backend {
        User find(String id) throws ECMWFException;
    }

    /** What an administrator may do with the access tokens of a web user (the Master checks the permission too). */
    interface TokenBackend {
        PersonalTokens.UserView view(User actor, String owner) throws Exception;

        int revoke(User actor, String owner, String tokenId) throws Exception;
    }

    private static final String CSRF = WebUserDetailController.class.getName() + ".csrf";
    private static final String FLASH = WebUserDetailController.class.getName() + ".flash";
    private final Backend backend;
    private final TokenBackend tokens;

    @Autowired
    public WebUserDetailController() {
        this(UserHome::findByPrimaryKey, new TokenBackend() {
            public PersonalTokens.UserView view(final User actor, final String owner) throws Exception {
                return MasterManager.getMI().getUserPersonalTokens(Util.getECpdsSessionFromObject(actor), owner);
            }

            public int revoke(final User actor, final String owner, final String tokenId) throws Exception {
                return MasterManager.getMI().revokeUserPersonalTokens(Util.getECpdsSessionFromObject(actor), owner,
                        tokenId);
            }
        });
    }

    WebUserDetailController(final Backend backend) {
        this(backend, null);
    }

    WebUserDetailController(final Backend backend, final TokenBackend tokens) {
        this.backend = backend;
        this.tokens = tokens;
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
        addTokens(request, view, actor, id);
        return view;
    }

    /** Adds the access tokens of the user (metadata only, never a secret) when the viewer may see them. */
    private void addTokens(final HttpServletRequest request, final ModelAndView view, final User actor,
            final String id) {
        final var base = request.getContextPath() + "/do/user/user/apitokens/" + id;
        boolean canView;
        boolean canRevoke;
        try {
            canView = tokens != null && actor.hasAccess(base);
            canRevoke = canView && actor.hasAccess(base + "/revoke");
        } catch (final Exception e) {
            canView = false;
            canRevoke = false;
        }
        view.addObject("canViewTokens", canView);
        if (!canView)
            return;
        view.addObject("canRevokeTokens", canRevoke);
        final var session = request.getSession();
        synchronized (session) {
            if (!(session.getAttribute(CSRF) instanceof String))
                session.setAttribute(CSRF, InteractiveLogins.random());
            view.addObject("tokenCsrf", session.getAttribute(CSRF));
            if (session.getAttribute(FLASH) instanceof String flash) {
                view.addObject("tokenNotice", flash);
                session.removeAttribute(FLASH);
            }
        }
        try {
            final var data = tokens.view(actor, id);
            final var now = java.time.Instant.now();
            final List<Map<String, Object>> rows = new ArrayList<>();
            var active = 0;
            for (final var token : data.tokens()) {
                final var row = new LinkedHashMap<String, Object>();
                final var state = token.revoked() ? "Revoked" : token.expiresAt().isBefore(now) ? "Expired" : "Active";
                if ("Active".equals(state))
                    active++;
                row.put("id", token.id());
                row.put("name", token.name());
                row.put("created", token.createdAt().toString());
                row.put("expires", token.expiresAt().toString());
                row.put("lastUsed", token.lastUsedAt() == null ? "never" : token.lastUsedAt().toString());
                row.put("status", state);
                rows.add(row);
            }
            view.addObject("tokenRows", rows);
            view.addObject("tokenActive", active);
            final var policy = data.policy();
            view.addObject("tokenEnabled", policy.enabled());
            view.addObject("tokenMaxConcurrent", policy.maxConcurrent());
            view.addObject("tokenMaxActive", policy.maxActive());
            view.addObject("tokenMaxDays", policy.maxDays());
            final var activity = data.activity();
            view.addObject("tokenCalls", activity.calls());
            view.addObject("tokenErrors", activity.errors());
            view.addObject("tokenLimited", activity.rateLimited());
        } catch (final Exception e) {
            view.addObject("tokenError", "The access tokens of this user are not available at the moment.");
        }
    }

    @PostMapping("/user/user/apitokens/{id}/revoke")
    public ModelAndView revoke(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return switch (auth) {
            case LOGIN -> new ModelAndView("forward:/do/login");
            case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
            case UNAUTHORIZED, ALLOWED -> null;
            };
        final var session = request.getSession(false);
        final var csrf = request.getParameterValues("csrf");
        final var token = request.getParameterValues("token");
        if (session == null || tokens == null || csrf == null || csrf.length != 1 || token == null
                || token.length != 1 || request.getParameterMap().size() != 2
                || !(session.getAttribute(CSRF) instanceof String expected)
                || !MessageDigest.isEqual(csrf[0].getBytes(StandardCharsets.UTF_8),
                        expected.getBytes(StandardCharsets.UTF_8))) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        // An empty token revokes all the active tokens of the user.
        String notice;
        try {
            final var count = tokens.revoke((User) session.getAttribute(User.SESSION_KEY), id, token[0]);
            notice = count == 0 ? "No token was revoked." : count == 1 ? "1 token revoked." : count + " tokens revoked.";
        } catch (final Exception e) {
            notice = "The tokens could not be revoked.";
        }
        synchronized (session) {
            session.setAttribute(FLASH, notice);
        }
        response.setStatus(HttpServletResponse.SC_SEE_OTHER);
        response.setHeader("Location", request.getContextPath() + "/do/user/user/" + java.net.URLEncoder.encode(id, StandardCharsets.UTF_8).replace("+", "%20"));
        return null;
    }
}
