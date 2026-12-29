import OpenECPDSKit
import SwiftUI

struct DestinationsScreen: View {
    let model: AppModel
    let manage: () -> Void

    /// Everything that decides which list is shown; a change starts a new search.
    private struct Query: Equatable {
        var instance: UUID?
        var text = ""
        var onlyBad = false
    }

    @State private var query = Query()
    @State private var rows: [DestinationRow] = []
    @State private var total = 0
    @State private var nextCursor: String?
    @State private var problem: String?
    @State private var loading = false
    @State private var finishedFirstLoad = false

    var body: some View {
        NavigationStack {
            Group {
                if !model.hasToken {
                    NotPairedView(model: model)
                } else if let problem, rows.isEmpty {
                    ProblemView(text: problem) { Task { await reload() } }
                } else {
                    list
                }
            }
            .searchable(text: $query.text, prompt: "Search destinations")
            .navigationTitle("Destinations")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { InstanceToolbar(model: model, manage: manage) }
            .navigationDestination(for: DestinationRow.self) { row in
                DestinationDetailScreen(model: model, row: row)
            }
        }
        .task(id: Query(instance: model.active?.id, text: query.text, onlyBad: query.onlyBad)) {
            guard model.hasToken else { return }
            // Wait a moment while the person is still typing; a new keystroke cancels this task.
            if finishedFirstLoad { try? await Task.sleep(for: .milliseconds(350)) }
            if Task.isCancelled { return }
            await reload()
        }
    }

    private var list: some View {
        List {
            Section {
                Toggle("Only with bad transfers", isOn: $query.onlyBad)
            } footer: {
                if finishedFirstLoad { Text("\(rows.count) of \(total) shown") }
            }
            Section {
                ForEach(rows) { row in
                    NavigationLink(value: row) { DestinationRowView(row: row) }
                        .task { if row.id == rows.last?.id { await loadMore() } }
                }
                if loading { HStack { Spacer(); ProgressView(); Spacer() } }
            }
            if finishedFirstLoad && rows.isEmpty && !loading {
                ContentUnavailableView.search
            }
        }
        .refreshable { await reload() }
    }

    private func reload() async {
        guard let (_, tokens) = model.tokenContext() else { return }
        loading = true
        defer { loading = false; finishedFirstLoad = true }
        do {
            let page = try await tokens.load(APIPaths.destinations(contains: query.text, badTransfers: query.onlyBad),
                                             as: DestinationPage.self)
            rows = page.destinations
            total = page.total
            nextCursor = page.truncated ? page.nextCursor : nil
            problem = nil
        } catch {
            model.refreshToken()
            problem = error.localizedDescription
        }
    }

    private func loadMore() async {
        guard let cursor = nextCursor, !loading, let (_, tokens) = model.tokenContext() else { return }
        loading = true
        defer { loading = false }
        do {
            let page = try await tokens.load(
                APIPaths.destinations(contains: query.text, badTransfers: query.onlyBad, cursor: cursor),
                as: DestinationPage.self)
            let known = Set(rows.map(\.id))
            rows += page.destinations.filter { !known.contains($0.id) }
            nextCursor = page.truncated ? page.nextCursor : nil
        } catch {
            model.refreshToken()
            problem = error.localizedDescription
            nextCursor = nil
        }
    }
}

struct DestinationRowView: View {
    let row: DestinationRow

    var body: some View {
        HStack(spacing: 12) {
            CountryBadge(code: row.country).frame(width: 34)
            VStack(alignment: .leading, spacing: 4) {
                HStack {
                    Text(row.destination).font(.headline)
                    Spacer()
                    Label(row.active ? row.schedulerStatus : "Disabled",
                          systemImage: statusSymbol(row.schedulerStatus, active: row.active))
                        .font(.caption.bold())
                        .padding(.horizontal, 8).padding(.vertical, 2)
                        .background(statusColor(row.schedulerStatus, active: row.active).opacity(0.15), in: Capsule())
                        .foregroundStyle(statusColor(row.schedulerStatus, active: row.active))
                }
                HStack(spacing: 12) {
                    if row.queued > 0 { Label("\(row.queued) queued", systemImage: "tray.full") }
                    if row.transferring > 0 { Label("\(row.transferring) running", systemImage: "arrow.up.arrow.down") }
                    if row.hasBadTransfers {
                        Label("\(row.badTransferCount) bad", systemImage: "exclamationmark.triangle.fill").foregroundStyle(.red)
                    }
                    if row.queued == 0 && row.transferring == 0 && !row.hasBadTransfers {
                        Text("Idle").foregroundStyle(.secondary)
                    }
                }
                .font(.footnote)
            }
        }
        .padding(.vertical, 2)
    }
}

