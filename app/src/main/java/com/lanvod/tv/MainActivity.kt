package com.lanvod.tv

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface AppScreen {
    data object Browse : AppScreen
    data class Detail(val titleId: String) : AppScreen
    data class Episode(val detail: TitleDetail, val episode: EpisodeItem) : AppScreen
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

private fun nextEpisode(detail: TitleDetail, episode: EpisodeItem): EpisodeItem? {
    val all = detail.seasons.sortedBy { it.seasonNumber }.flatMap { season ->
        season.episodes.sortedBy { it.episodeNumber }
    }
    val index = all.indexOfFirst { it.id == episode.id }
    if (index < 0 || index >= all.lastIndex) return null
    return all[index + 1]
}

@Composable
fun LanVodApp() {
    val context = LocalContext.current
    val store = remember { SettingsStore(context) }
    var settings by remember { mutableStateOf(store.load()) }
    var accountToken by remember { mutableStateOf(store.loadAccountToken()) }
    var accountName by remember { mutableStateOf("") }
    var accountProfiles by remember { mutableStateOf<List<ProfileSummary>>(emptyList()) }
    var accountLoading by remember { mutableStateOf(false) }
    var accountError by remember { mutableStateOf<Throwable?>(null) }
    var accountReload by remember { mutableStateOf(0) }
    var showPreLoginSettings by remember { mutableStateOf(false) }
    var selectedProfile by remember { mutableStateOf<ProfileSummary?>(null) }
    val accountApi = remember(settings.serverUrl, settings.username, settings.password, accountToken) {
        ApiClient(settings.serverUrl, settings.username, settings.password, "", "", accountToken)
    }
    val api = remember(settings.serverUrl, settings.username, settings.password, selectedProfile?.username, accountToken) {
        ApiClient(
            settings.serverUrl,
            settings.username,
            settings.password,
            selectedProfile?.username ?: "",
            "",
            accountToken,
        )
    }
    val browseState = remember { BrowseUiState() }
    val stack = remember { mutableStateListOf<AppScreen>(AppScreen.Browse) }
    val current = stack.lastOrNull() ?: AppScreen.Browse
    val scope = rememberCoroutineScope()
    var playing by remember { mutableStateOf(false) }
    var playError by remember { mutableStateOf<String?>(null) }
    val connectionError = stringResource(R.string.connection_error)

    LaunchedEffect(api.baseUrl, settings.username, selectedProfile?.username) {
        browseState.reset()
    }

    LaunchedEffect(accountToken, accountReload, settings.serverUrl) {
        if (accountToken.isBlank()) {
            accountLoading = false
            accountError = null
            return@LaunchedEffect
        }
        accountLoading = true
        accountError = null
        try {
            val me = withContext(Dispatchers.IO) { accountApi.getAccountMe() }
            accountName = me.name
            accountProfiles = me.profiles
        } catch (t: Throwable) {
            if (t is ApiException && t.statusCode == 401) {
                store.clearAccountSession()
                accountToken = ""
                selectedProfile = null
                accountProfiles = emptyList()
            } else {
                accountError = t
            }
        } finally {
            accountLoading = false
        }
    }

    fun pop() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }

    fun launchPlay(
        detail: TitleDetail,
        episode: EpisodeItem?,
        releaseId: String?,
        prefer: PlayRelease? = null,
    ) {
        if (playing) return
        playing = true
        playError = null
        scope.launch {
            try {
                val preferred = SettingsStore.preferredAudioList(settings.preferredAudio)
                val play = withContext(Dispatchers.IO) {
                    api.play(
                        titleId = detail.id,
                        releaseId = releaseId,
                        episodeId = episode?.id,
                        preferredAudio = preferred,
                        client = "android",
                        preferProvider = prefer?.provider,
                        preferQuality = prefer?.quality,
                        preferAudioLanguage = prefer?.audio?.language,
                    )
                }
                if (stack.lastOrNull() is AppScreen.Releases) stack.removeAt(stack.lastIndex)
                stack.add(AppScreen.Playback(play, detail, episode))
            } catch (t: Throwable) {
                playError = errorText(t, connectionError)
            } finally {
                playing = false
            }
        }
    }

    fun playContinue(item: CatalogItem) {
        if (playing) return
        playing = true
        playError = null
        scope.launch {
            try {
                val detail = withContext(Dispatchers.IO) { api.getTitle(item.id) }
                val ep = item.episode?.let { target ->
                    detail.seasons.flatMap { it.episodes }.firstOrNull { it.id == target.id }
                }
                val preferred = SettingsStore.preferredAudioList(settings.preferredAudio)
                val play = withContext(Dispatchers.IO) {
                    api.play(detail.id, null, ep?.id, preferred, "android")
                }
                stack.add(AppScreen.Playback(play, detail, ep))
            } catch (t: Throwable) {
                playError = errorText(t, connectionError)
                stack.add(AppScreen.Detail(item.id))
            } finally {
                playing = false
            }
        }
    }

    fun playNextEpisode(detail: TitleDetail, next: EpisodeItem, previous: PlayResponse) {
        if (playing) return
        playing = true
        playError = null
        scope.launch {
            try {
                val preferred = SettingsStore.preferredAudioList(settings.preferredAudio)
                val play = withContext(Dispatchers.IO) {
                    api.play(
                        titleId = detail.id,
                        releaseId = null,
                        episodeId = next.id,
                        preferredAudio = preferred,
                        client = "android",
                        preferProvider = previous.release.provider,
                        preferQuality = previous.release.quality,
                        preferAudioLanguage = previous.release.audio.language,
                    )
                }
                stack.add(AppScreen.Playback(play, detail, next))
            } catch (t: Throwable) {
                playError = errorText(t, connectionError)
                stack.add(AppScreen.Episode(detail, next))
            } finally {
                playing = false
            }
        }
    }

    BackHandler(enabled = stack.size > 1 && current !is AppScreen.Playback) {
        pop()
    }

    Box(Modifier.fillMaxSize().background(AppBg)) {
        if (accountToken.isBlank()) {
            if (showPreLoginSettings) {
                SettingsScreen(
                    initial = settings,
                    onBack = { showPreLoginSettings = false },
                    onSave = { url, audio, username, password ->
                        val previousUrl = settings.serverUrl
                        settings = store.save(url, audio, username, password)
                        if (settings.serverUrl != previousUrl) store.clearAccountSession()
                        accountToken = store.loadAccountToken()
                        showPreLoginSettings = false
                    },
                )
            } else {
                QrLoginScreen(
                    api = accountApi,
                    onApproved = { status ->
                        val token = status.sessionToken ?: return@QrLoginScreen
                        store.saveAccountToken(token)
                        accountToken = token
                        accountName = status.accountName
                        accountProfiles = status.profiles
                        selectedProfile = null
                        accountError = null
                        stack.clear()
                        stack.add(AppScreen.Browse)
                        browseState.reset()
                    },
                    onSettings = { showPreLoginSettings = true },
                )
            }
        } else if (accountLoading) {
            LoadingPane(stringResource(R.string.loading_catalog))
        } else if (accountError != null) {
            ErrorPane(errorText(accountError, connectionError), onRetry = { accountReload += 1 })
        } else if (selectedProfile == null) {
            AccountProfilePickerScreen(
                accountName = accountName,
                profiles = accountProfiles,
                onSelected = { profile ->
                    store.saveSelectedProfile(profile.username)
                    selectedProfile = profile
                    stack.clear()
                    stack.add(AppScreen.Browse)
                    browseState.reset()
                },
                onChangeAccount = {
                    store.clearAccountSession()
                    accountToken = ""
                    accountName = ""
                    accountProfiles = emptyList()
                    accountError = null
                    selectedProfile = null
                    stack.clear()
                    stack.add(AppScreen.Browse)
                },
            )
        } else when (current) {
            AppScreen.Browse -> BrowseScreen(
                api = api,
                state = browseState,
                profileName = selectedProfile?.username ?: "",
                onOpenTitle = { item -> stack.add(AppScreen.Detail(item.id)) },
                onPlayContinue = { item -> playContinue(item) },
                onSettings = { stack.add(AppScreen.Settings) },
                onProfiles = {
                    selectedProfile = null
                    stack.clear()
                    stack.add(AppScreen.Browse)
                    browseState.reset()
                },
            )

            is AppScreen.Detail -> DetailScreen(
                api = api,
                titleId = current.titleId,
                playing = playing,
                playError = playError,
                onBack = { pop() },
                onPlay = { detail, episode -> launchPlay(detail, episode, null) },
                onSources = { detail, episode -> stack.add(AppScreen.Releases(detail, episode)) },
                onEpisode = { detail, episode -> stack.add(AppScreen.Episode(detail, episode)) },
            )

            is AppScreen.Episode -> EpisodeScreen(
                api = api,
                detail = current.detail,
                episode = current.episode,
                playing = playing,
                playError = playError,
                onBack = { pop() },
                onPlay = { detail, episode -> launchPlay(detail, episode, null) },
                onSources = { detail, episode -> stack.add(AppScreen.Releases(detail, episode)) },
            )

            is AppScreen.Releases -> ReleasesScreen(
                api = api,
                detail = current.detail,
                episode = current.episode,
                settings = settings,
                playing = playing,
                playError = playError,
                onBack = { pop() },
                onPlayRelease = { releaseId -> launchPlay(current.detail, current.episode, releaseId) },
            )

            is AppScreen.Playback -> PlaybackScreen(
                api = api,
                play = current.play,
                detail = current.detail,
                episode = current.episode,
                onBack = {
                    if (stack.lastOrNull() is AppScreen.Playback) {
                        stack.removeAt(stack.lastIndex)
                    }
                },
                onEnded = {
                    val next = current.episode?.let { nextEpisode(current.detail, it) }
                    if (stack.lastOrNull() is AppScreen.Playback) {
                        stack.removeAt(stack.lastIndex)
                    }
                    if (next != null) {
                        playNextEpisode(current.detail, next, current.play)
                    }
                },
            )

            AppScreen.Settings -> SettingsScreen(
                initial = settings,
                onBack = { pop() },
                onSave = { url, audio, username, password ->
                    val previousUrl = settings.serverUrl
                    settings = store.save(url, audio, username, password)
                    if (settings.serverUrl != previousUrl) {
                        store.clearAccountSession()
                        accountToken = ""
                        selectedProfile = null
                    }
                    browseState.reset()
                    pop()
                },
            )
        }

        if (playing && selectedProfile != null) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color(0xCC0B1018)),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    LoadingRing()
                    Spacer(Modifier.height(16.dp))
                    Text(stringResource(R.string.loading_play), color = AppText, fontSize = 18.sp)
                }
            }
        }
    }
}
