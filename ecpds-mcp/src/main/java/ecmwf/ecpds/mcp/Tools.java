/*
 * Licensed under the Apache License, Version 2.0.
 * ECMWF does not waive its privileges or immunities.
 */
package ecmwf.ecpds.mcp;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BiFunction;
import java.util.function.Supplier;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.fasterxml.jackson.databind.ObjectMapper;
import ecmwf.ecpds.api.OperationalApi;
import io.modelcontextprotocol.server.McpServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.server.McpSyncServerExchange;
import io.modelcontextprotocol.spec.McpSchema;

final class Tools implements AutoCloseable {
    static final String ACCESS = Tools.class.getName() + ".access";

    record Access(String bearer, Set<String> scopes) {
        Access {
            scopes = Set.copyOf(scopes);
        }

        @Override
        public String toString() {
            return "Access[bearer=[redacted], scopes=" + scopes + "]";
        }
    }

    private static final ObjectMapper JSON = new ObjectMapper();
    /** What the status codes mean, repeated in the descriptions so that an assistant does not have to guess. */
    static final String STATUS_HELP = "Transfer status codes: INIT arriving, SCHE preset (waiting to be fetched), FETC "
            + "fetching, HOLD stand-by (waits for download), WAIT queued, EXEC transferring, DONE done, RETR requeued "
            + "for a retry, STOP stopped (by an operator, an unrecoverable error or too many retries), FAIL failed, INTR "
            + "interrupted. A destination's scheduler status uses the same kind of codes (for example IDLE, WAIT, EXEC, "
            + "STOP).";
    private final OperationalApi operations;
    private final ThreadPoolExecutor executor;
    private final int timeout;

    private final boolean knowledge;
    private final AssistantConfig assistantConfig;

    Tools(OperationalApi operations, Settings settings) {
        this.operations = operations;
        timeout = settings.timeout;
        knowledge = settings.knowledgeEnabled;
        assistantConfig = new AssistantConfig(settings, new Prompts());
        BlockingQueue<Runnable> waiting = settings.maxQueue == 0 ? new SynchronousQueue<>()
                : new ArrayBlockingQueue<>(settings.maxQueue);
        executor = new ThreadPoolExecutor(settings.maxConcurrent, settings.maxConcurrent, 60, TimeUnit.SECONDS, waiting,
                r -> {
                    var thread = new Thread(r, "ecpds-mcp-operation");
                    thread.setDaemon(true);
                    return thread;
                }, new ThreadPoolExecutor.AbortPolicy());
        executor.allowCoreThreadTimeOut(true);
    }

    private static final Logger LOG = LogManager.getLogger(Tools.class);
    private final AtomicLong poolFull = new AtomicLong();
    private volatile long lastReport = System.nanoTime();

    /** Counts a refused call and, at most once a minute, says how many were refused and why. */
    private void refused() {
        LOG.debug("MCP/REST call refused: all slots and the waiting queue are full");
        poolFull.incrementAndGet();
        var now = System.nanoTime();
        if (now - lastReport < 60_000_000_000L)
            return;
        lastReport = now;
        LOG.warn("MCP/REST calls refused since the last report: {} because the {} slots and the waiting queue of this "
                + "Monitor are full (maxConcurrent, maxQueue)", poolFull.getAndSet(0), executor.getMaximumPoolSize());
    }

