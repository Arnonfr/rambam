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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import com.example.data.siddur.CHANUKAH_LIGHTING_ID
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
    var remembering by remember(prefs) { mutableStateOf(prefs.getBoolean(REMEMBER_POSITION_KEY, false)) }
    fun readLastSections() = SiddurService.entries.associateWith { service ->
        prefs.getString(service.sectionPreferenceKey, null)?.takeIf(service.sectionTitles::containsKey)
            ?: service.defaultSectionAnchor
    }
    var lastSections by remember(prefs) { mutableStateOf(readLastSections()) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (SiddurService.entries.any { it.sectionPreferenceKey == key }) lastSections = readLastSections()
            if (key == REMEMBER_POSITION_KEY) remembering = prefs.getBoolean(REMEMBER_POSITION_KEY, false)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        lastSections = readLastSections()
        remembering = prefs.getBoolean(REMEMBER_POSITION_KEY, false)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    var menuService by remember { mutableStateOf<SiddurService?>(null) }
    val next = agenda.firstOrNull()
    val prayers = (SiddurService.entries.map { SiddurAgendaEntry(it.id, it.title) } +
        agenda.filter { SiddurService.byId(it.id) == null } +
        supplementary.filterNot { it.id == "shacharit" || SiddurService.byId(it.id) != null }
            .map { SiddurAgendaEntry(it.id, it.title) })
        .distinctBy { it.id }
    val hasShacharitAudio = BuildConfig.PRAYER_AUDIO_ENABLED && supplementary.any { it.id == "shacharit" }
    val resume = if (remembering) lastSections else emptyMap()
    LazyColumn(modifier.fillMaxWidth().background(Color.White).testTag("home_prayer_list"),
        contentPadding = PaddingValues(bottom = 96.dp)) {
        if (next != null) {
            item("next_prayer_header") { SiddurListLabel("התפילה הבאה") }
            item("next_prayer") { PrayerRow(next, true, hasShacharitAudio, resume, onOpen) { menuService = it } }
        }
        item("all_prayers_header") { SiddurListLabel("כל התפילות") }
        items(prayers, key = { it.id }) {
            PrayerRow(it, false, hasShacharitAudio, resume, onOpen) { service -> menuService = service }
        }
    }
    menuService?.let { service ->
        SiddurContentsSheet(
            service.sectionTitles,
            siddurPaper("light"),
            onDismiss = { menuService = null },
            onSelect = { anchor ->
                menuService = null
                onOpenSection(service.id, anchor)
            },
        )
    }
}

private val Ink = Color(0xFF17161F)
private val Muted = Color(0xFF7A7884)
private val Hairline = Color(0xFFE9E7E2)

/** Each prayer keeps one accent color, used only as a thin mark. */
private data class PrayerLook(val tint: Color, val accent: Color, val icon: String)

private fun lookOf(id: String) = when (id) {
    SiddurService.SHACHARIT.id, "shacharit" -> PrayerLook(Color(0xFFFFF4DC), Color(0xFFE9A21B), "dawn")
    SiddurService.MINCHA.id -> PrayerLook(Color(0xFFFFEDE3), Color(0xFFE87A3B), "sun")
    SiddurService.MAARIV.id -> PrayerLook(Color(0xFFECEEFD), Color(0xFF5B6BD0), "moon")
    CHANUKAH_LIGHTING_ID -> PrayerLook(Color(0xFFFFF6D6), Color(0xFFD9A400), "menorah")
    else -> PrayerLook(Color(0xFFEAF6EC), Color(0xFF4DA35C), "bread")
}

@Composable
private fun SiddurListLabel(text: String) {
    Text(text, Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 8.dp),
        fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Muted, letterSpacing = .5.sp)
}

