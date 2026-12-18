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

import ecmwf.common.text.Format;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.home.datafile.TransferGroupHome;
import ecmwf.ecpds.master.plugin.http.home.datafile.TransferServerHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.HostHome;
import ecmwf.ecpds.master.plugin.http.model.datafile.TransferGroup;
import ecmwf.ecpds.master.plugin.http.model.datafile.TransferServer;
import ecmwf.ecpds.master.plugin.http.model.transfer.Host;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.transfer.HostOption;

@Controller
public class MoverEditController {
    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager.getLogger(MoverEditController.class);

    private static final String BASE = "/datafile/transferserver/edit";
    private final Backend backend;

    interface Backend {
        TransferServer find(String id) throws ECMWFException;

        TransferServer create() throws ECMWFException;

        Collection<TransferGroup> groups() throws ECMWFException;

        Collection<Host> hosts() throws ECMWFException;
    }

    @Autowired
    public MoverEditController() {
        this(new Backend() {
            public TransferServer find(final String id) throws ECMWFException {
                return TransferServerHome.findByPrimaryKey(id);
            }

            public TransferServer create() throws ECMWFException {
                return TransferServerHome.create();
            }

            public Collection<TransferGroup> groups() throws ECMWFException {
                return TransferGroupHome.findAll();
            }

            public Collection<Host> hosts() throws ECMWFException {
                return HostHome.findAll();
            }
        });
    }

    MoverEditController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping(BASE + "/insert_form")
    public ModelAndView insertForm(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        final var values = new LinkedHashMap<String, String>();
        values.put("transferGroupName", request.getParameter("transferGroupName"));
        return form(request, null, true, false, values, null);
    }

    @GetMapping(BASE + "/{operation:update_form|delete_form}/{id}")
    public ModelAndView existingForm(@PathVariable("operation") final String operation,
            @PathVariable("id") final String id, final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        final var mover = backend.find(id);
        return form(request, mover, false, "delete_form".equals(operation), fields(mover), null);
    }

    @PostMapping(BASE + "/insert")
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
        final var values = submitted(request);
        final var error = complete(request, true) ? validate(values, true) : "The form is incomplete.";
        if (error != null)
            return form(request, null, true, false, values, error);
        final var mover = backend.create();
        populate(mover, values);
        try {
            mover.insert(user(request));
        } catch (final Exception failure) {
            LOG.warn("Data Mover save failed", failure);
            return form(request, null, true, false, values,
                    "The Data Mover could not be saved: " + FieldLimits.rootMessage(failure));
        }
        return new ModelAndView("redirect:/do/datafile/transferserver");
    }

    @PostMapping(BASE + "/{operation:update|delete}/{id}")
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
        final var mover = backend.find(id);
        if ("delete".equals(operation)) {
            mover.delete(user(request));
            return new ModelAndView("redirect:/do/datafile/transferserver");
        }
        final var values = submitted(request);
        values.put("name", mover.getName());
        final var error = complete(request, false) ? validate(values, false) : "The form is incomplete.";
        if (error != null)
            return form(request, mover, false, false, values, error);
        populate(mover, values);
        try {
            mover.save(user(request));
        } catch (final Exception failure) {
            LOG.warn("Data Mover save failed", failure);
            return form(request, mover, false, false, values,
                    "The Data Mover could not be saved: " + FieldLimits.rootMessage(failure));
        }
        return new ModelAndView(
                "redirect:/do/datafile/transferserver/" + UriUtils.encodePathSegment(id, StandardCharsets.UTF_8));
    }

    private ModelAndView form(final HttpServletRequest request, final TransferServer mover, final boolean insert,
            final boolean delete, final Map<String, String> values, final String error) throws ECMWFException {
        final var view = new ModelAndView("datafile/mover-edit");
        view.addObject("title", delete ? "Delete Data Mover" : insert ? "Create Data Mover" : "Edit Data Mover");
        view.addObject("mover", mover);
        view.addObject("moverInsert", insert);
        view.addObject("moverDelete", delete);
        view.addObject("fields", values);
        view.addObject("moverError", error);
        view.addObject("moverCsrf", HostActionController.token(request.getSession()));
        if (!delete) {
            view.addObject("groups", backend.groups());
            view.addObject("replicationHosts",
                    backend.hosts().stream().filter(host -> HostOption.REPLICATION.equals(host.getType())).toList());
        }
        return view;
    }

    private static Map<String, String> fields(final TransferServer mover) {
        final var values = new LinkedHashMap<String, String>();
        values.put("name", mover.getName());
        values.put("host", mover.getHost());
        values.put("port", Integer.toString(mover.getPort()));
        values.put("transferGroupName", mover.getTransferGroupName());
        values.put("hostForReplicationName", mover.getHostForReplicationName());
        values.put("active", mover.getActive() ? "on" : "");
        values.put("check", mover.getCheck() ? "on" : "");
        values.put("replicate", mover.getReplicate() ? "on" : "");
        return values;
    }

    private static Map<String, String> submitted(final HttpServletRequest request) {
        final var values = new LinkedHashMap<String, String>();
        for (final var field : new String[] { "name", "host", "port", "transferGroupName", "hostForReplicationName",
                "active", "check", "replicate" }) {
            final var value = request.getParameter(field);
            values.put(field, value == null ? "" : value);
        }
        return values;
    }

    private static String validate(final Map<String, String> values, final boolean insert) {
        if (insert) {
            final var tooLong = FieldLimits.check("Name", values.get("name"), "TRANSFER_SERVER.TRS_NAME");
            if (tooLong != null)
                return tooLong;
        }
        if (insert && !Format.isValidId(values.get("name"), "-_"))
            return "Please choose a valid non-empty Data Mover name (only letters, digits, '_' and '-' are allowed).";
        try {
            final int port = Integer.parseInt(values.get("port"));
            if (port < 1 || port > 65535)
                return "Please enter a port between 1 and 65535.";
        } catch (final NumberFormatException e) {
            return "Please enter a port between 1 and 65535.";
        }
        return null;
    }

    private static boolean complete(final HttpServletRequest request, final boolean insert) {
        if (insert && request.getParameter("name") == null)
            return false;
        for (final var field : new String[] { "host", "port", "transferGroupName", "hostForReplicationName" })
            if (request.getParameter(field) == null)
                return false;
        return true;
    }

    private static void populate(final TransferServer mover, final Map<String, String> values) {
        mover.setName(values.get("name"));
        mover.setHost(values.get("host"));
        mover.setPort(Integer.parseInt(values.get("port")));
        mover.setTransferGroupName(values.get("transferGroupName"));
        mover.setHostForReplicationName(values.get("hostForReplicationName"));
        mover.setActive(checked(values.get("active")));
        mover.setCheck(checked(values.get("check")));
        mover.setReplicate(checked(values.get("replicate")));
    }

    private static boolean checked(final String value) {
        return "on".equalsIgnoreCase(value) || "true".equalsIgnoreCase(value) || "yes".equalsIgnoreCase(value);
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
