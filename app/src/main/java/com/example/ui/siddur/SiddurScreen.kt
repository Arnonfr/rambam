package com.example.ui.siddur

import android.app.Activity
import android.content.Context
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.UserPreferences
import com.example.data.siddur.*
import com.example.ui.components.CompactReaderHeader
import com.example.ui.components.FloatingReaderBar
import com.example.ui.components.ReaderTypographySheet
import com.example.ui.components.readerSwitchColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

val SiddurFontFamily = FontFamily(Font(R.font.derech_vilna_siddur))

private const val ACCENT = 0xFF154952

/** Flow blocks of a service with their page numbers, cut at the service's section anchors. */
fun serviceFlow(book: SiddurBook, service: SiddurService): List<Pair<Int, SiddurFlowBlock>> {
    val all = book.pages.filter { it.number in service.firstPage..service.lastPage }
        .flatMap { page -> page.blocks.map { page.number to it } }
    val start = service.startAnchor?.let { a -> all.indexOfFirst { it.second.anchor == a } }?.takeIf { it >= 0 } ?: 0
    val end = service.endAnchor?.let { a -> all.indexOfFirst { it.second.anchor == a } }?.takeIf { it > start } ?: all.size
    return all.subList(start, end)
}

private fun Context.siddurPrefs() = getSharedPreferences("siddur_reader", Context.MODE_PRIVATE)

/** A section heading of the service: its title, printed page and position in the continuous text. */
data class SiddurHeading(val title: String, val page: Int, val flowIndex: Int)
data class SiddurPart(val title: String, val headings: List<SiddurHeading>)

/** Continuous text without the inserted section headings (they live in the table of contents only). */
fun readingFlow(flow: List<Pair<Int, SiddurFlowBlock>>): Pair<List<Pair<Int, SiddurFlowBlock>>, List<SiddurHeading>> {
    val text = mutableListOf<Pair<Int, SiddurFlowBlock>>(); val headings = mutableListOf<SiddurHeading>()
    for ((page, block) in flow) {
        if (block.kind == "heading") { if (block.text.isNotBlank()) headings += SiddurHeading(block.text, page, text.size) }
        else text += page to block
    }
    return text to headings.map { it.copy(flowIndex = it.flowIndex.coerceAtMost((text.size - 1).coerceAtLeast(0))) }
}

