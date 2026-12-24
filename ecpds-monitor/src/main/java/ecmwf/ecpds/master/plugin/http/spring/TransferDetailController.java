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
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.servlet.ModelAndView;
import ecmwf.common.database.TransferStatistics;
import ecmwf.common.database.TransferTrace;
import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.dao.Util;
import ecmwf.ecpds.master.plugin.http.home.transfer.DataTransferHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.DestinationHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.DataTransfer;
import ecmwf.ecpds.master.plugin.http.model.transfer.Destination;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.transfer.StatusFactory;

/** Transfer detail model; enabled after the Jakarta view is complete. */
@Controller
public class TransferDetailController {
    private static final Logger LOG = LogManager.getLogger(TransferDetailController.class);
    private final MessageSource messages;
    private final Backend backend;

    interface Backend {
        DataTransfer transfer(String id) throws ECMWFException;

        Destination destination(String name) throws ECMWFException;

        Map<String, String> lifecycle(long id) throws Exception;

        List<TransferStatistics> statistics(long id) throws Exception;

        List<TransferTrace> traces(long id) throws Exception;

        Collection<DataTransfer> older(DataTransfer transfer) throws Exception;
    }

    @Autowired
    public TransferDetailController(final MessageSource messages) {
        this(messages, new Backend() {
            public DataTransfer transfer(final String id) throws ECMWFException {
                return DataTransferHome.findByPrimaryKey(id);
            }

            public Destination destination(final String name) throws ECMWFException {
                return DestinationHome.findByPrimaryKey(name);
            }

            public Map<String, String> lifecycle(final long id) throws Exception {
                return Util.storageLifecycle(id);
            }

            public List<TransferStatistics> statistics(final long id) throws Exception {
                return MasterManager.getDB().getTransferStatisticsByDataTransferId(id);
            }

            public List<TransferTrace> traces(final long id) throws Exception {
                return MasterManager.getDB().getTransferTraceByDataTransferId(id);
            }

            public Collection<DataTransfer> older(final DataTransfer transfer) throws Exception {
                return transfer.getOlderTransfersForSameDataFile();
            }
        });
    }

