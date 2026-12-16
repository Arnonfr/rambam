package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.ContentReadingAnchorManager
import com.example.data.local.StudyHistoryStore
import kotlinx.coroutines.flow.first
import kotlin.math.abs

/**
 * The row where the previous visit ended. It is read once on entry and stays put while the live
 * position moves on, so the mark is updated only on the next visit. Null when there is nothing to
 * mark: a first visit, a lesson that was only opened, or a lesson already completed.
 */
@Composable
fun rememberReaderStop(
    track: String,
    assignmentDate: String,
    contentId: String,
    rowKeys: List<String>,
    textRowKeys: List<String>,
    fallbackIndex: Int = -1
): String? {
    val context = LocalContext.current
    if (rowKeys.isEmpty() || textRowKeys.isEmpty()) return null
    val stop = rememberSaveable(track, assignmentDate, contentId) {
        if (StudyHistoryStore.get(context).record(track, assignmentDate)?.isPartial != true) return@rememberSaveable ""
        val anchor = ContentReadingAnchorManager(context).get("viewport_$contentId", assignmentDate)
        val saved = anchor?.let { rowKeys.indexOf(it.blockId) } ?: -1
        val index = if (saved >= 0) saved else fallbackIndex
        val texts = textRowKeys.toSet()
        val key = if (index < 0) null else (index..rowKeys.lastIndex).firstOrNull { rowKeys[it] in texts }?.let { rowKeys[it] }
        val atBeginning = key == textRowKeys.first() && (rowKeys.getOrNull(index) != key || (anchor?.textOffset ?: 0) == 0)
        key?.takeUnless { atBeginning }.orEmpty()
    }
    return stop.takeIf { it.isNotEmpty() }
}

/** Opening a lesson is not progress. It starts once the text has really moved. */
@Composable
fun RecordReadingStart(listState: LazyListState, track: String, assignmentDate: String, ready: Boolean) {
    val context = LocalContext.current
    val threshold = with(LocalDensity.current) { 24.dp.roundToPx() }
    LaunchedEffect(listState, track, assignmentDate, ready) {
        if (!ready || assignmentDate.isBlank()) return@LaunchedEffect
        val index = listState.firstVisibleItemIndex
        val offset = listState.firstVisibleItemScrollOffset
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .first { (i, o) -> i != index || abs(o - offset) > threshold }
        StudyHistoryStore.get(context).markStarted(track, assignmentDate)
    }
}

/** A thin line above the original unit. It lives inside the row, so list and audio indices never move. */
@Composable
fun StoppedHereStrip(color: Color, modifier: Modifier = Modifier, textColor: Color = MaterialTheme.colorScheme.onBackground) {
    Row(modifier.fillMaxWidth().padding(bottom = 6.dp).testTag("stopped_here"), verticalAlignment = Alignment.CenterVertically) {
        Text("כאן עצרת", fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium, color = textColor.copy(alpha = .72f))
        Spacer(Modifier.width(8.dp))
        HorizontalDivider(Modifier.weight(1f), thickness = 2.dp, color = color)
    }
}

/** Shown when the stop is deep inside a long unit, whose beginning is above the screen. */
@Composable
fun StoppedHereBadge(listState: LazyListState, stopIndex: Int, color: Color, modifier: Modifier = Modifier) {
    val hidden = with(LocalDensity.current) { 34.dp.roundToPx() }
    val visible by remember(listState, stopIndex) {
        derivedStateOf { stopIndex >= 0 && listState.firstVisibleItemIndex == stopIndex && listState.firstVisibleItemScrollOffset > hidden }
    }
    if (visible) Text("כאן עצרת", fontSize = 11.sp, lineHeight = 14.sp, color = Color.Black,
        modifier = modifier.padding(top = 58.dp, start = 12.dp)
            .background(color, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 2.dp).testTag("stopped_here_badge"))
}
