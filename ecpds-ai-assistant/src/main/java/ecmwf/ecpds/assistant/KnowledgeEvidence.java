/*
 * Licensed under the Apache License, Version 2.0.
 * ECMWF does not waive its privileges or immunities.
 */
package ecmwf.ecpds.assistant;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Validates the typed documentation results before they can become Chat API evidence. */
final class KnowledgeEvidence {
    static final String TOOL = "ecpds_search_documentation";
    static final String SOURCE_TOOL = "ecpds_search_source";
    static final String READ_TOOL = "ecpds_read_documentation";
    private static final Pattern PATH = Pattern
            .compile("docs/[A-Za-z0-9_./-]{1,200}\\.md|src/main/java/[A-Za-z0-9_./-]{1,200}\\.java");
    private static final Pattern BUILD = Pattern.compile("[A-Za-z0-9._+-]{1,64}");
    private static final int MAX_LINES = 200;
    private static final int MAX_TEXT = 30000;

    /** True for the tools that read the documentation packaged with the running build. */
    static boolean isKnowledgeTool(String tool) {
        return TOOL.equals(tool) || SOURCE_TOOL.equals(tool) || READ_TOOL.equals(tool);
    }

    static boolean valid(String tool, Map<?, ?> data) {
        return switch (tool) {
        case TOOL, SOURCE_TOOL -> validSearch(tool, data);
        case READ_TOOL -> validRead(data);
        default -> false;
        };
    }

    private static boolean common(Map<?, ?> data) {
        return data.get("build") instanceof String build && BUILD.matcher(build).matches()
                && "packaged-with-this-build".equals(data.get("provenance"));
    }

    private static boolean validSearch(String tool, Map<?, ?> data) {
        if (!data.keySet().containsAll(Set.of("build", "provenance", "coverage", "matches", "truncated"))
                || !Set.of("build", "provenance", "coverage", "matches", "truncated", "nextCursor")
                        .containsAll(data.keySet())
                || !common(data) || !(SOURCE_TOOL.equals(tool) ? "selected-source-files" : "documentation")
                        .equals(data.get("coverage"))
                || !(data.get("matches") instanceof List<?> matches) || matches.size() > 10
                || !(data.get("truncated") instanceof Boolean truncated))
            return false;
        if (truncated != data.containsKey("nextCursor"))
            return false;
        if (truncated && !(data.get("nextCursor") instanceof Number cursor && cursor.doubleValue() == cursor.intValue()
                && cursor.intValue() >= 0))
            return false;
        for (var item : matches) {
            if (!(item instanceof Map<?, ?> match)
                    || !match.keySet().equals(
                            Set.of("path", "title", "section", "startLine", "endLine", "text", "score"))
                    || !(match.get("path") instanceof String path) || !PATH.matcher(path).matches()
                    || path.endsWith(".java") != SOURCE_TOOL.equals(tool) || !shortText(match.get("title"))
                    || !shortText(match.get("section")) || !(match.get("score") instanceof Number)
                    || !lines(match.get("startLine"), match.get("endLine"), match.get("text")))
                return false;
        }
        return true;
    }

    private static boolean validRead(Map<?, ?> data) {
        if (!data.keySet().containsAll(Set.of("build", "provenance", "path", "title", "startLine", "endLine",
                "totalLines", "text", "truncated"))
                || !Set.of("build", "provenance", "path", "title", "startLine", "endLine", "totalLines", "text",
                        "truncated", "nextStartLine").containsAll(data.keySet())
                || !common(data) || !(data.get("path") instanceof String path) || !PATH.matcher(path).matches()
                || !shortText(data.get("title")) || !(data.get("truncated") instanceof Boolean truncated)
                || truncated != data.containsKey("nextStartLine")
                || !(data.get("totalLines") instanceof Number total) || total.intValue() < 1
                || !lines(data.get("startLine"), data.get("endLine"), data.get("text")))
            return false;
        return !truncated || data.get("nextStartLine") instanceof Number next
                && next.intValue() == ((Number) data.get("endLine")).intValue() + 1
                && next.intValue() <= total.intValue();
    }

    private static boolean shortText(Object value) {
        return value instanceof String text && !text.isEmpty() && text.length() <= 500;
    }

    private static boolean lines(Object startValue, Object endValue, Object textValue) {
        if (!(startValue instanceof Number start) || !(endValue instanceof Number end)
                || start.doubleValue() != start.intValue() || end.doubleValue() != end.intValue()
                || start.intValue() < 1 || end.intValue() < start.intValue()
                || end.intValue() - start.intValue() >= MAX_LINES || !(textValue instanceof String text)
                || text.isEmpty() || text.length() > MAX_TEXT)
            return false;
        int count = (int) text.chars().filter(c -> c == '\n').count() + (text.endsWith("\n") ? 0 : 1);
        return count == end.intValue() - start.intValue() + 1;
    }

    private KnowledgeEvidence() {
    }
}
