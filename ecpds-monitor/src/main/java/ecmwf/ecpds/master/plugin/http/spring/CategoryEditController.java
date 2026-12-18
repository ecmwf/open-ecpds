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
import java.util.ArrayList;
import java.util.Collection;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.util.UriUtils;

import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.home.users.CategoryHome;
import ecmwf.ecpds.master.plugin.http.home.users.ResourceHome;
import ecmwf.ecpds.master.plugin.http.model.ecuser.WebCategory;
import ecmwf.ecpds.master.plugin.http.model.users.Category;
import ecmwf.ecpds.master.plugin.http.model.users.Resource;
import ecmwf.ecpds.master.plugin.http.model.users.User;

@Controller
public class CategoryEditController {
    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager.getLogger(CategoryEditController.class);

    private final Backend backend;

    interface Backend {
        Category create() throws ECMWFException;

        Category find(String id) throws ECMWFException;

        Collection<?> categories() throws ECMWFException;

        Collection<?> resources() throws ECMWFException;

        Resource resource(String id) throws ECMWFException;
    }

    @Autowired
    public CategoryEditController() {
        this(new Backend() {
            public Category create() throws ECMWFException {
                return CategoryHome.create();
            }

            public Category find(final String id) throws ECMWFException {
                return CategoryHome.findByPrimaryKey(id);
            }

            public Collection<?> categories() throws ECMWFException {
                return CategoryHome.findAll();
            }

            public Collection<?> resources() throws ECMWFException {
                return ResourceHome.findAll();
            }

            public Resource resource(final String id) throws ECMWFException {
                return ResourceHome.findByURI(id);
            }
        });
    }

    CategoryEditController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping("/user/category/edit/insert_form")
    public ModelAndView insertForm(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        return form(request, null, true, false, "", "", null);
    }

    @GetMapping("/user/category/edit/{operation:update_form|delete_form}/{id}")
    public ModelAndView existingForm(@PathVariable("operation") final String operation,
            @PathVariable("id") final String id, final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        final var category = backend.find(id);
        return form(request, category, false, "delete_form".equals(operation), category.getName(),
                value(category.getDescription()), null);
    }

    @PostMapping("/user/category/edit/insert")
    public ModelAndView insert(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        return save(null, request, response);
    }

    @PostMapping("/user/category/edit/{operation:update|delete}/{id}")
    public ModelAndView existing(@PathVariable("operation") final String operation, @PathVariable("id") final String id,
            final HttpServletRequest request, final HttpServletResponse response) throws ECMWFException {
        if ("update".equals(operation))
            return save(id, request, response);
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        if (!HostActionController.validToken(request)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        backend.find(id).delete(user(request));
        return new ModelAndView("redirect:/do/user/category");
    }

    @PostMapping("/user/category/edit/update/{id}/{operation:addResource|deleteResource|deleteAllResources}/{value}")
    public ModelAndView association(@PathVariable("id") final String id,
            @PathVariable("operation") final String operation, @PathVariable("value") final String pathValue,
            final HttpServletRequest request, final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        if (!HostActionController.validToken(request)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        final var category = editable(backend.find(id));
        if ("deleteAllResources".equals(operation)) {
            for (final var resource : new ArrayList<>(category.getAccessibleResources()))
                category.deleteResource((Resource) resource);
        } else {
            final var supplied = request.getParameter("resource");
            final var resourceId = (supplied == null || supplied.isBlank()) && !"_".equals(pathValue) ? pathValue
                    : supplied;
            if (resourceId == null || resourceId.isBlank()) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return null;
            }
            final var resource = backend.resource(resourceId);
            if (resource == null || !resourceId.equals(resource.getId())) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return null;
            }
            if ("addResource".equals(operation))
                category.addResource(resource);
            else
                category.deleteResource(resource);
        }
        category.save(user(request));
        return new ModelAndView("redirect:/do/user/category/edit/update_form/" + segment(id));
    }

    private ModelAndView save(final String id, final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        if (!HostActionController.validToken(request)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        final var insert = id == null;
        final var category = insert ? null : editable(backend.find(id));
        final var name = insert ? value(request.getParameter("name")).trim() : category.getName();
        final var description = value(request.getParameter("description"));
        if (request.getParameter("description") == null)
            return form(request, category, insert, false, name, description, "The form is incomplete.");
        if (insert && !name.matches("[a-zA-Z0-9]+([_-][a-zA-Z0-9]+)*"))
            return form(request, null, true, false, name, description, "Please choose a valid Web Category name.");
        final var tooLong = insert ? FieldLimits.check("Name", name, "CATEGORY.CAT_NAME") : null;
        if (tooLong != null)
            return form(request, null, true, false, name, description, tooLong);
        if (insert && backend.categories().stream().filter(Category.class::isInstance).map(Category.class::cast)
                .anyMatch(existing -> name.equalsIgnoreCase(existing.getName())))
            return form(request, null, true, false, name, description, "This Web Category name already exists.");
        final var target = insert ? editable(backend.create()) : category;
        target.setName(name);
        target.setDescription(description);
        target.setActive(true);
        try {
            if (insert)
                target.insert(user(request));
            else
                target.save(user(request));
        } catch (final Exception failure) {
            LOG.warn("Web Category save failed", failure);
            return form(request, category, insert, false, name, description,
                    "The Web Category could not be saved: " + FieldLimits.rootMessage(failure));
        }
        return new ModelAndView(insert ? "redirect:/do/user/category" : "redirect:/do/user/category/" + segment(id));
    }

    private ModelAndView form(final HttpServletRequest request, final Category category, final boolean insert,
            final boolean delete, final String name, final String description, final String error)
            throws ECMWFException {
        final var view = new ModelAndView("user/category-edit");
        view.addObject("title", delete ? "Delete Web Category" : insert ? "Create Web Category" : "Edit Web Category");
        view.addObject("category", category);
        view.addObject("categoryInsert", insert);
        view.addObject("categoryDelete", delete);
        view.addObject("fields", Map.of("name", value(name), "description", value(description)));
        view.addObject("categoryError", error);
        view.addObject("categoryCsrf", HostActionController.token(request.getSession()));
        if (!insert && !delete) {
            final var associated = category.getAccessibleResources();
            final var options = new ArrayList<>(backend.resources());
            options.removeAll(associated);
            view.addObject("resources", associated);
            view.addObject("resourceOptions", options);
        }
        return view;
    }

    private static WebCategory editable(final Category category) throws ECMWFException {
        if (category instanceof final WebCategory editable)
            return editable;
        throw new ECMWFException("This Web Category cannot be edited");
    }

    private static String value(final String value) {
        return value == null ? "" : value;
    }

    private static String segment(final String value) {
        return UriUtils.encodePathSegment(value, StandardCharsets.UTF_8);
    }

    private static User user(final HttpServletRequest request) {
        return (User) request.getSession().getAttribute(User.SESSION_KEY);
    }

    private static ModelAndView denial(final MonitorAuthorization.Result result) {
        return switch (result) {
        case LOGIN -> new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
        case UNAUTHORIZED, ALLOWED -> null;
        };
    }
}
