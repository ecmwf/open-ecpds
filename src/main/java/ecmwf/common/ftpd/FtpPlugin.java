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
package ecmwf.common.ftpd;

import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import org.apache.ftpserver.ConnectionConfigFactory;
import org.apache.ftpserver.DataConnectionConfigurationFactory;
import org.apache.ftpserver.FtpServer;
import org.apache.ftpserver.FtpServerFactory;
import org.apache.ftpserver.command.Command;
import org.apache.ftpserver.command.CommandFactoryFactory;
import org.apache.ftpserver.command.impl.EPSV;
import org.apache.ftpserver.command.impl.MODE;
import org.apache.ftpserver.command.impl.PASV;
import org.apache.ftpserver.command.impl.listing.ListArgumentParser;
import org.apache.ftpserver.ftplet.Authentication;
import org.apache.ftpserver.ftplet.AuthenticationFailedException;
import org.apache.ftpserver.ftplet.DefaultFtpReply;
import org.apache.ftpserver.ftplet.DefaultFtplet;
import org.apache.ftpserver.ftplet.FtpException;
import org.apache.ftpserver.ftplet.FtpRequest;
import org.apache.ftpserver.ftplet.FtpSession;
import org.apache.ftpserver.ftplet.FtpletResult;
import org.apache.ftpserver.ftplet.User;
import org.apache.ftpserver.ftplet.UserManager;
import org.apache.ftpserver.impl.DefaultFtpRequest;
import org.apache.ftpserver.impl.FtpIoSession;
import org.apache.ftpserver.impl.FtpServerContext;
import org.apache.ftpserver.impl.ServerFtpStatistics;
import org.apache.ftpserver.listener.ListenerFactory;
import org.apache.ftpserver.message.MessageResource;
import org.apache.ftpserver.ssl.SslConfiguration;
import org.apache.ftpserver.ssl.SslConfigurationFactory;
import org.apache.ftpserver.usermanager.impl.BaseUser;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import ecmwf.common.ecaccess.EccmdException;
import ecmwf.common.ecaccess.NativeAuthenticationProvider;
import ecmwf.common.ectrans.ECtransOptions;
import ecmwf.common.ectrans.ECtransSetup;
import ecmwf.common.plugin.PluginThread;
import ecmwf.common.security.CertificateManager;
import ecmwf.common.security.LoginManagement;
import ecmwf.common.technical.Cnf;
import ecmwf.common.version.Version;

public final class FtpPlugin extends PluginThread {
    private static final Logger LOG = LogManager.getLogger(FtpPlugin.class);
    private static final String NAME = "FtpPlugin";
    /** Text of the Master's refusal when the user has too many connections; sent to the client as a 421. */
    private static final String TOO_MANY_CONNECTIONS = "Maximum number of connections exceeded";
    /** Commands registered with the running FTP server (used to validate aliases). */
    private volatile org.apache.ftpserver.command.CommandFactory registeredCommands;
    /** Commands that format a directory listing. */
    private static final Set<String> LISTING_COMMANDS = Set.of("LIST", "NLST", "MLSD");
    private static final Set<String> DATA_COMMANDS = Set.of("LIST", "NLST", "MLSD", "RETR", "STOR", "APPE", "STOU",
            "STOE");
    private final Set<UUID> connections = ConcurrentHashMap.newKeySet();
    private final Set<NativeUser> users = ConcurrentHashMap.newKeySet();
    private final java.util.concurrent.atomic.AtomicLong generation = new java.util.concurrent.atomic.AtomicLong();
    private final NativeUsers userManager = new NativeUsers();
    private volatile boolean nativeAvailable = true;
    private volatile FtpServer server;
    private FtpServerFactory factory;

    public FtpPlugin(final String ref, final Map<String, String> params) {
        super(ref, params);
    }

    @Override
    public String getPluginName() {
        return NAME;
    }

    @Override
    public String getVersion() {
        return Version.getFullVersion();
    }

    public int getPort() {
        return Cnf.at(NAME, "port", 21);
    }

    @Override
    public synchronized List<Integer> getListeningPorts() {
        return server == null ? List.of()
                : factory.getListeners().values().stream().map(listener -> listener.getPort()).toList();
    }

    public synchronized boolean isTlsEnabled() {
        return server != null && factory.getListener("ftp").getSslConfiguration() != null;
    }

    @Override
    public synchronized boolean start() {
        if (server != null) {
            return true;
        }
        FtpServer candidate = null;
        try {
            factory = configure();
            candidate = factory.createServer();
            candidate.start();
            server = candidate;
            LOG.info("FTP server listening on {}", getListeningPorts());
            return true;
        } catch (final Exception e) {
            if (candidate != null) {
                try {
                    candidate.stop();
                } catch (final Exception cleanup) {
                    e.addSuppressed(cleanup);
                }
            }
            closeUsers();
            LOG.error("Starting FTP server", e);
            return false;
        }
    }