    TransferDetailController(final MessageSource messages, final Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    @GetMapping("/transfer/data/{id:[0-9]+}")
    public ModelAndView detail(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException, IOException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return switch (auth) {
            case LOGIN -> new ModelAndView("forward:/do/login");
            case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
            case UNAUTHORIZED, ALLOWED -> null;
            };
        response.setHeader("Cache-Control", "no-store");
        final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
        final long recordId;
        try {
            recordId = Long.parseLong(id);
        } catch (final NumberFormatException e) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return null;
        }
        final DataTransfer transfer;
        try {
            transfer = backend.transfer(id);
        } catch (final ECMWFException e) {
            if (!MonitorErrorController.isMissingRecord(e, "DataTransfer", recordId))
                throw e;
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return null;
        }
        final var privileged = TransferHistoryRowsController.canListTransfers(user, request, messages);
        if (!(privileged && user.hasAccess("/do/transfer/history/")
                && TransferHistoryRowsController.unrestricted(user, request, messages))
                && !DestinationSelectionController.canRead(transfer.getDestinationName(), request, messages)) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return null;
        }
        transfer.setUser(user);
        final var file = transfer.getDataFile();
        final var now = new Date();
        final var scheduled = transfer.getScheduledTime();
        final var queue = transfer.getQueueTime();
        final var status = transfer.getStatusCode();
        final var view = new ModelAndView("transfer/data-detail");
        view.addObject("title", "Data Transfer " + id + " for destination " + transfer.getDestinationName());
        view.addObject("datatransfer", transfer);
        view.addObject("datafile", file);
        final var showScheduleNow = privileged
                && (StatusFactory.WAIT.equals(status) || StatusFactory.RETR.equals(status))
                && ((scheduled != null && now.before(scheduled)) || (queue != null && now.before(queue)));
        view.addObject("showScheduleNow", showScheduleNow);
        view.addObject("showFileSize", privileged || scheduled != null && now.after(scheduled));
        view.addObject("privileged", privileged);
        if (!privileged)
            view.addObject("memberStateStatus",
                    StatusFactory.WAIT.equals(status) && scheduled != null && now.before(scheduled) ? "Planned"
                            : transfer.getMemberStateFormattedStatus());
        view.addObject("csrf", HostActionController.token(request.getSession()));
        view.addObject("canListTransfers",
                privileged && MonitorNavigation.canAccess(user, request.getServerName(), "/do/transfer/data"));
        view.addObject("canViewDestination", MonitorNavigation.canAccess(user, request.getServerName(),
                "/do/transfer/destination/" + transfer.getDestinationName()));
        view.addObject("canViewDataFile", MonitorNavigation.canAccess(user, request.getServerName(),
                "/do/datafile/datafile/" + transfer.getDataFileId()));
        view.addObject("canViewHost", transfer.getHostName() != null && MonitorNavigation.canAccess(user,
                request.getServerName(), "/do/transfer/host/" + transfer.getHostName()));
        view.addObject("canViewMover", transfer.getTransferServerName() != null && MonitorNavigation.canAccess(user,
                request.getServerName(), "/do/datafile/transferserver/" + transfer.getTransferServerName()));
        view.addObject("formattedTransferComment",
                HostFormattedOutput.render(transfer.getFormattedComment(), request.getContextPath()));
        view.addObject("formattedFileOriginal",
                HostFormattedOutput.render(file.getFormattedOriginal(), request.getContextPath()));
        Destination destination = null;
        try {
            destination = backend.destination(transfer.getDestinationName());
            view.addObject("destination", destination);
        } catch (final Exception e) {
            LOG.warn("Unable to load destination for transfer {}", id, e);
        }
        final var actionBase = "/operations/" + transfer.getDestinationName() + "/";
        view.addObject("transferActions",
                List.of(action(actionBase, id, "scheduleNow", "Schedule Now", "secondary", "bi-calendar-check",
                        showScheduleNow),
                        action(actionBase, id, "requeue", "Requeue", "success", "bi-arrow-repeat",
                                transfer.getCanBeRequeued()
                                        && (destination == null || destination.getHasActiveDisseminationHosts())),
                        action(actionBase, id, "interrupt", "Interrupt Retrieval", "warning", "bi-stop-circle",
                                StatusFactory.FETC.equals(status))));
        try {
            view.addObject("storageLifecycle", backend.lifecycle(Long.parseLong(file.getId())));
        } catch (final Exception e) {
            LOG.warn("Unable to load storage lifecycle for transfer {}", id, e);
            view.addObject("storageLifecycleError", "Unavailable");
        }
        try {
            view.addObject("transferStatisticsSections", sections(backend.statistics(Long.parseLong(id))));
        } catch (final Exception e) {
            LOG.warn("Unable to load transfer statistics for {}", id, e);
        }
        // What the transfer module reported about the attempts: remote texts, so only for who may open the
        // unsuccessful-transfers page of the destination (as the history comments are).
        if (user.hasAccess("/do/monitoring/unsuccessful/" + transfer.getDestinationName())) {
            try {
                final var traces = backend.traces(recordId);
                view.addObject("deliveryTraces", traces);
                if (traces == null || traces.isEmpty()) {
                    view.addObject("deliveryTraceNote", "No delivery trace is stored for this transfer (a trace is "
                            + "kept for failed attempts, and for every attempt when the host option ectrans.trace is "
                            + "\"all\"; it is kept 14 days).");
                }
            } catch (final Exception e) {
                LOG.warn("Unable to load the delivery traces for {}", id, e);
                view.addObject("deliveryTraceNote",
                        "The delivery traces could not be loaded just now (see the Monitor log).");
            }
        } else {
            view.addObject("deliveryTraceNote", "The delivery traces of this destination are shown to the users who may "
                    + "open its unsuccessful transfers (resource /do/monitoring/unsuccessful/"
                    + transfer.getDestinationName() + ").");
        }
        try {
            final var older = new ArrayList<DataTransfer>();
            final var hostLinks = new HashSet<String>();
            final var transferLinks = new HashSet<String>();
            for (final var item : backend.older(transfer)) {
                final var itemSchedule = item.getScheduledTime();
                if (!transfer.getDestinationName().equals(item.getDestinationName())
                        || (!privileged && (itemSchedule == null || !now.after(itemSchedule))))
                    continue;
                item.setUser(user);
                older.add(item);
                final var host = item.getHostName();
                if (host != null && !host.isBlank()
                        && MonitorNavigation.canAccess(user, request.getServerName(), "/do/transfer/host/" + host))
                    hostLinks.add(host);
                if (MonitorNavigation.canAccess(user, request.getServerName(), "/do/transfer/data/" + item.getId()))
                    transferLinks.add(item.getId());
            }
            view.addObject("identityTransfers", older);
            view.addObject("identityHostLinks", hostLinks);
            view.addObject("identityTransferLinks", transferLinks);
        } catch (final Exception e) {
            LOG.warn("Unable to load transfers for identity of transfer {}", id, e);
            view.addObject("identityTransfersError", true);
        }
        return view;
    }

    private static List<Map<String, Object>> sections(final List<TransferStatistics> stats) {
        final var sections = new ArrayList<Map<String, Object>>();
        for (final var leg : List.of("ACQUISITION", "DISSEMINATION", "UNKNOWN")) {
            final var rows = stats.stream().filter(row -> {
                final var value = row.getWeatherProvenanceUnavailable() ? null : row.getWeatherLeg();
                return "UNKNOWN".equals(leg) ? !"ACQUISITION".equals(value) && !"DISSEMINATION".equals(value)
                        : leg.equals(value);
            }).toList();
            if (!rows.isEmpty()) {
                final var groups = new LinkedHashMap<Integer, List<TransferStatistics>>();
                for (final var row : rows)
                    groups.computeIfAbsent(row.getRequeueHistory(), key -> new ArrayList<>()).add(row);
                sections.add(Map.of("id", leg.toLowerCase(java.util.Locale.ROOT), "title", switch (leg) {
                case "ACQUISITION" -> "Retrieval socket statistics";
                case "DISSEMINATION" -> "Dissemination socket statistics";
                default -> "Socket statistics - unidentified leg";
                }, "retrieval", "ACQUISITION".equals(leg), "rows", rows, "groups", new ArrayList<>(groups.values())));
            }

        }
        return sections;
    }

    private static Map<String, Object> action(final String base, final String id, final String name, final String label,
            final String color, final String icon, final boolean enabled) {
        return Map.of("name", name, "label", label, "color", color, "icon", icon, "enabled", enabled, "path",
                base + name + "/" + id);
    }
}
