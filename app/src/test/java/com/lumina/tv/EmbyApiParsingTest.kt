package com.lumina.tv

import com.lumina.tv.data.emby.EmbyApiClient
import com.lumina.tv.data.emby.EmbyChapter
import com.lumina.tv.data.emby.EmbyItem
import com.lumina.tv.data.emby.EmbyItemsResponse
import com.lumina.tv.data.emby.MediaFilters
import com.lumina.tv.data.emby.MediaSource
import com.lumina.tv.data.emby.MediaStream
import com.lumina.tv.data.emby.PlaybackProgressBody
import com.lumina.tv.data.emby.PlaybackStartBody
import com.lumina.tv.data.emby.PlaybackStopBody
import com.lumina.tv.data.emby.PublicServerInfo
import com.lumina.tv.data.emby.ServerSession
import com.lumina.tv.data.emby.UserData
import com.lumina.tv.data.emby.deduplicateResumeItems
import com.lumina.tv.data.emby.formatDuration
import com.lumina.tv.data.emby.pickInitialSeasonId
import com.lumina.tv.data.emby.resolveSkipMarkers
import com.lumina.tv.data.emby.secondsToTicks
import com.lumina.tv.data.emby.sortSeriesEpisodes
import com.lumina.tv.data.emby.sortSeriesSeasons
import com.lumina.tv.data.emby.ticksToSeconds
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmbyApiParsingTest {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    @Test
    fun parsesEpisodeWithSubtitlesAndProgress() {
        val raw = """
        {
          "Items": [{
            "Id": "113294",
            "Name": "世界最强的魔术师少年再度戴上面具",
            "Type": "Episode",
            "SeriesId": "113290",
            "SeriesName": "冰剑的魔术师将要统一世界",
            "ParentIndexNumber": 2,
            "IndexNumber": 2,
            "RunTimeTicks": 14550000000,
            "UserData": { "PlaybackPositionTicks": 2700000000, "Played": false, "IsFavorite": true },
            "MediaSources": [{
              "Id": "ms1",
              "Container": "mkv",
              "MediaStreams": [
                { "Index": 0, "Type": "Video", "Codec": "hevc", "Width": 1920, "Height": 1080 },
                { "Index": 1, "Type": "Audio", "Codec": "aac", "Language": "jpn" },
                { "Index": 2, "Type": "Subtitle", "Codec": "subrip", "Language": "chi" }
              ]
            }]
          }],
          "TotalRecordCount": 1
        }
        """.trimIndent()

        val parsed = json.decodeFromString<EmbyItemsResponse>(raw)
        assertEquals(1, parsed.items.size)
        val ep = parsed.items.first()
        assertEquals("S02E02", ep.episodeBadge)
        assertEquals("冰剑的魔术师将要统一世界", ep.displayTitle)
        assertEquals("S02E02 · 世界最强的魔术师少年再度戴上面具", ep.displaySubtitle)
        assertEquals(270.0, ticksToSeconds(ep.userData?.playbackPositionTicks), 0.01)
        assertEquals(2700000000L, secondsToTicks(270.0))
        assertTrue(ep.progressFraction > 0.18f && ep.progressFraction < 0.19f)
        assertEquals(listOf("1080P", "HEVC", "AAC", "SRT"), ep.mediaBadges)
    }

    @Test
    fun buildsDirectStreamUrlAndRedactsSecrets() {
        val url = EmbyApiClient.buildDirectStreamUrl(
            serverUrl = "http://192.168.1.97:8096/",
            itemId = "113294",
            mediaSourceId = "abc123",
            apiKey = "secret_token_xyz"
        )
        assertTrue(url.startsWith("http://192.168.1.97:8096/emby/Videos/113294/stream?"))
        assertTrue(url.contains("static=true"))
        assertTrue(url.contains("MediaSourceId=abc123"))
        assertTrue(url.contains("api_key=secret_token_xyz"))

        val redacted = EmbyApiClient.redactUrl(url)
        assertFalse(redacted.contains("secret_token_xyz"))
        assertTrue(redacted.contains("api_key=<REDACTED>"))
    }

    @Test
    fun formatsDurationsCorrectly() {
        assertEquals("00:00", formatDuration(0.0))
        assertEquals("04:30", formatDuration(270.0))
        assertEquals("1:02:05", formatDuration(3725.0))
    }

    @Test
    fun serializesPlaybackSyncBodiesWithPlaySessionIdAndDefaults() {
        val enc = Json { encodeDefaults = true }
        val startJson = enc.encodeToString(
            PlaybackStartBody(itemId = "113294", mediaSourceId = "ms1", playSessionId = "ps123", positionTicks = 100L)
        )
        assertTrue(startJson.contains("\"ItemId\":\"113294\""))
        assertTrue(startJson.contains("\"MediaSourceId\":\"ms1\""))
        assertTrue(startJson.contains("\"PlaySessionId\":\"ps123\""))
        assertTrue(startJson.contains("\"PlayMethod\":\"DirectStream\""))
        assertTrue(startJson.contains("\"CanSeek\":true"))
        assertTrue(startJson.contains("\"IsPaused\":false"))

        val progJson = enc.encodeToString(
            PlaybackProgressBody(itemId = "113294", mediaSourceId = "ms1", playSessionId = "ps123", positionTicks = 200L, isPaused = true, eventName = "pause")
        )
        assertTrue(progJson.contains("\"PlaySessionId\":\"ps123\""))
        assertTrue(progJson.contains("\"PositionTicks\":200"))
        assertTrue(progJson.contains("\"CanSeek\":true"))
        assertTrue(progJson.contains("\"IsPaused\":true"))
        assertTrue(progJson.contains("\"EventName\":\"pause\""))

        val stopJson = enc.encodeToString(
            PlaybackStopBody(itemId = "113294", mediaSourceId = "ms1", playSessionId = "ps123", positionTicks = 300L)
        )
        assertTrue(stopJson.contains("\"PlaySessionId\":\"ps123\""))
        assertTrue(stopJson.contains("\"PositionTicks\":300"))
    }

    @Test
    fun deduplicatesDuplicateResumeEpisodesKeepingHighestProgress() {
        val dup1 = EmbyItem(
            id = "101",
            name = "绿野仙踪",
            type = "Episode",
            seriesId = "s1",
            seriesName = "花织同学转生后还是想干架",
            parentIndexNumber = 1,
            indexNumber = 2,
            userData = UserData(playbackPositionTicks = 120_0000000L)
        )
        val dup2 = EmbyItem(
            id = "202",
            name = "绿野仙踪",
            type = "Episode",
            seriesId = "s2",
            seriesName = "花织同学转生后还是想干架",
            parentIndexNumber = 1,
            indexNumber = 2,
            userData = UserData(playbackPositionTicks = 300_0000000L)
        )
        val other = EmbyItem(
            id = "303",
            name = "世界最强的魔术师少年与同伴一同胜出",
            type = "Episode",
            seriesId = "s3",
            seriesName = "冰剑的魔术师将要统一世界",
            parentIndexNumber = 2,
            indexNumber = 3,
            userData = UserData(playbackPositionTicks = 150_0000000L)
        )

        val deduped = deduplicateResumeItems(listOf(dup1, dup2, other))
        assertEquals(2, deduped.size)
        assertEquals("202", deduped[0].id)
        assertEquals("303", deduped[1].id)
    }

    @Test
    fun resolvesSkipMarkersFromEmbyMarkersChaptersAndFallback() {
        val markerChapters = listOf(
            EmbyChapter(startPositionTicks = secondsToTicks(15.0), markerType = "IntroStart"),
            EmbyChapter(startPositionTicks = secondsToTicks(105.0), markerType = "IntroEnd"),
            EmbyChapter(startPositionTicks = secondsToTicks(1340.0), markerType = "CreditsStart")
        )
        val fromMarkers = resolveSkipMarkers(markerChapters, durationSec = 1430.0, fallbackIntroSec = 90, fallbackOutroSec = 90)
        assertTrue(fromMarkers.fromEmbyMarkers)
        assertEquals(15.0, fromMarkers.introStartSec ?: -1.0, 0.01)
        assertEquals(105.0, fromMarkers.introEndSec ?: -1.0, 0.01)
        assertEquals(1340.0, fromMarkers.creditsStartSec ?: -1.0, 0.01)

        val namedChapters = listOf(
            EmbyChapter(startPositionTicks = secondsToTicks(0.0), name = "Intro"),
            EmbyChapter(startPositionTicks = secondsToTicks(88.0), name = "Opening"),
            EmbyChapter(startPositionTicks = secondsToTicks(178.0), name = "Part A"),
            EmbyChapter(startPositionTicks = secondsToTicks(1335.0), name = "Ending")
        )
        val fromNames = resolveSkipMarkers(namedChapters, durationSec = 1430.0, fallbackIntroSec = 90, fallbackOutroSec = 90)
        assertTrue(fromNames.fromEmbyMarkers)
        assertEquals(0.0, fromNames.introStartSec ?: -1.0, 0.01)
        assertEquals(88.0, fromNames.introEndSec ?: -1.0, 0.01)
        assertEquals(1335.0, fromNames.creditsStartSec ?: -1.0, 0.01)

        val fallback = resolveSkipMarkers(emptyList(), durationSec = 1430.0, fallbackIntroSec = 90, fallbackOutroSec = 90)
        assertFalse(fallback.fromEmbyMarkers)
        assertEquals(0.0, fallback.introStartSec ?: -1.0, 0.01)
        assertEquals(90.0, fallback.introEndSec ?: -1.0, 0.01)
        assertEquals(1340.0, fallback.creditsStartSec ?: -1.0, 0.01)
    }

    @Test
    fun sortsMultiSeasonEpisodesWithSpecialsLastAndPicksInitialSeason() {
        val s0 = EmbyItem(id = "s0", name = "特别篇", type = "Season", indexNumber = 0)
        val s2 = EmbyItem(id = "s2", name = "第二季", type = "Season", indexNumber = 2)
        val s1 = EmbyItem(id = "s1", name = "第一季", type = "Season", indexNumber = 1)
        val sortedSeasons = sortSeriesSeasons(listOf(s0, s2, s1))
        assertEquals(listOf("s1", "s2", "s0"), sortedSeasons.map { it.id })

        val epS0E1 = EmbyItem(id = "e01", name = "OVA", type = "Episode", seasonId = "s0", parentIndexNumber = 0, indexNumber = 1)
        val epS2E2 = EmbyItem(id = "e22", name = "S2E2", type = "Episode", seasonId = "s2", parentIndexNumber = 2, indexNumber = 2)
        val epS1E12 = EmbyItem(id = "e112", name = "S1E12", type = "Episode", seasonId = "s1", parentIndexNumber = 1, indexNumber = 12, userData = UserData(played = true))
        val epS2E1 = EmbyItem(
            id = "e21",
            name = "S2E1",
            type = "Episode",
            seasonId = "s2",
            parentIndexNumber = 2,
            indexNumber = 1,
            userData = UserData(playbackPositionTicks = secondsToTicks(120.0), played = false)
        )
        val epS1E1 = EmbyItem(id = "e11", name = "S1E1", type = "Episode", seasonId = "s1", parentIndexNumber = 1, indexNumber = 1, userData = UserData(played = true))

        val sortedEps = sortSeriesEpisodes(listOf(epS0E1, epS2E2, epS1E12, epS2E1, epS1E1))
        assertEquals(listOf("e11", "e112", "e21", "e22", "e01"), sortedEps.map { it.id })

        // In-progress episode in Season 2 wins over Season 1 and Specials
        assertEquals("s2", pickInitialSeasonId(sortedSeasons, sortedEps))
        // Explicit preferredSeasonId wins when present
        assertEquals("s1", pickInitialSeasonId(sortedSeasons, sortedEps, preferredSeasonId = "s1"))
        // All watched falls back to first sorted regular season (s1, not s0)
        val allWatched = sortedEps.map { it.copy(userData = UserData(played = true)) }
        assertEquals("s1", pickInitialSeasonId(sortedSeasons, allWatched))
    }

    @Test
    fun normalizesReverseProxyServerUrlsWithoutDoubleEmby() {
        assertEquals("https://emby.example.com", EmbyApiClient.normalizeServerUrl("https://emby.example.com/emby/"))
        assertEquals("https://host.com/proxy", EmbyApiClient.normalizeServerUrl("https://host.com/proxy/emby"))
        assertEquals("https://host.com/media", EmbyApiClient.normalizeServerUrl("https://host.com/media/"))
        assertEquals("http://192.168.1.97:8096", EmbyApiClient.normalizeServerUrl("192.168.1.97:8096"))
    }

    @Test
    fun buildsExternalSubtitlesAndSkipsBitmapFormats() {
        val ms = MediaSource(
            id = "ms9",
            mediaStreams = listOf(
                MediaStream(index = 2, type = "Subtitle", codec = "ass", language = "chi", isExternal = true, isDefault = true, displayTitle = "简体 ASS"),
                MediaStream(index = 3, type = "Subtitle", codec = "subrip", language = "eng", isExternal = true, deliveryUrl = "/Videos/100/ms9/Subtitles/3/Stream.srt"),
                MediaStream(index = 4, type = "Subtitle", codec = "pgssub", language = "jpn", isExternal = true),
                MediaStream(index = 5, type = "Subtitle", codec = "srt", language = "chi", isExternal = false)
            )
        )
        val subs = EmbyApiClient.buildExternalSubtitles("https://host.com/emby/", "100", ms, "tok123")
        assertEquals(2, subs.size)
        assertEquals("text/x-ssa", subs[0].mimeType)
        assertTrue(subs[0].isDefault)
        assertTrue(subs[0].url.startsWith("https://host.com/emby/Videos/100/ms9/Subtitles/2/Stream.ass?"))
        assertTrue(subs[0].url.contains("api_key=tok123"))
        assertEquals("application/x-subrip", subs[1].mimeType)
        assertTrue(subs[1].url.startsWith("https://host.com/emby/Videos/100/ms9/Subtitles/3/Stream.srt?"))
        assertTrue(subs[1].url.contains("api_key=tok123"))
    }

    @Test
    fun serializesServerSessionAndResolvesClientProfiles() {
        val session = ServerSession(
            serverUrl = "https://emby.example.com",
            serverName = "My Public Emby",
            userId = "u1",
            username = "alice",
            accessToken = "t1",
            deviceId = "d1"
        )
        val enc = Json { encodeDefaults = true }
        val encoded = enc.encodeToString(session)
        val decoded = enc.decodeFromString<ServerSession>(encoded)
        assertEquals(session.sessionKey, decoded.sessionKey)
        assertEquals("emby", decoded.serverType)

        assertEquals("Emby for Android", EmbyApiClient.profileFor("emby_tv").clientName)
        assertEquals("Infuse", EmbyApiClient.profileFor("infuse").clientName)
        assertEquals("Lumina TV", EmbyApiClient.profileFor("unknown").clientName)
    }

    @Test
    fun buildsJellyfinUrlsWithoutEmbyPrefixAndPreservesSubpath() {
        assertEquals("https://host.com/jellyfin", EmbyApiClient.normalizeServerUrl("https://host.com/jellyfin/", serverType = "jellyfin"))
        assertEquals("https://host.com/emby", EmbyApiClient.normalizeServerUrl("https://host.com/emby/", serverType = "jellyfin"))

        val streamUrl = EmbyApiClient.buildDirectStreamUrl(
            serverUrl = "https://host.com/jellyfin/",
            itemId = "jf100",
            mediaSourceId = "ms1",
            apiKey = "jf_key",
            serverType = "jellyfin"
        )
        assertTrue(streamUrl.startsWith("https://host.com/jellyfin/Videos/jf100/stream?"))
        assertFalse(streamUrl.contains("/emby/"))

        val imgUrl = EmbyApiClient.buildImageUrl(
            serverUrl = "https://host.com/jellyfin",
            itemId = "jf100",
            tag = "t1",
            serverType = "jellyfin"
        )
        assertTrue(imgUrl.startsWith("https://host.com/jellyfin/Items/jf100/Images/Primary?"))
        assertFalse(imgUrl.contains("/emby/"))

        val ms = MediaSource(
            id = "ms1",
            mediaStreams = listOf(
                MediaStream(index = 2, type = "Subtitle", codec = "ass", language = "chi", isExternal = true, deliveryUrl = "/Videos/jf100/ms1/Subtitles/2/Stream.ass")
            )
        )
        val subs = EmbyApiClient.buildExternalSubtitles("https://host.com/jellyfin", "jf100", ms, "jf_key", serverType = "jellyfin")
        assertEquals(1, subs.size)
        assertTrue(subs[0].url.startsWith("https://host.com/jellyfin/Videos/jf100/ms1/Subtitles/2/Stream.ass?"))
        assertFalse(subs[0].url.contains("/emby/"))
    }

    @Test
    fun parsesPublicServerInfoAndAllClientIdentityProfiles() {
        val jfInfo = json.decodeFromString<PublicServerInfo>("""{"ProductName":"Jellyfin Server","ServerName":"Home JF","Version":"10.10.3"}""")
        assertEquals("Jellyfin Server", jfInfo.productName)
        assertEquals("Home JF", jfInfo.serverName)

        val embyInfo = json.decodeFromString<PublicServerInfo>("""{"ProductName":"Emby Server","ServerName":"Home Emby","Version":"4.10.3.0"}""")
        assertEquals("Emby Server", embyInfo.productName)

        assertEquals(8, EmbyApiClient.CLIENT_IDENTITY_PROFILES.size)
        val expectedIds = listOf("lumina", "emby_tv", "emby_android_tv", "jellyfin_tv", "infuse", "vidhub", "senplayer", "yamby")
        assertEquals(expectedIds, EmbyApiClient.CLIENT_IDENTITY_PROFILES.map { it.id })
        for (id in expectedIds) {
            assertEquals(id, EmbyApiClient.profileFor(id).id)
        }
    }

    @Test
    fun parsesMediaFiltersAndBuildsEncodedFilteredItemsPath() {
        val rawFilters = """{"Genres":["动画","奇幻","Action"],"Tags":["4K","HDR","收藏精选"]}"""
        val filters = json.decodeFromString<MediaFilters>(rawFilters)
        assertEquals(listOf("动画", "奇幻", "Action"), filters.genres)
        assertEquals(listOf("4K", "HDR", "收藏精选"), filters.tags)

        val encodedGenre = java.net.URLEncoder.encode("动画", "UTF-8")
        val encodedTag = java.net.URLEncoder.encode("奇幻", "UTF-8")
        val fullPath = EmbyApiClient.buildFilteredItemsPath(
            userId = "u1",
            parentId = "lib42",
            genre = "动画",
            tag = "奇幻",
            startIndex = 50,
            limit = 50,
            sortBy = "CommunityRating,SortName",
            sortOrder = "Descending"
        )
        assertTrue(fullPath.startsWith("/Users/u1/Items?Recursive=true&IncludeItemTypes=Movie,Series"))
        assertTrue(fullPath.contains("&ParentId=lib42"))
        assertTrue(fullPath.contains("&Genres=$encodedGenre"))
        assertTrue(fullPath.contains("&Tags=$encodedTag"))
        assertTrue(fullPath.contains("&StartIndex=50&Limit=50"))
        assertTrue(fullPath.contains("&SortBy=CommunityRating,SortName&SortOrder=Descending"))

        val minimalPath = EmbyApiClient.buildFilteredItemsPath(userId = "u1")
        assertFalse(minimalPath.contains("ParentId="))
        assertFalse(minimalPath.contains("Genres="))
        assertFalse(minimalPath.contains("Tags="))
    }
}
