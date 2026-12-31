import OpenECPDSKit
import SwiftUI

/// What the errors of a host are: for each destination that uses it, the error texts of the last 24 hours grouped with
/// how often and when, then the recent failed attempts.
struct HostErrorsScreen: View {
    let model: AppModel
    let host: HostEntry

    @Environment(\.askAssistant) private var askAssistant
    @State private var results: [DestinationErrors] = []
    @State private var checking: String?
    @State private var finished = false
    @State private var more = false
    @State private var problem: String?

    private var canFilter: Bool { HostErrors.canFilter(on: host.name) }

    var body: some View {
        List {
            Section {
                Text("Entries of the transfer history flagged as errors for \(host.name) in the last 24 hours. They describe what was recorded, not the cause.")
                    .font(.footnote).foregroundStyle(.secondary)
            }
            if !canFilter {
                Section { Text("The server cannot filter on this host name, so its errors cannot be listed here. Look at the destination in the Monitor.").foregroundStyle(.secondary) }
            }
            if let problem {
                Section {
                    Text(problem).foregroundStyle(.secondary)
                    Button("Try again") { Task { await load() } }
                }
            }
            ForEach(results, id: \.destination) { result in
                section(for: result)
            }
            if let checking {
                Section { HStack(spacing: 8) { ProgressView(); Text("Checking \(checking)…").foregroundStyle(.secondary) } }
            } else if finished && results.isEmpty && problem == nil && canFilter {
                Section { Text("No destination uses this host, or none that your account may read.").foregroundStyle(.secondary) }
            }
            if more {
                Section {
                    Text("Only the first \(HostErrors.maxDestinations) destinations that use this host are checked.")
                        .font(.footnote).foregroundStyle(.secondary)
                }
            }
            if canFilter {
                Section {
                    Button("Ask the assistant about these errors", systemImage: "sparkles") { askAssistant(question) }
                } footer: {
                    Text("Opens the Assistant tab and asks the question there.")
                }
            }
        }
        .navigationTitle("Errors")
        .navigationBarTitleDisplayMode(.inline)
        .task { await load() }
        .refreshable { await load() }
    }

    private var question: String {
        let names = results.prefix(3).map(\.destination)
        let where_ = names.isEmpty ? "" : " It is used by " + names.joined(separator: ", ") + "."
        return "What are the errors of host \(host.name) in the last 24 hours, and what do they show?" + where_
    }

    @ViewBuilder private func section(for result: DestinationErrors) -> some View {
        switch result.outcome {
        case .denied:
            Section(result.destination) {
                Text("Your account may not read the failures of this destination.").foregroundStyle(.secondary)
            }
        case let .failed(message):
            Section(result.destination) { Text(message).foregroundStyle(.secondary) }
        case let .found(analysis, traces):
            if (analysis.errors ?? 0) == 0 {
                Section(result.destination) {
                    Text("No errors for this host here: \(analysis.historyEntries ?? 0) attempts in the last 24 hours.")
                        .foregroundStyle(.secondary)
                }
            } else {
                Section {
                    ForEach(analysis.errorTexts) { text in ErrorTextRow(item: text) }
                } header: {
                    Text(result.destination)
                } footer: {
                    Text("\(analysis.errors ?? 0) errors in \(analysis.historyEntries ?? 0) attempts."
                         + (analysis.errorTextsCoverage.map { $0 == "complete" ? "" : " Texts cover \($0)." } ?? ""))
                }
                if !traces.isEmpty {
                    Section("Recent failed attempts · \(result.destination)") {
                        ForEach(traces) { trace in
                            NavigationLink {
                                DeliveryTraceScreen(model: model, destination: result.destination, trace: trace)
                            } label: { TraceRow(trace: trace) }
                        }
                    }
                }
            }
        }
    }

    private func load() async {
        guard canFilter, let (_, tokens) = model.tokenContext() else { finished = true; return }
        results = []
        problem = nil
        more = false
        finished = false
        defer { checking = nil; finished = true }
        let uses = await HostDestinationsSection.load(model: model, host: host)
        var names: [String] = []
        for item in uses?.destinations ?? [] where !names.contains(item.destination) { names.append(item.destination) }
        more = names.count > HostErrors.maxDestinations || uses?.truncated == true
        for name in names.prefix(HostErrors.maxDestinations) {
            if Task.isCancelled { return }
            checking = name
            do {
                results.append(try await tokens.hostErrors(destination: name, host: host.name))
            } catch {
                if Task.isCancelled { return }
                model.requestFailed(error)
                problem = error.localizedDescription
                return
            }
        }
    }
}

/// One error text: what it says, how many times and when.
private struct ErrorTextRow: View {
    let item: FailureAnalysis.ErrorText

    private func moment(_ iso: String?) -> String? {
        guard let iso, let date = ISODate.parse(iso) else { return nil }
        return date.formatted(date: .abbreviated, time: .shortened)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(item.text).lineLimit(6).textSelection(.enabled)
            HStack(spacing: 8) {
                if let count = item.errors { Text("× \(count)").bold().foregroundStyle(.red) }
                if let share = item.share { Text(share) }
                if let first = moment(item.firstAt), let last = moment(item.lastAt) {
                    Text(first == last ? first : "\(first) – \(last)")
                }
            }
            .font(.footnote).foregroundStyle(.secondary)
        }
        .padding(.vertical, 2)
    }
}

private struct TraceRow: View {
    let trace: DeliveryTraces.Trace

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(trace.transfer.map { "Transfer \($0)" } ?? "Attempt")
            HStack(spacing: 8) {
                if let at = Format.observed(trace.at) { Text(at) }
                if let server = trace.server { Text(server) }
                if let protocolName = trace.protocolName { Text(protocolName) }
            }
            .font(.footnote).foregroundStyle(.secondary)
        }
    }
}

/// What the transfer module reported during one failed attempt.
struct DeliveryTraceScreen: View {
    let model: AppModel
    let destination: String
    let trace: DeliveryTraces.Trace

    var body: some View {
        List {
            Section {
                if let transfer = trace.transfer {
                    NavigationLink {
                        TransferDetailScreen(model: model, destination: destination, transferId: transfer)
                    } label: { LabeledContent("Transfer", value: String(transfer)) }
                }
                if let at = Format.observed(trace.at) { LabeledContent("When", value: at) }
                if let host = trace.host { LabeledContent("Host", value: host) }
                if let server = trace.server { LabeledContent("Transfer server", value: server) }
                if let protocolName = trace.protocolName { LabeledContent("Protocol", value: protocolName) }
            }
            Section {
                Text(trace.trace ?? "No trace was kept.")
                    .font(.system(.footnote, design: .monospaced))
                    .textSelection(.enabled)
            } header: {
                Text("Trace")
            } footer: {
                Text("What the transfer module reported during this attempt. Only the first and the last lines are kept when it is long.")
            }
        }
        .navigationTitle("Failed attempt")
        .navigationBarTitleDisplayMode(.inline)
    }
}
