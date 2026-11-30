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
package ecmwf.ecpds.master.plugin.http.services.monitoring;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import ecmwf.common.database.SystemMessage;
import ecmwf.ecpds.master.DataBaseInterface;
import ecmwf.ecpds.master.MasterManager;

/** Servlet-independent administration of system messages. */
public class SystemMessagesService {
    private static final Logger LOG = LogManager.getLogger(SystemMessagesService.class);
    private static final int MAX_MESSAGE_LENGTH = 2000;
    private static final Set<String> LEVELS = Set.of(SystemMessage.LEVEL_INFO, SystemMessage.LEVEL_WARNING,
            SystemMessage.LEVEL_DANGER);
    private final Database database;

    @FunctionalInterface
    public interface Database {
        DataBaseInterface get() throws Exception;
    }

    public SystemMessagesService() {
        this(MasterManager::getDB);
    }

    public SystemMessagesService(final Database database) {
        this.database = database;
    }

    public Map<String, Object> page() {
        final Map<String, Object> result = new LinkedHashMap<>();
        try {
            final var messages = new ArrayList<>(database.get().getSystemMessages());
            messages.sort(Comparator.comparingLong(SystemMessage::getCreatedAt).reversed());
            result.put("systemMessages", messages);
            result.put("systemMessagesNow", System.currentTimeMillis());
        } catch (final Exception e) {
            LOG.warn("Failed to load system messages", e);
            result.put("systemMessages", List.of());
            result.put("smError", "Unable to load system messages: " + e.getMessage());
        }
        return result;
    }

    public Map<String, Object> execute(final String action, final Map<String, Object> body, final String user)
            throws Exception {
        switch (action) {
        case "save" -> save(body, user);
        case "delete" -> {
            final var id = body.get("id");
            if (id == null)
                throw new IllegalArgumentException("Message id is required");
            database.get().deleteSystemMessage(Long.parseLong(String.valueOf(id)));
        }
        case "preview" -> {
            final var message = body.get("message") != null ? String.valueOf(body.get("message")) : "";
            if (message.length() > MAX_MESSAGE_LENGTH)
                throw new IllegalArgumentException("Message text too long (max " + MAX_MESSAGE_LENGTH + ")");
            final var entity = new SystemMessage();
            entity.setMessage(message);
            entity.setMarkdown(Boolean.TRUE.equals(body.get("markdown")));
            final var start = body.get("startTime");
            final var end = body.get("endTime");
            final String timeframe;
            if (start != null && end != null) {
                entity.setStartTime(toLong(start, "Start time"));
                entity.setEndTime(toLong(end, "End time"));
                timeframe = entity.getFormattedTimeframe();
            } else {
                timeframe = "Choose Start and End to preview the service window.";
            }
            return Map.of("success", true, "html", entity.getRenderedMessage(), "timeframe", timeframe);
        }
        default -> throw new IllegalArgumentException("Unknown action: " + action);
        }
        return Map.of("success", true);
    }

    private void save(final Map<String, Object> body, final String user) throws Exception {
        final var message = body.get("message") != null ? String.valueOf(body.get("message")).trim() : "";
        if (message.isBlank())
            throw new IllegalArgumentException("Message text is required");
        if (message.length() > MAX_MESSAGE_LENGTH)
            throw new IllegalArgumentException("Message text too long (max " + MAX_MESSAGE_LENGTH + ")");
        final var level = body.get("level") != null ? String.valueOf(body.get("level")).trim()
                : SystemMessage.LEVEL_WARNING;
        if (!LEVELS.contains(level))
            throw new IllegalArgumentException("Invalid level: " + level);
        final var startTime = toLong(body.get("startTime"), "Start time");
        final var endTime = toLong(body.get("endTime"), "End time");
        if (endTime <= startTime)
            throw new IllegalArgumentException("End time must be after start time");
        final var idRaw = body.get("id");
        final var id = idRaw != null ? Long.parseLong(String.valueOf(idRaw)) : 0L;
        final var db = database.get();
        final var entity = new SystemMessage();
        if (id > 0)
            entity.setId(id);
        entity.setMessage(message);
        entity.setMarkdown(Boolean.TRUE.equals(body.get("markdown")));
        entity.setLevel(level);
        entity.setStartTime(startTime);
        entity.setEndTime(endTime);
        entity.setCreatedBy(user);
        entity.setCreatedAt(id > 0 ? findCreatedAt(db, id) : System.currentTimeMillis());
        db.saveSystemMessage(entity);
    }

    private static long findCreatedAt(final DataBaseInterface db, final long id) {
        try {
            for (final var message : db.getSystemMessages()) {
                if (message.getId() == id)
                    return message.getCreatedAt();
            }
        } catch (final Exception ignored) {
        }
        return System.currentTimeMillis();
    }

    private static long toLong(final Object value, final String label) {
        if (value == null)
            throw new IllegalArgumentException(label + " is required");
        try {
            return Long.parseLong(String.valueOf(value));
        } catch (final NumberFormatException e) {
            throw new IllegalArgumentException(label + " is invalid");
        }
    }
}
