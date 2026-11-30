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
import ecmwf.common.ectrans.ECtransSetup;
import ecmwf.common.text.Format;
import ecmwf.ecpds.master.plugin.http.model.transfer.Destination;

public final class DestinationEditorData {
    private static final Logger LOG = LogManager.getLogger(DestinationEditorData.class);

    private DestinationEditorData() {
    }

    public static String properties(final String data) {
        if (data == null)
            return "";
        final var normalized = Format.windowsToUnix(data);
        final var position = normalized.indexOf(ECtransSetup.SEPARATOR);
        return (position >= 0 ? normalized.substring(0, position) : normalized).trim();
    }

    public static String script(final String data) {
        if (data == null)
            return "";
        final var normalized = Format.windowsToUnix(data);
        final var position = normalized.indexOf(ECtransSetup.SEPARATOR);
        return position >= 0 ? normalized.substring(position + ECtransSetup.SEPARATOR.length()).trim() : "";
    }

    public static String combine(final String properties, final String script) {
        return Format.windowsToUnix(properties + "\n" + ECtransSetup.SEPARATOR + script);
    }

    public static String stripOrphanedAliasLines(final String props, final Destination destination) {
        java.util.Set<String> validAliasNames;
        try {
            validAliasNames = destination.getAliases().stream().map(Destination::getName)
                    .collect(java.util.stream.Collectors.toSet());
        } catch (final Exception e) {
            LOG.warn("Could not load aliases for destination {}", destination.getId(), e);
            return props;
        }
        final var result = new StringBuilder();
        final var lines = props.split("\n", -1);
        var skip = false;
        var openQuotes = false;
        for (final var line : lines) {
            if (!openQuotes) {
                final var stripped = line.stripLeading();
                if (stripped.matches("alias\\.[^\\s=]+=.*")) {
                    final var dotIdx = stripped.indexOf('.');
                    final var eqIdx = stripped.indexOf('=');
                    final var destName = stripped.substring(dotIdx + 1, eqIdx).strip();
                    skip = !validAliasNames.contains(destName);
                } else {
                    skip = false;
                }
            }
            if (!skip) {
                if (result.length() > 0)
                    result.append('\n');
                result.append(line);
            }
            var quoteCount = 0;
            for (var i = 0; i < line.length(); i++) {
                if (line.charAt(i) == '"')
                    quoteCount++;
            }
            if (quoteCount % 2 != 0)
                openQuotes = !openQuotes;
        }
        return result.toString();
    }
}
