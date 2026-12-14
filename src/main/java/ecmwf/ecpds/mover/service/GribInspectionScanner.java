// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

import ecmwf.common.grib.GribIndexWriter;
import ecmwf.common.grib.GribException;

final class GribInspectionScanner implements InspectionScanner {
    @Override
    public void scan(final InputStream input, final Consumer consumer) throws IOException {
        GribIndexWriter.inspect(input, item -> {
            final Map<String, Object> message = new LinkedHashMap<>();
            message.put("offset", item.offset());
            message.put("length", item.length());
            message.put("edition", item.edition());
            message.put("raw", item.raw());
            message.put("diagnosticKind", item.diagnosticKind());
            message.put("diagnostic", item.diagnostic());
            final var fields = new ArrayList<Map<String, Object>>(item.fields().size());
            final var identities = new ArrayList<Observation>(item.fields().size());
            for (final var field : item.fields()) {
                final Map<String, Object> values = new LinkedHashMap<>();
                values.put("index", field.fieldIndex());
                values.put("raw", field.raw());
                values.put("metadata", field.metadata());
                values.put("diagnosticKind", field.diagnosticKind());
                values.put("diagnostic", field.diagnostic());
                if (field.decoded() != null) {
                    values.put("decoded", field.decoded());
                }
                fields.add(values);
                final Map<String, String> identity = new LinkedHashMap<>();
                identity.put("edition", Integer.toString(item.edition()));
                final var fieldNumber = identities.size() + 1;
                final var diagnosticKind = field.diagnosticKind() == null ? null : field.diagnosticKind().name();
                if (field.metadata() != null) {
                    identity.putAll(field.metadata());
                    identities.add(
                            new Observation(identity, "supported", fieldNumber, diagnosticKind, field.diagnostic()));
                } else {
                    field.raw().forEach((key, value) -> {
                        if (!key.startsWith("_")) {
                            identity.put(key, value);
                        }
                    });
                    identities.add(new Observation(identity,
                            field.diagnosticKind() == GribException.Kind.UNSUPPORTED ? "unsupported" : "unknown",
                            fieldNumber, diagnosticKind, field.diagnostic()));
                }
            }
            message.put("fields", fields);
            consumer.accept(message, identities);
        });
    }
}
