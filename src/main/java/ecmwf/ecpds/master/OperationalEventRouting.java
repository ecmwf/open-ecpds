// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.master;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

import ecmwf.common.database.DataBaseException;
import ecmwf.common.database.ECpdsBase;

/** A single, validated snapshot of the per-category output permissions. */
public final class OperationalEventRouting {
    public static final String GROUP = "OperationalEventRouting";
    public static final String KEY = "routing";
    private static final ObjectMapper JSON = new ObjectMapper(
            JsonFactory.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build())
                    .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    public record Category(String code, String name, String description) {
    }

    public static final List<Category> CATEGORIES = List.of(
            new Category("PRS", "Product Status", "Product status updates and processing milestones."),
            new Category("RET", "Retrieval", "Successful file retrievals by the Retrieval Scheduler."),
            new Category("DUP", "Duplicate Acquisition",
                    "Discovered acquisition files ignored as duplicates; requires acquisition.recordDUP=yes on the Host."),
            new Category("UPH", "Upload History", "Completed outbound dissemination attempts."),
            new Category("INH", "Incoming History", "Incoming files and Data Portal uploads/downloads."),
            new Category("ERR", "Transfer Error", "Failed dissemination attempts."),
            new Category("CPY", "Copy / Replication", "Proxy, backup and replication outcomes between Data Movers."),
            new Category("DEA", "Denied Access", "Authentication and authorization failures."),
            new Category("NTF", "Notification Outcome", "MQTT publication outcomes, not subscriber delivery."));
    public static final List<String> CHANNELS = List.of("splunk", "openTelemetry");

    private OperationalEventRouting() {
    }

    interface Store {
        String load() throws DataBaseException;

        void save(String settings) throws DataBaseException;

        void reset() throws DataBaseException;
    }

    static Store database(ECpdsBase database) {
        return new Store() {
            public String load() throws DataBaseException {
                return database.getSysConfigValuesByGroup(GROUP).get(KEY);
            }

            public void save(String settings) throws DataBaseException {
                database.setSysConfigValue(GROUP, KEY, settings);
            }

            public void reset() throws DataBaseException {
                database.deleteSysConfigValue(GROUP, KEY);
            }
        };
    }

    public static Map<String, Boolean> defaults() {
        var settings = new LinkedHashMap<String, Boolean>();
        for (var category : CATEGORIES)
            for (var channel : CHANNELS)
                settings.put(category.code() + "." + channel, true);
        return Map.copyOf(settings);
    }

    public static Map<String, Boolean> parse(String value) {
        if (value == null || value.isEmpty())
            return defaults();
        if (value.length() > 4096)
            throw new IllegalArgumentException("Event routing configuration is too large");
        try {
            var node = JSON.readTree(value);
            var expected = defaults();
            if (node == null || !node.isObject()
                    || (node.size() != expected.size() && node.size() != expected.size() - CHANNELS.size()))
                throw new IllegalArgumentException("A complete event routing matrix is required");
            final var previousMatrix = node.size() == expected.size() - CHANNELS.size();
            if (previousMatrix && (node.has("DUP.splunk") || node.has("DUP.openTelemetry")))
                throw new IllegalArgumentException("A complete event routing matrix is required");
            var result = new LinkedHashMap<String, Boolean>();
            for (var key : expected.keySet()) {
                var flag = node.get(key);
                if (previousMatrix && key.startsWith("DUP.")) {
                    result.put(key, true);
                    continue;
                }
                if (flag == null || !flag.isBoolean())
                    throw new IllegalArgumentException("Invalid event routing switch: " + key);
                result.put(key, flag.booleanValue());
            }
            return Map.copyOf(result);
        } catch (java.io.IOException e) {
            throw new IllegalArgumentException("Invalid event routing configuration", e);
        }
    }

    public static String serialize(Map<String, Boolean> settings) {
        if (!settings.keySet().equals(defaults().keySet())
                || settings.values().stream().anyMatch(value -> value == null))
            throw new IllegalArgumentException("A complete event routing matrix is required");
        try {
            return JSON.writeValueAsString(new TreeMap<>(settings));
        } catch (java.io.IOException e) {
            throw new IllegalArgumentException("Invalid event routing configuration", e);
        }
    }

    public static boolean enabled(Map<String, Boolean> settings, String category, String channel) {
        return settings.getOrDefault(category + "." + channel, true);
    }
}
