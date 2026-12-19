import UIKit
import WebKit

/// Mỗi app nhỏ (Giao dịch, Tiết kiệm, Lịch sử thông báo) là 1 WKWebView riêng, có địa chỉ riêng nên dữ liệu không lẫn nhau.
protocol SubHost: AnyObject {
    var webView: WKWebView { get }
    var hub: HubState { get }
    /// App lớn vừa được mở lại / vừa chuyển sang app nhỏ này.
    func becameActive()
}

// MARK: - màn hình trên cùng, chia sẻ file

func topViewController() -> UIViewController? {
    let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
    let scene = scenes.first(where: { $0.activationState == .foregroundActive }) ?? scenes.first
    let window = scene?.windows.first(where: { $0.isKeyWindow }) ?? scene?.windows.first
    var top = window?.rootViewController
    while let next = top?.presentedViewController { top = next }
    return top
}

/// Ghi file tạm rồi mở bảng chia sẻ của iOS (Lưu vào Tệp, AirDrop...).
/// WKWebView không tải được file kiểu blob nên nút Backup phải đi đường này.
func shareFile(name: String, text: String, from view: UIView? = nil) {
    let safe = name.replacingOccurrences(of: "/", with: "-")
    let url = FileManager.default.temporaryDirectory.appendingPathComponent(safe)
    do { try text.write(to: url, atomically: true, encoding: .utf8) } catch { return }
    DispatchQueue.main.async {
        guard let top = topViewController() else { return }
        let vc = UIActivityViewController(activityItems: [url], applicationActivities: nil)
        vc.popoverPresentationController?.sourceView = view ?? top.view
        if let v = view ?? top.view {
            vc.popoverPresentationController?.sourceRect = CGRect(x: v.bounds.midX, y: v.bounds.midY, width: 1, height: 1)
        }
        top.present(vc, animated: true)
    }
}

// MARK: - phục vụ file giao diện web trong app qua địa chỉ riêng (app://, neko://, noti://)

final class LocalSchemeHandler: NSObject, WKURLSchemeHandler {
    private let folder: String
    init(folder: String) { self.folder = folder }

    func webView(_ webView: WKWebView, start task: WKURLSchemeTask) {
        guard let url = task.request.url else { task.didFailWithError(URLError(.badURL)); return }
        var rel = String(url.path.dropFirst())
        if rel.isEmpty { rel = "index.html" }
        let root = (Bundle.main.resourceURL ?? Bundle.main.bundleURL)
            .appendingPathComponent("Web").appendingPathComponent(folder)
        let file = root.appendingPathComponent(rel)
        guard file.standardizedFileURL.path.hasPrefix(root.standardizedFileURL.path),
              let data = try? Data(contentsOf: file) else {
            let resp = HTTPURLResponse(url: url, statusCode: 404, httpVersion: "HTTP/1.1", headerFields: nil)!
            task.didReceive(resp); task.didFinish(); return
        }
        let headers = ["Content-Type": Self.mime(file.pathExtension), "Content-Length": "\(data.count)", "Cache-Control": "no-cache"]
        let resp = HTTPURLResponse(url: url, statusCode: 200, httpVersion: "HTTP/1.1", headerFields: headers)!
        task.didReceive(resp); task.didReceive(data); task.didFinish()
    }

    func webView(_ webView: WKWebView, stop task: WKURLSchemeTask) {}

    static func mime(_ ext: String) -> String {
        switch ext.lowercased() {
        case "html": return "text/html; charset=utf-8"
        case "js": return "text/javascript; charset=utf-8"
        case "json": return "application/json"
        case "css": return "text/css; charset=utf-8"
        case "png": return "image/png"
        case "webp": return "image/webp"
        case "svg": return "image/svg+xml"
        case "woff2": return "font/woff2"
        default: return "application/octet-stream"
        }
    }
}

// MARK: - hộp thoại alert / confirm / prompt của JavaScript (WKWebView mặc định không hiện)

final class JSDialogHandler: NSObject, WKUIDelegate {
    private var vi: Bool { Locale.preferredLanguages.first?.hasPrefix("vi") ?? false }

    func webView(_ webView: WKWebView, runJavaScriptAlertPanelWithMessage message: String,
                 initiatedByFrame frame: WKFrameInfo, completionHandler: @escaping () -> Void) {
        let alert = UIAlertController(title: nil, message: message, preferredStyle: .alert)
        alert.addAction(UIAlertAction(title: "OK", style: .default) { _ in completionHandler() })
        guard let top = topViewController() else { completionHandler(); return }
        top.present(alert, animated: true)
    }

