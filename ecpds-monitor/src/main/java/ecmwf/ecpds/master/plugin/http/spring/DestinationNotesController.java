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
import java.util.Collection;
import java.util.Map;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import com.fasterxml.jackson.databind.ObjectMapper;
import ecmwf.common.database.DestinationMetaField;
import ecmwf.common.database.DestinationMetaValue;
import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.services.monitoring.DestinationMetadataNotes;
import ecmwf.ecpds.master.plugin.http.services.monitoring.MetadataPermissions;

@Controller
public class DestinationNotesController {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final MessageSource messages;
    private final Backend backend;

    interface Backend {
        boolean active() throws Exception;

        Collection<DestinationMetaField> fields() throws Exception;

        Collection<DestinationMetaValue> values(String destination) throws Exception;

        void export(String destination, String html) throws Exception;
    }

    @Autowired
    public DestinationNotesController(final MessageSource messages) {
        this(messages, new Backend() {
            public boolean active() throws Exception {
                return MasterManager.getMI().isMonitorActivated();
            }

            public Collection<DestinationMetaField> fields() throws Exception {
                return MasterManager.getDB().getDestinationMetaFields();
            }

            public Collection<DestinationMetaValue> values(final String destination) throws Exception {
                return MasterManager.getDB().getDestinationMetaValuesByDestination(destination);
            }

            public void export(final String destination, final String html) throws Exception {
                MasterManager.getMI().exportDestinationMetaNotes(destination, html);
            }
        });
    }

    DestinationNotesController(final MessageSource messages, final Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    @PostMapping("/transfer/destination/metadata/{action:previewnotes|exportnotes}")
    public String notes(@PathVariable("action") final String action, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException, IOException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return switch (auth) {
            case LOGIN -> "forward:/do/login";
            case LOGIN_NOAUTO -> "forward:/do/login?auto=false";
            case UNAUTHORIZED, ALLOWED -> null;
            };
        response.setHeader("Cache-Control", "no-store");
        final var user = (User) request.getSession().getAttribute(User.SESSION_KEY);
        if (!HostActionController.validToken(request) || !MetadataPermissions.canEdit(user)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        response.setContentType("application/json;charset=UTF-8");
        try {
            final var input = request.getInputStream().readNBytes(16385);
            if (input.length > 16384) {
                response.setStatus(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
                return null;
            }
            final var body = JSON.readTree(input);
            final var node = body == null ? null : body.get("destination");
            if (node == null || !node.isTextual() || node.asText().isBlank()) {
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                response.getWriter()
                        .write(JSON.writeValueAsString(Map.of("success", false, "error", "Missing destination")));
                return null;
            }
            final var destination = node.asText();
            if (!DestinationSelectionController.canRead(destination, request, messages)) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                return null;
            }
            if (!backend.active())
                throw new IllegalStateException("Monitoring is not activated");
            final var html = DestinationMetadataNotes.render(backend.fields(), backend.values(destination));
            if ("previewnotes".equals(action))
                response.getWriter().write(JSON.writeValueAsString(Map.of("success", true, "html", html)));
            else {
                backend.export(destination, html);
                response.getWriter().write(JSON.writeValueAsString(Map.of("success", true)));
            }
        } catch (final Exception e) {
            response.getWriter().write(JSON.writeValueAsString(
                    Map.of("success", false, "error", e.getMessage() != null ? e.getMessage() : "error")));
        }
        return null;
    }
}
