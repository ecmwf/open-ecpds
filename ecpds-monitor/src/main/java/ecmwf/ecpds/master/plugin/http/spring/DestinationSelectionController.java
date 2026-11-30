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

import java.io.IOException;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;

import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.home.transfer.DataTransferHome;
import ecmwf.ecpds.master.plugin.http.model.users.User;

@Controller
public class DestinationSelectionController {
    private static final String SELECTIONS = DestinationSelectionController.class.getName() + ".selections";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Logger LOG = LogManager.getLogger(DestinationSelectionController.class);

    interface Backend {
        Map<String, String> destinations(Collection<String> ids) throws Exception;
    }

    private final MessageSource messages;
    private final Backend backend;

    @Autowired
    public DestinationSelectionController(final MessageSource messages) {
        this(messages, DataTransferHome::findDestinationsByPrimaryKeysUncached);
    }

    DestinationSelectionController(final MessageSource messages, final Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    @GetMapping(value = "/transfer/destination", params = "json=basketIdList")
    public ModelAndView basket(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException, IOException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        final var destination = request.getParameter("destinationName");
        if (!canRead(destination, request, messages)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        response.setContentType("application/json; charset=UTF-8");
        JSON.writeValue(response.getWriter(), Map.of("ids", selected(request.getSession(), destination)));
        return null;
    }

    @PostMapping(value = "/transfer/destination", params = "json=syncSelection")
    public ModelAndView sync(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException, IOException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        if (!HostActionController.validToken(request)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        final com.fasterxml.jackson.databind.JsonNode root;
        try {
            root = JSON.readTree(request.getReader());
            if (root == null || !root.isObject()) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return null;
            }
        } catch (final IOException e) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        final var destination = root.path("destinationName").asText("").trim();
        if (!canRead(destination, request, messages)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        final var type = root.path("type").asText("replace");
        if (!Set.of("replace", "delta", "basketAction").contains(type)) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        final var add = ids(
                root.path("delta".equals(type) ? "add" : "basketAction".equals(type) ? "on" : "ids").asText(""));
        final var remove = ids(root.path("delta".equals(type) ? "del" : "off").asText(""));
        try {
            final var owners = add.isEmpty() ? Map.<String, String> of() : backend.destinations(add);
            if (add.stream().anyMatch(id -> !destination.equals(owners.get(id)))) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return null;
            }
        } catch (final Exception e) {
            LOG.warn("Cannot validate transfer selection for destination {}", destination, e);
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            return null;
        }
        final var session = request.getSession();
        synchronized (session) {
            final var selection = selections(session).computeIfAbsent(destination, _ -> new LinkedHashSet<>());
            if ("replace".equals(type))
                selection.clear();
            selection.addAll(add);
            if (!"replace".equals(type))
                selection.removeAll(remove);
        }
        response.setContentType("application/json; charset=UTF-8");
        response.getWriter().write("{}");
        return null;
    }

    static List<String> selected(final HttpSession session, final String destination) {
        synchronized (session) {
            return List.copyOf(selections(session).getOrDefault(destination, Set.of()));
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Set<String>> selections(final HttpSession session) {
        var selections = (Map<String, Set<String>>) session.getAttribute(SELECTIONS);
        if (selections == null) {
            selections = new LinkedHashMap<>();
            session.setAttribute(SELECTIONS, selections);
        }
        return selections;
    }

    public static boolean canRead(final String id, final HttpServletRequest request, final MessageSource messages) {
        if (id == null || id.isBlank() || id.contains("/") || id.contains("\\") || id.contains("?") || id.contains("#"))
            return false;
        final var base = messages.getMessage("destination.basepath", null, "", request.getLocale());
        return !base.isEmpty() && MonitorNavigation.canAccess(
                (User) request.getSession().getAttribute(User.SESSION_KEY), request.getServerName(), base + "/" + id);
    }

    private static Set<String> ids(final String csv) {
        return new LinkedHashSet<>(
                Arrays.stream(csv.split(",")).map(String::trim).filter(id -> !id.isEmpty()).toList());
    }

    private static ModelAndView denial(final MonitorAuthorization.Result auth) {
        return switch (auth) {
        case LOGIN -> new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
        case UNAUTHORIZED, ALLOWED -> null;
        };
    }
}
