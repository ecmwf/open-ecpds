// SPDX-License-Identifier: Apache-2.0
package ecmwf.fdb;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/** Ordered metadata. Values are already-canonical FDB keys, not a MARS text request. */
public record Key(Map<String, String> values) {
    public Key {
        Objects.requireNonNull(values);
        if (values.size() > 256)
            throw new IllegalArgumentException("Too many metadata keywords");
        Map<String, String> copy = new LinkedHashMap<>();
        values.forEach((name, value) -> {
            Objects.requireNonNull(name);
            Objects.requireNonNull(value);
            if (!name.matches("[a-z][a-z0-9_]*") || name.length() > 128 || value.length() > 4096) {
                throw new IllegalArgumentException("Invalid FDB metadata key or value length");
            }
            if (value.indexOf('\0') >= 0) {
                throw new IllegalArgumentException("NUL in FDB metadata");
            }
            copy.put(name, value.toLowerCase(Locale.ROOT));
        });
        values = Collections.unmodifiableMap(copy);
    }

    public static Key empty() {
        return new Key(Map.of());
    }

    public Key with(String name, String value) {
        Map<String, String> copy = new LinkedHashMap<>(values);
        copy.put(name, value);
        return new Key(copy);
    }
}
