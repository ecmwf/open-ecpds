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

import java.io.ByteArrayInputStream;
import java.lang.ref.WeakReference;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import org.eclipse.jetty.ee11.webapp.WebAppContext;

import ecmwf.common.technical.Cnf;
import ecmwf.ecpds.api.OperationalApi;
import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.services.users.MonitorAccess;

/** Optional boundary: ordinary Monitor launches never load Spring AI or OAuth. */
public final class MonitorMcpConfiguration {
    public static final String SESSION_BINDING = "ecpds.mcp.binding";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final ConcurrentHashMap<String, EmbedChallenge> embedChallenges = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, WeakReference<HttpSession>> sessions = new ConcurrentHashMap<>();
    private final ThreadPoolExecutor identities = new ThreadPoolExecutor(2, 2, 0, TimeUnit.MILLISECONDS,
            new SynchronousQueue<>(), task -> {
                final var thread = new Thread(task, "monitor-mcp-identity");
                thread.setDaemon(true);
                return thread;
            }, new ThreadPoolExecutor.AbortPolicy());

    record Binding(String subject, String id) {
    }

    private record EmbedChallenge(WeakReference<HttpSession> session, Binding binding, Instant expires) {
    }

    private MonitorMcpConfiguration() {
    }

    static void configure(final WebAppContext web) throws Exception {
        if (!Cnf.at("Mcp", "enabled", false))
            return;
        final var configuration = Cnf.at("Mcp", "configurationFile");
        final var settings = new Properties();
        try (var input = Files.newInputStream(Path.of(configuration))) {
            final var bytes = input.readNBytes(65537);
            if (bytes.length > 65536)
                throw new IllegalArgumentException("MCP configuration is too large");
            settings.load(new ByteArrayInputStream(bytes));
        }
        final var hostClass = Class.forName("ecmwf.ecpds.mcp.McpHost");
        final var owner = new MonitorMcpConfiguration();
        final var host = Proxy.newProxyInstance(hostClass.getClassLoader(), new Class<?>[] { hostClass },
                (proxy, method, args) -> switch (method.getName()) {
                case "authenticatedSubject" -> owner.subject((HttpServletRequest) args[0]);
                case "sessionBinding" -> owner.binding((HttpServletRequest) args[0]);
                case "isSessionActive" -> owner.active((String) args[0], (String) args[1]);
                case "consumeAssistantEmbedChallenge" -> consumeEmbedChallenge((String) args[0], (String) args[1],
                        (String) args[2]);
                case "requireLogin" -> {
                    final var request = (HttpServletRequest) args[0];
                    final var response = (HttpServletResponse) args[1];
                    final var uri = request.getRequestURI();
                    if (!uri.startsWith("/oauth2/")
                            || request.getQueryString() != null && request.getQueryString().length() > 8192) {
                        response.sendError(400);
                    } else {
                        request.getSession().setAttribute(MonitorAccess.RETURN_AFTER_LOGIN_KEY,
                                uri + (request.getQueryString() == null ? "" : "?" + request.getQueryString()));
                        response.sendRedirect("/do/login?auto=false");
                    }
                    yield null;
                }
                case "toString" -> "MonitorMcpHost";
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                default -> throw new UnsupportedOperationException(method.getName());
                });
        try {
            Class.forName("ecmwf.ecpds.mcp.McpBootstrap")
                    .getMethod("configure", WebAppContext.class, OperationalApi.class, hostClass, Properties.class)
                    .invoke(null, web, operations(owner), host, settings);
            web.addEventListener(new ServletContextListener() {
                @Override
                public void contextDestroyed(final ServletContextEvent event) {
                    owner.identities.shutdownNow();
                    owner.sessions.clear();
                }
            });
        } catch (final Exception | LinkageError e) {
            owner.identities.shutdownNow();
            throw e;
        }
    }

