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
 */
package ecmwf.ecpds.master.plugin.http.controller.admin;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.Map;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import com.fasterxml.jackson.databind.ObjectMapper;
import ecmwf.common.database.DestinationMetaField;
import ecmwf.ecpds.master.DataBaseInterface;
import ecmwf.ecpds.master.MasterManager;

/** Servlet-independent metadata field definition operations. */
public class MetaFieldsService {
    private static final Logger _log = LogManager
            .getLogger("ecmwf.ecpds.master.plugin.http.controller.admin.MetaFieldsAction");
    private static final ObjectMapper _mapper = new ObjectMapper();
    private static final java.util.Set<String> VALID_TYPES = java.util.Set.of("text", "textarea", "markdown", "url",
            "email", "phone", "password", "contact", "mail-group", "switchboard");
    private final Database database;

    @FunctionalInterface
    public interface Database {
        DataBaseInterface get() throws Exception;
    }

    public interface Request {
        InputStream getInputStream() throws IOException;

        void setAttribute(String name, Object value);
    }

    public interface Response {
        void setContentType(String type);

        PrintWriter getWriter() throws IOException;
    }

    public MetaFieldsService() {
        this(MasterManager::getDB);
    }

    public MetaFieldsService(final Database database) {
        this.database = database;
    }

    public void page(final Request request) {
        // Default: list page
        try {
            final var db = database.get();
            final var fields = new ArrayList<>(db.getAllDestinationMetaFields());
            final var typeMap = db.getDestinationMetaFieldTypeMap();
            final var usedIds = db.getUsedMetaFieldIds();
            final var destTypes = ecmwf.ecpds.master.transfer.DestinationOption.getList();
            request.setAttribute("metaFields", fields);
            request.setAttribute("usedFieldIds", usedIds);
            // Serialize to JSON for safe JS embedding
            request.setAttribute("fieldTypeMapJson", _mapper.writeValueAsString(typeMap));
            request.setAttribute("usedFieldIdsJson", _mapper.writeValueAsString(usedIds));
            // Default values are free text (can contain quotes/newlines, e.g. markdown) - carried to the modal via
            // this JSON map (keyed by field id) rather than as an inline onclick string argument, since the latter
            // is unsafe once HTML-entity-decoded attribute content is re-parsed as JS (see mfOpenEdit()).
            final var defaultValueMap = new java.util.LinkedHashMap<Integer, String>();
            for (final var f : fields) {
                if (f.getDefaultValue() != null) {
                    defaultValueMap.put(f.getId(), f.getDefaultValue());
                }
            }
            request.setAttribute("defaultValueMapJson", _mapper.writeValueAsString(defaultValueMap));
            final var typesForJs = new java.util.ArrayList<java.util.Map<String, Object>>();
            for (final var t : destTypes) {
                final var m = new java.util.LinkedHashMap<String, Object>();
                m.put("id", t.getId());
                m.put("label", t.getLabel());
                typesForJs.add(m);
            }
            request.setAttribute("destTypesJson", _mapper.writeValueAsString(typesForJs));
        } catch (final Exception e) {
            _log.warn("MetaFieldsAction: failed to load fields", e);
            request.setAttribute("metaFields", java.util.Collections.emptyList());
            request.setAttribute("fieldTypeMapJson", "{}");
            request.setAttribute("usedFieldIdsJson", "[]");
            request.setAttribute("destTypesJson", "[]");
            request.setAttribute("defaultValueMapJson", "{}");
            request.setAttribute("loadError", e.getMessage());
        }
    }

    public void execute(final String action, final Request request, final Response response) {
        switch (action) {
        case "save" -> handleSave(request, response);
        case "toggle" -> handleToggle(request, response);
        case "delete" -> handleDelete(request, response);
        case "deleteUnassigned" -> handleDeleteUnassigned(request, response);
        default -> throw new IllegalArgumentException("Unknown action: " + action);
        }
    }

