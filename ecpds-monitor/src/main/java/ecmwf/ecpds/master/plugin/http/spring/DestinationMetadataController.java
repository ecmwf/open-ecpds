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

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.servlet.ModelAndView;
import com.fasterxml.jackson.databind.ObjectMapper;
import ecmwf.common.database.DestinationMetaField;
import ecmwf.common.database.DestinationMetaValue;
import ecmwf.common.database.DestinationMetadataRevision;
import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.home.transfer.DestinationHome;
import ecmwf.ecpds.master.plugin.http.model.transfer.Destination;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.services.monitoring.MetadataPermissions;
import ecmwf.ecpds.master.plugin.http.spring.admin.MetaFieldsController;

@Controller
public class DestinationMetadataController {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String REVISION_KEY = DestinationMetadataController.class.getName() + ".revisionKey";
    private final MessageSource messages;
    private final Backend backend;

    interface Backend {
        Destination destination(String id) throws Exception;

        Collection<DestinationMetaField> fields() throws Exception;

        Map<Integer, Set<Integer>> types() throws Exception;

        Collection<DestinationMetaValue> values(String id) throws Exception;

        boolean monitorActive() throws Exception;
    }

    @Autowired
    public DestinationMetadataController(final MessageSource messages) {
        this(messages, new Backend() {
            public Destination destination(final String id) throws Exception {
                return DestinationHome.findByPrimaryKey(id);
            }

            public Collection<DestinationMetaField> fields() throws Exception {
                return MasterManager.getDB().getDestinationMetaFields();
            }

            public Map<Integer, Set<Integer>> types() throws Exception {
                return MasterManager.getDB().getDestinationMetaFieldTypeMap();
            }

            public Collection<DestinationMetaValue> values(final String id) throws Exception {
                return MasterManager.getDB().getDestinationMetaValuesByDestination(id);
            }

            public boolean monitorActive() throws Exception {
                return MasterManager.getMI().isMonitorActivated();
            }
        });
    }

    DestinationMetadataController(final MessageSource messages, final Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    @GetMapping("/transfer/destination/metadata/{id:(?!(?:save|previewnotes|exportnotes|previewmarkdown)$).+}")
    public ModelAndView show(@PathVariable("id") final String id, final HttpServletRequest request,
            final HttpServletResponse response) throws ECMWFException {
        final var auth = MonitorAuthorization.check(request, response, request.getPathInfo());
        if (auth != MonitorAuthorization.Result.ALLOWED)
            return switch (auth) {
            case LOGIN -> new ModelAndView("forward:/do/login");
            case LOGIN_NOAUTO -> new ModelAndView("forward:/do/login?auto=false");
            case UNAUTHORIZED, ALLOWED -> null;
            };
        response.setHeader("Cache-Control", "no-store");
        if (!DestinationSelectionController.canRead(id, request, messages)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return null;
        }
        try {
            final var destination = backend.destination(id);
            final var canEdit = MetadataPermissions.canEdit((User) request.getSession().getAttribute(User.SESSION_KEY));
            final var typeMap = backend.types();
            final var fields = new ArrayList<DestinationMetaField>();
            for (final var field : backend.fields()) {
                final var types = typeMap.get(field.getId());
                if (field.getActive() && (types == null || types.isEmpty() || types.contains(destination.getType())))
                    fields.add(field);
            }
            final var fieldsById = new LinkedHashMap<Integer, DestinationMetaField>();
            fields.forEach(field -> fieldsById.put(field.getId(), field));
            final Map<Integer, List<Map<String, Object>>> values = new LinkedHashMap<>();
            final var storedValues = backend.values(id);
            for (final var value : storedValues) {
                final var field = fieldsById.get(value.getFieldId());
                if (field == null)
                    continue;
                final Map<String, Object> row = new LinkedHashMap<>();
                row.put("id", value.getId());
                row.put("value", displayValue(value.getValue(), field, canEdit));
                row.put("position", value.getPosition());
                row.put("includeInNotes", value.getIncludeInNotes());
                values.computeIfAbsent(value.getFieldId(), _ -> new ArrayList<>()).add(row);
            }
            final Map<Integer, String> defaults = new LinkedHashMap<>();
            final Map<Integer, Boolean> editable = new LinkedHashMap<>();
            final Map<Integer, Map<String, String>> index = new LinkedHashMap<>();
            for (final var field : fields) {
                defaults.put(field.getId(), displayValue(field.getDefaultValue(), field, canEdit));
                editable.put(field.getId(), field.getEditable());
                final Map<String, String> info = new LinkedHashMap<>();
                info.put("name", field.getName());
                info.put("label", field.getLabel());
                info.put("type", field.getType());
                info.put("category", field.getCategory());
                index.put(field.getId(), info);
            }
            var monitorActive = false;
            try {
                monitorActive = backend.monitorActive();
            } catch (final Exception ignored) {
            }
            final var view = new ModelAndView("transfer/destination-metadata");
            view.addObject("title", "Destination " + destination.getName());
            view.addObject("destination", destination);
            view.addObject("metaFields", fields);
            view.addObject("canEditMeta", canEdit);
            view.addObject("monitorActivated", monitorActive);
            view.addObject("metadataValuesJson", json(values));
            view.addObject("metadataDefaultsJson", json(defaults));
            view.addObject("metadataEditableJson", json(editable));
            view.addObject("metadataIndexJson", json(index));
            view.addObject("metadataDestinationJson", json(destination.getName()));
            final var csrf = HostActionController.token(request.getSession());
            view.addObject("metadataCsrfJson", json(csrf));
            view.addObject("metadataRevisionJson",
                    json(DestinationMetadataRevision.of(id, storedValues, revisionKey(request.getSession()))));
            view.addObject("metadataPreviewCsrfJson", json(MetaFieldsController.token(request.getSession())));
            return view;
        } catch (final Exception e) {
            throw new ECMWFException("Unable to load destination metadata", e);
        }
    }

    static String revisionKey(final HttpSession session) {
        synchronized (session) {
            var key = (String) session.getAttribute(REVISION_KEY);
            if (key == null) {
                final var bytes = new byte[32];
                new java.security.SecureRandom().nextBytes(bytes);
                key = java.util.HexFormat.of().formatHex(bytes);
                session.setAttribute(REVISION_KEY, key);
            }
            return key;
        }
    }

    private static String json(final Object value) throws Exception {
        return JSON.writeValueAsString(value).replace("<", "\\u003c").replace(">", "\\u003e").replace("&", "\\u0026")
                .replace("\u2028", "\\u2028").replace("\u2029", "\\u2029");
    }

    private static String displayValue(final String value, final DestinationMetaField field, final boolean canEdit) {
        if (value == null || value.isEmpty())
            return "";
        return !canEdit && "password".equals(field.getType()) ? "********" : value;
    }
}
