package com.lumina.tv

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.lumina.tv.data.emby.EmbyApiClient
import com.lumina.tv.data.store.ServerStore
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class LuminaApp : Application(), ImageLoaderFactory {
    lateinit var baseOkHttp: OkHttpClient
        private set
    lateinit var embyApi: EmbyApiClient
        private set
    lateinit var serverStore: ServerStore
        private set

    override fun onCreate() {
        super.onCreate()
        baseOkHttp = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .connectionPool(ConnectionPool(8, 2, TimeUnit.MINUTES))
            .build()
        embyApi = EmbyApiClient(baseOkHttp)
        serverStore = ServerStore(this)
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .okHttpClient(baseOkHttp)
            .allowRgb565(true)
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizeBytes(28 * 1024 * 1024) // 28 MB fixed cap (RGB_565 doubles poster capacity)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("image_cache"))
                    .maxSizeBytes(32L * 1024L * 1024L) // 32 MB hard cap for 4GB TVs
                    .build()
            }
            .crossfade(200)
            .build()
    }
}
