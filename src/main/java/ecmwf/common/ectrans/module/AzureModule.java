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

import static ecmwf.common.ectrans.ECtransOptions.HOST_AZURE_BLOCK_SIZE;
import static ecmwf.common.ectrans.ECtransOptions.HOST_AZURE_CONTAINER_NAME;
import static ecmwf.common.ectrans.ECtransOptions.HOST_AZURE_FTPGROUP;
import static ecmwf.common.ectrans.ECtransOptions.HOST_AZURE_FTPUSER;
import static ecmwf.common.ectrans.ECtransOptions.HOST_AZURE_IGNORE_CHECK;
import static ecmwf.common.ectrans.ECtransOptions.HOST_AZURE_IGNORE_DELETE;
import static ecmwf.common.ectrans.ECtransOptions.HOST_AZURE_MK_CONTAINER;
import static ecmwf.common.ectrans.ECtransOptions.HOST_AZURE_MULTIPART_SIZE;
import static ecmwf.common.ectrans.ECtransOptions.HOST_AZURE_NUM_BUFFERS;
import static ecmwf.common.ectrans.ECtransOptions.HOST_AZURE_CHUNK_SIZE;
import static ecmwf.common.ectrans.ECtransOptions.HOST_AZURE_OVERWRITE;
import static ecmwf.common.ectrans.ECtransOptions.HOST_AZURE_PORT;
import static ecmwf.common.ectrans.ECtransOptions.HOST_AZURE_REGION;
import static ecmwf.common.ectrans.ECtransOptions.HOST_AZURE_AUTHORITY_HOST;
import static ecmwf.common.ectrans.ECtransOptions.HOST_AZURE_CLIENT_CERTIFICATE;
import static ecmwf.common.ectrans.ECtransOptions.HOST_AZURE_SAS_SUBSCRIPTION_KEY;
import static ecmwf.common.ectrans.ECtransOptions.HOST_AZURE_TENANT_ID;
import static ecmwf.common.ectrans.ECtransOptions.HOST_AZURE_SAS_URL;
import static ecmwf.common.ectrans.ECtransOptions.HOST_AZURE_SCHEME;
import static ecmwf.common.ectrans.ECtransOptions.HOST_AZURE_URL;
import static ecmwf.common.ectrans.ECtransOptions.HOST_AZURE_USER_ASSIGNED_CLIENT_ID;
import static ecmwf.common.ectrans.ECtransOptions.HOST_AZURE_USE_MD5;
import static ecmwf.common.ectrans.ECtransOptions.HOST_ECTRANS_TRACE;
import static ecmwf.common.text.Util.isEmpty;
import static ecmwf.common.text.Util.isNotEmpty;

import ecmwf.common.ectrans.GeoLocationHint;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.StringTokenizer;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;
import java.util.zip.Deflater;
import java.util.zip.GZIPOutputStream;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.azure.core.http.HttpPipelineCallContext;
import com.azure.core.http.HttpPipelineNextPolicy;
import com.azure.core.http.HttpPipelineNextSyncPolicy;
import com.azure.core.http.HttpPipelinePosition;
import com.azure.core.http.netty.NettyAsyncHttpClientBuilder;
import com.azure.core.http.policy.HttpPipelinePolicy;
import com.azure.core.util.FluxUtil;
import com.azure.identity.ClientCertificateCredentialBuilder;
import com.azure.identity.ClientSecretCredentialBuilder;
import com.azure.identity.ManagedIdentityCredentialBuilder;
import com.azure.storage.blob.BlobContainerClient;
import com.azure.storage.blob.BlobServiceAsyncClient;
import com.azure.storage.blob.BlobServiceClient;
import com.azure.storage.blob.BlobServiceClientBuilder;
import com.azure.storage.blob.models.BlobContainerItem;
import com.azure.storage.blob.models.BlobItem;
import com.azure.storage.blob.models.BlobProperties;
import com.azure.storage.blob.models.BlobRequestConditions;
import com.azure.storage.blob.models.ParallelTransferOptions;
import com.azure.storage.blob.options.BlobParallelUploadOptions;
import com.azure.storage.common.StorageSharedKeyCredential;
import com.fasterxml.jackson.databind.ObjectMapper;

import ecmwf.common.checksum.Checksum;
import ecmwf.common.ectrans.DeliveryTrace;
import ecmwf.common.ectrans.ECtransSetup;
import ecmwf.common.ectrans.TransferModule;
import ecmwf.common.technical.PipedInputStream;
import ecmwf.common.technical.PipedOutputStream;
import ecmwf.common.technical.StreamPlugThread;
import ecmwf.common.technical.Synchronized;
import ecmwf.common.technical.ThreadService.ConfigurableRunnable;
import ecmwf.common.text.Format;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

/**
 * The Class AzureModule.
 */
public final class AzureModule extends TransferModule {
    private boolean rotatingCredential;
    private boolean legacyCredentialSession;
    private volatile boolean rotationClosed;
    private reactor.netty.resources.ConnectionProvider rotationConnections;
    private reactor.netty.resources.LoopResources rotationLoops;

