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

import jakarta.servlet.http.HttpSession;

import org.eclipse.jetty.websocket.api.Callback;
import org.eclipse.jetty.websocket.api.Session;

import ecmwf.ecpds.master.plugin.http.AssistantWebSocketCore;

/** Jakarta Jetty adapter for the session-scoped assistant. */
public final class AssistantWebSocketAdapter implements Session.Listener.AutoDemanding {
    private final AssistantWebSocketCore delegate;

    public AssistantWebSocketAdapter(final HttpSession session) {
        this(new AssistantWebSocketCore(session::getAttribute, session::setAttribute));
    }

    AssistantWebSocketAdapter(final AssistantWebSocketCore delegate) {
        this.delegate = delegate;
    }

    @Override
    public void onWebSocketOpen(final Session session) {
        delegate.onConnect(new JakartaWebSocketConnection(session));
    }

    @Override
    public void onWebSocketText(final String message) {
        delegate.onWebSocketText(message);
    }

    @Override
    public void onWebSocketClose(final int status, final String reason, final Callback callback) {
        try {
            delegate.onWebSocketClose(status, reason);
            callback.succeed();
        } catch (final Throwable t) {
            callback.fail(t);
        }
    }

    @Override
    public void onWebSocketError(final Throwable error) {
        delegate.onWebSocketError(error);
    }
}
