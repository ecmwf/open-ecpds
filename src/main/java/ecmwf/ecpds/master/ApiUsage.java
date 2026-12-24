/*
 * Licensed under the Apache License, Version 2.0.
 * ECMWF does not waive its privileges or immunities.
 */
package ecmwf.ecpds.master;

import java.util.concurrent.ConcurrentHashMap;

import ecmwf.ecpds.api.PersonalTokens;

/**
 * What each web user did with its access tokens during the last 24 hours: one counter per hour and per user, kept in
 * memory (nothing is stored in the database, so it costs no query). The counting restarts with the Master.
 */
final class ApiUsage {
    private static final int HOURS = 24;
    private static final long HOUR = 3_600_000L;
    private static final int MAX_USERS = 10_000;
    private static final long STARTED = System.currentTimeMillis();
    private static final ConcurrentHashMap<String, Counters> USERS = new ConcurrentHashMap<>();

    private ApiUsage() {
    }

    private static final class Counters {
        private final long[] hour = new long[HOURS];
        private final int[] calls = new int[HOURS];
        private final int[] errors = new int[HOURS];
        private final int[] limited = new int[HOURS];

        synchronized void add(final long now, final boolean error, final boolean rateLimited) {
            final var h = now / HOUR;
            final var i = (int) (h % HOURS);
            if (hour[i] != h) {
                hour[i] = h;
                calls[i] = 0;
                errors[i] = 0;
                limited[i] = 0;
            }
            calls[i]++;
            if (error)
                errors[i]++;
            if (rateLimited)
                limited[i]++;
        }

        synchronized PersonalTokens.Activity sum(final long now) {
            final var h = now / HOUR;
            int c = 0, e = 0, l = 0;
            for (var i = 0; i < HOURS; i++) {
                if (hour[i] > h - HOURS && hour[i] <= h) {
                    c += calls[i];
                    e += errors[i];
                    l += limited[i];
                }
            }
            return new PersonalTokens.Activity(c, e, l, Math.max(STARTED, now - HOURS * HOUR));
        }
    }

    /** Counts one call of a user; {@code result} is the outcome name ("OK" or an error name). */
    static void record(final String user, final String result) {
        if (user == null || user.isEmpty() || "unverified".equals(user))
            return;
        if (USERS.size() > MAX_USERS)
            USERS.clear();
        USERS.computeIfAbsent(user, k -> new Counters()).add(System.currentTimeMillis(), !"OK".equals(result),
                "RATE_LIMITED".equals(result));
    }

    static PersonalTokens.Activity of(final String user) {
        final var counters = USERS.get(user);
        final var now = System.currentTimeMillis();
        return counters == null ? new PersonalTokens.Activity(0, 0, 0, Math.max(STARTED, now - HOURS * HOUR))
                : counters.sum(now);
    }
}
