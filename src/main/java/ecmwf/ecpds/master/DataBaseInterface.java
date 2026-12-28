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

import java.io.IOException;
import java.rmi.Remote;
import java.rmi.RemoteException;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;

import ecmwf.common.database.Alias;
import ecmwf.common.database.ApiPermission;
import ecmwf.common.database.ApiEvent;
import ecmwf.common.database.ApiClient;
import ecmwf.common.database.Association;
import ecmwf.common.database.CatUrl;
import ecmwf.common.database.Category;
import ecmwf.common.database.ChangeLog;
import ecmwf.common.database.Feedback;
import ecmwf.common.database.Country;
import ecmwf.common.database.DataBaseCursor;
import ecmwf.common.database.DataBaseException;
import ecmwf.common.database.DataBaseObject;
import ecmwf.common.database.DataFile;
import ecmwf.common.database.DataTransfer;
import ecmwf.common.database.Destination;
import ecmwf.common.database.DestinationBackup;
import ecmwf.common.database.DestinationECUser;
import ecmwf.common.database.ECUser;
import ecmwf.common.database.ECpdsBase;
import ecmwf.common.database.ECtransModule;
import ecmwf.common.database.Event;
import ecmwf.common.database.Host;
import ecmwf.common.database.HostECUser;
import ecmwf.common.database.GeoIpData;
import ecmwf.common.database.HostMapData;
import ecmwf.common.database.IncomingHistory;
import ecmwf.common.database.IncomingPolicy;
import ecmwf.common.database.IncomingUser;
import ecmwf.common.database.MetadataAttribute;
import ecmwf.common.database.MetadataValue;
import ecmwf.common.database.DestinationMetaField;
import ecmwf.common.database.DestinationMetaValue;
import ecmwf.common.database.Operation;
import ecmwf.common.database.PolicyAssociation;
import ecmwf.common.database.ProductStatus;
import ecmwf.common.database.Rates;
import ecmwf.common.database.Traffic;
import ecmwf.common.database.TransferGroup;
import ecmwf.common.database.TransferHistory;
import ecmwf.common.database.TransferMethod;
import ecmwf.common.database.TransferServer;
import ecmwf.common.database.TransferStatistics;
import ecmwf.common.database.TransferTrace;
import ecmwf.common.database.Url;
import ecmwf.common.database.WebUser;
import ecmwf.common.database.WeuCat;
import ecmwf.ecpds.master.transfer.DestinationOption.TypeEntry;

/**
 * The Interface DataBaseInterface.
 */
