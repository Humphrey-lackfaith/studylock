package com.studylock.app.domain

import android.content.Context
import com.studylock.app.data.AppPreferences
import com.studylock.app.data.ExamEntity
import com.studylock.app.data.StudyLockDatabase
import com.studylock.app.data.SubjectEntity
import java.time.LocalDate

object DefaultPlanSeeder {

    val defaultSubjects = listOf(
        SubjectEntity(name = "高等数学", colorHex = 0xFF3D6B99),
        SubjectEntity(name = "大学英语", colorHex = 0xFF2B7A69),
        SubjectEntity(name = "线性代数", colorHex = 0xFFC86D3B),
        SubjectEntity(name = "专业课基础", colorHex = 0xFF6B5B95),
        SubjectEntity(name = "思政通识", colorHex = 0xFFB54444),
        SubjectEntity(name = "其他复习", colorHex = 0xFF607D8B)
    )

    fun buildSampleExams(baseDate: LocalDate = LocalDate.now()): List<ExamEntity> = listOf(
        ExamEntity(
            subjectName = "高等数学（示例）",
            date = baseDate.plusDays(10).toString(),
            startTime = "08:30",
            endTime = "10:30",
            location = "教学楼 A-201（点击可编辑）",
            examType = "闭卷"
        ),
        ExamEntity(
            subjectName = "大学英语（示例）",
            date = baseDate.plusDays(12).toString(),
            startTime = "14:30",
            endTime = "16:30",
            location = "外语楼 305（点击可编辑）",
            examType = "闭卷"
        ),
        ExamEntity(
            subjectName = "线性代数（示例）",
            date = baseDate.plusDays(14).toString(),
            startTime = "08:30",
            endTime = "10:30",
            location = "教学楼 B-108（点击可编辑）",
            examType = "闭卷"
        )
    )

    suspend fun seedIfNeeded(context: Context, db: StudyLockDatabase, prefs: AppPreferences) {
        if (prefs.isSeeded()) return

        db.subjectDao().insertAll(defaultSubjects)
        if (db.examDao().getAll().isEmpty()) {
            db.examDao().insertAll(buildSampleExams())
        }
        if (db.studyTaskDao().getAll().isEmpty()) {
            val md = runCatching {
                context.assets.open("default_plan.md").bufferedReader().use { it.readText() }
            }.getOrDefault("")
            if (md.isNotBlank()) {
                val tasks = MarkdownPlanParser.parseTasks(md, defaultBaseYear = LocalDate.now().year)
                if (tasks.isNotEmpty()) {
                    db.studyTaskDao().insertAll(tasks)
                }
            }
        }
        prefs.markSeeded()
    }
}
