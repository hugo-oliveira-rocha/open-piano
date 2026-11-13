package com.openpiano

import android.app.Application

class OpenPianoApp : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}
