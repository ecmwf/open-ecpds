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
package ecmwf.ecpds.master;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import ecmwf.common.database.ECpdsBase;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.logs.Severity;
import io.opentelemetry.api.trace.SpanContext;
import io.opentelemetry.api.trace.TraceFlags;
import io.opentelemetry.api.trace.TraceState;
import io.opentelemetry.context.Context;
import io.opentelemetry.sdk.common.CompletableResultCode;
import io.opentelemetry.sdk.common.InstrumentationScopeInfo;
import io.opentelemetry.sdk.logs.LogRecordProcessor;
import io.opentelemetry.sdk.logs.ReadWriteLogRecord;
import io.opentelemetry.sdk.logs.data.Body;
import io.opentelemetry.sdk.logs.data.LogRecordData;
import io.opentelemetry.sdk.logs.export.LogRecordExporter;
import io.opentelemetry.sdk.resources.Resource;

/**
 * Bounded asynchronous database admission followed by acknowledgement-based export. One active worker is required per
 * journal owner. New telemetry is dropped under pressure; existing records are never expired.
 */
final class OperationalEventJournal implements LogRecordProcessor {
    static final long DEFAULT_MAX_PENDING_EVENTS = 50000;
    static final long DEFAULT_MAX_PAYLOAD_BYTES = 128L * 1024 * 1024;
    static final long DEFAULT_MAX_MEMORY_EVENTS = 4096;
    static final long DEFAULT_MAX_MEMORY_BYTES = 16L * 1024 * 1024;
    static final long DEFAULT_MAX_EVENT_BYTES = 64L * 1024;
    static final long DATABASE_MAX_EVENT_BYTES = 16L * 1024 * 1024 - 1;
    private static final Logger LOG = LogManager.getLogger(OperationalEventJournal.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final AttributeKey<String> EVENT_ID = AttributeKey.stringKey("ecpds.event.id");

    interface Store {
        void append(String id, String payload) throws SQLException, IOException;

        Map<String, String> pending(int limit) throws SQLException, IOException;

        void acknowledge(String id) throws SQLException, IOException;

        long discard() throws SQLException, IOException;

        ECpdsBase.OperationalEventAdmissionStatistics statistics(int limit) throws SQLException, IOException;
    }

    static Store database(final ECpdsBase database, final String owner) {
        return new Store() {
            @Override
            public void append(final String id, final String payload) throws SQLException, IOException {
                database.insertOperationalEvent(owner, id, payload);
            }

            @Override
            public Map<String, String> pending(final int limit) throws SQLException, IOException {
                return database.getOperationalEvents(owner, limit);
            }

            @Override
            public void acknowledge(final String id) throws SQLException, IOException {
                database.deleteOperationalEvent(owner, id);
            }

            @Override
            public long discard() throws SQLException, IOException {
                return database.discardOperationalEvents(owner);
            }

            @Override
            public ECpdsBase.OperationalEventAdmissionStatistics statistics(final int limit)
                    throws SQLException, IOException {
                return database.getOperationalEventAdmissionStatistics(owner, limit);
            }
        };
    }

    private final Store store;
    private final LogRecordExporter exporter;
    private final LogRecordProcessor fallback;
    private final ScheduledExecutorService worker;
    private final AtomicBoolean stopped = new AtomicBoolean();
    private final AtomicLong lastPersistenceError = new AtomicLong();
    private final AtomicLong lastExportError = new AtomicLong();
    private List<String> inFlightIds;
    private CompletableResultCode inFlight;
    private long retryAfter;
    private final Object healthLock = new Object();
    private long totalPersistenceFailures;
    private long acknowledgedPersistenceFailures;
    private long lastPersistenceFailureAt;
    private long lastPersistedAt;
    private boolean persistenceDegraded;
    private boolean deliveryDegraded;
    private volatile boolean deliveryPaused;
    private boolean collectionPaused;
    private String deliveryFailureStage = "";
    private long lastDeliveryFailureAt;
    private long lastExportAt;
    private long inFlightCount;
    private boolean exportAcknowledged;
    private final long maxEvents;
    private final long maxPayloadBytes;
    private final Object admissionLock = new Object();
    private final ArrayDeque<Admission> admissions = new ArrayDeque<>();
    private final long maxMemoryEvents;
    private final long maxMemoryBytes;
    private final long maxEventBytes;
    private long memoryBytes;
    private final AtomicLong droppedEvents = new AtomicLong();
    private final AtomicLong lastDropReport = new AtomicLong();
    private long acknowledgedDroppedEvents;
    private volatile String lastDropReason = "";
    private final Object dropLock = new Object();
    private final Map<String, Long> droppedByReason = new java.util.LinkedHashMap<>();
    private Long lastRejectedBytes;
    private long lastRejectedAt;
    private boolean capacityKnown;
    private long pendingEvents;
    private long pendingBytes;
    private long nextStatistics;
    private volatile QueueSnapshot queue = new QueueSnapshot(null, null, null, 0,
            "Waiting for background queue statistics.");
    private Map<String, Integer> inFlightBytes;

    private record Admission(String id, String payload, int bytes) {
    }

    private record QueueSnapshot(Long count, Long bytes, Long oldest, long observed, String error) {
    }

    OperationalEventJournalStatus status(final String owner, final boolean collectionPaused,
            final long warningPendingCount, final long criticalPendingCount, final long warningOldestAgeMillis,
            final long criticalOldestAgeMillis) {
        final OperationalEventJournalStatus.AdmissionDiagnostics admission;
        final long dropped;
        final long acknowledgedDrops;
        synchronized (admissionLock) {
            synchronized (dropLock) {
                admission = new OperationalEventJournalStatus.AdmissionDiagnostics(admissions.size(), memoryBytes,
                        maxMemoryEvents, maxMemoryBytes, maxEventBytes, lastRejectedBytes, lastRejectedAt,
                        Map.copyOf(droppedByReason));
                dropped = droppedEvents.get();
                acknowledgedDrops = acknowledgedDroppedEvents;
            }
        }
        synchronized (healthLock) {
            final var snapshot = queue;
            return new OperationalEventJournalStatus(true, owner, stopped.get(), persistenceDegraded,
                    totalPersistenceFailures, lastPersistenceFailureAt, lastPersistedAt, deliveryDegraded,
                    deliveryFailureStage, lastDeliveryFailureAt, lastExportAt, inFlightCount, snapshot.count,
                    snapshot.oldest, snapshot.observed == 0 ? System.currentTimeMillis() : snapshot.observed,
                    snapshot.error, collectionPaused, deliveryPaused, warningPendingCount, criticalPendingCount,
                    warningOldestAgeMillis, criticalOldestAgeMillis, dropped, lastDropReason, maxEvents,
                    maxPayloadBytes, snapshot.bytes, admission, acknowledgedDrops, acknowledgedPersistenceFailures);
        }
    }

    synchronized void setDeliveryPaused(final boolean paused) {
        if (stopped.get()) {
            throw new IllegalStateException("Operational event journal worker is stopped");
        }
        deliveryPaused = paused;
    }

    synchronized void setCollectionPaused(final boolean paused) {
        synchronized (admissionLock) {
            collectionPaused = paused;
        }
    }

    synchronized long discardPending() throws SQLException, IOException {
        if (stopped.get() || !collectionPaused || !deliveryPaused) {
            throw new IllegalStateException("Pause both collection and delivery before discarding pending events.");
        }
        if (inFlight != null && !inFlight.isDone()) {
            throw new IllegalStateException("An export is still in flight. Wait for it to finish before discarding.");
        }
        final long deleted;
        try {
            deleted = store.discard();
        } catch (final SQLException | IOException | RuntimeException e) {
            capacityKnown = false;
            nextStatistics = 0;
            queue = new QueueSnapshot(null, null, null, System.currentTimeMillis(),
                    "Discard could not be confirmed; refresh queue statistics before trying again.");
            throw e;
        }
        final long memoryCount;
        synchronized (admissionLock) {
            memoryCount = admissions.size();
            admissions.clear();
            memoryBytes = 0;
        }
        inFlight = null;
        inFlightIds = null;
        inFlightBytes = null;
        retryAfter = 0;
        pendingEvents = 0;
        pendingBytes = 0;
        capacityKnown = true;
        nextStatistics = 0;
        queue = new QueueSnapshot(0L, 0L, null, System.currentTimeMillis(), null);
        synchronized (dropLock) {
            acknowledgedDroppedEvents = droppedEvents.get();
            lastDropReport.set(0);
        }
        synchronized (healthLock) {
            inFlightCount = 0;
            deliveryDegraded = false;
            deliveryFailureStage = "";
            exportAcknowledged = false;
            acknowledgedPersistenceFailures = totalPersistenceFailures;
        }
        return deleted + memoryCount;
    }

    boolean isStopped() {
        return stopped.get();
    }

    OperationalEventJournal(final Store store, final LogRecordExporter exporter, final LogRecordProcessor fallback,
            final boolean startWorker) {
        this(store, exporter, fallback, startWorker, DEFAULT_MAX_PENDING_EVENTS, DEFAULT_MAX_PAYLOAD_BYTES);
    }

    OperationalEventJournal(final Store store, final LogRecordExporter exporter, final LogRecordProcessor fallback,
            final boolean startWorker, final long maxEvents, final long maxPayloadBytes) {
        this(store, exporter, fallback, startWorker, maxEvents, maxPayloadBytes, DEFAULT_MAX_MEMORY_EVENTS,
                DEFAULT_MAX_MEMORY_BYTES);
    }

    OperationalEventJournal(final Store store, final LogRecordExporter exporter, final LogRecordProcessor fallback,
            final boolean startWorker, final long maxEvents, final long maxPayloadBytes, final long maxMemoryEvents,
            final long maxMemoryBytes) {
        this(store, exporter, fallback, startWorker, maxEvents, maxPayloadBytes, maxMemoryEvents, maxMemoryBytes,
                DEFAULT_MAX_EVENT_BYTES);
    }

    OperationalEventJournal(final Store store, final LogRecordExporter exporter, final LogRecordProcessor fallback,
            final boolean startWorker, final long maxEvents, final long maxPayloadBytes, final long maxMemoryEvents,
            final long maxMemoryBytes, final long maxEventBytes) {
        if (maxEvents <= 0 || maxEvents >= Integer.MAX_VALUE || maxPayloadBytes <= 0 || maxMemoryEvents <= 0
                || maxMemoryEvents >= Integer.MAX_VALUE || maxMemoryBytes <= 0 || maxEventBytes <= 0
                || maxEventBytes > DATABASE_MAX_EVENT_BYTES) {
            throw new IllegalArgumentException("Invalid journal admission limits");
        }
        this.store = store;
        this.exporter = exporter;
        this.fallback = fallback;
        this.maxEvents = maxEvents;
        this.maxPayloadBytes = maxPayloadBytes;
        this.maxMemoryEvents = maxMemoryEvents;
        this.maxMemoryBytes = maxMemoryBytes;
        this.maxEventBytes = Math.min(maxEventBytes, Math.min(maxMemoryBytes, maxPayloadBytes));
        worker = Executors.newSingleThreadScheduledExecutor(task -> {
            final var thread = new Thread(task, "OperationalEventJournal");
            thread.setDaemon(true);
            return thread;
        });
        if (startWorker) {
            worker.scheduleWithFixedDelay(this::tick, 0, 1, TimeUnit.SECONDS);
        }
    }

    @Override
    public void onEmit(final Context context, final ReadWriteLogRecord record) {
        final var existingId = record.getAttribute(EVENT_ID);
        final var id = existingId != null ? existingId : UUID.randomUUID().toString();
        record.setAttribute(EVENT_ID, id);
        try {
            enqueue(id, encode(record.toLogRecordData()));
        } catch (final IOException | RuntimeException e) {
            drop("Event serialization failed");
        }
    }

    void enqueue(final String id, final String payload) {
        final var bytes = payload.getBytes(StandardCharsets.UTF_8).length;
        synchronized (admissionLock) {
            if (collectionPaused) {
                return;
            } else if (stopped.get()) {
                drop("Journal stopped", (long) bytes);
            } else if (bytes > maxEventBytes) {
                drop("Single event exceeds serialized byte limit", (long) bytes);
            } else if (admissions.size() >= maxMemoryEvents) {
                drop("Memory event count limit reached", (long) bytes);
            } else if (bytes > maxMemoryBytes - memoryBytes) {
                drop("Memory byte capacity exhausted", (long) bytes);
            } else {
                admissions.addLast(new Admission(id, payload, bytes));
                memoryBytes += bytes;
            }
        }
    }

    private void drop(final String reason) {
        drop(reason, null);
    }

    private void drop(final String reason, final Long bytes) {
        synchronized (dropLock) {
            lastDropReason = reason;
            lastRejectedBytes = bytes;
            lastRejectedAt = System.currentTimeMillis();
            droppedByReason.merge(reason, 1L, Long::sum);
            droppedEvents.incrementAndGet();
        }
    }

    /** All database I/O and capacity accounting run on this one background worker. */
    synchronized void tick() {
        if (stopped.get())
            return;
        if (nextStatistics == 0 || System.nanoTime() - nextStatistics >= 0) {
            nextStatistics = System.nanoTime() + TimeUnit.MINUTES.toNanos(1);
            try {
                final var statistics = store.statistics((int) maxEvents + 1);
                pendingEvents = statistics.pendingCount();
                pendingBytes = statistics.payloadBytes();
                capacityKnown = pendingEvents <= maxEvents;
                queue = new QueueSnapshot(capacityKnown ? pendingEvents : null, capacityKnown ? pendingBytes : null,
                        capacityKnown ? statistics.oldestAdmissionAt() : null, System.currentTimeMillis(),
                        capacityKnown ? null
                                : "Existing backlog exceeds the row limit; new telemetry is dropped while it drains.");
            } catch (final SQLException | IOException | RuntimeException e) {
                capacityKnown = false;
                queue = new QueueSnapshot(null, null, null, System.currentTimeMillis(),
                        "Unable to read background queue statistics; new telemetry is dropped.");
                if (shouldReport(lastPersistenceError))
                    LOG.warn("Cannot retrieve operational event journal queue statistics", e);
            }
        }
        for (var i = 0; i < 256; i++) {
            if (stopped.get())
                break;
            final Admission admission;
            synchronized (admissionLock) {
                admission = admissions.pollFirst();
                if (admission == null)
                    break;
                memoryBytes -= admission.bytes;
            }
            if (!capacityKnown || pendingEvents >= maxEvents || admission.bytes > maxPayloadBytes - pendingBytes) {
                drop(!capacityKnown ? "Database capacity unavailable" : pendingEvents >= maxEvents
                        ? "Database event count limit reached" : "Database byte capacity exhausted",
                        (long) admission.bytes);
                continue;
            }
            try {
                store.append(admission.id, admission.payload);
                pendingEvents++;
                pendingBytes += admission.bytes;
                synchronized (healthLock) {
                    lastPersistedAt = System.currentTimeMillis();
                    persistenceDegraded = false;
                }
            } catch (final SQLException | IOException | RuntimeException e) {
                capacityKnown = false; // The database may have committed despite a lost response.
                queue = new QueueSnapshot(null, null, null, System.currentTimeMillis(),
                        "Persistence failed; new telemetry is dropped until capacity is rechecked.");
                drop("Database admission failed", (long) admission.bytes);
                synchronized (healthLock) {
                    totalPersistenceFailures++;
                    lastPersistenceFailureAt = System.currentTimeMillis();
                    persistenceDegraded = true;
                }
                if (shouldReport(lastPersistenceError))
                    LOG.error("DATABASE EVENT JOURNAL UNAVAILABLE: new telemetry dropped", e);
            }
        }
        deliver();
        final long dropped;
        final boolean unacknowledgedDrops;
        final String dropReason;
        synchronized (dropLock) {
            dropped = droppedEvents.get();
            unacknowledgedDrops = dropped > acknowledgedDroppedEvents;
            dropReason = lastDropReason;
        }
        if (unacknowledgedDrops && shouldReport(lastDropReport)) {
            LOG.warn(
                    "TELEMETRY DROPPED: {} events since startup; last reason: {}. Transfers and Splunk output continue.",
                    dropped, dropReason);
        }
    }

    /** Package-private for deterministic recovery tests; production uses one scheduled worker. */
    synchronized void deliver() {
        if (stopped.get() || deliveryPaused) {
            return;
        }
        if (retryAfter != 0 && System.nanoTime() - retryAfter < 0) {
            return;
        }
        var stage = "Database read";
        try {
            if (inFlight != null) {
                if (!inFlight.isDone()) {
                    return;
                }
                if (inFlight.isSuccess()) {
                    synchronized (healthLock) {
                        if (!exportAcknowledged) {
                            lastExportAt = System.currentTimeMillis();
                            exportAcknowledged = true;
                        }
                    }
                    stage = "Database deletion";
                    for (final var id : inFlightIds) {
                        store.acknowledge(id);
                        if (capacityKnown) {
                            pendingEvents--;
                            pendingBytes -= inFlightBytes.get(id);
                        }
                    }
                } else {
                    deliveryFailed("OTLP export");
                    if (shouldReport(lastExportError)) {
                        LOG.warn(
                                "OpenTelemetry journal export failed: {} records retained for retry; "
                                        + "check endpoint availability, authentication and SDK diagnostics",
                                inFlightIds.size());
                    }
                    inFlight = null;
                    inFlightIds = null;
                    synchronized (healthLock) {
                        inFlightCount = 0;
                    }
                    retryAfter = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                    return;
                }
                inFlight = null;
                inFlightIds = null;
                synchronized (healthLock) {
                    inFlightCount = 0;
                }
            }
            stage = "Database read";
            final var pending = store.pending(256);
            synchronized (healthLock) {
                deliveryDegraded = false;
            }
            if (pending.isEmpty()) {
                return;
            }
            final var records = new ArrayList<LogRecordData>(pending.size());
            stage = "Record decoding";
            for (final var entry : pending.entrySet()) {
                try {
                    records.add(decode(entry.getValue()));
                } catch (final IOException | RuntimeException e) {
                    throw new IOException(
                            "Cannot decode journal event " + entry.getKey() + "; retained for operator investigation",
                            e);
                }
            }
            inFlightIds = List.copyOf(pending.keySet());
            inFlightBytes = new java.util.HashMap<>();
            pending.forEach((id, payload) -> inFlightBytes.put(id, payload.getBytes(StandardCharsets.UTF_8).length));
            if (stopped.get()) {
                return;
            }
            stage = "OTLP export";
            synchronized (healthLock) {
                inFlightCount = inFlightIds.size();
                exportAcknowledged = false;
            }
            inFlight = exporter.export(records);
        } catch (final SQLException | IOException | RuntimeException e) {
            if ("Database deletion".equals(stage)) {
                capacityKnown = false;
                inFlight = null;
                inFlightIds = null;
                queue = new QueueSnapshot(null, null, null, System.currentTimeMillis(),
                        "Database deletion failed; admission awaits capacity recheck.");
            }
            deliveryFailed(stage);
            if (inFlight == null) {
                synchronized (healthLock) {
                    inFlightCount = 0;
                }
            }
            retryAfter = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            if (shouldReport(lastExportError)) {
                LOG.error("Operational event journal delivery failed; unacknowledged records retained", e);
            }
        }
    }

    private void deliveryFailed(final String stage) {
        synchronized (healthLock) {
            deliveryDegraded = true;
            deliveryFailureStage = stage;
            lastDeliveryFailureAt = System.currentTimeMillis();
        }
    }

    private static boolean shouldReport(final AtomicLong lastReport) {
        final var now = System.nanoTime();
        final var previous = lastReport.get();
        return (previous == 0 || now - previous >= TimeUnit.MINUTES.toNanos(1))
                && lastReport.compareAndSet(previous, now);
    }

    @Override
    public CompletableResultCode forceFlush() {
        // A forced flush never blocks operational threads on the database.
        return CompletableResultCode.ofSuccess();
    }

    @Override
    public CompletableResultCode shutdown() {
        stopped.set(true);
        worker.shutdownNow();
        synchronized (admissionLock) {
            final var lost = admissions.size();
            admissions.clear();
            memoryBytes = 0;
            if (lost > 0) {
                synchronized (dropLock) {
                    lastDropReason = "Journal shutdown";
                    lastRejectedBytes = null;
                    lastRejectedAt = System.currentTimeMillis();
                    droppedByReason.merge(lastDropReason, (long) lost, Long::sum);
                    droppedEvents.addAndGet(lost);
                }
                LOG.warn("Event journal shutdown: {} memory-queued events dropped; persisted events retained", lost);
            }
        }
        // The original SDK processor owns the exporter; it receives no fallback admissions.
        return fallback.shutdown();
    }

    static String encode(final LogRecordData record) throws IOException {
        final var node = JSON.createObjectNode();
        node.put("version", 1);
        node.put("timestamp", record.getTimestampEpochNanos());
        node.put("observed", record.getObservedTimestampEpochNanos());
        node.put("event", record.getEventName());
        node.put("body", record.getBodyValue().asString());
        node.put("severity", record.getSeverity().name());
        node.put("severityText", record.getSeverityText());
        node.put("totalAttributes", record.getTotalAttributeCount());
        node.set("attributes", encodeAttributes(record.getAttributes()));
        node.set("resource", encodeAttributes(record.getResource().getAttributes()));
        node.put("resourceSchema", record.getResource().getSchemaUrl());
        final var scope = record.getInstrumentationScopeInfo();
        node.put("scope", scope.getName());
        node.put("scopeVersion", scope.getVersion());
        node.put("scopeSchema", scope.getSchemaUrl());
        node.set("scopeAttributes", encodeAttributes(scope.getAttributes()));
        final var span = record.getSpanContext();
        node.put("trace", span.getTraceId());
        node.put("span", span.getSpanId());
        node.put("flags", span.getTraceFlags().asByte());
        final var state = node.putObject("traceState");
        span.getTraceState().forEach(state::put);
        return JSON.writeValueAsString(node);
    }

    private static ObjectNode encodeAttributes(final Attributes attributes) {
        final var node = JSON.createObjectNode();
        attributes.forEach((key, value) -> {
            final var attribute = node.putObject(key.getKey());
            attribute.put("type", key.getType().name());
            attribute.set("value", JSON.valueToTree(value));
        });
        return node;
    }

    private static Attributes decodeAttributes(final JsonNode node) throws IOException {
        final var attributes = Attributes.builder();
        for (final var entry : node.properties()) {
            final var name = entry.getKey();
            final var value = entry.getValue().required("value");
            switch (entry.getValue().required("type").asText()) {
            case "STRING" -> attributes.put(name, value.asText());
            case "BOOLEAN" -> attributes.put(name, value.booleanValue());
            case "LONG" -> attributes.put(name, value.longValue());
            case "DOUBLE" -> attributes.put(name, Double.parseDouble(value.asText()));
            case "STRING_ARRAY" -> attributes.put(AttributeKey.stringArrayKey(name),
                    Arrays.asList(JSON.treeToValue(value, String[].class)));
            case "BOOLEAN_ARRAY" -> attributes.put(AttributeKey.booleanArrayKey(name),
                    Arrays.asList(JSON.treeToValue(value, Boolean[].class)));
            case "LONG_ARRAY" -> attributes.put(AttributeKey.longArrayKey(name),
                    Arrays.asList(JSON.treeToValue(value, Long[].class)));
            case "DOUBLE_ARRAY" -> attributes.put(AttributeKey.doubleArrayKey(name),
                    Arrays.asList(JSON.treeToValue(value, Double[].class)));
            default -> throw new IOException("Unsupported journal attribute type");
            }
        }
        return attributes.build();
    }

    static LogRecordData decode(final String payload) throws IOException {
        final var node = JSON.readTree(payload);
        if (node.required("version").intValue() != 1) {
            throw new IOException("Unsupported operational event journal version");
        }
        final var attributes = decodeAttributes(node.required("attributes"));
        final var resource = Resource.create(decodeAttributes(node.required("resource")),
                nullableText(node, "resourceSchema"));
        final var scope = InstrumentationScopeInfo.builder(node.required("scope").asText())
                .setVersion(nullableText(node, "scopeVersion")).setSchemaUrl(nullableText(node, "scopeSchema"))
                .setAttributes(decodeAttributes(node.required("scopeAttributes"))).build();
        final var state = TraceState.builder();
        node.required("traceState").properties().forEach(entry -> state.put(entry.getKey(), entry.getValue().asText()));
        final var span = SpanContext.create(node.required("trace").asText(), node.required("span").asText(),
                TraceFlags.fromByte((byte) node.required("flags").intValue()), state.build());
        return new LogRecordData() {
            @Override
            public Resource getResource() {
                return resource;
            }

            @Override
            public InstrumentationScopeInfo getInstrumentationScopeInfo() {
                return scope;
            }

            @Override
            public long getTimestampEpochNanos() {
                return node.required("timestamp").longValue();
            }

            @Override
            public long getObservedTimestampEpochNanos() {
                return node.required("observed").longValue();
            }

            @Override
            public SpanContext getSpanContext() {
                return span;
            }

            @Override
            public Severity getSeverity() {
                return Severity.valueOf(node.required("severity").asText());
            }

            @Override
            public String getSeverityText() {
                return nullableText(node, "severityText");
            }

            @Override
            public Body getBody() {
                return Body.string(node.required("body").asText());
            }

            @Override
            public Attributes getAttributes() {
                return attributes;
            }

            @Override
            public int getTotalAttributeCount() {
                return node.required("totalAttributes").intValue();
            }

            @Override
            public String getEventName() {
                return node.required("event").asText();
            }
        };
    }

    private static String nullableText(final JsonNode node, final String name) {
        final var value = node.required(name);
        return value.isNull() ? null : value.asText();
    }
}
