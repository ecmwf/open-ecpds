// SPDX-License-Identifier: Apache-2.0
package ecmwf.common.grib.internal;

import ecmwf.common.grib.GribException;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;

/** Characterized eckit numeric representation for decoded GRIB levels. */
final class GribNumber {
    private static final long MAX_EXACT = 9_000_000_000_000_000L;

    private GribNumber() {
    }

    static String format(double value) throws GribException {
        if (!Double.isFinite(value) || Math.abs(value) > MAX_EXACT)
            throw new GribException(GribException.Kind.UNSUPPORTED, "Uncharacterized numeric magnitude");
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
}
