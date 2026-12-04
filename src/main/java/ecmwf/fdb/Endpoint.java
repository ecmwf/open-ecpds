// SPDX-License-Identifier: Apache-2.0
package ecmwf.fdb;

import java.util.Objects;

public record Endpoint(String host, int port) {
    public Endpoint {
        Objects.requireNonNull(host);
        if (host.isBlank() || host.length() > 253 || host.indexOf('\0') >= 0 || port < 1 || port > 65535) {
            throw new IllegalArgumentException("Invalid FDB endpoint");
        }
    }

    public static Endpoint parse(String text) {
        int colon = text.lastIndexOf(':');
        if (colon < 1) {
            throw new IllegalArgumentException("FDB endpoint must include a port");
        }
        String host = text.substring(0, colon);
        if (host.startsWith("[") && host.endsWith("]")) {
            host = host.substring(1, host.length() - 1);
        }
        return new Endpoint(host, Integer.parseInt(text.substring(colon + 1)));
    }

    @Override
    public String toString() {
        return (host.contains(":") ? "[" + host + "]" : host) + ":" + port;
    }
}
