// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import ecmwf.common.technical.Cnf;
import ecmwf.ecpds.mover.service.InspectionScanner.InvalidFormat;
import ecmwf.ecpds.mover.service.InspectionScanner.Partial;
import ecmwf.ecpds.mover.service.InspectionScanner.UnsupportedFormat;

/**
 * Small bounds-checked reader of the SQLite file format. It never uses a JDBC driver or native code: pages are read
 * through {@link InspectionSeekable} (one page at a time, with a page budget and a fetched bytes budget) and decoded by
 * hand. Only table b-trees are walked.
 */
final class SqliteReader {
    private static final byte[] MAGIC = "SQLite format 3\0".getBytes(StandardCharsets.US_ASCII);
    private static final int MAX_DEPTH = 24;
    private static final int MAX_STACK = 65536;
    private static final int CACHE_PAGES = 8;
    private static final int MAX_RECORD_COLUMNS = 64;

    /** The configurable caps, keyed by scanner prefix (for example "sqlite" or "geopackage"). */
    record Limits(int maxPages, int maxCountPages, long maxFetchBytes, int maxObjects, int maxColumns,
            int maxColumnsPerTable, int maxRecordBytes, int maxSqlBytes, int maxOverflowPages) {
        static Limits of(final String prefix) {
            return new Limits(Math.max(1, Cnf.at("Inspection", prefix + "MaxPages", 2000)),
                    Math.max(1, Cnf.at("Inspection", prefix + "MaxCountPages", 200)),
                    Math.max(65536L, Cnf.at("Inspection", prefix + "MaxFetchBytes", 16L * 1024 * 1024)),
                    Math.max(1, Cnf.at("Inspection", prefix + "MaxObjects", 5000)),
                    Math.max(0, Cnf.at("Inspection", prefix + "MaxColumns", 20000)),
                    Math.max(1, Cnf.at("Inspection", prefix + "MaxColumnsPerTable", 512)),
                    Math.max(256, Math.min(1 << 20, Cnf.at("Inspection", prefix + "MaxRecordBytes", 16384))),
                    Math.max(64, Math.min(1 << 16, Cnf.at("Inspection", prefix + "MaxSqlBytes", 8192))),
                    Math.max(0, Math.min(1024, Cnf.at("Inspection", prefix + "MaxOverflowPages", 32))));
        }
    }

    /** A page budget. */
    static final class Budget {
        private final int max;
        private int used;

        Budget(final int max) {
            this.max = max;
        }

        int used() {
            return used;
        }
    }

    /** A schema entry read from sqlite_master. */
    record SchemaObject(String type, String name, String table, long rootPage, String sql, boolean sqlTruncated) {
    }

    record Column(String name, String type, boolean primaryKey, boolean notNull, boolean autoIncrement) {
    }

    /** The result of parsing a CREATE TABLE statement. */
    record TableDef(List<Column> columns, boolean withoutRowid, boolean virtual, String module, int rowidAlias,
            boolean columnsTruncated) {
        int indexOf(final String name) {
            for (int i = 0; i < columns.size(); i++) {
                if (columns.get(i).name().equalsIgnoreCase(name)) {
                    return i;
                }
            }
            return -1;
        }
    }

    /** One decoded table row. */
    record Row(long rowid, Object[] values, boolean truncated) {
    }

    @FunctionalInterface
    interface RowVisitor {
        /** @return false to stop the walk */
        boolean row(Row row) throws IOException;
    }

    private final InputStream input;
    private final InspectionSeekable seekable;
    private final Limits limits;
    private final Map<Integer, byte[]> cache = new LinkedHashMap<>(16, 0.75f, true) {
        private static final long serialVersionUID = 1L;

        @Override
        protected boolean removeEldestEntry(final Map.Entry<Integer, byte[]> eldest) {
            return size() > CACHE_PAGES;
        }
    };
    private byte[] firstPage;
    private final byte[] header = new byte[100];

