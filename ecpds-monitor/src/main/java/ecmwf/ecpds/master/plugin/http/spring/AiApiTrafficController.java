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

import java.util.Collections;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.ModelAndView;

import ecmwf.common.database.AiApiTraffic;
import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.ECMWFException;

/**
 * The AI &amp; API Traffic pages: the calls that web users made with personal access tokens (AI clients and the REST
 * API), per day, for all the web users or for one of them.
 */
@Controller
public class AiApiTrafficController {
    private static final String PATH = "/datafile/apitraffic";
    private static final Logger LOG = LogManager.getLogger(AiApiTrafficController.class);
    private final TrafficProvider traffic;

    @FunctionalInterface
    interface TrafficProvider {
        List<AiApiTraffic> get(String user) throws Exception;
    }

    @Autowired
    public AiApiTrafficController() {
        this(user -> user == null ? MasterManager.getDB().getAllAiApiTraffic()
                : MasterManager.getDB().getAiApiTrafficByUser(user));
    }

    AiApiTrafficController(final TrafficProvider traffic) {
        this.traffic = traffic;
    }

    @RequestMapping(PATH)
    public ModelAndView page(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        return handle(request, response, PATH, null);
    }

    @RequestMapping("/user/user/apitraffic/{id}")
    public ModelAndView userPage(final HttpServletRequest request, final HttpServletResponse response,
            @PathVariable("id") final String id) throws ECMWFException {
        return handle(request, response, request.getPathInfo(), id);
    }

    private ModelAndView handle(final HttpServletRequest request, final HttpServletResponse response, final String path,
            final String user) throws ECMWFException {
        switch (MonitorAuthorization.check(request, response, path)) {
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
        final var view = new ModelAndView("datafile/apitraffic");
        view.addObject("title", "AI & API Traffic");
        try {
            view.addObject("aiApiTrafficList", traffic.get(user));
            if (user != null) {
                view.addObject("aiApiTrafficUser", user);
            }
        } catch (final Exception e) {
            LOG.error("Failed to load AI & API traffic data", e);
            view.addObject("aiApiTrafficList", Collections.emptyList());
            view.addObject("aiApiTrafficError", QueryFailure.message(e, e.getMessage()));
        }
        return view;
    }
}
