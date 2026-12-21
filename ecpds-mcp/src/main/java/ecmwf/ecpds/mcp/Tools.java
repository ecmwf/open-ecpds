/*
 * Licensed under the Apache License, Version 2.0.
 * ECMWF does not waive its privileges or immunities.
 */
package ecmwf.ecpds.mcp;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BiFunction;
import java.util.function.Supplier;

import com.fasterxml.jackson.databind.ObjectMapper;
import ecmwf.ecpds.api.OperationalApi;
import io.modelcontextprotocol.server.McpServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.server.McpSyncServerExchange;
import io.modelcontextprotocol.spec.McpSchema;

final class Tools implements AutoCloseable {
    static final String ACCESS = Tools.class.getName() + ".access";

    record Access(String bearer, Set<String> scopes) {
        Access {
            scopes = Set.copyOf(scopes);
        }

        @Override
        public String toString() {
            return "Access[bearer=[redacted], scopes=" + scopes + "]";
        }
    }

    private static final ObjectMapper JSON = new ObjectMapper();
    private final OperationalApi operations;
    private final ThreadPoolExecutor executor;
    private final int timeout;

    Tools(OperationalApi operations, Settings settings) {
        this.operations = operations;
        timeout = settings.timeout;
        executor = new ThreadPoolExecutor(settings.maxConcurrent, settings.maxConcurrent, 0, TimeUnit.SECONDS,
                new SynchronousQueue<>(), r -> {
                    var thread = new Thread(r, "ecpds-mcp-operation");
                    thread.setDaemon(true);
                    return thread;
                }, new ThreadPoolExecutor.AbortPolicy());
    }

    List<SyncToolSpecification> specifications() {
        var destination = Map.<String, Object> of("type", "string", "minLength", 1, "maxLength", 128, "pattern",
                "^[A-Za-z0-9_][A-Za-z0-9._-]{0,127}$");
        var timestamp = Map.<String, Object> of("type", "string", "format", "date-time", "maxLength", 64);
        var annotations = McpSchema.ToolAnnotations.builder().readOnlyHint(true).destructiveHint(false)
                .idempotentHint(true).openWorldHint(false).build();
        return List.of(
                tool("ecpds_list_destinations",
                        "List the destinations the token's owner may read, in name order, with the total number. "
                                + "Use contains to filter by part of the name and cursor to continue.",
                        Map.of("contains",
                                Map.of("type", "string", "maxLength", 64, "pattern", "^[A-Za-z0-9._-]{0,64}$"),
                                "limit", Map.of("type", "integer", "minimum", 1, "maximum", 500), "cursor",
                                Map.of("type", "string", "maxLength", 512)),
                        List.of(), annotations, this::destinations),
                tool("ecpds_get_destination_status", "Get the current status of an authorized destination.",
                        Map.of("destination", destination), List.of("destination"), annotations, this::status),
                tool("ecpds_get_recent_failures",
                        "Get a page of recent failures. The window is at most 24 hours within the last seven days.",
                        Map.of("destination", destination, "from", timestamp, "until", timestamp, "limit",
                                Map.of("type", "integer", "minimum", 1, "maximum", 100), "cursor",
                                Map.of("type", "string", "maxLength", 512)),
                        List.of("destination", "from", "until", "limit"), annotations, this::failures),
                tool("ecpds_diagnose_destination",
                        "Report deterministic observations from destination status and a bounded first page of recorded problems; does not determine causes.",
                        Map.of("destination", destination, "from", timestamp, "until", timestamp, "limit",
                                Map.of("type", "integer", "minimum", 1, "maximum", 100)),
                        List.of("destination", "from", "until", "limit"), annotations, this::diagnose));
    }

    private SyncToolSpecification tool(String name, String description, Map<String, Object> properties,
            List<String> required, McpSchema.ToolAnnotations annotations,
            BiFunction<McpSyncServerExchange, McpSchema.CallToolRequest, McpSchema.CallToolResult> handler) {
        var schema = Map.<String, Object> of("type", "object", "properties", properties, "required", required,
                "additionalProperties", false);
        return SyncToolSpecification.builder().tool(McpSchema.Tool.builder().name(name).description(description)
                .inputSchema(schema).annotations(annotations).build()).callHandler(handler).build();
    }

    private McpSchema.CallToolResult destinations(McpSyncServerExchange exchange, McpSchema.CallToolRequest request) {
        // The only tool whose arguments are all optional: a call without any is a valid request for the first page.
        var arguments = request.arguments() == null ? Map.<String, Object> of() : request.arguments();
        return call(exchange, new McpSchema.CallToolRequest(request.name(), arguments),
                Set.of("contains", "limit", "cursor"), Set.of(OperationalApi.DESTINATION_SCOPE),
                () -> destinationsData(token(exchange), arguments));
    }

