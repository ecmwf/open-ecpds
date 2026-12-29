import OpenECPDSKit
import SwiftUI

/// The menu at the top of every tab: which Monitor the app talks to. One instance is active at a time.
struct InstanceToolbar: ToolbarContent {
    let model: AppModel
    let manage: () -> Void

    var body: some ToolbarContent {
        ToolbarItem(placement: .principal) {
            Menu {
                ForEach(model.book.instances) { instance in
                    Button {
                        model.select(instance.id)
                    } label: {
                        if instance.id == model.active?.id {
                            Label(instance.name, systemImage: "checkmark")
                        } else {
                            Text(instance.name)
                        }
                    }
                }
                Divider()
                Button("Add a server…", systemImage: "plus") { model.openConnect() }
                if !model.book.instances.isEmpty { Button("Edit servers…", systemImage: "pencil", action: manage) }
            } label: {
                HStack(spacing: 4) {
                    Text(model.active?.name ?? "Add a server").font(.headline)
                    Image(systemName: "chevron.down").font(.caption)
                }
            }
            .disabled(model.busy)
        }
    }
}

/// Shown instead of data while there is no server yet, or this phone is not connected to the active one.
struct NotPairedView: View {
    let model: AppModel

    var body: some View {
        if let server = model.active {
            ContentUnavailableView {
                Label("Not connected", systemImage: "link.badge.plus")
            } description: {
                Text("Connect this phone to “\(server.name)” to see its data. You approve it once, on a computer.")
            } actions: {
                Button("Connect") { model.openConnect(address: server.address, autoStart: true) }
                    .buttonStyle(.borderedProminent)
            }
        } else {
            ContentUnavailableView {
                Label("Welcome to OpenECPDS", systemImage: "server.rack")
            } description: {
                Text("Add the server you want to follow. Your administrator gives you its address, or shows a QR code on the web interface.")
            } actions: {
                Button("Add a server") { model.openConnect() }.buttonStyle(.borderedProminent)
            }
        }
    }
}

/// An error line with a retry button, for screens that load data.
struct ProblemView: View {
    let text: String
    let retry: () -> Void

    var body: some View {
        ContentUnavailableView {
            Label("Could not load", systemImage: "exclamationmark.triangle")
        } description: {
            Text(text)
        } actions: {
            Button("Try again", action: retry)
        }
    }
}

enum Format {
    /// "5 min", "2 h 10 min": how long something has been waiting.
    static func waiting(_ seconds: Int) -> String {
        if seconds < 60 { return "\(seconds) s" }
        if seconds < 3600 { return "\(seconds / 60) min" }
        let minutes = (seconds % 3600) / 60
        return minutes == 0 ? "\(seconds / 3600) h" : "\(seconds / 3600) h \(minutes) min"
    }

    /// "12 March 2027 at 10:41" in the phone's language, from the server's ISO time.
    static func observed(_ iso: String?) -> String? {
        guard let iso, let date = ISODate.parse(iso) else { return nil }
        return date.formatted(date: .abbreviated, time: .shortened)
    }

    static func bytes(_ count: Int64) -> String {
        ByteCountFormatter.string(fromByteCount: count, countStyle: .file)
    }
}

/// Colour of a destination status, in the groups the Monitor uses: green running, blue restarting or resending, orange
/// waiting or retrying, red stopped, failed or sleeping (the pause between retries), grey otherwise (and for a code this app does not know).
func statusColor(_ code: String) -> Color {
    switch SchedulerStatus.tone(code) {
    case .running: .green
    case .working: .blue
    case .waiting: .orange
    case .problem: .red
    case .quiet: .secondary
    }
}

/// A destination status as the Monitor shows it: just the name on a solid colour ("Stopped" in red), no icon.
struct StatusPill: View {
    let code: String
    var user: String?
    var active = true

    var body: some View {
        Text(SchedulerStatus.label(code, user: user, active: active))
            .font(.caption.bold())
            .lineLimit(1).fixedSize()
            .padding(.horizontal, 8).padding(.vertical, 2)
            .background(statusColor(code), in: Capsule())
            // The Monitor writes dark text on its orange badge and white text on the others.
            .foregroundStyle(SchedulerStatus.tone(code) == .waiting ? Color.black : Color.white)
    }
}

/// The marker the Monitor puts before the name of a disabled destination: a red crossed circle.
struct DisabledMark: View {
    var body: some View {
        Image(systemName: "slash.circle.fill").foregroundStyle(.red).accessibilityLabel("Disabled")
    }
}

/// SF Symbol for a host type (Dissemination, Acquisition, Replication, Source, Backup, Proxy).
func hostSymbol(_ type: String?) -> String {
    switch type?.lowercased() {
    case "dissemination": "paperplane.fill"
    case "acquisition": "arrow.down.circle.fill"
    case "replication": "arrow.triangle.2.circlepath"
    case "source": "tray.and.arrow.down.fill"
    case "backup": "archivebox.fill"
    case "proxy": "arrow.triangle.branch"
    default: "server.rack"
    }
}

/// Colour of a host: red when it had errors in the last 24 hours, grey when disabled, green otherwise. A host whose
/// errors could not be counted is not shown as failing.
func hostTint(_ host: HostEntry) -> Color {
    if !host.enabled { return .secondary }
    return host.hasErrors ? .red : .green
}

/// The flag of a destination's country, or a globe when the code is missing or not a country.
struct CountryBadge: View {
    let code: String?

    var body: some View {
        if let flag = CountryFlag.emoji(for: code) {
            Text(flag).font(.title)
        } else {
            Image(systemName: "globe").font(.title2).foregroundStyle(.secondary)
        }
    }
}

/// A row with a coloured symbol, a title and a value.
struct Metric: View {
    let title: String
    let symbol: String
    let value: String
    var tint: Color = .accentColor
    var emphasised = false

    var body: some View {
        LabeledContent {
            Text(value).foregroundStyle(emphasised ? tint : Color.primary).bold(emphasised)
        } label: {
            Label { Text(title) } icon: { Image(systemName: symbol).foregroundStyle(tint) }
        }
    }
}
