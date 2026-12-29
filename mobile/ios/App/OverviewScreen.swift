import OpenECPDSKit
import SwiftUI

struct OverviewScreen: View {
    let model: AppModel
    let manage: () -> Void

    @State private var overview: Overview?
    @State private var problem: String?
    @State private var loading = false

    var body: some View {
        NavigationStack {
            Group {
                if !model.hasToken {
                    NotPairedView(model: model)
                } else if let overview {
                    content(overview)
                } else if let problem {
                    ProblemView(text: problem) { Task { await load() } }
                } else {
                    ProgressView()
                }
            }
            .navigationTitle("Overview")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { InstanceToolbar(model: model, manage: manage) }
        }
        .task(id: model.active?.id) { overview = nil; problem = nil; await load() }
        .task(id: model.hasToken) { if model.hasToken && overview == nil { await load() } }
    }

    private func content(_ o: Overview) -> some View {
        List {
            Section("Destinations") {
                Metric(title: "Total", symbol: "externaldrive.connected.to.line.below", value: "\(o.destinations)")
                Metric(title: "Enabled", symbol: "checkmark.circle.fill", value: "\(o.enabled)", tint: .green)
                Metric(title: "Disabled", symbol: "nosign", value: "\(o.disabled)", tint: .secondary)
            }
            Section {
                Metric(title: "With bad transfers", symbol: "exclamationmark.triangle.fill", value: "\(o.withBadTransfers)",
                       tint: o.withBadTransfers > 0 ? .red : .secondary, emphasised: o.withBadTransfers > 0)
                Metric(title: "Stuck", symbol: "hourglass", value: "\(o.stuck)",
                       tint: o.stuck > 0 ? .orange : .secondary, emphasised: o.stuck > 0)
                Metric(title: "With queued transfers", symbol: "tray.full", value: "\(o.withQueuedTransfers)", tint: .secondary)
            } header: {
                Text("Needs a look")
            } footer: {
                if let means = o.stuckMeans { Text("Stuck: \(means).") }
            }
            Section("Transfers") {
                Metric(title: "Queued", symbol: "tray.full.fill", value: "\(o.queuedTransfers)", tint: .blue)
                Metric(title: "Running", symbol: "arrow.up.arrow.down.circle.fill", value: "\(o.runningTransfers)", tint: .green)
            }
            if !o.bySchedulerStatus.isEmpty {
                Section("Scheduler status") {
                    ForEach(o.bySchedulerStatus) { item in
                        Metric(title: item.status, symbol: statusSymbol(item.status, active: true),
                               value: "\(item.destinations)", tint: statusColor(item.status, active: true))
                    }
                }
            }
            Section {
            } footer: {
                VStack(alignment: .leading) {
                    if let when = Format.observed(o.observedAt) { Text("Read \(when)") }
                    if let build = o.build { Text("OpenECPDS \(build)") }
                }
            }
        }
        .refreshable { await load() }
    }

    private func load() async {
        guard let (_, tokens) = model.tokenContext(), model.hasToken, !loading else { return }
        loading = true
        defer { loading = false }
        do {
            overview = try await tokens.load(APIPaths.overview, as: Overview.self)
            problem = nil
        } catch {
            model.refreshToken()
            if overview == nil { problem = error.localizedDescription }
        }
    }
}
