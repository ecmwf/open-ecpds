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
import java.sql.Timestamp;
import java.util.Date;
import java.util.List;
import java.util.Map;

import ecmwf.common.callback.RemoteInputStream;
import ecmwf.common.database.Category;
import ecmwf.common.database.DataBaseException;
import ecmwf.common.database.DataFile;
import ecmwf.common.database.DataTransfer;
import ecmwf.common.database.ECtransModule;
import ecmwf.common.database.Host;
import ecmwf.common.database.IncomingPolicy;
import ecmwf.common.database.IncomingUser;
import ecmwf.common.database.MonitoringValue;
import ecmwf.common.database.PortalSubscriber;
import ecmwf.common.database.TransferGroup;
import ecmwf.common.database.TransferMethod;
import ecmwf.common.database.TransferServer;
import ecmwf.common.database.StorageVolumeInfo;
import ecmwf.common.database.Url;
import ecmwf.common.database.WebUser;
import ecmwf.common.monitor.MonitorException;
import ecmwf.common.monitor.MonitorManager;

/**
 * The Interface ManagementInterface.
 */
public interface ManagementInterface extends Remote {
    ecmwf.ecpds.api.PersonalTokens.Policy getPersonalTokenPolicy(ECpdsSession session) throws Exception;

    List<ecmwf.ecpds.api.PersonalTokens.Token> listPersonalTokens(ECpdsSession session) throws Exception;

    /** What the user did with its tokens during the last 24 hours (counted by the Master since it started). */
    ecmwf.ecpds.api.PersonalTokens.Activity getPersonalTokenActivity(ECpdsSession session) throws Exception;

    /** Creates a token for the Monitor public address {@code resource} (null: the first configured one). */
    ecmwf.ecpds.api.PersonalTokens.Issued createPersonalToken(ECpdsSession session, String name, int days,
            String resource) throws Exception;

    boolean revokePersonalToken(ECpdsSession session, String tokenId) throws Exception;

    /** The pairing request with the code the signed-in user typed; wrong codes are counted. */
    ecmwf.ecpds.api.Pairing.Description describePairing(ECpdsSession session, String code) throws Exception;

    /** Approves or denies that request; an approval creates the token of the user for the device. */
    void decidePairing(ECpdsSession session, String code, boolean approve) throws Exception;

    /**
     * The access tokens of another web user, for an administrator: the limits of the user, its calls of the last 24
     * hours and the metadata of its tokens. The caller needs the Monitor permission
     * {@code /do/user/user/apitokens/<owner>}.
     */
    ecmwf.ecpds.api.PersonalTokens.UserView getUserPersonalTokens(ECpdsSession session, String owner) throws Exception;

    /**
     * Revokes one token of another web user, or all its active tokens when {@code tokenId} is empty. The caller needs
     * the Monitor permission {@code /do/user/user/apitokens/<owner>/revoke}.
     *
     * @return the number of tokens revoked
     */
    int revokeUserPersonalTokens(ECpdsSession session, String owner, String tokenId) throws Exception;

    /**
     * Queue an email notification through the Master mail service.
     *
     * @param from
     *            the sender
     * @param to
     *            the recipient(s)
     * @param cc
     *            the CC recipient(s)
     * @param bcc
     *            the BCC recipient(s)
     * @param subject
     *            the subject
     * @param body
     *            the message body
     *
     * @throws RemoteException
     *             the remote exception
     */
    void sendNotificationEmail(String from, String to, String cc, String bcc, String subject, String body)
            throws RemoteException;

    /** The Constant DESTINATION_STATE_ONLINE. */
    int DESTINATION_STATE_ONLINE = 0;

    /** The Constant DESTINATION_STATE_OPENING. */
    int DESTINATION_STATE_OPENING = 1;

    /** The Constant DESTINATION_STATE_CLOSING. */
    int DESTINATION_STATE_CLOSING = 2;

    /** The Constant DESTINATION_STATE_OFFLINE. */
    int DESTINATION_STATE_OFFLINE = 3;

    /** The Constant DESTINATION_STATE_JAMMED. */
    int DESTINATION_STATE_JAMMED = 4;

    /** The Constant DESTINATION_STATE_ONHOLD. */
    int DESTINATION_STATE_ONHOLD = 5;

