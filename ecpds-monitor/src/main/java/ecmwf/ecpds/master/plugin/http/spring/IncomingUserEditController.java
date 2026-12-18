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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.LogManager;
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
import ecmwf.ecpds.master.plugin.http.dao.Util;
import ecmwf.ecpds.master.plugin.http.dao.transfer.IncomingUserBean;
import ecmwf.ecpds.master.plugin.http.home.transfer.CountryHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.DestinationHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.IncomingPolicyHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.IncomingUserHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.OperationHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.Country;
import ecmwf.ecpds.master.plugin.http.model.transfer.Destination;
import ecmwf.ecpds.master.plugin.http.model.transfer.IncomingPolicy;
import ecmwf.ecpds.master.plugin.http.model.transfer.IncomingUser;
import ecmwf.ecpds.master.plugin.http.model.transfer.Operation;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.util.bean.Pair;

@Controller
public class IncomingUserEditController {
    private static final org.apache.logging.log4j.Logger LOG = LogManager.getLogger(IncomingUserEditController.class);

    interface Backend {
        IncomingUser find(String id) throws ECMWFException;

        IncomingUser create() throws ECMWFException;

        Collection<Country> countries() throws ECMWFException;

        Collection<Pair> destinations() throws ECMWFException;

        Collection<IncomingPolicy> policies() throws ECMWFException;

        Collection<Operation> operations() throws ECMWFException;

        IncomingPolicy policy(String id) throws ECMWFException;

        Destination destination(String id) throws ECMWFException;

        Operation operation(String id) throws ECMWFException;

        Boolean externalAuth();

        void invalidate(User actor, String id);
    }

    private final Backend backend;

    @Autowired
    public IncomingUserEditController() {
        this(new Backend() {
            public IncomingUser find(final String id) throws ECMWFException {
                return IncomingUserHome.findByPrimaryKey(id);
            }

            public IncomingUser create() throws ECMWFException {
                return IncomingUserHome.create();
            }

            public Collection<Country> countries() throws ECMWFException {
                return CountryHome.findAll();
            }

            public Collection<Pair> destinations() throws ECMWFException {
                return DestinationHome.findAllNamesAndComments();
            }

            public Collection<IncomingPolicy> policies() throws ECMWFException {
                return IncomingPolicyHome.findAll();
            }

            public Collection<Operation> operations() throws ECMWFException {
                return OperationHome.findAll();
            }

            public IncomingPolicy policy(final String id) throws ECMWFException {
                return IncomingPolicyHome.findByPrimaryKey(id);
            }

            public Destination destination(final String id) throws ECMWFException {
                return DestinationHome.findByPrimaryKey(id);
            }

            public Operation operation(final String id) throws ECMWFException {
                return OperationHome.findByPrimaryKey(id);
            }

            public Boolean externalAuth() {
                try {
                    return MasterManager.getMI().isTotpActive();
                } catch (final Exception e) {
                    return null;
                }
            }

            public void invalidate(final User actor, final String id) {
                try {
                    MasterManager.getMI().invalidatePortalSessionsForUser(Util.getECpdsSessionFromObject(actor), id);
                } catch (final Exception e) {
                    LOG.warn("Could not invalidate portal sessions for user {}: {}", id, e.getMessage());
                }
            }
        });
    }

    IncomingUserEditController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping("/user/incoming/edit/insert_form")
    public ModelAndView insertForm(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        return form(request, null, true, false, defaults(), null);
    }

    @GetMapping("/user/incoming/edit/{operation:update_form|delete_form}/{id}")
    public ModelAndView existingForm(@PathVariable("operation") final String operation,
            @PathVariable("id") final String id, final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        final var incoming = backend.find(id);
        final var fields = defaults();
        fields.put("id", incoming.getId());
        fields.put("countryIso", value(incoming.getCountryIso()));
        fields.put("comment", value(incoming.getComment()));
        fields.put("active", Boolean.toString(incoming.getActive()));
        fields.put("synchronized", Boolean.toString(incoming.getIsSynchronized()));
        fields.put("data", value(incoming.getData()));
        fields.put("sshKeys", value(incoming.getAuthorizedSSHKeys()));
        fields.put("portalService",
                value(incoming.getPortalService()).isBlank() ? "standard-login" : incoming.getPortalService());
        return form(request, incoming, false, "delete_form".equals(operation), fields, null);
    }

