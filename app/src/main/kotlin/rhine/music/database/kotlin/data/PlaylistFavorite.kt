package rhine.music.database.kotlin.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import rhine.music.database.kotlin.protocol.KugouApiClient
import rhine.music.database.kotlin.protocol.MusicPlatform
import rhine.music.database.kotlin.protocol.NeteaseApiClient
import rhine.music.database.kotlin.protocol.QqMusicApiClient

/** 当前播放队列的来源歌单（打开歌单时写入，切到非歌单栏时清空）。 */
data class PlaylistSource(
    val platform: MusicPlatform,
    val playlistId: String,
    val title: String,
    /** true = 账号歌单（可增删曲目）；公开歌单 / 榜单只读。 */
    val accountPlaylist: Boolean = false,
)

/** 歌单收藏切换成功事件：宿主据此弹出「喜欢成功 / 已取消喜欢」提示。 */
data class PlaylistFavoriteSuccess(
    val platform: MusicPlatform,
    val playlistId: String,
    val title: String,
    val favorited: Boolean,
)

/**
 * 歌单收藏状态（发现页 / 搜索页 / 播放队列共享）：已收藏 id 集合 + 失败事件（按条目 key）。
 * 切换动作统一走各平台写接口；波点没有可用的写接口，直接按失败反馈处理。
 *
 * 酷狗的收藏副本在云歌单里（type=1），按原歌单的 global_collection_id 匹配；
 * 取消收藏要拿副本自己的 listid 去删，所以 listid 与原 id 都算作「已收藏」。
 */
object PlaylistFavorite {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var netease: NeteaseApiClient? = null
    private var qq: QqMusicApiClient? = null
    private var kugou: KugouApiClient? = null

    /** 宿主启动时绑定一次客户端，之后各页面无需再传。 */
    fun bind(neteaseClient: NeteaseApiClient, qqClient: QqMusicApiClient, kugouClient: KugouApiClient) {
        netease = neteaseClient
        qq = qqClient
        kugou = kugouClient
    }

    private val _favoritedIds = MutableStateFlow<Set<String>>(emptySet())
    val favoritedIds: StateFlow<Set<String>> = _favoritedIds

    private val _failEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val failEvents: SharedFlow<String> = _failEvents

    private val _successEvents = MutableSharedFlow<PlaylistFavoriteSuccess>(extraBufferCapacity = 4)
    val successEvents: SharedFlow<PlaylistFavoriteSuccess> = _successEvents

    private val _queueSource = MutableStateFlow<PlaylistSource?>(null)
    val queueSource: StateFlow<PlaylistSource?> = _queueSource

    fun setQueueSource(
        platform: MusicPlatform,
        playlistId: String,
        title: String,
        accountPlaylist: Boolean = false,
    ) {
        _queueSource.value = PlaylistSource(platform, playlistId, title, accountPlaylist)
    }

    fun clearQueueSource() {
        _queueSource.value = null
    }

    /**
     * 是否给这个平台显示「收藏歌单」入口。
     *
     * 波点没有歌单收藏的写接口（[bind] 不绑它、写接口也不存在），心形点了必然失败，
     * 属于纯空壳入口，所以直接不给（V2.7 §7 D4；与「没有数据源就删入口」同一口径）。
     */
    fun supportsToggle(platform: MusicPlatform): Boolean = platform != MusicPlatform.BODIAN

    /** 拉取当前平台已收藏的歌单 id。 */
    fun refresh(platform: MusicPlatform, neteaseUid: Long) {
        val neteaseClient = netease ?: return
        val qqClient = qq ?: return
        scope.launch {
            val ids = when (platform) {
                MusicPlatform.NETEASE -> if (neteaseUid > 0L) {
                    runCatching { neteaseClient.fetchUserPlaylists(neteaseUid, subscribed = true).map { it.id }.toSet() }
                        .getOrDefault(emptySet())
                } else {
                    emptySet()
                }
                MusicPlatform.QQ -> runCatching { qqClient.fetchFavedPlaylists().map { it.id }.toSet() }
                    .getOrDefault(emptySet())
                MusicPlatform.KUGOU -> kugou?.let { client ->
                    runCatching {
                        client.fetchCloudPlaylists()
                            .filter { it.collected }
                            .flatMap { listOf(it.listId, it.originId) }
                            .filter { it.isNotBlank() }
                            .toSet()
                    }.getOrDefault(emptySet())
                } ?: emptySet()
                else -> emptySet()
            }
            _favoritedIds.value = ids
        }
    }

    /** 切换收藏：成功才更新本地集合并发成功事件，失败发事件（按钮闪红抖动）。 */
    fun toggle(platform: MusicPlatform, playlistId: String, entryKey: String, title: String = "") {
        val neteaseClient = netease ?: return
        val qqClient = qq ?: return
        val target = playlistId !in _favoritedIds.value
        scope.launch {
            val result = when (platform) {
                MusicPlatform.NETEASE -> neteaseClient.setPlaylistSubscribed(playlistId, target)
                MusicPlatform.QQ -> qqClient.setPlaylistFavorited(playlistId, target)
                MusicPlatform.KUGOU -> toggleKugou(playlistId, target)
                else -> Result.failure(IllegalStateException("当前平台暂不支持收藏歌单"))
            }
            result.onSuccess {
                _favoritedIds.value = if (target) _favoritedIds.value + playlistId else _favoritedIds.value - playlistId
                _successEvents.tryEmit(PlaylistFavoriteSuccess(platform, playlistId, title, target))
            }.onFailure {
                _failEvents.tryEmit(entryKey)
            }
        }
    }

    /** 酷狗：收藏 = 复制一份进云歌单；取消收藏 = 删掉云歌单里的那份副本。 */
    private suspend fun toggleKugou(playlistId: String, target: Boolean): Result<Unit> {
        val client = kugou ?: return Result.failure(IllegalStateException("酷狗客户端未就绪"))
        val rows = runCatching { client.fetchCloudPlaylists() }.getOrElse { return Result.failure(it) }
        val collected = rows.firstOrNull {
            it.collected && (it.listId == playlistId || (it.originId.isNotBlank() && it.originId == playlistId))
        }
        return if (target) {
            if (collected != null) Result.success(Unit) else client.subscribeCloudPlaylist(playlistId)
        } else {
            if (collected == null) {
                Result.failure(IllegalStateException("未找到已收藏的歌单"))
            } else {
                client.deleteCloudPlaylist(collected.listId, 1)
            }
        }
    }
}