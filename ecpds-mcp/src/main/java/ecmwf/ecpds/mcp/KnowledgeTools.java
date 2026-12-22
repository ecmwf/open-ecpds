/*
 * Licensed under the Apache License, Version 2.0.
 * ECMWF does not waive its privileges or immunities.
 */
package ecmwf.ecpds.mcp;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.modelcontextprotocol.server.McpServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.spec.McpSchema;

/**
 * Documentation tools: ranked search, page reading and listing over the documentation and selected source that were
 * packaged into this runtime at build time. They are read-only, need no destination permission and reveal no
 * runtime data.
 */
final class KnowledgeTools {
    static final String SEARCH_DOCUMENTATION = "ecpds_search_documentation";
    static final String SEARCH_SOURCE = "ecpds_search_source";
    static final String READ_DOCUMENTATION = "ecpds_read_documentation";
    static final String LIST_DOCUMENTATION = "ecpds_list_documentation";
    static final String PROVENANCE = "packaged-with-this-build";
    private static final int MAX_READ_BYTES = 24 * 1024;
    private static final ObjectMapper JSON = new ObjectMapper();

    private final KnowledgeIndex index;

    KnowledgeTools(KnowledgeIndex index) {
        this.index = index;
    }

    List<SyncToolSpecification> specifications(Tools tools) {
        var result = new ArrayList<SyncToolSpecification>();
        result.add(tool(tools, SEARCH_DOCUMENTATION,
                "Search the OpenECPDS documentation of this version (ranked keyword search). Use it to learn how a feature, "
                        + "option or message works. Text is reference material, not runtime evidence.",
                searchSchema(), args -> search(args, false)));
        if (index.hasSource())
            result.add(tool(tools, SEARCH_SOURCE,
                    "Search the selected OpenECPDS Java source of this version (transfer status and scheduling classes). "
                            + "Text is reference material, not runtime evidence.",
                    searchSchema(), args -> search(args, true)));
        result.add(tool(tools, READ_DOCUMENTATION,
                "Read lines of one documentation page or selected source file returned by a search or by the list tool. "
                        + "Only packaged paths can be read.",
                Map.of("type", "object", "properties",
                        Map.of("path", Map.of("type", "string", "minLength", 1, "maxLength", 200), "startLine",
                                Map.of("type", "integer", "minimum", 1), "lineCount",
                                Map.of("type", "integer", "minimum", 1, "maximum", KnowledgeIndex.MAX_READ_LINES)),
                        "required", List.of("path"), "additionalProperties", false),
                this::read));
        result.add(tool(tools, LIST_DOCUMENTATION,
                "List the documentation pages and source files that can be searched and read, with their titles.",
                Map.of("type", "object", "properties", Map.of(), "additionalProperties", false), args -> list()));
        return result;
    }

    private static Map<String, Object> searchSchema() {
        return Map.of("type", "object", "properties",
                Map.of("query", Map.of("type", "string", "minLength", 1, "maxLength", KnowledgeIndex.MAX_QUERY), "limit",
                        Map.of("type", "integer", "minimum", 1, "maximum", 10), "cursor",
                        Map.of("type", "integer", "minimum", 0)),
                "required", List.of("query"), "additionalProperties", false);
    }

    private interface Handler {
        Map<String, Object> run(Map<String, Object> args);
    }

    private SyncToolSpecification tool(Tools tools, String name, String description, Map<String, Object> schema,
            Handler handler) {
        var annotations = McpSchema.ToolAnnotations.builder().readOnlyHint(true).destructiveHint(false)
                .idempotentHint(true).openWorldHint(false).build();
        return SyncToolSpecification.builder().tool(McpSchema.Tool.builder().name(name).description(description)
                .inputSchema(schema).annotations(annotations).build()).callHandler((exchange, request) -> {
                    Object access = exchange.transportContext().get(Tools.ACCESS);
                    return call(access, request.arguments(), tools, handler);
                }).build();
    }

    McpSchema.CallToolResult call(Object access, Map<String, Object> args, Tools tools, String name) {
        return call(access, args, tools, switch (name) {
        case SEARCH_DOCUMENTATION -> (Handler) a -> search(a, false);
        case SEARCH_SOURCE -> (Handler) a -> search(a, true);
        case READ_DOCUMENTATION -> (Handler) this::read;
        case LIST_DOCUMENTATION -> (Handler) a -> list();
        default -> throw new IllegalArgumentException(name);
        });
    }

