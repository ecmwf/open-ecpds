import MapKit
import OpenECPDSKit
import SwiftUI

/// The three ways to look at the hosts: a plain map, satellite imagery, and a tilted 3D view with terrain.
enum HostMapStyle: String, CaseIterable, Identifiable {
    case standard = "Map"
    case satellite = "Satellite"
    case threeD = "3D"
    var id: String { rawValue }

    var symbol: String {
        switch self {
        case .standard: "map"
        case .satellite: "globe.europe.africa"
        case .threeD: "view.3d"
        }
    }

    var style: MapStyle {
        switch self {
        case .standard: .standard(pointsOfInterest: .excludingAll)
        case .satellite: .hybrid
        case .threeD: .hybrid(elevation: .realistic)
        }
    }
}

struct HostMapView: View {
    let hosts: [HostEntry]
    @Binding var selection: String?

    @State private var style = HostMapStyle.standard
    @State private var position = MapCameraPosition.automatic
    @State private var framing: Task<Void, Never>?

    /// A host with the position it is shown at, so the map content needs no conditions.
    private struct Placed: Identifiable {
        let host: HostEntry
        let coordinate: CLLocationCoordinate2D
        var id: String { host.id }
    }

    private var placed: [Placed] {
        hosts.compactMap { host in
            host.coordinate.map { Placed(host: host, coordinate: CLLocationCoordinate2D(latitude: $0.latitude, longitude: $0.longitude)) }
        }
    }

    var body: some View {
        Map(position: $position, selection: $selection) {
            ForEach(placed) { item in
                Marker(item.host.name, systemImage: hostSymbol(item.host.type), coordinate: item.coordinate)
                    .tint(hostTint(item.host))
                    .tag(item.host.id)
            }
        }
        .mapStyle(style.style)
        .mapControls {
            MapCompass()
            MapScaleView()
            MapPitchToggle()
        }
        .overlay(alignment: .topTrailing) {
            Menu {
                Picker("Map style", selection: $style) {
                    ForEach(HostMapStyle.allCases) { Label($0.rawValue, systemImage: $0.symbol).tag($0) }
                }
            } label: {
                Image(systemName: "square.2.layers.3d")
                    .font(.title3)
                    .frame(width: 44, height: 44)
                    .background(.regularMaterial, in: Circle())
            }
            .accessibilityLabel("Map style")
            .padding(.trailing, 12).padding(.top, 8)
        }
        .onChange(of: style) { _, _ in frameAll() }
        .onChange(of: hosts.map(\.id)) { _, _ in frameAll() }
        .onChange(of: selection) { _, id in
            // In 3D, moving to the chosen host shows its surroundings; the other styles keep the view.
            guard style == .threeD, let host = hosts.first(where: { $0.id == id }), let place = host.coordinate else { return }
            move(to: .camera(MapCamera(centerCoordinate: CLLocationCoordinate2D(latitude: place.latitude, longitude: place.longitude),
                                       distance: 40_000, heading: 0, pitch: 60)))
        }
        .onDisappear { framing?.cancel() }
    }

    /// Shows every host: fitted for the flat styles, from a distance with a tilt for 3D.
    private func frameAll() {
        guard style == .threeD, let frame = MapFraming.around(hosts) else {
            move(to: .automatic)
            return
        }
        move(to: .camera(MapCamera(centerCoordinate: CLLocationCoordinate2D(latitude: frame.latitude, longitude: frame.longitude),
                                   distance: frame.distance, heading: 0, pitch: 45)))
    }

    /// Changes the camera a moment after the map changed (a new style, other hosts), and without an animation:
    /// moving the camera while the map is still rebuilding its drawing can make Metal's validation stop the app.
    private func move(to target: MapCameraPosition) {
        framing?.cancel()
        framing = Task { @MainActor in
            try? await Task.sleep(for: .milliseconds(400))
            if Task.isCancelled { return }
            position = target
        }
    }
}

/// A small map of one host, for its detail page. It does not move, so it never fights the page's scrolling.
struct HostLocationMap: View {
    let host: HostEntry
    let latitude: Double
    let longitude: Double

    var body: some View {
        let centre = CLLocationCoordinate2D(latitude: latitude, longitude: longitude)
        Map(initialPosition: .camera(MapCamera(centerCoordinate: centre, distance: 2_500_000, heading: 0, pitch: 0)),
            interactionModes: []) {
            Marker(host.name, systemImage: hostSymbol(host.type), coordinate: centre).tint(hostTint(host))
        }
        .mapStyle(.hybrid)
    }
}
