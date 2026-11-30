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
package ecmwf.ecpds.master.plugin.http.spring.admin;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;
import com.fasterxml.jackson.databind.ObjectMapper;
import ecmwf.common.ecaccess.ClientInterface;
import ecmwf.common.ecaccess.StarterServer;
import ecmwf.common.security.CertificateManager;
import ecmwf.common.technical.Singletons;
import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.ManagementInterface;
import ecmwf.ecpds.master.ECpdsSession;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.HttpPlugin;
import ecmwf.ecpds.master.plugin.http.dao.Util;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.services.CertificateDisplay;
import ecmwf.ecpds.master.plugin.http.services.CertificateManagement;
import ecmwf.ecpds.master.plugin.http.spring.MonitorAuthorization;
import ecmwf.ecpds.master.plugin.http.spring.MonitorNavigation;
import ecmwf.ecpds.master.plugin.http.spring.MonitorServletConfiguration;

/** Jakarta certificate management. */
@Controller
public class CertificatesController {
    private static final String PATH = "/admin/certificates";
    private static final String TOKEN = CertificatesController.class.getName() + ".csrf";
    private static final int MAX_UPLOAD = MonitorServletConfiguration.MAX_CERTIFICATE_UPLOAD;
    private static final Set<String> ACTIONS = Set.of("reload", "reloadMovers", "reloadMonitors", "reloadSingle",
            "generate", "csr", "newKeyCsr", "import", "activatePending", "discardPending", "download", "deploy",
            "deployMonitors", "deploySingle");
    private static final Logger LOG = LogManager.getLogger(CertificatesController.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private final Backend backend;

    record Result(String message, String target, String contentType, String filename, byte[] content) {
        static Result message(final String message, final String target) {
            return new Result(message, target, null, null, null);
        }

        static Result download(final String content, final String type, final String name) {
            return new Result(null, null, type, name, content.getBytes(StandardCharsets.UTF_8));
        }
    }

    interface Backend {
        Map<String, Object> page(HttpServletRequest request, User user) throws Exception;

        Result run(HttpServletRequest request, User user, String action, byte[] upload) throws Exception;
    }

    @Autowired
    public CertificatesController() {
        this(new LiveBackend());
    }

    CertificatesController(final Backend backend) {
        this.backend = backend;
    }

    public static boolean canNavigate(final User user, final String host, final String contextPath, final String path) {
        if (!MonitorNavigation.canAccess(user, host, path))
            return false;
        try {
            return user.hasAccess(contextPath + path) && user.hasAccess("/do/admin/");
        } catch (final Exception e) {
            LOG.warn("Cannot check certificate navigation permission", e);
            return false;
        }
    }

    @GetMapping(PATH)
    public ModelAndView page(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        return handle(request, response, false);
    }

    @PostMapping(PATH)
    public ModelAndView post(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        return handle(request, response, true);
    }

    private ModelAndView handle(final HttpServletRequest request, final HttpServletResponse response,
            final boolean post) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, PATH,
                (user, path) -> user.hasAccess(path) && user.hasAccess("/do/admin/"));
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return switch (auth) {
            case LOGIN -> new ModelAndView("forward:/do/login");
            case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
            case UNAUTHORIZED, ALLOWED -> null;
            };
        response.setHeader("Cache-Control", "no-store");
        final var session = request.getSession();
        final String token;
        synchronized (session) {
            if (!(session.getAttribute(TOKEN) instanceof String))
                session.setAttribute(TOKEN, UUID.randomUUID().toString());
            token = (String) session.getAttribute(TOKEN);
        }
        final var user = (User) session.getAttribute(User.SESSION_KEY);
        String message = null, target = null, error = null;
        if (post) {
            final var submitted = request.getParameter("csrf");
            if (submitted == null || submitted.length() > 128 || !MessageDigest
                    .isEqual(token.getBytes(StandardCharsets.UTF_8), submitted.getBytes(StandardCharsets.UTF_8))) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                return null;
            }
            final var action = request.getParameter("action");
            if (action == null || !ACTIONS.contains(action)) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return null;
            }
            try {
                byte[] upload = null;
                if ("import".equals(action) || "activatePending".equals(action)) {
                    final var part = request.getPart("certFile");
                    if (part == null || part.getSize() == 0 || part.getSize() > MAX_UPLOAD)
                        throw new IllegalArgumentException("Select a certificate file no larger than 4 MiB.");
                    try (var input = part.getInputStream()) {
                        upload = input.readNBytes(MAX_UPLOAD + 1);
                    }
                    if (upload.length > MAX_UPLOAD)
                        throw new IllegalArgumentException("Select a certificate file no larger than 4 MiB.");
                }
                final var result = backend.run(request, user, action, upload);
                LOG.info("Certificate operation {} requested by {}", action, user.getUid());
                if (result.content() != null) {
                    response.setContentType(result.contentType());
                    response.setHeader("Content-Disposition", "attachment; filename=\"" + result.filename() + "\"");
                    response.setContentLength(result.content().length);
                    response.getOutputStream().write(result.content());
                    return null;
                }
                message = result.message();
                target = result.target();
            } catch (final IllegalArgumentException e) {
                error = e.getMessage();
            } catch (final Exception e) {
                LOG.warn("Certificate operation {} failed", action, e);
                error = "Could not confirm the operation. Check the certificate state before retrying.";
            }
        }
        final var view = new ModelAndView("admin/certificates");
        view.addObject("title", "Certificate Management");
        view.addObject("certificateCsrf", token);
        view.addObject("successMessage", message);
        view.addObject("successMessageTarget", target);
        view.addObject("errorMessage", error);
        try {
            view.addAllObjects(backend.page(request, user));
        } catch (final Exception e) {
            LOG.warn("Unable to load certificate information", e);
            view.addObject("errorMessage", error != null ? error : "Unable to load certificate information.");
        }
        return view;
    }

    static final class LiveBackend implements Backend {
        public Map<String, Object> page(final HttpServletRequest request, final User user) {
            final Map<String, Object> result = new LinkedHashMap<>();
            final var plugin = plugin(request);
            if (plugin != null) {
                final var info = plugin.getCertificateInfo();
                if (info != null) {
                    result.put("monitorCert", CertificateDisplay.format(info));
                    result.put("monitorCertSelfSigned", info.selfSigned());
                    result.put("monitorKeystorePath", plugin.getActiveKeystorePath());
                    result.put("monitorCertSans", info.sans());
                }
                final var path = plugin.getActiveKeystorePath();
                result.put("pendingTlsKey", path != null && CertificateManager.hasPendingKey(path));
            }
            try {
                final var session = Util.getECpdsSessionFromObject(user);
                result.put("moverCerts", snapshots(MasterManager.getMI().getHttpCertificatesJson(session), null));
            } catch (final Exception e) {
                LOG.warn("Unable to load mover certificate information", e);
            }
            try {
                final var session = Util.getECpdsSessionFromObject(user);
                final var server = Singletons.get(StarterServer.class);
                String root = null;
                if (server instanceof final ClientInterface client) {
                    try {
                        root = client.getRoot();
                    } catch (final Exception ignored) {
                    }
                }
                result.put("monitorCerts", snapshots(MasterManager.getMI().getMonitorCertificatesJson(session), root));
            } catch (final Exception e) {
                LOG.warn("Unable to load monitor certificate information", e);
            }
            return result;
        }

        static List<Map<String, Object>> snapshots(final Map<String, String> values, final String local) {
            final List<Map<String, Object>> rows = new ArrayList<>();
            values.forEach((name, json) -> {
                if (local == null || !local.equalsIgnoreCase(name)) {
                    final Map<String, Object> row = new LinkedHashMap<>();
                    row.put("name", name);
                    try {
                        final var info = json == null ? null : JSON.readTree(json);
                        if (info != null && info.isObject() && info.hasNonNull("subject")) {
                            for (final var field : List.of("subject", "notAfter", "notAfterTime", "fingerprintSha256"))
                                row.put(field, info.path(field).asText(""));
                            for (final var field : List.of("selfSigned", "expired", "expiringSoon"))
                                row.put(field, info.path(field).asBoolean(false));
                            final var sans = new ArrayList<String>();
                            if (info.path("sans").isArray())
                                info.path("sans").forEach(san -> {
                                    if (san.isTextual())
                                        sans.add(san.asText());
                                });
                            row.put("sans", sans);
                            row.put("available", true);
                        }
                    } catch (final Exception e) {
                        LOG.warn("Unable to parse certificate information for {}", name, e);
                    }
                    rows.add(row);
                }
            });
            return rows;
        }

        public Result run(final HttpServletRequest request, final User user, final String action, final byte[] upload)
                throws Exception {
            final var plugin = plugin(request);
            final var local = new CertificateManagement(new CertificateManagement.Local() {
                public String path() {
                    return plugin == null ? null : plugin.getActiveKeystorePath();
                }

                public String password() {
                    return plugin == null ? null : plugin.getActiveKeystorePassword();
                }

                public void reload() throws Exception {
                    plugin.reloadCertificate();
                }
            });
            switch (action) {
            case "reload":
                local.reload();
                return Result.message("Certificate reloaded from disk and activated.", null);
            case "generate":
                local.generate(request.getParameter("hostname"));
                return Result.message("New self-signed certificate generated and activated.", null);
            case "csr":
                return Result.download(local.csr(request.getParameter("csrHostname")), "application/pkcs10",
                        "ecpds-monitor.csr");
            case "newKeyCsr":
                return Result
                        .download(
                                local.newKeyCsr(request.getParameter("newKeyHostname"), request.getParameter("dnsSans"),
                                        request.getParameter("ipSans")),
                                "application/pkcs10", "ecpds-monitor-new-key.csr");
            case "import":
                local.importCertificate(upload, request.getParameter("importPassword"));
                return Result.message("Certificate imported and activated successfully.", null);
            case "activatePending":
                local.activatePending(upload);
                return Result.message("New-key certificate imported and activated successfully.", null);
            case "discardPending":
                local.discardPending();
                return Result.message("Pending TLS key and CSR request discarded.", null);
            case "download":
                return Result.download(local.download(), "application/x-pem-file", "ecpds-monitor.pem");
            default:
                return fleet(request, user, action, local);
            }
        }

        private static Result fleet(final HttpServletRequest request, final User user, final String action,
                final CertificateManagement local) throws Exception {
            return fleet(request, action, local, MasterManager.getMI(), Util.getECpdsSessionFromObject(user));
        }

        static Result fleet(final HttpServletRequest request, final String action, final CertificateManagement local,
                final ManagementInterface manager, final ECpdsSession session) throws Exception {
            final var name = request.getParameter("targetName");
            final var type = request.getParameter("targetType");
            if ("reloadSingle".equals(action) || "deploySingle".equals(action)) {
                if (name == null || name.isBlank() || type == null || !Set.of("monitor", "mover").contains(type))
                    throw new IllegalArgumentException("Select a valid certificate target.");
            }
            switch (action) {
            case "reloadMovers" -> manager.reloadHttpCertificateOnAllMovers(session);
            case "reloadMonitors" -> manager.reloadHttpCertificateOnAllMonitors(session);
            case "reloadSingle" -> {
                if ("monitor".equals(type))
                    manager.reloadHttpCertificateOnMonitor(session, name);
                else
                    manager.reloadHttpCertificateOnMover(session, name);
            }
            case "deploy" -> manager.deployHttpCertificateToAllMovers(session, local.keystore(), local.password());
            case "deployMonitors" -> manager.deployHttpCertificateToAllMonitors(session, local.keystore(),
                    local.password());
            case "deploySingle" -> {
                final var bytes = local.keystore();
                final var password = local.password();
                if ("monitor".equals(type))
                    manager.deployHttpCertificateToMonitor(session, name, bytes, password);
                else
                    manager.deployHttpCertificateToMover(session, name, bytes, password);
            }
            default -> throw new IllegalArgumentException("Unknown certificate operation");
            }
            final var target = "reloadMovers".equals(action) || "deploy".equals(action) || "mover".equals(type)
                    ? "movers" : "monitors";
            final var bulk = Set.of("reloadMovers", "reloadMonitors", "deploy", "deployMonitors").contains(action);
            return Result.message(
                    bulk ? "Certificate operation requested. Check individual node status and Master logs for failures."
                            : "Certificate operation completed.",
                    target);
        }

        private static HttpPlugin plugin(final HttpServletRequest request) {
            return (HttpPlugin) request.getServletContext()
                    .getAttribute(MonitorServletConfiguration.HTTP_PLUGIN_ATTRIBUTE);
        }
    }
}
