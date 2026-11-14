package com.openpiano.domain.learn

import com.openpiano.domain.model.HandSelection
import com.openpiano.domain.model.Section
import com.openpiano.domain.model.SectionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val PIECE_ID = 7L
private const val MEASURES = 16
private const val BPM = 96.0

private fun saved(
    range: IntRange = 4..7,
    label: String = "Left hand run",
    hands: HandSelection = HandSelection.LEFT,
    orderIndex: Int = 9,
) = Section(5, PIECE_ID, label, SectionKind.CUSTOM, range.first, range.last, hands, 72.0, orderIndex)

class SectionEditorSelectionTest {
    @Test
    fun whenPieceIsLongEnough_thenDefaultSelectionIsTheFirstFourMeasures() {
        assertEquals(0..3, SectionEditor.defaultRange(MEASURES))
    }

    @Test
    fun whenPieceIsShorterThanTheDefault_thenDefaultSelectionIsTheWholePiece() {
        assertEquals(0..1, SectionEditor.defaultRange(2))
    }

    @Test
    fun whenRangeIsInsideThePiece_thenClampKeepsIt() {
        assertEquals(2..5, SectionEditor.clamp(2..5, MEASURES))
    }

    @Test
    fun whenRangeIsOutsideThePiece_thenClampPullsItInside() {
        assertEquals(0..3, SectionEditor.clamp(-4..3, MEASURES))
        assertEquals(14..15, SectionEditor.clamp(14..20, MEASURES))
        assertEquals(15..15, SectionEditor.clamp(18..20, MEASURES))
    }

    @Test
    fun whenRangeIsReversed_thenClampCollapsesItToItsStart() {
        assertEquals(6..6, SectionEditor.clamp(6..2, MEASURES))
    }

    @Test
    fun whenMeasureIsTapped_thenSelectionStartsThereWithTheSameLength() {
        assertEquals(8..10, SectionEditor.moveSelection(2..4, 8, MEASURES))
    }

    @Test
    fun whenMeasureNearTheEndIsTapped_thenSelectionIsCutOffAtThePieceEnd() {
        assertEquals(14..15, SectionEditor.moveSelection(2..5, 14, MEASURES))
    }

    @Test
    fun whenSectionsExist_thenNextOrderIndexFollowsTheHighest() {
        val sections = listOf(saved(orderIndex = 3), saved(orderIndex = 11), saved(orderIndex = 0))

        assertEquals(12, SectionEditor.nextOrderIndex(sections))
    }

    @Test
    fun whenThereAreNoSections_thenNextOrderIndexIsZero() {
        assertEquals(0, SectionEditor.nextOrderIndex(emptyList()))
    }
}

class SectionDraftTest {
    private val new = SectionDraft.forNew(2..4, BPM)

    @Test
    fun whenDraftIsNew_thenItDefaultsToBothHandsAtTheGivenTempoWithTheBarsLabel() {
        assertEquals("Bars 3–5", new.label)
        assertEquals(HandSelection.BOTH, new.hands)
        assertEquals(BPM, new.targetBpm, 0.0)
    }

    @Test
    fun whenSelectionIsOneMeasure_thenDefaultLabelNamesTheBar() {
        assertEquals("Bar 3", SectionDraft.forNew(2..2, BPM).label)
    }

    @Test
    fun whenRangeChangesAndLabelIsUntouched_thenLabelFollowsTheRange() {
        assertEquals("Bars 6–7", new.withRange(5..6).label)
    }

    @Test
    fun whenLabelWasEdited_thenRangeChangesLeaveItAlone() {
        assertEquals("Intro", new.withLabel("Intro").withRange(5..6).label)
    }

    @Test
    fun whenSavedLabelIsNotTheDefault_thenEditingKeepsItWhenTheRangeChanges() {
        assertEquals("Left hand run", SectionDraft.forEditing(saved()).withRange(5..6).label)
    }

    @Test
    fun whenSavedLabelIsTheDefault_thenEditingLetsItFollowTheRange() {
        assertEquals("Bars 6–7", SectionDraft.forEditing(saved(label = "Bars 5–8")).withRange(5..6).label)
    }

    @Test
    fun whenLabelIsBlank_thenDraftIsInvalid() {
        assertFalse(new.withLabel("   ").isValid(MEASURES))
        assertNull(new.withLabel("").toSection(PIECE_ID, MEASURES, 0))
    }

    @Test
    fun whenRangeIsReversed_thenDraftIsInvalid() {
        assertFalse(new.withRange(5..2).isValid(MEASURES))
    }

    @Test
    fun whenRangeLeavesThePiece_thenDraftIsInvalid() {
        assertFalse(new.withRange(-1..2).isValid(MEASURES))
        assertFalse(new.withRange(14..16).isValid(MEASURES))
        assertTrue(new.withRange(14..15).isValid(MEASURES))
    }

    @Test
    fun whenDraftIsNew_thenSectionIsCustomWithoutIdAtTheNextOrderIndex() {
        val section = new.withLabel("  Intro ").copy(hands = HandSelection.RIGHT, targetBpm = 60.0)
            .toSection(PIECE_ID, MEASURES, nextOrderIndex = 12)

        assertEquals(
            Section(0, PIECE_ID, "Intro", SectionKind.CUSTOM, 2, 4, HandSelection.RIGHT, 60.0, 12),
            section,
        )
    }

    @Test
    fun whenDraftEditsASection_thenIdAndOrderIndexAreKept() {
        val section = SectionDraft.forEditing(saved()).withRange(5..8).toSection(PIECE_ID, MEASURES, nextOrderIndex = 12)

        assertEquals(5L, section?.id)
        assertEquals(9, section?.orderIndex)
        assertEquals(5, section?.startMeasure)
        assertEquals(8, section?.endMeasure)
    }

    @Test
    fun whenNothingChanged_thenEditKeepsProgress() {
        assertFalse(SectionDraft.forEditing(saved()).resetsProgress)
    }

    @Test
    fun whenOnlyLabelOrTempoChange_thenEditKeepsProgress() {
        val edit = SectionDraft.forEditing(saved())

        assertFalse(edit.withLabel("Renamed").resetsProgress)
        assertFalse(edit.copy(targetBpm = 100.0).resetsProgress)
    }

    @Test
    fun whenMeasuresChange_thenEditResetsProgress() {
        val edit = SectionDraft.forEditing(saved())

        assertTrue(edit.withRange(4..8).resetsProgress)
        assertTrue(edit.withRange(3..7).resetsProgress)
    }

    @Test
    fun whenHandsChange_thenEditResetsProgress() {
        assertTrue(SectionDraft.forEditing(saved()).copy(hands = HandSelection.BOTH).resetsProgress)
    }

    @Test
    fun whenDraftIsNew_thenThereIsNoProgressToReset() {
        assertFalse(new.withRange(0..9).resetsProgress)
    }
}
