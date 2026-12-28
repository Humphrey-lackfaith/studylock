package com.studylock.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.KeyboardHide
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studylock.app.data.ExamEntity
import com.studylock.app.data.StudyTaskEntity
import com.studylock.app.data.SubjectEntity
import com.studylock.app.data.TaskStatus
import com.studylock.app.domain.ExportRange
import com.studylock.app.domain.ReportExporter
import com.studylock.app.ui.StudyLockViewModel
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodayScreen(
    viewModel: StudyLockViewModel,
    onGoToFocus: (StudyTaskEntity) -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val selectedDate by viewModel.selectedDate.collectAsStateWithLifecycle()
    val tasks by viewModel.tasksForSelectedDate.collectAsStateWithLifecycle()
    val subjects by viewModel.subjects.collectAsStateWithLifecycle()
    val dailyReview by viewModel.dailyReview.collectAsStateWithLifecycle()
    val exams by viewModel.exams.collectAsStateWithLifecycle()

    val subjectColorMap = remember(subjects) {
        subjects.associate { it.name to Color(it.colorHex) }
    }

    var editingTask by remember { mutableStateOf<StudyTaskEntity?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showAllExamsDialog by remember { mutableStateOf(false) }

    // Daily review local draft synced to selected date
    var reflectionDraft by remember(selectedDate, dailyReview) {
        mutableStateOf(dailyReview?.reflection ?: "")
    }
    var tomorrowHoursDraft by remember(selectedDate, dailyReview) {
        mutableStateOf((dailyReview?.tomorrowPlannedHours ?: 7.0f).toString())
    }

    // Auto-save daily review silently after 600ms of inactivity so edits are never lost
    LaunchedEffect(selectedDate, reflectionDraft, tomorrowHoursDraft) {
        val currentStoredReflection = dailyReview?.reflection ?: ""
        val currentStoredHours = (dailyReview?.tomorrowPlannedHours ?: 7.0f).toString()
        if (reflectionDraft != currentStoredReflection || tomorrowHoursDraft != currentStoredHours) {
            kotlinx.coroutines.delay(600L)
            val h = tomorrowHoursDraft.toFloatOrNull() ?: (dailyReview?.tomorrowPlannedHours ?: 7.0f)
            viewModel.saveDailyReview(selectedDate, reflectionDraft, h, showToast = false)
        }
    }

    val today = remember { LocalDate.now() }
    val selectedLocalDate = remember(selectedDate) {
        runCatching { LocalDate.parse(selectedDate) }.getOrElse { today }
    }

    // Build 22-day strip centered around selectedDate
    val dateStrip = remember(selectedDate) {
        (-5..16).map { selectedLocalDate.plusDays(it.toLong()) }
    }
    val stripState = rememberLazyListState()
    LaunchedEffect(selectedDate) {
        val idx = dateStrip.indexOf(selectedLocalDate)
        if (idx >= 0) stripState.animateScrollToItem((idx - 2).coerceAtLeast(0))
    }

    val examsOnSelectedDate = remember(exams, selectedDate) {
        exams.filter { it.date == selectedDate }
    }
    val nextUpcomingExam = remember(exams, today) {
        exams.firstOrNull {
            val d = runCatching { LocalDate.parse(it.date) }.getOrNull()
            d != null && !d.isBefore(today)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("今日复习任务", fontWeight = FontWeight.Bold)
                        Text(
                            text = formatDateHeader(selectedLocalDate),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    TextButton(onClick = { viewModel.selectDate(today.toString()) }) {
                        Text("今天")
                    }
                    IconButton(onClick = { showExportDialog = true }) {
                        Icon(Icons.Default.IosShare, contentDescription = "一键导出汇报")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showCreateDialog = true }) {
                Icon(Icons.Default.Add, contentDescription = "新增任务")
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Exam Countdown Banner
            if (nextUpcomingExam != null) {
                item(key = "exam_countdown_banner") {
                    ExamCountdownBanner(
                        exam = nextUpcomingExam,
                        today = today,
                        totalRemainingExams = exams.count {
                            val d = runCatching { LocalDate.parse(it.date) }.getOrNull()
                            d != null && !d.isBefore(today)
                        },
                        onClick = { showAllExamsDialog = true }
                    )
                }
            }

            // 2. Date Selector Strip
            item(key = "date_strip") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    IconButton(onClick = { viewModel.shiftDate(-1) }) {
                        Icon(Icons.Default.ChevronLeft, contentDescription = "前一天")
                    }
                    LazyRow(
                        state = stripState,
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(dateStrip, key = { it.toString() }) { date ->
                            val isSelected = date == selectedLocalDate
                            val isToday = date == today
                            val hasExam = exams.any { it.date == date.toString() }
                            DateChipItem(
                                date = date,
                                isSelected = isSelected,
                                isToday = isToday,
                                hasExam = hasExam,
                                onClick = { viewModel.selectDate(date.toString()) }
                            )
                        }
                    }
                    IconButton(onClick = { viewModel.shiftDate(1) }) {
                        Icon(Icons.Default.ChevronRight, contentDescription = "后一天")
                    }
                }
            }

            // 3. Exam Highlight Card(s) if selectedDate is an exam day
            if (examsOnSelectedDate.isNotEmpty()) {
                items(examsOnSelectedDate, key = { "exam_day_${it.id}" }) { exam ->
                    ExamDayCard(exam = exam)
                }
            }

            // 4. Daily Summary Card + Export CTA
            item(key = "daily_summary") {
                DailySummaryCard(
                    tasks = tasks,
                    onExportClick = { showExportDialog = true }
                )
            }

            // 5. Task List
            if (tasks.isEmpty()) {
                item(key = "empty_tasks") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("这一天还没有安排复习任务", style = MaterialTheme.typography.titleSmall)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "可点击右下角 + 手动添加，或在「计划与统计」导入你的复习计划",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(tasks, key = { it.id }) { task ->
                    val subjectColor = subjectColorMap[task.subjectName] ?: MaterialTheme.colorScheme.primary
                    TaskCard(
                        task = task,
                        subjectColor = subjectColor,
                        onCycleStatus = { viewModel.cycleTaskStatus(task) },
                        onFocusClick = { onGoToFocus(task) },
                        onClick = { editingTask = task }
                    )
                }
            }

            // 6. Daily Review Card
            item(key = "daily_review") {
                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            "今日总复盘（导出时将发给 AI）",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = reflectionDraft,
                            onValueChange = { reflectionDraft = it },
                            label = { Text("精力状态 / 今日得失 / 需要调整的地方") },
                            minLines = 2,
                            maxLines = 4,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(
                                onDone = {
                                    focusManager.clearFocus()
                                    keyboardController?.hide()
                                }
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(
                                value = tomorrowHoursDraft,
                                onValueChange = { tomorrowHoursDraft = it },
                                label = { Text("明日可用时长(h)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Decimal,
                                    imeAction = ImeAction.Done
                                ),
                                keyboardActions = KeyboardActions(
                                    onDone = {
                                        focusManager.clearFocus()
                                        keyboardController?.hide()
                                    }
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    val h = tomorrowHoursDraft.toFloatOrNull() ?: 7.0f
                                    viewModel.saveDailyReview(selectedDate, reflectionDraft, h)
                                }
                            ) {
                                Text("保存复盘")
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(72.dp)) }
        }
    }

    // Edit / Check-in BottomSheet
    editingTask?.let { task ->
        val initialActual = remember(task.id) { task.actualMinutes }
        TaskDetailSheet(
            task = task,
            subjects = subjects,
            onDismiss = { editingTask = null },
            onSave = { updated ->
                viewModel.saveTask(updated, initialActualMinutes = initialActual)
                editingTask = null
            },
            onDelete = {
                viewModel.deleteTask(task)
                editingTask = null
            }
        )
    }

    // Create Task Dialog
    if (showCreateDialog) {
        CreateTaskDialog(
            date = selectedDate,
            subjects = subjects,
            onDismiss = { showCreateDialog = false },
            onCreate = { newTask ->
                viewModel.saveTask(newTask)
                showCreateDialog = false
            }
        )
    }

    // Export Markdown Report Dialog
    if (showExportDialog) {
        ExportMarkdownDialog(
            onDismiss = { showExportDialog = false },
            onExport = { range ->
                showExportDialog = false
                viewModel.exportMarkdownReport(range) { result ->
                    ReportExporter.launchShareSheet(context, result)
                }
            }
        )
    }

    // All Exams Overview Dialog
    if (showAllExamsDialog) {
        AlertDialog(
            onDismissRequest = { showAllExamsDialog = false },
            title = { Text("期末考试倒计时总览") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    exams.forEach { exam ->
                        val d = runCatching { LocalDate.parse(exam.date) }.getOrNull()
                        val daysLeft = d?.let { ChronoUnit.DAYS.between(today, it) }
                        val badge = when {
                            daysLeft == null -> ""
                            daysLeft < 0 -> "已考完"
                            daysLeft == 0L -> "今天开考"
                            else -> "剩 ${daysLeft} 天"
                        }
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(exam.subjectName, fontWeight = FontWeight.SemiBold)
                                Text(
                                    badge,
                                    color = if ((daysLeft ?: 99) in 0..3) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                "${exam.date}  ${exam.startTime}~${exam.endTime}  ${exam.examType}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (exam.location.isNotBlank()) {
                                Text(
                                    "地点：${exam.location}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            HorizontalDivider()
                        }
                    }
                    Text(
                        "提示：可在「计划与统计」页点击任意考试编辑考场地点。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showAllExamsDialog = false }) { Text("知道了") }
            }
        )
    }
}

@Composable
private fun ExamCountdownBanner(
    exam: ExamEntity,
    today: LocalDate,
    totalRemainingExams: Int,
    onClick: () -> Unit
) {
    val examDate = runCatching { LocalDate.parse(exam.date) }.getOrNull()
    val daysLeft = examDate?.let { ChronoUnit.DAYS.between(today, it) } ?: 0L
    val countdownText = when {
        daysLeft <= 0L -> "今天开考"
        else -> "还有 $daysLeft 天"
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Icon(
                    Icons.Default.Event,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onTertiaryContainer
                )
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        "下一场考试：${exam.subjectName}（$countdownText）",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                    Text(
                        "${exam.date} ${exam.startTime}~${exam.endTime} · ${exam.location.ifBlank { "地点待补充" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.tertiary
            ) {
                Text(
                    "剩${totalRemainingExams}门",
                    color = MaterialTheme.colorScheme.onTertiary,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun ExamDayCard(exam: ExamEntity) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "🎯 今日考试：${exam.subjectName}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primary
                ) {
                    Text(
                        exam.examType,
                        color = MaterialTheme.colorScheme.onPrimary,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "时间：${exam.startTime} ~ ${exam.endTime}   地点：${exam.location.ifBlank { "待补充" }}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Text(
                "（考试日程不计入普通复习任务完成率）",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
            )
        }
    }
}

@Composable
private fun DateChipItem(
    date: LocalDate,
    isSelected: Boolean,
    isToday: Boolean,
    hasExam: Boolean,
    onClick: () -> Unit
) {
    val bgColor = when {
        isSelected -> MaterialTheme.colorScheme.primary
        isToday -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surface
    }
    val textColor = when {
        isSelected -> MaterialTheme.colorScheme.onPrimary
        isToday -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        tonalElevation = if (isSelected) 0.dp else 1.dp,
        modifier = Modifier
            .width(52.dp)
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = weekdayShort(date.dayOfWeek),
                style = MaterialTheme.typography.labelSmall,
                color = textColor.copy(alpha = 0.8f)
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "${date.monthValue}/${date.dayOfMonth}",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = textColor
            )
            if (hasExam) {
                Spacer(Modifier.height(3.dp))
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.tertiary)
                )
            }
        }
    }
}

@Composable
private fun DailySummaryCard(
    tasks: List<StudyTaskEntity>,
    onExportClick: () -> Unit
) {
    val plannedHours = tasks.sumOf { it.plannedMinutes } / 60.0
    val actualHours = tasks.sumOf { it.actualMinutes } / 60.0
    val completed = tasks.count { it.status == TaskStatus.COMPLETED }
    val total = tasks.size
    val progress = if (total == 0) 0f else completed.toFloat() / total.toFloat()

    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        "计划 ${String.format(Locale.US, "%.1f", plannedHours)}h ｜ 已专注 ${String.format(Locale.US, "%.1f", actualHours)}h",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "任务进度：$completed / $total（${(progress * 100).toInt()}%）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FilledTonalButton(onClick = onExportClick) {
                    Icon(Icons.Default.IosShare, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("导出汇报")
                }
            }
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
            )
        }
    }
}

