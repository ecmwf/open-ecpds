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

package ecmwf.ecpds.mover.plugin.ssh;

import java.io.Closeable;

/**
 * ECMWF Product Data Store (OpenECPDS) Project
 *
 * @author Laurent Gougeon - syi@ecmwf.int, ECMWF.
 * @version 6.7.9
 * @since 2024-11-23
 */

import java.io.IOException;
import java.io.StringReader;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.GeneralSecurityException;
import java.security.PublicKey;
import java.security.spec.AlgorithmParameterSpec;
import java.security.spec.ECGenParameterSpec;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import javax.management.AttributeNotFoundException;
import javax.management.MBeanAttributeInfo;
import javax.management.MBeanException;
import javax.management.MBeanInfo;
import javax.management.MBeanOperationInfo;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.sshd.client.config.keys.ClientIdentity;
import org.apache.sshd.common.AttributeRepository.AttributeKey;
import org.apache.sshd.common.SshConstants;
import org.apache.sshd.common.SshException;
import org.apache.sshd.common.config.keys.AuthorizedKeyEntry;
import org.apache.sshd.common.config.keys.KeyUtils;
import org.apache.sshd.common.config.keys.writer.openssh.OpenSSHKeyPairResourceWriter;
import org.apache.sshd.common.util.security.SecurityUtils;
import org.apache.sshd.server.SshServer;
import org.apache.sshd.server.auth.keyboard.DefaultKeyboardInteractiveAuthenticator;
import org.apache.sshd.server.session.ServerSession;
import org.apache.sshd.scp.server.ScpCommandFactory;
import org.apache.sshd.sftp.SftpModuleProperties;
import org.apache.sshd.sftp.server.AbstractSftpSubsystemHelper;
import org.apache.sshd.sftp.server.SftpSubsystemFactory;
import org.apache.sshd.common.session.Session;
import org.apache.sshd.common.session.SessionHeartbeatController;
import org.apache.sshd.common.session.SessionListener;
import org.apache.sshd.common.channel.Channel;
import org.apache.sshd.common.channel.ChannelListener;
import org.apache.sshd.core.CoreModuleProperties;

import ecmwf.common.ecaccess.NativeAuthenticationProvider;
import ecmwf.common.ecaccess.UserSession;
import ecmwf.common.mbean.MBeanManager;
import ecmwf.common.plugin.PluginThread;
import ecmwf.common.security.LoginManagement;
import ecmwf.common.ssh.AuthenticationInfo;
import ecmwf.common.ssh.MinaFileSystemAccessor;
import ecmwf.common.ssh.MinaScpFileOpener;
import ecmwf.common.technical.Cnf;
import ecmwf.common.version.Version;
import ecmwf.ecpds.mover.MoverServer;
import static ecmwf.common.ectrans.ECtransOptions.USER_PORTAL_WELCOME;
import static ecmwf.common.ectrans.ECtransOptions.USER_PORTAL_CLOSE_AFTER_LAST_CHANNEL;
import static ecmwf.common.ectrans.ECtransOptions.USER_PORTAL_DISABLED_PROTOCOLS;
import static ecmwf.common.ectrans.ECtransOptions.USER_PORTAL_IDLE_TIMEOUT;

/**
 * The Class SshPlugin.
 */
public final class SshPlugin extends PluginThread {

    /** The Constant _log. */
    private static final Logger _log = LogManager.getLogger(SshPlugin.class);

    /** The mover. */
    private static final MoverServer mover = getCaller(MoverServer.class);

    /** The Constant _NAME. */
    private static final String NAME = SshPlugin.class.getSimpleName();

    /** Open channels of an authenticated SSH session, and the pending "no channel left" close (if any). */
    private static final class ChannelState {
        final java.util.concurrent.atomic.AtomicInteger open = new java.util.concurrent.atomic.AtomicInteger();
        volatile java.util.concurrent.ScheduledFuture<?> pendingClose;
    }

    private static final AttributeKey<ChannelState> CHANNEL_STATE = new AttributeKey<>();

    // Public-key authentication can verify the same key in both probe and signed requests.
    private static final AttributeKey<String> WELCOME_SENT_FOR = new AttributeKey<>();

