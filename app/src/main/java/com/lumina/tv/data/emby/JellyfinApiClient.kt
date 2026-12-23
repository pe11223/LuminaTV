package com.lumina.tv.data.emby

import okhttp3.OkHttpClient

/**
 * Dedicated Jellyfin client implementation backed by the shared MediaServerClient protocol.
 * Forces `preferredServerType = "jellyfin"` on authentication (no `/emby` path prefix).
 */
class JellyfinApiClient(
    private val delegate: EmbyApiClient = EmbyApiClient()
) : MediaServerClient by delegate {
    constructor(http: OkHttpClient) : this(EmbyApiClient(http))

    override suspend fun authenticateByName(
        rawServerUrl: String,
        username: String,
        password: String,
        deviceId: String,
        preferredServerType: String
    ): Result<ServerSession> = delegate.authenticateByName(
        rawServerUrl = rawServerUrl,
        username = username,
        password = password,
        deviceId = deviceId,
        preferredServerType = "jellyfin"
    )
}
