package com.studylock.app.service

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.studylock.app.MainActivity
import com.studylock.app.R
import com.studylock.app.StudyLockApplication
import com.studylock.app.data.AppPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class SleepAlarmReceiver : BroadcastReceiver() {

    companion object {
        private const val NOTIFICATION_ID_NUDGE = 1003

        fun postFunnyNudgeNotification(context: Context, message: String) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pi = PendingIntent.getActivity(
                context,
                10,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notif = NotificationCompat.Builder(context, StudyLockApplication.CHANNEL_ALERTS)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("📢 StudyLock 督学警报")
                .setContentText(message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                .setAutoCancel(true)
                .setContentIntent(pi)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build()
            nm.notify(NOTIFICATION_ID_NUDGE, notif)
            AlertSoundManager.testVibration(context)
        }
    }

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val prefs = AppPreferences(context)
                val fullSettings = prefs.getSettings()
                val sleep = fullSettings.sleepLock
                val anti = fullSettings.antiProcrastination

                when (action) {
                    Intent.ACTION_BOOT_COMPLETED -> {
                        if (sleep.enabled) {
                            SleepLockScheduler.rescheduleAlarms(context, sleep)
                            val nightKey = sleep.currentNightKey()
                            if (sleep.isInSleepWindow() && (sleep.hardcoreMode || sleep.skipTonightKey != nightKey)) {
                                FocusTimerService.startSleepLock(context)
                            }
                        }
                        if (anti.nudgeEnabled) {
                            SleepLockScheduler.rescheduleStudyNudge(context, anti)
                        }
                        if (anti.entertainmentGuardEnabled && anti.entertainmentPackages.isNotEmpty() &&
                            FocusSessionManager.state.value.phase == FocusPhase.IDLE
                        ) {
                            FocusTimerService.startGuardMonitor(context)
                        }
                    }
                    SleepLockScheduler.ACTION_REVIVE_SERVICE -> {
                        FocusTimerService.restoreOrRevive(context)
                    }
                    SleepLockScheduler.ACTION_BEDTIME_TRIGGER -> {
                        if (sleep.enabled) {
                            SleepLockScheduler.rescheduleAlarms(context, sleep)
                            val nightKey = sleep.currentNightKey()
                            if (sleep.hardcoreMode || sleep.skipTonightKey != nightKey) {
                                FocusTimerService.startSleepLock(context)
                            }
                        }
                    }
                    SleepLockScheduler.ACTION_WAKEUP_TRIGGER -> {
                        SleepLockScheduler.rescheduleAlarms(context, sleep)
                        FocusTimerService.stopSleepLockIfActive(context, isWakeup = true)
                    }
                    SleepLockScheduler.ACTION_TEMP_UNLOCK_END -> {
                        prefs.setSleepTempUnlockUntil(0L)
                        if (sleep.enabled && sleep.isInSleepWindow()) {
                            FocusTimerService.startSleepLock(context)
                        }
                    }
                    SleepLockScheduler.ACTION_STUDY_NUDGE -> {
                        if (anti.nudgeEnabled) {
                            SleepLockScheduler.rescheduleStudyNudge(context, anti)

                            // Skip disturbing the user if already studying, breaking, or in sleep lock
                            val curPhase = FocusSessionManager.state.value.phase
                            val saved = prefs.getPersistedSession()
                            val nowWall = System.currentTimeMillis()
                            val hasPersistedActiveStudy = saved != null &&
                                (saved.phaseName == FocusPhase.STUDYING.name || saved.phaseName == FocusPhase.BREAKING.name) &&
                                saved.endWallMs > nowWall
                            val isAlreadyBusy = curPhase == FocusPhase.STUDYING ||
                                curPhase == FocusPhase.BREAKING ||
                                curPhase == FocusPhase.SLEEP_LOCK ||
                                hasPersistedActiveStudy

                            if (!isAlreadyBusy) {
                                val messages = anti.buildAllNudgeMessages()
                                val msg = messages.random()
                                postFunnyNudgeNotification(context, msg)

                                // Scheme A: optionally auto-start focus lock at scheduled study time!
                                if (anti.nudgeAutoStartFocus) {
                                    FocusTimerService.startFocus(
                                        context = context,
                                        taskId = null,
                                        subjectName = "定时督学",
                                        taskTitle = msg,
                                        studyMinutes = fullSettings.studyMinutes,
                                        breakMinutes = fullSettings.breakMinutes,
                                        strictMode = fullSettings.strictMode
                                    )
                                }
                            }
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
