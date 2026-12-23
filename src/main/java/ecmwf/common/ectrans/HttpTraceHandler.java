/**
 * ECMWF Product Data Store (OpenECPDS) Project
 *
 * (C) Copyright 2025- ECMWF.
 *
 * This software is licensed under the terms of the Apache Licence Version 2.0 which can be obtained at
 * http://www.apache.org/licenses/LICENSE-2.0.
 *
 * In applying this licence, ECMWF does not waive the privileges and immunities granted to it by virtue of its status
 * as an intergovernmental organisation nor does it submit to any jurisdiction.
 */

package ecmwf.common.ectrans;

import java.io.IOException;
import java.util.Locale;
import java.util.Set;

import org.apache.hc.client5.http.classic.ExecChain;
import org.apache.hc.client5.http.classic.ExecChainHandler;
import org.apache.hc.client5.http.impl.ChainElement;
import org.apache.hc.client5.http.impl.classic.HttpClientBuilder;
import org.apache.hc.client5.http.protocol.HttpClientContext;
import org.apache.hc.core5.http.ClassicHttpRequest;
import org.apache.hc.core5.http.ClassicHttpResponse;
import org.apache.hc.core5.http.HttpException;

/**
 * Records in a {@link DeliveryTrace} each request an Apache HttpClient sends: the method and the target (without the
 * query, which can carry a token), the status, a few response headers that help to diagnose (server, redirect target
 * without its query, retry delay, request identifiers, the scheme of an authentication challenge), the time taken, the
 * connection endpoints and the TLS session. It sits right before the connection step, so every hop (redirect, retry,
 * authentication round) is recorded. No request header and no cookie is recorded.
 */
public final class HttpTraceHandler implements ExecChainHandler {
    private static final Set<String> HEADERS = Set.of("server", "location", "retry-after", "content-length", "via",
            "x-request-id", "request-id", "x-correlation-id", "x-amz-request-id", "cf-ray");

    private final DeliveryTrace trace;

    private volatile String lastConnection = "";

    private HttpTraceHandler(final DeliveryTrace trace) {
        this.trace = trace;
    }

    /**
     * Installs the handler on a client builder when the trace is active.
     *
     * @param builder
     *            the client builder
     * @param trace
     *            the trace, or null
     */
    public static void install(final HttpClientBuilder builder, final DeliveryTrace trace) {
        if (trace != null && trace.getMode() != DeliveryTrace.Mode.OFF) {
            builder.addExecInterceptorBefore(ChainElement.CONNECT.name(), "ecpds-trace", new HttpTraceHandler(trace));
        }
    }

    private static String withoutQuery(final String value) {
        if (value == null) {
            return "";
        }
        final var query = value.indexOf('?');
        return query >= 0 ? value.substring(0, query) + "?..." : value;
    }

    @Override
    public ClassicHttpResponse execute(final ClassicHttpRequest request, final ExecChain.Scope scope,
            final ExecChain chain) throws IOException, HttpException {
        final var started = System.nanoTime();
        trace.line("> " + request.getMethod() + " " + (request.getAuthority() == null ? "" : request.getAuthority())
                + withoutQuery(request.getRequestUri()));
        final ClassicHttpResponse response;
        try {
            response = chain.proceed(request, scope);
        } catch (final IOException | HttpException | RuntimeException e) {
            trace.line("request failed after " + (System.nanoTime() - started) / 1_000_000 + "ms: "
                    + DeliveryTrace.describe(e));
            throw e;
        }
        final var line = new StringBuilder("< ").append(response.getCode());
        if (response.getReasonPhrase() != null) {
            line.append(' ').append(response.getReasonPhrase());
        }
        line.append(" in ").append((System.nanoTime() - started) / 1_000_000).append("ms");
        for (final var header : response.getHeaders()) {
            final var name = header.getName().toLowerCase(Locale.ROOT);
            if (HEADERS.contains(name)) {
                line.append(' ').append(name).append('=')
                        .append("location".equals(name) ? withoutQuery(header.getValue()) : header.getValue());
            } else if ("www-authenticate".equals(name)) {
                // The scheme only: the realm and a digest nonce are not needed.
                final var value = header.getValue() == null ? "" : header.getValue().trim();
                final var space = value.indexOf(' ');
                line.append(" authenticate=").append(space > 0 ? value.substring(0, space) : value);
            }
        }
        trace.line(line.toString());
        try {
            final var context = HttpClientContext.castOrCreate(scope.clientContext);
            final var endpoint = context.getEndpointDetails();
            final var tls = context.getSSLSession();
            // Recorded when the remote endpoint or the TLS session changes, not for each new local port.
            final var remote = (endpoint == null ? "" : String.valueOf(endpoint.getRemoteAddress())) + (tls == null ? ""
                    : " " + tls.getProtocol() + " " + tls.getCipherSuite() + " peer=" + tls.getPeerPrincipal());
            if (!remote.isBlank() && !remote.equals(lastConnection)) {
                lastConnection = remote;
                trace.line("connection " + (endpoint == null ? "" : endpoint.getLocalAddress() + " -> ") + remote);
            }
        } catch (final Exception e) {
            // The connection details are optional.
        }
        return response;
    }
}