public interface DataBaseInterface extends Remote {
    /**
     * Insert.
     *
     * @param session
     *            the session
     * @param object
     *            the object
     * @param createPk
     *            the create pk
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void insert(ECpdsSession session, DataBaseObject object, boolean createPk)
            throws MasterException, DataBaseException, RemoteException;

    /**
     * Update.
     *
     * @param session
     *            the session
     * @param object
     *            the object
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void update(ECpdsSession session, DataBaseObject object) throws MasterException, DataBaseException, RemoteException;

    /**
     * Removes the.
     *
     * @param session
     *            the session
     * @param object
     *            the object
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void remove(ECpdsSession session, DataBaseObject object) throws MasterException, DataBaseException, RemoteException;

    /**
     * Gets the initial data transfer events.
     *
     * @param target
     *            the target
     *
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void getInitialDataTransferEvents(String target) throws RemoteException;

    /**
     * Gets the initial change host events.
     *
     * @param target
     *            the target
     *
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void getInitialChangeHostEvents(String target) throws RemoteException;

    /**
     * Gets the initial product status events.
     *
     * @param target
     *            the target
     *
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void getInitialProductStatusEvents(String target) throws RemoteException;

    /**
     * Gets the transfer servers.
     *
     * @param groupName
     *            the group name
     *
     * @return the transfer servers
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    TransferServer[] getTransferServers(String groupName) throws DataBaseException, RemoteException;

    /**
     * Gets the destination ecuser.
     *
     * @param destinationName
     *            the destination name
     *
     * @return the destination ecuser
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    ECUser[] getDestinationEcuser(String destinationName) throws DataBaseException, RemoteException;

    /**
     * Gets the destination incoming policies.
     *
     * @param destinationName
     *            the destination name
     *
     * @return the destination incoming policies
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    IncomingPolicy[] getDestinationIncomingPolicies(String destinationName) throws DataBaseException, RemoteException;

    /**
     * Gets the incoming users for an incoming policy.
     *
     * @param policyId
     *            the policy id
     *
     * @return the incoming users
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    IncomingUser[] getIncomingUsersForIncomingPolicy(String policyId) throws DataBaseException, RemoteException;

    /**
     * Gets the incoming users directly associated to a destination.
     *
     * @param destinationName
     *            the destination name
     *
     * @return the incoming users
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    IncomingUser[] getIncomingUsersForDestination(String destinationName) throws DataBaseException, RemoteException;

    /**
     * Gets the incoming policies for an incoming user.
     *
     * @param userId
     *            the incoming user id
     *
     * @return the incoming policies
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    IncomingPolicy[] getIncomingPoliciesForIncomingUser(String userId) throws DataBaseException, RemoteException;

    /**
     * Gets operations for an incoming user.
     *
     * @param userId
     *            the incoming user id
     *
     * @return the operations
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Operation[] getOperationsForIncomingUser(String userId) throws DataBaseException, RemoteException;

    /**
     * Gets the destinations for an incoming user.
     *
     * @param userId
     *            the incoming user id
     *
     * @return the destinations
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Destination[] getDestinationsForIncomingUser(String userId) throws DataBaseException, RemoteException;

    /**
     * Gets the destinations for an incoming policy.
     *
     * @param policyId
     *            the incoming policy id
     *
     * @return the destinations
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Destination[] getDestinationsForIncomingPolicy(String policyId) throws DataBaseException, RemoteException;

    /**
     * Gets the rates.
     *
     * @param fromDate
     *            the from date
     * @param toDate
     *            the to date
     * @param caller
     *            the caller
     * @param sourceHost
     *            the source host
     *
     * @return the rates
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Rates[] getRates(Date fromDate, Date toDate, String caller, String sourceHost)
            throws DataBaseException, RemoteException;

    /**
     * Gets the rates per transfer server.
     *
     * @param fromDate
     *            the from date
     * @param toDate
     *            the to date
     * @param caller
     *            the caller
     * @param sourceHost
     *            the source host
     *
     * @return the rates per transfer server
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Rates[] getRatesPerTransferServer(Date fromDate, Date toDate, String caller, String sourceHost)
            throws DataBaseException, RemoteException;

    /**
     * Gets the rates per file system.
     *
     * @param fromDate
     *            the from date
     * @param toDate
     *            the to date
     * @param transferServerName
     *            the transfer server name
     * @param caller
     *            the caller
     * @param sourceHost
     *            the source host
     *
     * @return the rates per file system
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Rates[] getRatesPerFileSystem(Date fromDate, Date toDate, String transferServerName, String caller,
            String sourceHost) throws DataBaseException, RemoteException;

    /**
     * Gets the data transfer count not done by product and time on date.
     *
     * @param destination
     *            the destination
     * @param product
     *            the product
     * @param time
     *            the time
     * @param from
     *            the from
     * @param to
     *            the to
     *
     * @return the data transfer count not done by product and time on date
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    int getDataTransferCountNotDoneByProductAndTimeOnDate(String destination, String product, String time, Date from,
            Date to) throws DataBaseException, RemoteException;

    /**
     * Gets the destination aliases.
     *
     * @param name
     *            the name
     * @param mode
     *            the mode
     *
     * @return the destination aliases
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Destination[] getDestinationAliases(String name, String mode) throws DataBaseException, RemoteException;

    /**
     * Gets the aliases.
     *
     * @param name
     *            the name
     * @param mode
     *            the mode
     *
     * @return the aliases
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Alias[] getAliases(String name, String mode) throws DataBaseException, RemoteException;

    /**
     * Gets the ecuser events.
     *
     * @param userName
     *            the user name
     * @param onIsoDate
     *            the on iso date
     * @param search
     *            the search
     * @param cursor
     *            the cursor
     *
     * @return the ecuser events
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<Event> getECuserEvents(String userName, Date onIsoDate, String search, DataBaseCursor cursor)
            throws DataBaseException, RemoteException;

    /**
     * Gets the incoming history list.
     *
     * @param incomingUserId
     *            the incoming user id
     * @param onIsoDate
     *            the on iso date
     * @param search
     *            the search
     * @param cursor
     *            the cursor
     *
     * @return the incoming history list
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<IncomingHistory> getIncomingHistory(String incomingUserId, Date onIsoDate, String search,
            DataBaseCursor cursor) throws DataBaseException, RemoteException;

    /**
     * Gets the data transfers by host name.
     *
     * @param name
     *            the name
     * @param from
     *            the from
     * @param to
     *            the to
     *
     * @return the data transfers by host name
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<DataTransfer> getDataTransfersByHostName(String name, Date from, Date to)
            throws DataBaseException, RemoteException;

    /**
     * Gets the last N data transfers by host name (no date filter, most recent first).
     *
     * @param name
     *            the host name
     * @param limit
     *            maximum number of rows to return
     *
     * @return the data transfers
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<DataTransfer> getLastDataTransfersByHostName(String name, int limit)
            throws DataBaseException, RemoteException;

    /**
     * Gets the data transfers by transfer server name.
     *
     * @param name
     *            the name
     * @param from
     *            the from
     * @param to
     *            the to
     *
     * @return the data transfers by transfer server name
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<DataTransfer> getDataTransfersByTransferServerName(String name, Date from, Date to)
            throws DataBaseException, RemoteException;

    /**
     * Gets the data transfers by status code and date.
     *
     * @param status
     *            the status
     * @param from
     *            the from
     * @param to
     *            the to
     * @param search
     *            the search
     * @param type
     *            the type
     * @param cursor
     *            the cursor
     *
     * @return the data transfers by status code and date
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<DataTransfer> getDataTransfersByStatusCodeAndDate(String status, Date from, Date to, String search,
            String type, DataBaseCursor cursor) throws DataBaseException, RemoteException;

    /**
     * Gets the data transfers by data file id.
     *
     * @param dataFileId
     *            the dataFile id
     * @param includeDeleted
     *            the include deleted
     *
     * @return the data transfers by data file id
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<DataTransfer> getDataTransfersByDataFileId(long dataFileId, boolean includeDeleted)
            throws DataBaseException, RemoteException;

    /**
     * Gets the destinations by country iso.
     *
     * @param isoCode
     *            the iso code
     *
     * @return the destinations by country iso
     *
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Destination[] getDestinationsByCountryISO(String isoCode) throws RemoteException;

    /**
     * Gets the destinations by user.
     *
     * @param uid
     *            the uid
     * @param search
     *            the search
     * @param fromToAliases
     *            the from to aliases
     * @param orderColumn
     *            the DataTables column index to sort by
     * @param ascending
     *            true for ascending sort
     * @param start
     *            the zero-based row offset for pagination (pass -1 for no limit)
     * @param length
     *            the maximum number of rows to return (pass -1 for no limit)
     * @param status
     *            the status
     * @param type
     *            the type
     * @param filter
     *            the filter
     *
     * @return the destinations by user
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    Destination[] getDestinationsByUser(String uid, String search, String fromToAliases, int orderColumn,
            boolean ascending, int start, int length, String status, String type, String filter) throws IOException;

    /**
     * Gets the destinations by user.
     *
     * @param uid
     *            the uid
     * @param search
     *            the search
     * @param fromToAliases
     *            the from to aliases
     * @param asc
     *            the asc
     * @param status
     *            the status
     * @param type
     *            the type
     * @param filter
     *            the filter
     *
     * @return the destinations by user
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    Destination[] getDestinationsByUser(String uid, String search, String fromToAliases, boolean asc, String status,
            String type, String filter) throws IOException;

    /**
     * Gets the total count of destinations accessible by a given user matching the supplied filters.
     *
     * @param uid
     *            the uid
     * @param search
     *            the search
     * @param fromToAliases
     *            the from to aliases
     * @param status
     *            the status
     * @param type
     *            the type
     * @param filter
     *            the filter
     *
     * @return the total count of matching destinations
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    int getDestinationsByUserCount(String uid, String search, String fromToAliases, String status, String type,
            String filter) throws IOException;

    /**
     * Gets the authorised hosts for a web user.
     *
     * @param uid
     *            the web user id
     *
     * @return the list of authorised host names
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    List<String> getAuthorisedHosts(String uid) throws DataBaseException, IOException;

    /**
     * Gets the authorised destinations for a web user.
     *
     * @param uid
     *            the web user id
     *
     * @return the list of authorised destination names
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    List<String> getAuthorisedDestinations(String uid) throws DataBaseException, IOException;

    /**
     * Gets the set of destination names that have at least one active proxy host assigned.
     *
     * @return the set of destination names with proxy hosts
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    Set<String> getDestinationNamesWithProxyHosts() throws DataBaseException, IOException;

    /**
     * Gets all (host, destination) pairs a web user is authorised to access, using a single combined permission query.
     *
     * @param uid
     *            the web user id
     *
     * @return map of host name → sorted list of authorised destination names
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    Map<String, List<String>> getAuthorisedHostsAndDestinations(String uid) throws DataBaseException, IOException;

    /**
     * Gets the destinations by host name.
     *
     * @param hostName
     *            the host name
     *
     * @return the destinations by host name
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Destination[] getDestinationsByHostName(String hostName) throws DataBaseException, RemoteException;

    /**
     * Gets the transfer history.
     *
     * @param dataTransferId
     *            the dataTransfer Id
     *
     * @return the list of transfer history associated to this dataTransfer
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    TransferHistory[] getTransferHistoryByDataTransferId(long dataTransferId) throws DataBaseException, RemoteException;

    /**
     * Gets the transfer history.
     *
     * @param dataTransferId
     *            the dataTransfer id
     * @param afterScheduleTime
     *            the after schedule time
     * @param cursor
     *            the cursor
     *
     * @return the transfer history
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    TransferHistory[] getTransferHistoryByDataTransferId(long dataTransferId, boolean afterScheduleTime,
            DataBaseCursor cursor) throws DataBaseException, RemoteException;

    /**
     * Gets the categories per user id.
     *
     * @param userId
     *            the user id
     *
     * @return the categories per user id
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<Category> getCategoriesPerUserId(String userId) throws DataBaseException, RemoteException;

    /**
     * Gets the urls per category id.
     *
     * @param id
     *            the id
     *
     * @return the urls per category id
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<Url> getUrlsPerCategoryId(String id) throws DataBaseException, RemoteException;

    /**
     * Gets the categories per resource id.
     *
     * @param id
     *            the id
     *
     * @return the categories per resource id
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<Category> getCategoriesPerResourceId(String id) throws DataBaseException, RemoteException;

    /**
     * Gets the data files by meta data.
     *
     * @param name
     *            the name
     * @param value
     *            the value
     * @param from
     *            the from
     * @param to
     *            the to
     * @param cursor
     *            the cursor
     *
     * @return the data files by meta data
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<DataFile> getDataFilesByMetaData(String name, String value, String search, Date from, Date to,
            DataBaseCursor cursor) throws DataBaseException, RemoteException;

    /**
     * Gets the data files by meta data.
     *
     * @param name
     *            the name
     * @param value
     *            the value
     * @param from
     *            the from
     * @param to
     *            the to
     * @param cursor
     *            the cursor
     *
     * @return the data files by meta data
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    Collection<DataFile> getDataFilesByMetaData(String name, String value, Date from, Date to, DataBaseCursor cursor)
            throws DataBaseException, RemoteException;

    /**
     * Gets the transfer count and meta data by filter.
     *
     * @param countBy
     *            the count by
     * @param destination
     *            the destination
     * @param target
     *            the target
     * @param stream
     *            the stream
     * @param time
     *            the time
     * @param status
     *            the status
     * @param fileName
     *            the file name
     * @param from
     *            the from
     * @param to
     *            the to
     * @param privilegedUser
     *            the privileged user
     * @param scheduledBefore
     *            the scheduled before
     *
     * @return the transfer count and meta data by filter
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<List<String>> getTransferCountAndMetaDataByFilter(String countBy, String destination, String target,
            String stream, String time, String status, String fileName, Date from, Date to, String privilegedUser,
            Date scheduledBefore) throws DataBaseException, RemoteException;

    /**
     * Gets the data transfers by filter.
     *
     * @param destination
     *            the destination
     * @param target
     *            the target
     * @param stream
     *            the stream
     * @param time
     *            the time
     * @param status
     *            the status
     * @param privilegedUser
     *            the privileged user
     * @param scheduledBefore
     *            the scheduled before
     * @param fileName
     *            the file name
     * @param from
     *            the from
     * @param to
     *            the to
     *
     * @return the data transfers by filter
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<DataTransferWithPermissions> getDataTransfersByFilter(String destination, String target, String stream,
            String time, String status, String privilegedUser, Date scheduledBefore, String fileName, Date from,
            Date to) throws MasterException, DataBaseException, RemoteException;

    /**
     * Gets the data transfers by filter.
     *
     * @param destination
     *            the destination
     * @param target
     *            the target
     * @param stream
     *            the stream
     * @param time
     *            the time
     * @param status
     *            the status
     * @param privilegedUser
     *            the privileged user
     * @param scheduledBefore
     *            the scheduled before
     * @param fileName
     *            the file name
     * @param from
     *            the from
     * @param to
     *            the to
     * @param cursor
     *            the cursor
     *
     * @return the data transfers by filter
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<DataTransferWithPermissions> getDataTransfersByFilter(String destination, String target, String stream,
            String time, String status, String privilegedUser, Date scheduledBefore, String fileName, Date from,
            Date to, DataBaseCursor cursor) throws MasterException, DataBaseException, RemoteException;

    /**
     * Gets the hosts.
     *
     * @param label
     *            the label
     * @param filter
     *            the filter
     * @param network
     *            the network
     * @param type
     *            the type
     * @param search
     *            the search
     * @param cursor
     *            the cursor
     *
     * @return the hosts
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<Host> getFilteredHosts(String label, String filter, String network, String type, String search,
            DataBaseCursor cursor) throws DataBaseException, RemoteException;

    /**
     * Gets the hosts by destination id.
     *
     * @param destId
     *            the dest id
     *
     * @return the hosts by destination id
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<Host> getHostsByDestinationId(String destId) throws DataBaseException, RemoteException;

    /**
     * Gets the hosts by transfer method id.
     *
     * @param transferMethodId
     *            the transfer method id
     *
     * @return the hosts by transfer method id
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<Host> getHostsByTransferMethodId(String transferMethodId) throws DataBaseException, RemoteException;

    /**
     * Gets the transfer methods by ec trans module name.
     *
     * @param ecTransModuleName
     *            the ec trans module name
     *
     * @return the transfer methods by ectrans module name
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<TransferMethod> getTransferMethodsByEcTransModuleName(String ecTransModuleName)
            throws DataBaseException, RemoteException;

    /**
     * Gets the meta data by data file id.
     *
     * @param dataFileId
     *            the dataFile id
     *
     * @return the meta data by data file id
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<MetadataValue> getMetaDataByDataFileId(long dataFileId) throws DataBaseException, RemoteException;

    /**
     * Gets all active destination metadata field definitions.
     *
     * @return the destination meta fields
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<DestinationMetaField> getDestinationMetaFields() throws DataBaseException, RemoteException;

    /**
     * Gets active destination metadata field definitions, after checking that the given user is authorised.
     *
     * @param user
     *            the user (username:password in plain text)
     *
     * @return the destination meta fields
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<DestinationMetaField> getDestinationMetaFields(String user) throws DataBaseException, RemoteException;

    /**
     * Gets ALL destination metadata field definitions including inactive fields.
     *
     * @return all fields (active and inactive)
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<DestinationMetaField> getAllDestinationMetaFields() throws DataBaseException, RemoteException;

    /**
     * Saves (insert or update) a destination metadata field definition.
     *
     * @param field
     *            the field definition
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void saveDestinationMetaField(DestinationMetaField field) throws DataBaseException, RemoteException;

    /**
     * Deletes a destination metadata field definition.
     *
     * @param field
     *            the field to delete
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void deleteDestinationMetaField(DestinationMetaField field) throws DataBaseException, RemoteException;

    /**
     * Returns the set of DMF_IDs that have at least one value assigned to any destination.
     *
     * @return set of used field ids
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    java.util.Set<Integer> getUsedMetaFieldIds() throws DataBaseException, RemoteException;

    /**
     * Gets the map of fieldId → allowed DES_TYPE set (empty set = all types).
     *
     * @return the field type map
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    java.util.Map<Integer, java.util.Set<Integer>> getDestinationMetaFieldTypeMap()
            throws DataBaseException, RemoteException;

    /**
     * Replaces the DES_TYPE restrictions for a single field.
     *
     * @param fieldId
     *            the field id
     * @param types
     *            the allowed DES_TYPE values (empty/null = all types)
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void setDestinationMetaFieldTypes(int fieldId, Collection<Integer> types) throws DataBaseException, RemoteException;

    /**
     * Gets all metadata values for a destination.
     *
     * @param destinationName
     *            the destination name
     *
     * @return the destination meta values by destination
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<DestinationMetaValue> getDestinationMetaValuesByDestination(String destinationName)
            throws DataBaseException, RemoteException;

    /**
     * Gets all metadata values for a destination, after checking that the given user is authorised.
     *
     * @param user
     *            the user (username:password in plain text)
     * @param destinationName
     *            the destination name
     *
     * @return the destination meta values by destination
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<DestinationMetaValue> getDestinationMetaValuesByDestination(String user, String destinationName)
            throws DataBaseException, RemoteException;

    /**
     * Saves (insert or update) a destination metadata value.
     *
     * @param value
     *            the destination meta value
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void saveDestinationMetaValue(DestinationMetaValue value) throws DataBaseException, RemoteException;

    /**
     * Deletes a destination metadata value by its PK.
     *
     * @param dmvId
     *            the dmv id
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void deleteDestinationMetaValue(long dmvId) throws DataBaseException, RemoteException;

    /**
     * Replaces all metadata values for a destination.
     *
     * @param destinationName
     *            the destination name
     * @param values
     *            the new values
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void setDestinationMetaValues(String destinationName, Collection<DestinationMetaValue> values)
            throws DataBaseException, RemoteException;

    String updateDestinationMetaValues(String destinationName, Collection<Integer> fields,
            Collection<DestinationMetaValue> values, String revision, String key)
            throws DataBaseException, RemoteException;

    /**
     * Replaces all metadata values for a destination, after checking that the given user is authorised.
     *
     * @param user
     *            the user (username:password in plain text)
     * @param destinationName
     *            the destination name
     * @param values
     *            the new set of values (replaces all existing values)
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void setDestinationMetaValues(String user, String destinationName, Collection<DestinationMetaValue> values)
            throws DataBaseException, RemoteException;

    /**
     * Gets the meta data by attribute name.
     *
     * @param id
     *            the id
     *
     * @return the meta data by attribute name
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<MetadataValue> getMetaDataByAttributeName(String id) throws DataBaseException, RemoteException;

    /**
     * Gets the data transfers by destination and identity.
     *
     * @param destination
     *            the destination
     * @param identity
     *            the identity
     *
     * @return the data transfers by destination and identity
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<DataTransfer> getDataTransfersByDestinationAndIdentity(String destination, String identity)
            throws DataBaseException, RemoteException;

    /**
     * Gets the transfer count with destination and metadata value by metadata name.
     *
     * @param metadataName
     *            the metadata name
     *
     * @return the transfer count with destination and metadata value by metadata name
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<List<String>> getTransferCountWithDestinationAndMetadataValueByMetadataName(String metadataName)
            throws DataBaseException, RemoteException;

    /**
     * Gets the data transfers by destination product and time on date.
     *
     * @param destinationName
     *            the destination name
     * @param product
     *            the product
     * @param time
     *            the time
     * @param fromIsoDate
     *            the from iso date
     * @param toIsoDate
     *            the to iso date
     *
     * @return the data transfers by destination product and time on date
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<DataTransfer> getDataTransfersByDestinationProductAndTimeOnDate(String destinationName, String product,
            String time, Date fromIsoDate, Date toIsoDate) throws DataBaseException, RemoteException;

    /**
     * Gets the data transfers by destination on date.
     *
     * @param destinationName
     *            the destination name
     * @param fromIsoDate
     *            the from iso date
     * @param toIsoDate
     *            the to iso date
     *
     * @return the data transfers by destination on date
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<DataTransfer> getDataTransfersByDestinationOnDate(String destinationName, Date fromIsoDate,
            Date toIsoDate) throws DataBaseException, RemoteException;

    /**
     * Gets the data transfers by destination on transmission date.
     *
     * @param destinationName
     *            the destination name
     * @param fromIsoDate
     *            the from iso date
     * @param toIsoDate
     *            the to iso date
     *
     * @return the data transfers by destination on transmission date
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<DataTransfer> getDataTransfersByDestinationOnTransmissionDate(String destinationName, Date fromIsoDate,
            Date toIsoDate) throws DataBaseException, RemoteException;

    /**
     * Gets the bad data transfers by destination.
     *
     * @param destinationName
     *            the destination name
     *
     * @return the bad data transfers by destination
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<DataTransfer> getBadDataTransfersByDestination(String destinationName)
            throws DataBaseException, RemoteException;

    Collection<DataTransfer> getSortedBadDataTransfersByDestination(String destinationName, DataBaseCursor cursor)
            throws DataBaseException, RemoteException;

    Collection<DataTransfer> getSortedBadDataTransfers(DataBaseCursor cursor) throws DataBaseException, RemoteException;

    /**
     * Gets the bad data transfers by destination count.
     *
     * @param destinationName
     *            the destination name
     *
     * @return the bad data transfers by destination count
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    int getBadDataTransfersByDestinationCount(String destinationName) throws DataBaseException, RemoteException;

    /**
     * Gets the transfer history by destination on product date.
     *
     * @param destinationName
     *            the destination name
     * @param fromIsoDate
     *            the from iso date
     * @param toIsoDate
     *            the to iso date
     * @param afterScheduleTime
     *            the after schedule time
     * @param cursor
     *            the cursor
     *
     * @return the transfer history by destination on product date
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<TransferHistory> getTransferHistoryByDestinationOnProductDate(String destinationName, Date fromIsoDate,
            Date toIsoDate, boolean afterScheduleTime, DataBaseCursor cursor) throws DataBaseException, RemoteException;

    /**
     * Gets the transfer history by destination on history date.
     *
     * @param destinationName
     *            the destination name
     * @param fromIsoDate
     *            the from iso date
     * @param toIsoDate
     *            the to iso date
     * @param afterScheduleTime
     *            the after schedule time
     * @param cursor
     *            the cursor
     *
     * @return the transfer history by destination on history date
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<TransferHistory> getTransferHistoryByDestinationOnHistoryDate(String destinationName, Date fromIsoDate,
            Date toIsoDate, boolean afterScheduleTime, DataBaseCursor cursor) throws DataBaseException, RemoteException;

    /**
     * Gets the allowed ec users by host name.
     *
     * @param hostName
     *            the host name
     *
     * @return the allowed ec users by host name
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<ECUser> getAllowedEcUsersByHostName(String hostName) throws DataBaseException, RemoteException;

    /**
     * Gets the traffic by destination name.
     *
     * @param destinationName
     *            the destinationname
     *
     * @return the traffic
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<Traffic> getTrafficByDestinationName(final String destinationName)
            throws DataBaseException, RemoteException;

    /**
     * Gets traffic aggregated across all destinations, grouped by date.
     *
     * @return the traffic
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<Traffic> getAllTraffic() throws DataBaseException, RemoteException;

    /**
     * Gets all portal traffic statistics (system-wide aggregate, last 90 days).
     *
     * @return the portal traffic list
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    List<ecmwf.common.database.PortalTraffic> getAllPortalTraffic() throws DataBaseException, RemoteException;

    /**
     * Gets the AI and API traffic (calls made with personal access tokens) of all the web users, one entry per day.
     *
     * @return the traffic, newest day first
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    List<ecmwf.common.database.AiApiTraffic> getAllAiApiTraffic() throws DataBaseException, RemoteException;

    /**
     * Gets the AI and API traffic of one web user, one entry per day.
     *
     * @param userId
     *            the web user name
     *
     * @return the traffic, newest day first
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    List<ecmwf.common.database.AiApiTraffic> getAiApiTrafficByUser(String userId)
            throws DataBaseException, RemoteException;

    /**
     * Gets portal traffic statistics for a specific user (last 90 days).
     *
     * @param userId
     *            the incoming user ID
     *
     * @return the portal traffic list
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    List<ecmwf.common.database.PortalTraffic> getPortalTrafficByUser(String userId)
            throws DataBaseException, RemoteException;

    /**
     * Gets recent portal traffic for a specific user from the minute-bucket table (last N hours).
     *
     * @param userId
     *            the incoming user ID
     * @param hours
     *            number of hours to look back
     *
     * @return the recent portal traffic list
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    List<ecmwf.common.database.PortalTraffic> getRecentPortalTrafficByUser(String userId, int hours)
            throws DataBaseException, RemoteException;

    /**
     * Gets a map of host name to destination count using a single GROUP BY query on the ASSOCIATION table.
     *
     * @return map of host name → destination count
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Map<String, Integer> getDestinationCountsByHost() throws DataBaseException, RemoteException;

    /**
     * Gets a map of host name to sorted list of destination names using a single ASSOCIATION table query.
     *
     * @return map of host name → sorted list of destination names
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Map<String, List<String>> getDestinationNamesByHost() throws DataBaseException, RemoteException;

    /**
     * Gets the change log by key.
     *
     * @param keyName
     *            the key name
     * @param keyValue
     *            the key value
     *
     * @return the change log
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<ChangeLog> getChangeLogByKey(final String keyName, final String keyValue)
            throws DataBaseException, RemoteException;

    /**
     * Gets all feedback entries, most recent first.
     *
     * @return the feedback list
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    List<Feedback> getFeedbackList() throws DataBaseException, RemoteException;

    /**
     * Returns true if there is at least one feedback entry that has not been reviewed.
     *
     * @return true if unreviewed feedback exists
     *
     * @throws ecmwf.ecpds.master.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    boolean hasUnreviewedFeedback() throws DataBaseException, RemoteException;

    /**
     * Inserts a feedback entry.
     *
     * @param feedback
     *            the feedback
     *
     * @return true if successful
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    boolean tryInsertFeedback(Feedback feedback) throws DataBaseException, RemoteException;

    /**
     * Deletes a feedback entry.
     *
     * @param feedback
     *            the feedback
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void removeFeedback(Feedback feedback) throws DataBaseException, RemoteException;

    /**
     * Marks a feedback entry as reviewed.
     *
     * @param feedback
     *            the feedback
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void markFeedbackReviewed(Feedback feedback) throws DataBaseException, RemoteException;

    /**
     * Removes all reviewed feedback entries.
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    void removeAllReviewedFeedback() throws DataBaseException, RemoteException;

    void removeAllFeedback() throws DataBaseException, RemoteException;

    /**
     * Gets the data file.
     *
     * @param dataFileId
     *            the dataFile id
     *
     * @return the data file
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    DataFile getDataFile(long dataFileId) throws DataBaseException, RemoteException;

    /**
     * Gets the transfer group.
     *
     * @param name
     *            the name
     *
     * @return the transfer group
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    TransferGroup getTransferGroup(String name) throws DataBaseException, RemoteException;

    /**
     * Gets the metadata attribute.
     *
     * @param name
     *            the name
     *
     * @return the metadata attribute
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    MetadataAttribute getMetadataAttribute(String name) throws DataBaseException, RemoteException;

    /**
     * Gets the metadata attribute array.
     *
     * @return the metadata attribute array
     *
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    MetadataAttribute[] getMetadataAttributeArray() throws RemoteException;

    /**
     * Gets the cat url array.
     *
     * @return the cat url array
     *
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    CatUrl[] getCatUrlArray() throws RemoteException;

    /**
     * Gets the transfer group array.
     *
     * @return the transfer group array
     *
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    TransferGroup[] getTransferGroupArray() throws RemoteException;

    /**
     * Gets the product status.
     *
     * @param stream
     *            the stream
     * @param time
     *            the time
     * @param type
     *            the type
     * @param step
     *            the step
     * @param limit
     *            the limit
     *
     * @return the product status
     *
     * @throws java.rmi.RemoteException
     *             the remote exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     */
    ProductStatus[] getProductStatus(String stream, String time, String type, long step, int limit)
            throws RemoteException, DataBaseException;

