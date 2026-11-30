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

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.servlet.ModelAndView;

import com.fasterxml.jackson.databind.ObjectMapper;

import ecmwf.common.database.StorageVolumeInfo;
import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.storage.DisabledStorageVolumes;
import ecmwf.ecpds.master.plugin.http.ECMWFException;

@Controller
public class MoverDiskUsageController {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final Backend backend;

    record Snapshot(Map<String, long[][]> usage, Map<String, Long> updated,
            Map<String, List<StorageVolumeInfo>> details, Set<String> disabled, boolean detailsUnavailable) {
    }

    @FunctionalInterface
    interface Backend {
        Snapshot load(String mover) throws Exception;
    }

    @Autowired
    public MoverDiskUsageController() {
        this(mover -> {
            final var management = MasterManager.getMI();
            final var usage = management.getMoverVolumeUsage(mover);
            final var updated = management.getMoverVolumeUpdated(mover);
            final var disabled = management.getDisabledStorageVolumes();
            Map<String, List<StorageVolumeInfo>> details;
            boolean unavailable = false;
            try {
                details = management.getMoverStorageVolumeInfo(mover);
            } catch (final Exception e) {
                details = Map.of();
                unavailable = true;
            }
            return new Snapshot(usage, updated, details, disabled, unavailable);
        });
    }

    MoverDiskUsageController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping({ "/datafile/moverdiskusage", "/datafile/moverdiskusage/{mover}" })
    public ModelAndView usage(@PathVariable(value = "mover", required = false) final String mover,
            final HttpServletRequest request, final HttpServletResponse response) throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return switch (authorization) {
            case LOGIN -> new ModelAndView("forward:/do/login");
            case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
            case UNAUTHORIZED, ALLOWED -> null;
            };
        response.setHeader("Cache-Control", "no-store");
        final Snapshot snapshot;
        try {
            snapshot = backend.load(mover);
        } catch (final Exception e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return null;
        }
        final var root = JSON.createObjectNode();
        final var movers = root.putObject("movers");
        final var details = root.putObject("details");
        root.put("now", System.currentTimeMillis());
        final var timestamps = root.putObject("updated");
        snapshot.updated().forEach(timestamps::put);
        if (snapshot.detailsUnavailable())
            root.put("storageInfoError", "Physical device and mount details are unavailable.");
        for (final var entry : new TreeMap<>(snapshot.usage()).entrySet()) {
            final var rows = movers.putArray(entry.getKey());
            final var volumes = entry.getValue();
            for (var i = 0; i < volumes[0].length; i++) {
                final var used = volumes[0][i];
                final var total = volumes[1][i];
                final var row = rows.addObject();
                row.put("volume", i);
                row.put("used", used);
                row.put("total", total);
                row.put("free", Math.max(0L, total - used));
                row.put("pct", total > 0 ? (int) Math.round(100.0 * used / total) : 0);
            }
        }
        final var allDetails = new TreeMap<>(snapshot.details());
        for (final var entry : snapshot.usage().entrySet()) {
            final var volumes = new TreeMap<Integer, StorageVolumeInfo>();
            for (final var info : allDetails.getOrDefault(entry.getKey(), List.of()))
                volumes.put(info.volume(), info);
            for (var i = 0; i < entry.getValue()[0].length; i++)
                volumes.putIfAbsent(i, new StorageVolumeInfo(i, "", "", "", ""));
            allDetails.put(entry.getKey(), List.copyOf(volumes.values()));
        }
        for (final var entry : allDetails.entrySet()) {
            final var rows = details.putArray(entry.getKey());
            for (final var info : entry.getValue()) {
                final var row = rows.addObject();
                row.put("volume", info.volume());
                row.put("volumePath", info.volumePath());
                row.put("device", info.device());
                row.put("mountPoint", info.mountPoint());
                row.put("fileSystem", info.fileSystem());
                row.put("disabled",
                        snapshot.disabled().contains(DisabledStorageVolumes.key(entry.getKey(), info.volume())));
            }
        }
        try {
            response.setContentType("application/json; charset=UTF-8");
            response.setCharacterEncoding("UTF-8");
            JSON.writeValue(response.getWriter(), root);
        } catch (final java.io.IOException e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
        return null;
    }
}
