/*
 * Licensed under the Apache License, Version 2.0.
 * ECMWF does not waive its privileges or immunities.
 */
package ecmwf.ecpds.master.plugin.http.spring;

import java.io.IOException;
import java.net.URI;
import java.util.function.Supplier;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;

import ecmwf.common.technical.Cnf;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.services.users.MonitorAccess;
import ecmwf.ecpds.master.plugin.http.services.users.StartPageAccess;

/** Optional, same-site embedding of the separately authenticated assistant. */
@Controller
public final class AssistantEmbedController {
    private final MessageSource messages;
    private final Supplier<Origins> configuredOrigins;

    @Autowired
    public AssistantEmbedController(final MessageSource messages) {
        this(messages, AssistantEmbedController::origins);
    }

    AssistantEmbedController(final MessageSource messages, final Supplier<Origins> configuredOrigins) {
        this.messages = messages;
        this.configuredOrigins = configuredOrigins;
    }

    record Origins(URI monitor, URI assistant) {
    }

    public static boolean enabled() {
        return origins() != null;
    }

    static Origins origins() {
        if (!Cnf.at("AssistantEmbed", "enabled", false) || !Cnf.at("Mcp", "enabled", false))
            return null;
        return origins(Cnf.at("AssistantEmbed", "monitorOrigin"), Cnf.at("AssistantEmbed", "assistantOrigin"));
    }

    static Origins origins(final String monitorOrigin, final String assistantOrigin) {
        try {
            final var monitor = origin(monitorOrigin);
            final var assistant = origin(assistantOrigin);
            final var monitorHost = monitor.getHost().toLowerCase(java.util.Locale.ROOT);
            final var assistantHost = assistant.getHost().toLowerCase(java.util.Locale.ROOT);
            final var monitorDot = monitorHost.indexOf('.');
            final var assistantDot = assistantHost.indexOf('.');
            if (monitorHost.equals(assistantHost) || monitorDot < 1 || assistantDot < 1
                    || !monitorHost.substring(monitorDot).equals(assistantHost.substring(assistantDot))
                    || monitorHost.substring(monitorDot + 1).indexOf('.') < 0)
                return null;
            return new Origins(monitor, assistant);
        } catch (final RuntimeException e) {
            return null;
        }
    }

    private static URI origin(final String text) {
        final var value = URI.create(text);
        if (!"https".equals(value.getScheme()) || value.getHost() == null || value.getUserInfo() != null
                || value.getRawQuery() != null || value.getRawFragment() != null || !value.getRawPath().isEmpty()
                || value.getPort() == 443 || value.getPort() == 0 || value.getPort() > 65535
                || !value.toASCIIString().equals(text))
            throw new IllegalArgumentException("Invalid embed origin");
        return value;
    }

    private static boolean requestOrigin(final HttpServletRequest request, final Origins origins) {
        final var uri = origins.monitor();
        final var hosts = java.util.Collections.list(request.getHeaders("Host"));
        return request.isSecure() && request.getServerName().equalsIgnoreCase(uri.getHost())
                && request.getServerPort() == (uri.getPort() < 0 ? 443 : uri.getPort()) && hosts.size() == 1
                && uri.getRawAuthority().equalsIgnoreCase(hosts.getFirst());
    }

    static boolean validDestination(final String id) {
        return id != null && !id.isBlank() && id.length() <= 255 && id.equals(id.strip()) && !id.equals(".")
                && !id.equals("..")
                && id.codePoints()
                        .noneMatch(c -> Character.isISOControl(c) || Character.getType(c) == Character.FORMAT
                                || Character.getType(c) == Character.SURROGATE
                                || Character.getType(c) == Character.LINE_SEPARATOR
                                || Character.getType(c) == Character.PARAGRAPH_SEPARATOR || c == '/' || c == '\\'
                                || c == '?' || c == '#' || c == '%' || c == ';');
    }

    public static boolean canOfferDestination(final HttpServletRequest request, final MessageSource messages,
            final String id) {
        return canOfferDestination(request, messages, id, origins());
    }

    static boolean canOfferDestination(final HttpServletRequest request, final MessageSource messages, final String id,
            final Origins origins) {
        if (origins == null || !requestOrigin(request, origins) || !validDestination(id))
            return false;
        final var session = request.getSession(false);
        final var user = session == null ? null : (User) session.getAttribute(User.SESSION_KEY);
        if (MonitorAccess.isAnonymous(user))
            return false;
        try {
            return StartPageAccess.canAccessOperations(user,
                    key -> messages.getMessage(key, null, "", request.getLocale()))
                    && DestinationSelectionController.canRead(id, request, messages);
        } catch (final ECMWFException e) {
            return false;
        }
    }

    private MonitorAuthorization.Result authorize(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        return MonitorAuthorization.check(request, response, "/assistant", (user, path) -> StartPageAccess
                .canAccessOperations(user, key -> messages.getMessage(key, null, "", request.getLocale())));
    }

    @GetMapping("/assistant")
    public String page(final HttpServletRequest request, final HttpServletResponse response, final Model model)
            throws ECMWFException, IOException {
        final var origins = configuredOrigins.get();
        if (origins == null || !requestOrigin(request, origins)) {
            response.sendError(404);
            return null;
        }
        switch (authorize(request, response)) {
        case LOGIN:
            return "forward:/do/login";
        case LOGIN_NOAUTO:
            return "forward:/do/login?auto=false";
        case UNAUTHORIZED:
            return null;
        case ALLOWED:
            break;
        default:
            throw new IllegalStateException();
        }
        response.setHeader("Cache-Control", "no-store");
        final var destinations = request.getParameterValues("destination");
        if (destinations != null) {
            if (destinations.length != 1 || !validDestination(destinations[0])) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return null;
            }
            if (!DestinationSelectionController.canRead(destinations[0], request, messages)) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN);
                return null;
            }
            model.addAttribute("assistantDestination", destinations[0]);
        }
        response.addHeader("Content-Security-Policy", "frame-src 'self' " + origins.assistant());
        model.addAttribute("title", "OpenECPDS Assistant");
        model.addAttribute("assistantOrigin", origins.assistant().toString());
        return "assistant/index";
    }

    @PostMapping("/assistant/challenge")
    public void challenge(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException, IOException {
        final var origins = configuredOrigins.get();
        final var originHeaders = java.util.Collections.list(request.getHeaders("Origin"));
        if (origins == null || !requestOrigin(request, origins) || originHeaders.size() != 1
                || !origins.monitor().toString().equals(originHeaders.getFirst())
                || !"XMLHttpRequest".equals(request.getHeader("X-Requested-With"))) {
            response.sendError(403);
            return;
        }
        response.setHeader("Cache-Control", "no-store");
        if (authorize(request, response) != MonitorAuthorization.Result.ALLOWED) {
            response.setStatus(401);
            return;
        }
        final var challenge = MonitorMcpConfiguration.issueEmbedChallenge(request.getSession(false));
        if (challenge == null) {
            response.setStatus(401);
            return;
        }
        response.setContentType("application/json");
        response.getWriter().write("{\"challenge\":\"" + challenge + "\"}");
    }
}
