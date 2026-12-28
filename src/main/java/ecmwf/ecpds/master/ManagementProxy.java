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

import static ecmwf.common.text.Util.isEmpty;
import static ecmwf.common.text.Util.isNotEmpty;

import java.io.IOException;
import java.rmi.RemoteException;
import java.sql.Timestamp;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import javax.management.timer.Timer;

import ecmwf.common.callback.RemoteInputStream;
import ecmwf.common.database.Category;
import ecmwf.common.database.DataBaseException;
import ecmwf.common.database.DataFile;
import ecmwf.common.database.DataTransfer;
import ecmwf.common.database.Destination;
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
import ecmwf.common.technical.Cnf;
import ecmwf.common.text.Format;

/**
 * The Class ManagementProxy.
 */
final class ManagementProxy implements ManagementInterface {
    @Override
    public ecmwf.ecpds.api.PersonalTokens.Policy getPersonalTokenPolicy(final ECpdsSession session) throws Exception {
        return managementInterface.getPersonalTokenPolicy(session);
    }

    @Override
    public ecmwf.ecpds.api.PersonalTokens.Activity getPersonalTokenActivity(final ECpdsSession session)
            throws Exception {
        return managementInterface.getPersonalTokenActivity(session);
    }

    @Override
    public List<ecmwf.ecpds.api.PersonalTokens.Token> listPersonalTokens(final ECpdsSession session) throws Exception {
        return managementInterface.listPersonalTokens(session);
    }

    @Override
    public ecmwf.ecpds.api.PersonalTokens.Issued createPersonalToken(final ECpdsSession session, final String name,
            final int days, final String resource) throws Exception {
        return managementInterface.createPersonalToken(session, name, days, resource);
    }

    @Override
    public ecmwf.ecpds.api.Pairing.Description describePairing(final ECpdsSession session, final String code)
            throws Exception {
        return managementInterface.describePairing(session, code);
    }

    @Override
    public void decidePairing(final ECpdsSession session, final String code, final boolean approve)
            throws Exception {
        managementInterface.decidePairing(session, code, approve);
    }

    @Override
    public boolean revokePersonalToken(final ECpdsSession session, final String tokenId) throws Exception {
        return managementInterface.revokePersonalToken(session, tokenId);
    }

    @Override
    public ecmwf.ecpds.api.PersonalTokens.UserView getUserPersonalTokens(final ECpdsSession session, final String owner)
            throws Exception {
        return managementInterface.getUserPersonalTokens(session, owner);
    }

    @Override
    public int revokeUserPersonalTokens(final ECpdsSession session, final String owner, final String tokenId)
            throws Exception {
        return managementInterface.revokeUserPersonalTokens(session, owner, tokenId);
    }

    /** The contacts ref. */
    private static final AtomicReference<Map<String, String>> contactsRef = new AtomicReference<>(
            new ConcurrentHashMap<>());

    /** The contacts update. */
    private static final AtomicLong contactsUpdate = new AtomicLong(-1);

    /** The anonymous session. */
    private static ECpdsSession anonymousSession;

    /** The management interface. */
    private final ManagementInterface managementInterface;

    /**
     * Instantiates a new management proxy.
     *
     * @param managementInterface
     *            the management interface
     */
    protected ManagementProxy(final ManagementInterface managementInterface) {
        this.managementInterface = managementInterface;
    }

    @Override
    public ecmwf.ecpds.master.weather.WeatherAdministration.Status getWeatherAdministration(ECpdsSession session)
            throws Exception {
        return managementInterface.getWeatherAdministration(session);
    }

    @Override
    public ecmwf.ecpds.master.weather.WeatherAdministration.Status saveWeatherSelection(ECpdsSession session,
            long expectedRevision, java.util.Set<ecmwf.ecpds.master.weather.WeatherObservation.Path> paths)
            throws Exception {
        return managementInterface.saveWeatherSelection(session, expectedRevision, paths);
    }

    @Override
    public ecmwf.ecpds.master.weather.WeatherAdministration.Status setWeatherCollectionEnabled(ECpdsSession session,
            long expectedRevision, boolean enabled) throws Exception {
        return managementInterface.setWeatherCollectionEnabled(session, expectedRevision, enabled);
    }

    @Override
    public ecmwf.ecpds.master.weather.WeatherViewer getWeatherViewer(ECpdsSession session, boolean includePaths)
            throws Exception {
        return managementInterface.getWeatherViewer(session, includePaths);
    }

    @Override
    public ecmwf.ecpds.master.weather.WeatherAutomation.Status getWeatherAutomation(ECpdsSession session)
            throws Exception {
        return managementInterface.getWeatherAutomation(session);
    }

    @Override
    public ecmwf.ecpds.master.weather.WeatherProbes.Status getWeatherProbes(ECpdsSession session) throws Exception {
        return managementInterface.getWeatherProbes(session);
    }

    @Override
    public void configureWeatherAutomation(ECpdsSession session,
            ecmwf.ecpds.master.weather.WeatherAutomation.Configuration configuration) throws Exception {
        managementInterface.configureWeatherAutomation(session, configuration);
    }

    @Override
    public void reassessWeather(ECpdsSession session) throws Exception {
        managementInterface.reassessWeather(session);
    }

    @Override
    public Map<String, String> getStorageLifecycleState(final long fileId) throws Exception {
        return managementInterface.getStorageLifecycleState(fileId);
    }

    @Override
    public Map<String, Map<String, String>> getStorageLifecycleReport(final ECpdsSession session) throws Exception {
        return managementInterface.getStorageLifecycleReport(session);
    }

    @Override
    public String getStorageLifecycleActivity(final ECpdsSession session) throws Exception {
        return managementInterface.getStorageLifecycleActivity(session);
    }

    @Override
    public void setStorageFilePin(final ECpdsSession session, final long fileId, final long until, final String reason)
            throws Exception {
        managementInterface.setStorageFilePin(session, fileId, until, reason);
    }

    @Override
    public java.util.List<ecmwf.common.database.WeatherDiscoveryStore.Candidate> findWeatherCandidates(
            ECpdsSession session, String source, int days, String protocol) throws Exception {
        return managementInterface.findWeatherCandidates(session, source, days, protocol);
    }

    /**
     * {@inheritDoc}
     *
     * Get the destination names which have the provided email address in their contacts!
     */
    @Override
    public List<String> getDestinationNamesForContact(final List<Map.Entry<String, String>> emailPattern,
            final boolean caseSensitive) throws IOException {
        final var monitor = new MonitorCall("getDestinationNamesForContact(" + emailPattern + ")");
        return monitor.done(managementInterface.getDestinationNamesForContact(emailPattern, caseSensitive));
    }

    /**
     * {@inheritDoc}
     *
     * Gets the contacts.
     */
    @Override
    public Map<String, String> getContacts() throws MasterException, IOException {
        final var monitor = new MonitorCall("getContacts()");
        final var currentTime = System.currentTimeMillis();
        final var lastUpdate = contactsUpdate.get();
        if ((lastUpdate == -1 || currentTime - lastUpdate > 5 * Timer.ONE_MINUTE)
                && contactsUpdate.compareAndSet(lastUpdate, currentTime)) {
            contactsRef.set(managementInterface.getContacts());
        }
        return monitor.done(contactsRef.get());
    }

    @Override
    public void sendNotificationEmail(final String from, final String to, final String cc, final String bcc,
            final String subject, final String body) throws RemoteException {
        final var monitor = new MonitorCall("sendNotificationEmail(" + to + "," + subject + ")");
        managementInterface.sendNotificationEmail(from, to, cc, bcc, subject, body);
        monitor.done();
    }

    /**
     * {@inheritDoc}
     *
     * Invalidates the server-side contacts cache and resets the local proxy timestamp so the next call to
     * {@link #getContacts()} re-fetches from the master.
     */
    @Override
    public void refreshContactsCache() throws java.rmi.RemoteException {
        final var monitor = new MonitorCall("refreshContactsCache()");
        managementInterface.refreshContactsCache();
        contactsUpdate.set(-1); // force proxy to re-fetch on next getContacts()
        monitor.done();
    }