    int pageSize;
    int reserved;
    int writeVersion;
    int readVersion;
    int encoding;
    long headerPages;
    long freelistTrunk;
    long freelistPages;
    long schemaCookie;
    long schemaFormat;
    long defaultCacheSize;
    long largestRoot;
    long userVersion;
    long incrementalVacuum;
    long applicationId;
    long versionValidFor;
    long changeCounter;
    long sqliteVersion;
    long fileLength = -1;
    long pageCount;
    boolean sizeFromHeader;
    boolean truncated;
    private Charset charset = StandardCharsets.UTF_8;

    private SqliteReader(final InputStream input, final Limits limits) {
        this.input = input;
        this.seekable = input instanceof InspectionSeekable s ? s : null;
        this.limits = limits;
    }

    /**
     * Opens the database: reads and validates the 100-byte header and the first page.
     *
     * @param input
     *            the stream, positioned at the start of the file
     * @param limits
     *            the caps
     *
     * @return the reader
     *
     * @throws IOException
     *             if the file is not a valid SQLite database
     */
    static SqliteReader open(final InputStream input, final Limits limits) throws IOException {
        final var reader = new SqliteReader(input, limits);
        reader.readHeader();
        return reader;
    }

    boolean random() {
        return seekable != null;
    }

    long fetched() {
        return seekable != null ? seekable.fetched() : 0;
    }

    Limits limits() {
        return limits;
    }

    private static void interrupted() throws IOException {
        if (Thread.currentThread().isInterrupted()) {
            throw new IOException("Inspection interrupted");
        }
    }

    private static int readFully(final InputStream in, final byte[] target, final int offset, final int length)
            throws IOException {
        int done = 0;
        while (done < length) {
            interrupted();
            final int n = in.read(target, offset + done, length - done);
            if (n < 0) {
                break;
            }
            done += n;
        }
        return done;
    }

    private static int u16(final byte[] b, final int o) {
        return (b[o] & 0xff) << 8 | b[o + 1] & 0xff;
    }

    private static long u32(final byte[] b, final int o) {
        return (long) (b[o] & 0xff) << 24 | (b[o + 1] & 0xff) << 16 | (b[o + 2] & 0xff) << 8 | b[o + 3] & 0xff;
    }

    private void readHeader() throws IOException {
        final int got = readFully(input, header, 0, 100);
        if (got < 16) {
            throw new UnsupportedFormat("Not an SQLite database");
        }
        for (int i = 0; i < MAGIC.length; i++) {
            if (header[i] != MAGIC[i]) {
                throw new UnsupportedFormat("Not an SQLite database (missing or encrypted header)");
            }
        }
        if (got < 100) {
            throw new InvalidFormat("Truncated SQLite header");
        }
        final int rawPageSize = u16(header, 16);
        pageSize = rawPageSize == 1 ? 65536 : rawPageSize;
        if (pageSize < 512 || pageSize > 65536 || Integer.bitCount(pageSize) != 1) {
            throw new InvalidFormat("Invalid SQLite page size");
        }
        writeVersion = header[18] & 0xff;
        readVersion = header[19] & 0xff;
        reserved = header[20] & 0xff;
        if (header[21] != 64 || header[22] != 32 || header[23] != 32) {
            throw new InvalidFormat("Invalid SQLite payload fractions");
        }
        if (pageSize - reserved < 480) {
            throw new InvalidFormat("Invalid SQLite reserved space");
        }
        changeCounter = u32(header, 24);
        headerPages = u32(header, 28);
        freelistTrunk = u32(header, 32);
        freelistPages = u32(header, 36);
        schemaCookie = u32(header, 40);
        schemaFormat = u32(header, 44);
        defaultCacheSize = u32(header, 48);
        largestRoot = u32(header, 52);
        encoding = (int) u32(header, 56);
        userVersion = (int) u32(header, 60);
        incrementalVacuum = u32(header, 64);
        applicationId = (int) u32(header, 68);
        versionValidFor = u32(header, 92);
        sqliteVersion = u32(header, 96);
        if (encoding < 1 || encoding > 3) {
            throw new InvalidFormat("Invalid SQLite text encoding");
        }
        if (schemaFormat > 4) {
            throw new InvalidFormat("Invalid SQLite schema format");
        }
        charset = switch (encoding) {
        case 2 -> StandardCharsets.UTF_16LE;
        case 3 -> StandardCharsets.UTF_16BE;
        default -> StandardCharsets.UTF_8;
        };
        fileLength = seekable != null && seekable.length() > 0 ? seekable.length() : -1;
        final long filePages = fileLength > 0 ? fileLength / pageSize : -1;
        sizeFromHeader = headerPages > 0 && versionValidFor == changeCounter;
        long pages = sizeFromHeader ? headerPages : filePages > 0 ? filePages : 1;
        if (filePages >= 0 && pages > filePages) {
            pages = filePages;
            truncated = true;
        }
        if (pages < 1) {
            throw new InvalidFormat("Truncated SQLite file");
        }
        pageCount = pages;
        firstPage = new byte[pageSize];
        System.arraycopy(header, 0, firstPage, 0, 100);
        final int rest = readFully(input, firstPage, 100, pageSize - 100);
        if (rest < pageSize - 100) {
            throw new InvalidFormat("Truncated SQLite first page");
        }
    }

