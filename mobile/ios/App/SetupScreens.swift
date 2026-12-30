import OpenECPDSKit
import SwiftUI

/// One line of a settings list: nothing is shown for a value the server did not give.
private struct SetupRow: View {
    let title: String
    let value: String?

    init(_ title: String, _ value: String?) {
        self.title = title
        self.value = value
    }

    var body: some View {
        if let value, !value.isEmpty {
            LabeledContent(title) { Text(value).multilineTextAlignment(.trailing).textSelection(.enabled) }
        }
    }
}

/// The options (name and value) of a destination or a host. Hidden values arrive as ******** and stay so.
private struct OptionsSection: View {
    let model: AppModel
    let options: [String: String]?

    @State private var explained: SetupOption?

    var body: some View {
        let sorted = SetupLabels.sortedOptions(options)
        if !sorted.isEmpty {
            Section {
                ForEach(sorted) { option in
                    HStack(alignment: .top, spacing: 8) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(option.name).font(.footnote.monospaced()).foregroundStyle(.secondary)
                            Text(option.value.isEmpty ? "(empty)" : option.value).font(.footnote.monospaced()).textSelection(.enabled)
                        }
                        Spacer(minLength: 0)
                        // A borderless button, so that touching it does not select the whole row.
                        Button { explained = option } label: {
                            Image(systemName: "info.circle").imageScale(.large)
                        }
                        .buttonStyle(.borderless)
                        .accessibilityLabel("What \(option.name) means")
                    }
                }
            } header: {
                Text("Options")
            } footer: {
                Text("Touch the information button of an option to read what it does.")
            }
            .sheet(item: $explained) { option in
                OptionHelpSheet(model: model, option: option)
            }
        }
    }
}

/// What one option means, from the server (the same text as the Monitor's editors), with the value it has here.
private struct OptionHelpSheet: View {
    let model: AppModel
    let option: SetupOption

    @Environment(\.dismiss) private var dismiss
    @State private var help: OptionHelp?
    @State private var finished = false

    var body: some View {
        NavigationStack {
            List {
                Section {
                    Text(option.name).font(.headline.monospaced()).textSelection(.enabled)
                    if let note = help?.groupNote, !note.isEmpty {
                        Text(note).font(.footnote).foregroundStyle(.secondary)
                    }
                }
                Section("What it does") {
                    if let text = help?.help, !text.isEmpty {
                        Text(text).textSelection(.enabled)
                    } else if finished {
                        Text("No explanation is available for this option on this server.").foregroundStyle(.secondary)
                    } else {
                        HStack { Spacer(); ProgressView(); Spacer() }
                    }
                }
                Section("Value here") {
                    Text(option.value.isEmpty ? "(empty)" : option.value).font(.body.monospaced()).textSelection(.enabled)
                }
            }
            .navigationTitle("Option")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
            .task { await load() }
        }
        .presentationDetents([.medium, .large])
    }

    private func load() async {
        guard let path = APIPaths.optionHelp(of: option.name), let (_, tokens) = model.tokenContext() else {
            finished = true
            return
        }
        do {
            help = try await tokens.load(path, as: OptionHelp.self)
        } catch let PairingError.server(status, _) where status == 404 || status == 400 {
            // The server has no text for it (or does not know the route yet): the sheet says so.
        } catch {
            model.requestFailed(error)
        }
        finished = true
    }
}

/// The script, as written, on a page of its own: it can be long.
private struct ScriptLink: View {
    let title: String
    let script: String?

    var body: some View {
        if let script, !script.isEmpty {
            NavigationLink {
                ScrollView([.vertical, .horizontal]) {
                    Text(script).font(.system(.footnote, design: .monospaced)).textSelection(.enabled).padding()
                }
                .navigationTitle(title)
                .navigationBarTitleDisplayMode(.inline)
            } label: {
                Label("Script", systemImage: "curlybraces")
            }
        }
    }
}

/// The main settings of a destination, as its Parameters page shows them in the Monitor: read only.
struct DestinationSetupScreen: View {
    let model: AppModel
    let destination: String

    @State private var setup: DestinationSetup?
    @State private var hosts: [DestinationHostSetups.Host]?
    @State private var problem: String?
    @State private var loaded = false

