/*
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * In applying the License, ECMWF does not waive the privileges and immunities
 * granted to it by virtue of its status as an inter-governmental organization
 * nor does it submit to any jurisdiction.
 */
package ecmwf.common.database;

import java.io.IOException;
import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Time;
import java.sql.Timestamp;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Collection;
import java.util.Collections;
import java.util.regex.Pattern;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Compiles declared SQL value parameters without interpreting SQL literals or comments. */
public final class SQLBindings {
    private static final Pattern DECLARATION = Pattern.compile("#bind \"([A-Za-z][A-Za-z0-9_]*);([A-Za-z_]+)\"");
    private static final int MAX_LIST_SIZE = 1000;
    private static final ObjectMapper PROMPT_JSON = new ObjectMapper()
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

    public enum Type {
        STRING, LONG, INTEGER, BOOLEAN, DECIMAL, TIMESTAMP, DATE, TIME, STRING_LIST, LONG_LIST, FRAGMENT;

        Object convert(final String name, final Object value) throws IOException {
            if (value == null) {
                return null;
            }
            try {
                final var text = value.toString();
                return switch (this) {
                case STRING -> text;
                case LONG -> Long.valueOf(text.trim());
                case INTEGER -> Integer.valueOf(text.trim());
                case BOOLEAN -> switch (text.trim().toLowerCase(Locale.ROOT)) {
                case "true", "1" -> true;
                case "false", "0" -> false;
                default -> throw new IllegalArgumentException();
                };
                case DECIMAL -> new BigDecimal(text.trim());
                case TIMESTAMP -> value instanceof Timestamp ? value : value instanceof Instant instant
                        ? Timestamp.from(instant)
                        : value instanceof LocalDateTime local ? Timestamp.valueOf(local) : strictTimestamp(text);
                case DATE -> value instanceof Date ? value : strictDate(text);
                case TIME -> value instanceof Time ? value : strictTime(text);
                case STRING_LIST, LONG_LIST, FRAGMENT -> throw new IllegalArgumentException();
                };
            } catch (final IllegalArgumentException | DateTimeException failure) {
                throw new IOException("Invalid " + this + " SQL parameter: " + name);
            }
        }
    }

    private static void validateDateFields(final String text) {
        final int first = text.indexOf('-');
        final int second = text.indexOf('-', first + 1);
        if (first <= 0 || second <= first + 1 || second >= text.length() - 1) {
            throw new IllegalArgumentException();
        }
        LocalDate.of(Integer.parseInt(text.substring(0, first)), Integer.parseInt(text.substring(first + 1, second)),
                Integer.parseInt(text.substring(second + 1)));
    }

    private static void validateTimeFields(final String text, final boolean fractional) {
        final int first = text.indexOf(':');
        final int second = text.indexOf(':', first + 1);
        final int dot = fractional ? text.indexOf('.', second + 1) : -1;
        final int end = dot < 0 ? text.length() : dot;
        if (first <= 0 || second <= first + 1 || end <= second + 1) {
            throw new IllegalArgumentException();
        }
        LocalTime.of(Integer.parseInt(text.substring(0, first)), Integer.parseInt(text.substring(first + 1, second)),
                Integer.parseInt(text.substring(second + 1, end)));
    }

    private static Date strictDate(final String text) {
        validateDateFields(text);
        return Date.valueOf(text);
    }

    private static Time strictTime(final String text) {
        validateTimeFields(text, false);
        return Time.valueOf(text);
    }

    private static Timestamp strictTimestamp(final String text) {
        final var trimmed = text.trim();
        final int separator = trimmed.indexOf(' ');
        if (separator <= 0 || separator >= trimmed.length() - 1) {
            throw new IllegalArgumentException();
        }
        validateDateFields(trimmed.substring(0, separator));
        validateTimeFields(trimmed.substring(separator + 1), true);
        return Timestamp.valueOf(text);
    }

    /** A fragment constructed by trusted code from allowlisted SQL structure, never from input text. */
    public static final class Fragment {
        private final String sql;
        private final Map<String, Type> types;
        private final Map<String, Object> values;

        private Fragment(final String sql, final Map<String, Type> types, final Map<String, ?> values) {
            this.sql = java.util.Objects.requireNonNull(sql);
            this.types = Collections.unmodifiableMap(new LinkedHashMap<>(types));
            final Map<String, Object> copy = new LinkedHashMap<>();
            values.forEach((key, value) -> copy.put(key, snapshot(value)));
            this.values = Collections.unmodifiableMap(copy);
        }
    }

    public static Fragment fragment(final String fixedSql, final Map<String, Type> types, final Map<String, ?> values) {
        return new Fragment(fixedSql, types, values);
    }

