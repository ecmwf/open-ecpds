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
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;

import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.services.monitoring.ProductMessagesService;
import ecmwf.ecpds.master.plugin.http.spring.MonitorAuthorization;
import ecmwf.ecpds.master.plugin.http.spring.monitoring.DelayNotificationController;

/** Administration of product notification templates. */
@Controller
public class ProductMessagesController {
    private static final String PATH = "/admin/productmessages";
    private static final String TOKEN = ProductMessagesController.class.getName() + ".csrf";
    private final ProductMessagesService.Database database;

    @Autowired
    public ProductMessagesController() {
        this(MasterManager::getDB);
    }

    ProductMessagesController(final ProductMessagesService.Database database) {
        this.database = database;
    }

    @GetMapping(PATH)
    public String get(final HttpServletRequest request, final HttpServletResponse response, final Model model)
            throws ECMWFException {
        return handle(request, response, model, false);
    }

    @PostMapping(PATH)
    public String post(final HttpServletRequest request, final HttpServletResponse response, final Model model)
            throws ECMWFException {
        return handle(request, response, model, true);
    }

    private String handle(final HttpServletRequest request, final HttpServletResponse response, final Model model,
            final boolean post) throws ECMWFException {
        switch (MonitorAuthorization.check(request, response, PATH)) {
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
        model.addAttribute("title", "Product Messages");
        model.addAttribute("pmCsrf", token);
        model.addAttribute("pmPreviewCsrf", DelayNotificationController.token(session));
        model.addAllAttributes(ProductMessagesService.process(database, post, request::getParameter));
        return "admin/productmessages";
    }
}
