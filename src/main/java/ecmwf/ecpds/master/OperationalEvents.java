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

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import org.apache.logging.log4j.LogManager;

import ecmwf.common.database.DataTransfer;
import ecmwf.common.database.DataBaseException;
import ecmwf.common.database.ECpdsBase;
import ecmwf.common.database.Host;
import ecmwf.common.ftp.FtpParser.FileEntry;
import ecmwf.common.technical.Cnf;
import ecmwf.common.telemetry.TransferTracing;
import ecmwf.common.version.Version;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.logs.Logger;
import io.opentelemetry.api.logs.Severity;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.context.Context;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.autoconfigure.AutoConfiguredOpenTelemetrySdk;
import io.opentelemetry.sdk.common.CompletableResultCode;
import io.opentelemetry.sdk.logs.data.LogRecordData;
import io.opentelemetry.sdk.logs.export.LogRecordExporter;
import io.opentelemetry.sdk.resources.Resource;

/**
 * Independent legacy-file and native OpenTelemetry outputs for operational events.
 */
public final class OperationalEvents {
    private static final org.apache.logging.log4j.Logger LOG = LogManager.getLogger(OperationalEvents.class);
    private static final org.apache.logging.log4j.Logger SPLUNK = LogManager.getLogger("SplunkLogs");
    private static final OperationalEvents INSTANCE = new OperationalEvents(SPLUNK::isInfoEnabled, SPLUNK::info, null);

    private final BooleanSupplier legacyEnabled;
    private final Consumer<String> legacyOutput;
    private volatile boolean splunkEnabled = true;
    private volatile boolean collectionPaused;
    private volatile Logger telemetry;
    private OpenTelemetrySdk sdk;
    private volatile OperationalEventJournal journal;
    private volatile Map<String, Boolean> categoryRouting = OperationalEventRouting.defaults();
    private String journalOwner;
    private static volatile long warningPendingCount = 1000;
    private static volatile long criticalPendingCount = 10000;
    private static volatile long warningOldestAgeMillis = 300000;
    private static volatile long criticalOldestAgeMillis = 1800000;

    OperationalEvents(final BooleanSupplier legacyEnabled, final Consumer<String> legacyOutput,
            final Logger telemetry) {
        this.legacyEnabled = legacyEnabled;
        this.legacyOutput = legacyOutput;
        this.telemetry = telemetry;
    }

    public static OperationalEvents getInstance() {
        return INSTANCE;
    }

    /** Configure once at Master startup, before event-producing schedulers start. */
    public static synchronized void start() {
        start(null);
    }

