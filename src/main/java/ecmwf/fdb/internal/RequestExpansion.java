// SPDX-License-Identifier: Apache-2.0
package ecmwf.fdb.internal;

import ecmwf.fdb.Request;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Bounded, opt-in expansion of the characterized selection syntax. */
public final class RequestExpansion {
    private static final int LIMIT = 10_000;
    private static final Map<String, Set<String>> ENUMS = Map.of("class", Set.of("ea", "od", "e6", "mc", "d1", "cr"),
            "stream", Set.of("oper", "enfo", "enda", "scda", "efhs", "clte"), "type",
            Set.of("fc", "an", "pf", "cf", "em", "ep", "efi", "es", "cd"), "levtype",
            Set.of("sfc", "pl", "ml", "hl", "pt", "o2d"), "domain", Set.of("g"));
    private static final Set<String> METADATA = Set.of("chem", "quantile", "timespan", "dataset", "activity",
            "experiment", "generation", "model", "realization", "resolution");
    private static final Map<String, String> PARAMETERS = Map.of("2t", "167", "t", "130", "u", "131", "v", "132", "10u",
            "165", "10v", "166", "100u", "228246", "100v", "228247");

    private RequestExpansion() {
    }

    public static Request parse(String text) {
        if (text == null || text.isBlank() || text.length() > 65_536)
            throw invalid();
        Map<String, List<String>> values = new LinkedHashMap<>();
        Map<String, List<String>> parsed = new LinkedHashMap<>();
        String[] clauses = text.split(",", -1);
        if (clauses.length > 32)
            throw invalid();
        for (String clause : clauses) {
            String[] pair = clause.split("=", -1);
            if (pair.length != 2)
                throw invalid();
            String name = pair[0].strip().toLowerCase(Locale.ROOT);
            name = switch (name) {
            case "level" -> "levelist";
            case "parameter" -> "param";
            default -> name;
            };
            if (!ENUMS.containsKey(name)
                    && !Set.of("date", "time", "step", "number", "levelist", "expver", "param").contains(name)
                    && !METADATA.contains(name)) {
                throw invalid();
            }
            List<String> tokens = new ArrayList<>();
            for (String token : pair[1].split("/", -1)) {
                token = token.strip();
                if (token.length() >= 2 && (token.startsWith("\"") && token.endsWith("\"")
                        || token.startsWith("'") && token.endsWith("'"))) {
                    token = token.substring(1, token.length() - 1);
                }
                if (token.length() > 64 || !token.matches("[a-zA-Z0-9_.:+-]+"))
                    throw invalid();
                tokens.add(token);
            }
            parsed.put(name, tokens);
        }
        for (var entry : parsed.entrySet()) {
            String name = entry.getKey();
            List<String> tokens = entry.getValue();
            List<String> expanded = new ArrayList<>();
            for (int i = 0; i < tokens.size(); i++) {
                String first = tokens.get(i);
                if (i + 1 < tokens.size() && tokens.get(i + 1).equalsIgnoreCase("to")) {
                    if (i + 2 >= tokens.size())
                        throw invalid();
                    String last = tokens.get(i + 2);
                    i += 2;
                    String by = null;
                    if (i + 1 < tokens.size() && tokens.get(i + 1).equalsIgnoreCase("by")) {
                        if (i + 2 >= tokens.size())
                            throw invalid();
                        by = tokens.get(i + 2);
                        i += 2;
                    }
                    range(name, first, last, by, expanded);
                } else {
                    add(expanded, canonical(name, first));
                }
            }
            if ((name.equals("expver") || ENUMS.containsKey(name)) && expanded.size() != 1)
                throw invalid();
            values.put(name, List.copyOf(expanded));
        }
        long product = 1;
        int total = 0;
        for (List<String> choices : values.values()) {
            total += choices.size();
            product = Math.multiplyExact(product, choices.size());
            if (total > LIMIT || product > 1_000_000)
                throw invalid();
        }
        return new Request(values);
    }

