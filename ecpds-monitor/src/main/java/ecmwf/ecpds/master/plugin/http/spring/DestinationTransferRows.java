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

import java.util.Date;
import java.nio.charset.StandardCharsets;
import org.springframework.web.util.UriUtils;
import org.springframework.context.MessageSource;
import jakarta.servlet.http.HttpServletRequest;
import ecmwf.common.text.Format;
import ecmwf.ecpds.master.plugin.http.model.transfer.DataTransfer;
import ecmwf.ecpds.master.plugin.http.model.transfer.Status;
import ecmwf.ecpds.master.plugin.http.model.users.User;

public final class DestinationTransferRows {
    private static final String HOST_BASE_PATH = "/do/transfer/host";
    private static final String DATATRANSFER_BASE_PATH = "/do/transfer/data";

    private DestinationTransferRows() {
    }

    static String buildErrHtml(final DataTransfer dt) {
        if (dt.getFailedTime() != null) {
            return "<i class=\"bi bi-x-circle-fill text-danger\" title=\"Transfer failed\"></i>";
        }
        return "<i class=\"bi bi-check-circle-fill text-success\" title=\"No errors\"></i>";
    }

    static String buildHostHtml(final DataTransfer dt, final String contextPath, final boolean canLink) {
        final var nickName = dt.getHostNickName();
        if (nickName == null || nickName.isBlank()) {
            return "<i class=\"bi bi-dash text-muted\" title=\"Not transferred to remote host\"></i>";
        }
        final var hostName = dt.getHostName();
        final var serverName = dt.getTransferServerName();
        final var titleText = serverName != null && !serverName.isBlank()
                ? escapeHtml(nickName) + " (via " + escapeHtml(serverName) + ")" : escapeHtml(nickName);
        if (!canLink || hostName == null || hostName.isBlank())
            return "<span title=\"" + titleText + "\">" + escapeHtml(nickName) + "</span>";
        return "<a href=\""
                + escapeHtml(contextPath + HOST_BASE_PATH + "/"
                        + UriUtils.encodePathSegment(hostName, StandardCharsets.UTF_8))
                + "\" title=\"" + titleText + "\" class=\"text-decoration-none\">" + escapeHtml(nickName) + "</a>";
    }

    /**
     * The PROD. DATE selector filters on the transfer's product/base time ({@code DAT_TIME_BASE}), which is unrelated
     * to when the transfer was actually scheduled/started/finished. A transfer selected for a given Prod Date can
     * legitimately be scheduled/started/finished on a different calendar day (delayed dissemination, embargo, retries,
     * ...), so the date is always included here rather than assuming it matches the selector.
     */
    private static final String DATE_AND_TIME_FORMAT = "yyyy-MM-dd HH:mm:ss";

    static String buildScheduledTimeHtml(final DataTransfer dt) {
        final var t = dt.getScheduledTime();
        return t != null ? Format.formatTime(DATE_AND_TIME_FORMAT, t.getTime()) : "";
    }

    /**
     * Whether this transfer's content must be hidden/blocked from a restricted (member state) user because its
     * scheduled dissemination time has not yet passed. Mirrors the "Planned" status disguise applied in
     * {@code StatusFactory.getDataTransferStatusName(boolean, DataTransfer, String)}: a transfer sitting in WAIT status
     * is embargoed for a restricted user until its scheduled time is reached, even though the file itself is already
     * available on the mover.
     */
    private static boolean isEmbargoedForRestrictedUser(final DataTransfer dt, final boolean memberState) {
        if (!memberState) {
            return false;
        }
        try {
            final var scheduledTime = dt.getScheduledTime();
            return Status.WAIT.equals(dt.getStatus()) && scheduledTime != null && scheduledTime.after(new Date());
        } catch (final Exception e) {
            // Fail closed: if we can't determine the schedule, don't expose the download.
            return true;
        }
    }

    public static boolean canInspect(final DataTransfer dt, final HttpServletRequest request,
            final MessageSource messages) {
        try {
            final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
            final var nonmember = messages.getMessage("nonmemberstate.basepath", null, "", request.getLocale());
            final var member = nonmember.isEmpty()
                    || !MonitorNavigation.canAccess(user, request.getServerName(), nonmember);
            return DestinationSelectionController.canRead(dt.getDestinationName(), request, messages)
                    && canInspect(dt, user, request.getServerName(), member);
        } catch (final Exception e) {
            return false;
        }
    }

