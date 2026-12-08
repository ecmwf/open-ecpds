// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PushbackInputStream;
import java.io.PushbackReader;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** UTF-8 delimited text preview; no content is interpreted or executed. */
final class CsvInspectionScanner implements InspectionScanner {
    private static final int SAMPLE_BYTES = 8192;
    private static final int MAX_RECORD_CHARS = 1048576;
    private static final int MAX_COLUMNS = 128;
    private static final int MAX_VALUE_CHARS = 256;
    private static final char[] DELIMITERS = { ',', ';', '\t', '|' };

    @Override
    public void scan(final InputStream input, final Consumer consumer) throws IOException {
        final PushbackInputStream source = new PushbackInputStream(input, SAMPLE_BYTES);
        final byte[] sample = new byte[SAMPLE_BYTES];
        int size = 0;
        while (size < sample.length) {
            checkInterrupt();
            final int value = source.read();
            if (value < 0) {
                break;
            }
            sample[size++] = (byte) value;
        }
        source.unread(sample, 0, size);
        final Detection detection = detect(sample, size);
        final var decoder = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        final PushbackReader reader = new PushbackReader(new InputStreamReader(source, decoder), 1);
        long row = 0;
        boolean partial = false;
        boolean first = true;
        try {
            for (;;) {
                final List<String> preview = new ArrayList<>();
                final StringBuilder value = new StringBuilder();
                int columns = 1;
                int chars = 0;
                int state = 0; // start, unquoted, quoted, after quote
                boolean hadInput = false;
                boolean truncatedValue = false;
                boolean anyTruncated = false;
                String problem = null;
                boolean unsupported = false;
                for (;;) {
                    if ((chars & 8191) == 0) {
                        checkInterrupt();
                    }
                    int c = reader.read();
                    if (first) {
                        first = false;
                        if (c == '\ufeff') {
                            c = reader.read();
                        }
                    }
                    if (c < 0) {
                        if (!hadInput) {
                            if (row > 0 && (!detection.certain || partial)) {
                                throw new Partial(
                                        !detection.certain ? "CSV delimiter could not be determined unambiguously"
                                                : "CSV preview was truncated");
                            }
                            return;
                        }
                        if (state == 2) {
                            problem = "Unclosed quoted CSV field";
                        }
                        break;
                    }
                    hadInput = true;
                    if (++chars > MAX_RECORD_CHARS) {
                        problem = "CSV record exceeds the 1048576-character inspection limit";
                        unsupported = true;
                        break;
                    }
                    if (c == 0) {
                        problem = "NUL character in CSV text";
                        break;
                    }
                    if (state == 2) {
                        if (c == '"') {
                            state = 3;
                            continue;
                        }
                    } else if (state == 3 && c == '"') {
                        state = 2;
                    } else if (c == detection.delimiter) {
                        if (columns <= MAX_COLUMNS) {
                            preview.add(safePreview(value, truncatedValue));
                        }
                        anyTruncated |= truncatedValue;
                        value.setLength(0);
                        truncatedValue = false;
                        columns++;
                        state = 0;
                        continue;
                    } else if (c == '\n' || c == '\r') {
                        if (c == '\r') {
                            final int next = reader.read();
                            if (next >= 0 && next != '\n') {
                                reader.unread(next);
                            }
                        }
                        break;
                    } else if (state == 3) {
                        problem = "Unexpected character after closing CSV quote";
                        break;
                    } else if (c == '"') {
                        if (state == 0) {
                            state = 2;
                            continue;
                        }
                        problem = "Unexpected quote in unquoted CSV field";
                        break;
                    } else {
                        state = 1;
                    }
                    if (columns <= MAX_COLUMNS) {
                        if (value.length() < MAX_VALUE_CHARS) {
                            value.append((char) c);
                        } else {
                            truncatedValue = true;
                        }
                    }
                }
                if (columns <= MAX_COLUMNS) {
                    preview.add(safePreview(value, truncatedValue));
                }
                anyTruncated |= truncatedValue;
                if (problem != null && !detection.certain && !"NUL character in CSV text".equals(problem)) {
                    unsupported = true;
                }
                row++;
                final Map<String, String> metadata = new LinkedHashMap<>();
                metadata.put("format", "CSV");
                metadata.put("row", Long.toString(row));
                metadata.put("delimiter", delimiterName(detection.delimiter));
                metadata.put("columns", Integer.toString(columns));
                metadata.put("delimiterDetection", detection.certain ? "sample-based" : "ambiguous; comma assumed");
                metadata.put("limitations", "UTF-8; preview only, first 128 columns and 256 characters per value; "
                        + "header and data types are not inferred");
                if (columns > MAX_COLUMNS || anyTruncated) {
                    metadata.put("previewTruncated", "true");
                    partial = true;
                }
                if (problem != null) {
                    metadata.put("recordIncomplete", "true");
                }
                final List<Map<String, Object>> fields = new ArrayList<>(preview.size());
                for (int i = 0; i < preview.size(); i++) {
                    final Map<String, Object> field = new LinkedHashMap<>();
                    field.put("index", i + 1);
                    field.put("metadata", Map.of("value", preview.get(i)));
                    field.put("diagnosticKind", null);
                    field.put("diagnostic", null);
                    fields.add(field);
                }
                final Map<String, Object> record = new LinkedHashMap<>();
                record.put("metadata", metadata);
                record.put("fields", fields);
                record.put("diagnosticKind", problem == null ? null : unsupported ? "UNSUPPORTED" : "MALFORMED");
                record.put("diagnostic", problem);
                final Map<String, String> identity = new LinkedHashMap<>();
                identity.put("format", "CSV");
                identity.put("delimiter", delimiterName(detection.delimiter));
                identity.put("columns", Integer.toString(columns));
                consumer.accept(record, List.of(new Observation(identity,
                        problem == null ? "supported" : unsupported ? "unsupported" : "unknown")));
                if (problem != null) {
                    if (unsupported) {
                        throw new Partial(problem);
                    }
                    throw new InvalidFormat(problem);
                }

            }
        } catch (final java.nio.charset.CharacterCodingException invalid) {
            throw new UnsupportedFormat("CSV inspection requires valid UTF-8");
        }
    }

