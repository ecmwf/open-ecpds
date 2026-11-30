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

import java.time.Duration;
import java.time.Period;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import ecmwf.common.ectrans.ECtransGroups;
import ecmwf.common.ectrans.ECtransOptions;
import ecmwf.common.ectrans.ECtransOptionRegistry;
import ecmwf.common.ectrans.ECtransSetup;
import ecmwf.common.ectrans.SubOption;
import ecmwf.common.technical.ByteSize;
import ecmwf.common.technical.TimeRange;
import ecmwf.common.text.Format;
import ecmwf.ecpds.master.plugin.http.model.transfer.Destination;

public final class DestinationListSupport {
    private DestinationListSupport() {
    }

    /** Base path for destination detail pages. */
    private static final String DEST_BASE_PATH = "/do/transfer/destination";

    /** Pattern for property lines: module.optionName = value */
    private static final Pattern PROP_LINE = Pattern.compile("^\\s*([^#\\s][^\\s=]*)\\s*=");

    /** Pattern to extract a quoted value from a property line. */
    private static final Pattern QUOTED_VALUE = Pattern.compile("\"([^\"]*)\"");

    /**
     * Pattern to split one "key=value" (or key&gt;=/&lt;=/!=value) piece out of a nested options string, mirroring
     * {@link ecmwf.common.text.Options#addValue}.
     */
    private static final Pattern NESTED_OPTION = Pattern.compile("^([^=<>!]+?)\\s*(!=|>=|<=|=|>|<)(.*)$");

    /**
     * Metadata about a recognized option: its Java type, allowed choices, and (if its value is itself a nested options
     * string) the known nested sub-options or whether they are free-form.
     */
    private record OptionMeta(Class<?> type, List<String> choices, List<SubOption> subOptions, boolean freeForm) {
    }

    /** Map from lowercase module.option name → OptionMeta for the DESTINATION group. */
    private static final Map<String, OptionMeta> OPTION_MAP = buildOptionMap();

    private static Map<String, OptionMeta> buildOptionMap() {
        final var map = new HashMap<String, OptionMeta>();
        for (final var opt : ECtransOptionRegistry.get(ECtransGroups.DESTINATION)) {
            if (opt.isVisible()) {
                map.put(opt.getParameter().toLowerCase(), new OptionMeta(opt.getClazz(), opt.getChoicesAsStrings(),
                        opt.getSubOptions(), opt.hasFreeFormSubOptions()));
            }
        }
        return map;
    }

    public static boolean hasPropertyErrors(final Destination dest) {
        try {
            final var data = dest.getData();
            if (data == null || data.isBlank()) {
                return false;
            }
            final var normalized = Format.windowsToUnix(data);
            final var sepIdx = normalized.indexOf(ECtransSetup.SEPARATOR);
            final var propsText = sepIdx >= 0 ? normalized.substring(0, sepIdx) : normalized;
            final var sb = new StringBuilder();
            for (final var rawLine : propsText.split("\n")) {
                if (sb.length() == 0) {
                    sb.append(rawLine);
                } else {
                    sb.append(' ').append(rawLine.trim());
                }
                var quoteCount = 0;
                for (var i = 0; i < sb.length(); i++) {
                    if (sb.charAt(i) == '"')
                        quoteCount++;
                }
                if (quoteCount % 2 == 0) {
                    if (checkLineHasError(sb.toString()))
                        return true;
                    sb.setLength(0);
                }
            }
            if (!sb.isEmpty() && checkLineHasError(sb.toString()))
                return true;
        } catch (final Exception ignored) {
        }
        return false;
    }

    static boolean hasJavascript(final Destination dest) {
        try {
            final var data = dest.getData();
            if (data == null) {
                return false;
            }
            final var normalized = Format.windowsToUnix(data);
            final var sepIdx = normalized.indexOf(ECtransSetup.SEPARATOR);
            return sepIdx >= 0 && !normalized.substring(sepIdx + ECtransSetup.SEPARATOR.length()).trim().isEmpty();
        } catch (final Exception ignored) {
        }
        return false;
    }

