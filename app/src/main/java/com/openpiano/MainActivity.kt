package com.openpiano

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.openpiano.ui.nav.AppNavHost
import com.openpiano.ui.theme.OpenPianoTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as OpenPianoApp).container
        setContent {
            OpenPianoTheme {
                AppNavHost(container)
            }
        }
    }
}
