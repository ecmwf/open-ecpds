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
    private static final int CACHE_LIMIT = 4096;
    /**
     * Resolution is a pure function of the parsed rules and the decoded context, and an archive holds few distinct
     * parameter contexts, so successful and failed outcomes are memoized in a bounded least-recently-used cache.
     */
    private static final Map<Map<String, Object>, Object> CACHE = Collections
            .synchronizedMap(new java.util.LinkedHashMap<>(256, 0.75f, true) {
                private static final long serialVersionUID = 1L;

                @Override
                protected boolean removeEldestEntry(final Map.Entry<Map<String, Object>, Object> eldest) {
                    return size() > CACHE_LIMIT;
                }
            });

    /** A memoized failure: the kind and message are replayed without keeping a stack trace alive. */
    private record Failure(GribException.Kind kind, String message) {
    }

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
        return resolve(header, id, product, grid, null);
    }

    /**
     * Resolves the shortName. {@code wave} holds the eleven wave-period-interval octets (octets 12-22) of product
     * definition template 4.104, which the caller has removed from {@code product} so that it has the layout of
     * template 4.1; it is null for every other product, for which the wave predicates are absent.
     */
    static String resolve(byte[] header, byte[] id, byte[] product, byte[] grid, byte[] wave) throws IOException {
        int template = (int) number(product, 7, 2);
        if (template != 0 && template != 1 && template != 5 && template != 8 && template != 9 && template != 11)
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
        if (template == 8 || template == 9 || template == 11) {
            // Template 4.9 is template 4.8 preceded by the 13 octets of the probability definition.
            int extra = template == 11 ? 3 : template == 9 ? 13 : 0;
            context.put("typeOfStatisticalProcessing", number(product, 46 + extra, 1));
            context.put("indicatorOfUnitForTimeRange", number(product, 48 + extra, 1));
            context.put("lengthOfTimeRange", number(product, 49 + extra, 4));
        } else {
            context.put("typeOfStatisticalProcessing", ABSENT);
            context.put("indicatorOfUnitForTimeRange", ABSENT);
            context.put("lengthOfTimeRange", ABSENT);
        }
        context.put("gridDefinitionTemplateNumber", number(grid, 12, 2));
        if (template == 5 || template == 9) {
            // Probability forecast: probability type, then lower and upper limits (scale factor and scaled value).
            context.put("probabilityType", number(product, 36, 1));
            context.put("scaleFactorOfLowerLimit", scale(product, 37));
            context.put("scaledValueOfLowerLimit", signedScaled(product, 38));
            context.put("scaleFactorOfUpperLimit", scale(product, 42));
            context.put("scaledValueOfUpperLimit", signedScaled(product, 43));
        } else {
            context.put("probabilityType", ABSENT);
            context.put("scaledValueOfLowerLimit", ABSENT);
            context.put("scaleFactorOfLowerLimit", ABSENT);
            context.put("scaledValueOfUpperLimit", ABSENT);
            context.put("scaleFactorOfUpperLimit", ABSENT);
        }
        context.put("typeOfRelationToReferenceDataset", ABSENT);
        context.put("numberOfAdditionalParametersForReferencePeriod", ABSENT);
        if (wave != null && wave.length == 11) {
            context.put("typeOfWavePeriodInterval", number(wave, 0, 1));
            context.put("scaleFactorOfLowerWavePeriodLimit", scale(wave, 1));
            context.put("scaledValueOfLowerWavePeriodLimit", scaled(wave, 2));
            context.put("scaleFactorOfUpperWavePeriodLimit", scale(wave, 6));
            context.put("scaledValueOfUpperWavePeriodLimit", scaled(wave, 7));
        } else {
            context.put("typeOfWavePeriodInterval", ABSENT);
            context.put("scaleFactorOfLowerWavePeriodLimit", ABSENT);
            context.put("scaledValueOfLowerWavePeriodLimit", ABSENT);
            context.put("scaleFactorOfUpperWavePeriodLimit", ABSENT);
            context.put("scaledValueOfUpperWavePeriodLimit", ABSENT);
        }
        Object cached = CACHE.get(context);
        if (cached instanceof String name)
            return name;
        if (cached instanceof Failure failure)
            throw new GribException(failure.kind(), failure.message());
        try {
            Tables loaded = tables();
            String value = evaluate(loaded.primary(), context);
            if (value == null)
                value = evaluate(loaded.legacy(), context);
            if (value == null || value.equals("unknown") || !value.matches("[A-Za-z0-9_.-]+"))
                throw unsupported("Uncharacterized parameter concept");
            CACHE.put(context, value);
            return value;
        } catch (GribException failure) {
            if (failure.kind() == GribException.Kind.UNSUPPORTED)
                CACHE.put(context, new Failure(failure.kind(), failure.getMessage()));
            throw failure;
        }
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

    /**
     * GRIB2 signed integers are sign-and-magnitude; the probability limits can be negative (e.g. -2 standard
     * deviations).
     */
    private static Object signedScaled(byte[] bytes, int offset) throws IOException {
        long encoded = number(bytes, offset, 4);
        return encoded == 0xffffffffL ? MISSING : (encoded & 0x80000000L) == 0 ? encoded : -(encoded & 0x7fffffffL);
    }

    private static GribException unsupported(String message) {
        return new GribException(GribException.Kind.UNSUPPORTED, message);
    }
}
