import UIKit
import WebKit
#if canImport(FoundationModels)
import FoundationModels
#endif

/// App nhỏ "Lịch sử thông báo" (trước là Sổ Thông Báo / NotiLog).
final class NotiHost: NSObject, SubHost, WKScriptMessageHandlerWithReply {
    let webView: WKWebView
    let hub = HubState()
    private let dialogs = JSDialogHandler()
    private var web: WKWebView { webView }

    override init() {
        let cfg = WKWebViewConfiguration()
        cfg.setURLSchemeHandler(LocalSchemeHandler(folder: "lichsu"), forURLScheme: "noti")
        installHub(cfg, state: hub)
        webView = WKWebView(frame: .zero, configuration: cfg)
        super.init()
        cfg.userContentController.addScriptMessageHandler(self, contentWorld: .page, name: "native")
        webView.uiDelegate = dialogs
        webView.isOpaque = false
        webView.backgroundColor = .systemBackground
        webView.scrollView.contentInsetAdjustmentBehavior = .never
        webView.scrollView.bounces = false
        attach()
        if let url = URL(string: "noti://local/index.html") { webView.load(URLRequest(url: url)) }
    }

    /// Có thông báo mới (Phím tắt vừa ghi) hoặc app vừa mở lại thì bảo trang web tải lại danh sách.
    func becameActive() { refresh() }

    func refresh() {
        webView.evaluateJavaScript("window.onNativeRefresh && window.onNativeRefresh()", completionHandler: nil)
    }

    private func attach() {
        NotificationCenter.default.addObserver(forName: .storeChanged, object: nil, queue: .main) { [weak self] _ in
            self?.refresh()
        }
    }

    func userContentController(_ c: WKUserContentController, didReceive message: WKScriptMessage,
                               replyHandler: @escaping (Any?, String?) -> Void) {
        guard let m = message.body as? [String: Any], let cmd = m["cmd"] as? String else {
            return replyHandler(nil, "bad message")
        }
        Task { @MainActor in
            do { replyHandler(try await self.run(cmd, m), nil) }
            catch { replyHandler(nil, error.localizedDescription) }
        }
    }

    @MainActor
    private func run(_ cmd: String, _ m: [String: Any]) async throws -> Any? {
        switch cmd {
        case "list":
            return String(data: try JSONEncoder().encode(try NotiStore.shared.list()), encoding: .utf8)
        case "add":
            let data = Data((m["items"] as? String ?? "[]").utf8)
            return try NotiStore.shared.merge(try JSONDecoder().decode([NotiItem].self, from: data))
        case "delete":
            try NotiStore.shared.delete(Set(m["ids"] as? [String] ?? [])); return true
        case "getPrefs":
            return UserDefaults.standard.string(forKey: "prefs")
        case "setPrefs":
            UserDefaults.standard.set(m["json"] as? String, forKey: "prefs")
            UserDefaults.standard.set(m["retentionDays"] as? Int ?? 0, forKey: "retentionDays")
            return true
        case "theme":
            let mode = m["mode"] as? String
            webView.overrideUserInterfaceStyle = mode == "dark" ? .dark : mode == "light" ? .light : .unspecified
            return true
        case "share":
            shareFile(name: m["name"] as? String ?? "backup.json", text: m["content"] as? String ?? "", from: webView)
            return true
        case "http":
            guard let url = URL(string: m["url"] as? String ?? ""), url.scheme == "https" else { throw URLError(.badURL) }
            var req = URLRequest(url: url, timeoutInterval: 60)
            req.httpMethod = "POST"
            req.setValue("text/plain;charset=utf-8", forHTTPHeaderField: "Content-Type")
            req.httpBody = Data((m["body"] as? String ?? "").utf8)
            let (data, res) = try await URLSession.shared.data(for: req)
            return ["status": (res as? HTTPURLResponse)?.statusCode ?? 0, "text": String(data: data, encoding: .utf8) ?? ""]
        case "ai":
            return try await ai(m["system"] as? String ?? "", m["prompt"] as? String ?? "")
        case "aiStatus":
            return aiStatus()
        case "openURL":
            guard let url = URL(string: m["url"] as? String ?? ""), let sch = url.scheme?.lowercased(),
                  !["http", "https", "file", "javascript", "data"].contains(sch) else { return false }
            return await UIApplication.shared.open(url)
        case "translate":
            return try await translate(m["text"] as? String ?? "", to: m["target"] as? String ?? "vi", engine: m["engine"] as? String ?? "google")
        case "icon":
            return await icon(m["name"] as? String ?? "", bundle: m["bundle"] as? String ?? "")
        default:
            throw URLError(.unsupportedURL)
        }
    }

