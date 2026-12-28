package com.studylock.app.ui

import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.studylock.app.data.AppPreferences
import com.studylock.app.data.DailyReviewEntity
import com.studylock.app.data.ExamEntity
import com.studylock.app.data.ExportHistoryEntity
import com.studylock.app.data.FocusSettings
import com.studylock.app.data.StudyLockDatabase
import com.studylock.app.data.StudyTaskEntity
import com.studylock.app.data.SubjectEntity
import com.studylock.app.data.TaskStatus
import com.studylock.app.domain.DefaultPlanSeeder
import com.studylock.app.domain.ExportRange
import com.studylock.app.domain.ExportResult
import com.studylock.app.domain.MarkdownPlanParser
import com.studylock.app.domain.ReportExporter
import com.studylock.app.service.AlertSoundManager
import com.studylock.app.service.FocusPhase
import com.studylock.app.service.FocusSessionManager
import com.studylock.app.service.FocusSessionState
import com.studylock.app.service.FocusTimerService
import com.studylock.app.service.SleepAlarmReceiver
import com.studylock.app.service.SleepLockScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

data class InstalledAppInfo(
    val packageName: String,
    val label: String,
    val icon: Drawable?
)

@OptIn(ExperimentalCoroutinesApi::class)
class StudyLockViewModel(application: Application) : AndroidViewModel(application) {

    private val db = StudyLockDatabase.getInstance(application)
    private val prefs = AppPreferences(application)

    private val _selectedDate = MutableStateFlow(LocalDate.now().toString())
    val selectedDate: StateFlow<String> = _selectedDate.asStateFlow()

    private val _selectedFocusTaskId = MutableStateFlow<Long?>(null)
    val selectedFocusTaskId: StateFlow<Long?> = _selectedFocusTaskId.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _toastMessages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastMessages = _toastMessages.asSharedFlow()

    val subjects: StateFlow<List<SubjectEntity>> = db.subjectDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val tasksForSelectedDate: StateFlow<List<StudyTaskEntity>> = _selectedDate
        .flatMapLatest { date -> db.studyTaskDao().observeByDate(date) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allTasks: StateFlow<List<StudyTaskEntity>> = db.studyTaskDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val dailyReview: StateFlow<DailyReviewEntity?> = _selectedDate
        .flatMapLatest { date -> db.dailyReviewDao().observeByDate(date) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val exams: StateFlow<List<ExamEntity>> = db.examDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val exportHistory: StateFlow<List<ExportHistoryEntity>> = db.exportHistoryDao().observeRecent()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val focusSettings: StateFlow<FocusSettings> = prefs.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), FocusSettings())

    val focusSession: StateFlow<FocusSessionState> = FocusSessionManager.state
    val isAlerting: StateFlow<Boolean> = AlertSoundManager.isAlerting
    val isPreviewingRingtone: StateFlow<Boolean> = AlertSoundManager.isPreviewing

    init {
        viewModelScope.launch {
            DefaultPlanSeeder.seedIfNeeded(getApplication(), db, prefs)
            // If today has no tasks (e.g., Dec 19 before plan starts Dec 20), default to today anyway,
            // or if user wants to see Dec 20 they can tap it right on the date strip.
            val settings = prefs.getSettings()
            if (FocusSessionManager.state.value.phase == FocusPhase.IDLE) {
                FocusSessionManager.resetToIdle(
                    settings.studyMinutes,
                    settings.breakMinutes,
                    settings.strictMode
                )
            }
            if (settings.sleepLock.enabled) {
                SleepLockScheduler.rescheduleAlarms(getApplication(), settings.sleepLock)
            }
            if (settings.antiProcrastination.nudgeEnabled) {
                SleepLockScheduler.rescheduleStudyNudge(getApplication(), settings.antiProcrastination)
            }

            // Restore persisted focus/break session, or start SleepLock / Entertainment Guard if needed
            val savedSession = prefs.getPersistedSession()
            val hasPersistedActive = savedSession != null &&
                (savedSession.phaseName == FocusPhase.STUDYING.name || savedSession.phaseName == FocusPhase.BREAKING.name)
            val nightKey = settings.sleepLock.currentNightKey()
            val shouldStartSleep = settings.sleepLock.enabled &&
                settings.sleepLock.isInSleepWindow() &&
                (settings.sleepLock.hardcoreMode || settings.sleepLock.skipTonightKey != nightKey)
            val shouldStartGuard = settings.antiProcrastination.entertainmentGuardEnabled &&
                settings.antiProcrastination.entertainmentPackages.isNotEmpty()

            if (FocusSessionManager.state.value.phase == FocusPhase.IDLE &&
                (hasPersistedActive || shouldStartSleep || shouldStartGuard)
            ) {
                FocusTimerService.restoreOrRevive(getApplication())
            }
        }
    }

