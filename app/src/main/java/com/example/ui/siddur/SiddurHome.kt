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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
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
    LazyColumn(modifier.fillMaxWidth().background(ListBackground).testTag("home_prayer_list"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (next != null) {
            item("next_prayer_header") { SiddurListLabel("התפילה הבאה") }
            item("next_prayer") {
                PrayerCard(next, true, hasShacharitAudio, lastSections, onOpen) { menuService = it }
            }
        }
        item("all_prayers_header") { SiddurListLabel("כל התפילות") }
        items(prayers, key = { it.id }) {
            PrayerCard(it, false, hasShacharitAudio, lastSections, onOpen) { service -> menuService = service }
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

private val ListBackground = Color(0xFFF7F4EE)
private val Ink = Color(0xFF17161F)

/** Each prayer has its own color and mark, like the study cards. */
private data class PrayerLook(val color: Color, val deep: Color, val icon: String)

private fun lookOf(id: String) = when (id) {
    SiddurService.SHACHARIT.id, "shacharit" -> PrayerLook(Color(0xFFFFD98A), Color(0xFFF2B33D), "dawn")
    SiddurService.MINCHA.id -> PrayerLook(Color(0xFFFFB38A), Color(0xFFF08A4B), "sun")
    SiddurService.MAARIV.id -> PrayerLook(Color(0xFFB9C2F5), Color(0xFF6F7FD8), "moon")
    CHANUKAH_LIGHTING_ID -> PrayerLook(Color(0xFFFFE27A), Color(0xFFE8B500), "menorah")
    else -> PrayerLook(Color(0xFFBFE3C4), Color(0xFF6DBA7A), "bread")
}

@Composable
private fun SiddurListLabel(text: String) {
    Text(text, Modifier.fillMaxWidth().padding(start = 4.dp, top = 10.dp),
        fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color(0xFF4B4955))
}

@Composable
private fun PrayerCard(
    entry: SiddurAgendaEntry,
    featured: Boolean,
    hasAudio: Boolean,
    lastSections: Map<SiddurService, String>,
    onOpen: (String) -> Unit,
    onOpenSections: (SiddurService) -> Unit,
) {
    val service = SiddurService.byId(entry.id)
    val look = lookOf(entry.id)
    val rowTag = if (featured) "home_next_prayer" else "home_prayer_${entry.id}"
    val shape = RoundedCornerShape(if (featured) 26.dp else 22.dp)
    val background = if (featured) Brush.linearGradient(listOf(look.color, look.deep))
        else Brush.linearGradient(listOf(look.color, look.color))
    Column(
        Modifier.fillMaxWidth().shadow(if (featured) 6.dp else 0.dp, shape).clip(shape).background(background)
            .clickable(role = Role.Button) { onOpen(entry.id) }.testTag(rowTag)
            .padding(horizontal = 18.dp, vertical = if (featured) 20.dp else 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(if (featured) 56.dp else 46.dp).background(Color.White.copy(alpha = .55f), CircleShape),
                contentAlignment = Alignment.Center) {
                PrayerIcon(look.icon, Modifier.size(if (featured) 34.dp else 28.dp))
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                if (featured) Text("עכשיו", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Ink.copy(alpha = .7f))
                Text(entry.title, fontSize = if (featured) 28.sp else 21.sp, lineHeight = if (featured) 34.sp else 26.sp,
                    fontWeight = FontWeight.Bold, color = Ink)
            }
            if (hasAudio && !featured && entry.id == SiddurService.SHACHARIT.id) {
                TextButton(onClick = { onOpen("shacharit") }, modifier = Modifier.testTag("home_shacharit_audio")) {
                    Text("להקלטות", color = Ink)
                }
            }
        }
        if (service != null) {
            Spacer(Modifier.height(if (featured) 16.dp else 12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.height(40.dp).clip(CircleShape).background(Ink)
                    .clickable(role = Role.Button) { onOpen(entry.id) }.testTag("${rowTag}_resume")
                    .padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(service.sectionTitle(lastSections[service]), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.Default.KeyboardArrowLeft, null, tint = Color.White, modifier = Modifier.size(18.dp))
                }
                Row(Modifier.height(40.dp).clip(CircleShape).border(1.5.dp, Ink, CircleShape)
                    .clickable(role = Role.Button) { onOpenSections(service) }.testTag("${rowTag}_sections")
                    .padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("קטעים", fontSize = 13.sp, color = Ink)
                    Icon(Icons.Default.ArrowDropDown, null, tint = Ink, modifier = Modifier.size(18.dp))
                }
            }
        }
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
