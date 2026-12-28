/*
 * Licensed under the Apache License, Version 2.0.
 * ECMWF does not waive its privileges or immunities.
 */
package ecmwf.ecpds.mcp;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.fasterxml.jackson.databind.ObjectMapper;
import ecmwf.common.version.Version;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * {@code GET /api/operations/v1/server}: the public handshake of the operational API. It tells a client which API
 * versions this server speaks and the oldest mobile app it accepts. It needs no token and reveals nothing about the
 * destinations, the users or the deployment; it is limited per remote address.
 */
final class ServerInfoServlet extends HttpServlet {
    private static final int PER_MINUTE = 120;
    private static final int MAX_TRACKED = 10_000;

    private final String minimumIos, minimumAndroid;
    private final ObjectMapper json = new ObjectMapper();
    private final ConcurrentHashMap<String, long[]> counters = new ConcurrentHashMap<>();

    private final java.util.function.BooleanSupplier pairing;
    private volatile long checked;
    private volatile boolean available;

    ServerInfoServlet(String minimumIos, String minimumAndroid) {
        this(minimumIos, minimumAndroid, () -> false);
    }

    ServerInfoServlet(String minimumIos, String minimumAndroid, java.util.function.BooleanSupplier pairing) {
        this.pairing = pairing;
        this.minimumIos = minimumIos;
        this.minimumAndroid = minimumAndroid;
    }

    /** The response, shared with the tests. */
    static Map<String, Object> body(String version, String minimumIos, String minimumAndroid) {
        return body(version, minimumIos, minimumAndroid, false);
    }

    /** The response, with whether applications may pair with this server. */
    static Map<String, Object> body(String version, String minimumIos, String minimumAndroid, boolean pairing) {
        var body = new LinkedHashMap<String, Object>();
        body.put("product", "OpenECPDS");
        body.put("version", version);
        body.put("api", Map.of("versions", java.util.List.of("v1"), "current", "v1"));
        body.put("pairing", Map.of("available", pairing, "methods", pairing ? java.util.List.of("deviceCode")
                : java.util.List.of()));
        body.put("minimumApp", Map.of("ios", minimumIos, "android", minimumAndroid));
        return body;
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setContentType("application/json");
        response.setHeader("X-Content-Type-Options", "nosniff");
        if (request.getPathInfo() != null || !request.getParameterMap().isEmpty() || request.getContentLengthLong() > 0
                || request.getHeader("Transfer-Encoding") != null) {
            write(response, 400, Map.of("error", Map.of("code", "INVALID_ARGUMENT")));
            return;
        }
        if (!allowed(request.getRemoteAddr())) {
            response.setHeader("Retry-After", "30");
            write(response, 429, Map.of("error", Map.of("code", "RATE_LIMITED")));
            return;
        }
        response.setHeader("Cache-Control", "public, max-age=60");
        write(response, 200, body(Version.getVersion(), minimumIos, minimumAndroid, pairingAvailable()));
    }

    /** Whether pairing is on, asked of the Master at most every 30 seconds. */
    private boolean pairingAvailable() {
        var now = System.currentTimeMillis();
        if (now - checked > 30_000) {
            try {
                available = pairing.getAsBoolean();
            } catch (RuntimeException e) {
                available = false;
            }
            checked = now;
        }
        return available;
    }

    /** A fixed one-minute window per remote address; the table is bounded. */
    private boolean allowed(String address) {
        var minute = System.currentTimeMillis() / 60_000;
        if (counters.size() >= MAX_TRACKED)
            counters.clear();
        var counter = counters.computeIfAbsent(String.valueOf(address), key -> new long[] { minute, 0 });
        synchronized (counter) {
            if (counter[0] != minute) {
                counter[0] = minute;
                counter[1] = 0;
            }
            return ++counter[1] <= PER_MINUTE;
        }
    }

    private void write(HttpServletResponse response, int status, Map<String, Object> body) throws IOException {
        response.setStatus(status);
        json.writeValue(response.getOutputStream(), body);
    }
}