    @Override
    public synchronized void stop() {
        final var previous = server;
        server = null;
        try {
            if (previous != null) {
                previous.stop();
            }
        } finally {
            closeUsers();
            connections.clear();
        }
    }

    private void closeUsers() {
        final List<NativeUser> previous;
        synchronized (users) {
            generation.incrementAndGet();
            previous = List.copyOf(users);
            users.clear();
        }
        previous.forEach(user -> {
            user.control.closeNow();
            user.fileSystem.dispose();
        });
    }

    @Override
    public void callerGone() {
        nativeAvailable = false;
        closeUsers();
    }

    @Override
    public void callerBack(final boolean reset) {
        if (reset) {
            closeUsers();
        }
        nativeAvailable = true;
    }

    public synchronized void reloadCertificate() throws Exception {
        if (server != null && Cnf.at(NAME, "tlsEnabled", false)) {
            // Validate the replacement before interrupting authenticated sessions.
            sslConfiguration();
            stop();
            if (!start()) {
                throw new IOException("FTP TLS listener could not restart");
            }
        }
    }

    private int maxConnections() {
        return Integer.parseInt(_params.getOrDefault("maxConnections", "2000"));
    }

    private FtpServerFactory configure() throws Exception {
        final var tls = Cnf.at(NAME, "tlsEnabled", false);
        final var implicitPort = Cnf.at(NAME, "implicitTlsPort", 0);
        if (!tls && (Cnf.at(NAME, "requireTls", false) || implicitPort != 0)) {
            throw new IOException("FTP TLS policy requires tlsEnabled=yes");
        }
        final var result = new FtpServerFactory();
        result.setListeners(new java.util.LinkedHashMap<>());
        final var ssl = tls ? sslConfiguration() : null;
        result.addListener("ftp", listener(getPort(), false, ssl));
        if (implicitPort != 0) {
            if (implicitPort == getPort()) {
                throw new IOException("Explicit and implicit FTP TLS ports must differ");
            }
            result.addListener("ftps", listener(implicitPort, true, ssl));
        }
        result.setMessageResource(withoutModeZ(result.getMessageResource()));
        result.setUserManager(userManager);
        result.setFileSystem(user -> ((NativeUser) user).fileSystem);
        final var config = new ConnectionConfigFactory();
        config.setMaxLogins(maxConnections());
        // Not limited as with the previous server (one thread for each session): without a limit (0 or less) the
        // number of threads follows the number of connections
        final var threads = Cnf.at(NAME, "maxThreads", 0);
        config.setMaxThreads(threads > 0 ? threads : maxConnections());
        config.setMaxLoginFailures(Cnf.at(NAME, "maxLoginFailures", 3));
        result.setConnectionConfig(config.createConnectionConfig());
        final var commands = new CommandFactoryFactory();
        commands.addCommand("USER", this::user);
        commands.addCommand("PASS", this::password);
        commands.addCommand("STOR", (session, ctx, request) -> transfer(session, ctx, request, true, false));
        commands.addCommand("APPE", (session, ctx, request) -> transfer(session, ctx, request, true, true));
        commands.addCommand("RETR", (session, ctx, request) -> transfer(session, ctx, request, false, false));
        commands.addCommand("SIZE", (session, ctx, request) -> metadata(session, request, false));
        commands.addCommand("MDTM", (session, ctx, request) -> metadata(session, request, true));
        commands.addCommand("DOMAIN", (session, ctx, request) -> custom(session, request));
        commands.addCommand("UMASK", (session, ctx, request) -> custom(session, request));
        commands.addCommand("SET", (session, ctx, request) -> custom(session, request));
        commands.addCommand("ALIAS", (session, ctx, request) -> custom(session, request));
        commands.addCommand("ACCT", (session, ctx, request) -> custom(session, request));
        commands.addCommand("SITE", (session, ctx, request) -> {
            if (request.getArgument() == null) {
                reply(session, 501, "SITE requires a command");
            } else {
                custom(session, new DefaultFtpRequest(request.getArgument()));
            }
        });
        commands.addCommand("CLNT", (session, ctx, request) -> {
            if (session.getUser() instanceof final NativeUser user) {
                user.fileSystem.context.session.setClientAgent(request.getArgument());
                reply(session, 200, "Client agent recorded");
            } else {
                reply(session, 530, "Not logged in");
            }
        });
        commands.addCommand("CCC", (session, ctx, request) -> reply(session, 502, "Clear control channel is disabled"));
        // MODE Z (zlib compression of the data connection) is refused, and not advertised in FEAT: lftp stops decoding
        // the compressed stream too early and silently truncates the large listings (the stream sent is valid and
        // complete), even when the listing is compressed in memory and sent at once. The files are mostly compressed
        // already (GRIB), and the clients which do not advertise MODE Z are not affected.
        for (final var entry : Map.<String, Command> of("PASV", new PASV(), "EPSV", new EPSV()).entrySet()) {
            commands.addCommand(entry.getKey(), (session, ctx, request) -> {
                entry.getValue().execute(session, ctx, request);
                tuneListeningSocket(session);
            });
        }
        final var mode = new MODE();
        commands.addCommand("MODE", (session, ctx, request) -> {
            if ("Z".equalsIgnoreCase(request.getArgument())) {
                reply(session, 504, "MODE Z is not supported, use MODE S");
            } else {
                mode.execute(session, ctx, request);
            }
        });
        final Command unsupported = (session, ctx, request) -> reply(session, 502,
                "Operation is not supported by the data service");
        commands.addCommand("STOE", unsupported);
        commands.addCommand("STOU", unsupported);
        commands.addCommand("MD5", unsupported);
        final var delegate = commands.createCommandFactory();
        registeredCommands = delegate;
        result.setCommandFactory(name -> (session, ctx, request) -> {
            var effective = name;
            if (session.getUser() instanceof final NativeUser nativeUser) {
                final var alias = nativeUser.fileSystem.context.getAlias(name);
                if (alias != null) {
                    effective = alias.toUpperCase(Locale.ROOT);
                }
            }
            if (LOG.isDebugEnabled()) {
                LOG.debug("FTP command {} from {} (session {}, user {})", describe(effective, request.getArgument()),
                        session.getRemoteAddress(), session.getSessionId(),
                        session.getUser() == null ? "-" : session.getUser().getName());
            }
            if (!allowed(session.getFtpletSession(), effective, request.getArgument())) {
                return;
            }
            final var command = delegate.getCommand(effective);
            if (command == null) {
                LOG.debug("FTP command not implemented: {}", effective);
                reply(session, 502, "Command not implemented");
            } else {
                final var fs = session.getUser() instanceof final NativeUser user ? user.fileSystem : null;
                if (fs != null) {
                    if ("REIN".equals(effective)) {
                        fs.dispose();
                        users.remove(session.getUser());
                    }
                    fs.mutation = Set.of("STOR", "APPE", "MKD", "XMKD", "DELE", "RMD", "XRMD", "RNFR", "RNTO")
                            .contains(effective) ? effective : null;
                }
                if (fs != null && LISTING_COMMANDS.contains(effective)
                        && !prefetchListing(session, fs, request.getArgument())) {
                    return;
                }
                try {
                    command.execute(session, ctx, effective.equals(name) ? request : new DefaultFtpRequest(
                            effective + (request.getArgument() == null ? "" : " " + request.getArgument())));
                } finally {
                    if (fs != null) {
                        fs.mutation = null;
                        fs.clearPrefetch();
                    }
                }
            }
        });
        result.setFtplets(new java.util.LinkedHashMap<>(Map.of("portal", new DefaultFtplet() {
            @Override
            public FtpletResult onConnect(final FtpSession session) throws FtpException {
                connections.add(session.getSessionId());
                final var address = session.getClientAddress().getAddress().getHostAddress();
                if ((maxConnections() > 0 && connections.size() > maxConnections())
                        || !LoginManagement.check(address)) {
                    LOG.info("FTP connection rejected from {} (session {}, {} open)", address, session.getSessionId(),
                            connections.size());
                    session.write(new DefaultFtpReply(421, "Connection unavailable"));
                    return FtpletResult.DISCONNECT;
                }
                LOG.debug("FTP connection from {} (session {}, {} open)", address, session.getSessionId(),
                        connections.size());
                return FtpletResult.DEFAULT;
            }

            @Override
            public FtpletResult onDisconnect(final FtpSession session) {
                connections.remove(session.getSessionId());
                LOG.debug("FTP disconnect from {} (session {}, user {}, connected {} ms, {} open)",
                        session.getClientAddress(), session.getSessionId(),
                        session.getUser() == null ? "-" : session.getUser().getName(),
                        session.getConnectionTime() == null ? 0
                                : System.currentTimeMillis() - session.getConnectionTime().getTime(),
                        connections.size());
                if (session.getUser() instanceof final NativeUser nativeUser) {
                    try {
                        nativeUser.fileSystem.dispose();
                    } finally {
                        users.remove(nativeUser);
                    }
                }
                return FtpletResult.DEFAULT;
            }
        })));
        return result;
    }

