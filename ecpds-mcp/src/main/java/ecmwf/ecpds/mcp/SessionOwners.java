/*
 * Licensed under the Apache License, Version 2.0.
 * ECMWF does not waive its privileges or immunities.
 */
package ecmwf.ecpds.mcp;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

import org.springframework.security.oauth2.jwt.Jwt;

/** Separate from SDK internals: ownership is checked on every authenticated HTTP request. */
final class SessionOwners {
    record Owner(String issuer, String subject, String client, String binding) {
    }

    private record Entry(Owner owner, long touched) {
    }

    private final Map<String, Entry> sessions = new HashMap<>();
    private final int limit;
    private final long idleNanos;
    private int reservations;

    SessionOwners(Settings settings) {
        limit = settings.maxSessions;
        idleNanos = Duration.ofSeconds(settings.idle).toNanos();
    }

    static Owner owner(Jwt jwt, Settings settings) {
        String client = jwt.getClaimAsString("azp");
        if (client == null)
            client = jwt.getClaimAsString("client_id");
        return new Owner(settings.issuer, jwt.getSubject(), client,
                settings.mode.equals("builtin") ? jwt.getClaimAsString("session_binding") : null);
    }

    private void expire(long now) {
        sessions.values().removeIf(entry -> now - entry.touched() >= idleNanos);
    }

    synchronized boolean reserve() {
        expire(System.nanoTime());
        if (sessions.size() + reservations >= limit)
            return false;
        reservations++;
        return true;
    }

    synchronized void release() {
        if (reservations <= 0)
            throw new IllegalStateException("Missing session reservation");
        reservations--;
    }

    synchronized void commit(String id, Owner owner) {
        if (reservations <= 0 || id == null || id.isBlank() || sessions.containsKey(id))
            throw new IllegalStateException("Invalid session admission");
        sessions.put(id, new Entry(owner, System.nanoTime()));
        reservations--;
    }

    synchronized int check(String id, Owner owner) {
        long now = System.nanoTime();
        expire(now);
        Entry entry = sessions.get(id);
        if (entry == null)
            return 404;
        if (!entry.owner().equals(owner))
            return 403;
        sessions.put(id, new Entry(owner, now));
        return 200;
    }

    synchronized void clear() {
        sessions.clear();
    }
}
