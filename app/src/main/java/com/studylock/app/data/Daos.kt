package com.studylock.app.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface SubjectDao {
    @Query("SELECT * FROM subjects ORDER BY id ASC")
    fun observeAll(): Flow<List<SubjectEntity>>

    @Query("SELECT * FROM subjects ORDER BY id ASC")
    suspend fun getAll(): List<SubjectEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(subject: SubjectEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(subjects: List<SubjectEntity>)

    @Query("DELETE FROM subjects")
    suspend fun deleteAll()
}

@Dao
interface StudyTaskDao {
    @Query("SELECT * FROM study_tasks WHERE date = :date ORDER BY sortOrder ASC, id ASC")
    fun observeByDate(date: String): Flow<List<StudyTaskEntity>>

    @Query("SELECT * FROM study_tasks ORDER BY date ASC, sortOrder ASC, id ASC")
    fun observeAll(): Flow<List<StudyTaskEntity>>

    @Query("SELECT * FROM study_tasks WHERE date = :date ORDER BY sortOrder ASC, id ASC")
    suspend fun getByDate(date: String): List<StudyTaskEntity>

    @Query("SELECT * FROM study_tasks WHERE date IN (:dates) ORDER BY date ASC, sortOrder ASC, id ASC")
    suspend fun getByDates(dates: List<String>): List<StudyTaskEntity>

    @Query("SELECT * FROM study_tasks ORDER BY date ASC, sortOrder ASC, id ASC")
    suspend fun getAll(): List<StudyTaskEntity>

    @Query("SELECT * FROM study_tasks WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): StudyTaskEntity?

    @Query("SELECT DISTINCT date FROM study_tasks ORDER BY date ASC")
    fun observeAllDates(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(task: StudyTaskEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(tasks: List<StudyTaskEntity>)

    @Update
    suspend fun update(task: StudyTaskEntity)

    @Delete
    suspend fun delete(task: StudyTaskEntity)

    @Query("DELETE FROM study_tasks WHERE date = :date AND status != 2")
    suspend fun deleteUncompletedByDate(date: String)

    @Query("DELETE FROM study_tasks")
    suspend fun deleteAll()

    @Query("UPDATE study_tasks SET actualMinutes = actualMinutes + :deltaMinutes, status = CASE WHEN status = 0 THEN 1 ELSE status END WHERE id = :taskId")
    suspend fun addActualMinutes(taskId: Long, deltaMinutes: Int)
}

@Dao
interface DailyReviewDao {
    @Query("SELECT * FROM daily_reviews WHERE date = :date LIMIT 1")
    fun observeByDate(date: String): Flow<DailyReviewEntity?>

    @Query("SELECT * FROM daily_reviews WHERE date = :date LIMIT 1")
    suspend fun getByDate(date: String): DailyReviewEntity?

    @Query("SELECT * FROM daily_reviews ORDER BY date ASC")
    suspend fun getAll(): List<DailyReviewEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(review: DailyReviewEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(reviews: List<DailyReviewEntity>)

    @Query("DELETE FROM daily_reviews")
    suspend fun deleteAll()
}

@Dao
interface ExamDao {
    @Query("SELECT * FROM exams ORDER BY date ASC, startTime ASC")
    fun observeAll(): Flow<List<ExamEntity>>

    @Query("SELECT * FROM exams ORDER BY date ASC, startTime ASC")
    suspend fun getAll(): List<ExamEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(exam: ExamEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(exams: List<ExamEntity>)

    @Update
    suspend fun update(exam: ExamEntity)

    @Delete
    suspend fun delete(exam: ExamEntity)

    @Query("DELETE FROM exams")
    suspend fun deleteAll()
}

@Dao
interface ExportHistoryDao {
    @Query("SELECT * FROM export_history ORDER BY timestamp DESC LIMIT 50")
    fun observeRecent(): Flow<List<ExportHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: ExportHistoryEntity): Long
}
