package com.valortube.android

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import com.valortube.android.data.net.Http
import com.valortube.android.data.net.NewPipeDownloader
import org.schabi.newpipe.extractor.NewPipe

class StreamTubeApp : Application(), SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        Http.init(cacheDir)
        NewPipe.init(NewPipeDownloader())
        container = AppContainer(this)
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        // TV / low-RAM devices: smaller memory cache and no crossfades
        // (ytm-rs runs the stock loader on TV; per-thumb fade animation
        // is pure GPU cost on Sabrina-class hardware).
        val am = context.getSystemService(android.app.ActivityManager::class.java)
        val lowRam = am?.isLowRamDevice == true
        val isTv = (context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_TYPE_MASK) ==
            android.content.res.Configuration.UI_MODE_TYPE_TELEVISION
        val constrained = isTv || lowRam
        return ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { Http.client }))
                // Animated WebP / GIF in comments.
                if (android.os.Build.VERSION.SDK_INT >= 28) add(coil3.gif.AnimatedImageDecoder.Factory()) else add(coil3.gif.GifDecoder.Factory())
            }
            .memoryCache { MemoryCache.Builder().maxSizePercent(context, if (constrained) 0.12 else 0.2).build() }
            .diskCache { DiskCache.Builder().directory(cacheDir.resolve("images")).maxSizeBytes(200L * 1024 * 1024).build() }
            .crossfade(if (constrained) 0 else 180)
            .build()
    }
}
