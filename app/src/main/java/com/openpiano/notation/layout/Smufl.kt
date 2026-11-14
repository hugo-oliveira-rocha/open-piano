package com.openpiano.notation.layout

/** SMuFL (Bravura) code points used by the engraver, written as escapes because they are invisible in editors. */
internal object Smufl {
    const val BRACE = '\uE000' // brace
    const val G_CLEF = '\uE050' // gClef
    const val F_CLEF = '\uE062' // fClef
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
