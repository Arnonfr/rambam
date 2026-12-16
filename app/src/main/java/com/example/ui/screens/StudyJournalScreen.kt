package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.journal.StudyJournalRepository
import com.example.data.local.StudyHistoryStore
import com.example.domain.journal.*
import com.example.ui.components.StudyLineIcon
import com.example.ui.util.HebrewDateHelper
import com.example.ui.util.HebrewNumberFormatter
import java.time.DayOfWeek
import java.time.LocalDate

private val Ink = Color(0xFF17161F)
private val Muted = Color(0xFF686672)
private val Panel = Color(0xFFF8F8FB)

private fun cardColor(track: String) = when (track) {
    "one", "three" -> Color(0xFFFF873F)
    "mitzvot" -> Color(0xFF72D7E8)
    "chumash" -> Color(0xFFF4F66A)
    "shnayim_mikra" -> ShnayimMikraColor
    "tanya" -> Color(0xFFF0A0DD)
    "hayom_yom" -> Color(0xFFC5B8F5)
    else -> Color(0xFF9FDEEF)
}

/** The home colors, deepened enough to be seen as small dots on white. */
private fun dotColor(track: String) = when (track) {
    "one", "three" -> Color(0xFFF26B1D)
    "mitzvot" -> Color(0xFF1AA6BD)
    "chumash" -> Color(0xFFD9BC00)
    "shnayim_mikra" -> Color(0xFF45B336)
    "tanya" -> Color(0xFFE35CC4)
    "hayom_yom" -> Color(0xFF8F78EE)
    else -> Color(0xFF3F93C9)
}

private fun dayText(date: LocalDate): String {
    val weekday = if (date.dayOfWeek == DayOfWeek.SATURDAY) "שבת" else "יום ${HebrewDateHelper.getHebrewDayOfWeekName(date.dayOfWeek)}"
    return "$weekday, ${HebrewNumberFormatter.toHebrewNumeral(HebrewMonth.dayOfMonth(date), true)} ב${HebrewMonth.monthName(date)}"
}

