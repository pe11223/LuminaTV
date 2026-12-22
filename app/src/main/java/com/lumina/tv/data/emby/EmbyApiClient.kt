package com.lumina.tv.data.emby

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

class EmbyApiClient(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .build()
) {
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

    fun clearSearchCatalogCache() {
        cachedCatalogKey = null
        cachedCatalogTimeMs = 0L
        cachedCatalogItems = emptyList()
    }

    private fun normalizeServerUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "http://$trimmed"
        }
    }

    private fun authHeader(deviceId: String, token: String? = null): String {
        val base = """MediaBrowser Client="Lumina TV", Device="Android TV", DeviceId="$deviceId", Version="1.0.0""""
        return if (token.isNullOrBlank()) base else """$base, Token="$token""""
    }

    suspend fun authenticateByName(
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
                    deviceId = deviceId
                )
            }
        }
    }

    private suspend inline fun <reified T> getJson(
        session: ServerSession,
        pathWithQuery: String
    ): T = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("${session.serverUrl}$pathWithQuery")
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
        val req = Request.Builder()
            .url("${session.serverUrl}$path")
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

    suspend fun getViews(session: ServerSession): List<EmbyItem> =
        getJson<EmbyItemsResponse>(session, "/emby/Users/${session.userId}/Views").items
            .filter { it.collectionType !in setOf("music", "books", "playlists") }

    suspend fun getResumeItems(session: ServerSession, limit: Int = 16): List<EmbyItem> {
        val fetchLimit = (limit * 2).coerceAtMost(40)
        val raw = getJson<EmbyItemsResponse>(
            session,
            "/emby/Users/${session.userId}/Items/Resume?Limit=$fetchLimit&Recursive=true" +
                "&Fields=Overview,MediaSources,Genres,UserData&MediaTypes=Video"
        ).items
        return deduplicateResumeItems(raw).take(limit)
    }

    suspend fun getLatestItems(session: ServerSession, limit: Int = 20): List<EmbyItem> =
        getJson<List<EmbyItem>>(
            session,
            "/emby/Users/${session.userId}/Items/Latest?Limit=$limit" +
                "&Fields=Overview,MediaSources,Genres,UserData&IncludeItemTypes=Movie,Series"
        )

    suspend fun getLibraryItems(
        session: ServerSession,
        parentId: String,
        startIndex: Int = 0,
        limit: Int = 40,
        sortBy: String = "DateCreated,SortName",
        sortOrder: String = "Descending"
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
    suspend fun getSearchCatalog(
        session: ServerSession,
        forceRefresh: Boolean = false
    ): List<EmbyItem> {
        val key = "${session.serverUrl}|${session.userId}"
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

    suspend fun searchItems(
        session: ServerSession,
        query: String,
        includeTypes: String = "Movie,Series,Episode",
        limit: Int = 36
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

    suspend fun getItemDetail(session: ServerSession, itemId: String): EmbyItem =
        getJson(
            session,
            "/emby/Users/${session.userId}/Items/$itemId?Fields=Overview,MediaSources,Genres,UserData,Chapters"
        )

    suspend fun getSeasons(session: ServerSession, seriesId: String): List<EmbyItem> =
        getJson<EmbyItemsResponse>(
            session,
            "/emby/Shows/$seriesId/Seasons?UserId=${session.userId}&Fields=UserData"
        ).items

    suspend fun getEpisodes(
        session: ServerSession,
        seriesId: String,
        seasonId: String? = null
    ): List<EmbyItem> {
        val seasonParam = if (seasonId != null) "&SeasonId=$seasonId" else ""
        return getJson<EmbyItemsResponse>(
            session,
            "/emby/Shows/$seriesId/Episodes?UserId=${session.userId}$seasonParam" +
                "&Fields=Overview,MediaSources,UserData"
        ).items
    }

    suspend fun getPlaybackInfo(session: ServerSession, itemId: String): PlaybackInfoResponse =
        getJson(
            session,
            "/emby/Items/$itemId/PlaybackInfo?UserId=${session.userId}"
        )

    suspend fun setFavorite(session: ServerSession, itemId: String, favorite: Boolean) =
        withContext(Dispatchers.IO) {
            val builder = Request.Builder()
                .url("${session.serverUrl}/emby/Users/${session.userId}/FavoriteItems/$itemId")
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

    suspend fun reportPlaybackStart(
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

    suspend fun reportPlaybackProgress(
        session: ServerSession,
        itemId: String,
        mediaSourceId: String?,
        playSessionId: String,
        posSec: Double,
        isPaused: Boolean,
        eventName: String = "timeupdate"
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

    suspend fun reportPlaybackStopped(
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
        fun buildDirectStreamUrl(
            serverUrl: String,
            itemId: String,
            mediaSourceId: String?,
            apiKey: String,
            playSessionId: String? = null
        ): String {
            val cleanBase = serverUrl.trimEnd('/')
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

        fun redactUrl(url: String): String =
            url.replace(Regex("(?i)(api_key|token|sign)=[^&]+"), "$1=<REDACTED>")

        fun buildImageUrl(
            serverUrl: String,
            itemId: String,
            tag: String? = null,
            imageType: String = "Primary",
            maxWidth: Int = 420
        ): String {
            val cleanBase = serverUrl.trimEnd('/')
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
