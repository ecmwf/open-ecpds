/*
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * In applying the License, ECMWF does not waive the privileges and immunities
 * granted to it by virtue of its status as an inter-governmental organization
 * nor does it submit to any jurisdiction.
 */

package ecmwf.common.checksum;

/**
 * ECMWF Product Data Store (OpenECPDS) Project
 *
 * @author Laurent Gougeon - syi@ecmwf.int, ECMWF.
 * @version 6.7.7
 * @since 2024-07-01
 */

import java.io.InputStream;
import java.io.OutputStream;
import java.security.NoSuchAlgorithmException;

/**
 * The Class Checksum.
 */
public abstract class Checksum {

    /**
     * The Enum Algorithm.
     */
    public enum Algorithm {

        /** The adler32. */
        ADLER32("Adler32", ".adler32"),

        /** The crc32. */
        CRC32("CRC32", ".crc32"),

        /** The md5. */
        MD5("MD5", ".md5"),

        /** The sha1. */
        SHA1("SHA-1", ".sha1"),

        /** The sha256. */
        SHA256("SHA-256", ".sha256");

        /** The name. */
        private final String name;

        /** The default sidecar file extension. */
        private final String extension;

        /**
         * Instantiates a new algorithm.
         *
         * @param name
         *            the name
         * @param extension
         *            the default sidecar file extension
         */
        Algorithm(final String name, final String extension) {
            this.name = name;
            this.extension = extension;
        }

        /**
         * Gets the name.
         *
         * @return the name
         */
        public String getName() {
            return name;
        }

        /**
         * Gets the default sidecar file extension for this algorithm (e.g. ".sha256").
         *
         * @return the extension
         */
        public String getExtension() {
            return extension;
        }
    }

    /**
     * Gets the algorithm.
     *
     * @param name
     *            the name
     *
     * @return the algorithm
     *
     * @throws java.security.NoSuchAlgorithmException
     *             the no such algorithm exception
     */
    public static Algorithm getAlgorithm(final String name) throws NoSuchAlgorithmException {
        for (final Algorithm algorithm : Algorithm.values()) {
            if (algorithm.name.equalsIgnoreCase(name)) {
                return algorithm;
            }
        }
        throw new NoSuchAlgorithmException(name);
    }

    /** Select the algorithm encoded in a checksum, or the legacy fallback. */
    public static Algorithm getAlgorithm(final String value, final Algorithm fallback) throws NoSuchAlgorithmException {
        if (value == null || value.indexOf(':') < 0) {
            return fallback;
        }
        final var prefix = value.substring(0, value.indexOf(':'));
        for (final var candidate : Algorithm.values()) {
            if (candidate.name().equalsIgnoreCase(prefix)) {
                final var digest = value.substring(value.indexOf(':') + 1);
                final int length = switch (candidate) {
                case ADLER32, CRC32 -> 8;
                case MD5 -> 32;
                case SHA1 -> 40;
                case SHA256 -> 64;
                };
                if (!digest.matches("[0-9a-f]+") || digest.length() > length || (candidate != Algorithm.ADLER32
                        && candidate != Algorithm.CRC32 && digest.length() != length)) {
                    throw new NoSuchAlgorithmException("Malformed checksum: " + value);
                }
                return candidate;
            }
        }
        throw new NoSuchAlgorithmException("Unknown checksum algorithm: " + prefix);
    }

    /** Return the digest without its optional algorithm tag. */
    public static String digest(final String value) {
        return value != null && value.indexOf(':') >= 0 ? value.substring(value.indexOf(':') + 1) : value;
    }

    /** Preserve the legacy untagged representation when generating a replacement. */
    public static String format(final String template, final String digest) {
        return template != null && template.indexOf(':') >= 0
                ? template.substring(0, template.indexOf(':') + 1) + digest : digest;
    }

