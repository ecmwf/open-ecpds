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

package ecmwf.ecpds.mover.service;

/**
 * ECMWF Product Data Store (OpenECPDS) Project
 *
 * @author Laurent Gougeon - syi@ecmwf.int, ECMWF.
 * @version 6.7.7
 * @since 2024-07-01
 */

import java.io.BufferedReader;
import java.io.Closeable;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.URI;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.Formatter;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringTokenizer;
import java.util.stream.Collectors;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HEAD;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.OPTIONS;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.WebApplicationException;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Response.ResponseBuilder;
import jakarta.ws.rs.core.StreamingOutput;
import jakarta.ws.rs.core.UriInfo;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.eclipse.jetty.io.EofException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;

import ecmwf.common.database.DataFile;
import ecmwf.common.database.DataTransfer;
import ecmwf.common.database.DataFileVersion;
import ecmwf.common.database.GribSnapshotStore;
import ecmwf.common.database.PortalTraffic;
import ecmwf.common.database.ExistingStorageDirectory;
import ecmwf.common.database.Host;
import ecmwf.common.ecaccess.EccmdException;
import ecmwf.common.ecaccess.FileListElement;
import ecmwf.common.ecaccess.NativeAuthenticationProvider;
import ecmwf.common.ecaccess.StarterServer;
import ecmwf.common.ecaccess.UserSession;
import ecmwf.common.ecaccess.UserSession.DownloadFile;
import ecmwf.common.ecaccess.UserSession.DownloadRange;
import ecmwf.common.ectrans.ECtransOptions;
import ecmwf.common.technical.Cnf;
import ecmwf.common.technical.MonitoredInputStream;
import ecmwf.common.technical.MonitoredOutputStream;
import ecmwf.common.technical.ProxyEvent;
import ecmwf.common.technical.ProxySocket;
import ecmwf.common.technical.StreamPlugThread;
import ecmwf.common.text.BASE64Coder;
import ecmwf.common.text.Format;
import ecmwf.common.version.Version;
import ecmwf.ecpds.master.LiveTransferSample;
import ecmwf.ecpds.master.NotificationHistory;
import ecmwf.ecpds.mover.MoverProvider;
import ecmwf.ecpds.mover.MoverServer;
import ecmwf.ecpds.mover.plugin.http.DirectHttpUpload;
import ecmwf.ecpds.mover.plugin.http.DirectHttpUploadSession;
import ecmwf.ecpds.mover.service.RESTClient.MonitorRequest;
import ecmwf.ecpds.mover.service.RESTClient.PutRequest;
import ecmwf.ecpds.mover.service.RESTClient.UpdateDataRequest;

/**
 * The Class RESTServer.
 */
@Path("")
public final class RESTServer {
    private record AvisoReplayProxyRequest(String user, String destination, String target, long after, Long upper,
            Long fromTime, Long toTime, int limit) {
    }

    /** The Constant _log. */
    private static final Logger _log = LogManager.getLogger(RESTServer.class);

    /** The Constant mover. */
    private static final MoverServer mover = StarterServer.getInstance(MoverServer.class);

    /** The Constant REGISTER_FILE. */
    private static final String REGISTER_FILE = Cnf.at("HttpPlugin", "registerFile");

    /** The Constant LOGIN_FILE. */
    private static final String LOGIN_FILE = Cnf.at("HttpPlugin", "loginFile");

    /** The Constant registerContent. */
    private static final StringBuilder registerContent = new StringBuilder();

    /** The Constant loginContent. */
    private static final StringBuilder loginContent = new StringBuilder();

    /** The Constant MULTIPART_BOUNDARY. */
    private static final String MULTIPART_BOUNDARY = "MULTIPART_BYTERANGES";

    /** The Constant CONTENT_TYPE. */
    private static final String CONTENT_TYPE = "Content-Type";

    /** The Constant CONTENT_LENGTH. */
    private static final String CONTENT_LENGTH = "Content-Length";

    /** The Constant CONTENT_DISPOSITION. */
    private static final String CONTENT_DISPOSITION = "Content-Disposition";

    /** The Constant CONTENT_RANGE. */
    private static final String CONTENT_RANGE = "Content-Range";

    /** The Constant LAST_MODIFIED. */
    private static final String LAST_MODIFIED = "Last-Modified";

    /** The Constant ACCEPT_RANGES. */
    private static final String ACCEPT_RANGES = "Accept-Ranges";

    /** The Constant ACCEPT. */
    private static final String ACCEPT = "Accept";

    /** The Constant RANGE. */
    private static final String RANGE = "Range";

    /** The Constant IF_MODIFIED_SINCE. */
    private static final String IF_MODIFIED_SINCE = "If-Modified-Since";

    /** The Constant IF_NONE_MATCH. */
    private static final String IF_NONE_MATCH = "If-None-Match";

    /** The Constant IF_UNMODIFIED_SINCE. */
    private static final String IF_UNMODIFIED_SINCE = "If-Unmodified-Since";

    /** The Constant IF_RANGE. */
    private static final String IF_RANGE = "If-Range";

    /** The Constant CACHE_CONTROL. */
    private static final String CACHE_CONTROL = "Cache-Control";

    /** The Constant NO_CACHE. */
    private static final String NO_CACHE = "no-cache";

    /** The Constant ETAG. */
    private static final String ETAG = "ETag";

    /** The Constant RESERVED_HEADERS. */
    private static final Set<String> RESERVED_HEADERS = Set.of(ACCEPT_RANGES.toLowerCase(),
            CONTENT_DISPOSITION.toLowerCase(), ETAG.toLowerCase(), LAST_MODIFIED.toLowerCase());

    private static final java.util.concurrent.Semaphore notificationStreams = new java.util.concurrent.Semaphore(
            Math.max(1, Cnf.at("NotificationHistorySSE", "maxStreams", 16)));

    @GET
    @Path("inspect/{scanner}/{encoded}")
    @Produces("application/x-ndjson")
    public Response inspectFile(@Context final UriInfo ui, @HeaderParam("authorization") final String authorization,
            @Context final HttpServletRequest request, @Context final HttpServletResponse response,
            @PathParam("scanner") final String scanner, @PathParam("encoded") final String encoded,
            @QueryParam("from") final String from, @QueryParam("count") final String count) {
        return inspectFile(ui, authorization, request, response, scanner, encoded, from, count, null);
    }

    @GET
    @Path("home/{user}/inspect/{scanner}/{encoded}")
    @Produces("application/x-ndjson")
    public Response inspectHomeFile(@Context final UriInfo ui, @Context final HttpServletRequest request,
            @Context final HttpServletResponse response, @PathParam("user") final String user,
            @PathParam("scanner") final String scanner, @PathParam("encoded") final String encoded,
            @QueryParam("from") final String from, @QueryParam("count") final String count) {
        return inspectFile(ui, null, request, response, scanner, encoded, from, count, user);
    }

    private Response inspectFile(final UriInfo ui, final String authorization, final HttpServletRequest request,
            final HttpServletResponse response, final String scanner, final String encoded, final String from,
            final String count, final String homeUser) {
        checkIsControlChannel(ui);
        if (!InspectionService.supports(scanner)) {
            throw newException(404, "Inspection scanner not found");
        }
        final var path = gribOriginalPath(encoded);
        final long first;
        final int pageSize;
        try {
            first = from == null ? 1 : Long.parseLong(from);
            pageSize = count == null ? 25 : Integer.parseInt(count);
            if (first < 1 || pageSize < 1 || pageSize > 1000) {
                throw new NumberFormatException();
            }
        } catch (final NumberFormatException failure) {
            throw newException(400, "Invalid inspection page");
        }
        final var ifMatch = request.getHeader("If-Match");
        final var scheme = request.getScheme();
        final var remote = request.getRemoteAddr();
        if (!InspectionService.reserve()) {
            throw newException(429, "Inspection capacity reached");
        }
        UserSession session = null;
        InspectionService.PendingResponse pending = null;
        var transferred = false;
        try {
            final var auth = homeUser == null ? authorization : getHomeAuthorization(homeUser, request);
            session = getUserSession(auth, request, response);
            final var activeSession = session;
            final var setup = session.getECtransSetup();
            if (setup == null) {
                throw newException(403, "Inspection is not available for this user");
            }
            if (!setup.getBoolean(ECtransOptions.USER_PORTAL_INSPECTOR_BUTTON)) {
                throw newException(403, "Inspection is disabled for this user");
            }
            final var maxMessages = setup.getInteger(ECtransOptions.USER_PORTAL_INSPECTION_MAX_MESSAGES);
            final Duration duration;
            try {
                duration = InspectionService
                        .duration(setup.get(ECtransOptions.USER_PORTAL_INSPECTION_MAX_DURATION, (String) null));
            } catch (final IllegalArgumentException failure) {
                throw newException(500, "Invalid inspection limits");
            }
            if (maxMessages < 0) {
                throw newException(500, "Invalid inspection limits");
            }
            final var lease = new InspectionService.PendingResponse(() -> activeSession.close(true));
            pending = lease;
            final StreamingOutput output = stream -> {
                if (!lease.claim()) {
                    stream.write("{\"type\":\"error\",\"message\":\"Inspection response expired\"}\n"
                            .getBytes(StandardCharsets.UTF_8));
                    stream.flush();
                    return;
                }
                final var storeScanner = InspectionService.usesStore(scanner) ? InspectionService.scanner(scanner)
                        : null;
                InspectionService.stream(stream, scanner, first, pageSize, maxMessages, duration, control -> {
                    control.check();
                    if (storeScanner != null) {
                        return openInspectionStore(activeSession, storeScanner, path, ifMatch, control, scheme, remote);
                    }
                    final var name = getFilename(activeSession, path);
                    final var download = activeSession.prepareDownload(name);
                    final var element = download.element();
                    if (element.isDirectory() || element.getSize() == null || element.getComment() == null
                            || element.getETag() == null || download.opener() == null) {
                        throw new IOException("Not a regular versioned file");
                    }
                    final var etag = element.getETag();
                    if (ifMatch != null && !"*".equals(ifMatch)
                            && !java.util.Arrays.stream(ifMatch.split(",")).anyMatch(
                                    value -> etag.equals(value.trim()) || ("\"" + etag + "\"").equals(value.trim()))) {
                        throw new InspectionService.VersionChanged();
                    }
                    final long size = Long.parseLong(element.getSize());
                    if (size < 0) {
                        throw new IOException("Invalid file size");
                    }
                    control.check();
                    return new InspectionService.Source(new InspectionInput(activeSession, download, etag, size,
                            control, scheme, mover.getRoot(), remote), etag, () -> {
                                final var current = activeSession.prepareDownload(name).element();
                                if (current.isDirectory() || !etag.equals(current.getETag())
                                        || !element.getSize().equals(current.getSize())) {
                                    throw new InspectionService.VersionChanged();
                                }
                            });
                }, () -> activeSession.close(true));
            };
            final var result = Response.ok(output, "application/x-ndjson").header(CACHE_CONTROL, "no-store")
                    .header("X-Content-Type-Options", "nosniff").build();
            transferred = true;
            return result;
        } finally {
            if (!transferred && (pending == null || pending.claim())) {
                try {
                    if (session != null) {
                        session.close(true);
                    }
                } finally {
                    InspectionService.release();
                }
            }
        }
    }

    /**
     * Opens the files of a multi-file object (e.g. a Zarr store) for an inspection. The version of the object is the
     * one of its first marker file; it is checked again when the inspection ends.
     */
    private InspectionService.Source openInspectionStore(final UserSession session, final InspectionScanner scanner,
            final String path, final String ifMatch, final InspectionService.Control control, final String scheme,
            final String remote) throws Exception {
        final var root = scanner.storeRoot(path);
        if (root == null) {
            throw new IOException("Invalid inspection path");
        }
        final var store = new PortalInspectionStore(session, getFilename(session, root), control, scheme,
                mover.getRoot(), remote);
        try {
            String marker = null;
            String etag = null;
            for (final var candidate : scanner.versionMarkers()) {
                etag = store.etag(candidate);
                if (etag != null) {
                    marker = candidate;
                    break;
                }
            }
            if (etag == null) {
                throw new InspectionScanner.UnsupportedFormat("Not a supported multi-file object");
            }
            final var version = etag;
            final var versionMarker = marker;
            if (ifMatch != null && !"*".equals(ifMatch) && !java.util.Arrays.stream(ifMatch.split(","))
                    .anyMatch(value -> version.equals(value.trim()) || ("\"" + version + "\"").equals(value.trim()))) {
                throw new InspectionService.VersionChanged();
            }
            return new InspectionService.Source(new PortalInspectionStore.Input(store), version, () -> {
                if (!version.equals(store.etag(versionMarker))) {
                    throw new InspectionService.VersionChanged();
                }
            }, store);
        } catch (final Throwable failure) {
            store.close();
            throw failure;
        }
    }

    /**
     * Get version.
     *
     * @param ui
     *            the ui
     *
     * @return the response
     */
    @GET
    @Path("grib-pairs/{encoded}/latest")
    @Produces(MediaType.APPLICATION_JSON)
    public Response gribPairLatest(@Context final UriInfo ui, @HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @Context final HttpServletResponse response,
            @PathParam("encoded") final String encoded) {
        return gribPairLatest(ui, authString, request, response, encoded, null);
    }

    private Response gribPairLatest(final UriInfo ui, final String authString, final HttpServletRequest request,
            final HttpServletResponse response, final String encoded, final String homeUser) {
        checkIsControlChannel(ui);
        final var session = getUserSession(authString, request, response);
        try {
            final var path = gribOriginalPath(encoded);
            final var snapshot = latestGribSnapshot(session, path);
            final var route = ui.getBaseUriBuilder();
            if (homeUser != null) {
                route.path("home").path(homeUser);
            }
            final var base = route.path("grib-pairs").path(encoded).path(snapshot.id()).build().toString();
            return Response.ok("{\"index\":\"" + base + "/source.index\",\"source\":\"" + base + "/source.grib2\"}")
                    .header(CACHE_CONTROL, NO_CACHE).build();
        } catch (final WebApplicationException e) {
            throw _toBrowserError(request, e);
        } catch (final EccmdException e) {
            throw _toBrowserError(request, _mapEccmdException(e));
        } catch (final ecmwf.ecpds.master.MasterException e) {
            throw _toBrowserError(request, _mapEccmdException(new EccmdException(e.getMessage())));
        } catch (final Exception e) {
            _log.warn("GRIB snapshot discovery failed", e);
            throw _toBrowserError(request, newException(e, 500, "GRIB snapshot discovery failed"));
        } finally {
            if (session != null) {
                session.close(true);
            }
        }
    }

    private static boolean matchesGribSnapshot(final FileListElement element,
            final GribSnapshotStore.Generation snapshot) {
        if (element.isDirectory() || element.getDestination() == null || element.getDataFileId() == null
                || element.getComment() == null || element.getTransferTimeBase() == null || snapshot == null) {
            return false;
        }
        try {
            final var owner = snapshot.owner();
            return owner.destination().equals(element.getDestination())
                    && owner.transfer() == Long.parseLong(element.getComment())
                    && owner.file() == element.getDataFileId()
                    && owner.instance() == (element.getSnapshotFileInstance() == null ? -1
                            : element.getSnapshotFileInstance())
                    && java.util.Objects.equals(element.getTarget(), snapshot.target())
                    && element.getTransferTimeBase() == snapshot.timeBase();
        } catch (final NumberFormatException invalid) {
            return false;
        }
    }

    private static GribSnapshotStore.Generation latestGribSnapshot(final UserSession session, final String path)
            throws Exception {
        final var filename = getFilename(session, path);
        final var element = session.prepareDownload(filename).element();
        if (element.isDirectory() || element.getDestination() == null || element.getDataFileId() == null
                || element.getComment() == null) {
            throw newException(404, "GRIB source not found");
        }
        final var instance = element.getSnapshotFileInstance() == null ? -1 : element.getSnapshotFileInstance();
        final var service = mover.getDataFileAccessInterface();
        final var id = service.getLatestGribSnapshot(element.getDestination(), Long.parseLong(element.getComment()),
                element.getDataFileId(), instance);
        final var snapshot = id == null ? null : service.getGribSnapshot(id);
        if (!matchesGribSnapshot(element, snapshot)) {
            throw newException(404, "GRIB snapshot not available for this path");
        }
        session.checkGribSnapshotPermission(filename, snapshot);
        checkGribDownloadQuota(session);
        return snapshot;
    }

    private static FileListElement[] portalIndexEntries(final UserSession session, final String directory,
            final FileListElement[] entries) throws Exception {
        final var names = new java.util.HashSet<String>();
        final var candidates = new java.util.HashMap<String, FileListElement>();
        final var ambiguous = new java.util.HashSet<String>();
        for (final var entry : entries) {
            names.add(entry.getName());
            final var alias = entry.isDirectory() ? null : UserSession.gribIndexName(entry.getName());
            if (alias != null && candidates.putIfAbsent(alias, entry) != null) {
                ambiguous.add(alias);
            }
        }
        final var byTransfer = new java.util.HashMap<Long, FileListElement>();
        for (final var candidate : candidates.entrySet()) {
            final var source = candidate.getValue();
            if (names.contains(candidate.getKey()) || ambiguous.contains(candidate.getKey())
                    || source.getDestination() == null || source.getDataFileId() == null
                    || source.getComment() == null) {
                continue;
            }
            try {
                byTransfer.put(Long.parseLong(source.getComment()), source);
            } catch (final NumberFormatException ignored) {
                // This listing entry is not a data transfer.
            }
        }
        if (byTransfer.isEmpty()) {
            return entries;
        }
        try {
            checkGribDownloadQuota(session);
        } catch (final EccmdException | IOException denied) {
            return entries;
        }
        final var result = new ArrayList<FileListElement>(java.util.Arrays.asList(entries));
        final var transfers = new ArrayList<>(byTransfer.keySet());
        try {
            for (int first = 0; first < transfers.size(); first += 256) {
                final var batch = new ArrayList<>(transfers.subList(first, Math.min(first + 256, transfers.size())));
                for (final var snapshot : mover.getDataFileAccessInterface().getLatestGribSnapshots(batch)) {
                    final var source = byTransfer.get(snapshot.owner().transfer());
                    if (source == null || snapshot.indexSize() < 0 || !matchesGribSnapshot(source, snapshot)) {
                        continue;
                    }
                    try {
                        session.checkGribSnapshotPermission(getFilename(session, directory + "/" + source.getName()),
                                snapshot);
                    } catch (final EccmdException denied) {
                        continue;
                    }
                    final var entry = (FileListElement) source.clone();
                    entry.setName(UserSession.gribIndexName(source.getName()));
                    entry.setSize(Long.toString(snapshot.indexSize()));
                    entry.setComment("-");
                    entry.setFileVersion(null, null, 0, 0, null);
                    result.add(entry);
                }
            }
        } catch (final IOException | ecmwf.ecpds.master.MasterException unavailable) {
            _log.warn("Could not discover GRIB indexes for portal listing", unavailable);
            return entries;
        }
        return result.toArray(FileListElement[]::new);
    }

    private static Response portalIndexRedirect(final UserSession session, final UriInfo ui,
            final HttpServletRequest request, final String filename) throws Exception {
        if (filename == null || !filename.endsWith(".index")) {
            return null;
        }
        try {
            session.getFileListElement(getFilename(session, filename));
            return null;
        } catch (final FileNotFoundException missing) {
            // A real file always takes precedence over a virtual index.
        }
        final int slash = filename.lastIndexOf('/');
        final var directory = slash < 0 ? "" : filename.substring(0, slash);
        final var alias = filename.substring(slash + 1);
        final var source = session.findGribIndexSource(getFilename(session, directory), alias);
        if (source == null) {
            return null;
        }
        final var path = directory.isEmpty() ? source : directory + "/" + source;
        final var snapshot = latestGribSnapshot(session, path);
        final var encoded = java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString(path.getBytes(StandardCharsets.UTF_8));
        final var route = ui.getBaseUriBuilder();
        final var segments = ui.getPathSegments();
        if (segments.size() >= 2 && "home".equals(segments.get(0).getPath())) {
            route.path("home").path(segments.get(1).getPath());
        }
        final var target = route.path("grib-pairs").path(encoded).path(snapshot.id()).path("source.index").build();
        return Response.temporaryRedirect(target).header(CACHE_CONTROL, NO_CACHE).build();
    }

    @GET
    @Path("home/{user}/grib-pairs/{encoded}/latest")
    @Produces(MediaType.APPLICATION_JSON)
    public Response homeGribPairLatest(@Context final UriInfo ui, @Context final HttpServletRequest request,
            @Context final HttpServletResponse response, @PathParam("user") final String user,
            @PathParam("encoded") final String encoded) {
        return gribPairLatest(ui, getHomeAuthorization(user, request), request, response, encoded, user);
    }

    @GET
    @Path("home/{user}/grib-pairs/{encoded}/{generation}/{name}")
    @Produces({ MediaType.APPLICATION_OCTET_STREAM, MediaType.TEXT_PLAIN })
    public Response homeGribPairGet(@Context final UriInfo ui, @Context final HttpServletRequest request,
            @Context final HttpServletResponse response, @PathParam("user") final String user,
            @PathParam("encoded") final String encoded, @PathParam("generation") final String generation,
            @PathParam("name") final String name) {
        return gribPairGet(ui, getHomeAuthorization(user, request), request, response, encoded, generation, name);
    }

    @HEAD
    @Path("home/{user}/grib-pairs/{encoded}/{generation}/{name}")
    public Response homeGribPairHead(@Context final UriInfo ui, @Context final HttpServletRequest request,
            @Context final HttpServletResponse response, @PathParam("user") final String user,
            @PathParam("encoded") final String encoded, @PathParam("generation") final String generation,
            @PathParam("name") final String name) {
        return gribPairGet(ui, getHomeAuthorization(user, request), request, response, encoded, generation, name);
    }

    @HEAD
    @Path("grib-pairs/{encoded}/{generation}/{name}")
    public Response gribPairHead(@Context final UriInfo ui, @HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @Context final HttpServletResponse response,
            @PathParam("encoded") final String encoded, @PathParam("generation") final String generation,
            @PathParam("name") final String name) {
        return gribPairGet(ui, authString, request, response, encoded, generation, name);
    }

