package com.studylock.app.service

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class FocusPhase {
    IDLE,
    STUDYING,
    BREAKING,
    SLEEP_LOCK,
    GUARD_MONITOR
}

data class FocusSessionState(
    val phase: FocusPhase = FocusPhase.IDLE,
    val linkedTaskId: Long? = null,
    val linkedSubjectName: String = "",
    val linkedTaskTitle: String = "",
    val studyDurationMinutes: Int = 45,
    val breakDurationMinutes: Int = 10,
    val totalSeconds: Int = 45 * 60,
    val remainingSeconds: Int = 45 * 60,
    val elapsedStudySeconds: Int = 0,
    val strictMode: Boolean = true,
    val currentRound: Int = 1,
    val targetRounds: Int = 1,
    val lastBlockedPackage: String? = null,
    // SleepLock live state
    val sleepWakeTimeLabel: String = "07:00",
    val sleepRemainingHoursText: String = "",
    val sleepTempUnlockRemainingSeconds: Int = 0
) {
    val progress: Float
        get() = if (totalSeconds <= 0) 0f else (remainingSeconds.toFloat() / totalSeconds.toFloat()).coerceIn(0f, 1f)

    val formattedRemaining: String
        get() {
            val mins = remainingSeconds / 60
            val secs = remainingSeconds % 60
            return "%02d:%02d".format(mins, secs)
        }

    val formattedTempUnlockRemaining: String
        get() {
            val mins = sleepTempUnlockRemainingSeconds / 60
            val secs = sleepTempUnlockRemainingSeconds % 60
            return "%02d:%02d".format(mins, secs)
        }
}

object FocusSessionManager {
    private val _state = MutableStateFlow(FocusSessionState())
    val state: StateFlow<FocusSessionState> = _state.asStateFlow()

    fun update(transform: (FocusSessionState) -> FocusSessionState) {
        _state.value = transform(_state.value)
    }

    fun resetToIdle(studyMinutes: Int, breakMinutes: Int, strictMode: Boolean) {
        _state.value = FocusSessionState(
            phase = FocusPhase.IDLE,
            studyDurationMinutes = studyMinutes,
            breakDurationMinutes = breakMinutes,
            totalSeconds = studyMinutes * 60,
            remainingSeconds = studyMinutes * 60,
            elapsedStudySeconds = 0,
            strictMode = strictMode,
            currentRound = 1,
            targetRounds = 1
        )
    }
}
