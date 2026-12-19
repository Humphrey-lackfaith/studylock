package com.studylock.app.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.inputmethod.InputMethodManager
import androidx.core.app.NotificationCompat
import com.studylock.app.MainActivity
import com.studylock.app.R
import com.studylock.app.StudyLockApplication
import com.studylock.app.data.AppPreferences
import com.studylock.app.data.StudyLockDatabase
import com.studylock.app.domain.PermissionHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class FocusTimerService : Service() {

    companion object {
        const val ACTION_START = "com.studylock.app.action.START_FOCUS"
        const val ACTION_STOP = "com.studylock.app.action.STOP_FOCUS"
        const val ACTION_SKIP_BREAK = "com.studylock.app.action.SKIP_BREAK"

        const val EXTRA_TASK_ID = "extra_task_id"
        const val EXTRA_SUBJECT_NAME = "extra_subject_name"
        const val EXTRA_TASK_TITLE = "extra_task_title"
        const val EXTRA_STUDY_MINUTES = "extra_study_minutes"
        const val EXTRA_BREAK_MINUTES = "extra_break_minutes"
        const val EXTRA_STRICT_MODE = "extra_strict_mode"

        private const val NOTIFICATION_ID_ONGOING = 1001
        private const val NOTIFICATION_ID_ALERT = 1002

        fun startFocus(
            context: Context,
            taskId: Long?,
            subjectName: String,
            taskTitle: String,
            studyMinutes: Int,
            breakMinutes: Int,
            strictMode: Boolean
        ) {
            val intent = Intent(context, FocusTimerService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_TASK_ID, taskId ?: -1L)
                putExtra(EXTRA_SUBJECT_NAME, subjectName)
                putExtra(EXTRA_TASK_TITLE, taskTitle)
                putExtra(EXTRA_STUDY_MINUTES, studyMinutes)
                putExtra(EXTRA_BREAK_MINUTES, breakMinutes)
                putExtra(EXTRA_STRICT_MODE, strictMode)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopFocus(context: Context) {
            val intent = Intent(context, FocusTimerService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun skipBreak(context: Context) {
            val intent = Intent(context, FocusTimerService::class.java).apply {
                action = ACTION_SKIP_BREAK
            }
            context.startService(intent)
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var timerJob: Job? = null
    private var monitorJob: Job? = null

    private lateinit var db: StudyLockDatabase
    private lateinit var prefs: AppPreferences
    private lateinit var overlayManager: LockOverlayManager
    private lateinit var notificationManager: NotificationManager

    private var cachedWhitelist: Set<String> = emptySet()
    private var cachedSystemSafePackages: Set<String> = emptySet()
    private var lastKnownForegroundPkg: String? = null
    private var studyMinutesCommitted: Boolean = false

    override fun onCreate() {
        super.onCreate()
        db = StudyLockDatabase.getInstance(this)
        prefs = AppPreferences(this)
        overlayManager = LockOverlayManager(this)
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        cachedSystemSafePackages = resolveSystemSafePackages()

        serviceScope.launch {
            prefs.settingsFlow.collect { settings ->
                cachedWhitelist = settings.whitelistedPackages
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val rawTaskId = intent.getLongExtra(EXTRA_TASK_ID, -1L)
                val taskId = if (rawTaskId > 0L) rawTaskId else null
                val subjectName = intent.getStringExtra(EXTRA_SUBJECT_NAME).orEmpty()
                val taskTitle = intent.getStringExtra(EXTRA_TASK_TITLE).orEmpty()
                val studyMinutes = intent.getIntExtra(EXTRA_STUDY_MINUTES, 45).coerceAtLeast(1)
                val breakMinutes = intent.getIntExtra(EXTRA_BREAK_MINUTES, 10).coerceAtLeast(1)
                val strictMode = intent.getBooleanExtra(EXTRA_STRICT_MODE, true)

                startStudySession(taskId, subjectName, taskTitle, studyMinutes, breakMinutes, strictMode)
            }
            ACTION_STOP -> {
                stopAndRecordElapsed()
            }
            ACTION_SKIP_BREAK -> {
                finishAndStopService()
            }
        }
        return START_NOT_STICKY
    }

    private fun startStudySession(
        taskId: Long?,
        subjectName: String,
        taskTitle: String,
        studyMinutes: Int,
        breakMinutes: Int,
        strictMode: Boolean
    ) {
        timerJob?.cancel()
        monitorJob?.cancel()
        overlayManager.dismiss()
        studyMinutesCommitted = false
        lastKnownForegroundPkg = packageName

        val totalSec = studyMinutes * 60
        FocusSessionManager.update {
            FocusSessionState(
                phase = FocusPhase.STUDYING,
                linkedTaskId = taskId,
                linkedSubjectName = subjectName,
                linkedTaskTitle = taskTitle,
                studyDurationMinutes = studyMinutes,
                breakDurationMinutes = breakMinutes,
                totalSeconds = totalSec,
                remainingSeconds = totalSec,
                elapsedStudySeconds = 0,
                strictMode = strictMode
            )
        }

        startForeground(NOTIFICATION_ID_ONGOING, buildOngoingNotification(FocusSessionManager.state.value))
        startCountdownLoop()
        startAppLockMonitor()
    }

    private fun startCountdownLoop() {
        timerJob?.cancel()
        timerJob = serviceScope.launch {
            while (isActive) {
                delay(1000L)
                val current = FocusSessionManager.state.value
                when (current.phase) {
                    FocusPhase.STUDYING -> {
                        val nextRem = (current.remainingSeconds - 1).coerceAtLeast(0)
                        val nextElapsed = current.elapsedStudySeconds + 1
                        FocusSessionManager.update {
                            it.copy(remainingSeconds = nextRem, elapsedStudySeconds = nextElapsed)
                        }
                        val updated = FocusSessionManager.state.value
                        notificationManager.notify(NOTIFICATION_ID_ONGOING, buildOngoingNotification(updated))
                        overlayManager.updateCountdown(updated.formattedRemaining)

                        if (nextRem <= 0) {
                            commitStudyMinutesIfNeeded(updated.linkedTaskId, updated.elapsedStudySeconds)
                            transitionToBreak(updated)
                        }
                    }
                    FocusPhase.BREAKING -> {
                        val nextRem = (current.remainingSeconds - 1).coerceAtLeast(0)
                        FocusSessionManager.update { it.copy(remainingSeconds = nextRem) }
                        val updated = FocusSessionManager.state.value
                        notificationManager.notify(NOTIFICATION_ID_ONGOING, buildOngoingNotification(updated))

                        if (nextRem <= 0) {
                            vibrateAlert()
                            postPhaseAlert(
                                title = "休息结束，准备下一轮！",
                                body = "点击返回 StudyLock 继续你的期末复习计划。"
                            )
                            finishAndStopService()
                            break
                        }
                    }
                    FocusPhase.IDLE -> break
                }
            }
        }
    }

    private fun transitionToBreak(previous: FocusSessionState) {
        monitorJob?.cancel()
        overlayManager.dismiss()
        vibrateAlert()

        val breakSec = previous.breakDurationMinutes * 60
        FocusSessionManager.update {
            it.copy(
                phase = FocusPhase.BREAKING,
                totalSeconds = breakSec,
                remainingSeconds = breakSec,
                lastBlockedPackage = null
            )
        }
        val updated = FocusSessionManager.state.value
        notificationManager.notify(NOTIFICATION_ID_ONGOING, buildOngoingNotification(updated))
        postPhaseAlert(
            title = "本轮专注完成！应用锁已解除",
            body = "已完成 ${previous.studyDurationMinutes} 分钟学习，现在进入 ${previous.breakDurationMinutes} 分钟休息时间。"
        )
    }

    private fun startAppLockMonitor() {
        monitorJob?.cancel()
        monitorJob = serviceScope.launch {
            while (isActive) {
                val state = FocusSessionManager.state.value
                if (state.phase != FocusPhase.STUDYING) {
                    overlayManager.dismiss()
                    break
                }

                if (PermissionHelper.hasUsageStatsPermission(this@FocusTimerService)) {
                    val fgPkg = queryForegroundPackage()
                    if (!fgPkg.isNullOrBlank()) {
                        lastKnownForegroundPkg = fgPkg
                        if (isPackageAllowed(fgPkg)) {
                            if (overlayManager.isShowing()) {
                                overlayManager.dismiss()
                            }
                            if (state.lastBlockedPackage != null) {
                                FocusSessionManager.update { it.copy(lastBlockedPackage = null) }
                            }
                        } else {
                            val appLabel = resolveAppLabel(fgPkg)
                            FocusSessionManager.update { it.copy(lastBlockedPackage = fgPkg) }
                            overlayManager.showOrUpdate(
                                taskTitle = state.linkedTaskTitle.ifBlank { "专注学习中" },
                                subjectName = state.linkedSubjectName,
                                remainingText = state.formattedRemaining,
                                blockedAppLabel = appLabel
                            )
                        }
                    }
                }
                delay(700L)
            }
        }
    }

    private fun stopAndRecordElapsed() {
        val current = FocusSessionManager.state.value
        serviceScope.launch {
            if (current.phase == FocusPhase.STUDYING) {
                commitStudyMinutesIfNeeded(current.linkedTaskId, current.elapsedStudySeconds)
            }
            finishAndStopService()
        }
    }

    private suspend fun commitStudyMinutesIfNeeded(taskId: Long?, elapsedSeconds: Int) {
        if (studyMinutesCommitted || taskId == null) return
        // Accumulate even on early exit: >= 30s counts as at least 1 minute
        val minutesToAdd = when {
            elapsedSeconds >= 60 -> (elapsedSeconds + 30) / 60
            elapsedSeconds >= 30 -> 1
            else -> 0
        }
        if (minutesToAdd > 0) {
            studyMinutesCommitted = true
            db.studyTaskDao().addActualMinutes(taskId, minutesToAdd)
        }
    }

    private fun finishAndStopService() {
        timerJob?.cancel()
        monitorJob?.cancel()
        overlayManager.dismiss()
        serviceScope.launch {
            val settings = prefs.getSettings()
            FocusSessionManager.resetToIdle(
                studyMinutes = settings.studyMinutes,
                breakMinutes = settings.breakMinutes,
                strictMode = settings.strictMode
            )
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun queryForegroundPackage(): String? {
        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val now = System.currentTimeMillis()
        val events = usm.queryEvents(now - 5000L, now)
        val event = UsageEvents.Event()
        var latestPkg: String? = null
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            @Suppress("DEPRECATION")
            val isResumed = event.eventType == UsageEvents.Event.ACTIVITY_RESUMED ||
                event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
            if (isResumed && !event.packageName.isNullOrBlank()) {
                latestPkg = event.packageName
            }
        }
        if (latestPkg != null) return latestPkg
        return lastKnownForegroundPkg
    }

    private fun isPackageAllowed(pkg: String): Boolean {
        if (pkg == packageName) return true
        if (cachedSystemSafePackages.contains(pkg)) return true
        if (cachedWhitelist.contains(pkg)) return true
        return false
    }

    private fun resolveSystemSafePackages(): Set<String> {
        val safe = mutableSetOf(
            packageName,
            "com.android.systemui",
            "com.android.settings",
            "com.android.phone",
            "com.android.dialer",
            "com.android.incallui",
            "com.android.server.telecom",
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller",
            "com.android.packageinstaller",
            // vivo / OriginOS essential system packages to prevent lock-out
            "com.bbk.launcher2",
            "com.vivo.launcher",
            "com.vivo.upslide",
            "com.vivo.daemonService",
            "com.android.bbk.lockscreen3",
            "com.vivo.permissionmanager",
            "com.iqoo.secure",
            "com.android.contacts"
        )

        // Default Home Launcher
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        runCatching {
            val resolveInfos = packageManager.queryIntentActivities(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
            for (ri in resolveInfos) {
                ri.activityInfo?.packageName?.let { safe.add(it) }
            }
        }

        // Enabled Input Methods (Keyboards)
        runCatching {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.enabledInputMethodList.forEach { safe.add(it.packageName) }
        }
        return safe
    }

    private fun resolveAppLabel(pkg: String): String {
        return runCatching {
            val info = packageManager.getApplicationInfo(pkg, 0)
            packageManager.getApplicationLabel(info).toString()
        }.getOrDefault(pkg)
    }

    private fun buildOngoingNotification(state: FocusSessionState): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = when (state.phase) {
            FocusPhase.STUDYING -> "专注锁机中 · 剩余 ${state.formattedRemaining}"
            FocusPhase.BREAKING -> "休息倒计时 · 剩余 ${state.formattedRemaining}"
            FocusPhase.IDLE -> "StudyLock 已就绪"
        }
        val content = when (state.phase) {
            FocusPhase.STUDYING -> {
                if (state.linkedTaskTitle.isNotBlank()) {
                    "[${state.linkedSubjectName}] ${state.linkedTaskTitle}"
                } else {
                    "白名单之外的应用将被自动拦截"
                }
            }
            FocusPhase.BREAKING -> "应用锁已暂时解除，放松一下眼睛吧"
            FocusPhase.IDLE -> ""
        }

        return NotificationCompat.Builder(this, StudyLockApplication.CHANNEL_TIMER)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(content)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(pi)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun postPhaseAlert(title: String, body: String) {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            this,
            1,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(this, StudyLockApplication.CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        notificationManager.notify(NOTIFICATION_ID_ALERT, notif)
    }

    private fun vibrateAlert() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator.vibrate(
                    VibrationEffect.createWaveform(longArrayOf(0, 300, 150, 300), -1)
                )
            } else {
                @Suppress("DEPRECATION")
                val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
                v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 300, 150, 300), -1))
            }
        }
    }

    override fun onDestroy() {
        overlayManager.dismiss()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
