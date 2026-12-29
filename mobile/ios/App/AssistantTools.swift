import OpenECPDSKit
import FoundationModels
import Foundation

/// Which tools the model called, shown on the screen so you can see what happened.
@MainActor
@Observable
final class ToolLog {
    var entries: [String] = []
    func add(_ entry: String) { entries.append(entry) }
}

/// Read-only: the general state of the active instance.
struct OverviewTool: Tool {
    let tokens: TokenSession
    let log: ToolLog

    let name = "overview"
    let description = ReadOnlyTools.overviewDescription

    @Generable
    struct Arguments {}

    func call(arguments: Arguments) async throws -> String {
        let text = try await tokens.get(ReadOnlyTools.overviewPath, pretty: false)
        await log.add("overview: \(text.count) characters")
        return ToolText.limited(text)
    }
}

/// Read-only: a short list of destinations, optionally filtered by name.
struct DestinationsTool: Tool {
    let tokens: TokenSession
    let log: ToolLog

    let name = "destinations"
    let description = ReadOnlyTools.destinationsDescription

    @Generable
    struct Arguments {
        @Guide(description: "Text the destination name must contain. Leave empty for all destinations.")
        var contains: String?

        @Guide(description: "How many destinations to return, 1 to 20.", .range(1...20))
        var limit: Int?
    }

    func call(arguments: Arguments) async throws -> String {
        let path = ReadOnlyTools.destinationsPath(contains: arguments.contains, limit: arguments.limit)
        let text = try await tokens.get(path, pretty: false)
        await log.add("destinations (\(path.split(separator: "?").last ?? "")): \(text.count) characters")
        return ToolText.limited(text)
    }
}