/** Groups headings under the service's main parts; a part starts at the first matching heading after the previous part. */
fun siddurParts(service: SiddurService, headings: List<SiddurHeading>): List<SiddurPart> {
    if (service.parts.isEmpty()) return listOf(SiddurPart(service.title, headings))
    val starts = mutableListOf<Pair<Int, String>>(); var from = 0
    for ((title, first) in service.parts) {
        val i = (from until headings.size).firstOrNull { headings[it].title == first } ?: continue
        starts += i to title; from = i + 1
    }
    if (starts.isEmpty()) return listOf(SiddurPart(service.title, headings))
    return starts.mapIndexed { k, (i, title) ->
        val begin = if (k == 0) 0 else i
        val stop = starts.getOrNull(k + 1)?.first ?: headings.size
        SiddurPart(title, headings.subList(begin, stop))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SiddurScreen(
    service: SiddurService,
    preferences: UserPreferences,
    onBack: () -> Unit,
    onFontSizeChange: (Float) -> Unit,
    onLineSpacingChange: (Float) -> Unit,
    onFontFamilyChange: (String) -> Unit,
    onNikudToggle: (Boolean) -> Unit,
    onThemeChange: (String) -> Unit,
    onKeepScreenOnChange: (Boolean) -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val book by produceState<SiddurBook?>(null) { value = withContext(Dispatchers.IO) { SiddurRepository.load(context) } }
    DisposableEffect(preferences.keepScreenOn) {
        val window = (context as? Activity)?.window
        if (preferences.keepScreenOn) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
    val colors = remember(preferences.readerTheme) { siddurPaper(preferences.readerTheme) }
    val dark = preferences.readerTheme in setOf("dark", "oled")
    val accent = if (dark) Color(0xFF8FD3DD) else Color(ACCENT)
    val prefs = remember { context.siddurPrefs() }
    // Page form (default) or continuous text; pages scroll continuously (default) or turn sideways.
    var mode by remember { mutableStateOf(prefs.getString("mode", "book") ?: "book") }
    var turn by remember { mutableStateOf(prefs.getString("turn", "scroll") ?: "scroll") }
    var contents by remember { mutableStateOf(false) }
    var typography by remember { mutableStateOf(false) }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Box(Modifier.fillMaxSize().background(colors.paper).testTag("siddur_screen")) {
            val loaded = book
            if (loaded == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = accent) }
                return@Box
            }
            val pages = remember(loaded, service) { loaded.pages.filter { it.number in service.firstPage..service.lastPage } }
            val pageLayouts = rememberSiddurPageLayouts(loaded.referenceWidth, SiddurFontFamily, colors)
            val (flow, headings) = remember(loaded, service) { readingFlow(serviceFlow(loaded, service)) }
            val parts = remember(headings) { siddurParts(service, headings) }
            fun saved(key: String, size: Int) = prefs.getInt("${key}_${service.id}", 0).coerceIn(0, (size - 1).coerceAtLeast(0))
            val pager = rememberPagerState(initialPage = saved("page", pages.size)) { pages.size }
            val pageList = rememberLazyListState(initialFirstVisibleItemIndex = saved("page", pages.size))
            val list = rememberLazyListState(initialFirstVisibleItemIndex = saved("flow", flow.size))
            val scope = rememberCoroutineScope()
            val pageIndex = if (turn == "swipe") pager.currentPage else pageList.firstVisibleItemIndex
            LaunchedEffect(pageIndex) { prefs.edit().putInt("page_${service.id}", pageIndex).apply() }
            LaunchedEffect(list) { snapshotFlow { list.firstVisibleItemIndex }.collectLatest { prefs.edit().putInt("flow_${service.id}", it).apply() } }
            val currentHeading = if (mode == "book") {
                val number = pages.getOrNull(pageIndex)?.number ?: 0
                headings.indexOfFirst { it.page == number }.takeIf { it >= 0 } ?: headings.indexOfLast { it.page < number }
            } else headings.indexOfLast { it.flowIndex <= list.firstVisibleItemIndex }
            val sectionTitle = headings.getOrNull(currentHeading)?.title ?: service.title
            val progress = if (mode == "book") (pageIndex + 1f) / pages.size.coerceAtLeast(1)
                else (list.firstVisibleItemIndex + 1f) / flow.size.coerceAtLeast(1)
            fun goToPage(index: Int) = scope.launch {
                val i = index.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
                if (turn == "swipe") pager.animateScrollToPage(i) else pageList.animateScrollToItem(i)
            }
            fun goTo(h: SiddurHeading) = scope.launch {
                if (mode == "book") {
                    val i = pages.indexOfFirst { it.number == h.page }.coerceAtLeast(0)
                    if (turn == "swipe") pager.scrollToPage(i) else pageList.scrollToItem(i)
                } else list.scrollToItem(h.flowIndex)
            }

            Column(Modifier.fillMaxSize()) {
                CompactReaderHeader(service.title, sectionTitle, Color(0xFF73D4ED), progress, preferences.readerTheme)
                if (mode == "book" && turn == "swipe") {
                    HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), beyondViewportPageCount = 1, key = { pages[it].number }) { index ->
                        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                            .padding(start = 10.dp, end = 10.dp, top = 12.dp, bottom = 112.dp)) {
                            SiddurPageView(pages[index], pageLayouts)
                        }
                    }
                } else if (mode == "book") {
                    // Pages one after another, edge to edge; a hairline marks the printed page break.
                    LazyColumn(state = pageList, modifier = Modifier.weight(1f).fillMaxWidth().testTag("siddur_pages"),
                        contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 0.dp, bottom = 112.dp)) {
                        itemsIndexed(pages, key = { _, p -> p.number }) { i, page ->
                            SiddurPageView(page, pageLayouts)
                            if (i < pages.lastIndex) HorizontalDivider(Modifier.padding(top = 24.dp, bottom = 24.dp), thickness = 1.dp, color = colors.edge)
                        }
                    }
                } else {
                    val fontFamily = com.example.ui.theme.FontStyleOption.fromId(preferences.fontFamily).fontFamily
                    LazyColumn(state = list, modifier = Modifier.weight(1f).fillMaxWidth().testTag("siddur_flow"),
                        contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = 18.dp, bottom = 128.dp)) {
                        itemsIndexed(flow, key = { i, _ -> i }) { _, (_, block) ->
                            FlowBlockView(block, preferences.fontSizeSp, preferences.lineSpacingMultiplier, preferences.showNikud, fontFamily, colors, accent)
                        }
                    }
                }
            }
            val hasNext = if (mode == "book") pageIndex < pages.lastIndex else currentHeading < headings.lastIndex
            val hasPrev = if (mode == "book") pageIndex > 0 else currentHeading > 0
            FloatingReaderBar("", sectionTitle, progress, onBack, {}, { typography = true }, preferences.readerTheme,
                onNextDay = if (hasNext) ({
                    if (mode == "book") goToPage(pageIndex + 1) else headings.getOrNull(currentHeading + 1)?.let { goTo(it) }; Unit
                }) else null,
                onPrevDay = if (hasPrev) ({
                    if (mode == "book") goToPage(pageIndex - 1) else headings.getOrNull((currentHeading - 1).coerceAtLeast(0))?.let { goTo(it) }; Unit
                }) else null,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding(), prayerNavigation = true,
                onOpenPrayerSections = { contents = true })

            if (contents) SiddurContentsSheet(service, parts, headings.getOrNull(currentHeading), colors, accent,
                onDismiss = { contents = false }, onSelect = { contents = false; goTo(it) })
            if (typography) ReaderTypographySheet(preferences = preferences, onDismiss = { typography = false },
                onFontSizeChange = onFontSizeChange, onLineSpacingChange = onLineSpacingChange,
                onFontFamilyChange = onFontFamilyChange, onNikudToggle = onNikudToggle, onThemeChange = onThemeChange,
                onKeepScreenOnChange = onKeepScreenOnChange, fixedPrintLayout = mode == "book",
                extraControls = {
                    Row(Modifier.fillMaxWidth().testTag("siddur_page_form_switch"), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("צורת הדף", fontWeight = FontWeight.Bold)
                            Text("שורות וגדלים לפי סידור תהלת ה׳", fontSize = 12.sp)
                        }
                        Switch(checked = mode == "book", onCheckedChange = { on ->
                            mode = if (on) "book" else "flow"; prefs.edit().putString("mode", mode).apply()
                        }, colors = readerSwitchColors())
                    }
                    if (mode == "book") {
                        Text("מעבר בין עמודים", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFF806B58),
                            modifier = Modifier.padding(top = 14.dp, bottom = 8.dp))
                        Row(Modifier.fillMaxWidth().padding(bottom = 18.dp).clip(RoundedCornerShape(14.dp))
                            .background(Color.White).border(1.dp, Color(0xFFE6D8C7), RoundedCornerShape(14.dp)).padding(4.dp)) {
                            listOf("scroll" to "גלילה רציפה", "swipe" to "דפדוף לצדדים").forEach { (key, label) ->
                                val on = turn == key
                                Box(Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(10.dp))
                                    .background(if (on) Color(0xFF99552D) else Color.Transparent)
                                    .clickable {
                                        val keep = pageIndex
                                        turn = key; prefs.edit().putString("turn", key).apply()
                                        scope.launch { if (key == "swipe") pager.scrollToPage(keep) else pageList.scrollToItem(keep) }
                                    }.testTag("siddur_turn_$key"), contentAlignment = Alignment.Center) {
                                    Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                                        color = if (on) Color.White else Color(0xFF3F2D20))
                                }
                            }
                        }
                    } else Text("קריאה רציפה של התפילה, בגופן ובגודל שבחרת.", fontSize = 11.sp,
                        modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
                })
        }
    }
}

