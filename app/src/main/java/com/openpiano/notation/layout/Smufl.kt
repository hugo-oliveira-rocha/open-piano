package com.openpiano.notation.layout

import com.openpiano.domain.model.Clef

/** SMuFL (Bravura) code points used by the engraver, written as escapes because they are invisible in editors. */
internal object Smufl {
    const val BRACE = '\uE000' // brace
    const val G_CLEF = '\uE050' // gClef
    const val F_CLEF = '\uE062' // fClef
    private const val G_CLEF_CHANGE = '\uE07A' // gClefChange
    private const val F_CLEF_CHANGE = '\uE07C' // fClefChange
    private const val OTTAVA_ALTA = '\uE511' // ottavaAlta, 8va
    private const val OTTAVA_BASSA = '\uE51C' // ottavaBassaVb, 8vb
    private const val QUINDICESIMA_ALTA = '\uE515' // quindicesimaAlta, 15ma
    private const val QUINDICESIMA_BASSA = '\uE51D' // quindicesimaBassaMb, 15mb
    const val AUGMENTATION_DOT = '\uE1E7' // augmentationDot
    private const val TIME_SIG_0 = '\uE080' // timeSig0
    private const val TUPLET_0 = '\uE880' // tuplet0
    private const val NOTEHEAD_WHOLE = '\uE0A2' // noteheadWhole
    private const val NOTEHEAD_HALF = '\uE0A3' // noteheadHalf
    private const val NOTEHEAD_BLACK = '\uE0A4' // noteheadBlack
    private const val FLAG_8TH_UP = '\uE240' // flag8thUp; down, 16th and 32nd follow in pairs
    private const val ACCIDENTAL_DOUBLE_FLAT = '\uE264' // accidentalDoubleFlat
    private const val ACCIDENTAL_FLAT = '\uE260' // accidentalFlat
    private const val ACCIDENTAL_NATURAL = '\uE261' // accidentalNatural
    private const val ACCIDENTAL_SHARP = '\uE262' // accidentalSharp
    private const val ACCIDENTAL_DOUBLE_SHARP = '\uE263' // accidentalDoubleSharp
    private const val REST_WHOLE = '\uE4E3' // restWhole; half to 32nd follow

    /** [small] is the size of a clef that changes during the piece. */
    fun clef(clef: Clef, small: Boolean): Char = when (clef) {
        Clef.TREBLE -> if (small) G_CLEF_CHANGE else G_CLEF
        Clef.BASS -> if (small) F_CLEF_CHANGE else F_CLEF
    }

    /** Advance width of a small clef, in staff spaces. */
    fun clefChangeWidth(clef: Clef): Float = if (clef == Clef.TREBLE) 1.76f else 1.85f

    fun ottava(octaves: Int): Char = when {
        octaves >= 2 -> QUINDICESIMA_ALTA
        octaves > 0 -> OTTAVA_ALTA
        octaves == -1 -> OTTAVA_BASSA
        else -> QUINDICESIMA_BASSA
    }

    /** Advance width of [ottava], in staff spaces. */
    fun ottavaWidth(octaves: Int): Float = when {
        octaves >= 2 -> 5.26f
        octaves > 0 -> 3.54f
        octaves == -1 -> 3.18f
        else -> 4.92f
    }

    /** How far the ink of [char] reaches right of its origin at full size, rounded up. */
    fun inkWidth(char: Char): Float = when (char) {
        OTTAVA_ALTA, OTTAVA_BASSA, QUINDICESIMA_ALTA, QUINDICESIMA_BASSA -> 5.3f
        else -> 1.7f
    }

    /** How far the ink of [char] reaches above its origin at full size, rounded up; for keeping brackets clear. */
    fun inkAbove(char: Char): Float = when (char) {
        ACCIDENTAL_FLAT, ACCIDENTAL_DOUBLE_FLAT -> 1.76f
        ACCIDENTAL_SHARP, ACCIDENTAL_NATURAL -> 1.4f
        ACCIDENTAL_DOUBLE_SHARP, AUGMENTATION_DOT, NOTEHEAD_WHOLE, NOTEHEAD_HALF, NOTEHEAD_BLACK -> 0.55f
        in TUPLET_0..TUPLET_0 + 9 -> 1.5f
        OTTAVA_ALTA, OTTAVA_BASSA, QUINDICESIMA_ALTA, QUINDICESIMA_BASSA -> 1.85f
        else -> 1.5f // rests, flags and signatures
    }

    fun inkBelow(char: Char): Float = when (char) {
        ACCIDENTAL_FLAT, ACCIDENTAL_DOUBLE_FLAT -> 0.7f
        ACCIDENTAL_SHARP, ACCIDENTAL_NATURAL -> 1.4f
        ACCIDENTAL_DOUBLE_SHARP, AUGMENTATION_DOT, NOTEHEAD_WHOLE, NOTEHEAD_HALF, NOTEHEAD_BLACK -> 0.55f
        in TUPLET_0..TUPLET_0 + 9, OTTAVA_ALTA, OTTAVA_BASSA, QUINDICESIMA_ALTA, QUINDICESIMA_BASSA -> 0.05f
        else -> 1.5f
    }

    fun timeSigDigit(digit: Int): Char = TIME_SIG_0 + digit

    fun tupletDigit(digit: Int): Char = TUPLET_0 + digit

    /** [value]: 0 = whole, 1 = half, anything shorter = black. */
    fun notehead(value: Int): Char = when (value) {
        0 -> NOTEHEAD_WHOLE
        1 -> NOTEHEAD_HALF
        else -> NOTEHEAD_BLACK
    }

    /** [value]: 3 = 8th, 4 = 16th, 5 = 32nd. */
    fun flag(value: Int, stemUp: Boolean): Char = FLAG_8TH_UP + (value - 3) * 2 + if (stemUp) 0 else 1

    fun accidental(alter: Int): Char = when {
        alter <= -2 -> ACCIDENTAL_DOUBLE_FLAT
        alter == -1 -> ACCIDENTAL_FLAT
        alter == 0 -> ACCIDENTAL_NATURAL
        alter == 1 -> ACCIDENTAL_SHARP
        else -> ACCIDENTAL_DOUBLE_SHARP
    }

    /** [value]: 0 = whole .. 5 = 32nd. */
    fun rest(value: Int): Char = REST_WHOLE + value
}