    /** @return the application identifier as text when printable, otherwise as hexadecimal */
    String applicationName() {
        final int id = (int) applicationId;
        if (id == 0) {
            return null;
        }
        final var text = new StringBuilder();
        for (int shift = 24; shift >= 0; shift -= 8) {
            final int c = id >>> shift & 0xff;
            if (c < 32 || c > 126) {
                return String.format(Locale.ROOT, "0x%08X", id);
            }
            text.append((char) c);
        }
        return text.toString();
    }

    String encodingName() {
        return switch (encoding) {
        case 2 -> "UTF-16le";
        case 3 -> "UTF-16be";
        default -> "UTF-8";
        };
    }

    String versionText() {
        return sqliteVersion / 1000000 + "." + sqliteVersion / 1000 % 1000 + "." + sqliteVersion % 1000;
    }

    byte[] page(final int number, final Budget budget) throws IOException {
        interrupted();
        if (number < 1 || number > pageCount) {
            throw new InvalidFormat("SQLite page number out of range");
        }
        if (number == 1) {
            return firstPage;
        }
        final byte[] cached = cache.get(number);
        if (cached != null) {
            return cached;
        }
        if (seekable == null) {
            throw new Partial("Random access is required to read this SQLite page");
        }
        if (budget.used >= budget.max) {
            throw new Partial("SQLite page read limit reached");
        }
        if (seekable.fetched() > limits.maxFetchBytes()) {
            throw new Partial("SQLite fetched bytes limit reached");
        }
        budget.used++;
        seekable.seek((long) (number - 1) * pageSize);
        final byte[] data = new byte[pageSize];
        if (readFully(input, data, 0, pageSize) < pageSize) {
            throw new InvalidFormat("Truncated SQLite page");
        }
        cache.put(number, data);
        return data;
    }

    // ---------------------------------------------------------------- varints and records

    /** Decodes a varint at the offset; the result packs value and length: returns value, length in lengthOut[0]. */
    private static long varint(final byte[] b, final int offset, final int end, final int[] lengthOut)
            throws InvalidFormat {
        long value = 0;
        for (int i = 0; i < 8; i++) {
            if (offset + i >= end) {
                throw new InvalidFormat("Truncated SQLite varint");
            }
            final int c = b[offset + i] & 0xff;
            value = value << 7 | c & 0x7f;
            if ((c & 0x80) == 0) {
                lengthOut[0] = i + 1;
                return value;
            }
        }
        if (offset + 8 >= end) {
            throw new InvalidFormat("Truncated SQLite varint");
        }
        lengthOut[0] = 9;
        return value << 8 | b[offset + 8] & 0xff;
    }

    private static final class Leaf {
        long rowid;
        byte[] payload;
        int payloadLength;
        long totalPayload;
    }

