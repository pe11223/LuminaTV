package com.lumina.tv.data.emby

/**
 * Common media server contract used across UI screens and LAN setup.
 * Keeps Emby-specific details isolated so v1.2+ can add Jellyfin/Plex seamlessly.
 */
interface MediaServerClient {
    var clientIdentity: String

    suspend fun detectServerType(rawServerUrl: String): String

    suspend fun authenticateByName(
        rawServerUrl: String,
        username: String,
        password: String,
        deviceId: String,
        preferredServerType: String = "auto"
    ): Result<ServerSession>

    suspend fun getViews(session: ServerSession): List<EmbyItem>
    suspend fun getResumeItems(session: ServerSession, limit: Int = 16): List<EmbyItem>
    suspend fun getLatestItems(session: ServerSession, limit: Int = 20): List<EmbyItem>
    suspend fun getRecommendedItems(session: ServerSession, limit: Int = 18): List<EmbyItem>
    suspend fun getRandomDiscoverItems(session: ServerSession, limit: Int = 18): List<EmbyItem>
    suspend fun getFavoriteItems(session: ServerSession, limit: Int = 18): List<EmbyItem>
    suspend fun getMediaFilters(session: ServerSession, parentId: String? = null): MediaFilters
    suspend fun getFilteredItems(
        session: ServerSession,
        parentId: String? = null,
        genre: String? = null,
        tag: String? = null,
        startIndex: Int = 0,
        limit: Int = 50,
        sortBy: String = "DateCreated,SortName",
        sortOrder: String = "Descending"
    ): EmbyItemsResponse
    suspend fun getLibraryItems(
        session: ServerSession,
        parentId: String,
        startIndex: Int = 0,
        limit: Int = 40,
        sortBy: String = "DateCreated,SortName",
        sortOrder: String = "Descending"
    ): EmbyItemsResponse

    suspend fun getSearchCatalog(session: ServerSession, forceRefresh: Boolean = false): List<EmbyItem>
    fun clearSearchCatalogCache()

    suspend fun searchItems(
        session: ServerSession,
        query: String,
        includeTypes: String = "Movie,Series,Episode",
        limit: Int = 36
    ): List<EmbyItem>

    suspend fun getItemDetail(session: ServerSession, itemId: String): EmbyItem
    suspend fun getSeasons(session: ServerSession, seriesId: String): List<EmbyItem>
    suspend fun getEpisodes(session: ServerSession, seriesId: String, seasonId: String? = null): List<EmbyItem>
    suspend fun getPlaybackInfo(session: ServerSession, itemId: String): PlaybackInfoResponse
    suspend fun setFavorite(session: ServerSession, itemId: String, favorite: Boolean)

    suspend fun reportPlaybackStart(
        session: ServerSession,
        itemId: String,
        mediaSourceId: String?,
        playSessionId: String,
        posSec: Double
    )

    suspend fun reportPlaybackProgress(
        session: ServerSession,
        itemId: String,
        mediaSourceId: String?,
        playSessionId: String,
        posSec: Double,
        isPaused: Boolean,
        eventName: String = "timeupdate"
    )

    suspend fun reportPlaybackStopped(
        session: ServerSession,
        itemId: String,
        mediaSourceId: String?,
        playSessionId: String,
        posSec: Double
    )
}