    public static boolean canShowInspector(final DataTransfer dt, final HttpServletRequest request,
            final MessageSource messages) {
        try {
            final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
            return DestinationSelectionController.canRead(dt.getDestinationName(), request, messages)
                    && canAccessInspector(dt, user, request.getServerName());
        } catch (final Exception e) {
            return false;
        }
    }

    static boolean canInspect(final DataTransfer dt, final User user, final String host, final boolean memberState) {
        try {
            if (dt.getExpired() || dt.getDeleted() || !dt.getCanBeDownloaded())
                return false;
            return !isEmbargoedForRestrictedUser(dt, memberState) && canAccessInspector(dt, user, host);
        } catch (final Exception e) {
            return false;
        }
    }

    private static boolean canAccessInspector(final DataTransfer dt, final User user, final String host) {
        try {
            final var destination = dt.getDestinationName();
            final var id = dt.getId();
            return destination != null && !destination.isBlank() && !destination.contains("/")
                    && !destination.contains("\\") && !destination.contains("?") && !destination.contains("#")
                    && id != null && id.matches("[0-9]+")
                    && MonitorNavigation.canAccess(user, host, "/do/transfer/destination/" + destination)
                    && MonitorNavigation.canAccess(user, host,
                            "/do/transfer/destination/operations/" + destination + "/download/" + id);
        } catch (final Exception e) {
            return false;
        }
    }

    public static String buildInspectorButton(final DataTransfer dt, final String contextPath) {
        return "<button type=\"button\" hidden class=\"btn btn-sm btn-link text-secondary p-1 ms-1 ecpds-inspect\""
                + " data-context=\"" + escapeHtml(contextPath) + "\" data-destination=\""
                + escapeHtml(dt.getDestinationName()) + "\" data-transfer=\"" + escapeHtml(dt.getId())
                + "\" data-name=\"" + escapeHtml(dt.getTarget()) + "\"><i class=\"bi bi-eye\""
                + " aria-hidden=\"true\"></i></button>";
    }

    public static String buildInspectorAction(final DataTransfer dt, final String contextPath, final boolean available,
            final boolean sidebar) {
        final var classes = sidebar ? "sidebar-action" : "btn btn-sm btn-outline-primary";
        final var iconClass = sidebar ? "bi bi-eye sidebar-icon" : "bi bi-eye";
        final var data = available ? " data-context=\"" + escapeHtml(contextPath) + "\" data-destination=\""
                + escapeHtml(dt.getDestinationName()) + "\" data-transfer=\"" + escapeHtml(dt.getId())
                + "\" data-name=\"" + escapeHtml(dt.getTarget()) + "\" data-inspect-available=\"true\"" : "";
        final var button = "<button type=\"button\" class=\"" + classes
                + " ecpds-inspect ecpds-inspect-action\" disabled title=\"Inspector unavailable\""
                + " data-label=\"Inspect\" aria-label=\"Inspect\" " + data + "><i class=\"" + iconClass
                + "\" aria-hidden=\"true\"></i>" + (sidebar ? " Inspect" : "") + "</button>";
        return sidebar ? "<tr><td>" + button + "</td></tr>" : button;
    }

    static String buildStartTimeHtml(final DataTransfer dt) {
        final var t = dt.getStartTime();
        return t != null ? Format.formatTime(DATE_AND_TIME_FORMAT, t.getTime())
                : "<i class=\"bi bi-dash text-muted\" title=\"Not started\"></i>";
    }

    static String buildFinishTimeHtml(final DataTransfer dt) {
        final var t = dt.getRealFinishTime();
        return t != null ? Format.formatTime(DATE_AND_TIME_FORMAT, t.getTime())
                : "<i class=\"bi bi-dash text-muted\" title=\"Not finished\"></i>";
    }

