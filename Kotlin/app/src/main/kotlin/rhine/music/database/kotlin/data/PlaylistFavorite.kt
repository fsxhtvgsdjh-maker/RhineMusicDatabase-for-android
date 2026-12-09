package rhine.music.database.kotlin.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import rhine.music.database.kotlin.protocol.MusicPlatform
import rhine.music.database.kotlin.protocol.NeteaseApiClient
import rhine.music.database.kotlin.protocol.QqMusicApiClient

/** 当前播放队列的来源歌单（打开歌单时写入，切到非歌单栏时清空）。 */
data class PlaylistSource(val platform: MusicPlatform, val playlistId: String, val title: String)

/** 歌单收藏切换成功事件：宿主据此弹出「喜欢成功 / 已取消喜欢」提示。 */
data class PlaylistFavoriteSuccess(
    val platform: MusicPlatform,
    val playlistId: String,
    val title: String,
    val favorited: Boolean,
)

/**
 * 歌单收藏状态（发现页 / 搜索页 / 播放队列共享）：已收藏 id 集合 + 失败事件（按条目 key）。
 * 切换动作统一走各平台写接口；酷狗与波点没有可用的写接口，直接按失败反馈处理。
 */
object PlaylistFavorite {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var netease: NeteaseApiClient? = null
    private var qq: QqMusicApiClient? = null

    /** 宿主启动时绑定一次客户端，之后各页面无需再传。 */
    fun bind(neteaseClient: NeteaseApiClient, qqClient: QqMusicApiClient) {
        netease = neteaseClient
        qq = qqClient
    }

    private val _favoritedIds = MutableStateFlow<Set<String>>(emptySet())
    val favoritedIds: StateFlow<Set<String>> = _favoritedIds

    private val _failEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val failEvents: SharedFlow<String> = _failEvents

    private val _successEvents = MutableSharedFlow<PlaylistFavoriteSuccess>(extraBufferCapacity = 4)
    val successEvents: SharedFlow<PlaylistFavoriteSuccess> = _successEvents

    private val _queueSource = MutableStateFlow<PlaylistSource?>(null)
    val queueSource: StateFlow<PlaylistSource?> = _queueSource

    fun setQueueSource(platform: MusicPlatform, playlistId: String, title: String) {
        _queueSource.value = PlaylistSource(platform, playlistId, title)
    }

    fun clearQueueSource() {
        _queueSource.value = null
    }

    /** 拉取当前平台已收藏的歌单 id。 */
    fun refresh(platform: MusicPlatform, neteaseUid: Long) {
        val neteaseClient = netease ?: return
        val qqClient = qq ?: return
        scope.launch {
            val list = when (platform) {
                MusicPlatform.NETEASE -> if (neteaseUid > 0L) {
                    runCatching { neteaseClient.fetchUserPlaylists(neteaseUid, subscribed = true) }.getOrDefault(emptyList())
                } else {
                    emptyList()
                }
                MusicPlatform.QQ -> runCatching { qqClient.fetchFavedPlaylists() }.getOrDefault(emptyList())
                else -> emptyList()
            }
            _favoritedIds.value = list.map { it.id }.toSet()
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
}