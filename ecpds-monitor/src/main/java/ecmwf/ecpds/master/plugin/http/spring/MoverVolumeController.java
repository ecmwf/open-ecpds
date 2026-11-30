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

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;

import com.fasterxml.jackson.databind.ObjectMapper;

import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.dao.Util;
import ecmwf.ecpds.master.plugin.http.model.users.User;

@Controller
public class MoverVolumeController {
    private static final String PATH = "/datafile/movervolume";
    private static final String TOKEN = MoverVolumeController.class.getName() + ".csrf";
    private static final ObjectMapper JSON = new ObjectMapper();
    private final Backend backend;

    @FunctionalInterface
    interface Backend {
        void set(User user, String mover, int volume, boolean disabled) throws Exception;
    }

    @Autowired
    public MoverVolumeController() {
        this((user, mover, volume, disabled) -> MasterManager.getMI()
                .setStorageVolumeDisabled(Util.getECpdsSessionFromObject(user), mover, volume, disabled));
    }

    MoverVolumeController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping(PATH)
    public ModelAndView token(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var result = authorize(request, response);
        if (result != MonitorAuthorization.Result.ALLOWED)
            return denial(result);
        response.setHeader("Cache-Control", "no-store");
        final var session = request.getSession();
        final String token;
        synchronized (session) {
            if (!(session.getAttribute(TOKEN) instanceof String))
                session.setAttribute(TOKEN, UUID.randomUUID().toString());
            token = (String) session.getAttribute(TOKEN);
        }
        write(response, Map.of("csrf", token));
        return null;
    }

    @PostMapping(PATH)
    public ModelAndView change(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var result = authorize(request, response);
        if (result != MonitorAuthorization.Result.ALLOWED)
            return denial(result);
        response.setHeader("Cache-Control", "no-store");
        final var expected = request.getSession().getAttribute(TOKEN);
        final var supplied = request.getParameter("csrf");
        if (!(expected instanceof String) || supplied == null || supplied.length() > 128
                || !MessageDigest.isEqual(((String) expected).getBytes(StandardCharsets.UTF_8),
                        supplied.getBytes(StandardCharsets.UTF_8))) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            write(response, Map.of("error", "Invalid or expired request token"));
            return null;
        }
        try {
            final var disabled = switch (request.getParameter("disabled")) {
            case "true" -> true;
            case "false" -> false;
            default -> throw new IllegalArgumentException("Invalid disabled state");
            };
            backend.set((User) request.getSession().getAttribute(User.SESSION_KEY), request.getParameter("mover"),
                    Integer.parseInt(request.getParameter("volume")), disabled);
            write(response, Map.of("ok", true));
        } catch (final Exception e) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            write(response, Map.of("error", e.getMessage() == null ? "Operation failed" : e.getMessage()));
        }
        return null;
    }

    private static MonitorAuthorization.Result authorize(final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        return MonitorAuthorization.check(request, response, PATH,
                (user, path) -> user.hasAccess(path) && user.hasAccess("/do/admin/"));
    }

    private static ModelAndView denial(final MonitorAuthorization.Result result) {
        return switch (result) {
        case LOGIN -> new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
        case UNAUTHORIZED, ALLOWED -> null;
        };
    }

    private static void write(final HttpServletResponse response, final Object value) throws ECMWFException {
        try {
            response.setContentType("application/json; charset=UTF-8");
            response.setCharacterEncoding("UTF-8");
            JSON.writeValue(response.getWriter(), value);
        } catch (final java.io.IOException e) {
            throw new ECMWFException("Cannot write storage volume response", e);
        }
    }
}
