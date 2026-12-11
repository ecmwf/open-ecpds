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

package ecmwf.ecpds.master.plugin.ecpds;

/**
 * ECMWF Product Data Store (OpenECPDS) Project
 *
 * @author Laurent Gougeon - syi@ecmwf.int, ECMWF.
 * @version 6.7.7
 * @since 2024-07-01
 */

import static ecmwf.common.ectrans.ECtransGroups.Module.DESTINATION_INCOMING;
import static ecmwf.common.ectrans.ECtransOptions.DESTINATION_INCOMING_DATE_FORMAT;
import static ecmwf.common.ectrans.ECtransOptions.DESTINATION_INCOMING_DELAY;
import static ecmwf.common.ectrans.ECtransOptions.DESTINATION_INCOMING_EVENT;
import static ecmwf.common.ectrans.ECtransOptions.DESTINATION_INCOMING_FAIL_ON_METADATA_PARSING_ERROR;
import static ecmwf.common.ectrans.ECtransOptions.DESTINATION_INCOMING_LIFETIME;
import static ecmwf.common.ectrans.ECtransOptions.DESTINATION_INCOMING_METADATA;
import static ecmwf.common.ectrans.ECtransOptions.DESTINATION_INCOMING_PRIORITY;
import static ecmwf.common.ectrans.ECtransOptions.DESTINATION_INCOMING_STANDBY;
import static ecmwf.common.ectrans.ECtransOptions.DESTINATION_INCOMING_TMP_PATTERN;
import static ecmwf.common.ectrans.ECtransOptions.DESTINATION_INCOMING_TMP_DETECT;
import static ecmwf.common.ectrans.ECtransOptions.DESTINATION_INCOMING_VERSION;
import static ecmwf.common.text.Util.isNotEmpty;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.PrintStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import ecmwf.common.database.Destination;
import ecmwf.common.technical.Cnf;
import ecmwf.common.technical.Pair;
import ecmwf.common.technical.ProxySocket.DirectUploadTransport;
import ecmwf.common.technical.StreamPlugThread;
import ecmwf.common.technical.VerifiedUpload;
import ecmwf.common.text.Format;
import ecmwf.common.version.Version;
import ecmwf.ecpds.master.plugin.ecpds.request.ECpdsCompleted;
import ecmwf.ecpds.master.plugin.ecpds.request.ECpdsExpected;
import ecmwf.ecpds.master.plugin.ecpds.request.ECpdsPut;
import ecmwf.ecpds.master.plugin.ecpds.request.ECpdsSelect;
import ecmwf.ecpds.master.plugin.ecpds.request.ECpdsStarted;
import ecmwf.ecpds.master.plugin.ecpds.request.ECpdsWaitForGroup;
import ecmwf.ecpds.master.transfer.DestinationOption;

/**
 * The Class ECpdsClient.
 */
public final class ECpdsClient {
    /** The Constant _log. */
    private static final Logger _log = LogManager.getLogger(ECpdsClient.class);

    /** The Constant _host. */
    private static final String HOST = Cnf.at("ECpdsPlugin", "host", Cnf.at("Login", "hostName", "localhost"));

    /** The Constant _port. */
    private static final int PORT = Cnf.at("ECpdsPlugin", "port", Cnf.at("Ports", "ecpds", 6640));

    /**
     * The Constant SO_TIMEOUT. Applied to every socket this client opens to the master or to a DataMover, so that a
     * peer which stops responding mid-exchange (e.g. a wedged/unreachable DataMover) causes a blocking read to fail
     * with a {@link java.net.SocketTimeoutException} instead of hanging the calling thread - and, on the acquisition
     * path, the lock it holds on the master - forever. Each successful read resets the timer, so a slow but progressing
     * transfer is not affected.
     */
    private static final int SO_TIMEOUT = Cnf.at("ECpdsClient", "soTimeOut", 60000);

    private static final boolean VERIFIED_UPLOAD = Cnf.at("ECpdsClient", "verifiedUpload", false);

    /** The Constant SECRET. */
    private static final String SECRET = Cnf.at("Security", "cliSharedSecret", "");

    /** The Constant CHALLENGE_SIZE. */
    private static final int CHALLENGE_SIZE = 32;

    /**
     * The size, in bytes, of the Base64-encoded challenge as sent on the wire by the server (the server Base64 encodes
     * the raw {@link #CHALLENGE_SIZE}-byte challenge before writing it to the socket - see
     * {@link ecmwf.common.plugin.SimplePlugin#startConnection(java.net.Socket)}), so this is what must actually be read
     * from the stream, not {@link #CHALLENGE_SIZE} raw bytes.
     */
    private static final int BASE64_ENCODED_CHALLENGE_SIZE = 4 * ((CHALLENGE_SIZE + 2) / 3);

    /**
     * Hide the default constructor!
     */
    private ECpdsClient() {
    }

    /**
     * Single-use ownership of an ordinary relay's outgoing control and payload sockets. Closing fences final ACK
     * acceptance and closes even sockets still connecting. ACK acceptance which wins before close is not undone; this
     * is not durable accounting, target cancellation/recovery or proof that publication was aborted.
     */
    public static final class RelayOwnership implements Closeable {
        private final List<Socket> sockets = new ArrayList<>(2);
        private boolean started;
        private boolean closed;
        private boolean accepted;

        private synchronized RelayOwnership start() throws IOException {
            if (started || closed) {
                throw new IOException("Relay ownership already used or closed");
            }
            started = true;
            return this;
        }

        private synchronized void requireOpen() throws IOException {
            if (closed) {
                throw new IOException("Relay ownership closed");
            }
        }

        private Socket connect(final String host, final int port) throws IOException {
            final var socket = new Socket();
            try {
                synchronized (this) {
                    requireOpen();
                    sockets.add(socket);
                }
                socket.connect(new InetSocketAddress(host, port));
                socket.setSoTimeout(SO_TIMEOUT);
                requireOpen();
                return socket;
            } catch (final IOException | RuntimeException | Error failure) {
                release(socket);
                throw failure;
            }
        }

        private void release(final Socket socket) {
            StreamPlugThread.closeQuietly(socket);
            synchronized (this) {
                sockets.remove(socket);
            }
        }

