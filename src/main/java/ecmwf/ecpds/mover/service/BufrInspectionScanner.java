// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import ecmwf.common.grib.GribIndexWriter.PayloadSkipper;
import ecmwf.common.technical.Cnf;

/**
 * Inspects BUFR framing, identification and the unexpanded descriptors. Observations are only decoded, as a bounded
 * preview of the first subset, for simple uncompressed messages whose descriptors are all in the embedded Table B
 * subset; nothing else is guessed.
 */
final class BufrInspectionScanner implements InspectionScanner {
    private static final int MAX_DESCRIPTORS = Math.max(1,
            Math.min(10000, Cnf.at("Inspection", "bufrMaxDescriptors", 1000)));
    /** Number of values decoded in the preview (0 = off: the embedded Table B subset is not yet verified). */
    static volatile int previewLimit = Math.max(0, Math.min(2000, Cnf.at("Inspection", "bufrMaxPreviewValues", 0)));
    private static final int MAX_PREVIEW_BYTES = Math.max(0,
            Math.min(1 << 20, Cnf.at("Inspection", "bufrMaxPreviewBytes", 4096)));
    private static final int SEARCH_LIMIT = 65536;
    /** Longest run of framing bytes (control characters, spaces, digits) tolerated after the last message. */
    private static final int MAX_TRAILER = 64;
    private static final byte[] MAGIC = { 'B', 'U', 'F', 'R' };
    private static final byte[] END = { '7', '7', '7', '7' };