    /** The Constant _VERSION. */
    private static final String VERSION = Version.getFullVersion();

    /** The Constant listenAddress. */
    private final String listenAddress = Cnf.at(NAME, "listenAddress", "0.0.0.0");

    /** The Constant keyPairsDir. */
    private final String keyPairsDir = Cnf.at(NAME, "keyPairsDir", "ssh/keys");

    /** The Constant port. */
    private final int port = Cnf.at(NAME, "port", 22);

    /** The server. */
    private SshServer server;

    /**
     * Instantiates a new ssh2 plugin.
     *
     * @param ref
     *            the ref
     * @param params
     *            the params
     *
     * @throws SshException
     *             the ssh exception
     */
    public SshPlugin(final String ref, final Map<String, String> params) throws SshException {
        super(ref, params);
    }

    /**
     * Gets the plugin name.
     *
     * @return the plugin name
     */
    @Override
    public String getPluginName() {
        return NAME;
    }

    /**
     * Gets the version.
     *
     * @return the version
     */
    @Override
    public String getVersion() {
        return VERSION;
    }

    /**
     * {@inheritDoc}
     *
     * Returns this plugin's own listening port, read directly from this plugin's own configuration - only while
     * actually started (the server field is only non-null once running).
     */
    @Override
    public List<Integer> getListeningPorts() {
        return server != null ? List.of(port) : List.of();
    }

    /**
     * Sets the transfer parameters of the server: the SSH window and packet sizes, and the socket buffers. The window
     * is the amount of data a client can send before waiting for an acknowledgement, so a larger window is better on
     * long-distance links. The packet size and the socket buffers default to the values of the previous (Maverick)
     * server.
     *
     * @param server
     *            the server
     */
    static void tune(final SshServer server) {
        final var window = Cnf.at(NAME, "windowSize", (int) CoreModuleProperties.DEFAULT_WINDOW_SIZE);
        if (window > 0) {
            CoreModuleProperties.WINDOW_SIZE.set(server, (long) window);
        }
        final var packet = Cnf.at(NAME, "maxPacketSize", 131072);
        if (packet > 0) {
            CoreModuleProperties.MAX_PACKET_SIZE.set(server,
                    Math.min((long) packet, CoreModuleProperties.DEFAULT_LIMIT_PACKET_SIZE));
        }
        final var buffer = Cnf.at(NAME, "socketBuffer", 1024000);
        if (buffer > 0) {
            CoreModuleProperties.SOCKET_SNDBUF.set(server, buffer);
            CoreModuleProperties.SOCKET_RCVBUF.set(server, buffer);
        }
    }

