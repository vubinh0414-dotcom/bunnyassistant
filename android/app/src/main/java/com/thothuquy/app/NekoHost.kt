package com.thothuquy.app

import android.view.HapticFeedbackConstants
import org.json.JSONObject
import java.io.File

/** App nhỏ "Tiết kiệm" (trước là Mèo tiết kiệm / NekoSave). */
class NekoHost(activity: MainActivity) : Host(activity, "tietkiem.appassets.local", "tietkiem") {

    override val exposeNeko: Boolean get() = true

    private fun stateFile() = File(activity.filesDir, "state.json")

    /** Bản lưu dự phòng ngoài bộ nhớ của WebView, trang web đọc lại khi bộ nhớ web bị dọn. */
    override val headScript: String
        get() {
            var restore = "{}"
            try {
                val t = stateFile().readText()
                JSONObject(t)
                restore = t.replace("</", "<\\/")
            } catch (e: Exception) {
            }
            return "window.NEKO={name:" + Js.lit("Tiết kiệm") + ",restore:" + restore + "};"
        }

    override fun backJs(): String =
        "(function(){var d=document.getElementById('dlg');if(d&&d.open){d.close();return 1}" +
            "try{if(tab!=='home'){go('home');return 1}}catch(e){}return 0})()"

    override fun onMessage(handler: String, id: Int, msg: JSONObject) {
        if (handler != "neko") return
        when (msg.optString("op")) {
            "http" -> http(id, msg)
            "persist" -> io.execute {
                try {
                    stateFile().writeText(msg.opt("data")?.toString() ?: "{}")
                    replyOk(id, true)
                } catch (e: Exception) {
                    replyErr(id, "không lưu được")
                }
            }
            "contact" -> activity.runOnUiThread {
                activity.pickContact { o ->
                    replyOk(id, o ?: JSONObject().put("name", "").put("phone", ""))
                }
            }
            "share" -> {
                activity.exportText(msg.optString("name", "neko.json"), msg.optString("text", ""), "application/json")
                replyOk(id, true)
            }
            "haptic" -> {
                activity.runOnUiThread { web.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
                replyOk(id, true)
            }
            "theme" -> replyOk(id, true)
            else -> replyErr(id, "unknown op")
        }
    }

    /** Gọi mạng (Apps Script, giá coin, giá vàng) không dính CORS. */
    private fun http(id: Int, m: JSONObject) {
        val s = m.optString("url")
        if (!s.startsWith("https://")) {
            replyErr(id, "địa chỉ không hợp lệ")
            return
        }
        val host = try {
            java.net.URI(s).host ?: ""
        } catch (e: Exception) {
            ""
        }
        val allowed = listOf("api.coingecko.com", "api.coinbase.com", "giavang.org", "script.google.com", "script.googleusercontent.com")
        if (host !in allowed) {
            replyErr(id, "địa chỉ không được phép")
            return
        }
        val headers = HashMap<String, String>()
        val h = m.optJSONObject("headers")
        if (h != null) {
            val ks = h.keys()
            while (ks.hasNext()) {
                val k = ks.next()
                headers[k] = h.optString(k)
            }
        }
        if (host == "giavang.org") headers["User-Agent"] = "Mozilla/5.0 (Linux; Android 15)"
        val method = m.optString("method", "GET").uppercase()
        val body = if (m.has("body") && !m.isNull("body")) m.optString("body") else null
        io.execute {
            try {
                val r = Net.request(s, method, headers, body, 25000)
                replyOk(id, JSONObject().put("status", r.first).put("body", r.second))
            } catch (e: Exception) {
                replyErr(id, "không có mạng hoặc máy chủ không trả lời")
            }
        }
    }
}
