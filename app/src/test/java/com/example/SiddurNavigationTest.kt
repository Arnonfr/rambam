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
