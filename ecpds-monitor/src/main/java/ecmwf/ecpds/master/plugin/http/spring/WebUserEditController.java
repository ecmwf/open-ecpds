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
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.util.UriUtils;

import ecmwf.common.ectrans.ECtransGroups;
import ecmwf.common.ectrans.ECtransOptions;
import ecmwf.common.text.Format;
import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.dao.users.UserBean;
import ecmwf.ecpds.master.plugin.http.home.users.CategoryHome;
import ecmwf.ecpds.master.plugin.http.home.users.UserHome;
import ecmwf.ecpds.master.plugin.http.model.ecuser.WebUser;
import ecmwf.ecpds.master.plugin.http.model.users.Category;
import ecmwf.ecpds.master.plugin.http.model.users.User;

@Controller
public class WebUserEditController {
    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager.getLogger(WebUserEditController.class);

    private static final Set<String> ADMIN = Set.of("operator", "administrator", "mstate", "monitoring", "admin",
            "datafile", "transfer info", "transfer admin", "transfers", "operations");
    private static final Set<String> MONITOR = Set.of("mstate", "monitoring", "transfers");

    interface Backend {
        User create() throws ECMWFException;

        User find(String id) throws ECMWFException;

        Category category(String id) throws ECMWFException;

        Collection<?> categories() throws ECMWFException;

        Boolean externalAuth();
    }

    private final Backend backend;

    @Autowired
    public WebUserEditController() {
        this(new Backend() {
            public User create() throws ECMWFException {
                return UserHome.create();
            }

            public User find(final String id) throws ECMWFException {
                return UserHome.findByPrimaryKey(id);
            }

            public Category category(final String id) throws ECMWFException {
                return CategoryHome.findByPrimaryKey(id);
            }

            public Collection<?> categories() throws ECMWFException {
                return CategoryHome.findAll();
            }

            public Boolean externalAuth() {
                try {
                    return MasterManager.getMI().isTotpActive();
                } catch (final Exception e) {
                    return null;
                }
            }
        });
    }

    WebUserEditController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping("/user/user/edit/insert_form")
    public ModelAndView insertForm(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        return form(request, null, true, false, Map.of("uid", "", "name", "", "data", "", "active", "false"), null);
    }

    @GetMapping("/user/user/edit/{operation:update_form|delete_form}/{id}")
    public ModelAndView existingForm(@PathVariable("operation") final String operation,
            @PathVariable("id") final String id, final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        final var user = editable(backend.find(id));
        return form(request, user, false, "delete_form".equals(operation), fields(user), null);
    }

    @PostMapping("/user/user/edit/insert")
    public ModelAndView insert(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        return save(null, request, response);
    }

