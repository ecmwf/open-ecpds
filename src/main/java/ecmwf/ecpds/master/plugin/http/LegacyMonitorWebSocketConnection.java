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
package ecmwf.ecpds.master.plugin.http;

import java.nio.ByteBuffer;
import java.time.Duration;

import org.eclipse.jetty.ee8.websocket.api.Session;
import org.eclipse.jetty.ee8.websocket.api.WriteCallback;

final class LegacyMonitorWebSocketConnection implements MonitorWebSocketConnection {
    private final Session session;

    LegacyMonitorWebSocketConnection(final Session session) {
        this.session = session;
    }

    @Override
    public void setIdleTimeout(final Duration timeout) {
        session.getPolicy().setIdleTimeout(timeout);
    }

    @Override
    public boolean isOpen() {
        return session.isOpen();
    }

    @Override
    public void sendPing(final ByteBuffer payload) {
        session.getRemote().sendPing(payload, WriteCallback.NOOP);
    }

    @Override
    public void sendText(final String text) {
        session.getRemote().sendString(text, WriteCallback.NOOP);
    }
}
