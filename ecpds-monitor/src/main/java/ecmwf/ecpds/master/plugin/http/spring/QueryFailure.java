/**
 * ECMWF Product Data Store (OpenECPDS) Project
 *
 * (C) Copyright 2025- ECMWF.
 *
 * This software is licensed under the terms of the Apache Licence Version 2.0 which can be obtained at
 * http://www.apache.org/licenses/LICENSE-2.0.
 *
 * In applying this licence, ECMWF does not waive the privileges and immunities granted to it by virtue of its status
 * as an intergovernmental organisation nor does it submit to any jurisdiction.
 */

package ecmwf.ecpds.master.plugin.http.spring;

import java.sql.SQLTimeoutException;
import java.util.Locale;

/**
 * Tells a query that was stopped because it took too long apart from a genuine failure, so that the pages can tell
 * the user that the data is not missing, instead of a generic error.
 */
final class QueryFailure {
    /** What the user is told when the database stopped a query that took too long. */
    static final String TIMEOUT_MESSAGE = "The database took too long to answer, so the data could not be loaded. "
            + "Nothing is missing: please narrow the filters or the dates, or try again in a moment.";

    private QueryFailure() {
    }

    /**
     * Tells if the failure (or one of its causes) is a query stopped because it took too long.
     *
     * @param error
     *            the failure
     *
     * @return true for a query timeout
     */
    static boolean isTimeout(final Throwable error) {
        var current = error;
        for (var depth = 0; current != null && depth < 12; depth++, current = current.getCause()) {
            if (current instanceof SQLTimeoutException) {
                return true;
            }
            final var message = current.getMessage();
            if (message != null) {
                final var lower = message.toLowerCase(Locale.ROOT);
                if (lower.contains("query execution was interrupted") || lower.contains("max_statement_time")
                        || lower.contains("sqltimeoutexception") || lower.contains("statement timed out")) {
                    return true;
                }
            }
            if (current.getCause() == current) {
                break;
            }
        }
        return false;
    }

    /**
     * Gives the message to show for a failure to load some data.
     *
     * @param error
     *            the failure
     * @param otherwise
     *            the message for any other failure
     *
     * @return the timeout explanation for a timeout, otherwise the given message
     */
    static String message(final Throwable error, final String otherwise) {
        return isTimeout(error) ? TIMEOUT_MESSAGE : otherwise;
    }
}
