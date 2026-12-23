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
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.util.HtmlUtils;
import org.springframework.web.util.UriUtils;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import ecmwf.common.ectrans.ECtransGroups;
import ecmwf.common.ectrans.ECtransOptionRegistry;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.home.users.UserHome;
import ecmwf.ecpds.master.plugin.http.model.ecuser.WebUser;
import ecmwf.ecpds.master.plugin.http.model.users.Category;
import ecmwf.ecpds.master.plugin.http.model.users.User;

@Controller
public class WebUserListController {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Set<String> MONITOR_CATEGORIES = Set.of("mstate", "monitoring", "transfers", "requirements");
    private static final Pattern PROP_LINE = Pattern.compile("^\\s*([^#\\s][^\\s=]*)\\s*=");
    private static final Pattern QUOTED_VALUE = Pattern.compile("\"([^\"]*)\"");

    private record OptionMeta(Class<?> type, List<String> choices) {
    }

    private static final Map<String, OptionMeta> OPTIONS;
    static {
        final var map = new HashMap<String, OptionMeta>();
        for (final var option : ECtransOptionRegistry.get(ECtransGroups.WEB)) {
            if (option.isVisible())
                map.put(option.getParameter().toLowerCase(Locale.ROOT),
                        new OptionMeta(option.getClazz(), option.getChoicesAsStrings()));
        }
        OPTIONS = Map.copyOf(map);
    }

    interface Backend {
        Collection<?> all() throws ECMWFException;

        User find(String id) throws ECMWFException;
    }

    private final Backend backend;

    @Autowired
    public WebUserListController() {
        this(new Backend() {
            public Collection<?> all() throws ECMWFException {
                return UserHome.findAll();
            }

            public User find(final String id) throws ECMWFException {
                return UserHome.findByPrimaryKey(id);
            }
        });
    }

    WebUserListController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping("/user/user")
    public ModelAndView page(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        final var view = new ModelAndView("user/web-users");
        view.addObject("title", "Web Users");
        view.addObject("webUserCsrf", HostActionController.token(request.getSession()));
        return view;
    }