    @Override
    public void scan(final InputStream input, final Consumer consumer) throws IOException {
        final Reader reader = new Reader(input);
        for (;;) {
            final long searchStart = reader.position;
            int matched = 0;
            int searched = 0;
            boolean framing = true;
            while (matched < MAGIC.length && searched < SEARCH_LIMIT) {
                final int value = reader.read();
                if (value < 0) {
                    // A WMO/GTS bulletin ends with a line ending, an ETX byte and possibly the digits of the next
                    // frame.
                    if (searched > 0 && !(framing && searched <= MAX_TRAILER)) {
                        emit(consumer, searchStart, reader.position - searchStart, -1, Map.of(), "MALFORMED",
                                "Trailing data without a BUFR header", "unknown");
                        throw new InvalidFormat("Trailing data without a BUFR header");
                    }
                    if (searchStart == 0) {
                        throw new UnsupportedFormat("No BUFR messages found");
                    }
                    throw new Partial("BUFR framing inspected; descriptors and observations were not decoded");
                }
                searched++;
                if (value > 0x20 && (value < '0' || value > '9')) {
                    framing = false;
                }
                matched = value == MAGIC[matched] ? matched + 1 : value == MAGIC[0] ? 1 : 0;
            }
            if (matched < MAGIC.length) {
                emit(consumer, searchStart, reader.position - searchStart, -1, Map.of(), "UNSUPPORTED",
                        "No BUFR header within the 65536-byte search limit", "unsupported");
                throw new Partial("No BUFR header within the 65536-byte search limit");
            }
            final long offset = reader.position - 4;
            final byte[] header = new byte[4];
            if (!reader.readFully(header, 0, 4)) {
                emit(consumer, offset, reader.position - offset, -1, Map.of(), "MALFORMED",
                        "Truncated BUFR indicator section", "unknown");
                throw new InvalidFormat("Truncated BUFR indicator section");
            }
            final int length = u24(header, 0);
            final int edition = header[3] & 255;
            final Map<String, String> metadata = new LinkedHashMap<>();
            final List<Map<String, Object>> fields = new ArrayList<>();
            final List<Map<String, Object>> previewValues = new ArrayList<>();
            metadata.put("format", "BUFR");
            metadata.put("edition", Integer.toString(edition));
            if (offset > searchStart) {
                metadata.put("precedingBytes", Long.toString(offset - searchStart));
            }
            if (length < 12) {
                emit(consumer, offset, length, edition, metadata, "MALFORMED", "Invalid BUFR message length",
                        "unknown");
                throw new InvalidFormat("Invalid BUFR message length");
            }
            final long end = offset + length;
            String problem = null;
            String kind = "MALFORMED";
            if (edition == 3 || edition == 4) {
                final byte[] section1 = new byte[edition == 4 ? 22 : 17];
                if (!section(reader, end, section1.length, section1)) {
                    problem = "Invalid or truncated BUFR identification section";
                } else {
                    metadata.put("masterTable", Integer.toString(section1[3] & 255));
                    final int flags;
                    if (edition == 4) {
                        metadata.put("centre", Integer.toString(u16(section1, 4)));
                        centreName(metadata, u16(section1, 4));
                        metadata.put("subCentre", Integer.toString(u16(section1, 6)));
                        metadata.put("updateSequence", Integer.toString(section1[8] & 255));
                        flags = section1[9] & 255;
                        metadata.put("dataCategory", Integer.toString(section1[10] & 255));
                        categoryName(metadata, section1[10] & 255, section1[11] & 255);
                        metadata.put("internationalSubCategory", Integer.toString(section1[11] & 255));
                        metadata.put("localSubCategory", Integer.toString(section1[12] & 255));
                        metadata.put("masterTableVersion", Integer.toString(section1[13] & 255));
                        metadata.put("localTableVersion", Integer.toString(section1[14] & 255));
                        metadata.put("typicalTime",
                                String.format("%04d-%02d-%02dT%02d:%02d:%02d", u16(section1, 15), section1[17] & 255,
                                        section1[18] & 255, section1[19] & 255, section1[20] & 255,
                                        section1[21] & 255));
                        metadata.put("dataDateTime", metadata.get("typicalTime"));
                    } else {
                        metadata.put("subCentre", Integer.toString(section1[4] & 255));
                        metadata.put("centre", Integer.toString(section1[5] & 255));
                        centreName(metadata, section1[5] & 255);
                        metadata.put("updateSequence", Integer.toString(section1[6] & 255));
                        flags = section1[7] & 255;
                        metadata.put("dataCategory", Integer.toString(section1[8] & 255));
                        categoryName(metadata, section1[8] & 255, -1);
                        metadata.put("dataSubCategory", Integer.toString(section1[9] & 255));
                        metadata.put("masterTableVersion", Integer.toString(section1[10] & 255));
                        metadata.put("localTableVersion", Integer.toString(section1[11] & 255));
                        metadata.put("typicalTimeComponents",
                                String.format("%02d-%02d-%02d %02d:%02d (two-digit year)", section1[12] & 255,
                                        section1[13] & 255, section1[14] & 255, section1[15] & 255,
                                        section1[16] & 255));
                    }
                    metadata.put("section1Flags", String.format("0x%02x", flags));
                    metadata.put("optionalSection", Boolean.toString((flags & 128) != 0));
                    if ((flags & 128) != 0 && !section(reader, end, 4, new byte[4])) {
                        problem = "Invalid or truncated BUFR optional section";
                    } else {
                        final byte[] section3 = new byte[7 + 2 * MAX_DESCRIPTORS];
                        final int length3 = sectionRead(reader, end, 7, section3);
                        if (length3 < 0) {
                            problem = "Invalid or truncated BUFR data description section";
                        } else {
                            metadata.put("subsets", Integer.toString(u16(section3, 4)));
                            final boolean compressed = (section3[6] & 64) != 0;
                            metadata.put("observed", Boolean.toString((section3[6] & 128) != 0));
                            metadata.put("compressed", Boolean.toString(compressed));
                            final int total = (length3 - 7) / 2;
                            final int kept = Math.min(total, (Math.min(section3.length, length3) - 7) / 2);
                            final int[] descriptors = new int[kept];
                            for (int i = 0; i < kept; i++) {
                                descriptors[i] = u16(section3, 7 + 2 * i);
                            }
                            metadata.put("descriptorCount", Integer.toString(total));
                            if (kept < total) {
                                metadata.put("descriptorsTruncated",
                                        "true; first " + kept + " of " + total + " descriptors listed");
                            }
                            final StringBuilder list = new StringBuilder();
                            for (int i = 0; i < Math.min(kept, 100); i++) {
                                list.append(i > 0 ? " " : "").append(name(descriptors[i]));
                            }
                            metadata.put("unexpandedDescriptors", list.toString());
                            metadata.put("section3Length", Integer.toString(length3));
                            for (int i = 0; i < kept; i++) {
                                fields.add(descriptorField(i + 1, descriptors[i]));
                            }
                            final List<Element> plan = compressed || previewLimit == 0 ? List.of()
                                    : plan(descriptors, kept < total);
                            long bits = 0;
                            for (final Element element : plan) {
                                bits += element.width;
                            }
                            final int wanted = (int) Math.min(MAX_PREVIEW_BYTES, (bits + 7) / 8);
                            final byte[] section4 = new byte[4 + wanted];
                            final int length4 = sectionRead(reader, end, 4, section4);
                            if (length4 < 0) {
                                problem = "Invalid or truncated BUFR data section";
                            } else {
                                metadata.put("dataSectionLength", Integer.toString(length4));
                                final int available = Math.min(section4.length, length4) - 4;
                                if (compressed) {
                                    metadata.put("previewStatus", "not decoded: compressed data");
                                } else if (plan.isEmpty()) {
                                    metadata.put("previewStatus",
                                            "not decoded: first descriptors are not in the embedded Table B subset");
                                } else {
                                    preview(plan, section4, available, bits, previewValues, metadata);
                                }
                            }
                        }
                    }
                }
            } else {
                kind = "UNSUPPORTED";
                problem = "Unsupported BUFR edition; section metadata was not decoded";
                if (!reader.skip(end - 4 - reader.position)) {
                    kind = "MALFORMED";
                    problem = "Truncated BUFR message";
                }
            }
            if (problem == null || "UNSUPPORTED".equals(kind)) {
                if (reader.position != end - 4) {
                    problem = "BUFR section lengths do not match message length";
                    kind = "MALFORMED";
                } else {
                    final byte[] marker = new byte[4];
                    if (!reader.readFully(marker, 0, 4) || !java.util.Arrays.equals(marker, END)) {
                        problem = "Missing or truncated BUFR end marker";
                        kind = "MALFORMED";
                    }
                }
            }
            if (problem != null) {
                emit(consumer, offset, length, edition, metadata, kind, problem,
                        "UNSUPPORTED".equals(kind) ? "unsupported" : "unknown");
                if ("UNSUPPORTED".equals(kind)) {
                    throw new UnsupportedFormat(problem);
                }
                throw new InvalidFormat(problem);
            } else {
                metadata.put("totalLength", Long.toString(length));
                metadata.put("lengthConsistent", "true");
                metadata.put("endMarker", "7777");
                metadata.put("limitations", "Identification and unexpanded descriptors only; observations are not "
                        + "decoded except the bounded previewValues of simple uncompressed messages");
                emit(consumer, offset, length, edition, metadata, fields, previewValues, "UNSUPPORTED",
                        "BUFR observations are not fully decoded", "unsupported");
            }
        }
    }