    func webView(_ webView: WKWebView, runJavaScriptConfirmPanelWithMessage message: String,
                 initiatedByFrame frame: WKFrameInfo, completionHandler: @escaping (Bool) -> Void) {
        let alert = UIAlertController(title: nil, message: message, preferredStyle: .alert)
        alert.addAction(UIAlertAction(title: vi ? "Hủy" : "Cancel", style: .cancel) { _ in completionHandler(false) })
        alert.addAction(UIAlertAction(title: "OK", style: .default) { _ in completionHandler(true) })
        guard let top = topViewController() else { completionHandler(false); return }
        top.present(alert, animated: true)
    }

    func webView(_ webView: WKWebView, runJavaScriptTextInputPanelWithPrompt prompt: String, defaultText: String?,
                 initiatedByFrame frame: WKFrameInfo, completionHandler: @escaping (String?) -> Void) {
        let alert = UIAlertController(title: nil, message: prompt, preferredStyle: .alert)
        alert.addTextField { $0.text = defaultText }
        alert.addAction(UIAlertAction(title: vi ? "Hủy" : "Cancel", style: .cancel) { _ in completionHandler(nil) })
        alert.addAction(UIAlertAction(title: "OK", style: .default) { [weak alert] _ in
            completionHandler(alert?.textFields?.first?.text)
        })
        guard let top = topViewController() else { completionHandler(nil); return }
        top.present(alert, animated: true)
    }
}

// MARK: - báo cho app lớn biết thanh menu dưới nằm ở đâu và ngón tay đang chạm vào đâu
// Để cú vuốt mở ngăn kéo không đè lên cú vuốt trên thanh menu, ô nhập chữ, danh sách cuộn ngang, hộp thoại...

final class HubState {
    var navTop: CGFloat = -1      // toạ độ y đỉnh thanh menu dưới (-1 = không có)
    var blocked = false           // lần chạm hiện tại không được dùng để mở ngăn kéo
}

final class HubHandler: NSObject, WKScriptMessageHandler {
    private let state: HubState
    init(_ s: HubState) { state = s }

    func userContentController(_ c: WKUserContentController, didReceive message: WKScriptMessage) {
        guard let b = message.body as? [String: Any], let t = b["t"] as? String else { return }
        switch t {
        case "nav": state.navTop = CGFloat((b["top"] as? NSNumber)?.doubleValue ?? -1)
        case "touch": state.blocked = (b["block"] as? NSNumber)?.boolValue ?? false
        default: break
        }
    }
}

let hubJS = """
(function(){
  if(window.__hub)return; window.__hub=1;
  var post=function(o){try{window.webkit.messageHandlers.hub.postMessage(o)}catch(e){}};
  var last=-2;
  function navTop(){
    var n=document.querySelector('nav'); if(!n)return -1;
    var r=n.getBoundingClientRect(); if(r.height<=0||getComputedStyle(n).display==='none')return -1;
    return Math.round(r.top);
  }
  function report(){var t=navTop(); if(t!==last){last=t; post({t:'nav',top:t})}}
  setInterval(report,500); window.addEventListener('resize',report); window.addEventListener('load',report); report();
  function vis(id){var e=document.getElementById(id); return !!e&&!e.hidden&&getComputedStyle(e).display!=='none'}
  function modalOpen(){
    try{return !!document.querySelector('dialog[open]')||vis('md')||vis('sheet')||vis('mask')||vis('cp')||vis('lk')}catch(e){return false}
  }
  function blocked(el){
    if(!el||!el.closest)return false;
    if(el.closest('input,textarea,select,[contenteditable=\"true\"]'))return true;
    if(modalOpen())return true;
    for(var n=el;n&&n!==document.documentElement;n=n.parentElement){
      if(n.scrollWidth>n.clientWidth+1&&n.scrollLeft>0){
        var ox=getComputedStyle(n).overflowX; if(ox==='auto'||ox==='scroll')return true;
      }
    }
    return false;
  }
  document.addEventListener('touchstart',function(e){post({t:'touch',block:e.touches.length!==1||blocked(e.target)})},{capture:true,passive:true});
})();
"""

/// Gắn script + bộ nhận tin "hub" vào 1 WKWebView.
func installHub(_ cfg: WKWebViewConfiguration, state: HubState) {
    cfg.userContentController.addUserScript(WKUserScript(source: hubJS, injectionTime: .atDocumentEnd, forMainFrameOnly: true))
    cfg.userContentController.add(HubHandler(state), name: "hub")
}