    /**
     * {@inheritDoc}
     *
     * Gets the destination caches.
     */
    @Override
    public Map<String, DestinationCache> getDestinationCaches()
            throws MonitorException, MasterException, DataBaseException, RemoteException {
        throw new MasterException("Not available for Plugin");
    }

    /**
     * {@inheritDoc}
     *
     * Gets the monitor manager.
     */
    @Override
    public MonitorManager getMonitorManager(final String destinationName)
            throws MonitorException, MasterException, RemoteException {
        if (isEmpty(destinationName)) {
            throw new MasterException("No destination specified for getMonitorManager");
        }
        final var monitor = new MonitorCall("getMonitorManager(" + destinationName + ")");
        try {
            return monitor.done(MasterManager.getMonitoringCache(destinationName).getDestinationSchedulerCache()
                    .getMonitorManager());
        } catch (final Exception _) {
            return monitor.done(managementInterface.getMonitorManager(destinationName));
        }
    }

    /**
     * {@inheritDoc}
     *
     * Checks if is monitor activated.
     */
    @Override
    public boolean isMonitorActivated() throws RemoteException {
        final var monitor = new MonitorCall("isMonitorActivated()");
        return monitor.done(managementInterface.isMonitorActivated());
    }

    /**
     * {@inheritDoc}
     *
     * Export destination meta notes.
     */
    @Override
    public void exportDestinationMetaNotes(final String destinationName, final String metadata)
            throws MonitorException, RemoteException {
        final var monitor = new MonitorCall("exportDestinationMetaNotes(" + destinationName + ")");
        managementInterface.exportDestinationMetaNotes(destinationName, metadata);
        monitor.done();
    }

    /**
     * {@inheritDoc}
     *
     * Gets the destination status.
     */
    @Override
    public String getDestinationStatus(final String destinationName)
            throws MasterException, DataBaseException, RemoteException {
        if (isEmpty(destinationName)) {
            throw new MasterException("No destination specified for getDestinationStatus");
        }
        final var monitor = new MonitorCall("getDestinationStatus(" + destinationName + ")");
        try {
            return monitor.done(MasterManager.getMonitoringCache(destinationName).getDestinationSchedulerCache()
                    .getDestinationStatus());
        } catch (final Exception _) {
            return monitor.done(managementInterface.getDestinationStatus(destinationName));
        }
    }

    /**
     * {@inheritDoc}
     *
     * Gets the destination size.
     */
    @Override
    public int getDestinationSize(final String destinationName) throws MasterException, RemoteException {
        if (isEmpty(destinationName)) {
            throw new MasterException("No destination specified for getDestinationSize");
        }
        final var monitor = new MonitorCall("getDestinationSize(" + destinationName + ")");
        try {
            return monitor.done(MasterManager.getMonitoringCache(destinationName).getDestinationSchedulerCache()
                    .getDestinationSize());
        } catch (final Exception _) {
            return monitor.done(managementInterface.getDestinationSize(destinationName));
        }
    }

    /**
     * {@inheritDoc}
     *
     * Gets the destination start date.
     */
    @Override
    public Date getDestinationStartDate(final String destinationName) throws MasterException, RemoteException {
        if (isEmpty(destinationName)) {
            throw new MasterException("No destination specified for getDestinationStartDate");
        }
        final var monitor = new MonitorCall("getDestinationStartDate(" + destinationName + ")");
        try {
            return monitor.done(MasterManager.getMonitoringCache(destinationName).getDestinationSchedulerCache()
                    .getDestinationStartDate());
        } catch (final Exception _) {
            return monitor.done(managementInterface.getDestinationStartDate(destinationName));
        }
    }

    /**
     * {@inheritDoc}
     *
     * Gets the pending data transfers count.
     */
    @Override
    public int getPendingDataTransfersCount(final String destinationName) throws MasterException, RemoteException {
        if (isEmpty(destinationName)) {
            throw new MasterException("No destination specified for getPendingDataTransfersCount");
        }
        final var monitor = new MonitorCall("getPendingDataTransfersCount(" + destinationName + ")");
        try {
            return monitor.done(MasterManager.getMonitoringCache(destinationName).getDestinationSchedulerCache()
                    .getPendingDataTransfersCount());
        } catch (final Exception _) {
            return monitor.done(managementInterface.getPendingDataTransfersCount(destinationName));
        }
    }

    /**
     * {@inheritDoc}
     *
     * Gets the destination last transfer.
     */
    @Override
    public DataTransfer getDestinationLastTransfer(final String destinationName)
            throws MasterException, RemoteException {
        if (isEmpty(destinationName)) {
            throw new MasterException("No destination specified for getDestinationLastTransfer");
        }
        final var monitor = new MonitorCall("getDestinationLastTransfer(" + destinationName + ")");
        try {
            return monitor.done(
                    MasterManager.getMonitoringCache(destinationName).getDestinationSchedulerCache().getLastTransfer());
        } catch (final Exception _) {
            return monitor.done(managementInterface.getDestinationLastTransfer(destinationName));
        }
    }

    /**
     * {@inheritDoc}
     *
     * Gets the destination last failed transfer.
     */
    @Override
    public DataTransfer getDestinationLastFailedTransfer(final String destinationName)
            throws MasterException, RemoteException {
        if (isEmpty(destinationName)) {
            throw new MasterException("No destination specified for getDestinationLastFailed");
        }
        final var monitor = new MonitorCall("getDestinationLastFailedTransfer(" + destinationName + ")");
        try {
            return monitor.done(MasterManager.getMonitoringCache(destinationName).getDestinationSchedulerCache()
                    .getLastFailedTransfer());
        } catch (final Exception _) {
            return monitor.done(managementInterface.getDestinationLastFailedTransfer(destinationName));
        }
    }

