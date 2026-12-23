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

    private fun Request.Builder.applyMediaHeaders(
        serverType: String,
        deviceId: String,
        token: String? = null
    ): Request.Builder {
        val auth = authHeader(deviceId, token)
        header("User-Agent", activeProfile().userAgent)
        header("X-Emby-Authorization", auth)
        if (serverType.equals("jellyfin", ignoreCase = true)) {
            header("Authorization", auth)
        }
        if (!token.isNullOrBlank()) {
            header("X-Emby-Token", token)
        }
        return this
    }

    private fun probePublicInfo(url: String): PublicServerInfo? {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", activeProfile().userAgent)
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val text = resp.body?.string() ?: return null
                json.decodeFromString<PublicServerInfo>(text)
            }
        }.getOrNull()
    }

    override suspend fun detectServerType(rawServerUrl: String): String = withContext(Dispatchers.IO) {
        val trimmed = rawServerUrl.trim().trimEnd('/')
        if (trimmed.endsWith("/emby", ignoreCase = true)) return@withContext "emby"

        val base = normalizeServerUrl(trimmed, serverType = "jellyfin")
        val rootInfo = probePublicInfo("$base/System/Info/Public")
        if (rootInfo != null) {
            if (rootInfo.productName.contains("jellyfin", ignoreCase = true)) return@withContext "jellyfin"
            if (rootInfo.productName.contains("emby", ignoreCase = true)) return@withContext "emby"
        }

        val embyInfo = probePublicInfo("$base/emby/System/Info/Public")
        if (embyInfo != null) {
            if (embyInfo.productName.contains("jellyfin", ignoreCase = true)) return@withContext "jellyfin"
            return@withContext "emby"
        }

        "emby"
    }

    override suspend fun authenticateByName(
        rawServerUrl: String,
        username: String,
        password: String,
        deviceId: String,
        preferredServerType: String
    ): Result<ServerSession> = withContext(Dispatchers.IO) {
        runCatching {
            val resolvedType = when (preferredServerType.lowercase()) {
                "emby" -> "emby"
                "jellyfin" -> "jellyfin"
                else -> detectServerType(rawServerUrl)
            }
            val baseUrl = normalizeServerUrl(rawServerUrl, resolvedType)
            val prefix = apiPrefixFor(resolvedType)
            val publicInfo = probePublicInfo("$baseUrl$prefix/System/Info/Public")
            val body = json.encodeToString(AuthRequest(username.trim(), password))
                .toRequestBody(jsonMediaType)
            val req = Request.Builder()
                .url("$baseUrl$prefix/Users/AuthenticateByName")
                .applyMediaHeaders(resolvedType, deviceId)
                .post(body)
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val hint = when (resp.code) {
                        401 -> "用户名或密码错误"
                        403 -> "访问被拒绝 (403)"
                        404 -> "未找到登录接口，请检查地址与服务器类型（Emby / Jellyfin）"
                        else -> "连接失败 (HTTP ${resp.code})"
                    }
                    throw IOException(hint)
                }
                val payload = resp.body?.string() ?: throw IOException("空响应")
                val auth = json.decodeFromString<AuthResponse>(payload)
                val friendlyName = publicInfo?.serverName?.takeIf { it.isNotBlank() }
                    ?: baseUrl.removePrefix("http://").removePrefix("https://")
                ServerSession(
                    serverUrl = baseUrl,
                    serverName = friendlyName,
                    userId = auth.user.id,
                    username = auth.user.name.ifBlank { username.trim() },
                    accessToken = auth.accessToken,
                    deviceId = deviceId,
                    serverType = resolvedType
                )
            }
        }
    }

    private suspend inline fun <reified T> getJson(
        session: ServerSession,
        relativePathWithQuery: String
    ): T = withContext(Dispatchers.IO) {
        val baseUrl = normalizeServerUrl(session.serverUrl, session.serverType)
        val prefix = apiPrefixFor(session.serverType)
        val req = Request.Builder()
            .url("$baseUrl$prefix$relativePathWithQuery")
            .applyMediaHeaders(session.serverType, session.deviceId, session.accessToken)
            .get()
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException("服务器请求失败 (HTTP ${resp.code})")
            }
            val text = resp.body?.string() ?: throw IOException("空响应")
            json.decodeFromString<T>(text)
        }
    }

    private suspend fun postJson(
        session: ServerSession,
        relativePath: String,
        bodyJson: String
    ) = withContext(Dispatchers.IO) {
        val baseUrl = normalizeServerUrl(session.serverUrl, session.serverType)
        val prefix = apiPrefixFor(session.serverType)
        val req = Request.Builder()
            .url("$baseUrl$prefix$relativePath")
            .applyMediaHeaders(session.serverType, session.deviceId, session.accessToken)
            .post(bodyJson.toRequestBody(jsonMediaType))
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                android.util.Log.w("LuminaEmby", "POST $prefix$relativePath failed: HTTP ${resp.code}")
            }
        }
    }

    override suspend fun getViews(session: ServerSession): List<EmbyItem> =
        getJson<EmbyItemsResponse>(session, "/Users/${session.userId}/Views").items
            .filter { it.collectionType !in setOf("music", "books", "playlists") }

    override suspend fun getResumeItems(session: ServerSession, limit: Int): List<EmbyItem> {
        val fetchLimit = (limit * 2).coerceAtMost(40)
        val raw = getJson<EmbyItemsResponse>(
            session,
            "/Users/${session.userId}/Items/Resume?Limit=$fetchLimit&Recursive=true" +
                "&Fields=Overview,MediaSources,Genres,UserData&MediaTypes=Video"
        ).items
        return deduplicateResumeItems(raw).take(limit)
    }

    override suspend fun getLatestItems(session: ServerSession, limit: Int): List<EmbyItem> =
        getJson<List<EmbyItem>>(
            session,
            "/Users/${session.userId}/Items/Latest?Limit=$limit" +
                "&Fields=Overview,MediaSources,Genres,Tags,UserData&IncludeItemTypes=Movie,Series"
        )

    override suspend fun getRecommendedItems(session: ServerSession, limit: Int): List<EmbyItem> {
        val primary = getJson<EmbyItemsResponse>(
            session,
            "/Users/${session.userId}/Items?Recursive=true&IncludeItemTypes=Movie,Series" +
                "&SortBy=CommunityRating,DateCreated&SortOrder=Descending&MinCommunityRating=7.0" +
                "&Limit=$limit&Fields=Overview,Genres,Tags,UserData,ProductionYear,MediaSources"
        ).items
        if (primary.size >= 6) return primary
        return getJson<EmbyItemsResponse>(
            session,
            "/Users/${session.userId}/Items?Recursive=true&IncludeItemTypes=Movie,Series" +
                "&SortBy=CommunityRating,DateCreated&SortOrder=Descending" +
                "&Limit=$limit&Fields=Overview,Genres,Tags,UserData,ProductionYear,MediaSources"
        ).items
    }

    override suspend fun getRandomDiscoverItems(session: ServerSession, limit: Int): List<EmbyItem> =
        getJson<EmbyItemsResponse>(
            session,
            "/Users/${session.userId}/Items?Recursive=true&IncludeItemTypes=Movie,Series" +
                "&SortBy=Random&Limit=$limit&Fields=Overview,Genres,Tags,UserData,ProductionYear,MediaSources"
        ).items

    override suspend fun getFavoriteItems(session: ServerSession, limit: Int): List<EmbyItem> =
        getJson<EmbyItemsResponse>(
            session,
            "/Users/${session.userId}/Items?Recursive=true&IncludeItemTypes=Movie,Series" +
                "&Filters=IsFavorite&SortBy=DateCreated&SortOrder=Descending" +
                "&Limit=$limit&Fields=Overview,Genres,Tags,UserData,ProductionYear"
        ).items

    override suspend fun getMediaFilters(session: ServerSession, parentId: String?): MediaFilters {
        val parentQuery = parentId?.takeIf { it.isNotBlank() }?.let {
            "&ParentId=${java.net.URLEncoder.encode(it, "UTF-8")}"
        }.orEmpty()
        val parsed = runCatching {
            getJson<MediaFilters>(
                session,
                "/Items/Filters?UserId=${session.userId}&Recursive=true" +
                    "&IncludeItemTypes=Movie,Series$parentQuery"
            )
        }.getOrDefault(MediaFilters())

        val genres = if (parsed.genres.isNotEmpty()) {
            parsed.genres
        } else {
            runCatching {
                getJson<EmbyItemsResponse>(
                    session,
                    "/Genres?UserId=${session.userId}&Recursive=true" +
                        "&IncludeItemTypes=Movie,Series&SortBy=SortName&SortOrder=Ascending$parentQuery"
                ).items.map { it.name }
            }.getOrDefault(emptyList())
        }

        return MediaFilters(
            genres = genres.map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
            tags = parsed.tags.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        )
    }

    override suspend fun getFilteredItems(
        session: ServerSession,
        parentId: String?,
        genre: String?,
        tag: String?,
        startIndex: Int,
        limit: Int,
        sortBy: String,
        sortOrder: String
    ): EmbyItemsResponse =
        getJson(
            session,
            buildFilteredItemsPath(
                userId = session.userId,
                parentId = parentId,
                genre = genre,
                tag = tag,
                startIndex = startIndex,
                limit = limit,
                sortBy = sortBy,
                sortOrder = sortOrder
            )
        )

    override suspend fun getLibraryItems(
        session: ServerSession,
        parentId: String,
        startIndex: Int,
        limit: Int,
        sortBy: String,
        sortOrder: String
    ): EmbyItemsResponse = getFilteredItems(
        session = session,
        parentId = parentId,
        genre = null,
        tag = null,
        startIndex = startIndex,
        limit = limit,
        sortBy = sortBy,
        sortOrder = sortOrder
    )

    /**
     * Loads the lightweight Movie/Series catalog from the local Emby/Jellyfin server for instant
     * client-side fuzzy & Pinyin-initial search.
     * Note: `.strm` files and server metadata live locally on the host — querying the catalog
     * causes ZERO cloud-drive traffic; only video stream playback hits the cloud drive.
     */
    override suspend fun getSearchCatalog(
        session: ServerSession,
        forceRefresh: Boolean
    ): List<EmbyItem> {
        val key = "${session.serverType}|${normalizeServerUrl(session.serverUrl, session.serverType)}|${session.userId}"
        val now = System.currentTimeMillis()
        val ttlMs = 5L * 60L * 1000L
        if (!forceRefresh && cachedCatalogKey == key && cachedCatalogItems.isNotEmpty() && now - cachedCatalogTimeMs < ttlMs) {
            return cachedCatalogItems
        }
        val items = getJson<EmbyItemsResponse>(
            session,
            "/Users/${session.userId}/Items?Recursive=true&IncludeItemTypes=Movie,Series" +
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
            "/Users/${session.userId}/Items?SearchTerm=$encoded&Recursive=true" +
                "&IncludeItemTypes=$includeTypes&Limit=$limit" +
                "&Fields=Overview,Genres,UserData,ProductionYear,MediaSources"
        ).items
    }

    override suspend fun getItemDetail(session: ServerSession, itemId: String): EmbyItem =
        getJson(
            session,
            "/Users/${session.userId}/Items/$itemId?Fields=Overview,MediaSources,Genres,UserData,Chapters"
        )

    override suspend fun getSeasons(session: ServerSession, seriesId: String): List<EmbyItem> =
        getJson<EmbyItemsResponse>(
            session,
            "/Shows/$seriesId/Seasons?UserId=${session.userId}&Fields=UserData"
        ).items

    override suspend fun getEpisodes(
        session: ServerSession,
        seriesId: String,
        seasonId: String?
    ): List<EmbyItem> {
        val seasonParam = if (seasonId != null) "&SeasonId=$seasonId" else ""
        return getJson<EmbyItemsResponse>(
            session,
            "/Shows/$seriesId/Episodes?UserId=${session.userId}$seasonParam" +
                "&Fields=Overview,MediaSources,UserData"
        ).items
    }

    override suspend fun getPlaybackInfo(session: ServerSession, itemId: String): PlaybackInfoResponse =
        getJson(
            session,
            "/Items/$itemId/PlaybackInfo?UserId=${session.userId}"
        )

    override suspend fun setFavorite(session: ServerSession, itemId: String, favorite: Boolean) =
        withContext(Dispatchers.IO) {
            val baseUrl = normalizeServerUrl(session.serverUrl, session.serverType)
            val prefix = apiPrefixFor(session.serverType)
            val builder = Request.Builder()
                .url("$baseUrl$prefix/Users/${session.userId}/FavoriteItems/$itemId")
                .applyMediaHeaders(session.serverType, session.deviceId, session.accessToken)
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
            postJson(session, "/Sessions/Playing", body)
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
            postJson(session, "/Sessions/Playing/Progress", body)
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
            postJson(session, "/Sessions/Playing/Stopped", body)
        }
    }

    companion object {
        val CLIENT_IDENTITY_PROFILES: List<ClientIdentityProfile> = listOf(
            ClientIdentityProfile(
                id = "lumina",
                displayName = "Lumina TV",
                clientName = "Lumina TV",
                version = "1.3.0",
                userAgent = "LuminaTV/1.3.0 (Android TV)"
            ),
            ClientIdentityProfile(
                id = "emby_tv",
                displayName = "Emby Android",
                clientName = "Emby for Android",
                version = "3.4.20",
                userAgent = "Emby/3.4.20 (Linux;Android 9) AndroidXMedia3/1.9.2"
            ),
            ClientIdentityProfile(
                id = "emby_android_tv",
                displayName = "Emby TV",
                clientName = "Emby for AndroidTV",
                version = "2.1.14g",
                userAgent = "Emby/2.1.14g (Linux;Android 9)"
            ),
            ClientIdentityProfile(
                id = "jellyfin_tv",
                displayName = "Jellyfin TV",
                clientName = "Jellyfin Android TV",
                version = "0.18.4",
                userAgent = "Jellyfin-AndroidTV/0.18.4 (Linux;Android 9)"
            ),
            ClientIdentityProfile(
                id = "infuse",
                displayName = "Infuse",
                clientName = "Infuse",
                version = "8.0.0",
                userAgent = "Infuse/8.0.0"
            ),
            ClientIdentityProfile(
                id = "vidhub",
                displayName = "VidHub",
                clientName = "VidHub",
                version = "1.7.0",
                userAgent = "VidHub/1.7.0"
            ),
            ClientIdentityProfile(
                id = "senplayer",
                displayName = "SenPlayer",
                clientName = "SenPlayer",
                version = "5.0.0",
                userAgent = "SenPlayer/5.0.0"
            ),
            ClientIdentityProfile(
                id = "yamby",
                displayName = "Yamby",
                clientName = "Yamby",
                version = "1.0.10",
                userAgent = "Yamby/1.0.10 (Android)"
            )
        )

        fun profileFor(id: String): ClientIdentityProfile =
            CLIENT_IDENTITY_PROFILES.firstOrNull { it.id == id } ?: CLIENT_IDENTITY_PROFILES.first()

        fun buildFilteredItemsPath(
            userId: String,
            parentId: String? = null,
            genre: String? = null,
            tag: String? = null,
            startIndex: Int = 0,
            limit: Int = 50,
            sortBy: String = "DateCreated,SortName",
            sortOrder: String = "Descending"
        ): String {
            val sb = StringBuilder("/Users/$userId/Items?Recursive=true&IncludeItemTypes=Movie,Series")
            if (!parentId.isNullOrBlank()) {
                sb.append("&ParentId=").append(java.net.URLEncoder.encode(parentId.trim(), "UTF-8"))
            }
            if (!genre.isNullOrBlank()) {
                sb.append("&Genres=").append(java.net.URLEncoder.encode(genre.trim(), "UTF-8"))
            }
            if (!tag.isNullOrBlank()) {
                sb.append("&Tags=").append(java.net.URLEncoder.encode(tag.trim(), "UTF-8"))
            }
            sb.append("&StartIndex=").append(startIndex)
            sb.append("&Limit=").append(limit)
            sb.append("&SortBy=").append(sortBy)
            sb.append("&SortOrder=").append(sortOrder)
            sb.append("&Fields=Overview,Genres,Tags,UserData,ProductionYear")
            return sb.toString()
        }

        fun apiPrefixFor(serverType: String): String =
            if (serverType.equals("jellyfin", ignoreCase = true)) "" else "/emby"

        /**
         * Normalizes local or reverse-proxied server URLs:
         * - prepends `http://` when scheme is omitted
         * - strips trailing slashes
         * - strips a trailing `/emby` segment (for Emby only) to prevent `/emby/emby/...`
         *   while preserving custom subpaths like `https://host/media` or `https://host/jellyfin`.
         */
        fun normalizeServerUrl(raw: String, serverType: String = "emby"): String {
            var cleaned = raw.trim().trimEnd('/')
            if (cleaned.isEmpty()) return cleaned
            if (!cleaned.startsWith("http://", ignoreCase = true) &&
                !cleaned.startsWith("https://", ignoreCase = true)
            ) {
                cleaned = "http://$cleaned"
            }
            if (!serverType.equals("jellyfin", ignoreCase = true) &&
                cleaned.endsWith("/emby", ignoreCase = true)
            ) {
                cleaned = cleaned.dropLast(5).trimEnd('/')
            }
            return cleaned
        }

        fun buildDirectStreamUrl(
            serverUrl: String,
            itemId: String,
            mediaSourceId: String?,
            apiKey: String,
            playSessionId: String? = null,
            serverType: String = "emby"
        ): String {
            val cleanBase = normalizeServerUrl(serverUrl, serverType)
            val prefix = apiPrefixFor(serverType)
            val builder = "$cleanBase$prefix/Videos/$itemId/stream".toHttpUrlOrNull()!!.newBuilder()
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
            apiKey: String,
            serverType: String = "emby"
        ): List<ExternalSubtitle> {
            val cleanBase = normalizeServerUrl(serverUrl, serverType)
            val prefix = apiPrefixFor(serverType)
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
                        "$cleanBase$prefix/Videos/$itemId/${mediaSource.id}/Subtitles/${stream.index}/Stream.$ext"
                    rawDelivery.startsWith("http://", ignoreCase = true) ||
                        rawDelivery.startsWith("https://", ignoreCase = true) -> rawDelivery
                    prefix.isNotEmpty() && rawDelivery.startsWith("$prefix/", ignoreCase = true) -> "$cleanBase$rawDelivery"
                    rawDelivery.startsWith("/") -> "$cleanBase$prefix$rawDelivery"
                    else -> "$cleanBase$prefix/$rawDelivery"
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
            maxWidth: Int = 420,
            serverType: String = "emby"
        ): String {
            val cleanBase = normalizeServerUrl(serverUrl, serverType)
            val prefix = apiPrefixFor(serverType)
            val builder = "$cleanBase$prefix/Items/$itemId/Images/$imageType".toHttpUrlOrNull()!!.newBuilder()
                .addQueryParameter("maxWidth", maxWidth.toString())
                .addQueryParameter("quality", "88")
            if (!tag.isNullOrBlank()) {
                builder.addQueryParameter("tag", tag)
            }
            return builder.build().toString()
        }
    }
}
