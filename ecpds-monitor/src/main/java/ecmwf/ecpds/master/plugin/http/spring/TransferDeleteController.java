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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.home.transfer.DataTransferHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.DataTransfer;
import ecmwf.ecpds.master.plugin.http.model.users.User;

/** Single-transfer deletion, registered only with the transfer detail view. */
@Controller
public class TransferDeleteController {
    interface Backend {
        String destination(String id) throws Exception;

        DataTransfer transfer(String id) throws Exception;
    }

    private final MessageSource messages;
    private final Backend backend;

    @Autowired
    public TransferDeleteController(final MessageSource messages) {
        this(messages, new Backend() {
            public String destination(final String id) throws Exception {
                return DataTransferHome.findDestinationByPrimaryKeyUncached(id);
            }

            public DataTransfer transfer(final String id) throws Exception {
                return DataTransferHome.findByPrimaryKey(id);
            }
        });
    }

    TransferDeleteController(final MessageSource messages, final Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    @GetMapping("/transfer/destination/deletions/{destination}/deleteTransferForm/{id:[0-9]+}")
    public ModelAndView form(@PathVariable("destination") final String destination, @PathVariable("id") final String id,
            final HttpServletRequest request, final HttpServletResponse response) throws ECMWFException {
        final var auth = authorize(destination, request, response, false);
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        try {
            final var transfer = verified(destination, id);
            if (transfer == null) {
                response.setStatus(HttpServletResponse.SC_NOT_FOUND);
                return null;
            }
            final var view = new ModelAndView("transfer/data-delete");
            view.addObject("title", "Delete Data Transfer " + id);
            view.addObject("datatransfer", transfer);
            view.addObject("csrf", HostActionController.token(request.getSession()));
            return view;
        } catch (final Exception e) {
            throw new ECMWFException("Could not load data transfer", e);
        }
    }

    @PostMapping("/transfer/destination/deletions/{destination}/deleteTransfer/{id:[0-9]+}")
    public ModelAndView delete(@PathVariable("destination") final String destination,
            @PathVariable("id") final String id, final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = authorize(destination, request, response, true);
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        try {
            final var transfer = verified(destination, id);
            if (transfer == null) {
                response.setStatus(HttpServletResponse.SC_NOT_FOUND);
                return null;
            }
            transfer.delete((User) request.getSession().getAttribute(User.SESSION_KEY));
            return new ModelAndView("redirect:/do/transfer/data/" + id);
        } catch (final Exception e) {
            throw new ECMWFException("Could not delete data transfer", e);
        }
    }

    private DataTransfer verified(final String destination, final String id) throws Exception {
        if (!destination.equals(backend.destination(id)))
            return null;
        final var transfer = backend.transfer(id);
        return transfer != null && destination.equals(transfer.getDestinationName()) ? transfer : null;
    }

    private MonitorAuthorization.Result authorize(final String destination, final HttpServletRequest request,
            final HttpServletResponse response, final boolean csrf) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return auth;
        response.setHeader("Cache-Control", "no-store");
        if ((csrf && !HostActionController.validToken(request))
                || !DestinationSelectionController.canRead(destination, request, messages)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return MonitorAuthorization.Result.UNAUTHORIZED;
        }
        return MonitorAuthorization.Result.ALLOWED;
    }

    private static ModelAndView denial(final MonitorAuthorization.Result auth) {
        return switch (auth) {
        case LOGIN -> new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
        case UNAUTHORIZED, ALLOWED -> null;
        };
    }
}