    /**
     * Gets the transfer server.
     *
     * @param name
     *            the name
     *
     * @return the transfer server
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    TransferServer getTransferServer(String name) throws DataBaseException, RemoteException;

    /**
     * Gets the transfer server array.
     *
     * @return the transfer server array
     *
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    TransferServer[] getTransferServerArray() throws RemoteException;

    /**
     * Gets the EC user.
     *
     * @param name
     *            the name
     *
     * @return the EC user
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    ECUser getECUser(String name) throws DataBaseException, RemoteException;

    /**
     * Gets the incoming policy.
     *
     * @param name
     *            the name
     *
     * @return the incoming policy
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    IncomingPolicy getIncomingPolicy(String name) throws DataBaseException, RemoteException;

    /**
     * Gets the operation.
     *
     * @param name
     *            the name
     *
     * @return the operation
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Operation getOperation(String name) throws DataBaseException, RemoteException;

    /**
     * Gets the incoming user.
     *
     * @param name
     *            the name
     *
     * @return the incoming user
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    IncomingUser getIncomingUser(String name) throws DataBaseException, RemoteException;

    /**
     * Gets the incoming user array.
     *
     * @return the incoming user array
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    IncomingUser[] getIncomingUserArray() throws DataBaseException, RemoteException;

    ecmwf.ecpds.api.OperationalApi.DestinationStatus getOperationalDestination(String bearerToken, String destination,
            String correlationId) throws RemoteException;

    ecmwf.ecpds.api.OperationalApi.FailurePage getOperationalFailures(String bearerToken, String destination,
            java.time.Instant from, java.time.Instant until, int limit, String cursor, String correlationId)
            throws RemoteException;

    /** Other read-only operational operations; see {@code OperationalApi.query}. */
    java.util.Map<String, Object> getOperationalQuery(String bearerToken, String operation,
            java.util.HashMap<String, Object> arguments, String correlationId) throws RemoteException;

