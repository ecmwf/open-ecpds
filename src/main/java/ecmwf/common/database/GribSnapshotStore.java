/*
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at http://www.apache.org/licenses/LICENSE-2.0
 */
package ecmwf.common.database;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;

/** Database metadata for immutable mover-local GRIB and index generations. */
public final class GribSnapshotStore {
    private final Runner runner;
    private long discoveryAfter;
    private Map<String, Object> cleanupAfter = cleanupStart();

    private static Map<String, Object> cleanupStart() {
        return Map.of("destination", "", "transfer", Long.MIN_VALUE, "file", Long.MIN_VALUE, "instance",
                Integer.MIN_VALUE);
    }

    private static boolean enabled(final DataBase.ScriptTransaction tx) throws java.sql.SQLException {
        try (var statement = tx.prepare("gribSnapshotEnabled", Map.of()); var rows = statement.executeQuery()) {
            return rows.next();
        }
    }

    interface Runner {
        <T> T execute(DataBase.ScriptWork<T> work) throws IOException;
    }

    public record Owner(String destination, long transfer, long file, int instance, long expiry)
            implements java.io.Serializable {
    }

    public record Artifact(String id, long sourceSize, long indexSize, String sha256, String definitionsSha256)
            implements java.io.Serializable {
    }

    public record Generation(String id, Owner owner, long sourceSize, long indexSize, String target, long timeBase,
            String path, String mover, String artifact, String sha256, String definitionsSha256)
            implements java.io.Serializable {
    }

    public record Job(Owner owner, long revision) {
    }

    public GribSnapshotStore(final ECpdsBase database) {
        this.runner = new Runner() {
            @Override
            public <T> T execute(final DataBase.ScriptWork<T> work) throws IOException {
                try {
                    return database.scriptTransaction("ECpdsBase", work);
                } catch (final RuntimeException failure) {
                    throw new IOException("GRIB snapshot database operation failed", failure);
                }
            }
        };
    }

    GribSnapshotStore(final Runner runner) {
        this.runner = runner;
    }

    private <T> T execute(final DataBase.ScriptWork<T> work) throws IOException {
        return runner.execute(work);
    }

    public String begin(final Owner owner, final String target, final long timeBase, final String path,
            final String sha256, final String mover) throws IOException {
        if (sha256 == null || !sha256.matches("[0-9a-f]{64}") || mover == null || mover.isBlank()) {
            throw new IOException("Cannot snapshot an unverified source");
        }
        final var id = UUID.randomUUID().toString().replace("-", "");
        execute(tx -> {
            try (var statement = tx.prepare("gribSnapshotBegin",
                    Map.ofEntries(Map.entry("id", id), Map.entry("destination", owner.destination()),
                            Map.entry("transfer", owner.transfer()), Map.entry("file", owner.file()),
                            Map.entry("instance", owner.instance()), Map.entry("sha256", sha256),
                            Map.entry("target", target), Map.entry("timeBase", timeBase), Map.entry("path", path),
                            Map.entry("expiry", owner.expiry()), Map.entry("mover", mover)))) {
                if (statement.executeUpdate() != 1) {
                    throw new java.sql.SQLException("GRIB source no longer eligible for snapshot");
                }
            }
            return null;
        });
        return id;
    }

    public Generation publish(final String id, final Artifact artifact, final long expectedSize,
            final String expectedSha256) throws IOException {
        if (artifact == null || artifact.id() == null || !artifact.id().matches("[0-9a-f]{32}")
                || artifact.sourceSize() != expectedSize || expectedSize < 0 || artifact.indexSize() < 0
                || expectedSha256 == null || !expectedSha256.matches("[0-9a-f]{64}")
                || !expectedSha256.equals(artifact.sha256()) || artifact.definitionsSha256() == null
                || !artifact.definitionsSha256().matches("[0-9a-f]{64}")) {
            throw new IOException("Invalid GRIB snapshot artifact");
        }
        execute(tx -> {
            try (var statement = tx.prepare("gribSnapshotPublish",
                    Map.of("id", id, "sourceSize", artifact.sourceSize(), "indexSize", artifact.indexSize(), "artifact",
                            artifact.id(), "definitionsSha256", artifact.definitionsSha256()))) {
                if (statement.executeUpdate() != 1) {
                    throw new java.sql.SQLException("GRIB source changed before snapshot publication");
                }
            }
            try (var statement = tx.prepare("gribSnapshotSetHead", Map.of("id", id))) {
                if (statement.executeUpdate() < 1) {
                    throw new java.sql.SQLException("GRIB snapshot head could not be published");
                }
            }
            return null;
        });
        return get(id, System.currentTimeMillis());
    }

