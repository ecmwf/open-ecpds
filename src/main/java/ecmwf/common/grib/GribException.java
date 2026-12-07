// SPDX-License-Identifier: Apache-2.0
package ecmwf.common.grib;

import java.io.IOException;

/** Categorized failures while reading or inspecting GRIB data. */
public final class GribException extends IOException {
    public enum Kind {
        VALIDATION, UNSUPPORTED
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
