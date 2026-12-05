// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.master.plugin.http.spring.admin;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.LogManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;

import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.OperationalEventRouting;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.spring.MonitorAuthorization;

/** Administrator-only, independently selectable operational event outputs. */
@Controller
public class OperationalEventRoutingController {
    private static final String PATH = "/admin/eventrouting";
    private static final String VIEW = "admin/eventrouting";
    private static final String TOKEN = OperationalEventRoutingController.class.getName() + ".csrf";
    private final Backend backend;

    interface Backend {
        Map<String, String> load() throws Exception;

        void save(String settings) throws Exception;

        void reset() throws Exception;
    }

    @Autowired
    public OperationalEventRoutingController() {
        this(new Backend() {
            public Map<String, String> load() throws Exception {
                return MasterManager.getDB().getMonitorConfigGroup(OperationalEventRouting.GROUP);
            }

            public void save(String settings) throws Exception {
                MasterManager.getDB().setMonitorConfigValue(OperationalEventRouting.GROUP, OperationalEventRouting.KEY,
                        settings);
            }

            public void reset() throws Exception {
                MasterManager.getDB().deleteMonitorConfigValue(OperationalEventRouting.GROUP,
                        OperationalEventRouting.KEY);
            }
        });
    }

    OperationalEventRoutingController(Backend backend) {
        this.backend = backend;
    }

    @GetMapping(PATH)
    public String page(HttpServletRequest request, HttpServletResponse response, Model model) throws ECMWFException {
        return handle(request, response, model, false);
    }

    @PostMapping(PATH)
    public String save(HttpServletRequest request, HttpServletResponse response, Model model) throws ECMWFException {
        return handle(request, response, model, true);
    }

    private String handle(HttpServletRequest request, HttpServletResponse response, Model model, boolean post)
            throws ECMWFException {
        switch (MonitorAuthorization.check(request, response, PATH,
                (user, path) -> user.hasAccess(path) && user.hasAccess("/do/admin/"))) {
        case LOGIN:
            return "forward:/do/login";
        case LOGIN_NOAUTO:
            return "forward:/do/login?auto=false";
        case UNAUTHORIZED:
            return null;
        case ALLOWED:
            break;
        default:
            throw new IllegalStateException("Unknown authorization result");
        }
        response.setHeader("Cache-Control", "no-store");
        var session = request.getSession();
        final String token;
        synchronized (session) {
            if (!(session.getAttribute(TOKEN) instanceof String))
                session.setAttribute(TOKEN, UUID.randomUUID().toString());
            token = (String) session.getAttribute(TOKEN);
        }
        model.addAttribute("title", "Operational Event Routing");
        model.addAttribute("routingCsrf", token);
        if (post) {
            if (!token.equals(request.getParameter("csrf")) || request.getParameterValues("csrf").length != 1) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                model.addAttribute("routingError", "Invalid form token. Reload the page before saving.");
            } else {
                try {
                    var operation = request.getParameter("operation");
                    if ("reset".equals(operation))
                        backend.reset();
                    else if ("save".equals(operation))
                        backend.save(OperationalEventRouting.serialize(submitted(request)));
                    else
                        throw new IllegalArgumentException("Unknown event routing action");
                    LogManager.getLogger(getClass()).info("Operational event routing {} by {}", operation,
                            ((User) session.getAttribute(User.SESSION_KEY)).getUid());
                    model.addAttribute("routingSuccess", "Event routing saved. Changes apply to newly emitted events.");
                } catch (IllegalArgumentException e) {
                    response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                    model.addAttribute("routingError", e.getMessage());
                } catch (Exception e) {
                    LogManager.getLogger(getClass()).error("Unable to save operational event routing", e);
                    response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
                    model.addAttribute("routingError", "Unable to save event routing. Check the Master logs.");
                }
            }
        }
        try {
            var config = backend.load();
            var settings = OperationalEventRouting.parse(config.get(OperationalEventRouting.KEY));
            var rows = new ArrayList<Map<String, Object>>();
            for (var category : OperationalEventRouting.CATEGORIES) {
                var row = new LinkedHashMap<String, Object>();
                row.put("code", category.code());
                row.put("name", category.name());
                row.put("description", category.description());
                for (var channel : OperationalEventRouting.CHANNELS)
                    row.put(channel, OperationalEventRouting.enabled(settings, category.code(), channel));
                rows.add(row);
            }
            model.addAttribute("routingRows", rows);
            model.addAttribute("splunkActive", "true".equals(config.get("_splunkActive")));
            model.addAttribute("openTelemetryConfigured", "true".equals(config.get("_openTelemetryConfigured")));
            model.addAttribute("collectionPaused", "true".equals(config.get("_collectionPaused")));
            model.addAttribute("routingLoaded", true);
        } catch (Exception e) {
            LogManager.getLogger(getClass()).error("Unable to load operational event routing", e);
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            model.addAttribute("routingError",
                    "Unable to load event routing. No changes can be made; check the Master logs.");
        }
        return VIEW;
    }

    private static Map<String, Boolean> submitted(HttpServletRequest request) {
        var settings = new LinkedHashMap<String, Boolean>();
        var expected = OperationalEventRouting.defaults();
        for (var name : request.getParameterMap().keySet())
            if (name.startsWith("route.") && !expected.containsKey(name.substring(6)))
                throw new IllegalArgumentException("Unknown event category or output channel");
        for (var category : OperationalEventRouting.CATEGORIES) {
            var marker = request.getParameterValues("present." + category.code());
            if (marker == null || marker.length != 1 || !"1".equals(marker[0]))
                throw new IllegalArgumentException("Incomplete form. Reload the page before saving.");
            for (var channel : OperationalEventRouting.CHANNELS) {
                var key = category.code() + "." + channel;
                var values = request.getParameterValues("route." + key);
                if (values != null && (values.length != 1 || !"on".equals(values[0])))
                    throw new IllegalArgumentException("Invalid event routing switch");
                settings.put(key, values != null);
            }
        }
        return settings;
    }
}
