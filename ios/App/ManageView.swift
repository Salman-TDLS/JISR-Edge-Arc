import SwiftUI
import UIKit

struct ManageView: View {
    @Binding var layout: ArcLayout
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            Form {
                PinSection(pins: $layout.pins, allowsFolders: true)
                Section("Appearance") {
                    Toggle(isOn: $layout.left) {
                        LabeledContent("Arc side", value: layout.left ? "Left" : "Right")
                    }
                    Toggle("App names", isOn: $layout.showNames)
                    Toggle(isOn: $layout.circleClose) {
                        LabeledContent("Folder close button", value: layout.circleClose ? "Circle" : "Square")
                    }
                }
                Section("Home Screen widget") {
                    Text("Touch and hold the Home Screen, then choose Edit → Add Widget or tap +. Search for Edge Arc.")
                    Text("Small opens the panel. Medium and large put your pins on the Home Screen.")
                }
                .font(.subheadline)
            }
            .arcForm()
            .navigationTitle("Manage apps")
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                }
            }
        }
    }
}

private extension View {
    func arcForm() -> some View {
        scrollContentBackground(.hidden)
            .background(Color(uiColor: UIColor { traits in
                traits.userInterfaceStyle == .dark
                    ? UIColor(red: 0.06, green: 0.10, blue: 0.09, alpha: 1)
                    : UIColor(red: 0.95, green: 0.94, blue: 0.91, alpha: 1)
            }))
            .tint(Color(uiColor: UIColor { traits in
                traits.userInterfaceStyle == .dark
                    ? UIColor(red: 0.52, green: 0.84, blue: 0.70, alpha: 1)
                    : UIColor(red: 0.17, green: 0.32, blue: 0.25, alpha: 1)
            }))
    }
}

private struct PinSection: View {
    @Binding var pins: [ArcPin]
    let allowsFolders: Bool
    @Environment(\.editMode) private var editMode
    @State private var editor: Editor?
    @State private var removing: ArcPin?

    private struct Editor: Identifiable {
        let id = UUID()
        let folder: Bool
        let pin: ArcPin?
    }

    private var limit: Int { allowsFolders ? 6 : 20 }

    var body: some View {
        Section {
            ForEach(pins) { pin in
                Button {
                    editor = Editor(folder: pin.isFolder, pin: pin)
                } label: {
                    HStack(spacing: 12) {
                        PinBadge(pin: pin, size: 34)
                        Text(pin.title).foregroundStyle(.primary).lineLimit(1)
                        Spacer()
                        if pin.isFolder {
                            Text("\(pin.children.count)").foregroundStyle(.secondary)
                        }
                        Image(systemName: "chevron.right")
                            .font(.caption.weight(.semibold)).foregroundStyle(.tertiary)
                    }
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityHint(pin.isFolder ? "Edit folder" : "Edit shortcut")
            }
            .onMove { pins.move(fromOffsets: $0, toOffset: $1) }
            .onDelete { offsets in
                if let i = offsets.first, pins[i].isFolder {
                    removing = pins[i]
                } else {
                    pins.remove(atOffsets: offsets)
                }
            }

            if pins.count < limit {
                Button("Add shortcut", systemImage: "plus.circle") {
                    editor = Editor(folder: false, pin: nil)
                }
                if allowsFolders {
                    Button("New folder", systemImage: "folder.badge.plus") {
                        editor = Editor(folder: true, pin: nil)
                    }
                }
            }
        } header: {
            HStack {
                Text(allowsFolders ? "Pinned" : "Shortcuts")
                Text("\(pins.count) of \(limit)").monospacedDigit()
                Spacer()
                if !pins.isEmpty || editMode?.wrappedValue.isEditing == true {
                    EditButton().textCase(nil)
                }
            }
        } footer: {
            if pins.count == limit {
                Text("Tap to replace a shortcut, or swipe left to make room.")
            } else if pins.isEmpty && !allowsFolders {
                Text("Add at least one shortcut to save this folder.")
            }
        }
        .confirmationDialog("Remove \(removing?.title ?? "folder") and its shortcuts?",
                            isPresented: Binding(get: { removing != nil }, set: { if !$0 { removing = nil } }),
                            titleVisibility: .visible, presenting: removing) { pin in
            Button("Remove folder", role: .destructive) { pins.removeAll { $0.id == pin.id } }
        }
        .sheet(item: $editor) { request in
            let save: (ArcPin) -> Void = { pin in
                if let previous = request.pin {
                    if let i = pins.firstIndex(where: { $0.id == previous.id }) { pins[i] = pin }
                } else if pins.count < limit && !pins.contains(where: { $0.id == pin.id }) {
                    pins.append(pin)
                }
                editor = nil
            }
            if request.folder {
                FolderForm(pin: request.pin, save: save)
            } else {
                ShortcutForm(pin: request.pin, save: save)
            }
        }
    }
}

private struct FolderForm: View {
    let save: (ArcPin) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var folder: ArcPin

