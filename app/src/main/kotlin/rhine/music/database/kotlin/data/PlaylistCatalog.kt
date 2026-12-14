package rhine.music.database.kotlin.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * 歌单目录版本号：新建 / 删除 / 重命名成功后 +1。
 *
 * 发现页「我的歌单 / 收藏歌单」的拉取原本只按平台 + 页签做 key，
 * 新建歌单后这些 key 不变，列表永远停在旧数据，看着就像「创建失败」。
 */
object PlaylistCatalog {
    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision

    fun bump() {
        _revision.value = _revision.value + 1
    }

    /** 当前打开的歌单里有哪些曲目（cacheKey）：详情页据此决定「收藏 / 移除」。 */
    private val _currentKeys = MutableStateFlow<Set<String>>(emptySet())
    val currentKeys: StateFlow<Set<String>> = _currentKeys

    fun setCurrentKeys(keys: Set<String>) {
        _currentKeys.value = keys
    }
}