    public static synchronized void start(final ECpdsBase database) {
        if (database != null) {
            try {
                INSTANCE.loadRouting(OperationalEventRouting.database(database));
            } catch (final Exception e) {
                throw new IllegalStateException("Unable to load operational event routing", e);
            }
        }
        INSTANCE.splunkEnabled = Cnf.at("OperationalEvents", "splunkEnabled", true);
        if (INSTANCE.sdk != null || !Cnf.at("OperationalEvents", "openTelemetryEnabled", false)) {
            return;
        }
        final var journalEnabled = Cnf.at("OperationalEvents", "journalEnabled", false);
        final var maxPendingEvents = journalEnabled
                ? positiveThreshold("journalMaxPendingEvents", OperationalEventJournal.DEFAULT_MAX_PENDING_EVENTS)
                : OperationalEventJournal.DEFAULT_MAX_PENDING_EVENTS;
        final var maxPayloadBytes = journalEnabled
                ? positiveThreshold("journalMaxPayloadBytes", OperationalEventJournal.DEFAULT_MAX_PAYLOAD_BYTES)
                : OperationalEventJournal.DEFAULT_MAX_PAYLOAD_BYTES;
        final var maxMemoryEvents = journalEnabled
                ? positiveThreshold("journalMaxMemoryEvents", OperationalEventJournal.DEFAULT_MAX_MEMORY_EVENTS)
                : OperationalEventJournal.DEFAULT_MAX_MEMORY_EVENTS;
        final var maxMemoryBytes = journalEnabled
                ? positiveThreshold("journalMaxMemoryBytes", OperationalEventJournal.DEFAULT_MAX_MEMORY_BYTES)
                : OperationalEventJournal.DEFAULT_MAX_MEMORY_BYTES;
        final var maxEventBytes = journalEnabled
                ? positiveThreshold("journalMaxEventBytes", OperationalEventJournal.DEFAULT_MAX_EVENT_BYTES)
                : OperationalEventJournal.DEFAULT_MAX_EVENT_BYTES;
        if (maxPendingEvents >= Integer.MAX_VALUE) {
            throw new IllegalArgumentException("OperationalEvents.journalMaxPendingEvents must be below 2147483647");
        }
        if (maxMemoryEvents >= Integer.MAX_VALUE) {
            throw new IllegalArgumentException("OperationalEvents.journalMaxMemoryEvents must be below 2147483647");
        }
        if (maxEventBytes > OperationalEventJournal.DATABASE_MAX_EVENT_BYTES) {
            throw new IllegalArgumentException("OperationalEvents.journalMaxEventBytes exceeds MEDIUMTEXT capacity");
        }
        if (journalEnabled) {
            warningPendingCount = positiveThreshold("journalWarningPendingCount", 1000);
            criticalPendingCount = positiveThreshold("journalCriticalPendingCount", 10000);
            warningOldestAgeMillis = positiveThreshold("journalWarningOldestAgeMillis", 300000);
            criticalOldestAgeMillis = positiveThreshold("journalCriticalOldestAgeMillis", 1800000);
            if (warningPendingCount >= criticalPendingCount || warningOldestAgeMillis >= criticalOldestAgeMillis) {
                throw new IllegalArgumentException(
                        "Operational event journal warning thresholds must be below critical thresholds");
            }
        }
        INSTANCE.journal = null;
        if (journalEnabled && database == null) {
            throw new IllegalArgumentException("Operational event journaling requires the Master database");
        }
        final var owner = Cnf.at("OperationalEvents", "journalOwner",
                Cnf.at("Login", "root", Cnf.at("Login", "hostName", "master")));
        if (journalEnabled && (owner.isBlank() || owner.length() > 255)) {
            throw new IllegalArgumentException("Operational event journalOwner must contain 1 to 255 characters");
        }
        INSTANCE.journalOwner = owner;
        INSTANCE.collectionPaused = false;
        final var exporterReference = new AtomicReference<LogRecordExporter>();
        INSTANCE.sdk = AutoConfiguredOpenTelemetrySdk.builder()
                .addPropertiesSupplier(() -> Map.of("otel.service.name", "open-ecpds-master",
                        "otel.exporter.otlp.protocol", "http/protobuf", "otel.logs.exporter", "otlp",
                        "otel.blrp.max.queue.size", Cnf.at("OpenTelemetry", "logsMaxQueueSize", "2048"),
                        "otel.blrp.max.export.batch.size", Cnf.at("OpenTelemetry", "logsMaxExportBatchSize", "512"),
                        "otel.blrp.schedule.delay", Cnf.at("OpenTelemetry", "logsScheduleDelayMillis", "1000")))
                // This private SDK exports operational logs only, not application metrics or traces.
                .addPropertiesCustomizer(properties -> {
                    if (journalEnabled && properties.getBoolean("otel.sdk.disabled", false)) {
                        throw new IllegalArgumentException(
                                "Database event journaling cannot be used with OTEL_SDK_DISABLED=true");
                    }
                    if (journalEnabled && !properties.getList("otel.logs.exporter").equals(List.of("otlp"))) {
                        throw new IllegalArgumentException(
                                "Database event journaling requires OTEL_LOGS_EXPORTER=otlp");
                    }
                    return Map.of("otel.traces.exporter", "none", "otel.metrics.exporter", "none");
                })
                .addResourceCustomizer((resource, _) -> Resource
                        .create(Attributes.builder().put("service.version", Version.getFullVersion())
                                .put("service.instance.id",
                                        Cnf.at("Login", "root", Cnf.at("Login", "hostName", "master")))
                                .build())
                        .merge(resource))
                .addResourceCustomizer((resource, properties) -> resource
                        .merge(ecmwf.common.telemetry.TelemetryResources.overrides(properties, "logs")))
                .addLogRecordExporterCustomizer(
                        (exporter, properties) -> ecmwf.common.telemetry.TelemetryTls.configure(exporter, properties))
                .addLogRecordExporterCustomizer((exporter, _) -> {
                    exporterReference.set(exporter);
                    return journalEnabled ? exporter : new ReportingExporter(exporter);
                }).addLogRecordProcessorCustomizer((processor, _) -> {
                    if (!journalEnabled) {
                        return processor;
                    }
                    final var journal = new OperationalEventJournal(OperationalEventJournal.database(database, owner),
                            exporterReference.get(), processor, true, maxPendingEvents, maxPayloadBytes,
                            maxMemoryEvents, maxMemoryBytes, maxEventBytes);
                    INSTANCE.journal = journal;
                    return journal;
                }).disableShutdownHook().build().getOpenTelemetrySdk();
        INSTANCE.telemetry = INSTANCE.sdk.getLogsBridge().get("ecmwf.ecpds.operational-events");
        LOG.info("Native OpenTelemetry operational event export enabled");
        if (journalEnabled) {
            LOG.info("Database operational event journal enabled; unacknowledged events will be retried");
        }
    }

