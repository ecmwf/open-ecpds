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

import static ecmwf.common.text.Util.isNotEmpty;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.rmi.RemoteException;
import java.rmi.server.ServerNotActiveException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;

import javax.management.timer.Timer;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import ecmwf.common.callback.CallBackObject;
import ecmwf.common.callback.RemoteInputStream;
import ecmwf.common.database.Association;
import ecmwf.common.database.Category;
import ecmwf.common.database.DataBaseCursor;
import ecmwf.common.database.DataBaseException;
import ecmwf.common.database.DataFile;
import ecmwf.common.database.DataTransfer;
import ecmwf.common.database.Destination;
import ecmwf.common.database.ECpdsBase;
import ecmwf.common.database.ECtransModule;
import ecmwf.common.database.Host;
import ecmwf.common.database.IncomingAssociation;
import ecmwf.common.database.IncomingPolicy;
import ecmwf.common.database.IncomingUser;
import ecmwf.common.database.MonitoringValue;
import ecmwf.common.database.PortalSubscriber;
import ecmwf.common.database.TransferGroup;
import ecmwf.common.ectrans.ECtransGroups;
import ecmwf.common.ectrans.ECtransOptions;
import ecmwf.common.database.TransferMethod;
import ecmwf.common.database.TransferServer;
import ecmwf.common.database.StorageVolumeInfo;
import ecmwf.common.database.Url;
import ecmwf.common.database.WebUser;
import ecmwf.common.monitor.MonitorException;
import ecmwf.common.monitor.MonitorManager;
import ecmwf.common.plugin.PluginEvent;
import ecmwf.common.rmi.SocketConfig;
import ecmwf.common.technical.Cnf;
import ecmwf.common.technical.ExecutorManager;
import ecmwf.common.technical.ExecutorRunnable;
import ecmwf.common.technical.StreamPlugThread;
import ecmwf.common.text.Format;
import ecmwf.ecpds.master.transfer.DestinationOption;
import ecmwf.ecpds.master.transfer.HostOption;
import ecmwf.ecpds.master.transfer.StatusFactory;
import ecmwf.ecpds.master.transfer.TransferScheduler;
import ecmwf.ecpds.master.transfer.TransferServerProvider;

/**
 * The Class ManagementImpl.
 */
final class ManagementImpl extends CallBackObject implements ManagementInterface {
    @Override
    public ecmwf.ecpds.api.PersonalTokens.Policy getPersonalTokenPolicy(final ECpdsSession session) throws Exception {
        return master.personalTokens().policy(master.personalTokenActor(session, interactiveOrigin()));
    }

    @Override
    public ecmwf.ecpds.api.PersonalTokens.Activity getPersonalTokenActivity(final ECpdsSession session)
            throws Exception {
        return ApiUsage.of(master.personalTokenActor(session, interactiveOrigin()));
    }

    @Override
    public List<ecmwf.ecpds.api.PersonalTokens.Token> listPersonalTokens(final ECpdsSession session) throws Exception {
        return master.personalTokens().list(master.personalTokenActor(session, interactiveOrigin()));
    }

    @Override
    public ecmwf.ecpds.api.PersonalTokens.Issued createPersonalToken(final ECpdsSession session, final String name,
            final int days, final String resource) throws Exception {
        return master.personalTokens().create(master.personalTokenActor(session, interactiveOrigin()), name, days,
                resource);
    }

    @Override
    public ecmwf.ecpds.api.Pairing.Description describePairing(final ECpdsSession session, final String code)
            throws Exception {
        return master.pairing().describe(master.personalTokenActor(session, interactiveOrigin()), code);
    }

    @Override
    public void decidePairing(final ECpdsSession session, final String code, final boolean approve)
            throws Exception {
        master.pairing().decide(master.personalTokenActor(session, interactiveOrigin()), code, approve);
    }

    @Override
    public boolean revokePersonalToken(final ECpdsSession session, final String tokenId) throws Exception {
        return master.personalTokens().revoke(master.personalTokenActor(session, interactiveOrigin()), tokenId);
    }

    /** The administrator who asks, once the session and the permission of the path are checked. */
    private String tokenAdministrator(final ECpdsSession session, final String owner, final String suffix)
            throws Exception {
        final var admin = master.personalTokenActor(session, interactiveOrigin());
        if (owner == null || !owner.matches("[A-Za-z0-9_.@:-]{1,128}")
                || !master.getECpdsBase().hasOperationalAccess(admin, "/do/user/user/apitokens/" + owner + suffix))
            throw new ecmwf.ecpds.api.OperationalApi.ApiException(ecmwf.ecpds.api.OperationalApi.Error.FORBIDDEN);
        return admin;
    }

    @Override
    public ecmwf.ecpds.api.PersonalTokens.UserView getUserPersonalTokens(final ECpdsSession session, final String owner)
            throws Exception {
        tokenAdministrator(session, owner, "");
        final var tokens = master.personalTokens();
        return new ecmwf.ecpds.api.PersonalTokens.UserView(tokens.policy(owner), ApiUsage.of(owner),
                tokens.list(owner));
    }

    @Override
    public int revokeUserPersonalTokens(final ECpdsSession session, final String owner, final String tokenId)
            throws Exception {
        final var admin = tokenAdministrator(session, owner, "/revoke");
        return master.personalTokens().revokeFor(admin, owner, tokenId);
    }

    /** The Constant serialVersionUID. */
    private static final long serialVersionUID = 580759094520010493L;

    /** The Constant _log. */
    private static final transient Logger _log = LogManager.getLogger(ManagementImpl.class);

    /** The master. */
    private final transient MasterServer master;

    /** The base. */
    private final transient ECpdsBase base;

    /** The destination caches. */
    private final transient Map<String, DestinationCache> destinationCaches = new ConcurrentHashMap<>();

    /** The destination caches last update. */
    private transient long destinationCachesLastUpdate = -1;

    /** The contacts cache. */
    private final transient Map<String, String> contactsCache = new ConcurrentHashMap<>();

    /** The ATTACHMENTS_DIR. */
    private static final transient String ATTACHMENTS_DIR = Cnf.at("Server", "attachments", "/tmp/ecpds-attachments")
            + File.separator;

    /** The Constant METADATA_RELOAD. */
    private static final transient long METADATA_RELOAD = Cnf.durationAt("MetaData", "reload", 24 * Timer.ONE_HOUR);

    /**
     * How long the cached overall certificate status is considered fresh. After this interval the next call to
     * {@link #getOverallCertStatus()} will trigger a fresh RMI fan-out to all movers and monitors.
     */
    private static final transient long CERT_STATUS_TTL = Timer.ONE_HOUR;

    /**
     * How long {@link #_callWithTimeout(java.util.concurrent.Callable, Object)} waits for a single live RMI probe (e.g.
     * a Data Mover or Monitor's {@code getNetworkPluginInfos()}) before giving up on it and returning the supplied
     * fallback instead. Bounds the worst case for {@link #getSystemTopology()}: without this, a single unreachable/hung
     * component (stale TCP connection, firewalled network path, etc.) could block that whole per-item RMI call more or
     * less indefinitely, and since deployments with many movers/monitors are proportionally more likely to have at
     * least one such connection at any given time, the risk of the overall topology response stalling grows with the
     * size of the estate, not just with an individual bad actor.
     */
    private static final transient long TOPOLOGY_PROBE_TIMEOUT_MS = Cnf.durationAt("Server",
            "systemTopologyProbeTimeout", 3 * Timer.ONE_SECOND);

    /**
     * Small daemon-thread pool dedicated to bounding the live RMI probes made by {@link #getSystemTopology()}. Kept
     * separate from any other executor in this class so a burst of slow/hung probes (e.g. many Data Movers timing out
     * at once) cannot starve unrelated work; sized generously since these tasks are short-lived and I/O-bound (either
     * they return almost immediately, or they are abandoned after {@link #TOPOLOGY_PROBE_TIMEOUT_MS}).
     */
    private static final transient java.util.concurrent.ExecutorService TOPOLOGY_PROBE_EXECUTOR = java.util.concurrent.Executors
            .newCachedThreadPool(runnable -> {
                final var thread = new Thread(runnable, "TopologyProbe");
                thread.setDaemon(true);
                return thread;
            });

    /**
     * Cached overall certificate status: "OK", "WARNING" (self-signed or expiring soon), or "ERROR" (expired). Volatile
     * so that reads from different threads always see the latest value without requiring synchronisation on the read
     * path.
     */
    private volatile String certStatusCache = "UNKNOWN";

    /** Timestamp (ms) of the last {@link #certStatusCache} refresh. Zero forces an immediate refresh. */
    private volatile long certStatusCacheTime = 0L;

    /** How long the unreviewed-feedback flag is considered fresh. Short TTL so the dot disappears promptly. */
    private static final transient long FEEDBACK_STATUS_TTL = 5 * Timer.ONE_MINUTE;

    /** Cached flag: true if at least one feedback entry has not been reviewed. */
    private volatile boolean unreviewedFeedbackCache = false;

    /** Timestamp (ms) of the last {@link #unreviewedFeedbackCache} refresh. Zero forces an immediate refresh. */
    private volatile long unreviewedFeedbackCacheTime = 0L;

    /** Pre-compiled pattern to extract the "email" field from a JSON object without a Jackson dependency. */
    private static final transient Pattern _JSON_EMAIL_PATTERN = Pattern.compile("\"email\"\\s*:\\s*\"([^\"\\\\]*)\"");

    /** The Constant METADATA_MISSING_CONTACTS. */
    private static final transient String METADATA_MISSING_CONTACTS = Cnf.at("MetaData", "missingContactsMail", "");

    /** The contacts cache last update. */
    private transient long contactsCacheLastUpdate = -1;

    /**
     * Instantiates a new management impl.
     *
     * @param master
     *            the master
     *
     * @throws RemoteException
     *             the remote exception
     */
    ManagementImpl(final MasterServer master) throws RemoteException {
        this.master = master;
        this.base = master.getECpdsBase();
    }

    @Override
    public void sendNotificationEmail(final String from, final String to, final String cc, final String bcc,
            final String subject, final String body) throws RemoteException {
        try {
            master.sendECpdsNotificationEmail(from, to, cc, bcc, subject, body);
        } catch (final RuntimeException e) {
            throw Format.getRemoteException("sendNotificationEmail", e);
        }
    }

    /**
     * Gets the contacts.
     *
     * @return the contacts
     *
     * @throws MasterException
     *             the master exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public Map<String, String> getContacts() throws MasterException, IOException {
        return getContacts(false);
    }

    /**
     * {@inheritDoc}
     *
     * Forces the contacts cache to reload on next access.
     */
    @Override
    public void refreshContactsCache() {
        synchronized (contactsCache) {
            contactsCacheLastUpdate = -1;
        }
        _log.debug("refreshContactsCache: contacts cache invalidated");
    }

    /**
     * Gets the destination names for contact.
     *
     * Get the destination names which follow the provided rules for the email addresses in their contacts!
     *
     * @param rules
     *            the rules
     * @param caseSensitive
     *            the case sensitive
     *
     * @return the destination names for contact
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public List<String> getDestinationNamesForContact(final List<Map.Entry<String, String>> rules,
            final boolean caseSensitive) throws IOException {
        final var names = new ArrayList<String>();
        for (final Map.Entry<String, String> rule : rules) {
            for (final Map.Entry<String, String> entries : loadContactsFromDB().entrySet()) {
                for (final String value : entries.getValue().split(",")) {
                    if (matchesRule(rule, value, caseSensitive)) {
                        names.add(entries.getKey());
                    }
                }
            }
        }
        return names;
    }

    /**
     * Matches rule.
     *
     * @param operator
     *            the operator
     * @param email
     *            the email
     * @param caseSensitive
     *            the case sensitive
     *
     * @return true, if successful
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private static boolean matchesRule(final Map.Entry<String, String> operator, final String email,
            final boolean caseSensitive) throws IOException {
        if ("=".equals(operator.getKey())) {
            return matchesPattern(operator.getValue(), email, caseSensitive);
        }
        // Operator not recognized or allowed!
        throw new IOException("Only operator '=' is allowed for rule 'email'");
    }

    /**
     * Matches pattern.
     *
     * @param pattern
     *            the pattern (supports * and ? wildcards; all other regex metacharacters are treated as literals)
     * @param email
     *            the email
     * @param caseSensitive
     *            whether matching is case-sensitive
     *
     * @return true, if successful
     */
    private static boolean matchesPattern(final String pattern, final String email, final boolean caseSensitive) {
        // Only * (any chars) and ? (one char) are supported as wildcards; all other
        // regex metacharacters in the pattern are treated as literals.
        // % and _ are accepted as SQL-LIKE aliases for * and ? respectively.
        final var sb = new StringBuilder();
        for (var i = 0; i < pattern.length(); i++) {
            final var c = pattern.charAt(i);
            if (c == '*' || c == '%') {
                sb.append(".*");
            } else if (c == '?' || c == '_') {
                sb.append('.');
            } else {
                sb.append(Pattern.quote(String.valueOf(c)));
            }
        }
        final int flags = caseSensitive ? 0 : Pattern.CASE_INSENSITIVE;
        return Pattern.compile(sb.toString(), flags).matcher(email).matches();
    }

    /**
     * Loads contact email addresses from the destination metadata DB.
     *
     * @return the hash map of destination name to comma-separated email addresses
     */
    private HashMap<String, String> loadContactsFromDB() {
        final var contacts = new HashMap<String, String>();
        try {
            final var emailFields = new java.util.HashMap<Integer, ecmwf.common.database.DestinationMetaField>();
            for (final var field : base.getDestinationMetaFields()) {
                final var type = field.getType();
                if ("email".equals(type) || "contact".equals(type) || "mail-group".equals(type)) {
                    emailFields.put(field.getId(), field);
                }
            }
            if (emailFields.isEmpty()) {
                return contacts;
            }
            final var fieldTypes = base.getDestinationMetaFieldTypeMap();
            for (final Destination d : base.getDestinationArray()) {
                if (!d.getActive()) {
                    continue;
                }
                final var name = d.getName();
                final var emails = new java.util.LinkedHashSet<String>();
                final var rawValues = new java.util.ArrayList<String>();
                for (final var field : emailFields.values()) {
                    final var allowedTypes = fieldTypes.get(field.getId());
                    if (!field.getEditable()
                            && (allowedTypes == null || allowedTypes.isEmpty() || allowedTypes.contains(d.getType()))) {
                        rawValues.add(field.getDefaultValue());
                    }
                }
                for (final var val : base.getDestinationMetaValuesByDestination(name)) {
                    final var field = emailFields.get(val.getFieldId());
                    final var allowedTypes = fieldTypes.get(val.getFieldId());
                    if (field != null && field.getEditable()
                            && (allowedTypes == null || allowedTypes.isEmpty() || allowedTypes.contains(d.getType()))) {
                        rawValues.add(val.getValue());
                    }
                }
                for (final var raw : rawValues) {
                    if (raw == null || raw.isBlank()) {
                        continue;
                    }
                    // Extract email: try JSON {"email":"..."} first, then treat as plain address
                    final var trimmed = raw.trim();
                    if (trimmed.startsWith("{")) {
                        final var m = _JSON_EMAIL_PATTERN.matcher(trimmed);
                        if (m.find()) {
                            final var e = m.group(1).trim();
                            if (!e.isEmpty()) {
                                emails.add(e);
                            }
                        }
                    } else if (trimmed.contains("@")) {
                        emails.add(trimmed);
                    }
                }
                if (!emails.isEmpty()) {
                    contacts.put(name, String.join(",", emails));
                }
            }
            _log.debug("loadContactsFromDB: contacts updated for {} Destination(s)", contacts.size());
        } catch (final Exception e) {
            throw new IllegalStateException("Destination contacts are unavailable", e);
        }
        return contacts;
    }

    /**
     * Gets the contacts.
     *
     * Retrieve the contacts. If reload is true or the cache is expired then get it from the configuration files.
     * Otherwise the information is read from the cache!
     *
     * @param reload
     *            the reload
     *
     * @return the contacts
     */
    public Map<String, String> getContacts(final boolean reload) {
        final var monitor = new MonitorCall("getContacts()");
        synchronized (contactsCache) {
            if (reload || contactsCacheLastUpdate == -1
                    || System.currentTimeMillis() - contactsCacheLastUpdate > METADATA_RELOAD) {
                final var current = loadContactsFromDB();
                contactsCache.clear();
                contactsCache.putAll(current);
                contactsCacheLastUpdate = System.currentTimeMillis();
                if (METADATA_MISSING_CONTACTS.length() > 0) {
                    // Let's build the list of missing contacts per type of Destination for the
                    // sending of the email!
                    final Map<Integer, StringBuilder> perType = new HashMap<>();
                    for (final Destination d : master.getDataBase().getDestinationArray()) {
                        final var name = d.getName();
                        if (d.getActive() && d.getMonitor() && !contactsCache.containsKey(name)) {
                            _log.debug("Missing contact for Destination {}", name);
                            final var missingContacts = perType.computeIfAbsent(d.getType(), _ -> new StringBuilder());
                            missingContacts.append("\n").append("Destination ").append(name);
                            // Only append the comment if it is not empty!
                            final var comment = d.getComment();
                            if (isNotEmpty(comment)) {
                                missingContacts.append(" (").append(comment.trim()).append(")");
                            }

                        }
                    }
                    // Now let's build the full list organized per Destination type!
                    final var missingContacts = new StringBuilder();
                    for (final Integer type : perType.keySet()) {
                        missingContacts.append("\n\n").append(DestinationOption.getLabel(type)).append("\n")
                                .append(perType.get(type));
                    }
                    // Did we found anything to report?
                    if (missingContacts.length() > 0) {
                        master.sendECpdsMessage(METADATA_MISSING_CONTACTS, "Missing contacts",
                                "Contacts are missing for the following Destination(s):\n\n----------"
                                        + missingContacts.toString() + "\n----------\n");
                    }
                }
            }
            return monitor.done(new HashMap<>(contactsCache));
        }
    }

