// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.master.plugin.http.spring;

import java.io.EOFException;
import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.nio.charset.StandardCharsets;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.LogManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import ecmwf.common.database.GribSnapshotStore;
import ecmwf.common.technical.Cnf;
import ecmwf.common.technical.ProxyEvent;
import ecmwf.common.technical.ProxySocket;
import ecmwf.ecpds.master.DataAccessInterface;
import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.home.transfer.DataTransferHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.DataTransfer;
import ecmwf.ecpds.master.plugin.http.model.users.User;

@Controller
public final class DestinationGribIndexController {
    private static final org.apache.logging.log4j.Logger LOG = LogManager
            .getLogger(DestinationGribIndexController.class);
    static final int PREVIEW_LIMIT = 64 * 1024;
    private final MessageSource messages;
    private final Backend backend;

    interface Backend {
        String owner(String transfer) throws Exception;

        DataTransfer transfer(String transfer) throws Exception;

        DataAccessInterface access() throws Exception;
    }

    @Autowired
    public DestinationGribIndexController(final MessageSource messages) {
        this(messages, new Backend() {
            public String owner(final String transfer) throws Exception {
                return DataTransferHome.findDestinationByPrimaryKeyUncached(transfer);
            }

            public DataTransfer transfer(final String transfer) throws Exception {
                return DataTransferHome.findByPrimaryKey(transfer);
            }

            public DataAccessInterface access() throws Exception {
                return MasterManager.getDI();
            }
        });
    }