    /** Reads a table leaf cell, following overflow pages up to the record cap. */
    private void readCell(final byte[] page, final int ptr, final Budget budget, final Leaf cell) throws IOException {
        final int usable = pageSize - reserved;
        final int[] len = new int[1];
        final long total = varint(page, ptr, usable, len);
        int pos = ptr + len[0];
        cell.rowid = varint(page, pos, usable, len);
        pos += len[0];
        if (total < 0 || total > Integer.MAX_VALUE) {
            throw new InvalidFormat("Invalid SQLite payload size");
        }
        cell.totalPayload = total;
        final int maxLocal = usable - 35;
        final int minLocal = (usable - 12) * 32 / 255 - 23;
        final int local;
        if (total <= maxLocal) {
            local = (int) total;
        } else {
            final int k = (int) (minLocal + (total - minLocal) % (usable - 4));
            local = k <= maxLocal ? k : minLocal;
        }
        if (pos + local > usable || pos + local < 0) {
            throw new InvalidFormat("SQLite cell exceeds its page");
        }
        final int want = (int) Math.min(total, limits.maxRecordBytes());
        final byte[] payload = new byte[want];
        final int first = Math.min(local, want);
        System.arraycopy(page, pos, payload, 0, first);
        int have = first;
        if (total > local && have < want) {
            if (pos + local + 4 > usable) {
                throw new InvalidFormat("SQLite cell exceeds its page");
            }
            long next = u32(page, pos + local);
            int hops = 0;
            while (have < want && next != 0) {
                if (++hops > limits.maxOverflowPages() || next > pageCount) {
                    break;
                }
                final byte[] overflow = page((int) next, budget);
                final int n = Math.min(usable - 4, want - have);
                System.arraycopy(overflow, 4, payload, have, n);
                have += n;
                next = u32(overflow, 0);
            }
        }
        cell.payload = payload;
        cell.payloadLength = have;
    }

    private boolean decodeTruncated;

    /** Decodes a record. Values past the available payload are null; texts are cut at maxText bytes. */
    private Object[] decode(final byte[] payload, final int length, final long total, final int maxText)
            throws InvalidFormat {
        decodeTruncated = length < total;
        final int[] len = new int[1];
        final long headerSize = varint(payload, 0, length, len);
        if (headerSize < len[0] || headerSize > length) {
            throw new InvalidFormat("Invalid SQLite record header");
        }
        int pos = len[0];
        final var serial = new long[MAX_RECORD_COLUMNS];
        int count = 0;
        while (pos < headerSize && count < MAX_RECORD_COLUMNS) {
            serial[count++] = varint(payload, pos, (int) headerSize, len);
            pos += len[0];
        }
        final Object[] values = new Object[count];
        long offset = headerSize;
        for (int i = 0; i < count; i++) {
            final long type = serial[i];
            final long size;
            if (type >= 12) {
                size = (type - 12) / 2;
            } else {
                size = switch ((int) type) {
                case 1 -> 1;
                case 2 -> 2;
                case 3 -> 3;
                case 4 -> 4;
                case 5 -> 6;
                case 6, 7 -> 8;
                default -> 0;
                };
            }
            if (offset > length) {
                decodeTruncated = true;
                break;
            }
            final int available = (int) Math.min(size, length - offset);
            if (available < size && type < 12) {
                decodeTruncated = true;
                break;
            }
            final int at = (int) offset;
            if (type >= 1 && type <= 6) {
                long v = (payload[at] & 0x80) != 0 ? -1 : 0;
                for (int j = 0; j < size; j++) {
                    v = v << 8 | payload[at + j] & 0xff;
                }
                values[i] = v;
            } else if (type == 7) {
                values[i] = Double.longBitsToDouble(((long) (int) u32(payload, at) << 32) | u32(payload, at + 4));
            } else if (type == 8) {
                values[i] = 0L;
            } else if (type == 9) {
                values[i] = 1L;
            } else if (type >= 13 && (type & 1) == 1) {
                final int n = (int) Math.min(available, maxText);
                if (size > n) {
                    decodeTruncated = true;
                }
                values[i] = new String(payload, at, n, charset);
            } else if (type >= 12 && available < size) {
                decodeTruncated = true;
            }
            offset += size;
        }
        return values;
    }

