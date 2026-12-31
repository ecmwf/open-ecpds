import OpenECPDSKit
import SwiftUI

/// Search in the navigation bar, only while the list is shown: on the map it would be one more box in the way.
private struct SearchInList: ViewModifier {
    let active: Bool
    @Binding var text: String

    func body(content: Content) -> some View {
        if active {
            content.searchable(text: $text, placement: .navigationBarDrawer(displayMode: .automatic), prompt: "Search hosts")
        } else {
            content
        }
    }
}

/// Every host the user may open, as a list or on a map, with search and filters done on the phone.
struct HostsScreen: View {
    enum Layout: String, CaseIterable, Identifiable {
        case list = "List"
        case map = "Map"
        var id: String { rawValue }
        var symbol: String { self == .list ? "list.bullet" : "map" }
    }

    let model: AppModel
    let manage: () -> Void

    @State private var hosts: [HostEntry] = []
    @State private var truncated = false
    @State private var problem: String?
    @State private var loaded = false
    @State private var filter = HostFilter()
    @State private var layout = Layout.list
    @State private var mapStyle = HostMapStyle.standard
    @State private var selected: String?
    /// The server the hosts on screen were loaded from, to start from nothing when another server is chosen.
    @State private var loadedFor: UUID?
    /// When the list on screen is a saved copy that is being refreshed; nil once it comes from the server.
    @State private var savedAt: Date?
    @State private var refreshing = false

    private var shown: [HostEntry] { filter.apply(to: hosts) }

