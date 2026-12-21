/*
 * Licensed under the Apache License, Version 2.0.
 * ECMWF does not waive its privileges or immunities.
 */
package ecmwf.ecpds.mcp;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.databind.ObjectMapper;
import ecmwf.ecpds.api.OperationalApi;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

final class OperationsServlet extends HttpServlet {
    private final Tools tools;
    private final ObjectMapper json = new ObjectMapper();

    OperationsServlet(Tools tools) {
        this.tools = tools;
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setContentType("application/json");
        String path = request.getPathInfo();
        if (path == null || path.equals("/")) {
            list(request, response);
            return;
        }
        if (!path.matches("/[A-Za-z0-9_][A-Za-z0-9._-]{0,127}(/failures)?")
                || request.getContentLengthLong() > 0 || request.getHeader("Transfer-Encoding") != null) {
            write(response, 400, Map.of("error", Map.of("code", "INVALID_ARGUMENT")));
            return;
        }
        boolean failures = path.endsWith("/failures");
        String destination = path.substring(1, failures ? path.length() - "/failures".length() : path.length());
        var args = new HashMap<String, Object>();
        args.put("destination", destination);
        Set<String> allowed = failures ? Set.of("from", "until", "limit", "cursor") : Set.of();
        for (var entry : request.getParameterMap().entrySet()) {
            if (!allowed.contains(entry.getKey()) || entry.getValue().length != 1) {
                write(response, 400, Map.of("error", Map.of("code", "INVALID_ARGUMENT")));
                return;
            }
            args.put(entry.getKey(), entry.getValue()[0]);
        }
        if (failures) {
            try {
                args.put("limit", Integer.parseInt((String) args.get("limit")));
            } catch (RuntimeException invalid) {
                write(response, 400, Map.of("error", Map.of("code", "INVALID_ARGUMENT")));
                return;
            }
        }
        var access = (Tools.Access) request.getAttribute(Tools.ACCESS);
        if (access == null || !access.scopes()
                .contains(failures ? OperationalApi.FAILURE_SCOPE : OperationalApi.DESTINATION_SCOPE)) {
            write(response, 403, Map.of("error", Map.of("code", "FORBIDDEN")));
            return;
        }
        String token = access.bearer();
        var result = tools.execute(() -> failures ? tools.failureData(token, args) : tools.statusData(token, args));
        if (result.error() == null)
            write(response, 200, result.data());
        else {
            write(response, status(result.error()), Map.of("error", Map.of("code", result.error())));
        }
    }

    /** {@code GET /api/operations/v1/destinations}: the destinations the token's owner may read. */
    private void list(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (request.getContentLengthLong() > 0 || request.getHeader("Transfer-Encoding") != null) {
            write(response, 400, Map.of("error", Map.of("code", "INVALID_ARGUMENT")));
            return;
        }
        var args = new HashMap<String, Object>();
        for (var entry : request.getParameterMap().entrySet()) {
            if (!Set.of("contains", "limit", "cursor").contains(entry.getKey()) || entry.getValue().length != 1) {
                write(response, 400, Map.of("error", Map.of("code", "INVALID_ARGUMENT")));
                return;
            }
            args.put(entry.getKey(), entry.getValue()[0]);
        }
        if (args.containsKey("limit")) {
            try {
                args.put("limit", Integer.parseInt((String) args.get("limit")));
            } catch (RuntimeException invalid) {
                write(response, 400, Map.of("error", Map.of("code", "INVALID_ARGUMENT")));
                return;
            }
        }
        var access = (Tools.Access) request.getAttribute(Tools.ACCESS);
        if (access == null || !access.scopes().contains(OperationalApi.DESTINATION_SCOPE)) {
            write(response, 403, Map.of("error", Map.of("code", "FORBIDDEN")));
            return;
        }
        String token = access.bearer();
        var result = tools.execute(() -> tools.destinationsData(token, args));
        if (result.error() == null)
            write(response, 200, result.data());
        else
            write(response, status(result.error()), Map.of("error", Map.of("code", result.error())));
    }

    private static int status(String error) {
        return switch (error) {
        case "INVALID_ARGUMENT" -> 400;
        case "FORBIDDEN" -> 403;
        case "NOT_FOUND" -> 404;
        case "TIMEOUT" -> 504;
        default -> 503;
        };
    }

    private void write(HttpServletResponse response, int status, Map<String, Object> body) throws IOException {
        response.setStatus(status);
        json.writeValue(response.getOutputStream(), body);
    }
}
