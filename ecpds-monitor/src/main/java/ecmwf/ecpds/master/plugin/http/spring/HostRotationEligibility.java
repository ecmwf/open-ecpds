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
package ecmwf.ecpds.master.plugin.http.spring;

import ecmwf.ecpds.master.plugin.http.model.transfer.Host;
import ecmwf.common.ectrans.ECtransOptions;
import ecmwf.common.ectrans.ECtransSetup;
import ecmwf.common.ectrans.module.JSftpModule;

/**
 * Presentation-only eligibility; the Master still authorizes and validates every operation.
 */
public final class HostRotationEligibility {
    public static final String UNKNOWN = "Credential rotation is unavailable because Host eligibility could not be determined.";
    private static final String SFTP = "ecmwf.common.ectrans.module.JSftpModule";
    private static final String METHOD = "$msuser[login]:$msuser[passwd]@$msuser[host]/$msuser[dir]$target";

    private HostRotationEligibility() {
    }

    public static String reason(final Host host, final String destinationName) {
        try {
            if (host == null)
                return UNKNOWN;
            // This model lookup includes all associations, not just destinations visible to the user.
            final var destinations = host.getDestinations();
            if (destinations == null)
                return UNKNOWN;
            if (destinations.size() > 1)
                return "Credential rotation is unavailable because this Host is shared by multiple destinations.";
            if (destinations.isEmpty())
                return "Credential rotation requires a Host assigned to one active destination.";
            final var destination = destinations.iterator().next();
            if (destination == null || destination.getName() == null)
                return UNKNOWN;
            if (destinationName != null && !destinationName.equals(destination.getName()))
                return UNKNOWN;
            if (!host.getActive() || !destination.getActive())
                return "Credential rotation requires an active Host and an active destination.";
            if (!"Dissemination".equals(host.getType()))
                return "Self-service credential rotation supports dissemination SFTP Hosts only.";
            final var method = host.getTransferMethod();
            if (method == null)
                return UNKNOWN;
            if (!method.getActive() || method.getRestrict() || !method.getResolve()
                    || !METHOD.equals(method.getValue()))
                return "The transfer method is not supported for self-service SFTP credential rotation.";
            final var module = method.getEcTransModule();
            if (module == null)
                return UNKNOWN;
            if (!module.getActive() || !SFTP.equals(module.getClasse()))
                return "The transfer module is not supported for self-service SFTP credential rotation.";
            // HostBean's display data omits hidden options; approval checks the unfiltered stored data.
            final var stored = host.getOjbImplementation();
            final var data = stored instanceof ecmwf.common.database.Host raw ? raw.getData() : host.getData();
            final var port = new ECtransSetup("sftp", data).getInteger(ECtransOptions.HOST_SFTP_PORT);
            if (!new JSftpModule().passwordRotation().orElseThrow().supports(method.getValue(), data, port))
                return "The SFTP settings are incompatible with password rotation, such as an overridden login or password, private-key authentication, or dynamic allocation.";
            if (host.getDir() == null || host.getHost() == null || !host.getHost().matches("[A-Za-z0-9.:-]{1,253}")
                    || host.getLogin() == null || !host.getLogin().matches("[!-~]{1,255}"))
                return "The Host settings are not supported for self-service SFTP credential rotation.";
            return "";
        } catch (final Exception failure) {
            return UNKNOWN;
        }
    }
}
