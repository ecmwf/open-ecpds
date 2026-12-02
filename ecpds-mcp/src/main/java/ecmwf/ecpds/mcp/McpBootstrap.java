/*
 * Licensed under the Apache License, Version 2.0.
 * ECMWF does not waive its privileges or immunities.
 */
package ecmwf.ecpds.mcp;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Duration;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.ReentrantLock;

import ecmwf.ecpds.api.OperationalApi;
import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.transport.DefaultServerTransportSecurityValidator;
import io.modelcontextprotocol.spec.McpSchema;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.Filter;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;
import org.eclipse.jetty.ee11.servlet.FilterHolder;
import org.eclipse.jetty.ee11.servlet.ServletHolder;
import org.eclipse.jetty.ee11.webapp.WebAppContext;
import org.eclipse.jetty.util.component.LifeCycle;
import org.springframework.ai.mcp.server.webmvc.transport.WebMvcStreamableServerTransportProvider;
import org.springframework.context.annotation.AnnotationConfigUtils;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.web.context.support.GenericWebApplicationContext;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.servlet.function.EntityResponse;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.ServerResponse;

/** Reflective entry point for the optional Monitor module. */
public final class McpBootstrap {
    private McpBootstrap() {
    }

    @Configuration
    @EnableWebMvc
    public static class WebConfiguration {
    }

