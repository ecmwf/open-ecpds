import OpenECPDSKit
import SwiftUI

/// Chooses a destination from the ones the account can see, instead of typing its name: a search box on top, and the
/// first matches below (the server searches, so a big site stays fast). Choosing a row hands its exact name back.
struct DestinationPicker: View {
    let model: AppModel
    let choose: (String) -> Void
    @Environment(\.dismiss) private var dismiss

    @State private var search = ""
    @State private var rows: [DestinationRow] = []
    @State private var more = false
    @State private var loading = true
    @State private var problem: String?

    var body: some View {
        List {
            if let problem {
                Section { Text(problem).foregroundStyle(.secondary) }
            }
            Section {
                ForEach(rows) { row in
                    Button {
                        choose(row.destination)
                        dismiss()
                    } label: {
                        HStack {
                            Text(row.destination).foregroundStyle(.primary)
                            Spacer()
                            StatusPill(code: row.schedulerStatus, user: row.userStatus, active: row.active)
                        }
                    }
                }
            } footer: {
                if loading { ProgressView() }
                else if rows.isEmpty && problem == nil { Text("No destination matches.") }
                else if more { Text("Only the first \(rows.count) are shown: type more of the name to narrow the list.") }
            }
        }
        .navigationTitle("Destination")
        .navigationBarTitleDisplayMode(.inline)
        .searchable(text: $search, placement: .navigationBarDrawer(displayMode: .always), prompt: "Part of the name")
        .textInputAutocapitalization(.never)
        .autocorrectionDisabled()
        // A new search replaces the running one, and waits a moment for the next letter.
        .task(id: search) {
            try? await Task.sleep(for: .milliseconds(300))
            guard !Task.isCancelled else { return }
            await load()
        }
    }

    private func load() async {
        guard let (_, tokens) = model.tokenContext() else { loading = false; return }
        loading = true
        do {
            let page = try await tokens.load(
                APIPaths.destinations(filter: DestinationFilter(text: search.trimmingCharacters(in: .whitespaces)),
                                      limit: DestinationPaging.pageSize, cursor: nil),
                as: DestinationPage.self)
            rows = page.destinations
            more = page.truncated
            problem = nil
        } catch {
            if !(error is CancellationError) { problem = error.localizedDescription }
        }
        loading = false
    }
}
