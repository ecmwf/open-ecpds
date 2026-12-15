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

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collection;
import java.util.List;
import java.util.TreeSet;
import java.util.UUID;
import java.util.Scanner;
import java.util.zip.GZIPInputStream;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.util.UriUtils;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.safety.Safelist;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.ArrayNode;

import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.MasterManager;
import ecmwf.common.database.HostDeletionBlockedException;
import ecmwf.common.text.Format;
import org.apache.logging.log4j.LogManager;
import ecmwf.ecpds.master.plugin.http.dao.Util;
import ecmwf.ecpds.master.plugin.http.home.transfer.DestinationHome;
import ecmwf.ecpds.master.plugin.http.home.transfer.HostHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.Host;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.services.transfer.HostContentPreview;
import ecmwf.ecpds.master.plugin.http.services.transfer.HostPropertyValidation;
import ecmwf.ecpds.master.plugin.http.services.transfer.HostScriptPlaceholders;
import ecmwf.common.text.AcquisitionOutput;
import ecmwf.common.callback.LocalInputStream;

@Controller
public class HostActionController {
    private static final String PATH = "/transfer/host/{id}";
    private static final String TOKEN = HostActionController.class.getName() + ".csrf";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Safelist REPORT_TAGS = Safelist.none().addTags("b", "div", "font").addAttributes("font",
            "color");
    private final Backend backend;

    interface Backend {
        Host host(String id) throws Exception;

        Collection<String> destinationNames() throws Exception;

        String duplicate(Host host, User user, String nickName) throws Exception;

        void duplicateForDestination(Host host, User user, String destination, String nickName) throws Exception;

        String resolveDirectory(String id, User user, String text, String transferId, String valuesJson)
                throws Exception;

        ArrayNode fetchContent(String id, User user, List<String> sources, int maxBytes) throws Exception;

        String hostData(String id) throws Exception;

        String testScript(String id, User user, String lang, String script, String transferId, String valuesJson)
                throws Exception;
    }

    @Autowired
    public HostActionController() {
        this(new Backend() {
            public Host host(final String id) throws Exception {
                return HostHome.findByPrimaryKey(id);
            }

            public Collection<String> destinationNames() throws Exception {
                return DestinationHome.findAllNamesAndComments().stream().map(pair -> (String) pair.getName()).toList();
            }

            public String duplicate(final Host host, final User user, final String nickName) throws Exception {
                return MasterManager.getMI().cloneHost(Util.getECpdsSessionFromObject(user), host.getName(), nickName);
            }

            public void duplicateForDestination(final Host host, final User user, final String destination,
                    final String nickName) throws Exception {
                final var dest = DestinationHome.findByPrimaryKey(destination);
                MasterManager.getMI().copyHost(Util.getECpdsSessionFromObject(user), dest.getName(), host.getName(),
                        nickName);
            }

            public String resolveDirectory(final String id, final User user, final String text, final String transferId,
                    final String valuesJson) throws Exception {
                final var host = MasterManager.getDB().getHost(id);
                if (host == null)
                    throw new IllegalArgumentException("Host not found: " + id);
                return MasterManager.getMI().resolveDirText(Util.getECpdsSessionFromObject(user), host, text,
                        transferId, valuesJson);
            }

            public ArrayNode fetchContent(final String id, final User user, final List<String> sources,
                    final int maxBytes) throws Exception {
                final var host = MasterManager.getDB().getHost(id);
                if (host == null)
                    throw new IllegalArgumentException("Host not found: " + id);
                final var session = Util.getECpdsSessionFromObject(user);
                final var files = JSON.createArrayNode();
                for (final var source : sources) {
                    final var file = files.addObject();
                    file.put("source", source);
                    try {
                        file.put("content", MasterManager.getMI().fetchUrlContent(session, host, source, maxBytes));
                    } catch (final Exception e) {
                        file.put("error", Format.getMessage(e));
                    }
                }
                return files;
            }

            public String hostData(final String id) throws Exception {
                final var host = MasterManager.getDB().getHost(id);
                if (host == null)
                    throw new IllegalArgumentException("Host not found");
                return host.getData();
            }

            public String testScript(final String id, final User user, final String lang, final String script,
                    final String transferId, final String valuesJson) throws Exception {
                final var host = MasterManager.getDB().getHost(id);
                if (host == null)
                    throw new IllegalArgumentException("Host not found: " + id);
                var content = ("python".equalsIgnoreCase(lang) ? "python:" : "js:") + script;
                if (transferId != null && !transferId.isBlank())
                    content = HostScriptPlaceholders.resolveTransferPlaceholders(content, transferId);
                else if (valuesJson != null && !valuesJson.isBlank())
                    content = HostScriptPlaceholders.resolveManualValues(content, valuesJson);
                return AcquisitionOutput.resolve(
                        MasterManager.getMI().execDirScript(Util.getECpdsSessionFromObject(user), host, content));
            }
        });
    }

