package com.studylock.app.service

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.view.inputmethod.InputMethodManager
import androidx.core.app.NotificationCompat
import com.studylock.app.MainActivity
import com.studylock.app.R
import com.studylock.app.StudyLockApplication
import com.studylock.app.data.AlertMode
import com.studylock.app.data.AntiProcrastinationSettings
import com.studylock.app.data.AppPreferences
import com.studylock.app.data.PersistedFocusSession
import com.studylock.app.data.SleepLockSettings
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
import java.time.Duration
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil

class FocusTimerService : Service() {

    companion object {
        const val ACTION_START = "com.studylock.app.action.START_FOCUS"
        const val ACTION_STOP = "com.studylock.app.action.STOP_FOCUS"
        const val ACTION_SKIP_BREAK = "com.studylock.app.action.SKIP_BREAK"
        const val ACTION_SYNC_TIMER = "com.studylock.app.action.SYNC_TIMER"
        const val ACTION_DISMISS_ALERT = "com.studylock.app.action.DISMISS_ALERT"
        const val ACTION_RESTORE_OR_REVIVE = "com.studylock.app.action.RESTORE_OR_REVIVE"
        const val ACTION_START_GUARD_MONITOR = "com.studylock.app.action.START_GUARD_MONITOR"
        const val ACTION_STOP_GUARD_MONITOR = "com.studylock.app.action.STOP_GUARD_MONITOR"

        // SleepLock actions
        const val ACTION_START_SLEEP_LOCK = "com.studylock.app.action.START_SLEEP_LOCK"
        const val ACTION_STOP_SLEEP_LOCK = "com.studylock.app.action.STOP_SLEEP_LOCK"
        const val ACTION_GRANT_SLEEP_TEMP_UNLOCK = "com.studylock.app.action.GRANT_SLEEP_TEMP_UNLOCK"
        const val EXTRA_IS_WAKEUP = "extra_is_wakeup"

        const val EXTRA_TASK_ID = "extra_task_id"
        const val EXTRA_SUBJECT_NAME = "extra_subject_name"
        const val EXTRA_TASK_TITLE = "extra_task_title"
        const val EXTRA_STUDY_MINUTES = "extra_study_minutes"
        const val EXTRA_BREAK_MINUTES = "extra_break_minutes"
        const val EXTRA_STRICT_MODE = "extra_strict_mode"

        private const val NOTIFICATION_ID_ONGOING = 1001
        private const val NOTIFICATION_ID_ALERT = 1002
        private const val REQUEST_CODE_ALARM = 2001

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
            startServiceCompat(context, intent)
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

        fun restoreOrRevive(context: Context) {
            val intent = Intent(context, FocusTimerService::class.java).apply {
                action = ACTION_RESTORE_OR_REVIVE
            }
            startServiceCompat(context, intent)
        }

        fun startGuardMonitor(context: Context) {
            val intent = Intent(context, FocusTimerService::class.java).apply {
                action = ACTION_START_GUARD_MONITOR
            }
            startServiceCompat(context, intent)
        }

        fun stopGuardMonitorIfActive(context: Context) {
            if (FocusSessionManager.state.value.phase != FocusPhase.GUARD_MONITOR) return
            val intent = Intent(context, FocusTimerService::class.java).apply {
                action = ACTION_STOP_GUARD_MONITOR
            }
            context.startService(intent)
        }

        fun startSleepLock(context: Context) {
            val intent = Intent(context, FocusTimerService::class.java).apply {
                action = ACTION_START_SLEEP_LOCK
            }
            startServiceCompat(context, intent)
        }

        fun stopSleepLockIfActive(context: Context, isWakeup: Boolean = false) {
            if (FocusSessionManager.state.value.phase != FocusPhase.SLEEP_LOCK) return
            val intent = Intent(context, FocusTimerService::class.java).apply {
                action = ACTION_STOP_SLEEP_LOCK
                putExtra(EXTRA_IS_WAKEUP, isWakeup)
            }
            context.startService(intent)
        }

        fun grantSleepTempUnlock(context: Context) {
            val intent = Intent(context, FocusTimerService::class.java).apply {
                action = ACTION_GRANT_SLEEP_TEMP_UNLOCK
            }
            startServiceCompat(context, intent)
        }

        private fun startServiceCompat(context: Context, intent: Intent) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var timerJob: Job? = null
    private var monitorJob: Job? = null

    private lateinit var db: StudyLockDatabase
    private lateinit var prefs: AppPreferences
    private lateinit var overlayManager: LockOverlayManager
    private lateinit var notificationManager: NotificationManager
    private lateinit var alarmManager: AlarmManager
    private lateinit var powerManager: PowerManager

    private var cachedWhitelist: Set<String> = emptySet()
    private var cachedAlertMode: String = AlertMode.STRONG_VIBRATE
    private var cachedCustomRingtonePath: String = ""
    private var cachedSleepSettings: SleepLockSettings = SleepLockSettings()
    private var cachedAntiSettings: AntiProcrastinationSettings = AntiProcrastinationSettings()
    private var cachedSystemSafePackages: Set<String> = emptySet()
    private var cachedClockPackages: Set<String> = emptySet()
    private var lastKnownForegroundPkg: String? = null
    private var lastCountedSleepBlockedPkg: String? = null
    private var studyMinutesCommitted: Boolean = false

    // Entertainment guard state (continuous usage tracking + cooldowns)
    private var activeEntertainmentPkg: String? = null
    private var activeEntertainmentStartMs: Long = 0L
    private val entertainmentCooldownUntil = mutableMapOf<String, Long>()

    @Volatile
    private var phaseStartElapsedMs: Long = 0L

    @Volatile
    private var phaseEndElapsedMs: Long = 0L

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                    serviceScope.launch { syncTimerWithRealtime() }
                }
                Intent.ACTION_SCREEN_OFF -> {
                    overlayManager.dismiss()
                    lastCountedSleepBlockedPkg = null
                    activeEntertainmentPkg = null
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        db = StudyLockDatabase.getInstance(this)
        prefs = AppPreferences(this)
        overlayManager = LockOverlayManager(this)
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
        powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        cachedSystemSafePackages = resolveSystemSafePackages()
        cachedClockPackages = resolveClockPackages()

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(screenReceiver, filter)
        }

