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
 * @author Cristina-Iulia Bucur <cristina-iulia.bucur@ecmwf.int>, ECMWF.
 * @version 6.7.9
 * @since 2024-07-01
 */

import static ecmwf.common.ectrans.ECtransOptions.HOST_ECTRANS_SOCKET_STATISTICS;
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
import static ecmwf.common.ectrans.ECtransOptions.HOST_GCS_ALLOW_EMPTY_BUCKET_NAME;
import static ecmwf.common.ectrans.ECtransOptions.HOST_GCS_BUCKET_LOCATION;
import static ecmwf.common.ectrans.ECtransOptions.HOST_GCS_BUCKET_NAME;
import static ecmwf.common.ectrans.ECtransOptions.HOST_GCS_CLIENT_EMAIL;
import static ecmwf.common.ectrans.ECtransOptions.HOST_GCS_CLIENT_ID;
import static ecmwf.common.ectrans.ECtransOptions.HOST_GCS_FTPGROUP;
import static ecmwf.common.ectrans.ECtransOptions.HOST_GCS_FTPUSER;
import static ecmwf.common.ectrans.ECtransOptions.HOST_GCS_MK_BUCKET;
import static ecmwf.common.ectrans.ECtransOptions.HOST_GCS_PARALLEL_UPLOAD;
import static ecmwf.common.ectrans.ECtransOptions.HOST_GCS_PARALLEL_UPLOAD_NUM_THREADS;
import static ecmwf.common.ectrans.ECtransOptions.HOST_GCS_PARALLEL_UPLOAD_PART_CLEANUP_EXISTING_BUCKET;
import static ecmwf.common.ectrans.ECtransOptions.HOST_GCS_PARALLEL_UPLOAD_PART_MAX_AGE;
import static ecmwf.common.ectrans.ECtransOptions.HOST_GCS_PARALLEL_UPLOAD_PART_SIZE;
import static ecmwf.common.ectrans.ECtransOptions.HOST_GCS_PORT;
import static ecmwf.common.ectrans.ECtransOptions.HOST_GCS_PREFIX;
import static ecmwf.common.ectrans.ECtransOptions.HOST_GCS_PRIVATE_KEY;
import static ecmwf.common.ectrans.ECtransOptions.HOST_GCS_PRIVATE_KEY_ID;
import static ecmwf.common.ectrans.ECtransOptions.HOST_GCS_PROJECT_ID;
import static ecmwf.common.ectrans.ECtransOptions.HOST_GCS_PROTOCOL;
import static ecmwf.common.ectrans.ECtransOptions.HOST_GCS_SCHEME;
import static ecmwf.common.ectrans.ECtransOptions.HOST_GCS_SSL_VALIDATION;
import static ecmwf.common.ectrans.ECtransOptions.HOST_GCS_CHUNK_SIZE;
import static ecmwf.common.ectrans.ECtransOptions.HOST_GCS_URL;
import static ecmwf.common.text.Util.isEmpty;
import static ecmwf.common.text.Util.isNotEmpty;

import ecmwf.common.ectrans.GeoLocationHint;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.channels.Channels;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.StringTokenizer;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.GZIPOutputStream;

import org.apache.commons.io.filefilter.WildcardFileFilter;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.google.api.client.http.HttpRequest;
import com.google.api.client.http.HttpRequestInitializer;
import com.google.api.client.http.HttpResponse;
import com.google.api.client.http.HttpTransport;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.auth.oauth2.ServiceAccountCredentials;
import com.google.cloud.ServiceOptions;
import com.google.cloud.WriteChannel;
import com.google.cloud.http.HttpTransportOptions;
import com.google.cloud.storage.Blob;
import com.google.cloud.storage.BlobId;
import com.google.cloud.storage.BlobInfo;
import com.google.cloud.storage.BlobWriteSessionConfigs;
import com.google.cloud.storage.Bucket;
import com.google.cloud.storage.BucketInfo;
import com.google.cloud.storage.ParallelCompositeUploadBlobWriteSessionConfig.BufferAllocationStrategy;
import com.google.cloud.storage.ParallelCompositeUploadBlobWriteSessionConfig.ExecutorSupplier;
import com.google.cloud.storage.Storage;
import com.google.cloud.storage.Storage.BlobListOption;
import com.google.cloud.storage.StorageException;
import com.google.cloud.storage.StorageOptions;

import ecmwf.common.ectrans.DeliveryTrace;
import ecmwf.common.ectrans.ECtransSetup;
import ecmwf.common.ectrans.TransferModule;
import ecmwf.common.rmi.ClientSocketStatistics;
import ecmwf.common.rmi.SSLClientSocketFactory;
import ecmwf.common.rmi.SocketConfig;
import ecmwf.common.technical.StreamPlugThread;
import ecmwf.common.text.Format;

/**
 * The Class GCSModule.
 */
public final class GcsModule extends TransferModule {
    private boolean rotatingCredential;
    private volatile boolean rotationClosed;
    private HttpTransport rotationApiTransport;
    private HttpTransport rotationTokenTransport;

