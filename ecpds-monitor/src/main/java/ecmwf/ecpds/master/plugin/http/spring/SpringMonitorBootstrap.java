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

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.stream.Stream;

import org.eclipse.jetty.server.Handler;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;

import ecmwf.ecpds.master.plugin.http.HttpPlugin;

/** Reflective entry point used by the core Monitor launcher for an explicit Spring cutover. */
public final class SpringMonitorBootstrap {
    static final String WEB_RESOURCES_PROPERTY = "ecpds.monitor.webResources";

    private SpringMonitorBootstrap() {
    }

    public static Handler createStandalone(final String home, final String cookieName, final int maxFormContentSize,
            final HttpPlugin plugin) throws Exception {
        final var application = new AnnotationConfigWebApplicationContext();
        application.register(MonitorWebConfiguration.class);
        final var web = MonitorWebAppConfiguration.createStandalone(webResources(), Path.of(home), "/", cookieName,
                maxFormContentSize, application, plugin);
        MonitorMcpConfiguration.configure(web);
        return web;
    }

    static URI webResources() throws URISyntaxException, IOException {
        final var configured = System.getProperty(WEB_RESOURCES_PROPERTY);
        if (configured != null && !configured.isBlank()) {
            final var directory = Path.of(configured).toAbsolutePath().normalize();
            // A missing or empty directory is filled with the pages packaged in the jar (and nothing else is ever
            // written, so a wrong directory is still refused below).
            if (isEmpty(directory))
                populate(packagedResources(), directory);
            if (!Files.isRegularFile(directory.resolve("WEB-INF/jsp/spring/layout.jsp")))
                throw new IllegalStateException("Monitor web resources directory is invalid: " + directory);
            return directory.toUri();
        }
        return packagedResources();
    }

    private static URI packagedResources() throws URISyntaxException {
        final var resources = SpringMonitorBootstrap.class.getResource("/META-INF/resources/");
        if (resources == null)
            throw new IllegalStateException("Spring Monitor web resources are missing from the runtime package");
        return resources.toURI();
    }

    private static boolean isEmpty(final Path directory) throws IOException {
        if (!Files.exists(directory))
            return true;
        if (!Files.isDirectory(directory))
            return false;
        try (var content = Files.list(directory)) {
            return content.findAny().isEmpty();
        }
    }

    /**
     * Copies the packaged web resources (from the Monitor jar, or from a directory when run from the classes) into the
     * directory.
     *
     * @param source
     *            the URI of the packaged META-INF/resources
     * @param directory
     *            the directory to fill
     *
     * @throws IOException
     *             if the resources cannot be copied
     */
    static void populate(final URI source, final Path directory) throws IOException {
        Files.createDirectories(directory);
        if ("jar".equals(source.getScheme())) {
            final var spec = source.getRawSchemeSpecificPart();
            final var separator = spec.indexOf("!/");
            final var jar = Path.of(URI.create(spec.substring(0, separator)));
            try (var fileSystem = FileSystems.newFileSystem(jar, Map.<String, Object> of())) {
                copy(fileSystem.getPath(spec.substring(separator + 1)), directory);
            }
        } else {
            copy(Path.of(source), directory);
        }
    }

    private static void copy(final Path from, final Path to) throws IOException {
        try (Stream<Path> walk = Files.walk(from)) {
            for (final var path : (Iterable<Path>) walk::iterator) {
                final var target = to.resolve(from.relativize(path).toString());
                if (Files.isDirectory(path))
                    Files.createDirectories(target);
                else
                    Files.copy(path, target);
            }
        }
    }
}