    /**
     * Checks whether the FTP server implements the given command.
     *
     * @param name
     *            the command name
     *
     * @return true, if the command is implemented
     */
    boolean isCommand(final String name) {
        final var factory = registeredCommands;
        return factory != null && factory.getCommand(name) != null;
    }

    /**
     * Lists the directory ahead of LIST/NLST/MLSD. The FTP server sends an empty listing followed by "226 Transfer
     * complete" when the backend listing fails, so a failure is reported here (451) before the data connection is used.
     *
     * @return false if the command was answered and must not be executed
     */
    private boolean prefetchListing(final FtpIoSession session, final NativeFtpFileSystem fs, final String argument) {
        final NativeFtpFileSystem.File directory;
        try {
            final var parsed = ListArgumentParser.parse(argument == null ? "" : argument);
            if (!(fs.getFile(parsed.getFile()) instanceof final NativeFtpFileSystem.File file) || !file.isDirectory()) {
                return true; // Not a directory (or invalid path): let the FTP server answer
            }
            directory = file;
        } catch (final Exception e) {
            return true;
        }
        try {
            fs.prefetch(directory);
            return true;
        } catch (final EccmdException | IOException e) {
            LOG.warn("FTP listing of {} failed (session {}, user {})", directory.getAbsolutePath(),
                    session.getSessionId(), session.getUser() == null ? "-" : session.getUser().getName(), e);
            session.resetState();
            session.getDataConnection().closeDataConnection();
            reply(session, 451, "Directory listing failed, please retry");
            return false;
        }
    }

