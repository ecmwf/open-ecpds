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

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import javax.management.timer.Timer;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.ModelAndView;

import ecmwf.common.text.Format;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.home.datafile.TransferServerHome;
import ecmwf.ecpds.master.plugin.http.services.monitoring.RetrievalRatesService;
import ecmwf.ecpds.master.plugin.http.util.bean.Pair;

@Controller
public class RetrievalRatesController {
    private static final String PATH = "/datafile/monitoring";
    private static final Logger LOG = LogManager.getLogger(RetrievalRatesController.class);
    private final RetrievalRatesService.Backend backend;
    private final ServerProvider servers;

    @FunctionalInterface
    interface ServerProvider {
        Collection<Pair> get() throws Exception;
    }

    @Autowired
    public RetrievalRatesController() {
        this(RetrievalRatesService.defaultBackend(), () -> {
            final Collection<Pair> result = new ArrayList<>();
            result.add(new Pair("All", "All Transfer Servers"));
            for (final var server : TransferServerHome.findAll()) {
                result.add(new Pair(server.getName(),
                        server.getName() + " (" + (server.getActive() ? "active" : "not-active") + ")"));
            }
            return result;
        });
    }

    RetrievalRatesController(final RetrievalRatesService.Backend backend, final ServerProvider servers) {
        this.backend = backend;
        this.servers = servers;
    }

    @RequestMapping(PATH)
    public ModelAndView page(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException, IOException {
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
        final var now = System.currentTimeMillis();
        final var fromDate = parameter(request, "fromDate", Format.formatTime("yyyy-MM-dd", now - 4 * Timer.ONE_DAY));
        final var toDate = parameter(request, "toDate", Format.formatTime("yyyy-MM-dd", now));
        final var fromTime = parameter(request, "fromTime", "00:00:00");
        final var toTime = parameter(request, "toTime", "23:59:59");
        final var caller = parameter(request, "caller", "*");
        final var sourceHost = parameter(request, "sourceHost", "*");
        final var server = request.getParameter("transferServerName");
        final var perServer = parameter(request, "perTransferServer", "off");
        if (server == null) {
            final var view = new ModelAndView("datafile/retrievalrates");
            view.addObject("title", "Retrieval Rates");
            view.addObject("fromTime", fromTime);
            view.addObject("toTime", toTime);
            view.addObject("caller", caller);
            view.addObject("sourceHost", sourceHost);
            view.addObject("perTransferServer", isOn(perServer));
            try {
                view.addObject("servers", servers.get());
            } catch (final Exception e) {
                LOG.error("Problem getting TransferServers", e);
                view.addObject("servers", java.util.List.of(new Pair("All", "All Transfer Servers")));
            }
            return view;
        }
        try {
            final var result = RetrievalRatesService.search(new RetrievalRatesService.Criteria(fromDate, fromTime,
                    toDate, toTime, server, isOn(perServer), caller, sourceHost), backend);
            final var view = new ModelAndView("datafile/retrievalrates-result");
            view.addObject("title", "Data");
            view.addObject("option", result.option());
            view.addObject("caller", result.caller());
            view.addObject("sourceHost", result.sourceHost());
            view.addObject("transferServerName", result.transferServerName());
            view.addObject("ratesList", result.rates());
            return view;
        } catch (final Exception e) {
            request.setAttribute("ecmwf.request.exception", e);
            LOG.error("Server Error", e);
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Server Error");
            return null;
        }
    }

    private static String parameter(final HttpServletRequest request, final String name, final String fallback) {
        final var value = request.getParameter(name);
        return value == null ? fallback : value;
    }

    private static boolean isOn(final String value) {
        return "on".equalsIgnoreCase(value) || "true".equalsIgnoreCase(value) || "yes".equalsIgnoreCase(value);
    }
}