    @GET
    @Path("grib-pairs/{encoded}/{generation}/{name}")
    @Produces({ MediaType.APPLICATION_OCTET_STREAM, MediaType.TEXT_PLAIN })
    public Response gribPairGet(@Context final UriInfo ui, @HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @Context final HttpServletResponse response,
            @PathParam("encoded") final String encoded, @PathParam("generation") final String generation,
            @PathParam("name") final String name) {
        checkIsControlChannel(ui);
        final var session = getUserSession(authString, request, response);
        try {
            if (!"source.index".equals(name) && !"source.grib2".equals(name)) {
                throw newException(404, "GRIB snapshot not found");
            }
            final var service = mover.getDataFileAccessInterface();
            final var snapshot = service.getGribSnapshot(generation);
            if (snapshot == null) {
                throw newException(404, "GRIB snapshot not found");
            }
            session.checkGribSnapshotPermission(getFilename(session, gribOriginalPath(encoded)), snapshot);
            checkGribDownloadQuota(session);
            final boolean index = "source.index".equals(name);
            final long size = index ? snapshot.indexSize() : snapshot.sourceSize();
            final String etag = "\"" + generation + (index ? "-index\"" : "-source\"");
            final var ifMatch = request.getHeader("If-Match");
            if (ifMatch != null && !ifMatch.trim().equals("*")
                    && !java.util.Arrays.asList(ifMatch.split("\\s*,\\s*")).contains(etag)) {
                throw newException(412, "GRIB snapshot version mismatch");
            }
            if (GribSnapshotHttpSupport.noneMatch(request.getHeader(IF_NONE_MATCH), etag)) {
                return Response.notModified().header(ETAG, etag).header(CACHE_CONTROL, NO_CACHE).build();
            }
            final GribSnapshotHttpSupport.Range range;
            try {
                range = GribSnapshotHttpSupport.range(request.getHeader(RANGE), request.getHeader(IF_RANGE), etag,
                        size);
            } catch (final IllegalArgumentException invalid) {
                return Response.status(416).header(CONTENT_RANGE, "bytes */" + size).header(CACHE_CONTROL, NO_CACHE)
                        .type(MediaType.TEXT_PLAIN).entity("Range Not Satisfiable").build();
            }
            final long first = range.start();
            final long last = range.end();
            final var builder = range.partial() ? Response.status(206) : Response.ok();
            builder.header(ETAG, etag).header(CACHE_CONTROL, NO_CACHE).header(ACCEPT_RANGES, "bytes")
                    .header(CONTENT_LENGTH, size == 0 ? 0 : last - first + 1);
            if (index) {
                builder.type("text/plain; charset=UTF-8").header("X-Content-Type-Options", "nosniff");
            } else {
                builder.type(MediaType.APPLICATION_OCTET_STREAM);
            }
            if (range.partial()) {
                builder.header(CONTENT_RANGE, "bytes " + first + "-" + last + "/" + size);
            }
            if ("HEAD".equals(request.getMethod())) {
                return builder.build();
            }
            final var streamUser = session.getUser();
            final var streamToken = session.getToken();
            final var openAccess = "open-access".equals(session.getPortalService());
            final StreamingOutput output = stream -> {
                final UserSession streamSession;
                final String reservation;
                if (openAccess) {
                    streamSession = getUserSession(authString, request, response);
                    reservation = null;
                } else {
                    String token = null;
                    UserSession acquired = null;
                    try {
                        token = mover.getMasterInterface().reserveGribSnapshotConnection(streamUser);
                        acquired = NativeAuthenticationProvider.getInstance().getUserSession(request.getRemoteAddr(),
                                streamUser, MoverProvider.PORTAL_SESSION_PREFIX + streamToken, "https",
                                (Closeable) () -> response.sendError(-1));
                        streamSession = acquired;
                        reservation = token;
                    } catch (final Exception failure) {
                        if (acquired != null) {
                            try {
                                acquired.close(true);
                            } catch (final RuntimeException cleanup) {
                                failure.addSuppressed(cleanup);
                            }
                        }
                        if (token != null) {
                            try {
                                mover.getMasterInterface().releaseGribSnapshotConnection(streamUser, token);
                            } catch (final Exception cleanup) {
                                failure.addSuppressed(cleanup);
                            }
                        }
                        throw new IOException("Cannot reauthorize GRIB snapshot stream", failure);
                    }
                }
                final long started = System.currentTimeMillis();
                final long startedNanos = System.nanoTime();
                final long[] sent = { 0 };
                boolean success = false;
                boolean startedStream = false;
                try {
                    final var agent = request.getHeader("User-Agent");
                    if (agent != null && !agent.isBlank()) {
                        streamSession.setClientAgent(agent);
                    }
                    final var current = service.getGribSnapshot(generation);
                    if (current == null || !current.equals(snapshot)) {
                        throw new IOException("GRIB snapshot no longer available");
                    }
                    streamSession.checkGribSnapshotPermission(getFilename(streamSession, gribOriginalPath(encoded)),
                            current);
                    checkGribDownloadQuota(streamSession);
                    final long rate = service.getGribSnapshotRate(current.owner().destination());
                    streamSession.startStreamOut();
                    startedStream = true;
                    final var counted = new FilterOutputStream(stream) {
                        @Override
                        public void write(final byte[] bytes, final int offset, final int count) throws IOException {
                            if (rate > 0) {
                                final long due = (long) Math.min(Long.MAX_VALUE,
                                        ((double) sent[0] + count) / rate * 1_000_000_000d);
                                final long delay = due - (System.nanoTime() - startedNanos);
                                if (delay > 0) {
                                    try {
                                        Thread.sleep(delay / 1_000_000, (int) (delay % 1_000_000));
                                    } catch (final InterruptedException interrupted) {
                                        Thread.currentThread().interrupt();
                                        throw new IOException("GRIB snapshot download interrupted", interrupted);
                                    }
                                }
                            }
                            out.write(bytes, offset, count);
                            sent[0] += count;
                            streamSession.addBytesOut(count);
                        }
                    };
                    final long length = size == 0 ? 0 : last - first + 1;
                    if (length > 0) {
                        final var dataProxy = service.openGribSnapshot(generation, index, first, length);
                        boolean completed = false;
                        try {
                            try (var input = dataProxy.getDataInputStream()) {
                                GribSnapshotHttpSupport.copy(input, counted, length);
                            }
                            service.check(dataProxy);
                            completed = true;
                        } finally {
                            if (!completed) {
                                try {
                                    service.cancelDownloadProxies(java.util.List.of(dataProxy));
                                } catch (final Exception failure) {
                                    _log.warn("Could not cancel GRIB snapshot stream", failure);
                                }
                            }
                            dataProxy.close();
                        }
                    }
                    success = true;
                } catch (final EccmdException | ecmwf.ecpds.master.MasterException failure) {
                    throw new IOException("GRIB snapshot authorization failed", failure);
                } finally {
                    try {
                        final var proxy = new ProxySocket("grib-snapshot", 0);
                        final var event = new ProxyEvent(proxy);
                        event.setProtocol(request.getScheme());
                        event.setLocalHost(mover.getRoot());
                        event.setRemoteHost(request.getRemoteAddr());
                        event.setUserType(ProxyEvent.UserType.DATA_USER);
                        event.setUserName(streamSession.getUser());
                        event.setStartTime(started);
                        event.setDuration(System.currentTimeMillis() - started);
                        event.setSent(sent[0]);
                        proxy.addObject(GribSnapshotStore.Generation.class.getName(), snapshot);
                        try {
                            service.recordGribSnapshotDownload(generation, proxy, success);
                        } catch (final Exception failure) {
                            _log.warn("Could not record GRIB snapshot download", failure);
                        }
                    } finally {
                        try {
                            if (startedStream) {
                                streamSession.endStreamOut();
                            }
                        } finally {
                            try {
                                streamSession.close(true);
                            } finally {
                                if (reservation != null) {
                                    try {
                                        mover.getMasterInterface().releaseGribSnapshotConnection(streamUser,
                                                reservation);
                                    } catch (final Exception failure) {
                                        _log.warn("Could not release GRIB snapshot connection reservation", failure);
                                    }
                                }
                            }
                        }
                    }
                }
            };
            return builder.entity(output).build();
        } catch (final WebApplicationException e) {
            throw _toBrowserError(request, e);
        } catch (final EccmdException e) {
            throw _toBrowserError(request, _mapEccmdException(e));
        } catch (final ecmwf.ecpds.master.MasterException e) {
            throw _toBrowserError(request, _mapEccmdException(new EccmdException(e.getMessage())));
        } catch (final Exception e) {
            _log.warn("GRIB snapshot retrieval failed", e);
            throw _toBrowserError(request, newException(e, 500, "GRIB snapshot retrieval failed"));
        } finally {
            if (session != null) {
                session.close(true);
            }
        }
    }

    static void checkGribDownloadQuota(final UserSession session) throws EccmdException, IOException {
        final var setup = session.getECtransSetup();
        if (setup == null) {
            throw new EccmdException("Permission denied for GRIB snapshot");
        }
        final var limit = setup.getByteSize(ECtransOptions.USER_PORTAL_MAX_DOWNLOAD_BYTES).size();
        final var period = setup.getOptionalDuration(ECtransOptions.USER_PORTAL_DOWNLOAD_PERIOD).map(Duration::toMillis)
                .orElse(0L);
        if (limit > 0 && period > 0) {
            try {
                if (mover.getMasterInterface().getPortalBytesUsed(session.getUser(), false, period) >= limit) {
                    throw new EccmdException("Download quota exceeded");
                }
            } catch (final ecmwf.common.ecaccess.ConnectionException failure) {
                throw new IOException("Cannot check GRIB snapshot download quota", failure);
            }
        }
    }

