package com.studylock.app.domain

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.studylock.app.data.AppPreferences
import com.studylock.app.data.DailyReviewEntity
import com.studylock.app.data.ExportHistoryEntity
import com.studylock.app.data.SleepLockSettings
import com.studylock.app.data.SleepNightStat
import com.studylock.app.data.StudyLockBackup
import com.studylock.app.data.StudyLockDatabase
import com.studylock.app.data.StudyTaskEntity
import com.studylock.app.data.TaskStatus
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class ExportRange(val label: String) {
    TODAY("今日"),
    LAST_3_DAYS("近3天"),
    ALL("全部历史")
}

data class ExportResult(
    val fileName: String,
    val displayPath: String,
    val shareUri: Uri,
    val mimeType: String
)

object ReportExporter {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun exportMarkdownReport(
        context: Context,
        db: StudyLockDatabase,
        anchorDate: String,
        range: ExportRange
    ): ExportResult {
        val dates = resolveDates(db, anchorDate, range)
        val tasks = if (dates.isEmpty()) emptyList() else db.studyTaskDao().getByDates(dates)
        val reviewsByDate = db.dailyReviewDao().getAll().associateBy { it.date }
        val prefs = AppPreferences(context)
        val sleepSettings = prefs.getSettings().sleepLock
        val sleepStats = prefs.getSleepStats()

        val content = buildMarkdownReport(anchorDate, range, dates, tasks, reviewsByDate, sleepSettings, sleepStats)
        val timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmm"))
        val fileName = "StudyLock_汇报_${anchorDate}_${range.label}_$timestamp.md"
        val result = saveAndPrepareShare(context, fileName, content, "text/markdown")

        db.exportHistoryDao().insert(
            ExportHistoryEntity(
                timestamp = System.currentTimeMillis(),
                fileName = result.fileName,
                filePath = result.displayPath,
                format = "MD",
                rangeLabel = range.label
            )
        )
        return result
    }

    suspend fun exportJsonBackup(
        context: Context,
        db: StudyLockDatabase
    ): ExportResult {
        val backup = StudyLockBackup(
            version = 1,
            exportedAt = LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME),
            subjects = db.subjectDao().getAll(),
            tasks = db.studyTaskDao().getAll(),
            dailyReviews = db.dailyReviewDao().getAll(),
            exams = db.examDao().getAll()
        )
        val content = json.encodeToString(backup)
        val timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmm"))
        val fileName = "StudyLock_备份_$timestamp.json"
        val result = saveAndPrepareShare(context, fileName, content, "application/json")

