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

import java.io.Closeable;
import java.io.IOException;

import ecmwf.common.ecaccess.EccmdException;
import ecmwf.common.technical.ProxySocket.DirectUploadTransport;

/**
 * Optional capability on an authenticated HTTP user session. Implementations must authorize the exact logical target,
 * offset and protocol using current policy, bind the prepared transport to that authorization, and supply accounting,
 * deadlines and cancellation. The remote address is supplied for request-specific history; it is not itself an
 * authorization credential.
 */
public interface DirectHttpUploadSession {
    /**
     * Prepares one upload. Returning null declines without allocating a remote operation; only then may the caller use
     * the legacy relay. After any potentially sent preparation, failures must be thrown and must not trigger fallback.
     * The declared length is client input and is -1 when unknown.
     */
    Handle prepareHttpUpload(String target, String protocol, String remoteAddress, long offset, int umask,
            long declaredLength) throws IOException, EccmdException;

    /**
     * Owns the prepared operation. Closing an unfinished transport closes its connections but does not guarantee
     * rollback. Finish waits for the receiver and Master; failures may leave an uncertain outcome and must not replay.
     */
    interface Handle extends Closeable {
        DirectUploadTransport transport() throws IOException;

        void completed(long bytes, long startTime, long duration) throws IOException, EccmdException;
    }
}
