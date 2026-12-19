package com.thothuquy.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Kho "Lịch sử thông báo": file notifications.json trong máy, cùng cấu trúc với bản iPhone. */
object NotiStore {
    private val lock = Any()

    private fun file(ctx: Context) = File(ctx.filesDir, "notifications.json")

    private fun read(ctx: Context): JSONArray {
        val f = file(ctx)
        if (!f.exists()) return JSONArray()
        return try {
            JSONArray(f.readText())
        } catch (e: Exception) {
            // file hỏng: để lại bản sao thay vì ghi đè mất dữ liệu
            f.renameTo(File(ctx.filesDir, "corrupt-" + System.currentTimeMillis() + ".json"))
            JSONArray()
        }
    }

    private fun write(ctx: Context, a: JSONArray) {
        val tmp = File(ctx.filesDir, "notifications.json.tmp")
        tmp.writeText(a.toString())
        tmp.renameTo(file(ctx))
    }

    private fun pruned(ctx: Context, a: JSONArray): JSONArray {
        val days = ctx.getSharedPreferences("noti", Context.MODE_PRIVATE).getInt("retentionDays", 0)   // 0 = vĩnh viễn
        if (days <= 0) return a
        val limit = System.currentTimeMillis() - days * 86400000L
        val out = JSONArray()
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            if (o.optLong("ts") >= limit) out.put(o)
        }
        return out
    }

    fun list(ctx: Context): String {
        synchronized(lock) {
            val all = read(ctx)
            val kept = pruned(ctx, all)
            if (kept.length() != all.length()) write(ctx, kept)
            return kept.toString()
        }
    }

    /** Thêm 1 thông báo mới bắt được từ hệ thống. Trả về false nếu trùng với thông báo vừa lưu. */
    fun addLive(ctx: Context, item: JSONObject): Boolean {
        synchronized(lock) {
            val all = read(ctx)
            val start = maxOf(0, all.length() - 10)
            for (i in start until all.length()) {
                val o = all.getJSONObject(i)
                if (o.optString("app") == item.optString("app") &&
                    o.optString("title") == item.optString("title") &&
                    o.optString("sub") == item.optString("sub") &&
                    o.optString("body") == item.optString("body") &&
                    Math.abs(o.optLong("ts") - item.optLong("ts")) < 3000
                ) return false
            }
            all.put(item)
            write(ctx, pruned(ctx, all))
            return true
        }
    }

    fun merge(ctx: Context, itemsJson: String): Int {
        synchronized(lock) {
            val all = read(ctx)
            val ids = HashSet<String>()
            for (i in 0 until all.length()) ids.add(all.getJSONObject(i).optString("id"))
            val add = JSONArray(itemsJson)
            var n = 0
            for (i in 0 until add.length()) {
                val o = add.getJSONObject(i)
                val id = o.optString("id")
                if (id.isNotEmpty() && ids.add(id)) {
                    all.put(o)
                    n++
                }
            }
            write(ctx, pruned(ctx, all))
            return n
        }
    }

    fun delete(ctx: Context, ids: Set<String>) {
        synchronized(lock) {
            val all = read(ctx)
            val out = JSONArray()
            for (i in 0 until all.length()) {
                val o = all.getJSONObject(i)
                if (!ids.contains(o.optString("id"))) out.put(o)
            }
            write(ctx, out)
        }
    }
}
