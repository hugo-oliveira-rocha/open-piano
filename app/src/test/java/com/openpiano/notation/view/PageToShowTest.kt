package com.openpiano.notation.view

import com.openpiano.domain.model.PPQ
import com.openpiano.notation.layout.Step
import com.openpiano.notation.layout.engraveWrapped
import com.openpiano.notation.layout.note
import com.openpiano.notation.layout.scoreOf
import org.junit.Assert.assertEquals
import org.junit.Test

class PageToShowTest {
    // Twelve measures wrapped into several systems, one system per page.
    private val score = scoreOf(List(12) { note(Step.C, 5, it * PPQ * 4) }, measureCount = 12)
    private val engraved = engraveWrapped(score, 60f)
    private val pages = engraved.systems.indices.map { it..it }

    private fun page(measure: Int, turnAhead: Boolean) =
        pageToShow(score, engraved, pages, measure * PPQ * 4.0 + 10, turnAhead)

    @Test
    fun showsThePageOfTheCursorWhenNotTurningAhead() {
        for (measure in 0 until 12) {
            assertEquals(engraved.systemIndexForMeasure(measure), page(measure, turnAhead = false))
        }
    }

    @Test
    fun turnsAheadOnlyInTheLastMeasureOfAPage() {
        val lastOfFirstPage = engraved.systems.first().endMeasure - 1

        assertEquals(0, page(lastOfFirstPage - 1, turnAhead = true))
        assertEquals(1, page(lastOfFirstPage, turnAhead = true))
    }

    @Test
    fun neverTurnsPastTheLastPage() {
        assertEquals(pages.lastIndex, page(11, turnAhead = true))
    }
}