    static Object promptedValue(final Type type, final String name, final String value) throws IOException {
        if (type != Type.STRING_LIST && type != Type.LONG_LIST) {
            return value;
        }
        try {
            final var result = new ArrayList<Object>();
            if (type == Type.LONG_LIST && !value.stripLeading().startsWith("[")) {
                final var entries = value.split(",", -1);
                if (entries.length > MAX_LIST_SIZE) {
                    throw new IllegalArgumentException();
                }
                for (final var entry : entries) {
                    result.add(Long.valueOf(entry.trim()));
                }
            } else {
                final var array = PROMPT_JSON.readTree(value);
                if (array == null || !array.isArray() || array.size() > MAX_LIST_SIZE) {
                    throw new IllegalArgumentException();
                }
                for (final var element : array) {
                    if (element.isNull()) {
                        result.add(null);
                    } else if (type == Type.STRING_LIST && element.isTextual()) {
                        result.add(element.textValue());
                    } else if (type == Type.LONG_LIST && element.isIntegralNumber() && element.canConvertToLong()) {
                        result.add(element.longValue());
                    } else {
                        throw new IllegalArgumentException();
                    }
                }
            }
            if (result.isEmpty()) {
                throw new IllegalArgumentException();
            }
            return result;
        } catch (final IOException | IllegalArgumentException failure) {
            throw new IOException("Invalid " + type + " SQL parameter: " + name);
        }
    }

    private static Object snapshot(final Object value) {
        if (value instanceof Collection<?> collection) {
            final var list = new ArrayList<>();
            for (final var element : collection)
                list.add(snapshot(element));
            return Collections.unmodifiableList(list);
        }
        if (value != null && value.getClass().isArray()) {
            final var list = new ArrayList<>();
            for (int i = 0; i < java.lang.reflect.Array.getLength(value); i++) {
                list.add(snapshot(java.lang.reflect.Array.get(value, i)));
            }
            return Collections.unmodifiableList(list);
        }
        if (value instanceof Timestamp timestamp) {
            final var copy = new Timestamp(timestamp.getTime());
            copy.setNanos(timestamp.getNanos());
            return copy;
        }
        if (value instanceof Date date)
            return new Date(date.getTime());
        if (value instanceof Time time)
            return new Time(time.getTime());
        if (value == null || value instanceof String || value instanceof Boolean || value instanceof Long
                || value instanceof Integer || value instanceof BigDecimal || value instanceof Instant
                || value instanceof LocalDateTime)
            return value;
        return value.toString();
    }

    record TypedNull(Type type) {
        int jdbcType() {
            return switch (type) {
            case STRING -> java.sql.Types.VARCHAR;
            case LONG -> java.sql.Types.BIGINT;
            case INTEGER -> java.sql.Types.INTEGER;
            case BOOLEAN -> java.sql.Types.BOOLEAN;
            case DECIMAL -> java.sql.Types.DECIMAL;
            case TIMESTAMP -> java.sql.Types.TIMESTAMP;
            case DATE -> java.sql.Types.DATE;
            case TIME -> java.sql.Types.TIME;
            default -> throw new IllegalStateException("Non-scalar SQL null");
            };
        }

        Class<?> javaType() {
            return switch (type) {
            case STRING -> String.class;
            case LONG -> Long.class;
            case INTEGER -> Integer.class;
            case BOOLEAN -> Boolean.class;
            case DECIMAL -> BigDecimal.class;
            case TIMESTAMP -> Timestamp.class;
            case DATE -> Date.class;
            case TIME -> Time.class;
            default -> throw new IllegalStateException("Non-scalar SQL null");
            };
        }
    }

    record Prepared(String sql, List<Object> parameters) {
    }

