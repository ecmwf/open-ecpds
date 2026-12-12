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
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.util.UriUtils;
import ecmwf.ecpds.extension.InteractiveLogins;
import ecmwf.ecpds.master.HostPasswordActivation;
import ecmwf.ecpds.master.HostPasswordRotationStatus;
import ecmwf.ecpds.master.HostPasswordRotationStatus.Operation;
import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.dao.Util;
import ecmwf.ecpds.master.plugin.http.model.users.User;

@Controller
public class DestinationPasswordRotationController {
    private static final org.apache.logging.log4j.Logger LOG = org.apache.logging.log4j.LogManager
            .getLogger(DestinationPasswordRotationController.class);
    private static final String CSRF = DestinationPasswordRotationController.class.getName() + ".csrf";
    private static final String ACTIVATION = DestinationPasswordRotationController.class.getName() + ".activation";
    private static final int MAX_BODY = 32 * 1024;
    private static final ObjectMapper JSON = new ObjectMapper().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS,
            DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY);

    interface Backend {
        HostPasswordRotationStatus pending(User user, String destination, long host, Operation operation,
                UUID reference, String password, long retirementGraceSeconds) throws Exception;

        HostPasswordActivation activate(User user, String destination, long host,
                HostPasswordActivation.Request request) throws Exception;

        ApprovalView approval(User user, String destination, long host, String snapshot, String fingerprint,
                String directory) throws Exception;
    }

    record ApprovalView(String address, int port, String login, String moduleClass, String fingerprint,
            String directory, String snapshot, boolean available) {
    }

    private record Pending(String destination, long host, UUID reference, HostPasswordActivation challenge, String code,
            long expires) implements java.io.Serializable {
        boolean matches(final String destination, final long host, final UUID reference) {
            return this.destination.equals(destination) && this.host == host && this.reference.equals(reference)
                    && expires > System.currentTimeMillis();
        }

        @Override
        public String toString() {
            return "Pending password activation [redacted]";
        }
    }

    private final MessageSource messages;
    private final Backend backend;

    @Autowired
    public DestinationPasswordRotationController(final MessageSource messages) {
        this(messages, new Backend() {
            public HostPasswordRotationStatus pending(final User user, final String destination, final long host,
                    final Operation operation, final UUID reference, final String password, final long grace)
                    throws Exception {
                return MasterManager.getPasswordRotationMI().pendingHostPassword(Util.getECpdsSessionFromObject(user),
                        destination, host, operation, reference, password, grace);
            }

            public HostPasswordActivation activate(final User user, final String destination, final long host,
                    final HostPasswordActivation.Request request) throws Exception {
                return MasterManager.getPasswordRotationMI().activateHostPassword(Util.getECpdsSessionFromObject(user),
                        destination, host, request);
            }

            public ApprovalView approval(final User user, final String destination, final long host,
                    final String snapshot, final String fingerprint, final String directory) throws Exception {
                final var session = Util.getECpdsSessionFromObject(user);
                final var result = snapshot == null
                        ? MasterManager.getPasswordRotationMI().getHostPasswordApproval(session, destination, host)
                        : MasterManager.getPasswordRotationMI().approveHostPasswordEndpoint(session, destination, host,
                                snapshot, fingerprint, directory);
                return new ApprovalView(result.address(), result.port(), result.login(), result.moduleClass(),
                        result.fingerprint(), result.directory(), result.snapshot(), result.available());
            }
        });
    }

    DestinationPasswordRotationController(final MessageSource messages, final Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    @GetMapping("/transfer/destination/passwordRotation/{id}/{host}")
    public ModelAndView status(@PathVariable("id") final String id, @PathVariable("host") final long host,
            final HttpServletRequest request, final HttpServletResponse response) throws ECMWFException, IOException {
        return handle(id, host, true, request, response);
    }

    @PostMapping("/transfer/destination/passwordRotation/{id}/{host}")
    public ModelAndView mutate(@PathVariable("id") final String id, @PathVariable("host") final long host,
            final HttpServletRequest request, final HttpServletResponse response) throws ECMWFException, IOException {
        return handle(id, host, false, request, response);
    }

    @GetMapping("/transfer/destination/passwordRotationApproval/{id}/{host}")
    public ModelAndView approvalStatus(@PathVariable("id") final String id, @PathVariable("host") final long host,
            final HttpServletRequest request, final HttpServletResponse response) throws ECMWFException, IOException {
        return approval(id, host, true, request, response);
    }

    @PostMapping("/transfer/destination/passwordRotationApproval/{id}/{host}")
    public ModelAndView approve(@PathVariable("id") final String id, @PathVariable("host") final long host,
            final HttpServletRequest request, final HttpServletResponse response) throws ECMWFException, IOException {
        return approval(id, host, false, request, response);
    }

    private ModelAndView approval(final String id, final long host, final boolean status,
            final HttpServletRequest request, final HttpServletResponse response) throws ECMWFException, IOException {
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo(), (user, path) -> true);
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        final var session = request.getSession(false);
        final var user = (User) session.getAttribute(User.SESSION_KEY);
        if (!request.isSecure() || host <= 0 || request.getQueryString() != null
                || !DestinationSelectionController.canRead(id, request, messages) || !canOperate(user, id)
                || !status && !validToken(request, session.getAttribute(CSRF))) {
            LOG.warn(
                    "Host password approval rejected: check HTTPS, request, destination access and Operations permission");
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        response.setContentType("application/json; charset=UTF-8");
        try {
            ApprovalView result;
            if (status) {
                result = backend.approval(user, id, host, null, null, null);
                synchronized (session) {
                    if (!(session.getAttribute(CSRF) instanceof String))
                        session.setAttribute(CSRF, InteractiveLogins.random());
                    response.setHeader("X-ECPDS-Rotation-CSRF", (String) session.getAttribute(CSRF));
                }
            } else {
                if (!"application/json".equalsIgnoreCase(request.getContentType())) {
                    response.setStatus(HttpServletResponse.SC_UNSUPPORTED_MEDIA_TYPE);
                    return null;
                }
                final var bytes = request.getInputStream().readNBytes(MAX_BODY + 1);
                if (bytes.length > MAX_BODY) {
                    response.setStatus(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
                    return null;
                }
                final var json = JSON.readTree(bytes);
                if (json == null || !json.isObject() || json.size() != 4 || !json.properties().stream().allMatch(
                        entry -> Set.of("snapshot", "fingerprint", "directory", "verified").contains(entry.getKey()))
                        || !json.path("verified").isBoolean() || !json.path("verified").booleanValue())
                    throw new IllegalArgumentException();
                final var snapshot = json.path("snapshot").textValue();
                final var fingerprint = json.path("fingerprint").textValue();
                final var directory = json.path("directory").textValue();
                if (snapshot == null || !snapshot.matches("[0-9a-f]{64}") || fingerprint == null
                        || fingerprint.length() > 128 || directory == null || directory.length() > 1024)
                    throw new IllegalArgumentException();
                if (!backend.approval(user, id, host, null, null, null).available())
                    throw new IllegalStateException();
                result = backend.approval(user, id, host, snapshot, fingerprint, directory);
            }
            JSON.writeValue(response.getWriter(), result);
        } catch (final Exception e) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            JSON.writeValue(response.getWriter(), Map.of("error", "Host endpoint approval unavailable or failed"));
        }
        return null;
    }

    private ModelAndView handle(final String id, final long host, final boolean status,
            final HttpServletRequest request, final HttpServletResponse response) throws ECMWFException, IOException {
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo(), (user, path) -> true);
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        final var session = request.getSession(false);
        final var user = (User) session.getAttribute(User.SESSION_KEY);
        if (!request.isSecure() || host <= 0 || request.getQueryString() != null
                || !DestinationSelectionController.canRead(id, request, messages) || !canOperate(user, id)
                || !status && !validToken(request, session.getAttribute(CSRF))) {
            LOG.warn(
                    "Host password rotation rejected: check HTTPS, request, destination access and Operations permission");
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        response.setContentType("application/json; charset=UTF-8");
        try {
            Operation operation = Operation.STATUS;
            UUID reference = null;
            String password = null, activationOperation = null, activationState = null;
            long grace = 86400;
            if (!status) {
                if (!"application/json".equalsIgnoreCase(request.getContentType())) {
                    response.setStatus(HttpServletResponse.SC_UNSUPPORTED_MEDIA_TYPE);
                    return null;
                }
                final var bytes = request.getInputStream().readNBytes(MAX_BODY + 1);
                try {
                    if (bytes.length > MAX_BODY) {
                        response.setStatus(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
                        return null;
                    }
                    final var json = JSON.readTree(bytes);
                    final var name = json.path("operation").textValue();
                    if ("BEGIN_ACTIVATION".equals(name) || "ACTIVATE".equals(name)) {
                        activationOperation = name;
                        activationState = json.path("state").textValue();
                    } else
                        operation = Operation.valueOf(name);
                    if (activationOperation == null && operation == Operation.STATUS)
                        throw new IllegalArgumentException();
                    if (json.has("reference"))
                        reference = UUID.fromString(json.path("reference").textValue());
                    password = json.path("password").textValue();
                    if (json.has("retirementGraceHours")) {
                        final var hours = json.path("retirementGraceHours");
                        if (!hours.isIntegralNumber() || !hours.canConvertToLong() || hours.longValue() < 1
                                || hours.longValue() > 720)
                            throw new IllegalArgumentException();
                        grace = hours.longValue() * 3600;
                    }
                } finally {
                    Arrays.fill(bytes, (byte) 0);
                }
            }
            if (activationOperation != null) {
                if (reference == null)
                    throw new IllegalArgumentException();
                final HostPasswordActivation result;
                if ("BEGIN_ACTIVATION".equals(activationOperation)) {
                    if (password != null || activationState != null)
                        throw new IllegalArgumentException();
                    synchronized (session) {
                        final var existing = session.getAttribute(ACTIVATION);
                        if (existing instanceof Pending pending && pending.matches(id, host, reference)) {
                            final var challenge = pending.challenge();
                            result = new HostPasswordActivation(challenge.state(),
                                    pending.code() == null ? challenge.authorizationUri() : null,
                                    challenge.localPasswordRequired(), false);
                        } else {
                            result = backend.activate(user, id, host,
                                    new HostPasswordActivation.Request(reference, null, null, null));
                            session.setAttribute(ACTIVATION, new Pending(id, host, reference, result, null,
                                    System.currentTimeMillis() + 300_000));
                        }
                    }
                } else {
                    final Pending pending;
                    synchronized (session) {
                        final var existing = session.getAttribute(ACTIVATION);
                        session.removeAttribute(ACTIVATION);
                        if (!(existing instanceof Pending found) || !found.matches(id, host, reference)
                                || activationState == null || !activationState.equals(found.challenge().state()))
                            throw new IllegalArgumentException();
                        pending = found;
                    }
                    result = backend.activate(user, id, host,
                            new HostPasswordActivation.Request(reference, activationState, pending.code(), password));
                }
                JSON.writeValue(response.getWriter(), result);
                return null;
            }
            final var result = backend.pending(user, id, host, operation, reference, password, grace);
            if (status) {
                synchronized (session) {
                    if (!(session.getAttribute(CSRF) instanceof String))
                        session.setAttribute(CSRF, InteractiveLogins.random());
                    response.setHeader("X-ECPDS-Rotation-CSRF", (String) session.getAttribute(CSRF));
                }
            }
            JSON.writeValue(response.getWriter(), result);
        } catch (final Exception e) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            JSON.writeValue(response.getWriter(), Map.of("error", "Pending password operation failed"));
        }
        return null;
    }

    @GetMapping("/passwordRotationCallback")
    public ModelAndView callback(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Referrer-Policy", "no-referrer");
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo(), (user, path) -> true);
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        final var session = request.getSession(false);
        final var states = request.getParameterValues("state");
        final var codes = request.getParameterValues("code");
        if (!request.isSecure() || states == null || states.length != 1 || states[0].length() > 128 || codes == null
                || codes.length != 1 || codes[0].isBlank() || codes[0].length() > 8192
                || request.getParameterMap().containsKey("error")) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        synchronized (session) {
            final var candidate = session.getAttribute(ACTIVATION);
            if (!(candidate instanceof Pending pending) || pending.expires() <= System.currentTimeMillis()
                    || pending.code() != null || pending.challenge().authorizationUri() == null
                    || !pending.challenge().state().equals(states[0])
                    || !DestinationSelectionController.canRead(pending.destination(), request, messages)
                    || !canOperate((User) session.getAttribute(User.SESSION_KEY), pending.destination())) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                return null;
            }
            session.setAttribute(ACTIVATION, new Pending(pending.destination(), pending.host(), pending.reference(),
                    pending.challenge(), codes[0], pending.expires()));
            response.setStatus(HttpServletResponse.SC_SEE_OTHER);
            response.setHeader("Location",
                    request.getContextPath() + "/do/transfer/destination/"
                            + UriUtils.encodePathSegment(pending.destination(), StandardCharsets.UTF_8)
                            + "#password-rotation-" + pending.host());
        }
        return null;
    }

    private static boolean canOperate(final User user, final String destination) throws ECMWFException {
        return user.hasAccess("/do/transfer/destination/operations/" + destination + "/");
    }

    private static boolean validToken(final HttpServletRequest request, final Object stored) {
        final var received = request.getHeader("X-ECPDS-Rotation-CSRF");
        return stored instanceof String expected && received != null && received.length() == expected.length()
                && MessageDigest.isEqual(received.getBytes(StandardCharsets.UTF_8),
                        expected.getBytes(StandardCharsets.UTF_8));
    }

    private static ModelAndView denial(final MonitorAuthorization.Result auth) {
        return switch (auth) {
        case LOGIN -> new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
        case UNAUTHORIZED, ALLOWED -> null;
        };
    }
}