    Map<String, Object> destinationsData(String token, Map<String, Object> args) {
        var contains = args.containsKey("contains") ? optionalString(args, "contains", 64) : "";
        if (!contains.matches("[A-Za-z0-9._-]{0,64}"))
            throw new IllegalArgumentException();
        int limit = 100;
        if (args.containsKey("limit")) {
            if (!(args.get("limit") instanceof Number number) || number.doubleValue() != number.intValue()
                    || number.intValue() < 1 || number.intValue() > 500)
                throw new IllegalArgumentException();
            limit = number.intValue();
        }
        String cursor = args.containsKey("cursor") ? string(args, "cursor", 512) : null;
        if (cursor != null && !cursor.matches("[A-Za-z0-9_-]+"))
            throw new IllegalArgumentException();
        var page = operations.listDestinations(token, contains, limit, cursor, correlation());
        var items = new ArrayList<Map<String, Object>>();
        for (var entry : page.destinations()) {
            items.add(Map.of("destination", entry.destination(), "active", entry.active(), "schedulerStatus",
                    entry.schedulerStatus() == null ? "" : entry.schedulerStatus(), "failuresReadable",
                    entry.failuresReadable()));
        }
        var result = new LinkedHashMap<String, Object>();
        result.put("destinations", items);
        result.put("returned", items.size());
        result.put("total", page.total());
        if (page.nextCursor() != null)
            result.put("nextCursor", page.nextCursor());
        result.put("truncated", page.truncated());
        result.put("observedAt", page.observedAt().toString());
        result.put("build", page.build());
        return result;
    }

    private McpSchema.CallToolResult status(McpSyncServerExchange exchange, McpSchema.CallToolRequest request) {
        return call(exchange, request, Set.of("destination"), Set.of(OperationalApi.DESTINATION_SCOPE),
                () -> statusData(token(exchange), request.arguments()));
    }

    private McpSchema.CallToolResult failures(McpSyncServerExchange exchange, McpSchema.CallToolRequest request) {
        return call(exchange, request, Set.of("destination", "from", "until", "limit", "cursor"),
                Set.of(OperationalApi.FAILURE_SCOPE), () -> failureData(token(exchange), request.arguments()));
    }

    private McpSchema.CallToolResult diagnose(McpSyncServerExchange exchange, McpSchema.CallToolRequest request) {
        return call(exchange, request, Set.of("destination", "from", "until", "limit"),
                Set.of(OperationalApi.DESTINATION_SCOPE, OperationalApi.FAILURE_SCOPE),
                () -> diagnosisData(token(exchange), request.arguments()));
    }

    Map<String, Object> diagnosisData(String token, Map<String, Object> args) {
        var failures = failureData(token, args);
        if (Thread.currentThread().isInterrupted())
            throw new OperationalApi.ApiException(OperationalApi.Error.TIMEOUT);
        var status = statusData(token, args);
        var destination = destination(args);
        if (!destination.equals(status.get("destination")) || !destination.equals(failures.get("destination")))
            throw new OperationalApi.ApiException(OperationalApi.Error.UNAVAILABLE);
        var problems = (List<?>) failures.get("problems");
        return Map.of("destination", destination, "status", status, "failures", failures, "checks",
                List.of(Boolean.TRUE.equals(status.get("active")) ? "DESTINATION_ACTIVE" : "DESTINATION_INACTIVE",
                        problems.isEmpty() ? "NO_RECORDED_PROBLEMS_IN_PAGE" : "RECORDED_PROBLEMS_IN_PAGE"),
                "limitations",
                List.of("Status and failures are separate observations, not an atomic snapshot.",
                        "The failures page is bounded and may be truncated; see its coverage and nextCursor.",
                        "Recorded problems are not a complete attempt history and do not establish cause or health."));
    }

    Map<String, Object> statusData(String token, Map<String, Object> args) {
        var data = operations.destinationStatus(token, destination(args), correlation());
        return Map.of("destination", data.destination(), "active", data.active(), "schedulerStatus",
                data.schedulerStatus(), "observedAt", data.observedAt().toString(), "build", data.build());
    }

