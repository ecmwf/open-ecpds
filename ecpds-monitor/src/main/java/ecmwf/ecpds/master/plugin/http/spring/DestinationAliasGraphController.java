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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.servlet.ModelAndView;

import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.home.transfer.DestinationHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.Destination;
import ecmwf.ecpds.master.plugin.http.model.users.User;

@Controller
public class DestinationAliasGraphController {
    interface Backend {
        Destination find(String id) throws ECMWFException;
    }

    private static final ObjectMapper JSON = new ObjectMapper();
    private final MessageSource messages;
    private final Backend backend;

    @Autowired
    public DestinationAliasGraphController(final MessageSource messages) {
        this(messages, DestinationHome::findByPrimaryKey);
    }

    DestinationAliasGraphController(final MessageSource messages, final Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    @GetMapping(value = "/transfer/destination/{id}", params = { "mode=aliasgraph", "!json" })
    public ModelAndView graph(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return switch (auth) {
            case LOGIN -> new ModelAndView("forward:/do/login");
            case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
            case UNAUTHORIZED, ALLOWED -> null;
            };
        response.setHeader("Cache-Control", "no-store");
        final var destination = backend.find(id);
        final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
        final var base = messages.getMessage("destination.basepath", null, "", request.getLocale());
        final var view = new ModelAndView("transfer/destination-aliasgraph");
        view.addObject("title", "Destination " + destination.getName());
        view.addObject("destination", destination);
        try {
            view.addObject("aliasGraphJson",
                    JSON.writeValueAsString(build(destination, user, request.getServerName(), base))
                            .replace("<", "\\u003c").replace(">", "\\u003e").replace("&", "\\u0026"));
        } catch (final Exception e) {
            view.addObject("graphError", "Could not load alias relationships.");
            view.addObject("aliasGraphJson", "{}");
        }
        return view;
    }

    static Map<String, Object> build(final Destination root, final User user, final String host, final String base)
            throws ECMWFException {
        final var nodes = new LinkedHashMap<String, Destination>();
        final var edges = new ArrayList<Map<String, String>>();
        final Set<List<String>> edgeKeys = new LinkedHashSet<>();
        final var queue = new ArrayDeque<Destination>();
        nodes.put(root.getName(), root);
        queue.add(root);
        while (!queue.isEmpty()) {
            final var current = queue.remove();
            for (final var alias : current.getAliases())
                add(current, alias, alias.getDataAlias(), nodes, edges, edgeKeys, queue);
            for (final var from : current.getAliasedFrom())
                add(from, current, from.getDataAlias(), nodes, edges, edgeKeys, queue);
        }
        final var nodeRows = new ArrayList<Map<String, Object>>();
        for (final var entry : nodes.entrySet()) {
            final var destination = entry.getValue();
            final var status = destination.getFormattedStatus();
            final var row = new LinkedHashMap<String, Object>();
            row.put("name", entry.getKey());
            row.put("active", destination.getActive());
            row.put("status", status == null ? "" : status.split("-", 2)[0]);
            row.put("accessible", entry.getKey().equals(root.getName())
                    || (!base.isEmpty() && MonitorNavigation.canAccess(user, host, base + "/" + entry.getKey())));
            row.put("comment", destination.getComment());
            nodeRows.add(row);
        }
        final var result = new LinkedHashMap<String, Object>();
        result.put("center", root.getName());
        result.put("nodes", nodeRows);
        result.put("edges", edges);
        return result;
    }

    private static void add(final Destination from, final Destination to, final String raw,
            final Map<String, Destination> nodes, final List<Map<String, String>> edges,
            final Set<List<String>> edgeKeys, final ArrayDeque<Destination> queue) {
        final var name = from.getName();
        final var target = to.getName();
        if (edgeKeys.add(List.of(name, target))) {
            final var first = raw == null ? "" : raw.replace("<br>", "\n").split("\n", 2)[0].trim();
            var condition = first.isEmpty() ? ".*" : first;
            for (final var part : first.split(";"))
                if (part.startsWith("pattern=")) {
                    condition = part.substring("pattern=".length()).trim();
                    if (condition.isEmpty())
                        condition = ".*";
                    break;
                }
            edges.add(Map.of("from", name, "to", target, "condition", condition, "full", first.replace(";", "\n")));
        }
        for (final var destination : List.of(from, to)) {
            if (!nodes.containsKey(destination.getName())) {
                nodes.put(destination.getName(), destination);
                queue.add(destination);
            }
        }
    }
}
