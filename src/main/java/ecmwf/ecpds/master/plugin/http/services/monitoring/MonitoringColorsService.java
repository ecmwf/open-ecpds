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

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

import ecmwf.ecpds.master.DataBaseInterface;
import ecmwf.ecpds.master.plugin.http.controller.monitoring.MonitoringStatusColors;

/**
 * Loads and updates the Monitor's status color settings independently of the web framework.
 */
public final class MonitoringColorsService {

    private MonitoringColorsService() {
    }

    public record Result(Map<String, String> colors, String error, String success) {
    }

    public static Result process(final DataBaseInterface db, final boolean post,
            final Function<String, String> parameter) {
        String error = null;
        String success = null;
        if (post) {
            try {
                final var reset = "on".equals(parameter.apply("resetDefaults"));
                saveColors(db, parameter, reset);
                success = reset ? "Monitoring status colors restored to their built-in defaults."
                        : "Monitoring status colors saved successfully.";
            } catch (final Exception e) {
                error = "Failed to store the colors: " + e.getMessage();
            } finally {
                MonitoringStatusColors.invalidateCache();
            }
        }

        Map<String, String> colors;
        try {
            colors = MonitoringStatusColors.colors(db.getMonitorConfigGroup(MonitoringStatusColors.CONFIG_GROUP));
        } catch (final Exception e) {
            error = "Unable to load the current colors: " + e.getMessage();
            colors = MonitoringStatusColors.colors(Map.of());
        }
        return new Result(colors, error, success);
    }

    private static void saveColors(final DataBaseInterface db, final Function<String, String> parameter,
            final boolean reset) throws Exception {
        final var settings = MonitoringStatusColors.settings();
        final Map<String, String> submitted = new LinkedHashMap<>();
        if (!reset) {
            for (final var setting : settings) {
                submitted.put(setting.getKey(),
                        MonitoringStatusColors.normalizeColor(parameter.apply(setting.getKey())));
            }
        }
        for (final var setting : settings) {
            if (reset || setting.getDefaultColor().equalsIgnoreCase(submitted.get(setting.getKey()))) {
                db.deleteMonitorConfigValue(MonitoringStatusColors.CONFIG_GROUP, setting.getKey());
            } else {
                db.setMonitorConfigValue(MonitoringStatusColors.CONFIG_GROUP, setting.getKey(),
                        submitted.get(setting.getKey()));
            }
        }
    }
}
