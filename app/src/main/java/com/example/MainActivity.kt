package com.example

import android.os.Bundle
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.example.data.local.ReaderDisplayStudy
import com.example.data.prayers.PrayerBook
import com.example.data.prayers.PrayerRepository
import com.example.ui.screens.PrayerReaderScreen
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.DailyRambamViewModel
import com.example.ui.components.AttributionDialog
import com.example.ui.components.CalendarDatePickerDialog
import com.example.ui.components.FloatingPlaybackOverlay
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.ChumashReaderScreen
import com.example.ui.screens.TehillimReaderScreen
import com.example.ui.screens.TanyaReaderScreen
import com.example.ui.screens.MitzvahReaderScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ReaderScreen
import com.example.ui.theme.DailyRambamTheme
import androidx.activity.compose.BackHandler
import com.example.widget.WidgetLaunch
import com.example.widget.WidgetStudy
import com.example.widget.DailyStudyWidgetUpdater
import com.example.widget.openFromWidget
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    private val widgetRequest = MutableStateFlow<WidgetStudy?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        widgetRequest.value = WidgetLaunch.consume(intent)
        setContent {
            val viewModel: DailyRambamViewModel = viewModel()
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()
            val reviewCoordinator=remember { com.example.data.reviews.PlayReviewCoordinator(this@MainActivity) }
            val playbackViewModel: com.example.ui.PlaybackViewModel = viewModel()
            val playbackState by playbackViewModel.state.collectAsStateWithLifecycle()
            val speechViewModel: com.example.ui.DailySpeechViewModel = viewModel()
            val speechState by speechViewModel.state.collectAsStateWithLifecycle()
            val zmanimViewModel: com.example.ui.ZmanimViewModel = viewModel()
            val zmanimPreferences by zmanimViewModel.preferences.collectAsStateWithLifecycle()
            val calculatedZmanimDay by zmanimViewModel.day.collectAsStateWithLifecycle()
            val zmanimLocating by zmanimViewModel.locating.collectAsStateWithLifecycle()
            val zmanimMessage by zmanimViewModel.message.collectAsStateWithLifecycle()
            var showZmanim by rememberSaveable { mutableStateOf(false) }
            var zmanimSettings by rememberSaveable { mutableStateOf(false) }
            var zmanimFocus by remember { mutableStateOf<com.example.domain.zmanim.ZmanId?>(null) }
            val zmanimDisplayDate by produceState(com.example.domain.zmanim.zmanimDisplayDate(uiState.selectedStudyDate, uiState.effectiveToday,
                java.time.LocalDate.now(java.time.ZoneId.of(zmanimPreferences.location?.timezoneId ?: java.time.ZoneId.systemDefault().id))), uiState.selectedStudyDate, uiState.effectiveToday,
                zmanimPreferences.location?.timezoneId) {
                while(true) {
                    val zone = java.time.ZoneId.of(zmanimPreferences.location?.timezoneId ?: java.time.ZoneId.systemDefault().id)
                    value = com.example.domain.zmanim.zmanimDisplayDate(uiState.selectedStudyDate, uiState.effectiveToday, java.time.LocalDate.now(zone))
                    kotlinx.coroutines.delay(30_000)
                }
            }
            val zmanimDay = calculatedZmanimDay?.takeIf {
                it.date == zmanimDisplayDate && it.location == zmanimPreferences.location &&
                    it.candleLightingMinutesOverride == zmanimPreferences.candleLightingMinutes &&
                    it.holidayInIsraelOverride == zmanimPreferences.holidayInIsrael && it.method == zmanimPreferences.method
            }
            val foreground by androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
            val zmanimNow by produceState(java.time.Instant.now(), foreground, zmanimDay) {
                while (foreground.isAtLeast(Lifecycle.State.STARTED)) {
                    value = java.time.Instant.now()
                    val nextChange = zmanimDay?.let { it.times + listOfNotNull(it.candleLighting?.result) }?.flatMap { listOfNotNull(it.rawInstant, it.displayedInstant) }
                        ?.filter { it > value }?.minOrNull()
                    val delay = nextChange?.let { java.time.Duration.between(value, it).toMillis().coerceAtLeast(1) }
                        ?.coerceAtMost(60_000) ?: 60_000
                    kotlinx.coroutines.delay(delay)
                }
            }
            val locationPermission = androidx.activity.compose.rememberLauncherForActivityResult(
                androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()) { grants ->
                if (grants.values.any { it }) zmanimViewModel.locate() else zmanimViewModel.permissionDenied()
            }
            val requestZmanimLocation: () -> Unit = {
                if (androidx.core.content.ContextCompat.checkSelfPermission(applicationContext, android.Manifest.permission.ACCESS_COARSE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED ||
                    androidx.core.content.ContextCompat.checkSelfPermission(applicationContext, android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED)
                    zmanimViewModel.locate()
                else locationPermission.launch(arrayOf(android.Manifest.permission.ACCESS_COARSE_LOCATION, android.Manifest.permission.ACCESS_FINE_LOCATION))
            }
            LaunchedEffect(zmanimDisplayDate) { zmanimViewModel.selectDate(zmanimDisplayDate) }
            LaunchedEffect(foreground) {
                while(foreground.isAtLeast(Lifecycle.State.STARTED)) {
                    zmanimViewModel.refreshIfNeeded()
                    kotlinx.coroutines.delay(60_000)
                }
            }
            LaunchedEffect(zmanimPreferences.enabled, zmanimPreferences.mode) { zmanimViewModel.refreshIfNeeded() }
            val personalViewModel: com.example.ui.PersonalTehillimViewModel = viewModel()
            val personalState by personalViewModel.state.collectAsStateWithLifecycle()
            val personalError by personalViewModel.error.collectAsStateWithLifecycle()
            var personalOpen by rememberSaveable { mutableStateOf(false) }
            var personalManagement by rememberSaveable { mutableStateOf(false) }
            val personalDate by produceState(uiState.selectedStudyDate, uiState.selectedStudyDate, uiState.effectiveToday, uiState.preferences.selectedCity, personalOpen) {
                while (personalOpen) {
                    val city = com.example.domain.sunset.SupportedCities.findCityByName(uiState.preferences.selectedCity)
                    value = com.example.domain.tehillim.PersonalPsalmCalendar.readingDate(
                        uiState.selectedStudyDate, uiState.effectiveToday, city, java.time.Instant.now())
                    kotlinx.coroutines.delay(30_000)
                }
            }
            val snackbarHostState = remember { SnackbarHostState() }
            val lifecycleOwner = LocalLifecycleOwner.current
            var prayerId by rememberSaveable { mutableStateOf<String?>(null) }
            var prayerAnchor by remember { mutableStateOf<String?>(null) }
            val pendingWidgetStudy by widgetRequest.collectAsStateWithLifecycle()
            LaunchedEffect(pendingWidgetStudy) {
                val study = pendingWidgetStudy ?: return@LaunchedEffect
                prayerId = null
                personalOpen = false
                viewModel.openFromWidget(study)
                widgetRequest.value = null
            }
            val prayers by produceState<PrayerBook?>(null, uiState.effectiveToday) {
                value = withContext(Dispatchers.IO) { PrayerRepository(applicationContext).load(uiState.effectiveToday) }
            }
            val prayerServices = prayers?.let { com.example.data.prayers.PrayerServices.group(it.sections) }.orEmpty()
            val prayer = if (prayerId == com.example.data.siddur.CHANUKAH_LIGHTING_ID) {
                val section = com.example.data.siddur.chanukahLightingSection()
                com.example.data.prayers.PrayerService(section.id, section.title, listOf(section))
            } else prayerServices.firstOrNull { it.id == prayerId }
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_STOP) {
                        zmanimViewModel.stopLocation()
                    }
                    if (event == Lifecycle.Event.ON_RESUME) {
                        viewModel.checkAndUpdateCurrentDate()
                        zmanimViewModel.refreshIfNeeded()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                }
            }

            LaunchedEffect(uiState.selectedStudyDate, uiState.dailyLesson, uiState.dailyChumash, uiState.dailyShnayimMikra,
                uiState.dailyTehillim, uiState.dailyTanya, uiState.dailyHayomYom,
                uiState.sectionChapters, uiState.completedChapterIds) { viewModel.refreshStudyProgress() }

            LaunchedEffect(uiState.dailyTanya?.date, uiState.dailyTanya?.fullRef, uiState.selectedStudyDate) {
                uiState.dailyTanya?.let { lesson ->
                    com.example.data.tanya.TanyaAudioRepository.get(applicationContext).resolve(lesson, uiState.selectedStudyDate.toString())
                }
            }

            LaunchedEffect(uiState.noticeMessage) {
                uiState.noticeMessage?.let { msg ->
                    snackbarHostState.showSnackbar(msg)
                    viewModel.clearNotice()
                }
            }

            val readerStudy = when {
                personalOpen -> ReaderDisplayStudy.TEHILLIM
                uiState.showSettingsDialog || uiState.activeCompletion != null ||
                    (uiState.isLoading && uiState.allSections.isEmpty()) -> null
                com.example.data.siddur.SiddurService.byId(prayerId) != null || prayer != null -> ReaderDisplayStudy.PRAYERS
                uiState.isChumashReaderOpen -> ReaderDisplayStudy.CHUMASH
                uiState.isShnayimMikraReaderOpen -> ReaderDisplayStudy.SHNAYIM_MIKRA
                uiState.isTehillimReaderOpen -> ReaderDisplayStudy.TEHILLIM
                uiState.isTanyaReaderOpen -> ReaderDisplayStudy.TANYA
                uiState.isHayomYomReaderOpen -> ReaderDisplayStudy.HAYOM_YOM
                uiState.isMitzvahReaderOpen && uiState.dailyMitzvahAssignment != null -> ReaderDisplayStudy.MITZVOT
                uiState.activeChapter != null -> if ((uiState.activeLesson?.track ?: uiState.dailyLesson?.track ?: uiState.preferences.selectedTrack) == "three")
                    ReaderDisplayStudy.RAMBAM_THREE else ReaderDisplayStudy.RAMBAM_ONE
                else -> null
            }
            val readerPreferences = uiState.preferences.forReader(readerStudy)
            androidx.compose.runtime.CompositionLocalProvider(
                com.example.ui.components.LocalLetterSpacingChange provides { value: Float ->
                    viewModel.setLetterSpacing(value, readerStudy)
                },
                com.example.ui.components.LocalSharedReaderDisplayChange provides
                    if (readerStudy != null) viewModel::setSharedReaderDisplay else null,
            ) {
            DailyRambamTheme(readerTheme = readerPreferences.readerTheme) {
                if (showZmanim) com.example.ui.components.ZmanimSheet(
                    date = zmanimDisplayDate,
                    fullDate = viewModel.getHebrewDateForDate(zmanimDisplayDate),
                    preferences = zmanimPreferences, day = zmanimDay, now = zmanimNow,
                    focus = zmanimFocus,
                    onOpenSettings = { showZmanim=false;zmanimSettings=true;viewModel.setShowSettings(true) },
                    onDismiss = { showZmanim = false; zmanimViewModel.clearMessage() },
                    playbackBar = { com.example.ui.components.GlobalPlaybackBar(playbackState, playbackViewModel::toggle,
                        { speechViewModel.action(com.example.data.speech.DailySpeechStatus.STOP); playbackViewModel.stop() }) }
                )
                Scaffold(
                    containerColor = if (uiState.isLoading && uiState.allSections.isEmpty()) androidx.compose.ui.graphics.Color.White else androidx.compose.material3.MaterialTheme.colorScheme.background,
                    modifier = Modifier.fillMaxSize(),
                    snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .consumeWindowInsets(innerPadding)
                    ) {
                        if (personalOpen) {
                            com.example.ui.screens.PersonalTehillimScreen(
                                state = personalState, date = personalDate, preferences = readerPreferences,
                                onBack = { personalOpen = false },
                                onSave = personalViewModel::save, onDelete = personalViewModel::delete,
                                onMove = personalViewModel::move,
                                onComplete = { entry, done -> personalViewModel.complete(entry, personalDate, done) },
                                onFontSizeChange = { viewModel.setFontSize(it, readerStudy) }, onLineSpacingChange = { viewModel.setLineSpacing(it, readerStudy) },
                                onFontFamilyChange = { viewModel.setFontFamily(it, readerStudy) }, onNikudToggle = { viewModel.setTehillimShowNikud(it, readerStudy) },
                                onThemeChange = { viewModel.setReaderTheme(it, readerStudy) }, onKeepScreenOnChange = { viewModel.setKeepScreenOn(it, readerStudy) },
                                error = personalError, startWithManagement = personalManagement,
                                onOpenDailyPsalms = if (personalManagement) null else {
                                    {
                                        personalOpen = false
                                        if (!uiState.isTehillimReaderOpen) viewModel.openTehillimReader(true)
                                    }
                                }
                            )
                        } else if (uiState.showSettingsDialog) {
                            SettingsScreen(
                                onRateInStore={ if(!reviewCoordinator.openStore()) android.widget.Toast.makeText(
                                    this@MainActivity,"לא ניתן לפתוח את החנות כרגע.",android.widget.Toast.LENGTH_SHORT).show() },
                                zmanimPreferences = zmanimPreferences,
                                onZmanimChange = zmanimViewModel::update,
                                onZmanimLocate = requestZmanimLocation,
                                zmanimLocating = zmanimLocating,
                                zmanimMessage = zmanimMessage,
                                expandZmanim = zmanimSettings,
                                personalPsalmCount = personalState.entries.size,
                                onOpenPersonalPsalms = { personalManagement = true; personalOpen = true },
                                preferences = uiState.preferences,
                                onBack = { viewModel.setShowSettings(false) },
                                onDayBoundaryChange = { viewModel.setDayBoundary(it) },
                                onCityChange = { viewModel.setCity(it) },
                                onFontFamilyChange = { viewModel.setFontFamily(it) },
                                onToggleStudy = { viewModel.toggleStudyVisibility(it) },
                                onShowStudyCompletionsChange = viewModel::setShowStudyCompletions,
                                onTanyaBookViewChange = { viewModel.setTanyaBookView(it) },
                                onOpenAttribution = { viewModel.setShowAttribution(true) },
                                onFontSizeChange = { viewModel.setFontSize(it) },
                                onLineSpacingChange = { viewModel.setLineSpacing(it) },
                                onLetterSpacingChange = { viewModel.setLetterSpacing(it) },
                                onNikudToggle = { viewModel.toggleShowNikud(it) },
                                onThemeChange = { viewModel.setReaderTheme(it) },
                                onKeepScreenOnChange = { viewModel.setKeepScreenOn(it) }
                            )
                        } else if (uiState.isLoading && uiState.allSections.isEmpty()) {
                            com.example.ui.components.WalkingLoadingScreen()
                        } else if (uiState.activeCompletion != null) {
                            com.example.ui.screens.StudyCompletionReaderScreen(
                                entry = uiState.activeCompletion!!, preferences = uiState.preferences,
                                onBack = { viewModel.closeStudyCompletion() },
                                onSave = { viewModel.saveStudyCompletion(it) },
                                onCompleted = { viewModel.removeStudyCompletion(uiState.activeCompletion!!.id) }
                            )
                        } else if (com.example.data.siddur.SiddurService.byId(prayerId) != null) {
                            com.example.ui.siddur.SiddurScreen(
                                service = com.example.data.siddur.SiddurService.byId(prayerId)!!,
                                preferences = readerPreferences,
                                openingSectionAnchor = prayerAnchor,
                                onBack = { prayerId = null },
                                onFontSizeChange = { viewModel.setFontSize(it, readerStudy) },
                                onLineSpacingChange = { viewModel.setLineSpacing(it, readerStudy) },
                                onFontFamilyChange = { viewModel.setFontFamily(it, readerStudy) },
                                onNikudToggle = { viewModel.toggleShowNikud(it, readerStudy) },
                                onThemeChange = { viewModel.setReaderTheme(it, readerStudy) },
                                onKeepScreenOnChange = { viewModel.setKeepScreenOn(it, readerStudy) }
                            )
                        } else if (prayer != null) {
                            androidx.compose.runtime.key(prayer.id) {
                                val prayerSections = prayerServices
                                val prayerIndex = prayerSections.indexOfFirst { it.id == prayer.id }
                                PrayerReaderScreen(
                                    service = prayer,
                                    date = uiState.effectiveToday,
                                    preferences = readerPreferences,
                                    onBack = { prayerId = null },
                                    onNextPrayer = if (prayerIndex in 0 until prayerSections.lastIndex) ({ prayerId = prayerSections[prayerIndex + 1].id }) else null,
                                    onPrevPrayer = if (prayerIndex > 0) ({ prayerId = prayerSections[prayerIndex - 1].id }) else null,
                                    onFontSizeChange = { viewModel.setFontSize(it, readerStudy) },
                                    onLineSpacingChange = { viewModel.setLineSpacing(it, readerStudy) },
                                    onFontFamilyChange = { viewModel.setFontFamily(it, readerStudy) },
                                    onNikudToggle = { viewModel.toggleShowNikud(it, readerStudy) },
                                    onThemeChange = { viewModel.setReaderTheme(it, readerStudy) },
                                    onKeepScreenOnChange = { viewModel.setKeepScreenOn(it, readerStudy) }
                                )
                            }
                        } else if (uiState.isChumashReaderOpen) {
                            // Callbacks keep the lesson they were created for, so a late save never lands on another day.
                            val lesson = uiState.dailyChumash
                            BackHandler(enabled = true) {
                                viewModel.closeChumashReader()
                            }
                            ChumashReaderScreen(
                                onSaveCompletion = { viewModel.saveStudyCompletion(it) },
                                chumashLesson = uiState.dailyChumash,
                                selectedAliyaIndex = uiState.selectedChumashAliyaIndex,
                                preferences = readerPreferences,
                                isLoading = uiState.isChumashLoading,
                                onSelectAliya = { viewModel.selectChumashAliya(it) },
                                onTorahTextModeChange = { viewModel.setTorahTextMode(it, readerStudy) },
                                onNikudToggle = { viewModel.toggleShowNikud(it, readerStudy) },
                                onChangeFontSize = { viewModel.setFontSize(it, readerStudy) },
                                onToggleAliyaCompletion = { _, aliyaIdx ->
                                    lesson?.let { viewModel.toggleChumashAliyaCompleted(it, aliyaIdx) }
                                },
                                onBack = { viewModel.closeChumashReader() },
                                onSavePosition = { verse, aliya ->
                                    lesson?.let { viewModel.saveChumashPosition(verse, aliya, it) }
                                },
                                savedPosition = uiState.latestChumashPosition,
                                hebrewDateText = uiState.dailyLesson?.hebrewDate ?: "",
                                onNextDay = { viewModel.stepSelectedDate(1) },
                                onPrevDay = { viewModel.stepSelectedDate(-1) },
                                onOpenDatePicker = { viewModel.setShowDatePicker(true) },
                                onLineSpacingChange = { viewModel.setLineSpacing(it, readerStudy) },
                                onFontFamilyChange = { viewModel.setFontFamily(it, readerStudy) },
                                onThemeChange = { viewModel.setReaderTheme(it, readerStudy) },
                                onKeepScreenOnChange = { viewModel.setKeepScreenOn(it, readerStudy) }
                            )
                        } else if (uiState.isShnayimMikraReaderOpen) {
                            val lesson = uiState.dailyShnayimMikra
                            BackHandler(enabled = true) {
                                viewModel.closeShnayimMikraReader()
                            }
                            ChumashReaderScreen(
                                onSaveCompletion = { viewModel.saveStudyCompletion(it) },
                                chumashLesson = uiState.dailyShnayimMikra,
                                selectedAliyaIndex = uiState.selectedShnayimMikraAliyaIndex,
                                preferences = readerPreferences,
                                isLoading = uiState.isChumashLoading,
                                onSelectAliya = { viewModel.selectShnayimMikraAliya(it) },
                                onTorahTextModeChange = { viewModel.setTorahTextMode(it, readerStudy) },
                                onChangeFontSize = { viewModel.setFontSize(it, readerStudy) },
                                onToggleAliyaCompletion = { _, aliyaIdx ->
                                    lesson?.let { viewModel.toggleShnayimMikraAliyaCompleted(it, aliyaIdx) }
                                },
                                onBack = { viewModel.closeShnayimMikraReader() },
                                onSavePosition = { verse, aliya ->
                                    lesson?.let { viewModel.saveShnayimMikraPosition(verse, aliya, it) }
                                },
                                savedPosition = uiState.latestShnayimMikraPosition,
                                hebrewDateText = uiState.dailyLesson?.hebrewDate ?: "",
                                onNextDay = { viewModel.stepSelectedDate(1) },
                                onPrevDay = { viewModel.stepSelectedDate(-1) },
                                onOpenDatePicker = { viewModel.setShowDatePicker(true) },
                                onLineSpacingChange = { viewModel.setLineSpacing(it, readerStudy) },
                                onFontFamilyChange = { viewModel.setFontFamily(it, readerStudy) },
                                onThemeChange = { viewModel.setReaderTheme(it, readerStudy) },
                                onKeepScreenOnChange = { viewModel.setKeepScreenOn(it, readerStudy) },
                                onShnayimMikraScopeChange = { viewModel.setShnayimMikraScope(it) },
                                shnayimMikra = true
                            )
                        } else if (uiState.isTehillimReaderOpen) {
                            val lesson = uiState.dailyTehillim
                            BackHandler(enabled = true) {
                                viewModel.openTehillimReader(false)
                            }
                            TehillimReaderScreen(
                                onOpenPersonalPsalms = { personalManagement = false; personalOpen = true },
                                onSaveCompletion = { viewModel.saveStudyCompletion(it) },
                                onCompleted = { lesson?.let { viewModel.completeStudy("tehillim", it.date) } },
                                lesson = uiState.dailyTehillim,
                                isLoading = uiState.isTehillimLoading,
                                onBack = { viewModel.openTehillimReader(false) },
                                preferences = readerPreferences,
                                onFontSizeChange = { viewModel.setFontSize(it, readerStudy) },
                                onLineSpacingChange = { viewModel.setLineSpacing(it, readerStudy) },
                                onFontFamilyChange = { viewModel.setFontFamily(it, readerStudy) },
                                onNikudToggle = { viewModel.setTehillimShowNikud(it, readerStudy) },
                                onThemeChange = { viewModel.setReaderTheme(it, readerStudy) },
                                onKeepScreenOnChange = { viewModel.setKeepScreenOn(it, readerStudy) },
                                hebrewDateText = uiState.dailyLesson?.hebrewDate ?: "",
                                onNextDay = { viewModel.stepSelectedDate(1) },
                                onPrevDay = { viewModel.stepSelectedDate(-1) },
                                onOpenDatePicker = { viewModel.setShowDatePicker(true) },
                                onSavePosition = { verse, chapter -> lesson?.let { viewModel.saveTehillimPosition(verse, chapter, it.date) } },
                                savedPosition = uiState.latestTehillimPosition
                            )
                        } else if (uiState.isTanyaReaderOpen) {
                            BackHandler(enabled = true) {
                                viewModel.openTanyaReader(false)
                            }
                            TanyaReaderScreen(
                                audioStudyDate = uiState.selectedStudyDate.toString(),
                                onSaveCompletion = { viewModel.saveStudyCompletion(it) },
                                onBookViewChange = { viewModel.setTanyaBookView(it) },
                                onBookNikudChange = { viewModel.setTanyaBookNikud(it) },
                                lesson = uiState.dailyTanya,
                                isLoading = uiState.isTanyaLoading,
                                onBack = { viewModel.openTanyaReader(false) },
                                preferences = readerPreferences,
                                onFontSizeChange = { viewModel.setFontSize(it, readerStudy) },
                                onLineSpacingChange = { viewModel.setLineSpacing(it, readerStudy) },
                                onFontFamilyChange = { viewModel.setFontFamily(it, readerStudy) },
                                onNikudToggle = { viewModel.toggleShowNikud(it, readerStudy) },
                                onThemeChange = { viewModel.setReaderTheme(it, readerStudy) },
                                onKeepScreenOnChange = { viewModel.setKeepScreenOn(it, readerStudy) },
                                hebrewDateText = uiState.dailyLesson?.hebrewDate ?: "",
                                onNextDay = { viewModel.stepSelectedDate(1) },
                                onPrevDay = { viewModel.stepSelectedDate(-1) },
                                onOpenDatePicker = { viewModel.setShowDatePicker(true) },
                                onToggleCompletion = { viewModel.toggleTanyaCompletion() },
                                onSavePosition = { sec, les -> viewModel.saveTanyaPosition(sec, les) },
                                savedPosition = uiState.latestTanyaPosition
                            )
                        } else if (uiState.isHayomYomReaderOpen) {
                            TanyaReaderScreen(
                                onSaveCompletion = { viewModel.saveStudyCompletion(it) },
                                lesson = uiState.dailyHayomYom, isLoading = false,
                                readerTitle = "היום יום", contentId = "hayom_yom", allowPrintLayout = false,
                                onBack = { viewModel.openHayomYomReader(false) },
                                preferences = readerPreferences,
                                onFontSizeChange = { viewModel.setFontSize(it, readerStudy) },
                                onLineSpacingChange = { viewModel.setLineSpacing(it, readerStudy) },
                                onFontFamilyChange = { viewModel.setFontFamily(it, readerStudy) },
                                onNikudToggle = { viewModel.toggleShowNikud(it, readerStudy) },
                                onThemeChange = { viewModel.setReaderTheme(it, readerStudy) },
                                onKeepScreenOnChange = { viewModel.setKeepScreenOn(it, readerStudy) },
                                hebrewDateText = uiState.dailyHayomYom?.hebrewDate.orEmpty(),
                                onNextDay = { viewModel.stepSelectedDate(1) },
                                onPrevDay = { viewModel.stepSelectedDate(-1) },
                                onOpenDatePicker = { viewModel.setShowDatePicker(true) },
                                onToggleCompletion = { viewModel.completeHayomYom() },
                                onSavePosition = { section, lesson -> viewModel.saveHayomYomPosition(section, lesson) }
                            )
                        } else if (uiState.isMitzvahReaderOpen && uiState.dailyMitzvahAssignment != null) {
                            val mitzvahDate = uiState.dailyMitzvahAssignment!!.studyDate.toString()
                            BackHandler(enabled = true) {
                                viewModel.openMitzvahReader(false)
                            }
                            MitzvahReaderScreen(
                                onSaveCompletion = { viewModel.saveStudyCompletion(it) },
                                onCompleted = { viewModel.completeStudy("mitzvot", mitzvahDate) },
                                assignment = uiState.dailyMitzvahAssignment!!,
                                entries = uiState.dailyMitzvahEntries,
                                preferences = readerPreferences,
                                hebrewDateText = uiState.dailyLesson?.hebrewDate ?: "",
                                savedAnchor = uiState.savedMitzvahAnchor,
                                onBack = { viewModel.openMitzvahReader(false) },
                                onSavePosition = { index, blockId, sectionId, label ->
                                    viewModel.saveMitzvahPosition(index, blockId, sectionId, mitzvahDate, label)
                                },
                                onNextDay = { viewModel.stepSelectedDate(1) },
                                onPrevDay = { viewModel.stepSelectedDate(-1) },
                                onOpenDatePicker = { viewModel.setShowDatePicker(true) },
                                onFontSizeChange = { viewModel.setFontSize(it, readerStudy) },
                                onLineSpacingChange = { viewModel.setLineSpacing(it, readerStudy) },
                                onFontFamilyChange = { viewModel.setFontFamily(it, readerStudy) },
                                onNikudToggle = { viewModel.toggleShowNikud(it, readerStudy) },
                                onThemeChange = { viewModel.setReaderTheme(it, readerStudy) },
                                onKeepScreenOnChange = { viewModel.setKeepScreenOn(it, readerStudy) }
                            )
                        } else if (uiState.activeChapter != null) {
                            val rambamLesson = uiState.activeLesson ?: uiState.dailyLesson
                            val audioTrack = rambamLesson?.track ?: "one"
                            val selectedAudioState = if (speechState.active && speechState.lessonId?.startsWith("rambam-${rambamLesson?.studyDate}-$audioTrack-") != true)
                                com.example.data.speech.DailySpeechState() else speechState
                            ReaderScreen(
                                audioPlaying = speechState.playing,
                                audioLoading = speechState.preparing && !speechState.paused,
                                audioControls = {
                                    com.example.ui.components.DailySpeechControls(selectedAudioState,
                                        rambamLesson?.hebrewDate.orEmpty(), rambamLesson?.track ?: "one",
                                        onStart={ speechViewModel.prepare(viewModel::prepareRecordedListening) },
                                        onSeek=speechViewModel::seek,
                                        onAction={ action ->
                                            if(action=="daily_speech.restart") speechState.lessonId?.let { speechViewModel.restart(it) }
                                            else speechViewModel.action(action)
                                        })
                                },
                                onSaveCompletion = { viewModel.saveStudyCompletion(it) },
                                chapter = uiState.activeChapter!!,
                                section = uiState.activeSection,
                                halachot = uiState.activeHalachot,
                                activeChaptersList = uiState.activeChaptersList,
                                savedPosition = uiState.activeReadingPosition,
                                isCompleted = uiState.isCurrentChapterCompleted,
                                preferences = readerPreferences.copy(selectedTrack = rambamLesson?.track ?: readerPreferences.selectedTrack),
                                dailyLesson = rambamLesson,
                                completedChapterIds = uiState.completedChapterIds,
                                onOpenChapter = { chId -> viewModel.openChapter(chId) },
                                onSaveImmediate = { chapterId, index, fraction ->
                                    viewModel.saveReadingPositionImmediate(chapterId, index, fraction, rambamLesson)
                                },
                                onBack = { viewModel.closeReader() },
                                onScrollChanged = { chapterId, index, fraction ->
                                    viewModel.onScrollPositionChanged(chapterId, index, fraction, rambamLesson)
                                },
                                onMarkCompleted = { chId ->
                                    viewModel.markChapterCompleted(chId)
                                },
                                onNextChapter = { viewModel.goToNextChapter() },
                                onPreviousChapter = { viewModel.goToPreviousChapter() },
                                onJumpToToday = {
                                    viewModel.resumeLastReading()
                                },
                                onOpenDatePicker = { viewModel.setShowDatePicker(true) },
                                onFontSizeChange = { size -> viewModel.setFontSize(size, readerStudy) },
                                onLineSpacingChange = { spacing -> viewModel.setLineSpacing(spacing, readerStudy) },
                                onFontFamilyChange = { family -> viewModel.setFontFamily(family, readerStudy) },
                                onNikudToggle = { show -> viewModel.toggleShowNikud(show, readerStudy) },
                                onThemeChange = { theme -> viewModel.setReaderTheme(theme, readerStudy) },
                                onKeepScreenOnChange = { keep -> viewModel.setKeepScreenOn(keep, readerStudy) },
                                onNextDay = { viewModel.stepSelectedDate(1) },
                                onPrevDay = { viewModel.stepSelectedDate(-1) }
                            )
                        } else if (uiState.journal != null) {
                            com.example.ui.screens.StudyJournalScreen(
                                state = uiState.journal!!,
                                today = uiState.effectiveToday,
                                onBack = viewModel::closeJournal,
                                onSelectDate = viewModel::selectJournalDate,
                                onStepMonth = viewModel::stepJournalMonth,
                                onOpenStudy = viewModel::openJournalStudy,
                                onToggleStudy = viewModel::toggleJournalStudy,
                                onCompleteDay = viewModel::completeJournalDay,
                                onUndo = viewModel::undoJournalChange
                            )
                        } else {
                            HomeScreen(
                                onOpenJournal = { date -> viewModel.openJournal(date ?: uiState.selectedStudyDate) },
                                siddurAgenda = if (uiState.selectedTab == com.example.ui.HomeTab.PRAYERS)
                                    com.example.data.siddur.siddurAgenda(zmanimDisplayDate, zmanimNow, zmanimDay)
                                else emptyList(),
                                showCivilDate = zmanimPreferences.showCivilDate,
                                zmanimHeader = {
                                    com.example.ui.components.ZmanimHeader(zmanimPreferences, zmanimDay, zmanimNow,
                                        onScrollHintShown = zmanimViewModel::markScrollHintShown) {
                                        zmanimViewModel.refreshIfNeeded(); zmanimFocus = it; zmanimSettings = false; showZmanim = true
                                    }
                                },
                                zmanimDateContext = zmanimPreferences.takeIf { it.enabled }?.location?.let { location ->
                                    val zone = java.time.ZoneId.of(location.timezoneId)
                                    listOfNotNull(
                                        "זמנים להיום".takeIf { zmanimDisplayDate != uiState.selectedStudyDate },
                                        (if (location.gps) "UTC${zmanimDisplayDate.atTime(12, 0).atZone(zone).offset.id}" else location.name.substringBefore(",")).takeIf { zone != java.time.ZoneId.systemDefault() }
                                    ).joinToString(" · ").ifBlank { null }
                                },
                                personalPsalmCount = personalState.entries.size,
                                onOpenPersonalPsalms = { personalManagement = false; personalOpen = true },
                                onOpenCompletion = { viewModel.openStudyCompletion(it) },
                                onRemoveCompletion = { viewModel.removeStudyCompletion(it) },
                                uiState = uiState,
                                onGetRambamLesson = { track -> viewModel.getLessonForDate(uiState.selectedStudyDate, track) },
                                onOpenRambamTrack = { track -> viewModel.openRambamTrack(track) },
                                onGetHebrewDate = { date -> viewModel.getHebrewDateForDate(date) },
                                onOpenChapter = { chapterId ->
                                    viewModel.openChapter(chapterId)
                                },
                                onOpenDailyLesson = {
                                    viewModel.openDailyLesson()
                                },
                                onResumeReading = {
                                    viewModel.resumeLastReading()
                                },
                                onResumeStudy = { track -> viewModel.resumeStudy(track) },
                                onTrackSelect = { track ->
                                    viewModel.selectTrack(track)
                                },
                                onSelectDate = { date ->
                                    viewModel.setSelectedStudyDate(date)
                                },
                                onStepDate = { delta ->
                                    viewModel.stepSelectedDate(delta)
                                },
                                onToggleDateDrawer = {
                                    viewModel.toggleDateDrawer()
                                },
                                onSelectTab = { tab ->
                                    viewModel.selectHomeTab(tab)
                                },
                                onOpenEditSheet = {
                                    viewModel.setShowEditStudySheet(true)
                                },
                                onCloseEditSheet = {
                                    viewModel.setShowEditStudySheet(false)
                                },
                                onToggleStudyVisibility = { key ->
                                    viewModel.toggleStudyVisibility(key)
                                },
                                onDayBoundaryChange = { boundary ->
                                    viewModel.setDayBoundary(boundary)
                                },
                                onCityChange = { city ->
                                    viewModel.setCity(city)
                                },
                                onOpenSettings = {
                                    zmanimSettings=false
                                    viewModel.setShowSettings(true)
                                },
                                onOpenAttribution = {
                                    viewModel.setShowAttribution(true)
                                },
                                onOpenChumash = {
                                    viewModel.openChumashReader()
                                },
                                onOpenShnayimMikra = {
                                    viewModel.openShnayimMikraReader()
                                },
                                onOpenTehillim = {
                                    viewModel.openTehillimReader(true)
                                },
                                onOpenTanya = {
                                    viewModel.openTanyaReader(true)
                                },
                                onOpenMitzvah = {
                                    viewModel.openMitzvahReader(true)
                                },
                                onOpenHayomYom = { viewModel.openHayomYomReader(true) },
                                prayerSections = prayers?.sections.orEmpty(),
                                onOpenPrayer = { id ->
                                    prayerAnchor = null
                                    prayerId = id
                                },
                                onOpenPrayerSection = { id, anchor ->
                                    prayerAnchor = anchor
                                    prayerId = id
                                }
                            )
                        }

                        FloatingPlaybackOverlay(
                            state = playbackState,
                            onToggle = playbackViewModel::toggle,
                            onStop = {
                                speechViewModel.action(com.example.data.speech.DailySpeechStatus.STOP)
                                playbackViewModel.stop()
                            },
                            extraBottomClearance = if (uiState.activeCompletion != null) 48.dp else 0.dp
                        )

                        // Calendar Date Picker Dialog
                        if (uiState.showDatePickerDialog) {
                            CalendarDatePickerDialog(
                                initialDate = uiState.viewingDate,
                                getLessonForDate = { date -> viewModel.getLessonForDate(date) },
                                onDismiss = { viewModel.setShowDatePicker(false) },
                                onDateSelected = { date -> viewModel.selectDateAndOpenLesson(date) }
                            )
                        }

                        // Attribution Dialog
                        if (uiState.showAttributionDialog) {
                            AttributionDialog(
                                onDismiss = { viewModel.setShowAttribution(false) }
                            )
                        }
                    }
                }
            }
            }
        }
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        WidgetLaunch.consume(intent)?.let { widgetRequest.value = it }
    }

    override fun onStop() {
        super.onStop()
        DailyStudyWidgetUpdater.requestRefresh(this)
    }
}