    @GetMapping("/user/user/list")
    public ModelAndView list(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        if ("checkId".equals(request.getParameter("json"))) {
            final var id = request.getParameter("id");
            boolean exists = false;
            if (id != null && !id.isBlank()) {
                try {
                    exists = backend.find(id) != null;
                } catch (final ECMWFException ignored) {
                }
            }
            write(response, JSON.valueToTree(Map.of("exists", exists)));
            return null;
        }
        final var root = JSON.createObjectNode();
        final var data = root.putArray("data");
        int total = 0;
        try {
            for (final var object : backend.all()) {
                if (!(object instanceof final WebUser user))
                    continue;
                total++;
                final var categories = categories(user);
                final var status = monitorStatus(categories);
                final var enabled = request.getParameter("enabled");
                final var monitor = request.getParameter("monitor");
                final var errors = hasPropertyErrors(user);
                if ("true".equals(request.getParameter("monitorNoDestination")) && status != 2)
                    continue;
                if (enabled != null && !enabled.isBlank() && user.getActive() != "yes".equalsIgnoreCase(enabled))
                    continue;
                if ("not-monitor".equals(monitor) && status != 0 || "ok".equals(monitor) && status != 1
                        || "no-dest".equals(monitor) && status != 2)
                    continue;
                if ("yes".equals(request.getParameter("propErrors")) && !errors)
                    continue;
                final var base = escape(request.getContextPath()) + "/do/user/user";
                final var id = segment(user.getId());
                final var row = data.addArray();
                row.add("<a href=\"" + base + "/" + id + "\">" + escape(user.getId()) + "</a>" + (errors
                        ? " <span title=\"Properties editor has errors\" style=\"color:#dc3545;font-size:0.85em\">&#9888;</span>"
                        : ""));
                row.add(escape(user.getCommonName()));
                row.add(user.getActive()
                        ? "<span class=\"badge rounded-pill border fw-normal bg-success-subtle text-success-emphasis\"><i class=\"bi bi-check-circle-fill me-1\"></i>Yes</span>"
                        : "<span class=\"badge rounded-pill border fw-normal bg-secondary-subtle text-secondary-emphasis\"><i class=\"bi bi-x-circle-fill me-1\"></i>No</span>");
                row.add(categoryLinks(categories, request.getContextPath()));
                row.add(monitorBadge(status));
                row.add("<a href=\"" + base + "/edit/update_form/" + id
                        + "\" class=\"btn btn-sm btn-outline-primary me-1\" title=\"Edit\"><i class=\"bi bi-pencil\"></i></a>"
                        + "<a href=\"" + base + "/edit/delete_form/" + id
                        + "\" class=\"btn btn-sm btn-outline-danger\" title=\"Delete\"><i class=\"bi bi-trash\"></i></a>");
                row.add(user.getActive() ? 1 : 0);
                row.add(status);
            }
            root.put("recordsTotal", total);
            root.put("recordsFiltered", data.size());
            final var actor = (User) request.getSession().getAttribute(User.SESSION_KEY);
            root.put("canDelete", actor.hasAccess(request.getContextPath() + "/do/user/user/edit/delete"));
        } catch (final Exception e) {
            data.removeAll();
            root.put("recordsTotal", 0);
            root.put("recordsFiltered", 0);
            root.put("error", QueryFailure.message(e, "Unable to load Web Users"));
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
        write(response, root);
        return null;
    }

    @PostMapping("/user/user/edit/deleteAllMonitorNoDest")
    public ModelAndView deleteMonitors(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        if (!HostActionController.validToken(request)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        var deleted = 0;
        var errors = 0;
        try {
            for (final var object : backend.all()) {
                if (!(object instanceof final WebUser user))
                    continue;
                try {
                    final var enabled = request.getParameter("enabled");
                    final var monitor = request.getParameter("monitor");
                    if (enabled != null && !enabled.isBlank() && user.getActive() != "yes".equalsIgnoreCase(enabled))
                        continue;
                    if (monitor != null && !monitor.isBlank() && !"no-dest".equals(monitor))
                        continue;
                    if ("yes".equals(request.getParameter("propErrors")) && !hasPropertyErrors(user))
                        continue;
                    if (monitorStatus(categories(user)) == 2) {
                        user.delete((User) request.getSession().getAttribute(User.SESSION_KEY));
                        deleted++;
                    }
                } catch (final Exception e) {
                    errors++;
                }
            }
        } catch (final Exception e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            final var error = JSON.createObjectNode();
            error.put("deleted", deleted);
            error.put("errors", errors);
            error.put("errorMessage", "Unable to load Web Users");
            write(response, error);
            return null;
        }
        write(response, JSON.valueToTree(Map.of("deleted", deleted, "errors", errors)));
        return null;
    }

    private static List<Category> categories(final WebUser user) throws ECMWFException {
        final var categories = new ArrayList<Category>();
        for (final var object : user.getCategories())
            if (object instanceof final Category category)
                categories.add(category);
        return categories;
    }

    private static int monitorStatus(final Collection<Category> categories) {
        boolean monitor = false, destination = false, other = false;
        for (final var category : categories) {
            final var name = category.getName();
            if (name != null && name.endsWith(" operations"))
                destination = true;
            else if (name != null && MONITOR_CATEGORIES.contains(name))
                monitor = true;
            else
                other = true;
        }
        return !monitor || other ? 0 : destination ? 1 : 2;
    }

    private static String categoryLinks(final List<Category> categories, final String context) {
        final var html = new StringBuilder();
        for (final var category : categories)
            html.append("<span class=\"assoc-chip\"><a href=\"").append(escape(context)).append("/do/user/category/")
                    .append(segment(category.getId())).append("\" title=\"").append(escape(category.getDescription()))
                    .append("\">").append(escape(category.getName())).append("</a></span>");
        return html.isEmpty() ? "" : "<div class=\"d-flex flex-wrap\">" + html + "</div>";
    }

    private static String monitorBadge(final int status) {
        return switch (status) {
        case 2 -> "<span class=\"badge rounded-pill border fw-normal bg-danger-subtle text-danger-emphasis\" title=\"Monitor user with no destination category assigned\"><i class=\"bi bi-exclamation-triangle-fill me-1\"></i>No destination</span>";
        case 1 -> "<span class=\"badge rounded-pill border fw-normal bg-success-subtle text-success-emphasis\" title=\"Monitor user with at least one destination category\"><i class=\"bi bi-check-circle-fill me-1\"></i>OK</span>";
        default -> "<span class=\"text-muted\" title=\"Not a monitor user\"><i class=\"bi bi-dash\"></i></span>";
        };
    }

    private static boolean hasPropertyErrors(final WebUser user) {
        try {
            final var data = user.getUserData();
            final var props = data == null ? "" : data.toString();
            final var line = new StringBuilder();
            for (final var raw : props.split("\n")) {
                if (line.isEmpty())
                    line.append(raw);
                else
                    line.append(' ').append(raw.trim());
                long quotes = line.chars().filter(c -> c == '"').count();
                if (quotes % 2 == 0) {
                    if (invalidLine(line.toString()))
                        return true;
                    line.setLength(0);
                }
            }
            return !line.isEmpty() && invalidLine(line.toString());
        } catch (final Exception e) {
            return false;
        }
    }

    private static boolean invalidLine(final String line) {
        final var matcher = PROP_LINE.matcher(line);
        if (!matcher.find() || !matcher.group(1).contains("."))
            return false;
        final var option = OPTIONS.get(matcher.group(1).toLowerCase(Locale.ROOT));
        if (option == null)
            return true;
        final var value = QUOTED_VALUE.matcher(line);
        if (!value.find())
            return false;
        final var text = value.group(1);
        if (!option.choices().isEmpty() && !option.choices().contains(text))
            return true;
        final var type = option.type();
        if (type == Boolean.class)
            return !List.of("yes", "no", "true", "false").contains(text.toLowerCase(Locale.ROOT));
        if (type == Integer.class)
            return !"max-integer".equals(text) && !text.matches("-?\\d+");
        if (type == Long.class)
            return !"max-long".equals(text) && !text.matches("-?\\d+");
        if (type == Double.class || type == Float.class)
            return !"max-double".equals(text) && !text.matches("-?\\d+(\\.\\d+)?");
        return false;
    }

    private static void write(final HttpServletResponse response, final ObjectNode json) {
        try {
            response.setContentType("application/json; charset=UTF-8");
            JSON.writeValue(response.getWriter(), json);
        } catch (final java.io.IOException e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
    }

    private static String escape(final String value) {
        return HtmlUtils.htmlEscape(value == null ? "" : value);
    }

    private static String segment(final String value) {
        return escape(UriUtils.encodePathSegment(value == null ? "" : value, StandardCharsets.UTF_8));
    }

    private static ModelAndView denial(final MonitorAuthorization.Result result) {
        return switch (result) {
        case LOGIN -> new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
        case UNAUTHORIZED, ALLOWED -> null;
        };
    }
}
