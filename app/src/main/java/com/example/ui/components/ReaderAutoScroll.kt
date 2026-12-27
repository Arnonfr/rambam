package com.example.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

private val AutoScrollSpeeds = listOf("0.5" to 12.dp, "0.75" to 18.dp, "1" to 24.dp, "1.5" to 36.dp, "2" to 48.dp)

@Stable
internal class ReaderAutoScrollState {
    var running by mutableStateOf(false)
}

@Composable
internal fun ReaderAutoScrollButton(
    state: ReaderAutoScrollState,
    listState: LazyListState,
    readerTheme: String,
    enabled: Boolean = true
) {
    var menuOpen by remember(state) { mutableStateOf(false) }
    var speedIndex by rememberSaveable { mutableIntStateOf(2) }
    val (speedLabel, speed) = AutoScrollSpeeds[speedIndex]
    val pixelsPerSecond = with(LocalDensity.current) { speed.toPx() }
    val currentSpeed by rememberUpdatedState(pixelsPerSecond)
    val ink = if (readerTheme in setOf("dark", "oled")) Color.White else Color.Black

    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        state.running = false
        menuOpen = false
    }
    LaunchedEffect(state, listState, state.running, enabled) {
        if (!state.running) return@LaunchedEffect
        try {
            if (enabled) {
                listState.scroll {
                    var previousFrame = withFrameNanos { it }
                    // A manual drag or another scroll request cancels this scroll mutation.
                    while (listState.canScrollForward) {
                        val frame = withFrameNanos { it }
                        val elapsed = (frame - previousFrame).coerceIn(0L, 50_000_000L)
                        scrollBy(currentSpeed * (elapsed / 1_000_000_000f))
                        previousFrame = frame
                    }
                }
            }
        } finally {
            state.running = false
            menuOpen = false
        }
    }

    Box {
        IconButton(
            onClick = { if (state.running) menuOpen = true else state.running = true },
            enabled = enabled && (state.running || listState.canScrollForward),
            modifier = Modifier.size(48.dp).testTag("reader_auto_scroll")
        ) {
            if (state.running) {
                Text("×$speedLabel", color = ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, modifier = Modifier.semantics {
                        contentDescription = "מהירות גלילה $speedLabel"
                    })
            } else {
                Icon(
                    Icons.Filled.PlayArrow, contentDescription = "התחלת גלילה אוטומטית",
                    modifier = Modifier.size(24.dp),
                    tint = ink.copy(alpha = if (enabled && listState.canScrollForward) 1f else 0.38f)
                )
            }
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            DropdownMenuItem(
                text = { Text("עצירת גלילה אוטומטית") },
                onClick = { state.running = false; menuOpen = false },
                modifier = Modifier.testTag("stop_reader_auto_scroll")
            )
            HorizontalDivider()
            Text("מהירות גלילה", Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.labelMedium)
            AutoScrollSpeeds.forEachIndexed { index, (label, _) ->
                DropdownMenuItem(
                    text = { Text("×$label") },
                    trailingIcon = { if (speedIndex == index) Text("✓") },
                    onClick = { speedIndex = index; menuOpen = false },
                    modifier = Modifier.testTag("reader_auto_scroll_speed_$index").semantics {
                        selected = speedIndex == index
                    }
                )
            }
        }
    }
}
