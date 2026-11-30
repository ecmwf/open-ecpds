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

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import ecmwf.common.text.MarkdownUtil;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.controller.admin.MetaFieldsService;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.services.monitoring.MetadataPermissions;
import ecmwf.ecpds.master.plugin.http.spring.MonitorAuthorization;

/** Destination metadata field definitions and Markdown preview. */
@Controller
public class MetaFieldsController {
    private static final String PATH = "/admin/metafields";
    private static final String PREVIEW = "/transfer/destination/metadata/previewmarkdown";
    private static final String TOKEN = MetaFieldsController.class.getName() + ".csrf";
    private static final Set<String> OPERATIONS = Set.of("save", "toggle", "delete", "deleteUnassigned");
    private static final ObjectMapper JSON = new ObjectMapper();
    private final MetaFieldsService service;

    @Autowired
    public MetaFieldsController() {
        this(new MetaFieldsService());
    }

    MetaFieldsController(final MetaFieldsService service) {
        this.service = service;
    }

    @GetMapping(PATH)
    public String page(final HttpServletRequest request, final HttpServletResponse response, final Model model)
            throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return denial(authorization);
        response.setHeader("Cache-Control", "no-store");
        model.addAttribute("title", "Metadata Field Definitions");
        model.addAttribute("mfCsrf", token(request.getSession()));
        service.page(input(request));
        return "admin/metafields";
    }

    @PostMapping(PATH + "/{action}")
    public String operation(final HttpServletRequest request, final HttpServletResponse response,
            @PathVariable("action") final String action) throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return denial(authorization);
        response.setHeader("Cache-Control", "no-store");
        if (!OPERATIONS.contains(action)) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return null;
        }
        if (!validToken(request)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        service.execute(action, input(request), new MetaFieldsService.Response() {
            public void setContentType(final String type) {
                response.setContentType(type);
            }

            public PrintWriter getWriter() throws IOException {
                return response.getWriter();
            }
        });
        return null;
    }

    @PostMapping(PREVIEW)
    public String preview(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException, IOException {
        final var authorization = MonitorAuthorization.check(request, response, PREVIEW);
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return denial(authorization);
        response.setHeader("Cache-Control", "no-store");
        if (!validToken(request)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        response.setContentType("application/json;charset=UTF-8");
        try {
            final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
            if (!MetadataPermissions.canEdit(user))
                throw new IllegalStateException("Not authorized to edit destination metadata");
            final Map<String, Object> body = JSON.readValue(request.getInputStream(), new TypeReference<>() {
            });
            response.getWriter().write(JSON.writeValueAsString(
                    Map.of("success", true, "html", MarkdownUtil.toSafeHtml((String) body.get("markdown")))));
        } catch (final Exception e) {
            response.getWriter().write(JSON.writeValueAsString(
                    Map.of("success", false, "error", e.getMessage() != null ? e.getMessage() : "error")));
        }
        return null;
    }

    public static String token(final HttpSession session) {
        synchronized (session) {
            if (!(session.getAttribute(TOKEN) instanceof String))
                session.setAttribute(TOKEN, UUID.randomUUID().toString());
            return (String) session.getAttribute(TOKEN);
        }
    }

    private static boolean validToken(final HttpServletRequest request) {
        final var expected = request.getSession().getAttribute(TOKEN);
        final var submitted = request.getHeader("X-CSRF-Token");
        return expected instanceof String && submitted != null && submitted.length() <= 128 && MessageDigest.isEqual(
                ((String) expected).getBytes(StandardCharsets.UTF_8), submitted.getBytes(StandardCharsets.UTF_8));
    }

    private static MetaFieldsService.Request input(final HttpServletRequest request) {
        return new MetaFieldsService.Request() {
            public InputStream getInputStream() throws IOException {
                return request.getInputStream();
            }

            public void setAttribute(final String name, final Object value) {
                request.setAttribute(name, value);
            }
        };
    }

    private static String denial(final MonitorAuthorization.Result authorization) {
        return switch (authorization) {
        case LOGIN -> "forward:/do/login";
        case LOGIN_NOAUTO -> "forward:/do/login?auto=false";
        case UNAUTHORIZED, ALLOWED -> null;
        };
    }
}
