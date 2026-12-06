package rhine.music.database.kotlin.audio

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** 手动缓存被取消（区别于网络 / 写入失败）。 */
class SongCacheCancelledException : Exception("缓存已取消")

/**
 * 手动缓存引擎：与「播放时自动缓存」完全独立的另一套 SimpleCache。
 *
 * - 目录在 filesDir 下（不是 cacheDir）：系统回收缓存目录时不能把用户手动缓存的歌删掉。
 * - 独立上限与独立 LRU 淘汰：播放缓存写满不会挤掉手动缓存的歌。
 * - 缓存键用 [SongCacheKeys] 的稳定键；播放侧由 [SongCacheRoutingFactory] 按键分流到本实例。
 * - 进程内单例：同一目录只允许一个 SimpleCache 实例。
 */
@OptIn(UnstableApi::class)
object SongCacheEngine {
    const val DEFAULT_LIMIT_MB = 1024
    val LIMIT_OPTIONS_MB = listOf(512, 1024, 2048, 4096)

    private const val PREFS_NAME = "rhine_kotlin_settings"
    private const val KEY_LIMIT_MB = "song_cache_limit_mb"
    private const val DIR_NAME = "song-cache"
    private const val AUDIO_DIR_NAME = "audio"
    private const val MAX_URL_KEYS = 256

    private val lock = Any()

    @Volatile
    private var cache: SimpleCache? = null

    @Volatile
    private var cacheLimitMb = 0

    @Volatile
    private var databaseProvider: StandaloneDatabaseProvider? = null

    /** 应用上下文：让只读查询 / 删除在进程重启后也能按需建起实例。 */
    @Volatile
    private var appContext: Context? = null

    private val activeWriters = ConcurrentHashMap<String, CacheWriter>()
    private val cancelledKeys = ConcurrentHashMap.newKeySet<String>()
    /** 已要求删除、等待在途下载收尾后补删的键（writer 可能在 removeResource 之后又落了半个文件）。 */
    private val removedKeys = ConcurrentHashMap.newKeySet<String>()
    /** 清空代数：下载途中发生过清空时，收尾要把自己的残留再删一次。 */
    @Volatile
    private var clearGeneration = 0