    static Prepared prepare(final String source, final Map<String, Type> declarations, final Map<String, ?> values)
            throws IOException {
        final var query = compile(source, declarations);
        final var output = new StringBuilder();
        final var arguments = new ArrayList<Object>();
        int from = 0;
        for (int n = 0; n < query.names().size(); n++) {
            final var name = query.names().get(n);
            final int marker = query.positions().get(n);
            output.append(query.sql(), from, marker);
            if (!values.containsKey(name)) {
                throw new IOException("Missing bound SQL parameter: " + name);
            }
            final var type = declarations.get(name);
            final var value = values.get(name);
            if (type == Type.FRAGMENT) {
                if (!(value instanceof Fragment fragment)) {
                    throw new IOException("Invalid FRAGMENT SQL parameter: " + name);
                }
                if (fragment.types.containsValue(Type.FRAGMENT)) {
                    throw new IOException("Nested SQL fragments are not supported");
                }
                final var nested = prepare(fragment.sql, fragment.types, fragment.values);
                output.append(nested.sql());
                arguments.addAll(nested.parameters());
            } else if (type == Type.STRING_LIST || type == Type.LONG_LIST) {
                final var snapshot = snapshot(value);
                if (!(snapshot instanceof List<?> list) || list.isEmpty() || list.size() > MAX_LIST_SIZE) {
                    throw new IOException("Invalid " + type + " SQL parameter: " + name);
                }
                final var elementType = type == Type.STRING_LIST ? Type.STRING : Type.LONG;
                for (int i = 0; i < list.size(); i++) {
                    if (i > 0)
                        output.append(',');
                    output.append('?');
                    final var converted = elementType.convert(name, list.get(i));
                    arguments.add(converted == null ? new TypedNull(elementType) : converted);
                }
            } else {
                output.append('?');
                final var converted = type.convert(name, value);
                arguments.add(converted == null ? new TypedNull(type) : converted);
            }
            from = marker + 1;
        }
        output.append(query.sql(), from, query.sql().length());
        return new Prepared(output.toString(), Collections.unmodifiableList(arguments));
    }

    record Query(String sql, List<String> names, List<Integer> positions) {
        List<Object> arguments(final Map<String, Type> declarations, final Map<String, ?> values) throws IOException {
            final var arguments = new ArrayList<Object>(names.size());
            for (final var name : names) {
                if (!values.containsKey(name)) {
                    throw new IOException("Missing bound SQL parameter: " + name);
                }
                arguments.add(declarations.get(name).convert(name, values.get(name)));
            }
            return arguments;
        }
    }

    static Map<String, Type> declarations(final String script) throws IOException {
        final Map<String, Type> result = new LinkedHashMap<>();
        for (final var line : script.split("\\R")) {
            if (!line.startsWith("#bind")) {
                continue;
            }
            final var matcher = DECLARATION.matcher(line);
            if (!matcher.matches()) {
                throw new IOException("Malformed SQL binding declaration");
            }
            final Type type;
            try {
                type = Type.valueOf(matcher.group(2).toUpperCase(Locale.ROOT));
            } catch (final IllegalArgumentException failure) {
                throw new IOException("Unknown SQL binding type: " + matcher.group(2));
            }
            if (result.putIfAbsent(matcher.group(1), type) != null) {
                throw new IOException("Duplicate SQL binding: " + matcher.group(1));
            }
        }
        return result;
    }

    static Query compile(final String source, final Map<String, Type> declarations) throws IOException {
        final var sql = new StringBuilder(source.length());
        final var names = new ArrayList<String>();
        final var positions = new ArrayList<Integer>();
        boolean terminated = false;
        for (int i = 0; i < source.length();) {
            final char c = source.charAt(i);
            final char next = i + 1 < source.length() ? source.charAt(i + 1) : '\0';
            if (Character.isWhitespace(c)) {
                sql.append(c);
                i++;
            } else if (c == '#' || c == '-' && next == '-'
                    && (i + 2 == source.length() || Character.isWhitespace(source.charAt(i + 2)))) {
                final int end = source.indexOf('\n', i);
                final int through = end < 0 ? source.length() : end;
                sql.append(source, i, through);
                i = through;
            } else if (c == '/' && next == '*') {
                final int end = source.indexOf("*/", i + 2);
                if (end < 0) {
                    throw new IOException("Unterminated SQL comment");
                }
                if (source.startsWith("/*!", i) || source.startsWith("/*M!", i)) {
                    throw new IOException("Executable comments are not supported in bound SQL");
                }
                sql.append(source, i, end + 2);
                i = end + 2;
            } else {
                if (terminated) {
                    throw new IOException("Bound SQL scripts must contain one statement");
                }
                if (c == '\'' || c == '"' || c == '`') {
                    final int start = i++;
                    boolean closed = false;
                    while (i < source.length()) {
                        final char current = source.charAt(i++);
                        if (current == '\\' && i < source.length()) {
                            i++;
                        } else if (current == c) {
                            if (i < source.length() && source.charAt(i) == c) {
                                i++;
                            } else {
                                closed = true;
                                break;
                            }
                        }
                    }
                    if (!closed) {
                        throw new IOException("Unterminated SQL quoted value");
                    }
                    sql.append(source, start, i);
                } else if (c == ':' && next == ':') {
                    sql.append("::");
                    i += 2;
                } else if (c == ':' && (Character.isLetter(next) || next == '_')) {
                    final int start = ++i;
                    while (i < source.length()
                            && (Character.isLetterOrDigit(source.charAt(i)) || source.charAt(i) == '_')) {
                        i++;
                    }
                    final var name = source.substring(start, i);
                    if (!declarations.containsKey(name)) {
                        throw new IOException("Undeclared SQL binding: " + name);
                    }
                    names.add(name);
                    positions.add(sql.length());
                    sql.append('?');
                } else if (c == '?') {
                    throw new IOException("Use declared named parameters, not positional SQL markers");
                } else {
                    if (c == ';') {
                        terminated = true;
                    }
                    sql.append(c);
                    i++;
                }
            }
        }
        return new Query(sql.toString(), names, positions);
    }

