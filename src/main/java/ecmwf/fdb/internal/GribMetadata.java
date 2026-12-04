// SPDX-License-Identifier: Apache-2.0
package ecmwf.fdb.internal;

import ecmwf.fdb.FdbException;
import ecmwf.fdb.Key;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/** Fail-closed ECMWF subset, characterized against the pinned ecCodes/metkit definitions. */
public final class GribMetadata {
    private static final Properties LABELS = labels();
    private final Map<String, String> values = new LinkedHashMap<>();

    private GribMetadata() {
    }

    public static Key read(byte[] bytes) throws IOException {
        GribMetadata decoder = new GribMetadata();
        if (u(bytes, 7) == 1)
            decoder.grib1(bytes);
        else
            decoder.grib2(bytes);
        return new Key(decoder.values);
    }

    private static Properties labels() {
        Properties result = new Properties();
        try (var input = GribMetadata.class.getResourceAsStream("/ecmwf/fdb/ecmwf-tables.properties")) {
            if (input == null)
                throw new IOException("Missing ECMWF label tables");
            result.load(input);
            return result;
        } catch (IOException ex) {
            throw new ExceptionInInitializerError(ex);
        }
    }

    private void label(String name, long code) throws IOException {
        String label = LABELS.getProperty(name + "." + code);
        if (label == null)
            throw unsupported("Unknown ECMWF " + name + " code");
        put(name, label);
    }

    private void put(String name, Object value) {
        values.put(name, value.toString().toLowerCase(Locale.ROOT));
    }

    private LocalDateTime date(int year, int month, int day, int hour, int minute, int second) throws IOException {
        try {
            LocalDateTime result = LocalDateTime.of(year, month, day, hour, minute, second);
            if (second != 0)
                throw unsupported("Sub-minute reference times are not supported");
            put("date", String.format(Locale.ROOT, "%04d%02d%02d", year, month, day));
            put("time", String.format(Locale.ROOT, "%02d%02d", hour, minute));
            return result;
        } catch (DateTimeException ex) {
            throw invalid("Invalid GRIB reference date/time");
        }
    }

    private void labeling(byte[] section, int offset, int width) throws IOException {
        label("class", number(section, offset, width));
        label("type", number(section, offset + width, width));
        label("stream", number(section, offset + 2 * width, 2));
        String expver = new String(section, offset + 2 * width + 2, 4, StandardCharsets.US_ASCII);
        if (!expver.matches("[A-Za-z0-9]{4}"))
            throw invalid("Invalid ECMWF experiment version");
        put("expver", expver);
        if (!Set.of("oper/an", "oper/fc", "enda/an", "enfo/ep", "efhs/cd", "enfo/pf", "enfo/cf", "clte/fc")
                .contains(values.get("stream") + "/" + values.get("type"))) {
            throw unsupported("Uncharacterized ECMWF stream/type metadata aliases");
        }
    }

    private void grib1(byte[] bytes) throws IOException {
        int end = bytes.length - 4;
        int n = (int) number(bytes, 8, 3);
        if (n < 52 || n > end - 8)
            throw invalid("Invalid GRIB1 product section length");
        byte[] p = Arrays.copyOfRange(bytes, 8, 8 + n);
        if (u(p, 4) != 98 || u(p, 25) != 0)
            throw unsupported("Only ECMWF GRIB1 centre/subcentre 98/0 is supported");
        int local = u(p, 40);
        if (!Set.of(1, 5, 19).contains(local))
            throw unsupported("Unsupported GRIB1 local definition");
        if (n != switch (local) {
        case 1 -> 52;
        case 5 -> 58;
        default -> 80;
        }) {
            throw unsupported("Uncharacterized GRIB1 local definition length");
        }
        labeling(p, 41, 1);
        if (!Set.of("ea", "od").contains(values.get("class"))) {
            throw unsupported("Uncharacterized GRIB1 class");
        }
        int century = u(p, 24);
        if (century == 0)
            throw unsupported("GRIB1 century zero is not supported");
        date((century - 1) * 100 + u(p, 12), u(p, 13), u(p, 14), u(p, 15), u(p, 16), 0);
        put("domain", "g");
        int levelType = u(p, 9);
        long level = number(p, 10, 2);
        switch (levelType) {
        case 1, 105 -> put("levtype", "sfc");
        case 100 -> {
            put("levtype", "pl");
            put("levelist", level);
        }
        case 109 -> {
            put("levtype", "ml");
            put("levelist", level);
        }
        default -> throw unsupported("Unsupported GRIB1 level type");
        }
        int table = u(p, 3);
        int parameter = u(p, 8);
        if (table != 128 && !(table == 131 && parameter == 70)) {
            throw unsupported("Uncharacterized GRIB1 parameter table/concept");
        }
        put("param", table == 128 ? parameter : table * 1000 + parameter);
        int range = u(p, 20);
        long start = 0;
        long finish;
        switch (range) {
        case 0 -> finish = number(p, 18, 1);
        case 1 -> finish = 0;
        case 2, 3, 4, 5 -> {
            start = u(p, 18);
            finish = u(p, 19);
        }
        case 10 -> finish = number(p, 18, 2);
        default -> throw unsupported("Unsupported GRIB1 time range indicator");
        }
        start = grib1Seconds(u(p, 17), start);
        finish = grib1Seconds(u(p, 17), finish);
        if (finish < start)
            throw invalid("Reversed GRIB1 step interval");
        boolean interval = values.get("stream").equals("enfo") && values.get("type").equals("ep")
                || values.get("stream").equals("efhs");
        put("step", interval && start != finish ? hours(start) + "-" + hours(finish) : hours(finish));
        ensemble(local == 19 ? -1 : u(p, 49), local == 19 ? u(p, 49) + ":" + u(p, 50) : null);
        if (values.get("type").equals("ep") && local != 5 || values.get("type").equals("cd") && local != 19) {
            throw unsupported("Product/local-definition combination is not characterized");
        }
        int position = 8 + n;
        if ((u(p, 7) & 128) != 0)
            position = grib1Section(bytes, position, 6, end);
        if ((u(p, 7) & 64) != 0)
            position = grib1Section(bytes, position, 6, end);
        position = grib1Section(bytes, position, 11, end);
        if (position != end)
            throw invalid("GRIB1 sections do not fill the message");
    }

