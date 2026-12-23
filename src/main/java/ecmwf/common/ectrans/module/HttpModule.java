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

package ecmwf.common.ectrans.module;

/**
 * ECMWF Product Data Store (OpenECPDS) Project
 *
 * @author Laurent Gougeon - syi@ecmwf.int, ECMWF.
 * @version 6.7.7
 * @since 2024-07-01
 */

import static ecmwf.common.ectrans.ECtransOptions.HOST_ECTRANS_SOCKET_STATISTICS;
import static ecmwf.common.ectrans.ECtransOptions.HOST_ECTRANS_SO_MAX_PACING_RATE;
import static ecmwf.common.ectrans.ECtransOptions.HOST_ECTRANS_TCP_CONGESTION_CONTROL;
import static ecmwf.common.ectrans.ECtransOptions.HOST_ECTRANS_TCP_KEEP_ALIVE;
import static ecmwf.common.ectrans.ECtransOptions.HOST_ECTRANS_TCP_KEEP_ALIVE_INTERVAL;
import static ecmwf.common.ectrans.ECtransOptions.HOST_ECTRANS_TCP_KEEP_ALIVE_PROBES;
import static ecmwf.common.ectrans.ECtransOptions.HOST_ECTRANS_TCP_KEEP_ALIVE_TIME;
import static ecmwf.common.ectrans.ECtransOptions.HOST_ECTRANS_TCP_LINGER_ENABLE;
import static ecmwf.common.ectrans.ECtransOptions.HOST_ECTRANS_TCP_LINGER_TIME;
import static ecmwf.common.ectrans.ECtransOptions.HOST_ECTRANS_TCP_MAX_SEGMENT;
import static ecmwf.common.ectrans.ECtransOptions.HOST_ECTRANS_TCP_NO_DELAY;
import static ecmwf.common.ectrans.ECtransOptions.HOST_ECTRANS_TCP_QUICK_ACK;
import static ecmwf.common.ectrans.ECtransOptions.HOST_ECTRANS_TCP_TIME_STAMP;
import static ecmwf.common.ectrans.ECtransOptions.HOST_ECTRANS_TCP_USER_TIMEOUT;
import static ecmwf.common.ectrans.ECtransOptions.HOST_ECTRANS_TCP_WINDOW_CLAMP;
import static ecmwf.common.ectrans.ECtransOptions.HOST_ECTRANS_TRACE;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_ALLOW_CIRCULAR_REDIRECTS;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_ALLOW_CROSS_AUTHORITY_AUTH_REDIRECT;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_ATTRIBUTE;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_AUTHCACHE;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_AUTHHEADER;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_CREDENTIALS;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_DODIR;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_URL_IS_FILE;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_URL_IS_FILE_NAME;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_ENABLE_CONTENT_COMPRESSION;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_ENCODE_URL;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_FAIL_ON_EMPTY_SYMLINK;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_FILENAME_ATTRIBUTE;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_FTPGROUP;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_FTPUSER;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_FTP_LIKE;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_HAS_PARAMETERS;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_HEADERS;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_IS_SYMLINK;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_HONOR_RETRY_AFTER;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_LIST_MAX_DIRS;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_LIST_MAX_FILES;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_LIST_MAX_THREADS;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_LIST_MAX_WAITING;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_LIST_RECURSIVE;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_MAX_REDIRECTS;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_MAX_RETRY_AFTER;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_MIN_REQUEST_INTERVAL;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_MAX_SIZE;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_PARSER;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_PARSER_OPTIONS;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_MQTT_ADD_PAYLOAD;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_MQTT_ALTERNATIVE_NAME;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_MQTT_AWAIT;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_MQTT_BODY;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_MQTT_CLEAN_START;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_MQTT_CONNECTION_TIMEOUT;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_MQTT_HREF;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_MQTT_KEEP_ALIVE_INTERVAL;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_MQTT_MAX_FILES;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_MQTT_MODE;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_MQTT_PERSISTENCE;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_MQTT_PERSISTENCE_DIRECTORY;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_MQTT_PERSISTENCE_MODE;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_MQTT_PORT;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_MQTT_PROFILE;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_MQTT_QOS;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_MQTT_SCHEME;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_MQTT_SESSION_EXPIRY_INTERVAL;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_MQTT_SIZE;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_MQTT_SUBSCRIBER_ID;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_MQTT_TIME;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_MQTT_URL;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_MULTIPART_MODE;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_PORT;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_PROTOCOL;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_PROXY;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_RATE_LIMIT_BACKOFF;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_RATE_LIMIT_RETRY_COUNT;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_SCHEME;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_SELECT;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_SSL_VALIDATION;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_STRICT;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_SUPPORTED_PROTOCOLS;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_TOKEN_EXPIRY;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_TOKEN_FUNCTION;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_TOKEN_HEADER;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_TOKEN_LOOKAHEAD;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_TOKEN_VALUE;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_UPLOAD_END_POINT;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_URLDIR;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_USE_HEAD;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_USE_MULTIPART;
import static ecmwf.common.ectrans.ECtransOptions.HOST_HTTP_USE_POST;
import static ecmwf.common.text.Util.isEmpty;
import static ecmwf.common.text.Util.isNotEmpty;

import java.io.BufferedReader;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.FilterInputStream;
import java.io.StringReader;
import java.io.UnsupportedEncodingException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.StringTokenizer;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import javax.net.ssl.HostnameVerifier;

import org.apache.hc.client5.http.ConnectionKeepAliveStrategy;
import org.apache.hc.client5.http.auth.AuthCache;
import org.apache.hc.client5.http.auth.AuthScope;
import org.apache.hc.client5.http.auth.UsernamePasswordCredentials;
import org.apache.hc.client5.http.classic.methods.HttpDelete;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.classic.methods.HttpHead;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.classic.methods.HttpPut;
import org.apache.hc.client5.http.classic.methods.HttpUriRequestBase;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.cookie.BasicCookieStore;
import org.apache.hc.client5.http.cookie.CookieStore;
import org.apache.hc.client5.http.entity.mime.HttpMultipartMode;
import org.apache.hc.client5.http.entity.mime.MultipartEntityBuilder;
import org.apache.hc.client5.http.impl.DefaultRedirectStrategy;
import org.apache.hc.client5.http.impl.auth.BasicAuthCache;
import org.apache.hc.client5.http.impl.auth.BasicCredentialsProvider;
import org.apache.hc.client5.http.impl.auth.BasicScheme;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.CloseableHttpResponse;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManager;
import org.apache.hc.client5.http.protocol.HttpClientContext;
import org.apache.hc.client5.http.socket.ConnectionSocketFactory;
import org.apache.hc.client5.http.socket.PlainConnectionSocketFactory;
import org.apache.hc.client5.http.ssl.NoopHostnameVerifier;
import org.apache.hc.client5.http.ssl.SSLConnectionSocketFactory;
import org.apache.hc.client5.http.utils.DateUtils;
import org.apache.hc.core5.http.ClassicHttpResponse;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.Header;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.http.HttpHeaders;
import org.apache.hc.core5.http.HttpHost;
import org.apache.hc.core5.http.HttpRequest;
import org.apache.hc.core5.http.ParseException;
import org.apache.hc.core5.http.config.RegistryBuilder;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.apache.hc.core5.http.io.entity.InputStreamEntity;
import org.apache.hc.core5.http.message.BasicHeader;
import org.apache.hc.core5.http.message.BasicHeaderElementIterator;
import org.apache.hc.core5.http.protocol.HttpContext;
import org.apache.hc.core5.io.CloseMode;
import org.apache.hc.core5.util.TimeValue;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.eclipse.paho.mqttv5.client.IMqttToken;
import org.eclipse.paho.mqttv5.client.MqttCallback;
import org.eclipse.paho.mqttv5.client.MqttClient;
import org.eclipse.paho.mqttv5.client.MqttConnectionOptions;
import org.eclipse.paho.mqttv5.client.MqttDisconnectResponse;
import org.eclipse.paho.mqttv5.client.persist.MemoryPersistence;
import org.eclipse.paho.mqttv5.client.persist.MqttDefaultFilePersistence;
import org.eclipse.paho.mqttv5.common.MqttException;
import org.eclipse.paho.mqttv5.common.MqttMessage;
import org.eclipse.paho.mqttv5.common.packet.MqttProperties;
import org.jsoup.Jsoup;
import org.jsoup.internal.StringUtil;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.jsoup.select.NodeTraversor;
import org.jsoup.select.NodeVisitor;

import ecmwf.common.ectrans.ECtransOptions;
import ecmwf.common.ectrans.DeliveryTrace;
import ecmwf.common.ectrans.ECtransSetup;
import ecmwf.common.ectrans.HttpTraceHandler;
import ecmwf.common.ectrans.RangeNotSupportedException;
import ecmwf.common.ectrans.TransferModule;
import ecmwf.common.ectrans.notification.AcquisitionListing;
import ecmwf.common.ectrans.notification.AcquisitionNotification;
import ecmwf.common.ectrans.notification.AvisoDiscovery;
import ecmwf.common.ectrans.notification.NotificationProfiles;
import ecmwf.common.parser.core.ParserConfig;
import ecmwf.common.parser.core.RemoteListingEngine;
import ecmwf.common.rmi.ClientSocketFactory;
import ecmwf.common.rmi.ClientSocketStatistics;
import ecmwf.common.rmi.SSLClientSocketFactory;
import ecmwf.common.rmi.SocketConfig;
import ecmwf.common.technical.ByteSize;
import ecmwf.common.technical.ExecutorManager;
import ecmwf.common.technical.ExecutorRunnable;
import ecmwf.common.technical.PipedInputStream;
import ecmwf.common.technical.PipedOutputStream;
import org.graalvm.polyglot.proxy.ProxyExecutable;
import org.graalvm.polyglot.proxy.ProxyObject;
import ecmwf.common.technical.ScriptManager;
import ecmwf.common.technical.StreamPlugThread;
import ecmwf.common.text.Format;
import ecmwf.common.version.Version;

/**
 * The Class HttpModule.
 */
public final class HttpModule extends TransferModule {
    private boolean rotatingCredential;
    private volatile boolean rotationClosed;

    @Override
    public java.util.Optional<ecmwf.common.ectrans.PasswordRotation> passwordRotation() {
        return java.util.Optional
                .of(new ecmwf.common.ectrans.FileCredentialRotation<HttpModule>("http", HttpModule::new,
                        java.util.Set.of(ecmwf.common.ectrans.FileCredentialRotation.STANDARD_METHOD), java.util.Set
                                .of("http.port", "http.scheme", "http.useHead", "http.sslValidation", "http.strict"),
                        java.util.Set.of("authentication")) {
                    @Override
                    protected void validate(final ResourceEndpoint endpoint) {
                        if (!java.util.Set.of("basic", "bearer")
                                .contains(endpoint.options().getOrDefault("authentication", "basic"))) {
                            throw new IllegalArgumentException("Invalid approved authentication");
                        }
                    }

                    @Override
                    protected void connect(final HttpModule module, final ResourceEndpoint endpoint,
                            final String directory, final String credential) throws IOException {
                        final var setup = setup();
                        setup.set(HOST_HTTP_PORT, endpoint.port());
                        setup.set(HOST_HTTP_SCHEME, "https");
                        setup.set(HOST_HTTP_SSL_VALIDATION, true);
                        setup.set(HOST_HTTP_STRICT, true);
                        setup.set(HOST_HTTP_AUTHHEADER, false);
                        final var bearer = "bearer".equals(endpoint.options().get("authentication"));
                        setup.set(HOST_HTTP_AUTHHEADER, !bearer);
                        if (bearer && !credential.matches("[\\x21-\\x7e]+")) {
                            throw new IOException("Invalid bearer credential");
                        }
                        setup.set(HOST_HTTP_CREDENTIALS, !bearer);
                        setup.set(HOST_HTTP_AUTHCACHE, false);
                        setup.set(HOST_HTTP_USE_HEAD, true);
                        module.connect(endpoint.host(), endpoint.login(), credential, setup, true);
                        if (bearer) {
                            module.headersList.put("Authorization", "Bearer " + credential);
                        }
                    }
                });
    }

    @Override
    public boolean isSessionClosureConfirmed() {
        return rotationClosed;
    }

    /** The Constant _log. */
    private static final Logger _log = LogManager.getLogger(HttpModule.class);

    /** The listingEngine. */
    private static RemoteListingEngine listingEngine = new RemoteListingEngine();

    /** The currentStatus. */
    private String currentStatus = "INIT";

    /** The in. */
    private InputStream httpInput;

    /** The scheme. */
    private String scheme = "http";

    /** The host. */
    private String host = null;

    /** The username. */
    private String username = null;

    /** The password. */
    private String password = null;

    /** The httpClient. */
    private CloseableHttpClient httpClient = null;

    /** What happened during this attempt, published to the Mover for the failed attempts. */
    private volatile DeliveryTrace deliveryTrace;

    /** The currentSetup. */
    private ECtransSetup currentSetup = null;

    /** The targetHttpHost. */
    private HttpHost targetHttpHost = null;

    /** The authCache. */
    private AuthCache authCache = null;

    /** The poolManager. */
    private PoolingHttpClientConnectionManager poolManager = null;

    /** The headers list. */
    private final Map<String, String> headersList = new ConcurrentHashMap<>();

    /** The closed. */
    private final AtomicBoolean closed = new AtomicBoolean(false);

    /**
     * Reservation clock for {@link #HOST_HTTP_MIN_REQUEST_INTERVAL} pacing: each request atomically reserves the next
     * available send slot so that, across all threads sharing this module instance (e.g. concurrent listing), no two
     * requests start less than the configured interval apart.
     */
    private final AtomicLong nextRequestSlotMillis = new AtomicLong(0);

    /** The socket factory. */
    private ClientSocketFactory socketFactory = null;

    /** The ssl socket factory. */
    private SSLClientSocketFactory sslSocketFactory = null;

    /** Tracks the IP address of the most recently connected HTTPS socket (see {@link #getConnectedRemoteAddress()}). */
    private TrackingSslConnectionSocketFactory trackingSslConnectionSocketFactory = null;

    /**
     * Tracks the IP address of the most recently connected plain (HTTP) socket, see
     * {@link #getConnectedRemoteAddress()}.
     */
    private ConfigConnectionSocketFactory httpConnectionSocketFactory = null;

    /** The mqtt subscriber. */
    private MqttClient mqttSubscriber = null;

    /** The executor manager. */
    private ExecutorManager<ListThread> manager = null;

    /** The cookie store. */
    private CookieStore cookieStore = null;

    /**
     * Per-host locks used to serialise token refresh within a single JVM. Keyed by the host identifier (the name part
     * of the location string, i.e. the MSUser/Host name). Across JVMs the existing optimistic LASTUPDATE mechanism in
     * MasterServer.updateData() is sufficient.
     */
    private static final ConcurrentHashMap<String, Object> _tokenLocks = new ConcurrentHashMap<>();

    /**
     * Gets the status.
     *
     * @return the status
     */
    @Override
    public String getStatus() {
        return currentStatus;
    }

    /**
     * Gets the port.
     *
     * @param setup
     *            the setup
     *
     * @return the port
     */
    @Override
    public int getPort(final ECtransSetup setup) {
        return setup.getInteger(HOST_HTTP_PORT);
    }