/** A flat list row: an accent rule at the start, the name, and plain text actions. */
@Composable
private fun PrayerRow(
    entry: SiddurAgendaEntry,
    featured: Boolean,
    hasAudio: Boolean,
    resume: Map<SiddurService, String>,
    onOpen: (String) -> Unit,
    onOpenSections: (SiddurService) -> Unit,
) {
    val service = SiddurService.byId(entry.id)
    val look = lookOf(entry.id)
    val rowTag = if (featured) "home_next_prayer" else "home_prayer_${entry.id}"
    Column(Modifier.fillMaxWidth().background(if (featured) look.tint else Color.White)) {
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).heightIn(min = if (featured) 104.dp else 72.dp)
            .clickable(role = Role.Button) { onOpen(entry.id) }.testTag(rowTag),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(if (featured) 6.dp else 4.dp).fillMaxHeight().background(look.accent))
            Spacer(Modifier.width(16.dp))
            PrayerIcon(look.icon, Modifier.size(if (featured) 34.dp else 26.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f).padding(vertical = 12.dp)) {
                if (featured) Text("עכשיו", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = look.accent)
                Text(entry.title, fontSize = if (featured) 27.sp else 19.sp, lineHeight = if (featured) 32.sp else 24.sp,
                    fontWeight = if (featured) FontWeight.Bold else FontWeight.SemiBold, color = Ink)
                if (service != null && service in resume) Text("המשך מ" + service.sectionTitle(resume[service]),
                    fontSize = 13.sp, color = Muted, modifier = Modifier.testTag("${rowTag}_resume"))
            }
            if (hasAudio && !featured && entry.id == SiddurService.SHACHARIT.id) {
                TextButton(onClick = { onOpen("shacharit") }, modifier = Modifier.testTag("home_shacharit_audio")) {
                    Text("הקלטות", color = Ink, fontSize = 13.sp)
                }
            }
            if (service != null) TextButton(onClick = { onOpenSections(service) },
                contentPadding = PaddingValues(horizontal = 10.dp), modifier = Modifier.testTag("${rowTag}_sections")) {
                Text("קטעים", color = Ink, fontSize = 13.sp)
            }
            Icon(Icons.Default.KeyboardArrowLeft, null, tint = Muted, modifier = Modifier.padding(end = 12.dp).size(20.dp))
        }
        HorizontalDivider(color = Hairline, thickness = 1.dp)
    }
}

/** Line marks in the style of the study icons. */
@Composable
private fun PrayerIcon(kind: String, modifier: Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val k = size.width / 48f
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(2f * k, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
            drawLine(Ink, androidx.compose.ui.geometry.Offset(x1 * k, y1 * k), androidx.compose.ui.geometry.Offset(x2 * k, y2 * k), 2f * k, androidx.compose.ui.graphics.StrokeCap.Round)
        when (kind) {
            "dawn" -> {
                drawArc(Ink, 180f, 180f, false, androidx.compose.ui.geometry.Offset(12 * k, 20 * k), androidx.compose.ui.geometry.Size(24 * k, 24 * k), style = stroke)
                line(6f, 32f, 42f, 32f); line(24f, 8f, 24f, 14f); line(10f, 16f, 14f, 20f); line(38f, 16f, 34f, 20f); line(14f, 38f, 34f, 38f)
            }
            "sun" -> {
                drawCircle(Ink, 9 * k, androidx.compose.ui.geometry.Offset(24 * k, 24 * k), style = stroke)
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0); val c = kotlin.math.cos(a).toFloat(); val sn = kotlin.math.sin(a).toFloat()
                    line(24 + 14 * c, 24 + 14 * sn, 24 + 19 * c, 24 + 19 * sn)
                }
            }
            "moon" -> {
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(30 * k, 8 * k); cubicTo(14 * k, 8 * k, 8 * k, 30 * k, 20 * k, 38 * k)
                    cubicTo(28 * k, 43 * k, 39 * k, 39 * k, 42 * k, 31 * k); cubicTo(28 * k, 34 * k, 21 * k, 19 * k, 30 * k, 8 * k)
                }
                drawPath(path, Ink, style = stroke); line(37f, 10f, 37f, 16f); line(34f, 13f, 40f, 13f)
            }
            "menorah" -> {
                line(24f, 14f, 24f, 38f); line(14f, 38f, 34f, 38f)
                for (x in listOf(8f, 14f, 19f, 29f, 34f, 40f)) line(x, 18f, x, 26f)
                drawArc(Ink, 0f, 180f, false, androidx.compose.ui.geometry.Offset(8 * k, 14 * k), androidx.compose.ui.geometry.Size(32 * k, 16 * k), style = stroke)
                line(24f, 7f, 24f, 10f)
            }
            else -> {
                drawRoundRect(Ink, androidx.compose.ui.geometry.Offset(8 * k, 18 * k), androidx.compose.ui.geometry.Size(32 * k, 18 * k),
                    androidx.compose.ui.geometry.CornerRadius(8 * k), style = stroke)
                line(16f, 18f, 18f, 12f); line(24f, 18f, 24f, 11f); line(32f, 18f, 30f, 12f)
            }
        }
    }
}
