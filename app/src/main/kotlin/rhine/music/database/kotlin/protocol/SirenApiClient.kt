package rhine.music.database.kotlin.protocol

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class SirenTrack(
    val cid: String,
    val name: String,
    val artists: String,
    val albumCid: String,
)

data class SirenTrackDetail(
    val cid: String,
    val name: String,
    val artists: String,
    val albumName: String,
    val coverUrl: String,
    val sourceUrl: String,
    val lyricUrl: String,
)

/**
 * 纯 Kotlin 塞壬唱片（Monster Siren）协议客户端：
 * 直接对接官网 REST 接口，替代原 Node.js client/siren.mjs。
 */
class SirenApiClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build(),
) : MusicSource {
    override val platform: MusicPlatform = MusicPlatform.SIREN

    private val origin = "https://monster-siren.hypergryph.com"
    private val albumMap = mutableMapOf<String, Pair<String, String>>() // albumCid -> (name, coverUrl)

    /** 已拉取的曲目目录与专辑目录（懒加载，避免每次搜索/打开都打网络）。 */
    @Volatile
    private var cachedCatalog: List<MusicTrack> = emptyList()
    @Volatile
    private var cachedAlbums: List<MusicAlbum> = emptyList()

    private data class Cached<T>(val at: Long, val value: T)

    // 详情（含播放直链）与歌词文本都做内存缓存：重复播放不再走网络，首播也只等一次详情请求。
    private val detailCache = LinkedHashMap<String, Cached<SirenTrackDetail>>()
    private val lyricCache = LinkedHashMap<String, Cached<String>>()

    private fun <T> cacheRead(cache: LinkedHashMap<String, Cached<T>>, key: String): T? = synchronized(cache) {
        val hit = cache[key] ?: return null
        if (System.currentTimeMillis() - hit.at > CACHE_TTL_MS) {
            cache.remove(key)
            null
        } else {
            hit.value
        }
    }

    private fun <T> cacheWrite(cache: LinkedHashMap<String, Cached<T>>, key: String, value: T) {
        synchronized(cache) {
            if (cache.size >= MAX_CACHE_ENTRIES && !cache.containsKey(key)) {
                cache.remove(cache.keys.first())
            }
            cache[key] = Cached(System.currentTimeMillis(), value)
        }
    }

    suspend fun fetchCatalog(): List<SirenTrack> = withContext(Dispatchers.IO) {
        val albumsBody = getJson("$origin/api/albums")
        val albums = albumsBody.getJSONArray("data")
        val albumList = ArrayList<MusicAlbum>(albums.length())
        synchronized(albumMap) {
            albumMap.clear()
            for (i in 0 until albums.length()) {
                val a = albums.getJSONObject(i)
                val cid = a.optString("cid")
                val name = a.optString("name")
                val cover = a.optString("coverUrl")
                albumMap[cid] = name to cover
                if (cid.isNotBlank()) {
                    val artistesArr = a.optJSONArray("artistes")
                    val artistText = if (artistesArr != null && artistesArr.length() > 0) {
                        (0 until artistesArr.length()).mapNotNull {
                            artistesArr.optString(it).takeIf { s -> s.isNotBlank() }
                        }.joinToString(" / ")
                    } else {
                        "塞壬唱片-MSR"
                    }
                    albumList += MusicAlbum(
                        id = cid,
                        title = name.ifBlank { "未知专辑" },
                        artist = artistText.ifBlank { "塞壬唱片-MSR" },
                        coverUrl = cover,
                        platform = MusicPlatform.SIREN,
                    )
                }
            }
        }
        cachedAlbums = albumList

        val songsBody = getJson("$origin/api/songs")
        val list = songsBody.getJSONObject("data").getJSONArray("list")
        val result = ArrayList<SirenTrack>(list.length())
        for (i in 0 until list.length()) {
            val s = list.getJSONObject(i)
            val artistsArr = s.optJSONArray("artists")
            val artists = if (artistsArr != null && artistsArr.length() > 0) {
                (0 until artistsArr.length()).joinToString(" / ") { artistsArr.optString(it) }
            } else {
                "塞壬唱片-MSR"
            }
            result += SirenTrack(
                cid = s.getString("cid"),
                name = s.getString("name"),
                artists = artists,
                albumCid = s.optString("albumCid"),
            )
        }
        result
    }

    suspend fun fetchMusicCatalog(): List<MusicTrack> {
        val raw = fetchCatalog()
        val tracks = raw.map { s ->
            val albumInfo = synchronized(albumMap) { albumMap[s.albumCid] }
            MusicTrack(
                id = s.cid,
                title = s.name,
                artist = s.artists,
                album = albumInfo?.first.orEmpty().ifBlank { "塞壬唱片-MSR" },
                albumId = s.albumCid,
                coverUrl = albumInfo?.second.orEmpty(),
                platform = MusicPlatform.SIREN,
            )
        }
        cachedCatalog = tracks
        val countsByAlbum = tracks.groupingBy { it.albumId }.eachCount()
        cachedAlbums = cachedAlbums.map { al -> al.copy(trackCount = countsByAlbum[al.id] ?: al.trackCount) }
        return tracks
    }

    /** 获取塞壬唱片全部专辑（若未缓存先拉取完整目录）。 */
    suspend fun fetchAlbums(): List<MusicAlbum> = withContext(Dispatchers.IO) {
        if (cachedAlbums.isEmpty() || cachedCatalog.isEmpty()) {
            runCatching { fetchMusicCatalog() }
        }
        cachedAlbums
    }

    /**
     * 在塞壬唱片目录内检索（曲名 / 艺术家 / 专辑，大小写不敏感）。
     * 目录未加载时会先拉取一次；塞壬只有单曲数据，其余类型返回空结果。
     */
    override suspend fun search(
        query: String,
        type: SearchType,
        page: Int,
        pageSize: Int,
    ): SearchResult = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isEmpty()) return@withContext SearchResult(type = type, page = page, pageSize = pageSize)
        if (type != SearchType.SONG) return@withContext SearchResult(type = type, page = page, pageSize = pageSize)
        val catalog = cachedCatalog.ifEmpty { runCatching { fetchMusicCatalog() }.getOrDefault(emptyList()) }
        val matched = catalog.filter { track ->
            track.title.contains(q, ignoreCase = true) ||
                track.artist.contains(q, ignoreCase = true) ||
                track.album.contains(q, ignoreCase = true)
        }
        val safePageSize = pageSize.coerceAtLeast(1)
        val paged = slicePage(matched, page, safePageSize)
        SearchResult(type = type, tracks = paged, page = page, pageSize = safePageSize, total = matched.size)
    }

    internal fun slicePage(matched: List<MusicTrack>, page: Int, pageSize: Int): List<MusicTrack> {
        val safePageSize = pageSize.coerceAtLeast(1)
        val offset = (page - 1).coerceAtLeast(0) * safePageSize
        return matched.drop(offset).take(safePageSize)
    }

    /**
     * 塞壬无歌单概念，返回空列表。
     */
    override suspend fun fetchPlaylistTracks(playlistId: String): List<MusicTrack> = withContext(Dispatchers.IO) {
        emptyList()
    }

    /**
     * 塞壬专辑内的全部曲目（从已缓存或刚拉取的完整目录按 albumCid 过滤）。
     */
    override suspend fun fetchAlbumTracks(albumId: String): List<MusicTrack> = withContext(Dispatchers.IO) {
        val id = albumId.trim()
        if (id.isEmpty()) return@withContext emptyList()
        val catalog = cachedCatalog.ifEmpty { runCatching { fetchMusicCatalog() }.getOrDefault(emptyList()) }
        catalog.filter { it.albumId == id }
    }

    /**
     * 塞壬无歌手接口，返回空结果。
     */
    override suspend fun fetchArtistSongs(
        artistId: String,
        page: Int,
        pageSize: Int,
    ): SearchResult = withContext(Dispatchers.IO) {
        SearchResult(type = SearchType.SONG, page = page, pageSize = pageSize)
    }

    /**
     * 塞壬无歌手专辑接口，返回空结果。
     */
    override suspend fun fetchArtistAlbums(
        artistId: String,
        page: Int,
        pageSize: Int,
    ): SearchResult = withContext(Dispatchers.IO) {
        SearchResult(type = SearchType.ALBUM, page = page, pageSize = pageSize)
    }

    /**
     * 塞壬未开放评论接口，返回空列表。
     */
    override suspend fun fetchComments(
        trackId: String,
        hot: Boolean,
        page: Int,
        pageSize: Int,
    ): List<MusicComment> = withContext(Dispatchers.IO) {
        emptyList()
    }

    /** 播放直链解析：只拉歌曲详情（有缓存），不等待歌词下载，让播放尽快开始。 */
    suspend fun resolvePlaybackSource(track: MusicTrack): ResolvedPlaybackSource {
        val detail = fetchTrackDetail(sirenTrackOf(track))
        return ResolvedPlaybackSource(
            streamUrl = detail.sourceUrl,
            coverUrl = detail.coverUrl.ifBlank { track.coverUrl },
            albumName = detail.albumName.ifBlank { track.album },
            qualityTag = "MSR · STEREO",
        )
    }

    /** 只取歌词：详情与 LRC 文本都带缓存，供播放后台补词和「重新查找歌词」共用。 */
    suspend fun fetchLyrics(track: MusicTrack): LyricDocument = withContext(Dispatchers.IO) {
        val detail = fetchTrackDetail(sirenTrackOf(track))
        val raw = fetchLyricText(detail.lyricUrl)
        LyricsParser.parse(raw = raw)
    }

    /** 完整解析（直链 + 歌词）；播放主链路改用 [resolvePlaybackSource]，此方法保留给需要一次拿全的调用方。 */
    suspend fun resolveTrack(track: MusicTrack): ResolvedPlaybackSource {
        val detail = fetchTrackDetail(sirenTrackOf(track))
        val lrcText = fetchLyricText(detail.lyricUrl)
        return ResolvedPlaybackSource(
            streamUrl = detail.sourceUrl,
            coverUrl = detail.coverUrl.ifBlank { track.coverUrl },
            albumName = detail.albumName.ifBlank { track.album },
            lrcText = lrcText,
            qualityTag = "MSR · STEREO",
            lyrics = LyricsParser.parse(raw = lrcText),
        )
    }

    private fun sirenTrackOf(track: MusicTrack): SirenTrack = SirenTrack(
        cid = track.id,
        name = track.title,
        artists = track.artist,
        albumCid = track.albumId,
    )

    private suspend fun fetchLyricText(url: String): String = withContext(Dispatchers.IO) {
        if (url.isEmpty()) return@withContext ""
        cacheRead(lyricCache, url)?.let { return@withContext it }
        val text = runCatching {
            client.newCall(Request.Builder().url(url).build()).execute().use {
                it.body?.string().orEmpty()
            }
        }.getOrDefault("")
        if (text.isNotEmpty()) cacheWrite(lyricCache, url, text)
        text
    }

    suspend fun fetchTrackDetail(track: SirenTrack): SirenTrackDetail = withContext(Dispatchers.IO) {
        cacheRead(detailCache, track.cid)?.let { return@withContext it }
        val body = getJson("$origin/api/song/${track.cid}")
        val data = body.getJSONObject("data")
        val albumInfo = synchronized(albumMap) { albumMap[track.albumCid] }
        val detail = SirenTrackDetail(
            cid = track.cid,
            name = data.optString("name", track.name),
            artists = track.artists,
            albumName = albumInfo?.first.orEmpty(),
            coverUrl = albumInfo?.second.orEmpty(),
            sourceUrl = data.optString("sourceUrl"),
            lyricUrl = data.optString("lyricUrl"),
        )
        cacheWrite(detailCache, detail.cid, detail)
        detail
    }

    private companion object {
        const val CACHE_TTL_MS = 30 * 60 * 1000L
        const val MAX_CACHE_ENTRIES = 128
    }

    private fun getJson(url: String): JSONObject {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "RhineMusicDatabase-Kotlin/1.3.30")
            .header("Accept", "application/json")
            .build()
        client.newCall(request).execute().use { response ->
            require(response.isSuccessful) { "Siren HTTP ${response.code}" }
            val text = response.body?.string().orEmpty()
            val obj = JSONObject(text)
            require(obj.optInt("code", -1) == 0) { "Siren API error: ${obj.optString("msg")}" }
            return obj
        }
    }
}
