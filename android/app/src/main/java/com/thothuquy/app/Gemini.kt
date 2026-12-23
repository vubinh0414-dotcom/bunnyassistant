package com.thothuquy.app

import org.json.JSONArray
import org.json.JSONObject

/** Gọi Gemini (Google) bằng khóa API của người dùng: tóm tắt thông báo chưa đọc, Recap thống kê, nhận xét thu chi. */
object Gemini {

    // Lớp bảo vệ thứ hai ở phía app: dù giao diện đã lọc, mọi dòng có dấu hiệu OTP vẫn bị xoá trước khi gửi đi.
    private val OTP = Regex(
        "\\botp\\b|mã\\s*(xác\\s*(thực|nhận|minh)|bảo\\s*mật|đăng\\s*nhập|kích\\s*hoạt|một\\s*lần)|mật\\s*khẩu\\s*(dùng\\s*)?một\\s*lần|" +
            "verification\\s*code|security\\s*code|one[- ]?time|pass\\s*code|passcode|login\\s*code",
        RegexOption.IGNORE_CASE
    )
    private val LONG_DIGITS = Regex("\\d{9,}")   // số tài khoản, số thẻ

    fun sanitize(text: String): String {
        val kept = ArrayList<String>()
        for (line in text.split("\n")) {
            if (OTP.containsMatchIn(line)) continue
            kept.add(LONG_DIGITS.replace(line, "•••"))
        }
        return kept.joinToString("\n")
    }

    private fun fail(msg: String): JSONObject = JSONObject().put("ok", false).put("error", msg)

    fun call(m: JSONObject): JSONObject {
        val key = m.optString("key").trim()
        if (key.isEmpty()) return fail("nokey")
        var model = m.optString("model").trim()
        if (model.isEmpty()) model = "gemini-2.5-flash"
        if (!Regex("^[A-Za-z0-9._-]+$").matches(model)) return fail("tên mô hình không hợp lệ")
        val prompt = sanitize(m.optString("prompt"))
        if (prompt.isBlank()) return fail("không có nội dung để gửi")
        val system = m.optString("system")

        val body = JSONObject()
        if (system.isNotEmpty()) {
            body.put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
        }
        body.put(
            "contents",
            JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", prompt))))
        )
        body.put("generationConfig", JSONObject().put("temperature", 0.3).put("maxOutputTokens", 1500))

        val r = Net.request(
            "https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent",
            "POST",
            mapOf("Content-Type" to "application/json", "x-goog-api-key" to key),
            body.toString(),
            60000
        )
        val j = try {
            JSONObject(r.second)
        } catch (e: Exception) {
            return fail("HTTP " + r.first)
        }
        if (r.first != 200) {
            val msg = j.optJSONObject("error")?.optString("message") ?: ("HTTP " + r.first)
            return fail(msg.take(200))
        }
        val parts = j.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
        val sb = StringBuilder()
        if (parts != null) {
            for (i in 0 until parts.length()) sb.append(parts.optJSONObject(i)?.optString("text", "") ?: "")
        }
        val text = sb.toString().trim()
        if (text.isEmpty()) return fail("Gemini không trả nội dung (có thể bị chặn)")
        return JSONObject().put("ok", true).put("text", text)
    }
}
