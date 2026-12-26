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

package ecmwf.ecpds.mover;

/**
 * ECMWF Product Data Store (OpenECPDS) Project
 *
 * @author Laurent Gougeon - syi@ecmwf.int, ECMWF.
 * @version 6.7.7
 * @since 2024-07-01
 */

import static ecmwf.common.ectrans.ECtransGroups.Module.DESTINATION_INCOMING;
import static ecmwf.common.ectrans.ECtransGroups.Module.USER_PORTAL;

import java.io.Closeable;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.OutputStream;
import java.rmi.RemoteException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.ConcurrentModificationException;
import java.util.StringTokenizer;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import javax.management.timer.Timer;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import ecmwf.common.database.Destination;
import ecmwf.common.database.IncomingConnection;
import ecmwf.common.ecaccess.ECauthToken;
import ecmwf.common.ecaccess.EccmdException;
import ecmwf.common.ecaccess.FileListElement;
import ecmwf.common.ecaccess.NativeAuthenticationProvider;
import ecmwf.common.ecaccess.StarterServer;
import ecmwf.common.ecaccess.UserSession;
import ecmwf.common.ectrans.ECtransOptions;
import ecmwf.common.ectrans.ECtransSetup;
import ecmwf.common.rmi.RmiStubTransport;
import ecmwf.common.rmi.SocketConfig;
import ecmwf.common.technical.Cnf;
import ecmwf.common.technical.ProxySocket;
import ecmwf.common.technical.ProxyEvent;
import ecmwf.common.technical.SessionCache;
import ecmwf.common.technical.ThrottledOutputStream;
import ecmwf.common.text.Format;
import ecmwf.ecpds.master.IncomingProfile;
import ecmwf.ecpds.master.MasterException;
import ecmwf.ecpds.master.plugin.ecpds.ECpdsClient;
import ecmwf.ecpds.mover.plugin.http.DirectHttpUploadSession;

/**
 * The Class MoverProvider.
 */
public final class MoverProvider extends NativeAuthenticationProvider {
    /** The Constant _log. */
    private static final Logger _log = LogManager.getLogger(MoverProvider.class);

    private static boolean supportsDirectUploadCallback(final RmiStubTransport.Kind transport, final boolean trustedTls,
            final boolean allowPlaintext) {
        return transport == RmiStubTransport.Kind.MUTUAL_TLS_FACTORY
                || trustedTls && transport == RmiStubTransport.Kind.TRUSTED_TLS_FACTORY
                || allowPlaintext && transport == RmiStubTransport.Kind.NON_TLS_FACTORY;
    }

    /** The Constant _mover. */
    private static final MoverServer _mover = StarterServer.getInstance(MoverServer.class);

    /** The Constant _dataSpaces. */
    private static final List<UserDataSpace> _dataSpaces = Collections.synchronizedList(new ArrayList<>());

    /** The Constant _fileElementCache. */
    private static final FileElementCache _fileElementCache = new FileElementCache();

    /** The Constant _fileListElementCache. */
    private static final FileListElementCache _fileListElementCache = new FileListElementCache();

    /** The Constant _cacheTimeout. */
    private static final long _cacheTimeout = Cnf.at("MoverProvider", "cacheTimeout", 15 * Timer.ONE_MINUTE);

    private static final String UPLOAD_PATH_KEY = MoverProvider.class.getName() + ".uploadPath";

    /** TTL for HTTPS portal session tokens (default: 1 hour). */
    public static final long _portalSessionTtlMs = Cnf.at("MoverProvider", "portalSessionTtlMs", 60 * Timer.ONE_MINUTE);

    /** Portal HTTPS session cache: token -> (user, expiry). */
    private static final ConcurrentHashMap<String, PortalSessionEntry> _portalSessions = new ConcurrentHashMap<>();

    /** Prefix used in the password field to signal a cached session token. */
    public static final String PORTAL_SESSION_PREFIX = "portal_session:";

    /** The Class PortalSessionEntry. */
    private static final class PortalSessionEntry {
        final String user;
        /** PSB_ID of the authenticated subscriber; -1 for non-self-service users. */
        final long subscriberId;
        /** Email address of the subscriber; empty string for non-self-service users. */
        final String subscriberEmail;
        volatile long expiry;

        PortalSessionEntry(final String user, final long subscriberId, final String subscriberEmail) {
            this.user = user;
            this.subscriberId = subscriberId;
            this.subscriberEmail = subscriberEmail != null ? subscriberEmail : "";
            this.expiry = System.currentTimeMillis() + _portalSessionTtlMs;
        }
    }

    /**
     * Look up the cached user name for a portal session token. Returns {@code null} if the token is unknown or has
     * expired. If the token is not found locally, asks the Master to locate it on another data mover (load-balancer
     * failover scenario). If found remotely the entry is imported into the local cache so subsequent requests are
     * served locally without another round-trip.
     *
     * @param token
     *            the session token
     *
     * @return the user name, or {@code null}
     */
    public static String getUserForPortalSession(final String token) {
        final var entry = _portalSessions.get(token);
        if (entry == null || entry.expiry < System.currentTimeMillis()) {
            _portalSessions.remove(token);
            // Not found locally — ask the Master to check all other movers (failover case).
            try {
                final var serialised = _mover.getMasterProxy().resolvePortalSessionAcrossMovers(token,
                        _mover.getRoot());
                if (serialised != null) {
                    final var imported = _importPortalSession(token, serialised);
                    if (imported != null) {
                        _log.debug("Portal session token migrated from remote mover to {}", _mover.getRoot());
                        return imported.user;
                    }
                }
            } catch (final Exception e) {
                _log.debug("Cross-mover portal session lookup failed", e);
            }
            return null;
        }
        return entry.user;
    }

    /**
     * Register a portal session token for a user whose credentials have already been validated (e.g. SSH password auth
     * that runs before the SFTP FileSystemProvider is initialised). Returns the token so the caller can pass it as the
     * password in a subsequent {@link #getUserSession} call, avoiding a second TOTP round-trip.
     *
     * @param user
     *            the user name
     * @param profile
     *            the already-validated incoming profile (ignored — kept for API compatibility)
     *
     * @return the new session token
     */
    public static String registerPortalSession(final String user, final IncomingProfile profile) {
        final var token = UUID.randomUUID().toString();
        _portalSessions.put(token, new PortalSessionEntry(user, -1L, ""));
        return token;
    }

    /**
     * Invalidate a portal session token, removing it from the cache immediately. A no-op if the token is unknown.
     *
     * @param token
     *            the session token to invalidate
     */
    public static void invalidatePortalSession(final String token) {
        _portalSessions.remove(token);
    }

    /**
     * Invalidate all portal session tokens for a given user. Called when the user's configuration changes (e.g. Portal
     * Service mode update) so that existing browser cookies stop working immediately.
     *
     * @param user
     *            the user name whose sessions should be invalidated
     *
     * @return the number of sessions removed
     */
    public static int invalidatePortalSessionsForUser(final String user) {
        final var removed = new java.util.concurrent.atomic.AtomicInteger(0);
        _portalSessions.entrySet().removeIf(e -> {
            if (user.equals(e.getValue().user)) {
                removed.incrementAndGet();
                return true;
            }
            return false;
        });
        return removed.get();
    }

    /**
     * Serialise a local portal session entry for cross-mover migration. Returns a tab-separated string
     * {@code "user\tsubscriberId\tsubscriberEmail\texpiryEpochMs"}, or {@code null} if the token is not found or has
     * already expired.
     *
     * @param token
     *            the portal session token
     *
     * @return the serialised entry, or {@code null}
     */
    public static String exportPortalSession(final String token) {
        final var entry = _portalSessions.get(token);
        if (entry == null || entry.expiry < System.currentTimeMillis()) {
            _portalSessions.remove(token);
            return null;
        }
        return entry.user + "\t" + entry.subscriberId + "\t" + entry.subscriberEmail + "\t" + entry.expiry;
    }

    /**
     * Deserialise a session entry produced by {@link #exportPortalSession} and add it to the local cache under the
     * given token. Returns the imported entry, or {@code null} if the serialised string is malformed or the session has
     * already expired.
     *
     * @param token
     *            the portal session token
     * @param serialised
     *            the tab-separated entry string from {@link #exportPortalSession}
     *
     * @return the imported {@link PortalSessionEntry}, or {@code null}
     */
    private static PortalSessionEntry _importPortalSession(final String token, final String serialised) {
        try {
            final var parts = serialised.split("\t", 4);
            if (parts.length < 4) {
                return null;
            }
            final var user = parts[0];
            final var subscriberId = Long.parseLong(parts[1]);
            final var subscriberEmail = parts[2];
            final var remoteExpiry = Long.parseLong(parts[3]);
            if (remoteExpiry < System.currentTimeMillis()) {
                return null; // already expired
            }
            // Cap the local TTL at the remaining time on the remote entry so we don't extend it indefinitely
            final var remainingMs = remoteExpiry - System.currentTimeMillis();
            final var entry = new PortalSessionEntry(user, subscriberId, subscriberEmail);
            entry.expiry = System.currentTimeMillis() + Math.min(remainingMs, _portalSessionTtlMs);
            _portalSessions.put(token, entry);
            return entry;
        } catch (final Exception e) {
            _log.debug("Failed to import portal session entry", e);
            return null;
        }
    }

    /**
     * Adds the.
     *
     * @param dataSpace
     *            the data space
     */
    private static void _add(final UserDataSpace dataSpace) {
        _log.debug("Adding " + dataSpace.getId() + "=" + dataSpace.toString());
        _dataSpaces.add(dataSpace);
    }

