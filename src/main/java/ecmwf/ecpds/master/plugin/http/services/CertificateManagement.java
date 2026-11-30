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

import java.net.InetAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import ecmwf.common.security.CertificateManager;

/** Local certificate operations shared by Monitor web frontends. */
public final class CertificateManagement {
    public interface Local {
        String path();

        String password();

        void reload() throws Exception;
    }

    private final Local local;

    public CertificateManagement(final Local local) {
        this.local = java.util.Objects.requireNonNull(local);
    }

    public void reload() throws Exception {
        path();
        local.reload();
    }

    public void generate(final String requestedHostname) throws Exception {
        final var hostname = requestedHostname == null || requestedHostname.isBlank()
                ? InetAddress.getLocalHost().getHostName() : requestedHostname.trim();
        CertificateManager.generateSelfSigned(path(), password(), hostname);
        local.reload();
    }

    public String csr(final String hostname) throws Exception {
        return CertificateManager.generateCsr(path(), password(),
                hostname == null || hostname.isBlank() ? null : hostname.trim());
    }

    public String newKeyCsr(final String hostname, final String dnsSans, final String ipSans) throws Exception {
        if (hostname == null || hostname.isBlank())
            throw new IllegalArgumentException("A Common Name is required");
        return CertificateManager.generateNewKeyCsr(path(), password(), hostname.trim(), sans(dnsSans), sans(ipSans));
    }

    public void importCertificate(final byte[] content, final String importPassword) throws Exception {
        requireContent(content);
        final var password = password();
        CertificateManager.importCertificate(path(), password, content,
                importPassword == null || importPassword.isBlank() ? password : importPassword);
        local.reload();
    }

    public void activatePending(final byte[] content) throws Exception {
        requireContent(content);
        final var path = path();
        CertificateManager.activatePendingKey(path, password(), content);
        local.reload();
        CertificateManager.discardPendingKey(path);
    }

    public void discardPending() throws Exception {
        CertificateManager.discardPendingKey(path());
    }

    public String download() throws Exception {
        return CertificateManager.exportPublicCertPem(path(), password(), "PKCS12");
    }

    public byte[] keystore() throws Exception {
        return Files.readAllBytes(Path.of(path()));
    }

    public String password() {
        final var password = local.password();
        if (password == null)
            throw new IllegalStateException("Monitor has no keystore password configured");
        return password;
    }

    private String path() {
        final var path = local.path();
        if (path == null || path.isBlank())
            throw new IllegalStateException("Monitor has no keystore configured");
        return path;
    }

    private static void requireContent(final byte[] content) {
        if (content == null || content.length == 0)
            throw new IllegalArgumentException("No certificate file was uploaded");
    }

    private static List<String> sans(final String value) {
        final var result = new ArrayList<String>();
        if (value != null)
            for (final var entry : value.split("[,\\r\\n]+"))
                if (!entry.isBlank())
                    result.add(entry.trim());
        return result;
    }
}