    List<SyncToolSpecification> specifications() {
        var destination = Map.<String, Object> of("type", "string", "minLength", 1, "maxLength", 128, "pattern",
                "^[A-Za-z0-9_][A-Za-z0-9._-]{0,127}$");
        var timestamp = Map.<String, Object> of("type", "string", "format", "date-time", "maxLength", 64);
        var user = Map.<String, Object> of("type", "string", "minLength", 1, "maxLength", 128, "pattern",
                "^[A-Za-z0-9_][A-Za-z0-9_.@+=-]{0,127}$", "description", "Data user identifier");
        var search = Map.<String, Object> of("type", "string", "maxLength", 64, "description",
                "Part of the name or comment to look for (not case sensitive), empty for any");
        var country = Map.<String, Object> of("type", "string", "pattern", "^[A-Za-z]{2}$", "description",
                "Two-letter country code");
        var enabled = Map.<String, Object> of("type", "boolean", "description",
                "true for the enabled ones only, false for the disabled ones only");
        var page = Map.<String, Object> of("type", "integer", "minimum", 1, "maximum", 100, "description",
                "Rows per page, default 50");
        var hostPage = Map.<String, Object> of("type", "integer", "minimum", 1, "maximum", 500, "description",
                "Rows per page, default 50, at most 500");
        var offset = Map.<String, Object> of("type", "integer", "minimum", 0, "maximum", 100000, "description",
                "Rows to skip, default 0");
        var cursor = Map.<String, Object> of("type", "string", "maxLength", 512, "pattern", "^[A-Za-z0-9_-]+$",
                "description", "nextCursor of the previous page");
        var group = Map.<String, Object> of("type", "string", "maxLength", 32, "pattern",
                "^[A-Za-z0-9_][A-Za-z0-9_.-]{0,31}$", "description", "Name of the transfer group");
        var product = Map.<String, Object> of("type", "string", "maxLength", 64, "pattern",
                "^[A-Za-z0-9_][A-Za-z0-9_.+=-]{0,63}$", "description", "Product (stream), for example GWAEF");
        var cycle = Map.<String, Object> of("type", "string", "maxLength", 16, "pattern", "^[A-Za-z0-9_.:-]{1,16}$",
                "description", "Cycle time of the product, for example 00 or 12");
        var productType = Map.<String, Object> of("type", "string", "maxLength", 32, "pattern",
                "^[A-Za-z0-9_.-]{1,32}$", "description", "Type of the product, for example fc");
        var upload = Map.<String, Object> of("type", "boolean", "description",
                "true for uploads only, false for downloads only");
        var top = Map.<String, Object> of("type", "integer", "minimum", 1, "maximum", 50, "description",
                "Rows of the ranking, default 10");
        java.util.function.Function<String, Map<String, Object>> by = values -> Map.<String, Object> of("type",
                "string", "maxLength", 16, "pattern", "^[a-z]+$", "description", "One of: " + values);
        var webUser = Map.<String, Object> of("type", "string", "minLength", 1, "maxLength", 128, "pattern",
                "^[A-Za-z0-9_][A-Za-z0-9_.@+=-]{0,127}$", "description", "Identifier");
        var categoryName = Map.<String, Object> of("type", "string", "maxLength", 64, "description",
                "Part of the category name to look for (not case sensitive), empty for any");
        var apiClientId = Map.<String, Object> of("type", "string", "minLength", 1, "maxLength", 128, "pattern",
                "^[A-Za-z0-9_][A-Za-z0-9_.@+=-]{0,127}$", "description", "API client identifier");
        var annotations = McpSchema.ToolAnnotations.builder().readOnlyHint(true).destructiveHint(false)
                .idempotentHint(true).openWorldHint(false).build();
        return List.of(
                tool("ecpds_list_destinations",
                        "List the destinations the token's owner may read, with the total number of matches. Each entry "
                                + "has the enabled state (active), the scheduler status, the country, and the number of "
                                + "queued and running transfers, the age in seconds of the oldest due queued transfer "
                                + "(-1 if none) and badTransferCount (waiting after a start, requeued, stopped or "
                                + "failed transfers; 0 when failuresReadable is false). Filters: contains (part of the "
                                + "name), country (two letters), active, status (scheduler status code), badTransfers=true "
                                + "(only destinations with problems), minQueued (at least that many queued transfers) and "
                                + "stuckMinutes (oldest due queued transfer at least that old). sort: name (default), bad, "
                                + "queued or stuck, the worst first. Use cursor to continue. " + STATUS_HELP,
                        Map.of("contains",
                                Map.of("type", "string", "maxLength", 64, "pattern", "^[A-Za-z0-9._-]{0,64}$"),
                                "country", Map.of("type", "string", "pattern", "^[A-Za-z]{2}$"), "active",
                                Map.of("type", "boolean"), "status",
                                Map.of("type", "string", "maxLength", 16, "pattern", "^[A-Za-z]{1,16}$"),
                                "badTransfers", Map.of("type", "boolean"), "minQueued",
                                Map.of("type", "integer", "minimum", 1, "maximum", 10000000), "stuckMinutes",
                                Map.of("type", "integer", "minimum", 1, "maximum", 525600), "sort",
                                Map.of("type", "string", "enum", List.of("name", "bad", "queued", "stuck")), "limit",
                                Map.of("type", "integer", "minimum", 1, "maximum", 500), "cursor",
                                Map.of("type", "string", "maxLength", 512)),
                        List.of(), annotations, this::destinations),
                tool("ecpds_get_overview",
                        "Summarise all the destinations the token's owner may read: how many, enabled and disabled, "
                                + "how many have bad transfers, queued transfers or are stuck (oldest due queued "
                                + "transfer waiting 60 minutes or more), and the number per scheduler status. Start "
                                + "here for questions like 'is everything fine?', then use ecpds_list_destinations "
                                + "with badTransfers, stuckMinutes or sort to see which ones. " + STATUS_HELP,
                        Map.of(), List.of(), annotations, this::overview),
                tool("ecpds_get_capabilities",
                        "Show what the token's owner may use: for each family of tools (overview, destinations, "
                                + "failures, traffic, users, products, Data Movers, topology, configuration lists, data "
                                + "files, and so on) whether a call can succeed now, the token's expiry, the limit of "
                                + "calls at the same time and the names of the tools that can be called. Takes no "
                                + "arguments. Use it first to learn what to offer, or to explain why something is "
                                + "refused. It grants nothing: every call is checked again.",
                        Map.of(), List.of(), annotations, this::capabilities),
                tool("ecpds_get_assistant_config",
                        "Show how an application should run the assistant: the system prompt, the suggested "
                                + "questions (each with its text, arguments and the tools it uses) and the limits of "
                                + "one reply, with a version that changes whenever any of it changes. Takes no "
                                + "arguments. It holds no data and no secret.",
                        Map.of(), List.of(), annotations, this::assistantConfig),
                tool("ecpds_get_queue",
                        "Show the backlog of one destination: the number of transfers, bytes and oldest scheduled time "
                                + "per transfer status that is not final, how long the oldest due queued transfer has been "
                                + "waiting, and the Done transfers of the last 24 hours. Use it for 'why is nothing "
                                + "arriving?' or 'how much is waiting?'. " + STATUS_HELP,
                        Map.of("destination", destination), List.of("destination"), annotations, this::queue),
                tool("ecpds_search_transfers",
                        "Find the transfers of one destination: by default those of the last 24 hours, newest first. "
                                + "Use target for a part of the file name or path (ignoring case) and status for one "
                                + "transfer status code. The window (at most 7 days, within 90 days) applies to the product "
                                + "time, the date the Monitor shows, not to the delivery time; every transfer has its "
                                + "scheduled, start and finish times. Comments appear only if the token may read failures. "
                                + "Answers 'was file X delivered to Y?'. " + STATUS_HELP,
                        Map.of("destination", destination, "from", timestamp, "until", timestamp, "target",
                                Map.of("type", "string", "maxLength", 128), "status",
                                Map.of("type", "string", "pattern", "^[A-Za-z]{4}$"), "limit",
                                Map.of("type", "integer", "minimum", 1, "maximum", 100), "cursor",
                                Map.of("type", "string", "maxLength", 512)),
                        List.of("destination"), annotations, this::search),
                tool("ecpds_get_destination_properties",
                        "Show the settings of one destination as the Monitor's Parameters page does: data user, "
                                + "country, enabled state, comment, retry and start counts and frequencies, maximum "
                                + "connections, requeue and pending limits, what to do on host failure or if the target "
                                + "exists, filter, transfer group, source host, notification switches, last update, and "
                                + "its options and script. Option values shown as ******** are hidden. Use it with "
                                + "ecpds_get_queue and ecpds_get_hosts to investigate dissemination or acquisition issues.",
                        Map.of("destination", destination), List.of("destination"), annotations,
                        this::destinationProperties),
                tool("ecpds_get_host_properties",
                        "Show the properties of the hosts of a destination: the delivery hosts in priority order and the "
                                + "source host used for acquisition. For each host the user may open in the Monitor: "
                                + "address, login, remote directory, retry and connection limits, connection check "
                                + "settings, notification switches, acquisition frequency, filter, transfer group, "
                                + "network, comment, and the data field as options (values shown as ******** are hidden) "
                                + "and script. Passwords are never shown. A host with propertiesReadable=false is not "
                                + "visible to the user. Use it to debug connection, login, directory or module option "
                                + "problems.",
                        Map.of("destination", destination), List.of("destination"), annotations,
                        this::hostProperties),
                tool("ecpds_get_transfer",
                        "Show one transfer of a destination (size, times, retries, status) and its history, newest first: "
                                + "each status change with its time, bytes sent and whether it was an error. The host and "
                                + "the comments are included only if the token may read failures. Take transferId from "
                                + "ecpds_search_transfers or ecpds_get_recent_failures. " + STATUS_HELP,
                        Map.of("destination", destination, "transfer", Map.of("type", "integer", "minimum", 1)),
                        List.of("destination", "transfer"), annotations, this::transfer),
                tool("ecpds_get_destination_traffic",
                        "Show the daily traffic of one destination, as the Monitor's Traffic page does: per day the bytes "
                                + "and files delivered and the average transfer rate, newest first (a day without "
                                + "transfers has no entry), and a trend that compares the latest complete day with the "
                                + "average of the days before it. Use it for 'has the volume dropped?' or 'is it slower "
                                + "than usual?'.",
                        Map.of("destination", destination, "days", days(365, "Number of days, default 30")),
                        List.of("destination"), annotations, this::destinationTraffic),
                tool("ecpds_get_change_log",
                        "Show what changed on a destination and its hosts, newest first: who changed what and when "
                                + "(the Monitor's Change log), with the before and after of each changed field, options "
                                + "included (hidden values show ********, passwords only as modified), and the "
                                + "allocation, enabling or removal of its hosts. Host changes are shown only for hosts "
                                + "the user may open. Use it for 'it worked yesterday, what changed?'.",
                        Map.of("destination", destination, "days", days(365, "Look back, default 30 days"), "limit",
                                Map.of("type", "integer", "minimum", 1, "maximum", 50)),
                        List.of("destination"), annotations, this::changes),
                tool("ecpds_get_acquisition",
                        "Show the acquisition of a destination: its source host, the frequency, the last connection "
                                + "check, and the files recently fetched from that host with their name, size, product "
                                + "time, acquisition time, data mover and download duration, plus the time since the "
                                + "latest file and the volume of the last 24 hours. The files are shown only if the user "
                                + "may open the source host. Use it for 'why is no new data arriving?'.",
                        Map.of("destination", destination, "limit", Map.of("type", "integer", "minimum", 1, "maximum", 100)),
                        List.of("destination"), annotations, this::acquisition),
                tool("ecpds_get_portal_traffic",
                        "Show the Data Portal traffic of one data user, as the Monitor's Portal Traffic page does: per "
                                + "day the connections, denied attempts, bytes uploaded and downloaded and the rates, "
                                + "newest first, with a trend. Needs the permission to open "
                                + "the Portal Traffic page of that data user.",
                        Map.of("user", user, "days", days(365, "Number of days, default 30")), List.of("user"),
                        annotations, this::portalTraffic),
                tool("ecpds_get_data_user",
                        "Show a data user: whether enabled, comment, country, portal service, last login time and "
                                + "origin, the destinations, policies and permissions it has, and its Portal traffic of "
                                + "the last 7 days if the user may open that page. Passwords, keys and secrets are never "
                                + "shown. Needs the permission to open the data user's page.",
                        Map.of("user", user), List.of("user"), annotations, this::dataUser),
                tool("ecpds_get_global_traffic",
                        "Show the totals of the whole system, as the Monitor's Data Rates and Portal Traffic pages do: "
                                + "per day the bytes and files delivered to all destinations with the average rate, and "
                                + "the Data Portal connections, denials, uploads and downloads, each with a trend. A "
                                + "section the user may not open is null (and named in sectionsNotOpen); an open section with no "
                                + "traffic has empty days and a summary saying so, which is not a lack of access. Use it for 'is the whole system slow, or only this destination?'.",
                        Map.of("days", days(90, "Number of days, default 14")), List.of(), annotations,
                        this::globalTraffic),
                tool("ecpds_list_data_users",
                        "List the data users (the accounts that connect to the Data Portal and the transfer "
                                + "servers), sorted by identifier, a page at a time: whether enabled, comment, country, "
                                + "portal service, last login time and number of destinations. Filter by part of the "
                                + "identifier or comment, country, destination or enabled. hasMore tells whether "
                                + "another page follows (use offset). Needs the permission to open the data users page.",
                        Map.of("search", search, "country", country, "destination", destination, "enabled", enabled,
                                "limit", page, "offset", offset),
                        List.of(), annotations, this::dataUsers),
                tool("ecpds_get_data_user_properties",
                        "Show the properties of a data user as the Monitor does: its options (for example the "
                                + "portal.* limits and permissions), with hidden values shown as ********, the portal "
                                + "service, whether it is synchronized, and the number of lines of its authorized SSH "
                                + "keys. Passwords, secrets and keys are never shown. Destinations, policies and "
                                + "permissions are in ecpds_get_data_user. Needs the permission to open the data "
                                + "user's page.",
                        Map.of("user", user), List.of("user"), annotations, this::dataUserProperties),
                tool("ecpds_list_web_users",
                        "List the web users (the accounts that sign in to the Monitor), sorted by identifier, a "
                                + "page at a time: name, whether enabled, last login time and the names of their "
                                + "categories. Filter by part of the identifier or name, category name or enabled. "
                                + "hasMore tells whether another page follows (use offset). Needs the permission to "
                                + "open the web users page.",
                        Map.of("search", search, "category", categoryName, "enabled", enabled, "limit", page, "offset",
                                offset),
                        List.of(), annotations, this::webUsers),
                tool("ecpds_get_web_user",
                        "Show a web user: name, whether enabled, last login time, its categories (with their "
                                + "description and whether enabled), the Monitor pages those categories give access to "
                                + "(a path ending with / covers everything below it), and its properties, such as the "
                                + "limits of its access tokens (monitor.apiMaxConcurrent and the like), with hidden "
                                + "values shown as ********. Passwords are never shown. Needs the permission to open "
                                + "the web user's page.",
                        Map.of("user", webUser), List.of("user"), annotations, this::webUser),
                tool("ecpds_list_api_clients",
                        "List the clients of the command-line and REST API (the Monitor's API users), sorted by "
                                + "identifier, a page at a time: comment, whether enabled, country, creation time, "
                                + "last use and number of permissions. Filter by part of the identifier or comment or "
                                + "enabled. hasMore tells whether another page follows (use offset). Needs the "
                                + "permission to open the API clients page.",
                        Map.of("search", search, "enabled", enabled, "limit", page, "offset", offset), List.of(),
                        annotations, this::apiClients),
                tool("ecpds_get_api_client",
                        "Show an API client: comment, whether enabled, country, creation time, last use and the "
                                + "permission patterns of the operations it may call. The secret is never shown. "
                                + "Needs the permission to open the API client's page.",
                        Map.of("client", apiClientId), List.of("client"), annotations, this::apiClient),
                tool("ecpds_list_web_user_events",
                        "List what the web users did in the Monitor (the Web User Events page), newest first, a "
                                + "page at a time: time, user, action, comment and whether it failed. Logins and "
                                + "logouts are not listed. The window is the last 24 hours unless from and until are "
                                + "given, and at most 3 days. Filter by user, by text in the action or comment and by "
                                + "failed. When truncated is true, call again with nextCursor (the same window "
                                + "continues). Addresses are partly hidden and texts shortened. Needs the permission "
                                + "to open the web user events page.",
                        Map.of("user", webUser, "search", search, "failed", Map.<String, Object> of("type", "boolean",
                                "description", "true for failed actions only, false for successful ones only"), "from",
                                timestamp, "until", timestamp, "limit", page, "cursor", cursor),
                        List.of(), annotations, this::webUserEvents),
                tool("ecpds_rank_web_user_events",
                        "Rank the web users, or the actions, with the most events in a window (the last 24 hours "
                                + "unless from and until are given, at most 7 days), with the number of failed ones "
                                + "and the last time. Logins and logouts are not counted. by is user (default) or "
                                + "action. Needs the permission to open the web user events page.",
                        Map.of("by", by.apply("user, action"), "user", webUser, "from", timestamp, "until", timestamp,
                                "limit", top),
                        List.of(), annotations, this::webUserEventRanking),
                tool("ecpds_list_data_events",
                        "List the files data users uploaded or downloaded (the Data User History page), newest "
                                + "first, a page at a time: time, user, direction, destination, file, size, bytes sent, "
                                + "duration, protocol, transfer server and partly hidden address. The window is the "
                                + "last 24 hours unless from and until are given, and at most 3 days. Filter by user, "
                                + "destination, protocol, upload (true for uploads, false for downloads) and part of "
                                + "the file name. When truncated is true, call again with nextCursor. Needs the "
                                + "permission to open the data user history page.",
                        Map.of("user", user, "destination", destination, "protocol", Map.<String, Object> of("type",
                                "string", "maxLength", 16, "pattern", "^[A-Za-z0-9_-]{1,16}$", "description",
                                "ftp, sftp, http, s3 ..."), "upload", upload, "search", search, "from", timestamp,
                                "until", timestamp, "limit", page, "cursor", cursor),
                        List.of(), annotations, this::dataEvents),
                tool("ecpds_rank_data_events",
                        "Rank the data users, destinations, protocols, transfer servers or directions with the "
                                + "most files, or the most bytes, in a window (the last 24 hours unless from and "
                                + "until are given, at most 3 days): files, bytes sent, transfer time, average rate "
                                + "and last time. by is user (default), destination, protocol, server or direction; "
                                + "metric is files (default) or bytes. The same filters as ecpds_list_data_events. "
                                + "Needs the permission to open the data user history page.",
                        Map.of("by", by.apply("user, destination, protocol, server, direction"), "metric", by.apply("files, bytes"),
                                "user", user, "destination", destination, "protocol", Map.<String, Object> of("type",
                                        "string", "maxLength", 16, "pattern", "^[A-Za-z0-9_-]{1,16}$"), "upload",
                                upload, "from", timestamp, "until", timestamp, "limit", top),
                        List.of(), annotations, this::dataEventRanking),
                tool("ecpds_list_api_events",
                        "List the calls of the command-line and REST API clients (the API Events page), newest "
                                + "first, a page at a time: time, client, service, partly hidden address, whether it "
                                + "succeeded and the message. The window is the last 24 hours unless from and until "
                                + "are given, and at most 3 days. Filter by client, success (false for refused calls), "
                                + "part of the service name and part of the message. When truncated is true, call "
                                + "again with nextCursor. Needs the permission to open the API events page.",
                        Map.of("client", webUser, "success", Map.<String, Object> of("type", "boolean", "description",
                                "true for successful calls only, false for refused ones only"), "service", search,
                                "search", search, "from", timestamp, "until", timestamp, "limit", page, "cursor",
                                cursor),
                        List.of(), annotations, this::apiEvents),
                tool("ecpds_rank_api_events",
                        "Rank the API clients, services or outcomes with the most calls in a window (the last 24 "
                                + "hours unless from and until are given, at most 7 days), with the number of refused "
                                + "calls and the last time. by is client (default), service or outcome. Needs the "
                                + "permission to open the API events page.",
                        Map.of("by", by.apply("client, service, outcome"), "client", webUser, "success", Map.<String, Object> of(
                                "type", "boolean", "description", "true for successful calls only, false for refused "
                                        + "ones only"), "service", search, "from", timestamp, "until", timestamp,
                                "limit", top),
                        List.of(), annotations, this::apiEventRanking),
                tool("ecpds_get_product_summary",
                        "One row per run of a product (a product at a cycle time such as 00 or 12, for a product "
                                + "time), the latest first, over the steps scheduled in the window (the last 24 hours "
                                + "unless from and until are given, at most 7 days): number of steps, completed, "
                                + "started and expected, how many are late or not received, the worst delay in "
                                + "minutes, and the first and last scheduled and arrival times. Filter by product, "
                                + "time (the cycle) and type. hasMore tells whether another page follows (use offset). "
                                + "Use ecpds_get_product_steps to see which steps. Needs the permission to open the "
                                + "product summary page, /do/monitoring/summary (or of the product asked for).",
                        Map.of("product", product, "time", cycle, "type", productType, "from", timestamp, "until",
                                timestamp, "limit", page, "offset", offset),
                        List.of(), annotations, this::productSummary),
                tool("ecpds_get_product_steps",
                        "The steps of the products as the Monitor's product pages see them, the latest scheduled "
                                + "first, a page at a time: product, cycle time, step, type, status (expected, started "
                                + "or completed), scheduled and arrival times, minutes ahead of the schedule "
                                + "(negative means late) and the colour band of the Monitor, with the comment. The "
                                + "window is on the scheduled time: the last 24 hours unless from and until are "
                                + "given, at most 3 days (until may be in the next 24 hours to see what is expected). "
                                + "Filter by product, time, type, step, status and late (true for late steps only). "
                                + "When truncated is true, call again with nextCursor. Needs the permission to open "
                                + "the product summary page, /do/monitoring/summary (or of the product, cycle and "
                                + "step asked for).",
                        Map.of("product", product, "time", cycle, "type", productType, "step", Map.<String, Object> of(
                                "type", "integer", "minimum", 0, "maximum", 1000000, "description", "Step of the "
                                        + "product"), "status", Map.<String, Object> of("type", "string", "enum",
                                                List.of("expected", "started", "completed")), "late", Map.<String, Object> of(
                                                        "type", "boolean", "description", "true for late steps only, "
                                                                + "false for the ones that are not late"),
                                "from", timestamp, "until", timestamp, "limit", page, "cursor", cursor),
                        List.of(), annotations, this::productSteps),
                tool("ecpds_list_hosts",
                        "List the hosts the user may open in the Monitor (the remote systems that data is delivered to "
                                + "or acquired from), by name, a page at a time: name, type, whether enabled, address, "
                                + "network, transfer method, cloud provider, comment, the number of destinations that use "
                                + "it, its place and coordinates (null if unknown) and the history entries and errors of "
                                + "the last 24 hours over all destinations (null if they could not be counted in time). "
                                + "Filter by part of the name or address, type, network, enabled, withErrors=true for the "
                                + "hosts that had errors in the last 24 hours (the worst first), or hasLocation=true for "
                                + "the hosts that can be put on a map. hasMore tells whether another page follows (use "
                                + "offset). Use it for 'which hosts are disabled or failing?' or 'where are the hosts?'. "
                                + "To see one destination's hosts in priority order use ecpds_get_hosts.",
                        Map.of("search", search, "type",
                                Map.of("type", "string", "pattern", "^[A-Za-z]{1,32}$", "description",
                                        "Host type: Dissemination, Acquisition, Replication, Source, Backup or Proxy"),
                                "network",
                                Map.of("type", "string", "maxLength", 64, "description", "Name of the network"),
                                "enabled", enabled, "hasLocation",
                                Map.of("type", "boolean", "description",
                                        "true for the hosts with a known location, false for the others"),
                                "withErrors",
                                Map.of("type", "boolean", "description",
                                        "true for only the hosts that had errors in the last 24 hours, the worst first"),
                                "limit", hostPage, "offset", offset),
                        List.of(), annotations, this::hostList),
                tool("ecpds_get_option_help",
                        "Explain one option of a destination or a host, as the Monitor's editors do: what it does, "
                                + "the values it accepts and an example. Take the option name from the options of "
                                + "ecpds_get_destination_properties or ecpds_get_host_settings, for example "
                                + "acquisition.fileage. It is documentation, the same for every user, and needs "
                                + "no permission beyond a valid token.",
                        Map.of("option", Map.of("type", "string", "pattern", "^[A-Za-z][A-Za-z0-9._-]{0,99}$",
                                "description", "Option name, such as acquisition.fileage")),
                        List.of("option"), annotations, this::optionHelp),
                tool("ecpds_get_host_destinations",
                        "List the destinations that use one host, as delivery host (with its priority) or as acquisition "
                                + "source, with their enabled state and scheduler status. Only the destinations the "
                                + "user may read are listed, and only for a host the user may open, "
                                + "/do/transfer/host/<id>. Take the identifier (hostId) from ecpds_list_hosts.",
                        Map.of("host", Map.of("type", "integer", "minimum", 1, "maximum", 999999999999999L,
                                "description", "Host identifier (hostId in ecpds_list_hosts)")),
                        List.of("host"), annotations, this::hostDestinations),
                tool("ecpds_get_host_settings",
                        "Show the settings of one host as the Monitor's host page does, for a host the user may "
                                + "open: type, whether enabled, address, network, transfer method, login, remote "
                                + "directory, connection and retry limits, connection check, notifications, filter, "
                                + "transfer group, comment, options (hidden values show as ********), the script and "
                                + "the number of destinations that use it. Never the password. Take the identifier "
                                + "(hostId) from ecpds_list_hosts. Needs the permission to open the host, "
                                + "/do/transfer/host/<id>. To see the hosts of one destination use "
                                + "ecpds_get_host_properties.",
                        Map.of("host", Map.of("type", "integer", "minimum", 1, "maximum", 999999999999999L,
                                "description", "Host identifier (hostId in ecpds_list_hosts)")),
                        List.of("host"), annotations, this::hostSettings),
                tool("ecpds_list_data_movers",
                        "List the Data Movers (the servers that receive, store and send the data files), by "
                                + "transfer group and name, a page at a time: transfer group, host and port, whether "
                                + "enabled, whether it replicates and is checked, the limits, the last update, and "
                                + "whether it is available now (the Master's latest per-minute snapshot, with the "
                                + "time) and the share of the last 24 hours it was available. Filter by part of the "
                                + "name or host, transfer group or enabled. hasMore tells whether another page "
                                + "follows (use offset). Use it for 'is a Data Mover down?'. Needs the permission to "
                                + "open the Data Movers page, /do/datafile/transferserver.",
                        Map.of("search", search, "group", group, "enabled", enabled, "limit", page, "offset", offset),
                        List.of(), annotations, this::dataMovers),
                tool("ecpds_list_transfer_methods",
                        "List the transfer methods (how a host is reached, through a transfer module): module, whether enabled, the restrict and resolve flags, comment and number of hosts that use it (the options are not shown), a page at a time, sorted by name. Filter by part of the text or enabled. hasMore tells "
                                + "whether another page follows (use offset). Needs the permission to open the Transfer Methods page, /do/transfer/method.",
                        Map.of("search", search, "enabled", enabled, "limit", page, "offset", offset),
                        List.of(), annotations, this::transferMethods),
                tool("ecpds_list_transfer_modules",
                        "List the transfer modules (the code a transfer method uses): class, whether enabled and number of methods that use it, a page at a time, sorted by name. Filter by part of the text or enabled. hasMore tells "
                                + "whether another page follows (use offset). Needs the permission to open the Transfer Modules page, /do/transfer/module.",
                        Map.of("search", search, "enabled", enabled, "limit", page, "offset", offset),
                        List.of(), annotations, this::transferModules),
                tool("ecpds_list_policies",
                        "List the policies of the data users: whether enabled, comment and the number of destinations and users each is associated with (the rules are not shown), a page at a time, sorted by name. Filter by part of the text or enabled. hasMore tells "
                                + "whether another page follows (use offset). Needs the permission to open the Policies page, /do/user/policy.",
                        Map.of("search", search, "enabled", enabled, "limit", page, "offset", offset),
                        List.of(), annotations, this::policies),
                tool("ecpds_list_categories",
                        "List the categories of the web users (each gives access to a set of Monitor pages): name, description, whether enabled and the number of resources and web users, a page at a time, sorted by name. Filter by part of the text or enabled. hasMore tells "
                                + "whether another page follows (use offset). Needs the permission to open the Categories page, /do/user/category.",
                        Map.of("search", search, "enabled", enabled, "limit", page, "offset", offset),
                        List.of(), annotations, this::categories),
                tool("ecpds_get_data_file",
                        "Show one data file as the Monitor's Data File page does: its name, source, size and "
                                + "checksum, when it arrived and the product time, the product metadata (stream, type, "
                                + "time, target and the metadata values), who submitted or retrieved it, whether it was "
                                + "deleted or removed, and its transfers: for each the destination, status, times and "
                                + "retries. Only the transfers to destinations the user may read are listed (the others "
                                + "are counted in transfersNotShown), and a transfer's comments only if the token may "
                                + "read failures for its destination. Take the identifier from the Monitor or a "
                                + "transfer. Needs the permission to open the data file page, "
                                + "/do/datafile/datafile/<id>.",
                        Map.of("file", Map.of("type", "integer", "minimum", 1, "maximum", 9999999999L, "description",
                                "Data file identifier")),
                        List.of("file"), annotations, this::dataFile),
                tool("ecpds_get_destination_metadata",
                        "Show the metadata of one destination as the Monitor's destination Metadata page does: "
                                + "contract and organisation details, contacts, comments and operator notes, grouped by "
                                + "field (name, label, type, category and the values with their position), only the "
                                + "fields that have a value. Values of the password type are always shown as ********. "
                                + "Use it for 'who is the contact for this destination?' or 'what is its contract?'. "
                                + "Needs the permission to open the destination's metadata page, "
                                + "/do/transfer/destination/metadata/<destination>.",
                        Map.of("destination", destination), List.of("destination"), annotations,
                        this::destinationMetadata),
                tool("ecpds_get_system_topology",
                        "Show the system as the Monitor's System Topology page does, read live: the Master, the "
                                + "connected Monitors, the database nodes and the Data Movers, each with its host, "
                                + "its network services (plugins with their ports and status), whether it is connected "
                                + "to the Master now and, where configured, its physical location. Takes no "
                                + "arguments. Use it for 'what does the system consist of?' and 'which component is "
                                + "not connected?'. Needs the permission to open the System Topology page, "
                                + "/do/monitoring/topology.",
                        Map.of(), List.of(), annotations, this::systemTopology),
                tool("ecpds_get_live_kpis",
                        "Show how the system is doing now, with the figures of the Live Earth page: the bytes "
                                + "actually transferred in the last 24 hours (total and by host type: Dissemination, "
                                + "Acquisition, Replication, Source, Backup, Proxy), the Data Portal activity (open "
                                + "sessions, upload and download rates), the storage of the Data Movers (used, "
                                + "capacity, percent) and, only while a Live Earth page is open, the transfers in "
                                + "progress (null otherwise, which does not mean that nothing is transferring). Read "
                                + "from the Master's memory; takes no arguments. Use it for 'how much was "
                                + "transferred in the last 24 hours?', 'is the storage filling up?', 'is the Data "
                                + "Portal busy?' and to check an empty traffic report. Needs the permission to open "
                                + "the Live Earth page, /do/monitoring/globe.",
                        Map.of(), List.of(), annotations, this::liveKpis),
                tool("ecpds_list_transfer_groups",
                        "List the transfer groups (the sets of Data Movers that share the storage of the data "
                                + "files), sorted by name, a page at a time: comment, whether enabled, the roles "
                                + "(replicate, filter, backup) and their minimum counts, the cluster and its weight, "
                                + "the number of Data Movers (and how many are enabled) with their names and, for "
                                + "each storage volume, the bytes used and total and the percentage used (leave "
                                + "disk out or false to skip the volumes). Filter by part of the name or comment or "
                                + "enabled. hasMore tells whether another page follows (use offset). Use it for 'is "
                                + "a group running out of space?'. Needs the permission to open the Transfer Groups "
                                + "page, /do/datafile/transfergroup; the volumes also need /do/datafile/diskusage.",
                        Map.of("search", search, "enabled", enabled, "disk", Map.<String, Object> of("type",
                                "boolean", "description", "false to leave out the storage volumes (default true)"),
                                "limit", page, "offset", offset),
                        List.of(), annotations, this::transferGroups),
                tool("ecpds_get_hosts",
                        "Show the hosts of a destination in order of priority: type, whether enabled, the last "
                                + "connection check, the history entries and errors of the last 24 hours and the last error "
                                + "text of the last 7 days. Addresses and options are in ecpds_get_host_properties. Needs the permission to open "
                                + "the unsuccessful-transfers page. Use it when transfers fail or stall to see which host is the problem.",
                        Map.of("destination", destination), List.of("destination"), annotations, this::hosts),
                tool("ecpds_analyze_failures",
                        "Analyse the failures of one destination over a period (the last 24 hours unless from and "
                                + "until are given, at most 3 days, within the last 7 days): the hosts with their errors, "
                                + "first and last error and last delivery; the most frequent error texts with the "
                                + "numbers, addresses and paths replaced; the transfer servers; the errors hour by "
                                + "hour; and plain observations (errors concentrated on one host or one transfer "
                                + "server, every host affected, the hour the share of errors rose). Give host (its "
                                + "name as ecpds_get_hosts shows it) to focus on one host. It states what the history "
                                + "records, never a cause. Needs the permission to open the unsuccessful-transfers "
                                + "page. Start here when transfers to a destination fail, then use "
                                + "ecpds_get_host_properties, ecpds_get_change_log and ecpds_search_source.",
                        Map.of("destination", destination, "from", timestamp, "until", timestamp, "host",
                                Map.of("type", "string", "minLength", 1, "maxLength", 64, "description",
                                        "Name of one host of the destination, to focus on it")),
                        List.of("destination"), annotations, this::analyzeFailures),
                tool("ecpds_get_delivery_trace",
                        "Show what the transfer module reported about the most recent failed delivery attempts of a "
                                + "destination (the last 24 hours unless from and until are given, at most 3 days): "
                                + "the lines of the protocol library (versions, negotiated algorithms, authentication "
                                + "methods offered and tried), the steps with their time in milliseconds, the failure "
                                + "with its causes and the socket statistics (round trip time, congestion window). "
                                + "Give host (its name as ecpds_get_hosts shows it) and/or transfer (the id) to focus, "
                                + "and limit (1 to 10, 3 by default). Recorded by the SFTP, FTP, FTPS, S3, HTTP, WebDAV, GCS, Azure, FDB, Exec and ECauth modules; kept 14 days. Needs the "
                                + "permission to open the unsuccessful-transfers page. Use it after "
                                + "ecpds_analyze_failures points at a host, then compare it with "
                                + "ecpds_get_host_properties and the code (ecpds_search_source).",
                        Map.of("destination", destination, "from", timestamp, "until", timestamp, "host",
                                Map.of("type", "string", "minLength", 1, "maxLength", 64, "description",
                                        "Name of one host of the destination"),
                                "transfer", Map.of("type", "integer", "minimum", 1, "description", "A transfer id"),
                                "limit", Map.of("type", "integer", "minimum", 1, "maximum", 10)),
                        List.of("destination"), annotations, this::deliveryTrace),
                tool("ecpds_get_destination_status", "Get the current status of an authorized destination.",
                        Map.of("destination", destination), List.of("destination"), annotations, this::status),
                tool("ecpds_get_recent_failures",
                        "Get a page of recent failures. The window is at most 24 hours within the last seven days; "
                                + "without from and until it is the last 24 hours, and without limit a page has 20 entries. "
                                + "Times are ISO 8601 in UTC ending in Z; until must not be in the future.",
                        Map.of("destination", destination, "from", timestamp, "until", timestamp, "limit",
                                Map.of("type", "integer", "minimum", 1, "maximum", 100), "cursor",
                                Map.of("type", "string", "maxLength", 512)),
                        List.of("destination"), annotations, this::failures),
                tool("ecpds_diagnose_destination",
                        "Report deterministic observations from destination status and a bounded first page of recorded problems; does not determine causes.",
                        Map.of("destination", destination, "from", timestamp, "until", timestamp, "limit",
                                Map.of("type", "integer", "minimum", 1, "maximum", 100)),
                        List.of("destination"), annotations, this::diagnose));
    }

