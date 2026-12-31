import OpenECPDSKit
import SwiftUI

/// How a transfer status is coloured.
func transferColor(_ code: String) -> Color {
    switch TransferStatus.tone(code) {
    case .done: .green
    case .running: .blue
    case .queued: .secondary
    case .retry: .orange
    case .problem: .red
    case .quiet: .secondary
    }
}

/// Hands a question to the Assistant tab: it is asked there as soon as the assistant is ready.
typealias AskAssistant = @MainActor (String) -> Void

private struct AskAssistantKey: EnvironmentKey {
    static let defaultValue: AskAssistant = { _ in }
}

extension EnvironmentValues {
    var askAssistant: AskAssistant {
        get { self[AskAssistantKey.self] }
        set { self[AskAssistantKey.self] = newValue }
    }
}

/// The transfers of one destination, newest first, in pages: search by file name, one status, one period.
struct TransfersScreen: View {
    let model: AppModel
    let destination: String

    @State private var search: TransferSearch
    @State private var draft: String
    @State private var rows: [TransferRow] = []
    @State private var nextCursor: String?
    @State private var capped = false
    @State private var loading = false
    @State private var loadedOnce = false
    @State private var problem: String?
    /// Counts the searches: an answer to an earlier one is ignored.
    @State private var generation = 0
    /// The end of the period, fixed for one search: the server accepts the next page only for the very same period.
    @State private var windowEnd = Date()
    /// A failure to load the following page, shown under the list so that the transfers already loaded stay in view.
    @State private var moreProblem: String?

    init(model: AppModel, destination: String, status: String? = nil, window: TransferWindow = .day) {
        self.model = model
        self.destination = destination
        _search = State(initialValue: TransferSearch(status: status, window: window))
        _draft = State(initialValue: "")
    }

    private var filtersActive: Bool { search.status != nil || search.window != .day }