    /**
     * Get the destination names which have the provided email address in their contacts!
     *
     * @param emailPattern
     *            the email pattern
     * @param caseSensitive
     *            is it case sensitive
     *
     * @return the destination names
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    List<String> getDestinationNamesForContact(List<Map.Entry<String, String>> emailPattern, boolean caseSensitive)
            throws IOException;

    /**
     * Gets the contacts.
     *
     * @return the contacts
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    Map<String, String> getContacts() throws MasterException, IOException;

    /**
     * Forces the contacts cache to reload on next access (e.g. after a metadata import).
     *
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void refreshContactsCache() throws java.rmi.RemoteException;

    /**
     * Gets the destination caches.
     *
     * @return the destination caches
     *
     * @throws ecmwf.common.monitor.MonitorException
     *             the monitor exception
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Map<String, DestinationCache> getDestinationCaches()
            throws MonitorException, MasterException, DataBaseException, RemoteException;

    /**
     * Gets the monitor manager.
     *
     * @param destinationName
     *            the destination name
     *
     * @return the monitor manager
     *
     * @throws ecmwf.common.monitor.MonitorException
     *             the monitor exception
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    MonitorManager getMonitorManager(String destinationName) throws MonitorException, MasterException, RemoteException;

    /**
     * Checks whether Opsview monitoring is activated ({@code [Monitor] activated} in the Master Server's own
     * ecmwf.properties - see {@link ecmwf.common.monitor.MonitorManager#isActivated()}). Opsview connectivity is only
     * ever configured on the Master Server, so this must be checked here rather than locally in whichever process is
     * actually rendering the calling page (e.g. the Monitor plugin).
     *
     * @return true, if Opsview monitoring is activated
     *
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    boolean isMonitorActivated() throws RemoteException;

    /**
     * Exports a destination-metadata note to Opsview ({@link ecmwf.common.monitor.MonitorManager#addNotes}). Runs
     * entirely within the Master Server process, the only one configured with Opsview connectivity - callers (e.g. the
     * Monitor plugin's Destination Metadata page) must never talk to Opsview directly.
     *
     * @param destinationName
     *            the destination name
     * @param metadata
     *            the note body
     *
     * @throws ecmwf.common.monitor.MonitorException
     *             the monitor exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void exportDestinationMetaNotes(String destinationName, String metadata) throws MonitorException, RemoteException;

    /**
     * Gets the destination status.
     *
     * @param destinationName
     *            the Destination name
     *
     * @return the destination status
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    String getDestinationStatus(String destinationName) throws MasterException, DataBaseException, RemoteException;

    /**
     * Gets the destination size.
     *
     * @param destinationName
     *            the Destination name
     *
     * @return the destination size
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    int getDestinationSize(String destinationName) throws MasterException, RemoteException;

    /**
     * Gets the destination start date.
     *
     * @param destinationName
     *            the Destination name
     *
     * @return the destination start date
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Date getDestinationStartDate(String destinationName) throws MasterException, RemoteException;

    /**
     * Gets the pending data transfers count.
     *
     * @param destinationName
     *            the destination name
     *
     * @return the pending data transfers count
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    int getPendingDataTransfersCount(String destinationName) throws MasterException, RemoteException;

    /**
     * Gets the destination last transfer.
     *
     * @param destinationName
     *            the Destination name
     *
     * @return the destination last transfer
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    DataTransfer getDestinationLastTransfer(String destinationName) throws MasterException, RemoteException;

    /**
     * Gets the destination last failed transfer.
     *
     * @param destinationName
     *            the Destination name
     *
     * @return the destination last failed transfer
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    DataTransfer getDestinationLastFailedTransfer(String destinationName) throws MasterException, RemoteException;

    /**
     * Gets the retrieved.
     *
     * @param dataFileId
     *            the data file id
     *
     * @return the retrieved
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    long getRetrieved(long dataFileId) throws DataBaseException, RemoteException;

    /**
     * Gets the transfer server name.
     *
     * @param dataFileId
     *            the data file id
     *
     * @return the transfer server name
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    String getTransferServerName(long dataFileId) throws DataBaseException, RemoteException;

    /**
     * Gets the ecpds session.
     *
     * @param user
     *            the user
     * @param password
     *            the password
     * @param host
     *            the host
     * @param agent
     *            the agent
     * @param comment
     *            the comment
     *
     * @return the ecpds session
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    ECpdsSession getECpdsSession(String user, String password, String host, String agent, String comment)
            throws MasterException, DataBaseException, RemoteException;

    String getInteractiveLoginName() throws RemoteException;

    ecmwf.ecpds.extension.InteractiveLogins.Challenge beginInteractiveLogin(String binding)
            throws MasterException, RemoteException;

    ECpdsSession completeInteractiveLogin(String state, String binding, String code, String host, String agent)
            throws MasterException, DataBaseException, RemoteException;

    HostPasswordRotationStatus pendingHostPassword(ECpdsSession session, String destination, long host,
            HostPasswordRotationStatus.Operation operation, java.util.UUID reference, String password,
            long retirementGraceSeconds) throws MasterException, RemoteException;

    HostPasswordActivation activateHostPassword(ECpdsSession session, String destination, long host,
            HostPasswordActivation.Request request) throws MasterException, RemoteException;

    ecmwf.common.database.HostPasswordApprovalStore.View getHostPasswordApproval(ECpdsSession session,
            String destination, long host) throws MasterException, RemoteException;

    ecmwf.common.database.HostPasswordApprovalStore.View approveHostPasswordEndpoint(ECpdsSession session,
            String destination, long host, String expectedSnapshot, String fingerprint, String directory)
            throws MasterException, RemoteException;

    String[] getOwnHostPasswordGrants(ECpdsSession session) throws MasterException, RemoteException;

    String[] manageHostPasswordGrants(ECpdsSession session, String user, String destination,
            ecmwf.common.database.HostPasswordGrantStore.Operation operation) throws MasterException, RemoteException;

    /**
     * Creates the web user.
     *
     * @param session
     *            the session
     * @param webUser
     *            the web user
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void saveWebUser(ECpdsSession session, WebUser webUser) throws MasterException, DataBaseException, RemoteException;

    /**
     * Copy destination.
     *
     * @param session
     *            the session
     * @param fromDestination
     *            the from destination
     * @param toDestination
     *            the to destination
     * @param label
     *            the label
     * @param copySharedHost
     *            the copy shared host
     *
     * @return the destination cache
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    DestinationCache copyDestination(ECpdsSession session, String fromDestination, String toDestination, String label,
            boolean copySharedHost) throws MasterException, DataBaseException, RemoteException;

    /**
     * Copy host.
     *
     * @param session
     *            the session
     * @param destinationName
     *            the destination name
     * @param hostName
     *            the host name
     * @param nickName
     *            the optional nickname for the new host (null to inherit)
     *
     * @return the destination cache
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    DestinationCache copyHost(final ECpdsSession session, final String destinationName, final String hostName,
            final String nickName) throws MasterException, DataBaseException, RemoteException;

    /**
     * Clone a host without associating it to any destination.
     *
     * @param session
     *            the session
     * @param hostName
     *            the host name
     * @param nickName
     *            the optional nickname for the new host (null to inherit)
     *
     * @return the cloned host name
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    String cloneHost(final ECpdsSession session, final String hostName, final String nickName)
            throws MasterException, DataBaseException, RemoteException;

    /**
     * Export destination.
     *
     * @param session
     *            the session
     * @param targetMaster
     *            the target master
     * @param fromDestination
     *            the from destination
     * @param copySharedHost
     *            the copy shared host
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void exportDestination(ECpdsSession session, String targetMaster, String fromDestination, String toDestinationName,
            boolean copySharedHost) throws MasterException, DataBaseException, RemoteException;

    /**
     * Close ecpds session.
     *
     * @param session
     *            the session
     * @param expired
     *            the expired
     *
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void closeECpdsSession(ECpdsSession session, boolean expired) throws RemoteException;

    /**
     * Close an incoming connection.
     *
     * @param session
     *            the session
     * @param id
     *            the id
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void closeIncomingConnection(ECpdsSession session, String id) throws IOException;

    /**
     * Invalidate all portal session cookies for a data user on all movers. Forces re-authentication immediately when
     * the user's Portal Service mode or password changes.
     *
     * @param session
     *            the session
     * @param user
     *            the data user login name
     *
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void invalidatePortalSessionsForUser(ECpdsSession session, String user) throws java.rmi.RemoteException;

    /**
     * Restart destination.
     *
     * @param session
     *            the session
     * @param destinationName
     *            the destination name
     * @param graceful
     *            the graceful
     *
     * @return the destination scheduler cache
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     */
    DestinationSchedulerCache restartDestination(ECpdsSession session, String destinationName, boolean graceful)
            throws MasterException, RemoteException, DataBaseException;

