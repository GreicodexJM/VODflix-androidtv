@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.lanvod.tv

import android.os.Build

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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

// ---------------------------------------------------------------------------
// Utilidades
// ---------------------------------------------------------------------------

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
                fontSize = 30.sp,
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
        FocusPill("Reintentar", onClick = onRetry, primary = true)
    }
}

@Composable
fun FocusPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val background = when {
        !enabled -> AppPanel.copy(alpha = 0.5f)
        focused && primary -> Color(0xFFFFD36B)
        focused -> AppPanelFocused
        primary -> AppAmber
        else -> AppPanel
    }
    val foreground = when {
        !enabled -> AppMuted
        primary -> Color(0xFF101826)
        else -> if (focused) AppAmber else AppText
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(background, RoundedCornerShape(50))
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) AppAmber else Color(0x33FFFFFF),
                shape = RoundedCornerShape(50),
            )
            .clickable(enabled = enabled, interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, color = foreground, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
fun TvActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    enabled: Boolean = true,
) {
    FocusPill(text = text, onClick = onClick, modifier = modifier, primary = primary, enabled = enabled)
}

/**
 * Campo de texto para TV: al enfocarlo NO abre el teclado; solo al pulsar OK/click
 * se abre un diálogo con el campo editable y el teclado en pantalla.
 */
