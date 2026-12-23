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
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Collection;
import java.util.Date;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.servlet.ModelAndView;

import ecmwf.common.database.DataBaseCursor;
import ecmwf.common.database.ECpdsBase;
import ecmwf.common.database.GribSnapshotStore;
import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.dao.Util;
import ecmwf.ecpds.master.plugin.http.home.transfer.DataTransferHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.DestinationHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.DataTransfer;
import ecmwf.ecpds.master.plugin.http.model.users.User;

@Controller
public class DestinationTransferListController {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Logger LOG = LogManager.getLogger(DestinationTransferListController.class);
    private static final String FILTERS = DestinationTransferListController.class.getName() + ".filters";
    private static final int[] SORT_COLS = { 0, 1, 2, 3, 4, 5, 6, 2, 8, 11, 9, 10, 2, 2, 12, 13 };

    record Filter(String destination, String disseminationStream, String dataStream, String dataTime, String status,
            String search, Date date, boolean hasAccess) {
    }

    interface Backend {
        Collection<? extends DataTransfer> find(Filter filter, DataBaseCursor cursor) throws Exception;

        boolean hasActiveHosts(String destination) throws Exception;

        default List<GribSnapshotStore.Generation> snapshots(final List<Long> ids) throws Exception {
            return List.of();
        }
    }

    private final MessageSource messages;
    private final Backend backend;

    @Autowired
    public DestinationTransferListController(final MessageSource messages) {
        this(messages, new Backend() {
            public Collection<? extends DataTransfer> find(final Filter f, final DataBaseCursor cursor)
                    throws Exception {
                if (cursor == null)
                    return DataTransferHome.findByFilter(f.destination(), f.disseminationStream(), f.dataStream(),
                            f.dataTime(), f.status(), f.hasAccess(), f.search(), f.date());
                return DataTransferHome.findByFilter(f.destination(), f.disseminationStream(), f.dataStream(),
                        f.dataTime(), f.status(), f.hasAccess(), f.search(), f.date(), cursor);
            }

            public boolean hasActiveHosts(final String destination) throws Exception {
                return DestinationHome.findByPrimaryKey(destination).getHasActiveDisseminationHosts();
            }

            public List<GribSnapshotStore.Generation> snapshots(final List<Long> ids) throws Exception {
                return MasterManager.getDI().getLatestGribSnapshots(ids);
            }
        });
    }

