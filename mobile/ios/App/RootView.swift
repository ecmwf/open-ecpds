import OpenECPDSKit
import SwiftUI

struct RootView: View {
    enum Tab: Hashable { case overview, browse, assistant, settings }

    @State private var model = AppModel()
    @State private var selection = Tab.overview
    @State private var showInstances = false

    var body: some View {
        TabView(selection: $selection) {
            OverviewScreen(model: model, manage: { showInstances = true })
                .tabItem { Label("Overview", systemImage: "gauge.with.dots.needle.67percent") }
                .tag(Tab.overview)
            BrowseScreen(model: model, manage: { showInstances = true })
                .tabItem { Label("Browse", systemImage: "externaldrive.connected.to.line.below") }
                .tag(Tab.browse)
            NavigationStack {
                Group {
                    if model.hasToken {
                        AssistantView(model: model)
                    } else {
                        NotPairedView(model: model)
                    }
                }
                .navigationBarTitleDisplayMode(.inline)
                .toolbar { InstanceToolbar(model: model) { showInstances = true } }
            }
            .tabItem { Label("Assistant", systemImage: "sparkles") }
            .tag(Tab.assistant)
            SettingsScreen(model: model, manage: { showInstances = true })
                .tabItem { Label("Settings", systemImage: "gearshape") }
                .tag(Tab.settings)
        }
        .sheet(isPresented: $showInstances) { ManageInstancesView(model: model) }
        .sheet(item: $model.connectRequest) { ConnectView(model: model, request: $0) }
        .onOpenURL { model.handle(url: $0) }
        .onChange(of: model.hasToken) { _, connected in
            if connected && selection == .settings { selection = .overview }
        }
    }
}
