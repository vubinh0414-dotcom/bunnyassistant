import UIKit
import WebKit
import LocalAuthentication

/// App nhỏ "Giao dịch" (trước là Thỏ thủ quỹ). Địa chỉ app://local giữ nguyên như bản cũ
/// để dữ liệu đã có trong máy không bị mất khi cài đè.
final class TxHost: NSObject, SubHost, WKScriptMessageHandler {
    let webView: WKWebView
    let hub = HubState()
    private let dialogs = JSDialogHandler()
    private let haptic = UIImpactFeedbackGenerator(style: .light)
    private var ready = false

    /// Trang web báo "đã tải xong" (sau khi trang tự hiện màn khoá nếu có).
    var onReady: (() -> Void)?
    /// Màn hình khoá / hộp nhập PIN của Giao dịch đang hiện hay không. Khoá này áp dụng cho cả app lớn.
    var onLockChange: ((Bool) -> Void)?
    /// Đang hiện Face ID (iOS coi app là "inactive" lúc này, không được che màn hình).
    private(set) var authInFlight = false

    override init() {
        let cfg = WKWebViewConfiguration()
        cfg.setURLSchemeHandler(LocalSchemeHandler(folder: "giaodich"), forURLScheme: "app")
        let ucc = cfg.userContentController
        installHub(cfg, state: hub)
        ucc.addUserScript(WKUserScript(source: TxHost.lockWatcherJS, injectionTime: .atDocumentEnd, forMainFrameOnly: true))
        webView = WKWebView(frame: .zero, configuration: cfg)
        super.init()
        ucc.add(self, name: "native")
        webView.uiDelegate = dialogs
        webView.scrollView.contentInsetAdjustmentBehavior = .never
        webView.scrollView.bounces = true
        if let url = URL(string: "app://local/index.html") {
            webView.load(URLRequest(url: url))
        }
    }

    /// Báo cho app lớn mỗi khi màn hình khoá của Giao dịch bật / tắt.
    private static let lockWatcherJS = """
    (function(){
      var lk=document.getElementById('lk'); if(!lk)return; var last=null;
      function rep(){var on=lk.classList.contains('on'); if(on!==last){last=on;
        try{window.webkit.messageHandlers.native.postMessage({type:'lock',on:on})}catch(e){}}}
      new MutationObserver(rep).observe(lk,{attributes:true,attributeFilter:['class']}); rep();
    })();
    """

    // MARK: tin nhắn từ trang web

    func userContentController(_ controller: WKUserContentController, didReceive message: WKScriptMessage) {
        guard let body = message.body as? [String: Any], let type = body["type"] as? String else { return }
        switch type {
        case "ready":
            ready = true
            flush()
            onReady?()
        case "haptic": haptic.impactOccurred()
        case "export":
            if let name = body["name"] as? String, let text = body["text"] as? String {
                shareFile(name: name, text: text, from: webView)
            }
        case "auth":
            authenticate(reason: body["reason"] as? String ?? "Mở khóa ứng dụng")
        case "lock":
            onLockChange?((body["on"] as? NSNumber)?.boolValue ?? false)
        default: break
        }
    }

    /// Face ID / Touch ID cho màn hình khóa. Không dùng mật mã máy làm đường vòng, thất bại thì người dùng nhập PIN của app.
    private func authenticate(reason: String) {
        let ctx = LAContext()
        ctx.localizedFallbackTitle = ""
        var err: NSError?
        guard ctx.canEvaluatePolicy(.deviceOwnerAuthenticationWithBiometrics, error: &err) else {
            reply(false, "unavailable")
            return
        }
        authInFlight = true
        ctx.evaluatePolicy(.deviceOwnerAuthenticationWithBiometrics, localizedReason: reason) { ok, _ in
            DispatchQueue.main.async {
                self.authInFlight = false
                self.reply(ok, nil)
            }
        }
    }

    private func reply(_ ok: Bool, _ err: String?) {
        let e = err.map { "'\($0)'" } ?? "null"
        webView.evaluateJavaScript("typeof onAuth === 'function' ? onAuth(\(ok), \(e)) : 0", completionHandler: nil)
    }

    // MARK: vòng đời app

    /// App vừa được mở lại: nhận tin từ Phím tắt và báo cho trang web (máy phụ tự lấy dữ liệu mới từ Sheet).
    func becameActive() {
        flush()
        if ready {
            webView.evaluateJavaScript("typeof onAppActive === 'function' ? onAppActive() : 0", completionHandler: nil)
        }
    }

    /// "inactive": trang web che nội dung và ghi giờ rời app.
    func appInactive() {
        guard ready else { return }
        webView.evaluateJavaScript("typeof onAppState === 'function' ? onAppState('inactive') : 0", completionHandler: nil)
    }

    /// "active": trang web quyết định có đòi PIN không. Trả về true nếu màn hình khoá đang hiện,
    /// để app lớn biết mà giữ Giao dịch ở trên cùng trước khi bỏ lớp che.
    func appActive(_ done: @escaping (Bool) -> Void) {
        guard ready else { done(false); return }
        let js = """
        (function(){try{if(typeof onAppState==='function')onAppState('active')}catch(e){}
        var l=document.getElementById('lk'); return (l&&l.classList.contains('on'))?1:0})()
        """
        webView.evaluateJavaScript(js) { result, _ in
            done((result as? Int ?? 0) == 1)
        }
    }

    /// Hỏi thẳng trang web xem màn hình khoá đang hiện không.
    func queryLock(_ done: @escaping (Bool) -> Void) {
        let js = "(function(){var l=document.getElementById('lk');return (l&&l.classList.contains('on'))?1:0})()"
        webView.evaluateJavaScript(js) { result, _ in done((result as? Int ?? 0) == 1) }
    }

    /// Chuyển các tin trong hàng chờ vào giao diện, thành công rồi mới xóa khỏi hàng chờ.
    func flush() {
        guard ready else { return }
        let items = TxStore.load()
        guard !items.isEmpty else { return }
        let payload: [[String: Any]] = items.map {
            ["id": "n" + $0.id.uuidString, "text": $0.text, "ts": Int($0.date.timeIntervalSince1970 * 1000)]
        }
        guard let data = try? JSONSerialization.data(withJSONObject: payload),
              let json = String(data: data, encoding: .utf8) else { return }
        webView.evaluateJavaScript("typeof ingestPending === 'function' ? ingestPending(\(json)) : -1") { result, _ in
            if let n = result as? Int, n >= 0 {
                TxStore.remove(ids: items.map { $0.id })
            }
        }
    }
}