    static String buildTargetHtml(final DataTransfer dt, final String contextPath, final boolean canLink) {
        final var id = dt.getId();
        final var target = escapeHtml(dt.getTarget());
        final var size = escapeHtml(dt.getFormattedSize());
        final var isRed = dt.getExpired() || dt.getDeleted();
        final var cls = isRed ? "text-danger" : "text-decoration-none";
        if (!canLink || id == null)
            return "<span class=\"" + cls + "\" title=\"Size: " + size + "\">" + target + "</span>";
        return "<a href=\""
                + escapeHtml(contextPath + DATATRANSFER_BASE_PATH + "/"
                        + UriUtils.encodePathSegment(id, StandardCharsets.UTF_8))
                + "\" class=\"" + cls + "\" title=\"Size: " + size + "\">" + target + "</a>";
    }

    static String buildTimeStepHtml(final DataTransfer dt) {
        try {
            return String.valueOf(dt.getDataFile().getTimeStep());
        } catch (final Exception _) {
            return "";
        }
    }

    static String buildProgressHtml(final DataTransfer dt) {
        try {
            return String.valueOf(dt.getProgress());
        } catch (final Exception _) {
            return "";
        }
    }

    static String buildRateHtml(final DataTransfer dt) {
        try {
            if (dt.getTransferRate() == 0) {
                return "<i class=\"bi bi-dash text-muted\" title=\"Not applicable\"></i>";
            }
            final var mbit = dt.getFormattedTransferRateInMBitsPerSeconds();
            final var rate = escapeHtml(dt.getFormattedTransferRate());
            final var shown = Format.isNegligibleRate(dt.getSent(), dt.getDuration()) ? "&lt; 0.01"
                    : String.format("%.3f", mbit);
            return "<span title=\"Rate: " + rate + "\">" + shown + "</span>";
        } catch (final Exception _) {
            return "";
        }
    }

    static String buildSizeHtml(final DataTransfer dt) {
        try {
            return escapeHtml(Format.formatShortSize(dt.getSize()));
        } catch (final Exception _) {
            return "";
        }
    }

    static String buildStatusHtml(final DataTransfer dt, final boolean memberState) {
        String statusText;
        try {
            statusText = memberState ? dt.getMemberStateDetailedStatus() : dt.getDetailedStatus();
        } catch (final Exception _) {
            statusText = dt.getStatusCode();
        }
        if (statusText == null) {
            statusText = "";
        }
        final var escaped = escapeHtml(statusText);
        // Extract base status (before any "-username" suffix) for colour selection and display
        final var base = statusText.contains("-") ? statusText.substring(0, statusText.indexOf('-')).trim()
                : statusText.trim();
        final var baseEscaped = escapeHtml(base);
        if (dt.getExpired() && dt.getDeleted()) {
            final var expiry = dt.getExpiryDate();
            final var expStr = expiry != null ? new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(expiry)
                    : "";
            return "<span class=\"badge bg-danger\" title=\"Data Transfer expired on " + escapeHtml(expStr) + "\">"
                    + baseEscaped + "</span>";
        }
        if (dt.getDeleted()) {
            return "<span class=\"badge bg-danger\" title=\"Data Transfer deleted\">" + baseEscaped + "</span>";
        }
        final String cls;
        switch (base) {
        case "Done":
            cls = "badge bg-success";
            break;
        case "Transferring":
        case "Fetching":
        case "Arriving":
            cls = "badge bg-primary";
            break;
        case "Queued":
        case "Preset":
        case "StandBy":
        case "ReQueued":
            cls = "badge bg-warning text-dark";
            break;
        case "Failed":
            cls = "badge bg-danger";
            break;
        case "Stopped":
        case "Interrupted":
        default:
            cls = "badge bg-secondary";
            break;
        }
        // Show only base status in badge; full text (including any "-username" suffix) in tooltip
        final boolean hasUid = statusText.contains("-");
        final String uid = hasUid ? statusText.substring(statusText.indexOf('-') + 1).trim() : null;
        final String tooltip = hasUid ? escapeHtml(base + " \u00b7 " + uidRelation(dt.getStatusCode()) + uid) : escaped;
        final String userIcon = hasUid ? " <i class=\"bi bi-person-fill\" style=\"font-size:0.75em;\"></i>" : "";
        final String style = hasUid ? " style=\"display:inline-flex;align-items:center;gap:3px;\"" : "";
        return "<span class=\"" + cls + "\"" + style + " title=\"" + tooltip + "\">" + baseEscaped + userIcon
                + "</span>";
    }

