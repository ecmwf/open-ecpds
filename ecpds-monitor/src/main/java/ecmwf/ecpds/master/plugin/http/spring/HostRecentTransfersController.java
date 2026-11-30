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

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.servlet.ModelAndView;

import com.fasterxml.jackson.databind.ObjectMapper;

import ecmwf.common.database.DataBaseCursor;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.home.transfer.DataTransferHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.DestinationHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.HostHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.DataTransfer;
import ecmwf.ecpds.master.plugin.http.model.transfer.Destination;
import ecmwf.ecpds.master.plugin.http.model.transfer.Host;

@Controller
public class HostRecentTransfersController {
    private static final String PATH = "/transfer/host/edit/recentTransfers/{hostId}";
    private static final int LIMIT = 50;
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Logger LOG = LogManager.getLogger(HostRecentTransfersController.class);
    private final Backend backend;

    interface Backend {
        Host host(String id) throws Exception;

        Collection<Destination> destinations(Host host) throws Exception;

        Collection<? extends DataTransfer> transfers(String destination, DataBaseCursor cursor) throws Exception;

        Collection<? extends DataTransfer> last(Host host) throws Exception;
    }

    @Autowired
    public HostRecentTransfersController() {
        this(new Backend() {
            public Host host(final String id) throws Exception {
                return HostHome.findByPrimaryKey(id);
            }

            public Collection<Destination> destinations(final Host host) throws Exception {
                return DestinationHome.findByHost(host);
            }

            public Collection<? extends DataTransfer> transfers(final String destination, final DataBaseCursor cursor)
                    throws Exception {
                return DataTransferHome.findByFilter(destination, DataTransferHome.ALL, DataTransferHome.ALL,
                        DataTransferHome.ALL, DataTransferHome.ALL, true, null, null, cursor);
            }

            public Collection<? extends DataTransfer> last(final Host host) throws Exception {
                return DataTransferHome.findLastByHost(host, LIMIT);
            }
        });
    }

    HostRecentTransfersController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping(PATH)
    public ModelAndView recent(@PathVariable("hostId") final String hostId, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return switch (authorization) {
            case LOGIN -> new ModelAndView("forward:/do/login");
            case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
            case UNAUTHORIZED, ALLOWED -> null;
            };
        response.setHeader("Cache-Control", "no-store");
        final var result = JSON.createArrayNode();
        try {
            if (hostId != null && !hostId.isBlank()) {
                final var host = backend.host(hostId);
                Collection<Destination> destinations;
                try {
                    destinations = backend.destinations(host);
                } catch (final Exception e) {
                    LOG.debug("Cannot find destinations for host {}", hostId, e);
                    destinations = null;
                }
                final List<DataTransfer> merged = new ArrayList<>();
                if (destinations != null) {
                    final var cursor = new DataBaseCursor("2", "2", 0, LIMIT);
                    for (final var destination : destinations) {
                        try {
                            merged.addAll(backend.transfers(destination.getName(), cursor));
                        } catch (final Exception e) {
                            LOG.debug("Cannot find transfers for destination {}", destination.getName(), e);
                        }
                    }
                }
                if (merged.isEmpty())
                    merged.addAll(backend.last(host));
                else
                    merged.sort(Comparator.comparing(DataTransfer::getScheduledTime,
                            Comparator.nullsLast(Comparator.reverseOrder())));
                for (final var transfer : merged.stream().limit(LIMIT).toList()) {
                    final var row = result.addObject();
                    row.put("id", String.valueOf(transfer.getId()));
                    row.put("target", safe(transfer.getTarget()));
                    row.put("destination", safe(transfer.getDestinationName()));
                    row.put("statusCode", safe(transfer.getStatusCode()));
                    try {
                        final var file = transfer.getDataFile();
                        row.put("dataFileName", file == null ? "" : safe(file.getOriginal()));
                    } catch (final Exception e) {
                        row.put("dataFileName", "");
                    }
                }
            }
        } catch (final Exception e) {
            LOG.debug("Cannot load recent transfers", e);
        }
        try {
            response.setContentType("application/json; charset=UTF-8");
            response.setCharacterEncoding("UTF-8");
            JSON.writeValue(response.getWriter(), result);
        } catch (final Exception e) {
            LOG.error("Cannot write recent transfers", e);
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
        return null;
    }

    private static String safe(final Object value) {
        return value == null ? "" : value.toString();
    }
}
