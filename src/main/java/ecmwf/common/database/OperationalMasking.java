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
 */
package ecmwf.common.database;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import ecmwf.common.ectrans.ECtransOption;
import ecmwf.common.ectrans.ECtransOptionDefinition;
import ecmwf.common.ectrans.ECtransOptionRegistry;
import ecmwf.common.ectrans.ECtransGroups;
import ecmwf.common.ectrans.ECtransSetup;

/**
 * Turns the data field of a host or a destination into options that are safe to show to a user who may read the host:
 * every option that the options file marks as secured or invisible is replaced by {@code ********} (as the Monitor
 * does), and so is anything that looks like a credential. The script that may follow the options is returned as it is
 * stored: it holds logic, not secrets (credentials are read from the options at run time).
 */
public final class OperationalMasking {
    /** What replaces a hidden value. */
    public static final String HIDDEN = "********";

    /** Options whose name says they hold a credential. */
    private static final Pattern CREDENTIAL_NAME = Pattern
            .compile("(?i).*(password|passphrase|passwd|secret|token|credential|privatekey|sharedkey|apikey|accesskey"
                    + "|authheader).*");

    /** Plain switches and numbers are not credentials even when their name looks like one (ftp.nopassword=yes). */
    private static final Pattern PLAIN_VALUE = Pattern.compile("(?i)yes|no|true|false|on|off|-?[0-9]{1,18}");

    /** A credential written inside a value, such as {@code url=mqtt://h:1883;name=u;password=secret}. */
    private static final Pattern EMBEDDED = Pattern
            .compile("(?i)\\b(password|passwd|pwd|passphrase|secret|token|apikey)(\\s*[=:]\\s*)[^;,\\s\"]+");

    /** One property line of the data field: {@code module.name = "value"}. */
    private static final Pattern LINE = Pattern.compile("^([A-Za-z0-9_.-]+) = \"(.*)\"$");

    private static final Set<String> HIDDEN_OPTIONS = ECtransOptionRegistry.all().stream()
            .filter(option -> option.isSecured() || !option.isVisible()).map(ECtransOptionDefinition::getParameter)
            .collect(Collectors.toUnmodifiableSet());

    private OperationalMasking() {
    }

    /** Masks one option. */
    static String value(final String name, final String value) {
        if (HIDDEN_OPTIONS.contains(name))
            return HIDDEN;
        if (value == null || value.isEmpty())
            return value;
        if (CREDENTIAL_NAME.matcher(name).matches() && !PLAIN_VALUE.matcher(value.trim()).matches())
            return HIDDEN;
        return EMBEDDED.matcher(value).replaceAll("$1$2" + HIDDEN);
    }

    /** The options of a data field, in name order, with the hidden values masked. */
    public static Map<String, String> options(final String module, final String data) {
        final var result = new LinkedHashMap<String, String>();
        if (data == null || data.isBlank())
            return result;
        // The setup already hides the secured options; the second pass below also covers the invisible ones and
        // the credentials that are not declared as secured.
        final var text = new ECtransSetup(module == null ? "" : module, data).getProperties(true);
        for (final var line : text.split("\n")) {
            final var matcher = LINE.matcher(line.trim());
            if (matcher.matches() && ECtransOption.isShown(matcher.group(1)))
                result.put(matcher.group(1), value(matcher.group(1), matcher.group(2)));
        }
        return result;
    }

    /**
     * What changed between two data fields: one entry per option that differs, with the values masked. An option whose
     * value is hidden appears with {@code ********} on both sides when it changed.
     */
    public static List<Map<String, Object>> optionChanges(final String module, final String before,
            final String after) {
        final var old = raw(module, before);
        final var current = raw(module, after);
        final var names = new java.util.TreeSet<String>(old.keySet());
        names.addAll(current.keySet());
        names.removeIf(name -> !ECtransOption.isShown(name));
        final var result = new ArrayList<Map<String, Object>>();
        for (final var name : names) {
            final var was = old.get(name);
            final var is = current.get(name);
            if (!java.util.Objects.equals(was, is)) {
                final var change = new LinkedHashMap<String, Object>();
                change.put("option", name);
                change.put("before", was == null ? null : value(name, was));
                change.put("after", is == null ? null : value(name, is));
                result.add(change);
            }
        }
        return result;
    }

    /** The options as stored: only to compare them, never returned. */
    private static Map<String, String> raw(final String module, final String data) {
        final var result = new LinkedHashMap<String, String>();
        if (data == null || data.isBlank())
            return result;
        for (final var line : new ECtransSetup(module == null ? "" : module, data).getProperties(false).split("\n")) {
            final var matcher = LINE.matcher(line.trim());
            if (matcher.matches())
                result.put(matcher.group(1), matcher.group(2));
        }
        return result;
    }