    /**
     * Restart all destinations.
     *
     * @param session
     *            the session
     * @param graceful
     *            the graceful
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void restartAllDestinations(ECpdsSession session, boolean graceful) throws MasterException, RemoteException;

    /**
     * Shutdown transfer server.
     *
     * @param session
     *            the session
     * @param server
     *            the server
     * @param graceful
     *            the graceful
     * @param restart
     *            the restart
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void shutdownTransferServer(ECpdsSession session, TransferServer server, boolean graceful, boolean restart)
            throws MasterException, RemoteException;

    /**
     * Hold destination.
     *
     * @param session
     *            the session
     * @param destinationName
     *            the Destination name
     * @param graceful
     *            the graceful
     *
     * @return the destination scheduler cache
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     */
    DestinationSchedulerCache holdDestination(ECpdsSession session, String destinationName, boolean graceful)
            throws MasterException, RemoteException, DataBaseException;

    /**
     * Hold all destinations.
     *
     * @param session
     *            the session
     * @param graceful
     *            the graceful
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void holdAllDestinations(ECpdsSession session, boolean graceful) throws MasterException, RemoteException;

    /**
     * Checks if an external credential authentication provider is active.
     *
     * @return true, if an external credential authentication provider is active
     *
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    boolean isTotpActive() throws RemoteException;

    /**
     * Transfer status update allowed.
     *
     * @param id
     *            the id
     * @param code
     *            the code
     *
     * @return true, if successful
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    boolean transferStatusUpdateAllowed(long id, String code) throws MasterException, RemoteException;

    /**
     * Update transfer status.
     *
     * @param session
     *            the session
     * @param id
     *            the id
     * @param code
     *            the code
     *
     * @return true, if successful
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    boolean updateTransferStatus(ECpdsSession session, long id, String code) throws MasterException, RemoteException;

    /**
     * Reset transfer schedule date.
     *
     * @param session
     *            the session
     * @param id
     *            the id
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void resetTransferScheduleDate(ECpdsSession session, long id)
            throws MasterException, DataBaseException, RemoteException;

    /**
     * Update transfer priority.
     *
     * @param session
     *            the session
     * @param id
     *            the id
     * @param priority
     *            the priority
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void updateTransferPriority(ECpdsSession session, long id, int priority)
            throws MasterException, DataBaseException, RemoteException;

    /**
     * Update expiry time.
     *
     * @param session
     *            the session
     * @param id
     *            the id
     * @param timetamp
     *            the timetamp
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void updateExpiryTime(ECpdsSession session, long id, Timestamp timetamp)
            throws MasterException, DataBaseException, RemoteException;

    /**
     * Transfer.
     *
     * @param session
     *            the session
     * @param bytes
     *            the bytes
     * @param host
     *            the host
     * @param target
     *            the target
     * @param remotePosn
     *            the remote posn
     *
     * @return the long
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    long transfer(ECpdsSession session, byte[] bytes, Host host, String target, long remotePosn)
            throws MasterException, DataBaseException, IOException;

    /**
     * Gets the mover report.
     *
     * @param session
     *            the session
     * @param proxyHost
     *            the proxy host
     *
     * @return the mover report
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    String getMoverReport(ECpdsSession session, Host proxyHost) throws MasterException, DataBaseException, IOException;

    /**
     * Gets the host report.
     *
     * @param session
     *            the session
     * @param proxyHost
     *            the proxy host
     * @param host
     *            the host
     *
     * @return the host report
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    String getHostReport(ECpdsSession session, Host proxyHost, Host host)
            throws MasterException, DataBaseException, IOException;

    /**
     * Clean the data window host.
     *
     * @param session
     *            the session
     * @param host
     *            the host
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    void cleanDataWindow(ECpdsSession session, Host host) throws MasterException, DataBaseException, IOException;

    /**
     * Reset the host stats.
     *
     * @param session
     *            the session
     * @param host
     *            the host
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    void resetTransferStatistics(ECpdsSession session, Host host)
            throws MasterException, DataBaseException, IOException;

    /**
     * Gets the report.
     *
     * @param session
     *            the session
     * @param host
     *            the host
     *
     * @return the report
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    String getReport(ECpdsSession session, Host host) throws MasterException, DataBaseException, IOException;

    /**
     * Gets the host output.
     *
     * @param session
     *            the session
     * @param host
     *            the host
     *
     * @return the report
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    RemoteInputStream getOutput(ECpdsSession session, Host host) throws MasterException, DataBaseException, IOException;

    /**
     * Check whether an acquisition thread is currently running for the given Host.
     *
     * @param session
     *            the session
     * @param host
     *            the host
     *
     * @return true if an acquisition thread for this host is active right now
     */
    boolean isAcquisitionRunning(ECpdsSession session, Host host) throws RemoteException;

    /**
     * Trigger acquisition for the given Host immediately by resetting its acquisition time. Does nothing if the host is
     * already running.
     *
     * @param session
     *            the session
     * @param host
     *            the host
     *
     * @throws RemoteException
     *             the remote exception
     */
    void triggerAcquisition(ECpdsSession session, Host host) throws RemoteException;

