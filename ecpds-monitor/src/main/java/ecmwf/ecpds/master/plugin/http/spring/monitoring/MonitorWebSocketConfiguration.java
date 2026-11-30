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

package ecmwf.ecpds.master.plugin.http.spring.monitoring;

import java.util.function.Supplier;
import java.util.function.Function;

import jakarta.servlet.http.HttpSession;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.eclipse.jetty.ee11.servlet.ServletContextHandler;
import org.eclipse.jetty.ee11.websocket.server.config.JettyWebSocketServletContainerInitializer;
import org.eclipse.jetty.websocket.api.Session;

import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.services.users.MonitorAccess;

/** Explicit, opt-in WebSocket registration for a Jakarta Monitor context. */
public final class MonitorWebSocketConfiguration {
    private static final Logger LOG = LogManager.getLogger(MonitorWebSocketConfiguration.class);

    private MonitorWebSocketConfiguration() {
    }

    public static void configure(final ServletContextHandler context) {
        configure(context, GlobeWebSocketAdapter::new, AssistantWebSocketAdapter::new);
    }

    static void configure(final ServletContextHandler context,
            final Supplier<Session.Listener.AutoDemanding> socketFactory,
            final Function<HttpSession, Session.Listener.AutoDemanding> assistantFactory) {
        JettyWebSocketServletContainerInitializer.configure(context, (servletContext, container) -> {
            container.setMaxTextMessageSize(1_048_576);
            container.addMapping("/ws/ai", (upgrade, response) -> {
                final var session = upgrade.getHttpServletRequest().getSession(false);
                final var attribute = authenticated(session);
                return attribute instanceof User user && !MonitorAccess.isAnonymous(user)
                        ? MonitorSocketSessions.bind(session, user, () -> assistantFactory.apply(session)) : null;
            });
            container.addMapping("/ws/globe", (upgrade, response) -> {
                final var request = upgrade.getHttpServletRequest();
                final var session = request.getSession(false);
                final var attribute = authenticated(session);
                if (!(attribute instanceof User user) || MonitorAccess.isAnonymous(user)) {
                    return null;
                }
                try {
                    if (user.hasAccess(request.getContextPath() + "/do/monitoring/globe")) {
                        return MonitorSocketSessions.bind(session, user, socketFactory);
                    }
                } catch (final Exception e) {
                    LOG.warn("Could not check monitoring access for WebSocket", e);
                }
                return null;
            });
        });
    }

    private static Object authenticated(final HttpSession session) {
        try {
            return session == null ? null : session.getAttribute(User.SESSION_KEY);
        } catch (final IllegalStateException e) {
            return null;
        }
    }
}
