// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover;

import java.io.IOException;
import java.io.InputStream;

import ecmwf.common.ecaccess.AbstractTicket;

/** Single-use native data-channel ticket owning an already opened immutable range. */
public final class GribFileTicket extends AbstractTicket {
    private static final long serialVersionUID = 1L;
    private final transient InputStream input;
    private final java.util.concurrent.atomic.AtomicBoolean claimed = new java.util.concurrent.atomic.AtomicBoolean();

    GribFileTicket(InputStream input) {
        super(input);
        this.input = input;
        setTimeOut(60_000);
    }

    public InputStream getInputStream() throws IOException {
        if (input == null || isClosed() || !claimed.compareAndSet(false, true))
            throw new IOException("GRIB data ticket is closed");
        setTimeOut(0);
        return input;
    }

    @Override
    public void completed() {
        ecmwf.common.technical.StreamPlugThread.closeQuietly(input);
        super.completed();
    }

    @Override
    public String getStatus() {
        return "GRIB artifact";
    }
}
