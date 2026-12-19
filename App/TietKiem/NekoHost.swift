import UIKit
import WebKit
import ContactsUI

/// App nhỏ "Tiết kiệm" (trước là Mèo tiết kiệm / NekoSave).
/// Cầu nối giữa giao diện web và iPhone: gọi mạng (Apps Script, giá coin, giá vàng), danh bạ, chia sẻ file, lưu dự phòng.
final class NekoHost: NSObject, SubHost, WKScriptMessageHandlerWithReply, CNContactPickerDelegate {
    let webView: WKWebView
    let hub = HubState()
    private let dialogs = JSDialogHandler()
    private var pendingContact: ((Any?, String?) -> Void)?

    static let appName = "Tiết kiệm"

    // MARK: - lưu dự phòng ngoài bộ nhớ của WebKit (iOS thỉnh thoảng dọn bộ nhớ web)
    private var stateURL: URL {
        let dir = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        return dir.appendingPathComponent("state.json")
    }

    private func restoreJSON() -> String {
        guard let d = try? Data(contentsOf: stateURL),
              let s = String(data: d, encoding: .utf8), (try? JSONSerialization.jsonObject(with: d)) != nil else { return "{}" }
        return s
    }

    override init() {
        let cfg = WKWebViewConfiguration()
        cfg.setURLSchemeHandler(LocalSchemeHandler(folder: "tietkiem"), forURLScheme: "neko")
        installHub(cfg, state: hub)
        webView = WKWebView(frame: .zero, configuration: cfg)
        super.init()

        let nameJSON = String(data: (try? JSONSerialization.data(withJSONObject: [NekoHost.appName], options: [])) ?? Data("[\"Tiết kiệm\"]".utf8), encoding: .utf8) ?? "[\"Tiết kiệm\"]"
        let js = "window.NEKO={name:\(nameJSON)[0],restore:\(restoreJSON())};"
        cfg.userContentController.addUserScript(WKUserScript(source: js, injectionTime: .atDocumentStart, forMainFrameOnly: true))
        cfg.userContentController.addScriptMessageHandler(self, contentWorld: .page, name: "neko")

        webView.uiDelegate = dialogs
        webView.scrollView.contentInsetAdjustmentBehavior = .never
        webView.scrollView.bounces = false
        webView.isOpaque = false
        let bg = UIColor(red: 0.91, green: 0.88, blue: 0.82, alpha: 1)
        webView.backgroundColor = bg
        webView.scrollView.backgroundColor = bg
        webView.load(URLRequest(url: URL(string: "neko://app/index.html")!))
    }

    func becameActive() {}

    // MARK: - lệnh từ trang web
    func userContentController(_ uc: WKUserContentController, didReceive message: WKScriptMessage,
                               replyHandler: @escaping (Any?, String?) -> Void) {
        guard let m = message.body as? [String: Any], let op = m["op"] as? String else { replyHandler(nil, "bad message"); return }
        let done: (Any?, String?) -> Void = { v, e in DispatchQueue.main.async { replyHandler(v, e) } }
        switch op {
        case "http": http(m, done)
        case "persist":
            if let d = m["data"], let data = try? JSONSerialization.data(withJSONObject: d) {
                try? data.write(to: stateURL, options: [.atomic, .completeFileProtection])
            }
            done(true, nil)
        case "contact":
            DispatchQueue.main.async {
                self.pendingContact = replyHandler
                let p = CNContactPickerViewController()
                p.delegate = self
                p.displayedPropertyKeys = [CNContactPhoneNumbersKey]
                topViewController()?.present(p, animated: true)
            }
        case "share":
            let name = ((m["name"] as? String) ?? "neko.json")
            shareFile(name: name, text: (m["text"] as? String) ?? "", from: webView)
            done(true, nil)
        case "haptic":
            DispatchQueue.main.async { UIImpactFeedbackGenerator(style: .light).impactOccurred() }
            done(true, nil)
        case "theme":
            let t = (m["t"] as? String) ?? ""
            DispatchQueue.main.async {
                // chỉ đổi giao diện của riêng app Tiết kiệm, không đụng các app nhỏ khác
                self.webView.overrideUserInterfaceStyle = t == "dark" ? .dark : t == "light" ? .light : .unspecified
            }
            done(true, nil)
        default: done(nil, "unknown op")
        }
    }

    // MARK: - gọi mạng (Apps Script, giá coin, giá vàng) không dính CORS
    private func http(_ m: [String: Any], _ done: @escaping (Any?, String?) -> Void) {
        guard let s = m["url"] as? String, let url = URL(string: s), url.scheme == "https" else { return done(nil, "địa chỉ không hợp lệ") }
        let host = url.host ?? ""
        let allowed = ["api.coingecko.com", "api.coinbase.com", "giavang.org", "script.google.com", "script.googleusercontent.com"].contains(host)
        guard allowed else { return done(nil, "địa chỉ không được phép") }
        Task {
            do {
                var req = URLRequest(url: url, timeoutInterval: 25)
                req.httpMethod = (m["method"] as? String) ?? "GET"
                for (k, v) in (m["headers"] as? [String: String]) ?? [:] { req.setValue(v, forHTTPHeaderField: k) }
                if let b = m["body"] as? String, !b.isEmpty { req.httpBody = Data(b.utf8) }
                if host == "giavang.org" { req.setValue("Mozilla/5.0 (iPhone)", forHTTPHeaderField: "User-Agent") }
                let (data, resp) = try await URLSession.shared.data(for: req)
                done(["status": (resp as? HTTPURLResponse)?.statusCode ?? 0, "body": String(decoding: data, as: UTF8.self)], nil)
            } catch {
                done(nil, "không có mạng hoặc máy chủ không trả lời")
            }
        }
    }

    // MARK: - danh bạ
    func contactPicker(_ picker: CNContactPickerViewController, didSelect c: CNContact) {
        let name = CNContactFormatter.string(from: c, style: .fullName) ?? ""
        let phone = c.phoneNumbers.first?.value.stringValue ?? ""
        pendingContact?(["name": name, "phone": phone], nil); pendingContact = nil
    }

    func contactPickerDidCancel(_ picker: CNContactPickerViewController) {
        pendingContact?(["name": "", "phone": ""], nil); pendingContact = nil
    }
}
