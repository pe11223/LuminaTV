package com.lumina.tv.player

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.DecoderReuseEvaluation
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import io.github.peerless2012.ass.media.AssHandler
import io.github.peerless2012.ass.media.AssHandlerConfig
import io.github.peerless2012.ass.media.kt.withAssSupport
import io.github.peerless2012.ass.media.parser.AssSubtitleParserFactory
import io.github.peerless2012.ass.media.type.AssRenderType
import io.github.peerless2012.ass.media.widget.AssSubtitleView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

@OptIn(UnstableApi::class)
class ExoPlayerController(
    private val context: Context,
    private val baseOkHttp: OkHttpClient,
    private val initialSubScale: Float,
    private val bufferDurationSec: Int = 120,
    private val assRenderMode: String = "opengl",
    private val userAgent: String = "LuminaTV/1.1.0 (Android TV)"
) : PlayerEngine {

    private var player: ExoPlayer? = null
    private var trackSelector: DefaultTrackSelector? = null
    private var attachedSurfaceView: SurfaceView? = null
    private var assHandler: AssHandler? = null
    private var subtitleContainer: FrameLayout? = null
    private var assSubtitleView: AssSubtitleView? = null
    private val rxBytesCounter = AtomicLong(0L)
    private var lastTracks: Tracks = Tracks.EMPTY
    private var pollJob: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val speedTransferListener = object : TransferListener {
        override fun onTransferInitializing(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {}
        override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {}
        override fun onBytesTransferred(
            source: DataSource,
            dataSpec: DataSpec,
            isNetwork: Boolean,
            bytesTransferred: Int
        ) {
            if (bytesTransferred > 0) {
                rxBytesCounter.addAndGet(bytesTransferred.toLong())
            }
        }
        override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {}
    }

    private val _state = MutableStateFlow(
        PlaybackState(
            engineName = "Media3",
            hwdecMode = "mediacodec-surface",
            assRenderMode = if (assRenderMode == "canvas") "canvas" else "opengl",
            subScale = initialSubScale.toDouble()
        )
    )
    override val state: StateFlow<PlaybackState> = _state

    private val _progress = MutableStateFlow(PlaybackProgress())
    override val progress: StateFlow<PlaybackProgress> = _progress

    private val cloudSafeErrorPolicy = object : DefaultLoadErrorHandlingPolicy() {
        override fun getMinimumLoadableRetryCount(dataType: Int): Int = 3

        override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
            val exc = loadErrorInfo.exception
            val code = (exc as? HttpDataSource.InvalidResponseCodeException)?.responseCode
            if (code == 404 || code == 410) {
                Log.w("LuminaExo", "Non-retryable HTTP $code for .strm stream")
                return C.TIME_UNSET
            }
            if (code == 403 || code == 429 || code == 503) {
                val backoffMs = when (loadErrorInfo.errorCount) {
                    1 -> 3_000L
                    2 -> 6_000L
                    else -> 12_000L
                }
                Log.w("LuminaExo", "Rate-limit/throttle HTTP $code, backing off ${backoffMs}ms (attempt ${loadErrorInfo.errorCount})")
                return backoffMs
            }
            return (2_000L * loadErrorInfo.errorCount.coerceAtLeast(1)).coerceAtMost(8_000L)
        }
    }

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_BUFFERING -> {
                    _state.update { it.copy(isBuffering = true, errorMessage = null) }
                }
                Player.STATE_READY -> {
                    val p = player ?: return
                    val durSec = (p.duration.takeIf { d -> d > 0 } ?: 0L) / 1000.0
                    _progress.update { it.copy(durationSec = durSec) }
                    _state.update {
                        it.copy(
                            isReady = true,
                            isBuffering = false,
                            endedEof = false
                        )
                    }
                }
                Player.STATE_ENDED -> {
                    _state.update { it.copy(isPlaying = false, isBuffering = false, endedEof = true) }
                }
                Player.STATE_IDLE -> Unit
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(isPlaying = isPlaying) }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width > 0 && videoSize.height > 0) {
                _state.update { it.copy(resolution = "${videoSize.width}x${videoSize.height}") }
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            lastTracks = tracks
            val audioList = mutableListOf<TrackInfo>()
            val subList = mutableListOf<TrackInfo>()
            var activeAudio = "auto"
            var activeSub = "no"
            var videoCodec = _state.value.videoCodec

            tracks.groups.forEachIndexed { groupIdx, group ->
                when (group.type) {
                    C.TRACK_TYPE_VIDEO -> {
                        if (group.isSelected && group.length > 0) {
                            val fmt = group.getTrackFormat(0)
                            val mime = fmt.sampleMimeType.orEmpty().substringAfter('/')
                            if (mime.isNotBlank()) videoCodec = mime.uppercase()
                            if (fmt.width > 0 && fmt.height > 0 && _state.value.resolution.isBlank()) {
                                _state.update { it.copy(resolution = "${fmt.width}x${fmt.height}") }
                            }
                        }
                    }
                    C.TRACK_TYPE_AUDIO -> {
                        for (trackIdx in 0 until group.length) {
                            val fmt = group.getTrackFormat(trackIdx)
                            val id = "$groupIdx:$trackIdx"
                            val selected = group.isTrackSelected(trackIdx)
                            if (selected) activeAudio = id
                            audioList.add(
                                TrackInfo(
                                    id = id,
                                    type = "audio",
                                    lang = fmt.language.orEmpty(),
                                    title = fmt.label.orEmpty(),
                                    codec = fmt.sampleMimeType.orEmpty().substringAfter('/'),
                                    selected = selected
                                )
                            )
                        }
                    }
                    C.TRACK_TYPE_TEXT -> {
                        for (trackIdx in 0 until group.length) {
                            val fmt = group.getTrackFormat(trackIdx)
                            val id = "$groupIdx:$trackIdx"
                            val selected = group.isTrackSelected(trackIdx)
                            if (selected) activeSub = id
                            subList.add(
                                TrackInfo(
                                    id = id,
                                    type = "sub",
                                    lang = fmt.language.orEmpty(),
                                    title = fmt.label.orEmpty(),
                                    codec = fmt.sampleMimeType.orEmpty().substringAfter('/'),
                                    selected = selected
                                )
                            )
                        }
                    }
                }
            }

            _state.update {
                it.copy(
                    videoCodec = videoCodec,
                    audioTracks = audioList,
                    subtitleTracks = subList,
                    activeAudioId = activeAudio,
                    activeSubId = activeSub
                )
            }
        }

        override fun onCues(cueGroup: CueGroup) {
            val topRaw = mutableListOf<String>()
            val bottomRaw = mutableListOf<String>()
            for (cue in cueGroup.cues) {
                val text = cue.text?.toString() ?: continue
                val isTop = cue.line != Cue.DIMEN_UNSET &&
                    cue.lineType == Cue.LINE_TYPE_FRACTION &&
                    cue.line < 0.35f
                if (isTop) topRaw.add(text) else bottomRaw.add(text)
            }
            _state.update {
                it.copy(
                    topSubtitleLines = cleanAndDeduplicateSubtitleLines(topRaw),
                    subtitleLines = cleanAndDeduplicateSubtitleLines(bottomRaw)
                )
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            Log.e("LuminaExo", "Playback error: ${error.errorCodeName} (${error.message})")
            val httpCode = (error.cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode
            val msg = when (httpCode) {
                403, 429 -> "网盘限流或风控 (HTTP $httpCode)，请稍后再试"
                404, 410 -> "资源已失效或路径不存在 (HTTP $httpCode)"
                503 -> "上游网盘服务繁忙 (HTTP 503)，请稍后重试"
                else -> "Media3 播放出错: ${error.errorCodeName}"
            }
            _state.update {
                it.copy(
                    isBuffering = false,
                    isPlaying = false,
                    errorMessage = msg
                )
            }
        }
    }

    private val analytics = object : AnalyticsListener {
        override fun onVideoDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long
        ) {
            Log.i("LuminaExo", "Video decoder: $decoderName (${initializationDurationMs}ms)")
            _state.update { it.copy(hwdecCurrent = decoderName) }
        }

        override fun onDroppedVideoFrames(
            eventTime: AnalyticsListener.EventTime,
            droppedFrames: Int,
            elapsedMs: Long
        ) {
            _state.update { it.copy(droppedFrames = it.droppedFrames + droppedFrames) }
        }

        override fun onRenderedFirstFrame(
            eventTime: AnalyticsListener.EventTime,
            output: Any,
            renderTimeMs: Long
        ) {
            Log.i("LuminaExo", "First video frame rendered")
        }

        override fun onVideoInputFormatChanged(
            eventTime: AnalyticsListener.EventTime,
            format: androidx.media3.common.Format,
            decoderReuseEvaluation: DecoderReuseEvaluation?
        ) {
            val mime = format.sampleMimeType.orEmpty().substringAfter('/')
            if (mime.isNotBlank()) {
                _state.update { it.copy(videoCodec = mime.uppercase()) }
            }
        }
    }

    override fun initialize(): Boolean {
        if (player != null) return true
        return runCatching {
            val mediaOkHttp = baseOkHttp.newBuilder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .retryOnConnectionFailure(true)
                .build()

            val renderType = if (assRenderMode == "canvas") {
                AssRenderType.OVERLAY_CANVAS
            } else {
                AssRenderType.OVERLAY_OPEN_GL
            }
            Log.i("LuminaExo", "Initializing libass with renderType=$renderType")
            val handler = AssHandler(
                renderType,
                AssHandlerConfig(glyphSize = 5000, cacheSize = 48)
            ).apply {
                renderCallback = { render ->
                    render?.setFontScale(_state.value.subScale.toFloat())
                }
            }
            assHandler = handler

            val dataSourceFactory = OkHttpDataSource.Factory(mediaOkHttp)
                .setUserAgent(userAgent)
                .setTransferListener(speedTransferListener)
            val assSubtitleFactory = AssSubtitleParserFactory(handler)
            val subtitleFactory = ZlibUnwrappingSubtitleParserFactory(assSubtitleFactory)
            val extractorsFactory = ZlibAwareExtractorsFactory(subtitleFactory, handler)

            val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)
                .setSubtitleParserFactory(subtitleFactory)
                .setLoadErrorHandlingPolicy(cloudSafeErrorPolicy)

            val selector = DefaultTrackSelector(context).apply {
                setParameters(
                    buildUponParameters()
                        .setPreferredTextLanguages("chi", "zho", "zh", "chs", "sc", "zh-CN", "zh-Hans", "cht")
                        .setPreferredAudioLanguages("jpn", "ja", "chi", "zh")
                        .setSelectUndeterminedTextLanguage(true)
                )
            }
            trackSelector = selector

            val maxBufferMs = bufferDurationSec.coerceIn(30, 300) * 1000
            val minBufferMs = (maxBufferMs / 2).coerceIn(25_000, 60_000)
            val targetBytes = com.lumina.tv.data.store.bufferTargetBytesForDuration(bufferDurationSec)
            val loadControl = DefaultLoadControl.Builder()
                .setBufferDurationsMs(minBufferMs, maxBufferMs, 2_000, 4_000)
                .setTargetBufferBytes(targetBytes)
                .setPrioritizeTimeOverSizeThresholds(false)
                .setBackBuffer(20_000, true)
                .build()

            val renderersFactory = DefaultRenderersFactory(context)
                .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
                .setEnableDecoderFallback(true)
                .withAssSupport(handler)

            val exo = ExoPlayer.Builder(context, renderersFactory)
                .setMediaSourceFactory(mediaSourceFactory)
                .setTrackSelector(selector)
                .setLoadControl(loadControl)
                .build()

            exo.addListener(listener)
            exo.addAnalyticsListener(analytics)
            handler.init(exo)
            exo.playWhenReady = true
            player = exo
            attachedSurfaceView?.let { exo.setVideoSurfaceView(it) }
            mountAssView()

            pollJob = scope.launch {
                var lastSampleMs = SystemClock.elapsedRealtime()
                while (isActive) {
                    val now = SystemClock.elapsedRealtime()
                    val elapsedMs = (now - lastSampleMs).coerceAtLeast(1L)
                    val bytes = rxBytesCounter.getAndSet(0L)
                    val speedBps = (bytes * 1000L) / elapsedMs
                    lastSampleMs = now

                    val p = player
                    if (p != null && p.playbackState != Player.STATE_IDLE) {
                        val pos = (p.currentPosition.coerceAtLeast(0L)) / 1000.0
                        val dur = (p.duration.takeIf { d -> d > 0 } ?: 0L) / 1000.0
                        val bufferedAhead = ((p.bufferedPosition - p.currentPosition).coerceAtLeast(0L)) / 1000.0
                        _progress.value = PlaybackProgress(
                            positionSec = pos,
                            durationSec = dur,
                            bufferedAheadSec = bufferedAhead,
                            networkSpeedBytesPerSec = speedBps
                        )
                    } else {
                        _progress.update { it.copy(networkSpeedBytesPerSec = speedBps) }
                    }
                    delay(500)
                }
            }
            true
        }.getOrElse { err ->
            Log.e("LuminaExo", "ExoPlayer init failed: ${err.message}")
            _state.update { it.copy(errorMessage = "Media3 初始化失败: ${err.message}") }
            false
        }
    }

    override fun attachSurfaceView(surfaceView: SurfaceView) {
        attachedSurfaceView = surfaceView
        player?.setVideoSurfaceView(surfaceView)
    }

    override fun detachSurfaceView() {
        attachedSurfaceView?.let { player?.clearVideoSurfaceView(it) } ?: player?.clearVideoSurface()
        attachedSurfaceView = null
    }

    private fun mountAssView() {
        val container = subtitleContainer ?: return
        val handler = assHandler ?: return
        container.removeAllViews()
        val view = AssSubtitleView(context, handler).apply {
            isFocusable = false
            isFocusableInTouchMode = false
            visibility = if (_state.value.activeSubId == "no") View.GONE else View.VISIBLE
        }
        container.addView(
            view,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        assSubtitleView = view
    }

    override fun attachSubtitleContainer(container: FrameLayout) {
        subtitleContainer = container
        mountAssView()
    }

    override fun detachSubtitleContainer() {
        subtitleContainer?.removeAllViews()
        subtitleContainer = null
        assSubtitleView = null
    }

    override fun load(
        url: String,
        startPosSec: Double,
        externalSubtitles: List<ExternalSubtitle>
    ) {
        val p = player ?: return
        rxBytesCounter.set(0L)
        _progress.value = PlaybackProgress(positionSec = startPosSec.coerceAtLeast(0.0))
        _state.update {
            it.copy(
                isReady = false,
                isBuffering = true,
                droppedFrames = 0,
                topSubtitleLines = emptyList(),
                subtitleLines = emptyList(),
                errorMessage = null,
                endedEof = false
            )
        }
        val subConfigs = externalSubtitles.map { sub ->
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.url))
                .setMimeType(sub.mimeType)
                .setLanguage(sub.lang)
                .setLabel(sub.label)
                .setSelectionFlags(if (sub.isDefault) C.SELECTION_FLAG_DEFAULT else 0)
                .build()
        }
        val mediaItem = MediaItem.Builder()
            .setUri(url)
            .setSubtitleConfigurations(subConfigs)
            .build()
        val startMs = (startPosSec * 1000.0).toLong().coerceAtLeast(0L)
        p.setMediaItem(mediaItem, startMs)
        p.prepare()
        p.playWhenReady = true
    }

    override fun togglePause() {
        val p = player ?: return
        p.playWhenReady = !p.isPlaying
    }

    override fun setPaused(paused: Boolean) {
        player?.playWhenReady = !paused
    }

    override fun seekRelative(deltaSeconds: Double) {
        val p = player ?: return
        val targetMs = (p.currentPosition + (deltaSeconds * 1000.0).toLong())
            .coerceIn(0L, p.duration.takeIf { it > 0 } ?: Long.MAX_VALUE)
        p.seekTo(targetMs)
    }

    override fun seekAbsolute(posSeconds: Double) {
        val p = player ?: return
        p.seekTo((posSeconds * 1000.0).toLong().coerceAtLeast(0L))
    }

    override fun setSpeed(speed: Double) {
        val clamped = speed.coerceIn(0.5, 2.5)
        player?.setPlaybackSpeed(clamped.toFloat())
        _state.update { it.copy(speed = clamped) }
    }

    override fun selectSubtitle(idOrNo: String) {
        val selector = trackSelector ?: return
        val builder = selector.buildUponParameters()
        if (idOrNo == "no") {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            assSubtitleView?.visibility = View.GONE
            _state.update {
                it.copy(
                    activeSubId = "no",
                    topSubtitleLines = emptyList(),
                    subtitleLines = emptyList()
                )
            }
        } else {
            val parts = idOrNo.split(":")
            val gIdx = parts.getOrNull(0)?.toIntOrNull() ?: return
            val tIdx = parts.getOrNull(1)?.toIntOrNull() ?: return
            val group = lastTracks.groups.getOrNull(gIdx) ?: return
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            builder.clearOverridesOfType(C.TRACK_TYPE_TEXT)
            builder.setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, listOf(tIdx)))
            assSubtitleView?.visibility = View.VISIBLE
            _state.update { it.copy(activeSubId = idOrNo) }
        }
        selector.setParameters(builder)
    }

    override fun selectAudio(id: String) {
        val selector = trackSelector ?: return
        val parts = id.split(":")
        val gIdx = parts.getOrNull(0)?.toIntOrNull() ?: return
        val tIdx = parts.getOrNull(1)?.toIntOrNull() ?: return
        val group = lastTracks.groups.getOrNull(gIdx) ?: return
        selector.setParameters(
            selector.buildUponParameters()
                .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, listOf(tIdx)))
        )
        _state.update { it.copy(activeAudioId = id) }
    }

    override fun setSubScale(scale: Double) {
        val clamped = scale.coerceIn(0.6, 1.8)
        _state.update { it.copy(subScale = clamped) }
        assHandler?.render?.setFontScale(clamped.toFloat())
    }

    override fun setSubDelay(delaySec: Double) {
        _state.update { it.copy(subDelaySec = delaySec.coerceIn(-10.0, 10.0)) }
    }

    override fun destroy() {
        pollJob?.cancel()
        scope.cancel()
        detachSubtitleContainer()
        attachedSurfaceView = null
        val p = player
        player = null
        if (p != null) {
            p.removeListener(listener)
            p.removeAnalyticsListener(analytics)
            p.release()
        }
        assHandler?.release()
        assHandler = null
    }
}