        serviceScope.launch {
            prefs.settingsFlow.collect { settings ->
                cachedWhitelist = settings.whitelistedPackages
                cachedAlertMode = settings.alertMode
                cachedCustomRingtonePath = settings.customRingtonePath
                cachedSleepSettings = settings.sleepLock
                cachedAntiSettings = settings.antiProcrastination
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Ensure foreground immediately when revived with null intent (START_STICKY)
        if (intent == null) {
            startForeground(NOTIFICATION_ID_ONGOING, buildOngoingNotification(FocusSessionManager.state.value))
            serviceScope.launch { restoreSessionFromStorage() }
            return START_STICKY
        }

        when (intent.action) {
            ACTION_START -> {
                val rawTaskId = intent.getLongExtra(EXTRA_TASK_ID, -1L)
                val taskId = if (rawTaskId > 0L) rawTaskId else null
                val subjectName = intent.getStringExtra(EXTRA_SUBJECT_NAME).orEmpty()
                val taskTitle = intent.getStringExtra(EXTRA_TASK_TITLE).orEmpty()
                val studyMinutes = intent.getIntExtra(EXTRA_STUDY_MINUTES, 45).coerceAtLeast(1)
                val breakMinutes = intent.getIntExtra(EXTRA_BREAK_MINUTES, 10).coerceAtLeast(1)
                val strictMode = intent.getBooleanExtra(EXTRA_STRICT_MODE, true)

                serviceScope.launch {
                    val anti = prefs.getSettings().antiProcrastination
                    cachedAntiSettings = anti
                    val targetRounds = if (anti.autoLoopEnabled) anti.autoLoopRounds else 1
                    startStudySession(
                        taskId = taskId,
                        subjectName = subjectName,
                        taskTitle = taskTitle,
                        studyMinutes = studyMinutes,
                        breakMinutes = breakMinutes,
                        strictMode = strictMode,
                        currentRound = 1,
                        targetRounds = targetRounds
                    )
                }
            }
            ACTION_RESTORE_OR_REVIVE -> {
                startForeground(NOTIFICATION_ID_ONGOING, buildOngoingNotification(FocusSessionManager.state.value))
                serviceScope.launch { restoreSessionFromStorage() }
            }
            ACTION_SYNC_TIMER -> {
                serviceScope.launch { syncTimerWithRealtime() }
            }
            ACTION_STOP -> {
                stopAndRecordElapsed()
            }
            ACTION_SKIP_BREAK -> {
                AlertSoundManager.stopAll()
                serviceScope.launch { finishOrReturnToGuard() }
            }
            ACTION_DISMISS_ALERT -> {
                AlertSoundManager.stopAll()
                notificationManager.cancel(NOTIFICATION_ID_ALERT)
            }
            ACTION_START_SLEEP_LOCK -> {
                startForeground(NOTIFICATION_ID_ONGOING, buildOngoingNotification(FocusSessionManager.state.value))
                serviceScope.launch { startSleepLockSession() }
            }
            ACTION_STOP_SLEEP_LOCK -> {
                val isWakeup = intent.getBooleanExtra(EXTRA_IS_WAKEUP, false)
                if (isWakeup) {
                    postPhaseAlert(
                        title = "早安！夜间就寝锁已解除",
                        body = "昨晚睡得怎么样？新的一天继续稳步推进期末计划吧！"
                    )
                }
                serviceScope.launch { finishOrReturnToGuard() }
            }
            ACTION_GRANT_SLEEP_TEMP_UNLOCK -> {
                serviceScope.launch { handleGrantSleepTempUnlock() }
            }
            ACTION_START_GUARD_MONITOR -> {
                startForeground(NOTIFICATION_ID_ONGOING, buildOngoingNotification(FocusSessionManager.state.value))
                serviceScope.launch { startGuardMonitorSession() }
            }
            ACTION_STOP_GUARD_MONITOR -> {
                serviceScope.launch { finishAndStopCompletely() }
            }
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // When user swipes StudyLock from Recents, auto-revive if any active lock/timer/guard is running!
        val phase = FocusSessionManager.state.value.phase
        if (phase != FocusPhase.IDLE || cachedSleepSettings.enabled || cachedAntiSettings.entertainmentGuardEnabled) {
            SleepLockScheduler.scheduleServiceRevive(this, delayMs = 1200L)
        }
        super.onTaskRemoved(rootIntent)
    }

    private suspend fun restoreSessionFromStorage() {
        val full = prefs.getSettings()
        cachedWhitelist = full.whitelistedPackages
        cachedAlertMode = full.alertMode
        cachedCustomRingtonePath = full.customRingtonePath
        cachedSleepSettings = full.sleepLock
        cachedAntiSettings = full.antiProcrastination

        if (full.sleepLock.enabled) {
            SleepLockScheduler.rescheduleAlarms(this, full.sleepLock)
        }
        if (full.antiProcrastination.nudgeEnabled) {
            SleepLockScheduler.rescheduleStudyNudge(this, full.antiProcrastination)
        }

        // 1. Check persisted focus/break session first
        val saved = prefs.getPersistedSession()
        if (saved != null && (saved.phaseName == FocusPhase.STUDYING.name || saved.phaseName == FocusPhase.BREAKING.name)) {
            val nowWall = System.currentTimeMillis()
            val taskId = if (saved.linkedTaskId > 0L) saved.linkedTaskId else null
            if (saved.phaseName == FocusPhase.STUDYING.name) {
                val remMs = saved.endWallMs - nowWall
                if (remMs > 1000L) {
                    val nowElapsed = SystemClock.elapsedRealtime()
                    val elapsedMs = (nowWall - saved.startWallMs).coerceAtLeast(0L)
                    phaseStartElapsedMs = nowElapsed - elapsedMs
                    phaseEndElapsedMs = nowElapsed + remMs
                    studyMinutesCommitted = false

                    val remSec = ceil(remMs / 1000.0).toInt().coerceAtLeast(1)
                    val elapsedSec = (elapsedMs / 1000L).toInt().coerceIn(0, saved.totalSeconds)
                    FocusSessionManager.update {
                        FocusSessionState(
                            phase = FocusPhase.STUDYING,
                            linkedTaskId = taskId,
                            linkedSubjectName = saved.linkedSubjectName,
                            linkedTaskTitle = saved.linkedTaskTitle,
                            studyDurationMinutes = saved.studyMinutes,
                            breakDurationMinutes = saved.breakMinutes,
                            totalSeconds = saved.totalSeconds,
                            remainingSeconds = remSec,
                            elapsedStudySeconds = elapsedSec,
                            strictMode = saved.strictMode,
                            currentRound = saved.currentRound,
                            targetRounds = saved.targetRounds
                        )
                    }
                    schedulePhaseEndAlarm(phaseEndElapsedMs)
                    startForeground(NOTIFICATION_ID_ONGOING, buildOngoingNotification(FocusSessionManager.state.value))
                    startCountdownLoop()
                    startAppLockMonitor()
                    return
                } else {
                    // Finished while process was dead: credit study minutes and transition cleanly!
                    studyMinutesCommitted = false
                    commitStudyMinutesIfNeeded(taskId, saved.totalSeconds)
                    val overdueMs = (nowWall - saved.endWallMs).coerceAtLeast(0L)
                    val dummyPrev = FocusSessionState(
                        phase = FocusPhase.STUDYING,
                        linkedTaskId = taskId,
                        linkedSubjectName = saved.linkedSubjectName,
                        linkedTaskTitle = saved.linkedTaskTitle,
                        studyDurationMinutes = saved.studyMinutes,
                        breakDurationMinutes = saved.breakMinutes,
                        totalSeconds = saved.totalSeconds,
                        strictMode = saved.strictMode,
                        currentRound = saved.currentRound,
                        targetRounds = saved.targetRounds
                    )
                    transitionToBreak(dummyPrev, overdueMs)
                    return
                }
            } else if (saved.phaseName == FocusPhase.BREAKING.name) {
                val remMs = saved.endWallMs - nowWall
                if (remMs > 1000L) {
                    val nowElapsed = SystemClock.elapsedRealtime()
                    phaseStartElapsedMs = nowElapsed - (nowWall - saved.startWallMs).coerceAtLeast(0L)
                    phaseEndElapsedMs = nowElapsed + remMs
                    val remSec = ceil(remMs / 1000.0).toInt().coerceAtLeast(1)
                    FocusSessionManager.update {
                        FocusSessionState(
                            phase = FocusPhase.BREAKING,
                            linkedTaskId = taskId,
                            linkedSubjectName = saved.linkedSubjectName,
                            linkedTaskTitle = saved.linkedTaskTitle,
                            studyDurationMinutes = saved.studyMinutes,
                            breakDurationMinutes = saved.breakMinutes,
                            totalSeconds = saved.totalSeconds,
                            remainingSeconds = remSec,
                            strictMode = saved.strictMode,
                            currentRound = saved.currentRound,
                            targetRounds = saved.targetRounds
                        )
                    }
                    schedulePhaseEndAlarm(phaseEndElapsedMs)
                    startForeground(NOTIFICATION_ID_ONGOING, buildOngoingNotification(FocusSessionManager.state.value))
                    startCountdownLoop()
                    return
                } else {
                    prefs.clearPersistedSession()
                }
            }
        }

        // 2. Check if SleepLock should be active right now
        val sleep = full.sleepLock
        val nightKey = sleep.currentNightKey()
        if (sleep.enabled && sleep.isInSleepWindow() && (sleep.hardcoreMode || sleep.skipTonightKey != nightKey)) {
            startSleepLockSession()
            return
        }

        // 3. Check if Entertainment Guard should be active
        val anti = full.antiProcrastination
        if (anti.entertainmentGuardEnabled && anti.entertainmentPackages.isNotEmpty()) {
            startGuardMonitorSession()
            return
        }

        finishAndStopCompletely()
    }

    private suspend fun startStudySession(
        taskId: Long?,
        subjectName: String,
        taskTitle: String,
        studyMinutes: Int,
        breakMinutes: Int,
        strictMode: Boolean,
        currentRound: Int,
        targetRounds: Int
    ) {
        timerJob?.cancel()
        monitorJob?.cancel()
        cancelPhaseAlarm()
        overlayManager.dismiss()
        studyMinutesCommitted = false
        lastKnownForegroundPkg = packageName

        val totalSec = studyMinutes * 60
        val nowElapsed = SystemClock.elapsedRealtime()
        val nowWall = System.currentTimeMillis()
        phaseStartElapsedMs = nowElapsed
        phaseEndElapsedMs = nowElapsed + totalSec * 1000L

        prefs.savePersistedSession(
            PersistedFocusSession(
                phaseName = FocusPhase.STUDYING.name,
                linkedTaskId = taskId ?: -1L,
                linkedSubjectName = subjectName,
                linkedTaskTitle = taskTitle,
                startWallMs = nowWall,
                endWallMs = nowWall + totalSec * 1000L,
                totalSeconds = totalSec,
                studyMinutes = studyMinutes,
                breakMinutes = breakMinutes,
                strictMode = strictMode,
                currentRound = currentRound,
                targetRounds = targetRounds
            )
        )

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
                strictMode = strictMode,
                currentRound = currentRound,
                targetRounds = targetRounds
            )
        }

        schedulePhaseEndAlarm(phaseEndElapsedMs)
        startForeground(NOTIFICATION_ID_ONGOING, buildOngoingNotification(FocusSessionManager.state.value))
        startCountdownLoop()
        startAppLockMonitor()
    }

