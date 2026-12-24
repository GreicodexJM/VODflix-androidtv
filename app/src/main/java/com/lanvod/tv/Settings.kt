package com.lanvod.tv

import android.content.Context

data class UiSettings(
    val serverUrl: String,
    val preferredAudio: String,
    val username: String,
    val password: String,
)

class SettingsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("lanvod_settings", Context.MODE_PRIVATE)

    fun load(): UiSettings = UiSettings(
        serverUrl = prefs.getString("server_url", ApiClient.DEFAULT_SERVER) ?: ApiClient.DEFAULT_SERVER,
        preferredAudio = prefs.getString("preferred_audio", "latino") ?: "latino",
        username = prefs.getString("username", "familia") ?: "familia",
        password = prefs.getString("password", "") ?: "",
    )

    fun loadAccountToken(): String = prefs.getString("account_token", "") ?: ""

    fun saveAccountToken(token: String) {
        prefs.edit().putString("account_token", token.trim()).apply()
    }

    fun clearAccountSession() {
        prefs.edit().remove("account_token").remove("selected_profile").apply()
    }

    fun loadSelectedProfile(): String = prefs.getString("selected_profile", "") ?: ""

    fun saveSelectedProfile(profile: String) {
        prefs.edit().putString("selected_profile", profile.trim()).apply()
    }

    fun save(serverUrl: String, preferredAudio: String, username: String, password: String): UiSettings {
        var normalized = serverUrl.trim().ifEmpty { ApiClient.DEFAULT_SERVER }
        if (!normalized.startsWith("http://") && !normalized.startsWith("https://")) {
            normalized = "http://$normalized"
        }
        normalized = normalized.trimEnd('/')
        prefs.edit()
            .putString("server_url", normalized)
            .putString("preferred_audio", preferredAudio)
            .putString("username", username.trim())
            .putString("password", password)
            .apply()
        return UiSettings(normalized, preferredAudio, username.trim(), password)
    }

    companion object {
        fun preferredAudioList(key: String): List<String> = when (key) {
            "latino" -> listOf("es-MX")
            "castellano" -> listOf("es-ES")
            "espanol" -> listOf("es-MX", "es-ES")
            else -> emptyList()
        }
    }
}