    // ---------------------------------------------------------------- b-tree walk

    /**
     * Walks a table b-tree in key order.
     *
     * @return the number of pages visited
     */
    int walkRows(final long root, final Budget budget, final int maxText, final RowVisitor visitor) throws IOException {
        if (root < 1 || root > pageCount) {
            throw new InvalidFormat("SQLite root page out of range");
        }
        final var stack = new ArrayDeque<int[]>();
        final Set<Integer> seen = new HashSet<>();
        final var cell = new Leaf();
        stack.push(new int[] { (int) root, 0 });
        while (!stack.isEmpty()) {
            final int[] frame = stack.pop();
            if (frame[1] > MAX_DEPTH || !seen.add(frame[0])) {
                throw new InvalidFormat("Invalid SQLite b-tree structure");
            }
            final byte[] page = page(frame[0], budget);
            final int base = frame[0] == 1 ? 100 : 0;
            final int type = page[base] & 0xff;
            final int cells = u16(page, base + 3);
            final int usable = pageSize - reserved;
            if (type == 0x05) {
                final int array = base + 12;
                if (array + 2 * cells > usable) {
                    throw new InvalidFormat("Invalid SQLite interior page");
                }
                final long rightMost = u32(page, base + 8);
                if (stack.size() + cells + 1 > MAX_STACK) {
                    throw new Partial("SQLite b-tree too wide to walk");
                }
                if (rightMost < 1 || rightMost > pageCount) {
                    throw new InvalidFormat("SQLite child page out of range");
                }
                stack.push(new int[] { (int) rightMost, frame[1] + 1 });
                for (int i = cells - 1; i >= 0; i--) {
                    final int ptr = u16(page, array + 2 * i);
                    if (ptr < array || ptr + 4 > usable) {
                        throw new InvalidFormat("Invalid SQLite cell pointer");
                    }
                    final long child = u32(page, ptr);
                    if (child < 1 || child > pageCount) {
                        throw new InvalidFormat("SQLite child page out of range");
                    }
                    stack.push(new int[] { (int) child, frame[1] + 1 });
                }
            } else if (type == 0x0d) {
                final int array = base + 8;
                if (array + 2 * cells > usable) {
                    throw new InvalidFormat("Invalid SQLite leaf page");
                }
                for (int i = 0; i < cells; i++) {
                    final int ptr = u16(page, array + 2 * i);
                    if (ptr < array || ptr >= usable) {
                        throw new InvalidFormat("Invalid SQLite cell pointer");
                    }
                    if ((i & 255) == 0) {
                        interrupted();
                    }
                    readCell(page, ptr, budget, cell);
                    final Object[] values = cell.payloadLength == 0 ? new Object[0]
                            : decode(cell.payload, cell.payloadLength, cell.totalPayload, maxText);
                    if (!visitor.row(new Row(cell.rowid, values, decodeTruncated))) {
                        return seen.size();
                    }
                }
            } else {
                throw new InvalidFormat("Unexpected SQLite b-tree page type");
            }
        }
        return seen.size();
    }

    /**
     * Counts the rows of a rowid table when its b-tree is small, without decoding any record.
     *
     * @return the row count or -1 when the table is too large to count cheaply or the budget is exhausted
     */
    long countRows(final long root, final Budget budget) throws IOException {
        if (root < 1 || root > pageCount || seekable == null && root != 1) {
            return -1;
        }
        final var stack = new ArrayDeque<int[]>();
        final Set<Integer> seen = new HashSet<>();
        stack.push(new int[] { (int) root, 0 });
        long rows = 0;
        try {
            while (!stack.isEmpty()) {
                final int[] frame = stack.pop();
                if (frame[1] > MAX_DEPTH || !seen.add(frame[0])) {
                    return -1;
                }
                if (seen.size() > limits.maxCountPages()) {
                    return -1;
                }
                final byte[] page = page(frame[0], budget);
                final int base = frame[0] == 1 ? 100 : 0;
                final int type = page[base] & 0xff;
                final int cells = u16(page, base + 3);
                final int usable = pageSize - reserved;
                if (type == 0x0d) {
                    rows += cells;
                } else if (type == 0x05) {
                    final int array = base + 12;
                    if (array + 2 * cells > usable || stack.size() + cells + 1 > MAX_STACK) {
                        return -1;
                    }
                    final long rightMost = u32(page, base + 8);
                    if (rightMost < 1 || rightMost > pageCount) {
                        return -1;
                    }
                    stack.push(new int[] { (int) rightMost, frame[1] + 1 });
                    for (int i = cells - 1; i >= 0; i--) {
                        final int ptr = u16(page, array + 2 * i);
                        if (ptr < array || ptr + 4 > usable) {
                            return -1;
                        }
                        final long child = u32(page, ptr);
                        if (child < 1 || child > pageCount) {
                            return -1;
                        }
                        stack.push(new int[] { (int) child, frame[1] + 1 });
                    }
                } else {
                    return -1;
                }
            }
        } catch (final Partial | InvalidFormat e) {
            return -1;
        }
        return rows;
    }

