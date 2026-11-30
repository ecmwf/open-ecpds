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

package ecmwf.ecpds.master.plugin.http.services.transfer;

import java.time.Duration;
import java.time.Period;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import ecmwf.common.ectrans.ECtransGroups;
import ecmwf.common.ectrans.ECtransOptionRegistry;
import ecmwf.common.ectrans.ECtransOptionValidation;
import ecmwf.common.ectrans.ECtransSetup;
import ecmwf.common.ectrans.SubOption;
import ecmwf.common.technical.ByteSize;
import ecmwf.common.technical.TimeRange;
import ecmwf.common.text.Format;
import ecmwf.ecpds.master.plugin.http.model.transfer.Host;
import ecmwf.ecpds.master.plugin.http.model.transfer.TransferException;

public final class HostPropertyValidation {
    private HostPropertyValidation() {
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

    /** Map from lowercase module.option name → OptionMeta, built once at startup. */
    private static final Map<String, OptionMeta> OPTION_MAP = buildOptionMap();

    private static Map<String, OptionMeta> buildOptionMap() {
        final var map = new HashMap<String, OptionMeta>();
        for (final var opt : ECtransOptionRegistry.get(ECtransGroups.HOST)) {
            if (opt.isVisible()) {
                map.put(opt.getParameter().toLowerCase(), new OptionMeta(opt.getClazz(), opt.getChoicesAsStrings(),
                        opt.getSubOptions(), opt.hasFreeFormSubOptions()));
            }
        }
        return map;
    }

    /**
     * Returns true if the host's properties text contains at least one error, mirroring the validation logic in the
     * Ace-based Properties editor (fields.jsp / ecpds.js checkValueForType):
     * <ul>
     * <li>Unrecognized module.option key → "not recognized" error</li>
     * <li>Quoted value whose type doesn't match the option's declared type → type error</li>
     * <li>Quoted value not in the option's choices list (when choices are defined) → choices error</li>
     * </ul>
     */
    public static boolean hasPropertyErrors(final Host host) {
        try {
            final var data = host.getData();
            if (data == null || data.isBlank()) {
                return hasDependencyErrors(host, "");
            }
            // Only look at the properties section (before the separator)
            final var normalized = Format.windowsToUnix(data);
            final var sepIdx = normalized.indexOf(ECtransSetup.SEPARATOR);
            final var propsText = sepIdx >= 0 ? normalized.substring(0, sepIdx) : normalized;
            // Reassemble logical lines: a value spanning multiple lines (multi-line quoted string)
            // must be joined before validation so continuation lines are not mistaken for keys.
            final var sb = new StringBuilder();
            for (final var rawLine : propsText.split("\n")) {
                if (sb.length() == 0) {
                    sb.append(rawLine);
                } else {
                    // We are inside an open quoted value — append continuation
                    sb.append(' ').append(rawLine.trim());
                }
                // Count unescaped quotes to decide if the logical line is complete
                var quoteCount = 0;
                for (var i = 0; i < sb.length(); i++) {
                    if (sb.charAt(i) == '"') {
                        quoteCount++;
                    }
                }
                if (quoteCount % 2 == 0) {
                    // Balanced quotes → logical line is complete
                    if (checkLineHasError(sb.toString())) {
                        return true;
                    }
                    sb.setLength(0);
                }
                // Odd quote count → multi-line value, keep accumulating
            }
            // Handle any unterminated trailing line
            if (!sb.isEmpty() && checkLineHasError(sb.toString())) {
                return true;
            }
            return hasDependencyErrors(host, normalized);
        } catch (final Exception ignored) {
        }
        return false;
    }

    private static boolean hasDependencyErrors(final Host host, final String data) throws TransferException {
        final var problems = ECtransOptionValidation.validate(ECtransGroups.HOST, data, null).stream()
                .filter(problem -> !problem.deferred()).toList();
        if (problems.isEmpty())
            return false;
        final var method = host.getTransferMethod();
        final var module = method == null ? null : method.getEcTransModuleName();
        return problems.stream().anyMatch(problem -> module == null || "ecaccess".equals(module)
                || ECtransOptionValidation.find(ECtransGroups.HOST, problem.option()).getModule().equals(module));
    }

    private static boolean checkLineHasError(final String line) {
        final var m = PROP_LINE.matcher(line);
        if (!m.find()) {
            return false;
        }
        final var key = m.group(1);
        // Only validate keys that look like module.option (contain a dot)
        if (key.indexOf('.') < 0) {
            return false;
        }
        final var meta = OPTION_MAP.get(key.toLowerCase());
        if (meta == null) {
            // Unrecognized option name → error
            return true;
        }
        // Check value type (only when the value is quoted, matching JS editor behaviour)
        final var vm = QUOTED_VALUE.matcher(line);
        if (!vm.find()) {
            return false;
        }
        final var value = vm.group(1);
        // Choices validation (takes precedence for type errors when choices are defined)
        if (!meta.choices().isEmpty() && !meta.choices().contains(value)) {
            return true;
        }
        // Type validation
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
            // ISO-8601 duration, plain integer, or legacy suffix format (e.g. "48h")
            return !value.matches("-?\\d+")
                    && !value.matches("[-+]?P(?:\\d+D)?(?:T(?:\\d+H)?(?:\\d+M)?(?:\\d+(?:[.,]\\d{0,9})?S)?)?")
                    && !value.matches("-?\\d+[ywdhmsz]");
        }
        if (type == Period.class) {
            // ISO-8601 period or plain integer
            return !value.matches("-?\\d+") && !value.matches("[-+]?P(?:\\d+Y)?(?:\\d+M)?(?:\\d+W)?(?:\\d+D)?");
        }
        if (type == TimeRange.class) {
            // One or more HH:mm[-ss]-HH:mm[-ss] ranges separated by commas
            final var timeRe = "(?:[01]\\d|2[0-3]):[0-5]\\d(?::[0-5]\\d(?:\\.\\d{1,9})?)?";
            final var rangeRe = timeRe + "-" + timeRe;
            return !value.matches(rangeRe + "(?:," + rangeRe + ")*");
        }
        return false;
    }

}
