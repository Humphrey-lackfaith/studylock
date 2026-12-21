package com.studylock.app.service

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationAttributes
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

    fun testVibration(context: Context) {
        stopAll()
        vibrateStrong(context, repeat = false)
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
                        stopMediaOnly()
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

    private fun stopMediaOnly() {
        autoStopRunnable?.let { mainHandler.removeCallbacks(it) }
        autoStopRunnable = null
        runCatching {
            mediaPlayer?.let { mp ->
                if (mp.isPlaying) mp.stop()
                mp.release()
            }
        }
        mediaPlayer = null
        _isAlerting.value = false
        _isPreviewing.value = false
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
            if (!vibrator.hasVibrator()) return
            activeVibrator = vibrator

            // Explicit max amplitude (255) + USAGE_ALARM so Android 13+/vivo does NOT suppress
            // vibration when phone is in Silent mode or app is in background/screen-off.
            val timings = if (repeat) {
                longArrayOf(0, 700, 350, 700, 600)
            } else {
                longArrayOf(0, 600, 250, 600, 250, 600, 250, 600)
            }
            val amplitudes = if (repeat) {
                intArrayOf(0, 255, 0, 255, 0)
            } else {
                intArrayOf(0, 255, 0, 255, 0, 255, 0, 255)
            }
            val repeatIndex = if (repeat) 0 else -1

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val effect = VibrationEffect.createWaveform(timings, amplitudes, repeatIndex)
                val attrs = VibrationAttributes.Builder()
                    .setUsage(VibrationAttributes.USAGE_ALARM)
                    .build()
                vibrator.vibrate(effect, attrs)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val effect = VibrationEffect.createWaveform(timings, amplitudes, repeatIndex)
                @Suppress("DEPRECATION")
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                @Suppress("DEPRECATION")
                vibrator.vibrate(effect, attrs)
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(timings, repeatIndex)
            }
        }
    }
}
