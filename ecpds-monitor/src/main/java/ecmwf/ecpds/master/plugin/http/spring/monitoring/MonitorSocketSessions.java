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

import java.util.HashSet;
import java.util.Set;
import java.util.function.Supplier;

import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpSessionBindingEvent;
import jakarta.servlet.http.HttpSessionBindingListener;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.eclipse.jetty.websocket.api.Callback;
import org.eclipse.jetty.websocket.api.Session;

import ecmwf.ecpds.master.plugin.http.model.users.User;

/** Tracks sockets belonging to an authenticated Jakarta HTTP session. */
public final class MonitorSocketSessions {
    private static final String ATTRIBUTE = MonitorSocketSessions.class.getName();
    private static final Object LOCK = new Object();
    private static final Logger LOG = LogManager.getLogger(MonitorSocketSessions.class);

    private MonitorSocketSessions() {
    }

    public static void setUser(final HttpSession session, final User user) {
        synchronized (LOCK) {
            session.removeAttribute(ATTRIBUTE);
            session.removeAttribute(ecmwf.ecpds.master.plugin.http.spring.MonitorMcpConfiguration.SESSION_BINDING);
            session.setAttribute(User.SESSION_KEY, user);
        }
    }

    static Session.Listener.AutoDemanding bind(final HttpSession session, final User user,
            final Supplier<Session.Listener.AutoDemanding> factory) {
        synchronized (LOCK) {
            try {
                if (session.getAttribute(User.SESSION_KEY) != user)
                    return null;
                var sockets = (Sockets) session.getAttribute(ATTRIBUTE);
                if (sockets == null) {
                    sockets = new Sockets();
                    session.setAttribute(ATTRIBUTE, sockets);
                }
                synchronized (sockets) {
                    if (sockets.closed)
                        return null;
                    final var socket = new ManagedSocket(sockets, factory.get());
                    sockets.members.add(socket);
                    return socket;
                }
            } catch (final IllegalStateException e) {
                return null;
            }
        }
    }

    private static final class Sockets implements HttpSessionBindingListener {
        private final Set<ManagedSocket> members = new HashSet<>();
        private boolean closed;

        @Override
        public void valueUnbound(final HttpSessionBindingEvent event) {
            synchronized (this) {
                closed = true;
                for (final var socket : Set.copyOf(members)) {
                    try {
                        socket.close();
                    } catch (final RuntimeException e) {
                        LOG.warn("Could not close Monitor WebSocket", e);
                    }
                }
                members.clear();
            }
        }
    }

    public static final class ManagedSocket implements Session.Listener.AutoDemanding {
        private final Sockets owner;
        private final Session.Listener.AutoDemanding delegate;
        private Session session;
        private boolean terminated;
        private boolean opened;

        private ManagedSocket(final Sockets owner, final Session.Listener.AutoDemanding delegate) {
            this.owner = owner;
            this.delegate = delegate;
        }

        @Override
        public void onWebSocketOpen(final Session session) {
            synchronized (owner) {
                this.session = session;
                if (owner.closed || terminated) {
                    close();
                    return;
                }
                opened = true;
                delegate.onWebSocketOpen(session);
            }
        }

        @Override
        public void onWebSocketText(final String message) {
            synchronized (owner) {
                if (!owner.closed && !terminated)
                    delegate.onWebSocketText(message);
            }
        }

        @Override
        public void onWebSocketClose(final int status, final String reason, final Callback callback) {
            synchronized (owner) {
                if (terminated) {
                    callback.succeed();
                    return;
                }
                terminated = true;
                owner.members.remove(this);
            }
            delegate.onWebSocketClose(status, reason, callback);
        }

        @Override
        public void onWebSocketError(final Throwable error) {
            final Session current;
            synchronized (owner) {
                if (terminated)
                    return;
                terminated = true;
                current = session;
                owner.members.remove(this);
            }
            try {
                delegate.onWebSocketError(error);
            } finally {
                if (current != null && current.isOpen())
                    current.close(1011, "WebSocket error", Callback.NOOP);
            }
        }

        private void close() {
            if (session != null && session.isOpen()) {
                final var notifyDelegate = opened && !terminated;
                terminated = true;
                try {
                    if (notifyDelegate)
                        delegate.onWebSocketClose(1008, "Monitor session ended", Callback.NOOP);
                } finally {
                    session.close(1008, "Monitor session ended", Callback.NOOP);
                }
            }
        }
    }
}
