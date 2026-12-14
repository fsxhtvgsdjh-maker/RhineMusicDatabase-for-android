package rhine.music.database.kotlin.protocol

/**
 * 跨平台「喜欢 / 取消喜欢」能力。
 *
 * 约定：
 *  - 未登录或服务端拒绝时返回 [Result.failure]，其中 message 直接展示给用户；
 *  - 成功即代表服务端已写入，本地红心状态由调用方按 `平台id:歌曲id` 落盘；
 *  - 没有账号体系的平台（塞壬唱片 / 本地音乐）不实现本接口，红心只落本地。
 *
 * 传 [MusicTrack] 而不是裸 id：QQ 音乐的写接口要数字 songId，而列表里的主键是 songmid，
 * 两个值都由曲目对象携带。
 */
interface LikeCapable {
    /** 红心 / 取消红心。 */
    suspend fun setSongLiked(track: MusicTrack, liked: Boolean): Result<Unit>
}
