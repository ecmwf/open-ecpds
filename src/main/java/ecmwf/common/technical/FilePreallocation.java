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

package ecmwf.common.technical;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout.PathElement;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Reserves the disk space of a file before it is written, so that a full file system is reported when the file is
 * created and not while its content is written (e.g. by several threads at different positions). On Linux the
 * fallocate(2) system call is used (through the foreign function API, which needs the Java option
 * --enable-native-access=ALL-UNNAMED, otherwise a warning is logged by the JVM). It is not posix_fallocate on purpose:
 * when the file system cannot reserve space posix_fallocate silently writes zeros in the whole file, while fallocate
 * fails with EOPNOTSUPP, which allows to detect it and to use another strategy.
 */
public final class FilePreallocation {
    private static final Logger _log = LogManager.getLogger(FilePreallocation.class);

    /** The outcome of a reservation. */
    public enum Result {
        /** The disk space is reserved and the file has its final size. */
        RESERVED,
        /** Not supported here (platform, file system or Java options): nothing was done. */
        UNSUPPORTED
    }

    private static final int ENOSPC = 28;
    private static final int EDQUOT = 122;
    private static final int EFBIG = 27;
    private static final int O_WRONLY = 1;

    private static final MethodHandle OPEN;
    private static final MethodHandle CLOSE;
    private static final MethodHandle FALLOCATE;
    private static final long ERRNO_OFFSET;

    static {
        MethodHandle open = null;
        MethodHandle close = null;
        MethodHandle fallocate = null;
        var errno = 0L;
        try {
            if (System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("linux")) {
                final var linker = Linker.nativeLinker();
                final var lookup = linker.defaultLookup();
                final var capture = Linker.Option.captureCallState("errno");
                errno = Linker.Option.captureStateLayout().byteOffset(PathElement.groupElement("errno"));
                open = linker.downcallHandle(
                        lookup.find("open").orElseThrow(), FunctionDescriptor.of(ValueLayout.JAVA_INT,
                                ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT),
                        capture, Linker.Option.firstVariadicArg(2));
                close = linker.downcallHandle(lookup.find("close").orElseThrow(),
                        FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT));
                fallocate = linker.downcallHandle(lookup.find("fallocate").orElseThrow(),
                        FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT,
                                ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG),
                        capture);
            }
        } catch (final Throwable t) {
            // No foreign function support, no fallocate in the C library or native access denied!
            _log.info("Space reservation not available ({}: {})", t.getClass().getSimpleName(), t.getMessage());
            open = null;
            close = null;
            fallocate = null;
        }
        OPEN = open;
        CLOSE = close;
        FALLOCATE = fallocate;
        ERRNO_OFFSET = errno;
    }

    private FilePreallocation() {
    }

    /**
     * Checks if the space of a file can be reserved with this platform and these Java options.
     *
     * @return true if available (the file system must still support it)
     */
    public static boolean isAvailable() {
        return FALLOCATE != null;
    }

    /**
     * Reserves the space for a file of the given size. The file must exist. If the reservation succeeds the file has
     * its final size.
     *
     * @param path
     *            the file
     * @param length
     *            the size of the file
     *
     * @return {@link Result#RESERVED} or {@link Result#UNSUPPORTED} (nothing was done)
     *
     * @throws IOException
     *             if there is not enough space (or quota) or for any other failure
     */
    public static Result reserve(final Path path, final long length) throws IOException {
        if (FALLOCATE == null || length <= 0) {
            return Result.UNSUPPORTED;
        }
        try (final var arena = Arena.ofConfined()) {
            final var state = arena.allocate(Linker.Option.captureStateLayout());
            final var name = arena.allocateFrom(path.toAbsolutePath().toString());
            final var fd = (int) OPEN.invokeExact(state, name, O_WRONLY, 0);
            if (fd < 0) {
                throw new IOException("Cannot open " + path + " to reserve its space (errno "
                        + state.get(ValueLayout.JAVA_INT, ERRNO_OFFSET) + ")");
            }
            try {
                final var rc = (int) FALLOCATE.invokeExact(state, fd, 0, 0L, length);
                if (rc == 0) {
                    return Result.RESERVED;
                }
                final var errno = state.get(ValueLayout.JAVA_INT, ERRNO_OFFSET);
                switch (errno) {
                case ENOSPC:
                    throw new IOException("No space left on device to reserve " + length + " byte(s) for " + path);
                case EDQUOT:
                    throw new IOException("Disk quota exceeded reserving " + length + " byte(s) for " + path);
                case EFBIG:
                    throw new IOException("File too large to reserve " + length + " byte(s) for " + path);
                default:
                    // EOPNOTSUPP (95), ENOSYS (38), EINVAL (22), ENODEV (19), EPERM (1)...: this file system does
                    // not reserve space, the free space can only be checked beforehand.
                    _log.debug("fallocate not supported for {} (errno {})", path, errno);
                    return Result.UNSUPPORTED;
                }
            } finally {
                final var ignored = (int) CLOSE.invokeExact(fd);
            }
        } catch (final IOException e) {
            throw e;
        } catch (final Throwable t) {
            throw new IOException("Could not reserve the space of " + path, t);
        }
    }

    /**
     * Checks that the file system of the path has at least the requested free space.
     *
     * @param path
     *            the path (a file or a directory)
     * @param length
     *            the space needed
     *
     * @throws IOException
     *             if there is not enough usable space
     */
    public static void checkFreeSpace(final Path path, final long length) throws IOException {
        final var usable = Files.getFileStore(path).getUsableSpace();
        if (usable < length) {
            throw new IOException("Not enough free space on the file system of " + path + " (" + usable
                    + " byte(s) available for " + length + " needed)");
        }
    }
}
