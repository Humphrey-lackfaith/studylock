package com.studylock.app.service

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.studylock.app.MainActivity

class LockOverlayManager(private val context: Context) {

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var overlayView: View? = null
    private var countdownView: TextView? = null
    private var taskView: TextView? = null
    private var blockedAppView: TextView? = null

    private val quotes = listOf(
        "此刻多专注一分钟，考场上就多一分底气。",
        "放下手机，这一页背完就是你的得分点。",
        "期末冲刺期，别让碎片信息打断你的心流。",
        "再坚持一下，休息倒计时很快就到了！"
    )

    fun isShowing(): Boolean = overlayView != null

    fun showOrUpdate(
        taskTitle: String,
        subjectName: String,
        remainingText: String,
        blockedAppLabel: String
    ) {
        if (!Settings.canDrawOverlays(context)) return
        mainHandler.post {
            if (overlayView == null) {
                createAndAttachOverlay(taskTitle, subjectName, remainingText, blockedAppLabel)
            } else {
                countdownView?.text = remainingText
                taskView?.text = if (subjectName.isNotBlank()) "[$subjectName] $taskTitle" else taskTitle
                blockedAppView?.text = "已拦截：$blockedAppLabel"
            }
        }
    }

    fun updateCountdown(remainingText: String) {
        if (overlayView == null) return
        mainHandler.post {
            countdownView?.text = remainingText
        }
    }

    fun dismiss() {
        mainHandler.post {
            overlayView?.let { view ->
                runCatching { windowManager.removeView(view) }
            }
            overlayView = null
            countdownView = null
            taskView = null
            blockedAppView = null
        }
    }

    private fun createAndAttachOverlay(
        taskTitle: String,
        subjectName: String,
        remainingText: String,
        blockedAppLabel: String
    ) {
        val density = context.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#F50F1E1A"))
            setPadding(dp(28), dp(48), dp(28), dp(48))
        }

        val badge = TextView(context).apply {
            text = "🔒 专注锁机生效中"
            setTextColor(Color.parseColor("#A7F3D0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(16), dp(8), dp(16), dp(8))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2634D399"))
                cornerRadius = dp(20).toFloat()
            }
        }
        root.addView(badge)

        val blockedTv = TextView(context).apply {
            text = "已拦截：$blockedAppLabel"
            setTextColor(Color.parseColor("#FCA5A5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, 0)
        }
        blockedAppView = blockedTv
        root.addView(blockedTv)

        val timerTv = TextView(context).apply {
            text = remainingText
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 58f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, dp(22), 0, dp(12))
        }
        countdownView = timerTv
        root.addView(timerTv)

        val currentTaskTv = TextView(context).apply {
            text = if (subjectName.isNotBlank()) "[$subjectName] $taskTitle" else taskTitle.ifBlank { "自由专注中" }
            setTextColor(Color.parseColor("#E2E8F0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            gravity = Gravity.CENTER
            maxLines = 3
            setPadding(dp(12), dp(8), dp(12), dp(16))
        }
        taskView = currentTaskTv
        root.addView(currentTaskTv)

        val quoteTv = TextView(context).apply {
            text = quotes[(System.currentTimeMillis() / 10000 % quotes.size).toInt()]
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(4), dp(16), dp(36))
        }
        root.addView(quoteTv)

        val returnBtn = Button(context).apply {
            text = "返回 StudyLock 继续学习"
            setTextColor(Color.parseColor("#064E3B"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.DEFAULT_BOLD
            isAllCaps = false
            setPadding(dp(28), dp(14), dp(28), dp(14))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#6EE7B7"))
                cornerRadius = dp(28).toFloat()
            }
            setOnClickListener {
                dismiss()
                val intent = Intent(context, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                }
                context.startActivity(intent)
            }
        }
        root.addView(returnBtn)

        val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            layoutType,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
            PixelFormat.TRANSLUCENT
        )

        runCatching {
            windowManager.addView(root, params)
            overlayView = root
        }
    }
}
