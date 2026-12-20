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

    private const val UA = "Mozilla/5.0 (Linux; Android 15; SM-S938B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Mobile Safari/537.36"

    private fun parseTranslate(body: String): String {
        val segs = JSONArray(body).getJSONArray(0)
        val sb = StringBuilder()
        for (i in 0 until segs.length()) {
            val seg = segs.optJSONArray(i) ?: continue
            sb.append(seg.optString(0, ""))
        }
        return sb.toString()
    }

    /** Dịch bằng máy chủ dịch của Google (giống bản iPhone). Thử POST rồi GET, kèm User-Agent như trình duyệt. */
    fun translate(text: String, target: String): String {
        val src = text.trim().take(2000)
        if (src.isEmpty()) return ""
        val tl = if (target == "en") "en" else "vi"
        val base = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=" + tl + "&dt=t"
        var lastErr = "không rõ"
        for (attempt in 0..1) {
            try {
                val r = if (attempt == 0) {
                    request(
                        base, "POST",
                        mapOf("User-Agent" to UA, "Accept" to "*/*", "Content-Type" to "application/x-www-form-urlencoded; charset=utf-8"),
                        "q=" + java.net.URLEncoder.encode(src, "UTF-8"), 20000
                    )
                } else {
                    request(
                        base + "&q=" + java.net.URLEncoder.encode(src.take(1200), "UTF-8"), "GET",
                        mapOf("User-Agent" to UA, "Accept" to "*/*"), null, 20000
                    )
                }
                if (r.first != 200) {
                    lastErr = "HTTP " + r.first
                    continue
                }
                val out = parseTranslate(r.second)
                if (out.isNotEmpty()) return out
                lastErr = "trống"
            } catch (e: Exception) {
                lastErr = e.javaClass.simpleName + " " + (e.message ?: "")
            }
        }
        throw IllegalStateException(lastErr)
    }
}
