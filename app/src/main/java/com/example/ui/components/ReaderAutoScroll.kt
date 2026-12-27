package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlin.math.roundToInt

@Stable
internal class ReaderAutoScrollState(speedState: MutableFloatState) {
    var running by mutableStateOf(false)
    var speed by speedState

    val speedLabel: String
        get() {
            val tenths = (speed * 10).roundToInt()
            return if (tenths % 10 == 0) (tenths / 10).toString() else (tenths / 10f).toString()
        }
}

@Composable
internal fun ReaderAutoScrollButton(
    state: ReaderAutoScrollState,
    listState: LazyListState,
    readerTheme: String,
    enabled: Boolean = true
) {
    val pixelsPerSecond = with(LocalDensity.current) { 24.dp.toPx() } * state.speed
    val currentSpeed by rememberUpdatedState(pixelsPerSecond)
    val ink = if (readerTheme in setOf("dark", "oled")) Color.White else Color.Black

    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { state.running = false }
    LaunchedEffect(state, listState, state.running, enabled) {
        if (!state.running) return@LaunchedEffect
        try {
            if (enabled) {
                listState.scroll {
                    var previousFrame = withFrameNanos { it }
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
        }
    }

    val available = state.running || (enabled && listState.canScrollForward)
    IconButton(
        onClick = { state.running = !state.running },
        enabled = available,
        modifier = Modifier.size(48.dp).testTag("reader_auto_scroll")
    ) {
        Icon(
            if (state.running) Icons.Filled.Stop else Icons.Filled.PlayArrow,
            contentDescription = if (state.running) "עצירת גלילה אוטומטית" else "התחלת גלילה אוטומטית",
            modifier = Modifier.size(24.dp),
            tint = ink.copy(alpha = if (available) 1f else 0.38f)
        )
    }
}

@Composable
internal fun ReaderAutoScrollSpeedBar(
    state: ReaderAutoScrollState,
    readerTheme: String,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    ReaderBottomCapsule(readerTheme, modifier.testTag("reader_auto_scroll_speed_bar")) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("מהירות גלילה", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Slider(
                value = state.speed,
                onValueChange = { state.speed = it },
                valueRange = 0.5f..2.5f,
                steps = 19,
                modifier = Modifier.weight(1f).testTag("reader_auto_scroll_speed").semantics {
                    contentDescription = "מהירות גלילה"
                    stateDescription = "פי ${state.speedLabel}"
                },
                colors = SliderDefaults.colors(
                    thumbColor = colors.primary,
                    activeTrackColor = colors.primary,
                    inactiveTrackColor = colors.primary.copy(alpha = 0.24f),
                    activeTickColor = Color.Transparent,
                    inactiveTickColor = Color.Transparent
                )
            )
            Text(
                "×${state.speedLabel}",
                modifier = Modifier.widthIn(min = 46.dp).background(colors.primaryContainer, CircleShape)
                    .padding(horizontal = 9.dp, vertical = 5.dp)
                    .testTag("reader_auto_scroll_speed_label"),
                color = colors.onPrimaryContainer,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
        }
    }
}
