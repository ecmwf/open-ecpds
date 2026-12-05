// SPDX-License-Identifier: Apache-2.0
package ecmwf.fdb.internal;

import ecmwf.fdb.Endpoint;
import ecmwf.fdb.FdbException;
import ecmwf.fdb.SocketLifecycle;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

public final class Connection implements AutoCloseable {
    public static final long FEATURES = (1L << 0) | (1L << 1) | (1L << 3) | (1L << 10) | (1L << 11) | (1L << 13);

    private record Address(int client, int request) {
    }

    private record Session(String host, int pid, long thread, long time) {
        void write(Wire.Writer out) throws IOException {
            out.string(host).integer(pid).unsigned64(thread).nativeLong(time);
        }

        static Session read(Wire.Reader in) throws IOException {
            return new Session(in.string(), in.integer(), in.unsigned64(), in.nativeLong());
        }
    }

    private final Peer control;
    private Peer data;
    private final List<Thread> listeners = new ArrayList<>();
    private final Map<Address, Pending> pending = new ConcurrentHashMap<>();
    private final AtomicInteger nextRequest = new AtomicInteger(1);
    private final AtomicInteger nextClient = new AtomicInteger(1);
    private final Duration timeout;
    private volatile IOException failure;
    private long agreedFeatures;
    private boolean single;
    private volatile boolean closed;
    private final CompletableFuture<Void> serverExit = new CompletableFuture<>();

    public Connection(Endpoint endpoint, int mode, Duration timeout) throws IOException {
        this(endpoint, mode, timeout, SocketLifecycle.NONE);
    }

    public Connection(Endpoint endpoint, int mode, Duration timeout, SocketLifecycle sockets) throws IOException {
        if (mode != 1 && mode != 2)
            throw new IllegalArgumentException("Expected one or two connections");
        this.timeout = timeout;
        control = new Peer(endpoint, timeout, sockets);
        try {
            Session session = new Session("java-fdb", (int) ProcessHandle.current().pid(),
                    Thread.currentThread().getId(), Instant.now().getEpochSecond());
            Wire.Writer payload = new Wire.Writer();
            session.write(payload);
            payload.endpoint(endpoint).unsigned(3);
            Map<String, Object> offered = new LinkedHashMap<>();
            offered.put("RemoteFieldLocation", List.of(1));
            offered.put("NumberOfConnections", List.of(mode));
            offered.put("PreferSingleConnection", mode == 1);
            offered.put("EnabledFeatures", FEATURES);
            payload.value(offered);
            control.send(new Frame(2, true, 0, 0, payload.bytes()));
            Frame reply = control.receive(true);
            if (reply.message() == 3 || reply.message() == 202) {
                throw new FdbException(FdbException.Kind.SERVER, "FDB startup rejected");
            }
            if (reply.message() != 2 || !reply.control() || reply.client() != 0 || reply.request() != 0) {
                throw Wire.protocol("Unexpected startup response");
            }
            Wire.Reader in = new Wire.Reader(reply.payload());
            if (!session.equals(Session.read(in)))
                throw Wire.protocol("Startup session does not match");
            Session server = Session.read(in);
            Endpoint dataEndpoint = in.endpoint();
            Object value = in.value();
            in.finish();
            if (!(value instanceof Map<?, ?> capabilities))
                throw Wire.protocol("Invalid capabilities");
            Object locations = capabilities.get("RemoteFieldLocation");
            if (!List.of(1L).equals(locations) && !Long.valueOf(1).equals(locations)) {
                throw new FdbException(FdbException.Kind.UNSUPPORTED, "Unsupported remote field-location version");
            }
            Object connections = capabilities.get("NumberOfConnections");
            if (!List.of((long) mode).equals(connections) && !Long.valueOf(mode).equals(connections)) {
                throw Wire.protocol("Server chose a connection mode that was not offered");
            }
            Object features = capabilities.get("EnabledFeatures");
            if (!(features instanceof Long mask) || (mask & ~FEATURES) != 0) {
                throw Wire.protocol("Server capabilities exceed the offer");
            }
            agreedFeatures = mask;
            single = mode == 1;
            if (single) {
                data = control;
            } else {
                data = new Peer(dataEndpoint, timeout, sockets);
                Wire.Writer startup = new Wire.Writer();
                session.write(startup);
                server.write(startup);
                data.send(new Frame(2, false, 0, 0, startup.bytes()));
                listen(data, false);
            }
            listen(control, true);
        } catch (IOException | RuntimeException ex) {
            close();
            throw ex;
        }
    }

    private void listen(Peer peer, boolean controlSocket) {
        Thread listener = new Thread(() -> {
            try {
                while (failure == null) {
                    Frame frame = peer.receive(false);
                    if (!single && frame.control() != controlSocket)
                        throw Wire.protocol("Wrong response channel");
                    if (frame.message() == 1 && closed) {
                        if (controlSocket)
                            serverExit.complete(null);
                        return;
                    }
                    if (frame.message() == 3 || frame.message() == 202 || frame.message() == 1) {
                        throw new FdbException(FdbException.Kind.SERVER, "FDB rejected or terminated request "
                                + frame.request() + " for client " + frame.client());
                    }
                    Pending request = pending.get(new Address(frame.client(), frame.request()));
                    if (request == null)
                        throw Wire.protocol("Uncorrelated FDB response");
                    if (frame.message() == 200) {
                        if (!request.ack.complete(frame))
                            throw Wire.protocol("Duplicate acknowledgment");
                    } else {
                        request.enqueue(frame);
                    }
                }
            } catch (IOException ex) {
                fail(ex);
            } catch (RuntimeException ex) {
                fail(new FdbException(FdbException.Kind.CONNECTION, "FDB response reader stopped", ex));
            }
        }, "fdb-response-" + (controlSocket ? "control" : "data"));
        listener.setDaemon(true);
        listeners.add(listener);
        listener.start();
    }

