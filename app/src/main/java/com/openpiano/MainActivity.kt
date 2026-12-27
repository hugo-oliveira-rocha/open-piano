package com.openpiano

import android.animation.ValueAnimator
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.openpiano.ui.intro.IntroAnimation
import com.openpiano.ui.nav.AppNavHost
import com.openpiano.ui.theme.OpenPianoTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as OpenPianoApp).container
        setContent {
            OpenPianoTheme {
                // Plays once per launch, not on rotation, and never when the user has turned animations off.
                var showIntro by rememberSaveable { mutableStateOf(ValueAnimator.areAnimatorsEnabled()) }
                Box {
                    AppNavHost(container)
                    AnimatedVisibility(showIntro, enter = EnterTransition.None, exit = fadeOut(tween(300))) {
                        IntroAnimation(onFinished = { showIntro = false })
                    }
                }
            }
        }
    }
}
