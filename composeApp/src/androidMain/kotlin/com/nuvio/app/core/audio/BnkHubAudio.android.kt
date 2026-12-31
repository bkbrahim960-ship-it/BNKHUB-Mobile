package com.nuvio.app.core.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import com.nuvio.app.NuvioApplication
import com.nuvio.app.R
import java.util.concurrent.atomic.AtomicBoolean

private const val PREFS_NAME = "bnkhub_audio"
private const val STARTUP_SOUND_KEY = "startup_sound_enabled"
private const val UI_SOUNDS_KEY = "ui_sounds_enabled"

private fun audioPrefs() =
    NuvioApplication.appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

private val startupPlayed = AtomicBoolean(false)
private var startupPlayer: MediaPlayer? = null

actual object BnkHubAudio {
    actual fun playStartup() {
        if (!startupSoundEnabled() || !startupPlayed.compareAndSet(false, true)) return
        stopStartup()
        startupPlayer = MediaPlayer.create(NuvioApplication.appContext, R.raw.bnkhub_startup)?.apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            setOnCompletionListener { player ->
                player.release()
                if (startupPlayer === player) startupPlayer = null
            }
            start()
        }
    }

    actual fun stopStartup() {
        startupPlayer?.takeIf { it.isPlaying }?.stop()
        startupPlayer?.release()
        startupPlayer = null
    }

    actual fun playUi(sound: BnkHubUiSound) {
        if (!uiSoundsEnabled()) return
        val resId = when (sound) {
            BnkHubUiSound.CLICK -> R.raw.bnkhub_click
            BnkHubUiSound.SELECT -> R.raw.bnkhub_select
            BnkHubUiSound.CONFIRM -> R.raw.bnkhub_confirm
            BnkHubUiSound.ERROR -> R.raw.bnkhub_error
            BnkHubUiSound.BACK -> R.raw.bnkhub_back
        }
        MediaPlayer.create(NuvioApplication.appContext, resId)?.apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            setOnCompletionListener(MediaPlayer::release)
            start()
        }
    }

    actual fun startupSoundEnabled(): Boolean = audioPrefs().getBoolean(STARTUP_SOUND_KEY, true)

    actual fun setStartupSoundEnabled(enabled: Boolean) {
        audioPrefs().edit().putBoolean(STARTUP_SOUND_KEY, enabled).apply()
    }

    actual fun uiSoundsEnabled(): Boolean = audioPrefs().getBoolean(UI_SOUNDS_KEY, true)

    actual fun setUiSoundsEnabled(enabled: Boolean) {
        audioPrefs().edit().putBoolean(UI_SOUNDS_KEY, enabled).apply()
    }
}
