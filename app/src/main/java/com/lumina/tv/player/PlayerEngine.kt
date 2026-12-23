package com.lumina.tv.player

import android.view.SurfaceView
import android.widget.FrameLayout
import kotlinx.coroutines.flow.StateFlow

interface PlayerEngine {
    val state: StateFlow<PlaybackState>
    val progress: StateFlow<PlaybackProgress>
    fun initialize(): Boolean
    fun attachSurfaceView(surfaceView: SurfaceView)
    fun detachSurfaceView()
    fun attachSubtitleContainer(container: FrameLayout) {}
    fun detachSubtitleContainer() {}
    fun load(
        url: String,
        startPosSec: Double = 0.0,
        externalSubtitles: List<ExternalSubtitle> = emptyList()
    )
    fun togglePause()
    fun setPaused(paused: Boolean)
    fun seekRelative(deltaSeconds: Double)
    fun seekAbsolute(posSeconds: Double)
    fun setSpeed(speed: Double)
    fun selectSubtitle(idOrNo: String)
    fun selectAudio(id: String)
    fun setSubScale(scale: Double)
    fun setSubDelay(delaySec: Double)
    fun destroy()
}
