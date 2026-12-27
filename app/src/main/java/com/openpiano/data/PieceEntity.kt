package com.openpiano.data

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class PieceFormat { MUSICXML, MIDI }

@Entity(tableName = "pieces")
data class PieceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val format: PieceFormat,
    /** Absolute path of the copied source file in app storage. */
    val filePath: String,
    val baseBpm: Double,
    val userBpm: Double,
    val backingTrackPath: String? = null,
    val backingOffsetMs: Long = 0,
    val iconPath: String? = null,
    /** The MIDI imported next to a MusicXML; null when [filePath] is the only score file. */
    val midiPath: String? = null,
    val createdAt: Long,
)