    /**
     * Removes the.
     *
     * @param dataSpace
     *            the data space
     */
    private static void _remove(final UserDataSpace dataSpace) {
        final var removed = _dataSpaces.remove(dataSpace);
        _log.debug("Removing " + dataSpace.getId() + "=" + dataSpace.toString() + " (success=" + removed + ")");
    }

    /**
     * Close all incoming connections.
     */
    public static void closeAllIncomingConnections() {
        synchronized (_dataSpaces) {
            for (final UserDataSpace dataSpace : _dataSpaces) {
                final var currentId = dataSpace.getId();
                final var closeable = dataSpace._closeable;
                _log.debug("Closing " + currentId + "=" + dataSpace.toString() + " (closing " + closeable + ")");
                try {
                    _forceCloseOfDataSpace(dataSpace, closeable);
                } catch (final Throwable t) {
                    _log.warn("Could not close session " + currentId, t);
                }
            }
        }
    }

    /**
     * Close incoming connection.
     *
     * @param id
     *            the id
     *
     * @return true, if successful
     */
    public static boolean closeIncomingConnection(final String id) {
        if (id != null && id.length() > 0) {
            synchronized (_dataSpaces) {
                for (final UserDataSpace dataSpace : _dataSpaces) {
                    if (id.equals(dataSpace.getId())) {
                        final var closeable = dataSpace._closeable;
                        _log.debug("Closing " + id + "=" + dataSpace.toString() + " (closing " + closeable + ")");
                        try {
                            _forceCloseOfDataSpace(dataSpace, closeable);
                            return true;
                        } catch (final Throwable t) {
                            _log.warn("Could not close session " + id, t);
                        }
                        // No need to continue as we found it already!
                        return false;
                    }
                }
            }
        }
        _log.warn("Could not find session " + id);
        return false;
    }

    /**
     * Force close of the data space.
     *
     * @param dataSpace
     *            the data space
     * @param closeable
     *            the closeable
     */
    public static void _forceCloseOfDataSpace(final UserDataSpace dataSpace, final Closeable closeable) {
        if (closeable != null) {
            // The closing of the Closeable Object should cause the closing of the
            // UserDataSpace and the removing from the list.
            try {
                closeable.close();
                _log.debug("Incoming session closed for " + dataSpace.getUser());
            } catch (final Throwable t) {
                // Close failed so let's force the closure of the dataspace.
                _log.warn("Close failed, removing session", t);
                _remove(dataSpace);
            }
        } else {
            // Nothing to be closed so we should remove it from the list immediately! This
            // should not happen.
            _log.warn("Nothing to close, removing session");
            _remove(dataSpace);
        }
    }

    /**
     * Gets the incoming connection ids.
     *
     * @return the incoming connection ids
     */
    public static String[] getIncomingConnectionIds() {
        final List<String> result = new ArrayList<>();
        synchronized (_dataSpaces) {
            for (final UserDataSpace dataSpace : _dataSpaces) {
                result.add(dataSpace.getId() + "=" + dataSpace.toString());
            }
        }
        return result.toArray(new String[result.size()]);
    }

    /**
     * Gets the incoming connections.
     *
     * @return the incoming connections
     */
    public static List<IncomingConnection> getIncomingConnections() {
        final List<IncomingConnection> result = new ArrayList<>();
        synchronized (_dataSpaces) {
            for (final UserDataSpace dataSpace : _dataSpaces) {
                result.add(dataSpace.getIncomingConnection());
            }
        }
        return result;
    }

    /**
     * The Class FileElementCache.
     */
    private static final class FileElementCache extends SessionCache<String, FileElement> {
        /**
         * Instantiates a new file element cache.
         */
        public FileElementCache() {
            setDebug(Cnf.at("MoverProvider", "debug", false));
        }

        /**
         * Disconnect.
         *
         * @param session
         *            the session
         */
        @Override
        public void disconnect(final FileElement session) {
        }

        /**
         * Checks if is connected.
         *
         * @param session
         *            the session
         *
         * @return true, if is connected
         */
        @Override
        public boolean isConnected(final FileElement session) {
            return true;
        }
    }

    /**
     * The Class FileListElementCache.
     */
    private static final class FileListElementCache extends SessionCache<String, FileListElement> {
        /**
         * Instantiates a new file list element cache.
         */
        public FileListElementCache() {
            setDebug(Cnf.at("MoverProvider", "debug", false));
        }

        /**
         * Disconnect.
         *
         * @param session
         *            the session
         */
        @Override
        public void disconnect(final FileListElement session) {
        }

        /**
         * Checks if is connected.
         *
         * @param session
         *            the session
         *
         * @return true, if is connected
         */
        @Override
        public boolean isConnected(final FileListElement session) {
            return true;
        }
    }

    /**
     * {@inheritDoc}
     *
     * Checks if is registred user.
     */
    @Override
    public boolean isRegistredUser(final String user) throws Exception {
        return false;
    }

    /**
     * {@inheritDoc}
     *
     * Gets the user session.
     */
    @Override
    public UserSession getUserSession(final String host, final String user, final String password, final String profile,
            final Closeable closeable) throws Exception {
        final var from = "Using " + profile + " on DataMover=" + _mover.getRoot() + " from " + user + "@" + host;
        final IncomingProfile incomingProfile;
        final String sessionToken;
        if (password != null && password.startsWith(PORTAL_SESSION_PREFIX)) {
            // Cookie-based re-auth: validate the cached session and skip TOTP
            final var token = password.substring(PORTAL_SESSION_PREFIX.length());
            final var entry = _portalSessions.get(token);
            if (entry == null || entry.expiry < System.currentTimeMillis()) {
                _portalSessions.remove(token);
                throw new EccmdException("Portal session expired");
            }
            // Slide the expiry window
            entry.expiry = System.currentTimeMillis() + _portalSessionTtlMs;
            // Always fetch a fresh profile so INU_DATA changes (portal.color, portal.maxConnections, etc.)
            // are reflected immediately without requiring re-authentication. If the user has been deleted
            // or deactivated, this throws and the token is evicted from the cache.
            try {
                incomingProfile = _mover.getMasterProxy().getIncomingProfileNoAuth(entry.user);
            } catch (final Exception e) {
                _portalSessions.remove(token);
                throw e;
            }
            // For self-service users, also verify the subscriber is still active via a lightweight
            // single-row lookup (PSB_ID primary key). This is O(1) and avoids a full password scan.
            if ("self-service".equals(incomingProfile.getIncomingUser().getPortalService())
                    && entry.subscriberId >= 0) {
                try {
                    if (!_mover.getMasterProxy().isSubscriberActive(entry.subscriberId)) {
                        _portalSessions.remove(token);
                        throw new EccmdException("Subscriber account is no longer active");
                    }
                } catch (final EccmdException e) {
                    throw e;
                } catch (final Exception e) {
                    _portalSessions.remove(token);
                    throw e;
                }
            }
            sessionToken = token;
        } else {
            // Normal auth (password or TOTP) — validate against the master
            incomingProfile = _mover.getMasterProxy().getIncomingProfile(user, password, from);
            // Resolve the subscriber ID and email for self-service users
            long subscriberId = -1L;
            String subscriberEmail = "";
            if ("self-service".equals(incomingProfile.getIncomingUser().getPortalService()) && password != null) {
                try {
                    subscriberId = _mover.getMasterProxy().findSubscriberIdByPassword(user, password);
                } catch (final Exception ignored) {
                    // subscriber ID unavailable — re-auth will skip the active check
                }
                if (subscriberId >= 0) {
                    try {
                        subscriberEmail = _mover.getMasterProxy().getPortalSubscriberEmail(subscriberId);
                    } catch (final Exception ignored) {
                        // email unavailable — display will fall back gracefully
                    }
                }
            }
            // Issue a fresh session token with the subscriber ID for subsequent active checks.
            // Skip portal-session creation for open-access users: they never receive a cookie, so
            // storing a token they cannot present is pure overhead that causes _portalSessions to
            // grow without bound (one entry per request, 60-minute TTL). At high request rates
            // (millions per hour) this would exhaust memory. Open-access clients that need lower
            // master-auth overhead should use a bearer token or API key instead.
            sessionToken = UUID.randomUUID().toString();
            if (!"open-access".equals(incomingProfile.getIncomingUser().getPortalService())) {
                _portalSessions.put(sessionToken, new PortalSessionEntry(user, subscriberId, subscriberEmail));
                // Prune expired sessions opportunistically (avoid unbounded growth)
                try {
                    _portalSessions.entrySet().removeIf(e -> e.getValue().expiry < System.currentTimeMillis());
                } catch (final ConcurrentModificationException ignored) {
                    // Safe to ignore — pruning is best-effort
                }
            }
        }
        final var reserved = password == null || !password.startsWith(PORTAL_SESSION_PREFIX);
        try {
            return new UserDataSpace(incomingProfile, sessionToken, from, profile, host, closeable, reserved);
        } catch (final Throwable t) {
            // The Master reserved a connection slot for this login: give it back, as no session owns it.
            if (reserved) {
                try {
                    _mover.getMasterProxy().releaseConnectionSlot(user);
                } catch (final Throwable ignored) {
                    _log.warn("releaseConnectionSlot for {}", user, ignored);
                }
            }
            throw t;
        }
    }

    public UserSession getSignedS3Session(final String host, final String user, final Closeable closeable)
            throws Exception {
        final var from = "Using s3 on DataMover=" + _mover.getRoot() + " from " + user + "@" + host;
        final var profile = _mover.getMasterInterface().getSignedS3Profile(user, from);
        return new UserDataSpace(profile, UUID.randomUUID().toString(), from, "s3", host, closeable, true);
    }

