// SPDX-License-Identifier: Apache-2.0
package ecmwf.fdb;

import java.io.IOException;

/** Categorized failures. Uncertain archive outcomes require external reconciliation, not blind retry. */
public final class FdbException extends IOException {
    public enum Kind {
        PROTOCOL, UNSUPPORTED, VALIDATION, SERVER, TIMEOUT, CONNECTION, UNCERTAIN_ARCHIVE_OUTCOME
    }

    private final Kind kind;

    public FdbException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public FdbException(Kind kind, String message, Throwable cause) {
        super(message, cause);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }
}