    ecmwf.ecpds.api.OperationalApi.DestinationPage getOperationalDestinations(String bearerToken,
            ecmwf.ecpds.api.OperationalApi.DestinationFilter filter, int limit, String cursor, String correlationId)
            throws RemoteException;

    ecmwf.ecpds.api.PersonalTokens.Identity authenticatePersonalToken(String bearer) throws RemoteException;

    ecmwf.ecpds.api.PersonalTokens.Issued issueAssistantSession(String subject, int ttlSeconds, String resource)
            throws RemoteException;

    boolean revokeAssistantSession(String subject, String tokenId) throws RemoteException;

    ecmwf.ecpds.api.PersonalTokens.Issued renewPersonalToken(String bearer, String resource) throws RemoteException;

    /** Pairing of mobile applications: see {@code ecmwf.ecpds.api.Pairing}. */
    boolean pairingAvailable() throws RemoteException;

    ecmwf.ecpds.api.Pairing.Started pairingStart(String address, String resource, String deviceName, String platform,
            String appVersion, String secretHash, String publicKey) throws RemoteException;

    ecmwf.ecpds.api.Pairing.Outcome pairingRedeem(String requestId, String secret) throws RemoteException;

    void pairingCancel(String requestId, String secret) throws RemoteException;

    boolean isOperationalSubjectActive(String subject) throws RemoteException;