    Map<String, Object> failureData(String token, Map<String, Object> args) {
        var from = Instant.parse(string(args, "from", 64));
        var until = Instant.parse(string(args, "until", 64));
        var now = Instant.now();
        if (!from.isBefore(until) || Duration.between(from, until).compareTo(Duration.ofDays(1)) > 0
                || from.isBefore(now.minus(Duration.ofDays(7))) || until.isAfter(now.plusSeconds(30))) {
            throw new IllegalArgumentException();
        }
        if (!(args.get("limit") instanceof Number number) || number.doubleValue() != number.intValue()
                || number.intValue() < 1 || number.intValue() > 100)
            throw new IllegalArgumentException();
        String cursor = args.containsKey("cursor") ? string(args, "cursor", 512) : null;
        if (cursor != null && !cursor.matches("[A-Za-z0-9_-]+"))
            throw new IllegalArgumentException();
        var page = operations.recentFailures(token, destination(args), from, until, number.intValue(), cursor,
                correlation());
        var items = new ArrayList<Map<String, Object>>();
        for (var problem : page.problems()) {
            items.add(Map.of("transferId", problem.transferId(), "lastProblemAt", problem.lastProblemAt().toString(),
                    "currentStatus", problem.currentStatus()));
        }
        var result = new LinkedHashMap<String, Object>();
        result.put("destination", page.destination());
        result.put("from", page.from().toString());
        result.put("until", page.until().toString());
        result.put("observedAt", page.observedAt().toString());
        result.put("problems", items);
        if (page.nextCursor() != null)
            result.put("nextCursor", page.nextCursor());
        result.put("truncated", page.truncated());
        result.put("coverage", page.coverage());
        result.put("build", page.build());
        return result;
    }

    record Outcome(Map<String, Object> data, String error) {
    }

    Outcome execute(Supplier<Map<String, Object>> operation) {
        try {
            var future = executor.submit(operation::get);
            try {
                return new Outcome(future.get(timeout, TimeUnit.SECONDS), null);
            } catch (TimeoutException e) {
                future.cancel(true);
                return new Outcome(null, "TIMEOUT");
            } catch (InterruptedException e) {
                future.cancel(true);
                Thread.currentThread().interrupt();
                return new Outcome(null, "UNAVAILABLE");
            }
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof OperationalApi.ApiException api)
                return new Outcome(null, api.error().name());
            if (cause instanceof IllegalArgumentException)
                return new Outcome(null, "INVALID_ARGUMENT");
            return new Outcome(null, "UNAVAILABLE");
        } catch (Exception e) {
            return new Outcome(null, "UNAVAILABLE");
        }
    }

    private McpSchema.CallToolResult call(McpSyncServerExchange exchange, McpSchema.CallToolRequest request,
            Set<String> allowed, Set<String> scopes, Supplier<Map<String, Object>> operation) {
        try {
            Object value = exchange.transportContext().get(ACCESS);
            if (!(value instanceof Access access) || request.arguments() == null
                    || !allowed.containsAll(request.arguments().keySet()))
                throw new IllegalArgumentException();
            if (!access.scopes().containsAll(scopes))
                return error("FORBIDDEN");
            var result = execute(operation);
            if (result.error() != null)
                return error(result.error());
            return McpSchema.CallToolResult.builder().addTextContent(JSON.writeValueAsString(result.data()))
                    .structuredContent(result.data()).isError(false).build();
        } catch (IllegalArgumentException e) {
            return error("INVALID_ARGUMENT");
        } catch (Exception e) {
            return error("UNAVAILABLE");
        }
    }

    private static McpSchema.CallToolResult error(String code) {
        var result = Map.of("error", Map.of("code", code));
        return McpSchema.CallToolResult.builder().addTextContent("{\"error\":{\"code\":\"" + code + "\"}}")
                .structuredContent(result).isError(true).build();
    }

    private static String token(McpSyncServerExchange exchange) {
        Object value = exchange.transportContext().get(ACCESS);
        if (!(value instanceof Access access) || access.bearer().isEmpty())
            throw new IllegalArgumentException();
        return access.bearer();
    }

    private static String destination(Map<String, Object> arguments) {
        String value = string(arguments, "destination", 128);
        if (!value.matches("[A-Za-z0-9_][A-Za-z0-9._-]{0,127}"))
            throw new IllegalArgumentException();
        return value;
    }

    private static String string(Map<String, Object> args, String key, int max) {
        Object value = args.get(key);
        if (!(value instanceof String text) || text.isBlank() || text.length() > max)
            throw new IllegalArgumentException();
        return text;
    }

    /** Like {@link #string} but an empty value is allowed. */
    private static String optionalString(Map<String, Object> args, String key, int max) {
        if (!(args.get(key) instanceof String text) || text.length() > max)
            throw new IllegalArgumentException();
        return text;
    }

    private static String correlation() {
        return UUID.randomUUID().toString();
    }

    @Override
    public void close() {
        executor.shutdownNow();
    }
}
