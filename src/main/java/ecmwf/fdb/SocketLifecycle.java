// SPDX-License-Identifier: Apache-2.0
package ecmwf.fdb;

import java.io.IOException;
import java.net.Socket;

/** Hooks for every connected catalogue/store socket, including auxiliary clients; callbacks can run concurrently. */
public interface SocketLifecycle {
    SocketLifecycle NONE = socket -> {
    };

    /** Called before protocol traffic; configuration failures close the connection. */
    void connected(Socket socket) throws IOException;

    /** Called before orderly protocol shutdown, while TCP statistics remain available. */
    default void closing(Socket socket) {
    }

    /** Called once after transport closure, including cancellation; must not block. */
    default void closed(Socket socket) {
    }
}