    private SyncToolSpecification tool(String name, String description, Map<String, Object> properties,
            List<String> required, McpSchema.ToolAnnotations annotations,
            BiFunction<McpSyncServerExchange, McpSchema.CallToolRequest, McpSchema.CallToolResult> handler) {
        var schema = Map.<String, Object> of("type", "object", "properties", properties, "required", required,
                "additionalProperties", false);
        return SyncToolSpecification.builder().tool(McpSchema.Tool.builder().name(name).description(description)
                .inputSchema(schema).annotations(annotations).build()).callHandler(handler).build();
    }

    private McpSchema.CallToolResult destinations(McpSyncServerExchange exchange, McpSchema.CallToolRequest request) {
        // The only tools whose arguments are all optional: a call without any is a valid request for the first page.
        var arguments = request.arguments() == null ? Map.<String, Object> of() : request.arguments();
        return call(exchange, new McpSchema.CallToolRequest(request.name(), arguments),
                Set.of("contains", "country", "active", "status", "badTransfers", "minQueued", "stuckMinutes", "sort",
                        "limit", "cursor"),
                Set.of(OperationalApi.DESTINATION_SCOPE), () -> destinationsData(token(exchange), arguments));
    }

    private McpSchema.CallToolResult overview(McpSyncServerExchange exchange, McpSchema.CallToolRequest request) {
        var arguments = request.arguments() == null ? Map.<String, Object> of() : request.arguments();
        return call(exchange, new McpSchema.CallToolRequest(request.name(), arguments), Set.of(),
                Set.of(OperationalApi.DESTINATION_SCOPE), () -> overviewData(token(exchange)));
    }

