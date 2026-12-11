/*
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * In applying the License, ECMWF does not waive the privileges and immunities
 * granted to it by virtue of its status as an inter-governmental organization
 * nor does it submit to any jurisdiction.
 */

package ecmwf.ecpds.master;

/**
 * ECMWF Product Data Store (OpenECPDS) Project
 *
 * @author Laurent Gougeon - syi@ecmwf.int, ECMWF.
 * @version 6.7.7
 * @since 2024-07-01
 */

import java.util.concurrent.atomic.AtomicInteger;

import ecmwf.common.database.Destination;
import ecmwf.common.ecaccess.AbstractTicket;
import ecmwf.common.text.Format;

/**
 * The Class MoverAccessTicket.
 */
public final class MoverAccessTicket extends AbstractTicket {
    /** The Constant serialVersionUID. */
    private static final long serialVersionUID = -4375507915283871280L;

    /** The claim states. */
    private static final int OPEN = 0;

    private static final int CLAIMED = 1;

    private static final int EXPIRED = 2;

    /** The _target. */
    private final String _caller;

    /** The _destination. */
    private final Destination _destination;

    /** The _target. */
    private final String _target;

    /** The _time file. */
    private final long _timeFile;

    /** The _time base. */
    private final long _timeBase;

    /** The _dataFileId. */
    private long _dataFileId = -1;

    /** The claim state: OPEN until claimed by one data connection or expired by the repository. */
    private final AtomicInteger _claim = new AtomicInteger(OPEN);

    /**
     * Instantiates a new mover access ticket.
     *
     * @param caller
     *            the caller
     * @param destination
     *            the destination
     * @param target
     *            the target
     * @param timeFile
     *            the time file
     * @param timeBase
     *            the time base
     */
    public MoverAccessTicket(final String caller, final Destination destination, final String target,
            final long timeFile, final long timeBase) {
        _caller = caller;
        _destination = destination;
        _target = target;
        _timeFile = timeFile;
        _timeBase = timeBase;
    }

    /**
     * Atomically reserve this ticket for a single incoming data connection. Only the first caller wins; the ticket
     * cannot be claimed once expired, closed, completed or failed. Losers must leave the ticket untouched.
     *
     * @return true, if this caller now owns the ticket
     */
    public boolean claim() {
        return !isClosed() && !isCompleted() && !hasError() && _claim.compareAndSet(OPEN, CLAIMED) && !isClosed();
    }

    /**
     * Checks if is claimed.
     *
     * @return true, if a data connection has claimed this ticket
     */
    public boolean isClaimed() {
        return _claim.get() == CLAIMED;
    }

    /**
     * {@inheritDoc}
     *
     * Called by the repository just before removing an expired ticket: an unclaimed ticket can no longer be claimed.
     */
    @Override
    public void expired() {
        _claim.compareAndSet(OPEN, EXPIRED);
    }

    /**
     * sets the dataFileId.
     *
     * @param dataFileId
     *            the new data file id
     */
    public void setDataFileId(final long dataFileId) {
        _dataFileId = dataFileId;
    }

    /**
     * Gets the caller.
     *
     * @return the caller
     */
    public String getCaller() {
        return _caller;
    }

    /**
     * Gets the destination.
     *
     * @return the destination
     */
    public Destination getDestination() {
        return _destination;
    }

    /**
     * Gets the target.
     *
     * @return the target
     */
    public String getTarget() {
        return _target;
    }

    /**
     * Gets the time file.
     *
     * @return the time file
     */
    public long getTimeFile() {
        return _timeFile;
    }

    /**
     * Gets the time base.
     *
     * @return the time base
     */
    public long getTimeBase() {
        return _timeBase;
    }

    /**
     * Gets the dataFileId.
     *
     * @return the time base
     */
    public long getDataFileId() {
        return _dataFileId;
    }

    /**
     * {@inheritDoc}
     *
     * Gets the status.
     */
    @Override
    public String getStatus() {
        return "[" + hasError() + "][" + _destination.getName() + "][" + _target + "]["
                + Format.formatDuration(System.currentTimeMillis() - getTime()) + "][" + _dataFileId + "]";
    }
}
