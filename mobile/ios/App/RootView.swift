import OpenECPDSKit
import SwiftUI

struct RootView: View {
    enum Tab: Hashable { case overview, destinations, hosts, assistant, settings }

    @State private var model = AppModel()
    @State private var assistant = AssistantModel()
    @State private var selection = Tab.overview
    @State private var showInstances = false

    var body: some View {
        TabView(selection: $selection) {
            OverviewScreen(model: model, manage: { showInstances = true })
                .tabItem { Label("Overview", systemImage: "gauge.with.dots.needle.67percent") }
                .tag(Tab.overview)
            DestinationsScreen(model: model, manage: { showInstances = true })
                .tabItem { Label("Destinations", systemImage: "externaldrive.connected.to.line.below") }
                .tag(Tab.destinations)
            HostsScreen(model: model, manage: { showInstances = true })
                .tabItem { Label("Hosts", systemImage: "server.rack") }
                .tag(Tab.hosts)
            NavigationStack {
                Group {
                    if model.hasToken {
                        AssistantView(model: model, assistant: assistant, openSettings: { selection = .settings })
                    } else {
                        NotPairedView(model: model)
                    }
                }
                .toolbar { InstanceToolbar(model: model) { showInstances = true } }
            }
            .tabItem { Label("Assistant", systemImage: "sparkles") }
            .tag(Tab.assistant)
            SettingsScreen(model: model, assistant: assistant, manage: { showInstances = true })
                .tabItem { Label("Settings", systemImage: "gearshape") }
                .tag(Tab.settings)
        }
        .environment(\.askAssistant, { text in
            assistant.pendingQuestion = text
            selection = .assistant
        })
        .sheet(isPresented: $showInstances) { ManageInstancesView(model: model) }
        .sheet(item: $model.connectRequest) { ConnectView(model: model, request: $0) }
        .onOpenURL { model.handle(url: $0) }
        .onChange(of: model.hasToken) { _, connected in
            if connected && selection == .settings { selection = .overview }
        }
    }
}
