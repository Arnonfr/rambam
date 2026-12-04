package com.example.ui.siddur

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.BuildConfig
import com.example.data.prayers.PrayerService
import com.example.data.siddur.SiddurAgendaEntry
import com.example.data.siddur.SiddurService

@Composable
fun SiddurPrayerList(
    agenda: List<SiddurAgendaEntry>,
    supplementary: List<PrayerService>,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val next = agenda.firstOrNull()
    val following = agenda.drop(1) + supplementary.filterNot { it.id == "shacharit" }
        .map { SiddurAgendaEntry(it.id, it.title) }
    val hasShacharitAudio = BuildConfig.PRAYER_AUDIO_ENABLED && supplementary.any { it.id == "shacharit" }
    LazyColumn(modifier.fillMaxWidth().background(Color.White), contentPadding = PaddingValues(bottom = 80.dp)) {
        if (next != null) {
            item("next_prayer_header") { SiddurListLabel("התפילה הבאה") }
            item(next.id) { SiddurStrip(next, true, hasShacharitAudio, onOpen) }
        }
        if (following.isNotEmpty()) {
            item("following_prayers_header") {
                SiddurListLabel(if (next == null) "תפילות" else "התפילות אחריה")
            }
            items(following, key = { it.id }) { SiddurStrip(it, false, hasShacharitAudio, onOpen) }
        } else if (next == null) {
            item("no_prayers") { SiddurListLabel("אין תפילות זמינות") }
        }
    }
}

@Composable
private fun SiddurListLabel(text: String) {
    Text(text, Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
        fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Color(0xFF575757))
}

@Composable
private fun SiddurStrip(entry: SiddurAgendaEntry, featured: Boolean, hasAudio: Boolean, onOpen: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = if (featured) 112.dp else 76.dp)
            .background(if (featured) Color(0xFF9FDEEF) else Color(0xFFEAF7FA))
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            Modifier.weight(1f).heightIn(min = 48.dp)
                .clickable(role = Role.Button) { onOpen(entry.id) }.testTag("home_prayer_${entry.id}"),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Outlined.MenuBook, contentDescription = null, tint = Color.Black, modifier = Modifier.size(34.dp))
            Column(Modifier.weight(1f)) {
                Text(entry.title, fontSize = if (featured) 25.sp else 20.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                entry.detail?.let { Text(it, fontSize = 14.sp, color = Color(0xFF35474C)) }
            }
            Icon(Icons.Default.KeyboardArrowLeft, contentDescription = null, tint = Color.Black)
        }
        if (hasAudio && entry.id == SiddurService.SHACHARIT.id) {
            TextButton(onClick = { onOpen("shacharit") }, modifier = Modifier.testTag("home_shacharit_audio")) {
                Text("להקלטות", color = Color(0xFF173E46))
            }
        }
    }
    HorizontalDivider(color = Color.White)
}
