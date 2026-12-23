/*
 * Licensed under the Apache License, Version 2.0.
 * ECMWF does not waive its privileges or immunities.
 */
package ecmwf.ecpds.master;

import ecmwf.common.ectrans.ECtransGroups;
import ecmwf.common.ectrans.ECtransOptions;
import ecmwf.common.technical.Cnf;

/**
 * What the properties of a web user say about its use of the access tokens (AI CLI and REST API). A value of 0 means
 * that the Master default applies. The properties are the {@code monitor.api*} options of the user, so that the limits
 * hold for the user on the whole system, whichever Monitor it comes through.
 *
 * @param enabled
 *            false when the user may not use access tokens at all
 * @param maxConcurrent
 *            the most calls of the user that run at the same time (0: the default)
 * @param maxActiveTokens
 *            the most active tokens of the user (0: the default)
 * @param maxTokenDays
 *            the longest lifetime of a token of the user, in days (0: the default)
 */
record WebUserApiLimits(boolean enabled, int maxConcurrent, int maxActiveTokens, int maxTokenDays) {

    /** No property set: the user follows the defaults. */
    static final WebUserApiLimits DEFAULT = new WebUserApiLimits(true, 0, 0, 0);

    /** Reads the limits from the properties of a web user; anything unreadable gives the defaults. */
    static WebUserApiLimits of(final String properties) {
        if (properties == null || properties.isBlank())
            return DEFAULT;
        try {
            final var setup = ECtransGroups.Module.WEB_MONITOR.getECtransSetup(properties);
            return new WebUserApiLimits(setup.getBoolean(ECtransOptions.WEB_MONITOR_API_ENABLED),
                    positive(setup.getInteger(ECtransOptions.WEB_MONITOR_API_MAX_CONCURRENT)),
                    positive(setup.getInteger(ECtransOptions.WEB_MONITOR_API_MAX_ACTIVE_TOKENS)),
                    positive(setup.getInteger(ECtransOptions.WEB_MONITOR_API_MAX_TOKEN_DAYS)));
        } catch (final Exception e) {
            return DEFAULT;
        }
    }

    private static int positive(final Integer value) {
        return value == null ? 0 : Math.max(0, value);
    }

    /** Hard ceilings: whatever the properties of a user say, it never goes above them. */
    static final int MAX_CONCURRENT = 256, MAX_ACTIVE_TOKENS = 100, MAX_TOKEN_DAYS = 365;

    /** {@code [OperationalApi] userMaxConcurrent}: the parallel calls of a user without its own limit. */
    static int defaultConcurrent() {
        return Math.clamp(Cnf.at("OperationalApi", "userMaxConcurrent", 8), 1, MAX_CONCURRENT);
    }

    /** The parallel calls this user may run: its own limit, else the default, never above the ceiling. */
    int concurrent() {
        return effective(maxConcurrent, defaultConcurrent(), MAX_CONCURRENT);
    }

    /** The value to apply: the user's own when it is set, bounded by the ceiling, else the default. */
    static int effective(final int own, final int fallback, final int ceiling) {
        return Math.min(own > 0 ? own : fallback, ceiling);
    }
}
