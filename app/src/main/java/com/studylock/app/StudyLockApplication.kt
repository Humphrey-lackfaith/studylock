package com.studylock.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build

class StudyLockApplication : Application() {

    companion object {
        const val CHANNEL_TIMER = "studylock_timer_ongoing"
        const val CHANNEL_ALERTS = "studylock_phase_alerts"
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val timerChannel = NotificationChannel(
                CHANNEL_TIMER,
                "专注倒计时常驻通知",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "专注与休息期间在通知栏实时显示剩余时间"
                setShowBadge(false)
            }
            val alertChannel = NotificationChannel(
                CHANNEL_ALERTS,
                "专注与休息完成提醒",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "学习或休息结束时震动与弹窗提醒"
                enableVibration(true)
            }
            nm.createNotificationChannel(timerChannel)
            nm.createNotificationChannel(alertChannel)
        }
    }
}
