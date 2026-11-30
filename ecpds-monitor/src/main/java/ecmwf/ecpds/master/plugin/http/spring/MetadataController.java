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

import java.util.Collection;
import java.nio.charset.StandardCharsets;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;
import org.springframework.web.util.UriUtils;

import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.home.datafile.MetaDataHome;
import ecmwf.ecpds.master.plugin.http.model.datafile.MetaData;
import ecmwf.ecpds.master.plugin.http.model.users.User;

@Controller
public class MetadataController {
    interface Backend {
        Collection<MetaData> all() throws ECMWFException;

        Collection<MetaData> byAttribute(String name) throws ECMWFException;

        Collection<MetaData> byDataFile(String id) throws ECMWFException;

        MetaData byName(String name) throws ECMWFException;
    }

    private final Backend backend;

    @Autowired
    public MetadataController() {
        this(new Backend() {
            public Collection<MetaData> all() throws ECMWFException {
                return MetaDataHome.findAllMetaDataNames();
            }

            public Collection<MetaData> byAttribute(final String name) throws ECMWFException {
                return MetaDataHome.findByAttributeName(name);
            }

            public Collection<MetaData> byDataFile(final String id) throws ECMWFException {
                return MetaDataHome.findByDataFileId(id);
            }

            public MetaData byName(final String name) throws ECMWFException {
                return MetaDataHome.findByPrimaryKey(name);
            }
        });
    }

    MetadataController(final Backend backend) {
        this.backend = backend;
    }

    @GetMapping("/datafile/metadata")
    public ModelAndView list(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        return view(null, backend.all());
    }

    @GetMapping("/datafile/metadata/{kind:attribute|datafile}/{id}")
    public ModelAndView filtered(@PathVariable("kind") final String kind, @PathVariable("id") final String id,
            final HttpServletRequest request, final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        if ("datafile".equals(kind)) {
            try {
                Long.parseLong(id);
            } catch (final NumberFormatException e) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return null;
            }
        }
        return view(id, "attribute".equals(kind) ? backend.byAttribute(id) : backend.byDataFile(id));
    }

    @GetMapping("/datafile/metadata/edit/delete_form/{name}")
    public ModelAndView deleteForm(@PathVariable("name") final String name, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        final var metadata = exact(name, response);
        if (metadata == null)
            return null;
        final var view = new ModelAndView("datafile/metadata-delete");
        view.addObject("title", "Delete Metadata");
        view.addObject("metadata", metadata);
        view.addObject("metadataEncodedName", UriUtils.encodePathSegment(name, StandardCharsets.UTF_8));
        view.addObject("metadataCsrf", HostActionController.token(request.getSession()));
        return view;
    }

    @PostMapping("/datafile/metadata/edit/delete/{name}")
    public ModelAndView delete(@PathVariable("name") final String name, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return denial(auth);
        response.setHeader("Cache-Control", "no-store");
        if (!HostActionController.validToken(request)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        final var metadata = exact(name, response);
        if (metadata == null)
            return null;
        metadata.delete((User) request.getSession().getAttribute(User.SESSION_KEY));
        return new ModelAndView("redirect:/do/datafile/metadata");
    }

    private MetaData exact(final String name, final HttpServletResponse response) throws ECMWFException {
        final var metadata = backend.byName(name);
        if (metadata == null || !name.equals(metadata.getName())) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return null;
        }
        return metadata;
    }

    private static ModelAndView view(final String name, final Collection<MetaData> attributes) {
        final var view = new ModelAndView("datafile/metadata-list");
        view.addObject("title", "Metadata");
        view.addObject("attributeName", name);
        view.addObject("attributes", attributes);
        return view;
    }

    private static ModelAndView denial(final MonitorAuthorization.Result result) {
        return switch (result) {
        case LOGIN -> new ModelAndView("forward:/do/login");
        case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
        case UNAUTHORIZED, ALLOWED -> null;
        };
    }
}
