// SPDX-License-Identifier: Apache-2.0
package ecmwf.common.grib.internal;

import ecmwf.common.grib.GribException;
import ecmwf.common.grib.GribReader;
import ecmwf.common.grib.GribDefinitions;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/** Fail-closed ECMWF subset, characterized against the pinned ecCodes/metkit definitions. */
public final class GribMetadata {
    private static volatile Properties labels;
    private final Map<String, String> values = new LinkedHashMap<>();

    private GribMetadata() {
    }

    public static Map<String, String> read(byte[] bytes) throws IOException {
        GribMetadata decoder = new GribMetadata();
        if (u(bytes, 7) == 1)
            decoder.grib1(bytes);
        else
            decoder.grib2(bytes);
        return Collections.unmodifiableMap(new LinkedHashMap<>(decoder.values));
    }

    private static Properties labels() throws IOException {
        Properties result = labels;
        if (result == null) {
            synchronized (GribMetadata.class) {
                result = labels;
                if (result == null) {
                    result = new Properties();
                    try (var input = GribDefinitions.open("ecmwf-tables.properties")) {
                        result.load(input);
                    }
                    labels = result;
                }
            }
        }
        return result;
    }

    private void label(String name, long code) throws IOException {
        String label = labels().getProperty(name + "." + code);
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
        String streamType = values.get("stream") + "/" + values.get("type");
        boolean eraEnsemble = values.get("class").equals("ea")
                && Set.of("oper", "enda", "enfo").contains(values.get("stream"))
                && Set.of("an", "fc", "cf", "pf", "em", "es", "ep").contains(values.get("type"));
        if (!eraEnsemble
                && !Set.of("oper/an", "oper/fc", "enda/an", "enfo/ep", "efhs/cd", "enfo/pf", "enfo/cf", "clte/fc")
                        .contains(streamType)) {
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
        if (!Set.of(1, 5, 15, 19).contains(local))
            throw unsupported("Unsupported GRIB1 local definition");
        if (n != switch (local) {
        case 1 -> 52;
        case 5 -> 58;
        case 15 -> 60;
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
        boolean interval = rangeStep(false) || values.get("stream").equals("efhs");
        put("step", interval && start != finish ? hours(start) + "-" + hours(finish) : hours(finish));
        if (local == 15 && !values.get("class").equals("ea"))
            throw unsupported("Uncharacterized GRIB1 seasonal class");
        if (local != 1 && local != 15
                && !Set.of("enfo/ep", "efhs/cd").contains(values.get("stream") + "/" + values.get("type")))
            throw unsupported("Uncharacterized GRIB1 local definition and product");
        ensemble(local == 1 ? u(p, 49) : local == 15 ? (int) number(p, 49, 2) : -1,
                local == 19 ? u(p, 49) + ":" + u(p, 50) : null, local != 15);
        if (values.get("type").equals("ep") && local != 5 || values.get("type").equals("cd") && local != 19) {
            throw unsupported("Product/local-definition combination is not characterized");
        }
        int position = 8 + n;
        if ((u(p, 7) & 128) != 0)
            position = grib1Section(bytes, position, 6, end);
        if ((u(p, 7) & 64) != 0)
            position = grib1Section(bytes, position, 6, end);
        long encodedBds = number(bytes, position, 3);
        long encodedMessage = number(bytes, 4, 3);
        if ((encodedMessage & 0x800000) != 0 && encodedBds < 120) {
            long decodedLength = (encodedMessage & 0x7fffffL) * 120 - encodedBds + 4;
            if (decodedLength != bytes.length || end - position < 11)
                throw invalid("Invalid GRIB1 large-block section length");
            position = end;
        } else {
            position = grib1Section(bytes, position, 11, end);
        }
        if (position != end)
            throw invalid("GRIB1 sections do not fill the message");
    }

    private static int grib1Section(byte[] bytes, int position, int minimum, int end) throws IOException {
        int length = (int) number(bytes, position, 3);
        if (length < minimum || length > end - position)
            throw invalid("Invalid GRIB1 section length");
        return position + length;
    }

    private void ensemble(int number, String quantile, boolean oneByteNumber) throws IOException {
        String stream = values.get("stream");
        String type = values.get("type");
        if (stream.equals("enda") && Set.of("an", "fc").contains(type) || !stream.equals("enda") && type.equals("pf")) {
            if (number < 0 || oneByteNumber && number == 255)
                throw unsupported("Missing ensemble member");
            put("number", number);
        }

        if (stream.equals("efhs")) {
            if (quantile == null)
                throw unsupported("Missing quantile metadata");
            put("quantile", quantile);
        }
    }

    private boolean rangeStep(boolean modern) {
        String stream = values.get("stream");
        String type = values.get("type");
        return !modern && (stream.equals("enfo") && type.equals("ep")
                || Set.of("oper", "enfo").contains(stream) && Set.of("em", "es").contains(type));
    }

    private void grib2(byte[] bytes) throws IOException {
        List<Field> fields = splitGrib2(bytes);
        if (fields.size() != 1)
            throw unsupported("GRIB2 message contains multiple archive keys");
        values.putAll(fields.get(0).key());
    }

    /** A validated physical message or an ecCodes-compatible standalone field. */
    public record Field(Map<String, String> key, byte[] bytes) {
    }

    /**
     * Validates all fields before returning any. A multi-field message with identical metadata sections retains its
     * original bytes; otherwise each distinct key gets a standalone message.
     */
    public static List<Field> splitGrib2(byte[] bytes) throws IOException {
        if (bytes.length > GribReader.MAX_MESSAGE_SIZE)
            throw invalid("GRIB message length is outside the bounded archive limit");
        var fields = grib2Sections(bytes);
        var keys = new ArrayList<Map<String, String>>();
        var effectiveSections = new ArrayList<byte[][]>();
        var uniqueKeys = new HashSet<Map<String, String>>();
        byte[] bitmap = null;
        byte[] bitmapGrid = null;
        long bitmapCount = 0;
        byte[][] firstSections = fields.get(0);
        boolean sameMetadataSections = true;
        for (byte[][] sections : fields) {
            if (fields.size() == 1 && u(sections[6], 5) == 254)
                throw unsupported("GRIB2 bitmap reuse requires an earlier explicit bitmap");
            if (fields.size() > 1) {
                for (int section = 2; section <= 4; section++)
                    if (firstSections[section] != sections[section]
                            && !Arrays.equals(firstSections[section], sections[section]))
                        sameMetadataSections = false;
                byte[] current = sections[6];
                int indicator = u(current, 5);
                if (indicator == 0) {
                    bitmapCount = validateBitmap(sections[3], sections[5], current);
                    bitmap = current;
                    bitmapGrid = sections[3];
                } else if (indicator == 254) {
                    if (current.length != 6 || bitmap == null
                            || bitmapGrid != sections[3] && !Arrays.equals(bitmapGrid, sections[3]))
                        throw unsupported("Uncharacterized GRIB2 bitmap reuse");
                    if (number(sections[5], 5, 4) != bitmapCount)
                        throw invalid("GRIB2 bitmap and data representation point counts differ");
                    sections = sections.clone();
                    sections[6] = bitmap;
                } else if (indicator == 255) {
                    if (current.length != 6)
                        throw invalid("Invalid GRIB2 absent bitmap length");
                    long points = number(sections[3], 6, 4);
                    long represented = number(sections[5], 5, 4);
                    if (points == 0xffffffffL || represented == 0xffffffffL)
                        throw unsupported("Missing GRIB2 point count");
                    if (points != represented)
                        throw invalid("GRIB2 grid and data representation point counts differ");
                    bitmap = null;
                    bitmapGrid = null;
                } else {
                    throw unsupported("Predefined GRIB2 bitmap is not characterized");
                }
            }
            GribMetadata decoder = new GribMetadata();
            decoder.grib2Field(bytes, sections);
            Map<String, String> key = Collections.unmodifiableMap(new LinkedHashMap<>(decoder.values));
            keys.add(key);
            uniqueKeys.add(key);
            effectiveSections.add(sections);
        }
        if (fields.size() == 1 || uniqueKeys.size() == 1 && sameMetadataSections)
            return List.of(new Field(keys.get(0), bytes));
        if (uniqueKeys.size() != fields.size())
            throw unsupported("Ambiguous duplicate GRIB2 multi-field archive keys");
        long total = 0;
        for (byte[][] sections : effectiveSections) {
            long length = 20;
            for (int i = 1; i <= 7; i++)
                if (sections[i] != null)
                    length += sections[i].length;
            if (length > GribReader.MAX_MESSAGE_SIZE || (total += length) > GribReader.MAX_MESSAGE_SIZE)
                throw unsupported("Expanded GRIB2 fields exceed the bounded archive limit");
        }
        var result = new ArrayList<Field>();
        for (int field = 0; field < fields.size(); field++) {
            byte[][] sections = effectiveSections.get(field);
            int length = 20;
            for (int i = 1; i <= 7; i++)
                if (sections[i] != null)
                    length += sections[i].length;
            byte[] output = new byte[length];
            System.arraycopy(bytes, 0, output, 0, 16);
            int position = 16;
            for (int i = 1; i <= 7; i++) {
                if (sections[i] != null) {
                    System.arraycopy(sections[i], 0, output, position, sections[i].length);
                    position += sections[i].length;
                }
            }
            Arrays.fill(output, position, position + 4, (byte) '7');
            long size = length;
            for (int i = 15; i >= 8; i--) {
                output[i] = (byte) size;
                size >>>= 8;
            }
            result.add(new Field(keys.get(field), output));
        }
        return List.copyOf(result);
    }

    private static ArrayList<byte[][]> grib2Sections(byte[] bytes) throws IOException {
        byte[][] sections = new byte[8][];
        var fields = new ArrayList<byte[][]>();
        int expected = 1;
        for (int position = 16; position < bytes.length - 4;) {
            long length = number(bytes, position, 4);
            int id = u(bytes, position + 4);
            if (expected == 8 && id >= 2 && id <= 7)
                expected = id;
            if (expected == 2 && id == 3)
                expected = 3;
            if (length < 5 || length > bytes.length - 4 - position)
                throw invalid("Invalid GRIB2 section length");
            if (id != expected || id > 7)
                throw invalid("Unexpected GRIB2 section ordering");
            sections[id] = Arrays.copyOfRange(bytes, position, position + (int) length);
            position += (int) length;
            expected++;
            if (id == 7) {
                if (fields.size() == 256)
                    throw unsupported("GRIB2 message exceeds the 256-field limit");
                fields.add(sections.clone());
            }
        }
        if (expected != 8)
            throw invalid("Incomplete GRIB2 sections");
        return fields;
    }

    private static long validateBitmap(byte[] grid, byte[] representation, byte[] bitmap) throws IOException {
        long points = number(grid, 6, 4);
        long values = number(representation, 5, 4);
        if (points == 0xffffffffL || values == 0xffffffffL)
            throw unsupported("Missing GRIB2 bitmap point count");
        if (bitmap.length != 6L + (points + 7) / 8)
            throw invalid("Invalid GRIB2 bitmap length");
        long set = 0;
        for (int i = 6; i < bitmap.length; i++)
            set += Integer.bitCount(Byte.toUnsignedInt(bitmap[i]));
        if (points % 8 != 0 && bitmap.length > 6
                && (Byte.toUnsignedInt(bitmap[bitmap.length - 1]) & ((1 << (8 - points % 8)) - 1)) != 0)
            throw invalid("Invalid GRIB2 bitmap padding");
        if (set != values)
            throw invalid("GRIB2 bitmap and data representation point counts differ");
        return set;
    }

    private void grib2Field(byte[] bytes, byte[][] sections) throws IOException {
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
            throw unsupported("ECMWF field labeling is required");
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
        if (!Set.of("ea", "od", "e6", "mc", "cr", "d1").contains(values.get("class"))) {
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
        boolean chemical = template == 40 || template == 41;
        int base = switch (template) {
        case 0 -> 34;
        case 1 -> 37;
        case 2 -> 36;
        case 8 -> 58;
        case 11 -> 61;
        case 12 -> 60;
        case 40 -> 36;
        case 41 -> 39;
        default -> throw unsupported("Unsupported GRIB2 product template");
        };
        if (p.length != base + number(p, 5, 2) * 4)
            throw invalid("Invalid GRIB2 product template length");
        int table = u(id, 9);
        int localTable = u(id, 10);
        int constituent = -1;
        if (chemical) {
            constituent = (int) number(p, 11, 2);
            byte[] normalized = new byte[p.length - 2];
            System.arraycopy(p, 0, normalized, 0, 11);
            System.arraycopy(p, 13, normalized, 11, p.length - 13);
            p = normalized;
        }
        boolean additions = values.get("class").equals("od") && (table == 32 || table == 35);
        if (template == 2 || template == 12) {
            int derived = u(p, 34);
            int members = u(p, 35);
            boolean characterized = template == 2
                    ? derived == 0 && (members == 0 || members == 50) || table == 32 && derived <= 7 && members == 50
                    : derived == 0 && members == 0;
            boolean product = u(bytes, 6) == 0 && (template == 2
                    ? u(p, 9) == 0 && u(p, 10) == 0 && u(p, 22) == 100 && u(p, 23) == 0 && number(p, 24, 4) == 50000
                    : u(p, 9) == 1 && u(p, 10) == 37 && u(p, 22) == 1);
            String streamType = values.get("stream") + "/" + values.get("type");
            boolean eraDerived = template == 2 && values.get("class").equals("ea") && table == 33 && localTable == 0
                    && u(bytes, 6) == 0 && u(p, 9) == 0 && u(p, 10) == 0 && u(p, 22) == 103 && u(p, 23) == 0
                    && number(p, 24, 4) == 2 && members == 10 && (values.get("type").equals("em") && derived == 0
                            || values.get("type").equals("es") && derived == 4);
            if (!eraDerived && (!additions || localTable != 0
                    || !(streamType.equals("oper/fc") || template == 12 && streamType.equals("enfo/cf"))
                    || !characterized || !product))
                throw unsupported("Uncharacterized GRIB2 derived forecast metadata");
        }
        int surface = u(p, 22);
        int secondSurface = u(p, 28);
        boolean layer = secondSurface != 255;
        boolean openData = values.get("class").equals("od") && values.get("stream").equals("oper")
                && values.get("type").equals("fc") && table == 32 && (localTable == 0 || localTable == 1)
                && (template == 0 || template == 8) && u(p, 11) == 2 && u(p, 12) == 255 && u(p, 13) == 161;
        boolean soilLayer = openData && template == 0 && localTable == 0 && u(bytes, 6) == 2
                && (u(p, 9) == 0 && u(p, 10) == 25 || u(p, 9) == 3 && u(p, 10) == 18) && surface == 151
                && secondSurface == 151 && u(p, 23) == 0 && u(p, 29) == 0 && number(p, 24, 4) <= 3
                && number(p, 30, 4) == number(p, 24, 4) + 1;
        boolean totalColumn = openData && template == 0 && surface == 1 && secondSurface == 8
                && (localTable == 0 && u(bytes, 6) == 0 && u(p, 9) == 1 && Set.of(45, 51, 64, 69, 70).contains(u(p, 10))
                        || localTable == 1 && u(bytes, 6) == 0 && u(p, 9) == 6 && u(p, 10) == 192)
                && u(p, 23) == 255 && number(p, 24, 4) == 0xffffffffL && u(p, 29) == 255
                && number(p, 30, 4) == 0xffffffffL;
        boolean characterizedVertical = values.get("class").equals("ea") && table == 33 && localTable == 0
                && template == 1 && u(bytes, 6) == 0 && u(p, 9) == 2 && u(p, 10) == 2;
        if (layer && !soilLayer && !totalColumn) {
            if (!characterizedVertical || secondSurface != surface
                    || !Set.of(100, 103, 105, 106, 107, 160).contains(surface))
                throw unsupported("Uncharacterized GRIB2 layer");
            scaled(p, 29);
        }
        boolean modern = modern(id, p);
        boolean heightWind = surface == 103 && u(bytes, 6) == 0 && u(p, 9) == 2 && (u(p, 10) == 2 || u(p, 10) == 3);
        double level = surface == 1 || surface == 8 || surface == 17 || surface == 101 ? 0 : scaled(p, 23);
        if (surface == 103 && u(p, 23) != 0
                && !(modern && heightWind && level == 100 && Set.of(1, 2).contains(u(p, 23))))
            throw unsupported("Uncharacterized scaled height encoding");
        switch (surface) {
        case 1 -> put("levtype", "sfc");
        case 101 -> {
            if (!additions || localTable != 0 || u(bytes, 6) != 0 || u(p, 9) != 3 || u(p, 10) != 0
                    || template != 0 && template != 1)
                throw unsupported("Uncharacterized mean-sea-level surface");
            put("levtype", "sfc");
        }
        case 103 -> {
            if (modern && heightWind && level == 100) {
                put("levtype", "hl");
                put("levelist", "100");
            } else {
                put("levtype", "sfc");
            }
        }
        case 151 -> {
            if (!soilLayer)
                throw unsupported("Uncharacterized GRIB2 soil layer");
            put("levtype", "sol");
            put("levelist", number(p, 30, 4));
        }
        case 8, 17 -> {
            if (!openData || !(surface == 8 && template == 8 && localTable == 0 && u(bytes, 6) == 0 && u(p, 9) == 5
                    && u(p, 10) == 5 && !layer
                    || surface == 17 && template == 0 && localTable == 0 && u(bytes, 6) == 0 && u(p, 9) == 7
                            && u(p, 10) == 6 && !layer))
                throw unsupported("Uncharacterized GRIB2 fixed surface");
            put("levtype", "sfc");
        }
        case 100 -> {
            if (level > 9_999_900)
                throw unsupported("Uncharacterized pressure-level magnitude");
            // ecCodes G2Level truncates hPa; its Pa-mode alias rounds Pa before dividing.
            double pressure = level < 100 ? layer ? (long) level : (long) (level + 0.5) / 100. : (long) (level / 100.);
            put("levtype", "pl");
            put("levelist", GribNumber.format(pressure));
        }
        case 105 -> {
            if (level < 0 || level > 9999) {
                throw unsupported("Uncharacterized GRIB2 model-level representation");
            }
            put("levtype", "ml");
            put("levelist", GribNumber.format(level));
        }
        case 106, 160 -> {
            if (!characterizedVertical)
                throw unsupported("Uncharacterized GRIB2 fixed surface");
            put("levtype", surface == 106 ? "sfc" : "o2d");
        }
        case 107 -> {
            if (!characterizedVertical || level > 9999)
                throw unsupported("Uncharacterized GRIB2 isentropic level");
            put("levtype", "pt");
            put("levelist", GribNumber.format(level));
        }
        default -> throw unsupported("Unsupported GRIB2 fixed surface");
        }
        if (modern && Set.of("mc", "cr").contains(values.get("class")) && !chemical) {
            throw unsupported("Modern chemical parameter/chemId split is not supported");
        }
        boolean interval = template == 8 || template == 11 || template == 12;
        long encodedUnit = timeFactor(u(p, 17));
        long start = seconds(u(p, 17), number(p, 18, 4));
        long finish = start;
        long span = 0;
        int statisticalProcess = -1;
        if (interval) {
            int t = template == 8 ? 34 : template == 11 ? 37 : 36;
            if (u(p, t + 7) != 1 || number(p, t + 8, 4) != 0 || u(p, t + 13) != 2)
                throw unsupported("Only one complete statistical interval is supported");
            statisticalProcess = u(p, t + 12);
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
            // The public 0h forecast encodes its 2m extrema's interval end as the reference time;
            // ecCodes derives the MARS step from start + span for these fields.
            boolean openDataZeroHourExtremum = openData && localTable == 0 && u(bytes, 6) == 0 && u(p, 9) == 0
                    && u(p, 10) == 0 && surface == 103 && secondSurface == 255 && level == 2 && start == 0
                    && span == 10800 && Set.of(2, 3).contains(statisticalProcess) && reference.equals(end);
            if (!reference.plusSeconds(finish).equals(end) && !openDataZeroHourExtremum)
                throw invalid("Inconsistent GRIB2 interval end time");
        }
        if (template == 12 && (start != 0 || finish != 21600))
            throw unsupported("Uncharacterized derived forecast interval");
        int openParam = openData ? openDataParameter(u(bytes, 6), u(p, 9), u(p, 10), surface, secondSurface, level,
                template, localTable, statisticalProcess) : -1;
        if (chemical) {
            if (!Set.of("mc", "cr").contains(values.get("class")) || table != 36 || localTable != 1 || u(bytes, 6) != 0
                    || u(p, 9) != 20 || !Set.of(0, 2).contains(u(p, 10)) || u(p, 11) != 4 || surface != 105 || layer)
                throw unsupported("Uncharacterized chemical parameter concept");
            int chem = switch (constituent) {
            case 0 -> 231;
            case 1 -> 59;
            case 2 -> 4;
            case 3 -> 57;
            case 65524 -> 24;
            default -> throw unsupported("Uncharacterized chemical constituent");
            };
            put("chem", chem);
            put("param", u(p, 10) == 0 ? 400000 : 402000);
        } else if (openParam >= 0) {
            put("param", openParam);
        } else if (interval && statisticalProcess != 1) {
            if (!values.get("class").equals("e6") || table != 36 || localTable != 0 || template != 8 || u(bytes, 6) != 0
                    || u(p, 9) != 1 || u(p, 10) != 37 || surface != 1)
                throw unsupported("Uncharacterized GRIB2 statistical parameter concept");
            int param = switch (statisticalProcess) {
            case 0 -> 235030;
            case 2 -> 237030;
            case 3 -> 238030;
            case 6 -> 239030;
            default -> throw unsupported("Uncharacterized statistical processing");
            };
            put("param", param);
        } else {
            put("param", parameter(u(bytes, 6), u(p, 9), u(p, 10), surface, level, interval, modern,
                    additions && template != 2 && template != 12, localTable, u(p, 11)));
        }
        if (!climate) {
            boolean range = rangeStep(modern);
            long unit = stepUnit(start, finish, encodedUnit);
            put("step", range && start != finish ? grib2Step(start, unit) + "-" + grib2Step(finish, unit)
                    : grib2Step(finish, unit));
            if (modern)
                put("timespan", interval ? timespan(start, span, reference.getHour()) : "none");
        }
        if (chemical && template == 40) {
            // This template has no ensemble-number alias, even for an ensemble stream/type.
        } else {
            ensemble(template == 1 || template == 11 || template == 41 ? u(p, 35) : -1, null, true);
        }
    }

    private static int openDataParameter(int discipline, int category, int parameter, int surface, int secondSurface,
            double level, int template, int localTable, int statisticalProcess) {
        if (template == 8) {
            if (localTable == 0 && discipline == 0 && surface == 103 && secondSurface == 255) {
                if (category == 0 && parameter == 0 && level == 2)
                    return statisticalProcess == 2 ? 228026 : statisticalProcess == 3 ? 228027 : -1;
                if (category == 2 && parameter == 22 && level == 10 && statisticalProcess == 2)
                    return 49;
            }
            if (statisticalProcess != 1 || secondSurface != 255)
                return -1;
            if (localTable == 1 && discipline == 2 && category == 0 && parameter == 201 && surface == 1)
                return 205;
            if (localTable != 0 || discipline != 0)
                return -1;
            if (surface == 1) {
                return switch (category * 256 + parameter) {
                case 2 * 256 + 62 -> 180;
                case 2 * 256 + 63 -> 181;
                case 4 * 256 + 7 -> 169;
                case 4 * 256 + 9 -> 176;
                case 5 * 256 + 3 -> 175;
                case 5 * 256 + 5 -> 177;
                default -> -1;
                };
            }
            return surface == 8 && category == 5 && parameter == 5 ? 179 : -1;
        }
        if (template != 0)
            return -1;
        if (surface == 151 && secondSurface == 151 && localTable == 0 && discipline == 2)
            return category == 0 && parameter == 25 ? 260199 : category == 3 && parameter == 18 ? 260360 : -1;
        if (surface == 100 && secondSurface == 255 && localTable == 0 && discipline == 0 && category == 3
                && parameter == 5)
            return 156;
        if (surface == 17 && secondSurface == 255 && localTable == 0 && discipline == 0 && category == 7
                && parameter == 6)
            return 228235;
        if (surface != 1)
            return -1;
        if (secondSurface == 8 && discipline == 0) {
            if (localTable == 1 && category == 6 && parameter == 192)
                return 164;
            if (localTable == 0 && category == 1) {
                return switch (parameter) {
                case 45 -> 228089;
                case 51 -> 136;
                case 64 -> 137;
                case 69 -> 78;
                case 70 -> 79;
                default -> -1;
                };
            }
        }
        if (secondSurface != 255)
            return -1;
        if (localTable == 1 && discipline == 0) {
            return switch (category * 256 + parameter) {
            case 1 * 256 + 254 -> 141;
            case 6 * 256 + 193 -> 186;
            case 6 * 256 + 194 -> 187;
            case 6 * 256 + 195 -> 188;
            case 19 * 256 + 192 -> 32;
            default -> -1;
            };
        }
        if (localTable == 0 && discipline == 10) {
            return switch (category * 256 + parameter) {
            case 2 * 256 + 1 -> 262000;
            case 3 * 256 + 1 -> 262124;
            case 3 * 256 + 14 -> 262140;
            case 3 * 256 + 15 -> 262139;
            default -> -1;
            };
        }
        if (localTable == 0 && discipline == 0) {
            return switch (category * 256 + parameter) {
            case 17 -> 235;
            case 1 * 256 + 19 -> 260015;
            case 1 * 256 + 52 -> 260048;
            case 1 * 256 + 61 -> 33;
            case 3 * 256 + 20 -> 160;
            case 3 * 256 + 22 -> 163;
            default -> -1;
            };
        }
        return -1;
    }

    private String timespan(long start, long span, int hour) throws IOException {
        if (start == 0
                && !(values.get("class").equals("e6") && (hour == 6 || hour == 18) && (span == 3600 || span == 10800)))
            return "fs";
        if (span == 0)
            return "none";
        String value = span % 3600 == 0 ? span / 3600 + "h" : span / 60 + "m";
        if (span % 60 != 0 || !Set.of("10m", "15m", "20m", "30m", "1h", "3h", "6h", "12h", "18h", "24h", "48h", "72h",
                "120h", "168h", "240h", "360h").contains(value)) {
            throw unsupported("Uncharacterized GRIB2 time-span concept");
        }
        return value;
    }

    private boolean modern(byte[] id, byte[] product) throws IOException {
        String archiveClass = values.get("class");
        if (archiveClass.equals("ea"))
            return false;
        if (archiveClass.equals("e6"))
            return true;
        int table = u(id, 9);
        if (archiveClass.equals("od") && table > 33) {
            if (table > 36)
                throw unsupported("Uncharacterized GRIB2 table version");
            int background = u(product, 12);
            int process = u(product, 13);
            int status = u(id, 19);
            if ((background == 1 || background == 3) && process >= 1 && process <= 6
                    || (background == 2 || background == 4) && process >= 1 && process <= 3
                    || background == 255 && (status == 0 || status == 2) && (process == 109 || process == 161
                            || process == 209 || table == 35 && (process == 111 || process == 163 || process == 211)))
                return false;
        }
        return table > 33;
    }

    private static int parameter(int discipline, int category, int parameter, int surface, double level,
            boolean interval, boolean modern, boolean additions, int localTable, int process) throws IOException {
        if (surface == 103 && !(discipline == 0 && (category == 0 && (parameter == 0 || parameter == 6)
                || category == 2 && (parameter == 2 || parameter == 3)))) {
            throw unsupported("Uncharacterized GRIB2 height-dependent parameter concept");
        }
        if (interval) {
            if (discipline == 0 && category == 1 && parameter == 37 && surface == 1)
                return 228143;
            if (additions && discipline == 0 && category == 1 && surface == 1) {
                if (parameter == 52 && localTable == 0)
                    return 228228;
                if (localTable == 1) {
                    switch (parameter) {
                    case 193:
                        return 228;
                    case 195:
                        return 143;
                    case 196:
                        return 142;
                    case 198:
                        return 144;
                    case 199:
                        return 182;
                    default:
                        break;
                    }
                }
            }
            throw unsupported("Uncharacterized GRIB2 statistical parameter concept");
        }
        if (additions && localTable == 0 && discipline == 2 && category == 0 && surface == 1) {
            if (parameter == 0)
                return 172;
            if (parameter == 1 && process == 9)
                return 173;
        }
        if (additions && localTable == 0 && discipline == 0) {
            if (category == 3 && parameter == 0) {
                if (surface == 1)
                    return 134;
                if (surface == 101)
                    return 151;
                if (surface == 100 || surface == 105)
                    return 54;
            }
            if (category == 1 && parameter == 1 && Set.of(1, 100, 105).contains(surface))
                return 157;
            if (category == 0 && parameter == 0 && surface == 1)
                return 130;
        }
        if (discipline == 192 && category == 210 && parameter == 131)
            return 210131;
        if (discipline != 0)
            throw unsupported("Uncharacterized GRIB2 discipline/parameter concept");
        return switch (category * 256 + parameter) {
        case 3 * 256 + 4 -> 129;
        case 2 * 256 + 2 -> wind(surface, level, 131, 165, 228246, modern);
        case 2 * 256 + 3 -> wind(surface, level, 132, 166, 228247, modern);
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

    private static int wind(int surface, double level, int generic, int ten, int hundred, boolean modern)
            throws IOException {
        if (surface != 103)
            return generic;
        if (level == 10)
            return ten;
        if (level == 100)
            return modern ? generic : hundred;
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

    private static GribException invalid(String message) {
        return new GribException(GribException.Kind.VALIDATION, message);
    }

    private static GribException unsupported(String message) {
        return new GribException(GribException.Kind.UNSUPPORTED, message);
    }
}