    /**
     * Update socket statistics.
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public void updateSocketStatistics() throws IOException {
        if (socketFactory != null) {
            socketFactory.updateStatistics();
        }
        if (sslSocketFactory != null) {
            sslSocketFactory.updateStatistics();
        }
    }

    /**
     * Connect.
     *
     * @param location
     *            the location
     * @param setup
     *            the setup
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public void connect(final String location, final ECtransSetup setup) throws IOException {
        // The location is: user:password@host/dir
        currentSetup = setup;
        setStatus("CONNECT");
        int pos;
        if ((pos = location.lastIndexOf("@")) == -1) {
            throw new IOException("Malformed URL ('@' not found)");
        }
        host = location.substring(pos + 1);
        username = location.substring(0, pos);
        if ((pos = username.indexOf(":")) == -1) {
            throw new IOException("Malformed URL (':' not found)");
        }
        password = username.substring(pos + 1);
        username = username.substring(0, pos);
        if ((pos = host.indexOf("/")) != -1) {
            // Ignore dir (not used)
            host = host.substring(0, pos);
        }
        connect(host, username, password, setup, false);
    }

    private void connect(final String endpointHost, final String username, final String password,
            final ECtransSetup setup, final boolean rotation) throws IOException {
        currentSetup = setup;
        this.host = endpointHost;
        this.username = username;
        this.password = password;
        rotatingCredential = rotation;
        rotationClosed = false;
        setStatus("CONNECT");
        // Add the minimum required headers!
        headersList.put("User-Agent", "ecpds/" + Version.getFullVersion());
        headersList.put("Accept", "*/*");
        // And the ones in the configuration (possibly overwriting User-Agent & Accept)
        final var headers = new BufferedReader(new StringReader(getSetup().getString(HOST_HTTP_HEADERS)));
        String line;
        while ((line = headers.readLine()) != null) {
            final var index = line.indexOf(":");
            if (index != -1) {
                headersList.put(line.substring(0, index).trim(), line.substring(index + 1).trim());
            }
        }
        final var port = getPort(getSetup());
        scheme = getSetup().getString(HOST_HTTP_SCHEME);
        _log.debug("Connection on {}://{}:{}{}", scheme, host, port, isNotEmpty(username) ? " (" + username + ")" : "");
        var connected = false;
        setAttribute("remote.hostName", host);
        targetHttpHost = new HttpHost(scheme, host, port);
        if (_log.isDebugEnabled()) {
            _log.debug("Target host URI: {}", targetHttpHost.toURI());
        }
        final var builder = HttpClients.custom();
        final var trace = new DeliveryTrace("http", rotatingCredential ? DeliveryTrace.Mode.OFF
                : DeliveryTrace.Mode.of(setup.getString(HOST_ECTRANS_TRACE)));
        deliveryTrace = trace;
        if (trace.getMode() != DeliveryTrace.Mode.OFF) {
            setAttribute(trace);
            trace.line("connect " + scheme + "://" + host + ":" + port);
            HttpTraceHandler.install(builder, trace);
        }
        // ----- Redirects (built-in) -----
        final var requestConfig = RequestConfig.custom().setRedirectsEnabled(!rotatingCredential)
                .setCircularRedirectsAllowed(getSetup().getBoolean(HOST_HTTP_ALLOW_CIRCULAR_REDIRECTS))
                .setMaxRedirects(getSetup().getInteger(HOST_HTTP_MAX_REDIRECTS)).build();
        builder.setDefaultRequestConfig(requestConfig);
        if (getSetup().getBoolean(HOST_HTTP_ALLOW_CROSS_AUTHORITY_AUTH_REDIRECT)) {
            builder.setRedirectStrategy(new CrossAuthorityRedirectStrategy());
        }
        // ----- Cookie store (persist across redirects/requests) -----
        cookieStore = new BasicCookieStore();
        builder.setDefaultCookieStore(cookieStore);
        if (!getSetup().getBoolean(HOST_HTTP_ENABLE_CONTENT_COMPRESSION)
                || getSetup().getBoolean(ECtransOptions.HOST_HTTP_GRIB_INDEX_MODE)) {
            _log.debug("Disable on-the-fly content compression");
            builder.disableContentCompression();
        }
        final var proxy = getSetup().getOptions(HOST_HTTP_PROXY);
        if (!proxy.isEmpty()) {
            final var proxyHost = proxy.get("host", null);
            if (proxyHost != null) {
                final var proxyProtocol = proxy.get("protocol", "http");
                final var proxyPort = proxy.get("port", 8080);
                final var host = new HttpHost(proxyProtocol, proxyHost, proxyPort);
                _log.debug("Using proxy: {}://{}:{}", proxyProtocol, proxyHost, proxyPort);
                builder.setProxy(host);
            }
        }
        final ClientSocketStatistics statistics;
        if (setup.getBoolean(HOST_ECTRANS_SOCKET_STATISTICS) && getAttribute("connectOptions") != null) {
            _log.debug("Activating Socket Statistics");
            statistics = new ClientSocketStatistics();
            setAttribute(statistics);
        } else {
            statistics = null;
        }
        final var socketConfig = new SocketConfig(statistics, "HTTPSocketConfig", getDebug());
        setup.setBooleanIfPresent(HOST_ECTRANS_TCP_NO_DELAY, socketConfig::setTcpNoDelay);
        setup.setBooleanIfPresent(HOST_ECTRANS_TCP_KEEP_ALIVE, socketConfig::setKeepAlive);
        setup.setBooleanIfPresent(HOST_ECTRANS_TCP_TIME_STAMP, socketConfig::setTCPTimeStamp);
        setup.setBooleanIfPresent(HOST_ECTRANS_TCP_QUICK_ACK, socketConfig::setTCPQuickAck);
        setup.setStringIfPresent(HOST_ECTRANS_TCP_CONGESTION_CONTROL, socketConfig::setTCPCongestion);
        setup.setByteSizeIfPresent(HOST_ECTRANS_SO_MAX_PACING_RATE, socketConfig::setSOMaxPacingRate);
        setup.setIntegerIfPresent(HOST_ECTRANS_TCP_MAX_SEGMENT, socketConfig::setTCPMaxSegment);
        setup.setIntegerIfPresent(HOST_ECTRANS_TCP_WINDOW_CLAMP, socketConfig::setTCPWindowClamp);
        setup.setIntegerIfPresent(HOST_ECTRANS_TCP_KEEP_ALIVE_TIME, socketConfig::setTCPKeepAliveTime);
        setup.setIntegerIfPresent(HOST_ECTRANS_TCP_KEEP_ALIVE_INTERVAL, socketConfig::setTCPKeepAliveInterval);
        setup.setIntegerIfPresent(HOST_ECTRANS_TCP_KEEP_ALIVE_PROBES, socketConfig::setTCPKeepAliveProbes);
        setup.setIntegerIfPresent(HOST_ECTRANS_TCP_USER_TIMEOUT, socketConfig::setTCPUserTimeout);
        setup.setBooleanIfPresent(HOST_ECTRANS_TCP_LINGER_ENABLE, enable -> setup
                .setIntegerIfPresent(HOST_ECTRANS_TCP_LINGER_TIME, time -> socketConfig.setTCPLinger(enable, time)));
        try {
            _log.debug("Setting Pool Manager");
            socketFactory = new ClientSocketFactory(socketConfig);
            var validateCertificate = getSetup().getBoolean(HOST_HTTP_SSL_VALIDATION);
            var verifyHostname = getSetup().getBoolean(HOST_HTTP_STRICT);
            if (getSetup().getBoolean(ECtransOptions.HOST_HTTP_AVISO_MODE)) {
                validateCertificate = getAvisoTlsOption(HOST_HTTP_SSL_VALIDATION);
                verifyHostname = getAvisoTlsOption(HOST_HTTP_STRICT);
                if (!verifyHostname)
                    _log.warn("TLS hostname verification is disabled for Aviso acquisition (http.strict=no)");
            }
            sslSocketFactory = socketConfig.getSSLSocketFactory(getSetup().getString(HOST_HTTP_PROTOCOL),
                    validateCertificate);
            httpConnectionSocketFactory = new ConfigConnectionSocketFactory(socketFactory);
            trackingSslConnectionSocketFactory = new TrackingSslConnectionSocketFactory(sslSocketFactory,
                    getSetup().getStringList(HOST_HTTP_SUPPORTED_PROTOCOLS).toArray(new String[0]), null,
                    !verifyHostname ? new NoopHostnameVerifier() : null);
            poolManager = new PoolingHttpClientConnectionManager(
                    RegistryBuilder.<ConnectionSocketFactory> create().register("http", httpConnectionSocketFactory)
                            .register("https", trackingSslConnectionSocketFactory).build());
            final int maxTotal = getSetup().getInteger(HOST_HTTP_LIST_MAX_THREADS);
            poolManager.setDefaultMaxPerRoute(maxTotal);
            poolManager.setMaxTotal(maxTotal);
            builder.setConnectionManager(poolManager);
            builder.setKeepAliveStrategy(_keepAliveStrategy);
            if (!username.isEmpty()) {
                if (getSetup().getBoolean(HOST_HTTP_AUTHHEADER)) {
                    final var auth = username + ":" + password;
                    final var encodedAuth = Base64.getEncoder().encodeToString(
                            auth.getBytes(rotatingCredential ? StandardCharsets.UTF_8 : StandardCharsets.US_ASCII));
                    headersList.put(HttpHeaders.AUTHORIZATION, "Basic " + encodedAuth);
                } else // Doing authentication with user/password
                if (getSetup().getBoolean(HOST_HTTP_CREDENTIALS)) {
                    final var credsProvider = new BasicCredentialsProvider();
                    credsProvider.setCredentials(new AuthScope(null, -1),
                            new UsernamePasswordCredentials(username, password.toCharArray()));
                    builder.setDefaultCredentialsProvider(credsProvider);
                    if (getSetup().getBoolean(HOST_HTTP_AUTHCACHE)) {
                        authCache = new BasicAuthCache();
                        final var basicAuth = new BasicScheme();
                        authCache.put(targetHttpHost, basicAuth);
                    }
                }
            }
            // If a token-refresh function is defined in the script, check whether the cached token needs renewal.
            // Called here (after Basic Auth handling) so the token header always takes precedence.
            _refreshTokenIfNeeded(setup);
            // Default headers at client level (so we don't set them on each request)
            final var defaults = new ArrayList<Header>(headersList.size());
            for (final var e : headersList.entrySet()) {
                if (getSetup().getBoolean(ECtransOptions.HOST_HTTP_GRIB_INDEX_MODE)
                        && "Range".equalsIgnoreCase(e.getKey())) {
                    continue;
                }
                defaults.add(new BasicHeader(e.getKey(), e.getValue()));
            }
            builder.setDefaultHeaders(defaults);
            httpClient = builder.build();
            connected = true;
        } catch (final Exception e) {
            trace.line("connect failed: " + DeliveryTrace.describe(e));
            _log.error("Connection failed to host {}:{}", host, port, e);
            final var message = e.getMessage();
            throw new IOException(isNotEmpty(message) ? message : "connection failed to host " + host + ":" + port);
        } finally {
            if (!connected) {
                setStatus("ERROR");
                if (httpClient != null) {
                    try {
                        httpClient.close();
                    } catch (final Throwable ignored) {
                        // Ignore exception!
                    }
                }
            }
        }
    }

    private boolean getAvisoTlsOption(final ECtransOptions option) throws IOException {
        final var value = getSetup().get(option, (String) null);
        if (value == null || value.isBlank() || "yes".equalsIgnoreCase(value) || "true".equalsIgnoreCase(value))
            return true;
        if ("no".equalsIgnoreCase(value) || "false".equalsIgnoreCase(value))
            return false;
        throw new IOException("Invalid http." + option.getName() + " value for Aviso acquisition");
    }

    /**
     * A factory for creating ConfigConnectionSocket objects.
     */
    private static class ConfigConnectionSocketFactory extends PlainConnectionSocketFactory {

        /** The socket factory. */
        final ClientSocketFactory socketFactory;

        /** IP address of the most recently connected plain (HTTP) socket. */
        private volatile String lastRemoteAddress;

        /**
         * Instantiates a new config connection socket factory.
         *
         * @param socketFactory
         *            the socket factory
         */
        ConfigConnectionSocketFactory(final ClientSocketFactory socketFactory) {
            this.socketFactory = socketFactory;
        }

        /**
         * Connect socket.
         *
         * @param connectTimeout
         *            the connect timeout
         * @param socket
         *            the socket
         * @param host
         *            the host
         * @param remoteAddress
         *            the remote address
         * @param localAddress
         *            the local address
         * @param context
         *            the context
         *
         * @return the socket
         *
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        @Override
        public Socket connectSocket(final TimeValue connectTimeout, final Socket socket, final HttpHost host,
                final InetSocketAddress remoteAddress, final InetSocketAddress localAddress, final HttpContext context)
                throws IOException {
            final var connected = socketFactory.getConfiguredWrapper(
                    super.connectSocket(connectTimeout, socket, host, remoteAddress, localAddress, context));
            final var address = connected.getInetAddress();
            if (address != null) {
                lastRemoteAddress = address.getHostAddress();
            }
            return connected;
        }

        /**
         * Returns the IP address of the most recently connected plain (HTTP) socket, or {@code null} if none has
         * connected yet.
         */
        String getLastRemoteAddress() {
            return lastRemoteAddress;
        }
    }

    /**
     * An {@link SSLConnectionSocketFactory} subclass that additionally tracks the IP address of the most recently
     * connected HTTPS socket, so that "Live ECPDS Earth" can use the real endpoint actually connected to (which may
     * differ from a fresh DNS lookup of the same hostname for anycast/load-balanced services).
     */
    private static final class TrackingSslConnectionSocketFactory extends SSLConnectionSocketFactory {

        private volatile String lastRemoteAddress;

        TrackingSslConnectionSocketFactory(final javax.net.ssl.SSLSocketFactory socketfactory,
                final String[] supportedProtocols, final String[] supportedCipherSuites,
                final HostnameVerifier hostnameVerifier) {
            super(socketfactory, supportedProtocols, supportedCipherSuites, hostnameVerifier);
        }

        @Override
        public Socket connectSocket(final TimeValue connectTimeout, final Socket socket, final HttpHost host,
                final InetSocketAddress remoteAddress, final InetSocketAddress localAddress, final HttpContext context)
                throws IOException {
            final var connected = super.connectSocket(connectTimeout, socket, host, remoteAddress, localAddress,
                    context);
            final var address = connected.getInetAddress();
            if (address != null) {
                lastRemoteAddress = address.getHostAddress();
            }
            return connected;
        }

        /**
         * Returns the IP address of the most recently connected HTTPS socket, or {@code null} if none has connected
         * yet.
         */
        String getLastRemoteAddress() {
            return lastRemoteAddress;
        }
    }

    /**
     * {@inheritDoc}
     *
     * Returns the real IP address of the remote host most recently connected to, tracked via the connection socket
     * factories. Preferred over resolving the Host address via DNS again later, since some HTTP endpoints (e.g.
     * anycast/load-balanced services such as Google Cloud Storage) may resolve to a different IP on every lookup.
     */
    @Override
    public String getConnectedRemoteAddress() {
        final var https = trackingSslConnectionSocketFactory != null
                ? trackingSslConnectionSocketFactory.getLastRemoteAddress() : null;
        return https != null ? https
                : httpConnectionSocketFactory != null ? httpConnectionSocketFactory.getLastRemoteAddress() : null;
    }

    /**
     * Del.
     *
     * @param name
     *            the name
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public void del(final String name) throws IOException {
        _log.debug("Del file {}", name);
        final var pr = new PrepareRequest(name);
        final var request = new HttpDelete(encodePath(getSetup().getBoolean(HOST_HTTP_ENCODE_URL),
                getSetup().getBoolean(HOST_HTTP_HAS_PARAMETERS) ? name : pr.getPath()));
        ClassicHttpResponse delResponse = null;
        try {
            delResponse = execute(pr.getHttpHost(), request,
                    rotatingCredential ? new Integer[] { 200, 204 } : new Integer[] { 200 });
            final var entity = delResponse.getEntity();
            if (entity == null && !rotatingCredential) {
                throw new IOException("Couldn't delete file: " + request.getRequestUri());
            }
            if (getDebug()) {
                _log.debug("Del: {}", request.getRequestUri());
            }
        } finally {
            closeResponse(delResponse);
        }
    }

    /**
     * Gets the http put or post entity. Utility for the put methods.
     *
     * @param input
     *            the input
     * @param filename
     *            the filename
     *
     * @return the http put or post entity
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private HttpEntity getHttpPutOrPostEntity(final InputStream input, final String filename) throws IOException {
        if (getSetup().getBoolean(HOST_HTTP_USE_MULTIPART)) {
            final var builder = MultipartEntityBuilder.create();
            builder.setMode(HttpMultipartMode.valueOf(getSetup().getString(HOST_HTTP_MULTIPART_MODE).toUpperCase()));
            builder.addBinaryBody(getSetup().getString(HOST_HTTP_FILENAME_ATTRIBUTE), input.readAllBytes(),
                    ContentType.APPLICATION_OCTET_STREAM, filename);
            return builder.build();
        }
        return new InputStreamEntity(input, null);
    }

    /**
     * Process put or post. Utility for the put methods.
     *
     * @param input
     *            the input
     * @param filename
     *            the filename
     * @param posn
     *            the posn
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private void processPutOrPost(final InputStream input, final String filename, final long posn) throws IOException {
        setStatus("PUT");
        if (posn > 0) {
            throw new IOException("Append PUT not supported by the " + getSetup().getModuleName() + " module");
        }
        final var endPoint = getSetup().getString(HOST_HTTP_UPLOAD_END_POINT);
        final var name = isEmpty(endPoint) ? filename : endPoint;
        final var pr = new PrepareRequest(name);
        final var uri = encodePath(getSetup().getBoolean(HOST_HTTP_ENCODE_URL),
                getSetup().getBoolean(HOST_HTTP_HAS_PARAMETERS) ? name : pr.getPath());
        final var request = getSetup().getBoolean(HOST_HTTP_USE_POST) ? new HttpPost(uri) : new HttpPut(uri);
        request.setEntity(getHttpPutOrPostEntity(input, filename));
        ClassicHttpResponse putResponse = null;
        try {
            putResponse = execute(pr.getHttpHost(), request, 200, 201);
        } finally {
            closeResponse(putResponse);
        }
        setAttribute("remote.fileName", filename);
    }

    /**
     * Put.
     *
     * @param name
     *            the name
     * @param posn
     *            the posn
     * @param size
     *            the size
     *
     * @return the output stream
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public OutputStream put(final String name, final long posn, final long size) throws IOException {
        _log.debug("Put file {} (posn={}) (size={})", name, posn, size);
        final var output = new PipedOutputStream();
        processPutOrPost(new PipedInputStream(output, StreamPlugThread.DEFAULT_BUFF_SIZE), name, posn);
        return output;
    }

    /**
     * Put.
     *
     * @param input
     *            the input
     * @param name
     *            the name
     * @param posn
     *            the posn
     * @param size
     *            the size
     *
     * @return true, if successful
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public boolean put(final InputStream input, final String name, final long posn, final long size)
            throws IOException {
        _log.debug("Put file (inputstream) {} (posn={}) (size={})", name, posn, size);
        processPutOrPost(input, name, posn);
        return true;
    }

    /**
     * Gets the.
     *
     * @param name
     *            the name
     * @param posn
     *            the posn
     *
     * @return the input stream
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public InputStream get(final String name, final long posn) throws IOException {
        _log.debug("Get file {}", name);
        setStatus("GET");
        if (posn > 0) {
            throw new IOException("Resume not supported by the " + getSetup().getModuleName() + " module");
        }
        if (getSetup().getBoolean(ECtransOptions.HOST_HTTP_GRIB_INDEX_MODE)) {
            return getGribIndexEntry(name);
        }
        final var pr = new PrepareRequest(name);
        final HttpUriRequestBase request = new HttpGet(encodePath(
                getSetup().getBoolean(HOST_HTTP_ENCODE_URL)
                        && !getSetup().getBoolean(ECtransOptions.HOST_HTTP_AVISO_MODE),
                getSetup().getBoolean(HOST_HTTP_HAS_PARAMETERS) ? name : pr.getPath()));
        if (getSetup().getBoolean(ECtransOptions.HOST_HTTP_AVISO_MODE)) {
            request.setHeader("Accept", "application/octet-stream");
        }
        ClassicHttpResponse response = null;
        try {
            response = execute(pr.getHttpHost(), request, 200);
            final var entity = response.getEntity();
            if (entity == null) {
                throw new IOException("Couldn't get file: " + request.getRequestUri());
            }
            if (getDebug()) {
                try {
                    _log.debug("Get: {}", request.getRequestUri());
                } catch (final Throwable t) {
                    _log.warn("Logging request URI", t);
                }
            }
            httpInput = entity.getContent();
            setAttribute("remote.fileName", name);
            return httpInput;
        } catch (IOException | RuntimeException ex) {
            // Clean up response if something went wrong
            if (response != null) {
                try {
                    EntityUtils.consumeQuietly(response.getEntity());
                } catch (final Exception cleanupEx) {
                    _log.warn("Error while cleaning up entity", cleanupEx);
                }
            }
            throw ex;
        }
    }

    /**
     * {@inheritDoc}
     *
     * Sends a Range request and only accepts a 206 answer with a matching Content-Range: a server ignoring the Range
     * header (and answering 200 with the whole file) results in a {@link RangeNotSupportedException}.
     */
    @Override
    public InputStream getRange(final String name, final long posn, final long length) throws IOException {
        _log.debug("Get range of file {} (posn={}, length={})", name, posn, length);
        setStatus("GET");
        if (getSetup().getBoolean(ECtransOptions.HOST_HTTP_GRIB_INDEX_MODE)
                || getSetup().getBoolean(ECtransOptions.HOST_HTTP_AVISO_MODE)) {
            throw new RangeNotSupportedException(
                    "Range not supported in this mode of the " + getSetup().getModuleName() + " module");
        }
        if (length <= 0) {
            return new java.io.ByteArrayInputStream(new byte[0]);
        }
        final var pr = new PrepareRequest(name);
        final HttpUriRequestBase request = new HttpGet(encodePath(getSetup().getBoolean(HOST_HTTP_ENCODE_URL),
                getSetup().getBoolean(HOST_HTTP_HAS_PARAMETERS) ? name : pr.getPath()));
        final var end = posn + length - 1;
        request.setHeader("Range", "bytes=" + posn + "-" + end);
        request.setHeader("Accept-Encoding", "identity");
        ClassicHttpResponse response = null;
        try {
            response = execute(pr.getHttpHost(), request, 200, 206);
            if (response.getCode() != 206) {
                throw new RangeNotSupportedException(
                        "The server did not honour the Range request (status " + response.getCode() + ")");
            }
            final var ranges = response.getHeaders("Content-Range");
            final var entity = response.getEntity();
            if (ranges.length != 1 || entity == null) {
                throw new RangeNotSupportedException("Missing or invalid Content-Range in the answer");
            }
            final var match = java.util.regex.Pattern.compile("bytes ([0-9]+)-([0-9]+)/([0-9]+|\\*)")
                    .matcher(ranges[0].getValue().trim());
            if (!match.matches() || Long.parseLong(match.group(1)) != posn || Long.parseLong(match.group(2)) > end) {
                throw new RangeNotSupportedException("Unexpected Content-Range: " + ranges[0].getValue());
            }
            httpInput = new ecmwf.common.technical.BoundedInputStream(entity.getContent(), length);
            setAttribute("remote.fileName", name);
            return httpInput;
        } catch (IOException | RuntimeException ex) {
            if (response != null) {
                try {
                    EntityUtils.consumeQuietly(response.getEntity());
                } catch (final Exception cleanupEx) {
                    _log.warn("Error while cleaning up entity", cleanupEx);
                }
            }
            throw ex;
        }
    }

    /**
     * Size.
     *
     * @param name
     *            the name
     *
     * @return the long
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public long size(final String name) throws IOException {
        _log.debug("Size {}", name);
        setStatus("SIZE");
        if (getSetup().getBoolean(ECtransOptions.HOST_HTTP_GRIB_INDEX_MODE)) {
            return resolveGribIndexEntry(name).entry().length();
        }
        final var pr = new PrepareRequest(name);
        final var uri = encodePath(
                getSetup().getBoolean(HOST_HTTP_ENCODE_URL)
                        && !getSetup().getBoolean(ECtransOptions.HOST_HTTP_AVISO_MODE),
                getSetup().getBoolean(HOST_HTTP_HAS_PARAMETERS) ? name : pr.getPath());
        final var useHead = getSetup().getBoolean(HOST_HTTP_USE_HEAD);
        var request = useHead ? new HttpHead(uri) : new HttpGet(uri);
        if (getSetup().getBoolean(ECtransOptions.HOST_HTTP_AVISO_MODE)) {
            request.setHeader("Accept", "application/octet-stream");
            request.setHeader("Accept-Encoding", "identity");
        }
        ClassicHttpResponse sizeResponse = null;
        try {
            // See getElement() for why a HEAD request's redirect sometimes needs a GET fallback.
            sizeResponse = rotatingCredential ? execute(pr.getHttpHost(), request, 200, 404)
                    : useHead ? execute(pr.getHttpHost(), request, 200, 301, 302, 303, 307, 308)
                            : execute(pr.getHttpHost(), request, 200);
            if (rotatingCredential && sizeResponse.getCode() == 404) {
                return -1;
            }
            if (useHead && sizeResponse.getCode() != 200) {
                closeResponse(sizeResponse);
                request = new HttpGet(uri);
                if (getSetup().getBoolean(ECtransOptions.HOST_HTTP_AVISO_MODE)) {
                    request.setHeader("Accept", "application/octet-stream");
                    request.setHeader("Accept-Encoding", "identity");
                }
                sizeResponse = execute(pr.getHttpHost(), request, 200);
            }
            final var entity = sizeResponse.getEntity();
            final long size;
            if (entity == null) {
                final var contentLength = sizeResponse.getLastHeader("Content-Length");
                if (contentLength == null) {
                    // There is no size specified in the header, so this is probably a directory!
                    throw new IOException("Couldn't get size: " + request.getRequestUri());
                }
                size = Long.parseLong(contentLength.getValue());
            } else {
                size = entity.getContentLength();
            }
            if (getDebug()) {
                _log.debug("Size: {} => {}", request.getRequestUri(), size);
            }
            return size;
        } finally {
            closeResponse(sizeResponse);
        }
    }

    /**
     * Decode.
     *
     * @param url
     *            the url
     *
     * @return the string
     */
    private static String decode(final String url) {
        try {
            var prevURL = "";
            var decodeURL = url;
            while (!prevURL.equals(decodeURL)) {
                prevURL = decodeURL;
                decodeURL = URLDecoder.decode(decodeURL, "UTF-8");
            }
            return decodeURL;
        } catch (final UnsupportedEncodingException e) {
            _log.warn("Error decoding url: {}", url, e);
            return url;
        }
    }

    /**
     * Encode.
     *
     * @param url
     *            the url
     *
     * @return the string
     */
    private static String encode(final String url) {
        try {
            return URLEncoder.encode(url, "UTF-8");
        } catch (final UnsupportedEncodingException e) {
            _log.warn("Error encoding url: {}", url, e);
            return url;
        }
    }

    /**
     * Decode path.
     *
     * @param required
     *            the required
     * @param path
     *            the path
     *
     * @return the string
     */
    private static String decodePath(final boolean required, final String path) {
        if (!required) {
            return path;
        }
        final var sb = new StringBuilder();
        final var tokenizer = new StringTokenizer(path, "/");
        while (tokenizer.hasMoreTokens()) {
            final var token = tokenizer.nextToken();
            final var isUrl = sb.isEmpty() && ("http:".equalsIgnoreCase(token) || "https:".equalsIgnoreCase(token));
            sb.append(decode(isUrl ? token + "/" : token));
            if (tokenizer.hasMoreTokens()) {
                sb.append("/");
            }
        }
        return (path.startsWith("/") ? "/" : "") + sb.toString() + (path.endsWith("/") ? "/" : "");
    }

    /**
     * Encode path.
     *
     * @param required
     *            the required
     * @param path
     *            the path
     *
     * @return the string
     */
    private static String encodePath(final boolean required, final String path) {
        if (!required) {
            return path;
        }
        final var sb = new StringBuilder();
        final var tokenizer = new StringTokenizer(path, "/");
        while (tokenizer.hasMoreTokens()) {
            final var token = tokenizer.nextToken();
            if (".".equals(token)) { // We should replace "/./" by "/" always!
                continue;
            }
            // IMPORTANT: If token contains any '%': already encoded,
            // so do NOT encode again (prevents %25XX = double‑encoding)
            if (token.contains("%")) {
                sb.append(token);
            } else {
                sb.append(encode(token));
            }
            if (tokenizer.hasMoreTokens()) {
                sb.append("/");
            }
        }
        return (path.startsWith("/") ? "/" : "") + sb.toString() + (path.endsWith("/") ? "/" : "");
    }

    /**
     * Gets the full name.
     *
     * @param directory
     *            the directory
     * @param name
     *            the name
     *
     * @return the string
     */
    private static String getFullName(final String directory, final String name) {
        return !directory.isEmpty() && directory.equals(name) ? name
                : directory + (!isURL(name) && !directory.endsWith("/") && !name.startsWith("/") ? "/" : "") + name;
    }

    /**
     * The Class FtpEntry.
     */
    private static final class FtpEntry {

        /** The permission. */
        final String permission;

        /** The user. */
        final String user;

        /** The group. */
        final String group;

        /** The size. */
        final String size;

        /** The time. */
        final long time;

        /** The name. */
        final String name;

        /** The full name. */
        final String fullName;

        /** The error. */
        final String error;

        /**
         * Instantiates a new ftp entry.
         *
         * @param directory
         *            the directory
         * @param permission
         *            the permission
         * @param user
         *            the user
         * @param group
         *            the group
         * @param size
         *            the size
         * @param time
         *            the time
         * @param name
         *            the name
         * @param error
         *            the error
         */
        FtpEntry(final String directory, final String permission, final String user, final String group,
                final String size, final long time, final String name, final String error) {
            this.permission = permission;
            this.user = user;
            this.group = group;
            this.size = size;
            this.time = time;
            this.name = name;
            this.fullName = getFullName(directory, name);
            this.error = error;
        }

        /**
         * Gets the ftp list.
         *
         * @param rootDirectory
         *            the root directory
         *
         * @return the ftp list
         */
        String getFtpList(final String rootDirectory) {
            return Format.getFtpList(permission, user, group, size, time,
                    fullName.startsWith(rootDirectory + (rootDirectory.endsWith("/") ? "" : "/"))
                            ? fullName.substring(rootDirectory.length()) : fullName);
        }

        /**
         * Checks if has error.
         *
         * @return true if has error
         */
        boolean hasError() {
            return error != null;
        }

        /**
         * Gets the error.
         *
         * @return the error
         */
        String getError() {
            return error;
        }

    }

    /**
     * Checks if is url. Check if the path is a url (starting with either http:// or https://)?
     *
     * @param url
     *            the url
     *
     * @return true, if is url
     */
    private static boolean isURL(final String url) {
        final var lowerCaseUrl = url.toLowerCase();
        return lowerCaseUrl.startsWith("http://") || lowerCaseUrl.startsWith("https://");
    }

    /**
     * The Class PrepareRequest. Prepare the request depending if it use the listing host or another host!
     */
    private final class PrepareRequest {

        /** The alternative host. */
        private boolean alternativeHost = false;

        /** The target host. */
        private HttpHost targetHost = targetHttpHost;

        /** The path. */
        private String path;

        /**
         * Instantiates a new prepare request.
         *
         * @param name
         *            the name
         */
        PrepareRequest(final String name) throws IOException {
            if (rotatingCredential && (name.startsWith("//") || name.matches("(?is)^[a-z][a-z0-9+.-]*:.*"))) {
                throw new IOException("Vault-backed HTTPS requests require a file path");
            }
            if (isURL(path = name)) {
                // This is a full URL!
                if (getDebug()) {
                    _log.debug("URL detected: {}", name);
                }
                URL url = null;
                try {
                    url = new URI(name).toURL();
                } catch (final Exception e) {
                    _log.warn("Parsing URL {}", name, e);
                }
                if (url != null) {
                    final var port = url.getPort();
                    targetHost = new HttpHost(url.getProtocol(), url.getHost(),
                            port != -1 ? port : url.getDefaultPort());
                    // URL#getPath() only returns the path component - it drops the query string entirely (that's
                    // URL#getQuery(), a separate accessor). get()/getElement()/size() use this path as-is unless
                    // "http.hasParameters" is set, so for a full URL with a query string (e.g. a REST search/API
                    // endpoint used as an Acquisition "directory", not a plain file path) this used to silently
                    // strip it, turning e.g. ".../search/granules.csv?collection_concept_id=..." into just
                    // "/search/granules.csv" - a request the remote server then rejects outright. There is no
                    // legitimate case where dropping a full URL's own query string is the desired behaviour.
                    final var query = url.getQuery();
                    path = query != null && !query.isEmpty() ? url.getPath() + "?" + query : url.getPath();
                    alternativeHost = true;
                    if (_log.isDebugEnabled() && getDebug()) {
                        _log.debug("Target host: {}", targetHost.toURI());
                    }
                }
                if (rotatingCredential && (!"https".equalsIgnoreCase(targetHost.getSchemeName())
                        || !host.equalsIgnoreCase(targetHost.getHostName())
                        || targetHost.getPort() != targetHttpHost.getPort())) {
                    throw new IOException("Vault-backed credential target changed");
                }
            }
        }

        /**
         * Gets the http host.
         *
         * @return the http host
         */
        HttpHost getHttpHost() {
            return targetHost;
        }

        /**
         * Checks if is alternative host.
         *
         * @return true, if is alternative host
         */
        boolean isAlternativeHost() {
            return alternativeHost;
        }

        /**
         * Gets the path.
         *
         * @return the path
         */
        String getPath() {
            return path;
        }
    }

    /**
     * Gets the element.
     *
     * @param directory
     *            the directory
     * @param name
     *            the name
     * @param ownerUser
     *            the owner user
     * @param ownerGroup
     *            the owner group
     * @param alternativeName
     *            the alternative name
     * @param foundSize
     *            the found size
     * @param foundDate
     *            the found date
     *
     * @return the ftp entry
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private FtpEntry getElement(final String directory, final String name, final String ownerUser,
            final String ownerGroup, final String alternativeName, final ByteSize foundSize, final Long foundDate)
            throws IOException {
        final var pr = new PrepareRequest(name);
        final var path = pr.getPath();
        final var fullName = encodePath(
                getSetup().getBoolean(HOST_HTTP_ENCODE_URL)
                        && !getSetup().getBoolean(ECtransOptions.HOST_HTTP_AVISO_MODE),
                getFullName(directory, getSetup().getBoolean(HOST_HTTP_HAS_PARAMETERS) ? name : pr.getPath()));
        final var useHead = getSetup().getBoolean(HOST_HTTP_USE_HEAD);
        var request = useHead ? new HttpHead(fullName) : new HttpGet(fullName);
        ClassicHttpResponse getResponse = null;
        try {
            // Some servers (e.g. presigned-storage-URL redirects) don't send a usable Location header on a HEAD
            // request's redirect response the way they do for GET, even though they should per spec - httpclient5
            // then has nothing to follow and returns the raw 3xx (see RedirectStrategy#isRedirected(), which
            // requires a Location header regardless of RedirectStrategy#isRedirectAllowed()). Accept the common
            // redirect codes here instead of only 200 so that case comes back as a response instead of throwing,
            // and fall back to GET - which these same servers do redirect correctly - to recover the real
            // metadata, at the cost of the HEAD optimisation, only for the files that actually need it.
            getResponse = useHead ? execute(pr.getHttpHost(), request, 200, 301, 302, 303, 307, 308)
                    : execute(pr.getHttpHost(), request, 200);
            if (useHead && getResponse.getCode() != 200) {
                closeResponse(getResponse);
                request = new HttpGet(fullName);
                getResponse = execute(pr.getHttpHost(), request, 200);
            }
            // Let's find out about the size!
            final long size;
            if (foundSize != null) {
                size = foundSize.size(); // It was in the MQTT notification
            } else {
                final var entity = getResponse.getEntity();
                if (entity == null) {
                    final var contentLength = getResponse.getLastHeader("Content-Length");
                    if (contentLength != null) {
                        size = Long.parseLong(contentLength.getValue());
                    } else {
                        // There is no size specified in the header, so this is probably a directory!
                        size = -1;
                    }
                } else {
                    size = entity.getContentLength();
                }
            }
            if (getDebug()) {
                _log.debug("Size: {}", size);
            }
            final boolean isDirectory;
            boolean isSymlink;
            if (size == -1) {
                if (path.endsWith("/")) {
                    isDirectory = true;
                    isSymlink = false;
                } else {
                    isDirectory = false;
                    isSymlink = true;
                }
            } else {
                isDirectory = false;
                isSymlink = false;
            }
            // What date?
            long date;
            if (foundDate != null) {
                date = foundDate; // It was in the MQTT notification
            } else {
                date = System.currentTimeMillis();
                final var lastModified = getResponse.getLastHeader("Last-Modified");
                if (lastModified != null) {
                    final var value = lastModified.getValue();
                    if (getDebug()) {
                        _log.debug("LastModified: {}", value);
                    }
                    try {
                        date = DateUtils.parseStandardDate(value).toEpochMilli();
                    } catch (final Throwable t) {
                        if (getDebug()) {
                            _log.warn("Parsing {}", value, t);
                        }
                    }
                }
            }
            // And filename?
            String filename = null;
            if (isNotEmpty(alternativeName)) {
                filename = alternativeName;
                isSymlink = true; // Alternative name provided in the MQTT message
            } else {
                isSymlink = getSetup().get(HOST_HTTP_IS_SYMLINK, isSymlink);
                if (isSymlink) {
                    // If it is not a directory and the size is -1 then we might have a filename in
                    // the header?
                    final var contentDisposition = getResponse.getLastHeader("Content-Disposition");
                    if (contentDisposition != null) {
                        final var contentDispositionValue = contentDisposition.getValue();
                        String fileNameFound = null;
                        if (contentDispositionValue.contains("filename=")) {
                            // Extract the filename from the contentDisposition string
                            final var parts = contentDispositionValue.split("filename=");
                            if (parts.length > 1) {
                                fileNameFound = parts[1].replace("\"", "").trim();
                            }
                        } else {
                            fileNameFound = contentDispositionValue;
                        }
                        if (fileNameFound != null) {
                            filename = decode(fileNameFound).replace(" ", "+");
                        }
                    }
                    // If we have no filename found then what should we do?
                    if (filename == null && getSetup().getBoolean(HOST_HTTP_FAIL_ON_EMPTY_SYMLINK)) {
                        throw new IOException("No Content-Disposition found in header");
                    }
                }
            }
            return new FtpEntry(directory, isSymlink ? "lrwxrwxrwx" : isDirectory ? "drw-r--r--" : "-rw-r--r--",
                    getSetup().get(HOST_HTTP_FTPUSER, ownerUser), getSetup().get(HOST_HTTP_FTPGROUP, ownerGroup),
                    String.valueOf(isSymlink ? (size > 0 ? size : 1) : isDirectory ? 1024 : size), date,
                    (pr.isAlternativeHost() ? name : path)
                            + (isSymlink && isNotEmpty(filename) ? " -> " + filename : ""),
                    null);
        } catch (final IOException e) {
            return new FtpEntry(directory, "?rw-r--r--", getSetup().get(HOST_HTTP_FTPUSER, ownerUser),
                    getSetup().get(HOST_HTTP_FTPGROUP, ownerGroup), "?", System.currentTimeMillis(),
                    pr.isAlternativeHost() ? name : path, e.getMessage());
        } finally {
            closeResponse(getResponse);
        }
    }

    /**
     * The Interface ProcessEntry.
     */
    private interface ProcessEntry {

        /**
         * Adds the.
         *
         * @param line
         *            the line
         *
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        void add(String line) throws IOException;

        /**
         * Adds the all.
         *
         * @param lines
         *            the lines
         *
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        void addAll(List<String> lines) throws IOException;

        /**
         * Contains.
         *
         * @param line
         *            the line
         *
         * @return true, if successful
         */
        boolean contains(final String line);

        /**
         * Size.
         *
         * @return the int
         */
        int size();

        /**
         * Close.
         *
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        default void close() throws IOException {
        }
    }

    /**
     * The Class ProcessEntryAsList.
     */
    private class ProcessEntryAsList implements ProcessEntry {

        /** The result list. */
        final List<String> resultList = Collections.synchronizedList(new ArrayList<>());

        /**
         * Adds the.
         *
         * @param line
         *            the line
         */
        @Override
        public void add(final String line) {
            if (!closed.get()) {
                if (getDebug()) {
                    _log.debug("Adding new line: {}", line);
                }
                resultList.add(line);
            }
        }

        /**
         * Adds the all.
         *
         * @param lines
         *            the lines
         */
        @Override
        public void addAll(final List<String> lines) {
            if (!closed.get()) {
                resultList.addAll(lines);
            }
        }

        /**
         * Contains.
         *
         * @param line
         *            the line
         *
         * @return true, if successful
         */
        @Override
        public boolean contains(final String line) {
            return resultList.contains(line);
        }

        /**
         * Size.
         *
         * @return the int
         */
        @Override
        public int size() {
            return resultList.size();
        }

        /**
         * Gets the list.
         *
         * @return the list
         */
        public List<String> getList() {
            return resultList;
        }
    }

    /**
     * The Class ProcessEntryAsOutput.
     */
    private class ProcessEntryAsOutput implements ProcessEntry, Closeable {

        /** The count. */
        final AtomicInteger count = new AtomicInteger(0);

        /** The out. */
        final OutputStream out;

        /**
         * Instantiates a new process entry as output.
         *
         * @param out
         *            the out
         */
        ProcessEntryAsOutput(final OutputStream out) {
            this.out = out;
        }

        /**
         * Adds the.
         *
         * @param line
         *            the line
         *
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        @Override
        public void add(final String line) throws IOException {
            var successful = false;
            try {
                if (!closed.get()) {
                    if (getDebug()) {
                        _log.debug("Writing new line: {}", line);
                    }
                    out.write((line + "\n").getBytes());
                    out.flush();
                    count.addAndGet(1);
                    successful = true;
                }
            } finally {
                if (!successful) {
                    _log.warn("Underlying output not healthy");
                    StreamPlugThread.closeQuietly(ProcessEntryAsOutput.this);
                    StreamPlugThread.closeQuietly(HttpModule.this);
                }
            }
        }

        /**
         * Adds the all.
         *
         * @param lines
         *            the lines
         *
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        @Override
        public void addAll(final List<String> lines) throws IOException {
            for (final String line : lines) {
                add(line);
            }
        }

        /**
         * Contains.
         *
         * @param line
         *            the line
         *
         * @return true, if successful
         */
        @Override
        public boolean contains(final String line) {
            return false;
        }

        /**
         * Size.
         *
         * @return the int
         */
        @Override
        public int size() {
            return count.get();
        }

        /**
         * Close.
         *
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        @Override
        public void close() throws IOException {
            out.close();
        }
    }

    /**
     * List.
     *
     * @param directory
     *            the directory
     * @param pattern
     *            the pattern
     * @param out
     *            the out
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public void list(final String directory, final String pattern, final OutputStream out) throws IOException {
        final ProcessEntry resultList = new ProcessEntryAsOutput(out);
        _log.debug("List{}{}{}", !directory.isEmpty() ? " " + directory : "",
                isNotEmpty(pattern) ? " (" + pattern + ")" : "",
                getSetup().getBoolean(HOST_HTTP_MQTT_MODE) ? " (MQTT)" : "");
        setStatus("LIST");
        manager = getSetup().getBoolean(HOST_HTTP_FTP_LIKE)
                ? new ExecutorManager<>(getSetup().getInteger(HOST_HTTP_LIST_MAX_WAITING),
                        getSetup().getInteger(HOST_HTTP_LIST_MAX_THREADS))
                : null;
        // Let's start the listing!
        list(manager, resultList, directory, directory, pattern, 0);
        if (manager != null) {
            // We don't want to take more jobs!
            manager.stopRun();
            // And now we wait for all the Threads to complete!
            try {
                manager.join();
            } catch (final InterruptedException e) {
                _log.warn("Interrupted", e);
            }
        }
        // Make sure the result list is ready to be sent!
        _log.debug("List completed");
        resultList.close();
    }

    /**
     * List as string array.
     *
     * @param directory
     *            the directory
     * @param pattern
     *            the pattern
     *
     * @return the string[]
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public String[] listAsStringArray(final String directory, final String pattern) throws IOException {
        _log.debug("listAsStringArray{}{}", isEmpty(directory) ? "" : " " + directory,
                isEmpty(pattern) ? "" : " (" + pattern + ")");
        setStatus("LIST");
        final var resultList = new ProcessEntryAsList();
        manager = getSetup().getBoolean(HOST_HTTP_FTP_LIKE)
                ? new ExecutorManager<>(getSetup().getInteger(HOST_HTTP_LIST_MAX_WAITING),
                        getSetup().getInteger(HOST_HTTP_LIST_MAX_THREADS))
                : null;
        // Let's start the listing!
        list(manager, resultList, directory, directory, pattern, 0);
        if (manager != null) {
            // We don't want to take more jobs!
            manager.stopRun();
            // And now we wait for all the Threads to complete!
            try {
                manager.join();
            } catch (final InterruptedException e) {
                _log.warn("Interrupted", e);
            }
        }
        final var results = resultList.getList();
        if (getDebug()) {
            var i = 0;
            for (final String result : results) {
                _log.debug("Line[{}]: {}", i++, result);
            }
            _log.debug("Total: {}", resultList.size());
        }
        return results.toArray(new String[resultList.size()]);
    }

    /**
     * Log response. preview
     *
     * @param entity
     *            the entity
     */
    private static void logResponsePreview(final HttpEntity entity) {
        try (final var in = entity.getContent()) {
            _log.debug("HTTP response body (first 4KB): {}", new String(in.readNBytes(4096), StandardCharsets.UTF_8));
        } catch (Exception e) {
            _log.debug("Preview skipped (non-critical): {}", e.getMessage());
        }
    }

    /**
     * Close response.
     *
     * @param response
     *            the response
     */
    private void closeResponse(final ClassicHttpResponse response) {
        if (response == null) {
            return;
        }
        try {
            final var entity = response.getEntity();
            if (entity != null) {
                try {
                    if (getDebug() && _log.isDebugEnabled()) {
                        logResponsePreview(entity);
                    }
                    EntityUtils.consumeQuietly(entity);
                } catch (Exception e) {
                    _log.warn("Consuming entity", e);
                }
            }
        } finally {
            // ClassicHttpResponse is Closeable and holds the underlying pooled connection. HEAD requests (used by
            // size()/existence checks) and other bodyless responses (e.g. 204/304) have no entity, so nothing above
            // would ever trigger the connection release; without this the connection pool (bounded by
            // "http.listMaxThreads") eventually exhausts and every further request for this host hangs.
            try {
                response.close();
            } catch (final IOException e) {
                _log.debug("Closing response", e);
            }
        }
    }

    /**
     * Adds the entry.
     *
     * @param manager
     *            the manager
     * @param resultList
     *            the result list
     * @param rootDirectory
     *            the root directory
     * @param directory
     *            the directory
     * @param line
     *            the line
     * @param level
     *            the level
     * @param pattern
     *            the pattern
     * @param counter
     *            the counter
     * @param alternativeName
     *            the alternative name
     * @param size
     *            the size
     * @param date
     *            the date
     * @param body
     *            the body
     * @param message
     *            the message
     */
    private void addEntry(final ExecutorManager<ListThread> manager, final ProcessEntry resultList,
            final String rootDirectory, final String directory, final String line, final int level,
            final String pattern, final AtomicInteger counter, final String alternativeName, final ByteSize size,
            final Long date, final String body, final String message) {
        addEntry(manager, resultList, rootDirectory, directory, line, level, pattern, counter, alternativeName, size,
                date, body, message, null);
    }

    private void addEntry(final ExecutorManager<ListThread> manager, final ProcessEntry resultList,
            final String rootDirectory, final String directory, final String line, final int level,
            final String pattern, final AtomicInteger counter, final String alternativeName, final ByteSize size,
            final Long date, final String body, final String message, final AcquisitionNotification notification) {
        try {
            if (isEmpty(pattern) || line.matches(pattern)) {
                // We don't want to have duplicated lines!
                if (!resultList.contains(line)) {
                    if (getDebug()) {
                        _log.debug("Adding [{}]: {}", counter.getAndAdd(1), line);
                    }
                    // Is it required to transform the listing to an ftp like listing? If yes then
                    // we need to check the properties for every single file in the list.
                    if (manager != null) {
                        manager.startIfNotStarted();
                        // Let's create a new list task and add it to the list manager queue!
                        try {
                            manager.put(new ListThread(manager, resultList, rootDirectory, directory, line, level,
                                    pattern, alternativeName, size, date, body, message, notification));
                        } catch (final InterruptedException e) {
                        }
                    } else {
                        // No ftp processing so no recursion!
                        if (notification != null)
                            throw new IOException("Notification profiles require http.ftpLike=yes");
                        resultList.add(line);
                    }
                } else {
                    if (getDebug()) {
                        _log.debug("Discarding {} (duplicate)", line);
                    }
                }
            } else if (getDebug()) {
                _log.debug("Discarding {} (wrong-pattern)", line);
            }
        } catch (final Exception e) {
            _log.warn("Matching pattern", e);
        }
    }

    /**
     * Format an Element to plain-text.
     *
     * @param element
     *            the root element to format
     *
     * @return formatted text
     */
    private static String getPlainText(final Element element) {
        final var formatter = new FormattingVisitor();
        NodeTraversor.traverse(formatter, element); // walk the DOM, and call .head() and .tail() for each node
        return formatter.toString();
    }

    /**
     * The Class FormattingVisitor.
     */
    // the formatting rules, implemented in a breadth-first DOM traverse
    private static class FormattingVisitor implements NodeVisitor {

        /** The Constant MAX_WIDTH. */
        private static final int MAX_WIDTH = 80;

        /** The width. */
        private int width = 0;

        /** The accum. */
        private final StringBuilder accum = new StringBuilder(); // holds the accumulated text

        /**
         * Head.
         *
         * @param node
         *            the node
         * @param depth
         *            the depth
         */
        // hit when the node is first seen
        @Override
        public void head(final Node node, final int depth) {
            final var name = node.nodeName();
            if (node instanceof final TextNode textNode) {
                append(textNode.text()); // TextNodes carry all user-readable text in the DOM.
            } else if (name.equals("li")) {
                append("\n * ");
            } else if (name.equals("dt")) {
                append("  ");
            } else if (StringUtil.in(name, "p", "h1", "h2", "h3", "h4", "h5", "tr")) {
                append("\n");
            }
        }

        /**
         * Tail.
         *
         * @param node
         *            the node
         * @param depth
         *            the depth
         */
        // hit when all of the node's children (if any) have been visited
        @Override
        public void tail(final Node node, final int depth) {
            final var name = node.nodeName();
            if (StringUtil.in(name, "br", "dd", "dt", "p", "h1", "h2", "h3", "h4", "h5")) {
                append("\n");
            } else if (name.equals("a")) {
                append(String.format(" <%s>", node.absUrl("href")));
            }
        }

        /**
         * Append.
         *
         * @param text
         *            the text
         */
        // appends text to the string builder with a simple word wrap method
        private void append(final String text) {
            if (text.startsWith("\n")) {
                width = 0; // reset counter if starts with a newline. only from formats above, not in
            }
            // natural text
            if (text.equals(" ")
                    && (accum.isEmpty() || StringUtil.in(accum.substring(accum.length() - 1), " ", "\n"))) {
                return; // don't accumulate long runs of empty spaces
            }

            if (text.length() + width > MAX_WIDTH) { // won't fit, needs to wrap
                final var words = text.split("\\s+");
                for (var i = 0; i < words.length; i++) {
                    var word = words[i];
                    final var last = i == words.length - 1;
                    if (!last) { // insert a space if not the last word
                        word = word + " ";
                    }
                    if (word.length() + width > MAX_WIDTH) { // wrap and reset counter
                        accum.append("\n").append(word);
                        width = word.length();
                    } else {
                        accum.append(word);
                        width += word.length();
                    }
                }
            } else { // fits as is, without need to wrap text
                accum.append(text);
                width += text.length();
            }
        }

        /**
         * To string.
         *
         * @return the string
         */
        @Override
        public String toString() {
            return accum.toString();
        }
    }

    /**
     * List.
     *
     * @param manager
     *            the manager
     * @param resultList
     *            the result list
     * @param rootDirectory
     *            the root directory
     * @param targetDirectory
     *            the target directory
     * @param pattern
     *            the pattern
     * @param level
     *            the level
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private void list(final ExecutorManager<ListThread> manager, final ProcessEntry resultList,
            final String rootDirectory, final String targetDirectory, final String pattern, final int level)
            throws IOException {
        final var resultListSize = resultList.size();
        var directory = targetDirectory;
        var listSize = 0;
        final var counter = new AtomicInteger(0);
        if (getSetup().getBoolean(ECtransOptions.HOST_HTTP_GRIB_INDEX_MODE)) {
            listGribIndex(resultList, targetDirectory, pattern);
            return;
        }
        if (getSetup().getBoolean(ECtransOptions.HOST_HTTP_AVISO_MODE)) {
            listAviso(resultList, targetDirectory, pattern);
            return;
        }
        if (getSetup().getBoolean(HOST_HTTP_MQTT_MODE)) {
            // This is an MQTT server so we are going to subscribe to get the list of data
            // file references!
            final var brokerUrl = getSetup().get(HOST_HTTP_MQTT_URL, getSetup().getString(HOST_HTTP_MQTT_SCHEME) + "://"
                    + host + ":" + getSetup().getInteger(HOST_HTTP_MQTT_PORT));
            final var profile = NotificationProfiles.resolve(getSetup().getString(HOST_HTTP_MQTT_PROFILE));
            if (profile != null && manager == null)
                throw new IOException("Notification profiles require http.ftpLike=yes");
            var disconnected = false;
            try {
                final var connOpts = new MqttConnectionOptions();
                connOpts.setHttpsHostnameVerificationEnabled(getSetup().getBoolean(HOST_HTTP_STRICT));
                if (!getSetup().getBoolean(HOST_HTTP_SSL_VALIDATION)) {
                    connOpts.setSocketFactory(SocketConfig
                            .getBlindlyTrustingSSLContext(getSetup().getString(HOST_HTTP_PROTOCOL)).getSocketFactory());
                }
                connOpts.setAutomaticReconnect(true);
                // true: no states across restarts
                connOpts.setCleanStart(getSetup().getBoolean(HOST_HTTP_MQTT_CLEAN_START));
                // Session duration (in conjunction with CleanStart to false!
                connOpts.setSessionExpiryInterval(
                        getSetup().getDuration(HOST_HTTP_MQTT_SESSION_EXPIRY_INTERVAL).getSeconds());
                connOpts.setUserName(username);
                connOpts.setPassword(password.getBytes());
                connOpts.setConnectionTimeout(
                        (int) getSetup().getDuration(HOST_HTTP_MQTT_CONNECTION_TIMEOUT).getSeconds());
                connOpts.setKeepAliveInterval(
                        (int) getSetup().getDuration(HOST_HTTP_MQTT_KEEP_ALIVE_INTERVAL).getSeconds());
                final var receivedSignal = new CountDownLatch(getSetup().getInteger(HOST_HTTP_MQTT_MAX_FILES));
                final var persistenceMode = getSetup().getString(HOST_HTTP_MQTT_PERSISTENCE_MODE);
                mqttSubscriber = new MqttClient(brokerUrl,
                        getSetup().get(HOST_HTTP_MQTT_SUBSCRIBER_ID, UUID.randomUUID().toString()),
                        getSetup().getBoolean(HOST_HTTP_MQTT_PERSISTENCE) ? "file".equalsIgnoreCase(persistenceMode)
                                ? new MqttDefaultFilePersistence(getSetup().get(HOST_HTTP_MQTT_PERSISTENCE_DIRECTORY,
                                        System.getProperty("java.io.tmpdir")))
                                : "memory".equalsIgnoreCase(persistenceMode) ? new MemoryPersistence() : null : null);
                mqttSubscriber.setCallback(new MqttCallback() {
                    @Override
                    public void mqttErrorOccurred(final MqttException e) {
                        _log.warn("MQTT error", e);
                    }

                    @Override
                    public void messageArrived(final String topic, final MqttMessage message) throws Exception {
                        receivedSignal.countDown();
                        if (getDebug() && profile == null) {
                            _log.debug("messageArrived: topic={} ; debugString={}", topic, message.toDebugString());
                        }
                        try {
                            if (profile != null) {
                                final var result = profile.decode(topic, message.getPayload());
                                if (result != null) {
                                    result.notification().encode();
                                    addEntry(manager, resultList, rootDirectory, targetDirectory, result.href(), level,
                                            pattern, counter, result.filename(),
                                            result.size() == -1 ? null : ByteSize.of(result.size()),
                                            result.notification().timeMillis(), result.body(),
                                            getSetup().getBoolean(HOST_HTTP_MQTT_ADD_PAYLOAD)
                                                    ? Base64.getEncoder().encodeToString(message.getPayload()) : "",
                                            result.notification());
                                }
                                return;
                            }
                            final var bindings = new HashMap<>(Map.of("mqttPayload",
                                    new ObjectMapper().readValue(
                                            new String(message.getPayload(), StandardCharsets.UTF_8), Map.class),
                                    "mqttTopic", topic));
                            final var setup = getSetup();
                            ScriptManager.exec(setup.getScriptLanguage(), bindings, setup.getScriptContent(), value -> {
                                final var href = setup.getString(HOST_HTTP_MQTT_HREF, value);
                                _log.debug("payload: {} : bindings: {} ; href: {}", new String(message.getPayload()),
                                        bindings, href);
                                if (isNotEmpty(href)) {
                                    final var alternativeName = setup.getString(HOST_HTTP_MQTT_ALTERNATIVE_NAME, value);
                                    final var size = setup.getByteSize(HOST_HTTP_MQTT_SIZE, value);
                                    final var time = setup.getLong(HOST_HTTP_MQTT_TIME, value);
                                    _log.debug("{} : {} : {} : {} : {}", bindings, href, alternativeName, size, time);
                                    addEntry(manager, resultList, rootDirectory, targetDirectory, href, level, pattern,
                                            counter, alternativeName, size, time,
                                            setup.getString(HOST_HTTP_MQTT_BODY, value),
                                            setup.getBoolean(HOST_HTTP_MQTT_ADD_PAYLOAD, value)
                                                    ? Base64.getEncoder().encodeToString(message.getPayload()) : "");
                                } else {
                                    _log.debug("Notification ignored (no href found): {}", topic);
                                }
                                return null;
                            });
                        } catch (final Throwable t) {
                            if (profile != null) {
                                _log.warn("Notification rejected by profile {} ({})", profile.name(),
                                        t.getClass().getSimpleName());
                                resultList.add("err:Notification rejected by profile " + profile.name());
                            } else {
                                _log.debug("Notification ignored (href resolution error): {}", topic, t);
                            }
                        }
                    }

                    @Override
                    public void disconnected(final MqttDisconnectResponse arg0) {
                        _log.debug("disconnected (returnCode={})", arg0.getReturnCode());
                    }

                    @Override
                    public void connectComplete(final boolean error, final String url) {
                        _log.debug("Connect complete: {} (error={})", url, error);
                    }

                    @Override
                    public void authPacketArrived(final int arg0, final MqttProperties arg1) {
                        if (getDebug()) {
                            _log.debug("Auth packet arrived: {} -> {}", arg0, arg1);
                        }
                    }

                    @Override
                    public void deliveryComplete(final IMqttToken arg0) {
                        if (getDebug()) {
                            _log.debug("Delivery complete: {}", arg0);
                        }
                    }
                });
                _log.debug("Connecting to broker {}", brokerUrl);
                mqttSubscriber.connect(connOpts);
                mqttSubscriber.subscribe(directory, getSetup().getInteger(HOST_HTTP_MQTT_QOS)); // QoS=1
                Thread.sleep(getSetup().getDuration(HOST_HTTP_MQTT_AWAIT).toMillis());
                mqttSubscriber.disconnect();
                disconnected = true;
                _log.debug("Disconnected from broker");
            } catch (final Throwable e) {
                _log.warn("Connecting to broker {}", brokerUrl, e);
                final var cause = e.getCause();
                throw new IOException((cause != null ? cause : e).getMessage());
            } finally {
                if (mqttSubscriber != null) {
                    try {
                        mqttSubscriber.close(!disconnected);
                    } catch (final Throwable t) {
                        _log.warn("Closing broker {}", brokerUrl, t);
                    }
                }
            }
        } else {
            // This is an HTTP/S server.
            if (getSetup().getBoolean(HOST_HTTP_URL_IS_FILE)) {
                // The URL itself is the file — issue a single HEAD/GET to get size and date,
                // then emit one FTP-like listing entry without crawling any directory.
                _log.debug("urlIsFile: treating URL as direct file: {}", directory);
                final var ownerUser = isNotEmpty(username) ? username : "nouser";
                final var ownerGroup = isNotEmpty(username) ? username : "nogroup";
                final var forcedName = getSetup().getString(HOST_HTTP_URL_IS_FILE_NAME);
                final var entry = getElement("", directory, ownerUser, ownerGroup,
                        isNotEmpty(forcedName) ? forcedName : null, null, null);
                if (!entry.hasError()) {
                    final var element = decodePath(getSetup().getBoolean(HOST_HTTP_ENCODE_URL),
                            entry.getFtpList(rootDirectory));
                    if (isEmpty(pattern) || entry.name.matches(pattern)) {
                        _log.debug("urlIsFile adding entry: {}", element);
                        resultList.add(element);
                        listSize++;
                    } else if (getDebug()) {
                        _log.debug("urlIsFile discarding {} (wrong-pattern)", entry.name);
                    }
                } else {
                    _log.warn("urlIsFile HEAD failed for {}: {}", directory, entry.getError());
                }
                _log.debug("{} line(s) selected", listSize);
                return;
            }
            // Should we append a '/' at the end of the URL?
            // If specified, apply the requested behaviour; otherwise, determine
            // automatically: append '/' if the directory does not contain '?' and does not
            // end with '.html/', '.htm/', or '.txt/'.
            final boolean shouldAppendSlash = getSetup().getOptionalBoolean(HOST_HTTP_URLDIR)
                    .orElse(directory.indexOf("?") == -1 && !directory.endsWith(".html/")
                            && !directory.endsWith(".htm/") && !directory.endsWith(".txt/"));
            if (shouldAppendSlash) {
                // Make sure we have a / at the end of the URL
                if (!directory.isEmpty() && !directory.endsWith("/")) {
                    directory += "/";
                }
            } else {
                // Make sure we don't have a / at the end of the URL
                directory = directory.replaceAll("/+$", "");
            }
            // At this stage the directory should have a correct format!
            _log.debug("List{}{}", !directory.isEmpty() ? " " + directory : "",
                    isNotEmpty(pattern) ? " (" + pattern + ")" : "");
            if (getSetup().getBoolean(HOST_HTTP_DODIR)) {
                // We have to do a listing of the files with a GET!
                final var maxSize = getSetup().getByteSize(HOST_HTTP_MAX_SIZE).size();
                final HttpUriRequestBase request = new HttpGet(
                        encodePath(getSetup().getBoolean(HOST_HTTP_ENCODE_URL), directory));
                ClassicHttpResponse getResponse = null;
                try {
                    getResponse = execute(targetHttpHost, request, 200);
                    final var entity = getResponse.getEntity();
                    if ((entity == null) || (entity.getContentLength() >= maxSize)) {
                        throw new IOException("Couldn't get list from: " + request.getRequestUri()
                                + (entity != null ? " (length is " + entity.getContentLength() + " bytes > "
                                        + Format.formatSize(maxSize) + ")" : ""));
                    }
                    // Let's get the full content
                    final String content;
                    try {
                        content = EntityUtils.toString(entity);
                    } catch (final ParseException e) {
                        throw new IOException(e.getMessage(), e.getCause());
                    }
                    if (content != null && !content.isBlank()) {
                        if (getDebug()) {
                            _log.debug("Content: {}", content);
                        }
                        final var parser = getSetup().getString(HOST_HTTP_PARSER);
                        final var parserOptions = getSetup().getString(HOST_HTTP_PARSER_OPTIONS);
                        final ParserConfig config;
                        if (parser.equalsIgnoreCase("html")) { // Legacy processing (default)
                            config = null;
                            final var doc = Jsoup.parse(content);
                            final var select = getSetup().getString(HOST_HTTP_SELECT);
                            if (select.isEmpty()) {
                                // We are just processing line by line (e.g. ftp view with file names only)
                                _log.debug("Parsing html and extracting {} tags", select);
                                BufferedReader br = null;
                                try {
                                    final var text = getPlainText(doc);
                                    br = new BufferedReader(new StringReader(text));
                                    String line;
                                    while ((line = br.readLine()) != null) {
                                        final var filesCount = resultListSize + listSize;
                                        if (filesCount >= getSetup().getInteger(HOST_HTTP_LIST_MAX_FILES)) {
                                            _log.debug("Processed maximum number of files: {}", filesCount);
                                            break;
                                        } else {
                                            listSize++;
                                            addEntry(manager, resultList, rootDirectory, directory, line, level,
                                                    pattern, counter, null, null, null, null, null);
                                        }
                                    }
                                } finally {
                                    if (br != null) {
                                        br.close();
                                    }
                                }
                            } else {
                                // We are only extracting specified tags (e.g. a[href])
                                final var attribute = getSetup().getString(HOST_HTTP_ATTRIBUTE);
                                _log.debug("Parsing {} elements (using {})", select, attribute);
                                for (final Element element : doc.select(select)) {
                                    final var filesCount = resultListSize + listSize;
                                    if (filesCount >= getSetup().getInteger(HOST_HTTP_LIST_MAX_FILES)) {
                                        _log.debug("Processed maximum number of files: {}", filesCount);
                                        break;
                                    }
                                    final var href = !attribute.isEmpty() ? element.attr(attribute) : element.text();
                                    try {
                                        final var line = resolveHref(
                                                (directory != null && !directory.isEmpty() && !directory.endsWith("/"))
                                                        ? directory + "/" : directory,
                                                href);
                                        listSize++;
                                        addEntry(manager, resultList, rootDirectory, directory, line, level, pattern,
                                                counter, null, null, null, null, null);
                                    } catch (final URISyntaxException e) {
                                        if (getDebug()) {
                                            _log.debug("Resolving HREF {} -> {}", directory, href, e);
                                        }
                                    }
                                }
                            }
                        } else if (java.util.Set.of("csv", "json", "xml", "stac", "s3")
                                .contains(parser.toLowerCase(java.util.Locale.ROOT))) {
                            config = ParserConfig.forHttpListing(parser, parserOptions);
                        } else if (parser.equalsIgnoreCase("script")) {
                            config = null;
                        } else {
                            config = null;
                        }
                        if (config != null) {
                            try {
                                for (final var result : listingEngine.process(config, content)) {
                                    if (result.link != null && !result.link.isBlank()) {
                                        listSize++;
                                        final var altName = isNotEmpty(result.name) ? result.name : null;
                                        final var entrySize = result.size >= 0 ? ByteSize.of(result.size) : null;
                                        final var entryDate = result.time >= 0 ? result.time : null;
                                        addEntry(manager, resultList, rootDirectory, directory, result.link, level,
                                                pattern, counter, altName, entrySize, entryDate, null, null);
                                    }
                                }
                            } catch (final Exception e) {
                                throw new IOException(
                                        "Unable to parse " + config.getType() + " listing: " + e.getMessage(), e);
                            }
                        }
                    }
                } finally {
                    closeResponse(getResponse);
                }
            } else {
                // No listing required, the document we are interested in is the current URL!
                if (getDebug()) {
                    _log.debug("Adding directory: {}", directory);
                }
                addEntry(manager, resultList, rootDirectory, directory, directory, level, pattern, counter, null, null,
                        null, null, null);
            }
        }
        // Now we have the listing!
        _log.debug("{} line(s) selected", listSize);

    }

    /**
     * Resolves an href relative to the current URL or path.
     *
     * @param currentUrl
     *            the current URL or path (can be root-relative or full URL)
     * @param href
     *            the href to resolve (can be relative or absolute)
     *
     * @return the resolved path or URL
     *
     * @throws URISyntaxException
     *             if the URL is invalid
     */
    public static String resolveHref(final String currentUrl, final String href) throws URISyntaxException {
        return new URI(currentUrl).resolve(href).toString();
    }

    /**
     * The Class ListThread. Listing meant to be used in multiple instances in parallel!
     */
    final class ListThread extends ExecutorRunnable {

        /** The manager. */
        final ExecutorManager<ListThread> manager;

        /** The result list. */
        final ProcessEntry resultList;

        /** The root directory. */
        final String rootDirectory;

        /** The directory. */
        final String currentDirectory;

        /** The name. */
        final String currentName;

        /** The level. */
        final int level;

        /** The pattern. */
        final String pattern;

        /** The alternativeName. */
        final String alternativeName;

        /** The size. */
        final ByteSize size;

        /** The date. */
        final Long date;

        /** The body. */
        final String body;

        /** The message. */
        final String message;

        final AcquisitionNotification notification;

        /**
         * Instantiates a new list thread.
         *
         * @param manager
         *            the manager
         * @param resultList
         *            the result list
         * @param rootDirectory
         *            the root directory
         * @param currentDirectory
         *            the directory
         * @param currentName
         *            the name
         * @param level
         *            the level
         * @param pattern
         *            the pattern
         * @param alternativeName
         *            the alternativeName
         * @param size
         *            the size
         * @param date
         *            the date
         * @param body
         *            the body
         * @param message
         *            the message
         */
        ListThread(final ExecutorManager<ListThread> manager, final ProcessEntry resultList, final String rootDirectory,
                final String currentDirectory, final String currentName, final int level, final String pattern,
                final String alternativeName, final ByteSize size, final Long date, final String body,
                final String message, final AcquisitionNotification notification) {
            super(manager);
            this.manager = manager;
            this.resultList = resultList;
            this.rootDirectory = rootDirectory;
            this.currentDirectory = currentDirectory;
            this.currentName = currentName;
            this.level = level;
            this.pattern = pattern;
            this.alternativeName = alternativeName;
            this.size = size;
            this.date = date;
            this.body = body;
            this.message = message;
            this.notification = notification;
        }

        /**
         * Process.
         *
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        @Override
        public void process() throws IOException {
            final var lower = currentName.toLowerCase();
            final String path;
            final String filename;
            // Is it an absolute or a relative reference?
            if (getSetup().getBoolean(HOST_HTTP_MQTT_MODE) || lower.startsWith("http://")
                    || lower.startsWith("https://") || lower.startsWith("/")) {
                // This is an absolute path, so we don't need to keep the base directory!
                path = "";
            } else {
                // This is a relative path, so we keep the base directory!
                path = currentDirectory;
            }
            filename = currentName;
            if (getDebug()) {
                _log.debug("Listing path={}, name={}", path, currentName);
            }
            final FtpEntry entry;
            final var ownerUser = isNotEmpty(username) ? username : "nouser";
            final var ownerGroup = isNotEmpty(username) ? username : "nogroup";
            if (size != null && date != null) {
                // If the date and size is available, we already have the information required
                // to build the entry, no need to connect to retrieve the date and size.
                final var pr = new PrepareRequest(filename);
                final var symLink = isNotEmpty(alternativeName);
                entry = new FtpEntry(path, symLink ? "lrwxrwxrwx" : "-rw-r--r--",
                        getSetup().get(HOST_HTTP_FTPUSER, ownerUser), getSetup().get(HOST_HTTP_FTPGROUP, ownerGroup),
                        String.valueOf(size.size()), date,
                        (pr.isAlternativeHost() ? filename : pr.getPath()) + (symLink ? " -> " + alternativeName : ""),
                        null);
            } else {
                entry = getElement(path, filename, ownerUser, ownerGroup, alternativeName, size, date);
            }
            if (!entry.hasError() && !getSetup().getBoolean(HOST_HTTP_MQTT_MODE)
                    && getSetup().getBoolean(HOST_HTTP_DODIR)) {
                if (getSetup().getBoolean(HOST_HTTP_LIST_RECURSIVE) && entry.permission.startsWith("d")
                        && !entry.name.startsWith("/")) {
                    // Let's parse this directory!
                    if (level <= getSetup().getInteger(HOST_HTTP_LIST_MAX_DIRS)) {
                        list(manager, resultList, rootDirectory, currentDirectory + "/" + entry.name, pattern,
                                level + 1);
                    } else {
                        _log.warn("Discarding {} (max-directory): {}", entry.fullName, level);
                    }
                } else // This is a new entry!
                if (!rootDirectory.startsWith(entry.fullName)) {
                    processEntry(entry);
                } else {
                    if (getDebug()) {
                        _log.debug("Discarding {} (root-directory)", entry.fullName);
                    }
                }
            } else {
                processEntry(entry);
            }
        }

        /**
         * Process entry.
         *
         * @param entry
         *            the entry
         *
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        private void processEntry(final FtpEntry entry) throws IOException {
            final var element = decodePath(getSetup().getBoolean(HOST_HTTP_ENCODE_URL),
                    entry.getFtpList(rootDirectory));
            if (isEmpty(pattern) || entry.name.matches(pattern)) {
                _log.debug("Adding ftp entry: {} => {}", currentName, element);
                final var hasError = entry.hasError();
                final var theMessage = isEmpty(message) ? "" : message;
                resultList.add(hasError ? "err:" + element + " (exception: " + entry.getError() + ")"
                        : AcquisitionListing.format(element, body, theMessage, notification));
            } else if (getDebug()) {
                _log.debug("Discarding {} (wrong-pattern) - {} != {}", entry.fullName, entry.name, pattern);
            }
        }
    }

    /**
     * Since httpclient5 5.6, {@code RedirectExec} refuses to follow a redirect to a different authority
     * (scheme/host/port) at all whenever {@link org.apache.hc.client5.http.protocol.RedirectStrategy#isRedirectAllowed}
     * returns {@code false} - which it now does, by default, whenever the request carries a non-"sensitive"
     * {@code Authorization}/{@code Cookie} header, including one added automatically by the cookie store rather than by
     * this module (e.g. a session cookie picked up from an earlier response on the same connection) - it leaves the
     * redirect response (e.g. a {@code 301}/{@code 303}) unfollowed instead of silently stripping the header and
     * proceeding. Many data providers legitimately redirect an authenticated/session-cookied request to a different
     * host (a presigned storage URL, an https upgrade on a different port, a CDN, etc.), so this simply restores the
     * permissive behaviour every httpclient5 version before 5.6 always had, used whenever
     * {@code http.allowCrossAuthorityAuthRedirect} (on by default) is enabled on the Host - see {@link #connect}.
     * Marking only the specific headers this module itself sets as "sensitive" was tried first but does not cover
     * headers httpclient5 adds on its own (e.g. that automatic session cookie), so this overrides the check itself
     * instead.
     */
    private static final class CrossAuthorityRedirectStrategy extends DefaultRedirectStrategy {
        @Override
        public boolean isRedirectAllowed(final HttpHost currentTarget, final HttpHost newTarget,
                final HttpRequest request, final HttpContext context) {
            return true;
        }
    }

    private void listAviso(final ProcessEntry output, final String directory, final String pattern) throws IOException {
        final var setup = getSetup();
        if (setup.getBoolean(HOST_HTTP_MQTT_MODE) || !setup.getBoolean(HOST_HTTP_FTP_LIKE))
            throw new IOException("Aviso acquisition requires http.ftpLike=yes and http.mqttMode=no");
        try {
            final var base = URI.create(setup.getString(ECtransOptions.HOST_HTTP_AVISO_URL));
            if (!"https".equals(base.getScheme()))
                throw new IOException("Aviso acquisition requires HTTPS");
            final var after = setup.getString(ECtransOptions.HOST_HTTP_AVISO_CURSOR);
            final var config = new AvisoDiscovery.Config(base,
                    setup.getString(ECtransOptions.HOST_HTTP_AVISO_DESTINATION),
                    setup.get(ECtransOptions.HOST_HTTP_AVISO_SOURCE_ID, base.toString()), directory,
                    after.isEmpty() ? -1 : Long.parseLong(after),
                    Long.parseLong(setup.getString(ECtransOptions.HOST_HTTP_AVISO_INVENTORY_AT)),
                    setup.getDuration(ECtransOptions.HOST_HTTP_AVISO_RECONCILE).toMillis(),
                    setup.getInteger(ECtransOptions.HOST_HTTP_AVISO_MAX_EVENTS),
                    setup.getInteger(HOST_HTTP_LIST_MAX_FILES), setup.getInteger(HOST_HTTP_LIST_MAX_DIRS), pattern);
            new AvisoDiscovery(config, (uri, body) -> {
                final var prepared = new PrepareRequest(uri.toString());
                final HttpUriRequestBase request;
                if (body == null) {
                    request = new HttpGet(prepared.getPath());
                    request.setHeader("Accept", "application/json");
                } else {
                    final var post = new HttpPost(prepared.getPath());
                    post.setEntity(
                            new org.apache.hc.core5.http.io.entity.StringEntity(body, ContentType.APPLICATION_JSON));
                    request = post;
                    request.setHeader("Accept", "text/event-stream");
                }
                final var response = execute(prepared.getHttpHost(), request, 200, 410);
                // Bounded replay can finish before the HTTP stream; discard without draining it.
                return new AvisoDiscovery.Response(response.getCode(),
                        response.getEntity() == null ? null : response.getEntity().getContent(),
                        () -> CloseableHttpResponse.adapt(response).close(CloseMode.IMMEDIATE));
            }, output::add).discover();
        } catch (final IllegalArgumentException e) {
            throw new IOException("Invalid Aviso acquisition settings", e);
        }
    }

    private String gribIndexUrl() throws IOException {
        if (!getSetup().getBoolean(HOST_HTTP_FTP_LIKE) || getSetup().getBoolean(HOST_HTTP_MQTT_MODE)
                || getSetup().getBoolean(ECtransOptions.HOST_HTTP_AVISO_MODE)) {
            throw new IOException("GRIB index mode requires ftpLike=yes and MQTT and Aviso modes disabled");
        }
        final var url = getSetup().getString(ECtransOptions.HOST_HTTP_GRIB_INDEX_URL);
        if (isNotEmpty(url)) {
            gribIndexOnOrigin(url);
        }
        return url;
    }

    private String gribIndexOnOrigin(final String url) throws IOException {
        GribIndex.dataUri(url);
        final var uri = URI.create(url);
        final int port = uri.getPort() < 0 ? ("https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80) : uri.getPort();
        if (!uri.getScheme().equalsIgnoreCase(targetHttpHost.getSchemeName())
                || !uri.getHost().equalsIgnoreCase(targetHttpHost.getHostName()) || port != targetHttpHost.getPort()) {
            throw new IOException("GRIB index URL must use the configured HTTP origin");
        }
        return targetHttpHost.toURI() + uri.getRawPath();
    }

    private PrepareRequest gribRequest(final URI uri) throws IOException {
        if (rotatingCredential) {
            final int port = uri.getPort() < 0 ? ("https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80) : uri.getPort();
            if (!"https".equalsIgnoreCase(uri.getScheme()) || !host.equalsIgnoreCase(uri.getHost())
                    || port != targetHttpHost.getPort()) {
                throw new IOException("Vault-backed credential target changed");
            }
            return new PrepareRequest(uri.getRawPath());
        }
        return new PrepareRequest(uri.toString());
    }

    private static void requireIdentityEncoding(final ClassicHttpResponse response) throws IOException {
        for (final var header : response.getHeaders("Content-Encoding")) {
            if (!"identity".equalsIgnoreCase(header.getValue().trim())) {
                throw new IOException("Encoded GRIB index or range response is not supported");
            }
        }
    }

    private List<GribIndex.Entry> fetchGribIndex(final String url, final boolean embeddedPath, final String source)
            throws IOException {
        final var prepared = gribRequest(URI.create(url));
        final var request = new HttpGet(prepared.getPath());
        request.setHeader("Accept-Encoding", "identity");
        final var response = execute(prepared.getHttpHost(), request, 200);
        try {
            requireIdentityEncoding(response);
            final var entity = response.getEntity();
            final var limit = Math.min(GribIndex.MAX_BYTES, getSetup().getByteSize(HOST_HTTP_MAX_SIZE).size());
            if (entity == null || limit <= 0 || entity.getContentLength() > limit) {
                throw new IOException("Missing or oversized GRIB index");
            }
            return GribIndex.read(url, entity.getContent(), limit, embeddedPath, source);
        } finally {
            CloseableHttpResponse.adapt(response).close(CloseMode.IMMEDIATE);
        }
    }

    private void listGribIndex(final ProcessEntry output, final String directory, final String pattern)
            throws IOException {
        final var fixedUrl = gribIndexUrl();
        final var canonical = gribIndexOnOrigin(directory);
        if (isNotEmpty(fixedUrl) && !fixedUrl.equals(directory)) {
            throw new IOException("GRIB index Directory must equal http.gribIndexUrl");
        }
        final var url = isNotEmpty(fixedUrl) ? fixedUrl : canonical;
        final var criteria = GribIndex.criteria(getSetup().getString(ECtransOptions.HOST_HTTP_GRIB_INDEX_SELECT));
        final var entries = fetchGribIndex(url, isEmpty(fixedUrl), null);
        final var selected = new ArrayList<GribIndex.Entry>();
        final int max = getSetup().getInteger(HOST_HTTP_LIST_MAX_FILES);
        if (max <= 0) {
            throw new IOException("GRIB index listMaxFiles must be positive");
        }
        for (final var entry : entries) {
            if (GribIndex.matches(entry, criteria) && (isEmpty(pattern) || entry.source().matches(pattern))) {
                selected.add(entry);
                if (selected.size() > max) {
                    throw new IOException("GRIB index selection exceeds listMaxFiles");
                }
            }
        }
        for (final var entry : selected) {
            output.add(Format.getFtpList("-rw-r--r--", "http", "http", Long.toString(entry.length()), 946684800000L,
                    entry.source()));
        }
    }

    private record ResolvedGribIndexEntry(String indexUrl, GribIndex.Entry entry) {
    }

    private ResolvedGribIndexEntry resolveGribIndexEntry(final String name) throws IOException {
        final var fixedUrl = gribIndexUrl();
        final boolean embeddedPath = isEmpty(fixedUrl);
        final String url;
        if (embeddedPath) {
            final var path = GribIndex.sourcePath(name);
            url = gribIndexOnOrigin(targetHttpHost.toURI() + path);
        } else {
            if (!name.matches("/grib-index/[A-Za-z0-9_-]{1,32}-[0-9a-f]{64}\\.grib2")) {
                throw new IOException("Invalid GRIB index source identity");
            }
            url = fixedUrl;
        }
        final var entry = fetchGribIndex(url, embeddedPath, name).stream().filter(e -> e.source().equals(name))
                .findFirst().orElseThrow(() -> new IOException("GRIB index record changed or is no longer available"));
        return new ResolvedGribIndexEntry(url, entry);
    }

    private InputStream getGribIndexEntry(final String name) throws IOException {
        final var resolved = resolveGribIndexEntry(name);
        final var entry = resolved.entry();
        final var prepared = gribRequest(GribIndex.dataUri(resolved.indexUrl()));
        final var request = new HttpGet(prepared.getPath());
        final var end = entry.offset() + entry.length() - 1;
        request.setHeader("Range", "bytes=" + entry.offset() + "-" + end);
        request.setHeader("Accept-Encoding", "identity");
        final var response = execute(prepared.getHttpHost(), request, 206);
        try {
            requireIdentityEncoding(response);
            final var ranges = response.getHeaders("Content-Range");
            final var lengths = response.getHeaders("Content-Length");
            final var entity = response.getEntity();
            if (ranges.length != 1 || lengths.length != 1 || entity == null
                    || !lengths[0].getValue().equals(Long.toString(entry.length()))
                    || entity.getContentLength() != entry.length()) {
                throw new IOException("Invalid GRIB range response length");
            }
            final var match = java.util.regex.Pattern.compile("bytes ([0-9]+)-([0-9]+)/([0-9]+)")
                    .matcher(ranges[0].getValue());
            try {
                if (!match.matches() || Long.parseLong(match.group(1)) != entry.offset()
                        || Long.parseLong(match.group(2)) != end || Long.parseLong(match.group(3)) <= end) {
                    throw new IOException("Invalid GRIB Content-Range");
                }
            } catch (final NumberFormatException e) {
                throw new IOException("Invalid GRIB Content-Range", e);
            }
            httpInput = new FilterInputStream(entity.getContent()) {
                private long remaining = entry.length();
                private boolean verified;
                private boolean closed;

                @Override
                public int read() throws IOException {
                    final byte[] one = new byte[1];
                    return read(one, 0, 1) == -1 ? -1 : one[0] & 0xff;
                }

                @Override
                public int read(final byte[] buffer, final int offset, final int length) throws IOException {
                    java.util.Objects.checkFromIndexSize(offset, length, buffer.length);
                    if (length == 0) {
                        return 0;
                    }
                    try {
                        if (remaining == 0) {
                            if (!verified) {
                                verified = true;
                                if (in.read() != -1) {
                                    throw new IOException("GRIB range response has extra bytes");
                                }
                            }
                            return -1;
                        }
                        final var n = in.read(buffer, offset, (int) Math.min(remaining, length));
                        if (n == -1) {
                            throw new IOException("Truncated GRIB range response");
                        }
                        remaining -= n;
                        return n;
                    } catch (final IOException e) {
                        close();
                        throw e;
                    }
                }

                @Override
                public long skip(final long count) throws IOException {
                    long skipped = 0;
                    final var buffer = new byte[8192];
                    while (skipped < count) {
                        final var n = read(buffer, 0, (int) Math.min(buffer.length, count - skipped));
                        if (n == -1) {
                            break;
                        }
                        skipped += n;
                    }
                    return skipped;
                }

                @Override
                public boolean markSupported() {
                    return false;
                }

                @Override
                public synchronized void mark(final int readLimit) {
                    // This forward-only range stream cannot be rewound.
                }

                @Override
                public synchronized void reset() throws IOException {
                    throw new IOException("GRIB range stream does not support reset");
                }

                @Override
                public void close() throws IOException {
                    if (!closed) {
                        closed = true;
                        CloseableHttpResponse.adapt(response).close(CloseMode.IMMEDIATE);
                    }
                }
            };
            setAttribute("remote.fileName", name);
            return httpInput;
        } catch (final IOException | RuntimeException e) {
            CloseableHttpResponse.adapt(response).close(CloseMode.IMMEDIATE);
            throw e;
        }
    }

    /**
     * Execute the http request with an open streaming response. Ensures the request URI is absolute by resolving
     * against the provided targetHost.
     *
     * @param targetHost
     *            the target host
     * @param httpRequest
     *            the http request
     * @param acceptedStatusCodes
     *            the accepted status codes
     *
     * @return the http entity
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private ClassicHttpResponse execute(final HttpHost targetHost, final HttpUriRequestBase httpRequest,
            final Integer... acceptedStatusCodes) throws IOException {
        try {
            for (final String key : headersList.keySet().toArray(new String[0])) {
                final var value = headersList.get(key);
                if (getSetup().getBoolean(ECtransOptions.HOST_HTTP_GRIB_INDEX_MODE) && "Range".equalsIgnoreCase(key)) {
                    continue;
                }
                if ((getSetup().getBoolean(ECtransOptions.HOST_HTTP_AVISO_MODE)
                        || getSetup().getBoolean(ECtransOptions.HOST_HTTP_GRIB_INDEX_MODE))
                        && ("Accept".equalsIgnoreCase(key) || "Accept-Encoding".equalsIgnoreCase(key))
                        && httpRequest.containsHeader(key)) {
                    continue;
                }
                httpRequest.setHeader(key, value);
            }
            // Ensure absolute URI (deprecated overloads with target host are avoided)
            makeAbsoluteUriIfNeeded(targetHost, httpRequest);
            if (getDebug()) {
                _log.debug("Processing {}: {} (version={})", httpRequest.getMethod(), httpRequest.getRequestUri(),
                        httpRequest.getVersion());
                for (final Header header : httpRequest.getHeaders()) {
                    _log.debug("Request Header: {}={}", header.getName(), header.getValue());
                }
            }
            final var context = HttpClientContext.create();
            if (authCache != null) {
                context.setAuthCache(authCache);
            }
            if (cookieStore != null) {
                context.setCookieStore(cookieStore);
            }
            final var maxRateLimitRetries = getSetup().getInteger(HOST_HTTP_RATE_LIMIT_RETRY_COUNT);
            for (var attempt = 0;; attempt++) {
                // Rate-limiting: never start a request less than "http.minRequestInterval" after the previous one,
                // across all threads sharing this module instance (e.g. concurrent listing).
                paceRequest();
                // Redirect, cookie and authentication handling is automatic.
                final var httpResponse = httpClient.executeOpen(targetHost, httpRequest, context);
                if (getDebug()) {
                    _log.debug("Protocol version: {}", httpResponse.getVersion());
                }
                final var statusCode = httpResponse.getCode();
                if (getDebug()) {
                    _log.debug("Response status: {} {}", statusCode, httpResponse.getReasonPhrase());
                    for (final Header header : httpResponse.getHeaders()) {
                        _log.debug("Response Header: {}={}", header.getName(), header.getValue());
                    }
                }
                final var accepted = acceptedStatusCodes == null || acceptedStatusCodes.length == 0
                        || Arrays.stream(acceptedStatusCodes).anyMatch(code -> code == statusCode);
                if (!accepted) {
                    if ((statusCode == 429 || statusCode == 503) && attempt < maxRateLimitRetries
                            && isRetriable(httpRequest)) {
                        final var wait = getRateLimitWaitDuration(httpResponse, attempt);
                        _log.warn(
                                "Received {} for {} ({}); waiting {} before retry {}/{} (rate-limit/overload protection)",
                                statusCode, httpRequest.getRequestUri(), httpResponse.getReasonPhrase(), wait,
                                attempt + 1, maxRateLimitRetries);
                        if (getSetup().getBoolean(ECtransOptions.HOST_HTTP_GRIB_INDEX_MODE)) {
                            CloseableHttpResponse.adapt(httpResponse).close(CloseMode.IMMEDIATE);
                        } else {
                            closeResponse(httpResponse);
                        }
                        sleepUninterruptibly(wait);
                        continue;
                    }
                    if (getSetup().getBoolean(ECtransOptions.HOST_HTTP_GRIB_INDEX_MODE)) {
                        CloseableHttpResponse.adapt(httpResponse).close(CloseMode.IMMEDIATE);
                    } else {
                        closeResponse(httpResponse);
                    }
                    throw new IOException("Error " + statusCode + " " + httpResponse.getReasonPhrase());
                }
                return httpResponse;
            }
        } catch (final Throwable t) {
            _log.warn("Processing {}", httpRequest.getRequestUri(), t);
            throw new IOException(Format.getMessage(t));
        }
    }

    /**
     * Whether the given request can safely be resent as-is after a {@code 429}/{@code 503} rate-limit wait: requests
     * without a body (GET/HEAD/DELETE) are always safe; requests with a body (PUT/POST) are only safe if the entity
     * declares itself repeatable (e.g. backed by a byte array or file, not a single-use stream).
     */
    private static boolean isRetriable(final HttpUriRequestBase httpRequest) {
        final var entity = httpRequest.getEntity();
        return entity == null || entity.isRepeatable();
    }

    /**
     * Enforces {@link #HOST_HTTP_MIN_REQUEST_INTERVAL} pacing by blocking the current thread, if necessary, until the
     * next reserved send slot is reached. No-op (returns immediately) when the option is unset/zero.
     */
    private void paceRequest() throws IOException {
        final var interval = getSetup().getDuration(HOST_HTTP_MIN_REQUEST_INTERVAL);
        if (interval == null || interval.isZero() || interval.isNegative()) {
            return;
        }
        final var intervalMillis = interval.toMillis();
        long mySlot;
        while (true) {
            final var previousSlot = nextRequestSlotMillis.get();
            final var now = System.currentTimeMillis();
            mySlot = Math.max(previousSlot, now);
            if (nextRequestSlotMillis.compareAndSet(previousSlot, mySlot + intervalMillis)) {
                break;
            }
        }
        sleepUninterruptibly(Duration.ofMillis(mySlot - System.currentTimeMillis()));
    }

    /**
     * Computes how long to wait before retrying a {@code 429}/{@code 503} response: honors the server's
     * {@code Retry-After} header (seconds or HTTP-date form) when {@link #HOST_HTTP_HONOR_RETRY_AFTER} is enabled and
     * the header is present, otherwise falls back to an exponential backoff (with up to 20% jitter) based on
     * {@link #HOST_HTTP_RATE_LIMIT_BACKOFF} and the current attempt number. Either way, the result is capped by
     * {@link #HOST_HTTP_MAX_RETRY_AFTER}.
     */
    private Duration getRateLimitWaitDuration(final ClassicHttpResponse httpResponse, final int attempt)
            throws IOException {
        final var maxWait = getSetup().getDuration(HOST_HTTP_MAX_RETRY_AFTER);
        if (getSetup().getBoolean(HOST_HTTP_HONOR_RETRY_AFTER)) {
            final var header = httpResponse.getFirstHeader("Retry-After");
            if (header != null) {
                final var value = header.getValue();
                try {
                    // "Retry-After: 120" (delta-seconds)
                    final var seconds = Long.parseLong(value.trim());
                    return min(Duration.ofSeconds(Math.max(0, seconds)), maxWait);
                } catch (final NumberFormatException e) {
                    // "Retry-After: <HTTP-date>"
                    try {
                        final var retryAt = java.time.ZonedDateTime.parse(value.trim(),
                                java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME);
                        final var millis = retryAt.toInstant().toEpochMilli() - System.currentTimeMillis();
                        return min(Duration.ofMillis(Math.max(0, millis)), maxWait);
                    } catch (final Exception ignored) {
                        // Fall through to the exponential backoff below.
                    }
                }
            }
        }
        final var base = getSetup().getDuration(HOST_HTTP_RATE_LIMIT_BACKOFF);
        final var exponential = base.multipliedBy(1L << Math.min(attempt, 16));
        final var jitterFactor = 1.0 + ThreadLocalRandom.current().nextDouble(0.0, 0.2);
        final var withJitter = Duration.ofMillis((long) (exponential.toMillis() * jitterFactor));
        return min(withJitter, maxWait);
    }

    /** Returns the smaller of the two durations. */
    private static Duration min(final Duration a, final Duration b) {
        return a.compareTo(b) <= 0 ? a : b;
    }

    /** Sleeps for the given duration, restoring the interrupt flag (without throwing) if interrupted. */
    private static void sleepUninterruptibly(final Duration duration) {
        final var millis = duration.toMillis();
        if (millis <= 0) {
            return;
        }
        try {
            Thread.sleep(millis);
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * If the request URI is relative (path-only), make it absolute using the target host.
     *
     * @throws URISyntaxException
     */
    private static void makeAbsoluteUriIfNeeded(final HttpHost targetHost, final HttpUriRequestBase request)
            throws URISyntaxException {
        final var uri = request.getUri();
        if (uri.isAbsolute()) {
            return;
        }
        final var sb = new StringBuilder();
        sb.append(targetHost.getSchemeName()).append("://").append(targetHost.getHostName());
        if (targetHost.getPort() > 0) {
            sb.append(":").append(targetHost.getPort());
        }
        // Do NOT re-encode; reuse the raw string the user passed
        sb.append(uri.toString());
        request.setUri(new URI(sb.toString()));
    }

    /**
     * Gets the setup. Utility call to get the ECtransSetup and check if the module is not closed!
     *
     * @return the setup
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private ECtransSetup getSetup() throws IOException {
        if (closed.get()) {
            throw new IOException("Module closed");
        }
        return currentSetup;
    }

    /**
     * Checks whether the bearer token cached in the setup has expired (or is about to expire within the configured
     * lookahead window) and, if so, calls the user-defined {@code getAuthToken()} function from the script section to
     * obtain a fresh token. The refresh is serialised within the JVM on a per-host basis; across JVMs the existing
     * optimistic-concurrency mechanism in {@code MasterServer.updateData()} prevents duplicate persists.
     *
     * <p>
     * The function is only invoked when the script content is non-empty <em>and</em> it contains the configured
     * function name (default: {@code getAuthToken}). When a token is successfully refreshed the following setup fields
     * are updated so that the change is written back to the master at the end of the transfer:
     * <ul>
     * <li>{@code http.tokenHeader} value in {@code http.headers} — replaced with the new token</li>
     * <li>{@code http.tokenExpiry} — set to the {@code expiresAt} epoch-ms returned by the function</li>
     * <li>{@code ectrans.lastupdate} — bumped so that {@code MasterServer.updateData()} accepts the write</li>
     * </ul>
     *
     * @param setup
     *            the current ECtransSetup; modified in place when a token refresh occurs
     */
    private void _refreshTokenIfNeeded(final ECtransSetup setup) {
        final var scriptContent = setup.getScriptContent();
        if (isEmpty(scriptContent)) {
            return;
        }
        final var functionName = setup.getString(HOST_HTTP_TOKEN_FUNCTION);
        if (isEmpty(functionName) || !scriptContent.contains(functionName)) {
            return;
        }
        final var lookaheadMs = setup.getInteger(HOST_HTTP_TOKEN_LOOKAHEAD) * 1000L;
        final var expiry = setup.getLong(HOST_HTTP_TOKEN_EXPIRY);
        // getLong() is a consuming read — put the value back immediately to keep it in HOS_DATA.
        if (expiry >= 0) {
            setup.set(HOST_HTTP_TOKEN_EXPIRY, expiry);
        }
        if (expiry >= 0 && System.currentTimeMillis() < expiry - lookaheadMs) {
            // Cached token is still valid — nothing to do.
            _log.debug("Cached token is still valid — nothing to do");
            return;
        }
        // Token is absent or about to expire — acquire the per-host JVM lock before refreshing.
        final var lockKey = host != null ? host : "unknown";
        final var lock = _tokenLocks.computeIfAbsent(lockKey, _ -> new Object());
        synchronized (lock) {
            // Double-checked: another thread may have refreshed the token while we were waiting.
            final var expiryNow = setup.getLong(HOST_HTTP_TOKEN_EXPIRY);
            if (expiryNow >= 0) {
                setup.set(HOST_HTTP_TOKEN_EXPIRY, expiryNow);
            }
            if (expiryNow >= 0 && System.currentTimeMillis() < expiryNow - lookaheadMs) {
                return;
            }
            _log.debug("Token absent or expiring for {}; calling {}", lockKey, functionName);
            try {
                final var _login = username;
                final var _password = password;
                final var _basicAuth = "Basic " + java.util.Base64.getEncoder()
                        .encodeToString((_login + ":" + _password).getBytes(java.nio.charset.StandardCharsets.UTF_8));
                final var setupProxy = ProxyObject.fromMap(Map.of("get", (ProxyExecutable) args -> {
                    if (args.length > 0) {
                        final var key = args[0].asString();
                        if ("http.login".equals(key))
                            return _login;
                        if ("http.password".equals(key))
                            return _password;
                        if ("http.basicAuth".equals(key))
                            return _basicAuth;
                        return setup.get(key, (String) null);
                    }
                    return null;
                }));
                final var httpProxy = ProxyObject.fromMap(Map.of("get",
                        (ProxyExecutable) args -> args.length >= 2
                                ? HttpTokenExecutor.execute("GET", args[0].asString(), args[1], null)
                                : Map.of("status", -1, "body", "missing arguments"),
                        "post",
                        (ProxyExecutable) args -> args.length >= 3
                                ? HttpTokenExecutor.execute("POST", args[0].asString(), args[1],
                                        args[2].isNull() ? null : args[2].asString())
                                : Map.of("status", -1, "body", "missing arguments")));
                final var bindings = new HashMap<String, Object>(
                        Map.of("setup", setupProxy, "http", httpProxy, "log", _log));
                // Append the function call to the script so its return value is the last evaluated expression.
                final var invocation = scriptContent + "\nreturn " + functionName + "();";
                ScriptManager.exec(setup.getScriptLanguage(), bindings, invocation, value -> {
                    final var tokenStr = setup.getString(HOST_HTTP_TOKEN_VALUE, value);
                    if (isNotEmpty(tokenStr)) {
                        // Inject the token into headersList for the current connection.
                        final var headerName = setup.getString(HOST_HTTP_TOKEN_HEADER);
                        headersList.put(headerName, tokenStr);
                        // Update the setup so the change is persisted via updateMSUser after the transfer.
                        // Rebuild http.headers: replace/add the token header line, keep all others.
                        final var sb = new StringBuilder();
                        final var existingHeaders = setup.getString(HOST_HTTP_HEADERS);
                        final var headerPrefix = headerName + ":";
                        try (final var br = new BufferedReader(new StringReader(existingHeaders))) {
                            String l;
                            while ((l = br.readLine()) != null) {
                                if (!l.startsWith(headerPrefix)) {
                                    sb.append(l).append("\n");
                                }
                            }
                        } catch (final IOException ignored) {
                        }
                        sb.append(headerPrefix).append(" ").append(tokenStr);
                        setup.set(HOST_HTTP_HEADERS, sb.toString().trim());
                        final var exp = setup.getLong(HOST_HTTP_TOKEN_EXPIRY, value);
                        if (exp > 0) {
                            setup.set(HOST_HTTP_TOKEN_EXPIRY, exp);
                            _log.debug("Token refreshed for {}; expires at {}", lockKey, exp);
                        } else {
                            // No expiry returned — expire immediately after this transfer.
                            setup.set(HOST_HTTP_TOKEN_EXPIRY, 0L);
                            _log.debug("Token refreshed for {} (no expiry returned)", lockKey);
                        }
                    } else {
                        _log.warn("Token function {} returned no '{}' value for {}", functionName,
                                HOST_HTTP_TOKEN_VALUE.getName(), lockKey);
                    }
                    return null;
                });
            } catch (final Exception e) {
                _log.warn("Token refresh failed for {} via {}", lockKey, functionName, e);
            }
        }
    }

    /**
     * Static HTTP execution helper used by the token-refresh proxy bindings. Performs GET/POST requests on behalf of
     * the user-defined token script.
     */
    private static final class HttpTokenExecutor {

        static Map<String, Object> execute(final String method, final String url,
                final org.graalvm.polyglot.Value headersValue, final String body) {
            try (final var client = HttpClients.createDefault()) {
                final var request = "POST".equals(method) ? new HttpPost(url) : new HttpGet(url);
                if (headersValue != null && !headersValue.isNull() && headersValue.hasMembers()) {
                    for (final var key : headersValue.getMemberKeys()) {
                        request.setHeader(key, headersValue.getMember(key).asString());
                    }
                }
                if (body != null && request instanceof HttpPost post) {
                    post.setEntity(new org.apache.hc.core5.http.io.entity.StringEntity(body,
                            org.apache.hc.core5.http.ContentType.TEXT_PLAIN));
                }
                final var result = new HashMap<String, Object>();
                client.execute(request, response -> {
                    result.put("status", response.getCode());
                    final var entity = response.getEntity();
                    result.put("body", entity != null ? EntityUtils.toString(entity) : "");
                    return null;
                });
                return result;
            } catch (final Exception e) {
                return Map.of("status", -1, "body", e.getMessage() != null ? e.getMessage() : "");
            }
        }
    }

    /**
     * Close.
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public void close() throws IOException {
        if (closed.compareAndSet(false, true)) {
            if ((rotatingCredential || hasTransferSession()) && manager == null && mqttSubscriber == null) {
                currentStatus = "CLOSE";
                closeSessionResources(httpInput, httpClient, poolManager);
                password = null;
                headersList.clear();
                rotationClosed = true;
                return;
            }
            _log.debug("Closing module");
            currentStatus = "CLOSE";
            if (manager != null) {
                manager.stopRun();
                manager = null;
            }
            StreamPlugThread.closeQuietly(httpInput);
            StreamPlugThread.closeQuietly(poolManager);
            StreamPlugThread.closeQuietly(httpClient);
            if (mqttSubscriber != null && mqttSubscriber.isConnected()) {
                try {
                    mqttSubscriber.disconnectForcibly();
                    _log.debug("MQTT subscriber disconnected forcibly");
                } catch (final Throwable t) {
                    _log.debug("Closing MQTT subscriber", t);
                }
            }
            _log.debug("Close completed");
        } else {
            _log.debug("Already closed");
        }
    }

    /**
     * Sets the status.
     *
     * @param status
     *            the status
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private void setStatus(final String status) throws IOException {
        _log.debug("Status set to: {}", status);
        final var trace = deliveryTrace;
        if (trace != null) {
            trace.step(status);
        }
        if (closed.get()) {
            throw new IOException("Module closed");
        }
        currentStatus = status;
    }

    /** The Constant _keepAliveStrategy. */
    private static final ConnectionKeepAliveStrategy _keepAliveStrategy = (httpResponse, _) -> {
        final var it = new BasicHeaderElementIterator(httpResponse.headerIterator("Keep-Alive"));
        while (it.hasNext()) {
            final var he = it.next();
            final var param = he.getName();
            final var value = he.getValue();
            if (value != null && "timeout".equalsIgnoreCase(param)) {
                return TimeValue.ofSeconds(Long.parseLong(value));
            }
        }
        return TimeValue.ofSeconds(5);
    };
}