    private suspend fun startSleepLockSession() {
        val sleepSettings = prefs.getSettings().sleepLock
        cachedSleepSettings = sleepSettings
        if (!sleepSettings.enabled || !sleepSettings.isInSleepWindow()) {
            finishOrReturnToGuard()
            return
        }
        val nightKey = sleepSettings.currentNightKey()
        if (!sleepSettings.hardcoreMode && sleepSettings.skipTonightKey == nightKey) {
            finishOrReturnToGuard()
            return
        }

        timerJob?.cancel()
        monitorJob?.cancel()
        cancelPhaseAlarm()
        prefs.clearPersistedSession()
        overlayManager.dismiss()
        lastKnownForegroundPkg = packageName
        lastCountedSleepBlockedPkg = null

        prefs.recordSleepEvent(nightKey = nightKey)

        val remainingTempSec = ((sleepSettings.tempUnlockUntilWallMs - System.currentTimeMillis()) / 1000L)
            .toInt()
            .coerceAtLeast(0)

        FocusSessionManager.update {
            it.copy(
                phase = FocusPhase.SLEEP_LOCK,
                sleepWakeTimeLabel = sleepSettings.wakeTimeLabel,
                sleepRemainingHoursText = formatSleepHoursLeft(sleepSettings),
                sleepTempUnlockRemainingSeconds = remainingTempSec,
                lastBlockedPackage = null
            )
        }

        SleepLockScheduler.rescheduleAlarms(this, sleepSettings)
        startForeground(NOTIFICATION_ID_ONGOING, buildOngoingNotification(FocusSessionManager.state.value))
        startCountdownLoop()
        startAppLockMonitor()
    }