    public static OperationalEventJournalStatus journalStatus(final ECpdsBase database, final boolean includeQueue) {
        final var journal = INSTANCE.journal;
        if (journal == null) {
            return OperationalEventJournalStatus.disabled();
        }
        return journal.status(INSTANCE.journalOwner, INSTANCE.collectionPaused, warningPendingCount,
                criticalPendingCount, warningOldestAgeMillis, criticalOldestAgeMillis);
    }

    public static synchronized void setCollectionPaused(final boolean paused) {
        final var journal = INSTANCE.journal;
        if (journal == null || journal.isStopped()) {
            throw new IllegalStateException("Operational event journal is not enabled");
        }
        journal.setCollectionPaused(paused);
        INSTANCE.collectionPaused = paused;
    }

    public static synchronized void setDeliveryPaused(final boolean paused) {
        final var journal = INSTANCE.journal;
        if (journal == null) {
            throw new IllegalStateException("Operational event journal is not enabled");
        }
        journal.setDeliveryPaused(paused);
    }

    public static synchronized long discardPendingEvents() throws java.sql.SQLException, java.io.IOException {
        final var journal = INSTANCE.journal;
        if (journal == null || !INSTANCE.collectionPaused) {
            throw new IllegalStateException("Pause both collection and delivery before discarding pending events.");
        }
        return journal.discardPending();
    }

    private static long positiveThreshold(final String name, final long fallback) {
        final var value = Long.parseLong(Cnf.at("OperationalEvents", name, Long.toString(fallback)));
        if (value <= 0) {
            throw new IllegalArgumentException("Operational event journal threshold " + name + " must be positive");
        }
        return value;
    }

    public static synchronized void shutdown() {
        INSTANCE.telemetry = null;
        if (INSTANCE.sdk != null) {
            final var result = INSTANCE.sdk.shutdown().join(10, TimeUnit.SECONDS);
            if (!result.isSuccess()) {
                LOG.warn("OpenTelemetry shutdown failed or timed out; in-memory records may be lost; "
                        + "persisted journal records remain recoverable");
            }
            INSTANCE.sdk = null;
        }
        INSTANCE.journal = null;
        INSTANCE.collectionPaused = false;
    }

    public boolean isEnabled() {
        return splunkEnabled && legacyEnabled.getAsBoolean() || telemetry != null && !collectionPaused;
    }

    void loadRouting(final OperationalEventRouting.Store store) throws DataBaseException {
        categoryRouting = OperationalEventRouting.parse(store.load());
    }

    /** Persist before publishing a new immutable snapshot; event emission never queries the database. */
    public static synchronized void saveRouting(final ECpdsBase database, final String value, final boolean reset)
            throws DataBaseException {
        INSTANCE.saveRouting(OperationalEventRouting.database(database), value, reset);
    }

    synchronized void saveRouting(final OperationalEventRouting.Store store, final String value, final boolean reset)
            throws DataBaseException {
        final Map<String, Boolean> settings;
        try {
            if (!reset && (value == null || value.isEmpty()))
                throw new IllegalArgumentException("A complete event routing matrix is required");
            settings = reset ? OperationalEventRouting.defaults() : OperationalEventRouting.parse(value);
        } catch (final IllegalArgumentException e) {
            throw new DataBaseException(e.getMessage(), e);
        }
        if (reset)
            store.reset();
        else
            store.save(OperationalEventRouting.serialize(settings));
        categoryRouting = settings;
    }

