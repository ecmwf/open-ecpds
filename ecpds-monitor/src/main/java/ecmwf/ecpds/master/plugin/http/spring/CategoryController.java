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
import ecmwf.ecpds.master.plugin.http.home.users.CategoryHome;
import ecmwf.ecpds.master.plugin.http.model.users.Category;
import ecmwf.ecpds.master.plugin.http.model.users.Resource;
import ecmwf.ecpds.master.plugin.http.model.users.User;

@Controller
public class CategoryController {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final Backend backend;

    interface Backend {
        Collection<?> all() throws ECMWFException;

        Category find(String id) throws ECMWFException;
    }

    @Autowired
    public CategoryController() {
        this(new Backend() {
            public Collection<?> all() throws ECMWFException {
                return CategoryHome.findAll();
            }

            public Category find(final String id) throws ECMWFException {
                return CategoryHome.findByPrimaryKey(id);
            }
        });
    }

    CategoryController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping("/user/category")
    public ModelAndView page(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        if ("checkId".equals(request.getParameter("json"))) {
            final var id = request.getParameter("id");
            final var exists = id != null && !id.isBlank() && backend.all().stream().filter(Category.class::isInstance)
                    .map(Category.class::cast).anyMatch(category -> id.equalsIgnoreCase(category.getName()));
            try {
                response.setContentType("application/json; charset=UTF-8");
                JSON.writeValue(response.getWriter(), Map.of("exists", exists));
            } catch (final java.io.IOException e) {
                response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            }
            return null;
        }
        final var view = new ModelAndView("user/category-list");
        view.addObject("title", "Web Categories");
        return view;
    }

    @GetMapping("/user/category/list")
    public ModelAndView list(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        final var root = JSON.createObjectNode();
        final var rows = root.putArray("data");
        try {
            final var categories = backend.all();
            for (final var object : categories) {
                if (!(object instanceof final Category category))
                    continue;
                final var id = segment(category.getId());
                final var base = escape(request.getContextPath()) + "/do/user/category";
                final var row = rows.addArray();
                row.add("<a href=\"" + base + "/" + id + "\">" + escape(category.getName()) + "</a>");
                row.add(escape(category.getDescription()));
                row.add(resources(category, request.getContextPath()));
                row.add("<a href=\"" + base + "/edit/update_form/" + id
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
            root.put("error", QueryFailure.message(e, "Unable to load Web Categories"));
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

    @GetMapping("/user/category/{id}")
    public ModelAndView detail(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        final var view = new ModelAndView("user/category-detail");
        view.addObject("title", "Web Category");
        view.addObject("category", backend.find(id));
        final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
        view.addObject("canCreateCategory",
                user.hasAccess(request.getContextPath() + "/do/user/category/edit/insert_form"));
        return view;
    }

    private static String resources(final Category category, final String contextPath) {
        try {
            final var resources = category.getAccessibleResources();
            if (resources == null || resources.isEmpty())
                return "<span class=\"text-muted\">—</span>";
            final var html = new StringBuilder("<div class=\"d-flex flex-wrap gap-1\">");
            int count = 0;
            for (final var object : resources) {
                if (!(object instanceof final Resource resource))
                    continue;
                if (count++ == 10) {
                    html.append("<span class=\"text-muted\">…</span>");
                    break;
                }
                html.append("<a href=\"").append(escape(contextPath)).append("/do/user/resource/")
                        .append(segment(resource.getId()))
                        .append("\" class=\"badge rounded-pill border fw-normal bg-body-tertiary text-body text-decoration-none\">")
                        .append(escape(resource.getPath())).append("</a>");
            }
            return html.append("</div>").toString();
        } catch (final Exception e) {
            return "<span class=\"text-muted\">—</span>";
        }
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
