package com.studylock.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studylock.app.data.AlertMode
import com.studylock.app.data.StudyTaskEntity
import com.studylock.app.domain.PermissionHelper
import com.studylock.app.domain.PermissionStatus
import com.studylock.app.service.FocusPhase
import com.studylock.app.ui.StudyLockViewModel
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FocusScreen(
    viewModel: StudyLockViewModel,
    onRequestNotificationPermission: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val settings by viewModel.focusSettings.collectAsStateWithLifecycle()
    val session by viewModel.focusSession.collectAsStateWithLifecycle()
    val isAlerting by viewModel.isAlerting.collectAsStateWithLifecycle()
    val isPreviewingRingtone by viewModel.isPreviewingRingtone.collectAsStateWithLifecycle()
    val todayTasks by viewModel.tasksForSelectedDate.collectAsStateWithLifecycle()
    val selectedTaskId by viewModel.selectedFocusTaskId.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()

    val audioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importCustomRingtone(uri)
        }
    }

    var permissionStatus by remember { mutableStateOf(PermissionHelper.checkStatus(context)) }
    var showPermissionWizard by remember { mutableStateOf(false) }
    var showWhitelistDialog by remember { mutableStateOf(false) }
    var showSleepWhitelistDialog by remember { mutableStateOf(false) }
    var showSleepScheduleDialog by remember { mutableStateOf(false) }
    var showSleepEmergencyDialog by remember { mutableStateOf(false) }
    var showSleepSkipDialog by remember { mutableStateOf(false) }
    var showEntertainmentAppsDialog by remember { mutableStateOf(false) }
    var showAddNudgeTimeDialog by remember { mutableStateOf(false) }
    var showAddNudgePhraseDialog by remember { mutableStateOf(false) }
    var showCustomTimeDialog by remember { mutableStateOf(false) }
    var showStrictExitDialog by remember { mutableStateOf(false) }

    // Refresh permissions and sync focus timer whenever returning to screen
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permissionStatus = PermissionHelper.checkStatus(context)
                if (com.studylock.app.service.FocusSessionManager.state.value.phase != FocusPhase.IDLE) {
                    val syncIntent = android.content.Intent(
                        context,
                        com.studylock.app.service.FocusTimerService::class.java
                    ).apply {
                        action = com.studylock.app.service.FocusTimerService.ACTION_SYNC_TIMER
                    }
                    runCatching { context.startService(syncIntent) }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val linkedTask: StudyTaskEntity? = remember(todayTasks, selectedTaskId) {
        todayTasks.firstOrNull { it.id == selectedTaskId }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("专注锁机", fontWeight = FontWeight.Bold) },
                actions = {
                    TextButton(onClick = { showPermissionWizard = true }) {
                        Icon(
                            imageVector = if (permissionStatus.allCoreGranted) Icons.Default.Security else Icons.Default.Warning,
                            contentDescription = null,
                            tint = if (permissionStatus.allCoreGranted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(if (permissionStatus.allCoreGranted) "权限就绪" else "配置权限")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 0. Active Alerting Banner (tap to stop continuous alarm or song)
            if (isAlerting) {
                item(key = "active_alert_banner") {
                    Button(
                        onClick = { viewModel.dismissActiveAlert() },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                    ) {
                        Icon(Icons.Default.NotificationsActive, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("提醒正在播放 · 点击立即关闭铃声/震动", fontWeight = FontWeight.Bold)
                    }
                }
            }

            // 1. Permission Warning Banner if any core permission missing
            if (!permissionStatus.allCoreGranted) {
                item(key = "perm_banner") {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showPermissionWizard = true }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "应用锁权限尚未全部开启",
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Text(
                                    "点击打开权限向导（含 vivo / OriginOS 专属防杀配置）",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }
            }

            // 2. Big Circular Timer Card
            item(key = "timer_card") {
                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        val roundBadge = if (session.targetRounds > 1) " · 第 ${session.currentRound}/${session.targetRounds} 轮" else ""
                        val phaseLabel = when (session.phase) {
                            FocusPhase.STUDYING -> "🔒 专注锁机中$roundBadge（白名单外已拦截）"
                            FocusPhase.BREAKING -> "☕ 休息倒计时$roundBadge（应用锁已解除）"
                            FocusPhase.SLEEP_LOCK -> "🌙 夜间防熬夜就寝锁生效中"
                            FocusPhase.GUARD_MONITOR -> "⚡ 娱乐防沉迷守卫运行中 · 可随时开始专注"
                            FocusPhase.IDLE -> "准备开始新一轮专注"
                        }
                        Text(
                            text = phaseLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = when (session.phase) {
                                FocusPhase.BREAKING -> MaterialTheme.colorScheme.tertiary
                                FocusPhase.SLEEP_LOCK -> MaterialTheme.colorScheme.secondary
                                else -> MaterialTheme.colorScheme.primary
                            }
                        )

                        Spacer(Modifier.height(20.dp))

                        if (session.phase == FocusPhase.SLEEP_LOCK) {
                            Icon(
                                Icons.Default.Bedtime,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(64.dp)
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = "就寝锁至 ${session.sleepWakeTimeLabel} 自动解除",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = if (session.sleepTempUnlockRemainingSeconds > 0) {
                                    "🔓 临时放行中 · 剩余 ${session.formattedTempUnlockRemaining}（到点自动重锁）"
                                } else {
                                    "现在立刻睡，还能睡 ${session.sleepRemainingHoursText}"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (session.sleepTempUnlockRemainingSeconds > 0) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(20.dp))
                            if (session.sleepTempUnlockRemainingSeconds <= 0) {
                                Button(
                                    onClick = { showSleepEmergencyDialog = true },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                ) {
                                    Text("申请 5 分钟紧急放行（需长按 10 秒）")
                                }
                            }
                            if (settings.sleepLock.hardcoreMode) {
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    "硬核防熬夜模式已开启：就寝时段内无法彻底关闭，仅可每次紧急放行 5 分钟",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                Spacer(Modifier.height(6.dp))
                                TextButton(onClick = { showSleepSkipDialog = true }) {
                                    Text("今晚提前结束就寝锁", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        } else {
                        val ringColor = when (session.phase) {
                            FocusPhase.STUDYING -> MaterialTheme.colorScheme.primary
                            FocusPhase.BREAKING -> MaterialTheme.colorScheme.tertiary
                            else -> MaterialTheme.colorScheme.outline
                        }
                        val trackColor = MaterialTheme.colorScheme.surfaceVariant

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(220.dp)
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                drawArc(
                                    color = trackColor,
                                    startAngle = -90f,
                                    sweepAngle = 360f,
                                    useCenter = false,
                                    style = Stroke(width = 14.dp.toPx(), cap = StrokeCap.Round)
                                )
                                drawArc(
                                    color = ringColor,
                                    startAngle = -90f,
                                    sweepAngle = 360f * session.progress,
                                    useCenter = false,
                                    style = Stroke(width = 14.dp.toPx(), cap = StrokeCap.Round)
                                )
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = session.formattedRemaining,
                                    fontSize = 46.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                )
                                val activeTaskText = when {
                                    session.phase != FocusPhase.IDLE && session.linkedTaskTitle.isNotBlank() ->
                                        "[${session.linkedSubjectName}] ${session.linkedTaskTitle}"
                                    linkedTask != null -> "[${linkedTask.subjectName}] ${linkedTask.title}"
                                    else -> "自由专注模式"
                                }
                                Text(
                                    text = activeTaskText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Spacer(Modifier.height(22.dp))

                        when (session.phase) {
                            FocusPhase.IDLE, FocusPhase.GUARD_MONITOR -> {
                                Button(
                                    onClick = {
                                        permissionStatus = PermissionHelper.checkStatus(context)
                                        if (!permissionStatus.allCoreGranted) {
                                            showPermissionWizard = true
                                        } else {
                                            viewModel.startFocusSession(linkedTask)
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    val loopText = if (settings.antiProcrastination.autoLoopEnabled) {
                                        " · 连刷${settings.antiProcrastination.autoLoopRounds}轮"
                                    } else ""
                                    Text("开始专注并锁机（${settings.studyMinutes} 分钟$loopText）", fontSize = 15.sp)
                                }
                            }
                            FocusPhase.STUDYING -> {
                                Button(
                                    onClick = {
                                        if (session.strictMode) {
                                            showStrictExitDialog = true
                                        } else {
                                            viewModel.stopFocusSession()
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.error
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                ) {
                                    Icon(Icons.Default.Stop, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (session.strictMode) "提前解锁退出（严格模式）" else "结束本轮专注")
                                }
                            }
                            FocusPhase.BREAKING -> {
                                FilledTonalButton(
                                    onClick = { viewModel.skipBreak() },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                ) {
                                    Text("跳过休息，返回准备下一轮")
                                }
                            }
                            FocusPhase.SLEEP_LOCK -> Unit
                        }
                        }
                    }
                }
            }

            // 3. Linked Task Selector (only editable when IDLE or GUARD_MONITOR)
            if (session.phase == FocusPhase.IDLE || session.phase == FocusPhase.GUARD_MONITOR) {
                item(key = "task_selector") {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text("关联今日复习任务（专注结束自动累加时长）", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(8.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                item {
                                    FilterChip(
                                        selected = selectedTaskId == null,
                                        onClick = { viewModel.selectFocusTask(null) },
                                        label = { Text("自由专注") }
                                    )
                                }
                                items(todayTasks, key = { it.id }) { t ->
                                    FilterChip(
                                        selected = selectedTaskId == t.id,
                                        onClick = { viewModel.selectFocusTask(t.id) },
                                        label = {
                                            Text(
                                                "${t.subjectName}: ${t.title.take(14)}",
                                                maxLines = 1
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // 4. Study & Break Duration Settings
                item(key = "duration_settings") {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("学习 / 休息时长", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                TextButton(onClick = { showCustomTimeDialog = true }) {
                                    Text("自定义")
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(25, 45, 50, 60).forEach { min ->
                                    FilterChip(
                                        selected = settings.studyMinutes == min,
                                        onClick = { viewModel.updateTimerDurations(min, settings.breakMinutes) },
                                        label = { Text("${min}分") }
                                    )
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("休息：", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                listOf(5, 10, 15).forEach { min ->
                                    FilterChip(
                                        selected = settings.breakMinutes == min,
                                        onClick = { viewModel.updateTimerDurations(settings.studyMinutes, min) },
                                        label = { Text("${min}分") }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 5. Alert Mode & Custom Ringtone Song Card
            item(key = "alert_settings") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("结束提醒方式", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            TextButton(
                                onClick = { viewModel.testVibration() },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Icon(Icons.Default.Vibration, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("测试震动")
                            }
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(AlertMode.all, key = { it.first }) { (modeKey, modeLabel) ->
                                FilterChip(
                                    selected = settings.alertMode == modeKey,
                                    onClick = { viewModel.updateAlertMode(modeKey) },
                                    label = { Text(modeLabel) }
                                )
                            }
                        }

                        if (AlertMode.usesSound(settings.alertMode)) {
                            HorizontalDivider()
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    Icons.Default.MusicNote,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("提醒铃声 / 歌曲", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        text = settings.customRingtoneName.ifBlank { "系统默认铃声（支持导入本地歌曲 MP3/M4A/WAV）" },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilledTonalButton(
                                    onClick = { audioPicker.launch(arrayOf("audio/*")) },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text("导入歌曲")
                                }
                                OutlinedButton(
                                    onClick = { viewModel.togglePreviewRingtone() },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text(if (isPreviewingRingtone) "停止试听" else "试听")
                                }
                                if (settings.customRingtonePath.isNotBlank()) {
                                    TextButton(onClick = { viewModel.resetDefaultRingtone() }) {
                                        Text("恢复默认")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 5.2 Anti-Procrastination & Funny Study Nudge Card
            item(key = "anti_procrastination_card") {
                val anti = settings.antiProcrastination
                var rivalNameDraft by remember(anti.nudgeRivalName) { mutableStateOf(anti.nudgeRivalName) }

                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                            Spacer(Modifier.width(8.dp))
                            Text("防贪玩与趣味督学", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        }

                        // Scheme C: Auto-Loop Pomodoro
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Default.Repeat, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(6.dp))
                                Column {
                                    Text("连环番茄（休息完自动续锁）", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    Text(
                                        "防止休息刷手机回不来，休息结束自动开下一轮",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = anti.autoLoopEnabled,
                                onCheckedChange = { viewModel.updateAutoLoop(it, anti.autoLoopRounds) }
                            )
                        }
                        if (anti.autoLoopEnabled) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text("连续轮数：", style = MaterialTheme.typography.bodySmall)
                                listOf(2, 3, 4).forEach { r ->
                                    FilterChip(
                                        selected = anti.autoLoopRounds == r,
                                        onClick = { viewModel.updateAutoLoop(true, r) },
                                        label = { Text("${r}轮") }
                                    )
                                }
                            }
                        }

                        HorizontalDivider()

                        // Scheme A + Funny Study Nudge
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Default.Campaign, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(6.dp))
                                Column {
                                    Text("趣味督学提醒（定时催学）", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    Text(
                                        "到点发趣味消息催你学习，支持自定义卷王同学名字",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = anti.nudgeEnabled,
                                onCheckedChange = {
                                    viewModel.updateNudgeSettings(it, anti.nudgeAutoStartFocus, rivalNameDraft)
                                }
                            )
                        }

                        if (anti.nudgeEnabled) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedTextField(
                                    value = rivalNameDraft,
                                    onValueChange = { rivalNameDraft = it },
                                    label = { Text("卷王同学名字（如：张三）") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                FilledTonalButton(
                                    onClick = {
                                        viewModel.updateNudgeSettings(true, anti.nudgeAutoStartFocus, rivalNameDraft)
                                    }
                                ) { Text("保存") }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("到点自动开启专注锁机", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "开启后不用手动点，到提醒时间直接自动锁机",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = anti.nudgeAutoStartFocus,
                                    onCheckedChange = {
                                        viewModel.updateNudgeSettings(true, it, rivalNameDraft)
                                    }
                                )
                            }

                            // Reminder time chips
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(anti.nudgeTimes.sorted()) { t ->
                                    FilterChip(
                                        selected = true,
                                        onClick = { viewModel.removeNudgeTime(t) },
                                        label = { Text(t) },
                                        trailingIcon = {
                                            Icon(Icons.Default.Close, contentDescription = "删除", modifier = Modifier.size(14.dp))
                                        }
                                    )
                                }
                                item {
                                    FilterChip(
                                        selected = false,
                                        onClick = { showAddNudgeTimeDialog = true },
                                        label = { Text("+ 添加时间") }
                                    )
                                }
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { showAddNudgePhraseDialog = true },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("自定义提示词 (${anti.customNudgeTemplates.size})")
                                }
                                FilledTonalButton(
                                    onClick = {
                                        viewModel.updateNudgeSettings(true, anti.nudgeAutoStartFocus, rivalNameDraft)
                                        viewModel.sendTestNudgeNotification()
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text("测试发一条")
                                }
                            }
                        }

                        HorizontalDivider()

                        // Scheme B: Entertainment App Overtime Guard
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("娱乐 App 刷超时强制冷却", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(
                                    "连续刷勾选的娱乐 App 超时后强制冷却 30 分钟，并弹出一键开启专注页",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = anti.entertainmentGuardEnabled,
                                onCheckedChange = { wantEnable ->
                                    if (wantEnable) {
                                        permissionStatus = PermissionHelper.checkStatus(context)
                                        if (!permissionStatus.allCoreGranted) {
                                            showPermissionWizard = true
                                        } else {
                                            viewModel.updateEntertainmentGuard(true, anti.entertainmentLimitMinutes)
                                        }
                                    } else {
                                        viewModel.updateEntertainmentGuard(false, anti.entertainmentLimitMinutes)
                                    }
                                }
                            )
                        }

                        if (anti.entertainmentGuardEnabled) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.loadInstalledApps()
                                        showEntertainmentAppsDialog = true
                                    }
                                    .padding(vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "易沉迷娱乐 App：已选 ${anti.entertainmentPackages.size} 个",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text("选择应用", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("单次上限：", style = MaterialTheme.typography.bodySmall)
                                listOf(10, 15, 20, 30).forEach { min ->
                                    FilterChip(
                                        selected = anti.entertainmentLimitMinutes == min,
                                        onClick = { viewModel.updateEntertainmentGuard(true, min) },
                                        label = { Text("${min}分") }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 5.5 SleepLock (Anti-stay-up Night Lock) Card
            item(key = "sleep_lock_card") {
                val sleep = settings.sleepLock
                val lockedByHardcore = session.phase == FocusPhase.SLEEP_LOCK && sleep.hardcoreMode
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Default.Bedtime, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text("夜间防熬夜就寝锁（SleepLock）", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "到点自动锁机，独立夜间极简白名单（默认仅放行电话/闹钟/桌面）",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = sleep.enabled,
                                enabled = !lockedByHardcore,
                                onCheckedChange = { wantEnable ->
                                    if (wantEnable) {
                                        permissionStatus = PermissionHelper.checkStatus(context)
                                        if (!permissionStatus.allCoreGranted) {
                                            showPermissionWizard = true
                                        } else {
                                            viewModel.updateSleepLockEnabled(true)
                                        }
                                    } else {
                                        viewModel.updateSleepLockEnabled(false)
                                    }
                                }
                            )
                        }

                        HorizontalDivider()

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !lockedByHardcore) { showSleepScheduleDialog = true }
                                .padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("就寝锁机时段", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(
                                    "每晚 ${sleep.bedTimeLabel} 自动锁机 → 次日 ${sleep.wakeTimeLabel} 自动解除",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                if (lockedByHardcore) "已锁定" else "修改",
                                color = if (lockedByHardcore) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("硬核防熬夜模式", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(
                                    "开启后就寝时段内不允许提前彻底关闭，只能通过长按 10 秒临时应急放行 5 分钟",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = sleep.hardcoreMode,
                                enabled = session.phase != FocusPhase.SLEEP_LOCK,
                                onCheckedChange = { viewModel.updateSleepHardcoreMode(it) }
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !lockedByHardcore) {
                                    viewModel.loadInstalledApps()
                                    showSleepWhitelistDialog = true
                                }
                                .padding(vertical = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("夜间极简白名单（与白天学习分开）", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(
                                    "已额外允许 ${sleep.sleepWhitelistPackages.size} 个应用（电话/闹钟/桌面默认放行）",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                if (lockedByHardcore) "已锁定" else "配置",
                                color = if (lockedByHardcore) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            // 6. Whitelist & Strict Mode Settings
            item(key = "lock_settings") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("严格防误触模式", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "开启后需长按 5 秒或输入确认短语才可提前退出，且已专注分钟数仍会累加",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = settings.strictMode,
                                enabled = session.phase == FocusPhase.IDLE,
                                onCheckedChange = { viewModel.updateStrictMode(it) }
                            )
                        }
                        HorizontalDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.loadInstalledApps()
                                    showWhitelistDialog = true
                                }
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Apps, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text("允许使用的应用（白名单）", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "已选 ${settings.whitelistedPackages.size} 个应用（电话/桌面/设置已默认保护）",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Text("配置", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }

    // Permission Wizard Dialog (with vivo / OriginOS guidance)
    if (showPermissionWizard) {
        PermissionWizardDialog(
            status = permissionStatus,
            onDismiss = { showPermissionWizard = false },
            onRequestNotification = {
                onRequestNotificationPermission()
                permissionStatus = PermissionHelper.checkStatus(context)
            },
            onOpenUsage = { PermissionHelper.openUsageAccessSettings(context) },
            onOpenOverlay = { PermissionHelper.openOverlaySettings(context) },
            onOpenBattery = { PermissionHelper.openBatteryOptimizationSettings(context) },
            onOpenVivoAppDetails = { PermissionHelper.openAppDetailsSettings(context) }
        )
    }

    // Whitelist Picker Dialog
    if (showWhitelistDialog) {
        WhitelistAppsDialog(
            apps = installedApps,
            selectedPackages = settings.whitelistedPackages,
            onToggle = { viewModel.toggleWhitelistPackage(it) },
            onDismiss = { showWhitelistDialog = false }
        )
    }

    // Custom Duration Dialog
    if (showCustomTimeDialog) {
        var studyText by remember { mutableStateOf(settings.studyMinutes.toString()) }
        var breakText by remember { mutableStateOf(settings.breakMinutes.toString()) }
        AlertDialog(
            onDismissRequest = { showCustomTimeDialog = false },
            title = { Text("自定义专注与休息时长") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = studyText,
                        onValueChange = { studyText = it.filter { c -> c.isDigit() } },
                        label = { Text("学习时长（1–240 分钟）") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = breakText,
                        onValueChange = { breakText = it.filter { c -> c.isDigit() } },
                        label = { Text("休息时长（1–60 分钟）") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val s = studyText.toIntOrNull() ?: settings.studyMinutes
                    val b = breakText.toIntOrNull() ?: settings.breakMinutes
                    viewModel.updateTimerDurations(s, b)
                    showCustomTimeDialog = false
                }) { Text("确定") }
            },
            dismissButton = {
                TextButton(onClick = { showCustomTimeDialog = false }) { Text("取消") }
            }
        )
    }

    // Strict Exit Dialog (5-second hold OR confirmation phrase)
    if (showStrictExitDialog) {
        StrictExitDialog(
            phrase = settings.strictPhrase,
            elapsedSeconds = session.elapsedStudySeconds,
            onDismiss = { showStrictExitDialog = false },
            onConfirmExit = {
                showStrictExitDialog = false
                viewModel.stopFocusSession()
            }
        )
    }

    // Sleep Whitelist Picker Dialog
    if (showSleepWhitelistDialog) {
        WhitelistAppsDialog(
            apps = installedApps,
            selectedPackages = settings.sleepLock.sleepWhitelistPackages,
            onToggle = { viewModel.toggleSleepWhitelistPackage(it) },
            onDismiss = { showSleepWhitelistDialog = false }
        )
    }

    // Sleep Schedule Dialog
    if (showSleepScheduleDialog) {
        SleepScheduleDialog(
            initialBedHour = settings.sleepLock.bedHour,
            initialBedMinute = settings.sleepLock.bedMinute,
            initialWakeHour = settings.sleepLock.wakeHour,
            initialWakeMinute = settings.sleepLock.wakeMinute,
            onDismiss = { showSleepScheduleDialog = false },
            onConfirm = { bh, bm, wh, wm ->
                viewModel.updateSleepSchedule(bh, bm, wh, wm)
                showSleepScheduleDialog = false
            }
        )
    }

    // Sleep 5-min Emergency Pass Dialog (10-second hold OR phrase)
    if (showSleepEmergencyDialog) {
        SleepHighFrictionDialog(
            title = "申请 5 分钟紧急放行",
            description = "放行后可临时使用其他应用 5 分钟，5 分钟到期后将自动重新锁回夜间就寝锁。",
            phrase = "我确有急事需要临时解锁五分钟",
            confirmText = "确认放行 5 分钟",
            onDismiss = { showSleepEmergencyDialog = false },
            onConfirmed = {
                showSleepEmergencyDialog = false
                viewModel.grantSleepTempUnlock5Min()
            }
        )
    }

    // Entertainment Blacklist Picker Dialog
    if (showEntertainmentAppsDialog) {
        WhitelistAppsDialog(
            apps = installedApps,
            selectedPackages = settings.antiProcrastination.entertainmentPackages,
            onToggle = { viewModel.toggleEntertainmentPackage(it) },
            onDismiss = { showEntertainmentAppsDialog = false }
        )
    }

    // Add Nudge Time Dialog
    if (showAddNudgeTimeDialog) {
        var hText by remember { mutableStateOf("14") }
        var mText by remember { mutableStateOf("30") }
        AlertDialog(
            onDismissRequest = { showAddNudgeTimeDialog = false },
            title = { Text("添加定时督学提醒时间") },
            text = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = hText,
                        onValueChange = { hText = it.filter { c -> c.isDigit() }.take(2) },
                        label = { Text("时 (0-23)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = mText,
                        onValueChange = { mText = it.filter { c -> c.isDigit() }.take(2) },
                        label = { Text("分 (0-59)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val h = (hText.toIntOrNull() ?: 14).coerceIn(0, 23)
                    val m = (mText.toIntOrNull() ?: 30).coerceIn(0, 59)
                    viewModel.addNudgeTime("%02d:%02d".format(h, m))
                    showAddNudgeTimeDialog = false
                }) { Text("添加") }
            },
            dismissButton = {
                TextButton(onClick = { showAddNudgeTimeDialog = false }) { Text("取消") }
            }
        )
    }

    // Add Custom Nudge Phrase Dialog
    if (showAddNudgePhraseDialog) {
        var phraseDraft by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddNudgePhraseDialog = false },
            title = { Text("自定义趣味督学提示词") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "支持用 {name} 代表上面填写的卷王同学名字，例如：「{name}又在卷了，你赶快学习！」",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = phraseDraft,
                        onValueChange = { phraseDraft = it },
                        label = { Text("输入你的专属督学文案") },
                        minLines = 2,
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (settings.antiProcrastination.customNudgeTemplates.isNotEmpty()) {
                        HorizontalDivider()
                        Text("已添加（点击可删除）：", style = MaterialTheme.typography.labelSmall)
                        settings.antiProcrastination.customNudgeTemplates.forEach { tpl ->
                            Text(
                                text = "• $tpl",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { viewModel.removeCustomNudgeTemplate(tpl) }
                                    .padding(vertical = 2.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = phraseDraft.isNotBlank(),
                    onClick = {
                        viewModel.addCustomNudgeTemplate(phraseDraft)
                        showAddNudgePhraseDialog = false
                    }
                ) { Text("添加") }
            },
            dismissButton = {
                TextButton(onClick = { showAddNudgePhraseDialog = false }) { Text("关闭") }
            }
        )
    }

    // Sleep Skip Tonight Dialog (only reachable when hardcoreMode == false)
    if (showSleepSkipDialog) {
        SleepHighFrictionDialog(
            title = "提前结束今晚就寝锁？",
            description = "提前结束会记入今日睡眠复盘并写入发给 AI 的报告。",
            phrase = "我知道熬夜会影响明天效率但我要结束",
            confirmText = "确认结束今晚",
            onDismiss = { showSleepSkipDialog = false },
            onConfirmed = {
                showSleepSkipDialog = false
                viewModel.skipSleepLockTonight()
            }
        )
    }
}

@Composable
private fun SleepScheduleDialog(
    initialBedHour: Int,
    initialBedMinute: Int,
    initialWakeHour: Int,
    initialWakeMinute: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int, Int, Int, Int) -> Unit
) {
    var bedHourText by remember { mutableStateOf(initialBedHour.toString()) }
    var bedMinText by remember { mutableStateOf("%02d".format(initialBedMinute)) }
    var wakeHourText by remember { mutableStateOf(initialWakeHour.toString()) }
    var wakeMinText by remember { mutableStateOf("%02d".format(initialWakeMinute)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("设置夜间就寝锁时段") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("快捷预设：", style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(
                        listOf(
                            "23:00–07:00" to listOf(23, 0, 7, 0),
                            "23:30–07:00" to listOf(23, 30, 7, 0),
                            "00:00–07:30" to listOf(0, 0, 7, 30),
                            "00:30–07:30" to listOf(0, 30, 7, 30)
                        )
                    ) { (label, vals) ->
                        FilterChip(
                            selected = false,
                            onClick = {
                                bedHourText = vals[0].toString()
                                bedMinText = "%02d".format(vals[1])
                                wakeHourText = vals[2].toString()
                                wakeMinText = "%02d".format(vals[3])
                            },
                            label = { Text(label, fontSize = 11.sp) }
                        )
                    }
                }
                Text("就寝开始时间（凌晨请填 0 或 24，如 00:30）", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = bedHourText,
                        onValueChange = { bedHourText = it.filter { c -> c.isDigit() }.take(2) },
                        label = { Text("时 (0-23)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = bedMinText,
                        onValueChange = { bedMinText = it.filter { c -> c.isDigit() }.take(2) },
                        label = { Text("分 (0-59)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Text("次日解除时间（24小时制）", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = wakeHourText,
                        onValueChange = { wakeHourText = it.filter { c -> c.isDigit() }.take(2) },
                        label = { Text("时 (0-23)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = wakeMinText,
                        onValueChange = { wakeMinText = it.filter { c -> c.isDigit() }.take(2) },
                        label = { Text("分 (0-59)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val rawBh = bedHourText.toIntOrNull() ?: initialBedHour
                val bh = if (rawBh == 24) 0 else rawBh.coerceIn(0, 23)
                val bm = (bedMinText.toIntOrNull() ?: initialBedMinute).coerceIn(0, 59)
                val rawWh = wakeHourText.toIntOrNull() ?: initialWakeHour
                val wh = if (rawWh == 24) 0 else rawWh.coerceIn(0, 23)
                val wm = (wakeMinText.toIntOrNull() ?: initialWakeMinute).coerceIn(0, 59)
                onConfirm(bh, bm, wh, wm)
            }) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
private fun SleepHighFrictionDialog(
    title: String,
    description: String,
    phrase: String,
    confirmText: String,
    onDismiss: () -> Unit,
    onConfirmed: () -> Unit
) {
    var inputPhrase by remember { mutableStateOf("") }
    var isHolding by remember { mutableStateOf(false) }
    var holdProgress by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isHolding) {
        if (isHolding) {
            val steps = 100 // 10 seconds (100 * 100ms)
            for (i in 1..steps) {
                if (!isHolding) break
                delay(100L)
                holdProgress = i / steps.toFloat()
            }
            if (isHolding && holdProgress >= 1f) {
                onConfirmed()
            }
        } else {
            holdProgress = 0f
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onPress = {
                                    isHolding = true
                                    tryAwaitRelease()
                                    isHolding = false
                                }
                            )
                        }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            if (isHolding) "继续按住… ${(holdProgress * 100).toInt()}%" else "方式一：长按此处 10 秒确认",
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        if (holdProgress > 0f) {
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { holdProgress },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = inputPhrase,
                    onValueChange = { inputPhrase = it },
                    label = { Text("方式二：输入「$phrase」") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = inputPhrase.trim() == phrase,
                onClick = onConfirmed
            ) {
                Text(confirmText)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("算了，去睡觉") }
        }
    )
}

@Composable
private fun PermissionWizardDialog(
    status: PermissionStatus,
    onDismiss: () -> Unit,
    onRequestNotification: () -> Unit,
    onOpenUsage: () -> Unit,
    onOpenOverlay: () -> Unit,
    onOpenBattery: () -> Unit,
    onOpenVivoAppDetails: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("应用锁权限配置向导") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PermissionRow("1. 使用情况访问权限（必需）", status.usageStatsGranted, onOpenUsage)
                PermissionRow("2. 悬浮窗 / 上层显示（必需）", status.overlayGranted, onOpenOverlay)
                PermissionRow("3. 通知权限（必需，常驻倒计时）", status.notificationGranted, onRequestNotification)
                PermissionRow("4. 忽略电池优化（推荐防杀）", status.batteryOptimizationIgnored, onOpenBattery)

                HorizontalDivider()
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "国产手机（vivo / 小米 / 华为 / OPPO）防杀提示",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Text(
                            "请点下方按钮进入应用详情页，确认开启：\n① 权限 → 勾选「悬浮窗」和「后台弹出界面」\n② 耗电/电池管理 → 选择「允许后台高耗电 / 无限制」与「自启动」",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        TextButton(onClick = onOpenVivoAppDetails) {
                            Text("一键打开本应用详情页 →")
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("完成") }
        }
    )
}

@Composable
private fun PermissionRow(
    label: String,
    granted: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Icon(
                imageVector = if (granted) Icons.Default.CheckCircle else Icons.Default.Lock,
                contentDescription = null,
                tint = if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(label, style = MaterialTheme.typography.bodySmall)
        }
        Text(
            text = if (granted) "已开启" else "去开启",
            style = MaterialTheme.typography.labelMedium,
            color = if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun WhitelistAppsDialog(
    apps: List<com.studylock.app.ui.InstalledAppInfo>,
    selectedPackages: Set<String>,
    onToggle: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(apps, query) {
        if (query.isBlank()) apps
        else apps.filter {
            it.label.contains(query, ignoreCase = true) ||
                it.packageName.contains(query, ignoreCase = true)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("学习期间允许打开的应用") },
        text = {
            Column(modifier = Modifier.height(420.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("搜索 WPS / PDF / 词典 / 微信…") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                if (apps.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("正在读取已安装应用列表…")
                    }
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(filtered, key = { it.packageName }) { app ->
                            val checked = selectedPackages.contains(app.packageName)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onToggle(app.packageName) }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val bmp = remember(app.packageName) {
                                    runCatching { app.icon?.toBitmap(64, 64)?.asImageBitmap() }.getOrNull()
                                }
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp,
                                        contentDescription = app.label,
                                        modifier = Modifier.size(32.dp)
                                    )
                                } else {
                                    Icon(Icons.Default.Apps, contentDescription = null, modifier = Modifier.size(32.dp))
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(app.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(app.packageName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                }
                                Checkbox(checked = checked, onCheckedChange = { onToggle(app.packageName) })
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss) { Text("确定") }
        }
    )
}

@Composable
private fun StrictExitDialog(
    phrase: String,
    elapsedSeconds: Int,
    onDismiss: () -> Unit,
    onConfirmExit: () -> Unit
) {
    var inputPhrase by remember { mutableStateOf("") }
    var isHolding by remember { mutableStateOf(false) }
    var holdProgress by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isHolding) {
        if (isHolding) {
            val steps = 50 // 5 seconds (50 * 100ms)
            for (i in 1..steps) {
                if (!isHolding) break
                delay(100L)
                holdProgress = i / steps.toFloat()
            }
            if (isHolding && holdProgress >= 1f) {
                onConfirmExit()
            }
        } else {
            holdProgress = 0f
        }
    }

    val elapsedMin = elapsedSeconds / 60
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("严格模式 · 确认提前结束？") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "本轮已专注 $elapsedMin 分钟，提前结束仍会把已专注时长累加到关联任务中。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Way 1: Hold for 5 seconds
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onPress = {
                                    isHolding = true
                                    tryAwaitRelease()
                                    isHolding = false
                                }
                            )
                        }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            if (isHolding) "继续按住… ${(holdProgress * 100).toInt()}%" else "方式一：长按此处 5 秒解锁退出",
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        if (holdProgress > 0f) {
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { holdProgress },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                // Way 2: Type confirmation phrase
                OutlinedTextField(
                    value = inputPhrase,
                    onValueChange = { inputPhrase = it },
                    label = { Text("方式二：输入「$phrase」") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = inputPhrase.trim() == phrase,
                onClick = onConfirmExit
            ) {
                Text("确认退出")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("继续学习") }
        }
    )
}