    @Override
    public java.util.Optional<ecmwf.common.ectrans.PasswordRotation> passwordRotation() {
        return java.util.Optional.of(new ecmwf.common.ectrans.FileCredentialRotation<GcsModule>("gcs", GcsModule::new,
                java.util.Set.of(ecmwf.common.ectrans.FileCredentialRotation.STANDARD_METHOD),
                java.util.Set.of("gcs.port", "gcs.scheme", "gcs.url", "gcs.bucketName", "gcs.prefix", "gcs.projectId",
                        "gcs.clientId", "gcs.clientEmail", "gcs.sslValidation", "gcs.privateKey", "gcs.privateKeyId"),
                java.util.Set.of("bucket", "project", "account", "tokenEndpoint", "prefix")) {
            @Override
            protected void validate(final ResourceEndpoint endpoint) {
                if (!endpoint.option("bucket").matches("[a-z0-9][a-z0-9._-]{1,220}[a-z0-9]")
                        || !endpoint.option("project").matches("[a-zA-Z0-9-]{1,63}")) {
                    throw new IllegalArgumentException("Invalid approved GCS resource");
                }
                final var token = java.net.URI.create(
                        endpoint.options().getOrDefault("tokenEndpoint", "https://oauth2.googleapis.com/token"));
                if (!"https".equals(token.getScheme()) || token.getHost() == null || token.getUserInfo() != null
                        || token.getQuery() != null || token.getFragment() != null) {
                    throw new IllegalArgumentException("Invalid approved token endpoint");
                }
            }

            @Override
            protected void connect(final GcsModule module, final ResourceEndpoint endpoint, final String directory,
                    final String credential) throws Exception {
                final var bundle = object(credential);
                module.rotatingCredential = true;
                module.rotationClosed = false;
                module.currentSetup = setup();
                module.currentSetup.set(HOST_GCS_PARALLEL_UPLOAD, false);
                module.scheme = "https";
                module.projectId = endpoint.option("project");
                module.bucketName = endpoint.option("bucket");
                module.gcsprefix = endpoint.options().getOrDefault("prefix", "");
                if (!module.gcsprefix.isEmpty() && !module.gcsprefix.endsWith("/")) {
                    module.gcsprefix += "/";
                }
                final com.google.auth.oauth2.GoogleCredentials credentials;
                if ("access_token".equals(text(bundle, "type"))) {
                    final var expires = java.time.Instant.parse(text(bundle, "expiresAt"));
                    if (!expires.isAfter(java.time.Instant.now().plusSeconds(60))) {
                        throw new IOException("Credential expires too soon");
                    }
                    credentials = com.google.auth.oauth2.GoogleCredentials
                            .create(new com.google.auth.oauth2.AccessToken(text(bundle, "accessToken"),
                                    java.util.Date.from(expires)));
                } else if ("service_account".equals(text(bundle, "type"))) {
                    final var tokenEndpoint = java.net.URI.create(
                            endpoint.options().getOrDefault("tokenEndpoint", "https://oauth2.googleapis.com/token"));
                    if (!endpoint.login().equals(text(bundle, "client_id"))
                            || !module.projectId.equals(text(bundle, "project_id"))
                            || !endpoint.option("account").equals(text(bundle, "client_email"))
                            || bundle.has("token_uri") && !tokenEndpoint.toString().equals(text(bundle, "token_uri"))) {
                        throw new IOException("Credential identity changed");
                    }
                    module.rotationTokenTransport = rotationTransport(tokenEndpoint);
                    credentials = ServiceAccountCredentials.newBuilder().setClientId(text(bundle, "client_id"))
                            .setClientEmail(text(bundle, "client_email"))
                            .setPrivateKeyString(text(bundle, "private_key"))
                            .setPrivateKeyId(text(bundle, "private_key_id")).setProjectId(module.projectId)
                            .setTokenServerUri(tokenEndpoint)
                            .setHttpTransportFactory(() -> module.rotationTokenTransport)
                            .setScopes(java.util.List.of("https://www.googleapis.com/auth/devstorage.read_write"))
                            .build();
                } else {
                    throw new IOException("Unsupported GCS credential bundle");
                }
                module.rotationApiTransport = rotationTransport(endpoint.origin());
                module.gcs = StorageOptions.newBuilder().setProjectId(module.projectId)
                        .setRetrySettings(com.google.cloud.ServiceOptions.getNoRetrySettings())
                        .setHost(endpoint.origin().toString()).setCredentials(credentials)
                        .setTransportOptions(HttpTransportOptions.newBuilder()
                                .setHttpTransportFactory(() -> module.rotationApiTransport).build())
                        .setBlobWriteSessionConfig(getBlobWriteSessionConfig(module.currentSetup)).build().getService();
            }
        });
    }

    private static HttpTransport rotationTransport(final java.net.URI origin) throws Exception {
        final var tls = new org.apache.http.conn.ssl.SSLConnectionSocketFactory(javax.net.ssl.SSLContext.getDefault());
        final var registry = org.apache.http.config.RegistryBuilder.<org.apache.http.conn.socket.ConnectionSocketFactory> create()
                .register("https", tls).build();
        final var manager = new org.apache.http.impl.conn.PoolingHttpClientConnectionManager(registry);
        final var client = org.apache.http.impl.client.HttpClients.custom().setConnectionManager(manager)
                .disableRedirectHandling().disableAutomaticRetries()
                .setDefaultRequestConfig(org.apache.http.client.config.RequestConfig.custom().setConnectTimeout(30000)
                        .setSocketTimeout(60000).build())
                .addInterceptorFirst(
                        (org.apache.http.HttpRequest request, org.apache.http.protocol.HttpContext context) -> {
                            final var target = (org.apache.http.HttpHost) context
                                    .getAttribute(org.apache.http.protocol.HttpCoreContext.HTTP_TARGET_HOST);
                            if (target == null || !"https".equalsIgnoreCase(target.getSchemeName())
                                    || !origin.getHost().replace("[", "").replace("]", "")
                                            .equalsIgnoreCase(target.getHostName().replace("[", "").replace("]", ""))
                                    || (origin.getPort() < 0 ? 443 : origin.getPort()) != (target.getPort() < 0 ? 443
                                            : target.getPort())) {
                                throw new IOException("Approved GCS origin changed");
                            }
                        })
                .build();
        return new com.google.api.client.http.apache.v2.ApacheHttpTransport(client);
    }

    @Override
    public boolean isSessionClosureConfirmed() {
        return rotationClosed;
    }

    /** The Constant _log. */
    private static final Logger _log = LogManager.getLogger(GcsModule.class);

    /** {@inheritDoc} */
    @Override
    public GeoLocationHint getGeoLocationHint(final ECtransSetup setup) {
        final var region = setup.getString(HOST_GCS_BUCKET_LOCATION);
        return isNotEmpty(setup.getString(HOST_GCS_URL)) || isEmpty(region) ? null
                : new GeoLocationHint("gcs", region, null);
    }

    // GCS chunk size needs to be between 256KB and 2GB, default 5MB
    // capping the max chunk size to 50MB to prevent "Out of memory..." exceptions
    private static final long MIN_CHUNK = 256L * 1024; // 256 KB
    private static final long MAX_CHUNK = 50L * 1024 * 1024; // 50 MB

    /** The status. */
    private String currentStatus = "INIT";

    /** The gcs input. */
    private InputStream gcsInput;

    /** The scheme. */
    private String scheme = "http";

    /** The prefix. */
    private String gcsprefix = "";

    /** The project id. */
    private String projectId = null;

    /** The gcs storage. */
    private Storage gcs = null;

    /** The setup. */
    private ECtransSetup currentSetup = null;

    /** The bucket name. */
    private String bucketName = null;

    /** The closed. */
    private final AtomicBoolean closed = new AtomicBoolean(false);

