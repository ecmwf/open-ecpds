// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import ecmwf.common.technical.Cnf;

/** Lists a plain TAR archive from its headers; the entry data are skipped, never read. */
final class TarInspectionScanner implements InspectionScanner {
    private static final long MAX_ENTRIES = Math.max(1, Cnf.at("Inspection", "tarMaxEntries", 100000L));
    private static final long MAX_SHOWN = Math.max(1, Cnf.at("Inspection", "tarMaxListed", 10000L));
    private static final long MAX_FETCHED = Math.max(4096,
            Cnf.at("Inspection", "tarMaxFetchedBytes", 128L * 1024 * 1024));
    private static final int MAX_META = (int) Math.max(512,
            Math.min(1 << 20, Cnf.at("Inspection", "tarMaxMetaBytes", 65536L)));
    private static final int MAX_TEXT = 512;

    private InputStream in;
    private InspectionSeekable seekable;
    private long position;
    private long length = -1;

    private static void interrupted() throws IOException {
        if (Thread.currentThread().isInterrupted()) {
            throw new IOException("Inspection interrupted");
        }
    }

    /** Returns 1 if a block was read, 0 at a clean end of input, -1 if the input ends inside the block. */
    private int readBlock(final byte[] block) throws IOException {
        int done = 0;
        while (done < block.length) {
            final int r = in.read(block, done, block.length - done);
            if (r < 0) {
                position += done;
                return done == 0 ? 0 : -1;
            }
            done += r;
        }
        position += block.length;
        return 1;
    }

    /** Skips n bytes; returns false if the input ends first. */
    private boolean skip(final long n) throws IOException {
        if (n <= 0) {
            return true;
        }
        if (length >= 0) {
            if (n > length - position) {
                position = length;
                return false;
            }
            seekable.seek(position + n);
            position += n;
            return true;
        }
        long left = n;
        while (left > 0) {
            interrupted();
            final long s = in.skip(left);
            if (s > 0) {
                left -= s;
                position += s;
            } else if (in.read() < 0) {
                return false;
            } else {
                left--;
                position++;
            }
        }
        return true;
    }

    private long consumed() {
        return seekable != null ? seekable.fetched() : position;
    }

    private static boolean zero(final byte[] b) {
        for (final byte x : b) {
            if (x != 0) {
                return false;
            }
        }
        return true;
    }

    private static String text(final byte[] b, final int off, final int len) {
        int n = 0;
        while (n < len && b[off + n] != 0) {
            n++;
        }
        return new String(b, off, n, StandardCharsets.UTF_8);
    }

    /** Parses an octal or base-256 number; returns -1 if not valid. */
    private static long number(final byte[] b, final int off, final int len) {
        if ((b[off] & 0x80) != 0) {
            if ((b[off] & 0x40) != 0) {
                return -1;
            }
            long v = b[off] & 0x3f;
            for (int i = 1; i < len; i++) {
                if (v > (Long.MAX_VALUE >> 8)) {
                    return -1;
                }
                v = v << 8 | b[off + i] & 0xff;
            }
            return v;
        }
        long v = 0;
        int i = off;
        final int end = off + len;
        while (i < end && (b[i] == ' ' || b[i] == 0)) {
            i++;
        }
        boolean digits = false;
        while (i < end && b[i] >= '0' && b[i] <= '7') {
            if (v > (Long.MAX_VALUE >> 3)) {
                return -1;
            }
            v = v << 3 | b[i] - '0';
            i++;
            digits = true;
        }
        while (i < end && (b[i] == ' ' || b[i] == 0)) {
            i++;
        }
        return digits && i == end ? v : digits ? v : i == end ? 0 : -1;
    }

    private static boolean checksum(final byte[] h) {
        final long stored = number(h, 148, 8);
        if (stored < 0) {
            return false;
        }
        long unsigned = 0;
        long signed = 0;
        for (int i = 0; i < 512; i++) {
            final byte b = i >= 148 && i < 156 ? (byte) ' ' : h[i];
            unsigned += b & 0xff;
            signed += b;
        }
        return stored == unsigned || stored == signed;
    }

    private static String typeName(final int t) {
        return switch (t) {
        case 0, '0', '7', 'S' -> "file";
        case '1' -> "hardlink";
        case '2' -> "symlink";
        case '3' -> "character";
        case '4' -> "block";
        case '5', 'D' -> "directory";
        case '6' -> "fifo";
        default -> "other";
        };
    }

    private static String trunc(final String s) {
        final var c = ZipDirectory.clean(s);
        return c.length() > MAX_TEXT ? c.substring(0, MAX_TEXT) : c;
    }

