package com.studylock.app.domain

import com.studylock.app.data.StudyTaskEntity
import com.studylock.app.data.TaskStatus
import java.time.LocalDate
import kotlin.math.roundToInt

object MarkdownPlanParser {

    private val isoDateRegex = Regex("""(\d{4})[-/.](\d{1,2})[-/.](\d{1,2})""")
    private val cnDateRegex = Regex("""(\d{1,2})月(\d{1,2})日""")
    private val bracketHeaderRegex = Regex("""【([^】]+)】""")
    private val hoursRegex = Regex("""(\d+(?:\.\d+)?)\s*(?:h|H|小时)""")
    private val minutesRegex = Regex("""(\d+)\s*(?:m|min|分钟)""")

    fun parseTasks(markdown: String, defaultBaseYear: Int = LocalDate.now().year): List<StudyTaskEntity> {
        val result = mutableListOf<StudyTaskEntity>()
        var currentDate: String? = null
        var sortOrder = 0

        for (rawLine in markdown.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            // Detect date heading (e.g., ### 12月20日（周日）｜共 7.0 小时  or  ### 2026-12-20)
            if (line.startsWith("#")) {
                val parsedDate = extractDate(line, defaultBaseYear)
                if (parsedDate != null) {
                    currentDate = parsedDate
                    sortOrder = 0
                }
                continue
            }

            // Detect task bullet line
            if (currentDate != null && (line.startsWith("- [") || line.startsWith("- ") || line.startsWith("* "))) {
                // Skip exam lines (handled by Exam countdown cards)
                if (line.contains("🎯") || (line.contains("参加《") && line.contains("考试"))) {
                    continue
                }

                val isCompleted = line.startsWith("- [x]", ignoreCase = true)
                val body = line
                    .removePrefix("- [ ]")
                    .removePrefix("- [x]")
                    .removePrefix("- [X]")
                    .removePrefix("- ")
                    .removePrefix("* ")
                    .trim()

                if (body.isEmpty()) continue

                val bracketMatch = bracketHeaderRegex.find(body)
                val bracketText = bracketMatch?.groupValues?.get(1)?.trim().orEmpty()
                val plannedMinutes = extractDurationMinutes(bracketText)
                    ?: extractDurationMinutes(body)
                    ?: 60

                val subjectName = detectSubject(bracketText)

                // Clean markdown bold markers for readable title & details
                val cleanedBody = if (bracketMatch != null) {
                    body.replaceFirst(bracketMatch.value, "")
                        .replace("**", "")
                        .trim()
                        .trimStart('：', ':', '｜', '|', ' ')
                } else {
                    body.replace("**", "").trim()
                }

                val displayTitle = cleanedBody.ifEmpty { bracketText.ifEmpty { subjectName } }
                val shortTitle = buildShortTitle(displayTitle, bracketText)

                result.add(
                    StudyTaskEntity(
                        date = currentDate,
                        subjectName = subjectName,
                        title = shortTitle,
                        details = displayTitle,
                        plannedMinutes = plannedMinutes,
                        actualMinutes = 0,
                        status = if (isCompleted) TaskStatus.COMPLETED else TaskStatus.NOT_STARTED,
                        mastery = 0,
                        notes = "",
                        sortOrder = sortOrder++
                    )
                )
            }
        }
        return result
    }

    private fun extractDate(heading: String, baseYear: Int): String? {
        isoDateRegex.find(heading)?.let { m ->
            val y = m.groupValues[1].toInt()
            val mo = m.groupValues[2].toInt().coerceIn(1, 12)
            val d = m.groupValues[3].toInt().coerceIn(1, 31)
            return "%04d-%02d-%02d".format(y, mo, d)
        }
        cnDateRegex.find(heading)?.let { m ->
            val mo = m.groupValues[1].toInt().coerceIn(1, 12)
            val d = m.groupValues[2].toInt().coerceIn(1, 31)
            val y = if (mo <= 6 && LocalDate.now().monthValue >= 9) baseYear + 1 else baseYear
            return runCatching { LocalDate.of(y, mo, d).toString() }.getOrNull()
        }
        return null
    }

    private fun extractDurationMinutes(text: String): Int? {
        hoursRegex.find(text)?.let { m ->
            val h = m.groupValues[1].toDoubleOrNull() ?: return@let
            return (h * 60.0).roundToInt().coerceAtLeast(5)
        }
        minutesRegex.find(text)?.let { m ->
            val mins = m.groupValues[1].toIntOrNull() ?: return@let
            return mins.coerceAtLeast(5)
        }
        return null
    }

    private fun detectSubject(bracketText: String): String {
        val rawPart = bracketText.split("·", "|", "｜", "/", "-").firstOrNull()?.trim().orEmpty()
        if (rawPart.isNotEmpty() &&
            !rawPart.contains("上午") &&
            !rawPart.contains("下午") &&
            !rawPart.contains("晚上") &&
            !rawPart.contains("早晨")
        ) {
            return rawPart
        }
        return "其他复习"
    }

    private fun buildShortTitle(details: String, bracketText: String): String {
        val clean = details.replace("`", "").trim()
        val timePrefix = when {
            bracketText.contains("早晨") -> "[早晨] "
            bracketText.contains("上午") -> "[上午] "
            bracketText.contains("下午") && bracketText.contains("晚上") -> "[下午+晚上] "
            bracketText.contains("下午") -> "[下午] "
            bracketText.contains("晚上") -> "[晚上] "
            else -> ""
        }
        val combined = timePrefix + clean
        return if (combined.length > 68) combined.take(67) + "…" else combined
    }
}
