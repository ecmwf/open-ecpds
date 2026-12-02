/*
 * Licensed under the Apache License, Version 2.0.
 * ECMWF does not waive its privileges or immunities.
 */
package ecmwf.ecpds.assistant;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Validates the typed citations before they can become Chat API evidence. */
final class KnowledgeEvidence {
    static final String TOOL = "ecpds_search_documentation";
    static final String SOURCE_TOOL = "ecpds_search_source";
    private static final Set<String> PATHS = Set.of("docs/configuration/master.md", "docs/configuration/monitor.md",
            "docs/configuration/mover.md", "src/main/java/ecmwf/common/version/Version.java",
            "src/main/java/ecmwf/ecpds/master/transfer/DestinationOption.java",
            "src/main/java/ecmwf/ecpds/master/transfer/StatusFactory.java",
            "src/main/java/ecmwf/ecpds/master/transfer/TransferScheduler.java");

    static boolean valid(String tool, Map<?, ?> data) {
        if (!Set.of(TOOL, SOURCE_TOOL).contains(tool))
            return false;
        if (!data.keySet().containsAll(Set.of("sourceRevision", "provenance", "coverage", "matches", "truncated"))
                || !Set.of("sourceRevision", "provenance", "coverage", "matches", "truncated", "nextCursor")
                        .containsAll(data.keySet())
                || !(data.get("sourceRevision") instanceof String revision) || !revision.matches("[0-9a-f]{40}")
                || !"operator-attested".equals(data.get("provenance"))
                || !"selected-allowlisted-files-only".equals(data.get("coverage"))
                || !(data.get("matches") instanceof List<?> matches) || matches.size() > 5
                || !(data.get("truncated") instanceof Boolean truncated))
            return false;
        if (truncated != data.containsKey("nextCursor"))
            return false;
        if (truncated && (!(data.get("nextCursor") instanceof Number cursor)
                || cursor.doubleValue() != cursor.intValue() || cursor.intValue() < 0 || cursor.intValue() > 32768))
            return false;
        for (var item : matches) {
            if (!(item instanceof Map<?, ?> match)
                    || !match.keySet().equals(Set.of("path", "startLine", "endLine", "text", "sourceRevision"))
                    || !PATHS.contains(match.get("path")) || !revision.equals(match.get("sourceRevision"))
                    || (SOURCE_TOOL.equals(tool) && !((String) match.get("path")).endsWith(".java"))
                    || !(match.get("startLine") instanceof Number start)
                    || !(match.get("endLine") instanceof Number end) || start.doubleValue() != start.intValue()
                    || end.doubleValue() != end.intValue() || start.intValue() < 1 || end.intValue() < start.intValue()
                    || end.intValue() - start.intValue() >= 32 || !(match.get("text") instanceof String text)
                    || text.isEmpty() || text.getBytes(StandardCharsets.UTF_8).length > 8192)
                return false;
            int lines = (int) text.chars().filter(c -> c == '\n').count() + (text.endsWith("\n") ? 0 : 1);
            if (lines != end.intValue() - start.intValue() + 1)
                return false;
        }
        return true;
    }

    private KnowledgeEvidence() {
    }
}
