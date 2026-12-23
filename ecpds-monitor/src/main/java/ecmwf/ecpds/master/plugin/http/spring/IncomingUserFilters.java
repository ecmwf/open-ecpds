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
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import ecmwf.common.ectrans.ECtransGroups;
import ecmwf.common.ectrans.ECtransOptionRegistry;
import ecmwf.common.ectrans.SubOption;
import ecmwf.common.technical.ByteSize;
import ecmwf.common.technical.TimeRange;
import ecmwf.ecpds.master.plugin.http.model.transfer.Destination;
import ecmwf.ecpds.master.plugin.http.model.transfer.IncomingPolicy;
import ecmwf.ecpds.master.plugin.http.model.transfer.IncomingUser;

final class IncomingUserFilters {
    private static final Logger log = LogManager.getLogger(IncomingUserFilters.class);

    private IncomingUserFilters() {
    }

    /** Pattern for property lines: module.optionName = value */
    private static final Pattern PROP_LINE = Pattern.compile("^\\s*([^#\\s][^\\s=]*)\\s*=");

    /** Pattern to extract a quoted value from a property line: option = "value" */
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

    /** Map from lowercase module.option name → OptionMeta, built once at startup from the USER group. */
    private static final Map<String, OptionMeta> OPTION_MAP = buildOptionMap();

    private static Map<String, OptionMeta> buildOptionMap() {
        final var map = new HashMap<String, OptionMeta>();
        for (final var opt : ECtransOptionRegistry.get(ECtransGroups.USER)) {
            if (opt.isVisible()) {
                map.put(opt.getParameter().toLowerCase(), new OptionMeta(opt.getClazz(), opt.getChoicesAsStrings(),
                        opt.getSubOptions(), opt.hasFreeFormSubOptions()));
            }
        }
        return map;
    }

    static Collection<IncomingUser> filterByProtocol(final Collection<IncomingUser> users, final String protocol) {
        return users.stream()
                .filter(u -> u.getIncomingConnections().stream()
                        .anyMatch(c -> protocol.equalsIgnoreCase(c.getProtocol())
                                || "mqtt".equalsIgnoreCase(protocol) && "mqtts".equalsIgnoreCase(c.getProtocol())))
                .toList();
    }

    static boolean isUnassigned(final IncomingUser user) throws Exception {
        if (!user.getAssociatedDestinations().isEmpty())
            return false;
        for (final var policy : user.getAssociatedIncomingPolicies())
            if (!policy.getAssociatedDestinations().isEmpty())
                return false;
        return true;
    }