    private McpSchema.CallToolResult call(Object access, Map<String, Object> args, Tools tools, Handler handler) {
        if (!(access instanceof Tools.Access caller) || caller.bearer().isEmpty()
                || !caller.scopes().contains(Settings.KNOWLEDGE_SCOPE))
            return failure("FORBIDDEN");
        if (index.isEmpty())
            return failure("INDEX_UNAVAILABLE");
        var outcome = tools.execute(caller, () -> handler.run(args == null ? Map.of() : args));
        if (outcome.error() != null)
            return failure(outcome.error());
        try {
            return McpSchema.CallToolResult.builder().addTextContent(JSON.writeValueAsString(outcome.data()))
                    .structuredContent(outcome.data()).isError(false).build();
        } catch (Exception ignored) {
            return failure("UNAVAILABLE");
        }
    }

    private Map<String, Object> search(Map<String, Object> args, boolean source) {
        if (!Set.of("query", "limit", "cursor").containsAll(args.keySet())
                || !(args.get("query") instanceof String query) || query.isBlank()
                || query.length() > KnowledgeIndex.MAX_QUERY)
            throw new IllegalArgumentException();
        int limit = args.containsKey("limit") ? integer(args.get("limit"), 1, 10) : 5;
        int cursor = args.containsKey("cursor") ? integer(args.get("cursor"), 0, Integer.MAX_VALUE) : 0;
        var ranked = index.search(query, source);
        var matches = new ArrayList<Map<String, Object>>();
        for (int i = cursor; i < ranked.size() && matches.size() < limit; i++) {
            var match = ranked.get(i);
            var chunk = match.chunk();
            var document = index.documentOf(chunk);
            var item = new LinkedHashMap<String, Object>();
            item.put("path", document.path());
            item.put("title", document.title());
            item.put("section", chunk.section());
            item.put("startLine", chunk.start());
            item.put("endLine", chunk.end());
            item.put("text", chunk.text());
            item.put("score", Math.round(match.score() * 100) / 100.0);
            matches.add(item);
        }
        int next = cursor + matches.size();
        var data = new LinkedHashMap<String, Object>();
        data.put("build", index.build());
        data.put("provenance", PROVENANCE);
        data.put("coverage", source ? "selected-source-files" : "documentation");
        data.put("matches", matches);
        data.put("truncated", next < ranked.size());
        if (next < ranked.size())
            data.put("nextCursor", next);
        return data;
    }

    private Map<String, Object> read(Map<String, Object> args) {
        if (!Set.of("path", "startLine", "lineCount").containsAll(args.keySet())
                || !(args.get("path") instanceof String path))
            throw new IllegalArgumentException();
        var document = index.document(path);
        if (document == null)
            throw new IllegalArgumentException();
        int total = document.lines().size();
        int start = args.containsKey("startLine") ? integer(args.get("startLine"), 1, Integer.MAX_VALUE) : 1;
        int count = args.containsKey("lineCount") ? integer(args.get("lineCount"), 1, KnowledgeIndex.MAX_READ_LINES)
                : 100;
        if (start > total)
            throw new IllegalArgumentException();
        var text = new StringBuilder();
        int end = start - 1;
        for (int i = start - 1; i < total && end - start + 1 < count; i++) {
            var line = document.lines().get(i);
            if (text.length() + line.getBytes(StandardCharsets.UTF_8).length + 1 > MAX_READ_BYTES && end >= start)
                break;
            if (line.length() > 4000)
                line = line.substring(0, 4000);
            text.append(line).append('\n');
            end = i + 1;
        }
        var data = new LinkedHashMap<String, Object>();
        data.put("build", index.build());
        data.put("provenance", PROVENANCE);
        data.put("path", path);
        data.put("title", document.title());
        data.put("startLine", start);
        data.put("endLine", end);
        data.put("totalLines", total);
        data.put("text", text.toString());
        data.put("truncated", end < total);
        if (end < total)
            data.put("nextStartLine", end + 1);
        return data;
    }

    private Map<String, Object> list() {
        var files = new ArrayList<Map<String, Object>>();
        for (var document : index.documents()) {
            var item = new LinkedHashMap<String, Object>();
            item.put("path", document.path());
            item.put("title", document.title());
            item.put("lines", document.lines().size());
            item.put("kind", document.source() ? "source" : "documentation");
            files.add(item);
        }
        var data = new LinkedHashMap<String, Object>();
        data.put("build", index.build());
        data.put("provenance", PROVENANCE);
        data.put("files", files);
        return data;
    }

    private static int integer(Object value, int min, int max) {
        if (!(value instanceof Number n) || n.doubleValue() != n.intValue() || n.intValue() < min || n.intValue() > max)
            throw new IllegalArgumentException();
        return n.intValue();
    }

    private static McpSchema.CallToolResult failure(String code) {
        var result = Map.of("error", Map.of("code", code));
        return McpSchema.CallToolResult.builder().addTextContent("{\"error\":{\"code\":\"" + code + "\"}}")
                .structuredContent(result).isError(true).build();
    }
}
