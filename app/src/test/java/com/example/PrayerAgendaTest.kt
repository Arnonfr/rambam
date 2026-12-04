package com.example

import com.example.data.prayers.PrayerAgendaPlanner
import com.example.data.prayers.PrayerService
import com.example.domain.zmanim.CandleLightingEvent
import com.example.domain.zmanim.ZmanId
import com.example.domain.zmanim.ZmanResult
import com.example.domain.zmanim.ZmanimDay
import com.example.domain.zmanim.ZmanimPreferences
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PrayerAgendaTest {
    private val date = LocalDate.of(2026, 12, 4) // Erev Chanukah; Friday.
    private val zone = ZoneId.of("Asia/Jerusalem")
    private val services = listOf("grace", "maariv", "chanukah_candles", "mincha", "shacharit")
        .map { PrayerService(it, it, emptyList()) }

    private fun at(hour: Int) = date.atTime(hour, 0).atZone(zone).toInstant()

    private val times = ZmanimDay(
        date, ZmanimPreferences.defaultLocation,
        listOf(ZmanResult(ZmanId.NOON, at(12)), ZmanResult(ZmanId.MINCHA_GEDOLA, at(13)),
            ZmanResult(ZmanId.PLAG, at(15)), ZmanResult(ZmanId.SUNSET, at(17))),
        CandleLightingEvent(ZmanResult(ZmanId.CANDLES, at(16)), "כניסת שבת", false, 18)
    )

    @Test fun fridayAgendaListsEveryVisibleItemOnceAndInOrder() {
        val agenda = PrayerAgendaPlanner.plan(services, date, times, at(11))
        assertEquals("shacharit", agenda.next?.service?.id)
        assertEquals(listOf("mincha", "chanukah_candles", "grace"), agenda.following.map { it.service.id })
    }

    @Test fun expiredMorningDoesNotRepeatInTheList() {
        val agenda = PrayerAgendaPlanner.plan(services, date, times, at(12))
        assertEquals("mincha", agenda.next?.service?.id)
        assertEquals(listOf("chanukah_candles", "grace"), agenda.following.map { it.service.id })
    }

    @Test fun chanukahLightingCanLeadTheFridayAgenda() {
        val agenda = PrayerAgendaPlanner.plan(services, date, times, at(15))
        assertEquals("chanukah_candles", agenda.next?.service?.id)
        assertEquals(listOf("mincha", "grace"), agenda.following.map { it.service.id })
    }

    @Test fun candleLightingIsNotShownOutsideChanukahOrWithoutItsReader() {
        val regularFriday = date.minusWeeks(1)
        val regular = PrayerAgendaPlanner.plan(services, regularFriday, null, at(11))
        val noCandleReader = PrayerAgendaPlanner.plan(services.filterNot { it.id == "chanukah_candles" }, date, times, at(11))
        for (agenda in listOf(regular, noCandleReader)) {
            assertEquals(listOf("mincha", "grace"), agenda.following.map { it.service.id })
        }
    }
}
