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

import org.springframework.context.MessageSource;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.RequestMapping;

import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.services.users.StartPageAccess;

/** Operations landing page with the same combined access rule as the existing Monitor. */
@Controller
public class OperationsController {
    private final MessageSource messages;

    public OperationsController(final MessageSource messages) {
        this.messages = messages;
    }

    @RequestMapping("/operations")
    public String handle(final HttpServletRequest request, final HttpServletResponse response, final Model model)
            throws ECMWFException {
        final var result = MonitorAuthorization.check(request, response, "/operations", (user, path) -> StartPageAccess
                .canAccessOperations(user, key -> messages.getMessage(key, null, "", request.getLocale())));
        switch (result) {
        case LOGIN:
            return "forward:/do/login";
        case LOGIN_NOAUTO:
            return "forward:/do/login?auto=false";
        case UNAUTHORIZED:
            return null;
        case ALLOWED:
            break;
        default:
            throw new IllegalStateException("Unknown authorization result");
        }
        model.addAttribute("title", "Operations");
        MonitorPageData.journal(model, (User) request.getSession().getAttribute(User.SESSION_KEY));
        MonitorPageData.systemMessages(model);
        return "operations/index";
    }
}
