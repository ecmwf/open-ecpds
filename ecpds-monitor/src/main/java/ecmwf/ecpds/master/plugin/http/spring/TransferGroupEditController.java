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
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.util.UriUtils;

import ecmwf.common.text.Format;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.home.datafile.TransferGroupHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.HostHome;
import ecmwf.ecpds.master.plugin.http.model.datafile.TransferGroup;
import ecmwf.ecpds.master.plugin.http.model.transfer.Host;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.transfer.HostOption;

@Controller
public class TransferGroupEditController {
    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager.getLogger(TransferGroupEditController.class);

    private static final String BASE = "/datafile/transfergroup/edit";
    private static final String TOKEN = TransferGroupEditController.class.getName() + ".csrf";
    private static final String[] FIELDS = { "name", "comment", "clusterName", "active", "replicate", "filter",
            "backup", "hostForBackupName", "minFilteringCount", "clusterWeight", "minReplicationCount", "volumeCount" };
    private final Backend backend;

    interface Backend {
        TransferGroup find(String id) throws ECMWFException;

        TransferGroup create() throws ECMWFException;

        Collection<Host> hosts() throws ECMWFException;
    }

    @Autowired
    public TransferGroupEditController() {
        this(new Backend() {
            public TransferGroup find(final String id) throws ECMWFException {
                return TransferGroupHome.findByPrimaryKey(id);
            }

            public TransferGroup create() throws ECMWFException {
                return TransferGroupHome.create();
            }

            public Collection<Host> hosts() throws ECMWFException {
                return HostHome.findAll();
            }
        });
    }

    TransferGroupEditController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping(BASE + "/insert_form")
    public ModelAndView insertForm(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        final var defaults = new LinkedHashMap<String, String>();
        defaults.put("clusterWeight", "0");
        defaults.put("minFilteringCount", "0");
        defaults.put("minReplicationCount", "0");
        defaults.put("volumeCount", "1");
        return form(request, null, true, false, defaults, null);
    }

    @GetMapping(BASE + "/{operation:update_form|delete_form}/{id}")
    public ModelAndView existingForm(@PathVariable("operation") final String operation,
            @PathVariable("id") final String id, final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        final var group = backend.find(id);
        return form(request, group, false, "delete_form".equals(operation), fields(group), null);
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
        final var values = submitted(request);
        final var error = validate(values, true);
        if (error != null)
            return form(request, null, true, false, values, error);
        final var group = backend.create();
        populate(group, values, values.get("name"));
        try {
            group.insert(user(request));
        } catch (final Exception failure) {
            LOG.warn("Transfer Group save failed", failure);
            return form(request, null, true, false, values,
                    "The Transfer Group could not be saved: " + FieldLimits.rootMessage(failure));
        }
        return new ModelAndView("redirect:/do/datafile/transfergroup");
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
        final var group = backend.find(id);
        if ("delete".equals(operation)) {
            if (!group.getTransferServers().isEmpty())
                return form(request, group, false, true, Map.of(),
                        "Remove the Data Movers before deleting this Transfer Group.");
            group.delete(user(request));
            return new ModelAndView("redirect:/do/datafile/transfergroup");
        }
        final var values = submitted(request);
        values.put("name", group.getName());
        final var error = validate(values, false);
        if (error != null)
            return form(request, group, false, false, values, error);
        populate(group, values, group.getName());
        try {
            group.save(user(request));
        } catch (final Exception failure) {
            LOG.warn("Transfer Group save failed", failure);
            return form(request, group, false, false, values,
                    "The Transfer Group could not be saved: " + FieldLimits.rootMessage(failure));
        }
        return new ModelAndView(
                "redirect:/do/datafile/transfergroup/" + UriUtils.encodePathSegment(id, StandardCharsets.UTF_8));
    }

