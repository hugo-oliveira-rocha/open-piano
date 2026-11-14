package com.openpiano.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface PieceDao {
    @Insert
    suspend fun insert(piece: PieceEntity): Long

    @Update
    suspend fun update(piece: PieceEntity)

    @Delete
    suspend fun delete(piece: PieceEntity)

    @Query("SELECT * FROM pieces ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<PieceEntity>>

    @Query("SELECT * FROM pieces WHERE id = :id")
    suspend fun getById(id: Long): PieceEntity?
}

@Dao
interface SectionDao {
    @Insert
    suspend fun insertAll(sections: List<SectionEntity>)

    @Upsert
    suspend fun upsert(section: SectionEntity)

    @Delete
    suspend fun delete(section: SectionEntity)

    @Query("SELECT * FROM sections WHERE pieceId = :pieceId ORDER BY orderIndex")
    fun observeSections(pieceId: Long): Flow<List<SectionEntity>>

    @Query("SELECT * FROM sections WHERE pieceId = :pieceId ORDER BY orderIndex")
    suspend fun getSections(pieceId: Long): List<SectionEntity>

    @Query("DELETE FROM sections WHERE pieceId = :pieceId AND kind != 'CUSTOM'")
    suspend fun deleteAutomatic(pieceId: Long)

    @Query("UPDATE sections SET targetBpm = :targetBpm WHERE id = :id")
    suspend fun updateTargetBpm(id: Long, targetBpm: Double)
}

@Dao
interface StepProgressDao {
    @Query(
        "SELECT step_progress.* FROM step_progress " +
            "INNER JOIN sections ON sections.id = step_progress.sectionId " +
            "WHERE sections.pieceId = :pieceId",
    )
    fun observeProgress(pieceId: Long): Flow<List<StepProgressEntity>>

    @Upsert
    suspend fun upsert(progress: StepProgressEntity)

    @Query("DELETE FROM step_progress WHERE sectionId = :sectionId")
    suspend fun deleteForSection(sectionId: Long)
}