    public static Map<String, String> routingOutputStatus() {
        return Map.of("_splunkActive",
                Boolean.toString(INSTANCE.splunkEnabled && INSTANCE.legacyEnabled.getAsBoolean()),
                "_openTelemetryConfigured", Boolean.toString(INSTANCE.telemetry != null), "_collectionPaused",
                Boolean.toString(INSTANCE.collectionPaused));
    }

    public static Field field(final String name, final Object value) {
        return new Field(name, value);
    }

    public record Field(String name, Object value) {
    }

    static void recordAcquisitionDuplicate(final Host host, final String destination, final String original,
            final String target, final FileEntry entry, final Long dataFileId, final String reason) {
        INSTANCE.acquisitionDuplicate(host, destination, original, target, entry, dataFileId, reason);
    }

    void acquisitionDuplicate(final Host host, final String destination, final String original, final String target,
            final FileEntry entry, final Long dataFileId, final String reason) {
        try {
            if (!isEnabled())
                return;
            final var urlSource = original.regionMatches(true, 0, "http://", 0, 7)
                    || original.regionMatches(true, 0, "https://", 0, 8);
            emit("DUP", field("TimeStamp", Timestamp.from(Instant.now())),
                    field("HostName", notificationField(host.getName())),
                    field("HostNickname", notificationField(String.valueOf(host.getNickname()))),
                    field("DestinationName", notificationField(destination)),
                    field("Original", notificationField(acquisitionPath(original, urlSource))),
                    field("Target", notificationField(acquisitionPath(target, urlSource))),
                    field("FieldEncoding", "percent-record-separators"), field("FileSize", entry.size),
                    field("FileTime", entry.time), field("DataFileId", dataFileId), field("Reason", reason));
        } catch (final RuntimeException e) {
            LOG.error("Failed to record duplicate acquisition discovery", e);
        }
    }

    private static String acquisitionPath(final String value, final boolean urlSource) {
        if (!urlSource)
            return value;
        try {
            final var uri = new java.net.URI(value);
            if (uri.isAbsolute())
                return new java.net.URI(uri.getScheme(), null, uri.getHost(), uri.getPort(), uri.getPath(), null, null)
                        .toString();
            return value.split("[?#]", 2)[0];
        } catch (final java.net.URISyntaxException e) {
            return "[unavailable URL path]";
        }
    }

    /** Record broker outcomes independently of transfer completion and without publishing message bodies. */
    void mqttNotification(final DataTransfer transfer, final long publicationId, final String mover, final String topic,
            final int qos, final boolean retain, final int payloadBytes, final String status) {
        try {
            if (!isEnabled()) {
                return;
            }
            emit("NTF", field("TimeStamp", Timestamp.from(Instant.now())), field("PublicationId", publicationId),
                    field("DataTransferId", transfer.getId()),
                    field("DestinationName", notificationField(transfer.getDestinationName())),
                    field("TransferProtocol", "mqtt"), field("MoverName", notificationField(mover)),
                    field("Topic", notificationField(topic)), field("FieldEncoding", "percent-record-separators"),
                    field("QoS", qos >= 0 && qos <= 2 ? qos : 1), field("Retain", retain),
                    field("PayloadBytes", payloadBytes), field("Status", status),
                    field("SubscriberDeliveryConfirmed", false));
        } catch (final RuntimeException e) {
            // Logging failure must never turn a completed publish into a retried publication.
            LOG.error("Failed to record MQTT notification outcome for Publication-{}", publicationId, e);
        }
    }

    private static String notificationField(final String value) {
        return value.replace("%", "%25").replace(";", "%3B").replace("\r", "%0D").replace("\n", "%0A");
    }

    public void emit(final String category, final Field... fields) {
        emit(Context.current(), null, null, category, fields);
    }

    public void emit(final DataTransfer transfer, final String category, final Field... fields) {
        final var context = TransferTracing.context(transfer);
        emit(context, Span.fromContext(context).getSpanContext().isValid() ? transfer.getTraceAttemptId() : null, null,
                category, fields);
    }

    public void emit(final Context context, final String retrievalId, final String category, final Field... fields) {
        emit(context, null, retrievalId, category, fields);
    }