    private static int grib1Section(byte[] bytes, int position, int minimum, int end) throws IOException {
        int length = (int) number(bytes, position, 3);
        if (length < minimum || length > end - position)
            throw invalid("Invalid GRIB1 section length");
        return position + length;
    }

    private void ensemble(int number, String quantile) throws IOException {
        String stream = values.get("stream");
        String type = values.get("type");
        if (stream.equals("enda") || type.equals("pf")) {
            if (number < 0 || number == 255)
                throw unsupported("Missing ensemble member");
            put("number", number);
        }
        if (stream.equals("efhs")) {
            if (quantile == null)
                throw unsupported("Missing quantile metadata");
            put("quantile", quantile);
        }
    }

    private void grib2(byte[] bytes) throws IOException {
        byte[][] sections = new byte[8][];
        int expected = 1;
        for (int position = 16; position < bytes.length - 4;) {
            long length = number(bytes, position, 4);
            int id = u(bytes, position + 4);
            if (expected == 2 && id == 3)
                expected = 3;
            if (id != expected || id > 7)
                throw unsupported("GRIB2 multi-field or unexpected section ordering");
            if (length < 5 || length > bytes.length - 4 - position)
                throw invalid("Invalid GRIB2 section length");
            sections[id] = Arrays.copyOfRange(bytes, position, position + (int) length);
            position += (int) length;
            expected++;
        }
        if (expected != 8)
            throw invalid("Incomplete GRIB2 sections");
        byte[] id = sections[1];
        if (id.length != 21)
            throw unsupported("Unsupported GRIB2 identification layout");
        if (number(id, 5, 2) != 98)
            throw unsupported("Only ECMWF GRIB2 centre 98 is supported");
        int status = u(id, 19);
        boolean climate = status == 12 || status == 13;
        long subcentre = number(id, 7, 2);
        if (climate ? subcentre != 1003 : subcentre != 0) {
            throw unsupported("Unsupported GRIB2 subcentre");
        }
        if (!climate && status > 3)
            throw unsupported("Unsupported GRIB2 production-status layout");
        LocalDateTime reference = date((int) number(id, 12, 2), u(id, 14), u(id, 15), u(id, 16), u(id, 17), u(id, 18));
        byte[] local = sections[2];
        if (local == null)
            throw unsupported("ECMWF MARS labeling is required");
        if (local.length != (climate ? 31 : 17))
            throw unsupported("Uncharacterized ECMWF local section");
        int offset = 5;
        if (climate) {
            if (number(local, offset, 2) != 1)
                throw unsupported("Unsupported Destination Earth local version");
            label("dataset", number(local, 7, 2));
            if (!values.get("dataset").equals("climate-dt"))
                throw unsupported("Unsupported Destination Earth dataset");
            label("activity", number(local, 9, 2));
            label("experiment", number(local, 11, 2));
            if (u(local, 13) == 255 || u(local, 16) == 255)
                throw unsupported("Missing Climate-DT metadata");
            put("generation", u(local, 13));
            label("model", number(local, 14, 2));
            put("realization", u(local, 16));
            label("resolution", number(local, 17, 2));
            offset = 19;
        }
        if (number(local, offset, 2) != 1)
            throw unsupported("Unsupported GRIB2 local section number");
        labeling(local, offset + 2, 2);
        if (!Set.of("ea", "od", "e6", "mc", "d1").contains(values.get("class"))) {
            throw unsupported("Uncharacterized GRIB2 class");
        }
        if (climate != values.get("class").equals("d1") || climate && !values.get("stream").equals("clte")) {
            throw unsupported("Uncharacterized Climate-DT class/stream");
        }
        if (!climate)
            put("domain", "g");
        if (sections[3].length < 14 || sections[5].length < 11 || sections[6].length < 6 || sections[7].length < 5)
            throw invalid("Short GRIB2 section");
        byte[] p = sections[4];
        int template = (int) number(p, 7, 2);
        int base = switch (template) {
        case 0 -> 34;
        case 1 -> 37;
        case 8 -> 58;
        case 11 -> 61;
        default -> throw unsupported("Unsupported GRIB2 product template");
        };
        if (p.length != base + number(p, 5, 2) * 4)
            throw invalid("Invalid GRIB2 product template length");
        if (u(p, 28) != 255)
            throw unsupported("GRIB2 layer metadata is not supported");
        int surface = u(p, 22);
        double level = surface == 1 ? 0 : scaled(p, 23);
        switch (surface) {
        case 1, 103 -> put("levtype", "sfc");
        case 100 -> {
            if (level > 9_999_900)
                throw unsupported("Uncharacterized pressure-level magnitude");
            // ecCodes G2Level truncates hPa; its Pa-mode MARS alias rounds Pa before dividing.
            double pressure = level < 100 ? (long) (level + 0.5) / 100. : (long) (level / 100.);
            put("levtype", "pl");
            put("levelist", NativeTypes.number(pressure));
        }
        case 105 -> {
            if (level < 0 || level > 9999) {
                throw unsupported("Uncharacterized GRIB2 model-level representation");
            }
            put("levtype", "ml");
            put("levelist", NativeTypes.number(level));
        }
        default -> throw unsupported("Unsupported GRIB2 fixed surface");
        }
        boolean modern = values.get("class").equals("e6") || u(id, 9) > 33;
        if (modern && Set.of("mc", "cr").contains(values.get("class"))) {
            throw unsupported("Modern chemical parameter/chemId split is not supported");
        }
        boolean interval = template == 8 || template == 11;
        long encodedUnit = timeFactor(u(p, 17));
        long start = seconds(u(p, 17), number(p, 18, 4));
        long finish = start;
        long span = 0;
        if (interval) {
            int t = template == 8 ? 34 : 37;
            if (u(p, t + 7) != 1 || number(p, t + 8, 4) != 0 || u(p, t + 12) != 1 || u(p, t + 13) != 2)
                throw unsupported("Only one complete accumulation interval is supported");
            span = seconds(u(p, t + 14), number(p, t + 15, 4));
            encodedUnit = Math.max(encodedUnit, timeFactor(u(p, t + 14)));
            finish = Math.addExact(start, span);
            LocalDateTime end;
            try {
                end = LocalDateTime.of((int) number(p, t, 2), u(p, t + 2), u(p, t + 3), u(p, t + 4), u(p, t + 5),
                        u(p, t + 6));
            } catch (DateTimeException ex) {
                throw invalid("Invalid GRIB2 interval end time");
            }
            if (!reference.plusSeconds(finish).equals(end))
                throw invalid("Inconsistent GRIB2 interval end time");
        }
        put("param", parameter(u(bytes, 6), u(p, 9), u(p, 10), surface, level, interval));
        if (!climate) {
            boolean range = !modern && values.get("stream").equals("enfo") && values.get("type").equals("ep");
            long unit = stepUnit(start, finish, encodedUnit);
            put("step", range && start != finish ? grib2Step(start, unit) + "-" + grib2Step(finish, unit)
                    : grib2Step(finish, unit));
            if (modern)
                put("timespan", interval ? timespan(start, span, reference.getHour()) : "none");
        }
        ensemble(template == 1 || template == 11 ? u(p, 35) : -1, null);
    }

