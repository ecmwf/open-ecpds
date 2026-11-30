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

import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_PARSER;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_PARSER_OPTIONS;

import java.time.Instant;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import ecmwf.common.ectrans.ECtransSetup;
import ecmwf.common.parser.core.ParserConfig;
import ecmwf.common.parser.core.RemoteListingEngine;

public final class HostContentPreview {
    public static final int MAX_CONTENT = 1048576;
    private static final int MAX_ROWS = 2000;
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private HostContentPreview() {
    }

    public static void parse(final ObjectNode result, final JsonNode input, final String hostData) throws Exception {
        if (input == null || !input.isObject() || !input.path("content").isTextual()
                || (input.has("properties") && !input.path("properties").isTextual()))
            throw new IllegalArgumentException("Expected JSON content and optional Properties text");
        final var content = input.path("content").asText();
        final var properties = input.has("properties") ? input.path("properties").asText() : null;
        if (content.length() > MAX_CONTENT)
            throw new IllegalArgumentException("Preview content is missing or exceeds 1 MB");
        if (properties != null && properties.length() > 131072)
            throw new IllegalArgumentException("Properties exceed 128 KB");
        final var setup = new ECtransSetup("http", properties != null ? properties : hostData);
        result.put("parser", setup.getString(HOST_HTTP_PARSER));
        final var config = ParserConfig.forHttpListing(setup.getString(HOST_HTTP_PARSER),
                setup.getString(HOST_HTTP_PARSER_OPTIONS));
        result.put("parser", config.getType());
        result.set("options", MAPPER.valueToTree(config.getProperties()));
        final var entries = new RemoteListingEngine().process(config, content);
        result.put("total", entries.length);
        result.put("limited", entries.length > MAX_ROWS);
        int missingNames = 0, missingUrls = 0, nonHttpUrls = 0, missingSizes = 0, missingTimes = 0;
        for (final var entry : entries) {
            if (entry.name == null || entry.name.isBlank())
                missingNames++;
            if (entry.link == null || entry.link.isBlank())
                missingUrls++;
            else if (!entry.link.startsWith("http://") && !entry.link.startsWith("https://")
                    && entry.link.contains("://"))
                nonHttpUrls++;
            if (entry.size < 0)
                missingSizes++;
            if (entry.time < 0)
                missingTimes++;
        }
        final var checks = result.putObject("checks");
        checks.put("missingNames", missingNames);
        checks.put("missingUrls", missingUrls);
        checks.put("nonHttpUrls", nonHttpUrls);
        checks.put("missingSizes", missingSizes);
        checks.put("missingTimes", missingTimes);
        final var rows = result.putArray("entries");
        for (int i = 0; i < Math.min(entries.length, MAX_ROWS); i++) {
            final var entry = entries[i];
            final var row = rows.addObject();
            row.put("record", i + 1);
            row.put("name", entry.name);
            row.put("url", entry.link);
            row.put("size", entry.size >= 0 ? Long.toString(entry.size) : null);
            row.put("timestamp", entry.time >= 0 ? Instant.ofEpochMilli(entry.time).toString() : null);
            row.put("raw", entry.line);
            final var warnings = row.putArray("warnings");
            if (entry.name == null || entry.name.isBlank())
                warnings.add("Name missing");
            if (entry.link == null || entry.link.isBlank())
                warnings.add("Missing URL: acquisition ignores this record");
            else if (!entry.link.startsWith("http://") && !entry.link.startsWith("https://")
                    && entry.link.contains("://"))
                warnings.add("URL is not HTTP/HTTPS");
            if (entry.size < 0)
                warnings.add("Size missing or invalid");
            if (entry.time < 0)
                warnings.add("Timestamp missing or invalid");
            row.put("metadataComplete", entry.size >= 0 && entry.time >= 0);
        }
    }
}