    fun selectDate(date: String) {
        _selectedDate.value = date
    }

    fun shiftDate(days: Long) {
        val cur = runCatching { LocalDate.parse(_selectedDate.value) }.getOrElse { LocalDate.now() }
        _selectedDate.value = cur.plusDays(days).toString()
    }

    fun selectFocusTask(taskId: Long?) {
        _selectedFocusTaskId.value = taskId
    }

    fun cycleTaskStatus(task: StudyTaskEntity) {
        val next = when (task.status) {
            TaskStatus.NOT_STARTED -> TaskStatus.IN_PROGRESS
            TaskStatus.IN_PROGRESS -> TaskStatus.COMPLETED
            else -> TaskStatus.NOT_STARTED
        }
        viewModelScope.launch {
            db.studyTaskDao().update(task.copy(status = next))
        }
    }

    fun saveTask(task: StudyTaskEntity, initialActualMinutes: Int? = null) {
        viewModelScope.launch {
            if (task.id == 0L) {
                db.studyTaskDao().insert(task)
            } else {
                // Preserve any focus minutes added in background while the edit sheet was open!
                val latest = db.studyTaskDao().getById(task.id)
                val mergedActual = if (latest != null && initialActualMinutes != null) {
                    val userDelta = task.actualMinutes - initialActualMinutes
                    (latest.actualMinutes + userDelta).coerceAtLeast(0)
                } else {
                    task.actualMinutes
                }
                db.studyTaskDao().update(task.copy(actualMinutes = mergedActual))
            }
        }
    }

    fun deleteTask(task: StudyTaskEntity) {
        viewModelScope.launch {
            db.studyTaskDao().delete(task)
        }
    }

    fun saveDailyReview(date: String, reflection: String, tomorrowHours: Float, showToast: Boolean = true) {
        viewModelScope.launch {
            db.dailyReviewDao().upsert(
                DailyReviewEntity(
                    date = date,
                    reflection = reflection,
                    tomorrowPlannedHours = tomorrowHours.coerceIn(0.5f, 18f)
                )
            )
            if (showToast) {
                _toastMessages.tryEmit("已保存今日复盘")
            }
        }
    }