    DestinationGribIndexController(final MessageSource messages, final Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    static boolean matches(final DataTransfer transfer, final GribSnapshotStore.Generation snapshot) {
        try {
            return snapshot != null && snapshot.owner() != null
                    && Long.parseLong(transfer.getId()) == snapshot.owner().transfer()
                    && transfer.getDataFileId() == snapshot.owner().file()
                    && Objects.equals(transfer.getDestinationName(), snapshot.owner().destination())
                    && Objects.equals(transfer.getTarget(), snapshot.target()) && snapshot.id() != null
                    && snapshot.id().matches("[0-9a-f]{32}") && snapshot.indexSize() >= 0;
        } catch (final RuntimeException failure) {
            return false;
        }
    }

    static String button(final DataTransfer transfer, final GribSnapshotStore.Generation snapshot,
            final String contextPath) {
        return "<button type=\"button\" class=\"btn btn-sm btn-link text-secondary p-1 ms-1 ecpds-grib-index\""
                + " title=\"Published GRIB index\" aria-label=\"View or download GRIB index\" data-context=\""
                + DestinationTransferRows.escapeHtml(contextPath) + "\" data-destination=\""
                + DestinationTransferRows.escapeHtml(transfer.getDestinationName()) + "\" data-transfer=\""
                + DestinationTransferRows.escapeHtml(transfer.getId()) + "\" data-generation=\"" + snapshot.id()
                + "\" data-name=\"" + DestinationTransferRows.escapeHtml(transfer.getTarget())
                + "\"><i class=\"bi bi-file-earmark-text\" aria-hidden=\"true\"></i></button>";
    }

    @GetMapping("/transfer/destination/operations/{destination}/index/{transfer}/{generation}/{action}")
    public void index(@PathVariable("destination") final String destination, @PathVariable("transfer") final String id,
            @PathVariable("generation") final String generation, @PathVariable("action") final String action,
            final HttpServletRequest request, final HttpServletResponse response) throws IOException {
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        if (!id.matches("[0-9]+") || !generation.matches("[0-9a-f]{32}")
                || !("preview".equals(action) || "download".equals(action))) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        try {
            final var auth = MonitorAuthorization.check(request, response,
                    "/transfer/destination/operations/" + destination + "/download/" + id);
            if (auth != MonitorAuthorization.Result.ALLOWED) {
                response.setStatus(
                        auth == MonitorAuthorization.Result.LOGIN || auth == MonitorAuthorization.Result.UNAUTHORIZED
                                ? HttpServletResponse.SC_UNAUTHORIZED : HttpServletResponse.SC_FORBIDDEN);
                return;
            }
            if (!DestinationSelectionController.canRead(destination, request, messages)
                    || !destination.equals(backend.owner(id))) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                return;
            }
            final var transfer = backend.transfer(id);
            if (transfer == null || !destination.equals(transfer.getDestinationName())
                    || !DestinationTransferRows.canInspect(transfer, request, messages)) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                return;
            }
            final var access = backend.access();
            final var snapshots = access.getLatestGribSnapshots(List.of(Long.parseLong(id)));
            final var snapshot = snapshots.stream().filter(s -> generation.equals(s.id()) && matches(transfer, s))
                    .findFirst().orElse(null);
            if (snapshot == null) {
                response.setStatus(HttpServletResponse.SC_NOT_FOUND);
                return;
            }
            final boolean preview = "preview".equals(action);
            final long length = preview ? Math.min(PREVIEW_LIMIT, snapshot.indexSize()) : snapshot.indexSize();
            response.setContentType("text/plain; charset=UTF-8");
            response.setHeader("X-Index-Truncated", Boolean.toString(length < snapshot.indexSize()));
            if (!preview) {
                response.setHeader(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(transfer.getTarget() + ".index", StandardCharsets.UTF_8).build().toString());
                response.setContentLengthLong(length);
            }
            stream(access, snapshot, length, request, response);
        } catch (final Exception failure) {
            LOG.warn("Unable to read GRIB index for transfer {} at destination {}", id, destination, failure);
            if (!response.isCommitted()) {
                response.resetBuffer();
                response.setHeader(HttpHeaders.CONTENT_DISPOSITION, null);
                response.setHeader(HttpHeaders.CONTENT_LENGTH, null);
                response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE, "Unable to read GRIB index.");
            }
        }
    }

    private static void stream(final DataAccessInterface access, final GribSnapshotStore.Generation snapshot,
            final long length, final HttpServletRequest request, final HttpServletResponse response) throws Exception {
        final long started = System.currentTimeMillis();
        final long startedNanos = System.nanoTime();
        final long rate = access.getGribSnapshotRate(snapshot.owner().destination());
        long sent = 0;
        boolean success = false;
        ProxySocket socket = null;
        try {
            socket = access.openGribSnapshot(snapshot.id(), true, 0, length);
            if (socket == null)
                throw new IOException("GRIB index storage unavailable");
            try (var input = socket.getDataInputStream()) {
                final var output = response.getOutputStream();
                final var buffer = new byte[32 * 1024];
                while (sent < length) {
                    final int n = input.read(buffer, 0, (int) Math.min(buffer.length, length - sent));
                    if (n < 0)
                        throw new EOFException("Incomplete GRIB index");
                    if (n == 0)
                        continue;
                    if (rate > 0) {
                        final long due = (long) Math.min(Long.MAX_VALUE, ((double) sent + n) / rate * 1_000_000_000d);
                        final long delay = due - (System.nanoTime() - startedNanos);
                        if (delay > 0) {
                            try {
                                Thread.sleep(delay / 1_000_000, (int) (delay % 1_000_000));
                            } catch (final InterruptedException failure) {
                                Thread.currentThread().interrupt();
                                throw new IOException("GRIB index download interrupted", failure);
                            }
                        }
                    }
                    output.write(buffer, 0, n);
                    sent += n;
                }
            }
            access.check(socket);
            success = true;
        } finally {
            try {
                if (socket != null) {
                    if (!success) {
                        try {
                            access.cancelDownloadProxies(List.of(socket));
                        } catch (final Exception failure) {
                            LOG.warn("Cannot cancel GRIB index ticket", failure);
                        }
                    }
                    socket.close();
                }
            } finally {
                if (sent > 0) {
                    final var eventSocket = new ProxySocket("grib-snapshot", 0);
                    final var event = new ProxyEvent(eventSocket);
                    event.setUserType(ProxyEvent.UserType.WEB_USER);
                    event.setUserName(((User) request.getSession().getAttribute(User.SESSION_KEY)).getUid());
                    event.setProtocol(request.getScheme());
                    event.setLocalHost(Cnf.at("Login", "hostName"));
                    event.setRemoteHost(request.getRemoteAddr());
                    event.setStartTime(started);
                    event.setDuration(System.currentTimeMillis() - started);
                    event.setSent(sent);
                    eventSocket.addObject(GribSnapshotStore.Generation.class.getName(), snapshot);
                    eventSocket.addObject(ProxyEvent.INSPECTION, Boolean.TRUE);
                    access.recordGribSnapshotDownload(snapshot.id(), eventSocket, success);
                }
            }
        }
    }
}
