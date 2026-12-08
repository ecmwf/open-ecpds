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

import jakarta.servlet.DispatcherType;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.ModelAndView;

import ecmwf.common.database.DataBaseException;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.services.persistence.DAOException;

@Controller
public class MonitorErrorController {
    static boolean isMissingRecord(final ECMWFException error, final String entity, final long id) {
        if (!(error.getCause() instanceof DAOException dao) || !(dao.getCause() instanceof DataBaseException database))
            return false;
        // DataBase.get documents this exact, cause-free exception as its missing-record contract.
        return database.getClass() == DataBaseException.class && database.getCause() == null
                && (entity + " not found: {" + id + "}").equals(database.getOriginalMessage());
    }

    @RequestMapping("/handleError")
    public ModelAndView error(final HttpServletRequest request, final HttpServletResponse response) {
        if (request.getDispatcherType() != DispatcherType.ERROR) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return null;
        }
        final var value = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
        final var status = value instanceof Integer code && code >= 400 && code <= 599 ? code : 500;
        response.setStatus(status);
        response.setHeader("Cache-Control", "no-store");
        final var view = new ModelAndView("spring/error");
        view.addObject("errorStatus", status);
        final var original = request.getAttribute(RequestDispatcher.ERROR_REQUEST_URI);
        if (original instanceof String path)
            view.addObject("errorRequestUri", path);
        if ("GET".equals(request.getAttribute(RequestDispatcher.ERROR_METHOD)) && original instanceof String path) {
            final var monitoring = request.getContextPath() + "/do/monitoring";
            final var destination = request.getContextPath() + "/do/transfer/destination/";
            view.addObject("retryErrorPage", path.equals(monitoring) || path.startsWith(monitoring + "/")
                    || (path.startsWith(destination) && !path.substring(destination.length()).contains("/")));
        }
        view.addObject("errorMessage", switch (status) {
        case 400 -> "The request is invalid. Please check the entered values and try again.";
        case 401, 403 -> "Access denied.";
        case 404 -> "Page not found.";
        case 405 -> "This action is not available using this request method.";
        case 413 -> "The uploaded file or request is too large.";
        case 429 -> "Too many requests. Please wait before trying again.";
        case 500 -> "An internal server error occurred. Please try again or contact the system administrator.";
        case 503 -> "The service is temporarily unavailable. Please try again or contact the system administrator.";
        default -> "An error occurred. Please try again or contact the system administrator.";
        });
        return view;
    }
}