    var body: some View {
        NavigationStack {
            Group {
                if !model.hasToken {
                    NotPairedView(model: model)
                } else if let problem, hosts.isEmpty {
                    ProblemView(text: problem) { Task { await reload() } }
                } else if !loaded {
                    ProgressView("Loading hosts…")
                } else if hosts.isEmpty {
                    ContentUnavailableView("No hosts", systemImage: "server.rack",
                                           description: Text("This account cannot open any host."))
                } else {
                    switch layout {
                    case .list: list
                    case .map: map
                    }
                }
            }
            // The list is the screen's own scrolling view, so the search box hides when scrolling, as on Destinations.
            .modifier(SearchInList(active: layout == .list && model.hasToken, text: $filter.text))
            .navigationTitle("Hosts")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                InstanceToolbar(model: model, manage: manage)
                tools
            }
            .navigationDestination(for: HostEntry.self) { HostDetailScreen(model: model, host: $0) }
        }
        // Again when another server is chosen, and when this phone gets its token (pairing) for the one shown.
        .task(id: "\(model.active?.id.uuidString ?? "-")/\(model.hasToken)") { await reload() }
    }

    /// The top right menu: List or Map, the map style on the map, then the filters.
    @ToolbarContentBuilder private var tools: some ToolbarContent {
        ToolbarItem(placement: .topBarTrailing) {
            if model.hasToken && !hosts.isEmpty {
                Menu {
                    Picker("View", selection: $layout) {
                        ForEach(Layout.allCases) { Label($0.rawValue, systemImage: $0.symbol).tag($0) }
                    }
                    if layout == .map {
                        // Names only: there is no good icon for 3D.
                        Section("Map style") {
                            Picker("Map style", selection: $mapStyle) {
                                ForEach(HostMapStyle.allCases) { Text($0.rawValue).tag($0) }
                            }
                        }
                    }
                    Section("Filter") {
                        Picker("Show", selection: $filter.state) {
                            ForEach(HostFilter.State.allCases) { Text($0.title).tag($0) }
                        }
                        Picker("Type", selection: $filter.type) {
                            Text("All types").tag(String?.none)
                            ForEach(HostFilter.types(in: hosts), id: \.self) { Text($0).tag(String?.some($0)) }
                        }
                        if filtering {
                            Button("Clear filters", systemImage: "xmark.circle") { filter = HostFilter(text: filter.text) }
                        }
                    }
                } label: {
                    Image(systemName: filtering ? "ellipsis.circle.fill" : "ellipsis.circle")
                }
                .accessibilityLabel("View and filter")
            }
        }
    }

    /// What is still going on, after the count.
    private var status: String {
        if let savedAt {
            return ". Saved list from \(savedAt.formatted(.relative(presentation: .named)))" + (refreshing ? ", updating…" : "")
        }
        return refreshing ? ". Loading more…" : ""
    }

    private var filtering: Bool { filter.state != .all || filter.type != nil }

    private var list: some View {
        List {
            if let problem, !hosts.isEmpty {
                Section {
                    Label("Could not update the list: \(problem)", systemImage: "exclamationmark.triangle")
                        .font(.footnote).foregroundStyle(.orange)
                }
            }
            Section {
                ForEach(shown) { host in
                    NavigationLink(value: host) { HostRowView(host: host) }
                }
            } footer: {
                if loaded {
                    Text("\(shown.count) of \(hosts.count) hosts shown"
                         + (truncated ? ". Only the first \(hosts.count) are loaded." : "")
                         + status)
                }
            }
            if loaded && shown.isEmpty {
                ContentUnavailableView.search
            }
        }
        .listStyle(.insetGrouped)
        .refreshable { await reload() }
    }

    private var map: some View {
        let placed = shown.filter { $0.coordinate != nil }
        return ZStack {
            HostMapView(hosts: placed, style: mapStyle, selection: $selected)
            VStack(spacing: 8) {
                legend(placed: placed.count, of: shown.count)
                Spacer()
                if let host = shown.first(where: { $0.id == selected }) {
                    NavigationLink(value: host) { SelectedHostCard(host: host) }.buttonStyle(.plain)
                }
            }
            .padding(.horizontal)
            .padding(.top, 8)
            // Leaves room under the card for Apple's logo and legal link, which must stay visible.
            .padding(.bottom, 44)
        }
    }

    /// One line: what the colours mean, and how many of the hosts are on the map (the others are only in the list).
    private func legend(placed: Int, of count: Int) -> some View {
        HStack(spacing: 16) {
            Label("OK", systemImage: "circle.fill").foregroundStyle(.green)
            Label("Errors", systemImage: "circle.fill").foregroundStyle(.red)
            Label("Disabled", systemImage: "circle.fill").foregroundStyle(.secondary)
            Text("· \(placed) of \(count) on map").foregroundStyle(.secondary)
        }
        .labelStyle(LegendLabelStyle())
        .font(.subheadline)
        .padding(.horizontal, 18).padding(.vertical, 11)
        .background(.regularMaterial, in: Capsule())
    }

    private func reload() async {
        let server = model.active?.id
        if loadedFor != server {
            // Another server: never keep showing the hosts (or the filters and the selection) of the previous one.
            hosts = []; truncated = false; problem = nil; loaded = false; selected = nil; savedAt = nil
            filter = HostFilter(); loadedFor = server
            // The copy of the last visit is shown at once, while the server is asked again.
            if let server, model.hasToken {
                let copy = await Task.detached(priority: .userInitiated) { HostCache.standard.load(for: server) }.value
                if let copy, server == model.active?.id, hosts.isEmpty {
                    hosts = copy.hosts; truncated = copy.truncated; savedAt = copy.savedAt; loaded = true
                }
            }
        }
        guard model.hasToken, let (_, tokens) = model.tokenContext() else { return }
        refreshing = true
        defer { refreshing = false }
        // With nothing on screen the list grows page by page; otherwise it is replaced when it is complete, so that
        // a list already shown does not shrink to the first page and grow again.
        let growing = hosts.isEmpty
        do {
            for try await step in await tokens.hostPages() {
                // The person may have switched server while this was loading: the answer is then for the wrong one.
                guard server == model.active?.id else { return }
                if growing || step.finished {
                    hosts = step.hosts
                    loaded = true
                    if step.finished { truncated = step.truncated }
                }
                if step.finished {
                    model.noteReading(build: nil)
                    savedAt = nil
                    problem = nil
                    if let server {
                        let snapshot = HostSnapshot(hosts: step.hosts, truncated: step.truncated)
                        Task.detached(priority: .utility) { HostCache.standard.save(snapshot, for: server) }
                    }
                }
            }
            // The consumer was cancelled (a newer reload, or the screen went away): not a failure.
            if Task.isCancelled { return }
            if selected.map({ id in !hosts.contains { $0.id == id } }) == true { selected = nil }
        } catch {
            // A reload that was replaced by a newer one (server switch, leaving the tab) is not a failure.
            if Task.isCancelled || error is CancellationError || (error as? URLError)?.code == .cancelled { return }
            guard server == model.active?.id else { return }
            model.requestFailed(error)
            problem = error.localizedDescription
        }
        loaded = true
    }
}

private struct LegendLabelStyle: LabelStyle {
    func makeBody(configuration: Configuration) -> some View {
        HStack(spacing: 6) {
            configuration.icon.font(.system(size: 11))
            configuration.title.foregroundStyle(.secondary)
        }
    }
}

struct HostRowView: View {
    let host: HostEntry

    var body: some View {
        HStack(spacing: 12) {
            Image(systemName: hostSymbol(host.type)).frame(width: 28).foregroundStyle(hostTint(host))
            VStack(alignment: .leading, spacing: 2) {
                Text(host.name).font(.headline)
                HStack(spacing: 6) {
                    if let flag = CountryFlag.emoji(for: host.countryCode) { Text(flag) }
                    Text([host.type, host.place ?? host.address].compactMap { $0 }.joined(separator: " · "))
                        .font(.footnote).foregroundStyle(.secondary).lineLimit(1)
                }
            }
            Spacer()
            if !host.enabled {
                Text("Disabled").font(.caption.bold()).padding(.horizontal, 8).padding(.vertical, 2)
                    .background(Color.secondary.opacity(0.15), in: Capsule()).foregroundStyle(.secondary)
            } else if host.hasErrors {
                Label("\(host.errorsLast24Hours)", systemImage: "exclamationmark.triangle.fill")
                    .font(.footnote.bold()).foregroundStyle(.red)
            }
        }
        .padding(.vertical, 2)
    }
}

