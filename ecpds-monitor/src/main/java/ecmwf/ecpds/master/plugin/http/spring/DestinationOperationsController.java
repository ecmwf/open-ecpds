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
package ecmwf.ecpds.master.plugin.http.spring;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Set;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.context.MessageSource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.util.UriUtils;
import ecmwf.ecpds.master.MasterManager;
import javax.management.timer.Timer;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.dao.Util;
import ecmwf.ecpds.master.plugin.http.home.transfer.DataTransferHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.DestinationHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.HostHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.DataTransfer;
import ecmwf.ecpds.master.plugin.http.model.transfer.Destination;
import ecmwf.ecpds.master.plugin.http.model.transfer.Host;
import ecmwf.ecpds.master.plugin.http.model.transfer.Status;
import ecmwf.ecpds.master.plugin.http.model.users.User;

@Controller
public class DestinationOperationsController {
    private static final Logger LOG = LogManager.getLogger(DestinationOperationsController.class);
    private static final Set<String> DESTINATION_ACTIONS = Set.of("immediateRestart", "gracefulRestart",
            "immediatePutOnHold", "gracefulPutOnHold", "cleanDestination", "cleanExpiredDestination");
    private static final Set<String> HOST_ACTIONS = Set.of("activateHost", "deactivateHost", "increaseHostPriority",
            "decreaseHostPriority", "duplicateHost");
    private static final Set<String> TRANSFER_ACTIONS = Set.of("extendLifetime", "increaseTransferPriority",
            "decreaseTransferPriority", "requeue", "stop", "scheduleNow", "interrupt");

    interface Backend {
        Destination destination(String id) throws Exception;

        Host host(String id) throws Exception;

        String transferDestination(String id) throws Exception;

        DataTransfer transfer(String id) throws Exception;

        void duplicate(Destination destination, Host host, User user, String nickname) throws Exception;
    }

    private final MessageSource messages;
    private final Backend backend;

    @Autowired
    public DestinationOperationsController(final MessageSource messages) {
        this(messages, new Backend() {
            public Destination destination(final String id) throws Exception {
                return DestinationHome.findByPrimaryKey(id);
            }

            public Host host(final String id) throws Exception {
                return HostHome.findByPrimaryKey(id);
            }

            public String transferDestination(final String id) throws Exception {
                return DataTransferHome.findDestinationByPrimaryKeyUncached(id);
            }

            public DataTransfer transfer(final String id) throws Exception {
                return DataTransferHome.findByPrimaryKey(id);
            }

            public void duplicate(final Destination destination, final Host host, final User user,
                    final String nickname) throws Exception {
                MasterManager.getMI().copyHost(Util.getECpdsSessionFromObject(user), destination.getName(),
                        host.getName(), nickname);
            }
        });
    }