    /**
     * {@inheritDoc}
     *
     * Gets the user session.
     */
    @Override
    public UserSession getUserSession(final String host, final String user, final ECauthToken token,
            final String profile, final Closeable closeable) throws Exception {
        throw new Exception("Not implemented");
    }

    /**
     * {@inheritDoc}
     *
     * Gets the user session.
     */
    @Override
    public UserSession getUserSession(final String host, final String ticket, final String profile,
            final Closeable closeable) throws Exception {
        throw new Exception("Not implemented");
    }

    /**
     * {@inheritDoc}
     *
     * Support tickets.
     */
    @Override
    public boolean supportTickets() {
        return false;
    }

    /**
     * {@inheritDoc}
     *
     * Checks if is password.
     */
    @Override
    public boolean isPassword(final String user, final String password) {
        return true;
    }

    /**
     * {@inheritDoc}
     *
     * Gets the root.
     */
    @Override
    public String getRoot() throws RemoteException {
        return _mover.getRoot();
    }

    /**
     * The Class FtpURL.
     */
    private static final class FtpURL {
        /** The Constant TYPE_UNKNOWN. */
        static final int TYPE_UNKNOWN = -1;

        /** The Constant TYPE_BY_DATA. */
        static final int TYPE_BY_DATA = 4;

        /** The _domain. */
        private final String _domain;

        /** The _tokenizer. */
        private final StringTokenizer _tokenizer;

        /**
         * Instantiates a new ftp url.
         *
         * @param defaultDestination
         *            the default destination
         * @param url
         *            the url
         */
        FtpURL(final String defaultDestination, final String url) {
            final var user = url.indexOf("]");
            final var domain = url.indexOf(":");
            _domain = url.substring(user + 1, domain);
            _tokenizer = new StringTokenizer(
                    (defaultDestination != null ? defaultDestination : "") + url.substring(domain + 1), "/");
        }

        /**
         * Gets the domain.
         *
         * @return the domain
         */
        String getDomain() {
            return _domain;
        }

        /**
         * Count tokens.
         *
         * @return the int
         */
        int countTokens() {
            return _tokenizer.countTokens();
        }

        /**
         * Next element.
         *
         * @return the string
         */
        String nextElement() {
            return _tokenizer.nextToken();
        }

        /**
         * Next elements.
         *
         * @return the string
         */
        String nextElements() {
            final var result = new StringBuilder();
            while (_tokenizer.hasMoreElements()) {
                result.append(result.isEmpty() ? "" : "/").append(nextElement());
            }
            return result.toString();
        }

        /**
         * Gets the type.
         *
         * @return the type
         */
        int getType() {
            if ("data".equalsIgnoreCase(_domain)) {
                return TYPE_BY_DATA;
            }
            return TYPE_UNKNOWN;
        }
    }

    /**
     * Lists the destinations of a user profile for the log: the name, the name shown to the user if it differs, and
     * whether it is inactive. Limited to the first 50.
     *
     * @param destinations
     *            the destinations of the profile
     * @param rootDir
     *            gives the name shown to the user for a destination
     *
     * @return the description
     */
    static String describeDestinations(final List<Destination> destinations,
            final java.util.function.Function<Destination, String> rootDir) {
        final var result = new StringBuilder();
        var count = 0;
        for (final var destination : destinations) {
            if (count++ >= 50) {
                result.append(", ...");
                break;
            }
            if (result.length() > 0) {
                result.append(", ");
            }
            result.append(destination.getName());
            final var shown = rootDir.apply(destination);
            if (!destination.getName().equals(shown)) {
                result.append(" shown as ").append(shown);
            }
            if (!destination.getActive()) {
                result.append(" (inactive)");
            }
        }
        return result.toString();
    }

    /**
     * The Class UserDataSpace.
     */
    public final class UserDataSpace extends UserSession implements DirectHttpUploadSession {
        /** The _from. */
        private final String _from;

        /** The _protocol. */
        private final String _protocol;

        /** The _host. */
        private final String _host;

        /** The _closeable. */
        private final Closeable _closeable;
        private final java.util.concurrent.atomic.AtomicBoolean ownsConnectionReservation;

        /** The _profile. */
        private final IncomingProfile _profile;

        /** The _default destination. */
        private final String _defaultDestination;

        /** The _welcome. */
        private final int _sort;

        /** The _welcome. */
        private final int _order;

        /** The _welcome. */
        private final long _start = System.currentTimeMillis();

        /** The bytes received from the client. */
        private final AtomicLong _bytesIn = new AtomicLong(0);

        /** The bytes sent to the client. */
        private final AtomicLong _bytesOut = new AtomicLong(0);

        /** Currently active download streams. */
        private final java.util.concurrent.atomic.AtomicInteger _activeStreamsOut = new java.util.concurrent.atomic.AtomicInteger(
                0);

        /** Currently active upload streams. */
        private final java.util.concurrent.atomic.AtomicInteger _activeStreamsIn = new java.util.concurrent.atomic.AtomicInteger(
                0);

        /** Accumulated download stream count since session start. */
        private final AtomicLong _totalStreamsOut = new AtomicLong(0);

        /** Accumulated upload stream count since session start. */
        private final AtomicLong _totalStreamsIn = new AtomicLong(0);

        /** The _welcome. */
        private final String _id;

        /** The setup. */
        private final ECtransSetup _setup;

        /** The client agent string (User-Agent for HTTP/WebDAV/S3, SSH client version, FTP CLNT name). */
        private volatile String _clientAgent;

        /**
         * Instantiates a new user data space.
         *
         * @param profile
         *            the profile
         * @param sessionToken
         *            the portal session token (used by the HTTP layer to set a session cookie)
         * @param from
         *            the from
         * @param protocol
         *            the protocol
         * @param host
         *            the host
         * @param closeable
         *            the closeable
         *
         * @throws Exception
         *             the exception
         */
        UserDataSpace(final IncomingProfile profile, final String sessionToken, final String from,
                final String protocol, final String host, final Closeable closeable, final boolean reserved)
                throws Exception {
            super(profile.getIncomingUser().getId(), sessionToken);
            ownsConnectionReservation = new java.util.concurrent.atomic.AtomicBoolean(reserved);
            _id = _mover.getRoot() + "_" + this.hashCode();
            _profile = profile;
            _from = from;
            _protocol = protocol;
            _host = host;
            _closeable = closeable;
            _setup = USER_PORTAL.getECtransSetup(_profile.getIncomingUser().getData());
            final var excluded = Arrays.asList(_setup.getList(ECtransOptions.USER_PORTAL_EXCLUDE_PROTOCOLS.getName()));
            if (excluded.contains(protocol) || "ftps".equals(protocol) && excluded.contains("ftp")) {
                throw new EccmdException("Protocol " + protocol + " not allowed for " + getUser());
            }
            _defaultDestination = _setup.getString(ECtransOptions.USER_PORTAL_DESTINATION);
            final var sort = _setup.getString(ECtransOptions.USER_PORTAL_SORT);
            _sort = "size".equals(sort) ? 1 : "target".equals(sort) ? 2 : "time".equals(sort) ? 3 : -1;
            final var order = _setup.getString(ECtransOptions.USER_PORTAL_ORDER);
            _order = "asc".equals(order) ? 1 : "desc".equals(order) ? 2 : -1;
            _add(this);
        }

        /**
         * Close.
         *
         * @param remove
         *            the remove
         */
        @Override
        public void close(final boolean remove) {
            _log.debug("Closing DataSpace");
            _remove(this);
            if (ownsConnectionReservation.compareAndSet(true, false)) {
                try {
                    _mover.getMasterProxy().releaseConnectionSlot(getUser());
                } catch (final Throwable t) {
                    _log.warn("releaseConnectionSlot for {}", getUser(), t);
                }
            }
        }

        /**
         * Records the client agent string for this session.
         *
         * @param clientAgent
         *            the client agent string
         */
        @Override
        public void setClientAgent(final String clientAgent) {
            _clientAgent = clientAgent;
        }

        /**
         * Adds bytes sent to the client.
         *
         * @param n
         *            the number of bytes
         */
        @Override
        public void addBytesOut(final long n) {
            _bytesOut.addAndGet(n);
        }

        /**
         * Adds bytes received from the client.
         *
         * @param n
         *            the number of bytes
         */
        @Override
        public void addBytesIn(final long n) {
            _bytesIn.addAndGet(n);
        }

        @Override
        public void startStreamOut() {
            _activeStreamsOut.incrementAndGet();
            _totalStreamsOut.incrementAndGet();
        }

        @Override
        public void endStreamOut() {
            _activeStreamsOut.decrementAndGet();
        }

        @Override
        public void startStreamIn() {
            _activeStreamsIn.incrementAndGet();
            _totalStreamsIn.incrementAndGet();
        }

        @Override
        public void endStreamIn() {
            _activeStreamsIn.decrementAndGet();
        }

        /**
         * Gets the id.
         *
         * @return the id
         */
        public String getId() {
            return _id;
        }

        /**
         * Gets the string.
         *
         * @return the string
         */
        @Override
        public String toString() {
            return _protocol + ":" + getUser() + "@" + _host;
        }

        /**
         * Gets the incoming connection.
         *
         * @return the incoming connection
         */
        public IncomingConnection getIncomingConnection() {
            final var connection = new IncomingConnection();
            connection.setId(_id);
            connection.setLogin(getUser());
            connection.setDataMoverName(_mover.getRoot());
            connection.setProtocol(_protocol);
            connection.setRemoteIpAddress(_host);
            connection.setStartTime(_start);
            connection.setOpenTime(System.currentTimeMillis() - _start);
            connection.setBytesIn(_bytesIn.get());
            connection.setBytesOut(_bytesOut.get());
            connection.setActiveStreamsOut(_activeStreamsOut.get());
            connection.setActiveStreamsIn(_activeStreamsIn.get());
            connection.setTotalStreamsOut(_totalStreamsOut.get());
            connection.setTotalStreamsIn(_totalStreamsIn.get());
            if (_clientAgent != null && !_clientAgent.isBlank()) {
                connection.setClientAgent(_clientAgent);
            }
            final var entry = _portalSessions.get(getToken());
            if (entry != null && !entry.subscriberEmail.isEmpty()) {
                connection.setSubscriberEmail(entry.subscriberEmail);
            }
            return connection;
        }

