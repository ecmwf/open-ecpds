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

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.util.HtmlUtils;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import ecmwf.common.database.PortalSubscriber;
import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.dao.Util;
import ecmwf.ecpds.master.plugin.http.home.transfer.IncomingUserHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.IncomingUser;
import ecmwf.ecpds.master.plugin.http.model.users.User;

@Controller
public class PortalSubscribersController {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .withZone(ZoneOffset.UTC);

    interface Backend {
        IncomingUser find(String id) throws Exception;

        List<PortalSubscriber> list(User actor, String id) throws Exception;

        String insert(User actor, String id, String email, String name, String iso) throws Exception;

        void update(User actor, PortalSubscriber subscriber, boolean active) throws Exception;

        void delete(User actor, PortalSubscriber subscriber) throws Exception;
    }

    private final Backend backend;

    @Autowired
    public PortalSubscribersController() {
        this(new Backend() {
            public IncomingUser find(final String id) throws Exception {
                return IncomingUserHome.findByPrimaryKey(id);
            }

            public List<PortalSubscriber> list(final User actor, final String id) throws Exception {
                return MasterManager.getMI().getPortalSubscribersByUser(Util.getECpdsSessionFromObject(actor), id);
            }

            public String insert(final User actor, final String id, final String email, final String name,
                    final String iso) throws Exception {
                return MasterManager.getMI().insertPortalSubscriber(Util.getECpdsSessionFromObject(actor), id, email,
                        name, iso);
            }

            public void update(final User actor, final PortalSubscriber subscriber, final boolean active)
                    throws Exception {
                final var session = Util.getECpdsSessionFromObject(actor);
                subscriber.setPsbActive(active);
                if (active) {
                    subscriber.setPsbVerifyToken(null);
                    MasterManager.getMI().approvePortalSubscriber(session, subscriber);
                } else {
                    MasterManager.getMI().updatePortalSubscriber(session, subscriber);
                }
            }

            public void delete(final User actor, final PortalSubscriber subscriber) throws Exception {
                MasterManager.getMI().removePortalSubscriber(Util.getECpdsSessionFromObject(actor), subscriber);
            }
        });
    }

