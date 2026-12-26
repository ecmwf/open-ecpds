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

/**
 * ECMWF Product Data Store (OpenECPDS) Project
 *
 * @author Laurent Gougeon - syi@ecmwf.int, ECMWF.
 * @version 6.7.7
 * @since 2024-07-01
 */

import java.io.IOException;
import java.sql.SQLException;

/**
 * The Class ECpdsGet.
 */
final class ECpdsGet {
    /** The _database. */
    private final DataBase _database;

    private static Object validOption(final String script, final String option, final Object value) throws IOException {
        final var allowed = switch (script + ":" + option) {
        case "getApiEvents:orderBy" -> java.util.Set.of("0A", "0D", "1A", "1D", "2A", "2D", "3A", "3D");
        case "getDataFilesByMetaData:order" -> java.util.Set.of("1", "2");
        case "getDataFilesByMetaData:sort" -> java.util.Set.of("0", "1", "2", "3");
        case "getDataTransferCountAndMetaDataByFilter:countBy" -> java.util.Set.of("status", "status2", "stream",
                "stream2", "target", "target2");
        case "getDataTransfersByDestinationAndTarget2:order" -> java.util.Set.of("-1", "1", "2");
        case "getDataTransfersByDestinationAndTarget2:sort" -> java.util.Set.of("-1", "1", "2", "3");
        case "getDataTransfersByDestinationAndTargetOnDate2:order" -> java.util.Set.of("-1", "1", "2");
        case "getDataTransfersByDestinationAndTargetOnDate2:sort" -> java.util.Set.of("-1", "1", "2", "3");
        case "getDatesByDestinationAndTargetOnDate:order" -> java.util.Set.of("-1", "1", "2");
        case "getDestinationsByUser:orderColumn" -> java.util.Set.of("0", "1", "2", "3", "4", "5", "6", "7", "8", "9");
        case "getECUserEvents:order" -> java.util.Set.of("1", "2");
        case "getECUserEvents:sort" -> java.util.Set.of("0", "1", "2", "3");
        case "getFilteredHosts:order" -> java.util.Set.of("1", "2");
        case "getFilteredHosts:sort" -> java.util.Set.of("0", "1", "3", "4", "5", "6", "7");
        case "getIncomingHistory:order" -> java.util.Set.of("1", "2");
        case "getIncomingHistory:sort" -> java.util.Set.of("0", "1", "2", "3", "4", "5", "8");
        case "getSortedBadDataTransfers:order" -> java.util.Set.of("1", "2");
        case "getSortedBadDataTransfers:sort" -> java.util.Set.of("0", "1", "2", "3", "4", "5");
        case "getSortedBadDataTransfersByDestination:order" -> java.util.Set.of("1", "2");
        case "getSortedBadDataTransfersByDestination:sort" -> java.util.Set.of("0", "1", "2", "3", "4");
        case "getSortedDataTransfersByFilter:order" -> java.util.Set.of("1", "2");
        case "getSortedDataTransfersByFilter:sort" -> java.util.Set.of("0", "1", "2", "3", "4", "5", "6", "7", "8", "9",
                "10", "11", "12", "13");
        case "getSortedDataTransfersByStatusOnDate:order" -> java.util.Set.of("1", "2");
        case "getSortedDataTransfersByStatusOnDate:sort" -> java.util.Set.of("0", "1", "2", "3", "4", "5", "6", "7");
        case "getSortedTransferHistoryPerDataTransfer:order" -> java.util.Set.of("1", "2");
        case "getSortedTransferHistoryPerDataTransfer:sort" -> java.util.Set.of("0", "1", "2", "3");
        case "getSortedTransferHistoryPerDestinationOnHistoryDate:order" -> java.util.Set.of("1", "2");
        case "getSortedTransferHistoryPerDestinationOnHistoryDate:sort" -> java.util.Set.of("0", "1", "2", "3");
        case "getSortedTransferHistoryPerDestinationOnProductDate:order" -> java.util.Set.of("1", "2");
        case "getSortedTransferHistoryPerDestinationOnProductDate:sort" -> java.util.Set.of("0", "1", "2", "3");
        default -> throw new IOException("Unknown SQL structural option");
        };
        if (value == null || !allowed.contains(value.toString())) {
            throw new IOException("Invalid SQL structural option: " + option);
        }
        return value;
    }

    private static SQLBindings.Fragment destinationTypes(final String value) throws IOException {
        final java.util.List<Long> result;
        if (value == null) {
            result = java.util.Collections.singletonList(null);
        } else {
            result = new java.util.ArrayList<>();
            if (!value.isEmpty()) {
                try {
                    for (final var part : value.split(",", -1)) {
                        result.add(Long.valueOf(part.trim()));
                    }
                } catch (NumberFormatException failure) {
                    throw new IOException("Invalid destination type list", failure);
                }
            }
        }
        final var sql = new StringBuilder();
        final java.util.Map<String, SQLBindings.Type> types = new java.util.LinkedHashMap<>();
        final java.util.Map<String, Object> values = new java.util.LinkedHashMap<>();
        for (int offset = 0; offset < result.size();) {
            final int end = offset + Math.min(1000, result.size() - offset);
            if (!sql.isEmpty()) {
                sql.append(',');
            }
            final var name = "types" + types.size();
            sql.append(':').append(name);
            types.put(name, SQLBindings.Type.LONG_LIST);
            values.put(name, result.subList(offset, end));
            offset = end;
        }
        return SQLBindings.fragment(sql.toString(), types, values);
    }

    private static String privilegedUser(final String value) throws IOException {
        if (!"true".equals(value) && !"false".equals(value)) {
            throw new IOException("Invalid privileged user control");
        }
        return value;
    }

    private static String optionalChoice(final String value) {
        return value == null || value.isEmpty() ? "%" : value;
    }

    private static int portalOrder(final String script, final int sort, final int order) throws IOException {
        validOption(script, "order", order);
        return sort == -1 ? -1 : order == -1 ? 1 : order;
    }

    /**
     * Instantiates a new ecpds get.
     *
     * @param database
     *            the database
     */
    ECpdsGet(final DataBase database) {
        _database = database;
    }

