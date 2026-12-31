import Foundation

public enum ToolText {
    /// The on-device model has a small context window: long answers are cut, and the model is told so.
    public static let limit = 3000

    public static func limited(_ text: String, limit: Int = ToolText.limit) -> String {
        text.count <= limit ? text : String(text.prefix(limit)) + "\n[cut: \(text.count) characters in all]"
    }
}

public enum ToolError: Error, LocalizedError {
    case unknown(String)
    case invalid(String)
    public var errorDescription: String? {
        switch self {
        case let .unknown(name): "Unknown tool “\(name)”."
        case let .invalid(why): "Invalid tool input: \(why)"
        }
    }
}

/// One parameter of a read-only tool. Every tool is a GET of one route of the operational API.
public struct ToolParameter: Sendable {
    public enum Kind: String, Sendable { case string, integer, boolean }
    public let name: String
    public let kind: Kind
    public let description: String
    public let inPath: Bool
    public let required: Bool
    /// The server's limits for a whole number, and its list of allowed text values.
    public var range: ClosedRange<Int>? = nil
    public var allowed: [String]? = nil
}

public struct ToolSpec: Sendable {
    public let name: String
    public let description: String
    /// The route, with `{name}` for path parameters.
    public let route: String
    public let parameters: [ToolParameter]
}

/// The read-only tools, named like the server's MCP tools so the server's suggested questions work unchanged.
/// Both model backends (on-device and API provider) run them through the same code.
public enum ToolCatalogue {
    private static let base = "/api/operations/v1"

    private static func q(_ name: String, _ kind: ToolParameter.Kind, _ description: String, required: Bool = false,
                          range: ClosedRange<Int>? = nil, allowed: [String]? = nil) -> ToolParameter {
        ToolParameter(name: name, kind: kind, description: description, inPath: false, required: required,
                      range: range, allowed: allowed)
    }
    private static let days = q("days", .integer, "How many days back, 1 to 365 (default 30).", range: 1...365)
    private static let time = "ISO 8601 time, for example 2026-12-29T08:00:00Z."


    private static let destination = ToolParameter(name: "destination", kind: .string,
        description: "The destination name (letters, digits and . _ - / only).", inPath: true, required: true)