        db.exportHistoryDao().insert(
            ExportHistoryEntity(
                timestamp = System.currentTimeMillis(),
                fileName = result.fileName,
                filePath = result.displayPath,
                format = "JSON",
                rangeLabel = "全量备份"
            )
        )
        return result
    }

    suspend fun restoreJsonBackup(db: StudyLockDatabase, jsonText: String): Int {
        val backup = json.decodeFromString<StudyLockBackup>(jsonText)
        db.subjectDao().deleteAll()
        db.studyTaskDao().deleteAll()
        db.dailyReviewDao().deleteAll()
        db.examDao().deleteAll()

        if (backup.subjects.isNotEmpty()) db.subjectDao().insertAll(backup.subjects)
        if (backup.tasks.isNotEmpty()) db.studyTaskDao().insertAll(backup.tasks)
        if (backup.dailyReviews.isNotEmpty()) db.dailyReviewDao().insertAll(backup.dailyReviews)
        if (backup.exams.isNotEmpty()) db.examDao().insertAll(backup.exams)
        return backup.tasks.size
    }

    fun launchShareSheet(context: Context, result: ExportResult) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = result.mimeType
            putExtra(Intent.EXTRA_STREAM, result.shareUri)
            putExtra(Intent.EXTRA_SUBJECT, result.fileName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "分享汇报文件")
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }

    private suspend fun resolveDates(
        db: StudyLockDatabase,
        anchorDate: String,
        range: ExportRange
    ): List<String> {
        val anchor = runCatching { LocalDate.parse(anchorDate) }.getOrElse { LocalDate.now() }
        return when (range) {
            ExportRange.TODAY -> listOf(anchor.toString())
            ExportRange.LAST_3_DAYS -> listOf(
                anchor.minusDays(2).toString(),
                anchor.minusDays(1).toString(),
                anchor.toString()
            )
            ExportRange.ALL -> db.studyTaskDao().getAll().map { it.date }.distinct().sorted()
        }
    }

    private fun buildMarkdownReport(
        anchorDate: String,
        range: ExportRange,
        dates: List<String>,
        tasks: List<StudyTaskEntity>,
        reviewsByDate: Map<String, DailyReviewEntity>,
        sleepSettings: SleepLockSettings,
        sleepStats: Map<String, SleepNightStat>
    ): String {
        val sb = StringBuilder()
        val headerDate = when (range) {
            ExportRange.TODAY -> anchorDate
            ExportRange.LAST_3_DAYS -> "${dates.firstOrNull() ?: anchorDate} ~ ${dates.lastOrNull() ?: anchorDate}"
            ExportRange.ALL -> "全部历史（截至 $anchorDate）"
        }

        val totalPlannedHours = tasks.sumOf { it.plannedMinutes } / 60.0
        val totalActualHours = tasks.sumOf { it.actualMinutes } / 60.0
        val completedCount = tasks.count { it.status == TaskStatus.COMPLETED }
        val totalCount = tasks.size
        val rate = if (totalCount == 0) 0 else (completedCount * 100 / totalCount)
        val anchorReview = reviewsByDate[anchorDate]

        sb.appendLine("# 期末复习进度汇报（$headerDate）")
        sb.appendLine()
        sb.appendLine("## 一、当日总览")
        sb.appendLine("- 汇报范围：$headerDate（${range.label}）")
        sb.appendLine("- 计划总时长：${formatHours(totalPlannedHours)} h ｜ 实际专注总时长：${formatHours(totalActualHours)} h")
        sb.appendLine("- 任务完成率：$completedCount / $totalCount（$rate%）")
        val reflectionText = anchorReview?.reflection?.takeIf { it.isNotBlank() } ?: "（未填写）"
        sb.appendLine("- 今日精力/整体状态：$reflectionText")
        val tomorrowHours = anchorReview?.tomorrowPlannedHours ?: 7.0f
        sb.appendLine("- 明日预计可用时长：${formatHours(tomorrowHours.toDouble())} h")
        val prevNightKey = runCatching { LocalDate.parse(anchorDate).minusDays(1).toString() }.getOrDefault(anchorDate)
        val nightStat = sleepStats[prevNightKey] ?: sleepStats[anchorDate]
        if (sleepSettings.enabled || nightStat != null) {
            val sleepSummary = when {
                nightStat == null -> "已开启就寝锁（${sleepSettings.bedTimeLabel}–${sleepSettings.wakeTimeLabel}），暂无昨晚触发记录"
                nightStat.blockedCount == 0 && nightStat.emergencyUnlockCount == 0 && !nightStat.skippedEarly ->
                    "按时就寝，零破戒 ✅（${sleepSettings.bedTimeLabel}–${sleepSettings.wakeTimeLabel}）"
                else -> buildString {
                    append("就寝锁（${sleepSettings.bedTimeLabel}–${sleepSettings.wakeTimeLabel}）：")
                    append("夜间拦截 ${nightStat.blockedCount} 次 / 紧急放行 ${nightStat.emergencyUnlockCount} 次")
                    if (nightStat.skippedEarly) append(" / 曾提前跳过")
                }
            }
            sb.appendLine("- 夜间防熬夜作息：$sleepSummary")
        }
        sb.appendLine()

        sb.appendLine("## 二、各科任务完成明细")
        if (range == ExportRange.TODAY) {
            sb.appendLine("| 科目 | 任务内容与页码 | 状态 | 计划/实际时长 | 掌握度 | 卡壳点与备注 |")
            sb.appendLine("| :--- | :--- | :---: | :---: | :---: | :--- |")
            if (tasks.isEmpty()) {
                sb.appendLine("| - | 当日暂无复习任务 | - | - | - | - |")
            } else {
                for (t in tasks) {
                    val contentCell = escapeCell(t.details.ifBlank { t.title })
                    val durationCell = "${formatHours(t.plannedMinutes / 60.0)}h / ${formatHours(t.actualMinutes / 60.0)}h"
                    val stars = if (t.mastery in 1..5) "⭐".repeat(t.mastery) else "未评"
                    val notesCell = escapeCell(t.notes.ifBlank { "-" })
                    sb.appendLine("| ${t.subjectName} | $contentCell | ${TaskStatus.reportBadge(t.status)} | $durationCell | $stars | $notesCell |")
                }
            }
        } else {
            sb.appendLine("| 日期 | 科目 | 任务内容与页码 | 状态 | 计划/实际时长 | 掌握度 | 卡壳点与备注 |")
            sb.appendLine("| :---: | :--- | :--- | :---: | :---: | :---: | :--- |")
            if (tasks.isEmpty()) {
                sb.appendLine("| - | - | 暂无记录 | - | - | - | - |")
            } else {
                for (t in tasks) {
                    val contentCell = escapeCell(t.details.ifBlank { t.title })
                    val durationCell = "${formatHours(t.plannedMinutes / 60.0)}h / ${formatHours(t.actualMinutes / 60.0)}h"
                    val stars = if (t.mastery in 1..5) "⭐".repeat(t.mastery) else "未评"
                    val notesCell = escapeCell(t.notes.ifBlank { "-" })
                    sb.appendLine("| ${t.date} | ${t.subjectName} | $contentCell | ${TaskStatus.reportBadge(t.status)} | $durationCell | $stars | $notesCell |")
                }
            }
        }

        sb.appendLine()
        sb.appendLine("## 三、未完成 / 需延后顺延的任务清单")
        val unfinished = tasks.filter { it.status != TaskStatus.COMPLETED }
        if (unfinished.isEmpty()) {
            sb.appendLine("- 本阶段所有任务已全部完成！")
        } else {
            for (t in unfinished) {
                val remainMinutes = (t.plannedMinutes - t.actualMinutes).coerceAtLeast(15)
                val remainHours = formatHours(remainMinutes / 60.0)
                val noteSuffix = if (t.notes.isNotBlank()) "（备注：${t.notes}）" else ""
                val datePrefix = if (range == ExportRange.TODAY) "" else "[${t.date}] "
                sb.appendLine("- [ ] $datePrefix${t.subjectName}：${t.title}（预计还需 ${remainHours}h）$noteSuffix")
            }
        }

        val multiReviews = dates.mapNotNull { d ->
            reviewsByDate[d]?.takeIf { it.reflection.isNotBlank() }?.let { d to it.reflection }
        }
        if (range != ExportRange.TODAY && multiReviews.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("## 附、每日复盘记录")
            for ((d, text) in multiReviews) {
                sb.appendLine("- **$d**：$text")
            }
        }

        sb.appendLine()
        sb.appendLine("## 四、给 AI 的调整请求")
        sb.appendLine("请根据以上完成情况，帮我把未完成任务和薄弱项动态调整到明后天的计划中。")
        return sb.toString()
    }

    private fun saveAndPrepareShare(
        context: Context,
        fileName: String,
        content: String,
        mimeType: String
    ): ExportResult {
        // Always write to app cache for reliable FileProvider sharing
        val cacheDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val cacheFile = File(cacheDir, fileName)
        cacheFile.writeText(content, Charsets.UTF_8)
        val shareUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            cacheFile
        )

        // Also save a copy into Download/StudyLock/
        val displayPath = saveToDownloads(context, fileName, content, mimeType)
            ?: cacheFile.absolutePath

        return ExportResult(
            fileName = fileName,
            displayPath = displayPath,
            shareUri = shareUri,
            mimeType = mimeType
        )
    }

    private fun saveToDownloads(
        context: Context,
        fileName: String,
        content: String,
        mimeType: String
    ): String? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/StudyLock")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    resolver.openOutputStream(uri)?.use { out ->
                        out.write(content.toByteArray(Charsets.UTF_8))
                    }
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    "Download/StudyLock/$fileName"
                } else {
                    null
                }
            } else {
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "StudyLock"
                ).apply { mkdirs() }
                val target = File(dir, fileName)
                target.writeText(content, Charsets.UTF_8)
                target.absolutePath
            }
        }.getOrNull()
    }

    private fun formatHours(hours: Double): String = String.format(Locale.US, "%.1f", hours)

    private fun escapeCell(text: String): String =
        text.replace("|", "｜").replace("\n", " ").trim()
}