@Composable
fun StudyJournalScreen(
    state: StudyJournalState,
    today: LocalDate,
    onBack: () -> Unit,
    onSelectDate: (LocalDate) -> Unit,
    onStepMonth: (forward: Boolean) -> Unit,
    onOpenStudy: (String) -> Unit,
    onToggleStudy: (String) -> Unit,
    onCompleteDay: () -> Unit,
    onUndo: () -> Unit
) {
    BackHandler(onBack = onBack)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Box(Modifier.fillMaxSize().background(Panel)) {
            LazyColumn(Modifier.fillMaxSize().testTag("study_journal"), contentPadding = PaddingValues(bottom = 110.dp)) {
                item(key = "calendar") {
                    Column(Modifier.fillMaxWidth().background(Color.White).padding(bottom = 14.dp)) {
                        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 6.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = onBack, modifier = Modifier.testTag("journal_back")) {
                                Icon(Icons.Default.KeyboardArrowRight, "חזרה", tint = Ink)
                            }
                            Text("יומן הלימוד שלי", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink,
                                modifier = Modifier.weight(1f).semantics { heading() })
                            OutlinedButton(onClick = { onSelectDate(today) }, contentPadding = PaddingValues(horizontal = 16.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Ink),
                                modifier = Modifier.testTag("journal_today")) { Text("היום", fontSize = 13.sp) }
                        }
                        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { onStepMonth(false) }, modifier = Modifier.testTag("journal_previous_month")) {
                                Icon(Icons.Default.KeyboardArrowRight, "החודש הקודם", tint = Ink)
                            }
                            Text(state.month.title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Ink, textAlign = TextAlign.Center,
                                modifier = Modifier.weight(1f).testTag("journal_month").semantics { liveRegion = LiveRegionMode.Polite })
                            IconButton(onClick = { onStepMonth(true) }, modifier = Modifier.testTag("journal_next_month")) {
                                Icon(Icons.Default.KeyboardArrowLeft, "החודש הבא", tint = Ink)
                            }
                        }
                        MonthGrid(state, today, onSelectDate)
                        Legend(state)
                    }
                }
                item(key = "day_title") {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(dayText(state.selectedDate), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Ink,
                            modifier = Modifier.weight(1f).testTag("journal_day_title"))
                        if (state.studies.isNotEmpty()) Text(
                            "${state.studies.count { it.status == StudyDayStatus.COMPLETED }} מתוך ${state.studies.size} נלמדו",
                            fontSize = 13.sp, color = Muted, modifier = Modifier.testTag("journal_count"))
                    }
                }
                items(state.studies, key = { it.track }) { study ->
                    StudyCard(study, enabled = !state.opening, onOpen = { onOpenStudy(study.track) }, onToggle = { onToggleStudy(study.track) })
                }
                if (state.studies.any { it.status != StudyDayStatus.COMPLETED } && state.selectedDate <= today) item(key = "complete_day") {
                    Button(onClick = onCompleteDay, shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = Color.White),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).heightIn(min = 50.dp)
                            .testTag("journal_complete_day")) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("סימון כל השיעורים כנלמדו", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            state.undo?.let { undo ->
                Row(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp).fillMaxWidth()
                    .background(Ink, RoundedCornerShape(16.dp)).padding(start = 16.dp, end = 6.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically) {
                    Text(undo.message, color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f).padding(vertical = 12.dp))
                    TextButton(onClick = onUndo, modifier = Modifier.testTag("journal_undo")) {
                        Text("ביטול", color = Color(0xFFF4F66A), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthGrid(state: StudyJournalState, today: LocalDate, onSelectDate: (LocalDate) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Row(Modifier.fillMaxWidth().clearAndSetSemantics { }) {
            listOf("א׳", "ב׳", "ג׳", "ד׳", "ה׳", "ו׳", "שבת").forEach {
                Text(it, fontSize = 12.sp, color = Muted, textAlign = TextAlign.Center, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
            }
        }
        HorizontalDivider(color = Color(0xFFE6E5EA))
        Spacer(Modifier.height(6.dp))
        val cells: List<LocalDate?> = List(state.month.leadingBlanks) { null } + state.month.days
        cells.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                (week + List(7 - week.size) { null }).forEach { date ->
                    if (date == null) Spacer(Modifier.weight(1f))
                    else DayCell(date, state.summaries[date], date == state.selectedDate, date == today, date > today,
                        { onSelectDate(date) }, Modifier.weight(1f))
                }
            }
        }
    }
}

private fun describe(date: LocalDate, summary: JournalDaySummary?, today: Boolean, future: Boolean): String {
    fun names(tracks: List<String>) = tracks.joinToString(", ") { StudyJournalRepository.title(it) }
    val status = when {
        summary?.allDone == true -> "הכול נלמד"
        future -> "יום עתידי"
        summary == null || !summary.documented -> "אין תיעוד"
        summary.remaining.isEmpty() -> "נלמד: ${names(summary.completed)}"
        else -> "נותר: ${names(summary.remaining)}"
    }
    return listOfNotNull(dayText(date), "היום".takeIf { today }, status).joinToString(", ")
}

@Composable
private fun DayCell(date: LocalDate, summary: JournalDaySummary?, selected: Boolean, isToday: Boolean, future: Boolean,
    onClick: () -> Unit, modifier: Modifier) {
    val shape = RoundedCornerShape(13.dp)
    val faint = future || summary?.documented != true
    val text = describe(date, summary, isToday, future)
    Column(modifier.padding(1.dp).heightIn(min = 50.dp).clip(shape)
        .background(if (selected) Ink else Color.Transparent)
        .then(if (isToday) Modifier.border(1.5.dp, Ink, shape) else Modifier)
        .selectable(selected = selected, role = Role.Button, onClick = onClick)
        .testTag("journal_day_$date")
        .semantics(mergeDescendants = true) { contentDescription = text }
        .padding(vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(HebrewNumberFormatter.toHebrewNumeral(HebrewMonth.dayOfMonth(date), true), fontSize = 15.sp, maxLines = 1,
            fontWeight = if (faint) FontWeight.Normal else FontWeight.Bold, modifier = Modifier.clearAndSetSemantics { },
            color = if (selected) Color.White else if (faint && !isToday) Color(0xFF8E8C97) else Ink)
        Row(Modifier.height(16.dp).clearAndSetSemantics { }, verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            if (summary?.allDone == true) Icon(Icons.Default.Check, null, Modifier.size(15.dp), tint = if (selected) Color.White else Ink)
            else {
                val remaining = summary?.remaining.orEmpty()
                val shown = if (remaining.size > 4) 3 else remaining.size
                remaining.take(shown).forEach { Box(Modifier.size(6.dp).background(dotColor(it), CircleShape)) }
                if (remaining.size > shown) Text("+${remaining.size - shown}", fontSize = 9.sp, lineHeight = 11.sp, maxLines = 1,
                    color = if (selected) Color.White else Muted)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Legend(state: StudyJournalState) {
    val used = state.summaries.values.flatMap { it.remaining }.toSet()
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp).clearAndSetSemantics { },
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        StudyHistoryStore.TRACKS.filter { it in used }.forEach { track ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).background(dotColor(track), CircleShape))
                Spacer(Modifier.width(5.dp))
                Text(StudyJournalRepository.title(track), fontSize = 11.sp, color = Muted)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Check, null, Modifier.size(13.dp), tint = Ink)
            Spacer(Modifier.width(4.dp))
            Text("הכול נלמד", fontSize = 11.sp, color = Muted)
        }
    }
}

@Composable
private fun StudyCard(study: JournalStudy, enabled: Boolean, onOpen: () -> Unit, onToggle: () -> Unit) {
    val done = study.status == StudyDayStatus.COMPLETED
    val status = when (study.status) {
        StudyDayStatus.COMPLETED -> "נלמד"
        StudyDayStatus.NO_RECORD -> "אין תיעוד"
        else -> null
    }
    // A long position or a large font gets its own line, so the touch areas never collide.
    val stacked = study.resumeText != null && (study.resumeText.length > 18 || LocalDensity.current.fontScale > 1.15f)
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp).clip(RoundedCornerShape(18.dp))
        .background(cardColor(study.track)).clickable(enabled = enabled, onClickLabel = "פתיחת השיעור", onClick = onOpen)
        .testTag("journal_study_${study.track}").padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 58.dp), verticalAlignment = Alignment.CenterVertically) {
            StudyLineIcon(study.track, Modifier.size(32.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(study.title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Ink)
                Text(listOfNotNull(status, study.subtitle.takeIf { it.isNotBlank() }).joinToString(" · "), fontSize = 12.sp,
                    lineHeight = 16.sp, color = Ink.copy(alpha = .8f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (study.resumeText != null && !stacked) ResumeButton(study, enabled, onOpen)
            Box(Modifier.size(48.dp).clip(CircleShape)
                .toggleable(value = done, role = Role.Checkbox, onValueChange = { onToggle() })
                .testTag("journal_toggle_${study.track}").semantics { contentDescription = "סימון ${study.title} כנלמד" },
                contentAlignment = Alignment.Center) {
                Box(Modifier.size(26.dp).background(if (done) Ink else Color.Transparent, CircleShape)
                    .border(1.5.dp, Ink, CircleShape), contentAlignment = Alignment.Center) {
                    if (done) Icon(Icons.Default.Check, null, Modifier.size(16.dp), tint = Color.White)
                }
            }
        }
        if (stacked) ResumeButton(study, enabled, onOpen, Modifier.padding(start = 42.dp, bottom = 4.dp))
    }
}

@Composable
private fun ResumeButton(study: JournalStudy, enabled: Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    OutlinedButton(onClick = onOpen, enabled = enabled, border = androidx.compose.foundation.BorderStroke(1.2.dp, Ink),
        contentPadding = PaddingValues(start = 12.dp, end = 6.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Ink, disabledContentColor = Ink),
        modifier = modifier.testTag("journal_resume_${study.track}")) {
        Text(study.resumeText.orEmpty(), fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Icon(Icons.Default.KeyboardArrowLeft, null, Modifier.size(18.dp))
    }
}
