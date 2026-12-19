package com.thothuquy.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.os.Process
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject

/**
 * App nhỏ "Giao dịch" (trước là Thỏ thủ quỹ). Giữ nguyên địa chỉ appassets.androidplatform.net
 * và cầu nối AndroidBridge của bản Android cũ nên dữ liệu và Rule đã có vẫn dùng được.
 */
class TxHost(activity: MainActivity) : Host(activity, "appassets.androidplatform.net", "giaodich") {

    override val tailScript: String get() = Scripts.TX_LOCK_WATCHER

    override fun installExtraBridges(w: WebView) {
        w.addJavascriptInterface(JsBridge(), "AndroidBridge")
    }

    override fun backJs(): String =
        "(function(){var m=document.getElementById('md');if(m&&m.style.display==='flex'){closeMd();return 1}" +
            "if(typeof tab!=='undefined'&&tab!=='home'){go('home');return 1}return 0})()"

    // ===== Chuyển hàng chờ (thông báo / ảnh chia sẻ) vào giao diện =====

    fun flush() {
        val arr = PendingStore.load(activity)
        if (arr.length() == 0) return
        val ids = HashSet<String>()
        for (i in 0 until arr.length()) ids.add(arr.getJSONObject(i).optString("id"))
        val js = "typeof ingestPending==='function'?ingestPending(" + arr.toString() + "):-1"
        web.evaluateJavascript(js) { r ->
            val n = r?.trim()?.toIntOrNull() ?: -1
            if (n >= 0) PendingStore.remove(activity, ids)
        }
    }

    // ===== Vòng đời: che nội dung / hỏi khoá khi ra vào app =====

    fun appInactive() {
        web.evaluateJavascript("typeof onAppState==='function'?onAppState('inactive'):0", null)
    }

    fun appActive(cb: (Boolean) -> Unit) {
        val js = "(function(){try{if(typeof onAppActive==='function')onAppActive();if(typeof onAppState==='function')onAppState('active')}catch(e){}" +
            "var l=document.getElementById('lk');return (l&&l.classList.contains('on'))?1:0})()"
        web.evaluateJavascript(js) { r -> cb(r?.trim() == "1") }
    }

    fun queryLock(cb: (Boolean) -> Unit) {
        val js = "(function(){var l=document.getElementById('lk');return (l&&l.classList.contains('on'))?1:0})()"
        web.evaluateJavascript(js) { r -> cb(r?.trim() == "1") }
    }

    // ===== Face ID / vân tay =====

    private fun authReply(ok: Boolean, err: String?) {
        val e = if (err == null) "null" else "'$err'"
        activity.runOnUiThread {
            web.evaluateJavascript("typeof onAuth==='function'?onAuth($ok,$e):0", null)
        }
    }

    private fun canBiometric(): Boolean {
        return try {
            val bm = activity.getSystemService(BiometricManager::class.java)
            bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS
        } catch (e: Exception) {
            false
        }
    }

    private fun startBiometric(reason: String) {
        if (!canBiometric()) {
            authReply(false, "unavailable")
            return
        }
        try {
            val cb = object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                    authReply(true, null)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                    authReply(false, null)
                }
            }
            val b = BiometricPrompt.Builder(activity)
                .setTitle("Bunny Assistant")
                .setSubtitle(reason)
            b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
            b.setNegativeButton("Nhập mã PIN", activity.mainExecutor) { _, _ -> authReply(false, null) }
            b.build().authenticate(CancellationSignal(), activity.mainExecutor, cb)
        } catch (e: Exception) {
            authReply(false, "unavailable")
        }
    }

    /** Các hàm giao diện web gọi qua window.AndroidBridge. */
    inner class JsBridge {
        @JavascriptInterface
        fun listenerEnabled(): Boolean = activity.isListenerEnabled()

        @JavascriptInterface
        fun openListenerSettings() {
            activity.openListenerSettings()
        }

        @JavascriptInterface
        fun openBatterySettings() {
            activity.openBatterySettings()
        }

        /** Danh sách app để chọn trong Rule: app ở hồ sơ chính, kèm app ở hồ sơ công việc / Thư mục bảo mật (nếu hệ thống cho phép). */
        @JavascriptInterface
        fun getApps(): String {
            val arr = JSONArray()
            val seen = HashSet<String>()
            val pm = activity.packageManager
            try {
                val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                for (ri in pm.queryIntentActivities(i, 0)) {
                    val p = ri.activityInfo.packageName
                    if (p == activity.packageName || !seen.add(p)) continue
                    val o = JSONObject()
                    o.put("pkg", p)
                    o.put("label", ri.loadLabel(pm).toString())
                    arr.put(o)
                }
            } catch (e: Exception) {
            }
            try {
                val la = activity.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
                val me = Process.myUserHandle()
                val seen2 = HashSet<String>()
                for (u in la.profiles) {
                    if (u == me) continue
                    for (info in la.getActivityList(null, u)) {
                        val p = info.applicationInfo.packageName
                        if (!seen2.add(p)) continue
                        val o = JSONObject()
                        o.put("pkg", "$p#work")
                        o.put("label", info.label.toString() + " (công việc / thư mục bảo mật)")
                        arr.put(o)
                    }
                }
            } catch (e: Exception) {
            }
            return arr.toString()
        }

        @JavascriptInterface
        fun setWatched(json: String) {
            Prefs.setWatched(activity, json)
        }

        @JavascriptInterface
        fun ready() {
            activity.runOnUiThread {
                flush()
                activity.root.txReady()
            }
        }

        /** Màn hình khoá của Giao dịch bật / tắt: khoá chung cả 3 app. */
        @JavascriptInterface
        fun lock(on: Boolean) {
            activity.runOnUiThread { activity.root.setLocked(on) }
        }

        @JavascriptInterface
        fun canAuth(): Boolean = canBiometric()

        @JavascriptInterface
        fun authenticate(reason: String) {
            activity.runOnUiThread { startBiometric(reason) }
        }

        @JavascriptInterface
        fun haptic() {
            activity.runOnUiThread { web.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
        }

        /** Nút Backup: mở hộp chọn nơi lưu file JSON (WebView không tự tải file được). */
        @JavascriptInterface
        fun exportFile(name: String, text: String) {
            activity.exportText(name, text, "application/json")
        }
    }
}