struct DestinationDetailScreen: View {
    let model: AppModel
    let row: DestinationRow

    @State private var queue: DestinationQueue?
    @State private var hosts: [HostList.Host]?
    @State private var problem: String?

    var body: some View {
        List {
            Section("Status") {
                Metric(title: "Scheduler", symbol: statusSymbol(row.schedulerStatus, active: row.active),
                       value: row.schedulerStatus, tint: statusColor(row.schedulerStatus, active: row.active))
                Metric(title: "Enabled", symbol: row.active ? "checkmark.circle.fill" : "nosign",
                       value: row.active ? "Yes" : "No", tint: row.active ? .green : .secondary)
                LabeledContent {
                    Text(row.country?.uppercased() ?? "Unknown")
                } label: {
                    Label { Text("Country") } icon: { CountryBadge(code: row.country).font(.body) }
                }
            }
            Section("Transfers now") {
                Metric(title: "Queued", symbol: "tray.full.fill", value: "\(row.queued)", tint: .blue)
                Metric(title: "Running", symbol: "arrow.up.arrow.down.circle.fill", value: "\(row.transferring)", tint: .green)
                if let waiting = row.oldestDueQueuedSeconds {
                    Metric(title: "Oldest due, waiting", symbol: "hourglass", value: Format.waiting(waiting), tint: .orange)
                }
                Metric(title: "Bad transfers", symbol: "exclamationmark.triangle.fill", value: "\(row.badTransferCount)",
                       tint: row.hasBadTransfers ? .red : .secondary, emphasised: row.hasBadTransfers)
                if row.hasBadTransfers && !row.failuresReadable {
                    Text("Your account cannot read the failure details of this destination.")
                        .font(.footnote).foregroundStyle(.secondary)
                }
            }
            if let hosts, !hosts.isEmpty {
                Section("Hosts") {
                    ForEach(hosts) { HostRow(host: $0) }
                }
            }
            if let queue, let done = queue.doneLast24Hours {
                Section("Done in the last 24 hours") {
                    Metric(title: "Transfers", symbol: "checkmark.circle", value: "\(done.transfers ?? 0)", tint: .green)
                    if let bytes = done.bytes { Metric(title: "Data", symbol: "internaldrive", value: Format.bytes(bytes), tint: .secondary) }
                    if let latest = Format.observed(done.latestFinishedAt) {
                        Metric(title: "Latest finished", symbol: "clock", value: latest, tint: .secondary)
                    }
                }
            } else if let problem {
                Section { Text(problem).foregroundStyle(.secondary) }
            }
            if let when = Format.observed(queue?.observedAt) {
                Section { } footer: { Text("Read \(when)") }
            }
        }
        .navigationTitle(row.destination)
        .navigationBarTitleDisplayMode(.inline)
        .task { await load() }
        .refreshable { await load() }
    }

    private func load() async {
        guard let (_, tokens) = model.tokenContext() else { return }
        do {
            queue = try await tokens.load(APIPaths.queue(of: row.destination), as: DestinationQueue.self)
            problem = nil
        } catch {
            model.refreshToken()
            problem = error.localizedDescription
        }
        // The hosts are extra detail: if they cannot be read, the rest of the screen still shows.
        hosts = try? await tokens.load(APIPaths.hosts(of: row.destination), as: HostList.self).hosts
    }
}

/// One host of a destination: its type, whether it answered the last connection check, and recent errors.
struct HostRow: View {
    let host: HostList.Host

    var body: some View {
        HStack(spacing: 12) {
            Image(systemName: hostSymbol(host.type)).frame(width: 28).foregroundStyle(host.enabled ? Color.accentColor : .secondary)
            VStack(alignment: .leading, spacing: 2) {
                Text(host.name ?? "Host \(host.hostId)").font(.body)
                Text([host.type, host.enabled ? nil : "disabled"].compactMap { $0 }.joined(separator: " · "))
                    .font(.footnote).foregroundStyle(.secondary)
            }
            Spacer()
            if let errors = host.last24Hours?.errors, errors > 0 {
                Label("\(errors)", systemImage: "exclamationmark.triangle.fill").font(.footnote).foregroundStyle(.red)
            }
            switch host.connectionCheck?.reachable {
            case true?: Image(systemName: "checkmark.circle.fill").foregroundStyle(.green)
            case false?: Image(systemName: "xmark.circle.fill").foregroundStyle(.red)
            default: Image(systemName: "questionmark.circle").foregroundStyle(.secondary)
            }
        }
    }
}
