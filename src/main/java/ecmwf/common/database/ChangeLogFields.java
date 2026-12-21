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
package ecmwf.common.database;

import java.util.HashMap;
import java.util.Map;

/**
 * The fields of a destination or a host that the change log shows, with the name shown for each. A name ending in
 * {@code (*)} is a secret: the change log tells that it was modified and never shows the value. A field that is not
 * listed is not shown.
 */
public final class ChangeLogFields {
    private static final Map<String, String> LABELS = new HashMap<>();

    static {
        // Destination fields
        LABELS.put("DES_UPDATE", ""); // ignored
        LABELS.put("DES_USER_STATUS", ""); // ignored
        LABELS.put("COU_ISO", "Country");
        LABELS.put("DES_ACTIVE", "Enabled");
        LABELS.put("DES_BACKUP", "Backup");
        LABELS.put("DES_COMMENT", "Comment");
        LABELS.put("DES_IF_TARGET_EXIST", "If Target Exist");
        LABELS.put("DES_KEEP_IN_SPOOL", "Keep In Spool");
        LABELS.put("DES_MAIL_ON_END", "Mail On End");
        LABELS.put("DES_MAIL_ON_ERROR", "Mail On Error");
        LABELS.put("DES_MAIL_ON_START", "Mail On Start");
        LABELS.put("DES_MAIL_ON_UPDATE", "Mail On Update");
        LABELS.put("DES_MAX_CONNECTIONS", "Maximum Connections");
        LABELS.put("DES_MAX_PENDING", "Maximum Pending");
        LABELS.put("DES_MAX_FILE_SIZE", "Maximum File Size");
        LABELS.put("DES_MAX_REQUEUE", "Maximum Requeue");
        LABELS.put("DES_MAX_START", "Maximum Start");
        LABELS.put("DES_MONITOR", "Monitored");
        LABELS.put("DES_FORCE_PROXY", "Force Proxy Usage");
        LABELS.put("DES_NAME", "Name");
        LABELS.put("DES_DATA", "Options");
        LABELS.put("DES_ON_HOST_FAILURE", "On Host Failure");
        LABELS.put("DES_RESET_FREQUENCY", "Reset Frequency");
        LABELS.put("DES_RETRY_COUNT", "Retry Count");
        LABELS.put("DES_RETRY_FREQUENCY", "Retry Frequency");
        LABELS.put("DES_START_FREQUENCY", "Start Frequency");
        LABELS.put("DES_STOP_IF_DIRTY", "Stop If Dirty");
        LABELS.put("DES_ACQUISITION", "Acquisition");
        LABELS.put("DES_MAX_INACTIVITY", "Maximum Inactivity");
        LABELS.put("DES_TRANSFER_RATE", "Transfer Rate");
        LABELS.put("DES_FILTER_NAME", "Filter Name");
        LABELS.put("DES_USER_MAIL", "User Mail");
        LABELS.put("DES_TYPE", "Type");
        LABELS.put("DES_GROUPBY_DATE", "Group By Date");
        LABELS.put("DES_DATE_FORMAT", "Date Format");
        LABELS.put("ECU_NAME", "User Name");
        LABELS.put("TRG_NAME", "Transfer Group Name");
        LABELS.put("SCV_ID", "Schedule Identifier");
        LABELS.put("STA_CODE", "Status");
        LABELS.put("HOS_NAME_FOR_SOURCE", "Host For Source");
        // Host fields
        LABELS.put("HOS_ACTIVE", "Enabled");
        LABELS.put("HOS_CHECK", "Check");
        LABELS.put("HOS_TYPE", "Type");
        LABELS.put("HOS_CHECK_FILENAME", "Check Filename");
        LABELS.put("HOS_CHECK_FREQUENCY", "Check Frequency");
        LABELS.put("HOS_ACQUISITION_FREQUENCY", "Acquisition Frequency");
        LABELS.put("HOS_COMMENT", "Comment");
        LABELS.put("HOS_DATA", "Options");
        LABELS.put("HOS_DIR", "Directory");
        LABELS.put("HOS_HOST", "Hostname");
        LABELS.put("HOS_LOGIN", "Login");
        LABELS.put("HOS_MAIL_ON_ERROR", "Mail On Error");
        LABELS.put("HOS_MAIL_ON_SUCCESS", "Mail On Success");
        LABELS.put("HOS_MAX_CONNECTIONS", "Maximum Number of Connections");
        LABELS.put("HOS_NAME", "Id");
        LABELS.put("HOS_NETWORK_CODE", "Network Code");
        LABELS.put("HOS_NETWORK_NAME", "Network Name");
        LABELS.put("HOS_NICKNAME", "Nickname");
        LABELS.put("HOS_NOTIFY_ONCE", "Notify Once");
        LABELS.put("HOS_PASSWD", "Password(*)"); // Don't show value
        LABELS.put("HOS_RETRY_COUNT", "Retry Count");
        LABELS.put("HOS_RETRY_FREQUENCY", "Retry Frequency");
        LABELS.put("HOS_USER_MAIL", "User Mail");
        LABELS.put("TME_NAME", "Transfer Module");
        LABELS.put("HLO_ID", "Location Identifier");
        LABELS.put("HOU_ID", "Output Identifier");
        LABELS.put("HST_ID", "Stats Identifier");
        LABELS.put("HOS_FILTER_NAME", "Filter Name");
        LABELS.put("HOS_AUTOMATIC_LOCATION", "Automatic Location");
        LABELS.put("ASO_ALLOCATED", "Allocated to destination");
        LABELS.put("ASO_PRIORITY", "Host priority");
        LABELS.put("HOS_EXISTS", "Host exists");
    }

    private ChangeLogFields() {
    }

    /** The name the Monitor shows for a field; empty for the fields it does not show. */
    public static String label(final String key) {
        return LABELS.getOrDefault(key, "");
    }
}
