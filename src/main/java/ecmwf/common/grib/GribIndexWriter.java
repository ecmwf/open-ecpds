// SPDX-License-Identifier: Apache-2.0
package ecmwf.common.grib;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Inspects and writes Open Data-style JSON Lines for characterized ECMWF IFS GRIB1 forecasts and IFS/AIFS GRIB2
 * products. GRIB2 short names include complete ecCodes 2.50.2 pre-MTG2 concept rules for bounded vertical and surface
 * contexts; unresolved predicates fail closed. Pressure products accept 1-1100 hPa in 1 hPa increments. Characterized
 * GRIB2 grids are global regular 0.1/0.25-degree and reduced-Gaussian grids with CCSDS packing. GRIB1 support is
 * limited to ECMWF local definition 1, table 128, its named parameters, product labels and grid encodings. This is not
 * a general GRIB decoder or complete validator; uncharacterized variants may satisfy its metadata checks. Multi-field
 * physical messages fail: the index describes whole-message byte ranges, not extracted fields. Packed values are
 * skipped, not decoded. Streams remain owned by the caller. Output may be partial on failure; the caller must stage it
 * and publish only after success.
 */
public final class GribIndexWriter {
    /** A streaming observer may discard consumed payload bytes without copying them. */
    public interface PayloadSkipper {
        long skipPayload(long length) throws IOException;
    }

    private static final int MAX_METADATA = 1024 * 1024;
    /** MARS stream code of the AIFS ensemble wave forecasts (waef). */
    private static final int AIFS_WAVE_ENSEMBLE_STREAM = 1081;
    /** Product definition template 4.104: individual ensemble forecast with a wave period interval. */
    private static final int AIFS_WAVE_SINGLE_STREAM = 1045;
    private static final int WAVE_PERIOD_TEMPLATE = 104;
    private static final int WAVE_PERIOD_DETERMINISTIC_TEMPLATE = 103;
    private static final long MIN_PRESSURE_LEVEL_PA = 100;
    private static final long MAX_PRESSURE_LEVEL_PA = 110_000;
    private static final String ZERO_HOUR_WARNING = "Zero-hour 2 m temperature extreme: the encoded interval ends at "
            + "the reference time, but the start plus duration is 3 hours later.";
    private static final byte[] GRID_025 = HexFormat.of()
            .parseHex("000000480300000fd7a00000000006ffffffffffffffffffffffffffffff000005a0000002d100000000ffffffff"
                    + "055d4a800aba950030855d4a800ab6c4700003d0900003d09000");
    private static final byte[] GRID_01 = HexFormat.of()
            .parseHex("0000004803000062ee900000000006ffffffffffffffffffffffffffffff00000e100000070900000000ffffffff"
                    + "055d4a800aba950030855d4a800ab90e60000186a0000186a000");

    private GribIndexWriter() {
    }

    /** Metadata and physical byte range for one whole GRIB message, in index field order. */
    public record Message(Map<String, String> metadata, long offset, long length) {
        public Message {
            metadata = Collections.unmodifiableMap(new LinkedHashMap<>(metadata));
        }
    }

    @FunctionalInterface
    public interface MessageConsumer {
        void accept(Message message) throws IOException;
    }

    /**
     * Best-effort raw framing inspection. An indexable message has a non-null indexed record and may have a warning.
     * Unindexable messages have the scanner's categorized failure. Raw values are encoded octets, not canonical
     * concepts. The compatibility raw map describes the first product. The raw map includes
     * {@code _prefixTruncated=true} when the prefix bound is exceeded or packed bytes are skipped.
     */
    public record Inspection(long offset, long length, int edition, Map<String, String> raw, Message indexed,
            GribException.Kind diagnosticKind, String diagnostic, List<InspectedField> fields) {
        public Inspection {
            raw = Collections.unmodifiableMap(new LinkedHashMap<>(raw));
            fields = List.copyOf(fields);
        }

        public Inspection(long offset, long length, int edition, Map<String, String> raw, Message indexed,
                GribException.Kind diagnosticKind, String diagnostic) {
            this(offset, length, edition, raw, indexed, diagnosticKind, diagnostic, List.of());
        }
    }

    /**
     * One field within the enclosing physical message. Metadata, when available, describes this field only and is not
     * an index record or an independently retrievable byte range. The field index is zero-based. When the field cannot
     * be characterized, {@code decoded} holds best-effort, uncharacterized values read directly from its sections
     * (identification, time, parameter, level, ensemble, grid, packing); it is null for characterized fields and is
     * never part of a message identity.
     */
    public record InspectedField(int fieldIndex, Map<String, String> raw, Map<String, String> metadata,
            GribException.Kind diagnosticKind, String diagnostic, Map<String, String> decoded) {
        public InspectedField {
            raw = Collections.unmodifiableMap(new LinkedHashMap<>(raw));
            if (metadata != null)
                metadata = Collections.unmodifiableMap(new LinkedHashMap<>(metadata));
            if (decoded != null)
                decoded = Collections.unmodifiableMap(new LinkedHashMap<>(decoded));
        }

        public InspectedField(int fieldIndex, Map<String, String> raw, Map<String, String> metadata,
                GribException.Kind diagnosticKind, String diagnostic) {
            this(fieldIndex, raw, metadata, diagnosticKind, diagnostic, null);
        }
    }

    @FunctionalInterface
    public interface InspectionConsumer {
        void accept(Inspection inspection) throws IOException;
    }

    /**
     * Inspects physically framed messages even when their metadata cannot be indexed. Only framing length and end
     * marker and structurally ordered sections are required for an unindexable result; a diagnostic does not certify
     * the contents of those sections. All GRIB2 fields are reported, up to 4096 per physical message. Raw fields are
     * best effort and may be incomplete. Never closes the caller's stream or decodes packed values.
     */
    public static void inspect(InputStream input, InspectionConsumer consumer) throws IOException {
        Objects.requireNonNull(input);
        Objects.requireNonNull(consumer);
        Source source = new Source(input);
        boolean found = false;
        for (;;) {
            int first;
            do {
                first = source.read();
            } while (first == 0);
            if (first < 0 && !found)
                throw invalid("No GRIB messages found");
            if (first < 0)
                return;
            found = true;
            byte[] initial = new byte[8];
            initial[0] = (byte) first;
            source.readFully(initial, 1, 7);
            if (initial[0] != 'G' || initial[1] != 'R' || initial[2] != 'I' || initial[3] != 'B')
                throw invalid("Expected GRIB identifier");
            long offset = source.position - 8;
            int edition = u(initial, 7);
            byte[] header;
            long length;
            if (edition == 1) {
                header = initial;
                length = number(header, 4, 3);
            } else if (edition == 2) {
                header = Arrays.copyOf(initial, 16);
                source.readFully(header, 8, 8);
                length = number(header, 8, 8);
            } else {
                throw unsupported("Cannot frame unsupported GRIB edition");
            }
            if (length < 20 || length < header.length || length > Long.MAX_VALUE - offset)
                throw invalid("Invalid GRIB message length");
            var body = new InspectionBody(source, length - header.length, header);
            var physical = new InspectionStream(header, body);
            Message[] indexed = new Message[1];
            GribException failure = null;
            try {
                scan(physical, message -> indexed[0] = message);
            } catch (GribException ex) {
                if (ex.kind() != GribException.Kind.UNSUPPORTED && ex.kind() != GribException.Kind.VALIDATION)
                    throw ex;
                failure = ex;
            } catch (EOFException ex) {
                failure = invalid("Truncated GRIB sections within physical frame");
            }
            if (failure != null) {
                body.drain();
            }
            if (body.remaining != 0)
                throw invalid("Incomplete GRIB message");
            if (body.tail != 0x37373737)
                throw invalid("Missing GRIB end marker");
            List<InspectedField> fields = body.fields();
            Message record = indexed[0] == null ? null : new Message(indexed[0].metadata(), offset, length);
            Map<String, String> raw = rawFields(body.prefix.toByteArray(), edition);
            if (length > InspectionBody.PREFIX_LIMIT || body.prefixTruncated)
                raw.put("_prefixTruncated", "true");
            if (edition == 1)
                fields = List.of(new InspectedField(0, raw, record == null ? null : record.metadata(),
                        failure == null ? null : failure.kind(), failure == null ? null : failure.getMessage()));
            GribException.Kind diagnosticKind = failure == null ? null : failure.kind();
            String diagnostic = failure == null ? null : failure.getMessage();
            if (failure == null && fields.size() == 1 && fields.get(0).diagnosticKind() == GribException.Kind.WARNING) {
                diagnosticKind = GribException.Kind.WARNING;
                diagnostic = ZERO_HOUR_WARNING;
            }
            consumer.accept(new Inspection(offset, length, edition, raw, record, diagnosticKind, diagnostic, fields));
        }
    }

    /** Scans to EOF and writes physical byte offsets and lengths, accounting for preceding zero padding. */
    public static void write(InputStream input, OutputStream output) throws IOException {
        Objects.requireNonNull(output);
        scan(input, message -> writeRecord(output, message.metadata(), message.offset(), message.length()));
    }

    /**
     * Inspects characterized messages in order without unpacking values. The callback receives immutable metadata and
     * whole-message byte ranges; it may already have received earlier messages if a later message fails. The caller
     * owns the input stream. Multi-field physical messages are rejected.
     */
    public static void scan(InputStream input, MessageConsumer consumer) throws IOException {
        Objects.requireNonNull(input);
        Objects.requireNonNull(consumer);
        var source = new Source(input);
        boolean found = false;
        for (;;) {
            int first;
            do {
                first = source.read();
            } while (first == 0);
            if (first < 0 && !found)
                throw invalid("No GRIB messages found");
            if (first < 0)
                return;
            found = true;
            byte[] header = new byte[16];
            header[0] = (byte) first;
            source.readFully(header, 1, 7);
            if (header[0] != 'G' || header[1] != 'R' || header[2] != 'I' || header[3] != 'B')
                throw invalid("Expected GRIB identifier");
            long offset = source.position - 8;
            int edition = u(header, 7);
            if (edition == 1) {
                scanGrib1(source, header, offset, consumer);
                continue;
            }
            if (edition != 2)
                throw unsupported("Only characterized GRIB1 and GRIB2 products can be indexed");
            source.readFully(header, 8, 8);
            if (u(header, 4) != 255 || u(header, 5) != 255)
                throw unsupported("Uncharacterized GRIB2 reserved octets");
            long length = number(header, 8, 8);
            if (length < 20 || length > Long.MAX_VALUE - offset)
                throw invalid("Invalid GRIB2 message length");
            long end = offset + length;
            byte[][] sections = new byte[8][];
            for (int expected = 1; expected <= 7; expected++) {
                if (end - source.position < 9)
                    throw invalid("Incomplete GRIB2 message");
                byte[] prefix = new byte[5];
                source.readFully(prefix, 0, 5);
                long sectionLength = number(prefix, 0, 4);
                if (u(prefix, 4) != expected || sectionLength < 5 || sectionLength - 5 > end - source.position - 4)
                    throw invalid("Invalid or multi-field GRIB2 section layout");
                if (sectionLength < switch (expected) {
                case 1 -> 21;
                case 2 -> 17;
                case 3 -> 14;
                case 4 -> 34;
                case 5 -> 11;
                case 6 -> 6;
                default -> 5;
                })
                    throw invalid("Short GRIB2 section");
                if (expected != 7) {
                    if (sectionLength > MAX_METADATA)
                        throw unsupported("GRIB2 metadata section exceeds index limit");
                    byte[] section = new byte[(int) sectionLength];
                    System.arraycopy(prefix, 0, section, 0, 5);
                    source.readFully(section, 5, section.length - 5);
                    sections[expected] = section;
                } else {
                    source.skipFully(sectionLength - 5);
                }
            }
            if (source.position != end - 4)
                throw unsupported("Multi-field or uncharacterized GRIB2 message");
            byte[] marker = new byte[4];
            source.readFully(marker, 0, 4);
            if (marker[0] != '7' || marker[1] != '7' || marker[2] != '7' || marker[3] != '7')
                throw invalid("Missing GRIB end marker");
            consumer.accept(new Message(metadata(header, sections), offset, length));
        }
    }

