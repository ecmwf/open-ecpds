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
import java.util.Collection;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.util.HtmlUtils;
import org.springframework.web.util.UriUtils;

import com.fasterxml.jackson.databind.ObjectMapper;

import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.home.users.ResourceHome;
import ecmwf.ecpds.master.plugin.http.model.users.Category;
import ecmwf.ecpds.master.plugin.http.model.users.Resource;
import ecmwf.ecpds.master.plugin.http.model.users.User;

@Controller
public class ResourceController {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final Backend backend;

    interface Backend {
        Collection<?> all() throws ECMWFException;

        Resource find(String id) throws ECMWFException;
    }

    @Autowired
    public ResourceController() {
        this(new Backend() {
            public Collection<?> all() throws ECMWFException {
                return ResourceHome.findAll();
            }

            public Resource find(final String id) throws ECMWFException {
                return ResourceHome.findByURI(id);
            }
        });
    }

    ResourceController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping("/user/resource")
    public ModelAndView page(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        if ("checkId".equals(request.getParameter("json"))) {
            final var id = request.getParameter("id");
            boolean exists = false;
            if (id != null && !id.isBlank()) {
                try {
                    final var resource = backend.find(id);
                    exists = resource != null && (id.equals(resource.getPath()) || id.equals(resource.getId()));
                } catch (final ECMWFException ignored) {
                }
            }
            try {
                response.setContentType("application/json; charset=UTF-8");
                JSON.writeValue(response.getWriter(), Map.of("exists", exists));
            } catch (final java.io.IOException e) {
                response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            }
            return null;
        }
        final var view = new ModelAndView("user/resource-list");
        view.addObject("title", "Web Resources");
        return view;
    }

    @GetMapping("/user/resource/list")
    public ModelAndView list(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        final var root = JSON.createObjectNode();
        final var rows = root.putArray("data");
        try {
            for (final var object : backend.all()) {
                if (!(object instanceof final Resource resource))
                    continue;
                final var context = escape(request.getContextPath());
                final var base = context + "/do/user/resource";
                final var id = segment(resource.getId());
                final var row = rows.addArray();
                row.add("<a href=\"" + base + "/" + id + "\">" + escape(resource.getPath()) + "</a>");
                row.add(categories(resource, context));
                row.add("<a href=\"" + context + "/do/user/detailer?page="
                        + escape(java.net.URLEncoder.encode(resource.getId(), StandardCharsets.UTF_8))
                        + "\" class=\"btn btn-sm btn-outline-secondary me-1\" title=\"Details\"><i class=\"bi bi-file-text\"></i></a>"
                        + "<a href=\"" + base + "/edit/update_form/" + id
                        + "\" class=\"btn btn-sm btn-outline-primary me-1\" title=\"Edit\"><i class=\"bi bi-pencil\"></i></a>"
                        + "<a href=\"" + base + "/edit/delete_form/" + id
                        + "\" class=\"btn btn-sm btn-outline-danger\" title=\"Delete\"><i class=\"bi bi-trash\"></i></a>");
            }
            root.put("recordsTotal", rows.size());
            root.put("recordsFiltered", rows.size());
        } catch (final Exception e) {
            rows.removeAll();
            root.put("recordsTotal", 0);
            root.put("recordsFiltered", 0);
            root.put("error", QueryFailure.message(e, "Unable to load Web Resources"));
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
        try {
            response.setContentType("application/json; charset=UTF-8");
            JSON.writeValue(response.getWriter(), root);
        } catch (final java.io.IOException e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
        return null;
    }

    @GetMapping("/user/resource/{id}")
    public ModelAndView detail(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        final var view = new ModelAndView("user/resource-detail");
        view.addObject("title", "Web Resource");
        view.addObject("resource", backend.find(id));
        final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
        view.addObject("canCreateResource",
                user.hasAccess(request.getContextPath() + "/do/user/resource/edit/insert_form"));
        view.addObject("canUseDetailer", user.hasAccess(request.getContextPath() + "/do/user/detailer"));
        return view;
    }

    private static String categories(final Resource resource, final String context) {
        final var html = new StringBuilder();
        try {
            for (final var object : resource.getCategories()) {
                if (!(object instanceof final Category category))
                    continue;
                if (!html.isEmpty())
                    html.append("&nbsp;");
                html.append("<a href=\"").append(context).append("/do/user/category/").append(segment(category.getId()))
                        .append("\" title=\"").append(escape(category.getDescription())).append("\">")
                        .append(escape(category.getName())).append("</a>");
            }
        } catch (final ECMWFException ignored) {
        }
        return html.toString();
    }

    private static String escape(final String value) {
        return HtmlUtils.htmlEscape(value == null ? "" : value);
    }

    private static String segment(final String value) {
        return escape(UriUtils.encodePathSegment(value == null ? "" : value, StandardCharsets.UTF_8));
    }

    private static ModelAndView denial(final MonitorAuthorization.Result result) {
        return switch (result) {
        case LOGIN -> new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
        case UNAUTHORIZED, ALLOWED -> null;
        };
    }
}