    /**
     * Gets the destination caches.
     *
     * @return the destination caches
     *
     * @throws MonitorException
     *             the monitor exception
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public Map<String, DestinationCache> getDestinationCaches()
            throws MonitorException, MasterException, DataBaseException, RemoteException {
        final var monitor = new MonitorCall("getDestinationCaches()");
        synchronized (destinationCaches) {
            if (destinationCaches.isEmpty()
                    || System.currentTimeMillis() - destinationCachesLastUpdate > 10 * Timer.ONE_SECOND) {
                destinationCaches.clear();
                destinationCaches.putAll(master.getDestinationCaches());
                destinationCachesLastUpdate = System.currentTimeMillis();
            }
        }
        return monitor.done(destinationCaches);
    }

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
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public ECpdsSession getECpdsSession(final String user, final String password, final String host, final String agent,
            final String comment) throws MasterException, DataBaseException, RemoteException {
        final var monitor = new MonitorCall(
                "getECpdsSession(" + user + "," + password + "," + host + "," + agent + "," + comment + ")");
        String root;
        try {
            root = getClientHost();
        } catch (final ServerNotActiveException e) {
            root = null;
        }
        return monitor.done(master.getECpdsSession(user, password, root, host, agent, comment));
    }

    @Override
    public String getInteractiveLoginName() {
        return master.getInteractiveLoginName();
    }

    private static String interactiveOrigin() throws MasterException {
        try {
            return getClientHost();
        } catch (ServerNotActiveException e) {
            throw new MasterException("Interactive login requires a remote Monitor connection");
        }
    }

    @Override
    public ecmwf.ecpds.extension.InteractiveLogins.Challenge beginInteractiveLogin(final String binding)
            throws MasterException {
        return master.beginInteractiveLogin(binding, interactiveOrigin());
    }

    @Override
    public ECpdsSession completeInteractiveLogin(final String state, final String binding, final String code,
            final String host, final String agent) throws MasterException, DataBaseException {
        return master.completeInteractiveLogin(state, binding, code, interactiveOrigin(), host, agent);
    }

    @Override
    public HostPasswordRotationStatus pendingHostPassword(final ECpdsSession session, final String destination,
            final long host, final HostPasswordRotationStatus.Operation operation, final java.util.UUID reference,
            final String password, final long retirementGraceSeconds) throws MasterException {
        return master.pendingHostPassword(session, interactiveOrigin(), destination, host, operation, reference,
                password, retirementGraceSeconds);
    }

    @Override
    public HostPasswordActivation activateHostPassword(final ECpdsSession session, final String destination,
            final long host, final HostPasswordActivation.Request request) throws MasterException {
        return master.activateHostPassword(session, interactiveOrigin(), destination, host, request);
    }

    @Override
    public ecmwf.common.database.HostPasswordApprovalStore.View getHostPasswordApproval(final ECpdsSession session,
            final String destination, final long host) throws MasterException {
        return master.getHostPasswordApproval(session, interactiveOrigin(), destination, host);
    }

    @Override
    public ecmwf.common.database.HostPasswordApprovalStore.View approveHostPasswordEndpoint(final ECpdsSession session,
            final String destination, final long host, final String expectedSnapshot, final String fingerprint,
            final String directory) throws MasterException {
        return master.approveHostPasswordEndpoint(session, interactiveOrigin(), destination, host, expectedSnapshot,
                fingerprint, directory);
    }

    @Override
    public String[] getOwnHostPasswordGrants(final ECpdsSession session) throws MasterException {
        return master.getOwnHostPasswordGrants(session, interactiveOrigin());
    }

    @Override
    public String[] manageHostPasswordGrants(final ECpdsSession session, final String user, final String destination,
            final ecmwf.common.database.HostPasswordGrantStore.Operation operation) throws MasterException {
        return master.manageHostPasswordGrants(session, interactiveOrigin(), user, destination, operation);
    }

    /**
     * Save web user.
     *
     * @param session
     *            the session
     * @param webUser
     *            the web user
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public void saveWebUser(final ECpdsSession session, final WebUser webUser)
            throws MasterException, DataBaseException, RemoteException {
        final var monitor = new MonitorCall(
                "saveWebUser(" + session.getWebUser().getName() + "," + webUser.getId() + ")");
        final var action = master.startECpdsAction(session, "saveWebUser");
        Exception exception = null;
        try {
            master.saveWebUser(webUser);
            monitor.done();
        } catch (final MasterException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, "Saving WebUser(" + webUser.getId() + ")", webUser, exception);
        }
    }

    /**
     * Copy host.
     *
     * @param session
     *            the session
     * @param destinationName
     *            the destination name
     * @param hostName
     *            the host name
     *
     * @return the destination cache
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public DestinationCache copyHost(final ECpdsSession session, final String destinationName, final String hostName,
            final String nickName) throws MasterException, DataBaseException, RemoteException {
        final var monitor = new MonitorCall(
                "copyHost(" + session.getWebUser().getName() + "," + destinationName + "," + hostName + ")");
        final var action = master.startECpdsAction(session, "duplicate", base.getHost(hostName));
        Host host = null;
        Exception exception = null;
        try {
            host = master.copyHost(destinationName, hostName, nickName);
            return monitor.done(master.getDestinationCache(destinationName));
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, "Duplicating Host in Destination(" + destinationName + ")", host, exception);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String cloneHost(final ECpdsSession session, final String hostName, final String nickName)
            throws MasterException, DataBaseException, RemoteException {
        final var monitor = new MonitorCall("cloneHost(" + session.getWebUser().getName() + "," + hostName + ")");
        final var action = master.startECpdsAction(session, "duplicate", base.getHost(hostName));
        Host host = null;
        Exception exception = null;
        try {
            host = master.cloneHost(hostName, nickName);
            return monitor.done(host.getName());
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, "Cloning Host", host, exception);
        }
    }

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
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public DestinationCache copyDestination(final ECpdsSession session, final String fromDestination,
            final String toDestination, final String label, final boolean copySharedHost)
            throws MasterException, DataBaseException, RemoteException {
        final var monitor = new MonitorCall("copyDestination(" + session.getWebUser().getName() + "," + fromDestination
                + "," + toDestination + "," + copySharedHost + ")");
        final var action = master.startECpdsAction(session, "duplicate", base.getDestination(fromDestination));
        Destination destination = null;
        Exception exception = null;
        try {
            destination = master.copyDestination(fromDestination, toDestination, label, copySharedHost);
            destinationCaches.clear();
            // Force an update of the monitoring!
            if (MonitorManager.isActivated()) {
                try {
                    master.getTransferScheduler().getMonitoringThread().wakeup();
                } catch (final Throwable t) {
                    _log.warn("Could not wakeup monitoring", t);
                }
            }
            return monitor.done(master.getDestinationCache(toDestination));
        } catch (final MasterException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, "Duplicating into Destination(" + toDestination + ") with label '" + label
                    + "'" + (copySharedHost ? " (copy-shared-host)" : ""), destination, exception);
        }
    }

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
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public void exportDestination(final ECpdsSession session, final String targetMaster, final String fromDestination,
            final String toDestinationName, final boolean copySharedHost)
            throws MasterException, DataBaseException, RemoteException {
        final var monitor = new MonitorCall("exportDestination(" + session.getWebUser().getName() + "," + targetMaster
                + "," + fromDestination + "," + copySharedHost + ")");
        final var action = master.startECpdsAction(session, "export", base.getDestination(fromDestination));
        Exception exception = null;
        try {
            master.exportDestination(targetMaster, fromDestination, toDestinationName, copySharedHost);
            monitor.done();
        } catch (final RemoteException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action,
                    "Exporting Destination to " + targetMaster + (copySharedHost ? " (copy-shared-host)" : ""),
                    exception);
        }
    }

    /**
     * Close E cpds session.
     *
     * @param session
     *            the session
     * @param expired
     *            the expired
     *
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public void closeECpdsSession(final ECpdsSession session, final boolean expired) throws RemoteException {
        final var monitor = new MonitorCall(
                "closeECpdsSession(" + session.getWebUser().getName() + "," + expired + ")");
        master.closeECpdsSession(session, expired);
        monitor.done();
    }

    /**
     * Close incoming connection.
     *
     * @param session
     *            the session
     * @param id
     *            the id
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public void closeIncomingConnection(final ECpdsSession session, final String id) throws IOException {
        final var monitor = new MonitorCall(
                "closeIncomingConnection(" + session.getWebUser().getName() + "," + id + ")");
        master.closeIncomingConnection(id);
        monitor.done();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void invalidatePortalSessionsForUser(final ECpdsSession session, final String user)
            throws java.rmi.RemoteException {
        final var monitor = new MonitorCall(
                "invalidatePortalSessionsForUser(" + session.getWebUser().getName() + "," + user + ")");
        master.invalidatePortalSessionsForUser(user);
        monitor.done();
    }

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
     * @throws DataBaseException
     *             the data base exception
     * @throws MasterException
     *             the master exception
     */
    @Override
    public DestinationSchedulerCache restartDestination(final ECpdsSession session, final String destinationName,
            final boolean graceful) throws DataBaseException, MasterException {
        final var monitor = new MonitorCall(
                "restartDestination(" + session.getWebUser().getName() + "," + destinationName + "," + graceful + ")");
        final var action = master.startECpdsAction(session, "restart", base.getDestination(destinationName));
        final var webUser = session.getWebUser();
        Exception exception = null;
        try {
            master.getTransferScheduler().restartDestination(action.getWebUserId(), action.getWebUserId(),
                    destinationName, graceful, true);
            if (!graceful) {
                // We might have some retrieval going on for this Destination? If it is graceful
                // we let them complete otherwise we have to interrupt the retrievals!
                final var message = "Retrieval interrupted by WebUser=" + webUser.getId() + " (" + webUser.getName()
                        + ") following immediate stop of Destination=" + destinationName;
                try {
                    master.getDownloadScheduler(false).interruptAllDownload(destinationName, message);
                } catch (final MasterException e) {
                    // The download scheduler is not started!
                }
                try {
                    master.getDownloadScheduler(true).interruptAllDownload(destinationName, message);
                } catch (final MasterException e) {
                    // The acquisition scheduler is not started!
                }
                // We might have some listing going on for this Destination?
                for (var host : master.getECpdsBase().getDestinationHost(destinationName, HostOption.ACQUISITION))
                    master.updateHost(host);
            }
            return monitor.done(master.getDestinationSchedulerCache(destinationName));
        } catch (final MasterException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, (graceful ? "Graceful" : "Immediate") + " restart", exception);
        }
    }

    /**
     * Restart all destinations.
     *
     * @param session
     *            the session
     * @param graceful
     *            the graceful
     *
     * @throws MasterException
     *             the master exception
     */
    @Override
    public void restartAllDestinations(final ECpdsSession session, final boolean graceful) throws MasterException {
        final var monitor = new MonitorCall(
                "restartAllDestinations(" + session.getWebUser().getName() + "," + graceful + ")");
        final var action = master.startECpdsAction(session, "restartAllDestinations");
        Exception exception = null;
        try {
            master.getTransferScheduler().restartAllDestinations(action.getWebUserId(), graceful);
            monitor.done();
        } catch (final MasterException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, (graceful ? "Graceful" : "Immediat") + " restart", exception);
        }
    }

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
     * @throws MasterException
     *             the master exception
     */
    @Override
    public void shutdown(final ECpdsSession session, final boolean graceful, final boolean restart)
            throws MasterException {
        final var monitor = new MonitorCall(
                "shutdown(" + session.getWebUser().getName() + "," + graceful + "," + restart + ")");
        final var action = master.startECpdsAction(session, "shutdown");
        Exception exception = null;
        try {
            master.shutdown(graceful, restart);
            monitor.done();
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action,
                    (graceful ? "Graceful" : "Immediat") + " shutdown" + (restart ? " and restart" : ""), exception);
        }
    }

    /**
     * Gets the retrieved.
     *
     * @param dataFileId
     *            the data file id
     *
     * @return the retrieved
     *
     * @throws DataBaseException
     *             the data base exception
     */
    @Override
    public long getRetrieved(final long dataFileId) throws DataBaseException {
        final var monitor = new MonitorCall("getRetrieved(" + dataFileId + ")");
        return monitor.done(master.getRetrieved(dataFileId));
    }

    /**
     * Gets the transfer server name.
     *
     * @param dataFileId
     *            the data file id
     *
     * @return the transfer server name
     *
     * @throws DataBaseException
     *             the data base exception
     */
    @Override
    public String getTransferServerName(final long dataFileId) throws DataBaseException {
        final var monitor = new MonitorCall("getTransferServerName(" + dataFileId + ")");
        return monitor.done(master.getTransferServerName(dataFileId));
    }

    /**
     * Gets the destination status.
     *
     * @param destinationName
     *            the destination name
     *
     * @return the destination status
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     */
    @Override
    public String getDestinationStatus(final String destinationName) throws MasterException, DataBaseException {
        final var monitor = new MonitorCall("getDestinationStatus(" + destinationName + ")");
        return monitor.done(master.getTransferScheduler().getDestinationStatus(destinationName));
    }

    /**
     * Gets the monitor manager.
     *
     * @param destinationName
     *            the destination name
     *
     * @return the monitor manager
     *
     * @throws MonitorException
     *             the monitor exception
     * @throws MasterException
     *             the master exception
     */
    @Override
    public MonitorManager getMonitorManager(final String destinationName) throws MonitorException, MasterException {
        final var monitor = new MonitorCall("getMonitorManager(" + destinationName + ")");
        return monitor.done(master.getTransferScheduler().getMonitoringThread().getMonitorManager(destinationName));
    }

    /**
     * {@inheritDoc}
     *
     * Checks if is monitor activated.
     */
    @Override
    public boolean isMonitorActivated() {
        return MonitorManager.isActivated();
    }

    /**
     * {@inheritDoc}
     *
     * Export destination meta notes.
     */
    @Override
    public void exportDestinationMetaNotes(final String destinationName, final String metadata)
            throws MonitorException {
        final var monitor = new MonitorCall("exportDestinationMetaNotes(" + destinationName + ")");
        try {
            MonitorManager.addNotes(destinationName, base.getDestination(destinationName).getType(), metadata);
        } catch (final DataBaseException e) {
            throw new MonitorException(e.getMessage());
        }
        monitor.done();
    }

    /**
     * Gets the destination size.
     *
     * @param destinationName
     *            the destination name
     *
     * @return the destination size
     *
     * @throws MasterException
     *             the master exception
     */
    @Override
    public int getDestinationSize(final String destinationName) throws MasterException {
        final var monitor = new MonitorCall("getDestinationSize(" + destinationName + ")");
        return monitor.done(master.getTransferScheduler().getDestinationThread(destinationName).getSize());
    }

    /**
     * Gets the destination start date.
     *
     * @param destinationName
     *            the destination name
     *
     * @return the destination start date
     *
     * @throws MasterException
     *             the master exception
     */
    @Override
    public Date getDestinationStartDate(final String destinationName) throws MasterException {
        final var monitor = new MonitorCall("getDestinationStartDate(" + destinationName + ")");
        return monitor.done(master.getTransferScheduler().getDestinationThread(destinationName).getStartDate());
    }

    /**
     * Gets the pending data transfers count.
     *
     * @param destinationName
     *            the destination name
     *
     * @return the pending data transfers count
     *
     * @throws MasterException
     *             the master exception
     */
    @Override
    public int getPendingDataTransfersCount(final String destinationName) throws MasterException {
        final var monitor = new MonitorCall("getPendingDataTransfersCount(" + destinationName + ")");
        return monitor.done(master.getTransferScheduler().getPendingDataTransfersCount(destinationName));
    }

    /**
     * Gets the destination last transfer.
     *
     * @param destinationName
     *            the destination name
     *
     * @return the destination last transfer
     *
     * @throws MasterException
     *             the master exception
     */
    @Override
    public DataTransfer getDestinationLastTransfer(final String destinationName) throws MasterException {
        final var monitor = new MonitorCall("getDestinationLastTransfer(" + destinationName + ")");
        return monitor.done(master.getTransferScheduler().getDestinationLastTransfer(destinationName, true));
    }

    /**
     * Gets the destination last failed transfer.
     *
     * @param destinationName
     *            the destination name
     *
     * @return the destination last failed transfer
     *
     * @throws MasterException
     *             the master exception
     */
    @Override
    public DataTransfer getDestinationLastFailedTransfer(final String destinationName) throws MasterException {
        final var monitor = new MonitorCall("getDestinationLastFailedTransfer(" + destinationName + ")");
        final Timestamp failedTime;
        final var transfer = master.getTransferScheduler().getDestinationLastTransfer(destinationName, false);
        return monitor.done(transfer != null && (failedTime = transfer.getFailedTime()) != null
                && System.currentTimeMillis() - failedTime.getTime() < Timer.ONE_DAY ? transfer : null);
    }

    /**
     * Hold destination.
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
     * @throws DataBaseException
     *             the data base exception
     * @throws MasterException
     *             the master exception
     */
    @Override
    public DestinationSchedulerCache holdDestination(final ECpdsSession session, final String destinationName,
            final boolean graceful) throws DataBaseException, MasterException {
        final var monitor = new MonitorCall(
                "holdDestination(" + session.getWebUser().getName() + "," + destinationName + "," + graceful + ")");
        final var action = master.startECpdsAction(session, "stop", base.getDestination(destinationName));
        final var webUser = session.getWebUser();
        Exception exception = null;
        try {
            master.getTransferScheduler().holdDestination(action.getWebUserId(), destinationName, StatusFactory.STOP,
                    graceful);
            if (!graceful) {
                // We might have some retrieval going on for this Destination? If it is graceful
                // we let them complete otherwise we have to interrupt the retrievals!
                final var message = "Retrieval interrupted by WebUser=" + webUser.getId() + " (" + webUser.getName()
                        + ") following immediate stop of Destination=" + destinationName;
                try {
                    master.getDownloadScheduler(false).interruptAllDownload(destinationName, message);
                } catch (final MasterException e) {
                    // The download scheduler is not started!
                }
                try {
                    master.getDownloadScheduler(true).interruptAllDownload(destinationName, message);
                } catch (final MasterException e) {
                    // The acquisition scheduler is not started!
                }
                // We might have some listing going on for this Destination?
                for (var host : master.getECpdsBase().getDestinationHost(destinationName, HostOption.ACQUISITION))
                    master.updateHost(host);
            }
            return monitor.done(master.getDestinationSchedulerCache(destinationName));
        } catch (final MasterException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, (graceful ? "Graceful" : "Immediate") + " stop", exception);
        }
    }

    /**
     * Hold all destinations.
     *
     * @param session
     *            the session
     * @param graceful
     *            the graceful
     *
     * @throws MasterException
     *             the master exception
     */
    @Override
    public void holdAllDestinations(final ECpdsSession session, final boolean graceful) throws MasterException {
        final var monitor = new MonitorCall(
                "holdAllDestinations(" + session.getWebUser().getName() + "," + graceful + ")");
        final var action = master.startECpdsAction(session, "stopAllDestinations");
        Exception exception = null;
        try {
            master.getTransferScheduler().holdAllDestinations(action.getWebUserId(), StatusFactory.STOP, graceful);
            monitor.done();
        } catch (final MasterException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, (graceful ? "Graceful" : "Immediate") + " stop", exception);
        }
    }

    /**
     * _host count.
     *
     * @param associationsList
     *            the associations list
     * @param hostName
     *            the host name
     *
     * @return the int
     */
    private static int hostCount(final Association[] associationsList, final String hostName) {
        var count = 0;
        for (final Association association : associationsList) {
            if (association.getHostName().equals(hostName)) {
                count++;
            }
        }
        return count;
    }

    /**
     * Removes the destination.
     *
     * @param session
     *            the session
     * @param destinationName
     *            the destination name
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     */
    @Override
    public void removeDestination(final ECpdsSession session, final String destinationName)
            throws MasterException, DataBaseException {
        removeDestination(session, destinationName, false, true);
    }

    /**
     * The Class CleanThread. Listing meant to be used in multiple instances in parallel!
     */
    final class CleanThread extends ExecutorRunnable {

        /** The action. */
        final ECpdsAction action;

        /** The transfer. */
        final DataTransfer transfer;

        /**
         * Instantiates a new clean thread.
         *
         * @param manager
         *            the manager
         * @param action
         *            the action
         * @param transfer
         *            the transfer
         */
        CleanThread(final ExecutorManager<CleanThread> manager, final ECpdsAction action, final DataTransfer transfer) {
            super(manager);
            this.action = action;
            this.transfer = transfer;
        }

        /**
         * Process.
         *
         * @throws DataBaseException
         *             the data base exception
         * @throws MasterException
         *             the master exception
         */
        @Override
        public void process() throws DataBaseException, MasterException {
            cleanDataTransfer(action, transfer, false);
        }
    }

    /**
     * Removes the destination.
     *
     * @param session
     *            the session
     * @param destinationName
     *            the destination name
     * @param cleanOnly
     *            the clean only
     * @param removeAll
     *            the remove all
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     */
    @Override
    public void removeDestination(final ECpdsSession session, final String destinationName, final boolean cleanOnly,
            final boolean removeAll) throws MasterException, DataBaseException {
        final var monitor = new MonitorCall(
                "removeDestination(" + session.getWebUser().getName() + "," + destinationName + "," + cleanOnly + ")");
        final var action = master.startECpdsAction(session, cleanOnly ? "clean" : "remove",
                base.getDestination(destinationName));
        Exception exception = null;
        try {
            try {
                // Make sure the TransferScheduler is stopping immediately to
                // use the Destination!
                master.getTransferScheduler().holdDestination(action.getWebUserId(), destinationName,
                        StatusFactory.STOP, false);
            } catch (final MasterException e) {
                _log.warn("holding Destination", e);
            }
            try {
                // Stop all acquisition activity as well
                for (final Host host : base.getHostsByDestinationId(destinationName))
                    master.interruptAquisitionFor(host);
            } catch (final Throwable t) {
                _log.warn("interrupting Acquisition", t);
            }
            final var manager = new ExecutorManager<CleanThread>(100, 50);
            try (var it = base.getDataTransfersByDestination(destinationName)) {
                if (it.hasNext()) {
                    manager.start();
                }
                // Delete every single DataTransfer/DataFile for this Destination!
                while (it.hasNext()) {
                    final var transfer = it.next();
                    final var expiry = transfer.getExpiryTime();
                    final var code = transfer.getStatusCode();
                    if (removeAll || expiry != null && expiry.before(new Date(System.currentTimeMillis()))
                            || StatusFactory.STOP.equals(code) || StatusFactory.FAIL.equals(code)) {
                        manager.put(new CleanThread(manager, action, transfer));
                    }
                }
                // We don't want to take more jobs!
                manager.stopRun();
                // And now we wait for all the Threads to complete!
                try {
                    manager.join();
                } catch (final InterruptedException e) {
                    _log.warn("Interrupted", e);
                }
            }
            if (!cleanOnly) {
                // Remove all the Hosts which are not shared!
                final var associationsList = base.getAssociationArray();
                for (final Association assoc : associationsList) {
                    if (destinationName.equals(assoc.getDestinationName())) {
                        final var host = assoc.getHost();
                        // If the Host is part of more than one Association then
                        // this is a shared Host (don't remove it).
                        if (hostCount(associationsList, host.getName()) <= 1) {
                            removeHost(session, host);
                        }
                    }
                }
                // Remove all the incoming permissions!
                final var permissionList = base.getIncomingAssociationArray();
                for (final IncomingAssociation assoc : permissionList) {
                    if (destinationName.equals(assoc.getDestinationName())) {
                        base.remove(assoc);
                    }
                }
                // Remove the access control!
                try {
                    AccessControl.removeAccessControl(base, destinationName);
                } catch (final Throwable t) {
                    _log.warn("Could not remove access control for {}", destinationName, t);
                }
                // Remove the DataTransfers and the Destination from the DataBase
                base.removeDestination(destinationName, true);
                destinationCaches.clear();
                base.clearCache(); // We need to make sure there are no leftover
                // Force an update of the monitoring!
                if (MonitorManager.isActivated()) {
                    try {
                        final var monitoring = master.getTransferScheduler().getMonitoringThread();
                        monitoring.unSubscribe(destinationName);
                        monitoring.wakeup();
                    } catch (final Throwable t) {
                        _log.warn("Could not cancel monitoring for {}", destinationName, t);
                    }
                }
                // Remove the metadata files and directory
                deleteDirectory(ATTACHMENTS_DIR + destinationName);
            } else {
                // Remove all the DataTransfers from the DataBase
                base.removeDestination(destinationName, false);
            }
            monitor.done();
        } catch (DataBaseException | MasterException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, null, exception);
        }
    }

    /**
     * Delete directory. Delete a non-empty directory.
     *
     * @param directoryName
     *            the directory name
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private static void deleteDirectory(final String directoryName) throws IOException {
        final var path = Paths.get(directoryName);
        if (path.toFile().exists()) {
            Files.walkFileTree(path, new SimpleFileVisitor<>() {
                // delete directories
                @Override
                public FileVisitResult postVisitDirectory(final Path dir, final IOException exc) throws IOException {
                    Files.delete(dir);
                    _log.debug("Directory deleted: {}", dir);
                    return FileVisitResult.CONTINUE;
                }

                // delete files
                @Override
                public FileVisitResult visitFile(final Path file, final BasicFileAttributes attrs) throws IOException {
                    Files.delete(file);
                    _log.debug("File deleted: {}", file);
                    return FileVisitResult.CONTINUE;
                }
            });
        }
    }

    /**
     * _clean data transfer.
     *
     * @param action
     *            the action
     * @param transfer
     *            the transfer
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     */
    private void cleanDataTransfer(final ECpdsAction action, final DataTransfer transfer, final boolean addHistory)
            throws MasterException, DataBaseException {
        final var webUser = action.getECpdsSession().getWebUser();
        final var byAndFrom = "By WebUser=" + webUser.getId() + " (" + webUser.getName() + ") from the web interface";
        master.updateTransferStatus(transfer.getId(), StatusFactory.STOP, true, action.getWebUserId(), byAndFrom, true,
                false, addHistory);
        // The transfer instance passed in may come from a lightweight/partial query (e.g. the
        // Outstanding Transfers list only SELECTs a subset of columns for display purposes), so
        // re-fetch a fully populated copy before persisting it. Otherwise the update below would
        // overwrite NOT-NULL columns (such as DAF_ID) with the Java-default nulls left in the
        // unpopulated fields of the partial bean, and the update would fail for every record.
        final var fullTransfer = master.getDataTransfer(transfer.getId());
        if (fullTransfer == null) {
            throw new MasterException("Data Transfer '" + transfer.getId() + "' not found");
        }
        fullTransfer.setDeleted(true);
        base.update(fullTransfer);
        if (master.getDataTransfers(fullTransfer.getDataFileId()).length == 0) {
            master.purgeDataFile(fullTransfer.getDataFile(), addHistory ? byAndFrom : null);
        }
    }

    /**
     * Removes the host.
     *
     * @param session
     *            the session
     * @param host
     *            the host
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     */
    @Override
    public void removeHost(final ECpdsSession session, final Host host) throws MasterException, DataBaseException {
        final var monitor = new MonitorCall(
                "removeHost(" + session.getWebUser().getName() + "," + host.getName() + ")");
        final var action = master.startECpdsAction(session, "remove", host);
        Exception exception = null;
        try {
            synchronized (host) {
                base.removeHost(host);
            }
            monitor.done();
        } catch (final DataBaseException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, null, exception);
        }
    }

    /**
     * Removes the incoming user.
     *
     * @param session
     *            the session
     * @param user
     *            the user
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     */
    @Override
    public void removeIncomingUser(final ECpdsSession session, final IncomingUser user)
            throws MasterException, DataBaseException {
        final var monitor = new MonitorCall(
                "removeIncomingUser(" + session.getWebUser().getName() + "," + user.getId() + ")");
        final var action = master.startECpdsAction(session, "remove", user);
        Exception exception = null;
        try {
            synchronized (user) {
                user.setActive(false);
                base.update(user);
            }
            base.removeIncomingUser(user);
            monitor.done();
        } catch (final DataBaseException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, null, exception);
        }
    }

    @Override
    public List<PortalSubscriber> getPortalSubscribersByUser(final ECpdsSession session, final String inuId)
            throws MasterException, DataBaseException {
        final var monitor = new MonitorCall("getPortalSubscribersByUser(" + inuId + ")");
        try {
            return monitor.done(base.getPortalSubscribersByUser(inuId));
        } catch (final Exception e) {
            _log.warn(e);
            throw new MasterException(e.getMessage());
        }
    }

    @Override
    public void updatePortalSubscriber(final ECpdsSession session, final PortalSubscriber sub)
            throws MasterException, DataBaseException {
        final var monitor = new MonitorCall("updatePortalSubscriber(" + sub.getPsbId() + ")");
        final var action = master.startECpdsAction(session, "update", sub);
        Exception exception = null;
        try {
            base.update(sub);
            monitor.done();
        } catch (final DataBaseException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, null, exception);
        }
    }

    @Override
    public void approvePortalSubscriber(final ECpdsSession session, final PortalSubscriber sub)
            throws MasterException, DataBaseException {
        final var monitor = new MonitorCall("approvePortalSubscriber(" + sub.getPsbId() + ")");
        sub.setPsbActive(true);
        sub.setPsbVerifyToken(null);
        final var action = master.startECpdsAction(session, "approve", sub);
        Exception exception = null;
        try {
            base.update(sub);
            monitor.done();
        } catch (final DataBaseException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, null, exception);
        }
        // Send credentials email after successful DB update
        final var email = sub.getPsbEmail();
        final var password = sub.getPsbPassword();
        final var inuId = sub.getPsbInuId();
        if (email != null && !email.isBlank() && password != null && !password.isBlank()) {
            var extraAccess = "";
            try {
                final var incomingUser = base.getIncomingUser(inuId);
                if (incomingUser != null && incomingUser.getData() != null) {
                    final var setup = ECtransGroups.Module.USER_PORTAL.getECtransSetup(incomingUser.getData());
                    extraAccess = setup.getString(ECtransOptions.USER_PORTAL_REGISTRATION_EMAIL_EXTRA_ACCESS);
                }
            } catch (final Exception ignored) {
                // proceed without extra text
            }
            final var extraHtml = (extraAccess == null || extraAccess.isEmpty()) ? "" : "<hr>" + extraAccess;
            final var credBody = "<p>Your registration has been confirmed!</p>"
                    + "<p>You can now log in to the data portal using:</p>" + "<ul><li><strong>Username:</strong> "
                    + inuId + "</li>" + "<li><strong>Password:</strong> <code>" + password + "</code></li></ul>"
                    + "<p>Please keep your password secure and confidential. Store your credentials safely, as they will be required for future access to your account.</p>"
                    + extraHtml;
            try {
                master.sendNotificationEmail(email, "Your data portal access is ready", credBody);
            } catch (final Exception e) {
                _log.warn("approvePortalSubscriber: failed to send credentials email to {}", email, e);
            }
        }
    }

    @Override
    public void removePortalSubscriber(final ECpdsSession session, final PortalSubscriber sub)
            throws MasterException, DataBaseException {
        final var monitor = new MonitorCall("removePortalSubscriber(" + sub.getPsbId() + ")");
        final var action = master.startECpdsAction(session, "remove", sub);
        Exception exception = null;
        try {
            base.remove(sub);
            monitor.done();
        } catch (final DataBaseException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, null, exception);
        }
    }

    @Override
    public String insertPortalSubscriber(final ECpdsSession session, final String inuId, final String email,
            final String name, final String iso) throws MasterException, DataBaseException {
        final var monitor = new MonitorCall("insertPortalSubscriber(" + inuId + "," + email + ")");
        final var existing = base.getPortalSubscriberByEmailAndUser(email, inuId);
        if (existing != null) {
            throw new DataBaseException(existing.getPsbActive() ? "Email '" + email + "' is already registered"
                    : "Email '" + email + "' is already registered (pending verification)");
        }
        final var password = _randomString(12);
        final var sub = new PortalSubscriber();
        sub.setPsbInuId(inuId);
        sub.setPsbEmail(email);
        sub.setPsbName(name);
        if (iso != null && !iso.isBlank()) {
            sub.setPsbIso(iso.toUpperCase(java.util.Locale.ROOT));
        }
        sub.setPsbPassword(password);
        sub.setPsbActive(true);
        sub.setPsbVerifyToken(null);
        sub.setPsbCreatedTime(System.currentTimeMillis());
        final var action = master.startECpdsAction(session, "insert", sub);
        Exception exception = null;
        try {
            base.insert(sub, false);
            monitor.done();
        } catch (final DataBaseException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, null, exception);
        }
        return password;
    }

    private static final String _RANDOM_AB = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";

    private static String _randomString(final int len) {
        final var sb = new StringBuilder(len);
        for (var i = 0; i < len; i++) {
            sb.append(_RANDOM_AB.charAt(ThreadLocalRandom.current().nextInt(_RANDOM_AB.length())));
        }
        return sb.toString();
    }

    /**
     *
     * @param session
     *            the session
     * @param policy
     *            the policy
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     */
    @Override
    public void removeIncomingPolicy(final ECpdsSession session, final IncomingPolicy policy)
            throws MasterException, DataBaseException {
        final var monitor = new MonitorCall(
                "removeIncomingPolicy(" + session.getWebUser().getName() + "," + policy.getId() + ")");
        final var action = master.startECpdsAction(session, "remove", policy);
        Exception exception = null;
        try {
            synchronized (policy) {
                policy.setActive(false);
                base.update(policy);
            }
            base.removeIncomingPolicy(policy);
            monitor.done();
        } catch (final DataBaseException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, null, exception);
        }
    }

    /**
     * Removes the transfer method.
     *
     * @param session
     *            the session
     * @param method
     *            the method
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     */
    @Override
    public void removeTransferMethod(final ECpdsSession session, final TransferMethod method)
            throws MasterException, DataBaseException {
        final var monitor = new MonitorCall(
                "removeTransferMethod(" + session.getWebUser().getName() + "," + method.getName() + ")");
        final var action = master.startECpdsAction(session, "remove", method);
        Exception exception = null;
        try {
            method.setActive(false);
            master.getDataBase().update(method);
            for (final Host host : base.getHostsByTransferMethodId(method.getName()).toArray(new Host[0])) {
                removeHost(session, host);
            }
            base.remove(method);
            monitor.done();
        } catch (MasterException | DataBaseException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, null, exception);
        }
    }

    /**
     * Removes the E ctrans module.
     *
     * @param session
     *            the session
     * @param module
     *            the module
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     */
    @Override
    public void removeECtransModule(final ECpdsSession session, final ECtransModule module)
            throws MasterException, DataBaseException {
        final var monitor = new MonitorCall(
                "removeECtransModule(" + session.getWebUser().getName() + "," + module.getName() + ")");
        final var action = master.startECpdsAction(session, "remove", module);
        Exception exception = null;
        try {
            module.setActive(false);
            master.getDataBase().update(module);
            for (final TransferMethod method : base.getTransferMethodsByEcTransModuleName(module.getName())
                    .toArray(new TransferMethod[0])) {
                removeTransferMethod(session, method);
            }
            base.remove(module);
            monitor.done();
        } catch (MasterException | DataBaseException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, null, exception);
        }
    }

    /**
     * Removes the transfer group.
     *
     * @param session
     *            the session
     * @param group
     *            the group
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     */
    @Override
    public void removeTransferGroup(final ECpdsSession session, final TransferGroup group)
            throws MasterException, DataBaseException {
        final var monitor = new MonitorCall(
                "removeTransferGroup(" + session.getWebUser().getName() + "," + group.getName() + ")");
        final var action = master.startECpdsAction(session, "remove", group);
        Exception exception = null;
        try {
            // Refuse deletion if any Data Movers are still assigned to this group.
            // The operator must delete them individually first.
            for (final TransferServer server : base.getTransferServerArray()) {
                if (group.getName().equals(server.getTransferGroupName())) {
                    throw new MasterException("Transfer Group '" + group.getName() + "' still has Data Mover '"
                            + server.getName() + "' assigned. Please delete all Data Movers belonging to this"
                            + " group before removing the group.");
                }
            }
            group.setActive(false);
            master.getDataBase().update(group);
            // Nullify TRG_NAME references in HOST, DESTINATION and DATA_FILE rows
            // before removing the group, so FK constraints are not violated.
            base.removeTransferGroup(group);
            base.remove(group);
            monitor.done();
        } catch (MasterException | DataBaseException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, null, exception);
        }
    }

    /**
     * Removes the transfer server.
     *
     * @param session
     *            the session
     * @param server
     *            the server
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     */
    @Override
    public void removeTransferServer(final ECpdsSession session, final TransferServer server)
            throws MasterException, DataBaseException {
        final var monitor = new MonitorCall(
                "removeTransferServer(" + session.getWebUser().getName() + "," + server.getName() + ")");
        final var action = master.startECpdsAction(session, "remove", server);
        Exception exception = null;
        try {
            server.setActive(false);
            master.getDataBase().update(server);
            final var serverName = server.getName();
            final var mover = master.getDataMoverInterface(serverName);
            if (mover != null) {
                try {
                    mover.shutdown(false, false);
                } catch (final IOException e) {
                    _log.warn(e);
                }
                while (master.existsClientInterface(serverName, "DataMover")) {
                    try {
                        Thread.sleep(2 * Timer.ONE_SECOND);
                    } catch (final InterruptedException e) {
                        _log.debug("Interrupted");
                    }
                }
            } else {
                master.resetTransferServer(serverName, "DataMover " + serverName + " removed");
            }
            try (var it = base.getDataTransfersByTransferServer(server)) {
                while (it.hasNext()) {
                    cleanDataTransfer(action, it.next(), true);
                }
            }
            base.remove(server);
            monitor.done();
        } catch (MasterException | DataBaseException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, null, exception);
        }
    }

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
     * @throws MasterException
     *             the master exception
     */
    @Override
    public void shutdownTransferServer(final ECpdsSession session, final TransferServer server, final boolean graceful,
            final boolean restart) throws MasterException {
        final var monitor = new MonitorCall("shutdownTransferServer(" + session.getWebUser().getName() + ","
                + server.getName() + "," + graceful + "," + restart + ")");
        final var action = master.startECpdsAction(session, "shutdown", server);
        Exception exception = null;
        try {
            final var serverName = server.getName();
            final var mover = master.getDataMoverInterface(serverName);
            if (mover == null) {
                throw new MasterException("DataMover " + serverName + " not available");
            }
            mover.shutdown(graceful, restart);
            monitor.done();
        } catch (final MasterException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action,
                    (graceful ? "Graceful" : "Immediat") + " shutdown" + (restart ? " and restart" : ""), exception);
        }
    }

    /**
     * Removes the data transfer.
     *
     * @param session
     *            the session
     * @param transfer
     *            the transfer
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     */
    @Override
    public void removeDataTransfer(final ECpdsSession session, final DataTransfer transfer)
            throws MasterException, DataBaseException {
        final var monitor = new MonitorCall(
                "removeDataTransfer(" + session.getWebUser().getName() + "," + transfer.getId() + ")");
        final var action = master.startECpdsAction(session, "clean", transfer);
        Exception exception = null;
        try {
            cleanDataTransfer(action, transfer, true);
            monitor.done();
        } catch (final DataBaseException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, null, exception);
        }
    }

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
     * @throws DataBaseException
     *             the data base exception
     * @throws MasterException
     *             the master exception
     */
    @Override
    public boolean interruptDataTransferRetrieval(final ECpdsSession session, final long id)
            throws DataBaseException, MasterException {
        final var monitor = new MonitorCall(
                "interruptDataTransferRetrieval(" + session.getWebUser().getName() + "," + id + ")");
        final var transfer = base.getDataTransfer(id);
        final var action = master.startECpdsAction(session, "interrupt", transfer);
        final var webUser = session.getWebUser();
        Exception exception = null;
        try {
            final var message = "Retrieval interrupted by WebUser=" + webUser.getId() + " (" + webUser.getName() + ")";
            return monitor.done(master.getDownloadScheduler(false).interruptDownload(transfer, message)
                    || master.getDownloadScheduler(true).interruptDownload(transfer, message));
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, null, exception);
        }
    }

    /**
     * Removes the data file.
     *
     * @param session
     *            the session
     * @param file
     *            the file
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     */
    @Override
    public void removeDataFile(final ECpdsSession session, final DataFile file)
            throws MasterException, DataBaseException {
        final var monitor = new MonitorCall(
                "removeDataFile(" + session.getWebUser().getName() + "," + file.getId() + ")");
        final var action = master.startECpdsAction(session, "remove", file);
        final var webUser = session.getWebUser();
        Exception exception = null;
        try {
            master.removeDataFileAndDataTransfers(file, action.getWebUserId(),
                    "by WebUser=" + webUser.getId() + " (" + webUser.getName() + ") from the web interface");
            monitor.done();
        } catch (MasterException | DataBaseException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, null, exception);
        }
    }

    /**
     * Removes the web user.
     *
     * @param session
     *            the session
     * @param user
     *            the user
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     */
    @Override
    public void removeWebUser(final ECpdsSession session, final WebUser user)
            throws MasterException, DataBaseException {
        final var monitor = new MonitorCall(
                "removeWebUser(" + session.getWebUser().getName() + "," + user.getName() + ")");
        final var action = master.startECpdsAction(session, "remove", user);
        Exception exception = null;
        try {
            synchronized (user) {
                user.setActive(false);
                base.update(user);
            }
            base.removeWebUser(user);
            monitor.done();
        } catch (final DataBaseException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, null, exception);
        }
    }

    /**
     * Removes the category.
     *
     * @param session
     *            the session
     * @param category
     *            the category
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     */
    @Override
    public void removeCategory(final ECpdsSession session, final Category category)
            throws MasterException, DataBaseException {
        final var monitor = new MonitorCall(
                "removeCategory(" + session.getWebUser().getName() + "," + category.getId() + ")");
        final var action = master.startECpdsAction(session, "remove", category);
        Exception exception = null;
        try {
            base.removeCategory(category);
            monitor.done();
        } catch (final DataBaseException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, null, exception);
        }
    }

    /**
     * Removes the url.
     *
     * @param session
     *            the session
     * @param url
     *            the url
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     */
    @Override
    public void removeUrl(final ECpdsSession session, final Url url) throws MasterException, DataBaseException {
        final var monitor = new MonitorCall("removeUrl(" + session.getWebUser().getName() + "," + url.getName() + ")");
        final var action = master.startECpdsAction(session, "remove", url);
        Exception exception = null;
        try {
            base.removeUrl(url);
            monitor.done();
        } catch (final DataBaseException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, null, exception);
        }
    }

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
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     */
    @Override
    public void updateTransferPriority(final ECpdsSession session, final long id, final int priority)
            throws MasterException, DataBaseException {
        final var monitor = new MonitorCall(
                "updateTransferPriority(" + session.getWebUser().getName() + "," + id + "," + priority + ")");
        final var transfer = master.getDataTransfer(id);
        if (transfer == null) {
            throw new MasterException("DataTransfer not found: " + id);
        }
        final var action = master.startECpdsAction(session, "update", transfer);
        Exception exception = null;
        try {
            if (priority < 0 || priority > 99) {
                throw new MasterException("Priority out of range (0..99)");
            }
            _log.debug("Setting priority to {} for DataTransfer-{}", priority, id);
            transfer.setPriority(priority);
            master.getDataBase().update(transfer);
            master.reloadDestination(transfer);
            monitor.done();
        } catch (MasterException | DataBaseException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, "Setting priority to " + priority, exception);
        }
    }

    /**
     * Update expiry time.
     *
     * @param session
     *            the session
     * @param id
     *            the id
     * @param timestamp
     *            the timestamp
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public void updateExpiryTime(final ECpdsSession session, final long id, final Timestamp timestamp)
            throws MasterException, DataBaseException, RemoteException {
        final var monitor = new MonitorCall("updateExpiryTime(" + session.getWebUser().getName() + "," + id + ","
                + Format.formatTime(timestamp) + ")");
        final var transfer = master.getDataTransfer(id);
        if (transfer == null) {
            throw new MasterException("DataTransfer not found: " + id);
        }
        final var action = master.startECpdsAction(session, "update", transfer);
        final var requestedTime = Format.formatTime(timestamp);
        Exception exception = null;
        try {
            final var current = transfer.getExpiryTime();
            if (timestamp.before(current)) {
                throw new MasterException("Expiry time already later than " + requestedTime);
            }
            _log.debug("Setting expiry time to {} for DataTransfer {}", requestedTime, id);
            transfer.setExpiryTime(timestamp);
            master.getDataBase().update(transfer);
            master.reloadDestination(transfer);
            monitor.done();
        } catch (MasterException | DataBaseException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, "Setting expiry time to " + requestedTime, exception);
        }
    }

    /**
     * Update transfer monitoring value.
     *
     * @param session
     *            the session
     * @param value
     *            the value
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     */
    @Override
    public void updateTransferMonitoringValue(final ECpdsSession session, final MonitoringValue value)
            throws MasterException, DataBaseException {
        final var monitor = new MonitorCall(
                "updateTransferMonitoringValue(" + session.getWebUser().getName() + "," + value.getId() + ")");
        try {
            base.update(value);
            monitor.done();
        } catch (final DataBaseException e) {
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            _log.warn(e);
            throw new MasterException(e.getMessage());
        }
    }

    /**
     * Update file monitoring value.
     *
     * @param session
     *            the session
     * @param value
     *            the value
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     */
    @Override
    public void updateFileMonitoringValue(final ECpdsSession session, final MonitoringValue value)
            throws MasterException, DataBaseException {
        final var monitor = new MonitorCall(
                "updateFileMonitoringValue(" + session.getWebUser().getName() + "," + value.getId() + ")");
        try {
            base.update(value);
            monitor.done();
        } catch (final DataBaseException e) {
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            _log.warn(e);
            throw new MasterException(e.getMessage());
        }
    }

    /**
     * Reset transfer schedule date.
     *
     * @param session
     *            the session
     * @param id
     *            the id
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     */
    @Override
    public void resetTransferScheduleDate(final ECpdsSession session, final long id)
            throws MasterException, DataBaseException {
        final var monitor = new MonitorCall(
                "resetTransferScheduleDate(" + session.getWebUser().getName() + "," + id + ")");
        final var transfer = master.getDataTransfer(id);
        if (transfer == null) {
            throw new MasterException("DataTransfer not found: " + id);
        }
        final var action = master.startECpdsAction(session, "update", transfer);
        Exception exception = null;
        final var now = System.currentTimeMillis();
        try {
            if (_log.isDebugEnabled()) {
                _log.debug("Updating schedule date to {} for DataTransfer {}", Format.formatTime(now), id);
            }
            transfer.setQueueTime(new Timestamp(now));
            transfer.setRetryTime(new Timestamp(now));
            transfer.setComment("Manualy scheduled for no sooner than " + Format.formatTime("MMM dd HH:mm:ss", now));
            master.addTransferHistory(transfer);
            master.getDataBase().update(transfer);
            master.reloadDestination(transfer);
            monitor.done();
        } catch (MasterException | DataBaseException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, "Setting schedule date to " + Format.formatTime(now), exception);
        }
    }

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
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     */
    @Override
    public Host updateHost(final ECpdsSession session, final Host host) throws MasterException, DataBaseException {
        final var monitor = new MonitorCall(
                "updateHost(" + session.getWebUser().getName() + "," + host.getName() + ")");
        final var action = master.startECpdsAction(session, "update", base.getHost(host.getName()));
        Exception exception = null;
        try {
            return monitor.done(master.updateHost(host));
        } catch (final DataBaseException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, null, host, exception);
        }
    }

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
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public long transfer(final ECpdsSession session, final byte[] bytes, final Host host, final String target,
            final long remotePosn) throws MasterException, DataBaseException, IOException {
        final var monitor = new MonitorCall("transfer(" + session.getWebUser().getName() + ",bytes[]," + host.getName()
                + "," + target + "," + remotePosn + ")");
        final var action = master.startECpdsAction(session, "upload", host);
        Exception exception = null;
        try {
            final var groupName = host.getTransferGroupName();
            final var servers = new TransferServerProvider("transfer", groupName).getTransferServersByLeastActivity();
            if (servers.isEmpty()) {
                throw new MasterException("No TransferServer(s) available for TransferGroup " + groupName);
            }
            return monitor.done(master.transfer(bytes, servers.get(0), host, target, remotePosn, -1));
        } catch (DataBaseException | MasterException | IOException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, "Uploading " + Format.formatSize(bytes.length) + " to " + target, exception);
        }
    }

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
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public String getReport(final ECpdsSession session, final Host host)
            throws MasterException, DataBaseException, IOException {
        final var monitor = new MonitorCall("getReport(" + session.getWebUser().getName() + "," + host.getName() + ")");
        final var action = master.startECpdsAction(session, "report", host);
        Exception exception = null;
        try {
            return monitor.done(master.getReport(host));
        } catch (DataBaseException | IOException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, null, exception);
        }
    }

    /**
     * Gets the output.
     *
     * @param session
     *            the session
     * @param host
     *            the host
     *
     * @return the output
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public RemoteInputStream getOutput(final ECpdsSession session, final Host host)
            throws MasterException, DataBaseException, IOException {
        final var monitor = new MonitorCall("getOutput(" + session.getWebUser().getName() + "," + host.getName() + ")");
        final var action = master.startECpdsAction(session, "output", host);
        Exception exception = null;
        try {
            return monitor.done(master.getOutput(host));
        } catch (final IOException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, null, exception);
        }
    }

    /**
     * {@inheritDoc}
     *
     * Execute a Directory script on the DataMover for the given host.
     */
    @Override
    public String execDirScript(final ECpdsSession session, final Host host, final String script)
            throws MasterException, DataBaseException, IOException {
        final var monitor = new MonitorCall(
                "execDirScript(" + session.getWebUser().getName() + "," + host.getName() + ")");
        final var action = master.startECpdsAction(session, "execDirScript", host);
        Exception exception = null;
        try {
            return monitor.done(master.execDirScript(host, script));
        } catch (final IOException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, null, exception);
        }
    }

    /**
     * {@inheritDoc}
     *
     * Resolve all static placeholder tokens in a plain-text Directory field.
     */
    @Override
    public String resolveDirText(final ECpdsSession session, final Host host, final String text)
            throws MasterException, DataBaseException, IOException {
        final var monitor = new MonitorCall(
                "resolveDirText(" + session.getWebUser().getName() + "," + host.getName() + ")");
        final var action = master.startECpdsAction(session, "resolveDirText", host);
        Exception exception = null;
        try {
            return monitor.done(master.resolveDirText(host, text));
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, null, exception);
        }
    }

    /**
     * {@inheritDoc}
     *
     * Resolve all static and transfer-specific placeholder tokens in a plain-text Directory field.
     */
    @Override
    public String resolveDirText(final ECpdsSession session, final Host host, final String text,
            final String transferId, final String valuesJson) throws MasterException, DataBaseException, IOException {
        final var monitor = new MonitorCall(
                "resolveDirText(" + session.getWebUser().getName() + "," + host.getName() + ")");
        final var action = master.startECpdsAction(session, "resolveDirText", host);
        Exception exception = null;
        try {
            return monitor.done(master.resolveDirText(host, text, transferId, valuesJson));
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, null, exception);
        }
    }

    /**
     * {@inheritDoc}
     *
     * Fetch the raw content of a remote URL/path via the host's configured ECtrans module on the DataMover.
     */
    @Override
    public String fetchUrlContent(final ECpdsSession session, final Host host, final String source, final int maxBytes)
            throws MasterException, DataBaseException, IOException {
        final var monitor = new MonitorCall(
                "fetchUrlContent(" + session.getWebUser().getName() + "," + host.getName() + ")");
        final var action = master.startECpdsAction(session, "fetchUrlContent", host);
        Exception exception = null;
        try {
            return monitor.done(master.fetchUrlContent(host, source, maxBytes));
        } catch (final IOException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, null, exception);
        }
    }

    /**
     * {@inheritDoc}
     *
     * Check whether an acquisition thread is currently running for the given Host.
     */
    @Override
    public boolean isAcquisitionRunning(final ECpdsSession session, final Host host) {
        return master.isAcquisitionRunning(host);
    }

    /**
     * {@inheritDoc}
     *
     * Trigger acquisition for the given Host immediately.
     */
    @Override
    public void triggerAcquisition(final ECpdsSession session, final Host host) {
        try {
            master.triggerAcquisition(host);
        } catch (final DataBaseException e) {
            _log.warn("triggerAcquisition for Host-{}", host.getName(), e);
        }
    }

    /**
     * {@inheritDoc}
     *
     * Interrupt a running acquisition thread for the given Host and immediately restart it.
     */
    @Override
    public void interruptAcquisition(final ECpdsSession session, final Host host) {
        try {
            master.interruptAquisitionFor(host);
        } catch (final DataBaseException e) {
            _log.warn("interruptAcquisition for Host-{}", host.getName(), e);
        }
    }

    /**
     *
     * @param session
     *            the session
     * @param proxy
     *            the proxy
     * @param host
     *            the host
     *
     * @return the host report
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public String getHostReport(final ECpdsSession session, final Host proxy, final Host host)
            throws MasterException, DataBaseException, IOException {
        final var monitor = new MonitorCall(
                "getHostReport(" + session.getWebUser().getName() + "," + proxy.getName() + "," + host.getName() + ")");
        final var action = master.startECpdsAction(session, "report", host);
        Exception exception = null;
        try {
            return monitor.done(master.getHostReport(proxy, host));
        } catch (DataBaseException | IOException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, "Getting trace through ProxyHost(" + proxy.getName() + ")", exception);
        }
    }

    /**
     * Clean data window.
     *
     * @param session
     *            the session
     * @param host
     *            the host
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public void cleanDataWindow(final ECpdsSession session, final Host host)
            throws MasterException, DataBaseException, IOException {
        final var monitor = new MonitorCall(
                "cleanDataWindow(" + session.getWebUser().getName() + "," + host.getName() + ")");
        final var action = master.startECpdsAction(session, "clean", (Host) host.clone());
        Exception exception = null;
        try {
            master.cleanDataWindow(host);
            monitor.done();
        } catch (DataBaseException | IOException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, null, host, exception);
        }
    }

    /**
     * Reset transfer statistics.
     *
     * @param session
     *            the session
     * @param host
     *            the host
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public void resetTransferStatistics(final ECpdsSession session, final Host host)
            throws MasterException, DataBaseException, IOException {
        final var monitor = new MonitorCall(
                "resetHostStats(" + session.getWebUser().getName() + "," + host.getName() + ")");
        final var action = master.startECpdsAction(session, "reset", (Host) host.clone());
        Exception exception = null;
        try {
            master.resetHostStats(host);
            monitor.done();
        } catch (final DataBaseException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, null, host, exception);
        }
    }

    /**
     * Gets the mover report.
     *
     * @param session
     *            the session
     * @param proxy
     *            the proxy
     *
     * @return the mover report
     *
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public String getMoverReport(final ECpdsSession session, final Host proxy)
            throws MasterException, DataBaseException, IOException {
        final var monitor = new MonitorCall(
                "getMoverReport(" + session.getWebUser().getName() + "," + proxy.getName() + ")");
        final var action = master.startECpdsAction(session, "report", proxy);
        Exception exception = null;
        try {
            return monitor.done(master.getMoverReport(proxy));
        } catch (DataBaseException | IOException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, null, exception);
        }
    }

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
     * @throws MasterException
     *             the master exception
     * @throws DataBaseException
     *             the data base exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public String getReport(final ECpdsSession session, final TransferServer server)
            throws MasterException, DataBaseException, IOException {
        final var monitor = new MonitorCall(
                "getReport(" + session.getWebUser().getName() + "," + server.getName() + ")");
        final var action = master.startECpdsAction(session, "report", server);
        Exception exception = null;
        try {
            return monitor.done(master.getReport(server));
        } catch (final IOException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, null, exception);
        }
    }

    @Override
    public boolean isTotpActive() {
        return master.hasAuthenticationProvider();
    }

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
     * @throws MasterException
     *             the master exception
     */
    @Override
    public boolean transferStatusUpdateAllowed(final long id, final String code) throws MasterException {
        final var monitor = new MonitorCall("transferStatusUpdateAllowed(" + id + "," + code + ")");
        return monitor.done(master.updateTransferStatus(id, code, false, null, null, true, false, true));
    }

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
     * @throws MasterException
     *             the master exception
     */
    @Override
    public boolean updateTransferStatus(final ECpdsSession session, final long id, final String code)
            throws MasterException {
        final var monitor = new MonitorCall(
                "updateTransferStatus(" + session.getWebUser().getName() + "," + id + "," + code + ")");
        final var transfer = master.getDataTransfer(id);
        if (transfer == null) {
            throw new MasterException("DataTransfer not found: " + id);
        }
        final var action = master.startECpdsAction(session, "update", transfer);
        final var webUser = action.getECpdsSession().getWebUser();
        Exception exception = null;
        var result = false;
        try {
            result = master.updateTransferStatus(id, code, true, action.getWebUserId(),
                    "By WebUser=" + webUser.getId() + " (" + webUser.getName() + ") from the web interface", true, true,
                    true);
            if (result) {
                master.reloadDestination(transfer);
            }
            return monitor.done(result);
        } catch (final MasterException e) {
            exception = e;
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action, "Setting status to " + StatusFactory.getDataTransferStatusName(true, code),
                    exception != null ? exception
                            : result ? null : new MasterException("DataTransfer status update not allowed"));
        }
    }

    /**
     * Resend data transfer events.
     *
     * @param root
     *            the root
     * @param dataTransferEventRequests
     *            the data transfer event requests
     */
    @Override
    public void resendDataTransferEvents(final String root,
            final DataTransferEventRequest[] dataTransferEventRequests) {
        final var monitor = new MonitorCall("resendDataTransferEvents(" + root + ",DataTransferEventRequest["
                + dataTransferEventRequests.length + "])");
        var eventsCount = 0;
        for (final DataTransferEventRequest request : dataTransferEventRequests) {
            try {
                final var destination = base.getDestination(request.getDestinationName());
                if (!destination.getMonitor()) {
                    continue;
                }
                final var destinationName = destination.getName();
                final var metaStream = request.getMetaStream();
                final var metaTime = request.getMetaTime();
                final var transfers = base.getDataTransfersByDestinationAndMetaData(request.getFrom(), request.getTo(),
                        destinationName, metaStream, metaTime);
                final var fromCache = master.getDataTransfers(destinationName);
                for (final DataTransfer transfer : fromCache) {
                    transfers.put(transfer.getId(), transfer);
                }
                final var reset = new ResetDestinationProductEvent(destinationName, metaStream, metaTime);
                reset.setTarget(root);
                final var array = transfers.values().toArray(new DataTransfer[0]);
                final var length = array.length;
                final var events = new PluginEvent<?>[length + 1];
                events[0] = reset;
                for (var k = 0; k < length; k++) {
                    events[1 + k] = new DataTransferEvent(root, array[k]);
                    events[1 + k].setSource("ManagementImpl.resendDataTransferEvents");
                }
                master.handle(events);
                eventsCount += length;
            } catch (final Exception e) {
                _log.warn("Resending DataTransfer(s)", e);
            }
        }
        monitor.done(eventsCount);
        if (dataTransferEventRequests.length > 0) {
            _log.debug("{} request(s) submitted: {} DataTransferEvent(s) sent", dataTransferEventRequests.length,
                    eventsCount);
        }
    }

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
     * @throws MasterException
     *             the master exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public byte[] exec(final ECpdsSession session, final Map<String, String> environment, final byte[] request,
            final String service) throws MasterException, IOException {
        final var monitor = new MonitorCall("exec(" + session.getWebUser().getName() + ",Map(" + environment.size()
                + "),byte[" + request.length + "]," + service + ")");
        var host = Cnf.at("Services", service);
        var port = -1;
        final int index;
        if (host != null && (index = host.indexOf(":")) != -1) {
            try {
                port = Integer.parseInt(host.substring(index + 1));
                host = host.substring(0, index);
            } catch (final Exception e) {
                _log.warn(e);
            }
        }
        if (host == null || port == -1) {
            throw new MasterException("Service not available");
        }
        final var socketConfig = new SocketConfig("ManagementEXEC");
        final var socket = socketConfig.getSocket(host, port);
        final var out = socket.getOutputStream();
        out.write((environment.size() + "\n").getBytes());
        out.flush();
        for (final Entry<String, String> entry : environment.entrySet()) {
            out.write((entry.getKey() + "\n").getBytes());
            out.write((entry.getValue() + "\n").getBytes());
            out.flush();
        }
        out.write(request);
        out.flush();
        final var result = new ByteArrayOutputStream();
        final var buffer = new byte[1024];
        final var in = socket.getInputStream();
        int read;
        while ((read = StreamPlugThread.readFully(in, buffer, 0, 1024)) > 0) {
            result.write(buffer, 0, read);
        }
        socket.close();
        return monitor.done(result.toByteArray());
    }

    /**
     * Gets the destination scheduler cache.
     *
     * @param destinationName
     *            the destination name
     *
     * @return the destination scheduler cache
     *
     * @throws MasterException
     *             the master exception
     * @throws RemoteException
     *             the remote exception
     */
    @Override
    public DestinationSchedulerCache getDestinationSchedulerCache(final String destinationName)
            throws MasterException, RemoteException {
        final var monitor = new MonitorCall("getDestinationSchedulerCache(" + destinationName + ")");
        try {
            final var cache = master.getDestinationSchedulerCache(destinationName);
            cache.setDataTransfersInCache(master.getDataTransfers(destinationName));
            return monitor.done(cache);
        } catch (final MasterException e) {
            _log.warn(e);
            throw e;
        } catch (final Exception e) {
            _log.warn(e);
            throw new MasterException(e.getMessage());
        }
    }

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
     * @throws DataBaseException
     *             the data base exception
     * @throws MasterException
     *             the master exception
     */
    @Override
    public String computeFilterEfficiency(final ECpdsSession session, final String destinationName, final String email,
            final String filter, final long date, final boolean includeStdby, final String pattern)
            throws DataBaseException, MasterException {
        final var monitor = new MonitorCall(
                "computeFilterEfficiency(" + session.getWebUser().getName() + "," + destinationName + "," + email + ","
                        + filter + "," + Format.formatTime(date) + "," + includeStdby + "," + pattern + ")");
        final var action = master.startECpdsAction(session, "compress", base.getDestination(destinationName));
        String message = null;
        Exception exception = null;
        try {
            return monitor.done(message = master.computeFilterEfficiency(destinationName, email, filter, date,
                    includeStdby, pattern));
        } catch (final Exception e) {
            exception = e;
            _log.warn(e);
            throw new MasterException(e.getMessage());
        } finally {
            master.logECpdsAction(action,
                    "Computing Filter Efficiency using " + filter + " on " + Format.formatTime(date)
                            + " (notification sent to " + email + ")" + (isNotEmpty(message) ? ": " + message : ""),
                    exception);
        }
    }

    /**
     * {@inheritDoc}
     *
     * Gets the volume usage snapshot from the in-memory WeightedAllocator cache.
     */
    @Override
    public Map<String, long[][]> getVolumeUsage(final String groupName) {
        final var monitor = new MonitorCall("getVolumeUsage(" + groupName + ")");
        return monitor.done(TransferServerProvider.getVolumeSnapshot(groupName));
    }

    /**
     * {@inheritDoc}
     *
     * Gets the mover volume usage snapshot from the in-memory per-mover cache.
     */
    @Override
    public Map<String, long[][]> getMoverVolumeUsage(final String moverName) {
        final var monitor = new MonitorCall("getMoverVolumeUsage(" + moverName + ")");
        return monitor.done(master.getMoverVolumeSnapshot(moverName));
    }

    @Override
    public Map<String, Long> getMoverVolumeUpdated(final String moverName) {
        return master.getMoverVolumeUpdated(moverName);
    }

    @Override
    public Map<String, List<StorageVolumeInfo>> getMoverStorageVolumeInfo(final String moverName)
            throws MasterException, RemoteException {
        return master.getMoverStorageVolumeSnapshot(moverName);
    }

    @Override
    public java.util.Set<String> getDisabledStorageVolumes() {
        return master.getDisabledStorageVolumes();
    }

    @Override
    public void setStorageVolumeDisabled(final ECpdsSession session, final String moverName, final int volume,
            final boolean disabled) throws Exception {
        requireWeatherAdministrator(session);
        final var server = base.getTransferServer(moverName);
        if (server == null || server.getTransferGroup() == null || volume < 0
                || volume >= server.getTransferGroup().getVolumeCount()) {
            throw new IllegalArgumentException("Unknown Data Mover or storage volume");
        }
        final var action = master.startECpdsAction(session, "setStorageVolumeDisabled");
        Exception failure = null;
        try {
            master.setStorageVolumeDisabled(moverName, volume, disabled);
            _log.warn("Data Mover {} volume {} {} by {}", moverName, volume, disabled ? "disabled" : "re-enabled",
                    session.getWebUser().getName());
        } catch (final Exception e) {
            failure = e;
            throw e;
        } finally {
            master.logECpdsAction(action,
                    (disabled ? "Disabled" : "Re-enabled") + " Data Mover " + moverName + " volume " + volume, failure);
        }
    }

    /**
     * Parses the {@code DataBase.alias} configuration value into its individual host/port node(s). Handles both a plain
     * single-host alias (e.g. {@code "jdbc:mysql://dbhost:3306/ecpds"}) and a MySQL/MariaDB failover cluster alias with
     * several comma-separated hosts (e.g. {@code "//host1:3309,host2:3309,host3:3309/ecpds?failOverReadOnly=false"}),
     * stripping any {@code scheme://} or bare leading {@code //}, then the trailing {@code /database?params} part,
     * before splitting the remaining host-list on commas. Each entry is split on its last {@code :} to separate host
     * from port; a missing/invalid port is left as {@code null}. Returns an empty list if the alias is blank or has no
     * host part.
     *
     * @param alias
     *            the {@code DataBase.alias} configuration/system-property value
     *
     * @return the list of {@code {host, port}} node maps, in the order configured (first is the primary)
     */
    static List<Map<String, Object>> parseDatabaseNodes(final String alias) {
        final List<Map<String, Object>> nodes = new ArrayList<>();
        if (alias == null || alias.isBlank()) {
            return nodes;
        }
        var hostList = alias;
        final var schemeSep = hostList.indexOf("://");
        if (schemeSep != -1) {
            hostList = hostList.substring(schemeSep + 3);
        } else if (hostList.startsWith("//")) {
            hostList = hostList.substring(2);
        }
        final var pathSep = hostList.indexOf('/');
        if (pathSep != -1) {
            hostList = hostList.substring(0, pathSep);
        }
        for (final var hostPort : hostList.split(",")) {
            if (hostPort.isBlank()) {
                continue;
            }
            final var colon = hostPort.lastIndexOf(':');
            final Map<String, Object> node = new HashMap<>();
            if (colon > 0) {
                node.put("host", hostPort.substring(0, colon));
                try {
                    node.put("port", Integer.valueOf(hostPort.substring(colon + 1)));
                } catch (final NumberFormatException e) {
                    node.put("port", null);
                }
            } else {
                node.put("host", hostPort);
                node.put("port", null);
            }
            nodes.add(node);
        }
        return nodes;
    }

    /**
     * Runs a single potentially-blocking live RMI probe (e.g. {@code getNetworkPluginInfos()} on a Data Mover or
     * Monitor) on {@link #TOPOLOGY_PROBE_EXECUTOR}, waiting at most {@link #TOPOLOGY_PROBE_TIMEOUT_MS} for it to
     * complete. If the probe does not finish in time, times out, is interrupted, or throws, the supplied
     * {@code fallback} is returned instead and the underlying task is left to complete or fail in the background (its
     * result is simply discarded) rather than blocking the caller any further.
     *
     * @param <T>
     *            the type of value the probe returns
     * @param probe
     *            the live RMI call to attempt
     * @param fallback
     *            the value to return if the probe does not complete within the timeout, or fails
     *
     * @return the probe's result, or {@code fallback}
     */
    private static <T> T _callWithTimeout(final java.util.concurrent.Callable<T> probe, final T fallback) {
        final var future = TOPOLOGY_PROBE_EXECUTOR.submit(probe);
        try {
            return future.get(TOPOLOGY_PROBE_TIMEOUT_MS, java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (final Throwable t) {
            future.cancel(true);
            return fallback;
        }
    }

    /**
     * {@inheritDoc}
     *
     * Builds the system topology snapshot: the Master's own host/plugins (read live and locally, from this same JVM's
     * PluginContainer), the configured database host (parsed from the {@code database.alias} system property set by the
     * startup script) plus its reachability (proven by the fact this very call reached the Master, which cannot serve
     * most requests without a working database connection), and every known DataMover (host/port from the
     * {@code TRANSFER_SERVER} table, "active" from its configuration flag, "up" from its most recent availability
     * snapshot, falling back to the configuration flag when no snapshot is available yet).
     */
    @Override
    public Map<String, Object> getSystemTopology() {
        final var monitor = new MonitorCall("getSystemTopology()");
        final Map<String, Object> topology = new HashMap<>();

        // Master: own host plus every locally-running plugin (ref/name/port/status), read live from this JVM.
        final Map<String, Object> masterInfo = new HashMap<>();
        masterInfo.put("host", master.getRoot());
        addPhysicalLocation(masterInfo, "master");
        final List<Map<String, Object>> pluginInfos = new ArrayList<>();
        try {
            for (final var info : master.getPluginContainer().getPluginInfos()) {
                final Map<String, Object> pluginInfo = new HashMap<>();
                pluginInfo.put("ref", info.getRef());
                pluginInfo.put("name", info.getName());
                final var plugin = master.getPluginContainer().getPlugin(info.getRef());
                final var status = master.getPluginContainer().getPluginStatus(info.getRef());
                final List<Integer> ports = plugin != null && "ON".equals(status) ? plugin.getListeningPorts()
                        : List.of();
                pluginInfo.put("port", ports.size() == 1 ? ports.get(0) : null);
                pluginInfo.put("ports", ports);
                pluginInfo.put("status", status);
                pluginInfos.add(pluginInfo);
            }
        } catch (final Throwable t) {
            _log.warn("getSystemTopology: listing Master plugins", t);
        }
        masterInfo.put("plugins", pluginInfos);
        topology.put("master", masterInfo);

        // Monitors: every ECpds Monitor instance currently connected to this Master (there can be more than one for
        // HA/scale-out), each queried live over its own existing MonitorInterface RMI connection for its own
        // host/plugins/ports - mirrors how DataMovers are listed below.
        //
        // Every step below is deliberately defensive (per-item try/catch, plus an outer try/catch around the whole
        // enumeration) and every live RMI call is time-bounded via _callWithTimeout(): a single unreachable/hung
        // Monitor or DataMover must never be able to stall - or, worse, entirely blank out - the topology response
        // for everyone else. Without this, one bad connection turns "No topology data available yet." into a
        // permanent state for the whole page, and that risk only grows with the number of connected components.
        final List<Map<String, Object>> monitors = new ArrayList<>();
        try {
            for (final var monitorRoot : master.getClientRoots("ECpdsMonitor")) {
                try {
                    final Map<String, Object> monitorInfo = new HashMap<>();
                    monitorInfo.put("name", monitorRoot);
                    monitorInfo.put("host", master.getClientHost("ECpdsMonitor", monitorRoot));
                    addPhysicalLocation(monitorInfo, "monitor." + monitorRoot);
                    final var monitorConnection = master.getMonitorInterface(monitorRoot);
                    monitorInfo.put("rmiConnected", monitorConnection != null);
                    if (monitorConnection != null) {
                        try {
                            monitorInfo.put("plugins",
                                    _callWithTimeout(monitorConnection::getNetworkPluginInfos, List.of()));
                        } catch (final Throwable t) {
                            _log.warn("getSystemTopology: listing plugins for Monitor {}", monitorRoot, t);
                        }
                    }
                    monitors.add(monitorInfo);
                } catch (final Throwable t) {
                    _log.warn("getSystemTopology: processing Monitor {}", monitorRoot, t);
                }
            }
        } catch (final Throwable t) {
            _log.warn("getSystemTopology: listing connected Monitors", t);
        }
        topology.put("monitors", monitors);

        // Database: host(s)/port(s) parsed from the configured alias (e.g. a single
        // "jdbc:mysql://dbhost:3306/ecpds" or a failover cluster like
        // "//host1:3309,host2:3309,host3:3309/ecpds?failOverReadOnly=false"); reachability is implied by the fact
        // this very call reached the Master, which cannot serve most requests without a working database connection.
        final Map<String, Object> databaseInfo = new HashMap<>();
        final var dbNodes = parseDatabaseNodes(Cnf.at("DataBase", "alias", System.getProperty("database.alias", "")));
        for (final var node : dbNodes) {
            addPhysicalLocation(node,
                    "database." + node.get("host") + ":" + (node.get("port") != null ? node.get("port") : 3306));
        }
        if (dbNodes.isEmpty()) {
            databaseInfo.put("host", "database");
            databaseInfo.put("port", null);
        } else {
            databaseInfo.put("host", dbNodes.get(0).get("host"));
            databaseInfo.put("port", dbNodes.get(0).get("port"));
            if (dbNodes.get(0).containsKey("physicalLocation")) {
                databaseInfo.put("physicalLocation", dbNodes.get(0).get("physicalLocation"));
            }
        }
        databaseInfo.put("nodes", dbNodes);
        databaseInfo.put("up", true);
        topology.put("database", databaseInfo);

        // DataMovers: configured host/port/active flag, plus the latest availability snapshot (last few minutes).
        // See the comment above the Monitors loop: same defensive/time-bounded approach, since this list can be much
        // longer (and is exactly the case reported to grow large enough to expose the missing safeguards).
        final List<Map<String, Object>> movers = new ArrayList<>();
        try {
            for (final TransferServer server : master.getECpdsBase().getTransferServerArray()) {
                try {
                    final Map<String, Object> moverInfo = new HashMap<>();
                    moverInfo.put("name", server.getName());
                    moverInfo.put("host", server.getHost());
                    addPhysicalLocation(moverInfo, "mover." + server.getName());
                    moverInfo.put("port", server.getPort());
                    moverInfo.put("transferGroup", server.getTransferGroupName());
                    final var active = server.getActive();
                    moverInfo.put("active", active);
                    var up = active;
                    try {
                        final var snapshots = master.getECpdsBase().getMoverAvailabilitySnapshots(server.getName(), 1);
                        if (!snapshots.isEmpty()) {
                            up = snapshots.get(snapshots.size() - 1)[1] == 1;
                        }
                    } catch (final Throwable t) {
                        // No snapshot yet (e.g. mover just added) — keep the configuration flag as a best-effort
                        // fallback.
                    }
                    moverInfo.put("up", up);
                    // If this Data Mover currently has a live, Mover-initiated control connection to this Master
                    // (the same kind of persistent connection this Monitor itself uses), fetch its own live
                    // plugin/port list over that existing MoverInterface RMI connection - the Master already talks
                    // to this Data Mover this way for every other management operation, so this adds no new
                    // channel. Time-bounded (see _callWithTimeout) so a single unresponsive Data Mover cannot stall
                    // the rest of this loop.
                    final var moverConnection = master.getDataMoverInterface(server.getName());
                    moverInfo.put("rmiConnected", moverConnection != null);
                    if (moverConnection != null) {
                        try {
                            moverInfo.put("plugins",
                                    _callWithTimeout(moverConnection::getNetworkPluginInfos, List.of()));
                        } catch (final Throwable t) {
                            _log.warn("getSystemTopology: listing plugins for DataMover {}", server.getName(), t);
                        }
                    }
                    movers.add(moverInfo);
                } catch (final Throwable t) {
                    _log.warn("getSystemTopology: processing DataMover {}", server.getName(), t);
                }
            }
        } catch (final Throwable t) {
            _log.warn("getSystemTopology: listing DataMovers", t);
        }
        topology.put("movers", movers);

        return monitor.done(topology);
    }

    @Override
    public Map<String, Object> getSystemPhysicalLocation(final String component) {
        return master.getSystemPhysicalLocation(component);
    }

    private void addPhysicalLocation(final Map<String, Object> info, final String component) {
        final var location = getSystemPhysicalLocation(component);
        if (!location.isEmpty()) {
            info.put("physicalLocation", location);
        }
    }

    /**
     * {@inheritDoc}
     *
     * Gets a live status snapshot of every Dissemination Host configured for the given destination.
     */
    @Override
    public java.util.List<Map<String, Object>> getDestinationHostsStatus(final String destinationName)
            throws MasterException {
        final var monitor = new MonitorCall("getDestinationHostsStatus(" + destinationName + ")");
        final var statuses = new ArrayList<Map<String, Object>>(
                master.getTransferScheduler().getDestinationHostsStatus(destinationName));
        try {
            for (final Host host : master.getECpdsBase().getHostsByDestinationId(destinationName)) {
                if (ecmwf.ecpds.master.transfer.HostOption.ACQUISITION.equals(host.getType())) {
                    statuses.add(master.getHostConnectionLimits().status(host, destinationName));
                }
            }
        } catch (final DataBaseException e) {
            _log.warn("Could not load acquisition Host status for " + destinationName, e);
            throw new MasterException("Could not load acquisition Host status for " + destinationName);
        }
        return monitor.done(statuses);
    }

    /**
     * {@inheritDoc}
     *
     * Returns availability snapshots for a DataMover from the database.
     */
    @Override
    public java.util.List<long[]> getMoverAvailability(final String moverName, final int hours) {
        final var monitor = new MonitorCall("getMoverAvailability(" + moverName + "," + hours + ")");
        try {
            return monitor.done(master.getECpdsBase().getMoverAvailabilitySnapshots(moverName, hours));
        } catch (final Exception e) {
            _log.warn("getMoverAvailability", e);
            return monitor.done(java.util.Collections.emptyList());
        }
    }

    /**
     * {@inheritDoc}
     *
     * Returns a snapshot of in-flight download counts for all data movers and volumes.
     */
    @Override
    public Map<String, int[]> getDownloadMetrics() {
        final var monitor = new MonitorCall("getDownloadMetrics()");
        return monitor.done(TransferScheduler.getDownloadMetricsSnapshot());
    }

    /**
     * {@inheritDoc}
     *
     * Returns the cached overall TLS certificate status across all movers and monitors. The cache is refreshed at most
     * once per hour, and immediately invalidated whenever a certificate is deployed or reloaded via this interface.
     * Severity levels: "OK" → all certs valid; "WARNING" → at least one is self-signed or expiring within 30 days;
     * "ERROR" → at least one is expired.
     */
    @Override
    public String getOverallCertStatus() throws MasterException, RemoteException {
        final var monitor = new MonitorCall("getOverallCertStatus()");
        if (System.currentTimeMillis() - certStatusCacheTime > CERT_STATUS_TTL) {
            _refreshCertStatusCache();
        }
        return monitor.done(certStatusCache);
    }

    /**
     * {@inheritDoc}
     *
     * Returns whether at least one feedback entry is unreviewed. The result is cached for a short period (5 minutes)
     * and invalidated immediately whenever feedback is reviewed or deleted.
     */
    @Override
    public boolean hasUnreviewedFeedback() throws MasterException, RemoteException {
        final var monitor = new MonitorCall("hasUnreviewedFeedback()");
        if (System.currentTimeMillis() - unreviewedFeedbackCacheTime > FEEDBACK_STATUS_TTL) {
            try {
                unreviewedFeedbackCache = base.hasUnreviewedFeedback();
            } catch (final Exception e) {
                _log.debug("hasUnreviewedFeedback: DB lookup failed", e);
            }
            unreviewedFeedbackCacheTime = System.currentTimeMillis();
        }
        return monitor.done(unreviewedFeedbackCache);
    }

    /**
     * {@inheritDoc}
     *
     * Immediately invalidates the cached unreviewed-feedback flag.
     */
    @Override
    public void invalidateUnreviewedFeedbackCache() throws MasterException, RemoteException {
        unreviewedFeedbackCacheTime = 0L;
    }

    /**
     * Scans all connected movers and monitors via RMI, parses each cert JSON snippet, and stores the worst-case status
     * in {@link #certStatusCache}. Called lazily by {@link #getOverallCertStatus()} and forced (by zeroing
     * {@code certStatusCacheTime}) after any certificate deployment or reload.
     */
    private synchronized void _refreshCertStatusCache() {
        var worst = "OK";
        // Movers
        try {
            for (final TransferServer server : base.getTransferServerArray()) {
                final var mover = master.getDataMoverInterface(server.getName());
                if (mover == null) {
                    continue;
                }
                try {
                    worst = _worstCertStatus(worst, mover.getHttpCertificateJson());
                } catch (final Exception e) {
                    _log.debug("_refreshCertStatusCache: mover {} unreachable: {}", server.getName(), e.getMessage());
                }
            }
        } catch (final Exception e) {
            _log.debug("_refreshCertStatusCache: error iterating movers", e);
        }
        // Monitors
        try {
            for (final String root : master.getClientRoots()) {
                if (!root.startsWith("ECpdsMonitor/")) {
                    continue;
                }
                final var monitorName = root.substring("ECpdsMonitor/".length());
                final var mi = master.getMonitorInterface(monitorName);
                if (mi == null) {
                    continue;
                }
                try {
                    worst = _worstCertStatus(worst, mi.getHttpCertificateJson());
                } catch (final Exception e) {
                    _log.debug("_refreshCertStatusCache: monitor {} unreachable: {}", monitorName, e.getMessage());
                }
            }
        } catch (final Exception e) {
            _log.debug("_refreshCertStatusCache: error iterating monitors", e);
        }
        certStatusCache = worst;
        certStatusCacheTime = System.currentTimeMillis();
        _log.info("_refreshCertStatusCache: overall certificate status updated to {}", worst);
    }

    /**
     * Returns the worse of two certificate status strings. Severity order: ERROR > WARNING > OK > UNKNOWN.
     *
     * @param current
     *            the current worst status so far
     * @param json
     *            a cert JSON snippet from a mover or monitor
     *
     * @return the new worst status
     */
    private static String _worstCertStatus(final String current, final String json) {
        if (json == null || "{}".equals(json)) {
            return current;
        }
        if (json.contains("\"expired\":true")) {
            return "ERROR";
        }
        if ("ERROR".equals(current)) {
            return current;
        }
        if (json.contains("\"expiringSoon\":true") || json.contains("\"selfSigned\":true")) {
            return "WARNING";
        }
        return current;
    }

    /**
     * {@inheritDoc}
     *
     * Returns a JSON-encoded certificate snapshot for every connected Data Mover.
     */
    @Override
    public Map<String, String> getHttpCertificatesJson(final ECpdsSession session) throws MasterException {
        final var monitor = new MonitorCall("getHttpCertificatesJson(" + session.getWebUser().getName() + ")");
        final var result = new java.util.LinkedHashMap<String, String>();
        try {
            for (final TransferServer server : base.getTransferServerArray()) {
                final var name = server.getName();
                final var mover = master.getDataMoverInterface(name);
                String json = "{}";
                if (mover != null) {
                    try {
                        json = mover.getHttpCertificateJson();
                    } catch (final Exception e) {
                        _log.warn("getHttpCertificatesJson: mover {} unreachable: {}", name, e.getMessage());
                    }
                }
                result.put(name, json);
            }
        } catch (final Exception e) {
            _log.warn("getHttpCertificatesJson failed", e);
        }
        return monitor.done(result);
    }

    /**
     * {@inheritDoc}
     *
     * Deploys a new TLS certificate to every connected Data Mover.
     */
    @Override
    public void deployHttpCertificateToAllMovers(final ECpdsSession session, final byte[] pkcs12Bytes,
            final String keystorePassword) throws MasterException {
        final var monitor = new MonitorCall("deployHttpCertificateToAllMovers(" + session.getWebUser().getName() + ")");
        try {
            for (final TransferServer server : base.getTransferServerArray()) {
                final var name = server.getName();
                final var mover = master.getDataMoverInterface(name);
                if (mover != null) {
                    try {
                        mover.deployHttpCertificate(pkcs12Bytes, keystorePassword);
                        _log.info("Deployed TLS certificate to Data Mover {}", name);
                    } catch (final Exception e) {
                        _log.warn("deployHttpCertificateToAllMovers: mover {} failed: {}", name, e.getMessage());
                    }
                }
            }
        } catch (final Exception e) {
            _log.warn("deployHttpCertificateToAllMovers failed", e);
        }
        certStatusCacheTime = 0L; // force status refresh on next query
        monitor.done();
    }

    /**
     * {@inheritDoc}
     *
     * Returns a JSON-encoded certificate snapshot for every connected Monitor daemon.
     */

    @Override
    public Map<String, String> getMonitorCertificatesJson(final ECpdsSession session) throws MasterException {
        final var monitor = new MonitorCall("getMonitorCertificatesJson(" + session.getWebUser().getName() + ")");
        final var result = new java.util.LinkedHashMap<String, String>();
        try {
            for (final String root : master.getClientRoots()) {
                if (!root.startsWith("ECpdsMonitor/")) {
                    continue;
                }
                final var monitorName = root.substring("ECpdsMonitor/".length());
                final var monitorInterface = master.getMonitorInterface(monitorName);
                String json = "{}";
                if (monitorInterface != null) {
                    try {
                        json = monitorInterface.getHttpCertificateJson();
                    } catch (final Exception e) {
                        _log.warn("getMonitorCertificatesJson: monitor {} threw exception: {}", monitorName,
                                e.getMessage());
                    }
                } else {
                    _log.warn("getMonitorCertificatesJson: monitor {} is not a MonitorServer "
                            + "(still running legacy HandlerServer?)", monitorName);
                }
                if ("{}".equals(json)) {
                    _log.warn("getMonitorCertificatesJson: monitor {} returned empty cert JSON", monitorName);
                }
                result.put(monitorName, json);
            }
        } catch (final Exception e) {
            _log.warn("getMonitorCertificatesJson failed", e);
        }
        return monitor.done(result);
    }

    /**
     * {@inheritDoc}
     *
     * Deploys a new TLS certificate to a single named Data Mover.
     */
    @Override
    public void deployHttpCertificateToMover(final ECpdsSession session, final String moverName,
            final byte[] pkcs12Bytes, final String keystorePassword) throws MasterException {
        final var monitor = new MonitorCall(
                "deployHttpCertificateToMover(" + session.getWebUser().getName() + "," + moverName + ")");
        try {
            final var mover = master.getDataMoverInterface(moverName);
            if (mover == null) {
                throw new MasterException("Data Mover '" + moverName + "' is not connected");
            }
            mover.deployHttpCertificate(pkcs12Bytes, keystorePassword);
            _log.info("Deployed TLS certificate to Data Mover {} by user {}", moverName,
                    session.getWebUser().getName());
        } catch (final MasterException e) {
            throw e;
        } catch (final Exception e) {
            throw new MasterException("deployHttpCertificateToMover failed for " + moverName + ": " + e.getMessage());
        }
        certStatusCacheTime = 0L; // force status refresh on next query
        monitor.done();
    }

    /**
     * {@inheritDoc}
     *
     * Deploys a new TLS certificate to every connected Monitor daemon via direct RMI calls to
     * {@link ecmwf.ecpds.monitor.MonitorInterface#deployHttpCertificate}.
     */

    @Override
    public void deployHttpCertificateToAllMonitors(final ECpdsSession session, final byte[] pkcs12Bytes,
            final String keystorePassword) throws MasterException {
        final var monitor = new MonitorCall(
                "deployHttpCertificateToAllMonitors(" + session.getWebUser().getName() + ")");
        try {
            for (final String root : master.getClientRoots()) {
                if (!root.startsWith("ECpdsMonitor/")) {
                    continue;
                }
                final var monitorName = root.substring("ECpdsMonitor/".length());
                final var monitorInterface = master.getMonitorInterface(monitorName);
                if (monitorInterface != null) {
                    try {
                        monitorInterface.deployHttpCertificate(pkcs12Bytes, keystorePassword);
                        _log.info("Deployed TLS certificate to Monitor {} by user {}", monitorName,
                                session.getWebUser().getName());
                    } catch (final Exception e) {
                        _log.warn("deployHttpCertificateToAllMonitors: monitor {} failed: {}", monitorName,
                                e.getMessage());
                    }
                } else {
                    _log.warn("deployHttpCertificateToAllMonitors: monitor {} is not a MonitorServer "
                            + "(still running legacy HandlerServer?)", monitorName);
                }
            }
        } catch (final Exception e) {
            _log.warn("deployHttpCertificateToAllMonitors failed", e);
        }
        certStatusCacheTime = 0L; // force status refresh on next query
        monitor.done();
    }

    /**
     * {@inheritDoc}
     *
     * Deploys a new TLS certificate to a single named Monitor daemon via a direct RMI call to
     * {@link ecmwf.ecpds.monitor.MonitorInterface#deployHttpCertificate}.
     */

    @Override
    public void deployHttpCertificateToMonitor(final ECpdsSession session, final String monitorName,
            final byte[] pkcs12Bytes, final String keystorePassword) throws MasterException {
        final var monitor = new MonitorCall(
                "deployHttpCertificateToMonitor(" + session.getWebUser().getName() + "," + monitorName + ")");
        try {
            final var monitorInterface = master.getMonitorInterface(monitorName);
            if (monitorInterface == null) {
                throw new MasterException(
                        "Monitor '" + monitorName + "' is not connected or is not running MonitorServer");
            }
            monitorInterface.deployHttpCertificate(pkcs12Bytes, keystorePassword);
            _log.info("Deployed TLS certificate to Monitor {} by user {}", monitorName, session.getWebUser().getName());
        } catch (final MasterException e) {
            throw e;
        } catch (final Exception e) {
            throw new MasterException(
                    "deployHttpCertificateToMonitor failed for " + monitorName + ": " + e.getMessage());
        }
        certStatusCacheTime = 0L; // force status refresh on next query
        monitor.done();
    }

    /**
     * {@inheritDoc}
     *
     * Triggers a certificate hot-reload from disk on every connected Data Mover.
     */

    @Override
    public void reloadHttpCertificateOnAllMovers(final ECpdsSession session) throws MasterException {
        final var monitor = new MonitorCall("reloadHttpCertificateOnAllMovers(" + session.getWebUser().getName() + ")");
        try {
            for (final TransferServer server : base.getTransferServerArray()) {
                final var name = server.getName();
                final var mover = master.getDataMoverInterface(name);
                if (mover != null) {
                    try {
                        mover.reloadHttpCertificate();
                        _log.info("Reloaded TLS certificate from disk on Data Mover {}", name);
                    } catch (final Exception e) {
                        _log.warn("reloadHttpCertificateOnAllMovers: mover {} failed: {}", name, e.getMessage());
                    }
                }
            }
        } catch (final Exception e) {
            _log.warn("reloadHttpCertificateOnAllMovers failed", e);
        }
        certStatusCacheTime = 0L; // force status refresh on next query
        monitor.done();
    }

    /**
     * {@inheritDoc}
     *
     * Triggers a certificate hot-reload from disk on every connected Monitor daemon.
     */

    @Override
    public void reloadHttpCertificateOnAllMonitors(final ECpdsSession session) throws MasterException {
        final var monitor = new MonitorCall(
                "reloadHttpCertificateOnAllMonitors(" + session.getWebUser().getName() + ")");
        try {
            for (final String root : master.getClientRoots()) {
                if (!root.startsWith("ECpdsMonitor/")) {
                    continue;
                }
                final var monitorName = root.substring("ECpdsMonitor/".length());
                final var monitorInterface = master.getMonitorInterface(monitorName);
                if (monitorInterface != null) {
                    try {
                        monitorInterface.reloadHttpCertificate();
                        _log.info("Reloaded TLS certificate from disk on Monitor {}", monitorName);
                    } catch (final Exception e) {
                        _log.warn("reloadHttpCertificateOnAllMonitors: monitor {} failed: {}", monitorName,
                                e.getMessage());
                    }
                } else {
                    _log.warn("reloadHttpCertificateOnAllMonitors: monitor {} is not a MonitorServer "
                            + "(still running legacy HandlerServer?)", monitorName);
                }
            }
        } catch (final Exception e) {
            _log.warn("reloadHttpCertificateOnAllMonitors failed", e);
        }
        certStatusCacheTime = 0L; // force status refresh on next query
        monitor.done();
    }

    /**
     * {@inheritDoc}
     *
     * Triggers a certificate hot-reload from disk on a single named Data Mover.
     */
    @Override
    public void reloadHttpCertificateOnMover(final ECpdsSession session, final String moverName)
            throws MasterException {
        final var monitor = new MonitorCall(
                "reloadHttpCertificateOnMover(" + session.getWebUser().getName() + "," + moverName + ")");
        try {
            final var mover = master.getDataMoverInterface(moverName);
            if (mover == null) {
                throw new MasterException("Data Mover '" + moverName + "' is not connected");
            }
            mover.reloadHttpCertificate();
            _log.info("Reloaded TLS certificate from disk on Data Mover {} by user {}", moverName,
                    session.getWebUser().getName());
        } catch (final MasterException e) {
            throw e;
        } catch (final Exception e) {
            throw new MasterException("reloadHttpCertificateOnMover failed for " + moverName + ": " + e.getMessage());
        }
        certStatusCacheTime = 0L; // force status refresh on next query
        monitor.done();
    }

    /**
     * {@inheritDoc}
     *
     * Triggers a certificate hot-reload from disk on a single named Monitor daemon.
     */
    @Override
    public void reloadHttpCertificateOnMonitor(final ECpdsSession session, final String monitorName)
            throws MasterException {
        final var monitor = new MonitorCall(
                "reloadHttpCertificateOnMonitor(" + session.getWebUser().getName() + "," + monitorName + ")");
        try {
            final var monitorInterface = master.getMonitorInterface(monitorName);
            if (monitorInterface == null) {
                throw new MasterException(
                        "Monitor '" + monitorName + "' is not connected or is not running MonitorServer");
            }
            monitorInterface.reloadHttpCertificate();
            _log.info("Reloaded TLS certificate from disk on Monitor {} by user {}", monitorName,
                    session.getWebUser().getName());
        } catch (final MasterException e) {
            throw e;
        } catch (final Exception e) {
            throw new MasterException(
                    "reloadHttpCertificateOnMonitor failed for " + monitorName + ": " + e.getMessage());
        }
        certStatusCacheTime = 0L; // force status refresh on next query
        monitor.done();
    }

    /**
     * {@inheritDoc}
     *
     * Also touches the {@link LiveTransferRegistry} so DataMovers keep sampling for a short window (see
     * {@link LiveTransferRegistry#touch()}).
     */
    @Override
    public LiveTransferSample[] getLiveTransfers() throws RemoteException {
        final var registry = LiveTransferRegistry.getInstance();
        registry.touch();
        return registry.getVisualizationSamples().toArray(new LiveTransferSample[0]);
    }

    @Override
    public SchedulerTrafficSnapshot getSchedulerTraffic(final String type) throws RemoteException {
        return master.getSchedulerTraffic(type);
    }

    /**
     * {@inheritDoc}
     *
     * If an administrator has stored a manual override (Admin Tasks &rarr; Origin Location, see
     * {@link DataBaseInterface#getOriginLocationOverride()}), it takes precedence and is returned as-is. Otherwise,
     * resolves the MasterServer's own hostname/IP address the same way any other Host is resolved (see
     * {@link DataBaseImpl#resolveGeoIp(String)}), including any {@code [GeoIP]} {@code forced.*} override. Since a
     * {@code forced.*} entry may be keyed by either the hostname or the IP address, both are tried - the hostname
     * first, then the IP address if that did not resolve (this also covers the common case of a {@code forced.<ip>=...}
     * override, which the hostname alone would never match).
     */
    @Override
    public double[] getLiveTransferOrigin() throws RemoteException {
        try {
            final var override = MasterManager.getDB().getOriginLocationOverride();
            if (override != null) {
                return override;
            }
        } catch (final Exception e) {
            _log.debug("Checking for a manual MasterServer origin location override", e);
        }
        return getAutomaticLiveTransferOrigin();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public double[] getAutomaticLiveTransferOrigin() throws RemoteException {
        try {
            final var local = InetAddress.getLocalHost();
            var geo = DataBaseImpl.resolveGeoIp(local.getCanonicalHostName());
            if (geo == null || geo.latitude() == null || geo.longitude() == null) {
                geo = DataBaseImpl.resolveGeoIp(local.getHostAddress());
            }
            if (geo != null && geo.latitude() != null && geo.longitude() != null) {
                return new double[] { geo.latitude(), geo.longitude() };
            }
        } catch (final Exception e) {
            _log.debug("Resolving MasterServer origin location", e);
        }
        return null;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getLiveTransferOriginHost() throws RemoteException {
        try {
            final var local = InetAddress.getLocalHost();
            return local.getCanonicalHostName() + " (" + local.getHostAddress() + ")";
        } catch (final Exception e) {
            _log.debug("Resolving MasterServer origin hostname/address", e);
            return null;
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public long getLiveTransferBytes24h() throws RemoteException {
        return master.getActualTrafficTotals().values().stream().mapToLong(Long::longValue).sum();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public long getLiveTransferBytes24h(final String direction) throws RemoteException {
        final var totals = master.getActualTrafficTotals();
        if (totals.containsKey(direction))
            return totals.get(direction);
        if (LiveTransferSample.DIRECTION_ACQUISITION.equals(direction))
            return totals.get("Acquisition") + totals.get("Source");
        return totals.get("Dissemination") + totals.get("Replication") + totals.get("Backup") + totals.get("Proxy");
    }

    @Override
    public java.util.Map<String, Long> getLiveTransferBytes24hByType() throws RemoteException {
        return master.getActualTrafficTotals();
    }

    private record WeatherViewerKey(String user, long revision) {
    }

    private final com.google.common.cache.Cache<WeatherViewerKey, ecmwf.ecpds.master.weather.WeatherViewer> weatherViewers = com.google.common.cache.CacheBuilder
            .newBuilder().maximumSize(200).expireAfterWrite(15, java.util.concurrent.TimeUnit.SECONDS).build();
    private final com.google.common.cache.Cache<java.util.List<String>, Map<String, GeoPoint>> weatherLocations = com.google.common.cache.CacheBuilder
            .newBuilder().maximumSize(4).expireAfterWrite(5, java.util.concurrent.TimeUnit.MINUTES).build();

    @Override
    public ecmwf.ecpds.master.weather.WeatherViewer getWeatherViewer(ECpdsSession session, boolean includePaths)
            throws Exception {
        if (session == null || session.getWebUser() == null) {
            throw new MasterException("Authenticated weather viewer required");
        }
        final var base = master.getECpdsBase();
        final var user = base.getWebUser(session.getWebUser().getId());
        if (!user.getActive()) {
            throw new MasterException("Inactive weather viewer");
        }
        final var categories = base.getCategoriesPerUserId(user.getId());
        final var required = base.getCategoriesPerResourceId("/do/monitoring/");
        if (categories.stream().noneMatch(
                c -> c.getActive() && required.stream().anyMatch(r -> r.getActive() && r.getId() == c.getId()))) {
            throw new MasterException("Weather viewer access denied");
        }
        if (!master.getWeatherAdministration().viewerEnabled()) {
            weatherViewers.invalidateAll();
            return new ecmwf.ecpds.master.weather.WeatherViewer(false, System.currentTimeMillis(), java.util.List.of());
        }
        final var key = new WeatherViewerKey(user.getId(), master.getWeatherAdministration().viewerRevision());
        if (!includePaths)
            return new ecmwf.ecpds.master.weather.WeatherViewer(true, System.currentTimeMillis(), java.util.List.of());
        final var cached = weatherViewers.getIfPresent(key);
        if (cached != null)
            return cached;
        final var hosts = java.util.Set.copyOf(base.getAuthorisedHosts(user.getId()));
        final var destinations = java.util.Set.copyOf(base.getAuthorisedDestinations(user.getId()));
        final var snapshot = master.getWeatherAdministration().viewer(hosts, destinations, false);
        final var targets = master.getWeatherAdministration().status().paths().stream()
                .map(ecmwf.ecpds.master.weather.WeatherObservation.Path::configuredTarget).distinct().sorted().toList();
        final var resolved = targets.isEmpty() ? java.util.Map.<String, GeoPoint> of()
                : weatherLocations.get(targets, () -> Map.copyOf(getGeoLocations(targets.toArray(String[]::new))));
        final var locations = new java.util.HashMap<String, GeoPoint>();
        for (final var path : master.getWeatherAdministration().status().paths()) {
            if (snapshot.paths().stream().anyMatch(p -> p.hostId().equals(path.hostId()))) {
                if (resolved.get(path.configuredTarget()) != null) {
                    locations.put(path.hostId(), resolved.get(path.configuredTarget()));
                }
            }
        }
        final var result = new ecmwf.ecpds.master.weather.WeatherViewer(snapshot.enabled(), snapshot.measuredAt(),
                snapshot.paths().stream().map(p -> {
                    final var geo = locations.get(p.hostId());
                    return new ecmwf.ecpds.master.weather.WeatherViewer.Path(p.source(), p.hostId(), p.protocol(),
                            p.successes(), p.failures(), p.cancellations(), p.unknown(), p.sockets(), p.lastObserved(),
                            p.rttMs(), geo == null ? null : geo.latitude(), geo == null ? null : geo.longitude(),
                            p.probeMode(), p.probeOutcome(), p.probedAt(), p.probeLatencyMs(), p.leg());
                }).toList());
        weatherViewers.put(key, result);
        return result;
    }

    private void requireWeatherAdministrator(ECpdsSession session) throws Exception {
        if (session == null || session.getWebUser() == null) {
            throw new MasterException("Administrator session required");
        }
        final var base = master.getECpdsBase();
        final var webUser = base.getWebUser(session.getWebUser().getId());
        if (!webUser.getActive()) {
            throw new MasterException("Inactive administrator");
        }
        final var required = base.getCategoriesPerResourceId("/do/admin/");
        for (final var category : base.getCategoriesPerUserId(webUser.getId())) {
            if (category.getActive() && required.stream()
                    .anyMatch(allowed -> allowed.getActive() && allowed.getId() == category.getId())) {
                return;
            }
        }
        throw new MasterException("Administration access denied");
    }

    @Override
    public OperationalEventJournalStatus getOperationalEventJournalStatus(final ECpdsSession session,
            final boolean includeQueue) throws Exception {
        requireJournalOperations(session);
        return OperationalEvents.journalStatus(base, includeQueue);
    }

    private void requireJournalOperations(final ECpdsSession session) throws Exception {
        if (session == null || session.getWebUser() == null) {
            throw new MasterException("Operations session required");
        }
        final var user = base.getWebUser(session.getWebUser().getId());
        if (!user.getActive()) {
            throw new MasterException("Inactive Operations user");
        }
        final var categories = base.getCategoriesPerUserId(user.getId());
        final var resources = Arrays.stream(base.getUrlArray()).map(ecmwf.common.database.Url::getName).toList();
        final var linked = Arrays.stream(base.getCatUrlArray()).map(ecmwf.common.database.CatUrl::getUrlName).toList();
        final var monitoring = new ArrayList<>(
                base.getCategoriesPerResourceId(journalResourcePath("/do/monitoring", resources, linked)));
        monitoring.addAll(base.getCategoriesPerResourceId(journalResourcePath("/do/monitoring/", resources, linked)));
        if (!hasJournalOperationsAccess(categories, monitoring,
                base.getCategoriesPerResourceId(journalResourcePath("/do/transfer/history/", resources, linked)))) {
            throw new MasterException("Operations access denied");
        }
    }

    static String journalResourcePath(final String path, final Collection<String> resources,
            final Collection<String> linked) throws MasterException {
        if (resources.contains(path)) {
            return path;
        }
        // Match the Monitor's exact-resource lookup followed by authoritative linked-parent lookup.
        var candidate = path;
        while (!candidate.isEmpty()) {
            if (linked.contains(candidate)) {
                return candidate;
            }
            final var slash = candidate.substring(0, candidate.length() - 1).lastIndexOf('/');
            if (slash < 0) {
                break;
            }
            candidate = candidate.substring(0, slash + 1);
        }
        throw new MasterException("No Operations resource found");
    }

    static boolean hasJournalOperationsAccess(final Collection<ecmwf.common.database.Category> categories,
            final Collection<ecmwf.common.database.Category> monitoring,
            final Collection<ecmwf.common.database.Category> history) {
        return java.util.stream.Stream.of(monitoring, history).allMatch(required -> categories.stream().anyMatch(
                c -> c.getActive() && required.stream().anyMatch(r -> r.getActive() && r.getId() == c.getId())));
    }

    @Override
    public Map<String, Object> getMQTTActivity(final ECpdsSession session, final long since, final String destination,
            final String topic, final String status, final int offset) throws Exception {
        if (session == null || session.getWebUser() == null) {
            throw new MasterException("Authenticated MQTT activity viewer required");
        }
        final var user = base.getWebUser(session.getWebUser().getId());
        final var required = base.getCategoriesPerResourceId("/do/monitoring/");
        final var categories = base.getCategoriesPerUserId(user.getId());
        if (!user.getActive() || categories.stream().noneMatch(
                c -> c.getActive() && required.stream().anyMatch(r -> r.getActive() && r.getId() == c.getId()))) {
            throw new MasterException("MQTT activity access denied");
        }
        final var activeCategories = categories.stream().filter(ecmwf.common.database.Category::getActive)
                .map(ecmwf.common.database.Category::getId).collect(java.util.stream.Collectors.toSet());
        final var prefix = "/do/transfer/destination/operations/";
        final var destinations = java.util.Arrays.stream(base.getCatUrlArray())
                .filter(link -> activeCategories.contains(link.getCategoryId()))
                .map(ecmwf.common.database.CatUrl::getUrlName)
                .filter(url -> url.startsWith(prefix) && url.endsWith("/"))
                .map(url -> url.substring(prefix.length(), url.length() - 1))
                .collect(java.util.stream.Collectors.toSet());
        return master.getMQTTActivity().snapshot(destinations, Math.max(0, since),
                destination == null ? "" : destination, topic == null ? "" : topic, status == null ? "" : status,
                Math.max(0, offset));
    }

    @Override
    public void setOperationalEventCollectionPaused(final ECpdsSession session, final boolean paused) throws Exception {
        requireJournalOperations(session);
        final var action = master.startECpdsAction(session, "update");
        Exception failure = null;
        try {
            OperationalEvents.setCollectionPaused(paused);
        } catch (final Exception e) {
            failure = e;
            throw e;
        } finally {
            master.logECpdsAction(action, "Operational event collection " + (paused ? "paused" : "resumed"), failure);
        }
    }

    @Override
    public void setOperationalEventDeliveryPaused(final ECpdsSession session, final boolean paused) throws Exception {
        requireJournalOperations(session);
        final var action = master.startECpdsAction(session, "update");
        Exception failure = null;
        try {
            OperationalEvents.setDeliveryPaused(paused);
        } catch (final Exception e) {
            failure = e;
            throw e;
        } finally {
            master.logECpdsAction(action, "Operational event delivery " + (paused ? "paused" : "resumed"), failure);
        }
    }

    @Override
    public long discardOperationalEventJournal(final ECpdsSession session) throws Exception {
        requireJournalOperations(session);
        final var action = master.startECpdsAction(session, "delete");
        Exception failure = null;
        long discarded = 0;
        try {
            discarded = OperationalEvents.discardPendingEvents();
            return discarded;
        } catch (final Exception e) {
            failure = e;
            throw e;
        } finally {
            master.logECpdsAction(action,
                    "Operational event journal discard for owner "
                            + OperationalEvents.journalStatus(base, false).owner() + ": " + discarded
                            + " pending events permanently discarded (database and memory queue)",
                    failure);
        }
    }

    @Override
    public Map<String, String> getStorageLifecycleState(final long fileId) throws Exception {
        return master.getStorageLifecycle().describe(fileId);
    }

    @Override
    public Map<String, Map<String, String>> getStorageLifecycleReport(final ECpdsSession session) throws Exception {
        requireWeatherAdministrator(session);
        return master.getStorageLifecycle().report();
    }

    @Override
    public String getStorageLifecycleActivity(final ECpdsSession session) throws Exception {
        requireWeatherAdministrator(session);
        return master.getStorageLifecycle().getActivity();
    }

    @Override
    public void setStorageFilePin(final ECpdsSession session, final long fileId, final long until, final String reason)
            throws Exception {
        requireWeatherAdministrator(session);
        final var file = base.getDataFile(fileId);
        final var action = master.startECpdsAction(session, "storagehold", file);
        Exception failure = null;
        try {
            master.getStorageLifecycle().pin(fileId, until, reason, session.getWebUser().getName());
        } catch (final Exception e) {
            failure = e;
            _log.warn("Storage hold update failed for DataFile {}", fileId, e);
            throw e;
        } finally {
            master.logECpdsAction(action, null, failure);
        }
    }

    @Override
    public ecmwf.ecpds.master.weather.WeatherAdministration.Status getWeatherAdministration(ECpdsSession session)
            throws Exception {
        requireWeatherAdministrator(session);
        return master.getWeatherAdministration().status();
    }

    @Override
    public ecmwf.ecpds.master.weather.WeatherAdministration.Status saveWeatherSelection(ECpdsSession session,
            long expectedRevision, java.util.Set<ecmwf.ecpds.master.weather.WeatherObservation.Path> paths)
            throws Exception {
        requireWeatherAdministrator(session);
        validateWeatherPaths(paths);
        if (master.getWeatherAutomation().status().configuration().automatic())
            throw new IllegalStateException("Disable automatic selection before saving a fixed manual scope");
        final var action = master.startECpdsAction(session, "saveNetworkWeatherSelection");
        Exception failure = null;
        try {
            return master.getWeatherAdministration().save(expectedRevision, paths, session.getWebUser().getId());
        } catch (Exception e) {
            failure = e;
            throw e;
        } finally {
            master.logECpdsAction(action,
                    "Manual Network Weather scope: " + paths.size() + " paths; collection disabled", failure);
        }
    }

    private void validateWeatherPaths(java.util.Set<ecmwf.ecpds.master.weather.WeatherObservation.Path> paths)
            throws Exception {
        if (paths == null) {
            throw new IllegalArgumentException("Missing Network Weather paths");
        }
        ecmwf.ecpds.master.weather.WeatherLimits.configured().validateSelection(paths);
        final var base = master.getECpdsBase();
        for (final var path : paths) {
            final var host = base.getHost(path.hostId());
            if (!host.getActive()
                    || !(ecmwf.ecpds.master.transfer.HostOption.DISSEMINATION.equals(host.getType())
                            || ecmwf.ecpds.master.transfer.HostOption.ACQUISITION.equals(host.getType()))
                    || !java.util.Objects.equals(host.getHost(), path.configuredTarget())
                    || !java.util.Objects.equals(host.getTransferMethodName(), path.protocol())
                    || !host.getType().toUpperCase(java.util.Locale.ROOT).equals(path.leg())) {
                throw new IllegalArgumentException(
                        "Path does not match an active dissemination or acquisition Host configuration");
            }
        }
    }

    @Override
    public ecmwf.ecpds.master.weather.WeatherAdministration.Status setWeatherCollectionEnabled(ECpdsSession session,
            long expectedRevision, boolean enabled) throws Exception {
        requireWeatherAdministrator(session);
        final var action = master.startECpdsAction(session,
                enabled ? "activateNetworkWeatherCollection" : "deactivateNetworkWeatherCollection");
        Exception failure = null;
        try {
            if (enabled) {
                validateWeatherPaths(java.util.Set.copyOf(master.getWeatherAdministration().status().paths()));
            }
            return master.getWeatherAdministration().setCollectionEnabled(expectedRevision, enabled,
                    session.getWebUser().getId());
        } catch (Exception e) {
            failure = e;
            throw e;
        } finally {
            master.logECpdsAction(action, "Network Weather collection " + (enabled ? "activation" : "deactivation")
                    + "; expected revision=" + expectedRevision, failure);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public ecmwf.ecpds.master.weather.WeatherAutomation.Status getWeatherAutomation(ECpdsSession session)
            throws Exception {
        requireWeatherAdministrator(session);
        return master.getWeatherAutomation().status();
    }

    @Override
    public ecmwf.ecpds.master.weather.WeatherProbes.Status getWeatherProbes(ECpdsSession session) throws Exception {
        requireWeatherAdministrator(session);
        return master.getWeatherAdministration().probes().status();
    }

    @Override
    public void configureWeatherAutomation(ECpdsSession session,
            ecmwf.ecpds.master.weather.WeatherAutomation.Configuration configuration) throws Exception {
        requireWeatherAdministrator(session);
        final var action = master.startECpdsAction(session, "configureNetworkWeatherAutomation");
        Exception failure = null;
        try {
            master.getWeatherAutomation().configure(configuration);
        } catch (Exception e) {
            failure = e;
            throw e;
        } finally {
            master.logECpdsAction(action, "Weather discovery/probe policy revision=" + configuration.revision(),
                    failure);
        }
    }

    @Override
    public void reassessWeather(ECpdsSession session) throws Exception {
        requireWeatherAdministrator(session);
        final var action = master.startECpdsAction(session, "reassessNetworkWeather");
        Exception failure = null;
        try {
            master.getWeatherAutomation().request();
        } catch (Exception e) {
            failure = e;
            throw e;
        } finally {
            master.logECpdsAction(action, "Weather reassessment requested; completion is asynchronous", failure);
        }

    }

    @Override
    public java.util.List<ecmwf.common.database.WeatherDiscoveryStore.Candidate> findWeatherCandidates(
            ECpdsSession session, String source, int days, String protocol) throws Exception {
        requireWeatherAdministrator(session);
        try {
            return new ecmwf.common.database.WeatherDiscoveryStore(base).successfulCandidates(source, days, protocol);
        } catch (final DataBaseException e) {
            _log.warn("Searching Network Weather candidate history", e);
            // RMI clients do not load JDBC driver classes, including exception causes.
            throw new IllegalStateException("Unable to query candidate history: " + e.getMessage());
        }
    }

    @Override
    public String[] getActiveProxyHostNames() throws RemoteException {
        return master.getActiveProxyHostNames();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public ProxyHostStatus[] getEnabledProxyHosts() {
        try {
            final var activeRoots = Arrays.asList(master.getActiveProxyHostNames());
            final var enabledProxyHosts = base
                    .getFilteredHosts("All", "All", "All", HostOption.PROXY, "",
                            new DataBaseCursor("0", "1", 0, Integer.MAX_VALUE))
                    .stream().filter(Host::getActive).toList();
            final List<ProxyHostStatus> result = new ArrayList<>();
            for (final var proxyHost : enabledProxyHosts) {
                final var setup = ECtransGroups.Module.HOST_PROXY.getECtransSetup(proxyHost.getData());
                final var root = setup.getString(ECtransOptions.HOST_PROXY_ROOT);
                // Same matching rules as the location fallback in getGeoLocations(): an explicitly configured
                // proxy.root is matched exactly; with none configured, this Host can only be assumed connected
                // when it is the sole enabled Proxy Host (no ambiguity) and at least one Continental Mover is
                // currently connected at all.
                final var connected = root != null && !root.isBlank() ? activeRoots.contains(root)
                        : enabledProxyHosts.size() == 1 && !activeRoots.isEmpty();
                // getFilteredHosts() above is a hand-built, column-by-column raw query that never populates
                // hostLocation on any Host it returns (unlike a normal Hibernate entity load) - re-fetch this one
                // Host fully (the same way the Host edit page does, via base.getHost()) so its actual, manually-set
                // location is available; fall back to the incomplete object (still resolves via live GeoIP through
                // _resolveProxyHostLocation()) if that single-row lookup fails for any reason.
                Host fullyLoadedProxyHost;
                try {
                    fullyLoadedProxyHost = base.getHost(proxyHost.getName());
                } catch (final DataBaseException e) {
                    _log.debug("Re-fetching Proxy Host '{}' for its location", proxyHost.getName(), e);
                    fullyLoadedProxyHost = proxyHost;
                }
                // Resolved here, directly from this actual Host object, rather than left to the generic
                // address-keyed getGeoLocations() - see ProxyHostStatus's own javadoc for why.
                final var geo = _resolveProxyHostLocation(fullyLoadedProxyHost);
                result.add(new ProxyHostStatus(proxyHost.getName(), proxyHost.getHost(), connected, root,
                        geo != null ? geo.latitude() : null, geo != null ? geo.longitude() : null,
                        fullyLoadedProxyHost.getNickname()));
            }
            return result.toArray(new ProxyHostStatus[0]);
        } catch (final Exception e) {
            _log.warn("getEnabledProxyHosts", e);
            return new ProxyHostStatus[0];
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public Map<String, GeoPoint> getGeoLocations(final String[] hostNames) throws RemoteException {
        final Map<String, GeoPoint> result = new HashMap<>();
        if (hostNames != null) {
            final Map<String, DataBaseImpl.GeoIpResult> cloudLocations = new HashMap<>();
            final Map<String, String> cloudProviders = new HashMap<>();
            try {
                // Cloud host addresses use configured regions; proxy roots are resolved separately.
                for (final var host : base.getHostArray()) {
                    final var provider = DataBaseImpl.resolveCloudProvider(base, host);
                    if (!provider.isEmpty()) {
                        cloudProviders.put(DataBaseImpl.normalizeGeoAddress(host.getHost()), provider);
                        final var ip = host.getHostLocation() != null ? host.getHostLocation().getIp() : null;
                        if (ip != null) {
                            cloudProviders.put(DataBaseImpl.normalizeGeoAddress(ip), provider);
                        }
                    }
                    if (!Boolean.TRUE.equals(host.getAutomaticLocation())) {
                        continue;
                    }
                    final var location = DataBaseImpl.resolveConfiguredGeoLocation(base, host);
                    if (location != null) {
                        cloudLocations.put(DataBaseImpl.normalizeGeoAddress(host.getHost()), location);
                        final var hostLocation = host.getHostLocation();
                        if (hostLocation != null && hostLocation.getIp() != null) {
                            cloudLocations.put(DataBaseImpl.normalizeGeoAddress(hostLocation.getIp()), location);
                        }
                    }
                }
            } catch (final Exception e) {
                _log.debug("Resolving configured cloud locations for the globe", e);
            }
            for (final var hostName : hostNames) {
                if (hostName == null || hostName.isBlank() || result.containsKey(hostName)) {
                    continue;
                }
                final var geo = cloudLocations.get(DataBaseImpl.normalizeGeoAddress(hostName));
                final var resolved = geo != null ? geo : _resolveGeoIpQuietly(hostName);
                if (resolved != null && resolved.latitude() != null && resolved.longitude() != null) {
                    final var provider = cloudProviders.get(DataBaseImpl.normalizeGeoAddress(hostName));
                    result.put(hostName,
                            new GeoPoint(resolved.latitude(), resolved.longitude(), resolved.country(), provider));
                }
            }
        }
        return result;
    }

    /**
     * Resolves a single hostName's geolocation via {@link DataBaseImpl#resolveGeoIp(String)}, returning {@code null}
     * instead of throwing on any failure (e.g. the name/address cannot be resolved via DNS) - a thin wrapper used by
     * {@link #getGeoLocations(String[])} to attempt more than one candidate hostName per entry without duplicating its
     * try/catch/logging.
     *
     * @param hostName
     *            the host name or address to resolve
     *
     * @return the resolved {@link ecmwf.ecpds.master.DataBaseImpl.GeoIpResult GeoIpResult}, or {@code null}
     */
    private static DataBaseImpl.GeoIpResult _resolveGeoIpQuietly(final String hostName) {
        try {
            return DataBaseImpl.resolveGeoIp(hostName);
        } catch (final Exception e) {
            _log.debug("Resolving geolocation for {}", hostName, e);
            return null;
        }
    }

    /**
     * Resolves a Proxy-type Host's own location, preferring its stored {@link ecmwf.common.database.HostLocation}
     * (manually entered by an administrator, or previously auto-resolved and cached - the same source
     * {@code getHostsForMap()}/the Host Map page already uses) over a fresh live GeoIP lookup of its raw address. A
     * Continental Mover's Proxy Host is very often reachable only by a short, non-FQDN name (its {@code proxy.root}
     * value has to match that exactly) that plain GeoIP cannot place on its own - which is exactly the case a manual
     * location override exists for, so ignoring it here and re-resolving the address live would silently discard an
     * administrator's correction every time.
     *
     * @param proxyHost
     *            the Proxy-type Host to resolve
     *
     * @return the resolved location, or {@code null} if neither a stored location nor a live GeoIP lookup succeeded
     */
    private static DataBaseImpl.GeoIpResult _resolveProxyHostLocation(final Host proxyHost) {
        final var location = proxyHost.getHostLocation();
        if (location != null && location.getLatitude() != null && location.getLongitude() != null) {
            return new DataBaseImpl.GeoIpResult(location.getLatitude(), location.getLongitude(), null, null, null,
                    null);
        }
        return _resolveGeoIpQuietly(proxyHost.getHost());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public long[] getDataPortalActivity() throws RemoteException {
        final var registry = DataPortalActivityRegistry.getInstance();
        return new long[] { master.getIncomingConnectionsCount(), Math.round(registry.getBytesInPerSecond()),
                Math.round(registry.getBytesOutPerSecond()) };
    }
}
