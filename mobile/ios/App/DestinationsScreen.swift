import OpenECPDSKit
import SwiftUI

struct DestinationsScreen: View {
    let model: AppModel
    let manage: () -> Void

    /// Everything that decides which list is shown; a change starts a new search.
    private struct Query: Equatable {
        var instance: UUID?
        var filter = DestinationFilter()
    }

    @State private var filter = DestinationFilter()
    @State private var rows: [DestinationRow] = []
    @State private var total = 0
    @State private var truncated = false
    @State private var problem: String?
    @State private var loading = false
    @State private var finishedFirstLoad = false
    /// Countries and scheduler statuses seen so far, for the menu: the server has no list of them.
    @State private var countries: Set<String> = []
    @State private var statuses = Set(SchedulerStatus.codes)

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
            .searchable(text: $filter.text, prompt: "Search destinations")
            .navigationTitle("Destinations")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                InstanceToolbar(model: model, manage: manage)
                if model.hasToken { filterMenu }
            }
            .navigationDestination(for: DestinationRow.self) { DestinationDetailScreen(model: model, row: $0) }
        }
        .task(id: Query(instance: model.active?.id, filter: filter)) {
            guard model.hasToken else { return }
            // Wait a moment while the person is still typing; a new keystroke cancels this task.
            if finishedFirstLoad { try? await Task.sleep(for: .milliseconds(350)) }
            if Task.isCancelled { return }
            // A new search or another server: the old list is not an answer to it, so it grows from the first page.
            await reload(growing: true)
        }
        .onChange(of: model.active?.id) { filter = DestinationFilter(); countries = []; statuses = Set(SchedulerStatus.codes) }
    }

    @ToolbarContentBuilder private var filterMenu: some ToolbarContent {
        ToolbarItem(placement: .topBarTrailing) {
            Menu {
                Picker("Show", selection: $filter.show) {
                    ForEach(DestinationFilter.Show.allCases) { Text($0.title).tag($0) }
                }
                Picker("Sort by", selection: $filter.sort) {
                    ForEach(DestinationFilter.Sort.allCases) { Text($0.title).tag($0) }
                }
                Picker("Scheduler", selection: $filter.status) {
                    Text("Any status").tag(String?.none)
                    ForEach(statuses.sorted { SchedulerStatus.name($0) < SchedulerStatus.name($1) }, id: \.self) {
                        Text(SchedulerStatus.name($0)).tag(String?.some($0))
                    }
                }
                if !countries.isEmpty {
                    Picker("Country", selection: $filter.country) {
                        Text("Any country").tag(String?.none)
                        ForEach(countries.sorted(), id: \.self) { code in
                            Text([CountryFlag.emoji(for: code), code.uppercased()].compactMap { $0 }.joined(separator: " "))
                                .tag(String?.some(code))
                        }
                    }
                }
                if filter.isActive {
                    Divider()
                    Button("Clear filters", systemImage: "xmark.circle") {
                        filter = DestinationFilter(text: filter.text)
                    }
                }
            } label: {
                Image(systemName: filter.isActive ? "line.3.horizontal.decrease.circle.fill" : "line.3.horizontal.decrease.circle")
            }
            .accessibilityLabel("Filter")
        }
    }

    private var list: some View {
        List {
            Section {
                ForEach(rows) { row in
                    NavigationLink(value: row) { DestinationRowView(row: row) }
                }
                if loading { HStack { Spacer(); ProgressView(); Spacer() } }
            } footer: {
                // At the bottom, as in the host list.
                if finishedFirstLoad {
                    Text("\(rows.count) of \(total) destinations shown" + (filter.isActive ? " · filtered" : "")
                         + (truncated ? " · only the first \(DestinationPaging.maxDestinations) are loaded" : ""))
                }
            }
            if finishedFirstLoad && rows.isEmpty && !loading {
                ContentUnavailableView.search
            }
        }
        .refreshable { await reload() }
    }

    private func remember(_ page: [DestinationRow]) {
        for row in page {
            if let country = row.country, country.count == 2, country.lowercased() != "ex" { countries.insert(country.lowercased()) }
            statuses.insert(row.schedulerStatus.uppercased())
        }
    }

    /// Every destination of the filter is loaded page by page, without scrolling. With nothing on screen the list
    /// grows as the pages arrive; otherwise it is replaced when it is complete, so that a list already shown does not
    /// shrink to the first page and grow again.
    private func reload(growing replaceNow: Bool = false) async {
        guard let (_, tokens) = model.tokenContext() else { return }
        loading = true
        defer { loading = false; finishedFirstLoad = true }
        let server = model.active?.id
        let growing = replaceNow || rows.isEmpty
        do {
            for try await step in await tokens.destinationPages(filter: filter) {
                // The person may have switched server while this was loading: the answer is then for the wrong one.
                guard server == model.active?.id else { return }
                if growing || step.finished {
                    rows = step.rows
                    total = step.total
                    remember(step.rows)
                }
                if step.finished {
                    truncated = step.truncated
                    problem = nil
                    model.noteReading(build: nil)
                }
            }
        } catch {
            // The consumer was cancelled (a newer search, or the screen went away): not a failure.
            if Task.isCancelled { return }
            model.requestFailed(error)
            problem = error.localizedDescription
        }
    }
}

