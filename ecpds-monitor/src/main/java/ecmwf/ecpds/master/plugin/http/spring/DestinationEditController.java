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
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.util.UriUtils;
import ecmwf.common.technical.Cnf;
import ecmwf.common.technical.StreamManager;
import ecmwf.common.text.Format;
import ecmwf.common.ectrans.ECtransGroups;
import ecmwf.common.ectrans.ECtransOptions;
import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.dao.Util;
import ecmwf.ecpds.master.plugin.http.dao.transfer.DestinationDAOHandler;
import ecmwf.ecpds.master.plugin.http.home.datafile.TransferGroupHome;
import ecmwf.ecpds.master.plugin.http.home.ecuser.EcUserHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.CountryHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.DestinationHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.HostHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.IncomingPolicyHome;
import ecmwf.ecpds.master.plugin.http.model.ecuser.EcUser;
import ecmwf.ecpds.master.plugin.http.model.transfer.Destination;
import ecmwf.ecpds.master.plugin.http.model.transfer.Host;
import ecmwf.ecpds.master.plugin.http.model.transfer.IncomingPolicy;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.util.bean.Pair;
import ecmwf.ecpds.master.transfer.DestinationOption;

@Controller
public class DestinationEditController {
    private static final String BASE = "/transfer/destination/edit";
    private static final Logger LOG = LogManager.getLogger(DestinationEditController.class);
    private final MessageSource messages;
    private final Backend backend;

    interface Backend {
        Destination find(String id) throws Exception;

        Destination create() throws Exception;

        Map<String, Object> options() throws Exception;

        void copy(User user, String source, String target, String label, boolean shared) throws Exception;

        void export(User user, String master, String source, String target, boolean shared) throws Exception;
    }

    @Autowired
    public DestinationEditController(final MessageSource messages) {
        this(messages, new Backend() {
            public Destination find(final String id) throws Exception {
                return new DestinationDAOHandler().findByPrimaryKey(id, false);
            }

            public Destination create() throws Exception {
                return DestinationHome.create();
            }

            public Map<String, Object> options() throws Exception {
                final Map<String, Object> result = new LinkedHashMap<>();
                result.put("groups", TransferGroupHome.findAll());
                result.put("countries", CountryHome.findAll());
                result.put("users", EcUserHome.findAll());
                result.put("policies", IncomingPolicyHome.findAll());
                result.put("hosts", HostHome.findAll());
                result.put("destinations",
                        Util.getDestinationPairList(DestinationHome.findAllNamesAndComments(), List.of()));
                final var masters = new ArrayList<Pair>();
                for (final var entry : Cnf.listAt("DestinationActionForm", "masterURLs")) {
                    final var parts = entry.split("=", 2);
                    masters.add(new Pair(parts[0], parts.length > 1 ? parts[1] : parts[0]));
                }
                result.put("masters", masters);
                result.put("filters", List.of(StreamManager.modes));
                result.put("types", typeOptions());
                result.put("hostFailures", DestinationOption.onHostFailure);
                result.put("targetExists", DestinationOption.ifTargetExist);
                result.put("spoolPolicies", DestinationOption.deleteFromSpool);
                return result;
            }

            public void copy(final User user, final String source, final String target, final String label,
                    final boolean shared) throws Exception {
                MasterManager.getMI().copyDestination(Util.getECpdsSessionFromObject(user), source, target, label,
                        shared);
            }

            public void export(final User user, final String master, final String source, final String target,
                    final boolean shared) throws Exception {
                MasterManager.getMI().exportDestination(Util.getECpdsSessionFromObject(user), master, source, target,
                        shared);
            }
        });
    }

