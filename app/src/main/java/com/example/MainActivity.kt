package com.example

import android.content.Intent
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Display
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.media.AudioPlaybackController
import com.example.media.AudioPlaybackService
import com.example.ui.FilesViewModel
import com.example.ui.VioletFilesApp

class MainActivity : ComponentActivity() {
    private var openPlayerSignal by mutableIntStateOf(0)
    private var openAudioCategorySignal by mutableIntStateOf(0)
    private var externalViewUri by mutableStateOf<Uri?>(null)
    private var externalViewMime by mutableStateOf<String?>(null)
    private var externalViewSignal by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        applySmoothRefreshRate()
        handleIncomingIntent(intent)
        setContent {
            val filesViewModel: FilesViewModel = viewModel()
            VioletFilesApp(
                viewModel = filesViewModel,
                openAudioPlayerSignal = openPlayerSignal,
                openAudioCategorySignal = openAudioCategorySignal,
                externalViewUri = externalViewUri,
                externalViewMime = externalViewMime,
                externalViewSignal = externalViewSignal
            )
        }
    }

    private fun applySmoothRefreshRate() {
        runCatching {
            val dm = getSystemService(DisplayManager::class.java)
            val activeDisplay = dm?.getDisplay(Display.DEFAULT_DISPLAY) ?: return
            val currentMode = activeDisplay.mode
            val bestMode = activeDisplay.supportedModes
                .filter {
                    it.physicalWidth == currentMode.physicalWidth &&
                        it.physicalHeight == currentMode.physicalHeight &&
                        it.refreshRate <= 120.5f
                }
                .maxByOrNull { it.refreshRate }
                ?: return
            if (bestMode.modeId != currentMode.modeId && bestMode.refreshRate > currentMode.refreshRate) {
                val attrs = window.attributes
                attrs.preferredDisplayModeId = bestMode.modeId
                window.attributes = attrs
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val action = intent.action
        val hasAppMusic = intent.hasCategory(Intent.CATEGORY_APP_MUSIC) ||
            action == "android.intent.action.MUSIC_PLAYER" ||
            action == "android.media.action.MEDIA_PLAY_FROM_SEARCH"

        if (intent.getBooleanExtra(AudioPlaybackService.EXTRA_OPEN_AUDIO_PLAYER, false)) {
            openPlayerSignal++
            return
        }

        if (hasAppMusic) {
            val resumed = AudioPlaybackController.resumeOrPlayLastAudio(applicationContext)
            if (resumed) {
                openPlayerSignal++
            } else {
                openAudioCategorySignal++
            }
            return
        }

        if (action == Intent.ACTION_VIEW && intent.data != null) {
            externalViewUri = intent.data
            externalViewMime = intent.type
            externalViewSignal++
        }
    }
}