    /**
     * Start.
     *
     * @return true, if successful
     */
    @Override
    public synchronized boolean start() {
        if (server == null) {
            _log.info("Starting SSHD");
            try {
                _log.info("Listen on {}:{}", listenAddress, port);
                server = SshServer.setUpDefaultServer();
                server.setHost(listenAddress);
                server.setPort(port);
                final var maxConcurrentSessions = Cnf.at(NAME, "maxConcurrentSessions", 0);
                if (maxConcurrentSessions > 0)
                    server.getProperties().put(CoreModuleProperties.MAX_CONCURRENT_SESSIONS.getName(),
                            maxConcurrentSessions);
                tune(server);
                server.getProperties().put(CoreModuleProperties.SERVER_IDENTIFICATION.getName(),
                        Cnf.at("SshPlugin", "softwareVersion", "ECPDS_SSHD"));
                CoreModuleProperties.WELCOME_BANNER.set(server, Cnf.fileContentAt("SshPlugin", "banner", ""));
                ensureHostKeys(Path.of(keyPairsDir));
                server.setKeyPairProvider(
                        ClientIdentity.loadDefaultKeyPairProvider(Path.of(keyPairsDir), false, true, null));
                server.setPublickeyAuthenticator(this::verifyKey);
                server.setPasswordAuthenticator(this::verifyPassword);
                server.setKeyboardInteractiveAuthenticator(new DefaultKeyboardInteractiveAuthenticator());
                SftpModuleProperties.CLIENT_EXTENSIONS.set(server,
                        AbstractSftpSubsystemHelper.DEFAULT_SUPPORTED_CLIENT_EXTENSIONS.entrySet().stream()
                                .filter(entry -> entry.getValue().isSupported() && !"copy-file".equals(entry.getKey()))
                                .map(java.util.Map.Entry::getKey).collect(java.util.stream.Collectors.joining(",")));
                // server.setSessionHeartbeat(SessionHeartbeatController.HeartbeatType.IGNORE,
                // Duration.ofSeconds(30));
                // No interactive shell
                server.setShellFactory(null);
                // Enable SCP command execution via ScpCommandFactory backed by the virtual filesystem
                server.setCommandFactory(
                        new ScpCommandFactory.Builder().withFileOpener(new MinaScpFileOpener()).build());
                // By default forwarding is disabled, but we explicitly enforce it
                server.setForwardingFilter(null);
                // Enable SFTP subsystem
                final var accessor = new MinaFileSystemAccessor();
                final var sftpFactory = new SftpSubsystemFactory.Builder().withFileSystemAccessor(accessor).build();
                sftpFactory.addSftpEventListener(accessor);
                server.setSubsystemFactories(Collections.singletonList(sftpFactory));
                // Optionally close an SSH session shortly after its last channel closed. Some clients close the SFTP
                // channel but never disconnect the SSH session, which then keeps a connection slot until it times out.
                // The delay is the user's portal.closeAfterLastChannel (default: [SshPlugin] closeAfterLastChannel,
                // a duration; zero disables it).
                server.addChannelListener(new ChannelListener() {
                    private ChannelState state(final Channel channel) {
                        return channel.getSession().computeAttributeIfAbsent(CHANNEL_STATE, _ -> new ChannelState());
                    }

                    private Duration closeDelay(final AuthenticationInfo info) {
                        try {
                            final var setup = info.profile().getECtransSetup();
                            return (setup != null ? setup.getOptionalDuration(USER_PORTAL_CLOSE_AFTER_LAST_CHANNEL)
                                    : java.util.Optional.<Duration> empty()).orElseGet(
                                            () -> Duration.ofMillis(Cnf.durationAt(NAME, "closeAfterLastChannel", 0)));
                        } catch (final RuntimeException e) {
                            _log.debug("Reading the close delay", e);
                            return Duration.ZERO;
                        }
                    }

                    @Override
                    public void channelOpenSuccess(final Channel channel) {
                        final var state = state(channel);
                        final var count = state.open.incrementAndGet();
                        _log.debug("SSH session {}: channel {} opened ({} open)",
                                Long.toHexString(channel.getSession().getIoSession().getId()), channel.getChannelId(),
                                count);
                        final var pending = state.pendingClose;
                        if (pending != null)
                            pending.cancel(false);
                    }

                    @Override
                    public void channelClosed(final Channel channel, final Throwable reason) {
                        final var session = channel.getSession();
                        final var state = state(channel);
                        final var info = session.getAttribute(AuthenticationInfo.AUTHENTICATION_INFO);
                        final var remaining = state.open.decrementAndGet();
                        final var sessionId = Long.toHexString(session.getIoSession().getId());
                        if (remaining > 0 || info == null) {
                            _log.info("SSH session {}: channel {} closed, {} channel(s) still open, session kept",
                                    sessionId, channel.getChannelId(), remaining);
                            return;
                        }
                        final var delay = closeDelay(info);
                        if (delay.isZero() || delay.isNegative()) {
                            _log.info(
                                    "SSH session {} of {}: last channel closed, closeAfterLastChannel not set, session kept"
                                            + " until the client disconnects or the idle timeout",
                                    sessionId, info.user());
                            return;
                        }
                        _log.info("SSH session {} of {}: last channel closed, closing in {} unless a channel opens",
                                sessionId, info.user(), ecmwf.common.text.Format.formatDuration(delay.toMillis()));
                        state.pendingClose = server.getScheduledExecutorService().schedule(() -> {
                            if (state.open.get() == 0 && session.isOpen()) {
                                _log.info("Closing SSH session {} of {}: no channel open for {}",
                                        Long.toHexString(session.getIoSession().getId()), info.user(),
                                        ecmwf.common.text.Format.formatDuration(delay.toMillis()));
                                try {
                                    session.disconnect(SshConstants.SSH2_DISCONNECT_BY_APPLICATION, "No open channel");
                                } catch (final IOException e) {
                                    _log.debug("Closing SSH session", e);
                                }
                            }
                        }, delay.toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS);
                    }
                });
                server.start(); // Start SSHD
            } catch (final Exception e) {
                _log.error("Starting the plugin", e);
                server = null;
            }
        }
        return server != null;
    }

