package com.thothuquy.app

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

/**
 * Khung app lớn "Bunny Assistant": 3 app nhỏ chồng nhau. Vuốt từ trái sang phải để kéo app trượt ra,
 * lộ ngăn kéo nền đen với 3 biểu tượng trắng ở giữa (giống bản iPhone).
 */
class RootLayout(private val activity: MainActivity, private val hosts: List<Host>) : FrameLayout(activity) {

    private val density = resources.displayMetrics.density
    private val drawerW = 92f * density
    private val slop = ViewConfiguration.get(activity).scaledTouchSlop

    private val drawer = FrameLayout(activity)
    private val content = FrameLayout(activity)
    private val shield = View(activity)
    private val cover = FrameLayout(activity)
    private val buttons = ArrayList<ImageView>()
    private val icons = intArrayOf(R.drawable.drawer_giaodich, R.drawable.drawer_tietkiem, R.drawable.drawer_lichsu)
    private val titles = arrayOf("Giao dịch", "Tiết kiệm", "Lịch sử thông báo")

    private val prefs = activity.getSharedPreferences("cfg", Context.MODE_PRIVATE)
    var selected = 0
        private set
    private var preferred = 0
    private var progress = 0f
    private var isOpen = false
    var locked = false
        private set
    private var txIsReady = false
    private var cornerPx = 0f
    private var anim: ValueAnimator? = null

    private var downX = 0f
    private var downY = 0f
    private var startProgress = 0f
    private var tracking = false
    private var dragging = false
    private var lastX = 0f
    private var lastT = 0L
    private var velX = 0f