    DestinationOperationsController(final MessageSource messages, final Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    @GetMapping("/transfer/destination/metadata/{id}/{file}")
    public ModelAndView metadataFile(@PathVariable("id") final String id, @PathVariable("file") final String file,
            final HttpServletRequest request, final HttpServletResponse response) throws ECMWFException, IOException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        if (!DestinationSelectionController.canRead(id, request, messages)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        try {
            final var content = backend.destination(id).getMetaData().stream()
                    .filter(item -> file.equals(item.getName())).findFirst().orElse(null);
            if (content == null) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND);
                return null;
            }
            try (var input = content.getInputStream()) {
                if (input == null)
                    throw new IOException("Missing metadata content stream");
                MediaType mediaType;
                try {
                    mediaType = content.getContentType() == null ? MediaType.APPLICATION_OCTET_STREAM
                            : MediaType.parseMediaType(content.getContentType());
                } catch (final IllegalArgumentException e) {
                    mediaType = MediaType.APPLICATION_OCTET_STREAM;
                }
                final var safeImage = Set.of("image/png", "image/jpeg", "image/gif", "image/webp")
                        .contains(mediaType.getType() + "/" + mediaType.getSubtype());
                final var disposition = safeImage ? ContentDisposition.inline() : ContentDisposition.attachment();
                response.setContentType(mediaType.toString());
                response.setHeader("X-Content-Type-Options", "nosniff");
                response.setHeader(HttpHeaders.CONTENT_DISPOSITION,
                        disposition.filename(content.getName(), StandardCharsets.UTF_8).build().toString());
                input.transferTo(response.getOutputStream());
                response.getOutputStream().flush();
            }
        } catch (final Exception e) {
            LOG.warn("Unable to download metadata file for destination {}", id, e);
            if (!response.isCommitted())
                response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE, "Unable to download metadata file.");
        }
        return null;
    }

    @GetMapping("/transfer/destination/operations/{id}/download/{targetId}")
    public ModelAndView download(@PathVariable("id") final String id, @PathVariable("targetId") final String targetId,
            final HttpServletRequest request, final HttpServletResponse response) throws ECMWFException, IOException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        if (!DestinationSelectionController.canRead(id, request, messages)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        try {
            if (!id.equals(backend.transferDestination(targetId))) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                return null;
            }
            final var transfer = backend.transfer(targetId);
            if (transfer == null || !id.equals(transfer.getDestinationName())) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                return null;
            }
            final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
            final var nonmemberPath = messages.getMessage("nonmemberstate.basepath", null, "", request.getLocale());
            final var unrestricted = !nonmemberPath.isEmpty()
                    && MonitorNavigation.canAccess(user, request.getServerName(), nonmemberPath);
            final var scheduled = transfer.getScheduledTime();
            if (!unrestricted && Status.WAIT.equals(transfer.getStatus()) && scheduled != null
                    && scheduled.after(new Date())) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                return null;
            }
            final var size = transfer.getSize();
            if (size < 0)
                throw new IOException("Invalid file size");
            final var content = backend.destination(id).getTransferContent(transfer, user);
            if (content == null || content.getName() == null)
                throw new IOException("Missing transfer content");
            try (var input = content.getInputStream()) {
                if (input == null)
                    throw new IOException("Missing transfer content stream");
                final var rawType = content.getContentType();
                MediaType mediaType;
                try {
                    mediaType = rawType == null ? MediaType.APPLICATION_OCTET_STREAM
                            : MediaType.parseMediaType(rawType);
                } catch (final IllegalArgumentException e) {
                    mediaType = MediaType.APPLICATION_OCTET_STREAM;
                }
                response.setContentType(mediaType.toString());
                response.setHeader("X-Content-Type-Options", "nosniff");
                response.setHeader(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(content.getName(), StandardCharsets.UTF_8).build().toString());
                response.setContentLengthLong(size);
                input.transferTo(response.getOutputStream());
                response.getOutputStream().flush();
            }
        } catch (final Exception e) {
            LOG.warn("Unable to download transfer {} for destination {}", targetId, id, e);
            if (!response.isCommitted()) {
                response.resetBuffer();
                response.setHeader(HttpHeaders.CONTENT_DISPOSITION, null);
                response.setHeader(HttpHeaders.CONTENT_LENGTH, null);
                response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE, "Unable to download transfer.");
            }
        }
        return null;
    }

    @PostMapping("/transfer/destination/operations/{id}/{operation}")
    public ModelAndView destination(@PathVariable("id") final String id,
            @PathVariable("operation") final String operation, final HttpServletRequest request,
            final HttpServletResponse response, final RedirectAttributes redirectAttributes) throws ECMWFException {
        final var auth = authorize(id, request, response);
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        if (!DESTINATION_ACTIONS.contains(operation)) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return null;
        }
        try {
            final var d = backend.destination(id);
            final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
            switch (operation) {
            case "immediateRestart" -> d.restart(false, user);
            case "gracefulRestart" -> d.restart(true, user);
            case "immediatePutOnHold" -> d.putOnHold(false, user);
            case "gracefulPutOnHold" -> d.putOnHold(true, user);
            case "cleanDestination" -> d.clean(user);
            case "cleanExpiredDestination" -> d.cleanExpired(user);
            default -> throw new IllegalStateException(operation);
            }
            return redirect(id, request);
        } catch (final Exception e) {
            LOG.warn("Could not confirm operation {} for destination {}", operation, id, e);
            redirectAttributes.addFlashAttribute("destinationOperationError",
                    "The operation could not be confirmed. Refresh the destination status before retrying.");
            return redirect(id, request);
        }
    }

    @PostMapping("/transfer/destination/operations/{id}/{operation}/{targetId}")
    public ModelAndView target(@PathVariable("id") final String id, @PathVariable("operation") final String operation,
            @PathVariable("targetId") final String targetId, final HttpServletRequest request,
            final HttpServletResponse response, final RedirectAttributes redirectAttributes) throws ECMWFException {
        final var auth = authorize(id, request, response);
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        if (!HOST_ACTIONS.contains(operation) && !TRANSFER_ACTIONS.contains(operation)) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return null;
        }
        try {
            final var d = backend.destination(id);
            final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
            if (TRANSFER_ACTIONS.contains(operation)) {
                if (!id.equals(backend.transferDestination(targetId))) {
                    response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                    return null;
                }
                final var transfer = backend.transfer(targetId);
                if (transfer == null || !id.equals(transfer.getDestinationName())) {
                    response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                    return null;
                }
                switch (operation) {
                case "extendLifetime" -> {
                    transfer.setExpiryDate(new Date(transfer.getExpiryDate().getTime() + Timer.ONE_DAY));
                    transfer.save(user);
                }
                case "increaseTransferPriority" -> {
                    transfer.setPriority(transfer.getPriority() - 1, user);
                    transfer.save(user);
                }
                case "decreaseTransferPriority" -> {
                    transfer.setPriority(transfer.getPriority() + 1, user);
                    transfer.save(user);
                }
                case "requeue" -> transfer.requeue(user);
                case "stop" -> transfer.stop(user);
                case "scheduleNow" -> transfer.scheduleNow(user);
                case "interrupt" -> transfer.interruptRetrieval(user);
                default -> throw new IllegalStateException(operation);
                }
                return targetRedirect(id, operation, targetId, request);
            }
            final var h = backend.host(targetId);
            final var associated = d.getHostsAndPriorities().stream().anyMatch(
                    pair -> pair.getName() instanceof Host existing && existing.getName().equals(h.getName()));
            if (!associated) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                return null;
            }
            switch (operation) {
            case "activateHost" -> {
                h.setActive(true);
                h.save(user);
            }
            case "deactivateHost" -> {
                h.setActive(false);
                h.save(user);
            }
            case "increaseHostPriority" -> {
                h.increasePriorityWithinDestination(d, 1);
                h.save(user);
            }
            case "decreaseHostPriority" -> {
                h.decreasePriorityWithinDestination(d, 1);
                h.save(user);
            }
            case "duplicateHost" -> backend.duplicate(d, h, user, request.getParameter("nickName"));
            default -> throw new IllegalStateException(operation);
            }
            return targetRedirect(id, operation, targetId, request);
        } catch (final Exception e) {
            LOG.warn("Could not confirm operation {} for destination {}", operation, id, e);
            redirectAttributes.addFlashAttribute("destinationOperationError",
                    "The operation could not be confirmed. Refresh the status before retrying.");
            return targetRedirect(id, operation, targetId, request);
        }
    }

    private MonitorAuthorization.Result authorize(final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return auth;
        response.setHeader("Cache-Control", "no-store");
        final var base = messages.getMessage("destination.basepath", null, "", request.getLocale());
        final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
        if (!HostActionController.validToken(request) || id.isBlank() || id.contains("/") || id.contains("\\")
                || id.contains("?") || id.contains("#") || base.isEmpty()
                || !MonitorNavigation.canAccess(user, request.getServerName(), base + "/" + id)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return MonitorAuthorization.Result.UNAUTHORIZED;
        }
        return MonitorAuthorization.Result.ALLOWED;
    }

    private static ModelAndView denial(final MonitorAuthorization.Result auth) {
        return switch (auth) {
        case LOGIN -> new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
        case UNAUTHORIZED, ALLOWED -> null;
        };
    }

    private static ModelAndView redirect(final String id, final HttpServletRequest request) {
        if ("selection".equals(request.getParameter("from")))
            return new ModelAndView("redirect:/do/transfer/destination/operations/"
                    + UriUtils.encodePathSegment(id, StandardCharsets.UTF_8) + "/validate");
        return new ModelAndView(
                "redirect:/do/transfer/destination/" + UriUtils.encodePathSegment(id, StandardCharsets.UTF_8));
    }

    private static ModelAndView targetRedirect(final String id, final String operation, final String targetId,
            final HttpServletRequest request) {
        if (TRANSFER_ACTIONS.contains(operation) && "transfer".equals(request.getParameter("from"))
                && targetId.matches("[0-9]+"))
            return new ModelAndView("redirect:/do/transfer/data/" + targetId);
        return redirect(id, request);
    }
}
