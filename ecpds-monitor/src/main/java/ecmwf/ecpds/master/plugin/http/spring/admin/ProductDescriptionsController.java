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
import java.util.Set;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;

import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.controller.admin.ProductDescriptionsService;
import ecmwf.ecpds.master.plugin.http.spring.MonitorAuthorization;

/** Product description and model administration. */
@Controller
public class ProductDescriptionsController {
    private static final String PATH = "/admin/productdescriptions";
    private static final String TOKEN = ProductDescriptionsController.class.getName() + ".csrf";
    private static final Set<String> OPERATIONS = Set.of("save", "delete", "deleteUnknown", "modelsave", "modeldelete",
            "import");
    private final ProductDescriptionsService service;

    @Autowired
    public ProductDescriptionsController() {
        this(new ProductDescriptionsService());
    }

    ProductDescriptionsController(final ProductDescriptionsService service) {
        this.service = service;
    }

    @GetMapping(PATH)
    public String page(final HttpServletRequest request, final HttpServletResponse response, final Model model)
            throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, request.getPathInfo());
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
        model.addAttribute("title", "Product Descriptions");
        model.addAttribute("pdCsrf", token);
        service.page(input(request));
        return "admin/productdescriptions";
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
        final var expected = request.getSession().getAttribute(TOKEN);
        final var submitted = request.getHeader("X-CSRF-Token");
        if (!(expected instanceof String) || submitted == null || submitted.length() > 128
                || !MessageDigest.isEqual(((String) expected).getBytes(StandardCharsets.UTF_8),
                        submitted.getBytes(StandardCharsets.UTF_8))) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        service.execute(action, input(request), new ProductDescriptionsService.Response() {
            public void setContentType(final String type) {
                response.setContentType(type);
            }

            public PrintWriter getWriter() throws IOException {
                return response.getWriter();
            }
        });
        return null;
    }

    private static ProductDescriptionsService.Request input(final HttpServletRequest request) {
        return new ProductDescriptionsService.Request() {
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