        /**
         * Gets the default group.
         *
         * @return the default group
         */
        @Override
        public String getDefaultGroup() {
            return "ecpds";
        }

        /**
         * Gets the default domain.
         *
         * @return the default domain
         */
        @Override
        public String getDefaultDomain() {
            return _setup.getString(ECtransOptions.USER_PORTAL_DOMAIN);
        }

        /**
         * Gets the welcome.
         *
         * @return the welcome
         */
        @Override
        public String getWelcome() {
            return _setup.getString(ECtransOptions.USER_PORTAL_WELCOME);
        }

        /**
         * Gets the ectrans setup.
         *
         * @return the ectrans setup
         */
        @Override
        public ECtransSetup getECtransSetup() {
            return _setup;
        }

        @Override
        public IncomingProfile getIncomingProfile() {
            return _profile;
        }

        /**
         * {@inheritDoc}
         *
         * Returns the portal service mode for this data-portal session, using the INU_PORTAL_SERVICE DB column. Falls
         * back to the legacy portal.anonymous ECtrans option for backward compatibility with existing users that do not
         * yet have the column set.
         */
        @Override
        public String getPortalService() {
            return _profile.getIncomingUser().getPortalService();
        }

        /**
         * {@inheritDoc}
         *
         * Delegates to the underlying IncomingProfile permission list.
         */
        @Override
        public boolean hasPermission(final String permission) {
            return _profile.hasPermission(permission);
        }

        /**
         * Gets the destinations.
         *
         * @param options
         *            the options
         *
         * @return the vector
         */
        private List<FileListElement> _getDestinations(final String options) {
            final List<FileListElement> vector = new ArrayList<>();
            for (final Destination destination : _profile.getDestinations()) {
                if (destination.getActive()) {
                    final var destinationName = _getDestinationRootDir(destination);
                    final var update = destination.getUpdate();
                    final var element = new FileListElement();
                    element.setComment(destination.getComment());
                    element.setName(destinationName);
                    element.setPath(destinationName);
                    element.setTime(update != null ? update.getTime() : _mover.getStartDate().getTime());
                    if (options != null && options.indexOf("n") != -1) {
                        element.setUser("101");
                        element.setGroup("1001");
                    } else {
                        element.setUser(getUser());
                        element.setGroup(destination.getCountryIso());
                    }
                    element.setRight("drwxr-x---");
                    element.setSize("2048");
                    vector.add(element);
                }
            }
            // sort: 1=DAT_SIZE, 2=DAT_TARGET, 3=DAT_SCHEDULED_TIME
            // order: descending=2, ascending=1
            vector.sort((d1, d2) -> {
                return switch (_sort) {
                case 3:
                    yield _order == 1 ? Long.compare(d1.getTime(), d2.getTime())
                            : Long.compare(d2.getTime(), d1.getTime());
                default: // No size available for a destination!
                    yield _order == 1 ? d1.getName().compareTo(d2.getName()) : d2.getName().compareTo(d1.getName());
                };
            });
            return vector;
        }

        /**
         * Gets the file element.
         *
         * @param path
         *            the path
         * @param fileOnly
         *            the file only
         *
         * @return the file element
         *
         * @throws EccmdException
         *             the eccmd exception
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        private FileElement _getFileElement(final String path, final boolean fileOnly)
                throws EccmdException, IOException {
            var fileElement = _fileElementCache.retrieve(path);
            if (fileElement != null) {
                return fileElement;
            }
            final var url = new FtpURL(_defaultDestination, path);
            final var element = _getFileListElement(url, path);
            if (fileOnly && element.isDirectory()) {
                throw new EccmdException("Invalid request for a directory");
            }
            if (element.getName() == null) {
                _log.debug("FileNotFoundException: " + path);
                throw new FileNotFoundException(path);
            }
            switch (url.getType()) {
            case FtpURL.TYPE_BY_DATA:
                final var tokenizer = new StringTokenizer(element.getName(), "/");
                if (tokenizer.countTokens() < 1) {
                    throw new EccmdException("Invalid source/target name");
                }
                final var rootdir = tokenizer.nextToken();
                final var dir = new StringBuilder();
                while (tokenizer.hasMoreElements()) {
                    dir.append(dir.isEmpty() ? "" : "/").append(tokenizer.nextToken());
                }
                fileElement = _getDataElement(rootdir, dir.toString(), "");
                ((DataFileElement) fileElement)._element = element;
                _fileElementCache.put(path, fileElement, _cacheTimeout);
                return fileElement;
            default:
                throw new EccmdException("Not a registred domain: " + url.getDomain());
            }
        }

        /**
         * Gets the data element.
         *
         * @param rootdir
         *            the rootdir
         * @param path
         *            the path
         * @param options
         *            the options
         *
         * @return the data file element
         *
         * @throws EccmdException
         *             the eccmd exception
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        private DataFileElement _getDataElement(final String rootdir, final String path, final String options)
                throws EccmdException, IOException {
            return new DataFileElement(_checkDestination(rootdir), path.startsWith("/") ? path.substring(1) : path);
        }

        /**
         * Gets the destination root dir. Return the name to display as a rootdir for this Destination. The default
         * rootdir is the name of the Destination.
         *
         * @param destination
         *            the destination
         *
         * @return the string
         */
        private String _getDestinationRootDir(final Destination destination) {
            return DESTINATION_INCOMING.getECtransSetup(destination.getData())
                    .get(ECtransOptions.DESTINATION_INCOMING_ROOT_DIR, destination.getName());
        }

        /**
         * _check destination.
         *
         * @param rootdir
         *            the rootdir
         *
         * @return the destination
         *
         * @throws EccmdException
         *             the eccmd exception
         */
        private Destination _checkDestination(final String rootdir) throws EccmdException {
            for (final Destination destination : _profile.getDestinations()) {
                if (destination.getActive() && _getDestinationRootDir(destination).equals(rootdir)) {
                    return destination;
                }
            }
            if (_log.isDebugEnabled()) {
                _log.debug(
                        "Destination {} not found for {} ({}): the profile of this session has {} destination(s): {}",
                        rootdir, getUser(), _protocol, _profile.getDestinations().size(),
                        describeDestinations(_profile.getDestinations(), this::_getDestinationRootDir));
            }
            throw new EccmdException("Destination not found for " + rootdir);
        }