    @Override
    public java.util.Optional<ecmwf.common.ectrans.PasswordRotation> passwordRotation() {
        return java.util.Optional.of(new ecmwf.common.ectrans.FileCredentialRotation<AzureModule>("azure",
                AzureModule::new, java.util.Set.of(ecmwf.common.ectrans.FileCredentialRotation.STANDARD_METHOD),
                java.util.Set.of("azure.port", "azure.scheme", "azure.url", "azure.containerName", "azure.sasUrl",
                        "azure.sasSubscriptionKey"),
                java.util.Set.of("container", "account")) {
            @Override
            protected void validate(final ResourceEndpoint endpoint) {
                if (!endpoint.option("container").matches("[a-z0-9][a-z0-9-]{1,61}[a-z0-9]")
                        || !endpoint.option("account").matches("[a-z0-9]{3,24}")) {
                    throw new IllegalArgumentException("Invalid approved Azure resource");
                }
            }

            @Override
            protected void connect(final AzureModule module, final ResourceEndpoint endpoint, final String directory,
                    final String credential) throws Exception {
                final var bundle = object(credential);
                module.rotatingCredential = true;
                module.rotationClosed = false;
                module.currentSetup = setup();
                module.containerName = endpoint.option("container");
                module.rotationConnections = reactor.netty.resources.ConnectionProvider
                        .builder("credential-" + java.util.UUID.randomUUID()).maxConnections(4).build();
                module.rotationLoops = reactor.netty.resources.LoopResources.create("credential-azure", 1, true);
                final var tls = io.netty.handler.ssl.SslContextBuilder.forClient()
                        .sslProvider(io.netty.handler.ssl.SslProvider.JDK).build();
                final var netty = reactor.netty.http.client.HttpClient.create(module.rotationConnections)
                        .runOn(module.rotationLoops, false).followRedirect(false)
                        .secure(spec -> spec.sslContext(tls).handlerConfigurator(handler -> {
                            final var parameters = handler.engine().getSSLParameters();
                            parameters.setEndpointIdentificationAlgorithm("HTTPS");
                            handler.engine().setSSLParameters(parameters);
                        })).doOnRequest((request, connection) -> {
                            final var actual = java.net.URI.create(request.resourceUrl());
                            if (!endpoint.matchesOrigin(actual.getScheme(), actual.getHost(), actual.getPort())) {
                                throw new IllegalStateException("Approved Azure origin changed");
                            }
                        });
                final var builder = new BlobServiceClientBuilder().endpoint(endpoint.origin().toString())
                        .retryOptions(new com.azure.storage.common.policy.RequestRetryOptions(
                                com.azure.storage.common.policy.RetryPolicyType.FIXED, 1, 60, 1L, 1L, null))
                        .httpLogOptions(new com.azure.core.http.policy.HttpLogOptions()
                                .setLogLevel(com.azure.core.http.policy.HttpLogDetailLevel.NONE))
                        .httpClient(
                                new NettyAsyncHttpClientBuilder(netty).connectTimeout(java.time.Duration.ofSeconds(30))
                                        .readTimeout(java.time.Duration.ofSeconds(60))
                                        .responseTimeout(java.time.Duration.ofSeconds(60)).build());
                if ("shared_key".equals(text(bundle, "type"))) {
                    if (!endpoint.option("account").equals(text(bundle, "accountName"))) {
                        throw new IOException("Credential account changed");
                    }
                    builder.credential(
                            new StorageSharedKeyCredential(text(bundle, "accountName"), text(bundle, "accountKey")));
                } else if ("access_token".equals(text(bundle, "type"))) {
                    final var expires = java.time.OffsetDateTime.parse(text(bundle, "expiresAt"));
                    if (!expires.isAfter(java.time.OffsetDateTime.now().plusSeconds(60))) {
                        throw new IOException("Credential expires too soon");
                    }
                    final var token = new com.azure.core.credential.AccessToken(text(bundle, "accessToken"), expires);
                    builder.credential(
                            (com.azure.core.credential.TokenCredential) request -> reactor.core.publisher.Mono
                                    .just(token));
                } else if ("sas".equals(text(bundle, "type"))) {
                    builder.sasToken(module.legacyCredentialSession ? text(bundle, "sasToken")
                            : validateRotatedSas(text(bundle, "sasToken")));
                } else {
                    throw new IOException("Unsupported Azure credential bundle");
                }
                module.service = new BlobServiceClientCache("isolated-credential-" + java.util.UUID.randomUUID(),
                        builder, new java.util.concurrent.atomic.AtomicReference<>());
            }
        });
    }

    @Override
    public boolean isSessionClosureConfirmed() {
        return rotationClosed;
    }

    private static String validateRotatedSas(final String value) throws Exception {
        final var token = value.startsWith("?") ? value.substring(1) : value;
        final var uri = java.net.URI.create("https://credential.invalid/?" + token);
        final var fields = new java.util.HashMap<String, String>();
        if (uri.getFragment() != null) {
            throw new IOException("Invalid SAS credential");
        }
        for (final var part : token.split("&")) {
            final var pair = part.split("=", 2);
            if (pair.length != 2 || !pair[0].matches("[a-z]{2,6}") || fields.putIfAbsent(pair[0],
                    java.net.URLDecoder.decode(pair[1], java.nio.charset.StandardCharsets.UTF_8)) != null) {
                throw new IOException("Invalid SAS credential");
            }
        }
        if (!"https".equals(fields.get("spr")) || !fields.containsKey("se") || !fields.containsKey("sig")
                || !java.time.Instant.parse(fields.get("se")).isAfter(java.time.Instant.now().plusSeconds(60))
                || java.util.Base64.getDecoder().decode(fields.get("sig")).length != 32) {
            throw new IOException("Expected an unexpired HTTPS-only SAS credential");
        }
        return token;
    }

    private Exception reportableFailure(final Exception failure) {
        return rotatingCredential ? new IOException("Azure credential-backed request failed") : failure;
    }

    /** The Constant _log. */
    private static final Logger _log = LogManager.getLogger(AzureModule.class);

    /** {@inheritDoc} */
    @Override
    public GeoLocationHint getGeoLocationHint(final ECtransSetup setup) {
        final var region = setup.getString(HOST_AZURE_REGION);
        return isEmpty(region) ? null : new GeoLocationHint("azure", region, null);
    }

    /** The current status. */
    private String currentStatus = "INIT";

    /** The azureInput. */
    private InputStream azureInput;

    /** The blob name. */
    private String containerName = null;

    /** The blob service. */
    private BlobServiceClientCache service = null;

    /** The current setup. */
    private ECtransSetup currentSetup = null;

    /** Remote name for checking the size at the end of the transmission *. */
    private String remoteName = null;

    /** Task for putting the file *. */
    private ConfigurableRunnable runnable = null;

    /** Checksum if required *. */
    private Checksum md5Checksum = null;

