package com.thothuquy.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.net.Uri
import android.util.Base64
import org.json.JSONObject
import java.io.ByteArrayOutputStream

/** App nhỏ "Lịch sử thông báo" (trước là Sổ Thông Báo / NotiLog). Thông báo do NotifService bắt trực tiếp từ hệ thống. */
class NotiHost(activity: MainActivity) : Host(activity, "lichsu.appassets.local", "lichsu") {

    override val exposeNative: Boolean get() = true

    private val sp = activity.getSharedPreferences("noti", Context.MODE_PRIVATE)

    override fun backJs(): String =
        "(function(){var m=document.getElementById('mask');if(m&&!m.hidden){m.hidden=true;return 1}" +
            "try{if(typeof open!=='undefined'&&open){A.close();return 1}}catch(e){}" +
            "try{if(tab!=='feed'){A.tab('feed');return 1}}catch(e){}return 0})()"

    /** Có thông báo mới hoặc app vừa mở lại thì bảo trang web tải lại danh sách. */
    fun refresh() {
        eval("window.onNativeRefresh && window.onNativeRefresh()")
    }

    override fun onMessage(handler: String, id: Int, msg: JSONObject) {
        if (handler != "native") return
        val cmd = msg.optString("cmd")
        io.execute {
            try {
                replyOk(id, run(cmd, msg))
            } catch (e: Exception) {
                replyErr(id, e.message ?: "error")
            }
        }
    }

    private fun run(cmd: String, m: JSONObject): Any? {
        return when (cmd) {
            "list" -> NotiStore.list(activity)
            "add" -> NotiStore.merge(activity, m.optString("items", "[]"))
            "delete" -> {
                val ids = HashSet<String>()
                val a = m.optJSONArray("ids")
                if (a != null) for (i in 0 until a.length()) ids.add(a.getString(i))
                NotiStore.delete(activity, ids)
                true
            }
            "getPrefs" -> sp.getString("prefs", null)
            "setPrefs" -> {
                sp.edit().putString("prefs", m.optString("json")).putInt("retentionDays", m.optInt("retentionDays", 0)).apply()
                true
            }
            "theme" -> true
            "share" -> {
                activity.exportText(m.optString("name", "backup.json"), m.optString("content", ""), "application/json")
                true
            }
            "http" -> {
                val url = m.optString("url")
                if (!url.startsWith("https://")) throw IllegalArgumentException("bad url")
                val r = Net.request(url, "POST", mapOf("Content-Type" to "text/plain;charset=utf-8"), m.optString("body", ""), 60000)
                JSONObject().put("status", r.first).put("text", r.second)
            }
            // Android không có Apple Intelligence: Recap AI và AI nhận giao dịch tạm bỏ qua
            "ai" -> JSONObject().put("ok", false)
            "aiStatus" -> "unsupported"
            "openURL" -> openUrl(m.optString("url"))
            "translate" -> Net.translate(m.optString("text"), m.optString("target", "vi"))
            "icon" -> iconFor(m.optString("name"), m.optString("bundle"))
            "listenerEnabled" -> activity.isListenerEnabled()
            "openListenerSettings" -> {
                activity.openListenerSettings()
                true
            }
            "openBattery" -> {
                activity.openBatterySettings()
                true
            }
            "openFilter" -> {
                activity.openFilter()
                true
            }
            else -> throw IllegalStateException("unknown cmd")
        }
    }

    /** Mở app đã gửi thông báo: "pkg:<tên gói>" mở thẳng app, còn lại mở theo địa chỉ (tg://...). */
    private fun openUrl(u: String): Boolean {
        try {
            if (u.startsWith("pkg:")) {
                val pkg = u.substring(4).substringBefore('#')
                val i = activity.packageManager.getLaunchIntentForPackage(pkg) ?: return false
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                activity.startActivity(i)
                return true
            }
            val uri = Uri.parse(u)
            val sch = uri.scheme?.lowercase() ?: return false
            if (sch in listOf("http", "https", "file", "javascript", "data")) return false
            val i = Intent(Intent.ACTION_VIEW, uri)
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            activity.startActivity(i)
            return true
        } catch (e: Exception) {
            return false
        }
    }

    /** Icon thật của app (từ tên gói), không cần mạng. Không có thì tìm theo tên hiển thị. */
    private fun iconFor(name: String, bundle: String): String {
        val pm = activity.packageManager
        val pkg = bundle.substringBefore('#').trim()
        var d: Drawable? = null
        if (pkg.isNotEmpty()) {
            try {
                d = pm.getApplicationIcon(pkg)
            } catch (e: Exception) {
            }
        }
        if (d == null && name.isNotEmpty()) {
            try {
                val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                for (ri in pm.queryIntentActivities(i, 0)) {
                    if (ri.loadLabel(pm).toString().equals(name, ignoreCase = true)) {
                        d = ri.loadIcon(pm)
                        break
                    }
                }
            } catch (e: Exception) {
            }
        }
        if (d == null) return ""
        val size = 96
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        d.setBounds(0, 0, size, size)
        d.draw(c)
        val bos = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, bos)
        return "data:image/png;base64," + Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP)
    }
}
