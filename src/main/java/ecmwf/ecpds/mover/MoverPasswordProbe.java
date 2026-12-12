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
 */

package ecmwf.ecpds.mover;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import ecmwf.common.ectrans.PasswordRotation;
import ecmwf.common.ectrans.PasswordRotation.Approved;
import ecmwf.common.technical.Cnf;
import ecmwf.ecpds.mover.MoverPasswordEnvelope.Assignment;
import ecmwf.ecpds.mover.MoverPasswordEnvelope.Purpose;
import ecmwf.ecpds.mover.MoverPasswordEnvelope.Route;

/** Receiver-side probe authorization. Network destinations require local or Master approval. */
final class MoverPasswordProbe {
    private static final Duration LIFETIME = Duration.ofSeconds(60);
    private static final int MAX_PENDING = 1024;
    private final Map<Long, Approved> endpoints;
    private final Map<Long, Challenge> pending = new HashMap<>();
    private final String mover;
    private final Route route;
    private final Clock clock;
    private final MoverPasswordEnvelope.ApprovedProbeAction action;
    private final boolean dynamicAllowed;

    private record Challenge(UUID nonce, Instant expires) {
    }

    MoverPasswordProbe(final String mover, final Route route, final Map<Long, Approved> endpoints, final Clock clock) {
        this(mover, route, endpoints, clock, false);
    }

    MoverPasswordProbe(final String mover, final Route route, final Map<Long, Approved> endpoints, final Clock clock,
            final boolean dynamicAllowed) {
        this(mover, route, endpoints, clock, dynamicAllowed, Approved::probe);
    }

    MoverPasswordProbe(final String mover, final Route route, final Map<Long, Approved> endpoints, final Clock clock,
            final boolean dynamicAllowed, final MoverPasswordEnvelope.ApprovedProbeAction action) {
        this.mover = mover;
        this.route = route;
        this.endpoints = Map.copyOf(endpoints);
        this.clock = clock;
        this.dynamicAllowed = dynamicAllowed;
        this.action = java.util.Objects.requireNonNull(action);
    }

    static MoverPasswordProbe configured(final String mover, final Route route) throws IOException {
        if (!Cnf.at("PasswordProbe", "enabled", true)) {
            return null;
        }
        try {
            final var endpoints = new HashMap<Long, Approved>();
            for (final var entry : Cnf.at("PasswordProbeHosts", Map.<String, String> of()).entrySet()) {
                final long host = Long.parseLong(entry.getKey());
                if (host <= 0 || endpoints.putIfAbsent(host, PasswordRotation.approved(host)) != null) {
                    throw new IllegalArgumentException();
                }
            }
            final var dynamicAllowed = Cnf.at("PasswordProbe", "dynamicApprovals", true);
            if (endpoints.isEmpty() && !dynamicAllowed || mover == null || mover.isBlank() || mover.length() > 255) {
                throw new IllegalArgumentException();
            }
            return new MoverPasswordProbe(mover, route, endpoints, Clock.systemUTC(), dynamicAllowed);
        } catch (final RuntimeException _) {
            throw new IOException("Invalid Mover password probe configuration");
        }
    }

    MoverPasswordDelivery delivery() {
        return new MoverPasswordDelivery(mover, route, endpoints, clock, dynamicAllowed);
    }

    synchronized UUID challenge(final Route transport, final long host) throws IOException {
        if (transport != route || host <= 0 || !dynamicAllowed && !endpoints.containsKey(host)) {
            throw new IOException("Password probe not permitted");
        }
        final var now = clock.instant();
        pending.values().removeIf(challenge -> !challenge.expires().isAfter(now));
        final var previous = pending.get(host);
        if (previous != null && previous.expires().isAfter(now)) {
            return previous.nonce();
        }
        if (pending.size() >= MAX_PENDING) {
            throw new IOException("Password probe not permitted");
        }
        final var issued = new Challenge(UUID.randomUUID(), now.plus(LIFETIME));
        pending.put(host, issued);
        return issued.nonce();
    }

    MoverPasswordEnvelope.ProbeReceipt probe(final Route transport, final long host, final UUID nonce,
            final String envelope) throws IOException {
        final var endpoint = endpoints.get(host);
        if (transport != route || host <= 0 || endpoint == null && !dynamicAllowed || !consume(host, nonce, false)) {
            throw new IOException("Password probe not permitted");
        }
        final var assignment = new Assignment(Purpose.PASSWORD_PROBE, route, mover, host, nonce);
        try {
            return MoverPasswordEnvelope.runProbe(envelope, assignment, endpoint, dynamicAllowed,
                    () -> consume(host, nonce, true), action);
        } catch (final RuntimeException _) {
            throw new IOException("Password probe failed");
        }
    }

    private synchronized boolean consume(final long host, final UUID nonce, final boolean remove) {
        final var challenge = pending.get(host);
        if (challenge == null || !challenge.nonce().equals(nonce) || !challenge.expires().isAfter(clock.instant())) {
            return false;
        }
        if (remove) {
            pending.remove(host);
        }
        return true;
    }
}
