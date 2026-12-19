// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import ecmwf.common.technical.Cnf;

/** Lists a ZIP/JAR archive from its central directory; local headers and entry data are never read. */
final class ZipInspectionScanner implements InspectionScanner {
    private static final long MAX_SHOWN = Math.max(1, Cnf.at("Inspection", "zipMaxEntries", 10000L));
    private static final long MAX_COUNTED = Math.max(1, Cnf.at("Inspection", "zipMaxCounted", 1_000_000L));
    private static final long MAX_DIRECTORY_BYTES = Math.max(1024,
            Cnf.at("Inspection", "zipMaxDirectoryBytes", 64L * 1024 * 1024));
    private static final long SUSPICIOUS_RATIO = Math.max(2, Cnf.at("Inspection", "zipSuspiciousRatio", 1000L));
    private static final long SUSPICIOUS_MIN_SIZE = Math.max(0, Cnf.at("Inspection", "zipSuspiciousMinSize", 1048576L));

    private static long add(final long a, final long b) {
        final long r = a + b;
        return r < 0 ? Long.MAX_VALUE : r;
    }

    static double ratio(final long size, final long compressed) {
        return compressed <= 0 ? 0 : Math.round((double) size / compressed * 100) / 100d;
    }

    @Override
    public void scan(final InputStream input, final Consumer consumer) throws IOException {
        if (!(input instanceof InspectionSeekable seekable)) {
            throw new UnsupportedFormat("ZIP inspection requires random access to the file");
        }
        final var shown = new ArrayList<Map<String, Object>>();
        final var methods = new TreeMap<String, Long>();
        final var kinds = new LinkedHashMap<String, Boolean>();
        final long[] sums = new long[8]; // size, compressed, files, dirs, encrypted, unsafe, ratio, symlinks
        final var info = ZipDirectory.read(input, seekable, MAX_COUNTED, MAX_DIRECTORY_BYTES, e -> {
            sums[0] = add(sums[0], e.size());
            sums[1] = add(sums[1], e.compressed());
            if (e.directory()) {
                sums[3]++;
            } else {
                sums[2]++;
            }
            if (e.symlink()) {
                sums[7]++;
            }
            if (e.encrypted()) {
                sums[4]++;
            }
            if (e.unsafePath()) {
                sums[5]++;
            }
            final boolean ratioHigh = e.size() >= SUSPICIOUS_MIN_SIZE && e.compressed() > 0
                    && e.size() / e.compressed() >= SUSPICIOUS_RATIO;
            if (ratioHigh) {
                sums[6]++;
            }
            if (!e.directory()) {
                methods.merge(ZipDirectory.methodName(e.method()), 1L, Long::sum);
            }
            final String name = e.name();
            if (name.equals("META-INF/MANIFEST.MF")) {
                kinds.put("jar", true);
            } else if (name.equals("AndroidManifest.xml")) {
                kinds.put("apk", true);
            } else if (name.endsWith(".dist-info/WHEEL") && name.indexOf('/') == name.lastIndexOf('/')) {
                kinds.put("wheel", true);
            }
            if (shown.size() < MAX_SHOWN) {
                final Map<String, Object> m = new LinkedHashMap<>();
                m.put("name", name);
                if (e.nameTruncated()) {
                    m.put("nameTruncated", true);
                }
                m.put("type", e.directory() ? "directory" : e.symlink() ? "symlink" : "file");
                m.put("size", e.size());
                m.put("compressedSize", e.compressed());
                if (e.compressed() > 0) {
                    m.put("ratio", ratio(e.size(), e.compressed()));
                }
                m.put("crc32", String.format("%08x", e.crc()));
                m.put("method", ZipDirectory.methodName(e.method()));
                final String modified = ZipDirectory.dosTime(e.date(), e.time());
                if (modified != null) {
                    m.put("modified", modified);
                }
                m.put("encrypted", e.encrypted());
                if (e.unsafePath()) {
                    m.put("suspiciousPath", true);
                }
                if (ratioHigh) {
                    m.put("suspiciousRatio", true);
                }
                shown.add(Map.of("index", shown.size() + 1, "metadata", m));
            }
        });
        final Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("format", info.zip64() ? "ZIP64" : "ZIP");
        if (!kinds.isEmpty()) {
            metadata.put("kind", kinds.keySet().iterator().next());
        }
        metadata.put("entryCount", info.entries());
        if (info.declaredEntries() != info.entries() && !info.partial()) {
            metadata.put("declaredEntryCount", info.declaredEntries());
        }
        metadata.put("listedEntries", shown.size());
        metadata.put("files", sums[2]);
        metadata.put("directories", sums[3]);
        metadata.put("uncompressedSize", sums[0]);
        metadata.put("compressedSize", sums[1]);
        if (sums[1] > 0) {
            metadata.put("ratio", ratio(sums[0], sums[1]));
        }
        metadata.put("archiveSize", info.length());
        metadata.put("zip64", info.zip64());
        metadata.put("methods", new LinkedHashMap<>(methods));
        metadata.put("encryptedEntries", sums[4]);
        metadata.put("symlinks", sums[7]);
        metadata.put("suspiciousPaths", sums[5]);
        metadata.put("suspiciousRatios", sums[6]);
        if (!info.comment().isEmpty()) {
            metadata.put("comment", info.comment());
        }
        metadata.put("directoryBytes", info.directoryBytes());
        if (info.shift() != 0) {
            metadata.put("prependedBytes", info.shift());
        }
        metadata.put("scope", "central directory only; entry data are not read");
        final Map<String, Object> record = new LinkedHashMap<>();
        record.put("metadata", metadata);
        record.put("fields", shown);
        final List<Observation> observations = new ArrayList<>();
        for (final var method : methods.keySet()) {
            final boolean known = method.equals("stored") || method.equals("deflated");
            observations.add(new Observation(Map.of("format", "ZIP", "kind", "entry", "method", method),
                    known ? "supported" : "unknown"));
        }
        if (observations.isEmpty()) {
            observations.add(new Observation(Map.of("format", "ZIP", "kind", "archive"), "supported"));
        }
        final boolean listedAll = shown.size() >= info.entries();
        consumer.accept(record, observations);
        if (info.partial()) {
            throw new Partial(info.reason());
        }
        if (!listedAll) {
            throw new Partial("Only the first " + MAX_SHOWN + " ZIP entries are listed");
        }
    }
}