    /** Reads a metadata payload (at most MAX_META bytes kept) and skips its padding. */
    private byte[] payload(final long size) throws IOException {
        final int keep = (int) Math.min(size, MAX_META);
        final byte[] data = new byte[keep];
        int done = 0;
        while (done < keep) {
            final int r = in.read(data, done, keep - done);
            if (r < 0) {
                return null;
            }
            done += r;
        }
        position += keep;
        final long padded = Math.addExact(size, (512 - size % 512) % 512);
        return skip(padded - keep) ? data : null;
    }

    private static Map<String, String> pax(final byte[] data) {
        final Map<String, String> r = new LinkedHashMap<>();
        int p = 0;
        int records = 0;
        while (p < data.length && records++ < 256) {
            int q = p;
            long len = 0;
            while (q < data.length && data[q] >= '0' && data[q] <= '9' && q - p < 9) {
                len = len * 10 + data[q] - '0';
                q++;
            }
            if (q == p || q >= data.length || data[q] != ' ' || len < q - p + 4 || p + len > data.length) {
                break;
            }
            final int end = (int) (p + len) - 1; // newline
            final int eq = indexOf(data, (byte) '=', q + 1, end);
            if (eq > 0) {
                r.put(new String(data, q + 1, eq - q - 1, StandardCharsets.UTF_8),
                        new String(data, eq + 1, end - eq - 1, StandardCharsets.UTF_8));
            }
            p = (int) (p + len);
        }
        return r;
    }

    private static int indexOf(final byte[] b, final byte v, final int from, final int to) {
        for (int i = from; i < to; i++) {
            if (b[i] == v) {
                return i;
            }
        }
        return -1;
    }

    @Override
    public InspectionScanner instance() {
        return new TarInspectionScanner();
    }

