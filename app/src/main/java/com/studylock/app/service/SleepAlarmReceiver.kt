package com.studylock.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.studylock.app.data.AppPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class SleepAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val prefs = AppPreferences(context)
                val settings = prefs.getSettings().sleepLock
                when (action) {
                    Intent.ACTION_BOOT_COMPLETED -> {
                        if (settings.enabled) {
                            SleepLockScheduler.rescheduleAlarms(context, settings)
                            val nightKey = settings.currentNightKey()
                            if (settings.isInSleepWindow() && settings.skipTonightKey != nightKey) {
                                FocusTimerService.startSleepLock(context)
                            }
                        }
                    }
                    SleepLockScheduler.ACTION_BEDTIME_TRIGGER -> {
                        if (settings.enabled) {
                            SleepLockScheduler.rescheduleAlarms(context, settings)
                            val nightKey = settings.currentNightKey()
                            if (settings.skipTonightKey != nightKey) {
                                FocusTimerService.startSleepLock(context)
                            }
                        }
                    }
                    SleepLockScheduler.ACTION_WAKEUP_TRIGGER -> {
                        SleepLockScheduler.rescheduleAlarms(context, settings)
                        FocusTimerService.stopSleepLockIfActive(context, isWakeup = true)
                    }
                    SleepLockScheduler.ACTION_TEMP_UNLOCK_END -> {
                        prefs.setSleepTempUnlockUntil(0L)
                        if (settings.enabled && settings.isInSleepWindow()) {
                            FocusTimerService.startSleepLock(context)
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
