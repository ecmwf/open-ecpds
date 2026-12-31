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
import java.util.Date;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.servlet.ModelAndView;
import com.fasterxml.jackson.databind.ObjectMapper;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.home.transfer.DataTransferHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.DataTransfer;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.transfer.StatusFactory;

/** Progress endpoint, enabled with the transfer detail page after its migration. */
@Controller
public class TransferProgressController {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final MessageSource messages;
    private final Backend backend;

    interface Backend {
        DataTransfer find(String id) throws ECMWFException;
    }

    @Autowired
    public TransferProgressController(final MessageSource messages) {
        this(messages, DataTransferHome::findByPrimaryKey);
    }

    TransferProgressController(final MessageSource messages, final Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    @GetMapping("/transfer/data/progress/{id:[0-9]+}")
    public ModelAndView progress(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return switch (auth) {
            case LOGIN -> new ModelAndView("forward:/do/login");
            case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
            case UNAUTHORIZED, ALLOWED -> null;
            };
        response.setHeader("Cache-Control", "no-store");
        final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
        final var transfer = backend.find(id);
        final var privileged = TransferHistoryRowsController.canListTransfers(user, request, messages);
        if (!(privileged && user.hasAccess("/do/transfer/history/")
                && TransferHistoryRowsController.unrestricted(user, request, messages))
                && !DestinationSelectionController.canRead(transfer.getDestinationName(), request, messages)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        final var scheduled = transfer.getScheduledTime();
        if (!privileged && (scheduled == null || !new Date().after(scheduled))) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        final var result = JSON.createObjectNode();
        final var status = transfer.getStatusCode();
        result.put("statusCode", status);
        result.put("deliveredName", transfer.getDeliveredName());
        result.put("transferring", StatusFactory.EXEC.equals(status) || StatusFactory.FETC.equals(status)
                || StatusFactory.INIT.equals(status));
        result.put("progress", metric(transfer::getProgress, 0));
        result.put("sent", metric(transfer::getSent, 0L));
        result.put("formattedSent", metric(transfer::getFormattedSent, ""));
        result.put("formattedDuration", metric(transfer::getFormattedDuration, ""));
        result.put("transferRate", metric(transfer::getTransferRate, 0L));
        result.put("formattedTransferRate", metric(transfer::getFormattedTransferRate, ""));
        result.put("formattedTransferRateInMBitsPerSeconds",
                metric(transfer::getFormattedTransferRateInMBitsPerSeconds, 0d));
        result.put("formattedTransferRateText", metric(transfer::getFormattedTransferRateInMBitsPerSecondsText, ""));
        result.put("formattedStatus", privileged ? metric(transfer::getFormattedStatus, "")
                : metric(transfer::getMemberStateFormattedStatus, ""));
        result.put("detailedStatus", privileged ? metric(transfer::getDetailedStatus, "")
                : metric(transfer::getMemberStateFormattedStatus, ""));
        try {
            response.setContentType("application/json; charset=UTF-8");
            response.setCharacterEncoding("UTF-8");
            JSON.writeValue(response.getWriter(), result);
        } catch (final IOException e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
        return null;
    }

    @FunctionalInterface
    private interface Metric<T> {
        T get() throws Exception;
    }

    private static <T> T metric(final Metric<T> metric, final T fallback) {
        try {
            final var value = metric.get();
            return value == null ? fallback : value;
        } catch (final Exception e) {
            return fallback;
        }
    }
}
