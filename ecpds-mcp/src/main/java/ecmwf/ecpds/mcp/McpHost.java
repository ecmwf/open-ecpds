/*
 * Licensed under the Apache License, Version 2.0.
 * ECMWF does not waive its privileges or immunities.
 */
package ecmwf.ecpds.mcp;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Monitor-owned bridge to an already verified interactive login. Bindings must be opaque random values, not servlet
 * session identifiers.
 */
public interface McpHost {
    String authenticatedSubject(HttpServletRequest request);

    String sessionBinding(HttpServletRequest request);

    boolean isSessionActive(String subject, String binding);

    default boolean consumeAssistantEmbedChallenge(String challenge, String subject, String binding) {
        return false;
    }

    void requireLogin(HttpServletRequest request, HttpServletResponse response);
}