    /** 播放直链 → 稳定键的登记表（播放侧据它把 URL 映射到手动缓存槽位）。 */
    private val urlKeys = object : LinkedHashMap<String, String>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > MAX_URL_KEYS
    }

    /** 记住应用上下文（幂等）。 */
    fun rememberContext(context: Context) {
        appContext = context.applicationContext
    }

    /** 当前实例；尚未创建时按记住的上下文按需创建。 */
    private fun currentCache(): SimpleCache? = cache ?: appContext?.let { ensureCache(it) }

    /** 归一化到允许档位；手动缓存不提供「关闭」，过小或非法值落到默认档。 */
    fun normalizeLimitMb(limitMb: Int): Int = when {
        limitMb <= 0 -> DEFAULT_LIMIT_MB
        else -> LIMIT_OPTIONS_MB.firstOrNull { it >= limitMb } ?: LIMIT_OPTIONS_MB.last()
    }

    fun readLimitMb(context: Context): Int {
        val stored = runCatching {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getInt(KEY_LIMIT_MB, DEFAULT_LIMIT_MB)
        }.getOrDefault(DEFAULT_LIMIT_MB)
        return normalizeLimitMb(stored)
    }

    /** 持久化上限；空闲时立即重建实例，否则留待下次释放后生效。返回是否已即时生效。 */
    fun applyLimitMb(context: Context, limitMb: Int): Boolean {
        val normalized = normalizeLimitMb(limitMb)
        runCatching {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putInt(KEY_LIMIT_MB, normalized)
                .apply()
        }
        if (activeWriters.isNotEmpty()) return false
        if (RhineMediaService.isPlayerBusy()) return false
        synchronized(lock) { releaseLocked() }
        return true
    }

    /** 取（或按当前上限重建）手动缓存实例。 */
    fun ensureCache(context: Context): SimpleCache? {
        val limit = readLimitMb(context)
        synchronized(lock) {
            val existing = cache
            if (existing != null && cacheLimitMb == limit) return existing
            releaseLocked()
            val created = runCatching {
                val dir = File(File(context.filesDir, DIR_NAME), AUDIO_DIR_NAME)
                if (!dir.exists()) dir.mkdirs()
                val provider = databaseProvider ?: StandaloneDatabaseProvider(context).also { databaseProvider = it }
                SimpleCache(dir, LeastRecentlyUsedCacheEvictor(limit.toLong() * 1024L * 1024L), provider)
            }.getOrNull() ?: return null
            cache = created
            cacheLimitMb = limit
            return created
        }
    }

    /**
     * 手动缓存的数据源工厂（播放侧分流用）。
     *
     * 每次创建数据源时再取当前实例：改上限重建实例后，旧工厂不会继续用已释放的缓存。
     * 实例不可用时退回直连上游。
     */
    fun dataSourceFactory(context: Context, upstream: DataSource.Factory): DataSource.Factory {
        rememberContext(context)
        return DataSource.Factory {
            val target = ensureCache(context) ?: return@Factory upstream.createDataSource()
            CacheDataSource.Factory()
                .setCache(target)
                .setUpstreamDataSourceFactory(upstream)
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                .createDataSource()
        }
    }

    /** 指定稳定键是否已完整缓存。 */
    fun isCached(key: String): Boolean {
        if (key.isBlank()) return false
        val target = currentCache() ?: return false
        return runCatching {
            val cachedLength = target.getCachedLength(key, 0L, Long.MAX_VALUE)
            if (cachedLength <= 0L) return@runCatching false
            val contentLength = target.getContentMetadata(key).get(ContentMetadata.KEY_CONTENT_LENGTH, -1L)
            if (contentLength > 0L) cachedLength >= contentLength else true
        }.getOrDefault(false)
    }

    fun cachedBytes(key: String): Long {
        val target = currentCache() ?: return 0L
        return runCatching { target.getCachedBytes(key, 0L, Long.MAX_VALUE) }.getOrDefault(0L)
    }

    fun sizeBytes(): Long {
        val target = currentCache() ?: return 0L
        return runCatching { target.keys.sumOf { key -> target.getCachedBytes(key, 0L, Long.MAX_VALUE) } }
            .getOrDefault(0L)
    }

    fun keys(): Set<String> = runCatching { currentCache()?.keys?.toSet().orEmpty() }.getOrDefault(emptySet())

    /** 取消正在进行的下载（不会删除已写入的部分，下次会续传）。 */
    fun cancel(key: String) {
        cancelledKeys.add(key)
        activeWriters[key]?.let { writer -> runCatching { writer.cancel() } }
    }

    fun isDownloading(key: String): Boolean = activeWriters.containsKey(key)

    /** 删除一首已缓存歌曲的音频（清单由宿主同步删除）。 */
    fun remove(key: String) {
        removedKeys.add(key)
        cancel(key)
        val target = currentCache() ?: return
        runCatching { target.removeResource(key) }
    }

    /** 清空全部手动缓存的音频（含索引里已经没有的孤儿文件）。 */
    fun clearAll() {
        clearGeneration += 1
        activeWriters.keys.toList().forEach { key -> cancel(key) }
        val target = currentCache()
        if (target != null) {
            runCatching {
                target.keys.toList().forEach { key -> runCatching { target.removeResource(key) } }
            }
        }
        // 崩溃 / 取消留下的、索引里已经没有的分片：直接扫目录清掉（保留 SimpleCache 自己的 .uid 文件）。
        runCatching {
            val dir = appContext?.let { ctx -> File(File(ctx.filesDir, DIR_NAME), AUDIO_DIR_NAME) } ?: return@runCatching
            dir.walkTopDown().filter { it.isFile && it.name.endsWith(".exo") }.forEach { it.delete() }
        }
    }

    fun registerUrlKey(url: String, key: String) {
        if (url.isBlank() || key.isBlank()) return
        synchronized(urlKeys) { urlKeys[url] = key }
    }

    fun keyForUrl(url: String): String? = synchronized(urlKeys) { urlKeys[url] }

    /**
     * 把直链整首写入手动缓存。
     *
     * [onProgress] 在 IO 线程回调：0f..1f 为进度，负数表示总长度未知。
     * 已完整缓存时直接返回既有体积。
     */
    suspend fun download(
        context: Context,
        url: String,
        key: String,
        onProgress: (Float) -> Unit = {},
    ): Result<Long> = withContext(Dispatchers.IO) {
        if (url.isBlank() || key.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("缺少缓存地址或缓存键"))
        }
        val target = ensureCache(context)
            ?: return@withContext Result.failure(IllegalStateException("手动缓存不可用"))
        if (isCached(key)) return@withContext Result.success(cachedBytes(key))
        cancelledKeys.remove(key)
        removedKeys.remove(key)
        val generationAtStart = clearGeneration
        val upstream = DefaultDataSource.Factory(
            context,
            OkHttpDataSource.Factory(OkHttpClient()).setUserAgent(RhineMediaService.USER_AGENT),
        )
        val dataSource = CacheDataSource.Factory()
            .setCache(target)
            .setUpstreamDataSourceFactory(upstream)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
            .createDataSource()
        val spec = DataSpec.Builder().setUri(url).setKey(key).build()
        val writer = CacheWriter(
            dataSource,
            spec,
            null,
            object : CacheWriter.ProgressListener {
                override fun onProgress(requestLength: Long, bytesCached: Long, newBytesCached: Long) {
                    val fraction = if (requestLength > 0L) {
                        (bytesCached.toFloat() / requestLength.toFloat()).coerceIn(0f, 1f)
                    } else {
                        -1f
                    }
                    runCatching { onProgress(fraction) }
                }
            },
        )
        activeWriters[key] = writer
        try {
            writer.cache()
            if (cancelledKeys.remove(key)) {
                return@withContext Result.failure(SongCacheCancelledException())
            }
            if (!isCached(key)) {
                return@withContext Result.failure(IllegalStateException("缓存未写完"))
            }
            Result.success(cachedBytes(key))
        } catch (e: Exception) {
            if (cancelledKeys.remove(key)) {
                Result.failure(SongCacheCancelledException())
            } else {
                Result.failure(e)
            }
        } finally {
            activeWriters.remove(key)
            runCatching { dataSource.close() }
            // 下载途中被清空 / 删除：writer 可能在 removeResource 之后又写了一点，这里补删一次。
            if (generationAtStart != clearGeneration || removedKeys.remove(key)) {
                runCatching { currentCache()?.removeResource(key) }
            }
        }
    }

    private fun releaseLocked() {
        cache?.let { runCatching { it.release() } }
        cache = null
        cacheLimitMb = 0
    }
}
