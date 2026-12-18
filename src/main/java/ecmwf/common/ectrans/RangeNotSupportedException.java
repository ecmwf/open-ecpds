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

package ecmwf.common.ectrans;

import java.io.IOException;

/**
 * Thrown by a transfer module when the remote server cannot (or does not) honour a request for a range of a file. The
 * caller can then fall back to retrieving the file in one piece. As the failure of a transfer is reported through a
 * text message, the message always contains {@link #MARKER} so that it can be recognized with
 * {@link #isRangeNotSupported(Throwable)}.
 */
public final class RangeNotSupportedException extends IOException {
    private static final long serialVersionUID = 1L;

    /** The marker added to the message of the exception. */
    public static final String MARKER = "[range-not-supported]";

    /**
     * Instantiates a new range not supported exception.
     *
     * @param message
     *            the message
     */
    public RangeNotSupportedException(final String message) {
        super(MARKER + " " + message);
    }

    /**
     * Checks if the failure (or one of its causes) is due to a range not being supported.
     *
     * @param failure
     *            the failure
     *
     * @return true, if it is a range not supported failure
     */
    public static boolean isRangeNotSupported(final Throwable failure) {
        for (var t = failure; t != null; t = t.getCause()) {
            if (t instanceof RangeNotSupportedException || t.getMessage() != null && t.getMessage().contains(MARKER)) {
                return true;
            }
        }
        return false;
    }
}