    /** Command line for logging, with secrets (PASS, ACCT) masked. */
    private static String describe(final String command, final String argument) {
        if (argument == null) {
            return command;
        }
        if ("PASS".equals(command) || "ACCT".equals(command)
                || "SITE".equals(command) && argument.toUpperCase(Locale.ROOT).startsWith("ACCT")) {
            return command + " ****";
        }
        return command + " " + argument;
    }

    private boolean allowed(final FtpSession session, final String command, final String argument) throws FtpException {
        if (Cnf.at(NAME, "requireTls", false) && !session.isSecure()
                && ("USER".equals(command) || "PASS".equals(command))) {
            session.write(new DefaultFtpReply(534, "TLS is required before authentication"));
            return false;
        }
        if (session.isSecure() && Cnf.at(NAME, "requirePrivateData", true)) {
            if ("PROT".equals(command) && !"P".equalsIgnoreCase(argument)) {
                session.write(new DefaultFtpReply(534, "Private data protection is required"));
                return false;
            }
            if (DATA_COMMANDS.contains(command) && !session.getDataConnection().isSecure()) {
                session.write(new DefaultFtpReply(534, "Use PBSZ 0 and PROT P before data transfers"));
                return false;
            }
        }
        final var passive = Cnf.at(NAME, "passive", true)
                && (!(session.getUser() instanceof final NativeUser user) || user.fileSystem.context.passiveMode);
        if (("PASV".equals(command) || "EPSV".equals(command)) && !passive
                || ("EPSV".equals(command) || "EPRT".equals(command)) && !Cnf.at(NAME, "extended", true)
                || "REST".equals(command) && !Cnf.at(NAME, "rest", true)) {
            session.write(new DefaultFtpReply(502, "Command disabled by administrator"));
            return false;
        }
        return true;
    }

    private org.apache.ftpserver.listener.Listener listener(final int port, final boolean implicit,
            final SslConfiguration ssl) {
        final var listener = new ListenerFactory();
        listener.setServerAddress(Cnf.at(NAME, "listenAddress", "0.0.0.0"));
        listener.setPort(port);
        listener.setIdleTimeout(seconds(Cnf.at(NAME, "soTimeOut", 600000)));
        listener.setSslConfiguration(ssl);
        listener.setImplicitSsl(implicit);
        final var data = new DataConnectionConfigurationFactory();
        data.setIdleTime(seconds(Cnf.at(NAME, "dataTimeOut", 600000)));
        data.setPassivePorts(Cnf.at(NAME, "passivePorts", "0"));
        data.setPassiveAddress(Cnf.at(NAME, "passiveAddress"));
        data.setPassiveExternalAddress(
                Cnf.at(NAME, "passiveExternalAddress", Cnf.at("FTPPassiveSocket", "boundAddress")));
        data.setActiveEnabled(Cnf.at(NAME, "activeEnabled", true));
        data.setActiveIpCheck(true);
        data.setPassiveIpCheck(true);
        data.setActiveLocalAddress(Cnf.at("FTPActiveSocket", "listenAddress", Cnf.at(NAME, "listenAddress")));
        data.setActiveLocalPort(Cnf.at(NAME, "activeLocalPort", 0));
        data.setSslConfiguration(ssl);
        data.setImplicitSsl(implicit);
        listener.setDataConnectionConfiguration(data.createDataConnectionConfiguration());
        return listener.createListener();
    }

    private static int seconds(final int milliseconds) {
        return milliseconds <= 0 ? 0 : (int) ((milliseconds + 999L) / 1000);
    }

    /**
     * Gets the idle time of a session in seconds: the Data User option portal.idleTimeout (at least 10 seconds) if set,
     * the default of the server otherwise.
     *
     * @param setup
     *            the options of the user (can be null)
     * @param defaultMilliseconds
     *            the default idle time in milliseconds
     *
     * @return the idle time in seconds
     */
    static int idleSeconds(final ECtransSetup setup, final int defaultMilliseconds) {
        if (setup != null) {
            try {
                final var duration = setup.getOptionalDuration(ECtransOptions.USER_PORTAL_IDLE_TIMEOUT);
                if (duration.isPresent()) {
                    return (int) Math.max(10L, Math.min(Integer.MAX_VALUE, (duration.get().toMillis() + 999L) / 1000L));
                }
            } catch (final RuntimeException e) {
                // A wrong value must not prevent the user from logging in
                LOG.warn("Invalid portal.idleTimeout ignored, using the default: {}", e.getMessage());
            }
        }
        return seconds(defaultMilliseconds);
    }