    public static void configure(WebAppContext web, OperationalApi operations, McpHost host, Properties properties)
            throws Exception {
        Objects.requireNonNull(web);
        Objects.requireNonNull(operations);
        Objects.requireNonNull(host);
        if (web.isRunning())
            throw new IllegalStateException("MCP must be configured before Monitor starts");
        web.setThrowUnavailableOnStartupException(true);
        var settings = new Settings(properties, host, operations);
        var tools = new Tools(operations, settings);
        var specifications = new java.util.ArrayList<>(tools.specifications());
        if (settings.knowledgeEnabled) {
            var knowledge = new KnowledgeTools(settings.knowledgeFile, settings.knowledgeRevision,
                    settings.knowledgeDigest);
            specifications.add(knowledge.specification(tools));
            specifications.add(knowledge.sourceSpecification(tools));
        }
        var owners = new SessionOwners(settings);
        GenericWebApplicationContext application = new GenericWebApplicationContext();
        GenericWebApplicationContext issuerApplication = null;
        io.modelcontextprotocol.server.McpSyncServer server = null;
        try {
            var mapper = new SafeMapper();
            var transport = WebMvcStreamableServerTransportProvider.builder().jsonMapper(mapper).mcpEndpoint("/")
                    .maxSessions(settings.maxSessions).sessionIdleTimeout(Duration.ofSeconds(settings.idle))
                    .disallowDelete(true)
                    .contextExtractor(request -> McpTransportContext
                            .create(Map.of(Tools.ACCESS, request.servletRequest().getAttribute(Tools.ACCESS))))
                    .securityValidator(DefaultServerTransportSecurityValidator.builder().allowedHost(settings.authority)
                            .allowedOrigin(settings.publicUrl).build())
                    .build();
            server = McpServer.sync(transport).jsonMapper(mapper).requestTimeout(Duration.ofSeconds(settings.timeout))
                    .serverInfo("open-ecpds", "1")
                    .capabilities(McpSchema.ServerCapabilities.builder().tools(false).build()).tools(specifications)
                    .build();
            AnnotationConfigUtils.registerAnnotationConfigProcessors(application);
            application.registerBean(WebConfiguration.class);
            application.registerBean("mcpRouter", RouterFunction.class,
                    () -> transport.getRouterFunction().filter((request, next) -> sanitize(next.handle(request))));
            var servlet = new ServletHolder("ecpds-mcp", new DispatcherServlet(application));
            servlet.setAsyncSupported(true);
            servlet.setInitOrder(1);
            var admission = new ReentrantLock();
            var filter = new FilterHolder((Filter) (request, response, chain) -> {
                var req = (HttpServletRequest) request;
                var res = (HttpServletResponse) response;
                if (!validHost(req, settings)) {
                    res.sendError(403);
                    return;
                }
                res.setHeader("Cache-Control", "no-store");
                if (req.getQueryString() != null && req.getQueryString().length() > settings.maxBytes) {
                    res.sendError(414);
                    return;
                }
                var headers = java.util.Collections.list(req.getHeaders("Authorization"));
                if (headers.size() != 1 || !headers.getFirst().startsWith("Bearer ")
                        || headers.getFirst().length() > 8200) {
                    unauthorized(res, settings);
                    return;
                }
                String bearer = headers.getFirst().substring(7);
                org.springframework.security.oauth2.jwt.Jwt jwt;
                try {
                    jwt = settings.authenticate(bearer);
                } catch (OperationalApi.ApiException failure) {
                    if (failure.error() == OperationalApi.Error.UNAVAILABLE
                            || failure.error() == OperationalApi.Error.TIMEOUT)
                        res.sendError(503);
                    else
                        unauthorized(res, settings);
                    return;
                } catch (RuntimeException invalid) {
                    unauthorized(res, settings);
                    return;
                }
                var scopes = java.util.Set
                        .copyOf(java.util.Arrays.asList(jwt.getClaimAsString("scope").trim().split("\\s+")));
                req.setAttribute(Tools.ACCESS, new Tools.Access(bearer, scopes));
                HttpServletRequest bounded = normalizedHost(req, settings);
                if ("POST".equals(req.getMethod())) {
                    if (req.getContentLengthLong() > settings.maxBytes) {
                        res.sendError(413);
                        return;
                    }
                    var bytes = req.getInputStream().readNBytes(settings.maxBytes + 1);
                    if (bytes.length > settings.maxBytes) {
                        res.sendError(413);
                        return;
                    }
                    bounded = new BufferedRequest(bounded, bytes);
                }
                String mcpPath = req.getContextPath() + "/mcp";
                boolean mcp = req.getRequestURI().equals(mcpPath) || req.getRequestURI().startsWith(mcpPath + "/");
                var sessions = java.util.Collections.list(req.getHeaders("Mcp-Session-Id"));
                if (mcp && sessions.size() > 1) {
                    res.sendError(400);
                    return;
                }
                String session = sessions.isEmpty() ? null : sessions.getFirst();
                var owner = SessionOwners.owner(jwt, settings);
                if (mcp && session != null && !session.isBlank()) {
                    int status = owners.check(session, owner);
                    if (status != 200) {
                        res.sendError(status);
                        return;
                    }
                }
                if (mcp && "POST".equals(req.getMethod()) && (session == null || session.isBlank())) {
                    if (!admission.tryLock()) {
                        res.sendError(503);
                        return;
                    }
                    try {
                        if (!owners.reserve()) {
                            res.sendError(503);
                            return;
                        }
                        var reserved = new AtomicBoolean(true);
                        var wrapped = new HttpServletResponseWrapper(res) {
                            private void capture(String name, String value) {
                                if ("Mcp-Session-Id".equalsIgnoreCase(name)) {
                                    if (!reserved.compareAndSet(true, false))
                                        throw new IllegalStateException("Session admission already completed");
                                    try {
                                        owners.commit(value, owner);
                                    } catch (RuntimeException failure) {
                                        owners.release();
                                        throw failure;
                                    }
                                }
                            }

                            @Override
                            public void setHeader(String name, String value) {
                                capture(name, value);
                                super.setHeader(name, value);
                            }

                            @Override
                            public void addHeader(String name, String value) {
                                capture(name, value);
                                super.addHeader(name, value);
                            }
                        };
                        try {
                            chain.doFilter(bounded, wrapped);
                        } finally {
                            if (reserved.compareAndSet(true, false))
                                owners.release();
                        }
                    } finally {
                        admission.unlock();
                    }
                } else
                    chain.doFilter(bounded, response);
            });
            filter.setAsyncSupported(true);
            web.addFilter(filter, "/mcp/*", EnumSet.of(DispatcherType.REQUEST));
            web.addFilter(filter, "/api/operations/v1/destinations/*", EnumSet.of(DispatcherType.REQUEST));
            web.addServlet(servlet, "/mcp/*");
            web.addServlet(new ServletHolder("ecpds-operations", new OperationsServlet(tools)),
                    "/api/operations/v1/destinations/*");
            var metadata = new ServletHolder("ecpds-mcp-metadata", new HttpServlet() {
                @Override
                protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
                    if (!validHost(request, settings)) {
                        response.sendError(403);
                        return;
                    }
                    response.setHeader("Cache-Control", "no-store");
                    response.setContentType("application/json");
                    var scopes = new java.util.ArrayList<>(
                            java.util.List.of(OperationalApi.DESTINATION_SCOPE, OperationalApi.FAILURE_SCOPE));
                    if (settings.knowledgeEnabled)
                        scopes.add(Settings.KNOWLEDGE_SCOPE);
                    response.getWriter()
                            .write(new com.fasterxml.jackson.databind.ObjectMapper()
                                    .writeValueAsString(Map.of("resource", settings.resource, "authorization_servers",
                                            java.util.List.of(settings.issuer), "scopes_supported", scopes,
                                            "bearer_methods_supported", java.util.List.of("header"))));
                }
            });
            web.addServlet(metadata, "/.well-known/oauth-protected-resource/mcp/");
            web.setAttribute("ecpds.mcp.personalTokens", settings.personalTokensEnabled);
            if (settings.mode.equals("builtin")) {
                issuerApplication = new GenericWebApplicationContext();
                issuerApplication.setServletContext(web.getServletContext());
                AnnotationConfigUtils.registerAnnotationConfigProcessors(issuerApplication);
                issuerApplication.registerBean(Settings.class, () -> settings);
                issuerApplication.registerBean(BuiltinIssuer.class);
                issuerApplication.refresh();
                var tokenExchange = new ReentrantLock();
                var guard = new FilterHolder((Filter) (request, response, chain) -> {
                    var req = (HttpServletRequest) request;
                    var res = (HttpServletResponse) response;
                    if (!validHost(req, settings)) {
                        res.sendError(403);
                        return;
                    }
                    res.setHeader("Cache-Control", "no-store");
                    if (req.getQueryString() != null && req.getQueryString().length() > settings.maxBytes) {
                        res.sendError(414);
                        return;
                    }
                    if ("POST".equals(req.getMethod())
                            && (req.getContentLengthLong() < 0 || req.getContentLengthLong() > settings.maxBytes
                                    || req.getHeader("Transfer-Encoding") != null)) {
                        res.sendError(413);
                        return;
                    }
                    if (("/oauth2/authorize".equals(req.getRequestURI()) && "GET".equals(req.getMethod()))
                            || ("/oauth2/token".equals(req.getRequestURI()) && "POST".equals(req.getMethod()))) {
                        var resources = req.getParameterValues("resource");
                        if (resources != null && (resources.length != 1 || resources[0].isBlank())) {
                            res.setStatus(400);
                            res.setContentType("application/json");
                            res.getWriter().write("{\"error\":\"invalid_target\"}");
                            return;
                        }
                    }
                    if ("POST".equals(req.getMethod()) && "/oauth2/token".equals(req.getRequestURI())) {
                        if (!tokenExchange.tryLock()) {
                            res.sendError(503);
                            return;
                        }
                        try {
                            chain.doFilter(request, response);
                        } finally {
                            tokenExchange.unlock();
                        }
                    } else
                        chain.doFilter(request, response);
                });
                guard.setAsyncSupported(true);
                web.addFilter(guard, "/oauth2/*", EnumSet.of(DispatcherType.REQUEST));
                web.addFilter(guard, "/.well-known/*", EnumSet.of(DispatcherType.REQUEST));
                var security = new FilterHolder(issuerApplication.getBean("springSecurityFilterChain", Filter.class));
                security.setAsyncSupported(true);
                web.addFilter(security, "/oauth2/*", EnumSet.of(DispatcherType.REQUEST));
                web.addFilter(security, "/.well-known/*", EnumSet.of(DispatcherType.REQUEST));
                var issuerServlet = new ServletHolder("ecpds-mcp-issuer", new HttpServlet() {
                });
                web.addServlet(new ServletHolder("ecpds-assistant-session", new HttpServlet() {
                    @Override
                    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
                        var headers = java.util.Collections.list(request.getHeaders("Authorization"));
                        try {
                            if (headers.size() != 1 || !headers.getFirst().startsWith("Bearer ")
                                    || headers.getFirst().length() > 8200)
                                throw new IllegalArgumentException("Invalid bearer");
                            var identity = settings.authenticateAssistant(headers.getFirst().substring(7));
                            var challenges = java.util.Collections.list(request.getHeaders("X-ECPDS-Embed-Challenge"));
                            if (challenges.size() > 1 || !challenges.isEmpty()
                                    && !settings.host.consumeAssistantEmbedChallenge(challenges.getFirst(),
                                            identity.getSubject(), identity.getClaimAsString("session_binding")))
                                throw new IllegalArgumentException("Invalid embed challenge");
                        } catch (RuntimeException invalid) {
                            response.setStatus(401);
                            response.setHeader("WWW-Authenticate", "Bearer");
                            response.setContentType("application/json");
                            response.getWriter().write("{\"error\":\"invalid_token\"}");
                            return;
                        }
                        response.setContentType("application/json");
                        response.getWriter().write("{\"active\":true}");
                    }
                }), "/oauth2/assistant-session");
                web.addServlet(issuerServlet, "/oauth2/*");
                web.addServlet(issuerServlet, "/.well-known/oauth-authorization-server");
            }
            var finalServer = server;
            var finalIssuerApplication = issuerApplication;
            var closed = new AtomicBoolean();
            web.addEventListener(new LifeCycle.Listener() {
                private void close() {
                    if (closed.compareAndSet(false, true)) {
                        try {
                            finalServer.closeGracefully();
                        } finally {
                            try {
                                application.close();
                            } finally {
                                try {
                                    if (finalIssuerApplication != null)
                                        finalIssuerApplication.close();
                                } finally {
                                    tools.close();
                                    owners.clear();
                                }
                            }
                        }
                    }
                }

                @Override
                public void lifeCycleFailure(LifeCycle ignored, Throwable failure) {
                    close();
                }

                @Override
                public void lifeCycleStopping(LifeCycle ignored) {
                    close();
                }
            });
        } catch (Exception | Error failure) {
            if (server != null)
                server.close();
            application.close();
            if (issuerApplication != null)
                issuerApplication.close();
            tools.close();
            owners.clear();
            throw failure;
        }
    }

    private static ServerResponse sanitize(ServerResponse response) {
        if (!(response instanceof EntityResponse<?> entity) || !(entity.entity() instanceof Throwable))
            return response;
        var body = new LinkedHashMap<String, Object>();
        body.put("jsonrpc", "2.0");
        body.put("id", null);
        body.put("error", Map.of("code", response.statusCode().is5xxServerError() ? -32000 : -32600, "message",
                response.statusCode().is5xxServerError() ? "MCP service unavailable" : "Invalid MCP request"));
        return ServerResponse.status(response.statusCode()).headers(headers -> headers.addAll(response.headers()))
                .contentType(MediaType.APPLICATION_JSON).body(body);
    }

    private static boolean validHost(HttpServletRequest request, Settings settings) {
        var hosts = java.util.Collections.list(request.getHeaders("Host"));
        var origins = java.util.Collections.list(request.getHeaders("Origin"));
        if (!request.isSecure()
                || !(origins.isEmpty() || (origins.size() == 1 && settings.publicUrl.equals(origins.getFirst())))
                || hosts.size() > 1 || (!hosts.isEmpty() && !settings.authority.equalsIgnoreCase(hosts.getFirst()))) {
            return false;
        }
        try {
            var publicUri = java.net.URI.create(settings.publicUrl);
            var expectedHost = unbracket(publicUri.getHost());
            int expectedPort = publicUri.getPort() < 0 ? 443 : publicUri.getPort();
            if (!expectedHost.equalsIgnoreCase(unbracket(request.getServerName()))
                    || request.getServerPort() != expectedPort)
                return false;
            if (!"HTTP/2.0".equals(request.getProtocol()))
                return hosts.size() == 1;
            var jetty = org.eclipse.jetty.ee11.servlet.ServletContextRequest.getServletContextRequest(request);
            var authority = jetty.getHttpURI().getAuthority();
            return authority != null && settings.authority.equalsIgnoreCase(authority);
        } catch (RuntimeException invalid) {
            return false;
        }
    }

    private static String unbracket(String host) {
        return host != null && host.startsWith("[") && host.endsWith("]") ? host.substring(1, host.length() - 1) : host;
    }

    private static HttpServletRequest normalizedHost(HttpServletRequest request, Settings settings) {
        if (!"HTTP/2.0".equals(request.getProtocol()) || request.getHeader("Host") != null)
            return request;
        return new HttpServletRequestWrapper(request) {
            @Override
            public String getHeader(String name) {
                return "Host".equalsIgnoreCase(name) ? settings.authority : super.getHeader(name);
            }

            @Override
            public java.util.Enumeration<String> getHeaders(String name) {
                return "Host".equalsIgnoreCase(name)
                        ? java.util.Collections.enumeration(java.util.List.of(settings.authority))
                        : super.getHeaders(name);
            }

            @Override
            public java.util.Enumeration<String> getHeaderNames() {
                var names = java.util.Collections.list(super.getHeaderNames());
                if (names.stream().noneMatch(name -> "Host".equalsIgnoreCase(name)))
                    names.add("Host");
                return java.util.Collections.enumeration(names);
            }
        };
    }

    private static void unauthorized(HttpServletResponse response, Settings settings) throws IOException {
        response.setHeader("WWW-Authenticate",
                "Bearer resource_metadata=\"" + settings.publicUrl + "/.well-known/oauth-protected-resource/mcp/\"");
        response.sendError(401);
    }

    private static final class BufferedRequest extends HttpServletRequestWrapper {
        private final byte[] bytes;

        BufferedRequest(HttpServletRequest request, byte[] bytes) {
            super(request);
            this.bytes = bytes;
        }

        @Override
        public int getContentLength() {
            return bytes.length;
        }

        @Override
        public long getContentLengthLong() {
            return bytes.length;
        }

        @Override
        public ServletInputStream getInputStream() {
            var input = new ByteArrayInputStream(bytes);
            return new ServletInputStream() {
                @Override
                public int read() {
                    return input.read();
                }

                @Override
                public boolean isFinished() {
                    return input.available() == 0;
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener listener) {
                    throw new UnsupportedOperationException();
                }
            };
        }
    }
}