    /**
     * Execute a Directory script on the DataMover for the given host and return the result as a GZIPped input stream.
     * This replicates the production acquisition path: the script is sent to a DataMover in the host's transfer group.
     *
     * @param session
     *            the session
     * @param host
     *            the host
     * @param script
     *            the script content, optionally prefixed with "python:" or "js:" to select the language
     *
     * @return a GZIPped input stream containing the script output (a newline-separated list of paths or a URL)
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    String execDirScript(ECpdsSession session, Host host, String script)
            throws MasterException, DataBaseException, IOException;

    /**
     * Resolve all static placeholder tokens in a plain-text Directory field and return the resolved text. Substitutes
     * $host[...], $transferMethod[...], $ectransModule[...] and $date/$dirdate tokens using the current date. Does not
     * require a DataMover — runs entirely on the MasterServer.
     *
     * @param session
     *            the session
     * @param host
     *            the host whose fields are used for substitution
     * @param text
     *            the plain-text directory content
     *
     * @return the resolved text
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     */
    String resolveDirText(ECpdsSession session, Host host, String text)
            throws MasterException, DataBaseException, IOException;

    /**
     * Same as {@link #resolveDirText(ECpdsSession, Host, String)}, but also substitutes transfer-specific placeholders
     * ($dataFile[...], $dataTransfer[...], $destination[...], $country[...], $transferServer[...], $transferGroup[...],
     * $moverName) - the token families a Dissemination host's Directory field template is actually built from. Without
     * either {@code transferId} or {@code valuesJson}, behaves exactly like the three-argument overload.
     *
     * @param session
     *            the session
     * @param host
     *            the host whose fields are used for substitution
     * @param text
     *            the plain-text directory content
     * @param transferId
     *            optional id of a DataTransfer whose fields should be substituted; ignored if {@code valuesJson} is
     *            also supplied
     * @param valuesJson
     *            optional JSON object of explicit placeholder to value overrides, used instead of {@code transferId}
     *            when supplied
     *
     * @return the resolved text
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     */
    String resolveDirText(ECpdsSession session, Host host, String text, String transferId, String valuesJson)
            throws MasterException, DataBaseException, IOException;

    /**
     * Fetch the raw content of a remote URL/path via the host's configured ECtrans module on the DataMover.
     *
     * @param session
     *            the session
     * @param host
     *            the host whose ECtrans module is used
     * @param source
     *            the remote URL or path to retrieve
     * @param maxBytes
     *            maximum number of bytes to return
     *
     * @return the content as a UTF-8 string (truncated if needed)
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    String fetchUrlContent(ECpdsSession session, Host host, String source, int maxBytes)
            throws MasterException, DataBaseException, IOException;

    /**
     * Interrupt a running acquisition thread for the given Host and immediately restart it. If no acquisition is
     * running the host output is still reset, triggering a fresh run on the next scheduler cycle.
     *
     * @param session
     *            the session
     * @param host
     *            the host
     *
     * @throws RemoteException
     *             the remote exception
     */
    void interruptAcquisition(ECpdsSession session, Host host) throws RemoteException;

    /**
     * Gets the report.
     *
     * @param session
     *            the session
     * @param server
     *            the server
     *
     * @return the report
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    String getReport(ECpdsSession session, TransferServer server)
            throws MasterException, DataBaseException, IOException;

    /**
     * Update host.
     *
     * @param session
     *            the session
     * @param host
     *            the host
     *
     * @return the host
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Host updateHost(ECpdsSession session, Host host) throws MasterException, DataBaseException, RemoteException;

    /**
     * Update transfer monitoring value.
     *
     * @param session
     *            the session
     * @param value
     *            the monitoring value
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void updateTransferMonitoringValue(ECpdsSession session, MonitoringValue value)
            throws MasterException, DataBaseException, RemoteException;

    /**
     * Update file monitoring value.
     *
     * @param session
     *            the session
     * @param value
     *            the monitoring value
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void updateFileMonitoringValue(ECpdsSession session, MonitoringValue value)
            throws MasterException, DataBaseException, RemoteException;

    /**
     * Shutdown.
     *
     * @param session
     *            the session
     * @param graceful
     *            the graceful
     * @param restart
     *            the restart
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void shutdown(ECpdsSession session, boolean graceful, boolean restart) throws MasterException, RemoteException;

    /**
     * Removes the transfer method.
     *
     * @param session
     *            the session
     * @param method
     *            the method
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void removeTransferMethod(ECpdsSession session, TransferMethod method)
            throws MasterException, DataBaseException, RemoteException;

    /**
     * Removes the ectrans module.
     *
     * @param session
     *            the session
     * @param module
     *            the module
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void removeECtransModule(ECpdsSession session, ECtransModule module)
            throws MasterException, DataBaseException, RemoteException;

    /**
     * Removes the transfer group.
     *
     * @param session
     *            the session
     * @param group
     *            the group
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void removeTransferGroup(ECpdsSession session, TransferGroup group)
            throws MasterException, DataBaseException, RemoteException;

    /**
     * Removes the destination.
     *
     * @param session
     *            the session
     * @param destinationName
     *            the Destination name
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void removeDestination(ECpdsSession session, String destinationName)
            throws MasterException, DataBaseException, RemoteException;

    /**
     * Removes the destination.
     *
     * @param session
     *            the session
     * @param destinationName
     *            the Destination name
     * @param cleanOnly
     *            clean only and don't delete the Destination
     * @param removeAll
     *            remove all files or only deleted, expired, stopped and failed ones if clean only
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void removeDestination(final ECpdsSession session, final String destinationName, final boolean cleanOnly,
            final boolean removeAll) throws MasterException, DataBaseException, RemoteException;

    /**
     * Removes the transfer server.
     *
     * @param session
     *            the session
     * @param server
     *            the server
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void removeTransferServer(ECpdsSession session, TransferServer server)
            throws MasterException, DataBaseException, RemoteException;

    /**
     * Removes the host.
     *
     * @param session
     *            the session
     * @param host
     *            the host
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void removeHost(ECpdsSession session, Host host) throws MasterException, DataBaseException, RemoteException;

    /**
     * Removes the IncomingUser.
     *
     * @param session
     *            the session
     * @param user
     *            the incoming user
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void removeIncomingUser(ECpdsSession session, IncomingUser user)
            throws MasterException, DataBaseException, RemoteException;

    /**
     * Gets all PortalSubscribers for a given IncomingUser.
     *
     * @param session
     *            the session
     * @param inuId
     *            the incoming user id
     *
     * @return the portal subscribers
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    List<PortalSubscriber> getPortalSubscribersByUser(ECpdsSession session, String inuId)
            throws MasterException, DataBaseException, RemoteException;

    /**
     * Updates a PortalSubscriber.
     *
     * @param session
     *            the session
     * @param sub
     *            the portal subscriber
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    void updatePortalSubscriber(ECpdsSession session, PortalSubscriber sub)
            throws MasterException, DataBaseException, RemoteException;

    /**
     * Activates a PortalSubscriber and sends the credentials email to the subscriber. This is the method to call when
     * an administrator manually approves a pending subscriber. The subscriber's stored password is included in the
     * email along with any extra text configured via {@code portal.registrationEmailExtraAccess}.
     *
     * @param session
     *            the session
     * @param sub
     *            the portal subscriber to approve
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    void approvePortalSubscriber(ECpdsSession session, PortalSubscriber sub)
            throws MasterException, DataBaseException, RemoteException;

    /**
     * Removes a PortalSubscriber permanently.
     *
     * @param session
     *            the session
     * @param sub
     *            the portal subscriber
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    void removePortalSubscriber(ECpdsSession session, PortalSubscriber sub)
            throws MasterException, DataBaseException, RemoteException;

    /**
     * Creates a new PortalSubscriber for the given IncomingUser with the specified attributes. The subscriber is
     * created in the active state (no email verification required) and a random password is generated and returned.
     *
     * @param session
     *            the session
     * @param inuId
     *            the IncomingUser login to associate the subscriber with
     * @param email
     *            the subscriber email address
     * @param name
     *            the subscriber display name
     * @param iso
     *            the ISO 3166-1 alpha-2 country code (may be null or empty)
     *
     * @return the generated plaintext password for the new subscriber
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    String insertPortalSubscriber(ECpdsSession session, String inuId, String email, String name, String iso)
            throws MasterException, DataBaseException, RemoteException;

    /**
     * Removes the IncomingPolicy.
     *
     * @param session
     *            the session
     * @param policy
     *            the policy
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void removeIncomingPolicy(ECpdsSession session, IncomingPolicy policy)
            throws MasterException, DataBaseException, RemoteException;

    /**
     * Removes the data transfer.
     *
     * @param session
     *            the session
     * @param transfer
     *            the transfer
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void removeDataTransfer(ECpdsSession session, DataTransfer transfer)
            throws MasterException, DataBaseException, RemoteException;

    /**
     * Interrupt data transfer retrieval.
     *
     * @param session
     *            the session
     * @param id
     *            the id
     *
     * @return true, if successful
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     */
    boolean interruptDataTransferRetrieval(ECpdsSession session, long id)
            throws MasterException, RemoteException, DataBaseException;

