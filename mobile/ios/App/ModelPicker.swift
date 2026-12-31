import OpenECPDSKit
import SwiftUI

/// The models the server offers, to pick one instead of typing its name. Reading the list asks the server once, when it
/// opens; if that fails, the reason is shown and the name can still be typed in the settings.
struct ModelPicker: View {
    let assistant: AssistantModel
    @Environment(\.dismiss) private var dismiss

    @State private var names: [String]?
    @State private var problem: String?
    @State private var search = ""

    private var shown: [String] {
        let all = names ?? []
        let word = search.trimmingCharacters(in: .whitespaces)
        return word.isEmpty ? all : all.filter { $0.localizedCaseInsensitiveContains(word) }
    }

    var body: some View {
        NavigationStack {
            Group {
                if let problem {
                    ContentUnavailableView("No list of models", systemImage: "exclamationmark.triangle",
                                           description: Text(problem + "\n\nYou can type the name of the model in the settings."))
                } else if names == nil {
                    ProgressView("Asking the server…")
                } else if names?.isEmpty == true {
                    ContentUnavailableView("No model", systemImage: "tray",
                                           description: Text("The server offers no model that can answer questions."))
                } else {
                    List(shown, id: \.self) { name in
                        Button {
                            assistant.apiModel = name
                            dismiss()
                        } label: {
                            HStack {
                                Text(name).foregroundStyle(.primary)
                                Spacer()
                                if name == assistant.apiModel { Image(systemName: "checkmark").foregroundStyle(.tint) }
                            }
                        }
                    }
                    .searchable(text: $search, prompt: "Part of the name")
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                }
            }
            .navigationTitle("Models")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } } }
            .task { await load() }
        }
        .presentationDetents([.medium, .large])
    }

    private func load() async {
        do {
            names = try await assistant.availableModels()
        } catch {
            problem = error.localizedDescription
        }
    }
}
