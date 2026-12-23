/**
 * ECMWF Product Data Store (OpenECPDS) Project
 *
 * (C) Copyright 2025- ECMWF.
 *
 * This software is licensed under the terms of the Apache Licence Version 2.0 which can be obtained at
 * http://www.apache.org/licenses/LICENSE-2.0.
 *
 * In applying this licence, ECMWF does not waive the privileges and immunities granted to it by virtue of its status
 * as an intergovernmental organisation nor does it submit to any jurisdiction.
 */

package ecmwf.common.ectrans;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * What happened during one delivery attempt of a transfer module: the lines the protocol library reports (version
 * strings, negotiated algorithms, authentication methods), the steps of the module with the time they started and how
 * the attempt ended. It is small and bounded (the first and the last lines are kept), never holds a secret, and is
 * stored with the failed attempts to diagnose them.
 */
public final class DeliveryTrace {
    /** What is recorded: nothing, the failed attempts only (default) or every attempt. */
    public enum Mode {
        OFF, FAILURES, ALL;

        /**
         * Reads the value of the host option.
         *
         * @param value
         *            the value
         *
         * @return the mode, FAILURES for an unknown value
         */
        public static Mode of(final String value) {
            if (value == null) {
                return FAILURES;
            }
            return switch (value.trim().toLowerCase(Locale.ROOT)) {
            case "off" -> OFF;
            case "all" -> ALL;
            default -> FAILURES;
            };
        }
    }

    /** The attribute under which a module publishes its trace. */
    public static final String ATTRIBUTE = "ectrans.trace";

    /** The most characters of a line. */
    static final int MAX_LINE = 240;

    /** The most lines kept at the start and at the end of the attempt. */
    static final int HEAD = 40;
    static final int TAIL = 40;

    /** The most characters of the whole trace. */
    public static final int MAX_TEXT = 6000;

    /** A 64-digit hexadecimal value: the challenge and the key of the shared-key login are not for a log. */
    private static final Pattern HEX_KEY = Pattern.compile("(?i)\\b[0-9a-f]{64}\\b");

    private static final Pattern SECRET = Pattern.compile(
            "(?i)(pass(?:word|phrase)?|secret|token|authorization|credential|private[ _-]?key)(\\s*[=:]\\s*)\\S+");

    private final String protocol;
    private final Mode mode;
    private final long started = System.nanoTime();
    private final List<String> head = new ArrayList<>();
    private final ArrayDeque<String> tail = new ArrayDeque<>();
    private int skipped;
    private String lastStep;

    /**
     * Creates the trace of a delivery attempt.
     *
     * @param protocol
     *            the protocol, for example sftp
     * @param mode
     *            what is recorded
     */
    public DeliveryTrace(final String protocol, final Mode mode) {
        this.protocol = protocol;
        this.mode = mode == null ? Mode.FAILURES : mode;
    }

    public String getProtocol() {
        return protocol;
    }

    public Mode getMode() {
        return mode;
    }

    /**
     * Removes what could be a secret and what is not text, and shortens the line.
     *
     * @param text
     *            the text
     *
     * @return the safe, one-line text
     */
    static String clean(final String text) {
        if (text == null) {
            return "";
        }
        final var line = HEX_KEY
                .matcher(SECRET.matcher(text.replaceAll("[^\\x20-\\x7E]+", " ").trim()).replaceAll("$1$2***"))
                .replaceAll("***");
        return line.length() > MAX_LINE ? line.substring(0, MAX_LINE - 3) + "..." : line;
    }

    /**
     * Tells the lines of the protocol library which say nothing about a failure: what the client offers (it is the host
     * configuration, available separately), the capability probes and the sequence number resets.
     *
     * @param text
     *            the line
     *
     * @return true if it is not worth recording
     */
    private static boolean isNoise(final String text) {
        return text.startsWith("client proposal") || text.startsWith("Check") || text.startsWith("Reset ")
                || text.contains("proposal: languages") || text.contains("proposal: compression");
    }

    /**
     * Gives the protocol a rendered trace starts with.
     *
     * @param text
     *            the rendered trace ("sftp trace...")
     *
     * @return the protocol, or null
     */
    public static String protocolOf(final String text) {
        if (text == null) {
            return null;
        }
        final var end = text.indexOf(' ');
        final var name = end > 0 ? text.substring(0, end) : "";
        return name.matches("[a-z0-9]{2,16}") ? name : null;
    }

    /**
     * Records a line, with the time since the start of the attempt.
     *
     * @param text
     *            the line
     */
    public synchronized void line(final String text) {
        if (mode == Mode.OFF || text == null || isNoise(text)) {
            return;
        }
        final var line = "+" + (System.nanoTime() - started) / 1_000_000 + "ms " + clean(text);
        if (head.size() < HEAD) {
            head.add(line);
            return;
        }
        if (tail.size() >= TAIL) {
            tail.removeFirst();
            skipped++;
        }
        tail.addLast(line);
    }

    /**
     * Describes a failure: its class and message, then the ones of its causes, shortened.
     *
     * @param failure
     *            the failure
     *
     * @return the description
     */
    public static String describe(final Throwable failure) {
        final var out = new StringBuilder();
        var cause = failure;
        for (var depth = 0; cause != null && depth < 4; depth++, cause = cause.getCause()) {
            if (depth > 0) {
                out.append(" <- ");
            }
            out.append(cause.getClass().getSimpleName());
            if (cause.getMessage() != null) {
                out.append(": ").append(cause.getMessage());
            }
            if (cause.getCause() == cause) {
                break;
            }
        }
        return out.toString();
    }

    /**
     * Records that the module moved to another step (once per change).
     *
     * @param step
     *            the step
     */
    public synchronized void step(final String step) {
        if (step != null && !step.equals(lastStep)) {
            lastStep = step;
            line("step " + step);
        }
    }

    /**
     * Gives the trace as text, the whole attempt up to {@link #MAX_TEXT} characters.
     *
     * @return the text
     */
    public synchronized String render() {
        final var out = new StringBuilder(protocol).append(" trace");
        for (final var line : head) {
            out.append('\n').append(line);
        }
        if (skipped > 0) {
            out.append("\n... ").append(skipped).append(" lines left out ...");
        }
        for (final var line : tail) {
            out.append('\n').append(line);
        }
        if (out.length() <= MAX_TEXT) {
            return out.toString();
        }
        // Too long (many long lines): the start and the end are what matters, so the middle goes.
        final var cut = "\n... (shortened) ...\n";
        final var keepStart = MAX_TEXT * 2 / 5;
        final var keepEnd = MAX_TEXT - keepStart - cut.length();
        return out.substring(0, keepStart) + cut + out.substring(out.length() - keepEnd);
    }
}