    fun addSubject(name: String, colorHex: Long) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        viewModelScope.launch {
            db.subjectDao().insert(SubjectEntity(name = trimmed, colorHex = colorHex))
            _toastMessages.tryEmit("已添加科目：$trimmed")
        }
    }

    fun saveExam(exam: ExamEntity) {
        viewModelScope.launch {
            if (exam.id == 0L) {
                db.examDao().insert(exam)
            } else {
                db.examDao().update(exam)
            }
            _toastMessages.tryEmit("已更新考试信息")
        }
    }

    fun deleteExam(exam: ExamEntity) {
        viewModelScope.launch {
            db.examDao().delete(exam)
        }
    }

    /**
     * Smart Markdown import: only overwrites future or uncompleted dates,
     * preserving past history and any already-completed tasks.
     */
    fun importMarkdownPlan(markdownText: String) {
        viewModelScope.launch {
            val parsed = withContext(Dispatchers.Default) {
                MarkdownPlanParser.parseTasks(markdownText, defaultBaseYear = LocalDate.now().year)
            }
            if (parsed.isEmpty()) {
                _toastMessages.tryEmit("未识别到有效任务，请检查 Markdown 格式（需含日期标题和任务列表）")
                return@launch
            }

            val today = LocalDate.now().toString()
            val grouped = parsed.groupBy { it.date }
            var importedCount = 0
            var skippedPastDates = 0

            withContext(Dispatchers.IO) {
                // Ensure any new subject names exist in subjects table
                val existingNames = db.subjectDao().getAll().map { it.name }.toSet()
                val palette = listOf(0xFF3D6B99L, 0xFFC86D3BL, 0xFFB54444L, 0xFF2B7A69L, 0xFF6B5B95L, 0xFF8C6D46L)
                var colorIdx = existingNames.size
                for (subj in parsed.map { it.subjectName }.distinct()) {
                    if (subj !in existingNames) {
                        db.subjectDao().insert(SubjectEntity(name = subj, colorHex = palette[colorIdx % palette.size]))
                        colorIdx++
                    }
                }

                for ((date, dayTasks) in grouped) {
                    val existing = db.studyTaskDao().getByDate(date)
                    val hasAnyCompleted = existing.any { it.status == TaskStatus.COMPLETED }
                    // Only overwrite if date >= today OR date has no completed tasks yet
                    if (date < today && hasAnyCompleted) {
                        skippedPastDates++
                        continue
                    }
                    // Delete only uncompleted tasks for that date, keeping completed ones intact
                    db.studyTaskDao().deleteUncompletedByDate(date)
                    val completedTitles = existing.filter { it.status == TaskStatus.COMPLETED }.map { it.title }.toSet()
                    val toInsert = dayTasks.filter { it.title !in completedTitles }
                    if (toInsert.isNotEmpty()) {
                        db.studyTaskDao().insertAll(toInsert)
                        importedCount += toInsert.size
                    }
                }
            }

            val msg = if (skippedPastDates > 0) {
                "已导入 $importedCount 条任务（已保护 $skippedPastDates 天历史已打卡记录）"
            } else {
                "已成功导入 $importedCount 条复习任务"
            }
            _toastMessages.tryEmit(msg)
        }
    }

    fun exportMarkdownReport(range: ExportRange, onReady: (ExportResult) -> Unit) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    ReportExporter.exportMarkdownReport(
                        context = getApplication(),
                        db = db,
                        anchorDate = _selectedDate.value,
                        range = range
                    )
                }
            }.onSuccess { result ->
                _toastMessages.tryEmit("已保存到 ${result.displayPath}")
                onReady(result)
            }.onFailure { err ->
                _toastMessages.tryEmit("导出失败：${err.localizedMessage}")
            }
        }
    }

    fun exportJsonBackup(onReady: (ExportResult) -> Unit) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    ReportExporter.exportJsonBackup(getApplication(), db)
                }
            }.onSuccess { result ->
                _toastMessages.tryEmit("JSON 备份已保存到 ${result.displayPath}")
                onReady(result)
            }.onFailure { err ->
                _toastMessages.tryEmit("备份失败：${err.localizedMessage}")
            }
        }
    }

    fun restoreJsonBackup(jsonText: String) {
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    ReportExporter.restoreJsonBackup(db, jsonText)
                }
            }.onSuccess { count ->
                _toastMessages.tryEmit("已成功恢复备份（共 $count 条任务）")
            }.onFailure { err ->
                _toastMessages.tryEmit("恢复失败，请确认是 StudyLock JSON 备份文件：${err.localizedMessage}")
            }
        }
    }

    fun updateTimerDurations(studyMinutes: Int, breakMinutes: Int) {
        viewModelScope.launch {
            prefs.updateTimerDurations(studyMinutes, breakMinutes)
            if (FocusSessionManager.state.value.phase == FocusPhase.IDLE) {
                FocusSessionManager.resetToIdle(
                    studyMinutes = studyMinutes.coerceIn(1, 240),
                    breakMinutes = breakMinutes.coerceIn(1, 60),
                    strictMode = focusSettings.value.strictMode
                )
            }
        }
    }

    fun updateStrictMode(enabled: Boolean) {
        viewModelScope.launch {
            prefs.updateStrictMode(enabled)
            if (FocusSessionManager.state.value.phase == FocusPhase.IDLE) {
                FocusSessionManager.update { it.copy(strictMode = enabled) }
            }
        }
    }

    fun updateAlertMode(mode: String) {
        viewModelScope.launch {
            prefs.updateAlertMode(mode)
        }
    }

    fun importCustomRingtone(uri: Uri) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            runCatching {
                withContext(Dispatchers.IO) {
                    var displayName = "自定义歌曲"
                    app.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIdx >= 0 && cursor.moveToFirst()) {
                            cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                        }
                    }
                    val dir = File(app.filesDir, "ringtones").apply { mkdirs() }
                    // Clean previous imported ringtone files
                    dir.listFiles()?.forEach { it.delete() }
                    val ext = displayName.substringAfterLast('.', "mp3").take(8)
                    val target = File(dir, "custom_ringtone.$ext")
                    app.contentResolver.openInputStream(uri)?.use { input ->
                        target.outputStream().use { output -> input.copyTo(output) }
                    } ?: error("无法读取所选音频文件")
                    prefs.updateCustomRingtone(target.absolutePath, displayName)
                    displayName
                }
            }.onSuccess { name ->
                _toastMessages.tryEmit("已导入提醒歌曲：$name")
            }.onFailure { err ->
                _toastMessages.tryEmit("导入歌曲失败：${err.localizedMessage}")
            }
        }
    }

    fun resetDefaultRingtone() {
        viewModelScope.launch {
            AlertSoundManager.stopAll()
            prefs.clearCustomRingtone()
            _toastMessages.tryEmit("已恢复为系统默认铃声")
        }
    }

    fun togglePreviewRingtone() {
        if (AlertSoundManager.isPreviewing.value) {
            AlertSoundManager.stopAll()
        } else {
            AlertSoundManager.startPreview(getApplication(), focusSettings.value.customRingtonePath)
        }
    }

    fun dismissActiveAlert() {
        AlertSoundManager.stopAll()
    }

    fun testVibration() {
        AlertSoundManager.testVibration(getApplication())
        _toastMessages.tryEmit("正在测试强震动（约 3.5 秒）…")
    }

    fun updateSleepLockEnabled(enabled: Boolean) {
        viewModelScope.launch {
            val current = prefs.getSettings().sleepLock
            val inActiveHardcore = !enabled && current.hardcoreMode &&
                FocusSessionManager.state.value.phase == FocusPhase.SLEEP_LOCK
            if (inActiveHardcore) {
                _toastMessages.tryEmit("硬核防熬夜模式生效中，就寝时段内无法关闭，请使用 5 分钟紧急放行")
                return@launch
            }
            prefs.updateSleepLockEnabled(enabled)
            val updated = prefs.getSettings().sleepLock
            if (enabled) {
                SleepLockScheduler.rescheduleAlarms(getApplication(), updated)
                if (updated.isInSleepWindow() && FocusSessionManager.state.value.phase == FocusPhase.IDLE) {
                    FocusTimerService.startSleepLock(getApplication())
                }
                _toastMessages.tryEmit("已开启夜间就寝锁（${updated.bedTimeLabel}–${updated.wakeTimeLabel}）")
            } else {
                SleepLockScheduler.cancelAll(getApplication())
                FocusTimerService.stopSleepLockIfActive(getApplication(), isWakeup = false)
                _toastMessages.tryEmit("已关闭夜间就寝锁")
            }
        }
    }

    fun updateSleepSchedule(bedHour: Int, bedMinute: Int, wakeHour: Int, wakeMinute: Int) {
        viewModelScope.launch {
            val current = prefs.getSettings().sleepLock
            if (current.hardcoreMode && FocusSessionManager.state.value.phase == FocusPhase.SLEEP_LOCK) {
                _toastMessages.tryEmit("硬核防熬夜模式生效中，就寝时段内不可修改时间")
                return@launch
            }
            prefs.updateSleepSchedule(bedHour, bedMinute, wakeHour, wakeMinute)
            val updated = prefs.getSettings().sleepLock
            if (updated.enabled) {
                SleepLockScheduler.rescheduleAlarms(getApplication(), updated)
                if (updated.isInSleepWindow() && FocusSessionManager.state.value.phase == FocusPhase.IDLE) {
                    FocusTimerService.startSleepLock(getApplication())
                }
            }
            _toastMessages.tryEmit("已更新就寝时段：${updated.bedTimeLabel} – ${updated.wakeTimeLabel}")
        }
    }

    fun updateSleepHardcoreMode(hardcore: Boolean) {
        viewModelScope.launch {
            if (!hardcore && FocusSessionManager.state.value.phase == FocusPhase.SLEEP_LOCK) {
                _toastMessages.tryEmit("就寝锁生效期间不可关闭硬核模式，请明天再调整")
                return@launch
            }
            prefs.updateSleepHardcoreMode(hardcore)
        }
    }

    fun toggleSleepWhitelistPackage(pkg: String) {
        viewModelScope.launch {
            prefs.toggleSleepWhitelistPackage(pkg)
        }
    }

    fun grantSleepTempUnlock5Min() {
        FocusTimerService.grantSleepTempUnlock(getApplication())
        _toastMessages.tryEmit("已临时放行 5 分钟，5 分钟后将自动恢复夜间就寝锁")
    }

    fun skipSleepLockTonight() {
        viewModelScope.launch {
            val current = prefs.getSettings().sleepLock
            if (current.hardcoreMode) {
                _toastMessages.tryEmit("硬核模式已开启，不支持跳过今晚")
                return@launch
            }
            val nightKey = current.currentNightKey()
            prefs.setSkipTonightKey(nightKey)
            prefs.recordSleepEvent(nightKey = nightKey, markSkippedEarly = true)
            FocusTimerService.stopSleepLockIfActive(getApplication(), isWakeup = false)
            _toastMessages.tryEmit("已提前结束今晚就寝锁")
        }
    }

    // Anti-procrastination & Funny Study Nudge actions
    fun updateAutoLoop(enabled: Boolean, rounds: Int) {
        viewModelScope.launch {
            prefs.updateAutoLoop(enabled, rounds)
            if (enabled) {
                _toastMessages.tryEmit("已开启连环番茄：休息结束将自动连刷 $rounds 轮")
            }
        }
    }

    fun updateEntertainmentGuard(enabled: Boolean, limitMinutes: Int) {
        viewModelScope.launch {
            prefs.updateEntertainmentGuard(enabled, limitMinutes)
            val updated = prefs.getSettings().antiProcrastination
            if (enabled && updated.entertainmentPackages.isNotEmpty()) {
                FocusTimerService.startGuardMonitor(getApplication())
                _toastMessages.tryEmit("防贪玩守卫已开启：连刷超 $limitMinutes 分钟将强制冷却")
            } else if (!enabled) {
                FocusTimerService.stopGuardMonitorIfActive(getApplication())
                _toastMessages.tryEmit("已关闭娱乐超时守卫")
            }
        }
    }

    fun toggleEntertainmentPackage(pkg: String) {
        viewModelScope.launch {
            prefs.toggleEntertainmentPackage(pkg)
            val updated = prefs.getSettings().antiProcrastination
            if (updated.entertainmentGuardEnabled) {
                if (updated.entertainmentPackages.isNotEmpty()) {
                    FocusTimerService.startGuardMonitor(getApplication())
                } else {
                    FocusTimerService.stopGuardMonitorIfActive(getApplication())
                }
            }
        }
    }

    fun updateNudgeSettings(enabled: Boolean, autoStartFocus: Boolean, rivalName: String) {
        viewModelScope.launch {
            prefs.updateNudgeSettings(enabled, autoStartFocus, rivalName)
            val updated = prefs.getSettings().antiProcrastination
            if (updated.nudgeEnabled) {
                SleepLockScheduler.rescheduleStudyNudge(getApplication(), updated)
            } else {
                SleepLockScheduler.cancelStudyNudge(getApplication())
            }
        }
    }

    fun addNudgeTime(hhmm: String) {
        viewModelScope.launch {
            prefs.addNudgeTime(hhmm)
            val updated = prefs.getSettings().antiProcrastination
            if (updated.nudgeEnabled) {
                SleepLockScheduler.rescheduleStudyNudge(getApplication(), updated)
            }
            _toastMessages.tryEmit("已添加提醒时间：$hhmm")
        }
    }

    fun removeNudgeTime(hhmm: String) {
        viewModelScope.launch {
            prefs.removeNudgeTime(hhmm)
            val updated = prefs.getSettings().antiProcrastination
            if (updated.nudgeEnabled) {
                SleepLockScheduler.rescheduleStudyNudge(getApplication(), updated)
            }
        }
    }

    fun addCustomNudgeTemplate(template: String) {
        viewModelScope.launch {
            prefs.addCustomNudgeTemplate(template)
            _toastMessages.tryEmit("已添加自定义趣味提示词")
        }
    }

    fun removeCustomNudgeTemplate(template: String) {
        viewModelScope.launch {
            prefs.removeCustomNudgeTemplate(template)
        }
    }

    fun sendTestNudgeNotification() {
        val anti = focusSettings.value.antiProcrastination
        val msg = anti.buildAllNudgeMessages().random()
        SleepAlarmReceiver.postFunnyNudgeNotification(getApplication(), msg)
        _toastMessages.tryEmit("已发送一条测试督学提醒！")
    }

    fun toggleWhitelistPackage(pkg: String) {
        viewModelScope.launch {
            prefs.toggleWhitelistPackage(pkg)
        }
    }

    fun startFocusSession(task: StudyTaskEntity?) {
        val settings = focusSettings.value
        FocusTimerService.startFocus(
            context = getApplication(),
            taskId = task?.id,
            subjectName = task?.subjectName.orEmpty(),
            taskTitle = task?.title.orEmpty(),
            studyMinutes = settings.studyMinutes,
            breakMinutes = settings.breakMinutes,
            strictMode = settings.strictMode
        )
    }

    fun stopFocusSession() {
        FocusTimerService.stopFocus(getApplication())
    }

    fun skipBreak() {
        FocusTimerService.skipBreak(getApplication())
    }

    fun loadInstalledApps() {
        if (_installedApps.value.isNotEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val pm = getApplication<Application>().packageManager
            val myPkg = getApplication<Application>().packageName
            val launcherIntent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val apps = pm.queryIntentActivities(launcherIntent, PackageManager.MATCH_ALL)
                .mapNotNull { ri ->
                    val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
                    if (pkg == myPkg) return@mapNotNull null
                    val label = ri.loadLabel(pm)?.toString()?.trim().orEmpty().ifEmpty { pkg }
                    val icon = runCatching { ri.loadIcon(pm) }.getOrNull()
                    InstalledAppInfo(packageName = pkg, label = label, icon = icon)
                }
                .distinctBy { it.packageName }
                .sortedBy { it.label.lowercase() }
            _installedApps.value = apps
        }
    }
}