    @PostMapping("/user/incoming/edit/insert")
    public ModelAndView insert(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        return save(null, request, response);
    }

    @PostMapping("/user/incoming/edit/{operation:update|delete}/{id}")
    public ModelAndView existing(@PathVariable("operation") final String operation, @PathVariable("id") final String id,
            final HttpServletRequest request, final HttpServletResponse response) throws ECMWFException {
        if ("update".equals(operation))
            return save(id, request, response);
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        if (!HostActionController.validToken(request)) {
            response.setStatus(403);
            return null;
        }
        backend.find(id).delete(actor(request));
        return new ModelAndView("redirect:/do/user/incoming");
    }

    @PostMapping("/user/incoming/edit/update/{id}/{operation:addPolicy|deletePolicy|addDestination|deleteDestination|addOperation|deleteOperation|addAllOperations|setReadOnlyOperations|deleteAllOperations}/{value}")
    public ModelAndView association(@PathVariable("id") final String id,
            @PathVariable("operation") final String operation, @PathVariable("value") final String pathValue,
            final HttpServletRequest request, final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        if (!HostActionController.validToken(request)) {
            response.setStatus(403);
            return null;
        }
        final var incoming = backend.find(id);
        var selected = request.getParameterValues("selected");
        if ((selected == null || selected.length == 0) && !"_".equals(pathValue))
            selected = new String[] { pathValue };
        if (operation.startsWith("add") && !operation.equals("addAllOperations")
                || operation.startsWith("delete") && !operation.equals("deleteAllOperations")) {
            if (selected == null || selected.length == 0) {
                response.setStatus(400);
                return null;
            }
            if (operation.endsWith("Policy")) {
                final var resolved = new ArrayList<IncomingPolicy>();
                for (final var name : selected) {
                    if (name == null || name.isBlank()) {
                        response.setStatus(400);
                        return null;
                    }
                    resolved.add(backend.policy(name));
                }
                for (final var item : resolved) {
                    if (operation.startsWith("add"))
                        incoming.addIncomingPolicy(item);
                    else
                        incoming.deleteIncomingPolicy(item);
                }
            } else if (operation.endsWith("Destination")) {
                final var resolved = new ArrayList<Destination>();
                for (final var name : selected) {
                    if (name == null || name.isBlank()) {
                        response.setStatus(400);
                        return null;
                    }
                    resolved.add(backend.destination(name));
                }
                for (final var item : resolved) {
                    if (operation.startsWith("add"))
                        incoming.addDestination(item);
                    else
                        incoming.deleteDestination(item);
                }
            } else {
                final var resolved = new ArrayList<Operation>();
                for (final var name : selected) {
                    if (name == null || name.isBlank()) {
                        response.setStatus(400);
                        return null;
                    }
                    resolved.add(backend.operation(name));
                }
                for (final var item : resolved) {
                    if (operation.startsWith("add"))
                        incoming.addOperation(item);
                    else
                        incoming.deleteOperation(item);
                }
            }
        } else {
            final var current = new ArrayList<>(incoming.getAssociatedOperations());
            final var names = current.stream().map(Operation::getName).collect(java.util.stream.Collectors.toSet());
            final var available = "deleteAllOperations".equals(operation) ? List.<Operation> of()
                    : backend.operations();
            if (!"addAllOperations".equals(operation))
                for (final var op : current)
                    if ("deleteAllOperations".equals(operation) || !OperationHome.isReadOnly(op))
                        incoming.deleteOperation(op);
            for (final var op : available)
                if (!names.contains(op.getName())
                        && ("addAllOperations".equals(operation) || OperationHome.isReadOnly(op)))
                    incoming.addOperation(op);
        }
        incoming.save(actor(request));
        return new ModelAndView("redirect:/do/user/incoming/edit/update_form/" + segment(id));
    }

