/*
 * Licensed under the Apache License, Version 2.0.
 * ECMWF does not waive its privileges or immunities.
 */
package ecmwf.ecpds.master;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

import ecmwf.common.database.AiApiTraffic;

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
    /** The calls not yet written to the database, one entry per user and hour. */
    private static final ConcurrentHashMap<String, AiApiTraffic> PENDING = new ConcurrentHashMap<>();
    private static final int MAX_PENDING = 100_000;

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
    static void record(final String user, final String result, final long durationMs) {
        if (user == null || user.isEmpty() || "unverified".equals(user))
            return;
        if (USERS.size() > MAX_USERS)
            USERS.clear();
        final var now = System.currentTimeMillis();
        final var error = !"OK".equals(result);
        final var limited = "RATE_LIMITED".equals(result);
        USERS.computeIfAbsent(user, k -> new Counters()).add(now, error, limited);
        if (PENDING.size() > MAX_PENDING)
            PENDING.clear();
        final var hour = now / HOUR * HOUR;
        PENDING.computeIfAbsent(user + '\n' + hour, k -> {
            final var t = new AiApiTraffic();
            t.setUser(user);
            t.setTime(new Timestamp(hour));
            return t;
        }).accumulate(1, error ? 1 : 0, limited ? 1 : 0, Math.max(0, durationMs));
    }

    /**
     * Takes the calls recorded since the last call, to be written to the database. The counts taken are removed from
     * the buffer; the entries of past hours that are empty are dropped.
     *
     * @return one entry per user and hour that has new calls
     */
    static List<AiApiTraffic> drain() {
        final var current = System.currentTimeMillis() / HOUR * HOUR;
        final var taken = new ArrayList<AiApiTraffic>();
        for (final var entry : PENDING.entrySet()) {
            final var t = entry.getValue();
            synchronized (t) {
                if (t.getCalls() == 0) {
                    if (t.getTime().getTime() < current)
                        PENDING.remove(entry.getKey(), t);
                    continue;
                }
                final var copy = new AiApiTraffic();
                copy.setUser(t.getUser());
                copy.setTime(t.getTime());
                copy.accumulate(t.getCalls(), t.getErrors(), t.getLimited(), t.getDuration());
                t.accumulate(-copy.getCalls(), -copy.getErrors(), -copy.getLimited(), -copy.getDuration());
                taken.add(copy);
            }
        }
        return taken;
    }

    /**
     * Puts back calls that could not be written, so that the next flush tries again.
     *
     * @param failed
     *            the entries that were not written
     */
    static void restore(final AiApiTraffic failed) {
        PENDING.computeIfAbsent(failed.getUser() + '\n' + failed.getTime().getTime(), k -> {
            final var t = new AiApiTraffic();
            t.setUser(failed.getUser());
            t.setTime(failed.getTime());
            return t;
        }).accumulate(failed.getCalls(), failed.getErrors(), failed.getLimited(), failed.getDuration());
    }

    static PersonalTokens.Activity of(final String user) {
        final var counters = USERS.get(user);
        final var now = System.currentTimeMillis();
        return counters == null ? new PersonalTokens.Activity(0, 0, 0, Math.max(STARTED, now - HOURS * HOUR))
                : counters.sum(now);
    }
}
