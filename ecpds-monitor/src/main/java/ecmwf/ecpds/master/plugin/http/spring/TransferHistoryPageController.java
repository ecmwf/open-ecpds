/*
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in in writing, software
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

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.servlet.ModelAndView;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.dao.Util;
import ecmwf.ecpds.master.plugin.http.home.transfer.DestinationHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.Destination;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.util.bean.Pair;

/** Destination history page, enabled with the list endpoint and transfer detail pages. */
@Controller
public class TransferHistoryPageController {
    private static final Logger LOG = LogManager.getLogger(TransferHistoryPageController.class);

    interface Backend {
        List<Pair> destinations() throws Exception;

        Destination destination(String name) throws Exception;
    }

    private final MessageSource messages;
    private final Backend backend;

    @Autowired
    public TransferHistoryPageController(final MessageSource messages) {
        this(messages, new Backend() {
            public List<Pair> destinations() throws Exception {
                return new ArrayList<>(
                        Util.getDestinationPairList(DestinationHome.findAllNamesAndComments(), List.of()));
            }

            public Destination destination(final String name) throws Exception {
                return DestinationHome.findByPrimaryKey(name);
            }
        });
    }

    TransferHistoryPageController(final MessageSource messages, final Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    @GetMapping("/transfer/history")
    public ModelAndView page(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return switch (auth) {
            case LOGIN -> new ModelAndView("forward:/do/login");
            case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
            case UNAUTHORIZED, ALLOWED -> null;
            };
        response.setHeader("Cache-Control", "no-store");
        final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
        final var privileged = TransferHistoryRowsController.canListTransfers(user, request, messages)
                && TransferHistoryRowsController.unrestricted(user, request, messages);
        try {
            final var options = backend.destinations().stream().filter(pair -> privileged
                    || DestinationSelectionController.canRead(String.valueOf(pair.getName()), request, messages))
                    .toList();
            final var session = request.getSession();
            final var selected = request.getParameter("destinationName");
            final var savedDestination = session.getAttribute("destinationName");
            var name = selected != null ? selected.trim() : savedDestination instanceof String text ? text : "";
            if (!name.isEmpty()) {
                final var candidate = name;
                if (options.stream().noneMatch(pair -> candidate.equals(pair.getName()))) {
                    if (selected != null) {
                        response.setStatus(HttpServletResponse.SC_NOT_FOUND);
                        return null;
                    }
                    name = "";
                }
            }
            if (name.isEmpty() && !options.isEmpty())
                name = String.valueOf(options.getFirst().getName());
            final var requestedDate = request.getParameter("date");
            final var savedDate = session.getAttribute("date");
            final var rawDate = requestedDate != null ? requestedDate.trim()
                    : savedDate instanceof String text ? text : "";
            LocalDate date;
            try {
                date = rawDate.isBlank() || "All".equals(rawDate) ? LocalDate.now() : LocalDate.parse(rawDate);
            } catch (final DateTimeParseException e) {
                if (requestedDate != null)
                    throw e;
                date = LocalDate.now();
            }
            session.setAttribute("destinationName", name);
            session.setAttribute("date", date.toString());
            final var view = new ModelAndView("transfer/history-list");
            view.addObject("title", "Transfer History");
            view.addObject("destinationOptions", options);
            view.addObject("selectedDestinationName", name);
            view.addObject("selectedDate", date.toString());
            view.addObject("selectedMode", "productDate".equals(request.getParameter("mode")) ? "productDate" : "");
            final var today = LocalDate.now();
            view.addObject("dateOptions",
                    java.util.stream.IntStream.range(0, 9).mapToObj(i -> today.minusDays(i).toString()).toList());
            if ("true".equals(request.getParameter("fromDestination")) && !name.isEmpty()) {
                Object destination = Map.of("name", name);
                if (DestinationSelectionController.canRead(name, request, messages)) {
                    try {
                        final var loaded = backend.destination(name);
                        if (loaded != null)
                            destination = loaded;
                    } catch (final Exception e) {
                        LOG.warn("Unable to load destination header for {}", name, e);
                    }
                }
                view.addObject("destination", destination);
            }
            return view;
        } catch (final DateTimeParseException e) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        } catch (final Exception e) {
            throw new ECMWFException("Could not load transfer history", e);
        }
    }
}
