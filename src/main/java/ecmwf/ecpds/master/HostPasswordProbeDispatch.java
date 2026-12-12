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

package ecmwf.ecpds.master;

import java.io.IOException;

import ecmwf.common.database.DataBaseException;
import ecmwf.common.database.ECpdsBase;
import ecmwf.common.ectrans.CredentialProbe.Endpoint;
import ecmwf.common.ectrans.CredentialProbe.Result;
import ecmwf.common.rmi.RmiStubTransport;
import ecmwf.common.technical.Cnf;
import ecmwf.ecpds.master.transfer.TransferScheduler;
import ecmwf.ecpds.master.transfer.TransferServerProvider.TransferServerException;
import ecmwf.ecpds.mover.MoverInterface;
import ecmwf.ecpds.mover.MoverPasswordEnvelope;
import ecmwf.ecpds.mover.MoverPasswordEnvelope.Assignment;
import ecmwf.ecpds.mover.MoverPasswordEnvelope.Purpose;
import ecmwf.ecpds.mover.MoverPasswordEnvelope.Route;

final class HostPasswordProbeDispatch {
    record ProbeRoute(String mover, long proxy, String recipient) {
    }

    private HostPasswordProbeDispatch() {
    }

    static ProbeRoute route(final long host, final String destination, final ECpdsBase database) throws IOException {
        final var key = Long.toString(host);
        try {
            final var target = database.getHost(key);
            final var server = TransferScheduler.getTransferServerForProbe(target, destination);
            final var mover = server.getName();
            if (mover == null || mover.isBlank() || mover.length() > 255) {
                throw new IOException("Password probe route is unavailable");
            }
            return new ProbeRoute(mover, 0, mover);
        } catch (final DataBaseException | TransferServerException e) {
            throw new IOException("Password probe Mover is unavailable", e);
        }
    }

    static Result probe(final MoverInterface relay, final String recipient, final long proxyHost, final long host,
            final Endpoint endpoint, final String password) throws IOException {
        return probe(relay, recipient, proxyHost, host, endpoint, null, password);
    }

    static Result probe(final MoverInterface relay, final String recipient, final long proxyHost, final long host,
            final Endpoint endpoint, final ecmwf.common.database.HostPasswordApprovalStore.Pinned approval,
            final String password) throws IOException {
        if (!Cnf.at("PasswordProbe", "dispatchEnabled", true) || !RmiStubTransport.allowsPasswordRotation(relay)
                || host <= 0 || proxyHost != 0 || recipient == null || recipient.isBlank()) {
            throw new IOException("Password probe dispatch unavailable");
        }
        try {
            final var nonce = relay.beginPasswordProbe(host);
            final var assignment = new Assignment(Purpose.PASSWORD_PROBE, Route.DIRECT_RMI, recipient, host, nonce);
            try (final var sealed = approval == null ? MoverPasswordEnvelope.sealProbe(assignment, endpoint, password)
                    : MoverPasswordEnvelope.sealProbe(assignment, approval.endpoint(), approval.revision(), password)) {
                final var receipt = relay.runPasswordProbe(host, nonce, sealed.ciphertext());
                return sealed.verify(receipt);
            }
        } catch (final IOException | RuntimeException _) {
            throw new IOException("Password probe dispatch or result verification failed");
        }
    }
}
