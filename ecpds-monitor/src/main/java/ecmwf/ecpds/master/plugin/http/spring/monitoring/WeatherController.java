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

package ecmwf.ecpds.master.plugin.http.spring.monitoring;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.ModelAndView;

import com.fasterxml.jackson.databind.ObjectMapper;

import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.dao.Util;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.spring.MonitorAuthorization;

/** Provides the authenticated weather viewer snapshot. */
@Controller
public class WeatherController {
    private static final String PATH = "/monitoring/weather";
    private static final Logger LOG = LogManager.getLogger(WeatherController.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private final WeatherBackend backend;

    @Autowired
    public WeatherController() {
        this((user, full) -> MasterManager.getMI().getWeatherViewer(Util.getECpdsSessionFromObject(user), full));
    }

    WeatherController(final WeatherBackend backend) {
        this.backend = backend;
    }

    @FunctionalInterface
    interface WeatherBackend {
        Object get(User user, boolean full) throws Exception;
    }

    @RequestMapping(PATH)
    public ModelAndView handle(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        switch (MonitorAuthorization.check(request, response, PATH)) {
        case LOGIN:
            return new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO:
            return new ModelAndView("forward:/do/login?auto=false");
        case UNAUTHORIZED:
            return null;
        case ALLOWED:
            break;
        default:
            throw new IllegalStateException("Unknown authorization result");
        }
        response.setHeader("Cache-Control", "no-store");
        response.setContentType("application/json;charset=UTF-8");
        try {
            final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
            final var snapshot = backend.get(user, !"true".equals(request.getParameter("stateOnly")));
            JSON.writeValue(response.getWriter(), snapshot);
        } catch (final Exception e) {
            LOG.warn("Weather viewer unavailable", e);
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        }
        return null;
    }
}
