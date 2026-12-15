package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.media.AudioPlaybackService
import com.example.ui.FilesViewModel
import com.example.ui.VioletFilesApp

class MainActivity : ComponentActivity() {
    private var openPlayerSignal by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (intent?.getBooleanExtra(AudioPlaybackService.EXTRA_OPEN_AUDIO_PLAYER, false) == true) {
            openPlayerSignal++
        }
        setContent {
            val filesViewModel: FilesViewModel = viewModel()
            VioletFilesApp(
                viewModel = filesViewModel,
                openAudioPlayerSignal = openPlayerSignal
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(AudioPlaybackService.EXTRA_OPEN_AUDIO_PLAYER, false)) {
            openPlayerSignal++
        }
    }
}