@Composable
private fun TaskCard(
    task: StudyTaskEntity,
    subjectColor: Color,
    onCycleStatus: () -> Unit,
    onFocusClick: () -> Unit,
    onClick: () -> Unit
) {
    val isDone = task.status == TaskStatus.COMPLETED
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(
            containerColor = if (isDone) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isDone) 0.dp else 1.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = subjectColor.copy(alpha = 0.16f)
                    ) {
                        Text(
                            task.subjectName,
                            color = subjectColor,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "${formatMin(task.actualMinutes)} / ${formatMin(task.plannedMinutes)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                AssistChip(
                    onClick = onCycleStatus,
                    label = {
                        Text(
                            TaskStatus.reportBadge(task.status),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                )
            }

            Spacer(Modifier.height(6.dp))
            Text(
                text = task.details.ifBlank { task.title },
                style = MaterialTheme.typography.bodyMedium,
                textDecoration = if (isDone) TextDecoration.LineThrough else TextDecoration.None,
                color = if (isDone) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis
            )

            if (task.mastery > 0 || task.notes.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (task.mastery > 0) {
                        Text(
                            "⭐".repeat(task.mastery),
                            style = MaterialTheme.typography.labelSmall
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    if (task.notes.isNotBlank()) {
                        Text(
                            "备注：${task.notes}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.tertiary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onClick) {
                    Text("打卡 / 备注")
                }
                Spacer(Modifier.width(4.dp))
                FilledTonalButton(
                    onClick = onFocusClick,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("去专注")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskDetailSheet(
    task: StudyTaskEntity,
    subjects: List<SubjectEntity>,
    onDismiss: () -> Unit,
    onSave: (StudyTaskEntity) -> Unit,
    onDelete: () -> Unit
) {
    var status by remember { mutableIntStateOf(task.status) }
    var mastery by remember { mutableIntStateOf(task.mastery) }
    var actualMinutesText by remember { mutableStateOf(task.actualMinutes.toString()) }
    var plannedMinutesText by remember { mutableStateOf(task.plannedMinutes.toString()) }
    var details by remember { mutableStateOf(task.details.ifBlank { task.title }) }
    var notes by remember { mutableStateOf(task.notes) }
    var selectedSubject by remember { mutableStateOf(task.subjectName) }

    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val dismissKeyboard: () -> Unit = {
        focusManager.clearFocus()
        keyboardController?.hide()
    }
    val doSave: () -> Unit = {
        dismissKeyboard()
        val cleanDetails = details.trim()
        val shortTitle = if (cleanDetails.length > 68) cleanDetails.take(67) + "…" else cleanDetails
        onSave(
            task.copy(
                subjectName = selectedSubject,
                title = shortTitle.ifBlank { task.title },
                details = cleanDetails,
                plannedMinutes = plannedMinutesText.toIntOrNull()?.coerceAtLeast(5) ?: task.plannedMinutes,
                actualMinutes = actualMinutesText.toIntOrNull()?.coerceAtLeast(0) ?: task.actualMinutes,
                status = status,
                mastery = mastery,
                notes = notes.trim()
            )
        )
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = doSave,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("任务打卡与编辑", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = dismissKeyboard) {
                        Icon(Icons.Default.KeyboardHide, contentDescription = "收起键盘")
                    }
                    TextButton(onClick = doSave) {
                        Text("保存", fontWeight = FontWeight.Bold)
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.Delete, contentDescription = "删除", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }

            // Status chips
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    TaskStatus.NOT_STARTED to "未开始",
                    TaskStatus.IN_PROGRESS to "进行中",
                    TaskStatus.COMPLETED to "已完成"
                ).forEach { (value, label) ->
                    FilterChip(
                        selected = status == value,
                        onClick = { status = value },
                        label = { Text(label) }
                    )
                }
            }

            // Mastery rating
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("掌握程度：", style = MaterialTheme.typography.bodyMedium)
                (1..5).forEach { star ->
                    IconButton(onClick = { mastery = if (mastery == star) 0 else star }) {
                        Icon(
                            imageVector = if (star <= mastery) Icons.Filled.Star else Icons.Outlined.StarBorder,
                            contentDescription = "$star 星",
                            tint = if (star <= mastery) Color(0xFFE5A00D) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Subject chips
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(subjects) { subj ->
                    FilterChip(
                        selected = selectedSubject == subj.name,
                        onClick = { selectedSubject = subj.name },
                        label = { Text(subj.name) }
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = plannedMinutesText,
                    onValueChange = { plannedMinutesText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("计划时长(分钟)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { dismissKeyboard() }),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = actualMinutesText,
                    onValueChange = { actualMinutesText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("实际投入(分钟)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { dismissKeyboard() }),
                    modifier = Modifier.weight(1f)
                )
            }

            OutlinedTextField(
                value = details,
                onValueChange = { details = it },
                label = { Text("复习内容与起止页码") },
                minLines = 2,
                maxLines = 4,
                trailingIcon = {
                    IconButton(onClick = dismissKeyboard) {
                        Icon(Icons.Default.Check, contentDescription = "完成输入")
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { dismissKeyboard() }),
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("卡壳点 / 备注（如：某章公式不熟、多选题易错）") },
                minLines = 2,
                maxLines = 3,
                trailingIcon = {
                    IconButton(onClick = dismissKeyboard) {
                        Icon(Icons.Default.Check, contentDescription = "完成输入")
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { dismissKeyboard() }),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp),
                horizontalArrangement = Arrangement.End
            ) {
                OutlinedButton(onClick = onDismiss) { Text("放弃修改") }
                Spacer(Modifier.width(10.dp))
                Button(onClick = doSave) {
                    Text("保存并关闭")
                }
            }
        }
    }
}

@Composable
private fun CreateTaskDialog(
    date: String,
    subjects: List<SubjectEntity>,
    onDismiss: () -> Unit,
    onCreate: (StudyTaskEntity) -> Unit
) {
    var selectedSubject by remember { mutableStateOf(subjects.firstOrNull()?.name ?: "高等数学") }
    var details by remember { mutableStateOf("") }
    var plannedMinutesText by remember { mutableStateOf("60") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新增复习任务（$date）") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(subjects) { subj ->
                        FilterChip(
                            selected = selectedSubject == subj.name,
                            onClick = { selectedSubject = subj.name },
                            label = { Text(subj.name) }
                        )
                    }
                }
                OutlinedTextField(
                    value = plannedMinutesText,
                    onValueChange = { plannedMinutesText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("计划时长（分钟）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = details,
                    onValueChange = { details = it },
                    label = { Text("任务内容与页码") },
                    minLines = 2,
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = details.isNotBlank(),
                onClick = {
                    val clean = details.trim()
                    val short = if (clean.length > 68) clean.take(67) + "…" else clean
                    onCreate(
                        StudyTaskEntity(
                            date = date,
                            subjectName = selectedSubject,
                            title = short,
                            details = clean,
                            plannedMinutes = plannedMinutesText.toIntOrNull()?.coerceAtLeast(5) ?: 60
                        )
                    )
                }
            ) { Text("添加") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}

@Composable
fun ExportMarkdownDialog(
    onDismiss: () -> Unit,
    onExport: (ExportRange) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("一键导出 AI 汇报（.md）") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "将自动保存到 Download/StudyLock/ 并拉起系统分享面板（可直接发给微信/QQ/AI）：",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                ExportRange.entries.forEach { range ->
                    FilledTonalButton(
                        onClick = { onExport(range) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("导出 ${range.label} 进度汇报 (.md)")
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}

private fun formatDateHeader(date: LocalDate): String {
    return "${date.year}年${date.monthValue}月${date.dayOfMonth}日 ${weekdayShort(date.dayOfWeek)}"
}

private fun weekdayShort(dow: DayOfWeek): String = when (dow) {
    DayOfWeek.MONDAY -> "周一"
    DayOfWeek.TUESDAY -> "周二"
    DayOfWeek.WEDNESDAY -> "周三"
    DayOfWeek.THURSDAY -> "周四"
    DayOfWeek.FRIDAY -> "周五"
    DayOfWeek.SATURDAY -> "周六"
    DayOfWeek.SUNDAY -> "周日"
}

private fun formatMin(minutes: Int): String {
    return if (minutes >= 60 && minutes % 60 == 0) {
        "${minutes / 60}h"
    } else if (minutes >= 60) {
        String.format(Locale.US, "%.1fh", minutes / 60.0)
    } else {
        "${minutes}m"
    }
}
