package com.example

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import android.widget.Toast
import androidx.annotation.RequiresApi
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** ВРЕМЕННАЯ диагностика, не коммитить: отчёт о вылете сразу копируется в буфер обмена. */
object CrashLog {
    private fun pending(context: Context) = File(context.filesDir, "last_crash.txt")

    fun install(context: Context) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val text = report(context, "thread ${thread.name}\n\n${error.stackTraceToString()}")
                pending(context).writeText(text)
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /** При запуске: копирует отчёт ещё раз либо сообщает о зависании или нативном падении. */
    fun reportPrevious(context: Context) {
        runCatching {
            val file = pending(context)
            if (file.exists()) {
                copy(context, file.readText())
                file.delete()
                toast(context)
            } else if (Build.VERSION.SDK_INT >= 30) {
                reportExit(context)
            }
        }
    }

    @RequiresApi(30)
    private fun reportExit(context: Context) {
        val info = context.getSystemService(ActivityManager::class.java)
            .getHistoricalProcessExitReasons(context.packageName, 0, 1).firstOrNull() ?: return
        val hard = info.reason == ApplicationExitInfo.REASON_ANR ||
            info.reason == ApplicationExitInfo.REASON_CRASH_NATIVE ||
            info.reason == ApplicationExitInfo.REASON_INITIALIZATION_FAILURE ||
            info.reason == ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE
        val seen = context.getSharedPreferences("crash_log", Context.MODE_PRIVATE)
        if (!hard || seen.getLong("seen", 0L) == info.timestamp) return
        seen.edit().putLong("seen", info.timestamp).apply()
        val trace = if (info.reason == ApplicationExitInfo.REASON_ANR) {
            info.traceInputStream?.bufferedReader()?.use { it.readText() }.orEmpty()
        } else ""
        report(context, "exit reason ${info.reason} (${info.description}), ${Date(info.timestamp)}\n\n$trace")
        toast(context)
    }

    private fun report(context: Context, body: String): String {
        val time = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())
        var text = "Selah, Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}), " +
            "${Build.MANUFACTURER} ${Build.MODEL}\n$time, $body"
        if (text.length > 20000) text = text.take(12000) + "\n...\n" + text.takeLast(8000)
        Log.e("SelahCrash", text)
        runCatching { copy(context, text) }
        runCatching { saveToDownloads(context, "selah-crash-$time.txt", text) }
        return text
    }

    private fun copy(context: Context, text: String) {
        context.getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText("Selah crash", text))
    }

    private fun toast(context: Context) {
        Toast.makeText(context, "Отчёт о вылете скопирован", Toast.LENGTH_LONG).show()
    }

    private fun saveToDownloads(context: Context, name: String, text: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        }
        val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return
        context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) }
    }
}
