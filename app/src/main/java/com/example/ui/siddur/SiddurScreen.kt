package com.example.ui.siddur

import android.app.Activity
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
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val SiddurFontFamily = FontFamily(Font(R.font.derech_vilna_siddur))

private const val ACCENT = 0xFF154952

/** Flow blocks of a service with their page numbers, cut at the service's section anchors. */
fun serviceFlow(book: SiddurBook, service: SiddurService): List<Pair<Int, SiddurFlowBlock>> {
    val all = book.pages.filter { it.number in service.firstPage..service.lastPage }
        .flatMap { page -> page.blocks.map { page.number to it } }
    val start = service.startAnchor?.let { a -> all.indexOfFirst { it.second.anchor == a } }?.takeIf { it >= 0 } ?: 0
    val end = service.endAnchor?.let { a -> all.indexOfFirst { it.second.anchor == a } }?.takeIf { it > start } ?: all.size
    return all.subList(start, end)
}

private data class ReadingPosition(val index: Int, val offset: Int = 0)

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
    openingSectionAnchor: String? = null,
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
    val prefs = remember(context) { context.siddurPrefs() }
    // Page form (default) or continuous text; pages scroll continuously (default) or turn sideways.
    var mode by remember { mutableStateOf(prefs.getString("mode", "book") ?: "book") }
    var turn by remember { mutableStateOf(prefs.getString("turn", "scroll") ?: "scroll") }
    var contents by remember { mutableStateOf(false) }
    var typography by remember { mutableStateOf(false) }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        BoxWithConstraints(Modifier.fillMaxSize().background(colors.paper).testTag("siddur_screen")) {
            val loaded = book
            if (loaded == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = accent) }
                return@BoxWithConstraints
            }
            val pages = remember(loaded, service) { loaded.pages.filter { it.number in service.firstPage..service.lastPage } }
            val pageLayouts = rememberSiddurPageLayouts(loaded.referenceWidth, SiddurFontFamily, colors)
            val (flow, sections) = remember(loaded, service) { siddurSections(service, serviceFlow(loaded, service)) }
            val requestedSection = sections.firstOrNull { it.anchor == openingSectionAnchor }
            val rememberPosition = prefs.getBoolean(REMEMBER_POSITION_KEY, false)
            val lastSection = if (rememberPosition) prefs.getString(service.sectionPreferenceKey, null) else null
            val fallbackSection = sections.firstOrNull { it.anchor == lastSection }
                ?: sections.firstOrNull { it.anchor == service.defaultSectionAnchor }
            val pageWidth = with(LocalDensity.current) { constraints.maxWidth - 2 * 10.dp.roundToPx() }.toFloat()
            fun bookPosition(section: SiddurSection): ReadingPosition {
                val index = pages.indexOfFirst { it.number == section.page }
                if (index < 0) return ReadingPosition(0)
                return ReadingPosition(index, pageLayouts.layout(pages[index], pageWidth).anchors[section.anchor] ?: 0)
            }
            fun saved(key: String, size: Int, fallback: ReadingPosition): ReadingPosition {
                val indexKey = "${key}_${service.id}"
                val offsetKey = "${key}_offset_${service.id}"
                val index = prefs.getInt(indexKey, 0)
                // Older versions recorded zero on opening either mode, even when it was never read.
                return if (rememberPosition && index in 0 until size && (index > 0 || prefs.contains(offsetKey))) {
                    ReadingPosition(index, prefs.getInt(offsetKey, 0).coerceAtLeast(0))
                } else fallback
            }
            val initialBook = remember(service, pageWidth) {
                requestedSection?.let(::bookPosition)
                    ?: saved("page", pages.size, fallbackSection?.let(::bookPosition) ?: ReadingPosition(0))
            }
            val initialFlow = remember(service) {
                requestedSection?.let { ReadingPosition(it.flowIndex) }
                    ?: saved("flow", flow.size, ReadingPosition(fallbackSection?.flowIndex ?: 0))
            }
            val pager = rememberPagerState(initialPage = initialBook.index) { pages.size }
            val pageList = rememberLazyListState(initialBook.index, initialBook.offset)
            val list = rememberLazyListState(initialFlow.index, initialFlow.offset)
            val swipeOffsets = remember(service) { mutableMapOf<Int, ScrollState>() }
            fun swipeScroll(index: Int) = swipeOffsets.getOrPut(index) {
                ScrollState(if (index == initialBook.index) initialBook.offset else 0)
            }
            val scope = rememberCoroutineScope()
            // Keep the pages around the reader laid out in advance, more of them in the direction of travel.
            LaunchedEffect(pages, pageWidth, pageLayouts) {
                var last = -1
                snapshotFlow { if (turn == "swipe") pager.currentPage else pageList.firstVisibleItemIndex }
                    .collectLatest { index ->
                        val forward = index >= last
                        last = index
                        val order = if (forward) (index..index + 5) + (index - 2 until index) else (index - 5..index) .reversed() + (index + 1..index + 2)
                        withContext(Dispatchers.Default) {
                            for (i in order) pages.getOrNull(i)?.let { pageLayouts.prefetch(it, pageWidth) }
                        }
                    }
            }
            val inBook = mode == "book"
            val sideways = turn == "swipe"
            fun currentBookPosition() = if (sideways) {
                ReadingPosition(pager.currentPage, swipeScroll(pager.currentPage).value)
            } else ReadingPosition(pageList.firstVisibleItemIndex, pageList.firstVisibleItemScrollOffset)
            fun currentPosition() = if (inBook) currentBookPosition()
                else ReadingPosition(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset)
            fun sectionAt(position: ReadingPosition): SiddurSection? {
                val page = pages.getOrNull(position.index)?.number
                val anchors = if (inBook && page != null && sections.any { it.page == page })
                    pageLayouts.layout(pages[position.index], pageWidth).anchors else emptyMap()
                return sections.lastOrNull { section ->
                    if (!inBook) section.flowIndex <= position.index
                    else page != null && (section.page < page ||
                        (section.page == page && (anchors[section.anchor] ?: 0) <= position.offset))
                } ?: sections.firstOrNull()
            }
            fun save(position: ReadingPosition) {
                val key = if (inBook) "page" else "flow"
                prefs.edit().putInt("${key}_${service.id}", position.index)
                    .putInt("${key}_offset_${service.id}", position.offset)
                    .putString(service.sectionPreferenceKey, sectionAt(position)?.anchor).apply()
            }
            LaunchedEffect(service, inBook, sideways) {
                snapshotFlow { currentPosition() }.collectLatest { position ->
                    delay(200)
                    save(position)
                }
            }
            DisposableEffect(service, inBook, sideways) { onDispose { save(currentPosition()) } }
            val currentSection by remember(service, sections, pageWidth, pageLayouts, inBook, sideways) {
                derivedStateOf { sectionAt(currentPosition()) }
            }
            val sectionTitle = currentSection?.title ?: service.title
            // The bar says where the reader is: the section and, on the printed page, its page number.
            val location by remember(service, inBook, sideways, sectionTitle) {
                derivedStateOf {
                    val page = if (inBook) pages.getOrNull(currentPosition().index)?.number else null
                    listOfNotNull(sectionTitle, page?.let { "עמ׳ $it" }).joinToString(" · ")
                }
            }
            val progress by remember(service, inBook, sideways) {
                derivedStateOf {
                    val item = if (inBook && sideways) pager.currentPage
                        else if (inBook) pageList.firstVisibleItemIndex else list.firstVisibleItemIndex
                    (item + 1f) / (if (inBook) pages.size else flow.size).coerceAtLeast(1)
                }
            }
            suspend fun moveBook(position: ReadingPosition, swipe: Boolean) {
                if (swipe) {
                    pager.scrollToPage(position.index)
                    swipeScroll(position.index).scrollTo(position.offset)
                } else pageList.scrollToItem(position.index, position.offset)
            }
            fun goTo(section: SiddurSection, book: Boolean = inBook) {
                scope.launch {
                    if (book) moveBook(bookPosition(section), sideways) else list.scrollToItem(section.flowIndex)
                }
            }

            Column(Modifier.fillMaxSize()) {
                CompactReaderHeader(service.title, sectionTitle, Color(0xFF73D4ED), progress, preferences.readerTheme)
                if (mode == "book" && turn == "swipe") {
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                        val viewportHeight = constraints.maxHeight
                        val density = LocalDensity.current
                        HorizontalPager(pager, Modifier.fillMaxSize(), beyondViewportPageCount = 1, key = { pages[it].number }) { index ->
                            val page = pages[index]
                            val footer = remember(page, pageLayouts, pageWidth, viewportHeight, density, sections) {
                                val layout = pageLayouts.layout(page, pageWidth)
                                val lastAnchor = sections.asSequence().filter { it.page == page.number }
                                    .mapNotNull { layout.anchors[it.anchor] }.maxOrNull() ?: 0
                                // Keep a section near the foot of a short page reachable at the top.
                                with(density) { maxOf(112.dp, (viewportHeight - layout.height + lastAnchor).toDp()) }
                            }
                            Column(Modifier.fillMaxSize().verticalScroll(swipeScroll(index))
                                .padding(start = 10.dp, end = 10.dp, bottom = footer)) {
                                SiddurPageView(page, pageLayouts)
                            }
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
            // One control: the location itself opens the short list of sections.
            FloatingReaderBar("", location, progress, onBack, {}, { typography = true }, preferences.readerTheme,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding(),
                prayerNavigation = true,
                onOpenPrayerSections = if (sections.size > 1) ({ contents = true }) else null)

            if (contents) SiddurContentsSheet(
                sections.associate { it.anchor to it.title }, colors, current = currentSection?.anchor,
                onDismiss = { contents = false },
                onSelect = { anchor ->
                    contents = false
                    sections.firstOrNull { it.anchor == anchor }?.let { goTo(it) }
                },
            )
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
                            val section = currentSection
                            mode = if (on) "book" else "flow"
                            prefs.edit().putString("mode", mode).apply()
                            section?.let { goTo(it, book = on) }
                        }, colors = readerSwitchColors())
                    }
                    var remembering by remember { mutableStateOf(prefs.getBoolean(REMEMBER_POSITION_KEY, false)) }
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp).testTag("siddur_remember_switch"), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("לחזור למקום שבו עצרתי", fontWeight = FontWeight.Bold)
                            Text(if (remembering) "התפילה תיפתח במקום האחרון" else "כל תפילה נפתחת בתחילתה", fontSize = 12.sp)
                        }
                        Switch(checked = remembering, onCheckedChange = { on ->
                            remembering = on
                            prefs.edit().putBoolean(REMEMBER_POSITION_KEY, on).apply()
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
                                        val position = currentBookPosition()
                                        turn = key
                                        prefs.edit().putString("turn", key).apply()
                                        scope.launch { moveBook(position, key == "swipe") }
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SiddurContentsSheet(
    sections: Map<String, String>,
    colors: SiddurPaper,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
    current: String? = null,
) {
    val rows = remember(sections) { sections.entries.toList() }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.paper, contentColor = colors.ink) {
        Text("קטעי התפילה", fontSize = 18.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp))
        LazyColumn(Modifier.fillMaxWidth().testTag("siddur_section_list"), contentPadding = PaddingValues(bottom = 16.dp)) {
            itemsIndexed(rows, key = { _, section -> section.key }) { _, (anchor, title) ->
                TextButton(
                    onClick = { onSelect(anchor) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)
                        .testTag("siddur_section_$anchor"),
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.ink),
                ) {
                    Text(title, modifier = Modifier.weight(1f).padding(horizontal = 12.dp), fontSize = 16.sp,
                        fontWeight = if (anchor == current) FontWeight.Bold else FontWeight.Normal)
                    if (anchor == current) Text("כאן אתה", fontSize = 12.sp, color = colors.muted,
                        modifier = Modifier.padding(horizontal = 12.dp).testTag("siddur_section_current"))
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
        block.condition?.let { Text(it, fontSize = 12.sp, color = accent, fontFamily = com.example.ui.theme.FrankRuhlFontFamily, modifier = Modifier.padding(bottom = 3.dp)) }
        when (block.kind) {
            "heading" -> Text(text, fontFamily = family, fontSize = (fontSize * 1.15f).sp, color = colors.ink,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp))
            "note" -> Text(text, fontFamily = com.example.ui.theme.FrankRuhlFontFamily, fontSize = (fontSize * .68f).sp, color = colors.muted,
                textAlign = TextAlign.Center, lineHeight = (fontSize * .68f * 1.5f).sp,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp))
            "variant" -> Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                Text(block.text, fontSize = 12.sp, color = colors.muted, fontFamily = com.example.ui.theme.FrankRuhlFontFamily)
                block.options.forEach { o ->
                    Row { Text(o.label, fontSize = 12.sp, color = colors.muted, fontFamily = com.example.ui.theme.FrankRuhlFontFamily, modifier = Modifier.padding(end = 8.dp))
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
