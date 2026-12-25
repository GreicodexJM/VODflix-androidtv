package com.lanvod.tv

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

private fun JSONObject.nullableString(name: String): String? {
    if (!has(name) || isNull(name)) return null
    return optString(name).takeIf { it.isNotEmpty() }
}

private fun JSONObject.nullableInt(name: String): Int? {
    if (!has(name) || isNull(name)) return null
    return optInt(name)
}

private fun JSONObject.stringList(name: String): List<String> {
    val array = optJSONArray(name) ?: return emptyList()
    val result = mutableListOf<String>()
    for (index in 0 until array.length()) {
        val value = array.optString(index)
        if (value.isNotEmpty()) result.add(value)
    }
    return result
}

class ApiClient(
    rawBaseUrl: String,
    private val username: String = "",
    private val password: String = "",
    private val profile: String = "",
    private val profilePin: String = "",
    private val accountToken: String = "",
) {
    val baseUrl: String = normalizeBaseUrl(rawBaseUrl)

    private fun basicAuthHeader(): String? {
        if (username.isEmpty()) return null
        val raw = "$username:$password".toByteArray(Charsets.UTF_8)
        return "Basic " + Base64.encodeToString(raw, Base64.NO_WRAP)
    }

    private fun normalizeBaseUrl(value: String): String {
        var base = value.trim()
        if (base.isEmpty()) base = DEFAULT_SERVER
        if (!base.startsWith("http://") && !base.startsWith("https://")) base = "http://$base"
        return base.trimEnd('/')
    }

    fun absolute(path: String?): String? {
        if (path.isNullOrEmpty()) return null
        if (path.startsWith("http://") || path.startsWith("https://")) return path
        return baseUrl + (if (path.startsWith("/")) path else "/$path")
    }

    private fun buildUrl(path: String, query: List<Pair<String, String>> = emptyList()): URL {
        val suffix = if (query.isEmpty()) "" else "?" + query.joinToString("&") { "${enc(it.first)}=${enc(it.second)}" }
        return URL(baseUrl + path + suffix)
    }

    private fun fail(code: Int, body: String): Nothing {
        var errorCode = "ERROR_HTTP"
        var message = "El servidor respondió con HTTP $code."
        try {
            val json = JSONObject(body)
            val error = json.optJSONObject("error")
            if (error != null) {
                errorCode = error.optString("code", errorCode)
                message = error.optString("message", message)
            }
        } catch (_: Exception) {
            if (body.isNotBlank()) message = body.take(200)
        }
        throw ApiException(code, errorCode, message)
    }

    private fun execute(
        method: String,
        url: URL,
        body: JSONObject? = null,
        readTimeoutMs: Int = 120_000,
    ): String {
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            readTimeout = readTimeoutMs
            instanceFollowRedirects = true
            useCaches = false
            setRequestProperty("Accept", "application/json")
            if (accountToken.isNotEmpty()) {
                setRequestProperty("Authorization", "Bearer $accountToken")
            } else {
                basicAuthHeader()?.let { setRequestProperty("Authorization", it) }
            }
            if (profile.isNotEmpty()) setRequestProperty("X-Vodflix-Profile", profile)
            if (profilePin.isNotEmpty()) setRequestProperty("X-Vodflix-Pin", profilePin)
        }
        try {
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.outputStream.use { stream ->
                    stream.write(body.toString().toByteArray(Charsets.UTF_8))
                }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (code !in 200..299) fail(code, text)
            return text
        } finally {
            connection.disconnect()
        }
    }

    private fun getJson(path: String, query: List<Pair<String, String>> = emptyList()): JSONObject {
        val text = execute("GET", buildUrl(path, query))
        return JSONObject(text)
    }

    fun health(): HealthResponse {
        val json = getJson("/api/health")
        return HealthResponse(
            status = json.optString("status", "desconocido"),
            version = json.optString("version", ""),
        )
    }

    fun getCatalog(query: String, type: String?, page: Int, collection: String? = null): CatalogPage {
        val params = mutableListOf<Pair<String, String>>()
        if (query.isNotBlank()) params.add("q" to query.trim())
        if (type == "movie" || type == "series") params.add("type" to type)
        if (!collection.isNullOrBlank()) params.add("collection" to collection)
        params.add("page" to page.toString())
        val json = getJson("/api/catalog", params)
        return CatalogPage(
            page = json.optInt("page", page),
            pageSize = json.optInt("pageSize", 24),
            totalPages = json.optInt("totalPages", 0),
            totalResults = json.optInt("totalResults", 0),
            results = json.optJSONArray("results").let { array ->
                parseItems(array)
            },
        )
    }

    private fun parseItems(array: JSONArray?): List<CatalogItem> {
        if (array == null) return emptyList()
        val items = mutableListOf<CatalogItem>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            items.add(
                CatalogItem(
                    id = item.optString("id"),
                    type = item.optString("type"),
                    title = item.optString("title"),
                    year = item.nullableInt("year"),
                    posterUrl = item.nullableString("posterUrl"),
                    backdropUrl = item.nullableString("backdropUrl"),
                    overview = item.optString("overview"),
                    runtime = item.optInt("runtime", 0),
                    voteAverage = item.optDouble("voteAverage", 0.0),
                    episode = item.optJSONObject("episode")?.let { ep ->
                        EpisodeItem(
                            id = ep.optString("id"),
                            seasonNumber = ep.optInt("seasonNumber", 0),
                            episodeNumber = ep.optInt("episodeNumber", 0),
                            name = ep.optString("name"),
                            overview = ep.optString("overview"),
                            runtime = ep.optInt("runtime", 0),
                            stillUrl = ep.nullableString("stillUrl"),
                        )
                    },
                    progressPercent = item.optJSONObject("progress")?.optInt("percent", 0) ?: 0,
                    continueStatus = item.nullableString("status"),
                ),
            )
        }
        return items
    }

    private fun parseProfiles(array: JSONArray?): List<ProfileSummary> {
        if (array == null) return emptyList()
        val result = mutableListOf<ProfileSummary>()
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            result.add(
                ProfileSummary(
                    id = item.optInt("id", 0),
                    username = item.optString("username"),
                    role = item.optString("role", "member"),
                    maxRating = item.optString("maxRating", "x"),
                    hasPin = item.optBoolean("hasPin", false),
                ),
            )
        }
        return result
    }

    fun getProfiles(): List<ProfileSummary> {
        val json = JSONObject(execute("GET", buildUrl("/api/auth/profiles")))
        return parseProfiles(json.optJSONArray("profiles"))
    }

    fun startQr(platform: String, deviceName: String): QrStart {
        val body = JSONObject()
        body.put("platform", platform)
        body.put("deviceName", deviceName)
        val json = JSONObject(execute("POST", buildUrl("/api/auth/qr/start"), body))
        return QrStart(
            token = json.optString("token"),
            nonce = json.optString("nonce"),
            expiresAt = json.optString("expiresAt"),
            imageUrl = json.optString("imageUrl"),
        )
    }

    fun qrStatus(token: String, nonce: String): QrStatus {
        val json = getJson("/api/auth/qr/status", listOf("token" to token, "nonce" to nonce))
        val account = json.optJSONObject("account")
        return QrStatus(
            status = json.optString("status"),
            sessionToken = json.nullableString("sessionToken"),
            accountName = account?.optString("name") ?: "",
            profiles = parseProfiles(json.optJSONArray("profiles")),
        )
    }

    fun getAccountMe(): AccountMe {
        val json = getJson("/api/account/me")
        val account = json.optJSONObject("account") ?: JSONObject()
        val profiles = parseProfiles(json.optJSONArray("profiles"))
        val name = account.optString("name")
        if (name.isEmpty() && profiles.isEmpty()) {
            throw ApiException(401, "NO_AUTENTICADO", "La sesión de la cuenta venció. Vuelve a vincular la TV.")
        }
        return AccountMe(
            name = name,
            daysLeft = if (account.has("daysLeft") && !account.isNull("daysLeft")) account.optInt("daysLeft") else null,
            expired = account.optBoolean("expired", false),
            profiles = profiles,
        )
    }

    fun verifyPin(username: String, pin: String): Boolean {
        val body = JSONObject()
        body.put("username", username)
        body.put("pin", pin)
        execute("POST", buildUrl("/api/auth/verify-pin"), body)
        return true
    }

    fun getContinue(): List<CatalogItem> {
        val json = getJson("/api/continue")
        return parseItems(json.optJSONArray("items"))
    }

    fun getTitle(id: String): TitleDetail {
        val json = getJson("/api/title/${enc(id)}")
        val genres = mutableListOf<String>()
        json.optJSONArray("genres")?.let { array ->
            for (index in 0 until array.length()) {
                val genre = array.optJSONObject(index) ?: continue
                val name = genre.optString("name")
                if (name.isNotEmpty()) genres.add(name)
            }
        }
        val seasons = mutableListOf<SeasonItem>()
        json.optJSONArray("seasons")?.let { seasonArray ->
            for (s in 0 until seasonArray.length()) {
                val season = seasonArray.optJSONObject(s) ?: continue
                val episodes = mutableListOf<EpisodeItem>()
                season.optJSONArray("episodes")?.let { episodeArray ->
                    for (e in 0 until episodeArray.length()) {
                        val ep = episodeArray.optJSONObject(e) ?: continue
                        episodes.add(
                            EpisodeItem(
                                id = ep.optString("id"),
                                seasonNumber = ep.optInt("seasonNumber", 0),
                                episodeNumber = ep.optInt("episodeNumber", 0),
                                name = ep.optString("name"),
                                overview = ep.optString("overview"),
                                runtime = ep.optInt("runtime", 0),
                                stillUrl = ep.nullableString("stillUrl"),
                            ),
                        )
                    }
                }
                seasons.add(
                    SeasonItem(
                        seasonNumber = season.optInt("seasonNumber", 0),
                        name = season.optString("name"),
                        episodes = episodes,
                    ),
                )
            }
        }
        return TitleDetail(
            id = json.optString("id"),
            type = json.optString("type"),
            title = json.optString("title"),
            year = json.nullableInt("year"),
            posterUrl = json.nullableString("posterUrl"),
            backdropUrl = json.nullableString("backdropUrl"),
            overview = json.optString("overview"),
            runtime = json.optInt("runtime", 0),
            voteAverage = json.optDouble("voteAverage", 0.0),
            originalTitle = json.optString("originalTitle"),
            releaseDate = json.optString("releaseDate"),
            tagline = json.optString("tagline"),
            imdbId = json.nullableString("imdbId"),
            genres = genres,
            seasonCount = json.optInt("seasonCount", 0),
            episodeCount = json.optInt("episodeCount", 0),
            trailerUrl = json.nullableString("trailerUrl"),
            seasons = seasons,
        )
    }

    fun getReleases(titleId: String, episodeId: String?, preferredAudio: List<String>): ReleasesResponse {
        val params = mutableListOf<Pair<String, String>>()
        if (!episodeId.isNullOrEmpty()) params.add("episodeId" to episodeId)
        if (preferredAudio.isNotEmpty()) params.add("preferredAudio" to preferredAudio.joinToString(","))
        val json = getJson("/api/title/${enc(titleId)}/releases", params)
        val releases = mutableListOf<ReleaseItem>()
        json.optJSONArray("releases")?.let { array ->
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val audio = item.optJSONObject("audio") ?: JSONObject()
                releases.add(
                    ReleaseItem(
                        id = item.optString("id"),
                        provider = item.optString("provider"),
                        quality = item.optString("quality"),
                        sizeBytes = item.optLong("sizeBytes", 0L),
                        seeders = item.optInt("seeders", 0),
                        audio = AudioInfo(
                            language = audio.optString("language"),
                            label = audio.optString("label"),
                            confidence = audio.optString("confidence"),
                            source = audio.optString("source"),
                            verified = audio.optBoolean("verified", false),
                            hasSpanishAudio = audio.optBoolean("hasSpanishAudio", false),
                            flags = audio.stringList("flags"),
                            note = audio.optString("note"),
                        ),
                        etaSeconds = item.optInt("etaSeconds", 0),
                        etaRawSeconds = item.optDouble("etaRawSeconds", 0.0),
                        etaSource = item.optString("etaSource", "estimated"),
                        cached = item.optBoolean("cached", false),
                        releaseName = item.optString("releaseName"),
                        filename = item.optString("filename"),
                    ),
                )
            }
        }
        val status = json.optJSONObject("indexerStatus")
        return ReleasesResponse(
            titleId = json.optString("titleId"),
            episodeId = json.nullableString("episodeId"),
            provider = json.optString("provider"),
            indexedAt = json.nullableString("indexedAt"),
            indexerMessage = status?.nullableString("message"),
            releases = releases,
        )
    }

    fun play(
        titleId: String,
        releaseId: String?,
        episodeId: String?,
        preferredAudio: List<String>,
        client: String = "android",
        preferProvider: String? = null,
        preferQuality: String? = null,
        preferAudioLanguage: String? = null,
    ): PlayResponse {
        val body = JSONObject()
        body.put("titleId", titleId)
        if (!releaseId.isNullOrEmpty()) body.put("releaseId", releaseId)
        if (!episodeId.isNullOrEmpty()) body.put("episodeId", episodeId)
        body.put("client", client)
        if (preferredAudio.isNotEmpty()) body.put("preferredAudio", JSONArray(preferredAudio))
        if (!preferProvider.isNullOrEmpty()) body.put("preferProvider", preferProvider)
        if (!preferQuality.isNullOrEmpty()) body.put("preferQuality", preferQuality)
        if (!preferAudioLanguage.isNullOrEmpty()) body.put("preferAudioLanguage", preferAudioLanguage)
        val text = execute("POST", buildUrl("/api/play"), body)
        val json = JSONObject(text)
        val release = json.optJSONObject("release") ?: JSONObject()
        val audio = release.optJSONObject("audio") ?: JSONObject()
        return PlayResponse(
            playId = json.optString("playId"),
            titleId = json.optString("titleId"),
            episodeId = json.nullableString("episodeId"),
            releaseId = json.optString("releaseId"),
            release = PlayRelease(
                id = release.optString("id"),
                provider = release.optString("provider"),
                quality = release.optString("quality"),
                sizeBytes = release.optLong("sizeBytes", 0L),
                seeders = release.optInt("seeders", 0),
                audio = AudioInfo(
                    language = audio.optString("language"),
                    label = audio.optString("label"),
                    confidence = audio.optString("confidence"),
                    source = audio.optString("source"),
                    verified = audio.optBoolean("verified", false),
                    hasSpanishAudio = audio.optBoolean("hasSpanishAudio", false),
                    flags = audio.stringList("flags"),
                    note = audio.optString("note"),
                ),
                filename = release.optString("filename"),
            ),
            streamUrl = json.optString("streamUrl"),
            hlsUrl = json.nullableString("hlsUrl"),
            etaSeconds = json.optInt("etaSeconds", 0),
            etaRawSeconds = json.optDouble("etaRawSeconds", 0.0),
            etaSource = json.optString("etaSource", "estimated"),
            cached = json.optBoolean("cached", false),
            trailerUrl = json.nullableString("trailerUrl"),
            trailerCached = json.optBoolean("trailerCached", false),
            durationSeconds = json.optDouble("durationSeconds", 0.0),
            fileSizeBytes = json.optLong("fileSizeBytes", 0L),
        )
    }

    fun stopPlay(playId: String) {
        try {
            execute("POST", buildUrl("/api/play/${enc(playId)}/stop"), JSONObject())
        } catch (_: ApiException) {
            // La sesión pudo haberse cerrado ya; no es un error para el cliente.
        }
    }

    fun heartbeatPlay(playId: String) {
        execute("POST", buildUrl("/api/play/${enc(playId)}/heartbeat"), JSONObject())
    }

    fun getResume(titleId: String, episodeId: String?): ResumeResponse {
        val params = mutableListOf("titleId" to titleId)
        if (!episodeId.isNullOrEmpty()) params.add("episodeId" to episodeId)
        val json = getJson("/api/resume", params)
        val resume = json.optJSONObject("resume")
        return ResumeResponse(
            episodeId = json.nullableString("episodeId"),
            resume = resume?.let {
                ResumeInfo(
                    positionSeconds = it.optDouble("positionSeconds", 0.0),
                    durationSeconds = it.optDouble("durationSeconds", 0.0),
                )
            },
        )
    }

    fun saveResume(titleId: String, episodeId: String?, positionSeconds: Double, durationSeconds: Double) {
        if (positionSeconds < 0 || durationSeconds <= 0) return
        val body = JSONObject()
        body.put("titleId", titleId)
        if (!episodeId.isNullOrEmpty()) body.put("episodeId", episodeId)
        body.put("positionSeconds", positionSeconds)
        body.put("durationSeconds", durationSeconds)
        execute("PUT", buildUrl("/api/resume"), body)
    }

    fun getSubtitles(titleId: String, episodeId: String?): SubtitleList {
        val params = mutableListOf<Pair<String, String>>()
        if (!episodeId.isNullOrEmpty()) params.add("episodeId" to episodeId)
        val json = getJson("/api/subtitles/${enc(titleId)}", params)
        val tracks = mutableListOf<SubtitleTrack>()
        json.optJSONArray("tracks")?.let { array ->
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                tracks.add(
                    SubtitleTrack(
                        id = item.optString("id"),
                        language = item.optString("language"),
                        label = item.optString("label"),
                        url = item.optString("url"),
                    ),
                )
            }
        }
        return SubtitleList(
            configured = json.optBoolean("configured", false),
            tracks = tracks,
        )
    }

    companion object {
        const val DEFAULT_SERVER = "http://192.168.68.105:8787"
    }
}