    private static boolean section(final Reader reader, final long end, final int minimum, final byte[] prefix)
            throws IOException {
        return sectionRead(reader, end, minimum, prefix) >= 0;
    }

    /**
     * Reads the start of a section into the buffer (at most its length) and skips the rest.
     *
     * @return the section length, or -1 if invalid or truncated
     */
    private static int sectionRead(final Reader reader, final long end, final int minimum, final byte[] prefix)
            throws IOException {
        if (reader.position + 3 > end - 4 || !reader.readFully(prefix, 0, 3)) {
            return -1;
        }
        final int length = u24(prefix, 0);
        if (length < minimum || length > end - 4 - (reader.position - 3)) {
            return -1;
        }
        final int keep = Math.min(prefix.length, length);
        return reader.readFully(prefix, 3, keep - 3) && reader.skip(length - keep) ? length : -1;
    }

    // ---- Identification tables (small, common codes only) ----
    private static final Map<Integer, String> CENTRES = Map.ofEntries(Map.entry(0, "WMO Secretariat"),
            Map.entry(7, "US National Weather Service - NCEP"), Map.entry(8, "US National Weather Service - NWSTG"),
            Map.entry(9, "US National Weather Service - Field Operations"),
            Map.entry(34, "Japan Meteorological Agency"), Map.entry(38, "China Meteorological Administration"),
            Map.entry(52, "US National Hurricane Center"), Map.entry(54, "Canadian Meteorological Centre"),
            Map.entry(55, "US NWS San Francisco"), Map.entry(57, "US Air Force Weather Agency"),
            Map.entry(58, "US Navy Fleet Numerical"), Map.entry(74, "UK Met Office"),
            Map.entry(78, "Deutscher Wetterdienst"), Map.entry(80, "Rome (RSMC)"),
            Map.entry(82, "Swedish Meteorological and Hydrological Institute"),
            Map.entry(85, "Meteo-France (Toulouse)"), Map.entry(86, "Finnish Meteorological Institute"),
            Map.entry(88, "Norwegian Meteorological Institute"), Map.entry(94, "Danish Meteorological Institute"),
            Map.entry(98, "ECMWF"), Map.entry(99, "KNMI (De Bilt)"), Map.entry(160, "US NOAA/NESDIS"),
            Map.entry(161, "US NOAA Office of Oceanic and Atmospheric Research"), Map.entry(254, "EUMETSAT"));
    private static final Map<Integer, String> CATEGORIES = Map.ofEntries(Map.entry(0, "Surface data - land"),
            Map.entry(1, "Surface data - sea"), Map.entry(2, "Vertical soundings (other than satellite)"),
            Map.entry(3, "Vertical soundings (satellite)"),
            Map.entry(4, "Single level upper-air data (other than satellite)"),
            Map.entry(5, "Single level upper-air data (satellite)"), Map.entry(6, "Radar data"),
            Map.entry(7, "Synoptic features"), Map.entry(8, "Physical/chemical constituents"),
            Map.entry(9, "Dispersal and transport"), Map.entry(10, "Radiological data"), Map.entry(11, "BUFR tables"),
            Map.entry(12, "Surface data (satellite)"), Map.entry(13, "Forecasts"), Map.entry(14, "Warnings"),
            Map.entry(20, "Status information"), Map.entry(21, "Radiances (satellite measured)"),
            Map.entry(22, "Radar (satellite)"), Map.entry(23, "Lidar (satellite)"),
            Map.entry(24, "Scatterometric (satellite)"), Map.entry(25, "Altimetric (satellite)"),
            Map.entry(26, "Spectrometric (satellite)"), Map.entry(27, "Gravity measurement (satellite)"),
            Map.entry(28, "Precision orbit (satellite)"), Map.entry(29, "Space environment (satellite)"),
            Map.entry(30, "Calibration datasets (satellite)"), Map.entry(31, "Oceanographic data"),
            Map.entry(101, "Image data"), Map.entry(255, "Other"));
    private static final Map<Integer, String> SUBCATEGORIES = Map.of(0, "Synoptic reports from fixed land stations");
    private static final Map<Integer, String> CLASSES = Map.ofEntries(Map.entry(0, "Table definition"),
            Map.entry(1, "Identification"), Map.entry(2, "Instrumentation"), Map.entry(4, "Location (time)"),
            Map.entry(5, "Location (horizontal 1)"), Map.entry(6, "Location (horizontal 2)"),
            Map.entry(7, "Location (vertical)"), Map.entry(8, "Significance qualifiers"),
            Map.entry(10, "Vertical elements and pressure"), Map.entry(11, "Wind and turbulence"),
            Map.entry(12, "Temperature"), Map.entry(13, "Hydrographic and hydrological elements"),
            Map.entry(14, "Radiation and radiance"), Map.entry(15, "Physical/chemical constituents"),
            Map.entry(20, "Observed phenomena"), Map.entry(21, "Radar data"), Map.entry(22, "Oceanographic elements"),
            Map.entry(25, "Processing information"), Map.entry(29, "Map data"), Map.entry(30, "Image"),
            Map.entry(31, "Replication and information"), Map.entry(33, "Quality information"),
            Map.entry(35, "Data monitoring information"), Map.entry(40, "Satellite data (level 1)"));
    private static final Map<Integer, String> SEQUENCE_NAMES = Map.of(key(3, 1, 1), "WMO block and station numbers",
            key(3, 1, 11), "Year, month, day", key(3, 1, 12), "Hour, minute", key(3, 1, 13), "Hour, minute, second",
            key(3, 1, 21), "Latitude and longitude (high accuracy)", key(3, 1, 22),
            "Latitude, longitude (high accuracy) and height of station");
    private static final Map<Integer, int[]> SEQUENCES = Map.of(key(3, 1, 1), new int[] { key(0, 1, 1), key(0, 1, 2) },
            key(3, 1, 11), new int[] { key(0, 4, 1), key(0, 4, 2), key(0, 4, 3) }, key(3, 1, 12),
            new int[] { key(0, 4, 4), key(0, 4, 5) }, key(3, 1, 13),
            new int[] { key(0, 4, 4), key(0, 4, 5), key(0, 4, 6) }, key(3, 1, 21),
            new int[] { key(0, 5, 1), key(0, 6, 1) }, key(3, 1, 22),
            new int[] { key(0, 5, 1), key(0, 6, 1), key(0, 7, 30) });