    private void handleSave(final Request request, final Response response) {
        response.setContentType("application/json;charset=UTF-8");
        try {
            final var body = _mapper.readValue(request.getInputStream(), Map.class);

            final var field = new DestinationMetaField();

            // ID: 0 = insert, >0 = update
            final var idVal = body.get("DMF_ID");
            if (idVal != null) {
                final int id = Integer.parseInt(String.valueOf(idVal));
                if (id > 0)
                    field.setId(id);
            }

            final var name = trimOrNull(body.get("DMF_NAME"));
            if (name == null || name.isBlank())
                throw new IllegalArgumentException("Field name is required");
            if (name.length() > 64)
                throw new IllegalArgumentException("Field name too long (max 64)");
            if (!name.matches("[a-zA-Z0-9_\\-]+"))
                throw new IllegalArgumentException(
                        "Name must contain only letters, digits, underscores or hyphens (no spaces)");
            field.setName(name);

            final var label = trimOrNull(body.get("DMF_LABEL"));
            if (label == null || label.isBlank())
                throw new IllegalArgumentException("Label is required");
            if (label.length() > 128)
                throw new IllegalArgumentException("Label too long (max 128)");
            field.setLabel(label);

            final var type = trimOrNull(body.get("DMF_TYPE"));
            if (type == null || !VALID_TYPES.contains(type))
                throw new IllegalArgumentException("Invalid type: " + type);
            field.setType(type);

            final var category = trimOrNull(body.get("DMF_CATEGORY"));
            field.setCategory(category != null && !category.isBlank() ? category : "General");

            final var tooltip = trimOrNull(body.get("DMF_TOOLTIP"));
            field.setTooltip(tooltip);

            final var defaultValue = trimOrNull(body.get("DMF_DEFAULT_VALUE"));
            field.setDefaultValue(defaultValue != null && !defaultValue.isBlank() ? defaultValue : null);

            final var maxOccurs = body.get("DMF_MAX_OCCURS");
            field.setMaxOccurs(maxOccurs != null ? Integer.parseInt(String.valueOf(maxOccurs)) : 1);

            final var position = body.get("DMF_POSITION");
            field.setPosition(position != null ? Integer.parseInt(String.valueOf(position)) : 0);

            final var active = body.get("DMF_ACTIVE");
            field.setActive(active == null || Boolean.parseBoolean(String.valueOf(active))
                    || "1".equals(String.valueOf(active)));

            final var editable = body.get("DMF_EDITABLE");
            field.setEditable(editable == null || Boolean.parseBoolean(String.valueOf(editable))
                    || "1".equals(String.valueOf(editable)));

            final var db = database.get();
            db.saveDestinationMetaField(field);

            // For inserts, DMF_ID may not be reflected back through the proxy (RMI by-value).
            // Resolve the actual ID by looking up by name if needed.
            int savedId;
            try {
                savedId = field.getId();
            } catch (final NullPointerException ignored) {
                savedId = 0;
            }
            if (savedId == 0) {
                for (final var f : db.getAllDestinationMetaFields()) {
                    if (field.getName().equals(f.getName())) {
                        savedId = f.getId();
                        break;
                    }
                }
            }

            // Save type restrictions (DES_TYPEs). Empty list = all types.
            @SuppressWarnings("unchecked")
            final var rawTypes = (java.util.List<Object>) body.get("DES_TYPES");
            final var types = new java.util.HashSet<Integer>();
            if (rawTypes != null) {
                for (final var t : rawTypes) {
                    types.add(Integer.parseInt(String.valueOf(t)));
                }
            }
            if (savedId > 0) {
                db.setDestinationMetaFieldTypes(savedId, types);
            }

            response.getWriter().write("{\"success\":true,\"id\":" + savedId + "}");
        } catch (final Exception e) {
            _log.warn("MetaFieldsAction.handleSave", e);
            final var msg = friendlyDbError(e.getMessage());
            writeError(response, msg);
        }
        return;
    }