struct DestinationRowView: View {
    let row: DestinationRow

    var body: some View {
        HStack(spacing: 12) {
            CountryBadge(code: row.country).frame(width: 34)
            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 6) {
                    if !row.active { DisabledMark() }
                    Text(row.destination).font(.headline)
                        .strikethrough(!row.active)
                        .foregroundStyle(row.active ? Color.primary : Color.secondary)
                        .lineLimit(1)
                }
                HStack(spacing: 12) {
                    if row.queued > 0 { Label("\(row.queued) queued", systemImage: "tray.full") }
                    if row.transferring > 0 { Label("\(row.transferring) running", systemImage: "arrow.up.arrow.down") }
                    if row.hasBadTransfers {
                        Label("\(row.badTransferCount) bad", systemImage: "exclamationmark.triangle.fill").foregroundStyle(.red)
                    }
                    if row.queued == 0 && row.transferring == 0 && !row.hasBadTransfers {
                        Text("No transfers").foregroundStyle(.secondary)
                    }
                }
                .font(.footnote)
            }
            Spacer(minLength: 4)
            // Centred on the row, level with the disclosure chevron.
            StatusPill(code: row.schedulerStatus, user: row.userStatus, active: row.active)
        }
        .padding(.vertical, 2)
    }
}

struct DestinationDetailScreen: View {
    let model: AppModel
    let row: DestinationRow

    @State private var queue: DestinationQueue?
    @State private var hosts: [HostList.Host]?
    /// The hosts this account may open: only these can be touched to open their page.
    @State private var openable: Set<Int> = []
    @State private var problem: String?