    /** An element of BUFR master Table B (a subset), with scale, reference value and width in bits. */
    private record Element(int descriptor, String name, String unit, int scale, long reference, int width) {
    }

    private static final Map<Integer, Element> TABLE_B = new java.util.HashMap<>();
    static {
        b(0, 1, 1, "WMO block number", "Numeric", 0, 0, 7);
        b(0, 1, 2, "WMO station number", "Numeric", 0, 0, 10);
        b(0, 1, 15, "Station or site name", "CCITT IA5", 0, 0, 160);
        b(0, 1, 18, "Short station or site name", "CCITT IA5", 0, 0, 40);
        b(0, 1, 19, "Long station or site name", "CCITT IA5", 0, 0, 256);
        b(0, 1, 11, "Ship or mobile land station identifier", "CCITT IA5", 0, 0, 72);
        b(0, 1, 7, "Satellite identifier", "Code table", 0, 0, 10);
        b(0, 1, 12, "Direction of motion of moving observing platform", "Degree true", 0, 0, 9);
        b(0, 1, 13, "Speed of motion of moving observing platform", "m/s", 1, 0, 10);
        b(0, 2, 1, "Type of station", "Code table", 0, 0, 2);
        b(0, 2, 2, "Type of instrumentation for wind measurement", "Flag table", 0, 0, 4);
        b(0, 2, 3, "Type of measuring equipment used", "Code table", 0, 0, 4);
        b(0, 2, 11, "Radiosonde type", "Code table", 0, 0, 8);
        b(0, 4, 1, "Year", "Year", 0, 0, 12);
        b(0, 4, 2, "Month", "Month", 0, 0, 4);
        b(0, 4, 3, "Day", "Day", 0, 0, 6);
        b(0, 4, 4, "Hour", "Hour", 0, 0, 5);
        b(0, 4, 5, "Minute", "Minute", 0, 0, 6);
        b(0, 4, 6, "Second", "s", 0, 0, 6);
        b(0, 5, 1, "Latitude (high accuracy)", "Degree", 5, -9000000, 25);
        b(0, 5, 2, "Latitude (coarse accuracy)", "Degree", 2, -9000, 15);
        b(0, 6, 1, "Longitude (high accuracy)", "Degree", 5, -18000000, 26);
        b(0, 6, 2, "Longitude (coarse accuracy)", "Degree", 2, -18000, 16);
        b(0, 7, 1, "Height of station", "m", 0, -400, 15);
        b(0, 7, 2, "Height or altitude", "m", -1, -4000, 16);
        b(0, 7, 4, "Pressure", "Pa", -1, 0, 14);
        b(0, 7, 30, "Height of station ground above mean sea level", "m", 1, -4000, 17);
        b(0, 7, 31, "Height of barometer above mean sea level", "m", 1, -4000, 17);
        b(0, 7, 32, "Height of sensor above local ground", "m", 2, 0, 16);
        b(0, 8, 1, "Vertical sounding significance", "Flag table", 0, 0, 7);
        b(0, 8, 2, "Vertical significance (surface observations)", "Code table", 0, 0, 6);
        b(0, 8, 21, "Time significance", "Code table", 0, 0, 5);
        b(0, 10, 4, "Pressure", "Pa", -1, 0, 14);
        b(0, 10, 9, "Geopotential height", "gpm", 0, -1000, 17);
        b(0, 10, 51, "Pressure reduced to mean sea level", "Pa", -1, 0, 14);
        b(0, 10, 61, "3-hour pressure change", "Pa", -1, -500, 10);
        b(0, 10, 63, "Characteristic of pressure tendency", "Code table", 0, 0, 4);
        b(0, 11, 1, "Wind direction", "Degree true", 0, 0, 9);
        b(0, 11, 2, "Wind speed", "m/s", 1, 0, 12);
        b(0, 11, 11, "Wind direction at 10 m", "Degree true", 0, 0, 9);
        b(0, 11, 12, "Wind speed at 10 m", "m/s", 1, 0, 12);
        b(0, 12, 1, "Temperature/dry-bulb temperature", "K", 1, 0, 12);
        b(0, 12, 3, "Dew-point temperature", "K", 1, 0, 12);
        b(0, 12, 101, "Temperature/dry-bulb temperature", "K", 2, 0, 16);
        b(0, 12, 103, "Dew-point temperature", "K", 2, 0, 16);
        b(0, 13, 3, "Relative humidity", "%", 0, 0, 7);
        b(0, 13, 11, "Total precipitation/total water equivalent of snow", "kg/m2", 1, -1, 14);
        b(0, 13, 13, "Total snow depth", "m", 2, -2, 16);
        b(0, 20, 1, "Horizontal visibility", "m", -1, 0, 13);
        b(0, 20, 3, "Present weather", "Code table", 0, 0, 9);
        b(0, 20, 10, "Cloud cover (total)", "%", 0, 0, 7);
        b(0, 20, 11, "Cloud amount", "Code table", 0, 0, 4);
        b(0, 20, 12, "Cloud type", "Code table", 0, 0, 6);
        b(0, 20, 13, "Height of base of cloud", "m", -1, -40, 11);
    }

