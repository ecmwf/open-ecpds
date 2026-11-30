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

import java.util.Comparator;
import ecmwf.ecpds.master.plugin.http.model.transfer.DataTransfer;
import ecmwf.ecpds.master.transfer.StatusFactory;

final class DestinationTransferSort {
    private DestinationTransferSort() {
    }

    private static String statusSortKey(final String code) {
        if (code == null) {
            return "";
        }
        for (final String[] pair : StatusFactory.dataTransferMapping) {
            if (pair[0].equals(code)) {
                return pair[1];
            }
        }
        return code;
    }

    /** Returns a {@link Comparator} for the given DataTables column index and sort direction. */
    static Comparator<DataTransfer> comparatorForColumn(final int col, final boolean ascending) {
        final Comparator<DataTransfer> cmp;
        switch (col) {
        case 0: // Err icon — failed (non-null failedTime) sorted before non-failed when ascending
            cmp = (a, b) -> {
                final var da = a.getFailedTime();
                final var db = b.getFailedTime();
                if (da == null && db == null)
                    return 0;
                if (da == null)
                    return 1;
                if (db == null)
                    return -1;
                return Long.compare(da.getTime(), db.getTime());
            };
            break;
        case 1: // Host nickname (case-insensitive)
            cmp = (a, b) -> safeStr(a.getHostNickName()).compareToIgnoreCase(safeStr(b.getHostNickName()));
            break;
        case 2: // Scheduled time (nulls last)
            cmp = (a, b) -> {
                final var da = a.getScheduledTime();
                final var db = b.getScheduledTime();
                if (da == null && db == null)
                    return 0;
                if (da == null)
                    return 1;
                if (db == null)
                    return -1;
                return Long.compare(da.getTime(), db.getTime());
            };
            break;
        case 3: // Start time (nulls last)
            cmp = (a, b) -> {
                final var da = a.getStartTime();
                final var db = b.getStartTime();
                if (da == null && db == null)
                    return 0;
                if (da == null)
                    return 1;
                if (db == null)
                    return -1;
                return Long.compare(da.getTime(), db.getTime());
            };
            break;
        case 4: // Finish time (nulls last)
            cmp = (a, b) -> {
                final var da = a.getRealFinishTime();
                final var db = b.getRealFinishTime();
                if (da == null && db == null)
                    return 0;
                if (da == null)
                    return 1;
                if (db == null)
                    return -1;
                return Long.compare(da.getTime(), db.getTime());
            };
            break;
        case 5: // Target filename (case-insensitive)
            cmp = (a, b) -> safeStr(a.getTarget()).compareToIgnoreCase(safeStr(b.getTarget()));
            break;
        case 6: // TimeStep
            cmp = (a, b) -> Long.compare(safeTimeStep(a), safeTimeStep(b));
            break;
        case 7: // Progress (%)
            cmp = (a, b) -> Integer.compare(safeProgress(a), safeProgress(b));
            break;
        case 8: // Transfer rate
            cmp = (a, b) -> Long.compare(safeRate(a), safeRate(b));
            break;
        case 9: // File size
            cmp = (a, b) -> Long.compare(safeSize(a), safeSize(b));
            break;
        case 10: // Status display name
            cmp = (a, b) -> statusSortKey(a.getStatusCode() != null ? a.getStatusCode() : "")
                    .compareTo(statusSortKey(b.getStatusCode() != null ? b.getStatusCode() : ""));
            break;
        case 11: // Priority
            cmp = (a, b) -> Integer.compare(a.getPriority(), b.getPriority());
            break;
        default: // Fall back to numeric ID (ascending = natural DB insertion order)
            cmp = (a, b) -> Long.compare(safeId(a), safeId(b));
            break;
        }
        // Add a stable tie-breaker (ID descending) so rows don't shift between pages when the primary
        // sort key has low cardinality (e.g. status or priority).
        final Comparator<DataTransfer> tieBreaker = (a, b) -> Long.compare(safeId(b), safeId(a));
        final Comparator<DataTransfer> withTie = cmp.thenComparing(tieBreaker);
        return ascending ? withTie : withTie.reversed();
    }

    private static String safeStr(final String s) {
        return s != null ? s : "";
    }

    private static long safeTimeStep(final DataTransfer dt) {
        try {
            return dt.getDataFile().getTimeStep();
        } catch (final Exception _) {
            return 0L;
        }
    }

    private static int safeProgress(final DataTransfer dt) {
        try {
            return dt.getProgress();
        } catch (final Exception _) {
            return 0;
        }
    }

    private static long safeRate(final DataTransfer dt) {
        try {
            return dt.getTransferRate();
        } catch (final Exception _) {
            return 0L;
        }
    }

    private static long safeSize(final DataTransfer dt) {
        try {
            return dt.getSize();
        } catch (final Exception _) {
            return 0L;
        }
    }

    private static long safeId(final DataTransfer dt) {
        try {
            return Long.parseLong(dt.getId());
        } catch (final Exception _) {
            return 0L;
        }
    }

}