    private McpSchema.CallToolResult capabilities(McpSyncServerExchange exchange, McpSchema.CallToolRequest request) {
        var arguments = request.arguments() == null ? Map.<String, Object> of() : request.arguments();
        return call(exchange, new McpSchema.CallToolRequest(request.name(), arguments), Set.of(),
                Set.of(OperationalApi.DESTINATION_SCOPE), () -> capabilitiesData(token(exchange)));
    }

    private McpSchema.CallToolResult assistantConfig(McpSyncServerExchange exchange,
            McpSchema.CallToolRequest request) {
        var arguments = request.arguments() == null ? Map.<String, Object> of() : request.arguments();
        return call(exchange, new McpSchema.CallToolRequest(request.name(), arguments), Set.of(),
                Set.of(OperationalApi.DESTINATION_SCOPE), this::assistantConfigData);
    }

    /** The assistant configuration served to the applications. */
    Map<String, Object> assistantConfigData() {
        return assistantConfig.body();
    }

    /** The tools each family of the capabilities opens; the documentation tools need no permission. */
    static final Map<String, List<String>> FEATURE_TOOLS = Map.ofEntries(
            Map.entry("overview", List.of("ecpds_get_overview")),
            Map.entry("destinations",
                    List.of("ecpds_list_destinations", "ecpds_get_destination_status", "ecpds_get_queue",
                            "ecpds_search_transfers", "ecpds_get_transfer", "ecpds_get_destination_properties",
                            "ecpds_get_host_properties", "ecpds_get_destination_metadata",
                            "ecpds_get_destination_traffic", "ecpds_get_change_log", "ecpds_get_acquisition")),
            Map.entry("failures",
                    List.of("ecpds_get_recent_failures", "ecpds_get_hosts", "ecpds_analyze_failures",
                            "ecpds_get_delivery_trace", "ecpds_diagnose_destination")),
            Map.entry("traffic", List.of("ecpds_get_global_traffic")),
            Map.entry("dataUsers", List.of("ecpds_list_data_users", "ecpds_get_data_user", "ecpds_get_portal_traffic",
                    "ecpds_get_data_user_properties")),
            Map.entry("webUsers", List.of("ecpds_list_web_users", "ecpds_get_web_user")),
            Map.entry("apiClients", List.of("ecpds_list_api_clients", "ecpds_get_api_client")),
            Map.entry("webUserEvents", List.of("ecpds_list_web_user_events", "ecpds_rank_web_user_events")),
            Map.entry("dataEvents", List.of("ecpds_list_data_events", "ecpds_rank_data_events")),
            Map.entry("apiEvents", List.of("ecpds_list_api_events", "ecpds_rank_api_events")),
            Map.entry("products", List.of("ecpds_get_product_summary", "ecpds_get_product_steps")),
            Map.entry("hosts", List.of("ecpds_list_hosts", "ecpds_get_host_settings", "ecpds_get_host_destinations")),
            Map.entry("dataMovers", List.of("ecpds_list_data_movers")),
            Map.entry("transferGroups", List.of("ecpds_list_transfer_groups")),
            Map.entry("topology", List.of("ecpds_get_system_topology")),
            Map.entry("liveKpis", List.of("ecpds_get_live_kpis")),
            Map.entry("transferMethods", List.of("ecpds_list_transfer_methods")),
            Map.entry("transferModules", List.of("ecpds_list_transfer_modules")),
            Map.entry("policies", List.of("ecpds_list_policies")),
            Map.entry("categories", List.of("ecpds_list_categories")),
            Map.entry("dataFile", List.of("ecpds_get_data_file")));