    private suspend fun startGuardMonitorSession() {
        val anti = prefs.getSettings().antiProcrastination
        cachedAntiSettings = anti
        if (!anti.entertainmentGuardEnabled || anti.entertainmentPackages.isEmpty()) {
            finishAndStopCompletely()
            return
        }
        // Do not override active study, break, or sleep lock
        val cur = FocusSessionManager.state.value.phase
        if (cur == FocusPhase.STUDYING || cur == FocusPhase.BREAKING || cur == FocusPhase.SLEEP_LOCK) {
            return
        }

        timerJob?.cancel()
        monitorJob?.cancel()
        overlayManager.dismiss()
        activeEntertainmentPkg = null

        FocusSessionManager.update {
            it.copy(phase = FocusPhase.GUARD_MONITOR, lastBlockedPackage = null)
        }
        startForeground(NOTIFICATION_ID_ONGOING, buildOngoingNotification(FocusSessionManager.state.value))
        startAppLockMonitor()
    }

    private suspend fun handleGrantSleepTempUnlock() {
        val sleepSettings = prefs.getSettings().sleepLock
        val fiveMinutesMs = 5 * 60 * 1000L
        val untilMs = System.currentTimeMillis() + fiveMinutesMs
        prefs.setSleepTempUnlockUntil(untilMs)
        prefs.recordSleepEvent(nightKey = sleepSettings.currentNightKey(), addEmergencyUnlock = 1)
        SleepLockScheduler.scheduleTempUnlockEnd(this, untilMs)
        overlayManager.dismiss()
        lastCountedSleepBlockedPkg = null

        cachedSleepSettings = sleepSettings.copy(tempUnlockUntilWallMs = untilMs)
        FocusSessionManager.update {
            it.copy(
                phase = FocusPhase.SLEEP_LOCK,
                sleepWakeTimeLabel = sleepSettings.wakeTimeLabel,
                sleepRemainingHoursText = formatSleepHoursLeft(sleepSettings),
                sleepTempUnlockRemainingSeconds = 300,
                lastBlockedPackage = null
            )
        }
        notificationManager.notify(NOTIFICATION_ID_ONGOING, buildOngoingNotification(FocusSessionManager.state.value))
    }