    /**
     * Ensures that at least one SSH host key exists in {@code keysDir}. If the directory contains no private key files
     * (files whose name starts with {@code id_} and does not end with {@code .pub}), three key pairs are generated
     * automatically: ECDSA (P-521), Ed25519, and RSA (4096-bit). Each private key is written in OpenSSH format and its
     * permissions are set to {@code 600}; the matching public key is written alongside it.
     */
    private static void ensureHostKeys(final Path keysDir) throws IOException, GeneralSecurityException {
        Files.createDirectories(keysDir);
        long existing;
        try (var stream = Files.list(keysDir)) {
            existing = stream.filter(p -> {
                final var n = p.getFileName().toString();
                return n.startsWith("id_") && !n.endsWith(".pub") && !n.endsWith(".tmp");
            }).count();
        }
        if (existing > 0) {
            _log.debug("Found {} host key file(s) in {}", existing, keysDir);
            return;
        }
        _log.info("No SSH host keys found in {}; auto-generating default key pairs", keysDir);
        generateHostKey(keysDir, "ecdsa", "EC", new ECGenParameterSpec("secp521r1"), 0);
        generateHostKey(keysDir, "ed25519", "Ed25519", null, 0);
        generateHostKey(keysDir, "rsa", "RSA", null, 4096);
    }

    /**
     * Generates a single SSH key pair and writes it to {@code keysDir/id_<name>} (private) and
     * {@code keysDir/id_<name>.pub} (public). The private key file is restricted to owner read/write ({@code 600})
     * where POSIX permissions are supported.
     */
    private static void generateHostKey(final Path keysDir, final String name, final String algorithm,
            final AlgorithmParameterSpec spec, final int keySize) throws IOException, GeneralSecurityException {
        final var kpg = SecurityUtils.getKeyPairGenerator(algorithm);
        if (spec != null)
            kpg.initialize(spec);
        else if (keySize > 0)
            kpg.initialize(keySize);
        final var kp = kpg.generateKeyPair();
        final var comment = "ecpds@auto-generated";
        final var privateKeyPath = keysDir.resolve("id_" + name);
        final var publicKeyPath = keysDir.resolve("id_" + name + ".pub");
        /*
         * Write to a temp file first; rename atomically so a failure never leaves a corrupt partial key that blocks
         * future auto-generation.
         */
        final var tmpPrivate = keysDir.resolve("id_" + name + ".tmp");
        final var tmpPublic = keysDir.resolve("id_" + name + ".pub.tmp");
        try {
            try (var out = Files.newOutputStream(tmpPrivate)) {
                OpenSSHKeyPairResourceWriter.INSTANCE.writePrivateKey(kp, comment, null, out);
            }
            try {
                Files.setPosixFilePermissions(tmpPrivate, PosixFilePermissions.fromString("rw-------"));
            } catch (final UnsupportedOperationException e) {
                _log.debug("Cannot set POSIX permissions on {}: {}", privateKeyPath, e.getMessage());
            }
            try (var out = Files.newOutputStream(tmpPublic)) {
                OpenSSHKeyPairResourceWriter.INSTANCE.writePublicKey(kp.getPublic(), comment, out);
            }
            Files.move(tmpPrivate, privateKeyPath);
            Files.move(tmpPublic, publicKeyPath);
        } catch (final IOException | GeneralSecurityException | RuntimeException e) {
            Files.deleteIfExists(tmpPrivate);
            Files.deleteIfExists(tmpPublic);
            throw e;
        }
        _log.info("Generated SSH host key: {} ({})", privateKeyPath, algorithm);
    }

