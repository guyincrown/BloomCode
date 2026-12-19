import Combine
import UIKit
import Foundation

struct GhError: LocalizedError {
    let message: String
    var code: Int = -1
    var errorDescription: String? { message }
}

struct DeviceCode {
    let deviceCode: String
    let userCode: String
    let verificationUri: String
    let expiresIn: Int
    let interval: Int
}

struct Repo: Codable, Identifiable, Hashable {
    let id: Int
    let name: String
    let fullName: String
    let isPrivate: Bool
    let description: String?
    let defaultBranch: String
    let htmlUrl: String
    let updatedAt: String?
    let language: String?

    enum CodingKeys: String, CodingKey {
        case id, name, fullName, isPrivate = "private", description, defaultBranch, htmlUrl, updatedAt, language
    }
}

struct WorkflowRun: Codable, Identifiable {
    let id: Int
    let name: String?
    let displayTitle: String?
    let status: String?
    let conclusion: String?
    let headBranch: String?
    let event: String?
    let htmlUrl: String
    let createdAt: String?
    let runNumber: Int?
}

struct RunsResponse: Codable { let workflowRuns: [WorkflowRun] }

struct ReleaseAsset: Codable, Identifiable {
    let id: Int
    let name: String
    let size: Int
    let browserDownloadUrl: String
}

struct Release: Codable, Identifiable {
    let id: Int
    let tagName: String
    let name: String?
    let draft: Bool
    let prerelease: Bool
    let htmlUrl: String
    let publishedAt: String?
    let assets: [ReleaseAsset]
}

private final class StripAuthDelegate: NSObject, URLSessionTaskDelegate {
    /// GitHub redirects downloads to a pre-signed storage host. The token must never be sent there.
    func urlSession(_ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
                    newRequest request: URLRequest, completionHandler: @escaping (URLRequest?) -> Void) {
        var r = request
        if r.url?.host != task.originalRequest?.url?.host {
            r.setValue(nil, forHTTPHeaderField: "Authorization")
        }
        completionHandler(r)
    }
}

enum Gh {
    static let clientId = "Ov23liF0Kecm13zvvZ9l"
    static let scopes = "repo workflow read:user"
    static let api = "https://api.github.com"

    static func friendly(_ e: Error) -> String {
        if let g = e as? GhError { return g.message }
        if let a = e as? AppError { return a.message }
        return e.localizedDescription
    }

    static func need(_ token: String?) throws -> String {
        guard let t = token, !t.isEmpty else { throw GhError(message: "Sign in to GitHub first (Hub tab).", code: 401) }
        return t
    }

    private static func mapNetwork(_ e: URLError) -> GhError {
        switch e.code {
        case .notConnectedToInternet, .networkConnectionLost, .cannotFindHost, .cannotConnectToHost, .dataNotAllowed:
            return GhError(message: "No internet connection.")
        case .timedOut:
            return GhError(message: "GitHub took too long to answer. Try again.")
        default:
            return GhError(message: "Network problem: \(e.localizedDescription)")
        }
    }

    static func send(_ method: String, _ url: String, token: String? = nil, json: Any? = nil, form: [String: String]? = nil,
                     accept: String = "application/vnd.github+json") async throws -> (code: Int, data: Data, headers: [String: String]) {
        guard let u = URL(string: url) else { throw GhError(message: "Bad address.") }
        var req = URLRequest(url: u)
        req.httpMethod = method
        req.timeoutInterval = 30
        req.setValue(accept, forHTTPHeaderField: "Accept")
        req.setValue("BloomCode-iOS", forHTTPHeaderField: "User-Agent")
        req.setValue("2022-11-28", forHTTPHeaderField: "X-GitHub-Api-Version")
        if let t = token, !t.isEmpty { req.setValue("Bearer \(t)", forHTTPHeaderField: "Authorization") }
        if let j = json {
            req.setValue("application/json", forHTTPHeaderField: "Content-Type")
            req.httpBody = try JSONSerialization.data(withJSONObject: j)
        } else if let f = form {
            req.setValue("application/x-www-form-urlencoded", forHTTPHeaderField: "Content-Type")
            var allowed = CharacterSet.alphanumerics
            allowed.insert(charactersIn: "-._~")
            let body = f.map { k, v in
                (k.addingPercentEncoding(withAllowedCharacters: allowed) ?? k) + "=" + (v.addingPercentEncoding(withAllowedCharacters: allowed) ?? v)
            }.joined(separator: "&")
            req.httpBody = body.data(using: .utf8)
        }
        do {
            let (data, resp) = try await URLSession.shared.data(for: req)
            guard let http = resp as? HTTPURLResponse else { throw GhError(message: "GitHub sent an unexpected answer.") }
            var h = [String: String]()
            for (k, v) in http.allHeaderFields {
                if let k = k as? String, let v = v as? String { h[k.lowercased()] = v }
            }
            return (http.statusCode, data, h)
        } catch let e as URLError {
            throw mapNetwork(e)
        }
    }

