import SwiftUI
import Foundation
import ZIPFoundation

struct Project: Identifiable, Hashable {
    let name: String
    let url: URL
    var id: String { name }
}

struct FileNode: Identifiable, Hashable {
    let url: URL
    let isDir: Bool
    var children: [FileNode]?
    var id: String { url.path }
    var name: String { url.lastPathComponent }
}

struct AppError: LocalizedError {
    let message: String
    var errorDescription: String? { message }
}

func uniqueFolderName(_ base: String, in root: URL) -> String {
    let fm = FileManager.default
    var name = base
    var n = 2
    while fm.fileExists(atPath: root.appendingPathComponent(name).path) {
        name = "\(base) \(n)"
        n += 1
    }
    return name
}

final class ProjectStore: ObservableObject {
    @Published var projects: [Project] = []
    @Published var current: Project? {
        didSet { UserDefaults.standard.set(current?.name, forKey: "currentProject") }
    }
    let root: URL
    private let fm = FileManager.default

    init() {
        let docs = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
        root = docs.appendingPathComponent("Projects", isDirectory: true)
        try? FileManager.default.createDirectory(at: root, withIntermediateDirectories: true)
        reload()
        if let n = UserDefaults.standard.string(forKey: "currentProject") {
            current = projects.first { $0.name == n }
        }
    }

    func reload() {
        let items = (try? fm.contentsOfDirectory(at: root, includingPropertiesForKeys: [.isDirectoryKey], options: [.skipsHiddenFiles])) ?? []
        projects = items
            .filter { (try? $0.resourceValues(forKeys: [.isDirectoryKey]).isDirectory) ?? false }
            .map { Project(name: $0.lastPathComponent, url: $0) }
            .sorted { $0.name.localizedCaseInsensitiveCompare($1.name) == .orderedAscending }
        if let c = current, !projects.contains(c) { current = nil }
    }

    static func cleanName(_ raw: String) -> String {
        var s = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        for bad in ["/", ":", "\\"] { s = s.replacingOccurrences(of: bad, with: "-") }
        while s.hasPrefix(".") { s.removeFirst() }
        return s
    }

    // MARK: Projects

    @discardableResult
    func create(name: String, template: Template) throws -> Project {
        let clean = ProjectStore.cleanName(name)
        if clean.isEmpty { throw AppError(message: "Give the project a name.") }
        if fm.fileExists(atPath: root.appendingPathComponent(clean).path) {
            throw AppError(message: "A project named \"\(clean)\" already exists.")
        }
        let dir = root.appendingPathComponent(clean, isDirectory: true)
        try fm.createDirectory(at: dir, withIntermediateDirectories: true)
        for (path, content) in template.files {
            let f = dir.appendingPathComponent(path)
            try fm.createDirectory(at: f.deletingLastPathComponent(), withIntermediateDirectories: true)
            try content.write(to: f, atomically: true, encoding: .utf8)
        }
        reload()
        let p = projects.first { $0.name == clean }
        current = p
        return p ?? Project(name: clean, url: dir)
    }

    func rename(_ p: Project, to newName: String) throws {
        let clean = ProjectStore.cleanName(newName)
        if clean.isEmpty { throw AppError(message: "Give the project a name.") }
        if clean == p.name { return }
        let dest = root.appendingPathComponent(clean)
        if fm.fileExists(atPath: dest.path) { throw AppError(message: "A project named \"\(clean)\" already exists.") }
        try fm.moveItem(at: p.url, to: dest)
        let wasCurrent = current == p
        reload()
        if wasCurrent { current = projects.first { $0.name == clean } }
    }

    func delete(_ p: Project) throws {
        try fm.removeItem(at: p.url)
        if current == p { current = nil }
        reload()
    }

    func importZip(_ url: URL) throws -> Project {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        let tmp = fm.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
        try fm.createDirectory(at: tmp, withIntermediateDirectories: true)
        defer { try? fm.removeItem(at: tmp) }
        try fm.unzipItem(at: url, to: tmp)
        let items = ((try? fm.contentsOfDirectory(at: tmp, includingPropertiesForKeys: [.isDirectoryKey])) ?? [])
            .filter { $0.lastPathComponent != "__MACOSX" && $0.lastPathComponent != ".DS_Store" }
        var src = tmp
        if items.count == 1, (try? items[0].resourceValues(forKeys: [.isDirectoryKey]).isDirectory) == true {
            src = items[0]
        }
        let base = ProjectStore.cleanName(url.deletingPathExtension().lastPathComponent)
        let name = uniqueFolderName(base.isEmpty ? "Imported" : base, in: root)
        try fm.moveItem(at: src, to: root.appendingPathComponent(name))
        reload()
        let p = projects.first { $0.name == name }
        current = p
        guard let result = p else { throw AppError(message: "Import failed.") }
        return result
    }

