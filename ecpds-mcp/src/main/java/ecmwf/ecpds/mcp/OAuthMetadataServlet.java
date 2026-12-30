/*
 * Licensed under the Apache License, Version 2.0.
 * ECMWF does not waive its privileges or immunities.
 */
package ecmwf.ecpds.mcp;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * {@code GET /.well-known/oauth-protected-resource/mcp/}: the protected resource metadata of RFC 9728. It tells an MCP
 * client which authorization server issues the access tokens this server accepts and which scope to ask for, so that
 * the client can open the sign-in of the identity provider by itself. It needs no token and reveals nothing but what the
 * client needs to sign in; it is only served when {@code oauth.issuer} is set.
 */
final class OAuthMetadataServlet extends HttpServlet {
    static final String PATH = "/.well-known/oauth-protected-resource";

    private final ObjectMapper json = new ObjectMapper();
    private final Map<String, Object> body;

    OAuthMetadataServlet(Settings settings) {
        this(settings.resource, settings.oauthIssuer, settings.oauthScope);
    }

    OAuthMetadataServlet(String resource, String issuer, String scope) {
        body = body(resource, issuer, scope);
    }

    /** The document, shared with the tests. */
    static Map<String, Object> body(String resource, String issuer, String scope) {
        var body = new LinkedHashMap<String, Object>();
        body.put("resource", resource);
        body.put("authorization_servers", List.of(issuer));
        body.put("scopes_supported", List.of(scope));
        body.put("bearer_methods_supported", List.of("header"));
        body.put("resource_name", "OpenECPDS");
        return body;
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setContentType("application/json");
        response.setHeader("X-Content-Type-Options", "nosniff");
        var path = request.getPathInfo();
        if (!request.getParameterMap().isEmpty() || request.getContentLengthLong() > 0
                || path != null && !path.equals("/mcp") && !path.equals("/mcp/")) {
            response.setStatus(404);
            json.writeValue(response.getOutputStream(), Map.of("error", Map.of("code", "NOT_FOUND")));
            return;
        }
        response.setHeader("Cache-Control", "public, max-age=300");
        response.setStatus(200);
        json.writeValue(response.getOutputStream(), body);
    }
}