    /**
     * Gets the allowed ec users by host name.
     *
     * @param <T>
     *            the generic type
     * @param paramHost
     *            the param host
     * @param resultClass
     *            the result class
     *
     * @return the allowed ec users by host name
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getAllowedEcUsersByHostName(final String paramHost,
            final Class<T> resultClass) throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getAllowedEcUsersByHostName", resultClass,
                ECpdsBase.parameters("host", paramHost));
    }

    /**
     * Gets the bad data transfers by destination.
     *
     * @param <T>
     *            the generic type
     * @param paramDestination
     *            the param destination
     * @param resultClass
     *            the result class
     *
     * @return the bad data transfers by destination
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getBadDataTransfersByDestination(final String paramDestination,
            final Class<T> resultClass) throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getBadDataTransfersByDestination", resultClass,
                ECpdsBase.parameters("destination", paramDestination));
    }

    DBResultSet getSortedBadDataTransfersByDestination(final String paramDestination, final String paramSort,
            final String paramOrder, final int paramStart, final int paramLength, final String paramSearch)
            throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getSortedBadDataTransfersByDestination",
                ECpdsBase.parameters("destination", paramDestination, "sort",
                        validOption("getSortedBadDataTransfersByDestination", "sort", paramSort), "order",
                        validOption("getSortedBadDataTransfersByDestination", "order", paramOrder), "start", paramStart,
                        "length", paramLength, "search", paramSearch));
    }

    DBResultSet getSortedBadDataTransfers(final String paramSort, final String paramOrder, final int paramStart,
            final int paramLength, final String paramSearch) throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getSortedBadDataTransfers",
                ECpdsBase.parameters("sort", validOption("getSortedBadDataTransfers", "sort", paramSort), "order",
                        validOption("getSortedBadDataTransfers", "order", paramOrder), "start", paramStart, "length",
                        paramLength, "search", paramSearch));
    }

    /**
     * Gets the data files by group by count.
     *
     * @param paramGroupBy
     *            the param group by
     *
     * @return the data files by group by count
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    int getDataFilesByGroupByCount(final String paramGroupBy) throws SQLException, IOException {
        return _database.executeCountAsInt("ECpdsBase", "getDataFilesByGroupByCount",
                ECpdsBase.parameters("groupBy", paramGroupBy));
    }

    /**
     * Gets the bad data transfers by destination count.
     *
     * @param paramDestination
     *            the param destination
     *
     * @return the bad data transfers by destination count
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    int getBadDataTransfersByDestinationCount(final String paramDestination) throws SQLException, IOException {
        return _database.executeCountAsInt("ECpdsBase", "getBadDataTransfersByDestinationCount",
                ECpdsBase.parameters("destination", paramDestination));
    }

    /**
     * Gets the valid data transfers count for the data file.
     *
     * @param paramIsProxy
     *            the param is proxy
     * @param paramDatafile
     *            the param datafile
     *
     * @return the valid data transfers count for the data file
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    int getValidDataTransfersCount(final boolean paramIsProxy, final long paramDatafile)
            throws SQLException, IOException {
        return _database.executeCountAsInt("ECpdsBase", "getValidDataTransfersCount",
                ECpdsBase.parameters("isproxy", paramIsProxy, "datafile", paramDatafile));
    }

    /**
     * Gets the existing storage directories.
     *
     * @return the existing storage directories
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getExistingStorageDirectories() throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getExistingStorageDirectories", java.util.Map.of());
    }

    /**
     * Gets the existing storage directories per proxy host.
     *
     * @return the existing storage directories per proxy host
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getExistingStorageDirectoriesPerProxyHost() throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getExistingStorageDirectoriesPerProxyHost", java.util.Map.of());
    }

    /**
     * Gets the traffic by destination name.
     *
     * @param paramDestination
     *            the param destination
     *
     * @return the traffic
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getTrafficByDestinationName(final String paramDestination) throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getTrafficByDestinationName",
                ECpdsBase.parameters("destination", paramDestination));
    }

    /**
     * Gets the traffic aggregated across all destinations, grouped by date.
     *
     * @return the DB result set
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getAllTraffic() throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getAllTraffic", java.util.Map.of());
    }

    DBResultSet getAllAiApiTraffic() throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getAllAiApiTraffic", java.util.Map.of());
    }

    DBResultSet getAiApiTrafficByUser(final String userId) throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getAiApiTrafficByUser", ECpdsBase.parameters("userId", userId));
    }

    void upsertAiApiTraffic(final java.sql.Timestamp time, final String user, final long calls, final long errors,
            final long limited, final long duration) throws SQLException, IOException {
        final var values = new java.util.HashMap<String, Object>();
        values.put("user", user);
        values.put("time", time);
        values.put("calls", calls);
        values.put("errors", errors);
        values.put("limited", limited);
        values.put("duration", duration);
        _database.executeUpdate("ECpdsBase", "upsertAiApiTraffic", values);
    }

    DBResultSet getAllPortalTraffic() throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getAllPortalTraffic", java.util.Map.of());
    }

    DBResultSet getRecentPortalTrafficByUser(final String userId, final int hours) throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getRecentPortalTrafficByUser",
                ECpdsBase.parameters("userId", userId, "hours", hours));
    }

    DBResultSet getPortalTrafficByUser(final String userId) throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getPortalTrafficByUser", ECpdsBase.parameters("userId", userId));
    }

    void upsertPortalTraffic(final java.sql.Timestamp time, final String user, final int connections,
            final long denials, final long bytesIn, final long bytesOut, final long durationIn, final long durationOut)
            throws SQLException, IOException {
        final var values = new java.util.HashMap<String, Object>();
        values.put("user", user);
        values.put("time", time);
        values.put("connections", connections);
        values.put("denials", denials);
        values.put("bytesIn", bytesIn);
        values.put("bytesOut", bytesOut);
        values.put("durationIn", durationIn);
        values.put("durationOut", durationOut);
        _database.executeUpdate("ECpdsBase", "upsertPortalTraffic", values);
    }

    void upsertPortalBytesSnapshot(final java.sql.Timestamp minute, final String user, final long uploadBytes,
            final long downloadBytes) throws SQLException, IOException {
        _database.executeUpdate("ECpdsBase", "upsertPortalBytesSnapshot", ECpdsBase.parameters("user", user, "minute",
                minute, "uploadBytes", uploadBytes, "downloadBytes", downloadBytes));
    }

    DBResultSet getRecentPortalBytesSnapshots(final int retentionHours) throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getRecentPortalBytesSnapshots",
                ECpdsBase.parameters("retentionHours", retentionHours));
    }

    void deleteOldPortalBytesSnapshots(final int retentionHours) throws SQLException, IOException {
        _database.executeUpdate("ECpdsBase", "deleteOldPortalBytesSnapshots",
                ECpdsBase.parameters("retentionHours", retentionHours));
    }

    void upsertDestinationBytesSnapshot(final java.sql.Timestamp minute, final String destination,
            final long uploadBytes, final long downloadBytes) throws SQLException, IOException {
        _database.executeUpdate("ECpdsBase", "upsertDestinationBytesSnapshot", ECpdsBase.parameters("destination",
                destination, "minute", minute, "uploadBytes", uploadBytes, "downloadBytes", downloadBytes));
    }

    DBResultSet getRecentDestinationBytesSnapshots(final int retentionHours) throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getRecentDestinationBytesSnapshots",
                ECpdsBase.parameters("retentionHours", retentionHours));
    }

    void deleteOldDestinationBytesSnapshots(final int retentionHours) throws SQLException, IOException {
        _database.executeUpdate("ECpdsBase", "deleteOldDestinationBytesSnapshots",
                ECpdsBase.parameters("retentionHours", retentionHours));
    }

    void upsertMoverAvailabilitySnapshot(final java.sql.Timestamp minute, final String mover, final boolean available)
            throws SQLException, IOException {
        _database.executeUpdate("ECpdsBase", "upsertMoverAvailabilitySnapshot",
                ECpdsBase.parameters("mover", mover, "minute", minute, "available", (available ? 1 : 0)));
    }

    DBResultSet getMoverAvailabilitySnapshots(final String mover, final int retentionHours)
            throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getMoverAvailabilitySnapshots",
                ECpdsBase.parameters("mover", mover, "retentionHours", retentionHours));
    }

    void deleteOldMoverAvailabilitySnapshots(final int retentionHours) throws SQLException, IOException {
        _database.executeUpdate("ECpdsBase", "deleteOldMoverAvailabilitySnapshots",
                ECpdsBase.parameters("retentionHours", retentionHours));
    }

    /**
     * Gets the destination count per host (all hosts, single query).
     *
     * @return the DB result set
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getDestinationCountsByHost() throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getDestinationCountsByHost", java.util.Map.of());
    }

    /**
     * Gets all (host, destination) name pairs from the ASSOCIATION table ordered by host name and destination name.
     *
     * @return result set with columns HOS_NAME and DES_NAME
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getDestinationNamesByHost() throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getDestinationNamesByHost", java.util.Map.of());
    }

    /**
     * Gets the change log by key.
     *
     * @param <T>
     *            the generic type
     * @param paramKeyName
     *            the param key name
     * @param paramKeyValue
     *            the param key value
     * @param resultClass
     *            the result class
     *
     * @return the change log list
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getChangeLogByKey(final String paramKeyName, final String paramKeyValue,
            final Class<T> resultClass) throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getChangeLogByKey", resultClass,
                ECpdsBase.parameters("keyname", paramKeyName, "keyvalue", paramKeyValue));
    }

    /**
     * Gets the categories per url.
     *
     * @param <T>
     *            the generic type
     * @param paramId
     *            the param id
     * @param resultClass
     *            the result class
     *
     * @return the categories per url
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getCategoriesPerUrl(final String paramId, final Class<T> resultClass)
            throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getCategoriesPerUrl", resultClass,
                ECpdsBase.parameters("id", paramId));
    }

    /**
     * Gets the categories per user.
     *
     * @param <T>
     *            the generic type
     * @param paramId
     *            the param id
     * @param resultClass
     *            the result class
     *
     * @return the categories per user
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getCategoriesPerUser(final String paramId, final Class<T> resultClass)
            throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getCategoriesPerUser", resultClass,
                ECpdsBase.parameters("id", paramId));
    }

    /**
     * Gets the data files by meta data.
     *
     * @param paramName
     *            the param name
     * @param paramValue
     *            the param value
     * @param paramFromDate
     *            the param from date
     * @param paramToDate
     *            the param to date
     * @param paramSort
     *            the param sort
     * @param paramOrder
     *            the param order
     * @param paramStart
     *            the param start
     * @param paramLength
     *            the param length
     *
     * @return the data files by meta data
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getDataFilesByMetaData(final String paramName, final String paramValue, final String paramSearch,
            final java.sql.Timestamp paramFromDate, final java.sql.Timestamp paramToDate, final String paramSort,
            final String paramOrder, final int paramStart, final int paramLength) throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getDataFilesByMetaData",
                ECpdsBase.parameters("name", paramName, "value", paramValue, "search", paramSearch, "fromDate",
                        paramFromDate.getTime(), "toDate", paramToDate.getTime(), "sort",
                        validOption("getDataFilesByMetaData", "sort", paramSort), "order",
                        validOption("getDataFilesByMetaData", "order", paramOrder), "start", paramStart, "length",
                        paramLength));
    }

    /**
     * Gets the data transfer count and meta data by filter.
     *
     * @param paramDestination
     *            the param destination
     * @param paramCountBy
     *            the param count by
     * @param paramTarget
     *            the param target
     * @param paramStream
     *            the param stream
     * @param paramTime
     *            the param time
     * @param paramStatus
     *            the param status
     * @param paramFileName
     *            the param file name
     * @param paramSource
     *            the param source
     * @param paramTs
     *            the param ts
     * @param paramPriority
     *            the param priority
     * @param paramChecksum
     *            the param checksum
     * @param paramGroupBy
     *            the param group by
     * @param paramIdentity
     *            the param identity
     * @param paramSize
     *            the param size
     * @param paramReplicated
     *            the param replicated
     * @param paramAsap
     *            the param asap
     * @param paramEvent
     *            the param event
     * @param paramDeleted
     *            the param deleted
     * @param paramExpired
     *            the param expired
     * @param paramProxy
     *            the param proxy
     * @param paramMover
     *            the param mover
     * @param paramFrom
     *            the param from
     * @param paramTo
     *            the param to
     * @param paramPrivilegedUser
     *            the param privileged user
     * @param paramScheduledBefore
     *            the param scheduled before
     * @param requiresDataFile
     *            the requires data file
     *
     * @return the data transfer count and meta data by filter
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getDataTransferCountAndMetaDataByFilter(final String paramDestination, final String paramCountBy,
            final String paramTarget, final String paramStream, final String paramTime, final String paramStatus,
            final SQLBindings.Fragment paramFileName, final SQLBindings.Fragment paramSource,
            final SQLBindings.Fragment paramTs, final SQLBindings.Fragment paramPriority,
            final SQLBindings.Fragment paramChecksum, final SQLBindings.Fragment paramGroupBy,
            final SQLBindings.Fragment paramIdentity, final SQLBindings.Fragment paramSize,
            final SQLBindings.Fragment paramReplicated, final SQLBindings.Fragment paramAsap,
            final SQLBindings.Fragment paramEvent, final SQLBindings.Fragment paramDeleted,
            final SQLBindings.Fragment paramExpired, final SQLBindings.Fragment paramProxy,
            final SQLBindings.Fragment paramMover, final SQLBindings.Fragment paramMetadata,
            final java.sql.Timestamp paramFrom, final java.sql.Timestamp paramTo,
            final java.lang.String paramPrivilegedUser, final java.sql.Timestamp paramScheduledBefore,
            final boolean requiresDataFile) throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getDataTransferCountAndMetaDataByFilter",
                ECpdsBase.parameters("destination", paramDestination, "countBy",
                        validOption("getDataTransferCountAndMetaDataByFilter", "countBy", paramCountBy), "target",
                        paramTarget, "stream", paramStream, "time", paramTime, "status", paramStatus, "fileName",
                        paramFileName, "source", paramSource, "ts", paramTs, "priority", paramPriority, "checksum",
                        paramChecksum, "groupby", paramGroupBy, "identity", paramIdentity, "size", paramSize,
                        "replicated", paramReplicated, "asap", paramAsap, "event", paramEvent, "deleted", paramDeleted,
                        "expired", paramExpired, "proxy", paramProxy, "mover", paramMover, "metadata", paramMetadata,
                        "from", paramFrom.getTime(), "to", paramTo.getTime(), "privilegedUser",
                        privilegedUser(paramPrivilegedUser), "scheduledBefore", paramScheduledBefore.getTime(),
                        "datafile", (requiresDataFile ? "yes" : "no")));
    }

    /**
     * Gets the data transfer count destination and metadata value by metadata name.
     *
     * @param paramName
     *            the param name
     *
     * @return the data transfer count destination and metadata value by metadata name
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getDataTransferCountDestinationAndMetadataValueByMetadataName(final String paramName)
            throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getDataTransferCountDestinationAndMetadataValueByMetadataName",
                ECpdsBase.parameters("name", paramName));
    }

    /**
     * Gets the data transfer count not done by destination product and time on date.
     *
     * @param paramDestination
     *            the param destination
     * @param paramProduct
     *            the param product
     * @param paramTime
     *            the param time
     * @param paramLastPredicted
     *            the param last predicted
     * @param paramFromDate
     *            the param from date
     * @param paramToDate
     *            the param to date
     *
     * @return the data transfer count not done by destination product and time on date
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    int getDataTransferCountNotDoneByDestinationProductAndTimeOnDate(final String paramDestination,
            final String paramProduct, final String paramTime, final java.sql.Timestamp paramLastPredicted,
            final java.sql.Timestamp paramFromDate, final java.sql.Timestamp paramToDate)
            throws SQLException, IOException {
        return _database.executeCountAsInt("ECpdsBase", "getDataTransferCountNotDoneByDestinationProductAndTimeOnDate",
                ECpdsBase.parameters("destination", paramDestination, "product", paramProduct, "time", paramTime,
                        "lastPredicted", paramLastPredicted.getTime(), "fromDate", paramFromDate.getTime(), "toDate",
                        paramToDate.getTime()));
    }

    /**
     * Gets the data transfer not done on date.
     *
     * @param paramCurrentDate
     *            the param current date
     *
     * @return the data transfer not done on date
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getDataTransferNotDoneOnDate(final java.sql.Timestamp paramCurrentDate)
            throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getDataTransferNotDoneOnDate",
                ECpdsBase.parameters("currentDate", paramCurrentDate.getTime()));
    }

    /**
     * Gets the data transfers by data file.
     *
     * @param <T>
     *            the generic type
     * @param paramDatafile
     *            the param datafile
     * @param paramIncludeDeleted
     *            the param include deleted
     * @param resultClass
     *            the result class
     *
     * @return the data transfers by data file
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getDataTransfersByDataFile(final long paramDatafile,
            final boolean paramIncludeDeleted, final Class<T> resultClass) throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getDataTransfersByDataFile", resultClass, ECpdsBase
                .parameters("datafile", paramDatafile, "includeDeleted", (paramIncludeDeleted ? "true" : "false")));
    }

    /**
     * Gets the data transfers by destination.
     *
     * @param <T>
     *            the generic type
     * @param paramDestination
     *            the param destination
     * @param resultClass
     *            the result class
     *
     * @return the data transfers by destination
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getDataTransfersByDestination(final String paramDestination,
            final Class<T> resultClass) throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getDataTransfersByDestination", resultClass,
                ECpdsBase.parameters("destination", paramDestination));
    }

    /**
     * Gets the data transfers by destination and identity.
     *
     * @param <T>
     *            the generic type
     * @param paramDestination
     *            the param destination
     * @param paramIdentity
     *            the param identity
     * @param resultClass
     *            the result class
     *
     * @return the data transfers by destination and identity
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getDataTransfersByDestinationAndIdentity(final String paramDestination,
            final String paramIdentity, final Class<T> resultClass) throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getDataTransfersByDestinationAndIdentity", resultClass,
                ECpdsBase.parameters("destination", paramDestination, "identity", paramIdentity));
    }

    /**
     * Gets the dates by destination and target on date.
     *
     * @param paramDestination
     *            the param destination
     * @param order
     *            the order
     *
     * @return the dates by destination and target on date
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getDatesByDestinationAndTargetOnDate(final String paramDestination, final int order)
            throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getDatesByDestinationAndTargetOnDate",
                ECpdsBase.parameters("destination", paramDestination, "order",
                        validOption("getDatesByDestinationAndTargetOnDate", "order", order)));
    }

    /**
     * Gets the data transfers by destination and target on date (v2).
     *
     * @param paramDestination
     *            the param destination
     * @param target
     *            the target
     * @param paramFromDate
     *            the param from date
     * @param paramToDate
     *            the param to date
     * @param sort
     *            the sort (1=DAT_SIZE,2=DAT_TARGET,3=DAT_SCHEDULED_TIME)
     * @param order
     *            the order (Descending=2,Ascending=1)
     *
     * @return the data transfers by destination and target on date
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getDataTransfersByDestinationAndTargetOnDate2(final String paramDestination, final String target,
            final java.sql.Timestamp paramFromDate, final java.sql.Timestamp paramToDate, final int sort,
            final int order) throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getDataTransfersByDestinationAndTargetOnDate2",
                ECpdsBase.parameters("destination", paramDestination, "target", (target != null ? target : ""),
                        "fromDate", paramFromDate.getTime(), "toDate", paramToDate.getTime(), "sort",
                        validOption("getDataTransfersByDestinationAndTargetOnDate2", "sort", sort), "order",
                        portalOrder("getDataTransfersByDestinationAndTargetOnDate2", sort, order)));
    }

    /**
     * Gets the data transfers by destination and target on date.
     *
     * @param <T>
     *            the generic type
     * @param paramDestination
     *            the param destination
     * @param target
     *            the target
     * @param paramFromDate
     *            the param from date
     * @param paramToDate
     *            the param to date
     * @param resultClass
     *            the result class
     *
     * @return the data transfers by destination and target on date
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getDataTransfersByDestinationAndTargetOnDate(final String paramDestination,
            final String target, final java.sql.Timestamp paramFromDate, final java.sql.Timestamp paramToDate,
            final Class<T> resultClass) throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getDataTransfersByDestinationAndTargetOnDate", resultClass,
                ECpdsBase.parameters("destination", paramDestination, "target", (target != null ? target : ""),
                        "fromDate", paramFromDate.getTime(), "toDate", paramToDate.getTime()));
    }

    /**
     * Gets the data transfers by destination and target.
     *
     * @param <T>
     *            the generic type
     * @param paramDestination
     *            the param destination
     * @param target
     *            the target
     * @param runnable
     *            the runnable
     * @param resultClass
     *            the result class
     *
     * @return the data transfers by destination and target
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getDataTransfersByDestinationAndTarget(final String paramDestination,
            final String target, final boolean runnable, final Class<T> resultClass) throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getDataTransfersByDestinationAndTarget", resultClass,
                ECpdsBase.parameters("destination", paramDestination, "target", (target != null ? target : ""),
                        "runnable", (runnable ? "true" : "false")));
    }

    /**
     * Gets the data transfers by destination and target2.
     *
     * @param paramDestination
     *            the param destination
     * @param target
     *            the target
     * @param runnable
     *            the runnable
     * @param sort
     *            the sort
     * @param order
     *            the order
     * @param deep
     *            when not null, the files in a sub-directory (matching this LIKE pattern) are left out
     *
     * @return the data transfers by destination and target2
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getDataTransfersByDestinationAndTarget2(final String paramDestination, final String target,
            final boolean runnable, final int sort, final int order, final String deep)
            throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getDataTransfersByDestinationAndTarget2",
                ECpdsBase.parameters("destination", paramDestination, "target", (target != null ? target : ""),
                        "runnable", (runnable ? "true" : "false"), "sort",
                        validOption("getDataTransfersByDestinationAndTarget2", "sort", sort), "order",
                        portalOrder("getDataTransfersByDestinationAndTarget2", sort, order), "flat",
                        (deep != null ? "true" : "false"), "deep", (deep != null ? deep : ""), "irregular",
                        ECpdsBase.IRREGULAR_TARGETS));
    }

    /**
     * Gets the sub-directories directly below a path, with the most recent scheduled time of the runnable transfers
     * below each one.
     *
     * @param paramDestination
     *            the destination
     * @param target
     *            the LIKE pattern of the targets below the path
     * @param deep
     *            the LIKE pattern of the targets that are in a sub-directory
     * @param skip
     *            the position of the sub-directory name in the target (starting at 1)
     * @param paramCurrentTimeMillis
     *            the current time in milliseconds
     *
     * @return the sub-directories (DIR_NAME, DIR_TIME, DIR_ID)
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getDirectoriesByDestinationAndTarget(final String paramDestination, final String target,
            final String deep, final int skip, final long paramCurrentTimeMillis) throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getDirectoriesByDestinationAndTarget",
                ECpdsBase.parameters("destination", paramDestination, "target", target, "deep", deep, "irregular",
                        ECpdsBase.IRREGULAR_TARGETS, "skip", skip, "currentTimeMillis", paramCurrentTimeMillis));
    }

    /**
     * Gets the data transfers by destination and target on transmission date.
     *
     * @param <T>
     *            the generic type
     * @param paramDestination
     *            the param destination
     * @param target
     *            the target
     * @param paramFromDate
     *            the param from date
     * @param paramToDate
     *            the param to date
     * @param resultClass
     *            the result class
     *
     * @return the data transfers by destination and target on transmission date
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getDataTransfersByDestinationAndTargetOnTransmissionDate(
            final String paramDestination, final String target, final java.sql.Timestamp paramFromDate,
            final java.sql.Timestamp paramToDate, final Class<T> resultClass) throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getDataTransfersByDestinationAndTargetOnTransmissionDate",
                resultClass,
                ECpdsBase.parameters("destination", paramDestination, "target", (target != null ? target : ""),
                        "fromDate", paramFromDate.getTime(), "toDate", paramToDate.getTime()));
    }

    /**
     * Gets the data transfers by destination product and time on date.
     *
     * @param <T>
     *            the generic type
     * @param paramDestination
     *            the param destination
     * @param paramStream
     *            the param stream
     * @param paramTime
     *            the param time
     * @param paramFromDate
     *            the param from date
     * @param paramToDate
     *            the param to date
     * @param resultClass
     *            the result class
     *
     * @return the data transfers by destination product and time on date
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getDataTransfersByDestinationProductAndTimeOnDate(
            final String paramDestination, final String paramStream, final String paramTime,
            final java.sql.Timestamp paramFromDate, final java.sql.Timestamp paramToDate, final Class<T> resultClass)
            throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getDataTransfersByDestinationProductAndTimeOnDate", resultClass,
                ECpdsBase.parameters("destination", paramDestination, "stream", paramStream, "time", paramTime,
                        "fromDate", paramFromDate.getTime(), "toDate", paramToDate.getTime()));
    }

    /**
     * Gets the hosts with the provided criteria.
     *
     * @param paramLabel
     *            the param label
     * @param paramFilter
     *            the param filter
     * @param paramNetwork
     *            the param network
     * @param paramType
     *            the param type
     * @param paramId
     *            the param id
     * @param paramLogin
     *            the param login
     * @param paramNickname
     *            the param nickname
     * @param paramComment
     *            the param comment
     * @param paramOptions
     *            the param options
     * @param paramDir
     *            the param dir
     * @param paramHostname
     *            the param hostname
     * @param paramEnabled
     *            the param enabled
     * @param paramMethod
     *            the param method
     * @param paramEmail
     *            the param email
     * @param paramPassword
     *            the param password
     * @param paramSort
     *            the param sort
     * @param paramOrder
     *            the param order
     * @param paramStart
     *            the param start
     * @param paramLength
     *            the param length
     *
     * @return the hosts
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getFilteredHosts(final String paramLabel, final String paramFilter, final String paramNetwork,
            final String paramType, final SQLBindings.Fragment paramId, final SQLBindings.Fragment paramLogin,
            final SQLBindings.Fragment paramNickname, final SQLBindings.Fragment paramComment,
            final SQLBindings.Fragment paramOptions, final SQLBindings.Fragment paramDir,
            final SQLBindings.Fragment paramHostname, final SQLBindings.Fragment paramEnabled,
            final SQLBindings.Fragment paramMethod, final SQLBindings.Fragment paramEmail,
            final SQLBindings.Fragment paramPassword, final String paramSort, final String paramOrder,
            final int paramStart, final int paramLength) throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getFilteredHosts", ECpdsBase.parameters("label", paramLabel,
                "filter", paramFilter, "network", paramNetwork, "type", paramType, "id", paramId, "login", paramLogin,
                "nickname", paramNickname, "comment", paramComment, "options", paramOptions, "dir", paramDir,
                "hostname", paramHostname, "enabled", paramEnabled, "method", paramMethod, "email", paramEmail,
                "password", paramPassword, "sort", validOption("getFilteredHosts", "sort", paramSort), "order",
                validOption("getFilteredHosts", "order", paramOrder), "start", paramStart, "length", paramLength));
    }

    DBResultSet getHostsForMap(final String label, final String filter, final String network, final String type,
            final SQLBindings.Fragment id, final SQLBindings.Fragment login, final SQLBindings.Fragment nickname,
            final SQLBindings.Fragment comment, final SQLBindings.Fragment options, final SQLBindings.Fragment dir,
            final SQLBindings.Fragment hostname, final SQLBindings.Fragment enabled, final SQLBindings.Fragment method,
            final SQLBindings.Fragment email, final SQLBindings.Fragment password) throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getHostsForMap",
                ECpdsBase.parameters("label", label, "filter", filter, "network", network, "type", type, "id", id,
                        "login", login, "nickname", nickname, "comment", comment, "options", options, "dir", dir,
                        "hostname", hostname, "enabled", enabled, "method", method, "email", email, "password",
                        password));
    }

    /**
     * Gets the data transfers by filter.
     *
     * @param paramDestination
     *            the param destination
     * @param paramTarget
     *            the param target
     * @param paramStream
     *            the param stream
     * @param paramTime
     *            the param time
     * @param paramStatus
     *            the param status
     * @param paramPrivilegedUser
     *            the param privileged user
     * @param paramScheduledBefore
     *            the param scheduled before
     * @param paramFileName
     *            the param file name
     * @param paramSource
     *            the param source
     * @param paramTs
     *            the param ts
     * @param paramPriority
     *            the param priority
     * @param paramChecksum
     *            the param checksum
     * @param paramGroupBy
     *            the param group by
     * @param paramIdentity
     *            the param identity
     * @param paramSize
     *            the param size
     * @param paramReplicated
     *            the param replicated
     * @param paramAsap
     *            the param asap
     * @param paramEvent
     *            the param event
     * @param paramDeleted
     *            the param deleted
     * @param paramExpired
     *            the param expired
     * @param paramProxy
     *            the param proxy
     * @param paramFrom
     *            the param from
     * @param paramTo
     *            the param to
     *
     * @return the data transfers by filter
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getDataTransfersByFilter(final String paramDestination, final String paramTarget,
            final String paramStream, final String paramTime, final String paramStatus,
            final String paramPrivilegedUser, final java.sql.Timestamp paramScheduledBefore,
            final SQLBindings.Fragment paramFileName, final SQLBindings.Fragment paramSource,
            final SQLBindings.Fragment paramTs, final SQLBindings.Fragment paramPriority,
            final SQLBindings.Fragment paramChecksum, final SQLBindings.Fragment paramGroupBy,
            final SQLBindings.Fragment paramIdentity, final SQLBindings.Fragment paramSize,
            final SQLBindings.Fragment paramReplicated, final SQLBindings.Fragment paramAsap,
            final SQLBindings.Fragment paramEvent, final SQLBindings.Fragment paramDeleted,
            final SQLBindings.Fragment paramExpired, final SQLBindings.Fragment paramProxy,
            final SQLBindings.Fragment paramMover, final java.sql.Timestamp paramFrom, final java.sql.Timestamp paramTo)
            throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getDataTransfersByFilter",
                ECpdsBase.parameters("destination", paramDestination, "target", paramTarget, "stream", paramStream,
                        "time", paramTime, "status", paramStatus, "privilegedUser", privilegedUser(paramPrivilegedUser),
                        "scheduledBefore", paramScheduledBefore.getTime(), "fileName", paramFileName, "source",
                        paramSource, "ts", paramTs, "priority", paramPriority, "checksum", paramChecksum, "groupby",
                        paramGroupBy, "identity", paramIdentity, "size", paramSize, "replicated", paramReplicated,
                        "asap", paramAsap, "event", paramEvent, "deleted", paramDeleted, "expired", paramExpired,
                        "proxy", paramProxy, "mover", paramMover, "from", paramFrom.getTime(), "to",
                        paramTo.getTime()));
    }

    /**
     * Gets the sorted data transfers by filter.
     *
     * @param paramDestination
     *            the param destination
     * @param paramTarget
     *            the param target
     * @param paramStream
     *            the param stream
     * @param paramTime
     *            the param time
     * @param paramStatus
     *            the param status
     * @param paramPrivilegedUser
     *            the param privileged user
     * @param paramScheduledBefore
     *            the param scheduled before
     * @param paramFileName
     *            the param file name
     * @param paramSource
     *            the param source
     * @param paramTs
     *            the param ts
     * @param paramPriority
     *            the param priority
     * @param paramChecksum
     *            the param checksum
     * @param paramGroupBy
     *            the param group by
     * @param paramIdentity
     *            the param identity
     * @param paramSize
     *            the param size
     * @param paramReplicated
     *            the param replicated
     * @param paramAsap
     *            the param asap
     * @param paramEvent
     *            the param event
     * @param paramDeleted
     *            the param deleted
     * @param paramExpired
     *            the param expired
     * @param paramProxy
     *            the param proxy
     * @param paramMover
     *            the param mover
     * @param paramFrom
     *            the param from
     * @param paramTo
     *            the param to
     * @param paramSort
     *            the param sort
     * @param paramOrder
     *            the param order
     * @param paramStart
     *            the param start
     * @param paramLength
     *            the param length
     *
     * @return the sorted data transfers by filter
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getSortedDataTransfersByFilter(final String paramDestination, final String paramTarget,
            final String paramStream, final String paramTime, final String paramStatus,
            final String paramPrivilegedUser, final java.sql.Timestamp paramScheduledBefore,
            final SQLBindings.Fragment paramFileName, final SQLBindings.Fragment paramSource,
            final SQLBindings.Fragment paramTs, final SQLBindings.Fragment paramPriority,
            final SQLBindings.Fragment paramChecksum, final SQLBindings.Fragment paramGroupBy,
            final SQLBindings.Fragment paramIdentity, final SQLBindings.Fragment paramSize,
            final SQLBindings.Fragment paramReplicated, final SQLBindings.Fragment paramAsap,
            final SQLBindings.Fragment paramEvent, final SQLBindings.Fragment paramDeleted,
            final SQLBindings.Fragment paramExpired, final SQLBindings.Fragment paramProxy,
            final SQLBindings.Fragment paramMover, final SQLBindings.Fragment paramMetadata,
            final java.sql.Timestamp paramFrom, final java.sql.Timestamp paramTo, final String paramSort,
            final String paramOrder, final int paramStart, final int paramLength) throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getSortedDataTransfersByFilter",
                ECpdsBase.parameters("destination", paramDestination, "target", paramTarget, "stream", paramStream,
                        "time", paramTime, "status", paramStatus, "privilegedUser", privilegedUser(paramPrivilegedUser),
                        "scheduledBefore", paramScheduledBefore.getTime(), "fileName", paramFileName, "source",
                        paramSource, "ts", paramTs, "priority", paramPriority, "checksum", paramChecksum, "groupby",
                        paramGroupBy, "identity", paramIdentity, "size", paramSize, "replicated", paramReplicated,
                        "asap", paramAsap, "event", paramEvent, "deleted", paramDeleted, "expired", paramExpired,
                        "proxy", paramProxy, "mover", paramMover, "metadata", paramMetadata, "from",
                        paramFrom.getTime(), "to", paramTo.getTime(), "sort",
                        validOption("getSortedDataTransfersByFilter", "sort", paramSort), "order",
                        validOption("getSortedDataTransfersByFilter", "order", paramOrder), "start", paramStart,
                        "length", paramLength));
    }

    /**
     * Searches the data transfers listed for a destination by the metadata of their data files.
     *
     * @param paramDestination
     *            the destination
     * @param paramMetadata
     *            the rules on the metadata
     * @param paramFrom
     *            the start of the period (time base)
     * @param paramTo
     *            the end of the period (time base)
     * @param paramCurrentTimeMillis
     *            the current time
     * @param paramLimit
     *            the maximum number of rows
     *
     * @return the result set
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet searchDataTransfersByMetadata(final String paramDestination, final SQLBindings.Fragment paramMetadata,
            final java.sql.Timestamp paramFrom, final java.sql.Timestamp paramTo, final long paramCurrentTimeMillis,
            final int paramLimit) throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "searchDataTransfersByMetadata",
                ECpdsBase.parameters("destination", paramDestination, "metadata", paramMetadata, "from",
                        paramFrom.getTime(), "to", paramTo.getTime(), "currentTimeMillis", paramCurrentTimeMillis,
                        "limit", paramLimit));
    }

    /**
     * Gets the data transfers by host name.
     *
     * @param paramHost
     *            the param host
     * @param paramFrom
     *            the param from
     * @param paramTo
     *            the param to
     *
     * @return the data transfers by host name
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getDataTransfersByHostName(final String paramHost, final java.sql.Timestamp paramFrom,
            final java.sql.Timestamp paramTo) throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getDataTransfersByHostName",
                ECpdsBase.parameters("host", paramHost, "from", paramFrom.getTime(), "to", paramTo.getTime()));
    }

    /**
     * Gets the last data transfers by host name.
     *
     * @param paramHost
     *            the host name
     * @param paramLimit
     *            the maximum number of rows to return
     *
     * @return the result set
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getLastDataTransfersByHostName(final String paramHost, final int paramLimit)
            throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getLastDataTransfersByHostName",
                ECpdsBase.parameters("host", paramHost, "limit", paramLimit));
    }

    /**
     * Gets the destinations and hosts for type.
     *
     * @param type
     *            the type
     * @param paramLimit
     *            the param limit
     *
     * @return the destinations and hosts for type
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getDestinationsAndHostsForType(final String type, final int paramLimit)
            throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getDestinationsAndHostsForAcquisition",
                ECpdsBase.parameters("type", type, "limit", paramLimit));
    }

    /**
     * Gets the sorted data transfers by status on date.
     *
     * @param paramStatus
     *            the param status
     * @param paramFromDate
     *            the param from date
     * @param paramToDate
     *            the param to date
     * @param paramFileName
     *            the param file name
     * @param paramSource
     *            the param source
     * @param paramTs
     *            the param ts
     * @param paramPriority
     *            the param priority
     * @param paramChecksum
     *            the param checksum
     * @param paramGroupBy
     *            the param group by
     * @param paramIdentity
     *            the param identity
     * @param paramSize
     *            the param size
     * @param paramReplicated
     *            the param replicated
     * @param paramAsap
     *            the param asap
     * @param paramEvent
     *            the param event
     * @param paramDeleted
     *            the param deleted
     * @param paramExpired
     *            the param expired
     * @param paramProxy
     *            the param proxy
     * @param paramMover
     *            the param mover
     * @param paramType
     *            the param type
     * @param paramSort
     *            the param sort
     * @param paramOrder
     *            the param order
     * @param paramStart
     *            the param start
     * @param paramLength
     *            the param length
     * @param requiresDataFile
     *            the requires data file
     *
     * @return the sorted data transfers by status on date
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getSortedDataTransfersByStatusOnDate(final String paramStatus, final java.sql.Timestamp paramFromDate,
            final java.sql.Timestamp paramToDate, final SQLBindings.Fragment paramFileName,
            final SQLBindings.Fragment paramSource, final SQLBindings.Fragment paramTs,
            final SQLBindings.Fragment paramPriority, final SQLBindings.Fragment paramChecksum,
            final SQLBindings.Fragment paramGroupBy, final SQLBindings.Fragment paramIdentity,
            final SQLBindings.Fragment paramSize, final SQLBindings.Fragment paramReplicated,
            final SQLBindings.Fragment paramAsap, final SQLBindings.Fragment paramEvent,
            final SQLBindings.Fragment paramDeleted, final SQLBindings.Fragment paramExpired,
            final SQLBindings.Fragment paramProxy, final SQLBindings.Fragment paramMover, final String paramMethod,
            final String paramType, final String paramSort, final String paramOrder, final int paramStart,
            final int paramLength, final boolean requiresDataFile) throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getSortedDataTransfersByStatusOnDate",
                ECpdsBase.parameters("status", paramStatus, "fromDate", paramFromDate.getTime(), "toDate",
                        paramToDate.getTime(), "fileName", paramFileName, "source", paramSource, "ts", paramTs,
                        "priority", paramPriority, "checksum", paramChecksum, "groupby", paramGroupBy, "identity",
                        paramIdentity, "size", paramSize, "replicated", paramReplicated, "asap", paramAsap, "event",
                        paramEvent, "deleted", paramDeleted, "expired", paramExpired, "proxy", paramProxy, "mover",
                        paramMover, "method", paramMethod, "sort",
                        validOption("getSortedDataTransfersByStatusOnDate", "sort", paramSort), "order",
                        validOption("getSortedDataTransfersByStatusOnDate", "order", paramOrder), "start", paramStart,
                        "length", paramLength, "type", destinationTypes(paramType), "typeFilter",
                        String.valueOf(paramType), "datafile", (requiresDataFile ? "yes" : "no")));
    }

    /**
     * Gets the data transfers by transfer server.
     *
     * @param <T>
     *            the generic type
     * @param paramTransferServer
     *            the param transfer server
     * @param resultClass
     *            the result class
     *
     * @return the data transfers by transfer server
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getDataTransfersByTransferServer(final String paramTransferServer,
            final Class<T> resultClass) throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getDataTransfersByTransferServer", resultClass,
                ECpdsBase.parameters("transferServer", paramTransferServer));
    }

    /**
     * Gets the initial data transfer events.
     *
     * @param paramFromDate
     *            the param from date
     * @param paramToDate
     *            the param to date
     *
     * @return the initial data transfer events
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getInitialDataTransferEvents(final java.sql.Timestamp paramFromDate,
            final java.sql.Timestamp paramToDate) throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getDataTransfersOnDate",
                ECpdsBase.parameters("fromDate", paramFromDate.getTime(), "toDate", paramToDate.getTime()));
    }

    /**
     * Gets the initial product status events.
     *
     * @param <T>
     *            the generic type
     * @param resultClass
     *            the result class
     *
     * @return the initial product status events
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getInitialProductStatusEvents(final Class<T> resultClass)
            throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getLastUpdatedProductStatus", resultClass);
    }

    /**
     * Gets the data transfers per transfer server.
     *
     * @param paramServer
     *            the param server
     * @param paramFrom
     *            the param from
     * @param paramTo
     *            the param to
     *
     * @return the data transfers per transfer server
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getDataTransfersPerTransferServer(final String paramServer, final java.sql.Timestamp paramFrom,
            final java.sql.Timestamp paramTo) throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getDataTransfersPerTransferServer",
                ECpdsBase.parameters("server", paramServer, "from", paramFrom.getTime(), "to", paramTo.getTime()));
    }

    /**
     * Gets the destination aliases.
     *
     * @param <T>
     *            the generic type
     * @param paramDestination
     *            the param destination
     * @param paramMode
     *            the param mode
     * @param resultClass
     *            the result class
     *
     * @return the destination aliases
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getDestinationAliases(final String paramDestination,
            final String paramMode, final Class<T> resultClass) throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getDestinationAliases", resultClass,
                ECpdsBase.parameters("destination", paramDestination, "mode", optionalChoice(paramMode), "expected",
                        resultClass.getSimpleName()));
    }

    /**
     * Gets the destinations for incoming user.
     *
     * @param <T>
     *            the generic type
     * @param paramId
     *            the param id
     * @param resultClass
     *            the result class
     *
     * @return the destinations for incoming user
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getDestinationsForIncomingUser(final String paramId,
            final Class<T> resultClass) throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getDestinationsForIncomingUser", resultClass,
                ECpdsBase.parameters("id", paramId));
    }

    /**
     * Gets the destinations for incoming policy.
     *
     * @param <T>
     *            the generic type
     * @param paramId
     *            the param id
     * @param resultClass
     *            the result class
     *
     * @return the destinations for incoming user
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getDestinationsForIncomingPolicy(final String paramId,
            final Class<T> resultClass) throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getDestinationsForIncomingPolicy", resultClass,
                ECpdsBase.parameters("id", paramId));
    }

    /**
     * Gets the destinations by user policies.
     *
     * @param <T>
     *            the generic type
     * @param paramId
     *            the param id
     * @param resultClass
     *            the result class
     *
     * @return the destinations for incoming user
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getDestinationsByUserPolicies(final String paramId,
            final Class<T> resultClass) throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getDestinationsByUserPolicies", resultClass,
                ECpdsBase.parameters("id", paramId));
    }

    /**
     * Gets the incoming permissions for incoming user.
     *
     * @param <T>
     *            the generic type
     * @param paramId
     *            the param id
     * @param resultClass
     *            the result class
     *
     * @return the incoming permissions for incoming user
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getIncomingPermissionsForIncomingUser(final String paramId,
            final Class<T> resultClass) throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getIncomingPermissionsForIncomingUser", resultClass,
                ECpdsBase.parameters("id", paramId));
    }

    /**
     * Gets the destination ecuser.
     *
     * @param <T>
     *            the generic type
     * @param paramName
     *            the param name
     * @param resultClass
     *            the result class
     *
     * @return the destination ecuser
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getDestinationEcuser(final String paramName, final Class<T> resultClass)
            throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getDestinationEcuser", resultClass,
                ECpdsBase.parameters("name", paramName));
    }

    /**
     * Gets the destination incoming policies.
     *
     * @param <T>
     *            the generic type
     * @param paramName
     *            the param name
     * @param resultClass
     *            the result class
     *
     * @return the incoming policies
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getDestinationIncomingPolicy(final String paramName,
            final Class<T> resultClass) throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getDestinationIncomingPolicy", resultClass,
                ECpdsBase.parameters("name", paramName));
    }

    /**
     * Gets the incoming users for an incoming policy.
     *
     * @param <T>
     *            the generic type
     * @param paramName
     *            the param name
     * @param resultClass
     *            the result class
     *
     * @return the incoming users
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getIncomingUsersForIncomingPolicy(final String paramName,
            final Class<T> resultClass) throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getIncomingUsersForIncomingPolicy", resultClass,
                ECpdsBase.parameters("name", paramName));
    }

    /**
     * Gets the incoming users directly associated to a destination (via INCOMING_ASSOCIATION).
     *
     * @param <T>
     *            the generic type
     * @param paramName
     *            the destination name
     * @param resultClass
     *            the result class
     *
     * @return the incoming users
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getIncomingUsersForDestination(final String paramName,
            final Class<T> resultClass) throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getIncomingUsersForDestination", resultClass,
                ECpdsBase.parameters("name", paramName));
    }

    <T extends DataBaseObject> DBIterator<T> getPortalSubscriberByToken(final Class<T> resultClass, final String token)
            throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getPortalSubscriberByToken", resultClass,
                ECpdsBase.parameters("token", token));
    }

    <T extends DataBaseObject> DBIterator<T> getPortalSubscribersByIncomingUser(final Class<T> resultClass,
            final String inuId) throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getPortalSubscribersByIncomingUser", resultClass,
                ECpdsBase.parameters("inuId", inuId));
    }

    <T extends DataBaseObject> DBIterator<T> getPortalSubscriberByEmailAndUser(final Class<T> resultClass,
            final String email, final String inuId) throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getPortalSubscriberByEmailAndUser", resultClass,
                ECpdsBase.parameters("email", email, "inuId", inuId));
    }

    /**
     * Gets the incoming policies for an incoming user.
     *
     * @param <T>
     *            the generic type
     * @param paramName
     *            the param name
     * @param resultClass
     *            the result class
     *
     * @return the incoming policies
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getIncomingPoliciesForIncomingUser(final String paramName,
            final Class<T> resultClass) throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getIncomingPoliciesForIncomingUser", resultClass,
                ECpdsBase.parameters("name", paramName));
    }

    /**
     * Gets the destination exts.
     *
     * @return the destination exts
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getDestinationExts() throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getDestinationExts");
    }

    /**
     * Gets the destination names and comments sorted by name.
     *
     * @return the destination names and comments sorted by names
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getDestinationNamesAndComments() throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getDestinationNamesAndComments");
    }

    /**
     * Gets the bad data transfers count.
     *
     * @return the bad data transfers count
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getBadDataTransfersCount() throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getBadDataTransfersCount");
    }

    /**
     * Gets the destination host.
     *
     * @param <T>
     *            the generic type
     * @param paramDestination
     *            the param destination
     * @param resultClass
     *            the result class
     *
     * @return the destination host
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getDestinationHost(final String paramDestination,
            final Class<T> resultClass) throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getDestinationHost", resultClass,
                ECpdsBase.parameters("destination", paramDestination));
    }

    /**
     * Gets the destinations.
     *
     * @param <T>
     *            the generic type
     * @param paramName
     *            the param name
     * @param resultClass
     *            the result class
     *
     * @return the destinations
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getDestinations(final String paramName, final Class<T> resultClass)
            throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getDestinations", resultClass,
                ECpdsBase.parameters("name", paramName));
    }

    /**
     * Gets the destinations.
     *
     * @param <T>
     *            the generic type
     * @param paramMonitored
     *            only for monitored destinations?
     * @param resultClass
     *            the result class
     *
     * @return the destinations
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getDestinationArray(final boolean paramMonitored,
            final Class<T> resultClass) throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getDestinationArray", resultClass,
                ECpdsBase.parameters("monitored", (paramMonitored ? "true" : "false")));
    }

    /**
     * Gets the destinations by country.
     *
     * @param <T>
     *            the generic type
     * @param paramName
     *            the param name
     * @param resultClass
     *            the result class
     *
     * @return the destinations by country
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getDestinationsByCountry(final String paramName,
            final Class<T> resultClass) throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getDestinationsByCountry", resultClass,
                ECpdsBase.parameters("name", paramName));
    }

    /**
     * Gets the destinations by user.
     *
     * @param <T>
     *            the generic type
     * @param paramUid
     *            the param uid
     * @param paramName
     *            the param name
     * @param paramComment
     *            the param comment
     * @param paramCountry
     *            the param country
     * @param paramOptions
     *            the param options
     * @param paramEnabled
     *            the param enabled
     * @param paramMonitor
     *            the param monitor
     * @param paramBackup
     *            the param backup
     * @param paramFromToAliases
     *            the from to aliases
     * @param paramAsc
     *            the param asc
     * @param paramStatus
     *            the param status
     * @param paramType
     *            the param type
     * @param paramFilter
     *            the param filter
     * @param resultClass
     *            the result class
     *
     * @return the destinations by user
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getDestinationsByUser(final String paramUid,
            final SQLBindings.Fragment paramName, final SQLBindings.Fragment paramComment,
            final SQLBindings.Fragment paramCountry, final SQLBindings.Fragment paramOptions,
            final SQLBindings.Fragment paramEnabled, final SQLBindings.Fragment paramMonitor,
            final SQLBindings.Fragment paramBackup, final SQLBindings.Fragment paramForceProxy,
            final String paramFromToAliases, final int paramOrderColumn, final boolean paramAscending,
            final int paramStart, final int paramLength, final String paramStatus, final String paramType,
            final String paramFilter, final Class<T> resultClass) throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getDestinationsByUser", resultClass,
                ECpdsBase.parameters("uid", paramUid, "name", paramName, "comment", paramComment, "country",
                        paramCountry, "options", paramOptions, "enabled", paramEnabled, "monitor", paramMonitor,
                        "backup", paramBackup, "forceProxy", paramForceProxy, "fromToAliases",
                        optionalChoice(paramFromToAliases), "orderColumn",
                        validOption("getDestinationsByUser", "orderColumn", paramOrderColumn), "ascending",
                        paramAscending, "start", paramStart, "length", paramLength, "status", paramStatus, "type",
                        destinationTypes(paramType), "typeFilter", String.valueOf(paramType), "filter", paramFilter));
    }

    /**
     * Gets the destination count by user with filters.
     *
     * @param paramUid
     *            the uid
     * @param paramName
     *            the name filter (fuzzy)
     * @param paramComment
     *            the comment filter (fuzzy)
     * @param paramCountry
     *            the country filter (fuzzy)
     * @param paramOptions
     *            the options filter (fuzzy)
     * @param paramEnabled
     *            the enabled filter
     * @param paramMonitor
     *            the monitor filter
     * @param paramBackup
     *            the backup filter
     * @param paramForceProxy
     *            the forceProxy filter
     * @param paramFromToAliases
     *            the from/to aliases filter
     * @param paramStatus
     *            the status filter
     * @param paramType
     *            the type filter
     * @param paramFilter
     *            the filter name filter
     *
     * @return the total number of matching destinations
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    int getDestinationsByUserCount(final String paramUid, final SQLBindings.Fragment paramName,
            final SQLBindings.Fragment paramComment, final SQLBindings.Fragment paramCountry,
            final SQLBindings.Fragment paramOptions, final SQLBindings.Fragment paramEnabled,
            final SQLBindings.Fragment paramMonitor, final SQLBindings.Fragment paramBackup,
            final SQLBindings.Fragment paramForceProxy, final String paramFromToAliases, final String paramStatus,
            final String paramType, final String paramFilter) throws SQLException, IOException {
        return _database.executeCountAsInt("ECpdsBase", "getDestinationsByUserCount",
                ECpdsBase.parameters("uid", paramUid, "name", paramName, "comment", paramComment, "country",
                        paramCountry, "options", paramOptions, "enabled", paramEnabled, "monitor", paramMonitor,
                        "backup", paramBackup, "forceProxy", paramForceProxy, "fromToAliases",
                        optionalChoice(paramFromToAliases), "status", paramStatus, "type", destinationTypes(paramType),
                        "typeFilter", String.valueOf(paramType), "filter", paramFilter));
    }

    /**
     * Gets the authorized destinations.
     *
     * @param user
     *            the user
     *
     * @return the authorized destinations
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getAuthorizedDestinations(final String user) throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getAuthorisedDestinations", ECpdsBase.parameters("user", user));
    }

    /**
     * Gets the destination names that have at least one active proxy host assigned.
     *
     * @return a result set with one DES_NAME column per matching destination
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getDestinationNamesWithProxyHosts() throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getDestinationNamesWithProxyHosts");
    }

    /**
     * Gets the authorized hosts.
     *
     * @param user
     *            the user
     *
     * @return the authorized hosts
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getAuthorizedHosts(final String user) throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getAuthorisedHosts", ECpdsBase.parameters("user", user));
    }

    /**
     * Gets all (host, destination) pairs the user is authorised to access, in a single combined query.
     *
     * @param user
     *            the web user id
     *
     * @return result set with columns HOS_NAME and DES_NAME
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getAuthorizedHostsAndDestinations(final String user) throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getAuthorisedHostsAndDestinations",
                ECpdsBase.parameters("user", user));
    }

    /**
     * Gets the destinations by host name.
     *
     * @param <T>
     *            the generic type
     * @param paramHost
     *            the param host
     * @param resultClass
     *            the result class
     *
     * @return the destinations by host name
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getDestinationsByHostName(final String paramHost,
            final Class<T> resultClass) throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getDestinationsByHostName", resultClass,
                ECpdsBase.parameters("host", paramHost));
    }

    /**
     * Gets the EC user count.
     *
     * @return the EC user count
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    int getECUserCount() throws SQLException, IOException {
        return _database.executeCountAsInt("ECpdsBase", "getECUserCount");
    }

    /**
     * Gets the EC user events.
     *
     * @param paramUser
     *            the param user
     * @param paramDate
     *            the param date
     * @param paramSearch
     *            the param search
     * @param paramSort
     *            the param sort
     * @param paramOrder
     *            the param order
     * @param paramStart
     *            the param start
     * @param paramEnd
     *            the param length
     * @param paramLength
     *            the param length
     *
     * @return the EC user events
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getECUserEvents(final String paramUser, final java.sql.Date paramDate, final String paramSearch,
            final String paramSort, final String paramOrder, final int paramStart, final int paramEnd,
            final int paramLength) throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getECUserEvents",
                ECpdsBase.parameters("user", paramUser, "date", paramDate, "search", paramSearch, "sort",
                        validOption("getECUserEvents", "sort", paramSort), "order",
                        validOption("getECUserEvents", "order", paramOrder), "start", paramStart, "end", paramEnd,
                        "length", paramLength));
    }

    /**
     * Gets the API events of a time window, filtered, sorted and paged by the database.
     *
     * @param paramClient
     *            the API client to show (null or blank for all)
     * @param paramFromDate
     *            the start of the window
     * @param paramToDate
     *            the end of the window
     * @param paramSearch
     *            the text to look for in client, service, host and message (null or blank for none)
     * @param paramOrderBy
     *            the column (0 date, 1 client, 2 service, 3 host) and direction (A or D)
     * @param paramStart
     *            the first row
     * @param paramLength
     *            the number of rows
     *
     * @return the result set
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getApiEvents(final String paramClient, final java.sql.Timestamp paramFromDate,
            final java.sql.Timestamp paramToDate, final String paramSearch, final String paramOrderBy,
            final int paramStart, final int paramLength) throws SQLException, IOException {
        final var withClient = paramClient != null && !paramClient.isBlank();
        final var withSearch = paramSearch != null && !paramSearch.isBlank();
        return _database.executeSelect("ECpdsBase", "getApiEvents",
                ECpdsBase.parameters("withClient", withClient ? "1" : "0", "client", withClient ? paramClient : "",
                        "fromDate", paramFromDate.getTime(), "toDate", paramToDate.getTime(), "withSearch",
                        withSearch ? "1" : "0", "search", withSearch ? paramSearch : "", "orderBy",
                        validOption("getApiEvents", "orderBy", paramOrderBy), "start", paramStart, "length",
                        paramLength));
    }

    /**
     * Gets the incoming history list.
     *
     * @param paramUser
     *            the param user
     * @param paramFromDate
     *            the param from date
     * @param paramToDate
     *            the param to date
     * @param paramSearch
     *            the param search
     * @param paramSort
     *            the param sort
     * @param paramOrder
     *            the param order
     * @param paramStart
     *            the param start
     * @param paramEnd
     *            the param length
     * @param paramLength
     *            the param length
     *
     * @return the incoming history list
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getIncomingHistory(final String paramUser, final java.sql.Timestamp paramFromDate,
            final java.sql.Timestamp paramToDate, final String paramSearch, final String paramSort,
            final String paramOrder, final int paramStart, final int paramEnd, final int paramLength)
            throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getIncomingHistory",
                ECpdsBase.parameters("user", paramUser, "fromDate", paramFromDate.getTime(), "toDate",
                        paramToDate.getTime(), "search", paramSearch, "sort",
                        validOption("getIncomingHistory", "sort", paramSort), "order",
                        validOption("getIncomingHistory", "order", paramOrder), "start", paramStart, "end", paramEnd,
                        "length", paramLength));
    }

    /**
     * Gets the expired data files.
     *
     * @param paramLimit
     *            the param limit
     *
     * @return the expired data files
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getExpiredDataFiles(final int paramLimit) throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getExpiredDataFiles", ECpdsBase.parameters("limit", paramLimit));
    }

    /**
     * Gets the data files to filter.
     *
     * @param paramLimit
     *            the param limit
     *
     * @return the data files to filter
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getDataFilesToFilter(final int paramLimit) throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getDataFilesToFilter", ECpdsBase.parameters("limit", paramLimit));
    }

    /**
     * Gets the publications to process.
     *
     * @param paramLimit
     *            the param limit
     *
     * @return the publications to process
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getPublicationsToProcess(final int paramLimit) throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getPublicationsToProcess",
                ECpdsBase.parameters("limit", paramLimit));
    }

    /**
     * Gets the data transfers to replicate.
     *
     * @param <T>
     *            the generic type
     * @param paramLimit
     *            the param limit
     * @param resultClass
     *            the result class
     *
     * @return the data transfers to replicate
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getDataTransfersToReplicate(final int paramLimit,
            final ECpdsBase.ReplicationCursor cursor, final Class<T> resultClass) throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getDataTransfersToReplicate", resultClass,
                ECpdsBase.parameters("limit", paramLimit, "afterId", cursor.id(), "afterHeld", cursor.held(),
                        "afterPriority", cursor.priority(), "afterQueued", cursor.queued()));
    }

    /**
     * Gets the data transfers to backup.
     *
     * @param <T>
     *            the generic type
     * @param paramLimit
     *            the param limit
     * @param resultClass
     *            the result class
     *
     * @return the data transfers to backup
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getDataTransfersToBackup(final int paramLimit, final Class<T> resultClass)
            throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getDataTransfersToBackup", resultClass,
                ECpdsBase.parameters("limit", paramLimit));
    }

    /**
     * Gets the data transfers to proxy.
     *
     * @param <T>
     *            the generic type
     * @param paramLimit
     *            the param limit
     * @param resultClass
     *            the result class
     *
     * @return the data transfers to proxy
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getDataTransfersToProxy(final int paramLimit, final Class<T> resultClass)
            throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getDataTransfersToProxy", resultClass,
                ECpdsBase.parameters("limit", paramLimit));
    }

    /**
     * Gets the acquisition data transfers to download.
     *
     * @param <T>
     *            the generic type
     * @param paramLimit
     *            the param limit
     * @param resultClass
     *            the result class
     *
     * @return the acquisition data transfers to download
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getAcquisitionDataTransfersToDownload(final int paramLimit,
            final Class<T> resultClass) throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getAcquisitionDataTransfersToDownload", resultClass,
                ECpdsBase.parameters("limit", paramLimit));
    }

    /**
     * Gets the dissemination data transfers to download.
     *
     * @param <T>
     *            the generic type
     * @param paramLimit
     *            the param limit
     * @param resultClass
     *            the result class
     *
     * @return the dissemination data transfers to download
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getDisseminationDataTransfersToDownload(final int paramLimit,
            final Class<T> resultClass) throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getDisseminationDataTransfersToDownload", resultClass,
                ECpdsBase.parameters("limit", paramLimit));
    }

    /**
     * Gets the hosts by transfer method id.
     *
     * @param <T>
     *            the generic type
     * @param paramMethod
     *            the param method
     * @param resultClass
     *            the result class
     *
     * @return the hosts by transfer method id
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getHostsByTransferMethodId(final String paramMethod,
            final Class<T> resultClass) throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getHostsByTransferMethodId", resultClass,
                ECpdsBase.parameters("method", paramMethod));
    }

    /**
     * Gets the hosts to check.
     *
     * @param <T>
     *            the generic type
     * @param resultClass
     *            the result class
     *
     * @return the hosts to check
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getHostsToCheck(final Class<T> resultClass)
            throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getHostsToCheck", resultClass);
    }

    /**
     * Gets the interrupted transfers.
     *
     * @param <T>
     *            the generic type
     * @param resultClass
     *            the result class
     *
     * @return the interrupted transfers
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getInterruptedTransfers(final Class<T> resultClass)
            throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getInterruptedTransfers", resultClass);
    }

    /**
     * Gets the interrupted transfers per destination.
     *
     * @param <T>
     *            the generic type
     * @param paramDestination
     *            the param destination
     * @param resultClass
     *            the result class
     *
     * @return the interrupted transfers per destination
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getInterruptedTransfersPerDestination(final String paramDestination,
            final Class<T> resultClass) throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getInterruptedTransfersPerDestination", resultClass,
                ECpdsBase.parameters("destination", paramDestination));
    }

    /**
     * Gets the meta data by attribute.
     *
     * @param paramAttribute
     *            the param attribute
     *
     * @return the meta data by attribute
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getMetaDataByAttribute(final String paramAttribute) throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getMetaDataByAttribute",
                ECpdsBase.parameters("attribute", paramAttribute));
    }

    /**
     * Gets the meta data by data file.
     *
     * @param <T>
     *            the generic type
     * @param paramDatafile
     *            the param datafile
     * @param resultClass
     *            the result class
     *
     * @return the meta data by data file
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getMetaDataByDataFile(final long paramDatafile, final Class<T> resultClass)
            throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getMetaDataByDataFile", resultClass,
                ECpdsBase.parameters("datafile", paramDatafile));
    }

    /**
     * Gets the pending data transfers.
     *
     * @param paramDestination
     *            the param destination
     * @param paramBefore
     *            the param before
     * @param paramLimit
     *            the param limit
     *
     * @return the pending data transfers
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getPendingDataTransfers(final String paramDestination, final java.sql.Timestamp paramBefore,
            final int paramLimit) throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getPendingDataTransfers", ECpdsBase.parameters("destination",
                paramDestination, "before", paramBefore.getTime(), "limit", paramLimit));
    }

    /**
     * Gets the data files by group by.
     *
     * @return the data files by group by
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getDataFilesByGroupBy() throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getDataFilesByGroupBy");
    }

    /**
     * Gets the failed data transfers by group by.
     *
     * @param paramGroupBy
     *            the group by identifier
     *
     * @return the failed data transfers by group by
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getFailedDataTransfersByGroupBy(final String paramGroupBy) throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getFailedDataTransfersByGroupBy",
                ECpdsBase.parameters("groupBy", paramGroupBy));
    }

    /**
     * Gets the retrying data transfers by group by (transfers in RETR/WAIT status that have already been attempted at
     * least once).
     *
     * @param paramGroupBy
     *            the group by identifier
     *
     * @return the retrying data transfers by group by
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getRetryingDataTransfersByGroupBy(final String paramGroupBy) throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getRetryingDataTransfersByGroupBy",
                ECpdsBase.parameters("groupBy", paramGroupBy));
    }

    /**
     * Gets the product status.
     *
     * @param paramStream
     *            the param stream
     * @param paramTime
     *            the param time
     * @param paramType
     *            the param type
     * @param paramStep
     *            the param step
     * @param paramLimit
     *            the param limit
     *
     * @return the product status
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getProductStatus(final String paramStream, final String paramTime, final String paramType,
            final long paramStep, final int paramLimit) throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getProductStatus", ECpdsBase.parameters("stream", paramStream,
                "time", paramTime, "type", paramType, "step", paramStep, "limit", paramLimit));
    }

    /**
     * Gets the scheduled data transfer.
     *
     * @param <T>
     *            the generic type
     * @param paramUniqueKey
     *            the param unique key
     * @param paramDestination
     *            the param destination
     * @param resultClass
     *            the result class
     *
     * @return the scheduled data transfer
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getScheduledDataTransfer(final String paramUniqueKey,
            final String paramDestination, final Class<T> resultClass) throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getScheduledDataTransfer", resultClass,
                ECpdsBase.parameters("uniqueKey", paramUniqueKey, "destination", paramDestination));
    }

    /**
     * Gets the transfer history per data transfer.
     *
     * @param paramId
     *            the param id
     *
     * @return the transfer history per data transfer
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getTransferHistoryPerDataTransfer(final long paramId) throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getTransferHistoryPerDataTransfer",
                ECpdsBase.parameters("id", paramId));
    }

    /**
     * Gets the sorted transfer history per data transfer.
     *
     * @param paramId
     *            the param id
     * @param paramAfterScheduleTime
     *            the param after schedule time
     * @param paramSort
     *            the param sort
     * @param paramOrder
     *            the param order
     * @param paramStart
     *            the param start
     * @param paramLength
     *            the param length
     *
     * @return the sorted transfer history per data transfer
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getSortedTransferHistoryPerDataTransfer(final long paramId, final boolean paramAfterScheduleTime,
            final String paramSort, final String paramOrder, final int paramStart, final int paramLength)
            throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getSortedTransferHistoryPerDataTransfer",
                ECpdsBase.parameters("id", paramId, "afterScheduleTime", paramAfterScheduleTime, "sort",
                        validOption("getSortedTransferHistoryPerDataTransfer", "sort", paramSort), "order",
                        validOption("getSortedTransferHistoryPerDataTransfer", "order", paramOrder), "start",
                        paramStart, "length", paramLength));
    }

    /**
     * Gets the sorted transfer history per destination on history date.
     *
     * @param paramDestination
     *            the param destination
     * @param paramFromDate
     *            the param from date
     * @param paramToDate
     *            the param to date
     * @param paramSort
     *            the param sort
     * @param paramOrder
     *            the param order
     * @param paramStart
     *            the param start
     * @param paramLength
     *            the param length
     *
     * @return the sorted transfer history per destination on history date
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getSortedTransferHistoryPerDestinationOnHistoryDate(final String paramDestination,
            final java.sql.Timestamp paramFromDate, final java.sql.Timestamp paramToDate,
            final boolean paramAfterScheduleTime, final String paramSort, final String paramOrder, final int paramStart,
            final int paramLength) throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getSortedTransferHistoryPerDestinationOnHistoryDate",
                ECpdsBase.parameters("destination", paramDestination, "fromDate", paramFromDate.getTime(), "toDate",
                        paramToDate.getTime(), "afterScheduleTime", paramAfterScheduleTime, "sort",
                        validOption("getSortedTransferHistoryPerDestinationOnHistoryDate", "sort", paramSort), "order",
                        validOption("getSortedTransferHistoryPerDestinationOnHistoryDate", "order", paramOrder),
                        "start", paramStart, "length", paramLength));
    }

    /**
     * Gets the sorted transfer history per destination on product date.
     *
     * @param paramDestination
     *            the param destination
     * @param paramFromDate
     *            the param from date
     * @param paramToDate
     *            the param to date
     * @param paramSort
     *            the param sort
     * @param paramOrder
     *            the param order
     * @param paramStart
     *            the param start
     * @param paramLength
     *            the param length
     *
     * @return the sorted transfer history per destination on product date
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getSortedTransferHistoryPerDestinationOnProductDate(final String paramDestination,
            final java.sql.Timestamp paramFromDate, final java.sql.Timestamp paramToDate,
            final boolean paramAfterScheduleTime, final String paramSort, final String paramOrder, final int paramStart,
            final int paramLength) throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getSortedTransferHistoryPerDestinationOnProductDate",
                ECpdsBase.parameters("destination", paramDestination, "fromDate", paramFromDate.getTime(), "toDate",
                        paramToDate.getTime(), "afterScheduleTime", paramAfterScheduleTime, "sort",
                        validOption("getSortedTransferHistoryPerDestinationOnProductDate", "sort", paramSort), "order",
                        validOption("getSortedTransferHistoryPerDestinationOnProductDate", "order", paramOrder),
                        "start", paramStart, "length", paramLength));
    }

    /**
     * Gets the transfer methods by ectrans module name.
     *
     * @param <T>
     *            the generic type
     * @param paramModule
     *            the param module
     * @param resultClass
     *            the result class
     *
     * @return the transfer methods by ectrans module name
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getTransferMethodsByEcTransModuleName(final String paramModule,
            final Class<T> resultClass) throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getTransferMethodsByEcTransModuleName", resultClass,
                ECpdsBase.parameters("module", paramModule));
    }

    /**
     * Gets the transfer servers.
     *
     * @param <T>
     *            the generic type
     * @param paramGroup
     *            the param group
     * @param resultClass
     *            the result class
     *
     * @return the transfer servers
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getTransferServers(final String paramGroup, final Class<T> resultClass)
            throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getTransferServers", resultClass,
                ECpdsBase.parameters("group", paramGroup));
    }

    /**
     * Gets the transfer servers by data file id.
     *
     * @param <T>
     *            the generic type
     * @param paramDataFileId
     *            the param data file id
     * @param resultClass
     *            the result class
     *
     * @return the transfer servers by data file id
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getTransferServersByDataFileId(final long paramDataFileId,
            final Class<T> resultClass) throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getTransferServersByDataFileId", resultClass,
                ECpdsBase.parameters("dataFileId", paramDataFileId));
    }

    /**
     * Gets the rates.
     *
     * @param paramFromDate
     *            the param from date
     * @param paramToDate
     *            the param to date
     * @param paramCaller
     *            the param caller
     * @param paramSourceHost
     *            the param source host
     *
     * @return the rates
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getRates(final java.sql.Timestamp paramFromDate, final java.sql.Timestamp paramToDate,
            final String paramCaller, final String paramSourceHost) throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getRates",
                ECpdsBase.parameters("fromDate", paramFromDate.getTime(), "toDate", paramToDate.getTime(), "caller",
                        paramCaller, "sourceHost", paramSourceHost));
    }

    /**
     * Gets the rates per transfer server.
     *
     * @param paramFromDate
     *            the param from date
     * @param paramToDate
     *            the param to date
     * @param paramCaller
     *            the param caller
     * @param paramSourceHost
     *            the param source host
     *
     * @return the rates per transfer server
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getRatesPerTransferServer(final java.sql.Timestamp paramFromDate, final java.sql.Timestamp paramToDate,
            final String paramCaller, final String paramSourceHost) throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getRatesPerTransferServer",
                ECpdsBase.parameters("fromDate", paramFromDate.getTime(), "toDate", paramToDate.getTime(), "caller",
                        paramCaller, "sourceHost", paramSourceHost));
    }

    /**
     * Gets the rates per file system.
     *
     * @param paramFromDate
     *            the param from date
     * @param paramToDate
     *            the param to date
     * @param paramTransferServerName
     *            the param transfer server name
     * @param paramCaller
     *            the param caller
     * @param paramSourceHost
     *            the param source host
     *
     * @return the rates per file system
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getRatesPerFileSystem(final java.sql.Timestamp paramFromDate, final java.sql.Timestamp paramToDate,
            final String paramTransferServerName, final String paramCaller, final String paramSourceHost)
            throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getRatesPerFileSystem",
                ECpdsBase.parameters("fromDate", paramFromDate.getTime(), "toDate", paramToDate.getTime(),
                        "transferServer", paramTransferServerName, "caller", paramCaller, "sourceHost",
                        paramSourceHost));
    }

    /**
     * Gets the urls per category.
     *
     * @param paramId
     *            the param id
     *
     * @return the urls per category
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getUrlsPerCategory(final String paramId) throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getUrlsPerCategory", ECpdsBase.parameters("id", paramId));
    }

    /**
     * Purge data base.
     *
     * @param paramCurrentTime
     *            the param current time
     * @param paramPurgeDate
     *            the param purge date
     * @param paramPurgeTime
     *            the param purge time
     *
     * @return the int
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    int purgeDataBase(final java.sql.Timestamp paramCurrentTime, final java.sql.Date paramPurgeDate,
            final java.sql.Time paramPurgeTime) throws SQLException, IOException {
        return _database.executeUpdate("ECpdsBase", "purgeDataBase", ECpdsBase.parameters("currentTime",
                paramCurrentTime.getTime(), "purgeDate", paramPurgeDate, "purgeTime", paramPurgeTime));
    }

    /**
     * Reschedule all data transfers belonging to a specific group to the current time.
     *
     * @param paramGroupBy
     *            the param group by
     *
     * @return the int
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    int resetDataTransferSchedulesByGroup(final String paramGroupBy) throws SQLException, IOException {
        return _database.executeUpdate("ECpdsBase", "resetDataTransferSchedulesByGroup",
                ECpdsBase.parameters("groupBy", paramGroupBy));
    }

    /**
     * Purge data file.
     *
     * @param paramDataFileId
     *            the DataFile Id
     *
     * @return the int
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    int purgeDataFile(final long paramDataFileId) throws SQLException, IOException {
        return _database.executeUpdate("ECpdsBase", "purgeDataFile",
                ECpdsBase.parameters("dataFileId", paramDataFileId));
    }

    /**
     * Removes the destination.
     *
     * @param paramDestinationName
     *            the param destination name
     * @param remove
     *            the remove
     *
     * @return the int
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    int removeDestination(final String paramDestinationName, final boolean remove) throws SQLException, IOException {
        return _database.executeUpdate("ECpdsBase", "removeDestination",
                ECpdsBase.parameters("destinationName", paramDestinationName, "remove", (remove ? "true" : "false")));
    }

    /**
     * Detaches the host from the large history tables, in chunks (one transaction for each chunk).
     *
     * @param paramHostName
     *            the host name
     *
     * @return the int
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    int detachHost(final String paramHostName) throws SQLException, IOException {
        return _database.executeUpdate("ECpdsBase", "detachHost", ECpdsBase.parameters("hostName", paramHostName));
    }

    /**
     * Removes the transfer group (nullifies dependent references before deletion).
     *
     * @param paramGroupName
     *            the transfer group name
     *
     * @return the int
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    int removeTransferGroup(final String paramGroupName) throws SQLException, IOException {
        return _database.executeUpdate("ECpdsBase", "removeTransferGroup",
                ECpdsBase.parameters("groupName", paramGroupName));
    }

    /**
     * Removes the web user.
     *
     * @param paramWebUserId
     *            the param web user id
     *
     * @return the int
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    int removeWebUser(final String paramWebUserId) throws SQLException, IOException {
        return _database.executeUpdate("ECpdsBase", "removeWebUser", ECpdsBase.parameters("webUserId", paramWebUserId));
    }

    /**
     * Removes the category.
     *
     * @param paramCategoryId
     *            the param category id
     *
     * @return the int
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    int removeCategory(final String paramCategoryId) throws SQLException, IOException {
        return _database.executeUpdate("ECpdsBase", "removeCategory",
                ECpdsBase.parameters("categoryId", paramCategoryId));
    }

    /**
     * Removes the url.
     *
     * @param paramUrlName
     *            the param url name
     *
     * @return the int
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    int removeUrl(final String paramUrlName) throws SQLException, IOException {
        return _database.executeUpdate("ECpdsBase", "removeUrl", ECpdsBase.parameters("urlName", paramUrlName));
    }

    /**
     * Removes the IncomingUser.
     *
     * @param paramUserId
     *            the param user id
     *
     * @return the int
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    int removeIncomingUser(final String paramUserId) throws SQLException, IOException {
        return _database.executeUpdate("ECpdsBase", "removeIncomingUser", ECpdsBase.parameters("id", paramUserId));
    }

    /**
     * Removes the IncomingPolicy.
     *
     * @param paramPolicyId
     *            the param policy id
     *
     * @return the int
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    int removeIncomingPolicy(final String paramPolicyId) throws SQLException, IOException {
        return _database.executeUpdate("ECpdsBase", "removeIncomingPolicy", ECpdsBase.parameters("id", paramPolicyId));
    }

    /**
     * Reset product status.
     *
     * @param paramMetaStream
     *            the param meta stream
     * @param paramMetaTime
     *            the param meta time
     * @param paramTimeStep
     *            the param time step
     *
     * @return the int
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    int resetProductStatus(final String paramMetaStream, final String paramMetaTime, final long paramTimeStep)
            throws SQLException, IOException {
        return _database.executeUpdate("ECpdsBase", "resetProductStatus", ECpdsBase.parameters("metaStream",
                paramMetaStream, "metaTime", paramMetaTime, "timeStep", paramTimeStep));
    }

    /**
     * Gets the data transfers by destination and meta data.
     *
     * @param paramFrom
     *            the param from
     * @param paramTo
     *            the param to
     * @param paramDestination
     *            the param destination
     * @param paramMetaStream
     *            the param meta stream
     * @param paramMetaTime
     *            the param meta time
     *
     * @return the data transfers by destination and meta data
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getDataTransfersByDestinationAndMetaData(final java.sql.Timestamp paramFrom,
            final java.sql.Timestamp paramTo, final String paramDestination, final String paramMetaStream,
            final String paramMetaTime) throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getDataTransfersByDestinationAndMetaData",
                ECpdsBase.parameters("from", paramFrom.getTime(), "to", paramTo.getTime(), "destination",
                        paramDestination, "metaStream", paramMetaStream, "metaTime", paramMetaTime));
    }

    /**
     * Gets the users per category.
     *
     * @param <T>
     *            the generic type
     * @param paramId
     *            the param id
     * @param resultClass
     *            the result class
     *
     * @return the users per category
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getUsersPerCategory(final String paramId, final Class<T> resultClass)
            throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getUsersPerCategory", resultClass,
                ECpdsBase.parameters("id", paramId));
    }

    /**
     * Gets the user policies per user id.
     *
     * @param <T>
     *            the generic type
     * @param paramId
     *            the param id
     * @param resultClass
     *            the result class
     *
     * @return the users per category
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getPolicyUserList(final String paramId, final Class<T> resultClass)
            throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getPolicyUserList", resultClass,
                ECpdsBase.parameters("id", paramId));
    }

    /**
     * Gets the expired data transfers.
     *
     * @return the expired data transfers
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    DBResultSet getExpiredDataTransfers() throws SQLException, IOException {
        return _database.executeSelect("ECpdsBase", "getExpiredDataTransfers");
    }

    /**
     * Removes the data transfer.
     *
     * @param paramTransferId
     *            the param transfer id
     *
     * @return the int
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    int removeDataTransfer(final long paramTransferId) throws SQLException, IOException {
        return _database.executeUpdate("ECpdsBase", "removeDataTransfer",
                ECpdsBase.parameters("transferId", paramTransferId));
    }

    /**
     * Reset the data transfer queue and retry time to scheduled time.
     *
     * @param paramDestinationName
     *            the param destination name
     *
     * @return the int
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    int resetDataTransferQueueAndRetryTimeToScheduledTime(final String paramDestinationName)
            throws SQLException, IOException {
        return _database.executeUpdate("ECpdsBase", "resetDataTransferQueueAndRetryTimeToScheduledTime",
                ECpdsBase.parameters("destinationName", paramDestinationName));
    }

    /**
     * Gets the transfer statistics by data transfer id.
     *
     * @param <T>
     *            the generic type
     * @param paramDatId
     *            the data transfer id
     * @param resultClass
     *            the result class
     *
     * @return the transfer statistics
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getTransferStatisticsByDataTransferId(final long paramDatId,
            final Class<T> resultClass) throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getTransferStatisticsByDataTransferId", resultClass,
                ECpdsBase.parameters("datId", paramDatId));
    }

    /**
     * Gets the delivery traces of a data transfer, the most recent first.
     *
     * @param paramDatId
     *            the data transfer id
     * @param resultClass
     *            the result class
     *
     * @return the traces
     *
     * @throws SQLException
     *             the SQL exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    <T extends DataBaseObject> DBIterator<T> getTransferTraceByDataTransferId(final long paramDatId,
            final Class<T> resultClass) throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getTransferTraceByDataTransferId", resultClass,
                ECpdsBase.parameters("datId", paramDatId));
    }

    /**
     * Gets all active destination metadata field definitions.
     */
    <T extends DataBaseObject> DBIterator<T> getDestinationMetaFields(final Class<T> resultClass)
            throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getDestinationMetaFields", resultClass, java.util.Map.of());
    }

    /**
     * Gets ALL destination metadata field definitions (including inactive).
     */
    <T extends DataBaseObject> DBIterator<T> getAllDestinationMetaFields(final Class<T> resultClass)
            throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getAllDestinationMetaFields", resultClass, java.util.Map.of());
    }

    /**
     * Gets all metadata values for a given destination.
     */
    <T extends DataBaseObject> DBIterator<T> getDestinationMetaValuesByDestination(final String destinationName,
            final Class<T> resultClass) throws SQLException, IOException {
        return _database.executeQuery("ECpdsBase", "getDestinationMetaValuesByDestination", resultClass,
                ECpdsBase.parameters("destinationName", destinationName));
    }
}
