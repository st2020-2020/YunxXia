package app.yunxia

import android.app.Application
import app.yunxia.core.data.DataGraph
import app.yunxia.core.data.DataGraphProvider
import app.yunxia.core.data.DataGraphs
import app.yunxia.update.AppUpdates
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import okio.Path.Companion.toOkioPath

class YunxiaApp : Application(), DataGraphProvider, SingletonImageLoader.Factory {

    internal val updates by lazy { AppUpdates(this) }

    override val dataGraph: DataGraph by lazy { DataGraphs.create(this) }

    /** Thumbnails are cached by a stable key ("account/bucket/key@etag"), never by the presigned URL. */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory()) }
            .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.25).build() }
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve("thumbnails").toOkioPath())
                    .maxSizeBytes(256L * 1024 * 1024)
                    .build()
            }
            .crossfade(true)
            .build()
}