    private SslConfiguration sslConfiguration() throws Exception {
        final var path = Cnf.at(NAME, "keyStore", Cnf.at("HttpPluginSSL", "keyStorePath",
                Cnf.at("HttpPlugin", "keyStore", Cnf.at("Security", "SSLKeyStore"))));
        final var password = Cnf.at(NAME, "keyStorePassword", Cnf.at("HttpPluginSSL", "keyStorePassword",
                Cnf.at("HttpPlugin", "keyStorePassword", Cnf.at("Security", "SSLKeyStorePassword"))));
        if (path == null || password == null) {
            throw new IOException("FTP TLS requires an existing keystore and password");
        }
        final var type = Cnf.at(NAME, "keyStoreType",
                Cnf.at("HttpPluginSSL", "keyStoreType", Cnf.at("HttpPlugin", "keyStoreType", "PKCS12")));
        if (Cnf.at(NAME, "keyStore") == null) {
            CertificateManager.ensureSelfSigned(path, password, java.net.InetAddress.getLocalHost().getHostName(),
                    type);
        }
        if (!new File(path).isFile()) {
            throw new IOException("FTP TLS requires an existing keystore and password");
        }
        final var keyPassword = Cnf.at(NAME, "keyPassword", password);
        final var ssl = new SslConfigurationFactory();
        ssl.setKeystoreFile(new File(path));
        ssl.setKeystorePassword(password);
        ssl.setKeyPassword(keyPassword);
        ssl.setKeystoreType(type);
        final var keys = java.security.KeyStore.getInstance(type);
        try (var input = java.nio.file.Files.newInputStream(java.nio.file.Path.of(path))) {
            keys.load(input, password.toCharArray());
        }
        var privateKey = false;
        final var aliases = keys.aliases();
        while (aliases.hasMoreElements()) {
            final var alias = aliases.nextElement();
            final var chain = keys.getCertificateChain(alias);
            if (keys.isKeyEntry(alias) && chain != null && chain.length > 0
                    && keys.getKey(alias, keyPassword.toCharArray()) instanceof java.security.PrivateKey) {
                privateKey = true;
            }
        }
        if (!privateKey) {
            throw new IOException("FTP TLS keystore requires a private key and certificate chain");
        }
        final var protocols = Cnf.stringListAt(NAME, "enabledProtocols", "TLSv1.3", "TLSv1.2");
        if (protocols.length == 0
                || Arrays.stream(protocols).anyMatch(value -> !Set.of("TLSv1.3", "TLSv1.2").contains(value))) {
            throw new IOException("FTP accepts only TLSv1.2 and TLSv1.3");
        }
        ssl.setSslProtocol(protocols);
        final var result = ssl.createSslConfiguration();
        result.getSSLContext();
        return result;
    }

    /**
     * Wraps the message resource so that FEAT does not advertise MODE Z (it is refused, see the MODE command).
     */
    private static MessageResource withoutModeZ(final MessageResource delegate) {
        return new MessageResource() {
            private static String strip(final String message) {
                return message == null ? null : message.replace("\n MODE Z", "");
            }

            @Override
            public List<String> getAvailableLanguages() {
                return delegate.getAvailableLanguages();
            }

            @Override
            public String getMessage(final int code, final String subId, final String language) {
                final var message = delegate.getMessage(code, subId, language);
                return code == 211 && "FEAT".equals(subId) ? strip(message) : message;
            }

            @Override
            public Map<String, String> getMessages(final String language) {
                final var messages = new java.util.LinkedHashMap<>(delegate.getMessages(language));
                messages.replaceAll((key, value) -> "211.FEAT".equals(key) ? strip(value) : value);
                return messages;
            }
        };
    }

    /** Size of the socket buffers of the session (0 for the system default). */
    private static int socketBuffer(final FtpIoSession session) {
        return session.getFileSystemView() instanceof final NativeFtpFileSystem fs
                ? Math.max(0, fs.context.socketBuffer) : 0;
    }

    private static Object field(final Object owner, final String name) throws ReflectiveOperationException {
        final var field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }

    /**
     * Sets the buffers of the listening socket of a passive connection, before the client connects: the receive buffer
     * must be set before the connection is established to be taken into account by the TCP window. The Apache FTPServer
     * does not offer any option for that, hence the access to its fields (the version is fixed).
     */
    private static void tuneListeningSocket(final FtpIoSession session) {
        final var size = socketBuffer(session);
        if (size > 0) {
            try {
                final var socket = (java.net.ServerSocket) field(session.getDataConnection(), "servSoc");
                if (socket != null && !socket.isClosed()) {
                    socket.setReceiveBufferSize(size);
                }
            } catch (final ReflectiveOperationException | IOException | RuntimeException e) {
                LOG.debug("Cannot set the buffer of the passive socket", e);
            }
        }
    }