/** Table of contents of one prayer: its main parts and their sections, the current one marked. No page numbers. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SiddurContentsSheet(service: SiddurService, parts: List<SiddurPart>, current: SiddurHeading?,
                                colors: SiddurPaper, accent: Color, onDismiss: () -> Unit, onSelect: (SiddurHeading) -> Unit) {
    val rows = remember(parts) { parts.flatMap { p -> listOf<Any>(p) + p.headings } }
    val start = remember(rows, current) {
        val i = rows.indexOfFirst { it == current }
        (rows.subList(0, i.coerceAtLeast(0)).indexOfLast { it is SiddurPart }).coerceAtLeast(0)
    }
    val state = rememberLazyListState(initialFirstVisibleItemIndex = start)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.paper, contentColor = colors.ink) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 10.dp)) {
                Text("תוכן התפילה", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = accent)
                Text(service.title, fontFamily = SiddurFontFamily, fontSize = 30.sp, color = colors.ink)
            }
            HorizontalDivider(color = colors.edge)
            LazyColumn(state = state, modifier = Modifier.fillMaxWidth().testTag("siddur_section_list"),
                contentPadding = PaddingValues(bottom = 32.dp)) {
                itemsIndexed(rows, key = { i, _ -> i }) { _, row ->
                    when (row) {
                        is SiddurPart -> Row(Modifier.fillMaxWidth().clickable { row.headings.firstOrNull()?.let(onSelect) }
                            .padding(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(row.title, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = accent, letterSpacing = .4.sp)
                            Spacer(Modifier.width(10.dp))
                            HorizontalDivider(Modifier.weight(1f), color = accent.copy(alpha = .25f))
                        }
                        is SiddurHeading -> {
                            val on = row == current
                            Row(Modifier.fillMaxWidth().clickable { onSelect(row) }
                                .background(if (on) accent.copy(alpha = .10f) else Color.Transparent)
                                .padding(start = 24.dp, end = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.width(3.dp).height(26.dp).background(if (on) accent else Color.Transparent))
                                Spacer(Modifier.width(14.dp))
                                Text(row.title, fontFamily = SiddurFontFamily, fontSize = 21.sp, color = colors.ink,
                                    modifier = Modifier.weight(1f).padding(vertical = 9.dp))
                                if (on) Text("כאן", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = accent)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FlowBlockView(block: SiddurFlowBlock, baseSize: Float, lineSpacing: Float, nikud: Boolean,
                          family: FontFamily, colors: SiddurPaper, accent: Color) {
    val fontSize = baseSize + 2f
    val text = if (nikud) block.text else com.example.ui.util.HebrewTextNormalizer.stripMarks(block.text)
    Column(Modifier.fillMaxWidth()) {
        block.condition?.let { Text(it, fontSize = 12.sp, color = accent, modifier = Modifier.padding(bottom = 3.dp)) }
        when (block.kind) {
            "heading" -> Text(text, fontFamily = family, fontSize = (fontSize * 1.15f).sp, color = colors.ink,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp))
            "note" -> Text(text, fontFamily = family, fontSize = (fontSize * .68f).sp, color = colors.muted,
                textAlign = TextAlign.Center, lineHeight = (fontSize * .68f * 1.5f).sp,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp))
            "variant" -> Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                Text(block.text, fontSize = 12.sp, color = colors.muted)
                block.options.forEach { o ->
                    Row { Text(o.label, fontSize = 12.sp, color = colors.muted, modifier = Modifier.padding(end = 8.dp))
                        Text(o.text, fontFamily = family, fontSize = (fontSize * .9f).sp, color = colors.ink, lineHeight = (fontSize * 1.45f).sp) }
                }
            }
            else -> Text(text, fontFamily = family, fontSize = (if (block.kind == "initials") fontSize * .64f else fontSize).sp,
                color = colors.ink, lineHeight = (fontSize * lineSpacing).sp,
                textAlign = if (block.kind == "verse" || block.kind == "initials") TextAlign.Center else TextAlign.Justify,
                modifier = Modifier.fillMaxWidth().padding(bottom = if (block.kind == "verse") 0.dp else (fontSize * .7f).dp))
        }
    }
}