    private static String safePreview(final StringBuilder value, final boolean truncated) {
        if (truncated && value.length() > 0 && Character.isHighSurrogate(value.charAt(value.length() - 1))) {
            return value.substring(0, value.length() - 1);
        }
        return value.toString();
    }

    private static Detection detect(final byte[] sample, final int size) {
        int best = 0;
        int winner = -1;
        boolean tied = false;
        for (int candidate = 0; candidate < DELIMITERS.length; candidate++) {
            boolean quoted = false;
            boolean atStart = true;
            int count = 0;
            int expected = -1;
            int rows = 0;
            int score = 0;
            final int start = size >= 3 && (sample[0] & 255) == 0xef && (sample[1] & 255) == 0xbb
                    && (sample[2] & 255) == 0xbf ? 3 : 0;
            for (int i = start; i < size && rows < 20; i++) {
                final int c = sample[i] & 255;
                if (quoted) {
                    if (c == '"') {
                        if (i + 1 < size && sample[i + 1] == '"') {
                            i++;
                        } else {
                            quoted = false;
                        }
                    }
                } else if (c == '"' && atStart) {
                    quoted = true;
                    atStart = false;
                } else if (c == DELIMITERS[candidate]) {
                    count++;
                    atStart = true;
                } else if (c == '\n' || c == '\r') {
                    if (c == '\r' && i + 1 < size && sample[i + 1] == '\n') {
                        i++;
                    }
                    if (expected < 0) {
                        expected = count;
                    }
                    if (count > 0 && count == expected) {
                        score++;
                    }
                    rows++;
                    count = 0;
                    atStart = true;
                } else {
                    atStart = false;
                }
            }
            if (rows == 0 && !quoted && size < SAMPLE_BYTES && count > 0) {
                score = 1;
            }
            if (score > best) {
                best = score;
                winner = candidate;
                tied = false;
            } else if (score > 0 && score == best) {
                tied = true;
            }
        }
        return new Detection(winner >= 0 && !tied ? DELIMITERS[winner] : ',', winner >= 0 && !tied);
    }

    private static String delimiterName(final char delimiter) {
        return switch (delimiter) {
        case ';' -> "semicolon";
        case '\t' -> "tab";
        case '|' -> "pipe";
        default -> "comma";
        };
    }

    private static void checkInterrupt() throws IOException {
        if (Thread.currentThread().isInterrupted()) {
            throw new IOException("Inspection interrupted");
        }
    }

    private record Detection(char delimiter, boolean certain) {
    }
}
