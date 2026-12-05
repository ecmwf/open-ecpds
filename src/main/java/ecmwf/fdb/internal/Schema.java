// SPDX-License-Identifier: Apache-2.0
package ecmwf.fdb.internal;

import ecmwf.fdb.FdbException;
import ecmwf.fdb.Key;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Locale;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

/** Decodes the reference schema; explicit-key partitioning is not full native-client type canonicalization. */
public record Schema(Map<String, String> types, String path, List<Rule> rules) {
    public record Predicate(String keyword, String matcher, List<String> arguments) {
    }

    public record Rule(Map<String, String> types, long line, List<Predicate> predicates, List<Rule> children) {
    }

    public record Parts(Key database, Key index, Key datum) {
    }

    public static Schema read(byte[] bytes) throws IOException {
        Wire.Reader in = new Wire.Reader(bytes);
        in.object("Schema");
        Map<String, String> types = registry(in);
        String path = in.string();
        int count = in.count();
        List<Rule> rules = new ArrayList<>();
        for (int i = 0; i < count; i++)
            rules.add(rule(in, 0));
        in.endObject();
        in.finish();
        return new Schema(types, path, List.copyOf(rules));
    }

    private static Map<String, String> registry(Wire.Reader in) throws IOException {
        Map<String, String> result = new LinkedHashMap<>();
        int count = in.count();
        for (int i = 0; i < count; i++) {
            if (result.put(in.string(), in.string()) != null)
                throw Wire.protocol("Duplicate schema type");
        }
        return Map.copyOf(result);
    }

