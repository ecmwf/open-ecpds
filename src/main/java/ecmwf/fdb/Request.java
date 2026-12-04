// SPDX-License-Identifier: Apache-2.0
package ecmwf.fdb;

import ecmwf.fdb.internal.RequestExpansion;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Raw structured selection; textual MARS expansion is deliberately not implied. */
public record Request(Map<String, List<String>> values) {
    public Request {
        Objects.requireNonNull(values);
        Map<String, List<String>> copy = new LinkedHashMap<>();
        values.forEach((name, choices) -> {
            if (choices == null || choices.isEmpty() || choices.size() > 10_000) {
                throw new IllegalArgumentException("An FDB selection needs bounded, nonempty choices");
            }
            choices.forEach(value -> new Key(Map.of(name, value)));
            copy.put(name, List.copyOf(choices));
        });
        if (copy.size() > 256) {
            throw new IllegalArgumentException("Too many request keywords");
        }
        values = Collections.unmodifiableMap(copy);
    }

    public static Request all() {
        return new Request(Map.of());
    }

    /** Expands the characterized selection-text subset; raw structured requests are unchanged. */
    public static Request parse(String text) {
        try {
            return RequestExpansion.parse(text);
        } catch (java.time.DateTimeException | ArithmeticException ex) {
            throw new IllegalArgumentException("Invalid or excessive FDB request expansion");
        }
    }

    public static Request exact(Key key) {
        Map<String, List<String>> values = new LinkedHashMap<>();
        key.values().forEach((name, value) -> values.put(name, List.of(value)));
        return new Request(values);
    }
}
