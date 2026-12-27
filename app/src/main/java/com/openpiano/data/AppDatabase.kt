package com.openpiano.data

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.openpiano.domain.model.HandSelection
import com.openpiano.domain.model.SectionKind

@Database(
    entities = [PieceEntity::class, SectionEntity::class, StepProgressEntity::class],
    version = 3,
    exportSchema = true,
)
@TypeConverters(EnumConverters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun pieceDao(): PieceDao
    abstract fun sectionDao(): SectionDao
    abstract fun stepProgressDao(): StepProgressDao
}

internal val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE pieces ADD COLUMN iconPath TEXT")
    }
}

internal val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE pieces ADD COLUMN midiPath TEXT")
    }
}

internal class EnumConverters {
    @TypeConverter
    fun pieceFormatToString(value: PieceFormat): String = value.name

    @TypeConverter
    fun stringToPieceFormat(value: String): PieceFormat = PieceFormat.valueOf(value)

    @TypeConverter
    fun sectionKindToString(value: SectionKind): String = value.name

    @TypeConverter
    fun stringToSectionKind(value: String): SectionKind = SectionKind.valueOf(value)

    @TypeConverter
    fun handSelectionToString(value: HandSelection): String = value.name

    @TypeConverter
    fun stringToHandSelection(value: String): HandSelection = HandSelection.valueOf(value)
}
