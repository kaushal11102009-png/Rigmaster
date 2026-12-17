package com.rigmaster.app

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.io.File

/** Keeps the reason of the last crash so it can be shown (and screenshotted) on the next start. */
object CrashReport {
    fun install(context: Context) {
        val file = File(context.filesDir, "crash.txt")
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        if (previous is Handler) return
        Thread.setDefaultUncaughtExceptionHandler(Handler(file, previous))
    }

    private class Handler(val file: File, val next: Thread.UncaughtExceptionHandler?) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(thread: Thread, error: Throwable) {
            runCatching { file.writeText(error.stackTraceToString().take(3000)) }
            next?.uncaughtException(thread, error)
        }
    }

    /** Returns the last crash once, or null. */
    fun take(context: Context): String? {
        val file = File(context.filesDir, "crash.txt")
        if (file.exists()) {
            val text = file.readText()
            file.delete()
            return text
        }
        if (Build.VERSION.SDK_INT < 30) return null
        val exit = context.getSystemService(ActivityManager::class.java)
            .getHistoricalProcessExitReasons(null, 0, 1).firstOrNull() ?: return null
        val prefs = context.getSharedPreferences("crash", Context.MODE_PRIVATE)
        if (exit.timestamp <= prefs.getLong("seen", 0)) return null
        prefs.edit().putLong("seen", exit.timestamp).apply()
        val reason = when (exit.reason) {
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "Native crash"
            ApplicationExitInfo.REASON_LOW_MEMORY -> "Closed by Android: low memory"
            ApplicationExitInfo.REASON_ANR -> "App stopped responding"
            else -> return null
        }
        return "$reason\n${exit.description ?: ""}"
    }
}
