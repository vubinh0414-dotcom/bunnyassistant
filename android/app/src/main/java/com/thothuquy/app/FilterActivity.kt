package com.thothuquy.app

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView

/** Chọn app nào được lưu thông báo vào "Lịch sử thông báo". */
class FilterActivity : Activity() {

    private class Row(val pkg: String, val label: String, val icon: Drawable?)

    private val rows = ArrayList<Row>()
    private val excluded = HashSet<String>()
    private lateinit var adapter: BaseAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()

        excluded.addAll(NotiPrefs.excluded(this))
        val pm = packageManager
        val seen = HashSet<String>()
        try {
            val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            for (ri in pm.queryIntentActivities(i, 0)) {
                val p = ri.activityInfo.packageName
                if (p == packageName || !seen.add(p)) continue
                rows.add(Row(p, ri.loadLabel(pm).toString(), ri.loadIcon(pm)))
            }
        } catch (e: Exception) {
        }
        rows.sortBy { it.label.lowercase() }

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Color.WHITE)
        root.setOnApplyWindowInsetsListener { v, wi ->
            v.setPadding(0, wi.systemWindowInsetTop, 0, wi.systemWindowInsetBottom)
            wi
        }

        val title = TextView(this)
        title.text = "App được lưu vào Lịch sử thông báo"
        title.textSize = 18f
        title.setTextColor(Color.BLACK)
        title.setPadding(dp(16), dp(16), dp(16), dp(4))
        root.addView(title)

        val hint = TextView(this)
        hint.text = "Bỏ chọn app nào thì thông báo của app đó không được lưu. Thông báo đang chạy nền (nhạc, cuộc gọi, tải về) luôn bị bỏ qua."
        hint.textSize = 13f
        hint.setTextColor(Color.DKGRAY)
        hint.setPadding(dp(16), 0, dp(16), dp(8))
        root.addView(hint)

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.setPadding(dp(12), 0, dp(12), dp(8))
        val all = Button(this)
        all.text = "Chọn tất cả"
        val none = Button(this)
        none.text = "Bỏ tất cả"
        bar.addView(all)
        bar.addView(none)
        root.addView(bar)

        val list = ListView(this)
        adapter = object : BaseAdapter() {
            override fun getCount(): Int = rows.size
            override fun getItem(position: Int): Any = rows[position]
            override fun getItemId(position: Int): Long = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val r = rows[position]
                val row = LinearLayout(this@FilterActivity)
                row.orientation = LinearLayout.HORIZONTAL
                row.gravity = Gravity.CENTER_VERTICAL
                row.setPadding(dp(16), dp(8), dp(16), dp(8))
                val img = ImageView(this@FilterActivity)
                img.setImageDrawable(r.icon)
                row.addView(img, LinearLayout.LayoutParams(dp(40), dp(40)))
                val tv = TextView(this@FilterActivity)
                tv.text = r.label
                tv.textSize = 16f
                tv.setTextColor(Color.BLACK)
                val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                lp.leftMargin = dp(12)
                row.addView(tv, lp)
                val cb = CheckBox(this@FilterActivity)
                cb.isChecked = !excluded.contains(r.pkg)
                cb.isClickable = false
                cb.isFocusable = false
                row.addView(cb)
                return row
            }
        }
        list.adapter = adapter
        list.setOnItemClickListener { _, _, position, _ ->
            val p = rows[position].pkg
            if (!excluded.remove(p)) excluded.add(p)
            NotiPrefs.setExcluded(this, excluded)
            adapter.notifyDataSetChanged()
        }
        all.setOnClickListener {
            excluded.clear()
            NotiPrefs.setExcluded(this, excluded)
            adapter.notifyDataSetChanged()
        }
        none.setOnClickListener {
            for (r in rows) excluded.add(r.pkg)
            NotiPrefs.setExcluded(this, excluded)
            adapter.notifyDataSetChanged()
        }
        root.addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }
}