    /** The socket factory. */
    private SSLClientSocketFactory socketFactory;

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
        return setup.getInteger(HOST_GCS_PORT);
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
    }

    /**
     * {@inheritDoc}
     *
     * Returns the real IP address of the remote host actually connected to, since some GCS endpoints may resolve to a
     * different IP on every lookup (e.g. anycast/load-balanced services).
     */
    @Override
    public String getConnectedRemoteAddress() {
        return socketFactory != null ? socketFactory.getLastRemoteAddress() : null;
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

        // The location is: user:password@host/bucketName
        // user: client_id, 21-digit numeric identifier
        // password: private_key_id, 40-character alphanumeric string
        // host: an IP address
        // bucketName: optional
        currentSetup = setup;
        setStatus("CONNECT");
        deliveryTrace = null;
        int pos;
        if ((pos = location.lastIndexOf("@")) == -1) {
            throw new IOException("Malformed URL ('@' not found)");
        }
        var host = location.substring(pos + 1);
        var user = location.substring(0, pos);
        if ((pos = user.indexOf(":")) == -1) {
            throw new IOException("Malformed URL (':' not found)");
        }
        final var password = user.substring(pos + 1);
        user = user.substring(0, pos);
        if ((pos = host.indexOf("/")) != -1) {
            bucketName = host.substring(pos + 1);
            host = host.substring(0, pos);
        }
        final var port = getPort(getSetup());

        scheme = setup.getString(HOST_GCS_SCHEME);
        bucketName = setup.getString(HOST_GCS_BUCKET_NAME);
        gcsprefix = setup.getString(HOST_GCS_PREFIX).trim();

        if (isNotEmpty(gcsprefix) && !gcsprefix.endsWith("/")) {
            gcsprefix += "/";
        }

        final var url = setup.get(HOST_GCS_URL, scheme + "://" + host + (port != 80 ? ":" + port : ""));
        _log.debug("GCS connection on {} ({})", url, user);

        setAttribute("remote.hostName", host);

        /* add socket statistics */
        final ClientSocketStatistics statistics;
        if (setup.getBoolean(HOST_ECTRANS_SOCKET_STATISTICS)) {
            statistics = new ClientSocketStatistics();
            setAttribute(statistics);
        } else {
            statistics = null;
        }
        final var socketConfig = new SocketConfig(statistics, "GCSSocketConfig");
        socketConfig.setDebug(getDebug());
        setup.getOptionalBoolean(HOST_ECTRANS_TCP_NO_DELAY).ifPresent(socketConfig::setTcpNoDelay);
        setup.getOptionalBoolean(HOST_ECTRANS_TCP_KEEP_ALIVE).ifPresent(socketConfig::setKeepAlive);
        setup.getOptionalBoolean(HOST_ECTRANS_TCP_TIME_STAMP).ifPresent(socketConfig::setTCPTimeStamp);
        setup.getOptionalBoolean(HOST_ECTRANS_TCP_QUICK_ACK).ifPresent(socketConfig::setTCPQuickAck);
        setup.getOptionalString(HOST_ECTRANS_TCP_CONGESTION_CONTROL).ifPresent(socketConfig::setTCPCongestion);
        setup.getOptionalInteger(HOST_ECTRANS_TCP_MAX_SEGMENT).ifPresent(socketConfig::setTCPMaxSegment);
        setup.getOptionalInteger(HOST_ECTRANS_TCP_WINDOW_CLAMP).ifPresent(socketConfig::setTCPWindowClamp);
        setup.getOptionalInteger(HOST_ECTRANS_TCP_KEEP_ALIVE_TIME).ifPresent(socketConfig::setTCPKeepAliveTime);
        setup.getOptionalInteger(HOST_ECTRANS_TCP_KEEP_ALIVE_INTERVAL).ifPresent(socketConfig::setTCPKeepAliveInterval);
        setup.getOptionalInteger(HOST_ECTRANS_TCP_KEEP_ALIVE_PROBES).ifPresent(socketConfig::setTCPKeepAliveProbes);
        setup.getOptionalInteger(HOST_ECTRANS_TCP_USER_TIMEOUT).ifPresent(socketConfig::setTCPUserTimeout);
        setup.getOptionalBoolean(HOST_ECTRANS_TCP_LINGER_ENABLE).ifPresent(enable -> {
            setup.getOptionalInteger(HOST_ECTRANS_TCP_LINGER_TIME).ifPresent(time -> {
                socketConfig.setTCPLinger(enable, time);
            });
        });

        var connected = false;

        // Record what happens during this attempt (not for the credential rotation, which has its own session).
        final var trace = new DeliveryTrace("gcs", hasTransferSession() ? DeliveryTrace.Mode.OFF
                : DeliveryTrace.Mode.of(setup.getString(HOST_ECTRANS_TRACE)));
        if (trace.getMode() != DeliveryTrace.Mode.OFF) {
            deliveryTrace = trace;
            setAttribute(trace);
            trace.line("connect " + url + " bucket=" + (isNotEmpty(bucketName) ? bucketName : "-") + " project="
                    + setup.getString(HOST_GCS_PROJECT_ID));
        }

        ServiceAccountCredentials credentials = null;

        projectId = setup.getString(HOST_GCS_PROJECT_ID);
        final var clientId = isNotEmpty(user) ? user : setup.getString(HOST_GCS_CLIENT_ID);
        final var privateKeyId = isNotEmpty(password) ? password : setup.getString(HOST_GCS_PRIVATE_KEY_ID);
        final var privateKey = setup.getString(HOST_GCS_PRIVATE_KEY); // RSA private key in PKCS8 format
        final var clientEmail = setup.getString(HOST_GCS_CLIENT_EMAIL);

        try {
            final var credentialsBuilder = ServiceAccountCredentials.newBuilder().setClientId(clientId)
                    .setClientEmail(clientEmail).setPrivateKeyString(privateKey).setPrivateKeyId(privateKeyId)
                    .setProjectId(projectId);
            if (hasTransferSession() && "https".equals(scheme) && setup.getBoolean(HOST_GCS_SSL_VALIDATION)) {
                rotationApiTransport = rotationTransport(java.net.URI.create("https://storage.googleapis.com"));
                rotationTokenTransport = rotationTransport(java.net.URI.create("https://oauth2.googleapis.com/token"));
                credentialsBuilder.setHttpTransportFactory(() -> rotationTokenTransport);
            }
            credentials = credentialsBuilder.build();

            socketFactory = socketConfig.getSSLSocketFactory(setup.getString(HOST_GCS_PROTOCOL),
                    setup.getBoolean(HOST_GCS_SSL_VALIDATION));

            // Create the custom HTTP transport with the custom SSLSocketFactory
            final HttpTransport httpTransport = rotationApiTransport != null ? rotationApiTransport
                    : new NetHttpTransport.Builder().setSslSocketFactory(socketFactory).build();

            final var transportOptions = HttpTransportOptions.newBuilder().setHttpTransportFactory(() -> httpTransport)
                    .build();
            gcs = StorageOptions.newBuilder().setProjectId(projectId).setCredentials(credentials)
                    .setTransportOptions(deliveryTrace == null ? transportOptions
                            : new TracingTransportOptions(transportOptions.toBuilder(), deliveryTrace))
                    .setBlobWriteSessionConfig(getBlobWriteSessionConfig(setup)).build().getService();

            final var applyToExistingBucket = setup.getBoolean(HOST_GCS_PARALLEL_UPLOAD_PART_CLEANUP_EXISTING_BUCKET);
            if (isNotEmpty(bucketName) && (setup.getBoolean(HOST_GCS_MK_BUCKET) || applyToExistingBucket)) {
                // The user has configured a Bucket Name!
                final var existingBucket = gcs.get(bucketName);
                if (existingBucket == null) {
                    if (setup.getBoolean(HOST_GCS_MK_BUCKET)) {
                        createBucket(bucketName);
                    }
                } else if (applyToExistingBucket) {
                    ensurePartCleanupLifecycleRule(existingBucket);
                }
            }

            connected = true;
        } catch (final Throwable t) {
            trace.line("connect failed: " + describe(t));
            _log.error("Connection failed to {}", url, t);
            throw new IOException("Connection failed to " + url + ": " + Format.getMessage(t, "", 0));
        } finally {
            if (!connected && gcs != null) {
                try {
                    gcs.close();
                } catch (final Throwable t) {
                    // Ignore!
                }
            }
        }
    }

    /**
     * Gets the bucket name and filename (object with full "path" in bucket). Return {"bucketName", "ObjectName"},
     * similar to S3
     *
     * @param name
     *            the name
     *
     * @return the string[]
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private String[] getBucketNameAndObjectName(final String name) throws IOException {
        final var token = new StringTokenizer(name == null ? "" : name.replace('\\', '/'), "/");
        final var count = token.countTokens();
        final String[] result;
        if (isNotEmpty(bucketName)) {
            // The bucket name is defined in the setup, not the path!
            if (count == 0) {
                throw new IOException("No object name specified (filename)");
            } else {
                final var fileName = token.nextToken("\0");
                result = new String[] { bucketName, gcsprefix + fileName };
            }
        } else {
            if (getSetup().getBoolean(HOST_GCS_ALLOW_EMPTY_BUCKET_NAME)) {
                result = new String[] { "", gcsprefix + token.nextToken("\0") };
            } else {
                // The name should be in the format bucketName/filename.
                if (count == 0) {
                    throw new IOException("No Bucket specified");
                } else if (count == 1) {
                    throw new IOException("No object specified (filename)");
                } else {
                    final var extractedBucketName = token.nextToken();
                    final var fileName = token.nextToken("\0");
                    result = new String[] { extractedBucketName, gcsprefix + fileName };
                }
            }
        }
        result[1] = processKey(result[1]);
        if (getDebug()) {
            _log.debug("BucketName: {}, BlobName: {}", result[0], result[1]);
        }
        return result;
    }

    /**
     * Process key. Make sure the filename does not have a starting '/'.
     *
     * @param key
     *            the key
     *
     * @return the string
     */
    private static String processKey(final String key) {
        return key.startsWith("/") ? key.substring(1) : key;
    }

    /**
     * Creates a bucket with an optional region setting. If
     * {@link ecmwf.common.ectrans.ECtransOptions#HOST_GCS_PARALLEL_UPLOAD_PART_MAX_AGE} is set, the new bucket is also
     * created with the "*.part" cleanup lifecycle rule so that any stray parallel composite upload part left behind by
     * an interrupted transfer gets deleted automatically.
     *
     * @param name
     *            the bucket name
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private void createBucket(final String name) throws IOException {
        final var region = currentSetup.getString(HOST_GCS_BUCKET_LOCATION);
        final var builder = isNotEmpty(region) ? BucketInfo.newBuilder(name).setLocation(region)
                : BucketInfo.newBuilder(name);
        currentSetup.getOptionalDuration(HOST_GCS_PARALLEL_UPLOAD_PART_MAX_AGE)
                .ifPresent(maxAge -> builder.setLifecycleRules(List.of(buildPartCleanupLifecycleRule(maxAge))));
        gcs.create(builder.build());
    }

    /**
     * Builds the Object Lifecycle rule which deletes any object whose name ends with ".part" (the suffix always used by
     * the Google Cloud Storage client library for parallel composite upload part objects, regardless of the configured
     * naming strategy) once it is older than the given duration.
     *
     * @param maxAge
     *            the maximum age a stray part object is allowed to reach before being deleted
     *
     * @return the lifecycle rule
     */
    private static BucketInfo.LifecycleRule buildPartCleanupLifecycleRule(final Duration maxAge) {
        final var ageInDays = Math.max(1, (int) Math.ceil(maxAge.toSeconds() / 86400.0));
        return new BucketInfo.LifecycleRule(BucketInfo.LifecycleRule.LifecycleAction.newDeleteAction(),
                BucketInfo.LifecycleRule.LifecycleCondition.newBuilder().setAge(ageInDays)
                        .setMatchesSuffix(List.of(".part")).build());
    }

    /**
     * Ensures the given (already existing) bucket has the "*.part" cleanup lifecycle rule configured, adding it if not
     * already present, or replacing it if a previously-added rule with a different maxAge is found. Only called when
     * {@link ecmwf.common.ectrans.ECtransOptions#HOST_GCS_PARALLEL_UPLOAD_PART_CLEANUP_EXISTING_BUCKET} is enabled, so
     * that ECPDS never silently mutates the lifecycle configuration of a bucket it does not manage unless explicitly
     * instructed to.
     *
     * @param bucket
     *            the existing bucket
     */
    private void ensurePartCleanupLifecycleRule(final Bucket bucket) {
        currentSetup.getOptionalDuration(HOST_GCS_PARALLEL_UPLOAD_PART_MAX_AGE).ifPresent(maxAge -> {
            final var newRule = buildPartCleanupLifecycleRule(maxAge);
            final var existingRules = bucket.getLifecycleRules();
            if (existingRules != null && existingRules.stream().anyMatch(newRule::equals)) {
                _log.debug("Bucket {} already has the .part cleanup lifecycle rule", bucket.getName());
                return;
            }
            try {
                final var mergedRules = new ArrayList<BucketInfo.LifecycleRule>();
                if (existingRules != null) {
                    // Keep every other rule as-is, but drop any previously-added ".part" cleanup rule (e.g. with a
                    // now-stale maxAge) so that changing the option does not keep stacking duplicate rules.
                    existingRules.stream().filter(rule -> !isPartCleanupRule(rule)).forEach(mergedRules::add);
                }
                mergedRules.add(newRule);
                gcs.update(bucket.toBuilder().setLifecycleRules(mergedRules).build());
                _log.info("Added .part cleanup lifecycle rule (maxAge={}) to existing bucket {}", maxAge,
                        bucket.getName());
            } catch (final Throwable t) {
                // Best-effort: failing to add the safety-net lifecycle rule must not prevent the module from
                // connecting/transferring.
                _log.warn("Could not add .part cleanup lifecycle rule to existing bucket {}", bucket.getName(), t);
            }
        });
    }

    /**
     * Checks if the given lifecycle rule is a "delete objects matching the .part suffix" rule, i.e. one previously
     * added by {@link #buildPartCleanupLifecycleRule(Duration)} (possibly with a different age).
     *
     * @param rule
     *            the lifecycle rule
     *
     * @return true, if this is a ".part" cleanup rule
     */
    private static boolean isPartCleanupRule(final BucketInfo.LifecycleRule rule) {
        final var condition = rule.getCondition();
        return rule.getAction() instanceof BucketInfo.LifecycleRule.DeleteLifecycleAction && condition != null
                && condition.getMatchesSuffix() != null && condition.getMatchesSuffix().equals(List.of(".part"));
    }

    /**
     * Del. If file does not exist, command still successful
     *
     * @param name
     *            the name
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public void del(final String name) throws IOException { // name can be a folder name, prefix or object name
        _log.debug("Del file {}", name);
        setStatus("DEL");

        _log.debug("Using GCS delete");
        final var bucketNameAndObject = getBucketNameAndObjectName(name);
        try {
            if (!(gcs.delete(bucketNameAndObject[0], bucketNameAndObject[1]))) {
                _log.warn("Object {} not found for deletion", name);
            }

        } catch (final Exception e) {
            _log.debug("deleteObject", e);
            throw new IOException("Deleting object " + name + ": " + Format.getMessage(e, "", 0));
        }
    }

    /**
     * Builds the {@link com.google.cloud.storage.BlobWriteSessionConfig} to use for this connection's Storage client.
     *
     * <p>
     * When {@code gcs.parallelUpload} is enabled, uploads are split into parts uploaded concurrently as temporary
     * objects, then server-side composed into the final object (Google's "parallel composite upload"). This is set once
     * at the client level (it applies to every write performed through {@link #gcs}), and is used by the
     * {@code blobWriteSession}-based upload path in the {@code put} methods below. When disabled (the default), the
     * library's normal default write session is used and behaviour is unchanged.
     *
     * @param setup
     *            the setup
     *
     * @return the blob write session config
     */
    private static com.google.cloud.storage.BlobWriteSessionConfig getBlobWriteSessionConfig(final ECtransSetup setup) {
        if (!setup.getBoolean(HOST_GCS_PARALLEL_UPLOAD)) {
            return BlobWriteSessionConfigs.getDefault();
        }
        var pcuConfig = BlobWriteSessionConfigs.parallelCompositeUpload();
        final var numThreads = setup.getInteger(HOST_GCS_PARALLEL_UPLOAD_NUM_THREADS);
        if (numThreads > 0) {
            pcuConfig = pcuConfig.withExecutorSupplier(ExecutorSupplier.fixedPool(numThreads));
        }
        final var partSize = setup.getOptionalByteSize(HOST_GCS_PARALLEL_UPLOAD_PART_SIZE);
        if (partSize.isPresent()) {
            pcuConfig = pcuConfig
                    .withBufferAllocationStrategy(BufferAllocationStrategy.simple((int) partSize.get().size()));
        }
        _log.debug("GCS parallel composite upload enabled (numThreads={}, partSize={})",
                numThreads > 0 ? numThreads : "default", partSize.isPresent() ? partSize.get().size() : "default");
        return pcuConfig;
    }

    /**
     * Waits for a parallel composite upload session to complete, surfacing any failure (e.g. a part upload or the final
     * compose call failing) as an {@link IOException}.
     *
     * @param session
     *            the blob write session
     * @param name
     *            the object name (for error messages)
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private static void waitForCompletion(final com.google.cloud.storage.BlobWriteSession session, final String name)
            throws IOException {
        try {
            session.getResult().get();
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while waiting for GCS parallel composite upload of " + name, e);
        } catch (final ExecutionException e) {
            final var cause = e.getCause() != null ? e.getCause() : e;
            throw new IOException(
                    "GCS parallel composite upload of " + name + " failed: " + Format.getMessage(cause, "", 0));
        }
    }

    /**
     * Best-effort, immediate cleanup of any leftover parallel composite upload part object for the given target object,
     * called right after a parallel composite upload fails inside this JVM (e.g. network error, disconnection,
     * interruption). This is a complement to (not a replacement for) the ".part" Object Lifecycle rule optionally
     * configured via {@link ecmwf.common.ectrans.ECtransOptions#HOST_GCS_PARALLEL_UPLOAD_PART_MAX_AGE}, which remains
     * the only safety net for a hard process/JVM kill (where no application code runs at all). Relies on the fact that
     * the Google Cloud Storage client library's default part naming strategy ({@code PartNamingStrategy.noPrefix()})
     * always names each part object as {@code <objectName>;<hash>;<partRange>.part}, i.e. the object key always starts
     * with the exact target object name followed by ';', which is what makes this a safe, non-heuristic listing prefix.
     *
     * @param bucketName
     *            the bucket name
     * @param objectName
     *            the target object name (as passed to {@link com.google.cloud.storage.BlobId#of})
     */
    private void cleanupOrphanParts(final String bucketName, final String objectName) {
        try {
            final var prefix = objectName + ";";
            var deleted = 0;
            for (final var blob : gcs.list(bucketName, BlobListOption.prefix(prefix)).iterateAll()) {
                if (blob.getName().endsWith(".part") && gcs.delete(blob.getBlobId())) {
                    deleted++;
                }
            }
            if (deleted > 0) {
                _log.info(
                        "Deleted {} orphan part object(s) for {} in bucket {} after a failed parallel composite upload",
                        deleted, objectName, bucketName);
            }
        } catch (final Throwable t) {
            // Best-effort: the lifecycle rule (if configured) remains the safety net if this fails.
            _log.warn("Could not clean up orphan part object(s) for {} in bucket {}", objectName, bucketName, t);
        }
    }

    /**
     * Checks if a chunk size was set, adjusts it to be a multiple of 256KB (as per GCS requirements) and checks if this
     * size is a valid one (between 256KB and 50MB).
     *
     * @return int Size of the chunk to be used in bytes and 0 if the default GCS chunk size (5MB) should be used.
     *
     * @throws IllegalArgumentException
     *             Signals that an invalid chunk size was provided.
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private int getValidatedChunkSize() throws IllegalArgumentException, IOException {
        return getSetup().getOptionalByteSize(HOST_GCS_CHUNK_SIZE).map(chunkSize -> {
            long adjustedChunk = Math.max(MIN_CHUNK, (chunkSize.size() / MIN_CHUNK) * MIN_CHUNK);
            if (adjustedChunk > MAX_CHUNK) {
                throw new IllegalArgumentException(HOST_GCS_CHUNK_SIZE.getFullName() + " Invalid GCS chunk size: "
                        + adjustedChunk + ". Must be at most " + MAX_CHUNK + " bytes (50MB), and a multiple of 256KB.");
            }
            if (adjustedChunk != chunkSize.size()) {
                _log.debug("Provided chunk size adjusted ({} -> {})", chunkSize.size(), adjustedChunk);
            }
            return (int) adjustedChunk;
        }).orElse(0); // 0 means “use default GCS chunk size”
    }

    /**
     * Put.
     *
     * @param in
     *            the in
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
    public boolean put(final InputStream in, final String name, final long posn, final long size) throws IOException {
        _log.debug("Put file {} ({})", name, posn);
        setStatus("PUT");
        if (posn > 0) {
            throw new IOException("Resume not supported by the " + getSetup().getModuleName() + " module");
        }
        final var bucketNameAndObject = getBucketNameAndObjectName(name);
        // Record the actual remote object name (including the configured gcs.prefix, if any) so that the
        // Transfer History reflects where the file was really written, not just the local target name!
        setAttribute("remote.fileName", bucketNameAndObject[1]);
        try {
            final var objectInfo = BlobInfo.newBuilder(BlobId.of(bucketNameAndObject[0], bucketNameAndObject[1]))
                    .build();
            if (getSetup().getBoolean(HOST_GCS_PARALLEL_UPLOAD)) {
                _log.debug("Using GCS parallel composite upload");
                final var session = gcs.blobWriteSession(objectInfo);
                try {
                    try (var out = Channels.newOutputStream(session.open())) {
                        StreamPlugThread.copy(out, in, StreamPlugThread.DEFAULT_BUFF_SIZE);
                    }
                    waitForCompletion(session, name);
                } catch (final Exception e) {
                    cleanupOrphanParts(bucketNameAndObject[0], bucketNameAndObject[1]);
                    throw e;
                }
            } else {
                // check (and use) if a different chunk size was set, GCS default 5MB
                int chunkSize = getValidatedChunkSize();
                if (chunkSize > 0) {
                    _log.debug("Using GCS upload with chunk size={} bytes", chunkSize);
                    gcs.createFrom(objectInfo, in, chunkSize);
                } else {
                    _log.debug("Using GCS upload with default chunk size.");
                    gcs.createFrom(objectInfo, in);
                }
            }
        } catch (final IllegalArgumentException e) {
            throw new IOException("Pushing object " + name + ": " + e.getMessage());
        } catch (final Exception e) {
            _log.debug("putObject", e);
            throw new IOException("Pushing object " + name + ": " + Format.getMessage(e, "", 0));
        }
        return true;
    }

    /**
     * Put.
     *
     * @param name
     *            the name
     * @param posn
     *            the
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
        _log.warn("Fake put of: {} (posn={})", name, posn);
        setStatus("PUT");
        if (posn > 0) {
            throw new IOException("Resume not supported by the " + getSetup().getModuleName() + " module");
        }
        _log.debug("Using GCS put");
        final var bucketNameAndObject = getBucketNameAndObjectName(name);
        // Record the actual remote object name (including the configured gcs.prefix, if any) so that the
        // Transfer History reflects where the file was really written, not just the local target name!
        setAttribute("remote.fileName", bucketNameAndObject[1]);
        try {
            final var objectInfo = BlobInfo.newBuilder(BlobId.of(bucketNameAndObject[0], bucketNameAndObject[1]))
                    .build();
            if (getSetup().getBoolean(HOST_GCS_PARALLEL_UPLOAD)) {
                _log.debug("Using GCS parallel composite upload");
                final var session = gcs.blobWriteSession(objectInfo);
                final var out = Channels.newOutputStream(session.open());
                return new FilterOutputStream(out) {
                    @Override
                    public void close() throws IOException {
                        try {
                            super.close();
                            waitForCompletion(session, name);
                        } catch (final IOException e) {
                            cleanupOrphanParts(bucketNameAndObject[0], bucketNameAndObject[1]);
                            throw e;
                        }
                    }
                };
            }
            // check (and use) if a different chunk size was set, GCS default 5MB
            int chunkSize = getValidatedChunkSize();
            WriteChannel writer = gcs.writer(objectInfo);
            if (chunkSize > 0) {
                _log.debug("Using GCS upload with chunk size={} bytes", chunkSize);
                writer.setChunkSize(chunkSize);
            }
            return Channels.newOutputStream(writer);
        } catch (final IllegalArgumentException e) {
            throw new IOException("Pushing object " + name + ": " + e.getMessage());
        } catch (final Exception e) {
            _log.debug("putObject", e);
            throw new IOException("Pushing object " + name + ": " + Format.getMessage(e, "", 0));
        }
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
        _log.debug("Using GCS get");
        final var bucketNameAndObject = getBucketNameAndObjectName(name);
        // Record the actual remote object name (including the configured gcs.prefix, if any) so that the
        // Transfer History reflects where the file was really read from, not just the local target name!
        setAttribute("remote.fileName", bucketNameAndObject[1]);
        try {
            gcsInput = Channels.newInputStream(gcs.reader(bucketNameAndObject[0], bucketNameAndObject[1]));
            return gcsInput;
        } catch (final Exception e) {
            _log.debug("getObject", e);
            throw new IOException("Getting object " + name + ": " + Format.getMessage(e, "", 0));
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
        _log.debug("Using GCS size");
        final var bucketNameAndObject = getBucketNameAndObjectName(name);
        try {
            // content length of the data in bytes
            final var object = gcs.get(bucketNameAndObject[0], bucketNameAndObject[1],
                    Storage.BlobGetOption.fields(Storage.BlobField.SIZE));
            if (rotatingCredential && object == null) {
                return -1;
            }
            return object.getSize();
        } catch (final Exception e) {
            _log.debug("getObject", e);
            throw new IOException("Getting object " + name + ": " + Format.getMessage(e));
        }
    }

    /**
     * Mkdir.
     *
     * @param directory
     *            the directory
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public void mkdir(final String directory) throws IOException {
        _log.debug("Mkdir {}", directory);
        setStatus("MKDIR");
        if (isNotEmpty(bucketName)) {
            throw new IOException(
                    "Mkdir not allowed when parameter " + getSetup().getModuleName() + ".bucketName is set");
        }
        final var token = new StringTokenizer(directory == null ? "" : directory.replace('\\', '/'), "/");
        final var count = token.countTokens();
        if (count == 0) {
            throw new IOException("Invalid directory specified: empty");
        } else if (count == 1) {
            try {
                final var newBucketName = token.nextToken();
                createBucket(newBucketName);

            } catch (final Exception e) {
                _log.debug("createBucket", e);
                throw new IOException("Creating Bucket " + directory + ": " + Format.getMessage(e, "", 0));
            }
        } else {
            throw new IOException("Subdirectories not allowed in Bucket");
        }
    }

    /**
     * Rmdir.
     *
     * @param directory
     *            the directory
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public void rmdir(final String directory) throws IOException {
        _log.debug("Rmdir {}", directory);
        setStatus("RMDIR");
        if (isNotEmpty(bucketName)) {
            throw new IOException(
                    "Rmdir not allowed when parameter " + getSetup().getModuleName() + ".bucketName is set");
        }
        final var token = new StringTokenizer(directory == null ? "" : directory.replace('\\', '/'), "/");
        final var count = token.countTokens();
        if (count == 0) {
            throw new IOException("Invalid directory specified: empty");
        } else if (count == 1) {
            try {
                gcs.get(token.nextToken()).delete();
            } catch (final Exception e) {
                _log.debug("deleteBucket", e);
                throw new IOException("Deleting Bucket " + directory + ": " + Format.getMessage(e, "", 0));
            }
        } else {
            throw new IOException("Subdirectories not allowed in Bucket");
        }
    }

    /**
     * The Interface ListOutput.
     */
    private interface ListOutput {

        /**
         * Adds the.
         *
         * @param line
         *            the line
         *
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        public void add(String line) throws IOException;
    }

    /**
     * List.
     *
     * @param output
     *            the output
     * @param directory
     *            the directory
     * @param pattern
     *            the pattern
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private void list(final ListOutput output, final String directory, final String pattern) throws IOException {
        if (getDebug()) {
            _log.debug("list: {},{}", directory, pattern);
        }

        final var token = new StringTokenizer(directory == null ? "" : directory.replace('\\', '/'), "/");
        final var count = token.countTokens();
        try {
            if (isNotEmpty(bucketName)) {
                // We have a Bucket defined in the setup!
                if (count == 0) {
                    // We are going to list the specified Bucket!
                    listObjects(output, bucketName, null, pattern);
                } else {
                    // We have a file name specified!
                    listObjects(output, bucketName, processKey(token.nextToken("\0")), pattern);
                }
            } else {
                if (count == 0) {
                    // We have to display the list of Buckets!
                    listBuckets(output, null, pattern);
                } else if (count == 1) {
                    final var extractedBucketName = token.nextToken();
                    if (extractedBucketName.contains("*") || extractedBucketName.contains("?")) {
                        // the name contains wildcards so we will show the list!
                        listBuckets(output, extractedBucketName, pattern);
                    } else {
                        // We are going to list the specified Bucket!
                        listObjects(output, extractedBucketName, null, pattern);
                    }
                } else {
                    // We have a file name specified!
                    final var extractedBucketName = token.nextToken();
                    listObjects(output, extractedBucketName, processKey(token.nextToken("\0")), pattern);
                }
            }
        } catch (final StorageException e) {
            _log.debug("list", e);
            throw new IOException("Listing " + directory + ": " + e.getCode() + " <- " + Format.getMessage(e, "", 0));

        } catch (final Exception e) {
            _log.debug("list", e);
            throw new IOException("Listing " + directory + ": " + Format.getMessage(e, "", 0));
        }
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
        final List<String> list = new ArrayList<>();
        list(list::add, directory, pattern);
        return list.toArray(new String[list.size()]);
    }

    /**
     * List as byte array.
     *
     * @param directory
     *            the directory
     * @param pattern
     *            the pattern
     *
     * @return the byte[]
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public byte[] listAsByteArray(final String directory, final String pattern) throws IOException {
        _log.debug("listAsByteArray: {},{}", directory, pattern);
        setStatus("LIST");
        final var out = new ByteArrayOutputStream();
        final var gzip = new GZIPOutputStream(out);

        list(line -> gzip.write(line.concat("\n").getBytes()), directory, pattern);
        gzip.close();
        return out.toByteArray();
    }

    /**
     * List buckets.
     *
     * @param output
     *            the output
     * @param bucketName
     *            the bucket name
     * @param pattern
     *            the pattern
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private void listBuckets(final ListOutput output, final String bucketName, final String pattern)
            throws IOException {
        if (getDebug()) {
            _log.debug("listBuckets: {},{}", bucketName, pattern);
        }
        final var buckets = gcs.list();
        WildcardFileFilter fileFilter = null;
        if (bucketName != null) {
            fileFilter = WildcardFileFilter.builder().setWildcards(bucketName).get();
        }
        for (final Bucket bucket : buckets.iterateAll()) {
            if (bucket != null) {
                final var owner = bucket.getOwner();
                final var ownerName = owner != null ? owner.toString() : "unknown";
                final var name = bucket.getName();
                if ((pattern == null || name.matches(pattern))
                        && (fileFilter == null || fileFilter.accept(new File(name)))) {
                    output.add(Format.getFtpList("drw-r--r--", getSetup().get(HOST_GCS_FTPUSER, ownerName),
                            getSetup().get(HOST_GCS_FTPGROUP, ownerName), "2048",
                            bucket.getCreateTimeOffsetDateTime() != null
                                    ? (bucket.getCreateTimeOffsetDateTime().toEpochSecond() * 1000)
                                    : new Date().getTime(),
                            name));
                }
            }
        }
    }

    /**
     * List the objects in the specified bucket!
     *
     * @param output
     *            the output
     * @param bucketName
     *            the bucket name
     * @param fileName
     *            the file name
     * @param pattern
     *            the pattern
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private void listObjects(final ListOutput output, final String bucketName, final String fileName,
            final String pattern) throws IOException {
        if (getDebug()) {
            _log.debug("listObjects: {},{},{}", bucketName, fileName, pattern);
        }

        final var prefix = gcsprefix + (fileName != null ? fileName : "");

        if (isNotEmpty(prefix)) { // prefix cannot be null, but it can be blank
            if (getDebug()) {
                _log.debug("Using prefix: {}", prefix);
            }
        }

        // listing current level directories and files
        final var blobs = gcs
                .list(bucketName, BlobListOption.currentDirectory(),
                        Storage.BlobListOption
                                .prefix(prefix.isBlank() ? "" : (prefix.endsWith("/") ? prefix : prefix + "/")))
                .iterateAll();

        for (final Blob blob : blobs) {
            var name = blob.getName();
            if (getDebug()) {
                _log.debug("Processing prefix+filename: {}", name);
            }
            if (isNotEmpty(prefix)) {
                // one of the entries will be an empty one; e.g. prefix = "folder_1/" => name=""
                name = name.substring(prefix.length());
                if (getDebug()) {
                    _log.debug("Name: {} ({})", name, pattern);
                }
            }

            if (pattern == null || name.matches(pattern)) {
                // blob.isDirectory() considers root folder as file when a prefix is given
                final var isDirectory = name.endsWith("/");
                final var owner = blob.getOwner();
                final var ownerName = owner != null ? owner.toString() : "unknown";

                if (!name.isBlank()) {

                    final var entry = Format.getFtpList((isDirectory ? "d" : "-") + "rw-r--r--",
                            getSetup().get(HOST_GCS_FTPUSER, ownerName), getSetup().get(HOST_GCS_FTPGROUP, ownerName),
                            String.valueOf(blob.getSize()),
                            blob.getUpdateTimeOffsetDateTime() != null
                                    ? (blob.getUpdateTimeOffsetDateTime().toEpochSecond() * 1000)
                                    : new Date().getTime(),
                            (isDirectory ? name.substring(0, name.length() - 1) : name));
                    output.add(entry);
                    if (getDebug()) {
                        _log.debug("Adding entry: {}", entry);
                    }
                }
            }
        }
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
     * Close.
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public void close() throws IOException {
        if (closed.compareAndSet(false, true)) {
            if (rotatingCredential || hasTransferSession() && (gcs == null || rotationApiTransport != null)) {
                try {
                    closeSessionResources(gcsInput, gcs,
                            rotationApiTransport == null ? null : rotationApiTransport::shutdown,
                            rotationTokenTransport == null ? null : rotationTokenTransport::shutdown);
                    rotationClosed = true;
                    return;
                } catch (final Exception failure) {
                    throw new IOException("Unable to confirm GCS session closure");
                }
            }
            _log.debug("Close connection");
            currentStatus = "CLOSE";
            StreamPlugThread.closeQuietly(gcsInput);
            if (gcs != null) {
                try {
                    gcs.close();
                } catch (final Exception e) {
                    _log.warn("Closing GCS connection", e);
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

    /** What happened during this attempt, published to the Mover for the failed attempts. */
    private volatile DeliveryTrace deliveryTrace;

    private static String describe(final Throwable t) {
        final var text = new StringBuilder(DeliveryTrace.describe(t));
        for (Throwable c = t; c != null; c = c.getCause() == c ? null : c.getCause()) {
            if (c instanceof final StorageException e) {
                text.append(" [code=").append(e.getCode());
                if (e.getReason() != null) {
                    text.append(" reason=").append(e.getReason());
                }
                return text.append(']').toString();
            }
        }
        return text.toString();
    }

    /**
     * Transport options adding a request initializer which records every HTTP request of the Storage client (including
     * the retries and the token requests): method, target without the query, status, time and a few response headers.
     * Request headers (the bearer token) are never recorded.
     */
    private static final class TracingTransportOptions extends HttpTransportOptions {
        private static final long serialVersionUID = 1L;

        private static final java.util.List<String> HEADERS = java.util.List.of("server", "retry-after", "location",
                "x-guploader-uploadid", "x-goog-request-id");

        private final transient DeliveryTrace trace;

        TracingTransportOptions(final HttpTransportOptions.Builder builder, final DeliveryTrace trace) {
            super(builder);
            this.trace = trace;
        }

        @Override
        public HttpRequestInitializer getHttpRequestInitializer(final ServiceOptions<?, ?> options) {
            final var delegate = super.getHttpRequestInitializer(options);
            final var started = new ThreadLocal<Long>();
            return (final HttpRequest request) -> {
                delegate.initialize(request);
                final var execute = request.getInterceptor();
                request.setInterceptor(r -> {
                    if (execute != null) {
                        execute.intercept(r);
                    }
                    started.set(System.nanoTime());
                    final var url = r.getUrl();
                    trace.line("> " + r.getRequestMethod() + " " + url.getHost() + url.getRawPath()
                            + (url.getFirst("uploadType") != null ? " (" + url.getFirst("uploadType") + ")" : ""));
                });
                final var response = request.getResponseInterceptor();
                request.setResponseInterceptor((final HttpResponse r) -> {
                    if (response != null) {
                        response.interceptResponse(r);
                    }
                    final var begin = started.get();
                    final var line = new StringBuilder("< ").append(r.getStatusCode());
                    if (r.getStatusMessage() != null) {
                        line.append(' ').append(r.getStatusMessage());
                    }
                    if (begin != null) {
                        line.append(" in ").append((System.nanoTime() - begin) / 1_000_000).append("ms");
                    }
                    for (final var name : HEADERS) {
                        final var value = r.getHeaders().getFirstHeaderStringValue(name);
                        if (value != null) {
                            line.append(' ').append(name).append('=').append(value);
                        }
                    }
                    trace.line(line.toString());
                });
            };
        }
    }
}
