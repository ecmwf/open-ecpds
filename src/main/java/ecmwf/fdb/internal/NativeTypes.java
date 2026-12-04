// SPDX-License-Identifier: Apache-2.0
package ecmwf.fdb.internal;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.Locale;
import java.util.regex.Pattern;

/** Characterized eckit numeric and metkit StepRange key representations. */
final class NativeTypes {
    private static final long MAX_EXACT_SECONDS = 9_000_000_000_000_000L;
    private static final Pattern UNITS = Pattern
            .compile("(?:([0-9]{1,12})d)?(?:([0-9]{1,12})h)?(?:([0-9]{1,12})m)?(?:([0-9]{1,12})s)?");

    private NativeTypes() {
    }

    static String number(String value) {
        if (value.length() > 64 || !value.matches("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:[eE][+-]?[0-9]{1,3})?")) {
            throw new IllegalArgumentException("Uncharacterized numeric syntax");
        }
        double parsed = Double.parseDouble(value);
        if (parsed == 0 ? new BigDecimal(value).signum() != 0 : Math.abs(parsed) < Double.MIN_NORMAL) {
            throw new IllegalArgumentException("Uncharacterized numeric underflow");
        }
        return number(parsed);
    }

    static String number(double value) {
        if (!Double.isFinite(value) || Math.abs(value) > MAX_EXACT_SECONDS) {
            throw new IllegalArgumentException("Uncharacterized numeric magnitude");
        }
        if (value == (long) value)
            return Long.toString((long) value);
        BigDecimal rounded = new BigDecimal(value).round(new MathContext(6, RoundingMode.HALF_EVEN))
                .stripTrailingZeros();
        int exponent = rounded.precision() - rounded.scale() - 1;
        if (exponent >= -4 && exponent < 6)
            return rounded.toPlainString();
        String digits = Integer.toString(Math.abs(exponent));
        return rounded.movePointLeft(exponent).toPlainString() + "e" + (exponent < 0 ? "-" : "+")
                + (digits.length() < 2 ? "0" : "") + digits;
    }

    static String step(String value) {
        if (value.isEmpty() || value.length() > 128)
            throw new IllegalArgumentException("Invalid step");
        String[] parts = value.toLowerCase(Locale.ROOT).split("-", -1);
        if (parts.length > 2)
            throw new IllegalArgumentException("Invalid step range");
        try {
            long start = duration(parts[0]);
            long end = parts.length == 1 ? start : duration(parts[1]);
            if (start > end)
                throw new IllegalArgumentException("Reversed step range");
            return start == end ? duration(start) : duration(start) + "-" + duration(end);
        } catch (ArithmeticException ex) {
            throw new IllegalArgumentException("Step exceeds bounded duration", ex);
        }
    }

    static long duration(String value) {
        long seconds;
        if (value.matches("[0-9]{1,12}(?:\\.[0-9]{1,16})?")) {
            double raw = Double.parseDouble(value) * 3600.;
            if (raw > MAX_EXACT_SECONDS)
                throw new IllegalArgumentException("Step exceeds bounded duration");
            seconds = Math.round(raw);
        } else if (value.matches("[0-9]{1,12}:[0-9]{1,2}(?::[0-9]{1,2})?")) {
            String[] parts = value.split(":");
            long minutes = Long.parseLong(parts[1]);
            long remainder = parts.length == 3 ? Long.parseLong(parts[2]) : 0;
            if (minutes >= 60 || remainder >= 60)
                throw new IllegalArgumentException("Invalid step time");
            seconds = Math.addExact(Math.multiplyExact(Long.parseLong(parts[0]), 3600), minutes * 60 + remainder);
        } else {
            var matcher = UNITS.matcher(value);
            if (value.isEmpty() || !matcher.matches())
                throw new IllegalArgumentException("Unsupported step syntax");
            long[] factors = { 86400, 3600, 60, 1 };
            seconds = 0;
            for (int i = 0; i < factors.length; i++) {
                if (matcher.group(i + 1) != null) {
                    seconds = Math.addExact(seconds,
                            Math.multiplyExact(Long.parseLong(matcher.group(i + 1)), factors[i]));
                }
            }
        }
        if (seconds > MAX_EXACT_SECONDS)
            throw new IllegalArgumentException("Step exceeds bounded duration");
        return Math.round((seconds / 3600.) * 3600.);
    }

    static String duration(long seconds) {
        long hours = seconds / 3600;
        long minutes = seconds / 60 % 60;
        long remainder = seconds % 60;
        if (minutes == 0 && remainder == 0)
            return Long.toString(hours);
        return (hours == 0 ? "" : hours + "h") + (minutes == 0 ? "" : minutes + "m")
                + (remainder == 0 ? "" : remainder + "s");
    }
}
