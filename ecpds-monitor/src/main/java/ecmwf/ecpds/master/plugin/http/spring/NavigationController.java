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

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.RequestMapping;

import ecmwf.ecpds.master.plugin.http.ECMWFException;

/** Navigation pages for storage, transmission and access control. */
@Controller
public class NavigationController {
    @RequestMapping("/datafile")
    public String datafile(final HttpServletRequest request, final HttpServletResponse response, final Model model)
            throws ECMWFException {
        return handle(request, response, model, "/datafile", "Data Storage", "datafile/index");
    }

    @RequestMapping("/transfer")
    public String transfer(final HttpServletRequest request, final HttpServletResponse response, final Model model)
            throws ECMWFException {
        return handle(request, response, model, "/transfer", "Transmission", "transfer/index");
    }

    @RequestMapping("/user")
    public String user(final HttpServletRequest request, final HttpServletResponse response, final Model model)
            throws ECMWFException {
        return handle(request, response, model, "/user", "Access Control", "user/index");
    }

    private String handle(final HttpServletRequest request, final HttpServletResponse response, final Model model,
            final String path, final String title, final String view) throws ECMWFException {
        switch (MonitorAuthorization.check(request, response, path)) {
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
        model.addAttribute("title", title);
        MonitorPageData.systemMessages(model);
        return view;
    }
}
