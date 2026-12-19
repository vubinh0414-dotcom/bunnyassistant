package com.thothuquy.app

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/** Hiện chi tiết lỗi khi app sập, có nút sao chép và chia sẻ. */
class CrashActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val trace = intent.getStringExtra("trace") ?: "(không có nội dung lỗi)"
        val d = resources.displayMetrics.density
        val pad = (14 * d).toInt()

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Color.WHITE)
        root.setPadding(pad, pad * 2, pad, pad)

        val title = TextView(this)
        title.text = "Bunny Assistant bị lỗi. Chụp màn hình này gửi lại để sửa."
        title.textSize = 16f
        title.setTextColor(Color.BLACK)
        title.typeface = Typeface.DEFAULT_BOLD
        root.addView(title)

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        val copy = Button(this)
        copy.text = "Sao chép"
        copy.setOnClickListener {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("lỗi", trace))
            Toast.makeText(this, "Đã sao chép", Toast.LENGTH_SHORT).show()
        }
        val share = Button(this)
        share.text = "Chia sẻ"
        share.setOnClickListener {
            val i = Intent(Intent.ACTION_SEND)
            i.type = "text/plain"
            i.putExtra(Intent.EXTRA_TEXT, trace)
            startActivity(Intent.createChooser(i, "Gửi lỗi"))
        }
        val close = Button(this)
        close.text = "Đóng"
        close.setOnClickListener { finish() }
        bar.addView(copy)
        bar.addView(share)
        bar.addView(close)
        root.addView(bar)

        val tv = TextView(this)
        tv.text = trace
        tv.textSize = 11f
        tv.typeface = Typeface.MONOSPACE
        tv.setTextColor(Color.DKGRAY)
        tv.setTextIsSelectable(true)
        val sv = ScrollView(this)
        sv.addView(tv)
        root.addView(sv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }
}
