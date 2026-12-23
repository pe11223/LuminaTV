package com.lumina.tv.ui.screens.player

import android.app.Activity
import android.graphics.drawable.ColorDrawable
import android.view.KeyEvent
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay30
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.lumina.tv.data.emby.EmbyApiClient
import com.lumina.tv.data.emby.EmbyItem
import com.lumina.tv.data.emby.ServerSession
import com.lumina.tv.data.emby.formatDuration
import com.lumina.tv.data.emby.resolveSkipMarkers
import com.lumina.tv.data.emby.sortSeriesEpisodes
import com.lumina.tv.data.emby.sortSeriesSeasons
import com.lumina.tv.data.store.PlayerPreferences
import com.lumina.tv.data.store.ServerStore
import com.lumina.tv.player.ExoPlayerController
import com.lumina.tv.player.ExternalSubtitle
import com.lumina.tv.player.PlaybackProgress
import com.lumina.tv.player.PlaybackState
import com.lumina.tv.player.PlayerEngine
import com.lumina.tv.player.formatNetworkSpeed
import com.lumina.tv.ui.components.LuminaButton
import com.lumina.tv.ui.components.SpecBadge
import com.lumina.tv.ui.theme.GlassTone
import com.lumina.tv.ui.theme.LuminaColors
import com.lumina.tv.ui.theme.LuminaGlass
import com.lumina.tv.ui.theme.liquidGlass
import com.lumina.tv.ui.theme.tvFocusHighlight
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class OsdPanel { NONE, EPISODES, SKIP, SUBTITLE, AUDIO, SPEED, INFO }
private enum class BottomAction { PLAY, REWIND, FORWARD, EPISODES, SKIP, SUBTITLE, AUDIO, SPEED, INFO }