    private ModelAndView save(final String id, final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        if (!HostActionController.validToken(request)) {
            response.setStatus(403);
            return null;
        }
        final boolean insert = id == null;
        final var incoming = insert ? null : backend.find(id);
        final var fields = defaults();
        fields.put("id", insert ? value(request.getParameter("id")).trim() : id);
        for (final var field : List.of("countryIso", "comment", "portalService", "data", "sshKeys", "permissionPreset"))
            fields.put(field, value(request.getParameter(field)));
        fields.put("active", Boolean.toString("true".equals(request.getParameter("active"))));
        fields.put("synchronized", Boolean.toString("true".equals(request.getParameter("synchronized"))));
        if (request.getParameter("countryIso") == null || request.getParameter("comment") == null
                || request.getParameter("portalService") == null || request.getParameter("data") == null
                || request.getParameter("sshKeys") == null || request.getParameter("activePresent") == null
                || request.getParameter("synchronizedPresent") == null)
            return form(request, incoming, insert, false, fields, "The form is incomplete.");
        if (insert && !Format.isValidId(fields.get("id"), "_."))
            return form(request, null, true, false, fields, "Please choose a valid Data User login.");
        final var tooLong = FieldLimits.first(
                insert ? FieldLimits.check("Login", fields.get("id"), "INCOMING_USER.INU_ID") : null,
                FieldLimits.check("Comment", fields.get("comment"), "INCOMING_USER.INU_COMMENT"));
        if (tooLong != null)
            return form(request, incoming, insert, false, fields, tooLong);
        if (!Set.of("standard-login", "open-access", "self-service").contains(fields.get("portalService")))
            return form(request, incoming, insert, false, fields, "Please choose a valid portal service.");
        if (insert && !Set.of("none", "all", "read-only").contains(fields.get("permissionPreset")))
            return form(request, null, true, false, fields, "Please choose valid initial permissions.");
        final var s3Action = value(request.getParameter("s3Action"));
        final var secret = value(request.getParameter("s3Secret"));
        if (!Set.of("", "replace", "disable").contains(s3Action) || insert && !s3Action.isEmpty()
                || "replace".equals(s3Action) && (secret.isBlank() || secret.length() > 128))
            return form(request, incoming, insert, false, fields, "Please choose a valid S3 signing secret action.");
        final var operations = insert && !"none".equals(fields.get("permissionPreset")) ? backend.operations()
                : List.<Operation> of();
        final var target = insert ? backend.create() : incoming;
        if (!s3Action.isEmpty() && !(target instanceof IncomingUserBean))
            throw new ECMWFException("S3 credentials are unavailable");
        target.setId(fields.get("id"));
        target.setCountryIso(fields.get("countryIso"));
        target.setComment(fields.get("comment"));
        target.setActive(Boolean.parseBoolean(fields.get("active")));
        target.setIsSynchronized(Boolean.parseBoolean(fields.get("synchronized")));
        target.setData(fields.get("data"));
        target.setAuthorizedSSHKeys(fields.get("sshKeys"));
        target.setPortalService(fields.get("portalService"));
        final var password = request.getParameter("password");
        if (password != null && !password.isEmpty())
            target.setPassword(password);
        if (!s3Action.isEmpty()) {
            final var bean = (IncomingUserBean) target;
            final var record = (ecmwf.common.database.IncomingUser) bean.getOjbImplementation();
            record.setNewS3Secret("replace".equals(s3Action) ? secret : null);
            record.setDisableS3Secret("disable".equals(s3Action));
        }
        for (final var op : operations)
            if ("all".equals(fields.get("permissionPreset")) || OperationHome.isReadOnly(op))
                target.addOperation(op);
        try {
            if (insert) {
                target.insert(actor(request));
                if (!operations.isEmpty())
                    target.save(actor(request));
                return new ModelAndView("redirect:/do/user/incoming/edit/update_form/" + segment(fields.get("id")));
            }
            target.save(actor(request));
            backend.invalidate(actor(request), id);
        } catch (final Exception failure) {
            LOG.warn("Data User save failed", failure);
            return form(request, incoming, insert, false, fields,
                    "The Data User could not be saved: " + FieldLimits.rootMessage(failure));
        }
        return new ModelAndView("redirect:/do/user/incoming/" + segment(id));
    }

