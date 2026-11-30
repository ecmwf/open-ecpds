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
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;

import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.home.transfer.HostHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.Host;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.spring.MonitorAuthorization;
import ecmwf.ecpds.master.plugin.http.spring.MonitorRedirectView;
import ecmwf.ecpds.master.transfer.HostOption;

/** Test upload to a transfer host. */
@Controller
public class UploadController {
    private static final String PATH = "/admin/upload";
    private static final String TOKEN = UploadController.class.getName() + ".csrf";
    private final Backend backend;

    interface Backend {
        Collection<Host> hosts() throws Exception;

        void transfer(User user, String host, byte[] text, String target, long position) throws Exception;
    }

    @Autowired
    public UploadController() {
        this(new Backend() {
            public Collection<Host> hosts() throws Exception {
                final var result = new ArrayList<Host>();
                for (final var host : HostHome.findAll())
                    if (HostOption.DISSEMINATION.equals(host.getType()))
                        result.add(host);
                return result;
            }

            public void transfer(final User user, final String host, final byte[] text, final String target,
                    final long position) throws Exception {
                HostHome.findByPrimaryKey(host).transfer(user, text, target, position);
            }
        });
    }

    UploadController(final Backend backend) {
        this.backend = backend;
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
        final var authorization = MonitorAuthorization.check(request, response, PATH);
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return denial(authorization);
        response.setHeader("Cache-Control", "no-store");
        final var session = request.getSession();
        final String token;
        synchronized (session) {
            if (!(session.getAttribute(TOKEN) instanceof String))
                session.setAttribute(TOKEN, UUID.randomUUID().toString());
            token = (String) session.getAttribute(TOKEN);
        }
        final var host = value(request, "host", "");
        final var target = value(request, "target", "");
        final var text = value(request, "text", "");
        final var position = value(request, "fromPos", "0");
        String error = null;
        if (post) {
            final var submitted = request.getParameter("csrf");
            if (submitted == null || submitted.length() > 128 || !MessageDigest
                    .isEqual(token.getBytes(StandardCharsets.UTF_8), submitted.getBytes(StandardCharsets.UTF_8))) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                return null;
            }
            try {
                if (host.isBlank() || target.isBlank() || target.endsWith("/"))
                    throw new IllegalArgumentException("Select a host and enter a target file name.");
                final var offset = Long.parseLong(position);
                if (offset < 0)
                    throw new IllegalArgumentException("From Position must be a non-negative number.");
                backend.transfer((User) session.getAttribute(User.SESSION_KEY), host, text.getBytes(), target, offset);
                return new ModelAndView(new MonitorRedirectView("/do/admin/upload", true));
            } catch (final Exception e) {
                error = e.getMessage() != null ? e.getMessage() : "Upload failed.";
            }
        }
        final var view = new ModelAndView("admin/upload");
        view.addObject("title", "Upload Files");
        view.addObject("uploadCsrf", token);
        view.addObject("uploadActionForm", Map.of("host", host, "target", target, "text", text, "fromPos", position));
        if (error != null)
            view.addObject("uploadError", error);
        try {
            view.addObject("hosts", backend.hosts());
        } catch (final Exception e) {
            view.addObject("hosts", List.of());
            view.addObject("uploadError", error != null ? error : "Unable to load hosts: " + e.getMessage());
        }
        return view;
    }

    private static String value(final HttpServletRequest request, final String name, final String fallback) {
        final var value = request.getParameter(name);
        return value != null ? value : fallback;
    }

    private static ModelAndView denial(final MonitorAuthorization.Result authorization) {
        return switch (authorization) {
        case LOGIN -> new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
        case UNAUTHORIZED, ALLOWED -> null;
        };
    }
}