    private static String canonical(String name, String value) {
        String lower = value.toLowerCase(Locale.ROOT);
        if (METADATA.contains(name))
            return lower;
        if (ENUMS.containsKey(name)) {
            if (name.equals("type") && lower.equals("forecast"))
                lower = "fc";
            if (name.equals("levtype") && lower.equals("surface"))
                lower = "sfc";
            if (!ENUMS.get(name).contains(lower))
                throw invalid();
            return lower;
        }
        return switch (name) {
        case "expver" -> {
            if (!value.matches("[a-zA-Z0-9]{1,4}"))
                throw invalid();
            yield "0".repeat(4 - value.length()) + value;
        }
        case "date" -> date(value).format(DateTimeFormatter.BASIC_ISO_DATE);
        case "time" -> time(value).format(DateTimeFormatter.ofPattern("HHmm", Locale.ROOT));
        case "step" -> NativeTypes.step(value);
        case "number" -> Long.toString(integer(value));
        case "levelist" -> {
            if (!value.matches("(?:[0-9]{1,5}(?:\\.[0-9]{1,16})?|\\.[0-9]{1,16})"))
                throw invalid();
            String level = value.replaceFirst("^0+", "");
            if (level.contains("."))
                level = level.replaceFirst("0+$", "").replaceFirst("\\.$", "");
            yield level.isEmpty() ? "0" : level;
        }
        case "param" -> {
            String parameter = PARAMETERS.get(lower);
            if (parameter == null) {
                parameter = value.endsWith(".128") ? value.substring(0, value.length() - 4) : value;
                if (!parameter.matches("[0-9]{1,6}") || Long.parseLong(parameter) == 0)
                    throw invalid();
                parameter = Long.toString(Long.parseLong(parameter));
            }
            yield parameter;
        }
        default -> throw invalid();
        };
    }

    private static void range(String name, String first, String last, String by, List<String> output) {
        long start, end, increment;
        switch (name) {
        case "date" -> {
            start = date(first).toEpochDay();
            end = date(last).toEpochDay();
            increment = by == null ? 1 : integer(by);
        }
        case "time" -> {
            start = time(first).toSecondOfDay();
            end = time(last).toSecondOfDay();
            increment = by == null ? 21600 : time(by).toSecondOfDay();
        }
        case "step" -> {
            start = NativeTypes.duration(first.toLowerCase(Locale.ROOT));
            end = NativeTypes.duration(last.toLowerCase(Locale.ROOT));
            boolean negative = by != null && by.startsWith("-");
            if (negative && start <= end)
                throw invalid();
            increment = by == null ? 43200
                    : NativeTypes.duration((negative ? by.substring(1) : by).toLowerCase(Locale.ROOT));
        }
        case "number", "levelist" -> {
            start = integer(first);
            end = integer(last);
            increment = by == null ? 1 : integer(by);
        }
        default -> throw invalid();
        }
        if (increment <= 0)
            throw invalid();
        long count = Math.abs(end - start) / increment + 1;
        if (count > LIMIT - output.size())
            throw invalid();
        for (long i = 0; i < count; i++) {
            long value = start + (start <= end ? 1 : -1) * i * increment;
            add(output, switch (name) {
            case "date" -> LocalDate.ofEpochDay(value).format(DateTimeFormatter.BASIC_ISO_DATE);
            case "time" -> LocalTime.ofSecondOfDay(value).format(DateTimeFormatter.ofPattern("HHmm", Locale.ROOT));
            case "step" -> NativeTypes.duration(value);
            default -> Long.toString(value);
            });
        }
    }

    private static long integer(String value) {
        if (!value.matches("[0-9]{1,5}"))
            throw invalid();
        return Long.parseLong(value);
    }

    private static LocalDate date(String value) {
        if (value.matches("[0-9]{8}"))
            return LocalDate.parse(value, DateTimeFormatter.BASIC_ISO_DATE);
        if (value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}"))
            return LocalDate.parse(value);
        throw invalid();
    }

    private static LocalTime time(String value) {
        if (value.matches("[0-9]{1,2}:[0-9]{2}")) {
            String[] parts = value.split(":");
            return LocalTime.of(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]));
        }
        if (!value.matches("[0-9]{1,4}"))
            throw invalid();
        int number = Integer.parseInt(value);
        return value.length() <= 2 ? LocalTime.of(number, 0) : LocalTime.of(number / 100, number % 100);
    }

    private static void add(List<String> values, String value) {
        if (values.size() == LIMIT)
            throw invalid();
        values.add(value);
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Invalid, unsupported or excessive FDB request expansion");
    }
}
