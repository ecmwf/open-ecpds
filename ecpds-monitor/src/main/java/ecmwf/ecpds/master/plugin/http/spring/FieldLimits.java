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
package ecmwf.ecpds.master.plugin.http.spring;

import java.util.Map;

/**
 * The size of the text columns written by the Monitor forms, so that a value which is too long is refused with a clear
 * message before it reaches the database. The sizes come from docker/ecpds/database/ecpds.sql, and FieldLimitsTest
 * fails when they differ from it.
 */
final class FieldLimits {
    /** The longest error message displayed in a form. */
    static final int MAX_ERROR_LENGTH = 300;

    /** The size of each column, as TABLE.COLUMN. */
    static final Map<String, Integer> COLUMNS = Map.ofEntries(Map.entry("HOST.HOS_NICKNAME", 128),
            Map.entry("HOST.HOS_HOST", 255), Map.entry("HOST.HOS_LOGIN", 64), Map.entry("HOST.HOS_PASSWD", 64),
            Map.entry("HOST.HOS_CHECK_FILENAME", 255), Map.entry("HOST.HOS_USER_MAIL", 64),
            Map.entry("DESTINATION.DES_NAME", 32), Map.entry("DESTINATION.DES_USER_MAIL", 64),
            Map.entry("DESTINATION.DES_DATE_FORMAT", 32), Map.entry("INCOMING_USER.INU_ID", 128),
            Map.entry("INCOMING_USER.INU_COMMENT", 512), Map.entry("INCOMING_POLICY.INP_ID", 32),
            Map.entry("INCOMING_POLICY.INP_COMMENT", 512), Map.entry("WEB_USER.WEU_ID", 32),
            Map.entry("WEB_USER.WEU_NAME", 255), Map.entry("TRANSFER_GROUP.TRG_NAME", 32),
            Map.entry("TRANSFER_GROUP.TRG_CLUSTER_NAME", 32), Map.entry("TRANSFER_SERVER.TRS_NAME", 32),
            Map.entry("TRANSFER_METHOD.TME_NAME", 128), Map.entry("CATEGORY.CAT_NAME", 255), Map.entry("URL.URL_NAME", 255),
            Map.entry("ECTRANS_MODULE.ECM_NAME", 128), Map.entry("API_PERMISSION.APP_PATTERN", 256),
            Map.entry("PORTAL_SUBSCRIBER.PSB_EMAIL", 512), Map.entry("PORTAL_SUBSCRIBER.PSB_NAME", 256), Map.entry("FEEDBACK.FBK_USAGE", 32),
            Map.entry("FEEDBACK.FBK_COMPONENT", 32), Map.entry("FEEDBACK.FBK_CONTACT", 255));

    private FieldLimits() {
    }

    /**
     * Gets the size of a column.
     *
     * @param column
     *            the column, as TABLE.COLUMN
     *
     * @return the number of characters the column holds
     */
    static int of(final String column) {
        final var limit = COLUMNS.get(column);
        if (limit == null)
            throw new IllegalArgumentException("Unknown column " + column);
        return limit;
    }

    /**
     * Checks that a value fits in a column.
     *
     * @param label
     *            the name of the field shown to the user
     * @param value
     *            the value
     * @param column
     *            the column, as TABLE.COLUMN
     *
     * @return the message for the user, or null when the value fits
     */
    static String check(final String label, final String value, final String column) {
        final var limit = of(column);
        return value == null || value.length() <= limit ? null
                : label + " is too long (" + value.length() + " characters, at most " + limit + ").";
    }

    /**
     * Gets the first error.
     *
     * @param errors
     *            the messages, null for a value which is fine
     *
     * @return the first message, or null when there is none
     */
    static String first(final String... errors) {
        for (final var error : errors)
            if (error != null)
                return error;
        return null;
    }

    /**
     * Gets the message of the root cause of a failure, short enough to be displayed in a form.
     *
     * @param failure
     *            the failure
     *
     * @return the message
     */
    static String rootMessage(final Throwable failure) {
        var cause = failure;
        while (cause.getCause() != null && cause.getCause() != cause)
            cause = cause.getCause();
        final var message = cause.getMessage();
        if (message == null || message.isBlank())
            return cause.getClass().getSimpleName();
        // A database message can carry the whole SQL statement
        return message.length() > MAX_ERROR_LENGTH ? message.substring(0, MAX_ERROR_LENGTH) + "…" : message;
    }
}