    private boolean verifyKey(final String username, final PublicKey key, final ServerSession session) {
        final var info = getAuthenticationInfo(username, null, session);
        if (info != null) {
            _log.debug("Certificate logon for {} ({})", username, session.getClientVersion());
            try {
                for (final var e : AuthorizedKeyEntry.readAuthorizedKeys(
                        new StringReader(info.profile().getIncomingUser().getAuthorizedSSHKeys()), true)) {
                    if (KeyUtils.compareKeys(key, e.resolvePublicKey(session, e.getLoginOptions(), null))) {
                        sendWelcome(info, session);
                        return true;
                    }
                }
            } catch (IOException | GeneralSecurityException e) {
                _log.warn("Error parsing public key", e);
            }
        }
        return false;
    }

    private boolean verifyPassword(final String username, final String password, final ServerSession session) {
        final var info = getAuthenticationInfo(username, password, session);
        if (info != null) {
            _log.debug("Password logon for {} ({})", username, session.getClientVersion());
            sendWelcome(info, session);
            return true;
        }
        return false;
    }

    private static void sendWelcome(final AuthenticationInfo info, final ServerSession session) {
        final var welcome = info.profile().getECtransSetup().get(USER_PORTAL_WELCOME, (String) null);
        if (welcome == null || welcome.isBlank() || info.user().equals(session.getAttribute(WELCOME_SENT_FOR))) {
            return;
        }
        try {
            final var buf = session.createBuffer(SshConstants.SSH_MSG_USERAUTH_BANNER, welcome.length() + 16);
            buf.putString(welcome);
            buf.putString("en");
            session.writePacket(buf).verify();
            session.setAttribute(WELCOME_SENT_FOR, info.user());
        } catch (final IOException e) {
            _log.warn("Failed to send per-user welcome banner to {}@{}", info.user(), info.host(), e);
        }
    }

    private static AuthenticationInfo getAuthenticationInfo(final String username, final String password,
            final ServerSession session) {
        if (session.getClientAddress() instanceof InetSocketAddress socketAddress) {
            final var remoteIP = socketAddress.getHostName();
            final var from = "Using sftp on DataMover=" + mover.getRoot() + " from " + username + "@" + remoteIP;
            if (!LoginManagement.check(remoteIP)) {
                // If the address is banned then don't try the login process!
                _log.warn("{}: banned!", from);
            } else {
                UserSession created = null;
                try {
                    final var existing = (AuthenticationInfo) session
                            .getAttribute(AuthenticationInfo.AUTHENTICATION_INFO);
                    if (existing != null && password == null && username.equals(existing.user())) {
                        // Public-key authentication calls the authenticator for the key query and again for the
                        // signed request: reuse the admission already granted to this SSH session so the Master
                        // (and ecauth) are only asked once and only one connection slot is held.
                        _log.debug("Reusing the admission of {}@{} for this SSH session", username, remoteIP);
                        return existing;
                    }
                    if (existing != null) {
                        // A previous probe session (e.g. from a failed public-key attempt before password
                        // authentication) is closed first, so only one UserDataSpace and one connection slot are
                        // held per SSH session at any time.
                        session.removeAttribute(AuthenticationInfo.AUTHENTICATION_INFO);
                        existing.session().close(true);
                    }
                    // The profile is the one the session was admitted with: don't ask the Master a second time (a
                    // second call would reserve a second connection slot that no session would ever release).
                    created = NativeAuthenticationProvider.getInstance().getUserSession(remoteIP, username, password,
                            "sftp", (Closeable) () -> session.disconnect(SshConstants.SSH2_DISCONNECT_BY_APPLICATION,
                                    "Close requested"));
                    final var profile = created.getIncomingProfile();
                    if (profile == null) {
                        throw new IllegalStateException("No incoming profile available for " + username);
                    }
                    var info = new AuthenticationInfo(remoteIP, username, profile, created);
                    info.session().setClientAgent(session.getClientVersion());
                    session.setAttribute(AuthenticationInfo.AUTHENTICATION_INFO, info);
                    // Check if SFTP protocol is disabled for this user via portal.disabledProtocols
                    final var sftpSetup = info.profile().getECtransSetup();
                    if (sftpSetup != null) {
                        final var disabled = sftpSetup.getString(USER_PORTAL_DISABLED_PROTOCOLS);
                        if (disabled != null && java.util.Arrays.stream(disabled.split(",")).map(String::trim)
                                .anyMatch("sftp"::equalsIgnoreCase)) {
                            _log.info("{}@{}: SFTP protocol disabled for this account", username, remoteIP);
                            session.removeAttribute(AuthenticationInfo.AUTHENTICATION_INFO);
                            info.session().close(true);
                            return null;
                        }
                    }
                    final var idleTimeout = (sftpSetup != null ? sftpSetup.getOptionalDuration(USER_PORTAL_IDLE_TIMEOUT)
                            : java.util.Optional.<Duration> empty())
                                    .orElseGet(() -> Duration.ofMillis(Cnf.durationAt(NAME, "idleTimeout", 600_000L)));
                    CoreModuleProperties.IDLE_TIMEOUT.set(session,
                            idleTimeout.compareTo(Duration.ofSeconds(10)) < 0 ? Duration.ofSeconds(10) : idleTimeout);
                    session.getProperties().put(CoreModuleProperties.AUTH_TIMEOUT.getName(),
                            Duration.ofSeconds(30).toMillis());
                    session.setSessionHeartbeat(SessionHeartbeatController.HeartbeatType.IGNORE,
                            Duration.ofSeconds(30));
                    // End of ECtransOptions
                    final var sessionId = Long.toHexString(session.getIoSession().getId());
                    final var openedAt = System.currentTimeMillis();
                    _log.info("Authenticated {}@{} (client: {}, session: {})", username, remoteIP,
                            session.getClientVersion(), sessionId);
                    session.addSessionListener(new SessionListener() {
                        @Override
                        public void sessionClosed(Session s) {
                            final var channelState = s.getAttribute(CHANNEL_STATE);
                            _log.info("Session closed for {}@{} (session: {}, open for {} s, {} channel(s) still open)",
                                    username, remoteIP, sessionId, (System.currentTimeMillis() - openedAt) / 1000,
                                    channelState == null ? 0 : channelState.open.get());
                            info.session().close(true);
                        }

                        @Override
                        public void sessionException(Session s, Throwable t) {
                            _log.warn("Session exception for {}@{}", username, remoteIP, t);
                        }
                    });
                    _log.debug("Algorithms for {}@{}: clientVersion={}", username, remoteIP,
                            session.getClientVersion());
                    if (password != null)
                        LoginManagement.clear(remoteIP);
                    return info;
                } catch (final Throwable t) {
                    if (created != null) {
                        // Give the connection slot back immediately instead of waiting for it to expire.
                        session.removeAttribute(AuthenticationInfo.AUTHENTICATION_INFO);
                        created.close(true);
                    }
                    LoginManagement.increment(remoteIP);
                    _log.warn(from, t);
                }
            }
        }
        return null;
    }

