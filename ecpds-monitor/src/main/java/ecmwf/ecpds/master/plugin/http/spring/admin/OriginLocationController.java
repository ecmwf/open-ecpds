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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.ModelAndView;

import ecmwf.ecpds.master.DataBaseInterface;
import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.services.monitoring.OriginLocationService;
import ecmwf.ecpds.master.plugin.http.spring.MonitorAuthorization;

@Controller
public class OriginLocationController {
    private static final String PATH = "/admin/origin";
    private final DatabaseProvider database;
    private final OriginLocationService.Resolver resolver;

    @FunctionalInterface
    interface DatabaseProvider {
        DataBaseInterface get() throws Exception;
    }

    @Autowired
    public OriginLocationController() {
        this(MasterManager::getDB, new OriginLocationService.Resolver() {
            public String host() throws Exception {
                return MasterManager.getMI().getLiveTransferOriginHost();
            }

            public double[] location() throws Exception {
                return MasterManager.getMI().getAutomaticLiveTransferOrigin();
            }
        });
    }

    OriginLocationController(final DatabaseProvider database, final OriginLocationService.Resolver resolver) {
        this.database = database;
        this.resolver = resolver;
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
        final var view = new ModelAndView("admin/origin");
        view.addObject("title", "Origin Location");
        DataBaseInterface db = null;
        try {
            db = database.get();
        } catch (final Exception e) {
            view.addObject("olError", "Unable to connect to the database: " + e.getMessage());
        }
        OriginLocationService.process(db, "POST".equalsIgnoreCase(request.getMethod()), request::getParameter,
                view::addObject, resolver);
        return view;
    }
}