        private synchronized long accept(final long file) throws IOException {
            requireOpen();
            if (accepted) {
                throw new IOException("Relay acknowledgment already accepted");
            }
            accepted = true;
            return file;
        }

        @Override
        public void close() {
            final List<Socket> retained;
            synchronized (this) {
                closed = true;
                retained = new ArrayList<>(sockets);
            }
            for (final var socket : retained) {
                StreamPlugThread.closeQuietly(socket);
            }
            synchronized (this) {
                sockets.removeAll(retained);
            }
        }
    }

    /**
     * Computes the HMAC-SHA256 response based on the provided challenge.
     *
     * This method takes a byte array representing the challenge received from the server, initializes the HMAC with a
     * predefined secret key, and computes the HMAC digest. The resulting byte array is returned as the response.
     *
     * @param challenge
     *            A byte array containing the challenge data from the server.
     *
     * @return A byte array containing the computed HMAC response. Returns an empty array if an error occurs during
     *         computation.
     */
    private static byte[] computeResponse(byte[] challenge) {
        try {
            var mac = Mac.getInstance("HmacSHA256");
            var secretKeySpec = new SecretKeySpec(SECRET.getBytes(), "HmacSHA256");
            mac.init(secretKeySpec);
            return mac.doFinal(challenge); // Compute HMAC using the challenge
        } catch (Exception e) {
            return new byte[0]; // Return an empty array on error
        }
    }

    /**
     * Handles the challenge-response authentication process with the server.
     *
     * This method reads a challenge from the server, computes the corresponding HMAC response using the predefined
     * secret key, and sends the response back to the server. It ensures that the entire challenge is read before
     * proceeding with the computation.
     *
     * @param input
     *            The InputStream to read the challenge from the server.
     * @param output
     *            The OutputStream to send the computed response back to the server.
     *
     * @throws IOException
     */
    private static void handleChallenge(final InputStream input, final OutputStream output) throws IOException {
        if (!SECRET.isEmpty()) {
            // Receive the Base64-encoded challenge from the server (the server encodes the raw challenge bytes
            // before sending them - see SimplePlugin#startConnection), so we must read the encoded size and decode
            // it back to the original bytes before computing the HMAC, exactly like the "ecpds" CLI (C) client does.
            final byte[] encodedChallenge = new byte[BASE64_ENCODED_CHALLENGE_SIZE];
            var totalRead = 0;
            while (totalRead < BASE64_ENCODED_CHALLENGE_SIZE) {
                final var bytesRead = input.read(encodedChallenge, totalRead,
                        BASE64_ENCODED_CHALLENGE_SIZE - totalRead);
                if (bytesRead < 0) {
                    throw new IOException("Incomplete challenge");
                }
                totalRead += bytesRead;
            }
            final byte[] challenge;
            try {
                challenge = Base64.getDecoder().decode(new String(encodedChallenge, StandardCharsets.UTF_8));
            } catch (final IllegalArgumentException e) {
                throw new IOException("Invalid Base64 challenge", e);
            }
            if (challenge.length != CHALLENGE_SIZE) {
                throw new IOException("Decoded challenge size mismatch");
            }
            // Compute response
            byte[] response = computeResponse(challenge);
            // Send response to server
            output.write(response);
            output.flush();
        }
    }

    /**
     * read.
     *
     * @param in
     *            the in
     *
     * @return the string
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private static String read(final BufferedReader in) throws IOException {
        return read(in, null);
    }

    /**
     * read.
     *
     * @param in
     *            the in
     * @param parameterName
     *            the parameter name
     *
     * @return the string
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private static String read(final BufferedReader in, final String parameterName) throws IOException {
        final var result = in.readLine();
        if (result == null) {
            throw new IOException("Connection closed");
        }
        final var message = result.trim();
        if (message.startsWith("+")) {
            // The message is in the form: "+message"
            if (parameterName == null) {
                return message.substring(1);
            }
            // The message is in the form: "+PARAMETER-NAME message". Let's
            // check if this is the parameter name we are expecting and extract
            // the message
            var toReturn = message.substring(1);
            final var lowerCase = toReturn.toLowerCase();
            if (!lowerCase.startsWith(parameterName.toLowerCase())) {
                if (lowerCase.startsWith("message ")) {
                    throw new IOException(toReturn.substring(8));
                } else {
                    throw new IOException("Unexpected parameter");
                }
            }
            toReturn = toReturn.substring(parameterName.length()).trim();
            _log.debug("Received: {}", toReturn);
            return toReturn;
        }
        if (message.startsWith("-")) {
            throw new IOException(message.substring(1));
        } else {
            throw new IOException("Bad message format: " + message);
        }
    }

    /**
     * write.
     *
     * @param out
     *            the out
     * @param message
     *            the message
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private static void write(final PrintStream out, final String message) {
        _log.debug("Sending: \"{}\"", message);
        out.println(message);
        out.flush();
    }

    /**
     * write.
     *
     * @param out
     *            the out
     * @param name
     *            the name
     * @param value
     *            the value
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private static void write(final PrintStream out, final String name, final Object value) {
        if (value != null) {
            write(out, name + " " + value);
        }
    }

    private static boolean negotiateUpload(final PrintStream mover, final BufferedReader moverIn, final String target)
            throws IOException {
        return negotiateUpload(mover, moverIn, target, false);
    }

    private static boolean negotiateUpload(final PrintStream mover, final BufferedReader moverIn, final String target,
            final boolean requireVerified) throws IOException {
        if (VERIFIED_UPLOAD || requireVerified) {
            write(mover, "OPTS ecproxy.verified1=yes");
        }
        write(mover, "TARGET", target);
        if (mover.checkError()) {
            throw new IOException("Unable to negotiate upload");
        }
        final var capability = read(moverIn, "CONNECT");
        if ((VERIFIED_UPLOAD || requireVerified) && VerifiedUpload.CAPABILITY.equals(capability)) {
            return true;
        }
        if ("1".equals(capability)) {
            if (requireVerified) {
                throw new IOException("Direct PUT requires verified upload support");
            }
            return false;
        }
        throw new IOException("Unexpected upload capability: " + capability);
    }

    private static long upload(final Socket socket, final PrintStream mover, final InputStream source,
            final long expected, final boolean verified) throws IOException {
        write(mover, verified ? "VSIZE " + expected : "SIZE " + expected);
        if (mover.checkError()) {
            throw new IOException("Unable to start upload");
        }
        final long size = verified ? VerifiedUpload.send(source, socket.getOutputStream(), expected)
                : StreamPlugThread.copy(socket.getOutputStream(), source, StreamPlugThread.DEFAULT_BUFF_SIZE);
        if (!verified && expected == -1) {
            socket.shutdownOutput();
        }
        return size;
    }

    /**
     * Gets the data file id.
     *
     * @param message
     *            the message
     *
     * @return the long
     *
     * @throws IOException
     *             Signals that an I/O exception has occurred.
     */
    private static long getDataFileId(final String message) throws IOException {
        final int pos1;
        final int pos2;
        if ((pos1 = message.indexOf("(DatafileId=")) >= 0 && (pos2 = message.substring(pos1 + 12).indexOf(")")) > 0) {
            try {
                // Parse the DataFileId from the message
                return Long.parseLong(message.substring(pos1 + 12, pos1 + 12 + pos2));
            } catch (final Throwable ignored) {
                // Ignored!
            }
        }
        // This is not a DatafileId so it has to be an error message!
        throw new IOException(message);
    }

