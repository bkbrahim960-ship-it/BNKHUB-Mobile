package com.nuvio.app.core.audio

actual object BnkHubAudio {
    actual fun playStartup() = Unit
    actual fun stopStartup() = Unit
    actual fun playUi(sound: BnkHubUiSound) = Unit
    actual fun startupSoundEnabled(): Boolean = true
    actual fun setStartupSoundEnabled(enabled: Boolean) = Unit
    actual fun uiSoundsEnabled(): Boolean = true
    actual fun setUiSoundsEnabled(enabled: Boolean) = Unit
}
