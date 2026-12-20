/*
 * Licensed under the Apache License, Version 2.0.
 * ECMWF does not waive its privileges or immunities.
 */
package ecmwf.ecpds.mcp;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/**
 * In-memory registry of the assistant-session tokens this Monitor minted, with the web session each one is bound to.
 * Fail closed: a token that is not registered here (for instance after a Monitor restart) is never accepted.
 */
final class AssistantSessions {
    record Entry(String subject, String binding, Instant expiresAt) {
    }

    static final int MAX_TOTAL = 1024;
    static final int MAX_PER_SUBJECT = 20;
    private final Map<String, Entry> entries = new HashMap<>();

    synchronized boolean add(String id, String subject, String binding, Instant expiresAt) {
        prune(Instant.now());
        if (entries.size() >= MAX_TOTAL || entries.values().stream().filter(e -> e.subject().equals(subject))
                .count() >= MAX_PER_SUBJECT)
            return false;
        entries.put(id, new Entry(subject, binding, expiresAt));
        return true;
    }

    /** Whether one more session can currently be registered for the subject. */
    synchronized boolean hasRoom(String subject) {
        prune(Instant.now());
        return entries.size() < MAX_TOTAL
                && entries.values().stream().filter(e -> e.subject().equals(subject)).count() < MAX_PER_SUBJECT;
    }

    synchronized Entry get(String id) {
        var entry = entries.get(id);
        if (entry != null && !entry.expiresAt().isAfter(Instant.now())) {
            entries.remove(id);
            return null;
        }
        return entry;
    }

    synchronized void remove(String id) {
        entries.remove(id);
    }

    synchronized void clear() {
        entries.clear();
    }

    private void prune(Instant now) {
        entries.values().removeIf(e -> !e.expiresAt().isAfter(now));
    }
}
