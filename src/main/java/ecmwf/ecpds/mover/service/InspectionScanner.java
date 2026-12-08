// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.mover.service;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;

interface InspectionScanner {
    record Observation(Map<String, String> identity, String status, Integer fieldNumber, String diagnosticKind,
            String diagnostic) {
        Observation(Map<String, String> identity, String status) {
            this(identity, status, null, null, null);
        }
    }

    // Exception messages are sent to the client and must not contain input values.
    final class UnsupportedFormat extends IOException {
        private static final long serialVersionUID = 1L;

        UnsupportedFormat(final String message) {
            super(message);
        }
    }

    final class InvalidFormat extends IOException {
        private static final long serialVersionUID = 1L;

        InvalidFormat(final String message) {
            super(message);
        }
    }

    final class Partial extends IOException {
        private static final long serialVersionUID = 1L;

        Partial(final String message) {
            super(message);
        }
    }

    @FunctionalInterface
    interface Consumer {
        void accept(Map<String, Object> record, List<Observation> observations) throws IOException;
    }

    void scan(InputStream input, Consumer consumer) throws IOException;
}