        /**
         * Gets the file list element.
         *
         * @param url
         *            the url
         * @param path
         *            the path
         *
         * @return the file list element
         *
         * @throws EccmdException
         *             the eccmd exception
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        private FileListElement _getFileListElement(final FtpURL url, final String path)
                throws EccmdException, IOException {
            return _getFileListElement(url, path, true);
        }

        private FileListElement _getFileListElement(final FtpURL url, final String path, final boolean cache)
                throws EccmdException, IOException {
            var fileListElement = cache ? _fileListElementCache.retrieve(path) : null;
            if (fileListElement != null) {
                return fileListElement;
            }
            fileListElement = new FileListElement();
            fileListElement.setRight("drwxr-x---");
            String rootdir = null;
            switch (url.getType()) {
            case FtpURL.TYPE_BY_DATA:
                switch (url.countTokens()) {
                case 0:
                    break;
                case 1:
                    _checkDestination(rootdir = url.nextElement());
                    break;
                default:
                    _checkDestination(rootdir = url.nextElement());
                    final var dfe = _getDataElement(rootdir, url.nextElements(), "");
                    // set() returns null when the underlying get() finds no data file for this
                    // path. In that case the element does not actually exist.
                    if (dfe.set(fileListElement) == null) {
                        throw new FileNotFoundException(path);
                    }
                }
                break;
            default:
                throw new EccmdException("Not a registred domain: " + url.getDomain());
            }
            if (cache) {
                _fileListElementCache.put(path, fileListElement, _cacheTimeout);
            }
            return fileListElement;
        }

        @Override
        public DownloadFile prepareDownload(final String source) throws EccmdException, IOException {
            final var element = _getFileListElement(new FtpURL(_defaultDestination, source), source, false);
            if (element.isDirectory()) {
                return new DownloadFile(element, null);
            }
            _profile.checkPermission("get", source);
            final var url = new FtpURL(_defaultDestination, source);
            final var file = _getDataElement(url.nextElement(), url.nextElements(), "");
            final var destination = file._destination.getName();
            return new DownloadFile(element, (ranges, storedOnly) -> {
                try {
                    final var proxies = _mover.getDataFileAccessInterface().getDownloadProxies(destination,
                            element.getComment(), element.getETag(), ranges, storedOnly);
                    try {
                        for (final var proxy : proxies) {
                            proxy.addObject(FileElement.class.getName(), file);
                            proxy.addObject(IncomingProfile.class.getName(), _profile);
                        }
                    } catch (final RuntimeException e) {
                        try {
                            cancelDownloads(proxies);
                        } catch (final Exception cleanup) {
                            e.addSuppressed(cleanup);
                        }
                        throw e;
                    }
                    return proxies;
                } catch (final MasterException e) {
                    throw new EccmdException(e.getMessage());
                }
            });
        }

        @Override
        public void checkGribSnapshotPermission(final String source,
                final ecmwf.common.database.GribSnapshotStore.Generation generation)
                throws EccmdException, IOException {
            final var url = new FtpURL(_defaultDestination, source);
            if (generation == null || url.getType() != FtpURL.TYPE_BY_DATA || url.countTokens() < 2) {
                throw new EccmdException("Permission denied for GRIB snapshot");
            }
            final var destination = _checkDestination(url.nextElement());
            final var requestedPath = url.nextElements();
            if (!destination.getName().equals(generation.owner().destination())
                    || !Format.normalizePath(requestedPath).equals(Format.normalizePath(generation.path()))) {
                throw new EccmdException("Permission denied for GRIB snapshot");
            }
            _profile.checkPermission("get", source);
        }

        @Override
        public void cancelDownloads(final List<ProxySocket> proxies) throws EccmdException, IOException {
            try {
                proxies.forEach(proxy -> proxy.addObject(FileElement.class.getName(), null));
                _mover.getDataFileAccessInterface().cancelDownloadProxies(List.copyOf(proxies));
            } catch (final MasterException e) {
                throw new EccmdException(e.getMessage());
            }
        }

        @Override
        public void recordDownloadEvent(final ProxySocket proxy, final ProxyEvent event, final boolean success)
                throws EccmdException, IOException {
            proxy.addObject(FileElement.class.getName(), null);
            proxy.addObject(ProxyEvent.class.getName(), event);
            try {
                _mover.getDataFileAccessInterface().recordDownloadEvent(proxy, success);
            } catch (final MasterException e) {
                throw new EccmdException(e.getMessage());
            }
        }

        /**
         * Gets the file list.
         *
         * @param path
         *            the path
         * @param options
         *            the options
         *
         * @return the file list
         *
         * @throws EccmdException
         *             the eccmd exception
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        @Override
        protected FileListElement[] gribIndexCandidates(final String path) throws EccmdException, IOException {
            final var url = new FtpURL(_defaultDestination, path);
            if (url.getType() != FtpURL.TYPE_BY_DATA || url.countTokens() == 0) {
                return new FileListElement[0];
            }
            final var rootdir = url.nextElement();
            return _getDataElement(rootdir, url.nextElements(), "").listCurrent();
        }

        @Override
        public FileListElement[] getFileList(final String path, final String options)
                throws EccmdException, IOException {
            final List<FileListElement> list = new ArrayList<>();
            _log.debug("getFileList(" + path + ")");
            _profile.checkPermission("dir", path);
            final var url = new FtpURL(_defaultDestination, path);
            switch (url.getType()) {
            case FtpURL.TYPE_BY_DATA:
                switch (url.countTokens()) {
                case 0:
                    list.addAll(_getDestinations(options));
                    break;
                default:
                    final var rootdir = url.nextElement();
                    final var elements = _getDataElement(rootdir, url.nextElements(), options).listCurrent();
                    final var tokenizer = new StringTokenizer(path, "/");
                    if (tokenizer.countTokens() >= 3) {
                        // Add the entry to the cache!
                        final var domain = tokenizer.nextToken();
                        tokenizer.nextToken(); // Destination name
                        final var dir = tokenizer.nextToken("\0");
                        final var key = domain + "/" + rootdir + dir;
                        for (final FileListElement element : elements) {
                            if (!element.isDirectory()) {
                                final var copy = (FileListElement) element.clone();
                                final var name = key + "/" + copy.getName();
                                copy.setName(rootdir + "/" + dir + "/" + copy.getName());
                                _fileListElementCache.put(name, copy, _cacheTimeout);
                            }
                        }
                    }
                    return elements;
                }
                break;
            default:
                throw new EccmdException("Not a registred domain: " + url.getDomain());
            }
            return list.toArray(new FileListElement[list.size()]);
        }

        /**
         * Gets the file list.
         *
         * @param path
         *            the path
         *
         * @return the file list
         *
         * @throws EccmdException
         *             the eccmd exception
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        @Override
        public FileListElement[] getFileList(final String path) throws EccmdException, IOException {
            return getFileList(path, "");
        }

        /**
         * Searches the files of a destination by the metadata of their data files. The destination must be one the user
         * is allowed to list.
         *
         * @param path
         *            the path of the destination
         * @param rules
         *            the rules on the metadata
         * @param fromTime
         *            the start of the period, in milliseconds
         * @param toTime
         *            the end of the period, in milliseconds
         * @param limit
         *            the maximum number of files
         *
         * @return the files found, with their path relative to the root of the destination
         *
         * @throws EccmdException
         *             if the destination or the rules are not valid
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        @Override
        public FileListElement[] search(final String path, final String rules, final long fromTime, final long toTime,
                final int limit) throws EccmdException, IOException {
            _profile.checkPermission("dir", path);
            final var url = new FtpURL(_defaultDestination, path);
            if (url.getType() != FtpURL.TYPE_BY_DATA || url.countTokens() < 1) {
                throw new EccmdException("A destination is needed to search");
            }
            final var destination = _checkDestination(url.nextElement());
            try {
                return _mover.getDataFileAccessInterface().search(destination.getName(), rules, fromTime, toTime,
                        limit);
            } catch (final MasterException e) {
                throw new EccmdException(e.getMessage());
            }
        }

        /**
         * Gets the file list element.
         *
         * @param path
         *            the path
         *
         * @return the file list element
         *
         * @throws EccmdException
         *             the eccmd exception
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        @Override
        public FileListElement getFileListElement(final String path) throws EccmdException, IOException {
            return _getFileListElement(new FtpURL(_defaultDestination, path), path);
        }

        @Override
        public void checkFileMetadataPermission(final String path, final FileListElement element)
                throws EccmdException {
            var resolved = path;
            final var slash = path.lastIndexOf('/');
            if (slash >= 0 && path.substring(slash + 1).startsWith("DataTransferId=")) {
                if (element.getTarget() == null) {
                    throw new EccmdException("Permission denied for file metadata");
                }
                try {
                    resolved = path.substring(0, slash + 1) + Format.normalizePath(element.getTarget()).substring(1);
                } catch (final FileNotFoundException e) {
                    throw new EccmdException("Permission denied for file metadata");
                }
            }
            final var parentSlash = resolved.lastIndexOf('/');
            if (parentSlash < 0 && resolved.endsWith(":") && element.isDirectory()) {
                _profile.checkFileMetadataPermission(resolved, resolved);
                return;
            }
            if (parentSlash < 0) {
                throw new EccmdException("Permission denied for file metadata");
            }
            var parent = resolved.substring(0, parentSlash);
            if (parent.endsWith(":")) {
                parent += "/";
            }
            _profile.checkFileMetadataPermission(resolved, parent);
        }

        /**
         * Gets the file last modified.
         *
         * @param source
         *            the source
         *
         * @return the file last modified
         *
         * @throws EccmdException
         *             the eccmd exception
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        @Override
        public long getFileLastModified(final String source) throws EccmdException, IOException {
            _log.debug("getFileLastModified(" + source + ")");
            _profile.checkPermission("mtime", source);
            return _getFileElement(source, true).getFileLastModified();
        }

        /**
         * Gets the file size.
         *
         * @param source
         *            the source
         *
         * @return the file size
         *
         * @throws EccmdException
         *             the eccmd exception
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        @Override
        public long getFileSize(final String source) throws EccmdException, IOException {
            _log.debug("getFileSize(" + source + ")");
            _profile.checkPermission("size", source);
            final var element = _getFileListElement(new FtpURL(_defaultDestination, source), source);
            if (element.isDirectory()) {
                return 4096;
            }
            return _getFileElement(source, true).size();
        }

        /**
         * Gets the proxy socket input.
         *
         * @param source
         *            the source
         * @param offset
         *            the offset
         *
         * @return the proxy socket input
         *
         * @throws EccmdException
         *             the eccmd exception
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        @Override
        public ProxySocket getProxySocketInput(final String source, final long offset)
                throws EccmdException, IOException {
            _log.debug("getProxySocketInput(" + source + "," + offset + ")");
            _profile.checkPermission("get", source);
            final var result = _getFileElement(source, true).getProxySocketInput(offset);
            result.setSocketConfig(new SocketConfig("ECproxyPlugin"));
            return result;
        }

        /**
         * Gets the proxy socket input.
         *
         * @param source
         *            the source
         * @param offset
         *            the offset
         * @param length
         *            the length
         *
         * @return the proxy socket input
         *
         * @throws EccmdException
         *             the eccmd exception
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        @Override
        public ProxySocket getProxySocketInput(final String source, final long offset, final long length)
                throws EccmdException, IOException {
            _log.debug("getProxySocketInput(" + source + "," + offset + ")");
            _profile.checkPermission("get", source);
            final var result = _getFileElement(source, true).getProxySocketInput(offset, length);
            result.setSocketConfig(new SocketConfig("ECproxyPlugin"));
            return result;
        }

        @Override
        public ProxySocket getStoredProxySocketInput(final String source, final long offset, final long length)
                throws EccmdException, IOException {
            _profile.checkPermission("get", source);
            final var result = _getFileElement(source, true).getStoredProxySocketInput(offset, length);
            result.setSocketConfig(new SocketConfig("ECproxyPlugin"));
            return result;
        }

        /**
         * Gets the proxy socket output.
         *
         * @param target
         *            the target
         * @param offset
         *            the offset
         * @param umask
         *            the umask
         *
         * @return the proxy socket output
         *
         * @throws EccmdException
         *             the eccmd exception
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        @Override
        public ProxySocket getProxySocketOutput(final String target, final long offset, final int umask)
                throws EccmdException, IOException {
            _log.debug("getProxySocketOutput(" + target + "," + offset + "," + umask + ")");
            final var fileElement = prepareUploadTarget(target);
            final var result = fileElement.getProxySocketOutput(offset, umask);
            result.addObject(UPLOAD_PATH_KEY, target);
            result.setSocketConfig(new SocketConfig("ECproxyPlugin"));
            return result;
        }

        @Override
        public ProxySocket getPreparedProxySocketOutput(final String target, final long offset, final int umask)
                throws EccmdException, IOException {
            final var route = prepareDirectUploadRoute(target, offset, -1, false);
            if (route == null) {
                return getProxySocketOutput(target, offset, umask);
            }
            final var proxy = new ProxySocket(_mover.getRoot(), 0);
            proxy.setSocketConfig(new SocketConfig("ECproxyPlugin"));
            proxy.setMaxBytesPerSec(route.maxBytesPerSec);
            proxy.addObject(FileElement.class.getName(), route.file);
            proxy.addObject(UPLOAD_PATH_KEY, target);
            final var bytes = new AtomicLong();
            final var startedAt = new AtomicLong();
            final var completionAttempted = new java.util.concurrent.atomic.AtomicBoolean();
            try {
                proxy.setDirectUploadTransport(new ProxySocket.DirectUploadTransport() {
                    @Override
                    public OutputStream open() throws IOException {
                        startedAt.compareAndSet(0, System.currentTimeMillis());
                        final var output = route.transport.open();
                        return new java.io.FilterOutputStream(output) {
                            @Override
                            public void write(final int value) throws IOException {
                                out.write(value);
                                bytes.incrementAndGet();
                            }

                            @Override
                            public void write(final byte[] buffer, final int from, final int length)
                                    throws IOException {
                                out.write(buffer, from, length);
                                bytes.addAndGet(length);
                            }

                            @Override
                            public void close() throws IOException {
                                // The transport owns completion; do not flush after its terminal record.
                                out.close();
                            }
                        };
                    }

                    @Override
                    public void finish() throws IOException {
                        if (!completionAttempted.compareAndSet(false, true)) {
                            throw new IOException("Direct upload completion already attempted");
                        }
                        route.transport.finish();
                        final var startTime = startedAt.get();
                        if (startTime <= 0) {
                            throw new IOException("Direct upload completed without an open stream");
                        }
                        recordDirectUploadCompletion(route, bytes.get(), startTime,
                                Math.max(1L, System.currentTimeMillis() - startTime));
                    }

                    @Override
                    public void close() throws IOException {
                        route.transport.close();
                    }
                });
            } catch (final IOException | RuntimeException failure) {
                try {
                    route.transport.close();
                } catch (final IOException cleanup) {
                    failure.addSuppressed(cleanup);
                }
                throw failure;
            }
            return proxy;
        }

        private FileElement prepareUploadTarget(final String target) throws EccmdException, IOException {
            _profile.checkPermission("put", target);
            _fileElementCache.remove(target);
            _fileListElementCache.remove(target);
            final var index = target.lastIndexOf("/");
            if (index > 0) {
                // Let's check if the path already exists? If it does not then we have to check
                // if the user is allowed to do an mkdir, as it would be implicitly created!
                final var dir = target.substring(0, index);
                boolean dirExists;
                try {
                    dirExists = _getFileListElement(new FtpURL(_defaultDestination, dir), dir).isDirectory();
                } catch (final FileNotFoundException e) {
                    dirExists = false; // parent does not exist yet — treat same as non-directory
                }
                if (!dirExists) {
                    _profile.checkPermission("mkdir", dir);
                }
            }
            // The upload is submitted by path even when a previous version already exists.
            // A new path has no listing yet, so create its element without requiring one.
            FileElement fileElement;
            try {
                fileElement = _getFileElement(target, true);
            } catch (final FileNotFoundException e) {
                final var uploadUrl = new FtpURL(_defaultDestination, target);
                if (uploadUrl.getType() == FtpURL.TYPE_BY_DATA && uploadUrl.countTokens() >= 2) {
                    fileElement = _getDataElement(uploadUrl.nextElement(), uploadUrl.nextElements(), "");
                } else {
                    throw e;
                }
            }
            return fileElement;
        }

        @Override
        public Handle prepareHttpUpload(final String target, final String protocol, final String remoteAddress,
                final long offset, final int umask, final long declaredLength) throws IOException, EccmdException {
            if (!("rest".equals(protocol) || "webdav".equals(protocol)) || !"https".equals(_protocol)
                    || declaredLength < -1 || offset != 0) {
                return null;
            }
            final var route = prepareDirectUploadRoute(target, offset, declaredLength, true);
            if (route == null) {
                return null;
            }
            final var transport = rateLimitedTransport(route);
            return new Handle() {
                private final java.util.concurrent.atomic.AtomicBoolean completionAttempted = new java.util.concurrent.atomic.AtomicBoolean();

                @Override
                public ProxySocket.DirectUploadTransport transport() {
                    return transport;
                }

                @Override
                public void completed(final long bytes, final long startTime, final long duration) throws IOException {
                    if (!completionAttempted.compareAndSet(false, true)
                            || declaredLength >= 0 && bytes != declaredLength) {
                        throw new IOException("Invalid or repeated portal direct upload completion");
                    }
                    recordDirectUploadCompletion(route, bytes, startTime, duration);
                }

                @Override
                public void close() throws IOException {
                    transport.close();
                }
            };
        }

        private final class DirectUploadRoute {
            final DataFileElement file;
            final ecmwf.ecpds.master.DataAccessInterface access;
            final ProxySocket.DirectUploadTransport transport;
            final String target;
            final long maxBytesPerSec;

            DirectUploadRoute(final DataFileElement file, final ecmwf.ecpds.master.DataAccessInterface access,
                    final ProxySocket.DirectUploadTransport transport, final String target, final long maxBytesPerSec) {
                this.file = file;
                this.access = access;
                this.transport = transport;
                this.target = target;
                this.maxBytesPerSec = maxBytesPerSec;
            }
        }

        private DirectUploadRoute prepareDirectUploadRoute(final String target, final long offset,
                final long declaredLength, final boolean rest) throws EccmdException, IOException {
            final var strictTls = Cnf.at("CallBack", "requireMutualTls", false);
            final var trustedTls = Cnf.at("CallBack", "requireTrustedTls", false);
            final var allowPlaintext = !strictTls && !trustedTls
                    && Cnf.at("DirectUpload", "allowPlaintextCallbacks", false);
            if (offset != 0 || declaredLength < -1 || !Cnf.at("MoverProvider", "directPortalUpload", true)
                    || !(strictTls || trustedTls || allowPlaintext)
                    || rest && !Cnf.at("MoverProvider", "directRestUpload", true)
                    || !("https".equals(_protocol) || "ftp".equals(_protocol) || "ftps".equals(_protocol)
                            || "sftp".equals(_protocol) || "s3".equals(_protocol))) {
                return null;
            }
            final var element = prepareUploadTarget(target);
            if (!(element instanceof final DataFileElement file)) {
                return null;
            }
            final ecmwf.ecpds.master.DataAccessInterface access;
            try {
                access = _mover.getDataFileAccessInterface();
            } catch (final MasterException e) {
                throw new IOException("Unable to obtain direct upload preflight", e);
            }
            final var callbackTransport = RmiStubTransport.inspect(access);
            if (!supportsDirectUploadCallback(callbackTransport, trustedTls, allowPlaintext)) {
                return null;
            }
            final ecmwf.ecpds.master.DirectUploadPreflight preflight;
            try {
                preflight = access.preflightRestUpload(file._destination.getName(), file.getPath(), offset);
            } catch (final MasterException e) {
                throw new EccmdException(e.getMessage());
            }
            final var rate = DESTINATION_INCOMING.getECtransSetup(file._destination.getData())
                    .getOptionalByteSize(ECtransOptions.DESTINATION_INCOMING_MAX_BYTES_PER_SEC_FOR_OUTPUT)
                    .map(size -> size.size()).orElse(0L);
            final var transport = ECpdsClient.openDirectPut(preflight.masterHost(), preflight.masterPort(),
                    "Via Data Portal on DataMover=" + _mover.getRoot() + " protocol=" + _protocol, file._destination,
                    preflight.target(), preflight.timeFile(), preflight.timeBase(), declaredLength);
            return new DirectUploadRoute(file, access, transport, target, rate);
        }

        private ProxySocket.DirectUploadTransport rateLimitedTransport(final DirectUploadRoute route) {
            return new ProxySocket.DirectUploadTransport() {
                @Override
                public OutputStream open() throws IOException {
                    final var output = route.transport.open();
                    return route.maxBytesPerSec > 0 ? new ThrottledOutputStream(output, route.maxBytesPerSec) : output;
                }

                @Override
                public void finish() throws IOException {
                    route.transport.finish();
                }

                @Override
                public void close() throws IOException {
                    route.transport.close();
                }
            };
        }

        private void recordDirectUploadCompletion(final DirectUploadRoute route, final long bytes, final long startTime,
                final long duration) throws IOException {
            try {
                route.access.recordRestUploadCompletion(getUser(), route.file._destination.getName(), bytes, startTime,
                        duration);
            } catch (final MasterException | IOException | RuntimeException e) {
                throw new IOException("Upload completed; accounting outcome is uncertain", e);
            } finally {
                _fileElementCache.remove(route.target);
                _fileListElementCache.remove(route.target);
            }
        }

        /**
         * Chmod.
         *
         * @param mode
         *            the mode
         * @param path
         *            the path
         *
         * @throws EccmdException
         *             the eccmd exception
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        @Override
        public void chmod(final int mode, final String path) throws EccmdException, IOException {
            // Let's ignore this request as it does not make sense in the Data Store!
        }

        /**
         * Delete file.
         *
         * @param source
         *            the source
         * @param force
         *            the force
         *
         * @throws EccmdException
         *             the eccmd exception
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        @Override
        public void deleteFile(final String source, final boolean force) throws EccmdException, IOException {
            _log.debug("deleteFile(" + source + ")");
            _profile.checkPermission("delete", source);
            final var element = _getFileElement(source, false);
            _fileListElementCache.remove(source);
            _fileElementCache.remove(source);
            element.delete(force);
        }

        /**
         * Mkdir.
         *
         * @param dir
         *            the dir
         *
         * @throws EccmdException
         *             the eccmd exception
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        @Override
        public void mkdir(final String dir) throws EccmdException, IOException {
            _log.debug("mkdir(" + dir + ")");
            _profile.checkPermission("mkdir", dir);
            final var url = new FtpURL(_defaultDestination, dir);
            if (url.getType() == FtpURL.TYPE_BY_DATA && url.countTokens() >= 2) {
                // The target does not exist yet (that is the whole point of mkdir), so we
                // cannot use _getFileElement which requires the element to already exist.
                // Go directly to DataFileElement.mkdir() using the destination + path.
                _getDataElement(url.nextElement(), url.nextElements(), "").mkdir();
            } else {
                _getFileElement(dir, false).mkdir();
            }
        }

        /**
         * Rmdir.
         *
         * @param dir
         *            the dir
         *
         * @throws EccmdException
         *             the eccmd exception
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        @Override
        public void rmdir(final String dir) throws EccmdException, IOException {
            _log.debug("rmdir(" + dir + ")");
            _profile.checkPermission("rmdir", dir);
            final var element = _getFileElement(dir, false);
            _fileListElementCache.remove(dir);
            _fileElementCache.remove(dir);
            element.rmdir();
        }

        /**
         * Move file.
         *
         * @param source
         *            the source
         * @param target
         *            the target
         *
         * @throws EccmdException
         *             the eccmd exception
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        @Override
        public void moveFile(final String source, final String target) throws EccmdException, IOException {
            _log.debug("moveFile({},{})", source, target);
            _profile.checkPermission("rename", source);
            _profile.checkPermission("rename", target);
            final var sourceElement = _getFileElement(source, true);
            if (!(sourceElement instanceof final DataFileElement fileElement)) {
                throw new EccmdException("Source file not a plain file");
            }
            final var url = new FtpURL(_defaultDestination, target);
            switch (url.getType()) {
            case FtpURL.TYPE_BY_DATA:
                // This is a file in the data domain!
                if (url.countTokens() < 1) {
                    // The target is not a proper file!
                    throw new EccmdException("Target file not a plain file");
                }
                // We have the destination!
                final var destination = url.nextElement();
                final var currentDestination = _getDestinationRootDir(fileElement._destination);
                // Is it the same destination as the source?
                if (currentDestination.equals(destination)) {
                    _fileListElementCache.remove(source);
                    _fileElementCache.remove(source);
                    sourceElement.move(url.nextElements());
                } else {
                    // We don't move files between different destinations!
                    throw new EccmdException("Different source and target destinations (" + destination + "!="
                            + currentDestination + ")");
                }
                break;
            default:
                // What domain is this?
                throw new EccmdException("Not a registred domain: " + url.getDomain());
            }
        }

        /**
         * Check.
         *
         * @param proxy
         *            the proxy
         *
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         * @throws EccmdException
         *             the eccmd exception
         */
        @Override
        public void check(final ProxySocket proxy) throws IOException, EccmdException {
            _log.debug("check(" + proxy.getTicket() + ")");
            if (proxy.hasDirectUploadTransport()) {
                if (!proxy.isDirectUploadFinished()) {
                    throw new IOException("Direct upload did not complete");
                }
                final var uploadPath = (String) proxy.getObject(UPLOAD_PATH_KEY);
                proxy.addObject(FileElement.class.getName(), null);
                proxy.addObject(UPLOAD_PATH_KEY, null);
                if (uploadPath != null) {
                    _fileElementCache.remove(uploadPath);
                    _fileListElementCache.remove(uploadPath);
                }
                return;
            }
            final var key = FileElement.class.getName();
            final var fileElement = (FileElement) proxy.getObject(key);
            final var uploadPath = (String) proxy.getObject(UPLOAD_PATH_KEY);
            proxy.addObject(key, null);
            proxy.addObject(UPLOAD_PATH_KEY, null);
            try {
                fileElement.check(proxy);
            } finally {
                if (uploadPath != null) {
                    // The upload creates a new DataFile; cached transfer IDs may refer to its predecessor.
                    _fileElementCache.remove(uploadPath);
                    _fileListElementCache.remove(uploadPath);
                }
            }
        }