    /**
     * Stop.
     */
    @Override
    public synchronized void stop() {
        if (server != null) {
            _log.info("Stopping SSHd");
            try {
                server.stop();
            } catch (IOException e) {
                _log.warn("Stopping the plugin", e);
            }
        }
    }

    /**
     * Gets the attribute.
     *
     * @param attributeName
     *            the attribute name
     *
     * @return the attribute
     *
     * @throws AttributeNotFoundException
     *             the attribute not found exception
     * @throws MBeanException
     *             the MBean exception
     */
    @Override
    public Object getAttribute(final String attributeName) throws AttributeNotFoundException, MBeanException {
        try {
            if ("ListenAddress".equals(attributeName)) {
                return listenAddress;
            }
            if ("Port".equals(attributeName)) {
                return port;
            }
        } catch (final Exception e) {
            _log.warn("Getting an MBean attribute", e);
            throw new MBeanException(e);
        }
        return super.getAttribute(attributeName);
    }

    /**
     * Gets the MBean info.
     *
     * @return the MBean info
     */
    @Override
    public MBeanInfo getMBeanInfo() {
        return MBeanManager.addMBeanInfo(super.getMBeanInfo(), super.getMBeanInfo().getDescription(),
                new MBeanAttributeInfo[] {
                        new MBeanAttributeInfo("ListenAddress", "java.lang.String",
                                "ListenAddress: the address to listen to.", true, false, false),
                        new MBeanAttributeInfo("Port", "java.lang.Integer", "Port: the plugin port number.", true,
                                false, false) },
                new MBeanOperationInfo[0]);
    }
}
