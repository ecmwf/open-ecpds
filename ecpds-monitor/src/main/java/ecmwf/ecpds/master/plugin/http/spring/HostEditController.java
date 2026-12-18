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
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.util.UriUtils;

import com.fasterxml.jackson.databind.ObjectMapper;

import ecmwf.common.ectrans.ECtransGroups;
import ecmwf.common.ectrans.ECtransOptions;
import ecmwf.common.technical.Cnf;
import ecmwf.common.technical.StreamManager;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.home.datafile.TransferGroupHome;
import ecmwf.ecpds.master.plugin.http.home.ecuser.EcUserHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.EcTransModuleHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.HostHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.TransferMethodHome;
import ecmwf.ecpds.master.plugin.http.model.datafile.TransferGroup;
import ecmwf.ecpds.master.plugin.http.model.ecuser.EcUser;
import ecmwf.ecpds.master.plugin.http.model.transfer.Host;
import ecmwf.ecpds.master.plugin.http.model.transfer.TransferMethod;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.services.transfer.HostEditorData;
import ecmwf.ecpds.master.plugin.http.services.transfer.HostPropertyValidation;
import ecmwf.ecpds.master.plugin.http.util.bean.Pair;
import ecmwf.ecpds.master.transfer.HostOption;

@Controller
public class HostEditController {
    private static final Logger LOG = LogManager.getLogger(HostEditController.class);
    private static final String BASE = "/transfer/host/edit";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String[] FIELDS = { "nickName", "comment", "host", "login", "passwd", "dir", "properties",
            "javascript", "networkCode", "transferGroup", "transferMethod", "filterName", "maxConnections",
            "retryCount", "retryFrequency", "latitude", "longitude", "checkFrequency", "acquisitionFrequency",
            "checkFilename", "owner", "userMail", "active", "automaticLocation", "check", "notifyOnce", "mailOnSuccess",
            "mailOnError", "type" };
    private static final Set<String> CHECKBOXES = Set.of("active", "automaticLocation", "check", "notifyOnce",
            "mailOnSuccess", "mailOnError");

    interface Backend {
        Host find(String id) throws ECMWFException;

        Host create() throws ECMWFException;

        Collection<TransferMethod> methods() throws ECMWFException;

        Collection<TransferGroup> groups() throws ECMWFException;

        Collection<EcUser> users() throws ECMWFException;

        EcUser user(String id) throws ECMWFException;

        Collection<String> modules() throws ECMWFException;
    }

    private final Backend backend;

    @Autowired
    public HostEditController() {
        this(new Backend() {
            public Host find(final String id) throws ECMWFException {
                return HostHome.findByPrimaryKey(id);
            }

            public Host create() throws ECMWFException {
                return HostHome.create();
            }

            public Collection<TransferMethod> methods() throws ECMWFException {
                return TransferMethodHome.findAll();
            }

            public Collection<TransferGroup> groups() throws ECMWFException {
                return TransferGroupHome.findAll();
            }

            public Collection<EcUser> users() throws ECMWFException {
                return EcUserHome.findAll();
            }

            public EcUser user(final String id) throws ECMWFException {
                return EcUserHome.findByPrimaryKey(id);
            }

            public Collection<String> modules() throws ECMWFException {
                return EcTransModuleHome.findAll().stream().map(module -> module.getName()).toList();
            }
        });
    }

    HostEditController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping(BASE + "/insert_form")
    public ModelAndView insertForm(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        return form(request, null, defaults(user(request)), null);
    }

