// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PushbackInputStream;
import java.io.PushbackReader;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import ecmwf.common.technical.Cnf;

/**
 * Delimited text preview and bounded column profile; no content is interpreted or executed. Every row is a record; a
 * final "summary" record carries the profile (types, nulls, distinct counts, min/max, row count, consistency).
 */
final class CsvInspectionScanner implements InspectionScanner {
    private static final int SAMPLE_BYTES = 8192;
    private static final int MAX_RECORD_CHARS = 1048576;
    private static final int MAX_COLUMNS = 128;
    private static final int MAX_VALUE_CHARS = 256;
    private static final char[] DELIMITERS = { ',', ';', '\t', '|' };
    private static final int SAMPLE_ROWS = 21;
    private static final int MAX_DISTINCT = 1000;
    private static final long MAX_BYTES = Math.max(SAMPLE_BYTES,
            Cnf.at("Inspection", "csvMaxBytes", 64L * 1024 * 1024));

    @Override
    public void scan(final InputStream input, final Consumer consumer) throws IOException {
        final Counting counting = new Counting(input);
        final PushbackInputStream source = new PushbackInputStream(counting, SAMPLE_BYTES);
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
        final Encoding encoding = encoding(sample, size);
        final boolean sampleComplete = size < SAMPLE_BYTES;
        final byte[] text = encoding.utf8 ? sample : transcode(sample, size, encoding.charset);
        final int textSize = encoding.utf8 ? size : text.length;
        final Detection detection = detect(text, textSize, sampleComplete);
        final Sample probe = Sample.of(text, textSize, detection.delimiter, sampleComplete);
        final var decoder = encoding.charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        final PushbackReader reader = new PushbackReader(new InputStreamReader(source, decoder), 1);
        final Profile profile = new Profile(probe.header ? 1 : 0);
        final Emitter emitter = new Emitter(consumer);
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
                            if (row > 0) {
                                emitter.finish(profile, probe, encoding, detection, true);
                            }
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
                    if (c > 127) {
                        profile.nonAscii = true;
                    }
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
                                profile.cr++;
                            } else if (next == '\n') {
                                profile.crlf++;
                            } else {
                                profile.cr++;
                            }
                        } else {
                            profile.lf++;
                        }
                        break;
                    } else if (state == 3) {
                        problem = "Unexpected character after closing CSV quote";
                        break;
                    } else if (c == '"') {
                        if (state == 0) {
                            state = 2;
                            profile.quoted = true;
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
                if (problem == null) {
                    profile.row(preview, columns, row);
                }
                final Map<String, String> metadata = new LinkedHashMap<>();
                metadata.put("format", "CSV");
                metadata.put("row", Long.toString(row));
                metadata.put("delimiter", delimiterName(detection.delimiter));
                metadata.put("columns", Integer.toString(columns));
                metadata.put("delimiterDetection", detection.certain ? "sample-based" : "ambiguous; comma assumed");
                metadata.put("limitations", "Preview only, first 128 columns and 256 characters per value; "
                        + "encoding, header and line terminator of the record are sample-based");
                if (row == 1) {
                    metadata.put("encoding", encoding.name);
                    metadata.put("encodingBasis", "first " + SAMPLE_BYTES + " bytes");
                    metadata.put("lineTerminator", probe.terminator);
                    metadata.put("quoteCharacter", probe.quoted ? "\"" : "none observed in sample");
                    metadata.put("headerDetected", Boolean.toString(probe.header));
                    metadata.put("headerConfidence", probe.confidence);
                    if (probe.header) {
                        metadata.put("headerRow", "this record contains the column names");
                    }
                }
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
                emitter.emit(record, List.of(new Observation(identity,
                        problem == null ? "supported" : unsupported ? "unsupported" : "unknown")));
                if (problem != null) {
                    emitter.finish(profile, probe, encoding, detection, false);
                    if (unsupported) {
                        throw new Partial(problem);
                    }
                    throw new InvalidFormat(problem);
                }
                if (counting.count >= MAX_BYTES) {
                    emitter.finish(profile, probe, encoding, detection, false);
                    throw new Partial("CSV inspection stopped at the " + MAX_BYTES
                            + "-byte limit; row count and column profile are incomplete");
                }
            }
        } catch (final java.nio.charset.CharacterCodingException invalid) {
            profile.invalidEncoding = true;
            if (row > 0) {
                emitter.finish(profile, probe, encoding, detection, false);
            }
            throw new UnsupportedFormat(encoding.utf8 ? "CSV inspection requires valid UTF-8"
                    : "CSV inspection requires valid " + encoding.name);
        }
    }

    private static String safePreview(final StringBuilder value, final boolean truncated) {
        if (truncated && value.length() > 0 && Character.isHighSurrogate(value.charAt(value.length() - 1))) {
            return value.substring(0, value.length() - 1);
        }
        return value.toString();
    }

    private static Detection detect(final byte[] sample, final int size, final boolean complete) {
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
            if (rows == 0 && !quoted && complete && count > 0) {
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

    private static final int EMPTY = 0;
    private static final int NULL = 1;
    private static final int INT = 2;
    private static final int DEC = 3;
    private static final int BOOL = 4;
    private static final int DATE = 5;
    private static final int DATETIME = 6;
    private static final int TEXT = 7;
    private static final String[] TYPE_NAMES = { "empty", "null", "integer", "decimal", "boolean", "date", "datetime",
            "text" };

    private record Encoding(String name, Charset charset, boolean utf8, boolean invalid) {
    }

    private static Encoding encoding(final byte[] sample, final int size) {
        if (size >= 3 && (sample[0] & 255) == 0xef && (sample[1] & 255) == 0xbb && (sample[2] & 255) == 0xbf) {
            return new Encoding("UTF-8 (BOM)", StandardCharsets.UTF_8, true, false);
        }
        if (size >= 2 && (sample[0] & 255) == 0xff && (sample[1] & 255) == 0xfe) {
            return new Encoding("UTF-16LE (BOM)", StandardCharsets.UTF_16LE, false, false);
        }
        if (size >= 2 && (sample[0] & 255) == 0xfe && (sample[1] & 255) == 0xff) {
            return new Encoding("UTF-16BE (BOM)", StandardCharsets.UTF_16BE, false, false);
        }
        boolean ascii = true;
        for (int i = 0; i < size; i++) {
            if (sample[i] < 0) {
                ascii = false;
                break;
            }
        }
        if (ascii) {
            return new Encoding("US-ASCII", StandardCharsets.UTF_8, true, false);
        }
        final var result = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(sample, 0, size), java.nio.CharBuffer.allocate(size + 1), size < SAMPLE_BYTES);
        return result.isError() ? new Encoding("UTF-8 (invalid sequences)", StandardCharsets.UTF_8, true, true)
                : new Encoding("UTF-8", StandardCharsets.UTF_8, true, false);
    }

    private static byte[] transcode(final byte[] sample, final int size, final Charset charset) {
        return new String(sample, 0, size & ~1, charset).getBytes(StandardCharsets.UTF_8);
    }

    /** Header, line terminator and quote detection on the rows of the initial sample. */
    private static final class Sample {
        boolean header;
        String confidence = "none";
        String terminator = "none";
        boolean quoted;

        static Sample of(final byte[] text, final int size, final char delimiter, final boolean complete) {
            final Sample result = new Sample();
            final String chars = new String(text, 0, size, StandardCharsets.UTF_8);
            final List<List<String>> rows = new ArrayList<>();
            List<String> current = new ArrayList<>();
            final StringBuilder value = new StringBuilder();
            boolean inQuote = false;
            boolean atStart = true;
            boolean pending = false;
            for (int i = chars.length() > 0 && chars.charAt(0) == '﻿' ? 1 : 0; i < chars.length()
                    && rows.size() < SAMPLE_ROWS; i++) {
                final char c = chars.charAt(i);
                pending = true;
                if (inQuote) {
                    if (c == '"') {
                        if (i + 1 < chars.length() && chars.charAt(i + 1) == '"') {
                            value.append('"');
                            i++;
                        } else {
                            inQuote = false;
                        }
                    } else if (value.length() < MAX_VALUE_CHARS) {
                        value.append(c);
                    }
                } else if (c == '"' && atStart) {
                    inQuote = true;
                    atStart = false;
                    result.quoted = true;
                } else if (c == delimiter) {
                    current.add(value.toString());
                    value.setLength(0);
                    atStart = true;
                } else if (c == '\n' || c == '\r') {
                    if (result.terminator.equals("none")) {
                        result.terminator = c == '\n' ? "LF"
                                : i + 1 < chars.length() && chars.charAt(i + 1) == '\n' ? "CRLF" : "CR";
                    }
                    if (c == '\r' && i + 1 < chars.length() && chars.charAt(i + 1) == '\n') {
                        i++;
                    }
                    current.add(value.toString());
                    value.setLength(0);
                    rows.add(current);
                    current = new ArrayList<>();
                    atStart = true;
                    pending = false;
                } else {
                    atStart = false;
                    if (value.length() < MAX_VALUE_CHARS) {
                        value.append(c);
                    }
                }
            }
            if (pending && rows.size() < SAMPLE_ROWS && complete && !inQuote) {
                current.add(value.toString());
                rows.add(current);
            }
            result.detectHeader(rows);
            return result;
        }

        private void detectHeader(final List<List<String>> rows) {
            if (rows.size() < 2) {
                return;
            }
            final List<String> first = rows.get(0);
            final int width = Math.min(first.size(), MAX_COLUMNS);
            if (width == 0) {
                return;
            }
            final java.util.Set<String> names = new java.util.HashSet<>();
            for (int i = 0; i < width; i++) {
                final int type = classify(first.get(i));
                if (type != TEXT || first.get(i).isBlank() || first.get(i).length() > 128
                        || !names.add(first.get(i).trim().toLowerCase(Locale.ROOT))) {
                    return;
                }
            }
            int typed = 0;
            for (int i = 0; i < width; i++) {
                final int[] counts = new int[TYPE_NAMES.length];
                for (int r = 1; r < rows.size(); r++) {
                    if (i < rows.get(r).size()) {
                        counts[classify(rows.get(r).get(i))]++;
                    }
                }
                int best = -1;
                int max = 0;
                for (int t = INT; t <= DATETIME; t++) {
                    if (counts[t] > max) {
                        max = counts[t];
                        best = t;
                    }
                }
                if (best >= 0 && max > counts[TEXT]) {
                    typed++;
                }
            }
            if (typed > 0) {
                header = true;
                confidence = "high";
                return;
            }
            for (int i = 0; i < width; i++) {
                for (int r = 1; r < rows.size(); r++) {
                    if (i < rows.get(r).size() && rows.get(r).get(i).trim().equalsIgnoreCase(first.get(i).trim())) {
                        return;
                    }
                }
            }
            header = true;
            confidence = "medium";
        }
    }

    static int classify(final String raw) {
        int start = 0;
        int end = raw.length();
        while (start < end && raw.charAt(start) <= ' ') {
            start++;
        }
        while (end > start && raw.charAt(end - 1) <= ' ') {
            end--;
        }
        final int length = end - start;
        if (length == 0) {
            return EMPTY;
        }
        if (length > 64) {
            return TEXT;
        }
        final String value = raw.substring(start, end);
        switch (value.toLowerCase(Locale.ROOT)) {
        case "null", "na", "n/a", "nan", "none", "\\n", "nil", "#n/a" -> {
            return NULL;
        }
        case "true", "false", "yes", "no" -> {
            return BOOL;
        }
        default -> {
        }
        }
        final int number = number(value);
        if (number != 0) {
            return number == 1 ? INT : DEC;
        }
        if (isDateTime(value)) {
            return value.length() == 10 ? DATE : DATETIME;
        }
        return TEXT;
    }

    private static boolean digits(final String v, final int from, final int count) {
        if (from + count > v.length()) {
            return false;
        }
        for (int i = from; i < from + count; i++) {
            if (v.charAt(i) < '0' || v.charAt(i) > '9') {
                return false;
            }
        }
        return true;
    }

    private static int two(final String v, final int at) {
        return (v.charAt(at) - '0') * 10 + v.charAt(at + 1) - '0';
    }

    /** 0 if not a number, 1 for an integer, 2 for any other number. */
    private static int number(final String v) {
        int i = 0;
        final int n = v.length();
        if (v.charAt(0) == '+' || v.charAt(0) == '-') {
            i++;
        }
        int digits = 0;
        while (i < n && v.charAt(i) >= '0' && v.charAt(i) <= '9') {
            i++;
            digits++;
        }
        boolean integer = true;
        if (i < n && v.charAt(i) == '.') {
            integer = false;
            i++;
            while (i < n && v.charAt(i) >= '0' && v.charAt(i) <= '9') {
                i++;
                digits++;
            }
        }
        if (digits == 0) {
            return 0;
        }
        if (i < n && (v.charAt(i) == 'e' || v.charAt(i) == 'E')) {
            integer = false;
            i++;
            if (i < n && (v.charAt(i) == '+' || v.charAt(i) == '-')) {
                i++;
            }
            int exponent = 0;
            while (i < n && v.charAt(i) >= '0' && v.charAt(i) <= '9') {
                i++;
                exponent++;
            }
            if (exponent == 0 || exponent > 4) {
                return 0;
            }
        }
        return i == n ? integer ? 1 : 2 : 0;
    }

    private static boolean isDateTime(final String v) {
        final int n = v.length();
        if (n < 10 || !digits(v, 0, 4) || v.charAt(4) != '-' && v.charAt(4) != '/' || v.charAt(7) != v.charAt(4)
                || !digits(v, 5, 2) || !digits(v, 8, 2)) {
            return false;
        }
        final int month = two(v, 5);
        final int day = two(v, 8);
        if (month < 1 || month > 12 || day < 1 || day > 31) {
            return false;
        }
        if (n == 10) {
            return true;
        }
        if (v.charAt(10) != 'T' && v.charAt(10) != ' ' || n < 16 || !digits(v, 11, 2) || v.charAt(13) != ':'
                || !digits(v, 14, 2) || two(v, 11) > 23 || two(v, 14) > 59) {
            return false;
        }
        int i = 16;
        if (i < n && v.charAt(i) == ':') {
            if (!digits(v, i + 1, 2) || two(v, i + 1) > 60) {
                return false;
            }
            i += 3;
            if (i < n && v.charAt(i) == '.') {
                int fraction = 0;
                i++;
                while (i < n && v.charAt(i) >= '0' && v.charAt(i) <= '9') {
                    i++;
                    fraction++;
                }
                if (fraction == 0 || fraction > 9) {
                    return false;
                }
            }
        }
        if (i == n) {
            return true;
        }
        if (v.charAt(i) == 'Z') {
            return i + 1 == n;
        }
        if (v.charAt(i) != '+' && v.charAt(i) != '-' || !digits(v, i + 1, 2)) {
            return false;
        }
        i += 3;
        if (i < n && v.charAt(i) == ':') {
            i++;
        }
        return i == n || digits(v, i, 2) && i + 2 == n;
    }

    /** Fixed-memory set of up to MAX_DISTINCT 64-bit value hashes. */
    private static final class HashSet64 {
        private long[] table = new long[16];
        private int size;

        /** Returns false if the set is full and the value is new. */
        boolean add(final long hash) {
            final long h = hash == 0 ? 1 : hash;
            for (;;) {
                final int mask = table.length - 1;
                int slot = (int) (h ^ h >>> 32) & mask;
                while (table[slot] != 0) {
                    if (table[slot] == h) {
                        return true;
                    }
                    slot = slot + 1 & mask;
                }
                if (size >= MAX_DISTINCT) {
                    return false;
                }
                if ((size + 1) * 2 > table.length) {
                    final long[] old = table;
                    table = new long[old.length * 2];
                    for (final long v : old) {
                        if (v != 0) {
                            final int m = table.length - 1;
                            int s = (int) (v ^ v >>> 32) & m;
                            while (table[s] != 0) {
                                s = s + 1 & m;
                            }
                            table[s] = v;
                        }
                    }
                    continue;
                }
                table[slot] = h;
                size++;
                return true;
            }
        }

        int size() {
            return size;
        }
    }

    private static final class Column {
        final long[] counts = new long[TYPE_NAMES.length];
        final HashSet64 distinct = new HashSet64();
        boolean capped;
        double min = Double.POSITIVE_INFINITY;
        double max = Double.NEGATIVE_INFINITY;
        String minText;
        String maxText;

        void add(final String raw) {
            final int type = classify(raw);
            counts[type]++;
            if (type == EMPTY || type == NULL) {
                return;
            }
            final String value = raw.trim();
            long hash = 0xcbf29ce484222325L;
            for (int i = 0; i < value.length(); i++) {
                hash = (hash ^ value.charAt(i)) * 0x100000001b3L;
            }
            hash ^= hash >>> 29;
            hash *= 0xbf58476d1ce4e5b9L;
            hash ^= hash >>> 32;
            if (!distinct.add(hash)) {
                capped = true;
            }
            if (type == INT || type == DEC) {
                final double number = Double.parseDouble(value);
                if (number < min) {
                    min = number;
                    minText = value;
                }
                if (number > max) {
                    max = number;
                    maxText = value;
                }
            }
        }

        String type() {
            final long ints = counts[INT];
            final long decs = counts[DEC];
            final long bools = counts[BOOL];
            final long dates = counts[DATE];
            final long times = counts[DATETIME];
            final long texts = counts[TEXT];
            final long total = ints + decs + bools + dates + times + texts;
            if (total == 0) {
                return "empty";
            }
            if (ints == total) {
                return "integer";
            }
            if (ints + decs == total) {
                return "decimal";
            }
            if (bools == total) {
                return "boolean";
            }
            if (dates == total) {
                return "date";
            }
            if (dates + times == total) {
                return "datetime";
            }
            return "text";
        }

        String breakdown() {
            final StringBuilder result = new StringBuilder();
            for (int t = INT; t < TYPE_NAMES.length; t++) {
                if (counts[t] > 0) {
                    result.append(result.length() > 0 ? ", " : "").append(TYPE_NAMES[t]).append(':').append(counts[t]);
                }
            }
            return result.toString();
        }
    }

    /** Streaming statistics with memory bounded by the number of columns. */
    private static final class Profile {
        private final int headerRows;
        private final Column[] columns = new Column[MAX_COLUMNS];
        private List<String> names = List.of();
        long rows;
        long dataRows;
        long ragged;
        int firstColumns = -1;
        int minColumns = Integer.MAX_VALUE;
        int maxColumns;
        long lf;
        long crlf;
        long cr;
        boolean quoted;
        boolean nonAscii;
        boolean invalidEncoding;

        Profile(final int headerRows) {
            this.headerRows = headerRows;
        }

        void row(final List<String> values, final int width, final long number) {
            rows++;
            if (firstColumns < 0) {
                firstColumns = width;
            } else if (width != firstColumns) {
                ragged++;
            }
            minColumns = Math.min(minColumns, width);
            maxColumns = Math.max(maxColumns, width);
            if (number <= headerRows) {
                names = new ArrayList<>(values);
                return;
            }
            dataRows++;
            for (int i = 0; i < values.size() && i < MAX_COLUMNS; i++) {
                if (columns[i] == null) {
                    columns[i] = new Column();
                }
                columns[i].add(values.get(i));
            }
        }
    }

    /**
     * Holds back each row record until the next one is read, so that the profile of the whole stream can be attached to
     * the last record without adding records.
     */
    private static final class Emitter {
        private final Consumer consumer;
        private Map<String, Object> record;
        private List<Observation> observations;

        Emitter(final Consumer consumer) {
            this.consumer = consumer;
        }

        void emit(final Map<String, Object> next, final List<Observation> nextObservations) throws IOException {
            flush();
            record = next;
            observations = nextObservations;
        }

        private void flush() throws IOException {
            if (record != null) {
                final var done = record;
                record = null;
                consumer.accept(done, observations);
            }
        }

        @SuppressWarnings("unchecked")
        void finish(final Profile profile, final Sample probe, final Encoding encoding, final Detection detection,
                final boolean complete) throws IOException {
            if (record != null) {
                profile(profile, probe, encoding, detection, complete, (Map<String, String>) record.get("metadata"),
                        record);
            }
            flush();
        }
    }

    private static void profile(final Profile profile, final Sample probe, final Encoding encoding,
            final Detection detection, final boolean complete, final Map<String, String> target,
            final Map<String, Object> record) {
        final Map<String, String> metadata = new LinkedHashMap<>();
        metadata.put("delimiter", delimiterName(detection.delimiter));
        metadata.put("encoding", profile.invalidEncoding ? "UTF-8 (invalid sequences)"
                : encoding.utf8 && encoding.name.equals("US-ASCII") && profile.nonAscii ? "UTF-8" : encoding.name);
        metadata.put("rowCount", Long.toString(profile.rows));
        metadata.put("dataRowCount", Long.toString(profile.dataRows));
        metadata.put("rowCountComplete", Boolean.toString(complete));
        metadata.put("headerDetected", Boolean.toString(probe.header));
        metadata.put("headerConfidence", probe.confidence);
        metadata.put("columns", Integer.toString(Math.max(0, profile.firstColumns)));
        metadata.put("minColumns", Integer.toString(profile.rows == 0 ? 0 : profile.minColumns));
        metadata.put("maxColumns", Integer.toString(profile.maxColumns));
        metadata.put("raggedRows", Long.toString(profile.ragged));
        metadata.put("columnCountConsistent", Boolean.toString(profile.ragged == 0));
        metadata.put("quoteCharacter", profile.quoted ? "\"" : "none");
        final int kinds = (profile.lf > 0 ? 1 : 0) + (profile.crlf > 0 ? 1 : 0) + (profile.cr > 0 ? 1 : 0);
        metadata.put("lineTerminator",
                kinds == 0 ? "none" : kinds > 1 ? "mixed" : profile.lf > 0 ? "LF" : profile.crlf > 0 ? "CRLF" : "CR");
        if (profile.firstColumns > MAX_COLUMNS) {
            metadata.put("profileTruncated", "true; first " + MAX_COLUMNS + " columns profiled");
        }
        metadata.put("limitations",
                "Column profile covers the rows read" + (complete ? "" : " before inspection stopped")
                        + "; distinct counts stop at " + MAX_DISTINCT + " per column; values are limited to "
                        + MAX_VALUE_CHARS + " characters");
        final List<Map<String, Object>> fields = new ArrayList<>();
        for (int i = 0; i < Math.min(MAX_COLUMNS, Math.max(profile.firstColumns, 0)); i++) {
            final Column column = profile.columns[i];
            if (column == null) {
                continue;
            }
            final Map<String, String> info = new LinkedHashMap<>();
            final String name = i < profile.names.size() && probe.header ? profile.names.get(i) : null;
            info.put("name", name != null && !name.isBlank() ? name : "column " + (i + 1));
            info.put("type", column.type());
            info.put("typeBreakdown", column.breakdown());
            final long empty = column.counts[EMPTY];
            final long nulls = column.counts[NULL];
            info.put("emptyCount", Long.toString(empty));
            info.put("nullCount", Long.toString(nulls));
            info.put("nullPercent", profile.dataRows == 0 ? "0"
                    : String.format(Locale.ROOT, "%.2f", 100.0 * (empty + nulls) / profile.dataRows));
            info.put("distinctCount", column.distinct.size() + (column.capped ? "+" : ""));
            if (column.minText != null) {
                info.put("min", column.minText);
                info.put("max", column.maxText);
            }
            final Map<String, Object> field = new LinkedHashMap<>();
            field.put("index", i + 1);
            field.put("metadata", info);
            field.put("diagnosticKind", null);
            field.put("diagnostic", null);
            fields.add(field);
        }
        for (final var entry : metadata.entrySet()) {
            target.put("profile." + entry.getKey(), entry.getValue());
        }
        record.put("columns", fields);
    }

    private static final class Counting extends java.io.FilterInputStream {
        long count;

        Counting(final InputStream in) {
            super(in);
        }

        @Override
        public int read() throws IOException {
            final int value = in.read();
            if (value >= 0) {
                count++;
            }
            return value;
        }

        @Override
        public int read(final byte[] bytes, final int offset, final int length) throws IOException {
            final int read = in.read(bytes, offset, length);
            if (read > 0) {
                count += read;
            }
            return read;
        }
    }

    private record Detection(char delimiter, boolean certain) {
    }
}
