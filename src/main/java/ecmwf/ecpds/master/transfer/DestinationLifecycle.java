/*
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * In applying the License, ECMWF does not waive the privileges and immunities
 * granted to it by virtue of its status as an inter-governmental organization
 * nor does it submit to any jurisdiction.
 */
package ecmwf.ecpds.master.transfer;

import java.io.IOException;
import java.util.function.BooleanSupplier;

final class DestinationLifecycle {
    synchronized void withStopped(final BooleanSupplier ready, final BooleanSupplier hasThread,
            final TransferScheduler.StoppedDestinationOperation operation) throws IOException {
        if (!ready.getAsBoolean() || hasThread.getAsBoolean()) {
            throw new IOException("Destination scheduler has not completed shutdown");
        }
        operation.run();
    }
}
