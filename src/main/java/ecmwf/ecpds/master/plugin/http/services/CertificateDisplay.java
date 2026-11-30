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
package ecmwf.ecpds.master.plugin.http.services;

import java.text.SimpleDateFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TimeZone;
import ecmwf.common.security.CertificateManager.CertificateInfo;

public final class CertificateDisplay {
    private CertificateDisplay() {
    }

    public static Map<String, String> format(final CertificateInfo info) {
        final var fmtDate = new SimpleDateFormat("yyyy-MM-dd");
        fmtDate.setTimeZone(TimeZone.getTimeZone("UTC"));
        final var fmtTime = new SimpleDateFormat("HH:mm:ss");
        fmtTime.setTimeZone(TimeZone.getTimeZone("UTC"));
        final var result = new LinkedHashMap<String, String>();
        result.put("subject", info.subject());
        result.put("issuer", info.issuer());
        result.put("serialNumber", info.serialNumber());
        result.put("notBefore", fmtDate.format(info.notBefore()));
        result.put("notBeforeTime", fmtTime.format(info.notBefore()));
        result.put("notAfter", fmtDate.format(info.notAfter()));
        result.put("notAfterTime", fmtTime.format(info.notAfter()));
        result.put("fingerprintSha256", info.fingerprintSha256());
        result.put("keyAlgorithm", info.keyAlgorithm() + " " + info.keySize() + " bit");
        result.put("selfSigned", String.valueOf(info.selfSigned()));
        result.put("expired", String.valueOf(info.expired()));
        result.put("expiringSoon", String.valueOf(info.expiringSoon()));
        return result;
    }
}
