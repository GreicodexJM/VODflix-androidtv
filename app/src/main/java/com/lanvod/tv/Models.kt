package com.lanvod.tv

import java.util.Locale

data class CatalogItem(
    val id: String,
    val type: String,
    val title: String,
    val year: Int?,
    val posterUrl: String?,
    val backdropUrl: String?,
    val overview: String,
    val runtime: Int,
    val voteAverage: Double,
    val episode: EpisodeItem? = null,
    val progressPercent: Int = 0,
    val continueStatus: String? = null,
)

data class ProfileSummary(
    val id: Int,
    val username: String,
    val role: String,
    val maxRating: String,
    val hasPin: Boolean,
)

data class QrStart(
    val token: String,
    val nonce: String,
    val expiresAt: String,
    val imageUrl: String,
)

data class QrStatus(
    val status: String,
    val sessionToken: String?,
    val accountName: String,
    val profiles: List<ProfileSummary>,
)

data class AccountMe(
    val name: String,
    val daysLeft: Int?,
    val expired: Boolean,
    val profiles: List<ProfileSummary>,
)

data class CollectionDef(val key: String, val name: String)

val APP_COLLECTIONS = listOf(
    CollectionDef("netflix", "Netflix"),
    CollectionDef("disney", "Disney+"),
    CollectionDef("max", "HBO Max"),
    CollectionDef("prime", "Prime Video"),
    CollectionDef("paramount", "Paramount+"),
    CollectionDef("appletv", "Apple TV+"),
    CollectionDef("anime", "Anime"),
    CollectionDef("kdrama", "Dramas coreanos"),
    CollectionDef("jdrama", "Dramas japoneses"),
    CollectionDef("cdrama", "Dramas chinos"),
    CollectionDef("documentales", "Documentales"),
    CollectionDef("cine_latino", "Cine latino"),
    CollectionDef("top_rated", "Mejor valoradas"),
    CollectionDef("kids", "Niños"),
    CollectionDef("adult", "Adultos (+18)"),
)

data class CatalogPage(
    val page: Int,
    val pageSize: Int,
    val totalPages: Int,
    val totalResults: Int,
    val results: List<CatalogItem>,
)

data class EpisodeItem(
    val id: String,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val name: String,
    val overview: String,
    val runtime: Int,
    val stillUrl: String?,
)

data class SeasonItem(
    val seasonNumber: Int,
    val name: String,
    val episodes: List<EpisodeItem>,
)

data class TrailerItem(
    val key: String,
    val name: String,
    val language: String,
    val selected: Boolean,
)

data class TitleDetail(
    val id: String,
    val type: String,
    val title: String,
    val year: Int?,
    val posterUrl: String?,
    val backdropUrl: String?,
    val overview: String,
    val runtime: Int,
    val voteAverage: Double,
    val originalTitle: String,
    val releaseDate: String,
    val tagline: String,
    val imdbId: String?,
    val genres: List<String>,
    val seasonCount: Int,
    val episodeCount: Int,
    val trailerUrl: String?,
    val seasons: List<SeasonItem>,
)

data class AudioInfo(
    val language: String,
    val label: String,
    val confidence: String,
    val source: String,
    val verified: Boolean,
    val hasSpanishAudio: Boolean,
    val flags: List<String>,
    val note: String,
)

data class ReleaseItem(
    val id: String,
    val provider: String,
    val quality: String,
    val sizeBytes: Long,
    val seeders: Int,
    val audio: AudioInfo,
    val etaSeconds: Int,
    val etaRawSeconds: Double,
    val etaSource: String,
    val cached: Boolean,
    val releaseName: String,
    val filename: String,
)

data class ReleasesResponse(
    val titleId: String,
    val episodeId: String?,
    val provider: String,
    val indexedAt: String?,
    val indexerMessage: String?,
    val releases: List<ReleaseItem>,
)

data class PlayRelease(
    val id: String,
    val provider: String,
    val quality: String,
    val sizeBytes: Long,
    val seeders: Int,
    val audio: AudioInfo,
    val filename: String,
)

data class PlayResponse(
    val playId: String,
    val titleId: String,
    val episodeId: String?,
    val releaseId: String,
    val release: PlayRelease,
    val streamUrl: String,
    val hlsUrl: String?,
    val etaSeconds: Int,
    val etaRawSeconds: Double,
    val etaSource: String,
    val cached: Boolean,
    val trailerUrl: String?,
    val trailerCached: Boolean,
    val durationSeconds: Double,
    val fileSizeBytes: Long,
)

data class SubtitleTrack(
    val id: String,
    val language: String,
    val label: String,
    val url: String,
)

data class SubtitleList(
    val configured: Boolean,
    val tracks: List<SubtitleTrack>,
)

data class ResumeInfo(
    val positionSeconds: Double,
    val durationSeconds: Double,
)

data class ResumeResponse(
    val episodeId: String?,
    val resume: ResumeInfo?,
)

data class HealthResponse(
    val status: String,
    val version: String,
)

class ApiException(
    val statusCode: Int,
    val code: String,
    message: String,
) : Exception(message)

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "—"
    val gb = bytes / 1024.0 / 1024.0 / 1024.0
    return if (gb >= 1.0) {
        String.format(Locale.US, "%.2f GB", gb)
    } else {
        String.format(Locale.US, "%.0f MB", bytes / 1024.0 / 1024.0)
    }
}

fun formatRuntime(minutes: Int): String = if (minutes > 0) "$minutes min" else ""

fun audioPreferenceMatches(audio: AudioInfo, preference: String): Boolean {
    return when (preference) {
        "latino" -> audio.language == "es-MX" || audio.flags.contains("latino") || audio.flags.contains("bandera_latam") || audio.label.contains("latino", ignoreCase = true)
        "castellano" -> audio.language == "es-ES" || audio.flags.contains("castellano") || audio.label.contains("castellano", ignoreCase = true)
        "espanol" -> audio.language == "es-MX" || audio.language == "es-ES" || audio.hasSpanishAudio
        else -> true
    }
}

fun preferredAudioSettingLabel(preference: String): String = when (preference) {
    "latino" -> "Español latino (es-MX)"
    "castellano" -> "Castellano (es-ES)"
    "espanol" -> "Español latino o castellano"
    else -> "Sin preferencia"
}