    public static let all: [ToolSpec] = [
        ToolSpec(name: "ecpds_get_overview",
                 description: "Current overall state: counts of destinations, bad and stuck destinations, queued and running transfers.",
                 route: "/overview", parameters: []),
        ToolSpec(name: "ecpds_get_live_kpis",
                 description: "How the system is doing now, with the figures of the Live Earth page: the bytes transferred in the last 24 hours (total and by host type), the Data Portal activity (open sessions, upload and download rates), the storage of the Data Movers (used, capacity, percent) and, only while a Live Earth page is open, the transfers in progress (null otherwise, which does not mean nothing is transferring). Needs the permission to open the Live Earth page.",
                 route: "/live-kpis", parameters: []),
        ToolSpec(name: "ecpds_list_destinations",
                 description: "Lists the destinations the user may read, with status, queue and bad transfer counts. Filter and sort to find the ones that need attention.",
                 route: "/destinations", parameters: [
                    q("contains", .string, "Text the destination name must contain."),
                    q("badTransfers", .boolean, "Only destinations with bad transfers."),
                    q("stuckMinutes", .integer, "Only destinations whose oldest due queued transfer waited at least this many minutes.", range: 1...525_600),
                    q("minQueued", .integer, "Only destinations with at least this many queued transfers.", range: 1...10_000_000),
                    q("sort", .string, "Sort order, worst first: name (default), bad, queued or stuck.", allowed: ["name", "bad", "queued", "stuck"]),
                    q("status", .string, "Only this scheduler status code, for example EXEC or STOP.", allowed: nil),
                    q("active", .boolean, "Only enabled (true) or disabled (false) destinations."),
                    q("country", .string, "Only this two-letter country code."),
                    q("limit", .integer, "How many destinations to return, 1 to 500.", range: 1...500),
                    q("cursor", .string, "The nextCursor of the previous page."),
                 ]),
        ToolSpec(name: "ecpds_list_hosts", description: "Lists the hosts the user may open (remote systems that data goes to or comes from): type, enabled, address, network, place and the errors of the last 24 hours. Use hasLocation for the hosts that can be put on a map.",
                 route: "/hosts", parameters: [
                    q("search", .string, "Part of the host name or address."),
                    q("type", .string, "Host type: Dissemination, Acquisition, Replication, Source, Backup or Proxy."),
                    q("network", .string, "Name of the network."),
                    q("enabled", .boolean, "Only enabled (true) or disabled (false) hosts."),
                    q("hasLocation", .boolean, "Only hosts with a known location (true) or without (false)."),
                    q("withErrors", .boolean, "true for only the hosts that had errors in the last 24 hours, the worst first."),
                    q("limit", .integer, "How many hosts to return, 1 to 100.", range: 1...100),
                    q("offset", .integer, "How many hosts to skip.", range: 0...100_000),
                 ]),
        ToolSpec(name: "ecpds_get_host_settings", description: "The settings of one host (address, login, directory, limits, connection check, options and script, never the password), for a host the user may open. Take the number from ecpds_list_hosts.",
                 route: "/hosts/{host}", parameters: [
                    ToolParameter(name: "host", kind: .integer, description: "The host number (hostId in ecpds_list_hosts).", inPath: true, required: true, range: 1...999_999_999_999_999)]),
        ToolSpec(name: "ecpds_get_host_destinations", description: "The destinations that use one host (as delivery host or acquisition source), only those the user may read, for a host the user may open. Take the number from ecpds_list_hosts.",
                 route: "/hosts/{host}/destinations", parameters: [
                    ToolParameter(name: "host", kind: .integer, description: "The host number (hostId in ecpds_list_hosts).", inPath: true, required: true, range: 1...999_999_999_999_999)]),
        ToolSpec(name: "ecpds_get_option_help", description: "What one option of a destination or a host means, as the Monitor's editors explain it, for example acquisition.fileage. Take the name from the options of a destination or a host.",
                 route: "/option-help/{option}", parameters: [
                    ToolParameter(name: "option", kind: .string, description: "The option name, such as acquisition.fileage.", inPath: true, required: true)]),
        ToolSpec(name: "ecpds_get_destination_status", description: "Whether one destination is enabled and its scheduler status.",
                 route: "/destinations/{destination}", parameters: [destination]),
        ToolSpec(name: "ecpds_get_queue", description: "Queued and running transfers of a destination, how long the oldest due one waited, and what finished in the last 24 hours.",
                 route: "/destinations/{destination}/queue", parameters: [destination]),
        ToolSpec(name: "ecpds_get_hosts", description: "The hosts of a destination in priority order with the last connection check and recent errors.",
                 route: "/destinations/{destination}/hosts", parameters: [destination]),
        ToolSpec(name: "ecpds_get_recent_failures", description: "Recent failed transfers of a destination. Without from and until, the last 24 hours; a window is at most 24 hours within the last seven days.",
                 route: "/destinations/{destination}/failures", parameters: [destination,
                    q("from", .string, "Start of the window; leave out for 24 hours before until. " + time), q("until", .string, "End of the window, not in the future; leave out for now. " + time),
                    q("limit", .integer, "How many entries, 1 to 100; leave out for 20.", range: 1...100), q("cursor", .string, "The nextCursor of the previous page.")]),
        ToolSpec(name: "ecpds_analyze_failures", description: "What the failures of a destination are over the last hours (24 by default, at most 3 days): the error texts grouped with counts, which hosts, when they started. Optionally for one host.",
                 route: "/destinations/{destination}/failure-analysis", parameters: [destination,
                    q("host", .string, "Name of one host of the destination."),
                    q("from", .string, "Start of the window. " + time), q("until", .string, "End of the window. " + time)]),
        ToolSpec(name: "ecpds_get_delivery_trace", description: "What the transfer module reported about recent failed attempts of a host of a destination (protocol steps and errors).",
                 route: "/destinations/{destination}/delivery-trace", parameters: [destination,
                    q("host", .string, "Name of one host of the destination."),
                    ToolParameter(name: "transfer", kind: .integer, description: "Only the attempts of this transfer number.", inPath: false, required: false, range: 1...Int.max),
                    q("from", .string, "Start of the window. " + time), q("until", .string, "End of the window. " + time),
                    q("limit", .integer, "How many attempts, 1 to 10.", range: 1...10)]),
        ToolSpec(name: "ecpds_get_change_log", description: "Who changed what on a destination and when (settings, hosts, enabling, addresses).",
                 route: "/destinations/{destination}/changes", parameters: [destination,
                    days, q("limit", .integer, "How many entries, 1 to 50.", range: 1...50)]),
        ToolSpec(name: "ecpds_get_destination_properties", description: "The settings of a destination.",
                 route: "/destinations/{destination}/properties", parameters: [destination]),
        ToolSpec(name: "ecpds_get_host_properties", description: "The settings of the hosts of a destination (addresses, limits, options).",
                 route: "/destinations/{destination}/host-properties", parameters: [destination]),
        ToolSpec(name: "ecpds_get_transfer", description: "One transfer of a destination by its number.",
                 route: "/destinations/{destination}/transfers/{transfer}", parameters: [destination,
                    ToolParameter(name: "transfer", kind: .integer, description: "The transfer number.", inPath: true, required: true, range: 1...Int.max)]),
        ToolSpec(name: "ecpds_search_transfers", description: "Searches the transfers of a destination, by target name text, status and time window.",
                 route: "/destinations/{destination}/transfers", parameters: [destination,
                    q("target", .string, "Text of the file name or path."), q("status", .string, "Transfer status code of four letters."),
                    q("from", .string, "Start of the window. " + time), q("until", .string, "End of the window. " + time),
                    q("limit", .integer, "How many entries, 1 to 100.", range: 1...100), q("cursor", .string, "The nextCursor of the previous page.")]),
        ToolSpec(name: "ecpds_get_destination_traffic", description: "Traffic of a destination over the last days.",
                 route: "/destinations/{destination}/traffic", parameters: [destination, days]),
        ToolSpec(name: "ecpds_get_global_traffic", description: "Traffic totals of the whole system over the last days.",
                 route: "/traffic", parameters: [days]),
        ToolSpec(name: "ecpds_get_acquisition", description: "Recent acquisition (data arriving from a source) of a destination.",
                 route: "/destinations/{destination}/acquisition", parameters: [destination, q("limit", .integer, "How many entries, 1 to 100.", range: 1...100)]),
    ]

