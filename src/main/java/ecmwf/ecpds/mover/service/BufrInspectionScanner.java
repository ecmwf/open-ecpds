// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import ecmwf.common.grib.GribIndexWriter.PayloadSkipper;

/** Inspects BUFR framing and identification, not table-dependent observations. */
final class BufrInspectionScanner implements InspectionScanner {
    private static final int SEARCH_LIMIT = 65536;
    private static final byte[] MAGIC = { 'B', 'U', 'F', 'R' };
    private static final byte[] END = { '7', '7', '7', '7' };

    @Override
    public void scan(final InputStream input, final Consumer consumer) throws IOException {
        final Reader reader = new Reader(input);
        for (;;) {
            final long searchStart = reader.position;
            int matched = 0;
            int searched = 0;
            while (matched < MAGIC.length && searched < SEARCH_LIMIT) {
                final int value = reader.read();
                if (value < 0) {
                    if (searched > 0) {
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
                        metadata.put("subCentre", Integer.toString(u16(section1, 6)));
                        flags = section1[9] & 255;
                        metadata.put("dataCategory", Integer.toString(section1[10] & 255));
                        metadata.put("internationalSubCategory", Integer.toString(section1[11] & 255));
                        metadata.put("localSubCategory", Integer.toString(section1[12] & 255));
                        metadata.put("masterTableVersion", Integer.toString(section1[13] & 255));
                        metadata.put("localTableVersion", Integer.toString(section1[14] & 255));
                        metadata.put("typicalTime",
                                String.format("%04d-%02d-%02dT%02d:%02d:%02d", u16(section1, 15), section1[17] & 255,
                                        section1[18] & 255, section1[19] & 255, section1[20] & 255,
                                        section1[21] & 255));
                    } else {
                        metadata.put("subCentre", Integer.toString(section1[4] & 255));
                        metadata.put("centre", Integer.toString(section1[5] & 255));
                        flags = section1[7] & 255;
                        metadata.put("dataCategory", Integer.toString(section1[8] & 255));
                        metadata.put("dataSubCategory", Integer.toString(section1[9] & 255));
                        metadata.put("masterTableVersion", Integer.toString(section1[10] & 255));
                        metadata.put("localTableVersion", Integer.toString(section1[11] & 255));
                        metadata.put("typicalTimeComponents",
                                String.format("%02d-%02d-%02d %02d:%02d (two-digit year)", section1[12] & 255,
                                        section1[13] & 255, section1[14] & 255, section1[15] & 255,
                                        section1[16] & 255));
                    }
                    if ((flags & 128) != 0 && !section(reader, end, 4, new byte[4])) {
                        problem = "Invalid or truncated BUFR optional section";
                    } else {
                        final byte[] section3 = new byte[7];
                        if (!section(reader, end, 7, section3)) {
                            problem = "Invalid or truncated BUFR data description section";
                        } else {
                            metadata.put("subsets", Integer.toString(u16(section3, 4)));
                            metadata.put("compressed", Boolean.toString((section3[6] & 64) != 0));
                            if (!section(reader, end, 4, new byte[4])) {
                                problem = "Invalid or truncated BUFR data section";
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
                metadata.put("limitations",
                        "Framing and identification only; descriptors and observations not decoded");
                emit(consumer, offset, length, edition, metadata, "UNSUPPORTED",
                        "BUFR descriptors and observations are not decoded", "unsupported");
            }
        }
    }

    private static boolean section(final Reader reader, final long end, final int minimum, final byte[] prefix)
            throws IOException {
        if (reader.position + 3 > end - 4 || !reader.readFully(prefix, 0, 3)) {
            return false;
        }
        final int length = u24(prefix, 0);
        if (length < minimum || length > end - 4 - (reader.position - 3)) {
            return false;
        }
        return reader.readFully(prefix, 3, prefix.length - 3) && reader.skip(length - prefix.length);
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
        final Map<String, Object> message = new LinkedHashMap<>();
        message.put("offset", offset);
        message.put("length", length);
        if (edition >= 0) {
            message.put("edition", edition);
        }
        message.put("metadata", metadata);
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
