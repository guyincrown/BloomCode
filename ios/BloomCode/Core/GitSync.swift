import Foundation
import CryptoKit
import ZIPFoundation

/// Git for iOS without libgit2: a project is linked to a GitHub repository and synced through the GitHub REST API.
/// `.bloomgit.json` in the project root remembers the last synced commit and the blob SHA of every file.
enum GitSync {
    static let metaName = ".bloomgit.json"
    static let skipDirs: Set<String> = [".git", "node_modules", ".build", "__MACOSX"]
    static let maxFile = 25_000_000
    static let maxChangedFiles = 500

    struct Meta: Codable {
        var repo: String
        var branch: String
        var headSha: String
        var base: [String: String]
    }

    struct Change: Identifiable {
        enum Kind: String { case added = "A", modified = "M", deleted = "D" }
        let path: String
        let kind: Kind
        var id: String { path }
    }

    struct TreeEntry {
        let path: String
        let sha: String
        let type: String
    }

    // MARK: Local state

    static func loadMeta(_ project: URL) -> Meta? {
        guard let d = try? Data(contentsOf: project.appendingPathComponent(metaName)) else { return nil }
        return try? JSONDecoder().decode(Meta.self, from: d)
    }

    static func saveMeta(_ m: Meta, _ project: URL) throws {
        let enc = JSONEncoder()
        enc.outputFormatting = [.sortedKeys]
        try enc.encode(m).write(to: project.appendingPathComponent(metaName), options: .atomic)
    }

    static func blobSha(_ data: Data) -> String {
        var d = Data("blob \(data.count)\0".utf8)
        d.append(data)
        return Insecure.SHA1.hash(data: d).map { String(format: "%02x", $0) }.joined()
    }

    private static func walk(_ dir: URL, rel: String, _ visit: (String, URL) -> Void) {
        let fm = FileManager.default
        guard let items = try? fm.contentsOfDirectory(at: dir, includingPropertiesForKeys: [.isDirectoryKey], options: []) else { return }
        for u in items {
            let name = u.lastPathComponent
            let r = rel.isEmpty ? name : rel + "/" + name
            let isDir = (try? u.resourceValues(forKeys: [.isDirectoryKey]).isDirectory) ?? false
            if isDir {
                if skipDirs.contains(name) { continue }
                walk(u, rel: r, visit)
            } else {
                if name == metaName || name == ".DS_Store" { continue }
                visit(r, u)
            }
        }
    }

    /// Relative path -> blob SHA of every syncable file.
    static func scan(_ project: URL) -> [String: String] {
        var out: [String: String] = [:]
        walk(project, rel: "") { rel, url in
            if let size = (try? url.resourceValues(forKeys: [.fileSizeKey]).fileSize), size > maxFile { return }
            if let d = try? Data(contentsOf: url) { out[rel] = blobSha(d) }
        }
        return out
    }

    static func status(_ project: URL, meta: Meta) -> [Change] {
        let local = scan(project)
        var out: [Change] = []
        for (p, sha) in local {
            if let b = meta.base[p] { if b != sha { out.append(Change(path: p, kind: .modified)) } }
            else { out.append(Change(path: p, kind: .added)) }
        }
        for p in meta.base.keys where local[p] == nil { out.append(Change(path: p, kind: .deleted)) }
        return out.sorted { $0.path.localizedCaseInsensitiveCompare($1.path) == .orderedAscending }
    }

    private static func isExecutable(_ url: URL) -> Bool {
        let attrs = try? FileManager.default.attributesOfItem(atPath: url.path)
        let perms = (attrs?[.posixPermissions] as? NSNumber)?.intValue ?? 0
        return perms & 0o100 != 0
    }

    private static func safeURL(_ project: URL, _ path: String) throws -> URL {
        let parts = path.split(separator: "/")
        if parts.contains("..") || path.hasPrefix("/") { throw GhError(message: "GitHub returned an unsafe file path.") }
        return project.appendingPathComponent(path)
    }

    // MARK: Remote helpers

    static func remoteHead(_ repo: String, _ branch: String, _ token: String) async throws -> String {
        let j = try await Gh.obj("GET", "/repos/\(repo)/git/ref/heads/\(branch)", token)
        guard let sha = (j["object"] as? [String: Any])?["sha"] as? String else {
            throw GhError(message: "Could not read the branch \"\(branch)\" on GitHub.")
        }
        return sha
    }

