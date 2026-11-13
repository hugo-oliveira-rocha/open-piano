package com.openpiano.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.openpiano.domain.model.HandSelection
import com.openpiano.domain.model.Section
import com.openpiano.domain.model.SectionKind

@Entity(
    tableName = "sections",
    foreignKeys = [
        ForeignKey(
            entity = PieceEntity::class,
            parentColumns = ["id"],
            childColumns = ["pieceId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("pieceId")],
)
data class SectionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val pieceId: Long,
    val label: String,
    val kind: SectionKind,
    val startMeasure: Int,
    val endMeasure: Int,
    val hands: HandSelection,
    val targetBpm: Double,
    val orderIndex: Int,
) {
    fun toDomain() = Section(
        id = id,
        pieceId = pieceId,
        label = label,
        kind = kind,
        startMeasure = startMeasure,
        endMeasure = endMeasure,
        hands = hands,
        targetBpm = targetBpm,
        orderIndex = orderIndex,
    )
}

fun Section.toEntity() = SectionEntity(
    id = id,
    pieceId = pieceId,
    label = label,
    kind = kind,
    startMeasure = startMeasure,
    endMeasure = endMeasure,
    hands = hands,
    targetBpm = targetBpm,
    orderIndex = orderIndex,
)