    var body: some View {
        List {
            if let problem {
                Section {
                    Text(problem).foregroundStyle(.secondary)
                    Button("Try again") { Task { await reload() } }
                }
            }
            if !draft.isEmpty && !TransferSearch.isAcceptable(draft.trimmingCharacters(in: .whitespaces)) {
                Section {
                    Text("The server searches file names made of letters, digits, spaces and . _ / @ = + , : ~ -, up to 128 characters.")
                        .font(.footnote).foregroundStyle(.secondary)
                }
            }
            ForEach(TransferGrouping.days(rows), id: \.start) { day in
                Section(TransferGrouping.heading(day.start)) {
                    ForEach(day.rows) { row in
                        NavigationLink {
                            TransferDetailScreen(model: model, destination: destination, row: row)
                        } label: { TransferRowView(row: row) }
                        .onAppear { if row.id == rows.last?.id { loadMore() } }
                    }
                }
            }
            Section {
                if loading { HStack(spacing: 8) { ProgressView(); Text("Loading…").foregroundStyle(.secondary) } }
                if let moreProblem {
                    Text(moreProblem).font(.footnote).foregroundStyle(.secondary)
                    Button("Load more") { self.moreProblem = nil; loadMore() }
                }
                if capped {
                    Text("Only the \(TransferSearch.maxTransfers) newest transfers are shown. Narrow the search to see others.")
                        .font(.footnote).foregroundStyle(.secondary)
                }
            } footer: {
                Text("The period applies to the product time of a transfer, the date the Monitor shows, not to the time of delivery.")
            }
        }
        .overlay {
            if loadedOnce && rows.isEmpty && problem == nil {
                ContentUnavailableView("No transfers", systemImage: "tray", description: Text(emptyMessage))
            }
        }
        .navigationTitle("Transfers")
        .navigationBarTitleDisplayMode(.inline)
        .searchable(text: $draft, prompt: "Part of a file name")
        .onSubmit(of: .search) { apply() }
        .onChange(of: draft) { _, text in if text.isEmpty && !search.text.isEmpty { search.text = "" } }
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Menu {
                    Picker("Status", selection: $search.status) {
                        Text("All statuses").tag(String?.none)
                        ForEach(TransferStatus.table, id: \.code) { Text($0.name).tag(String?.some($0.code)) }
                    }
                    Picker("Period", selection: $search.window) {
                        ForEach(TransferWindow.allCases) { Text($0.title).tag($0) }
                    }
                } label: {
                    Image(systemName: filtersActive ? "line.3.horizontal.decrease.circle.fill" : "line.3.horizontal.decrease.circle")
                }
                .accessibilityLabel("Filter the transfers")
            }
        }
        .task(id: search) { await reload() }
        .refreshable { await reload() }
    }

    private var emptyMessage: String {
        var parts = [search.window.title.lowercased()]
        if let status = search.status { parts.append("status \(TransferStatus.name(status))") }
        if !search.trimmedText.isEmpty { parts.append("file name containing “\(search.trimmedText)”") }
        return "None in the " + parts.joined(separator: ", ") + "."
    }

    private func apply() {
        let text = draft.trimmingCharacters(in: .whitespaces)
        guard TransferSearch.isAcceptable(text) else { return }
        search.text = text
    }

    private func reload() async {
        generation += 1
        windowEnd = Date()
        moreProblem = nil
        rows = []
        nextCursor = nil
        capped = false
        problem = nil
        loadedOnce = false
        await loadPage(cursor: nil, generation: generation)
    }

    private func loadMore() {
        guard let cursor = nextCursor, !loading, moreProblem == nil else { return }
        let current = generation
        Task { await loadPage(cursor: cursor, generation: current) }
    }

    private func loadPage(cursor: String?, generation current: Int) async {
        guard let (_, tokens) = model.tokenContext() else { return }
        loading = true
        defer { if current == generation { loading = false } }
        do {
            let page = try await tokens.load(search.path(of: destination, cursor: cursor, now: windowEnd), as: TransferPage.self)
            guard current == generation, !Task.isCancelled else { return }
            var known = Set(rows.map(\.id))
            rows += page.transfers.filter { known.insert($0.id).inserted }
            let more = page.truncated == true ? page.nextCursor : nil
            if rows.count >= TransferSearch.maxTransfers {
                capped = more != nil
                nextCursor = nil
            } else {
                nextCursor = more
            }
            loadedOnce = true
        } catch {
            guard current == generation, !Task.isCancelled else { return }
            if cursor != nil {
                // The list already on the screen stays; only the next page is missing.
                moreProblem = "The next transfers could not be loaded: " + error.localizedDescription
                model.requestFailed(error)
                return
            }
            if case let PairingError.server(status, _) = error, status == 403 {
                problem = "Your account may not list the transfers of this destination."
            } else if case let PairingError.server(status, _) = error, status == 400 {
                problem = "The server refused this search. Try a shorter period or another file name."
            } else {
                problem = error.localizedDescription
                model.requestFailed(error)
            }
            loadedOnce = true
        }
    }
}

/// One line of the list: the file, its status, size and time.
private struct TransferRowView: View {
    let row: TransferRow

    private var when: String? {
        let (verb, iso): (String, String?) =
            row.finishedAt != nil ? ("finished", row.finishedAt)
            : row.startedAt != nil ? ("started", row.startedAt)
            : ("scheduled", row.scheduledAt ?? row.productTime)
        guard let iso, let date = ISODate.parse(iso) else { return nil }
        return "\(verb) \(date.formatted(date: .omitted, time: .shortened))"
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(row.target ?? "Transfer \(row.transferId)")
                .lineLimit(1).truncationMode(.middle)
            HStack(spacing: 6) {
                Text(row.statusName)
                    .font(.caption.weight(.semibold))
                    .padding(.horizontal, 8).padding(.vertical, 2)
                    .foregroundStyle(transferColor(row.status))
                    .background(transferColor(row.status).opacity(0.15), in: Capsule())
                if let size = row.size { Text(Format.bytes(size)) }
                if let when { Text(when) }
            }
            .font(.footnote).foregroundStyle(.secondary)
        }
        .accessibilityElement(children: .combine)
    }
}

/// One transfer: its numbers and times, then what happened to it step by step.
struct TransferDetailScreen: View {
    let model: AppModel
    let destination: String
    let transferId: Int
    private let row: TransferRow?

    @Environment(\.askAssistant) private var askAssistant
    @State private var detail: TransferDetail?
    @State private var problem: String?

    /// From a line of the list, which already has the numbers.
    init(model: AppModel, destination: String, row: TransferRow) {
        self.model = model
        self.destination = destination
        self.row = row
        transferId = row.transferId
    }