    static func fetchTree(_ repo: String, _ sha: String, _ token: String) async throws -> [TreeEntry] {
        let j = try await Gh.obj("GET", "/repos/\(repo)/git/trees/\(sha)?recursive=1", token)
        if (j["truncated"] as? Bool) == true { throw GhError(message: "This repository is too large to sync here.") }
        let arr = (j["tree"] as? [[String: Any]]) ?? []
        return arr.compactMap { e in
            guard let p = e["path"] as? String, let s = e["sha"] as? String, let t = e["type"] as? String else { return nil }
            return TreeEntry(path: p, sha: s, type: t)
        }
    }

    static func downloadBlob(_ repo: String, _ sha: String, _ token: String) async throws -> Data {
        let j = try await Gh.obj("GET", "/repos/\(repo)/git/blobs/\(sha)", token)
        guard let c = j["content"] as? String, let d = Data(base64Encoded: c, options: .ignoreUnknownCharacters) else {
            throw GhError(message: "Could not download a file from GitHub.")
        }
        return d
    }

    // MARK: Clone

    /// Downloads the default branch as a zip and creates a project. Returns the project's folder name.
    static func clone(_ repo: Repo, token: String, root: URL) async throws -> String {
        let branch = repo.defaultBranch
        let head: String
        do {
            head = try await remoteHead(repo.fullName, branch, token)
        } catch let e as GhError where e.code == 404 {
            throw GhError(message: "This repository is empty or its default branch was not found.", code: 404)
        }
        let zip = try await Gh.downloadFile("\(Gh.api)/repos/\(repo.fullName)/zipball/\(head)", token: token)
        let fm = FileManager.default
        let tmp = fm.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
        try fm.createDirectory(at: tmp, withIntermediateDirectories: true)
        defer {
            try? fm.removeItem(at: tmp)
            try? fm.removeItem(at: zip)
        }
        try fm.unzipItem(at: zip, to: tmp)
        let tops = ((try? fm.contentsOfDirectory(at: tmp, includingPropertiesForKeys: nil)) ?? [])
            .filter { $0.lastPathComponent != "__MACOSX" }
        let src = tops.count == 1 ? tops[0] : tmp
        let name = uniqueFolderName(ProjectStore.cleanName(repo.name), in: root)
        let dest = root.appendingPathComponent(name, isDirectory: true)
        try fm.moveItem(at: src, to: dest)
        try saveMeta(Meta(repo: repo.fullName, branch: branch, headSha: head, base: scan(dest)), dest)
        return name
    }

    // MARK: Publish a local project as a new repository

    static func publish(_ project: URL, name: String, isPrivate: Bool, token: String) async throws -> String {
        let repo = try await Gh.obj("POST", "/user/repos", token,
                                    ["name": name, "private": isPrivate, "auto_init": true, "description": "Created with BloomCode"])
        guard let full = repo["full_name"] as? String, let branch = repo["default_branch"] as? String else {
            throw GhError(message: "GitHub did not create the repository.")
        }
        var head: String?
        for _ in 0..<6 {
            head = try? await remoteHead(full, branch, token)
            if head != nil { break }
            try await Task.sleep(nanoseconds: 1_000_000_000)
        }
        guard let h = head else { throw GhError(message: "The repository was created but is not ready yet. Try again in a moment.") }
        let tree = try await fetchTree(full, h, token)
        var base: [String: String] = [:]
        for e in tree where e.type == "blob" { base[e.path] = e.sha }
        try saveMeta(Meta(repo: full, branch: branch, headSha: h, base: base), project)
        return full
    }

    // MARK: Push

