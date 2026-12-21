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
package ecmwf.ecpds.master;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import ecmwf.common.database.ChangeLogFields;
import ecmwf.common.database.DataBaseObject;
import ecmwf.common.database.OperationalMasking;

/**
 * Turns the old and the new object of a change log entry into the list of what changed, as the Monitor's change log
 * page shows it: only the fields the Monitor knows, never the value of a password, options with their hidden values
 * masked. The stored objects are never returned as they are.
 */
final class OperationalChangeLog {
    private static final String HOST_EVENT = "AUDIT_HOST_EVENT";
    private static final int MAX_VALUE = 200;

    private OperationalChangeLog() {
    }

    /**
     * Describes one entry.
     *
     * @param oldObject
     *            the object before the change
     * @param newObject
     *            the object after the change
     *
     * @return the description: {@code type}, optional {@code event} and {@code host}, and the list of {@code changes}
     */
    static Map<String, Object> describe(final String oldObject, final String newObject) {
        final var before = parse(oldObject);
        final var after = parse(newObject);
        final var result = new LinkedHashMap<String, Object>();
        final var changes = new ArrayList<Map<String, Object>>();
        if (after.containsKey(HOST_EVENT)) {
            result.put("type", "Host event");
            result.put("event", clip(after.get(HOST_EVENT)));
            result.put("host", clip(after.get("HOS_NICKNAME")));
            result.put("hostId", clip(after.get("HOS_NAME")));
            for (final var field : new String[] { "ASO_ALLOCATED", "HOS_EXISTS", "HOS_ACTIVE", "ASO_PRIORITY" })
                if (!java.util.Objects.equals(before.get(field), after.get(field)))
                    changes.add(change(field, before.get(field), after.get(field)));
        } else {
            final var host = after.containsKey("HOS_NAME") || before.containsKey("HOS_NAME");
            result.put("type", host ? "Host settings" : "Destination settings");
            final var module = after.getOrDefault("HOS_TYPE", before.get("HOS_TYPE"));
            final var names = new java.util.LinkedHashSet<>(after.keySet());
            names.addAll(before.keySet());
            for (final var name : names) {
                final var label = ChangeLogFields.label(name);
                if (label.isEmpty() || java.util.Objects.equals(before.get(name), after.get(name)))
                    continue;
                if (label.endsWith("(*)")) {
                    // A secret such as the password of a host: the Monitor shows that it changed, nothing else.
                    final var entry = new LinkedHashMap<String, Object>();
                    entry.put("field", label.substring(0, label.length() - 3));
                    entry.put("modified", true);
                    changes.add(entry);
                } else if (name.endsWith("_DATA")) {
                    final var options = OperationalMasking.optionChanges(module, before.get(name), after.get(name));
                    if (!options.isEmpty()) {
                        final var entry = new LinkedHashMap<String, Object>();
                        entry.put("field", label);
                        entry.put("options", options);
                        changes.add(entry);
                    }
                    if (!java.util.Objects.equals(OperationalMasking.script(module, before.get(name)),
                            OperationalMasking.script(module, after.get(name)))) {
                        final var entry = new LinkedHashMap<String, Object>();
                        entry.put("field", "Script");
                        entry.put("modified", true);
                        changes.add(entry);
                    }
                } else {
                    final var entry = change(name, before.get(name), after.get(name));
                    entry.put("field", label);
                    changes.add(entry);
                }
            }
        }
        result.put("changes", changes);
        return result;
    }

    private static Map<String, Object> change(final String field, final String before, final String after) {
        final var entry = new LinkedHashMap<String, Object>();
        entry.put("field", field);
        entry.put("before", clip(before));
        entry.put("after", clip(after));
        return entry;
    }

    private static String clip(final String value) {
        if (value == null)
            return null;
        final var clean = value.replaceAll("[\\p{Cntrl}\\s]+", " ").trim();
        return clean.length() > MAX_VALUE ? clean.substring(0, MAX_VALUE - 1) + "…" : clean;
    }

    /**
     * Reads {@code [NAME] value} lines; a value over several lines sits between the two tags the writer adds. A value
     * shown as {@code (empty)} is empty. {@code [AUDIT_HOST_EVENT]text} has no space after the bracket.
     */
    static Map<String, String> parse(final String object) {
        final var fields = new LinkedHashMap<String, String>();
        if (object == null)
            return fields;
        final List<String> lines = object.lines().toList();
        for (var i = 0; i < lines.size(); i++) {
            final var line = lines.get(i);
            final var end = line.indexOf(']');
            if (!line.startsWith("[") || end < 2)
                continue;
            final var name = line.substring(1, end);
            var value = line.substring(end + 1);
            if (value.isEmpty() && i + 1 < lines.size()
                    && lines.get(i + 1).equals(DataBaseObject.TAG_ACROSS_MULTIPLE_LINES)) {
                final var text = new StringBuilder();
                i += 2;
                while (i < lines.size() && !lines.get(i).equals(DataBaseObject.TAG_END_OF_LINES))
                    text.append(text.isEmpty() ? "" : "\n").append(lines.get(i++));
                value = text.toString();
            } else if (value.startsWith(" "))
                value = value.substring(1);
            fields.put(name, "(empty)".equals(value) ? "" : value);
        }
        return fields;
    }
}