    private static OperationalApi operations(final MonitorMcpConfiguration owner) {
        return new OperationalApi() {
            public DestinationStatus destinationStatus(final String bearer, final String destination,
                    final String correlation) {
                try {
                    return MasterManager.getDB().getOperationalDestination(bearer, destination, correlation);
                } catch (final ApiException e) {
                    throw e;
                } catch (final Exception e) {
                    throw new ApiException(Error.UNAVAILABLE);
                }
            }

            public FailurePage recentFailures(final String bearer, final String destination, final Instant from,
                    final Instant until, final int limit, final String cursor, final String correlation) {
                try {
                    return MasterManager.getDB().getOperationalFailures(bearer, destination, from, until, limit, cursor,
                            correlation);
                } catch (final ApiException e) {
                    throw e;
                } catch (final Exception e) {
                    throw new ApiException(Error.UNAVAILABLE);
                }
            }

            public ecmwf.ecpds.api.PersonalTokens.Identity authenticatePersonalToken(final String bearer) {
                java.util.concurrent.Future<ecmwf.ecpds.api.PersonalTokens.Identity> pending = null;
                try {
                    pending = owner.identities.submit(() -> MasterManager.getDB().authenticatePersonalToken(bearer));
                    return pending.get(1500, TimeUnit.MILLISECONDS);
                } catch (final InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new ApiException(Error.UNAVAILABLE);
                } catch (final Exception e) {
                    if (e.getCause() instanceof ApiException denied)
                        throw denied;
                    throw new ApiException(Error.UNAVAILABLE);
                } finally {
                    if (pending != null && !pending.isDone())
                        pending.cancel(true);
                }
            }
        };
    }

    private boolean subjectActive(final String subject) {
        java.util.concurrent.Future<Boolean> pending = null;
        try {
            pending = identities.submit(() -> MasterManager.getDB().isOperationalSubjectActive(subject));
            return pending.get(1500, TimeUnit.MILLISECONDS);
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } catch (final Exception e) {
            return false;
        } finally {
            if (pending != null && !pending.isDone())
                pending.cancel(true);
        }
    }

    private String subject(final HttpServletRequest request) {
        final var session = request.getSession(false);
        final var user = session == null ? null : (User) session.getAttribute(User.SESSION_KEY);
        return !MonitorAccess.isAnonymous(user) && !user.isAnonymous() && subjectActive(user.getUid()) ? user.getUid()
                : null;
    }

    private synchronized String binding(final HttpServletRequest request) {
        final var subject = subject(request);
        if (subject == null)
            return null;
        final var session = request.getSession(false);
        final var previous = session.getAttribute(SESSION_BINDING);
        if (previous instanceof Binding binding && subject.equals(binding.subject()))
            return binding.id();
        sessions.entrySet().removeIf(entry -> !activeSession(entry.getKey(), entry.getValue().get()));
        if (sessions.size() >= 1024)
            throw new OperationalApi.ApiException(OperationalApi.Error.UNAVAILABLE);
        final var binding = new Binding(subject, UUID.randomUUID().toString());
        session.setAttribute(SESSION_BINDING, binding);
        sessions.put(binding.id(), new WeakReference<>(session));
        return binding.id();
    }

    private boolean active(final String subject, final String id) {
        if (id == null || subject == null)
            return false;
        final var reference = sessions.get(id);
        if (reference == null || !activeSession(id, reference.get()))
            return false;
        try {
            final var binding = (Binding) reference.get().getAttribute(SESSION_BINDING);
            return subject.equals(binding.subject()) && subjectActive(subject);
        } catch (final RuntimeException e) {
            return false;
        }
    }

    private static boolean activeSession(final String id, final HttpSession session) {
        try {
            if (session == null || !(session.getAttribute(SESSION_BINDING) instanceof Binding binding))
                return false;
            final var user = (User) session.getAttribute(User.SESSION_KEY);
            return binding.id().equals(id) && !MonitorAccess.isAnonymous(user) && !user.isAnonymous()
                    && binding.subject().equals(user.getUid());
        } catch (final RuntimeException e) {
            return false;
        }
    }

    static synchronized String issueEmbedChallenge(final HttpSession session) {
        final var now = Instant.now();
        embedChallenges.entrySet().removeIf(entry -> !entry.getValue().expires().isAfter(now)
                || !activeSession(entry.getValue().binding().id(), entry.getValue().session().get()));
        if (embedChallenges.size() >= 1024 || session == null)
            return null;
        try {
            if (!(session.getAttribute(SESSION_BINDING) instanceof Binding binding)
                    || !activeSession(binding.id(), session))
                return null;
            final var bytes = new byte[32];
            RANDOM.nextBytes(bytes);
            final var challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
            embedChallenges.put(challenge,
                    new EmbedChallenge(new WeakReference<>(session), binding, now.plusSeconds(30)));
            return challenge;
        } catch (final IllegalStateException e) {
            return null;
        }
    }

    static synchronized boolean consumeEmbedChallenge(final String value, final String subject, final String binding) {
        if (value == null || !value.matches("[A-Za-z0-9_-]{43}"))
            return false;
        final var challenge = embedChallenges.remove(value);
        return challenge != null && challenge.expires().isAfter(Instant.now())
                && challenge.binding().subject().equals(subject) && challenge.binding().id().equals(binding)
                && activeSession(binding, challenge.session().get());
    }
}