    private static boolean checkLineHasError(final String line) {
        final var m = PROP_LINE.matcher(line);
        if (!m.find()) {
            return false;
        }
        final var key = m.group(1);
        final var dotIdx = key.indexOf('.');
        if (dotIdx < 0) {
            return false;
        }
        // alias.<destName> keys are dynamic (one per associated destination) — the option name
        // is an arbitrary destination name, not a static parameter, so there is no static OPTION_MAP entry. The
        // nested "key=value" pairs inside the quoted value are still validated below against the known alias
        // sub-options (pattern, ignore, target, lifeTime, delay, etc.). Note: we deliberately reference
        // ECtransOptions.DESTINATION_ALIAS_PATTERN directly here rather than ecmwf.ecpds.master.transfer.AliasesParser,
        // since that class has a static initializer that only works inside the MasterServer process (it looks up the
        // live database instance) — loading it from this HTTP/MonitorServer-side action would throw a
        // ClassCastException.
        final var modulePrefix = key.substring(0, dotIdx).toLowerCase();
        if ("alias".equals(modulePrefix)) {
            final var vm = QUOTED_VALUE.matcher(line);
            if (!vm.find()) {
                return false;
            }
            return hasNestedOptionError(ECtransOptions.DESTINATION_ALIAS_PATTERN.getSubOptions(), false, vm.group(1));
        }
        final var meta = OPTION_MAP.get(key.toLowerCase());
        if (meta == null) {
            return true;
        }
        final var vm = QUOTED_VALUE.matcher(line);
        if (!vm.find()) {
            return false;
        }
        final var value = vm.group(1);
        if (!meta.choices().isEmpty() && !meta.choices().contains(value)) {
            return true;
        }
        if (isTypeError(meta.type(), value)) {
            return true;
        }
        return hasNestedOptionError(meta.subOptions(), meta.freeForm(), value);
    }

