/*
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * ECMWF does not waive its privileges and immunities.
 */
package ecmwf.ecpds.master;

import static ecmwf.common.ectrans.ECtransGroups.Module.DESTINATION_INCOMING;
import static ecmwf.common.ectrans.ECtransOptions.DESTINATION_INCOMING_MAX_UPLOAD_BYTES;
import static ecmwf.common.ectrans.ECtransOptions.DESTINATION_INCOMING_UPLOAD_PERIOD;

import java.time.Duration;
import java.util.StringTokenizer;

import ecmwf.common.database.Destination;
import ecmwf.common.technical.ByteSize;
import ecmwf.common.text.Format;
import ecmwf.ecpds.master.transfer.DestinationOption;

/** Shared legacy/direct normalization and quota admission before allocating a repository ticket. */
final class UploadTicketFactory {
    @FunctionalInterface
    interface Usage {
        long bytes(String destination, long period);
    }

    private UploadTicketFactory() {
    }

    static MoverAccessTicket create(final String caller, final Destination destination, String target,
            final long offset, final long now, final Usage usage) throws MasterException {
        final var normalized = normalize(destination, target, offset, now, usage);
        return new MoverAccessTicket(caller, destination, normalized.target(), now, normalized.timeBase());
    }

    static DirectUploadPreflight normalize(final Destination destination, String target, final long offset,
            final long now, final Usage usage) throws MasterException {
        if (offset != 0) {
            throw new MasterException("Offset not supported");
        }
        final var tokenizer = new StringTokenizer(target, "/");
        long timeBase = now;
        if (destination.getGroupByDate()) {
            if (tokenizer.countTokens() == 1) {
                target = tokenizer.nextToken();
            } else if (tokenizer.countTokens() == 2) {
                final var date = tokenizer.nextToken();
                target = tokenizer.nextToken();
                timeBase = DestinationOption.parseDate(destination, date);
            } else {
                throw new MasterException("Permission denied");
            }
        }
        if (timeBase == -1) {
            throw new MasterException("Invalid date specified");
        }
        final var setup = DESTINATION_INCOMING.getECtransSetup(destination.getData());
        final var maximum = setup.getByteSize(DESTINATION_INCOMING_MAX_UPLOAD_BYTES).size();
        final var period = setup.getOptionalDuration(DESTINATION_INCOMING_UPLOAD_PERIOD).map(Duration::toMillis)
                .orElse(0L);
        if (maximum > 0 && period > 0) {
            final var used = usage.bytes(destination.getName(), period);
            if (used >= maximum) {
                throw new MasterException("Upload quota exceeded for destination " + destination.getName() + " ("
                        + ByteSize.of(used).toApproximateSize() + " of " + ByteSize.of(maximum).toApproximateSize()
                        + " in the last " + Format.formatDuration(period) + ")");
            }
        }
        return new DirectUploadPreflight(target, now, timeBase);
    }
}