    private void emit(final Context context, final String attemptId, final String retrievalId, final String category,
            final Field... fields) {
        final var routing = categoryRouting;
        if (OperationalEventRouting.enabled(routing, category, "splunk") && splunkEnabled
                && legacyEnabled.getAsBoolean()) {
            emitLegacy(category, fields);
        }
        final var logger = telemetry;
        if (!OperationalEventRouting.enabled(routing, category, "openTelemetry") || logger == null
                || collectionPaused) {
            return;
        }
        try {
            final var attributes = Attributes.builder().put("ecpds.event.id", UUID.randomUUID().toString())
                    .put("ecpds.event.category", category);
            if (attemptId != null) {
                attributes.put("ecpds.transfer.attempt.id", attemptId);
            }
            if (retrievalId != null) {
                attributes.put("ecpds.retrieval.id", retrievalId);
            }
            var timestamp = Instant.now();
            for (final var field : fields) {
                final var name = field.name();
                switch (field.value()) {
                case final Boolean value -> attributes.put(name, value);
                case final Byte value -> attributes.put(name, value.longValue());
                case final Short value -> attributes.put(name, value.longValue());
                case final Integer value -> attributes.put(name, value.longValue());
                case final Long value -> attributes.put(name, value.longValue());
                case final Float value -> attributes.put(name, value.doubleValue());
                case final Double value -> attributes.put(name, value.doubleValue());
                case null -> attributes.put(name, "null");
                default -> attributes.put(name, field.value().toString());
                }
                if ("TimeStamp".equals(name) && field.value() instanceof final Timestamp value) {
                    timestamp = value.toInstant();
                }
            }
            logger.logRecordBuilder().setContext(context).setTimestamp(timestamp).setSeverity(Severity.INFO)
                    .setEventName("ecpds." + category).setBody(category).setAllAttributes(attributes.build()).emit();
        } catch (final RuntimeException e) {
            LOG.error("Failed to emit OpenTelemetry operational event {}", category, e);
        }
    }

    private void emitLegacy(final String category, final Field... fields) {
        if (hasRecordSeparator(category)) {
            LOG.warn(
                    "Rejected Splunk event: category contains a semicolon or CR/LF; native OpenTelemetry is unaffected");
            return;
        }
        final var line = new StringBuilder(category);
        for (final var field : fields) {
            final var value = String.valueOf(field.value());
            if (hasRecordSeparator(field.name()) || field.name().indexOf('=') >= 0 || hasRecordSeparator(value)) {
                LOG.warn(
                        "Rejected Splunk event: field contains a semicolon or CR/LF, or field name contains '='; native OpenTelemetry is unaffected");
                return;
            }
            line.append(';').append(field.name()).append('=').append(value);
        }
        legacyOutput.accept(line.toString());
    }

    private static boolean hasRecordSeparator(final String value) {
        return value.indexOf(';') >= 0 || value.indexOf('\r') >= 0 || value.indexOf('\n') >= 0;
    }

    private static final class ReportingExporter implements LogRecordExporter {
        private final LogRecordExporter delegate;
        private final AtomicLong failedRecords = new AtomicLong();
        private final AtomicLong lastWarning = new AtomicLong();

        private ReportingExporter(final LogRecordExporter delegate) {
            this.delegate = delegate;
        }

        @Override
        public CompletableResultCode export(final Collection<LogRecordData> logs) {
            final var result = delegate.export(logs);
            result.whenComplete(() -> {
                if (!result.isSuccess()) {
                    failedRecords.addAndGet(logs.size());
                    final var now = System.nanoTime();
                    final var previous = lastWarning.get();
                    if ((previous == 0 || now - previous >= TimeUnit.MINUTES.toNanos(1))
                            && lastWarning.compareAndSet(previous, now)) {
                        LOG.warn(
                                "OpenTelemetry export failed: {} operational records lost since the last warning; "
                                        + "check Collector availability, authentication and SDK diagnostics",
                                failedRecords.getAndSet(0));
                    }
                }
            });
            return result;
        }

        @Override
        public CompletableResultCode flush() {
            return delegate.flush();
        }

        @Override
        public CompletableResultCode shutdown() {
            final var result = delegate.shutdown();
            result.whenComplete(() -> {
                final var remaining = failedRecords.getAndSet(0);
                if (remaining > 0) {
                    LOG.warn("OpenTelemetry exporter shutdown: {} additional operational records failed export",
                            remaining);
                }
            });
            return result;
        }
    }
}