    private fun startCountdownLoop() {
        timerJob?.cancel()
        timerJob = serviceScope.launch {
            while (isActive) {
                delay(1000L)
                val shouldContinue = syncTimerWithRealtime()
                if (!shouldContinue) break
            }
        }
    }

    private suspend fun syncTimerWithRealtime(): Boolean {
        val current = FocusSessionManager.state.value
        if (current.phase == FocusPhase.IDLE || current.phase == FocusPhase.GUARD_MONITOR) return false

        if (current.phase == FocusPhase.SLEEP_LOCK) {
            val sleep = cachedSleepSettings
            if (!sleep.enabled || !sleep.isInSleepWindow()) {
                finishOrReturnToGuard()
                return false
            }
            val nowWall = System.currentTimeMillis()
            val tempRemSec = ((sleep.tempUnlockUntilWallMs - nowWall) / 1000L).toInt().coerceAtLeast(0)
            val hoursLeft = formatSleepHoursLeft(sleep)
            FocusSessionManager.update {
                it.copy(
                    sleepWakeTimeLabel = sleep.wakeTimeLabel,
                    sleepRemainingHoursText = hoursLeft,
                    sleepTempUnlockRemainingSeconds = tempRemSec
                )
            }
            if (powerManager.isInteractive) {
                notificationManager.notify(NOTIFICATION_ID_ONGOING, buildOngoingNotification(FocusSessionManager.state.value))
            }
            return true
        }

        val nowElapsed = SystemClock.elapsedRealtime()
        val remainingMs = (phaseEndElapsedMs - nowElapsed).coerceAtLeast(0L)
        val remainingSec = ceil(remainingMs / 1000.0).toInt().coerceAtLeast(0)

        return when (current.phase) {
            FocusPhase.STUDYING -> {
                val elapsedSec = ((nowElapsed - phaseStartElapsedMs) / 1000L)
                    .toInt()
                    .coerceIn(0, current.totalSeconds)

                FocusSessionManager.update {
                    it.copy(remainingSeconds = remainingSec, elapsedStudySeconds = elapsedSec)
                }
                val updated = FocusSessionManager.state.value
                overlayManager.updateCountdown(updated.formattedRemaining)

                if (remainingMs <= 0L) {
                    val overdueMs = (nowElapsed - phaseEndElapsedMs).coerceAtLeast(0L)
                    commitStudyMinutesIfNeeded(updated.linkedTaskId, updated.totalSeconds)
                    transitionToBreak(updated, overdueMs)
                } else if (powerManager.isInteractive) {
                    notificationManager.notify(NOTIFICATION_ID_ONGOING, buildOngoingNotification(updated))
                }
                true
            }
            FocusPhase.BREAKING -> {
                FocusSessionManager.update { it.copy(remainingSeconds = remainingSec) }
                val updated = FocusSessionManager.state.value

                if (remainingMs <= 0L) {
                    triggerConfiguredAlert()
                    // Scheme C: Auto-Loop next study round!
                    if (updated.currentRound < updated.targetRounds) {
                        val nextRound = updated.currentRound + 1
                        postPhaseAlert(
                            title = "休息结束！自动开启第 $nextRound/${updated.targetRounds} 轮专注",
                            body = "应用锁已自动重新生效，继续冲刺！"
                        )
                        startStudySession(
                            taskId = updated.linkedTaskId,
                            subjectName = updated.linkedSubjectName,
                            taskTitle = updated.linkedTaskTitle,
                            studyMinutes = updated.studyDurationMinutes,
                            breakMinutes = updated.breakDurationMinutes,
                            strictMode = updated.strictMode,
                            currentRound = nextRound,
                            targetRounds = updated.targetRounds
                        )
                        true
                    } else {
                        postPhaseAlert(
                            title = "休息结束，本组专注全部完成！",
                            body = "点击返回 StudyLock 打卡复盘或开始下一轮。"
                        )
                        finishOrReturnToGuard()
                        false
                    }
                } else {
                    if (powerManager.isInteractive) {
                        notificationManager.notify(NOTIFICATION_ID_ONGOING, buildOngoingNotification(updated))
                    }
                    true
                }
            }
            else -> false
        }
    }

