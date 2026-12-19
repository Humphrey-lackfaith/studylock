package com.studylock.app.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

object TaskStatus {
    const val NOT_STARTED = 0
    const val IN_PROGRESS = 1
    const val COMPLETED = 2

    fun label(status: Int): String = when (status) {
        COMPLETED -> "已完成"
        IN_PROGRESS -> "进行中"
        else -> "未开始"
    }

    fun reportBadge(status: Int): String = when (status) {
        COMPLETED -> "✅ 已完成"
        IN_PROGRESS -> "⚠️ 部分完成"
        else -> "⬜ 未开始"
    }
}

@Serializable
@Entity(
    tableName = "subjects",
    indices = [Index(value = ["name"], unique = true)]
)
data class SubjectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val colorHex: Long
)

@Serializable
@Entity(
    tableName = "study_tasks",
    indices = [Index(value = ["date"])]
)
data class StudyTaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: String, // YYYY-MM-DD
    val subjectName: String,
    val title: String,
    val details: String = "",
    val plannedMinutes: Int = 60,
    val actualMinutes: Int = 0,
    val status: Int = TaskStatus.NOT_STARTED,
    val mastery: Int = 0, // 0 = unrated, 1..5
    val notes: String = "",
    val sortOrder: Int = 0
)

@Serializable
@Entity(tableName = "daily_reviews")
data class DailyReviewEntity(
    @PrimaryKey val date: String, // YYYY-MM-DD
    val reflection: String = "",
    val tomorrowPlannedHours: Float = 7.0f
)

@Serializable
@Entity(tableName = "exams")
data class ExamEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val subjectName: String,
    val date: String, // YYYY-MM-DD
    val startTime: String, // HH:mm
    val endTime: String, // HH:mm
    val location: String = "",
    val examType: String = "闭卷"
)

@Serializable
@Entity(tableName = "export_history")
data class ExportHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long,
    val fileName: String,
    val filePath: String,
    val format: String, // "MD" or "JSON"
    val rangeLabel: String
)

@Serializable
data class StudyLockBackup(
    val version: Int = 1,
    val exportedAt: String,
    val subjects: List<SubjectEntity>,
    val tasks: List<StudyTaskEntity>,
    val dailyReviews: List<DailyReviewEntity>,
    val exams: List<ExamEntity>
)
