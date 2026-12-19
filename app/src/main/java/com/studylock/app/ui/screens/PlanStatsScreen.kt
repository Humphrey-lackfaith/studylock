package com.studylock.app.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.studylock.app.data.ExamEntity
import com.studylock.app.data.TaskStatus
import com.studylock.app.domain.ReportExporter
import com.studylock.app.ui.StudyLockViewModel
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlanStatsScreen(viewModel: StudyLockViewModel) {
    val context = LocalContext.current
    val allTasks by viewModel.allTasks.collectAsStateWithLifecycle()
    val subjects by viewModel.subjects.collectAsStateWithLifecycle()
    val exams by viewModel.exams.collectAsStateWithLifecycle()
    val exportHistory by viewModel.exportHistory.collectAsStateWithLifecycle()

    var showPasteMarkdownDialog by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showAddSubjectDialog by remember { mutableStateOf(false) }
    var editingExam by remember { mutableStateOf<ExamEntity?>(null) }

    val today = remember { LocalDate.now() }

    val markdownPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val text = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            if (!text.isNullOrBlank()) {
                viewModel.importMarkdownPlan(text)
            }
        }
    }

    val jsonRestorePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val text = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            if (!text.isNullOrBlank()) {
                viewModel.restoreJsonBackup(text)
            }
        }
    }

    val subjectColorMap = remember(subjects) {
        subjects.associate { it.name to Color(it.colorHex) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("计划、考试与统计", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = { showAddSubjectDialog = true }) {
                        Icon(Icons.Default.Add, contentDescription = "新增科目")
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
            // 1. Plan Import & Export / Backup Card
            item(key = "import_export") {
                ElevatedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("计划导入与 AI 汇报导出", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "导入新 Markdown 计划时，仅覆盖未来/未完成日程，自动保留已打卡记录。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            FilledTonalButton(
                                onClick = { markdownPicker.launch(arrayOf("text/*", "application/octet-stream")) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("导入 .md 文件")
                            }
                            OutlinedButton(
                                onClick = { showPasteMarkdownDialog = true },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("粘贴计划文本")
                            }
                        }

                        Button(
                            onClick = { showExportDialog = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.IosShare, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("一键导出进度汇报（.md 发给 AI）")
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = {
                                    viewModel.exportJsonBackup { result ->
                                        ReportExporter.launchShareSheet(context, result)
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Backup, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("JSON 备份")
                            }
                            OutlinedButton(
                                onClick = { jsonRestorePicker.launch(arrayOf("application/json", "text/*", "application/octet-stream")) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("JSON 恢复")
                            }
                        }
                    }
                }
            }

            // 2. Exam Schedule & Countdown Section
            item(key = "exam_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("期末考试时间与考场倒计时", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    TextButton(
                        onClick = {
                            editingExam = ExamEntity(
                                subjectName = "",
                                date = today.plusDays(7).toString(),
                                startTime = "08:30",
                                endTime = "10:30",
                                location = "",
                                examType = "闭卷"
                            )
                        }
                    ) {
                        Text("+ 添加考试")
                    }
                }
            }

            items(exams, key = { "exam_${it.id}" }) { exam ->
                val d = runCatching { LocalDate.parse(exam.date) }.getOrNull()
                val daysLeft = d?.let { ChronoUnit.DAYS.between(today, it) }
                val countdownLabel = when {
                    daysLeft == null -> ""
                    daysLeft < 0 -> "已考完"
                    daysLeft == 0L -> "今天开考"
                    else -> "剩 ${daysLeft} 天"
                }

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { editingExam = exam },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(exam.subjectName, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                                Spacer(Modifier.width(8.dp))
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer
                                ) {
                                    Text(
                                        exam.examType,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "${exam.date}  ${exam.startTime}~${exam.endTime}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                "地点：${exam.location.ifBlank { "点击补充考场地点" }}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                countdownLabel,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = when {
                                    daysLeft != null && daysLeft < 0 -> MaterialTheme.colorScheme.onSurfaceVariant
                                    daysLeft != null && daysLeft <= 3 -> MaterialTheme.colorScheme.error
                                    else -> MaterialTheme.colorScheme.primary
                                }
                            )
                            Icon(
                                Icons.Default.Edit,
                                contentDescription = "编辑",
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // 3. Subject Cumulative Stats
            item(key = "stats_header") {
                val totalPlannedH = allTasks.sumOf { it.plannedMinutes } / 60.0
                val totalActualH = allTasks.sumOf { it.actualMinutes } / 60.0
                val completedAll = allTasks.count { it.status == TaskStatus.COMPLETED }
                Column {
                    Text("各科累计复习进度", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "总计已专注 ${String.format(Locale.US, "%.1f", totalActualH)}h / 计划 ${String.format(Locale.US, "%.1f", totalPlannedH)}h · 已完成 $completedAll / ${allTasks.size} 项",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            val groupedBySubject = allTasks.groupBy { it.subjectName }
                .entries
                .sortedByDescending { entry -> entry.value.sumOf { it.plannedMinutes } }

            items(groupedBySubject, key = { "stat_${it.key}" }) { (subjName, subjTasks) ->
                val plannedH = subjTasks.sumOf { it.plannedMinutes } / 60.0
                val actualH = subjTasks.sumOf { it.actualMinutes } / 60.0
                val done = subjTasks.count { it.status == TaskStatus.COMPLETED }
                val progress = if (subjTasks.isEmpty()) 0f else done.toFloat() / subjTasks.size.toFloat()
                val color = subjectColorMap[subjName] ?: MaterialTheme.colorScheme.primary

                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(subjName, fontWeight = FontWeight.Bold, color = color)
                            Text(
                                "${String.format(Locale.US, "%.1f", actualH)}h / ${String.format(Locale.US, "%.1f", plannedH)}h  ($done/${subjTasks.size})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { progress },
                            color = color,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                        )
                    }
                }
            }

            // 4. Export History
            if (exportHistory.isNotEmpty()) {
                item(key = "history_header") {
                    Text("历史导出记录", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                items(exportHistory, key = { "exp_${it.id}" }) { rec ->
                    val timeStr = remember(rec.timestamp) {
                        SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(rec.timestamp))
                    }
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("[${rec.format} · ${rec.rangeLabel}] ${rec.fileName}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                Spacer(Modifier.width(8.dp))
                                Text(timeStr, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(rec.filePath, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    // Paste Markdown Plan Dialog
    if (showPasteMarkdownDialog) {
        var mdText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPasteMarkdownDialog = false },
            title = { Text("粘贴 Markdown 复习计划") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "直接粘贴 AI 调整后的每日复习计划（支持 `### 12月22日` 或 `### 2026-12-22` + `- [ ] 【科目 · 时长】内容`）。仅覆盖未来/未完成日程。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = mdText,
                        onValueChange = { mdText = it },
                        minLines = 6,
                        maxLines = 12,
                        placeholder = { Text("粘贴 Markdown 计划内容…") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = mdText.isNotBlank(),
                    onClick = {
                        viewModel.importMarkdownPlan(mdText)
                        showPasteMarkdownDialog = false
                    }
                ) { Text("解析并导入") }
            },
            dismissButton = {
                TextButton(onClick = { showPasteMarkdownDialog = false }) { Text("取消") }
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

    // Add Custom Subject Dialog
    if (showAddSubjectDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddSubjectDialog = false },
            title = { Text("新增自定义科目") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("科目名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = name.isNotBlank(),
                    onClick = {
                        viewModel.addSubject(name, 0xFF455A64L)
                        showAddSubjectDialog = false
                    }
                ) { Text("添加") }
            },
            dismissButton = {
                TextButton(onClick = { showAddSubjectDialog = false }) { Text("取消") }
            }
        )
    }

    // Edit Exam Dialog
    editingExam?.let { exam ->
        var subject by remember(exam) { mutableStateOf(exam.subjectName) }
        var date by remember(exam) { mutableStateOf(exam.date) }
        var startTime by remember(exam) { mutableStateOf(exam.startTime) }
        var endTime by remember(exam) { mutableStateOf(exam.endTime) }
        var location by remember(exam) { mutableStateOf(exam.location) }
        var examType by remember(exam) { mutableStateOf(exam.examType) }

        AlertDialog(
            onDismissRequest = { editingExam = null },
            title = { Text(if (exam.id == 0L) "添加考试" else "编辑考试信息") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = subject, onValueChange = { subject = it }, label = { Text("科目") }, singleLine = true)
                    OutlinedTextField(value = date, onValueChange = { date = it }, label = { Text("日期 (YYYY-MM-DD)") }, singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = startTime, onValueChange = { startTime = it }, label = { Text("开始") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = endTime, onValueChange = { endTime = it }, label = { Text("结束") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    OutlinedTextField(value = location, onValueChange = { location = it }, label = { Text("考场地点") }, singleLine = true)
                    OutlinedTextField(value = examType, onValueChange = { examType = it }, label = { Text("方式（如 闭卷/开卷）") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(
                    enabled = subject.isNotBlank() && date.isNotBlank(),
                    onClick = {
                        viewModel.saveExam(
                            exam.copy(
                                subjectName = subject.trim(),
                                date = date.trim(),
                                startTime = startTime.trim(),
                                endTime = endTime.trim(),
                                location = location.trim(),
                                examType = examType.trim().ifBlank { "闭卷" }
                            )
                        )
                        editingExam = null
                    }
                ) { Text("保存") }
            },
            dismissButton = {
                Row {
                    if (exam.id != 0L) {
                        TextButton(onClick = {
                            viewModel.deleteExam(exam)
                            editingExam = null
                        }) { Text("删除", color = MaterialTheme.colorScheme.error) }
                    }
                    TextButton(onClick = { editingExam = null }) { Text("取消") }
                }
            }
        )
    }
}
