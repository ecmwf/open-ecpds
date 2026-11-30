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

import java.util.Arrays;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.servlet.ModelAndView;

import com.fasterxml.jackson.databind.ObjectMapper;

import ecmwf.common.database.GeoIpData;
import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.ECMWFException;

@Controller
public class HostGeoIpController {
    private static final String PATH = "/transfer/host/edit/geoIp";
    private static final Logger LOG = LogManager.getLogger(HostGeoIpController.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private final Backend backend;

    interface Backend {
        List<GeoIpData> locate(List<String> ips) throws Exception;
    }

    @Autowired
    public HostGeoIpController() {
        this(ips -> MasterManager.getDB().geoLocateIps(ips));
    }

    HostGeoIpController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping(PATH)
    public ModelAndView lookup(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, PATH);
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return switch (authorization) {
            case LOGIN -> new ModelAndView("forward:/do/login");
            case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
            case UNAUTHORIZED, ALLOWED -> null;
            };
        response.setHeader("Cache-Control", "no-store");
        final var result = JSON.createArrayNode();
        final var parameter = request.getParameter("ips");
        if (parameter != null && !parameter.isBlank()) {
            final var ips = Arrays.stream(parameter.split(",")).map(String::trim).filter(s -> !s.isEmpty()).limit(100)
                    .toList();
            try {
                for (final var location : backend.locate(ips)) {
                    final var node = result.addObject();
                    node.put("ip", location.ip());
                    if (location.lat() != null && location.lon() != null) {
                        node.put("lat", location.lat());
                        node.put("lon", location.lon());
                    } else {
                        node.putNull("lat");
                        node.putNull("lon");
                    }
                    node.put("geo", location.geo() == null ? "" : location.geo());
                }
            } catch (final Exception e) {
                LOG.warn("GeoIP lookup failed for {} IPs: {}", ips.size(), e.getMessage());
            }
        }
        try {
            response.setContentType("application/json; charset=UTF-8");
            response.setCharacterEncoding("UTF-8");
            JSON.writeValue(response.getWriter(), result);
        } catch (final Exception e) {
            LOG.error("Failed to write GeoIP JSON response", e);
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
        return null;
    }
}
