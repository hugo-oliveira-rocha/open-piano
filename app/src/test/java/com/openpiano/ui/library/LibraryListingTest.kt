package com.openpiano.ui.library

import com.openpiano.data.PieceEntity
import com.openpiano.data.PieceFormat
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryListingTest {
    private fun piece(title: String, createdAt: Long) = PieceEntity(
        title = title,
        format = PieceFormat.MIDI,
        filePath = "",
        baseBpm = 120.0,
        userBpm = 120.0,
        createdAt = createdAt,
    )

    private val pieces = listOf(piece("Waltz", 2), piece("etude", 3), piece("Aria", 1))

    @Test
    fun newest_ordersByCreationTimeDescending() {
        assertEquals(listOf("etude", "Waltz", "Aria"), pieces.filterAndSort("", LibrarySort.Newest).map { it.title })
    }

    @Test
    fun titleAZ_ignoresCase() {
        assertEquals(listOf("Aria", "etude", "Waltz"), pieces.filterAndSort("", LibrarySort.TitleAZ).map { it.title })
    }

    @Test
    fun query_matchesTitleSubstringIgnoringCaseAndPadding() {
        assertEquals(listOf("Waltz"), pieces.filterAndSort("  ALT ", LibrarySort.Newest).map { it.title })
    }

    @Test
    fun query_withoutMatch_isEmpty() {
        assertEquals(emptyList<PieceEntity>(), pieces.filterAndSort("zzz", LibrarySort.Newest))
    }

    @Test
    fun suggestedName_dropsExtension() {
        assertEquals("Moonlight Sonata", suggestedImportName("Moonlight Sonata.mid"))
    }

    @Test
    fun suggestedName_dropsOnlyLastExtension() {
        assertEquals("a.b", suggestedImportName("a.b.musicxml"))
    }

    @Test
    fun suggestedName_withoutExtension_keepsName() {
        assertEquals("Prelude", suggestedImportName("Prelude"))
    }

    @Test
    fun suggestedName_nullOrBlank_isEmpty() {
        assertEquals("", suggestedImportName(null))
        assertEquals("", suggestedImportName("  .mid"))
    }
}
