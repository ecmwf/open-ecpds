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
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import javax.management.timer.Timer;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;

import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.controller.transfer.destination.DestinationAccess;
import ecmwf.ecpds.master.plugin.http.model.users.User;

@Controller
public class DestinationBulkOperationsController {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Set<String> ACTIONS = Set.of("extendLifetime", "increaseTransferPriority",
            "decreaseTransferPriority", "setTransferPriority", "requeue", "stop");

    interface Backend {
        void validate(Collection<String> ids, String destination, List<Exception> errors);

        void execute(Collection<String> ids, String destination, List<Exception> errors, AtomicLong count,
                DestinationAccess.TransferOperation operation);
    }

    private final MessageSource messages;
    private final Backend backend;

    @Autowired
    public DestinationBulkOperationsController(final MessageSource messages) {
        this(messages, new Backend() {
            public void validate(final Collection<String> ids, final String destination, final List<Exception> errors) {
                DestinationAccess.validateTransfers(ids, destination, errors);
            }

            public void execute(final Collection<String> ids, final String destination, final List<Exception> errors,
                    final AtomicLong count, final DestinationAccess.TransferOperation operation) {
                DestinationAccess.executeTransfers(ids, destination, errors, count, operation);
            }
        });
    }

    DestinationBulkOperationsController(final MessageSource messages, final Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    @PostMapping(value = "/transfer/destination/operations/{id}/{operation}", params = "bulk")
    public ModelAndView operate(@PathVariable("id") final String id, @PathVariable("operation") final String operation,
            final HttpServletRequest request, final HttpServletResponse response) throws ECMWFException, IOException {
        return handle(id, operation, false, request, response);
    }

    @PostMapping("/transfer/destination/deletions/{id}/delete")
    public ModelAndView delete(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException, IOException {
        return handle(id, "delete", true, request, response);
    }

    private ModelAndView handle(final String id, final String operation, final boolean deletion,
            final HttpServletRequest request, final HttpServletResponse response) throws ECMWFException, IOException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return switch (auth) {
            case LOGIN -> new ModelAndView("forward:/do/login");
            case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
            case UNAUTHORIZED, ALLOWED -> null;
            };
        response.setHeader("Cache-Control", "no-store");
        if (!HostActionController.validToken(request)
                || !DestinationSelectionController.canRead(id, request, messages)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        if (!deletion && !ACTIONS.contains(operation)) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return null;
        }
        int argument = 0;
        if ("extendLifetime".equals(operation) || "setTransferPriority".equals(operation)) {
            final var raw = request.getParameter("extendLifetime".equals(operation) ? "extendDays" : "newPriority");
            try {
                argument = raw == null && "extendLifetime".equals(operation) ? 1 : Integer.parseInt(raw.strip());
                if (argument < ("extendLifetime".equals(operation) ? 1 : 0)
                        || argument > ("extendLifetime".equals(operation) ? 365 : 99))
                    throw new NumberFormatException();
            } catch (final RuntimeException e) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return null;
            }
        }
        final var ids = DestinationSelectionController.selected(request.getSession(), id);
        if (ids.isEmpty()) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        final List<Exception> errors = Collections.synchronizedList(new ArrayList<>());
        backend.validate(ids, id, errors);
        if (!errors.isEmpty()) {
            response.setStatus(HttpServletResponse.SC_CONFLICT);
            response.setContentType("application/json; charset=UTF-8");
            JSON.writeValue(response.getWriter(), Map.of("processed", 0, "error", "Could not validate selection."));
            return null;
        }
        final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
        final var value = argument;
        final var count = new AtomicLong();
        backend.execute(ids, id, errors, count, transfer -> {
            switch (operation) {
            case "extendLifetime" -> transfer
                    .setExpiryDate(new Date(transfer.getExpiryDate().getTime() + value * Timer.ONE_DAY), user);
            case "increaseTransferPriority" -> transfer.setPriority(transfer.getPriority() - 1, user);
            case "decreaseTransferPriority" -> transfer.setPriority(transfer.getPriority() + 1, user);
            case "setTransferPriority" -> transfer.setPriority(value, user);
            case "requeue" -> transfer.requeue(user);
            case "stop" -> transfer.stop(user);
            case "delete" -> transfer.delete(user);
            default -> throw new IllegalStateException(operation);
            }
        });
        response.setContentType("application/json; charset=UTF-8");
        final List<String> details;
        final int failed;
        synchronized (errors) {
            failed = errors.size();
            details = errors.stream().limit(50).map(error -> {
                final var message = error.getMessage();
                return message == null || message.isBlank() ? "Transfer operation failed." : message;
            }).toList();
        }
        JSON.writeValue(response.getWriter(), Map.of("processed", count.get(), "failed", failed, "errors", details));
        return null;
    }
}