    /**
     * The retained normal PUT control session, with no payload stream or retry. Its physical target and eligible mover
     * order come only from the Master.
     */
    public static final class PreparedPut implements AutoCloseable {
        private final Socket socket;
        private final PrintStream master;
        private final BufferedReader masterIn;
        private final String target;
        private final String ecproxyList;
        private final long started = System.currentTimeMillis();
        private final AtomicInteger state = new AtomicInteger();

        private PreparedPut(final Socket socket, final PrintStream master, final BufferedReader masterIn,
                final String target, final String ecproxyList) {
            this.socket = socket;
            this.master = master;
            this.masterIn = masterIn;
            this.target = target;
            this.ecproxyList = ecproxyList;
        }

        public String target() {
            return target;
        }

        public List<String> eligibleMovers() {
            final var parts = ecproxyList.split("\\|");
            final var ordered = new ArrayList<String>(parts.length);
            for (int i = parts.length - 1; i >= 0; i--) {
                if (!parts[i].isBlank()) {
                    ordered.add(parts[i]);
                }
            }
            return List.copyOf(ordered);
        }

        /**
         * Only call after independent authenticated target confirmation. The identity must be the configured identity
         * for an eligible PUT mover.
         */
        public long completeSelected(final String selectedAddress, final String selectedMoverName, final long bytes)
                throws IOException {
            if (!eligibleMovers().contains(selectedAddress) || selectedMoverName == null || selectedMoverName.isBlank()
                    || selectedMoverName.length() > 255 || selectedMoverName.chars().anyMatch(Character::isISOControl)
                    || selectedMoverName.indexOf('|') >= 0 || selectedMoverName.indexOf('(') >= 0
                    || selectedMoverName.indexOf(')') >= 0 || bytes < 0) {
                throw new IOException("Invalid confirmed Master PUT outcome");
            }
            return complete("+Transfer successful (" + selectedMoverName + "|" + started + "|"
                    + Math.max(0, System.currentTimeMillis() - started) + ")", bytes);
        }

        private long complete(final String stat, final long bytes) throws IOException {
            if (!state.compareAndSet(0, 1)) {
                throw new IOException("PUT completion already attempted or closed");
            }
            write(master, "HOST " + stat);
            write(master, "SIZE " + bytes);
            write(master, "BYE");
            if (master.checkError()) {
                throw new IOException("Master PUT completion write failed");
            }
            final long fileId = getDataFileId(read(masterIn, "MESSAGE"));
            state.set(2);
            return fileId;
        }

        @Override
        public void close() {
            state.set(3);
            StreamPlugThread.closeQuietly(socket);
        }
    }

    private static PreparedPut beginPut(final Socket masterSocket, final int timeout, final String from,
            final Destination destination, final String filename, final long timeFile, final long timeBase)
            throws IOException {
        return beginPut(masterSocket, timeout, from, destination, filename, timeFile, timeBase, -1);
    }

