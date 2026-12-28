package com.studylock.app.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.studylock.app.data.AntiProcrastinationSettings
import com.studylock.app.data.SleepLockSettings
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

object SleepLockScheduler {

    const val ACTION_BEDTIME_TRIGGER = "com.studylock.app.action.SLEEP_BEDTIME_TRIGGER"
    const val ACTION_WAKEUP_TRIGGER = "com.studylock.app.action.SLEEP_WAKEUP_TRIGGER"
    const val ACTION_TEMP_UNLOCK_END = "com.studylock.app.action.SLEEP_TEMP_UNLOCK_END"
    const val ACTION_REVIVE_SERVICE = "com.studylock.app.action.REVIVE_SERVICE"
    const val ACTION_STUDY_NUDGE = "com.studylock.app.action.STUDY_NUDGE"

    private const val RC_BEDTIME = 3001
    private const val RC_WAKEUP = 3002
    private const val RC_TEMP_UNLOCK = 3003
    private const val RC_REVIVE = 3004
    private const val RC_STUDY_NUDGE = 3005

    fun rescheduleAlarms(context: Context, settings: SleepLockSettings) {
        cancelSleepAlarms(context)
        if (!settings.enabled) return

        val now = LocalDateTime.now()
        val zone = ZoneId.systemDefault()

        val nextBedMs = settings.nextBedDateTime(now).atZone(zone).toInstant().toEpochMilli()
        val nextWakeMs = settings.nextWakeDateTime(now).atZone(zone).toInstant().toEpochMilli()

        scheduleWallAlarm(context, nextBedMs, ACTION_BEDTIME_TRIGGER, RC_BEDTIME)
        scheduleWallAlarm(context, nextWakeMs, ACTION_WAKEUP_TRIGGER, RC_WAKEUP)
    }

    fun rescheduleStudyNudge(context: Context, settings: AntiProcrastinationSettings) {
        cancelStudyNudge(context)
        if (!settings.nudgeEnabled || settings.nudgeTimes.isEmpty()) return

        val now = LocalDateTime.now()
        val zone = ZoneId.systemDefault()
        val nextTrigger = settings.nudgeTimes.mapNotNull { str ->
            val parts = str.split(":")
            if (parts.size != 2) return@mapNotNull null
            val h = parts[0].toIntOrNull()?.coerceIn(0, 23) ?: return@mapNotNull null
            val m = parts[1].toIntOrNull()?.coerceIn(0, 59) ?: return@mapNotNull null
            val candidate = now.toLocalDate().atTime(LocalTime.of(h, m))
            if (candidate.isAfter(now.plusSeconds(15))) candidate else candidate.plusDays(1)
        }.minOrNull() ?: return

        val triggerMs = nextTrigger.atZone(zone).toInstant().toEpochMilli()
        scheduleWallAlarm(context, triggerMs, ACTION_STUDY_NUDGE, RC_STUDY_NUDGE)
    }

    fun scheduleTempUnlockEnd(context: Context, endWallMs: Long) {
        scheduleWallAlarm(context, endWallMs, ACTION_TEMP_UNLOCK_END, RC_TEMP_UNLOCK)
    }

    fun scheduleServiceRevive(context: Context, delayMs: Long = 1500L) {
        scheduleWallAlarm(context, System.currentTimeMillis() + delayMs, ACTION_REVIVE_SERVICE, RC_REVIVE)
    }

    fun cancelAll(context: Context) {
        cancelSleepAlarms(context)
        cancelStudyNudge(context)
    }

    fun cancelSleepAlarms(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        runCatching { am.cancel(buildReceiverPendingIntent(context, ACTION_BEDTIME_TRIGGER, RC_BEDTIME)) }
        runCatching { am.cancel(buildReceiverPendingIntent(context, ACTION_WAKEUP_TRIGGER, RC_WAKEUP)) }
        runCatching { am.cancel(buildReceiverPendingIntent(context, ACTION_TEMP_UNLOCK_END, RC_TEMP_UNLOCK)) }
    }

    fun cancelStudyNudge(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        runCatching { am.cancel(buildReceiverPendingIntent(context, ACTION_STUDY_NUDGE, RC_STUDY_NUDGE)) }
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