    /**
     * {@inheritDoc}
     *
     * Gets the retrieved.
     */
    @Override
    public long getRetrieved(final long dataFileId) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getRetrieved(" + dataFileId + ")");
        return monitor.done(managementInterface.getRetrieved(dataFileId));
    }

    /**
     * {@inheritDoc}
     *
     * Gets the transfer server name.
     */
    @Override
    public String getTransferServerName(final long dataFileId) throws DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getTransferServerName(" + dataFileId + ")");
        return monitor.done(managementInterface.getTransferServerName(dataFileId));
    }

    /**
     * {@inheritDoc}
     *
     * Gets the ecpds session.
     */
    @Override
    public ECpdsSession getECpdsSession(final String user, final String password, final String host, final String agent,
            final String comment) throws MasterException, DataBaseException, RemoteException {
        if (isEmpty(user) || isEmpty(password)) {
            throw new MasterException("Invalid parameter(s) for getECpdsSession");
        }
        final var monitor = new MonitorCall(
                "getECpdsSession(" + user + "," + password + "," + host + "," + agent + "," + comment + ")");
        final var isAnonymous = Cnf.at("Server", "anonymousUser", "anonymous").equals(user);
        final ECpdsSession session;
        if (isAnonymous && anonymousSession != null) {
            session = anonymousSession;
        } else {
            session = managementInterface.getECpdsSession(user, password, host, agent, comment);
            if (isAnonymous) {
                setAnonymousSession(session);
            }
        }
        return monitor.done(session);
    }

    @Override
    public String getInteractiveLoginName() throws RemoteException {
        return managementInterface.getInteractiveLoginName();
    }

    @Override
    public ecmwf.ecpds.extension.InteractiveLogins.Challenge beginInteractiveLogin(final String binding)
            throws MasterException, RemoteException {
        return managementInterface.beginInteractiveLogin(binding);
    }

    @Override
    public ECpdsSession completeInteractiveLogin(final String state, final String binding, final String code,
            final String host, final String agent) throws MasterException, DataBaseException, RemoteException {
        return managementInterface.completeInteractiveLogin(state, binding, code, host, agent);
    }

    @Override
    public HostPasswordRotationStatus pendingHostPassword(final ECpdsSession session, final String destination,
            final long host, final HostPasswordRotationStatus.Operation operation, final java.util.UUID reference,
            final String password, final long retirementGraceSeconds) throws MasterException, RemoteException {
        if (!ecmwf.common.rmi.RmiStubTransport.allowsPasswordRotation(managementInterface)) {
            throw new MasterException("Pending password operations require a configured rotation callback transport");
        }
        return managementInterface.pendingHostPassword(session, destination, host, operation, reference, password,
                retirementGraceSeconds);
    }

    @Override
    public HostPasswordActivation activateHostPassword(final ECpdsSession session, final String destination,
            final long host, final HostPasswordActivation.Request request) throws MasterException, RemoteException {
        if (!ecmwf.common.rmi.RmiStubTransport.allowsPasswordRotation(managementInterface)) {
            throw new MasterException("Password activation requires a configured rotation callback transport");
        }
        return managementInterface.activateHostPassword(session, destination, host, request);
    }

    @Override
    public ecmwf.common.database.HostPasswordApprovalStore.View getHostPasswordApproval(final ECpdsSession session,
            final String destination, final long host) throws MasterException, RemoteException {
        if (!ecmwf.common.rmi.RmiStubTransport.allowsPasswordRotation(managementInterface)) {
            throw new MasterException("Host approval requires a configured rotation callback transport");
        }
        return managementInterface.getHostPasswordApproval(session, destination, host);
    }

    @Override
    public ecmwf.common.database.HostPasswordApprovalStore.View approveHostPasswordEndpoint(final ECpdsSession session,
            final String destination, final long host, final String expectedSnapshot, final String fingerprint,
            final String directory) throws MasterException, RemoteException {
        if (!ecmwf.common.rmi.RmiStubTransport.allowsPasswordRotation(managementInterface)) {
            throw new MasterException("Host approval requires a configured rotation callback transport");
        }
        return managementInterface.approveHostPasswordEndpoint(session, destination, host, expectedSnapshot,
                fingerprint, directory);
    }

    @Override
    public String[] getOwnHostPasswordGrants(final ECpdsSession session) throws MasterException, RemoteException {
        if (!ecmwf.common.rmi.RmiStubTransport.allowsPasswordRotation(managementInterface))
            throw new MasterException("Rotation grants require a configured rotation callback transport");
        return managementInterface.getOwnHostPasswordGrants(session);
    }

    @Override
    public String[] manageHostPasswordGrants(final ECpdsSession session, final String user, final String destination,
            final ecmwf.common.database.HostPasswordGrantStore.Operation operation)
            throws MasterException, RemoteException {
        if (!ecmwf.common.rmi.RmiStubTransport.allowsPasswordRotation(managementInterface))
            throw new MasterException("Grant management requires a configured rotation callback transport");
        return managementInterface.manageHostPasswordGrants(session, user, destination, operation);
    }

    /**
     * Sets the anonymous session. Set the anonymous session if not already set!
     *
     * @param session
     *            the new anonymous session
     */
    private static synchronized void setAnonymousSession(final ECpdsSession session) {
        if (anonymousSession == null) {
            anonymousSession = session;
        }
    }

    /**
     * {@inheritDoc}
     *
     * Save web user.
     */
    @Override
    public void saveWebUser(final ECpdsSession session, final WebUser webUser)
            throws MasterException, DataBaseException, RemoteException {
        if (session == null || webUser == null) {
            throw new MasterException("Invalid parameter(s) for saveWebUser");
        }
        final var monitor = new MonitorCall(
                "saveWebUser(" + session.getWebUser().getName() + "," + webUser.getId() + ")");
        managementInterface.saveWebUser(session, webUser);
        monitor.done();
    }

    /**
     * {@inheritDoc}
     *
     * Copy destination.
     */
    @Override
    public DestinationCache copyDestination(final ECpdsSession session, final String fromDestination,
            final String toDestination, final String label, final boolean copySharedHost)
            throws MasterException, DataBaseException, RemoteException {
        if (session == null || isEmpty(fromDestination) || isEmpty(toDestination)) {
            throw new MasterException("Invalid parameter(s) for copyDestination");
        }
        final var monitor = new MonitorCall("copyDestination(" + session.getWebUser().getName() + "," + fromDestination
                + "," + toDestination + "," + copySharedHost + ")");
        final var destinationCache = managementInterface.copyDestination(session, fromDestination, toDestination, label,
                copySharedHost);
        MasterManager.insertInCache(destinationCache);
        return monitor.done(destinationCache);
    }

    /**
     * {@inheritDoc}
     *
     * Copy host.
     */
    @Override
    public DestinationCache copyHost(final ECpdsSession session, final String destinationName, final String hostName,
            final String nickName) throws MasterException, DataBaseException, RemoteException {
        if (session == null || isEmpty(destinationName) || isEmpty(hostName)) {
            throw new MasterException("Invalid parameter(s) for copyHost");
        }
        final var monitor = new MonitorCall(
                "copyHost(" + session.getWebUser().getName() + "," + destinationName + "," + hostName + ")");
        final var destinationCache = managementInterface.copyHost(session, destinationName, hostName, nickName);
        MasterManager.insertInCache(destinationCache);
        return monitor.done(destinationCache);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String cloneHost(final ECpdsSession session, final String hostName, final String nickName)
            throws MasterException, DataBaseException, RemoteException {
        if (session == null || isEmpty(hostName)) {
            throw new MasterException("Invalid parameter(s) for cloneHost");
        }
        final var monitor = new MonitorCall("cloneHost(" + session.getWebUser().getName() + "," + hostName + ")");
        return monitor.done(managementInterface.cloneHost(session, hostName, nickName));
    }

    /**
     * {@inheritDoc}
     *
     * Export destination.
     */
    @Override
    public void exportDestination(final ECpdsSession session, final String targetMaster, final String fromDestination,
            final String toDestinationName, final boolean copySharedHost)
            throws MasterException, DataBaseException, RemoteException {
        if (session == null || isEmpty(targetMaster) || isEmpty(fromDestination)) {
            throw new MasterException("Invalid parameter(s) for exportDestination");
        }
        final var monitor = new MonitorCall("exportDestination(" + session.getWebUser().getName() + "," + targetMaster
                + "," + fromDestination + "," + copySharedHost + ")");
        managementInterface.exportDestination(session, targetMaster, fromDestination, toDestinationName,
                copySharedHost);
        monitor.done();
    }

    /**
     * {@inheritDoc}
     *
     * Close E cpds session.
     */
    @Override
    public void closeECpdsSession(final ECpdsSession session, final boolean expired) throws RemoteException {
        if (session != null) {
            final var monitor = new MonitorCall(
                    "closeECpdsSession(" + session.getWebUser().getName() + "," + expired + ")");
            managementInterface.closeECpdsSession(session, expired);
            monitor.done();
        }
    }

    /**
     * {@inheritDoc}
     *
     * Close incoming connection.
     */
    @Override
    public void closeIncomingConnection(final ECpdsSession session, final String id) throws IOException {
        if (session != null && id != null) {
            final var monitor = new MonitorCall(
                    "closeIncomingConnection(" + session.getWebUser().getName() + "," + id + ")");
            managementInterface.closeIncomingConnection(session, id);
            monitor.done();
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void invalidatePortalSessionsForUser(final ECpdsSession session, final String user)
            throws java.rmi.RemoteException {
        if (session != null && user != null) {
            final var monitor = new MonitorCall(
                    "invalidatePortalSessionsForUser(" + session.getWebUser().getName() + "," + user + ")");
            managementInterface.invalidatePortalSessionsForUser(session, user);
            monitor.done();
        }
    }

    /**
     * {@inheritDoc}
     *
     * Restart destination.
     */
    @Override
    public DestinationSchedulerCache restartDestination(final ECpdsSession session, final String destinationName,
            final boolean graceful) throws MasterException, RemoteException, DataBaseException {
        if (session == null || isEmpty(destinationName)) {
            throw new MasterException("Invalid parameter(s) for restartDestination");
        }
        final var monitor = new MonitorCall(
                "restartDestination(" + session.getWebUser().getName() + "," + destinationName + "," + graceful + ")");
        final var cache = managementInterface.restartDestination(session, destinationName, graceful);
        MasterManager.updateCache(cache);
        return monitor.done(cache);
    }

    /**
     * {@inheritDoc}
     *
     * Restart all destinations.
     */
    @Override
    public void restartAllDestinations(final ECpdsSession session, final boolean graceful)
            throws MasterException, RemoteException {
        if (session == null) {
            throw new MasterException("Invalid parameter(s) for restartAllDestinations");
        }
        final var monitor = new MonitorCall(
                "restartAllDestinations(" + session.getWebUser().getName() + "," + graceful + ")");
        managementInterface.restartAllDestinations(session, graceful);
        MasterManager.resetCaches();
        monitor.done();
    }

    /**
     * {@inheritDoc}
     *
     * Shutdown transfer server.
     */
    @Override
    public void shutdownTransferServer(final ECpdsSession session, final TransferServer server, final boolean graceful,
            final boolean restart) throws MasterException, RemoteException {
        if (session == null || server == null) {
            throw new MasterException("Invalid parameter(s) for shutdownTransferServer");
        }
        final var monitor = new MonitorCall("shutdownTransferServer(" + session.getWebUser().getName() + ","
                + server.getName() + "," + graceful + "," + restart + ")");
        managementInterface.shutdownTransferServer(session, server, graceful, restart);
        monitor.done();
    }

    /**
     * {@inheritDoc}
     *
     * Hold destination.
     */
    @Override
    public DestinationSchedulerCache holdDestination(final ECpdsSession session, final String destinationName,
            final boolean graceful) throws MasterException, RemoteException, DataBaseException {
        if (session == null || isEmpty(destinationName)) {
            throw new MasterException("Invalid parameter(s) for holdDestination");
        }
        final var monitor = new MonitorCall(
                "holdDestination(" + session.getWebUser().getName() + "," + destinationName + "," + graceful + ")");
        final var cache = managementInterface.holdDestination(session, destinationName, graceful);
        MasterManager.updateCache(cache);
        return monitor.done(cache);
    }

    /**
     * {@inheritDoc}
     *
     * Hold all destinations.
     */
    @Override
    public void holdAllDestinations(final ECpdsSession session, final boolean graceful)
            throws MasterException, RemoteException {
        if (session == null) {
            throw new MasterException("Invalid parameter(s) for holdAllDestinations");
        }
        final var monitor = new MonitorCall(
                "holdAllDestinations(" + session.getWebUser().getName() + "," + graceful + ")");
        managementInterface.holdAllDestinations(session, graceful);
        MasterManager.resetCaches();
        monitor.done();
    }

    /**
     * {@inheritDoc}
     *
     * Checks if TOTP authentication is active on the MasterServer.
     */
    @Override
    public boolean isTotpActive() throws RemoteException {
        final var monitor = new MonitorCall("isTotpActive()");
        return monitor.done(managementInterface.isTotpActive());
    }

    /**
     * {@inheritDoc}
     *
     * Transfer status update allowed.
     */
    @Override
    public boolean transferStatusUpdateAllowed(final long id, final String code)
            throws MasterException, RemoteException {
        if (id < 0 || isEmpty(code)) {
            throw new MasterException("Invalid parameter(s) for transferStatusUpdateAllowed");
        }
        final var monitor = new MonitorCall("transferStatusUpdateAllowed(" + id + "," + code + ")");
        return monitor.done(managementInterface.transferStatusUpdateAllowed(id, code));
    }

    /**
     * {@inheritDoc}
     *
     * Update transfer status.
     */
    @Override
    public boolean updateTransferStatus(final ECpdsSession session, final long id, final String code)
            throws MasterException, RemoteException {
        if (session == null || id < 0 || isEmpty(code)) {
            throw new MasterException("Invalid parameter(s) for updateTransferStatus");
        }
        final var monitor = new MonitorCall(
                "updateTransferStatus(" + session.getWebUser().getName() + "," + id + "," + code + ")");
        return monitor.done(managementInterface.updateTransferStatus(session, id, code));
    }

    /**
     * {@inheritDoc}
     *
     * Reset transfer schedule date.
     */
    @Override
    public void resetTransferScheduleDate(final ECpdsSession session, final long id)
            throws MasterException, DataBaseException, RemoteException {
        if (session == null || id < 0) {
            throw new MasterException("Invalid parameter(s) for resetTransferScheduleDate");
        }
        final var monitor = new MonitorCall(
                "resetTransferScheduleDate(" + session.getWebUser().getName() + "," + id + ")");
        managementInterface.resetTransferScheduleDate(session, id);
        monitor.done();
    }

    /**
     * {@inheritDoc}
     *
     * Update transfer priority.
     */
    @Override
    public void updateTransferPriority(final ECpdsSession session, final long id, final int priority)
            throws MasterException, DataBaseException, RemoteException {
        if (session == null || id < 0) {
            throw new MasterException("Invalid parameter(s) for updateTransferPriority");
        }
        final var monitor = new MonitorCall(
                "updateTransferPriority(" + session.getWebUser().getName() + "," + id + "," + priority + ")");
        managementInterface.updateTransferPriority(session, id, priority);
        monitor.done();
    }

    /**
     * {@inheritDoc}
     *
     * Update expiry time.
     */
    @Override
    public void updateExpiryTime(final ECpdsSession session, final long id, final Timestamp timestamp)
            throws MasterException, DataBaseException, RemoteException {
        if (session == null || id < 0 || timestamp == null) {
            throw new MasterException("Invalid parameter(s) for updateExpiryTime");
        }
        final var monitor = new MonitorCall("updateExpiryTime(" + session.getWebUser().getName() + "," + id + ","
                + Format.formatTime(timestamp) + ")");
        managementInterface.updateExpiryTime(session, id, timestamp);
        monitor.done();
    }

    /**
     * {@inheritDoc}
     *
     * Transfer.
     */
    @Override
    public long transfer(final ECpdsSession session, final byte[] bytes, final Host host, final String target,
            final long remotePosn) throws MasterException, DataBaseException, IOException {
        if (session == null || bytes == null || host == null || isEmpty(target)) {
            throw new MasterException("Invalid parameter(s) for transfer");
        }
        final var monitor = new MonitorCall("transfer(" + session.getWebUser().getName() + ",bytes[]," + host.getName()
                + "," + target + "," + remotePosn + ")");
        return monitor.done(managementInterface.transfer(session, bytes, host, target, remotePosn));
    }

    /**
     * {@inheritDoc}
     *
     * Gets the host report.
     */
    @Override
    public String getHostReport(final ECpdsSession session, final Host proxy, final Host host)
            throws MasterException, DataBaseException, IOException {
        if (session == null || proxy == null || host == null) {
            throw new MasterException("Invalid parameter(s) for getHostReport");
        }
        final var monitor = new MonitorCall(
                "getHostReport(" + session.getWebUser().getName() + "," + proxy.getName() + "," + host.getName() + ")");
        return monitor.done(managementInterface.getHostReport(session, proxy, host));
    }

    /**
     * {@inheritDoc}
     *
     * Clean data window.
     */
    @Override
    public void cleanDataWindow(final ECpdsSession session, final Host host)
            throws MasterException, DataBaseException, IOException {
        if (session == null || host == null) {
            throw new MasterException("Invalid parameter(s) for cleanDataWindow");
        }
        final var monitor = new MonitorCall(
                "cleanDataWindow(" + session.getWebUser().getName() + "," + host.getName() + ")");
        managementInterface.cleanDataWindow(session, host);
        monitor.done();
    }

    /**
     * {@inheritDoc}
     *
     * Reset transfer statistics.
     */
    @Override
    public void resetTransferStatistics(final ECpdsSession session, final Host host)
            throws MasterException, DataBaseException, IOException {
        if (session == null || host == null) {
            throw new MasterException("Invalid parameter(s) for resetTransferStatistics");
        }
        final var monitor = new MonitorCall(
                "resetHostStats(" + session.getWebUser().getName() + "," + host.getName() + ")");
        managementInterface.resetTransferStatistics(session, host);
        monitor.done();
    }

    /**
     * {@inheritDoc}
     *
     * Gets the mover report.
     */
    @Override
    public String getMoverReport(final ECpdsSession session, final Host proxy)
            throws MasterException, DataBaseException, IOException {
        if (session == null || proxy == null) {
            throw new MasterException("Invalid parameter(s) for getMoverReport");
        }
        final var monitor = new MonitorCall(
                "getMoverReport(" + session.getWebUser().getName() + "," + proxy.getName() + ")");
        return monitor.done(managementInterface.getMoverReport(session, proxy));
    }

    /**
     * {@inheritDoc}
     *
     * Gets the report.
     */
    @Override
    public String getReport(final ECpdsSession session, final Host host)
            throws MasterException, DataBaseException, IOException {
        if (session == null || host == null) {
            throw new MasterException("Invalid parameter(s) for getReport");
        }
        final var monitor = new MonitorCall("getReport(" + session.getWebUser().getName() + "," + host.getName() + ")");
        return monitor.done(managementInterface.getReport(session, host));
    }

    /**
     * {@inheritDoc}
     *
     * Gets the output.
     */
    @Override
    public RemoteInputStream getOutput(final ECpdsSession session, final Host host)
            throws MasterException, DataBaseException, IOException {
        if (session == null || host == null) {
            throw new MasterException("Invalid parameter(s) for getOutput");
        }
        final var monitor = new MonitorCall("getOutput(" + session.getWebUser().getName() + "," + host.getName() + ")");
        return monitor.done(managementInterface.getOutput(session, host));
    }

    /**
     * {@inheritDoc}
     *
     * Execute a Directory script on the DataMover for the given host.
     */
    @Override
    public String execDirScript(final ECpdsSession session, final Host host, final String script)
            throws MasterException, DataBaseException, IOException {
        if (session == null || host == null || script == null) {
            throw new MasterException("Invalid parameter(s) for execDirScript");
        }
        final var monitor = new MonitorCall(
                "execDirScript(" + session.getWebUser().getName() + "," + host.getName() + ")");
        return monitor.done(managementInterface.execDirScript(session, host, script));
    }

    /**
     * {@inheritDoc}
     *
     * Resolve all static placeholder tokens in a plain-text Directory field.
     */
    @Override
    public String resolveDirText(final ECpdsSession session, final Host host, final String text)
            throws MasterException, DataBaseException, IOException {
        if (session == null || host == null || text == null) {
            throw new MasterException("Invalid parameter(s) for resolveDirText");
        }
        final var monitor = new MonitorCall(
                "resolveDirText(" + session.getWebUser().getName() + "," + host.getName() + ")");
        return monitor.done(managementInterface.resolveDirText(session, host, text));
    }

    /**
     * {@inheritDoc}
     *
     * Resolve all static and transfer-specific placeholder tokens in a plain-text Directory field.
     */
    @Override
    public String resolveDirText(final ECpdsSession session, final Host host, final String text,
            final String transferId, final String valuesJson) throws MasterException, DataBaseException, IOException {
        if (session == null || host == null || text == null) {
            throw new MasterException("Invalid parameter(s) for resolveDirText");
        }
        final var monitor = new MonitorCall(
                "resolveDirText(" + session.getWebUser().getName() + "," + host.getName() + ")");
        return monitor.done(managementInterface.resolveDirText(session, host, text, transferId, valuesJson));
    }

    /**
     * {@inheritDoc}
     *
     * Fetch the raw content of a remote URL/path via the host's configured ECtrans module on the DataMover.
     */
    @Override
    public String fetchUrlContent(final ECpdsSession session, final Host host, final String source, final int maxBytes)
            throws MasterException, DataBaseException, IOException {
        if (session == null || host == null || source == null || source.isBlank()) {
            throw new MasterException("Invalid parameter(s) for fetchUrlContent");
        }
        final var monitor = new MonitorCall(
                "fetchUrlContent(" + session.getWebUser().getName() + "," + host.getName() + ")");
        return monitor.done(managementInterface.fetchUrlContent(session, host, source, maxBytes));
    }

    @Override
    public boolean isAcquisitionRunning(final ECpdsSession session, final Host host) {
        if (session == null || host == null) {
            return false;
        }
        try {
            return managementInterface.isAcquisitionRunning(session, host);
        } catch (final RemoteException e) {
            return false;
        }
    }

    /**
     * {@inheritDoc}
     *
     * Trigger acquisition for the given Host immediately.
     */
    @Override
    public void triggerAcquisition(final ECpdsSession session, final Host host) {
        if (session == null || host == null) {
            return;
        }
        try {
            managementInterface.triggerAcquisition(session, host);
        } catch (final RemoteException ignored) {
        }
    }

    /**
     * {@inheritDoc}
     *
     * Interrupt acquisition.
     */
    @Override
    public void interruptAcquisition(final ECpdsSession session, final Host host) {
        if (session == null || host == null) {
            return;
        }
        try {
            managementInterface.interruptAcquisition(session, host);
        } catch (final RemoteException ignored) {
        }
    }

    /**
     * {@inheritDoc}
     *
     * Gets the report.
     */
    @Override
    public String getReport(final ECpdsSession session, final TransferServer server)
            throws MasterException, DataBaseException, IOException {
        if (session == null || server == null) {
            throw new MasterException("Invalid parameter(s) for getReport");
        }
        final var monitor = new MonitorCall(
                "getReport(" + session.getWebUser().getName() + "," + server.getName() + ")");
        return monitor.done(managementInterface.getReport(session, server));
    }

    /**
     * {@inheritDoc}
     *
     * Update host.
     */
    @Override
    public Host updateHost(final ECpdsSession session, Host host)
            throws MasterException, DataBaseException, RemoteException {
        if (session == null || host == null) {
            throw new MasterException("Invalid parameter(s) for updateHost");
        }
        final var monitor = new MonitorCall(
                "updateHost(" + session.getWebUser().getName() + "," + host.getName() + ")");
        host = managementInterface.updateHost(session, host);
        MasterManager.updateCache(host);
        return monitor.done(host);
    }

    /**
     * {@inheritDoc}
     *
     * Update transfer monitoring value.
     */
    @Override
    public void updateTransferMonitoringValue(final ECpdsSession session, final MonitoringValue value)
            throws MasterException, DataBaseException, RemoteException {
        if (session == null || value == null) {
            throw new MasterException("Invalid parameter(s) for updateTransferMonitoringValue");
        }
        final var monitor = new MonitorCall(
                "updateTransferMonitoringValue(" + session.getWebUser().getName() + "," + value.getId() + ")");
        managementInterface.updateTransferMonitoringValue(session, value);
        monitor.done();
    }

    /**
     * {@inheritDoc}
     *
     * Update file monitoring value.
     */
    @Override
    public void updateFileMonitoringValue(final ECpdsSession session, final MonitoringValue value)
            throws MasterException, DataBaseException, RemoteException {
        if (session == null || value == null) {
            throw new MasterException("Invalid parameter(s) for updateFileMonitoringValue");
        }
        final var monitor = new MonitorCall(
                "updateFileMonitoringValue(" + session.getWebUser().getName() + "," + value.getId() + ")");
        managementInterface.updateFileMonitoringValue(session, value);
        monitor.done();
    }

    /**
     * {@inheritDoc}
     *
     * Shutdown.
     */
    @Override
    public void shutdown(final ECpdsSession session, final boolean graceful, final boolean restart)
            throws MasterException, RemoteException {
        if (session == null) {
            throw new MasterException("Invalid parameter(s) for shutdown");
        }
        final var monitor = new MonitorCall(
                "shutdown(" + session.getWebUser().getName() + "," + graceful + "," + restart + ")");
        managementInterface.shutdown(session, graceful, restart);
        monitor.done();
    }

    /**
     * {@inheritDoc}
     *
     * Removes the transfer method.
     */
    @Override
    public void removeTransferMethod(final ECpdsSession session, final TransferMethod method)
            throws MasterException, DataBaseException, RemoteException {
        if (session == null || method == null) {
            throw new MasterException("Invalid parameter(s) for removeTransferMethod");
        }
        final var monitor = new MonitorCall(
                "removeTransferMethod(" + session.getWebUser().getName() + "," + method.getName() + ")");
        managementInterface.removeTransferMethod(session, method);
        monitor.done();
    }

    /**
     * {@inheritDoc}
     *
     * Removes the E ctrans module.
     */
    @Override
    public void removeECtransModule(final ECpdsSession session, final ECtransModule module)
            throws MasterException, DataBaseException, RemoteException {
        if (session == null || module == null) {
            throw new MasterException("Invalid parameter(s) for removeECtransModule");
        }
        final var monitor = new MonitorCall(
                "removeECtransModule(" + session.getWebUser().getName() + "," + module.getName() + ")");
        managementInterface.removeECtransModule(session, module);
        monitor.done();
    }

    /**
     * {@inheritDoc}
     *
     * Removes the transfer group.
     */
    @Override
    public void removeTransferGroup(final ECpdsSession session, final TransferGroup group)
            throws MasterException, DataBaseException, RemoteException {
        if (session == null || group == null) {
            throw new MasterException("Invalid parameter(s) for removeTransferGroup");
        }
        final var monitor = new MonitorCall(
                "removeTransferGroup(" + session.getWebUser().getName() + "," + group.getName() + ")");
        managementInterface.removeTransferGroup(session, group);
        monitor.done();
    }

    /**
     * {@inheritDoc}
     *
     * Removes the destination.
     */
    @Override
    public void removeDestination(final ECpdsSession session, final String destinationName, final boolean cleanOnly,
            final boolean removeAll) throws MasterException, DataBaseException, RemoteException {
        if (session == null || isEmpty(destinationName)) {
            throw new MasterException("Invalid parameter(s) for removeDestination");
        }
        final var monitor = new MonitorCall("removeDestination(" + session.getWebUser().getName() + ","
                + destinationName + "," + cleanOnly + "," + removeAll + ")");
        managementInterface.removeDestination(session, destinationName, cleanOnly, removeAll);
        if (!cleanOnly) {
            MasterManager.removeFromCache(new Destination(destinationName));
        }
        monitor.done();
    }

    /**
     * {@inheritDoc}
     *
     * Removes the destination.
     */
    @Override
    public void removeDestination(final ECpdsSession session, final String destinationName)
            throws MasterException, DataBaseException, RemoteException {
        if (session == null || isEmpty(destinationName)) {
            throw new MasterException("Invalid parameter(s) for removeDestination");
        }
        managementInterface.removeDestination(session, destinationName);
        MasterManager.removeFromCache(new Destination(destinationName));
    }

    /**
     * {@inheritDoc}
     *
     * Removes the transfer server.
     */
    @Override
    public void removeTransferServer(final ECpdsSession session, final TransferServer server)
            throws MasterException, DataBaseException, RemoteException {
        if (session == null || server == null) {
            throw new MasterException("Invalid parameter(s) for removeTransferServer");
        }
        final var monitor = new MonitorCall(
                "removeTransferServer(" + session.getWebUser().getName() + "," + server.getName() + ")");
        managementInterface.removeTransferServer(session, server);
        monitor.done();
    }

    /**
     * {@inheritDoc}
     *
     * Removes the host.
     */
    @Override
    public void removeHost(final ECpdsSession session, final Host host)
            throws MasterException, DataBaseException, RemoteException {
        if (session == null || host == null) {
            throw new MasterException("Invalid parameter(s) for removeHost");
        }
        final var monitor = new MonitorCall(
                "removeHost(" + session.getWebUser().getName() + "," + host.getName() + ")");
        managementInterface.removeHost(session, host);
        MasterManager.removeFromCache(host);
        monitor.done();
    }

    /**
     * {@inheritDoc}
     *
     * Removes the incoming user.
     */
    @Override
    public void removeIncomingUser(final ECpdsSession session, final IncomingUser user)
            throws MasterException, DataBaseException, RemoteException {
        if (session == null || user == null) {
            throw new MasterException("Invalid parameter(s) for removeIncomingUser");
        }
        final var monitor = new MonitorCall(
                "removeIncomingUser(" + session.getWebUser().getName() + "," + user.getId() + ")");
        managementInterface.removeIncomingUser(session, user);
        MasterManager.removeFromCache(user);
        monitor.done();
    }

    @Override
    public List<PortalSubscriber> getPortalSubscribersByUser(final ECpdsSession session, final String inuId)
            throws MasterException, DataBaseException, RemoteException {
        if (session == null || isEmpty(inuId)) {
            throw new MasterException("Invalid parameter(s) for getPortalSubscribersByUser");
        }
        final var monitor = new MonitorCall(
                "getPortalSubscribersByUser(" + session.getWebUser().getName() + "," + inuId + ")");
        return monitor.done(managementInterface.getPortalSubscribersByUser(session, inuId));
    }

    @Override
    public void updatePortalSubscriber(final ECpdsSession session, final PortalSubscriber sub)
            throws MasterException, DataBaseException, RemoteException {
        if (session == null || sub == null) {
            throw new MasterException("Invalid parameter(s) for updatePortalSubscriber");
        }
        final var monitor = new MonitorCall(
                "updatePortalSubscriber(" + session.getWebUser().getName() + "," + sub.getPsbId() + ")");
        managementInterface.updatePortalSubscriber(session, sub);
        monitor.done();
    }

    @Override
    public void approvePortalSubscriber(final ECpdsSession session, final PortalSubscriber sub)
            throws MasterException, DataBaseException, RemoteException {
        if (session == null || sub == null) {
            throw new MasterException("Invalid parameter(s) for approvePortalSubscriber");
        }
        final var monitor = new MonitorCall(
                "approvePortalSubscriber(" + session.getWebUser().getName() + "," + sub.getPsbId() + ")");
        managementInterface.approvePortalSubscriber(session, sub);
        monitor.done();
    }

    @Override
    public void removePortalSubscriber(final ECpdsSession session, final PortalSubscriber sub)
            throws MasterException, DataBaseException, RemoteException {
        if (session == null || sub == null) {
            throw new MasterException("Invalid parameter(s) for removePortalSubscriber");
        }
        final var monitor = new MonitorCall(
                "removePortalSubscriber(" + session.getWebUser().getName() + "," + sub.getPsbId() + ")");
        managementInterface.removePortalSubscriber(session, sub);
        monitor.done();
    }

    /**
     * {@inheritDoc}
     *
     * Inserts a new portal subscriber.
     */
    @Override
    public String insertPortalSubscriber(final ECpdsSession session, final String inuId, final String email,
            final String name, final String iso) throws MasterException, DataBaseException, RemoteException {
        if (session == null || inuId == null || email == null || name == null) {
            throw new MasterException("Invalid parameter(s) for insertPortalSubscriber");
        }
        final var monitor = new MonitorCall(
                "insertPortalSubscriber(" + session.getWebUser().getName() + "," + inuId + "," + email + ")");
        final var password = managementInterface.insertPortalSubscriber(session, inuId, email, name, iso);
        return monitor.done(password);
    }

    /**
     */
    @Override
    public void removeIncomingPolicy(final ECpdsSession session, final IncomingPolicy policy)
            throws MasterException, DataBaseException, RemoteException {
        if (session == null || policy == null) {
            throw new MasterException("Invalid parameter(s) for removeIncomingPolicy");
        }
        final var monitor = new MonitorCall(
                "removeIncomingPolicy(" + session.getWebUser().getName() + "," + policy.getId() + ")");
        managementInterface.removeIncomingPolicy(session, policy);
        MasterManager.removeFromCache(policy);
        monitor.done();
    }

    /**
     * {@inheritDoc}
     *
     * Removes the data transfer.
     */
    @Override
    public void removeDataTransfer(final ECpdsSession session, final DataTransfer transfer)
            throws MasterException, DataBaseException, RemoteException {
        if (session == null || transfer == null) {
            throw new MasterException("Invalid parameter(s) for removeDataTransfer");
        }
        final var monitor = new MonitorCall(
                "removeDataTransfer(" + session.getWebUser().getName() + "," + transfer.getId() + ")");
        managementInterface.removeDataTransfer(session, transfer);
        monitor.done();
    }

    /**
     * {@inheritDoc}
     *
     * Interrupt data transfer retrieval.
     */
    @Override
    public boolean interruptDataTransferRetrieval(final ECpdsSession session, final long id)
            throws MasterException, RemoteException, DataBaseException {
        if (session == null || id < 0) {
            throw new MasterException("Invalid parameter(s) for interruptDataTransferRetrieval");
        }
        final var monitor = new MonitorCall(
                "interruptDataTransferRetrieval(" + session.getWebUser().getName() + "," + id + ")");
        return monitor.done(managementInterface.interruptDataTransferRetrieval(session, id));
    }

    /**
     * {@inheritDoc}
     *
     * Removes the data file.
     */
    @Override
    public void removeDataFile(final ECpdsSession session, final DataFile file)
            throws MasterException, DataBaseException, RemoteException {
        if (session == null || file == null) {
            throw new MasterException("Invalid parameter(s) for removeDataFile");
        }
        final var monitor = new MonitorCall(
                "removeDataFile(" + session.getWebUser().getName() + "," + file.getId() + ")");
        managementInterface.removeDataFile(session, file);
        monitor.done();
    }

    /**
     * {@inheritDoc}
     *
     * Removes the web user.
     */
    @Override
    public void removeWebUser(final ECpdsSession session, final WebUser user)
            throws MasterException, DataBaseException, RemoteException {
        if (session == null || user == null) {
            throw new MasterException("Invalid parameter(s) for removeWebUser");
        }
        final var monitor = new MonitorCall(
                "removeWebUser(" + session.getWebUser().getName() + "," + user.getName() + ")");
        managementInterface.removeWebUser(session, user);
        monitor.done();
    }

    /**
     * {@inheritDoc}
     *
     * Removes the category.
     */
    @Override
    public void removeCategory(final ECpdsSession session, final Category category)
            throws MasterException, DataBaseException, RemoteException {
        if (session == null || category == null) {
            throw new MasterException("Invalid parameter(s) for removeCategory");
        }
        final var monitor = new MonitorCall(
                "removeCategory(" + session.getWebUser().getName() + "," + category.getId() + ")");
        managementInterface.removeCategory(session, category);
        monitor.done();
    }

    /**
     * {@inheritDoc}
     *
     * Removes the url.
     */
    @Override
    public void removeUrl(final ECpdsSession session, final Url url)
            throws MasterException, DataBaseException, RemoteException {
        if (session == null || url == null) {
            throw new MasterException("Invalid parameter(s) for removeUrl");
        }
        final var monitor = new MonitorCall("removeUrl(" + session.getWebUser().getName() + "," + url.getName() + ")");
        managementInterface.removeUrl(session, url);
        monitor.done();
    }

    /**
     * {@inheritDoc}
     *
     * Resend data transfer events.
     */
    @Override
    public void resendDataTransferEvents(final String root, final DataTransferEventRequest[] dataTransferEventRequests)
            throws RemoteException {
        final long size = dataTransferEventRequests != null ? dataTransferEventRequests.length : 0;
        final var monitor = new MonitorCall(
                "resendDataTransferEvents(" + root + ",DataTransferEventRequest[" + size + "])");
        if (isNotEmpty(root) && size > 0) {
            managementInterface.resendDataTransferEvents(root, dataTransferEventRequests);
        }
        monitor.done();
    }

    /**
     * {@inheritDoc}
     *
     * Exec.
     */
    @Override
    public byte[] exec(final ECpdsSession session, final Map<String, String> environment, final byte[] request,
            final String service) throws MasterException, IOException {
        if (session == null || environment == null || request == null || isEmpty(service)) {
            throw new MasterException("Invalid parameter(s) for exec");
        }
        final var monitor = new MonitorCall("exec(" + session.getWebUser().getName() + ",Map(" + environment.size()
                + "),byte[" + request.length + "]," + service + ")");
        return monitor.done(managementInterface.exec(session, environment, request, service));
    }

    /**
     * {@inheritDoc}
     *
     * Gets the destination scheduler cache.
     */
    @Override
    public DestinationSchedulerCache getDestinationSchedulerCache(final String destinationName)
            throws MasterException, RemoteException {
        if (isEmpty(destinationName)) {
            throw new MasterException("Invalid parameter(s) for getDestinationSchedulerCache");
        }
        final var monitor = new MonitorCall("getDestinationSchedulerCache(" + destinationName + ")");
        final var cache = managementInterface.getDestinationSchedulerCache(destinationName);
        MasterManager.updateCache(cache);
        return monitor.done(cache);
    }

    /**
     * {@inheritDoc}
     *
     * Compute filter efficiency.
     */
    @Override
    public String computeFilterEfficiency(final ECpdsSession session, final String destinationName, final String email,
            final String filter, final long date, final boolean includeStdby, final String pattern)
            throws DataBaseException, MasterException, RemoteException {
        if (session == null || isEmpty(destinationName) || isEmpty(email) || isEmpty(filter)) {
            throw new MasterException("Invalid parameter(s) for computeFilterEfficiency");
        }
        final var monitor = new MonitorCall(
                "computeFilterEfficiency(" + session.getWebUser().getName() + "," + destinationName + "," + email + ","
                        + filter + "," + Format.formatTime(date) + "," + includeStdby + "," + pattern + ")");
        return monitor.done(managementInterface.computeFilterEfficiency(session, destinationName, email, filter, date,
                includeStdby, pattern));
    }

    /**
     * {@inheritDoc}
     *
     * Gets the volume usage.
     */
    @Override
    public Map<String, long[][]> getVolumeUsage(final String groupName) throws MasterException, RemoteException {
        final var monitor = new MonitorCall("getVolumeUsage(" + groupName + ")");
        return monitor.done(managementInterface.getVolumeUsage(groupName));
    }

    /**
     * {@inheritDoc}
     *
     * Gets the mover volume usage.
     */
    @Override
    public Map<String, long[][]> getMoverVolumeUsage(final String moverName) throws MasterException, RemoteException {
        final var monitor = new MonitorCall("getMoverVolumeUsage(" + moverName + ")");
        return monitor.done(managementInterface.getMoverVolumeUsage(moverName));
    }

    @Override
    public Map<String, Long> getMoverVolumeUpdated(final String moverName) throws MasterException, RemoteException {
        return managementInterface.getMoverVolumeUpdated(moverName);
    }

    @Override
    public Map<String, List<StorageVolumeInfo>> getMoverStorageVolumeInfo(final String moverName)
            throws MasterException, RemoteException {
        return managementInterface.getMoverStorageVolumeInfo(moverName);
    }

    @Override
    public java.util.Set<String> getDisabledStorageVolumes() throws MasterException, RemoteException {
        return managementInterface.getDisabledStorageVolumes();
    }

    @Override
    public void setStorageVolumeDisabled(final ECpdsSession session, final String moverName, final int volume,
            final boolean disabled) throws Exception {
        managementInterface.setStorageVolumeDisabled(session, moverName, volume, disabled);
    }

    /**
     * {@inheritDoc}
     *
     * Gets the system topology.
     */
    @Override
    public Map<String, Object> getSystemTopology() throws MasterException, RemoteException {
        final var monitor = new MonitorCall("getSystemTopology()");
        return monitor.done(managementInterface.getSystemTopology());
    }

    @Override
    public Map<String, Object> getSystemPhysicalLocation(final String component)
            throws MasterException, RemoteException {
        return managementInterface.getSystemPhysicalLocation(component);
    }

    /**
     * {@inheritDoc}
     *
     * Gets the destination hosts status.
     */
    @Override
    public java.util.List<Map<String, Object>> getDestinationHostsStatus(final String destinationName)
            throws MasterException, RemoteException {
        final var monitor = new MonitorCall("getDestinationHostsStatus(" + destinationName + ")");
        return monitor.done(managementInterface.getDestinationHostsStatus(destinationName));
    }

    /**
     * {@inheritDoc}
     *
     * Returns availability snapshots for a DataMover.
     */
    @Override
    public java.util.List<long[]> getMoverAvailability(final String moverName, final int hours)
            throws MasterException, RemoteException {
        final var monitor = new MonitorCall("getMoverAvailability(" + moverName + "," + hours + ")");
        return monitor.done(managementInterface.getMoverAvailability(moverName, hours));
    }

    /**
     * {@inheritDoc}
     *
     * Gets the download metrics snapshot.
     */
    @Override
    public Map<String, int[]> getDownloadMetrics() throws MasterException, RemoteException {
        final var monitor = new MonitorCall("getDownloadMetrics()");
        return monitor.done(managementInterface.getDownloadMetrics());
    }

    /**
     * {@inheritDoc}
     *
     * Returns a JSON-encoded certificate snapshot for every connected Data Mover.
     */
    @Override
    public Map<String, String> getHttpCertificatesJson(final ECpdsSession session)
            throws MasterException, RemoteException {
        final var monitor = new MonitorCall("getHttpCertificatesJson(" + session.getWebUser().getName() + ")");
        return monitor.done(managementInterface.getHttpCertificatesJson(session));
    }

    /**
     * {@inheritDoc}
     *
     * Deploys a new TLS certificate to every connected Data Mover.
     */
    @Override
    public void deployHttpCertificateToAllMovers(final ECpdsSession session, final byte[] pkcs12Bytes,
            final String keystorePassword) throws MasterException, RemoteException {
        managementInterface.deployHttpCertificateToAllMovers(session, pkcs12Bytes, keystorePassword);
    }

    /**
     * {@inheritDoc}
     *
     * Returns a JSON-encoded certificate snapshot for every connected Monitor daemon.
     */
    @Override
    public Map<String, String> getMonitorCertificatesJson(final ECpdsSession session)
            throws MasterException, RemoteException {
        final var monitor = new MonitorCall("getMonitorCertificatesJson(" + session.getWebUser().getName() + ")");
        return monitor.done(managementInterface.getMonitorCertificatesJson(session));
    }

    /**
     * {@inheritDoc}
     *
     * Deploys a new TLS certificate to every connected Monitor daemon.
     */
    @Override
    public void deployHttpCertificateToAllMonitors(final ECpdsSession session, final byte[] pkcs12Bytes,
            final String keystorePassword) throws MasterException, RemoteException {
        managementInterface.deployHttpCertificateToAllMonitors(session, pkcs12Bytes, keystorePassword);
    }

    /** {@inheritDoc} */
    @Override
    public void deployHttpCertificateToMover(final ECpdsSession session, final String moverName,
            final byte[] pkcs12Bytes, final String keystorePassword) throws MasterException, RemoteException {
        managementInterface.deployHttpCertificateToMover(session, moverName, pkcs12Bytes, keystorePassword);
    }

    /** {@inheritDoc} */
    @Override
    public void deployHttpCertificateToMonitor(final ECpdsSession session, final String monitorName,
            final byte[] pkcs12Bytes, final String keystorePassword) throws MasterException, RemoteException {
        managementInterface.deployHttpCertificateToMonitor(session, monitorName, pkcs12Bytes, keystorePassword);
    }

    @Override
    public void reloadHttpCertificateOnAllMovers(final ECpdsSession session) throws MasterException, RemoteException {
        managementInterface.reloadHttpCertificateOnAllMovers(session);
    }

    @Override
    public void reloadHttpCertificateOnAllMonitors(final ECpdsSession session) throws MasterException, RemoteException {
        managementInterface.reloadHttpCertificateOnAllMonitors(session);
    }

    @Override
    public void reloadHttpCertificateOnMover(final ECpdsSession session, final String moverName)
            throws MasterException, RemoteException {
        managementInterface.reloadHttpCertificateOnMover(session, moverName);
    }

    @Override
    public void reloadHttpCertificateOnMonitor(final ECpdsSession session, final String monitorName)
            throws MasterException, RemoteException {
        managementInterface.reloadHttpCertificateOnMonitor(session, monitorName);
    }

    /** {@inheritDoc} */
    @Override
    public String getOverallCertStatus() throws MasterException, RemoteException {
        return managementInterface.getOverallCertStatus();
    }

    /** {@inheritDoc} */
    @Override
    public boolean hasUnreviewedFeedback() throws MasterException, RemoteException {
        return managementInterface.hasUnreviewedFeedback();
    }

    /** {@inheritDoc} */
    @Override
    public void invalidateUnreviewedFeedbackCache() throws MasterException, RemoteException {
        managementInterface.invalidateUnreviewedFeedbackCache();
    }

    /** {@inheritDoc} */
    @Override
    public LiveTransferSample[] getLiveTransfers() throws RemoteException {
        return managementInterface.getLiveTransfers();
    }

    @Override
    public SchedulerTrafficSnapshot getSchedulerTraffic(final String type) throws RemoteException {
        return managementInterface.getSchedulerTraffic(type);
    }

    @Override
    public Map<String, Object> getMQTTActivity(final ECpdsSession session, final long since, final String destination,
            final String topic, final String status, final int offset) throws Exception {
        return managementInterface.getMQTTActivity(session, since, destination, topic, status, offset);
    }

    @Override
    public OperationalEventJournalStatus getOperationalEventJournalStatus(final ECpdsSession session,
            final boolean includeQueue) throws Exception {
        return managementInterface.getOperationalEventJournalStatus(session, includeQueue);
    }

    @Override
    public void setOperationalEventCollectionPaused(final ECpdsSession session, final boolean paused) throws Exception {
        managementInterface.setOperationalEventCollectionPaused(session, paused);
    }

    @Override
    public void setOperationalEventDeliveryPaused(final ECpdsSession session, final boolean paused) throws Exception {
        managementInterface.setOperationalEventDeliveryPaused(session, paused);
    }

    @Override
    public long discardOperationalEventJournal(final ECpdsSession session) throws Exception {
        return managementInterface.discardOperationalEventJournal(session);
    }

    /** {@inheritDoc} */
    @Override
    public double[] getLiveTransferOrigin() throws RemoteException {
        return managementInterface.getLiveTransferOrigin();
    }

    /** {@inheritDoc} */
    @Override
    public double[] getAutomaticLiveTransferOrigin() throws RemoteException {
        return managementInterface.getAutomaticLiveTransferOrigin();
    }

    /** {@inheritDoc} */
    @Override
    public String getLiveTransferOriginHost() throws RemoteException {
        return managementInterface.getLiveTransferOriginHost();
    }

    /** {@inheritDoc} */
    @Override
    public long getLiveTransferBytes24h() throws RemoteException {
        return managementInterface.getLiveTransferBytes24h();
    }

    /** {@inheritDoc} */
    @Override
    public long getLiveTransferBytes24h(final String direction) throws RemoteException {
        return managementInterface.getLiveTransferBytes24h(direction);
    }

    @Override
    public java.util.Map<String, Long> getLiveTransferBytes24hByType() throws RemoteException {
        return managementInterface.getLiveTransferBytes24hByType();
    }

    /** {@inheritDoc} */
    @Override
    public String[] getActiveProxyHostNames() throws RemoteException {
        return managementInterface.getActiveProxyHostNames();
    }

    /** {@inheritDoc} */
    @Override
    public ProxyHostStatus[] getEnabledProxyHosts() throws RemoteException {
        return managementInterface.getEnabledProxyHosts();
    }

    /** {@inheritDoc} */
    @Override
    public Map<String, GeoPoint> getGeoLocations(final String[] hostNames) throws RemoteException {
        return managementInterface.getGeoLocations(hostNames);
    }

    /** {@inheritDoc} */
    @Override
    public long[] getDataPortalActivity() throws RemoteException {
        return managementInterface.getDataPortalActivity();
    }
}