    private static PreparedPut beginPut(final Socket masterSocket, final int timeout, final String from,
            final Destination destination, final String filename, final long timeFile, final long timeBase,
            final long expected) throws IOException {
        try {
            masterSocket.setSoTimeout(timeout);
            final var masterInput = masterSocket.getInputStream();
            final var masterOutput = masterSocket.getOutputStream();
            handleChallenge(masterInput, masterOutput);
            final var destinationName = destination.getName();
            final var setup = DESTINATION_INCOMING.getECtransSetup(destination.getData());
            final var master = new PrintStream(masterOutput);
            final var masterIn = new BufferedReader(new InputStreamReader(masterInput));
            // The order VERSION, FROM, USER, MESSAGE and REMOTEIP matters!
            write(master, "VERSION " + Version.getFullVersion() + " ("
                    + (DestinationOption.isAcquisition(destination.getType()) ? "acquisition" : "other") + ")");
            write(master, "FROM " + from);
            write(master, "USER -");
            read(masterIn, "MESSAGE");
            write(master, "REMOTEIP -");
            write(master, "DESTINATION " + destinationName);
            write(master, "TIMEFILE " + timeFile / 1000L);
            write(master, "ORIGINAL " + filename);
            write(master, "SOURCE " + filename);
            final var uniqueName = setup.getString(DESTINATION_INCOMING_VERSION);
            if (isNotEmpty(uniqueName)) {
                final var format = setup.getString(DESTINATION_INCOMING_DATE_FORMAT);
                final var sb = new StringBuilder(uniqueName);
                Format.replaceAll(sb, "$date", Format.formatTime(format, System.currentTimeMillis()));
                Format.replaceAll(sb, "$timestamp", System.currentTimeMillis());
                Format.replaceAll(sb, "$destination", destinationName);
                Format.replaceAll(sb, "$target", filename);
                Format.replaceAll(sb, "$original", filename);
                Format.replaceAll(sb, "$timefile", timeFile);
                write(master, "UNIQUENAME " + sb.toString());
            }
            write(master, "TARGET " + filename);
            write(master,
                    "STANDBY " + ((setup.getBoolean(DESTINATION_INCOMING_TMP_DETECT)
                            && setup.matches(DESTINATION_INCOMING_TMP_PATTERN, filename))
                            || setup.getBoolean(DESTINATION_INCOMING_STANDBY)));
            write(master, "PRIORITY " + setup.getInteger(DESTINATION_INCOMING_PRIORITY));
            write(master, "EVENT " + setup.getBoolean(DESTINATION_INCOMING_EVENT));
            write(master, "METADATA date=" + Format.formatTime("yyyyMMdd", timeBase) + "00");
            final var currentTime = System.currentTimeMillis();
            final var metadata = setup.replace(
                    new Pair<>("$date",
                            Format.formatTime(setup.getString(DESTINATION_INCOMING_DATE_FORMAT), currentTime)),
                    new Pair<>("$timestamp", currentTime), new Pair<>("$destination[]", destinationName),
                    new Pair<>("$target[]", filename), new Pair<>("$original[]", filename),
                    new Pair<>("$timefile", timeFile / 1000L * 1000L)).getString(DESTINATION_INCOMING_METADATA);
            if (isNotEmpty(metadata)) {
                try {
                    write(master, "METADATA " + Format.choose(metadata));
                } catch (final Exception exception) {
                    if (setup.getBoolean(DESTINATION_INCOMING_FAIL_ON_METADATA_PARSING_ERROR)) {
                        throw new IOException(
                                Format.getLastMessage(exception, "filename does not match required pattern"));
                    }
                    _log.warn("Parsing metadata", exception);
                }
            }
            final var delay = setup.getDuration(DESTINATION_INCOMING_DELAY);
            if (delay != null && delay.isPositive()) {
                write(master, "DELAY " + delay);
            }
            final var lifeTime = setup.getDuration(DESTINATION_INCOMING_LIFETIME);
            if (lifeTime != null && lifeTime.isPositive()) {
                write(master, "LIFETIME " + lifeTime);
            }
            write(master, "FORCE " + true);
            if (expected >= 0) {
                write(master, "SIZE " + expected);
            }
            write(master, "PUT");
            final var target = read(masterIn, "TARGET");
            final var ecproxyList = read(masterIn, "ECPROXY");
            if (!"Please continue".equals(read(masterIn, ""))) {
                write(master, "-Unexpected reply from master");
                throw new IOException("Unexpected reply from master");
            }
            return new PreparedPut(masterSocket, master, masterIn, target, ecproxyList);
        } catch (final IOException | RuntimeException failure) {
            StreamPlugThread.closeQuietly(masterSocket);
            throw failure;
        }
    }

    /**
     * The ordinary Master PUT control path with a direct mover data stream. A size of -1 is allowed; VERIFIED1's
     * terminal record is required in both cases so an aborted unknown-length producer cannot look like success. No
     * mover or relay retry is safe once started.
     */
    public static DirectUploadTransport openDirectPut(final String host, final String from,
            final Destination destination, final String filename, final long timeFile, final long timeBase,
            final long expected) throws IOException {
        return openDirectPut(host, PORT, from, destination, filename, timeFile, timeBase, expected);
    }

    public static DirectUploadTransport openDirectPut(final String host, final int port, final String from,
            final Destination destination, final String filename, final long timeFile, final long timeBase,
            final long expected) throws IOException {
        if (host == null || host.isBlank() || port < 1 || port > 65535 || expected < -1) {
            throw new IOException("Direct PUT requires a Master host and a valid length");
        }
        final var retained = new RelayOwnership().start();
        try {
            final var prepared = beginPut(retained.connect(host, port), SO_TIMEOUT, from, destination, filename,
                    timeFile, timeBase, expected);
            final var movers = prepared.eligibleMovers();
            if (movers.isEmpty()) {
                throw new IOException("No Data Mover for PUT");
            }
            final var address = movers.get(0);
            final var index = address.lastIndexOf(':');
            if (index <= 0) {
                throw new IOException("Invalid Data Mover address");
            }
            final int moverPort;
            try {
                moverPort = Integer.parseInt(address.substring(index + 1));
            } catch (final NumberFormatException e) {
                throw new IOException("Invalid Data Mover port", e);
            }
            final var socket = retained.connect(address.substring(0, index), moverPort);
            final var input = socket.getInputStream();
            final var output = socket.getOutputStream();
            handleChallenge(input, output);
            final var mover = new PrintStream(output);
            final var moverIn = new BufferedReader(new InputStreamReader(input));
            write(mover, "ECPDS " + Version.getFullVersion());
            if (!negotiateUpload(mover, moverIn, prepared.target, true)) {
                throw new IOException("Direct PUT requires verified upload support");
            }
            write(mover, "VSIZE " + expected);
            if (mover.checkError()) {
                throw new IOException("Unable to start direct PUT");
            }
            final var sender = VerifiedUpload.sender(output, expected);
            return new DirectUploadTransport() {
                private boolean opened;
                private boolean closed;
                private boolean finished;
                private long sent;
                private final OutputStream bounded = new OutputStream() {
                    @Override
                    public void write(final int b) throws IOException {
                        write(new byte[] { (byte) b }, 0, 1);
                    }

                    @Override
                    public void write(final byte[] bytes, final int offset, final int length) throws IOException {
                        if (closed || finished || length < 0 || sent > Long.MAX_VALUE - length
                                || expected >= 0 && length > expected - sent) {
                            throw new IOException("Invalid direct PUT length or state");
                        }
                        sender.write(bytes, offset, length);
                        sent += length;
                    }

                    @Override
                    public void flush() throws IOException {
                        sender.flush();
                    }
                };

                @Override
                public synchronized OutputStream open() throws IOException {
                    if (opened || closed) {
                        throw new IOException("Direct PUT already opened or closed");
                    }
                    opened = true;
                    return bounded;
                }

                @Override
                public synchronized void finish() throws IOException {
                    if (!opened || closed || finished || expected >= 0 && sent != expected) {
                        throw new IOException("Incomplete direct PUT");
                    }
                    sender.finish();
                    final var stat = read(moverIn, "STAT");
                    read(moverIn, "BYE");
                    write(mover, "BYE");
                    retained.accept(prepared.complete(stat, sent));
                    finished = true;
                }

                @Override
                public synchronized void close() throws IOException {
                    closed = true;
                    try {
                        sender.close();
                    } finally {
                        retained.close();
                    }
                }
            };
        } catch (final IOException | RuntimeException | Error failure) {
            retained.close();
            throw failure;
        }
    }