    /**
     * Returns true if the user's properties text contains at least one error, mirroring the validation logic in the
     * Ace-based Properties editor (fields.jsp / ecpds.js checkValueForType).
     */
    static boolean hasPropertyErrors(final IncomingUser u) {
        try {
            final var data = u.getData();
            if (data == null || data.isBlank()) {
                return false;
            }
            final var sb = new StringBuilder();
            for (final var rawLine : data.split("\n")) {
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

    private static boolean checkLineHasError(final String line) {
        final var m = PROP_LINE.matcher(line);
        if (!m.find()) {
            return false;
        }
        final var key = m.group(1);
        if (key.indexOf('.') < 0) {
            return false;
        }
        final var meta = OPTION_MAP.get(key.toLowerCase());
        if (meta == null) {
            return true; // Unrecognized option → error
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

    static Collection<IncomingUser> filterByQB(final Collection<IncomingUser> users, final String enabledFilter,
            final String anonymousFilter, final String serviceFilter, final String totpFilter, final boolean propErrors,
            final String countryFilter, final String commentFilter) {
        final var filtered = new ArrayList<IncomingUser>();
        for (final IncomingUser u : users) {
            if (enabledFilter != null && !enabledFilter.isBlank()) {
                final boolean want = "yes".equalsIgnoreCase(enabledFilter);
                if (u.getActive() != want) {
                    continue;
                }
            }
            if (anonymousFilter != null && !anonymousFilter.isBlank()) {
                // Legacy filter: "yes" means open-access, "no" means not open-access
                final boolean want = "yes".equalsIgnoreCase(anonymousFilter);
                if (u.getAnonymous() != want) {
                    continue;
                }
            }
            if (serviceFilter != null && !serviceFilter.isBlank()) {
                if (!serviceFilter.equalsIgnoreCase(u.getPortalService())) {
                    continue;
                }
            }
            if (totpFilter != null && !totpFilter.isBlank()) {
                final boolean want = "yes".equalsIgnoreCase(totpFilter);
                if (u.getIsSynchronized() != want) {
                    continue;
                }
            }
            if (propErrors && !hasPropertyErrors(u)) {
                continue;
            }
            if (countryFilter != null && !countryFilter.isBlank()) {
                String iso = "";
                try {
                    final var country = u.getCountry();
                    iso = country != null ? country.getIso() : "";
                } catch (final Exception e) {
                    // A timeout must not silently drop users from the list.
                    if (QueryFailure.isTimeout(e))
                        throw e instanceof RuntimeException re ? re : new IllegalStateException(e);
                }
                if (!countryFilter.equalsIgnoreCase(iso)) {
                    continue;
                }
            }
            if (commentFilter != null && !commentFilter.isBlank()) {
                final var comment = u.getComment();
                if (!matchesGlob(comment != null ? comment : "", commentFilter, true)) {
                    continue;
                }
            }
            filtered.add(u);
        }
        return filtered;
    }

    /** Case-insensitive glob match supporting * and ? wildcards. */
    private static boolean matchesGlob(final String text, final String pattern, final boolean caseInsensitive) {
        final var t = caseInsensitive ? text.toLowerCase() : text;
        final var p = caseInsensitive ? pattern.toLowerCase() : pattern;
        return matchGlob(t, p, 0, 0);
    }

    private static boolean matchGlob(final String t, final String p, int ti, int pi) {
        while (pi < p.length()) {
            final char pc = p.charAt(pi);
            if (pc == '*') {
                while (pi < p.length() && p.charAt(pi) == '*')
                    pi++;
                if (pi == p.length())
                    return true;
                for (int i = ti; i <= t.length(); i++) {
                    if (matchGlob(t, p, i, pi))
                        return true;
                }
                return false;
            } else if (pc == '?') {
                if (ti >= t.length())
                    return false;
                ti++;
                pi++;
            } else {
                if (ti >= t.length() || t.charAt(ti) != pc)
                    return false;
                ti++;
                pi++;
            }
        }
        return ti == t.length();
    }

    static Collection<IncomingUser> filterUnassigned(final Collection<IncomingUser> users) {
        final var filtered = new ArrayList<IncomingUser>();
        for (final IncomingUser u : users) {
            try {
                if (isUnassigned(u))
                    filtered.add(u);
            } catch (final Exception e) {
                log.warn("Error checking assignments for user {}: {}", u.getId(), e.getMessage());
                // A timeout must not silently drop users from the list.
                if (QueryFailure.isTimeout(e))
                    throw e instanceof RuntimeException re ? re : new IllegalStateException(e);
            }
        }
        return filtered;
    }

    static Collection<IncomingUser> filterByDestination(final Collection<IncomingUser> users,
            final String destinationName) {
        final var filtered = new ArrayList<IncomingUser>();
        for (final IncomingUser u : users) {
            try {
                // Direct link: INCOMING_USER -> DESTINATION
                for (final Destination dest : u.getAssociatedDestinations()) {
                    if (destinationName.equals(dest.getName())) {
                        filtered.add(u);
                        break;
                    }
                }
                if (filtered.contains(u)) {
                    continue;
                }
                // Indirect link: INCOMING_USER -> POLICY -> DESTINATION
                outer: for (final IncomingPolicy policy : u.getAssociatedIncomingPolicies()) {
                    for (final Destination dest : policy.getAssociatedDestinations()) {
                        if (destinationName.equals(dest.getName())) {
                            filtered.add(u);
                            break outer;
                        }
                    }
                }
            } catch (final Exception e) {
                log.warn("Error checking destinations for user {}: {}", u.getId(), e.getMessage());
                // A timeout must not silently drop users from the list.
                if (QueryFailure.isTimeout(e))
                    throw e instanceof RuntimeException re ? re : new IllegalStateException(e);
            }
        }
        return filtered;
    }

    static Collection<IncomingUser> filterByPolicy(final Collection<IncomingUser> users, final String policyId) {
        final var filtered = new ArrayList<IncomingUser>();
        for (final IncomingUser u : users) {
            try {
                for (final IncomingPolicy policy : u.getAssociatedIncomingPolicies()) {
                    if (policyId.equals(policy.getId())) {
                        filtered.add(u);
                        break;
                    }
                }
            } catch (final Exception e) {
                log.warn("Error checking policies for user {}: {}", u.getId(), e.getMessage());
            }
        }
        return filtered;
    }

}
