package com.lumina.tv.player

import android.content.Context
import android.system.Os
import android.util.Log
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import dev.jdtech.mpv.MPVLib
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.io.File

class MpvPlayerController(
    private val context: Context,
    private val useHwDec: Boolean,
    private val cacheSizeMb: Int,
    private val defaultSubLang: String,
    private val defaultAudioLang: String,
    private val initialSubScale: Float,
    private val bufferDurationSec: Int = 120
) : PlayerEngine {
    private var mpv: MPVLib? = null
    private var isInitialized = false
    private var isDestroyed = false
    private var pendingUrl: String? = null
    private var pendingStartSec: Double = 0.0
    private var surfaceAttached = false

    private val _state = MutableStateFlow(
        PlaybackState(
            engineName = "MPV",
            hwdecMode = if (useHwDec) "mediacodec" else "no",
            subScale = initialSubScale.toDouble()
        )
    )
    override val state: StateFlow<PlaybackState> = _state

    private val observer = object : MPVLib.EventObserver {
        override fun event(eventId: Int) {
            when (eventId) {
                MPVLib.MpvEvent.MPV_EVENT_START_FILE -> {
                    _state.update { it.copy(isBuffering = true, errorMessage = null, endedEof = false) }
                }
                MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED -> {
                    refreshTracksAndMetadata()
                    _state.update { it.copy(isReady = true, isBuffering = false) }
                }
                MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART -> {
                    refreshTracksAndMetadata()
                    _state.update { it.copy(isBuffering = false) }
                }
                MPVLib.MpvEvent.MPV_EVENT_VIDEO_RECONFIG -> {
                    refreshMetadata()
                }
                MPVLib.MpvEvent.MPV_EVENT_END_FILE -> {
                    _state.update { it.copy(isPlaying = false, isBuffering = false, endedEof = true) }
                }
            }
        }

        override fun eventProperty(property: String) {}

        override fun eventProperty(property: String, value: Double) {
            when (property) {
                "time-pos" -> _state.update { it.copy(positionSec = value.coerceAtLeast(0.0)) }
                "duration" -> _state.update { it.copy(durationSec = value.coerceAtLeast(0.0)) }
                "speed" -> _state.update { it.copy(speed = value) }
                "demuxer-cache-duration" -> _state.update { it.copy(bufferedAheadSec = value.coerceAtLeast(0.0)) }
            }
        }

        override fun eventProperty(property: String, value: Boolean) {
            when (property) {
                "pause" -> _state.update { it.copy(isPlaying = !value) }
                "paused-for-cache" -> _state.update { it.copy(isBuffering = value) }
            }
        }

        override fun eventProperty(property: String, value: String) {
            when (property) {
                "hwdec-current" -> _state.update { it.copy(hwdecCurrent = value) }
                "video-codec" -> _state.update { it.copy(videoCodec = value) }
                "sid" -> _state.update { it.copy(activeSubId = value) }
                "aid" -> _state.update { it.copy(activeAudioId = value) }
            }
        }

        override fun eventProperty(property: String, value: Long) {
            when (property) {
                "track-list/count" -> refreshTracksAndMetadata()
                "cache-speed" -> _state.update { it.copy(networkSpeedBytesPerSec = value.coerceAtLeast(0L)) }
            }
        }
    }

    private fun prepareMpvConfigDir(): File {
        val dir = File(context.filesDir, "mpv").apply { mkdirs() }
        val fontTarget = listOf(
            "/system/fonts/MILanPro_Normal.ttf",
            "/system/fonts/NotoSansCJK-Regular.ttc",
            "/system/fonts/DroidSansFallback.ttf"
        ).firstOrNull { File(it).exists() }

        if (fontTarget != null) {
            val link = File(dir, "subfont.ttf")
            runCatching {
                if (link.exists() || runCatching { Os.lstat(link.absolutePath); true }.getOrDefault(false)) {
                    link.delete()
                }
                Os.symlink(fontTarget, link.absolutePath)
            }.onFailure {
                Log.w("LuminaMPV", "Failed to symlink CJK font: ${it.message}")
            }
        }
        return dir
    }

    override fun initialize(): Boolean {
        if (isInitialized) return true
        if (isDestroyed) return false
        return runCatching {
            val instance = MPVLib.create(context.applicationContext)
                ?: error("MPVLib.create returned null")
            val configDir = prepareMpvConfigDir()

            // Set all options BEFORE init() — tuned for 32-bit Android 9 Amlogic / Mali-G31 TVs
            instance.setOptionString("config", "yes")
            instance.setOptionString("config-dir", configDir.absolutePath)
            instance.setOptionString("profile", "fast")
            instance.setOptionString("vo", "gpu")
            instance.setOptionString("gpu-context", "android")
            instance.setOptionString("opengl-es", "yes")
            instance.setOptionString("gpu-dumb-mode", "yes")
            instance.setOptionString("fbo-format", "rgba8")
            instance.setOptionString("hwdec", if (useHwDec) "mediacodec,mediacodec-copy" else "no")
            instance.setOptionString("hwdec-codecs", "all")
            instance.setOptionString("vd-lavc-threads", "2")
            instance.setOptionString("hr-seek", "no")
            instance.setOptionString("ao", "audiotrack,opensles")
            instance.setOptionString("audio-buffer", "0.5")
            instance.setOptionString("slang", defaultSubLang)
            instance.setOptionString("alang", defaultAudioLang)
            instance.setOptionString("sub-auto", "fuzzy")
            instance.setOptionString("sub-ass-override", "no")
            instance.setOptionString("sub-fonts-dir", "/system/fonts")
            instance.setOptionString("sub-scale", initialSubScale.toString())
            instance.setOptionString("sub-font-size", "46")
            instance.setOptionString("sub-border-size", "2.5")
            instance.setOptionString("sub-shadow-offset", "1")
            instance.setOptionString("sub-margin-y", "36")
            instance.setOptionString("sub-fix-timing", "yes")
            instance.setOptionString("embeddedfonts", "yes")
            instance.setOptionString("cache", "yes")
            val capMb = (com.lumina.tv.data.store.bufferTargetBytesForDuration(bufferDurationSec) / (1024 * 1024))
                .coerceAtLeast(cacheSizeMb)
            instance.setOptionString("demuxer-max-bytes", "${capMb}MiB")
            instance.setOptionString("demuxer-max-back-bytes", "16MiB")
            instance.setOptionString("demuxer-readahead-secs", bufferDurationSec.coerceIn(20, 300).toString())
            instance.setOptionString("network-timeout", "15")
            instance.setOptionString("keep-open", "no")
            instance.setOptionString("save-position-on-quit", "no")
            instance.setOptionString("idle", "yes")
            // Do not echo authenticated URLs into logcat
            instance.setOptionString("msg-level", "all=warn")

            instance.init()
            instance.addObserver(observer)

            instance.observeProperty("time-pos", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)
            instance.observeProperty("duration", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)
            instance.observeProperty("speed", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)
            instance.observeProperty("pause", MPVLib.MpvFormat.MPV_FORMAT_FLAG)
            instance.observeProperty("paused-for-cache", MPVLib.MpvFormat.MPV_FORMAT_FLAG)
            instance.observeProperty("hwdec-current", MPVLib.MpvFormat.MPV_FORMAT_STRING)
            instance.observeProperty("video-codec", MPVLib.MpvFormat.MPV_FORMAT_STRING)
            instance.observeProperty("sid", MPVLib.MpvFormat.MPV_FORMAT_STRING)
            instance.observeProperty("aid", MPVLib.MpvFormat.MPV_FORMAT_STRING)
            instance.observeProperty("track-list/count", MPVLib.MpvFormat.MPV_FORMAT_INT64)
            instance.observeProperty("cache-speed", MPVLib.MpvFormat.MPV_FORMAT_INT64)
            instance.observeProperty("demuxer-cache-duration", MPVLib.MpvFormat.MPV_FORMAT_DOUBLE)

            mpv = instance
            isInitialized = true
            true
        }.getOrElse { err ->
            Log.e("LuminaMPV", "MPV init failed: ${err.message}")
            _state.update { it.copy(errorMessage = "播放器内核初始化失败: ${err.message}") }
            false
        }
    }

    override fun attachSurfaceView(surfaceView: SurfaceView) {
        surfaceView.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                attachSurface(holder.surface, surfaceView.width, surfaceView.height)
            }
            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                updateSurfaceSize(width, height)
            }
            override fun surfaceDestroyed(holder: SurfaceHolder) {
                detachSurface()
            }
        })
    }

    override fun detachSurfaceView() {
        detachSurface()
    }

    fun attachSurface(surface: Surface, width: Int, height: Int) {
        val m = mpv ?: return
        runCatching {
            m.attachSurface(surface)
            if (width > 0 && height > 0) {
                m.setPropertyString("android-surface-size", "${width}x${height}")
            }
            m.setPropertyString("force-window", "yes")
            surfaceAttached = true
            val url = pendingUrl
            if (url != null) {
                pendingUrl = null
                loadInternal(url, pendingStartSec)
            }
        }.onFailure {
            Log.e("LuminaMPV", "attachSurface failed: ${it.message}")
        }
    }

    fun updateSurfaceSize(width: Int, height: Int) {
        val m = mpv ?: return
        if (width > 0 && height > 0) {
            runCatching { m.setPropertyString("android-surface-size", "${width}x${height}") }
        }
    }

    fun detachSurface() {
        val m = mpv ?: return
        if (surfaceAttached) {
            runCatching {
                m.setPropertyString("vo", "null")
                m.detachSurface()
            }
            surfaceAttached = false
        }
    }

    override fun load(url: String, startPosSec: Double) {
        _state.update {
            it.copy(
                isReady = false,
                isBuffering = true,
                networkSpeedBytesPerSec = 0L,
                positionSec = startPosSec.coerceAtLeast(0.0),
                errorMessage = null,
                endedEof = false
            )
        }
        if (surfaceAttached && mpv != null) {
            loadInternal(url, startPosSec)
        } else {
            pendingUrl = url
            pendingStartSec = startPosSec
        }
    }

    private fun loadInternal(url: String, startPosSec: Double) {
        val m = mpv ?: return
        runCatching {
            m.setPropertyString("vo", "gpu")
            if (startPosSec > 5.0) {
                m.setPropertyString("start", "+${startPosSec.toLong()}")
            } else {
                m.setPropertyString("start", "none")
            }
            m.command(arrayOf("loadfile", url, "replace"))
            m.setPropertyBoolean("pause", false)
        }.onFailure {
            _state.update { s -> s.copy(isBuffering = false, errorMessage = "加载视频失败") }
        }
    }

    override fun togglePause() {
        val m = mpv ?: return
        runCatching {
            val currentlyPaused = m.getPropertyBoolean("pause") ?: false
            m.setPropertyBoolean("pause", !currentlyPaused)
        }
    }

    override fun setPaused(paused: Boolean) {
        val m = mpv ?: return
        runCatching { m.setPropertyBoolean("pause", paused) }
    }

    override fun seekRelative(deltaSeconds: Double) {
        val m = mpv ?: return
        runCatching { m.command(arrayOf("seek", deltaSeconds.toString(), "relative")) }
    }

    override fun seekAbsolute(posSeconds: Double) {
        val m = mpv ?: return
        runCatching { m.command(arrayOf("seek", posSeconds.coerceAtLeast(0.0).toString(), "absolute")) }
    }

    override fun setSpeed(speed: Double) {
        val m = mpv ?: return
        val clamped = speed.coerceIn(0.5, 2.5)
        runCatching { m.setPropertyDouble("speed", clamped) }
    }

    override fun selectSubtitle(idOrNo: String) {
        val m = mpv ?: return
        runCatching {
            m.setPropertyString("sid", idOrNo)
            _state.update { it.copy(activeSubId = idOrNo) }
            refreshTracksAndMetadata()
        }
    }

    override fun selectAudio(id: String) {
        val m = mpv ?: return
        runCatching {
            m.setPropertyString("aid", id)
            _state.update { it.copy(activeAudioId = id) }
            refreshTracksAndMetadata()
        }
    }

    override fun setSubScale(scale: Double) {
        val m = mpv ?: return
        val clamped = scale.coerceIn(0.6, 1.8)
        runCatching {
            m.setPropertyDouble("sub-scale", clamped)
            _state.update { it.copy(subScale = clamped) }
        }
    }

    override fun setSubDelay(delaySec: Double) {
        val m = mpv ?: return
        val clamped = delaySec.coerceIn(-10.0, 10.0)
        runCatching {
            m.setPropertyDouble("sub-delay", clamped)
            _state.update { it.copy(subDelaySec = clamped) }
        }
    }

    override fun cycleHwDec() {
        val m = mpv ?: return
        val next = when (_state.value.hwdecMode) {
            "mediacodec" -> "mediacodec-copy"
            "mediacodec-copy" -> "no"
            else -> "mediacodec"
        }
        runCatching {
            m.setPropertyString("hwdec", next)
            _state.update { it.copy(hwdecMode = next) }
        }
    }

    private fun refreshMetadata() {
        val m = mpv ?: return
        runCatching {
            val w = m.getPropertyInt("video-params/w") ?: 0
            val h = m.getPropertyInt("video-params/h") ?: 0
            val codec = m.getPropertyString("video-codec") ?: ""
            val hw = m.getPropertyString("hwdec-current") ?: ""
            _state.update {
                it.copy(
                    resolution = if (w > 0 && h > 0) "${w}x${h}" else it.resolution,
                    videoCodec = codec.ifBlank { it.videoCodec },
                    hwdecCurrent = hw
                )
            }
        }
    }

    private fun refreshTracksAndMetadata() {
        val m = mpv ?: return
        runCatching {
            val count = m.getPropertyInt("track-list/count") ?: 0
            val audio = mutableListOf<TrackInfo>()
            val subs = mutableListOf<TrackInfo>()
            var activeAudio = "auto"
            var activeSub = "no"
            for (i in 0 until count) {
                val type = m.getPropertyString("track-list/$i/type") ?: continue
                if (type != "audio" && type != "sub") continue
                val id = m.getPropertyInt("track-list/$i/id")?.toString() ?: continue
                val lang = m.getPropertyString("track-list/$i/lang").orEmpty()
                val title = m.getPropertyString("track-list/$i/title").orEmpty()
                val codec = m.getPropertyString("track-list/$i/codec").orEmpty()
                val selected = m.getPropertyBoolean("track-list/$i/selected") ?: false
                val info = TrackInfo(id, type, lang, title, codec, selected)
                if (type == "audio") {
                    audio.add(info)
                    if (selected) activeAudio = id
                } else {
                    subs.add(info)
                    if (selected) activeSub = id
                }
            }
            _state.update {
                it.copy(
                    audioTracks = audio,
                    subtitleTracks = subs,
                    activeAudioId = activeAudio,
                    activeSubId = activeSub
                )
            }
        }
        refreshMetadata()
    }

    override fun destroy() {
        if (isDestroyed) return
        isDestroyed = true
        val m = mpv ?: return
        mpv = null
        runCatching {
            m.removeObserver(observer)
            if (surfaceAttached) {
                m.detachSurface()
                surfaceAttached = false
            }
            m.destroy()
        }
    }
}
