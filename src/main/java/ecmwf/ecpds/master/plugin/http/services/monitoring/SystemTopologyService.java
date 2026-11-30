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

package ecmwf.ecpds.master.plugin.http.services.monitoring;

import java.net.InetAddress;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import ecmwf.common.ecaccess.StarterServer;
import ecmwf.common.plugin.PluginThread;
import ecmwf.common.technical.Cnf;
import ecmwf.ecpds.master.MasterManager;

/** Builds the system topology snapshot shared by both Monitor front ends. */
public final class SystemTopologyService {
    private static final Logger LOG = LogManager.getLogger(SystemTopologyService.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private SystemTopologyService() {
    }

    @FunctionalInterface
    public interface TopologyProvider {
        Map<String, Object> get() throws Exception;
    }

    public static ObjectNode snapshot() {
        return snapshot(() -> MasterManager.getMI().getSystemTopology(), SystemTopologyService::localMonitor);
    }

    public static ObjectNode snapshot(final TopologyProvider provider,
            final Supplier<Map<String, Object>> localMonitor) {
        Map<String, Object> topology;
        try {
            topology = provider.get();
        } catch (final Exception e) {
            LOG.warn("Failed to retrieve system topology from the Master", e);
            topology = Map.of();
        }
        final var root = MAPPER.createObjectNode();
        root.putPOJO("master", topology.get("master"));
        root.putPOJO("database", topology.get("database"));
        root.putPOJO("movers", topology.get("movers"));
        @SuppressWarnings("unchecked")
        final var monitors = (List<Map<String, Object>>) topology.get("monitors");
        final var nodes = root.putArray("monitors");
        if (monitors != null && !monitors.isEmpty()) {
            monitors.forEach(nodes::addPOJO);
        } else {
            nodes.addPOJO(localMonitor.get());
        }
        return root;
    }

    private static Map<String, Object> localMonitor() {
        final Map<String, Object> monitor = new HashMap<>();
        String host;
        try {
            host = Cnf.at("Login", "hostName", InetAddress.getLocalHost().getHostName());
        } catch (final Exception e) {
            host = "monitor";
        }
        monitor.put("host", host);
        monitor.put("name", host);
        monitor.put("nickName", System.getProperty("monitor.nickName", "Monitor"));
        monitor.put("rmiConnected", false);
        final List<Map<String, Object>> plugins = new ArrayList<>();
        try {
            final var starter = PluginThread.getCaller(StarterServer.class);
            final var container = starter != null ? starter.getPluginContainer() : null;
            if (container != null) {
                for (final var info : container.getPluginInfos()) {
                    final Map<String, Object> pluginInfo = new HashMap<>();
                    pluginInfo.put("ref", info.getRef());
                    pluginInfo.put("name", info.getName());
                    final var plugin = container.getPlugin(info.getRef());
                    final var status = container.getPluginStatus(info.getRef());
                    final var ports = plugin != null && "ON".equals(status) ? plugin.getListeningPorts()
                            : List.<Integer> of();
                    pluginInfo.put("port", ports.size() == 1 ? ports.get(0) : null);
                    pluginInfo.put("ports", ports);
                    pluginInfo.put("status", status);
                    plugins.add(pluginInfo);
                }
            }
        } catch (final Throwable t) {
            // The local fallback remains useful even when plugin information is unavailable.
        }
        monitor.put("plugins", plugins);
        return monitor;
    }
}