    PortalSubscribersController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping("/user/incoming/subscribers/{id}")
    public ModelAndView page(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws Exception {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        final var result = new ModelAndView("user/portal-subscribers");
        result.addObject("title", "Portal Subscribers");
        result.addObject("incoming", backend.find(id));
        result.addObject("subscriberCsrf", HostActionController.token(request.getSession()));
        result.addObject("canCreateSubscriber", actor(request)
                .hasAccess(request.getContextPath() + "/do/user/incoming/subscribers/" + id + "/edit/insert"));
        return result;
    }

    @GetMapping("/user/incoming/subscribers/{id}/list")
    public ModelAndView list(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        final var result = JSON.createObjectNode();
        result.put("draw", integer(request.getParameter("draw"), 1));
        final var rows = result.putArray("data");
        try {
            final var actor = actor(request);
            final var all = backend.list(actor, id);
            final var filtered = new ArrayList<>(all);
            final var status = request.getParameter("status");
            if (status != null && !status.isBlank())
                filtered.removeIf(s -> !matches(s, status));
            var search = request.getParameter("search[value]");
            if (search == null || search.isBlank())
                search = request.getParameter("search");
            if (search != null && !search.isBlank()) {
                final var value = search.toLowerCase(Locale.ROOT);
                filtered.removeIf(s -> !contains(s.getPsbEmail(), value) && !contains(s.getPsbName(), value));
            }
            final var prefix = request.getContextPath() + "/do/user/incoming/subscribers/" + id + "/edit/";
            final boolean canEdit = actor.hasAccess(prefix + "activate");
            final boolean canDelete = actor.hasAccess(prefix + "delete");
            result.put("recordsTotal", all.size());
            result.put("recordsFiltered", filtered.size());
            for (final var sub : filtered) {
                final var row = rows.addArray();
                row.add(escape(sub.getPsbEmail()));
                row.add(escape(sub.getPsbName()));
                final var iso = sub.getPsbIso();
                row.add(iso == null || iso.isBlank() ? ""
                        : "<span class=\"fi fi-" + escape(iso.toLowerCase(Locale.ROOT)) + "\" title=\""
                                + escape(iso.toUpperCase(Locale.ROOT)) + "\"></span>");
                row.add(statusBadge(sub));
                final var time = sub.getPsbCreatedTime();
                row.add(time == null || time == 0 ? "" : DATE.format(Instant.ofEpochMilli(time)));
                row.add(actions(sub, canEdit, canDelete));
                row.add(sortStatus(sub));
                row.add(time == null ? 0L : time);
            }
        } catch (final Exception e) {
            rows.removeAll();
            result.put("recordsTotal", 0);
            result.put("recordsFiltered", 0);
            result.put("error", QueryFailure.message(e, "Unable to load subscribers"));
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
        write(response, result);
        return null;
    }

    @PostMapping("/user/incoming/subscribers/{id}/edit/insert")
    public ModelAndView insert(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        return mutate(id, "insert", null, request, response);
    }

    @PostMapping("/user/incoming/subscribers/{id}/edit/{operation:activate|delete}/{subscriberId}")
    public ModelAndView update(@PathVariable("id") final String id, @PathVariable("operation") final String operation,
            @PathVariable("subscriberId") final Long subscriberId, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        return mutate(id, operation, subscriberId, request, response);
    }

    private ModelAndView mutate(final String id, final String operation, final Long subscriberId,
            final HttpServletRequest request, final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        if (!HostActionController.validToken(request)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        final var result = JSON.createObjectNode();
        try {
            final var actor = actor(request);
            if ("insert".equals(operation)) {
                final var email = request.getParameter("email");
                final var name = request.getParameter("name");
                final var tooLong = email == null || name == null ? null
                        : FieldLimits.first(FieldLimits.check("Email", email.trim(), "PORTAL_SUBSCRIBER.PSB_EMAIL"),
                                FieldLimits.check("Name", name.trim(), "PORTAL_SUBSCRIBER.PSB_NAME"));
                if (email == null || email.isBlank() || name == null || name.isBlank()) {
                    result.put("ok", false);
                    result.put("message", "Email and name are required");
                } else if (tooLong != null) {
                    result.put("ok", false);
                    result.put("message", tooLong);
                } else {
                    result.put("password",
                            backend.insert(actor, id, email.trim(), name.trim(), request.getParameter("iso")));
                    result.put("ok", true);
                    result.put("message", "Subscriber created successfully");
                }
            } else {
                final var sub = backend.list(actor, id).stream().filter(s -> Objects.equals(s.getPsbId(), subscriberId))
                        .findFirst().orElse(null);
                if (sub == null) {
                    result.put("ok", false);
                    result.put("message", "Subscriber not found");
                } else if ("delete".equals(operation)) {
                    backend.delete(actor, sub);
                    result.put("ok", true);
                    result.put("message", "Subscriber deleted");
                } else {
                    final var value = request.getParameter("active");
                    if (!"true".equalsIgnoreCase(value) && !"false".equalsIgnoreCase(value)) {
                        result.put("ok", false);
                        result.put("message", "Invalid subscriber status");
                    } else {
                        final var active = Boolean.parseBoolean(value);
                        backend.update(actor, sub, active);
                        result.put("ok", true);
                        result.put("message", active ? "Subscriber activated" : "Subscriber deactivated");
                    }
                }
            }
        } catch (final Exception e) {
            result.put("ok", false);
            result.put("message", e.getMessage() == null ? "Unable to update subscriber" : FieldLimits.rootMessage(e));
        }
        write(response, result);
        return null;
    }

    private static boolean matches(final PortalSubscriber sub, final String status) {
        return switch (status) {
        case "active" -> sub.getPsbActive();
        case "inactive" -> !sub.getPsbActive() && sub.getPsbVerifyToken() == null;
        case "pending" -> !sub.getPsbActive() && sub.getPsbVerifyToken() != null
                && !"VERIFIED".equals(sub.getPsbVerifyToken());
        case "verified" -> !sub.getPsbActive() && "VERIFIED".equals(sub.getPsbVerifyToken());
        default -> true;
        };
    }

    private static int sortStatus(final PortalSubscriber sub) {
        return sub.getPsbActive() ? 0
                : "VERIFIED".equals(sub.getPsbVerifyToken()) ? 1 : sub.getPsbVerifyToken() != null ? 2 : 3;
    }

    private static String statusBadge(final PortalSubscriber sub) {
        final var status = sortStatus(sub);
        final var color = new String[] { "success", "warning", "secondary", "danger" }[status];
        final var label = new String[] { "Active", "Awaiting Approval", "Pending Email", "Deactivated" }[status];
        final var icon = new String[] { "check-circle-fill", "hourglass-split", "envelope", "x-circle-fill" }[status];
        return "<span class=\"badge rounded-pill bg-" + color + "-subtle text-" + color + "-emphasis border border-"
                + color + "-subtle fw-normal\"><i class=\"bi bi-" + icon + " me-1\"></i>" + label + "</span>";
    }

    private static String actions(final PortalSubscriber sub, final boolean canEdit, final boolean canDelete) {
        if (sub.getPsbId() == null)
            return "";
        final var html = new StringBuilder("<span class=\"d-flex gap-1 justify-content-center\">");
        if (canEdit)
            html.append("<button type=\"button\" class=\"btn btn-xs btn-outline-")
                    .append(sub.getPsbActive() ? "warning" : "success").append(" psb-toggle\" data-id=\"")
                    .append(sub.getPsbId()).append("\" data-active=\"").append(!sub.getPsbActive())
                    .append("\" title=\"").append(sub.getPsbActive() ? "Deactivate" : "Activate")
                    .append(" subscriber\"><i class=\"bi bi-")
                    .append(sub.getPsbActive() ? "pause-circle" : "check-circle").append("\"></i></button>");
        if (canDelete)
            html.append("<button type=\"button\" class=\"btn btn-xs btn-outline-danger psb-delete\" data-id=\"")
                    .append(sub.getPsbId())
                    .append("\" title=\"Delete subscriber\"><i class=\"bi bi-trash\"></i></button>");
        return html.append("</span>").toString();
    }

    private static boolean contains(final String value, final String search) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(search);
    }

    private static String escape(final String value) {
        return HtmlUtils.htmlEscape(value == null ? "" : value);
    }

    private static int integer(final String value, final int fallback) {
        try {
            return Integer.parseInt(value);
        } catch (final NumberFormatException e) {
            return fallback;
        }
    }

    private static User actor(final HttpServletRequest request) {
        return (User) request.getSession().getAttribute(User.SESSION_KEY);
    }

    private static void write(final HttpServletResponse response, final ObjectNode result) {
        try {
            response.setContentType("application/json; charset=UTF-8");
            JSON.writeValue(response.getWriter(), result);
        } catch (final java.io.IOException e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
    }

    private static ModelAndView denial(final MonitorAuthorization.Result result) {
        return switch (result) {
        case LOGIN -> new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
        case UNAUTHORIZED, ALLOWED -> null;
        };
    }
}
