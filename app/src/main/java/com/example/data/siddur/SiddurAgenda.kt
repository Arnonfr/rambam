package com.example.data.siddur

import com.example.data.prayers.PrayerDayRules
import com.example.data.prayers.PrayerSection
import com.example.domain.zmanim.ZmanId
import com.example.domain.zmanim.ZmanimDay
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate

const val CHANUKAH_LIGHTING_ID = "chanukah_candles"

data class SiddurAgendaEntry(val id: String, val title: String, val detail: String? = null)

fun siddurAgenda(date: LocalDate, now: Instant, zmanim: ZmanimDay?): List<SiddurAgendaEntry> {
    val day = zmanim?.takeIf { it.date == date }
    val zone = day?.zone ?: java.time.ZoneId.systemDefault()
    val isToday = now.atZone(zone).toLocalDate() == date
    val friday = date.dayOfWeek == DayOfWeek.FRIDAY
    val saturday = date.dayOfWeek == DayOfWeek.SATURDAY
    val inIsrael = day?.holidayInIsraelOverride ?: (day == null || zone.id == "Asia/Jerusalem")
    val weekdayServices = PrayerDayRules.of(date, inIsrael).outOfScope == null
    val lightingTonight = PrayerDayRules.of(date.plusDays(1), inIsrael).chanukah
    fun time(id: ZmanId) = day?.times?.firstOrNull { it.id == id }
    val active = if (isToday) SiddurService.upcoming(now, day) else null
    val beforeMorning = active?.first == SiddurService.MAARIV && now.atZone(zone).hour < 12
    val activeMaariv = active?.takeIf { beforeMorning && weekdayServices }
        ?.let { SiddurAgendaEntry(it.first.id, it.first.title, it.second) }
    val fridayCutoff = day?.candleLighting?.takeUnless { it.afterNightfall }?.result?.rawInstant
        ?: time(ZmanId.SUNSET)?.rawInstant
    val candlesStillUpcoming = lightingTonight && (!friday || !isToday || fridayCutoff == null || now < fridayCutoff)
    val candles = SiddurAgendaEntry(CHANUKAH_LIGHTING_ID, "הדלקת נרות חנוכה", when {
        friday -> "לפני נרות שבת"
        saturday -> "במוצאי שבת"
        else -> "אחרי השקיעה"
    })
    val lightingMoment = when {
        friday -> time(ZmanId.PLAG)?.rawInstant
        saturday -> time(ZmanId.NIGHT)?.rawInstant
        else -> time(ZmanId.SUNSET)?.rawInstant
    }
    val highlightLighting = candlesStillUpcoming && isToday && lightingMoment != null && now >= lightingMoment &&
        (friday || saturday || time(ZmanId.NIGHT)?.rawInstant?.let { now < it } != false)

    return buildList {
        if (highlightLighting) add(candles)
        if (activeMaariv != null) add(activeMaariv)
        for (service in SiddurService.entries) {
            val available = when (service) {
                SiddurService.SHACHARIT -> weekdayServices && active?.first != SiddurService.MINCHA &&
                    (active?.first != SiddurService.MAARIV || beforeMorning)
                SiddurService.MINCHA -> weekdayServices &&
                    (active?.first != SiddurService.MAARIV || beforeMorning) &&
                    (!friday || !isToday || fridayCutoff == null || now < fridayCutoff)
                SiddurService.MAARIV -> activeMaariv == null && ((weekdayServices && !friday) || saturday)
            }
            if (service == SiddurService.MAARIV && !saturday && candlesStillUpcoming && !highlightLighting &&
                (!isToday || active?.first != SiddurService.MAARIV)) add(candles)
            if (available) add(SiddurAgendaEntry(service.id, service.title, when {
                saturday -> "במוצאי שבת"
                active?.first == service -> active.second
                else -> null
            }))
        }
        if (candlesStillUpcoming && none { it.id == CHANUKAH_LIGHTING_ID }) add(candles)
    }
}

fun chanukahLightingSection() = PrayerSection(
    CHANUKAH_LIGHTING_ID,
    "הדלקת נרות חנוכה",
    "נוסח חב״ד",
    listOf(
        "לפני ההדלקה",
        "בָּרוּךְ אַתָּה יְיָ אֱלֹהֵינוּ מֶלֶךְ הָעוֹלָם, אֲשֶׁר קִדְּשָׁנוּ בְּמִצְוֹתָיו וְצִוָּנוּ לְהַדְלִיק נֵר חֲנֻכָּה.",
        "בָּרוּךְ אַתָּה יְיָ אֱלֹהֵינוּ מֶלֶךְ הָעוֹלָם, שֶׁעָשָׂה נִסִּים לַאֲבוֹתֵינוּ בַּיָּמִים הָהֵם בַּזְּמַן הַזֶּה.",
        "בהדלקה הראשונה השנה מוסיפים",
        "בָּרוּךְ אַתָּה יְיָ אֱלֹהֵינוּ מֶלֶךְ הָעוֹלָם, שֶׁהֶחֱיָנוּ וְקִיְּמָנוּ וְהִגִּיעָנוּ לַזְּמַן הַזֶּה.",
        "אחרי ההדלקה",
        "הַנֵּרוֹת הַלָּלוּ אָנוּ מַדְלִיקִין עַל הַתְּשׁוּעוֹת, וְעַל הַנִּסִּים, וְעַל הַנִּפְלָאוֹת, שֶׁעָשִׂיתָ לַאֲבוֹתֵינוּ בַּיָּמִים הָהֵם בַּזְּמַן הַזֶּה, עַל יְדֵי כֹהֲנֶיךָ הַקְּדוֹשִׁים. וְכָל שְׁמוֹנַת יְמֵי חֲנֻכָּה הַנֵּרוֹת הַלָּלוּ קֹדֶשׁ הֵם, וְאֵין לָנוּ רְשׁוּת לְהִשְׁתַּמֵּשׁ בָּהֶן, אֶלָּא לִרְאוֹתָן בִּלְבָד, כְּדֵי לְהוֹדוֹת וּלְהַלֵּל לְשִׁמְךָ הַגָּדוֹל עַל נִסֶּיךָ וְעַל נִפְלְאוֹתֶיךָ וְעַל יְשׁוּעוֹתֶיךָ."
    )
)