    /** The capabilities of the token's owner, with the names of the tools that can be called. */
    @SuppressWarnings("unchecked")
    Map<String, Object> capabilitiesData(String token) {
        var data = new java.util.LinkedHashMap<>(operations.query(token, OperationalApi.CAPABILITIES, Map.of(),
                correlation()));
        var features = data.get("features") instanceof Map<?, ?> map ? (Map<String, Object>) map
                : Map.<String, Object> of();
        var names = new java.util.TreeSet<String>();
        names.add("ecpds_get_capabilities");
        names.add("ecpds_get_assistant_config");
        names.add("ecpds_get_option_help");
        for (var entry : FEATURE_TOOLS.entrySet()) {
            if (Boolean.TRUE.equals(features.get(entry.getKey())))
                names.addAll(entry.getValue());
        }
        if (knowledge)
            names.addAll(List.of("ecpds_list_documentation", "ecpds_read_documentation", "ecpds_search_documentation",
                    "ecpds_search_source"));
        data.put("tools", new java.util.ArrayList<>(names));
        data.put("assistant", Map.of("enabled", true, "configVersion", assistantConfig.version()));
        return data;
    }

    private McpSchema.CallToolResult queue(McpSyncServerExchange exchange, McpSchema.CallToolRequest request) {
        return call(exchange, request, Set.of("destination"), Set.of(OperationalApi.DESTINATION_SCOPE),
                () -> queueData(token(exchange), request.arguments()));
    }

    private McpSchema.CallToolResult search(McpSyncServerExchange exchange, McpSchema.CallToolRequest request) {
        return call(exchange, request,
                Set.of("destination", "from", "until", "target", "status", "limit", "cursor"),
                Set.of(OperationalApi.DESTINATION_SCOPE), () -> searchData(token(exchange), request.arguments()));
    }

    private McpSchema.CallToolResult transfer(McpSyncServerExchange exchange, McpSchema.CallToolRequest request) {
        return call(exchange, request, Set.of("destination", "transfer"), Set.of(OperationalApi.DESTINATION_SCOPE),
                () -> transferData(token(exchange), request.arguments()));
    }

    private McpSchema.CallToolResult destinationProperties(McpSyncServerExchange exchange,
            McpSchema.CallToolRequest request) {
        return call(exchange, request, Set.of("destination"), Set.of(OperationalApi.DESTINATION_SCOPE),
                () -> propertiesData(token(exchange), request.arguments()));
    }

    private McpSchema.CallToolResult hostProperties(McpSyncServerExchange exchange,
            McpSchema.CallToolRequest request) {
        return call(exchange, request, Set.of("destination"), Set.of(OperationalApi.DESTINATION_SCOPE),
                () -> hostPropertiesData(token(exchange), request.arguments()));
    }

    private McpSchema.CallToolResult destinationTraffic(McpSyncServerExchange exchange,
            McpSchema.CallToolRequest request) {
        return call(exchange, request, Set.of("destination", "days"), Set.of(OperationalApi.DESTINATION_SCOPE),
                () -> destinationTrafficData(token(exchange), request.arguments()));
    }

    private McpSchema.CallToolResult changes(McpSyncServerExchange exchange, McpSchema.CallToolRequest request) {
        return call(exchange, request, Set.of("destination", "days", "limit"),
                Set.of(OperationalApi.DESTINATION_SCOPE), () -> changesData(token(exchange), request.arguments()));
    }

    private McpSchema.CallToolResult acquisition(McpSyncServerExchange exchange, McpSchema.CallToolRequest request) {
        return call(exchange, request, Set.of("destination", "limit"), Set.of(OperationalApi.DESTINATION_SCOPE),
                () -> acquisitionData(token(exchange), request.arguments()));
    }

    private McpSchema.CallToolResult portalTraffic(McpSyncServerExchange exchange,
            McpSchema.CallToolRequest request) {
        return call(exchange, request, Set.of("user", "days"), Set.of(OperationalApi.DESTINATION_SCOPE),
                () -> portalTrafficData(token(exchange), request.arguments()));
    }

    private McpSchema.CallToolResult webUserEvents(McpSyncServerExchange exchange, McpSchema.CallToolRequest request) {
        return list(exchange, request, WEB_EVENT_KEYS, OperationalApi.WEB_USER_EVENTS);
    }

    private McpSchema.CallToolResult webUserEventRanking(McpSyncServerExchange exchange,
            McpSchema.CallToolRequest request) {
        return list(exchange, request, WEB_RANK_KEYS, OperationalApi.WEB_USER_EVENT_RANKING);
    }

    private McpSchema.CallToolResult dataEvents(McpSyncServerExchange exchange, McpSchema.CallToolRequest request) {
        return list(exchange, request, DATA_EVENT_KEYS, OperationalApi.DATA_EVENTS);
    }

    private McpSchema.CallToolResult dataEventRanking(McpSyncServerExchange exchange,
            McpSchema.CallToolRequest request) {
        return list(exchange, request, DATA_RANK_KEYS, OperationalApi.DATA_EVENT_RANKING);
    }

    private McpSchema.CallToolResult apiEvents(McpSyncServerExchange exchange, McpSchema.CallToolRequest request) {
        return list(exchange, request, API_EVENT_KEYS, OperationalApi.API_EVENTS);
    }

    private McpSchema.CallToolResult apiEventRanking(McpSyncServerExchange exchange,
            McpSchema.CallToolRequest request) {
        return list(exchange, request, API_RANK_KEYS, OperationalApi.API_EVENT_RANKING);
    }

    private McpSchema.CallToolResult productSteps(McpSyncServerExchange exchange, McpSchema.CallToolRequest request) {
        return list(exchange, request, PRODUCT_STEP_KEYS, OperationalApi.PRODUCT_STEPS);
    }

    private McpSchema.CallToolResult productSummary(McpSyncServerExchange exchange,
            McpSchema.CallToolRequest request) {
        return list(exchange, request, PRODUCT_SUMMARY_KEYS, OperationalApi.PRODUCT_SUMMARY);
    }

    private McpSchema.CallToolResult transferMethods(McpSyncServerExchange exchange,
            McpSchema.CallToolRequest request) {
        return list(exchange, request, CONFIGURATION_KEYS, OperationalApi.TRANSFER_METHODS);
    }

    private McpSchema.CallToolResult transferModules(McpSyncServerExchange exchange,
            McpSchema.CallToolRequest request) {
        return list(exchange, request, CONFIGURATION_KEYS, OperationalApi.TRANSFER_MODULES);
    }

    private McpSchema.CallToolResult policies(McpSyncServerExchange exchange, McpSchema.CallToolRequest request) {
        return list(exchange, request, CONFIGURATION_KEYS, OperationalApi.POLICIES);
    }

    private McpSchema.CallToolResult categories(McpSyncServerExchange exchange, McpSchema.CallToolRequest request) {
        return list(exchange, request, CONFIGURATION_KEYS, OperationalApi.CATEGORIES);
    }

    private McpSchema.CallToolResult dataFile(McpSyncServerExchange exchange, McpSchema.CallToolRequest request) {
        return call(exchange, request, Set.of("file"), Set.of(OperationalApi.DESTINATION_SCOPE),
                () -> dataFileData(token(exchange), request.arguments()));
    }

    Map<String, Object> dataFileData(String token, Map<String, Object> args) {
        if (!(args.get("file") instanceof Number number) || number.doubleValue() != number.longValue()
                || number.longValue() < 1 || number.longValue() > 9_999_999_999L)
            throw new IllegalArgumentException();
        return operations.query(token, OperationalApi.DATA_FILE, Map.of("file", number.longValue()), correlation());
    }

    private McpSchema.CallToolResult destinationMetadata(McpSyncServerExchange exchange,
            McpSchema.CallToolRequest request) {
        return call(exchange, request, Set.of("destination"), Set.of(OperationalApi.DESTINATION_SCOPE),
                () -> destinationMetadataData(token(exchange), request.arguments()));
    }

    Map<String, Object> destinationMetadataData(String token, Map<String, Object> args) {
        return operations.query(token, OperationalApi.DESTINATION_METADATA,
                Map.of("destination", destination(args)), correlation());
    }

    private McpSchema.CallToolResult systemTopology(McpSyncServerExchange exchange,
            McpSchema.CallToolRequest request) {
        return list(exchange, request, Set.of(), OperationalApi.TOPOLOGY);
    }

    private McpSchema.CallToolResult liveKpis(McpSyncServerExchange exchange, McpSchema.CallToolRequest request) {
        return list(exchange, request, Set.of(), OperationalApi.LIVE_KPIS);
    }