    private ModelAndView form(final HttpServletRequest request, final TransferGroup group, final boolean insert,
            final boolean delete, final Map<String, String> fields, final String error) throws ECMWFException {
        final var view = new ModelAndView("datafile/transfergroup-edit");
        view.addObject("title",
                delete ? "Delete Transfer Group" : insert ? "Create Transfer Group" : "Edit Transfer Group");
        view.addObject("groupInsert", insert);
        view.addObject("groupDelete", delete);
        view.addObject("group", group);
        view.addObject("fields", fields);
        view.addObject("groupError", error);
        final var session = request.getSession();
        synchronized (session) {
            if (!(session.getAttribute(TOKEN) instanceof String))
                session.setAttribute(TOKEN, UUID.randomUUID().toString());
            view.addObject("groupCsrf", session.getAttribute(TOKEN));
        }
        if (!delete)
            view.addObject("backupHosts",
                    backend.hosts().stream().filter(host -> HostOption.BACKUP.equals(host.getType())).toList());
        return view;
    }

    private static Map<String, String> fields(final TransferGroup group) {
        final var values = new LinkedHashMap<String, String>();
        values.put("name", group.getName());
        values.put("comment", group.getComment());
        values.put("clusterName", group.getClusterName());
        values.put("active", group.getActive() ? "on" : "");
        values.put("replicate", group.getReplicate() ? "on" : "");
        values.put("filter", group.getFilter() ? "on" : "");
        values.put("backup", group.getBackup() ? "on" : "");
        values.put("hostForBackupName", group.getHostForBackupName());
        values.put("minFilteringCount", Integer.toString(group.getMinFilteringCount()));
        values.put("clusterWeight", Integer.toString(group.getClusterWeight()));
        values.put("minReplicationCount", Integer.toString(group.getMinReplicationCount()));
        values.put("volumeCount", Integer.toString(group.getVolumeCount()));
        return values;
    }

    private static Map<String, String> submitted(final HttpServletRequest request) {
        final var values = new LinkedHashMap<String, String>();
        for (final var field : FIELDS)
            values.put(field, switch (field) {
            case "active", "replicate", "filter", "backup" -> checked(request.getParameter(field)) ? "on" : "";
            default -> request.getParameter(field) == null ? "" : request.getParameter(field);
            });
        return values;
    }

    private static String validate(final Map<String, String> values, final boolean insert) {
        if (insert && !Format.isValidId(values.get("name"), "-_"))
            return "Please choose a valid non-empty Transfer Group name (only letters, digits, '_' and '-' are allowed).";
        final var tooLong = FieldLimits.first(
                insert ? FieldLimits.check("Name", values.get("name"), "TRANSFER_GROUP.TRG_NAME") : null,
                FieldLimits.check("Cluster name", values.get("clusterName"), "TRANSFER_GROUP.TRG_CLUSTER_NAME"));
        if (tooLong != null)
            return tooLong;
        for (final var name : new String[] { "minFilteringCount", "clusterWeight", "minReplicationCount",
                "volumeCount" })
            try {
                Integer.parseInt(values.get(name));
            } catch (final NumberFormatException e) {
                return "Please enter a valid integer for " + name + ".";
            }
        return null;
    }

    private static void populate(final TransferGroup group, final Map<String, String> values, final String name) {
        group.setName(name);
        group.setComment(values.get("comment"));
        group.setClusterName(values.get("clusterName"));
        group.setActive(checked(values.get("active")));
        group.setReplicate(checked(values.get("replicate")));
        group.setFilter(checked(values.get("filter")));
        group.setBackup(checked(values.get("backup")));
        group.setHostForBackupName(values.get("hostForBackupName"));
        group.setMinFilteringCount(Integer.parseInt(values.get("minFilteringCount")));
        group.setClusterWeight(Integer.parseInt(values.get("clusterWeight")));
        group.setMinReplicationCount(Integer.parseInt(values.get("minReplicationCount")));
        group.setVolumeCount(Integer.parseInt(values.get("volumeCount")));
    }

    private static boolean checked(final String value) {
        return "on".equalsIgnoreCase(value) || "true".equalsIgnoreCase(value) || "yes".equalsIgnoreCase(value);
    }

    private static boolean validToken(final HttpServletRequest request) {
        final var expected = request.getSession().getAttribute(TOKEN);
        final var actual = request.getParameter("csrf");
        return expected instanceof String && actual != null && actual.length() <= 128 && MessageDigest
                .isEqual(((String) expected).getBytes(StandardCharsets.UTF_8), actual.getBytes(StandardCharsets.UTF_8));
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