    func exportZip(_ p: Project) throws -> URL {
        let out = fm.temporaryDirectory.appendingPathComponent("\(p.name).zip")
        try? fm.removeItem(at: out)
        // .env files hold bot tokens, so zip a copy without them. The .example template is safe.
        let copy = fm.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? fm.removeItem(at: copy) }
        try fm.copyItem(at: p.url, to: copy)
        for rel in fm.enumerator(atPath: copy.path)?.compactMap({ $0 as? String }) ?? [] {
            let name = (rel as NSString).lastPathComponent.lowercased()
            if (name == ".env" || name.hasPrefix(".env.")) && !name.hasSuffix(".example") {
                try fm.removeItem(at: copy.appendingPathComponent(rel))
            }
        }
        try fm.zipItem(at: copy, to: out, shouldKeepParent: false, compressionMethod: .deflate)
        return out
    }

    // MARK: Files

    func tree(of dir: URL) -> [FileNode] {
        let items = (try? fm.contentsOfDirectory(at: dir, includingPropertiesForKeys: [.isDirectoryKey], options: [])) ?? []
        var nodes: [FileNode] = []
        for u in items {
            let name = u.lastPathComponent
            if name == ".bloomgit.json" || name == ".DS_Store" || name == ".git" { continue }
            let isDir = (try? u.resourceValues(forKeys: [.isDirectoryKey]).isDirectory) ?? false
            nodes.append(FileNode(url: u, isDir: isDir, children: isDir ? tree(of: u) : nil))
        }
        return nodes.sorted {
            if $0.isDir != $1.isDir { return $0.isDir }
            return $0.name.localizedCaseInsensitiveCompare($1.name) == .orderedAscending
        }
    }

    func read(_ url: URL) throws -> String {
        let data = try Data(contentsOf: url)
        if data.count > 3_000_000 { throw AppError(message: "This file is too large to edit here.") }
        guard let s = String(data: data, encoding: .utf8) else {
            throw AppError(message: "This is not a UTF-8 text file, so it cannot be edited.")
        }
        return s
    }

    @discardableResult
    func createFile(named raw: String, in dir: URL) throws -> URL {
        let name = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if name.isEmpty || name.contains("/") || name.contains(":") { throw AppError(message: "Enter a valid file name.") }
        let f = dir.appendingPathComponent(name)
        if fm.fileExists(atPath: f.path) { throw AppError(message: "\"\(name)\" already exists.") }
        try "".write(to: f, atomically: true, encoding: .utf8)
        return f
    }

    func createFolder(named raw: String, in dir: URL) throws {
        let name = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if name.isEmpty || name.contains("/") || name.contains(":") { throw AppError(message: "Enter a valid folder name.") }
        let f = dir.appendingPathComponent(name, isDirectory: true)
        if fm.fileExists(atPath: f.path) { throw AppError(message: "\"\(name)\" already exists.") }
        try fm.createDirectory(at: f, withIntermediateDirectories: true)
    }

    func renameItem(_ url: URL, to raw: String) throws -> URL {
        let name = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if name.isEmpty || name.contains("/") || name.contains(":") { throw AppError(message: "Enter a valid name.") }
        let dest = url.deletingLastPathComponent().appendingPathComponent(name)
        if dest == url { return url }
        if fm.fileExists(atPath: dest.path) { throw AppError(message: "\"\(name)\" already exists.") }
        try fm.moveItem(at: url, to: dest)
        return dest
    }

    func deleteItem(_ url: URL) throws { try fm.removeItem(at: url) }

    /// Extracts the archive into the folder that contains it. No extra root folder is created.
    func extract(_ zip: URL) throws {
        try fm.unzipItem(at: zip, to: zip.deletingLastPathComponent())
    }

    func importFiles(_ urls: [URL], into dir: URL) throws {
        for u in urls {
            let scoped = u.startAccessingSecurityScopedResource()
            defer { if scoped { u.stopAccessingSecurityScopedResource() } }
            var dest = dir.appendingPathComponent(u.lastPathComponent)
            if fm.fileExists(atPath: dest.path) {
                let base = u.deletingPathExtension().lastPathComponent
                let ext = u.pathExtension
                var n = 2
                repeat {
                    dest = dir.appendingPathComponent(ext.isEmpty ? "\(base) \(n)" : "\(base) \(n).\(ext)")
                    n += 1
                } while fm.fileExists(atPath: dest.path)
            }
            try fm.copyItem(at: u, to: dest)
        }
    }
}

// MARK: - Open files

struct OpenFile: Identifiable, Equatable {
    let url: URL
    var text: String
    var savedText: String
    var id: String { url.path }
    var name: String { url.lastPathComponent }
    var dirty: Bool { text != savedText }
}

final class EditorSession: ObservableObject {
    @Published var files: [OpenFile] = []
    @Published var activeID: String?

    var active: OpenFile? { files.first { $0.id == activeID } }

    func open(_ url: URL, store: ProjectStore) throws {
        if files.contains(where: { $0.id == url.path }) {
            activeID = url.path
            return
        }
        let s = try store.read(url)
        files.append(OpenFile(url: url, text: s, savedText: s))
        activeID = url.path
    }

    func setText(_ s: String, id: String) {
        guard let i = files.firstIndex(where: { $0.id == id }) else { return }
        if files[i].text != s { files[i].text = s }
    }

    func binding(for id: String) -> Binding<String> {
        Binding(get: { [weak self] in self?.files.first { $0.id == id }?.text ?? "" },
                set: { [weak self] v in self?.setText(v, id: id) })
    }

    func save(_ id: String) throws {
        guard let i = files.firstIndex(where: { $0.id == id }) else { return }
        try files[i].text.write(to: files[i].url, atomically: true, encoding: .utf8)
        files[i].savedText = files[i].text
    }

    func saveAll() {
        for f in files where f.dirty { try? save(f.id) }
    }

    func close(_ id: String) {
        try? save(id)
        files.removeAll { $0.id == id }
        if activeID == id { activeID = files.last?.id }
    }

    func closeAll() {
        saveAll()
        files = []
        activeID = nil
    }

    /// Closes every open file inside [url] (used before deleting or renaming a file or folder).
    func closeUnder(_ url: URL) {
        let prefix = url.path
        let ids = files.filter { $0.id == prefix || $0.id.hasPrefix(prefix + "/") }.map { $0.id }
        for id in ids { close(id) }
    }
}