    /** Sets the buffers of the data socket of the session, once it is connected. */
    private static void tuneDataSocket(final FtpIoSession session) {
        final var size = socketBuffer(session);
        if (size > 0) {
            try {
                final var socket = (java.net.Socket) field(session.getDataConnection(), "dataSoc");
                if (socket != null && !socket.isClosed()) {
                    socket.setSendBufferSize(size);
                    socket.setReceiveBufferSize(size);
                }
            } catch (final ReflectiveOperationException | IOException | RuntimeException e) {
                LOG.debug("Cannot set the buffers of the data socket", e);
            }
        }
    }

    private static void reply(final FtpIoSession session, final int code, final String text) {
        session.write(new DefaultFtpReply(code, text));
    }

    private void user(final FtpIoSession session, final FtpServerContext ctx, final FtpRequest request) {
        if (session.isLoggedIn()) {
            reply(session, 530, "Already authenticated");
        } else if (request.getArgument() == null || request.getArgument().length() > 256) {
            reply(session, 501, "A username is required");
        } else {
            session.setUserArgument(request.getArgument());
            reply(session, 331, "Password required");
        }
    }

    private void password(final FtpIoSession session, final FtpServerContext ctx, final FtpRequest request) {
        if (session.isLoggedIn()) {
            reply(session, 202, "Already authenticated");
            return;
        }
        if (session.getUserArgument() == null) {
            reply(session, 503, "Send USER first");
            return;
        }
        NativeUser nativeUser = null;
        try {
            final var limit = ctx.getConnectionConfig().getMaxLogins();
            if (limit > 0 && ctx.getFtpStatistics().getCurrentLoginNumber() >= limit) {
                reply(session, 421, "Maximum number of connections exceeded");
                return;
            }
            nativeUser = (NativeUser) userManager.authenticate(new Login(session, request.getArgument()));
            session.setUser(nativeUser);
            session.setUserArgument(null);
            session.setMaxIdleTime(nativeUser.getMaxIdleTime());
            session.setLogin(nativeUser.fileSystem);
            ((ServerFtpStatistics) ctx.getFtpStatistics()).setLogin(session);
            nativeUser.fileSystem.context.newEvent("login", null, false);
            var welcome = nativeUser.fileSystem.context.session.getWelcome();
            if (welcome == null || welcome.isBlank()) {
                welcome = Cnf.fileContentAt(NAME, nativeUser.fileSystem.context.browser ? "browser" : "welcome", "");
            }
            LOG.info("FTP login user={} from={} protocol={} session={}", nativeUser.fileSystem.context.user,
                    nativeUser.fileSystem.context.remoteSite, session.isSecure() ? "ftps" : "ftp",
                    session.getSessionId());
            reply(session, 230, welcome == null || welcome.isBlank() ? "User logged in" : welcome);
        } catch (final Exception e) {
            final var tooMany = TOO_MANY_CONNECTIONS.equals(e.getMessage());
            LOG.info("FTP login {} user={} from={} attempts={}", tooMany ? "refused (too many connections)" : "failed",
                    session.getUserArgument(), session.getRemoteAddress(),
                    session.getFailedLogins() + (tooMany ? 0 : 1));
            if (nativeUser != null) {
                nativeUser.fileSystem.dispose();
                users.remove(nativeUser);
            }
            if (tooMany) {
                // Not a credential problem: tell the client why, as 421 (service not available, closing the
                // control connection), and do not count it as a failed login.
                session.reinitialize();
                reply(session, 421, TOO_MANY_CONNECTIONS);
                session.closeOnFlush();
                return;
            }
            session.reinitialize();
            session.increaseFailedLogins();
            ((ServerFtpStatistics) ctx.getFtpStatistics()).setLoginFail(session);
            reply(session, 530, "Authentication failed");
            if (session.getFailedLogins() >= ctx.getConnectionConfig().getMaxLoginFailures()
                    && ctx.getConnectionConfig().getMaxLoginFailures() > 0) {
                session.closeOnFlush();
            }
            LOG.debug("FTP authentication rejected", e);
        }
    }

    private void custom(final FtpIoSession session, final FtpRequest request) {
        if (!(session.getUser() instanceof final NativeUser nativeUser)) {
            reply(session, 530, "Not logged in");
            return;
        }
        final var parameter = request.getArgument() == null ? "" : request.getArgument();
        if ("SET".equals(request.getCommand()) && parameter.toLowerCase(Locale.ROOT).startsWith("buffer=")) {
            try {
                final var size = Integer.parseInt(parameter.substring(7));
                if (size < 1 || size > 1048576) {
                    throw new NumberFormatException();
                }
            } catch (final NumberFormatException e) {
                reply(session, 501, "Buffer must be between 1 and 1048576 bytes");
                return;
            }
        }
        final Consumer<CurrentContext> action = switch (request.getCommand().toUpperCase(Locale.ROOT)) {
        case "DOMAIN" -> current -> new DOMAIN(current, parameter);
        case "UMASK" -> current -> new UMASK(current, parameter);
        case "ALIAS" -> current -> new ALIAS(current, parameter);
        case "ACCT" -> current -> new ACCT(current, parameter);
        case "SET" -> current -> new SET(current, parameter);
        default -> null;
        };
        if (action == null) {
            reply(session, 502, "SITE operation not supported");
            return;
        }
        for (final var line : NativeFtpFileSystem.invoke(nativeUser.fileSystem.context, action).split("\\r?\\n")) {
            if (line.matches("\\d{3}[ -].*")) {
                reply(session, Integer.parseInt(line.substring(0, 3)), line.substring(4));
            }
        }
    }

