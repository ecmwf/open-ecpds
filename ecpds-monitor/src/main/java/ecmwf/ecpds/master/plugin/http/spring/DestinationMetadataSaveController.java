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
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import ecmwf.common.database.DestinationMetaField;
import ecmwf.common.database.DestinationMetaValue;
import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.ECMWFException;
import ecmwf.ecpds.master.plugin.http.home.transfer.DestinationHome;
import ecmwf.ecpds.master.plugin.http.model.users.User;
import ecmwf.ecpds.master.plugin.http.services.monitoring.MetadataPermissions;

@Controller
public class DestinationMetadataSaveController {
    /** The size of DESTINATION_META_VALUE.DMV_VALUE (TEXT), in bytes. */
    static final int MAX_VALUE_BYTES = 65535;

    private static final Logger LOG = LogManager.getLogger(DestinationMetadataSaveController.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int MAX_REQUEST = 2 * 1024 * 1024;
    private final MessageSource messages;
    private final Backend backend;

    interface Backend {
        int destinationType(String id) throws Exception;

        Collection<DestinationMetaField> fields() throws Exception;

        Map<Integer, Set<Integer>> types() throws Exception;

        String save(String id, Set<Integer> fields, Collection<DestinationMetaValue> values, String revision,
                String key) throws Exception;

        void refreshContacts() throws Exception;
    }

    @Autowired
    public DestinationMetadataSaveController(final MessageSource messages) {
        this(messages, new Backend() {
            public int destinationType(final String id) throws Exception {
                return DestinationHome.findByPrimaryKey(id).getType();
            }

            public Collection<DestinationMetaField> fields() throws Exception {
                return MasterManager.getDB().getDestinationMetaFields();
            }

            public Map<Integer, Set<Integer>> types() throws Exception {
                return MasterManager.getDB().getDestinationMetaFieldTypeMap();
            }

            public String save(final String id, final Set<Integer> fields,
                    final Collection<DestinationMetaValue> values, final String revision, final String key)
                    throws Exception {
                return MasterManager.getDB().updateDestinationMetaValues(id, fields, values, revision, key);
            }

            public void refreshContacts() throws Exception {
                MasterManager.getMI().refreshContactsCache();
            }
        });
    }

    DestinationMetadataSaveController(final MessageSource messages, final Backend backend) {
        this.messages = messages;
        this.backend = backend;
    }

    @PostMapping("/transfer/destination/metadata/save")
    public String save(final HttpServletRequest request, final HttpServletResponse response)
            throws ECMWFException, IOException {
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
            final var raw = request.getInputStream().readNBytes(MAX_REQUEST + 1);
            if (raw.length > MAX_REQUEST)
                throw new IllegalArgumentException("Metadata request is too large");
            final var body = JSON.readTree(raw);
            final var idNode = body == null ? null : body.get("destination");
            final var rows = body == null ? null : body.get("values");
            final var fieldIds = body == null ? null : body.get("fieldIds");
            final var revision = body == null ? null : body.get("revision");
            if (idNode == null || !idNode.isTextual() || idNode.asText().isBlank() || rows == null || !rows.isArray()
                    || fieldIds == null || !fieldIds.isArray() || revision == null || !revision.isTextual()
                    || !revision.asText().matches("[0-9a-f]{64}"))
                throw new IllegalArgumentException("Missing destination, metadata fields or values");
            final var id = idNode.asText();
            if (!DestinationSelectionController.canRead(id, request, messages)) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                return null;
            }
            final var destinationType = backend.destinationType(id);
            final var types = backend.types();
            final Map<Integer, DestinationMetaField> visible = new HashMap<>();
            for (final var field : backend.fields()) {
                final var allowed = types.get(field.getId());
                if (field.getActive() && (allowed == null || allowed.isEmpty() || allowed.contains(destinationType)))
                    visible.put(field.getId(), field);
            }
            final Set<Integer> submittedFields = new HashSet<>();
            for (final var fieldId : fieldIds) {
                if (!fieldId.isIntegralNumber() || !fieldId.canConvertToInt() || !submittedFields.add(fieldId.asInt()))
                    throw new IllegalArgumentException("Invalid metadata fields");
            }
            if (!submittedFields.equals(visible.keySet()))
                throw new IllegalArgumentException("Metadata fields changed; reload the page before saving");
            final var result = parseRows(rows, visible, user.getName());
            final var newRevision = backend.save(id, submittedFields, result, revision.asText(),
                    DestinationMetadataController.revisionKey(request.getSession()));
            if (newRevision == null) {
                response.setStatus(HttpServletResponse.SC_CONFLICT);
                response.getWriter()
                        .write("{\"success\":false,\"error\":\"Metadata changed; reload the page before saving\"}");
                return null;
            }
            try {
                backend.refreshContacts();
            } catch (final Exception e) {
                LOG.warn("Unable to refresh contacts after saving destination metadata", e);
            }
            response.getWriter().write(JSON.writeValueAsString(Map.of("success", true, "revision", newRevision)));
        } catch (final JsonProcessingException e) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            response.getWriter().write("{\"success\":false,\"error\":\"Invalid metadata request\"}");
        } catch (final IllegalArgumentException e) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            response.getWriter().write(JSON.writeValueAsString(Map.of("success", false, "error", e.getMessage())));
        } catch (final Exception e) {
            LOG.warn("Unable to save destination metadata", e);
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            response.getWriter().write("{\"success\":false,\"error\":\"Unable to save destination metadata\"}");
        }
        return null;
    }

    private static ArrayList<DestinationMetaValue> parseRows(final JsonNode rows,
            final Map<Integer, DestinationMetaField> visible, final String by) {
        final var result = new ArrayList<DestinationMetaValue>();
        final Map<Integer, Set<Integer>> positions = new HashMap<>();
        for (final var row : rows) {
            final var fieldId = row.path("DMF_ID");
            final var valueNode = row.path("DMV_VALUE");
            final var positionNode = row.path("DMV_POSITION");
            final var notesNode = row.path("DMV_INCLUDE_IN_NOTES");
            if (!row.isObject() || !fieldId.isIntegralNumber() || !fieldId.canConvertToInt() || !valueNode.isTextual()
                    || !positionNode.isIntegralNumber() || !positionNode.canConvertToInt() || !notesNode.isBoolean())
                throw new IllegalArgumentException("Invalid metadata value");
            final var field = visible.get(fieldId.asInt());
            final var position = positionNode.asInt();
            final var value = valueNode.asText();
            // The column is TEXT: 65535 bytes, not characters
            final var bytes = value.getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
            if (field != null && bytes > MAX_VALUE_BYTES)
                throw new IllegalArgumentException("The value of " + (field.getLabel() == null ? field.getName() : field.getLabel()) + " is too long (" + bytes
                        + " bytes, at most " + MAX_VALUE_BYTES + ").");
            if (field == null || position < 0
                    || !positions.computeIfAbsent(fieldId.asInt(), _ -> new HashSet<>()).add(position))
                throw new IllegalArgumentException("Invalid metadata field or position");
            if (field.getMaxOccurs() > 0 && positions.get(fieldId.asInt()).size() > field.getMaxOccurs())
                throw new IllegalArgumentException("Too many metadata values");
            final var item = new DestinationMetaValue();
            item.setFieldId(fieldId.asInt());
            item.setPosition(position);
            item.setValue(field.getEditable() ? value : field.getDefaultValue());
            item.setIncludeInNotes(notesNode.asBoolean() && !"password".equals(field.getType()));
            item.setBy(by);
            result.add(item);
        }
        return result;
    }
}
