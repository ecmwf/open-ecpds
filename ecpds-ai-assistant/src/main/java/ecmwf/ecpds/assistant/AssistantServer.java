package ecmwf.ecpds.assistant;

import java.io.IOException;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.net.ssl.SSLContext;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.LogManager;
import org.eclipse.jetty.ee11.servlet.ServletContextHandler;
import org.eclipse.jetty.ee11.servlet.ServletHolder;
import org.eclipse.jetty.server.HttpConfiguration;
import org.eclipse.jetty.server.NetworkConnectionLimit;
import org.eclipse.jetty.server.HttpConnectionFactory;
import org.eclipse.jetty.server.SecureRequestCustomizer;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;
import org.eclipse.jetty.server.SslConnectionFactory;
import org.eclipse.jetty.util.ssl.SslContextFactory;
import org.eclipse.jetty.util.thread.QueuedThreadPool;

import tools.jackson.core.json.JsonFactory;
import tools.jackson.core.StreamReadConstraints;
import tools.jackson.core.StreamReadFeature;
import tools.jackson.databind.json.JsonMapper;

final class AssistantServer implements AutoCloseable {
    private static final String COOKIE = "ecpds_assistant";
    private static final String LOGIN_COOKIE = "ecpds_assistant_login";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final JsonMapper JSON = JsonMapper.builder(JsonFactory.builder()
            .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(32).maxStringLength(65536).build())
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build()).build();
    private final AssistantSettings settings;
    private final AssistantCredentials credentials;
    private final ChatEngine engine;
    private final HttpClient http;
    private final Server server;
    private final Semaphore admission;
    private final ThreadPoolExecutor workers;
    private final Map<String, Login> logins = new ConcurrentHashMap<>();
    private final Map<String, Session> sessions = new ConcurrentHashMap<>();
    private final Map<String, Conversation> conversations = new ConcurrentHashMap<>();
    private final Map<String, Rate> rates = new LinkedHashMap<>();

    private record Login(String state, String verifier, Instant expires, String chat,
            AssistantCredentials.Identity owner) {
    }

    private static final class Session {
        final String chat;
        final String mcp;
        final AssistantCredentials.Identity identity;
        final Instant expires;
        final String csrf = random();
        final AtomicBoolean busy = new AtomicBoolean();
        final AtomicBoolean revoked = new AtomicBoolean();
        volatile AtomicBoolean cancelled = new AtomicBoolean();
        volatile Future<?> running;

        Session(String chat, String mcp, AssistantCredentials.Identity identity, Instant expires) {
            this.chat = chat;
            this.mcp = mcp;
            this.identity = identity;
            this.expires = expires;
        }

        void cancel() {
            cancelled.set(true);
            var pending = running;
            if (pending != null)
                pending.cancel(true);
        }

        void revoke() {
            revoked.set(true);
            cancel();
        }
    }

    private record Conversation(String owner, Instant expires, List<ChatEngine.Message> history) {
    }

    private record Rate(Instant start, int count) {
    }

    AssistantServer(AssistantSettings settings, ChatEngine engine, SSLContext tls) throws Exception {
        this.settings = settings;
        this.engine = engine;
        credentials = new AssistantCredentials(settings);
        http = HttpClient.newBuilder().sslContext(tls).connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER).build();
        admission = new Semaphore(settings.maxConcurrent());
        workers = new ThreadPoolExecutor(settings.maxConcurrent(), settings.maxConcurrent(), 0, TimeUnit.SECONDS,
                new SynchronousQueue<>(), runnable -> {
                    var thread = new Thread(runnable, "assistant-model");
                    thread.setDaemon(true);
                    return thread;
                }, new ThreadPoolExecutor.AbortPolicy());
        var threads = new QueuedThreadPool(48, 4, 60000);
        server = new Server(threads);
        server.addBean(new NetworkConnectionLimit(64, server));
        server.setStopTimeout(10000);
        var ssl = new SslContextFactory.Server();
        ssl.setKeyStorePath(settings.keyStore().toString());
        ssl.setKeyStorePassword(AssistantSettings.secret(settings.passwordFile()));
        var configuration = new HttpConfiguration();
        configuration.setSendServerVersion(false);
        configuration.setRequestHeaderSize(32768);
        configuration.setMaxErrorDispatches(1);
        configuration.addCustomizer(new SecureRequestCustomizer());
        var connector = new ServerConnector(server, new SslConnectionFactory(ssl, "http/1.1"),
                new HttpConnectionFactory(configuration));
        connector.setHost(settings.bindAddress());
        connector.setPort(settings.port());
        connector.setIdleTimeout(15000);
        server.addConnector(connector);
        var context = new ServletContextHandler();
        context.setContextPath("/");
        context.setMaxFormContentSize(settings.maxRequestBytes());
        context.addServlet(new ServletHolder(new Routes()), "/*");
        server.setHandler(context);
    }

    void start() throws Exception {
        try {
            server.start();
        } catch (Exception exception) {
            close();
            throw exception;
        }
    }

    void join() throws InterruptedException {
        server.join();
    }

    int port() {
        return ((ServerConnector) server.getConnectors()[0]).getLocalPort();
    }

    @Override
    public void close() throws Exception {
        sessions.values().forEach(Session::revoke);
        workers.shutdownNow();
        server.stop();
        workers.awaitTermination(5, TimeUnit.SECONDS);
        http.close();
        engine.close();
        sessions.clear();
        logins.clear();
        conversations.clear();
        synchronized (rates) {
            rates.clear();
        }
    }

    private final class Routes extends HttpServlet {
        @Override
        protected void service(HttpServletRequest request, HttpServletResponse response) throws IOException {
            response.setHeader("Cache-Control", "no-store");
            response.setHeader("X-Content-Type-Options", "nosniff");
            response.setHeader("Referrer-Policy", "no-referrer");
            response.setHeader("Content-Security-Policy",
                    "default-src 'none'; script-src 'self'; style-src 'self'; connect-src 'self'; "
                            + "base-uri 'none'; frame-ancestors 'none'; form-action 'self'");
            try {
                if (!validOrigin(request)) {
                    error(response, 403, "untrusted_origin");
                    return;
                }
                for (var header : List.of("Authorization", "X-ECPDS-MCP-Authorization", "X-ECPDS-CSRF", "Content-Type",
                        "X-ECPDS-Embed-Challenge"))
                    if (java.util.Collections.list(request.getHeaders(header)).size() > 1)
                        throw new Denied(400, "duplicate_header");
                prune();
                var path = request.getRequestURI();
                var method = request.getMethod();
                if ("GET".equals(method) && "/embed".equals(path) && settings.embedEnabled()) {
                    response.setHeader("Content-Security-Policy",
                            "default-src 'none'; script-src 'self'; style-src 'self'; connect-src 'self'; "
                                    + "base-uri 'none'; frame-ancestors " + settings.monitorUrl()
                                    + "; form-action 'self'");
                    resource(response, "chat.html");
                } else if ("GET".equals(method) && Set.of("/", "/chat.js", "/chat.css").contains(path)) {
                    resource(response, "/".equals(path) ? "chat.html" : path.substring(1));
                } else if ("GET".equals(method) && "/health".equals(path)) {
                    json(response, 200, Map.of("status", "ready"));
                } else if ("GET".equals(method) && "/login".equals(path)) {
                    login(response, null, null);
                } else if ("GET".equals(method) && "/callback".equals(path)) {
                    callback(request, response);
                } else if (("/api/session".equals(path) || settings.embedEnabled() && "/api/embed/session".equals(path))
                        && "GET".equals(method)) {
                    var session = authenticate(request);
                    if ("/api/embed/session".equals(path))
                        requireEmbed(request, session);
                    else
                        requireActive(session);
                    json(response, 200,
                            Map.of("subject", session.identity.subject(), "csrf", session.csrf, "expiresAt",
                                    session.expires.toString(), "historyTurns", settings.historyTurns(), "monitorUrl",
                                    settings.monitorUrl().toString(), "mode",
                                    settings.knowledgeOnly() ? "knowledge" : "operational"));
                } else if ("/logout".equals(path) && "POST".equals(method)) {
                    var session = authenticate(request);
                    csrf(request, session);
                    session.revoke();
                    sessions.values().removeIf(value -> value == session);
                    conversations.values().removeIf(value -> value.owner().equals(session.identity.owner()));
                    cookie(response, COOKIE, "", 0);
                    json(response, 200, Map.of("loggedOut", true));
                } else if (("/api/chat".equals(path) || settings.embedEnabled() && "/api/embed/chat".equals(path))
                        && "POST".equals(method)) {
                    chat(request, response);
                } else {
                    error(response, 404, "not_found");
                }
            } catch (Denied denied) {
                error(response, denied.status, denied.code);
            } catch (IllegalArgumentException exception) {
                error(response, 401, "invalid_authorization");
            } catch (Exception exception) {
                error(response, 503, "assistant_unavailable");
            }
        }
    }

    private boolean validOrigin(HttpServletRequest request) {
        var url = settings.publicUrl();
        int port = url.getPort() < 0 ? 443 : url.getPort();
        var hosts = java.util.Collections.list(request.getHeaders("Host"));
        var origins = java.util.Collections.list(request.getHeaders("Origin"));
        return request.isSecure() && request.getServerName().equalsIgnoreCase(url.getHost())
                && request.getServerPort() == port && hosts.size() == 1
                && hosts.getFirst().equalsIgnoreCase(url.getRawAuthority()) && origins.size() <= 1
                && (origins.isEmpty() || origins.getFirst().equals(url.toString()));
    }

    private synchronized void prune() {
        var now = Instant.now();
        logins.values().removeIf(value -> !value.expires().isAfter(now));
        sessions.values().removeIf(value -> {
            if (value.expires.isAfter(now))
                return false;
            value.revoke();
            return true;
        });
        conversations.values().removeIf(value -> !value.expires().isAfter(now));
    }

    private synchronized void login(HttpServletResponse response, String chat, AssistantCredentials.Identity owner)
            throws Exception {
        if (logins.size() >= settings.maxSessions())
            throw new Denied(503, "login_capacity");
        var id = random();
        var flow = new Login(random(), random() + random(), Instant.now().plusSeconds(120), chat, owner);
        logins.put(id, flow);
        cookie(response, LOGIN_COOKIE, id, 120);
        var challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(
                MessageDigest.getInstance("SHA-256").digest(flow.verifier().getBytes(StandardCharsets.US_ASCII)));
        var parameters = Map.of("response_type", "code", "client_id", settings.clientId(), "redirect_uri",
                settings.callback(), "state", flow.state(), "code_challenge", challenge, "code_challenge_method",
                "S256", "resource", chat == null ? settings.audience() : settings.mcpAudience(), "scope",
                chat == null ? AssistantCredentials.CHAT_SCOPE : settings.knowledgeOnly()
                        ? AssistantCredentials.KNOWLEDGE_SCOPE : "ecpds:destination:read ecpds:failure:read");
        response.sendRedirect(settings.monitorUrl() + "/oauth2/authorize?" + form(parameters));
    }

    private void callback(HttpServletRequest request, HttpServletResponse response) throws Exception {
        var id = cookie(request, LOGIN_COOKIE);
        var flow = id == null ? null : logins.remove(id);
        if (flow == null || !flow.expires().isAfter(Instant.now()) || !equal(flow.state(), parameter(request, "state")))
            throw new Denied(400, "invalid_login_state");
        var code = parameter(request, "code");
        if (code == null || code.length() > 4096)
            throw new Denied(400, "invalid_code");
        var tokenRequest = HttpRequest.newBuilder(settings.monitorUrl().resolve("/oauth2/token"))
                .timeout(Duration.ofSeconds(5)).header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers
                        .ofString(form(Map.of("grant_type", "authorization_code", "client_id", settings.clientId(),
                                "redirect_uri", settings.callback(), "code", code, "code_verifier", flow.verifier(),
                                "resource", flow.chat() == null ? settings.audience() : settings.mcpAudience()))))
                .build();
        var tokenResponse = http.send(tokenRequest, BoundedHttp.bytes(32768));
        if (tokenResponse.statusCode() != 200)
            throw new Denied(401, "authorization_failed");
        var node = JSON.readTree(tokenResponse.body());
        var bearer = node.path("access_token").asText("");
        if (!"Bearer".equalsIgnoreCase(node.path("token_type").asText("")))
            throw new Denied(401, "authorization_failed");
        if (flow.chat() == null) {
            var identity = credentials.chat(bearer);
            login(response, bearer, identity);
            return;
        }
        var chatIdentity = credentials.chat(flow.chat());
        var mcpIdentity = credentials.mcp(bearer);
        if (!flow.owner().sameOwner(chatIdentity) || !chatIdentity.sameOwner(mcpIdentity))
            throw new Denied(401, "delegation_mismatch");
        var expires = chatIdentity.expiresAt().isBefore(mcpIdentity.expiresAt()) ? chatIdentity.expiresAt()
                : mcpIdentity.expiresAt();
        var session = new Session(flow.chat(), bearer, chatIdentity, expires);
        requireActive(session);
        synchronized (this) {
            var old = cookie(request, COOKIE);
            var previous = old == null ? null : sessions.remove(old);
            if (previous != null) {
                previous.revoke();
                conversations.values().removeIf(value -> value.owner().equals(previous.identity.owner()));
            }
            if (sessions.size() >= settings.maxSessions())
                throw new Denied(503, "session_capacity");
            var sessionId = random();
            sessions.put(sessionId, session);
            cookie(response, COOKIE, sessionId, (int) Duration.between(Instant.now(), expires).toSeconds());
        }
        cookie(response, LOGIN_COOKIE, "", 0);
        response.sendRedirect("/");
    }

    private Session authenticate(HttpServletRequest request) {
        var authorization = request.getHeader("Authorization");
        if (authorization != null) {
            var chat = bearer(authorization);
            var mcp = bearer(request.getHeader("X-ECPDS-MCP-Authorization"));
            var identity = credentials.chat(chat);
            var delegated = credentials.mcp(mcp);
            if (!identity.sameOwner(delegated))
                throw new Denied(401, "delegation_mismatch");
            try {
                var key = "bearer:" + Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest
                        .getInstance("SHA-256").digest((chat + "\n" + mcp).getBytes(StandardCharsets.UTF_8)));
                synchronized (this) {
                    var existing = sessions.get(key);
                    if (existing != null)
                        return existing;
                    if (sessions.size() >= settings.maxSessions())
                        throw new Denied(503, "session_capacity");
                    var result = new Session(chat, mcp, identity, identity.expiresAt().isBefore(delegated.expiresAt())
                            ? identity.expiresAt() : delegated.expiresAt());
                    sessions.put(key, result);
                    return result;
                }
            } catch (java.security.NoSuchAlgorithmException exception) {
                throw new IllegalStateException(exception);
            }
        }
        var id = cookie(request, COOKIE);
        var session = id == null ? null : sessions.get(id);
        if (session == null || session.revoked.get() || !session.expires.isAfter(Instant.now()))
            throw new Denied(401, "login_required");
        credentials.chat(session.chat);
        credentials.mcp(session.mcp);
        return session;
    }

    private void requireActive(Session session) throws Exception {
        if (session.revoked.get() || !session.expires.isAfter(Instant.now()))
            throw new Denied(401, "reauthorization_required");
        var response = http.send(
                HttpRequest.newBuilder(settings.monitorUrl().resolve("/oauth2/assistant-session"))
                        .timeout(Duration.ofSeconds(5)).header("Authorization", "Bearer " + session.chat).GET().build(),
                BoundedHttp.bytes(1024));
        if (response.statusCode() != 200 || !JSON.readTree(response.body()).path("active").asBoolean(false)) {
            session.revoke();
            sessions.values().removeIf(value -> value == session);
            conversations.values().removeIf(value -> value.owner().equals(session.identity.owner()));
            throw new Denied(401, "reauthorization_required");
        }
    }

    private void csrf(HttpServletRequest request, Session session) {
        if (request.getHeader("Authorization") == null
                && (!settings.publicUrl().toString().equals(request.getHeader("Origin"))
                        || !equal(session.csrf, request.getHeader("X-ECPDS-CSRF"))))
            throw new Denied(403, "csrf_required");
    }

    private void requireEmbed(HttpServletRequest request, Session session) throws Exception {
        var challenge = request.getHeader("X-ECPDS-Embed-Challenge");
        if (challenge == null || !challenge.matches("[A-Za-z0-9_-]{43}"))
            throw new Denied(403, "embed_binding_required");
        var response = http.send(HttpRequest.newBuilder(settings.monitorUrl().resolve("/oauth2/assistant-session"))
                .timeout(Duration.ofSeconds(5)).header("Authorization", "Bearer " + session.chat)
                .header("X-ECPDS-Embed-Challenge", challenge).GET().build(), BoundedHttp.bytes(1024));
        if (response.statusCode() != 200 || !JSON.readTree(response.body()).path("active").asBoolean(false))
            throw new Denied(403, "embed_binding_required");
    }

    private void rate(Session session) {
        synchronized (rates) {
            var now = Instant.now();
            rates.values().removeIf(value -> value.start().plusSeconds(60).isBefore(now));
            var key = session.identity.issuer() + "\n" + session.identity.subject();
            var previous = rates.get(key);
            if (previous == null && rates.size() >= settings.maxSessions() * 4
                    || previous != null && previous.count() >= settings.requestsPerMinute())
                throw new Denied(429, "user_quota");
            rates.put(key,
                    new Rate(previous == null ? now : previous.start(), previous == null ? 1 : previous.count() + 1));
        }
    }

    private void chat(HttpServletRequest request, HttpServletResponse response) throws Exception {
        var session = authenticate(request);
        csrf(request, session);
        if ("/api/embed/chat".equals(request.getRequestURI()))
            requireEmbed(request, session);
        if (request.getContentType() == null
                || !request.getContentType().toLowerCase(java.util.Locale.ROOT).split(";", 2)[0].strip()
                        .equals("application/json"))
            throw new Denied(415, "json_required");
        var body = request.getInputStream().readNBytes(settings.maxRequestBytes() + 1);
        if (body.length > settings.maxRequestBytes())
            throw new Denied(413, "request_too_large");
        tools.jackson.databind.JsonNode input;
        try {
            input = JSON.readTree(body);
        } catch (Exception exception) {
            throw new Denied(400, "invalid_json");
        }
        if (!input.isObject() || !input.path("message").isString())
            throw new Denied(400, "invalid_message");
        var text = input.path("message").asText("").strip();
        if (text.isEmpty() || text.length() > 4000)
            throw new Denied(400, "invalid_message");
        var id = input.path("conversationId").asText("");
        if (!id.isEmpty() && !id.matches("[0-9a-f-]{36}"))
            throw new Denied(400, "invalid_conversation");
        String conversationId = id.isEmpty() ? UUID.randomUUID().toString() : id;
        List<ChatEngine.Message> messages;
        synchronized (this) {
            var conversation = conversations.get(conversationId);
            if (conversation == null && !id.isEmpty()
                    || conversation != null && !conversation.owner().equals(session.identity.owner()))
                throw new Denied(404, "conversation_not_found");
            if (conversation == null && conversations.size() >= settings.maxSessions() * 2)
                throw new Denied(503, "conversation_capacity");
            messages = new ArrayList<>(conversation == null ? List.of() : conversation.history());
        }
        if (!admission.tryAcquire())
            throw new Denied(503, "assistant_busy");
        Future<ChatEngine.Reply> pending = null;
        var correlation = UUID.randomUUID().toString();
        var start = System.nanoTime();
        var outcome = "unavailable";
        boolean ownsBusy = false;
        Conversation reserved = null;
        var cancelled = new AtomicBoolean();
        try {
            if (!session.busy.compareAndSet(false, true))
                throw new Denied(409, "reply_in_progress");
            ownsBusy = true;
            rate(session);
            requireActive(session);
            if (id.isEmpty()) {
                synchronized (this) {
                    if (conversations.size() >= settings.maxSessions() * 2)
                        throw new Denied(503, "conversation_capacity");
                    reserved = new Conversation(session.identity.owner(), session.expires, List.of());
                    conversations.put(conversationId, reserved);
                }
            }
            messages.add(new ChatEngine.Message("user", text));
            response.setStatus(200);
            response.setContentType("text/event-stream");
            response.setCharacterEncoding("UTF-8");
            session.cancelled = cancelled;
            ChatEngine.Events events = (event, value) -> {
                synchronized (response) {
                    if (cancelled.get() || session.revoked.get() || !session.expires.isAfter(Instant.now()))
                        throw new IOException("Reply cancelled");
                    if (!Set.of("start", "delta", "tool", "progress", "done", "error", "ping").contains(event))
                        throw new IOException("Invalid event");
                    var bytes = JSON.writeValueAsString(value);
                    if (bytes.length() > 131072)
                        throw new IOException("Reply exceeds its limit");
                    response.getOutputStream()
                            .write(("event: " + event + "\ndata: " + bytes + "\n\n").getBytes(StandardCharsets.UTF_8));
                    response.getOutputStream().flush();
                    response.flushBuffer();
                }
            };
            events.emit("start", Map.of("conversationId", conversationId, "correlationId", correlation));
            pending = workers
                    .submit(() -> engine.chat(List.copyOf(messages), session.mcp, correlation, events, cancelled::get));
            session.running = pending;
            var deadline = Instant.now().plusSeconds(settings.timeoutSeconds());
            if (session.expires.isBefore(deadline))
                deadline = session.expires;
            ChatEngine.Reply reply;
            while (true) {
                if (!deadline.isAfter(Instant.now()))
                    throw new TimeoutException();
                try {
                    reply = pending.get(1, TimeUnit.SECONDS);
                    break;
                } catch (TimeoutException timeout) {
                    events.emit("ping", Map.of());
                }
            }
            if (reply.answer().length() > 32768 || reply.evidence().size() > settings.maxToolCalls())
                throw new IOException("Reply exceeds its limit");
            var history = new ArrayList<>(messages);
            history.add(new ChatEngine.Message("assistant", reply.answer()));
            var retain = settings.historyTurns() * 2;
            if (history.size() > retain)
                history = new ArrayList<>(history.subList(history.size() - retain, history.size()));
            var evidence = new ArrayList<Map<String, Object>>();
            for (var item : reply.evidence()) {
                if (item.json().length() > 65536)
                    throw new IOException("Evidence exceeds its limit");
                var observation = JSON.readTree(item.json());
                if (settings.knowledgeOnly()) {
                    if (!observation.isObject()
                            || !KnowledgeEvidence.valid(item.tool(), JSON.convertValue(observation, Map.class)))
                        throw new IOException("Invalid knowledge evidence");
                    evidence.add(Map.of("kind", "knowledge", "tool", item.tool(), "observation", observation));
                    continue;
                }
                if (Set.of(KnowledgeEvidence.TOOL, KnowledgeEvidence.SOURCE_TOOL).contains(item.tool()))
                    throw new IOException("Knowledge evidence is disabled");
                var destination = observation.path("destination").asText("");
                if (destination.isEmpty() || destination.length() > 256)
                    throw new IOException("Missing operational evidence identity");
                evidence.add(Map.of("kind", "operational", "tool", item.tool(), "observation", observation, "link",
                        settings.monitorUrl() + "/do/transfer/destination/"
                                + URLEncoder.encode(destination, StandardCharsets.UTF_8).replace("+", "%20")));
            }
            events.emit("done", Map.of("conversationId", conversationId, "correlationId", correlation, "answer",
                    reply.answer(), "evidence", evidence));
            synchronized (this) {
                if (!cancelled.get() && !session.revoked.get())
                    conversations.put(conversationId,
                            new Conversation(session.identity.owner(), session.expires, List.copyOf(history)));
            }
            outcome = "ok";
        } catch (Denied denied) {
            throw denied;
        } catch (Exception exception) {
            session.cancel();
            if (!response.isCommitted()) {
                error(response, 503, "assistant_unavailable");
            } else {
                synchronized (response) {
                    response.getOutputStream().write(("event: error\ndata: {\"error\":\"reply_unavailable\","
                            + "\"correlationId\":\"" + correlation + "\"}\n\n").getBytes(StandardCharsets.UTF_8));
                    response.getOutputStream().flush();
                }
            }
        } finally {
            if (pending != null && !pending.isDone())
                pending.cancel(true);
            if (reserved != null && !"ok".equals(outcome))
                conversations.remove(conversationId, reserved);
            if (ownsBusy) {
                session.running = null;
                session.busy.set(false);
            }
            admission.release();
            LogManager.getLogger(AssistantServer.class).info("chat correlation={} outcome={} durationMs={}",
                    correlation, outcome, (System.nanoTime() - start) / 1_000_000);
        }
    }

    private void resource(HttpServletResponse response, String name) throws IOException {
        response.setContentType(
                name.endsWith(".js") ? "text/javascript" : name.endsWith(".css") ? "text/css" : "text/html");
        response.setCharacterEncoding("UTF-8");
        try (var input = AssistantServer.class.getResourceAsStream("/web/" + name)) {
            if (input == null)
                throw new IOException("Missing assistant UI");
            input.transferTo(response.getOutputStream());
        }
    }

    private static String parameter(HttpServletRequest request, String name) {
        var values = request.getParameterValues(name);
        if (values == null || values.length != 1)
            return null;
        return values[0];
    }

    private static String cookie(HttpServletRequest request, String name) {
        String result = null;
        var values = request.getCookies();
        if (values == null)
            return null;
        for (var cookie : values) {
            if (cookie.getName().equals(name)) {
                if (result != null)
                    throw new Denied(400, "duplicate_cookie");
                result = cookie.getValue();
            }
        }
        return result;
    }

    private static void cookie(HttpServletResponse response, String name, String value, int age) {
        response.addHeader("Set-Cookie",
                name + "=" + value + "; Path=/; Secure; HttpOnly; SameSite=Lax; Max-Age=" + age);
    }

    private static String bearer(String header) {
        if (header == null || !header.startsWith("Bearer ") || header.length() > 16400)
            throw new Denied(401, "authorization_required");
        return header.substring(7);
    }

    private static boolean equal(String first, String second) {
        return first != null && second != null && MessageDigest.isEqual(first.getBytes(StandardCharsets.UTF_8),
                second.getBytes(StandardCharsets.UTF_8));
    }

    private static String random() {
        var bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String form(Map<String, String> fields) {
        var result = new ArrayList<String>();
        fields.forEach((key, value) -> result.add(URLEncoder.encode(key, StandardCharsets.UTF_8) + "="
                + URLEncoder.encode(value, StandardCharsets.UTF_8)));
        return String.join("&", result);
    }

    private static void error(HttpServletResponse response, int status, String code) throws IOException {
        if (!response.isCommitted())
            json(response, status, Map.of("error", code));
    }

    private static void json(HttpServletResponse response, int status, Map<String, ?> value) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getOutputStream().write(JSON.writeValueAsBytes(value));
    }

    private static final class Denied extends RuntimeException {
        final int status;
        final String code;

        Denied(int status, String code) {
            super(code);
            this.status = status;
            this.code = code;
        }
    }
}
