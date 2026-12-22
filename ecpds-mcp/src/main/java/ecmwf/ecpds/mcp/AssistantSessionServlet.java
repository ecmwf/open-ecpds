/*
 * Licensed under the Apache License, Version 2.0.
 * ECMWF does not waive its privileges or immunities.
 */
package ecmwf.ecpds.mcp;

import java.io.IOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import ecmwf.ecpds.api.OperationalApi;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Short-lived, web-session-bound tokens for the assistant widget. A token is minted against a single-use embed
 * challenge issued to a signed-in web session, is only valid while that session stays signed in, and is revoked at
 * the Master on request.
 */
final class AssistantSessionServlet extends HttpServlet {
    static final String CHALLENGE_HEADER = "X-ECPDS-Embed-Challenge";
    private static final ObjectMapper JSON = new ObjectMapper();
    private final Settings settings;
    private final OperationalApi operations;

    AssistantSessionServlet(Settings settings, OperationalApi operations) {
        this.settings = settings;
        this.operations = operations;
    }

    @Override
    protected void service(HttpServletRequest request, HttpServletResponse response)
            throws jakarta.servlet.ServletException, IOException {
        if (!McpBootstrap.validHost(request, settings)) {
            McpBootstrap.reject(response, 403);
            return;
        }
        response.setHeader("Cache-Control", "no-store");
        super.service(request, response);
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (request.getHeader("Authorization") != null) {
            McpBootstrap.reject(response, 400);
            return;
        }
        var challenges = Collections.list(request.getHeaders(CHALLENGE_HEADER));
        if (challenges.size() != 1 || challenges.getFirst().length() > 128) {
            invalid(response);
            return;
        }
        var owner = settings.host.consumeAssistantChallenge(challenges.getFirst());
        if (owner.isEmpty() || !Settings.identifier(owner.get().subject()) || owner.get().binding() == null
                || !settings.host.isSessionActive(owner.get().subject(), owner.get().binding())) {
            invalid(response);
            return;
        }
        var subject = owner.get().subject();
        var binding = owner.get().binding();
        if (!settings.assistantSessions.hasRoom(subject)) {
            McpBootstrap.reject(response, 429);
            return;
        }
        ecmwf.ecpds.api.PersonalTokens.Issued issued;
        try {
            issued = operations.issueAssistantSession(subject, settings.assistantSeconds, settings.resource);
        } catch (OperationalApi.ApiException failure) {
            McpBootstrap.reject(response, switch (failure.error()) {
            case FORBIDDEN -> 403;
            case INVALID_ARGUMENT -> 429;
            default -> 503;
            });
            return;
        } catch (RuntimeException failure) {
            McpBootstrap.reject(response, 503);
            return;
        }
        if (issued == null || issued.token() == null || issued.secret() == null) {
            McpBootstrap.reject(response, 503);
            return;
        }
        var token = issued.token();
        if (!settings.assistantSessions.add(token.id(), subject, binding, token.expiresAt())) {
            revoke(subject, token.id());
            McpBootstrap.reject(response, 429);
            return;
        }
        var body = new LinkedHashMap<String, Object>();
        body.put("token", issued.secret());
        body.put("subject", subject);
        body.put("expiresAt", token.expiresAt().toString());
        write(response, 200, body);
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        var bearer = bearer(request);
        if (bearer == null) {
            McpBootstrap.unauthorized(response);
            return;
        }
        Settings.Principal principal;
        try {
            principal = settings.authenticate(bearer);
        } catch (OperationalApi.ApiException failure) {
            if (failure.error() == OperationalApi.Error.UNAVAILABLE || failure.error() == OperationalApi.Error.TIMEOUT)
                McpBootstrap.reject(response, 503);
            else
                McpBootstrap.unauthorized(response);
            return;
        } catch (RuntimeException invalid) {
            McpBootstrap.unauthorized(response);
            return;
        }
        if (!principal.assistant()) {
            McpBootstrap.unauthorized(response);
            return;
        }
        write(response, 200, Map.of("subject", principal.subject(), "expiresAt", principal.expiresAt().toString()));
    }

    @Override
    protected void doDelete(HttpServletRequest request, HttpServletResponse response) throws IOException {
        var bearer = request.getHeaders("Authorization").hasMoreElements() ? bearer(request) : null;
        if (bearer == null || !bearer.matches("ecpds_pat_[A-Za-z0-9_-]{22}\\.[A-Za-z0-9_-]{43}")) {
            McpBootstrap.unauthorized(response);
            return;
        }
        try {
            // Possession is proven by the Master's verification; unknown or already revoked tokens are a no-op.
            var identity = operations.authenticatePersonalToken(bearer);
            if (identity != null && ecmwf.ecpds.api.PersonalTokens.ASSISTANT_CLIENT.equals(identity.clientId())) {
                revoke(identity.subject(), identity.tokenId());
                settings.assistantSessions.remove(identity.tokenId());
            }
        } catch (OperationalApi.ApiException failure) {
            if (failure.error() == OperationalApi.Error.UNAVAILABLE || failure.error() == OperationalApi.Error.TIMEOUT) {
                McpBootstrap.reject(response, 503);
                return;
            }
        } catch (RuntimeException ignored) {
            // idempotent
        }
        response.setStatus(204);
    }

    private void revoke(String subject, String id) {
        try {
            operations.revokeAssistantSession(subject, id);
        } catch (RuntimeException ignored) {
            // The token expires on its own.
        }
    }

    private static String bearer(HttpServletRequest request) {
        var headers = Collections.list(request.getHeaders("Authorization"));
        if (headers.size() != 1 || !headers.getFirst().startsWith("Bearer ") || headers.getFirst().length() > 8200)
            return null;
        return headers.getFirst().substring(7);
    }

    private static void invalid(HttpServletResponse response) throws IOException {
        response.setStatus(401);
        response.setContentType("application/json");
        response.getWriter().write("{\"error\":\"invalid_challenge\"}");
    }

    private static void write(HttpServletResponse response, int status, Object body) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.getWriter().write(JSON.writeValueAsString(body));
    }
}