    private static String gribOriginalPath(final String encoded) {
        try {
            if (encoded == null || encoded.length() > 8192 || !encoded.matches("[A-Za-z0-9_-]+")) {
                throw new IllegalArgumentException();
            }
            final var decoder = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                    .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT);
            final var path = decoder.decode(java.nio.ByteBuffer.wrap(java.util.Base64.getUrlDecoder().decode(encoded)))
                    .toString();
            if (path.isEmpty() || path.contains("DataTransferId=")) {
                throw new IllegalArgumentException();
            }
            return path;
        } catch (final IllegalArgumentException | java.nio.charset.CharacterCodingException failure) {
            throw newException(400, "Invalid GRIB source path");
        }
    }

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Path("mover/getVersion")
    public Response version(@Context final UriInfo ui) {
        _log.debug("REST received request: getVersion");
        checkIsControlChannel(ui);
        try {
            final var message = RESTMessage.getSuccessMessage();
            message.put("version", Version.getFullVersion());
            return message.getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("getVersion - {}", describe(w));
            throw w;
        } catch (final Throwable t) {
            _log.warn("getVersion", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    @GET
    @Path("aviso/api/v1/schema")
    @Produces(MediaType.APPLICATION_JSON)
    public Response avisoSchema(@Context final UriInfo ui) {
        checkIsControlChannel(ui);
        final var schema = avisoFileAvailableSchema();
        return Response.ok(Map.of("status", "success", "schema", Map.of("file_available", schema), "event_types",
                List.of("file_available"), "total_schemas", 1)).build();
    }

    @GET
    @Path("aviso/api/v1/schema/{eventType}")
    @Produces(MediaType.APPLICATION_JSON)
    public Response avisoEventSchema(@Context final UriInfo ui, @PathParam("eventType") final String eventType) {
        checkIsControlChannel(ui);
        if (!"file_available".equals(eventType)) {
            return Response.status(404).entity(Map.of("status", "error", "message",
                    "Event type '" + eventType + "' not found", "available_types", List.of("file_available"))).build();
        }
        return Response.ok(Map.of("status", "success", "event_type", eventType, "schema", avisoFileAvailableSchema()))
                .build();
    }

    private static Map<String, Object> avisoFileAvailableSchema() {
        final var destination = new LinkedHashMap<String, Object>();
        destination.put("type", "StringHandler");
        destination.put("max_length", 32);
        destination.put("required", true);
        destination.put("description", "OpenECPDS destination name.");
        final var target = new LinkedHashMap<String, Object>();
        target.put("type", "StringHandler");
        target.put("max_length", 256);
        target.put("required", false);
        target.put("description", "Exact file target path.");
        final var identifier = new LinkedHashMap<String, Object>();
        identifier.put("destination", destination);
        identifier.put("target", target);
        final var schema = new LinkedHashMap<String, Object>();
        schema.put("payload", null);
        schema.put("identifier", identifier);
        return schema;
    }

    private record AvisoRequest(String destination, String target, Long fromSequence, Long fromTime, Long toSequence,
            Long toTime) {
    }

    @GET
    @Path("aviso/api/v1/cursor/{destination}")
    @Produces(MediaType.APPLICATION_JSON)
    public Response avisoCursor(@Context final UriInfo ui, @HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @Context final HttpServletResponse response,
            @PathParam("destination") final String destination) {
        checkIsControlChannel(ui);
        final var session = getUserSession(authString, request, response);
        try {
            return Response
                    .ok(Map.of("sequence",
                            mover.getMasterProxy().currentAvisoNotificationSequence(session.getUser(), destination)))
                    .build();
        } catch (final Exception e) {
            throw newException(e, 503, "Aviso cursor unavailable");
        } finally {
            session.close(true);
        }
    }

    private static NotificationHistory.Replay liveStart(final long sequence) {
        return new NotificationHistory.Replay(sequence, 0, 0, sequence, false, false, List.of());
    }

    private static AvisoRequest parseAvisoRequest(final JsonNode body, final boolean watch) {
        if (body == null || !body.isObject() || !"file_available".equals(body.path("event_type").asText())) {
            throw newException(400, "Invalid Aviso event type or request body");
        }
        final var identifier = body.path("identifier");
        final var destination = identifier.path("destination");
        final var target = identifier.path("target");
        if (!identifier.isObject() || !destination.isTextual() || destination.asText().isBlank()
                || destination.asText().length() > 32
                || !target.isMissingNode() && !target.isNull()
                        && (!target.isTextual() || target.asText().isBlank() || target.asText().length() > 256)
                || identifier.fieldNames().hasNext() && containsUnknownIdentifier(identifier)) {
            throw newException(400, "Invalid Aviso file_available identifier");
        }
        final var fromSequence = parseAvisoId(body, "from_id");
        final var toSequence = parseAvisoId(body, "to_id");
        final var fromTime = parseAvisoDate(body, "from_date");
        final var toTime = parseAvisoDate(body, "to_date");
        if (fromSequence != null && fromTime != null || toSequence != null && toTime != null
                || watch && (toSequence != null || toTime != null) || !watch && fromSequence == null && fromTime == null
                || fromSequence != null && toSequence != null && toSequence < fromSequence
                || fromTime != null && toTime != null && toTime < fromTime) {
            throw newException(400, "Invalid Aviso replay cursor");
        }
        return new AvisoRequest(destination.asText(), target.isTextual() ? target.asText() : null, fromSequence,
                fromTime, toSequence, toTime);
    }

    private static boolean containsUnknownIdentifier(final JsonNode identifier) {
        final var fields = identifier.fieldNames();
        while (fields.hasNext()) {
            final var field = fields.next();
            if (!"destination".equals(field) && !"target".equals(field)) {
                return true;
            }
        }
        return false;
    }

    private static Long parseAvisoId(final JsonNode body, final String field) {
        final var node = body.get(field);
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isIntegralNumber() && node.canConvertToLong() && node.longValue() > 0) {
            return node.longValue();
        }
        if (!node.isTextual()) {
            throw newException(400, "Invalid Aviso " + field);
        }
        final var supplied = node.asText();
        final var prefix = "file_available@";
        final var value = supplied.startsWith(prefix) ? supplied.substring(prefix.length()) : supplied;
        if (value.length() > 19 || !value.matches("[0-9]+")) {
            throw newException(400, "Invalid Aviso " + field);
        }
        try {
            final var sequence = Long.parseLong(value);
            if (sequence < 1) {
                throw newException(400, "Invalid Aviso " + field);
            }
            return sequence;
        } catch (final NumberFormatException e) {
            throw newException(400, "Invalid Aviso " + field);
        }
    }

    private static Long parseAvisoDate(final JsonNode body, final String field) {
        final var node = body.get(field);
        if (node == null || node.isNull()) {
            return null;
        }
        if (!node.isTextual()) {
            throw newException(400, "Invalid Aviso " + field);
        }
        try {
            return OffsetDateTime.parse(node.asText()).toInstant().toEpochMilli();
        } catch (final Exception e) {
            throw newException(400, "Invalid Aviso " + field);
        }
    }

    @POST
    @Path("aviso/api/v1/watch")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces("text/event-stream")
    public Response avisoWatch(@Context final UriInfo ui, @HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @Context final HttpServletResponse response,
            final JsonNode body) {
        checkIsControlChannel(ui);
        return avisoStream(ui, authString, request, response, parseAvisoRequest(body, true), true);
    }

    @POST
    @Path("aviso/api/v1/replay")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces("text/event-stream")
    public Response avisoReplay(@Context final UriInfo ui, @HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @Context final HttpServletResponse response,
            final JsonNode body) {
        checkIsControlChannel(ui);
        return avisoStream(ui, authString, request, response, parseAvisoRequest(body, false), false);
    }

    private Response avisoStream(final UriInfo ui, final String authString, final HttpServletRequest request,
            final HttpServletResponse response, final AvisoRequest aviso, final boolean watch) {
        final var session = getUserSession(authString, request, response);
        if (!notificationStreams.tryAcquire()) {
            session.close(true);
            throw newException(503, "Notification stream capacity reached");
        }
        var transferred = false;
        try {
            final var user = session.getUser();
            final var master = mover.getMasterProxy();
            final NotificationStream.Reader reader = (cursor, upper, fromTime, toTime) -> master
                    .replayAvisoNotificationHistory(user, aviso.destination(), aviso.target(), cursor, upper, fromTime,
                            toTime, 100);
            final var hasReplay = aviso.fromSequence() != null || aviso.fromTime() != null;
            final var after = aviso.fromSequence() == null ? 0 : aviso.fromSequence() - 1;
            final var initial = hasReplay ? reader.read(after, aviso.toSequence(), aviso.fromTime(), aviso.toTime())
                    : liveStart(master.currentAvisoNotificationSequence(user, aviso.destination()));
            if (hasReplay && initial.historyGap()) {
                return Response.status(410).type(MediaType.APPLICATION_JSON_TYPE).header(CACHE_CONTROL, "no-store")
                        .entity(Map.of("error", "history_gap", "removedThrough", initial.removedThrough(), "removedAt",
                                initial.removedAt()))
                        .build();
            }
            final var interval = Math.max(250, Cnf.durationAt("NotificationHistorySSE", "pollInterval", 2000));
            final var duration = Math.max(1000,
                    Math.min(3600000, Cnf.durationAt("NotificationHistorySSE", "maxDuration", 300000)));
            final var baseUrl = ui.getBaseUri().resolve("aviso/api/v1").toString();
            final StreamingOutput output = out -> {
                try {
                    NotificationStream.write(out, reader, initial, aviso.destination(), after, aviso.fromSequence(),
                            aviso.fromTime(), aviso.toSequence(), aviso.toTime(), watch, baseUrl, interval, duration);
                } finally {
                    notificationStreams.release();
                    session.close(true);
                }
            };
            final var result = Response.ok(output, "text/event-stream").header(CACHE_CONTROL, "no-store")
                    .header("X-Accel-Buffering", "no").build();
            transferred = true;
            return result;
        } catch (final Exception failure) {
            for (var cause = (Throwable) failure; cause != null; cause = cause.getCause()) {
                if (cause instanceof EccmdException) {
                    throw newException(403, "Forbidden");
                }
                if (cause instanceof IllegalArgumentException) {
                    throw newException(400, "Invalid Aviso request");
                }
            }
            _log.warn("Aviso notification stream setup failed", failure);
            throw newException(503, "Aviso notification stream unavailable");
        } finally {
            if (!transferred) {
                notificationStreams.release();
                session.close(true);
            }
        }
    }

    /**
     * Del.
     *
     * @param ui
     *            the ui
     * @param dataFile
     *            the data file
     *
     * @return the response
     */
    @DELETE
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @Path("mover/del")
    public Response del(@Context final UriInfo ui, final DataFile dataFile) {
        _log.debug("REST received request: del({})", dataFile);
        checkIsControlChannel(ui);
        try {
            checkParameter("dataFile", dataFile);
            return mover.del(dataFile) ? RESTMessage.getSuccessMessage().getResponse()
                    : RESTMessage.getErrorMessage("DataFile not deleted").getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("del - {}", describe(w));
            throw w;
        } catch (final Throwable t) {
            _log.warn("del", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * Close.
     *
     * @param ui
     *            the ui
     * @param dataTransfer
     *            the data transfer
     *
     * @return the response
     */
    @DELETE
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @Path("mover/close")
    public Response close(@Context final UriInfo ui, final DataTransfer dataTransfer) {
        _log.debug("REST received request: close({})", dataTransfer);
        checkIsControlChannel(ui);
        try {
            checkParameter("dataTransfer", dataTransfer);
            return mover.closeDataTransfer(dataTransfer) ? RESTMessage.getSuccessMessage().getResponse()
                    : RESTMessage.getErrorMessage("DataTransfer not closed").getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("close - {}", describe(w));
            throw w;
        } catch (final Throwable t) {
            _log.warn("close", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * Purge.
     *
     * @param ui
     *            the ui
     * @param directories
     *            the directories
     *
     * @return the response
     */
    @DELETE
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @Path("mover/purge")
    public Response purge(@Context final UriInfo ui, final List<ExistingStorageDirectory> directories) {
        _log.debug("REST received request: purge({})",
                directories != null ? directories.size() + " directorie(s)" : "no-directory");
        checkIsControlChannel(ui);
        checkParameter("directories", directories);
        try {
            mover.purge(new ArrayList<>(directories));
            return RESTMessage.getSuccessMessage().getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("purge - {}", describe(w));
            throw w;
        } catch (final Throwable t) {
            _log.warn("purge", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * Puts the.
     *
     * @param ui
     *            the ui
     * @param request
     *            the request
     *
     * @return the response
     */
    @PUT
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @Path("mover/put")
    public Response put(@Context final UriInfo ui, final PutRequest request) {
        _log.debug("REST received request: put({})", request);
        checkIsControlChannel(ui);
        checkParameter("transfer", request.transfer);
        checkParameter("fileName", request.fileName);
        checkParameter("localPosn", request.localPosn);
        checkParameter("remotePosn", request.remotePosn);
        try {
            mover.put(new Host[0], request.transfer, request.fileName, request.localPosn, request.remotePosn);
            final var message = RESTMessage.getSuccessMessage();
            message.put("root", mover.getRoot());
            return message.getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("put - {}", describe(w));
            throw w;
        } catch (final Throwable t) {
            _log.warn("put", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * Gets the host report.
     *
     * @param ui
     *            the ui
     * @param host
     *            the host
     *
     * @return the host report
     */
    @PUT
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @Path("mover/getHostReport")
    public Response getHostReport(@Context final UriInfo ui, final Host host) {
        _log.debug("REST received request: getHostReport({})", host);
        checkIsControlChannel(ui);
        checkParameter("host", host);
        try {
            final var message = RESTMessage.getSuccessMessage();
            message.put("report", mover.getReport(host));
            return message.getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("getHostReport - {}", describe(w));
            throw w;
        } catch (final Throwable t) {
            _log.warn("getHostReport", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * Gets the mover report.
     *
     * @param ui
     *            the ui
     *
     * @return the mover report
     */
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Path("mover/getMoverReport")
    public Response getMoverReport(@Context final UriInfo ui) {
        _log.debug("REST received request: getMoverReport()");
        checkIsControlChannel(ui);
        try {
            final var message = RESTMessage.getSuccessMessage();
            message.put("report", mover.getReport());
            return message.getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("getMoverReport - {}", describe(w));
            throw w;
        } catch (final Throwable t) {
            _log.warn("getMoverReport", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * Gets the ecauth token.
     *
     * @param ui
     *            the ui
     * @param user
     *            the user
     *
     * @return the ecauth token
     */
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Path("master/getECauthToken")
    public Response getECauthToken(@Context final UriInfo ui, @QueryParam("user") final String user) {
        _log.debug("REST received request: getECauthToken({})", user);
        checkIsControlChannel(ui);
        checkParameter("user", user);
        try {
            final var message = RESTMessage.getSuccessMessage();
            message.put("ecauthToken", mover.getECauthToken(user));
            return message.getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("getECauthToken - {}", describe(w));
            throw w;
        } catch (final Throwable t) {
            _log.warn("getECauthToken", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @Path("master/replayAvisoNotificationHistory")
    public Response replayAvisoNotificationHistory(@Context final UriInfo ui, final AvisoReplayProxyRequest request) {
        checkIsControlChannel(ui);
        requireAvisoRelaySigning();
        checkParameter("request", request);
        checkParameter("user", request.user());
        checkParameter("destination", request.destination());
        if (request.limit() < 1 || request.limit() > 100) {
            throw new WebApplicationException("Invalid Aviso relay page size", Response.Status.BAD_REQUEST);
        }
        try {
            final var replay = mover.getMasterProxy().replayAvisoNotificationHistory(request.user(),
                    request.destination(), request.target(), request.after(), request.upper(), request.fromTime(),
                    request.toTime(), request.limit());
            final var message = RESTMessage.getSuccessMessage();
            message.put("replay", replay);
            return message.getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("replayAvisoNotificationHistory - {}", describe(w));
            throw w;
        } catch (final Throwable t) {
            _log.warn("replayAvisoNotificationHistory", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Path("master/currentAvisoNotificationSequence")
    public Response currentAvisoNotificationSequence(@Context final UriInfo ui, @QueryParam("user") final String user,
            @QueryParam("destination") final String destination) {
        checkIsControlChannel(ui);
        requireAvisoRelaySigning();
        checkParameter("user", user);
        checkParameter("destination", destination);
        try {
            final var message = RESTMessage.getSuccessMessage();
            message.put("sequence", mover.getMasterProxy().currentAvisoNotificationSequence(user, destination));
            return message.getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("currentAvisoNotificationSequence - {}", describe(w));
            throw w;
        } catch (final Throwable t) {
            _log.warn("currentAvisoNotificationSequence", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    private static void requireAvisoRelaySigning() {
        if (!RESTSignature.ENABLED) {
            throw new WebApplicationException("Aviso relay requires authenticated control-channel signing",
                    Response.Status.FORBIDDEN);
        }
    }

    /**
     * Checks if is valid data file.
     *
     * @param ui
     *            the ui
     * @param dataFileId
     *            the data file id
     *
     * @return the response
     */
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Path("master/isValidDataFile")
    public Response isValidDataFile(@Context final UriInfo ui, @QueryParam("dataFileId") final Long dataFileId) {
        _log.debug("REST received request: isValidDataFile({})", dataFileId);
        checkIsControlChannel(ui);
        checkParameter("dataFileId", dataFileId);
        try {
            final var message = RESTMessage.getSuccessMessage();
            message.put("isValid", mover.getMasterInterface().isValidDataFile(true, dataFileId));
            return message.getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("isValidDataFile - {}", describe(w));
            throw w;
        } catch (final Throwable t) {
            _log.warn("isValidDataFile", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * Update live transfer statistics. Relays samples reported by a ProxyHost (which has no direct RMI connection to
     * the MasterServer) via this data mover's own {@link ecmwf.ecpds.mover.MasterProxy}, feeding the "Live Earth" globe
     * visualisation.
     *
     * @param ui
     *            the ui
     * @param samples
     *            the samples
     *
     * @return the response
     */
    @SuppressWarnings("null")
    @PUT
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @Path("master/updateLiveTransferStatistics")
    public Response updateLiveTransferStatistics(@Context final UriInfo ui, final List<LiveTransferSample> samples) {
        _log.debug("REST received request: updateLiveTransferStatistics({})",
                samples != null ? samples.size() + " sample(s)" : "no-sample");
        checkIsControlChannel(ui);
        checkParameter("samples", samples);
        try {
            mover.getMasterProxy().updateLiveTransferStatistics(samples.toArray(new LiveTransferSample[0]));
            return RESTMessage.getSuccessMessage().getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("updateLiveTransferStatistics - {}", describe(w));
            throw w;
        } catch (final Throwable t) {
            _log.warn("updateLiveTransferStatistics", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * Whether the MasterServer currently wants live transfer statistics, so a ProxyHost knows whether it is worth
     * sampling/pushing at all.
     *
     * @param ui
     *            the ui
     *
     * @return the response
     */
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Path("master/isLiveTransferMonitoringEnabled")
    public Response isLiveTransferMonitoringEnabled(@Context final UriInfo ui) {
        _log.debug("REST received request: isLiveTransferMonitoringEnabled()");
        checkIsControlChannel(ui);
        try {
            final var message = RESTMessage.getSuccessMessage();
            message.put("enabled", mover.getMasterProxy().isLiveTransferMonitoringEnabled());
            return message.getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("isLiveTransferMonitoringEnabled - {}", describe(w));
            throw w;
        } catch (final Throwable t) {
            _log.warn("isLiveTransferMonitoringEnabled", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    @PUT
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @Path("master/updateTrafficAccounting")
    public Response updateTrafficAccounting(@Context UriInfo ui, @QueryParam("mover") String source,
            Map<String, String> snapshot) {
        checkIsControlChannel(ui);
        checkParameter("mover", source);
        checkParameter("snapshot", snapshot);
        try {
            mover.getMasterProxy().updateTrafficAccounting(source, snapshot);
            return RESTMessage.getSuccessMessage().getResponse();
        } catch (final WebApplicationException e) {
            _log.warn("updateTrafficAccounting", e);
            throw e;
        } catch (final Exception e) {
            _log.warn("updateTrafficAccounting", e);
            return RESTMessage.getErrorMessage(e).getResponse();
        }
    }

    @PUT
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @Path("master/exportTransferSpans")
    public Response exportTransferSpans(@Context UriInfo ui, java.io.InputStream body) {
        checkIsControlChannel(ui);
        try {
            final var bytes = body.readNBytes(ecmwf.common.telemetry.TransferSpan.MAX_BATCH_BYTES + 1);
            if (bytes.length > ecmwf.common.telemetry.TransferSpan.MAX_BATCH_BYTES) {
                _log.warn("Rejecting oversized transfer trace batch");
                return Response.status(413).build();
            }
            final var mapper = RESTProvider.getJacksonProvider().locateMapper(ecmwf.common.telemetry.TransferSpan.class,
                    MediaType.APPLICATION_JSON_TYPE);
            final java.util.List<ecmwf.common.telemetry.TransferSpan> spans = mapper.readValue(bytes,
                    mapper.getTypeFactory().constructCollectionType(java.util.List.class,
                            ecmwf.common.telemetry.TransferSpan.class));
            ecmwf.common.telemetry.MoverTracing.accept(spans);
            return RESTMessage.getSuccessMessage().getResponse();
        } catch (final Exception e) {
            _log.warn("Transfer trace relay admission failed", e);
            return RESTMessage.getErrorMessage(e).getResponse();
        }
    }

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Path("master/weatherCapabilities")
    public Response weatherCapabilities(@Context UriInfo ui, @QueryParam("source") String sourceId) {
        checkIsControlChannel(ui);
        if (!RESTSignature.ENABLED) {
            _log.warn("Rejecting Network Weather negotiation: REST control-channel signing is not configured");
            throw new WebApplicationException("Network Weather requires authenticated control-channel signing",
                    Response.Status.FORBIDDEN);
        }

        checkParameter("source", sourceId);
        try {
            ecmwf.ecpds.master.weather.WeatherCapabilities.validateSource(sourceId);
            final var message = RESTMessage.getSuccessMessage();
            message.put("capabilities", mover.getMasterProxy().getWeatherCapabilities(sourceId));
            return message.getResponse();
        } catch (final ecmwf.ecpds.master.weather.WeatherUnsupportedException e) {
            _log.warn("Network Weather negotiation unsupported by upstream Master");
            return Response.fromResponse(RESTMessage.getErrorMessage(e).getResponse()).status(501).build();
        } catch (final WebApplicationException e) {
            _log.warn("weatherCapabilities", e);
            throw e;
        } catch (final Exception e) {
            _log.warn("weatherCapabilities", e);
            return RESTMessage.getErrorMessage(e).getResponse();
        }
    }

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Path("mover/passwordProbe/{host}/challenge")
    public Response passwordProbeChallenge(@Context final jakarta.ws.rs.core.SecurityContext security,
            @PathParam("host") final long host) {
        requirePasswordProbeChannel(security);
        try {
            final var message = RESTMessage.getSuccessMessage();
            message.put("challenge",
                    mover.beginPasswordProbe(ecmwf.ecpds.mover.MoverPasswordEnvelope.Route.CONTINENTAL_HTTPS, host)
                            .toString());
            return Response.fromResponse(message.getResponse()).header("Cache-Control", "no-store").build();
        } catch (final IOException _) {
            throw new WebApplicationException("Password probe not permitted", Response.Status.FORBIDDEN);
        }
    }

    @POST
    @Consumes(MediaType.TEXT_PLAIN)
    @Produces(MediaType.APPLICATION_JSON)
    @Path("mover/passwordProbe/{host}/{challenge}")
    public Response passwordProbe(@Context final jakarta.ws.rs.core.SecurityContext security,
            @PathParam("host") final long host, @PathParam("challenge") final String challenge,
            final InputStream body) {
        requirePasswordProbeChannel(security);
        try {
            final var nonce = java.util.UUID.fromString(challenge);
            final var limit = ecmwf.ecpds.mover.MoverPasswordEnvelope.MAX_ENVELOPE;
            final var bytes = body.readNBytes(limit + 1);
            if (!nonce.toString().equals(challenge) || bytes.length > limit) {
                throw new IllegalArgumentException();
            }
            final var result = mover.runPasswordProbe(ecmwf.ecpds.mover.MoverPasswordEnvelope.Route.CONTINENTAL_HTTPS,
                    host, nonce, new String(bytes, StandardCharsets.US_ASCII));
            final var message = RESTMessage.getSuccessMessage();
            message.put("receipt", result);
            return Response.fromResponse(message.getResponse()).header("Cache-Control", "no-store").build();
        } catch (final IOException | IllegalArgumentException _) {
            throw new WebApplicationException("Password probe not permitted", Response.Status.FORBIDDEN);
        }
    }

    private static void requirePasswordProbeChannel(final jakarta.ws.rs.core.SecurityContext security) {
        if (security == null || !security.isSecure() || !RESTSignature.ENABLED) {
            throw new WebApplicationException("Password probe requires signed HTTPS", Response.Status.FORBIDDEN);
        }
    }

    private static final ObjectMapper PINNED_PASSWORD_MAPPER = RESTProvider.controlMapper();

    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @Path("mover/pinnedPassword/{host}/{operation:challenge|size|put}")
    public Response pinnedPassword(@Context final jakarta.ws.rs.core.SecurityContext security,
            @PathParam("host") final long host, @PathParam("operation") final String operation,
            final InputStream body) {
        requirePasswordProbeChannel(security);
        final var route = ecmwf.ecpds.mover.MoverPasswordEnvelope.Route.CONTINENTAL_HTTPS;
        try {
            final var bytes = body.readNBytes(RESTClient.PINNED_PASSWORD_BODY_LIMIT + 1);
            if (bytes.length > RESTClient.PINNED_PASSWORD_BODY_LIMIT) {
                throw new IOException("Vault-backed password request too large");
            }
            final Object result;
            if ("challenge".equals(operation)) {
                final var context = PINNED_PASSWORD_MAPPER.readValue(bytes,
                        ecmwf.ecpds.mover.MoverPasswordEnvelope.Delivery.class);
                result = mover.beginPinnedPassword(route, host, context).toString();
            } else {
                final var request = PINNED_PASSWORD_MAPPER.readValue(bytes, RESTClient.PinnedPasswordRequest.class);
                result = switch (operation) {
                case "size" -> mover.sizePinnedPassword(route, host, request.nonce(), request.delivery(),
                        request.ciphertext(), request.transfer());
                case "put" -> mover.putPinnedPassword(route, host, request.nonce(), request.delivery(),
                        request.ciphertext(), new Host[0], request.transfer()).getMoverName();
                default -> throw new IOException("Invalid vault-backed password request");
                };
            }
            final var message = RESTMessage.getSuccessMessage();
            message.put("result", result);
            return Response.fromResponse(message.getResponse()).header("Cache-Control", "no-store").build();
        } catch (final IOException | RuntimeException _) {
            throw new WebApplicationException("Vault-backed password request rejected", Response.Status.FORBIDDEN);
        }
    }

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Path("mover/weatherSourceIdentity")
    public Response weatherSourceIdentity(@Context UriInfo ui, @QueryParam("challenge") String challenge) {
        checkIsControlChannel(ui);
        if (!RESTSignature.ENABLED) {
            throw new WebApplicationException("Network Weather requires authenticated control-channel signing",
                    Response.Status.FORBIDDEN);
        }
        try {
            if (challenge == null || challenge.length() != 36) {
                throw new IllegalArgumentException("Invalid Network Weather source challenge");
            }
            final var nonce = java.util.UUID.fromString(challenge);
            final var message = RESTMessage.getSuccessMessage();
            message.put("identity", mover.getWeatherSourceIdentity(nonce));
            return message.getResponse();
        } catch (final Exception e) {
            _log.warn("weatherSourceIdentity", e);
            return RESTMessage.getErrorMessage(e).getResponse();
        }
    }

    @PUT
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @Path("master/weatherObservations")
    public Response weatherObservations(@Context UriInfo ui, final java.io.InputStream body) {
        checkIsControlChannel(ui);
        if (!RESTSignature.ENABLED) {
            _log.warn("Rejecting Network Weather observations: REST control-channel signing is not configured");
            throw new WebApplicationException("Network Weather requires authenticated control-channel signing",
                    Response.Status.FORBIDDEN);
        }
        try {
            final var batch = ecmwf.ecpds.master.weather.WeatherBatch
                    .decode(body.readNBytes(ecmwf.ecpds.master.weather.WeatherBatch.MAX_BYTES + 1));
            final var message = RESTMessage.getSuccessMessage();
            message.put("acknowledgement", mover.getMasterProxy().deliverWeatherObservations(batch));
            return message.getResponse();
        } catch (final ecmwf.ecpds.master.weather.WeatherUnsupportedException e) {
            _log.warn("Network Weather observation transport unsupported by upstream Master");
            return Response.fromResponse(RESTMessage.getErrorMessage(e).getResponse()).status(501).build();
        } catch (final WebApplicationException e) {
            _log.warn("weatherObservations", e);
            throw e;
        } catch (final Exception e) {
            _log.warn("weatherObservations", e);
            return RESTMessage.getErrorMessage(e).getResponse();
        }
    }

    /**
     * Proxy host is alive.
     *
     * @param ui
     *            the ui
     * @param name
     *            the name
     *
     * @return the response
     */
    @PUT
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @Path("master/proxyHostIsAlive")
    public Response proxyHostIsAlive(@Context final UriInfo ui, final String name) {
        _log.debug("REST received request: proxyHostIsAlive({})", name);
        checkIsControlChannel(ui);
        checkParameter("name", name);
        try {
            // The request body is JSON-encoded client-side (RESTClient#proxyHostIsAlive sends it through the
            // shared send() helper, which JSON-serializes every body - including a bare String - producing a JSON
            // string literal such as "ecpds-ny-dm3-green", quotes included). JAX-RS binds this unannotated String
            // parameter to the raw request body text rather than running it through the JSON provider, so without
            // decoding it here those quotes end up baked into the value used everywhere downstream
            // (theProxyHostRepository, MasterServer#getActiveProxyHostNames()) - silently breaking every equality
            // check against this name, e.g. the "Live ECPDS Earth" globe's arc-origin-shift for transfers
            // disseminated from this Continental Mover, which never matches because it compares against the
            // unquoted name reported elsewhere.
            final var decodedName = new ObjectMapper().readValue(name, String.class);
            final var message = RESTMessage.getSuccessMessage();
            message.put("restartTime", mover.getMasterProxy().proxyHostIsAlive(decodedName));
            return message.getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("proxyHostIsAlive - {}", describe(w));
            throw w;
        } catch (final Throwable t) {
            _log.warn("proxyHostIsAlive", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * Update data.
     *
     * @param ui
     *            the ui
     * @param request
     *            the request
     *
     * @return the response
     */
    @PUT
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @Path("master/updateDataRequest")
    public Response updateDataRequest(@Context final UriInfo ui, final UpdateDataRequest request) {
        _log.debug("REST received request: updateDataRequest({})", request);
        checkIsControlChannel(ui);
        checkParameter("hostId", request.hostId);
        checkParameter("data", request.data);
        try {
            mover.getMasterProxy().updateData(request.hostId, request.data);
            return RESTMessage.getSuccessMessage().getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("updateDataRequest - {}", describe(w));
            throw w;
        } catch (final Throwable t) {
            _log.warn("updateDataRequest", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * Update data.
     *
     * @param ui
     *            the ui
     * @param host
     *            the host
     *
     * @return the response
     */
    @PUT
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @Path("master/updateData")
    public Response updateData(@Context final UriInfo ui, final Host host) {
        _log.debug("REST received request: updateData({})", host);
        checkIsControlChannel(ui);
        checkParameter("host", host);
        try {
            mover.getMasterProxy().updateData(host);
            return RESTMessage.getSuccessMessage().getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("updateData - {}", describe(w));
            throw w;
        } catch (final Throwable t) {
            _log.warn("updateData", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * Update location.
     *
     * @param ui
     *            the ui
     * @param host
     *            the host
     *
     * @return the response
     */
    @PUT
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @Path("master/updateLocation")
    public Response updateLocation(@Context final UriInfo ui, final Host host) {
        _log.debug("REST received request: updateLocation({})", host);
        checkIsControlChannel(ui);
        checkParameter("host", host);
        try {
            mover.getMasterProxy().updateLocation(host);
            return RESTMessage.getSuccessMessage().getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("updateLocation - {}", describe(w));
            throw w;
        } catch (final Throwable t) {
            _log.warn("updateLocation", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * Update data transfers.
     *
     * @param ui
     *            the ui
     * @param transfers
     *            the transfers
     *
     * @return the response
     */
    @SuppressWarnings("null")
    @PUT
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @Path("master/updateDataTransfers")
    public Response updateDataTransfers(@Context final UriInfo ui, final List<DataTransfer> transfers) {
        _log.debug("REST received request: updateDataTransfers({})",
                transfers != null ? transfers.size() + " transfer(s)" : "no-transfer");
        checkIsControlChannel(ui);
        checkParameter("transfers", transfers);
        try {
            mover.getMasterProxy().updateDataTransfers(transfers.toArray(new DataTransfer[0]));
            return RESTMessage.getSuccessMessage().getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("updateDataTransfers - {}", describe(w));
            throw w;
        } catch (final Throwable t) {
            _log.warn("updateDataTransfers", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    /**
     * Sends the message.
     *
     * @param ui
     *            the ui
     * @param request
     *            the request
     *
     * @return the response
     */
    @PUT
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @Path("master/sendMessage")
    public Response sendMessage(@Context final UriInfo ui, final MonitorRequest request) {
        _log.debug("REST received request: sendMessage({})", request);
        checkIsControlChannel(ui);
        checkParameter("name", request.name);
        checkParameter("service", request.service);
        checkParameter("status", request.status);
        checkParameter("message", request.message);
        try {
            mover.getMasterProxy().sendMessage(request.name, request.service, request.status, request.message);
            return RESTMessage.getSuccessMessage().getResponse();
        } catch (final WebApplicationException w) {
            _log.warn("sendMessage - {}", describe(w));
            throw w;
        } catch (final Throwable t) {
            _log.warn("sendMessage", t);
            return RESTMessage.getErrorMessage(t).getResponse();
        }
    }

    // End-users methods

    /**
     * File get (if directory then list otherwise download).
     *
     * @param ui
     *            the ui
     * @param user
     *            the user
     * @param range
     *            the range
     * @param request
     *            the request
     * @param response
     *            the response
     *
     * @return the input stream
     */
    @HEAD
    @Path("home/{user}")
    public Response homeHead(@Context final UriInfo ui, @PathParam("user") final String user,
            @HeaderParam("range") final String range, @Context final HttpServletRequest request,
            @Context final HttpServletResponse response) {
        return fileHead(ui, getHomeAuthorization(user, request), range, request, response, "");
    }

    /**
     * File get (if directory then list otherwise download).
     *
     * @param ui
     *            the ui
     * @param user
     *            the user
     * @param range
     *            the range
     * @param request
     *            the request
     * @param response
     *            the response
     * @param filename
     *            the filename
     *
     * @return the input stream
     */
    @HEAD
    @Path("home/{user}/{filename: .*}")
    public Response homeHead(@Context final UriInfo ui, @PathParam("user") final String user,
            @HeaderParam("range") final String range, @Context final HttpServletRequest request,
            @Context final HttpServletResponse response, @PathParam("filename") final String filename) {
        return fileHead(ui, getHomeAuthorization(user, request), range, request, response, filename);
    }

    /**
     * CORS preflight for home directory listing.
     *
     * @param user
     *            the user
     * @param request
     *            the request
     * @param response
     *            the response
     *
     * @return the response
     */
    @OPTIONS
    @Path("home/{user}")
    public Response homeOptions(@PathParam("user") final String user, @Context final HttpServletRequest request,
            @Context final HttpServletResponse response) {
        _log.debug("REST received request: homeOptions({})", user);
        final var session = getUserSession(getHomeAuthorization(user, request), request, response);
        try {
            final var builder = Response.noContent();
            addCorsHeaders(session, request, builder);
            builder.header("Access-Control-Max-Age", "86400");
            return builder.build();
        } finally {
            if (session != null) {
                session.close(true);
            }
        }
    }

    /**
     * CORS preflight for home file download.
     *
     * @param user
     *            the user
     * @param request
     *            the request
     * @param response
     *            the response
     * @param filename
     *            the filename
     *
     * @return the response
     */
    @OPTIONS
    @Path("home/{user}/{filename: .*}")
    public Response homeOptions(@PathParam("user") final String user, @Context final HttpServletRequest request,
            @Context final HttpServletResponse response, @PathParam("filename") final String filename) {
        _log.debug("REST received request: homeOptions({}/{})", user, filename);
        final var session = getUserSession(getHomeAuthorization(user, request), request, response);
        try {
            final var builder = Response.noContent();
            addCorsHeaders(session, request, builder);
            builder.header("Access-Control-Max-Age", "86400");
            return builder.build();
        } finally {
            if (session != null) {
                session.close(true);
            }
        }
    }

    /**
     * File get (if directory then list otherwise download).
     *
     * @param ui
     *            the ui
     * @param authString
     *            the auth string
     * @param range
     *            the range
     * @param request
     *            the request
     * @param response
     *            the response
     *
     * @return the input stream
     */
    @HEAD
    @Path("file")
    public Response fileHead(@Context final UriInfo ui, @HeaderParam("authorization") final String authString,
            @HeaderParam("range") final String range, @Context final HttpServletRequest request,
            @Context final HttpServletResponse response) {
        return fileHead(ui, authString, range, request, response, "");
    }

    /**
     * File get (if directory then list otherwise download).
     *
     * @param ui
     *            the ui
     * @param authString
     *            the auth string
     * @param range
     *            the range
     * @param request
     *            the request
     * @param response
     *            the response
     * @param filename
     *            the filename
     *
     * @return the input stream
     */
    @HEAD
    @Path("file/{filename: .*}")
    public Response fileHead(@Context final UriInfo ui, @HeaderParam("authorization") final String authString,
            @HeaderParam("range") final String range, @Context final HttpServletRequest request,
            @Context final HttpServletResponse response, @PathParam("filename") final String filename) {
        _log.debug("REST received request: fileHead({})", filename);
        checkIsControlChannel(ui);
        final var session = getUserSession(authString, request, response);
        try {
            final var index = portalIndexRedirect(session, ui, request, filename);
            if (index != null) {
                return index;
            }
            final var path = getFilename(session, filename);
            // Check if this is a list or get request?
            final var list = session.getFileListElement(path);
            if (!list.isDirectory()) {
                return fileMetadataHead(session, request, filename, list);
            }
            // Let's treat it as a list request!
            final var elements = session.getFileList(path);
            final var biggerIndexes = getBiggerIndexes(elements);
            final var builder = Response.ok();
            builder.header(CONTENT_TYPE, MediaType.TEXT_HTML);
            builder.lastModified(new Date(biggerIndexes[3]));
            builder.header(CACHE_CONTROL, NO_CACHE);
            return builder.build();
        } catch (final WebApplicationException w) {
            _log.warn("fileHead - {}", describe(w));
            throw w;
        } catch (final FileNotFoundException e) {
            _log.warn("fileHead", e);
            throw newException(e, 404, "Not Found: " + e.getMessage());
        } catch (final EccmdException e) {
            _log.warn("fileHead", e);
            final var message = e.getMessage();
            if (message.contains("File not found") || message.contains("Destination not found")) {
                throw newException(e, 404, "Not Found: " + message);
            }
            throw newException(e, 500, message);
        } catch (final Throwable t) {
            _log.warn("fileHead", t);
            throw newException(t, 500, "Internal server error");
        } finally {
            if (session != null) {
                session.close(true);
            }
        }
    }

    /**
     * File get (if directory then list otherwise download).
     *
     * @param ui
     *            the ui
     * @param user
     *            the user
     * @param range
     *            the range
     * @param request
     *            the request
     * @param response
     *            the response
     *
     * @return the input stream
     */
    @GET
    @Produces({ MediaType.APPLICATION_OCTET_STREAM, MediaType.TEXT_HTML, MediaType.TEXT_PLAIN,
            MediaType.APPLICATION_JSON, "text/csv" })
    @Path("home/{user}")
    public Response homeGet(@Context final UriInfo ui, @PathParam("user") final String user,
            @HeaderParam("range") final String range, @Context final HttpServletRequest request,
            @Context final HttpServletResponse response, @Context final HttpHeaders headers) {
        final var redirect = selfServiceLoginRedirect(user, request, response);
        if (redirect != null) {
            return redirect;
        }
        return fileGet(ui, getHomeAuthorization(user, request), range, request, response, headers, "");
    }

    /**
     * File get (if directory then list otherwise download).
     *
     * @param ui
     *            the ui
     * @param user
     *            the user
     * @param range
     *            the range
     * @param request
     *            the request
     * @param response
     *            the response
     * @param filename
     *            the filename
     *
     * @return the input stream
     */
    @GET
    @Produces({ MediaType.APPLICATION_OCTET_STREAM, MediaType.TEXT_HTML, MediaType.TEXT_PLAIN,
            MediaType.APPLICATION_JSON, "text/csv" })
    @Path("home/{user}/{filename: .*}")
    public Response homeGet(@Context final UriInfo ui, @PathParam("user") final String user,
            @HeaderParam("range") final String range, @Context final HttpServletRequest request,
            @Context final HttpServletResponse response, @Context final HttpHeaders headers,
            @PathParam("filename") final String filename) {
        final var redirect = selfServiceLoginRedirect(user, request, response);
        if (redirect != null) {
            return redirect;
        }
        return fileGet(ui, getHomeAuthorization(user, request), range, request, response, headers, filename);
    }

    private String getHomeAuthorization(final String user, final HttpServletRequest request) {
        final var authorization = request.getHeader("Authorization");
        if (authorization != null) {
            return authorization;
        }
        try {
            final var profile = mover.getMasterInterface().getIncomingProfileNoAuth(user);
            if (profile != null && "open-access".equals(profile.getIncomingUser().getPortalService())) {
                // Only explicitly public portals may authenticate without caller-supplied credentials.
                return getBasicAuth(user + ":" + user);
            }
        } catch (final Exception e) {
            _log.debug("Unable to determine whether '{}' is an open-access user", user, e);
        }
        return null;
    }

    /**
     * If there is no active portal session and the requested user has the self-service portal mode enabled, returns a
     * redirect response to the login page with the username pre-filled. Returns null in all other cases so the caller
     * can continue with normal processing.
     */
    private Response selfServiceLoginRedirect(final String user, final HttpServletRequest request,
            final HttpServletResponse response) {
        final var existingSession = getPortalSession(request, response);
        if (existingSession != null) {
            // A portal session exists — no redirect needed. Close it immediately so this
            // existence-check does not consume a connection slot; the caller will create
            // its own session for the actual request handling.
            existingSession.close(true);
            return null;
        }
        try {
            final var profile = mover.getMasterInterface().getIncomingProfileNoAuth(user);
            if (profile != null && "self-service".equals(profile.getIncomingUser().getPortalService())) {
                final var loginUrl = request.getRequestURL().toString().replaceFirst("/ecpds/.*", "/ecpds/login")
                        + "?user=" + user;
                return Response.seeOther(URI.create(loginUrl)).build();
            }
        } catch (final Exception e) {
            // "Login failed" means the user doesn't exist or is inactive in the
            // IncomingUser table — expected for open-access users (e.g. "opendata")
            // who are never self-service users. Only log unexpected errors.
            final var msg = e.getMessage();
            if (msg == null || !msg.contains("Login failed")) {
                _log.debug("Unable to check portal service for '{}' in selfServiceLoginRedirect", user, e);
            }
        }
        return null;
    }

    /**
     * File get (if directory then list otherwise download).
     *
     * @param ui
     *            the ui
     * @param authString
     *            the auth string
     * @param range
     *            the range
     * @param request
     *            the request
     * @param response
     *            the response
     *
     * @return the input stream
     */
    @GET
    @Produces({ MediaType.APPLICATION_OCTET_STREAM, MediaType.TEXT_HTML, MediaType.TEXT_PLAIN })
    @Path("file")
    public Response fileGet(@Context final UriInfo ui, @HeaderParam("authorization") final String authString,
            @HeaderParam("range") final String range, @Context final HttpServletRequest request,
            @Context final HttpServletResponse response, @Context final HttpHeaders headers) {
        return fileGet(ui, authString, range, request, response, headers, "");
    }

    /**
     * File get (if directory then list otherwise download).
     *
     * @param ui
     *            the ui
     * @param authString
     *            the auth string
     * @param range
     *            the range
     * @param request
     *            the request
     * @param response
     *            the response
     * @param filename
     *            the filename
     *
     * @return the input stream
     */
    @GET
    @Produces({ MediaType.APPLICATION_OCTET_STREAM, MediaType.TEXT_HTML, MediaType.TEXT_PLAIN })
    @Path("file/{filename: .*}")
    public Response fileGet(@Context final UriInfo ui, @HeaderParam("authorization") final String authString,
            @HeaderParam("range") final String range, @Context final HttpServletRequest request,
            @Context final HttpServletResponse response, @Context final HttpHeaders headers,
            @PathParam("filename") final String filename) {
        _log.debug("REST received request: fileGet({})", filename);
        checkIsControlChannel(ui);
        final var session = getUserSession(authString, request, response);
        // When file-serving is delegated, serveDataFile takes full ownership of the
        // session
        // (closes on failure, transfers to streamer on success) — do not close here.
        var sessionTransferred = false;
        try {
            final var index = portalIndexRedirect(session, ui, request, filename);
            if (index != null) {
                return index;
            }
            final var path = getFilename(session, filename);
            // Check if this is a list or get request?
            final var download = session.prepareDownload(path);
            if (!download.element().isDirectory()) {
                sessionTransferred = true;
                return serveDataFile(session, request, filename, download);
            }
            // Let's treat it as a list request!
            final var setup = session.getECtransSetup();
            if (setup != null && !setup.getBoolean(ECtransOptions.USER_PORTAL_SIMPLE_LIST)) {
                // Reuse the existing session instead of creating a second one.
                // _dataListGet takes ownership of session (closes it in its finally block).
                sessionTransferred = true;
                return _dataListGet(session, request, response, headers, filename);
            }
            // Only send a simple text list
            final var builder = Response.ok();
            builder.header(CONTENT_TYPE, MediaType.TEXT_PLAIN);
            builder.header(CACHE_CONTROL, NO_CACHE);
            final var elements = portalIndexEntries(session, filename, session.getFileList(path));
            final StreamingOutput output = os -> {
                for (final var element : elements) {
                    os.write((element.getName() + (element.isDirectory() ? "/" : "") + "\n")
                            .getBytes(StandardCharsets.UTF_8));
                }
            };
            return builder.entity(output).lastModified(new Date(getBiggerIndexes(elements)[3])).build();
        } catch (final WebApplicationException w) {
            _log.warn("fileGet - {}", describe(w));
            throw _toBrowserError(request, w);
        } catch (final FileNotFoundException e) {
            _log.warn("fileGet", e);
            throw _toBrowserError(request, newException(e, 404, "Not Found: " + e.getMessage()));
        } catch (final EccmdException e) {
            _log.warn("fileGet", e);
            throw _toBrowserError(request, _mapEccmdException(e));
        } catch (final Throwable t) {
            _log.warn("fileGet", t);
            throw _toBrowserError(request, newException(t, 500, "Internal server error"));
        } finally {
            if (!sessionTransferred && session != null) {
                session.close(true);
            }
        }
    }

    /**
     * Data file options (CORS preflight).
     *
     * @param authString
     *            the auth string
     * @param request
     *            the request
     * @param response
     *            the response
     * @param filename
     *            the filename
     *
     * @return the response
     */
    @OPTIONS
    @Path("data/file/{filename: .*}")
    public Response dataFileOptions(@HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @Context final HttpServletResponse response,
            @PathParam("filename") final String filename) {
        _log.debug("REST received request: dataFileOptions({})", filename);
        final var session = getUserSession(authString, request, response);
        try {
            final var builder = Response.noContent();
            addCorsHeaders(session, request, builder);
            builder.header("Access-Control-Max-Age", "86400");
            return builder.build();
        } finally {
            if (session != null) {
                session.close(true);
            }
        }
    }

    /**
     * Data file head.
     *
     * @param ui
     *            the ui
     * @param authString
     *            the auth string
     * @param range
     *            the range
     * @param request
     *            the request
     * @param response
     *            the response
     * @param filename
     *            the filename
     *
     * @return the input stream
     */
    @HEAD
    @Path("data/file/{filename: .*}")
    public Response dataFileHead(@Context final UriInfo ui, @HeaderParam("authorization") final String authString,
            @HeaderParam("range") final String range, @Context final HttpServletRequest request,
            @Context final HttpServletResponse response, @PathParam("filename") final String filename) {
        _log.debug("REST received request: dataFileHead({})", filename);
        checkIsControlChannel(ui);
        final var session = getUserSession(authString, request, response);
        try {
            checkParameter("filename", filename);
            final var index = portalIndexRedirect(session, ui, request, filename);
            if (index != null) {
                return index;
            }
            final var element = session.getFileListElement(getFilename(session, filename));
            return fileMetadataHead(session, request, filename, element);
        } catch (final WebApplicationException w) {
            _log.warn("dataFileHead - {}", describe(w));
            throw w;
        } catch (final FileNotFoundException e) {
            _log.warn("dataFileHead", e);
            throw newException(e, 404, "Not Found: " + e.getMessage());
        } catch (final EccmdException e) {
            _log.warn("dataFileHead", e);
            final var message = e.getMessage();
            if (message.contains("File not found") || message.contains("Destination not found")) {
                throw newException(e, 404, "Not Found: " + message);
            }
            throw newException(e, 500, message);
        } catch (final Throwable t) {
            _log.warn("dataFileHead", t);
            throw newException(t, 500, "Internal server error");
        } finally {
            if (session != null) {
                session.close(true);
            }
        }
    }

    private static Response fileMetadataHead(final UserSession session, final HttpServletRequest request,
            final String filename, final FileListElement element) throws EccmdException, IOException {
        try {
            session.checkFileMetadataPermission(getFilename(session, filename), element);
        } catch (final EccmdException denied) {
            throw newException(403, "Forbidden: file metadata permission required");
        }
        final var builder = Response.ok();
        final var mediaRequest = processGet(session, request, builder, filename, null, element);
        addCorsHeaders(session, request, builder);
        return builder.header(CONTENT_LENGTH, mediaRequest.size).build();
    }

    /**
     * Data file delete.
     *
     * @param ui
     *            the ui
     * @param authString
     *            the auth string
     * @param request
     *            the request
     * @param response
     *            the response
     * @param filename
     *            the filename
     *
     * @return the response
     */
    @DELETE
    @Path("data/file/{filename: .*}")
    public Response dataFileDelete(@Context final UriInfo ui, @HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @Context final HttpServletResponse response,
            @PathParam("filename") final String filename) {
        _log.debug("REST received request: dataFileDelete({})", filename);
        checkIsControlChannel(ui);
        final var session = getUserSession(authString, request, response);
        try {
            checkParameter("filename", filename);
            session.deleteFile(processGet(session, request, null, filename).name, true);
            return Response.ok().build();
        } catch (final WebApplicationException w) {
            _log.warn("dataFileDelete - {}", describe(w));
            throw w;
        } catch (final FileNotFoundException e) {
            _log.warn("dataFileDelete", e);
            throw newException(e, 404, "Not Found: " + e.getMessage());
        } catch (final EccmdException e) {
            _log.warn("dataFileDelete", e);
            final var message = e.getMessage();
            if (message.contains("File not found") || message.contains("Destination not found")) {
                throw newException(e, 404, "Not Found: " + message);
            }
            throw newException(e, 500, message);
        } catch (final Throwable t) {
            _log.warn("dataFileDelete", t);
            throw newException(t, 500, "Internal server error");
        } finally {
            if (session != null) {
                session.close(true);
            }
        }
    }

    /**
     * Data file get.
     *
     * @param ui
     *            the ui
     * @param authString
     *            the auth string
     * @param range
     *            the range
     * @param request
     *            the request
     * @param response
     *            the response
     * @param filename
     *            the filename
     *
     * @return the input stream
     */
    @GET
    @Produces(MediaType.APPLICATION_OCTET_STREAM)
    @Path("data/file/{filename: .*}")
    public Response dataFileGet(@Context final UriInfo ui, @HeaderParam("authorization") final String authString,
            @HeaderParam("range") final String range, @Context final HttpServletRequest request,
            @Context final HttpServletResponse response, @PathParam("filename") final String filename) {
        _log.debug("REST received request: dataFileGet({})", filename);
        checkIsControlChannel(ui);
        final var session = getUserSession(authString, request, response);
        // serveDataFile owns the session lifecycle: closes on failure, transfers to
        // streamer on success.
        try {
            final var index = portalIndexRedirect(session, ui, request, filename);
            if (index != null) {
                session.close(true);
                return index;
            }
        } catch (final Exception e) {
            session.close(true);
            if (e instanceof final WebApplicationException web) {
                throw _toBrowserError(request, web);
            }
            if (e instanceof final EccmdException denied) {
                throw _toBrowserError(request, _mapEccmdException(denied));
            }
            if (e instanceof final FileNotFoundException missing) {
                throw _toBrowserError(request, newException(missing, 404, "Not Found"));
            }
            throw _toBrowserError(request, newException(e, 500, "Index discovery failed"));
        }
        return serveDataFile(session, request, filename, null);
    }

    /**
     * Data file post.
     *
     * @param ui
     *            the ui
     * @param authString
     *            the auth string
     * @param request
     *            the request
     * @param response
     *            the response
     * @param filename
     *            the filename
     * @param in
     *            the input stream
     *
     * @return the status message
     */
    @POST
    @Produces(MediaType.TEXT_PLAIN)
    @Consumes(MediaType.APPLICATION_OCTET_STREAM)
    @Path("data/file/{filename: .*}")
    public Response dataFilePost(@Context final UriInfo ui, @HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @Context final HttpServletResponse response,
            @PathParam("filename") final String filename, final InputStream in) {
        _log.debug("REST received request: dataFilePost({})", filename);
        checkIsControlChannel(ui);
        final var session = getUserSession(authString, request, response);
        StreamPlugThread plug = null;
        OutputStream out = null;
        ProxySocket proxy = null;
        try {
            checkParameter("filename", filename);
            final var name = getFilename(session, filename);
            final long contentLength = request.getContentLengthLong();
            final var transferEncoding = request.getHeader("Transfer-Encoding");
            DirectHttpUploadSession.Handle handle = null;
            final boolean supportedFraming = contentLength >= 0 && transferEncoding == null || contentLength < 0
                    && transferEncoding != null && "chunked".equalsIgnoreCase(transferEncoding.trim());
            if (supportedFraming && session instanceof final DirectHttpUploadSession direct) {
                handle = direct.prepareHttpUpload(name, "rest", request.getRemoteAddr(), 0, 640, contentLength);
            }
            if (handle != null) {
                final var length = contentLength;
                DirectHttpUpload.useHandle(handle, upload -> {
                    final var start = System.currentTimeMillis();
                    session.startStreamIn();
                    final long sent;
                    try {
                        sent = DirectHttpUpload.receive(in, length, upload.transport(), session::addBytesIn);
                    } finally {
                        session.endStreamIn();
                    }
                    upload.completed(sent, start, Math.max(1L, System.currentTimeMillis() - start));
                });
            } else {
                proxy = session.getProxySocketOutput(name, 0, 640);
                final var rawOut = proxy.getDataOutputStream();
                final var mon = new MonitoredOutputStream(rawOut) {
                    @Override
                    public void write(final byte[] b, final int off, final int len) throws IOException {
                        super.write(b, off, len);
                        // Update bytes-in incrementally so the session monitor reflects
                        // progress even if the transfer stalls before completion.
                        session.addBytesIn(len);
                    }
                };
                session.startStreamIn();
                plug = new StreamPlugThread(in, mon);
                try {
                    plug.configurableRun();
                } finally {
                    session.endStreamIn();
                }
                out = rawOut;
                final var message = plug.getMessage();
                plug.close();
                out.close();
                proxy.close();
                session.check(proxy);
                if (message != null) {
                    throw newException(new Exception(message), 500, message);
                }
            }
            final var element = session.getFileListElement(name);
            final var etag = getETag(element.getComment());
            return Response.ok("Upload complete (id: " + element.getComment() + ", ETag: " + etag + ")")
                    .type(MediaType.TEXT_PLAIN).header("ETag", etag).build();
        } catch (final WebApplicationException w) {
            _log.warn("dataFilePost - {}", describe(w));
            throw w;
        } catch (final FileNotFoundException e) {
            _log.warn("dataFilePost", e);
            throw newException(e, 404, "Not Found:" + e.getMessage());
        } catch (final EccmdException e) {
            _log.warn("dataFilePost", e);
            final var message = e.getMessage();
            if (message.contains("File not found") || message.contains("Destination not found")) {
                throw newException(e, 404, "Not Found: " + message);
            }
            throw newException(e, 500, message);
        } catch (final Throwable t) {
            _log.warn("dataFilePost", t);
            throw newException(t, 500, Format.getMessage(t));
        } finally {
            StreamPlugThread.closeQuietly(plug);
            StreamPlugThread.closeQuietly(out);
            StreamPlugThread.closeQuietly(proxy);
            if (session != null) {
                session.close(true);
            }
        }
    }

    /**
     * Data list get.
     *
     * @param ui
     *            the ui
     * @param authString
     *            the auth string
     * @param request
     *            the request
     * @param response
     *            the response
     * @param filename
     *            the filename
     *
     * @return the listing
     */
    /**
     * Searches the files of a destination by the metadata of their data files, e.g.
     * {@code data/search/mydest?q=meta.stream=oper meta.step>=24&from=2026-12-01&to=2026-12-08}. All the rules must
     * match. The result is limited by the permissions of the user on the destination.
     *
     * @param ui
     *            the ui
     * @param authString
     *            the auth string
     * @param request
     *            the request
     * @param response
     *            the response
     * @param destination
     *            the root directory of the destination, as shown in the listings
     * @param rules
     *            the rules on the metadata
     * @param from
     *            the start of the period: a date (yyyy-MM-dd), an instant or milliseconds (default: seven days ago)
     * @param to
     *            the end of the period: a date (included), an instant or milliseconds (default: tomorrow)
     * @param limit
     *            the maximum number of files (default 200)
     *
     * @return the files found
     */
    @GET
    @Produces(MediaType.APPLICATION_JSON)
    @Path("data/search/{destination}")
    public Response dataSearchGet(@Context final UriInfo ui, @HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @Context final HttpServletResponse response,
            @PathParam("destination") final String destination, @QueryParam("q") final String rules,
            @QueryParam("from") final String from, @QueryParam("to") final String to,
            @QueryParam("limit") final String limit) {
        _log.debug("REST received request: dataSearchGet({})", destination);
        checkIsControlChannel(ui);
        checkParameter("destination", destination);
        checkParameter("q", rules);
        if (rules.length() > 2048) {
            throw newException(400, "Bad Request: the search is too long");
        }
        final long end;
        final long start;
        final int max;
        try {
            final var now = System.currentTimeMillis();
            end = to == null || to.isBlank() ? now + ONE_DAY_MS : parseSearchTime(to.trim(), true);
            start = from == null || from.isBlank() ? now - 7 * ONE_DAY_MS : parseSearchTime(from.trim(), false);
            max = limit == null || limit.isBlank() ? 200 : Integer.parseInt(limit.trim());
            if (max < 1) {
                throw new NumberFormatException();
            }
        } catch (final java.time.DateTimeException | NumberFormatException e) {
            throw newException(400, "Bad Request: invalid period or limit");
        }
        UserSession session = null;
        try {
            session = getUserSession(authString, request, response);
            final var elements = session.search(getFilename(session, destination), rules, start, end, max);
            final var items = new ArrayList<Map<String, Object>>(elements.length);
            for (final FileListElement e : elements) {
                final var item = new LinkedHashMap<String, Object>();
                item.put("name", e.getName());
                item.put("path", e.getPath());
                item.put("size", Long.parseLong(e.getSize().trim()));
                item.put("time", Instant.ofEpochMilli(e.getTime()).toString());
                if (e.getTransferTimeBase() != null) {
                    item.put("timeBase", Instant.ofEpochMilli(e.getTransferTimeBase()).toString());
                }
                if (e.getETag() != null) {
                    item.put("dataTransferId", Long.parseLong(e.getComment()));
                    item.put("dataFileId", e.getDataFileId());
                    item.put("etag", e.getETag());
                }
                items.add(item);
            }
            final var result = new LinkedHashMap<String, Object>();
            result.put("destination", destination);
            result.put("from", Instant.ofEpochMilli(start).toString());
            result.put("to", Instant.ofEpochMilli(end).toString());
            result.put("count", items.size());
            result.put("truncated", items.size() >= max);
            result.put("files", items);
            return Response.ok(new ObjectMapper().writeValueAsString(result), MediaType.APPLICATION_JSON)
                    .header(CACHE_CONTROL, NO_CACHE).build();
        } catch (final WebApplicationException w) {
            _log.warn("dataSearchGet - {}", describe(w));
            throw w;
        } catch (final EccmdException e) {
            _log.warn("dataSearchGet", e);
            final var message = e.getMessage() == null ? "Search failed" : e.getMessage();
            if (message.contains("Destination not found") || message.contains("does not exists")) {
                throw newException(e, 404, "Not Found: " + message);
            }
            if (message.contains("Permission denied")) {
                throw newException(e, 403, "Forbidden: " + message);
            }
            throw newException(e, message.contains("DataBase error") ? 500 : 400, message);
        } catch (final Throwable t) {
            _log.warn("dataSearchGet", t);
            throw newException(t, 500, Format.getMessage(t));
        } finally {
            if (session != null) {
                session.close(true);
            }
        }
    }

    private static final long ONE_DAY_MS = 86_400_000L;

    /** A date (yyyy-MM-dd, the whole day when it is the end), an instant or milliseconds. */
    private static long parseSearchTime(final String value, final boolean end) {
        if (value.matches("\\d{4}-\\d{2}-\\d{2}")) {
            final var day = java.time.LocalDate.parse(value).atStartOfDay(java.time.ZoneOffset.UTC).toInstant()
                    .toEpochMilli();
            return end ? day + ONE_DAY_MS : day;
        }
        if (value.matches("\\d{1,15}")) {
            return Long.parseLong(value);
        }
        return Instant.parse(value).toEpochMilli();
    }

    @GET
    @Produces({ MediaType.TEXT_HTML, MediaType.APPLICATION_JSON, MediaType.TEXT_PLAIN, "text/csv" })
    @Path("data/list/{filename: .*}")
    public Response dataListGet(@Context final UriInfo ui, @HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @Context final HttpServletResponse response,
            @Context final HttpHeaders headers, @PathParam("filename") final String filename) {
        _log.debug("REST received request: dataListGet({})", filename);
        checkIsControlChannel(ui);
        final var session = getUserSession(authString, request, response);
        // Delegate to shared implementation; session lifecycle is owned by _dataListGet.
        return _dataListGet(session, request, response, headers, filename);
    }

    /**
     * Shared implementation for directory listing responses. Accepts a pre-authenticated session so that callers
     * (fileGet, dataListGet) can reuse an existing session instead of creating a second one per request.
     * <p>
     * Session lifecycle: this method always closes {@code session} in its {@code finally} block.
     *
     * @param session
     *            the authenticated user session (may be null if authentication failed upstream)
     * @param request
     *            the HTTP servlet request
     * @param headers
     *            the HTTP request headers (used for content-negotiation)
     * @param filename
     *            the directory path to list
     *
     * @return the directory listing response
     */
    private Response _dataListGet(final UserSession session, final HttpServletRequest request,
            final HttpServletResponse response, final HttpHeaders headers, final String filename) {
        try (AutoCloseable closeSession = () -> {
            if (session != null) {
                session.close(true);
            }
        }) {
            final var path = getFilename(session, filename);
            // Check if the file or directory exists?
            final var list = session.getFileListElement(path);
            if (!list.isDirectory() && list.getSize() == null) {
                throw new FileNotFoundException("No such file or directory");
            }

            final var elements = portalIndexEntries(session, filename, session.getFileList(path));
            final var biggerIndexes = getBiggerIndexes(elements);
            final var lastModified = new Date(biggerIndexes[3]);
            // Determine the response format from the Accept header (HTML is the default).
            final var fmt = resolveListFormat(headers.getAcceptableMediaTypes());
            if ("json".equals(fmt)) {
                return buildJsonListing(elements, lastModified);
            }
            if ("text".equals(fmt)) {
                return buildTextListing(elements, lastModified);
            }
            if ("csv".equals(fmt)) {
                return buildCsvListing(elements, lastModified);
            }
            // HTML (default)
            // Load the appropriate template!
            final var setup = session.getECtransSetup();
            final var anonymous = "open-access".equals(session.getPortalService());
            final Map<String, Object> portal = new HashMap<>();
            // Fill the parameters in the template
            final var title = System.getProperty("mover.title", "Data Store for Acquisition & Dissemination");
            final var tab = System.getProperty("mover.tab", title);
            final var footer = System.getProperty("mover.footer",
                    "Powered by <a href=\"https://github.com/ecmwf/open-ecpds\" target=\"_blank\">OpenECPDS</a>");
            final var color = System.getProperty("mover.color", "#000000");
            final var warning = System.getProperty("mover.warning", "");
            final var msgTop = System.getProperty("mover.msgTop", "");
            final var msgDown = System.getProperty("mover.msgDown", "");
            portal.put("tab", setup != null ? setup.get(ECtransOptions.USER_PORTAL_TAB, tab) : tab);
            portal.put("title", setup != null ? setup.get(ECtransOptions.USER_PORTAL_TITLE, title) : title);
            portal.put("footer", setup != null ? setup.get(ECtransOptions.USER_PORTAL_FOOTER, footer) : footer);
            final var portalColor = setup != null ? setup.get(ECtransOptions.USER_PORTAL_COLOR, color) : color;
            portal.put("color", portalColor != null ? portalColor : "");
            portal.put("warning", setup != null ? setup.get(ECtransOptions.USER_PORTAL_WARNING, warning) : warning);
            portal.put("msgTop", setup != null ? setup.get(ECtransOptions.USER_PORTAL_MSG_TOP, msgTop) : msgTop);
            portal.put("msgDown", setup != null ? setup.get(ECtransOptions.USER_PORTAL_MSG_DOWN, msgDown) : msgDown);
            try {
                final List<ecmwf.common.database.SystemMessage> activeMessages = mover.getMasterInterface()
                        .getActiveSystemMessages();
                final var msb = new StringBuilder();
                for (final var m : activeMessages) {
                    final var level = m.getLevel();
                    final var cssClass = "info".equals(level) ? "portal-notice" : "portal-warning";
                    final var icon = "danger".equals(level) ? "bi-exclamation-octagon-fill"
                            : "warning".equals(level) ? "bi-exclamation-triangle-fill" : "bi-info-circle-fill";
                    msb.append("<div class=\"").append(cssClass).append(" mb-2\"><i class=\"bi ").append(icon)
                            .append("\"></i><div style=\"min-width:0;overflow-wrap:anywhere;\"><div>")
                            .append(m.getRenderedMessage())
                            .append("</div><div style=\"font-size:0.85em;opacity:0.85;\">")
                            .append("<i class=\"bi bi-clock-history\"></i> ")
                            .append(escapeHtml(m.getFormattedTimeframe())).append("</div></div></div>");
                }
                portal.put("systemMessages", msb.toString());
            } catch (final Throwable t) {
                _log.warn("getActiveSystemMessages", t);
                portal.put("systemMessages", "");
            }
            final var accessGuide = setup == null || setup.getBoolean(ECtransOptions.USER_PORTAL_ACCESS_GUIDE);
            portal.put("accessGuide", String.valueOf(accessGuide));
            final var inspectorGuide = setup == null || setup.getBoolean(ECtransOptions.USER_PORTAL_INSPECTOR_GUIDE);
            portal.put("inspectorGuideHidden", inspectorGuide ? "" : "d-none");
            final var inspectorButton = setup == null || setup.getBoolean(ECtransOptions.USER_PORTAL_INSPECTOR_BUTTON);
            portal.put("inspectorButton", String.valueOf(inspectorButton));
            final var disabledProtocols = setup != null ? setup.getString(ECtransOptions.USER_PORTAL_DISABLED_PROTOCOLS)
                    : "";
            portal.put("disabledProtocols", disabledProtocols != null ? disabledProtocols : "");
            final var loginButton = setup == null || setup.getBoolean(ECtransOptions.USER_PORTAL_LOGIN_BUTTON);
            portal.put("loginButtonHidden", loginButton ? "" : "d-none");
            final var registrationEnabled = "self-service".equals(session.getPortalService());
            portal.put("registerLinkHidden", registrationEnabled ? "" : "d-none");
            final var trafficStats = setup == null || setup.getBoolean(ECtransOptions.USER_PORTAL_TRAFFIC_STATS);
            portal.put("trafficStats", String.valueOf(trafficStats));
            final var userId = session.getUser();
            portal.put("userid", userId);
            portal.put("registerUrl", "/ecpds/register?user="
                    + java.net.URLEncoder.encode(userId, StandardCharsets.UTF_8).replace("+", "%20"));
            if (trafficStats) {
                try {
                    final List<PortalTraffic> traffic = mover.getMasterInterface().getPortalTraffic(userId, 24);
                    final var tsb = new StringBuilder("[");
                    var tFirst = true;
                    for (final var pt : traffic) {
                        if (!tFirst)
                            tsb.append(",");
                        tFirst = false;
                        tsb.append("{\"time\":\"").append(pt.getTime()).append("\"").append(",\"connections\":")
                                .append(pt.getConnections()).append(",\"bytesIn\":").append(pt.getBytesIn())
                                .append(",\"bytesOut\":").append(pt.getBytesOut()).append(",\"durationIn\":")
                                .append(pt.getDurationIn()).append(",\"durationOut\":").append(pt.getDurationOut())
                                .append("}");
                    }
                    tsb.append("]");
                    portal.put("trafficData", tsb.toString());
                } catch (final Throwable t) {
                    _log.warn("getPortalTraffic inline", t);
                    portal.put("trafficData", "[]");
                }
            } else {
                portal.put("trafficData", "[]");
            }
            portal.put("s3CanWrite", String.valueOf(session.hasPermission("put")));
            portal.put("s3CanDelete", String.valueOf(session.hasPermission("delete")));
            final var destination = setup != null
                    ? setup.getOptionalString(ECtransOptions.USER_PORTAL_DESTINATION).orElse("") : "";
            portal.put("destination", destination);
            final var maxConnections = setup != null ? setup.getInteger(ECtransOptions.USER_PORTAL_MAX_CONNECTIONS)
                    : -1;
            portal.put("maxconnections", maxConnections > 0 ? String.valueOf(maxConnections) : "");
            final var maxConnectionsSchedule = setup != null
                    ? setup.getString(ECtransOptions.USER_PORTAL_MAX_CONNECTIONS_SCHEDULE) : "";
            portal.put("maxConnectionsSchedule", maxConnectionsSchedule != null ? maxConnectionsSchedule : "");
            if (maxConnections > 0) {
                try {
                    final var currentConnections = mover.getMasterInterface().getIncomingConnectionCount(userId);
                    portal.put("currentconnections", currentConnections >= 0 ? String.valueOf(currentConnections) : "");
                } catch (final Throwable t) {
                    _log.warn("getIncomingConnectionCount", t);
                    portal.put("currentconnections", "");
                }
            } else {
                portal.put("currentconnections", "");
            }
            // Upload byte quota
            final var maxUploadBytes = setup != null
                    ? setup.getByteSize(ECtransOptions.USER_PORTAL_MAX_UPLOAD_BYTES).size() : 0L;
            final var uploadPeriodMs = setup != null ? setup
                    .getOptionalDuration(ECtransOptions.USER_PORTAL_UPLOAD_PERIOD).map(Duration::toMillis).orElse(0L)
                    : 0L;
            if (maxUploadBytes > 0 && uploadPeriodMs > 0) {
                portal.put("maxUploadBytes", String.valueOf(maxUploadBytes));
                portal.put("uploadPeriodMinutes", String.valueOf(uploadPeriodMs / 60_000L));
                try {
                    final var used = mover.getMasterInterface().getPortalBytesUsed(userId, true, uploadPeriodMs);
                    portal.put("currentUploadBytes", String.valueOf(used));
                } catch (final Throwable t) {
                    _log.warn("getPortalBytesUsed(upload)", t);
                    portal.put("currentUploadBytes", "");
                }
            } else {
                portal.put("maxUploadBytes", "");
                portal.put("uploadPeriodMinutes", "");
                portal.put("currentUploadBytes", "");
            }
            // Download byte quota
            final var maxDownloadBytes = setup != null
                    ? setup.getByteSize(ECtransOptions.USER_PORTAL_MAX_DOWNLOAD_BYTES).size() : 0L;
            final var downloadPeriodMs = setup != null ? setup
                    .getOptionalDuration(ECtransOptions.USER_PORTAL_DOWNLOAD_PERIOD).map(Duration::toMillis).orElse(0L)
                    : 0L;
            if (maxDownloadBytes > 0 && downloadPeriodMs > 0) {
                portal.put("maxDownloadBytes", String.valueOf(maxDownloadBytes));
                portal.put("downloadPeriodMinutes", String.valueOf(downloadPeriodMs / 60_000L));
                try {
                    final var used = mover.getMasterInterface().getPortalBytesUsed(userId, false, downloadPeriodMs);
                    portal.put("currentDownloadBytes", String.valueOf(used));
                } catch (final Throwable t) {
                    _log.warn("getPortalBytesUsed(download)", t);
                    portal.put("currentDownloadBytes", "");
                }
            } else {
                portal.put("maxDownloadBytes", "");
                portal.put("downloadPeriodMinutes", "");
                portal.put("currentDownloadBytes", "");
            }
            final String uriList;
            final String uriGet;
            final boolean encodedPrefix;
            if (request.getAttribute("original-target") instanceof final String originalTarget) {
                uriList = originalTarget;
                uriGet = originalTarget;
                encodedPrefix = true;
            } else {
                uriList = "/ecpds/" + (anonymous ? "home/" + userId : "data/list");
                uriGet = "/ecpds/" + (anonymous ? "home/" + userId : "data/file");
                encodedPrefix = false;
            }
            setTemplateParameters(portal, uriList, filename, biggerIndexes, encodedPrefix);
            final List<Map<String, Object>> rows = new ArrayList<>(elements.length);
            for (final FileListElement element : elements) {
                rows.add(listRow(uriList, uriGet, filename, element, encodedPrefix));
            }
            portal.put("rows", rows);
            final var builder = Response.ok(renderPortal(request, response, portal, anonymous),
                    MediaType.TEXT_HTML + "; charset=UTF-8");
            builder.lastModified(lastModified);
            builder.header(CACHE_CONTROL, NO_CACHE);
            return builder.build();
        } catch (final WebApplicationException w) {
            _log.warn("dataListGet - {}", describe(w));
            throw w;
        } catch (final FileNotFoundException e) {
            _log.debug("dataListGet", e);
            throw newException(e, 404, "Not Found: " + e.getMessage());
        } catch (final EccmdException e) {
            _log.debug("dataListGet", e);
            final var message = e.getMessage();
            if (message.contains("File not found") || message.contains("Destination not found")) {
                throw newException(e, 404, "Not Found: " + message);
            }
            throw newException(new Exception(message), 500, message);
        } catch (final Throwable t) {
            _log.debug("dataListGet", t);
            throw newException(t, 500, Format.getMessage(t));
        }
    }

    private static String renderPortal(final HttpServletRequest request, final HttpServletResponse response,
            final Map<String, Object> portal, final boolean anonymous) throws Exception {
        final var view = (String) request.getServletContext()
                .getAttribute(anonymous ? "portal.homeView" : "portal.portalView");
        final var dispatcher = request.getServletContext().getRequestDispatcher(view);
        if (dispatcher == null) {
            throw new IOException("Portal JSP dispatcher unavailable");
        }
        final var output = new StringWriter();
        final var writer = new PrintWriter(output);
        final var capture = new HttpServletResponseWrapper(response) {
            @Override
            public PrintWriter getWriter() {
                return writer;
            }

            @Override
            public ServletOutputStream getOutputStream() throws IOException {
                throw new IOException("Portal JSP must use character output");
            }

            @Override
            public void flushBuffer() {
                writer.flush();
            }

            @Override
            public void sendError(final int status) throws IOException {
                throw new IOException("Portal JSP returned error status " + status);
            }

            @Override
            public void sendError(final int status, final String message) throws IOException {
                sendError(status);
            }

            @Override
            public void sendRedirect(final String location) throws IOException {
                throw new IOException("Portal JSP cannot redirect the response");
            }

            // Servlet 6.1 adds these overloads; keep includes buffered when the
            // same code runs with the Monitor/Eclipse Servlet API on the classpath.
            public void sendRedirect(final String location, final boolean clearBuffer) throws IOException {
                sendRedirect(location);
            }

            public void sendRedirect(final String location, final int status) throws IOException {
                sendRedirect(location);
            }

            public void sendRedirect(final String location, final int status, final boolean clearBuffer)
                    throws IOException {
                sendRedirect(location);
            }
        };
        request.setAttribute("portal", portal);
        try {
            dispatcher.include(request, capture);
            writer.flush();
            return output.toString();
        } catch (final Exception e) {
            _log.warn("Cannot render portal JSP", e);
            throw newException(e, 500, "Unable to render portal page");
        } finally {
            request.removeAttribute("portal");
        }
    }

    /**
     * Data list head.
     *
     * @param ui
     *            the ui
     * @param authString
     *            the auth string
     * @param request
     *            the request
     * @param response
     *            the response
     * @param filename
     *            the filename
     */
    @HEAD
    @Path("data/list/{filename: .*}")
    public void dataListHead(@Context final UriInfo ui, @HeaderParam("authorization") final String authString,
            @Context final HttpServletRequest request, @Context final HttpServletResponse response,
            @PathParam("filename") final String filename) {
        _log.debug("REST received request: dataListHead({})", filename);
        checkIsControlChannel(ui);
        final var session = getUserSession(authString, request, response);
        try {
            final var path = getFilename(session, filename);
            // Check if the file or directory exists?
            final var list = session.getFileListElement(path);
            if (!list.isDirectory() && list.getSize() == null) {
                throw new FileNotFoundException("No such file or directory");
            }
            response.addDateHeader(LAST_MODIFIED, getBiggerIndexes(session.getFileList(path))[3]);
        } catch (final WebApplicationException w) {
            _log.warn("dataListHead - {}", describe(w));
            throw w;
        } catch (final FileNotFoundException e) {
            _log.warn("dataListHead", e);
            throw newException(e, 404, "Not Found: " + e.getMessage());
        } catch (final EccmdException e) {
            _log.warn("dataListHead", e);
            final var message = e.getMessage();
            if (message.contains("File not found") || message.contains("Destination not found")) {
                throw newException(e, 404, "Not Found: " + message);
            }
            throw newException(e, 500, message);
        } catch (final Throwable t) {
            _log.warn("dataListHead", t);
            throw newException(t, 500, Format.getMessage(t));
        } finally {
            if (session != null) {
                session.close(true);
            }
        }
    }

    /**
     * Registration page — serves the self-service account request form (no authentication required).
     *
     * @param request
     *            the HTTP request
     * @param response
     *            the HTTP response
     *
     * @return the registration HTML page
     */
    @GET
    @Produces(MediaType.TEXT_HTML)
    @Path("register")
    public Response registerGet(@Context final HttpServletRequest request,
            @Context final HttpServletResponse response) {
        _log.debug("REST received request: registerGet");
        try {
            final var sb = new StringBuilder().append(getTemplateContent(registerContent, REGISTER_FILE));
            final var titleNick = getMoverTitleAndNickname();
            final var rawTitle = System.getProperty("mover.title", titleNick[0]);
            final var tab = System.getProperty("mover.tab", rawTitle);
            final var footer = System.getProperty("mover.footer",
                    "Powered by <a href=\"https://github.com/ecmwf/open-ecpds\" target=\"_blank\">OpenECPDS</a>");
            final var color = System.getProperty("mover.color", "#000000");
            Format.replaceAll(sb, "${tab}", tab);
            Format.replaceAll(sb, "${title}", titleNick[0]);
            Format.replaceAll(sb, "${nickname}", titleNick[1]);
            Format.replaceAll(sb, "${footer}", footer);
            Format.replaceAll(sb, "${color}", color);
            Format.replaceAll(sb, "${version}", Version.getVersion());
            Format.replaceAll(sb, "${build}", Version.getBuild());
            Format.replaceAll(sb, "${java}", System.getProperty("java.version", ""));
            return Response.ok(sb.toString(), MediaType.TEXT_HTML).build();
        } catch (final Exception e) {
            _log.warn("registerGet", e);
            return Response.serverError().entity("Registration page unavailable").build();
        }
    }

    /**
     * Registration submit — creates a pending account and sends a verification email. Accepts JSON:
     * {@code {"id":"...","name":"...","email":"...","iso":"..."}}. Returns 200 with {@code {"status":"pending"}} on
     * success, or 400/500 with {@code {"message":"..."}} on failure. No authentication required.
     *
     * @param request
     *            the HTTP request
     * @param response
     *            the HTTP response
     * @param body
     *            the JSON request body
     *
     * @return JSON response
     */
    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    @Path("register")
    public Response registerPost(@Context final HttpServletRequest request, @Context final HttpServletResponse response,
            final String body) {
        _log.debug("REST received request: registerPost");
        try {
            final var mapper = new ObjectMapper();
            final var json = mapper.readValue(body, Map.class);
            // 'user' is the IncomingUser ID (e.g., "test") that this subscriber is
            // registering for
            final var user = trim(json.get("user"));
            final var name = trim(json.get("name"));
            final var email = trim(json.get("email"));
            final var iso = trim(json.get("iso"));
            if (user.isEmpty() || name.isEmpty() || email.isEmpty() || iso.isEmpty()) {
                return jsonError(400, "All fields are required");
            }
            // Create PortalSubscriber + get verification token via master RMI.
            // selfRegisterUser(id, name, email, iso) where id = the IncomingUser to
            // subscribe to.
            final String token;
            try {
                token = mover.getMasterInterface().selfRegisterUser(user, name, email, iso);
            } catch (final ecmwf.common.database.DataBaseException e) {
                return jsonError(400, e.getMessage());
            }
            // Resolve per-user registration settings from ECtrans options (with global
            // fallback for admin email)
            var registrationAdminEmail = Cnf.at("DataPortal", "registrationAdminEmail", "");
            var registrationAutoApprove = false;
            var registrationEmailExtraVerify = "";
            try {
                final var profile = mover.getMasterInterface().getIncomingProfileNoAuth(user);
                if (profile != null) {
                    final var setup = profile.getECtransSetup();
                    if (setup != null) {
                        final var perUserEmail = setup.getString(ECtransOptions.USER_PORTAL_REGISTRATION_ADMIN_EMAIL);
                        if (!perUserEmail.isEmpty()) {
                            registrationAdminEmail = perUserEmail;
                        }
                        registrationAutoApprove = setup
                                .getBoolean(ECtransOptions.USER_PORTAL_REGISTRATION_AUTO_APPROVE);
                        registrationEmailExtraVerify = setup
                                .getString(ECtransOptions.USER_PORTAL_REGISTRATION_EMAIL_EXTRA_VERIFY);
                    }
                }
            } catch (final Exception ignored) {
                // fall back to global Cnf settings
            }
            final var emailExtraHtml = (registrationEmailExtraVerify == null || registrationEmailExtraVerify.isEmpty())
                    ? "" : "<hr>" + registrationEmailExtraVerify;
            // Derive the verify URL from the exact URL the client used to reach this
            // endpoint.
            // Replacing /register at the end gives the correct external URL even behind a
            // reverse proxy (e.g. https://portal.example.com/ecpds/verify?token=...).
            final var verifyUrl = request.getRequestURL().toString().replaceFirst("/register$", "/verify") + "?token="
                    + token;
            // Send verification email to the registrant
            final var subject = "Verify your data portal registration";
            final var emailBody = "<p>Hello " + escapeHtml(name) + ",</p>"
                    + "<p>Thank you for registering for access to the data portal. "
                    + "Please click the link below to verify your email address and complete your registration:</p>"
                    + "<p><a href=\"" + verifyUrl + "\">" + verifyUrl + "</a></p>"
                    + "<p>Once verified, you will be able to log in to the data portal using:</p>"
                    + "<ul><li><strong>Username:</strong> " + escapeHtml(user) + "</li>"
                    + "<li><strong>Email:</strong> " + escapeHtml(email) + "</li></ul>"
                    + "<p>Your personal password will be sent in a follow-up email after your access is confirmed.</p>"
                    + "<p>This link expires in 24 hours. If you did not make this request, please ignore this email.</p>"
                    + emailExtraHtml;
            try {
                mover.getMasterInterface().sendNotificationEmail(email, subject, emailBody);
            } catch (final Exception e) {
                _log.warn("Failed to send verification email to {}", email, e);
            }
            // Notify admin
            if (!registrationAdminEmail.isEmpty()) {
                final var adminSubject = "New registration request for data user '" + user + "'";
                final var adminBody = "<p>A new subscriber registration has been submitted for data user <strong>"
                        + escapeHtml(user) + "</strong>:</p>" + "<ul><li><strong>Name:</strong> " + escapeHtml(name)
                        + "</li>" + "<li><strong>Email:</strong> " + escapeHtml(email) + "</li>"
                        + "<li><strong>Country:</strong> " + escapeHtml(iso) + "</li></ul>"
                        + "<p>The subscriber has been sent a verification email. Once verified, the account will be "
                        + (registrationAutoApprove ? "activated automatically."
                                : "pending your approval in the admin interface.")
                        + "</p>";
                try {
                    mover.getMasterInterface().sendNotificationEmail(registrationAdminEmail, adminSubject, adminBody);
                } catch (final Exception e) {
                    _log.warn("Failed to send admin notification email", e);
                }
            }
            return Response.ok("{\"status\":\"pending\"}", MediaType.APPLICATION_JSON).build();
        } catch (final Exception e) {
            _log.warn("registerPost", e);
            return jsonError(500, "Internal error. Please try again later.");
        }
    }

    /**
     * Email verification endpoint — called from the link in the verification email. If valid: auto-approves or marks
     * email as verified, then redirects to the register page with a {@code ?state=} query parameter indicating the
     * outcome.
     *
     * @param token
     *            the verification token from the email link
     * @param request
     *            the HTTP request
     * @param response
     *            the HTTP response
     *
     * @return redirect to the register page
     */
    @GET
    @Path("verify")
    public Response verifyGet(@QueryParam("token") final String token, @Context final HttpServletRequest request,
            @Context final HttpServletResponse response) {
        _log.debug("REST received request: verifyGet");
        // Derive the register page redirect URL from the exact URL the client used to
        // reach /verify — replacing /verify with /register preserves the external base.
        final var registerBase = request.getRequestURL().toString().replaceFirst("/verify$", "/register") + "?state=";
        if (token == null || token.isBlank()) {
            return Response.seeOther(java.net.URI.create(registerBase + "invalid")).build();
        }
        try {
            final var result = mover.getMasterInterface().verifyRegistrationToken(token, false);
            if (result == null || result.equals("invalid")) {
                return Response.seeOther(java.net.URI.create(registerBase + "invalid")).build();
            }
            if (result.startsWith("activated:")) {
                // result = "activated:email:password:inuId" — auto-approved subscriber
                final var parts = result.split(":", 4);
                final var email = parts.length > 1 ? parts[1] : "";
                final var password = parts.length > 2 ? parts[2] : "";
                final var inuId = parts.length > 3 ? parts[3] : "";
                // Resolve per-user admin email (with global fallback)
                final var adminEmail = getRegistrationAdminEmail(inuId);
                final var extraHtml = getRegistrationEmailExtra(inuId);
                final var emailExtraHtml = (extraHtml == null || extraHtml.isEmpty()) ? "" : "<hr>" + extraHtml;
                // Send welcome email with credentials directly to the subscriber
                if (!email.isEmpty()) {
                    final var credSubject = "Your data portal access is ready";
                    final var credBody = "<p>Your registration has been confirmed!</p>"
                            + "<p>You can now log in to the data portal using:</p>"
                            + "<ul><li><strong>Username:</strong> " + escapeHtml(inuId) + "</li>"
                            + "<li><strong>Password:</strong> <code>" + escapeHtml(password) + "</code></li></ul>"
                            + "<p>Please keep your password secure and confidential. Store your credentials safely, as they will be required for future access to your account.</p>"
                            + emailExtraHtml;
                    try {
                        mover.getMasterInterface().sendNotificationEmail(email, credSubject, credBody);
                    } catch (final Exception e) {
                        _log.warn("Failed to send credentials email to {}", email, e);
                    }
                }
                // Notify admin too
                if (!adminEmail.isEmpty() && !email.isEmpty()) {
                    try {
                        mover.getMasterInterface().sendNotificationEmail(adminEmail,
                                "Subscriber activated for data user '" + inuId + "'",
                                "<p>Subscriber <strong>" + escapeHtml(email)
                                        + "</strong> has been auto-activated for data user <strong>" + escapeHtml(inuId)
                                        + "</strong>.</p>");
                    } catch (final Exception e) {
                        _log.warn("Failed to send admin activation notification", e);
                    }
                }
                return Response.seeOther(java.net.URI.create(registerBase + "activated")).build();
            }
            if (result.startsWith("verified:")) {
                // result = "verified:email:inuId" — email verified but pending admin approval
                final var parts = result.split(":", 3);
                final var email = parts.length > 1 ? parts[1] : "";
                final var inuId = parts.length > 2 ? parts[2] : "";
                // Resolve per-user admin email (with global fallback)
                final var adminEmail = getRegistrationAdminEmail(inuId);
                // Notify admin to approve
                if (!adminEmail.isEmpty() && !email.isEmpty()) {
                    final var adminBody = "<p>Subscriber <strong>" + escapeHtml(email)
                            + "</strong> has verified their email address and is requesting access to data user <strong>"
                            + escapeHtml(inuId) + "</strong>.</p>"
                            + "<p>Please log in to the admin interface to approve or reject this request.</p>";
                    try {
                        mover.getMasterInterface().sendNotificationEmail(adminEmail,
                                "Registration pending approval for data user '" + inuId + "'", adminBody);
                    } catch (final Exception e) {
                        _log.warn("Failed to send verification notification", e);
                    }
                }
                return Response.seeOther(java.net.URI.create(registerBase + "verified")).build();
            }
            return Response.seeOther(java.net.URI.create(registerBase + "invalid")).build();
        } catch (final Exception e) {
            _log.warn("verifyGet", e);
            return Response.seeOther(java.net.URI.create(registerBase + "invalid")).build();
        }
    }

    /** Helper: safely trim an object from JSON to a String. */
    private static String trim(final Object o) {
        return o == null ? "" : o.toString().trim();
    }

    /**
     * Helper: resolve the registration admin email for a given IncomingUser login. Uses the per-user ECtrans option
     * {@code portal.registrationAdminEmail} if set, otherwise falls back to the global
     * {@code DataPortal.registrationAdminEmail} in ecmwf.properties.
     */
    private String getRegistrationAdminEmail(final String inuId) {
        if (inuId != null && !inuId.isBlank()) {
            try {
                final var profile = mover.getMasterInterface().getIncomingProfileNoAuth(inuId);
                if (profile != null) {
                    final var setup = profile.getECtransSetup();
                    if (setup != null) {
                        final var email = setup.getString(ECtransOptions.USER_PORTAL_REGISTRATION_ADMIN_EMAIL);
                        if (!email.isEmpty()) {
                            return email;
                        }
                    }
                }
            } catch (final Exception ignored) {
                // fall through to global config
            }
        }
        return Cnf.at("DataPortal", "registrationAdminEmail", "");
    }

    /**
     * Helper: resolve the optional extra email text for the credentials/access-ready email for a given IncomingUser
     * login via the per-user ECtrans option {@code portal.registrationEmailExtraAccess}. Returns an empty string if not
     * set.
     */
    private String getRegistrationEmailExtra(final String inuId) {
        if (inuId != null && !inuId.isBlank()) {
            try {
                final var profile = mover.getMasterInterface().getIncomingProfileNoAuth(inuId);
                if (profile != null) {
                    final var setup = profile.getECtransSetup();
                    if (setup != null) {
                        return setup.getString(ECtransOptions.USER_PORTAL_REGISTRATION_EMAIL_EXTRA_ACCESS);
                    }
                }
            } catch (final Exception ignored) {
                // fall through
            }
        }
        return "";
    }

    /** Build a JSON error response. */
    private static Response jsonError(final int status, final String message) {
        final var body = "{\"message\":\"" + message.replace("\"", "\\\"") + "\"}";
        return Response.status(status).entity(body).type(MediaType.APPLICATION_JSON).build();
    }

    @GET
    @Path("login")
    @Produces(MediaType.TEXT_HTML)
    public Response loginPage(@Context final HttpServletRequest request, @QueryParam("user") final String prefillUser) {
        // Already logged in? Go directly to the portal.
        final var cookies = request.getCookies();
        if (cookies != null) {
            for (final var cookie : cookies) {
                if ("portal_session".equals(cookie.getName())) {
                    final var user = MoverProvider.getUserForPortalSession(cookie.getValue());
                    if (user != null) {
                        return Response.seeOther(URI.create("/ecpds/data/list/")).build();
                    }
                }
            }
        }
        // Check whether the prefilled user is a self-service user so we can show
        var canRegister = false;
        if (prefillUser != null && !prefillUser.isEmpty()) {
            try {
                final var profile = mover.getMasterInterface().getIncomingProfileNoAuth(prefillUser);
                canRegister = profile != null && "self-service".equals(profile.getIncomingUser().getPortalService());
            } catch (final Exception e) {
                _log.debug("Unable to check portal service for prefill user '{}'", prefillUser, e);
            }
        }
        return buildLoginResponse(prefillUser, canRegister, "", Response.Status.OK);
    }

    @POST
    @Path("login")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response login(@FormParam("username") final String username, @FormParam("password") final String password,
            @Context final HttpServletRequest request, @Context final HttpServletResponse response) {
        try {
            final var session = NativeAuthenticationProvider.getInstance().getUserSession(request.getRemoteAddr(),
                    username, password, "https", (Closeable) () -> {
                        try {
                            response.sendError(-1);
                        } catch (IOException ignored) {
                        }
                    });
            // Do not create sessions for open-access users — show an informational message instead.
            final var setup = session.getECtransSetup();
            // Check if HTTPS/portal access is disabled for this user via portal.disabledProtocols
            if (setup != null) {
                final var disabled = setup.getString(ECtransOptions.USER_PORTAL_DISABLED_PROTOCOLS);
                if (disabled != null && java.util.Arrays.stream(disabled.split(",")).map(String::trim)
                        .anyMatch("https"::equalsIgnoreCase)) {
                    _log.info("HTTPS/portal access disabled for user={} from={}", username, request.getRemoteAddr());
                    session.close(true);
                    return buildLoginResponse(username, false, "Web portal access is not enabled for this account",
                            Response.Status.UNAUTHORIZED);
                }
            }
            if (setup != null && "open-access".equals(session.getPortalService())) {
                session.close(true);
                final var dataUrl = "/ecpds/home/" + username;
                return buildLoginResponse(username, false,
                        "This account uses open access — no login required. "
                                + "Data can be accessed directly without signing in.",
                        "info", dataUrl, Response.Status.OK);
            }
            setPortalSessionCookie(response, session.getToken());
            setPortalModeCookie(response);
            session.close(true);
            return Response.seeOther(URI.create("/ecpds/data/list/")).build();
        } catch (final Throwable t) {
            _log.debug("Browser login failed for {}", username);
            // Re-show the login form with the attempted username pre-filled and,
            // if appropriate, a link to the self-service registration page.
            var canRegister = false;
            if (username != null && !username.isEmpty()) {
                try {
                    final var profile = mover.getMasterInterface().getIncomingProfileNoAuth(username);
                    canRegister = profile != null
                            && "self-service".equals(profile.getIncomingUser().getPortalService());
                } catch (final Exception e) {
                    _log.debug("Unable to check portal service for user '{}' after failed login", username, e);
                }
            }
            return buildLoginResponse(username, canRegister, "Login failed", Response.Status.UNAUTHORIZED);
        }
    }

    /**
     * Builds and returns an HTML login page response with all template placeholders substituted.
     *
     * @param prefillUser
     *            username to pre-fill in the login form (may be null or empty)
     * @param canRegister
     *            whether to show the self-service registration link
     * @param message
     *            error/info message displayed in the login card (empty string for none)
     * @param messageType
     *            banner style: "error" for red (login failure), "info" for blue (informational)
     * @param status
     *            HTTP response status
     *
     * @return the login page response
     */
    /**
     * Extract a short nickname from the mover.title system property.
     *
     * When {@code mover.title} ends with a parenthesised suffix such as {@code "Dissemination System (DISS)"} the text
     * inside the last pair of parentheses is returned as the nickname (e.g. {@code "DISS"}) and the title is the part
     * before it (e.g. {@code "Dissemination System"}). If no such suffix is present the nickname defaults to
     * {@code "OpenECPDS"} and the title is the full property value.
     *
     * @return a two-element array: {@code [0]} base title, {@code [1]} nickname
     */
    private static String[] getMoverTitleAndNickname() {
        final var raw = System.getProperty("mover.title", "Data Store for Acquisition & Dissemination");
        if (raw.endsWith(")")) {
            final var open = raw.lastIndexOf('(');
            if (open > 0 && open < raw.length() - 2) {
                return new String[] { raw.substring(0, open).trim(), raw.substring(open + 1, raw.length() - 1).trim() };
            }
        }
        return new String[] { raw, "OpenECPDS" };
    }

    private Response buildLoginResponse(final String prefillUser, final boolean canRegister, final String message,
            final String messageType, final Response.Status status) {
        return buildLoginResponse(prefillUser, canRegister, message, messageType, null, status);
    }

    private Response buildLoginResponse(final String prefillUser, final boolean canRegister, final String message,
            final String messageType, final String dataLink, final Response.Status status) {
        try {
            final var sb = new StringBuilder().append(getTemplateContent(loginContent, LOGIN_FILE));
            final var titleNick = getMoverTitleAndNickname();
            final var rawTitle = System.getProperty("mover.title", titleNick[0]);
            final var tab = System.getProperty("mover.tab", rawTitle);
            final var footer = System.getProperty("mover.footer",
                    "Powered by <a href=\"https://github.com/ecmwf/open-ecpds\" target=\"_blank\">OpenECPDS</a>");
            final var color = System.getProperty("mover.color", "#000000");
            Format.replaceAll(sb, "${tab}", tab);
            Format.replaceAll(sb, "${title}", titleNick[0]);
            Format.replaceAll(sb, "${nickname}", titleNick[1]);
            Format.replaceAll(sb, "${footer}", footer);
            Format.replaceAll(sb, "${color}", color);
            Format.replaceAll(sb, "${version}", Version.getVersion());
            Format.replaceAll(sb, "${build}", Version.getBuild());
            Format.replaceAll(sb, "${java}", System.getProperty("java.version", ""));
            Format.replaceAll(sb, "${message}", message != null ? message : "");
            Format.replaceAll(sb, "${messageType}", messageType != null ? messageType : "error");
            Format.replaceAll(sb, "${dataLink}", dataLink != null ? dataLink : "");
            Format.replaceAll(sb, "${prefillUser}", prefillUser != null ? prefillUser : "");
            Format.replaceAll(sb, "${registerUser}", prefillUser != null ? prefillUser : "");
            Format.replaceAll(sb, "${registerLinkHidden}", canRegister ? "" : "d-none");
            var loginMessages = "";
            try {
                loginMessages = ecmwf.common.text.LoginPageContent.render(
                        ecmwf.common.text.LoginPageContent.parse(mover.getMasterInterface().getLoginPageContent()),
                        "portal");
            } catch (final Exception e) {
                _log.warn("Unable to load public login content", e);
            }
            Format.replaceAll(sb, "${loginPageContent}", loginMessages);
            return Response.status(status).entity(sb.toString()).type(MediaType.TEXT_HTML).build();
        } catch (final Exception e) {
            _log.warn("buildLoginResponse", e);
            return Response.serverError().entity("Login page unavailable").build();
        }
    }

    /**
     * Builds and returns an HTML login page response (error banner variant).
     *
     * @param prefillUser
     *            username to pre-fill in the login form (may be null or empty)
     * @param canRegister
     *            whether to show the self-service registration link
     * @param message
     *            error message displayed in the login card (empty string for none)
     * @param status
     *            HTTP response status
     *
     * @return the login page response
     */
    private Response buildLoginResponse(final String prefillUser, final boolean canRegister, final String message,
            final Response.Status status) {
        return buildLoginResponse(prefillUser, canRegister, message, "error", status);
    }

    @GET
    @Path("logout")
    public Response logout(@Context final HttpServletRequest request, @Context final HttpServletResponse response) {
        final var cookies = request.getCookies();
        if (cookies != null) {
            for (final var cookie : cookies) {
                if ("portal_session".equals(cookie.getName())) {
                    final var token = cookie.getValue();
                    // Invalidate locally first
                    MoverProvider.invalidatePortalSession(token);
                    // Broadcast to all other movers so any imported copy of this token is also evicted.
                    // This prevents the user from remaining logged in if a load-balancer routes their
                    // next request to a different mover that previously imported the token.
                    try {
                        mover.getMasterProxy().invalidatePortalSessionAcrossMovers(token, mover.getRoot());
                    } catch (final Exception e) {
                        _log.warn("Could not broadcast portal session invalidation across movers", e);
                    }
                    break;
                }
            }
        }
        clearPortalSessionCookie(response);
        return Response.seeOther(URI.create("/ecpds/login")).build();
    }

    /**
     * The Class MediaRequest.
     */
    private static final class MediaRequest {

        /** The remote addr. */
        final String remoteAddr;

        /** The content type. */
        final String contentType;

        /** The name. */
        final String name;

        /** The size. */
        final long size;
        final String etag;
        final boolean pinned;

        /**
         * Instantiates a new media request.
         *
         * @param remoteAddress
         *            the remote address
         * @param contentType
         *            the content type
         * @param name
         *            the name
         * @param size
         *            the size
         */
        MediaRequest(final String remoteAddress, final String contentType, final String name, final long size,
                final String etag, final boolean pinned) {
            this.remoteAddr = remoteAddress;
            this.contentType = contentType;
            this.name = name;
            this.size = size;
            this.etag = etag;
            this.pinned = pinned;
        }
    }

    // Utilities for the REST services

    /**
     * Process get.
     *
     * @param session
     *            the session
     * @param request
     *            the request
     * @param builder
     *            the builder
     * @param filename
     *            the filename
     *
     * @return the media request
     *
     * @throws EccmdException
     *             the eccmd exception
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private static MediaRequest processGet(final UserSession session, final HttpServletRequest request,
            final ResponseBuilder builder, final String filename) throws EccmdException, IOException {
        return processGet(session, request, builder, filename, null);
    }

    private static MediaRequest processGet(final UserSession session, final HttpServletRequest request,
            final ResponseBuilder builder, final String filename, final DownloadFile download)
            throws EccmdException, IOException {
        return processGet(session, request, builder, filename, download, null);
    }

    private static MediaRequest processGet(final UserSession session, final HttpServletRequest request,
            final ResponseBuilder builder, final String filename, final DownloadFile download,
            final FileListElement resolved) throws EccmdException, IOException {
        final var name = getFilename(session, filename);
        final var element = download != null ? download.element()
                : resolved != null ? resolved : session.getFileListElement(name);
        if (element.isDirectory() || element.getSize() == null || element.getComment() == null) {
            throw new WebApplicationException(Response.status(Response.Status.NOT_FOUND).type(MediaType.TEXT_PLAIN)
                    .entity(filename + ": Not a regular file").build());
        }
        // Are we required to check the ETag?
        final var ifNoneMatch = request.getHeader(IF_NONE_MATCH);
        final var etag = download != null ? element.getETag() : getETag(element.getComment());
        if (etag == null) {
            throw new IOException("Cannot process ETag");
        }
        final var expected = request.getParameter("etag");
        final var ifMatch = request.getHeader("If-Match");
        if (expected != null && !etag.equals(expected)
                || ifMatch != null && !"*".equals(ifMatch) && !java.util.Arrays.stream(ifMatch.split(","))
                        .anyMatch(value -> etag.equals(value.trim()) || ("\"" + etag + "\"").equals(value.trim()))) {
            throw newException(412, "Requested file version is no longer available");
        }
        // Are we required to check against the last modified time?
        final var lastModified = element.getTime();
        final var ifModifiedSince = request.getDateHeader(IF_MODIFIED_SINCE);
        final var ifUnmodifiedSince = request.getDateHeader(IF_UNMODIFIED_SINCE);
        final var etagMatches = ifNoneMatch != null && !ifNoneMatch.isEmpty() && ifNoneMatch.equals(etag);
        final var notModifiedSince = ifNoneMatch == null && ifModifiedSince != -1
                && lastModified < ifModifiedSince + 1000;
        final var modifiedAfterUnmodifiedSince = ifNoneMatch == null && ifUnmodifiedSince != -1
                && lastModified >= ifUnmodifiedSince + 1000;
        if (etagMatches || notModifiedSince || modifiedAfterUnmodifiedSince) {
            throw new WebApplicationException(Response.notModified().header(ETAG, etag).build());
        }
        final var fileName = new File(element.getName()).getName();
        // Get content type by file name and set content disposition.
        var contentType = URLConnection.getFileNameMap().getContentTypeFor(fileName);
        var disposition = "inline";
        final var setup = session.getECtransSetup();
        if (setup != null && builder != null) {
            for (final var entry : setup.getOptions(ECtransOptions.USER_PORTAL_HEADER_REGISTRY, filename, null)
                    .getProperties().entrySet()) {
                final var key = entry.getKey().toString();
                final var value = entry.getValue().toString();
                if (key.equalsIgnoreCase(CONTENT_TYPE)) {
                    contentType = value;
                } else {
                    if (!RESERVED_HEADERS.contains(key.toLowerCase())) {
                        builder.header(key, entry.getValue());
                    }
                }
            }
        }
        // If content type is unknown, then set the default value.
        // For all content types, see: http://www.w3schools.com/media/media_mimeref.asp
        // To add new content types, add new mime-mapping entry in web.xml.
        if (contentType == null) {
            contentType = MediaType.APPLICATION_OCTET_STREAM;
        } else if (!contentType.startsWith("image")) {
            // Except for images, determine content disposition. If content type is
            // supported by the browser, then set to inline, else attachment which will pop
            // a 'save as' dialogue.
            final var accept = request.getHeader(ACCEPT);
            disposition = accept != null && accepts(accept, contentType) ? "inline" : "attachment";
        }
        if (builder != null) {
            builder.header(ACCEPT_RANGES, "bytes");
            builder.header(CONTENT_TYPE, contentType);
            builder.header(CONTENT_DISPOSITION, disposition + ";filename=\"" + fileName + "\"");
            builder.header(ETAG, etag);
            builder.lastModified(new Date(lastModified));
        }
        return new MediaRequest(request.getRemoteAddr(), contentType, name, Long.parseLong(element.getSize()), etag,
                expected != null || ifMatch != null && !"*".equals(ifMatch));
    }

    /**
     * Gets the e tag.
     *
     * @param dataTransferId
     *            the data transfer id
     *
     * @return the e tag
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private static String getETag(final String dataTransferId) throws IOException {
        try {
            return mover.getMasterInterface().getETag(Long.parseLong(dataTransferId));
        } catch (final Throwable t) {
            _log.warn("Cannot process ETag", t);
            throw new IOException("Cannot process ETag");
        }
    }

    /**
     * Gets the template content.
     *
     * @param stringBuilder
     *            the string builder
     * @param templateName
     *            the template name
     *
     * @return the template content
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private static synchronized StringBuilder getTemplateContent(final StringBuilder stringBuilder,
            final String templateName) throws IOException {
        if (stringBuilder.isEmpty()) {
            _log.debug("Loading template: {}", templateName);
            final var fis = new FileInputStream(templateName);
            final var dis = new BufferedReader(new InputStreamReader(fis));
            String line;
            try {
                while ((line = dis.readLine()) != null) {
                    stringBuilder.append(line).append("\n");
                }
            } catch (final IOException e) {
                _log.warn(e);
            } finally {
                dis.close();
            }
        }
        return stringBuilder;
    }

    /**
     * Gets the bigger indexes.
     *
     * @param elements
     *            the elements
     *
     * @return the bigger indexes
     */
    private static long[] getBiggerIndexes(final FileListElement[] elements) {
        var biggerName = 10;
        var biggerSize = 10;
        var biggerID = 10;
        var biggerTime = 0L;
        for (final FileListElement element : elements) {
            // Let's find out which filename and size are bigger for the listing!
            final var nameLength = element.getName().length();
            if (nameLength > biggerName) {
                biggerName = nameLength;
            }
            final var currentTime = element.getTime();
            if (currentTime > biggerTime) {
                biggerTime = currentTime;
            }
            if (!element.isDirectory()) {
                final var sizeLength = element.getSize().trim().length();
                if (sizeLength > biggerSize) {
                    biggerSize = sizeLength;
                }
                final var idLength = element.getComment().trim().length();
                if (idLength > biggerID) {
                    biggerID = idLength;
                }
            }
        }
        return new long[] { biggerName + 4, biggerSize + 4, biggerID + 4,
                biggerTime == 0 ? System.currentTimeMillis() : biggerTime };
    }

    /**
     * Sets the portal model parameters.
     *
     * Resolve the ${title}, ${header}, ${parent}, ${version} and ${build} in the template!
     *
     * @param portal
     *            the portal model
     * @param uriList
     *            the uri list
     * @param filename
     *            the filename
     * @param biggerIndexes
     *            the bigger indexes
     *
     * @throws FileNotFoundException
     *             the file not found exception
     */
    private static void setTemplateParameters(final Map<String, Object> portal, final String uriList,
            final String filename, final long[] biggerIndexes, final boolean encodedPrefix)
            throws FileNotFoundException {
        portal.put("path", "");
        portal.put("base", safePortalPath(encodePrefix(Format.normalizePath(uriList), encodedPrefix) + "/"));
        final var header = new StringBuilder();
        header.append(Format.formatString("Name", (int) biggerIndexes[0], ' ', true));
        final var fmt = new Formatter(header);
        fmt.format(" %-16s", "Scheduled date");
        fmt.close();
        header.append(Format.formatString("Size", (int) biggerIndexes[1], ' ', false));
        header.append(Format.formatString("Id", (int) biggerIndexes[2], ' ', false));
        portal.put("header", header.toString());
        if (filename.length() > 0) {
            final var parent = new File(filename).getParent();
            final var suffix = parent != null ? encodePath(Format.normalizePath("/" + parent)) : "";
            final var url = safePortalPath(encodePrefix(Format.normalizePath(uriList), encodedPrefix) + suffix + "/");
            portal.put("parentUrl", url);
            portal.put("parent", "<a href=\"" + escapeHtml(url) + "\">Parent Directory</a>");
        } else {
            portal.put("parentUrl", "");
            portal.put("parent", "");
        }
        portal.put("version", Version.getVersion());
        portal.put("build", Version.getBuild());
        portal.put("java", System.getProperty("java.version", ""));
        portal.put("ftpPort", Cnf.at("FtpPlugin", "port", ""));
        portal.put("s3Path", Cnf.at("HttpPlugin", "s3ServicePath", "/s3"));
        portal.put("davPath", Cnf.at("HttpPlugin", "webdavPath", "/webdav"));
        portal.put("sftpPort", Cnf.at("SshPlugin", "port", ""));
        portal.put("httpsPublicBaseUrl", Cnf.at("DataPortal", "httpsPublicBaseUrl", ""));
        portal.put("s3PublicEndpointUrl", Cnf.at("DataPortal", "s3PublicEndpointUrl", ""));
        portal.put("ftpPublicHost", Cnf.at("DataPortal", "ftpPublicHost", ""));
        portal.put("ftpPublicPort", Cnf.at("DataPortal", "ftpPublicPort", ""));
        portal.put("ftpsPublicHost", Cnf.at("DataPortal", "ftpsPublicHost", ""));
        portal.put("ftpsPublicPort", Cnf.at("DataPortal", "ftpsPublicPort", ""));
        portal.put("sftpPublicHost", Cnf.at("DataPortal", "sftpPublicHost", ""));
        portal.put("sftpPublicPort", Cnf.at("DataPortal", "sftpPublicPort", ""));
        portal.put("s3Enabled", Cnf.at("DataPortal", "s3Enabled", true));
        final var ftp = mover == null ? null : mover.getPluginContainer().getPlugin("ftp");
        final var ftpRunning = ftp instanceof final ecmwf.common.ftpd.FtpPlugin plugin
                && !plugin.getListeningPorts().isEmpty();
        portal.put("ftpEnabled",
                ftpRunning && Cnf.at("DataPortal", "ftpEnabled", true) && !Cnf.at("FtpPlugin", "requireTls", false));
        portal.put("ftpsEnabled", ftpRunning && Cnf.at("DataPortal", "ftpsEnabled", true)
                && ((ecmwf.common.ftpd.FtpPlugin) ftp).isTlsEnabled());
        portal.put("sftpEnabled", Cnf.at("DataPortal", "sftpEnabled", true));
        portal.put("davEnabled", Cnf.at("HttpPlugin", "webdavEnabled", true));
    }

    /**
     * Builds a listing row.
     *
     * @param uriList
     *            the uri list
     * @param uriGet
     *            the uri get
     * @param path
     *            the path
     * @param element
     *            the element
     *
     * @throws FileNotFoundException
     *             the file not found exception
     */
    private static Map<String, Object> listRow(final String uriList, final String uriGet, final String path,
            final FileListElement element, final boolean encodedPrefix) throws FileNotFoundException {
        final var name = element.getName();
        final var isDir = element.isDirectory();
        final var srvc = isDir ? uriList : uriGet;
        final var dir = isDir ? "/" : "";
        final var url = safePortalPath(encodePrefix(Format.normalizePath(srvc), encodedPrefix)
                + encodePath(Format.normalizePath("/" + path + "/" + name)) + dir);
        final String sizeRaw = isDir ? null : element.getSize().trim();
        final String sizeDisplay = isDir ? "-" : Format.formatSize(Long.parseLong(sizeRaw));
        final String sizeOrder = isDir ? "-1" : sizeRaw;
        return Map.of("url", url, "name", name, "directory", isDir, "time",
                Format.formatTime("dd-MM-yyyy HH:mm", element.getTime()), "size", sizeDisplay, "sizeOrder", sizeOrder,
                "id", isDir ? "-" : element.getComment().trim());
    }

    private static String encodePath(final String path) {
        try {
            return new URI(null, null, path, null).toASCIIString();
        } catch (final java.net.URISyntaxException e) {
            throw new IllegalArgumentException("Invalid portal path", e);
        }
    }

    private static String encodePrefix(final String path, final boolean alreadyEncoded) {
        if ("/".equals(path)) {
            return "";
        }
        final var encoded = encodePath(path);
        return alreadyEncoded ? encoded.replaceAll("%25([0-9a-fA-F]{2})", "%$1") : encoded;
    }

    private static String safePortalPath(final String path) {
        return path.startsWith("/") && !path.startsWith("//") && path.indexOf('\\') < 0
                && path.chars().noneMatch(Character::isISOControl) ? path : "/";
    }

    /**
     * Resolves the desired listing format from the JAX-RS Accept media types. Returns "json", "text", "csv", or "html"
     * (the default when no specific format is requested or Accept is *\/*).
     *
     * @param acceptTypes
     *            the acceptable media types from the request
     *
     * @return the format token
     */
    private static String resolveListFormat(final List<MediaType> acceptTypes) {
        for (final MediaType mt : acceptTypes) {
            // Wildcards (*/* or text/*) default to HTML for backwards compatibility —
            // isCompatible() would otherwise match JSON/text for */* too.
            if (mt.isWildcardType() || mt.isWildcardSubtype()) {
                return "html";
            }
            if (mt.isCompatible(MediaType.APPLICATION_JSON_TYPE)) {
                return "json";
            }
            if (mt.isCompatible(new MediaType("text", "csv"))) {
                return "csv";
            }
            if (mt.isCompatible(MediaType.TEXT_PLAIN_TYPE)) {
                return "text";
            }
            if (mt.isCompatible(MediaType.TEXT_HTML_TYPE)) {
                return "html";
            }
        }
        return "html";
    }

    /**
     * Builds a JSON listing response for the given file elements.
     *
     * @param elements
     *            the file list elements
     * @param lastModified
     *            the last-modified date for the response header
     *
     * @return the response
     *
     * @throws Exception
     *             on serialization error
     */
    private static Response buildJsonListing(final FileListElement[] elements, final Date lastModified)
            throws Exception {
        final var items = new ArrayList<Map<String, Object>>(elements.length);
        for (final FileListElement e : elements) {
            final var item = new LinkedHashMap<String, Object>();
            item.put("name", e.getName());
            item.put("size", e.isDirectory() ? null : Long.parseLong(e.getSize().trim()));
            item.put("time", Instant.ofEpochMilli(e.getTime()).toString());
            item.put("directory", e.isDirectory());
            if (!e.isDirectory() && e.getETag() != null) {
                item.put("destination", e.getDestination());
                item.put("target", e.getTarget());
                item.put("dataTransferId", Long.parseLong(e.getComment()));
                item.put("dataFileId", e.getDataFileId());
                item.put("fileInstance", e.getFileInstance());
                item.put("etag", e.getETag());
            }
            items.add(item);
        }
        return Response.ok(new ObjectMapper().writeValueAsString(items), MediaType.APPLICATION_JSON)
                .lastModified(lastModified).header(CACHE_CONTROL, NO_CACHE).build();
    }

    /**
     * Builds a plain-text listing response: one entry per line, directories have a trailing '/'.
     *
     * @param elements
     *            the file list elements
     * @param lastModified
     *            the last-modified date for the response header
     *
     * @return the response
     */
    private static Response buildTextListing(final FileListElement[] elements, final Date lastModified) {
        final var sb = new StringBuilder();
        for (final FileListElement e : elements) {
            sb.append(e.getName());
            if (e.isDirectory()) {
                sb.append('/');
            }
            sb.append('\n');
        }
        return Response.ok(sb.toString(), MediaType.TEXT_PLAIN).lastModified(lastModified)
                .header(CACHE_CONTROL, NO_CACHE).build();
    }

    /**
     * Builds a CSV listing response with columns: name, size, time, directory.
     *
     * @param elements
     *            the file list elements
     * @param lastModified
     *            the last-modified date for the response header
     *
     * @return the response
     */
    private static Response buildCsvListing(final FileListElement[] elements, final Date lastModified) {
        final var sb = new StringBuilder("name,size,time,directory\n");
        for (final FileListElement e : elements) {
            sb.append(quoteCsv(e.getName())).append(',');
            sb.append(e.isDirectory() ? "" : e.getSize().trim()).append(',');
            sb.append(Instant.ofEpochMilli(e.getTime())).append(',');
            sb.append(e.isDirectory()).append('\n');
        }
        return Response.ok(sb.toString(), "text/csv; charset=UTF-8").lastModified(lastModified)
                .header(CACHE_CONTROL, NO_CACHE).build();
    }

    /**
     * Quotes a value for CSV output per RFC 4180: wraps in double-quotes if the value contains a comma, double-quote,
     * or newline, escaping any embedded double-quotes by doubling them.
     *
     * @param value
     *            the value to quote
     *
     * @return the CSV-safe value
     */
    private static String quoteCsv(final String value) {
        if (value.contains(",") || value.contains("\"") || value.contains("\n")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }

    /**
     * Escapes HTML special characters in a string to prevent markup injection.
     *
     * @param text
     *            the text to escape
     *
     * @return the escaped text
     */
    private static String escapeHtml(final String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    /**
     * Gets the filename.
     *
     * @param session
     *            the session
     * @param filename
     *            the filename
     *
     * @return the filename
     *
     * @throws FileNotFoundException
     *             the file not found exception
     */
    private static String getFilename(final UserSession session, final String filename) throws FileNotFoundException {
        return "[" + session.getUser() + "]DATA:" + Format.normalizePath(filename);
    }

    /**
     * Serves a data file download using an already-authenticated session. This is the shared core of
     * {@link #dataFileGet} and the file branch of {@link #fileGet}, avoiding double session creation.
     * <p>
     * Session lifecycle: on failure the session is closed here; on success it is transferred to the
     * {@link SingleStreamer}/{@link MultiStreamer} which closes it after streaming completes.
     *
     * @param session
     *            the authenticated user session
     * @param request
     *            the HTTP servlet request
     * @param filename
     *            the file path (relative, will be resolved via {@link #getFilename})
     *
     * @return the JAX-RS streaming response
     */
    private Response serveDataFile(final UserSession session, final HttpServletRequest request, final String filename,
            final DownloadFile prepared) {
        var success = false;
        List<ProxySocket> opened = List.of();
        try {
            checkParameter("filename", filename);
            final var builder = Response.ok();
            final var download = prepared != null ? prepared : session.prepareDownload(getFilename(session, filename));
            final var mediaRequest = processGet(session, request, builder, filename, download);
            final var fullRange = new Range(0, mediaRequest.size - 1, mediaRequest.size);
            // Is it a bytes range request?
            final var rangeHeader = request.getHeader(RANGE);
            final StreamingOutput streamer;
            if (rangeHeader == null) {
                // Full file — open proxy socket eagerly so any retrieval error is reported
                // before the 200 OK headers are committed.
                final var proxy = _openProxySocket(session, download, mediaRequest, 0, -1);
                opened = List.of(proxy);
                builder.header(CONTENT_LENGTH, fullRange.length);
                streamer = new SingleStreamer(session, proxy, mediaRequest, -1, -1);
            } else {
                // Found a Range request, returning HTTP 206 Partial Content
                builder.status(206);
                final var setup = session.getECtransSetup();
                final var maxRanges = setup != null ? setup.getInteger(ECtransOptions.USER_PORTAL_MAX_RANGES_ALLOWED)
                        : ECtransOptions.USER_PORTAL_MAX_RANGES_ALLOWED.getDefaultValue(Integer.class);
                final var ranges = getRanges(rangeHeader, fullRange, filename, mediaRequest.size, request, maxRanges);
                if (ranges.isEmpty() || ranges.get(0) == fullRange) {
                    // Return full file via range request — also open eagerly
                    final var proxy = _openProxySocket(session, download, mediaRequest, 0, -1);
                    opened = List.of(proxy);
                    builder.header(CONTENT_RANGE,
                            "bytes " + fullRange.start + "-" + fullRange.end + "/" + fullRange.total);
                    builder.header(CONTENT_LENGTH, fullRange.length);
                    streamer = new SingleStreamer(session, proxy, mediaRequest, -1, -1);
                } else if (ranges.size() == 1) {
                    // Only one range requested — open eagerly
                    final var singleRange = ranges.get(0);
                    final var proxy = _openProxySocket(session, download, mediaRequest, singleRange.start,
                            singleRange.length);
                    opened = List.of(proxy);
                    builder.header(CONTENT_RANGE,
                            "bytes " + singleRange.start + "-" + singleRange.end + "/" + singleRange.total);
                    builder.header(CONTENT_LENGTH, singleRange.length);
                    streamer = new SingleStreamer(session, proxy, mediaRequest, -1, -1);
                } else {
                    // Allocate all range tickets before committing headers.
                    final var proxies = openDownload(session, download, mediaRequest.etag, mediaRequest.pinned,
                            ranges.stream().map(range -> new DownloadRange(range.start, range.length)).toList());
                    opened = proxies;
                    // Remove any Content-Type set by processGet (e.g. from portal.headerRegistry for
                    // *.grib2 files) before setting the multipart boundary type. Without this,
                    // Jersey throws HeaderValueException("Too many Content-Type header values") when
                    // processing the response, which means MultiStreamer.write() is never called and
                    // the session slot is permanently leaked.
                    builder.header(CONTENT_TYPE, null);
                    builder.header(CONTENT_TYPE, "multipart/byteranges; boundary=" + MULTIPART_BOUNDARY);
                    streamer = new MultiStreamer(session, proxies, mediaRequest, ranges);
                }
            }
            addCorsHeaders(session, request, builder);
            final var response = builder.entity(streamer).build();
            success = true;
            return response;
        } catch (final WebApplicationException w) {
            _log.warn("serveDataFile - {}", describe(w));
            throw _toBrowserError(request, w);
        } catch (final FileNotFoundException e) {
            _log.warn("serveDataFile", e);
            throw _toBrowserError(request, newException(e, 404, "Not Found: " + e.getMessage()));
        } catch (final EccmdException e) {
            _log.warn("serveDataFile", e);
            throw _toBrowserError(request, _mapEccmdException(e));
        } catch (final Throwable t) {
            _log.warn("serveDataFile", t);
            throw _toBrowserError(request, newException(t, 500, Format.getMessage(t)));
        } finally {
            if (!success && session != null) {
                cancelDownloads(session, opened);
                session.close(true);
            }
        }
    }

    /**
     * Open a proxy socket for reading the given file range. Throws a {@link WebApplicationException} with an
     * appropriate HTTP status code if the file or source is not available:
     * <ul>
     * <li>404 — file / DataTransfer not found</li>
     * <li>429 — download quota exceeded</li>
     * <li>503 — source temporarily unavailable or no transfer server reachable</li>
     * <li>500 — all other errors</li>
     * </ul>
     * This must be called <em>before</em> the HTTP response headers are committed so that the caller can still set the
     * correct status code.
     *
     * @param download
     *            the prepared download
     * @param mediaRequest
     *            the resolved file name / content-type descriptor
     * @param posn
     *            byte offset into the file (0 for start)
     * @param length
     *            number of bytes to read, or {@code -1} for the remainder of the file
     *
     * @return an open {@link ProxySocket} ready for reading
     *
     * @throws FileNotFoundException
     *             if the named file does not exist
     * @throws EccmdException
     *             for other retrieval failures (caller maps these via {@link #_mapEccmdException})
     * @throws IOException
     *             for low-level I/O errors
     */
    private static ProxySocket _openProxySocket(final UserSession session, final DownloadFile download,
            final MediaRequest mediaRequest, final long posn, final long length)
            throws FileNotFoundException, EccmdException, IOException {
        return openDownload(session, download, mediaRequest.etag, mediaRequest.pinned,
                List.of(new DownloadRange(posn, length))).getFirst();
    }

    static List<ProxySocket> openDownload(final UserSession session, final DownloadFile download, final String etag,
            final boolean storedOnly, final List<DownloadRange> ranges) throws EccmdException, IOException {
        final var proxies = download.opener().open(ranges, storedOnly);
        try {
            if (proxies.size() != ranges.size()) {
                throw new IOException("Unexpected number of download tickets");
            }
            for (final var proxy : proxies) {
                validateProxyVersion(proxy, etag);
            }
            return proxies;
        } catch (final IOException | RuntimeException e) {
            cancelDownloads(session, proxies);
            throw e;
        }
    }

    private static void cancelDownloads(final UserSession session, final List<ProxySocket> proxies) {
        if (!proxies.isEmpty()) {
            try {
                session.cancelDownloads(proxies);
            } catch (final Exception e) {
                _log.warn("Could not cancel download tickets", e);
            }
        }
    }

    static ProxySocket validateProxyVersion(final ProxySocket proxy, final String etag) {
        final var object = proxy.getObject(DataTransfer.class.getName());
        if (!(object instanceof final DataTransfer transfer)
                || !etag.equals(DataFileVersion.etag(transfer.getDataFile()))) {
            StreamPlugThread.closeQuietly(proxy);
            throw newException(412, "File version changed while opening the stream");
        }
        return proxy;
    }

    /**
     * Map an {@link EccmdException} to a {@link WebApplicationException} with the most appropriate HTTP status code.
     *
     * <ul>
     * <li>404 Not Found — file or DataTransfer not found, destination not found</li>
     * <li>429 Too Many Requests — download quota exceeded</li>
     * <li>503 Service Unavailable — source not yet retrieved, no transfer server available, mover or source
     * unavailable</li>
     * <li>403 Forbidden — operation not allowed</li>
     * <li>500 Internal Server Error — all other cases</li>
     * </ul>
     *
     * @param e
     *            the exception to map
     *
     * @return the corresponding {@link WebApplicationException}
     */
    private static WebApplicationException _mapEccmdException(final EccmdException e) {
        final var message = e.getMessage();
        if (message == null) {
            return newException(e, 500, "Internal retrieval error");
        }
        if (message.contains("File not found") || message.contains("Destination not found")
                || message.contains("DataTransfer not found")) {
            return newException(e, 404, "Not Found: " + message);
        }
        if (message.contains("Download quota exceeded")) {
            return newException(e, 429, "Too Many Requests: " + message);
        }
        if (message.equals("File version changed while opening the stream")) {
            return newException(e, 412, message);
        }
        if (message.contains("Not retrieved") || message.contains("not available")
                || message.contains("No TransferServer available")) {
            return newException(e, 503, "Service Unavailable: " + message);
        }
        if (message.contains("not allowed") || message.contains("Forbidden")) {
            return newException(e, 403, "Forbidden: " + message);
        }
        return newException(e, 500, message);
    }

    /**
     * Add CORS headers to the response when the user session is available and the request includes an Origin header.
     *
     * @param session
     *            the user session (may be null)
     * @param request
     *            the HTTP servlet request
     * @param builder
     *            the JAX-RS response builder to add headers to
     */
    private static void addCorsHeaders(final UserSession session, final HttpServletRequest request,
            final ResponseBuilder builder) {
        if (session == null || request.getHeader("Origin") == null) {
            return;
        }
        try {
            final var setup = session.getECtransSetup();
            if (setup == null) {
                return;
            }
            final var corsAllowOrigin = setup.getString(ECtransOptions.USER_PORTAL_CORS_ALLOW_ORIGIN);
            if (!corsAllowOrigin.isEmpty()) {
                builder.header("Access-Control-Allow-Origin", corsAllowOrigin)
                        .header("Access-Control-Allow-Methods", "GET, HEAD, OPTIONS")
                        .header("Access-Control-Allow-Headers", "Range, Content-Type, Authorization")
                        .header("Access-Control-Expose-Headers",
                                "Content-Range, Content-Length, Accept-Ranges, ETag, Last-Modified");
            }
        } catch (final Exception e) {
            _log.debug("CORS: could not read corsAllowOrigin for user: {}", e.getMessage());
        }
    }

    private UserSession getPortalSession(final HttpServletRequest request, final HttpServletResponse response) {
        final var cookies = request.getCookies();
        if (cookies == null) {
            _log.debug("No cookies found");
            return null;
        }
        for (final var cookie : cookies) {
            if (!"portal_session".equals(cookie.getName())) {
                continue;
            }
            final var token = cookie.getValue();
            final var cachedUser = MoverProvider.getUserForPortalSession(token);
            if (cachedUser == null) {
                _log.debug("No cachedUser found for token: " + token);
                clearPortalSessionCookie(response);
                break;
            }
            try {
                final var session = NativeAuthenticationProvider.getInstance().getUserSession(request.getRemoteAddr(),
                        cachedUser, MoverProvider.PORTAL_SESSION_PREFIX + token, "https", (Closeable) () -> {
                            try {
                                response.sendError(-1);
                            } catch (IOException ignored) {
                            }
                        });
                // Refresh the cookie only for non-open-access users (open-access does not use cookies).
                final var setup = session.getECtransSetup();
                if (setup == null || !"open-access".equals(session.getPortalService())) {
                    _log.debug("Refresh cookie");
                    setPortalSessionCookie(response, session.getToken());
                }
                final var portalUserAgent = request.getHeader("User-Agent");
                if (portalUserAgent != null && !portalUserAgent.isBlank()) {
                    session.setClientAgent(portalUserAgent);
                }
                _log.debug("Return sessionfor user: " + session.getUser());
                return session;
            } catch (final Throwable t) {
                _log.debug("Portal session cookie invalid", t);
                break;
            }
        }
        return null;
    }

    /**
     * Authenticates the user using HTTP Basic Authentication.
     *
     * @param authString
     *            the Authorization header
     * @param request
     *            the HTTP request
     * @param response
     *            the HTTP response
     *
     * @return the authenticated user session
     */
    private UserSession authenticateBasic(final String authString, final HttpServletRequest request,
            final HttpServletResponse response) {
        final String[] credentials = decodeBasicCredentials(authString);
        try {
            final var session = NativeAuthenticationProvider.getInstance().getUserSession(request.getRemoteAddr(),
                    credentials[0], credentials[1], "https", (Closeable) () -> response.sendError(-1));
            final var httpsUserAgent = request.getHeader("User-Agent");
            if (httpsUserAgent != null && !httpsUserAgent.isBlank()) {
                session.setClientAgent(httpsUserAgent);
            }
            // Successful authentication.
            // Issue/refresh the portal session cookie so browser requests do not
            // need to re-authenticate (especially important for TOTP users).
            // Skip open-access users: at millions of requests per hour from non-cookie
            // clients (curl, wget) issuing cookies would fill _portalSessions unboundedly.
            if (!"open-access".equals(session.getPortalService())) {
                setPortalSessionCookie(response, session.getToken());
            }
            // Log request headers if enabled.
            if (Cnf.at("HttpPlugin", "logHeadersAndUri", false)) {
                final var headerNames = request.getHeaderNames();
                while (headerNames.hasMoreElements()) {
                    final var key = headerNames.nextElement();
                    _log.debug("Request header: {} = [{}]", key, request.getHeader(key));
                }
            }
            return session;
        } catch (final Throwable t) {
            final var message = t.getMessage();
            // "Login failed" is a normal authentication failure.
            if (message != null && message.contains("Login failed")) {
                _log.debug("authenticateBasic: login failed for request from {}", request.getRemoteAddr());
            } else {
                _log.warn("authenticateBasic", t);
            }
            // Special error mappings.
            if (message != null) {
                if (message.contains("Maximum number of connections exceeded")) {
                    throw new WebApplicationException(
                            Response.status(429).type(MediaType.TEXT_PLAIN).entity("Too Many Requests").build());
                }
                if (message.contains("Upload quota exceeded") || message.contains("Download quota exceeded")) {

                    throw new WebApplicationException(Response.status(429).type(MediaType.TEXT_PLAIN)
                            .entity("Too Many Requests: " + message).build());
                }
                if (message.contains(" not allowed for ")) {
                    throw new WebApplicationException(
                            Response.status(403).type(MediaType.TEXT_PLAIN).entity("Forbidden").build());
                }
            }
            // Authentication failed.
            // Check whether this is a self-service user and redirect to the
            // registration page instead of returning 401.
            try {
                final var attemptedUser = credentials[0];
                final var profile = mover.getMasterInterface().getIncomingProfileNoAuth(attemptedUser);
                if (profile != null && "self-service".equals(profile.getIncomingUser().getPortalService())) {
                    final var registerUrl = request.getRequestURL().toString().replaceFirst("/ecpds/.*",
                            "/ecpds/register") + "?user=" + attemptedUser;
                    throw new WebApplicationException(Response.status(302).header("Location", registerUrl).build());
                }
            } catch (final WebApplicationException wae) {
                throw wae;
            } catch (final Exception ignored) {
                // Lookup failed — fall through to standard 401.
            }
            throw unauthorized();
        }
    }

    /**
     * Gets the user session.
     *
     * @param authString
     *            the auth string
     * @param request
     *            the request
     * @param response
     *            the response
     *
     * @return the user session
     */
    private UserSession getUserSession(final String authString, final HttpServletRequest request,
            final HttpServletResponse response) {
        UserSession session = getPortalSession(request, response);
        if (session != null) {
            return session;
        }
        // Existing portal session could not be restored.
        // If this is an open-access URL, transparently
        // recreate the anonymous session.
        if (isBrowserMode(request)) {
            final var uri = request.getRequestURI();
            final var prefix = request.getContextPath() + "/home/";
            if (uri.startsWith(prefix)) {
                var user = uri.substring(prefix.length());
                final var slash = user.indexOf('/');
                if (slash >= 0) {
                    user = user.substring(0, slash);
                }
                if (!user.isEmpty()) {
                    try {
                        final var profile = mover.getMasterInterface().getIncomingProfileNoAuth(user);
                        if (profile != null && "open-access".equals(profile.getIncomingUser().getPortalService())) {
                            return authenticateBasic(getBasicAuth(user + ":" + user), request, response);
                        }
                    } catch (final Exception e) {
                        _log.debug("Unable to determine whether '{}' is an open-access user for URI '{}'", user, uri,
                                e);
                    }
                }
            }
            throw new WebApplicationException(Response.seeOther(URI.create("/ecpds/login")).build());
        }
        return authenticateBasic(authString, request, response);
    }

    private WebApplicationException unauthorized() {
        return new WebApplicationException(Response.status(401).type(MediaType.TEXT_PLAIN).entity("Unauthorized")
                .header("WWW-Authenticate", "Basic realm=\"Data User Credentials\"").build());
    }

    /**
     * Decodes an HTTP Basic Authorization header.
     *
     * @param authString
     *            the Authorization header
     *
     * @return the decoded username/password pair
     *
     * @throws WebApplicationException
     *             if the header is missing or malformed
     */
    private String[] decodeBasicCredentials(final String authString) {
        if (authString == null || !authString.toLowerCase().startsWith("basic ")) {
            throw unauthorized();
        }
        try {
            final var encoded = authString.split("\\s+", 2)[1];
            final var decoded = new String(BASE64Coder.decode(encoded), StandardCharsets.UTF_8);
            final var credentials = decoded.split(":", 2);
            if (credentials.length != 2) {
                throw unauthorized();
            }
            return credentials;
        } catch (final IllegalArgumentException e) {
            throw unauthorized();
        }
    }

    /**
     * Set (or refresh) the portal session cookie on the HTTP response.
     *
     * @param response
     *            the HTTP response
     * @param token
     *            the session token
     */
    private static void setPortalSessionCookie(final HttpServletResponse response, final String token) {
        final var maxAge = (int) (MoverProvider._portalSessionTtlMs / 1000);
        response.addHeader("Set-Cookie", "portal_session=" + token + "; Path=/" + "; Max-Age=" + maxAge + "; HttpOnly"
                + "; Secure" + "; SameSite=Lax");
    }

    /**
     * Clear the portal session cookie on the HTTP response.
     *
     * @param response
     *            the HTTP response
     */
    private static void clearPortalSessionCookie(final HttpServletResponse response) {
        response.addHeader("Set-Cookie",
                "portal_session=; Path=/; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT; HttpOnly; Secure; SameSite=Lax");
    }

    /**
     * Set (or refresh) the portal client cookie on the HTTP response.
     *
     * @param response
     *            the HTTP response
     */
    private static void setPortalModeCookie(final HttpServletResponse response) {
        response.addHeader("Set-Cookie",
                "portal_client=browser; Path=/; Max-Age=31536000; HttpOnly; Secure; SameSite=Lax");
    }

    /**
     * Determines whether the request originates from a browser client.
     *
     * @param request
     *            the HTTP request
     *
     * @return {@code true} if the browser mode cookie is present, otherwise {@code false}
     */
    private static boolean isBrowserMode(final HttpServletRequest request) {
        final Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return false;
        }
        for (final Cookie cookie : cookies) {
            if ("portal_client".equals(cookie.getName()) && "browser".equals(cookie.getValue())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Rewrites a {@link WebApplicationException} to return a styled HTML error page when the request originates from a
     * browser (detected via {@link #isBrowserMode}). For non-browser clients the original exception is returned
     * unchanged so plain-text responses continue to work for {@code curl}, {@code wget}, and programmatic callers.
     *
     * @param request
     *            the originating HTTP request
     * @param w
     *            the exception whose status and entity message will be preserved
     *
     * @return an exception whose response carries {@code text/html} content for browsers, or {@code w} unchanged for
     *         other clients
     */
    private static WebApplicationException _toBrowserError(final HttpServletRequest request,
            final WebApplicationException w) {
        if (!isBrowserMode(request)) {
            return w;
        }
        final var resp = w.getResponse();
        final int status = resp.getStatus();
        final var entity = resp.getEntity();
        final var message = entity instanceof String s ? s
                : w.getMessage() != null ? w.getMessage() : "Unexpected error";
        return new WebApplicationException(w, Response.status(status).type(MediaType.TEXT_HTML)
                .entity(_buildBrowserErrorPage(status, message)).build());
    }

    /**
     * Builds a self-contained Bootstrap HTML error page that matches the portal look-and-feel. The page title, icon,
     * and status badge adapt to the HTTP status code.
     *
     * @param status
     *            the HTTP status code (e.g. 404, 503)
     * @param message
     *            the human-readable error detail
     *
     * @return a complete {@code <!DOCTYPE html>} string ready to send as a {@code text/html} response body
     */
    private static String _buildBrowserErrorPage(final int status, final String message) {
        final var color = System.getProperty("mover.color", "#000000");
        final var footer = System.getProperty("mover.footer",
                "Powered by <a href=\"https://github.com/ecmwf/open-ecpds\" target=\"_blank\">OpenECPDS</a>");
        final String icon;
        final String title;
        if (status == 404) {
            icon = "bi-file-earmark-x";
            title = "File Not Found";
        } else if (status == 503) {
            icon = "bi-hourglass-split";
            title = "File Temporarily Unavailable";
        } else if (status == 403) {
            icon = "bi-shield-lock";
            title = "Access Denied";
        } else if (status == 429) {
            icon = "bi-speedometer2";
            title = "Too Many Requests";
        } else if (status == 401) {
            icon = "bi-person-lock";
            title = "Unauthorised";
        } else {
            icon = "bi-exclamation-triangle";
            title = "Error";
        }
        // Escape message for safe HTML embedding
        final var safeMessage = message.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        return """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                  <meta charset="utf-8">
                  <meta name="viewport" content="width=device-width, initial-scale=1">
                  <script>(function(){var t=localStorage.getItem('ecpds-theme');if(t)document.documentElement.setAttribute('data-bs-theme',t);}());</script>
                  <title>%s</title>
                  <link rel="icon" type="image/x-icon" href="/favicon.ico">
                  <link rel="stylesheet" href="/bootstrap/css/bootstrap.min.css">
                  <link rel="stylesheet" href="/bootstrap-icons/bootstrap-icons.min.css">
                  <style>
                    body { padding-top: 68px; padding-bottom: 44px; min-height: 100vh; }
                    .topheader { position:fixed; z-index:1030; top:0; left:0; width:100%%; box-shadow:0 2px 8px rgba(0,0,0,.30); }
                    .bottomfooter { position:fixed; z-index:1030; bottom:0; left:0; width:100%%; }
                    .footer_simple_title { font-size:.78rem; color:rgba(255,255,255,.85); }
                    .footer_simple_title a { color:#fff; text-decoration:none; font-weight:600; }
                    .error-icon { font-size:3.5rem; opacity:.75; }
                  </style>
                </head>
                <body>
                  <!-- header -->
                  <nav id="topheader" class="topheader navbar py-0" style="background-color:%s;">
                    <div class="container-fluid px-3 py-1 d-flex align-items-center gap-2">
                      <a class="navbar-brand p-0 me-0 flex-shrink-0" href="/">
                        <img src="/images/logo.production.png" alt="OpenECPDS" width="140" height="24" style="display:block;">
                      </a>
                    </div>
                  </nav>
                  <!-- content -->
                  <div class="container py-5">
                    <div class="row justify-content-center">
                      <div class="col-12 col-sm-10 col-md-8 col-lg-6">
                        <div class="card shadow-sm border-0">
                          <div class="card-body text-center p-5">
                            <div class="error-icon text-danger mb-3"><i class="bi %s"></i></div>
                            <h4 class="mb-2">%s</h4>
                            <p class="text-muted small mb-3"><span class="badge bg-secondary me-1">HTTP %d</span></p>
                            <p class="text-muted" style="word-break:break-word;">%s</p>
                            <a href="javascript:history.back()" class="btn btn-outline-secondary btn-sm mt-2">
                              <i class="bi bi-arrow-left me-1"></i>Go back
                            </a>
                          </div>
                        </div>
                      </div>
                    </div>
                  </div>
                  <!-- footer -->
                  <div id="bottomfooter" class="bottomfooter d-flex align-items-center px-3 py-1 text-white"
                       style="background-color:%s;">
                    <div class="footer_simple_title">%s</div>
                  </div>
                  <script src="/bootstrap/js/bootstrap.bundle.min.js"></script>
                </body>
                </html>
                """
                .formatted(title, color, icon, title, status, safeMessage, color, footer);
    }

    /**
     * Get the basic authentication.
     *
     * @param authString
     *            the credentials for user portal
     *
     * @return the string as returned by the client
     */
    private static String getBasicAuth(final String authString) {
        return new StringBuilder("Basic ").append(BASE64Coder.encode(authString.getBytes())).toString();
    }

    /**
     * _new exception.
     *
     * @param status
     *            the status
     * @param message
     *            the message
     *
     * @return the web application exception
     */
    private static WebApplicationException newException(final int status, final String message) {
        return newException(new Exception(status + ": " + message), status, message);
    }

    /**
     * _new exception.
     *
     * @param t
     *            the t
     * @param status
     *            the status
     * @param message
     *            the message
     *
     * @return the web application exception
     */
    private static WebApplicationException newException(final Throwable t, final int status, final String message) {
        return new WebApplicationException(t,
                Response.status(status).type(MediaType.TEXT_PLAIN).entity(message).build());
    }

    /**
     * Check if the control channel is secured. Should NOT be the http protocol as it is insecure.
     *
     * @param ui
     *            the ui
     */
    private static void checkIsControlChannel(final UriInfo ui) {
        if (Cnf.at("HttpPlugin", "checkControlChannelIsSecure", false)
                && "http".equalsIgnoreCase(ui.getBaseUri().getScheme())) {
            throw newException(403, "Forbidden: SSL required");
        }
        // Log URI if asked to do so?
        if (Cnf.at("HttpPlugin", "logHeadersAndUri", false)) {
            _log.debug("Request URI: {}", ui.getRequestUri());
        }
    }

    /**
     * _check parameter.
     *
     * @param name
     *            the name
     * @param value
     *            the value
     */
    private static void checkParameter(final String name, final String value) {
        if (value == null || value.trim().isEmpty()) {
            throw newException(400, "Bad Request: Missing parameter '" + name + "'");
        }
    }

    /**
     * _check parameter.
     *
     * @param name
     *            the name
     * @param value
     *            the value
     */
    private static void checkParameter(final String name, final Object value) {
        if (value == null) {
            throw newException(400, "Bad Request: Missing parameter '" + name + "'");
        }
    }

    /**
     * The Class RESTMessage.
     */
    private static final class RESTMessage {
        /** The _message. */
        private final Map<String, Object> message = new HashMap<>();

        /**
         * Gets the error message.
         *
         * @param t
         *            the t
         *
         * @return the error message
         */
        static RESTMessage getErrorMessage(final Throwable t) {
            return getErrorMessage(Format.getMessage(t));
        }

        /**
         * Gets the error message.
         *
         * @param error
         *            the error
         *
         * @return the error message
         */
        static RESTMessage getErrorMessage(final String error) {
            final var message = new RESTMessage();
            message.put("success", "no");
            message.put("error", error);
            return message;
        }

        /**
         * Gets the success message.
         *
         * @return the success message
         */
        static RESTMessage getSuccessMessage() {
            final var message = new RESTMessage();
            message.put("success", "yes");
            return message;
        }

        /**
         * Puts the.
         *
         * @param key
         *            the key
         * @param value
         *            the value
         */
        void put(final String key, final Object value) {
            message.put(key, value);
        }

        /**
         * Gets the response.
         *
         * @return the response
         */
        Response getResponse() {
            return Response.ok().entity(message).build();
        }
    }

    /**
     * Gets the ranges.
     *
     * @param rangeHeader
     *            the range header
     * @param full
     *            the full
     * @param fileName
     *            the file name
     * @param fileSize
     *            the file size
     * @param request
     *            the request
     *
     * @return the ranges
     */
    private static List<Range> getRanges(final String rangeHeader, final Range full, final String fileName,
            final long fileSize, final HttpServletRequest request, final long maxRanges) {
        // The full Range represents the complete file.
        final List<Range> ranges = new ArrayList<>();
        // Remove all spaces/tab from the range header
        final var range = rangeHeader.replaceAll("\\s", "").toLowerCase();
        // Range header should match format "bytes=n-n,n-n,n-n..."
        if (!range.matches("^bytes=\\d*-\\d*(,\\d*-\\d*)*$")) {
            throw newException(416, "Range Not Satisfiable: Bad range format (" + rangeHeader + ")");
        }
        final var ifRange = request.getHeader(IF_RANGE);
        if (ifRange != null && !ifRange.equals(fileName)) {
            try {
                final var ifRangeTime = request.getDateHeader(IF_RANGE); // Throws IAE if invalid.
                if (ifRangeTime != -1) {
                    ranges.add(full);
                }
            } catch (final IllegalArgumentException ignore) {
                ranges.add(full);
            }
        }
        // If any valid If-Range header, then process each part of byte range
        if (ranges.isEmpty()) {
            final var parts = new StringTokenizer(range.substring(6), ",");
            while (parts.hasMoreTokens()) {
                final var part = parts.nextToken();
                // Assuming a file with length of 100, the following examples returns bytes at:
                // 50-80 (50 to 80), 40- (40 to length=100), -20 (length-20=80 to length=100).
                var start = Range.sublong(part, 0, part.indexOf("-"));
                var end = Range.sublong(part, part.indexOf("-") + 1, part.length());
                if (start == -1) {
                    start = fileSize - end;
                    end = fileSize - 1;
                } else if (end == -1 || end > fileSize - 1) {
                    end = fileSize - 1;
                }
                // Check if Range is syntactically valid. If not, then return 416.
                if (start > end) {
                    throw newException(416, "Range Not Satisfiable: Syntactically invalid (" + part + ")");
                }
                // Add range.
                ranges.add(new Range(start, end, fileSize));
                if (ranges.size() > 1 && ranges.size() > maxRanges) {
                    throw newException(429, "Too Many Requests: Max ranges allowed exceeded (" + ranges.size() + ")");
                }
            }
        }
        return ranges;
    }

    /**
     * The Class SingleStreamer.
     */
    private static final class SingleStreamer implements StreamingOutput {

        /** The session. */
        private final UserSession session;

        /** Pre-opened proxy socket (obtained before the response was committed). */
        private final ProxySocket proxy;

        /** The media request. */
        private final MediaRequest mediaRequest;

        /** The start time (for event recording); -1 means record a single-range event. */
        private final long startTime;

        /** The full length (for event recording); -1 means single-range, 0 means no event. */
        private final long fullLength;

        /**
         * Instantiates a new single streamer with a pre-opened proxy socket.
         *
         * @param session
         *            the session
         * @param proxy
         *            the already-opened proxy socket
         * @param mediaRequest
         *            the media request
         * @param startTime
         *            start time for transfer-rate event recording, or {@code -1}
         * @param fullLength
         *            total bytes being sent (for event recording), or {@code -1} for single-range, or {@code 0} for no
         *            event
         */
        public SingleStreamer(final UserSession session, final ProxySocket proxy, final MediaRequest mediaRequest,
                final long startTime, final long fullLength) {
            this.session = session;
            this.proxy = proxy;
            this.mediaRequest = mediaRequest;
            this.startTime = startTime;
            this.fullLength = fullLength;
        }

        /**
         * Write.
         *
         * @param out
         *            the out
         *
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         *
         * @throws WebApplicationException
         *             the web application exception
         */
        @Override
        public void write(final OutputStream out) throws IOException, WebApplicationException {
            var completed = false;
            try {
                _copyFromProxy(out, session, proxy, mediaRequest, startTime, fullLength);
                completed = true;
            } catch (final EofException e) {
                _log.debug("Download client disconnected: user={}, remote={}, reason={}", session.getUser(),
                        mediaRequest.remoteAddr, e.getMessage());
            } catch (final IOException e) {
                throw new WebApplicationException(e, Response.status(Response.Status.SERVICE_UNAVAILABLE)
                        .entity("File temporarily unavailable: " + e.getMessage()).type(MediaType.TEXT_PLAIN).build());
            } finally {
                if (!completed) {
                    cancelDownloads(session, List.of(proxy));
                }
                session.close(true);
            }
        }
    }

    /**
     * The Class MultiStreamer.
     */
    private static final class MultiStreamer implements StreamingOutput {

        /** The session. */
        private final UserSession session;

        /** Pre-opened proxy sockets, one per range, in order. */
        private final List<ProxySocket> proxies;

        /** The media request. */
        private final MediaRequest mediaRequest;

        /** The ranges. */
        private final List<Range> ranges;

        /**
         * Instantiates a new multi streamer with pre-opened proxy sockets.
         *
         * @param session
         *            the session
         * @param proxies
         *            the pre-opened proxy sockets, one per entry in {@code ranges}
         * @param mediaRequest
         *            the media request
         * @param ranges
         *            the byte ranges to serve
         */
        public MultiStreamer(final UserSession session, final List<ProxySocket> proxies,
                final MediaRequest mediaRequest, final List<Range> ranges) {
            this.session = session;
            this.proxies = proxies;
            this.mediaRequest = mediaRequest;
            this.ranges = ranges;
        }

        /**
         * Write.
         *
         * @param out
         *            the out
         *
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         *
         * @throws WebApplicationException
         *             the web application exception
         */
        @Override
        public void write(final OutputStream out) throws IOException, WebApplicationException {
            var next = 0;
            var completed = false;
            var aggregate = false;
            var startTime = 0L;
            ProxySocket lastProxy = null;
            final long[] bytes = { 0 };
            final var countingOutput = new FilterOutputStream(out) {
                @Override
                public void write(final byte[] buffer, final int offset, final int length) throws IOException {
                    out.write(buffer, offset, length);
                    bytes[0] += length;
                }

                @Override
                public void write(final int value) throws IOException {
                    out.write(value);
                    bytes[0]++;
                }
            };
            try {
                final var setup = session.getECtransSetup();
                final boolean triggerEvent;
                final boolean triggerLastRangeOnly;
                if (setup != null) {
                    triggerEvent = setup.getBoolean(ECtransOptions.USER_PORTAL_TRIGGER_EVENT);
                    triggerLastRangeOnly = setup.getBoolean(ECtransOptions.USER_PORTAL_TRIGGER_LAST_RANGE_ONLY);
                } else {
                    triggerEvent = true;
                    triggerLastRangeOnly = true;
                }
                aggregate = triggerEvent && triggerLastRangeOnly;
                startTime = System.currentTimeMillis();
                final var rangesCount = ranges.size();
                // Copy multipart range
                for (var i = 0; i < rangesCount; i++) {
                    final var range = ranges.get(i);
                    // Print the MIME multipart header for this part
                    println(out, "");
                    println(out, "--" + MULTIPART_BOUNDARY);
                    println(out, "Content-Type: " + mediaRequest.contentType);
                    println(out, "Content-Range: bytes " + range.start + "-" + range.end + "/" + range.total);
                    println(out, "");
                    // Stream the content from the pre-opened proxy socket
                    lastProxy = proxies.get(i);
                    _copyFromProxy(aggregate ? countingOutput : out, session, lastProxy, mediaRequest, startTime,
                            triggerEvent && !aggregate ? -1 : 0);
                    next = i + 1;
                }
                // End with multipart boundary.
                println(out, "");
                println(out, "--" + MULTIPART_BOUNDARY + "--");
                completed = true;
            } catch (final EofException e) {
                _log.debug("Download client disconnected: user={}, remote={}, reason={}", session.getUser(),
                        mediaRequest.remoteAddr, e.getMessage());
            } catch (final IOException e) {
                throw new WebApplicationException(e, Response.status(Response.Status.SERVICE_UNAVAILABLE)
                        .entity("File temporarily unavailable: " + e.getMessage()).type(MediaType.TEXT_PLAIN).build());
            } finally {
                try {
                    if (aggregate && lastProxy != null && (completed || bytes[0] > 0)) {
                        final var event = new ProxyEvent(lastProxy);
                        event.setProtocol("https");
                        event.setLocalHost(mover.getRoot());
                        event.setRemoteHost(mediaRequest.remoteAddr);
                        event.setUserType(ProxyEvent.UserType.DATA_USER);
                        event.setUserName(session.getUser());
                        event.setStartTime(startTime);
                        event.setDuration(System.currentTimeMillis() - startTime);
                        event.setSent(bytes[0]);
                        session.recordDownloadEvent(lastProxy, event, completed);
                    }
                } catch (final Exception e) {
                    _log.warn("Could not record multipart download event", e);
                } finally {
                    cancelDownloads(session, proxies.subList(next, proxies.size()));
                    session.close(true);
                }
            }
        }

        /**
         * Println.
         *
         * @param out
         *            the out
         * @param string
         *            the string
         *
         * @throws IOException
         *             Signals that an I/O exception has occurred.
         */
        private static void println(final OutputStream out, final String string) throws IOException {
            out.write((string + "\r\n").getBytes(StandardCharsets.UTF_8));
        }
    }

    /**
     * The Class Range.
     */
    private static final class Range {

        /** The start. */
        final long start;

        /** The end. */
        final long end;

        /** The length. */
        final long length;

        /** The total. */
        final long total;

        /**
         * Construct a byte range.
         *
         * @param start
         *            Start of the byte range.
         * @param end
         *            End of the byte range.
         * @param total
         *            Total length of the byte source.
         */
        Range(final long start, final long end, final long total) {
            this.start = start;
            this.end = end;
            this.length = end - start + 1;
            this.total = total;
        }

        /**
         * Sublong.
         *
         * @param value
         *            the value
         * @param beginIndex
         *            the begin index
         * @param endIndex
         *            the end index
         *
         * @return the long
         */
        static long sublong(final String value, final int beginIndex, final int endIndex) {
            final var substring = value.substring(beginIndex, endIndex);
            return substring.length() > 0 ? Long.parseLong(substring) : -1;
        }
    }

    /**
     * Copy data from a pre-opened {@link ProxySocket} to the HTTP response output stream.
     *
     * <p>
     * If {@code fullLength} is {@code -1} a single-range transfer event is recorded. If {@code fullLength} is {@code 0}
     * no event is recorded. If {@code fullLength > 0} a multi-range event with the provided start time and cumulative
     * length is recorded.
     * </p>
     *
     * @param out
     *            the HTTP response output stream
     * @param session
     *            the authenticated user session
     * @param proxy
     *            the already-opened proxy socket (obtained before response headers were committed)
     * @param mediaRequest
     *            the resolved file descriptor
     * @param startTime
     *            epoch-ms start of the overall multi-range transfer (used when {@code fullLength > 0})
     * @param fullLength
     *            cumulative bytes for event recording: {@code -1} single range, {@code 0} no event, {@code >0} last
     *            part of multi-range
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     *
     * @throws WebApplicationException
     *             the web application exception
     */
    private static void _copyFromProxy(final OutputStream out, final UserSession session, final ProxySocket proxy,
            final MediaRequest mediaRequest, final long startTime, final long fullLength)
            throws IOException, WebApplicationException {
        final long[] written = { 0 };
        final var countingOutput = new FilterOutputStream(out) {
            @Override
            public void write(final byte[] buffer, final int offset, final int length) throws IOException {
                out.write(buffer, offset, length);
                written[0] += length;
            }

            @Override
            public void write(final int value) throws IOException {
                out.write(value);
                written[0]++;
            }
        };
        final InputStream in = new MonitoredInputStream(proxy.getDataInputStream()) {
            {
                // Count this as an active download stream for the session monitor.
                session.startStreamOut();
            }

            @Override
            public int read(final byte[] b, final int off, final int len) throws IOException {
                final var r = super.read(b, off, len);
                // Update bytes-out incrementally so the session monitor reflects
                // progress even if the transfer stalls before close() is called.
                if (r > 0) {
                    session.addBytesOut(r);
                }
                return r;
            }

            @Override
            public void close() throws IOException {
                try {
                    super.close();
                } finally {
                    // Record transfer-rate event if required
                    if (fullLength != 0) {
                        final var event = new ProxyEvent(proxy);
                        event.setProtocol("https");
                        event.setLocalHost(mover.getRoot());
                        event.setRemoteHost(mediaRequest.remoteAddr);
                        event.setUserType(ProxyEvent.UserType.DATA_USER);
                        event.setUserName(session.getUser());
                        if (fullLength > 0) {
                            // Last range of a multi-part request
                            event.setDuration(System.currentTimeMillis() - startTime);
                            event.setStartTime(startTime);
                            event.setSent(fullLength);
                        } else {
                            // Single-range or full-file transfer
                            event.setDuration(getDuration());
                            event.setStartTime(getStartTime());
                            event.setSent(written[0]);
                        }
                    }
                    try {
                        try {
                            session.check(proxy);
                        } catch (final EccmdException e) {
                            throw newException(e, 500, e.getMessage());
                        }
                    } finally {
                        session.endStreamOut();
                    }
                }
            }
        };
        try (in) {
            StreamPlugThread.copy(countingOutput, in, StreamPlugThread.DEFAULT_BUFF_SIZE);
            countingOutput.flush();
        }
    }

    /**
     * Builds a human-readable description of a {@link WebApplicationException}, including the HTTP status code,
     * headers, exception message, and root cause.
     * <p>
     * This method is useful for logging, since the default {@code toString()} of {@link WebApplicationException}
     * typically only shows the class name without any of the associated HTTP response details.
     *
     * @param ex
     *            the {@link WebApplicationException} to describe, may be {@code null}
     *
     * @return a string with status, headers, entity type/value, message, and cause; or
     *         {@code "null WebApplicationException"} if {@code ex} is null.
     */
    private static String describe(final WebApplicationException ex) {
        if (ex == null) {
            return "null WebApplicationException";
        }
        final var r = ex.getResponse();
        if (r == null) {
            return "WebApplicationException with no Response: " + ex.toString();
        }
        final var sb = new StringBuilder();
        sb.append("WebApplicationException: status=").append(r.getStatus());
        // Headers (metadata)
        final var headers = r.getMetadata();
        if (headers != null && !headers.isEmpty()) {
            final var hdrs = headers.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue())
                    .collect(Collectors.joining(", "));
            sb.append(", headers={").append(hdrs).append("}");
        }
        // Exception message if any
        if (ex.getMessage() != null && !ex.getMessage().isBlank()) {
            sb.append(", message=").append(ex.getMessage());
        }
        // Root cause if any
        if (ex.getCause() != null) {
            sb.append(", cause=").append(ex.getCause().toString());
        }
        return sb.toString();
    }

    /**
     * Accepts.
     *
     * @param acceptHeader
     *            the accept header
     * @param toAccept
     *            the to accept
     *
     * @return true, if successful
     */
    private static boolean accepts(final String acceptHeader, final String toAccept) {
        final var acceptValues = acceptHeader.split("\\s*(,|;)\\s*");
        Arrays.sort(acceptValues);
        return Arrays.binarySearch(acceptValues, toAccept) > -1
                || Arrays.binarySearch(acceptValues, toAccept.replaceAll("/.*$", "/*")) > -1
                || Arrays.binarySearch(acceptValues, "*/*") > -1;
    }
}