/*
 * Licensed under the Apache License, Version 2.0.
 * ECMWF does not waive its privileges or immunities.
 */
package ecmwf.common.database;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Builds an emulated found-row query from already prepared SQL, without rendering its arguments. */
final class SQLCountQuery {
    private final String sql;
    private final Object[] parameters;

    private SQLCountQuery(final String sql, final Object[] parameters) {
        this.sql = sql;
        this.parameters = parameters;
    }

    String sql() {
        return sql;
    }

    Object[] parameters() {
        return parameters.clone();
    }

    static SQLCountQuery create(final String source, final Object[] arguments) throws SQLException {
        final List<Integer> markers = new ArrayList<>();
        int depth = 0;
        int cutoff = source.length();
        int previousOrder = -1;
        int from = -1;
        boolean needsProjection = false;
        for (int i = 0; i < source.length();) {
            final char c = source.charAt(i);
            final char next = i + 1 < source.length() ? source.charAt(i + 1) : '\0';
            if (c == '\'' || c == '"' || c == '`') {
                final char quote = c;
                i++;
                boolean closed = false;
                while (i < source.length()) {
                    final char current = source.charAt(i++);
                    if (current == '\\' && i < source.length()) {
                        i++;
                    } else if (current == quote) {
                        if (i < source.length() && source.charAt(i) == quote) {
                            i++;
                        } else {
                            closed = true;
                            break;
                        }
                    }
                }
                if (!closed)
                    throw new SQLException("Unterminated quoted SQL in found-row request");
                previousOrder = -1;
            } else if (c == '#' || c == '-' && next == '-'
                    && (i + 2 == source.length() || Character.isWhitespace(source.charAt(i + 2)))) {
                final int end = source.indexOf('\n', i);
                i = end < 0 ? source.length() : end + 1;
            } else if (c == '/' && next == '*') {
                final int end = source.indexOf("*/", i + 2);
                if (end < 0)
                    throw new SQLException("Unterminated comment in found-row request");
                i = end + 2;
            } else if (c == '(') {
                depth++;
                previousOrder = -1;
                i++;
            } else if (c == ')') {
                if (--depth < 0)
                    throw new SQLException("Unbalanced found-row request");
                previousOrder = -1;
                i++;
            } else if (c == '?') {
                markers.add(i++);
                previousOrder = -1;
            } else if (Character.isLetter(c) || c == '_') {
                final int start = i++;
                while (i < source.length() && (Character.isLetterOrDigit(source.charAt(i)) || source.charAt(i) == '_'
                        || source.charAt(i) == '$'))
                    i++;
                if (depth == 0) {
                    final var word = source.substring(start, i).toUpperCase(Locale.ROOT);
                    if ("FROM".equals(word) && from < 0)
                        from = start;
                    if (from < 0
                            && ("DISTINCT".equals(word) || "DISTINCTROW".equals(word) || "COUNT".equals(word)
                                    || "SUM".equals(word) || "AVG".equals(word) || "MIN".equals(word)
                                    || "MAX".equals(word) || "GROUP_CONCAT".equals(word))
                            || "GROUP".equals(word) || "HAVING".equals(word) || "UNION".equals(word)
                            || "INTERSECT".equals(word) || "EXCEPT".equals(word)) {
                        needsProjection = true;
                    }
                    if ("BY".equals(word) && previousOrder >= 0) {
                        cutoff = Math.min(cutoff, previousOrder);
                    } else if ("LIMIT".equals(word) || "OFFSET".equals(word) || "FETCH".equals(word)) {
                        cutoff = Math.min(cutoff, start);
                    }
                    previousOrder = "ORDER".equals(word) ? start : -1;
                }
            } else if (c == ';' && depth == 0) {
                cutoff = Math.min(cutoff, i++);
                previousOrder = -1;
            } else {
                if (!Character.isWhitespace(c))
                    previousOrder = -1;
                i++;
            }
        }
        if (depth != 0)
            throw new SQLException("Unbalanced found-row request");
        if (markers.size() != arguments.length)
            throw new SQLException("Invalid found-row parameter count");
        final boolean countFrom = from >= 0 && from < cutoff && !needsProjection;
        final var retained = new ArrayList<Object>();
        for (int i = 0; i < markers.size(); i++) {
            if (markers.get(i) < cutoff && (!countFrom || markers.get(i) >= from))
                retained.add(arguments[i]);
        }
        final var unpaged = source.substring(countFrom ? from : 0, cutoff).trim();
        return new SQLCountQuery(
                countFrom ? "SELECT COUNT(*) " + unpaged : "SELECT COUNT(*) FROM (" + unpaged + "\n) ecpds_found_rows",
                retained.toArray());
    }
}