    /**
     * Removes the data file.
     *
     * @param session
     *            the session
     * @param file
     *            the file
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void removeDataFile(ECpdsSession session, DataFile file) throws MasterException, DataBaseException, RemoteException;

    /**
     * Removes the web user.
     *
     * @param session
     *            the session
     * @param user
     *            the web user
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void removeWebUser(ECpdsSession session, WebUser user) throws MasterException, DataBaseException, RemoteException;

    /**
     * Removes the category.
     *
     * @param session
     *            the session
     * @param category
     *            the category
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void removeCategory(ECpdsSession session, Category category)
            throws MasterException, DataBaseException, RemoteException;

    /**
     * Removes the url.
     *
     * @param session
     *            the session
     * @param url
     *            the url
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void removeUrl(ECpdsSession session, Url url) throws MasterException, DataBaseException, RemoteException;

    /**
     * Resend data transfer events.
     *
     * @param root
     *            the root
     * @param dataTransferEventRequests
     *            the data transfer event requests
     *
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void resendDataTransferEvents(String root, DataTransferEventRequest[] dataTransferEventRequests)
            throws RemoteException;

    /**
     * Exec.
     *
     * @param session
     *            the session
     * @param environment
     *            the environment
     * @param request
     *            the request
     * @param service
     *            the service
     *
     * @return the byte[]
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    byte[] exec(ECpdsSession session, Map<String, String> environment, byte[] request, String service)
            throws MasterException, IOException;

    /**
     * Gets the destination scheduler cache.
     *
     * @param destinationName
     *            the destination name
     *
     * @return the destination scheduler cache
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    DestinationSchedulerCache getDestinationSchedulerCache(String destinationName)
            throws MasterException, RemoteException;

    /**
     * Compute filter efficiency.
     *
     * @param session
     *            the session
     * @param destinationName
     *            the destination name
     * @param email
     *            the email
     * @param filter
     *            the filter
     * @param date
     *            the date
     * @param includeStdby
     *            the include stdby
     * @param pattern
     *            the pattern
     *
     * @return the string
     *
     * @throws ecmwf.common.database.DataBaseException
     *             the data base exception
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    String computeFilterEfficiency(final ECpdsSession session, final String destinationName, final String email,
            final String filter, final long date, boolean includeStdby, String pattern)
            throws DataBaseException, MasterException, RemoteException;

    /**
     * Gets a snapshot of volume disk usage for one or all transfer groups.
     *
     * <p>
     * Returns the most recently polled used and total bytes per volume index, as maintained by the background usage
     * updater in {@code TransferServerProvider.WeightedAllocator}. No DataMover RMI calls are made; the result comes
     * from the in-memory cache only.
     * </p>
     *
     * @param groupName
     *            the transfer group name to query, or {@code null} for all registered groups
     *
     * @return a map of group name to {@code long[volumeIndex][2]} where {@code [i][0]} is used bytes and {@code [i][1]}
     *         is total bytes; never {@code null}; empty if no data has been collected yet
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Map<String, long[][]> getVolumeUsage(String groupName) throws MasterException, RemoteException;

    /**
     * Gets a snapshot of per-volume disk usage for one or all DataMovers.
     *
     * <p>
     * Returns the most recently polled used and total bytes per volume index for each DataMover, as cached by the
     * background usage updater. No DataMover RMI calls are made at query time.
     * </p>
     *
     * @param moverName
     *            the DataMover name to query, or {@code null} for all DataMovers
     *
     * @return a map of mover name to {@code long[2][volumeCount]} where {@code [0][i]} is used bytes and {@code [1][i]}
     *         is total bytes for volume {@code i}; never {@code null}
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Map<String, long[][]> getMoverVolumeUsage(String moverName) throws MasterException, RemoteException;

    Map<String, Long> getMoverVolumeUpdated(String moverName) throws MasterException, RemoteException;

    Map<String, List<StorageVolumeInfo>> getMoverStorageVolumeInfo(String moverName)
            throws MasterException, RemoteException;

    java.util.Set<String> getDisabledStorageVolumes() throws MasterException, RemoteException;

    void setStorageVolumeDisabled(ECpdsSession session, String moverName, int volume, boolean disabled)
            throws Exception;

    /**
     * Returns a snapshot of the OpenECPDS system topology: the Master Server itself (host and locally-running
     * plugins/ports), the database (configured host and a live reachability check) and every known DataMover
     * (configured host/port, whether it is enabled, and whether its most recent availability snapshot marks it as up or
     * down). Intended for a "System Topology" diagram in the Monitor UI; deliberately returns only plain,
     * {@link java.io.Serializable} types ({@link String}, {@link Boolean}, {@link Integer}, {@link Map},
     * {@link java.util.List}) so it travels over RMI without needing dedicated DTO classes.
     *
     * @return a map with {@code "master"}, {@code "database"} and {@code "movers"} entries; never {@code null}
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Map<String, Object> getSystemTopology() throws MasterException, RemoteException;

    /**
     * Cached physical location for an explicitly mapped component (master, mover.NAME, monitor.ROOT or
     * database.HOST:PORT). The Master owns collection and persistence; this call performs no SNMP or database I/O.
     * Returns an empty map when disabled or unmapped. Contains only serializable display metadata, never credentials.
     */
    Map<String, Object> getSystemPhysicalLocation(String component) throws MasterException, RemoteException;

