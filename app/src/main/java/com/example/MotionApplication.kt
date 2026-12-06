package com.example

import android.app.Application
import android.content.Context
import android.util.Log

object CrashDiagnostics {
    private const val PREFS_NAME = "motion_tv_crash_diag"
    private const val KEY_LAST_CRASH = "last_crash_trace"

    fun install(context: Context) {
        val appContext = context.applicationContext
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        if (previousHandler is MotionUncaughtHandler) return
        Thread.setDefaultUncaughtExceptionHandler(
            MotionUncaughtHandler(appContext, previousHandler),
        )
    }

    fun getLastCrashLog(context: Context): String? = runCatching {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LAST_CRASH, null)
            ?.takeIf { it.isNotBlank() }
    }.getOrNull()

    fun clearLastCrashLog(context: Context) {
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_LAST_CRASH)
                .apply()
        }
    }

    private class MotionUncaughtHandler(
        private val appContext: Context,
        private val delegate: Thread.UncaughtExceptionHandler?,
    ) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(thread: Thread, throwable: Throwable) {
            runCatching {
                val trace = buildString {
                    append("Thread: ").append(thread.name).append('\n')
                    append(Log.getStackTraceString(throwable))
                }.take(4000)
                appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_LAST_CRASH, trace)
                    .commit()
            }
            delegate?.uncaughtException(thread, throwable)
        }
    }
}

class MotionApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashDiagnostics.install(this)
    }
}
