package com.openpiano

import android.content.Context
import androidx.room.Room
import com.openpiano.data.AppDatabase
import com.openpiano.data.SettingsStore
import com.openpiano.importer.ImportPipeline

class AppContainer(context: Context) {
    private val database = Room.databaseBuilder(context, AppDatabase::class.java, "openpiano.db").build()

    val pieceDao = database.pieceDao()
    val sectionDao = database.sectionDao()
    val stepProgressDao = database.stepProgressDao()
    val settingsStore = SettingsStore(context)
    val importPipeline = ImportPipeline(context, pieceDao)
}
