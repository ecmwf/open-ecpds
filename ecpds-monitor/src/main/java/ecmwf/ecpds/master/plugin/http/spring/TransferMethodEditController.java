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
import ecmwf.ecpds.master.plugin.http.home.transfer.TransferMethodHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.EcTransModule;
import ecmwf.ecpds.master.plugin.http.model.transfer.TransferMethod;
import ecmwf.ecpds.master.plugin.http.model.users.User;

@Controller
public class TransferMethodEditController {
    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager.getLogger(TransferMethodEditController.class);

    private static final String BASE = "/transfer/method/edit";
    private static final String TOKEN = TransferMethodEditController.class.getName() + ".csrf";
    private final Backend backend;

    interface Backend {
        TransferMethod find(String id) throws ECMWFException;

        TransferMethod create() throws ECMWFException;

        Collection<EcTransModule> modules() throws ECMWFException;
    }

    @Autowired
    public TransferMethodEditController() {
        this(new Backend() {
            public TransferMethod find(final String id) throws ECMWFException {
                return TransferMethodHome.findByPrimaryKey(id);
            }

            public TransferMethod create() throws ECMWFException {
                return TransferMethodHome.create();
            }

            public Collection<EcTransModule> modules() throws ECMWFException {
                return EcTransModuleHome.findAll();
            }
        });
    }

    TransferMethodEditController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping(BASE + "/insert_form")
    public ModelAndView insertForm(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        return form(request, null, true, false);
    }

    @GetMapping(BASE + "/{operation:update_form|delete_form}/{id}")
    public ModelAndView existingForm(@PathVariable("operation") final String operation,
            @PathVariable("id") final String id, final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        return form(request, backend.find(id), false, "delete_form".equals(operation));
    }

    @PostMapping(BASE + "/insert")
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
        if (!Format.isValidId(name, "")) {
            final var view = form(request, null, true, false);
            populateSubmitted(view, request);
            view.addObject("methodError",
                    "Please choose a valid non-empty Transfer Method name (only letters and digits are allowed).");
            return view;
        }
        final var tooLong = FieldLimits.check("Name", name, "TRANSFER_METHOD.TME_NAME");
        if (tooLong != null) {
            final var view = form(request, null, true, false);
            populateSubmitted(view, request);
            view.addObject("methodError", tooLong);
            return view;
        }
        final var method = backend.create();
        populate(method, request, name);
        try {
            method.insert(request.getSession().getAttribute(User.SESSION_KEY));
        } catch (final Exception failure) {
            LOG.warn("Transfer Method save failed", failure);
            final var view = form(request, null, true, false);
            populateSubmitted(view, request);
            view.addObject("methodError", "The Transfer Method could not be saved: " + FieldLimits.rootMessage(failure));
            return view;
        }
        return new ModelAndView("redirect:/do/transfer/method");
    }

    @PostMapping(BASE + "/{operation:update|delete}/{id}")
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
        final var method = backend.find(id);
        final var user = request.getSession().getAttribute(User.SESSION_KEY);
        if ("delete".equals(operation)) {
            method.delete(user);
            return new ModelAndView("redirect:/do/transfer/method");
        }
        populate(method, request, method.getName());
        try {
            method.save(user);
        } catch (final Exception failure) {
            LOG.warn("Transfer Method save failed", failure);
            final var view = form(request, method, false, false);
            populateSubmitted(view, request);
            view.addObject("methodError", "The Transfer Method could not be saved: " + FieldLimits.rootMessage(failure));
            return view;
        }
        return new ModelAndView(
                "redirect:/do/transfer/method/" + UriUtils.encodePathSegment(id, StandardCharsets.UTF_8));
    }

    private ModelAndView form(final HttpServletRequest request, final TransferMethod method, final boolean insert,
            final boolean delete) throws ECMWFException {
        final var view = new ModelAndView("transfer/method-edit");
        view.addObject("title",
                delete ? "Delete Transfer Method" : insert ? "New Transfer Method" : "Edit Transfer Method");
        view.addObject("methodInsert", insert);
        view.addObject("methodDelete", delete);
        view.addObject("methodCsrf", token(request.getSession()));
        view.addObject("method", method);
        if (!delete)
            view.addObject("methodModules", backend.modules());
        return view;
    }

    private static void populate(final TransferMethod method, final HttpServletRequest request, final String name) {
        method.setName(name);
        method.setValue(value(request, "value"));
        method.setComment(value(request, "comment"));
        method.setEcTransModuleName(value(request, "ecTransModuleName"));
        method.setRestrict(checked(request, "restrict"));
        method.setResolve(checked(request, "resolve"));
        method.setActive(checked(request, "active"));
    }

    private static boolean checked(final HttpServletRequest request, final String name) {
        final var value = value(request, name);
        return "on".equalsIgnoreCase(value) || "true".equalsIgnoreCase(value) || "yes".equalsIgnoreCase(value);
    }

    private static void populateSubmitted(final ModelAndView view, final HttpServletRequest request) {
        for (final var field : new String[] { "name", "value", "comment", "ecTransModuleName", "restrict", "resolve",
                "active" })
            view.addObject("submitted_" + field, switch (field) {
            case "restrict", "resolve", "active" -> checked(request, field) ? "on" : "";
            default -> value(request, field);
            });
        view.addObject("methodSubmitted", true);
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