    ApiClient getApiClient(String id) throws DataBaseException, RemoteException;

    ApiClient[] getApiClientArray() throws DataBaseException, RemoteException;

    ApiPermission[] getApiPermissionsForClient(String clientId) throws DataBaseException, RemoteException;

    /**
     * Checks whether the API client encoded in the given "clientId:secret" credentials string is active, has a matching
     * secret, and is granted a permission pattern that matches the given service name - throwing a
     * {@link DataBaseException} (and recording an {@link ApiEvent}) if not. Used by the REST API (v1) to gate access to
     * a given service the same way the legacy SOAP/RMI API does via the internal {@code checkUser()}. A {@code null}
     * service authenticates the client without requiring a service permission.
     *
     * @param userNameAndPassword
     *            the "clientId:secret" credentials string
     * @param service
     *            the service name to check permission for, or {@code null} for authentication only
     *
     * @throws ecmwf.common.database.DataBaseException
     *             if the client is unknown/inactive, the secret is invalid, or no permission pattern matches
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void checkApiPermission(String userNameAndPassword, String service) throws DataBaseException, RemoteException;

    /**
     * Same check as {@link #checkApiPermission(String, String)}, but returns a boolean instead of throwing - used where
     * the absence of a permission should only change what a response contains (e.g. redacting sensitive fields), not
     * fail the whole request.
     *
     * @param userNameAndPassword
     *            the "clientId:secret" credentials string
     * @param service
     *            the service name to check permission for, or {@code null} for authentication only
     *
     * @return {@code true} if the client is active, has a matching secret, and is granted a permission pattern matching
     *         the given service name (or no service permission was requested)
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    boolean hasApiPermission(String userNameAndPassword, String service) throws DataBaseException, RemoteException;

    void addApiEvent(ApiEvent event) throws DataBaseException, RemoteException;

    Collection<ApiEvent> getApiEventsFiltered(String clientId, java.util.Date date, String search,
            DataBaseCursor cursor) throws DataBaseException, RemoteException;

    /**
     * Gets the destination.
     *
     * @param name
     *            the name
     * @param useCache
     *            use the cache?
     *
     * @return the destination
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Destination getDestination(String name, boolean useCache) throws DataBaseException, RemoteException;

    /**
     * Gets the EC user array.
     *
     * @return the EC user array
     *
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    ECUser[] getECUserArray() throws RemoteException;

    /**
     * Gets the incoming policy array.
     *
     * @return the incoming policy array
     *
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    IncomingPolicy[] getIncomingPolicyArray() throws RemoteException;

    /**
     * Gets the operation array.
     *
     * @return the operation array
     *
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Operation[] getOperationArray() throws RemoteException;

    /**
     * Gets the country.
     *
     * @param iso
     *            the iso
     *
     * @return the country
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Country getCountry(String iso) throws DataBaseException, RemoteException;

    /**
     * Gets the country array.
     *
     * @return the country array
     *
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Country[] getCountryArray() throws RemoteException;

    /**
     * Gets the data transfer.
     *
     * @param dataTransferId
     *            the dataTransfer id
     *
     * @return the data transfer
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    DataTransfer getDataTransfer(long dataTransferId) throws DataBaseException, RemoteException;

    /**
     * Gets the transfer's destination directly from the database without entity or scheduler caches.
     *
     * @param dataTransferId
     *            the data transfer id
     *
     * @return the destination name, or null if the transfer no longer exists
     *
     * @throws DataBaseException
     *             if the transfer cannot be read
     * @throws RemoteException
     *             if the remote call fails
     */
    String getDataTransferDestinationById(long dataTransferId) throws DataBaseException, RemoteException;

    /**
     * Reads a bounded batch of current transfer destinations, bypassing entity and scheduler caches.
     *
     * @param dataTransferIds
     *            up to {@link ECpdsBase#TRANSFER_DESTINATION_BATCH_SIZE} transfer ids
     *
     * @return the destinations by transfer id, omitting missing transfers
     *
     * @throws DataBaseException
     *             if the batch is invalid or cannot be read
     * @throws RemoteException
     *             if the remote call fails
     */
    Map<Long, String> getDataTransferDestinationsByIds(long[] dataTransferIds)
            throws DataBaseException, RemoteException;