    private void metadata(final FtpIoSession session, final FtpRequest request, final boolean modified) {
        try {
            if (request.getArgument() == null) {
                reply(session, 501, "A path is required");
                return;
            }
            final var file = (NativeFtpFileSystem.File) session.getFileSystemView().getFile(request.getArgument());
            final var nativeSession = ((NativeUser) session.getUser()).fileSystem.context.session;
            final var value = modified
                    ? java.time.format.DateTimeFormatter.ofPattern("yyyyMMddHHmmss").withZone(java.time.ZoneOffset.UTC)
                            .format(java.time.Instant.ofEpochMilli(nativeSession.getFileLastModified(file.backend)))
                    : Long.toString(nativeSession.getFileSize(file.backend));
            reply(session, 213, value);
        } catch (final Exception e) {
            final var user = session.getUser() instanceof final NativeUser nativeUser
                    ? nativeUser.fileSystem.context.user : null;
            if (e instanceof java.io.FileNotFoundException) {
                // A normal probe of a file which is not there (yet)
                LOG.debug("FTP {} of {}: not found for user {}", modified ? "MDTM" : "SIZE", request.getArgument(),
                        user);
            } else {
                LOG.warn("FTP {} of {} failed for user {}", modified ? "MDTM" : "SIZE", request.getArgument(), user, e);
            }
            reply(session, 550, "File metadata is unavailable");
        }
    }

    private void transfer(final FtpIoSession session, final FtpServerContext ctx, final FtpRequest request,
            final boolean upload, final boolean append) {
        InputStream input = null;
        OutputStream output = null;
        try {
            if (request.getArgument() == null) {
                reply(session, 501, "A path is required");
                return;
            }
            if (session.getDataConnection().getInetAddress() == null) {
                reply(session, 503, "PORT, EPRT, PASV or EPSV must be issued first");
                return;
            }
            final var fs = (NativeFtpFileSystem) session.getFileSystemView();
            final var file = (NativeFtpFileSystem.File) fs.getFile(request.getArgument());
            if (upload ? !file.isWritable() || !fs.context.session.hasPermission("put")
                    : !file.isFile() || !file.isReadable()) {
                reply(session, 550, "File operation is unavailable");
                return;
            }
            var offset = session.getFileOffset();
            if (append && file.doesExist()) {
                offset = fs.context.session.getFileSize(file.backend);
            }
            final var expected = upload ? -1 : fs.context.session.getFileSize(file.backend) - offset;
            if (offset < 0 || !upload && expected < 0) {
                reply(session, 550, "Invalid restart offset");
                return;
            }
            reply(session, 150, "Opening data connection");
            final org.apache.ftpserver.ftplet.DataConnection data;
            try {
                data = session.getDataConnection().openConnection();
                tuneDataSocket(session);
            } catch (final Exception e) {
                reply(session, 425, "Cannot open data connection");
                return;
            }
            final long bytes;
            if (upload) {
                output = file.createOutputStream(offset);
                final var ftpSession = session.getFtpletSession();
                final var dataType = ftpSession.getDataType();
                bytes = data.transferFromClient(ftpSession, output);
                fs.finishUpload(output, bytes, dataType);
            } else {
                input = file.createInputStream(offset);
                bytes = data.transferToClient(session.getFtpletSession(), input);
                if (fs.transferredBytes() != expected) {
                    throw new IOException("Incorrect backend file size");
                }
            }
            fs.completeTransfers();
            if (upload) {
                output.close();
                output = null;
                ((ServerFtpStatistics) ctx.getFtpStatistics()).setUpload(session, file, bytes);
            } else {
                input.close();
                input = null;
                ((ServerFtpStatistics) ctx.getFtpStatistics()).setDownload(session, file, bytes);
            }
            LOG.debug("FTP {} {} complete: {} bytes, offset {}, type {}, user {}, session {}",
                    upload ? "upload" : "download", request.getArgument(), bytes, offset,
                    session.getFtpletSession().getDataType(), fs.context.user, session.getSessionId());
            reply(session, 226, "Transfer complete");
        } catch (final Exception e) {
            LOG.debug("FTP transfer {} {} did not complete (session {})", upload ? "upload" : "download",
                    request.getArgument(), session.getSessionId(), e);
            reply(session, 426, "Transfer aborted or backend operation failed");
        } finally {
            try {
                if (input != null) {
                    input.close();
                }
                if (output != null) {
                    output.close();
                }
            } catch (final IOException e) {
                LOG.debug("Closing failed FTP transfer", e);
            }
            session.resetState();
            session.getDataConnection().closeDataConnection();
        }
    }