    private McpSchema.CallToolResult hostList(McpSyncServerExchange exchange, McpSchema.CallToolRequest request) {
        return list(exchange, request, HOST_KEYS, OperationalApi.HOST_LIST);
    }

    private McpSchema.CallToolResult optionHelp(McpSyncServerExchange exchange, McpSchema.CallToolRequest request) {
        return call(exchange, request, Set.of("option"), Set.of(OperationalApi.DESTINATION_SCOPE),
                () -> optionHelpData(token(exchange), request.arguments()));
    }

    Map<String, Object> optionHelpData(String token, Map<String, Object> args) {
        if (!(args.get("option") instanceof String name) || !name.matches("[A-Za-z][A-Za-z0-9._-]{0,99}"))
            throw new IllegalArgumentException();
        return operations.query(token, OperationalApi.OPTION_HELP, Map.of("option", name), correlation());
    }

    private McpSchema.CallToolResult hostDestinations(McpSyncServerExchange exchange,
            McpSchema.CallToolRequest request) {
        return call(exchange, request, Set.of("host"), Set.of(OperationalApi.DESTINATION_SCOPE),
                () -> hostDestinationsData(token(exchange), request.arguments()));
    }

    Map<String, Object> hostDestinationsData(String token, Map<String, Object> args) {
        if (!(args.get("host") instanceof Number number) || number.doubleValue() != number.longValue()
                || number.longValue() < 1 || number.longValue() > 999_999_999_999_999L)
            throw new IllegalArgumentException();
        return operations.query(token, OperationalApi.HOST_DESTINATIONS, Map.of("host", number.longValue()),
                correlation());
    }

    private McpSchema.CallToolResult hostSettings(McpSyncServerExchange exchange, McpSchema.CallToolRequest request) {
        return call(exchange, request, Set.of("host"), Set.of(OperationalApi.DESTINATION_SCOPE),
                () -> hostSettingsData(token(exchange), request.arguments()));
    }

    Map<String, Object> hostSettingsData(String token, Map<String, Object> args) {
        if (!(args.get("host") instanceof Number number) || number.doubleValue() != number.longValue()
                || number.longValue() < 1 || number.longValue() > 999_999_999_999_999L)
            throw new IllegalArgumentException();
        return operations.query(token, OperationalApi.HOST_SETTINGS, Map.of("host", number.longValue()), correlation());
    }

    private McpSchema.CallToolResult dataMovers(McpSyncServerExchange exchange, McpSchema.CallToolRequest request) {
        return list(exchange, request, MOVER_KEYS, OperationalApi.MOVERS);
    }

    private McpSchema.CallToolResult transferGroups(McpSyncServerExchange exchange,
            McpSchema.CallToolRequest request) {
        return list(exchange, request, TRANSFER_GROUP_KEYS, OperationalApi.TRANSFER_GROUPS);
    }

    private McpSchema.CallToolResult dataUsers(McpSyncServerExchange exchange, McpSchema.CallToolRequest request) {
        return list(exchange, request, DATA_USER_KEYS, OperationalApi.DATA_USERS);
    }

    private McpSchema.CallToolResult webUsers(McpSyncServerExchange exchange, McpSchema.CallToolRequest request) {
        return list(exchange, request, WEB_USER_KEYS, OperationalApi.WEB_USERS);
    }

    private McpSchema.CallToolResult apiClients(McpSyncServerExchange exchange, McpSchema.CallToolRequest request) {
        return list(exchange, request, API_CLIENT_KEYS, OperationalApi.API_CLIENTS);
    }

    /** The tools whose arguments are all optional: a call without any is a valid request for the first page. */
    private McpSchema.CallToolResult list(McpSyncServerExchange exchange, McpSchema.CallToolRequest request,
            Set<String> keys, String operation) {
        var arguments = request.arguments() == null ? Map.<String, Object> of() : request.arguments();
        return call(exchange, new McpSchema.CallToolRequest(request.name(), arguments), keys,
                Set.of(OperationalApi.DESTINATION_SCOPE),
                () -> listData(token(exchange), operation, arguments, keys));
    }

    /** One page of data users, web users or API clients; the arguments are checked here. */
    Map<String, Object> listData(String token, String operation, Map<String, Object> args, Set<String> keys) {
        return operations.query(token, operation, listQuery(args, keys), correlation());
    }

    static final Set<String> DATA_USER_KEYS = Set.of("search", "country", "destination", "enabled", "limit", "offset");
    static final Set<String> WEB_USER_KEYS = Set.of("search", "category", "enabled", "limit", "offset");
    static final Set<String> API_CLIENT_KEYS = Set.of("search", "enabled", "limit", "offset");
    static final Set<String> WEB_EVENT_KEYS = Set.of("user", "search", "failed", "from", "until", "limit", "cursor");
    static final Set<String> WEB_RANK_KEYS = Set.of("by", "user", "from", "until", "limit");
    static final Set<String> DATA_EVENT_KEYS = Set.of("user", "destination", "protocol", "upload", "search", "from",
            "until", "limit", "cursor");
    static final Set<String> DATA_RANK_KEYS = Set.of("by", "metric", "user", "destination", "protocol", "upload",
            "from", "until", "limit");
    static final Set<String> API_EVENT_KEYS = Set.of("client", "success", "service", "search", "from", "until", "limit",
            "cursor");
    static final Set<String> CONFIGURATION_KEYS = Set.of("search", "enabled", "limit", "offset");
    static final Set<String> HOST_KEYS = Set.of("search", "type", "network", "enabled", "hasLocation", "withErrors", "limit",
            "offset");
    static final Set<String> MOVER_KEYS = Set.of("search", "group", "enabled", "limit", "offset");
    static final Set<String> TRANSFER_GROUP_KEYS = Set.of("search", "enabled", "disk", "limit", "offset");
    static final Set<String> PRODUCT_STEP_KEYS = Set.of("product", "time", "type", "step", "status", "late", "from",
            "until", "limit", "cursor");
    static final Set<String> PRODUCT_SUMMARY_KEYS = Set.of("product", "time", "type", "from", "until", "limit",
            "offset");
    static final Set<String> API_RANK_KEYS = Set.of("by", "client", "success", "service", "from", "until", "limit");

    Map<String, Object> dataUserPropertiesData(String token, Map<String, Object> args) {
        return operations.query(token, OperationalApi.DATA_USER_PROPERTIES, Map.of("user", user(args)), correlation());
    }

    Map<String, Object> webUserData(String token, Map<String, Object> args) {
        return operations.query(token, OperationalApi.WEB_USER, Map.of("user", user(args)), correlation());
    }

    Map<String, Object> apiClientData(String token, Map<String, Object> args) {
        return operations.query(token, OperationalApi.API_CLIENT, Map.of("client", client(args)), correlation());
    }

    /** The arguments of a list, checked: text up to 64 characters, true or false, and whole numbers in range. */
    private static Map<String, Object> listQuery(Map<String, Object> args, Set<String> keys) {
        var query = new java.util.HashMap<String, Object>();
        for (String key : keys) {
            if (!args.containsKey(key))
                continue;
            switch (key) {
            case "enabled", "failed", "upload", "success", "late", "disk", "hasLocation", "withErrors" -> query.put(key,
                    bool(args, key));
            case "step" -> query.put(key, bounded(args, key, 0, 1_000_000));
            case "limit" -> query.put(key, bounded(args, key, 1, 100));
            case "offset" -> query.put(key, bounded(args, key, 0, 100_000));
            case "from", "until" -> {
                var text = optionalString(args, key, 40);
                try {
                    java.time.Instant.parse(text);
                } catch (java.time.format.DateTimeParseException invalid) {
                    throw new IllegalArgumentException();
                }
                query.put(key, text);
            }
            case "cursor" -> {
                var text = optionalString(args, key, 512);
                if (!text.matches("[A-Za-z0-9_-]+"))
                    throw new IllegalArgumentException();
                query.put(key, text);
            }
            case "by", "metric" -> {
                var text = optionalString(args, key, 16);
                if (!text.matches("[a-z]+"))
                    throw new IllegalArgumentException();
                query.put(key, text);
            }
            default -> query.put(key, optionalString(args, key, 64));
            }
        }
        return query;
    }

    private McpSchema.CallToolResult dataUserProperties(McpSyncServerExchange exchange,
            McpSchema.CallToolRequest request) {
        return call(exchange, request, Set.of("user"), Set.of(OperationalApi.DESTINATION_SCOPE),
                () -> dataUserPropertiesData(token(exchange), request.arguments()));
    }

    private McpSchema.CallToolResult webUser(McpSyncServerExchange exchange, McpSchema.CallToolRequest request) {
        return call(exchange, request, Set.of("user"), Set.of(OperationalApi.DESTINATION_SCOPE),
                () -> webUserData(token(exchange), request.arguments()));
    }

    private McpSchema.CallToolResult apiClient(McpSyncServerExchange exchange, McpSchema.CallToolRequest request) {
        return call(exchange, request, Set.of("client"), Set.of(OperationalApi.DESTINATION_SCOPE),
                () -> apiClientData(token(exchange), request.arguments()));
    }

    private static String client(Map<String, Object> args) {
        String value = string(args, "client", 128);
        if (!value.matches("[A-Za-z0-9_][A-Za-z0-9_.@+=-]{0,127}"))
            throw new IllegalArgumentException();
        return value;
    }

    private McpSchema.CallToolResult dataUser(McpSyncServerExchange exchange, McpSchema.CallToolRequest request) {
        return call(exchange, request, Set.of("user"), Set.of(OperationalApi.DESTINATION_SCOPE),
                () -> dataUserData(token(exchange), request.arguments()));
    }

    private McpSchema.CallToolResult globalTraffic(McpSyncServerExchange exchange,
            McpSchema.CallToolRequest request) {
        return call(exchange, request, Set.of("days"), Set.of(OperationalApi.DESTINATION_SCOPE),
                () -> globalTrafficData(token(exchange), request.arguments()));
    }

    private McpSchema.CallToolResult analyzeFailures(McpSyncServerExchange exchange,
            McpSchema.CallToolRequest request) {
        return call(exchange, request, Set.of("destination", "from", "until", "host"),
                Set.of(OperationalApi.FAILURE_SCOPE), () -> failureAnalysisData(token(exchange), request.arguments()));
    }

    private McpSchema.CallToolResult deliveryTrace(McpSyncServerExchange exchange, McpSchema.CallToolRequest request) {
        return call(exchange, request, Set.of("destination", "from", "until", "host", "transfer", "limit"),
                Set.of(OperationalApi.FAILURE_SCOPE), () -> deliveryTraceData(token(exchange), request.arguments()));
    }