    static func failure(_ code: Int, _ data: Data, _ headers: [String: String]) -> GhError {
        let msg = ((try? JSONSerialization.jsonObject(with: data)) as? [String: Any])?["message"] as? String ?? ""
        switch code {
        case 401:
            return GhError(message: "GitHub rejected the login. Sign in again (Hub tab).", code: 401)
        case 403, 429:
            if headers["x-ratelimit-remaining"] == "0" { return GhError(message: "GitHub rate limit reached. Try again later.", code: code) }
            return GhError(message: "GitHub refused this action" + (msg.isEmpty ? "" : ": \(msg)") + ". The token may lack a permission.", code: code)
        case 404:
            return GhError(message: "Not found on GitHub (or the token cannot see it).", code: 404)
        default:
            return GhError(message: "GitHub error \(code)" + (msg.isEmpty ? "" : ": \(msg)") + ".", code: code)
        }
    }

    /// Calls the API and returns the body. Throws a friendly error for any non-2xx answer.
    static func call(_ method: String, _ path: String, _ token: String, _ body: Any? = nil) async throws -> Data {
        let url = path.hasPrefix("http") ? path : api + path
        let r = try await send(method, url, token: token, json: body)
        if !(200...299).contains(r.code) { throw failure(r.code, r.data, r.headers) }
        return r.data
    }

    static func obj(_ method: String, _ path: String, _ token: String, _ body: Any? = nil) async throws -> [String: Any] {
        let d = try await call(method, path, token, body)
        return ((try? JSONSerialization.jsonObject(with: d)) as? [String: Any]) ?? [:]
    }

    static func decode<T: Decodable>(_ type: T.Type, _ data: Data) throws -> T {
        let d = JSONDecoder()
        d.keyDecodingStrategy = .convertFromSnakeCase
        do { return try d.decode(T.self, from: data) }
        catch { throw GhError(message: "GitHub sent an answer BloomCode could not read.") }
    }

    // MARK: Auth (OAuth Device Flow, public client id only)

    static func requestCode() async throws -> DeviceCode {
        let r = try await send("POST", "https://github.com/login/device/code", form: ["client_id": clientId, "scope": scopes], accept: "application/json")
        let j = ((try? JSONSerialization.jsonObject(with: r.data)) as? [String: Any]) ?? [:]
        guard let dc = j["device_code"] as? String, let uc = j["user_code"] as? String else {
            let why = (j["error_description"] as? String) ?? (j["error"] as? String) ?? "HTTP \(r.code)"
            throw GhError(message: "Could not start GitHub sign-in: \(why). Check that Device Flow is enabled for the OAuth App.")
        }
        return DeviceCode(deviceCode: dc, userCode: uc,
                          verificationUri: (j["verification_uri"] as? String) ?? "https://github.com/login/device",
                          expiresIn: (j["expires_in"] as? Int) ?? 900,
                          interval: max((j["interval"] as? Int) ?? 5, 5))
    }

    static func awaitToken(_ dc: DeviceCode) async throws -> String {
        var interval = dc.interval
        let deadline = Date().addingTimeInterval(Double(dc.expiresIn))
        var netFailures = 0
        while true {
            try await Task.sleep(nanoseconds: UInt64(interval) * 1_000_000_000)
            if Date() > deadline { throw GhError(message: "The code expired. Start the sign-in again.") }
            let r: (code: Int, data: Data, headers: [String: String])
            do {
                r = try await send("POST", "https://github.com/login/oauth/access_token",
                                   form: ["client_id": clientId, "device_code": dc.deviceCode,
                                          "grant_type": "urn:ietf:params:oauth:grant-type:device_code"],
                                   accept: "application/json")
            } catch {
                netFailures += 1
                if netFailures >= 4 { throw error }
                continue
            }
            netFailures = 0
            let j = ((try? JSONSerialization.jsonObject(with: r.data)) as? [String: Any]) ?? [:]
            if let t = j["access_token"] as? String, !t.isEmpty { return t }
            let err = (j["error"] as? String) ?? ""
            switch err {
            case "authorization_pending": break
            case "slow_down": interval = max((j["interval"] as? Int) ?? (interval + 5), interval + 5)
            case "expired_token": throw GhError(message: "The code expired. Start the sign-in again.")
            case "access_denied": throw GhError(message: "Sign-in was cancelled on GitHub.")
            default: throw GhError(message: "GitHub sign-in failed" + (err.isEmpty ? " (HTTP \(r.code))" : " (\(err))") + ".")
            }
        }
    }