private val TopOsdScrim = Brush.verticalGradient(
    0f to Color(0xEC06090F),
    0.65f to Color(0xAA06090F),
    1f to Color.Transparent
)
private val BottomOsdScrim = Brush.verticalGradient(
    0f to Color.Transparent,
    0.35f to Color(0xB306090F),
    1f to Color(0xF006090F)
)

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun PlayerScreen(
    itemId: String,
    startSec: Double,
    session: ServerSession,
    prefs: PlayerPreferences,
    baseOkHttp: OkHttpClient,
    embyApi: EmbyApiClient,
    store: ServerStore,
    rootContainer: FrameLayout,
    videoSurfaceHost: FrameLayout,
    subtitleOverlayHost: FrameLayout,
    onExit: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val rootFocus = remember { FocusRequester() }
    val playBtnFocus = remember { FocusRequester() }
    val rewindBtnFocus = remember { FocusRequester() }
    val forwardBtnFocus = remember { FocusRequester() }
    val episodesBtnFocus = remember { FocusRequester() }
    val skipBtnFocus = remember { FocusRequester() }
    val subBtnFocus = remember { FocusRequester() }
    val audioBtnFocus = remember { FocusRequester() }
    val speedBtnFocus = remember { FocusRequester() }
    val infoBtnFocus = remember { FocusRequester() }
    val panelFocus = remember { FocusRequester() }
    val errorFocus = remember { FocusRequester() }
    var panelOriginAction by remember { mutableStateOf<BottomAction?>(null) }

    fun focusRequesterFor(action: BottomAction): FocusRequester = when (action) {
        BottomAction.PLAY -> playBtnFocus
        BottomAction.REWIND -> rewindBtnFocus
        BottomAction.FORWARD -> forwardBtnFocus
        BottomAction.EPISODES -> episodesBtnFocus
        BottomAction.SKIP -> skipBtnFocus
        BottomAction.SUBTITLE -> subBtnFocus
        BottomAction.AUDIO -> audioBtnFocus
        BottomAction.SPEED -> speedBtnFocus
        BottomAction.INFO -> infoBtnFocus
    }

    var lastBackPressMs by remember { mutableLongStateOf(0L) }
    var backExitHintVisible by remember { mutableStateOf(false) }

    var skipEnabled by remember(prefs.skipIntroOutroEnabled) { mutableStateOf(prefs.skipIntroOutroEnabled) }
    var introSec by remember(prefs.defaultIntroSec) { mutableStateOf(prefs.defaultIntroSec) }
    var outroSec by remember(prefs.defaultOutroSec) { mutableStateOf(prefs.defaultOutroSec) }

    var currentItemId by remember(itemId) { mutableStateOf(itemId) }
    var resumePosSec by remember { mutableDoubleStateOf(startSec) }
    var streamUrl by remember { mutableStateOf<String?>(null) }
    var pendingExternalSubs by remember { mutableStateOf<List<ExternalSubtitle>>(emptyList()) }
    var item by remember { mutableStateOf<EmbyItem?>(null) }
    var seriesSeasons by remember { mutableStateOf<List<EmbyItem>>(emptyList()) }
    var allSeriesEpisodes by remember { mutableStateOf<List<EmbyItem>>(emptyList()) }
    var selectedSeasonId by remember { mutableStateOf<String?>(null) }
    var loadedSeriesId by remember { mutableStateOf<String?>(null) }
    var mediaSourceId by remember { mutableStateOf<String?>(null) }
    var playSessionId by remember(itemId) { mutableStateOf(java.util.UUID.randomUUID().toString().replace("-", "")) }
    var stoppedReported by remember(itemId) { mutableStateOf(false) }
    var introSkippedForItem by remember(currentItemId) { mutableStateOf(false) }
    var outroSkippedForItem by remember(currentItemId) { mutableStateOf(false) }
    var eofHandledForItem by remember(currentItemId) { mutableStateOf(false) }

    var seekDebounceJob by remember { mutableStateOf<Job?>(null) }
    var pendingSeekDeltaSec by remember { mutableDoubleStateOf(0.0) }
    var seekBasePosSec by remember { mutableDoubleStateOf(0.0) }

    val controller: PlayerEngine = remember {
        ExoPlayerController(
            context = context,
            baseOkHttp = baseOkHttp,
            initialSubScale = prefs.subScale,
            bufferDurationSec = prefs.bufferDurationSec,
            assRenderMode = prefs.assRenderMode,
            userAgent = EmbyApiClient.profileFor(prefs.clientIdentity).userAgent
        )
    }
    val playState by controller.state.collectAsState()

    var osdVisible by remember { mutableStateOf(false) }
    var activePanel by remember { mutableStateOf(OsdPanel.NONE) }
    var seekHintText by remember { mutableStateOf<String?>(null) }
    var focusedActionLabel by remember { mutableStateOf("") }
    var lastOsdInteraction by remember { mutableLongStateOf(System.currentTimeMillis()) }

    fun touchOsd() {
        osdVisible = true
        lastOsdInteraction = System.currentTimeMillis()
    }

    fun queueRelativeSeek(deltaSec: Double) {
        val dur = controller.progress.value.durationSec
        if (seekDebounceJob?.isActive != true) {
            seekBasePosSec = controller.progress.value.positionSec
            pendingSeekDeltaSec = 0.0
        }
        pendingSeekDeltaSec += deltaSec
        val target = (seekBasePosSec + pendingSeekDeltaSec).let { raw ->
            if (dur > 0.0) raw.coerceIn(0.0, dur) else raw.coerceAtLeast(0.0)
        }
        val sign = if (pendingSeekDeltaSec >= 0) "+" else ""
        seekHintText = "$sign${pendingSeekDeltaSec.toInt()}s · ${formatDuration(target)}"
        seekDebounceJob?.cancel()
        seekDebounceJob = scope.launch {
            delay(450)
            pendingSeekDeltaSec = 0.0
            controller.seekAbsolute(target)
        }
    }

    fun retryStream() {
        val url = streamUrl ?: return
        val pos = controller.progress.value.positionSec.takeIf { it > 1.0 } ?: resumePosSec
        controller.load(url, startPosSec = pos, externalSubtitles = pendingExternalSubs)
    }

    fun exitPlayer() {
        seekDebounceJob?.cancel()
        stoppedReported = true
        val idToReport = currentItemId
        val pos = controller.progress.value.positionSec
        val msId = mediaSourceId
        val psId = playSessionId
        scope.launch {
            embyApi.reportPlaybackStopped(session, idToReport, msId, psId, pos)
            onExit()
        }
    }

    fun switchEpisode(target: EmbyItem) {
        if (target.id == currentItemId) {
            activePanel = OsdPanel.NONE
            return
        }
        seekDebounceJob?.cancel()
        pendingSeekDeltaSec = 0.0
        val prevId = currentItemId
        val prevPos = controller.progress.value.positionSec
        val prevMsId = mediaSourceId
        val prevPsId = playSessionId
        kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO
        ).launch {
            embyApi.reportPlaybackStopped(session, prevId, prevMsId, prevPsId, prevPos)
        }
        activePanel = OsdPanel.NONE
        stoppedReported = false
        playSessionId = java.util.UUID.randomUUID().toString().replace("-", "")
        mediaSourceId = null
        streamUrl = null
        pendingExternalSubs = emptyList()
        selectedSeasonId = target.seasonId ?: selectedSeasonId
        resumePosSec = if (target.userData?.played == true) 0.0
            else com.lumina.tv.data.emby.ticksToSeconds(target.userData?.playbackPositionTicks)
        currentItemId = target.id
        touchOsd()
    }

    LaunchedEffect(backExitHintVisible) {
        if (backExitHintVisible) {
            delay(2500)
            backExitHintVisible = false
        }
    }

    BackHandler {
        when {
            activePanel != OsdPanel.NONE -> activePanel = OsdPanel.NONE
            osdVisible -> osdVisible = false
            else -> {
                val now = System.currentTimeMillis()
                if (backExitHintVisible && now - lastBackPressMs <= 2500L) {
                    backExitHintVisible = false
                    exitPlayer()
                } else {
                    lastBackPressMs = now
                    backExitHintVisible = true
                }
            }
        }
    }

    // Keep TV screen awake, make window/container transparent, and guarantee stop report on exit
    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        val prevWindowBg = window?.decorView?.background
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window?.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
        rootContainer.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        videoSurfaceHost.visibility = View.VISIBLE
        subtitleOverlayHost.visibility = View.VISIBLE
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            subtitleOverlayHost.removeAllViews()
            subtitleOverlayHost.visibility = View.GONE
            videoSurfaceHost.removeAllViews()
            videoSurfaceHost.visibility = View.GONE
            rootContainer.setBackgroundColor(0xFF0B0E14.toInt())
            window?.setBackgroundDrawable(prevWindowBg)
            if (!stoppedReported) {
                stoppedReported = true
                val idToReport = currentItemId
                val pos = controller.progress.value.positionSec
                val msId = mediaSourceId
                val psId = playSessionId
                kotlinx.coroutines.CoroutineScope(
                    kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO
                ).launch {
                    embyApi.reportPlaybackStopped(session, idToReport, msId, psId, pos)
                }
            }
        }
    }

    // Lifecycle per controller instance with native SurfaceView beneath ComposeView
    DisposableEffect(controller) {
        controller.initialize()
        val surfaceView = SurfaceView(context).apply {
            keepScreenOn = true
            isFocusable = false
            isFocusableInTouchMode = false
            setZOrderOnTop(false)
            setZOrderMediaOverlay(false)
        }
        videoSurfaceHost.removeAllViews()
        videoSurfaceHost.addView(
            surfaceView,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        controller.attachSurfaceView(surfaceView)
        controller.attachSubtitleContainer(subtitleOverlayHost)
        onDispose {
            seekDebounceJob?.cancel()
            val pos = controller.progress.value.positionSec
            if (pos > 1.0) resumePosSec = pos
            controller.detachSubtitleContainer()
            controller.detachSurfaceView()
            videoSurfaceHost.removeAllViews()
            controller.destroy()
        }
    }

    // Instant cloud-safe metadata fetch & direct stream start; multi-season list loads in background
    LaunchedEffect(currentItemId) {
        runCatching {
            val detail = embyApi.getItemDetail(session, currentItemId)
            item = detail
            if (detail.type == "Episode" && !detail.seasonId.isNullOrBlank()) {
                selectedSeasonId = detail.seasonId
            }

            // Skip extra /PlaybackInfo call when detail already carries mediaSources (saves 1 Emby/cloud roundtrip)
            val detailSource = detail.mediaSources.firstOrNull()
            val (selectedSource, psId) = if (detailSource != null) {
                detailSource to playSessionId
            } else {
                val playInfo = runCatching { embyApi.getPlaybackInfo(session, currentItemId) }.getOrNull()
                val fetchedSource = playInfo?.mediaSources?.firstOrNull()
                val fetchedPs = playInfo?.playSessionId?.takeIf { it.isNotBlank() } ?: playSessionId
                fetchedSource to fetchedPs
            }

            val msId = selectedSource?.id
            mediaSourceId = msId
            playSessionId = psId
            pendingExternalSubs = if (selectedSource != null) {
                EmbyApiClient.buildExternalSubtitles(
                    serverUrl = session.serverUrl,
                    itemId = currentItemId,
                    mediaSource = selectedSource,
                    apiKey = session.accessToken,
                    serverType = session.serverType
                )
            } else {
                emptyList()
            }
            val url = EmbyApiClient.buildDirectStreamUrl(
                serverUrl = session.serverUrl,
                itemId = currentItemId,
                mediaSourceId = msId,
                apiKey = session.accessToken,
                playSessionId = psId,
                serverType = session.serverType
            )
            streamUrl = url

            launch {
                embyApi.reportPlaybackStart(session, currentItemId, msId, psId, resumePosSec)
            }

            if (detail.type == "Episode" && !detail.seriesId.isNullOrBlank()) {
                val sId = detail.seriesId
                launch {
                    val (seriesIntro, seriesOutro) = store.getSeriesSkipOverride(sId)
                    introSec = seriesIntro ?: prefs.defaultIntroSec
                    outroSec = seriesOutro ?: prefs.defaultOutroSec
                }
                if (loadedSeriesId != sId) {
                    launch {
                        runCatching {
                            coroutineScope {
                                val sDef = async {
                                    runCatching { embyApi.getSeasons(session, sId) }.getOrDefault(emptyList())
                                }
                                val eDef = async {
                                    embyApi.getEpisodes(session, sId, seasonId = null)
                                }
                                sDef.await() to eDef.await()
                            }
                        }.onSuccess { (rawSeasons, rawEpisodes) ->
                            seriesSeasons = sortSeriesSeasons(rawSeasons)
                            allSeriesEpisodes = sortSeriesEpisodes(rawEpisodes)
                            selectedSeasonId = detail.seasonId
                                ?: allSeriesEpisodes.firstOrNull { it.id == currentItemId }?.seasonId
                                ?: seriesSeasons.firstOrNull()?.id
                            loadedSeriesId = sId
                        }
                    }
                }
            } else if (detail.type != "Episode") {
                seriesSeasons = emptyList()
                allSeriesEpisodes = emptyList()
                selectedSeasonId = null
                loadedSeriesId = null
            }
        }
    }

    // Load URL whenever URL changes
    LaunchedEffect(controller, streamUrl) {
        val url = streamUrl ?: return@LaunchedEffect
        controller.load(url, startPosSec = resumePosSec, externalSubtitles = pendingExternalSubs)
    }

    // Keep selected season tab aligned with currently playing episode when opening Episodes panel
    LaunchedEffect(activePanel, currentItemId) {
        if (activePanel == OsdPanel.EPISODES) {
            val curSeason = allSeriesEpisodes.firstOrNull { it.id == currentItemId }?.seasonId
            if (!curSeason.isNullOrBlank()) {
                selectedSeasonId = curSeason
            }
        }
    }

    // Auto-advance across seasons on EOF (e.g. S01E12 -> S02E01)
    LaunchedEffect(playState.endedEof, currentItemId, allSeriesEpisodes) {
        if (playState.endedEof && !eofHandledForItem && allSeriesEpisodes.isNotEmpty()) {
            val curIdx = allSeriesEpisodes.indexOfFirst { it.id == currentItemId }
            val nextEp = if (curIdx >= 0 && curIdx + 1 < allSeriesEpisodes.size) allSeriesEpisodes[curIdx + 1] else null
            if (nextEp != null) {
                eofHandledForItem = true
                seekHintText = "即将播放下一集 ${nextEp.episodeBadge.orEmpty()}"
                delay(800)
                switchEpisode(nextEp)
            }
        }
    }

    // Immediately sync pause/unpause state and initial ready state to Emby
    LaunchedEffect(currentItemId, mediaSourceId, playSessionId, playState.isReady, playState.isPlaying) {
        val p = controller.progress.value
        if (playState.isReady && p.durationSec > 0.0) {
            val isPaused = !playState.isPlaying
            embyApi.reportPlaybackProgress(
                session = session,
                itemId = currentItemId,
                mediaSourceId = mediaSourceId,
                playSessionId = playSessionId,
                posSec = p.positionSec,
                isPaused = isPaused,
                eventName = if (isPaused) "pause" else "unpause"
            )
        }
    }

    // Report playback progress to Emby every 10 seconds
    LaunchedEffect(currentItemId, mediaSourceId, playSessionId, controller) {
        while (isActive) {
            delay(10_000)
            val s = controller.state.value
            val p = controller.progress.value
            if (s.isReady && p.durationSec > 0.0) {
                embyApi.reportPlaybackProgress(
                    session = session,
                    itemId = currentItemId,
                    mediaSourceId = mediaSourceId,
                    playSessionId = playSessionId,
                    posSec = p.positionSec,
                    isPaused = !s.isPlaying,
                    eventName = "timeupdate"
                )
            }
        }
    }

    // Auto-hide OSD with smooth fade-out after 4.5s idle (both playing & paused) when no panel is open
    LaunchedEffect(osdVisible, activePanel, lastOsdInteraction, playState.errorMessage) {
        if (osdVisible && activePanel == OsdPanel.NONE && playState.errorMessage == null) {
            delay(4500)
            if (System.currentTimeMillis() - lastOsdInteraction >= 4300) {
                osdVisible = false
            }
        }
    }

    // Auto-hide seek hint pill
    LaunchedEffect(seekHintText) {
        if (seekHintText != null) {
            delay(1200)
            seekHintText = null
        }
    }

    // Single 500ms coroutine loop for auto-skip intro & outro (zero root recompositions!)
    LaunchedEffect(
        currentItemId,
        skipEnabled,
        playState.isReady,
        playState.isPlaying,
        item?.chapters,
        introSec,
        outroSec,
        allSeriesEpisodes
    ) {
        if (!skipEnabled || !playState.isReady || !playState.isPlaying) {
            return@LaunchedEffect
        }
        while (isActive) {
            val p = controller.progress.value
            val dur = p.durationSec
            val pos = p.positionSec
            if (dur > 180.0) {
                val markers = resolveSkipMarkers(
                    chapters = item?.chapters.orEmpty(),
                    durationSec = dur,
                    fallbackIntroSec = introSec,
                    fallbackOutroSec = outroSec
                )
                val introEnd = markers.introEndSec
                if (!introSkippedForItem && introEnd != null) {
                    val introStart = markers.introStartSec ?: 0.0
                    val shouldSkip = if (markers.fromEmbyMarkers) {
                        pos >= introStart && pos < introEnd - 2.0
                    } else {
                        resumePosSec < 5.0 && pos in 0.5..(introEnd - 2.0)
                    }
                    if (shouldSkip) {
                        introSkippedForItem = true
                        controller.seekAbsolute(introEnd)
                        seekHintText = "已跳过片头 · ${formatDuration(introEnd)}"
                        delay(500)
                        continue
                    }
                }
                val creditsStart = markers.creditsStartSec
                if (!outroSkippedForItem && creditsStart != null && pos >= creditsStart) {
                    val curIdx = allSeriesEpisodes.indexOfFirst { it.id == currentItemId }
                    val nextEp = if (curIdx >= 0 && curIdx + 1 < allSeriesEpisodes.size) allSeriesEpisodes[curIdx + 1] else null
                    if (nextEp != null) {
                        outroSkippedForItem = true
                        seekHintText = "已跳过片尾 · 下一集 ${nextEp.episodeBadge.orEmpty()}"
                        switchEpisode(nextEp)
                        break
                    }
                }
            }
            delay(500)
        }
    }

    LaunchedEffect(osdVisible, activePanel, playState.errorMessage) {
        if (!osdVisible && activePanel == OsdPanel.NONE && playState.errorMessage == null) {
            panelOriginAction = null
            repeat(4) {
                delay(50)
                if (runCatching { rootFocus.requestFocus() }.isSuccess) return@LaunchedEffect
            }
            return@LaunchedEffect
        }
        val origin = panelOriginAction
        val target = when {
            playState.errorMessage != null -> errorFocus
            activePanel != OsdPanel.NONE -> panelFocus
            origin != null -> focusRequesterFor(origin)
            else -> playBtnFocus
        }
        repeat(5) {
            delay(40)
            if (runCatching { target.requestFocus() }.isSuccess) {
                if (activePanel == OsdPanel.NONE && origin != null) {
                    panelOriginAction = null
                }
                return@LaunchedEffect
            }
        }
        if (osdVisible && activePanel == OsdPanel.NONE && target != playBtnFocus) {
            panelOriginAction = null
            runCatching { playBtnFocus.requestFocus() }
        }
    }

    val idleFocusActive = !osdVisible && activePanel == OsdPanel.NONE && playState.errorMessage == null
    val bottomEnabled = activePanel == OsdPanel.NONE && playState.errorMessage == null

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { ev ->
                if (ev.nativeKeyEvent.action != KeyEvent.ACTION_DOWN) return@onPreviewKeyEvent false
                when (ev.nativeKeyEvent.keyCode) {
                    KeyEvent.KEYCODE_DPAD_CENTER,
                    KeyEvent.KEYCODE_ENTER -> {
                        if (idleFocusActive) {
                            controller.togglePause()
                            touchOsd()
                            true
                        } else {
                            touchOsd()
                            false
                        }
                    }
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                        controller.togglePause()
                        touchOsd()
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        if (idleFocusActive) {
                            queueRelativeSeek(-10.0)
                            true
                        } else {
                            touchOsd()
                            false
                        }
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (idleFocusActive) {
                            queueRelativeSeek(10.0)
                            true
                        } else {
                            touchOsd()
                            false
                        }
                    }
                    KeyEvent.KEYCODE_MEDIA_REWIND -> {
                        queueRelativeSeek(-10.0)
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                        queueRelativeSeek(10.0)
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_MENU -> {
                        if (idleFocusActive) {
                            touchOsd()
                            true
                        } else {
                            touchOsd()
                            false
                        }
                    }
                    else -> false
                }
            }
            .pointerInput(Unit) {
                detectTapGestures {
                    if (activePanel != OsdPanel.NONE) {
                        activePanel = OsdPanel.NONE
                    } else if (osdVisible) {
                        osdVisible = false
                    } else {
                        touchOsd()
                    }
                }
            }
    ) {
        // Dedicated invisible focus sink when OSD, side panels, and error overlay are closed
        Box(
            modifier = Modifier
                .size(1.dp)
                .focusRequester(rootFocus)
                .focusable(enabled = idleFocusActive)
        )

        // Crisp transparent outlined subtitles for non-ASS cues (e.g. SRT)
        if (playState.topSubtitleLines.isNotEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 64.dp, vertical = if (osdVisible) 104.dp else 32.dp)
            ) {
                OutlinedSubtitleText(
                    text = playState.topSubtitleLines.joinToString("\n"),
                    subScale = playState.subScale
                )
            }
        }
        if (playState.subtitleLines.isNotEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 64.dp, vertical = if (osdVisible) 100.dp else 44.dp)
            ) {
                OutlinedSubtitleText(
                    text = playState.subtitleLines.joinToString("\n"),
                    subScale = playState.subScale
                )
            }
        }

        // Live network speed indicator while buffering (isolated progress collector)
        if (playState.isBuffering && playState.errorMessage == null) {
            BufferingSpeedPill(
                progressFlow = controller.progress,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        // Error overlay with retry
        playState.errorMessage?.let { msg ->
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .liquidGlass(shape = RoundedCornerShape(22.dp), tone = GlassTone.MODAL, borderWidth = 1.25.dp)
                    .padding(28.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(msg, color = LuminaColors.Danger, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        LuminaButton(
                            text = "重试播放",
                            primary = true,
                            onClick = { retryStream() },
                            modifier = Modifier.focusRequester(errorFocus)
                        )
                        LuminaButton("返回", onClick = { exitPlayer() })
                    }
                }
            }
        }

        // Floating seek preview pill
        AnimatedVisibility(
            visible = seekHintText != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 42.dp)
        ) {
            Box(
                modifier = Modifier
                    .liquidGlass(shape = RoundedCornerShape(20.dp), tone = GlassTone.PILL)
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Text(
                    text = seekHintText.orEmpty(),
                    color = LuminaColors.Accent,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // Double-back exit confirmation hint pill (fullscreen)
        AnimatedVisibility(
            visible = backExitHintVisible,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(300)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 52.dp)
        ) {
            Box(
                modifier = Modifier
                    .liquidGlass(shape = RoundedCornerShape(20.dp), tone = GlassTone.PILL)
                    .padding(horizontal = 22.dp, vertical = 10.dp)
            ) {
                Text(
                    text = "再按一次返回键退出播放",
                    color = LuminaColors.TextPrimary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        // Translucent Top + Bottom OSD
        AnimatedVisibility(
            visible = osdVisible,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(450)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(Modifier.fillMaxSize()) {
                // Top bar
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .background(TopOsdScrim)
                        .padding(horizontal = 40.dp, vertical = 26.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 20.dp)
                    ) {
                        Text(
                            text = item?.displayTitle ?: "正在播放",
                            color = LuminaColors.TextPrimary,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item?.displaySubtitle?.let { SpecBadge(it, accent = true, onVideo = true) }
                            SpecBadge(playState.engineName, onVideo = true)
                            if (playState.resolution.isNotBlank()) SpecBadge(playState.resolution, onVideo = true)
                            if (playState.videoCodec.isNotBlank()) SpecBadge(playState.videoCodec.uppercase(), onVideo = true)
                            SpecBadge(if (playState.isHwDecEnabled) "零拷贝硬解" else "软解", onVideo = true)
                            SpecBadge(if (playState.assRenderMode == "canvas") "ASS Canvas" else "ASS OpenGL", onVideo = true)
                        }
                    }
                    OsdClockPill()
                }

                // Bottom floating Liquid Glass dock
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .background(BottomOsdScrim)
                        .padding(horizontal = 32.dp, vertical = 16.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .liquidGlass(shape = RoundedCornerShape(24.dp), tone = GlassTone.PANEL, borderWidth = 1.dp)
                            .padding(horizontal = 22.dp, vertical = 14.dp)
                    ) {
                        PlayerSeekBar(progressFlow = controller.progress)
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                        val playLabel = if (playState.isPlaying) "暂停" else "播放"
                        OsdCircleButton(
                            icon = if (playState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = playLabel,
                            primary = true,
                            enabled = bottomEnabled,
                            modifier = Modifier.focusRequester(playBtnFocus),
                            onFocused = { focusedActionLabel = playLabel },
                            onClick = { controller.togglePause(); touchOsd() }
                        )
                        OsdCircleButton(
                            icon = Icons.Rounded.Replay30,
                            contentDescription = "快退 30s",
                            enabled = bottomEnabled,
                            modifier = Modifier.focusRequester(rewindBtnFocus),
                            onFocused = { focusedActionLabel = "快退 30s" },
                            onClick = { queueRelativeSeek(-30.0); touchOsd() }
                        )
                        OsdCircleButton(
                            icon = Icons.Rounded.Forward30,
                            contentDescription = "快进 30s",
                            enabled = bottomEnabled,
                            modifier = Modifier.focusRequester(forwardBtnFocus),
                            onFocused = { focusedActionLabel = "快进 30s" },
                            onClick = { queueRelativeSeek(30.0); touchOsd() }
                        )
                        if (allSeriesEpisodes.size > 1) {
                            val epLabel = if (seriesSeasons.size > 1) {
                                "选集 (${seriesSeasons.size}季 · ${allSeriesEpisodes.size}集)"
                            } else {
                                "选集 (${allSeriesEpisodes.size})"
                            }
                            OsdCircleButton(
                                icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                                contentDescription = epLabel,
                                enabled = bottomEnabled,
                                modifier = Modifier.focusRequester(episodesBtnFocus),
                                onFocused = { focusedActionLabel = epLabel },
                                onClick = {
                                    panelOriginAction = BottomAction.EPISODES
                                    activePanel = OsdPanel.EPISODES
                                    touchOsd()
                                }
                            )
                        }
                        val skipLabel = if (skipEnabled) "片头片尾 · 开" else "片头片尾 · 关"
                        OsdCircleButton(
                            icon = Icons.Rounded.SkipNext,
                            contentDescription = skipLabel,
                            enabled = bottomEnabled,
                            modifier = Modifier.focusRequester(skipBtnFocus),
                            onFocused = { focusedActionLabel = skipLabel },
                            onClick = {
                                panelOriginAction = BottomAction.SKIP
                                activePanel = OsdPanel.SKIP
                                touchOsd()
                            }
                        )
                        val subLabel = "字幕 (${playState.subtitleTracks.size})"
                        OsdCircleButton(
                            icon = Icons.Rounded.Subtitles,
                            contentDescription = subLabel,
                            enabled = bottomEnabled,
                            modifier = Modifier.focusRequester(subBtnFocus),
                            onFocused = { focusedActionLabel = subLabel },
                            onClick = {
                                panelOriginAction = BottomAction.SUBTITLE
                                activePanel = OsdPanel.SUBTITLE
                                touchOsd()
                            }
                        )
                        val audioLabel = "音轨 (${playState.audioTracks.size})"
                        OsdCircleButton(
                            icon = Icons.Rounded.Audiotrack,
                            contentDescription = audioLabel,
                            enabled = bottomEnabled,
                            modifier = Modifier.focusRequester(audioBtnFocus),
                            onFocused = { focusedActionLabel = audioLabel },
                            onClick = {
                                panelOriginAction = BottomAction.AUDIO
                                activePanel = OsdPanel.AUDIO
                                touchOsd()
                            }
                        )
                        val speedLabel = "倍速 ${playState.speed}x"
                        OsdCircleButton(
                            icon = Icons.Rounded.Speed,
                            contentDescription = speedLabel,
                            enabled = bottomEnabled,
                            modifier = Modifier.focusRequester(speedBtnFocus),
                            onFocused = { focusedActionLabel = speedLabel },
                            onClick = {
                                panelOriginAction = BottomAction.SPEED
                                activePanel = OsdPanel.SPEED
                                touchOsd()
                            }
                        )
                        OsdCircleButton(
                            icon = Icons.Rounded.Info,
                            contentDescription = "播放信息",
                            enabled = bottomEnabled,
                            modifier = Modifier.focusRequester(infoBtnFocus),
                            onFocused = { focusedActionLabel = "播放信息" },
                            onClick = {
                                panelOriginAction = BottomAction.INFO
                                activePanel = OsdPanel.INFO
                                touchOsd()
                            }
                        )
                        Spacer(Modifier.weight(1f))
                        if (focusedActionLabel.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .liquidGlass(shape = RoundedCornerShape(20.dp), tone = GlassTone.PILL)
                                    .padding(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = focusedActionLabel,
                                    color = LuminaColors.TextPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    }
                }
            }
        }

        // Right-side modal picker panel
        AnimatedVisibility(
            visible = activePanel != OsdPanel.NONE,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 36.dp)
        ) {
            Column(
                modifier = Modifier
                    .width(340.dp)
                    .liquidGlass(shape = RoundedCornerShape(22.dp), tone = GlassTone.MODAL, borderWidth = 1.25.dp)
                    .padding(20.dp)
            ) {
                when (activePanel) {
                    OsdPanel.EPISODES -> {
                        val visibleEpisodes = remember(allSeriesEpisodes, selectedSeasonId, seriesSeasons) {
                            if (seriesSeasons.size <= 1 || selectedSeasonId.isNullOrBlank()) {
                                allSeriesEpisodes
                            } else {
                                allSeriesEpisodes.filter { it.seasonId == selectedSeasonId }
                            }
                        }
                        val headerText = if (seriesSeasons.size > 1) {
                            "选集（本季 ${visibleEpisodes.size} / 共 ${allSeriesEpisodes.size} 集）"
                        } else {
                            "选集（共 ${allSeriesEpisodes.size} 集）"
                        }
                        Text(headerText, color = LuminaColors.TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        if (seriesSeasons.size > 1) {
                            Spacer(Modifier.height(8.dp))
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                items(seriesSeasons, key = { it.id }) { s ->
                                    val label = when {
                                        s.indexNumber == 0 -> s.name.ifBlank { "特别篇" }
                                        s.indexNumber != null -> "S${s.indexNumber}"
                                        else -> s.name.ifBlank { "未知季" }
                                    }
                                    LuminaButton(
                                        text = label,
                                        primary = s.id == selectedSeasonId,
                                        compact = true,
                                        onClick = { selectedSeasonId = s.id }
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        val currentIdx = visibleEpisodes.indexOfFirst { it.id == currentItemId }.coerceAtLeast(0)
                        val epListState = rememberLazyListState()
                        LaunchedEffect(activePanel, selectedSeasonId, currentIdx) {
                            epListState.scrollToItem((currentIdx - 1).coerceAtLeast(0))
                        }
                        LazyColumn(
                            state = epListState,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.height(if (seriesSeasons.size > 1) 220.dp else 260.dp)
                        ) {
                            itemsIndexed(visibleEpisodes, key = { _, it -> it.id }) { idx, ep ->
                                val label = listOfNotNull(
                                    ep.episodeBadge ?: "E${idx + 1}",
                                    ep.name.takeIf { it.isNotBlank() }
                                ).joinToString(" · ")
                                PanelRow(
                                    label = label,
                                    selected = ep.id == currentItemId,
                                    modifier = if (idx == currentIdx) Modifier.focusRequester(panelFocus) else Modifier,
                                    onClick = { switchEpisode(ep) }
                                )
                            }
                        }
                    }
                    OsdPanel.SKIP -> {
                        val panelSkipMarkers = resolveSkipMarkers(
                            chapters = item?.chapters.orEmpty(),
                            durationSec = controller.progress.value.durationSec,
                            fallbackIntroSec = introSec,
                            fallbackOutroSec = outroSec
                        )
                        val sourceLabel = if (panelSkipMarkers.fromEmbyMarkers) "Emby 标记" else "本剧自定义 / 默认"
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("跳过片头片尾", color = LuminaColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                            SpecBadge(sourceLabel, accent = panelSkipMarkers.fromEmbyMarkers)
                        }
                        Spacer(Modifier.height(12.dp))
                        LuminaButton(
                            text = if (skipEnabled) "自动跳过：已开启" else "自动跳过：已关闭",
                            primary = skipEnabled,
                            modifier = Modifier.fillMaxWidth().focusRequester(panelFocus),
                            onClick = {
                                val next = !skipEnabled
                                skipEnabled = next
                                scope.launch { store.updateSkipIntroOutroEnabled(next) }
                            }
                        )
                        Spacer(Modifier.height(12.dp))
                        fun persistSkip(newIntro: Int, newOutro: Int) {
                            introSec = newIntro
                            outroSec = newOutro
                            val sId = item?.seriesId
                            scope.launch {
                                if (!sId.isNullOrBlank()) {
                                    store.saveSeriesSkipOverride(sId, newIntro, newOutro)
                                } else {
                                    store.updateDefaultSkipDurations(newIntro, newOutro)
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("片头 ${introSec}s", color = LuminaColors.TextSecondary, fontSize = 13.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                LuminaButton("-15s", compact = true, onClick = { persistSkip((introSec - 15).coerceAtLeast(0), outroSec) })
                                LuminaButton("+15s", compact = true, onClick = { persistSkip((introSec + 15).coerceAtMost(240), outroSec) })
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("片尾 ${outroSec}s", color = LuminaColors.TextSecondary, fontSize = 13.sp)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                LuminaButton("-15s", compact = true, onClick = { persistSkip(introSec, (outroSec - 15).coerceAtLeast(0)) })
                                LuminaButton("+15s", compact = true, onClick = { persistSkip(introSec, (outroSec + 15).coerceAtMost(240)) })
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        val curIdx = allSeriesEpisodes.indexOfFirst { it.id == currentItemId }
                        val nextEp = if (curIdx >= 0 && curIdx + 1 < allSeriesEpisodes.size) allSeriesEpisodes[curIdx + 1] else null
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            LuminaButton(
                                text = "跳过片头",
                                compact = true,
                                onClick = {
                                    val target = panelSkipMarkers.introEndSec ?: (controller.progress.value.positionSec + 90.0)
                                    introSkippedForItem = true
                                    controller.seekAbsolute(target)
                                    seekHintText = "已跳过片头 · ${formatDuration(target)}"
                                    activePanel = OsdPanel.NONE
                                }
                            )
                            if (nextEp != null) {
                                LuminaButton(
                                    text = "下一集 ${nextEp.episodeBadge.orEmpty()}".trim(),
                                    compact = true,
                                    onClick = { switchEpisode(nextEp) }
                                )
                            }
                        }
                    }
                    OsdPanel.SUBTITLE -> {
                        Text("字幕轨与调整", color = LuminaColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            LuminaButton(
                                "字号-",
                                modifier = Modifier.focusRequester(panelFocus),
                                onClick = { controller.setSubScale(playState.subScale - 0.1) }
                            )
                            LuminaButton("字号+", onClick = { controller.setSubScale(playState.subScale + 0.1) })
                            LuminaButton("关闭", onClick = { controller.selectSubtitle("no") })
                        }
                        Spacer(Modifier.height(8.dp))
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.height(220.dp)
                        ) {
                            items(playState.subtitleTracks, key = { it.id }) { tr ->
                                PanelRow(
                                    label = tr.displayLabel,
                                    selected = tr.id == playState.activeSubId,
                                    onClick = {
                                        controller.selectSubtitle(tr.id)
                                        activePanel = OsdPanel.NONE
                                    }
                                )
                            }
                        }
                    }
                    OsdPanel.AUDIO -> {
                        Text("音轨选择", color = LuminaColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(10.dp))
                        if (playState.audioTracks.isEmpty()) {
                            LuminaButton(
                                "关闭",
                                modifier = Modifier.focusRequester(panelFocus),
                                onClick = { activePanel = OsdPanel.NONE }
                            )
                        } else {
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.height(220.dp)
                            ) {
                                itemsIndexed(playState.audioTracks, key = { _, it -> it.id }) { idx, tr ->
                                    PanelRow(
                                        label = tr.displayLabel,
                                        selected = tr.id == playState.activeAudioId,
                                        modifier = if (idx == 0) Modifier.focusRequester(panelFocus) else Modifier,
                                        onClick = {
                                            controller.selectAudio(tr.id)
                                            activePanel = OsdPanel.NONE
                                        }
                                    )
                                }
                            }
                        }
                    }
                    OsdPanel.SPEED -> {
                        Text("播放倍速", color = LuminaColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(10.dp))
                        val speeds = listOf(0.75, 1.0, 1.25, 1.5, 2.0)
                        val focusIdx = speeds.indexOfFirst { kotlin.math.abs(playState.speed - it) < 0.01 }.coerceAtLeast(0)
                        speeds.forEachIndexed { idx, sp ->
                            PanelRow(
                                label = "${sp}x",
                                selected = kotlin.math.abs(playState.speed - sp) < 0.01,
                                modifier = if (idx == focusIdx) Modifier.focusRequester(panelFocus) else Modifier,
                                onClick = {
                                    controller.setSpeed(sp)
                                    activePanel = OsdPanel.NONE
                                }
                            )
                            Spacer(Modifier.height(6.dp))
                        }
                    }
                    OsdPanel.INFO -> {
                        Text("播放信息", color = LuminaColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(10.dp))
                        PlayerInfoLines(playState = playState, progressFlow = controller.progress)
                        Spacer(Modifier.height(10.dp))
                        LuminaButton(
                            "关闭",
                            modifier = Modifier.focusRequester(panelFocus),
                            onClick = { activePanel = OsdPanel.NONE }
                        )
                    }
                    OsdPanel.NONE -> Unit
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun OsdClockPill(modifier: Modifier = Modifier) {
    var clockText by remember {
        mutableStateOf(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date()))
    }
    LaunchedEffect(Unit) {
        val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        while (isActive) {
            clockText = fmt.format(Date())
            delay(15_000)
        }
    }
    Box(
        modifier = modifier
            .liquidGlass(shape = RoundedCornerShape(22.dp), tone = GlassTone.PILL)
            .padding(horizontal = 16.dp, vertical = 7.dp)
    ) {
        Text(
            text = clockText,
            color = LuminaColors.TextPrimary,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun BufferingSpeedPill(
    progressFlow: StateFlow<PlaybackProgress>,
    modifier: Modifier = Modifier
) {
    val progress by progressFlow.collectAsState()
    var showZeroHint by remember { mutableStateOf(false) }
    val hasSpeed = progress.networkSpeedBytesPerSec > 0L

    LaunchedEffect(hasSpeed) {
        if (hasSpeed) {
            showZeroHint = false
        } else {
            delay(350)
            showZeroHint = true
        }
    }

    if (!hasSpeed && !showZeroHint) return

    Box(
        modifier = modifier
            .liquidGlass(shape = RoundedCornerShape(20.dp), tone = GlassTone.PILL)
            .padding(horizontal = 20.dp, vertical = 10.dp)
    ) {
        Text(
            text = if (hasSpeed) formatNetworkSpeed(progress.networkSpeedBytesPerSec) else "连接中…",
            color = LuminaColors.Accent,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PlayerSeekBar(progressFlow: StateFlow<PlaybackProgress>) {
    val p by progressFlow.collectAsState()
    val frac = if (p.durationSec > 0.0) {
        (p.positionSec / p.durationSec).toFloat().coerceIn(0f, 1f)
    } else 0f
    val bufferedFrac = if (p.durationSec > 0.0) {
        ((p.positionSec + p.bufferedAheadSec) / p.durationSec).toFloat().coerceIn(frac, 1f)
    } else frac

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(formatDuration(p.positionSec), color = LuminaColors.TextPrimary, fontSize = 13.sp)
        Box(
            modifier = Modifier
                .weight(1f)
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color(0x44FFFFFF))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(bufferedFrac)
                    .height(4.dp)
                    .background(Color(0x5538BDF8))
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(frac)
                    .height(4.dp)
                    .background(LuminaColors.Accent)
            )
        }
        Text(formatDuration(p.durationSec), color = Color(0xFFE2E8F0), fontSize = 13.sp)
    }
}

@Composable
private fun PlayerInfoLines(
    playState: PlaybackState,
    progressFlow: StateFlow<PlaybackProgress>
) {
    val p by progressFlow.collectAsState()
    InfoLine("内核", playState.engineName)
    InfoLine("分辨率", playState.resolution.ifBlank { "—" })
    InfoLine("视频编码", playState.videoCodec.ifBlank { "—" })
    InfoLine("解码器", playState.hwdecCurrent.ifBlank { playState.hwdecMode })
    InfoLine("特效字幕", if (playState.assRenderMode == "canvas") "Canvas 兼容" else "OpenGL 独立线程")
    InfoLine("累计丢帧", playState.droppedFrames.toString())
    InfoLine("当前网速", formatNetworkSpeed(p.networkSpeedBytesPerSec))
    InfoLine("已缓冲", "${p.bufferedAheadSec.toInt()} 秒")
    InfoLine("字幕缩放", "%.1fx".format(playState.subScale))
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun OsdCircleButton(
    icon: ImageVector,
    contentDescription: String,
    primary: Boolean = false,
    enabled: Boolean = true,
    onFocused: () -> Unit = {},
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val animScale by animateFloatAsState(
        targetValue = if (focused) 1.12f else 1f,
        animationSpec = tween(durationMillis = 150),
        label = "circleBtnScale"
    )
    val fg = if (primary) LuminaColors.AccentOn else LuminaColors.TextPrimary

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(44.dp)
            .graphicsLayer {
                scaleX = animScale
                scaleY = animScale
            }
            .liquidGlass(
                shape = CircleShape,
                tone = if (primary) GlassTone.PRIMARY else GlassTone.SUBTLE,
                focused = focused,
                borderWidth = if (focused) 2.dp else 1.dp
            )
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = fg,
            modifier = Modifier.size(22.dp)
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun OutlinedSubtitleText(text: String, subScale: Double) {
    val baseStyle = TextStyle(
        fontSize = (25.0 * subScale).sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = (33.0 * subScale).sp
    )
    // Crisp black outline + soft drop shadow (zero background box)
    Text(
        text = text,
        textAlign = TextAlign.Center,
        color = Color(0xF0000000),
        style = baseStyle.copy(
            drawStyle = Stroke(width = 7f, join = StrokeJoin.Round),
            shadow = Shadow(
                color = Color(0xBB000000),
                offset = Offset(0f, 2f),
                blurRadius = 6f
            )
        )
    )
    Text(
        text = text,
        textAlign = TextAlign.Center,
        color = Color.White,
        style = baseStyle
    )
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun PanelRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val rowShape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .tvFocusHighlight(focused, rowShape, scale = 1.02f, borderWidth = 1.75.dp)
            .background(
                when {
                    selected && focused -> Color(0x4638BDF8)
                    selected -> Color(0x2E38BDF8)
                    focused -> Color(0x26FFFFFF)
                    else -> Color(0x18FFFFFF)
                },
                rowShape
            )
            .then(
                if (!focused && selected) Modifier.border(1.dp, LuminaGlass.RimPrimary, rowShape) else Modifier
            )
            .onFocusChanged { focused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Text(
            text = label,
            color = if (selected) LuminaColors.Accent else LuminaColors.TextPrimary,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun InfoLine(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = LuminaColors.TextSecondary, fontSize = 13.sp)
        Text(value, color = LuminaColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}
