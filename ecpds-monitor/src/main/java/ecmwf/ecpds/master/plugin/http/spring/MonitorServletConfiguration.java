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

import java.util.Objects;

import jakarta.servlet.MultipartConfigElement;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletRegistration;

import org.eclipse.jetty.ee11.servlet.ServletContextHandler;
import org.eclipse.jetty.ee11.servlet.ServletHolder;
import org.eclipse.jetty.ee11.servlet.ErrorPageErrorHandler;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.DispatcherServlet;

import ecmwf.ecpds.master.plugin.http.HttpPlugin;

/** Configuration required by the Jakarta Monitor dispatcher. */
public final class MonitorServletConfiguration {
    public static final int MAX_CERTIFICATE_UPLOAD = 4 * 1024 * 1024;
    private static final int MAX_MULTIPART_REQUEST = 5 * 1024 * 1024;
    public static final String HTTP_PLUGIN_ATTRIBUTE = "ecpds.HttpPlugin";

    private MonitorServletConfiguration() {
    }

    public static void register(final ServletContextHandler context, final WebApplicationContext application,
            final HttpPlugin plugin) {
        Objects.requireNonNull(context);
        Objects.requireNonNull(application);
        Objects.requireNonNull(plugin);
        final var current = context.getErrorHandler();
        if (current != null && !(current instanceof ErrorPageErrorHandler))
            throw new IllegalStateException("Unsupported existing error handler");
        final var errors = current instanceof ErrorPageErrorHandler handler ? handler : new ErrorPageErrorHandler();
        final var dispatcher = new ServletHolder(new DispatcherServlet(application));
        context.addServlet(dispatcher, "/do/*");
        configure(context.getServletContext(), dispatcher.getRegistration(), plugin);
        errors.addErrorPage(401, "/do/handleError");
        errors.addErrorPage(404, "/do/handleError");
        errors.addErrorPage(500, "/do/handleError");
        errors.addErrorPage(400, 599, "/do/handleError");
        context.setErrorHandler(errors);
    }

    public static void configure(final ServletContext context, final ServletRegistration.Dynamic dispatcher,
            final HttpPlugin plugin) {
        Objects.requireNonNull(context).setAttribute(HTTP_PLUGIN_ATTRIBUTE, Objects.requireNonNull(plugin));
        Objects.requireNonNull(dispatcher).setMultipartConfig(
                new MultipartConfigElement("", MAX_CERTIFICATE_UPLOAD, MAX_MULTIPART_REQUEST, MAX_MULTIPART_REQUEST));
    }
}