    private static void writeRecord(OutputStream output, Map<String, String> values, long offset, long length)
            throws IOException {
        StringBuilder line = new StringBuilder("{");
        for (var entry : values.entrySet()) {
            if (line.length() != 1)
                line.append(", ");
            line.append('"').append(entry.getKey()).append("\": \"").append(entry.getValue()).append('"');
        }
        line.append(", \"_offset\": ").append(offset).append(", \"_length\": ").append(length).append("}\n");
        output.write(line.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static void scanGrib1(Source source, byte[] header, long offset, MessageConsumer consumer)
            throws IOException {
        long encodedLength = number(header, 4, 3);
        if (encodedLength < 20 || encodedLength > Long.MAX_VALUE - offset)
            throw invalid("Invalid GRIB1 message length");
        long end = offset + encodedLength;
        if (end - source.position < 4)
            throw invalid("Incomplete GRIB1 message");

        byte[] pds = readGrib1Section(source, end, 28, "product definition");
        Map<String, String> values = grib1Metadata(pds);
        int flags = u(pds, 7);
        if ((flags & 0x3f) != 0)
            throw unsupported("Uncharacterized GRIB1 product flags");
        if ((flags & 0x80) != 0) {
            byte[] grid = readGrib1Section(source, end, 6, "grid definition");
            validateGrib1Grid(grid);
        } else {
            throw unsupported("GRIB1 message has no characterized grid definition");
        }
        if ((flags & 0x40) != 0)
            skipGrib1Section(source, end, 6, "bitmap");
        skipGrib1Section(source, end, 11, "binary data");
        if (source.position != end - 4)
            throw unsupported("Uncharacterized GRIB1 data-section framing");
        byte[] marker = new byte[4];
        source.readFully(marker, 0, marker.length);
        if (marker[0] != '7' || marker[1] != '7' || marker[2] != '7' || marker[3] != '7')
            throw invalid("Missing GRIB end marker");
        consumer.accept(new Message(values, offset, encodedLength));
    }

    private static byte[] readGrib1Section(Source source, long end, int minimum, String name) throws IOException {
        byte[] prefix = new byte[3];
        source.readFully(prefix, 0, prefix.length);
        long length = number(prefix, 0, prefix.length);
        if (length < minimum || length - 3 > end - source.position - 4)
            throw invalid("Invalid GRIB1 " + name + " section length");
        if (length > MAX_METADATA)
            throw unsupported("GRIB1 metadata section exceeds index limit");
        byte[] section = new byte[(int) length];
        System.arraycopy(prefix, 0, section, 0, prefix.length);
        source.readFully(section, 3, section.length - 3);
        return section;
    }

    private static void skipGrib1Section(Source source, long end, int minimum, String name) throws IOException {
        byte[] prefix = new byte[3];
        source.readFully(prefix, 0, prefix.length);
        long length = number(prefix, 0, prefix.length);
        if (length < minimum || length - 3 > end - source.position - 4)
            throw invalid("Invalid GRIB1 " + name + " section length");
        source.skipFully(length - 3);
    }

    private static void validateGrib1Grid(byte[] grid) throws IOException {
        if (grid.length == 32 && u(grid, 3) == 0 && u(grid, 4) == 255 && u(grid, 5) == 0) {
            if (number(grid, 6, 2) != 4096 || number(grid, 8, 2) != 1025 || signedMagnitude(grid, 10, 3) != 90000
                    || number(grid, 13, 3) != 0 || u(grid, 16) != 128 || signedMagnitude(grid, 17, 3) != -89200
                    || number(grid, 20, 3) != 356265 || number(grid, 23, 2) != 87 || number(grid, 25, 2) != 175
                    || u(grid, 27) != 0 || number(grid, 28, 4) != 0)
                throw unsupported("Uncharacterized GRIB1 regular latitude-longitude grid");
            return;
        }
        if (u(grid, 3) != 0 || u(grid, 5) != 4 || number(grid, 6, 2) != 0xffff || number(grid, 8, 2) < 2
                || signedMagnitude(grid, 10, 3) != 87864 || number(grid, 13, 3) != 0
                || signedMagnitude(grid, 17, 3) != -87864 || number(grid, 20, 3) < 350000
                || number(grid, 20, 3) >= 360000 || u(grid, 27) != 0)
            throw unsupported("Uncharacterized GRIB1 grid");
        long rows = number(grid, 8, 2), pl = number(grid, 4, 1) - 1;
        if (pl < 28 || pl + rows * 2 != grid.length)
            throw unsupported("Uncharacterized GRIB1 Gaussian grid layout");
        long points = 0;
        for (int i = (int) pl; i < grid.length; i += 2)
            if (number(grid, i, 2) == 0)
                throw invalid("Invalid GRIB1 Gaussian row point count");
            else
                points += number(grid, i, 2);
        if (points == 0)
            throw invalid("Invalid GRIB1 Gaussian grid point count");
    }

    private static long signedMagnitude(byte[] bytes, int offset, int width) throws IOException {
        long encoded = number(bytes, offset, width);
        long sign = 1L << (width * 8 - 1);
        long magnitude = encoded & (sign - 1);
        return (encoded & sign) == 0 ? magnitude : -magnitude;
    }

    private static Map<String, String> grib1Metadata(byte[] pds) throws IOException {
        if (u(pds, 4) != 98 || u(pds, 25) != 0 || u(pds, 40) != 1 || pds.length != 52)
            throw unsupported("Uncharacterized ECMWF GRIB1 identification or local definition");
        int table = u(pds, 3), parameter = u(pds, 8);
        if (table != 128)
            throw unsupported("Uncharacterized GRIB1 parameter table");
        String name = GribShortNameConcept.resolveGrib1(pds);

        int cls = u(pds, 41), type = u(pds, 42), stream = (int) number(pds, 43, 2);
        boolean operational = type == 9 && stream == 1025;
        boolean controlEnsemble = cls == 23 && type == 10 && stream == 1035;
        if ((cls != 1 && cls != 23) || (!operational && !controlEnsemble))
            throw unsupported("Uncharacterized GRIB1 IFS product");
        String expver = new String(pds, 45, 4, StandardCharsets.US_ASCII);
        if (!expver.matches("[0-9]{4}"))
            throw unsupported("Uncharacterized GRIB1 experiment version");

        LocalDateTime date;
        int century = u(pds, 24);
        if (century == 0)
            throw unsupported("GRIB1 century zero is not supported");
        try {
            date = LocalDateTime.of((century - 1) * 100 + u(pds, 12), u(pds, 13), u(pds, 14), u(pds, 15), u(pds, 16));
        } catch (DateTimeException ex) {
            throw invalid("Invalid GRIB1 reference time");
        }
        Map<String, String> result = new LinkedHashMap<>();
        result.put("domain", "g");
        result.put("date",
                String.format(Locale.ROOT, "%04d%02d%02d", date.getYear(), date.getMonthValue(), date.getDayOfMonth()));
        result.put("time", String.format(Locale.ROOT, "%02d%02d", date.getHour(), date.getMinute()));
        result.put("expver", expver);
        result.put("class", GribDefinitions.label("class", cls));
        result.put("type", GribDefinitions.label("type", type));
        result.put("stream", GribDefinitions.label("stream", stream));

        int levelType = u(pds, 9);
        long level = number(pds, 10, 2);
        if (levelType == 100) {
            result.put("levelist", Long.toString(level));
            result.put("levtype", "pl");
        } else if (levelType == 1 || levelType == 105) {
            result.put("levtype", "sfc");
        } else {
            throw unsupported("Uncharacterized GRIB1 level type");
        }

        if (u(pds, 17) != 1 || u(pds, 20) != 0 || u(pds, 19) != 0)
            throw unsupported("Uncharacterized GRIB1 time range");
        result.put("step", Integer.toString(u(pds, 18)));
        result.put("param", name);
        return result;
    }

    private static Map<String, String> metadata(byte[] header, byte[][] s) throws IOException {
        return metadata(header, s, null);
    }

    private static Map<String, String> metadata(byte[] header, byte[][] s, boolean[] warning) throws IOException {
        byte[] id = s[1], local = s[2], p = s[4];
        if (id.length != 21 || number(id, 5, 2) != 98 || number(id, 7, 2) != 0 || u(id, 11) != 1 || u(id, 18) != 0
                || u(id, 19) != 0)
            throw unsupported("Uncharacterized GRIB2 identification");
        if (local.length != 17 || number(local, 5, 2) != 1)
            throw unsupported("Uncharacterized ECMWF local section");
        String expver = new String(local, 13, 4, StandardCharsets.US_ASCII);
        if (!expver.matches("[0-9]{4}"))
            throw unsupported("Uncharacterized experiment version");
        validateGridAndBitmap(s[3], s[5], s[6]);
        LocalDateTime date;
        try {
            date = LocalDateTime.of((int) number(id, 12, 2), u(id, 14), u(id, 15), u(id, 16), u(id, 17));
        } catch (DateTimeException ex) {
            throw invalid("Invalid reference time");
        }

        if (date.getYear() < 1000 || date.getYear() > 9999)
            throw unsupported("Uncharacterized reference year");
        Map<String, String> result = new LinkedHashMap<>();
        result.put("domain", "g");
        result.put("date",
                String.format(Locale.ROOT, "%04d%02d%02d", date.getYear(), date.getMonthValue(), date.getDayOfMonth()));
        result.put("time", String.format(Locale.ROOT, "%02d%02d", date.getHour(), date.getMinute()));
        result.put("expver", expver);
        int cls = (int) number(local, 7, 2), type = (int) number(local, 9, 2);
        int stream = (int) number(local, 11, 2);
        if (cls == 51
                && ((type == 10 || type == 11) && (stream == 1035 || stream == AIFS_WAVE_ENSEMBLE_STREAM)
                        || (type == 17 || type == 18) && stream == 1035
                        || type == 9 && (stream == 1025 || stream == AIFS_WAVE_SINGLE_STREAM))
                && u(id, 9) == 36 && u(id, 10) == 0 && u(id, 20) == 10) {
            boolean single = type == 9;
            boolean wave = stream == AIFS_WAVE_ENSEMBLE_STREAM || stream == AIFS_WAVE_SINGLE_STREAM;
            result.put("class", "ai");
            boolean derived = type == 17 || type == 18;
            result.put("type", single ? "fc" : derived ? type == 17 ? "em" : "es" : type == 10 ? "cf" : "pf");
            result.put("stream", single ? wave ? "wave" : "oper" : wave ? "waef" : "enfo");
            byte[] product = p, period = null;
            if (derived) {
                // Ensemble mean (derivedForecast 0) or standard deviation (4): same parameters as the control member.
                product = derivedAsControl(p, type == 17 ? 0 : 4);
                type = 10;
            }
            if (wave && (number(p, 7, 2) == (single ? WAVE_PERIOD_DETERMINISTIC_TEMPLATE : WAVE_PERIOD_TEMPLATE))) {
                byte[][] split = splitWavePeriod(p);
                product = split[0];
                period = split[1];
            }
            aifs(header, id, product, s[3], date, type, single, period, result);
            if (single && wave)
                // ecCodes (mars/wave_domain.def) only labels the wave domain "g" for the IFS wave model (generating
                // process 104-120) or for grids starting at longitude 0; AIFS-single wave (process 5, longitude 180)
                // therefore stays "unknown".
                result.put("domain", "unknown");
            result.put("model", single ? "aifs-single" : "aifs-ens");
        } else if (cls == 1 && (type == 17 || type == 18) && stream == 1035 && u(id, 20) == 5
                && (u(id, 9) == 32 || u(id, 9) == 33) && u(id, 10) <= 1) {
            // Ensemble mean (derivedForecast 0) or standard deviation (2) of the IFS ensemble.
            result.put("class", "od");
            result.put("type", type == 17 ? "em" : "es");
            result.put("stream", "enfo");
            byte[] control = derivedAsControl(p, type == 17 ? 0 : 2);
            if (u(control, 13) != 161)
                throw unsupported("Uncharacterized IFS derived forecast template");
            byte[] normalized = Arrays.copyOf(control, 34);
            for (int i = 0; i < 4; i++)
                normalized[i] = (byte) (normalized.length >>> (24 - 8 * i));
            normalized[8] = 0;
            normalized[11] = 2;
            ifs(header, id, normalized, control, s[3], date, result, warning);
        } else if (cls == 1
                && (type == 9 && stream == 1025 && u(id, 20) == 1 || type == 11 && stream == 1035 && u(id, 20) == 4)
                && (u(id, 9) == 32 || u(id, 9) == 33) && u(id, 10) <= 1) {
            boolean ensemble = type == 11;
            result.put("class", "od");
            result.put("type", ensemble ? "pf" : "fc");
            result.put("stream", ensemble ? "enfo" : "oper");
            if (ensemble) {
                int template = (int) number(p, 7, 2);
                if ((template != 1 && template != 11) || !productLength(p, template == 1 ? 37 : 61) || u(p, 11) != 4
                        || u(p, 12) != 255 || u(p, 13) != 161 || u(p, 34) != 255 || u(p, 35) < 1 || u(p, 35) > 50
                        || u(p, 36) != 51)
                    throw unsupported("Uncharacterized IFS ensemble template");
                byte[] normalized = new byte[p.length - 3];
                System.arraycopy(p, 0, normalized, 0, 34);
                System.arraycopy(p, 37, normalized, 34, p.length - 37);
                for (int i = 0; i < 4; i++)
                    normalized[i] = (byte) (normalized.length >>> (24 - 8 * i));
                normalized[8] = (byte) (template == 1 ? 0 : 8);
                normalized[11] = 2;
                ifs(header, id, normalized, p, s[3], date, result, warning);
                result.put("number", Integer.toString(u(p, 35)));
            } else {
                ifs(header, id, p, p, s[3], date, result, warning);
            }
        } else if (cls == 1
                && (type == 9 && stream == AIFS_WAVE_SINGLE_STREAM && u(id, 20) == 1
                        || type == 11 && stream == AIFS_WAVE_ENSEMBLE_STREAM && u(id, 20) == 4)
                && (u(id, 9) == 32 || u(id, 9) == 33) && u(id, 10) <= 1) {
            boolean ensemble = type == 11;
            result.put("class", "od");
            result.put("type", ensemble ? "pf" : "fc");
            result.put("stream", ensemble ? "waef" : "wave");
            ifsWave(header, id, p, s[3], date, ensemble, result);
        } else if (cls == 51 && type == 30 && (stream == 1035 || stream == AIFS_WAVE_ENSEMBLE_STREAM) && u(id, 9) == 36
                && u(id, 10) == 0 && u(id, 20) == 10) {
            result.put("class", "ai");
            result.put("type", "ep");
            result.put("stream", stream == 1035 ? "enfo" : "waef");
            probability(header, id, p, s[3], date, 2, 2, result);
            result.put("model", "aifs-ens");
        } else if (cls == 1 && type == 30 && (stream == 1035 || stream == AIFS_WAVE_ENSEMBLE_STREAM)
                && (u(id, 9) == 32 || u(id, 9) == 33) && u(id, 10) <= 1 && u(id, 20) == 8) {
            result.put("class", "od");
            result.put("type", "ep");
            result.put("stream", stream == 1035 ? "enfo" : "waef");
            probability(header, id, p, s[3], date, 255, stream == 1035 ? 161 : 109, result);
        } else {
            throw unsupported("Uncharacterized ECMWF product");
        }
        return result;
    }

    /**
     * Probability forecasts (type ep): product definition templates 4.5 (instant) and 4.9 (over a time interval or, for
     * standardized anomalies, instant) with a fixed probability definition. The parameter name comes from the ecCodes
     * shortName concept, which takes the probability type and limits into account. As with ecCodes, mars.step is the
     * step range ("start-end") for these products.
     */
    private static void probability(byte[] header, byte[] id, byte[] p, byte[] grid, LocalDateTime date, int background,
            int process, Map<String, String> out) throws IOException {
        int template = (int) number(p, 7, 2);
        boolean interval = template == 9;
        if (template != 5 && !interval || !productLength(p, interval ? 71 : 47) || u(p, 11) != 5
                || u(p, 12) != background || u(p, 13) != process
                || number(p, 14, 3) != 0xffffffL && number(p, 14, 3) != 0 || u(p, 17) != 1 || u(p, 34) != 0
                || u(p, 35) != 0)
            throw unsupported("Uncharacterized probability product template");
        long start = number(p, 18, 4);
        long end = start;
        if (start > 999999)
            throw unsupported("Uncharacterized probability forecast time");
        if (interval) {
            int stat = u(p, 59), unit = u(p, 66);
            long increment = number(p, 67, 4);
            boolean timeIncrement = unit == 255 && increment == 0 || unit == 1 && increment == 12
                    || unit == 13 && (increment == 450 || increment == 225);
            if (number(p, 47, 2) < 1 || u(p, 54) != 1 || number(p, 55, 4) != 0 || stat > 10 || u(p, 60) != 2
                    || u(p, 61) != 1 || !timeIncrement)
                throw unsupported("Uncharacterized probability statistical interval");
            long duration = number(p, 62, 4);
            if (duration > 999999 || duration == 0 && stat != 10 || start == 0 && duration > 0)
                throw unsupported("Uncharacterized probability interval length");
            end += duration;
            if (end > 999999)
                throw unsupported("Uncharacterized probability forecast time");
            try {
                LocalDateTime endTime = LocalDateTime.of((int) number(p, 47, 2), u(p, 49), u(p, 50), u(p, 51), u(p, 52),
                        u(p, 53));
                if (!date.plusHours(end).equals(endTime))
                    throw invalid("Inconsistent probability interval end");
            } catch (DateTimeException ex) {
                throw invalid("Invalid probability interval end");
            }
        }
        int discipline = u(header, 6), surface = u(p, 22), second = u(p, 28);
        long first = number(p, 23, 5), last = number(p, 29, 5);
        if (second != 255 || last != 0xffffffffffL)
            throw unsupported("Uncharacterized probability level");
        if ((surface == 1 || surface == 101 && discipline == 10) && first == 0xffffffffffL) {
            out.put("levtype", "sfc");
        } else if (surface == 103 && u(p, 23) == 0 && number(p, 24, 4) > 0 && number(p, 24, 4) <= 100) {
            out.put("levtype", "sfc");
        } else if (surface == 100 && u(p, 23) == 0 && number(p, 24, 4) >= MIN_PRESSURE_LEVEL_PA
                && number(p, 24, 4) <= MAX_PRESSURE_LEVEL_PA && number(p, 24, 4) % 100 == 0) {
            out.put("levelist", Long.toString(number(p, 24, 4) / 100));
            out.put("levtype", "pl");
        } else {
            throw unsupported("Uncharacterized probability level");
        }
        out.put("step", end == start ? Long.toString(start) : start + "-" + end);
        out.put("param", GribShortNameConcept.resolve(header, id, p, grid));
    }

    private static void validateGridAndBitmap(byte[] grid, byte[] representation, byte[] bitmap) throws IOException {
        long points = number(grid, 6, 4);
        if (points == 0 || points == 0xffffffffL)
            throw invalid("Missing GRIB2 grid point count");
        if (Arrays.equals(grid, GRID_025) || Arrays.equals(grid, GRID_01)) {
            long nx = number(grid, 30, 4), ny = number(grid, 34, 4);
            if (nx == 0 || ny == 0 || nx == 0xffffffffL || ny == 0xffffffffL || nx > points / ny || nx * ny != points)
                throw invalid("Inconsistent GRIB2 grid point count");
        } else {
            validateReducedGaussianGrid(grid, points);
        }
        if (representation.length != 25 || number(representation, 9, 2) != 42)
            throw unsupported("Uncharacterized GRIB2 data representation");
        long values = number(representation, 5, 4);
        if (values == 0xffffffffL)
            throw invalid("Missing GRIB2 represented value count");
        int indicator = u(bitmap, 5);
        if (indicator == 255) {
            if (bitmap.length != 6 || values != points)
                throw invalid("Inconsistent GRIB2 absent bitmap");
        } else if (indicator == 0) {
            if (bitmap.length != 6L + (points + 7) / 8)
                throw invalid("Inconsistent GRIB2 bitmap length");
            long present = 0;
            for (int i = 6; i < bitmap.length; i++)
                present += Integer.bitCount(Byte.toUnsignedInt(bitmap[i]));
            if ((points % 8 != 0 && (u(bitmap, bitmap.length - 1) & ((1 << (8 - points % 8)) - 1)) != 0)
                    || present != values)
                throw invalid("Inconsistent GRIB2 bitmap values");
        } else {
            throw unsupported("Uncharacterized GRIB2 bitmap");
        }
    }

    private static void validateReducedGaussianGrid(byte[] grid, long points) throws IOException {
        int rows = (int) number(grid, 34, 4);
        if (number(grid, 12, 2) != 40 || grid.length != 72L + rows * 2L || u(grid, 5) != 0 || u(grid, 10) != 2
                || u(grid, 11) != 1 || (u(grid, 14) != 0 && u(grid, 14) != 6) || number(grid, 15, 1) != 255
                || number(grid, 16, 4) != 0xffffffffL || u(grid, 20) != 255 || number(grid, 21, 4) != 0xffffffffL
                || u(grid, 25) != 255 || number(grid, 26, 4) != 0xffffffffL || number(grid, 30, 4) != 0xffffffffL
                || rows < 2 || rows > 0xffff || (rows & 1) != 0 || number(grid, 38, 4) != 0
                || number(grid, 42, 4) != 0xffffffffL || number(grid, 50, 4) != 0 || u(grid, 54) != 0
                || number(grid, 59, 4) < 350000000L || number(grid, 59, 4) >= 360000000L
                || number(grid, 63, 4) != 0xffffffffL || number(grid, 67, 4) != rows / 2 || u(grid, 71) != 0)
            throw unsupported("Uncharacterized GRIB2 reduced Gaussian grid");
        long firstLatitude = signedMagnitude(grid, 46, 4);
        if (firstLatitude <= 0 || firstLatitude >= 90000000L || signedMagnitude(grid, 55, 4) != -firstLatitude)
            throw unsupported("Uncharacterized GRIB2 Gaussian latitude bounds");
        long actualPoints = 0;
        for (int i = 72; i < grid.length; i += 2) {
            long rowPoints = number(grid, i, 2);
            if (rowPoints == 0)
                throw invalid("Invalid GRIB2 Gaussian row point count");
            actualPoints += rowPoints;
        }
        if (actualPoints != points)
            throw invalid("Inconsistent GRIB2 Gaussian point count");
    }

    /**
     * Splits product definition template 4.104, which is template 4.1 with eleven wave-period-interval octets (12-22)
     * inserted after the parameter number, into the template 4.1 layout the common checks understand and the inserted
     * octets, from which the parameter concept selects the period-band shortName.
     */
    /**
     * Product definition template 4.2 (derived forecast over all members of an ensemble) re-expressed with the layout
     * of template 4.1 for a control member of a 51-member ensemble, so the parameter and level rules of the ensemble
     * products apply unchanged.
     */
    private static byte[] derivedAsControl(byte[] p, int derivedForecast) throws IOException {
        if (number(p, 7, 2) != 2 || !productLength(p, 36) || u(p, 11) != 4 || u(p, 34) != derivedForecast
                || u(p, 35) != 51)
            throw unsupported("Uncharacterized derived forecast template");
        byte[] result = Arrays.copyOf(p, 37);
        result[34] = 5;
        result[35] = 0;
        result[36] = 51;
        for (int i = 0; i < 4; i++)
            result[i] = (byte) (result.length >>> (24 - 8 * i));
        result[8] = 1;
        return result;
    }

    private static byte[][] splitWavePeriod(byte[] p) throws IOException {
        // Templates 4.103 (4.0 plus the wave-period octets) and 4.104 (4.1 plus them).
        boolean deterministic = number(p, 7, 2) == WAVE_PERIOD_DETERMINISTIC_TEMPLATE;
        if (!productLength(p, deterministic ? 45 : 48))
            throw unsupported("Uncharacterized wave product template");
        byte[] period = Arrays.copyOfRange(p, 11, 22);
        byte[] product = new byte[p.length - 11];
        System.arraycopy(p, 0, product, 0, 11);
        System.arraycopy(p, 22, product, 11, p.length - 22);
        for (int i = 0; i < 4; i++)
            product[i] = (byte) (product.length >>> (24 - 8 * i));
        product[7] = 0;
        product[8] = (byte) (deterministic ? 0 : 1);
        return new byte[][] { product, period };
    }

    /**
     * IFS wave products (streams wave and waef, class od): instantaneous fields at the sea surface (templates 4.0, 4.1
     * and, with a wave-period interval, 4.104). The ensemble type is "unspecified" (255) for these streams.
     */
    private static void ifsWave(byte[] header, byte[] id, byte[] p, byte[] grid, LocalDateTime date, boolean ensemble,
            Map<String, String> out) throws IOException {
        byte[] product = p, period = null;
        if (number(p, 7, 2) == WAVE_PERIOD_TEMPLATE) {
            byte[][] split = splitWavePeriod(p);
            product = split[0];
            period = split[1];
        }
        int template = (int) number(product, 7, 2);
        if (template != 0 && template != 1 || !productLength(product, template == 0 ? 34 : 37)
                || u(product, 11) != (ensemble ? 4 : 2) || u(product, 12) != 255 || u(product, 13) != 109
                || number(product, 14, 3) != 0 && number(product, 14, 3) != 0xffffffL || u(product, 17) != 1
                || number(product, 18, 4) > 999999)
            throw unsupported("Uncharacterized IFS wave product template");
        if (template == 1) {
            int members = u(product, 36);
            if (u(product, 34) != 255 || (ensemble ? u(product, 35) < 1 || u(product, 35) > 50 || members != 51
                    : u(product, 35) != 0 || members != 0))
                throw unsupported("Uncharacterized IFS wave ensemble definition");
        } else if (ensemble) {
            throw unsupported("Uncharacterized IFS wave ensemble definition");
        }
        // Surface (1, no scale/value), mean sea level (101, 0/0) or 10 m above ground (103, 0/10), no second surface.
        int surface = u(product, 22);
        boolean level = surface == 1 && number(product, 23, 5) == 0xffffffffffL
                || surface == 101 && u(product, 23) == 0 && number(product, 24, 4) == 0
                || surface == 103 && u(product, 23) == 0 && number(product, 24, 4) == 10;
        if (u(header, 6) != 10 && u(header, 6) != 0 || !level || u(product, 28) != 255
                || number(product, 29, 5) != 0xffffffffffL)
            throw unsupported("Uncharacterized IFS wave level");
        String name = GribShortNameConcept.resolve(header, id, product, grid, period);
        out.put("levtype", "sfc");
        out.put("step", Long.toString(number(product, 18, 4)));
        out.put("param", name);
        if (ensemble)
            out.put("number", Integer.toString(u(product, 35)));
    }

    private static void aifs(byte[] header, byte[] id, byte[] p, byte[] grid, LocalDateTime date, int type,
            boolean single, byte[] wave, Map<String, String> out) throws IOException {
        int template = (int) number(p, 7, 2);
        boolean interval = template == (single ? 8 : 11);
        if ((template != (single ? 0 : 1) && !interval)
                || !productLength(p, interval ? single ? 58 : 61 : single ? 34 : 37) || u(p, 11) != (single ? 2 : 4)
                || u(p, 12) != (single ? 1 : 2) || u(p, 13) != (single ? 5 : 2) || number(p, 14, 3) != 0xffffffL
                || u(p, 17) != 1 || !single && (u(p, 36) != 51 || u(p, 34) != (type == 10 ? 5 : 6)
                        || (type == 10 ? u(p, 35) != 0 : u(p, 35) < 1 || u(p, 35) > 50)))
            throw unsupported("Uncharacterized AIFS product template");
        long start = number(p, 18, 4);
        if (start > 999999)
            throw unsupported("Uncharacterized AIFS forecast time");
        long step = start;
        if (interval) {
            int t = single ? 34 : 37;
            if (u(p, t + 7) != 1 || number(p, t + 8, 4) != 0 || u(p, t + 12) != 1 || u(p, t + 13) != 2
                    || u(p, t + 14) != 1 || u(p, t + 19) != 255 || number(p, t + 20, 4) != 0)
                throw unsupported("Uncharacterized AIFS statistical interval");
            long duration = number(p, t + 15, 4);
            if (duration > Integer.MAX_VALUE)
                throw unsupported("Uncharacterized AIFS interval length");
            step += duration;
            if (step > 999999)
                throw unsupported("Uncharacterized AIFS forecast time");
            try {
                LocalDateTime end = LocalDateTime.of((int) number(p, t, 2), u(p, t + 2), u(p, t + 3), u(p, t + 4),
                        u(p, t + 5), u(p, t + 6));
                if (!date.plusHours(step).equals(end))
                    throw invalid("Inconsistent AIFS interval end");
            } catch (DateTimeException ex) {
                throw invalid("Invalid AIFS interval end");
            }
        }
        int discipline = u(header, 6), category = u(p, 9), parameter = u(p, 10);
        int surface = u(p, 22), second = u(p, 28);
        long first = number(p, 23, 5), last = number(p, 29, 5);
        String name = null;
        if (!interval && discipline == 0 && surface == 100 && second == 255 && last == 0xffffffffffL && u(p, 23) == 0
                && number(p, 24, 4) >= MIN_PRESSURE_LEVEL_PA && number(p, 24, 4) <= MAX_PRESSURE_LEVEL_PA
                && number(p, 24, 4) % 100 == 0) {
            // ecCodes 2.50.2 pre-MTG2 shortName rules: r/vo/d competitors require statistical processing
            // (absent from templates 0/1) or height; gh's competitor requires a surface, not pressure.
            name = switch (category * 256 + parameter) {
            case 0 -> "t";
            case 256 -> "q";
            case 257 -> "r";
            case 2 * 256 + 2 -> "u";
            case 2 * 256 + 3 -> "v";
            case 2 * 256 + 8 -> "w";
            case 2 * 256 + 12 -> "vo";
            case 2 * 256 + 13 -> "d";
            case 3 * 256 + 4 -> "z";
            case 3 * 256 + 5 -> "gh";
            default -> null;
            };
            if (name == null)
                name = GribShortNameConcept.resolve(header, id, p, grid, wave);
            out.put("levelist", Long.toString(number(p, 24, 4) / 100));
            out.put("levtype", "pl");
        } else if (!interval && discipline == 0 && surface == 100 && second == 255 && last == 0xffffffffffL
                && scaledPressureLevel(p) > 0) {
            out.put("levelist", Long.toString(scaledPressureLevel(p)));
            out.put("levtype", "pl");
            name = GribShortNameConcept.resolve(header, id, p, grid, wave);
        } else if (!interval && discipline == 0 && second == 255 && last == 0xffffffffffL
                && characterizedVertical(surface, p)) {
            out.put("levelist", Long.toString(verticalLevel(surface, p)));
            out.put("levtype", verticalType(surface));
            name = GribShortNameConcept.resolve(header, id, p, grid, wave);
        } else if (!interval && discipline == 2 && surface == 151 && second == 151 && u(p, 23) == 0 && u(p, 29) == 0
                && number(p, 24, 4) < 2 && number(p, 30, 4) == number(p, 24, 4) + 1) {
            name = category == 0 && parameter == 25 ? "vsw" : category == 3 && parameter == 18 ? "sot" : null;
            out.put("levelist", Long.toString(number(p, 30, 4)));
            out.put("levtype", "sol");
        } else {
            out.put("levtype", "sfc");
            if (!interval && discipline == 0 && second == 255 && last == 0xffffffffffL) {
                if (surface == 1 && first == 0xffffffffffL)
                    name = category == 3 && parameter == 0 ? "sp" : category == 0 && parameter == 17 ? "skt"
                            : category == 1 && parameter == 121 ? "fscov" : null;
                else if (surface == 101 && first == 0xffffffffffL && category == 3 && parameter == 0)
                    name = "msl";
                else if (surface == 103 && u(p, 23) == 0) {
                    long height = number(p, 24, 4);
                    if (category == 2 && (parameter == 2 || parameter == 3) && (height == 10 || height == 100))
                        name = height + (parameter == 2 ? "u" : "v");
                    else if (height == 2 && category == 0)
                        name = parameter == 0 ? "2t" : parameter == 6 ? "2d" : null;
                }
            } else if (!interval && discipline == 0) {
                if (surface == 1 && first == 0xffffffffffL && second == 8 && last == 0xffffffffffL)
                    name = category == 1 && parameter == 51 ? "tcw" : category == 6 && parameter == 1 ? "tcc" : null;
                else if (category == 6 && parameter == 3 && surface == 1 && first == 0xffffffffffL && second == 100
                        && last == 80000)
                    name = "lcc";
                else if (category == 6 && parameter == 4 && surface == 100 && first == 80000 && second == 100
                        && last == 45000)
                    name = "mcc";
                else if (category == 6 && parameter == 5 && surface == 100 && first == 45000 && second == 8
                        && last == 0xffffffffffL)
                    name = "hcc";
            } else if (interval && surface == 1 && first == 0xffffffffffL && second == 255 && last == 0xffffffffffL) {
                if (discipline == 0)
                    name = switch (category * 256 + parameter) {
                    case 4 * 256 + 7 -> "ssrd";
                    case 5 * 256 + 3 -> "strd";
                    case 1 * 256 + 37 -> "cp";
                    case 1 * 256 + 53 -> "sf";
                    case 1 * 256 + 52 -> "tp";
                    default -> null;
                    };
                else if (discipline == 2 && category == 0 && parameter == 42)
                    name = "rowe";
            }
        }
        if (name == null && !interval && discipline == 10 && surface == 102 && u(p, 23) == 0 && number(p, 24, 4) == 10
                && second == 255 && last == 0xffffffffffL)
            // Wave parameters on the 10 m height-above-sea level (e.g. cdww): MARS levtype sfc, without a levelist.
            name = GribShortNameConcept.resolve(header, id, p, grid, wave);
        if (name == null && discipline == 0 && surface == 103 && scaledWhole(p, 1000) >= 0 && second == 255
                && last == 0xffffffffffL)
            name = GribShortNameConcept.resolve(header, id, p, grid, wave);
        if (name == null && surface == 1 && first == 0xffffffffffL && second == 255 && last == 0xffffffffffL)
            name = GribShortNameConcept.resolve(header, id, p, grid, wave);
        if (name == null)
            throw unsupported("Uncharacterized AIFS parameter or level");
        if (type == 11)
            out.put("number", Integer.toString(u(p, 35)));
        out.put("step", Long.toString(step));
        out.put("param", GribShortNameConcept.resolve(header, id, p, grid, wave));
    }

    private static void ifs(byte[] header, byte[] id, byte[] p, byte[] conceptProduct, byte[] grid, LocalDateTime date,
            Map<String, String> out, boolean[] warning) throws IOException {
        int template = (int) number(p, 7, 2);
        if ((template != 0 && template != 8) || !productLength(p, template == 0 ? 34 : 58) || u(p, 11) != 2
                || u(p, 12) != 255 || u(p, 13) != 161 || (number(p, 14, 3) != 0 && number(p, 14, 3) != 0xffffffL)
                || u(p, 17) != 1 || number(p, 18, 4) > Integer.MAX_VALUE)
            throw unsupported("Uncharacterized IFS product template");
        long step = number(p, 18, 4);
        if (step > 999999)
            throw unsupported("Uncharacterized IFS forecast time");
        int stat = -1;
        if (template == 8) {
            if (u(p, 41) != 1 || number(p, 42, 4) != 0 || u(p, 47) != 2 || u(p, 48) != 1 || u(p, 53) != 13
                    || number(p, 54, 4) != 450 && number(p, 54, 4) != 225 || number(p, 49, 4) > Integer.MAX_VALUE)
                throw unsupported("Uncharacterized IFS statistical interval");
            stat = u(p, 46);
            step += number(p, 49, 4);
            if (step > 999999)
                throw unsupported("Uncharacterized IFS forecast time");
            try {
                LocalDateTime end = LocalDateTime.of((int) number(p, 34, 2), u(p, 36), u(p, 37), u(p, 38), u(p, 39),
                        u(p, 40));
                if (!date.plusHours(step).equals(end)) {
                    boolean zeroHourExtremum = conceptProduct == p && u(id, 9) == 32 && u(id, 10) == 0
                            && u(header, 6) == 0 && u(p, 9) == 0 && u(p, 10) == 0 && u(p, 22) == 103 && u(p, 23) == 0
                            && number(p, 24, 4) == 2 && u(p, 28) == 255 && number(p, 29, 5) == 0xffffffffffL
                            && number(p, 18, 4) == 0 && number(p, 49, 4) == 3 && (stat == 2 || stat == 3)
                            && date.equals(end);
                    if (!zeroHourExtremum)
                        throw invalid("Inconsistent IFS interval end");
                    if (warning != null)
                        warning[0] = true;
                }
            } catch (DateTimeException ex) {
                throw invalid("Invalid IFS interval end");
            }
        }
        String name = null;
        int discipline = u(header, 6), table = u(id, 10), category = u(p, 9), parameter = u(p, 10);
        int surface = u(p, 22), second = u(p, 28);
        long first = number(p, 23, 5), last = number(p, 29, 5);
        String level = "sfc";
        if (template == 0 && table == 0 && discipline == 0 && surface == 100 && second == 255 && last == 0xffffffffffL
                && u(p, 23) == 0 && number(p, 24, 4) >= MIN_PRESSURE_LEVEL_PA
                && number(p, 24, 4) <= MAX_PRESSURE_LEVEL_PA && number(p, 24, 4) % 100 == 0) {
            name = switch (category * 256 + parameter) {
            case 0 -> "t";
            case 256 -> "q";
            case 257 -> "r";
            case 2 * 256 + 2 -> "u";
            case 2 * 256 + 3 -> "v";
            case 2 * 256 + 8 -> "w";
            case 2 * 256 + 12 -> "vo";
            case 2 * 256 + 13 -> "d";
            case 3 * 256 + 4 -> "z";
            case 3 * 256 + 5 -> "gh";
            default -> null;
            };
            if (name == null)
                name = GribShortNameConcept.resolve(header, id, conceptProduct, grid);
            level = "pl";
            out.put("levelist", Long.toString(number(p, 24, 4) / 100));
        } else if (template == 0 && table == 0 && discipline == 0 && surface == 100 && second == 255
                && last == 0xffffffffffL && scaledPressureLevel(p) > 0) {
            level = "pl";
            out.put("levelist", Long.toString(scaledPressureLevel(p)));
            name = GribShortNameConcept.resolve(header, id, conceptProduct, grid);
        } else if (template == 0 && table == 0 && discipline == 0 && second == 255 && last == 0xffffffffffL
                && characterizedVertical(surface, p)) {
            level = verticalType(surface);
            out.put("levelist", Long.toString(verticalLevel(surface, p)));
            name = GribShortNameConcept.resolve(header, id, conceptProduct, grid);
        } else if (template == 0 && table == 0 && discipline == 2 && surface == 151 && second == 151 && u(p, 23) == 0
                && u(p, 29) == 0 && number(p, 24, 4) < 4 && number(p, 30, 4) == number(p, 24, 4) + 1) {
            name = category == 0 && parameter == 25 ? "vsw" : category == 3 && parameter == 18 ? "sot" : null;
            level = "sol";
            out.put("levelist", Long.toString(number(p, 30, 4)));
        } else if (template == 0 && second == 255 && last == 0xffffffffffL) {
            if (discipline == 0 && table == 0 && surface == 101 && first == 0xffffffffffL && category == 3
                    && parameter == 0)
                name = "msl";
            else if (discipline == 0 && table == 0 && surface == 103 && u(p, 23) == 0) {
                long height = number(p, 24, 4);
                if (category == 2 && (parameter == 2 || parameter == 3) && (height == 10 || height == 100))
                    name = height + (parameter == 2 ? "u" : "v");
                else if (height == 2 && category == 0)
                    name = parameter == 0 ? "2t" : parameter == 6 ? "2d" : null;
            } else if (surface == 1 && first == 0xffffffffffL) {
                if (discipline == 0 && table == 0) {
                    name = switch (category * 256 + parameter) {
                    case 3 * 256 -> "sp";
                    case 17 -> "skt";
                    case 1 * 256 + 19 -> "ptype";
                    case 1 * 256 + 52 -> "tprate";
                    case 1 * 256 + 61 -> "rsn";
                    default -> null;
                    };
                } else if (discipline == 0 && table == 1) {
                    name = switch (category * 256 + parameter) {
                    case 6 * 256 + 193 -> "lcc";
                    case 6 * 256 + 194 -> "mcc";
                    case 6 * 256 + 195 -> "hcc";
                    case 19 * 256 + 192 -> "asn";
                    case 1 * 256 + 254 -> "sd";
                    default -> null;
                    };
                } else if (discipline == 2 && table == 0 && category == 0 && parameter == 0)
                    name = "lsm";
                else if (discipline == 10 && table == 0) {
                    name = switch (category * 256 + parameter) {
                    case 2 * 256 + 1 -> "sithick";
                    case 3 * 256 + 1 -> "zos";
                    case 3 * 256 + 14 -> "sve";
                    case 3 * 256 + 15 -> "svn";
                    default -> null;
                    };
                }
            } else if (discipline == 0 && table == 0 && surface == 17 && first == 0xffffffffffL && category == 7
                    && parameter == 6)
                name = "mucape";
        } else if (template == 0 && discipline == 0 && surface == 1 && first == 0xffffffffffL && second == 8
                && last == 0xffffffffffL) {
            if (table == 0 && category == 1) {
                name = switch (parameter) {
                case 45 -> "tcrw";
                case 51 -> "tcw";
                case 64 -> "tcwv";
                case 69 -> "tclw";
                case 70 -> "tciw";
                default -> null;
                };
            } else if (table == 1 && category == 6 && parameter == 192)
                name = "tcc";
        } else if (template == 8 && second == 255 && last == 0xffffffffffL) {
            if (discipline == 0 && table == 0 && surface == 103 && u(p, 23) == 0) {
                long height = number(p, 24, 4);
                if (height == 10 && category == 2 && parameter == 22 && stat == 2)
                    name = number(p, 49, 4) == 3 ? "10fg3" : "10fg";
                else if (height == 2 && category == 0 && parameter == 0 && number(p, 49, 4) == 3)
                    name = stat == 2 ? "mx2t3" : stat == 3 ? "mn2t3" : null;
            } else if (first == 0xffffffffffL && stat == 1 && (surface == 1 || surface == 8)) {
                if (discipline == 0 && table == 0) {
                    if (surface == 8 && category == 5 && parameter == 5)
                        name = "ttr";
                    else if (surface == 1)
                        name = switch (category * 256 + parameter) {
                        case 2 * 256 + 62 -> "ewss";
                        case 2 * 256 + 63 -> "nsss";
                        case 4 * 256 + 7 -> "ssrd";
                        case 4 * 256 + 9 -> "ssr";
                        case 5 * 256 + 3 -> "strd";
                        case 5 * 256 + 5 -> "str";
                        default -> null;
                        };
                } else if (surface == 1 && discipline == 0 && table == 1 && category == 1)
                    name = parameter == 193 ? "tp" : parameter == 195 ? "cp" : parameter == 198 ? "sf" : null;
                else if (surface == 1 && discipline == 2 && table == 1 && category == 0 && parameter == 201)
                    name = "ro";
            }
        }
        if (name == null && table == 0 && discipline == 0 && surface == 103 && scaledWhole(p, 1000) >= 0
                && second == 255 && last == 0xffffffffffL)
            name = GribShortNameConcept.resolve(header, id, conceptProduct, grid);
        if (name == null && surface == 1 && first == 0xffffffffffL && second == 255 && last == 0xffffffffffL)
            name = GribShortNameConcept.resolve(header, id, conceptProduct, grid);
        if (name == null)
            throw unsupported("Uncharacterized IFS parameter or level");
        out.put("step", Long.toString(step));
        out.put("levtype", level);
        out.put("param", GribShortNameConcept.resolve(header, id, conceptProduct, grid));
    }

    private static boolean characterizedVertical(int surface, byte[] product) throws IOException {
        long value = number(product, 24, 4);
        int scale = u(product, 23);
        return (surface == 105 || surface == 107) && scaledWhole(product, 9999) > 0
                || surface == 109 && value >= 1 && value <= 9999 && scale <= 9;
    }

    private static boolean productLength(byte[] product, int fixedLength) throws IOException {
        long coordinates = number(product, 5, 2);
        return product.length == fixedLength + coordinates * 4 && (coordinates == 0 || u(product, 22) == 105);
    }

    private static String verticalType(int surface) {
        return surface == 105 ? "ml" : surface == 107 ? "pt" : "pv";
    }

    private static long verticalLevel(int surface, byte[] product) throws IOException {
        long value = number(product, 24, 4);
        if (surface == 109)
            for (int power = u(product, 23); power < 9; power++)
                value *= 10;
        return surface == 109 ? value : scaledWhole(product, 9999);
    }

    private static long scaledPressureLevel(byte[] product) throws IOException {
        int scale = u(product, 23);
        if (scale < 1 || scale > 3)
            return -1;
        long pressure = scaledWhole(product, MAX_PRESSURE_LEVEL_PA);
        return pressure >= MIN_PRESSURE_LEVEL_PA && pressure % 100 == 0 ? pressure / 100 : -1;
    }

    private static long scaledWhole(byte[] product, long maximum) throws IOException {
        int scale = u(product, 23);
        if (scale > 3)
            return -1;
        long divisor = 1;
        for (int power = 0; power < scale; power++)
            divisor *= 10;
        long value = number(product, 24, 4);
        return value % divisor == 0 && value / divisor <= maximum ? value / divisor : -1;
    }

    private static int u(byte[] bytes, int offset) throws IOException {
        if (offset >= bytes.length)
            throw invalid("Truncated GRIB metadata");
        return Byte.toUnsignedInt(bytes[offset]);
    }

    private static long number(byte[] bytes, int offset, int width) throws IOException {
        long value = 0;
        for (int i = 0; i < width; i++)
            value = (value << 8) | u(bytes, offset + i);
        return value;
    }

    private static GribException invalid(String message) {
        return new GribException(GribException.Kind.VALIDATION, message);
    }

    private static GribException unsupported(String message) {
        return new GribException(GribException.Kind.UNSUPPORTED, message);
    }

    private static Map<String, String> rawFields(byte[] prefix, int edition) throws IOException {
        Map<String, String> raw = new LinkedHashMap<>();
        raw.put("edition", Integer.toString(edition));
        if (edition == 1) {
            if (prefix.length >= 20 && number(prefix, 8, 3) >= 12) {
                raw.put("tableVersion", Long.toString(number(prefix, 11, 1)));
                raw.put("centre", Long.toString(number(prefix, 12, 1)));
                raw.put("parameterNumber", Long.toString(number(prefix, 16, 1)));
                raw.put("typeOfLevel", Long.toString(number(prefix, 17, 1)));
                raw.put("encodedLevel", Long.toString(number(prefix, 18, 2)));
            }
            return raw;
        }
        raw.put("discipline", Long.toString(number(prefix, 6, 1)));
        int pos = 16;
        while (pos <= prefix.length - 5) {
            long length = number(prefix, pos, 4);
            int section = u(prefix, pos + 4);
            if (length < 5)
                break;
            int available = (int) Math.min(length, prefix.length - pos);
            if (section == 1 && available >= 12) {
                raw.putIfAbsent("centre", Long.toString(number(prefix, pos + 5, 2)));
                raw.putIfAbsent("subCentre", Long.toString(number(prefix, pos + 7, 2)));
                raw.putIfAbsent("tablesVersion", Long.toString(number(prefix, pos + 9, 1)));
                raw.putIfAbsent("localTablesVersion", Long.toString(number(prefix, pos + 10, 1)));
            } else if (section == 3 && available >= 14) {
                raw.putIfAbsent("first.gridDefinitionTemplateNumber", Long.toString(number(prefix, pos + 12, 2)));
            } else if (section == 4 && available >= 9) {
                int template = (int) number(prefix, pos + 7, 2);
                raw.putIfAbsent("first.productDefinitionTemplateNumber", Integer.toString(template));
                if (available >= 11) {
                    boolean common = template == 0 || template == 1 || template == 8 || template == 11;
                    raw.putIfAbsent(common ? "first.parameterCategory" : "first.section4.octet10",
                            Long.toString(number(prefix, pos + 9, 1)));
                    raw.putIfAbsent(common ? "first.parameterNumber" : "first.section4.octet11",
                            Long.toString(number(prefix, pos + 10, 1)));
                }
                if ((template == 0 || template == 1 || template == 8 || template == 11) && available >= 34) {
                    raw.putIfAbsent("first.typeOfFirstFixedSurface", Long.toString(number(prefix, pos + 22, 1)));
                    raw.putIfAbsent("first.scaleFactorOfFirstFixedSurface", Long.toString(number(prefix, pos + 23, 1)));
                    raw.putIfAbsent("first.scaledValueOfFirstFixedSurface", Long.toString(number(prefix, pos + 24, 4)));
                    raw.putIfAbsent("first.typeOfSecondFixedSurface", Long.toString(number(prefix, pos + 28, 1)));
                }
            }
            if (length > prefix.length - pos)
                break;
            pos += (int) length;
        }
        return raw;
    }

    /**
     * Best-effort, uncharacterized decoding of one GRIB2 field's sections, for fields that cannot be indexed. Only
     * fixed-layout octets of well-known templates are read; every value is bounds-checked and a failure keeps what was
     * already decoded. Nothing here is validated or interpreted beyond naming the octets, and none of it is used to
     * decide whether a field is supported.
     */
    private static Map<String, String> decode(byte[] header, byte[][] prefixes, byte[][] sections) {
        Map<String, String> out = new LinkedHashMap<>();
        try {
            decodeInto(out, header, prefixes, sections);
        } catch (IOException | RuntimeException ex) {
            // Partial information is still useful.
        }
        return out.isEmpty() ? null : out;
    }

    private static void decodeInto(Map<String, String> out, byte[] header, byte[][] prefixes, byte[][] sections)
            throws IOException {
        byte[] id = prefixes[1], local = prefixes[2], grid = prefixes[3], p = prefixes[4], rep = prefixes[5],
                bitmap = prefixes[6];
        out.put("discipline", Long.toString(number(header, 6, 1)));
        if (id != null && id.length >= 21) {
            out.put("significanceOfReferenceTime", Long.toString(number(id, 11, 1)));
            out.put("dataDate", String.format(Locale.ROOT, "%04d%02d%02d", number(id, 12, 2), u(id, 14), u(id, 15)));
            out.put("dataTime", String.format(Locale.ROOT, "%02d%02d", u(id, 16), u(id, 17)));
            out.put("productionStatusOfProcessedData", Long.toString(number(id, 19, 1)));
            out.put("typeOfProcessedData", Long.toString(number(id, 20, 1)));
        }
        if (local != null && local.length == 17 && number(local, 5, 2) == 1) {
            out.put("class", label("class", number(local, 7, 2)));
            out.put("type", label("type", number(local, 9, 2)));
            out.put("stream", label("stream", number(local, 11, 2)));
            String expver = new String(local, 13, 4, StandardCharsets.US_ASCII);
            if (expver.matches("[A-Za-z0-9]{4}"))
                out.put("expver", expver);
        }
        if (p != null && p.length >= 11) {
            int template = (int) number(p, 7, 2);
            out.put("productDefinitionTemplateNumber", Integer.toString(template));
            out.put("parameterCategory", Long.toString(number(p, 9, 1)));
            out.put("parameterNumber", Long.toString(number(p, 10, 1)));
            decodeProduct(out, p, template);
            decodeShortName(out, header, sections, template);
        }
        if (grid != null && grid.length >= 14) {
            int template = (int) number(grid, 12, 2);
            out.put("gridDefinitionTemplateNumber", Integer.toString(template));
            out.put("numberOfDataPoints", Long.toString(number(grid, 6, 4)));
            if (template == 0 && grid.length >= 72) {
                out.put("Ni", Long.toString(number(grid, 30, 4)));
                out.put("Nj", Long.toString(number(grid, 34, 4)));
                out.put("latitudeOfFirstGridPointInDegrees", degrees(signedMagnitude(grid, 46, 4)));
                out.put("longitudeOfFirstGridPointInDegrees", degrees(number(grid, 50, 4)));
                out.put("latitudeOfLastGridPointInDegrees", degrees(signedMagnitude(grid, 55, 4)));
                out.put("longitudeOfLastGridPointInDegrees", degrees(number(grid, 59, 4)));
                out.put("iDirectionIncrementInDegrees", degrees(number(grid, 63, 4)));
                out.put("jDirectionIncrementInDegrees", degrees(number(grid, 67, 4)));
                out.put("scanningMode", Long.toString(number(grid, 71, 1)));
            }
        }
        if (rep != null && rep.length >= 11) {
            int template = (int) number(rep, 9, 2);
            out.put("dataRepresentationTemplateNumber", Integer.toString(template));
            out.put("numberOfValues", Long.toString(number(rep, 5, 4)));
            String packing = switch (template) {
            case 0 -> "grid_simple";
            case 2 -> "grid_complex";
            case 3 -> "grid_complex_spatial_differencing";
            case 40 -> "grid_jpeg";
            case 41 -> "grid_png";
            case 42 -> "grid_ccsds";
            case 50 -> "spectral_simple";
            case 51 -> "spectral_complex";
            default -> null;
            };
            if (packing != null)
                out.put("packingType", packing);
            if ((template == 0 || template == 2 || template == 3 || template == 40 || template == 41 || template == 42)
                    && rep.length >= 20)
                out.put("bitsPerValue", Long.toString(number(rep, 19, 1)));
        }
        if (bitmap != null && bitmap.length >= 6)
            out.put("bitmapIndicator", Long.toString(number(bitmap, 5, 1)));
    }

    /**
     * The common time, level, ensemble and wave-period octets of product definition templates 4.0, 1, 8, 11 and 104.
     */
    private static void decodeProduct(Map<String, String> out, byte[] p, int template) throws IOException {
        if (template != 0 && template != 1 && template != 8 && template != 11 && template != WAVE_PERIOD_TEMPLATE)
            return;
        int shift = 0;
        if (template == WAVE_PERIOD_TEMPLATE) {
            if (p.length < 48)
                return;
            shift = 11;
            out.put("typeOfWavePeriodInterval", Long.toString(number(p, 11, 1)));
            out.put("scaleFactorOfLowerWavePeriodLimit", scaleFactor(p, 12));
            out.put("scaledValueOfLowerWavePeriodLimit", scaledValue(p, 13));
            out.put("scaleFactorOfUpperWavePeriodLimit", scaleFactor(p, 17));
            out.put("scaledValueOfUpperWavePeriodLimit", scaledValue(p, 18));
        } else if (p.length < 34) {
            return;
        }
        out.put("typeOfGeneratingProcess", Long.toString(number(p, 11 + shift, 1)));
        out.put("indicatorOfUnitOfTimeRange", Long.toString(number(p, 17 + shift, 1)));
        out.put("forecastTime", Long.toString(number(p, 18 + shift, 4)));
        out.put("typeOfFirstFixedSurface", Long.toString(number(p, 22 + shift, 1)));
        out.put("scaleFactorOfFirstFixedSurface", scaleFactor(p, 23 + shift));
        out.put("scaledValueOfFirstFixedSurface", scaledValue(p, 24 + shift));
        out.put("typeOfSecondFixedSurface", Long.toString(number(p, 28 + shift, 1)));
        out.put("scaleFactorOfSecondFixedSurface", scaleFactor(p, 29 + shift));
        out.put("scaledValueOfSecondFixedSurface", scaledValue(p, 30 + shift));
        if ((template == 1 || template == 11 || template == WAVE_PERIOD_TEMPLATE) && p.length >= 37 + shift) {
            out.put("typeOfEnsembleForecast", Long.toString(number(p, 34 + shift, 1)));
            out.put("perturbationNumber", Long.toString(number(p, 35 + shift, 1)));
            out.put("numberOfForecastsInEnsemble", Long.toString(number(p, 36 + shift, 1)));
        }
        if ((template == 8 || template == 11) && p.length >= 53 + (template == 11 ? 3 : 0)) {
            int extra = template == 11 ? 3 : 0;
            out.put("typeOfStatisticalProcessing", Long.toString(number(p, 46 + extra, 1)));
            out.put("lengthOfTimeRange", Long.toString(number(p, 49 + extra, 4)));
        }
    }

    /** The shortName from the bundled ecCodes concepts, when the product template is one they are evaluated for. */
    private static void decodeShortName(Map<String, String> out, byte[] header, byte[][] sections, int template) {
        if (sections[1] == null || sections[3] == null || sections[4] == null)
            return;
        try {
            byte[] product = sections[4], period = null;
            if (template == WAVE_PERIOD_TEMPLATE) {
                byte[][] split = splitWavePeriod(product);
                product = split[0];
                period = split[1];
            }
            out.put("shortName", GribShortNameConcept.resolve(header, sections[1], product, sections[3], period));
        } catch (IOException | RuntimeException ex) {
            // Not resolvable for this product: leave it out.
        }
    }

    private static String label(String name, long code) {
        try {
            return GribDefinitions.label(name, code);
        } catch (IOException ex) {
            return Long.toString(code);
        }
    }

    private static String scaleFactor(byte[] bytes, int offset) throws IOException {
        long encoded = number(bytes, offset, 1);
        return encoded == 255 ? "missing" : Long.toString((encoded & 0x80) == 0 ? encoded : -(encoded & 0x7f));
    }

    private static String scaledValue(byte[] bytes, int offset) throws IOException {
        long encoded = number(bytes, offset, 4);
        return encoded == 0xffffffffL ? "missing" : Long.toString(encoded);
    }

    /**
     * Geographic extent of a regular (template 0) or Gaussian (template 40) latitude/longitude grid, from the first and
     * last grid points. Stored under hidden keys (leading underscore, so they stay out of field identities) for the map
     * viewer: {@code _grid.extent} is {@code west,south,east,north} in degrees, east possibly above 180.
     */
    private static void gridExtent(Map<String, String> raw, byte[] grid) throws IOException {
        if (grid.length < 72)
            return;
        int template = (int) number(grid, 12, 2);
        if (template != 0 && template != 40)
            return;
        long basic = number(grid, 38, 4), subdivisions = number(grid, 42, 4);
        double unit = basic == 0 || basic == 0xFFFFFFFFL ? 1e-6
                : basic / (double) (subdivisions == 0 || subdivisions == 0xFFFFFFFFL ? 1_000_000L : subdivisions);
        double lat1 = signedMagnitude(grid, 46, 4) * unit, lon1 = number(grid, 50, 4) * unit;
        double lat2 = signedMagnitude(grid, 55, 4) * unit, lon2 = number(grid, 59, 4) * unit;
        if (!(Math.abs(lat1) <= 90 && Math.abs(lat2) <= 90 && lon1 >= -180 && lon1 <= 360 && lon2 >= -180
                && lon2 <= 360))
            return;
        double west = lon1, east = lon2 < lon1 ? lon2 + 360 : lon2;
        if (west >= 180) {
            west -= 360;
            east -= 360;
        }
        raw.put("_grid.extent", degrees(Math.round(west * 1e6)) + "," + degrees(Math.round(Math.min(lat1, lat2) * 1e6))
                + "," + degrees(Math.round(east * 1e6)) + "," + degrees(Math.round(Math.max(lat1, lat2) * 1e6)));
        raw.put("_grid.kind", template == 0 ? "regular latitude/longitude" : "Gaussian");
        long ni = number(grid, 30, 4), nj = number(grid, 34, 4);
        if (ni > 0 && ni < 10_000_000L && nj > 0 && nj < 10_000_000L)
            raw.put("_grid.size", ni + "x" + nj);
    }

    private static String degrees(long microDegrees) {
        java.math.BigDecimal value = java.math.BigDecimal.valueOf(microDegrees, 6).stripTrailingZeros();
        return (value.scale() < 1 ? value.setScale(1) : value).toPlainString();
    }

    private static final class Grib1InspectionSections {
        private final byte[] sectionHeader = new byte[3];
        private final ByteArrayOutputStream product = new ByteArrayOutputStream(8);
        private long bytesRemaining;
        private long sectionRemaining;
        private int headerBytes;
        private int expected = 1;
        private int flags;
        private IOException failure;

        private Grib1InspectionSections(long bytesRemaining) {
            this.bytesRemaining = bytesRemaining;
        }

        private void accept(byte[] bytes, int offset, int length) {
            if (failure != null)
                return;
            try {
                int end = offset + length;
                while (offset < end) {
                    if (sectionRemaining == 0) {
                        if (expected > 4)
                            throw invalid("Unexpected trailing GRIB1 section");
                        while (headerBytes < 3 && offset < end) {
                            sectionHeader[headerBytes++] = bytes[offset++];
                            bytesRemaining--;
                        }
                        if (headerBytes < 3)
                            return;
                        long sectionLength = number(sectionHeader, 0, 3);
                        int minimum = expected == 1 ? 28 : expected == 4 ? 11 : 6;
                        if (sectionLength < minimum || sectionLength - 3 > bytesRemaining)
                            throw invalid("Invalid GRIB1 section framing");
                        sectionRemaining = sectionLength - 3;
                        if (expected == 1)
                            product.write(sectionHeader, 0, 3);
                        headerBytes = 0;
                    } else {
                        int count = (int) Math.min(sectionRemaining, end - offset);
                        if (expected == 1 && product.size() < 8)
                            product.write(bytes, offset, Math.min(count, 8 - product.size()));
                        sectionRemaining -= count;
                        bytesRemaining -= count;
                        offset += count;
                        if (sectionRemaining == 0) {
                            if (expected == 1) {
                                flags = Byte.toUnsignedInt(product.toByteArray()[7]);
                                expected = (flags & 0x80) != 0 ? 2 : (flags & 0x40) != 0 ? 3 : 4;
                            } else if (expected == 2) {
                                expected = (flags & 0x40) != 0 ? 3 : 4;
                            } else {
                                expected++;
                            }
                        }
                    }
                }
            } catch (IOException ex) {
                failure = ex;
            }
        }

        private void finish() throws IOException {
            if (failure != null)
                throw failure;
            if (bytesRemaining != 0 || headerBytes != 0 || sectionRemaining != 0 || expected != 5)
                throw invalid("Incomplete GRIB1 section framing");
        }

        private long payloadRemaining() {
            return failure == null && (expected == 3 || expected == 4) ? sectionRemaining : 0;
        }

        private void skipPayload(long count) {
            sectionRemaining -= count;
            bytesRemaining -= count;
            if (sectionRemaining == 0)
                expected++;
        }

        private int readBoundary() throws IOException {
            if (failure != null)
                throw failure;
            return sectionRemaining == 0 ? 3 - headerBytes : (int) Math.min(sectionRemaining, 8192);
        }
    }

    private static final class Grib2InspectionSections {
        private static final int MAX_FIELDS = 4096;
        private final byte[] header;
        private final byte[] sectionHeader = new byte[5];
        private final byte[][] sections = new byte[8][];
        private final byte[][] prefixes = new byte[8][];
        private final List<InspectedField> fields = new ArrayList<>();
        private byte[] previousBitmap;
        private byte[] previousBitmapGrid;
        private long bytesRemaining;
        private long sectionRemaining;
        private int headerBytes;
        private int expected = 1;
        private int current;
        private boolean completeSection;
        private ByteArrayOutputStream section;
        private IOException failure;

        private Grib2InspectionSections(byte[] header, long bytesRemaining) {
            this.header = header;
            this.bytesRemaining = bytesRemaining;
        }

        private void accept(byte[] bytes, int offset, int length) {
            if (failure != null)
                return;
            try {
                int end = offset + length;
                while (offset < end) {
                    if (sectionRemaining == 0) {
                        while (headerBytes < 5 && offset < end) {
                            sectionHeader[headerBytes++] = bytes[offset++];
                            bytesRemaining--;
                        }
                        if (headerBytes < 5)
                            return;
                        long sectionLength = number(sectionHeader, 0, 4);
                        current = u(sectionHeader, 4);
                        if (expected == 8 && current >= 2 && current <= 7)
                            expected = current;
                        if (expected == 2 && current == 3)
                            expected = 3;
                        int minimum = switch (current) {
                        case 1 -> 21;
                        case 2 -> 5;
                        case 3 -> 14;
                        case 4 -> 9;
                        case 5 -> 11;
                        case 6 -> 6;
                        case 7 -> 5;
                        default -> 0;
                        };
                        if (current != expected || minimum == 0 || sectionLength < minimum
                                || sectionLength - 5 > bytesRemaining)
                            throw invalid("Invalid GRIB2 section framing");
                        expected++;
                        sectionRemaining = sectionLength - 5;
                        completeSection = sectionLength <= MAX_METADATA;
                        section = current == 7 ? null
                                : new ByteArrayOutputStream(completeSection ? (int) sectionLength : 64);
                        if (section != null)
                            section.write(sectionHeader, 0, 5);
                        headerBytes = 0;
                        if (sectionRemaining == 0)
                            endSection();
                    } else {
                        int count = (int) Math.min(sectionRemaining, end - offset);
                        if (section != null) {
                            int limit = completeSection ? MAX_METADATA : 64;
                            int copy = Math.min(count, limit - section.size());
                            if (copy > 0)
                                section.write(bytes, offset, copy);
                        }
                        sectionRemaining -= count;
                        bytesRemaining -= count;
                        offset += count;
                        if (sectionRemaining == 0)
                            endSection();
                    }
                }
            } catch (IOException ex) {
                failure = ex;
            }
        }

        private void endSection() throws IOException {
            if (current == 7) {
                if (fields.size() == MAX_FIELDS)
                    throw unsupported("GRIB2 message exceeds the inspection field limit");
                Map<String, String> raw = fieldRaw();
                Map<String, String> values = null;
                GribException failure = null;
                boolean[] warning = { false };
                byte[][] effective = sections;
                if (sections[3] != null && sections[6] != null) {
                    int indicator = u(sections[6], 5);
                    if (indicator == 0) {
                        previousBitmap = sections[6];
                        previousBitmapGrid = sections[3];
                    } else if (indicator == 255) {
                        previousBitmap = null;
                        previousBitmapGrid = null;
                    } else if (indicator == 254) {
                        if (sections[6].length != 6 || previousBitmap == null
                                || !Arrays.equals(previousBitmapGrid, sections[3])) {
                            failure = unsupported("Uncharacterized GRIB2 bitmap reuse");
                        } else {
                            effective = sections.clone();
                            effective[6] = previousBitmap;
                        }
                    } else {
                        previousBitmap = null;
                        previousBitmapGrid = null;
                    }
                } else {
                    previousBitmap = null;
                    previousBitmapGrid = null;
                }
                if (u(header, 4) != 255 || u(header, 5) != 255) {
                    failure = unsupported("Uncharacterized GRIB2 reserved octets");
                } else if (sections[1] == null || sections[2] == null || sections[3] == null || sections[4] == null
                        || sections[5] == null || sections[6] == null) {
                    failure = unsupported("Missing or oversized metadata section");
                } else {
                    try {
                        if (failure == null)
                            values = metadata(header, effective, warning);
                    } catch (GribException ex) {
                        if (ex.kind() != GribException.Kind.UNSUPPORTED && ex.kind() != GribException.Kind.VALIDATION)
                            throw ex;
                        failure = ex;
                    }
                }
                fields.add(new InspectedField(fields.size(), raw, values,
                        failure != null ? failure.kind() : warning[0] ? GribException.Kind.WARNING : null,
                        failure != null ? failure.getMessage() : warning[0] ? ZERO_HOUR_WARNING : null,
                        values == null ? decode(header, prefixes, sections) : null));
            } else {
                byte[] captured = section.toByteArray();
                prefixes[current] = captured;
                sections[current] = completeSection ? captured : null;
            }
        }

        private Map<String, String> fieldRaw() throws IOException {
            Map<String, String> raw = new LinkedHashMap<>();
            raw.put("edition", "2");
            raw.put("discipline", Long.toString(number(header, 6, 1)));
            byte[] id = prefixes[1], grid = prefixes[3], product = prefixes[4], representation = prefixes[5],
                    bitmap = prefixes[6];
            if (id != null && id.length >= 12) {
                raw.put("centre", Long.toString(number(id, 5, 2)));
                raw.put("subCentre", Long.toString(number(id, 7, 2)));
                raw.put("tablesVersion", Long.toString(number(id, 9, 1)));
                raw.put("localTablesVersion", Long.toString(number(id, 10, 1)));
            }
            if (grid != null && grid.length >= 14) {
                raw.put("gridDefinitionTemplateNumber", Long.toString(number(grid, 12, 2)));
                gridExtent(raw, grid);
            }
            if (product != null && product.length >= 9) {
                int template = (int) number(product, 7, 2);
                raw.put("productDefinitionTemplateNumber", Integer.toString(template));
                boolean common = template == 0 || template == 1 || template == 8 || template == 11;
                if (product.length >= 11) {
                    raw.put(common ? "parameterCategory" : "section4.octet10", Long.toString(number(product, 9, 1)));
                    raw.put(common ? "parameterNumber" : "section4.octet11", Long.toString(number(product, 10, 1)));
                }
                if (common && product.length >= 34) {
                    raw.put("typeOfFirstFixedSurface", Long.toString(number(product, 22, 1)));
                    raw.put("scaleFactorOfFirstFixedSurface", Long.toString(number(product, 23, 1)));
                    raw.put("scaledValueOfFirstFixedSurface", Long.toString(number(product, 24, 4)));
                    raw.put("typeOfSecondFixedSurface", Long.toString(number(product, 28, 1)));
                }
            }
            if (representation != null && representation.length >= 11)
                raw.put("dataRepresentationTemplateNumber", Long.toString(number(representation, 9, 2)));
            if (bitmap != null && bitmap.length >= 6)
                raw.put("bitmapIndicator", Long.toString(number(bitmap, 5, 1)));
            return raw;
        }

        private List<InspectedField> finish() throws IOException {
            if (failure != null)
                throw failure;
            if (bytesRemaining != 0 || headerBytes != 0 || sectionRemaining != 0 || expected != 8 || fields.isEmpty())
                throw invalid("Incomplete GRIB2 section framing");
            return List.copyOf(fields);
        }

        private long payloadRemaining() {
            return failure == null && current == 7 ? sectionRemaining : 0;
        }

        private void skipPayload(long count) throws IOException {
            sectionRemaining -= count;
            bytesRemaining -= count;
            if (sectionRemaining == 0)
                endSection();
        }

        private int readBoundary() throws IOException {
            if (failure != null)
                throw failure;
            return sectionRemaining == 0 ? 5 - headerBytes : (int) Math.min(sectionRemaining, 8192);
        }
    }

    private static final class InspectionStream extends InputStream implements PayloadSkipper {
        private final ByteArrayInputStream header;
        private final InspectionBody body;

        private InspectionStream(byte[] header, InspectionBody body) {
            this.header = new ByteArrayInputStream(header);
            this.body = body;
        }

        @Override
        public int read() throws IOException {
            int value = header.read();
            return value < 0 ? body.read() : value;
        }

        @Override
        public int read(byte[] bytes, int offset, int length) throws IOException {
            if (length == 0)
                return 0;
            int count = header.read(bytes, offset, length);
            return count < 0 ? body.read(bytes, offset, length) : count;
        }

        @Override
        public long skipPayload(long length) throws IOException {
            if (header.available() != 0)
                return header.skip(length);
            return body.skipPayload(length);
        }
    }

    private static final class InspectionBody extends InputStream {
        private static final int PREFIX_LIMIT = 64 * 1024;
        private final Source source;
        private final ByteArrayOutputStream prefix = new ByteArrayOutputStream();
        private final Grib1InspectionSections grib1;
        private final Grib2InspectionSections grib2;
        private long sectionBytesRemaining;
        private long remaining;
        private int tail;
        private boolean prefixTruncated;

        private InspectionBody(Source source, long remaining, byte[] header) {
            this.source = source;
            this.remaining = remaining;
            this.sectionBytesRemaining = remaining - 4;
            this.grib1 = header.length == 8 ? new Grib1InspectionSections(sectionBytesRemaining) : null;
            this.grib2 = header.length == 16 ? new Grib2InspectionSections(header, sectionBytesRemaining) : null;
            capture(header, 0, header.length);
        }

        @Override
        public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : Byte.toUnsignedInt(one[0]);
        }

        @Override
        public int read(byte[] bytes, int offset, int length) throws IOException {
            Objects.checkFromIndexSize(offset, length, bytes.length);
            if (length == 0)
                return 0;
            if (remaining == 0)
                return -1;
            int count = (int) Math.min(remaining, length);
            source.readFully(bytes, offset, count);
            remaining -= count;
            if (sectionBytesRemaining > 0) {
                int sectionCount = (int) Math.min(sectionBytesRemaining, count);
                if (grib2 != null)
                    grib2.accept(bytes, offset, sectionCount);
                else
                    grib1.accept(bytes, offset, sectionCount);
                sectionBytesRemaining -= sectionCount;
            }
            capture(bytes, offset, count);
            return count;
        }

        private List<InspectedField> fields() throws IOException {
            if (grib2 != null)
                return grib2.finish();
            grib1.finish();
            return List.of();
        }

        private long skipPayload(long requested) throws IOException {
            long available = grib2 != null ? grib2.payloadRemaining() : grib1.payloadRemaining();
            if (available > 0 && source.input instanceof PayloadSkipper) {
                long count = Math.min(requested, available);
                source.skipFully(count);
                remaining -= count;
                sectionBytesRemaining -= count;
                if (grib2 != null)
                    grib2.skipPayload(count);
                else
                    grib1.skipPayload(count);
                prefixTruncated = true;
                return count;
            }
            byte[] buffer = new byte[(int) Math.min(8192, requested)];
            int count = read(buffer);
            return count < 0 ? 0 : count;
        }

        private void drain() throws IOException {
            byte[] buffer = new byte[8192];
            while (remaining > 0) {
                long available = grib2 != null ? grib2.payloadRemaining() : grib1.payloadRemaining();
                if (available > 0 && source.input instanceof PayloadSkipper) {
                    skipPayload(available);
                } else {
                    int count = sectionBytesRemaining == 0 ? (int) Math.min(remaining, buffer.length)
                            : grib2 != null ? grib2.readBoundary() : grib1.readBoundary();
                    read(buffer, 0, count);
                }
            }
        }

        private void capture(byte[] bytes, int offset, int length) {
            int count = prefixTruncated ? 0 : Math.min(length, PREFIX_LIMIT - prefix.size());
            if (count > 0)
                prefix.write(bytes, offset, count);
            for (int i = Math.max(0, length - 4); i < length; i++)
                tail = (tail << 8) | Byte.toUnsignedInt(bytes[offset + i]);
        }
    }

    private static final class Source {
        private final InputStream input;
        private final byte[] buffer = new byte[8192];
        private long position;

        private Source(InputStream input) {
            this.input = input;
        }

        private int read() throws IOException {
            int value = input.read();
            if (value >= 0)
                advance(1);
            return value;
        }

        private void readFully(byte[] data, int offset, int length) throws IOException {
            int count = input.readNBytes(data, offset, length);
            advance(count);
            if (count != length)
                throw new EOFException("Truncated GRIB message");
        }

        private void skipFully(long length) throws IOException {
            while (length > 0) {
                if (input instanceof PayloadSkipper skipper) {
                    long count = skipper.skipPayload(length);
                    if (count < 1 || count > length)
                        throw new EOFException("Truncated GRIB message");
                    advance(count);
                    length -= count;
                    continue;
                }
                int count = (int) Math.min(length, buffer.length);
                readFully(buffer, 0, count);
                length -= count;
            }
        }

        private void advance(long count) throws IOException {
            if (count > Long.MAX_VALUE - position)
                throw invalid("GRIB stream offset overflow");
            position += count;
        }
    }
}