    init(pin: ArcPin?, save: @escaping (ArcPin) -> Void) {
        self.save = save
        _folder = State(initialValue: pin ?? ArcPin(title: "", symbol: "folder.fill", destination: ""))
    }

    private var name: String { folder.title.trimmingCharacters(in: .whitespacesAndNewlines) }

    var body: some View {
        NavigationStack {
            Form {
                TextField("Folder name", text: $folder.title)
                PinSection(pins: $folder.children, allowsFolders: false)
            }
            .arcForm()
            .navigationTitle("Folder")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") {
                        folder.title = name
                        save(folder)
                    }
                    .disabled(name.isEmpty || folder.children.isEmpty)
                }
            }
        }
    }
}

private struct ShortcutForm: View {
    private enum Source: String, CaseIterable { case apps = "Apps", shortcuts = "Shortcuts", url = "URL" }
    let save: (ArcPin) -> Void
    private let id: UUID
    @Environment(\.dismiss) private var dismiss
    @State private var source: Source
    @State private var title: String
    @State private var address: String
    @State private var shortcut: String

    init(pin: ArcPin?, save: @escaping (ArcPin) -> Void) {
        self.save = save
        id = pin?.id ?? UUID()
        let route = pin?.destination ?? ""
        let name = ArcLink.shortcutName(route)
        let preset = ArcPin.catalog.contains { $0.destination == route && $0.title == pin?.title }
        _source = State(initialValue: pin == nil || preset ? .apps : (name == nil ? .url : .shortcuts))
        _title = State(initialValue: preset || pin?.title == name ? "" : (pin?.title ?? ""))
        _address = State(initialValue: name == nil ? route : "")
        _shortcut = State(initialValue: name ?? "")
    }

    private var customPin: ArcPin? {
        let label = title.trimmingCharacters(in: .whitespacesAndNewlines)
        let name = shortcut.trimmingCharacters(in: .whitespacesAndNewlines)
        if source == .shortcuts, let url = ArcLink.shortcutURL(name),
           ArcLink.validURL(url.absoluteString) != nil {
            return ArcPin(id: id, title: label.isEmpty ? name : label,
                          symbol: "square.stack.3d.up.fill", destination: url.absoluteString)
        }
        if source == .url, !label.isEmpty,
           let url = ArcLink.validURL(address.trimmingCharacters(in: .whitespacesAndNewlines)) {
            return ArcPin(id: id, title: label, symbol: "link", destination: url.absoluteString)
        }
        return nil
    }

    var body: some View {
        NavigationStack {
            Form {
                Picker("Source", selection: $source) {
                    ForEach(Source.allCases, id: \.self) { item in Text(item.rawValue).tag(item) }
                }
                .pickerStyle(.segmented)
                switch source {
                case .apps:
                    Section("Choose an app") {
                        ForEach(ArcPin.catalog, id: \.destination) { app in
                            Button {
                                save(ArcPin(id: id, title: app.title, symbol: app.symbol,
                                            destination: app.destination))
                            } label: {
                                HStack(spacing: 12) {
                                    PinBadge(pin: app, size: 34)
                                    Text(app.title)
                                    Spacer()
                                    if address == app.destination { Image(systemName: "checkmark") }
                                }
                                .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                        }
                    }
                case .shortcuts:
                    Section {
                        TextField("Exact shortcut name", text: $shortcut)
                            .textInputAutocapitalization(.never).autocorrectionDisabled()
                        TextField("Display name (optional)", text: $title)
                    } footer: {
                        Text("In Apple’s Shortcuts app, create a shortcut with the Open App action. Choose your app, save it, then enter the shortcut’s exact name here.")
                    }
                case .url:
                    Section {
                        TextField("Display name", text: $title)
                        TextField("https:// or app link", text: $address)
                            .keyboardType(.URL).textInputAutocapitalization(.never).autocorrectionDisabled()
                    } footer: {
                        Text("Use an HTTPS link or an app’s URL scheme. Only add links you trust.")
                    }
                }
            }
            .arcForm()
            .navigationTitle("Shortcut")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                if source != .apps {
                    ToolbarItem(placement: .confirmationAction) {
                        Button("Save") { if let pin = customPin { save(pin) } }
                            .disabled(customPin == nil)
                    }
                }
            }
        }
    }
}
