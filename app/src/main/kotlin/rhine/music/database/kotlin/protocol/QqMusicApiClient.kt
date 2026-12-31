package rhine.music.database.kotlin.protocol

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * 纯 Kotlin QQ 音乐协议客户端（对标 Rhine-Plugin-Market plugins/qq/plugin.cjs）。
 * 基于 https://u.y.qq.com/cgi-bin/musicu.fcg + c.y.qq.com 歌词 + ssl.ptlogin2.qq.com 扫码体系。
 */
class QqMusicApiClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(false)
        .build(),
) : MusicSource, LikeCapable {
    override val platform: MusicPlatform = MusicPlatform.QQ

    private val musicuUrl = "https://u.y.qq.com/cgi-bin/musicu.fcg"
    private val lyricUrl = "https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg"
    private val connectClientId = CONNECT_CLIENT_ID

    private var uin: String = ""
    private var musicKey: String = ""
    private var rawCookie: String = ""

    data class QqQrChallenge(
        val qrSig: String,
        val bitmap: Bitmap?,
    )

    /** 加密后的 uin（登录响应的 `encryptUin`）：收藏歌单等接口要它，老凭据里没有就为空。 */
    private var euin: String = ""

    @Synchronized
    fun setCredentialCookie(cookie: String) {
        rawCookie = cookie.trim()
        val parsed = parseCookieString(rawCookie)
        uin = parsed["uin"].orEmpty().ifBlank { parsed["musicid"].orEmpty() }.removePrefix("o").trimStart('0')
        musicKey = parsed["qm_keyst"].orEmpty()
            .ifBlank { parsed["qqmusic_key"].orEmpty() }
            .ifBlank { parsed["musickey"].orEmpty() }
        euin = parsed["euin"].orEmpty()
    }

    @Synchronized
    fun getCredentialSummary(): PlatformAuthSession {
        return if (hasCredential()) {
            PlatformAuthSession(
                cookieOrToken = rawCookie,
                accountLabel = "QQ 音乐 (${uin})",
            )
        } else {
            PlatformAuthSession()
        }
    }

    @Synchronized
    fun hasCredential(): Boolean = uin.isNotBlank() && musicKey.isNotBlank()

    /**
     * 红心 / 取消红心（QQ 音乐「我喜欢」）。
     *
     * QQ 的"我喜欢"不是独立资源，而是系统歌单 `dirId = 201`：
     *  - 写入：`music.musicasset.PlaylistDetailWrite` 的 AddSonglist / DelSonglist，
     *    参数里要的是**数字 songId**（`v_songInfo[0].songId`），由 [MusicTrack.platformSongId] 携带；
     *  - 读回：`music.musicasset.SongFavRead` 的 IsSongFanByMid，参数里要的是 **songmid**。
     *
     * 写接口存在"返回成功但未生效"的情况，因此成功后一定再读回确认。
     */
    override suspend fun setSongLiked(track: MusicTrack, liked: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            if (!hasCredential()) {
                return@withContext Result.failure(IllegalStateException("请先登录 QQ 音乐"))
            }
            val numericId = resolveNumericSongId(track)
                ?: return@withContext Result.failure(IllegalStateException("缺少歌曲数字 ID"))
            runCatching {
                val req = callMusicuRaw(
                    module = FAV_WRITE_MODULE,
                    method = if (liked) "AddSonglist" else "DelSonglist",
                    param = JSONObject()
                        .put("dirId", FAV_DIR_ID)
                        .put(
                            "v_songInfo",
                            JSONArray().put(
                                JSONObject().put("songId", numericId).put("songType", 0),
                            ),
                        ),
                    androidAuth = true,
                )
                val code = req.optInt("code", -1)
                if (code != 0) {
                    error(req.optString("msg").ifBlank { "code=$code" })
                }
                req.optJSONObject("data")?.optInt("retCode", 0)?.let { ret ->
                    if (ret != 0) error("服务端返回 retCode=$ret")
                }
                // 写接口可能"返回 0 但没生效"，读回一次确认（读回失败不推翻已成功的写入）。
                val confirmed = runCatching { isSongFav(track.id) }.getOrNull()
                if (confirmed != null && confirmed != liked) {
                    error(if (liked) "服务端未确认收藏结果" else "服务端未确认取消结果")
                }
            }
        }

    /**
     * 解析写「我喜欢」需要的数字 songId。
     *
     * 列表里的主键是 songmid，且会话恢复后的曲目不带数字 id，
     * 因此缺失时用 `music.pf_song_detail_svr/get_song_detail_yqq` 按 mid 反查。
     */
    private fun resolveNumericSongId(track: MusicTrack): Long? {
        track.platformSongId.toLongOrNull()?.takeIf { it > 0L }?.let { return it }
        track.id.toLongOrNull()?.takeIf { it > 0L }?.let { return it }
        if (track.id.isBlank()) return null
        val detail = callMusicuRaw(
            module = "music.pf_song_detail_svr",
            method = "get_song_detail_yqq",
            param = JSONObject().put("song_type", 0).put("song_mid", track.id),
        )
        if (detail.optInt("code", -1) != 0) return null
        val data = detail.optJSONObject("data") ?: return null
        val info = data.optJSONObject("track_info")
            ?: data.optJSONObject("trackInfo")
            ?: data.optJSONObject("track")
            ?: return null
        return info.optLong("id", 0L).takeIf { it > 0L }
    }

    /** 读回红心状态；接口不可用时返回 null（不当作失败）。 */
    private fun isSongFav(songMid: String): Boolean? {
        if (songMid.isBlank()) return null
        val req = callMusicuRaw(
            module = "music.musicasset.SongFavRead",
            method = "IsSongFanByMid",
            param = JSONObject().put("v_songMid", JSONArray().put(songMid)),
            androidAuth = true,
        )
        if (req.optInt("code", -1) != 0) return null
        val data = req.optJSONObject("data") ?: return null
        // 官方返回结构：data.m_fan = { "<songmid>": true/false }（对标插件 decode）。
        data.optJSONObject("m_fan")?.let { fan ->
            if (fan.has(songMid)) {
                return when (val v = fan.opt(songMid)) {
                    is Boolean -> v
                    is Number -> v.toInt() != 0
                    is String -> v == "1" || v.equals("true", ignoreCase = true)
                    else -> null
                }
            }
        }
        // 兼容其它版本：布尔字段或数组里找同 mid 的条目。
        data.optBoolean("isFan", false).let { if (data.has("isFan")) return it }
        val arr = data.optJSONArray("v_songMid") ?: data.optJSONArray("list") ?: return null
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            if (item.optString("mid").ifBlank { item.optString("songMid") } == songMid) {
                return item.optInt("isFan", item.optInt("fan", 0)) == 1 ||
                    item.optBoolean("isFan", false)
            }
        }
        return null
    }

    suspend fun fetchToplists(): List<MusicPlaylistSummary> = withContext(Dispatchers.IO) {
        val resp = callMusicu(
            module = "musicToplist.ToplistInfoServer",
            method = "GetAll",
            param = JSONObject(),
        )
        val groups = resp.optJSONArray("group") ?: return@withContext emptyList()
        val out = ArrayList<MusicPlaylistSummary>()
        for (g in 0 until groups.length()) {
            val group = groups.optJSONObject(g) ?: continue
            val list = group.optJSONArray("toplist") ?: continue
            for (t in 0 until list.length()) {
                val item = list.optJSONObject(t) ?: continue
                val topId = item.optInt("topId", 0)
                if (topId <= 0) continue
                val title = item.optString("title")
                val cover = item.optString("headPicUrl")
                    .ifBlank { item.optString("frontPicUrl") }
                    .ifBlank { item.optString("musichallPicUrl") }
                    .replace("http://", "https://")
                val totalNum = item.optInt("totalNum", 20)
                val updateTime = item.optString("updateTime")
                out += MusicPlaylistSummary(
                    id = topId.toString(),
                    title = title,
                    creator = if (updateTime.isNotBlank()) "更新于 $updateTime" else "QQ 音乐榜单",
                    coverUrl = cover,
                    trackCount = totalNum,
                    platform = MusicPlatform.QQ,
                    isChart = true,
                )
            }
        }
        out
    }

    suspend fun fetchToplistTracks(topId: Int = 26, limit: Int = 300): List<MusicTrack> = withContext(Dispatchers.IO) {
        val target = limit.coerceAtLeast(1)
        val out = ArrayList<MusicTrack>()
        val seen = HashSet<String>()
        var offset = 0
        for (page in 0 until 20) {
            val fetchNum = minOf(100, target - out.size)
            if (fetchNum <= 0) break
            val resp = callMusicu(
                module = "musicToplist.ToplistInfoServer",
                method = "GetDetail",
                param = JSONObject()
                    .put("topid", topId)
                    .put("offset", offset)
                    .put("num", fetchNum)
                    .put("period", ""),
            )
            val songList = resp.optJSONArray("songInfoList") ?: break
            if (songList.length() == 0) break
            val parsed = parseMusicuSongs(songList)
            var added = 0
            parsed.forEach { if (seen.add(it.id)) { out += it; added++ } }
            offset += songList.length()
            val total = resp.optJSONObject("data")?.optInt("totalNum", 0) ?: 0
            if (out.size >= target || added == 0 || (total > 0 && offset >= total) || songList.length() < fetchNum) break
        }
        out
    }

    /** QQ 每日 30 首（`music.srfDissInfo.aiDissInfo / uniform_get_Dissinfo`，dirid=202）。 */
    suspend fun fetchDailySongs(): List<MusicTrack> = withContext(Dispatchers.IO) {
        if (!hasCredential()) return@withContext emptyList()
        val param = JSONObject()
            .put("dirid", 202)
            .put("optype", 3)
            .put("tag", 1)
            .put("userinfo", 0)
            .put("pic_dpi", 300)
        val androidData = runCatching {
            callMusicuRaw("music.srfDissInfo.aiDissInfo", "uniform_get_Dissinfo", param, androidAuth = true)
                .optJSONObject("data")
        }.getOrNull()
        val androidSongs = androidData?.optJSONArray("songlist")?.let { parseMusicuSongs(it) }.orEmpty()
        if (androidSongs.isNotEmpty()) return@withContext androidSongs
        val webData = runCatching {
            callMusicuWeb("music.srfDissInfo.aiDissInfo", "uniform_get_Dissinfo", param)
        }.getOrNull()
        webData?.optJSONArray("songlist")?.let { parseMusicuSongs(it) }.orEmpty()
    }

    /** QQ 猜你喜欢（`music.radioProxy.MbTrackRadioSvr / get_radio_track`）。 */
    suspend fun fetchGuessYouLikeTracks(): List<MusicTrack> = withContext(Dispatchers.IO) {
        if (!hasCredential()) return@withContext emptyList()
        val resp = runCatching {
            callMusicuRaw(
                "music.radioProxy.MbTrackRadioSvr",
                "get_radio_track",
                JSONObject().put("id", 99).put("firstplay", 1).put("num", 15),
                androidAuth = true,
            ).optJSONObject("data")
        }.getOrNull() ?: return@withContext emptyList()
        val arr = resp.optJSONArray("tracks") ?: return@withContext emptyList()
        parseMusicuSongs(arr)
    }

    /** QQ 推荐歌单（`music.playlist.PlaylistSquare / GetRecommendFeed`）。 */
    suspend fun fetchRecommendedPlaylists(limit: Int = 30): List<MusicPlaylistSummary> = withContext(Dispatchers.IO) {
        val resp = runCatching {
            callMusicu(
                "music.playlist.PlaylistSquare",
                "GetRecommendFeed",
                JSONObject().put("From", 0).put("Size", limit.coerceIn(1, 60)),
            )
        }.getOrNull() ?: return@withContext emptyList()
        val list = resp.optJSONArray("List") ?: return@withContext emptyList()
        val out = ArrayList<MusicPlaylistSummary>(list.length())
        for (i in 0 until list.length()) {
            val basic = list.optJSONObject(i)?.optJSONObject("Playlist")?.optJSONObject("basic") ?: continue
            val tid = basic.optLong("tid", 0L)
            if (tid <= 0L) continue
            val cover = basic.optJSONObject("cover")
            val coverUrl = listOf("default_url", "big_url", "medium_url", "small_url")
                .firstNotNullOfOrNull { key -> cover?.optString(key)?.takeIf { it.isNotBlank() } }
                .orEmpty()
                .replace("http://", "https://")
            val creatorNick = basic.optJSONObject("creator")?.optString("nick").orEmpty().ifBlank { "QQ 音乐推荐" }
            out += MusicPlaylistSummary(
                id = tid.toString(),
                title = basic.optString("title").ifBlank { "未命名歌单" },
                creator = creatorNick,
                coverUrl = coverUrl,
                trackCount = basic.optInt("song_cnt", 0),
                platform = MusicPlatform.QQ,
            )
        }
        out
    }

    /** QQ 新歌速递（`newsong.NewSongServer / get_new_song_info`，默认 area=5 最新）。 */
    suspend fun fetchNewSongs(area: Int = 5): List<MusicTrack> = withContext(Dispatchers.IO) {
        val resp = runCatching {
            callMusicu(
                "newsong.NewSongServer",
                "get_new_song_info",
                JSONObject().put("type", area),
            )
        }.getOrNull() ?: return@withContext emptyList()
        val arr = resp.optJSONArray("songlist") ?: return@withContext emptyList()
        parseMusicuSongs(arr)
    }

    /** QQ 新专辑（`newalbum.NewAlbumServer / get_new_album_info`）。 */
    suspend fun fetchNewAlbums(page: Int = 1, pageSize: Int = 20, area: Int = 1): List<MusicAlbum> =
        withContext(Dispatchers.IO) {
            val start = (page - 1).coerceAtLeast(0) * pageSize
            val resp = runCatching {
                callMusicu(
                    "newalbum.NewAlbumServer",
                    "get_new_album_info",
                    JSONObject().put("area", area).put("sin", 0).put("start", start).put("num", pageSize.coerceIn(1, 40)),
                )
            }.getOrNull() ?: return@withContext emptyList()
            val arr = resp.optJSONArray("albums") ?: return@withContext emptyList()
            parseFavoriteAlbums(arr)
        }

    /** QQ 歌单分类列表（`music.web_category_svr / get_hot_category`）。 */
    suspend fun fetchPlaylistCategories(): List<Pair<String, String>> = withContext(Dispatchers.IO) {
        val resp = runCatching {
            callMusicu(
                "music.web_category_svr",
                "get_hot_category",
                JSONObject().put("qq", ""),
            )
        }.getOrNull() ?: return@withContext emptyList()
        val groups = resp.optJSONArray("category") ?: return@withContext emptyList()
        val out = LinkedHashMap<String, String>()
        for (g in 0 until groups.length()) {
            val items = groups.optJSONObject(g)?.optJSONArray("items") ?: continue
            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                val id = item.optInt("item_id", 0)
                val name = item.optString("item_name").trim()
                if (id > 0 && name.isNotEmpty()) out[id.toString()] = name
            }
        }
        out.entries.map { it.key to it.value }
    }

    /** QQ 分类歌单（`music.playlist.PlayListCategory / get_category_content`）。 */
    suspend fun fetchCategoryPlaylists(
        categoryId: String,
        page: Int = 1,
        pageSize: Int = 30,
    ): List<MusicPlaylistSummary> = withContext(Dispatchers.IO) {
        val cid = categoryId.toIntOrNull()
        if (cid == null || cid <= 0) return@withContext fetchRecommendedPlaylists(pageSize)
        val resp = runCatching {
            callMusicu(
                "music.playlist.PlayListCategory",
                "get_category_content",
                JSONObject()
                    .put("caller", "0")
                    .put("category_id", cid)
                    .put("page", (page - 1).coerceAtLeast(0))
                    .put("size", pageSize.coerceIn(1, 40))
                    .put("use_page", 1),
            )
        }.getOrNull() ?: return@withContext emptyList()
        val items = resp.optJSONObject("content")?.optJSONArray("v_item") ?: return@withContext emptyList()
        val out = ArrayList<MusicPlaylistSummary>(items.length())
        for (i in 0 until items.length()) {
            val basic = items.optJSONObject(i)?.optJSONObject("basic") ?: continue
            val tid = basic.optLong("tid", 0L)
            if (tid <= 0L) continue
            val cover = basic.optJSONObject("cover")
            val coverUrl = listOf("big_url", "medium_url", "small_url", "default_url")
                .firstNotNullOfOrNull { key -> cover?.optString(key)?.takeIf { it.isNotBlank() } }
                .orEmpty()
                .replace("http://", "https://")
            val creator = basic.optJSONObject("creator")?.optString("nick").orEmpty().ifBlank { "QQ 音乐" }
            out += MusicPlaylistSummary(
                id = tid.toString(),
                title = basic.optString("title").ifBlank { "未命名歌单" },
                creator = creator,
                coverUrl = coverUrl,
                trackCount = basic.optInt("song_cnt", 0),
                platform = MusicPlatform.QQ,
            )
        }
        out
    }

    /**
     * 单曲搜索（兼容旧接口，内部走 [search]）。
     */
    suspend fun searchSongs(keyword: String, limit: Int = 30): List<MusicTrack> =
        search(keyword, SearchType.SONG, 1, limit).tracks

    /**
     * 多类型分页搜索：单曲走 Lite 接口，专辑 / 歌手 / 歌单走桌面端检索接口。
     * 桌面端接口在未登录或被风控时会返回空列表，此时返回空的 [SearchResult]。
     */
    override suspend fun search(
        query: String,
        type: SearchType,
        page: Int,
        pageSize: Int,
    ): SearchResult = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isEmpty()) return@withContext SearchResult(type = type, page = page, pageSize = pageSize)
        if (type == SearchType.SONG) {
            val tracks = searchSongsInternal(q, pageSize, page)
            return@withContext SearchResult(
                type = type,
                tracks = tracks,
                page = page,
                pageSize = pageSize,
                total = tracks.size,
            )
        }
        val data = runCatching {
            callMusicu(
                module = "music.search.SearchCgiService",
                method = "DoSearchForQQMusicDesktop",
                param = JSONObject()
                    .put("search_id", newSearchId())
                    .put("remoteplace", "txt.yqq.top")
                    .put("query", q)
                    .put("search_type", desktopSearchType(type))
                    .put("num_per_page", pageSize)
                    .put("page_num", page)
                    .put("highlight", 0)
                    .put("nqc_flag", 0)
                    .put("page_id", 1)
                    .put("grp", 1)
                    .put("grp2", 1),
            )
        }.getOrNull() ?: return@withContext SearchResult(type = type, page = page, pageSize = pageSize)
        val body = data.optJSONObject("body")
        when (type) {
            SearchType.ALBUM -> {
                val albums = parseDesktopAlbums(body?.optJSONObject("album")?.optJSONArray("list"))
                SearchResult(type = type, albums = albums, page = page, pageSize = pageSize, total = albums.size)
            }
            SearchType.ARTIST -> {
                val artists = parseDesktopArtists(body?.optJSONObject("singer")?.optJSONArray("list"))
                SearchResult(type = type, artists = artists, page = page, pageSize = pageSize, total = artists.size)
            }
            SearchType.PLAYLIST -> {
                val playlists = parseDesktopPlaylists(body?.optJSONObject("songlist")?.optJSONArray("list"))
                SearchResult(type = type, playlists = playlists, page = page, pageSize = pageSize, total = playlists.size)
            }
            else -> SearchResult(type = type, page = page, pageSize = pageSize)
        }
    }

    /**
     * 歌单曲目：走 `music.srfDissInfo.aiDissInfo / uniform_get_Dissinfo`（按 tid 分页读取，无 500 首上限）。
     * 旧的 `fcg_v8_playlist_read.fcg` 已下线；`hasmore` 实为整型 0/1，必须用 [parseHasMore] 解析。
     */
    override suspend fun fetchPlaylistTracks(playlistId: String): List<MusicTrack> = withContext(Dispatchers.IO) {
        val tid = playlistId.trim().toLongOrNull() ?: return@withContext emptyList()
        val out = ArrayList<MusicTrack>()
        val seen = HashSet<String>()
        var begin = 0
        for (pageIdx in 0 until 200) {
            val param = JSONObject()
                .put("disstid", tid)
                .put("userinfo", 1)
                .put("tag", 1)
                .put("orderlist", 1)
                .put("song_begin", begin)
                .put("song_num", 1000)
                .put("onlysonglist", 0)
                .put("enc_host_uin", "")
            val data = if (hasCredential()) {
                runCatching {
                    callMusicuRaw("music.srfDissInfo.aiDissInfo", "uniform_get_Dissinfo", param, androidAuth = true)
                        .optJSONObject("data")
                }.getOrNull()?.takeIf { it.optJSONArray("songlist") != null }
                    ?: runCatching {
                        callMusicuWeb("music.srfDissInfo.aiDissInfo", "uniform_get_Dissinfo", param)
                    }.getOrNull()
            } else {
                runCatching {
                    callMusicuWeb("music.srfDissInfo.aiDissInfo", "uniform_get_Dissinfo", param)
                }.getOrNull()
            } ?: break
            val page = data.optJSONArray("songlist") ?: break
            if (page.length() == 0) break
            val parsed = parseMusicuSongs(page)
            var added = 0
            parsed.forEach { if (seen.add(it.id)) { out += it; added++ } }
            begin += page.length()
            val total = data.optInt("total_song_num", 0)
            val hasMore = parseHasMore(data, "hasmore")
            if (added == 0 || (total > 0 && out.size >= total) || (!hasMore && (total <= 0 || out.size >= total))) {
                break
            }
        }
        out
    }

    /**
     * 「我喜欢」曲目。QQ 的「我喜欢」是系统歌单 `dirId = 201`，在 `PlaylistBaseRead/GetPlaylistByUin`
     * 的 `v_playlist` 行里带着 tid（实测 tid=2845240044），拿到 tid 就能走 [fetchPlaylistTracks]
     * （`uniform_get_Dissinfo`）读曲目，不用另造协议。
     */
    suspend fun fetchLikedTracks(): Result<List<MusicTrack>> = withContext(Dispatchers.IO) {
        if (!hasCredential()) return@withContext Result.failure(IllegalStateException("请先登录 QQ 音乐"))
        val tid = runCatching { favoriteTid() }.getOrNull()
            ?: return@withContext Result.failure(IllegalStateException("未找到 QQ 音乐「我喜欢」歌单"))
        runCatching { fetchPlaylistTracks(tid.toString()) }
    }

    private suspend fun favoriteTid(): Long? {
        val arr = callMusicuWeb(
            "music.musicasset.PlaylistBaseRead",
            "GetPlaylistByUin",
            JSONObject().put("uin", uin).put("bWithoutStatus", false),
        ).optJSONArray("v_playlist") ?: return null
        val rows = ArrayList<Pair<Long, Int>>(arr.length())
        for (i in 0 until arr.length()) {
            val row = arr.optJSONObject(i) ?: continue
            rows += row.optLong("tid", 0L) to row.optInt("dirId", 0)
        }
        return pickFavoriteTid(rows)
    }

    /** 用户自己的歌单：自建 + 收藏（「我的歌单」页用）。 */
    suspend fun fetchMyPlaylists(): List<MusicPlaylistSummary> =
        (fetchCreatedPlaylists() + fetchFavedPlaylists()).distinctBy { it.id }

    /** 自建歌单（`PlaylistBaseRead/GetPlaylistByUin`）。统一用 tid 作 id，跳过 dirId=201「我喜欢」。 */
    suspend fun fetchCreatedPlaylists(): List<MusicPlaylistSummary> = withContext(Dispatchers.IO) {
        if (!hasCredential()) return@withContext emptyList()
        val arr = runCatching {
            callMusicuWeb(
                "music.musicasset.PlaylistBaseRead",
                "GetPlaylistByUin",
                JSONObject().put("uin", uin).put("bWithoutStatus", false),
            )
        }.getOrNull()?.optJSONArray("v_playlist") ?: return@withContext emptyList()
        val out = ArrayList<MusicPlaylistSummary>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val tid = item.optLong("tid", 0L)
            val dirId = item.optInt("dirId", 0)
            if (tid <= 0L || dirId == FAV_DIR_ID) continue
            val cover = listOf("bigpicUrl", "picUrl", "picurl", "coverUrl", "logo", "albumPicUrl")
                .firstNotNullOfOrNull { key -> item.optString(key).takeIf { it.isNotBlank() } }
                .orEmpty()
                .replace("http://", "https://")
            out += MusicPlaylistSummary(
                id = tid.toString(),
                title = item.optString("dirName").ifBlank { "未命名歌单" },
                creator = "QQ 音乐 · 自建歌单",
                coverUrl = cover,
                trackCount = item.optInt("songNum", 0),
                platform = MusicPlatform.QQ,
                subscribed = false,
                special = dirId in 201..206,
                accountPlaylist = dirId in 1..199,
            )
        }
        out
    }

    /** 收藏的歌单（`PlaylistFavRead/CgiGetPlaylistFavInfo`，分页取全并标注 `subscribed = true`）。 */
    suspend fun fetchFavedPlaylists(): List<MusicPlaylistSummary> = withContext(Dispatchers.IO) {
        if (!hasCredential()) return@withContext emptyList()
        val favUin = euin.ifBlank { uin }
        if (favUin.isBlank()) return@withContext emptyList()
        val out = LinkedHashMap<String, MusicPlaylistSummary>()
        var offset = 0
        val pageSize = 100
        for (page in 0 until 50) {
            val data = runCatching {
                callMusicuWeb(
                    "music.musicasset.PlaylistFavRead",
                    "CgiGetPlaylistFavInfo",
                    JSONObject().put("uin", favUin).put("offset", offset).put("size", pageSize),
                )
            }.getOrNull() ?: break
            val arr = data.optJSONArray("v_list") ?: break
            if (arr.length() == 0) break
            val before = out.size
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val tid = item.optLong("tid", 0L).takeIf { it > 0L } ?: item.optLong("id", 0L)
                if (tid <= 0L) continue
                val cover = listOf("bigpicUrl", "picUrl", "picurl", "coverUrl", "logo", "albumPicUrl", "cover")
                    .firstNotNullOfOrNull { key -> item.optString(key).takeIf { it.isNotBlank() } }
                    .orEmpty()
                    .replace("http://", "https://")
                val id = tid.toString()
                out[id] = MusicPlaylistSummary(
                    id = id,
                    title = item.optString("name").ifBlank { item.optString("dirName") }.ifBlank { "未命名歌单" },
                    creator = item.optString("creator").ifBlank { "QQ 音乐 · 收藏歌单" },
                    coverUrl = cover,
                    trackCount = item.optInt("songNum", item.optInt("songnum", 0)),
                    platform = MusicPlatform.QQ,
                    subscribed = true,
                    accountPlaylist = false,
                )
            }
            offset += arr.length()
            val hasMore = parseHasMore(data, "hasmore")
            val total = data.optInt("total", 0)
            if (out.size == before || (!hasMore && (total <= 0 || offset >= total))) break
        }
        out.values.toList()
    }

    /** 收藏的专辑（`fcg_get_profile_order_asset.fcg`, `reqtype=2`，分页取全）。 */
    suspend fun fetchFavoriteAlbums(pageSize: Int = 50): List<MusicAlbum> = withContext(Dispatchers.IO) {
        if (!hasCredential()) return@withContext emptyList()
        val limit = pageSize.coerceIn(1, 100)
        val out = LinkedHashMap<String, MusicAlbum>()
        var offset = 0
        for (page in 0 until 50) {
            val ein = offset + limit - 1
            val url = "https://c.y.qq.com/fav/fcgi-bin/fcg_get_profile_order_asset.fcg" +
                "?ct=20&cid=205360956&userid=$uin&reqtype=2&sin=$offset&ein=$ein&format=json"
            val req = Request.Builder()
                .url(url)
                .header("Referer", "https://y.qq.com/")
                .header("Cookie", "uin=$uin; qqmusic_uin=$uin; qm_keyst=$musicKey; qqmusic_key=$musicKey")
                .header("User-Agent", WEB_USER_AGENT)
                .build()
            val raw = runCatching {
                client.newCall(req).execute().use { it.body?.string().orEmpty() }
            }.getOrDefault("")
            if (!raw.trimStart().startsWith("{")) break
            val root = runCatching { JSONObject(raw) }.getOrNull() ?: break
            if (root.optInt("code", -1) != 0) break
            val data = root.optJSONObject("data") ?: break
            val arr = data.optJSONArray("albumlist") ?: break
            if (arr.length() == 0) break
            val parsed = parseFavoriteAlbums(arr)
            val before = out.size
            parsed.forEach { out[it.id] = it }
            offset += arr.length()
            val total = data.optInt("totalalbum", 0)
            val hasMore = parseHasMore(data, "has_more") || (total > 0 && offset < total)
            if (!hasMore || out.size == before) break
        }
        out.values.toList()
    }

    /** 收藏 / 取消收藏歌单（`PlaylistFavWrite` 的 FavPlaylist / CancelFavPlaylist，写接口走官方 Android 身份）。 */
    suspend fun setPlaylistFavorited(tid: String, favorited: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        if (!hasCredential()) return@withContext Result.failure(IllegalStateException("请先登录 QQ 音乐"))
        val id = tid.trim().toLongOrNull()
            ?: return@withContext Result.failure(IllegalArgumentException("歌单 id 无效"))
        val resp = runCatching {
            callMusicuRaw(
                "music.musicasset.PlaylistFavWrite",
                if (favorited) "FavPlaylist" else "CancelFavPlaylist",
                JSONObject().put("uin", uin).put("v_playlistId", JSONArray().put(id)),
                androidAuth = true,
            )
        }.getOrNull() ?: return@withContext Result.failure(IllegalStateException("网络请求失败"))
        if (resp.optInt("code", -1) != 0) {
            return@withContext Result.failure(
                IllegalStateException(resp.optString("msg").ifBlank { "操作失败（code=${resp.optInt("code", -1)}）" }),
            )
        }
        Result.success(Unit)
    }

    /**
     * 删除自建歌单（`PlaylistBaseWrite/DelPlaylist`，参数要 dirId）：先按 tid 反查 dirId，系统歌单（201–206）拒绝删除。
     */
    suspend fun deletePlaylist(tid: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!hasCredential()) return@withContext Result.failure(IllegalStateException("请先登录 QQ 音乐"))
        val dirId = createdDirIdOf(tid.trim())
            ?: return@withContext Result.failure(IllegalStateException("未找到这个自建歌单"))
        if (dirId in 201..206) {
            return@withContext Result.failure(IllegalStateException("系统歌单不能删除"))
        }
        val resp = runCatching {
            callMusicuRaw(
                "music.musicasset.PlaylistBaseWrite",
                "DelPlaylist",
                JSONObject().put("dirId", dirId),
                androidAuth = true,
            )
        }.getOrNull() ?: return@withContext Result.failure(IllegalStateException("网络请求失败"))
        if (resp.optInt("code", -1) != 0) {
            return@withContext Result.failure(
                IllegalStateException(resp.optString("msg").ifBlank { "删除失败（code=${resp.optInt("code", -1)}）" }),
            )
        }
        Result.success(Unit)
    }

    /** 按 tid 查自建歌单的 dirId（删除接口只认 dirId）。 */
    private suspend fun createdDirIdOf(tid: String): Int? {
        val arr = runCatching {
            callMusicuWeb(
                "music.musicasset.PlaylistBaseRead",
                "GetPlaylistByUin",
                JSONObject().put("uin", uin).put("bWithoutStatus", false),
            )
        }.getOrNull()?.optJSONArray("v_playlist") ?: return null
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            if (item.optLong("tid", 0L).toString() == tid) return item.optInt("dirId", 0).takeIf { it > 0 }
        }
        return null
    }

    /**
     * 歌单类读取走 y.qq.com 网页的 `comm`（`ct=24` / `cv=4747474` / `g_tk=hash33(musickey)`）；
     * 写接口仍走 [callMusicuRaw] 的官方 Android 身份。
     */
    private fun callMusicuWeb(module: String, method: String, param: JSONObject): JSONObject {
        val gTk = hash33(musicKey, 5381).toString()
        val comm = JSONObject()
            .put("needNewCode", 1)
            .put("notice", 0)
            .put("platform", "yqq.json")
            .put("cv", 4747474)
            .put("ct", 24)
            .put("format", "json")
            .put("inCharset", "utf-8")
            .put("outCharset", "utf-8")
            .put("uin", uin)
            .put("g_tk", gTk)
            .put("g_tk_new_20200303", gTk)
        val payload = JSONObject()
            .put("comm", comm)
            .put("req_0", JSONObject().put("module", module).put("method", method).put("param", param))
        val req = Request.Builder()
            .url(musicuUrl)
            .header("Cookie", "uin=$uin; qqmusic_uin=$uin; qm_keyst=$musicKey; qqmusic_key=$musicKey")
            .header("Referer", "https://y.qq.com/")
            .header("User-Agent", WEB_USER_AGENT)
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        client.newCall(req).execute().use { res ->
            val raw = res.body?.string().orEmpty()
            if (!raw.trimStart().startsWith("{")) return JSONObject()
            return JSONObject(raw).optJSONObject("req_0")?.optJSONObject("data") ?: JSONObject()
        }
    }

    /**
     * 专辑曲目（fcg_v8_album_info_cp 接口；空结果回退 music.musichallAlbum.AlbumSongList 分页读取）。
     */
    override suspend fun fetchAlbumTracks(albumId: String): List<MusicTrack> = withContext(Dispatchers.IO) {
        val id = albumId.trim()
        if (id.isEmpty()) return@withContext emptyList()
        val url = "https://c.y.qq.com/v8/fcg-bin/fcg_v8_album_info_cp.fcg?albummid=$id&format=json&outCharset=utf-8"
        val body = runCatching { getJsonText(url) }.getOrDefault("")
        val legacyTracks = if (body.isNotBlank()) {
            runCatching {
                JSONObject(body).optJSONObject("data")?.optJSONArray("list")?.let { parseMusicuSongs(it) }.orEmpty()
            }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        if (legacyTracks.isNotEmpty()) return@withContext legacyTracks
        val out = ArrayList<MusicTrack>()
        val seen = HashSet<String>()
        var begin = 0
        for (page in 0 until 50) {
            val data = runCatching {
                callMusicu(
                    "music.musichallAlbum.AlbumSongList",
                    "GetAlbumSongList",
                    JSONObject().put("albumMid", id).put("begin", begin).put("num", 100).put("order", 2),
                )
            }.getOrNull() ?: break
            val list = data.optJSONArray("songList") ?: break
            if (list.length() == 0) break
            val unwrapped = JSONArray()
            for (i in 0 until list.length()) {
                val item = list.optJSONObject(i) ?: continue
                unwrapped.put(item.optJSONObject("songInfo") ?: item)
            }
            var added = 0
            parseMusicuSongs(unwrapped).forEach { if (seen.add(it.id)) { out += it; added++ } }
            begin += list.length()
            val total = data.optInt("totalNum", 0)
            if (added == 0 || (total > 0 && begin >= total) || list.length() < 100) break
        }
        out
    }

    /**
     * 歌手歌曲（musicu SingerSongList 接口，未登录或被风控时返回空结果）。
     */
    override suspend fun fetchArtistSongs(
        artistId: String,
        page: Int,
        pageSize: Int,
    ): SearchResult = withContext(Dispatchers.IO) {
        val id = artistId.trim()
        if (id.isEmpty()) return@withContext SearchResult(type = SearchType.SONG, page = page, pageSize = pageSize)
        val data = runCatching {
            callMusicu(
                module = "music.singer.SingerSongList",
                method = "GetSingerSongList",
                param = JSONObject()
                    .put("singerMid", id)
                    .put("begin", (page - 1).coerceAtLeast(0) * pageSize)
                    .put("num", pageSize)
                    .put("order", 1)
                    .put("search", 0)
                    .put("song_begin", (page - 1).coerceAtLeast(0) * pageSize)
                    .put("song_num", pageSize),
            )
        }.getOrNull() ?: return@withContext SearchResult(type = SearchType.SONG, page = page, pageSize = pageSize)
        val arr = data.optJSONArray("songList")
            ?: data.optJSONArray("songlist")
            ?: data.optJSONArray("list")
        val tracks = arr?.let { parseMusicuSongs(it) }.orEmpty()
        SearchResult(type = SearchType.SONG, tracks = tracks, page = page, pageSize = pageSize, total = tracks.size)
    }

    /**
     * QQ 暂未提供稳定的歌手专辑接口，返回空结果。
     */
    override suspend fun fetchArtistAlbums(
        artistId: String,
        page: Int,
        pageSize: Int,
    ): SearchResult = withContext(Dispatchers.IO) {
        SearchResult(type = SearchType.ALBUM, page = page, pageSize = pageSize)
    }

    /**
     * QQ 评论接口需要登录态与风控参数，当前返回空列表。
     */
    override suspend fun fetchComments(
        trackId: String,
        hot: Boolean,
        page: Int,
        pageSize: Int,
    ): List<MusicComment> = withContext(Dispatchers.IO) {
        emptyList()
    }

    private suspend fun searchSongsInternal(keyword: String, limit: Int, page: Int): List<MusicTrack> {
        val q = keyword.trim()
        if (q.isEmpty()) return emptyList()
        // 实测（2026-12-13，登录态 QQ 929904317）：同一关键词 search_type=0 返回 item_song=0，
        // search_type=7 返回 item_song=30。原先「登录走 0」的分支就是检索为空的根因（V2.7 §7 D8）。
        val searchType = 7
        val data = runCatching {
            callMusicu(
                module = "music.search.SearchCgiService",
                method = "DoSearchForQQMusicLite",
                param = JSONObject()
                    .put("search_id", newSearchId())
                    .put("remoteplace", "search.android.keyboard")
                    .put("query", q)
                    .put("search_type", searchType)
                    .put("num_per_page", limit)
                    .put("page_num", page.coerceAtLeast(1))
                    .put("highlight", 0)
                    .put("nqc_flag", 0)
                    .put("page_id", 1)
                    .put("grp", 1),
            )
        }.getOrNull() ?: return emptyList()
        val arr = data.optJSONObject("body")?.optJSONArray("item_song") ?: return emptyList()
        return parseMusicuSongs(arr)
    }

    private fun newSearchId(): String =
        "${(1..9).random()}${(1..17).map { (0..9).random() }.joinToString("")}"

    private fun desktopSearchType(type: SearchType): Int = when (type) {
        SearchType.SONG -> 0
        SearchType.ARTIST -> 2
        SearchType.PLAYLIST -> 3
        SearchType.ALBUM -> 8
    }

    suspend fun resolvePlayback(track: MusicTrack, quality: SoundQuality): ResolvedPlaybackSource =
        withContext(Dispatchers.IO) {
            val mid = track.id
            val mediaMid = track.mediaMid.ifBlank { mid }
            val guid = UUID.randomUUID().toString().replace("-", "")

            val candidates = when (quality) {
                SoundQuality.HIRES, SoundQuality.LOSSLESS -> listOf("F000" to ".flac", "M800" to ".mp3", "M500" to ".mp3", "C400" to ".m4a")
                SoundQuality.EXHIGH -> listOf("M800" to ".mp3", "M500" to ".mp3", "C400" to ".m4a")
                SoundQuality.STANDARD -> listOf("M500" to ".mp3", "C400" to ".m4a")
            }

            var resolvedUrl = ""
            var tag = "QQ · 128K"

            // 1. 尝试正式品质 VKey
            for ((prefix, ext) in candidates) {
                val url = queryVkeyUrl(mid, "$prefix$mid$mediaMid$ext", guid)
                if (url.isNotEmpty()) {
                    resolvedUrl = url
                    tag = when (prefix) {
                        "F000" -> "QQ · FLAC"
                        "M800" -> "QQ · 320K"
                        "C400" -> "QQ · M4A"
                        else -> "QQ · 128K"
                    }
                    break
                }
            }

            // 2. 若未登录或受限，回退试听片段 RS02
            if (resolvedUrl.isEmpty()) {
                val preview = queryVkeyUrl(mid, "RS02$mediaMid.mp3", guid)
                if (preview.isNotEmpty()) {
                    resolvedUrl = preview
                    tag = "QQ · 试听"
                }
            }

            val document = runCatching { fetchLyricDocument(mid) }.getOrDefault(LyricDocument.EMPTY)
            ResolvedPlaybackSource(
                streamUrl = resolvedUrl,
                coverUrl = track.coverUrl,
                albumName = track.album,
                lrcText = document.raw,
                qualityTag = tag,
                lyrics = document,
            )
        }

    private fun queryVkeyUrl(songmid: String, filename: String, guid: String): String {
        val resp = runCatching {
            callMusicu(
                module = "music.vkey.GetVkey",
                method = "UrlGetVkey",
                param = JSONObject()
                    .put("filename", JSONArray().put(filename))
                    .put("guid", guid)
                    .put("songmid", JSONArray().put(songmid))
                    .put("songtype", JSONArray().put(0))
                    .put("uin", uin.ifBlank { "0" })
                    .put("ctx", 0),
            )
        }.getOrNull() ?: return ""

        val info = resp.optJSONArray("midurlinfo")?.optJSONObject(0) ?: return ""
        val purl = info.optString("purl")
        if (purl.isBlank()) return ""

        val sipArr = resp.optJSONArray("sip")
        var domain = "https://dl.stream.qqmusic.qq.com/"
        if (sipArr != null && sipArr.length() > 0) {
            val cand = (0 until sipArr.length())
                .map { sipArr.optString(it) }
                .firstOrNull { it.startsWith("http") && !it.startsWith("http://ws") }
                ?: sipArr.optString(0)
            if (cand.startsWith("http")) {
                domain = if (cand.endsWith("/")) cand else "$cand/"
            }
        }
        return "$domain$purl"
    }

    /**
     * 拉取歌曲歌词（base64 编码的主 LRC）。
     */
    suspend fun fetchLyrics(songmid: String): String = withContext(Dispatchers.IO) {
        val obj = runCatching { fetchLyricResponse(songmid) }.getOrNull() ?: return@withContext ""
        decodeBase64Text(obj.optString("lyric"))
    }

    /**
     * 拉取歌曲歌词文档：主 LRC（lyric）+ 翻译（trans）。
     */
    suspend fun fetchLyricDocument(songmid: String): LyricDocument = withContext(Dispatchers.IO) {
        val obj = runCatching { fetchLyricResponse(songmid) }.getOrNull()
            ?: return@withContext LyricDocument.EMPTY
        val lyric = decodeBase64Text(obj.optString("lyric"))
        val translation = decodeBase64Text(obj.optString("trans"))
        LyricsParser.parse(raw = lyric, translationRaw = translation)
    }

    private suspend fun fetchLyricResponse(songmid: String): JSONObject {
        val url = "$lyricUrl?songmid=${urlEnc(songmid)}&format=json&outCharset=utf-8&pcachetime=${System.currentTimeMillis()}"
        val req = Request.Builder()
            .url(url)
            .header("Referer", "https://y.qq.com/")
            .header("User-Agent", "okhttp/3.14.9")
            .build()
        client.newCall(req).execute().use { res ->
            val body = res.body?.string().orEmpty()
            if (!body.trimStart().startsWith("{")) return JSONObject()
            return JSONObject(body)
        }
    }

    private suspend fun getJsonText(url: String): String {
        val req = Request.Builder()
            .url(url)
            .header("Referer", "https://y.qq.com/")
            .header("User-Agent", "Mozilla/5.0")
            .build()
        return client.newCall(req).execute().use { res -> res.body?.string().orEmpty() }
    }

    private fun decodeBase64Text(raw: String): String {
        if (raw.isBlank()) return ""
        return runCatching {
            val clean = raw.replace("\r", "").replace("\n", "").trim()
            String(Base64.getDecoder().decode(clean), Charsets.UTF_8)
        }.getOrDefault("")
    }

    suspend fun createPtloginQr(): QqQrChallenge = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(ptqrShowUrl(Math.random())).build()
        client.newCall(req).execute().use { res ->
            val qrSig = res.headers("Set-Cookie")
                .firstNotNullOfOrNull { line ->
                    val pair = line.substringBefore(';').trim()
                    if (pair.startsWith("qrsig=")) pair.substringAfter("qrsig=") else null
                }.orEmpty()
            val bytes = res.body?.bytes()
            val bmp = bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
            check(qrSig.isNotBlank() && bmp != null) {
                "QQ 未返回登录二维码（HTTP ${res.code}），请重试或改用 Cookie 导入"
            }
            QqQrChallenge(qrSig = qrSig, bitmap = bmp)
        }
    }

    suspend fun checkPtloginQr(qrSig: String): NeteaseQrCheckResult = withContext(Dispatchers.IO) {
        if (qrSig.isBlank()) return@withContext NeteaseQrCheckResult(800, "二维码参数无效")
        val url = ptqrLoginUrl(qrSig)
        val req = Request.Builder()
            .url(url)
            .header("Cookie", "qrsig=$qrSig")
            .build()
        val rawText = client.newCall(req).execute().use { res -> res.body?.string().orEmpty() }
        val inner = Regex("""ptuiCB\((.*)\)""", RegexOption.DOT_MATCHES_ALL).find(rawText)?.groupValues?.get(1)
            ?: return@withContext NeteaseQrCheckResult(801, "等待扫码中...")
        val args = Regex("""'([^']*)'""").findAll(inner).map { it.groupValues[1] }.toList()
        val code = args.getOrNull(0)?.toIntOrNull() ?: 66
        when (code) {
            66 -> NeteaseQrCheckResult(801, "请使用手机 QQ 扫码确认")
            67 -> NeteaseQrCheckResult(802, "已扫码，请在手机端确认登录")
            65 -> NeteaseQrCheckResult(800, "二维码已过期，点击刷新")
            0 -> {
                val sigUrl = args.getOrNull(2).orEmpty()
                val cookie = runCatching { exchangeCredential(sigUrl) }.getOrDefault("")
                if (cookie.isNotBlank()) {
                    setCredentialCookie(cookie)
                    NeteaseQrCheckResult(803, "QQ 登录成功", cookie)
                } else {
                    NeteaseQrCheckResult(800, "换取凭据失败，可改用 Cookie 导入")
                }
            }
            else -> NeteaseQrCheckResult(801, args.getOrNull(4).orEmpty().ifBlank { "扫码状态: $code" })
        }
    }

    private fun exchangeCredential(checkSigUrl: String): String {
        if (!checkSigUrl.startsWith("https://")) return ""
        val checked = client.newCall(Request.Builder().url(checkSigUrl).build()).execute()
        val graphCookies = checked.headers("Set-Cookie").map { it.substringBefore(';').trim() }
        val pUin = graphCookies.firstOrNull { it.startsWith("p_uin=") }?.substringAfter("=").orEmpty()
        val pSkey = graphCookies.firstOrNull { it.startsWith("p_skey=") }?.substringAfter("=").orEmpty()
        val oauthTok = graphCookies.firstOrNull { it.startsWith("pt_oauth_token=") }?.substringAfter("=").orEmpty()
        checked.close()
        if (pSkey.isBlank()) return ""

        val graphCookieHeader = "p_uin=$pUin; p_skey=$pSkey; pt_oauth_token=$oauthTok"
        val state = UUID.randomUUID().toString().replace("-", "")
        val redirectUri = "https://y.qq.com/portal/wx_redirect.html?login_type=1&surl=${urlEnc("https://y.qq.com/")}"
        val authForm = FormBody.Builder()
            .add("response_type", "code")
            .add("client_id", connectClientId)
            .add("redirect_uri", redirectUri)
            .add("scope", "get_user_info,get_app_friends")
            .add("state", state)
            .add("switch", "")
            .add("from_ptlogin", "1")
            .add("src", "1")
            .add("update_auth", "1")
            .add("openapi", "1010_1030")
            .add("g_tk", hash33(pSkey, 5381).toString())
            .add("auth_time", System.currentTimeMillis().toString())
            .add("ui", UUID.randomUUID().toString())
            .build()
        val authRes = client.newCall(
            Request.Builder()
                .url("https://graph.qq.com/oauth2.0/authorize")
                .header("Cookie", graphCookieHeader)
                .post(authForm)
                .build(),
        ).execute()
        val location = authRes.header("Location").orEmpty()
        authRes.close()
        val authCode = Regex("""[?&]code=([A-F0-9]+)""").find(location)?.groupValues?.get(1).orEmpty()
        if (authCode.isBlank()) return ""

        val exchangeBody = JSONObject()
            .put("comm", JSONObject().put("g_tk", 5381).put("platform", "yqq").put("ct", 24).put("cv", 0))
            .put(
                "req",
                JSONObject()
                    .put("module", "QQConnectLogin.LoginServer")
                    .put("method", "QQLogin")
                    .put("param", JSONObject().put("code", authCode)),
            )
        val loginRes = client.newCall(
            Request.Builder()
                .url(musicuUrl)
                .post(exchangeBody.toString().toRequestBody("application/x-www-form-urlencoded".toMediaType()))
                .build(),
        ).execute()
        val txt = loginRes.body?.string().orEmpty()
        loginRes.close()
        val data = JSONObject(txt).optJSONObject("req")?.optJSONObject("data") ?: return ""
        val mid = data.optLong("musicid", 0L)
        val mkey = data.optString("musickey")
        if (mid <= 0L || mkey.isBlank()) return ""
        val encryptedUin = data.optString("encryptUin")
        return if (encryptedUin.isBlank()) "uin=$mid; qm_keyst=$mkey" else "uin=$mid; qm_keyst=$mkey; euin=$encryptedUin"
    }

    private fun callMusicu(module: String, method: String, param: JSONObject): JSONObject =
        callMusicuRaw(module, method, param).optJSONObject("data") ?: JSONObject()

    /** 取整个 `req_0`（含 code / msg），写操作需要判定成功与否。 */
    private fun callMusicuRaw(
        module: String,
        method: String,
        param: JSONObject,
        androidAuth: Boolean = false,
    ): JSONObject {
        val comm = if (hasCredential() && androidAuth) {
            // 官方 Android 身份：写接口只认这条通道（网页/明文身份会返回 80105）。
            JSONObject()
                .put("ct", 11)
                .put("cv", 14090008)
                .put("v", 14090008)
                .put("chid", "10003505")
                .put("tmeAppID", "qqmusic")
                .put("qq", uin)
                .put("uin", uin)
                .put("authst", musicKey)
                .put("tmeLoginType", 1)
                .put("format", "json")
                .put("inCharset", "utf-8")
                .put("outCharset", "utf-8")
        } else if (hasCredential()) {
            JSONObject()
                .put("ct", 20)
                .put("cv", 1803)
                .put("format", "json")
                .put("uin", uin)
                .put("tmeLoginType", 2)
                .put("authst", musicKey)
        } else {
            JSONObject()
                .put("ct", 11)
                .put("cv", "1003006")
                .put("v", "1003006")
                .put("tmeAppID", "qqmusiclight")
                .put("nettype", "NETWORK_WIFI")
                .put("udid", "0")
                .put("uid", "0")
        }

        val payload = JSONObject()
            .put("comm", comm)
            .put(
                "req_0",
                JSONObject()
                    .put("module", module)
                    .put("method", method)
                    .put("param", param),
            )

        val cookieHeader = if (hasCredential()) {
            // 对标插件 credentialCookieHeader：uin/qqmusic_uin 都是数字 musicid。
            "uin=$uin; qqmusic_uin=$uin; qm_keyst=$musicKey; qqmusic_key=$musicKey"
        } else {
            "tmeLoginType=-1"
        }

        val req = Request.Builder()
            .url(musicuUrl)
            .header("Cookie", cookieHeader)
            .header("Referer", "https://y.qq.com/")
            .header("User-Agent", "okhttp/3.14.9")
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        client.newCall(req).execute().use { res ->
            val raw = res.body?.string().orEmpty()
            if (!raw.trimStart().startsWith("{")) return JSONObject()
            val root = JSONObject(raw)
            return root.optJSONObject("req_0") ?: JSONObject()
        }
    }

    companion object {
        /**
         * 从自建歌单行（tid, dirId）里挑出系统「我喜欢」（dirId=201）的 tid。
         * `v_playlist` 把系统歌单与自建歌单混在同一个列表里，所以要按 dirId 认，不能按名字。
         * 纯逻辑，供单测锁定。
         */
        internal fun pickFavoriteTid(rows: List<Pair<Long, Int>>): Long? =
            rows.firstOrNull { it.first > 0L && it.second == FAV_DIR_ID }?.first

        /** 解析 QQ musicu/fcg 的 `hasmore` / `has_more` 字段（兼容整型 1/0、布尔与字符串）。 */
        internal fun parseHasMore(obj: JSONObject, key: String = "hasmore"): Boolean {
            if (!obj.has(key)) return false
            return when (val v = obj.opt(key)) {
                is Boolean -> v
                is Number -> v.toInt() != 0
                is String -> v == "1" || v.equals("true", ignoreCase = true)
                else -> false
            }
        }

        /** 解析 QQ 收藏专辑（`fcg_get_profile_order_asset.fcg`）与新专辑（`get_new_album_info`）数组。 */
        internal fun parseFavoriteAlbums(arr: JSONArray?): List<MusicAlbum> {
            if (arr == null) return emptyList()
            val out = ArrayList<MusicAlbum>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val mid = obj.optString("albummid")
                    .ifBlank { obj.optString("album_mid") }
                    .ifBlank { obj.optString("albumMid") }
                    .ifBlank { obj.optString("mid") }
                if (mid.isBlank()) continue
                val title = obj.optString("albumname")
                    .ifBlank { obj.optString("album_name") }
                    .ifBlank { obj.optString("albumName") }
                    .ifBlank { obj.optString("name") }
                    .ifBlank { "未命名专辑" }
                val singersArr = obj.optJSONArray("singers") ?: obj.optJSONArray("singer")
                val artist = obj.optString("singername")
                    .ifBlank { obj.optString("singerName") }
                    .ifBlank {
                        if (singersArr != null && singersArr.length() > 0) {
                            (0 until singersArr.length()).mapNotNull {
                                singersArr.optJSONObject(it)?.optString("name")?.takeIf { n -> n.isNotBlank() }
                            }.joinToString(" / ")
                        } else {
                            ""
                        }
                    }
                    .ifBlank { "未知艺术家" }
                val cover = obj.optString("picUrl")
                    .ifBlank { obj.optString("albumPic") }
                    .ifBlank { "https://y.gtimg.cn/music/photo_new/T002R500x500M000$mid.jpg" }
                    .replace("http://", "https://")
                val exCount = obj.optJSONObject("ex")?.optInt("track_nums", 0) ?: 0
                val trackCount = exCount.takeIf { it > 0 }
                    ?: obj.optInt("songnum", obj.optInt("songNum", obj.optInt("trackCount", 0)))
                out += MusicAlbum(
                    id = mid,
                    title = title,
                    artist = artist,
                    coverUrl = cover,
                    platform = MusicPlatform.QQ,
                    trackCount = trackCount,
                )
            }
            return out
        }

        private const val FAV_WRITE_MODULE = "music.musicasset.PlaylistDetailWrite"
        private const val WEB_USER_AGENT =
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

        /** "我喜欢"在 QQ 音乐里是系统歌单 201（202–206 是其它系统歌单）。 */
        internal const val FAV_DIR_ID = 201
        private const val PTLOGIN_HOST = "https://ssl.ptlogin2.qq.com"
        private const val CONNECT_CLIENT_ID = "100497308"
        private const val PTLOGIN_APP_ID = "716027609"
        private const val LOGIN_JUMP = "https://graph.qq.com/oauth2.0/login_jump"

        /**
         * 扫码二维码地址。路径必须是 `/ptqrshow`：带 `/ssl` 前缀的旧写法（2026-12-06 实测）
         * 会被 302 到 https://www.qq.com，既没有 qrsig 也没有图片，表现为「二维码加载不出来」。
         */
        fun ptqrShowUrl(randomT: Double): String =
            "$PTLOGIN_HOST/ptqrshow?appid=$PTLOGIN_APP_ID&e=2&l=M&s=3&d=72&v=4" +
                "&t=$randomT&daid=383&pt_3rd_aid=$CONNECT_CLIENT_ID" +
                "&u1=${urlEnc(LOGIN_JUMP)}"

        /** 扫码轮询地址。路径必须是 `/ptqrlogin`（`/ssl/ptqrlogin` 同样被 302）。 */
        fun ptqrLoginUrl(qrSig: String): String =
            "$PTLOGIN_HOST/ptqrlogin?u1=${urlEnc(LOGIN_JUMP)}" +
                "&from_ui=1&aid=$PTLOGIN_APP_ID&daid=383&pt_3rd_aid=$CONNECT_CLIENT_ID" +
                "&ptqrtoken=${hash33(qrSig, 0)}"

        fun parseMusicuSongs(arr: JSONArray): List<MusicTrack> {
            val out = ArrayList<MusicTrack>(arr.length())
            for (i in 0 until arr.length()) {
                val d = arr.optJSONObject(i) ?: continue
                val mid = d.optString("mid").ifBlank { d.optString("songmid") }
                if (mid.isBlank()) continue
                val title = d.optString("title").ifBlank { d.optString("name") }.ifBlank { d.optString("songname") }
                val singersArr = d.optJSONArray("singer")
                val artist = if (singersArr != null && singersArr.length() > 0) {
                    (0 until singersArr.length()).mapNotNull {
                        singersArr.optJSONObject(it)?.optString("name")?.takeIf { n -> n.isNotBlank() }
                    }.joinToString(" / ")
                } else {
                    d.optString("singerName").ifBlank { "QQ 音乐" }
                }
                val singerMid = singersArr?.optJSONObject(0)?.optString("mid").orEmpty()
                    .ifBlank { singersArr?.optJSONObject(0)?.optString("id").orEmpty() }
                val albumObj = d.optJSONObject("album")
                val albumName = albumObj?.optString("name").orEmpty().ifBlank { d.optString("albumname") }
                val albumMid = albumObj?.optString("mid").orEmpty().ifBlank { d.optString("albummid") }
                val mediaMid = d.optJSONObject("file")?.optString("media_mid").orEmpty()
                    .ifBlank { d.optString("media_mid") }
                    .ifBlank { mid }
                val cover = d.optString("albumPicUrl").ifBlank {
                    if (albumMid.isNotBlank()) "https://y.gtimg.cn/music/photo_new/T002R500x500M000$albumMid.jpg" else ""
                }.replace("http://", "https://")
                val durationMs = d.optLong("interval", d.optLong("duration", 0L)) * 1000L

                out += MusicTrack(
                    id = mid,
                    title = title.ifBlank { "未命名曲目" },
                    artist = artist.ifBlank { "QQ 音乐" },
                    album = albumName,
                    albumId = albumMid,
                    coverUrl = cover,
                    durationMs = durationMs,
                    platform = MusicPlatform.QQ,
                    mediaMid = mediaMid,
                    artistId = singerMid,
                    platformSongId = (
                        d.optLong("id", 0L).takeIf { it > 0L }
                            ?: d.optLong("songId", 0L).takeIf { it > 0L }
                            ?: (d.optJSONObject("file")?.optLong("id", 0L) ?: 0L).takeIf { it > 0L }
                        )?.toString().orEmpty(),
                )
            }
            return out
        }

        /**
         * 解析桌面端检索返回的专辑数组。
         */
        fun parseDesktopAlbums(arr: JSONArray?): List<MusicAlbum> {
            if (arr == null) return emptyList()
            val out = ArrayList<MusicAlbum>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("albumMid").ifBlank { obj.optString("mid") }.ifBlank { obj.optString("albumid") }
                if (id.isBlank()) continue
                val artist = obj.optString("singerName")
                    .ifBlank { obj.optJSONArray("singer")?.optJSONObject(0)?.optString("name").orEmpty() }
                    .ifBlank { obj.optString("artistName") }
                val cover = obj.optString("picUrl")
                    .ifBlank { obj.optString("albumPic") }
                    .ifBlank { obj.optString("pic") }
                    .replace("http://", "https://")
                out += MusicAlbum(
                    id = id,
                    title = obj.optString("albumName").ifBlank { obj.optString("name") }.ifBlank { "未命名专辑" },
                    artist = artist.ifBlank { "未知艺术家" },
                    coverUrl = cover,
                    platform = MusicPlatform.QQ,
                    trackCount = obj.optInt("songNum", obj.optInt("songnum", 0)),
                )
            }
            return out
        }

        /**
         * 解析桌面端检索返回的歌手数组。
         */
        fun parseDesktopArtists(arr: JSONArray?): List<MusicArtist> {
            if (arr == null) return emptyList()
            val out = ArrayList<MusicArtist>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("singerMid").ifBlank { obj.optString("mid") }.ifBlank { obj.optString("singerid") }
                if (id.isBlank()) continue
                val cover = obj.optString("picUrl")
                    .ifBlank { obj.optString("singerPic") }
                    .ifBlank { obj.optString("pic") }
                    .replace("http://", "https://")
                out += MusicArtist(
                    id = id,
                    name = obj.optString("singerName").ifBlank { obj.optString("name") }.ifBlank { "未知歌手" },
                    coverUrl = cover,
                    platform = MusicPlatform.QQ,
                    songCount = obj.optInt("songNum", obj.optInt("songnum", 0)),
                    albumCount = obj.optInt("albumNum", obj.optInt("albumnum", 0)),
                )
            }
            return out
        }

        /**
         * 解析桌面端检索返回的歌单数组。
         */
        fun parseDesktopPlaylists(arr: JSONArray?): List<MusicPlaylistSummary> {
            if (arr == null) return emptyList()
            val out = ArrayList<MusicPlaylistSummary>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("dissid").ifBlank { obj.optString("disstid") }.ifBlank { obj.optString("id") }
                if (id.isBlank()) continue
                val cover = obj.optString("pic")
                    .ifBlank { obj.optString("picUrl") }
                    .ifBlank { obj.optString("imgurl") }
                    .ifBlank { obj.optString("logo") }
                    .replace("http://", "https://")
                val creatorObj = obj.optJSONObject("creator")
                val creator = obj.optString("creator_name")
                    .ifBlank { obj.optString("nickname") }
                    .ifBlank { creatorObj?.optString("name").orEmpty() }
                    .ifBlank { creatorObj?.optString("nick").orEmpty() }
                    .ifBlank { "QQ 音乐" }
                out += MusicPlaylistSummary(
                    id = id,
                    title = obj.optString("dissname").ifBlank { obj.optString("name") }.ifBlank { "未命名歌单" },
                    creator = creator,
                    coverUrl = cover,
                    // 桌面端检索返回的是 song_count；旧字段保留兜底。
                    trackCount = obj.optInt("song_count", obj.optInt("song_num", obj.optInt("songnum", 0))),
                    platform = MusicPlatform.QQ,
                )
            }
            return out
        }

        fun hash33(value: String, initial: Int): Int {
            var res = initial.toLong()
            for (ch in value) {
                res += (res shl 5) + ch.code.toLong()
            }
            return (res and 0x7FFFFFFFL).toInt()
        }

        private fun parseCookieString(raw: String): Map<String, String> {
            val map = linkedMapOf<String, String>()
            raw.split(';').forEach { part ->
                val idx = part.indexOf('=')
                if (idx > 0) {
                    map[part.substring(0, idx).trim()] = part.substring(idx + 1).trim()
                }
            }
            return map
        }

        private fun urlEnc(s: String): String = URLEncoder.encode(s, "UTF-8")
    }
}
