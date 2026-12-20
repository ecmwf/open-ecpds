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

    /**
     * The object used for one inspection. The scanners are shared between concurrent inspections, so those which keep
     * state while scanning return a new object here.
     *
     * @return the scanner to use for one inspection
     */
    default InspectionScanner instance() {
        return this;
    }

    /**
     * Tells if the scanner inspects a multi-file object (e.g. a Zarr store) through an {@link InspectionStore} instead
     * of a single file.
     *
     * @return true if {@link #scan(InputStream, InspectionStore, Consumer)} is used
     */
    default boolean usesStore() {
        return false;
    }

    /**
     * The files, in order of preference, whose version tag identifies the multi-file object.
     *
     * @return the paths relative to the root of the object
     */
    default List<String> versionMarkers() {
        return List.of();
    }

    /**
     * Finds the root of a multi-file object from the path selected by the user.
     *
     * @param path
     *            the path of the selected directory or file
     *
     * @return the root without trailing separator, or null if the path is not valid
     */
    default String storeRoot(final String path) {
        return null;
    }

    /**
     * Scans a multi-file object.
     *
     * @param input
     *            an empty stream, closed when the scan ends
     * @param store
     *            the access to the files of the object
     * @param consumer
     *            the consumer of the records
     *
     * @throws IOException
     *             if the object cannot be scanned
     */
    default void scan(final InputStream input, final InspectionStore store, final Consumer consumer)
            throws IOException {
        scan(input, consumer);
    }
}
