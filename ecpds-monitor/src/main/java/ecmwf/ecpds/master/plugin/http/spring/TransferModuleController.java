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
import java.util.Collection;
import java.util.HashMap;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.util.UriUtils;

import ecmwf.common.text.Format;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.home.transfer.EcTransModuleHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.EcTransModule;
import ecmwf.ecpds.master.plugin.http.model.users.User;

@Controller
public class TransferModuleController {
    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager.getLogger(TransferModuleController.class);

    private static final String BASE = "/transfer/module";
    private static final String TOKEN = TransferModuleController.class.getName() + ".csrf";
    private final Backend backend;

    interface Backend {
        Collection<EcTransModule> all() throws ECMWFException;

        EcTransModule find(String id) throws ECMWFException;

        EcTransModule create() throws ECMWFException;
    }

    @Autowired
    public TransferModuleController() {
        this(new Backend() {
            public Collection<EcTransModule> all() throws ECMWFException {
                return EcTransModuleHome.findAll();
            }

            public EcTransModule find(final String id) throws ECMWFException {
                return EcTransModuleHome.findByPrimaryKey(id);
            }

            public EcTransModule create() throws ECMWFException {
                return EcTransModuleHome.create();
            }
        });
    }

    TransferModuleController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping(BASE)
    public ModelAndView list(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        if (checkId(request, response))
            return null;
        final var modules = backend.all();
        final var guides = new HashMap<String, String>();
        for (final var module : modules) {
            final var guide = TransferMethodController.guide(request, module.getGuide());
            if (guide != null)
                guides.put(module.getId(), guide);
        }
        final var view = new ModelAndView("transfer/module-list");
        view.addObject("title", "Transfer Modules");
        view.addObject("ectransmodules", modules);
        view.addObject("moduleGuides", guides);
        return view;
    }

    @GetMapping(BASE + "/{id}")
    public ModelAndView detail(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        if (checkId(request, response))
            return null;
        final var module = backend.find(id);
        final var view = new ModelAndView("transfer/module-detail");
        view.addObject("title", "Show Transfer Module " + module.getName());
        view.addObject("module", module);
        final var guide = TransferMethodController.guide(request, module.getGuide());
        if (guide != null)
            view.addObject("moduleGuide", guide);
        return view;
    }

    @GetMapping(BASE + "/edit/insert_form")
    public ModelAndView insertForm(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        return form(request, null, true, false);
    }

    @GetMapping(BASE + "/edit/{operation:update_form|delete_form}/{id}")
    public ModelAndView existingForm(@PathVariable("operation") final String operation,
            @PathVariable("id") final String id, final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        return form(request, backend.find(id), false, "delete_form".equals(operation));
    }

