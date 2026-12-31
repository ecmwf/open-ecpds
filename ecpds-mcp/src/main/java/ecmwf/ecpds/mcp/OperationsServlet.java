/*
 * Licensed under the Apache License, Version 2.0.
 * ECMWF does not waive its privileges or immunities.
 */
package ecmwf.ecpds.mcp;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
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

    private static final java.util.regex.Pattern ROUTE = java.util.regex.Pattern
            .compile("/([A-Za-z0-9_][A-Za-z0-9._-]{0,127})(?:/(failures|failure-analysis|delivery-trace|queue|hosts|properties|host-properties|metadata|traffic|changes|acquisition|transfers)(?:/([0-9]{1,18}))?)?");

    /** The query parameters of the list of destinations. */
    static final Set<String> DESTINATION_KEYS = Set.of("contains", "country", "active", "status", "badTransfers",
            "minQueued", "stuckMinutes", "sort", "limit", "cursor");

    /** The query parameters each route of a destination accepts. */
    static final Map<String, Set<String>> PARAMETERS = Map.ofEntries(
            Map.entry("", Set.of()),
            Map.entry("failures", Set.of("from", "until", "limit", "cursor")),
            Map.entry("failure-analysis", Set.of("from", "until", "host")),
            Map.entry("delivery-trace", Set.of("from", "until", "host", "transfer", "limit")),
            Map.entry("queue", Set.of()),
            Map.entry("hosts", Set.of()),
            Map.entry("properties", Set.of()),
            Map.entry("host-properties", Set.of()),
            Map.entry("metadata", Set.of()),
            Map.entry("traffic", Set.of("days")),
            Map.entry("changes", Set.of("days", "limit")),
            Map.entry("acquisition", Set.of("limit")),
            Map.entry("transfers", Set.of("from", "until", "target", "status", "limit", "cursor"))
            );

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setContentType("application/json");
        if (request.getServletPath().endsWith("/overview")) {
            overview(request, response);
            return;
        }
        if (request.getServletPath().endsWith("/assistant-config")) {
            if (request.getContentLengthLong() > 0 || request.getHeader("Transfer-Encoding") != null
                    || request.getPathInfo() != null || !request.getParameterMap().isEmpty())
                write(response, 400, Map.of("error", Map.of("code", "INVALID_ARGUMENT")));
            else
                respond(request, response, token -> tools.assistantConfigData());
            return;
        }
        if (request.getServletPath().endsWith("/capabilities")) {
            capabilities(request, response);
            return;
        }
        if (request.getServletPath().endsWith("/traffic")) {
            global(request, response);
            return;
        }
        if (request.getServletPath().endsWith("/users")) {
            if (request.getPathInfo() == null || request.getPathInfo().equals("/"))
                accounts(request, response, Tools.DATA_USER_KEYS, OperationalApi.DATA_USERS);
            else
                dataUser(request, response);
            return;
        }
        if (request.getServletPath().endsWith("/web-user-events")) {
            events(request, response, Tools.WEB_EVENT_KEYS, OperationalApi.WEB_USER_EVENTS, Tools.WEB_RANK_KEYS,
                    OperationalApi.WEB_USER_EVENT_RANKING);
            return;
        }
        if (request.getServletPath().endsWith("/data-events")) {
            events(request, response, Tools.DATA_EVENT_KEYS, OperationalApi.DATA_EVENTS, Tools.DATA_RANK_KEYS,
                    OperationalApi.DATA_EVENT_RANKING);
            return;
        }
        if (request.getServletPath().endsWith("/api-events")) {
            events(request, response, Tools.API_EVENT_KEYS, OperationalApi.API_EVENTS, Tools.API_RANK_KEYS,
                    OperationalApi.API_EVENT_RANKING);
            return;
        }
        for (var route : new String[][] { { "/transfer-methods", OperationalApi.TRANSFER_METHODS },
                { "/transfer-modules", OperationalApi.TRANSFER_MODULES }, { "/policies", OperationalApi.POLICIES },
                { "/categories", OperationalApi.CATEGORIES } }) {
            if (request.getServletPath().endsWith(route[0])) {
                accounts(request, response, Tools.CONFIGURATION_KEYS, route[1]);
                return;
            }
        }
        if (request.getServletPath().endsWith("/data-files")) {
            dataFile(request, response);
            return;
        }
        if (request.getServletPath().endsWith("/option-help")) {
            optionHelp(request, response);
            return;
        }
        if (request.getServletPath().endsWith("/topology")) {
            accounts(request, response, Set.of(), OperationalApi.TOPOLOGY);
            return;
        }
        if (request.getServletPath().endsWith("/live-kpis")) {
            accounts(request, response, Set.of(), OperationalApi.LIVE_KPIS);
            return;
        }
        if (request.getServletPath().endsWith("/movers")) {
            accounts(request, response, Tools.MOVER_KEYS, OperationalApi.MOVERS);
            return;
        }
        if (request.getServletPath().endsWith("/hosts")) {
            String hostPath = request.getPathInfo();
            if (hostPath == null || hostPath.equals("/"))
                accounts(request, response, Tools.HOST_KEYS, OperationalApi.HOST_LIST);
            else
                host(request, response);
            return;
        }
        if (request.getServletPath().endsWith("/transfer-groups")) {
            accounts(request, response, Tools.TRANSFER_GROUP_KEYS, OperationalApi.TRANSFER_GROUPS);
            return;
        }
        if (request.getServletPath().endsWith("/products")) {
            String path = request.getPathInfo();
            if (path == null || path.equals("/"))
                accounts(request, response, Tools.PRODUCT_SUMMARY_KEYS, OperationalApi.PRODUCT_SUMMARY);
            else if (path.equals("/steps"))
                accounts(request, response, Tools.PRODUCT_STEP_KEYS, OperationalApi.PRODUCT_STEPS);
            else
                write(response, 400, Map.of("error", Map.of("code", "INVALID_ARGUMENT")));
            return;
        }
        if (request.getServletPath().endsWith("/web-users")) {
            account(request, response, Tools.WEB_USER_KEYS, OperationalApi.WEB_USERS, false);
            return;
        }
        if (request.getServletPath().endsWith("/api-clients")) {
            account(request, response, Tools.API_CLIENT_KEYS, OperationalApi.API_CLIENTS, true);
            return;
        }
        String path = request.getPathInfo();
        if (path == null || path.equals("/")) {
            list(request, response);
            return;
        }
        var matcher = ROUTE.matcher(path);
        if (!matcher.matches() || matcher.group(3) != null && !"transfers".equals(matcher.group(2))
                || request.getContentLengthLong() > 0 || request.getHeader("Transfer-Encoding") != null) {
            write(response, 400, Map.of("error", Map.of("code", "INVALID_ARGUMENT")));
            return;
        }
        String destination = matcher.group(1);
        String route = matcher.group(2) == null ? "" : matcher.group(2);
        boolean one = matcher.group(3) != null;
        var args = new HashMap<String, Object>();
        args.put("destination", destination);
        if (one)
            args.put("transfer", Long.parseLong(matcher.group(3)));
        Set<String> allowed = one ? Set.of() : PARAMETERS.get(route);
        for (var entry : request.getParameterMap().entrySet()) {
            if (!allowed.contains(entry.getKey()) || entry.getValue().length != 1) {
                write(response, 400, Map.of("error", Map.of("code", "INVALID_ARGUMENT")));
                return;
            }
            args.put(entry.getKey(), entry.getValue()[0]);
        }
        // the limit is optional on every route: failures and the search have a default one.
        if (args.containsKey("limit")) {
            try {
                args.put("limit", Integer.parseInt((String) args.get("limit")));
            } catch (RuntimeException invalid) {
                write(response, 400, Map.of("error", Map.of("code", "INVALID_ARGUMENT")));
                return;
            }
        }
        if (route.equals("delivery-trace") && args.get("transfer") instanceof String id) {
            try {
                args.put("transfer", Long.parseLong(id));
            } catch (RuntimeException invalid) {
                write(response, 400, Map.of("error", Map.of("code", "INVALID_ARGUMENT")));
                return;
            }
        }
        if (args.containsKey("days")) {
            try {
                args.put("days", Integer.parseInt((String) args.get("days")));
            } catch (RuntimeException invalid) {
                write(response, 400, Map.of("error", Map.of("code", "INVALID_ARGUMENT")));
                return;
            }
        }
        boolean problems = route.equals("failures") || route.equals("hosts") || route.equals("failure-analysis")
                || route.equals("delivery-trace");
        var access = (Tools.Access) request.getAttribute(Tools.ACCESS);
        if (access == null || !access.scopes()
                .contains(problems ? OperationalApi.FAILURE_SCOPE : OperationalApi.DESTINATION_SCOPE)) {
            write(response, 403, Map.of("error", Map.of("code", "FORBIDDEN")));
            return;
        }
        String token = access.bearer();
        var result = tools.execute(() -> switch (one ? "transfer" : route) {
        case "failures" -> tools.failureData(token, args);
        case "delivery-trace" -> tools.deliveryTraceData(token, args);
        case "queue" -> tools.queueData(token, args);
        case "hosts" -> tools.hostsData(token, args);
        case "failure-analysis" -> tools.failureAnalysisData(token, args);
        case "properties" -> tools.propertiesData(token, args);
        case "host-properties" -> tools.hostPropertiesData(token, args);
        case "metadata" -> tools.destinationMetadataData(token, args);
        case "traffic" -> tools.destinationTrafficData(token, args);
        case "changes" -> tools.changesData(token, args);
        case "acquisition" -> tools.acquisitionData(token, args);
        case "transfers" -> tools.searchData(token, args);
        case "transfer" -> tools.transferData(token, args);
        default -> tools.statusData(token, args);
        });
        if (result.error() == null)
            write(response, 200, result.data());
        else {
            write(response, status(result.error()), Map.of("error", Map.of("code", result.error())));
        }
    }

    private static final java.util.regex.Pattern OPTION_ROUTE = java.util.regex.Pattern
            .compile("/([A-Za-z][A-Za-z0-9._-]{0,99})");

    /** {@code GET /api/operations/v1/option-help/{option}}: what one option of a destination or host means. */
    private void optionHelp(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String path = request.getPathInfo();
        var matcher = path == null ? null : OPTION_ROUTE.matcher(path);
        if (matcher == null || !matcher.matches() || !request.getParameterMap().isEmpty()
                || request.getContentLengthLong() > 0 || request.getHeader("Transfer-Encoding") != null) {
            write(response, 400, Map.of("error", Map.of("code", "INVALID_ARGUMENT")));
            return;
        }
        var args = new HashMap<String, Object>();
        args.put("option", matcher.group(1));
        respond(request, response, token -> tools.optionHelpData(token, args));
    }

    private static final java.util.regex.Pattern HOST_ROUTE = java.util.regex.Pattern
            .compile("/([0-9]{1,15})(?:/(destinations))?");

    /** {@code GET /api/operations/v1/hosts/{id}} and {@code .../{id}/destinations}: one host. */
    private void host(HttpServletRequest request, HttpServletResponse response) throws IOException {
        var matcher = HOST_ROUTE.matcher(request.getPathInfo());
        if (!matcher.matches() || !request.getParameterMap().isEmpty() || request.getContentLengthLong() > 0
                || request.getHeader("Transfer-Encoding") != null) {
            write(response, 400, Map.of("error", Map.of("code", "INVALID_ARGUMENT")));
            return;
        }
        var args = new HashMap<String, Object>();
        args.put("host", Long.valueOf(matcher.group(1)));
        if ("destinations".equals(matcher.group(2)))
            respond(request, response, token -> tools.hostDestinationsData(token, args));
        else
            respond(request, response, token -> tools.hostSettingsData(token, args));
    }

    private static final java.util.regex.Pattern FILE_ROUTE = java.util.regex.Pattern.compile("/([0-9]{1,10})");

    /** {@code GET /api/operations/v1/data-files/{id}}. */
    private void dataFile(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String path = request.getPathInfo();
        var matcher = path == null ? null : FILE_ROUTE.matcher(path);
        if (matcher == null || !matcher.matches()) {
            write(response, 400, Map.of("error", Map.of("code", "INVALID_ARGUMENT")));
            return;
        }
        var args = days(request, response, Set.of(), null);
        if (args != null) {
            args.put("file", Long.valueOf(matcher.group(1)));
            respond(request, response, token -> tools.dataFileData(token, args));
        }
    }

    private static final java.util.regex.Pattern USER_ROUTE = java.util.regex.Pattern
            .compile("/([A-Za-z0-9_][A-Za-z0-9_.@+=-]{0,127})(?:/(traffic|properties))?");

    /** {@code GET /api/operations/v1/traffic}: the totals of the Data Rates and Portal Traffic pages. */
    private void global(HttpServletRequest request, HttpServletResponse response) throws IOException {
        var args = days(request, response, Set.of("days"), null);
        if (args != null)
            respond(request, response, token -> tools.globalTrafficData(token, args));
    }

    /** {@code GET /api/operations/v1/users/{user}} and {@code .../{user}/traffic}. */
    private void dataUser(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String path = request.getPathInfo();
        var matcher = path == null ? null : USER_ROUTE.matcher(path);
        if (matcher == null || !matcher.matches()) {
            write(response, 400, Map.of("error", Map.of("code", "INVALID_ARGUMENT")));
            return;
        }
        boolean traffic = "traffic".equals(matcher.group(2));
        boolean properties = "properties".equals(matcher.group(2));
        var args = days(request, response, traffic ? Set.of("days") : Set.of(), matcher.group(1));
        if (args != null)
            respond(request, response, token -> traffic ? tools.portalTrafficData(token, args)
                    : properties ? tools.dataUserPropertiesData(token, args) : tools.dataUserData(token, args));
    }

    private static final java.util.regex.Pattern ACCOUNT_ROUTE = java.util.regex.Pattern
            .compile("/([A-Za-z0-9_][A-Za-z0-9_.@+=-]{0,127})");

    /** {@code GET .../{log}} lists the events of a log and {@code GET .../{log}/ranking} ranks them. */
    private void events(HttpServletRequest request, HttpServletResponse response, Set<String> listKeys,
            String listOperation, Set<String> rankKeys, String rankOperation) throws IOException {
        String path = request.getPathInfo();
        if (path == null || path.equals("/"))
            accounts(request, response, listKeys, listOperation);
        else if (path.equals("/ranking"))
            accounts(request, response, rankKeys, rankOperation);
        else
            write(response, 400, Map.of("error", Map.of("code", "INVALID_ARGUMENT")));
    }

    /** A list of accounts or events: all the query parameters are optional. */
    private void accounts(HttpServletRequest request, HttpServletResponse response, Set<String> keys,
            String operation) throws IOException {
        if (request.getContentLengthLong() > 0 || request.getHeader("Transfer-Encoding") != null) {
            write(response, 400, Map.of("error", Map.of("code", "INVALID_ARGUMENT")));
            return;
        }
        var args = new HashMap<String, Object>();
        for (var entry : request.getParameterMap().entrySet()) {
            if (!keys.contains(entry.getKey()) || entry.getValue().length != 1) {
                write(response, 400, Map.of("error", Map.of("code", "INVALID_ARGUMENT")));
                return;
            }
            var value = entry.getValue()[0];
            try {
                switch (entry.getKey()) {
                case "enabled", "failed", "upload", "success", "late", "disk", "hasLocation", "withErrors" -> {
                    if (!value.equals("true") && !value.equals("false"))
                        throw new IllegalArgumentException();
                    args.put(entry.getKey(), Boolean.valueOf(value));
                }
                case "limit", "offset", "step" -> args.put(entry.getKey(), Integer.valueOf(value));
                default -> args.put(entry.getKey(), value);
                }
            } catch (RuntimeException invalid) {
                write(response, 400, Map.of("error", Map.of("code", "INVALID_ARGUMENT")));
                return;
            }
        }
        respond(request, response, token -> tools.listData(token, operation, args, keys));
    }

    /**
     * {@code GET /api/operations/v1/web-users[/{user}]} and {@code .../api-clients[/{client}]}: the list, or one
     * account.
     */
    private void account(HttpServletRequest request, HttpServletResponse response, Set<String> keys, String operation,
            boolean client) throws IOException {
        String path = request.getPathInfo();
        if (path == null || path.equals("/")) {
            accounts(request, response, keys, operation);
            return;
        }
        var matcher = ACCOUNT_ROUTE.matcher(path);
        if (!matcher.matches() || !request.getParameterMap().isEmpty() || request.getContentLengthLong() > 0
                || request.getHeader("Transfer-Encoding") != null) {
            write(response, 400, Map.of("error", Map.of("code", "INVALID_ARGUMENT")));
            return;
        }
        Map<String, Object> args = Map.of(client ? "client" : "user", matcher.group(1));
        respond(request, response,
                token -> client ? tools.apiClientData(token, args) : tools.webUserData(token, args));
    }

    /** The checked query parameters, or null once a 400 has been written. */
    private Map<String, Object> days(HttpServletRequest request, HttpServletResponse response, Set<String> allowed,
            String user) throws IOException {
        var args = new HashMap<String, Object>();
        if (user != null)
            args.put("user", user);
        if (request.getContentLengthLong() > 0 || request.getHeader("Transfer-Encoding") != null) {
            write(response, 400, Map.of("error", Map.of("code", "INVALID_ARGUMENT")));
            return null;
        }
        for (var entry : request.getParameterMap().entrySet()) {
            if (!allowed.contains(entry.getKey()) || entry.getValue().length != 1) {
                write(response, 400, Map.of("error", Map.of("code", "INVALID_ARGUMENT")));
                return null;
            }
            try {
                args.put(entry.getKey(), Integer.parseInt(entry.getValue()[0]));
            } catch (RuntimeException invalid) {
                write(response, 400, Map.of("error", Map.of("code", "INVALID_ARGUMENT")));
                return null;
            }
        }
        return args;
    }

    private void respond(HttpServletRequest request, HttpServletResponse response,
            java.util.function.Function<String, Map<String, Object>> operation) throws IOException {
        var access = (Tools.Access) request.getAttribute(Tools.ACCESS);
        if (access == null || !access.scopes().contains(OperationalApi.DESTINATION_SCOPE)) {
            write(response, 403, Map.of("error", Map.of("code", "FORBIDDEN")));
            return;
        }
        String token = access.bearer();
        var result = tools.execute(() -> operation.apply(token));
        if (result.error() == null)
            write(response, 200, result.data());
        else
            write(response, status(result.error()), result.errorBody());
    }

    /** {@code GET /api/operations/v1/capabilities}: what the token's owner may use. */
    private void capabilities(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (request.getContentLengthLong() > 0 || request.getHeader("Transfer-Encoding") != null
                || request.getPathInfo() != null || !request.getParameterMap().isEmpty()) {
            write(response, 400, Map.of("error", Map.of("code", "INVALID_ARGUMENT")));
            return;
        }
        respond(request, response, tools::capabilitiesData);
    }

    /** {@code GET /api/operations/v1/overview}: counts over the destinations the token's owner may read. */
    private void overview(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (request.getContentLengthLong() > 0 || request.getHeader("Transfer-Encoding") != null
                || request.getPathInfo() != null || !request.getParameterMap().isEmpty()) {
            write(response, 400, Map.of("error", Map.of("code", "INVALID_ARGUMENT")));
            return;
        }
        var access = (Tools.Access) request.getAttribute(Tools.ACCESS);
        if (access == null || !access.scopes().contains(OperationalApi.DESTINATION_SCOPE)) {
            write(response, 403, Map.of("error", Map.of("code", "FORBIDDEN")));
            return;
        }
        String token = access.bearer();
        var result = tools.execute(() -> tools.overviewData(token));
        if (result.error() == null)
            write(response, 200, result.data());
        else
            write(response, status(result.error()), Map.of("error", Map.of("code", result.error())));
    }

    /** {@code GET /api/operations/v1/destinations}: the destinations the token's owner may read. */
    private void list(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (request.getContentLengthLong() > 0 || request.getHeader("Transfer-Encoding") != null) {
            write(response, 400, Map.of("error", Map.of("code", "INVALID_ARGUMENT")));
            return;
        }
        var args = new HashMap<String, Object>();
        for (var entry : request.getParameterMap().entrySet()) {
            if (!DESTINATION_KEYS.contains(entry.getKey()) || entry.getValue().length != 1) {
                write(response, 400, Map.of("error", Map.of("code", "INVALID_ARGUMENT")));
                return;
            }
            args.put(entry.getKey(), entry.getValue()[0]);
        }
        for (var key : List.of("active", "badTransfers")) {
            if (args.containsKey(key)) {
                var text = (String) args.get(key);
                if (!text.equals("true") && !text.equals("false")) {
                    write(response, 400, Map.of("error", Map.of("code", "INVALID_ARGUMENT")));
                    return;
                }
                args.put(key, Boolean.valueOf(text));
            }
        }
        for (var key : List.of("limit", "minQueued", "stuckMinutes")) {
            if (args.containsKey(key)) {
                try {
                    args.put(key, Integer.parseInt((String) args.get(key)));
                } catch (RuntimeException invalid) {
                    write(response, 400, Map.of("error", Map.of("code", "INVALID_ARGUMENT")));
                    return;
                }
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
        case "RATE_LIMITED" -> 429;
        case "NOT_FOUND" -> 404;
        case "TIMEOUT" -> 504;
        default -> 503;
        };
    }

    private void write(HttpServletResponse response, int status, Map<String, Object> body) throws IOException {
        response.setStatus(status);
        if (status == 503 || status == 429)
            response.setHeader("Retry-After", "2");
        json.writeValue(response.getOutputStream(), body);
    }
}
