// SPDX-License-Identifier: Apache-2.0
package ecmwf.common.grib;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * ecCodes 2.50.2 pre-MTG2 GRIB2 shortName concepts for the writer's characterized vertical and surface profiles. The
 * complete local and master files are evaluated; undecoded predicates are never assumed to match or not match.
 */
final class GribShortNameConcept {
    private static final String ROOT = "eccodes-2.50.2/grib2/";
    private static final Pattern START = Pattern.compile("'([^']+)'\\s*=\\s*\\{");
    private static final Pattern ASSIGNMENT = Pattern.compile("([A-Za-z][A-Za-z0-9_]*)\\s*=\\s*([^;]+);");
    private static final Pattern INTEGER = Pattern.compile("-?\\d+");
    private static final Pattern ARRAY = Pattern.compile("\\[\\s*-?\\d+(?:\\s*,\\s*-?\\d+)*\\s*\\]");
    static final Object MISSING = new Object();
    static final Object ABSENT = new Object();
    private static final Object UNKNOWN = new Object();
    private static volatile Tables tables;
    private static volatile List<Rule> grib1;

    record Condition(String key, Object value, int weight) {
    }

    record Rule(String name, List<Condition> conditions, int weight) {
    }

    private record Tables(List<Rule> primary, List<Rule> legacy) {
    }

    private record Candidate(Rule rule, int order) {
    }

    private GribShortNameConcept() {
    }

    static String resolveGrib1(byte[] pds) throws IOException {
        List<Rule> rules = grib1;
        if (rules == null) {
            synchronized (GribShortNameConcept.class) {
                rules = grib1;
                if (rules == null) {
                    rules = readResource("eccodes-2.50.2/grib1/shortName.def");
                    Collections.reverse(rules);
                    grib1 = rules = List.copyOf(rules);
                }
            }
        }
        Map<String, Object> context = Map.of("centre", number(pds, 4, 1), "table2Version", number(pds, 3, 1),
                "indicatorOfParameter", number(pds, 8, 1), "indicatorOfTypeOfLevel", number(pds, 9, 1), "level",
                number(pds, 10, 2), "localDefinitionNumber", number(pds, 40, 1), "marsClass", number(pds, 41, 1),
                "marsType", number(pds, 42, 1), "marsStream", number(pds, 43, 2));
        String value = evaluate(rules, context);
        if (value == null || value.equals("unknown") || !value.matches("[A-Za-z0-9_.-]+"))
            throw unsupported("Uncharacterized GRIB1 parameter concept");
        return value;
    }

    static String resolve(byte[] header, byte[] id, byte[] product, byte[] grid) throws IOException {
        int template = (int) number(product, 7, 2);
        if (template != 0 && template != 1 && template != 8 && template != 11)
            throw unsupported("Unsupported concept product template");
        Map<String, Object> context = new HashMap<>();
        context.put("discipline", number(header, 6, 1));
        context.put("parameterCategory", number(product, 9, 1));
        context.put("parameterNumber", number(product, 10, 1));
        context.put("localTablesVersion", number(id, 10, 1));
        context.put("typeOfGeneratingProcess", number(product, 11, 1));
        context.put("typeOfFirstFixedSurface", number(product, 22, 1));
        context.put("scaleFactorOfFirstFixedSurface", scale(product, 23));
        context.put("scaledValueOfFirstFixedSurface", scaled(product, 24));
        context.put("typeOfSecondFixedSurface", number(product, 28, 1));
        context.put("scaleFactorOfSecondFixedSurface", scale(product, 29));
        context.put("scaledValueOfSecondFixedSurface", scaled(product, 30));
        if (template == 8 || template == 11) {
            int extra = template == 11 ? 3 : 0;
            context.put("typeOfStatisticalProcessing", number(product, 46 + extra, 1));
            context.put("indicatorOfUnitForTimeRange", number(product, 48 + extra, 1));
            context.put("lengthOfTimeRange", number(product, 49 + extra, 4));
        } else {
            context.put("typeOfStatisticalProcessing", ABSENT);
            context.put("indicatorOfUnitForTimeRange", ABSENT);
            context.put("lengthOfTimeRange", ABSENT);
        }
        context.put("gridDefinitionTemplateNumber", number(grid, 12, 2));
        context.put("probabilityType", ABSENT);
        context.put("scaledValueOfLowerLimit", ABSENT);
        context.put("scaleFactorOfLowerLimit", ABSENT);
        context.put("scaledValueOfUpperLimit", ABSENT);
        context.put("scaleFactorOfUpperLimit", ABSENT);
        context.put("typeOfRelationToReferenceDataset", ABSENT);
        context.put("numberOfAdditionalParametersForReferencePeriod", ABSENT);
        Tables loaded = tables();
        String value = evaluate(loaded.primary(), context);
        if (value == null)
            value = evaluate(loaded.legacy(), context);
        if (value == null || value.equals("unknown") || !value.matches("[A-Za-z0-9_.-]+"))
            throw unsupported("Uncharacterized parameter concept");
        return value;
    }

