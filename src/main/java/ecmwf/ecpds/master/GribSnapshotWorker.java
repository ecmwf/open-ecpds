/*
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at http://www.apache.org/licenses/LICENSE-2.0
 */
package ecmwf.ecpds.master;

import java.io.IOException;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import ecmwf.common.checksum.Checksum;
import ecmwf.common.database.DataFile;
import ecmwf.common.database.DataTransfer;
import ecmwf.common.database.GribSnapshotStore;
import ecmwf.ecpds.master.transfer.DestinationOption;

/** Persistent, retryable background generation of immutable GRIB snapshots. */
final class GribSnapshotWorker implements Runnable {
    private static final Logger LOG = LogManager.getLogger(GribSnapshotWorker.class);
    private final MasterServer master;
    private final GribSnapshotStore store;
    private final SourceProvider sources;

    @FunctionalInterface
    interface SourceProvider {
        SnapshotSource open(GribSnapshotStore.Owner owner) throws Exception;
    }

    @FunctionalInterface
    interface Prepare {
        GribSnapshotStore.Artifact prepare(long expiry) throws Exception;
    }

    record SnapshotSource(String target, long timeBase, String path, long size, String sha256, String mover,
            Prepare prepare) {
    }

    GribSnapshotWorker(final MasterServer master) {
        this.master = master;
        store = new GribSnapshotStore(master.getECpdsBase());
        sources = this::openSource;
    }

    GribSnapshotWorker(final GribSnapshotStore store, final SourceProvider sources) {
        this.master = null;
        this.store = store;
        this.sources = sources;
    }

    @Override
    public void run() {
        long maintenanceAt = System.nanoTime();
        while (!Thread.currentThread().isInterrupted()) {
            try {
                final long now = System.currentTimeMillis();
                final long tick = System.nanoTime();
                if (tick - maintenanceAt >= 0) {
                    maintenanceAt = tick + java.util.concurrent.TimeUnit.SECONDS.toNanos(30);
                    try {
                        store.deleteExpired(now);
                    } catch (final Exception failure) {
                        LOG.warn("GRIB snapshot cleanup failed", failure);
                    }
                    store.discoverJobs(now);
                }
                final var job = store.claim(now);
                if (job == null) {
                    Thread.sleep(30_000);
                    continue;
                }
                try {
                    capture(job.owner());
                    store.finish(job, Long.MAX_VALUE);
                } catch (final Exception failure) {
                    LOG.warn("GRIB snapshot generation failed for transfer {}", job.owner().transfer(), failure);
                    store.finish(job, System.currentTimeMillis() + 900_000);
                }
            } catch (final InterruptedException stop) {
                Thread.currentThread().interrupt();
            } catch (final Exception failure) {
                LOG.warn("GRIB snapshot worker failed", failure);
                try {
                    Thread.sleep(30_000);
                } catch (final InterruptedException stop) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }

    private void capture(final GribSnapshotStore.Owner owner) throws Exception {
        final var source = sources.open(owner);
        final var id = store.begin(owner, source.target(), source.timeBase(), source.path(), source.sha256(),
                source.mover());
        boolean committed = false;
        try {
            final var artifact = source.prepare().prepare(owner.expiry());
            store.publish(id, artifact, source.size(), source.sha256());
            committed = true;
        } finally {
            if (!committed) {
                try {
                    store.deleteUnpublished(id);
                } catch (final IOException failure) {
                    LOG.warn("Could not clean up staged GRIB snapshot {}", id, failure);
                }
            }
        }
    }

    private SnapshotSource openSource(final GribSnapshotStore.Owner owner) throws Exception {
        final var original = master.getECpdsBase().getDataTransfer(owner.transfer());
        if (original == null || original.getDataFile() == null) {
            throw new java.io.IOException("Source transfer is no longer available");
        }
        final var transfer = (DataTransfer) original.clone();
        final var file = (DataFile) original.getDataFile().clone();
        if (file.getId() != owner.file()
                || (file.getFileInstance() == null ? -1 : file.getFileInstance()) != owner.instance()) {
            throw new java.io.IOException("Source file association changed");
        }
        transfer.setDataFile(file);
        final var destination = transfer.getDestination();
        final var timeBase = transfer.getTimeBase().getTime();
        final var target = transfer.getTarget();
        final var path = destination.getGroupByDate()
                ? DestinationOption.formatDate(destination, timeBase) + "/" + target : target;
        final var sha256 = Checksum.acquiredSha256(file.getChecksum());
        if (sha256 == null) {
            throw new IOException("Source has no valid acquired SHA256");
        }
        final var moverName = file.getGetHost();
        final var mover = moverName == null ? null : master.getDataMoverInterface(moverName);
        if (mover == null) {
            throw new IOException("Source storage mover is unavailable");
        }
        return new SnapshotSource(target, timeBase, path, file.getSize(), sha256, moverName,
                expiry -> mover.prepareGribSnapshot(file, sha256, expiry));
    }
}
