import Foundation

public enum ToolText {
    /// The models have a limited context window: long answers are cut, and the model is told so.
    public static let limit = 3000

    public static func limited(_ text: String) -> String {
        text.count <= limit ? text : String(text.prefix(limit)) + "\n[cut: \(text.count) characters in all]"
    }
}

public enum ToolError: Error, LocalizedError {
    case unknown(String)
    public var errorDescription: String? {
        switch self {
        case let .unknown(name): "Unknown tool “\(name)”."
        }
    }
}

/// The two read-only tools, described once for every model backend (on-device and API provider).
public enum ReadOnlyTools {
    public static let overviewDescription =
        "Gives the current overall state of the data-transfer system: counts and health of destinations, hosts and transfers."
    public static let destinationsDescription =
        "Lists destinations (the places data is delivered to), optionally only those whose name contains some text."
    public static let containsDescription = "Text the destination name must contain. Leave empty for all destinations."
    public static let limitDescription = "How many destinations to return, 1 to 20."

    public static let overviewPath = "/api/operations/v1/overview"

    public static func destinationsPath(contains: String?, limit: Int?) -> String {
        var path = "/api/operations/v1/destinations?limit=\(min(max(limit ?? 10, 1), 20))"
        if let text = contains?.trimmingCharacters(in: .whitespaces), !text.isEmpty,
           let encoded = String(text.prefix(60)).addingPercentEncoding(withAllowedCharacters: .alphanumerics) {
            path += "&contains=\(encoded)"
        }
        return path
    }

    /// Tool definitions in the Messages API format.
    public static func apiDefinitions() -> [[String: Any]] {
        [
            ["name": "overview",
             "description": overviewDescription,
             "input_schema": ["type": "object", "properties": [String: Any](), "additionalProperties": false] as [String: Any]],
            ["name": "destinations",
             "description": destinationsDescription,
             "input_schema": [
                "type": "object",
                "properties": [
                    "contains": ["type": "string", "description": containsDescription],
                    "limit": ["type": "integer", "description": limitDescription, "minimum": 1, "maximum": 20],
                ] as [String: Any],
                "additionalProperties": false,
             ] as [String: Any]],
        ]
    }

    /// Runs a tool on the active instance. Only plain values go in, so this can be called from any isolation.
    public static func run(name: String, contains: String?, limit: Int?, tokens: TokenSession) async throws -> String {
        switch name {
        case "overview":
            return ToolText.limited(try await tokens.get(overviewPath, pretty: false))
        case "destinations":
            return ToolText.limited(try await tokens.get(destinationsPath(contains: contains, limit: limit), pretty: false))
        default:
            throw ToolError.unknown(name)
        }
    }
}