    private suspend fun transitionToBreak(previous: FocusSessionState, overdueMs: Long = 0L) {
        monitorJob?.cancel()
        overlayManager.dismiss()
        triggerConfiguredAlert()

        val breakSec = previous.breakDurationMinutes * 60
        val breakTotalMs = breakSec * 1000L

        if (overdueMs >= breakTotalMs) {
            postPhaseAlert(
                title = "专注与休息均已完成！",
                body = "已完成 ${previous.studyDurationMinutes} 分钟学习并自动累加时长，准备开始下一轮吧。"
            )
            finishOrReturnToGuard()
            return
        }

        val nowElapsed = SystemClock.elapsedRealtime()
        val nowWall = System.currentTimeMillis()
        val remainingBreakMs = breakTotalMs - overdueMs
        phaseStartElapsedMs = nowElapsed - overdueMs
        phaseEndElapsedMs = nowElapsed + remainingBreakMs
        val remainingBreakSec = ceil(remainingBreakMs / 1000.0).toInt().coerceAtLeast(1)

        prefs.savePersistedSession(
            PersistedFocusSession(
                phaseName = FocusPhase.BREAKING.name,
                linkedTaskId = previous.linkedTaskId ?: -1L,
                linkedSubjectName = previous.linkedSubjectName,
                linkedTaskTitle = previous.linkedTaskTitle,
                startWallMs = nowWall - overdueMs,
                endWallMs = nowWall + remainingBreakMs,
                totalSeconds = breakSec,
                studyMinutes = previous.studyDurationMinutes,
                breakMinutes = previous.breakDurationMinutes,
                strictMode = previous.strictMode,
                currentRound = previous.currentRound,
                targetRounds = previous.targetRounds
            )
        )

        FocusSessionManager.update {
            it.copy(
                phase = FocusPhase.BREAKING,
                totalSeconds = breakSec,
                remainingSeconds = remainingBreakSec,
                lastBlockedPackage = null
            )
        }
        schedulePhaseEndAlarm(phaseEndElapsedMs)
        val updated = FocusSessionManager.state.value
        notificationManager.notify(NOTIFICATION_ID_ONGOING, buildOngoingNotification(updated))
        val roundInfo = if (previous.targetRounds > 1) "（第 ${previous.currentRound}/${previous.targetRounds} 轮）" else ""
        postPhaseAlert(
            title = "本轮专注完成$roundInfo！应用锁已解除",
            body = "已完成 ${previous.studyDurationMinutes} 分钟学习，现在进入 ${previous.breakDurationMinutes} 分钟休息时间。"
        )
    }

    private fun startAppLockMonitor() {
        monitorJob?.cancel()
        monitorJob = serviceScope.launch {
            while (isActive) {
                val state = FocusSessionManager.state.value
                if (state.phase != FocusPhase.STUDYING &&
                    state.phase != FocusPhase.SLEEP_LOCK &&
                    state.phase != FocusPhase.GUARD_MONITOR
                ) {
                    overlayManager.dismiss()
                    break
                }

                if (!powerManager.isInteractive) {
                    if (overlayManager.isShowing()) overlayManager.dismiss()
                    activeEntertainmentPkg = null
                    delay(1500L)
                    continue
                }

                if (state.phase == FocusPhase.SLEEP_LOCK &&
                    System.currentTimeMillis() < cachedSleepSettings.tempUnlockUntilWallMs
                ) {
                    if (overlayManager.isShowing()) overlayManager.dismiss()
                    lastCountedSleepBlockedPkg = null
                    delay(1000L)
                    continue
                }

                if (PermissionHelper.hasUsageStatsPermission(this@FocusTimerService)) {
                    val fgPkg = queryForegroundPackage()
                    if (!fgPkg.isNullOrBlank()) {
                        lastKnownForegroundPkg = fgPkg

                        if (state.phase == FocusPhase.GUARD_MONITOR) {
                            handleEntertainmentGuardTick(fgPkg)
                        } else {
                            val allowed = if (state.phase == FocusPhase.SLEEP_LOCK) {
                                isPackageAllowedInSleep(fgPkg)
                            } else {
                                isPackageAllowed(fgPkg)
                            }

                            if (allowed) {
                                if (overlayManager.isShowing()) overlayManager.dismiss()
                                lastCountedSleepBlockedPkg = null
                                if (state.lastBlockedPackage != null) {
                                    FocusSessionManager.update { it.copy(lastBlockedPackage = null) }
                                }
                            } else {
                                val appLabel = resolveAppLabel(fgPkg)
                                FocusSessionManager.update { it.copy(lastBlockedPackage = fgPkg) }
                                if (state.phase == FocusPhase.SLEEP_LOCK) {
                                    if (lastCountedSleepBlockedPkg != fgPkg) {
                                        lastCountedSleepBlockedPkg = fgPkg
                                        prefs.recordSleepEvent(
                                            nightKey = cachedSleepSettings.currentNightKey(),
                                            addBlocked = 1
                                        )
                                    }
                                    val nowTimeStr = LocalDateTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
                                    overlayManager.showOrUpdateSleepOverlay(
                                        currentTimeText = nowTimeStr,
                                        sleepHoursLeftText = formatSleepHoursLeft(cachedSleepSettings),
                                        wakeTimeLabel = cachedSleepSettings.wakeTimeLabel,
                                        blockedAppLabel = appLabel
                                    )
                                } else {
                                    overlayManager.showOrUpdate(
                                        taskTitle = state.linkedTaskTitle.ifBlank { "专注学习中" },
                                        subjectName = state.linkedSubjectName,
                                        remainingText = state.formattedRemaining,
                                        blockedAppLabel = appLabel
                                    )
                                }
                            }
                        }
                    }
                }
                delay(if (state.phase == FocusPhase.GUARD_MONITOR) 1200L else 700L)
            }
        }
    }

