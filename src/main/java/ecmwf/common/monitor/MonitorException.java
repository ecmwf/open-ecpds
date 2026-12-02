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

package ecmwf.common.monitor;

/**
 * ECMWF Product Data Store (OpenECPDS) Project
 *
 * Used by the MonitorManager to throw monitoring exceptions.
 *
 * @author Laurent Gougeon - syi@ecmwf.int, ECMWF.
 *
 * @version 6.7.7
 *
 * @since 2024-07-01
 */
public final class MonitorException extends Exception {
    /** The Constant serialVersionUID. */
    private static final long serialVersionUID = 8707157562536844297L;

    /**
     * Instantiates a new monitor exception.
     *
     * @param message
     *            the message
     */
    public MonitorException(final String message) {
        super(message);
    }

    /**
     * Instantiates a new monitor exception with its original cause.
     *
     * @param message
     *            the message
     * @param cause
     *            the cause
     */
    public MonitorException(final String message, final Throwable cause) {
        super(message, cause);
    }
}
