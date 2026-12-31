package rhine.music.database.kotlin.protocol

import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * 纯 Kotlin 波点音乐协议客户端（1:1 复刻 Rhine-Plugin-Market plugins/bodian/plugin.cjs）。
 * 支持榜单拉取、全类搜索、kpk/signed/免费试听多级音质直链解析、mlyric 歌词及扫码登录。
 */
class BodianApiClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build(),
) : MusicSource, LikeCapable {
    override val platform: MusicPlatform = MusicPlatform.BODIAN

    private val apiOrigin = "https://bd-api.kuwo.cn/api/"
    private val lyricOrigin = "https://mlyric.kuwo.cn/mobi.s"
    private val devId = UUID.randomUUID().toString().replace("-", "")

    private var uid: String = ""
    private var token: String = ""

    @Synchronized
    fun setCredentialString(raw: String) {
        val map = linkedMapOf<String, String>()
        raw.split(';').forEach { part ->
            val eq = part.indexOf('=')
            if (eq > 0) map[part.substring(0, eq).trim()] = part.substring(eq + 1).trim()
        }
        uid = map["bodian_uid"].orEmpty().ifBlank { map["uid"].orEmpty() }
        token = map["bodian_token"].orEmpty().ifBlank { map["token"].orEmpty() }
    }

    @Synchronized
    fun getCredentialSummary(): PlatformAuthSession {
        return if (hasCredential()) {
            PlatformAuthSession(
                cookieOrToken = "bodian_uid=$uid; bodian_token=$token",
                accountLabel = "波点用户 ($uid)",
            )
        } else {
            PlatformAuthSession()
        }
    }

    @Synchronized
    fun hasCredential(): Boolean = uid.isNotBlank() && token.isNotBlank()

    /** 「我喜欢」歌单 id（`playlist/fond`），登录后懒加载并缓存。 */
    private var fondPlaylistId: String = ""

    /**
     * 红心 / 取消红心（波点「我喜欢」）。
     *
     * 波点没有单曲红心接口：红心 = 往系统「我喜欢」歌单（`playlist/fond`）增删曲目。
     *  - 加：`POST service/playlist/music`，body `{playListId, musicIdList}`
     *  - 删：`POST service/playlist/music/delete`，body 同上
     * 两路都走桌面协议签名（[requestEnvelope] 的 signed 分支）。
     */
    override suspend fun setSongLiked(track: MusicTrack, liked: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            if (!hasCredential()) {
                return@withContext Result.failure(IllegalStateException("请先登录波点音乐"))
            }
            val musicId = track.id.trim()
            if (musicId.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("缺少歌曲 ID"))
            }
            runCatching {
                val fondId = ensureFondPlaylistId()
                val idField: Any = musicId.toLongOrNull() ?: musicId
                val playlistField: Any = fondId.toLongOrNull() ?: fondId
                val env = requestEnvelope(
                    path = if (liked) "service/playlist/music" else "service/playlist/music/delete",
                    body = JSONObject()
                        .put("playListId", playlistField)
                        .put("musicIdList", JSONArray().put(idField)),
                    signed = true,
                )
                val code = env.optInt("code", -1)
                if (code != 200) {
                    val msg = env.optString("message").ifBlank { env.optString("msg") }
                    error(msg.ifBlank { if (code == 11012) "登录状态已失效，请重新登录" else "code=$code" })
                }
            }
        }

    private fun ensureFondPlaylistId(): String {
        fondPlaylistId.takeIf { it.isNotBlank() }?.let { return it }
        val data = request(
            path = "service/playlist/fond",
            query = mapOf("userId" to uid, "fromUid" to uid),
            signed = true,
        )
        val id = data.optString("id").ifBlank { data.optString("playListId") }
        if (id.isBlank()) error("未找到「我喜欢」歌单")
        fondPlaylistId = id
        return id
    }

    /**
     * 「我喜欢」曲目：红心写的就是 `service/playlist/fond` 这份歌单，读回同一条链路即可，
     * 所以服务端红心与资料库「喜欢的歌曲」栏必然一致。
     */
    suspend fun fetchLikedTracks(): Result<List<MusicTrack>> = withContext(Dispatchers.IO) {
        if (!hasCredential()) return@withContext Result.failure(IllegalStateException("请先登录波点音乐"))
        runCatching { fetchPlaylistTracks(ensureFondPlaylistId()) }
    }

    suspend fun fetchCharts(): List<MusicPlaylistSummary> = withContext(Dispatchers.IO) {
        val groups = runCatching { requestArray("service/home/bangNew") }.getOrNull()
        val out = ArrayList<MusicPlaylistSummary>()
        if (groups != null) {
            for (g in 0 until groups.length()) {
                val bangList = groups.optJSONObject(g)?.optJSONArray("bangList") ?: continue
                for (b in 0 until bangList.length()) {
                    val item = bangList.optJSONObject(b) ?: continue
                    val id = item.optString("id").trim()
                    if (id.isBlank()) continue
                    out += MusicPlaylistSummary(
                        id = id,
                        title = item.optString("name").ifBlank { item.optString("title") }.ifBlank { "波点榜单" },
                        creator = item.optString("intro").ifBlank { "官方榜单" },
                        coverUrl = item.optString("pic").ifBlank { item.optString("picUrl") }
                            .replace("http://", "https://"),
                        trackCount = item.optInt("total", item.optInt("songNum", 0)),
                        platform = MusicPlatform.BODIAN,
                        isChart = true,
                    )
                }
            }
        }
        out.ifEmpty {
            listOf(
                MusicPlaylistSummary("16", "波点热歌榜", "官方榜单 · 热门金曲", "", 30, MusicPlatform.BODIAN, isChart = true),
                MusicPlaylistSummary("17", "波点新歌榜", "官方榜单 · 每日速递", "", 30, MusicPlatform.BODIAN, isChart = true),
                MusicPlaylistSummary("93", "飙升榜", "官方榜单 · 热度飙升", "", 30, MusicPlatform.BODIAN, isChart = true),
                MusicPlaylistSummary("145", "抖音热歌榜", "官方榜单 · 短视频热曲", "", 30, MusicPlatform.BODIAN, isChart = true),
            )
        }
    }

    /** 用户的全部歌单（自建 + 收藏）。 */
    suspend fun fetchMyPlaylists(): List<MusicPlaylistSummary> =
        (fetchCreatedPlaylists() + fetchFavedPlaylists()).distinctBy { it.id }

    /** 自建歌单（`service/playlist/userCreate`）。 */
    suspend fun fetchCreatedPlaylists(): List<MusicPlaylistSummary> = withContext(Dispatchers.IO) {
        if (!hasCredential()) return@withContext emptyList()
        val data = runCatching {
            request(path = "service/playlist/userCreate", query = mapOf("userId" to uid))
        }.getOrNull() ?: return@withContext emptyList()
        val fondId = runCatching { ensureFondPlaylistId() }.getOrDefault("")
        parseBodianPlaylists(data, "波点 · 自建歌单", subscribed = false).map {
            it.copy(
                accountPlaylist = true,
                special = fondId.isNotBlank() && it.id == fondId,
            )
        }
    }

    /** 收藏的歌单（`service/collect/4/list`，带 userId 分页取全并跳过专辑条目）。 */
    suspend fun fetchFavedPlaylists(): List<MusicPlaylistSummary> = withContext(Dispatchers.IO) {
        if (!hasCredential()) return@withContext emptyList()
        val out = LinkedHashMap<String, MusicPlaylistSummary>()
        for (pn in 1..50) {
            val data = runCatching {
                request(
                    path = "service/collect/4/list",
                    query = mapOf("userId" to uid, "pn" to pn.toString(), "rn" to "100"),
                )
            }.getOrNull() ?: break
            val rows = data.optJSONArray("playLists") ?: data.optJSONArray("list") ?: break
            if (rows.length() == 0) break
            val parsed = parseBodianPlaylists(data, "波点 · 收藏歌单", subscribed = true)
            val before = out.size
            parsed.forEach { out[it.id] = it.copy(subscribed = true, accountPlaylist = false) }
            if (rows.length() < 100 || (parsed.isNotEmpty() && out.size == before)) break
        }
        out.values.toList()
    }

    /** 收藏的专辑（同时合并 `service/collect/4/list` 的专辑项与 `service/collect/6/list`）。 */
    suspend fun fetchFavedAlbums(): List<MusicAlbum> = withContext(Dispatchers.IO) {
        if (!hasCredential()) return@withContext emptyList()
        val out = LinkedHashMap<String, MusicAlbum>()
        for (pn in 1..50) {
            val data = runCatching {
                request(
                    path = "service/collect/4/list",
                    query = mapOf("userId" to uid, "pn" to pn.toString(), "rn" to "100"),
                )
            }.getOrNull() ?: break
            val rows = data.optJSONArray("playLists") ?: data.optJSONArray("list") ?: break
            if (rows.length() == 0) break
            val albums = parseBodianCollectedAlbums(rows, onlyAlbumEntries = true)
            albums.forEach { out[it.id] = it }
            if (rows.length() < 100) break
        }
        for (pn in 1..50) {
            val data = runCatching {
                request(
                    path = "service/collect/6/list",
                    query = mapOf("userId" to uid, "pn" to pn.toString(), "rn" to "100"),
                )
            }.getOrNull() ?: break
            val rows = data.optJSONArray("albumList") ?: data.optJSONArray("playLists") ?: data.optJSONArray("list") ?: break
            if (rows.length() == 0) break
            val before = out.size
            parseBodianCollectedAlbums(rows, onlyAlbumEntries = false).forEach { out[it.id] = it }
            if (rows.length() < 100 || out.size == before) break
        }
        out.values.toList()
    }

    /** 波点每日推荐（优先首页 AI 歌单 `index=0`，空则回退首页推荐模块 10 / 3）。 */
    suspend fun fetchDailySongs(): List<MusicTrack> = withContext(Dispatchers.IO) {
        val ai = runCatching {
            request(path = "service/home/aiPlaylistDetail", query = mapOf("index" to "0"))
        }.getOrNull()?.optJSONArray("musicList")?.let { parseTracks(it) }.orEmpty()
        if (ai.isNotEmpty()) return@withContext ai
        for (moduleId in intArrayOf(10, 3)) {
            val rows = runCatching {
                request(path = "service/home/module", query = mapOf("moduleId" to moduleId.toString()))
            }.getOrNull()?.optJSONArray("musicList")?.let { parseTracks(it) }.orEmpty()
            if (rows.isNotEmpty()) return@withContext rows
        }
        emptyList()
    }

    /** 波点猜你想听单曲流。 */
    suspend fun fetchGuessTracks(): List<MusicTrack> = withContext(Dispatchers.IO) {
        val primary = runCatching {
            request(
                path = "service/music/recommendList",
                query = mapOf(
                    "fg" to "1",
                    "lock" to "0",
                    "lastColdStartTime" to System.currentTimeMillis().toString(),
                    "scrollNum" to "1",
                    "resourceId" to "0",
                    "recoMode" to "normal",
                    "source" to "0",
                    "sourceId" to "0",
                    "mvFirstPlay" to "0",
                    "totalNum" to "30",
                    "select_card" to "1",
                ),
            )
        }.getOrNull()?.optJSONArray("musicList")?.let { parseTracks(it) }.orEmpty()
        if (primary.isNotEmpty()) return@withContext primary
        runCatching {
            request(
                path = "service/music/recommendList",
                query = mapOf("pn" to "1", "rn" to "30", "select_card" to "1"),
            )
        }.getOrNull()?.optJSONArray("musicList")?.let { parseTracks(it) }.orEmpty()
    }

    /** 波点推荐歌单（合并首页推荐模块与广场歌单）。 */
    suspend fun fetchRecommendedPlaylists(): List<MusicPlaylistSummary> = withContext(Dispatchers.IO) {
        val out = LinkedHashMap<String, MusicPlaylistSummary>()
        runCatching {
            request(path = "service/home/module", query = mapOf("moduleId" to "2"))
        }.getOrNull()?.let { data ->
            val arr = data.optJSONArray("songList")
            if (arr != null) {
                parseBodianPlaylists(JSONObject().put("playLists", arr), "波点 · 推荐歌单", subscribed = false)
                    .forEach { out[it.id] = it }
            }
        }
        if (out.isEmpty()) {
            fetchCategoryPlaylists("全部", page = 1, pageSize = 30).forEach { out[it.id] = it }
        }
        out.values.toList()
    }

    /** 波点歌单分类（`service/category/list`）。 */
    suspend fun fetchPlaylistCategories(): List<Pair<String, String>> = withContext(Dispatchers.IO) {
        val data = runCatching { request(path = "service/category/list") }.getOrNull() ?: return@withContext emptyList()
        val groups = data.optJSONArray("categories") ?: return@withContext emptyList()
        val out = LinkedHashMap<String, String>()
        for (g in 0 until groups.length()) {
            val subs = groups.optJSONObject(g)?.optJSONArray("subCategories") ?: continue
            for (s in 0 until subs.length()) {
                val sub = subs.optJSONObject(s) ?: continue
                val id = sub.optString("id").trim()
                val name = sub.optString("name").trim()
                if (id.isNotEmpty() && name.isNotEmpty()) out[id] = name
            }
        }
        out.entries.map { it.key to it.value }
    }

    /** 波点分类歌单。 */
    suspend fun fetchCategoryPlaylists(
        categoryId: String,
        page: Int = 1,
        pageSize: Int = 30,
    ): List<MusicPlaylistSummary> = withContext(Dispatchers.IO) {
        val path = if (categoryId.isBlank() || categoryId == "全部") {
            "service/category/playlist"
        } else {
            "service/category/$categoryId/playlist"
        }
        val data = runCatching {
            request(path = path, query = mapOf("pn" to page.coerceAtLeast(1).toString(), "rn" to pageSize.toString()))
        }.getOrNull() ?: return@withContext emptyList()
        parseBodianPlaylists(data, "波点 · 歌单", subscribed = false)
    }

    /** 波点歌单列表解析：字段名按协议文档与常见返回做多候选兜底，跳过专辑项。 */
    private fun parseBodianPlaylists(
        data: JSONObject,
        creator: String,
        subscribed: Boolean = false,
    ): List<MusicPlaylistSummary> = parseBodianPlaylistsStatic(data, creator, subscribed)

    private fun requestArray(path: String): JSONArray =
        requestEnvelope(path = path, query = emptyMap()).optJSONArray("data") ?: JSONArray()

    suspend fun fetchChartTracks(bangId: String = "16", limit: Int = 300): List<MusicTrack> = withContext(Dispatchers.IO) {
        val target = limit.coerceAtLeast(1)
        val out = ArrayList<MusicTrack>()
        val seen = HashSet<String>()
        for (pn in 1..20) {
            if (out.size >= target) break
            val rn = minOf(100, target - out.size)
            val data = runCatching {
                request(
                    path = "service/bang/$bangId/musics",
                    query = mapOf("pn" to pn.toString(), "rn" to rn.toString()),
                )
            }.getOrNull() ?: break
            val arr = data.optJSONArray("musics") ?: break
            if (arr.length() == 0) break
            val before = out.size
            parseTracks(arr).forEach { if (seen.add(it.id) && out.size < target) out += it }
            val total = data.optInt("total", 0)
            if (out.size == before || (total > 0 && out.size >= total) || (total <= 0 && arr.length() < rn)) break
        }
        out
    }

    /**
     * 单曲搜索（兼容旧接口，内部走 [search]）。
     */
    suspend fun searchSongs(keyword: String, limit: Int = 30): List<MusicTrack> =
        search(keyword, SearchType.SONG, 1, limit).tracks

    /**
     * 多类型分页搜索：
     *  - 单曲：search/music/list
     *  - 专辑：search/album/list
     *  - 歌单：search/playlist/list
     *  - 歌手：波点接口未开放，返回空结果
     */
    override suspend fun search(
        query: String,
        type: SearchType,
        page: Int,
        pageSize: Int,
    ): SearchResult = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isEmpty()) return@withContext SearchResult(type = type, page = page, pageSize = pageSize)
        val pn = (page - 1).coerceAtLeast(0).toString()
        when (type) {
            SearchType.SONG -> {
                val tracks = searchSongsInternal(q, pageSize, pn)
                SearchResult(type = type, tracks = tracks, page = page, pageSize = pageSize, total = tracks.size)
            }
            SearchType.ALBUM -> {
                val data = runCatching {
                    request(
                        path = "search/album/list",
                        query = mapOf("keyword" to q, "pn" to pn, "rn" to pageSize.toString(), "correct" to "1"),
                    )
                }.getOrNull() ?: return@withContext SearchResult(type = type, page = page, pageSize = pageSize)
                val albums = parseAlbumArray(data.optJSONArray("resultList"))
                SearchResult(type = type, albums = albums, page = page, pageSize = pageSize, total = albums.size)
            }
            SearchType.PLAYLIST -> {
                val data = runCatching {
                    request(
                        path = "search/playlist/list",
                        query = mapOf("keyword" to q, "pn" to pn, "rn" to pageSize.toString(), "correct" to "1"),
                    )
                }.getOrNull() ?: return@withContext SearchResult(type = type, page = page, pageSize = pageSize)
                val playlists = parsePlaylistArray(data.optJSONArray("resultList"))
                SearchResult(type = type, playlists = playlists, page = page, pageSize = pageSize, total = playlists.size)
            }
            SearchType.ARTIST -> SearchResult(type = type, page = page, pageSize = pageSize)
        }
    }

    /**
     * 波点专辑曲目（`service/album/music/{id}`，分页取全）。
     */
    override suspend fun fetchAlbumTracks(albumId: String): List<MusicTrack> = withContext(Dispatchers.IO) {
        val raw = albumId.trim()
        if (raw.isEmpty() || !raw.all { it.isDigit() }) return@withContext emptyList()
        val out = ArrayList<MusicTrack>()
        val seen = HashSet<String>()
        for (pn in 1..50) {
            val data = runCatching {
                request(path = "service/album/music/$raw", query = mapOf("pn" to pn.toString(), "rn" to "100"))
            }.getOrNull() ?: break
            val arr = data.optJSONArray("resultList") ?: data.optJSONArray("musicList") ?: data.optJSONArray("list") ?: break
            if (arr.length() == 0) break
            val before = out.size
            parseTracks(arr).forEach { if (seen.add(it.id)) out += it }
            val total = data.optInt("total", 0)
            if (out.size == before || (total > 0 && out.size >= total) || (total <= 0 && arr.length() < 100)) break
        }
        out
    }

    /**
     * 波点歌单曲目：`service/playlist/{id}/musicList`（与 Qt 版插件同款接口，解除 1000 首上限）。
     */
    override suspend fun fetchPlaylistTracks(playlistId: String): List<MusicTrack> = withContext(Dispatchers.IO) {
        val id = playlistId.trim()
        if (id.isEmpty()) return@withContext emptyList()
        val match = Regex("""^pl-(\d+)-(\d+)$""").find(id)
        val raw = match?.groupValues?.get(2) ?: id
        if (raw.isEmpty() || !raw.all { it.isDigit() }) return@withContext emptyList()
        val source = match?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }
            ?: resolvePlaylistSource(raw)
        val out = ArrayList<MusicTrack>()
        val seen = HashSet<String>()
        for (pn in 1..200) {
            val query = linkedMapOf("pn" to pn.toString(), "rn" to "100")
            if (source != null) query["source"] = source.toString()
            val data = runCatching {
                request(path = "service/playlist/$raw/musicList", query = query)
            }.getOrNull() ?: break
            val arr = data.optJSONArray("list") ?: break
            if (arr.length() == 0) break
            val before = out.size
            parseTracks(arr).forEach { if (seen.add(it.id)) out += it }
            val total = data.optInt("total", 0)
            if (out.size == before || (total > 0 && out.size >= total) || (total <= 0 && arr.length() < 100)) break
        }
        out
    }

    /** 歌单来源探测，顺序对标插件 resolvePlaylist：[5, 4, 13]。 */
    private suspend fun resolvePlaylistSource(raw: String): Int? {
        for (candidate in intArrayOf(5, 4, 13)) {
            val info = runCatching {
                request(path = "service/playlist/info/$raw", query = mapOf("source" to candidate.toString()))
            }.getOrNull() ?: continue
            if (info.optString("id").isNotBlank() && info.optString("name").isNotBlank()) return candidate
        }
        return null
    }

    /**
     * 波点暂未开放歌手歌曲接口，返回空结果。
     */
    override suspend fun fetchArtistSongs(
        artistId: String,
        page: Int,
        pageSize: Int,
    ): SearchResult = withContext(Dispatchers.IO) {
        SearchResult(type = SearchType.SONG, page = page, pageSize = pageSize)
    }

    /**
     * 波点暂未开放歌手专辑接口，返回空结果。
     */
    override suspend fun fetchArtistAlbums(
        artistId: String,
        page: Int,
        pageSize: Int,
    ): SearchResult = withContext(Dispatchers.IO) {
        SearchResult(type = SearchType.ALBUM, page = page, pageSize = pageSize)
    }

    /**
     * 波点评论接口未开放，返回空列表。
     */
    override suspend fun fetchComments(
        trackId: String,
        hot: Boolean,
        page: Int,
        pageSize: Int,
    ): List<MusicComment> = withContext(Dispatchers.IO) {
        emptyList()
    }

    private suspend fun searchSongsInternal(keyword: String, limit: Int, pn: String): List<MusicTrack> {
        val q = keyword.trim()
        if (q.isEmpty()) return emptyList()
        val data = runCatching {
            request(
                path = "search/music/list",
                query = mapOf(
                    "keyword" to q,
                    "pn" to pn,
                    "rn" to limit.toString(),
                    "correct" to "1",
                ),
            )
        }.getOrNull() ?: return emptyList()
        val arr = data.optJSONArray("resultList") ?: return emptyList()
        return parseTracks(arr)
    }

    suspend fun resolvePlayback(track: MusicTrack, quality: SoundQuality): ResolvedPlaybackSource =
        withContext(Dispatchers.IO) {
            val candidates = when (quality) {
                SoundQuality.HIRES, SoundQuality.LOSSLESS -> listOf(
                    Triple("flac", "2000kflac", "BODIAN · FLAC"),
                    Triple("mp3", "320kmp3", "BODIAN · 320K"),
                    Triple("mp3", "128kmp3", "BODIAN · 128K"),
                )
                SoundQuality.EXHIGH -> listOf(
                    Triple("mp3", "320kmp3", "BODIAN · 320K"),
                    Triple("mp3", "128kmp3", "BODIAN · 128K"),
                )
                SoundQuality.STANDARD -> listOf(
                    Triple("mp3", "128kmp3", "BODIAN · 128K"),
                )
            }

            var resolvedUrl = ""
            var tag = "BODIAN · 128K"

            for ((fmt, br, label) in candidates) {
                val res = runCatching {
                    val query = linkedMapOf(
                        "devId" to devId,
                        "musicId" to track.id,
                        "format" to fmt,
                        "br" to br,
                    )
                    if (!hasCredential()) {
                        query["freeSign"] = ""
                    }
                    request(
                        path = "play/music/v2/audioUrl",
                        query = query,
                        signed = hasCredential(),
                        kpk = hasCredential(),
                    )
                }.getOrNull() ?: continue
                val url = res.optString("audioHttpsUrl").ifBlank { res.optString("audioUrl") }
                    .replace("http://", "https://")
                if (url.startsWith("https://")) {
                    resolvedUrl = url
                    tag = label
                    break
                }
            }

            if (resolvedUrl.isEmpty()) {
                val audition = runCatching {
                    request(
                        path = "play/music/v2/checkRight",
                        query = mapOf("musicId" to track.id, "freeSign" to ""),
                        signed = true,
                    ).optJSONObject("audition")
                }.getOrNull()
                val trialUrl = audition?.optString("https")
                    .orEmpty()
                    .ifBlank { audition?.optString("url").orEmpty() }
                    .replace("http://", "https://")
                if (trialUrl.startsWith("https://")) {
                    resolvedUrl = trialUrl
                    tag = "BODIAN · 试听"
                }
            }

            val lrc = runCatching { fetchLyrics(track.id) }.getOrDefault("")
            val document = LyricsParser.parse(raw = lrc)
            ResolvedPlaybackSource(
                streamUrl = resolvedUrl,
                coverUrl = track.coverUrl,
                albumName = track.album,
                lrcText = lrc,
                qualityTag = tag,
                lyrics = document,
            )
        }

    suspend fun fetchLyrics(songId: String): String = withContext(Dispatchers.IO) {
        val plain = "type=lyric&req=2&lrcx=0&rid=${urlEnc(songId)}&songname=&artist=&corp=kuwo&fromchannel=bodian"
        val encoded = Base64.getEncoder().encodeToString(plain.toByteArray(Charsets.UTF_8))
        val req = Request.Builder()
            .url("$lyricOrigin?f=bodian&q=${urlEnc(encoded)}")
            .header("User-Agent", "Dart/3.3 (dart:io)")
            .build()
        val body = runCatching { client.newCall(req).execute().use { it.body?.string().orEmpty() } }.getOrDefault("")
        if (!body.trimStart().startsWith("{")) return@withContext ""
        val b64Content = JSONObject(body).optJSONObject("data")?.optString("content").orEmpty()
        if (b64Content.isBlank()) return@withContext ""
        runCatching {
            val cleanB64 = b64Content.replace("\r", "").replace("\n", "").trim()
            String(Base64.getDecoder().decode(cleanB64), Charsets.UTF_8)
        }.getOrDefault("")
    }

    suspend fun createQrLogin(): NeteaseQrSession = withContext(Dispatchers.IO) {
        val data = request(path = "ucenter/login/qrCode")
        val code = data.optString("qrCode")
        require(code.isNotEmpty()) { "波点音乐未返回登录二维码" }
        NeteaseQrSession(
            unikey = code,
            qrUrl = qrScanUrl(code),
        )
    }

    suspend fun checkQrStatus(qrCode: String): NeteaseQrCheckResult = withContext(Dispatchers.IO) {
        val data = runCatching {
            request(path = "ucenter/login/qrCodeStatus", query = mapOf("qrCode" to qrCode))
        }.getOrNull() ?: return@withContext NeteaseQrCheckResult(801, "等待扫码中...")
        when (data.optInt("status", 0)) {
            2 -> NeteaseQrCheckResult(800, "二维码已过期，点击刷新")
            3 -> {
                val env = runCatching {
                    requestEnvelope(
                        path = "ucenter/users/login",
                        body = JSONObject().put("authType", 10).put("qrCode", qrCode),
                    )
                }.getOrNull() ?: return@withContext NeteaseQrCheckResult(802, "已扫码，请在波点音乐 App 确认登录")
                // 11027 = 手机端已扫码但还没点确认：继续轮询，不能当失败把二维码作废。
                if (env.optInt("code", -1) == 11027) {
                    return@withContext NeteaseQrCheckResult(802, "已扫码，请在波点音乐 App 确认登录")
                }
                val loginData = env.optJSONObject("data") ?: JSONObject()
                val newUid = loginData.optString("id")
                    .ifBlank { loginData.optJSONObject("userInfo")?.optString("id").orEmpty() }
                val newTok = loginData.optString("token")
                if (newUid.isNotBlank() && newTok.isNotBlank()) {
                    val cred = "bodian_uid=$newUid; bodian_token=$newTok"
                    setCredentialString(cred)
                    NeteaseQrCheckResult(803, "波点登录成功", cred)
                } else {
                    NeteaseQrCheckResult(800, "登录换取失败，请刷新二维码")
                }
            }
            else -> NeteaseQrCheckResult(801, "请使用波点音乐 App 扫码确认")
        }
    }

    private fun request(
        path: String,
        query: Map<String, String> = emptyMap(),
        body: JSONObject? = null,
        signed: Boolean = false,
        kpk: Boolean = false,
    ): JSONObject {
        val env = requestEnvelope(path, query, body, signed, kpk)
        if (env.optInt("code", -1) != 200) return JSONObject()
        return env.optJSONObject("data") ?: JSONObject()
    }

    /** 与 [request] 同一条链路，但返回未拆封的响应信封（需要读业务码时用）。 */
    private fun requestEnvelope(
        path: String,
        query: Map<String, String> = emptyMap(),
        body: JSONObject? = null,
        signed: Boolean = false,
        kpk: Boolean = false,
    ): JSONObject {
        val params = linkedMapOf<String, String>()
        params.putAll(query)
        params["uid"] = if (hasCredential()) uid else "-1"
        params["token"] = if (hasCredential()) token else ""
        val bodyText = body?.toString().orEmpty()
        if (signed || kpk) {
            params["timestamp"] = (if (kpk) System.currentTimeMillis() / 1000L else System.currentTimeMillis()).toString()
            val signedPath = "/api/${path.trimStart('/')}"
            params["sign"] = if (kpk) signKpk(signedPath, params) else signQuery(signedPath, params, bodyText)
        }

        val qs = params.entries.joinToString("&") { "${it.key}=${urlEnc(it.value)}" }
        val fullUrl = "$apiOrigin${path.trimStart('/')}" + if (qs.isNotEmpty()) "?$qs" else ""

        val reqBuilder = Request.Builder().url(fullUrl)
        if (kpk) {
            val payloadJson = JSONObject()
                .put("devId", devId)
                .put("ver", "5.9.1")
                .put("plat", "ar")
                .put("net", "wifi")
                .put("channel", "wenyu")
                .put("svrVer", 50)
                .put("currentOsVersion", 35)
                .put("uid", uid)
                .put("token", token)
                .toString()
            reqBuilder
                .header("Accept", "application/json")
                .header("client", "android")
                .header("X-Requested-With", "cn.wenyu.bodian")
                .header("api-ver", "2")
                .header("payload", xorBase64(payloadJson))
                .header("User-Agent", "BoDianMusic/5.9.1 (Android; cn.wenyu.bodian)")
        } else {
            reqBuilder
                .header("User-Agent", "Dart/3.3 (dart:io)")
                .header("plat", "win")
                .header("channel", "W1")
                .header("ver", "1.1.7")
                .header("svrver", "13")
                .header("api-ver", "application/json")
                .header("brand", "Windows")
                .header("net", "wifi")
                .header("devid", devId)
                .header("qimei36", devId)
            if (hasCredential()) {
                reqBuilder.header("uid", uid).header("token", token)
            }
        }

        if (body != null) {
            reqBuilder.post(bodyText.toRequestBody("application/json; charset=utf-8".toMediaType()))
        }

        client.newCall(reqBuilder.build()).execute().use { res ->
            val raw = res.body?.string().orEmpty()
            if (!raw.trimStart().startsWith("{")) return JSONObject()
            return JSONObject(raw)
        }
    }

    private fun parseTracks(arr: JSONArray): List<MusicTrack> {
        val out = ArrayList<MusicTrack>(arr.length())
        for (i in 0 until arr.length()) {
            val w = arr.optJSONObject(i) ?: continue
            val id = w.optString("id").ifBlank { w.optString("rid") }.ifBlank { w.optString("musicRid") }
            if (id.isBlank()) continue
            val artistsArr = w.optJSONArray("artists")
            val artist = if (artistsArr != null && artistsArr.length() > 0) {
                (0 until artistsArr.length()).mapNotNull {
                    artistsArr.optJSONObject(it)?.optString("name")?.takeIf { n -> n.isNotBlank() }
                }.joinToString(" / ")
            } else {
                w.optString("artist")
            }.ifBlank { "波点音乐" }
            val cover = w.optString("albumPic")
                .ifBlank { w.optString("albumPic120") }
                .ifBlank { w.optString("pic") }
                .replace("http://", "https://")
                .replace(Regex("""\.webp(?=$|[?#])""", RegexOption.IGNORE_CASE), ".jpg")
            out += MusicTrack(
                id = id,
                title = w.optString("name").ifBlank { w.optString("songName") }.ifBlank { "未知歌曲" },
                artist = artist,
                album = w.optString("album"),
                albumId = w.optString("albumId").ifBlank { w.optString("albumid") },
                coverUrl = cover,
                durationMs = w.optLong("duration", 0L) * 1000L,
                platform = MusicPlatform.BODIAN,
            )
        }
        return out
    }

    companion object {
        /** 解析波点歌单数组（跳过 `sourceType == 6` 或带 `albumId` 的专辑条目）。 */
        internal fun parseBodianPlaylistsStatic(
            data: JSONObject,
            creator: String,
            subscribed: Boolean = false,
        ): List<MusicPlaylistSummary> {
            val arr = data.optJSONArray("playLists") ?: data.optJSONArray("list") ?: return emptyList()
            val out = ArrayList<MusicPlaylistSummary>(arr.length())
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                if (item.optInt("sourceType", 0) == 6 || item.optString("albumId").isNotBlank()) continue
                val id = item.optString("id")
                    .ifBlank { item.optString("playlistId") }
                    .ifBlank { item.optString("playListId") }
                if (id.isBlank()) continue
                out += MusicPlaylistSummary(
                    id = id,
                    title = item.optString("name").ifBlank { item.optString("title") }.ifBlank { "未命名歌单" },
                    creator = item.optString("creatorName")
                        .ifBlank { item.optString("creator") }
                        .ifBlank { item.optString("creator_name") }
                        .ifBlank { creator },
                    coverUrl = item.optString("pic")
                        .ifBlank { item.optString("picUrl") }
                        .ifBlank { item.optString("cover") }
                        .ifBlank { item.optString("img") }
                        .replace("http://", "https://"),
                    trackCount = item.optInt(
                        "musicCount",
                        item.optInt("songNum", item.optInt("musicNum", item.optInt("songnum", 0))),
                    ),
                    platform = MusicPlatform.BODIAN,
                    subscribed = subscribed,
                    accountPlaylist = !subscribed,
                )
            }
            return out
        }

        /** 解析波点收藏专辑条目（`service/collect/4/list` 的专辑混合项或 `service/collect/6/list`）。 */
        internal fun parseBodianCollectedAlbums(
            arr: JSONArray?,
            onlyAlbumEntries: Boolean,
        ): List<MusicAlbum> {
            if (arr == null) return emptyList()
            val out = ArrayList<MusicAlbum>(arr.length())
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val isAlbum = item.optInt("sourceType", 0) == 6 || item.optString("albumId").isNotBlank()
                if (onlyAlbumEntries && !isAlbum) continue
                val id = item.optString("albumId")
                    .ifBlank { item.optString("albumID") }
                    .ifBlank { item.optString("id") }
                if (id.isBlank()) continue
                out += MusicAlbum(
                    id = id,
                    title = item.optString("name")
                        .ifBlank { item.optString("album") }
                        .ifBlank { item.optString("albumName") }
                        .ifBlank { "未知专辑" },
                    artist = item.optString("artist")
                        .ifBlank { item.optString("artistName") }
                        .ifBlank { item.optString("singerName") }
                        .ifBlank { "波点音乐" },
                    coverUrl = item.optString("pic")
                        .ifBlank { item.optString("albumPic") }
                        .ifBlank { item.optString("picUrl") }
                        .ifBlank { item.optString("cover") }
                        .replace("http://", "https://"),
                    platform = MusicPlatform.BODIAN,
                    trackCount = item.optInt("songNum", item.optInt("musicNum", item.optInt("trackCount", 0))),
                )
            }
            return out
        }

        /**
         * 波点 App 识别的扫码载荷。旧的 `h5app.kuwo.cn/m/bodian-qr/index.html` 已 404
         * （COS NoSuchKey，2026-12-06 实测），扫码后打不开；现在用 bodian-oia.kuwo.cn。
         */
        fun qrScanUrl(code: String): String =
            "https://bodian-oia.kuwo.cn/bodian/download.html?pageName=login_pc&pt=3&id=${urlEnc(code)}"

        /**
         * 解析波点专辑检索结果。
         */
        fun parseAlbumArray(arr: JSONArray?): List<MusicAlbum> {
            if (arr == null) return emptyList()
            val out = ArrayList<MusicAlbum>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("albumId").ifBlank { obj.optString("id") }
                if (id.isBlank()) continue
                val artist = obj.optString("artist").ifBlank {
                    obj.optJSONArray("artists")?.optJSONObject(0)?.optString("name").orEmpty()
                }
                out += MusicAlbum(
                    id = id,
                    title = obj.optString("name").ifBlank { "未命名专辑" },
                    artist = artist.ifBlank { "未知艺术家" },
                    coverUrl = obj.optString("pic").replace("http://", "https://"),
                    platform = MusicPlatform.BODIAN,
                    trackCount = obj.optInt("musicCount", 0),
                )
            }
            return out
        }

        /**
         * 解析波点歌单检索结果。
         */
        fun parsePlaylistArray(arr: JSONArray?): List<MusicPlaylistSummary> {
            if (arr == null) return emptyList()
            val out = ArrayList<MusicPlaylistSummary>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id")
                if (id.isBlank()) continue
                out += MusicPlaylistSummary(
                    id = id,
                    title = obj.optString("name").ifBlank { "未命名歌单" },
                    creator = obj.optString("creator_name").ifBlank { "波点音乐" },
                    coverUrl = obj.optString("pic").replace("http://", "https://"),
                    trackCount = obj.optInt("musicnum", 0),
                    platform = MusicPlatform.BODIAN,
                )
            }
            return out
        }

        private val XOR_KEY = "bd2025@".toByteArray(Charsets.UTF_8)

        fun xorBase64(value: String): String {
            val input = value.toByteArray(Charsets.UTF_8)
            val output = ByteArray(input.size)
            for (i in input.indices) {
                output[i] = (input[i].toInt() xor XOR_KEY[i % XOR_KEY.size].toInt()).toByte()
            }
            return Base64.getEncoder().encodeToString(output)
        }

        fun signQuery(path: String, params: Map<String, String>, bodyText: String = ""): String {
            val encodedQuery = params.entries.joinToString("&") { "${it.key}=${urlEnc(it.value)}" }
            val sortedAlnum = encodedQuery.filter { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' }.toCharArray().apply { sort() }.concatToString()
            var seed = "kuwotest$sortedAlnum"
            if (bodyText.isNotEmpty()) {
                seed += md5Hex("${bodyText}kuwotest")
            }
            return md5Hex("$seed$path")
        }

        fun signKpk(path: String, params: Map<String, String>): String {
            val encodedQuery = params.entries.joinToString("&") { "${it.key}=${urlEnc(it.value)}" }
            val sortedAlnum = encodedQuery.filter { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' }.toCharArray().apply { sort() }.concatToString()
            return md5Hex("kuwotest$sortedAlnum$path")
        }

        fun md5Hex(value: String): String {
            val digest = MessageDigest.getInstance("MD5").digest(value.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }

        private fun urlEnc(s: String): String = URLEncoder.encode(s, "UTF-8")
    }
}
