package com.example.media

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.view.KeyEvent
import androidx.core.content.ContextCompat

/**
 * Handles hardware, Bluetooth, lockscreen, and Samsung Quick Panel media button events
 * (PLAY, PAUSE, PLAY_PAUSE, NEXT, PREVIOUS, STOP), even when the app was cold-launched.
 */
class MediaButtonIntentReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_MEDIA_BUTTON) return
        @Suppress("DEPRECATION")
        val keyEvent = intent.getParcelableExtra<KeyEvent>(Intent.EXTRA_KEY_EVENT) ?: return
        if (keyEvent.action != KeyEvent.ACTION_DOWN) return

        val serviceAction = when (keyEvent.keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY -> AudioPlaybackService.ACTION_PLAY_OR_RESUME
            KeyEvent.KEYCODE_MEDIA_PAUSE -> AudioPlaybackService.ACTION_PAUSE
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_HEADSETHOOK -> AudioPlaybackService.ACTION_TOGGLE
            KeyEvent.KEYCODE_MEDIA_NEXT -> AudioPlaybackService.ACTION_NEXT
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> AudioPlaybackService.ACTION_PREV
            KeyEvent.KEYCODE_MEDIA_STOP -> AudioPlaybackService.ACTION_STOP
            else -> return
        }

        val serviceIntent = Intent(context, AudioPlaybackService::class.java).apply {
            action = serviceAction
        }
        runCatching {
            if (serviceAction == AudioPlaybackService.ACTION_PAUSE ||
                serviceAction == AudioPlaybackService.ACTION_STOP
            ) {
                context.startService(serviceIntent)
            } else {
                ContextCompat.startForegroundService(context, serviceIntent)
            }
        }
    }
}