    private McpSchema.CallToolResult hosts(McpSyncServerExchange exchange, McpSchema.CallToolRequest request) {
        return call(exchange, request, Set.of("destination"), Set.of(OperationalApi.FAILURE_SCOPE),
                () -> hostsData(token(exchange), request.arguments()));
    }

    Map<String, Object> overviewData(String token) {
        return operations.query(token, OperationalApi.OVERVIEW, Map.of(), correlation());
    }

    Map<String, Object> queueData(String token, Map<String, Object> args) {
        return operations.query(token, OperationalApi.QUEUE, Map.of("destination", destination(args)), correlation());
    }

    Map<String, Object> propertiesData(String token, Map<String, Object> args) {
        return operations.query(token, OperationalApi.PROPERTIES, Map.of("destination", destination(args)),
                correlation());
    }

    Map<String, Object> hostPropertiesData(String token, Map<String, Object> args) {
        return operations.query(token, OperationalApi.HOST_PROPERTIES, Map.of("destination", destination(args)),
                correlation());
    }

    /** The destination and the optional whole-number arguments, checked. */
    private static Map<String, Object> checked(Map<String, Object> args, boolean forDestination, String... numbers) {
        var query = new java.util.HashMap<String, Object>();
        if (forDestination)
            query.put("destination", destination(args));
        for (String key : numbers) {
            if (args.containsKey(key)) {
                int max = key.equals("days") ? 365 : key.equals("limit") ? 100 : 0;
                query.put(key, bounded(args, key, 1, max));
            }
        }
        return query;
    }

    private static Map<String, Object> days(int max, String description) {
        return Map.of("type", "integer", "minimum", 1, "maximum", max, "description", description);
    }

    private static String user(Map<String, Object> args) {
        String value = string(args, "user", 128);
        if (!value.matches("[A-Za-z0-9_][A-Za-z0-9_.@+=-]{0,127}"))
            throw new IllegalArgumentException();
        return value;
    }

    Map<String, Object> destinationTrafficData(String token, Map<String, Object> args) {
        return operations.query(token, OperationalApi.DESTINATION_TRAFFIC, checked(args, true, "days"), correlation());
    }

    Map<String, Object> changesData(String token, Map<String, Object> args) {
        var query = checked(args, true, "days", "limit");
        if (query.get("limit") instanceof Integer limit && limit > 50)
            throw new IllegalArgumentException();
        return operations.query(token, OperationalApi.CHANGES, query, correlation());
    }

    Map<String, Object> acquisitionData(String token, Map<String, Object> args) {
        return operations.query(token, OperationalApi.ACQUISITION, checked(args, true, "limit"), correlation());
    }

    Map<String, Object> portalTrafficData(String token, Map<String, Object> args) {
        var query = checked(args, false, "days");
        query.put("user", user(args));
        return operations.query(token, OperationalApi.PORTAL_TRAFFIC, query, correlation());
    }

    Map<String, Object> dataUserData(String token, Map<String, Object> args) {
        return operations.query(token, OperationalApi.DATA_USER, Map.of("user", user(args)), correlation());
    }

    Map<String, Object> globalTrafficData(String token, Map<String, Object> args) {
        var query = checked(args, false, "days");
        if (query.get("days") instanceof Integer days && days > 90)
            throw new IllegalArgumentException();
        return operations.query(token, OperationalApi.GLOBAL_TRAFFIC, query, correlation());
    }

    Map<String, Object> failureAnalysisData(String token, Map<String, Object> args) {
        if (args.containsKey("from") != args.containsKey("until"))
            throw new IllegalArgumentException();
        var query = new java.util.HashMap<String, Object>();
        query.put("destination", destination(args));
        if (args.containsKey("from")) {
            query.put("from", string(args, "from", 64));
            query.put("until", string(args, "until", 64));
        }
        if (args.containsKey("host"))
            query.put("host", string(args, "host", 64));
        return operations.query(token, OperationalApi.FAILURE_ANALYSIS, query, correlation());
    }

    Map<String, Object> deliveryTraceData(String token, Map<String, Object> args) {
        if (args.containsKey("from") != args.containsKey("until"))
            throw new IllegalArgumentException();
        var query = new java.util.HashMap<String, Object>();
        query.put("destination", destination(args));
        if (args.containsKey("from")) {
            query.put("from", string(args, "from", 64));
            query.put("until", string(args, "until", 64));
        }
        if (args.containsKey("host"))
            query.put("host", string(args, "host", 64));
        if (args.get("transfer") instanceof Number number)
            query.put("transfer", number.longValue());
        else if (args.containsKey("transfer"))
            throw new IllegalArgumentException();
        if (args.get("limit") instanceof Number number)
            query.put("limit", number.intValue());
        else if (args.containsKey("limit"))
            throw new IllegalArgumentException();
        return operations.query(token, OperationalApi.DELIVERY_TRACE, query, correlation());
    }

    Map<String, Object> hostsData(String token, Map<String, Object> args) {
        return operations.query(token, OperationalApi.HOSTS, Map.of("destination", destination(args)), correlation());
    }

    Map<String, Object> transferData(String token, Map<String, Object> args) {
        if (!(args.get("transfer") instanceof Number number) || number.doubleValue() != number.longValue()
                || number.longValue() < 1)
            throw new IllegalArgumentException();
        return operations.query(token, OperationalApi.TRANSFER,
                Map.of("destination", destination(args), "transfer", number.longValue()), correlation());
    }

    /** Without from and until the search covers the last 24 hours; with only one of them it is refused. */
    Map<String, Object> searchData(String token, Map<String, Object> args) {
        if (args.containsKey("from") != args.containsKey("until"))
            throw new IllegalArgumentException();
        var now = Instant.now();
        var query = new java.util.HashMap<String, Object>();
        query.put("destination", destination(args));
        query.put("from", args.containsKey("from") ? string(args, "from", 64) : now.minus(Duration.ofDays(1)).toString());
        query.put("until", args.containsKey("until") ? string(args, "until", 64) : now.toString());
        query.put("target", args.containsKey("target") ? optionalString(args, "target", 128) : "");
        var status = args.containsKey("status") ? string(args, "status", 4).toUpperCase(java.util.Locale.ROOT) : "";
        if (!status.matches("[A-Z]{0,4}"))
            throw new IllegalArgumentException();
        query.put("status", status);
        int limit = 25;
        if (args.containsKey("limit")) {
            if (!(args.get("limit") instanceof Number number) || number.doubleValue() != number.intValue()
                    || number.intValue() < 1 || number.intValue() > 100)
                throw new IllegalArgumentException();
            limit = number.intValue();
        }
        query.put("limit", limit);
        if (args.containsKey("cursor")) {
            var cursor = string(args, "cursor", 512);
            if (!cursor.matches("[A-Za-z0-9_-]+"))
                throw new IllegalArgumentException();
            query.put("cursor", cursor);
        }
        Instant.parse((String) query.get("from"));
        Instant.parse((String) query.get("until"));
        return operations.query(token, OperationalApi.TRANSFERS, query, correlation());
    }

    Map<String, Object> destinationsData(String token, Map<String, Object> args) {
        var contains = args.containsKey("contains") ? optionalString(args, "contains", 64) : "";
        if (!contains.matches("[A-Za-z0-9._-]{0,64}"))
            throw new IllegalArgumentException();
        Boolean active = args.containsKey("active") ? bool(args, "active") : null;
        var status = args.containsKey("status") ? string(args, "status", 16) : "";
        if (!status.matches("[A-Za-z]{0,16}"))
            throw new IllegalArgumentException();
        var bad = args.containsKey("badTransfers") && bool(args, "badTransfers");
        var country = args.containsKey("country") ? string(args, "country", 2) : "";
        if (!country.matches("[A-Za-z]{0,2}") || country.length() == 1)
            throw new IllegalArgumentException();
        int minQueued = args.containsKey("minQueued") ? bounded(args, "minQueued", 1, 10_000_000) : 0;
        int stuckMinutes = args.containsKey("stuckMinutes") ? bounded(args, "stuckMinutes", 1, 525_600) : 0;
        var sort = OperationalApi.Sort.NAME;
        if (args.containsKey("sort")) {
            try {
                sort = OperationalApi.Sort.valueOf(string(args, "sort", 8).toUpperCase(java.util.Locale.ROOT));
            } catch (IllegalArgumentException invalid) {
                throw new IllegalArgumentException();
            }
        }
        int limit = 100;
        if (args.containsKey("limit")) {
            if (!(args.get("limit") instanceof Number number) || number.doubleValue() != number.intValue()
                    || number.intValue() < 1 || number.intValue() > 500)
                throw new IllegalArgumentException();
            limit = number.intValue();
        }
        String cursor = args.containsKey("cursor") ? string(args, "cursor", 512) : null;
        if (cursor != null && !cursor.matches("[A-Za-z0-9_-]+"))
            throw new IllegalArgumentException();
        var page = operations.listDestinations(token, new OperationalApi.DestinationFilter(contains, country, active, status, bad,
                minQueued, stuckMinutes, sort), limit, cursor, correlation());
        var items = new ArrayList<Map<String, Object>>();
        for (var entry : page.destinations()) {
            var item = new LinkedHashMap<String, Object>();
            item.put("destination", entry.destination());
            item.put("active", entry.active());
            item.put("schedulerStatus", entry.schedulerStatus() == null ? "" : entry.schedulerStatus());
            item.put("userStatus", entry.userStatus() == null ? "" : entry.userStatus());
            item.put("country", entry.country() == null ? "" : entry.country());
            item.put("queued", entry.queued());
            item.put("transferring", entry.transferring());
            item.put("oldestDueQueuedSeconds", entry.oldestDueSeconds());
            item.put("badTransferCount", entry.badTransferCount());
            item.put("badTransfers", entry.badTransfers());
            item.put("failuresReadable", entry.failuresReadable());
            items.add(item);
        }
        var result = new LinkedHashMap<String, Object>();
        result.put("destinations", items);
        result.put("returned", items.size());
        result.put("total", page.total());
        if (page.nextCursor() != null)
            result.put("nextCursor", page.nextCursor());
        result.put("truncated", page.truncated());
        result.put("observedAt", page.observedAt().toString());
        result.put("build", page.build());
        return result;
    }

    private McpSchema.CallToolResult status(McpSyncServerExchange exchange, McpSchema.CallToolRequest request) {
        return call(exchange, request, Set.of("destination"), Set.of(OperationalApi.DESTINATION_SCOPE),
                () -> statusData(token(exchange), request.arguments()));
    }

    private McpSchema.CallToolResult failures(McpSyncServerExchange exchange, McpSchema.CallToolRequest request) {
        return call(exchange, request, Set.of("destination", "from", "until", "limit", "cursor"),
                Set.of(OperationalApi.FAILURE_SCOPE), () -> failureData(token(exchange), request.arguments()));
    }