    /**
     * Gets the destination array.
     *
     * @return the destination array
     *
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Destination[] getDestinationArray() throws RemoteException;

    /**
     * Gets the destination array.
     *
     * @param monitored
     *            is it only for monitored destinations
     *
     * @return the destination array
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Destination[] getDestinationArray(boolean monitored) throws DataBaseException, RemoteException;

    /**
     * Gets the destination names and comments sorted by names.
     *
     * @return the destination names and comments
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Set<Map.Entry<String, String>> getDestinationNamesAndComments() throws DataBaseException, RemoteException;

    /**
     * Gets the destination ec user.
     *
     * @param destinationName
     *            the destination name
     * @param ecuserName
     *            the ecuser name
     *
     * @return the destination ec user
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    DestinationECUser getDestinationECUser(String destinationName, String ecuserName)
            throws DataBaseException, RemoteException;

    /**
     * Gets the association.
     *
     * @param destinationName
     *            the destination name
     * @param hostName
     *            the host name
     *
     * @return the association
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Association getAssociation(String destinationName, String hostName) throws DataBaseException, RemoteException;

    /**
     * Gets the policy association.
     *
     * @param destinationName
     *            the destination name
     * @param policyId
     *            the policy id
     *
     * @return the association
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    PolicyAssociation getPolicyAssociation(String destinationName, String policyId)
            throws DataBaseException, RemoteException;

    /**
     * Gets the alias.
     *
     * @param desName
     *            the des name
     * @param destinationName
     *            the destination name
     *
     * @return the alias
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Alias getAlias(String desName, String destinationName) throws DataBaseException, RemoteException;

    /**
     * Gets the ectrans module.
     *
     * @param name
     *            the name
     *
     * @return the ectrans module
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    ECtransModule getECtransModule(String name) throws DataBaseException, RemoteException;

    /**
     * Gets the ectrans module array.
     *
     * @return the ectrans module array
     *
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    ECtransModule[] getECtransModuleArray() throws RemoteException;

    /**
     * Gets the host.
     *
     * @param name
     *            the name
     *
     * @return the host
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Host getHost(String name) throws DataBaseException, RemoteException;

    /**
     * Gets the host array.
     *
     * @return the host array
     *
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Host[] getHostArray() throws RemoteException;

    List<HostMapData> getHostsForMap(String label, String filter, String network, String hostType, String hostSearch)
            throws DataBaseException, RemoteException;

    List<GeoIpData> geoLocateIps(List<String> ips) throws DataBaseException, RemoteException;

    /**
     * Gets the transfer method.
     *
     * @param name
     *            the name
     *
     * @return the transfer method
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    TransferMethod getTransferMethod(String name) throws DataBaseException, RemoteException;

    /**
     * Gets the host ec user.
     *
     * @param ecuserName
     *            the ecuser name
     * @param hostName
     *            the host name
     *
     * @return the host ec user
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    HostECUser getHostECUser(String ecuserName, String hostName) throws DataBaseException, RemoteException;

    /**
     * Gets the transfer history.
     *
     * @param transferHistoryId
     *            the TransferHistory id
     *
     * @return the transfer history
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    TransferHistory getTransferHistory(long transferHistoryId) throws DataBaseException, RemoteException;

    /**
     * Gets the transfer method array.
     *
     * @return the transfer method array
     *
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    TransferMethod[] getTransferMethodArray() throws RemoteException;

    /**
     * Gets the category.
     *
     * @param id
     *            the id
     *
     * @return the category
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Category getCategory(long id) throws DataBaseException, RemoteException;

    /**
     * Gets the category array.
     *
     * @return the category array
     *
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Category[] getCategoryArray() throws RemoteException;

    /**
     * Gets the cat url.
     *
     * @param categoryId
     *            the category id
     * @param urlName
     *            the url name
     *
     * @return the cat url
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    CatUrl getCatUrl(long categoryId, String urlName) throws DataBaseException, RemoteException;

    /**
     * Gets the url array.
     *
     * @return the url array
     *
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Url[] getUrlArray() throws RemoteException;

    /**
     * Gets the url.
     *
     * @param name
     *            the name
     *
     * @return the url
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Url getUrl(String name) throws DataBaseException, RemoteException;

    /**
     * Gets the web user.
     *
     * @param id
     *            the id
     *
     * @return the web user
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    WebUser getWebUser(String id) throws DataBaseException, RemoteException;

    /**
     * Gets the web user array.
     *
     * @return the web user array
     *
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    WebUser[] getWebUserArray() throws RemoteException;

    /**
     * Gets the weu cat.
     *
     * @param categoryId
     *            the category id
     * @param webuserId
     *            the webuser id
     *
     * @return the weu cat
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    WeuCat getWeuCat(long categoryId, String webuserId) throws DataBaseException, RemoteException;

    /**
     * Gets the users per category id.
     *
     * @param categoryId
     *            the category id
     *
     * @return the users per category id
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<WebUser> getUsersPerCategoryId(String categoryId) throws DataBaseException, RemoteException;

    /**
     * Web user add. Creates or updates a web (admin console) user. Does not grant any ACL category - a fresh user
     * cannot access anything behind the console's Category/Resource ACL until an administrator assigns one via
     * {@code /do/user/user}.
     *
     * @param user
     *            the user
     * @param id
     *            the id
     * @param password
     *            the password
     * @param name
     *            the common name; {@code null} or empty leaves it unset on creation, or unchanged on update
     * @param active
     *            whether the user should be active; {@code null} or empty keeps the default (inactive) on creation, or
     *            leaves it unchanged on update
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void webUserAdd(String user, String id, String password, String name, String active)
            throws DataBaseException, RemoteException;

    /**
     * Web user add2. Creates a new web (admin console) user with a generated password. Fails if the id already exists.
     * Does not grant any ACL category (see {@link #webUserAdd}).
     *
     * @param user
     *            the user
     * @param id
     *            the id
     * @param name
     *            the common name
     * @param active
     *            whether the user should be active; {@code null} or empty defaults to {@code false}
     *
     * @return the generated password
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    String webUserAdd2(String user, String id, String name, String active) throws DataBaseException, RemoteException;

    /**
     * Web user list. Lists all active web (admin console) users, optionally filtered by ACL category id.
     *
     * @param user
     *            the user
     * @param category
     *            the category id filter; {@code null} or empty lists every active web user
     *
     * @return the collection
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<WebUser> webUserList(String user, String category) throws DataBaseException, RemoteException;

    String[] manageHostPasswordGrants(String credentials, String user, String destination,
            ecmwf.common.database.HostPasswordGrantStore.Operation operation) throws DataBaseException, RemoteException;

    /**
     * Web user del. Deletes an existing web (admin console) user.
     *
     * @param user
     *            the user
     * @param id
     *            the id
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void webUserDel(String user, String id) throws DataBaseException, RemoteException;

    /**
     * Incoming user del.
     *
     * @param user
     *            the user
     * @param id
     *            the id
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void incomingUserDel(String user, String id) throws DataBaseException, RemoteException;

    /**
     * Incoming user add.
     *
     * @param user
     *            the user
     * @param id
     *            the id
     * @param password
     *            the password
     * @param email
     *            the email
     * @param iso
     *            the iso
     * @param portalService
     *            the portal service mode ("standard-login", "open-access" or "self-service"); {@code null} or empty
     *            keeps the default ("standard-login") on creation, or leaves it unchanged on update
     * @param active
     *            whether the user should be active; {@code null} or empty keeps the default (inactive) on creation, or
     *            leaves it unchanged on update
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void incomingUserAdd(String user, String id, String password, String email, String iso, String portalService,
            String active) throws DataBaseException, RemoteException;

    /**
     * Incoming user add2.
     *
     * @param user
     *            the user
     * @param id
     *            the id
     * @param email
     *            the email
     * @param iso
     *            the iso
     * @param portalService
     *            the portal service mode ("standard-login", "open-access" or "self-service"); {@code null} or empty
     *            defaults to "standard-login"
     * @param active
     *            whether the user should be active; {@code null} or empty defaults to {@code true}
     *
     * @return the string
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    String incomingUserAdd2(String user, String id, String email, String iso, String portalService, String active)
            throws DataBaseException, RemoteException;

    /**
     * Incoming user list.
     *
     * @param user
     *            the user
     * @param destination
     *            the destination
     *
     * @return the collection
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<IncomingUser> incomingUserList(String user, String destination)
            throws DataBaseException, RemoteException;

    /**
     * Incoming association add.
     *
     * @param user
     *            the user
     * @param id
     *            the id
     * @param destination
     *            the destination
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void incomingAssociationAdd(String user, String id, String destination) throws DataBaseException, RemoteException;

    /**
     * Incoming category add.
     *
     * @param user
     *            the user
     * @param id
     *            the id
     * @param categories
     *            the categories
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void incomingCategoryAdd(String user, String id, List<String> categories) throws DataBaseException, RemoteException;

    /**
     * Incoming association del.
     *
     * @param user
     *            the user
     * @param id
     *            the id
     * @param destination
     *            the destination
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void incomingAssociationDel(String user, String id, String destination) throws DataBaseException, RemoteException;

    /**
     * Incoming association list.
     *
     * @param user
     *            the user
     * @param id
     *            the id
     *
     * @return the string[]
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    String[] incomingAssociationList(String user, String id) throws DataBaseException, RemoteException;

    /**
     * Destination list.
     *
     * @param user
     *            the id
     * @param id
     *            the id
     * @param iso
     *            the iso
     * @param type
     *            the type
     *
     * @return the collection
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<Destination> destinationList(String user, String id, String iso, Integer type)
            throws DataBaseException, RemoteException;

    /**
     * Get the backup for the selected destination(s).
     *
     * @param user
     *            the id
     * @param id
     *            the id
     * @param iso
     *            the iso
     * @param type
     *            the type
     * @param name
     *            the name
     *
     * @return the collection
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    DestinationBackup getDestinationBackup(String user, String id, String iso, Integer type, String name)
            throws DataBaseException, RemoteException;

    /**
     * Import the provided backup.
     *
     * @param user
     *            the user
     * @param backup
     *            the backup
     * @param copySharedHost
     *            copy the shared host
     *
     * @return number of destinations created
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    int putDestinationBackup(String user, DestinationBackup backup, boolean copySharedHost)
            throws DataBaseException, MasterException, RemoteException;

    /**
     * Get the DestinationOption list.
     *
     * @return the destination option list
     *
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    List<TypeEntry> getDestinationOptionList() throws RemoteException;

    /**
     * Destination country list.
     *
     * @param user
     *            the user
     *
     * @return the collection
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Collection<Country> destinationCountryList(String user) throws DataBaseException, RemoteException;

    /**
     * Update the provided host option.
     *
     * @param user
     *            the user
     * @param hostid
     *            the hostid
     * @param module
     *            the module
     * @param name
     *            the name
     * @param value
     *            the value
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws MasterException
     *             the master exception
     */
    public void updateHostOption(final String user, final String hostid, final String module, final String name,
            final String value) throws DataBaseException, RemoteException, MasterException;