    public void deleteUnpublished(final String id) throws IOException {
        execute(tx -> {
            try (var statement = tx.prepare("gribSnapshotDeleteStaged", Map.of("id", id))) {
                statement.executeUpdate();
            }
            return null;
        });
    }

    public void deleteExpired(final long now) throws IOException {
        cleanupAfter = execute(tx -> {
            try (var statement = tx.prepare("gribSnapshotDeleteExpired", Map.of("now", now))) {
                statement.executeUpdate();
            }
            Map<String, Object> last = null;
            final var obsolete = new java.util.ArrayList<Map<String, Object>>();
            final var parameters = new java.util.HashMap<>(cleanupAfter);
            parameters.put("now", now);
            try (var statement = tx.prepare("gribSnapshotJobPage", parameters); var rows = statement.executeQuery()) {
                while (rows.next()) {
                    last = Map.of("destination", rows.getString(1), "transfer", rows.getLong(2), "file",
                            rows.getLong(3), "instance", rows.getInt(4));
                    if (rows.getBoolean(5)) {
                        final var expired = new java.util.HashMap<>(last);
                        expired.put("now", now);
                        obsolete.add(expired);
                    }
                }
            }
            for (final var expired : obsolete) {
                try (var statement = tx.prepare("gribSnapshotDeleteJobs", expired)) {
                    statement.executeUpdate();
                }
            }
            return last == null ? cleanupStart() : last;
        });
    }

    public void discoverJobs(final long now) throws IOException {
        discoveryAfter = execute(tx -> {
            if (!enabled(tx)) {
                return 0L;
            }
            long through = 0;
            try (var statement = tx.prepare("gribSnapshotTransferPage", Map.of("after", discoveryAfter));
                    var rows = statement.executeQuery()) {
                while (rows.next()) {
                    through = rows.getLong(1);
                }
            }
            if (through == 0) {
                return 0L;
            }
            try (var statement = tx.prepare("gribSnapshotDiscoverJobs",
                    Map.of("now", now, "after", discoveryAfter, "through", through))) {
                statement.executeUpdate();
            }
            return through;
        });
    }

    public void enqueue(final Owner owner) throws IOException {
        execute(tx -> {
            try (var statement = tx.prepare("gribSnapshotEnqueueJob", Map.of("destination", owner.destination(),
                    "transfer", owner.transfer(), "file", owner.file(), "instance", owner.instance()))) {
                statement.executeUpdate();
            }
            return null;
        });
    }

    public static void enqueue(final ECpdsBase database, final DataTransfer transfer) throws IOException {
        final var destination = transfer.getDestination();
        if (destination == null || !destination.getGribIndex()) {
            return;
        }
        final var file = transfer.getDataFile();
        if (file != null) {
            new GribSnapshotStore(database).enqueue(new Owner(transfer.getDestinationName(), transfer.getId(),
                    file.getId(), file.getFileInstance() == null ? -1 : file.getFileInstance(), 0));
        }
    }

