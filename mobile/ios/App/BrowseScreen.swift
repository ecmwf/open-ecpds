import OpenECPDSKit
import SwiftUI

/// Destinations and hosts side by side under one tab, so the tab bar stays short.
struct BrowseScreen: View {
    enum Kind: String, CaseIterable, Identifiable {
        case destinations = "Destinations"
        case hosts = "Hosts"
        var id: String { rawValue }
    }

    let model: AppModel
    let manage: () -> Void
    @State private var kind = Kind.destinations

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                if model.hasToken {
                    Picker("Show", selection: $kind) {
                        ForEach(Kind.allCases) { Text($0.rawValue).tag($0) }
                    }
                    .pickerStyle(.segmented)
                    .padding(.horizontal)
                    .padding(.vertical, 8)
                }
                if !model.hasToken {
                    NotPairedView(model: model)
                } else {
                    switch kind {
                    case .destinations: DestinationsScreen(model: model)
                    case .hosts: HostsScreen(model: model)
                    }
                }
            }
            .navigationTitle(kind.rawValue)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { InstanceToolbar(model: model, manage: manage) }
            .navigationDestination(for: DestinationRow.self) { DestinationDetailScreen(model: model, row: $0) }
            .navigationDestination(for: HostEntry.self) { HostDetailScreen(host: $0) }
        }
    }
}
