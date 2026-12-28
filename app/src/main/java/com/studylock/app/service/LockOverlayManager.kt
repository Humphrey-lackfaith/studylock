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

    private enum class OverlayStyle { STUDY, SLEEP, ENTERTAINMENT }

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var overlayView: View? = null
    private var currentStyle: OverlayStyle? = null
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
            if (overlayView != null && currentStyle != OverlayStyle.STUDY) {
                removeOverlaySync()
            }
            if (overlayView == null) {
                currentStyle = OverlayStyle.STUDY
                createAndAttachStudyOverlay(taskTitle, subjectName, remainingText, blockedAppLabel)
            } else {
                countdownView?.text = remainingText
                taskView?.text = if (subjectName.isNotBlank()) "[$subjectName] $taskTitle" else taskTitle
                blockedAppView?.text = "已拦截：$blockedAppLabel"
            }
        }
    }

    fun showOrUpdateSleepOverlay(
        currentTimeText: String,
        sleepHoursLeftText: String,
        wakeTimeLabel: String,
        blockedAppLabel: String
    ) {
        if (!Settings.canDrawOverlays(context)) return
        mainHandler.post {
            if (overlayView != null && currentStyle != OverlayStyle.SLEEP) {
                removeOverlaySync()
            }
            if (overlayView == null) {
                currentStyle = OverlayStyle.SLEEP
                createAndAttachSleepOverlay(currentTimeText, sleepHoursLeftText, wakeTimeLabel, blockedAppLabel)
            } else {
                countdownView?.text = currentTimeText
                taskView?.text = "现在立刻放下手机，还能睡 $sleepHoursLeftText（至 $wakeTimeLabel）"
                blockedAppView?.text = "夜间已拦截：$blockedAppLabel"
            }
        }
    }

    fun showOrUpdateEntertainmentOverlay(
        appLabel: String,
        nudgeHeadline: String,
        cooldownMinutesLeft: Int,
        studyMinutes: Int,
        onStartFocusNow: () -> Unit
    ) {
        if (!Settings.canDrawOverlays(context)) return
        mainHandler.post {
            if (overlayView != null && currentStyle != OverlayStyle.ENTERTAINMENT) {
                removeOverlaySync()
            }
            if (overlayView == null) {
                currentStyle = OverlayStyle.ENTERTAINMENT
                createAndAttachEntertainmentOverlay(
                    appLabel,
                    nudgeHeadline,
                    cooldownMinutesLeft,
                    studyMinutes,
                    onStartFocusNow
                )
            } else {
                blockedAppView?.text = "已强制冷却：$appLabel（剩余约 $cooldownMinutesLeft 分钟）"
                taskView?.text = nudgeHeadline
            }
        }
    }

    fun updateCountdown(remainingText: String) {
        if (overlayView == null || currentStyle != OverlayStyle.STUDY) return
        mainHandler.post {
            countdownView?.text = remainingText
        }
    }

    fun dismiss() {
        mainHandler.post { removeOverlaySync() }
    }

    private fun removeOverlaySync() {
        overlayView?.let { view ->
            runCatching { windowManager.removeView(view) }
        }
        overlayView = null
        currentStyle = null
        countdownView = null
        taskView = null
        blockedAppView = null
    }

    private fun createAndAttachStudyOverlay(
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
                openMainActivity()
            }
        }
        root.addView(returnBtn)

        attachOverlayView(root)
    }

    private fun createAndAttachSleepOverlay(
        currentTimeText: String,
        sleepHoursLeftText: String,
        wakeTimeLabel: String,
        blockedAppLabel: String
    ) {
        val density = context.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#FA070B14"))
            setPadding(dp(28), dp(48), dp(28), dp(48))
        }

        val badge = TextView(context).apply {
            text = "🌙 夜间防熬夜就寝锁"
            setTextColor(Color.parseColor("#C7D2FE"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(16), dp(8), dp(16), dp(8))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2A4F46E5"))
                cornerRadius = dp(20).toFloat()
            }
        }
        root.addView(badge)

        val blockedTv = TextView(context).apply {
            text = "夜间已拦截：$blockedAppLabel"
            setTextColor(Color.parseColor("#FDA4AF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, 0)
        }
        blockedAppView = blockedTv
        root.addView(blockedTv)

        val clockTv = TextView(context).apply {
            text = currentTimeText
            setTextColor(Color.parseColor("#E2E8F0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 56f)
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, dp(22), 0, dp(12))
        }
        countdownView = clockTv
        root.addView(clockTv)

        val sleepInfoTv = TextView(context).apply {
            text = "现在立刻放下手机，还能睡 $sleepHoursLeftText（至 $wakeTimeLabel）"
            setTextColor(Color.parseColor("#A5B4FC"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(8), dp(12), dp(12))
        }
        taskView = sleepInfoTv
        root.addView(sleepInfoTv)

        val hintTv = TextView(context).apply {
            text = "熬夜会直接损耗海马体记忆巩固，明天背书效率减半。\n睡个好觉，明天再战！"
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(4), dp(12), dp(36))
        }
        root.addView(hintTv)

        val sleepBtn = Button(context).apply {
            text = "放下手机去睡觉（返回桌面）"
            setTextColor(Color.parseColor("#0F172A"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = Typeface.DEFAULT_BOLD
            isAllCaps = false
            setPadding(dp(28), dp(14), dp(28), dp(14))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#A5B4FC"))
                cornerRadius = dp(28).toFloat()
            }
            setOnClickListener {
                dismiss()
                goHome()
            }
        }
        root.addView(sleepBtn)

        val emergencyBtn = TextView(context).apply {
            text = "确有急事？前往申请 5 分钟紧急放行 →"
            setTextColor(Color.parseColor("#64748B"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(22), dp(16), dp(8))
            setOnClickListener {
                dismiss()
                openMainActivity()
            }
        }
        root.addView(emergencyBtn)

        attachOverlayView(root)
    }

    private fun createAndAttachEntertainmentOverlay(
        appLabel: String,
        nudgeHeadline: String,
        cooldownMinutesLeft: Int,
        studyMinutes: Int,
        onStartFocusNow: () -> Unit
    ) {
        val density = context.resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#F51E1410"))
            setPadding(dp(28), dp(48), dp(28), dp(48))
        }

        val badge = TextView(context).apply {
            text = "⚡ 娱乐超时 · 防贪玩拦截"
            setTextColor(Color.parseColor("#FDE68A"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(16), dp(8), dp(16), dp(8))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#33F59E0B"))
                cornerRadius = dp(20).toFloat()
            }
        }
        root.addView(badge)

        val blockedTv = TextView(context).apply {
            text = "已强制冷却：$appLabel（剩余约 $cooldownMinutesLeft 分钟）"
            setTextColor(Color.parseColor("#FCA5A5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, 0)
        }
        blockedAppView = blockedTv
        root.addView(blockedTv)

        val headlineTv = TextView(context).apply {
            text = nudgeHeadline
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(24), dp(10), dp(36))
        }
        taskView = headlineTv
        root.addView(headlineTv)

        val startFocusBtn = Button(context).apply {
            text = "一键开启 $studyMinutes 分钟专注锁机"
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
                onStartFocusNow()
                openMainActivity()
            }
        }
        root.addView(startFocusBtn)

        val backHomeTv = TextView(context).apply {
            text = "先返回桌面"
            setTextColor(Color.parseColor("#94A3B8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(22), dp(16), dp(8))
            setOnClickListener {
                dismiss()
                goHome()
            }
        }
        root.addView(backHomeTv)

        attachOverlayView(root)
    }

    private fun goHome() {
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(homeIntent)
    }

    private fun openMainActivity() {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
            )
        }
        context.startActivity(intent)
    }

    private fun attachOverlayView(root: View) {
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
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )

        runCatching {
            windowManager.addView(root, params)
            overlayView = root
        }
    }
}
