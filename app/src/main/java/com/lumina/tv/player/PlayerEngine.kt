package com.lumina.tv.player

import android.view.SurfaceView
import kotlinx.coroutines.flow.StateFlow

interface PlayerEngine {
    val state: StateFlow<PlaybackState>
    fun initialize(): Boolean
    fun attachSurfaceView(surfaceView: SurfaceView)
    fun detachSurfaceView()
    fun load(url: String, startPosSec: Double = 0.0)
    fun togglePause()
    fun setPaused(paused: Boolean)
    fun seekRelative(deltaSeconds: Double)
    fun seekAbsolute(posSeconds: Double)
    fun setSpeed(speed: Double)
    fun selectSubtitle(idOrNo: String)
    fun selectAudio(id: String)
    fun setSubScale(scale: Double)
    fun setSubDelay(delaySec: Double)
    fun cycleHwDec()
    fun destroy()
}
