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
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;

import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.dao.Util;
import ecmwf.ecpds.master.plugin.http.home.datafile.DataFileHome;
import ecmwf.ecpds.master.plugin.http.model.datafile.DataFile;
import ecmwf.ecpds.master.plugin.http.model.users.User;

@Controller
public class DataFileDetailController {
    interface Backend {
        DataFile find(String id) throws ECMWFException;

        Map<String, String> lifecycle(long id) throws Exception;
    }

    private final Backend backend;

    @Autowired
    public DataFileDetailController() {
        this(new Backend() {
            public DataFile find(final String id) throws ECMWFException {
                return DataFileHome.findByPrimaryKey(id);
            }

            public Map<String, String> lifecycle(final long id) throws Exception {
                return Util.storageLifecycle(id);
            }
        });
    }

    DataFileDetailController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping("/datafile/datafile/{id}")
    public ModelAndView detail(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException, IOException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        final long recordId;
        try {
            recordId = Long.parseLong(id);
        } catch (final NumberFormatException e) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return null;
        }
        final DataFile file;
        try {
            file = backend.find(id);
        } catch (final ECMWFException e) {
            if (!MonitorErrorController.isMissingRecord(e, "DataFile", recordId))
                throw e;
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return null;
        }
        file.setUser(user(request));
        final var view = new ModelAndView("datafile/datafile-detail");
        view.addObject("title", "Data File " + file.getId());
        view.addObject("datafile", file);
        view.addObject("monitorTitle", System.getProperty("monitor.title", "OpenECPDS"));
        view.addObject("formattedOriginal",
                HostFormattedOutput.render(file.getFormattedOriginal(), request.getContextPath()));
        view.addObject("formattedCaller",
                HostFormattedOutput.render(file.getFormattedCaller(), request.getContextPath()));
        try {
            view.addObject("storageLifecycle", backend.lifecycle(Long.parseLong(file.getId())));
        } catch (final Exception e) {
            view.addObject("storageLifecycleError", QueryFailure.message(e, e.getMessage() == null ? "Unavailable" : e.getMessage()));
        }
        return view;
    }

    @GetMapping("/datafile/datafile/edit/delete_form/{id}")
    public ModelAndView deleteForm(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        final var view = new ModelAndView("datafile/datafile-delete");
        view.addObject("title", "Delete Data File");
        view.addObject("datafile", backend.find(id));
        view.addObject("csrf", HostActionController.token(request.getSession()));
        return view;
    }

    @PostMapping("/datafile/datafile/edit/delete/{id}")
    public ModelAndView delete(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        if (!HostActionController.validToken(request)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        backend.find(id).delete(user(request));
        return new ModelAndView("redirect:/do/datafile/datafile");
    }

    private static User user(final HttpServletRequest request) {
        return (User) request.getSession().getAttribute(User.SESSION_KEY);
    }

    private static ModelAndView denial(final MonitorAuthorization.Result result) {
        return switch (result) {
        case LOGIN -> new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
        case UNAUTHORIZED, ALLOWED -> null;
        };
    }
}