    init {
        setBackgroundColor(Color.BLACK)
        val saved = prefs.getInt("selected", 0)
        selected = if (saved in 0..2) saved else 0
        preferred = selected

        buildDrawer()

        content.setBackgroundColor(Color.BLACK)
        content.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, cornerPx)
            }
        }
        for ((i, h) in hosts.withIndex()) {
            val w = h.create()
            w.visibility = if (i == selected) View.VISIBLE else View.GONE
            content.addView(w, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        shield.visibility = View.GONE
        shield.setOnClickListener { animateTo(0f) }
        content.addView(shield, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        cover.setBackgroundColor(Color.BLACK)
        val logo = ImageView(activity)
        logo.setImageResource(R.drawable.bunny_logo)
        logo.scaleType = ImageView.ScaleType.FIT_CENTER
        val lp = FrameLayout.LayoutParams((132 * density).toInt(), (132 * density).toInt(), Gravity.CENTER)
        cover.addView(logo, lp)
        cover.isClickable = true

        addView(drawer, FrameLayout.LayoutParams(drawerW.toInt(), ViewGroup.LayoutParams.MATCH_PARENT))
        addView(content, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        addView(cover, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        applyProgress()
        styleButtons()

        // phòng khi trang Giao dịch không báo "đã tải xong"
        Handler(Looper.getMainLooper()).postDelayed({
            if (cover.visibility == View.VISIBLE) txReady()
        }, 2500)
    }

    // ===== ngăn kéo =====

    private fun buildDrawer() {
        val list = LinearLayout(activity)
        list.orientation = LinearLayout.VERTICAL
        list.gravity = Gravity.CENTER
        for (i in 0 until 3) {
            val b = ImageView(activity)
            b.setImageResource(icons[i])
            b.scaleType = ImageView.ScaleType.FIT_CENTER
            val pad = (12 * density).toInt()
            b.setPadding(pad, pad, pad, pad)
            b.contentDescription = titles[i]
            b.setOnClickListener { select(i, true) }
            val lp = LinearLayout.LayoutParams((64 * density).toInt(), (64 * density).toInt())
            lp.topMargin = (11 * density).toInt()
            lp.bottomMargin = (11 * density).toInt()
            list.addView(b, lp)
            buttons.add(b)
        }
        drawer.addView(list, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // Bánh răng: chọn app được lưu vào Lịch sử thông báo
        val gear = TextView(activity)
        gear.text = "⚙"
        gear.textSize = 24f
        gear.setTextColor(Color.WHITE)
        gear.alpha = 0.6f
        gear.gravity = Gravity.CENTER
        gear.contentDescription = "Chọn app lưu thông báo"
        gear.setOnClickListener { activity.openFilter() }
        drawer.addView(gear, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (56 * density).toInt(), Gravity.BOTTOM).also {
            it.bottomMargin = (36 * density).toInt()
        })
    }

    private fun styleButtons() {
        for ((i, b) in buttons.withIndex()) {
            val on = i == selected
            b.alpha = if (on) 1f else 0.55f
            if (on) {
                val g = GradientDrawable()
                g.cornerRadius = 20f * density
                g.setColor(0x29FFFFFF)
                b.background = g
            } else {
                b.background = null
            }
        }
    }

    private fun applyProgress() {
        content.translationX = drawerW * progress
        cornerPx = 26f * density * progress
        content.clipToOutline = progress > 0.001f   // chỉ cắt bo góc khi ngăn kéo đang mở / kéo, lúc nghỉ thì không để WebView vẽ qua lớp cắt
        content.invalidateOutline()
        drawer.alpha = progress
        drawer.translationX = -26f * density * (1f - progress)
        shield.visibility = if (progress > 0.02f) View.VISIBLE else View.GONE
    }

    private fun animateTo(target: Float) {
        anim?.cancel()
        isOpen = target > 0.5f
        val a = ValueAnimator.ofFloat(progress, target)
        a.duration = 260
        a.interpolator = DecelerateInterpolator()
        a.addUpdateListener {
            progress = it.animatedValue as Float
            applyProgress()
        }
        a.start()
        anim = a
    }

    fun select(i: Int, user: Boolean) {
        if (i != selected) {
            hosts[selected].web.visibility = View.GONE
            selected = i
            hosts[i].web.visibility = View.VISIBLE
            if (i == 2) (hosts[2] as? NotiHost)?.refresh()
            styleButtons()
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
        if (user) {
            preferred = i
            prefs.edit().putInt("selected", i).apply()
            animateTo(0f)
        } else {
            anim?.cancel()
            isOpen = false
            progress = 0f
            applyProgress()
        }
    }

    fun closeDrawer(): Boolean {
        if (!isOpen && progress < 0.02f) return false
        animateTo(0f)
        return true
    }

    fun currentHost(): Host = hosts[selected]

    /** Khi bàn phím hiện, thu nhỏ vùng hiển thị để ô nhập không bị che. */
    fun setContentBottom(px: Int) {
        content.setPadding(0, 0, 0, px)
    }

    // ===== cử chỉ vuốt =====

    private fun allowOpen(y: Float): Boolean {
        val h = hosts[selected]
        if (h.blocked) return false                       // chạm vào ô nhập, danh sách cuộn ngang, hộp thoại...
        if (h.navTop >= 0f && y >= (h.navTop - 24f) * density) return false   // thanh menu dưới có cách vuốt riêng để đổi tab
        return true
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (locked || cover.visibility == View.VISIBLE) return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                startProgress = progress
                tracking = ev.pointerCount == 1
                dragging = false
                lastX = ev.x
                lastT = ev.eventTime
                velX = 0f
            }
            MotionEvent.ACTION_MOVE -> {
                if (tracking && !dragging) {
                    val dx = ev.x - downX
                    val dy = ev.y - downY
                    if (abs(dx) > slop && abs(dx) > abs(dy) * 1.2f) {
                        val ok = if (isOpen) true else (dx > 0f && allowOpen(downY))
                        if (ok) {
                            anim?.cancel()
                            dragging = true
                            parent?.requestDisallowInterceptTouchEvent(true)
                            return true
                        } else {
                            tracking = false
                        }
                    }
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> tracking = false
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                tracking = false
                dragging = false
            }
        }
        return false
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!dragging) return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val dt = ev.eventTime - lastT
                if (dt > 0) velX = (ev.x - lastX) / dt * 1000f
                lastX = ev.x
                lastT = ev.eventTime
                progress = (startProgress + (ev.x - downX) / drawerW).coerceIn(0f, 1f)
                applyProgress()
            }
            MotionEvent.ACTION_UP -> {
                dragging = false
                var target = if (progress > 0.5f) 1f else 0f
                if (velX > 500f * density / 2f) target = 1f else if (velX < -500f * density / 2f) target = 0f
                animateTo(target)
            }
            MotionEvent.ACTION_CANCEL -> {
                dragging = false
                animateTo(if (progress > 0.5f) 1f else 0f)
            }
        }
        return true
    }

    // ===== khoá ứng dụng: cài trong Giao dịch, áp dụng cho cả app lớn =====

    fun setLocked(on: Boolean) {
        if (on == locked) return
        locked = on
        drawer.visibility = if (on) View.GONE else View.VISIBLE
        if (on) {
            select(0, false)
        } else if (selected != preferred) {
            select(preferred, false)
        }
    }

    fun txReady() {
        txIsReady = true
        (hosts[0] as? TxHost)?.queryLock { on ->
            setLocked(on)
            hideCover()
        }
    }

    private fun hideCover() {
        cover.visibility = View.GONE
    }

    private fun showCover() {
        cover.visibility = View.VISIBLE
        cover.bringToFront()
    }

    fun onPauseApp() {
        if (!locked) showCover()
    }

    fun onResumeApp() {
        if (!txIsReady) return        // mới mở app: chờ trang Giao dịch tải xong
        (hosts[0] as? TxHost)?.appActive { lockedNow ->
            setLocked(lockedNow)
            hideCover()
        }
    }
}
