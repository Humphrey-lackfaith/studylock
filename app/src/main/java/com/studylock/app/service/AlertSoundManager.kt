package com.studylock.app.service

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.studylock.app.data.AlertMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

object AlertSoundManager {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var mediaPlayer: MediaPlayer? = null
    private var activeVibrator: Vibrator? = null
    private var autoStopRunnable: Runnable? = null

    private val _isAlerting = MutableStateFlow(false)
    val isAlerting: StateFlow<Boolean> = _isAlerting.asStateFlow()

    private val _isPreviewing = MutableStateFlow(false)
    val isPreviewing: StateFlow<Boolean> = _isPreviewing.asStateFlow()

    fun triggerPhaseAlert(
        context: Context,
        alertMode: String,
        customRingtonePath: String
    ) {
        stopAll()
        when (alertMode) {
            AlertMode.STRONG_VIBRATE -> {
                vibrateStrong(context, repeat = false)
            }
            AlertMode.SOUND_ONLY -> {
                _isAlerting.value = true
                playAudio(context, customRingtonePath, looping = false, maxDurationMs = 12_000L)
            }
            AlertMode.SOUND_AND_VIBRATE -> {
                _isAlerting.value = true
                vibrateStrong(context, repeat = false)
                playAudio(context, customRingtonePath, looping = false, maxDurationMs = 12_000L)
            }
            AlertMode.ALARM_CONTINUOUS -> {
                _isAlerting.value = true
                vibrateStrong(context, repeat = true)
                playAudio(context, customRingtonePath, looping = true, maxDurationMs = 120_000L)
            }
            else -> {
                vibrateStrong(context, repeat = false)
            }
        }
    }

    fun startPreview(context: Context, customRingtonePath: String) {
        stopAll()
        _isPreviewing.value = true
        playAudio(context, customRingtonePath, looping = false, maxDurationMs = 15_000L)
    }

    fun stopAll() {
        autoStopRunnable?.let { mainHandler.removeCallbacks(it) }
        autoStopRunnable = null

        runCatching {
            mediaPlayer?.let { mp ->
                if (mp.isPlaying) mp.stop()
                mp.release()
            }
        }
        mediaPlayer = null

        runCatching { activeVibrator?.cancel() }
        activeVibrator = null

        _isAlerting.value = false
        _isPreviewing.value = false
    }

    private fun playAudio(
        context: Context,
        customRingtonePath: String,
        looping: Boolean,
        maxDurationMs: Long
    ) {
        val appCtx = context.applicationContext
        runCatching {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(
                            if (looping) AudioAttributes.USAGE_ALARM
                            else AudioAttributes.USAGE_NOTIFICATION_RINGTONE
                        )
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )

                val customFile = customRingtonePath.takeIf { it.isNotBlank() }?.let { File(it) }
                if (customFile != null && customFile.exists() && customFile.length() > 0L) {
                    setDataSource(customFile.absolutePath)
                } else {
                    val uri: Uri = RingtoneManager.getDefaultUri(
                        if (looping) RingtoneManager.TYPE_ALARM else RingtoneManager.TYPE_NOTIFICATION
                    ) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                    setDataSource(appCtx, uri)
                }

                isLooping = looping
                setOnCompletionListener {
                    if (!looping) {
                        stopAll()
                    }
                }
                prepare()
                start()
            }
            mediaPlayer = mp

            val stopTask = Runnable { stopAll() }
            autoStopRunnable = stopTask
            mainHandler.postDelayed(stopTask, maxDurationMs)
        }.onFailure {
            // Fallback to strong vibration if audio fails to play
            vibrateStrong(appCtx, repeat = false)
            _isAlerting.value = false
            _isPreviewing.value = false
        }
    }

    private fun vibrateStrong(context: Context, repeat: Boolean) {
        runCatching {
            val vibrator: Vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            activeVibrator = vibrator
            // 4 strong pulses (~3.5s) or looping for continuous alarm
            val pattern = if (repeat) {
                longArrayOf(0, 700, 350, 700, 600)
            } else {
                longArrayOf(0, 600, 250, 600, 250, 600, 250, 600)
            }
            val repeatIndex = if (repeat) 0 else -1
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createWaveform(pattern, repeatIndex))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(pattern, repeatIndex)
            }
        }
    }
}