    static func identity(_ token: String) async throws -> (login: String, name: String, email: String) {
        let j = try await obj("GET", "/user", token)
        guard let login = j["login"] as? String else { throw GhError(message: "GitHub did not return a user name.") }
        let name = (j["name"] as? String).flatMap { $0.isEmpty ? nil : $0 } ?? login
        let id = (j["id"] as? Int) ?? 0
        return (login, name, "\(id)+\(login)@users.noreply.github.com")
    }

    // MARK: Data

    static func repos(_ token: String) async throws -> [Repo] {
        var all: [Repo] = []
        var page = 1
        while page <= 5 {
            let d = try await call("GET", "/user/repos?per_page=100&sort=updated&page=\(page)", token)
            let batch = try decode([Repo].self, d)
            all += batch
            if batch.count < 100 { break }
            page += 1
        }
        return all
    }

    static func runs(_ repo: String, _ token: String) async throws -> [WorkflowRun] {
        let d = try await call("GET", "/repos/\(repo)/actions/runs?per_page=30", token)
        return try decode(RunsResponse.self, d).workflowRuns
    }

    static func releases(_ repo: String, _ token: String) async throws -> [Release] {
        let d = try await call("GET", "/repos/\(repo)/releases?per_page=20", token)
        return try decode([Release].self, d)
    }

    static func rerun(_ repo: String, _ runId: Int, _ token: String) async throws {
        _ = try await call("POST", "/repos/\(repo)/actions/runs/\(runId)/rerun", token)
    }

    /// Downloads a (possibly redirected) file to a temporary location, never forwarding the token to another host.
    static func downloadFile(_ url: String, token: String?) async throws -> URL {
        guard let u = URL(string: url), u.scheme == "https" else { throw GhError(message: "Refused to download from a non-HTTPS address.") }
        var req = URLRequest(url: u)
        req.timeoutInterval = 120
        req.setValue("BloomCode-iOS", forHTTPHeaderField: "User-Agent")
        req.setValue("application/vnd.github+json", forHTTPHeaderField: "Accept")
        if let t = token, !t.isEmpty { req.setValue("Bearer \(t)", forHTTPHeaderField: "Authorization") }
        do {
            let (tmp, resp) = try await URLSession.shared.download(for: req, delegate: StripAuthDelegate())
            let code = (resp as? HTTPURLResponse)?.statusCode ?? 0
            if !(200...299).contains(code) {
                try? FileManager.default.removeItem(at: tmp)
                throw failure(code, Data(), [:])
            }
            let dest = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".zip")
            try FileManager.default.moveItem(at: tmp, to: dest)
            return dest
        } catch let e as URLError {
            throw mapNetwork(e)
        }
    }
}

func relativeTime(_ iso: String?) -> String {
    guard let iso = iso, let d = ISO8601DateFormatter().date(from: iso) else { return "" }
    let f = RelativeDateTimeFormatter()
    f.unitsStyle = .short
    return f.localizedString(for: d, relativeTo: Date())
}

@MainActor
final class Account: ObservableObject {
    @Published var token: String?
    @Published var login: String?
    @Published var deviceCode: DeviceCode?
    @Published var error: String?
    @Published var busy = false
    private var pollTask: Task<Void, Never>?

    init() {
        token = SecretStore.get("gh_token")
        login = UserDefaults.standard.string(forKey: "gh_login")
    }

    var signedIn: Bool { token != nil }

    func start(settings: AppSettings) {
        pollTask?.cancel()
        error = nil
        busy = true
        pollTask = Task {
            do {
                let dc = try await Gh.requestCode()
                self.deviceCode = dc
                UIPasteboard.general.string = dc.userCode
                let t = try await Gh.awaitToken(dc)
                let id = try await Gh.identity(t)
                SecretStore.set("gh_token", t)
                UserDefaults.standard.set(id.login, forKey: "gh_login")
                self.token = t
                self.login = id.login
                if settings.ghName.isEmpty { settings.ghName = id.name }
                if settings.ghEmail.isEmpty { settings.ghEmail = id.email }
                self.deviceCode = nil
            } catch is CancellationError {
                // cancelled by the user
            } catch {
                self.error = Gh.friendly(error)
                self.deviceCode = nil
            }
            self.busy = false
        }
    }

    func cancel() {
        pollTask?.cancel()
        deviceCode = nil
        busy = false
    }

    func signOut() {
        cancel()
        SecretStore.set("gh_token", nil)
        UserDefaults.standard.removeObject(forKey: "gh_login")
        token = nil
        login = nil
    }

    /// Called when GitHub answered 401: the saved token is dead.
    func handle(_ e: Error) {
        if let g = e as? GhError, g.code == 401 { signOut() }
    }
}
