package com.example.widget

import com.example.data.SelahPreferencesRepository
import kotlinx.coroutines.runBlocking
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Calendar

object DailyVerseScheduler {

    const val ACTION_DAILY_VERSE_REFRESH = "com.example.action.DAILY_VERSE_REFRESH"
    private const val ALARM_REQUEST_CODE = 7021

    fun scheduleDailyRefresh(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(context, DailyVerseBroadcastReceiver::class.java).apply {
            action = ACTION_DAILY_VERSE_REFRESH
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            ALARM_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val minutes = runBlocking {
            SelahPreferencesRepository(context.applicationContext).getSnapshot().rotationMinutes
        }
        // Неточный будильник без разрешений: Android может задержать смену на несколько минут.
        alarmManager.setWindow(
            AlarmManager.RTC,
            System.currentTimeMillis() + WidgetVerses.millisToNextChange(minutes) + 1000,
            60_000L,
            pendingIntent
        )
    }
}

class DailyVerseBroadcastReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_DATE_CHANGED ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED ||
            action == DailyVerseScheduler.ACTION_DAILY_VERSE_REFRESH
        ) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    SelahWidgetUpdater.updateAllWidgets(context)
                    DailyVerseScheduler.scheduleDailyRefresh(context)
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }
}
