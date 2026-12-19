package com.thothuquy.app

import android.app.Application
import android.content.Intent
import android.os.Process
import java.io.PrintWriter
import java.io.StringWriter
import kotlin.system.exitProcess

/**
 * Khi app sập, thay vì chỉ hiện "ứng dụng có lỗi", mở màn hình CrashActivity (chạy ở tiến trình riêng)
 * hiện chi tiết lỗi để chụp màn hình gửi lại.
 */
class BunnyApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val old = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                val sw = StringWriter()
                e.printStackTrace(PrintWriter(sw))
                val text = "Luồng: " + t.name + "\nAndroid " + android.os.Build.VERSION.RELEASE +
                    " (API " + android.os.Build.VERSION.SDK_INT + "), " + android.os.Build.MODEL + "\n\n" + sw.toString()
                val i = Intent(this, CrashActivity::class.java)
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                i.putExtra("trace", text.take(60000))
                startActivity(i)
                Thread.sleep(400)
                Process.killProcess(Process.myPid())
                exitProcess(10)
            } catch (x: Throwable) {
                old?.uncaughtException(t, e)
            }
        }
    }
}