    private fun handleEntertainmentGuardTick(fgPkg: String) {
        val anti = cachedAntiSettings
        if (!anti.entertainmentGuardEnabled || !anti.entertainmentPackages.contains(fgPkg)) {
            if (overlayManager.isShowing()) overlayManager.dismiss()
            activeEntertainmentPkg = null
            return
        }

        val now = System.currentTimeMillis()
        val cooldownEnd = entertainmentCooldownUntil[fgPkg] ?: 0L
        if (now < cooldownEnd) {
            val minsLeft = ceil((cooldownEnd - now) / 60_000.0).toInt().coerceAtLeast(1)
            showEntertainmentBlockOverlay(fgPkg, minsLeft)
            return
        }

        if (activeEntertainmentPkg != fgPkg) {
            activeEntertainmentPkg = fgPkg
            activeEntertainmentStartMs = now
        } else {
            val limitMs = anti.entertainmentLimitMinutes * 60_000L
            if (now - activeEntertainmentStartMs >= limitMs) {
                val cooldownMs = anti.entertainmentCooldownMinutes * 60_000L
                entertainmentCooldownUntil[fgPkg] = now + cooldownMs
                activeEntertainmentPkg = null
                AlertSoundManager.testVibration(this)
                showEntertainmentBlockOverlay(fgPkg, anti.entertainmentCooldownMinutes)
            }
        }
    }

    private fun showEntertainmentBlockOverlay(pkg: String, cooldownMinsLeft: Int) {
        val appLabel = resolveAppLabel(pkg)
        val anti = cachedAntiSettings
        val rival = anti.nudgeRivalName.ifBlank { "卷王同学" }
        val headline = "${rival}又在卷了！你已经连续刷了 ${anti.entertainmentLimitMinutes} 分钟 $appLabel，快回来学习！"
        val studyMins = FocusSessionManager.state.value.studyDurationMinutes.coerceAtLeast(15)
        overlayManager.showOrUpdateEntertainmentOverlay(
            appLabel = appLabel,
            nudgeHeadline = headline,
            cooldownMinutesLeft = cooldownMinsLeft,
            studyMinutes = studyMins,
            onStartFocusNow = {
                serviceScope.launch {
                    val full = prefs.getSettings()
                    startFocus(
                        context = this@FocusTimerService,
                        taskId = null,
                        subjectName = "防贪玩拉回",
                        taskTitle = "从 $appLabel 及时收心，专注复习",
                        studyMinutes = full.studyMinutes,
                        breakMinutes = full.breakMinutes,
                        strictMode = full.strictMode
                    )
                }
            }
        )
    }

    private fun stopAndRecordElapsed() {
        val current = FocusSessionManager.state.value
        serviceScope.launch {
            if (current.phase == FocusPhase.STUDYING) {
                val realElapsedSec = ((SystemClock.elapsedRealtime() - phaseStartElapsedMs) / 1000L)
                    .toInt()
                    .coerceIn(0, current.totalSeconds)
                commitStudyMinutesIfNeeded(current.linkedTaskId, realElapsedSec)
            }
            finishOrReturnToGuard()
        }
    }