    /**
     * Returns a live status snapshot of every Dissemination Host configured for the given destination: the number of
     * connections that destination currently has open on each host (independent hosts can be simultaneously in-flight
     * when {@code MAX CONNECTIONS > 1} and a mid-flight failure already caused a switch for new dispatches), plus, for
     * the one host currently selected for new dispatches, its remaining per-host retry budget before the scheduler
     * moves on to the next host in priority order. Intended to let the Monitor UI highlight, on the destination's Hosts
     * table, which host is active and how close it is to failing over.
     *
     * @param destinationName
     *            the destination name
     *
     * @return one map per configured host, each with {@code "hostName"}, {@code "activeConnections"},
     *         {@code "selected"} and, only when {@code "selected"} is {@code true}, {@code "retriesUsed"} and
     *         {@code "retriesTotal"} entries
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    java.util.List<Map<String, Object>> getDestinationHostsStatus(String destinationName)
            throws MasterException, RemoteException;

    /**
     * Returns availability snapshots for the given DataMover from the database.
     *
     * <p>
     * Each element is a {@code long[2]} where {@code [0]} is the minute bucket in epoch-ms and {@code [1]} is {@code 1}
     * (mover was up) or {@code 0} (mover was down) during that minute.
     * </p>
     *
     * @param moverName
     *            the data mover name
     * @param hours
     *            how many hours of history to return
     *
     * @return time-ordered list of minute-bucket availability entries; never {@code null}
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    java.util.List<long[]> getMoverAvailability(String moverName, int hours) throws MasterException, RemoteException;

    /**
     * Returns a snapshot of the current in-flight download counts for all data movers and all volumes.
     *
     * <p>
     * The map key is {@code "groupName.moverName"} (e.g. {@code "group-04.bodh1ecpdmv-04"}). The value is an
     * {@code int[]} where index {@code i} holds the current download count on volume {@code i}. Only movers with at
     * least one recorded download event appear in the map.
     * </p>
     *
     * @return a sorted snapshot of download counts per mover and volume; never {@code null}
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Map<String, int[]> getDownloadMetrics() throws MasterException, RemoteException;

    /**
     * Returns a JSON-encoded snapshot of the TLS certificate currently loaded on each connected Data Mover's HTTPS
     * server. The map key is the Data Mover name; the value is a JSON object with the same fields as
     * {@link ecmwf.ecpds.mover.MoverInterface#getHttpCertificateJson()}.
     *
     * @param session
     *            the caller's ECpds session
     *
     * @return map of mover name to JSON certificate snapshot; movers that are offline return {@code "{}"}
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Map<String, String> getHttpCertificatesJson(ECpdsSession session) throws MasterException, RemoteException;

    /**
     * Deploys a new TLS certificate to every connected Data Mover. The PKCS#12 bytes are pushed over RMI; each mover
     * writes the new keystore to disk and hot-reloads its HTTPS server without dropping active connections.
     *
     * @param session
     *            the caller's ECpds session
     * @param pkcs12Bytes
     *            the PKCS#12 keystore bytes
     * @param keystorePassword
     *            password for the keystore and private key
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void deployHttpCertificateToAllMovers(ECpdsSession session, byte[] pkcs12Bytes, String keystorePassword)
            throws MasterException, RemoteException;

    /**
     * Returns a JSON-encoded certificate snapshot for every connected Monitor daemon. The key is the monitor hostname
     * and the value is the JSON-encoded certificate (or {@code "{}"} if unreachable / no certificate).
     *
     * @param session
     *            the caller's ECpds session
     *
     * @return map from monitor hostname to certificate JSON
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Map<String, String> getMonitorCertificatesJson(ECpdsSession session) throws MasterException, RemoteException;

    /**
     * Deploys a new TLS certificate to every connected Monitor daemon. The PKCS#12 bytes are pushed over RMI; each
     * monitor writes the new keystore to disk and hot-reloads its HTTPS server without dropping active connections.
     *
     * @param session
     *            the caller's ECpds session
     * @param pkcs12Bytes
     *            the PKCS#12 keystore bytes
     * @param keystorePassword
     *            password for the keystore and private key
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void deployHttpCertificateToAllMonitors(ECpdsSession session, byte[] pkcs12Bytes, String keystorePassword)
            throws MasterException, RemoteException;

    /**
     * Deploys a new TLS certificate to a single named Data Mover.
     *
     * @param session
     *            the caller's ECpds session
     * @param moverName
     *            the name of the target Data Mover
     * @param pkcs12Bytes
     *            the PKCS#12 keystore bytes
     * @param keystorePassword
     *            password for the keystore and private key
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void deployHttpCertificateToMover(ECpdsSession session, String moverName, byte[] pkcs12Bytes,
            String keystorePassword) throws MasterException, RemoteException;

    /**
     * Deploys a new TLS certificate to a single named Monitor daemon.
     *
     * @param session
     *            the caller's ECpds session
     * @param monitorName
     *            the hostname of the target Monitor
     * @param pkcs12Bytes
     *            the PKCS#12 keystore bytes
     * @param keystorePassword
     *            password for the keystore and private key
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void deployHttpCertificateToMonitor(ECpdsSession session, String monitorName, byte[] pkcs12Bytes,
            String keystorePassword) throws MasterException, RemoteException;

    /**
     * Triggers a certificate hot-reload from disk on every connected Data Mover.
     *
     * @param session
     *            the session
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void reloadHttpCertificateOnAllMovers(ECpdsSession session) throws MasterException, RemoteException;

    /**
     * Triggers a certificate hot-reload from disk on every connected Monitor daemon.
     *
     * @param session
     *            the session
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void reloadHttpCertificateOnAllMonitors(ECpdsSession session) throws MasterException, RemoteException;

    /**
     * Triggers a certificate hot-reload from disk on a single named Data Mover.
     *
     * @param session
     *            the session
     * @param moverName
     *            the mover name
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void reloadHttpCertificateOnMover(ECpdsSession session, String moverName) throws MasterException, RemoteException;

    /**
     * Triggers a certificate hot-reload from disk on a single named Monitor daemon.
     *
     * @param session
     *            the session
     * @param monitorName
     *            the monitor name
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void reloadHttpCertificateOnMonitor(ECpdsSession session, String monitorName)
            throws MasterException, RemoteException;

    /**
     * Returns the cached overall TLS certificate status across all connected movers and monitors. Refreshed at most
     * once per hour; immediately invalidated after any certificate deploy or reload. Values: "OK", "WARNING"
     * (self-signed or expiring within 30 days), "ERROR" (expired), "UNKNOWN" (not yet computed).
     *
     * @return the overall certificate status string
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    String getOverallCertStatus() throws MasterException, RemoteException;

    /**
     * Returns true if at least one feedback entry has not yet been reviewed. The result is cached for a short period
     * and immediately invalidated whenever feedback is reviewed or deleted.
     *
     * @return true if unreviewed feedback exists
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    boolean hasUnreviewedFeedback() throws MasterException, RemoteException;

    /**
     * Immediately invalidates the cached unreviewed-feedback flag so the next call to {@link #hasUnreviewedFeedback()}
     * performs a fresh DB query. Call this after any feedback is reviewed or deleted.
     *
     * @throws ecmwf.ecpds.master.MasterException
     *             the master exception
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    void invalidateUnreviewedFeedbackCache() throws MasterException, RemoteException;

    /**
     * Gets active transfers and terminal events from the last 15 seconds known to the {@link LiveTransferRegistry}, for
     * the "Live ECPDS Earth" globe visualisation. Polling this method (e.g. from the Monitor plugin's WebSocket
     * broadcaster) also keeps live sampling enabled on the DataMovers for a short window (see
     * {@link LiveTransferRegistry#touch()}), so it should only be called while at least one globe page is actually
     * open.
     *
     * @return the active and recently completed/failed live transfer samples
     *
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    LiveTransferSample[] getLiveTransfers() throws RemoteException;

    /** Read current Proxy, Backup or Replication workers without database or Mover calls. */
    SchedulerTrafficSnapshot getSchedulerTraffic(String type) throws RemoteException;

