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
import ecmwf.ecpds.api.OperationalApi;
import ecmwf.ecpds.api.OperationalApi.ApiException;
import ecmwf.ecpds.api.OperationalApi.Error;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * The application side of the pairing of a mobile application with a web user: {@code POST …/pairing/requests} starts
 * it, {@code POST …/pairing/requests/{id}/redeem} collects the result and {@code DELETE …/pairing/requests/{id}}
 * gives up. There is no bearer token (the application has none yet): the device secret authorises the last two, and
 * every answer is bounded in size, limited per remote address and never cached. The token is returned sealed to the
 * public key of the application.
 */
final class PairingServlet extends HttpServlet {
    static final String PATH = "/api/operations/v1/pairing/requests";
    private static final int PER_MINUTE = 60;
    private static final int MAX_TRACKED = 10_000;
    private static final int MAX_BODY = 2048;

    private final OperationalApi operations;
    private final String resource;
    private final ObjectMapper json = new ObjectMapper();
    private final ConcurrentHashMap<String, long[]> counters = new ConcurrentHashMap<>();

    PairingServlet(OperationalApi operations, String resource) {
        this.operations = operations;
        this.resource = resource;
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws IOException {
        handle(request, response, "POST");
    }

    @Override
    protected void doDelete(HttpServletRequest request, HttpServletResponse response) throws IOException {
        handle(request, response, "DELETE");
    }

    private void handle(HttpServletRequest request, HttpServletResponse response, String method) throws IOException {
        response.setContentType("application/json");
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Pragma", "no-cache");
        response.setHeader("X-Content-Type-Options", "nosniff");
        try {
            var path = request.getPathInfo();
            if (!request.getParameterMap().isEmpty() || request.getHeader("Transfer-Encoding") != null
                    || request.getContentLengthLong() > MAX_BODY)
                throw new ApiException(Error.INVALID_ARGUMENT);
            if (!allowed(request.getRemoteAddr())) {
                response.setHeader("Retry-After", "10");
                throw new ApiException(Error.RATE_LIMITED);
            }
            var body = body(request);
            if (method.equals("POST") && (path == null || path.isEmpty() || path.equals("/"))) {
                var started = operations.pairingStart(request.getRemoteAddr(), resource, text(body, "deviceName"),
                        text(body, "platform"), text(body, "appVersion"), text(body, "secretHash"),
                        text(body, "publicKey"));
                var result = new LinkedHashMap<String, Object>();
                result.put("requestId", started.requestId());
                result.put("userCode", started.userCode());
                result.put("expiresIn", started.expiresIn());
                result.put("interval", started.interval());
                write(response, 201, result);
                return;
            }
            var id = path == null ? "" : path.startsWith("/") ? path.substring(1) : path;
            if (method.equals("POST") && id.endsWith("/redeem")) {
                var outcome = operations.pairingRedeem(id.substring(0, id.length() - "/redeem".length()),
                        text(body, "secret"));
                var result = new LinkedHashMap<String, Object>();
                result.put("state", outcome.state());
                switch (outcome.state()) {
                case "pending" -> write(response, 202, result);
                case "denied" -> write(response, 410, result);
                default -> {
                    result.put("sealed", outcome.sealed());
                    result.put("tokenId", outcome.tokenId());
                    result.put("expiresAt", outcome.expiresAt());
                    result.put("name", outcome.name());
                    write(response, 200, result);
                }
                }
                return;
            }
            // Cancel: DELETE with a body, or POST …/cancel for clients and proxies that drop the body of a DELETE.
            var cancel = method.equals("POST") && id.endsWith("/cancel") ? id.substring(0, id.length() - "/cancel".length())
                    : method.equals("DELETE") ? id : null;
            if (cancel != null && !cancel.isEmpty() && cancel.indexOf('/') < 0) {
                operations.pairingCancel(cancel, text(body, "secret"));
                response.setStatus(204);
                return;
            }
            throw new ApiException(Error.NOT_FOUND);
        } catch (ApiException e) {
            write(response, status(e.error()), Map.of("error", Map.of("code", e.error().name())));
        } catch (RuntimeException e) {
            write(response, 400, Map.of("error", Map.of("code", Error.INVALID_ARGUMENT.name())));
        }
    }

    private static int status(Error error) {
        return switch (error) {
        case INVALID_ARGUMENT -> 400;
        case FORBIDDEN -> 403;
        case NOT_FOUND -> 404;
        case RATE_LIMITED -> 429;
        case TIMEOUT -> 504;
        case UNAVAILABLE -> 503;
        };
    }

    private Map<String, Object> body(HttpServletRequest request) throws IOException {
        if (request.getContentLengthLong() == 0)
            return Map.of();
        var type = request.getContentType();
        if (type == null || !type.toLowerCase(java.util.Locale.ROOT).startsWith("application/json"))
            throw new ApiException(Error.INVALID_ARGUMENT);
        var bytes = request.getInputStream().readNBytes(MAX_BODY + 1);
        if (bytes.length > MAX_BODY)
            throw new ApiException(Error.INVALID_ARGUMENT);
        if (bytes.length == 0)
            return Map.of();
        try {
            return json.readValue(bytes, new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {
            });
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            // Not JSON, or not an object: a bad request, never a server error.
            throw new ApiException(Error.INVALID_ARGUMENT);
        }
    }

    private static String text(Map<String, Object> body, String key) {
        return body.get(key) instanceof String value ? value : null;
    }

    private boolean allowed(String address) {
        var minute = System.currentTimeMillis() / 60_000;
        if (counters.size() >= MAX_TRACKED) {
            counters.values().removeIf(c -> c[0] != minute);
            if (counters.size() >= MAX_TRACKED)
                return false;
        }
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
