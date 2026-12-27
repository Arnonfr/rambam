package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.siddur.SiddurBand
import com.example.data.siddur.SiddurRepository
import com.example.data.siddur.SiddurService
import com.example.ui.siddur.defaultSectionAnchor
import com.example.ui.siddur.serviceFlow
import com.example.ui.siddur.siddurSections
import com.example.ui.util.HebrewTextNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SiddurNavigationTest {
    @Test fun birkatHamazonUsesThePrintedFoliosAndNavigatesInBothModes() {
        val book = SiddurRepository.load(ApplicationProvider.getApplicationContext())
        val grace = SiddurService.byId("grace")!!
        val pages = book.pages.filter { it.number in grace.firstPage..grace.lastPage }
        assertEquals((88..94).toList(), pages.map { it.number })
        assertTrue(pages.all { it.printed.isNotEmpty() && it.blocks.isNotEmpty() })
        val (flow, sections) = siddurSections(grace, serviceFlow(book, grace))
        assertEquals(grace.defaultSectionAnchor, sections.first().anchor)
        for (section in sections) {
            val page = book.page(section.page)!!
            assertTrue(section.anchor, page.printed.filterIsInstance<SiddurBand>().any { it.anchor == section.anchor })
        }
        assertTrue(HebrewTextNormalizer.stripMarks(flow.last().second.text).contains("בורא פרי הגפן"))
    }

    @Test fun defaultSectionsPointToTheRequestedTextInBothLayouts() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val book = SiddurRepository.load(context)
        val starts = mapOf(
            SiddurService.SHACHARIT to "הודו",
            SiddurService.MINCHA to "אשרי",
            SiddurService.MAARIV to "והוא רחום",
        )
        for ((service, label) in starts) {
            val (flow, sections) = siddurSections(service, serviceFlow(book, service))
            val default = sections.single { it.anchor == service.defaultSectionAnchor }
            assertEquals(label, default.title)
            assertTrue(HebrewTextNormalizer.stripMarks(flow[default.flowIndex].second.text).startsWith(label))
            for (section in sections) {
                val printed = book.page(section.page)!!.printed.filterIsInstance<SiddurBand>()
                assertTrue(section.anchor, printed.any { it.anchor == section.anchor })
            }
            assertTrue(sections.size <= 7)
            if (service == SiddurService.MINCHA) {
                assertEquals(listOf("אשרי", "עמידה", "תחנון"), sections.map { it.title })
            }
        }
    }
}
