package com.thothuquy.app

import android.app.Notification
import android.os.Process
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import org.json.JSONObject
import java.util.UUID

/**
 * Bắt thông báo của máy:
 * - mọi app (trừ app bị loại ở nút bánh răng) đều vào "Lịch sử thông báo",
 * - app nào được chọn trong Rule của "Giao dịch" thì còn gửi sang Giao dịch như bản Android cũ.
 * Thông báo từ hồ sơ khác (hồ sơ công việc / Thư mục bảo mật) được đánh dấu "gói#work".
 */
class NotifService : NotificationListenerService() {

    companion object {
        private val recent = LinkedHashSet<String>()
        private val SKIP_CATEGORIES = setOf(
            Notification.CATEGORY_TRANSPORT, Notification.CATEGORY_PROGRESS, Notification.CATEGORY_CALL,
            Notification.CATEGORY_SERVICE, Notification.CATEGORY_STATUS, Notification.CATEGORY_NAVIGATION
        )
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        try {
            val pkg = sbn.packageName ?: return
            if (pkg == packageName) return
            // Thông báo từ không gian khác: Dual Messenger (user 95-99), Thư mục bảo mật Samsung (user 150-160), còn lại là hồ sơ công việc
            val uid = sbn.userId
            val kind = when {
                sbn.user == Process.myUserHandle() -> ""
                uid in 95..99 -> "dual"
                uid in 150..160 -> "secure"
                else -> "work"
            }
            val appId = if (kind.isNotEmpty()) "$pkg#work" else pkg
            val n = sbn.notification ?: return
            if ((n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return

            val ex = n.extras
            val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim() ?: ""
            val sub = ex.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim() ?: ""
            val big = ex.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim() ?: ""
            val small = ex.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim() ?: ""
            var lines = ""
            val arr = ex.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            if (arr != null && arr.isNotEmpty()) lines = arr.joinToString("\n") { it.toString().trim() }
            var body = if (big.isNotEmpty()) big else if (small.isNotEmpty()) small else lines
            var subLine = sub
            // Telegram hay gửi cả bản 1 dòng lẫn bản nhiều dòng của cùng một tin: bỏ phần lặp, giữ bản đầy đủ
            val fs = subLine.replace(Regex("\\s+"), " ").trim().lowercase()
            val fb = body.replace(Regex("\\s+"), " ").trim().lowercase()
            if (fs.isNotEmpty() && fb.isNotEmpty()) {
                if (fs == fb || fb.contains(fs)) subLine = "" else if (fs.contains(fb)) body = ""
            }
            val text = listOf(title, body).filter { it.isNotEmpty() }.joinToString("\n")
            if (text.isEmpty()) return

            // Cùng một thông báo bị cập nhật nhiều lần thì chỉ lấy một lần.
            val key = appId + "|" + sbn.key + "|" + text
            synchronized(recent) {
                if (!recent.add(key)) return
                if (recent.size > 300) recent.remove(recent.first())
            }

            var label = pkg
            try {
                label = packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
            } catch (e: Exception) {
            }

            // 1. Giao dịch (như cũ): chỉ app được chọn trong Rule
            if (Prefs.watched(this).contains(appId)) {
                PendingStore.appendNotification(this, text, appId, label)
            }

            // 2. Lịch sử thông báo: mọi app trừ app bị loại và thông báo nền / tiến trình
            var saved = false
            val ongoing = (n.flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE)) != 0
            val skipCat = n.category != null && SKIP_CATEGORIES.contains(n.category)
            if (!ongoing && !skipCat && !NotiPrefs.excluded(this).contains(pkg)) {
                val o = JSONObject()
                o.put("id", UUID.randomUUID().toString())
                o.put("app", label)
                o.put("title", title)
                o.put("sub", subLine)
                o.put("body", body)
                o.put("ts", sbn.postTime)
                o.put("bundle", if (kind.isNotEmpty()) "$pkg#$kind" else pkg)   // hậu tố #dual / #secure / #work để giao diện vẽ huy hiệu
                saved = NotiStore.addLive(this, o)
            }

            val act = MainActivity.current
            if (act != null) {
                act.runOnUiThread {
                    try {
                        act.tx.flush()
                        if (saved) act.noti.refresh()
                    } catch (e: Exception) {
                    }
                }
            }
        } catch (e: Exception) {
        }
    }
}
