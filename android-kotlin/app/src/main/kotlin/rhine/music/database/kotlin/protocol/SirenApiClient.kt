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

    /** 已拉取的曲目目录（懒加载，避免每次搜索都打网络）。 */
    @Volatile
    private var cachedCatalog: List<MusicTrack> = emptyList()

    suspend fun fetchCatalog(): List<SirenTrack> = withContext(Dispatchers.IO) {
        val albumsBody = getJson("$origin/api/albums")
        val albums = albumsBody.getJSONArray("data")
        synchronized(albumMap) {
            albumMap.clear()
            for (i in 0 until albums.length()) {
                val a = albums.getJSONObject(i)
                albumMap[a.optString("cid")] = a.optString("name") to a.optString("coverUrl")
            }
        }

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
        return tracks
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
        SearchResult(type = type, tracks = matched, page = page, pageSize = pageSize, total = matched.size)
    }

    /**
     * 塞壬无歌单概念，返回空列表。
     */
    override suspend fun fetchPlaylistTracks(playlistId: String): List<MusicTrack> = withContext(Dispatchers.IO) {
        emptyList()
    }

    /**
     * 塞壬无专辑目录接口，返回空列表。
     */
    override suspend fun fetchAlbumTracks(albumId: String): List<MusicTrack> = withContext(Dispatchers.IO) {
        emptyList()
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

    suspend fun resolveTrack(track: MusicTrack): ResolvedPlaybackSource {
        val detail = fetchTrackDetail(
            SirenTrack(
                cid = track.id,
                name = track.title,
                artists = track.artist,
                albumCid = track.albumId,
            ),
        )
        val lrcText = if (detail.lyricUrl.isNotEmpty()) {
            withContext(Dispatchers.IO) {
                runCatching {
                    client.newCall(Request.Builder().url(detail.lyricUrl).build()).execute().use {
                        it.body?.string().orEmpty()
                    }
                }.getOrDefault("")
            }
        } else {
            ""
        }
        return ResolvedPlaybackSource(
            streamUrl = detail.sourceUrl,
            coverUrl = detail.coverUrl.ifBlank { track.coverUrl },
            albumName = detail.albumName.ifBlank { track.album },
            lrcText = lrcText,
            qualityTag = "MSR · STEREO",
            lyrics = LyricsParser.parse(raw = lrcText),
        )
    }

    suspend fun fetchTrackDetail(track: SirenTrack): SirenTrackDetail = withContext(Dispatchers.IO) {
        val body = getJson("$origin/api/song/${track.cid}")
        val data = body.getJSONObject("data")
        val albumInfo = synchronized(albumMap) { albumMap[track.albumCid] }
        SirenTrackDetail(
            cid = track.cid,
            name = data.optString("name", track.name),
            artists = track.artists,
            albumName = albumInfo?.first.orEmpty(),
            coverUrl = albumInfo?.second.orEmpty(),
            sourceUrl = data.optString("sourceUrl"),
            lyricUrl = data.optString("lyricUrl"),
        )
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
