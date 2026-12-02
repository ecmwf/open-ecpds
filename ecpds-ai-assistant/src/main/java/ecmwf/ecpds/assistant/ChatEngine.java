package ecmwf.ecpds.assistant;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/** The model process sees only a delegated MCP connection, never Master APIs. */
public interface ChatEngine extends AutoCloseable {
    record Message(String role, String text) {
    }

    record Evidence(String tool, String json) {
    }

    record Reply(String answer, List<Evidence> evidence) {
        public Reply {
            evidence = List.copyOf(evidence);
        }
    }

    @FunctionalInterface
    interface Events {
        void emit(String event, Map<String, Object> value) throws IOException;
    }

    Reply chat(List<Message> messages, String mcpBearer, String correlationId, Events events, BooleanSupplier cancelled)
            throws Exception;

    @Override
    default void close() {
    }
}