    /**
     * Validates the nested "key=value" (or key&gt;=/&lt;=/!=value) pairs inside an options-string value, mirroring
     * checkNestedSubOptions() in ecpds.js. Returns true if an unknown key, an invalid choice, or an invalid type is
     * found for one of the entries. No-op (returns false) when the option has no known sub-options or is declared
     * free-form.
     */
    private static boolean hasNestedOptionError(final List<SubOption> subOptions, final boolean freeForm,
            final String value) {
        if (freeForm || subOptions == null || subOptions.isEmpty()) {
            return false;
        }
        final Set<String> seenKeys = new HashSet<>();
        for (final var rawToken : value.split("[;,\\n]")) {
            final var token = rawToken.trim();
            if (token.isEmpty()) {
                continue;
            }
            final var tm = NESTED_OPTION.matcher(token);
            if (!tm.find()) {
                // Not a "key=value" pair (e.g. a bare flag) — nothing to validate.
                continue;
            }
            final var subKey = tm.group(1).trim();
            var subValue = tm.group(3).trim();
            if (subValue.length() > 1 && subValue.startsWith("\"") && subValue.endsWith("\"")) {
                subValue = subValue.substring(1, subValue.length() - 1);
            }
            SubOption sub = null;
            for (final var candidate : subOptions) {
                if (candidate.name().equals(subKey)) {
                    sub = candidate;
                    break;
                }
            }
            if (sub == null) {
                return true;
            }
            // The underlying parser (ecmwf.common.text.Options) stores nested options in a map, so a
            // repeated key silently overwrites the previous one instead of combining values.
            if (!seenKeys.add(subKey)) {
                return true;
            }
            if (!sub.choices().isEmpty() && !sub.choices().contains(subValue)) {
                return true;
            }
            if (isTypeError(sub.clazz(), subValue)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isTypeError(final Class<?> type, final String value) {
        if (type == Boolean.class) {
            return !List.of("yes", "no", "true", "false").contains(value.toLowerCase());
        }
        if (type == Integer.class) {
            return !"max-integer".equals(value) && !value.matches("-?\\d+");
        }
        if (type == Long.class) {
            return !"max-long".equals(value) && !value.matches("-?\\d+");
        }
        if (type == Double.class) {
            return !"max-double".equals(value) && !value.matches("-?\\d+(\\.\\d+)?");
        }
        if (type == ByteSize.class) {
            return !"max-size".equals(value) && !value.matches("(?i)\\d+(b|kb|mb|gb|pb|tb|eb)?");
        }
        if (type == Duration.class) {
            return !value.matches("-?\\d+")
                    && !value.matches("[-+]?P(?:\\d+D)?(?:T(?:\\d+H)?(?:\\d+M)?(?:\\d+(?:[.,]\\d{0,9})?S)?)?")
                    && !value.matches("-?\\d+[ywdhmsz]");
        }
        if (type == Period.class) {
            return !value.matches("-?\\d+") && !value.matches("[-+]?P(?:\\d+Y)?(?:\\d+M)?(?:\\d+W)?(?:\\d+D)?");
        }
        if (type == TimeRange.class) {
            final var timeRe = "(?:[01]\\d|2[0-3]):[0-5]\\d(?::[0-5]\\d(?:\\.\\d{1,9})?)?";
            final var rangeRe = timeRe + "-" + timeRe;
            return !value.matches(rangeRe + "(?:," + rangeRe + ")*");
        }
        return false;
    }

    static String buildFlagHtml(final Destination d) {
        final var iso = d.getCountryIso();
        if (iso == null || iso.isBlank() || !iso.matches("[A-Za-z]{2}")) {
            return "";
        }
        final var liso = iso.toLowerCase();
        String countryName = "";
        try {
            final var c = d.getCountry();
            if (c != null && c.getName() != null) {
                countryName = escapeHtml(c.getName());
            }
        } catch (final Exception ignored) {
        }
        if ("ex".equals(liso)) {
            return "<i class=\"bi bi-globe\" title=\"" + countryName
                    + "\" style=\"font-size:1.1em;display:block\"></i>";
        }
        return "<span class=\"fi fi-" + liso + "\" title=\"" + countryName + "\" data-iso=\"" + liso + "\" data-name=\""
                + countryName + "\" style=\"font-size:1.1em;display:block\"></span>";
    }

    static String buildNameHtml(final Destination d, final Set<String> proxyDestNames, final boolean propErr,
            final boolean jsNonEmpty, final String contextPath) {
        final var sb = new StringBuilder();
        final var active = d.getActive();
        final var id = escapeHtml(d.getId());
        final var href = escapeHtml(contextPath + DEST_BASE_PATH + "/" + org.springframework.web.util.UriUtils
                .encodePathSegment(d.getId(), java.nio.charset.StandardCharsets.UTF_8));

        sb.append("<span style=\"white-space:nowrap\">");
        if (!active) {
            sb.append(
                    "<i class=\"bi bi-slash-circle-fill text-danger me-1\" title=\"Disabled\" style=\"font-size:0.78rem;\"></i>");
        }
        if (!active) {
            sb.append("<a href=\"").append(href).append(
                    "\" class=\"fw-semibold dest-list-link\" style=\"text-decoration:line-through;color:var(--bs-secondary-color)\">")
                    .append(id).append("</a>");
        } else {
            sb.append("<a href=\"").append(href).append("\" class=\"fw-semibold text-decoration-none dest-list-link\">")
                    .append(id).append("</a>");
        }
        // Type badge
        final var typeText = d.getTypeText();
        if (typeText != null && !typeText.isBlank()) {
            switch (typeText) {
            case "Gold":
                sb.append(
                        "<span class=\"dest-page-type dest-type-gold ms-1\"><i class=\"bi bi-trophy-fill\"></i> Gold</span>");
                break;
            case "Silver":
                sb.append(
                        "<span class=\"dest-page-type dest-type-silver ms-1\"><i class=\"bi bi-award-fill\"></i> Silver</span>");
                break;
            case "Bronze":
                sb.append(
                        "<span class=\"dest-page-type dest-type-bronze ms-1\"><i class=\"bi bi-award\"></i> Bronze</span>");
                break;
            case "Basic":
                sb.append(
                        "<span class=\"dest-page-type dest-type-basic ms-1\"><i class=\"bi bi-patch-check\"></i> Basic</span>");
                break;
            default:
                sb.append("<span class=\"dest-page-type ms-1\">").append(escapeHtml(typeText)).append("</span>");
            }
        }
        // Monitor visibility
        if (!d.getShowInMonitors()) {
            sb.append(
                    "<i class=\"bi bi-eye-slash text-muted ms-1\" title=\"Not shown in Monitor Display\" style=\"font-size:0.78rem;\"></i>");
        }
        // Compression icon
        final var filterName = d.getFilterName();
        if (filterName != null && !filterName.isBlank() && !"none".equals(filterName)) {
            sb.append(buildCompressionIcon(filterName));
        }
        // Proxy icon
        if (proxyDestNames.contains(d.getId())) {
            sb.append(
                    "<i class=\"bi bi-hdd-network text-secondary ms-1\" title=\"Uses a Proxy Host\" style=\"font-size:0.78rem;\"></i>");
        }
        // Editor warning badges
        if (propErr) {
            sb.append(
                    "<span class=\"ms-1 text-warning\" style=\"font-size:0.85rem;\" title=\"Properties editor has errors\"><i class=\"bi bi-exclamation-triangle-fill\"></i></span>");
        }
        if (jsNonEmpty) {
            sb.append(
                    "<span class=\"ms-1 text-secondary\" style=\"font-size:0.85rem;\" title=\"JavaScript is configured\"><i class=\"bi bi-braces\"></i></span>");
        }
        sb.append("</span>");
        // Comment
        final var comment = d.getComment();
        if (comment != null && !comment.isBlank()) {
            sb.append("<div class=\"text-muted\" style=\"font-size:0.78rem;line-height:1.3;margin-top:1px;\">")
                    .append(escapeHtml(comment)).append("</div>");
        }
        return sb.toString();
    }

    static String buildStatusHtml(final Destination d) {
        final var status = d.getFormattedStatus();
        if (status == null) {
            return "";
        }
        final var base = status.contains("-") ? status.substring(0, status.indexOf('-')) : status;
        final String cls;
        switch (base.trim()) {
        case "Running":
            cls = "badge bg-success";
            break;
        case "Waiting":
        case "Retrying":
        case "Interrupted":
            cls = "badge bg-warning text-dark";
            break;
        case "Restarting":
        case "Resending":
            cls = "badge bg-info text-dark";
            break;
        case "Idle":
            cls = "badge bg-secondary";
            break;
        default:
            cls = "badge bg-danger";
        }
        return "<span class=\"" + cls + "\" title=\"" + escapeHtml(status) + "\">" + escapeHtml(status) + "</span>";
    }

    static String buildAliasesHtml(final Destination d, final String contextPath) {
        Collection<Destination> aliases;
        try {
            aliases = d.getAliases();
        } catch (final Exception e) {
            return "";
        }
        if (aliases == null || aliases.isEmpty()) {
            return "<span class=\"badge bg-body-tertiary text-muted border fst-italic\">none</span>";
        }
        if (aliases.size() == 1) {
            final var aid = escapeHtml(aliases.iterator().next().getId());
            final var path = escapeHtml(contextPath + DEST_BASE_PATH + "/" + org.springframework.web.util.UriUtils
                    .encodePathSegment(aliases.iterator().next().getId(), java.nio.charset.StandardCharsets.UTF_8));
            return "<a href=\"" + path
                    + "\" class=\"badge bg-body-tertiary text-secondary border text-decoration-none\" title=\"" + aid
                    + " is an alias for " + escapeHtml(d.getId()) + "\">" + aid + "</a>";
        }
        // Multiple aliases — Bootstrap dropdown
        final var sb = new StringBuilder();
        sb.append("<div class=\"dropdown\">").append(
                "<button class=\"badge bg-body-tertiary text-secondary border text-decoration-none dropdown-toggle\" ")
                .append("style=\"cursor:pointer;\" ")
                .append("data-bs-toggle=\"dropdown\" data-bs-auto-close=\"true\" data-bs-boundary=\"viewport\">")
                .append(aliases.size()).append(" aliases").append("</button>")
                .append("<ul class=\"dropdown-menu\" style=\"max-height:300px;overflow-y:auto;\">");
        for (final Destination alias : aliases) {
            final var aid = escapeHtml(alias.getId());
            sb.append("<li><a class=\"dropdown-item\" href=\"")
                    .append(escapeHtml(contextPath + DEST_BASE_PATH + "/"
                            + org.springframework.web.util.UriUtils.encodePathSegment(alias.getId(),
                                    java.nio.charset.StandardCharsets.UTF_8)))
                    .append("\" title=\"").append(aid).append(" is an alias for ").append(escapeHtml(d.getId()))
                    .append("\">").append(aid).append("</a></li>");
        }
        sb.append("</ul></div>");
        return sb.toString();
    }

    static String buildCategoryHtml(final Destination d) {
        final var typeText = d.getTypeText();
        if (typeText == null || typeText.isBlank()) {
            return "";
        }
        return switch (typeText) {
        case "Gold" -> "<span class=\"dest-page-type dest-type-gold\"><i class=\"bi bi-trophy-fill\"></i> Gold</span>";
        case "Silver" -> "<span class=\"dest-page-type dest-type-silver\"><i class=\"bi bi-award-fill\"></i> Silver</span>";
        case "Bronze" -> "<span class=\"dest-page-type dest-type-bronze\"><i class=\"bi bi-award\"></i> Bronze</span>";
        case "Basic" -> "<span class=\"dest-page-type dest-type-basic\"><i class=\"bi bi-patch-check\"></i> Basic</span>";
        default -> "<span class=\"dest-page-type\">" + escapeHtml(typeText) + "</span>";
        };
    }

    static String buildCompressionHtml(final Destination d) {
        final var f = d.getFilterName();
        if (f == null || f.isBlank() || "none".equals(f)) {
            return "<span class=\"badge rounded-pill border fw-normal bg-body-tertiary text-muted fst-italic\">None</span>";
        }
        return buildCompressionIcon(f) + " <small class=\"text-muted\">" + escapeHtml(f) + "</small>";
    }

    static String buildEnabledHtml(final Destination d) {
        return d.getActive()
                ? "<i class=\"bi bi-check-circle-fill text-success\" title=\"Enabled\" style=\"font-size:0.9rem;\"></i>"
                : "<i class=\"bi bi-x-circle-fill text-danger\" title=\"Disabled\" style=\"font-size:0.9rem;\"></i>";
    }

    static String buildAcquisitionHtml(final Destination d) {
        return d.getAcquisition()
                ? "<i class=\"bi bi-check-circle-fill text-success\" title=\"Acquisition\" style=\"font-size:0.9rem;\"></i>"
                : "<i class=\"bi bi-dash text-muted\" style=\"font-size:0.9rem;\"></i>";
    }

    static String buildShowInMonitorsHtml(final Destination d) {
        return d.getShowInMonitors()
                ? "<i class=\"bi bi-check-circle-fill text-success\" title=\"Shown in monitors\" style=\"font-size:0.9rem;\"></i>"
                : "<i class=\"bi bi-dash text-muted\" style=\"font-size:0.9rem;\"></i>";
    }

    private static String buildCompressionIcon(final String name) {
        final String icon;
        switch (name) {
        case "zip":
            icon = "bi-file-zip";
            break;
        case "gzip":
            icon = "bi-file-earmark-zip";
            break;
        case "lzma":
            icon = "bi-box-seam";
            break;
        case "bzip2a":
            icon = "bi-archive";
            break;
        case "lbzip2":
            icon = "bi-cpu";
            break;
        case "lz4":
            icon = "bi-lightning";
            break;
        case "snappy":
            icon = "bi-lightning-charge";
            break;
        case "zstd":
            icon = "bi-stack";
            break;
        default:
            icon = "bi-file-zip";
        }
        return "<i class=\"bi " + icon + " text-muted\" title=\"" + escapeHtml(name)
                + "\" style=\"font-size:0.85rem\"></i>";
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