    public Job claim(final long now) throws IOException {
        return execute(tx -> {
            if (!enabled(tx)) {
                return null;
            }
            final Job job;
            try (var statement = tx.prepare("gribSnapshotNextJob", Map.of("now", now));
                    var result = statement.executeQuery()) {
                if (!result.next()) {
                    return null;
                }
                job = new Job(new Owner(result.getString(1), result.getLong(2), result.getLong(3), result.getInt(4),
                        result.getLong(5)), result.getLong(6));
            }
            final var owner = job.owner();
            try (var statement = tx.prepare("gribSnapshotClaimJob",
                    Map.of("destination", owner.destination(), "transfer", owner.transfer(), "file", owner.file(),
                            "instance", owner.instance(), "revision", job.revision(), "now", now, "next",
                            now + 300_000))) {
                return statement.executeUpdate() == 1 ? job : null;
            }
        });
    }

    public void finish(final Job job, final long next) throws IOException {
        final var owner = job.owner();
        execute(tx -> {
            try (var statement = tx.prepare("gribSnapshotFinishJob",
                    Map.of("destination", owner.destination(), "transfer", owner.transfer(), "file", owner.file(),
                            "instance", owner.instance(), "revision", job.revision(), "next", next))) {
                statement.executeUpdate();
            }
            return null;
        });
    }

    public Generation get(final String id, final long now) throws IOException {
        return execute(tx -> {
            try (var statement = tx.prepare("gribSnapshotGet", Map.of("id", id, "now", now));
                    var result = statement.executeQuery()) {
                if (!result.next()) {
                    return null;
                }

                final var mover = result.getString(11);
                final var artifact = result.getString(12);
                final var sha256 = result.getString(13);
                final var definitionsSha256 = result.getString(14);
                if (mover == null || mover.isBlank() || artifact == null || !artifact.matches("[0-9a-f]{32}")
                        || sha256 == null || !sha256.matches("[0-9a-f]{64}") || definitionsSha256 == null
                        || !definitionsSha256.matches("[0-9a-f]{64}")) {
                    return null;
                }
                final var owner = new Owner(result.getString(1), result.getLong(2), result.getLong(3), result.getInt(4),
                        result.getLong(5));
                return new Generation(id, owner, result.getLong(6), result.getLong(7), result.getString(8),
                        result.getLong(9), result.getString(10), mover, artifact, sha256, definitionsSha256);
            }
        });
    }

    public String latest(final Owner owner, final long now) throws IOException {
        return execute(tx -> {
            try (var statement = tx
                    .prepare("gribSnapshotLatest",
                            Map.of("destination", owner.destination(), "transfer", owner.transfer(), "file",
                                    owner.file(), "instance", owner.instance(), "now", now));
                    var result = statement.executeQuery()) {
                return result.next() ? result.getString(1) : null;
            }
        });
    }

    public java.util.List<Generation> latestBatch(final java.util.List<Long> transfers, final long now)
            throws IOException {
        if (transfers == null || transfers.isEmpty() || transfers.size() > 256) {
            throw new IOException("Invalid GRIB snapshot batch");
        }
        return execute(tx -> {
            final var generations = new java.util.ArrayList<Generation>();
            try (var statement = tx.prepare("gribSnapshotLatestBatch", Map.of("transfers", transfers, "now", now));
                    var result = statement.executeQuery()) {
                while (result.next()) {
                    final var id = result.getString(1);
                    final var mover = result.getString(12);
                    final var artifact = result.getString(13);
                    final var sha256 = result.getString(14);
                    final var definitions = result.getString(15);
                    if (id == null || !id.matches("[0-9a-f]{32}") || mover == null || mover.isBlank()
                            || artifact == null || !artifact.matches("[0-9a-f]{32}") || sha256 == null
                            || !sha256.matches("[0-9a-f]{64}") || definitions == null
                            || !definitions.matches("[0-9a-f]{64}")) {
                        continue;
                    }
                    final var owner = new Owner(result.getString(2), result.getLong(3), result.getLong(4),
                            result.getInt(5), result.getLong(6));
                    generations.add(new Generation(id, owner, result.getLong(7), result.getLong(8), result.getString(9),
                            result.getLong(10), result.getString(11), mover, artifact, sha256, definitions));
                }
            }
            return generations;
        });
    }

}