    public int client() throws IOException {
        int id = nextClient.getAndIncrement();
        if (id <= 0 || id >= 0x7fff_ffff)
            throw Wire.protocol("Client ID space exhausted");
        return id;
    }

    public Pending reserve(int client) throws IOException {
        if (failure != null)
            throw failure;
        if (pending.size() >= 16)
            throw Wire.protocol("Too many active FDB requests");
        int id = nextRequest.incrementAndGet();
        if (id <= 0)
            throw Wire.protocol("Request ID space exhausted");
        Pending result = new Pending(new Address(client, id));
        pending.put(result.address, result);
        if (failure != null) {
            result.close();
            throw failure;
        }
        return result;
    }

    public void require(int message) throws IOException {
        if ((agreedFeatures & (1L << (message - 100))) == 0) {
            throw new FdbException(FdbException.Kind.UNSUPPORTED, "FDB operation not negotiated: " + message);
        }
    }

    public byte[] call(int message, int client, byte[] payload) throws IOException {
        try (Pending request = reserve(client)) {
            byte[] result = request.start(message, payload).payload();
            request.completed();
            return result;
        }
    }

    private synchronized void fail(IOException ex) {
        if (failure != null)
            return;
        failure = ex;
        serverExit.completeExceptionally(ex);
        control.close();
        if (data != null && data != control)
            data.close();
        pending.values().forEach(request -> request.ack.completeExceptionally(ex));
    }

    /** Interrupts active socket operations without waiting for the request owner. */
    public void cancel() {
        fail(new FdbException(FdbException.Kind.CONNECTION, "FDB connection cancelled"));
    }

    @Override
    public void close() {
        synchronized (this) {
            if (closed)
                return;
            closed = true;
        }
        if (failure == null && pending.isEmpty() && !listeners.isEmpty()) {
            control.prepareClose();
            if (!single && data != null)
                data.prepareClose();
            try {
                if (!single && data != null)
                    data.send(new Frame(1, false, 0, 0, new byte[0]));
                control.send(new Frame(1, true, 0, 0, new byte[0]));
                serverExit.get(timeout.toNanos(), TimeUnit.NANOSECONDS);
            } catch (IOException | ExecutionException | TimeoutException ignored) {
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        }
        fail(new FdbException(FdbException.Kind.CONNECTION, "FDB connection closed"));
        boolean interrupted = false;
        for (Thread listener : listeners) {
            if (listener == Thread.currentThread())
                continue;
            try {
                listener.join(Math.max(100, timeout.toMillis()));
            } catch (InterruptedException ex) {
                interrupted = true;
            }
        }
        if (interrupted)
            Thread.currentThread().interrupt();
        pending.clear();
    }

    public final class Pending implements AutoCloseable {
        private final Address address;
        private final CompletableFuture<Frame> ack = new CompletableFuture<>();
        private final ArrayBlockingQueue<Frame> messages = new ArrayBlockingQueue<>(4);
        private final long deadline = System.nanoTime() + timeout.toNanos();
        private boolean complete;

        private Pending(Address address) {
            this.address = address;
        }

        public Frame start(int message, byte[] payload) throws IOException {
            if (message >= 100 && message <= 116)
                require(message);
            try {
                control.send(new Frame(message, true, address.client, address.request, payload));
                return ack.get(Math.max(1, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw abort(new IOException("FDB operation interrupted", ex));
            } catch (TimeoutException ex) {
                throw abort(new FdbException(FdbException.Kind.TIMEOUT, "FDB acknowledgment deadline expired", ex));
            } catch (ExecutionException ex) {
                throw abort((IOException) ex.getCause());
            } catch (IOException ex) {
                throw abort(ex);
            }
        }

        public void blob(byte[] payload) throws IOException {
            try {
                data.send(new Frame(300, false, address.client, address.request, payload));
            } catch (IOException ex) {
                throw abort(ex);
            }
        }

        public Frame next() throws IOException {
            for (;;) {
                if (failure != null)
                    throw failure;
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0)
                    throw abort(new FdbException(FdbException.Kind.TIMEOUT, "FDB response deadline expired"));
                try {
                    Frame frame = messages.poll(Math.min(remaining, TimeUnit.MILLISECONDS.toNanos(100)),
                            TimeUnit.NANOSECONDS);
                    if (frame != null)
                        return frame;
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw abort(new IOException("FDB response interrupted", ex));
                }
            }
        }

        public void completed() {
            complete = true;
        }

        private void enqueue(Frame frame) throws IOException {
            try {
                while (failure == null) {
                    if (System.nanoTime() >= deadline) {
                        throw new FdbException(FdbException.Kind.TIMEOUT, "FDB response backpressure expired");
                    }
                    if (messages.offer(frame, 100, TimeUnit.MILLISECONDS))
                        return;
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IOException("FDB reader interrupted", ex);
            }
        }

        public IOException abort(IOException ex) {
            fail(ex);
            return ex;
        }

        @Override
        public void close() {
            if (!complete && failure == null) {
                fail(new FdbException(FdbException.Kind.CONNECTION, "FDB request abandoned"));
            }
            pending.remove(address, this);
            messages.clear();
        }
    }
}
