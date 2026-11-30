/*
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in in writing, software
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

/** Landing page for the opt-in Spring Monitor. */
@Controller
public class StartController {
    private final MessageSource messages;

    public StartController(final MessageSource messages) {
        this.messages = messages;
    }

    @RequestMapping("/start")
    public String handle(final HttpServletRequest request, final HttpServletResponse response, final Model model)
            throws ECMWFException {
        switch (MonitorAuthorization.check(request, response, "/start")) {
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
        final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
        final var sections = StartPageAccess.sections(user,
                key -> messages.getMessage(key, null, "", request.getLocale()));
        model.addAttribute("hasDataStorage", sections.dataStorage());
        model.addAttribute("hasTransmission", sections.transmission());
        model.addAttribute("hasAccessControl", sections.accessControl());
        model.addAttribute("hasAdmin", sections.admin());
        model.addAttribute("hasOperations", sections.operations());
        if (sections.operations()) {
            MonitorPageData.journal(model, user);
        }
        if (sections.admin()) {
            MonitorPageData.admin(model);
        }
        MonitorPageData.systemMessages(model);
        model.addAttribute("title", System.getProperty("monitor.title"));
        return "start";
    }

}
