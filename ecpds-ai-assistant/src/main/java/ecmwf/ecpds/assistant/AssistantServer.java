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
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final JsonMapper JSON = JsonMapper.builder(JsonFactory.builder()
            .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(32).maxStringLength(65536).build())
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build()).build();
    private final AssistantSettings settings;
    private final ChatEngine engine;
    private final HttpClient http;
    private final Server server;
    private final Semaphore admission;
    private final ThreadPoolExecutor workers;
    private final Map<String, Session> sessions = new ConcurrentHashMap<>();
    private final Map<String, Conversation> conversations = new ConcurrentHashMap<>();
    private final Map<String, Rate> rates = new LinkedHashMap<>();

    private static final class Session {
        final String token;
        final String subject;
        final Instant expires;
        final String csrf = random();
        final AtomicBoolean busy = new AtomicBoolean();
        final AtomicBoolean revoked = new AtomicBoolean();
        volatile AtomicBoolean cancelled = new AtomicBoolean();
        volatile Future<?> running;

        Session(String token, String subject, Instant expires) {
            this.token = token;
            this.subject = subject;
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
        sessions.values().forEach(value -> {
            value.revoke();
            revokeRemote(value);
        });
        workers.shutdownNow();
        server.stop();
        workers.awaitTermination(5, TimeUnit.SECONDS);
        http.close();
        engine.close();
        sessions.clear();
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
                for (var header : List.of("Authorization", "X-ECPDS-CSRF", "Content-Type",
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
                } else if ("GET".equals(method) && Set.of("/chat.js", "/chat.css").contains(path)) {
                    resource(response, path.substring(1));
                } else if ("GET".equals(method) && "/health".equals(path)) {
                    json(response, 200, Map.of("status", "ready"));
                } else if (settings.embedEnabled() && "GET".equals(method) && "/api/embed/config".equals(path)) {
                    json(response, 200, Map.of("monitorUrl", settings.monitorUrl().toString()));
                } else if (settings.embedEnabled() && "/api/embed/session".equals(path) && "GET".equals(method)) {
                    var session = embedSession(request, response);
                    json(response, 200,
                            Map.of("subject", session.subject, "csrf", session.csrf, "expiresAt",
                                    session.expires.toString(), "historyTurns", settings.historyTurns(), "monitorUrl",
                                    settings.monitorUrl().toString(), "mode",
                                    settings.knowledgeOnly() ? "knowledge" : "operational"));
                } else if ("/logout".equals(path) && "POST".equals(method)) {
                    var session = authenticate(request);
                    csrf(request, session);
                    session.revoke();
                    sessions.values().removeIf(value -> value == session);
                    conversations.values().removeIf(value -> value.owner().equals(session.subject));
                    revokeRemote(session);
                    cookie(response, COOKIE, "", 0);
                    json(response, 200, Map.of("loggedOut", true));
                } else if (settings.embedEnabled() && "/api/embed/chat".equals(path)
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
        sessions.values().removeIf(value -> {
            if (value.expires.isAfter(now))
                return false;
            value.revoke();
            revokeRemote(value);
            return true;
        });
        conversations.values().removeIf(value -> !value.expires().isAfter(now));
    }

    /** Best effort: ask the Monitor to revoke the session token; never blocks or fails the caller. */
    private void revokeRemote(Session session) {
        try {
            http.sendAsync(HttpRequest.newBuilder(settings.monitorUrl().resolve("/assistant/session"))
                    .timeout(Duration.ofSeconds(5)).header("Authorization", "Bearer " + session.token).DELETE()
                    .build(), BoundedHttp.bytes(1024)).exceptionally(failure -> null);
        } catch (Exception ignored) {
            // The token expires by itself.
        }
    }

    private Session authenticate(HttpServletRequest request) {
        var id = cookie(request, COOKIE);
        var session = id == null ? null : sessions.get(id);
        if (session == null || session.revoked.get() || !session.expires.isAfter(Instant.now()))
            throw new Denied(401, "login_required");
        return session;
    }

    private void dropSession(Session session) {
        session.revoke();
        sessions.values().removeIf(value -> value == session);
        conversations.values().removeIf(value -> value.owner().equals(session.subject));
    }

    private void requireActive(Session session) throws Exception {
        if (session.revoked.get() || !session.expires.isAfter(Instant.now()))
            throw new Denied(401, "reauthorization_required");
        var response = http.send(
                HttpRequest.newBuilder(settings.monitorUrl().resolve("/assistant/session"))
                        .timeout(Duration.ofSeconds(5)).header("Authorization", "Bearer " + session.token).GET().build(),
                BoundedHttp.bytes(1024));
        if (response.statusCode() != 200) {
            dropSession(session);
            throw new Denied(401, "reauthorization_required");
        }
    }

    private void csrf(HttpServletRequest request, Session session) {
        if (!settings.publicUrl().toString().equals(request.getHeader("Origin"))
                || !equal(session.csrf, request.getHeader("X-ECPDS-CSRF")))
            throw new Denied(403, "csrf_required");
    }

    /** Returns the live cookie session or redeems the Monitor challenge into a new one. */
    private Session embedSession(HttpServletRequest request, HttpServletResponse response) throws Exception {
        var id = cookie(request, COOKIE);
        var existing = id == null ? null : sessions.get(id);
        if (existing != null && !existing.revoked.get() && existing.expires.isAfter(Instant.now())) {
            try {
                requireActive(existing);
                return existing;
            } catch (Denied denied) {
                // Fall through: the Monitor session ended or changed, try the challenge.
            }
        }
        var challenge = request.getHeader("X-ECPDS-Embed-Challenge");
        if (challenge == null || !challenge.matches("[A-Za-z0-9_-]{43}"))
            throw new Denied(403, "embed_binding_required");
        var redeemed = http.send(HttpRequest.newBuilder(settings.monitorUrl().resolve("/assistant/session"))
                .timeout(Duration.ofSeconds(5)).header("X-ECPDS-Embed-Challenge", challenge)
                .POST(HttpRequest.BodyPublishers.noBody()).build(), BoundedHttp.bytes(4096));
        int status = redeemed.statusCode();
        if (status == 401 || status == 403)
            throw new Denied(403, "embed_binding_required");
        if (status != 200)
            throw new Denied(503, "assistant_unavailable");
        var node = JSON.readTree(redeemed.body());
        var token = node.path("token").asText("");
        var subject = node.path("subject").asText("");
        Instant expires;
        try {
            expires = Instant.parse(node.path("expiresAt").asText(""));
        } catch (java.time.format.DateTimeParseException exception) {
            throw new Denied(503, "assistant_unavailable");
        }
        if (!token.matches("ecpds_pat_[A-Za-z0-9_-]{22}\\.[A-Za-z0-9_-]{43}") || subject.isEmpty()
                || subject.length() > 256 || !expires.isAfter(Instant.now()))
            throw new Denied(503, "assistant_unavailable");
        var session = new Session(token, subject, expires);
        synchronized (this) {
            if (existing != null) {
                sessions.values().removeIf(value -> value == existing);
                existing.revoke();
                revokeRemote(existing);
                conversations.values().removeIf(value -> value.owner().equals(existing.subject));
            }
            if (sessions.size() >= settings.maxSessions())
                throw new Denied(503, "session_capacity");
            var sessionId = random();
            sessions.put(sessionId, session);
            cookie(response, COOKIE, sessionId, (int) Math.max(1, Duration.between(Instant.now(), expires).toSeconds()));
        }
        return session;
    }

    private void rate(Session session) {
        synchronized (rates) {
            var now = Instant.now();
            rates.values().removeIf(value -> value.start().plusSeconds(60).isBefore(now));
            var key = session.subject;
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
                    || conversation != null && !conversation.owner().equals(session.subject))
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
                    reserved = new Conversation(session.subject, session.expires, List.of());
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
                    .submit(() -> engine.chat(List.copyOf(messages), session.token, correlation, events, cancelled::get));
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
                if (KnowledgeEvidence.isKnowledgeTool(item.tool())) {
                    if (!observation.isObject()
                            || !KnowledgeEvidence.valid(item.tool(), JSON.convertValue(observation, Map.class)))
                        throw new IOException("Invalid knowledge evidence");
                    evidence.add(Map.of("kind", "knowledge", "tool", item.tool(), "observation", observation));
                    continue;
                }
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
                            new Conversation(session.subject, session.expires, List.copyOf(history)));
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

    private static boolean equal(String first, String second) {
        return first != null && second != null && MessageDigest.isEqual(first.getBytes(StandardCharsets.UTF_8),
                second.getBytes(StandardCharsets.UTF_8));
    }

    private static String random() {
        var bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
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
