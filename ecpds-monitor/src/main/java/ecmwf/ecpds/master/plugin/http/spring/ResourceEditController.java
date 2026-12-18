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
import ecmwf.ecpds.master.plugin.http.model.ecuser.WebResource;
import ecmwf.ecpds.master.plugin.http.model.users.Category;
import ecmwf.ecpds.master.plugin.http.model.users.Resource;
import ecmwf.ecpds.master.plugin.http.model.users.User;

@Controller
public class ResourceEditController {
    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager.getLogger(ResourceEditController.class);

    private final Backend backend;

    interface Backend {
        Resource create() throws ECMWFException;

        Resource find(String id) throws ECMWFException;

        Collection<?> categories() throws ECMWFException;

        Category category(String id) throws ECMWFException;
    }

    @Autowired
    public ResourceEditController() {
        this(new Backend() {
            public Resource create() throws ECMWFException {
                return ResourceHome.create();
            }

            public Resource find(final String id) throws ECMWFException {
                return ResourceHome.findByURI(id);
            }

            public Collection<?> categories() throws ECMWFException {
                return CategoryHome.findAll();
            }

            public Category category(final String id) throws ECMWFException {
                return CategoryHome.findByPrimaryKey(id);
            }
        });
    }

    ResourceEditController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping("/user/resource/edit/insert_form")
    public ModelAndView insertForm(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        return form(request, null, true, false, "", null);
    }

    @GetMapping("/user/resource/edit/{operation:update_form|delete_form}/{id}")
    public ModelAndView existingForm(@PathVariable("operation") final String operation,
            @PathVariable("id") final String id, final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        final var resource = exact(id);
        return form(request, resource, false, "delete_form".equals(operation), resource.getPath(), null);
    }

    @PostMapping("/user/resource/edit/insert")
    public ModelAndView insert(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        if (!HostActionController.validToken(request)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        final var path = value(request.getParameter("path")).trim();
        if (!path.matches("/[a-zA-Z0-9_./-]*"))
            return form(request, null, true, false, path, "Please choose a valid Web Resource path.");
        final var tooLong = FieldLimits.check("Path", path, "URL.URL_NAME");
        if (tooLong != null)
            return form(request, null, true, false, path, tooLong);
        final var resource = editable(backend.create());
        try {
            resource.setPath(path);
        } catch (final IllegalAccessException e) {
            throw new ECMWFException("Cannot set Web Resource path", e);
        }
        try {
            resource.insert(user(request));
        } catch (final Exception failure) {
            LOG.warn("Web Resource save failed", failure);
            return form(request, null, true, false, path,
                    "The Web Resource could not be saved: " + FieldLimits.rootMessage(failure));
        }
        return new ModelAndView("redirect:/do/user/resource");
    }

    @PostMapping("/user/resource/edit/{operation:update|delete}/{id}")
    public ModelAndView existing(@PathVariable("operation") final String operation, @PathVariable("id") final String id,
            final HttpServletRequest request, final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        if (!HostActionController.validToken(request)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        final var resource = exact(id);
        if ("delete".equals(operation)) {
            resource.delete(user(request));
            return new ModelAndView("redirect:/do/user/resource");
        }
        resource.save(user(request));
        return new ModelAndView("redirect:/do/user/resource/" + segment(id));
    }

    @PostMapping({ "/user/resource/edit/update/{id}/{operation:addCategory|deleteCategory|deleteAllCategories}/{value}",
            "/user/resource/edit/delete/{id}/{operation:addCategory|deleteCategory|deleteAllCategories}/{value}" })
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
        final var resource = editable(exact(id));
        if ("deleteAllCategories".equals(operation)) {
            for (final var category : new ArrayList<>(resource.getCategories()))
                resource.deleteCategory((Category) category);
        } else {
            final var supplied = request.getParameter("category");
            final var categoryId = (supplied == null || supplied.isBlank()) && !"_".equals(pathValue) ? pathValue
                    : supplied;
            if (categoryId == null || categoryId.isBlank()) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return null;
            }
            final var category = backend.category(categoryId);
            if ("addCategory".equals(operation))
                resource.addCategory(category);
            else
                resource.deleteCategory(category);
        }
        resource.save(user(request));
        return new ModelAndView("redirect:/do/user/resource/edit/update_form/" + segment(id));
    }

    private ModelAndView form(final HttpServletRequest request, final Resource resource, final boolean insert,
            final boolean delete, final String path, final String error) throws ECMWFException {
        final var view = new ModelAndView("user/resource-edit");
        view.addObject("title", delete ? "Delete Web Resource" : insert ? "Create Web Resource" : "Edit Web Resource");
        view.addObject("resource", resource);
        view.addObject("resourceInsert", insert);
        view.addObject("resourceDelete", delete);
        view.addObject("resourcePath", path);
        view.addObject("resourceError", error);
        view.addObject("resourceCsrf", HostActionController.token(request.getSession()));
        if (!insert && !delete) {
            final var associated = resource.getCategories();
            final var options = new ArrayList<>(backend.categories());
            options.removeAll(associated);
            view.addObject("categories", associated);
            view.addObject("categoryOptions", options);
        }
        return view;
    }

    private Resource exact(final String id) throws ECMWFException {
        final var resource = backend.find(id);
        if (resource == null || !id.equals(resource.getId()))
            throw new ECMWFException("Web Resource not found");
        return resource;
    }

    private static WebResource editable(final Resource resource) throws ECMWFException {
        if (resource instanceof final WebResource editable)
            return editable;
        throw new ECMWFException("This Web Resource cannot be edited");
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
