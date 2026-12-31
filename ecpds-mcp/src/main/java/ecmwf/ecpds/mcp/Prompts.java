/*
 * Licensed under the Apache License, Version 2.0.
 * ECMWF does not waive its privileges or immunities.
 */
package ecmwf.ecpds.mcp;

import java.util.List;
import java.util.Map;

import io.modelcontextprotocol.server.McpServerFeatures.SyncPromptSpecification;
import io.modelcontextprotocol.spec.McpSchema;

/**
 * Ready-made requests that a client offers to its user (often as slash commands). They only tell the assistant which
 * of the read-only tools to call and in which order; they give no access of their own.
 */
final class Prompts {
    private static final String RULES = " Use only the ECPDS tools and report what they return. Do not guess causes: say "
            + "what the data shows, what it does not show, and which tool or documentation page would tell more.";
    private static final String NAME = "[A-Za-z0-9_][A-Za-z0-9._-]{0,127}";
    private static final String FILE = "[A-Za-z0-9._/@=+,:~ -]{1,128}";

    List<SyncPromptSpecification> specifications() {
        return List.of(
                prompt("daily_check", "Daily check of my destinations",
                        "Is everything fine? Summary of the destinations and the ones that need attention.", List.of(),
                        arguments -> "Give me a daily check of my destinations. Call ecpds_get_overview first. If some "
                                + "destinations have bad transfers or are stuck, call ecpds_list_destinations with "
                                + "badTransfers=true and sort=bad, then with stuckMinutes=60 and sort=stuck, and list at "
                                + "most ten of each with their queue and status. If everything is fine, say so in one "
                                + "sentence. End with the destinations I should look at first." + RULES),
                prompt("problem_destinations", "Destinations with problems",
                        "List my destinations that have bad transfers, worst first.", List.of(),
                        arguments -> "List my destinations that have bad transfers, worst first: call "
                                + "ecpds_list_destinations with badTransfers=true and sort=bad (page through all of it if "
                                + "it is truncated). Show destination, scheduler status, bad transfer count and queue. "
                                + "Mention any destination whose failures I am not allowed to read." + RULES),
                prompt("why_is_it_late", "Why is a destination late?",
                        "Look at the status, queue, hosts and recent failures of one destination.",
                        List.of(argument("destination", "The destination name")),
                        arguments -> "Nothing seems to arrive on destination " + arguments.get("destination")
                                + ". Check it: ecpds_get_destination_status, ecpds_get_queue, ecpds_get_hosts, "
                                + "ecpds_get_destination_properties, ecpds_get_host_properties and "
                                + "ecpds_get_recent_failures for the last 24 hours. If there are failures, look at the "
                                + "history of the two most recent with ecpds_get_transfer. Then summarise: is the "
                                + "destination enabled, what is waiting and for how long, which host has errors, whether its address, login, directory or options look wrong, "
                                + "whether anything changed recently (ecpds_get_change_log), what the latest errors say, and what could be checked next." + RULES),
                prompt("what_changed", "What changed on a destination?",
                        "Look at the change log of one destination and its hosts.",
                        List.of(argument("destination", "The destination name")),
                        arguments -> "Something stopped working on destination " + arguments.get("destination")
                                + ". Call ecpds_get_change_log for the last 30 days and list who changed what and when, "
                                + "newest first: settings, host allocation, enabling, addresses, logins, directories and "
                                + "options. Then look at ecpds_get_destination_traffic to see whether the volume changed "
                                + "after the most recent change, and say which change is the most likely to be related, "
                                + "or that none is." + RULES),
                prompt("acquisition_check", "Is acquisition working?",
                        "Look at the source host and the files recently acquired for a destination.",
                        List.of(argument("destination", "The destination name")),
                        arguments -> "No new data seems to arrive for destination " + arguments.get("destination")
                                + ". Call ecpds_get_acquisition, and ecpds_get_host_properties for the source host. "
                                + "Say when the latest file was acquired, how that compares with the acquisition "
                                + "frequency, how many files and how much data came in the last 24 hours and how long "
                                + "downloads take. If the source host has errors or the connection check fails, say so "
                                + "and check ecpds_get_change_log for a recent change of that host." + RULES),
                prompt("weekly_report", "Weekly report",
                        "A summary of the week: system traffic, the last 24 hours, storage and components, destinations needing attention and recent changes.",
                        List.of(),
                        arguments -> "Write a weekly report. Call ecpds_get_global_traffic with days=14 and say how "
                                + "the last complete day and the last week compare with the week before, for "
                                + "dissemination and for the Data Portal. Call ecpds_get_overview, then "
                                + "ecpds_list_destinations with badTransfers=true and sort=bad for the worst ones (at "
                                + "most ten). For the three worst, call ecpds_get_destination_traffic with days=14 and "
                                + "ecpds_get_change_log with days=7. Then call ecpds_list_hosts with withErrors=true "
                                + "and limit=10 and name the hosts that had errors in the last 24 hours, with their "
                                + "number of errors, even when no transfer failed: a host that failed and was retried "
                                + "is an early warning, and the overview does not count it. Call ecpds_get_live_kpis "
                                + "and say how many bytes were transferred in the last 24 hours (total and by host "
                                + "type), how full the storage of the Data Movers is (flag more than 85 percent) and "
                                + "how busy the Data Portal is. Call ecpds_get_system_topology and name any component "
                                + "that is not connected. If the global traffic shows nothing, do not guess why: the "
                                + "bytes of the last 24 hours from ecpds_get_live_kpis already say whether anything "
                                + "was transferred (bytes there contradict an empty history); then call "
                                + "ecpds_list_destinations with limit=20, pick up to three that show queued, running "
                                + "or stand-by transfers (any if none does), call ecpds_get_destination_traffic with "
                                + "days=14 for each, and say whether the empty result is confirmed (nothing was "
                                + "delivered) or contradicted (transfers exist). Mention a large stand-by count from "
                                + "the overview: those transfers wait for a download. End with what needs attention "
                                + "first. If a section is not open to me, say so and carry on." + RULES),
                prompt("was_it_delivered", "Was a file delivered?",
                        "Search the transfers of a destination for a file name.",
                        List.of(argument("destination", "The destination name"),
                                argument("file", "A part of the file name or path")),
                        arguments -> "Was the file matching \"" + arguments.get("file") + "\" delivered to destination "
                                + arguments.get("destination") + "? Call ecpds_search_transfers with target set to that "
                                + "text for the last 24 hours, and widen the window step by step (up to 7 days) if "
                                + "nothing is found. For each match give the status, size, scheduled, start and finish "
                                + "times. Remember that the window is on the product time. If a transfer is not Done, "
                                + "look at it with ecpds_get_transfer." + RULES));
    }