    @PostMapping(BASE + "/edit/insert")
    public ModelAndView insert(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        if (!validToken(request)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        final var name = value(request, "name");
        final var validName = Format.isValidId(name, "");
        if (!validName || !Format.isValidId(value(request, "classe"), ".")) {
            final var view = form(request, null, true, false);
            for (final var field : new String[] { "name", "classe", "archive", "active" })
                view.addObject("submitted_" + field,
                        "active".equals(field) ? (checked(request) ? "on" : "") : value(request, field));
            view.addObject("moduleSubmitted", true);
            view.addObject("moduleError", validName
                    ? "Please choose a valid non-empty Class Name (only letters, digits and '.' are allowed)."
                    : "Please choose a valid non-empty Transfer Module name (only letters and digits are allowed).");
            return view;
        }
        final var module = backend.create();
        populate(module, request, name);
        final var tooLong = FieldLimits.check("Name", name, "ECTRANS_MODULE.ECM_NAME");
        if (tooLong != null)
            return submitted(request, null, true, tooLong);
        try {
            module.insert(request.getSession().getAttribute(User.SESSION_KEY));
        } catch (final Exception failure) {
            LOG.warn("Transfer Module save failed", failure);
            return submitted(request, null, true,
                    "The Transfer Module could not be saved: " + FieldLimits.rootMessage(failure));
        }
        return new ModelAndView("redirect:/do/transfer/module");
    }

    @PostMapping(BASE + "/edit/{operation:update|delete}/{id}")
    public ModelAndView existing(@PathVariable("operation") final String operation, @PathVariable("id") final String id,
            final HttpServletRequest request, final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        if (!validToken(request)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        final var module = backend.find(id);
        final var user = request.getSession().getAttribute(User.SESSION_KEY);
        if ("delete".equals(operation)) {
            module.delete(user);
            return new ModelAndView("redirect:/do/transfer/module");
        }
        populate(module, request, module.getName());
        try {
            module.save(user);
        } catch (final Exception failure) {
            LOG.warn("Transfer Module save failed", failure);
            return submitted(request, module, false,
                    "The Transfer Module could not be saved: " + FieldLimits.rootMessage(failure));
        }
        return new ModelAndView(
                "redirect:/do/transfer/module/" + UriUtils.encodePathSegment(id, StandardCharsets.UTF_8));
    }

    private ModelAndView submitted(final HttpServletRequest request, final EcTransModule module, final boolean insert,
            final String error) {
        final var view = form(request, module, insert, false);
        for (final var field : new String[] { "name", "classe", "archive", "active" })
            view.addObject("submitted_" + field,
                    "active".equals(field) ? (checked(request) ? "on" : "") : value(request, field));
        view.addObject("moduleSubmitted", true);
        view.addObject("moduleError", error);
        return view;
    }

    private ModelAndView form(final HttpServletRequest request, final EcTransModule module, final boolean insert,
            final boolean delete) {
        final var view = new ModelAndView("transfer/module-edit");
        view.addObject("title",
                delete ? "Delete Transfer Module" : insert ? "New Transfer Module" : "Edit Transfer Module");
        view.addObject("moduleInsert", insert);
        view.addObject("moduleDelete", delete);
        view.addObject("moduleCsrf", token(request.getSession()));
        view.addObject("module", module);
        return view;
    }

    private boolean checkId(final HttpServletRequest request, final HttpServletResponse response) {
        if (!"checkId".equals(request.getParameter("json")))
            return false;
        boolean exists = false;
        final var id = request.getParameter("id");
        if (id != null && !id.isBlank())
            try {
                backend.find(id);
                exists = true;
            } catch (final Exception ignored) {
            }
        try {
            response.setContentType("application/json; charset=UTF-8");
            response.getWriter().write("{\"exists\":" + exists + "}");
        } catch (final java.io.IOException e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
        return true;
    }

    private static void populate(final EcTransModule module, final HttpServletRequest request, final String name) {
        module.setName(name);
        module.setClasse(value(request, "classe"));
        module.setArchive(value(request, "archive"));
        module.setActive(checked(request));
    }

    private static boolean checked(final HttpServletRequest request) {
        final var active = value(request, "active");
        return "on".equalsIgnoreCase(active) || "true".equalsIgnoreCase(active) || "yes".equalsIgnoreCase(active);
    }

    private static String value(final HttpServletRequest request, final String name) {
        final var value = request.getParameter(name);
        return value == null ? "" : value;
    }

    private static String token(final HttpSession session) {
        synchronized (session) {
            if (!(session.getAttribute(TOKEN) instanceof String))
                session.setAttribute(TOKEN, UUID.randomUUID().toString());
            return (String) session.getAttribute(TOKEN);
        }
    }

    private static boolean validToken(final HttpServletRequest request) {
        final var expected = request.getSession().getAttribute(TOKEN);
        final var submitted = request.getParameter("csrf");
        return expected instanceof String && submitted != null && submitted.length() <= 128 && MessageDigest.isEqual(
                ((String) expected).getBytes(StandardCharsets.UTF_8), submitted.getBytes(StandardCharsets.UTF_8));
    }

    private static ModelAndView denial(final MonitorAuthorization.Result authorization) {
        return switch (authorization) {
        case LOGIN -> new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
        case UNAUTHORIZED, ALLOWED -> null;
        };
    }
}
