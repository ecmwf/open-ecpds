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
package ecmwf.ecpds.mover.plugin.http;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.function.LongConsumer;

import ecmwf.common.ecaccess.EccmdException;
import ecmwf.common.technical.ProxySocket.DirectUploadTransport;
import ecmwf.common.technical.StreamPlugThread;

/**
 * HTTP body producer boundary. The caller must bind the body, declared length and transport to the same authenticated
 * and authorized request. Finish waits for receiver and Master completion; close before finish closes the transport,
 * but cannot guarantee rollback. Servlet EOF is the server's observed body completion, not proof that every client
 * framing error was detected. A failure during or after finish can leave the outcome uncertain.
 */
public final class DirectHttpUpload {
    private DirectHttpUpload() {
    }

    @FunctionalInterface
    public interface HandleOperation {
        void run(DirectHttpUploadSession.Handle handle) throws IOException, EccmdException;
    }

    /**
     * Runs one prepared operation and closes its handle exactly once, preserving the original failure when cleanup
     * rethrows the same exception instance.
     */
    public static void useHandle(final DirectHttpUploadSession.Handle handle, final HandleOperation operation)
            throws IOException, EccmdException {
        Throwable failure = null;
        try {
            operation.run(handle);
        } catch (final IOException | EccmdException | RuntimeException | Error e) {
            failure = e;
            throw e;
        } finally {
            try {
                handle.close();
            } catch (final IOException | RuntimeException | Error e) {
                if (failure == null) {
                    throw e;
                }
                if (failure != e) {
                    failure.addSuppressed(e);
                }
            }
        }
    }

    /**
     * Copies the observed body without transformation, verifies a nonnegative declared length, and finishes only after
     * EOF and successful input close. A length of -1 means unknown. The source and transport are owned by this call.
     */
    public static void receive(final InputStream source, final long declaredLength,
            final DirectUploadTransport transport) throws IOException {
        receive(source, declaredLength, transport, ignored -> {
        });
    }

    /**
     * As {@link #receive(InputStream, long, DirectUploadTransport)}, with progress after each successful output write.
     * Returns the number of bytes accepted after successful finish.
     */
    public static long receive(final InputStream source, final long declaredLength,
            final DirectUploadTransport transport, final LongConsumer progress) throws IOException {
        OutputStream output = null;
        long total = 0;
        boolean sourceOwned = false;
        boolean finished = false;
        Throwable failure = null;
        try {
            if (source == null || transport == null || progress == null || declaredLength < -1) {
                throw new IOException("Invalid direct HTTP upload");
            }
            final var body = StreamPlugThread.checkedInput(source);
            sourceOwned = true;
            Throwable bodyFailure = null;
            try {
                output = transport.open();
                if (output == null) {
                    throw new IOException("Missing direct upload output");
                }
                final var buffer = new byte[64 * 1024];
                int count;
                while ((count = body.read(buffer)) != -1) {
                    if (count == 0 || count > Long.MAX_VALUE - total
                            || (declaredLength >= 0 && count > declaredLength - total)) {
                        throw new IOException("Invalid HTTP upload body length");
                    }
                    output.write(buffer, 0, count);
                    total += count;
                    progress.accept(count);
                }
                StreamPlugThread.checkInputFailure(body);
                if (declaredLength >= 0 && total != declaredLength) {
                    throw new IOException("HTTP upload body shorter than Content-Length");
                }
            } catch (final IOException | RuntimeException | Error e) {
                bodyFailure = e;
                throw e;
            } finally {
                try {
                    body.close();
                } catch (final IOException | RuntimeException | Error e) {
                    if (bodyFailure == null) {
                        throw e;
                    }
                    if (bodyFailure != e) {
                        bodyFailure.addSuppressed(e);
                    }
                }
            }
            if (Thread.currentThread().isInterrupted()) {
                throw new IOException("HTTP upload interrupted");
            }
            output.flush();
            transport.finish();
            finished = true;
            return total;
        } catch (final IOException | RuntimeException | Error e) {
            failure = e;
            throw e;
        } finally {
            Throwable cleanup = null;
            if (!sourceOwned && source != null) {
                try {
                    source.close();
                } catch (final IOException | RuntimeException | Error e) {
                    cleanup = e;
                }
            }
            if (!finished && transport != null) {
                try {
                    transport.close();
                } catch (final IOException | RuntimeException | Error e) {
                    cleanup = merge(cleanup, e);
                }
            }
            if (output != null) {
                try {
                    output.close();
                } catch (final IOException | RuntimeException | Error e) {
                    cleanup = merge(cleanup, e);
                }
            }
            if (finished && transport != null) {
                try {
                    transport.close();
                } catch (final IOException | RuntimeException | Error e) {
                    cleanup = merge(cleanup, e);
                }
            }
            if (cleanup != null) {
                if (failure != null) {
                    if (failure != cleanup) {
                        failure.addSuppressed(cleanup);
                    }
                } else if (cleanup instanceof final IOException io) {
                    throw io;
                } else if (cleanup instanceof final RuntimeException runtime) {
                    throw runtime;
                } else {
                    throw (Error) cleanup;
                }
            }
        }
    }

    private static Throwable merge(final Throwable first, final Throwable next) {
        if (first == null) {
            return next;
        }
        if (first != next) {
            first.addSuppressed(next);
        }
        return first;
    }
}