    // ---------------------------------------------------------------- schema

    /**
     * Reads sqlite_master.
     *
     * @param out
     *            receives the objects
     *
     * @return true if the whole schema was read, false if a cap was hit
     */
    boolean schema(final List<SchemaObject> out, final Budget budget) throws IOException {
        final boolean[] complete = { true };
        try {
            walkRows(1, budget, limits.maxSqlBytes(), row -> {
                final Object[] v = row.values();
                if (v.length < 4 || !(v[0] instanceof String type) || !(v[1] instanceof String name)) {
                    return true;
                }
                if (out.size() >= limits.maxObjects()) {
                    complete[0] = false;
                    return false;
                }
                final String table = v[2] instanceof String s ? s : name;
                final long root = v[3] instanceof Long l ? l : 0;
                final String sql = v.length > 4 && v[4] instanceof String s ? s : null;
                out.add(new SchemaObject(type, name, table, root, sql, row.truncated()));
                return true;
            });
        } catch (final Partial e) {
            complete[0] = false;
        }
        return complete[0];
    }

    // ---------------------------------------------------------------- CREATE TABLE parsing

    private record Tok(char kind, String text) {
        boolean word(final String w) {
            return kind == 'w' && text.equalsIgnoreCase(w);
        }

        boolean punct(final char c) {
            return kind == 'p' && text.charAt(0) == c;
        }
    }

    private static final int MAX_TOKENS = 12000;
    private static final int MAX_TOKEN_CHARS = 256;
    private static final Set<String> CONSTRAINT_WORDS = Set.of("CONSTRAINT", "PRIMARY", "NOT", "NULL", "UNIQUE",
            "CHECK", "DEFAULT", "COLLATE", "REFERENCES", "GENERATED", "AS");

    private static List<Tok> tokenize(final String sql) {
        final var tokens = new ArrayList<Tok>();
        final int n = sql.length();
        int i = 0;
        while (i < n && tokens.size() < MAX_TOKENS) {
            final char c = sql.charAt(i);
            if (Character.isWhitespace(c)) {
                i++;
            } else if (c == '-' && i + 1 < n && sql.charAt(i + 1) == '-') {
                while (i < n && sql.charAt(i) != '\n') {
                    i++;
                }
            } else if (c == '/' && i + 1 < n && sql.charAt(i + 1) == '*') {
                final int end = sql.indexOf("*/", i + 2);
                i = end < 0 ? n : end + 2;
            } else if (c == '"' || c == '\'' || c == '`' || c == '[') {
                final char close = c == '[' ? ']' : c;
                final var text = new StringBuilder();
                i++;
                while (i < n) {
                    final char d = sql.charAt(i);
                    if (d == close) {
                        if (close != ']' && i + 1 < n && sql.charAt(i + 1) == close) {
                            text.append(close);
                            i += 2;
                            continue;
                        }
                        i++;
                        break;
                    }
                    if (text.length() < MAX_TOKEN_CHARS) {
                        text.append(d);
                    }
                    i++;
                }
                tokens.add(new Tok(c == '\'' ? 's' : 'q', text.toString()));
            } else if (Character.isLetterOrDigit(c) || c == '_' || c == '$' || c > 127) {
                final int start = i;
                while (i < n && (Character.isLetterOrDigit(sql.charAt(i)) || sql.charAt(i) == '_'
                        || sql.charAt(i) == '$' || sql.charAt(i) > 127)) {
                    i++;
                }
                tokens.add(new Tok('w', sql.substring(start, Math.min(i, start + MAX_TOKEN_CHARS))));
            } else {
                tokens.add(new Tok('p', String.valueOf(c)));
                i++;
            }
        }
        return tokens;
    }