    static List<String> splitStatements(final String source) throws IOException {
        final var statements = new ArrayList<String>();
        int start = 0;
        boolean hasCode = false;
        for (int i = 0; i < source.length();) {
            final char c = source.charAt(i);
            final char next = i + 1 < source.length() ? source.charAt(i + 1) : '\0';
            if (c == '\'' || c == '"' || c == '`') {
                hasCode = true;
                final char quote = c;
                i++;
                boolean closed = false;
                while (i < source.length()) {
                    final char current = source.charAt(i++);
                    if (current == '\\' && i < source.length())
                        i++;
                    else if (current == quote) {
                        if (i < source.length() && source.charAt(i) == quote)
                            i++;
                        else {
                            closed = true;
                            break;
                        }
                    }
                }
                if (!closed)
                    throw new IOException("Unterminated SQL quoted value");
            } else if (c == '#' || c == '-' && next == '-'
                    && (i + 2 == source.length() || Character.isWhitespace(source.charAt(i + 2)))) {
                final int end = source.indexOf('\n', i);
                i = end < 0 ? source.length() : end + 1;
            } else if (c == '/' && next == '*') {
                final int end = source.indexOf("*/", i + 2);
                if (end < 0)
                    throw new IOException("Unterminated SQL comment");
                if (source.startsWith("/*!", i) || source.startsWith("/*M!", i))
                    throw new IOException("Executable comments are not supported in bound SQL");
                i = end + 2;
            } else if (c == ';') {
                final var part = source.substring(start, i).trim();
                if (hasCode)
                    statements.add(part);
                start = ++i;
                hasCode = false;
            } else {
                if (!Character.isWhitespace(c))
                    hasCode = true;
                i++;
            }
        }
        final var part = source.substring(start).trim();
        if (hasCode)
            statements.add(part);
        return statements;
    }

    static int[] chunkSelect(final String source) throws IOException {
        for (int i = 0; i < source.length();) {
            final char c = source.charAt(i);
            final char next = i + 1 < source.length() ? source.charAt(i + 1) : '\0';
            if (c == '\'' || c == '"' || c == '`') {
                i++;
                boolean closed = false;
                while (i < source.length()) {
                    final char current = source.charAt(i++);
                    if (current == '\\' && i < source.length())
                        i++;
                    else if (current == c) {
                        if (i < source.length() && source.charAt(i) == c)
                            i++;
                        else {
                            closed = true;
                            break;
                        }
                    }
                }
                if (!closed)
                    throw new IOException("Unterminated SQL quoted value");
            } else if (c == '#' || c == '-' && next == '-'
                    && (i + 2 == source.length() || Character.isWhitespace(source.charAt(i + 2)))) {
                final int end = source.indexOf('\n', i);
                i = end < 0 ? source.length() : end + 1;
            } else if (c == '/' && next == '*') {
                final int end = source.indexOf("*/", i + 2);
                if (end < 0)
                    throw new IOException("Unterminated SQL comment");
                i = end + 2;
            } else if ((c == 'I' || c == 'i') && (next == 'N' || next == 'n')
                    && (i == 0 || !Character.isJavaIdentifierPart(source.charAt(i - 1)))
                    && (i + 2 == source.length() || !Character.isJavaIdentifierPart(source.charAt(i + 2)))) {
                int open = i + 2;
                while (open < source.length() && Character.isWhitespace(source.charAt(open)))
                    open++;
                if (open < source.length() && source.charAt(open) == '(') {
                    int select = open + 1;
                    while (select < source.length() && Character.isWhitespace(source.charAt(select)))
                        select++;
                    if (source.regionMatches(true, select, "SELECT", 0, 6) && (select + 6 == source.length()
                            || !Character.isJavaIdentifierPart(source.charAt(select + 6)))) {
                        return new int[] { i + 2, open };
                    }
                }
                i += 2;
            } else {
                i++;
            }
        }
        throw new IOException("Malformed SQL CHUNK request");
    }

    private SQLBindings() {
    }
}