    /** The original part of a possibly filtered checksum. */
    public static String original(final String value) {
        if (value == null) {
            return null;
        }
        final int index = value.indexOf('/');
        return index < 0 ? value : value.substring(0, index);
    }

    /** Return only an explicitly tagged, valid acquired SHA256. */
    public static String acquiredSha256(final String value) {
        final var original = original(value);
        if (original == null || !original.startsWith("sha256:")) {
            return null;
        }
        try {
            return getAlgorithm(original, Algorithm.ADLER32) == Algorithm.SHA256 ? digest(original) : null;
        } catch (final NoSuchAlgorithmException malformed) {
            return null;
        }
    }

    /**
     * Gets the checksum.
     *
     * @param algorithm
     *            the algorithm
     * @param in
     *            the in
     *
     * @return the checksum
     *
     * @throws java.security.NoSuchAlgorithmException
     *             the no such algorithm exception
     */
    public static Checksum getChecksum(final Algorithm algorithm, final InputStream in)
            throws NoSuchAlgorithmException {
        return getChecksum(null, algorithm, in);
    }

    /**
     * Gets the checksum.
     *
     * @param algorithm
     *            the algorithm
     * @param out
     *            the out
     *
     * @return the checksum
     *
     * @throws java.security.NoSuchAlgorithmException
     *             the no such algorithm exception
     */
    public static Checksum getChecksum(final Algorithm algorithm, final OutputStream out)
            throws NoSuchAlgorithmException {
        return getChecksum(null, algorithm, out);
    }

    /**
     * Gets the checksum.
     *
     * @param value
     *            the value
     * @param algorithm
     *            the algorithm
     * @param in
     *            the in
     *
     * @return the checksum
     *
     * @throws java.security.NoSuchAlgorithmException
     *             the no such algorithm exception
     */
    public static Checksum getChecksum(final String value, final Algorithm algorithm, final InputStream in)
            throws NoSuchAlgorithmException {
        final var selected = getAlgorithm(value, algorithm);
        final var expected = digest(value);
        return switch (selected) {
        case ADLER32 -> new Adler32(expected, in);
        case CRC32 -> new CRC32(expected, in);
        case MD5 -> new JDK(expected, Algorithm.MD5.name, in);
        case SHA1 -> new JDK(expected, Algorithm.SHA1.name, in);
        case SHA256 -> new JDK(expected, Algorithm.SHA256.name, in);
        default -> throw new NoSuchAlgorithmException();
        };
    }

    /**
     * Gets the checksum.
     *
     * @param value
     *            the value
     * @param algorithm
     *            the algorithm
     * @param out
     *            the out
     *
     * @return the checksum
     *
     * @throws java.security.NoSuchAlgorithmException
     *             the no such algorithm exception
     */
    public static Checksum getChecksum(final String value, final Algorithm algorithm, final OutputStream out)
            throws NoSuchAlgorithmException {
        final var selected = getAlgorithm(value, algorithm);
        final var expected = digest(value);
        return switch (selected) {
        case ADLER32 -> new Adler32(expected, out);
        case CRC32 -> new CRC32(expected, out);
        case MD5 -> new JDK(expected, Algorithm.MD5.name, out);
        case SHA1 -> new JDK(expected, Algorithm.SHA1.name, out);
        case SHA256 -> new JDK(expected, Algorithm.SHA256.name, out);
        default -> throw new NoSuchAlgorithmException();
        };
    }

    /**
     * Gets the native input stream.
     *
     * @return the native input stream
     */
    protected abstract InputStream getNativeInputStream();

    /**
     * Gets the input stream.
     *
     * @return the input stream
     */
    public abstract InputStream getInputStream();

    /**
     * Gets the native output stream.
     *
     * @return the native output stream
     */
    protected abstract OutputStream getNativeOutputStream();

    /**
     * Gets the output stream.
     *
     * @return the output stream
     */
    public abstract OutputStream getOutputStream();

    /**
     * Gets the value.
     *
     * @return the value
     */
    public abstract String getValue();
}