    private ModelAndView form(final HttpServletRequest request, final IncomingUser incoming, final boolean insert,
            final boolean delete, final Map<String, String> fields, final String error) throws ECMWFException {
        final var view = new ModelAndView("user/incoming-edit");
        view.addObject("title", delete ? "Delete Data User" : insert ? "Create Data User" : "Edit Data User");
        view.addObject("incoming", incoming);
        view.addObject("incomingInsert", insert);
        view.addObject("incomingDelete", delete);
        view.addObject("fields", fields);
        view.addObject("incomingError", error);
        view.addObject("incomingCsrf", HostActionController.token(request.getSession()));
        view.addObject("completions", ECtransOptions.toString(ECtransGroups.USER));
        if (!delete) {
            view.addObject("countryOptions", backend.countries());
            view.addObject("authenticationProviderActive", backend.externalAuth());
            final var setup = ECtransGroups.Module.USER_PORTAL.getECtransSetup(fields.get("data"));
            view.addObject("uploadQuota", quota(setup, ECtransOptions.USER_PORTAL_MAX_UPLOAD_BYTES,
                    ECtransOptions.USER_PORTAL_UPLOAD_PERIOD));
            view.addObject("downloadQuota", quota(setup, ECtransOptions.USER_PORTAL_MAX_DOWNLOAD_BYTES,
                    ECtransOptions.USER_PORTAL_DOWNLOAD_PERIOD));
        }
        if (!insert && !delete) {
            view.addObject("canUpdateIncomingUser",
                    actor(request).hasAccess(request.getContextPath() + "/do/user/incoming/edit/update"));
            final var policies = incoming.getAssociatedIncomingPolicies();
            final var destinations = incoming.getAssociatedDestinations();
            final var operations = incoming.getAssociatedOperations();
            final var policyOptions = new ArrayList<>(backend.policies());
            policyOptions.removeAll(policies);
            final var operationOptions = new ArrayList<>(backend.operations());
            operationOptions.removeAll(operations);
            view.addObject("policies", policies);
            view.addObject("policyOptions", policyOptions);
            view.addObject("destinations", destinations);
            view.addObject("destinationOptions", Util.getDestinationPairList(backend.destinations(), destinations));
            view.addObject("operations", operations);
            view.addObject("operationOptions", operationOptions);
            if (incoming instanceof IncomingUserBean bean) {
                final var record = (ecmwf.common.database.IncomingUser) bean.getOjbImplementation();
                view.addObject("passwordSet", record.hasPassword());
                view.addObject("s3CredentialStatus", record.s3CredentialStatus());
            }
        }
        return view;
    }

    private static Map<String, String> defaults() {
        final var fields = new LinkedHashMap<String, String>();
        for (final var name : List.of("id", "countryIso", "comment", "data", "sshKeys"))
            fields.put(name, "");
        fields.put("active", "false");
        fields.put("synchronized", "false");
        fields.put("portalService", "standard-login");
        fields.put("permissionPreset", "read-only");
        return fields;
    }

    private static String quota(final ecmwf.common.ectrans.ECtransSetup setup, final ECtransOptions bytesOption,
            final ECtransOptions periodOption) {
        final var bytes = setup.getOptionalByteSize(bytesOption);
        if (bytes.isEmpty() || bytes.get().size() == 0)
            return null;
        final var period = setup.getOptionalDuration(periodOption);
        if (period.isEmpty())
            return bytes.get().toString();
        final var seconds = period.get().getSeconds();
        final var suffix = seconds % 86400 == 0 ? (seconds / 86400) + "d" : seconds % 3600 == 0 ? (seconds / 3600) + "h"
                : seconds % 60 == 0 ? (seconds / 60) + "m" : seconds + "s";
        return bytes.get() + " per " + suffix;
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
