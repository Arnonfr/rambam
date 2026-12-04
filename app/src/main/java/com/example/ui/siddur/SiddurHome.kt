package com.example.ui.siddur

import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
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
    modifier: Modifier = Modifier,
    onOpenSection: (String, String) -> Unit = { id, _ -> onOpen(id) },
) {
    val context = LocalContext.current
    val prefs = remember(context) { context.siddurPrefs() }
    fun readLastSections() = SiddurService.entries.associateWith { service ->
        prefs.getString(service.sectionPreferenceKey, null)?.takeIf(service.sectionTitles::containsKey)
            ?: service.defaultSectionAnchor
    }
    var lastSections by remember(prefs) { mutableStateOf(readLastSections()) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (SiddurService.entries.any { it.sectionPreferenceKey == key }) lastSections = readLastSections()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        lastSections = readLastSections()
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    var menuService by remember { mutableStateOf<SiddurService?>(null) }
    val next = agenda.firstOrNull()
    val prayers = (SiddurService.entries.map { SiddurAgendaEntry(it.id, it.title) } +
        agenda.filter { SiddurService.byId(it.id) == null } +
        supplementary.filterNot { it.id == "shacharit" }.map { SiddurAgendaEntry(it.id, it.title) })
        .distinctBy { it.id }
    val hasShacharitAudio = BuildConfig.PRAYER_AUDIO_ENABLED && supplementary.any { it.id == "shacharit" }
    LazyColumn(modifier.fillMaxWidth().background(Color.White).testTag("home_prayer_list"),
        contentPadding = PaddingValues(bottom = 80.dp)) {
        if (next != null) {
            item("next_prayer_header") { SiddurListLabel("התפילה הבאה") }
            item("next_prayer") {
                SiddurStrip(next, true, hasShacharitAudio, lastSections, onOpen) { menuService = it }
            }
        }
        item("all_prayers_header") { SiddurListLabel("כל התפילות") }
        items(prayers, key = { it.id }) {
            SiddurStrip(it, false, hasShacharitAudio, lastSections, onOpen) { service -> menuService = service }
        }
    }
    menuService?.let { service ->
        val current = lastSections[service] ?: service.defaultSectionAnchor
        SiddurContentsSheet(
            service.sectionTitles.filterKeys { it != current },
            siddurPaper("light"),
            onDismiss = { menuService = null },
            onSelect = { anchor ->
                menuService = null
                onOpenSection(service.id, anchor)
            },
        )
    }
}

@Composable
private fun SiddurListLabel(text: String) {
    Text(text, Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
        fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Color(0xFF575757))
}

@Composable
private fun SiddurStrip(
    entry: SiddurAgendaEntry,
    featured: Boolean,
    hasAudio: Boolean,
    lastSections: Map<SiddurService, String>,
    onOpen: (String) -> Unit,
    onOpenSections: (SiddurService) -> Unit,
) {
    val service = SiddurService.byId(entry.id)
    val rowTag = if (featured) "home_next_prayer" else "home_prayer_${entry.id}"
    Column(
        Modifier.fillMaxWidth().heightIn(min = if (featured) 112.dp else 76.dp)
            .background(if (featured) Color(0xFFEAD8BE) else Color(0xFFF6EFE3))
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp)
                    .clickable(role = Role.Button) { onOpen(entry.id) }.testTag(rowTag),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(entry.title, fontSize = if (featured) 25.sp else 20.sp, fontWeight = FontWeight.Bold, color = Color.Black)
            }
            if (hasAudio && !featured && entry.id == SiddurService.SHACHARIT.id) {
                TextButton(onClick = { onOpen("shacharit") }, modifier = Modifier.testTag("home_shacharit_audio")) {
                    Text("להקלטות", color = Color(0xFF173E46))
                }
            }
        }
        if (service != null) {
            val shape = RoundedCornerShape(20.dp)
            Row(
                Modifier.align(Alignment.End).height(40.dp).clip(shape).border(1.5.dp, Color.Black, shape),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.fillMaxHeight().clickable(role = Role.Button) { onOpen(entry.id) }
                    .testTag("${rowTag}_resume").padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                    Text(service.sectionTitle(lastSections[service]), fontSize = 12.sp, color = Color.Black)
                }
                VerticalDivider(Modifier.fillMaxHeight().width(1.dp), color = Color.Black)
                Box(Modifier.fillMaxHeight().clickable(role = Role.Button) { onOpenSections(service) }
                    .testTag("${rowTag}_sections").padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                    Text("קטעים", fontSize = 12.sp, color = Color.Black)
                }
            }
        }
    }
    HorizontalDivider(color = Color.White)
}
