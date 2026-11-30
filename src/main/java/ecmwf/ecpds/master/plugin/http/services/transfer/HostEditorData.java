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

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import ecmwf.common.database.DataBaseObject;
import ecmwf.common.ectrans.ECtransSetup;
import ecmwf.common.text.Format;

public final class HostEditorData {
    private static final Logger log = LogManager.getLogger(HostEditorData.class);

    private HostEditorData() {
    }

    public static String properties(final String data) {
        final var raw = rawProperties(data);
        try {
            return DataBaseObject.removeHiddenOptions(raw);
        } catch (final Exception e) {
            log.warn("Could not strip hidden options from host properties", e);
            return raw;
        }
    }

    public static String script(final String data) {
        if (data == null)
            return "";
        final var normalized = Format.windowsToUnix(data);
        final var pos = normalized.indexOf(ECtransSetup.SEPARATOR);
        return pos < 0 ? "" : normalized.substring(pos + ECtransSetup.SEPARATOR.length()).trim();
    }

    public static String combine(final String properties, final String script, final String existingData) {
        final var raw = rawProperties(existingData);
        var hidden = "";
        try {
            final var stripped = DataBaseObject.removeHiddenOptions(raw);
            final var result = new StringBuilder();
            for (final var line : raw.split("\n"))
                if (!stripped.contains(line) && !line.isBlank())
                    result.append(line).append("\n");
            hidden = result.toString();
        } catch (final Exception e) {
            log.warn("Could not extract hidden options from host properties", e);
        }
        return Format.windowsToUnix(properties + "\n" + hidden + ECtransSetup.SEPARATOR + script);
    }

    private static String rawProperties(final String data) {
        if (data == null)
            return "";
        final var normalized = Format.windowsToUnix(data);
        final var pos = normalized.indexOf(ECtransSetup.SEPARATOR);
        return (pos < 0 ? normalized : normalized.substring(0, pos)).trim();
    }
}
