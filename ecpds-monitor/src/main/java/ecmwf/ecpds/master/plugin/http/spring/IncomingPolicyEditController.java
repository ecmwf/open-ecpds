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

import ecmwf.common.ectrans.ECtransGroups;
import ecmwf.common.ectrans.ECtransOptions;
import ecmwf.common.text.Format;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.dao.Util;
import ecmwf.ecpds.master.plugin.http.home.transfer.DestinationHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.IncomingPolicyHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.Destination;
import ecmwf.ecpds.master.plugin.http.model.transfer.IncomingPolicy;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.util.bean.Pair;

@Controller
public class IncomingPolicyEditController {
    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager.getLogger(IncomingPolicyEditController.class);

    private final Backend backend;

    interface Backend {
        IncomingPolicy find(String id) throws ECMWFException;

        IncomingPolicy create() throws ECMWFException;

        Destination destination(String name) throws ECMWFException;

        Collection<Pair> destinations() throws ECMWFException;
    }

    @Autowired
    public IncomingPolicyEditController() {
        this(new Backend() {
            public IncomingPolicy find(final String id) throws ECMWFException {
                return IncomingPolicyHome.findByPrimaryKey(id);
            }

            public IncomingPolicy create() throws ECMWFException {
                return IncomingPolicyHome.create();
            }

            public Destination destination(final String name) throws ECMWFException {
                return DestinationHome.findByPrimaryKey(name);
            }

            public Collection<Pair> destinations() throws ECMWFException {
                return DestinationHome.findAllNamesAndComments();
            }
        });
    }

    IncomingPolicyEditController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping("/user/policy/edit/insert_form")
    public ModelAndView insertForm(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        return form(request, null, true, Map.of("id", "", "comment", "", "active", "false", "data", ""), null, false);
    }

    @GetMapping("/user/policy/edit/{operation:update_form|delete_form}/{id}")
    public ModelAndView existingForm(@PathVariable("operation") final String operation,
            @PathVariable("id") final String id, final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        final var policy = backend.find(id);
        final var values = Map.of("id", policy.getId(), "comment", value(policy.getComment()), "active",
                Boolean.toString(policy.getActive()), "data", value(policy.getData()));
        return form(request, policy, false, values, null, "delete_form".equals(operation));
    }

    @PostMapping("/user/policy/edit/insert")
    public ModelAndView insert(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        return save(null, request, response);
    }

    @PostMapping("/user/policy/edit/{operation:update|delete}/{id}")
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
        return new ModelAndView("redirect:/do/user/policy");
    }

    @PostMapping("/user/policy/edit/update/{id}/{operation:addDestination|addDestinations|deleteDestination|deleteAllDestinations}/{value}")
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
        final var policy = backend.find(id);
        if ("deleteAllDestinations".equals(operation)) {
            for (final var destination : new ArrayList<>(policy.getAssociatedDestinations()))
                policy.deleteDestination(destination);
        } else {
            var names = request.getParameterValues("destination");
            if ((names == null || names.length == 0) && !"_".equals(pathValue))
                names = "addDestinations".equals(operation) ? java.util.Arrays.stream(pathValue.split(","))
                        .map(String::trim).filter(s -> !s.isEmpty()).toArray(String[]::new)
                        : new String[] { pathValue };
            if (names == null || names.length == 0) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return null;
            }
            final var resolved = new ArrayList<Destination>();
            for (final var name : names) {
                if (name == null || name.isBlank()) {
                    response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                    return null;
                }
                resolved.add(backend.destination(name));
            }
            for (final var destination : resolved) {
                if ("deleteDestination".equals(operation))
                    policy.deleteDestination(destination);
                else
                    policy.addDestination(destination);
            }
        }
        policy.save(user(request));
        return new ModelAndView(
                "redirect:/do/user/policy/edit/update_form/" + UriUtils.encodePathSegment(id, StandardCharsets.UTF_8));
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
        final var policy = insert ? null : backend.find(id);
        final var fields = new LinkedHashMap<String, String>();
        fields.put("id", insert ? value(request.getParameter("id")).trim() : id);
        fields.put("comment", value(request.getParameter("comment")));
        fields.put("data", value(request.getParameter("data")));
        fields.put("active", Boolean.toString("true".equals(request.getParameter("active"))));
        if (request.getParameter("comment") == null || request.getParameter("data") == null
                || request.getParameter("activePresent") == null)
            return form(request, policy, insert, fields, "The form is incomplete.", false);
        if (insert && !Format.isValidId(fields.get("id"), "_."))
            return form(request, null, true, fields, "Please choose a valid Data Policy name.", false);
        final var tooLong = FieldLimits.first(
                insert ? FieldLimits.check("Name", fields.get("id"), "INCOMING_POLICY.INP_ID") : null,
                FieldLimits.check("Comment", fields.get("comment"), "INCOMING_POLICY.INP_COMMENT"));
        if (tooLong != null)
            return form(request, policy, insert, fields, tooLong, false);
        final var target = insert ? backend.create() : policy;
        target.setId(fields.get("id"));
        target.setComment(fields.get("comment"));
        target.setData(fields.get("data"));
        target.setActive(Boolean.parseBoolean(fields.get("active")));
        try {
            if (insert)
                target.insert(user(request));
            else
                target.save(user(request));
        } catch (final Exception failure) {
            LOG.warn("Data Policy save failed", failure);
            return form(request, policy, insert, fields,
                    "The Data Policy could not be saved: " + FieldLimits.rootMessage(failure), false);
        }
        return new ModelAndView(insert ? "redirect:/do/user/policy"
                : "redirect:/do/user/policy/" + UriUtils.encodePathSegment(id, StandardCharsets.UTF_8));
    }

    private ModelAndView form(final HttpServletRequest request, final IncomingPolicy policy, final boolean insert,
            final Map<String, String> fields, final String error, final boolean delete) throws ECMWFException {
        final var view = new ModelAndView("user/policy-edit");
        view.addObject("title", delete ? "Delete Data Policy" : insert ? "Create Data Policy" : "Edit Data Policy");
        view.addObject("policy", policy);
        view.addObject("policyInsert", insert);
        view.addObject("policyDelete", delete);
        view.addObject("fields", fields);
        view.addObject("policyError", error);
        view.addObject("policyCsrf", HostActionController.token(request.getSession()));
        view.addObject("completions", ECtransOptions.toString(ECtransGroups.USER));
        if (!insert && !delete) {
            final var destinations = policy.getAssociatedDestinations();
            view.addObject("destinations", destinations);
            view.addObject("destinationOptions", Util.getDestinationPairList(backend.destinations(), destinations));
        }
        return view;
    }

    private static String value(final String value) {
        return value == null ? "" : value;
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