        /**
         * The Class DataFileElement.
         */
        private final class DataFileElement extends FileElement {
            /** The _destination. */
            private final Destination _destination;

            /** The _element. */
            private FileListElement _element = null;

            /** The _path. */
            private final String _path;

            /** The _sort. */
            private final int _sort;

            /** The _order. */
            private final int _order;

            /**
             * Instantiates a new data file element.
             *
             * @param destination
             *            the destination
             * @param path
             *            the path
             *
             * @throws EccmdException
             *             the eccmd exception
             * @throws IOException
             *             Signals that an I/O exception has occurred.
             */
            DataFileElement(final Destination destination, final String path) throws EccmdException, IOException {
                _destination = destination;
                _path = path;
                final var ecuser = _destination.getECUser();
                if (ecuser != null) {
                    ecuser.setComment(_from);
                }
                final var setup = DESTINATION_INCOMING.getECtransSetup(_destination.getData());
                final var sort = setup.getString(ECtransOptions.DESTINATION_INCOMING_SORT);
                _sort = "size".equals(sort) ? 1
                        : "target".equals(sort) ? 2 : "time".equals(sort) ? 3 : UserDataSpace.this._sort;
                final var order = setup.getString(ECtransOptions.DESTINATION_INCOMING_ORDER);
                _order = "asc".equals(order) ? 1 : "desc".equals(order) ? 2 : UserDataSpace.this._order;
                // If the grouping is by date we need to check if the date is valid and exists?
                if (destination.getGroupByDate() && path.length() > 0) {
                    _list(new StringTokenizer(path, "/").nextToken());
                }
            }

