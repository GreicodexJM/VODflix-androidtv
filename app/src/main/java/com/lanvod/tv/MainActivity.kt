package com.lanvod.tv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext

sealed interface AppScreen {
    data object Browse : AppScreen
    data class Detail(val titleId: String) : AppScreen
    data class Releases(val detail: TitleDetail, val episode: EpisodeItem?) : AppScreen
    data class Playback(val play: PlayResponse, val detail: TitleDetail, val episode: EpisodeItem?) : AppScreen
    data object Settings : AppScreen
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            LanVodTheme {
                LanVodApp()
            }
        }
    }
}

@Composable
fun LanVodApp() {
    val context = LocalContext.current
    val store = remember { SettingsStore(context) }
    var settings by remember { mutableStateOf(store.load()) }
    val api = remember(settings.serverUrl, settings.username, settings.password) {
        ApiClient(settings.serverUrl, settings.username, settings.password)
    }
    val stack = remember { mutableStateListOf<AppScreen>(AppScreen.Browse) }
    val current = stack.lastOrNull() ?: AppScreen.Browse

    fun pop() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }

    BackHandler(enabled = stack.size > 1 && current !is AppScreen.Playback) {
        pop()
    }

    Box(Modifier.fillMaxSize().background(AppBg)) {
        when (current) {
            AppScreen.Browse -> BrowseScreen(
                api = api,
                settings = settings,
                onOpenTitle = { item -> stack.add(AppScreen.Detail(item.id)) },
                onSettings = { stack.add(AppScreen.Settings) },
            )

            is AppScreen.Detail -> DetailScreen(
                api = api,
                titleId = current.titleId,
                onBack = { pop() },
                onChoose = { detail, episode -> stack.add(AppScreen.Releases(detail, episode)) },
            )

            is AppScreen.Releases -> ReleasesScreen(
                api = api,
                detail = current.detail,
                episode = current.episode,
                settings = settings,
                onBack = { pop() },
                onPlay = { play -> stack.add(AppScreen.Playback(play, current.detail, current.episode)) },
            )

            is AppScreen.Playback -> PlaybackScreen(
                api = api,
                play = current.play,
                detail = current.detail,
                episode = current.episode,
                onBack = {
                    if (stack.lastOrNull() is AppScreen.Playback) {
                        stack.removeAt(stack.lastIndex)
                        if (stack.lastOrNull() is AppScreen.Releases) stack.removeAt(stack.lastIndex)
                    }
                },
            )

            AppScreen.Settings -> SettingsScreen(
                initial = settings,
                onBack = { pop() },
                onSave = { url, audio, username, password ->
                    settings = store.save(url, audio, username, password)
                    pop()
                },
            )
        }
    }
}
