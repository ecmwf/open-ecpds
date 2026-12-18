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

package ecmwf.ecpds.master.plugin.http.controller.admin;

import static ecmwf.common.ectrans.ECtransGroups.Module.DESTINATION_SCHEDULER;
import static ecmwf.common.ectrans.ECtransOptions.DESTINATION_SCHEDULER_LIFETIME;
import static ecmwf.common.ectrans.ECtransOptions.DESTINATION_SCHEDULER_STORAGEPOLICY;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import ecmwf.common.database.TransferGroup;
import ecmwf.ecpds.master.DataBaseInterface;
import ecmwf.ecpds.master.MasterManager;
import ecmwf.ecpds.master.plugin.http.dao.Util;
import ecmwf.ecpds.master.plugin.http.home.transfer.DestinationHome;
import ecmwf.ecpds.master.storage.StoragePolicy;
import ecmwf.ecpds.master.transfer.DestinationOption;
import ecmwf.ecpds.master.plugin.http.model.users.User;

/** Servlet-independent storage policy administration. */
public class StoragePoliciesService {
    private static final Logger LOG = LogManager
            .getLogger("ecmwf.ecpds.master.plugin.http.controller.admin.StoragePoliciesAction");
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_.-]{1,32}");

    /** The size of the columns of STORAGE_POLICY written from the form, by field. */
    static final Map<String, Integer> LIMITS = Map.of("name", 32, "mode", 16, "destinations", 1024, "types", 256,
            "groups", 256, "pattern", 512);

    /** The column of each limit, checked against ecpds.sql by a test. */
    static final Map<String, String> COLUMNS = Map.of("name", "SPO_NAME", "mode", "SPO_MODE", "destinations",
            "SPO_DESTINATIONS", "types", "SPO_DESTINATION_TYPES", "groups", "SPO_TRANSFER_GROUPS", "pattern",
            "SPO_FILE_PATTERN");
    private static final long HOUR = 3600L * 1000;
    private static final long DAY = 24 * HOUR;
    private final Database database;
    private final Environment environment;

    @FunctionalInterface
    public interface Database {
        DataBaseInterface get() throws Exception;
    }

    public interface Request {
        String getParameter(String name);

        String[] getParameterValues(String name);

        Object getAttribute(String name);

        void setAttribute(String name, Object value);

        void removeAttribute(String name);
    }

    public interface Environment {
        void pin(User user, long id, long until, String reason) throws Exception;

        String activity(User user) throws Exception;

        Map<String, Map<String, String>> report(User user) throws Exception;

        Map<String, String> state(long id) throws Exception;

        Object destinationOptions() throws Exception;
    }

    public StoragePoliciesService() {
        this(MasterManager::getDB, new Environment() {
            public void pin(final User user, final long id, final long until, final String reason) throws Exception {
                MasterManager.getMI().setStorageFilePin(Util.getECpdsSessionFromObject(user), id, until, reason);
            }

            public String activity(final User user) throws Exception {
                return MasterManager.getMI().getStorageLifecycleActivity(Util.getECpdsSessionFromObject(user));
            }

            public Map<String, Map<String, String>> report(final User user) throws Exception {
                return MasterManager.getMI().getStorageLifecycleReport(Util.getECpdsSessionFromObject(user));
            }

            public Map<String, String> state(final long id) throws Exception {
                return Util.storageLifecycle(id);
            }

            public Object destinationOptions() throws Exception {
                return Util.getDestinationPairList(DestinationHome.findAllNamesAndComments(), List.of());
            }
        });
    }

    public StoragePoliciesService(final Database database, final Environment environment) {
        this.database = database;
        this.environment = environment;
    }

    public void process(final Request request, final User user, final String token, final boolean post) {
        request.setAttribute("spCsrf", token);
        final DataBaseInterface db;
        try {
            db = database.get();
        } catch (final Exception e) {
            request.setAttribute("spError", "Unable to connect to the database: " + e.getMessage());
            return;
        }
        if (post) {
            try {
                final var submitted = request.getParameter("csrf");
                if (submitted == null || submitted.length() > 128 || !MessageDigest
                        .isEqual(token.getBytes(StandardCharsets.UTF_8), submitted.getBytes(StandardCharsets.UTF_8))) {
                    throw new IllegalArgumentException("The form expired or is invalid; reload before saving.");
                }
                if ("pin".equals(param(request, "op")) || "unpin".equals(param(request, "op"))) {
                    final long id = Long.parseLong(param(request, "fileId"));
                    final long until = "unpin".equals(param(request, "op")) ? 0 : param(request, "pinUntil").isEmpty()
                            ? -1
                            : LocalDateTime.parse(param(request, "pinUntil")).toInstant(ZoneOffset.UTC).toEpochMilli();
                    environment.pin(user, id, until, param(request, "pinReason"));
                    request.setAttribute("spSuccess", until == 0 ? "Storage hold removed." : "Storage hold saved.");
                } else {
                    post(db, request, user.getName());
                }
            } catch (final Exception e) {
                LOG.warn("Storage policy administration operation failed", e);
                request.setAttribute("spError", e.getMessage());
            }
        }
        try {
            load(db, request);
        } catch (final Exception e) {
            LOG.warn("Cannot load storage policies", e);
            request.setAttribute("spError",
                    "Unable to load policies; check the storage lifecycle schema: " + e.getMessage());
        }
        try {
            request.setAttribute("spRuntimeActivity", environment.activity(user));
            final var report = new ArrayList<Map<String, String>>();
            for (final var entry : environment.report(user).entrySet()) {
                final var row = new LinkedHashMap<>(entry.getValue());
                row.put("name", entry.getKey());
                row.put("lastScanText", timestamp(row.get("lastScan")));
                row.put("lastAppliedText", timestamp(row.get("lastApplied")));
                report.add(row);
            }
            request.setAttribute("spReport", report);
            if (!param(request, "fileId").isEmpty()) {
                final long id = Long.parseLong(param(request, "fileId"));
                request.setAttribute("storageLifecycle", environment.state(id));
                request.setAttribute("spFileId", String.valueOf(id));
            }
        } catch (final Exception e) {
            LOG.warn("Cannot load storage lifecycle runtime state", e);
            request.setAttribute("spRuntimeError", e.getMessage());
        }
    }

    private static void post(final DataBaseInterface db, final Request request, final String user) throws Exception {
        final var op = param(request, "op");
        switch (op) {
        case "save" -> save(db, request, user);
        case "delete" -> {
            final var name = param(request, "name");
            db.deleteStoragePolicy(name);
            request.setAttribute("spSuccess", "Policy \"" + name + "\" deleted.");
        }
        case "up", "down" -> move(db, param(request, "name"), "up".equals(op));
        case "test" -> test(db, request);
        default -> throw new IllegalArgumentException("Unknown operation");
        }
    }

    private static void save(final DataBaseInterface db, final Request request, final String user) throws Exception {
        final Map<String, String> row = new LinkedHashMap<>();
        final var original = param(request, "original");
        final var name = param(request, "name");
        row.put("name", name);
        row.put("comment", param(request, "comment"));
        row.put("active", request.getParameter("active") != null ? "1" : "0");
        row.put("mode", param(request, "mode"));
        row.put("destinations", param(request, "destinations"));
        row.put("types", String.join(",", values(request, "types")));
        row.put("groups", String.join(",", values(request, "groups")));
        row.put("pattern", param(request, "pattern"));
        row.put("window", String.valueOf(duration(request, "window", 7, DAY)));
        row.put("restart", request.getParameter("restart") != null ? "1" : "0");
        row.put("drop", request.getParameter("drop") != null ? "1" : "0");
        row.put("dropAfter", String.valueOf(duration(request, "dropAfter", 1, HOUR)));
        row.put("minRetention", String.valueOf(duration(request, "minRetention", 0, HOUR)));
        row.put("grace", String.valueOf(duration(request, "grace", 0, HOUR)));
        row.put("lazy", String.valueOf(duration(request, "lazy", 0, HOUR)));
        row.put("high", param(request, "high").isEmpty() ? "0" : param(request, "high"));
        row.put("low", param(request, "low").isEmpty() ? "0" : param(request, "low"));
        request.setAttribute("spEdit", row);
        request.setAttribute("spEditOriginal", original);
        if (!NAME.matcher(name).matches() || StoragePolicy.DEFAULT_NAME.equalsIgnoreCase(name)) {
            throw new IllegalArgumentException(
                    "Invalid name (1 to 32 letters, digits, '.', '_' or '-'; \"default\" is reserved).");
        }
        for (final var limit : LIMITS.entrySet()) {
            final var value = row.get(limit.getKey());
            if (value != null && value.length() > limit.getValue()) {
                throw new IllegalArgumentException("The " + limit.getKey() + " value is too long (" + value.length()
                        + " characters, at most " + limit.getValue() + ").");
            }
        }
        try {
            new StoragePolicy(row);
        } catch (final IllegalArgumentException e) {
            throw new IllegalArgumentException(e.getMessage());
        }
        if (original.isEmpty()) {
            for (final var existing : db.getStoragePolicies()) {
                if (name.equals(existing.get("name"))) {
                    throw new IllegalArgumentException("A policy named \"" + name + "\" already exists.");
                }
            }
            db.insertStoragePolicy(row, user);
        } else if (!db.updateStoragePolicy(row, user)) {
            throw new IllegalArgumentException("Policy \"" + name + "\" does not exist anymore.");
        }
        LOG.info("Storage policy {} saved by {} mode={}", name, user, row.get("mode"));
        request.removeAttribute("spEdit");
        request.removeAttribute("spEditOriginal");
        request.setAttribute("spSuccess", "Policy \"" + name + "\" saved.");
    }

    private static void move(final DataBaseInterface db, final String name, final boolean up) throws Exception {
        final List<String> names = new ArrayList<>();
        for (final var row : db.getStoragePolicies()) {
            names.add(row.get("name"));
        }
        final var index = names.indexOf(name);
        final var target = up ? index - 1 : index + 1;
        if (index >= 0 && target >= 0 && target < names.size()) {
            names.set(index, names.get(target));
            names.set(target, name);
            db.setStoragePolicyOrder(names);
        }
    }

    private static void test(final DataBaseInterface db, final Request request) throws Exception {
        final var destinationName = param(request, "testDestination");
        final var fileName = param(request, "testFile");
        request.setAttribute("spTestDestination", destinationName);
        request.setAttribute("spTestFile", fileName);
        final var destination = db.getDestination(destinationName, false);
        final var setup = DESTINATION_SCHEDULER.getECtransSetup(destination.getData());
        final var subject = new StoragePolicy.Subject(destination.getName(), destination.getType(),
                destination.getTransferGroupName(), fileName.isEmpty() ? null : fileName,
                setup.getString(DESTINATION_SCHEDULER_STORAGEPOLICY));
        final var match = StoragePolicy.select(StoragePolicy.fromRows(db.getStoragePolicies()), subject);
        final var policy = match.policy();
        final var lifetime = setup.getDuration(DESTINATION_SCHEDULER_LIFETIME);
        final var window = Duration.ofMillis(policy.getRequeueWindowMs());
        final var result = new StringBuilder("Policy \"" + policy.getName() + "\" (" + match.reason() + "). Requeue"
                + " window: " + describe(policy.getRequeueWindowMs()) + ".");
        if (lifetime != null && lifetime.isPositive() && lifetime.compareTo(window) < 0) {
            result.append(" The destination lifetime (").append(lifetime)
                    .append(") is shorter than the window: the lifetime wins, a policy never extends the retention.");
        }
        request.setAttribute("spTestResult", result.toString());
    }

    private void load(final DataBaseInterface db, final Request request) throws Exception {
        final var rows = db.getStoragePolicies();
        final List<Map<String, String>> display = new ArrayList<>();
        for (final var row : rows) {
            final Map<String, String> copy = new LinkedHashMap<>(row);
            copy.put("windowText", describe(Long.parseLong(row.get("window"))));
            copy.put("dropAfterText", describe(Long.parseLong(row.get("dropAfter"))));
            final var types = new ArrayList<String>();
            for (final var type : StoragePolicy.splitList(row.get("types"))) {
                types.add(DestinationOption.getLabel(type));
            }
            copy.put("typesText", String.join(", ", types));
            copy.put("typesCount", String.valueOf(types.size()));
            copy.put("destinationsCount", String.valueOf(StoragePolicy.splitList(row.get("destinations")).size()));
            copy.put("groupsCount", String.valueOf(StoragePolicy.splitList(row.get("groups")).size()));
            display.add(copy);
        }
        request.setAttribute("spList", display);
        // Map.entry() values are not public classes, which EL cannot read: copy them into plain maps
        final var typeList = new ArrayList<Map<String, String>>();
        for (final var type : DestinationOption.getTypes(false)) {
            typeList.add(Map.of("key", String.valueOf(type.getKey()), "value", type.getValue()));
        }
        request.setAttribute("spTypes", typeList);
        final var groups = new ArrayList<String>();
        for (final TransferGroup group : db.getTransferGroupArray()) {
            groups.add(group.getName());
        }
        request.setAttribute("spGroups", groups);
        request.setAttribute("spDestinationOptions", environment.destinationOptions());
        final var edit = param(request, "edit");
        if (request.getAttribute("spEdit") == null) {
            if (!edit.isEmpty()) {
                for (final var row : rows) {
                    if (edit.equals(row.get("name"))) {
                        request.setAttribute("spEdit", row);
                        request.setAttribute("spEditOriginal", edit);
                    }
                }
            } else if (request.getParameter("new") != null) {
                request.setAttribute("spEdit",
                        Map.of("name", "", "active", "1", "mode", "DRY_RUN", "window",
                                String.valueOf(StoragePolicy.DEFAULT_REQUEUE_WINDOW_MS), "dropAfter",
                                String.valueOf(StoragePolicy.DEFAULT_DROP_REPLICAS_AFTER_MS)));
                request.setAttribute("spEditOriginal", "");
            }
        }
        final var editRow = (Map<?, ?>) request.getAttribute("spEdit");
        if (editRow != null) {
            final var window = Long.parseLong(String.valueOf(editRow.get("window")));
            final var dropAfter = Long.parseLong(String.valueOf(editRow.get("dropAfter")));
            request.setAttribute("spWindowValue", window % DAY == 0 ? window / DAY : window / HOUR);
            request.setAttribute("spWindowUnit", window % DAY == 0 ? "days" : "hours");
            request.setAttribute("spDropAfterValue", dropAfter % DAY == 0 ? dropAfter / DAY : dropAfter / HOUR);
            request.setAttribute("spDropAfterUnit", dropAfter % DAY == 0 ? "days" : "hours");
            request.setAttribute("spEditTypes", StoragePolicy.splitList((String) editRow.get("types")));
            request.setAttribute("spEditGroups", StoragePolicy.splitList((String) editRow.get("groups")));
            for (final var field : List.of("minRetention", "grace", "lazy")) {
                final var millis = Long
                        .parseLong(String.valueOf(editRow.containsKey(field) ? editRow.get(field) : "0"));
                request.setAttribute("sp" + field + "Hours", millis / HOUR);
            }
        }
    }

    private static String describe(final long millis) {
        if (millis % DAY == 0) {
            return millis / DAY + (millis == DAY ? " day" : " days");
        }
        if (millis % HOUR == 0) {
            return millis / HOUR + (millis == HOUR ? " hour" : " hours");
        }
        return millis / 60000 + " minutes";
    }

    private static long duration(final Request request, final String name, final long defaultValue,
            final long defaultUnit) {
        final var text = param(request, name);
        final long amount;
        try {
            amount = text.isEmpty() ? defaultValue : Long.parseLong(text);
        } catch (final NumberFormatException e) {
            throw new IllegalArgumentException("Invalid number: " + text);
        }
        if (amount < 0) {
            throw new IllegalArgumentException("Durations cannot be negative.");
        }
        final var unitText = param(request, name + "Unit");
        final var unit = unitText.isEmpty() ? defaultUnit : "hours".equals(unitText) ? HOUR : DAY;
        try {
            return Math.multiplyExact(amount, unit);
        } catch (final ArithmeticException e) {
            throw new IllegalArgumentException("Duration is too large: " + name);
        }
    }

    private static String timestamp(final String value) {
        return value == null || "0".equals(value) ? "Not yet"
                : java.time.Instant.ofEpochMilli(Long.parseLong(value)).toString();
    }

    private static String param(final Request request, final String name) {
        final var value = request.getParameter(name);
        return value == null ? "" : value.trim();
    }

    private static List<String> values(final Request request, final String name) {
        final var values = request.getParameterValues(name);
        return values == null ? List.of() : List.of(values);
    }
}