    Map<String, Object> getMQTTActivity(ECpdsSession session, long since, String destination, String topic,
            String status, int offset) throws Exception;

    OperationalEventJournalStatus getOperationalEventJournalStatus(ECpdsSession session, boolean includeQueue)
            throws Exception;

    void setOperationalEventCollectionPaused(ECpdsSession session, boolean paused) throws Exception;

    void setOperationalEventDeliveryPaused(ECpdsSession session, boolean paused) throws Exception;

    long discardOperationalEventJournal(ECpdsSession session) throws Exception;

    /**
     * Gets the MasterServer's own geolocation, used to centre the "Live ECPDS Earth" globe. Resolved via the same GeoIP
     * mechanism (including any {@code [GeoIP]} {@code forced.*} overrides) used elsewhere (e.g. the Host traceroute
     * map), so an administrator who has already forced a location for the MasterServer's own hostname/address there
     * does not need to configure anything else.
     *
     * @return a [latitude, longitude] pair, or {@code null} if it could not be resolved
     *
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    double[] getLiveTransferOrigin() throws RemoteException;

    /**
     * Gets the MasterServer's own geolocation resolved purely automatically via GeoIP (including any {@code [GeoIP]}
     * {@code forced.*} overrides), ignoring any manual Origin Location override stored in the database (see
     * {@link ecmwf.ecpds.master.DataBaseInterface#getOriginLocationOverride()}). Used by the "Origin Location" admin
     * page to show what automatic resolution currently yields, regardless of whether manual mode is active.
     *
     * @return a [latitude, longitude] pair, or {@code null} if it could not be resolved
     *
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    double[] getAutomaticLiveTransferOrigin() throws RemoteException;

    /**
     * Gets the hostname/IP address that {@link #getLiveTransferOrigin()} attempts to resolve the MasterServer's own
     * geolocation from, so that an administrator can be told exactly what to add a {@code [GeoIP]} {@code forced.*}
     * override for when resolution fails.
     *
     * @return a display string such as {@code "myhost.example.com (10.1.2.3)"}, or {@code null} if it could not be
     *         determined
     *
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    String getLiveTransferOriginHost() throws RemoteException;

    /**
     * Gets the total number of bytes transferred (across every DataMover/ProxyHost) over the rolling last 24 hours, for
     * display on the "Live ECPDS Earth" globe visualisation. Aggregates checkpointed application-stream counters from
     * every upgraded Mover, independently of globe viewers. Accepted snapshots are persisted before acknowledgement and
     * restored on MasterServer restart. Excludes Data Portal traffic and unobservable handler transfers.
     *
     * @return the total bytes transferred in the last 24 hours
     *
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    long getLiveTransferBytes24h() throws RemoteException;

    /**
     * Gets the total number of bytes transferred over the rolling last 24 hours, filtered to a single direction, for
     * display on the "Live ECPDS Earth" globe visualisation when the Dissemination/Acquisition/Both toggle is set to a
     * single direction. See {@link #getLiveTransferBytes24h()} for the combined (Both) figure.
     *
     * Host type names (Dissemination, Acquisition, Replication, Source, Backup, Proxy) are also accepted, returning
     * only that type rather than the broader uppercase direction.
     *
     * @param direction
     *            one of {@link LiveTransferSample#DIRECTION_DISSEMINATION} or
     *            {@link LiveTransferSample#DIRECTION_ACQUISITION}
     *
     * @return the total bytes transferred in the last 24 hours for that direction
     *
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    long getLiveTransferBytes24h(String direction) throws RemoteException;

    /** Returns authoritative rolling application-byte totals keyed by Host type, excluding Data Portal traffic. */
    java.util.Map<String, Long> getLiveTransferBytes24hByType() throws RemoteException;