    HostActionController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping(value = PATH, params = { "json=destinationNames" })
    public ModelAndView destinations(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return denial(authorization);
        response.setHeader("Cache-Control", "no-store");
        try {
            final var host = backend.host(id);
            host.setUser(user(request));
            final var related = new TreeSet<String>();
            for (final var destination : host.getDestinations())
                related.add(destination.getName());
            final var others = new TreeSet<>(backend.destinationNames());
            others.removeAll(related);
            final var result = JSON.createObjectNode();
            result.set("related", JSON.valueToTree(related));
            result.set("others", JSON.valueToTree(others));
            write(response, result);
        } catch (final Exception e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
        return null;
    }

    @GetMapping(value = PATH, params = { "json=acquisitionRunning" })
    public ModelAndView running(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return denial(authorization);
        response.setHeader("Cache-Control", "no-store");
        try {
            final var host = backend.host(id);
            host.setUser(user(request));
            final var result = JSON.createObjectNode();
            result.put("running", host.isAcquisitionRunning(user(request)));
            write(response, result);
        } catch (final Exception e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
        return null;
    }

    @GetMapping(value = { "/transfer/host/edit/getReport/{id}",
            "/transfer/host/edit/getReport/{id}/{proxy}" }, params = "format=data")
    public ModelAndView report(@PathVariable("id") final String id,
            @PathVariable(value = "proxy", required = false) final String proxy, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return denial(authorization);
        response.setHeader("Cache-Control", "no-store");
        try {
            final var host = backend.host(id);
            final var report = proxy == null ? host.getReport(user(request))
                    : host.getReport(user(request), backend.host(proxy));
            response.setContentType("text/plain; charset=UTF-8");
            response.setCharacterEncoding("UTF-8");
            final var writer = response.getWriter();
            writer.write(cleanReport(report));
            writer.flush();
        } catch (final Exception e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }

        return null;
    }

    static String cleanReport(final String report) {
        final var clean = Jsoup.clean(report == null ? "" : report, "", REPORT_TAGS,
                new Document.OutputSettings().prettyPrint(false));
        final var document = Jsoup.parseBodyFragment(clean);
        document.outputSettings().prettyPrint(false);
        for (final var div : document.select("div")) {
            if (div.text().startsWith("\u26a0 Limited network diagnostics:"))
                div.addClass("limited-network-warning");
        }
        return document.body().html();
    }

    @GetMapping(value = { "/transfer/host/edit/getReport/{id}",
            "/transfer/host/edit/getReport/{id}/{proxy}" }, params = "format!=data")
    public ModelAndView reportPage(@PathVariable("id") final String id,
            @PathVariable(value = "proxy", required = false) final String proxyId, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return denial(authorization);
        response.setHeader("Cache-Control", "no-store");
        try {
            final var host = backend.host(id);
            host.setUser(user(request));
            final var proxy = proxyId == null ? null : backend.host(proxyId);
            final var url = request.getContextPath() + "/do/transfer/host/edit/getReport/"
                    + UriUtils.encodePathSegment(id, StandardCharsets.UTF_8)
                    + (proxyId == null ? "" : "/" + UriUtils.encodePathSegment(proxyId, StandardCharsets.UTF_8))
                    + "?format=data";
            final var view = new ModelAndView("transfer/host-report");
            view.addObject("title", "Network Report");
            view.addObject("host", host);
            view.addObject("proxy", proxy);
            view.addObject("reportDataUrl", url);
            view.addObject("hostCsrf", token(request.getSession()));
            view.addObject("hostPropErrors", HostPropertyValidation.hasPropertyErrors(host));
            try {
                final var guide = TransferMethodController.guide(request, host.getTransferMethod().getModuleGuide());
                if (guide != null)
                    view.addObject("moduleGuide", guide);
            } catch (final Exception ignored) {
            }
            return view;
        } catch (final Exception e) {
            throw new ECMWFException("Could not load host report", e);
        }
    }

    @GetMapping("/transfer/host/edit/getOutput/load/{id}")
    public ModelAndView output(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return denial(authorization);
        response.setHeader("Cache-Control", "no-store");
        try {
            final var user = user(request);
            final var host = backend.host(id);
            response.setContentType("text/html; charset=UTF-8");
            response.setCharacterEncoding("UTF-8");
            try (var in = new GZIPInputStream(new LocalInputStream(host.getOutput(user)));
                    var scanner = new Scanner(in, StandardCharsets.UTF_8)) {
                final var writer = response.getWriter();
                scanner.useDelimiter("\n");
                while (scanner.hasNext())
                    writer.write(HostFormattedOutput.render(Util.getFormatted(user, scanner.next() + "\n"),
                            request.getContextPath()));
                writer.flush();
            }
        } catch (final Exception e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
        return null;
    }

    @PostMapping(value = PATH, params = { "json=interruptAcquisition" })
    public ModelAndView interrupt(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        return change(id, request, response, false);
    }

    @GetMapping(value = PATH, params = { "json=interruptAcquisition" })
    public ModelAndView rejectInterruptGet(final HttpServletResponse response) {
        response.setHeader("Allow", "POST");
        response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        return null;
    }

    @PostMapping(value = PATH, params = { "json=triggerAcquisition" })
    public ModelAndView trigger(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        return change(id, request, response, true);
    }

    @GetMapping(value = PATH, params = { "json=triggerAcquisition" })
    public ModelAndView rejectTriggerGet(final HttpServletResponse response) {
        response.setHeader("Allow", "POST");
        response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        return null;
    }

    @PostMapping("/transfer/host/edit/{operation:resetStats|cleanDataWindow}/{id}")
    public ModelAndView maintain(@PathVariable("operation") final String operation, @PathVariable("id") final String id,
            final HttpServletRequest request, final HttpServletResponse response) throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return denial(authorization);
        response.setHeader("Cache-Control", "no-store");
        if (!validToken(request)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        try {
            final var host = backend.host(id);
            if ("resetStats".equals(operation))
                host.resetTransferStatistics(user(request));
            else
                host.cleanDataWindow(user(request));
            return new ModelAndView(
                    "redirect:/do/transfer/host/" + UriUtils.encodePathSegment(id, StandardCharsets.UTF_8));
        } catch (final Exception e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return null;
        }
    }

    @PostMapping("/transfer/host/edit/duplicate/{id}")
    public ModelAndView duplicate(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return denial(authorization);
        response.setHeader("Cache-Control", "no-store");
        if (!validToken(request)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        try {
            final var destination = request.getParameter("destination");
            if (destination != null && !destination.isBlank()) {
                if (destination.indexOf('/') >= 0 || destination.indexOf('\\') >= 0) {
                    response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                    return null;
                }
                final var destinationAuthorization = MonitorAuthorization.check(request, response,
                        "/transfer/destination/operations/" + destination + "/duplicateHost/" + id);
                if (destinationAuthorization != MonitorAuthorization.Result.ALLOWED)
                    return denial(destinationAuthorization);
                backend.duplicateForDestination(backend.host(id), user(request), destination,
                        request.getParameter("nickName"));
                return new ModelAndView("redirect:/do/transfer/destination/"
                        + UriUtils.encodePathSegment(destination, StandardCharsets.UTF_8));
            }
            final var name = backend.duplicate(backend.host(id), user(request), request.getParameter("nickName"));
            return new ModelAndView(
                    "redirect:/do/transfer/host/" + UriUtils.encodePathSegment(name, StandardCharsets.UTF_8));
        } catch (final Exception e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            return null;
        }
    }

    @GetMapping("/transfer/host/edit/delete_form/{id}")
    public ModelAndView deleteForm(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return denial(authorization);
        response.setHeader("Cache-Control", "no-store");
        try {
            final var host = backend.host(id);
            final var view = deleteView(host, request);
            view.addObject("hostDestinations", host.getDestinations());
            return view;
        } catch (final Exception e) {
            throw new ECMWFException("Could not load host", e);
        }
    }

    @PostMapping("/transfer/host/edit/delete/{id}")
    public ModelAndView delete(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return denial(authorization);
        response.setHeader("Cache-Control", "no-store");
        if (!validToken(request)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        try {
            final var host = backend.host(id);
            try {
                host.delete(user(request));
            } catch (final Exception failure) {
                final var blocked = deletionBlocked(failure);
                if (!blocked)
                    LogManager.getLogger(HostActionController.class).warn("Host deletion failed: {}", id, failure);
                final var view = deleteView(host, request);
                view.addObject("hostDeleteError", blocked
                        ? "This Host cannot be deleted while password rotation or other credential work is active "
                                + "or pending. Resolve that work before deleting the Host."
                        : "The Host could not be deleted: " + rootMessage(failure)
                                + ". Nothing was removed; check the Master and Monitor logs and retry.");
                response.setStatus(blocked ? HttpServletResponse.SC_CONFLICT
                        : HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
                return view;
            }
            return new ModelAndView("redirect:/do/transfer/host");
        } catch (final Exception e) {
            throw new ECMWFException("Could not delete host", e);
        }
    }

    private static String rootMessage(final Throwable failure) {
        var cause = failure;
        while (cause.getCause() != null && cause.getCause() != cause)
            cause = cause.getCause();
        final var message = cause.getMessage();
        return message == null || message.isBlank() ? cause.getClass().getSimpleName() : message;
    }

    private static ModelAndView deleteView(final Host host, final HttpServletRequest request) {
        host.setUser(user(request));
        final var view = new ModelAndView("transfer/host-delete");
        view.addObject("title", "Delete Host");
        view.addObject("host", host);
        view.addObject("hostCsrf", token(request.getSession()));
        return view;
    }

    private static boolean deletionBlocked(final Throwable failure) {
        var current = failure;
        for (var depth = 0; current != null && depth < 32; depth++, current = current.getCause()) {
            if (current instanceof HostDeletionBlockedException)
                return true;
        }
        return false;
    }

    @PostMapping("/transfer/host/edit/resolveDirText/{id}")
    public ModelAndView resolveDirectory(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return denial(authorization);
        response.setHeader("Cache-Control", "no-store");
        if (!validToken(request)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        final var result = JSON.createObjectNode();
        final var text = request.getParameter("text");
        try {
            if (text == null || text.isBlank())
                result.put("error", "Text is empty");
            else if (text.length() > 131072)
                result.put("error", "Text exceeds maximum allowed size");
            else
                result.put("output", backend.resolveDirectory(id, user(request), text,
                        request.getParameter("transferId"), request.getParameter("valuesJson")));
        } catch (final Exception e) {
            result.put("error", Format.getMessage(e));
        }
        try {
            write(response, result);
        } catch (final java.io.IOException e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
        return null;
    }

    @PostMapping("/transfer/host/edit/fetchContent/{id}")
    public ModelAndView fetchContent(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return denial(authorization);
        response.setHeader("Cache-Control", "no-store");
        if (!validToken(request)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        final var result = JSON.createObjectNode();
        final var sources = request.getParameter("sources");
        if (sources == null || sources.isBlank()) {
            result.put("error", "Missing sources parameter");
        } else {
            var maxBytes = 1048576;
            try {
                final var parameter = request.getParameter("maxBytes");
                final var requested = parameter == null ? maxBytes : Integer.parseInt(parameter);
                if (requested > 0 && requested <= maxBytes)
                    maxBytes = requested;
            } catch (final NumberFormatException ignored) {
            }
            try {
                result.set("files", backend.fetchContent(id, user(request),
                        sources.lines().map(String::trim).filter(s -> !s.isBlank()).limit(5).toList(), maxBytes));
            } catch (final Exception e) {
                result.put("error", Format.getMessage(e));
            }
        }
        try {
            write(response, result);
        } catch (final java.io.IOException e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
        return null;
    }

    @PostMapping("/transfer/host/edit/parseContent/{id}")
    public ModelAndView parseContent(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return denial(authorization);
        response.setHeader("Cache-Control", "no-store");
        if (!validToken(request)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        final var result = JSON.createObjectNode();
        try {
            final var data = backend.hostData(id);
            final var body = request.getInputStream().readNBytes(8 * HostContentPreview.MAX_CONTENT + 1);
            if (body.length > 8 * HostContentPreview.MAX_CONTENT)
                throw new IllegalArgumentException("Parse Preview request exceeds 8 MB");
            HostContentPreview.parse(result, JSON.readTree(body), data);
        } catch (final Exception e) {
            result.put("error", Format.getMessage(e));
        }
        try {
            write(response, result);
        } catch (final java.io.IOException e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
        return null;
    }

    @PostMapping("/transfer/host/edit/testScript/{id}")
    public ModelAndView testScript(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return denial(authorization);
        response.setHeader("Cache-Control", "no-store");
        if (!validToken(request)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        final var result = JSON.createObjectNode();
        final var script = request.getParameter("script");
        try {
            if (script == null || script.isBlank())
                result.put("error", "Script is empty");
            else if (script.length() > 131072)
                result.put("error", "Script exceeds maximum allowed size");
            else
                result.put("output", backend.testScript(id, user(request), request.getParameter("lang"), script,
                        request.getParameter("transferId"), request.getParameter("valuesJson")));
        } catch (final Exception e) {
            result.put("error", Format.getMessage(e));
        }
        try {
            write(response, result);
        } catch (final java.io.IOException e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
        return null;
    }

    private ModelAndView change(final String id, final HttpServletRequest request, final HttpServletResponse response,
            final boolean trigger) throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return denial(authorization);
        response.setHeader("Cache-Control", "no-store");
        if (!validToken(request)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        try {
            final var user = user(request);
            final var host = backend.host(id);
            host.setUser(user);
            final var running = host.isAcquisitionRunning(user);
            final var result = JSON.createObjectNode();
            if (trigger) {
                final var force = "true".equals(request.getParameter("force"));
                if (running && force)
                    host.interruptAcquisition(user);
                if (!running || force)
                    host.triggerAcquisition(user);
                result.put("triggered", !running || force);
                result.put("running", running && !force);
                result.put("interrupted", running && force);
            } else {
                if (running)
                    host.interruptAcquisition(user);
                result.put("interrupted", running);
            }
            write(response, result);
        } catch (final Exception e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
        return null;
    }

    static String token(final HttpSession session) {
        synchronized (session) {
            if (!(session.getAttribute(TOKEN) instanceof String))
                session.setAttribute(TOKEN, UUID.randomUUID().toString());
            return (String) session.getAttribute(TOKEN);
        }
    }

    static boolean validToken(final HttpServletRequest request) {
        final var expected = request.getSession().getAttribute(TOKEN);
        final var header = request.getHeader("X-CSRF-Token");
        final var submitted = header == null ? request.getParameter("csrf") : header;
        return expected instanceof String && submitted != null && submitted.length() <= 128 && MessageDigest.isEqual(
                ((String) expected).getBytes(StandardCharsets.UTF_8), submitted.getBytes(StandardCharsets.UTF_8));
    }

    private static User user(final HttpServletRequest request) {
        return (User) request.getSession().getAttribute(User.SESSION_KEY);
    }

    private static void write(final HttpServletResponse response, final ObjectNode result) throws java.io.IOException {
        response.setContentType("application/json; charset=UTF-8");
        response.setCharacterEncoding("UTF-8");
        JSON.writeValue(response.getWriter(), result);
    }

    private static ModelAndView denial(final MonitorAuthorization.Result authorization) {
        return switch (authorization) {
        case LOGIN -> new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
        case UNAUTHORIZED, ALLOWED -> null;
        };
    }
}
