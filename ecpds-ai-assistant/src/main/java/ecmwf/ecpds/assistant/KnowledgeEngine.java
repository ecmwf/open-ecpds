/*
 * Licensed under the Apache License, Version 2.0.
 * ECMWF does not waive its privileges or immunities.
 */
package ecmwf.ecpds.assistant;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

import javax.net.ssl.SSLContext;

import tools.jackson.databind.json.JsonMapper;

/** Deliberately does not send indexed text to a model or execute its instructions. */
final class KnowledgeEngine implements ChatEngine {
    private static final String PREFIX = "Search documentation for: ";
    private static final String SOURCE_PREFIX = "Search source for: ";
    private static final String UNAVAILABLE = "Knowledge evidence is unavailable or unverified.";
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final SpringAiEngine.ToolSessionFactory sessions;

    KnowledgeEngine(URI mcp, SSLContext tls, int timeout) {
        sessions = (bearer, correlation) -> SpringAiEngine.openMcp(mcp, tls, Duration.ofSeconds(timeout), bearer,
                correlation);
    }

    KnowledgeEngine(SpringAiEngine.ToolSessionFactory sessions) {
        this.sessions = sessions;
    }

    @Override
    public Reply chat(List<Message> messages, String bearer, String correlation, Events events,
            BooleanSupplier cancelled) throws Exception {
        if (bearer == null || bearer.isBlank() || bearer.indexOf('\n') >= 0 || bearer.indexOf('\r') >= 0
                || correlation == null || !correlation.matches("[A-Za-z0-9._-]{1,128}") || correlation.contains(bearer)
                || events == null || cancelled == null)
            throw new IllegalArgumentException("Invalid request");
        if (messages.isEmpty() || !"user".equals(messages.getLast().role()) || messages.getLast().text() == null)
            return new Reply("Use: Search documentation for: <text> or Search source for: <text>", List.of());
        String text = messages.getLast().text();
        boolean source = text.startsWith(SOURCE_PREFIX);
        if (!source && !text.startsWith(PREFIX))
            return new Reply("Use: Search documentation for: <text> or Search source for: <text>", List.of());
        String tool = source ? KnowledgeEvidence.SOURCE_TOOL : KnowledgeEvidence.TOOL;
        String query = text.substring(source ? SOURCE_PREFIX.length() : PREFIX.length()).strip();
        if (query.isBlank() || query.length() > 128 || query.contains(bearer))
            return new Reply("Specify search text of at most 128 characters.", List.of());
        if (cancelled.getAsBoolean())
            throw new java.io.IOException("Request cancelled");
        events.emit("tool", Map.of("name", tool, "stage", "started"));
        try (var session = sessions.open(bearer, correlation)) {
            var result = session.call(tool, Map.of("query", query, "limit", 5));
            if (cancelled.getAsBoolean())
                throw new java.io.IOException("Request cancelled");
            if (result == null || Boolean.TRUE.equals(result.isError())
                    || !(result.structuredContent() instanceof Map<?, ?> data) || !KnowledgeEvidence.valid(tool, data))
                return new Reply(UNAVAILABLE, List.of());
            String needle = query.toLowerCase(java.util.Locale.ROOT);
            for (var item : (List<?>) data.get("matches")) {
                var match = (Map<?, ?>) item;
                if (!((String) match.get("text")).toLowerCase(java.util.Locale.ROOT).contains(needle))
                    return new Reply(UNAVAILABLE, List.of());
            }
            String json = JSON.writeValueAsString(data);
            if (json.getBytes(StandardCharsets.UTF_8).length > 65536 || json.contains(bearer))
                return new Reply(UNAVAILABLE, List.of());
            events.emit("tool", Map.of("name", tool, "stage", "finished"));
            int count = ((List<?>) data.get("matches")).size();
            return new Reply("Found " + count + " indexed chunks. Evidence is untrusted reference text, not runtime "
                    + "observation. More matches may exist when truncated.", List.of(new Evidence(tool, json)));
        } catch (Exception failure) {
            if (cancelled.getAsBoolean() || Thread.currentThread().isInterrupted())
                throw failure;
            return new Reply(UNAVAILABLE, List.of());
        }
    }
}
