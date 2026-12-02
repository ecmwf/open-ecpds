/*
 * Licensed under the Apache License, Version 2.0.
 * ECMWF does not waive its privileges or immunities.
 */
package ecmwf.ecpds.mcp;

import java.io.IOException;
import java.util.Map;

import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.json.TypeRef;
import io.modelcontextprotocol.spec.McpSchema;

/** Avoid serializing framework exceptions or their causes over the transport. */
final class SafeMapper implements McpJsonMapper {
    private final McpJsonMapper delegate = McpJsonDefaults.getMapper();

    @Override
    public <T> T readValue(String value, Class<T> type) throws IOException {
        return delegate.readValue(value, type);
    }

    @Override
    public <T> T readValue(byte[] value, Class<T> type) throws IOException {
        return delegate.readValue(value, type);
    }

    @Override
    public <T> T readValue(String value, TypeRef<T> type) throws IOException {
        return delegate.readValue(value, type);
    }

    @Override
    public <T> T readValue(byte[] value, TypeRef<T> type) throws IOException {
        return delegate.readValue(value, type);
    }

    @Override
    public <T> T convertValue(Object value, Class<T> type) {
        return delegate.convertValue(value, type);
    }

    @Override
    public <T> T convertValue(Object value, TypeRef<T> type) {
        return delegate.convertValue(value, type);
    }

    @Override
    public String writeValueAsString(Object value) throws IOException {
        return delegate.writeValueAsString(safe(value));
    }

    @Override
    public byte[] writeValueAsBytes(Object value) throws IOException {
        return delegate.writeValueAsBytes(safe(value));
    }

    private Object safe(Object value) {
        if (value instanceof McpSchema.JSONRPCResponse response && response.error() != null) {
            int code = response.error().code();
            return McpSchema.JSONRPCResponse.error(response.id(), new McpSchema.JSONRPCResponse.JSONRPCError(code,
                    code <= -32600 && code >= -32700 ? "Invalid MCP request" : "MCP service unavailable"));
        }
        if (value instanceof Throwable)
            return Map.of("message", "MCP service unavailable");
        return value;
    }
}