    private void handleToggle(final Request request, final Response response) {
        response.setContentType("application/json;charset=UTF-8");
        try {
            final var body = _mapper.readValue(request.getInputStream(), Map.class);
            final int id = Integer.parseInt(String.valueOf(body.get("DMF_ID")));
            final boolean active = Boolean.parseBoolean(String.valueOf(body.get("DMF_ACTIVE")));

            // Load existing (including inactive), flip active, save
            final var fields = database.get().getAllDestinationMetaFields();
            DestinationMetaField target = null;
            for (final var f : fields) {
                if (f.getId() == id) {
                    target = f;
                    break;
                }
            }
            if (target == null)
                throw new IllegalArgumentException("Field not found: " + id);
            target.setActive(active);
            database.get().saveDestinationMetaField(target);
            response.getWriter().write("{\"success\":true}");
        } catch (final Exception e) {
            _log.warn("MetaFieldsAction.handleToggle", e);
            writeError(response, e.getMessage());
        }
        return;
    }

    private void handleDelete(final Request request, final Response response) {
        response.setContentType("application/json;charset=UTF-8");
        try {
            final var body = _mapper.readValue(request.getInputStream(), Map.class);
            final int id = Integer.parseInt(String.valueOf(body.get("DMF_ID")));
            final var db = database.get();
            // Load and delete — CASCADE in DB removes DESTINATION_META_FIELD_TYPE and VALUES rows
            final var fields = db.getAllDestinationMetaFields();
            DestinationMetaField target = null;
            for (final var f : fields) {
                if (f.getId() == id) {
                    target = f;
                    break;
                }
            }
            if (target == null)
                throw new IllegalArgumentException("Field not found: " + id);
            db.deleteDestinationMetaField(target);
            response.getWriter().write("{\"success\":true}");
        } catch (final Exception e) {
            _log.warn("MetaFieldsAction.handleDelete", e);
            writeError(response, e.getMessage());
        }
        return;
    }

    private void handleDeleteUnassigned(final Request request, final Response response) {
        response.setContentType("application/json;charset=UTF-8");
        try {
            final var db = database.get();
            final var usedIds = db.getUsedMetaFieldIds();
            final var fields = db.getAllDestinationMetaFields();
            int deleted = 0;
            int errors = 0;
            for (final var f : fields) {
                if (!usedIds.contains(f.getId())) {
                    try {
                        db.deleteDestinationMetaField(f);
                        deleted++;
                    } catch (final Exception e) {
                        _log.warn("handleDeleteUnassigned: failed to delete field {}", f.getId(), e);
                        errors++;
                    }
                }
            }
            response.getWriter().write("{\"success\":true,\"deleted\":" + deleted + ",\"errors\":" + errors + "}");
        } catch (final Exception e) {
            _log.warn("MetaFieldsAction.handleDeleteUnassigned", e);
            writeError(response, e.getMessage());
        }
        return;
    }

    private static String trimOrNull(final Object v) {
        return v != null ? String.valueOf(v).trim() : null;
    }

    private static String friendlyDbError(final String msg) {
        if (msg == null)
            return "Unknown error";
        if (msg.contains("Duplicate entry") && msg.contains("DMF_NAME_UQ"))
            return "A field with that name already exists. Please choose a unique name.";
        if (msg.contains("Duplicate entry"))
            return "Duplicate entry — a record with those values already exists.";
        if (msg.contains("cannot be null") || msg.contains("Column") && msg.contains("cannot be null"))
            return "A required field is missing.";
        // Strip raw JDBC noise: keep only up to the first '[' or newline
        final int bracket = msg.indexOf("[(conn=");
        if (bracket > 0)
            return msg.substring(0, bracket).trim();
        return msg;
    }

    private static void writeError(final Response response, final String msg) {
        try {
            final var safe = (msg != null ? msg : "error").replace("\"", "'");
            response.getWriter().write("{\"success\":false,\"error\":\"" + safe + "\"}");
        } catch (final Exception ignored) {
        }
    }
}