    ecmwf.ecpds.master.weather.WeatherAdministration.Status getWeatherAdministration(ECpdsSession session)
            throws Exception;

    ecmwf.ecpds.master.weather.WeatherAdministration.Status saveWeatherSelection(ECpdsSession session,
            long expectedRevision, java.util.Set<ecmwf.ecpds.master.weather.WeatherObservation.Path> paths)
            throws Exception;

    ecmwf.ecpds.master.weather.WeatherAdministration.Status setWeatherCollectionEnabled(ECpdsSession session,
            long expectedRevision, boolean enabled) throws Exception;

    ecmwf.ecpds.master.weather.WeatherViewer getWeatherViewer(ECpdsSession session, boolean includePaths)
            throws Exception;

    ecmwf.ecpds.master.weather.WeatherAutomation.Status getWeatherAutomation(ECpdsSession session) throws Exception;

    ecmwf.ecpds.master.weather.WeatherProbes.Status getWeatherProbes(ECpdsSession session) throws Exception;

    void configureWeatherAutomation(ECpdsSession session,
            ecmwf.ecpds.master.weather.WeatherAutomation.Configuration configuration) throws Exception;

    void reassessWeather(ECpdsSession session) throws Exception;

    Map<String, String> getStorageLifecycleState(long fileId) throws Exception;

    Map<String, Map<String, String>> getStorageLifecycleReport(ECpdsSession session) throws Exception;

    String getStorageLifecycleActivity(ECpdsSession session) throws Exception;

    void setStorageFilePin(ECpdsSession session, long fileId, long until, String reason) throws Exception;

    java.util.List<ecmwf.common.database.WeatherDiscoveryStore.Candidate> findWeatherCandidates(ECpdsSession session,
            String source, int days, String protocol) throws Exception;

    /**
     * Gets the names of every currently active ProxyHost (a Data Mover reachable only through another Data Mover's REST
     * interface, i.e. without a direct RMI connection to the MasterServer), for display as a distinct marker on the
     * "Live ECPDS Earth" globe visualisation. Ordinary, directly-connected Data Movers are intentionally not included.
     *
     * @return the active ProxyHost names
     *
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    String[] getActiveProxyHostNames() throws RemoteException;

    /**
     * Gets every currently enabled Proxy-type Host, for display as a persistent Continental Mover marker on the "Live
     * ECPDS Earth" globe visualisation - unlike {@link #getActiveProxyHostNames()}, this is driven purely by Host
     * configuration, not by whether its Continental Mover is currently connected, so a configured-but-offline one still
     * gets a marker (dimmed, rather than not shown at all).
     *
     * @return every enabled Proxy-type Host, with its own address and current connected status
     *
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    ProxyHostStatus[] getEnabledProxyHosts() throws RemoteException;

    /**
     * Resolves the geolocation of each of the given Host names, for display on the "Live ECPDS Earth" globe
     * visualisation. Delegates to {@link DataBaseImpl#resolveGeoIp(String)} on the MasterServer side (the only place
     * the GeoIP2 database is available), including any {@code [GeoIP]} {@code forced.*} override, so the Monitor JVM
     * never needs its own copy of the GeoIP2 database or the {@code geoip2}/{@code maxmind-db} libraries.
     *
     * @param hostNames
     *            the host names to resolve
     *
     * @return a map from host name to {@link GeoPoint}, containing only the host names that could be resolved
     *
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    Map<String, GeoPoint> getGeoLocations(String[] hostNames) throws RemoteException;

    /**
     * Gets a live snapshot of overall Data Portal activity - the FTP/HTTP/SFTP/S3/WebDAV interface used directly by
     * IncomingUsers, as opposed to the Dissemination/Acquisition traffic between a DataMover and a Destination Host
     * (see {@link #getLiveTransfers()} for that) - for display on the "Live ECPDS Earth" globe visualisation.
     *
     * <p>
     * Backed by {@link DataPortalActivityRegistry} and {@link MasterServer#getIncomingConnectionsCount()}; cheap,
     * memory-only, no DataMover RMI calls at query time.
     * </p>
     *
     * @return a {@code long[3]} array: {@code [0]} is the number of currently open incoming connections (Data Portal
     *         sessions) across every DataMover, {@code [1]} is the current bytes-in/sec rate (uploads by
     *         IncomingUsers), and {@code [2]} is the current bytes-out/sec rate (downloads by IncomingUsers)
     *
     * @throws java.rmi.RemoteException
     *             the remote exception
     */
    long[] getDataPortalActivity() throws RemoteException;
}
