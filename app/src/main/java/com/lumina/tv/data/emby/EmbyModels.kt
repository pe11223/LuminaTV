package com.lumina.tv.data.emby

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

const val TICKS_PER_SECOND: Long = 10_000_000L

fun ticksToSeconds(ticks: Long?): Double =
    if (ticks == null || ticks <= 0L) 0.0 else ticks.toDouble() / TICKS_PER_SECOND

fun secondsToTicks(seconds: Double): Long =
    if (seconds <= 0.0 || seconds.isNaN()) 0L else (seconds * TICKS_PER_SECOND).toLong()

fun formatDuration(seconds: Double): String {
    val total = seconds.toLong().coerceAtLeast(0L)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

@Serializable
data class AuthRequest(
    @SerialName("Username") val username: String,
    @SerialName("Pw") val pw: String
)

@Serializable
data class AuthResponse(
    @SerialName("User") val user: UserDto,
    @SerialName("AccessToken") val accessToken: String,
    @SerialName("ServerId") val serverId: String = ""
)

@Serializable
data class UserDto(
    @SerialName("Id") val id: String,
    @SerialName("Name") val name: String = ""
)

@Serializable
data class MediaFilters(
    @SerialName("Genres") val genres: List<String> = emptyList(),
    @SerialName("Tags") val tags: List<String> = emptyList()
)

@Serializable
data class EmbyItemsResponse(
    @SerialName("Items") val items: List<EmbyItem> = emptyList(),
    @SerialName("TotalRecordCount") val totalRecordCount: Int = 0
)

@Serializable
data class EmbyItem(
    @SerialName("Id") val id: String,
    @SerialName("Name") val name: String = "",
    @SerialName("OriginalTitle") val originalTitle: String? = null,
    @SerialName("Type") val type: String = "",
    @SerialName("Overview") val overview: String? = null,
    @SerialName("ProductionYear") val productionYear: Int? = null,
    @SerialName("CommunityRating") val communityRating: Double? = null,
    @SerialName("RunTimeTicks") val runTimeTicks: Long? = null,
    @SerialName("SeriesId") val seriesId: String? = null,
    @SerialName("SeriesName") val seriesName: String? = null,
    @SerialName("SeasonId") val seasonId: String? = null,
    @SerialName("ParentIndexNumber") val parentIndexNumber: Int? = null,
    @SerialName("IndexNumber") val indexNumber: Int? = null,
    @SerialName("CollectionType") val collectionType: String? = null,
    @SerialName("ImageTags") val imageTags: Map<String, String> = emptyMap(),
    @SerialName("BackdropImageTags") val backdropImageTags: List<String> = emptyList(),
    @SerialName("SeriesPrimaryImageTag") val seriesPrimaryImageTag: String? = null,
    @SerialName("ParentBackdropItemId") val parentBackdropItemId: String? = null,
    @SerialName("ParentBackdropImageTags") val parentBackdropImageTags: List<String> = emptyList(),
    @SerialName("UserData") val userData: UserData? = null,
    @SerialName("MediaSources") val mediaSources: List<MediaSource> = emptyList(),
    @SerialName("Genres") val genres: List<String> = emptyList(),
    @SerialName("Tags") val tags: List<String> = emptyList(),
    @SerialName("Chapters") val chapters: List<EmbyChapter> = emptyList()
) {
    val episodeBadge: String?
        get() {
            val s = parentIndexNumber
            val e = indexNumber
            return when {
                s != null && e != null -> "S%02dE%02d".format(s, e)
                e != null -> "E%02d".format(e)
                else -> null
            }
        }

    val displayTitle: String
        get() = if (type == "Episode" && !seriesName.isNullOrBlank()) {
            seriesName
        } else {
            name
        }

    val displaySubtitle: String?
        get() = if (type == "Episode") {
            listOfNotNull(episodeBadge, name.takeIf { it.isNotBlank() }).joinToString(" · ")
        } else {
            productionYear?.toString()
        }

    val progressFraction: Float
        get() {
            val pos = userData?.playbackPositionTicks ?: 0L
            val dur = runTimeTicks ?: 0L
            if (dur <= 0L || pos <= 0L) return 0f
            return (pos.toDouble() / dur.toDouble()).toFloat().coerceIn(0f, 1f)
        }

    val mediaBadges: List<String>
        get() {
            val source = mediaSources.firstOrNull() ?: return emptyList()
            val out = mutableListOf<String>()
            val video = source.mediaStreams.firstOrNull { it.type == "Video" }
            if (video != null) {
                val h = video.height ?: 0
                val w = video.width ?: 0
                when {
                    w >= 3500 || h >= 2000 -> out.add("4K")
                    w >= 1800 || h >= 1000 -> out.add("1080P")
                    h >= 700 -> out.add("720P")
                }
                video.codec?.uppercase()?.let { out.add(it) }
            }
            val audio = source.mediaStreams.firstOrNull { it.type == "Audio" }
            if (audio?.codec != null) out.add(audio.codec.uppercase())
            val subCodecs = source.mediaStreams
                .filter { it.type == "Subtitle" && !it.codec.isNullOrBlank() }
                .map { it.codec!!.uppercase().replace("SUBRIP", "SRT") }
                .distinct()
            if (subCodecs.isNotEmpty()) out.add(subCodecs.first())
            return out
        }

    val primaryBackdropTarget: Pair<String, String>?
        get() = when {
            backdropImageTags.isNotEmpty() -> id to backdropImageTags.first()
            !parentBackdropItemId.isNullOrBlank() && parentBackdropImageTags.isNotEmpty() ->
                parentBackdropItemId to parentBackdropImageTags.first()
            imageTags.containsKey("Primary") -> id to imageTags.getValue("Primary")
            else -> null
        }
}

@Serializable
data class UserData(
    @SerialName("PlaybackPositionTicks") val playbackPositionTicks: Long = 0L,
    @SerialName("Played") val played: Boolean = false,
    @SerialName("IsFavorite") val isFavorite: Boolean = false
)

@Serializable
data class MediaSource(
    @SerialName("Id") val id: String,
    @SerialName("Name") val name: String = "",
    @SerialName("Container") val container: String = "",
    @SerialName("Size") val size: Long? = null,
    @SerialName("Bitrate") val bitrate: Long? = null,
    @SerialName("RunTimeTicks") val runTimeTicks: Long? = null,
    @SerialName("MediaStreams") val mediaStreams: List<MediaStream> = emptyList()
)

@Serializable
data class MediaStream(
    @SerialName("Index") val index: Int = 0,
    @SerialName("Type") val type: String = "",
    @SerialName("Codec") val codec: String? = null,
    @SerialName("Language") val language: String? = null,
    @SerialName("DisplayTitle") val displayTitle: String? = null,
    @SerialName("Title") val title: String? = null,
    @SerialName("Width") val width: Int? = null,
    @SerialName("Height") val height: Int? = null,
    @SerialName("Channels") val channels: Int? = null,
    @SerialName("IsDefault") val isDefault: Boolean = false,
    @SerialName("IsExternal") val isExternal: Boolean = false,
    @SerialName("DeliveryUrl") val deliveryUrl: String? = null
)

@Serializable
data class PlaybackInfoResponse(
    @SerialName("MediaSources") val mediaSources: List<MediaSource> = emptyList(),
    @SerialName("PlaySessionId") val playSessionId: String? = null
)

@Serializable
data class PlaybackStartBody(
    @SerialName("ItemId") val itemId: String,
    @SerialName("MediaSourceId") val mediaSourceId: String? = null,
    @SerialName("PlaySessionId") val playSessionId: String,
    @SerialName("PositionTicks") val positionTicks: Long = 0L,
    @SerialName("PlayMethod") val playMethod: String = "DirectStream",
    @SerialName("CanSeek") val canSeek: Boolean = true,
    @SerialName("IsPaused") val isPaused: Boolean = false
)

@Serializable
data class PlaybackProgressBody(
    @SerialName("ItemId") val itemId: String,
    @SerialName("MediaSourceId") val mediaSourceId: String? = null,
    @SerialName("PlaySessionId") val playSessionId: String,
    @SerialName("PositionTicks") val positionTicks: Long = 0L,
    @SerialName("PlayMethod") val playMethod: String = "DirectStream",
    @SerialName("CanSeek") val canSeek: Boolean = true,
    @SerialName("IsPaused") val isPaused: Boolean = false,
    @SerialName("EventName") val eventName: String = "timeupdate"
)

@Serializable
data class PlaybackStopBody(
    @SerialName("ItemId") val itemId: String,
    @SerialName("MediaSourceId") val mediaSourceId: String? = null,
    @SerialName("PlaySessionId") val playSessionId: String,
    @SerialName("PositionTicks") val positionTicks: Long = 0L
)

@Serializable
data class PublicServerInfo(
    @SerialName("ProductName") val productName: String = "",
    @SerialName("ServerName") val serverName: String = "",
    @SerialName("Version") val version: String = ""
)

@Serializable
data class DiscoveredServer(
    @SerialName("Address") val address: String = "",
    @SerialName("Id") val id: String = "",
    @SerialName("Name") val name: String = "",
    val serverType: String = "emby"
)

@Serializable
data class ServerSession(
    val serverUrl: String,
    val serverName: String,
    val userId: String,
    val username: String,
    val accessToken: String,
    val deviceId: String,
    val serverType: String = "emby"
) {
    val sessionKey: String
        get() = "$serverType|${serverUrl.trimEnd('/').lowercase()}|$userId"
}

fun deduplicateResumeItems(items: List<EmbyItem>): List<EmbyItem> {
    val result = mutableListOf<EmbyItem>()
    val indexByKey = HashMap<String, Int>()
    for (item in items) {
        val key = when {
            item.type == "Episode" && !item.seriesName.isNullOrBlank() && item.indexNumber != null ->
                "ep|${item.seriesName.trim().lowercase()}|${item.parentIndexNumber ?: 0}|${item.indexNumber}"
            item.type == "Episode" ->
                "ep|${item.seriesId.orEmpty()}|${item.parentIndexNumber ?: 0}|${item.indexNumber ?: -1}|${item.name.trim().lowercase()}"
            else ->
                "item|${item.type}|${item.name.trim().lowercase()}|${item.productionYear ?: 0}"
        }
        val existingIdx = indexByKey[key]
        if (existingIdx == null) {
            indexByKey[key] = result.size
            result.add(item)
        } else {
            val existingPos = result[existingIdx].userData?.playbackPositionTicks ?: 0L
            val newPos = item.userData?.playbackPositionTicks ?: 0L
            if (newPos > existingPos) {
                result[existingIdx] = item
            }
        }
    }
    return result
}

@Serializable
data class EmbyChapter(
    @SerialName("StartPositionTicks") val startPositionTicks: Long = 0L,
    @SerialName("Name") val name: String? = null,
    @SerialName("MarkerType") val markerType: String? = null
)

data class SkipMarkers(
    val introStartSec: Double? = null,
    val introEndSec: Double? = null,
    val creditsStartSec: Double? = null,
    val fromEmbyMarkers: Boolean = false
)

private val INTRO_NAME_REGEX = Regex("(?i)\\b(op|opening|intro)\\b|片头|主題歌|主题曲")
private val OUTRO_NAME_REGEX = Regex("(?i)\\b(ed|ending|credits|outro)\\b|片尾")

fun resolveSkipMarkers(
    chapters: List<EmbyChapter>,
    durationSec: Double,
    fallbackIntroSec: Int,
    fallbackOutroSec: Int
): SkipMarkers {
    val sorted = chapters.sortedBy { it.startPositionTicks }
    var introStart: Double? = null
    var introEnd: Double? = null
    var creditsStart: Double? = null

    for (ch in sorted) {
        val sec = ticksToSeconds(ch.startPositionTicks)
        when (ch.markerType?.lowercase()) {
            "introstart" -> if (introStart == null) introStart = sec
            "introend" -> if (introEnd == null) introEnd = sec
            "creditsstart" -> if (creditsStart == null) creditsStart = sec
        }
    }

    if (introStart == null || introEnd == null) {
        for (i in sorted.indices) {
            val ch = sorted[i]
            val name = ch.name?.trim().orEmpty()
            if (name.isEmpty()) continue
            val sec = ticksToSeconds(ch.startPositionTicks)
            if (introEnd == null && sec <= maxOf(durationSec * 0.4, 300.0) && INTRO_NAME_REGEX.containsMatchIn(name)) {
                val nextSec = sorted.getOrNull(i + 1)?.let { ticksToSeconds(it.startPositionTicks) }
                if (nextSec != null && nextSec - sec in 30.0..180.0) {
                    introStart = sec
                    introEnd = nextSec
                }
            }
        }
    }

    if (creditsStart == null && durationSec > 180.0) {
        for (ch in sorted) {
            val name = ch.name?.trim().orEmpty()
            if (name.isEmpty()) continue
            val sec = ticksToSeconds(ch.startPositionTicks)
            if (sec >= durationSec * 0.7 && OUTRO_NAME_REGEX.containsMatchIn(name)) {
                creditsStart = sec
                break
            }
        }
    }

    val hasEmby = (introEnd != null) || (creditsStart != null)
    val finalIntroStart = introStart ?: if (introEnd != null) 0.0 else if (fallbackIntroSec > 0) 0.0 else null
    val finalIntroEnd = introEnd ?: if (fallbackIntroSec > 0) fallbackIntroSec.toDouble() else null
    val finalCreditsStart = creditsStart ?: if (fallbackOutroSec > 0 && durationSec > fallbackOutroSec + 60.0) {
        durationSec - fallbackOutroSec
    } else null

    return SkipMarkers(
        introStartSec = finalIntroStart,
        introEndSec = finalIntroEnd,
        creditsStartSec = finalCreditsStart,
        fromEmbyMarkers = hasEmby
    )
}

private fun seasonSortKey(seasonNumber: Int?): Int = when {
    seasonNumber == null -> 9_999
    seasonNumber <= 0 -> 10_000 + kotlin.math.abs(seasonNumber)
    else -> seasonNumber
}

fun sortSeriesSeasons(seasons: List<EmbyItem>): List<EmbyItem> =
    seasons.sortedWith(compareBy({ seasonSortKey(it.indexNumber) }, { it.name }))

fun sortSeriesEpisodes(episodes: List<EmbyItem>): List<EmbyItem> =
    episodes.sortedWith(
        compareBy(
            { seasonSortKey(it.parentIndexNumber) },
            { it.indexNumber ?: Int.MAX_VALUE },
            { it.name }
        )
    )

fun pickInitialSeasonId(
    seasons: List<EmbyItem>,
    allEpisodes: List<EmbyItem>,
    preferredSeasonId: String? = null
): String? {
    if (!preferredSeasonId.isNullOrBlank() &&
        (seasons.any { it.id == preferredSeasonId } || allEpisodes.any { it.seasonId == preferredSeasonId })
    ) {
        return preferredSeasonId
    }
    val inProgress = allEpisodes.firstOrNull {
        (it.userData?.playbackPositionTicks ?: 0L) > 0L &&
            !(it.userData?.played ?: false) &&
            !it.seasonId.isNullOrBlank()
    }
    if (inProgress != null) return inProgress.seasonId
    val firstUnwatched = allEpisodes.firstOrNull {
        !(it.userData?.played ?: false) &&
            (it.parentIndexNumber ?: 0) >= 1 &&
            !it.seasonId.isNullOrBlank()
    } ?: allEpisodes.firstOrNull {
        !(it.userData?.played ?: false) && !it.seasonId.isNullOrBlank()
    }
    if (firstUnwatched != null) return firstUnwatched.seasonId
    return sortSeriesSeasons(seasons).firstOrNull()?.id
        ?: allEpisodes.firstOrNull { !it.seasonId.isNullOrBlank() }?.seasonId
}
