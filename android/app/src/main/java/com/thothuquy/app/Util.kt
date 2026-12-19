package com.thothuquy.app

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Chuyển giá trị Kotlin thành chữ JavaScript để gửi về trang web. */
object Js {
    fun lit(v: Any?): String = when (v) {
        null -> "null"
        is String -> JSONObject.quote(v)
        is Boolean -> v.toString()
        is Int -> v.toString()
        is Long -> v.toString()
        is Double -> v.toString()
        is JSONObject -> v.toString()
        is JSONArray -> v.toString()
        else -> JSONObject.quote(v.toString())
    }
}

object Net {
    /** Gọi mạng đồng bộ (chạy trong luồng nền). Trả về (mã HTTP, nội dung). */
    fun request(url: String, method: String, headers: Map<String, String>, body: String?, timeoutMs: Int): Pair<Int, String> {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = timeoutMs
            c.readTimeout = timeoutMs
            c.instanceFollowRedirects = true
            for ((k, v) in headers) c.setRequestProperty(k, v)
            if (body != null && body.isNotEmpty()) {
                c.doOutput = true
                c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = c.responseCode
            val stream = if (code >= 400) c.errorStream else c.inputStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            return Pair(code, text)
        } finally {
            c.disconnect()
        }
    }

    /** Dịch bằng máy chủ dịch của Google (giống bản iPhone). */
    fun translate(text: String, target: String): String {
        val src = text.trim().take(2000)
        if (src.isEmpty()) return ""
        val tl = if (target == "en") "en" else "vi"
        val enc = java.net.URLEncoder.encode(src, "UTF-8")
        val r = request(
            "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$tl&dt=t",
            "POST", mapOf("Content-Type" to "application/x-www-form-urlencoded; charset=utf-8"), "q=$enc", 20000
        )
        val root = JSONArray(r.second)
        val segs = root.getJSONArray(0)
        val sb = StringBuilder()
        for (i in 0 until segs.length()) {
            val seg = segs.optJSONArray(i) ?: continue
            sb.append(seg.optString(0, ""))
        }
        val out = sb.toString()
        if (out.isEmpty()) throw IllegalStateException("empty")
        return out
    }
}
