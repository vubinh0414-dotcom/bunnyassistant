package com.thothuquy.app

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.ContactsContract
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.widget.Toast
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import org.json.JSONObject

/**
 * Bunny Assistant cho Android: 3 app nhỏ (Giao dịch, Tiết kiệm, Lịch sử thông báo) trong 1 màn hình,
 * dùng chung giao diện web với bản iPhone. Chạy được trên màn hình ngoài và màn hình trong của Galaxy Z Flip.
 */
class MainActivity : Activity() {

    companion object {
        @Volatile
        var current: MainActivity? = null
        private const val REQ_FILE = 1
        private const val REQ_SAVE = 2
        private const val REQ_CONTACT = 3
    }

    lateinit var tx: TxHost
    lateinit var neko: NekoHost
    lateinit var noti: NotiHost
    lateinit var root: RootLayout

    /** Khoảng trống của thanh trạng thái, thanh điều hướng, tai thỏ / camera (px): trên, dưới, trái, phải. */
    @Volatile
    private var inset = intArrayOf(0, 0, 0, 0)

    private var chooser: ValueCallback<Array<Uri>>? = null
    private var pendingExport: String? = null
    private var contactCb: ((JSONObject?) -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        current = this
        setupWindow()

        tx = TxHost(this)
        neko = NekoHost(this)
        noti = NotiHost(this)
        root = RootLayout(this, listOf(tx, neko, noti))
        setContentView(root)
        updateBarIcons()   // phải gọi sau setContentView: trước đó cửa sổ chưa có DecorView

        root.setOnApplyWindowInsetsListener { _, wi ->
            var top = 0
            var bottom = 0
            var left = 0
            var right = 0
            var ime = 0
            if (Build.VERSION.SDK_INT >= 30) {
                val b = wi.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                top = b.top
                bottom = b.bottom
                left = b.left
                right = b.right
                ime = wi.getInsets(WindowInsets.Type.ime()).bottom
            } else {
                top = wi.systemWindowInsetTop
                bottom = wi.systemWindowInsetBottom
                left = wi.systemWindowInsetLeft
                right = wi.systemWindowInsetRight
            }
            onInsets(top, bottom, left, right, ime)
            wi
        }
        root.requestApplyInsets()
        handleIntent(intent)
    }

