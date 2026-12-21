@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.lanvod.tv

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed as lazyItemsIndexed
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

fun errorText(error: Throwable?, fallback: String): String {
    return when (error) {
        is ApiException -> error.message ?: fallback
        null -> fallback
        else -> fallback
    }
}

@Composable
fun LoadingRing(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(36.dp)
            .border(4.dp, AppAmber, CircleShape),
    )
}

@Composable
fun TvActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    enabled: Boolean = true,
) {
    val container = if (primary) AppAmber else AppPanel
    val content = if (primary) Color(0xFF101826) else AppText
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        colors = ButtonDefaults.colors(
            containerColor = container,
            contentColor = content,
            focusedContainerColor = if (primary) Color(0xFFFFD36B) else AppPanelFocused,
            focusedContentColor = if (primary) Color(0xFF101826) else AppText,
            pressedContainerColor = if (primary) Color(0xFFE0A532) else AppPanelFocused,
            pressedContentColor = if (primary) Color(0xFF101826) else AppText,
            disabledContainerColor = AppPanel,
            disabledContentColor = AppMuted,
        ),
    ) {
        Text(text = text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
fun BackButton(onBack: () -> Unit) {
    TvActionButton(text = "‹ " + stringResource(R.string.back), onClick = onBack, primary = false)
}

@Composable
fun PosterImage(
    path: String?,
    api: ApiClient,
    title: String,
    modifier: Modifier = Modifier,
) {
    val image = rememberServerImage(path, api)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(AppPanel),
        contentAlignment = Alignment.Center,
    ) {
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                text = title.take(1).uppercase(Locale.getDefault()),
                color = AppMuted,
                fontSize = 34.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
fun LoadingPane(message: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        LoadingRing()
        Spacer(Modifier.height(18.dp))
        Text(message, color = AppText, fontSize = 18.sp)
    }
}

@Composable
fun ErrorPane(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(message, color = AppDanger, fontSize = 18.sp)
        Spacer(Modifier.height(16.dp))
        TvActionButton(text = stringResource(R.string.retry), onClick = onRetry)
    }
}

// ---------------------------------------------------------------------------
// Catálogo
// ---------------------------------------------------------------------------

@Composable
fun BrowseScreen(
    api: ApiClient,
    settings: UiSettings,
    onOpenTitle: (CatalogItem) -> Unit,
    onSettings: () -> Unit,
) {
    var committedQuery by remember { mutableStateOf("") }
    var queryInput by remember { mutableStateOf("") }
    var typeFilter by remember { mutableStateOf<String?>(null) }
    var items by remember { mutableStateOf<List<CatalogItem>>(emptyList()) }
    var page by remember { mutableIntStateOf(0) }
    var totalPages by remember { mutableIntStateOf(0) }
    var totalResults by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Throwable?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var focusRequested by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val firstCardFocus = remember { FocusRequester() }
    val connectionError = stringResource(R.string.connection_error)

    LaunchedEffect(api, committedQuery, typeFilter, reloadKey) {
        loading = true
        error = null
        focusRequested = false
        try {
            val result = withContext(Dispatchers.IO) { api.getCatalog(committedQuery, typeFilter, 1) }
            items = result.results
            page = result.page
            totalPages = result.totalPages
            totalResults = result.totalResults
        } catch (t: Throwable) {
            error = t
            items = emptyList()
        } finally {
            loading = false
        }
    }

    LaunchedEffect(items, loading) {
        if (!loading && items.isNotEmpty() && !focusRequested) {
            delay(150)
            focusRequested = true
            runCatching { firstCardFocus.requestFocus() }
        }
    }

    fun applySearch() {
        committedQuery = queryInput.trim()
        reloadKey += 1
    }

    Column(Modifier.fillMaxSize().background(AppBg).padding(top = 22.dp)) {
        Column(Modifier.padding(horizontal = 28.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.browse_title), color = AppText, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.browse_subtitle), color = AppMuted, fontSize = 14.sp)
                }
                TvActionButton(text = stringResource(R.string.settings_action), onClick = onSettings, primary = false)
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .width(330.dp)
                        .height(50.dp)
                        .background(AppPanel, RoundedCornerShape(10.dp))
                        .border(1.dp, AppPanelFocused, RoundedCornerShape(10.dp))
                        .padding(horizontal = 14.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (queryInput.isEmpty()) {
                        Text(stringResource(R.string.search_hint), color = AppMuted, fontSize = 15.sp)
                    }
                    BasicTextField(
                        value = queryInput,
                        onValueChange = { queryInput = it },
                        singleLine = true,
                        textStyle = TextStyle(color = AppText, fontSize = 16.sp),
                        cursorBrush = SolidColor(AppAmber),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { applySearch() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.width(10.dp))
                TvActionButton(text = stringResource(R.string.search_action), onClick = { applySearch() })
                Spacer(Modifier.width(14.dp))
                FilterChip(stringResource(R.string.filter_all), typeFilter == null) {
                    typeFilter = null
                    reloadKey += 1
                }
                Spacer(Modifier.width(8.dp))
                FilterChip(stringResource(R.string.filter_movies), typeFilter == "movie") {
                    typeFilter = "movie"
                    reloadKey += 1
                }
                Spacer(Modifier.width(8.dp))
                FilterChip(stringResource(R.string.filter_series), typeFilter == "series") {
                    typeFilter = "series"
                    reloadKey += 1
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (committedQuery.isBlank()) "${totalResults} títulos" else "Resultados para «${committedQuery}»: $totalResults",
                color = AppMuted,
                fontSize = 13.sp,
            )
        }
        Spacer(Modifier.height(10.dp))

        when {
            loading -> LoadingPane(stringResource(R.string.loading_catalog))
            error != null -> ErrorPane(errorText(error, connectionError), onRetry = { reloadKey += 1 })
            items.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.empty_catalog), color = AppMuted, fontSize = 20.sp)
            }
            else -> LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 150.dp),
                contentPadding = PaddingValues(start = 28.dp, end = 28.dp, bottom = 28.dp, top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
                    CatalogCard(
                        item = item,
                        api = api,
                        onClick = { onOpenTitle(item) },
                        modifier = if (index == 0) Modifier.focusRequester(firstCardFocus) else Modifier,
                    )
                }
                if (page < totalPages) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                            TvActionButton(
                                text = if (loadingMore) "Cargando…" else stringResource(R.string.load_more),
                                onClick = {
                                    if (loadingMore) return@TvActionButton
                                    loadingMore = true
                                    scope.launch {
                                        try {
                                            val result = withContext(Dispatchers.IO) {
                                                api.getCatalog(committedQuery, typeFilter, page + 1)
                                            }
                                            val known = items.map { it.id }.toSet()
                                            items = items + result.results.filter { it.id !in known }
                                            page = result.page
                                            totalPages = result.totalPages
                                        } catch (t: Throwable) {
                                            error = t
                                        } finally {
                                            loadingMore = false
                                        }
                                    }
                                },
                                primary = false,
                                enabled = !loadingMore,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterChip(label: String, selected: Boolean, onClick: () -> Unit) {
    TvActionButton(text = label, onClick = onClick, primary = selected)
}

@Composable
private fun CatalogCard(
    item: CatalogItem,
    api: ApiClient,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Column(
        modifier = modifier
            .width(152.dp)
            .graphicsLayer {
                val scale = if (focused) 1.06f else 1f
                scaleX = scale
                scaleY = scale
            }
            .border(
                width = if (focused) 3.dp else 1.dp,
                color = if (focused) AppAmber else Color.Transparent,
                shape = RoundedCornerShape(12.dp),
            )
            .clip(RoundedCornerShape(12.dp))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(6.dp),
    ) {
        PosterImage(item.posterUrl, api, item.title, Modifier.fillMaxWidth().height(222.dp))
        Spacer(Modifier.height(6.dp))
        Text(
            text = item.title,
            color = AppText,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 17.sp,
        )
        Text(
            text = listOfNotNull(item.year?.toString(), if (item.type == "series") "Serie" else "Película").joinToString(" · "),
            color = AppMuted,
            fontSize = 12.sp,
            maxLines = 1,
        )
    }
}

// ---------------------------------------------------------------------------
// Ficha
// ---------------------------------------------------------------------------

@Composable
fun DetailScreen(
    api: ApiClient,
    titleId: String,
    onBack: () -> Unit,
    onChoose: (TitleDetail, EpisodeItem?) -> Unit,
) {
    var detail by remember { mutableStateOf<TitleDetail?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<Throwable?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }
    val firstFocus = remember { FocusRequester() }
    var focusRequested by remember { mutableStateOf(false) }
    val connectionError = stringResource(R.string.connection_error)

    LaunchedEffect(api, titleId, reloadKey) {
        loading = true
        error = null
        focusRequested = false
        try {
            detail = withContext(Dispatchers.IO) { api.getTitle(titleId) }
        } catch (t: Throwable) {
            error = t
        } finally {
            loading = false
        }
    }

    LaunchedEffect(detail, loading) {
        val current = detail
        if (!loading && current != null && !focusRequested) {
            delay(150)
            focusRequested = true
            runCatching { firstFocus.requestFocus() }
        }
    }

    Column(Modifier.fillMaxSize().background(AppBg)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackButton(onBack = onBack)
        }
        when {
            loading -> LoadingPane(stringResource(R.string.loading_title))
            error != null -> ErrorPane(errorText(error, connectionError), onRetry = { reloadKey += 1 })
            detail == null -> ErrorPane(stringResource(R.string.error_generic), onRetry = { reloadKey += 1 })
            else -> {
                val current = detail!!
                LazyColumn(
                    contentPadding = PaddingValues(start = 28.dp, end = 28.dp, top = 10.dp, bottom = 36.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                            PosterImage(current.posterUrl, api, current.title, Modifier.width(170.dp).height(255.dp))
                            Column(Modifier.weight(1f)) {
                                Text(current.title, color = AppText, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                                if (current.tagline.isNotBlank()) {
                                    Text(current.tagline, color = AppAmber, fontSize = 15.sp, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)
                                }
                                Spacer(Modifier.height(6.dp))
                                val meta = listOfNotNull(
                                    current.year?.toString(),
                                    formatRuntime(current.runtime).takeIf { it.isNotEmpty() },
                                    if (current.voteAverage > 0) String.format(Locale.US, "★ %.1f", current.voteAverage) else null,
                                    if (current.type == "series") "${current.seasonCount} temporadas · ${current.episodeCount} episodios" else null,
                                ).joinToString("  ·  ")
                                Text(meta, color = AppMuted, fontSize = 15.sp)
                                if (current.genres.isNotEmpty()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(current.genres.joinToString(" / "), color = AppMuted, fontSize = 14.sp)
                                }
                                Spacer(Modifier.height(10.dp))
                                Text(current.overview.ifBlank { "Sin sinopsis disponible." }, color = AppText, fontSize = 16.sp, lineHeight = 23.sp)
                            }
                        }
                    }
                    if (current.type == "movie") {
                        item {
                            TvActionButton(
                                text = stringResource(R.string.choose_source),
                                onClick = { onChoose(current, null) },
                                modifier = Modifier.focusRequester(firstFocus),
                            )
                        }
                    } else {
                        item {
                            Text(stringResource(R.string.choose_episode), color = AppAmber, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                        }
                        var firstEpisodeAssigned = false
                        current.seasons.forEach { season ->
                            item(key = "season-${season.seasonNumber}") {
                                Text(
                                    text = season.name.ifBlank { "Temporada ${season.seasonNumber}" },
                                    color = AppText,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(top = 8.dp),
                                )
                            }
                            items(season.episodes, key = { it.id }) { episode ->
                                val attachFocus = !firstEpisodeAssigned
                                if (attachFocus) firstEpisodeAssigned = true
                                EpisodeRow(
                                    episode = episode,
                                    onClick = { onChoose(current, episode) },
                                    modifier = if (attachFocus) Modifier.focusRequester(firstFocus) else Modifier,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EpisodeRow(episode: EpisodeItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(if (focused) AppPanelFocused else AppPanel, RoundedCornerShape(10.dp))
            .border(if (focused) 2.dp else 1.dp, if (focused) AppAmber else Color.Transparent, RoundedCornerShape(10.dp))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "T${episode.seasonNumber}E${episode.episodeNumber}",
                color = AppAmber,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.width(64.dp),
            )
            Text(episode.name, color = AppText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            if (episode.runtime > 0) Text(formatRuntime(episode.runtime), color = AppMuted, fontSize = 13.sp)
        }
        if (episode.overview.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = episode.overview,
                color = AppMuted,
                fontSize = 13.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 17.sp,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Selector de fuentes
// ---------------------------------------------------------------------------

@Composable
fun ReleasesScreen(
    api: ApiClient,
    detail: TitleDetail,
    episode: EpisodeItem?,
    settings: UiSettings,
    onBack: () -> Unit,
    onPlay: (PlayResponse) -> Unit,
) {
    var response by remember { mutableStateOf<ReleasesResponse?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<Throwable?>(null) }
    var playError by remember { mutableStateOf<String?>(null) }
    var selectedIndex by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(false) }
    var reloadKey by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val playFocus = remember { FocusRequester() }
    var focusRequested by remember { mutableStateOf(false) }
    val connectionError = stringResource(R.string.connection_error)
    val preferredAudio = remember(settings.preferredAudio) { SettingsStore.preferredAudioList(settings.preferredAudio) }

    LaunchedEffect(api, detail.id, episode?.id, settings.preferredAudio, reloadKey) {
        loading = true
        error = null
        playError = null
        focusRequested = false
        try {
            val result = withContext(Dispatchers.IO) {
                api.getReleases(detail.id, episode?.id, preferredAudio)
            }
            response = result
            val preferredIndex = result.releases.indexOfFirst { release ->
                if (settings.preferredAudio == "cualquiera") true else audioPreferenceMatches(release.audio, settings.preferredAudio)
            }
            selectedIndex = if (preferredIndex >= 0) preferredIndex else 0
        } catch (t: Throwable) {
            error = t
            response = null
        } finally {
            loading = false
        }
    }

    LaunchedEffect(response, loading) {
        if (!loading && response != null && !focusRequested) {
            delay(150)
            focusRequested = true
            runCatching { playFocus.requestFocus() }
        }
    }

    Box(Modifier.fillMaxSize().background(AppBg)) {
        Column(Modifier.fillMaxSize().padding(horizontal = 26.dp, vertical = 18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BackButton(onBack = onBack)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(detail.title, color = AppText, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        text = if (episode != null) "T${episode.seasonNumber}E${episode.episodeNumber} · ${episode.name}" else stringResource(R.string.movie_label),
                        color = AppMuted,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                val selected = response?.releases?.getOrNull(selectedIndex)
                TvActionButton(
                    text = stringResource(R.string.play),
                    onClick = {
                        if (playing || selected == null) return@TvActionButton
                        playing = true
                        playError = null
                        scope.launch {
                            try {
                                val play = withContext(Dispatchers.IO) {
                                    api.play(detail.id, selected.id, episode?.id, preferredAudio, "android")
                                }
                                onPlay(play)
                            } catch (t: Throwable) {
                                playError = errorText(t, connectionError)
                                playing = false
                            }
                        }
                    },
                    modifier = Modifier.focusRequester(playFocus),
                    enabled = !playing && selected != null,
                )
            }
            if (playError != null) {
                Spacer(Modifier.height(8.dp))
                Text(playError!!, color = AppDanger, fontSize = 15.sp)
            }
            Spacer(Modifier.height(14.dp))

            when {
                loading -> LoadingPane(stringResource(R.string.loading_releases))
                error != null -> ErrorPane(errorText(error, connectionError), onRetry = { reloadKey += 1 })
                response == null || response!!.releases.isEmpty() -> {
                    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Text(
                            text = response?.indexerMessage?.takeIf { it.isNotBlank() } ?: stringResource(R.string.no_releases),
                            color = AppMuted,
                            fontSize = 18.sp,
                        )
                        Spacer(Modifier.height(14.dp))
                        TvActionButton(text = stringResource(R.string.retry), onClick = { reloadKey += 1 })
                    }
                }
                else -> LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 20.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    lazyItemsIndexed(response!!.releases, key = { _, release -> release.id }) { index, release ->
                        ReleaseRow(
                            release = release,
                            selected = index == selectedIndex,
                            onSelect = { selectedIndex = index },
                        )
                    }
                }
            }
        }
        if (playing && !loading && error == null) {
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

@Composable
private fun ReleaseRow(
    release: ReleaseItem,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(10.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected || focused) AppPanelFocused else AppPanel, shape)
            .border(if (focused) 2.dp else 1.dp, if (focused) AppAmber else if (selected) AppAmber.copy(alpha = 0.45f) else Color.Transparent, shape)
            .onFocusChanged { if (it.isFocused) onSelect() }
            .clickable(interactionSource = interaction, indication = null, onClick = onSelect)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = release.quality.replaceFirstChar { it.uppercase() },
                color = AppAmber,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.width(96.dp),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = release.audio.label,
                    color = AppText,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val audioMeta = buildString {
                    append(release.seeders)
                    append(" semillas · ")
                    append(formatBytes(release.sizeBytes))
                    append(" · ")
                    append(
                        when {
                            release.audio.verified -> "voz verificada con ffprobe"
                            release.audio.confidence == "alta" -> "audio según el nombre (confianza alta)"
                            release.audio.confidence == "media" -> "audio según el nombre (confianza media)"
                            else -> "audio sin confirmar"
                        },
                    )
                }
                Text(audioMeta, color = AppMuted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = if (release.etaSeconds == 0) "0 s · en caché" else "${release.etaSeconds} s",
                    color = if (release.cached) AppSuccess else AppText,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = when {
                        release.cached -> "inicio inmediato"
                        release.etaSource == "measured" -> "ETA medido"
                        release.etaSource == "realdebrid" -> "Real-Debrid"
                        release.etaSource == "cache" -> "en caché"
                        else -> "ETA estimado"
                    },
                    color = AppMuted,
                    fontSize = 12.sp,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Ajustes
// ---------------------------------------------------------------------------

@Composable
fun SettingsScreen(
    initial: UiSettings,
    onBack: () -> Unit,
    onSave: (String, String, String, String) -> Unit,
) {
    var serverUrl by remember { mutableStateOf(initial.serverUrl) }
    var preferredAudio by remember { mutableStateOf(initial.preferredAudio) }
    var username by remember { mutableStateOf(initial.username) }
    var password by remember { mutableStateOf(initial.password) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }
    var testOk by remember { mutableStateOf<Boolean?>(null) }
    val scope = rememberCoroutineScope()
    val fieldFocus = remember { FocusRequester() }
    val connectionOkMessage = stringResource(R.string.connection_ok)
    val connectionError = stringResource(R.string.connection_error)

    LaunchedEffect(Unit) {
        delay(120)
        runCatching { fieldFocus.requestFocus() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBg)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 34.dp, vertical = 22.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BackButton(onBack = onBack)
            Spacer(Modifier.width(16.dp))
            Text(stringResource(R.string.settings_title), color = AppText, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(18.dp))
        Text(stringResource(R.string.server_url_label), color = AppAmber, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .background(AppPanel, RoundedCornerShape(10.dp))
                .border(1.dp, AppPanelFocused, RoundedCornerShape(10.dp))
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (serverUrl.isEmpty()) {
                Text(stringResource(R.string.server_url_hint), color = AppMuted, fontSize = 16.sp)
            }
            BasicTextField(
                value = serverUrl,
                onValueChange = { serverUrl = it },
                singleLine = true,
                textStyle = TextStyle(color = AppText, fontSize = 17.sp),
                cursorBrush = SolidColor(AppAmber),
                modifier = Modifier.fillMaxWidth().focusRequester(fieldFocus),
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(stringResource(R.string.auth_hint), color = AppMuted, fontSize = 13.sp)
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.username_label), color = AppAmber, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .background(AppPanel, RoundedCornerShape(10.dp))
                        .border(1.dp, AppPanelFocused, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    BasicTextField(
                        value = username,
                        onValueChange = { username = it },
                        singleLine = true,
                        textStyle = TextStyle(color = AppText, fontSize = 16.sp),
                        cursorBrush = SolidColor(AppAmber),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.password_label), color = AppAmber, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .background(AppPanel, RoundedCornerShape(10.dp))
                        .border(1.dp, AppPanelFocused, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    BasicTextField(
                        value = password,
                        onValueChange = { password = it },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        textStyle = TextStyle(color = AppText, fontSize = 16.sp),
                        cursorBrush = SolidColor(AppAmber),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(stringResource(R.string.preferred_audio_title), color = AppAmber, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        val options = listOf(
            "latino" to stringResource(R.string.preferred_audio_latino),
            "castellano" to stringResource(R.string.preferred_audio_castellano),
            "espanol" to stringResource(R.string.preferred_audio_spanish),
            "cualquiera" to stringResource(R.string.preferred_audio_any),
        )
        options.forEach { (key, label) ->
            TvActionButton(
                text = (if (preferredAudio == key) "● " else "○ ") + label,
                onClick = { preferredAudio = key },
                primary = preferredAudio == key,
                modifier = Modifier.padding(bottom = 7.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            TvActionButton(
                text = if (testing) stringResource(R.string.testing_connection) else stringResource(R.string.test_connection),
                onClick = {
                    if (testing) return@TvActionButton
                    testing = true
                    testResult = null
                    scope.launch {
                        try {
                            val health = withContext(Dispatchers.IO) { ApiClient(serverUrl).health() }
                            testOk = health.status == "ok"
                            testResult = if (health.status == "ok") {
                                "$connectionOkMessage (v${health.version})"
                            } else {
                                "Servidor operativo en modo degradado (v${health.version})."
                            }
                        } catch (t: Throwable) {
                            testOk = false
                            testResult = errorText(t, connectionError)
                        } finally {
                            testing = false
                        }
                    }
                },
                primary = false,
                enabled = !testing,
            )
            Spacer(Modifier.width(12.dp))
            TvActionButton(
                text = stringResource(R.string.save),
                onClick = { onSave(serverUrl, preferredAudio, username, password) },
            )
            if (testResult != null) {
                Spacer(Modifier.width(16.dp))
                Text(
                    text = testResult!!,
                    color = if (testOk == true) AppSuccess else AppDanger,
                    fontSize = 14.sp,
                )
            }
        }
    }
}