    private static int key(final int f, final int x, final int y) {
        return f << 14 | x << 8 | y;
    }

    private static void b(final int f, final int x, final int y, final String name, final String unit, final int scale,
            final long reference, final int width) {
        TABLE_B.put(key(f, x, y), new Element(key(f, x, y), name, unit, scale, reference, width));
    }

    private static String name(final int descriptor) {
        return String.format("%d-%02d-%03d", descriptor >> 14, descriptor >> 8 & 63, descriptor & 255);
    }

    private static void centreName(final Map<String, String> metadata, final int centre) {
        final String name = CENTRES.get(centre);
        if (name != null) {
            metadata.put("centreName", name);
        }
    }

    private static void categoryName(final Map<String, String> metadata, final int category, final int sub) {
        final String name = CATEGORIES.get(category);
        if (name != null) {
            metadata.put("dataCategoryName", name);
        }
        if (sub >= 0 && category == 0 && SUBCATEGORIES.containsKey(sub)) {
            metadata.put("internationalSubCategoryName", SUBCATEGORIES.get(sub));
        }
    }

    private static Map<String, Object> descriptorField(final int index, final int descriptor) {
        final int f = descriptor >> 14;
        final int x = descriptor >> 8 & 63;
        final Map<String, String> info = new LinkedHashMap<>();
        info.put("descriptor", name(descriptor));
        info.put("type", switch (f) {
        case 0 -> "element";
        case 1 -> "replication";
        case 2 -> "operator";
        default -> "sequence";
        });
        if (f == 0) {
            info.put("class", CLASSES.getOrDefault(x, "Class " + x));
            final Element element = TABLE_B.get(descriptor);
            if (element != null) {
                info.put("name", element.name);
                info.put("unit", element.unit);
            }
        } else if (f == 1) {
            info.put("replicatedDescriptors", Integer.toString(x));
            info.put("repetitions", descriptor % 256 == 0 ? "delayed" : Integer.toString(descriptor & 255));
        } else if (f == 3) {
            final String sequence = SEQUENCE_NAMES.get(descriptor);
            if (sequence != null) {
                info.put("name", sequence);
            }
        }
        final Map<String, Object> field = new LinkedHashMap<>();
        field.put("index", index);
        field.put("metadata", info);
        return field;
    }

