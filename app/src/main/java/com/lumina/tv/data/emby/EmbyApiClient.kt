package com.lumina.tv.data.emby

import com.lumina.tv.player.ExternalSubtitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

data class ClientIdentityProfile(
    val id: String,
    val displayName: String,
    val clientName: String,
    val version: String,
    val userAgent: String
)

class EmbyApiClient(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()
) : MediaServerClient {
    override var clientIdentity: String = "lumina"

    val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        encodeDefaults = true
    }

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    @Volatile
    private var cachedCatalogKey: String? = null
    @Volatile
    private var cachedCatalogTimeMs: Long = 0L
    @Volatile
    private var cachedCatalogItems: List<EmbyItem> = emptyList()

    override fun clearSearchCatalogCache() {
        cachedCatalogKey = null
        cachedCatalogTimeMs = 0L
        cachedCatalogItems = emptyList()
    }

    private fun activeProfile(): ClientIdentityProfile = profileFor(clientIdentity)

    private fun authHeader(deviceId: String, token: String? = null): String {
        val profile = activeProfile()
        val base = """MediaBrowser Client="${profile.clientName}", Device="Android TV", DeviceId="$deviceId", Version="${profile.version}""""
        return if (token.isNullOrBlank()) base else """$base, Token="$token""""
    }

    override suspend fun authenticateByName(
        rawServerUrl: String,
        username: String,
        password: String,
        deviceId: String
    ): Result<ServerSession> = withContext(Dispatchers.IO) {
        runCatching {
            val baseUrl = normalizeServerUrl(rawServerUrl)
            val body = json.encodeToString(AuthRequest(username.trim(), password))
                .toRequestBody(jsonMediaType)
            val req = Request.Builder()
                .url("$baseUrl/emby/Users/AuthenticateByName")
                .header("User-Agent", activeProfile().userAgent)
                .header("X-Emby-Authorization", authHeader(deviceId))
                .post(body)
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val hint = when (resp.code) {
                        401 -> "用户名或密码错误"
                        403 -> "访问被拒绝 (403)"
                        404 -> "未找到 Emby 接口，请检查地址与端口"
                        else -> "连接失败 (HTTP ${resp.code})"
                    }
                    throw IOException(hint)
                }
                val payload = resp.body?.string() ?: throw IOException("空响应")
                val auth = json.decodeFromString<AuthResponse>(payload)
                ServerSession(
                    serverUrl = baseUrl,
                    serverName = baseUrl.removePrefix("http://").removePrefix("https://"),
                    userId = auth.user.id,
                    username = auth.user.name.ifBlank { username.trim() },
                    accessToken = auth.accessToken,
                    deviceId = deviceId,
                    serverType = "emby"
                )
            }
        }
    }

    private suspend inline fun <reified T> getJson(
        session: ServerSession,
        pathWithQuery: String
    ): T = withContext(Dispatchers.IO) {
        val baseUrl = normalizeServerUrl(session.serverUrl)
        val req = Request.Builder()
            .url("$baseUrl$pathWithQuery")
            .header("User-Agent", activeProfile().userAgent)
            .header("X-Emby-Authorization", authHeader(session.deviceId, session.accessToken))
            .header("X-Emby-Token", session.accessToken)
            .get()
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("Emby 请求失败 (HTTP ${resp.code})")
            }
            val text = resp.body?.string() ?: throw IOException("空响应")
            json.decodeFromString<T>(text)
        }
    }

    private suspend fun postJson(
        session: ServerSession,
        path: String,
        bodyJson: String
    ) = withContext(Dispatchers.IO) {
        val baseUrl = normalizeServerUrl(session.serverUrl)
        val req = Request.Builder()
            .url("$baseUrl$path")
            .header("User-Agent", activeProfile().userAgent)
            .header("X-Emby-Authorization", authHeader(session.deviceId, session.accessToken))
            .header("X-Emby-Token", session.accessToken)
            .post(bodyJson.toRequestBody(jsonMediaType))
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                android.util.Log.w("LuminaEmby", "POST $path failed: HTTP ${resp.code}")
            }
        }
    }

    override suspend fun getViews(session: ServerSession): List<EmbyItem> =
        getJson<EmbyItemsResponse>(session, "/emby/Users/${session.userId}/Views").items
            .filter { it.collectionType !in setOf("music", "books", "playlists") }

    override suspend fun getResumeItems(session: ServerSession, limit: Int): List<EmbyItem> {
        val fetchLimit = (limit * 2).coerceAtMost(40)
        val raw = getJson<EmbyItemsResponse>(
            session,
            "/emby/Users/${session.userId}/Items/Resume?Limit=$fetchLimit&Recursive=true" +
                "&Fields=Overview,MediaSources,Genres,UserData&MediaTypes=Video"
        ).items
        return deduplicateResumeItems(raw).take(limit)
    }

    override suspend fun getLatestItems(session: ServerSession, limit: Int): List<EmbyItem> =
        getJson<List<EmbyItem>>(
            session,
            "/emby/Users/${session.userId}/Items/Latest?Limit=$limit" +
                "&Fields=Overview,MediaSources,Genres,UserData&IncludeItemTypes=Movie,Series"
        )

    override suspend fun getLibraryItems(
        session: ServerSession,
        parentId: String,
        startIndex: Int,
        limit: Int,
        sortBy: String,
        sortOrder: String
    ): EmbyItemsResponse =
        getJson(
            session,
            "/emby/Users/${session.userId}/Items?ParentId=$parentId&Recursive=true" +
                "&IncludeItemTypes=Movie,Series&StartIndex=$startIndex&Limit=$limit" +
                "&SortBy=$sortBy&SortOrder=$sortOrder&Fields=Overview,Genres,UserData,ProductionYear"
        )

    /**
     * Loads the lightweight Movie/Series catalog from the local Emby server for instant
     * client-side fuzzy & Pinyin-initial search.
     * Note: `.strm` files and Emby metadata live locally on the host — querying the catalog
     * causes ZERO cloud-drive traffic; only video stream playback hits the cloud drive.
     */
    override suspend fun getSearchCatalog(
        session: ServerSession,
        forceRefresh: Boolean
    ): List<EmbyItem> {
        val key = "${normalizeServerUrl(session.serverUrl)}|${session.userId}"
        val now = System.currentTimeMillis()
        val ttlMs = 5L * 60L * 1000L
        if (!forceRefresh && cachedCatalogKey == key && cachedCatalogItems.isNotEmpty() && now - cachedCatalogTimeMs < ttlMs) {
            return cachedCatalogItems
        }
        val items = getJson<EmbyItemsResponse>(
            session,
            "/emby/Users/${session.userId}/Items?Recursive=true&IncludeItemTypes=Movie,Series" +
                "&Limit=2000&Fields=OriginalTitle,Overview,UserData,ProductionYear" +
                "&SortBy=SortName&SortOrder=Ascending"
        ).items
        cachedCatalogKey = key
        cachedCatalogTimeMs = now
        cachedCatalogItems = items
        return items
    }

    override suspend fun searchItems(
        session: ServerSession,
        query: String,
        includeTypes: String,
        limit: Int
    ): List<EmbyItem> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        val encoded = java.net.URLEncoder.encode(trimmed, "UTF-8")
        return getJson<EmbyItemsResponse>(
            session,
            "/emby/Users/${session.userId}/Items?SearchTerm=$encoded&Recursive=true" +
                "&IncludeItemTypes=$includeTypes&Limit=$limit" +
                "&Fields=Overview,Genres,UserData,ProductionYear,MediaSources"
        ).items
    }

    override suspend fun getItemDetail(session: ServerSession, itemId: String): EmbyItem =
        getJson(
            session,
            "/emby/Users/${session.userId}/Items/$itemId?Fields=Overview,MediaSources,Genres,UserData,Chapters"
        )

    override suspend fun getSeasons(session: ServerSession, seriesId: String): List<EmbyItem> =
        getJson<EmbyItemsResponse>(
            session,
            "/emby/Shows/$seriesId/Seasons?UserId=${session.userId}&Fields=UserData"
        ).items

    override suspend fun getEpisodes(
        session: ServerSession,
        seriesId: String,
        seasonId: String?
    ): List<EmbyItem> {
        val seasonParam = if (seasonId != null) "&SeasonId=$seasonId" else ""
        return getJson<EmbyItemsResponse>(
            session,
            "/emby/Shows/$seriesId/Episodes?UserId=${session.userId}$seasonParam" +
                "&Fields=Overview,MediaSources,UserData"
        ).items
    }

    override suspend fun getPlaybackInfo(session: ServerSession, itemId: String): PlaybackInfoResponse =
        getJson(
            session,
            "/emby/Items/$itemId/PlaybackInfo?UserId=${session.userId}"
        )

    override suspend fun setFavorite(session: ServerSession, itemId: String, favorite: Boolean) =
        withContext(Dispatchers.IO) {
            val baseUrl = normalizeServerUrl(session.serverUrl)
            val builder = Request.Builder()
                .url("$baseUrl/emby/Users/${session.userId}/FavoriteItems/$itemId")
                .header("User-Agent", activeProfile().userAgent)
                .header("X-Emby-Authorization", authHeader(session.deviceId, session.accessToken))
                .header("X-Emby-Token", session.accessToken)
            val req = if (favorite) {
                builder.post("".toRequestBody(null)).build()
            } else {
                builder.delete().build()
            }
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    android.util.Log.w("LuminaEmby", "Favorite update failed: HTTP ${resp.code}")
                }
            }
        }

    override suspend fun reportPlaybackStart(
        session: ServerSession,
        itemId: String,
        mediaSourceId: String?,
        playSessionId: String,
        posSec: Double
    ) {
        runCatching {
            val body = json.encodeToString(
                PlaybackStartBody(
                    itemId = itemId,
                    mediaSourceId = mediaSourceId,
                    playSessionId = playSessionId,
                    positionTicks = secondsToTicks(posSec)
                )
            )
            postJson(session, "/emby/Sessions/Playing", body)
        }
    }

    override suspend fun reportPlaybackProgress(
        session: ServerSession,
        itemId: String,
        mediaSourceId: String?,
        playSessionId: String,
        posSec: Double,
        isPaused: Boolean,
        eventName: String
    ) {
        runCatching {
            val body = json.encodeToString(
                PlaybackProgressBody(
                    itemId = itemId,
                    mediaSourceId = mediaSourceId,
                    playSessionId = playSessionId,
                    positionTicks = secondsToTicks(posSec),
                    isPaused = isPaused,
                    eventName = eventName
                )
            )
            postJson(session, "/emby/Sessions/Playing/Progress", body)
        }
    }

    override suspend fun reportPlaybackStopped(
        session: ServerSession,
        itemId: String,
        mediaSourceId: String?,
        playSessionId: String,
        posSec: Double
    ) {
        runCatching {
            val body = json.encodeToString(
                PlaybackStopBody(
                    itemId = itemId,
                    mediaSourceId = mediaSourceId,
                    playSessionId = playSessionId,
                    positionTicks = secondsToTicks(posSec)
                )
            )
            postJson(session, "/emby/Sessions/Playing/Stopped", body)
        }
    }

    companion object {
        val CLIENT_IDENTITY_PROFILES: List<ClientIdentityProfile> = listOf(
            ClientIdentityProfile(
                id = "lumina",
                displayName = "Lumina TV",
                clientName = "Lumina TV",
                version = "1.1.0",
                userAgent = "LuminaTV/1.1.0 (Android TV)"
            ),
            ClientIdentityProfile(
                id = "emby_tv",
                displayName = "Emby Android",
                clientName = "Emby for Android",
                version = "3.4.20",
                userAgent = "Emby/3.4.20 (Linux;Android 9) AndroidXMedia3/1.9.2"
            ),
            ClientIdentityProfile(
                id = "infuse",
                displayName = "Infuse",
                clientName = "Infuse",
                version = "8.0.0",
                userAgent = "Infuse/8.0.0"
            )
        )

        fun profileFor(id: String): ClientIdentityProfile =
            CLIENT_IDENTITY_PROFILES.firstOrNull { it.id == id } ?: CLIENT_IDENTITY_PROFILES.first()

        /**
         * Normalizes local or reverse-proxied server URLs:
         * - prepends `http://` when scheme is omitted
         * - strips trailing slashes
         * - strips a trailing `/emby` segment (case-insensitive) to prevent `/emby/emby/...`
         *   while preserving custom reverse-proxy subpaths like `https://host/media`.
         */
        fun normalizeServerUrl(raw: String): String {
            var cleaned = raw.trim().trimEnd('/')
            if (cleaned.isEmpty()) return cleaned
            if (!cleaned.startsWith("http://", ignoreCase = true) &&
                !cleaned.startsWith("https://", ignoreCase = true)
            ) {
                cleaned = "http://$cleaned"
            }
            if (cleaned.endsWith("/emby", ignoreCase = true)) {
                cleaned = cleaned.dropLast(5).trimEnd('/')
            }
            return cleaned
        }

        fun buildDirectStreamUrl(
            serverUrl: String,
            itemId: String,
            mediaSourceId: String?,
            apiKey: String,
            playSessionId: String? = null
        ): String {
            val cleanBase = normalizeServerUrl(serverUrl)
            val builder = "$cleanBase/emby/Videos/$itemId/stream".toHttpUrlOrNull()!!.newBuilder()
                .addQueryParameter("static", "true")
                .addQueryParameter("api_key", apiKey)
            if (!mediaSourceId.isNullOrBlank()) {
                builder.addQueryParameter("MediaSourceId", mediaSourceId)
            }
            if (!playSessionId.isNullOrBlank()) {
                builder.addQueryParameter("PlaySessionId", playSessionId)
            }
            return builder.build().toString()
        }

        fun buildExternalSubtitles(
            serverUrl: String,
            itemId: String,
            mediaSource: MediaSource,
            apiKey: String
        ): List<ExternalSubtitle> {
            val cleanBase = normalizeServerUrl(serverUrl)
            val out = mutableListOf<ExternalSubtitle>()
            for (stream in mediaSource.mediaStreams) {
                if (!stream.type.equals("Subtitle", ignoreCase = true) || !stream.isExternal) continue
                val (mimeType, ext) = when (stream.codec?.lowercase()) {
                    "ass", "ssa" -> "text/x-ssa" to "ass"
                    "srt", "subrip" -> "application/x-subrip" to "srt"
                    "vtt", "webvtt" -> "text/vtt" to "vtt"
                    else -> continue // Skip bitmap subtitles (pgssub/dvdsub) or unsupported formats
                }
                val rawDelivery = stream.deliveryUrl?.trim()
                val rawUrl = when {
                    rawDelivery.isNullOrBlank() ->
                        "$cleanBase/emby/Videos/$itemId/${mediaSource.id}/Subtitles/${stream.index}/Stream.$ext"
                    rawDelivery.startsWith("http://", ignoreCase = true) ||
                        rawDelivery.startsWith("https://", ignoreCase = true) -> rawDelivery
                    rawDelivery.startsWith("/emby/", ignoreCase = true) -> "$cleanBase$rawDelivery"
                    rawDelivery.startsWith("/") -> "$cleanBase/emby$rawDelivery"
                    else -> "$cleanBase/emby/$rawDelivery"
                }
                val finalUrl = rawUrl.toHttpUrlOrNull()?.let { parsed ->
                    if (parsed.queryParameter("api_key").isNullOrBlank() && apiKey.isNotBlank()) {
                        parsed.newBuilder().addQueryParameter("api_key", apiKey).build().toString()
                    } else {
                        parsed.toString()
                    }
                } ?: continue

                val label = stream.displayTitle?.takeIf { it.isNotBlank() }
                    ?: stream.title?.takeIf { it.isNotBlank() }
                    ?: listOfNotNull(stream.language?.uppercase(), ext.uppercase()).joinToString(" · ").ifBlank { "外挂字幕 #${stream.index}" }

                out.add(
                    ExternalSubtitle(
                        url = finalUrl,
                        mimeType = mimeType,
                        lang = stream.language?.takeIf { it.isNotBlank() },
                        label = label,
                        isDefault = stream.isDefault
                    )
                )
            }
            return out
        }

        fun redactUrl(url: String): String =
            url.replace(Regex("(?i)(api_key|token|sign)=[^&]+"), "$1=<REDACTED>")

        fun buildImageUrl(
            serverUrl: String,
            itemId: String,
            tag: String? = null,
            imageType: String = "Primary",
            maxWidth: Int = 420
        ): String {
            val cleanBase = normalizeServerUrl(serverUrl)
            val builder = "$cleanBase/emby/Items/$itemId/Images/$imageType".toHttpUrlOrNull()!!.newBuilder()
                .addQueryParameter("maxWidth", maxWidth.toString())
                .addQueryParameter("quality", "88")
            if (!tag.isNullOrBlank()) {
                builder.addQueryParameter("tag", tag)
            }
            return builder.build().toString()
        }
    }
}