    /**
     * Datafile put.
     *
     * @param user
     *            the user
     * @param remoteHost
     *            the remote host
     * @param destination
     *            the destination
     * @param metadata
     *            the metadata
     * @param source
     *            the source
     * @param uniqueName
     *            the unique name
     * @param target
     *            the target
     * @param priority
     *            the priority
     * @param lifeTime
     *            the life time
     * @param at
     *            the at
     * @param standby
     *            the standby
     * @param force
     *            the force
     *
     * @return the long
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    long datafilePut(String user, String remoteHost, String destination, String metadata, String source,
            String uniqueName, String target, Integer priority, String lifeTime, String at, Boolean standby,
            Boolean force) throws DataBaseException, RemoteException;

    /**
     * Datafile size.
     *
     * @param user
     *            the user
     * @param dataFileId
     *            the dataFile id
     *
     * @return the long
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    long datafileSize(String user, Long dataFileId) throws DataBaseException, RemoteException;

    /**
     * Datafile del.
     *
     * @param user
     *            the user
     * @param dataFileId
     *            the dataFile id
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void datafileDel(String user, Long dataFileId) throws MasterException, DataBaseException, RemoteException;

    /**
     * Gets all TransferStatistics records for the given data transfer id.
     *
     * @param dataTransferId
     *            the data transfer id
     *
     * @return list of statistics (may be empty, never null)
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    List<TransferStatistics> getTransferStatisticsByDataTransferId(long dataTransferId)
            throws DataBaseException, RemoteException;

    /**
     * Gets the delivery traces of a data transfer (what the transfer module reported about the attempts), the most
     * recent first.
     *
     * @param dataTransferId
     *            the data transfer id
     *
     * @return the traces
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    List<TransferTrace> getTransferTraceByDataTransferId(long dataTransferId) throws DataBaseException, RemoteException;

    /**
     * Marks all non-deleted DATA_TRANSFER rows as deleted and expiry-eligible for the purgeDataBase scheduler. Intended
     * for test-environment resets only.
     *
     * @return the number of rows updated
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    int markAllDataTransfersForPurge() throws DataBaseException, RemoteException;

    /**
     * Marks all non-deleted DATA_FILE rows as deleted so the ExpiredDataFileScheduler removes files from disk. Intended
     * for test-environment resets only.
     *
     * @return the number of rows updated
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    int markAllDataFilesForPurge() throws DataBaseException, RemoteException;

    /**
     * Immediately triggers the database cleanup (purgeDataBase SQL script) and wakes up the physical-file purge
     * scheduler so deletion happens without waiting for the next scheduled cycle. Intended for test-environment resets
     * only.
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void triggerAllPurge() throws DataBaseException, RemoteException;

    /**
     * Returns true if a Critical Password has been set in the database (SYS_CONFIG table). When true, the UI must
     * present a password field before allowing any high-consequence admin action.
     *
     * @return true if a Critical Password is configured
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    boolean hasCriticalActionPassword() throws DataBaseException, RemoteException;

    /**
     * Validates the supplied password against the stored Critical Password hash. The actual password hash is never sent
     * to the caller — only a boolean result is returned.
     *
     * @param attempt
     *            the plaintext password supplied by the user
     *
     * @return true if the attempt matches the stored password hash
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    boolean validateCriticalActionPassword(String attempt) throws DataBaseException, RemoteException;

    /**
     * Stores a new Critical Password hash in the database (SYS_CONFIG table). The caller is responsible for hashing the
     * password before passing it here. The hash replaces any previously stored value.
     *
     * @param hash
     *            the hex-encoded SHA-256 hash of the new password
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void setCriticalActionPasswordHash(String hash) throws DataBaseException, RemoteException;

    /**
     * Returns true if the MasterServer's own origin location (used to place the origin marker on the Live Earth globe)
     * is resolved automatically via GeoIP, or false if an administrator has stored a manual override (see
     * {@link #setOriginLocationOverride(double, double)}). Defaults to true (automatic) when nothing has been
     * configured yet.
     *
     * @return true if the origin location is resolved automatically
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    boolean isOriginLocationAutomatic() throws DataBaseException, RemoteException;

    /**
     * Gets the administrator-configured manual override for the MasterServer's own origin location (SYS_CONFIG table,
     * group "Master"), used in place of the automatic GeoIP resolution on the Live Earth globe.
     *
     * @return a {@code [latitude, longitude]} pair, or {@code null} if the origin location is currently automatic (see
     *         {@link #isOriginLocationAutomatic()}) or no override has been stored
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    double[] getOriginLocationOverride() throws DataBaseException, RemoteException;

    /**
     * Stores a manual override for the MasterServer's own origin location, switching it out of automatic (GeoIP) mode.
     *
     * @param latitude
     *            the latitude, in degrees
     * @param longitude
     *            the longitude, in degrees
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void setOriginLocationOverride(double latitude, double longitude) throws DataBaseException, RemoteException;

    /**
     * Clears any manual override for the MasterServer's own origin location, switching it back to automatic (GeoIP)
     * resolution.
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void clearOriginLocationOverride() throws DataBaseException, RemoteException;

    /**
     * Gets the text of a configurable product status notification message (e.g. the pre-filled email body used on the
     * product monitoring page to notify recipients of a dissemination delay, or that dissemination has resumed). These
     * messages are stored in the SYS_CONFIG table (group "ProductStatus") and can be edited by administrators from the
     * Monitor UI, instead of being hardcoded in the JSP page.
     *
     * @param name
     *            the message name (one of {@code "productDelayMessage"} or {@code "productResumedMessage"})
     *
     * @return the stored message text, or {@code null} if it has not been customized (the caller should fall back to a
     *         built-in default in that case)
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    String getProductStatusMessage(String name) throws DataBaseException, RemoteException;

    /**
     * Stores the text of a configurable product status notification message.
     *
     * @param name
     *            the message name (one of {@code "productDelayMessage"} or {@code "productResumedMessage"})
     * @param value
     *            the message text to store
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void setProductStatusMessage(String name, String value) throws DataBaseException, RemoteException;

    /**
     * Clears a customized product status notification message, so it reverts to its built-in default.
     *
     * @param name
     *            the message name (one of {@code "productDelayMessage"} or {@code "productResumedMessage"})
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void resetProductStatusMessage(String name) throws DataBaseException, RemoteException;

    /**
     * Gets every parameter stored in one of the Monitor UI configuration groups of the SYS_CONFIG table (product models
     * and delay notices). Only the groups {@code "ProductModelName"}, {@code "ProductModel"} and
     * {@code "DelayNoticeSettings"} are accepted.
     *
     * @param group
     *            the configuration group
     *
     * @return the ordered map of parameter name to value (empty if the group has no parameter)
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Map<String, String> getMonitorConfigGroup(String group) throws DataBaseException, RemoteException;

    /**
     * Gets the most recent delay notices (see the Delay Notification page of the Monitor).
     *
     * @param refPattern
     *            the SQL LIKE pattern of the references ("%" for all)
     * @param limit
     *            the maximum number of notices
     *
     * @return the rows (keys: ref, status, createdAt, createdBy, updatedAt, version, content), newest first
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    List<Map<String, String>> getDelayNotices(String refPattern, int limit) throws DataBaseException, RemoteException;

    /**
     * Gets delay notices created within a date range, inclusive of both dates.
     *
     * @param fromDate
     *            the start date (yyyy-MM-dd)
     * @param toDate
     *            the end date (yyyy-MM-dd)
     *
     * @return matching rows, newest first
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    List<Map<String, String>> getDelayNoticesInPeriod(String fromDate, String toDate)
            throws DataBaseException, RemoteException;

    /**
     * Creates a delay notice and returns its new reference (DLY-YYYY-NNNN). The allocation is atomic, so several
     * Monitors can register notices at the same time.
     *
     * @param year
     *            the year
     * @param status
     *            the initial status
     * @param createdBy
     *            the user
     * @param content
     *            the JSON content
     *
     * @return the reference
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    String createDelayNotice(int year, String status, String createdBy, String content)
            throws DataBaseException, RemoteException;

    /**
     * Updates a delay notice if its version is still the one that was read.
     *
     * @param ref
     *            the reference
     * @param version
     *            the version that was read
     * @param status
     *            the new status
     * @param content
     *            the new JSON content
     *
     * @return false if the notice was modified or deleted by someone else in the meantime
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    boolean updateDelayNotice(String ref, int version, String status, String content)
            throws DataBaseException, RemoteException;

    /**
     * Deletes a delay notice.
     *
     * @param ref
     *            the reference
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    void deleteDelayNotice(String ref) throws DataBaseException, RemoteException;

    /**
     * Gets all the storage lifecycle policies ordered by their order.
     *
     * @return the rows (keys: name, comment, active, mode, order, destinations, types, groups, pattern, window,
     *         restart, drop, dropAfter, updatedAt, updatedBy)
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    List<Map<String, String>> getStoragePolicies() throws DataBaseException, RemoteException;

    /**
     * Inserts a storage lifecycle policy (placed last in the order).
     *
     * @param policy
     *            the policy (same keys as {@link #getStoragePolicies()})
     * @param user
     *            the user
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    void insertStoragePolicy(Map<String, String> policy, String user) throws DataBaseException, RemoteException;

    /**
     * Updates a storage lifecycle policy.
     *
     * @param policy
     *            the policy (same keys as {@link #getStoragePolicies()})
     * @param user
     *            the user
     *
     * @return false if the policy does not exist anymore
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    boolean updateStoragePolicy(Map<String, String> policy, String user) throws DataBaseException, RemoteException;

    /**
     * Deletes a storage lifecycle policy.
     *
     * @param name
     *            the name
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    void deleteStoragePolicy(String name) throws DataBaseException, RemoteException;

    /**
     * Sets the order of the storage lifecycle policies.
     *
     * @param names
     *            the policy names in the wanted order
     *
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    void setStoragePolicyOrder(List<String> names) throws DataBaseException, RemoteException;

    /**
     * Stores (adds or updates) a parameter in one of the Monitor UI configuration groups (see
     * {@link #getMonitorConfigGroup}).
     *
     * @param group
     *            the configuration group
     * @param name
     *            the parameter name
     * @param value
     *            the parameter value
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void setMonitorConfigValue(String group, String name, String value) throws DataBaseException, RemoteException;

    /**
     * Removes a parameter from one of the Monitor UI configuration groups (see {@link #getMonitorConfigGroup}).
     *
     * @param group
     *            the configuration group
     * @param name
     *            the parameter name
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void deleteMonitorConfigValue(String group, String name) throws DataBaseException, RemoteException;

    /**
     * Gets all configured product metadata entries (description and tips per product/type pair). Stored in the
     * PRODUCT_METADATA table, managed from the Monitor UI (Admin Tasks &rarr; Product Descriptions). An entry with an
     * empty type applies to all types of that product (used as a fallback). Descriptions are made available as the
     * {@code {{DESCRIPTION}}} placeholder in the Product Status Messages (aggregated across the types shown on the
     * current monitoring page); tips are shown directly on the product monitoring page.
     *
     * @return the list of all configured product metadata entries (empty if none have been configured)
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    List<ecmwf.common.database.ProductMetadata> getProductMetadata() throws DataBaseException, RemoteException;

    /**
     * Gets the configured product metadata entries for a single product (one per configured type, plus the generic
     * entry if configured).
     *
     * @param product
     *            the product name (e.g. {@code "GOPER"})
     *
     * @return the list of product metadata entries for the product (empty if none configured)
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    List<ecmwf.common.database.ProductMetadata> getProductMetadata(String product)
            throws DataBaseException, RemoteException;

    /**
     * Stores (adds or updates) the description and tips for a (product, type) pair.
     *
     * @param product
     *            the product name (e.g. {@code "GOPER"})
     * @param type
     *            the product type (e.g. {@code "AN"}), or an empty string for the generic (all-types) entry
     * @param description
     *            the description text
     * @param tips
     *            the tips text
     * @param groupTimes
     *            whether all cycles/times of this product should be grouped into a single monitoring page (only
     *            meaningful on the generic, all-types entry)
     * @param delayNotification
     *            whether this product is listed in the Delay Notification matrix (only meaningful on the generic,
     *            all-types entry)
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void setProductMetadata(String product, String type, String description, String tips, boolean groupTimes,
            boolean delayNotification) throws DataBaseException, RemoteException;

    /**
     * Removes the product metadata configured for a (product, type) pair.
     *
     * @param product
     *            the product name (e.g. {@code "GOPER"})
     * @param type
     *            the product type, or an empty string for the generic (all-types) entry
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void deleteProductMetadata(String product, String type) throws DataBaseException, RemoteException;

    /**
     * Gets all configured system messages (warning/maintenance banners), stored in the SYSTEM_MESSAGE table, managed
     * from the Monitor UI (Admin Tasks &rarr; System Messages), most recently created first.
     *
     * @return the list of all configured system messages (empty if none have been configured)
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    List<ecmwf.common.database.SystemMessage> getSystemMessages() throws DataBaseException, RemoteException;

    /**
     * Adds or updates a system message. If the message's id is &lt;= 0 a new message is created; otherwise the existing
     * message with that id is updated.
     *
     * @param message
     *            the system message
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void saveSystemMessage(ecmwf.common.database.SystemMessage message) throws DataBaseException, RemoteException;

    /**
     * Removes a system message by id.
     *
     * @param id
     *            the message id
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void deleteSystemMessage(long id) throws DataBaseException, RemoteException;

    /**
     * Hard-deletes all DATA_TRANSFER, TRANSFER_HISTORY and DATA_FILE records from the database immediately, without
     * waiting for the scheduled purge cycle. Handles FK dependencies (TRANSFER_STATISTICS, TRANSFER_HISTORY,
     * PUBLICATION, METADATA_VALUE) in the correct order.
     *
     * @return the number of rows affected
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    int deleteAllDataImmediately() throws DataBaseException, RemoteException;

    /**
     * Hard-deletes all DATA_TRANSFER, TRANSFER_HISTORY and DATA_FILE records from the database in a background thread,
     * then triggers a full disk scan on every data mover. Returns immediately so the caller is not blocked. Progress is
     * visible in the MasterServer log.
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void deleteAllDataImmediatelyAsync() throws DataBaseException, RemoteException;

    /**
     * Triggers a full disk scan on every connected data mover. Each mover will remove any files that are no longer
     * referenced in the database. Intended to be called after {@link #deleteAllDataImmediately()}.
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void triggerAllMoverPurge() throws DataBaseException, RemoteException;
}