    /** The decodable leading elements after expanding embedded sequences; stops at anything else. */
    private static List<Element> plan(final int[] descriptors, final boolean truncated) {
        final List<Element> result = new ArrayList<>();
        final ArrayDeque<Integer> work = new ArrayDeque<>();
        for (int i = descriptors.length - 1; i >= 0; i--) {
            work.push(descriptors[i]);
        }
        int steps = 0;
        while (!work.isEmpty() && result.size() < previewLimit && ++steps <= 4 * previewLimit + 64) {
            final int d = work.pop();
            final int[] members = SEQUENCES.get(d);
            if (members != null) {
                for (int i = members.length - 1; i >= 0; i--) {
                    work.push(members[i]);
                }
                continue;
            }
            final Element element = TABLE_B.get(d);
            if (element == null) {
                break;
            }
            result.add(element);
        }
        return result;
    }

    private static void preview(final List<Element> plan, final byte[] data, final int available, final long bits,
            final List<Map<String, Object>> out, final Map<String, String> metadata) {
        long position = 0;
        final long limit = 8L * available;
        for (final Element element : plan) {
            if (position + element.width > limit) {
                metadata.put("previewStatus", "partial: preview bytes exhausted after " + out.size() + " values");
                return;
            }
            final Map<String, Object> value = new LinkedHashMap<>();
            value.put("descriptor", name(element.descriptor));
            value.put("name", element.name);
            value.put("unit", element.unit);
            if ("CCITT IA5".equals(element.unit)) {
                final StringBuilder text = new StringBuilder();
                boolean missing = true;
                for (int i = 0; i < element.width / 8; i++) {
                    final int c = (int) bits(data, 4, position + 8L * i, 8);
                    missing &= c == 255;
                    text.append(c >= 32 && c < 127 ? (char) c : c == 0 ? ' ' : '?');
                }
                value.put("value", missing ? null : text.toString().trim());
            } else {
                final long raw = bits(data, 4, position, element.width);
                if (raw == (1L << element.width) - 1) {
                    value.put("value", null);
                } else if (element.unit.endsWith("table")) {
                    value.put("value", raw);
                } else {
                    final long scaled = raw + element.reference;
                    if (element.scale <= 0) {
                        value.put("value", scaled * (long) Math.pow(10, -element.scale));
                    } else {
                        value.put("value", new java.math.BigDecimal(scaled).movePointLeft(element.scale)
                                .setScale(element.scale).toPlainString());
                    }
                }
            }
            position += element.width;
            out.add(value);
        }
        metadata.put("previewStatus",
                "partial: first subset, leading elements only (stops at the first descriptor not in the embedded table)");
    }