    /**
     * Parses a CREATE TABLE statement with a simple bounded tokenizer.
     *
     * @return the definition, never null
     */
    TableDef parseCreate(final String sql) {
        if (sql == null) {
            return new TableDef(List.of(), false, false, null, -1, false);
        }
        final List<Tok> t = tokenize(sql);
        int i = 0;
        if (i < t.size() && t.get(i).word("CREATE")) {
            i++;
        }
        while (i < t.size() && (t.get(i).word("TEMP") || t.get(i).word("TEMPORARY"))) {
            i++;
        }
        boolean virtual = false;
        if (i < t.size() && t.get(i).word("VIRTUAL")) {
            virtual = true;
            i++;
        }
        if (i < t.size() && t.get(i).word("TABLE")) {
            i++;
        }
        if (i + 2 < t.size() && t.get(i).word("IF") && t.get(i + 1).word("NOT") && t.get(i + 2).word("EXISTS")) {
            i += 3;
        }
        // skip the (possibly schema-qualified) name
        while (i < t.size() && !t.get(i).punct('(') && !t.get(i).word("USING") && !t.get(i).word("AS")) {
            i++;
        }
        if (virtual) {
            String module = null;
            if (i < t.size() && t.get(i).word("USING") && i + 1 < t.size()) {
                module = t.get(i + 1).text();
            }
            return new TableDef(List.of(), false, true, module, -1, false);
        }
        if (i >= t.size() || !t.get(i).punct('(')) {
            return new TableDef(List.of(), false, false, null, -1, false);
        }
        i++;
        final var columns = new ArrayList<Column>();
        final var pkNames = new HashSet<String>();
        final var segment = new ArrayList<Tok>();
        int depth = 0;
        boolean closed = false;
        boolean cut = false;
        for (; i < t.size(); i++) {
            final Tok tok = t.get(i);
            if (tok.punct('(')) {
                depth++;
            } else if (tok.punct(')')) {
                if (depth == 0) {
                    closed = true;
                    columnOrConstraint(segment, columns, pkNames, limits.maxColumnsPerTable());
                    segment.clear();
                    i++;
                    break;
                }
                depth--;
            } else if (tok.punct(',') && depth == 0) {
                columnOrConstraint(segment, columns, pkNames, limits.maxColumnsPerTable());
                segment.clear();
                continue;
            }
            segment.add(tok);
        }
        if (!closed) {
            cut = true;
        }
        boolean withoutRowid = false;
        for (; i + 1 < t.size(); i++) {
            if (t.get(i).word("WITHOUT") && t.get(i + 1).word("ROWID")) {
                withoutRowid = true;
            }
        }
        final var finalColumns = new ArrayList<Column>(columns.size());
        int pkCount = 0;
        int pkIndex = -1;
        for (int c = 0; c < columns.size(); c++) {
            final Column col = columns.get(c);
            final boolean pk = col.primaryKey() || pkNames.contains(col.name().toLowerCase(Locale.ROOT));
            if (pk) {
                pkCount++;
                pkIndex = c;
            }
            finalColumns.add(
                    new Column(col.name(), col.type(), pk, col.notNull() || pk && withoutRowid, col.autoIncrement()));
        }
        final int alias = !withoutRowid && pkCount == 1 && finalColumns.get(pkIndex).type().equalsIgnoreCase("INTEGER")
                ? pkIndex : -1;
        return new TableDef(finalColumns, withoutRowid, false, null, alias,
                cut || columns.size() >= limits.maxColumnsPerTable());
    }