    private String timespan(long start, long span, int hour) throws IOException {
        if (span == 0)
            return "none";
        if (start == 0
                && !(values.get("class").equals("e6") && (hour == 6 || hour == 18) && (span == 3600 || span == 10800)))
            return "fs";
        String value = span % 3600 == 0 ? span / 3600 + "h" : span / 60 + "m";
        if (span % 60 != 0 || !Set.of("10m", "15m", "20m", "30m", "1h", "3h", "6h", "12h", "18h", "24h", "48h", "72h",
                "120h", "168h", "240h", "360h").contains(value)) {
            throw unsupported("Uncharacterized GRIB2 time-span concept");
        }
        return value;
    }

    private static int parameter(int discipline, int category, int parameter, int surface, double level,
            boolean interval) throws IOException {
        if (surface == 103 && !(discipline == 0 && (category == 0 && (parameter == 0 || parameter == 6)
                || category == 2 && (parameter == 2 || parameter == 3)))) {
            throw unsupported("Uncharacterized GRIB2 height-dependent parameter concept");
        }
        if (interval) {
            if (discipline == 0 && category == 1 && parameter == 37 && surface == 1)
                return 228143;
            throw unsupported("Uncharacterized GRIB2 statistical parameter concept");
        }
        if (discipline == 192 && category == 210 && parameter == 131)
            return 210131;
        if (discipline != 0)
            throw unsupported("Uncharacterized GRIB2 discipline/parameter concept");
        return switch (category * 256 + parameter) {
        case 3 * 256 + 4 -> 129;
        case 2 * 256 + 2 -> wind(surface, level, 131, 165, 228246);
        case 2 * 256 + 3 -> wind(surface, level, 132, 166, 228247);
        case 1 * 256 -> 133;
        case 2 * 256 + 8 -> 135;
        case 2 * 256 + 12 -> 138;
        case 2 * 256 + 13 -> 155;
        case 0 -> {
            if (surface == 103 && level == 2)
                yield 167;
            if (surface == 100 || surface == 105)
                yield 130;
            throw unsupported("Uncharacterized GRIB2 temperature concept");
        }
        case 6 -> {
            if (surface == 103 && level == 2)
                yield 168;
            throw unsupported("Uncharacterized GRIB2 dewpoint concept");
        }
        default -> throw unsupported("Uncharacterized GRIB2 parameter concept");
        };
    }