    public static func spec(named name: String) -> ToolSpec? { all.first { $0.name == name } }
    public static var names: Set<String> { Set(all.map(\.name)) }

    /// The two tools the small on-device model gets: its context window is too small for more.
    public static let onDevice: Set<String> = ["ecpds_get_overview", "ecpds_list_destinations"]

    /// Tool definitions in the Messages API format.
    public static func apiDefinitions(_ specs: [ToolSpec] = all) -> [[String: Any]] {
        specs.map { spec in
            var properties: [String: Any] = [:]
            for p in spec.parameters { properties[p.name] = ["type": p.kind.rawValue, "description": p.description] }
            return ["name": spec.name, "description": spec.description,
                    "input_schema": ["type": "object", "properties": properties,
                                     "required": spec.parameters.filter(\.required).map(\.name),
                                     "additionalProperties": false] as [String: Any]]
        }
    }

    /// The same definitions in the chat completions format (OpenAI, Mistral, compatible servers).
    public static func openAIDefinitions(_ specs: [ToolSpec] = all) -> [[String: Any]] {
        apiDefinitions(specs).map { definition in
            ["type": "function",
             "function": ["name": definition["name"] ?? "", "description": definition["description"] ?? "",
                          "parameters": definition["input_schema"] ?? [:]] as [String: Any]]
        }
    }