    private static void columnOrConstraint(final List<Tok> seg, final List<Column> columns, final Set<String> pk,
            final int maxColumns) {
        if (seg.isEmpty()) {
            return;
        }
        int s = 0;
        if (seg.get(0).word("CONSTRAINT")) {
            s = 2;
        }
        if (s >= seg.size()) {
            return;
        }
        final Tok first = seg.get(s);
        if (first.kind() == 'w'
                && (first.word("PRIMARY") || first.word("UNIQUE") || first.word("CHECK") || first.word("FOREIGN"))) {
            if (first.word("PRIMARY") && s + 2 < seg.size() && seg.get(s + 1).word("KEY")
                    && seg.get(s + 2).punct('(')) {
                int depth = 0;
                boolean expectName = true;
                for (int j = s + 2; j < seg.size(); j++) {
                    final Tok tok = seg.get(j);
                    if (tok.punct('(')) {
                        depth++;
                    } else if (tok.punct(')')) {
                        depth--;
                    } else if (tok.punct(',') && depth == 1) {
                        expectName = true;
                    } else if (depth == 1 && expectName && (tok.kind() == 'w' || tok.kind() == 'q')) {
                        pk.add(tok.text().toLowerCase(Locale.ROOT));
                        expectName = false;
                    }
                }
            }
            return;
        }
        if (columns.size() >= maxColumns) {
            return;
        }
        final String name = first.text();
        final var type = new StringBuilder();
        int j = s + 1;
        for (; j < seg.size(); j++) {
            final Tok tok = seg.get(j);
            if (tok.kind() == 'w' && CONSTRAINT_WORDS.contains(tok.text().toUpperCase(Locale.ROOT))) {
                break;
            }
            if (type.length() < 64) {
                if (tok.kind() == 'w' && !type.isEmpty() && Character.isLetterOrDigit(type.charAt(type.length() - 1))) {
                    type.append(' ');
                }
                type.append(tok.text());
            }
        }
        boolean primary = false;
        boolean notNull = false;
        boolean auto = false;
        int depth = 0;
        for (; j < seg.size(); j++) {
            final Tok tok = seg.get(j);
            if (tok.punct('(')) {
                depth++;
            } else if (tok.punct(')')) {
                depth--;
            } else if (depth == 0 && tok.kind() == 'w') {
                if (tok.word("PRIMARY") && j + 1 < seg.size() && seg.get(j + 1).word("KEY")) {
                    primary = true;
                } else if (tok.word("NOT") && j + 1 < seg.size() && seg.get(j + 1).word("NULL")) {
                    notNull = true;
                } else if (tok.word("AUTOINCREMENT")) {
                    auto = true;
                }
            }
        }
        columns.add(new Column(name, type.toString(), primary, notNull, auto));
    }

    /**
     * Reads every row of a rowid table up to a row cap.
     *
     * @return the rows as maps keyed by lower-case column name; a rowid alias column takes the rowid
     */
    List<Map<String, Object>> rows(final SchemaObject object, final int maxRows, final int maxText, final Budget budget,
            final boolean[] complete) throws IOException {
        final var result = new ArrayList<Map<String, Object>>();
        if (object == null || object.rootPage() < 1) {
            return result;
        }
        final TableDef def = parseCreate(object.sql());
        if (def.withoutRowid() || def.virtual() || def.columns().isEmpty()) {
            return result;
        }
        try {
            walkRows(object.rootPage(), budget, maxText, row -> {
                if (result.size() >= maxRows) {
                    complete[0] = false;
                    return false;
                }
                final var map = new LinkedHashMap<String, Object>();
                for (int i = 0; i < def.columns().size(); i++) {
                    Object value = i < row.values().length ? row.values()[i] : null;
                    if (i == def.rowidAlias() && value == null) {
                        value = row.rowid();
                    }
                    map.put(def.columns().get(i).name().toLowerCase(Locale.ROOT), value);
                }
                result.add(map);
                return true;
            });
        } catch (final Partial e) {
            complete[0] = false;
        }
        return result;
    }
}