    private suspend fun commitStudyMinutesIfNeeded(taskId: Long?, elapsedSeconds: Int) {
        if (studyMinutesCommitted || taskId == null) return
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

    private suspend fun finishOrReturnToGuard() {
        timerJob?.cancel()
        monitorJob?.cancel()
        cancelPhaseAlarm()
        prefs.clearPersistedSession()
        overlayManager.dismiss()

        val settings = prefs.getSettings()
        if (settings.antiProcrastination.entertainmentGuardEnabled &&
            settings.antiProcrastination.entertainmentPackages.isNotEmpty()
        ) {
            FocusSessionManager.resetToIdle(
                studyMinutes = settings.studyMinutes,
                breakMinutes = settings.breakMinutes,
                strictMode = settings.strictMode
            )
            startGuardMonitorSession()
        } else {
            finishAndStopCompletely()
        }
    }

    private suspend fun finishAndStopCompletely() {
        timerJob?.cancel()
        monitorJob?.cancel()
        cancelPhaseAlarm()
        prefs.clearPersistedSession()
        overlayManager.dismiss()

        val settings = prefs.getSettings()
        FocusSessionManager.resetToIdle(
            studyMinutes = settings.studyMinutes,
            breakMinutes = settings.breakMinutes,
            strictMode = settings.strictMode
        )
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun formatSleepHoursLeft(settings: SleepLockSettings): String {
        val now = LocalDateTime.now()
        val wake = settings.nextWakeDateTime(now)
        val mins = Duration.between(now, wake).toMinutes().coerceAtLeast(0L)
        return String.format(Locale.US, "%.1f 小时", mins / 60.0)
    }

    private fun schedulePhaseEndAlarm(triggerAtElapsedMs: Long) {
        val pi = buildAlarmPendingIntent()
        runCatching {
            val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                alarmManager.canScheduleExactAlarms()
            } else {
                true
            }
            if (canExact) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerAtElapsedMs,
                    pi
                )
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    triggerAtElapsedMs,
                    pi
                )
            }
        }
    }

    private fun cancelPhaseAlarm() {
        runCatching { alarmManager.cancel(buildAlarmPendingIntent()) }
    }

    private fun buildAlarmPendingIntent(): PendingIntent {
        val intent = Intent(this, FocusTimerService::class.java).apply {
            action = ACTION_SYNC_TIMER
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            PendingIntent.getForegroundService(
                this,
                REQUEST_CODE_ALARM,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        } else {
            PendingIntent.getService(
                this,
                REQUEST_CODE_ALARM,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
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

    private fun isPackageAllowedInSleep(pkg: String): Boolean {
        if (pkg == packageName) return true
        if (cachedSystemSafePackages.contains(pkg)) return true
        if (cachedClockPackages.contains(pkg)) return true
        if (cachedSleepSettings.sleepWhitelistPackages.contains(pkg)) return true
        return false
    }

    private fun resolveClockPackages(): Set<String> = setOf(
        "com.android.deskclock",
        "com.google.android.deskclock",
        "com.android.BBKClock",
        "com.vivo.alarmclock",
        "com.bbk.clock",
        "com.miui.clock",
        "com.huawei.deskclock",
        "com.coloros.alarmclock",
        "com.oneplus.deskclock",
        "com.sec.android.app.clockpackage"
    )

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
            "com.bbk.launcher2",
            "com.vivo.launcher",
            "com.vivo.upslide",
            "com.vivo.daemonService",
            "com.android.bbk.lockscreen3",
            "com.vivo.permissionmanager",
            "com.iqoo.secure",
            "com.miui.home",
            "com.miui.securitycenter",
            "com.huawei.android.launcher",
            "com.oppo.launcher",
            "com.android.contacts"
        )

        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        runCatching {
            val resolveInfos = packageManager.queryIntentActivities(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
            for (ri in resolveInfos) {
                ri.activityInfo?.packageName?.let { safe.add(it) }
            }
        }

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

        val roundSuffix = if (state.targetRounds > 1) " · 第${state.currentRound}/${state.targetRounds}轮" else ""
        val title = when (state.phase) {
            FocusPhase.STUDYING -> "专注锁机中$roundSuffix · 剩余 ${state.formattedRemaining}"
            FocusPhase.BREAKING -> "休息倒计时$roundSuffix · 剩余 ${state.formattedRemaining}"
            FocusPhase.SLEEP_LOCK -> {
                if (state.sleepTempUnlockRemainingSeconds > 0) {
                    "🔓 夜间紧急放行中 · 剩余 ${state.formattedTempUnlockRemaining}"
                } else {
                    "🌙 夜间防熬夜就寝锁生效中（至 ${state.sleepWakeTimeLabel}）"
                }
            }
            FocusPhase.GUARD_MONITOR -> "⚡ 防贪玩娱乐守卫运行中"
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
            FocusPhase.SLEEP_LOCK -> {
                if (state.sleepTempUnlockRemainingSeconds > 0) {
                    "5 分钟后将自动恢复夜间就寝锁"
                } else {
                    "现在睡还能睡 ${state.sleepRemainingHoursText}，放下手机早点休息"
                }
            }
            FocusPhase.GUARD_MONITOR -> "连续刷娱乐 App 超 ${cachedAntiSettings.entertainmentLimitMinutes} 分钟将自动拦截提醒"
            FocusPhase.IDLE -> ""
        }

        val builder = NotificationCompat.Builder(this, StudyLockApplication.CHANNEL_TIMER)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(content)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(pi)
            .setPriority(NotificationCompat.PRIORITY_LOW)

        if (state.phase == FocusPhase.STUDYING || state.phase == FocusPhase.BREAKING) {
            val endWallTimeMs = System.currentTimeMillis() + (phaseEndElapsedMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
            builder
                .setShowWhen(true)
                .setWhen(endWallTimeMs)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
        }
        return builder.build()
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
        val dismissIntent = Intent(this, FocusTimerService::class.java).apply {
            action = ACTION_DISMISS_ALERT
        }
        val dismissPi = PendingIntent.getService(
            this,
            2,
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(this, StudyLockApplication.CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .setDeleteIntent(dismissPi)
            .setPriority(NotificationCompat.PRIORITY_HIGH)

        if (AlertMode.usesSound(cachedAlertMode)) {
            builder.addAction(0, "停止提醒", dismissPi)
        }
        notificationManager.notify(NOTIFICATION_ID_ALERT, builder.build())
    }

    private fun triggerConfiguredAlert() {
        AlertSoundManager.triggerPhaseAlert(
            context = this,
            alertMode = cachedAlertMode,
            customRingtonePath = cachedCustomRingtonePath
        )
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(screenReceiver) }
        cancelPhaseAlarm()
        overlayManager.dismiss()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
