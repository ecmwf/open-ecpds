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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.eclipse.jetty.ee11.apache.jsp.JettyJasperInitializer;
import org.eclipse.jetty.ee11.jsp.JettyJspServlet;
import org.eclipse.jetty.ee11.servlet.ResourceServlet;
import org.eclipse.jetty.ee11.servlet.ServletHolder;
import org.eclipse.jetty.ee11.webapp.WebAppContext;
import org.eclipse.jetty.util.component.LifeCycle;
import org.eclipse.jetty.util.resource.ResourceFactory;
import org.springframework.web.context.WebApplicationContext;

import ecmwf.ecpds.master.plugin.http.HttpPlugin;
import ecmwf.ecpds.master.plugin.http.spring.monitoring.MonitorWebSocketConfiguration;

/** Builds an opt-in Jakarta Monitor web application without altering the legacy deployment. */
public final class MonitorWebAppConfiguration {
    public static final String INSTALLED_DOCS_ATTRIBUTE = "ecpds.installedDocumentation";

    private static final class InspectorAssets extends HttpServlet {
        private static final long serialVersionUID = 1L;
        /** The assets served, with the location of each below resources/ and its content type. */
        private static final java.util.Map<String, String[]> ASSETS = java.util.Map.of("/file-inspection-formats.js",
                new String[] { "js", "application/javascript" }, "/grib-inspector.js",
                new String[] { "js", "application/javascript" }, "/inspector-guide.js",
                new String[] { "js", "application/javascript" }, "/map-viewer.js",
                new String[] { "js", "application/javascript" }, "/inspector-guide.html",
                new String[] { "js", "text/html" }, "/world-110m.json",
                new String[] { "geo", "application/json" });

        @Override
        protected void doGet(final HttpServletRequest request, final HttpServletResponse response) throws IOException {
            final var path = request.getPathInfo();
            final var asset = path == null ? null : ASSETS.get(path);
            if (asset == null) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND);
                return;
            }
            // The directory of a development checkout is resources/js, the others are its siblings.
            final var directory = System.getProperty("ecpds.monitor.inspectorAssets");
            final var local = directory == null || directory.isBlank() ? null
                    : "js".equals(asset[0]) ? Path.of(directory).resolve(path.substring(1))
                            : Path.of(directory).resolveSibling(asset[0]).resolve(path.substring(1));
            if (local != null && !Files.isRegularFile(local)) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND);
                return;
            }
            try (var stream = local != null ? Files.newInputStream(local)
                    : MonitorWebAppConfiguration.class
                            .getResourceAsStream("/META-INF/resources/resources/" + asset[0] + path)) {
                if (stream == null) {
                    response.sendError(HttpServletResponse.SC_NOT_FOUND);
                    return;
                }
                response.setContentType(asset[1]);
                response.setCharacterEncoding("UTF-8");
                stream.transferTo(response.getOutputStream());
            }
        }
    }

    private MonitorWebAppConfiguration() {
    }

    /** Creates a standalone replacement; the legacy Monitor must be stopped before it is started. */
    public static WebAppContext createStandalone(final URI resources, final Path home, final String contextPath,
            final String cookieName, final int maxFormContentSize, final WebApplicationContext application,
            final HttpPlugin plugin) {
        final var web = create(resources, contextPath, cookieName, maxFormContentSize, application, plugin);
        final var scripts = home.resolve("js");
        if (Files.isDirectory(scripts)) {
            final var javascript = new ServletHolder("installed-javascript", ResourceServlet.class);
            javascript.setInitParameter("baseResource", scripts.toAbsolutePath().toUri().toString());
            javascript.setInitParameter("dirAllowed", "false");
            web.addServlet(javascript, "/js/*");
        }
        final var docs = home.resolve("docs");
        if (Files.isRegularFile(docs.resolve("index.html"))) {
            final var documentation = new ServletHolder("installed-documentation", ResourceServlet.class);
            documentation.setInitParameter("baseResource", docs.toAbsolutePath().toUri().toString());
            documentation.setInitParameter("dirAllowed", "false");
            web.addServlet(documentation, "/docs/*");
            web.setAttribute(INSTALLED_DOCS_ATTRIBUTE, true);
        }
        web.setThrowUnavailableOnStartupException(true);
        web.addEventListener(new MonitorContextLifecycle(home, plugin));
        return web;
    }

    public static WebAppContext create(final URI resources, final String contextPath, final String cookieName,
            final int maxFormContentSize, final WebApplicationContext application, final HttpPlugin plugin) {
        Objects.requireNonNull(resources);
        Objects.requireNonNull(contextPath);
        Objects.requireNonNull(cookieName);
        final var web = new WebAppContext();
        web.setContextPath(contextPath);
        web.addServlet(new ServletHolder(new InspectorAssets()), "/inspector-assets/*");
        web.addEventListener(new LifeCycle.Listener() {
            private ResourceFactory.Closeable factory;

            @Override
            public void lifeCycleStarting(final LifeCycle lifecycle) {
                factory = ResourceFactory.closeable();
                try {
                    web.setBaseResource(factory.newResource(resources));
                } catch (final RuntimeException e) {
                    factory.close();
                    factory = null;
                    throw e;
                }
            }

            @Override
            public void lifeCycleStopped(final LifeCycle lifecycle) {
                if (factory != null) {
                    factory.close();
                    factory = null;
                }
            }
        });
        web.setParentLoaderPriority(true);
        web.setMaxFormContentSize(maxFormContentSize);
        web.setAttribute("org.eclipse.jetty.server.webapp.ContainerIncludeJarPattern",
                ".*jakarta.servlet.jsp.jstl.*\\.jar$|.*spring-webmvc.*\\.jar$");
        web.addServletContainerInitializer(new JettyJasperInitializer());
        final var jsp = new ServletHolder("jsp", JettyJspServlet.class);
        jsp.setInitParameter("fork", "false");
        jsp.setInitParameter("classpath",
                System.getProperty("surefire.test.class.path", System.getProperty("java.class.path")));
        web.addServlet(jsp, "*.jsp");
        final var sessions = web.getSessionHandler();
        sessions.setMaxInactiveInterval(-1);
        final var cookie = sessions.getSessionCookieConfig();
        cookie.setName(cookieName);
        cookie.setHttpOnly(true);
        cookie.setSecure(true);
        cookie.setMaxAge(-1);
        MonitorServletConfiguration.register(web, application, plugin);
        MonitorWebSocketConfiguration.configure(web);
        return web;
    }
}
