package com.lumina.tv

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.lumina.tv.data.emby.EmbyApiClient
import com.lumina.tv.data.store.ServerStore

class LuminaApp : Application(), ImageLoaderFactory {
    lateinit var embyApi: EmbyApiClient
        private set
    lateinit var serverStore: ServerStore
        private set

    override fun onCreate() {
        super.onCreate()
        embyApi = EmbyApiClient()
        serverStore = ServerStore(this)
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.18)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(32L * 1024L * 1024L) // 32 MB hard cap for 4GB TVs
                    .build()
            }
            .crossfade(true)
            .build()
    }
}
