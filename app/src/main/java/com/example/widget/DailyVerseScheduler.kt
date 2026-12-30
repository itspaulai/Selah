package com.example.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.data.SelahPreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object DailyVerseScheduler {

    const val ACTION_DAILY_VERSE_REFRESH =
        "com.example.action.DAILY_VERSE_REFRESH"

    private const val ALARM_REQUEST_CODE = 7021

    fun scheduleDailyRefresh(context: Context) {
        CoroutineScope(Dispatchers.IO).launch {
            scheduleNow(context.applicationContext)
        }
    }

    suspend fun scheduleNow(context: Context) {
        val app = context.applicationContext
        val alarm = app.getSystemService(Context.ALARM_SERVICE)
            as? AlarmManager ?: return

        val intent = Intent(app, DailyVerseBroadcastReceiver::class.java)
            .setAction(ACTION_DAILY_VERSE_REFRESH)

        val pending = PendingIntent.getBroadcast(
            app,
            ALARM_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )

        val minutes = SelahPreferencesRepository(app)
            .getSnapshot().rotationMinutes.coerceAtLeast(1)

        val triggerAt = System.currentTimeMillis() +
            WidgetVerses.millisToNextChange(minutes) + 1000L

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            !alarm.canScheduleExactAlarms()
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                alarm.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAt,
                    pending
                )
            } else {
                alarm.setWindow(
                    AlarmManager.RTC_WAKEUP,
                    triggerAt,
                    60_000L,
                    pending
                )
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            alarm.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAt,
                pending
            )
        } else {
            alarm.setExact(
                AlarmManager.RTC_WAKEUP,
                triggerAt,
                pending
            )
        }
    }
}

class DailyVerseBroadcastReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return

        val shouldRefresh = action == Intent.ACTION_DATE_CHANGED ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED ||
            action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == DailyVerseScheduler.ACTION_DAILY_VERSE_REFRESH ||
            action ==
                "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"

        if (!shouldRefresh) return

        val result = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                SelahWidgetUpdater.updateAllWidgets(context)
                DailyVerseScheduler.scheduleNow(context)
            } finally {
                result.finish()
            }
        }
    }
}