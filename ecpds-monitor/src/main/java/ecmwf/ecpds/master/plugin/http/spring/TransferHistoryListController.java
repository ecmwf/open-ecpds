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
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Collection;
import java.util.Date;
import java.util.Set;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.servlet.ModelAndView;
import com.fasterxml.jackson.databind.ObjectMapper;
import ecmwf.common.database.DataBaseCursor;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.dao.Util;
import ecmwf.ecpds.master.plugin.http.home.transfer.TransferHistoryHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.TransferHistory;
import ecmwf.ecpds.master.plugin.http.model.users.User;

/** Destination history rows, registered after the corresponding list view is complete. */
@Controller
public class TransferHistoryListController {
    private static final Logger LOG = LogManager.getLogger(TransferHistoryListController.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private final MessageSource messages;
    private final Backend backend;

    interface Backend {
        Collection<TransferHistory> history(User user, String destination, Date date, boolean productDate,
                boolean afterSchedule, DataBaseCursor cursor) throws Exception;
    }

    @Autowired
    public TransferHistoryListController(final MessageSource messages) {
        this(messages,
                (user, destination, date, productDate, afterSchedule, cursor) -> productDate
                        ? TransferHistoryHome.findByDestinationNameAndProductDate(user, destination, date,
                                afterSchedule, cursor)
                        : TransferHistoryHome.findByDestinationNameAndHistoryDate(user, destination, date,
                                afterSchedule, cursor));
    }

    TransferHistoryListController(final MessageSource messages, final Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    @GetMapping("/transfer/history/list")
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
        final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
        final var destination = request.getParameter("destinationName");
        final var privileged = TransferHistoryRowsController.canListTransfers(user, request, messages);
        final var unrestricted = privileged && TransferHistoryRowsController.unrestricted(user, request, messages);
        if (destination == null || destination.isBlank()
                || (!unrestricted && !DestinationSelectionController.canRead(destination, request, messages))) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        final Date date;
        try {
            final var rawDate = request.getParameter("date");
            final var day = rawDate == null || rawDate.isBlank() || "All".equals(rawDate) ? LocalDate.now()
                    : LocalDate.parse(rawDate);
            date = Date.from(day.atStartOfDay(ZoneId.systemDefault()).toInstant());
        } catch (final DateTimeParseException e) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        final var start = Math.max(0, Math.min(TransferHistoryRowsController.integer(request.getParameter("start"), 0),
                Integer.MAX_VALUE - 250));
        final var length = Math.max(1,
                Math.min(TransferHistoryRowsController.integer(request.getParameter("length"), 25), 250));
        final var sort = TransferHistoryRowsController.integer(request.getParameter("order[0][column]"), 1);
        final var cursor = new DataBaseCursor(String.valueOf(Set.of(0, 1, 2, 3).contains(sort) ? sort : 1),
                "asc".equalsIgnoreCase(request.getParameter("order[0][dir]")) ? "1" : "2", start, start + length);
        final var result = JSON.createObjectNode();
        result.put("draw", TransferHistoryRowsController.integer(request.getParameter("draw"), 1));
        final var data = result.putArray("data");
        try {
            final var items = backend.history(user, destination, date,
                    "productDate".equals(request.getParameter("mode")), !unrestricted, cursor);
            final var size = Util.getCollectionSizeFrom(items);
            result.put("recordsTotal", size);
            result.put("recordsFiltered", size);
            final var detail = unrestricted && user.hasAccess("/do/transfer/history");
            for (final var item : items) {
                item.setUser(user);
                final var row = data.addArray();
                row.add(item.getError() ? "<i class=\"bi bi-x-circle-fill text-danger\" title=\"Error\"></i>"
                        : "<i class=\"bi bi-check-circle-fill text-success\" title=\"OK\"></i>");
                final var time = item.getDate() == null ? "" : new SimpleDateFormat("HH:mm:ss").format(item.getDate());
                row.add(detail ? TransferHistoryRowsController.link(request.getContextPath(), "/do/transfer/history",
                        item.getId(), time) : TransferHistoryRowsController.escape(time));
                row.add(TransferHistoryRowsController.status(item, unrestricted));
                final var host = item.getHostName();
                final var hostLabel = item.getHostNickName() == null ? host : item.getHostNickName();
                row.add(host == null || host.isBlank() ? ""
                        : MonitorNavigation.canAccess(user, request.getServerName(), "/do/transfer/host/" + host)
                                ? TransferHistoryRowsController.link(request.getContextPath(), "/do/transfer/host",
                                        host, hostLabel)
                                : TransferHistoryRowsController.escape(hostLabel));
                row.add(HostFormattedOutput.render(item.getFormattedComment(), request.getContextPath()));
            }
        } catch (final Exception e) {
            LOG.warn("Unable to load destination transfer history", e);
            data.removeAll();
            result.put("recordsTotal", 0);
            result.put("recordsFiltered", 0);
            result.put("error", QueryFailure.message(e, "Unable to load transfer history."));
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
}