    private static long bits(final byte[] data, final int base, final long position, final int width) {
        long value = 0;
        for (int i = 0; i < width; i++) {
            final long bit = position + i;
            value = value << 1 | data[base + (int) (bit >> 3)] >> 7 - (bit & 7) & 1;
        }
        return value;
    }

    private static int u16(final byte[] bytes, final int offset) {
        return (bytes[offset] & 255) << 8 | bytes[offset + 1] & 255;
    }

    private static int u24(final byte[] bytes, final int offset) {
        return (bytes[offset] & 255) << 16 | (bytes[offset + 1] & 255) << 8 | bytes[offset + 2] & 255;
    }

    private static void emit(final Consumer consumer, final long offset, final long length, final int edition,
            final Map<String, String> metadata, final String kind, final String diagnostic, final String status)
            throws IOException {
        emit(consumer, offset, length, edition, metadata, List.of(), List.of(), kind, diagnostic, status);
    }

    private static void emit(final Consumer consumer, final long offset, final long length, final int edition,
            final Map<String, String> metadata, final List<Map<String, Object>> fields,
            final List<Map<String, Object>> previewValues, final String kind, final String diagnostic,
            final String status) throws IOException {
        final Map<String, Object> message = new LinkedHashMap<>();
        message.put("offset", offset);
        message.put("length", length);
        if (edition >= 0) {
            message.put("edition", edition);
        }
        message.put("metadata", metadata);
        message.put("fields", fields);
        if (!previewValues.isEmpty()) {
            message.put("previewValues", previewValues);
        }
        message.put("diagnosticKind", kind);
        message.put("diagnostic", diagnostic);
        final Map<String, String> identity = new LinkedHashMap<>();
        identity.put("format", "BUFR");
        if (edition >= 0) {
            identity.put("edition", Integer.toString(edition));
        }
        if (metadata.containsKey("dataCategory")) {
            identity.put("dataCategory", metadata.get("dataCategory"));
        }
        consumer.accept(message, List.of(new Observation(identity, status)));
    }

