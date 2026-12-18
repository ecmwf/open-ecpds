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

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.ModelAndView;

import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.services.monitoring.FeedbackService;

@Controller
public class FeedbackController {
    private static final String PATH = "/feedback/submit";
    private final FeedbackService.Store store;
    private final FeedbackService.Invalidator invalidate;

    @Autowired
    public FeedbackController() {
        this(feedback -> MasterManager.getDB().tryInsertFeedback(feedback),
                () -> MasterManager.getMI().invalidateUnreviewedFeedbackCache());
    }

    FeedbackController(final FeedbackService.Store store, final FeedbackService.Invalidator invalidate) {
        this.store = store;
        this.invalidate = invalidate;
    }

    @RequestMapping(PATH)
    public ModelAndView submit(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        switch (MonitorAuthorization.check(request, response, PATH)) {
        case LOGIN:
            return new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO:
            return new ModelAndView("forward:/do/login?auto=false");
        case UNAUTHORIZED:
            return null;
        case ALLOWED:
            break;
        default:
            throw new IllegalStateException("Unknown authorization result");
        }
        final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
        final var tooLong = FieldLimits.first(FieldLimits.check("Usage", request.getParameter("usage"), "FEEDBACK.FBK_USAGE"),
                FieldLimits.check("Component", request.getParameter("component"), "FEEDBACK.FBK_COMPONENT"),
                "true".equals(request.getParameter("anonymous")) ? null
                        : FieldLimits.check("Contact", request.getParameter("contact"), "FEEDBACK.FBK_CONTACT"));
        final var json = tooLong != null ? "{\"ok\":false,\"error\":\"" + tooLong + "\"}"
                : FeedbackService.submit(request::getParameter, user::getUid, store, invalidate);
        try {
            response.setContentType("application/json; charset=UTF-8");
            response.getWriter().write(json);
            response.getWriter().flush();
        } catch (final IOException ignored) {
        }
        return null;
    }
}