            /**
             * Sets the.
             *
             * @param element
             *            the element
             *
             * @return the file list element
             *
             * @throws EccmdException
             *             the eccmd exception
             * @throws IOException
             *             Signals that an I/O exception has occurred.
             */
            @Override
            public FileListElement set(final FileListElement element) throws EccmdException, IOException {
                final var fle = super.set(_element = element);
                if (fle == null) {
                    return null;
                }
                if (fle.getETag() != null) {
                    element.setFileVersion(fle.getDestination(), fle.getTarget(), fle.getDataFileId(),
                            fle.getFileInstance(), fle.getETag());
                }
                element.setTransferTimeBase(fle.getTransferTimeBase());
                element.setSnapshotFileInstance(fle.getSnapshotFileInstance());
                // If the name is given by its DataTransferId then lets replace it by its real
                // name returned from the Master Server
                element.setName(_getDestinationRootDir(_destination) + "/"
                        + (_path.startsWith("DataTransferId=") ? fle.getName() : _path));
                return fle;
            }

            /**
             * Gets the path.
             *
             * @return the path
             */
            @Override
            public String getPath() {
                return _path;
            }

            /**
             * Gets the data transfer id or path.
             *
             * @return the data transfer id or path
             */
            public String getDataTransferIdOrPath() {
                return _element != null && !_element.isDirectory() && _element.getComment() != null
                        ? "DataTransferId=" + _element.getComment() : _path;
            }

            /**
             * To string.
             *
             * @return the string
             */
            @Override
            public String toString() {
                return "[" + _destination.getName() + "]" + _path;
            }

            /**
             * Gets the.
             *
             * @return the file list element
             *
             * @throws EccmdException
             *             the eccmd exception
             * @throws IOException
             *             Signals that an I/O exception has occurred.
             */
            @Override
            public FileListElement get() throws EccmdException, IOException {
                try {
                    return _mover.getDataFileAccessInterface().get(_destination.getName(), _path);
                } catch (final MasterException e) {
                    throw new EccmdException(e.getMessage());
                }
            }

            /**
             * Gets the file last modified.
             *
             * @return the file last modified
             *
             * @throws EccmdException
             *             the eccmd exception
             * @throws IOException
             *             Signals that an I/O exception has occurred.
             */
            @Override
            public long getFileLastModified() throws EccmdException, IOException {
                try {
                    return _mover.getDataFileAccessInterface().getFileLastModified(_destination.getName(),
                            getDataTransferIdOrPath());
                } catch (final MasterException e) {
                    throw new EccmdException(e.getMessage());
                }
            }

            /**
             * Size.
             *
             * @return the long
             *
             * @throws EccmdException
             *             the eccmd exception
             * @throws IOException
             *             Signals that an I/O exception has occurred.
             */
            @Override
            public long size() throws EccmdException, IOException {
                try {
                    return _mover.getDataFileAccessInterface().size(_destination.getName(), getDataTransferIdOrPath());
                } catch (final MasterException e) {
                    throw new EccmdException(e.getMessage());
                }
            }

            /**
             * Gets the proxy socket input.
             *
             * @param offset
             *            the offset
             *
             * @return the proxy socket input
             *
             * @throws EccmdException
             *             the eccmd exception
             * @throws IOException
             *             Signals that an I/O exception has occurred.
             */
            @Override
            public ProxySocket getProxySocketInput(final long offset) throws EccmdException, IOException {
                final ProxySocket proxy;
                try {
                    proxy = _mover.getDataFileAccessInterface().getProxySocketInput(_destination.getName(),
                            getDataTransferIdOrPath(), offset);
                } catch (final MasterException e) {
                    throw new EccmdException(e.getMessage());
                }
                proxy.addObject(FileElement.class.getName(), this);
                proxy.addObject(IncomingProfile.class.getName(), _profile);
                return proxy;
            }

