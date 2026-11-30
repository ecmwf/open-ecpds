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
package ecmwf.ecpds.master.plugin.http.spring.admin;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;

import ecmwf.common.database.Feedback;
import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.spring.MonitorAuthorization;
import ecmwf.ecpds.master.plugin.http.spring.MonitorRedirectView;

@Controller
public class AdminFeedbackController {
    private static final String PATH = "/admin/feedback";
    private static final String TOKEN = AdminFeedbackController.class.getName() + ".csrf";
    private final Backend backend;

    interface Backend {
        List<Feedback> list() throws Exception;

        void change(String action, String id) throws Exception;
    }

    @Autowired
    public AdminFeedbackController() {
        this(new Backend() {
            public List<Feedback> list() throws Exception {
                return MasterManager.getDB().getFeedbackList();
            }

            public void change(final String action, final String id) throws Exception {
                final var db = MasterManager.getDB();
                if ("deleteReviewed".equals(action))
                    db.removeAllReviewedFeedback();
                else if ("deleteAll".equals(action))
                    db.removeAllFeedback();
                else {
                    final var number = Long.parseLong(id);
                    final var feedback = db.getFeedbackList().stream().filter(f -> f.getId() == number).findFirst();
                    if (feedback.isPresent()) {
                        if ("delete".equals(action))
                            db.removeFeedback(feedback.get());
                        else {
                            final var item = feedback.get();
                            item.setReviewed(true);
                            db.markFeedbackReviewed(item);
                        }
                    }
                }
                try {
                    MasterManager.getMI().invalidateUnreviewedFeedbackCache();
                } catch (final Exception ignored) {
                }
            }
        });
    }

    AdminFeedbackController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping(PATH)
    public ModelAndView page(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, PATH);
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return denial(authorization);
        response.setHeader("Cache-Control", "no-store");
        final var view = new ModelAndView("admin/feedback");
        view.addObject("title", "User Feedback");
        view.addObject("feedbackCsrf", token(request));
        try {
            view.addObject("feedbackList", backend.list());
        } catch (final Exception e) {
            view.addObject("feedbackList", List.of());
            view.addObject("feedbackError", "Unable to load feedback: " + e.getMessage());
        }
        return view;
    }

    @PostMapping(PATH + "/{action}/{id}")
    public ModelAndView change(@PathVariable("action") final String action, @PathVariable("id") final String id,
            final HttpServletRequest request, final HttpServletResponse response) throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return denial(authorization);
        response.setHeader("Cache-Control", "no-store");
        final var submitted = request.getParameter("csrf");
        if (submitted == null || submitted.length() > 128 || !MessageDigest
                .isEqual(token(request).getBytes(StandardCharsets.UTF_8), submitted.getBytes(StandardCharsets.UTF_8))) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        if (!(("delete".equals(action) || "review".equals(action)) && id.matches("[0-9]{1,19}")
                || ("deleteReviewed".equals(action) || "deleteAll".equals(action)) && "all".equals(id))) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        try {
            backend.change(action, id);
            return new ModelAndView(new MonitorRedirectView("/do/admin/feedback", true));
        } catch (final Exception e) {
            final var view = page(request, response);
            if (view != null)
                view.addObject("feedbackError", "Unable to update feedback: " + e.getMessage());
            return view;
        }
    }

    private static String token(final HttpServletRequest request) {
        final var session = request.getSession();
        synchronized (session) {
            if (!(session.getAttribute(TOKEN) instanceof String))
                session.setAttribute(TOKEN, UUID.randomUUID().toString());
            return (String) session.getAttribute(TOKEN);
        }
    }

    private static ModelAndView denial(final MonitorAuthorization.Result authorization) {
        return switch (authorization) {
        case LOGIN -> new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
        case UNAUTHORIZED, ALLOWED -> null;
        };
    }
}
