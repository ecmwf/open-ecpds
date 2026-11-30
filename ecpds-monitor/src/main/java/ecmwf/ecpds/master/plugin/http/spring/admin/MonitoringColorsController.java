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

package ecmwf.ecpds.master.plugin.http.spring.admin;

import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.RequestMapping;

import ecmwf.ecpds.master.DataBaseInterface;
import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.controller.monitoring.MonitoringStatusColors;
import ecmwf.ecpds.master.plugin.http.services.monitoring.MonitoringColorsService;
import ecmwf.ecpds.master.plugin.http.spring.MonitorAuthorization;

/**
 * Spring migration of the monitoring status colors page.
 */
@Controller
public class MonitoringColorsController {
    private static final String PATH = "/admin/monitoringcolors";
    private static final String VIEW = "admin/monitoringcolors";

    @RequestMapping(PATH)
    public String handle(final HttpServletRequest request, final HttpServletResponse response, final Model model)
            throws ECMWFException {
        switch (MonitorAuthorization.check(request, response, PATH)) {
        case LOGIN:
            return "forward:/do/login";
        case LOGIN_NOAUTO:
            return "forward:/do/login?auto=false";
        case UNAUTHORIZED:
            return null;
        case ALLOWED:
            break;
        default:
            throw new IllegalStateException("Unknown authorization result");
        }

        model.addAttribute("title", "Monitoring Status Colors");
        final DataBaseInterface db;
        try {
            db = MasterManager.getDB();
        } catch (final Exception e) {
            model.addAttribute("mcError", "Unable to connect to the database: " + e.getMessage());
            model.addAttribute("statusColors", MonitoringStatusColors.colors(Map.of()));
            model.addAttribute("colorSettings", MonitoringStatusColors.settings());
            model.addAttribute("colorGroups", MonitoringStatusColors.groups());
            return VIEW;
        }
        final var result = MonitoringColorsService.process(db, "POST".equalsIgnoreCase(request.getMethod()),
                request::getParameter);
        if (result.error() != null) {
            model.addAttribute("mcError", result.error());
        }
        if (result.success() != null) {
            model.addAttribute("mcSuccess", result.success());
        }
        model.addAttribute("statusColors", result.colors());
        model.addAttribute("colorSettings", MonitoringStatusColors.settings());
        model.addAttribute("colorGroups", MonitoringStatusColors.groups());
        return VIEW;
    }
}