    DestinationTransferListController(final MessageSource messages, final Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    @GetMapping(value = "/transfer/destination", params = { "json=dataList" })
    public ModelAndView list(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException, IOException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        final var destination = value(request, "", "destinationName");
        if (!DestinationSelectionController.canRead(destination, request, messages)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        final var filter = filter(request, destination);
        final var start = Math.max(0, number(request.getParameter("start"), 0));
        final var requestedLength = number(request.getParameter("length"), 25);
        final var length = requestedLength < 1 ? 25 : requestedLength;
        var index = number(request.getParameter("order[0][column]"), 2);
        if (index < 0 || index >= SORT_COLS.length)
            index = 2;
        final var end = (int) Math.min(Integer.MAX_VALUE, (long) start + length);
        final var cursor = new DataBaseCursor(String.valueOf(SORT_COLS[index]),
                "asc".equalsIgnoreCase(request.getParameter("order[0][dir]")) ? "1" : "2", start, end);
        final var root = JSON.createObjectNode();
        root.put("draw", number(request.getParameter("draw"), 1));
        final var selected = Set.copyOf(DestinationSelectionController.selected(request.getSession(), destination));
        root.put("totalSelected", selected.size());
        final var selectedIds = root.putArray("selectedIds");
        final var data = root.putArray("data");
        try {
            // Tell the user which rule is wrong instead of a generic failure
            ECpdsBase.validateDestinationTransferSearch(value(request, destination, "fileNameSearch"));
        } catch (final IOException e) {
            root.put("recordsTotal", 0);
            root.put("recordsFiltered", 0);
            root.put("error", QueryFailure.message(e, e.getMessage()));
            response.setContentType("application/json; charset=UTF-8");
            JSON.writeValue(response.getWriter(), root);
            return null;
        }
        try {
            final var transfers = backend.find(filter, cursor);
            final var total = Util.getCollectionSizeFrom(transfers);
            root.put("recordsTotal", total);
            root.put("recordsFiltered", total);
            boolean activeHosts;
            try {
                activeHosts = backend.hasActiveHosts(destination);
            } catch (final Exception e) {
                LOG.warn("Cannot determine active hosts for destination {}", destination, e);
                activeHosts = false;
            }
            final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
            final var host = request.getServerName();
            final var memberState = !access(user, "nonmemberstate.basepath", request);
            Map<Long, GribSnapshotStore.Generation> indexes = Map.of();
            try {
                indexes = snapshots(transfers, backend, user, host, memberState);
            } catch (final Exception failure) {
                LOG.warn("Cannot determine published GRIB indexes for destination {}", destination, failure);
            }
            for (final var transfer : transfers) {
                if (selected.contains(transfer.getId()))
                    selectedIds.add(transfer.getId());
                final var row = data.addArray();
                addColumns(row, transfer, user, host, request.getContextPath(), activeHosts, memberState);
                try {
                    final var snapshot = indexes.get(Long.parseLong(transfer.getId()));
                    if (DestinationGribIndexController.matches(transfer, snapshot)
                            && DestinationTransferRows.canInspect(transfer, user, host, memberState)) {
                        row.set(5, JSON.getNodeFactory().textNode(row.get(5).asText()
                                + DestinationGribIndexController.button(transfer, snapshot, request.getContextPath())));
                    }
                } catch (final NumberFormatException ignored) {
                    // Invalid identifiers cannot have a corresponding action.
                }
                row.add(DestinationTransferRows.buildSelectHtml(transfer));
                row.add(DestinationTransferRows.escapeHtml(transfer.getDeliveredName()));
                row.add(transfer.getRequeueCount() + 1);
            }
        } catch (final Exception e) {
            LOG.warn("Cannot load transfers for destination {}", destination, e);
            data.removeAll();
            selectedIds.removeAll();
            root.put("recordsTotal", 0);
            root.put("recordsFiltered", 0);
            root.put("error", QueryFailure.message(e, "Could not load transfers."));
        }
        response.setContentType("application/json; charset=UTF-8");
        JSON.writeValue(response.getWriter(), root);
        return null;
    }

    static Map<Long, GribSnapshotStore.Generation> snapshots(final Collection<? extends DataTransfer> transfers,
            final Backend backend, final User user, final String host, final boolean memberState) throws Exception {
        final var ids = new ArrayList<Long>();
        for (final var transfer : transfers) {
            if (DestinationTransferRows.canInspect(transfer, user, host, memberState)) {
                try {
                    ids.add(Long.parseLong(transfer.getId()));
                } catch (final NumberFormatException ignored) {
                    // Invalid identifiers cannot have a corresponding action.
                }
            }
        }
        final Map<Long, GribSnapshotStore.Generation> indexes = new HashMap<>();
        for (int first = 0; first < ids.size(); first += 256) {
            for (final var snapshot : backend
                    .snapshots(new ArrayList<>(ids.subList(first, Math.min(first + 256, ids.size()))))) {
                indexes.put(snapshot.owner().transfer(), snapshot);
            }
        }
        return indexes;
    }

    @GetMapping(value = "/transfer/destination", params = { "json=idList" })
    public ModelAndView ids(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException, IOException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        final var destination = value(request, "", "destinationName");
        if (!DestinationSelectionController.canRead(destination, request, messages)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        final var root = JSON.createObjectNode();
        final var ids = root.putArray("ids");
        try {
            for (final var transfer : backend.find(filter(request, destination), null)) {
                if (!transfer.getExpired())
                    ids.add(transfer.getId());
            }
        } catch (final Exception e) {
            LOG.warn("Cannot load transfer IDs for destination {}", destination, e);
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            root.put("error", QueryFailure.message(e, "Could not load transfers."));
            ids.removeAll();
        }
        response.setContentType("application/json; charset=UTF-8");
        JSON.writeValue(response.getWriter(), root);
        return null;
    }

    private Filter filter(final HttpServletRequest request, final String destination) {
        final var dateValue = value(request, destination, "date");
        Date date = null;
        if (!dateValue.isEmpty() && !"All".equalsIgnoreCase(dateValue)) {
            try {
                date = new SimpleDateFormat("yyyy-MM-dd").parse(dateValue);
            } catch (final ParseException ignored) {
                // Preserve legacy behavior for an invalid date filter.
            }
        }
        return new Filter(destination, value(request, destination, "disseminationStream"),
                value(request, destination, "dataStream"), value(request, destination, "dataTime"),
                value(request, destination, "status"), value(request, destination, "fileNameSearch"), date,
                access((User) request.getSession().getAttribute(User.SESSION_KEY), "datatransfer.basepath", request));
    }

    boolean access(final User user, final String key, final HttpServletRequest request) {
        final var path = messages.getMessage(key, null, "", request.getLocale());
        return !path.isEmpty() && MonitorNavigation.canAccess(user, request.getServerName(), path);
    }

    static void addColumns(final ArrayNode row, final DataTransfer transfer, final User user, final String host,
            final String contextPath, final boolean activeHosts, final boolean memberState) {
        final var hostName = transfer.getHostName();
        final var canHost = hostName != null && !hostName.contains("/") && !hostName.contains("\\")
                && !hostName.contains("?") && !hostName.contains("#")
                && MonitorNavigation.canAccess(user, host, "/do/transfer/host/" + hostName);
        final var transferId = transfer.getId();
        final var canTransfer = transferId != null && transferId.matches("[0-9]+")
                && MonitorNavigation.canAccess(user, host, "/do/transfer/data/" + transferId);
        row.add(DestinationTransferRows.buildErrHtml(transfer));
        row.add(DestinationTransferRows.buildHostHtml(transfer, contextPath, canHost));
        row.add(DestinationTransferRows.buildScheduledTimeHtml(transfer));
        row.add(DestinationTransferRows.buildStartTimeHtml(transfer));
        row.add(DestinationTransferRows.buildFinishTimeHtml(transfer));
        row.add(DestinationTransferRows.buildTargetHtml(transfer, contextPath, canTransfer)
                + (DestinationTransferRows.canInspect(transfer, user, host, memberState)
                        ? DestinationTransferRows.buildInspectorButton(transfer, contextPath) : ""));
        row.add(DestinationTransferRows.buildTimeStepHtml(transfer));
        row.add(DestinationTransferRows.buildProgressHtml(transfer));
        row.add(DestinationTransferRows.buildRateHtml(transfer));
        row.add(DestinationTransferRows.buildSizeHtml(transfer));
        row.add(DestinationTransferRows.buildStatusHtml(transfer, memberState));
        row.add(String.valueOf(transfer.getPriority()));
        row.add(DestinationTransferRows.buildActionsHtml(transfer, activeHosts, memberState));
    }

    private static String value(final HttpServletRequest request, final String destination, final String name) {
        final var session = request.getSession();
        final var key = FILTERS + "." + destination + "." + name;
        synchronized (session) {
            final var input = request.getParameter(name);
            final var previous = input == null ? (String) session.getAttribute(key) : input.trim();
            final var result = previous == null ? "" : previous;
            session.setAttribute(key, result);
            return result;
        }
    }

    private static int number(final String input, final int fallback) {
        try {
            return Integer.parseInt(input);
        } catch (final NumberFormatException e) {
            return fallback;
        }
    }

    private static ModelAndView denial(final MonitorAuthorization.Result auth) {
        return switch (auth) {
        case LOGIN -> new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
        case UNAUTHORIZED, ALLOWED -> null;
        };
    }
}