    /// The route to call, from what the model sent. Unknown parameters, wrong types and unsafe values are refused,
    /// so a model (or text it was fed) can only ask for what the tool declares.
    public static func path(for spec: ToolSpec, input: [String: Any]) throws -> String {
        let known = Set(spec.parameters.map(\.name))
        if let stray = input.keys.first(where: { !known.contains($0) }) { throw ToolError.invalid("unknown parameter “\(stray)”") }
        var route = spec.route
        var query: [URLQueryItem] = []
        for p in spec.parameters {
            guard let raw = input[p.name], !(raw is NSNull) else {
                if p.required { throw ToolError.invalid("“\(p.name)” is required") }
                continue
            }
            let value: String
            switch p.kind {
            case .integer:
                guard let number = (raw as? Int) ?? (raw as? Double).flatMap({ $0 == $0.rounded() ? Int($0) : nil }), (p.range ?? 0...1_000_000_000).contains(number)
                else { throw ToolError.invalid("“\(p.name)” must be a whole number from \((p.range ?? 0...1_000_000_000).lowerBound)" + ((p.range?.upperBound).map { $0 == Int.max ? "" : " to \($0)" } ?? "")) }
                value = String(number)
            case .boolean:
                guard let flag = raw as? Bool else { throw ToolError.invalid("“\(p.name)” must be true or false") }
                value = flag ? "true" : "false"
            case .string:
                guard let text = (raw as? String)?.trimmingCharacters(in: .whitespacesAndNewlines), !text.isEmpty, text.count <= 200,
                      !text.unicodeScalars.contains(where: { $0.properties.generalCategory == .control })
                else { throw ToolError.invalid("“\(p.name)” must be short text") }
                if let allowed = p.allowed, !allowed.contains(text.lowercased()) { throw ToolError.invalid("“\(p.name)” must be one of \(allowed.joined(separator: ", "))") }
                if p.name == "status" || p.name == "country" || p.name == "type", !text.allSatisfy({ $0.isASCII && $0.isLetter }) || text.count > 16 { throw ToolError.invalid("“\(p.name)” must be letters only") }
                if p.inPath, !AssistantConfig.isPlain(text) { throw ToolError.invalid("“\(p.name)” may only hold letters, digits and . _ - /") }
                value = p.allowed != nil ? text.lowercased() : text
            }
            if p.inPath { route = route.replacingOccurrences(of: "{\(p.name)}", with: APIPaths.segment(value)) } else { query.append(URLQueryItem(name: p.name, value: value)) }
        }
        guard !query.isEmpty else { return base + route }
        var parts = URLComponents()
        parts.queryItems = query
        // URLComponents leaves "+", "&" and "=" alone inside values; they must be escaped.
        let encoded = (parts.percentEncodedQuery ?? "").replacingOccurrences(of: "+", with: "%2B")
        return base + route + "?" + encoded
    }

    /// The route of a tool call, from the tool name and what the model sent.
    public static func path(forTool name: String, input: [String: Any]) throws -> String {
        guard let spec = spec(named: name) else { throw ToolError.unknown(name) }
        return try path(for: spec, input: input)
    }

    /// Calls a route and cuts the answer to `limit` characters (the server allows up to `resultBytes`). Only a
    /// string goes in, so this can be called from any isolation.
    public static func fetch(_ path: String, tokens: TokenSession, limit: Int = ToolText.limit) async throws -> String {
        ToolText.limited(try await tokens.get(path, pretty: false), limit: limit)
    }
}