    private static final java.util.regex.Pattern TOOL = java.util.regex.Pattern.compile("ecpds_[a-z_]+");

    /**
     * The prompts as plain data for an application that does not speak MCP: the text of each one with its arguments as
     * {@code {name}} placeholders, and the tools it uses. They come from the very prompts MCP clients are offered.
     */
    List<Map<String, Object>> suggestions() {
        var result = new java.util.ArrayList<Map<String, Object>>();
        for (var specification : specifications()) {
            var prompt = specification.prompt();
            var sentinels = new java.util.LinkedHashMap<String, Object>();
            for (var argument : prompt.arguments())
                sentinels.put(argument.name(), "ARGUMENT" + argument.name().toUpperCase(java.util.Locale.ROOT) + "X");
            var message = specification.promptHandler()
                    .apply(null, new McpSchema.GetPromptRequest(prompt.name(), sentinels)).messages().getFirst();
            var text = ((McpSchema.TextContent) message.content()).text();
            for (var entry : sentinels.entrySet())
                text = text.replace((String) entry.getValue(), "{" + entry.getKey() + "}");
            var tools = new java.util.TreeSet<String>();
            var matcher = TOOL.matcher(text);
            while (matcher.find())
                tools.add(matcher.group());
            var arguments = new java.util.ArrayList<Map<String, Object>>();
            for (var argument : prompt.arguments())
                arguments.add(Map.of("name", argument.name(), "description", argument.description()));
            var item = new java.util.LinkedHashMap<String, Object>();
            item.put("id", prompt.name());
            item.put("title", prompt.title());
            item.put("description", prompt.description());
            item.put("arguments", arguments);
            item.put("template", text);
            item.put("tools", new java.util.ArrayList<>(tools));
            result.add(item);
        }
        return result;
    }

    private static McpSchema.PromptArgument argument(String name, String description) {
        return new McpSchema.PromptArgument(name, name, description + " (letters, digits and . _ - / only)", true);
    }

    private interface Text {
        String of(Map<String, Object> arguments);
    }

    private SyncPromptSpecification prompt(String name, String title, String description,
            List<McpSchema.PromptArgument> arguments, Text text) {
        var patterns = Map.of("destination", NAME, "file", FILE);
        return new SyncPromptSpecification(new McpSchema.Prompt(name, title, description, arguments),
                (exchange, request) -> {
                    var values = request.arguments() == null ? Map.<String, Object> of() : request.arguments();
                    for (var argument : arguments) {
                        if (!(values.get(argument.name()) instanceof String value)
                                || !value.matches(patterns.get(argument.name())))
                            throw new IllegalArgumentException("Invalid prompt argument");
                    }
                    if (!arguments.stream().map(McpSchema.PromptArgument::name).toList().containsAll(values.keySet()))
                        throw new IllegalArgumentException("Invalid prompt argument");
                    return new McpSchema.GetPromptResult(description, List.of(new McpSchema.PromptMessage(
                            McpSchema.Role.USER, new McpSchema.TextContent(text.of(values)))));
                });
    }
}