    /**
     * This method is used by the incoming ftp/sftp server through the DataFileAccessImpl class (mkdir and
     * getProxySocketOutput). This is were the metadata is built. This upload does not trigger an incoming history in
     * the ecpds plugin.
     *
     * @param from
     *            the from
     * @param destination
     *            the destination
     * @param filename
     *            the filename
     * @param in
     *            the in
     * @param timeFile
     *            the time file
     * @param timeBase
     *            the time base
     *
     * @return the long
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public static long put(final String from, final Destination destination, final String filename,
            final InputStream in, final long timeFile, final long timeBase) throws IOException {
        return put(from, destination, filename, in, timeFile, timeBase, new RelayOwnership());
    }

    /** Attach ownership to the ticket before calling; an earlier close prevents any connection. */
    public static long put(final String from, final Destination destination, final String filename,
            final InputStream in, final long timeFile, final long timeBase, final RelayOwnership ownership)
            throws IOException {
        try (final var retained = Objects.requireNonNull(ownership).start();
                final var prepared = beginPut(retained.connect(HOST, PORT), SO_TIMEOUT, from, destination, filename,
                        timeFile, timeBase)) {
            long fileSize = -1;
            final var master = prepared.master;
            final var target = prepared.target;
            final var ecproxyList = prepared.ecproxyList;
            String stat = null;
            final var parts = ecproxyList.split("\\|");
            for (int i = parts.length - 1; i >= 0; i--) {
                final var currentEcproxy = parts[i];
                var ecproxyAddress = currentEcproxy;
                final var index = ecproxyAddress.indexOf(":");
                if (index != -1) {
                    Socket moverSocket = null;
                    try {
                        final var ecproxyPort = Short.parseShort(ecproxyAddress.substring(index + 1));
                        ecproxyAddress = ecproxyAddress.substring(0, index);
                        moverSocket = retained.connect(ecproxyAddress, ecproxyPort);
                        _log.debug("Connected to mover {}:{}", ecproxyAddress, ecproxyPort);
                        final var moverInput = moverSocket.getInputStream();
                        final var moverOutput = moverSocket.getOutputStream();
                        handleChallenge(moverInput, moverOutput);
                        final var mover = new PrintStream(moverOutput);
                        final var moverIn = new BufferedReader(new InputStreamReader(moverInput));
                        write(mover, "ECPDS " + Version.getFullVersion());
                        final var verified = negotiateUpload(mover, moverIn, target);
                        _log.debug("Sending file content");
                        fileSize = upload(moverSocket, mover, in, -1, verified);
                        if (_log.isDebugEnabled()) {
                            _log.debug("Sent {}", Format.formatSize(fileSize));
                        }
                        stat = read(moverIn, "STAT");
                        read(moverIn, "BYE");
                        write(mover, "BYE");
                        break;
                    } catch (final Throwable t) {
                        // Abort rather than trying the next mover: "in" is a general InputStream that has already
                        // been partially consumed by the failed copy above, so it can't be safely replayed to
                        // another mover without risking a truncated/corrupt upload.
                        _log.debug("Communicating with ecproxy: {}", currentEcproxy, t);
                        throw new IOException("Communicating with ecproxy: " + currentEcproxy + ": " + t.getMessage());
                    } finally {
                        retained.release(moverSocket);
                    }
                }
            }
            if (stat != null && fileSize != -1) {
                return retained.accept(prepared.complete(stat, fileSize));
            } else {
                final var message = "Transmission failed to each Data Mover";
                write(master, "-" + message);
                throw new IOException(message);
            }
        }
    }