            /**
             * Gets the proxy socket input.
             *
             * @param offset
             *            the offset
             * @param length
             *            the length
             *
             * @return the proxy socket input
             *
             * @throws EccmdException
             *             the eccmd exception
             * @throws IOException
             *             Signals that an I/O exception has occurred.
             */
            @Override
            public ProxySocket getProxySocketInput(final long offset, final long length)
                    throws EccmdException, IOException {
                final ProxySocket proxy;
                try {
                    proxy = _mover.getDataFileAccessInterface().getProxySocketInput(_destination.getName(),
                            getDataTransferIdOrPath(), offset, length);
                } catch (final MasterException e) {
                    throw new EccmdException(e.getMessage());
                }
                proxy.addObject(FileElement.class.getName(), this);
                proxy.addObject(IncomingProfile.class.getName(), _profile);
                return proxy;
            }

            @Override
            public ProxySocket getStoredProxySocketInput(final long offset, final long length)
                    throws EccmdException, IOException {
                final ProxySocket proxy;
                try {
                    proxy = _mover.getDataFileAccessInterface().getStoredProxySocketInput(_destination.getName(),
                            getDataTransferIdOrPath(), offset, length);
                } catch (final MasterException e) {
                    throw new EccmdException(e.getMessage());
                }
                proxy.addObject(FileElement.class.getName(), this);
                proxy.addObject(IncomingProfile.class.getName(), _profile);
                return proxy;
            }

            /**
             * Gets the proxy socket output.
             *
             * @param offset
             *            the offset
             * @param umask
             *            the umask
             *
             * @return the proxy socket output
             *
             * @throws EccmdException
             *             the eccmd exception
             * @throws IOException
             *             Signals that an I/O exception has occurred.
             */
            @Override
            public ProxySocket getProxySocketOutput(final long offset, final int umask)
                    throws EccmdException, IOException {
                final ProxySocket proxy;
                try {
                    proxy = _mover.getDataFileAccessInterface().getProxySocketOutput(_mover.getRoot(),
                            _destination.getName(), getPath(), offset, umask);
                } catch (final MasterException e) {
                    throw new EccmdException(e.getMessage());
                }
                proxy.addObject(FileElement.class.getName(), this);
                return proxy;
            }

            /**
             * Delete.
             *
             * @param force
             *            the force
             *
             * @throws EccmdException
             *             the eccmd exception
             * @throws IOException
             *             Signals that an I/O exception has occurred.
             */
            @Override
            public void delete(final boolean force) throws EccmdException, IOException {
                try {
                    _mover.getDataFileAccessInterface().delete(_destination.getName(), getDataTransferIdOrPath(), force,
                            "by DataUser=" + getUser() + " via " + _protocol);
                } catch (final MasterException e) {
                    throw new EccmdException(e.getMessage());
                }
            }

            /**
             * Mkdir.
             *
             * @throws EccmdException
             *             the eccmd exception
             * @throws IOException
             *             Signals that an I/O exception has occurred.
             */
            @Override
            public void mkdir() throws EccmdException, IOException {
                try {
                    _mover.getDataFileAccessInterface().mkdir(_destination.getName(), getPath());
                } catch (final MasterException e) {
                    throw new EccmdException(e.getMessage());
                }
            }

            /**
             * Rmdir.
             *
             * @throws EccmdException
             *             the eccmd exception
             * @throws IOException
             *             Signals that an I/O exception has occurred.
             */
            @Override
            public void rmdir() throws EccmdException, IOException {
                try {
                    _mover.getDataFileAccessInterface().rmdir(_destination.getName(), getPath());
                } catch (final MasterException e) {
                    throw new EccmdException(e.getMessage());
                }
            }

            /**
             * List current.
             *
             * @return the file list element[]
             *
             * @throws EccmdException
             *             the eccmd exception
             * @throws IOException
             *             Signals that an I/O exception has occurred.
             */
            @Override
            public FileListElement[] listCurrent() throws EccmdException, IOException {
                return _list(getPath());
            }

            /**
             * List parent.
             *
             * @return the file list element[]
             *
             * @throws EccmdException
             *             the eccmd exception
             * @throws IOException
             *             Signals that an I/O exception has occurred.
             */
            @Override
            public FileListElement[] listParent() throws EccmdException, IOException {
                return _list(new File(getPath()).getParent());
            }

            /**
             * List.
             *
             * @param path
             *            the path
             *
             * @return the file list element[]
             *
             * @throws EccmdException
             *             the eccmd exception
             * @throws IOException
             *             Signals that an I/O exception has occurred.
             */
            private FileListElement[] _list(final String path) throws EccmdException, IOException {
                try {
                    return _mover.getDataFileAccessInterface().list(_destination.getName(), path, _sort, _order);
                } catch (final MasterException e) {
                    throw new EccmdException(e.getMessage());
                }
            }

            /**
             * Move.
             *
             * @param target
             *            the target
             *
             * @throws EccmdException
             *             the eccmd exception
             * @throws IOException
             *             Signals that an I/O exception has occurred.
             */
            @Override
            public void move(final String target) throws EccmdException, IOException {
                try {
                    _mover.getDataFileAccessInterface().move(_destination.getName(), getDataTransferIdOrPath(), target,
                            "by DataUser=" + getUser() + " via " + _protocol);
                } catch (final MasterException e) {
                    throw new EccmdException(e.getMessage());
                }
            }

            /**
             * Check.
             *
             * @param proxy
             *            the proxy
             *
             * @throws EccmdException
             *             the eccmd exception
             * @throws IOException
             *             Signals that an I/O exception has occurred.
             */
            @Override
            public void check(final ProxySocket proxy) throws EccmdException, IOException {
                try {
                    _mover.getDataFileAccessInterface().check(proxy);
                } catch (final MasterException e) {
                    throw new EccmdException(e.getMessage());
                }
            }
        }
    }

    /**
     * The Class FileElement.
     */
    private abstract static class FileElement {
        /**
         * Gets the path.
         *
         * @return the path
         */
        public abstract String getPath();

        /**
         * List parent.
         *
         * @return the file list element[]
         *
         * @throws EccmdException
         *             the eccmd exception
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        public abstract FileListElement[] listParent() throws EccmdException, IOException;

        /**
         * List current.
         *
         * @return the file list element[]
         *
         * @throws EccmdException
         *             the eccmd exception
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        public abstract FileListElement[] listCurrent() throws EccmdException, IOException;

        /**
         * Move.
         *
         * @param target
         *            the target
         *
         * @throws EccmdException
         *             the eccmd exception
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        public abstract void move(String target) throws EccmdException, IOException;

        /**
         * Rmdir.
         *
         * @throws EccmdException
         *             the eccmd exception
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        public abstract void rmdir() throws EccmdException, IOException;

        /**
         * Mkdir.
         *
         * @throws EccmdException
         *             the eccmd exception
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        public abstract void mkdir() throws EccmdException, IOException;

        /**
         * Delete.
         *
         * @param force
         *            the force
         *
         * @throws EccmdException
         *             the eccmd exception
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        public abstract void delete(boolean force) throws EccmdException, IOException;

        /**
         * Gets the proxy socket input.
         *
         * @param offset
         *            the offset
         *
         * @return the proxy socket input
         *
         * @throws EccmdException
         *             the eccmd exception
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        public abstract ProxySocket getProxySocketInput(long offset) throws EccmdException, IOException;

        /**
         * Gets the proxy socket input.
         *
         * @param offset
         *            the offset
         * @param length
         *            the length
         *
         * @return the proxy socket input
         *
         * @throws EccmdException
         *             the eccmd exception
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        public abstract ProxySocket getProxySocketInput(long offset, long length) throws EccmdException, IOException;

        public ProxySocket getStoredProxySocketInput(final long offset, final long length)
                throws EccmdException, IOException {
            throw new IOException("Stored-only retrieval is not supported for this file type");
        }

        /**
         * Gets the file last modified.
         *
         * @return the file last modified
         *
         * @throws EccmdException
         *             the eccmd exception
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        public abstract long getFileLastModified() throws EccmdException, IOException;

        /**
         * Gets the proxy socket output.
         *
         * @param offset
         *            the offset
         * @param umask
         *            the umask
         *
         * @return the proxy socket output
         *
         * @throws EccmdException
         *             the eccmd exception
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        public abstract ProxySocket getProxySocketOutput(long offset, int umask) throws EccmdException, IOException;

        /**
         * Gets the.
         *
         * @return the file list element
         *
         * @throws EccmdException
         *             the eccmd exception
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        public abstract FileListElement get() throws EccmdException, IOException;

        /**
         * Check.
         *
         * @param proxy
         *            the proxy
         *
         * @throws EccmdException
         *             the eccmd exception
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        public abstract void check(ProxySocket proxy) throws EccmdException, IOException;

        /**
         * Size.
         *
         * @return the long
         *
         * @throws EccmdException
         *             the eccmd exception
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        public abstract long size() throws EccmdException, IOException;

        /**
         * Sets the.
         *
         * @param element
         *            the element
         *
         * @return the file list element
         *
         * @throws EccmdException
         *             the eccmd exception
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        public FileListElement set(final FileListElement element) throws EccmdException, IOException {
            var directory = false;
            final var fle = get();
            if (fle != null && !(directory = fle.getRight().startsWith("d"))) {
                element.setComment(fle.getComment());
                element.setSize(fle.getSize());
                element.setTime(fle.getTime());
            }
            if (!directory) {
                element.setRight("-rwxr-x---");
            }
            return fle;
        }
    }
}
