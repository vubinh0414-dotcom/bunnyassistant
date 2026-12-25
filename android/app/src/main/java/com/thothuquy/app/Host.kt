package com.thothuquy.app

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.concurrent.Executors

/**
 * Mỗi app nhỏ (Giao dịch, Tiết kiệm, Lịch sử thông báo) là 1 WebView riêng với địa chỉ riêng (domain),
 * nên localStorage của các app không lẫn nhau. Giao diện web là bản dùng chung với iPhone.
 */
abstract class Host(val activity: MainActivity, val domain: String, val dir: String) {

    lateinit var web: WebView

    /** Toạ độ y (px CSS) đỉnh thanh menu dưới và cờ "lần chạm này không được dùng để mở ngăn kéo". */
    @Volatile var navTop: Float = -1f
    @Volatile var blocked: Boolean = false

    protected val io = Executors.newCachedThreadPool()

    protected open val exposeNative: Boolean get() = false
    protected open val exposeNeko: Boolean get() = false
    protected open val headScript: String get() = ""
    protected open val tailScript: String get() = ""

    /** Lệnh từ trang web gửi qua window.webkit.messageHandlers.<handler>.postMessage (cùng cách gọi với bản iPhone). */
    protected open fun onMessage(handler: String, id: Int, msg: JSONObject) {}

    protected fun replyOk(id: Int, value: Any?) {
        activity.runOnUiThread { web.evaluateJavascript("window.__reply(" + id + ",true," + Js.lit(value) + ")", null) }
    }

    protected fun replyErr(id: Int, message: String) {
        activity.runOnUiThread { web.evaluateJavascript("window.__reply(" + id + ",false," + Js.lit(message) + ")", null) }
    }

    fun eval(js: String) {
        activity.runOnUiThread { web.evaluateJavascript(js, null) }
    }

    /** Nút Back: trả về true nếu trang web đã tự xử lý (đóng hộp thoại, về tab đầu...). */
    open fun backJs(): String = "0"