/// The host chosen on the map: a short summary that opens the detail.
struct SelectedHostCard: View {
    let host: HostEntry

    var body: some View {
        HStack {
            HostRowView(host: host)
            Image(systemName: "chevron.right").foregroundStyle(.tertiary)
        }
        .padding(12)
        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 14))
    }
}

struct HostDetailScreen: View {
    let model: AppModel
    let host: HostEntry

    @State private var uses: HostDestinations?

    var body: some View {
        List {
            Section("Host") {
                Metric(title: "Enabled", symbol: host.enabled ? "checkmark.circle.fill" : "nosign",
                       value: host.enabled ? "Yes" : "No", tint: host.enabled ? .green : .secondary)
                if let type = host.type {
                    Metric(title: "Type", symbol: hostSymbol(type), value: type)
                }
                if let recent = host.last24Hours {
                    Metric(title: "Errors, last 24 h", symbol: "exclamationmark.triangle.fill",
                           value: "\(recent.errors ?? 0) of \(recent.historyEntries ?? 0)",
                           tint: host.hasErrors ? .red : .secondary, emphasised: host.hasErrors)
                    if let last = Format.observed(recent.lastErrorAt) {
                        Metric(title: "Latest error", symbol: "clock", value: last, tint: .secondary)
                    }
                } else {
                    Text("The errors of the last 24 hours could not be counted.").font(.footnote).foregroundStyle(.secondary)
                }
            }
            if host.hasErrors {
                Section {
                    NavigationLink {
                        HostErrorsScreen(model: model, host: host)
                    } label: {
                        Label("What are the errors?", systemImage: "list.bullet.clipboard")
                    }
                } footer: {
                    Text("The error texts of the last 24 hours, how often and when, and the failed attempts.")
                }
            }
            if let coordinate = host.coordinate {
                Section("Where") {
                    HostLocationMap(host: host, latitude: coordinate.latitude, longitude: coordinate.longitude)
                        .frame(height: 200)
                        .listRowInsets(EdgeInsets())
                    if let place = host.place {
                        LabeledContent {
                            Text(place).multilineTextAlignment(.trailing)
                        } label: {
                            Label { Text("Place") } icon: {
                                if let flag = CountryFlag.emoji(for: host.countryCode) { Text(flag) } else { Image(systemName: "mappin") }
                            }
                        }
                    }
                    Link(destination: Self.mapsURL(host, coordinate.latitude, coordinate.longitude)) {
                        Label("Open in Maps", systemImage: "arrow.up.right.square")
                    }
                }
            }
            Section("Connection") {
                if let address = host.address, !address.isEmpty {
                    LabeledContent("Address") { Text(address).textSelection(.enabled).multilineTextAlignment(.trailing) }
                }
                if let network = host.network, !network.isEmpty { LabeledContent("Network", value: network) }
                if let method = host.transferMethod, !method.isEmpty { LabeledContent("Transfer method", value: method) }
                if let cloud = host.cloud { LabeledContent("Cloud", value: cloud) }
                if let count = host.destinations {
                    LabeledContent("Used by", value: count == 1 ? "1 destination" : "\(count) destinations")
                }
            }
            if APIPaths.hostSetting(of: host.hostId) != nil {
                Section {
                    NavigationLink {
                        HostSettingsLoader(model: model, host: host)
                    } label: {
                        Label("Setup", systemImage: "slider.horizontal.3")
                    }
                } footer: {
                    Text("Login, directory, limits, connection check, options and script of this host.")
                }
            }
            HostDestinationsSection(model: model, uses: uses)
            if let comment = host.comment, !comment.isEmpty {
                Section("Comment") { Text(comment).textSelection(.enabled) }
            }
        }
        .task { uses = await HostDestinationsSection.load(model: model, host: host) }
        .navigationTitle(host.name)
        .navigationBarTitleDisplayMode(.inline)
    }

    static func mapsURL(_ host: HostEntry, _ latitude: Double, _ longitude: Double) -> URL {
        var parts = URLComponents(string: "https://maps.apple.com/")!
        parts.queryItems = [URLQueryItem(name: "ll", value: "\(latitude),\(longitude)"),
                            URLQueryItem(name: "q", value: host.name)]
        return parts.url ?? URL(string: "https://maps.apple.com/")!
    }
}