    private static int wind(int surface, double level, int generic, int ten, int hundred) throws IOException {
        if (surface != 103)
            return generic;
        if (level == 10)
            return ten;
        if (level == 100)
            return hundred;
        throw unsupported("Uncharacterized GRIB2 wind height");
    }

    private static double scaled(byte[] bytes, int offset) throws IOException {
        int scale = u(bytes, offset);
        long value = number(bytes, offset + 1, 4);
        if (scale == 255 || value == 0xffffffffL)
            throw unsupported("Missing GRIB2 level value");
        scale = (scale & 128) == 0 ? scale : -(scale & 127);
        double result = value;
        while (scale < 0) {
            result *= 10.;
            scale++;
        }
        while (scale > 0) {
            result /= 10.;
            scale--;
        }
        return result;
    }

    private static long grib1Seconds(int unit, long value) throws IOException {
        return switch (unit) {
        case 13 -> value * 900;
        case 14 -> value * 1800;
        case 254 -> value;
        default -> seconds(unit, value);
        };
    }

    private static long seconds(int unit, long value) throws IOException {
        if (value > Integer.MAX_VALUE)
            throw unsupported("Negative or very large forecast time");
        return value * timeFactor(unit);
    }

    private static int timeFactor(int unit) throws IOException {
        return switch (unit) {
        case 0 -> 60;
        case 1 -> 3600;
        case 2 -> 86400;
        case 10 -> 10800;
        case 11 -> 21600;
        case 12 -> 43200;
        case 13 -> 1;
        default -> throw unsupported("Unsupported GRIB time unit");
        };
    }

    private static long stepUnit(long start, long finish, long encodedUnit) {
        if (start == 0 && finish == 0)
            return Math.min(encodedUnit, 3600);
        if (start % 3600 == 0 && finish % 3600 == 0)
            return 3600;
        if (start % 60 == 0 && finish % 60 == 0)
            return 60;
        return 1;
    }

    private static String grib2Step(long seconds, long unit) throws IOException {
        if (seconds / unit > 999999)
            throw unsupported("Uncharacterized large GRIB2 step formatting");
        return seconds / unit + (unit == 3600 ? "" : unit == 60 ? "m" : "s");
    }

    private static String hours(long seconds) throws IOException {
        if (seconds % 3600 != 0)
            throw unsupported("Sub-hour archive steps are not yet characterized");
        return Long.toString(seconds / 3600);
    }

    private static int u(byte[] bytes, int offset) throws IOException {
        if (offset < 0 || offset >= bytes.length)
            throw invalid("Truncated GRIB metadata");
        return Byte.toUnsignedInt(bytes[offset]);
    }

    private static long number(byte[] bytes, int offset, int size) throws IOException {
        long value = 0;
        for (int i = 0; i < size; i++)
            value = (value << 8) | u(bytes, offset + i);
        return value;
    }

    private static FdbException invalid(String message) {
        return new FdbException(FdbException.Kind.VALIDATION, message);
    }

    private static FdbException unsupported(String message) {
        return new FdbException(FdbException.Kind.UNSUPPORTED, message);
    }
}
