// SPDX-License-Identifier: Apache-2.0
package ecmwf.fdb;

import ecmwf.fdb.internal.Location;
import ecmwf.fdb.internal.Wire;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public record Field(List<Key> parts, Location location, long timestamp) {
    public Field {
        parts = List.copyOf(parts);
        if (parts.size() != 3 || location == null)
            throw new IllegalArgumentException("Expected full field");
    }

    public Key key() {
        Map<String, String> combined = new LinkedHashMap<>();
        parts.forEach(part -> combined.putAll(part.values()));
        return new Key(combined);
    }

    public long length() {
        return location.length();
    }

    public static Field read(Wire.Reader in) throws IOException {
        if (in.count() != 3)
            throw Wire.protocol("Invalid ListElement key count");
        List<Key> parts = List.of(in.key(), in.key(), in.key());
        if (parts.get(2).values().isEmpty())
            throw Wire.protocol("Expected datum-level list result");
        Location location = Location.read(in);
        long timestamp = in.nativeLong();
        return new Field(parts, location, timestamp);
    }
}
