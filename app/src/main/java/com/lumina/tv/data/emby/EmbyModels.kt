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
data class EmbyItemsResponse(
    @SerialName("Items") val items: List<EmbyItem> = emptyList(),
    @SerialName("TotalRecordCount") val totalRecordCount: Int = 0
)

@Serializable
data class EmbyItem(
    @SerialName("Id") val id: String,
    @SerialName("Name") val name: String = "",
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
    @SerialName("Genres") val genres: List<String> = emptyList()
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
    @SerialName("IsDefault") val isDefault: Boolean = false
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
data class DiscoveredServer(
    @SerialName("Address") val address: String = "",
    @SerialName("Id") val id: String = "",
    @SerialName("Name") val name: String = ""
)

data class ServerSession(
    val serverUrl: String,
    val serverName: String,
    val userId: String,
    val username: String,
    val accessToken: String,
    val deviceId: String
)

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
