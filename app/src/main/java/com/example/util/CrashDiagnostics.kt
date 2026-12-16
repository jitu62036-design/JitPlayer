package com.example.util

import android.content.Context
import android.os.Build
import android.util.Log
import com.example.BuildConfig
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Lightweight crash diagnostics logger that writes fatal stack traces to app-private storage
 * before delegating to the system default uncaught exception handler.
 */
object CrashDiagnostics {

    private const val TAG = "AuraPlayCrash"
    private const val LOG_DIR = "crash_logs"
    private const val LOG_FILE = "last_crash.log"
    private const val MAX_LOG_CHARS = 32_768

    @Volatile
    private var installed = false

    fun install(context: Context) {
        if (installed) return
        synchronized(this) {
            if (installed) return
            val appContext = context.applicationContext
            val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                runCatching {
                    recordCrash(appContext, thread.name, throwable)
                }
                previousHandler?.uncaughtException(thread, throwable)
            }
            installed = true
        }
    }

    fun recordNonFatal(context: Context, source: String, throwable: Throwable) {
        Log.w(TAG, "Non-fatal error in $source: ${throwable.message}", throwable)
        runCatching {
            val dir = File(context.applicationContext.filesDir, LOG_DIR).apply {
                if (!exists()) mkdirs()
            }
            val file = File(dir, "non_fatal.log")
            val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            val entry = "[$timestamp] $source: ${throwable::class.java.simpleName}: ${throwable.message}\n"
            if (file.exists() && file.length() > MAX_LOG_CHARS) {
                file.writeText(entry)
            } else {
                file.appendText(entry)
            }
        }
    }

    fun readLastCrash(context: Context): String? {
        return runCatching {
            val file = File(File(context.applicationContext.filesDir, LOG_DIR), LOG_FILE)
            if (file.exists()) file.readText().take(MAX_LOG_CHARS) else null
        }.getOrNull()
    }

    private fun recordCrash(context: Context, threadName: String, throwable: Throwable) {
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val payload = buildString {
            appendLine("Timestamp: $timestamp")
            appendLine("App: ${BuildConfig.APPLICATION_ID} v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}) ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Thread: $threadName")
            appendLine(sw.toString())
        }.take(MAX_LOG_CHARS)

        Log.e(TAG, payload)
        val dir = File(context.filesDir, LOG_DIR).apply {
            if (!exists()) mkdirs()
        }
        File(dir, LOG_FILE).writeText(payload)
    }
}
