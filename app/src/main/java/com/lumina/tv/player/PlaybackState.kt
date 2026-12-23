package com.lumina.tv.player

data class ExternalSubtitle(
    val url: String,
    val mimeType: String,
    val lang: String?,
    val label: String,
    val isDefault: Boolean = false
)

data class TrackInfo(
    val id: String,
    val type: String, // "audio" or "sub"
    val lang: String,
    val title: String,
    val codec: String,
    val selected: Boolean
) {
    val displayLabel: String
        get() {
            val langName = when (lang.lowercase()) {
                "chi", "zho", "zh", "chs", "sc", "zh-cn", "zh-hans" -> "简体中文"
                "cht", "tc", "zh-tw", "zh-hk", "zh-hant" -> "繁体中文"
                "jpn", "ja" -> "日语"
                "eng", "en" -> "英语"
                "kor", "ko" -> "韩语"
                "" -> ""
                else -> lang.uppercase()
            }
            val parts = listOfNotNull(
                title.takeIf { it.isNotBlank() },
                langName.takeIf { it.isNotBlank() && !title.contains(it, ignoreCase = true) },
                codec.uppercase().replace("SUBRIP", "SRT").takeIf { it.isNotBlank() }
            )
            return parts.joinToString(" · ").ifBlank { "轨道 #$id" }
        }
}

data class PlaybackProgress(
    val positionSec: Double = 0.0,
    val durationSec: Double = 0.0,
    val bufferedAheadSec: Double = 0.0,
    val networkSpeedBytesPerSec: Long = 0L
)

data class PlaybackState(
    val engineName: String = "Media3",
    val isReady: Boolean = false,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = true,
    val speed: Double = 1.0,
    val hwdecMode: String = "mediacodec-surface",
    val hwdecCurrent: String = "",
    val videoCodec: String = "",
    val resolution: String = "",
    val droppedFrames: Int = 0,
    val assRenderMode: String = "opengl",
    val audioTracks: List<TrackInfo> = emptyList(),
    val subtitleTracks: List<TrackInfo> = emptyList(),
    val activeAudioId: String = "auto",
    val activeSubId: String = "auto",
    val topSubtitleLines: List<String> = emptyList(),
    val subtitleLines: List<String> = emptyList(),
    val subScale: Double = 1.0,
    val subDelaySec: Double = 0.0,
    val endedEof: Boolean = false,
    val errorMessage: String? = null
) {
    val isHwDecEnabled: Boolean
        get() = hwdecMode != "no"
}

private val ASS_VECTOR_CHARS_REGEX = Regex("^[mMlLbBsSpPcCn\\s0-9.,+-]+$")
private val ASS_VECTOR_CMD_REGEX = Regex("\\bm\\s+[-+0-9.,]+\\s+[-+0-9.,]+\\s+[lbs]\\b", RegexOption.IGNORE_CASE)
private val HORIZONTAL_WHITESPACE_REGEX = Regex("[\\t ]+")

fun cleanAndDeduplicateSubtitleLines(rawCueTexts: List<String>): List<String> {
    val seen = LinkedHashSet<String>()
    val result = mutableListOf<String>()
    for (raw in rawCueTexts) {
        val lines = raw.replace("\r", "").replace("\u200B", "").split('\n')
        for (line in lines) {
            val cleaned = line.trim()
            if (cleaned.isEmpty()) continue
            if (ASS_VECTOR_CHARS_REGEX.matches(cleaned) && ASS_VECTOR_CMD_REGEX.containsMatchIn(cleaned)) {
                continue
            }
            val key = cleaned.replace(HORIZONTAL_WHITESPACE_REGEX, " ")
            if (seen.add(key)) {
                result.add(cleaned)
            }
        }
    }
    return result
}

fun formatNetworkSpeed(bytesPerSec: Long): String {
    val safe = bytesPerSec.coerceAtLeast(0L)
    return when {
        safe >= 10L * 1024L * 1024L -> "%.1f MB/s".format(java.util.Locale.US, safe / (1024.0 * 1024.0))
        safe >= 1024L * 1024L -> "%.2f MB/s".format(java.util.Locale.US, safe / (1024.0 * 1024.0))
        safe >= 1024L -> "%.0f KB/s".format(java.util.Locale.US, safe / 1024.0)
        safe > 0L -> "$safe B/s"
        else -> "0 KB/s"
    }
}
