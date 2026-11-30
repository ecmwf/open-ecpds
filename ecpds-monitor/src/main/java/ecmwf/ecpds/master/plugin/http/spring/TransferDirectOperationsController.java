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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;

import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.home.transfer.DataTransferHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.DataTransfer;
import ecmwf.ecpds.master.plugin.http.model.users.User;

/** Direct actions on an existing transfer. */
@Controller
public class TransferDirectOperationsController {
    interface Backend {
        String destination(String id) throws Exception;

        DataTransfer transfer(String id) throws Exception;
    }

    private final MessageSource messages;
    private final Backend backend;

    @Autowired
    public TransferDirectOperationsController(final MessageSource messages) {
        this(messages, new Backend() {
            public String destination(final String id) throws Exception {
                return DataTransferHome.findDestinationByPrimaryKeyUncached(id);
            }

            public DataTransfer transfer(final String id) throws Exception {
                return DataTransferHome.findByPrimaryKey(id);
            }
        });
    }

    TransferDirectOperationsController(final MessageSource messages, final Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    @PostMapping("/transfer/data/edit/schedule_now/{id:[0-9]+}")
    public ModelAndView schedule(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        return execute(id, request, response, false);
    }

    @PostMapping("/transfer/data/edit/delete/{id:[0-9]+}")
    public ModelAndView delete(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        return execute(id, request, response, true);
    }

    private ModelAndView execute(final String id, final HttpServletRequest request, final HttpServletResponse response,
            final boolean delete) throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return switch (authorization) {
            case LOGIN -> new ModelAndView("forward:/do/login");
            case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
            case UNAUTHORIZED, ALLOWED -> null;
            };
        response.setHeader("Cache-Control", "no-store");
        if (!HostActionController.validToken(request)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        if (delete && (request.getParameter("org.apache.struts.taglib.html.CANCEL") != null
                || request.getParameter("org.apache.struts.taglib.html.CANCEL.x") != null))
            return new ModelAndView("redirect:/do/transfer/data");
        try {
            final var destination = backend.destination(id);
            if (destination == null) {
                response.setStatus(HttpServletResponse.SC_NOT_FOUND);
                return null;
            }
            if (!DestinationSelectionController.canRead(destination, request, messages)) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                return null;
            }
            final var transfer = backend.transfer(id);
            if (transfer == null || !destination.equals(transfer.getDestinationName())) {
                response.setStatus(HttpServletResponse.SC_NOT_FOUND);
                return null;
            }
            final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
            if (delete) {
                transfer.delete(user);
                return new ModelAndView("redirect:/do/transfer/data");
            }
            transfer.scheduleNow(user);
            return new ModelAndView("redirect:/do/transfer/data/" + id);
        } catch (final Exception e) {
            throw new ECMWFException(delete ? "Could not delete data transfer" : "Could not schedule data transfer", e);
        }
    }
}