    /**
     * Returns the appropriate preposition for the uid tooltip depending on whether the status represents a direct user
     * action ("by") or an outcome triggered by a prior user action ("initiated by").
     */
    private static String uidRelation(final String statusCode) {
        if (statusCode == null) {
            return "by ";
        }
        switch (statusCode) {
        case "RETR": // ReQueued
        case "HOLD": // Standby
        case "STOP": // Stopped
        case "SCHE": // Scheduled
            return "by ";
        default: // EXEC, DONE, FAIL, WAIT, INTR, FETC, INIT …
            return "initiated by ";
        }
    }

    static String buildActionsHtml(final DataTransfer dt, final boolean hasActiveDissHosts, final boolean memberState) {
        if (dt.getId() == null || !dt.getId().matches("[0-9]+"))
            return "";
        final var id = escapeHtml(dt.getId());
        if (dt.getDeleted()) {
            return "<span class=\"text-muted fst-italic\" title=\"Data Transfer deleted\">[deleted]</span>";
        }
        if (dt.getExpired()) {
            final var expiry = dt.getExpiryDate();
            final var expStr = expiry != null ? new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(expiry)
                    : "";
            return "<span class=\"text-muted fst-italic\" title=\"Data Transfer expired on " + escapeHtml(expStr)
                    + "\">[expired]</span>";
        }
        final var sb = new StringBuilder();
        sb.append("<span class=\"d-flex gap-1 align-items-center\">");
        if (dt.getCanBeDownloaded() && !isEmbargoedForRestrictedUser(dt, memberState)) {
            sb.append("<a href=\"javascript:transferChange('download','").append(id).append("')\" title=\"Download ")
                    .append(escapeHtml(dt.getTarget())).append("\">").append("<i class=\"bi bi-download\"></i></a>");
        }
        if (dt.getCanBeRequeued()) {
            if (hasActiveDissHosts) {
                sb.append("<a href=\"javascript:transferChange('requeue','").append(id)
                        .append("')\" title=\"Requeue\">").append("<i class=\"bi bi-arrow-repeat\"></i></a>");
            } else {
                sb.append(
                        "<span class=\"text-muted\" data-bs-toggle=\"tooltip\" title=\"Requeue unavailable: no active dissemination hosts\">")
                        .append("<i class=\"bi bi-arrow-repeat\"></i></span>");
            }
        }
        if (dt.getCanBeStopped()) {
            sb.append("<a href=\"javascript:transferChange('stop','").append(id).append("')\" title=\"Stop\">")
                    .append("<i class=\"bi bi-stop-circle text-danger\"></i></a>");
        }
        final var priority = dt.getPriority();
        if (priority <= 0) {
            sb.append("<span class=\"text-muted\" title=\"Already at highest priority (0)\">")
                    .append("<i class=\"bi bi-arrow-up\"></i></span>");
        } else {
            sb.append("<a href=\"javascript:transferChange('increaseTransferPriority','").append(id)
                    .append("')\" title=\"Increase priority\">").append("<i class=\"bi bi-arrow-up\"></i></a>");
        }
        if (priority >= 99) {
            sb.append("<span class=\"text-muted\" title=\"Already at lowest priority (99)\">")
                    .append("<i class=\"bi bi-arrow-down\"></i></span>");
        } else {
            sb.append("<a href=\"javascript:transferChange('decreaseTransferPriority','").append(id)
                    .append("')\" title=\"Decrease priority\">").append("<i class=\"bi bi-arrow-down\"></i></a>");
        }
        sb.append("</span>");
        return sb.toString();
    }

    static String buildSelectHtml(final DataTransfer dt) {
        if (dt.getExpired() || dt.getId() == null || !dt.getId().matches("[0-9]+")) {
            return "";
        }
        final var id = escapeHtml(dt.getId());
        return "<span class=\"star-select\" data-transfer-id=\"" + id + "\"" + " onclick=\"select(this,'" + id
                + "')\" style=\"cursor:pointer\" title=\"Select transfer\">"
                + "<i class=\"bi bi-star fs-6\"></i></span>";
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    static String escapeHtml(final String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'",
                "&#39;");
    }

}