    static func push(_ project: URL, token: String, message: String, name: String, email: String) async throws -> String {
        guard var meta = loadMeta(project) else { throw GhError(message: "This project is not connected to a GitHub repository.") }
        let changes = status(project, meta: meta)
        if changes.isEmpty { return "Nothing to commit." }
        if changes.count > maxChangedFiles { throw GhError(message: "Too many changed files for one commit here (limit \(maxChangedFiles)).") }
        let repo = meta.repo
        let head = try await remoteHead(repo, meta.branch, token)
        if head != meta.headSha {
            throw GhError(message: "GitHub has newer commits on \(meta.branch). Pull first, then push again.")
        }
        let commit = try await Gh.obj("GET", "/repos/\(repo)/git/commits/\(head)", token)
        guard let treeSha = (commit["tree"] as? [String: Any])?["sha"] as? String else {
            throw GhError(message: "Could not read the latest commit.")
        }
        var entries: [[String: Any]] = []
        var newBase = meta.base
        for ch in changes {
            if ch.kind == .deleted {
                entries.append(["path": ch.path, "mode": "100644", "type": "blob", "sha": NSNull()])
                newBase[ch.path] = nil
                continue
            }
            let url = project.appendingPathComponent(ch.path)
            guard let data = try? Data(contentsOf: url) else { continue }
            let blob = try await Gh.obj("POST", "/repos/\(repo)/git/blobs", token,
                                        ["content": data.base64EncodedString(), "encoding": "base64"])
            guard let sha = blob["sha"] as? String else { throw GhError(message: "GitHub did not accept a file.") }
            entries.append(["path": ch.path, "mode": isExecutable(url) ? "100755" : "100644", "type": "blob", "sha": sha])
            newBase[ch.path] = sha
        }
        let tree = try await Gh.obj("POST", "/repos/\(repo)/git/trees", token, ["base_tree": treeSha, "tree": entries])
        guard let newTree = tree["sha"] as? String else { throw GhError(message: "GitHub did not create the commit tree.") }
        var body: [String: Any] = ["message": message, "tree": newTree, "parents": [head]]
        if !name.isEmpty && !email.isEmpty { body["author"] = ["name": name, "email": email] }
        let newCommit = try await Gh.obj("POST", "/repos/\(repo)/git/commits", token, body)
        guard let newSha = newCommit["sha"] as? String else { throw GhError(message: "GitHub did not create the commit.") }
        _ = try await Gh.call("PATCH", "/repos/\(repo)/git/refs/heads/\(meta.branch)", token, ["sha": newSha])
        meta.headSha = newSha
        meta.base = newBase
        try saveMeta(meta, project)
        return "Pushed \(changes.count) change\(changes.count == 1 ? "" : "s") to \(repo) (\(meta.branch))."
    }

    // MARK: Pull

    static func pull(_ project: URL, token: String) async throws -> String {
        guard var meta = loadMeta(project) else { throw GhError(message: "This project is not connected to a GitHub repository.") }
        let remoteSha = try await remoteHead(meta.repo, meta.branch, token)
        if remoteSha == meta.headSha { return "Already up to date." }
        let tree = try await fetchTree(meta.repo, remoteSha, token)
        var remote: [String: String] = [:]
        for e in tree where e.type == "blob" { remote[e.path] = e.sha }
        let local = scan(project)
        var newBase = meta.base
        var conflicts: [String] = []
        var updated = 0
        let fm = FileManager.default

        for (path, rsha) in remote {
            let b = meta.base[path]
            let l = local[path]
            if rsha == b { continue }
            if l == nil {
                if b != nil { conflicts.append(path); continue }   // deleted here, changed there
            } else if l != b {
                if l == rsha { newBase[path] = rsha } else { conflicts.append(path) }
                continue
            }
            let data = try await downloadBlob(meta.repo, rsha, token)
            let url = try safeURL(project, path)
            try fm.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
            try data.write(to: url)
            newBase[path] = rsha
            updated += 1
        }
        for (path, b) in meta.base where remote[path] == nil {
            if let l = local[path] {
                if l == b {
                    try? fm.removeItem(at: try safeURL(project, path))
                    newBase[path] = nil
                    updated += 1
                } else {
                    conflicts.append(path)
                }
            } else {
                newBase[path] = nil
            }
        }
        meta.headSha = remoteSha
        meta.base = newBase
        try saveMeta(meta, project)
        var msg = "Pulled \(updated) file\(updated == 1 ? "" : "s")."
        if !conflicts.isEmpty {
            msg += " Kept your version of \(conflicts.count) file\(conflicts.count == 1 ? "" : "s") that changed on both sides; pushing will overwrite GitHub for them (swipe a file to discard your change instead)."
        }
        return msg
    }

    // MARK: Discard

    static func discard(_ project: URL, path: String, token: String) async throws {
        guard let meta = loadMeta(project) else { return }
        let url = try safeURL(project, path)
        if let sha = meta.base[path] {
            let data = try await downloadBlob(meta.repo, sha, token)
            try FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
            try data.write(to: url)
        } else {
            try? FileManager.default.removeItem(at: url)
        }
    }
}
