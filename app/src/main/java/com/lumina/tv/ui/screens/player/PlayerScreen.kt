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
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Replay30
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
import com.lumina.tv.data.store.PlayerPreferences
import com.lumina.tv.player.ExoPlayerController
import com.lumina.tv.player.MpvPlayerController
import com.lumina.tv.player.PlayerEngine
import com.lumina.tv.player.formatNetworkSpeed
import com.lumina.tv.ui.components.LuminaButton
import com.lumina.tv.ui.components.SpecBadge
import com.lumina.tv.ui.theme.LuminaColors
import com.lumina.tv.ui.theme.tvFocusHighlight
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class OsdPanel { NONE, EPISODES, SUBTITLE, AUDIO, SPEED, INFO }

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun PlayerScreen(
    itemId: String,
    startSec: Double,
    session: ServerSession,
    prefs: PlayerPreferences,
    embyApi: EmbyApiClient,
    rootContainer: FrameLayout,
    videoSurfaceHost: FrameLayout,
    subtitleOverlayHost: FrameLayout,
    onExit: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val rootFocus = remember { FocusRequester() }
    val playBtnFocus = remember { FocusRequester() }
    val panelFocus = remember { FocusRequester() }
    val errorFocus = remember { FocusRequester() }

    var currentItemId by remember(itemId) { mutableStateOf(itemId) }
    var activeEngine by remember { mutableStateOf(if (prefs.playerEngine == "mpv") "mpv" else "exo") }
    var resumePosSec by remember { mutableDoubleStateOf(startSec) }
    var streamUrl by remember { mutableStateOf<String?>(null) }
    var item by remember { mutableStateOf<EmbyItem?>(null) }
    var seriesEpisodes by remember { mutableStateOf<List<EmbyItem>>(emptyList()) }
    var loadedSeriesKey by remember { mutableStateOf<String?>(null) }
    var mediaSourceId by remember { mutableStateOf<String?>(null) }
    var playSessionId by remember(itemId) { mutableStateOf(java.util.UUID.randomUUID().toString().replace("-", "")) }
    var stoppedReported by remember(itemId) { mutableStateOf(false) }

    val controller: PlayerEngine = remember(activeEngine) {
        if (activeEngine == "mpv") {
            MpvPlayerController(
                context = context,
                useHwDec = prefs.useHwDec,
                cacheSizeMb = prefs.cacheSizeMb,
                defaultSubLang = prefs.defaultSubLang,
                defaultAudioLang = prefs.defaultAudioLang,
                initialSubScale = prefs.subScale,
                bufferDurationSec = prefs.bufferDurationSec
            )
        } else {
            ExoPlayerController(
                context = context,
                initialSubScale = prefs.subScale,
                bufferDurationSec = prefs.bufferDurationSec
            )
        }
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

    fun switchEngine() {
        val currentPos = controller.state.value.positionSec
        if (currentPos > 1.0) resumePosSec = currentPos
        activePanel = OsdPanel.NONE
        activeEngine = if (activeEngine == "exo") "mpv" else "exo"
        touchOsd()
    }

    fun exitPlayer() {
        stoppedReported = true
        val idToReport = currentItemId
        val pos = controller.state.value.positionSec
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
        val prevId = currentItemId
        val prevPos = controller.state.value.positionSec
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
        resumePosSec = if (target.userData?.played == true) 0.0
            else com.lumina.tv.data.emby.ticksToSeconds(target.userData?.playbackPositionTicks)
        currentItemId = target.id
        touchOsd()
    }

    BackHandler {
        when {
            activePanel != OsdPanel.NONE -> activePanel = OsdPanel.NONE
            osdVisible -> osdVisible = false
            else -> exitPlayer()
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
                val pos = controller.state.value.positionSec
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

    // Lifecycle per engine instance with native SurfaceView beneath ComposeView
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
            val pos = controller.state.value.positionSec
            if (pos > 1.0) resumePosSec = pos
            controller.detachSubtitleContainer()
            controller.detachSurfaceView()
            videoSurfaceHost.removeAllViews()
            controller.destroy()
        }
    }

    // Fetch metadata, sibling episodes & direct stream URL whenever current item changes
    LaunchedEffect(currentItemId) {
        runCatching {
            val detail = embyApi.getItemDetail(session, currentItemId)
            item = detail
            if (detail.type == "Episode" && !detail.seriesId.isNullOrBlank()) {
                val key = "${detail.seriesId}:${detail.seasonId.orEmpty()}"
                if (loadedSeriesKey != key) {
                    runCatching {
                        embyApi.getEpisodes(session, detail.seriesId, detail.seasonId)
                    }.onSuccess { eps ->
                        seriesEpisodes = eps
                        loadedSeriesKey = key
                    }
                }
            } else if (detail.type != "Episode") {
                seriesEpisodes = emptyList()
                loadedSeriesKey = null
            }
            val playInfo = runCatching { embyApi.getPlaybackInfo(session, currentItemId) }.getOrNull()
            val msId = playInfo?.mediaSources?.firstOrNull()?.id
                ?: detail.mediaSources.firstOrNull()?.id
            val psId = playInfo?.playSessionId?.takeIf { it.isNotBlank() } ?: playSessionId
            mediaSourceId = msId
            playSessionId = psId
            val url = EmbyApiClient.buildDirectStreamUrl(
                serverUrl = session.serverUrl,
                itemId = currentItemId,
                mediaSourceId = msId,
                apiKey = session.accessToken,
                playSessionId = psId
            )
            streamUrl = url
            embyApi.reportPlaybackStart(session, currentItemId, msId, psId, resumePosSec)
        }
    }

    // Load URL whenever URL or active engine changes
    LaunchedEffect(controller, streamUrl) {
        val url = streamUrl ?: return@LaunchedEffect
        controller.load(url, startPosSec = resumePosSec)
    }

    // Immediately sync pause/unpause state and initial ready state to Emby
    LaunchedEffect(currentItemId, mediaSourceId, playSessionId, playState.isReady, playState.isPlaying) {
        if (playState.isReady && playState.durationSec > 0.0) {
            val isPaused = !playState.isPlaying
            embyApi.reportPlaybackProgress(
                session = session,
                itemId = currentItemId,
                mediaSourceId = mediaSourceId,
                playSessionId = playSessionId,
                posSec = playState.positionSec,
                isPaused = isPaused,
                eventName = if (isPaused) "pause" else "unpause"
            )
        }
    }

    // Report playback progress to Emby every 10 seconds
    LaunchedEffect(currentItemId, mediaSourceId, playSessionId, controller) {
        while (true) {
            delay(10_000)
            val s = controller.state.value
            if (s.isReady && s.durationSec > 0.0) {
                embyApi.reportPlaybackProgress(
                    session = session,
                    itemId = currentItemId,
                    mediaSourceId = mediaSourceId,
                    playSessionId = playSessionId,
                    posSec = s.positionSec,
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

    LaunchedEffect(osdVisible, activePanel, playState.errorMessage) {
        val target = when {
            playState.errorMessage != null -> errorFocus
            activePanel != OsdPanel.NONE -> panelFocus
            osdVisible -> playBtnFocus
            else -> rootFocus
        }
        repeat(4) {
            delay(50)
            if (runCatching { target.requestFocus() }.isSuccess) return@LaunchedEffect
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
                            controller.seekRelative(-10.0)
                            val target = (playState.positionSec - 10.0).coerceAtLeast(0.0)
                            seekHintText = "-10s · ${formatDuration(target)}"
                            true
                        } else {
                            touchOsd()
                            false
                        }
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (idleFocusActive) {
                            controller.seekRelative(10.0)
                            val target = (playState.positionSec + 10.0)
                                .coerceAtMost(playState.durationSec.coerceAtLeast(0.0))
                            seekHintText = "+10s · ${formatDuration(target)}"
                            true
                        } else {
                            touchOsd()
                            false
                        }
                    }
                    KeyEvent.KEYCODE_MEDIA_REWIND -> {
                        controller.seekRelative(-10.0)
                        val target = (playState.positionSec - 10.0).coerceAtLeast(0.0)
                        seekHintText = "-10s · ${formatDuration(target)}"
                        true
                    }
                    KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                        controller.seekRelative(10.0)
                        val target = (playState.positionSec + 10.0)
                            .coerceAtMost(playState.durationSec.coerceAtLeast(0.0))
                        seekHintText = "+10s · ${formatDuration(target)}"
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

        // Crisp transparent outlined subtitles for Media3 (top OP/note + bottom dialogue)
        if (activeEngine == "exo" && playState.topSubtitleLines.isNotEmpty()) {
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
        if (activeEngine == "exo" && playState.subtitleLines.isNotEmpty()) {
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

        // Live network speed indicator while buffering
        if (playState.isBuffering && playState.errorMessage == null) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xAA0B0E14))
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                Text(
                    text = formatNetworkSpeed(playState.networkSpeedBytesPerSec),
                    color = LuminaColors.Accent,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        // Error overlay with 1-click fallback to the other engine
        playState.errorMessage?.let { msg ->
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xEE131926))
                    .padding(28.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(msg, color = LuminaColors.Danger, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        LuminaButton(
                            text = if (activeEngine == "exo") "改用 MPV 播放" else "改用 Media3 播放",
                            primary = true,
                            onClick = { switchEngine() },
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
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xCC0B0E14))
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

        // Translucent Top + Bottom OSD
        AnimatedVisibility(
            visible = osdVisible,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(450)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(Modifier.fillMaxSize()) {
                // Top bar
                Column(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(listOf(Color(0xCC06090F), Color.Transparent))
                        )
                        .padding(horizontal = 40.dp, vertical = 26.dp)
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
                        item?.displaySubtitle?.let { SpecBadge(it, accent = true) }
                        SpecBadge(playState.engineName)
                        if (playState.resolution.isNotBlank()) SpecBadge(playState.resolution)
                        if (playState.videoCodec.isNotBlank()) SpecBadge(playState.videoCodec.uppercase())
                        SpecBadge(if (playState.isHwDecEnabled) "零拷贝硬解" else "软解")
                    }
                }

                // Bottom bar
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(listOf(Color.Transparent, Color(0xDD06090F)))
                        )
                        .padding(start = 40.dp, end = 40.dp, top = 16.dp, bottom = 16.dp)
                ) {
                    val progress = if (playState.durationSec > 0.0) {
                        (playState.positionSec / playState.durationSec).toFloat().coerceIn(0f, 1f)
                    } else 0f
                    val bufferedProgress = if (playState.durationSec > 0.0) {
                        ((playState.positionSec + playState.bufferedAheadSec) / playState.durationSec)
                            .toFloat()
                            .coerceIn(progress, 1f)
                    } else progress

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(formatDuration(playState.positionSec), color = LuminaColors.TextPrimary, fontSize = 13.sp)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(Color(0x44FFFFFF))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(bufferedProgress)
                                    .height(4.dp)
                                    .background(Color(0x5538BDF8))
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(progress)
                                    .height(4.dp)
                                    .background(LuminaColors.Accent)
                            )
                        }
                        Text(formatDuration(playState.durationSec), color = LuminaColors.TextSecondary, fontSize = 13.sp)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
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
                            onFocused = { focusedActionLabel = "快退 30s" },
                            onClick = { controller.seekRelative(-30.0); touchOsd() }
                        )
                        OsdCircleButton(
                            icon = Icons.Rounded.Forward30,
                            contentDescription = "快进 30s",
                            enabled = bottomEnabled,
                            onFocused = { focusedActionLabel = "快进 30s" },
                            onClick = { controller.seekRelative(30.0); touchOsd() }
                        )
                        if (seriesEpisodes.size > 1) {
                            val epLabel = "选集 (${seriesEpisodes.size})"
                            OsdCircleButton(
                                icon = Icons.Rounded.PlaylistPlay,
                                contentDescription = epLabel,
                                enabled = bottomEnabled,
                                onFocused = { focusedActionLabel = epLabel },
                                onClick = { activePanel = OsdPanel.EPISODES; touchOsd() }
                            )
                        }
                        val subLabel = "字幕 (${playState.subtitleTracks.size})"
                        OsdCircleButton(
                            icon = Icons.Rounded.Subtitles,
                            contentDescription = subLabel,
                            enabled = bottomEnabled,
                            onFocused = { focusedActionLabel = subLabel },
                            onClick = { activePanel = OsdPanel.SUBTITLE; touchOsd() }
                        )
                        val audioLabel = "音轨 (${playState.audioTracks.size})"
                        OsdCircleButton(
                            icon = Icons.Rounded.Audiotrack,
                            contentDescription = audioLabel,
                            enabled = bottomEnabled,
                            onFocused = { focusedActionLabel = audioLabel },
                            onClick = { activePanel = OsdPanel.AUDIO; touchOsd() }
                        )
                        val speedLabel = "倍速 ${playState.speed}x"
                        OsdCircleButton(
                            icon = Icons.Rounded.Speed,
                            contentDescription = speedLabel,
                            enabled = bottomEnabled,
                            onFocused = { focusedActionLabel = speedLabel },
                            onClick = { activePanel = OsdPanel.SPEED; touchOsd() }
                        )
                        val engineLabel = "内核: ${playState.engineName}"
                        OsdCircleButton(
                            icon = Icons.Rounded.Memory,
                            contentDescription = engineLabel,
                            enabled = bottomEnabled,
                            onFocused = { focusedActionLabel = engineLabel },
                            onClick = { switchEngine() }
                        )
                        OsdCircleButton(
                            icon = Icons.Rounded.Info,
                            contentDescription = "播放信息",
                            enabled = bottomEnabled,
                            onFocused = { focusedActionLabel = "播放信息" },
                            onClick = { activePanel = OsdPanel.INFO; touchOsd() }
                        )
                        Spacer(Modifier.weight(1f))
                        if (focusedActionLabel.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0x88131926))
                                    .padding(horizontal = 12.dp, vertical = 5.dp)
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
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xEE131926))
                    .padding(20.dp)
            ) {
                when (activePanel) {
                    OsdPanel.EPISODES -> {
                        Text("选集（共 ${seriesEpisodes.size} 集）", color = LuminaColors.TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(10.dp))
                        val currentIdx = seriesEpisodes.indexOfFirst { it.id == currentItemId }.coerceAtLeast(0)
                        val epListState = rememberLazyListState()
                        LaunchedEffect(activePanel, currentIdx) {
                            epListState.scrollToItem((currentIdx - 1).coerceAtLeast(0))
                        }
                        LazyColumn(
                            state = epListState,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.height(260.dp)
                        ) {
                            itemsIndexed(seriesEpisodes, key = { _, it -> it.id }) { idx, ep ->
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
                        InfoLine("内核", playState.engineName)
                        InfoLine("分辨率", playState.resolution.ifBlank { "—" })
                        InfoLine("视频编码", playState.videoCodec.ifBlank { "—" })
                        InfoLine("解码器", playState.hwdecCurrent.ifBlank { playState.hwdecMode })
                        InfoLine("累计丢帧", playState.droppedFrames.toString())
                        InfoLine("当前网速", formatNetworkSpeed(playState.networkSpeedBytesPerSec))
                        InfoLine("已缓冲", "${playState.bufferedAheadSec.toInt()} 秒")
                        InfoLine("字幕缩放", "%.1fx".format(playState.subScale))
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
    val bg = when {
        primary && focused -> LuminaColors.Accent
        primary -> Color(0xFF0EA5E9)
        focused -> Color(0xFF263552)
        else -> Color(0x88131926)
    }
    val fg = if (primary) LuminaColors.AccentOn else LuminaColors.TextPrimary

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(44.dp)
            .tvFocusHighlight(
                focused = focused,
                shape = CircleShape,
                scale = 1.12f,
                borderWidth = 2.5.dp,
                borderColor = if (primary) Color.White else LuminaColors.Accent
            )
            .background(bg)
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
    Box(
        modifier = modifier
            .fillMaxWidth()
            .tvFocusHighlight(focused, RoundedCornerShape(8.dp), scale = 1.02f, borderWidth = 2.dp)
            .background(
                when {
                    selected -> LuminaColors.AccentSoft
                    focused -> Color(0xFF263552)
                    else -> Color(0x550B0E14)
                }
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
