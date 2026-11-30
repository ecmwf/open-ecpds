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

import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import ecmwf.ecpds.master.MasterManager;

public final class MoverDownloadsService {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private MoverDownloadsService() {
    }

    @FunctionalInterface
    public interface Provider {
        Map<String, int[]> get() throws Exception;
    }

    public static ObjectNode snapshot() {
        return snapshot(() -> MasterManager.getMI().getDownloadMetrics());
    }

    public static ObjectNode snapshot(final Provider provider) {
        Map<String, int[]> metrics;
        try {
            metrics = provider.get();
        } catch (final Exception e) {
            metrics = Map.of();
        }
        final var root = MAPPER.createObjectNode();
        final var downloads = root.putObject("downloads");
        for (final var entry : metrics.entrySet()) {
            final var counts = downloads.putArray(entry.getKey());
            for (final int count : entry.getValue()) {
                counts.add(count);
            }
        }
        return root;
    }
}
