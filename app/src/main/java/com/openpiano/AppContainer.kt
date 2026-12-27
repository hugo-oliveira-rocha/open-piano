package com.openpiano

import android.content.Context
import androidx.room.Room
import com.openpiano.audio.AudioEngine
import com.openpiano.data.AppDatabase
import com.openpiano.data.MIGRATION_1_2
import com.openpiano.data.MIGRATION_2_3
import com.openpiano.data.SettingsStore
import com.openpiano.importer.ImportPipeline
import com.openpiano.midi.MidiConnectionManager
import com.openpiano.ui.devices.DeviceConnector

class AppContainer(context: Context) {
    private val database = Room.databaseBuilder(context, AppDatabase::class.java, "openpiano.db")
        .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
        .build()

    val pieceDao = database.pieceDao()
    val sectionDao = database.sectionDao()
    val stepProgressDao = database.stepProgressDao()
    val settingsStore = SettingsStore(context)
    val importPipeline = ImportPipeline(context, pieceDao, sectionDao)
    val midiConnectionManager = MidiConnectionManager(context)
    val deviceConnector = DeviceConnector(midiConnectionManager, settingsStore)
    val audioEngine = AudioEngine(context)
}