    private static final class Reader {
        private final InputStream input;
        private final byte[] discard = new byte[8192];
        private long position;

        Reader(final InputStream input) {
            this.input = input;
        }

        int read() throws IOException {
            if (Thread.currentThread().isInterrupted()) {
                throw new IOException("Inspection interrupted");
            }
            final int result = input.read();
            if (result >= 0) {
                position++;
            }
            return result;
        }

        boolean readFully(final byte[] bytes, final int offset, final int length) throws IOException {
            for (int i = 0; i < length; i++) {
                final int value = read();
                if (value < 0) {
                    return false;
                }
                bytes[offset + i] = (byte) value;
            }
            return true;
        }

        boolean skip(final long length) throws IOException {
            long remaining = length;
            while (remaining > 0) {
                if (Thread.currentThread().isInterrupted()) {
                    throw new IOException("Inspection interrupted");
                }
                final long count;
                if (input instanceof PayloadSkipper skipper) {
                    count = skipper.skipPayload(remaining);
                } else {
                    final int read = input.read(discard, 0, (int) Math.min(discard.length, remaining));
                    count = read;
                }
                if (count < 0) {
                    return false;
                }
                if (count == 0) {
                    if (read() < 0) {
                        return false;
                    }
                    remaining--;
                } else {
                    if (count > remaining) {
                        throw new IOException("Invalid payload skip result");
                    }
                    remaining -= count;
                    position += count;
                }
            }
            return true;
        }
    }
}