@Composable
private fun TvTextField(
    label: String,
    value: String,
    placeholder: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    secret: Boolean = false,
) {
    var editing by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val fieldFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    Column(modifier) {
        Text(label, color = AppAmber, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(5.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .focusRequester(fieldFocus)
                .background(AppPanel, RoundedCornerShape(10.dp))
                .border(
                    width = if (focused) 2.dp else 1.dp,
                    color = if (focused) AppAmber else AppPanelFocused,
                    shape = RoundedCornerShape(10.dp),
                )
                .clickable(interactionSource = interaction, indication = null) { editing = true }
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            val shown = if (secret && value.isNotEmpty()) "•".repeat(value.length.coerceAtMost(16)) else value
            Text(
                text = shown.ifEmpty { placeholder },
                color = if (value.isEmpty()) AppMuted else AppText,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
    if (editing) {
        TextInputDialog(
            title = label,
            initial = value,
            secret = secret,
            onDismiss = {
                editing = false
                scope.launch {
                    delay(80)
                    runCatching { fieldFocus.requestFocus() }
                }
            },
            onAccept = { result ->
                onChange(result)
                editing = false
                scope.launch {
                    delay(80)
                    runCatching { fieldFocus.requestFocus() }
                }
            },
        )
    }
}

@Composable
private fun TextInputDialog(
    title: String,
    initial: String,
    secret: Boolean,
    onDismiss: () -> Unit,
    onAccept: (String) -> Unit,
    error: String? = null,
) {
    var text by remember { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        delay(150)
        runCatching { focus.requestFocus() }
        keyboard?.show()
    }
    Dialog(onDismissRequest = {
        keyboard?.hide()
        onDismiss()
    }) {
        Column(
            modifier = Modifier
                .width(520.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF121B2B))
                .border(1.dp, AppAmber.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                .padding(22.dp),
        ) {
            Text(title, color = AppText, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .background(AppPanel, RoundedCornerShape(10.dp))
                    .border(1.dp, AppAmber, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                BasicTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    textStyle = TextStyle(color = AppText, fontSize = 16.sp),
                    cursorBrush = SolidColor(AppAmber),
                    visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = {
                        keyboard?.hide()
                        onAccept(text)
                    }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
            if (!error.isNullOrBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(error, color = AppDanger, fontSize = 13.sp)
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.align(Alignment.End)) {
                FocusPill("Cancelar", onClick = {
                    keyboard?.hide()
                    onDismiss()
                })
                FocusPill("Aceptar", onClick = {
                    keyboard?.hide()
                    onAccept(text)
                }, primary = true)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Selección de perfil (TV)
// ---------------------------------------------------------------------------

@Composable
private fun ProfileAvatarCard(
    profile: ProfileSummary,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Column(
        modifier = modifier
            .width(176.dp)
            .graphicsLayer {
                val scale = if (focused) 1.07f else 1f
                scaleX = scale
                scaleY = scale
            }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(140.dp)
                .border(
                    width = if (focused) 4.dp else 2.dp,
                    color = if (focused) AppAmber else Color(0x33FFFFFF),
                    shape = RoundedCornerShape(16.dp),
                )
                .background(if (focused) Color(0xFF26384F) else AppPanel, RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = profile.username.take(1).uppercase(Locale.getDefault()),
                color = if (focused) AppAmber else AppText,
                fontSize = 54.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = profile.username,
            color = if (focused) AppAmber else AppText,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = if (profile.role == "admin") "Administrador" else when (profile.maxRating) {
                "kids" -> "Niños"
                "pg13" -> "PG-13"
                "r" -> "R"
                else -> "Adultos"
            },
            color = AppMuted,
            fontSize = 12.sp,
        )
    }
}

@Composable
fun ProfilePickerScreen(
    api: ApiClient,
    onSelected: (ProfileSummary, String) -> Unit,
) {
    var profiles by remember { mutableStateOf<List<ProfileSummary>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<Throwable?>(null) }
    var reloadKey by remember { mutableStateOf(0) }
    var pinProfile by remember { mutableStateOf<ProfileSummary?>(null) }
    var pinError by remember { mutableStateOf<String?>(null) }
    val firstFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val connectionError = stringResource(R.string.connection_error)

    LaunchedEffect(api.baseUrl, reloadKey) {
        loading = true
        error = null
        try {
            profiles = withContext(Dispatchers.IO) { api.getProfiles() }
        } catch (t: Throwable) {
            error = t
        } finally {
            loading = false
        }
    }

    LaunchedEffect(profiles, loading) {
        if (!loading && profiles.isNotEmpty()) {
            delay(250)
            runCatching { firstFocus.requestFocus() }
        }
    }

    Box(Modifier.fillMaxSize().background(AppBg)) {
        Column(
            modifier = Modifier.fillMaxSize().padding(top = 80.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Dale", color = AppText, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
            Text("Play", color = AppAmber, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.offset(y = (-16).dp))
            Spacer(Modifier.height(8.dp))
            Text("¿Quién está viendo?", color = AppText, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(30.dp))
            when {
                loading -> LoadingRing()
                error != null -> ErrorPane(errorText(error, connectionError), onRetry = { reloadKey += 1 })
                profiles.isEmpty() -> Text("No hay perfiles disponibles.", color = AppMuted, fontSize = 18.sp)
                else -> LazyRow(
                    contentPadding = PaddingValues(horizontal = 120.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    itemsIndexed(profiles, key = { _, p -> p.id }) { index, profile ->
                        ProfileAvatarCard(
                            profile = profile,
                            onClick = {
                                if (profile.role == "admin") {
                                    pinError = null
                                    pinProfile = profile
                                } else {
                                    onSelected(profile, "")
                                }
                            },
                            modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier,
                        )
                    }
                }
            }
        }

        val target = pinProfile
        if (target != null) {
            TextInputDialog(
                title = "PIN de administrador (${target.username})",
                initial = "",
                secret = true,
                error = pinError,
                onDismiss = {
                    pinProfile = null
                    pinError = null
                },
                onAccept = { pin ->
                    if (pin.isBlank()) {
                        pinError = "Escribe el PIN de administrador."
                    } else {
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) { api.verifyPin(target.username, pin.trim()) }
                                pinProfile = null
                                pinError = null
                                onSelected(target, pin.trim())
                            } catch (t: Throwable) {
                                pinError = errorText(t, "PIN incorrecto.")
                            }
                        }
                    }
                },
            )
        }
    }
}

@Composable
fun QrLoginScreen(
    api: ApiClient,
    onApproved: (QrStatus) -> Unit,
    onSettings: () -> Unit,
) {
    var qr by remember { mutableStateOf<QrStart?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableStateOf(0) }
    val connectionError = stringResource(R.string.connection_error)
    val deviceName = remember { "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifEmpty { "Android TV" } }

    LaunchedEffect(api.baseUrl, reloadKey) {
        qr = null
        error = null
        try {
            qr = withContext(Dispatchers.IO) { api.startQr("android", deviceName) }
        } catch (t: Throwable) {
            error = errorText(t, connectionError)
        }
    }

    LaunchedEffect(qr) {
        val current = qr ?: return@LaunchedEffect
        while (true) {
            delay(1800)
            try {
                val status = withContext(Dispatchers.IO) { api.qrStatus(current.token, current.nonce) }
                when (status.status) {
                    "approved" -> {
                        if (!status.sessionToken.isNullOrEmpty()) {
                            onApproved(status)
                        }
                        return@LaunchedEffect
                    }
                    "expired" -> {
                        reloadKey += 1
                        return@LaunchedEffect
                    }
                }
            } catch (_: Throwable) {
                // Se reintenta en el siguiente ciclo.
            }
        }
    }

    val image = rememberServerImage(qr?.imageUrl, api)
    Box(Modifier.fillMaxSize().background(AppBg)) {
        Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text("Dale", color = AppText, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
            Text("Play", color = AppAmber, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.offset(y = (-16).dp))
            Spacer(Modifier.height(4.dp))
            Text("Vincular TV", color = AppText, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text("Escanea este código con tu celular", color = AppMuted, fontSize = 17.sp)
            Spacer(Modifier.height(18.dp))
            Box(
                modifier = Modifier
                    .size(300.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White)
                    .padding(8.dp),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    image != null -> Image(
                        bitmap = image,
                        contentDescription = "Código QR para vincular la TV",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                    error != null -> Text(error ?: "Error", color = AppDanger, fontSize = 13.sp, modifier = Modifier.padding(12.dp))
                    else -> LoadingRing()
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = "Abre daleplay-ve.netlify.app en el celular, inicia sesión con WhatsApp y cédula, y confirma la vinculación.",
                color = AppMuted,
                fontSize = 14.sp,
                modifier = Modifier.width(520.dp),
            )
            Spacer(Modifier.height(18.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FocusPill("Reintentar", onClick = { reloadKey += 1 })
                FocusPill("Ajustes", onClick = onSettings)
            }
        }
    }
}

@Composable
fun AccountProfilePickerScreen(
    accountName: String,
    profiles: List<ProfileSummary>,
    onSelected: (ProfileSummary) -> Unit,
    onChangeAccount: () -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(profiles) {
        if (profiles.isNotEmpty()) {
            delay(200)
            runCatching { firstFocus.requestFocus() }
        }
    }
    Box(Modifier.fillMaxSize().background(AppBg)) {
        Column(
            modifier = Modifier.fillMaxSize().padding(top = 70.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Dale", color = AppText, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
            Text("Play", color = AppAmber, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.offset(y = (-16).dp))
            Spacer(Modifier.height(6.dp))
            Text("¿Quién está viendo?", color = AppText, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            if (accountName.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text("Cuenta: $accountName", color = AppMuted, fontSize = 14.sp)
            }
            Spacer(Modifier.height(26.dp))
            if (profiles.isEmpty()) {
                Text("Esta cuenta no tiene perfiles.", color = AppMuted, fontSize = 18.sp)
            } else {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 120.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    itemsIndexed(profiles, key = { _, p -> p.id }) { index, profile ->
                        ProfileAvatarCard(
                            profile = profile,
                            onClick = { onSelected(profile) },
                            modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier,
                        )
                    }
                }
            }
            Spacer(Modifier.height(40.dp))
            FocusPill("Usar otra cuenta", onClick = onChangeAccount)
        }
    }
}

// ---------------------------------------------------------------------------
// Catálogo (Inicio estilo Netflix)
// ---------------------------------------------------------------------------

data class CatalogRow(
    val title: String,
    val items: List<CatalogItem>,
    val type: String? = null,
    val collection: String? = null,
    val query: String = "",
    val page: Int = 1,
    val totalPages: Int = 1,
    val loadingMore: Boolean = false,
    val continueRow: Boolean = false,
)

private data class RowSpec(
    val title: String,
    val type: String? = null,
    val collection: String? = null,
    val query: String = "",
)

class BrowseUiState {
    var mode by mutableStateOf("home")
    var query by mutableStateOf("")
    var committedQuery by mutableStateOf("")
    var rows by mutableStateOf<List<CatalogRow>>(emptyList())
    var loading by mutableStateOf(false)
    var error by mutableStateOf<Throwable?>(null)
    var hero by mutableStateOf<CatalogItem?>(null)
    var loadedKey by mutableStateOf("")

    fun reset() {
        mode = "home"
        query = ""
        committedQuery = ""
        rows = emptyList()
        hero = null
        loading = false
        error = null
        loadedKey = ""
    }

    fun switchMode(newMode: String) {
        if (mode == newMode) return
        mode = newMode
        if (newMode != "search") {
            query = ""
            committedQuery = ""
        }
        error = null
    }
}

@Composable
fun BrowseScreen(
    api: ApiClient,
    state: BrowseUiState,
    profileName: String,
    onOpenTitle: (CatalogItem) -> Unit,
    onPlayContinue: (CatalogItem) -> Unit,
    onSettings: () -> Unit,
    onProfiles: () -> Unit,
) {
    val firstCardFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    var focusKey by remember { mutableStateOf("") }
    val loadKey = "${api.baseUrl}|${state.mode}|${state.committedQuery}"

    fun loadMore(rowIndex: Int) {
        val row = state.rows.getOrNull(rowIndex) ?: return
        if (row.continueRow || row.loadingMore || row.page >= row.totalPages) return
        val nextPage = row.page + 1
        state.rows = state.rows.toMutableList().also { it[rowIndex] = row.copy(loadingMore = true) }
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    api.getCatalog(row.query, row.type, nextPage, row.collection)
                }
                val currentRows = state.rows.toMutableList()
                val idx = currentRows.indexOfFirst {
                    it.title == row.title && it.type == row.type && it.collection == row.collection && it.query == row.query
                }
                if (idx >= 0) {
                    val cur = currentRows[idx]
                    val known = cur.items.map { it.id }.toSet()
                    currentRows[idx] = cur.copy(
                        items = cur.items + result.results.filter { it.id !in known },
                        page = result.page,
                        totalPages = result.totalPages,
                        loadingMore = false,
                    )
                    state.rows = currentRows
                }
            } catch (_: Throwable) {
                val currentRows = state.rows.toMutableList()
                val idx = currentRows.indexOfFirst {
                    it.title == row.title && it.type == row.type && it.collection == row.collection && it.query == row.query
                }
                if (idx >= 0) {
                    currentRows[idx] = currentRows[idx].copy(loadingMore = false)
                    state.rows = currentRows
                }
            }
        }
    }

    LaunchedEffect(loadKey) {
        if (state.loadedKey == loadKey && state.rows.isNotEmpty()) return@LaunchedEffect
        if (state.mode == "search" && state.committedQuery.isBlank()) {
            state.rows = emptyList()
            state.hero = null
            state.error = null
            state.loadedKey = loadKey
            return@LaunchedEffect
        }
        state.loading = true
        state.error = null
        try {
            val specs: List<RowSpec> = when (state.mode) {
                "movies" -> listOf(RowSpec("Películas", type = "movie"))
                "series" -> listOf(RowSpec("Series", type = "series"))
                "search" -> listOf(RowSpec("Resultados", query = state.committedQuery))
                else -> buildList {
                    add(RowSpec("Populares"))
                    add(RowSpec("Películas", type = "movie"))
                    add(RowSpec("Series", type = "series"))
                    for (collection in APP_COLLECTIONS) {
                        add(RowSpec(collection.name, collection = collection.key))
                    }
                }
            }
            val loaded = coroutineScope {
                specs.map { spec ->
                    async(Dispatchers.IO) { spec to api.getCatalog(spec.query, spec.type, 1, spec.collection) }
                }.awaitAll()
            }
            val rows = loaded.filter { it.second.results.isNotEmpty() }.map { (spec, page) ->
                CatalogRow(
                    title = spec.title,
                    items = page.results,
                    type = spec.type,
                    collection = spec.collection,
                    query = spec.query,
                    page = page.page,
                    totalPages = page.totalPages,
                )
            }.toMutableList()
            if (state.mode == "home") {
                val continueItems = withContext(Dispatchers.IO) {
                    runCatching { api.getContinue() }.getOrNull().orEmpty()
                }
                if (continueItems.isNotEmpty()) {
                    rows.add(0, CatalogRow(title = "Continuar viendo", items = continueItems, continueRow = true))
                }
            }
            state.rows = rows
            state.hero = state.rows.firstOrNull()?.items?.firstOrNull()
            state.loadedKey = loadKey
            focusKey = ""
        } catch (t: Throwable) {
            state.error = t
            state.loadedKey = loadKey
        } finally {
            state.loading = false
        }
    }

    LaunchedEffect(state.rows, state.loadedKey) {
        if (state.rows.isNotEmpty() && focusKey != state.loadedKey) {
            delay(180)
            focusKey = state.loadedKey
            runCatching { firstCardFocus.requestFocus() }
        }
    }

    Column(Modifier.fillMaxSize().background(AppBg)) {
        TopBar(state = state, profileName = profileName, onSettings = onSettings, onProfiles = onProfiles)
        if (state.mode == "search") {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 28.dp, end = 28.dp, top = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TvTextField(
                    label = "Buscar en el catálogo",
                    value = state.query,
                    placeholder = "Película o serie…",
                    onChange = { value ->
                        state.query = value
                        state.committedQuery = value.trim()
                    },
                    modifier = Modifier.width(460.dp),
                )
                Spacer(Modifier.width(14.dp))
                FocusPill("Limpiar", onClick = {
                    state.query = ""
                    state.committedQuery = ""
                })
            }
        }
        when {
            state.loading && state.rows.isEmpty() -> LoadingPane(stringResource(R.string.loading_catalog))
            state.error != null && state.rows.isEmpty() -> ErrorPane(
                errorText(state.error, stringResource(R.string.connection_error)),
                onRetry = { state.loadedKey = "" },
            )
            state.rows.isEmpty() && state.mode == "search" -> Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Text("Escribe y acepta para buscar.", color = AppMuted, fontSize = 18.sp)
            }
            state.rows.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.empty_catalog), color = AppMuted, fontSize = 20.sp)
            }
            else -> LazyColumn(Modifier.fillMaxSize()) {
                item(key = "hero") {
                    val hero = state.hero ?: state.rows.firstOrNull()?.items?.firstOrNull()
                    if (hero != null) HeroBanner(api, hero)
                }
                itemsIndexed(state.rows, key = { _, row -> row.title }) { rowIndex, row ->
                    RowSection(
                        title = row.title,
                        items = row.items,
                        loadingMore = row.loadingMore,
                        api = api,
                        onOpenTitle = if (row.continueRow) onPlayContinue else onOpenTitle,
                        onFocused = { state.hero = it },
                        onNearEnd = { loadMore(rowIndex) },
                        firstCardModifier = if (rowIndex == 0) Modifier.focusRequester(firstCardFocus) else Modifier,
                    )
                }
                item { Spacer(Modifier.height(18.dp)) }
            }
        }
    }
}

@Composable
private fun TopBar(state: BrowseUiState, profileName: String, onSettings: () -> Unit, onProfiles: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .background(Color(0xFF0B1018))
            .padding(horizontal = 28.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Dale", color = AppText, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        Text("Play", color = AppAmber, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.width(24.dp))
        NavTab("Inicio", state.mode == "home") { state.switchMode("home") }
        NavTab("Películas", state.mode == "movies") { state.switchMode("movies") }
        NavTab("Series", state.mode == "series") { state.switchMode("series") }
        NavTab("Buscar", state.mode == "search") { state.switchMode("search") }
        NavTab("Perfil: $profileName", false) { onProfiles() }
        NavTab("Ajustes", false) { onSettings() }
    }
}

@Composable
private fun NavTab(label: String, active: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        modifier = Modifier
            .padding(end = 6.dp)
            .clip(RoundedCornerShape(50))
            .background(
                when {
                    focused -> AppAmber
                    active -> Color(0xFF26384F)
                    else -> Color(0xFF162131)
                },
                RoundedCornerShape(50),
            )
            .border(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) Color(0xFFFFD36B) else Color(0x22FFFFFF),
                shape = RoundedCornerShape(50),
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = when {
                focused -> Color(0xFF101826)
                active -> AppAmber
                else -> AppText
            },
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
private fun HeroBanner(api: ApiClient, item: CatalogItem) {
    val image = rememberServerImage(item.backdropUrl ?: item.posterUrl, api)
    Box(Modifier.fillMaxWidth().height(240.dp)) {
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(Modifier.fillMaxSize().background(AppPanel))
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color(0x55070A10),
                    0.55f to Color(0xB3070A10),
                    1f to AppBg,
                ),
            ),
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 28.dp, end = 28.dp, bottom = 12.dp),
        ) {
            Text(
                text = item.title,
                color = AppText,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = listOfNotNull(
                item.year?.toString(),
                if (item.type == "series") "Serie" else "Película",
                formatRuntime(item.runtime).takeIf { it.isNotEmpty() },
                if (item.voteAverage > 0) String.format(Locale.US, "★ %.1f", item.voteAverage) else null,
            ).joinToString("  ·  ")
            Text(meta, color = AppAmber, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            if (item.overview.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = item.overview,
                    color = Color(0xFFD3DCE8),
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun RowSection(
    title: String,
    items: List<CatalogItem>,
    loadingMore: Boolean,
    api: ApiClient,
    onOpenTitle: (CatalogItem) -> Unit,
    onFocused: (CatalogItem) -> Unit,
    onNearEnd: () -> Unit,
    firstCardModifier: Modifier = Modifier,
) {
    Column(Modifier.padding(bottom = 12.dp)) {
        Text(
            text = title,
            color = AppText,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 28.dp, bottom = 6.dp),
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 28.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
                PosterCard(
                    item = item,
                    api = api,
                    onOpenTitle = onOpenTitle,
                    onFocused = { focusedItem ->
                        onFocused(focusedItem)
                        if (index >= items.lastIndex - 3) onNearEnd()
                    },
                    modifier = if (index == 0) firstCardModifier else Modifier,
                )
            }
            if (loadingMore) {
                item(key = "loading-more") {
                    Text("Cargando…", color = AppMuted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 12.dp))
                }
            }
        }
    }
}

@Composable
private fun PosterCard(
    item: CatalogItem,
    api: ApiClient,
    onOpenTitle: (CatalogItem) -> Unit,
    onFocused: (CatalogItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    LaunchedEffect(focused) {
        if (focused) onFocused(item)
    }
    Column(
        modifier = modifier
            .width(142.dp)
            .graphicsLayer {
                val scale = if (focused) 1.07f else 1f
                scaleX = scale
                scaleY = scale
            }
            .clickable(interactionSource = interaction, indication = null) { onOpenTitle(item) }
            .padding(4.dp),
    ) {
        Box(
            Modifier
                .border(
                    width = if (focused) 3.dp else 1.dp,
                    color = if (focused) AppAmber else Color.Transparent,
                    shape = RoundedCornerShape(10.dp),
                )
                .padding(2.dp),
        ) {
            PosterImage(item.posterUrl, api, item.title, Modifier.width(130.dp).height(195.dp))
        }
        Spacer(Modifier.height(4.dp))
        Box(Modifier.height(34.dp)) {
            Text(
                text = item.title,
                color = if (focused) AppAmber else AppText,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 15.sp,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Ficha / episodio
// ---------------------------------------------------------------------------

@Composable
private fun BackdropHeader(
    api: ApiClient,
    imagePath: String?,
    title: String,
    meta: String,
    extra: String,
    overview: String,
    onBack: () -> Unit,
) {
    val image = rememberServerImage(imagePath, api)
    Box(Modifier.fillMaxWidth().height(260.dp)) {
        if (image != null) {
            Image(
                bitmap = image,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(Modifier.fillMaxSize().background(AppPanel))
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color(0x55070A10),
                    0.5f to Color(0xB3070A10),
                    1f to AppBg,
                ),
            ),
        )
        Box(Modifier.align(Alignment.TopStart).padding(20.dp)) {
            FocusPill("‹ Volver", onClick = onBack)
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 28.dp, end = 28.dp, bottom = 12.dp),
        ) {
            Text(
                text = title,
                color = AppText,
                fontSize = 27.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (meta.isNotBlank()) {
                Text(meta, color = AppAmber, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
            if (extra.isNotBlank()) {
                Text(extra, color = AppMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = overview.ifBlank { "Sin sinopsis disponible." },
                color = Color(0xFFD3DCE8),
                fontSize = 13.sp,
                lineHeight = 17.sp,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun DetailScreen(
    api: ApiClient,
    titleId: String,
    playing: Boolean,
    playError: String?,
    onBack: () -> Unit,
    onPlay: (TitleDetail, EpisodeItem?) -> Unit,
    onSources: (TitleDetail, EpisodeItem?) -> Unit,
    onEpisode: (TitleDetail, EpisodeItem) -> Unit,
) {
    var detail by remember(titleId) { mutableStateOf<TitleDetail?>(null) }
    var loading by remember(titleId) { mutableStateOf(true) }
    var error by remember(titleId) { mutableStateOf<Throwable?>(null) }
    var reloadKey by remember { mutableStateOf(0) }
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
        if (!loading && detail != null && !focusRequested) {
            delay(200)
            focusRequested = true
            runCatching { firstFocus.requestFocus() }
        }
    }

    Box(Modifier.fillMaxSize().background(AppBg)) {
        when {
            loading -> LoadingPane(stringResource(R.string.loading_title))
            error != null -> ErrorPane(errorText(error, connectionError), onRetry = { reloadKey += 1 })
            detail == null -> ErrorPane(stringResource(R.string.error_generic), onRetry = { reloadKey += 1 })
            else -> {
                val d = detail!!
                val isSeries = d.type == "series"
                val seasons = remember(d) { d.seasons }
                var seasonIndex by remember(d.id) { mutableStateOf(0) }
                if (seasonIndex !in seasons.indices) seasonIndex = 0
                val currentSeason = seasons.getOrNull(seasonIndex)
                val episodes = currentSeason?.episodes ?: emptyList()
                val listState = rememberLazyListState()
                val scope = rememberCoroutineScope()
                val episodesHeaderIndex = 2 + (if (!playError.isNullOrBlank()) 1 else 0) + (if (seasons.isNotEmpty()) 1 else 0)
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                    item { BackdropHeader(
                        api = api,
                        imagePath = d.backdropUrl ?: d.posterUrl,
                        title = d.title,
                        meta = listOfNotNull(
                            d.year?.toString(),
                            formatRuntime(d.runtime).takeIf { it.isNotEmpty() },
                            if (d.voteAverage > 0) String.format(Locale.US, "★ %.1f", d.voteAverage) else null,
                            if (isSeries) "${d.seasonCount} temporadas · ${d.episodeCount} episodios" else null,
                        ).joinToString("  ·  "),
                        extra = d.genres.joinToString(" / "),
                        overview = d.overview,
                        onBack = onBack,
                    ) }
                    item {
                        Row(
                            modifier = Modifier.padding(start = 28.dp, end = 28.dp, top = 10.dp, bottom = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (!isSeries) {
                                FocusPill(
                                    "Reproducir",
                                    onClick = { if (!playing) onPlay(d, null) },
                                    primary = true,
                                    enabled = !playing,
                                    modifier = Modifier.focusRequester(firstFocus),
                                )
                                FocusPill("Fuentes", onClick = { onSources(d, null) }, enabled = !playing)
                            }
                            FocusPill("Volver", onClick = onBack)
                        }
                    }
                    if (!playError.isNullOrBlank()) {
                        item {
                            Text(
                                text = playError ?: "",
                                color = AppDanger,
                                fontSize = 14.sp,
                                modifier = Modifier.padding(start = 28.dp, bottom = 6.dp),
                            )
                        }
                    }
                    if (isSeries) {
                        if (seasons.isNotEmpty()) {
                            stickyHeader(key = "season-tabs") {
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .background(AppBg)
                                        .padding(top = 8.dp, bottom = 8.dp),
                                ) {
                                    Text(
                                        text = "Temporadas",
                                        color = AppAmber,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(start = 28.dp, bottom = 6.dp),
                                    )
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 28.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        itemsIndexed(seasons, key = { _, season -> season.seasonNumber }) { idx, season ->
                                            FocusPill(
                                                text = season.name.ifBlank { "Temporada ${season.seasonNumber}" },
                                                onClick = {
                                                    seasonIndex = idx
                                                    scope.launch {
                                                        delay(60)
                                                        runCatching { listState.animateScrollToItem(episodesHeaderIndex) }
                                                        delay(120)
                                                        runCatching { firstFocus.requestFocus() }
                                                    }
                                                },
                                                primary = idx == seasonIndex,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        item {
                            Text(
                                text = if (currentSeason != null) {
                                    "Episodios · ${currentSeason.name.ifBlank { "Temporada ${currentSeason.seasonNumber}" }} · ${episodes.size}"
                                } else {
                                    "Episodios"
                                },
                                color = AppAmber,
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(start = 28.dp, top = 8.dp, bottom = 6.dp),
                            )
                        }
                        itemsIndexed(episodes, key = { _, ep -> ep.id }) { index, ep ->
                            EpisodeRow(
                                episode = ep,
                                onClick = { onEpisode(d, ep) },
                                modifier = if (index == 0) Modifier.focusRequester(firstFocus) else Modifier,
                            )
                        }
                    }
                    item { Spacer(Modifier.height(18.dp)) }
                }
            }
        }
    }
}

@Composable
private fun EpisodeRow(episode: EpisodeItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp, vertical = 3.dp)
            .background(if (focused) AppPanelFocused else AppPanel, shape)
            .border(if (focused) 2.dp else 1.dp, if (focused) AppAmber else Color.Transparent, shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "T${episode.seasonNumber}E${episode.episodeNumber}",
            color = AppAmber,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.width(64.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = episode.name,
                color = if (focused) AppAmber else AppText,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (episode.overview.isNotBlank()) {
                Text(
                    text = episode.overview,
                    color = AppMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (episode.runtime > 0) {
            Spacer(Modifier.width(12.dp))
            Text(formatRuntime(episode.runtime), color = AppMuted, fontSize = 12.sp)
        }
    }
}

@Composable
fun EpisodeScreen(
    api: ApiClient,
    detail: TitleDetail,
    episode: EpisodeItem,
    playing: Boolean,
    playError: String?,
    onBack: () -> Unit,
    onPlay: (TitleDetail, EpisodeItem?) -> Unit,
    onSources: (TitleDetail, EpisodeItem?) -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(200)
        runCatching { firstFocus.requestFocus() }
    }
    Box(Modifier.fillMaxSize().background(AppBg)) {
        Column(Modifier.fillMaxSize()) {
            BackdropHeader(
                api = api,
                imagePath = detail.backdropUrl ?: detail.posterUrl,
                title = "T${episode.seasonNumber}E${episode.episodeNumber} · ${episode.name}",
                meta = listOfNotNull(
                    detail.title,
                    formatRuntime(episode.runtime).takeIf { it.isNotEmpty() },
                ).joinToString("  ·  "),
                extra = "",
                overview = episode.overview,
                onBack = onBack,
            )
            Row(
                modifier = Modifier.padding(start = 28.dp, end = 28.dp, top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FocusPill(
                    "Reproducir",
                    onClick = { if (!playing) onPlay(detail, episode) },
                    primary = true,
                    enabled = !playing,
                    modifier = Modifier.focusRequester(firstFocus),
                )
                FocusPill("Fuentes", onClick = { onSources(detail, episode) }, enabled = !playing)
                FocusPill("Volver", onClick = onBack)
            }
            if (!playError.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = playError ?: "",
                    color = AppDanger,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(start = 28.dp),
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Fuentes
// ---------------------------------------------------------------------------

@Composable
fun ReleasesScreen(
    api: ApiClient,
    detail: TitleDetail,
    episode: EpisodeItem?,
    settings: UiSettings,
    playing: Boolean,
    playError: String?,
    onBack: () -> Unit,
    onPlayRelease: (String) -> Unit,
) {
    var response by remember { mutableStateOf<ReleasesResponse?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<Throwable?>(null) }
    var reloadKey by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    val firstReleaseFocus = remember { FocusRequester() }
    var focusRequested by remember { mutableStateOf(false) }
    val connectionError = stringResource(R.string.connection_error)
    val preferredAudio = remember(settings.preferredAudio) { SettingsStore.preferredAudioList(settings.preferredAudio) }

    LaunchedEffect(api, detail.id, episode?.id, settings.preferredAudio, reloadKey) {
        loading = true
        error = null
        focusRequested = false
        try {
            response = withContext(Dispatchers.IO) {
                api.getReleases(detail.id, episode?.id, preferredAudio)
            }
        } catch (t: Throwable) {
            error = t
            response = null
        } finally {
            loading = false
        }
    }

    LaunchedEffect(response, loading) {
        if (!loading && response != null && response!!.releases.isNotEmpty() && !focusRequested) {
            delay(180)
            focusRequested = true
            runCatching { firstReleaseFocus.requestFocus() }
        }
    }

    Box(Modifier.fillMaxSize().background(AppBg)) {
        Column(Modifier.fillMaxSize()) {
            BackdropHeader(
                api = api,
                imagePath = detail.backdropUrl ?: detail.posterUrl,
                title = detail.title,
                meta = if (episode != null) "T${episode.seasonNumber}E${episode.episodeNumber} · ${episode.name}" else "Película",
                extra = "Elige una fuente y pulsa OK para reproducir",
                overview = "",
                onBack = onBack,
            )
            if (!playError.isNullOrBlank()) {
                Text(
                    text = playError ?: "",
                    color = AppDanger,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(start = 28.dp, top = 4.dp, bottom = 4.dp),
                )
            }
            when {
                loading -> LoadingPane(stringResource(R.string.loading_releases))
                error != null -> ErrorPane(errorText(error, connectionError), onRetry = { reloadKey += 1 })
                response == null || response!!.releases.isEmpty() -> {
                    Column(
                        Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = response?.indexerMessage?.takeIf { it.isNotBlank() } ?: stringResource(R.string.no_releases),
                            color = AppMuted,
                            fontSize = 17.sp,
                        )
                        Spacer(Modifier.height(14.dp))
                        FocusPill("Reintentar", onClick = { reloadKey += 1 }, primary = true)
                    }
                }
                else -> LazyColumn(
                    contentPadding = PaddingValues(start = 28.dp, end = 28.dp, top = 8.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    itemsIndexed(response!!.releases, key = { _, release -> release.id }) { index, release ->
                        ReleaseRow(
                            release = release,
                            onClick = { if (!playing) onPlayRelease(release.id) },
                            modifier = if (index == 0) Modifier.focusRequester(firstReleaseFocus) else Modifier,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReleaseRow(release: ReleaseItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(if (focused) AppPanelFocused else AppPanel, shape)
            .border(if (focused) 2.dp else 1.dp, if (focused) AppAmber else Color.Transparent, shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = release.quality.replaceFirstChar { it.uppercase() },
            color = AppAmber,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.width(88.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = release.audio.label,
                color = if (focused) AppAmber else AppText,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${release.seeders} semillas · ${formatBytes(release.sizeBytes)} · ${release.filename}",
                color = AppMuted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = if (release.etaSeconds == 0) "0 s · caché" else "${release.etaSeconds} s",
                color = if (release.cached) AppSuccess else AppText,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = when {
                    release.cached -> "inicio inmediato"
                    release.etaSource == "realdebrid" -> "Debrid"
                    release.etaSource == "measured" -> "medido"
                    else -> "estimado"
                },
                color = AppMuted,
                fontSize = 11.sp,
            )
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
    val connectionOkMessage = stringResource(R.string.connection_ok)
    val connectionError = stringResource(R.string.connection_error)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBg)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 34.dp, vertical = 22.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FocusPill("‹ Volver", onClick = onBack)
            Spacer(Modifier.width(16.dp))
            Text(stringResource(R.string.settings_title), color = AppText, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(18.dp))
        Text(stringResource(R.string.auth_hint), color = AppMuted, fontSize = 13.sp)
        Spacer(Modifier.height(10.dp))
        TvTextField(
            label = stringResource(R.string.server_url_label),
            value = serverUrl,
            placeholder = stringResource(R.string.server_url_hint),
            onChange = { serverUrl = it },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            TvTextField(
                label = stringResource(R.string.username_label),
                value = username,
                placeholder = "familia",
                onChange = { username = it },
                modifier = Modifier.weight(1f),
            )
            TvTextField(
                label = stringResource(R.string.password_label),
                value = password,
                placeholder = "••••••••",
                onChange = { password = it },
                modifier = Modifier.weight(1f),
                secret = true,
            )
        }
        Spacer(Modifier.height(18.dp))
        Text(stringResource(R.string.preferred_audio_title), color = AppAmber, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        val options = listOf(
            "latino" to stringResource(R.string.preferred_audio_latino),
            "castellano" to stringResource(R.string.preferred_audio_castellano),
            "espanol" to stringResource(R.string.preferred_audio_spanish),
            "cualquiera" to stringResource(R.string.preferred_audio_any),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (key, label) ->
                FocusPill(
                    text = label,
                    onClick = { preferredAudio = key },
                    primary = preferredAudio == key,
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FocusPill(
                text = if (testing) stringResource(R.string.testing_connection) else stringResource(R.string.test_connection),
                onClick = {
                    if (testing) return@FocusPill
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
                enabled = !testing,
            )
            FocusPill(
                text = stringResource(R.string.save),
                onClick = { onSave(serverUrl, preferredAudio, username, password) },
                primary = true,
            )
        }
        if (testResult != null) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = testResult!!,
                color = if (testOk == true) AppSuccess else AppDanger,
                fontSize = 14.sp,
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}