    private McpSchema.CallToolResult diagnose(McpSyncServerExchange exchange, McpSchema.CallToolRequest request) {
        return call(exchange, request, Set.of("destination", "from", "until", "limit"),
                Set.of(OperationalApi.DESTINATION_SCOPE, OperationalApi.FAILURE_SCOPE),
                () -> diagnosisData(token(exchange), request.arguments()));
    }

    Map<String, Object> diagnosisData(String token, Map<String, Object> args) {
        var failures = failureData(token, args);
        if (Thread.currentThread().isInterrupted())
            throw new OperationalApi.ApiException(OperationalApi.Error.TIMEOUT);
        var status = statusData(token, args);
        var destination = destination(args);
        if (!destination.equals(status.get("destination")) || !destination.equals(failures.get("destination")))
            throw new OperationalApi.ApiException(OperationalApi.Error.UNAVAILABLE);
        var problems = (List<?>) failures.get("problems");
        var documentation = new ArrayList<String>(List.of("docs/monitor-ui/data-transfers.md",
                "docs/architecture/data-transfer-lifecycle.md"));
        if (!Boolean.TRUE.equals(status.get("active")))
            documentation.add("docs/monitor-ui/destinations.md");
        if (!problems.isEmpty())
            documentation.add("docs/monitor-ui/hosts.md");
        return Map.of("destination", destination, "status", status, "failures", failures, "documentation",
                documentation, "checks",
                List.of(Boolean.TRUE.equals(status.get("active")) ? "DESTINATION_ACTIVE" : "DESTINATION_INACTIVE",
                        problems.isEmpty() ? "NO_RECORDED_PROBLEMS_IN_PAGE" : "RECORDED_PROBLEMS_IN_PAGE"),
                "next",
                List.of("ecpds_get_queue shows the backlog and ecpds_get_hosts which host has errors.",
                        "ecpds_get_transfer shows the history of one transferId; ecpds_read_documentation reads the "
                                + "paths in documentation."),
                "limitations",
                List.of("Status and failures are separate observations, not an atomic snapshot.",
                        "The failures page is bounded and may be truncated; see its coverage and nextCursor.",
                        "Recorded problems are not a complete attempt history and do not establish cause or health."));
    }

    Map<String, Object> statusData(String token, Map<String, Object> args) {
        var data = operations.destinationStatus(token, destination(args), correlation());
        return Map.of("destination", data.destination(), "active", data.active(), "schedulerStatus",
                data.schedulerStatus(), "observedAt", data.observedAt().toString(), "build", data.build());
    }

    /** An argument the caller got wrong, with what to change: shown to the caller so that it can correct itself. */
    static final class InvalidArgument extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;

        InvalidArgument(String reason) {
            super(reason);
        }
    }

    /** The entries of a page of failures when the caller gives no limit. */
    static final int DEFAULT_FAILURE_LIMIT = 20;

    private static Instant windowTime(Map<String, Object> args, String key, Instant now) {
        try {
            return Instant.parse(string(args, key, 64));
        } catch (RuntimeException e) {
            throw new InvalidArgument(key + " must be an ISO 8601 time in UTC ending in Z, for example "
                    + now.truncatedTo(java.time.temporal.ChronoUnit.SECONDS) + " (now)");
        }
    }

    /**
     * The window and the limit of a page of failures. Without {@code from} and {@code until} the window is the last 24
     * hours; without {@code limit} a page has 20 entries. A mistake is explained, with the time of the server.
     */
    Map<String, Object> failureData(String token, Map<String, Object> args) {
        var now = Instant.now();
        var stamp = now.truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        boolean hasFrom = args.get("from") != null, hasUntil = args.get("until") != null;
        String cursor = args.containsKey("cursor") ? string(args, "cursor", 512) : null;
        if (cursor != null && !cursor.matches("[A-Za-z0-9_-]+"))
            throw new InvalidArgument("cursor must be the nextCursor of the previous page");
        if (cursor != null && !(hasFrom && hasUntil))
            throw new InvalidArgument("with a cursor, give the same from and until as for the first page "
                    + "(the first page returns them)");
        var until = hasUntil ? windowTime(args, "until", now) : stamp;
        var from = hasFrom ? windowTime(args, "from", now) : until.minus(Duration.ofHours(24));
        if (!from.isBefore(until))
            throw new InvalidArgument("from must be before until (now is " + stamp + ")");
        if (Duration.between(from, until).compareTo(Duration.ofDays(1)) > 0)
            throw new InvalidArgument("the window must be at most 24 hours: use a from less than 24 hours before until "
                    + "(now is " + stamp + ")");
        if (from.isBefore(now.minus(Duration.ofDays(7))))
            throw new InvalidArgument("from must be within the last 7 days (now is " + stamp + ")");
        if (until.isAfter(now.plusSeconds(30)))
            throw new InvalidArgument("until is in the future: it must not be later than now (" + stamp + ")");
        int limit = DEFAULT_FAILURE_LIMIT;
        if (args.get("limit") != null) {
            if (!(args.get("limit") instanceof Number number) || number.doubleValue() != number.intValue()
                    || number.intValue() < 1 || number.intValue() > 100)
                throw new InvalidArgument("limit must be a whole number from 1 to 100");
            limit = number.intValue();
        }
        var page = operations.recentFailures(token, destination(args), from, until, limit, cursor, correlation());
        var items = new ArrayList<Map<String, Object>>();
        for (var problem : page.problems()) {
            items.add(Map.of("transferId", problem.transferId(), "lastProblemAt", problem.lastProblemAt().toString(),
                    "currentStatus", problem.currentStatus()));
        }
        var result = new LinkedHashMap<String, Object>();
        result.put("destination", page.destination());
        result.put("from", page.from().toString());
        result.put("until", page.until().toString());
        result.put("observedAt", page.observedAt().toString());
        result.put("problems", items);
        if (page.nextCursor() != null)
            result.put("nextCursor", page.nextCursor());
        result.put("truncated", page.truncated());
        result.put("coverage", page.coverage());
        result.put("build", page.build());
        return result;
    }

    record Outcome(Map<String, Object> data, String error, String reason) {
        Outcome(Map<String, Object> data, String error) {
            this(data, error, null);
        }

        /** The body of an error: its code, and what to change when the caller can fix it. */
        Map<String, Object> errorBody() {
            return reason == null ? Map.of("error", Map.of("code", error))
                    : Map.of("error", Map.of("code", error, "reason", reason));
        }
    }

    /** Gives up a call: stops it and, when it was still waiting for a slot, takes it out of the queue. */
    private void abandon(Future<?> future) {
        future.cancel(true);
        if (future instanceof Runnable waiting)
            executor.remove(waiting);
    }

    Outcome execute(Supplier<Map<String, Object>> operation) {
        try {
            Future<Map<String, Object>> future;
            try {
                future = executor.submit(operation::get);
            } catch (RejectedExecutionException full) {
                refused();
                return new Outcome(null, "UNAVAILABLE");
            }
            try {
                return new Outcome(future.get(timeout, TimeUnit.SECONDS), null);
            } catch (TimeoutException e) {
                abandon(future);
                return new Outcome(null, "TIMEOUT");
            } catch (InterruptedException e) {
                abandon(future);
                Thread.currentThread().interrupt();
                return new Outcome(null, "UNAVAILABLE");
            }
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof OperationalApi.ApiException api)
                return new Outcome(null, api.error().name());
            if (cause instanceof InvalidArgument invalid)
                return new Outcome(null, "INVALID_ARGUMENT", invalid.getMessage());
            if (cause instanceof IllegalArgumentException)
                return new Outcome(null, "INVALID_ARGUMENT");
            return new Outcome(null, "UNAVAILABLE");
        } catch (Exception e) {
            return new Outcome(null, "UNAVAILABLE");
        }
    }

    private McpSchema.CallToolResult call(McpSyncServerExchange exchange, McpSchema.CallToolRequest request,
            Set<String> allowed, Set<String> scopes, Supplier<Map<String, Object>> operation) {
        try {
            Object value = exchange.transportContext().get(ACCESS);
            if (!(value instanceof Access access) || request.arguments() == null
                    || !allowed.containsAll(request.arguments().keySet()))
                throw new IllegalArgumentException();
            if (!access.scopes().containsAll(scopes))
                return error("FORBIDDEN");
            var result = execute(operation);
            if (result.error() != null)
                return error(result);
            return McpSchema.CallToolResult.builder().addTextContent(JSON.writeValueAsString(result.data()))
                    .structuredContent(result.data()).isError(false).build();
        } catch (IllegalArgumentException e) {
            return error("INVALID_ARGUMENT");
        } catch (Exception e) {
            return error("UNAVAILABLE");
        }
    }

    private static McpSchema.CallToolResult error(Outcome outcome) {
        if (outcome.reason() == null)
            return error(outcome.error());
        try {
            return McpSchema.CallToolResult.builder().addTextContent(JSON.writeValueAsString(outcome.errorBody()))
                    .structuredContent(outcome.errorBody()).isError(true).build();
        } catch (Exception e) {
            return error(outcome.error());
        }
    }

    private static McpSchema.CallToolResult error(String code) {
        var result = Map.of("error", Map.of("code", code));
        return McpSchema.CallToolResult.builder().addTextContent("{\"error\":{\"code\":\"" + code + "\"}}")
                .structuredContent(result).isError(true).build();
    }

    private static String token(McpSyncServerExchange exchange) {
        Object value = exchange.transportContext().get(ACCESS);
        if (!(value instanceof Access access) || access.bearer().isEmpty())
            throw new IllegalArgumentException();
        return access.bearer();
    }

    private static String destination(Map<String, Object> arguments) {
        String value = string(arguments, "destination", 128);
        if (!value.matches("[A-Za-z0-9_][A-Za-z0-9._-]{0,127}"))
            throw new IllegalArgumentException();
        return value;
    }

    private static String string(Map<String, Object> args, String key, int max) {
        Object value = args.get(key);
        if (!(value instanceof String text) || text.isBlank() || text.length() > max)
            throw new IllegalArgumentException();
        return text;
    }

    private static int bounded(Map<String, Object> args, String key, int min, int max) {
        if (!(args.get(key) instanceof Number number) || number.doubleValue() != number.intValue()
                || number.intValue() < min || number.intValue() > max)
            throw new IllegalArgumentException();
        return number.intValue();
    }

    private static boolean bool(Map<String, Object> args, String key) {
        if (!(args.get(key) instanceof Boolean value))
            throw new IllegalArgumentException();
        return value;
    }

    /** Like {@link #string} but an empty value is allowed. */
    private static String optionalString(Map<String, Object> args, String key, int max) {
        if (!(args.get(key) instanceof String text) || text.length() > max)
            throw new IllegalArgumentException();
        return text;
    }

    private static String correlation() {
        return UUID.randomUUID().toString();
    }

    @Override
    public void close() {
        executor.shutdownNow();
    }
}
