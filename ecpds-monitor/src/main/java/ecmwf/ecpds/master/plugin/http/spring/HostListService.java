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

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.web.util.UriUtils;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import ecmwf.common.database.DataBaseCursor;
import ecmwf.common.ectrans.ECtransSetup;
import ecmwf.common.text.Format;
import ecmwf.ecpds.master.plugin.http.dao.Util;
import ecmwf.ecpds.master.plugin.http.model.transfer.Host;
import ecmwf.ecpds.master.plugin.http.model.transfer.TransferMethod;
import ecmwf.ecpds.master.plugin.http.model.datafile.TransferGroup;
import ecmwf.ecpds.master.plugin.http.services.transfer.HostPropertyValidation;

final class HostListService {
    private static final Logger LOG = LogManager.getLogger(HostListService.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String HOST_BASE_PATH = "/do/transfer/host";
    private static final String DEST_BASE_PATH = "/do/transfer/destination";

    interface Backend {
        Collection<Host> filtered(String label, String filter, String network, String type, String search,
                DataBaseCursor cursor) throws Exception;

        List<String> authorizedHosts(String user) throws Exception;

        Host host(String name) throws Exception;

        Map<String, List<String>> destinations(String user, boolean full) throws Exception;

        default Collection<Host> allHosts() throws Exception {
            return List.of();
        }

        default Collection<TransferMethod> methods() throws Exception {
            return List.of();
        }

        default Collection<TransferGroup> groups() throws Exception {
            return List.of();
        }
    }

    private HostListService() {
    }

    static ObjectNode snapshot(final Function<String, String> parameter, final String context, final String user,
            final boolean full, final Backend backend) {
        final var draw = parseInt(parameter.apply("draw"), 1);
        final var start = Math.max(0, parseInt(parameter.apply("start"), 0));
        final var requestedLength = parseInt(parameter.apply("length"), 25);
        final var length = requestedLength < 1 ? 25 : Math.min(requestedLength, 250);
        final var orderColumn = parameter.apply("order[0][column]");
        final var requestedColumn = parseInt(orderColumn, 1);
        final var column = requestedColumn >= 1 && requestedColumn <= 5 ? requestedColumn : 1;
        final var sqlColumn = switch (column) {
        case 2 -> "1";
        case 3 -> "5";
        case 4 -> "6";
        default -> "0";
        };
        final var ascending = "asc".equalsIgnoreCase(parameter.apply("order[0][dir]"));
        final var propErrors = "yes".equalsIgnoreCase(param(parameter, "propErrors", ""));
        final var directory = "yes".equalsIgnoreCase(param(parameter, "dirNonEmpty", ""));
        final var javascript = "yes".equalsIgnoreCase(param(parameter, "jsNonEmpty", ""));
        final var javaFilter = propErrors || directory || javascript;
        final var inMemory = !full || column == 5 || javaFilter;
        final var cursor = inMemory ? new DataBaseCursor("0", "1", 0, Integer.MAX_VALUE) : new DataBaseCursor(sqlColumn,
                ascending ? "1" : "2", start, (int) Math.min((long) start + length, Integer.MAX_VALUE));
        Collection<Host> hosts = List.of();
        String queryError = null;
        if (full) {
            try {
                hosts = backend.filtered(param(parameter, "label", "All"), param(parameter, "hostFilter", "All"),
                        param(parameter, "network", "All"), param(parameter, "hostType", "All"),
                        param(parameter, "hostSearch", ""), cursor);
            } catch (final Exception e) {
                queryError = QueryFailure.message(e, e.getMessage());
            }
        } else {
            final var allowed = new LinkedHashSet<Host>();
            try {
                for (final var name : backend.authorizedHosts(user)) {
                    try {
                        allowed.add(backend.host(name));
                    } catch (final Exception e) {
                        LOG.warn("Cannot load authorized host {}", name, e);
                        // Never show a shorter list as if it were complete.
                        if (queryError == null)
                            queryError = QueryFailure.message(e, "Some of your hosts could not be loaded.");
                    }
                }
            } catch (final Exception e) {
                queryError = QueryFailure.message(e, e.getMessage());
            }
            hosts = allowed;
        }
        Map<String, List<String>> destinations;
        try {
            destinations = backend.destinations(user, full);
        } catch (final Exception e) {
            LOG.warn("Cannot load the destinations of the hosts", e);
            destinations = Collections.emptyMap();
            if (queryError == null)
                queryError = QueryFailure.message(e, "The destinations of the hosts could not be loaded.");
        }
        final var names = destinations;
        List<Host> rows = new ArrayList<>(hosts);
        if (inMemory) {
            final Comparator<String> strings = Comparator
                    .nullsLast(ascending ? Comparator.<String> naturalOrder() : Comparator.<String> reverseOrder());
            final Comparator<Host> order = switch (column) {
            case 2 -> Comparator.comparing(Host::getHost, strings);
            case 3 -> Comparator.comparing(Host::getTransferGroupName, strings);
            case 4 -> Comparator.comparing(Host::getNetworkName, strings);
            case 5 -> {
                final Comparator<Host> counts = Comparator
                        .comparingInt(h -> names.getOrDefault(h.getName(), List.of()).size());
                yield ascending ? counts : counts.reversed();
            }
            default -> Comparator.comparing(Host::getNickName, strings);
            };
            rows.sort(order);
        }
        if (javaFilter) {
            rows = rows.stream()
                    .filter(host -> (!propErrors || HostPropertyValidation.hasPropertyErrors(host))
                            && (!directory || host.getDir() != null && !host.getDir().isBlank())
                            && (!javascript || !javascript(host).isEmpty()))
                    .toList();
        }
        final var count = full && !javaFilter ? Util.getCollectionSizeFrom(hosts) : rows.size();
        if (inMemory) {
            final var from = Math.min(start, rows.size());
            final var to = (int) Math.min((long) from + length, rows.size());
            rows = rows.subList(from, to);
        }
        final var root = JSON.createObjectNode();
        root.put("draw", draw);
        root.put("recordsTotal", count);
        root.put("recordsFiltered", count);
        if (queryError != null)
            root.put("queryError", queryError);
        final var data = root.putArray("data");
        for (final var host : rows) {
            final var row = data.addArray();
            row.add(buildFlagHtml(host));
            row.add(buildNameHtml(host, HostPropertyValidation.hasPropertyErrors(host),
                    host.getDir() != null && !host.getDir().isBlank(), !javascript(host).isEmpty(), context));
            row.add(escapeHtml(host.getHost()));
            row.add(escapeHtml(host.getTransferGroupName()));
            row.add(escapeHtml(host.getNetworkName()));
            row.add(buildDestinationsHtml(host, names, context));
        }
        return root;
    }

    private static String javascript(final Host host) {
        final var normalized = Format.windowsToUnix(Objects.requireNonNullElse(host.getData(), ""));
        final var separator = normalized.indexOf(ECtransSetup.SEPARATOR);
        return separator < 0 ? "" : normalized.substring(separator + ECtransSetup.SEPARATOR.length()).trim();
    }

    private static String param(final Function<String, String> parameter, final String name, final String fallback) {
        final var value = parameter.apply(name);
        return value == null || value.isBlank() ? fallback : value;
    }

    private static int parseInt(final String value, final int fallback) {
        try {
            return Integer.parseInt(value);
        } catch (final NumberFormatException e) {
            return fallback;
        }
    }

    private static final String NO_LOCATION_HTML = "<i class=\"bi bi-globe2 text-muted\" title=\"No location information\" style=\"font-size:1.1em;display:block\"></i>";

    private static String buildFlagHtml(final Host host) {
        final var geo = host.getGeoIpLocation();
        if (geo == null || geo.isBlank()) {
            return NO_LOCATION_HTML;
        }
        final var parts = geo.split("/");
        var iso = "";
        for (final var part : parts) {
            final var trimmed = part.strip();
            if (trimmed.length() == 2) {
                iso = trimmed.toLowerCase();
                break;
            }
        }
        if (iso.isEmpty() && parts.length > 1) {
            iso = parts[parts.length - 1].strip().toLowerCase();
        }
        if (iso.isEmpty()) {
            return NO_LOCATION_HTML;
        }
        return "<span class=\"fi fi-" + escapeHtml(iso) + "\" title=\"" + escapeHtml(geo)
                + "\" style=\"font-size:1.1em;display:block\"></span>";
    }

    private static String buildNameHtml(final Host host, final boolean propErr, final boolean dirNonEmpty,
            final boolean jsNonEmpty, final String context) {
        final var sb = new StringBuilder();
        final var active = host.getActive();
        final var nickName = escapeHtml(host.getNickName());
        final var name = escapeHtml(host.getName());
        final var href = escapeHtml(
                context + HOST_BASE_PATH + "/" + UriUtils.encodePathSegment(host.getName(), StandardCharsets.UTF_8));

        sb.append("<span style=\"white-space:nowrap\">");
        if (!active) {
            sb.append(
                    "<i class=\"bi bi-slash-circle-fill text-danger me-1\" title=\"Disabled\" style=\"font-size:0.78rem;\"></i>");
        }
        if (!active) {
            sb.append("<a href=\"").append(href).append(
                    "\" class=\"fw-semibold dest-list-link\" style=\"text-decoration:line-through;color:var(--bs-secondary-color)\">")
                    .append(nickName).append("</a>");
        } else {
            sb.append("<a href=\"").append(href).append("\" class=\"fw-semibold text-decoration-none dest-list-link\">")
                    .append(nickName).append("</a>");
        }
        if (!name.equals(nickName)) {
            sb.append("<code class=\"dest-page-id ms-1\" style=\"font-size:0.75rem;\" title=\"Host identifier\">")
                    .append(name).append("</code>");
        }
        // Type badge
        final var type = host.getType();
        if ("Dissemination".equals(type)) {
            sb.append(
                    "<span class=\"ms-1 text-primary\" style=\"font-size:0.85rem;\" title=\"Dissemination\"><i class=\"bi bi-send-fill\"></i></span>");
        } else if ("Acquisition".equals(type)) {
            sb.append(
                    "<span class=\"ms-1 text-success\" style=\"font-size:0.85rem;\" title=\"Acquisition\"><i class=\"bi bi-cloud-download-fill\"></i></span>");
        } else if ("Source".equals(type)) {
            sb.append(
                    "<span class=\"ms-1 text-secondary\" style=\"font-size:0.85rem;\" title=\"Source\"><i class=\"bi bi-database-fill\"></i></span>");
        } else if ("Replication".equals(type)) {
            sb.append(
                    "<span class=\"ms-1 text-secondary\" style=\"font-size:0.85rem;\" title=\"Replication\"><i class=\"bi bi-copy\"></i></span>");
        } else if ("Backup".equals(type)) {
            sb.append(
                    "<span class=\"ms-1 text-secondary\" style=\"font-size:0.85rem;\" title=\"Backup\"><i class=\"bi bi-archive-fill\"></i></span>");
        } else if ("Proxy".equals(type)) {
            sb.append(
                    "<span class=\"ms-1 text-secondary\" style=\"font-size:0.85rem;\" title=\"Proxy\"><i class=\"bi bi-arrow-left-right\"></i></span>");
        } else if (type != null && !type.isBlank()) {
            sb.append("<span class=\"badge bg-secondary ms-1\" style=\"font-size:0.7rem;\">").append(escapeHtml(type))
                    .append("</span>");
        }
        // Transfer method badge — method name is on the host object, no DB call needed
        final var method = host.getTransferMethodName();
        if (method != null && !method.isBlank()) {
            sb.append(
                    "<span class=\"badge bg-info text-dark ms-1\" style=\"font-size:0.7rem;\"><i class=\"bi bi-hdd-network me-1\"></i>")
                    .append(escapeHtml(method)).append("</span>");
        }
        // Editor warning badges
        if (propErr) {
            sb.append(
                    "<span class=\"ms-1 text-warning\" style=\"font-size:0.85rem;\" title=\"Properties editor has unrecognized options\"><i class=\"bi bi-exclamation-triangle-fill\"></i></span>");
        }
        if (dirNonEmpty) {
            sb.append(
                    "<span class=\"ms-1 text-info\" style=\"font-size:0.85rem;\" title=\"Directory pattern is set\"><i class=\"bi bi-folder-fill\"></i></span>");
        }
        if (jsNonEmpty) {
            sb.append(
                    "<span class=\"ms-1 text-secondary\" style=\"font-size:0.85rem;\" title=\"JavaScript is configured\"><i class=\"bi bi-braces\"></i></span>");
        }
        sb.append("</span>");
        // Comment below
        final var comment = host.getComment();
        if (comment != null && !comment.isBlank()) {
            sb.append("<div class=\"text-muted\" style=\"font-size:0.78rem;line-height:1.3;margin-top:1px;\">")
                    .append(escapeHtml(comment)).append("</div>");
        }
        return sb.toString();
    }

    private static String buildDestinationsHtml(final Host host, final Map<String, List<String>> destNames,
            final String context) {
        final var names = destNames.getOrDefault(host.getName(), Collections.emptyList());
        if (names.isEmpty()) {
            return "<span class=\"badge bg-body-tertiary text-muted border fst-italic\">none</span>";
        }
        if (names.size() == 1) {
            final var name = escapeHtml(names.get(0));
            return "<a href=\""
                    + escapeHtml(context + DEST_BASE_PATH + "/"
                            + UriUtils.encodePathSegment(names.get(0), StandardCharsets.UTF_8))
                    + "\" class=\"badge bg-body-tertiary text-secondary border text-decoration-none\">" + name + "</a>";
        }
        // Multiple destinations — Bootstrap dropdown
        final var sb = new StringBuilder();
        sb.append("<div class=\"dropdown\">").append(
                "<button class=\"badge bg-body-tertiary text-secondary border text-decoration-none dropdown-toggle\" ")
                .append("style=\"cursor:pointer;\" ")
                .append("data-bs-toggle=\"dropdown\" data-bs-auto-close=\"true\" data-bs-boundary=\"viewport\">")
                .append(names.size()).append(" destinations").append("</button>")
                .append("<ul class=\"dropdown-menu\" style=\"max-height:300px;overflow-y:auto;\">");
        for (final var name : names) {
            final var eName = escapeHtml(name);
            sb.append("<li><a class=\"dropdown-item\" href=\"")
                    .append(escapeHtml(
                            context + DEST_BASE_PATH + "/" + UriUtils.encodePathSegment(name, StandardCharsets.UTF_8)))
                    .append("\">").append(eName).append("</a></li>");
        }
        sb.append("</ul></div>");
        return sb.toString();
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static String escapeHtml(final String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'",
                "&#39;");
    }

}
