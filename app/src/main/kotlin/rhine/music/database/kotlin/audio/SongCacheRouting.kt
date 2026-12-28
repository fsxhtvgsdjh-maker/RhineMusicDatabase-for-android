package rhine.music.database.kotlin.audio

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import java.io.IOException

/**
 * 按缓存键分流的数据源工厂。
 *
 * - `rmd-song:` 开头的稳定键 → 手动缓存实例（独立配额，不会被播放缓存挤掉）。
 * - 其余键（media3 默认的 URL 键）→ 播放时的流式缓存实例；流式缓存关闭时直连上游。
 *
 * 每次 open 都新建内层数据源，避免多个 MediaPeriod 复用同一个 CacheDataSource。
 */
@OptIn(UnstableApi::class)
internal class SongCacheRoutingFactory(
    private val upstream: DataSource.Factory,
    private val streaming: DataSource.Factory?,
    private val manual: DataSource.Factory?,
) : DataSource.Factory {
    override fun createDataSource(): DataSource = SongCacheRoutingDataSource(upstream, streaming, manual)
}

@OptIn(UnstableApi::class)
private class SongCacheRoutingDataSource(
    private val upstreamFactory: DataSource.Factory,
    private val streamingFactory: DataSource.Factory?,
    private val manualFactory: DataSource.Factory?,
) : DataSource {

    private var delegate: DataSource? = null
    private var transferListener: TransferListener? = null

    override fun addTransferListener(transferListener: TransferListener) {
        this.transferListener = transferListener
        delegate?.addTransferListener(transferListener)
    }

    @Throws(IOException::class)
    override fun open(dataSpec: DataSpec): Long {
        closeDelegate()
        // 本地文件（导入音频 / MediaStore 音频）直接读上游，不写进在线播放的流式缓存。
        val scheme = dataSpec.uri.scheme?.lowercase()
        val isLocalSource = scheme == "file" || scheme == "content" || scheme == "asset" || scheme == "android.resource"
        val key = dataSpec.key ?: SongCacheEngine.keyForUrl(dataSpec.uri.toString())
        val factory = when {
            isLocalSource -> upstreamFactory
            key != null && SongCacheKeys.isSongKey(key) -> manualFactory ?: upstreamFactory
            else -> streamingFactory ?: upstreamFactory
        }
        val created = factory.createDataSource()
        transferListener?.let { created.addTransferListener(it) }
        delegate = created
        return created.open(dataSpec)
    }

    @Throws(IOException::class)
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val active = delegate ?: throw IOException("数据源尚未打开")
        return active.read(buffer, offset, length)
    }

    override fun getUri(): Uri? = delegate?.uri

    override fun getResponseHeaders(): Map<String, List<String>> =
        delegate?.responseHeaders ?: emptyMap()

    override fun close() {
        closeDelegate()
    }

    private fun closeDelegate() {
        delegate?.let { runCatching { it.close() } }
        delegate = null
    }
}