    var body: some View {
        List {
            Section("Destination") {
                LabeledContent("Status") { StatusPill(code: row.schedulerStatus, user: row.userStatus, active: row.active) }
                Metric(title: "Enabled", symbol: row.active ? "checkmark.circle.fill" : "xmark.circle.fill",
                       value: row.active ? "Yes" : "No", tint: row.active ? .green : .red)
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
                if row.hasBadTransfers {
                    NavigationLink {
                        TransfersScreen(model: model, destination: row.destination, status: "FAIL", window: .week)
                    } label: {
                        Metric(title: "Bad transfers", symbol: "exclamationmark.triangle.fill", value: "\(row.badTransferCount)",
                               tint: .red, emphasised: true)
                    }
                } else {
                    Metric(title: "Bad transfers", symbol: "exclamationmark.triangle.fill", value: "\(row.badTransferCount)",
                           tint: .secondary)
                }
                if row.hasBadTransfers && !row.failuresReadable {
                    Text("Your account cannot read the failure details of this destination.")
                        .font(.footnote).foregroundStyle(.secondary)
                }
            }
            Section {
                NavigationLink {
                    TransfersScreen(model: model, destination: row.destination)
                } label: {
                    Label("Transfers", systemImage: "list.bullet.rectangle")
                }
            } footer: {
                Text("The data transfers of this destination: search by file name, filter by status, see what happened to each.")
            }
            Section {
                NavigationLink {
                    DestinationSetupScreen(model: model, destination: row.destination)
                } label: {
                    Label("Setup", systemImage: "slider.horizontal.3")
                }
            } footer: {
                Text("Settings, limits, hosts, options and script of this destination.")
            }
            if let hosts, !hosts.isEmpty {
                Section("Hosts") {
                    ForEach(hosts) { host in
                        if openable.contains(host.hostId) {
                            NavigationLink {
                                HostLookupScreen(model: model, hostId: String(host.hostId), name: host.name ?? "Host")
                            } label: { HostRow(host: host) }
                        } else {
                            HostRow(host: host)
                        }
                    }
                }
            }
            if let queue {
                Section("Standby and done") {
                    Metric(title: queue.standby.name, symbol: "pause.circle.fill", value: "\(queue.standby.transfers)",
                           tint: queue.standby.transfers > 0 ? .orange : .secondary)
                    if let bytes = queue.standby.bytes, queue.standby.transfers > 0 {
                        Metric(title: "\(queue.standby.name) data", symbol: "internaldrive", value: Format.bytes(bytes), tint: .secondary)
                    }
                    ForEach(queue.otherStatuses.filter { $0.status != "HOLD" }) { item in
                        Metric(title: item.name, symbol: "circle.dashed", value: "\(item.transfers)", tint: .secondary)
                    }
                    if let done = queue.doneLast24Hours {
                        Metric(title: "Done in the last 24 hours", symbol: "checkmark.circle.fill", value: "\(done.transfers ?? 0)", tint: .green)
                        if let bytes = done.bytes { Metric(title: "Done data", symbol: "internaldrive", value: Format.bytes(bytes), tint: .secondary) }
                        if let latest = Format.observed(done.latestFinishedAt) {
                            Metric(title: "Latest finished", symbol: "clock", value: latest, tint: .secondary)
                        }
                    }
                }
            } else if let problem {
                Section { Text(problem).foregroundStyle(.secondary) }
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
            model.noteReading(build: nil)
            problem = nil
        } catch {
            model.requestFailed(error)
            problem = error.localizedDescription
        }
        // The hosts are extra detail: if they cannot be read, the rest of the screen still shows.
        hosts = try? await tokens.load(APIPaths.hosts(of: row.destination), as: HostList.self).hosts
        // Which of them this account may open (the same permission as the Hosts tab): the others stay plain text.
        if let setups = try? await tokens.load(APIPaths.hostSetups(of: row.destination), as: DestinationHostSetups.self) {
            openable = Set(setups.hosts.filter(\.readable).map(\.hostId))
        }
    }
}

/// One host of a destination, as in the Monitor's list: a green dot before the name when the host is activated, a red
/// crossed circle (and a struck-through name) when it is disabled, then its type and priority.
struct HostRow: View {
    let host: HostList.Host

    var body: some View {
        HStack(spacing: 10) {
            // Same size for both icons, so the names line up.
            Image(systemName: host.enabled ? "circle.fill" : "slash.circle.fill")
                .foregroundStyle(host.enabled ? Color.green : Color.red)
                .font(.system(size: 14))
                .frame(width: 20)
                .accessibilityLabel(host.enabled ? "Host is activated" : "Host is disabled")
            VStack(alignment: .leading, spacing: 2) {
                Text(host.name ?? "Host \(host.hostId)").font(.body)
                    .strikethrough(!host.enabled)
                    .foregroundStyle(host.enabled ? Color.primary : Color.secondary)
                Text([host.type, host.priority.map { "priority \($0)" }].compactMap { $0 }.joined(separator: " · "))
                    .font(.footnote).foregroundStyle(.secondary)
                if let error = host.lastError, !error.isEmpty, (host.last24Hours?.errors ?? 0) > 0 {
                    Text(error).font(.footnote).foregroundStyle(.red).lineLimit(3)
                }
            }
            Spacer()
            if let errors = host.last24Hours?.errors, errors > 0 {
                Text("\(errors) \(errors == 1 ? "error" : "errors") in 24 h").font(.footnote).foregroundStyle(.red)
            }
        }
    }
}
