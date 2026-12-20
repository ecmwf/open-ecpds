/*
 * Licensed under the Apache License, Version 2.0.
 * ECMWF does not waive its privileges or immunities.
 */
package ecmwf.ecpds.mcp;

import java.util.Optional;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Monitor-owned bridge to an already verified interactive login. Bindings must be opaque random values, not servlet
 * session identifiers.
 */
public interface McpHost {
    String authenticatedSubject(HttpServletRequest request);

    String sessionBinding(HttpServletRequest request);

    boolean isSessionActive(String subject, String binding);

    /**
     * Consumes a single-use embed challenge issued to a signed-in web session and returns that session's owner, or
     * nothing when the challenge is unknown, used, expired or its session is no longer active.
     */
    default Optional<AssistantOwner> consumeAssistantChallenge(String challenge) {
        return Optional.empty();
    }
}
