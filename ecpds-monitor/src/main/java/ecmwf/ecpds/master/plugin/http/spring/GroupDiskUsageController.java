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

import java.util.Map;
import java.util.TreeMap;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.servlet.ModelAndView;

import com.fasterxml.jackson.databind.ObjectMapper;

import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.ECMWFException;

@Controller
public class GroupDiskUsageController {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final Backend backend;

    @FunctionalInterface
    interface Backend {
        Map<String, long[][]> volumes(String group) throws Exception;
    }

    @Autowired
    public GroupDiskUsageController() {
        this(group -> MasterManager.getMI().getVolumeUsage(group));
    }

    GroupDiskUsageController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping({ "/datafile/diskusage", "/datafile/diskusage/{group}" })
    public ModelAndView usage(@PathVariable(value = "group", required = false) final String group,
            final HttpServletRequest request, final HttpServletResponse response) throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return switch (authorization) {
            case LOGIN -> new ModelAndView("forward:/do/login");
            case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
            case UNAUTHORIZED, ALLOWED -> null;
            };
        response.setHeader("Cache-Control", "no-store");
        Map<String, long[][]> snapshot;
        try {
            snapshot = backend.volumes(group);
        } catch (final Exception e) {
            // Not an empty answer: it would read as "no volumes". The page keeps its last values on a failure.
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            try {
                response.setContentType("application/json; charset=UTF-8");
                JSON.writeValue(response.getWriter(),
                        Map.of("error", QueryFailure.message(e, "The disk usage is temporarily unavailable.")));
            } catch (final java.io.IOException ignored) {
                // The client is gone.
            }
            return null;
        }
        final var root = JSON.createObjectNode();
        final var groups = root.putObject("groups");
        for (final var entry : new TreeMap<>(snapshot).entrySet()) {
            final var volumes = groups.putArray(entry.getKey());
            for (var i = 0; i < entry.getValue().length; i++) {
                final var used = entry.getValue()[i][0];
                final var total = entry.getValue()[i][1];
                final var volume = volumes.addObject();
                volume.put("volume", i);
                volume.put("used", used);
                volume.put("total", total);
                volume.put("free", Math.max(0L, total - used));
                volume.put("pct", total > 0 ? (int) Math.round(100.0 * used / total) : 0);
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
