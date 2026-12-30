import OpenECPDSKit
import SwiftUI
import UIKit

/// Technical checks of the connection to the active server, with their result on a page of its own.
struct DiagnosticsScreen: View {
    let model: AppModel

    var body: some View {
        List {
            if let server = model.active {
                Section("Server") {
                    LabeledContent("Name", value: server.name)
                    if let reading = model.readings[server.id] {
                        if let build = reading.build { LabeledContent("Version", value: build) }
                        LastReadRow(reading: reading)
                    }
                    LabeledContent("This phone") {
                        Text(model.hasToken ? "Paired" : "Not paired")
                            .foregroundStyle(model.hasToken ? Color.primary : Color.secondary)
                    }
                    ServerStateRow(state: model.serverState)
                }
            }
            Section("Run") {
                action("Test the connection", systemImage: "network") { await model.checkServer() }
                if model.hasToken {
                    action("Renew access now", systemImage: "arrow.triangle.2.circlepath") { await model.renewNow() }
                    action("Show capabilities", systemImage: "list.bullet.rectangle") {
                        await model.get(APIPaths.capabilities, title: "Capabilities")
                    }
                    action("Show overview", systemImage: "gauge.with.dots.needle.67percent") {
                        await model.get(APIPaths.overview, title: "Overview")
                    }
                }
            }
            if model.busy {
                Section { HStack(spacing: 8) { ProgressView(); Text("Working…").foregroundStyle(.secondary) } }
            }
            if let report = model.report {
                Section {
                    // A long result stays inside this page, which scrolls; it can be selected, copied or shared.
                    Text(report.text)
                        .font(.system(.footnote, design: .monospaced))
                        .foregroundStyle(report.failed ? Color.red : Color.primary)
                        .textSelection(.enabled)
                    Button("Copy", systemImage: "doc.on.doc") { UIPasteboard.general.string = report.text }
                    ShareLink(item: report.text) { Label("Share", systemImage: "square.and.arrow.up") }
                    Button("Clear", systemImage: "xmark.circle", role: .destructive) { model.report = nil }
                } header: {
                    Text("\(report.title) · \(report.at.formatted(date: .omitted, time: .standard))")
                }
            }
        }
        .navigationTitle("Diagnostics")
        .navigationBarTitleDisplayMode(.inline)
    }

    private func action(_ title: String, systemImage: String, run: @escaping () async -> Void) -> some View {
        Button(title, systemImage: systemImage) { Task { await run() } }
            .disabled(model.busy)
    }
}

/// Whether the server answered the last time the app asked it, and if not since when and why.
private struct ServerStateRow: View {
    let state: ServerState?

    var body: some View {
        switch state {
        case .answering?:
            LabeledContent("Server") { Text("Answering").foregroundStyle(.green) }
        case let .notAnswering(since, reason)?:
            VStack(alignment: .leading, spacing: 2) {
                LabeledContent("Server") { Text("Not answering").foregroundStyle(.orange) }
                Text("Since \(since.formatted(.relative(presentation: .named))): \(reason)")
                    .font(.footnote).foregroundStyle(.secondary)
            }
        case nil:
            LabeledContent("Server") { Text("Not asked yet").foregroundStyle(.secondary) }
        }
    }
}

/// "Last read  2 minutes ago", renewed every half minute; orange when the server has not answered for over an hour.
private struct LastReadRow: View {
    let reading: ServerReading

    var body: some View {
        TimelineView(.periodic(from: .now, by: 30)) { context in
            LabeledContent("Last read") {
                Text(reading.at.formatted(.relative(presentation: .named, unitsStyle: .wide)))
                    .foregroundStyle(reading.isStale(at: context.date) ? Color.orange : Color.secondary)
            }
        }
    }
}
