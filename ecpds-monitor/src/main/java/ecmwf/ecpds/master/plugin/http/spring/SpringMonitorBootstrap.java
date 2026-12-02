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

import java.net.URI;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;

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

    static URI webResources() throws URISyntaxException {
        final var configured = System.getProperty(WEB_RESOURCES_PROPERTY);
        if (configured != null && !configured.isBlank()) {
            final var directory = Path.of(configured).toAbsolutePath().normalize();
            if (!Files.isRegularFile(directory.resolve("WEB-INF/jsp/spring/layout.jsp")))
                throw new IllegalStateException("Monitor web resources directory is invalid: " + directory);
            return directory.toUri();
        }
        final var resources = SpringMonitorBootstrap.class.getResource("/META-INF/resources/");
        if (resources == null)
            throw new IllegalStateException("Spring Monitor web resources are missing from the runtime package");
        return resources.toURI();
    }
}