    var body: some View {
        List {
            if let setup {
                content(setup)
            } else if let problem {
                Section { Text(problem).foregroundStyle(.secondary) }
            } else {
                Section { HStack(spacing: 8) { ProgressView(); Text("Loading…").foregroundStyle(.secondary) } }
            }
        }
        .navigationTitle("Setup")
        .navigationBarTitleDisplayMode(.inline)
        .task { await load() }
        .refreshable { await load() }
    }

    @ViewBuilder private func content(_ setup: DestinationSetup) -> some View {
        let s = setup.settings
        Section("General") {
            SetupRow("Data user", setup.dataUser)
            SetupRow("Comment", setup.comment)
            SetupRow("Transfer group", s?.transferGroup)
            SetupRow("Filter", s?.filter)
            SetupRow("Last update", Format.observed(setup.lastUpdate))
        }
        Section("Delivery") {
            SetupRow("On host failure", SetupLabels.onHostFailure(s?.onHostFailure))
            SetupRow("If target exists", SetupLabels.ifTargetExists(s?.ifTargetExists))
            SetupRow("Delete from spool", SetupLabels.deleteFromSpool(s?.keepInSpool))
            SetupRow("Group by date", SetupLabels.yesNo(s?.groupByDate))
            if s?.groupByDate == true { SetupRow("Date format", s?.dateFormat) }
            SetupRow("Force proxy", SetupLabels.yesNo(s?.forceProxy))
            SetupRow("Stop if dirty", SetupLabels.yesNo(s?.stopIfDirty))
            SetupRow("Acquisition", SetupLabels.yesNo(s?.acquisition))
            SetupRow("Backup", SetupLabels.yesNo(s?.backup))
            SetupRow("Shown in the Monitor", SetupLabels.yesNo(s?.monitored))
        }
        Section {
            SetupRow("Max connections", s?.maxConnections.map(String.init))
            SetupRow("Retry count", SetupLabels.limit(s?.retryCount))
            SetupRow("Retry frequency", SetupLabels.milliseconds(s?.retryFrequency))
            SetupRow("Max start", s?.maxStart.map(String.init))
            SetupRow("Start frequency", SetupLabels.milliseconds(s?.startFrequency))
            SetupRow("Max requeue", s?.maxRequeue.map(String.init))
            SetupRow("Max pending", s?.maxPending.map(String.init))
            SetupRow("Max file size", SetupLabels.limit(s?.maxFileSize))
            SetupRow("Transfer rate", s?.transferRate.map(String.init))
            SetupRow("Reset frequency", SetupLabels.milliseconds(s?.resetFrequency))
            SetupRow("Max inactivity", SetupLabels.milliseconds(s?.maxInactivity))
        } header: {
            Text("Limits")
        } footer: {
            Text("Off means the limit is switched off. Max file size and transfer rate are shown as stored.")
        }
        Section("Notifications") {
            SetupRow("On update", SetupLabels.yesNo(setup.notifications?.onUpdate))
            SetupRow("On start", SetupLabels.yesNo(setup.notifications?.onStart))
            SetupRow("On end", SetupLabels.yesNo(setup.notifications?.onEnd))
            SetupRow("On error", SetupLabels.yesNo(setup.notifications?.onError))
        }
        if let hosts, !hosts.isEmpty {
            Section {
                ForEach(hosts) { host in
                    if host.readable {
                        NavigationLink { HostSetupScreen(model: model, host: host) } label: { HostSetupRow(host: host) }
                    } else {
                        HostSetupRow(host: host)
                    }
                }
            } header: {
                Text("Hosts")
            } footer: {
                if hosts.contains(where: { !$0.readable }) {
                    Text("Your account cannot open the hosts without an arrow, so their settings are not shown.")
                }
            }
        }
        OptionsSection(model: model, options: setup.options)
        if setup.script?.isEmpty == false {
            Section { ScriptLink(title: "Script", script: setup.script) }
        }
    }

