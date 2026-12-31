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
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Collection;
import java.util.Date;
import java.util.Locale;
import java.util.Set;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.servlet.ModelAndView;
import com.fasterxml.jackson.databind.ObjectMapper;
import ecmwf.common.database.DataBaseCursor;
import ecmwf.common.database.ECpdsBase;
import ecmwf.common.text.Format;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.dao.Util;
import ecmwf.ecpds.master.plugin.http.home.transfer.DataTransferHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.DataTransfer;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.transfer.DestinationOption;

/** Global transfer list rows, enabled together with the transfer list page. */
@Controller
public class TransferListRowsController {
    private static final Logger LOG = LogManager.getLogger(TransferListRowsController.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int[] SORT_COLUMNS = { 0, 1, 2, 3, 2, 5, 6, 7 };
    private static final Set<String> STATUSES = Set.of("INIT", "SCHE", "FETC", "HOLD", "WAIT", "EXEC", "DONE", "RETR",
            "STOP", "FAIL", "INTR");
    private final Backend backend;

    interface Backend {
        Collection<DataTransfer> transfers(String status, Date date, String search, String type, DataBaseCursor cursor)
                throws Exception;
    }

    @Autowired
    public TransferListRowsController() {
        this((status, date, search, type, cursor) -> DataTransferHome.findByStatusIdAndDate(status, date, search,
                DestinationOption.getTypeIds(type), cursor));
    }

    TransferListRowsController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping(value = "/transfer/data", params = "json=list")
    public ModelAndView list(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return switch (auth) {
            case LOGIN -> new ModelAndView("forward:/do/login");
            case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
            case UNAUTHORIZED, ALLOWED -> null;
            };
        response.setHeader("Cache-Control", "no-store");
        final var status = request.getParameter("transferStatus") == null ? "EXEC"
                : request.getParameter("transferStatus");
        if (!STATUSES.contains(status)) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        final Date date;
        try {
            final var raw = request.getParameter("date");
            date = Date
                    .from((raw == null || raw.isBlank() || "All".equals(raw) ? LocalDate.now() : LocalDate.parse(raw))
                            .atStartOfDay(ZoneId.systemDefault()).toInstant());
        } catch (final DateTimeParseException e) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        final var search = request.getParameter("transferSearch") == null ? "" : request.getParameter("transferSearch");
        final var type = request.getParameter("transferType") == null ? "" : request.getParameter("transferType");
        if (!type.isEmpty() && DestinationOption.getTypes(true).stream()
                .noneMatch(entry -> type.equals(entry.getKey().toString()))) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        final var start = Math.max(0, Math.min(TransferHistoryRowsController.integer(request.getParameter("start"), 0),
                Integer.MAX_VALUE - 250));
        final var length = Math.max(1,
                Math.min(TransferHistoryRowsController.integer(request.getParameter("length"), 25), 250));
        final var col = TransferHistoryRowsController.integer(request.getParameter("order[0][column]"), 2);
        final var sort = col >= 0 && col < SORT_COLUMNS.length ? SORT_COLUMNS[col] : 2;
        final var cursor = new DataBaseCursor(Integer.toString(sort),
                "asc".equalsIgnoreCase(request.getParameter("order[0][dir]")) ? "1" : "2", start, start + length);
        final var result = JSON.createObjectNode();
        result.put("draw", TransferHistoryRowsController.integer(request.getParameter("draw"), 1));
        final var data = result.putArray("data");
        final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
        String queryError = null;
        try {
            ECpdsBase.validateDataTransferSearch(search);
        } catch (final IOException e) {
            queryError = QueryFailure.message(e, e.getMessage());
        }
        if (queryError != null) {
            result.put("recordsTotal", 0);
            result.put("recordsFiltered", 0);
            result.put("queryError", queryError);
        } else {
            try {
                final var transfers = backend.transfers(status, date, search, type, cursor);
                final var size = Util.getCollectionSizeFrom(transfers);
                result.put("recordsTotal", size);
                result.put("recordsFiltered", size);
                for (final var transfer : transfers) {
                    transfer.setUser(user);
                    final var row = data.addArray();
                    row.add(linkIfAllowed(request, user, "/do/transfer/destination", transfer.getDestinationName(),
                            transfer.getDestinationName()));
                    final var host = transfer.getHostName();
                    final var nickname = transfer.getHostNickName();
                    if (nickname == null || nickname.isBlank()) {
                        row.add("<i class=\"bi bi-dash text-muted\" title=\"Not transferred to remote host\"></i>");
                    } else {
                        var hostHtml = host == null || host.isBlank() ? TransferHistoryRowsController.escape(nickname)
                                : linkIfAllowed(request, user, "/do/transfer/host", host, nickname);
                        final var mover = transfer.getTransferServerName();
                        if (mover != null && !mover.isBlank())
                            hostHtml = hostHtml.replace("<a ", "<a title=\"Transmitted through "
                                    + TransferHistoryRowsController.escape(mover) + "\" ");
                        row.add(hostHtml);
                    }
                    final var scheduled = transfer.getScheduledTime();
                    row.add(scheduled == null ? "" : Format.formatTime("yyyy-MM-dd HH:mm:ss", scheduled.getTime()));
                    final var targetLink = TransferHistoryRowsController.link(request.getContextPath(),
                            "/do/transfer/data", transfer.getId(), transfer.getTarget());
                    row.add(targetLink.replace("<a ",
                            "<a class=\"" + (transfer.getDeleted() ? "text-danger" : "text-decoration-none")
                                    + "\" title=\"Size: "
                                    + TransferHistoryRowsController.escape(transfer.getFormattedSize()) + "\" "));
                    try {
                        row.add(Integer.toString(transfer.getProgress()));
                    } catch (final Exception e) {
                        row.add("");
                    }
                    try {
                        row.add(transfer.getTransferRate() == 0
                                ? "<i class=\"bi bi-dash text-muted\" title=\"Not applicable\"></i>"
                                : "<span title=\"Rate: "
                                        + TransferHistoryRowsController.escape(transfer.getFormattedTransferRate())
                                        + "\">"
                                        + (ecmwf.common.text.Format.isNegligibleRate(transfer.getSent(),
                                                transfer.getDuration()) ? "&lt; 0.01"
                                                        : String.format(Locale.ROOT, "%.3f",
                                                                transfer.getFormattedTransferRateInMBitsPerSeconds()))
                                        + "</span>");
                    } catch (final Exception e) {
                        row.add("");
                    }
                    row.add(Integer.toString(transfer.getPriority()));
                    row.add(TransferHistoryRowsController.escape(transfer.getDeliveredName()));
                }
            } catch (final Exception e) {
                LOG.warn("Unable to load transfer list", e);
                data.removeAll();
                result.put("recordsTotal", 0);
                result.put("recordsFiltered", 0);
                result.put("error", QueryFailure.message(e, "Unable to load transfers."));
            }
        }
        try {
            response.setContentType("application/json; charset=UTF-8");
            response.setCharacterEncoding("UTF-8");
            JSON.writeValue(response.getWriter(), result);
        } catch (final IOException e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
        return null;
    }

    private static String linkIfAllowed(final HttpServletRequest request, final User user, final String base,
            final String id, final String label) {
        return MonitorNavigation.canAccess(user, request.getServerName(), base + "/" + id)
                ? TransferHistoryRowsController.link(request.getContextPath(), base, id, label)
                : TransferHistoryRowsController.escape(label);
    }
}
