package com.openpiano.data

import androidx.room.Entity
import androidx.room.ForeignKey
import com.openpiano.domain.learn.StepRecord
import com.openpiano.domain.model.HandSelection
import com.openpiano.domain.model.LearnStep

@Entity(
    tableName = "step_progress",
    primaryKeys = ["sectionId", "hands", "speedPercent"],
    foreignKeys = [
        ForeignKey(
            entity = SectionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sectionId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class StepProgressEntity(
    val sectionId: Long,
    val hands: HandSelection,
    val speedPercent: Int,
    val bestAccuracy: Float,
    val passed: Boolean,
    val updatedAt: Long,
)

/** The records by section id. */
fun List<StepProgressEntity>.toRecords(): Map<Long, Map<LearnStep, StepRecord>> =
    groupBy { it.sectionId }.mapValues { (_, entities) ->
        entities.associate { LearnStep(it.hands, it.speedPercent) to StepRecord(it.bestAccuracy, it.passed) }
    }
