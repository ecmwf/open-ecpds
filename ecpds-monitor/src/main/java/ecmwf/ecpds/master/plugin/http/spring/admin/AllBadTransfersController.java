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
import java.util.Collection;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;

import com.fasterxml.jackson.databind.ObjectMapper;

import ecmwf.common.database.DataBaseCursor;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.home.transfer.DataTransferHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.DataTransfer;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.services.monitoring.AllBadTransfersService;
import ecmwf.ecpds.master.plugin.http.spring.MonitorAuthorization;

@Controller
public class AllBadTransfersController {
    private static final Logger log = LogManager.getLogger(AllBadTransfersController.class);
    private static final String TOKEN = AllBadTransfersController.class.getName() + ".csrf";
    private static final ObjectMapper JSON = new ObjectMapper();
    private final AllBadTransfersService.Provider provider;

    @Autowired
    public AllBadTransfersController() {
        this(DataTransferHome::findSortedBad);
    }

    AllBadTransfersController(final AllBadTransfersService.Provider provider) {
        this.provider = provider;
    }

    @GetMapping({ "/admin/requeue", "/admin/delete" })
    public ModelAndView page(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return denial(authorization);
        response.setHeader("Cache-Control", "no-store");
        return view(request);
    }

    @GetMapping("/admin/requeue/list")
    public ModelAndView data(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var authorization = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return denial(authorization);
        response.setHeader("Cache-Control", "no-store");
        final var result = AllBadTransfersService.snapshot(request::getParameter, request.getContextPath(), provider);
        try {
            response.setContentType("application/json; charset=UTF-8");
            response.setCharacterEncoding("UTF-8");
            JSON.writeValue(response.getWriter(), result);
        } catch (final Exception e) {
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
        return null;
    }

    @PostMapping({ "/admin/requeue", "/admin/delete" })
    public ModelAndView change(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var path = request.getPathInfo();
        final var authorization = MonitorAuthorization.check(request, response, path);
        if (authorization != MonitorAuthorization.Result.ALLOWED)
            return denial(authorization);
        response.setHeader("Cache-Control", "no-store");
        final var session = request.getSession();
        final var submitted = request.getParameter("csrf");
        final var expected = session.getAttribute(TOKEN);
        if (!(expected instanceof String) || submitted == null || submitted.length() > 128
                || !MessageDigest.isEqual(((String) expected).getBytes(StandardCharsets.UTF_8),
                        submitted.getBytes(StandardCharsets.UTF_8))) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        final var delete = "/admin/delete".equals(path);
        if (!"true".equals(request.getParameter(delete ? "delete" : "restart"))) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return null;
        }
        final var result = view(request);
        final var user = (User) session.getAttribute(User.SESSION_KEY);
        var count = 0;
        var failed = 0;
        String firstError = null;
        try {
            final var cursor = new DataBaseCursor("0", "1", 0, 100, "");
            Collection<DataTransfer> batch;
            do {
                batch = provider.find(cursor);
                var processed = 0;
                for (final var transfer : batch) {
                    try {
                        if (delete)
                            transfer.delete(user);
                        else
                            transfer.requeue(user);
                        count++;
                        processed++;
                    } catch (final Exception e) {
                        failed++;
                        if (firstError == null)
                            firstError = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                        log.warn("Problem processing outstanding transfer '{}'", transfer.getId(), e);
                    }
                }
                if (processed == 0)
                    break;
            } while (!batch.isEmpty());
            result.addObject("action", delete ? "Deleted" : "Requeued");
            result.addObject("requeuedSize", count);
            if (failed > 0) {
                result.addObject("failedSize", failed);
                result.addObject("firstError", firstError);
            }
        } catch (final Exception e) {
            log.warn("Unable to process outstanding transfers", e);
            result.addObject("bulkError",
                    "Unable to process outstanding transfers; some may already have been processed.");
        }
        return result;
    }

    private static ModelAndView view(final HttpServletRequest request) {
        final var session = request.getSession();
        final String token;
        synchronized (session) {
            if (!(session.getAttribute(TOKEN) instanceof String))
                session.setAttribute(TOKEN, UUID.randomUUID().toString());
            token = (String) session.getAttribute(TOKEN);
        }
        final var view = new ModelAndView("admin/requeue");
        view.addObject("title", "Outstanding Transfers");
        view.addObject("bulkCsrf", token);
        return view;
    }

    private static ModelAndView denial(final MonitorAuthorization.Result authorization) {
        return switch (authorization) {
        case LOGIN -> new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
        case UNAUTHORIZED, ALLOWED -> null;
        };
    }
}
