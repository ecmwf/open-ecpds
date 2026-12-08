// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.master.plugin.http.spring;

import java.io.IOException;
import java.util.Date;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.LogManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import ecmwf.common.technical.Cnf;
import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.home.transfer.DataTransferHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.Status;
import ecmwf.ecpds.master.plugin.http.model.transfer.DataTransfer;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.mover.service.MonitorInspection;

@Controller
public final class DestinationInspectionController {
    private static final org.apache.logging.log4j.Logger LOG = LogManager
            .getLogger(DestinationInspectionController.class);
    private final MessageSource messages;
    private final Backend backend;

    interface Backend {
        String owner(String transfer) throws Exception;

        DataTransfer transfer(String transfer) throws Exception;

        ecmwf.ecpds.master.DataAccessInterface access() throws Exception;
    }

    @Autowired
    public DestinationInspectionController(final MessageSource messages) {
        this(messages, new Backend() {
            public String owner(final String transfer) throws Exception {
                return DataTransferHome.findDestinationByPrimaryKeyUncached(transfer);
            }

            public DataTransfer transfer(final String transfer) throws Exception {
                return DataTransferHome.findByPrimaryKey(transfer);
            }

            public ecmwf.ecpds.master.DataAccessInterface access() throws Exception {
                return MasterManager.getDI();
            }
        });
    }

    DestinationInspectionController(final MessageSource messages, final Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    @GetMapping("/transfer/destination/operations/{destination}/inspect/{transfer}/{scanner}")
    public void inspect(@PathVariable("destination") final String destination,
            @PathVariable("transfer") final String transfer, @PathVariable("scanner") final String scanner,
            @RequestParam(value = "from", required = false) final String from,
            @RequestParam(value = "count", required = false) final String count, final HttpServletRequest request,
            final HttpServletResponse response) throws IOException {
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        final MonitorAuthorization.Result auth;
        try {
            auth = MonitorAuthorization.check(request, response,
                    "/transfer/destination/operations/" + destination + "/download/" + transfer);
        } catch (final Exception failure) {
            LOG.warn("Unable to authorize inspection", failure);
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        if (auth != MonitorAuthorization.Result.ALLOWED) {
            response.setStatus(
                    auth == MonitorAuthorization.Result.LOGIN || auth == MonitorAuthorization.Result.UNAUTHORIZED
                            ? HttpServletResponse.SC_UNAUTHORIZED : HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        try {
            if (!DestinationSelectionController.canRead(destination, request, messages)) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                return;
            }
        } catch (final Exception failure) {
            LOG.warn("Unable to authorize destination inspection", failure);
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        if (!MonitorInspection.supports(scanner)) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        final long first;
        final int pageSize;
        try {
            first = from == null ? 1 : Long.parseLong(from);
            pageSize = count == null ? 25 : Integer.parseInt(count);
            if (first < 1 || pageSize < 1 || pageSize > 1000)
                throw new NumberFormatException();
        } catch (final NumberFormatException failure) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        try {
            if (!destination.equals(backend.owner(transfer))) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                return;
            }
            final var item = backend.transfer(transfer);
            if (item == null || !destination.equals(item.getDestinationName()) || item.getExpired()
                    || !item.getCanBeDownloaded()) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                return;
            }
            final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
            final var nonmember = messages.getMessage("nonmemberstate.basepath", null, "", request.getLocale());
            final var unrestricted = !nonmember.isEmpty()
                    && MonitorNavigation.canAccess(user, request.getServerName(), nonmember);
            final var scheduled = item.getScheduledTime();
            if (!unrestricted && Status.WAIT.equals(item.getStatus()) && scheduled != null
                    && scheduled.after(new Date())) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                return;
            }
            final var access = backend.access();
            final var output = response.getOutputStream();
            final var ifMatch = request.getHeader("If-Match");
            final var userId = user.getUid();
            final var scheme = request.getScheme();
            final var local = Cnf.at("Login", "hostName");
            final var remote = request.getRemoteAddr();
            response.setContentType("application/x-ndjson");
            if (!MonitorInspection.reserve()) {
                response.setStatus(429);
                return;
            }
            MonitorInspection.stream(output, access, destination, transfer, scanner, first, pageSize, ifMatch, userId,
                    scheme, local, remote);
        } catch (final Exception failure) {
            LOG.warn("Unable to inspect transfer {} for destination {}", transfer, destination, failure);
            if (!response.isCommitted()) {
                response.resetBuffer();
                response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            }
        }
    }
}
