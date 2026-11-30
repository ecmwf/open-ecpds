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
public class MoverAvailabilityController {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final Backend backend;

    @FunctionalInterface
    interface Backend {
        List<long[]> snapshots(String mover, int hours) throws Exception;
    }

    @Autowired
    public MoverAvailabilityController() {
        this((mover, hours) -> MasterManager.getMI().getMoverAvailability(mover, hours));
    }

    MoverAvailabilityController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping("/datafile/moveravailability/{mover}")
    public ModelAndView availability(@PathVariable("mover") final String mover, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return switch (authorization) {
            case LOGIN -> new ModelAndView("forward:/do/login");
            case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
            case UNAUTHORIZED, ALLOWED -> null;
            };
        response.setHeader("Cache-Control", "no-store");
        var hours = 168;
        try {
            final var requested = request.getParameter("hours");
            if (requested != null && !requested.isBlank())
                hours = Math.min(Math.max(1, Integer.parseInt(requested)), 8760);
        } catch (final NumberFormatException ignored) {
        }
        final var result = JSON.createObjectNode();
        result.put("mover", mover);
        result.put("hours", hours);
        final var data = result.putArray("data");
        long up = 0, total = 0;
        try {
            for (final var point : backend.snapshots(mover, hours)) {
                final var row = data.addArray();
                row.add(point[0]);
                row.add(point[1]);
                if (point[1] == 1)
                    up++;
                total++;
            }
        } catch (final Exception ignored) {
        }
        result.put("uptime", total == 0 ? -1.0 : Math.round(1000.0 * up / total) / 10.0);
        try {
            response.setContentType("application/json; charset=UTF-8");
            response.setCharacterEncoding("UTF-8");
            JSON.writeValue(response.getWriter(), result);
        } catch (final java.io.IOException e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
        return null;
    }
}
