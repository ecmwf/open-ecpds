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
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Collection;
import java.util.Set;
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
import org.springframework.web.util.HtmlUtils;
import org.springframework.web.util.UriUtils;
import com.fasterxml.jackson.databind.ObjectMapper;
import ecmwf.common.database.DataBaseCursor;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.dao.Util;
import ecmwf.ecpds.master.plugin.http.home.transfer.DataTransferHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.TransferHistoryHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.DataTransfer;
import ecmwf.ecpds.master.plugin.http.model.transfer.TransferHistory;
import ecmwf.ecpds.master.plugin.http.model.users.User;

/** History rows for the transfer detail page, enabled with that page. */
@Controller
public class TransferHistoryRowsController {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Logger LOG = LogManager.getLogger(TransferHistoryRowsController.class);
    private final MessageSource messages;
    private final Backend backend;

    interface Backend {
        DataTransfer transfer(String id) throws ECMWFException;

        Collection<TransferHistory> history(DataTransfer transfer, boolean afterSchedule, DataBaseCursor cursor)
                throws ECMWFException;
    }

    @Autowired
    public TransferHistoryRowsController(final MessageSource messages) {
        this(messages, new Backend() {
            public DataTransfer transfer(final String id) throws ECMWFException {
                return DataTransferHome.findByPrimaryKey(id);
            }

            public Collection<TransferHistory> history(final DataTransfer transfer, final boolean afterSchedule,
                    final DataBaseCursor cursor) throws ECMWFException {
                return TransferHistoryHome.findByDataTransfer(transfer, afterSchedule, cursor);
            }
        });
    }

    TransferHistoryRowsController(final MessageSource messages, final Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    @GetMapping("/transfer/data/history/{id:[0-9]+}")
    public ModelAndView rows(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return switch (auth) {
            case LOGIN -> new ModelAndView("forward:/do/login");
            case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
            case UNAUTHORIZED, ALLOWED -> null;
            };
        response.setHeader("Cache-Control", "no-store");
        final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
        final var transfer = backend.transfer(id);
        final var restricted = !canListTransfers(user, request, messages) || !unrestricted(user, request, messages);
        if ((restricted || !user.hasAccess("/do/transfer/history/"))
                && !DestinationSelectionController.canRead(transfer.getDestinationName(), request, messages)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        transfer.setUser(user);
        final var detail = !restricted && user.hasAccess("/do/transfer/history");
        final var start = Math.max(0, Math.min(integer(request.getParameter("start"), 0), Integer.MAX_VALUE - 250));
        final var length = Math.max(1, Math.min(integer(request.getParameter("length"), 25), 250));
        final var sort = integer(request.getParameter("order[0][column]"), 1);
        final var cursor = new DataBaseCursor(String.valueOf(Set.of(0, 1, 2, 3).contains(sort) ? sort : 1),
                "asc".equalsIgnoreCase(request.getParameter("order[0][dir]")) ? "1" : "2", start, start + length);
        final var result = JSON.createObjectNode();
        result.put("draw", integer(request.getParameter("draw"), 1));
        final var data = result.putArray("data");
        try {
            final var history = backend.history(transfer, !detail, cursor);
            final var size = Util.getCollectionSizeFrom(history);
            result.put("recordsTotal", size);
            result.put("recordsFiltered", size);
            for (final var item : history) {
                item.setUser(user);
                final var row = data.addArray();
                row.add(item.getError()
                        ? "<span class=\"badge rounded-pill border fw-normal bg-danger-subtle text-danger-emphasis\"><i class=\"bi bi-x-circle-fill me-1\"></i>Err</span>"
                        : "<span class=\"badge rounded-pill border fw-normal bg-success-subtle text-success-emphasis\"><i class=\"bi bi-check-circle-fill me-1\"></i>OK</span>");
                final var time = item.getDate() == null ? ""
                        : new SimpleDateFormat("dd MMM HH:mm:ss").format(item.getDate());
                row.add(detail ? link(request.getContextPath(), "/do/transfer/history", item.getId(), time)
                        : escape(time));
                row.add(status(item, !restricted));
                final var host = item.getHostName();
                final var hostLabel = item.getHostNickName() == null ? host : item.getHostNickName();
                row.add(host == null || host.isBlank() ? ""
                        : MonitorNavigation.canAccess(user, request.getServerName(), "/do/transfer/host/" + host)
                                ? link(request.getContextPath(), "/do/transfer/host", host, hostLabel)
                                : escape(hostLabel));
                row.add(HostFormattedOutput.render(item.getFormattedComment(), request.getContextPath()));
            }
        } catch (final Exception e) {
            LOG.warn("Unable to load transfer history for {}", id, e);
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

    static boolean unrestricted(final User user, final HttpServletRequest request, final MessageSource messages) {
        try {
            final var path = messages.getMessage("nonmemberstate.basepath", null, "", request.getLocale());
            return !path.isBlank() && user.hasAccess(path);
        } catch (final Exception e) {
            LOG.warn("Cannot determine unrestricted transfer history access", e);
            return false;
        }
    }

    static boolean canListTransfers(final User user, final HttpServletRequest request, final MessageSource messages) {
        try {
            final var path = messages.getMessage("datatransfer.basepath", null, "", request.getLocale());
            return !path.isBlank() && user.hasAccess(path);
        } catch (final Exception e) {
            LOG.warn("Cannot determine transfer list access", e);
            return false;
        }
    }

    static String link(final String context, final String base, final String id, final String label) {
        return "<a href=\"" + escape(context + base + "/" + UriUtils.encodePathSegment(id, StandardCharsets.UTF_8))
                + "\">" + escape(label) + "</a>";
    }

    static String status(final TransferHistory item, final boolean showUser) {
        final var code = item.getStatus();
        final var css = code == null ? "bg-secondary" : switch (code) {
        case "DONE" -> "bg-success";
        case "EXEC", "FETC", "INIT" -> "bg-primary";
        case "RETR", "WAIT", "SCHE", "HOLD" -> "bg-warning text-dark";
        case "FAIL" -> "bg-danger";
        default -> "bg-secondary";
        };
        var uid = showUser ? item.getUserStatus() : null;
        if (showUser && (uid == null || uid.isEmpty())) {
            final var comment = item.getComment();
            final var index = comment == null ? -1 : comment.indexOf("WebUser=");
            if (index >= 0) {
                final var value = comment.substring(index + "WebUser=".length());
                uid = value.split("[ (]", 2)[0].trim();
            }
        }
        final var label = item.getFormattedStatus();
        if (uid == null || uid.isEmpty())
            return "<span class=\"badge " + css + "\">" + escape(label) + "</span>";
        final var relation = code != null && Set.of("RETR", "HOLD", "STOP", "SCHE").contains(code) ? "by "
                : "initiated by ";
        return "<span class=\"badge " + css + "\" title=\"" + escape(label + " · " + relation + uid) + "\">"
                + escape(label) + " <i class=\"bi bi-person-fill\"></i></span>";
    }

    static String escape(final String value) {
        return HtmlUtils.htmlEscape(value == null ? "" : value);
    }

    static int integer(final String value, final int fallback) {
        try {
            return Integer.parseInt(value);
        } catch (final NumberFormatException e) {
            return fallback;
        }
    }
}
