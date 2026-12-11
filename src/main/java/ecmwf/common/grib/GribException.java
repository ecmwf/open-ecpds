// SPDX-License-Identifier: Apache-2.0
package ecmwf.common.grib;

import java.io.IOException;

/** Categorized GRIB failures and inspection diagnostics. */
public final class GribException extends IOException {
    public enum Kind {
        VALIDATION, UNSUPPORTED, WARNING
    }

    private final Kind kind;

    public GribException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }
}