    private static final Pattern SECRET_ASSIGNED = Pattern
            .compile("(?i)\\b(password|passwd|secret|token|api[_-]?key)(\\s*[=:]\\s*)\\S+");
    private static final Pattern SECRET_SPACED = Pattern
            .compile("(?i)\\b(password|passwd|secret|token|api[_-]?key)\\s+[A-Za-z0-9._~+/=-]{12,}");
    private static final Pattern AUTHORIZATION = Pattern
            .compile("(?i)\\bauthorization\\s*[=:]\\s*(?:(?:bearer|basic)\\s+)?\\S+");
    private static final Pattern CREDENTIAL = Pattern.compile("(?i)\\b(?:bearer|basic)\\s+\\S+|ecpds_pat_\\S+");

    /**
     * Free text of an event (a comment, a message) as it may leave the Master: one line, at most {@code max}
     * characters, and anything that looks like a credential ({@code password=...}, an authorization header, a token)
     * hidden.
     */
    public static String scrub(final Object value, final int max) {
        if (!(value instanceof String raw))
            return null;
        var clean = raw.replaceAll("[\\p{Cntrl}\\s]+", " ").trim();
        clean = AUTHORIZATION.matcher(clean).replaceAll("authorization=********");
        clean = SECRET_ASSIGNED.matcher(clean).replaceAll("$1=********");
        clean = SECRET_SPACED.matcher(clean).replaceAll("$1=********");
        clean = CREDENTIAL.matcher(clean).replaceAll("********");
        if (clean.isEmpty())
            return null;
        return clean.length() > max ? clean.substring(0, max - 1) + "…" : clean;
    }

    /**
     * An address or host name with its identifying part hidden: {@code 192.168.*.*} for an IPv4 address,
     * {@code 2001:db8:*} for an IPv6 address and {@code *.example.org} for a name. It keeps enough to tell the network
     * or the organisation, not the machine.
     */
    public static String host(final Object value) {
        if (!(value instanceof String raw) || raw.isBlank())
            return null;
        final var host = raw.trim();
        if (host.matches("\\d{1,3}(\\.\\d{1,3}){3}")) {
            final var part = host.split("\\.");
            return part[0] + "." + part[1] + ".*.*";
        }
        if (host.contains(":") && host.matches("[0-9A-Fa-f:.]{2,45}")) {
            final var part = host.split(":");
            return host.startsWith(":") || part.length < 2 || part[0].isEmpty() ? "::*"
                    : part[0] + ":" + part[1] + ":*";
        }
        final var dot = host.indexOf('.');
        return host.matches("[A-Za-z0-9.-]{1,255}") && dot > 0 && dot < host.length() - 1 ? "*" + host.substring(dot)
                : "*";
    }

    /**
     * The data field never leaves as stored: in a row of an operational query, {@code HOS_DATA} and {@code DES_DATA}
     * become {@code HOS_OPTIONS}/{@code DES_OPTIONS} (hidden values masked) and {@code HOS_SCRIPT}/{@code DES_SCRIPT},
     * {@code INU_DATA} (a data user) becomes {@code INU_OPTIONS} and {@code WEU_ENVIRONMENT} (a web user) becomes
     * {@code WEU_OPTIONS}. An error here fails the whole query rather than returning the raw text.
     */
    public static void protect(final Map<String, Object> row) {
        for (final var field : new String[] { "HOS_DATA", "DES_DATA" }) {
            if (row.containsKey(field)) {
                final var data = (String) row.remove(field);
                final var module = (String) row.get("HOS_TYPE");
                row.put(field.substring(0, 3) + "_OPTIONS", options(module, data));
                row.put(field.substring(0, 3) + "_SCRIPT", script(module, data));
            }
        }
        // The properties of a data user and of a web user have the same form as the options of a host.
        if (row.containsKey("INU_DATA"))
            row.put("INU_OPTIONS",
                    options(ECtransGroups.Module.USER_PORTAL.getName(), (String) row.remove("INU_DATA")));
        if (row.containsKey("WEU_ENVIRONMENT"))
            row.put("WEU_OPTIONS",
                    options(ECtransGroups.Module.WEB_MONITOR.getName(), (String) row.remove("WEU_ENVIRONMENT")));
    }

    /** The script that follows the options of a data field, or null if there is none. */
    public static String script(final String module, final String data) {
        if (data == null || data.isBlank())
            return null;
        final var script = new ECtransSetup(module == null ? "" : module, data).getScript();
        return script.isBlank() ? null : script;
    }
}
