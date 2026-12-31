package com.nuvio.app.core.audio

enum class BnkHubUiSound { CLICK, SELECT, CONFIRM, ERROR, BACK }

expect object BnkHubAudio {
    fun playStartup()
    fun stopStartup()
    fun playUi(sound: BnkHubUiSound)
    fun startupSoundEnabled(): Boolean
    fun setStartupSoundEnabled(enabled: Boolean)
    fun uiSoundsEnabled(): Boolean
    fun setUiSoundsEnabled(enabled: Boolean)
}