    @GetMapping(BASE + "/update_form/{id}")
    public ModelAndView updateForm(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        final var host = backend.find(id);
        return form(request, host, fields(host), null);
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

    @PostMapping(BASE + "/update/{id}/{operation:addEcUser|deleteEcUser}/{userId}")
    public ModelAndView association(@PathVariable("id") final String id,
            @PathVariable("operation") final String operation, @PathVariable("userId") final String userId,
            final HttpServletRequest request, final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        if (!HostActionController.validToken(request)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        final var host = backend.find(id);
        final var ecUser = backend.user(userId);
        if ("addEcUser".equals(operation))
            host.addAllowedUser(ecUser);
        else
            host.deleteAllowedUser(ecUser);
        host.save(user(request));
        return new ModelAndView("redirect:/do/transfer/host/edit/update_form/"
                + UriUtils.encodePathSegment(id, StandardCharsets.UTF_8));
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
        final var values = new LinkedHashMap<String, String>();
        var complete = true;
        for (final var field : FIELDS) {
            final var value = request.getParameter(field);
            if (value == null && !CHECKBOXES.contains(field) && !("type".equals(field) && id != null))
                complete = false;
            values.put(field, value == null ? "" : value);
        }
        final var host = id == null ? null : backend.find(id);
        if (host != null)
            values.put("type", host.getType());
        final var error = complete ? validate(values) : "The form is incomplete; no changes were saved.";
        if (error != null)
            return form(request, host, values, error);
        final var target = host == null ? backend.create() : host;
        populate(target, values);
        try {
            if (host == null) {
                target.insert(user(request));
                return new ModelAndView("redirect:/do/transfer/host");
            }
            target.save(user(request));
        } catch (final Exception failure) {
            LOG.warn("Host save failed", failure);
            return form(request, host, values, "The host could not be saved: " + rootMessage(failure)
                    + ". Check the host before retrying.");
        }
        return new ModelAndView("redirect:/do/transfer/host/" + UriUtils.encodePathSegment(id, StandardCharsets.UTF_8));
    }

    private ModelAndView form(final HttpServletRequest request, final Host host, final Map<String, String> fields,
            final String error) throws ECMWFException {
        final var methods = backend.methods();
        final var groups = backend.groups();
        final var users = backend.users();
        final var networks = new ArrayList<Pair>();
        for (var i = 0; i < HostOption.networkCode.length; i++)
            networks.add(new Pair(HostOption.networkCode[i], HostOption.networkName[i]));
        final var guides = new LinkedHashMap<String, String>();
        for (final var method : methods) {
            final var guide = TransferMethodController.guide(request, method.getModuleGuide());
            if (guide != null)
                guides.put(method.getName(), guide.substring(guide.lastIndexOf('/') + 1, guide.length() - 4));
        }
        try {
            final var view = new ModelAndView("transfer/host-edit");
            view.addObject("title", host == null ? "Create Host" : "Edit Host");
            view.addObject("host", host);
            view.addObject("hostInsert", host == null);
            view.addObject("fields", fields);
            view.addObject("hostError", error);
            view.addObject("hostCsrf", HostActionController.token(request.getSession()));
            view.addObject("hostTypes", HostOption.type);
            view.addObject("networks", networks);
            view.addObject("groups", groups);
            view.addObject("methods", methods);
            view.addObject("users", users);
            view.addObject("filters", StreamManager.modes);
            view.addObject("moduleNamesJson", JSON.writeValueAsString(backend.modules()));
            view.addObject("guideMapJson", JSON.writeValueAsString(guides));
            view.addObject("completions", ECtransOptions.toString(ECtransGroups.HOST));
            if (host != null) {
                host.setUser(user(request));
                view.addObject("hostPropErrors", HostPropertyValidation.hasPropertyErrors(host));
                try {
                    final var guide = TransferMethodController.guide(request,
                            host.getTransferMethod().getModuleGuide());
                    if (guide != null)
                        view.addObject("moduleGuide", guide);
                } catch (final Exception ignored) {
                }
            }
            return view;
        } catch (final Exception e) {
            throw new ECMWFException("Could not load host editor", e);
        }
    }

    private static Map<String, String> defaults(final User user) {
        final var fields = new LinkedHashMap<String, String>();
        for (final var field : FIELDS)
            fields.put(field, "");
        for (final var field : new String[] { "maxConnections", "retryCount", "retryFrequency", "checkFrequency",
                "acquisitionFrequency", "active", "automaticLocation", "check", "notifyOnce", "mailOnSuccess",
                "mailOnError" }) {
            final var fallback = switch (field) {
            case "maxConnections" -> "1";
            case "retryCount" -> "15";
            case "retryFrequency" -> "15000";
            case "checkFrequency", "acquisitionFrequency" -> "600000";
            case "active", "automaticLocation", "notifyOnce" -> "on";
            default -> "off";
            };
            fields.put(field, Cnf.at("HostActionForm", field, fallback));
        }
        fields.put("type", HostOption.type[0]);
        fields.put("latitude", "0");
        fields.put("longitude", "0");
        fields.put("properties", Cnf.valuesOf("ECtrans"));
        final var owner = user.getId();
        fields.put("owner", owner == null ? "" : owner);
        fields.put("userMail", owner == null || owner.isEmpty() ? "" : owner + "@ecmwf.int");
        return fields;
    }

    private static Map<String, String> fields(final Host host) {
        final var fields = new LinkedHashMap<String, String>();
        fields.put("nickName", host.getNickName());
        fields.put("comment", host.getComment());
        fields.put("host", host.getHost());
        fields.put("login", host.getLogin());
        fields.put("passwd", host.getPasswd());
        fields.put("dir", host.getDir());
        fields.put("properties", HostEditorData.properties(host.getData()));
        fields.put("javascript", HostEditorData.script(host.getData()));
        fields.put("networkCode", host.getNetworkCode());
        fields.put("transferGroup", host.getTransferGroupName());
        fields.put("transferMethod", host.getTransferMethodName());
        fields.put("filterName", host.getFilterName());
        fields.put("maxConnections", String.valueOf(host.getMaxConnections()));
        fields.put("retryCount", String.valueOf(host.getRetryCount()));
        fields.put("retryFrequency", String.valueOf(host.getRetryFrequency()));
        fields.put("latitude", String.valueOf(host.getLatitude() == null ? 0d : host.getLatitude()));
        fields.put("longitude", String.valueOf(host.getLongitude() == null ? 0d : host.getLongitude()));
        fields.put("checkFrequency", String.valueOf(host.getCheckFrequency()));
        fields.put("acquisitionFrequency", String.valueOf(host.getAcquisitionFrequency()));
        fields.put("checkFilename", host.getCheckFilename());
        fields.put("owner", host.getECUserName());
        fields.put("userMail", host.getUserMail());
        fields.put("active", host.getActive() ? "on" : "");
        fields.put("automaticLocation", host.getAutomaticLocation() ? "on" : "");
        fields.put("check", host.getCheck() ? "on" : "");
        fields.put("notifyOnce", host.getNotifyOnce() ? "on" : "");
        fields.put("mailOnSuccess", host.getMailOnSuccess() ? "on" : "");
        fields.put("mailOnError", host.getMailOnError() ? "on" : "");
        fields.put("type", host.getType());
        return fields;
    }

    /** The longest error message displayed in the form. */
    private static final int MAX_ERROR_LENGTH = 300;

    private static String rootMessage(final Throwable failure) {
        var cause = failure;
        while (cause.getCause() != null && cause.getCause() != cause)
            cause = cause.getCause();
        final var message = cause.getMessage();
        if (message == null || message.isBlank())
            return cause.getClass().getSimpleName();
        // A database message can carry the whole SQL statement
        return message.length() > MAX_ERROR_LENGTH ? message.substring(0, MAX_ERROR_LENGTH) + "…" : message;
    }

    private static String validate(final Map<String, String> values) {
        if (values.get("nickName").isBlank())
            return "A nickname is required.";
        if (!java.util.Arrays.asList(HostOption.type).contains(values.get("type")))
            return "Invalid host type.";
        // The longest value stored by the database for each field
        for (final var limit : new String[][] { { "nickName", "Nickname", "128" }, { "host", "Hostname/IP", "255" },
                { "login", "Login", "64" }, { "passwd", "Password", "64" }, { "checkFilename", "Check filename", "255" },
                { "userMail", "Email", "64" } }) {
            final var length = values.get(limit[0]).length();
            if (length > Integer.parseInt(limit[2]))
                return limit[1] + " is too long (" + length + " characters, at most " + limit[2]
                        + "). The host options belong in the Properties editor, not in this field.";
        }
        try {
            Integer.parseInt(values.get("maxConnections"));
            Integer.parseInt(values.get("retryCount"));
            Integer.parseInt(values.get("retryFrequency"));
            Long.parseLong(values.get("checkFrequency"));
            Long.parseLong(values.get("acquisitionFrequency"));
            if (!Double.isFinite(Double.parseDouble(values.get("latitude")))
                    || !Double.isFinite(Double.parseDouble(values.get("longitude"))))
                throw new NumberFormatException();
        } catch (final NumberFormatException e) {
            return "Enter valid numeric values for connections, retry, frequency, and coordinates.";
        }
        return null;
    }

    private static void populate(final Host host, final Map<String, String> fields) {
        host.setNickName(fields.get("nickName").trim());
        host.setComment(fields.get("comment"));
        host.setHost(fields.get("host"));
        host.setLogin(fields.get("login"));
        host.setPasswd(fields.get("passwd"));
        host.setDir(fields.get("dir"));
        host.setData(HostEditorData.combine(fields.get("properties"), fields.get("javascript"), host.getData()));
        host.setNetworkCode(fields.get("networkCode"));
        for (var i = 0; i < HostOption.networkCode.length; i++)
            if (HostOption.networkCode[i].equals(fields.get("networkCode")))
                host.setNetworkName(HostOption.networkName[i]);
        host.setTransferGroupName(fields.get("transferGroup"));
        host.setTransferMethodName(fields.get("transferMethod"));
        host.setFilterName(fields.get("filterName"));
        host.setMaxConnections(Integer.parseInt(fields.get("maxConnections")));
        host.setRetryCount(Integer.parseInt(fields.get("retryCount")));
        host.setRetryFrequency(Integer.parseInt(fields.get("retryFrequency")));
        host.setLatitude(Double.parseDouble(fields.get("latitude")));
        host.setLongitude(Double.parseDouble(fields.get("longitude")));
        host.setCheckFrequency(Long.parseLong(fields.get("checkFrequency")));
        host.setAcquisitionFrequency(Long.parseLong(fields.get("acquisitionFrequency")));
        host.setCheckFilename(fields.get("checkFilename"));
        host.setECUserName(fields.get("owner"));
        host.setUserMail(fields.get("userMail"));
        host.setActive(checked(fields.get("active")));
        host.setAutomaticLocation(checked(fields.get("automaticLocation")));
        host.setCheck(checked(fields.get("check")));
        host.setNotifyOnce(checked(fields.get("notifyOnce")));
        host.setMailOnSuccess(checked(fields.get("mailOnSuccess")));
        host.setMailOnError(checked(fields.get("mailOnError")));
        host.setType(fields.get("type"));
    }

    private static boolean checked(final String value) {
        return "on".equalsIgnoreCase(value) || "true".equalsIgnoreCase(value) || "yes".equalsIgnoreCase(value);
    }

    private static User user(final HttpServletRequest request) {
        return (User) request.getSession().getAttribute(User.SESSION_KEY);
    }

    private static ModelAndView denial(final MonitorAuthorization.Result auth) {
        return switch (auth) {
        case LOGIN -> new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
        case UNAUTHORIZED, ALLOWED -> null;
        };
    }
}
