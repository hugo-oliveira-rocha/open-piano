package com.openpiano.data

import androidx.room.Entity
import androidx.room.ForeignKey
import com.openpiano.domain.model.HandSelection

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
