package com.example.data.prayers

import com.example.domain.zmanim.ZmanId
import com.example.domain.zmanim.ZmanimDay
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate

data class PrayerAgendaEntry(
    val service: PrayerService,
    val timeLabel: String? = null,
    val endsAt: Instant? = null
)

data class PrayerAgenda(val next: PrayerAgendaEntry?, val following: List<PrayerAgendaEntry>)

object PrayerAgendaPlanner {
    private val scheduledIds = setOf("shacharit", "mincha", "maariv", "arvit", "chanukah_candles")

    fun plan(services: List<PrayerService>, date: LocalDate, day: ZmanimDay?, now: Instant): PrayerAgenda {
        val times = day?.takeIf { it.date == date }
        fun time(id: ZmanId) = times?.times?.firstOrNull { it.id == id }
        val friday = date.dayOfWeek == DayOfWeek.FRIDAY
        val saturday = date.dayOfWeek == DayOfWeek.SATURDAY
        val holiday = PrayerDayRules.of(date, times?.holidayInIsraelOverride
            ?: (times == null || times.location.timezoneId == "Asia/Jerusalem")).outOfScope
        val tomorrowIsChanukah = services.any { it.id == "chanukah_candles" } &&
            PrayerDayRules.of(date.plusDays(1)).chanukah
        val byId = services.associateBy { it.id }
        val morningEnd = time(ZmanId.NOON)
        val beforeShabbat = times?.candleLighting?.takeUnless { it.afterNightfall }?.result
        fun label(prefix: String, id: ZmanId): String? {
            val zone = times?.zone ?: return null
            return time(id)?.takeIf { it.displayedInstant != null }?.let { "$prefix${it.display(zone)}" }
        }

        val entries = buildList {
            if (holiday == null) {
                byId["shacharit"]?.let {
                    add(PrayerAgendaEntry(it, label("עד חצות ", ZmanId.NOON), morningEnd?.rawInstant))
                }
                byId["mincha"]?.let {
                    add(PrayerAgendaEntry(it, label("מ־", ZmanId.MINCHA_GEDOLA),
                        (beforeShabbat ?: time(ZmanId.SUNSET))?.rawInstant))
                }
            }
            if (saturday) {
                (byId["maariv"] ?: byId["arvit"])?.let {
                    add(PrayerAgendaEntry(it, "במוצאי שבת"))
                }
            }
            if (tomorrowIsChanukah) {
                byId["chanukah_candles"]?.let {
                    add(PrayerAgendaEntry(it, when {
                        friday -> "לפני נרות שבת"
                        saturday -> "במוצאי שבת"
                        else -> "אחרי השקיעה"
                    }, if (friday) (beforeShabbat ?: time(ZmanId.SUNSET))?.rawInstant else null))
                }
            }
            if (!friday && holiday == null) {
                (byId["maariv"] ?: byId["arvit"])?.let {
                    add(PrayerAgendaEntry(it, label("מצאת הכוכבים ", ZmanId.NIGHT)))
                }
            }
        }
        val isToday = times?.let { now.atZone(it.zone).toLocalDate() == date } == true
        val upcoming = if (isToday) entries.filter { it.endsAt?.let(now::isBefore) != false } else entries
        val fridayLightingOpen = isToday && friday &&
            time(ZmanId.PLAG)?.rawInstant?.let { now >= it } == true
        val next = (if (fridayLightingOpen) upcoming.firstOrNull { it.service.id == "chanukah_candles" }
            else null) ?: upcoming.firstOrNull()
        val onDemand = services.filter { it.id !in scheduledIds }.map { PrayerAgendaEntry(it) }
        return PrayerAgenda(next, upcoming.filterNot { it.service.id == next?.service?.id } + onDemand)
    }
}
