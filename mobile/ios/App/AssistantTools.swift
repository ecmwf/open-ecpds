import OpenECPDSKit
import FoundationModels
import Foundation

/// Which tools the model called, shown on the screen so you can see what happened.
@MainActor
@Observable
final class ToolLog {
    var entries: [String] = []
    /// The destination and host names the tools returned, so that the same names in an answer can open their pages.
    let names = NameBook()
    func add(_ entry: String) { entries.append(entry) }
}

/// Read-only: the general state of the active server. Named like the server's own tool, so its suggested questions work.
struct OverviewTool: Tool {
    let tokens: TokenSession
    let log: ToolLog

    let name = "ecpds_get_overview"
    var description: String { ToolCatalogue.spec(named: name)?.description ?? "" }

    @Generable
    struct Arguments {}

    func call(arguments: Arguments) async throws -> String {
        let path = try ToolCatalogue.path(forTool: name, input: [:])
        let text = try await ToolCatalogue.fetch(path, tokens: tokens)
        log.names.learn(from: text)
        await log.add("overview: \(text.count) characters")
        return text
    }
}

/// Read-only: a short list of destinations, filtered and sorted.
struct DestinationsTool: Tool {
    let tokens: TokenSession
    let log: ToolLog

    let name = "ecpds_list_destinations"
    var description: String { ToolCatalogue.spec(named: name)?.description ?? "" }

    @Generable
    struct Arguments {
        @Guide(description: "Text the destination name must contain. Leave out for all destinations.")
        var contains: String?

        @Guide(description: "True to list only destinations that have bad transfers.")
        var badTransfers: Bool?

        @Guide(description: "Only destinations whose oldest due queued transfer waited at least this many minutes.")
        var stuckMinutes: Int?

        @Guide(description: "Sort order: bad (most bad transfers first) or stuck.")
        var sort: String?

        @Guide(description: "How many destinations to return, 1 to 20.", .range(1...20))
        var limit: Int?
    }

    func call(arguments: Arguments) async throws -> String {
        var input: [String: Any] = ["limit": arguments.limit ?? 10]
        if let text = arguments.contains, !text.trimmingCharacters(in: .whitespaces).isEmpty { input["contains"] = String(text.prefix(60)) }
        if let bad = arguments.badTransfers { input["badTransfers"] = bad }
        if let minutes = arguments.stuckMinutes, minutes >= 0 { input["stuckMinutes"] = minutes }
        if let sort = arguments.sort, ["bad", "stuck"].contains(sort.lowercased()) { input["sort"] = sort.lowercased() }
        let path = try ToolCatalogue.path(forTool: name, input: input)
        let text = try await ToolCatalogue.fetch(path, tokens: tokens)
        log.names.learn(from: text)
        await log.add("destinations (\(path.split(separator: "?").last ?? "")): \(text.count) characters")
        return text
    }
}
