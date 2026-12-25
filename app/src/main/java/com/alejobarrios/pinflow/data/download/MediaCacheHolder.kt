package com.alejobarrios.pinflow.data.download

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.cache.CacheDataSink
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.alejobarrios.pinflow.data.extractor.MediaUrlExtractor
import com.alejobarrios.pinflow.domain.contract.HlsCacheProvider
import java.io.File
import okhttp3.OkHttpClient

@androidx.annotation.OptIn(UnstableApi::class)
class MediaCacheHolder private constructor(
    context: Context,
    okHttpClient: OkHttpClient,
) : HlsCacheProvider {

    private val appContext = context.applicationContext
    private val cacheDir = File(appContext.cacheDir, CACHE_DIR_NAME).apply { mkdirs() }
    private val databaseProvider = StandaloneDatabaseProvider(appContext)
    private val evictor = LeastRecentlyUsedCacheEvictor(MAX_CACHE_BYTES)
    private val simpleCache: SimpleCache = SimpleCache(cacheDir, evictor, databaseProvider)
    private val upstreamFactory = OkHttpDataSource.Factory(okHttpClient)

    override fun createReadOnlyCacheDataSourceFactory(): DataSource.Factory =
        CacheDataSource.Factory()
            .setCache(simpleCache)
            .setUpstreamDataSourceFactory(upstreamFactory)
            .setCacheWriteDataSinkFactory(null)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    override fun createWriteableCacheDataSourceFactory(): CacheDataSource.Factory =
        CacheDataSource.Factory()
            .setCache(simpleCache)
            .setUpstreamDataSourceFactory(upstreamFactory)
            .setCacheWriteDataSinkFactory(CacheDataSink.Factory().setCache(simpleCache))
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    override fun getCacheSizeBytes(): Long = runCatching { simpleCache.cacheSpace }.getOrDefault(0L)

    override fun clearCache() {
        runCatching {
            simpleCache.keys.toList().forEach { key ->
                runCatching { simpleCache.removeResource(key) }
            }
        }
    }

    override fun removeCachedUrl(url: String) {
        runCatching {
            val normalizedTarget = url.substringBefore('#')
            val matchingKeys = simpleCache.keys.toList().filter { key ->
                key == url || key.substringBefore('#') == normalizedTarget
            }
            matchingKeys.forEach { key ->
                runCatching { simpleCache.removeResource(key) }
            }
            runCatching { simpleCache.removeResource(url) }
        }
    }

    companion object {
        const val CACHE_DIR_NAME = "media3_hls_cache"
        const val MAX_CACHE_BYTES: Long = 250L * 1024L * 1024L

        @Volatile
        private var instance: MediaCacheHolder? = null

        @JvmOverloads
        fun getInstance(
            context: Context,
            okHttpClient: OkHttpClient = MediaUrlExtractor.defaultOkHttpClient(),
        ): MediaCacheHolder {
            return instance ?: synchronized(this) {
                instance ?: MediaCacheHolder(context, okHttpClient).also { instance = it }
            }
        }
    }
}
