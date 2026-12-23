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
import java.util.Map;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.servlet.ModelAndView;

import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.controller.transfer.destination.DestinationAccess;
import ecmwf.ecpds.master.plugin.http.home.transfer.DestinationHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.DataTransfer;
import ecmwf.ecpds.master.plugin.http.model.users.User;

@Controller
public class DestinationBasketListController {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Logger LOG = LogManager.getLogger(DestinationBasketListController.class);

    interface Backend {
        Map<String, DataTransfer> load(Collection<String> ids, String destination) throws Exception;

        boolean hasActiveHosts(String destination) throws Exception;
    }

    private final MessageSource messages;
    private final Backend backend;

    @Autowired
    public DestinationBasketListController(final MessageSource messages) {
        this(messages, new Backend() {
            public Map<String, DataTransfer> load(final Collection<String> ids, final String destination)
                    throws Exception {
                return DestinationAccess.loadTransfers(ids, destination);
            }

            public boolean hasActiveHosts(final String destination) throws Exception {
                return DestinationHome.findByPrimaryKey(destination).getHasActiveDisseminationHosts();
            }
        });
    }

    DestinationBasketListController(final MessageSource messages, final Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    @GetMapping(value = "/transfer/destination", params = "json=validateList")
    public ModelAndView list(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException, IOException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return switch (auth) {
            case LOGIN -> new ModelAndView("forward:/do/login");
            case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
            case UNAUTHORIZED, ALLOWED -> null;
            };
        response.setHeader("Cache-Control", "no-store");
        final var destination = request.getParameter("destinationName");
        if (!DestinationSelectionController.canRead(destination, request, messages)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        final var root = JSON.createObjectNode();
        root.put("draw", number(request.getParameter("draw"), 1));
        final var selectedIds = root.putArray("selectedIds");
        final var data = root.putArray("data");
        try {
            final var selected = DestinationSelectionController.selected(request.getSession(), destination);
            final var transfers = new ArrayList<>(backend.load(selected, destination).values());
            final var sortColumn = number(request.getParameter("order[0][column]"), -1);
            if (sortColumn >= 0 && sortColumn <= 11) {
                transfers.sort(DestinationTransferSort.comparatorForColumn(sortColumn,
                        !"desc".equalsIgnoreCase(request.getParameter("order[0][dir]"))));
            }
            root.put("recordsTotal", transfers.size());
            root.put("recordsFiltered", transfers.size());
            final var start = Math.min(transfers.size(), Math.max(0, number(request.getParameter("start"), 0)));
            final var requestedLength = number(request.getParameter("length"), 25);
            final var length = requestedLength < 1 ? 25 : requestedLength;
            final var end = (int) Math.min(transfers.size(), (long) start + length);
            boolean active;
            try {
                active = backend.hasActiveHosts(destination);
            } catch (final Exception e) {
                LOG.warn("Cannot determine active hosts for destination {}", destination, e);
                active = false;
            }
            final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
            final var nonmember = messages.getMessage("nonmemberstate.basepath", null, "", request.getLocale());
            final var member = nonmember.isEmpty()
                    || !MonitorNavigation.canAccess(user, request.getServerName(), nonmember);
            for (final var transfer : transfers.subList(start, end)) {
                final var id = transfer.getId();
                selectedIds.add(id);
                final var row = data.addArray();
                DestinationTransferListController.addColumns(row, transfer, user, request.getServerName(),
                        request.getContextPath(), active, member);
                if (id == null || !id.matches("[0-9]+")) {
                    row.add("");
                } else {
                    row.add("<span class=\"batch-select\" data-transfer-id=\"" + id + "\" onclick=\"select(this,'" + id
                            + "')\" style=\"cursor:pointer\" title=\"Toggle batch selection\">"
                            + "<i class=\"bi bi-star fs-6\"></i></span> "
                            + "<button type=\"button\" class=\"btn btn-link btn-sm p-0 text-danger\" "
                            + "onclick=\"removeFromBasket('" + id
                            + "')\" title=\"Remove from selection\" aria-label=\"Remove from selection\">"
                            + "<i class=\"bi bi-x-circle\"></i></button>");
                }
            }
        } catch (final Exception e) {
            LOG.warn("Cannot load selected transfers for destination {}", destination, e);
            root.put("recordsTotal", 0);
            root.put("recordsFiltered", 0);
            root.put("error", QueryFailure.message(e, "Could not load selected transfers."));
            data.removeAll();
            selectedIds.removeAll();
        }
        response.setContentType("application/json; charset=UTF-8");
        JSON.writeValue(response.getWriter(), root);
        return null;
    }

    private static int number(final String value, final int fallback) {
        try {
            return Integer.parseInt(value);
        } catch (final NumberFormatException e) {
            return fallback;
        }
    }
}