    private func load() async {
        guard let (_, tokens) = model.tokenContext() else { return }
        do {
            setup = try await tokens.load(APIPaths.setup(of: destination), as: DestinationSetup.self)
            model.noteReading(build: nil)
            problem = nil
        } catch {
            model.requestFailed(error)
            if setup == nil { problem = error.localizedDescription }
        }
        // The hosts are extra detail: if they cannot be read, the rest of the page still shows.
        if let list = try? await tokens.load(APIPaths.hostSetups(of: destination), as: DestinationHostSetups.self) {
            hosts = list.hosts
        }
        loaded = true
    }
}

private struct HostSetupRow: View {
    let host: DestinationHostSetups.Host

    var body: some View {
        HStack(spacing: 10) {
            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 6) {
                    Text(host.name).font(.headline)
                    if host.enabled == false { Text("Disabled").font(.caption.bold()).foregroundStyle(.secondary) }
                }
                Text([host.role == "source" ? "Source" : host.priority.map { "Priority \($0)" }, host.type, host.address]
                        .compactMap { $0 }.joined(separator: " · "))
                    .font(.footnote).foregroundStyle(.secondary).lineLimit(1)
            }
        }
    }
}

/// The settings of one host of a destination: address, login, directory, limits and connection check. Never a password.
struct HostSetupScreen: View {
    let model: AppModel
    let host: DestinationHostSetups.Host

    var body: some View {
        List {
            Section("Connection") {
                SetupRow("Type", host.type)
                SetupRow("Enabled", SetupLabels.yesNo(host.enabled))
                SetupRow("Address", host.address)
                SetupRow("Network", host.network)
                SetupRow("Login", host.login)
                SetupRow("Directory", host.directory)
                SetupRow("Comment", host.comment)
            }
            Section {
                SetupRow("Max connections", host.maxConnections.map(String.init))
                SetupRow("Retry count", SetupLabels.limit(host.retryCount))
                SetupRow("Retry frequency", SetupLabels.milliseconds(host.retryFrequency))
                SetupRow("Transfer group", host.transferGroup)
                SetupRow("Filter", host.filter)
                SetupRow("Acquisition frequency", SetupLabels.seconds(host.acquisitionFrequencySeconds))
            } header: {
                Text("Limits")
            }
            if let check = host.connectionCheck {
                Section("Connection check") {
                    SetupRow("Enabled", SetupLabels.yesNo(check.enabled))
                    SetupRow("Frequency", SetupLabels.seconds(check.frequency))
                    SetupRow("File name", check.fileName)
                }
            }
            if let notifications = host.notifications {
                Section("Notifications") {
                    SetupRow("Once only", SetupLabels.yesNo(notifications.onceOnly))
                    SetupRow("On error", SetupLabels.yesNo(notifications.onError))
                    SetupRow("On success", SetupLabels.yesNo(notifications.onSuccess))
                }
            }
            OptionsSection(model: model, options: host.options)
            if host.script?.isEmpty == false {
                Section { ScriptLink(title: "Script", script: host.script) }
            }
        }
        .navigationTitle(host.name)
        .navigationBarTitleDisplayMode(.inline)
    }
}

/// The settings of one host opened from the Hosts tab: asked for when the page opens.
struct HostSettingsLoader: View {
    let model: AppModel
    let host: HostEntry

    @State private var setup: DestinationHostSetups.Host?
    @State private var problem: String?
    @State private var loaded = false

    var body: some View {
        Group {
            if let setup {
                HostSetupScreen(model: model, host: setup)
            } else if loaded {
                ContentUnavailableView("Setup not available", systemImage: "lock",
                                       description: Text(problem ?? "The settings of this host could not be read."))
            } else {
                ProgressView("Reading the settings…")
            }
        }
        .navigationTitle(host.name)
        .navigationBarTitleDisplayMode(.inline)
        .task { await load() }
    }

    private func load() async {
        guard let path = APIPaths.hostSetting(of: host.hostId), let (_, tokens) = model.tokenContext() else {
            loaded = true
            return
        }
        do {
            setup = try await tokens.load(path, as: DestinationHostSetups.Host.self)
            model.noteReading(build: nil)
        } catch let PairingError.server(status, _) where status == 403 {
            problem = "Your account may not open this host."
        } catch let PairingError.server(status, _) where status == 404 {
            problem = "This host no longer exists."
        } catch {
            model.requestFailed(error)
            problem = error.localizedDescription
        }
        loaded = true
    }
}
