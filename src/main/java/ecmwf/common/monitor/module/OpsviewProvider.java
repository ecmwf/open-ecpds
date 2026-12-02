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

package ecmwf.common.monitor.module;

/**
 * ECMWF Product Data Store (OpenECPDS) Project
 *
 * @author Laurent Gougeon - syi@ecmwf.int, ECMWF.
 * @version 6.7.7
 * @since 2024-07-01
 */

import java.io.IOException;

import org.apache.logging.log4j.LogManager;

import org.apache.logging.log4j.Logger;

import ecmwf.common.monitor.MonitorException;
import ecmwf.common.monitor.MonitorInterface;
import ecmwf.common.monitor.MonitorManager;
import ecmwf.common.opsview.OpsViewManager;
import ecmwf.common.opsview.OpsViewManagerException;

/**
 * The Class OpsviewProvider.
 */
public final class OpsviewProvider implements MonitorInterface {
    /** The Constant _log. */
    private static final Logger _log = LogManager.getLogger(OpsviewProvider.class);

    /**
     * {@inheritDoc}
     *
     * Send message.
     */
    @Override
    public void sendMessage(final String hostname, final String service, final int status, final String message)
            throws MonitorException {
        final var realHostname = hostname.startsWith(service + "/") ? hostname.substring((service + "/").length())
                : hostname;
        try {
            // In Opsview:
            // Status code '0' means that the Service Check is running successfully
            // Status code '1' means that the Service Check is in a warning state
            // Status code '2' means that the Service Check is in a critical state
            // Status code '3' means that the Service Check in an 'UNKNOWN' state.
            // Therefore, we have to convert BLUE to GREEN!
            // In Bologna, "DataMover/bodh1ecpdmv-02" should be translated into
            // "bodh1ecpdmv-02".
            OpsViewManager.detail(realHostname, service, status == MonitorManager.BLUE ? MonitorManager.GREEN : status,
                    message);
        } catch (final Throwable t) {
            _log.warn("Cannot send notification (hostname=" + realHostname + ",service=" + service + ",status=" + status
                    + ",message=" + message + ")", t);
        }
    }

    /**
     * {@inheritDoc}
     *
     * Adds/replaces the notes attached to a destination/host. Unlike {@link #sendMessage}, errors are propagated
     * (wrapped in a {@link MonitorException}) rather than swallowed: this is invoked from a direct, user-initiated
     * action (the "Export Notes" button on the Destination Metadata page), so the caller needs to know whether it
     * actually succeeded.
     */
    @Override
    public void addNotes(final String destination, final int type, final String metadata) throws MonitorException {
        try {
            OpsViewManager.addNotes(destination, type, metadata);
        } catch (final OpsViewManagerException | IOException e) {
            _log.warn("Cannot export Opsview notes (destination={},type={},failure={})", destination, type,
                    e.getClass().getName(), e);
            final var message = e.getMessage();
            throw new MonitorException(message == null || message.isBlank()
                    ? "Opsview notes export failed: " + e.getClass().getSimpleName() : message, e);
        }
    }
}