    /**
     * This method is used from the AcquisitionThread on the MasterServer when a body is found in a notification.
     *
     * @param from
     *            the from
     * @param user
     *            the user
     * @param destination
     *            the destination
     * @param hostForAcquisition
     *            the host for acquisition
     * @param metadata
     *            the metadata
     * @param original
     *            the original
     * @param uniqueName
     *            the unique name
     * @param target
     *            the target
     * @param timeFile
     *            the time file
     * @param fileSize
     *            the file size
     * @param event
     *            the event
     * @param priority
     *            the priority
     * @param lifeTime
     *            the life time
     * @param at
     *            the at
     * @param standby
     *            the standby
     * @param force
     *            the force
     * @param failedOnly
     *            the failed only
     * @param deleteOriginal
     *            the delete original
     * @param transferGroup
     *            the transfer group
     * @param body
     *            the body
     *
     * @return the long
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public static long put(final String from, final String user, final Destination destination,
            final String hostForAcquisition, final String metadata, final String original, final String uniqueName,
            final String target, final long timeFile, final long fileSize, final boolean event, final int priority,
            final String lifeTime, final String at, final boolean standby, final boolean force,
            final boolean failedOnly, final boolean deleteOriginal, final String transferGroup, final byte[] body)
            throws IOException {
        Socket masterSocket = null;
        try {
            masterSocket = new Socket(HOST, PORT);
            masterSocket.setSoTimeout(SO_TIMEOUT);
            _log.debug("Connected to master {}:{}", HOST, PORT);
            final var masterInput = masterSocket.getInputStream();
            final var masterOutput = masterSocket.getOutputStream();
            handleChallenge(masterInput, masterOutput);
            final var master = new PrintStream(masterOutput);
            final var masterIn = new BufferedReader(new InputStreamReader(masterInput));
            // The order VERSION, FROM, USER, MESSAGE and REMOTEIP matters!
            write(master, "VERSION " + Version.getFullVersion() + " (acquisition)");
            write(master, "FROM " + from);
            write(master, "USER " + (isNotEmpty(user) ? user : "-"));
            read(masterIn, "MESSAGE"); // Welcome!
            write(master, "REMOTEIP -"); // Not possible to retrieve directly with source host!
            write(master, "DESTINATION " + destination.getName());
            if (isNotEmpty(at)) {
                write(master, "AT " + at);
            }
            write(master, "TIMEFILE " + timeFile / 1000L);
            if (fileSize != -1) {
                write(master, "SIZE " + fileSize);
            }
            write(master, "ORIGINAL " + original);
            if (isNotEmpty(metadata)) {
                write(master, "METADATA " + metadata);
            }
            if (isNotEmpty(hostForAcquisition)) {
                write(master, "HOSTFORACQUISITION " + hostForAcquisition);
            }
            write(master, "SOURCE " + original);
            if (isNotEmpty(uniqueName)) {
                write(master, "UNIQUENAME " + uniqueName);
            }
            write(master, "TARGET " + target);
            write(master, "STANDBY " + standby);
            write(master, "EVENT " + event);
            write(master, "PRIORITY " + priority);
            if (isNotEmpty(lifeTime)) {
                write(master, "LIFETIME " + lifeTime);
            }
            if (isNotEmpty(transferGroup)) {
                write(master, "GROUP " + transferGroup);
            }
            write(master, "FAILEDONLY " + failedOnly);
            write(master, "FORCE " + force);
            write(master, "REMOVE " + deleteOriginal);
            write(master, "PUT");
            final var targetOnProxy = read(masterIn, "TARGET");
            final var ecproxyList = read(masterIn, "ECPROXY");
            String stat = null;
            if (!"Please continue".equals(read(masterIn, ""))) {
                final var message = "Unexpected reply from master";
                write(master, "-" + message);
                throw new IOException(message);
            }
            long effectiveFileSize = -1;
            final var parts = ecproxyList.split("\\|");
            for (int i = parts.length - 1; i >= 0; i--) {
                final var currentEcproxy = parts[i];
                var ecproxyAddress = currentEcproxy;
                final var index = ecproxyAddress.indexOf(":");
                if (index != -1) {
                    Socket moverSocket = null;
                    try {
                        final var ecproxyPort = Short.parseShort(ecproxyAddress.substring(index + 1));
                        ecproxyAddress = ecproxyAddress.substring(0, index);
                        moverSocket = new Socket(ecproxyAddress, ecproxyPort);
                        moverSocket.setSoTimeout(SO_TIMEOUT);
                        _log.debug("Connected to mover {}:{}", ecproxyAddress, ecproxyPort);
                        final var moverInput = moverSocket.getInputStream();
                        final var moverOutput = moverSocket.getOutputStream();
                        handleChallenge(moverInput, moverOutput);
                        final var mover = new PrintStream(moverOutput);
                        final var moverIn = new BufferedReader(new InputStreamReader(moverInput));
                        write(mover, "ECPDS " + Version.getFullVersion());
                        final var verified = negotiateUpload(mover, moverIn, targetOnProxy);
                        _log.debug("Sending file content");
                        effectiveFileSize = upload(moverSocket, mover, new ByteArrayInputStream(body),
                                verified ? body.length : -1, verified);
                        if (_log.isDebugEnabled()) {
                            _log.debug("Sent {}", Format.formatSize(effectiveFileSize));
                        }
                        stat = read(moverIn, "STAT");
                        read(moverIn, "BYE");
                        write(mover, "BYE");
                        break;
                    } catch (final Throwable t) {
                        // The body is a byte[], so it can be safely re-sent from scratch to the next mover in the
                        // list (unlike the InputStream-based put() overloads, where a partially-streamed source
                        // can't be replayed).
                        _log.debug("Communicating with ecproxy: {}", currentEcproxy, t);
                        continue;
                    } finally {
                        StreamPlugThread.closeQuietly(moverSocket);
                    }
                }
            }
            if (stat != null && effectiveFileSize != -1) {
                write(master, "HOST " + stat);
                write(master, "SIZE " + effectiveFileSize);
                write(master, "BYE");
                return getDataFileId(read(masterIn, "MESSAGE"));
            } else {
                final var message = "Transmission failed to each Data Mover";
                write(master, "-" + message);
                throw new IOException(message);
            }
        } finally {
            StreamPlugThread.closeQuietly(masterSocket);
        }
    }

    /**
     * This method is used from the AcquisitionThread on the MasterServer and the REST API through the monitoring
     * interface.
     *
     * @param from
     *            the from
     * @param user
     *            the user
     * @param destination
     *            the destination
     * @param hostForAcquisition
     *            the host for acquisition
     * @param metadata
     *            the metadata
     * @param original
     *            the original
     * @param uniqueName
     *            the unique name
     * @param target
     *            the target
     * @param timeFile
     *            the time file
     * @param fileSize
     *            the file size
     * @param event
     *            the event
     * @param priority
     *            the priority
     * @param lifeTime
     *            the life time
     * @param at
     *            the at
     * @param standby
     *            the standby
     * @param groupby
     *            the groupby
     * @param noretrieval
     *            the noretrieval
     * @param force
     *            the force
     * @param failedOnly
     *            the failed only
     * @param deleteOriginal
     *            the delete original
     * @param transferGroup
     *            the transfer group
     *
     * @return the long
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public static long put(final String from, final String user, final Destination destination,
            final String hostForAcquisition, final String metadata, final String original, final String uniqueName,
            final String target, final long timeFile, final long fileSize, final boolean event, final int priority,
            final String lifeTime, final String at, final boolean standby, final String groupby,
            final boolean noretrieval, final boolean force, final boolean failedOnly, final boolean deleteOriginal,
            final String transferGroup) throws IOException {
        Socket masterSocket = null;
        try {
            masterSocket = new Socket(HOST, PORT);
            masterSocket.setSoTimeout(SO_TIMEOUT);
            _log.debug("Connected to master {}:{}", HOST, PORT);
            final var masterInput = masterSocket.getInputStream();
            final var masterOutput = masterSocket.getOutputStream();
            handleChallenge(masterInput, masterOutput);
            final var master = new PrintStream(masterOutput);
            final var masterIn = new BufferedReader(new InputStreamReader(masterInput));
            // The order VERSION, FROM, USER, MESSAGE and REMOTEIP matters!
            write(master, "VERSION " + Version.getFullVersion() + " (acquisition)");
            write(master, "FROM " + from);
            write(master, "USER " + (isNotEmpty(user) ? user : "-"));
            read(masterIn, "MESSAGE"); // Welcome!
            write(master, "REMOTEIP -"); // Not possible to retrieve directly with source host!
            write(master, "DESTINATION " + destination.getName());
            if (isNotEmpty(at)) {
                write(master, "AT " + at);
            }
            write(master, "TIMEFILE " + timeFile / 1000L);
            if (fileSize != -1) {
                write(master, "SIZE " + fileSize);
            }
            write(master, "ORIGINAL " + original);
            if (isNotEmpty(metadata)) {
                write(master, "METADATA " + metadata);
            }
            if (isNotEmpty(hostForAcquisition)) {
                write(master, "HOSTFORACQUISITION " + hostForAcquisition);
            }
            write(master, "SOURCE " + original);
            if (isNotEmpty(uniqueName)) {
                write(master, "UNIQUENAME " + uniqueName);
            }
            write(master, "TARGET " + target);
            write(master, "STANDBY " + standby);
            write(master, "EVENT " + event);
            write(master, "PRIORITY " + priority);
            if (isNotEmpty(lifeTime)) {
                write(master, "LIFETIME " + lifeTime);
            }
            write(master, "GROUPBY " + groupby);
            if (isNotEmpty(transferGroup)) {
                write(master, "GROUP " + transferGroup);
            }
            write(master, "NORETRIEVAL " + noretrieval);
            write(master, "FAILEDONLY " + failedOnly);
            write(master, "FORCE " + force);
            write(master, "REMOVE " + deleteOriginal);
            write(master, "PUT");
            return getDataFileId(read(masterIn, "MESSAGE"));
        } finally {
            StreamPlugThread.closeQuietly(masterSocket);
        }
    }

    /**
     * Process.
     *
     * @param req
     *            the req
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public static void process(final ECpdsExpected req) throws IOException {
        Socket masterSocket = null;
        try {
            masterSocket = new Socket(HOST, PORT);
            masterSocket.setSoTimeout(SO_TIMEOUT);
            _log.debug("Connected to master {}:{}", HOST, PORT);
            final var masterInput = masterSocket.getInputStream();
            final var masterOutput = masterSocket.getOutputStream();
            handleChallenge(masterInput, masterOutput);
            final var master = new PrintStream(masterOutput);
            final var masterIn = new BufferedReader(new InputStreamReader(masterInput));
            write(master, "VERSION", req.getVERSION());
            write(master, "USER", req.getUSER());
            write(master, "METADATA \"" + req.getMETADATA() + "\"");
            write(master, "AT", req.getAT());
            write(master, "EXPECTED");
            final var message = read(masterIn, "MESSAGE");
            _log.debug(message);
        } finally {
            StreamPlugThread.closeQuietly(masterSocket);
        }
    }

    /**
     * Process.
     *
     * @param req
     *            the req
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public static void process(final ECpdsStarted req) throws IOException {
        Socket masterSocket = null;
        try {
            masterSocket = new Socket(HOST, PORT);
            masterSocket.setSoTimeout(SO_TIMEOUT);
            _log.debug("Connected to master {}:{}", HOST, PORT);
            final var masterInput = masterSocket.getInputStream();
            final var masterOutput = masterSocket.getOutputStream();
            handleChallenge(masterInput, masterOutput);
            final var master = new PrintStream(masterOutput);
            final var masterIn = new BufferedReader(new InputStreamReader(masterInput));
            write(master, "VERSION", req.getVERSION());
            write(master, "USER", req.getUSER());
            write(master, "METADATA \"" + req.getMETADATA() + "\"");
            write(master, "STARTED");
            final var message = read(masterIn, "MESSAGE");
            _log.debug(message);
        } finally {
            StreamPlugThread.closeQuietly(masterSocket);
        }
    }

    /**
     * Process.
     *
     * @param req
     *            the req
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public static void process(final ECpdsCompleted req) throws IOException {
        Socket masterSocket = null;
        try {
            masterSocket = new Socket(HOST, PORT);
            masterSocket.setSoTimeout(SO_TIMEOUT);
            _log.debug("Connected to master {}:{}", HOST, PORT);
            final var masterInput = masterSocket.getInputStream();
            final var masterOutput = masterSocket.getOutputStream();
            handleChallenge(masterInput, masterOutput);
            final var master = new PrintStream(masterOutput);
            final var masterIn = new BufferedReader(new InputStreamReader(masterInput));
            write(master, "VERSION", req.getVERSION());
            write(master, "USER", req.getUSER());
            write(master, "METADATA \"" + req.getMETADATA() + "\"");
            write(master, "COMPLETED");
            final var message = read(masterIn, "MESSAGE");
            _log.debug(message);
        } finally {
            StreamPlugThread.closeQuietly(masterSocket);
        }
    }

    /**
     * Process.
     *
     * @param req
     *            the req
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public static void process(final ECpdsWaitForGroup req) throws IOException {
        Socket masterSocket = null;
        try {
            masterSocket = new Socket(HOST, PORT);
            masterSocket.setSoTimeout(SO_TIMEOUT);
            _log.debug("Connected to master {}:{}", HOST, PORT);
            final var masterInput = masterSocket.getInputStream();
            final var masterOutput = masterSocket.getOutputStream();
            handleChallenge(masterInput, masterOutput);
            final var master = new PrintStream(masterOutput);
            final var masterIn = new BufferedReader(new InputStreamReader(masterInput));
            write(master, "VERSION", req.getVERSION());
            write(master, "USER", req.getUSER());
            write(master, "WAITFORGROUP", req.getWAITFORGROUP());
            String message;
            while (!(message = read(masterIn)).equals("QUIT")) {
                _log.debug(message);
            }
        } finally {
            StreamPlugThread.closeQuietly(masterSocket);
        }
    }

    /**
     * Process.
     *
     * @param req
     *            the req
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public static void process(final ECpdsSelect req) throws IOException {
        Socket masterSocket = null;
        try {
            masterSocket = new Socket(HOST, PORT);
            masterSocket.setSoTimeout(SO_TIMEOUT);
            _log.debug("Connected to master {}:{}", HOST, PORT);
            final var masterInput = masterSocket.getInputStream();
            final var masterOutput = masterSocket.getOutputStream();
            handleChallenge(masterInput, masterOutput);
            final var master = new PrintStream(masterOutput);
            final var masterIn = new BufferedReader(new InputStreamReader(masterInput));
            final var select = req.getSELECT();
            write(master, "VERSION", req.getVERSION());
            write(master, "USER", req.getUSER());
            write(master, "SIZE", select.length());
            write(master, "SELECT");
            write(master, select);
            String message;
            try {
                while ((message = masterIn.readLine()) != null) {
                    _log.debug(message);
                }
            } catch (final SocketException e) {
                // End of the output (connection reset)!
            }
        } finally {
            StreamPlugThread.closeQuietly(masterSocket);
        }
    }

    /**
     * This method is called by the parser when processing the request logs. When possible the remote IP is extracted
     * from the FROM message. If the method is a PUSH and the fake write option is set to true then the target data
     * mover is instructed to simulate the writing on the disk, but no file is created. If the method is a PULL then the
     * file is retrieved as normal!
     *
     * @param req
     *            the req
     * @param in
     *            the in
     * @param fakeWrite
     *            the fake write
     *
     * @return the long
     *
     * @throws java.io.IOException
     *             Signals that an I/O exception has occurred.
     */
    public static long process(final ECpdsPut req, final InputStream in, final boolean fakeWrite) throws IOException {
        Socket masterSocket = null;
        try {
            masterSocket = new Socket(HOST, PORT);
            masterSocket.setSoTimeout(SO_TIMEOUT);
            _log.debug("Connected to master {}:{}", HOST, PORT);
            final var masterInput = masterSocket.getInputStream();
            final var masterOutput = masterSocket.getOutputStream();
            handleChallenge(masterInput, masterOutput);
            final var master = new PrintStream(masterOutput);
            final var masterIn = new BufferedReader(new InputStreamReader(masterInput));
            // The order VERSION, FROM, USER, MESSAGE and REMOTEIP matters!
            write(master, "VERSION", req.getVERSION());
            final var from = req.getFROM();
            write(master, "FROM", from);
            write(master, "USER", req.getUSER());
            read(masterIn, "MESSAGE"); // Welcome!
            final var string = "From the ecpds command at ";
            write(master, "REMOTEIP", from.startsWith(string) ? from.substring(string.length()) : "-");
            write(master, "DESTINATION", req.getDESTINATION());
            write(master, "TIMEFILE", req.getTIMEFILE());
            write(master, "SIZE", req.getSIZE());
            write(master, "AT", req.getAT());
            write(master, "ORIGINAL", req.getORIGINAL());
            write(master, "METADATA", req.getMETADATA());
            write(master, "HOSTFORACQUISITION", req.getHOSTFORACQUISITION());
            write(master, "SOURCE", req.getSOURCE());
            write(master, "UNIQUENAME", req.getUNIQUENAME());
            write(master, "TARGET", req.getTARGET());
            write(master, "STANDBY", req.isSTANDBY());
            write(master, "ASAP", req.isASAP());
            write(master, "EVENT", req.isEVENT());
            write(master, "PRIORITY", req.getPRIORITY());
            write(master, "IDENTITY", req.getIDENTITY());
            write(master, "LIFETIME", req.getLIFETIME());
            write(master, "GROUPBY", req.getGROUPBY());
            write(master, "GROUP", req.getGROUP());
            write(master, "CALLER", req.getCALLER());
            final var index = req.getINDEX();
            if (index != null && index > 0) {
                write(master, "INDEX", index);
            }
            write(master, "NORETRIEVAL", req.isNORETRIEVAL());
            write(master, "FORCE", req.isFORCE());
            write(master, "PUT");
            if (req.getGROUPBY() == null || req.getGROUPBY().isEmpty()) {
                // The file must be directly transmitted to the data mover!
                long fileSize = -1;
                final var target = read(masterIn, "TARGET");
                final var ecproxyList = read(masterIn, "ECPROXY");
                String stat = null;
                if (!"Please continue".equals(read(masterIn, ""))) {
                    final var message = "Unexpected reply from master";
                    write(master, "-" + message);
                    throw new IOException(message);
                }
                final var parts = ecproxyList.split("\\|");
                for (int i = parts.length - 1; i >= 0; i--) {
                    final var currentEcproxy = parts[i];
                    var ecproxyAddress = currentEcproxy;
                    final var pos = ecproxyAddress.indexOf(":");
                    if (pos != -1) {
                        Socket moverSocket = null;
                        try {
                            final var ecproxyPort = Short.parseShort(ecproxyAddress.substring(pos + 1));
                            ecproxyAddress = ecproxyAddress.substring(0, pos);
                            moverSocket = new Socket(ecproxyAddress, ecproxyPort);
                            moverSocket.setSoTimeout(SO_TIMEOUT);
                            _log.debug("Connected to mover {}:{}", ecproxyAddress, ecproxyPort);
                            final var moverInput = moverSocket.getInputStream();
                            final var moverOutput = moverSocket.getOutputStream();
                            handleChallenge(moverInput, moverOutput);
                            final var mover = new PrintStream(moverOutput);
                            final var moverIn = new BufferedReader(new InputStreamReader(moverInput));
                            write(mover, "ECPDS " + Version.getFullVersion());
                            if (fakeWrite) {
                                write(mover, "OPTS", "ecproxy.fakeWrite=yes");
                            }
                            final var verified = negotiateUpload(mover, moverIn, target);
                            _log.debug("Sending file content");
                            final var expected = req.getSIZE() == null ? -1 : req.getSIZE().longValue();
                            fileSize = upload(moverSocket, mover, in, expected, verified);
                            if (_log.isDebugEnabled()) {
                                _log.debug("Sent {}", Format.formatSize(fileSize));
                            }
                            stat = read(moverIn, "STAT");
                            read(moverIn, "BYE");
                            write(mover, "BYE");
                            break;
                        } catch (final Throwable t) {
                            // Abort rather than trying the next mover: "in" is a general InputStream that has
                            // already been partially consumed by the failed copy above, so it can't be safely
                            // replayed to another mover without risking a truncated/corrupt upload.
                            _log.debug("Communicating with ecproxy: {}", currentEcproxy, t);
                            throw new IOException(
                                    "Communicating with ecproxy: " + currentEcproxy + ": " + t.getMessage());
                        } finally {
                            StreamPlugThread.closeQuietly(moverSocket);
                        }
                    }
                }
                if (stat != null && fileSize != -1) {
                    write(master, "HOST " + stat);
                    write(master, "SIZE " + fileSize);
                    write(master, "BYE");
                } else {
                    final var message = "Transmission failed to each Data Mover";
                    write(master, "-" + message);
                    throw new IOException(message);
                }
            }
            // Let's get the DataFileId!
            return getDataFileId(read(masterIn, "MESSAGE"));
        } finally {
            StreamPlugThread.closeQuietly(masterSocket);
        }
    }
}
