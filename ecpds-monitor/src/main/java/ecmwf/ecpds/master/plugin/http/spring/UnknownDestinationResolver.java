// SPDX-License-Identifier: Apache-2.0
package ecmwf.ecpds.master.plugin.http.spring;

import java.io.IOException;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.ModelAndView;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Answers "404 Not Found" with an explanation, instead of an internal server error, when a page of the destinations
 * is requested for a destination that does not exist. Any other failure is left to the usual error handling.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public final class UnknownDestinationResolver implements HandlerExceptionResolver {
    @Override
    public ModelAndView resolveException(final HttpServletRequest request, final HttpServletResponse response,
            final Object handler, final Exception failure) {
        final var name = MonitorErrorController.missingName(failure, "Destination");
        if (name == null || !request.getRequestURI().contains("/transfer/destination/") || response.isCommitted())
            return null;
        request.setAttribute(MonitorErrorController.NOT_FOUND_DETAIL,
                "The destination " + name + " does not exist. It may have been removed or its name may be misspelled.");
        try {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
        } catch (final IOException e) {
            return null;
        }
        return new ModelAndView();
    }
}
