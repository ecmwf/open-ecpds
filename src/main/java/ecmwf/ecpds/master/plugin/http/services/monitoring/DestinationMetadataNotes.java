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
package ecmwf.ecpds.master.plugin.http.services.monitoring;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jsoup.nodes.Entities;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import ecmwf.common.database.DestinationMetaField;
import ecmwf.common.database.DestinationMetaValue;
import ecmwf.common.text.MarkdownUtil;

public final class DestinationMetadataNotes {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private DestinationMetadataNotes() {
    }

    public static String render(final Collection<DestinationMetaField> fields,
            final Collection<DestinationMetaValue> values) {
        final Map<Integer, DestinationMetaField> fieldsById = new HashMap<>();
        for (final var field : fields)
            fieldsById.put(field.getId(), field);
        final Map<Integer, List<String>> valuesByField = new LinkedHashMap<>();
        for (final var value : values) {
            if (!value.getIncludeInNotes())
                continue;
            final var field = fieldsById.get(value.getFieldId());
            if (field == null || "password".equals(field.getType()))
                continue;
            final var rawValue = field.getEditable() ? value.getValue() : field.getDefaultValue();
            if (rawValue == null || rawValue.isBlank())
                continue;
            valuesByField.computeIfAbsent(value.getFieldId(), _ -> new ArrayList<>())
                    .add(formatValue(field.getType(), rawValue));
        }
        final var orderedFieldIds = new ArrayList<>(valuesByField.keySet());
        orderedFieldIds
                .sort((a, b) -> Integer.compare(fieldsById.get(a).getPosition(), fieldsById.get(b).getPosition()));
        final var result = new StringBuilder();
        for (var i = 0; i < orderedFieldIds.size(); i++) {
            final var field = fieldsById.get(orderedFieldIds.get(i));
            final var separator = "markdown".equals(field.getType()) ? "<hr>" : ", ";
            final var content = String.join(separator, valuesByField.get(orderedFieldIds.get(i)));
            if (i > 0)
                result.append("<hr>");
            result.append("<p><strong>").append(Entities.escape(field.getLabel())).append("</strong></p>")
                    .append("<hr>").append("<table><tr><td>").append(content).append("</td></tr></table>");
        }
        return result.toString();
    }

    private static String formatValue(final String type, final String rawValue) {
        if ("markdown".equals(type))
            return MarkdownUtil.toSafeHtml(rawValue);
        var text = rawValue;
        if ("contact".equals(type) || "mail-group".equals(type) || "switchboard".equals(type)) {
            try {
                final var node = MAPPER.readTree(rawValue);
                final List<String> parts = new ArrayList<>();
                addIfPresent(parts, node, "name");
                addIfPresent(parts, node, "email");
                addIfPresent(parts, node, "phone");
                addIfPresent(parts, node, "fax");
                if (!parts.isEmpty())
                    text = String.join(", ", parts);
            } catch (final Exception e) {
                // Preserve malformed composite values as escaped text.
            }
        }
        return Entities.escape(text);
    }

    private static void addIfPresent(final List<String> parts, final JsonNode node, final String key) {
        final var value = node.path(key).asText(null);
        if (value != null && !value.isBlank())
            parts.add(value);
    }
}