    @PostMapping("/user/user/edit/{operation:update|delete}/{id}")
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
        backend.find(id).delete(actor(request));
        return new ModelAndView("redirect:/do/user/user");
    }

    @PostMapping("/user/user/edit/update/{id}/{operation:addCategory|addCategories|deleteCategory|deleteAllCategories|setAdminCategories|setMonitorCategories}/{value}")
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
        final var user = editable(backend.find(id));
        if ("deleteAllCategories".equals(operation)) {
            for (final var category : new ArrayList<>(user.getCategories()))
                user.deleteCategory((Category) category);
        } else if ("setAdminCategories".equals(operation) || "setMonitorCategories".equals(operation)) {
            final var desired = "setAdminCategories".equals(operation) ? ADMIN : MONITOR;
            final var available = backend.categories();
            final var current = new ArrayList<>(user.getCategories());
            final var currentNames = new HashSet<String>();
            for (final var object : current)
                currentNames.add(((Category) object).getName());
            for (final var object : current)
                if (((Category) object).getName() == null || !desired.contains(((Category) object).getName()))
                    user.deleteCategory((Category) object);
            for (final var object : available) {
                final var category = (Category) object;
                if (category.getName() != null && desired.contains(category.getName())
                        && !currentNames.contains(category.getName()))
                    user.addCategory(category);
            }
        } else {
            var ids = request.getParameterValues("category");
            if ((ids == null || ids.length == 0) && !"_".equals(pathValue))
                ids = "addCategories".equals(operation) ? java.util.Arrays.stream(pathValue.split(","))
                        .map(String::trim).filter(s -> !s.isEmpty()).toArray(String[]::new)
                        : new String[] { pathValue };
            if (ids == null || ids.length == 0) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return null;
            }
            final var categories = new ArrayList<Category>();
            for (final var categoryId : ids) {
                if (categoryId == null || categoryId.isBlank()) {
                    response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                    return null;
                }
                categories.add(backend.category(categoryId));
            }
            for (final var category : categories) {
                if ("deleteCategory".equals(operation))
                    user.deleteCategory(category);
                else
                    user.addCategory(category);
            }
        }
        user.save(actor(request));
        return new ModelAndView("redirect:/do/user/user/edit/update_form/" + segment(id));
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
        final var user = insert ? null : editable(backend.find(id));
        final var uid = insert ? value(request.getParameter("uid")).trim() : user.getUid();
        final var fields = Map.of("uid", value(uid), "name", value(request.getParameter("name")), "data",
                value(request.getParameter("data")), "active",
                Boolean.toString("true".equals(request.getParameter("active"))));
        if (request.getParameter("name") == null || request.getParameter("data") == null
                || request.getParameter("activePresent") == null || request.getParameter("password") == null)
            return form(request, user, insert, false, fields, "The form is incomplete.");
        if (insert && !Format.isValidId(uid, "."))
            return form(request, null, true, false, fields, "Please choose a valid Web User login.");
        final var tooLong = FieldLimits.first(insert ? FieldLimits.check("Login", uid, "WEB_USER.WEU_ID") : null,
                FieldLimits.check("Name", fields.get("name"), "WEB_USER.WEU_NAME"));
        if (tooLong != null)
            return form(request, user, insert, false, fields, tooLong);
        final var password = request.getParameter("password");
        if (password.length() > 4096)
            return form(request, user, insert, false, fields, "The password is too long.");
        final var target = insert ? editable(backend.create()) : user;
        if (insert)
            target.setUid(uid);
        if (!password.isEmpty())
            target.setPassword(password);
        target.setCommonName(fields.get("name"));
        target.setUserData(fields.get("data"));
        target.setActive(Boolean.parseBoolean(fields.get("active")));
        try {
            if (insert)
                target.insert(actor(request));
            else
                target.save(actor(request));
        } catch (final Exception failure) {
            LOG.warn("Web User save failed", failure);
            return form(request, user, insert, false, fields,
                    "The Web User could not be saved: " + FieldLimits.rootMessage(failure));
        }
        return new ModelAndView(insert ? "redirect:/do/user/user/edit/update_form/" + segment(uid)
                : "redirect:/do/user/user/" + segment(id));
    }

    private ModelAndView form(final HttpServletRequest request, final WebUser user, final boolean insert,
            final boolean delete, final Map<String, String> fields, final String error) throws ECMWFException {
        final var view = new ModelAndView("user/web-user-edit");
        view.addObject("title", delete ? "Delete Web User" : insert ? "Create Web User" : "Edit Web User");
        view.addObject("webUser", user);
        view.addObject("webUserInsert", insert);
        view.addObject("webUserDelete", delete);
        view.addObject("fields", fields);
        view.addObject("webUserError", error);
        view.addObject("webUserCsrf", HostActionController.token(request.getSession()));
        view.addObject("completions", ECtransOptions.toString(ECtransGroups.WEB));
        final var externalAuth = backend.externalAuth();
        view.addObject("authenticationProviderKnown", externalAuth != null);
        view.addObject("authenticationProviderActive", externalAuth);
        view.addObject("passwordSet", user instanceof final UserBean bean
                && ((ecmwf.common.database.WebUser) bean.getOjbImplementation()).hasPassword());
        if (!insert && !delete) {
            final var associated = user.getCategories();
            final var options = new ArrayList<>(backend.categories());
            options.removeAll(associated);
            view.addObject("categories", associated);
            view.addObject("categoryOptions", options);
        }
        return view;
    }

    private static Map<String, String> fields(final WebUser user) {
        return Map.of("uid", value(user.getUid()), "name", value(user.getCommonName()), "data",
                user.getUserData() == null ? "" : user.getUserData().toString(), "active",
                Boolean.toString(user.getActive()));
    }

    private static WebUser editable(final User user) throws ECMWFException {
        if (user instanceof final WebUser editable)
            return editable;
        throw new ECMWFException("This Web User cannot be edited");
    }

    private static String value(final String value) {
        return value == null ? "" : value;
    }

    private static String segment(final String value) {
        return UriUtils.encodePathSegment(value, StandardCharsets.UTF_8);
    }

    private static User actor(final HttpServletRequest request) {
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
