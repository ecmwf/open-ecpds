import OpenECPDSKit
import SwiftUI

/// Opens the page of a host named by a destination. The host list is searched for it, and it is there only if the
/// account may open the host.
struct HostLookupScreen: View {
    let model: AppModel
    let hostId: String
    let name: String

    @State private var host: HostEntry?
    @State private var finished = false
    @State private var problem: String?

    var body: some View {
        Group {
            if let host {
                HostDetailScreen(model: model, host: host)
            } else if finished {
                ContentUnavailableView("Host not available", systemImage: "lock",
                                       description: Text(problem ?? "Your account may not open this host."))
            } else {
                ProgressView("Opening the host…")
            }
        }
        .navigationTitle(name)
        .navigationBarTitleDisplayMode(.inline)
        .task { await load() }
    }

    private func load() async {
        guard let (_, tokens) = model.tokenContext() else { finished = true; return }
        do {
            host = try await tokens.hostEntry(id: hostId, name: name)
            model.noteReading(build: nil)
        } catch {
            model.requestFailed(error)
            problem = error.localizedDescription
        }
        finished = true
    }
}

/// Opens the page of a destination named by a host. The list only has the destinations the account may read.
struct DestinationLookupScreen: View {
    let model: AppModel
    let name: String

    @State private var row: DestinationRow?
    @State private var finished = false
    @State private var problem: String?

    var body: some View {
        Group {
            if let row {
                DestinationDetailScreen(model: model, row: row)
            } else if finished {
                ContentUnavailableView("Destination not available", systemImage: "lock",
                                       description: Text(problem ?? "Your account may not open this destination."))
            } else {
                ProgressView("Opening the destination…")
            }
        }
        .navigationTitle(name)
        .navigationBarTitleDisplayMode(.inline)
        .task { await load() }
    }

    private func load() async {
        guard let (_, tokens) = model.tokenContext() else { finished = true; return }
        do {
            row = try await tokens.destinationRow(named: name)
            model.noteReading(build: nil)
        } catch {
            model.requestFailed(error)
            problem = error.localizedDescription
        }
        finished = true
    }
}

/// The destinations that use a host, as a section of the host page. Only the ones the account may read are listed (the
/// server leaves out the others); nothing is shown when there are none or the list cannot be read.
struct HostDestinationsSection: View {
    let model: AppModel
    let uses: HostDestinations?

    var body: some View {
        if let uses, !uses.destinations.isEmpty {
            Section {
                ForEach(uses.destinations) { item in
                    NavigationLink {
                        DestinationLookupScreen(model: model, name: item.destination)
                    } label: {
                        HStack(spacing: 10) {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(item.destination).font(.body)
                                Text(subtitle(item)).font(.footnote).foregroundStyle(.secondary)
                            }
                            Spacer()
                            if let status = item.schedulerStatus {
                                StatusPill(code: status, user: item.userStatus, active: item.enabled ?? true)
                            }
                        }
                    }
                }
            } header: {
                Text("Destinations")
            } footer: {
                if uses.truncated == true { Text("Only the first \(uses.destinations.count) are shown.") }
            }
        }
    }

    private func subtitle(_ item: HostDestinations.Item) -> String {
        item.role == "source" ? "Acquisition source" : item.priority.map { "Delivery · priority \($0)" } ?? "Delivery"
    }
}

extension HostDestinationsSection {
    /// Loads the list; the screen calls it when it appears.
    static func load(model: AppModel, host: HostEntry) async -> HostDestinations? {
        guard let path = APIPaths.hostDestinations(of: host.hostId), let (_, tokens) = model.tokenContext() else { return nil }
        return try? await tokens.load(path, as: HostDestinations.self)
    }
}