    inner class HubBridge {
        @JavascriptInterface
        fun post(handler: String, id: Int, json: String) {
            try {
                val o = JSONObject(json)
                if (handler == "hub") {
                    when (o.optString("t")) {
                        "nav" -> navTop = o.optDouble("top", -1.0).toFloat()
                        "touch" -> blocked = o.optBoolean("block", false)
                    }
                    return
                }
                onMessage(handler, id, o)
            } catch (e: Exception) {
                if (id != 0) replyErr(id, e.message ?: "error")
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    fun create(): WebView {
        val w = WebView(activity)
        web = w
        w.setBackgroundColor(Color.TRANSPARENT)
        w.overScrollMode = View.OVER_SCROLL_NEVER
        w.isVerticalScrollBarEnabled = false
        w.isHorizontalScrollBarEnabled = false
        val s = w.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = true
        s.allowFileAccess = false
        s.textZoom = 100
        s.setSupportZoom(false)
        s.builtInZoomControls = false
        w.addJavascriptInterface(HubBridge(), "Bunny")
        installExtraBridges(w)

        w.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                val u = request?.url ?: return null
                if (u.scheme != "https" || u.host != domain) return null
                var path = u.path ?: "/"
                if (path == "/" || path.isEmpty()) path = "/index.html"
                val assetPath = dir + path
                return try {
                    if (path.endsWith(".html")) {
                        val html = activity.assets.open(assetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
                        WebResourceResponse("text/html", "utf-8", ByteArrayInputStream(transform(html).toByteArray(Charsets.UTF_8)))
                    } else {
                        WebResourceResponse(mime(path), "utf-8", activity.assets.open(assetPath))
                    }
                } catch (e: Exception) {
                    WebResourceResponse("text/plain", "utf-8", 404, "Not Found", HashMap<String, String>(), ByteArrayInputStream(ByteArray(0)))
                }
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val u = request?.url ?: return false
                if (u.host == domain) return false
                try {
                    activity.startActivity(Intent(Intent.ACTION_VIEW, u))
                } catch (e: Exception) {
                }
                return true
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                activity.applyInsetsTo(this@Host)
            }
        }

        // WebView mặc định không hiện alert / confirm / prompt và không mở được ô chọn file: làm lại ở đây.
        w.webChromeClient = object : WebChromeClient() {
            override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                AlertDialog.Builder(activity)
                    .setMessage(message)
                    .setPositiveButton(android.R.string.ok) { _, _ -> result?.confirm() }
                    .setOnCancelListener { result?.cancel() }
                    .show()
                return true
            }

            override fun onJsConfirm(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                AlertDialog.Builder(activity)
                    .setMessage(message)
                    .setPositiveButton(android.R.string.ok) { _, _ -> result?.confirm() }
                    .setNegativeButton(android.R.string.cancel) { _, _ -> result?.cancel() }
                    .setOnCancelListener { result?.cancel() }
                    .show()
                return true
            }

            override fun onJsPrompt(view: WebView?, url: String?, message: String?, defaultValue: String?, result: JsPromptResult?): Boolean {
                val et = EditText(activity)
                et.setText(defaultValue ?: "")
                AlertDialog.Builder(activity)
                    .setMessage(message)
                    .setView(et)
                    .setPositiveButton(android.R.string.ok) { _, _ -> result?.confirm(et.text.toString()) }
                    .setNegativeButton(android.R.string.cancel) { _, _ -> result?.cancel() }
                    .setOnCancelListener { result?.cancel() }
                    .show()
                return true
            }

            override fun onShowFileChooser(webView: WebView?, callback: ValueCallback<Array<Uri>>?, params: FileChooserParams?): Boolean {
                if (callback == null || params == null) return false
                return activity.showFileChooser(callback, params)
            }
        }

        w.loadUrl("https://" + domain + "/index.html")
        return w
    }

    /** Các lớp cầu nối riêng của từng app (ví dụ AndroidBridge của Giao dịch). */
    protected open fun installExtraBridges(w: WebView) {}

    private fun mime(p: String): String {
        return when {
            p.endsWith(".html") -> "text/html"
            p.endsWith(".js") -> "text/javascript"
            p.endsWith(".json") -> "application/json"
            p.endsWith(".css") -> "text/css"
            p.endsWith(".png") -> "image/png"
            p.endsWith(".webp") -> "image/webp"
            p.endsWith(".svg") -> "image/svg+xml"
            p.endsWith(".woff2") -> "font/woff2"
            else -> "application/octet-stream"
        }
    }

    private val envRe = Regex("env\\(\\s*safe-area-inset-(top|bottom|left|right)\\s*(?:,\\s*[^()]*)?\\)")
    private val headRe = Regex("<head[^>]*>", RegexOption.IGNORE_CASE)

    /**
     * Sửa trang web lúc phục vụ:
     * - env(safe-area-inset-*) của iPhone đổi thành biến CSS --sa-* do app tự tính (tai thỏ, camera màn ngoài Flip, thanh điều hướng),
     * - chèn lớp cầu nối kiểu iPhone và script phát hiện vuốt.
     */
    private fun transform(html: String): String {
        var s = envRe.replace(html) { m -> "var(--sa-" + m.groupValues[1] + ", 0px)" }
        val head = "<script>" + Scripts.SHIM.replace("%NATIVE%", exposeNative.toString()).replace("%NEKO%", exposeNeko.toString()) +
            activity.insetsScript() + headScript + "</script>"
        val tail = "<script>" + Scripts.HUB + tailScript + "</script>"
        val hm = headRe.find(s)
        s = if (hm != null) s.substring(0, hm.range.last + 1) + head + s.substring(hm.range.last + 1) else head + s
        val bi = s.lastIndexOf("</body>")
        s = if (bi >= 0) s.substring(0, bi) + tail + s.substring(bi) else s + tail
        return s
    }
}