    private func aiStatus() -> String {
        #if canImport(FoundationModels)
        if #available(iOS 26.0, *) {
            switch SystemLanguageModel.default.availability {
            case .available:
                return "ready"
            case .unavailable(let reason):
                switch reason {
                case .deviceNotEligible: return "device"
                case .appleIntelligenceNotEnabled: return "off"
                case .modelNotReady: return "downloading"
                @unknown default: return "unknown"
                }
            }
        }
        return "os"
        #else
        return "nosdk"
        #endif
    }

    private func dataURI(_ d: Data) -> String {
        (d.first == 0x89 ? "data:image/png;base64," : "data:image/jpeg;base64,") + d.base64EncodedString()
    }

    // Tìm icon: ưu tiên Bundle ID (chính xác), không có thì tìm theo tên app.
    // Chỉ gửi tên/bundle của app đi, không gửi nội dung thông báo.
    private func icon(_ raw: String, bundle: String) async -> String {
        let name = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !name.isEmpty, name.count <= 40 else { return "" }
        let fm = FileManager.default
        let dir = fm.urls(for: .cachesDirectory, in: .userDomainMask)[0].appendingPathComponent("icons")
        try? fm.createDirectory(at: dir, withIntermediateDirectories: true)
        let key = Data(name.lowercased().utf8).base64EncodedString().replacingOccurrences(of: "/", with: "_")
        let hit = dir.appendingPathComponent(key + ".img"), miss = dir.appendingPathComponent(key + ".none")
        if let d = try? Data(contentsOf: hit) { return dataURI(d) }
        if let at = try? fm.attributesOfItem(atPath: miss.path), let t = at[.modificationDate] as? Date,
           Date().timeIntervalSince(t) < 3 * 86400 { return "" }

        func norm(_ s: String) -> String {
            var out = String.UnicodeScalarView()
            for u in s.lowercased().unicodeScalars where CharacterSet.alphanumerics.contains(u) { out.append(u) }
            return String(out)
        }
        func withCountry(_ c: String, _ items: [URLQueryItem]) -> [URLQueryItem] {
            c.isEmpty ? items : items + [URLQueryItem(name: "country", value: c)]
        }
        func query(_ path: String, _ items: [URLQueryItem]) async -> [[String: Any]]? {
            var comps = URLComponents(string: "https://itunes.apple.com/" + path)!
            comps.queryItems = items
            guard let url = comps.url else { return nil }
            do {
                let data = try await URLSession.shared.data(from: url).0
                guard let json = try JSONSerialization.jsonObject(with: data) as? [String: Any] else { return nil }
                return json["results"] as? [[String: Any]]
            } catch { return nil }
        }
        func download(_ art: String) async -> Data? {
            for u in [art.replacingOccurrences(of: "100x100bb", with: "160x160bb"), art] {
                guard let iu = URL(string: u) else { continue }
                if let r = try? await URLSession.shared.data(from: iu),
                   (r.1 as? HTTPURLResponse)?.statusCode == 200, !r.0.isEmpty { return r.0 }
            }
            return nil
        }

        // Quét nhiều cửa hàng App Store: app Trung Quốc / Nhật... không có ở cửa hàng Việt Nam
        let bundleStores = ["vn", "us", "cn", "jp", "kr", "tw", "hk", "sg", "th", "id"]
        let searchStores = ["vn", "us", "cn", "jp"]
        var reached = false
        let bid = bundle.trimmingCharacters(in: .whitespacesAndNewlines)
        if bid.count <= 120, bid.contains("."), !bid.contains(" ") {
            for c in bundleStores {
                guard let rs = await query("lookup", withCountry(c, [URLQueryItem(name: "bundleId", value: bid)])) else { continue }
                reached = true
                if let art = rs.first?["artworkUrl100"] as? String, let img = await download(art) {
                    try? img.write(to: hit)
                    return dataURI(img)
                }
            }
        }
        // Tên hiển thị trong thông báo thường khác tên trên App Store ("Trình quản lý quảng cáo" = Meta Ads Manager...)
        let aliases: [String: [String]] = [
            "trìnhquảnlýquảngcáo": ["Meta Ads Manager", "Ads Manager"],
            "quảnlýquảngcáo": ["Meta Ads Manager"],
            "adsmanager": ["Meta Ads Manager"],
            "outlook": ["Microsoft Outlook"],
            "阿里巴巴": ["阿里巴巴", "1688"],
            "1688": ["1688", "阿里巴巴1688"],
        ]
        let want = norm(name)
        guard !want.isEmpty else { return "" }
        let terms = [name] + (aliases[want] ?? [])
        for term in terms {
            let tw = norm(term)
            for c in searchStores {
                let items = [URLQueryItem(name: "term", value: term), URLQueryItem(name: "entity", value: "software"), URLQueryItem(name: "limit", value: "10")]
                guard let rs = await query("search", withCountry(c, items)) else { continue }
                reached = true
                // ưu tiên tên bắt đầu bằng từ khoá, sau đó mới tới tên có chứa từ khoá (từ 4 ký tự trở lên)
                let tracks = rs.compactMap { r -> (String, String)? in
                    guard let track = r["trackName"] as? String, let art = r["artworkUrl100"] as? String else { return nil }
                    return (norm(track), art)
                }
                var picks = tracks.filter { $0.0.hasPrefix(tw) }
                if picks.isEmpty, tw.count >= 4 { picks = tracks.filter { $0.0.contains(tw) } }
                for (_, art) in picks {
                    if let img = await download(art) {
                        try? img.write(to: hit)
                        return dataURI(img)
                    }
                }
            }
        }
        if reached { try? Data().write(to: miss) }   // mất mạng thì không đánh dấu "không có"
        return ""
    }

    /// Dịch thông báo có chữ Hán. "google": gửi đoạn chữ lên máy chủ dịch của Google (chính xác hơn).
    /// "ai": dịch bằng Apple Intelligence ngay trên máy, không gửi đi đâu.
    private func translate(_ text: String, to target: String, engine: String) async throws -> String {
        let src = String(text.trimmingCharacters(in: .whitespacesAndNewlines).prefix(2000))
        guard !src.isEmpty else { return "" }
        if engine == "ai" {
            let lang = target == "en" ? "English" : "tiếng Việt"
            let r = try await ai("Bạn là phiên dịch viên. Dịch đoạn văn sang \(lang). Giữ nguyên chữ số, tên riêng, ký hiệu và xuống dòng. Chỉ trả về bản dịch, không giải thích.", src)
            guard (r["ok"] as? Bool) == true, let out = r["text"] as? String, !out.isEmpty else {
                throw NSError(domain: "translate", code: 1, userInfo: [NSLocalizedDescriptionKey: "Apple Intelligence chưa sẵn sàng"])
            }
            return out
        }
        guard let url = URL(string: "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=\(target == "en" ? "en" : "vi")&dt=t") else { throw URLError(.badURL) }
        var req = URLRequest(url: url, timeoutInterval: 20)
        req.httpMethod = "POST"
        req.setValue("application/x-www-form-urlencoded; charset=utf-8", forHTTPHeaderField: "Content-Type")
        let enc = src.addingPercentEncoding(withAllowedCharacters: .alphanumerics) ?? ""
        req.httpBody = Data("q=\(enc)".utf8)
        let (data, _) = try await URLSession.shared.data(for: req)
        guard let root = try JSONSerialization.jsonObject(with: data) as? [Any], let segs = root.first as? [Any] else { throw URLError(.cannotParseResponse) }
        let out = segs.compactMap { ($0 as? [Any])?.first as? String }.joined()
        if out.isEmpty { throw URLError(.cannotParseResponse) }
        return out
    }

    private func ai(_ system: String, _ prompt: String) async throws -> [String: Any] {
        #if canImport(FoundationModels)
        if #available(iOS 26.0, *) {
            guard case .available = SystemLanguageModel.default.availability else { return ["ok": false] }
            let session = LanguageModelSession(instructions: system)
            let res = try await session.respond(to: prompt)
            return ["ok": true, "text": res.content]
        }
        #endif
        return ["ok": false]
    }
}