    @Override
    public void scan(final InputStream input, final Consumer consumer) throws IOException {
        in = input;
        if (input instanceof InspectionSeekable s) {
            seekable = s;
            length = s.length();
        }
        final var shown = new ArrayList<Map<String, Object>>();
        final var types = new TreeMap<String, Long>();
        final byte[] header = new byte[512];
        long entries = 0;
        long files = 0;
        long dataBytes = 0;
        String problem = null;
        boolean invalid = false;
        boolean partial = false;
        String format = "tar";
        String longName = null;
        String longLink = null;
        Map<String, String> paxLocal = null;
        boolean first = true;
        boolean ended = false;
        while (true) {
            interrupted();
            if (entries >= MAX_ENTRIES) {
                partial = true;
                problem = "TAR entry count exceeds the inspection limit";
                break;
            }
            if (consumed() > MAX_FETCHED) {
                partial = true;
                problem = "TAR inspection read limit reached";
                break;
            }
            final int got = readBlock(header);
            if (got <= 0) {
                if (first) {
                    throw new UnsupportedFormat("Unrecognized TAR format");
                }
                if (got == 0) {
                    ended = true;
                } else {
                    invalid = true;
                    problem = "Truncated TAR archive";
                }
                break;
            }
            if (zero(header)) {
                if (first) {
                    throw new UnsupportedFormat("Unrecognized TAR format");
                }
                ended = true;
                break;
            }
            if (!checksum(header)) {
                if (first) {
                    throw new UnsupportedFormat("Unrecognized TAR format");
                }
                invalid = true;
                problem = "Invalid TAR header checksum";
                break;
            }
            final boolean ustar = header[257] == 'u' && header[258] == 's' && header[259] == 't' && header[260] == 'a'
                    && header[261] == 'r';
            final boolean gnu = ustar && header[262] == ' ';
            if (first) {
                first = false;
                format = gnu ? "GNU tar" : ustar ? "POSIX ustar" : "tar";
            }
            long size = number(header, 124, 12);
            if (size < 0) {
                invalid = true;
                problem = "Invalid TAR entry size";
                break;
            }
            final int type = header[156] & 0xff;
            if (type == 'L' || type == 'K' || type == 'x' || type == 'g') {
                final byte[] data = payload(size);
                if (data == null) {
                    invalid = true;
                    problem = "Truncated TAR archive";
                    break;
                }
                if (type == 'L') {
                    longName = text(data, 0, data.length);
                } else if (type == 'K') {
                    longLink = text(data, 0, data.length);
                } else if (type == 'x') {
                    paxLocal = pax(data);
                }
                continue;
            }
            String name = text(header, 0, 100);
            if (ustar && !gnu && header[345] != 0) {
                name = text(header, 345, 155) + "/" + name;
            }
            String link = text(header, 157, 100);
            long mtime = number(header, 136, 12);
            long uid = number(header, 108, 8);
            long gid = number(header, 116, 8);
            if (longName != null) {
                name = longName;
            }
            if (longLink != null) {
                link = longLink;
            }
            if (paxLocal != null) {
                if (paxLocal.containsKey("path")) {
                    name = paxLocal.get("path");
                }
                if (paxLocal.containsKey("linkpath")) {
                    link = paxLocal.get("linkpath");
                }
                size = parseLong(paxLocal.get("size"), size);
                mtime = parseSeconds(paxLocal.get("mtime"), mtime);
                uid = parseLong(paxLocal.get("uid"), uid);
                gid = parseLong(paxLocal.get("gid"), gid);
            }
            longName = null;
            longLink = null;
            paxLocal = null;
            final String kind = typeName(type);
            final boolean hasData = switch (kind) {
            case "file", "other" -> true;
            default -> false;
            };
            entries++;
            types.merge(kind, 1L, Long::sum);
            if (hasData) {
                files++;
                dataBytes = dataBytes + size < 0 ? Long.MAX_VALUE : dataBytes + size;
            }
            if (shown.size() < MAX_SHOWN) {
                final Map<String, Object> m = new LinkedHashMap<>();
                m.put("path", trunc(name));
                m.put("type", kind);
                m.put("size", hasData ? size : 0L);
                if (mtime >= 0) {
                    m.put("modified", java.time.Instant.ofEpochSecond(Math.min(mtime, 253402300799L)).toString());
                }
                final long mode = number(header, 100, 8);
                if (mode >= 0) {
                    m.put("mode", String.format("%04o", mode & 07777));
                }
                if (uid >= 0) {
                    m.put("uid", uid);
                }
                if (gid >= 0) {
                    m.put("gid", gid);
                }
                if (ustar) {
                    final String user = text(header, 265, 32);
                    final String group = text(header, 297, 32);
                    if (!user.isEmpty()) {
                        m.put("user", trunc(user));
                    }
                    if (!group.isEmpty()) {
                        m.put("group", trunc(group));
                    }
                }
                if (!link.isEmpty() && (kind.equals("symlink") || kind.equals("hardlink"))) {
                    m.put("linkTarget", trunc(link));
                }
                if (ZipDirectory.unsafe(name)) {
                    m.put("suspiciousPath", true);
                }
                shown.add(Map.of("index", shown.size() + 1, "metadata", m));
            }
            if (hasData) {
                final long padded;
                try {
                    padded = Math.addExact(size, (512 - size % 512) % 512);
                } catch (final ArithmeticException _) {
                    invalid = true;
                    problem = "Invalid TAR entry size";
                    break;
                }
                if (!skip(padded)) {
                    invalid = true;
                    problem = "Truncated TAR archive";
                    break;
                }
            }
        }
        if (entries == 0 && (invalid || partial)) {
            throw invalid ? new InvalidFormat(problem) : new Partial(problem);
        }
        final Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("format", format);
        metadata.put("entryCount", entries);
        metadata.put("listedEntries", shown.size());
        metadata.put("files", files);
        metadata.put("dataBytes", dataBytes);
        if (length >= 0) {
            metadata.put("archiveSize", length);
        }
        metadata.put("types", new LinkedHashMap<>(types));
        metadata.put("scope", "headers only; entry data are not read");
        final Map<String, Object> record = new LinkedHashMap<>();
        record.put("metadata", metadata);
        record.put("fields", shown);
        final List<Observation> observations = new ArrayList<>();
        for (final var t : types.keySet()) {
            observations.add(new Observation(Map.of("format", "TAR", "kind", "entry", "type", t),
                    t.equals("other") ? "unknown" : "supported"));
        }
        if (observations.isEmpty()) {
            observations.add(new Observation(Map.of("format", "TAR", "kind", "archive"), "supported"));
        }
        consumer.accept(record, observations);
        if (invalid) {
            throw new InvalidFormat(problem);
        }
        if (partial) {
            throw new Partial(problem);
        }
        if (shown.size() < entries) {
            throw new Partial("Only the first " + MAX_SHOWN + " TAR entries are listed");
        }
    }

    private static long parseLong(final String v, final long fallback) {
        if (v == null || v.length() > 18) {
            return fallback;
        }
        try {
            final long r = Long.parseLong(v);
            return r < 0 ? fallback : r;
        } catch (final NumberFormatException _) {
            return fallback;
        }
    }

    private static long parseSeconds(final String v, final long fallback) {
        if (v == null) {
            return fallback;
        }
        final int dot = v.indexOf('.');
        return parseLong(dot < 0 ? v : v.substring(0, dot), fallback);
    }
}
