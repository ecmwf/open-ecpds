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
package ecmwf.ecpds.api;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Set;
import java.util.UUID;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;

/** Explicit offline provisioning; never run by service startup. */
public final class OperationalKeys {
    private OperationalKeys() {
    }

    public static void main(final String[] args) throws Exception {
        if (args.length != 2)
            throw new IllegalArgumentException("Usage: OperationalKeys PRIVATE_JWKS PUBLIC_JWKS (new files only)");
        final var privateFile = Path.of(args[0]);
        final var publicFile = Path.of(args[1]);
        if (Files.exists(privateFile) || Files.exists(publicFile) || privateFile.equals(publicFile))
            throw new IllegalArgumentException("Signing key output files must not already exist");
        final var key = new RSAKeyGenerator(3072).keyID(UUID.randomUUID().toString()).generate();
        writeNew(privateFile, new JWKSet(key).toString(false), "rw-------");
        try {
            writeNew(publicFile, new JWKSet(key.toPublicJWK()).toString(), "rw-r--r--");
        } catch (final Exception e) {
            Files.delete(privateFile);
            throw e;
        }
        System.out.println("Created dedicated signing key; kid=" + key.getKeyID());
    }

    private static void writeNew(final Path file, final String json, final String permissions) throws Exception {
        try (var output = Files.newByteChannel(file, Set.of(StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE),
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString(permissions)))) {
            final var bytes = ByteBuffer.wrap(json.getBytes(StandardCharsets.UTF_8));
            while (bytes.hasRemaining())
                output.write(bytes);
        }
    }
}
