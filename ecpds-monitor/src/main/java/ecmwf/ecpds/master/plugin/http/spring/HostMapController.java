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
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.TimeUnit;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.util.UriUtils;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;

import ecmwf.common.database.HostMapData;
import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.model.users.User;

@Controller
public class HostMapController {
    private static final String PATH = "/transfer/mapjson";
    private static final ObjectMapper JSON = new ObjectMapper();
    private final Cache<Key, String> cache = CacheBuilder.newBuilder().maximumSize(200)
            .expireAfterWrite(5, TimeUnit.MINUTES).build();
    private final MessageSource messages;
    private final Backend backend;

    record Key(String label, String filter, String network, String type, String search, String user, boolean full,
            String context) {
    }

    interface Backend {
        List<HostMapData> hosts(String label, String filter, String network, String type, String search)
                throws Exception;

        List<String> authorized(String user) throws Exception;
    }

    @Autowired
    public HostMapController(final MessageSource messages) {
        this(messages, new Backend() {
            public List<HostMapData> hosts(final String label, final String filter, final String network,
                    final String type, final String search) throws Exception {
                return MasterManager.getDB().getHostsForMap(label, filter, network, type, search);
            }

            public List<String> authorized(final String user) throws Exception {
                return MasterManager.getDB().getAuthorisedHosts(user);
            }
        });
    }

    HostMapController(final MessageSource messages, final Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    @GetMapping(PATH)
    public ModelAndView data(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, PATH);
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return switch (authorization) {
            case LOGIN -> new ModelAndView("forward:/do/login");
            case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
            case UNAUTHORIZED, ALLOWED -> null;
            };
        response.setHeader("Cache-Control", "no-store");
        final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
        final var base = messages.getMessage("transferhistory.basepath", null, "", request.getLocale());
        final var full = !base.isEmpty() && user.hasAccess(base);
        final var key = new Key(param(request, "label", "All"), param(request, "hostFilter", "All"),
                param(request, "network", "All"), param(request, "hostType", "All"), param(request, "hostSearch", ""),
                full ? "" : user.getId(), full, request.getContextPath());
        var result = cache.getIfPresent(key);
        if (result == null) {
            final var root = JSON.createObjectNode();
            root.put("type", "FeatureCollection");
            final var features = root.putArray("features");
            try {
                final List<HostMapData> hosts;
                if (full)
                    hosts = backend.hosts(key.label(), key.filter(), key.network(), key.type(), key.search());
                else {
                    final var allowed = new HashSet<>(backend.authorized(key.user()));
                    hosts = backend.hosts("All", "All", "All", "All", "").stream()
                            .filter(host -> allowed.contains(host.id())).toList();
                }
                for (final var host : hosts) {
                    final var feature = features.addObject();
                    feature.put("type", "Feature");
                    final var geometry = feature.putObject("geometry");
                    geometry.put("type", "Point");
                    geometry.putArray("coordinates").add(host.lon()).add(host.lat());
                    final var props = feature.putObject("properties");
                    props.put("id", host.id());
                    props.put("nickname", host.nickname());
                    props.put("hostname", host.hostname());
                    props.put("type", host.type());
                    props.put("active", host.active());
                    props.put("geo", host.geo());
                    props.put("network", host.network());
                    props.put("method", host.method());
                    props.put("comment", host.comment());
                    props.put("cloud", host.cloud());
                    props.put("url", key.context() + "/do/transfer/host/"
                            + UriUtils.encodePathSegment(host.id(), StandardCharsets.UTF_8));
                }
                result = JSON.writeValueAsString(root);
                cache.put(key, result);
            } catch (final Exception e) {
                root.put("queryError",
                        e instanceof java.io.IOException ? e.getMessage() : "Error loading hosts: " + e.getMessage());
                result = root.toString();
            }
        }
        try {
            response.setContentType("application/json; charset=UTF-8");
            response.setCharacterEncoding("UTF-8");
            response.getWriter().write(result);
        } catch (final Exception e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
        return null;
    }

    private static String param(final HttpServletRequest request, final String name, final String fallback) {
        final var value = request.getParameter(name);
        return value != null && !value.isBlank() ? value : fallback;
    }
}