    /// From a number only, for example from a failed attempt: the page loads it.
    init(model: AppModel, destination: String, transferId: Int) {
        self.model = model
        self.destination = destination
        self.row = nil
        self.transferId = transferId
    }

    private var transfer: TransferRow { detail?.transfer ?? row ?? TransferRow(transferId: transferId) }

    private func time(_ iso: String?) -> String? { Format.observed(iso) }

    @ViewBuilder private func line(_ title: String, _ value: String?) -> some View {
        if let value, !value.isEmpty { LabeledContent(title) { Text(value).multilineTextAlignment(.trailing) } }
    }

    var body: some View {
        List {
            Section("File") {
                Text(transfer.target ?? "Transfer \(transfer.transferId)").textSelection(.enabled)
                LabeledContent("Status") {
                    Text(transfer.statusName).foregroundStyle(transferColor(transfer.status)).bold()
                }
                line("Reported by the system as", transfer.userStatus)
            }
            Section("Transfer") {
                line("Number", String(transfer.transferId))
                line("Size", transfer.size.map(Format.bytes))
                if let sent = transfer.sent, sent > 0 { line("Sent", Format.bytes(sent)) }
                line("Host", transfer.host)
                line("Product time", time(transfer.productTime))
                line("Scheduled", time(transfer.scheduledAt))
                line("Queued", time(transfer.queuedAt))
                line("Started", time(transfer.startedAt))
                line("Finished", time(transfer.finishedAt))
                line("Last failure", time(transfer.lastFailureAt))
                line("Starts", transfer.starts.map(String.init))
                line("Requeues", transfer.requeues.map(String.init))
            }
            if let comment = transfer.comment, !comment.isEmpty {
                Section("Comment") { Text(comment).textSelection(.enabled) }
            }
            historySection
            Section {
                Button("Ask the assistant about this transfer", systemImage: "sparkles") {
                    askAssistant(question)
                }
            } footer: {
                Text("Opens the Assistant tab and asks the question there.")
            }
        }
        // Verbatim: a number in a title would get a thousands separator ("4.730") from the phone's language.
        .navigationTitle(Text(verbatim: "Transfer \(transfer.transferId)"))
        .navigationBarTitleDisplayMode(.inline)
        .task { await load() }
        .refreshable { await load() }
    }

    private var question: String {
        let id = transfer.transferId
        if TransferStatus.tone(transfer.status) == .problem || transfer.lastFailureAt != nil {
            return "What was the problem for transfer \(id) of destination \(destination)?"
        }
        return "What is the state of transfer \(id) of destination \(destination), and was it delivered?"
    }

    @ViewBuilder private var historySection: some View {
        if let detail, !detail.history.isEmpty {
            Section {
                // By position: two steps of the same second, status and host (quick retries) would share an identity.
                ForEach(Array(detail.history.enumerated()), id: \.offset) { _, step in
                    VStack(alignment: .leading, spacing: 2) {
                        HStack {
                            Text(step.statusName).bold().foregroundStyle(step.error == true ? Color.red : transferColor(step.status))
                            Spacer()
                            if let at = time(step.at) { Text(at).font(.footnote).foregroundStyle(.secondary) }
                        }
                        if let host = step.host, !host.isEmpty {
                            Text(host + (step.server.map { " · " + $0 } ?? "")).font(.footnote).foregroundStyle(.secondary)
                        }
                        if let comment = step.comment, !comment.isEmpty {
                            Text(comment).font(.footnote).textSelection(.enabled)
                        }
                    }
                }
            } header: {
                Text("History, newest first")
            } footer: {
                if detail.historyTruncated == true { Text("Only the 50 newest steps are shown.") }
                else if detail.commentsIncluded == false { Text("Your account cannot read the failure details of this destination.") }
            }
        } else if let problem {
            Section { Text(problem).foregroundStyle(.secondary) }
        }
    }

    private func load() async {
        guard let (_, tokens) = model.tokenContext() else { return }
        do {
            detail = try await tokens.load(APIPaths.transfer(of: destination, id: transferId), as: TransferDetail.self)
            problem = nil
        } catch {
            if case let PairingError.server(status, _) = error, status == 404 {
                problem = "The server no longer has this transfer."
            } else {
                problem = error.localizedDescription
                model.requestFailed(error)
            }
        }
    }
}
