package com.studylock.app.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.studylock.app.data.SleepLockSettings
import java.time.LocalDateTime
import java.time.ZoneId

object SleepLockScheduler {

    const val ACTION_BEDTIME_TRIGGER = "com.studylock.app.action.SLEEP_BEDTIME_TRIGGER"
    const val ACTION_WAKEUP_TRIGGER = "com.studylock.app.action.SLEEP_WAKEUP_TRIGGER"
    const val ACTION_TEMP_UNLOCK_END = "com.studylock.app.action.SLEEP_TEMP_UNLOCK_END"

    private const val RC_BEDTIME = 3001
    private const val RC_WAKEUP = 3002
    private const val RC_TEMP_UNLOCK = 3003

    fun rescheduleAlarms(context: Context, settings: SleepLockSettings) {
        cancelAll(context)
        if (!settings.enabled) return

        val now = LocalDateTime.now()
        val zone = ZoneId.systemDefault()

        val nextBedMs = settings.nextBedDateTime(now).atZone(zone).toInstant().toEpochMilli()
        val nextWakeMs = settings.nextWakeDateTime(now).atZone(zone).toInstant().toEpochMilli()

        scheduleWallAlarm(context, nextBedMs, ACTION_BEDTIME_TRIGGER, RC_BEDTIME)
        scheduleWallAlarm(context, nextWakeMs, ACTION_WAKEUP_TRIGGER, RC_WAKEUP)
    }

    fun scheduleTempUnlockEnd(context: Context, endWallMs: Long) {
        scheduleWallAlarm(context, endWallMs, ACTION_TEMP_UNLOCK_END, RC_TEMP_UNLOCK)
    }

    fun cancelAll(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        runCatching { am.cancel(buildReceiverPendingIntent(context, ACTION_BEDTIME_TRIGGER, RC_BEDTIME)) }
        runCatching { am.cancel(buildReceiverPendingIntent(context, ACTION_WAKEUP_TRIGGER, RC_WAKEUP)) }
        runCatching { am.cancel(buildReceiverPendingIntent(context, ACTION_TEMP_UNLOCK_END, RC_TEMP_UNLOCK)) }
    }

    private fun scheduleWallAlarm(context: Context, triggerAtWallMs: Long, action: String, requestCode: Int) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = buildReceiverPendingIntent(context, action, requestCode)
        runCatching {
            val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                am.canScheduleExactAlarms()
            } else {
                true
            }
            if (canExact) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtWallMs, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtWallMs, pi)
            }
        }
    }

    private fun buildReceiverPendingIntent(context: Context, action: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, SleepAlarmReceiver::class.java).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