    DestinationEditController(final MessageSource messages, final Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    static List<Pair> typeOptions() {
        return DestinationOption.getTypes(false).stream()
                .map(entry -> new Pair(String.valueOf(entry.getKey()), entry.getValue())).toList();
    }

    @GetMapping(BASE + "/insert_form")
    public ModelAndView insertForm(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = authorize(null, request, response);
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        return form(request, null, DestinationEditorValues.defaults(user(request)), null);
    }

    @GetMapping(BASE + "/update_form/{id}")
    public ModelAndView updateForm(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var auth = authorize(id, request, response);
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        try {
            final var destination = backend.find(id);
            return form(request, destination, DestinationEditorValues.from(destination), null);
        } catch (final Exception e) {
            throw new ECMWFException("Unable to load destination", e);
        }
    }

    @PostMapping(BASE + "/insert")
    public ModelAndView insert(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        return save(null, request, response);
    }

    @PostMapping(BASE + "/update/{id}")
    public ModelAndView update(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        return save(id, request, response);
    }

    private ModelAndView save(final String id, final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = authorize(id, request, response);
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        if (!HostActionController.validToken(request)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        final var action = id == null ? value(request, "actionRequested") : "update";
        try {
            if (id == null && ("copy".equals(action) || "export".equals(action))) {
                final var source = value(request, "copy".equals(action) ? "fromDestination" : "sourceDestination");
                if (!DestinationSelectionController.canRead(source, request, messages)) {
                    response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                    return null;
                }
                if ("copy".equals(action)) {
                    final var target = value(request, "toDestination");
                    if (!Format.isValidId(target, "-_"))
                        return form(request, null, DestinationEditorValues.defaults(user(request)),
                                "Choose a valid destination name containing only letters, digits, underscores or hyphens.");
                    final var copyTooLong = FieldLimits.check("Destination name", target, "DESTINATION.DES_NAME");
                    if (copyTooLong != null)
                        return form(request, null, DestinationEditorValues.defaults(user(request)), copyTooLong);
                    try {
                        backend.copy(user(request), source, target, value(request, "label"),
                                checked(value(request, "copySharedHost")));
                    } catch (final Exception failure) {
                        LOG.warn("Destination copy failed", failure);
                        return form(request, null, DestinationEditorValues.defaults(user(request)),
                                "Could not confirm the copy. Check the destination before retrying.");
                    }
                    return redirect(target);
                }
                final var master = value(request, "master");
                @SuppressWarnings("unchecked")
                final var masters = (Collection<Pair>) backend.options().get("masters");
                if (masters.stream().noneMatch(entry -> master.equals(entry.getName()))) {
                    response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                    return null;
                }
                final var exportName = value(request, "exportToName");
                if (!exportName.isBlank() && !Format.isValidId(exportName, "-_"))
                    return form(request, null, DestinationEditorValues.defaults(user(request)),
                            "Choose a valid remote destination name containing only letters, digits, underscores or hyphens.");
                final var exportTooLong = FieldLimits.check("Remote destination name", exportName,
                        "DESTINATION.DES_NAME");
                if (exportTooLong != null)
                    return form(request, null, DestinationEditorValues.defaults(user(request)), exportTooLong);
                try {
                    backend.export(user(request), master, source, exportName,
                            checked(value(request, "copySourceSharedHost")));
                } catch (final Exception failure) {
                    LOG.warn("Destination export failed", failure);
                    return form(request, null, DestinationEditorValues.defaults(user(request)),
                            "Could not confirm the export. Check the remote destination before retrying.");
                }
                return redirect(source);
            }
            if (id == null && !"create".equals(action)) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return null;
            }
            final Map<String, String> fields = new LinkedHashMap<>();
            boolean incomplete = false;
            for (final var field : DestinationEditorValues.FIELDS) {
                final var submitted = request.getParameter(field);
                if (submitted == null && !DestinationEditorValues.CHECKBOXES.contains(field)
                        && !(id != null && "name".equals(field)))
                    incomplete = true;
                fields.put(field, submitted == null ? "" : submitted);
            }
            final var name = id == null ? fields.get("name") : id;
            fields.put("name", name);
            final var destination = id == null ? null : backend.find(id);
            if (incomplete)
                return form(request, destination, fields, "The form is incomplete; no changes were saved.");
            if (id == null && !Format.isValidId(name, "-_"))
                return form(request, destination, fields,
                        "Choose a valid destination name containing only letters, digits, underscores or hyphens.");
            final var tooLong = FieldLimits.first(FieldLimits.check("Destination name", id == null ? name : null,
                    "DESTINATION.DES_NAME"), FieldLimits.check("Email", fields.get("userMail"),
                            "DESTINATION.DES_USER_MAIL"), FieldLimits.check("Date format", fields.get("dateFormat"),
                                    "DESTINATION.DES_DATE_FORMAT"));
            if (tooLong != null)
                return form(request, destination, fields, tooLong);
            final var error = DestinationEditorValues.validate(fields);
            if (error != null)
                return form(request, destination, fields, error);
            final var references = backend.options();
            final var referenceError = DestinationEditorValues.validateReferences(fields,
                    ((Collection<?>) references.get("groups")).stream()
                            .map(item -> ((ecmwf.ecpds.master.plugin.http.model.datafile.TransferGroup) item).getName())
                            .toList(),
                    ((Collection<?>) references.get("countries")).stream()
                            .map(item -> ((ecmwf.ecpds.master.plugin.http.model.transfer.Country) item).getIso())
                            .toList(),
                    ((Collection<?>) references.get("users")).stream().map(item -> ((EcUser) item).getName())
                            .toList());
            if (referenceError != null)
                return form(request, destination, fields, referenceError);
            final var sourceError = DestinationEditorValues.validateSourceHost(fields, sourceHostNames(references));
            if (sourceError != null)
                return form(request, destination, fields, sourceError);
            final var target = destination == null ? backend.create() : destination;
            DestinationEditorValues.apply(target, name, fields);
            try {
                if (id == null)
                    target.insert(user(request));
                else
                    target.save(user(request));
            } catch (final Exception failure) {
                LOG.warn("Destination save failed", failure);
                return form(request, destination, fields, "The destination could not be saved: " + FieldLimits.rootMessage(failure)
                        + ". Check the destination before retrying.");
            }
            return id == null ? redirect(name) : new ModelAndView(
                    "redirect:/do/transfer/destination/" + UriUtils.encodePathSegment(name, StandardCharsets.UTF_8));
        } catch (final Exception e) {
            throw new ECMWFException("Unable to save destination", e);
        }
    }

    private static List<String> sourceHostNames(final Map<String, Object> options) {
        return ((Collection<?>) options.getOrDefault("hosts", List.of())).stream().map(Host.class::cast)
                .filter(host -> "Source".equals(host.getType())).map(Host::getName).toList();
    }

    private ModelAndView form(final HttpServletRequest request, final Destination destination,
            final Map<String, String> fields, final String error) throws ECMWFException {
        try {
            final var view = new ModelAndView("transfer/destination-edit");
            final var options = new LinkedHashMap<>(backend.options());
            if (destination == null && error == null)
                DestinationEditorValues.forgetUnknownSourceHost(fields, sourceHostNames(options));
            @SuppressWarnings("unchecked")
            final var destinations = (Collection<Pair>) options.get("destinations");
            if (destinations != null)
                options.put("destinations", destinations.stream().filter(pair -> DestinationSelectionController
                        .canRead(String.valueOf(pair.getName()), request, messages)).toList());
            view.addAllObjects(options);
            view.addObject("title", destination == null ? "New Destination" : "Edit Destination");
            view.addObject("destination", destination);
            view.addObject("fields", fields);
            view.addObject("editError", error);
            view.addObject("csrf", HostActionController.token(request.getSession()));
            final var aliases = destination == null ? List.<Destination> of() : destination.getAliases();
            final var aliasCompletions = ECtransOptions.toString(ECtransOptions.DESTINATION_ALIAS_PATTERN,
                    aliases.stream().map(Destination::getName).toList());
            view.addObject("completions", aliasCompletions + (aliasCompletions.isEmpty() ? "" : ",\n")
                    + ECtransOptions.toString(ECtransGroups.DESTINATION));
            if (destination != null) {
                final var associatedHosts = destination.getHostsAndPriorities();
                final var associatedUsers = destination.getAssociatedEcUsers();
                final var associatedPolicies = destination.getAssociatedIncomingPolicies();
                view.addObject("associatedHosts", associatedHosts);
                view.addObject("associatedUsers", associatedUsers);
                view.addObject("associatedPolicies", associatedPolicies);
                view.addObject("associatedAliases", aliases);
                view.addObject("metadataFiles", destination.getMetaData());
                final var hostNames = associatedHosts.stream().map(pair -> ((Host) pair.getName()).getName())
                        .collect(java.util.stream.Collectors.toSet());
                final var userNames = associatedUsers.stream().map(EcUser::getId)
                        .collect(java.util.stream.Collectors.toSet());
                final var policyNames = associatedPolicies.stream().map(IncomingPolicy::getId)
                        .collect(java.util.stream.Collectors.toSet());
                final var aliasNames = aliases.stream().map(Destination::getName)
                        .collect(java.util.stream.Collectors.toSet());
                @SuppressWarnings("unchecked")
                final var hosts = (Collection<Host>) options.getOrDefault("hosts", List.of());
                @SuppressWarnings("unchecked")
                final var users = (Collection<EcUser>) options.getOrDefault("users", List.of());
                @SuppressWarnings("unchecked")
                final var policies = (Collection<IncomingPolicy>) options.getOrDefault("policies", List.of());
                @SuppressWarnings("unchecked")
                final var availableDestinations = (Collection<Pair>) options.getOrDefault("destinations", List.of());
                view.addObject("hostChoices",
                        hosts.stream().filter(host -> !hostNames.contains(host.getName())).toList());
                view.addObject("userChoices",
                        users.stream().filter(user -> !userNames.contains(user.getId())).toList());
                view.addObject("policyChoices",
                        policies.stream().filter(policy -> !policyNames.contains(policy.getId())).toList());
                view.addObject("aliasChoices", availableDestinations.stream().filter(
                        pair -> !destination.getName().equals(pair.getName()) && !aliasNames.contains(pair.getName()))
                        .toList());
            }
            return view;
        } catch (final Exception e) {
            throw new ECMWFException("Unable to load destination editor", e);
        }
    }

    private MonitorAuthorization.Result authorize(final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return auth;
        response.setHeader("Cache-Control", "no-store");
        if (id != null && !DestinationSelectionController.canRead(id, request, messages)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return MonitorAuthorization.Result.UNAUTHORIZED;
        }
        return auth;
    }

    private static String value(final HttpServletRequest request, final String name) {
        final var value = request.getParameter(name);
        return value == null ? "" : value;
    }

    private static boolean checked(final String value) {
        return "on".equalsIgnoreCase(value) || "true".equalsIgnoreCase(value) || "yes".equalsIgnoreCase(value);
    }

    private static User user(final HttpServletRequest request) {
        return (User) request.getSession().getAttribute(User.SESSION_KEY);
    }

    private static ModelAndView redirect(final String id) {
        return new ModelAndView("redirect:/do/transfer/destination/edit/update_form/"
                + UriUtils.encodePathSegment(id, StandardCharsets.UTF_8));
    }

    private static ModelAndView denial(final MonitorAuthorization.Result auth) {
        return switch (auth) {
        case LOGIN -> new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
        case UNAUTHORIZED, ALLOWED -> null;
        };
    }
}
