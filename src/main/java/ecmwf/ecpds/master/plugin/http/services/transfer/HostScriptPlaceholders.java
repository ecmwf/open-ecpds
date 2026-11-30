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

import java.io.File;
import java.util.Map;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import ecmwf.common.text.Format;
import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.home.transfer.DataTransferHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.DataTransfer;
import ecmwf.ecpds.master.transfer.DirectoryTestVariables;
import ecmwf.ecpds.master.transfer.StatusFactory;

public final class HostScriptPlaceholders {
    private static final Logger _log = LogManager.getLogger(HostScriptPlaceholders.class);
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private HostScriptPlaceholders() {
    }

    /**
     * Resolves all transfer-specific placeholders by loading the DataTransfer with the given ID and substituting
     * $dataFile[...], $dataTransfer[...], $destination[...], $country[...], $transferGroup[...], $transferServer[...],
     * $moverName, and $metadata[...] for a Directory script preview.
     */
    public static String resolveTransferPlaceholders(final String script, final String transferId) {
        try {
            final DataTransfer transfer = DataTransferHome.findByPrimaryKey(transferId);
            final var target = new File(nullSafe(transfer.getTarget()));
            final var status = StatusFactory.getDataTransferStatusName(false, transfer.getStatusCode());
            final var sb = new StringBuilder(script);

            // $moverName — use transfer server name as proxy (actual mover is allocated at runtime)
            try {
                final var server = transfer.getTransferServer();
                Format.replaceAll(sb, "$moverName", server.getName());
                Format.replaceAll(sb, "$transferServer[name]", server.getName());
                Format.replaceAll(sb, "$transferServer[host]", server.getHost());
                Format.replaceAll(sb, "$transferServer[port]", server.getPort());
                try {
                    final var group = server.getTransferGroup();
                    Format.replaceAll(sb, "$transferGroup[name]", group.getName());
                    Format.replaceAll(sb, "$transferGroup[comment]", group.getComment());
                } catch (final Exception ignored) {
                }
            } catch (final Exception ignored) {
                Format.replaceAll(sb, "$moverName", "");
            }

            try {
                final var dest = transfer.getDestination();
                Format.replaceAll(sb, "$destination[name]", dest.getName());
                Format.replaceAll(sb, "$destination[comment]", dest.getComment());
                Format.replaceAll(sb, "$destination[userMail]", dest.getUserMail());
                try {
                    final var country = dest.getCountry();
                    Format.replaceAll(sb, "$country[name]", country.getName());
                    Format.replaceAll(sb, "$country[iso]", country.getIso());
                } catch (final Exception ignored) {
                }
            } catch (final Exception ignored) {
            }

            try {
                final var file = transfer.getDataFile();
                Format.replaceAll(sb, "$dataFile[timeStep]", file.getTimeStep());
                Format.replaceAll(sb, "$dataFile[arrivedTime]", toString(file.getArrivedTime()));
                Format.replaceAll(sb, "$dataFile[id]", Long.toString(transfer.getDataFileId()));
                Format.replaceAll(sb, "$dataFile[original]", file.getOriginal());
                Format.replaceAll(sb, "$dataFile[source]", file.getSource());
                Format.replaceAll(sb, "$dataFile[formatSize]", Format.formatSize(file.getSize()));
                Format.replaceAll(sb, "$dataFile[size]", file.getSize());
                Format.replaceAll(sb, "$dataFile[timeBase]", toString(file.getProductTime()));
                Format.replaceAll(sb, "$dataFile[timeFile]", toString(file.getProductGenerationTime()));
                Format.replaceAll(sb, "$dataFile[metaTime]", file.getMetaTime());
                Format.replaceAll(sb, "$dataFile[metaStream]", file.getMetaStream());
                Format.replaceAll(sb, "$dataFile[checksum]", nullSafe(file.getChecksum()));
            } catch (final Exception ignored) {
            }

            Format.replaceAll(sb, "$dataTransfer[target]", nullSafe(transfer.getTarget()));
            Format.replaceAll(sb, "$dataTransfer[id]", transferId);
            Format.replaceAll(sb, "$dataTransfer[comment]", nullSafe(transfer.getComment()));
            Format.replaceAll(sb, "$dataTransfer[identity]", nullSafe(transfer.getIdentity()));
            Format.replaceAll(sb, "$dataTransfer[priority]", transfer.getPriority());
            Format.replaceAll(sb, "$dataTransfer[scheduled]", toString(transfer.getScheduledTime()));
            Format.replaceAll(sb, "$dataTransfer[statusCode]", nullSafe(status));
            Format.replaceAll(sb, "$dataTransfer[name]", target.getName());
            Format.replaceAll(sb, "$dataTransfer[path]", nullSafe(target.getPath()));
            Format.replaceAll(sb, "$dataTransfer[parent]", nullSafe(target.getParent()));
            Format.replaceAll(sb, "$dataTransfer[asap]", transfer.getAsap());
            if (sb.indexOf("$metadata[") != -1) {
                DirectoryTestVariables.resolveMetadata(sb,
                        MasterManager.getDB().getMetaDataByDataFileId(transfer.getDataFileId()));
            }
            return sb.toString();
        } catch (final Exception e) {
            _log.warn("Could not resolve transfer placeholders for transferId={}: {}", transferId, e.getMessage());
            return script;
        }
    }

    /**
     * Resolves manually supplied placeholder values from a JSON map. Expects JSON like: {"$dataFile[original]":
     * "myfile.grib", "$dataTransfer[target]": "out.grib"}
     */
    public static String resolveManualValues(final String script, final String valuesJson) {
        try {
            final Map<String, String> values = MAPPER.readValue(valuesJson, new TypeReference<Map<String, String>>() {
            });
            final var sb = new StringBuilder(script);
            for (final var entry : values.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    Format.replaceAll(sb, entry.getKey(), entry.getValue());
                }
            }
            return sb.toString();
        } catch (final Exception e) {
            _log.warn("Could not apply manual placeholder values: {}", e.getMessage());
            return script;
        }
    }

    private static String nullSafe(final Object v) {
        return v != null ? v.toString() : "";
    }

    private static String toString(final java.util.Date d) {
        return DirectoryTestVariables.timestamp(d);
    }

}
