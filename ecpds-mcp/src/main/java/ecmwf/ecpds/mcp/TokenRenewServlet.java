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
 * {@code POST /api/operations/v1/token/renew}: a paired mobile application exchanges its token, in the last part of
 * its life, for a new one. The token to renew is the bearer; the Master decides (only tokens made by pairing, only
 * near their end, and only within the maximum age of the pairing). The answer holds the new token once and is never
 * cached; a {@code 403} means that the user has to pair again.
 */
final class TokenRenewServlet extends HttpServlet {
    static final String PATH = "/api/operations/v1/token/renew";
    private static final int PER_MINUTE = 30;
    private static final int MAX_TRACKED = 10_000;

    private final OperationalApi operations;
    private final String resource;
    private final ObjectMapper json = new ObjectMapper();
    private final ConcurrentHashMap<String, long[]> counters = new ConcurrentHashMap<>();

    TokenRenewServlet(OperationalApi operations, String resource) {
        this.operations = operations;
        this.resource = resource;
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setContentType("application/json");
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Pragma", "no-cache");
        response.setHeader("X-Content-Type-Options", "nosniff");
        try {
            if (request.getPathInfo() != null || !request.getParameterMap().isEmpty()
                    || request.getContentLengthLong() > 0 || request.getHeader("Transfer-Encoding") != null)
                throw new ApiException(Error.INVALID_ARGUMENT);
            if (!allowed(request.getRemoteAddr())) {
                response.setHeader("Retry-After", "10");
                throw new ApiException(Error.RATE_LIMITED);
            }
            var headers = java.util.Collections.list(request.getHeaders("Authorization"));
            if (headers.size() != 1 || !headers.getFirst().regionMatches(true, 0, "Bearer ", 0, 7)) {
                response.setHeader("WWW-Authenticate", "Bearer");
                throw new ApiException(Error.FORBIDDEN);
            }
            var issued = operations.renewPersonalToken(headers.getFirst().substring(7).strip(), resource);
            var result = new LinkedHashMap<String, Object>();
            result.put("tokenId", issued.token().id());
            result.put("token", issued.secret());
            result.put("expiresAt", issued.token().expiresAt().toString());
            result.put("name", issued.token().name());
            write(response, 200, result);
        } catch (ApiException e) {
            write(response, switch (e.error()) {
            case INVALID_ARGUMENT -> 400;
            case FORBIDDEN -> 403;
            case NOT_FOUND -> 404;
            case RATE_LIMITED -> 429;
            case TIMEOUT -> 504;
            case UNAVAILABLE -> 503;
            }, Map.of("error", Map.of("code", e.error().name())));
        }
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