    static String evaluate(List<Rule> rules, Map<String, Object> context) throws IOException {
        Candidate best = null;
        List<Candidate> uncertain = new ArrayList<>();
        for (int order = 0; order < rules.size(); order++) {
            Rule rule = rules.get(order);
            boolean unknown = false, mismatch = false;
            for (Condition condition : rule.conditions()) {
                Object value = context.getOrDefault(condition.key(), UNKNOWN);
                if (value == UNKNOWN) {
                    unknown = true;
                } else if (value == ABSENT || !matches(condition.value(), value)) {
                    mismatch = true;
                    break;
                }
            }
            if (mismatch)
                continue;
            Candidate candidate = new Candidate(rule, order);
            if (unknown)
                uncertain.add(candidate);
            else if (best == null || rule.weight() >= best.rule().weight())
                best = candidate;
        }
        for (Candidate candidate : uncertain) {
            if ((best == null || candidate.rule().weight() > best.rule().weight()
                    || candidate.rule().weight() == best.rule().weight() && candidate.order() > best.order())
                    && (best == null || !candidate.rule().name().equals(best.rule().name())))
                throw unsupported(
                        "Unresolved competing ecCodes shortName predicate for " + candidate.rule().name() + ": "
                                + candidate.rule().conditions().stream()
                                        .filter(condition -> !context.containsKey(condition.key())).map(Condition::key)
                                        .toList());
        }
        return best == null ? null : best.rule().name();
    }

    private static boolean matches(Object expected, Object actual) {
        if (expected instanceof List<?> && actual instanceof Long)
            return expected.equals(List.of(actual));
        return expected.equals(actual);
    }

    private static Tables tables() throws IOException {
        Tables result = tables;
        if (result == null) {
            synchronized (GribShortNameConcept.class) {
                result = tables;
                if (result == null) {
                    result = new Tables(combined("shortName.lte33.def"), combined("shortName.legacy.def"));
                    tables = result;
                }
            }
        }
        return result;
    }

    private static List<Rule> combined(String filename) throws IOException {
        List<Rule> local = read("localConcepts/ecmf/" + filename);
        List<Rule> master = read(filename);
        // griby.y prepends each parsed rule; action/Concept.cc appends master to local.
        Collections.reverse(local);
        Collections.reverse(master);
        local.addAll(master);
        return List.copyOf(local);
    }

    private static List<Rule> read(String filename) throws IOException {
        return readResource(ROOT + filename);
    }

    private static List<Rule> readResource(String filename) throws IOException {
        return parse(GribDefinitions.open(filename));
    }

    static void validate(byte[] bytes) throws IOException {
        parse(new java.io.ByteArrayInputStream(bytes));
    }

    private static List<Rule> parse(InputStream input) throws IOException {
        List<Rule> rules = new ArrayList<>();
        try (var reader = new BufferedReader(new InputStreamReader(input, StandardCharsets.UTF_8))) {
            String name = null, line;
            List<Condition> conditions = null;
            int weight = 0;
            while ((line = reader.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty() || line.startsWith("#"))
                    continue;
                Matcher start = START.matcher(line), assignment = ASSIGNMENT.matcher(line);
                if (name == null && start.matches()) {
                    name = start.group(1);
                    conditions = new ArrayList<>();
                    weight = 0;
                } else if (name != null && line.equals("}") && !conditions.isEmpty()) {
                    if (rules.size() == 20_000)
                        throw unsupported("ecCodes concept rule bound exceeded");
                    rules.add(new Rule(name, List.copyOf(conditions), weight));
                    name = null;
                } else if (name != null && assignment.matches()) {
                    String raw = assignment.group(2).trim();
                    Object value;
                    int count = 1;
                    if (INTEGER.matcher(raw).matches()) {
                        try {
                            value = Long.parseLong(raw);
                        } catch (NumberFormatException ex) {
                            throw unsupported("Invalid ecCodes concept integer");
                        }
                    } else if (raw.equals("missing()")) {
                        value = MISSING;
                    } else if (ARRAY.matcher(raw).matches()) {
                        String[] parts = raw.substring(1, raw.length() - 1).split(",");
                        if (parts.length > 1024)
                            throw unsupported("ecCodes concept array bound exceeded");
                        List<Long> values = new ArrayList<>();
                        try {
                            for (String part : parts)
                                values.add(Long.parseLong(part.trim()));
                        } catch (NumberFormatException ex) {
                            throw unsupported("Invalid ecCodes concept array");
                        }
                        value = List.copyOf(values);
                        count = values.size();
                    } else {
                        throw unsupported("Unsupported ecCodes concept expression");
                    }
                    for (Condition condition : conditions)
                        if (condition.key().equals(assignment.group(1)))
                            throw unsupported("Duplicate ecCodes concept predicate");
                    if (conditions.size() == 64)
                        throw unsupported("ecCodes concept predicate bound exceeded");
                    conditions.add(new Condition(assignment.group(1), value, count));
                    weight += count;
                } else {
                    throw unsupported("Invalid ecCodes concept definition");
                }
            }
            if (name != null || rules.isEmpty())
                throw unsupported("Incomplete ecCodes concept definition");
        }
        return rules;
    }

    private static long number(byte[] bytes, int offset, int width) throws IOException {
        if (offset < 0 || width < 1 || offset > bytes.length - width)
            throw unsupported("Incomplete concept context");
        long result = 0;
        for (int i = 0; i < width; i++)
            result = (result << 8) | Byte.toUnsignedInt(bytes[offset + i]);
        return result;
    }

    private static Object scale(byte[] bytes, int offset) throws IOException {
        long encoded = number(bytes, offset, 1);
        return encoded == 255 ? MISSING : (encoded & 0x80) == 0 ? encoded : -(encoded & 0x7f);
    }

    private static Object scaled(byte[] bytes, int offset) throws IOException {
        long encoded = number(bytes, offset, 4);
        return encoded == 0xffffffffL ? MISSING : encoded;
    }

    private static GribException unsupported(String message) {
        return new GribException(GribException.Kind.UNSUPPORTED, message);
    }
}
