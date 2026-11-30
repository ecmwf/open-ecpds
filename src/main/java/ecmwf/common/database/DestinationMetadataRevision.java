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
package ecmwf.common.database;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.Comparator;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/** Opaque, session-keyed fingerprint of a destination's persisted metadata. */
public final class DestinationMetadataRevision {
    private DestinationMetadataRevision() {
    }

    public static String of(final String destination, final Collection<DestinationMetaValue> values, final String key) {
        try {
            final var bytes = new ByteArrayOutputStream();
            try (var data = new DataOutputStream(bytes)) {
                text(data, destination);
                for (final var value : values.stream().sorted(Comparator.comparingLong(DestinationMetaValue::getId))
                        .toList()) {
                    data.writeLong(value.getId());
                    data.writeInt(value.getFieldId());
                    data.writeInt(value.getPosition());
                    data.writeBoolean(value.getIncludeInNotes());
                    text(data, value.getValue());
                    text(data, value.getBy());
                }
            }
            final var mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(bytes.toByteArray()));
        } catch (final Exception failure) {
            throw new IllegalStateException("Unable to calculate metadata revision", failure);
        }
    }

    private static void text(final DataOutputStream data, final String value) throws java.io.IOException {
        if (value == null) {
            data.writeInt(-1);
        } else {
            final var bytes = value.getBytes(StandardCharsets.UTF_8);
            data.writeInt(bytes.length);
            data.write(bytes);
        }
    }
}