    private static Rule rule(Wire.Reader in, int depth) throws IOException {
        if (depth > 2)
            throw Wire.protocol("Schema nesting exceeds database/index/datum");
        Map<String, String> types = registry(in);
        long line = in.size();
        int count = in.count();
        List<Predicate> predicates = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            in.object("Predicate");
            String keyword = in.string();
            String matcher = in.object();
            List<String> args = new ArrayList<>();
            switch (matcher) {
            case "MatchAlways" -> {
            }
            case "MatchValue" -> args.add(in.string());
            case "MatchAny", "MatchOptional", "MatchHidden", "ExcludeAll" -> {
                int values = in.count();
                for (int j = 0; j < values; j++)
                    args.add(in.string());
            }
            default -> throw new FdbException(FdbException.Kind.UNSUPPORTED, "Unknown schema matcher: " + matcher);
            }
            in.endObject();
            in.endObject();
            predicates.add(new Predicate(keyword, matcher, List.copyOf(args)));
        }
        int countChildren = in.count();
        if ((depth == 1 && countChildren != 1) || (depth == 2 && countChildren != 0)) {
            throw Wire.protocol("Unexpected schema rule hierarchy");
        }
        List<Rule> children = new ArrayList<>();
        for (int i = 0; i < countChildren; i++)
            children.add(rule(in, depth + 1));
        return new Rule(types, line, List.copyOf(predicates), List.copyOf(children));
    }

    public Parts partition(Key full) throws IOException {
        List<Parts> matches = new ArrayList<>();
        for (Rule db : rules) {
            Key dbKey = match(db, full);
            if (dbKey == null)
                continue;
            for (Rule index : db.children) {
                Key indexKey = match(index, full);
                Key datumKey = match(index.children.get(0), full);
                if (indexKey == null || datumKey == null)
                    continue;
                Set<String> names = new java.util.HashSet<>(dbKey.values().keySet());
                names.addAll(indexKey.values().keySet());
                names.addAll(datumKey.values().keySet());
                names.removeIf(name -> !full.values().containsKey(name));
                if (!names.equals(full.values().keySet()))
                    continue;
                Map<String, String> inherited = new LinkedHashMap<>(types);
                inherited.putAll(db.types);
                inherited.putAll(index.types);
                inherited.putAll(index.children.get(0).types);
                for (String name : full.values().keySet()) {
                    if (!Set.of("Default", "Param", "Step", "Date", "Time", "Double", "Expver")
                            .contains(inherited.getOrDefault(name, "Default"))) {
                        throw new FdbException(FdbException.Kind.UNSUPPORTED,
                                "Archive schema type is outside the characterized explicit-key subset");
                    }
                }
                matches.add(new Parts(dbKey, indexKey, datumKey));
            }
        }
        if (matches.size() != 1) {
            throw new FdbException(FdbException.Kind.VALIDATION,
                    "Archive key must match exactly one complete schema path");
        }
        return matches.get(0);
    }

    /** Canonicalizes derived metadata only; text request expansion remains a separate contract. */
    public Key canonicalize(Key metadata) throws IOException {
        List<Key> candidates = new ArrayList<>();
        for (Rule db : rules) {
            for (Rule index : db.children) {
                Rule datum = index.children.get(0);
                Map<String, String> inherited = new LinkedHashMap<>(types);
                inherited.putAll(db.types);
                inherited.putAll(index.types);
                inherited.putAll(datum.types);
                Map<String, String> values = new LinkedHashMap<>();
                for (var entry : metadata.values().entrySet()) {
                    values.put(entry.getKey(),
                            canonical(inherited.getOrDefault(entry.getKey(), "Default"), entry.getValue()));
                }
                Key key = new Key(values);
                Key a = match(db, key), b = match(index, key), c = match(datum, key);
                if (a == null || b == null || c == null)
                    continue;
                Set<String> names = new java.util.HashSet<>(a.values().keySet());
                names.addAll(b.values().keySet());
                names.addAll(c.values().keySet());
                if (!names.containsAll(key.values().keySet()))
                    continue;
                candidates.add(key);
            }
        }
        if (candidates.size() != 1) {
            throw new FdbException(FdbException.Kind.VALIDATION,
                    "Derived GRIB metadata must match exactly one complete schema path");
        }
        return candidates.get(0);
    }

    private static String canonical(String type, String value) throws IOException {
        try {
            return switch (type) {
            case "Default" -> value.toLowerCase(Locale.ROOT);
            case "Expver" -> {
                String v = value.strip().toLowerCase(Locale.ROOT);
                if (!v.matches("[a-z0-9]{1,4}"))
                    throw new IllegalArgumentException();
                yield "0".repeat(4 - v.length()) + v;
            }
            case "Date" -> {
                if (!value.matches("[0-9]{8}"))
                    throw new IllegalArgumentException();
                LocalDate.parse(value, DateTimeFormatter.BASIC_ISO_DATE);
                yield value;
            }
            case "Time" -> {
                if (!value.matches("[0-9]{4}"))
                    throw new IllegalArgumentException();
                LocalTime.of(Integer.parseInt(value.substring(0, 2)), Integer.parseInt(value.substring(2)));
                yield value;
            }
            case "Double" -> NativeTypes.number(value);
            case "Param" -> {
                if (!value.matches("[0-9]{1,9}"))
                    throw new IllegalArgumentException();
                yield Integer.toString(Integer.parseInt(value));
            }
            case "Step" -> NativeTypes.step(value);
            default -> throw new FdbException(FdbException.Kind.UNSUPPORTED,
                    "Uncharacterized GRIB archive schema type: " + type);
            };
        } catch (IllegalArgumentException | java.time.DateTimeException ex) {
            throw new FdbException(FdbException.Kind.VALIDATION, "Invalid derived metadata for schema type " + type,
                    ex);
        }
    }

    private static Key match(Rule rule, Key full) throws IOException {
        Map<String, String> values = new LinkedHashMap<>();
        for (Predicate predicate : rule.predicates) {
            String value = full.values().get(predicate.keyword);
            switch (predicate.matcher) {
            case "MatchHidden", "ExcludeAll" -> throw new FdbException(FdbException.Kind.UNSUPPORTED,
                    "Hidden/default/exclusion key semantics are not yet implemented for archive");
            case "MatchOptional" -> {
                if (value == null)
                    value = "";
            }
            case "MatchValue" -> {
                if (value == null || !value.equals(predicate.arguments.get(0)))
                    return null;
            }
            case "MatchAny" -> {
                if (value == null || !predicate.arguments.contains(value))
                    return null;
            }
            case "MatchAlways" -> {
                if (value == null || value.isEmpty())
                    return null;
            }
            default -> throw Wire.protocol("Unknown archive matcher");
            }
            values.put(predicate.keyword, value);
        }
        return new Key(values);
    }
}
