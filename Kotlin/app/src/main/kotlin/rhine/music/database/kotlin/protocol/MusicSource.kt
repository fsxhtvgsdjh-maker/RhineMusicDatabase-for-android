package rhine.music.database.kotlin.protocol

/**
 * 统一音源协议：网易云 / QQ / 酷狗 / 波点 / 塞壬 / 本地 共用同一套检索与目录接口。
 *
 * 约定：
 *  - 只读接口遇到网络或解析失败时不抛异常，返回空列表 / 空 [SearchResult]
 *  - 不支持的操作返回空结果（而不是猜测接口）
 */
interface MusicSource {
    /** 所属平台。 */
    val platform: MusicPlatform

    /** 分页搜索（单曲 / 专辑 / 歌单 / 歌手）。 */
    suspend fun search(
        query: String,
        type: SearchType = SearchType.SONG,
        page: Int = 1,
        pageSize: Int = 30,
    ): SearchResult

    /** 拉取歌单内的曲目。 */
    suspend fun fetchPlaylistTracks(playlistId: String): List<MusicTrack>

    /** 拉取专辑内的曲目。 */
    suspend fun fetchAlbumTracks(albumId: String): List<MusicTrack>

    /** 拉取歌手的歌曲列表（分页）。 */
    suspend fun fetchArtistSongs(artistId: String, page: Int = 1, pageSize: Int = 30): SearchResult

    /** 拉取歌手的专辑列表（分页）。 */
    suspend fun fetchArtistAlbums(artistId: String, page: Int = 1, pageSize: Int = 30): SearchResult

    /** 拉取歌曲评论（hot=true 取热门，false 取最新）。 */
    suspend fun fetchComments(
        trackId: String,
        hot: Boolean = true,
        page: Int = 1,
        pageSize: Int = 20,
    ): List<MusicComment>
}