    private fun setupWindow() {
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false)
        } else {
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        }
        // Ảnh xem trước trong màn hình đa nhiệm để trống, không lộ số liệu
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)
    }

    private fun updateBarIcons() {
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
                val c = window.insetsController ?: return
                val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                c.setSystemBarsAppearance(if (night) 0 else mask, mask)
            } catch (e: Exception) {
                // chỉ là màu biểu tượng thanh trạng thái, lỗi thì bỏ qua
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateBarIcons()
    }

    // ===== Vùng an toàn: thay env(safe-area-inset-*) của iPhone =====

    private fun onInsets(top: Int, bottom: Int, left: Int, right: Int, ime: Int) {
        val d = resources.displayMetrics.density
        val minSide = (4 * d).toInt()       // màn hình ngoài của Flip bo góc lớn, chừa lề tối thiểu
        val kb = ime > bottom
        inset = intArrayOf(top, if (kb) 0 else bottom, maxOf(left, minSide), maxOf(right, minSide))
        root.setContentBottom(if (kb) ime else 0)
        for (h in listOf<Host>(tx, neko, noti)) applyInsetsTo(h)
    }

    fun insetsScript(): String {
        val d = resources.displayMetrics.density
        val a = inset
        fun css(px: Int): String = (px / d).toString() + "px"
        return "(function(){var s=document.documentElement.style;" +
            "s.setProperty('--sa-top','" + css(a[0]) + "');" +
            "s.setProperty('--sa-bottom','" + css(a[1]) + "');" +
            "s.setProperty('--sa-left','" + css(a[2]) + "');" +
            "s.setProperty('--sa-right','" + css(a[3]) + "');})();"
    }

    fun applyInsetsTo(h: Host) {
        h.eval(insetsScript())
    }

    // ===== Vòng đời =====

    override fun onResume() {
        super.onResume()
        tx.flush()
        noti.refresh()
        root.onResumeApp()
        // Nếu hệ thống đã ngắt kết nối nghe thông báo thì xin kết nối lại.
        try {
            if (isListenerEnabled()) {
                NotificationListenerService.requestRebind(ComponentName(this, NotifService::class.java))
            }
        } catch (e: Exception) {
        }
    }

    override fun onPause() {
        tx.appInactive()
        root.onPauseApp()
        super.onPause()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onDestroy() {
        if (current === this) current = null
        super.onDestroy()
    }

    // Nút Back: đóng ngăn kéo, rồi hộp thoại đang mở, rồi về tab đầu, rồi mới thu app xuống nền.
    @Suppress("OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        if (root.closeDrawer()) return
        val h = root.currentHost()
        h.web.evaluateJavascript(h.backJs()) { r ->
            if (r == null || r.trim() == "0" || r.trim() == "null") moveTaskToBack(true)
        }
    }

    // ===== Các hàm dùng chung cho các app nhỏ =====

    fun isListenerEnabled(): Boolean {
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: return false
        for (part in flat.split(":")) {
            val cn = ComponentName.unflattenFromString(part)
            if (cn != null && cn.packageName == packageName) return true
        }
        return false
    }

    fun openListenerSettings() {
        runOnUiThread {
            try {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
            } catch (e: Exception) {
            }
        }
    }

    fun openBatterySettings() {
        runOnUiThread {
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (e: Exception) {
                try {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                } catch (e2: Exception) {
                }
            }
        }
    }

    fun openFilter() {
        runOnUiThread { startActivity(Intent(this, FilterActivity::class.java)) }
    }

    /** Nút Sao lưu / Xuất: mở hộp chọn nơi lưu file (WebView không tự tải file được). */
    fun exportText(name: String, text: String, mime: String) {
        runOnUiThread {
            pendingExport = text
            val i = Intent(Intent.ACTION_CREATE_DOCUMENT)
            i.addCategory(Intent.CATEGORY_OPENABLE)
            i.type = mime
            i.putExtra(Intent.EXTRA_TITLE, name)
            try {
                startActivityForResult(i, REQ_SAVE)
            } catch (e: Exception) {
                pendingExport = null
                Toast.makeText(this, "Không mở được hộp lưu file", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun showFileChooser(callback: ValueCallback<Array<Uri>>, params: WebChromeClient.FileChooserParams): Boolean {
        chooser?.onReceiveValue(null)
        chooser = callback
        return try {
            startActivityForResult(params.createIntent(), REQ_FILE)
            true
        } catch (e: Exception) {
            chooser = null
            callback.onReceiveValue(null)
            false
        }
    }

    fun pickContact(cb: (JSONObject?) -> Unit) {
        contactCb = cb
        try {
            val i = Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)
            startActivityForResult(i, REQ_CONTACT)
        } catch (e: Exception) {
            contactCb = null
            cb(null)
        }
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            REQ_FILE -> {
                chooser?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(resultCode, data))
                chooser = null
            }
            REQ_SAVE -> {
                val uri = data?.data
                val text = pendingExport
                pendingExport = null
                if (resultCode == RESULT_OK && uri != null && text != null) {
                    try {
                        contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                        Toast.makeText(this, "Đã lưu file", Toast.LENGTH_SHORT).show()
                    } catch (e: Exception) {
                        Toast.makeText(this, "Không lưu được file", Toast.LENGTH_LONG).show()
                    }
                }
            }
            REQ_CONTACT -> {
                val cb = contactCb
                contactCb = null
                var result: JSONObject? = null
                val uri = data?.data
                if (resultCode == RESULT_OK && uri != null) {
                    try {
                        val cols = arrayOf(
                            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                            ContactsContract.CommonDataKinds.Phone.NUMBER
                        )
                        contentResolver.query(uri, cols, null, null, null)?.use { c ->
                            if (c.moveToFirst()) {
                                result = JSONObject().put("name", c.getString(0) ?: "").put("phone", c.getString(1) ?: "")
                            }
                        }
                    } catch (e: Exception) {
                    }
                }
                cb?.invoke(result)
            }
        }
    }

    // ===== Ảnh chia sẻ: đọc chữ trong ảnh rồi cho vào hàng chờ của Giao dịch như một thông báo =====

    @Suppress("DEPRECATION")
    private fun handleIntent(i: Intent?) {
        if (i == null) return
        val uris = ArrayList<Uri>()
        if (i.action == Intent.ACTION_SEND) {
            val u = i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            if (u != null) uris.add(u)
        } else if (i.action == Intent.ACTION_SEND_MULTIPLE) {
            val l = i.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
            if (l != null) uris.addAll(l)
        }
        if (uris.isEmpty()) return
        setIntent(Intent())
        root.select(0, true)
        readImages(uris)
    }

    private fun readImages(uris: List<Uri>) {
        Toast.makeText(this, "Đang đọc chữ trong ảnh…", Toast.LENGTH_SHORT).show()
        val rec = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        var left = uris.size
        var ok = 0
        var dup = 0
        for (u in uris) {
            try {
                val img = InputImage.fromFilePath(this, u)
                rec.process(img)
                    .addOnSuccessListener { r ->
                        val t = r.text.trim()
                        if (t.isNotEmpty()) {
                            if (PendingStore.appendImage(this, t)) ok++ else dup++
                        }
                    }
                    .addOnCompleteListener {
                        left--
                        if (left == 0) {
                            rec.close()
                            finishImages(ok, dup, uris.size)
                        }
                    }
            } catch (e: Exception) {
                left--
                if (left == 0) {
                    rec.close()
                    finishImages(ok, dup, uris.size)
                }
            }
        }
    }

    private fun finishImages(ok: Int, dup: Int, total: Int) {
        val msg = when {
            ok > 0 && dup > 0 -> "Đã nhận $ok/$total ảnh, bỏ qua $dup ảnh vừa gửi trong 10 phút qua"
            ok > 0 -> "Đã nhận $ok/$total ảnh"
            dup > 0 -> "Ảnh này vừa được gửi trong 10 phút qua nên bỏ qua"
            else -> "Không đọc được chữ trong ảnh"
        }
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        tx.flush()
    }
}
