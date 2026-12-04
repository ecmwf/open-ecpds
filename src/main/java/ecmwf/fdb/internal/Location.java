// SPDX-License-Identifier: Apache-2.0
package ecmwf.fdb.internal;

import ecmwf.fdb.Endpoint;
import ecmwf.fdb.FdbException;
import ecmwf.fdb.Key;

import java.io.IOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

public record Location(String type, String scheme, String user, String host, int port, String path, String fragment,
        Map<String, String> query, long offset, long length, Key remap) {
    public Location {
        query = Collections.unmodifiableMap(new LinkedHashMap<>(query));
    }

    public static Location read(Wire.Reader in) throws IOException {
        String type = in.object();
        if (!type.equals("RemoteFieldLocation") && !type.equals("TocFieldLocation")) {
            throw new FdbException(FdbException.Kind.UNSUPPORTED, "Unknown field-location type: " + type);
        }
        String scheme = in.string(), user = in.string(), host = in.string();
        int port = in.integer();
        String path = in.string(), fragment = in.string();
        Map<String, String> query = new LinkedHashMap<>();
        int count = in.count();
        for (int i = 0; i < count; i++) {
            if (query.put(in.string(), in.string()) != null)
                throw Wire.protocol("Duplicate URI query key");
        }
        long offset = in.signed64(), length = in.signed64();
        Key remap = in.key();
        in.endObject();
        if (offset < 0 || length <= 0 || offset > Long.MAX_VALUE - length) {
            throw Wire.protocol("Invalid field bounds");
        }
        if (!scheme.equals("fdb") && !scheme.equals("file")) {
            throw new FdbException(FdbException.Kind.UNSUPPORTED, "Unsupported remote storage scheme");
        }
        return new Location(type, scheme, user, host, port, path, fragment, query, offset, length, remap);
    }

    public void write(Wire.Writer out) throws IOException {
        out.object(type).string(scheme).string(user).string(host).integer(port).string(path).string(fragment)
                .size(query.size());
        for (var entry : new TreeMap<>(query).entrySet()) {
            out.string(entry.getKey()).string(entry.getValue());
        }
        out.signed64(offset).signed64(length).key(remap).endObject();
    }

    public Location remote(Endpoint canonical) {
        Map<String, String> params = new LinkedHashMap<>(query);
        params.put("internalScheme", scheme);
        if (!host.isEmpty())
            params.put("internalHost", new Endpoint(host, port).toString());
        return new Location("RemoteFieldLocation", "fdb", user, canonical.host(), canonical.port(), path, fragment,
                params, offset, length, remap);
    }

    public Location internal() throws IOException {
        if (!scheme.equals("fdb"))
            return this;
        Map<String, String> params = new LinkedHashMap<>(query);
        String originalScheme = params.remove("internalScheme");
        String originalHost = params.remove("internalHost");
        if (!"file".equals(originalScheme) || (originalHost != null && !originalHost.isEmpty())) {
            throw new FdbException(FdbException.Kind.UNSUPPORTED, "Only remote TOC/file locations are implemented");
        }
        return new Location("TocFieldLocation", originalScheme, user, "", -1, path, fragment, params, offset, length,
                remap);
    }
}