    /** The closed. */
    private final AtomicBoolean closed = new AtomicBoolean(false);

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
        return setup.getInteger(HOST_AZURE_PORT);
    }

    /**
     * {@inheritDoc}
     *
     * Returns the real IP address of the remote host actually connected to, since some Azure Blob Storage endpoints may
     * resolve to a different IP on every lookup (e.g. anycast/load-balanced services).
     */
    @Override
    public String getConnectedRemoteAddress() {
        return service != null ? service.getConnectedRemoteAddress() : null;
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
     * @throws URISyntaxException
     *             the URI syntax exception
     */
    @Override
    public void connect(final String location, final ECtransSetup setup) throws IOException, URISyntaxException {
        // The location is: user:password@host/containerName
        currentSetup = setup;
        setStatus("CONNECT");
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
            containerName = host.substring(pos + 1);
            host = host.substring(0, pos);
        }
        final var port = getPort(getSetup());
        final var scheme = getSetup().getString(HOST_AZURE_SCHEME);
        containerName = getSetup().getString(HOST_AZURE_CONTAINER_NAME);
        final var url = getSetup().get(HOST_AZURE_URL, scheme + "://" + host + (port != 80 ? ":" + port : ""));
        _log.debug("Azure connection on {} ({})", url, user);
        var connected = false;
        final var theUrl = new URI(url).toURL();
        setAttribute("remote.hostName", theUrl.getHost());
        final var capability = passwordRotation().orElseThrow();
        final var sasUrl = setup.getString(HOST_AZURE_SAS_URL);
        final var sasKey = setup.getString(HOST_AZURE_SAS_SUBSCRIPTION_KEY);
        final var tenantId = setup.getString(HOST_AZURE_TENANT_ID);
        if (isEmpty(tenantId) && hasTransferSession() && "https".equals(theUrl.getProtocol())
                && (isNotEmpty(user) && isNotEmpty(password) || isNotEmpty(sasUrl) && isNotEmpty(sasKey)) && capability
                        .supports(ecmwf.common.ectrans.FileCredentialRotation.STANDARD_METHOD, setup.getData(), port)) {
            final var account = isNotEmpty(user) ? user : "legacy";
            final var endpoint = new ecmwf.common.ectrans.FileCredentialRotation.ResourceEndpoint(theUrl.getHost(),
                    theUrl.getPort() < 0 ? 443 : theUrl.getPort(), account, "/probe",
                    java.util.Map.of("account", account, "container", containerName));
            final var bundle = new com.fasterxml.jackson.databind.ObjectMapper()
                    .writeValueAsString(isNotEmpty(user) && isNotEmpty(password)
                            ? java.util.Map.of("type", "shared_key", "accountName", user, "accountKey", password)
                            : java.util.Map.of("type", "sas", "sasToken", getSasToken(sasUrl, sasKey)));
            legacyCredentialSession = true;
            capability.connect(this, endpoint, "/", setup, bundle);
            return;
        }
        final var trace = new DeliveryTrace("azure", DeliveryTrace.Mode.of(setup.getString(HOST_ECTRANS_TRACE)));
        if (trace.getMode() != DeliveryTrace.Mode.OFF) {
            deliveryTrace = trace;
            CURRENT_TRACE.set(trace);
            setAttribute(trace);
            final var query = url.indexOf('?');
            trace.line(
                    "connect " + (query >= 0 ? url.substring(0, query) : url) + " container="
                            + (isNotEmpty(containerName) ? containerName : "-") + " auth="
                            + (isNotEmpty(tenantId) ? "entra" : isNotEmpty(user) && isNotEmpty(password) ? "sharedkey"
                                    : isNotEmpty(sasUrl) && isNotEmpty(sasKey) ? "sas"
                                            : isNotEmpty(getSetup().getString(HOST_AZURE_USER_ASSIGNED_CLIENT_ID))
                                                    ? "managed-identity" : "none"));
        }
        try {
            service = BlobServiceClientCache.getBlobServiceClientCache(getSetup().getString(HOST_AZURE_SAS_URL),
                    getSetup().getString(HOST_AZURE_SAS_SUBSCRIPTION_KEY), user, password,
                    getSetup().getString(HOST_AZURE_USER_ASSIGNED_CLIENT_ID), url, containerName,
                    getSetup().getBoolean(HOST_AZURE_MK_CONTAINER), tenantId,
                    getSetup().getString(HOST_AZURE_CLIENT_CERTIFICATE),
                    getSetup().getString(HOST_AZURE_AUTHORITY_HOST));
            connected = true;
        } catch (final Throwable e) {
            trace.line("connect failed: " + DeliveryTrace.describe(e));
            _log.error("Connection failed to {}", url, e);
            final var message = e.getMessage();
            throw new IOException(isNotEmpty(message) ? message : "connection failed to " + url);
        } finally {
            if (!connected) {
                setStatus("ERROR");
            }
        }
    }

    /**
     * Gets the blob name and key. Return {"containerName", "blobName"}.
     *
     * @param name
     *            the name
     *
     * @return the string[]
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private String[] getContainerNameAndBloblName(final String name) throws IOException {
        final var token = getPathTokenizer(name);
        final var count = token.countTokens();
        final String[] result;
        if (isNotEmpty(containerName)) {
            // The Container name is defined in the setup, not the path!
            if (count == 0) {
                throw new IOException("No Blob name specified (filename)");
            }
            final var fileName = token.nextToken("\0").substring(1);
            result = new String[] { containerName, fileName };
        } else // The name should be in the format containerName/blobName. We will ignore the
        // prefix in this case.
        if (count == 0) {
            throw new IOException("No Container specified");
        } else if (count == 1) {
            throw new IOException("No Blob specified (filename)");
        } else {
            final var container = token.nextToken();
            final var blob = token.nextToken("\0").substring(1);
            result = new String[] { container, blob };
        }
        _log.debug("ContainerName: {}, BlobName: {}", result[0], result[1]);
        return result;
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
        setStatus("DEL");
        final var cnb = getContainerNameAndBloblName(name);
        try {
            service.getBlobContainerClient(cnb[0]).getBlobClient(cnb[1]).delete();
        } catch (final Exception e) {
            _log.debug("deleteBlob", reportableFailure(e));
            throw new IOException(reportableFailure(e).getMessage());
        }
    }

    /**
     * Gets the MD 5 input stream. Utility to initialize the md5 object for a given input stream if required from the
     * configuration.
     *
     * @param in
     *            the in
     *
     * @return the MD 5 input stream
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private InputStream getMD5InputStream(final InputStream in) throws IOException {
        if (!getSetup().getBoolean(HOST_AZURE_USE_MD5)) {
            return in;
        }
        try {
            return (md5Checksum = Checksum.getChecksum(Checksum.Algorithm.MD5, in)).getInputStream();
        } catch (final NoSuchAlgorithmException e) {
            throw new IOException("MD5 algorithm not found");
        }
    }

    /**
     * Gets the mark supported input stream. This make sure the input stream support mark and reset features.
     *
     * @param in
     *            the in
     *
     * @return the mark supported input stream
     */
    private static InputStream getMarkSupportedInputStream(final InputStream in) {
        if (in.markSupported()) {
            return in;
        }
        _log.debug("Setting up BufferedInputStream to support mark and reset");
        return new BufferedInputStream(in);
    }

    /**
     * Exists mono. Helper to avoid a null pointer.
     *
     * @param exists
     *            the exists
     *
     * @return true, if successful
     */
    private static boolean existsMono(final Mono<Boolean> exists) {
        if (exists != null) {
            final var block = exists.block();
            return block != null && block;
        }
        return false;
    }

    /**
     * Exists boolean. Helper to avoid a null pointer.
     *
     * @param exists
     *            the exists
     *
     * @return true, if successful
     */
    private static boolean existsBoolean(final Boolean exists) {
        if (exists != null) {
            return exists;
        }
        return false;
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
        final var cnb = getContainerNameAndBloblName(name);
        if (posn > 0) {
            throw new IOException("Resume not supported by the " + getSetup().getModuleName() + " module");
        }
        remoteName = name;
        if (size < 0 || size >= getSetup().getByteSize(HOST_AZURE_MULTIPART_SIZE).size()) {
            // The size of the file is not know beforehand or we are instructed to perform a
            // multi-part transfer!
            _log.debug("Using async service with parallel transfers");
            try {
                final var containerClient = service.buildAsyncClient().getBlobContainerAsyncClient(cnb[0]);
                // If the container does not exists do we have to create it ?
                if (getSetup().getBoolean(HOST_AZURE_MK_CONTAINER) && !existsMono(traced(containerClient.exists()))) {
                    if (getDebug()) {
                        _log.debug("Creating container");
                    }
                    traced(containerClient.create()).block();
                }
                final var blobClient = containerClient.getBlobAsyncClient(cnb[1]);
                // If a blob with the same name already exists do we have to delete it ?
                if (!getSetup().getBoolean(HOST_AZURE_IGNORE_DELETE) && existsMono(traced(blobClient.exists()))) {
                    if (getDebug()) {
                        _log.debug("Deleting original blob");
                    }
                    traced(blobClient.delete()).block();
                }
                final var dataFlux = createStreamingFlux(in);
                BlobRequestConditions requestConditions = null;
                if (!getSetup().getBoolean(HOST_AZURE_OVERWRITE)) {
                    // Only upload if the blob does NOT already exist
                    requestConditions = new BlobRequestConditions().setIfNoneMatch("*");
                }
                final var parallelOptions = new ParallelTransferOptions()
                        .setBlockSizeLong(getSetup().getByteSize(HOST_AZURE_BLOCK_SIZE).size()) // block size in bytes
                        .setMaxConcurrency(getSetup().getInteger(HOST_AZURE_NUM_BUFFERS)); // number of parallel buffers
                final var uploadOptions = new BlobParallelUploadOptions(dataFlux)
                        .setParallelTransferOptions(parallelOptions).setRequestConditions(requestConditions);
                // then call upload with this options object
                traced(blobClient.uploadWithResponse(uploadOptions)).block();
            } catch (final Exception e) {
                _log.debug("upload", reportableFailure(e));
                throw new IOException(reportableFailure(e).getMessage());
            }
        } else {
            // Standard synchronous upload
            _log.debug("Using standard service");
            try {
                final var containerClient = service.getBlobContainerClient(cnb[0]);
                // If the container does not exists do we have to create it ?
                if (getSetup().getBoolean(HOST_AZURE_MK_CONTAINER) && !containerClient.exists()) {
                    if (getDebug()) {
                        _log.debug("Creating container");
                    }
                    containerClient.create();
                }
                final var blobClient = containerClient.getBlobClient(cnb[1]).getBlockBlobClient();
                // If a blob with the same name already exists do we have to delete it ?
                if (!getSetup().getBoolean(HOST_AZURE_IGNORE_DELETE) && existsBoolean(blobClient.exists())) {
                    if (getDebug()) {
                        _log.debug("Deleting original blob");
                    }
                    blobClient.delete();
                }
                blobClient.upload(getMarkSupportedInputStream(getMD5InputStream(in)), size,
                        getSetup().getBoolean(HOST_AZURE_OVERWRITE));
            } catch (final Exception e) {
                _log.debug("upload", reportableFailure(e));
                throw new IOException(reportableFailure(e).getMessage());
            }
        }
        return true;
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
        _log.debug("Put file {} ({})", name, posn);
        setStatus("PUT");
        final var cnb = getContainerNameAndBloblName(name);
        if (posn > 0) {
            throw new IOException("Resume not supported by the " + getSetup().getModuleName() + " module");
        }
        remoteName = name;
        _log.debug("Using async service with parallel transfers");
        try {
            final var containerClient = service.buildAsyncClient().getBlobContainerAsyncClient(cnb[0]);
            // If the container does not exists do we have to create it ?
            if (getSetup().getBoolean(HOST_AZURE_MK_CONTAINER) && !existsMono(traced(containerClient.exists()))) {
                if (getDebug()) {
                    _log.debug("Creating container");
                }
                traced(containerClient.create()).block();
            }
            final var blobClient = containerClient.getBlobAsyncClient(cnb[1]);
            // If a blob with the same name already exists do we have to delete it ?
            if (!getSetup().getBoolean(HOST_AZURE_IGNORE_DELETE) && existsMono(traced(blobClient.exists()))) {
                if (getDebug()) {
                    _log.debug("Deleting original blob");
                }
                traced(blobClient.delete()).block();
            }
            final var output = new PipedOutputStream();
            final var input = getMD5InputStream(new PipedInputStream(output, StreamPlugThread.DEFAULT_BUFF_SIZE));
            runnable = new ConfigurableRunnable() {
                @Override
                public void configurableRun() {
                    _log.debug("Starting upload");
                    try {
                        final var dataFlux = createStreamingFlux(input);
                        BlobRequestConditions requestConditions = null;
                        if (!getSetup().getBoolean(HOST_AZURE_OVERWRITE)) {
                            // Only upload if the blob does NOT already exist
                            requestConditions = new BlobRequestConditions().setIfNoneMatch("*");
                        }
                        final var parallelOptions = new ParallelTransferOptions()
                                .setBlockSizeLong(getSetup().getByteSize(HOST_AZURE_BLOCK_SIZE).size())
                                .setMaxConcurrency(getSetup().getInteger(HOST_AZURE_NUM_BUFFERS));
                        final var uploadOptions = new BlobParallelUploadOptions(dataFlux)
                                .setParallelTransferOptions(parallelOptions).setRequestConditions(requestConditions);
                        // then call upload with this options object
                        traced(blobClient.uploadWithResponse(uploadOptions)).block();
                        _log.debug("File uploaded");
                    } catch (final Exception e) {
                        _log.debug("File NOT uploaded", reportableFailure(e));
                    } finally {
                        StreamPlugThread.closeQuietly(input);
                    }
                }
            };
            runnable.execute();
            return output;
        } catch (final Exception e) {
            _log.debug("upload", reportableFailure(e));
            throw new IOException(reportableFailure(e).getMessage());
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
        _log.debug("Get file {} ({})", name, posn);
        setStatus("GET");
        if (posn > 0) {
            throw new IOException("Resume not supported by the " + getSetup().getModuleName() + " module");
        }
        final var cnb = getContainerNameAndBloblName(name);
        try {
            // Open input stream directly from the blob client
            return service.getBlobContainerClient(cnb[0]).getBlobClient(cnb[1]).openInputStream();
        } catch (final Exception e) {
            _log.debug("download", reportableFailure(e));
            throw new IOException(reportableFailure(e).getMessage());
        }
    }

    /**
     * Check.
     *
     * @param sent
     *            the sent
     * @param checksum
     *            the checksum
     * @param error
     *            the error
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    @Override
    public void check(final long sent, final String checksum, final boolean error) throws IOException {
        _log.debug("Check file ({},{})", sent, checksum);
        setStatus("CHECK");
        if (remoteName == null) {
            throw new IOException("A check should only occur after a put/get");
        }
        if (runnable != null) {
            // Wait for the task to complete!
            _log.debug("Waiting for upload task to complete");
            try {
                runnable.join();
            } catch (TimeoutException | ExecutionException | InterruptedException e) {
            }
            _log.debug("Upload task completed");
        }
        if (!error) {
            if (!getSetup().getBoolean(HOST_AZURE_IGNORE_CHECK)) {
                final var properties = getProperties(remoteName);
                final var size = properties.getBlobSize();
                if (sent != size) {
                    throw new IOException("Remote file size is " + Format.formatPercentage(size, sent)
                            + " of original file size (sent=" + sent + "/size=" + size + ")");
                }
                final var md5 = properties.getContentMd5();
                if (md5 != null) {
                    final var md5Hex = getValue(md5);
                    if (isNotEmpty(checksum) && !md5Hex.equals(checksum)) {
                        throw new IOException("Remote file md5 is " + md5Hex + ", original file md5 is " + checksum);
                    } else if (md5Checksum != null && !md5Hex.equals(md5Checksum.getValue())) {
                        throw new IOException(
                                "Remote file md5 is " + md5Hex + ", original file md5 is " + md5Checksum.getValue());
                    } else {
                        _log.debug("Remote file md5: {}{}", md5Hex, md5Checksum != null ? " (checked)" : "");
                    }
                } else {
                    _log.debug("No remote md5 available");
                }
            }
            setAttribute("remote.fileName", remoteName);
        }
    }

    /**
     * Gets the value.
     *
     * @param digest
     *            the digest
     *
     * @return the value
     */
    public String getValue(final byte[] digest) {
        return printHexBinary(digest).toLowerCase();
    }

    /** The Constant hexCode. */
    private static final char[] hexCode = "0123456789ABCDEF".toCharArray();

    /**
     * Prints the hex binary.
     *
     * @param data
     *            the data
     *
     * @return the string
     */
    private String printHexBinary(final byte[] data) {
        final var r = new StringBuilder(data.length * 2);
        for (final byte b : data) {
            r.append(hexCode[b >> 4 & 0xF]);
            r.append(hexCode[b & 0xF]);
        }
        return r.toString();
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
        return getProperties(name).getBlobSize();
    }

    /**
     * Gets the properties for a blob (used to get the size and md5).
     *
     * @param name
     *            the name
     *
     * @return the properties
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private BlobProperties getProperties(final String name) throws IOException {
        _log.debug("Properties {}", name);
        final var cnb = getContainerNameAndBloblName(name);
        try {
            return service.getBlobContainerClient(cnb[0]).getBlobClient(cnb[1]).getProperties();
        } catch (final Exception e) {
            _log.debug("getBlobProperties", reportableFailure(e));
            throw new IOException(reportableFailure(e).getMessage());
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
        if (isNotEmpty(containerName)) {
            throw new IOException(
                    "Mkdir not allowed when parameter " + getSetup().getModuleName() + ".containerName is set");
        }
        final var token = getPathTokenizer(directory);
        final var count = token.countTokens();
        if (count == 0) {
            throw new IOException("Invalid directory specified: empty");
        }
        if (count == 1) {
            try {
                service.getBlobContainerClient(token.nextToken()).create();
            } catch (final Exception e) {
                _log.debug("createContainer", reportableFailure(e));
                throw new IOException(reportableFailure(e).getMessage());
            }
        } else {
            throw new IOException("Subdirectories not allowed in Container");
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
        if (isNotEmpty(containerName)) {
            throw new IOException(
                    "Rmdir not allowed when parameter " + getSetup().getModuleName() + ".containerName is set");
        }
        final var token = getPathTokenizer(directory);
        final var count = token.countTokens();
        if (count == 0) {
            throw new IOException("Invalid directory specified: empty");
        }
        if (count == 1) {
            try {
                service.getBlobContainerClient(token.nextToken()).delete();
            } catch (final Exception e) {
                _log.debug("deleteContainer", reportableFailure(e));
                throw new IOException(reportableFailure(e).getMessage());
            }
        } else {
            throw new IOException("Subdirectories not allowed in Blob");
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
        void add(String line) throws IOException;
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
        _log.debug("list: {},{}", directory == null ? "(null)" : directory, pattern == null ? "(null)" : pattern);
        final var token = getPathTokenizer(directory);
        final var count = token.countTokens();
        try {
            if (isNotEmpty(containerName)) {
                // We have a Container defined in the setup!
                if (count == 0) {
                    // We are going to list the specified Container!
                    listObjects(output, containerName, null, pattern);
                } else {
                    // We have a Blob name specified!
                    listObjects(output, containerName, token.nextToken("\0").substring(1), pattern);
                }
            } else if (count == 0) {
                // We have to display the list of Containers!
                listContainers(output, null, pattern);
            } else if (count == 1) {
                final var container = token.nextToken();
                if (container.contains("*") || container.contains("?")) {
                    // the name contains wildcards so we will show the list!
                    listContainers(output, container, pattern);
                } else {
                    // We are going to list the specified Container!
                    listObjects(output, container, null, pattern);
                }
            } else {
                // We have a Blob name specified!
                final var container = token.nextToken();
                listObjects(output, container, token.nextToken("\0").substring(1), pattern);
            }
        } catch (final Exception e) {
            _log.debug("list", reportableFailure(e));
            throw new IOException(reportableFailure(e).getMessage());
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
        final var gzip = new GZIPOutputStream(out, Deflater.BEST_COMPRESSION);
        list(line -> gzip.write(line.concat("\n").getBytes()), directory, pattern);
        gzip.close();
        return out.toByteArray();
    }

    /**
     * List blobs.
     *
     * @param output
     *            the output
     * @param containerName
     *            the container name
     * @param pattern
     *            the pattern
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private void listContainers(final ListOutput output, final String containerName, final String pattern)
            throws IOException {
        _log.debug("listContainers: {},{}", containerName == null ? "(null)" : containerName,
                pattern == null ? "(null)" : pattern);
        final var client = service.buildClient();
        final var owner = client.getAccountName();
        final var ownerName = owner != null ? owner : "unknown";
        final List<String> list = new ArrayList<>();
        // Prepare wildcard matcher if needed
        Predicate<String> containerMatcher = _ -> true;
        if (containerName != null && !containerName.isBlank()) {
            // Glob-style matcher (e.g., *data*, logs?, etc.)
            final var matcher = FileSystems.getDefault().getPathMatcher("glob:" + containerName);
            containerMatcher = name -> matcher.matches(Path.of(name));
        }
        for (final BlobContainerItem containerItem : client.listBlobContainers()) {
            final var name = containerItem.getName();
            _log.debug("ContainerItemName: {}", name);
            if (list.contains(name)) {
                break; // End of the listing
            }
            list.add(name);
            final var matchesPattern = pattern == null || name.matches(pattern);
            final var matchesWildcard = containerMatcher.test(name);
            if (matchesPattern && matchesWildcard) {
                output.add(Format.getFtpList("drw-r--r--", getSetup().get(HOST_AZURE_FTPUSER, ownerName),
                        getSetup().get(HOST_AZURE_FTPGROUP, ownerName), "2048",
                        containerItem.getProperties().getLastModified().toEpochSecond() * 1000, name));
            }
        }
    }

    /**
     * List objects in the specified container.
     *
     * @param output
     *            the output
     * @param containerName
     *            the container name
     * @param fileName
     *            the file name
     * @param pattern
     *            the pattern
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private void listObjects(final ListOutput output, final String containerName, final String fileName,
            final String pattern) throws IOException {
        _log.debug("listObjects: {},{},{}", containerName == null ? "(null)" : containerName,
                fileName == null ? "(null)" : fileName, pattern == null ? "(null)" : pattern);
        final var storageClient = service.buildClient();
        final var containerClient = storageClient.getBlobContainerClient(containerName);
        final var owner = storageClient.getAccountName();
        final var ownerName = owner != null ? owner : "unknown";
        final List<String> list = new ArrayList<>();
        // Prepare wildcard matcher if needed
        Predicate<String> fileNameMatcher = _ -> true;
        if (fileName != null && !fileName.isBlank()) {
            final var matcher = FileSystems.getDefault().getPathMatcher("glob:" + fileName);
            fileNameMatcher = name -> matcher.matches(Path.of(name));
        }
        for (final BlobItem blobItem : containerClient.listBlobs()) {
            final var name = blobItem.getName();
            if (list.contains(name)) {
                // End of the listing!
                break;
            }
            list.add(name);
            final var properties = blobItem.getProperties();
            if (properties != null && (pattern == null || name.matches(pattern)) && fileNameMatcher.test(name)) {
                final var entry = Format.getFtpList("-rw-r--r--", getSetup().get(HOST_AZURE_FTPUSER, ownerName),
                        getSetup().get(HOST_AZURE_FTPGROUP, ownerName), String.valueOf(properties.getContentLength()),
                        properties.getLastModified().toEpochSecond() * 1000, name);
                output.add(entry);

                if (getDebug()) {
                    _log.debug("Adding entry: {}", entry);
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
            CURRENT_TRACE.remove();
            if (rotatingCredential) {
                try {
                    closeSessionResources(azureInput, () -> {
                        if (rotationConnections != null) {
                            rotationConnections.disposeLater().block(java.time.Duration.ofSeconds(10));
                        }
                    }, () -> {
                        if (rotationLoops != null) {
                            rotationLoops.disposeLater(java.time.Duration.ZERO, java.time.Duration.ofSeconds(10))
                                    .block(java.time.Duration.ofSeconds(15));
                        }
                    });
                    rotationClosed = (rotationConnections == null || rotationConnections.isDisposed())
                            && (rotationLoops == null || rotationLoops.isDisposed());
                    service = null;
                    return;
                } catch (final Exception failure) {
                    throw new IOException("Unable to confirm Azure session closure");
                }
            }
            _log.debug("Close connection");
            currentStatus = "CLOSE";
            StreamPlugThread.closeQuietly(azureInput);
            if (service != null) {
                service.shutdown();
            } else if (hasTransferSession()) {
                rotationClosed = true;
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
            // The calling thread identifies the attempt for the requests of the synchronous clients
            CURRENT_TRACE.set(trace);
        }
        if (closed.get()) {
            throw new IOException("Module closed");
        }
        currentStatus = status;
    }

    /**
     * Gets the path tokenizer.
     *
     * @param path
     *            the path
     *
     * @return the path tokenizer
     *
     * @throws FileNotFoundException
     *             the file not found exception
     */
    private static StringTokenizer getPathTokenizer(final String path) throws FileNotFoundException {
        final String normalizedPath;
        if (isNotEmpty(path)) {
            normalizedPath = Format.normalizePath(path);
        } else {
            normalizedPath = "";
        }
        _log.debug("NormalizedPath: {}", normalizedPath);
        return new StringTokenizer(normalizedPath, "/");
    }

    /**
     * Gets the sas token.
     *
     * @param sasUrl
     *            the sas url
     * @param sasSubscriptionKey
     *            the sas subscription key
     *
     * @return the sas token
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    static String getSasToken(final String sasUrl, final String sasSubscriptionKey) throws IOException {
        final var message = new StringBuilder();
        try (final var client = HttpClient.newBuilder().connectTimeout(java.time.Duration.ofSeconds(15)).build()) {
            final var request = HttpRequest.newBuilder().uri(URI.create(sasUrl))
                    .header("Ocp-Apim-Subscription-Key", sasSubscriptionKey).timeout(java.time.Duration.ofSeconds(30))
                    .GET().build();
            final HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200) {
                // Parse the JSON response and extract the SAS token from the 'token' key
                final var token = new ObjectMapper().readTree(response.body()).path("token").asText("");
                final var result = token.startsWith("?") ? token.substring(1) : token;
                if (result.isBlank()) {
                    throw new IOException("The SAS token endpoint returned no token");
                }
                return result;
            }
            message.append("Failed to get SAS token, Status Code: ").append(response.statusCode());
        } catch (final IOException e) {
            _log.warn("Failed to get SAS token", e);
            throw new IOException("Failed to get SAS token: " + e.getMessage(), e);
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            message.append("Failed to get SAS token: interrupted");
        }
        throw new IOException(message.toString());
    }

    /**
     * Gets the expiry of a SAS token (its se parameter).
     *
     * @param token
     *            the SAS token
     *
     * @return the expiry, or null when the token does not say
     */
    static Instant sasExpiry(final String token) {
        for (final var part : token.split("&")) {
            if (part.startsWith("se=")) {
                try {
                    return Instant.parse(
                            java.net.URLDecoder.decode(part.substring(3), java.nio.charset.StandardCharsets.UTF_8));
                } catch (final java.time.format.DateTimeParseException e) {
                    // A date without the time, for example
                    return null;
                }
            }
        }
        return null;
    }

    /**
     * Creates the credential of a Microsoft Entra ID service principal: the Login of the host is the application
     * (client) ID, and the Password its client secret, or the password of its PFX certificate.
     *
     * @param tenantId
     *            the tenant
     * @param clientId
     *            the application (client) ID
     * @param secret
     *            the client secret, or the password of the PFX certificate
     * @param certificate
     *            the PEM or PFX certificate file, if there is no client secret
     * @param authorityHost
     *            the Microsoft Entra ID login endpoint, empty for the public cloud
     *
     * @return the credential
     *
     * @throws IOException
     *             if the service principal is not complete
     */
    static com.azure.core.credential.TokenCredential servicePrincipal(final String tenantId, final String clientId,
            final String secret, final String certificate, final String authorityHost) throws IOException {
        if (isEmpty(clientId)) {
            throw new IOException("The service principal needs the application (client) ID as Login");
        }
        final var authority = isEmpty(authorityHost) ? null : authorityHost;
        if (isEmpty(certificate)) {
            if (isEmpty(secret)) {
                throw new IOException(
                        "The service principal needs the client secret as Password, or azure.clientCertificate");
            }
            final var builder = new ClientSecretCredentialBuilder().tenantId(tenantId).clientId(clientId)
                    .clientSecret(secret);
            return authority == null ? builder.build() : builder.authorityHost(authority).build();
        }
        final var file = java.nio.file.Path.of(certificate);
        if (!java.nio.file.Files.isReadable(file)) {
            throw new IOException("The service principal certificate " + certificate + " is not readable");
        }
        final var builder = new ClientCertificateCredentialBuilder().tenantId(tenantId).clientId(clientId);
        final var name = file.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
        if (name.endsWith(".pfx") || name.endsWith(".p12")) {
            if (isEmpty(secret)) {
                builder.pfxCertificate(certificate);
            } else {
                builder.pfxCertificate(certificate, secret);
            }
        } else {
            builder.pemCertificate(certificate);
        }
        return authority == null ? builder.build() : builder.authorityHost(authority).build();
    }

    private static String digest(final String value) {
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (final java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * The Class BlobServiceClientCache.
     */
    private static final class BlobServiceClientCache {

        /** The Constant instances. */
        private static final Map<String, BlobServiceClientCache> instances = new ConcurrentHashMap<>();

        /** The Constant mutexProvider. */
        private static final Synchronized mutexProvider = new Synchronized();

        /** The count number. */
        private final AtomicInteger countNumber = new AtomicInteger();

        /**
         * IP address of the most recently connected remote host for this client, tracked via the underlying
         * reactor-netty {@code HttpClient}, see {@link #getConnectedRemoteAddress()}.
         */
        private final java.util.concurrent.atomic.AtomicReference<String> lastRemoteAddress;

        /** The blol builder. */
        private final BlobServiceClientBuilder blolBuilder;

        /** The unique key. */
        private final String uniqueKey;

        /** When the SAS token expires (null when there is none or when it does not say). */
        private volatile Instant sasExpiresAt;

        boolean sasExpiresSoon() {
            final var expires = sasExpiresAt;
            return expires != null && Instant.now().plusSeconds(300).isAfter(expires);
        }

        /**
         * Gets the blob service client cache.
         *
         * @param sasUrl
         *            the sas url
         * @param sasSubscriptionKey
         *            the sas subscription key
         * @param accountName
         *            the account name
         * @param accountKey
         *            the account key
         * @param url
         *            the url
         * @param containerName
         *            the container name
         * @param mkContainer
         *            the mk container
         *
         * @return the blob service client cache
         *
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        static BlobServiceClientCache getBlobServiceClientCache(final String sasUrl, final String sasSubscriptionKey,
                final String accountName, final String accountKey, final String userAssignedClientId, final String url,
                final String containerName, final boolean mkContainer, final String tenantId,
                final String clientCertificate, final String authorityHost) throws IOException {
            // The key holds credentials, so only its digest is kept (and logged)
            final var key = digest(new StringBuilder(sasUrl).append('\0').append(sasSubscriptionKey).append('\0')
                    .append(accountName).append('\0').append(accountKey).append('\0').append(url).append('\0')
                    .append(containerName).append('\0').append(mkContainer).append('\0').append(userAssignedClientId)
                    .append('\0').append(tenantId).append('\0').append(clientCertificate).append('\0')
                    .append(authorityHost).toString());
            try (final var mutex = mutexProvider.getMutex(key)) {
                synchronized (mutex.lock()) {
                    var cacheIten = instances.get(key);
                    if (cacheIten != null && cacheIten.sasExpiresSoon()) {
                        // The SAS token is about to expire, so the next transfers get a new client with a new token
                        // (the transfers still running keep the previous one until they are done)
                        _log.debug("The SAS token is about to expire, renewing it");
                        instances.remove(key, cacheIten);
                        cacheIten = null;
                    }
                    if (cacheIten == null) {
                        final var lastRemoteAddress = new java.util.concurrent.atomic.AtomicReference<String>();
                        final var nettyHttpClient = reactor.netty.http.client.HttpClient.create()
                                .doOnConnected(connection -> {
                                    final var remoteAddress = connection.channel().remoteAddress();
                                    if (remoteAddress instanceof final java.net.InetSocketAddress inetSocketAddress
                                            && inetSocketAddress.getAddress() != null) {
                                        lastRemoteAddress.set(inetSocketAddress.getAddress().getHostAddress());
                                    }
                                });
                        final var builder = new BlobServiceClientBuilder()
                                .httpClient(new NettyAsyncHttpClientBuilder(nettyHttpClient).build()).endpoint(url)
                                .addPolicy(new TracePolicy());
                        Instant sasExpiresAt = null;
                        if (isNotEmpty(tenantId)) {
                            // Using a Microsoft Entra ID service principal
                            _log.debug("Using Microsoft Entra ID service principal");
                            builder.credential(servicePrincipal(tenantId, accountName, accountKey, clientCertificate,
                                    authorityHost));
                        } else if (isNotEmpty(accountName) && isNotEmpty(accountKey)) {
                            // Using storage shared key credentials
                            _log.debug("Using storage shared key credentials");
                            builder.credential(new StorageSharedKeyCredential(accountName, accountKey));
                        } else if (isNotEmpty(sasUrl) && isNotEmpty(sasSubscriptionKey)) {
                            // Using SAS token
                            _log.debug("Using SAS token");
                            final var sasToken = getSasToken(sasUrl, sasSubscriptionKey);
                            sasExpiresAt = sasExpiry(sasToken);
                            builder.sasToken(sasToken);
                        } else if (isNotEmpty(userAssignedClientId)) {
                            // Using user-assigned managed identity
                            _log.debug("Using user-assigned managed identity");
                            final var managedIdentityCredential = new ManagedIdentityCredentialBuilder()
                                    .clientId(userAssignedClientId).build();
                            builder.credential(managedIdentityCredential);
                        }
                        cacheIten = new BlobServiceClientCache(key, builder, lastRemoteAddress);
                        cacheIten.sasExpiresAt = sasExpiresAt;
                        instances.put(key, cacheIten);
                        try {
                            if (mkContainer && isNotEmpty(containerName)) {
                                final var containerClient = cacheIten.getBlobContainerClient(containerName);
                                if (!containerClient.exists()) {
                                    _log.debug("Creating Container {}", containerName);
                                    containerClient.create();
                                }
                            }
                        } catch (final Throwable t) {
                            // Roll back the just-inserted entry so it is not orphaned in the static
                            // map (never locked, hence never eligible for shutdown()) and so that the
                            // next attempt retries the container creation instead of silently skipping
                            // it forever against a half-initialized cache entry.
                            instances.remove(key, cacheIten);
                            throw t;
                        }
                    }
                    cacheIten.lock();
                    return cacheIten;
                }
            }
        }

        /**
         * Instantiates a new blob service client cache.
         *
         * @param key
         *            the key
         * @param builder
         *            the builder
         */
        BlobServiceClientCache(final String key, final BlobServiceClientBuilder builder,
                final java.util.concurrent.atomic.AtomicReference<String> lastRemoteAddress) {
            uniqueKey = key;
            blolBuilder = builder;
            this.lastRemoteAddress = lastRemoteAddress;
            _log.debug("Cache {}", key);
        }

        /**
         * Returns the IP address of the most recently connected remote host for this client, or {@code null} if none
         * has connected yet. Used by "Live ECPDS Earth" to report the real endpoint actually reached, since some Azure
         * Blob Storage endpoints may resolve to a different IP on every lookup.
         *
         * @return the connected remote address
         */
        String getConnectedRemoteAddress() {
            return lastRemoteAddress.get();
        }

        /**
         * Gets the blob container client.
         *
         * @param containerName
         *            the container name
         *
         * @return the blob container client
         */
        BlobContainerClient getBlobContainerClient(final String containerName) {
            return buildClient().getBlobContainerClient(containerName);
        }

        /**
         * Builds the client.
         *
         * @return the blob service client
         */
        BlobServiceClient buildClient() {
            return blolBuilder.buildClient();
        }

        /**
         * Builds the async client.
         *
         * @return the blob service async client
         */
        BlobServiceAsyncClient buildAsyncClient() {
            return blolBuilder.buildAsyncClient();
        }

        /**
         * Lock.
         */
        void lock() {
            final var count = countNumber.addAndGet(1);
            _log.debug("Lock {}: {}", uniqueKey, count);
        }

        /**
         * Shutdown.
         */
        void shutdown() {
            var close = false;
            try (final var mutex = mutexProvider.getMutex(uniqueKey)) {
                synchronized (mutex.lock()) {
                    final var count = countNumber.addAndGet(-1);
                    if (close = count <= 0) {
                        instances.remove(uniqueKey, this);
                    }
                    _log.debug("Free {}:{}", uniqueKey, count);
                }
            }
            if (close) {
                _log.debug("Shutdown {}", uniqueKey);
            }
        }
    }

    /**
     * Creates a reactive {@link Flux} of {@link ByteBuffer} from the provided {@link InputStream}, suitable for
     * streaming large data to Azure or other reactive consumers.
     *
     * @param input
     *            the input stream to be streamed; must not be null
     *
     * @return a Flux of ByteBuffer representing the stream content
     *
     * @throws IOException
     *             if an I/O error occurs while wrapping or preparing the input stream
     * @throws IllegalArgumentException
     *             if the configured chunk size exceeds {@link Integer#MAX_VALUE}
     */
    private Flux<ByteBuffer> createStreamingFlux(final InputStream input) throws IOException {
        final var chunkSizeLong = getSetup().getByteSize(HOST_AZURE_CHUNK_SIZE).size();
        if (chunkSizeLong > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Chunk size too large: " + chunkSizeLong);
        }
        final var in = getMarkSupportedInputStream(getMD5InputStream(input));
        final var chunkSize = (int) chunkSizeLong;
        return (chunkSize == 0 ? FluxUtil.toFluxByteBuffer(in) : FluxUtil.toFluxByteBuffer(in, chunkSize))
                .subscribeOn(Schedulers.boundedElastic());
    }

    /** What happened during this attempt, published to the Mover for the failed attempts. */
    private volatile DeliveryTrace deliveryTrace;

    /** The trace of the attempt running on this thread (the Azure clients are shared between the attempts). */
    private static final ThreadLocal<DeliveryTrace> CURRENT_TRACE = new ThreadLocal<>();

    /** The key of the trace in the Reactor context of the asynchronous calls. */
    private static final String TRACE_KEY = "ecpds.deliveryTrace";

    /**
     * Gives the asynchronous call access to the trace of this attempt (the call runs on other threads).
     *
     * @param <T>
     *            the type
     * @param mono
     *            the call
     *
     * @return the call
     */
    private <T> Mono<T> traced(final Mono<T> mono) {
        final var trace = deliveryTrace;
        return trace == null ? mono : mono.contextWrite(context -> context.put(TRACE_KEY, trace));
    }

    /**
     * Records each HTTP request of the Azure clients (retries included): method, target without the query (which holds
     * the SAS token), status, time and the Azure request id and error code. Never records a request header.
     */
    private static final class TracePolicy implements HttpPipelinePolicy {
        @Override
        public HttpPipelinePosition getPipelinePosition() {
            return HttpPipelinePosition.PER_RETRY;
        }

        private static String target(final HttpPipelineCallContext context) {
            final var url = context.getHttpRequest().getUrl();
            return context.getHttpRequest().getHttpMethod() + " " + url.getHost() + url.getPath();
        }

        private static void response(final DeliveryTrace trace, final com.azure.core.http.HttpResponse response,
                final long started) {
            final var line = new StringBuilder("< ").append(response.getStatusCode()).append(" in ")
                    .append((System.nanoTime() - started) / 1_000_000).append("ms");
            for (final var name : new String[] { "x-ms-error-code", "x-ms-request-id", "retry-after" }) {
                final var value = response.getHeaderValue(name);
                if (value != null) {
                    line.append(' ').append(name).append('=').append(value);
                }
            }
            trace.line(line.toString());
        }

        @Override
        public Mono<com.azure.core.http.HttpResponse> process(final HttpPipelineCallContext context,
                final HttpPipelineNextPolicy next) {
            return Mono.deferContextual(reactor -> {
                final DeliveryTrace trace = reactor.getOrDefault(TRACE_KEY, CURRENT_TRACE.get());
                if (trace == null) {
                    return next.process();
                }
                final var started = System.nanoTime();
                trace.line("> " + target(context));
                return next.process().doOnNext(r -> response(trace, r, started))
                        .doOnError(e -> trace.line("request failed after " + (System.nanoTime() - started) / 1_000_000
                                + "ms: " + DeliveryTrace.describe(e)));
            });
        }

        @Override
        public com.azure.core.http.HttpResponse processSync(final HttpPipelineCallContext context,
                final HttpPipelineNextSyncPolicy next) {
            final var trace = CURRENT_TRACE.get();
            if (trace == null) {
                return next.processSync();
            }
            final var started = System.nanoTime();
            trace.line("> " + target(context));
            try {
                final var r = next.processSync();
                response(trace, r, started);
                return r;
            } catch (final RuntimeException e) {
                trace.line("request failed after " + (System.nanoTime() - started) / 1_000_000 + "ms: "
                        + DeliveryTrace.describe(e));
                throw e;
            }
        }
    }
}