    private static final class Login implements Authentication {
        final FtpIoSession session;
        final String password;

        Login(final FtpIoSession session, final String password) {
            this.session = session;
            this.password = password;
        }
    }

    private static final class NativeUser extends BaseUser {
        final NativeFtpFileSystem fileSystem;
        final FtpIoSession control;

        NativeUser(final NativeFtpFileSystem fileSystem, final FtpIoSession control, final int idleTime) {
            this.fileSystem = fileSystem;
            this.control = control;
            setName(fileSystem.context.user);
            setEnabled(true);
            setHomeDirectory("/");
            setMaxIdleTime(idleTime);
        }
    }

    private final class NativeUsers implements UserManager {
        @Override
        public User authenticate(final Authentication authentication) throws AuthenticationFailedException {
            if (!(authentication instanceof final Login login)) {
                throw new AuthenticationFailedException("Native connection authentication required");
            }
            final var io = login.session;
            final var epoch = generation.get();
            if (!nativeAvailable) {
                throw new AuthenticationFailedException("Native authentication unavailable");
            }
            final var current = new CurrentContext(FtpPlugin.this);
            current.authName = io.getUserArgument();
            current.remoteIP = ((java.net.InetSocketAddress) io.getRemoteAddress()).getAddress();
            current.remoteSite = current.remoteIP.getHostAddress();
            var username = current.authName;
            String domain = null;
            var separator = username.indexOf('@');
            if (separator < 1) {
                separator = username.indexOf('-');
            }
            if (separator > 0) {
                domain = username.substring(separator + 1);
                username = username.substring(0, separator);
            }
            final var protocol = io.isSecure() ? "ftps" : "ftp";
            try {
                final var restrict = Cnf.at(NAME, "restrict." + username);
                if (restrict != null && !current.remoteSite.startsWith(restrict)) {
                    throw new IOException("Source address rejected");
                }
                final var provider = NativeAuthenticationProvider.getInstance();
                final Closeable close = () -> io.closeNow();
                current.session = provider.supportTickets() && !provider.isPassword(username, login.password)
                        ? provider.getUserSession(current.remoteSite, login.password, protocol, close)
                        : provider.getUserSession(current.remoteSite, username, login.password, protocol, close);
                current.user = current.session.getUser();
                final var setup = current.session.getECtransSetup();
                if (setup != null) {
                    final var disabled = setup.getString(ECtransOptions.USER_PORTAL_DISABLED_PROTOCOLS);
                    if (disabled != null && Arrays.stream(disabled.split(",")).map(String::trim)
                            .anyMatch(value -> value.equalsIgnoreCase("ftp") || value.equalsIgnoreCase(protocol))) {
                        throw new IOException("Protocol disabled");
                    }
                }
                if (!DOMAIN.setDomain(current, domain == null || domain.isEmpty() || ".".equals(domain)
                        ? current.session.getDefaultDomain() : domain)) {
                    throw new IOException("Invalid domain");
                }
                final var nativeUser = new NativeUser(new NativeFtpFileSystem(current, protocol), io,
                        idleSeconds(setup, Cnf.at(NAME, "soTimeOut", 600000)));
                synchronized (users) {
                    if (!nativeAvailable || epoch != generation.get()) {
                        throw new IOException("Native session was reset during authentication");
                    }
                    users.add(nativeUser);
                }
                return nativeUser;
            } catch (final Exception e) {
                LOG.debug("FTP authentication failed for {} from {}: {}", current.authName, current.remoteSite,
                        e.toString());
                if (current.session != null) {
                    current.session.close(true);
                }
                throw new AuthenticationFailedException(
                        refusedForConnections(e) ? TOO_MANY_CONNECTIONS : "Authentication failed");
            }
        }

        /** Tells if the Master refused the login because the user has too many connections. */
        private boolean refusedForConnections(final Throwable failure) {
            for (var cause = failure; cause != null; cause = cause.getCause() == cause ? null : cause.getCause()) {
                if (cause.getMessage() != null && cause.getMessage().contains(TOO_MANY_CONNECTIONS)) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public User getUserByName(final String username) {
            return null;
        }

        @Override
        public String[] getAllUserNames() {
            return new String[0];
        }

        @Override
        public boolean doesExist(final String username) {
            return false;
        }

        @Override
        public void delete(final String username) throws FtpException {
            throw new FtpException("Manage accounts through the application");
        }

        @Override
        public void save(final User user) throws FtpException {
            throw new FtpException("Manage accounts through the application");
        }

        @Override
        public String getAdminName() {
            return null;
        }

        @Override
        public boolean isAdmin(final String username) {
            return false;
        }
    }
}
