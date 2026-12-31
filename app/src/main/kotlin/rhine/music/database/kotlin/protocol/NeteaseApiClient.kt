package rhine.music.database.kotlin.protocol

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import android.util.Log
import android.graphics.Bitmap
import android.graphics.Color
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.UUID
import kotlin.random.Random
import java.util.concurrent.TimeUnit

/**
 * 纯 Kotlin 网易云音乐协议客户端（取代 libnode.so + @neteasecloudmusicapienhanced/api）。
 * 复用经过字节级校验的 NeteaseCrypto（WEAPI / EAPI），实现登录鉴权、曲库拉取、搜索、音源与歌词解析。
 */
class NeteaseApiClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build(),
) : MusicSource, LikeCapable {
    override val platform: MusicPlatform = MusicPlatform.NETEASE

    private val webOrigin = "https://music.163.com"
    private val eapiOrigin = "https://interface.music.163.com"
    private val webUa =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    private val deviceId = UUID.randomUUID().toString().replace("-", "").uppercase()

    private val cookieJar = linkedMapOf<String, String>()

    @Synchronized
    fun setCookieString(rawCookie: String) {
        cookieJar.clear()
        mergeCookieStringLocked(rawCookie)
    }

    @Synchronized
    fun getCookieString(): String {
        return cookieJar.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    @Synchronized
    fun hasLoginCookie(): Boolean = !cookieJar["MUSIC_U"].isNullOrBlank()

    @Synchronized
    private fun mergeCookieStringLocked(raw: String) {
        if (raw.isBlank()) return
        raw.split(';').forEach { part ->
            val trimmed = part.trim()
            val eq = trimmed.indexOf('=')
            if (eq > 0) {
                val k = trimmed.substring(0, eq).trim()
                val v = trimmed.substring(eq + 1).trim()
                val upper = k.uppercase()
                if (upper !in IGNORE_COOKIE_ATTRS && k.isNotEmpty() && v.isNotEmpty()) {
                    cookieJar[k] = v
                }
            }
        }
    }

    @Synchronized
    private fun buildCookieHeaderLocked(extraOs: String = "pc"): String {
        val merged = LinkedHashMap<String, String>()
        merged["os"] = extraOs
        merged["appver"] = if (extraOs == "pc") "3.1.17.204416" else "9.1.65"
        merged["osver"] = if (extraOs == "pc") "Microsoft-Windows-10-Professional-build-19045-64bit" else "14"
        merged["channel"] = "netease"
        merged["__remember_me"] = "true"
        merged["deviceId"] = deviceId
        merged.putAll(cookieJar)
        return merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    suspend fun fetchAccount(): NeteaseAccount? = withContext(Dispatchers.IO) {
        if (!hasLoginCookie()) return@withContext null
        val resp = runCatching { weapiPost("/api/nuser/account/get", JSONObject()) }.getOrNull() ?: return@withContext null
        if (resp.optInt("code", -1) != 200) return@withContext null
        val profile = resp.optJSONObject("profile")
        val account = resp.optJSONObject("account")
        val uid = profile?.optLong("userId", 0L)?.takeIf { it > 0L }
            ?: account?.optLong("id", 0L)?.takeIf { it > 0L }
            ?: return@withContext null
        val nickname = profile?.optString("nickname").orEmpty().ifBlank { "云音乐用户 $uid" }
        val avatar = profile?.optString("avatarUrl").orEmpty()
        NeteaseAccount(uid = uid, nickname = nickname, avatarUrl = avatar)
    }

    /** 手机号 + 密码登录（weapi `/api/login/cellphone`，密码按 md5 十六进制提交）。 */
    suspend fun loginWithPassword(phone: String, password: String): PlatformLoginResult = withContext(Dispatchers.IO) {
        val mobile = normalizePhone(phone)
            ?: return@withContext PlatformLoginResult(false, "请输入 11 位手机号（纯数字，可带 +86）")
        val payload = JSONObject()
            .put("type", "1")
            .put("https", "true")
            .put("phone", mobile)
            .put("countrycode", "86")
            .put("password", loginMd5Hex(password))
            .put("remember", "true")
            .put("secureCaptcha", "")
        loginByCellphone(payload, "密码登录", sms = false)
    }

    /** 发送登录短信验证码（weapi `/api/sms/captcha/sent`）。 */
    suspend fun sendLoginSms(phone: String): PlatformLoginResult = withContext(Dispatchers.IO) {
        val mobile = normalizePhone(phone)
            ?: return@withContext PlatformLoginResult(false, "请输入 11 位手机号（纯数字，可带 +86）")
        val resp = runCatching { weapiPost("/api/sms/captcha/sent", neteaseSmsSendPayload(mobile)) }
            .getOrNull() ?: return@withContext PlatformLoginResult(false, "网络请求失败，请检查网络")
        val code = resp.optInt("code", -1)
        if (code == 200) {
            PlatformLoginResult(true, "验证码已发送，请查看手机短信")
        } else {
            PlatformLoginResult(false, neteaseSmsSendErrorMessage(code, neteaseServerMessage(resp)))
        }
    }

    /** 手机号 + 短信验证码登录。 */
    suspend fun loginWithSms(phone: String, code: String): PlatformLoginResult = withContext(Dispatchers.IO) {
        val mobile = normalizePhone(phone)
            ?: return@withContext PlatformLoginResult(false, "请输入 11 位手机号（纯数字，可带 +86）")
        val payload = JSONObject()
            .put("type", "1")
            .put("https", "true")
            .put("phone", mobile)
            .put("countrycode", "86")
            .put("captcha", code.trim())
            .put("remember", "true")
            .put("secureCaptcha", "")
        loginByCellphone(payload, "验证码登录", sms = true)
    }

    /** 手机号登录统一出口：成功时 weapi 已把 Set-Cookie 合并进 cookieJar。 */
    private fun loginByCellphone(payload: JSONObject, label: String, sms: Boolean): PlatformLoginResult {
        // 手机号登录走 PC 登录专用端点（对标插件 login_cellphone → `/api/w/login/cellphone`）。
        val resp = runCatching { weapiPost("/api/w/login/cellphone", payload) }.getOrNull()
            ?: return PlatformLoginResult(false, "网络请求失败，请检查网络")
        val code = resp.optInt("code", -1)
        if (code != 200 || !hasLoginCookie()) {
            return PlatformLoginResult(false, neteaseLoginErrorMessage(code, neteaseServerMessage(resp), sms))
        }
        return PlatformLoginResult(true, "${label}成功", getCookieString())
    }

    suspend fun createQrLogin(): NeteaseQrSession = withContext(Dispatchers.IO) {
        val resp = weapiPost("/api/login/qrcode/unikey", JSONObject().put("type", 3))
        val unikey = resp.optString("unikey")
        require(unikey.isNotEmpty()) { "获取扫码 unikey 失败 (code=${resp.optInt("code")})" }
        NeteaseQrSession(
            unikey = unikey,
            qrUrl = "https://music.163.com/login?codekey=$unikey",
        )
    }

    suspend fun checkQrStatus(unikey: String): NeteaseQrCheckResult = withContext(Dispatchers.IO) {
        val payload = JSONObject().put("key", unikey).put("type", 3)
        val (json, capturedCookies) = weapiPostWithCookies("/api/login/qrcode/client/login", payload)
        val code = json.optInt("code", -1)
        val msg = json.optString("message", "")
        val fullCookie = if (code == 803) {
            synchronized(this@NeteaseApiClient) {
                capturedCookies.forEach { mergeCookieStringLocked(it) }
                getCookieString()
            }
        } else {
            ""
        }
        NeteaseQrCheckResult(code = code, message = msg, cookie = fullCookie)
    }

    fun renderQrBitmap(qrUrl: String, sizePx: Int = 480): Bitmap {
        val hints = mapOf(
            EncodeHintType.MARGIN to 1,
            EncodeHintType.CHARACTER_SET to "UTF-8",
        )
        val matrix = QRCodeWriter().encode(qrUrl, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val pixels = IntArray(sizePx * sizePx)
        for (y in 0 until sizePx) {
            val rowOffset = y * sizePx
            for (x in 0 until sizePx) {
                pixels[rowOffset + x] = if (matrix[x, y]) Color.BLACK else Color.WHITE
            }
        }
        return Bitmap.createBitmap(pixels, sizePx, sizePx, Bitmap.Config.ARGB_8888)
    }

    /**
     * 拉取每日推荐歌曲；未登录时优雅降级为新歌速递 / 官方热歌榜。
     */
    suspend fun fetchDailySongs(): List<MusicTrack> = withContext(Dispatchers.IO) {
        if (hasLoginCookie()) {
            val recResp = runCatching {
                weapiPost("/api/v3/discovery/recommend/songs", JSONObject())
            }.getOrNull()
            val dailyArr = recResp?.optJSONObject("data")?.optJSONArray("dailySongs")
            if (dailyArr != null && dailyArr.length() > 0) {
                return@withContext parseSongArray(dailyArr)
            }
        }

        val newsongResp = runCatching {
            weapiPost("/api/personalized/newsong", JSONObject().put("limit", 30).put("type", "recommend"))
        }.getOrNull()
        val newsongArr = newsongResp?.optJSONArray("result")
        if (newsongArr != null && newsongArr.length() > 0) {
            val tracks = parsePersonalizedNewSongs(newsongArr)
            if (tracks.isNotEmpty()) return@withContext tracks
        }

        // 保底降级：网易云热歌榜 (3778678)
        fetchPlaylistTracks("3778678").take(30)
    }

    /**
     * 拉取推荐/雷达歌单（发现页 & 资料库第 3 栏使用）。
     */
    suspend fun fetchPersonalizedPlaylists(limit: Int = 20): List<MusicPlaylistSummary> = withContext(Dispatchers.IO) {
        val resp = weapiPost(
            "/api/personalized/playlist",
            JSONObject().put("limit", limit).put("total", true).put("n", 1000),
        )
        val arr = resp.optJSONArray("result") ?: return@withContext emptyList()
        val out = ArrayList<MusicPlaylistSummary>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            out += MusicPlaylistSummary(
                id = item.optLong("id").toString(),
                title = item.optString("name"),
                creator = "精选推荐 · 播放 ${(item.optLong("playCount") / 10000L).coerceAtLeast(1)}万",
                coverUrl = item.optString("picUrl"),
                trackCount = item.optInt("trackCount", 0),
                platform = MusicPlatform.NETEASE,
            )
        }
        out
    }

    /**
     * 账号歌单：自建与收藏混在同一个接口里，用 [subscribed] 区分（null = 不过滤）。
     * 按 offset 分页取全，避免长账号歌单列表被截断。
     */
    suspend fun fetchUserPlaylists(
        uid: Long,
        limit: Int = 200,
        subscribed: Boolean? = null,
    ): List<MusicPlaylistSummary> = withContext(Dispatchers.IO) {
        if (uid <= 0L) return@withContext emptyList()
        val pageSize = limit.coerceIn(1, 200)
        val out = LinkedHashMap<String, MusicPlaylistSummary>()
        val seenRawIds = HashSet<Long>()
        var offset = 0
        for (page in 0 until 50) {
            val resp = weapiPost(
                "/api/user/playlist",
                JSONObject().put("uid", uid).put("limit", pageSize).put("offset", offset).put("includeVideo", false),
            )
            val arr = resp.optJSONArray("playlist") ?: break
            if (arr.length() == 0) break
            val seenBefore = seenRawIds.size
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val id = item.optLong("id", 0L)
                if (id <= 0L) continue
                seenRawIds.add(id)
                val isSub = item.optBoolean("subscribed", false)
                if (subscribed != null && isSub != subscribed) continue
                val creatorName = item.optJSONObject("creator")?.optString("nickname").orEmpty()
                val specialType = item.optInt("specialType", 0)
                val key = id.toString()
                out[key] = MusicPlaylistSummary(
                    id = key,
                    title = item.optString("name"),
                    creator = creatorName,
                    coverUrl = normalizeCoverUrl(item.optString("coverImgUrl")),
                    trackCount = item.optInt("trackCount", 0),
                    platform = MusicPlatform.NETEASE,
                    subscribed = isSub,
                    special = specialType != 0,
                    // 收藏来的歌单服务端只读，增删曲目一律失败。
                    accountPlaylist = !isSub,
                )
            }
            offset += arr.length()
            if (!shouldContinuePlaylistPagination(resp.optBoolean("more", false), seenRawIds.size, seenBefore)) break
        }
        out.values.toList()
    }

    /**
     * 拉取用户收藏的专辑（`/api/album/sublist`，分页取全）。
     */
    suspend fun fetchSubscribedAlbums(pageSize: Int = 100): List<MusicAlbum> = withContext(Dispatchers.IO) {
        if (!hasLoginCookie()) return@withContext emptyList()
        val limit = pageSize.coerceIn(1, 100)
        val out = LinkedHashMap<String, MusicAlbum>()
        var offset = 0
        for (page in 0 until 50) {
            val resp = runCatching {
                weapiPost(
                    "/api/album/sublist",
                    JSONObject().put("limit", limit).put("offset", offset).put("total", true),
                )
            }.getOrNull() ?: break
            val (albums, hasMore) = parseSubscribedAlbumsPage(resp)
            if (albums.isEmpty()) break
            val before = out.size
            albums.forEach { out[it.id] = it }
            offset += albums.size
            if (!hasMore || out.size == before) break
        }
        out.values.toList()
    }

    suspend fun fetchNewAlbumTracks(): List<MusicTrack> = withContext(Dispatchers.IO) {
        val resp = runCatching { weapiPost("/api/discovery/newAlbum", JSONObject()) }.getOrNull()
            ?: return@withContext emptyList()
        val firstAlbumId = resp.optJSONArray("albums")?.optJSONObject(0)?.optLong("id", 0L) ?: 0L
        if (firstAlbumId <= 0L) return@withContext emptyList()
        val albumResp = runCatching { weapiPost("/api/v1/album/$firstAlbumId", JSONObject()) }.getOrNull()
            ?: return@withContext emptyList()
        val songs = albumResp.optJSONArray("songs") ?: return@withContext emptyList()
        parseSongArray(songs).take(30)
    }

    /**
     * 拉取用户「我喜欢的音乐」的全部歌曲 id（不做 40 条截断）。
     */
    suspend fun fetchLikedSongIds(uid: Long): List<String> = withContext(Dispatchers.IO) {
        if (uid <= 0L) return@withContext emptyList()
        val resp = runCatching { weapiPost("/api/song/like/get", JSONObject().put("uid", uid)) }.getOrNull()
            ?: return@withContext emptyList()
        val ids = resp.optJSONArray("ids") ?: return@withContext emptyList()
        val out = ArrayList<String>(ids.length())
        for (i in 0 until ids.length()) {
            val raw = ids.opt(i)
            val text = when (raw) {
                is Number -> raw.toLong().toString()
                else -> raw?.toString()?.trim().orEmpty()
            }
            if (text.isNotEmpty()) out += text
        }
        out
    }

    /**
     * 拉取用户「我喜欢的音乐」（分页，page 从 1 开始）。
     */
    suspend fun fetchLikedSongs(uid: Long, page: Int = 1, pageSize: Int = 50): List<MusicTrack> =
        withContext(Dispatchers.IO) {
            val allIds = fetchLikedSongIds(uid)
            if (allIds.isEmpty()) return@withContext emptyList()
            val offset = (page - 1).coerceAtLeast(0) * pageSize
            val slice = allIds.drop(offset).take(pageSize)
            if (slice.isEmpty()) return@withContext emptyList()
            val out = ArrayList<MusicTrack>(slice.size)
            slice.chunked(400).forEach { chunk ->
                out += runCatching { fetchSongDetails(chunk) }.getOrDefault(emptyList())
            }
            out
        }

    /**
     * 拉取用户「我喜欢的音乐」全部曲目（不设 50 首截断，按 400 条分批补齐）。
     */
    suspend fun fetchAllLikedSongs(uid: Long): List<MusicTrack> = withContext(Dispatchers.IO) {
        val allIds = fetchLikedSongIds(uid)
        if (allIds.isEmpty()) return@withContext emptyList()
        val fetchedById = HashMap<String, MusicTrack>(allIds.size)
        allIds.chunked(400).forEach { chunk ->
            runCatching { fetchSongDetails(chunk) }
                .onSuccess { list -> list.forEach { fetchedById[it.id] = it } }
                .onFailure { Log.w("RhineNetease", "fetchAllLikedSongs chunk failed: ${it.message}") }
        }
        allIds.mapNotNull { fetchedById[it] }
    }

    override suspend fun fetchPlaylistTracks(playlistId: String): List<MusicTrack> = withContext(Dispatchers.IO) {
        val resp = weapiPost(
            "/api/v6/playlist/detail",
            // 插件用 n=100000 一次拿全量曲目；服务端仍可能只回前 500 条到 tracks，完整 id 在 trackIds。
            JSONObject().put("id", playlistId).put("n", 100000).put("s", 8),
        )
        val playlist = resp.optJSONObject("playlist") ?: return@withContext emptyList()
        val directTracks = playlist.optJSONArray("tracks")?.let { parseSongArray(it) }.orEmpty()
        val trackIds = playlist.optJSONArray("trackIds")
        val (allIds, missingIds) = collectMissingTrackIds(directTracks, trackIds)
        if (allIds.isEmpty()) return@withContext directTracks
        val directById = LinkedHashMap<String, MusicTrack>(directTracks.size)
        directTracks.forEach { directById[it.id] = it }
        if (missingIds.isEmpty()) {
            val ordered = allIds.mapNotNull { directById[it] }
            val extra = directTracks.filterNot { it.id in allIds.toHashSet() }
            return@withContext ordered + extra
        }
        val fetchedById = HashMap<String, MusicTrack>(missingIds.size)
        missingIds.chunked(400).forEach { chunk ->
            runCatching { fetchSongDetails(chunk) }
                .onSuccess { list -> list.forEach { fetchedById[it.id] = it } }
                .onFailure { Log.w("RhineNetease", "fetchPlaylistTracks chunk failed for $playlistId: ${it.message}") }
        }
        val allIdSet = allIds.toHashSet()
        val ordered = allIds.mapNotNull { directById[it] ?: fetchedById[it] }
        val extra = directTracks.filterNot { it.id in allIdSet }
        ordered + extra
    }

    suspend fun fetchSongDetails(ids: List<String>): List<MusicTrack> = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext emptyList()
        val cArray = ids.joinToString(prefix = "[", postfix = "]") { """{"id":$it}""" }
        val resp = weapiPost("/api/v3/song/detail", JSONObject().put("c", cArray))
        val songs = resp.optJSONArray("songs") ?: return@withContext emptyList()
        parseSongArray(songs)
    }

    /**
     * 单曲搜索（兼容旧接口，内部走 [search]）。
     */
    suspend fun searchSongs(keywords: String, limit: Int = 35): List<MusicTrack> =
        search(keywords, SearchType.SONG, 1, limit).tracks

    /**
     * 多类型分页搜索：单曲(1) / 专辑(10) / 歌手(100) / 歌单(1000)。
     * 依次尝试 cloudsearch/pc 与 search/get，失败时返回空结果而不抛异常。
     */
    override suspend fun search(
        query: String,
        type: SearchType,
        page: Int,
        pageSize: Int,
    ): SearchResult = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isEmpty()) return@withContext SearchResult(type = type, page = page, pageSize = pageSize)
        val offset = (page - 1).coerceAtLeast(0) * pageSize
        val neteaseType = when (type) {
            SearchType.SONG -> 1
            SearchType.ALBUM -> 10
            SearchType.ARTIST -> 100
            SearchType.PLAYLIST -> 1000
        }
        val payload = JSONObject()
            .put("s", q)
            .put("type", neteaseType)
            .put("limit", pageSize)
            .put("offset", offset)
            .put("total", true)

        val calls = listOf<(JSONObject) -> JSONObject>(
            { body -> eapiPost("/api/cloudsearch/pc", body) },
            { body -> weapiPost("/api/cloudsearch/pc", body) },
            { body -> weapiPost("/api/search/get", body) },
        )
        val result = calls.firstNotNullOfOrNull { call ->
            runCatching { call(payload) }.getOrNull()?.optJSONObject("result")
        } ?: return@withContext SearchResult(type = type, page = page, pageSize = pageSize)

        val tracks = result.optJSONArray("songs")?.let { parseSongArray(it) }.orEmpty()
        val albums = result.optJSONArray("albums")?.let { parseAlbumArray(it) }.orEmpty()
        val artists = result.optJSONArray("artists")?.let { parseArtistArray(it) }.orEmpty()
        val playlists = result.optJSONArray("playlists")?.let { parsePlaylistArray(it) }.orEmpty()
        val total = when (type) {
            SearchType.SONG -> result.optInt("songCount", 0)
            SearchType.ALBUM -> result.optInt("albumCount", 0)
            SearchType.ARTIST -> result.optInt("artistCount", 0)
            SearchType.PLAYLIST -> result.optInt("playlistCount", 0)
        }
        SearchResult(
            type = type,
            tracks = tracks,
            albums = albums,
            artists = artists,
            playlists = playlists,
            page = page,
            pageSize = pageSize,
            total = total,
        )
    }

    /**
     * 歌手的歌曲列表（分页）；/api/artist/songs 无数据时回退 /api/v1/artist/{id} 的 hotSongs。
     */
    override suspend fun fetchArtistSongs(
        artistId: String,
        page: Int,
        pageSize: Int,
    ): SearchResult = withContext(Dispatchers.IO) {
        val id = artistId.trim()
        if (id.isEmpty()) return@withContext SearchResult(type = SearchType.SONG, page = page, pageSize = pageSize)
        val offset = (page - 1).coerceAtLeast(0) * pageSize
        val payload = JSONObject()
            .put("id", id)
            .put("limit", pageSize)
            .put("offset", offset)
            .put("order", "hot")
        val resp = runCatching { weapiPost("/api/artist/songs", payload) }.getOrNull()
        val songs = resp?.optJSONArray("songs")?.let { parseSongArray(it) }.orEmpty()
        if (songs.isNotEmpty()) {
            return@withContext SearchResult(
                type = SearchType.SONG,
                tracks = songs,
                page = page,
                pageSize = pageSize,
                total = resp?.optInt("total", 0) ?: 0,
            )
        }
        val fallback = runCatching { weapiPost("/api/v1/artist/$id", JSONObject()) }.getOrNull()
        val hot = fallback?.optJSONArray("hotSongs")?.let { parseSongArray(it) }.orEmpty()
        val total = fallback?.optJSONObject("artist")?.optInt("musicSize", 0) ?: 0
        SearchResult(
            type = SearchType.SONG,
            tracks = hot.take(pageSize),
            page = page,
            pageSize = pageSize,
            total = total,
        )
    }

    /**
     * 歌手的专辑列表（分页）。
     */
    override suspend fun fetchArtistAlbums(
        artistId: String,
        page: Int,
        pageSize: Int,
    ): SearchResult = withContext(Dispatchers.IO) {
        val id = artistId.trim()
        if (id.isEmpty()) return@withContext SearchResult(type = SearchType.ALBUM, page = page, pageSize = pageSize)
        val offset = (page - 1).coerceAtLeast(0) * pageSize
        val payload = JSONObject()
            .put("id", id)
            .put("limit", pageSize)
            .put("offset", offset)
        val resp = runCatching { weapiPost("/api/artist/albums/$id", payload) }.getOrNull()
        val albums = resp?.optJSONArray("hotAlbums")?.let { parseAlbumArray(it) }.orEmpty()
        val total = resp?.optJSONObject("artist")?.optInt("albumSize", 0) ?: albums.size
        SearchResult(
            type = SearchType.ALBUM,
            albums = albums,
            page = page,
            pageSize = pageSize,
            total = total,
        )
    }

    /**
     * 专辑内的曲目列表。
     */
    override suspend fun fetchAlbumTracks(albumId: String): List<MusicTrack> = withContext(Dispatchers.IO) {
        val id = albumId.trim()
        if (id.isEmpty()) return@withContext emptyList()
        val resp = runCatching { weapiPost("/api/v1/album/$id", JSONObject()) }.getOrNull()
            ?: return@withContext emptyList()
        resp.optJSONArray("songs")?.let { parseSongArray(it) }.orEmpty()
    }

    /**
     * 最新专辑列表（/api/top/album 不可用时回退 /api/discovery/newAlbum）。
     */
    suspend fun fetchNewAlbums(page: Int = 1, pageSize: Int = 30): List<MusicAlbum> = withContext(Dispatchers.IO) {
        val offset = (page - 1).coerceAtLeast(0) * pageSize
        val payload = JSONObject().put("offset", offset).put("limit", pageSize)
        val topResp = runCatching { weapiPost("/api/top/album", payload) }.getOrNull()
        val topAlbums = topResp?.optJSONArray("albums")?.let { parseAlbumArray(it) }.orEmpty()
        if (topAlbums.isNotEmpty()) return@withContext topAlbums
        val fallback = runCatching { weapiPost("/api/discovery/newAlbum", JSONObject()) }.getOrNull()
        fallback?.optJSONArray("albums")?.let { parseAlbumArray(it) }.orEmpty().drop(offset).take(pageSize)
    }

    /**
     * 分类歌单列表（分类名缺省为「全部」）。
     */
    suspend fun fetchCategoryPlaylists(
        category: String = "全部",
        page: Int = 1,
        pageSize: Int = 30,
    ): List<MusicPlaylistSummary> = withContext(Dispatchers.IO) {
        val offset = (page - 1).coerceAtLeast(0) * pageSize
        val payload = JSONObject()
            .put("cat", category.ifBlank { "全部" })
            .put("order", "hot")
            .put("limit", pageSize)
            .put("offset", offset)
        val resp = runCatching { weapiPost("/api/playlist/list", payload) }.getOrNull()
            ?: return@withContext emptyList()
        resp.optJSONArray("playlists")?.let { parsePlaylistArray(it) }.orEmpty()
    }

    /**
     * 歌单分类名列表（发现页「分类歌单」选择器使用）。
     */
    suspend fun fetchPlaylistCategories(): List<String> = withContext(Dispatchers.IO) {
        val resp = runCatching { weapiPost("/api/playlist/catalogue", JSONObject()) }.getOrNull()
            ?: return@withContext emptyList()
        val sub = resp.optJSONArray("sub") ?: return@withContext emptyList()
        val out = LinkedHashSet<String>()
        for (i in 0 until sub.length()) {
            val name = sub.optJSONObject(i)?.optString("name").orEmpty().trim()
            if (name.isNotEmpty()) out += name
        }
        out.toList()
    }

    /**
     * 排行榜歌单列表。
     */
    suspend fun fetchToplists(): List<MusicPlaylistSummary> = withContext(Dispatchers.IO) {
        val resp = runCatching { weapiPost("/api/toplist/detail", JSONObject()) }.getOrNull()
            ?: return@withContext emptyList()
        resp.optJSONArray("list")?.let { parsePlaylistArray(it) }.orEmpty().map { it.copy(isChart = true) }
    }

    /**
     * 歌曲评论：优先 /api/comment/resource/comments/get，回退 /api/v1/resource/comments/R_SO_4_{id}。
     */
    override suspend fun fetchComments(
        songId: String,
        hot: Boolean,
        page: Int,
        pageSize: Int,
    ): List<MusicComment> = withContext(Dispatchers.IO) {
        val id = songId.trim()
        if (id.isEmpty()) return@withContext emptyList()
        val offset = (page - 1).coerceAtLeast(0) * pageSize
        val payload = JSONObject()
            .put("resourceId", id)
            .put("resourceType", 0)
            .put("limit", pageSize)
            .put("offset", offset)
            .put("sortType", if (hot) 2 else 3)
        val direct = runCatching { weapiPost("/api/comment/resource/comments/get", payload) }.getOrNull()
        val directComments = direct?.optJSONArray("comments")?.let { parseCommentArray(it, hot) }.orEmpty()
        if (directComments.isNotEmpty()) return@withContext directComments

        val fallbackPayload = JSONObject().put("limit", pageSize).put("offset", offset)
        val fallback = runCatching {
            weapiPost("/api/v1/resource/comments/R_SO_4_$id", fallbackPayload)
        }.getOrNull() ?: return@withContext emptyList()
        val primary = if (hot) fallback.optJSONArray("hotComments") else fallback.optJSONArray("comments")
        val comments = primary?.let { parseCommentArray(it, hot) }.orEmpty()
        if (comments.isNotEmpty()) comments
        else fallback.optJSONArray("comments")?.let { parseCommentArray(it, hot) }.orEmpty()
    }

    // ---------------- 收藏 / 歌单写操作 ----------------

    /**
     * 红心收藏 / 取消收藏歌曲。
     *
     * 对标插件 like → weapi `/api/radio/like`，参数为
     * `alg=itembased` / `trackId` / `like` / `time=3`（`/api/like` 已下线返回 404）。
     */
    override suspend fun setSongLiked(track: MusicTrack, liked: Boolean): Result<Unit> =
        setSongLiked(track.id, liked)

    suspend fun setSongLiked(songId: String, liked: Boolean): Result<Unit> = withContext(Dispatchers.IO) {
        val id = songId.trim()
        if (id.isEmpty()) return@withContext Result.failure(IllegalArgumentException("缺少歌曲 ID"))
        runMutation(
            { weapiPost(LIKE_ENDPOINT, likeRequestPayload(id, liked)) },
        ) { }
    }

    /** 收藏 / 取消收藏歌单（订阅与退订是两个端点，对标插件 playlist_subscribe）。 */
    suspend fun setPlaylistSubscribed(playlistId: String, subscribed: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            runMutation(
                {
                    weapiPost(
                        if (subscribed) "/api/playlist/subscribe" else "/api/playlist/unsubscribe",
                        JSONObject().put("id", playlistId),
                    )
                },
            ) { }
        }

    /** 收藏 / 取消收藏专辑（对标插件 album_sub → `/api/album/{sub|unsub}`）。 */
    suspend fun setAlbumSubscribed(albumId: String, subscribed: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            runMutation(
                {
                    weapiPost(
                        if (subscribed) "/api/album/sub" else "/api/album/unsub",
                        JSONObject().put("id", albumId),
                    )
                },
            ) { }
        }

    /** 关注 / 取关歌手（对标插件 artist_sub → `/api/artist/{sub|unsub}`）。 */
    suspend fun setArtistSubscribed(artistId: String, subscribed: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            runMutation(
                {
                    weapiPost(
                        if (subscribed) "/api/artist/sub" else "/api/artist/unsub",
                        JSONObject()
                            .put("artistId", artistId)
                            .put("artistIds", "[$artistId]"),
                    )
                },
            ) { }
        }

    private val LISTEN_PC_OSVER = "Microsoft-Windows-10-Professional-build-19045-64bit"

    /** clientlog 要求的桌面客户端签名（取自上游 util/config.json 的 APP_CONF.clientSign）。 */
    private val LISTEN_CLIENT_SIGN =
        "18:C0:4D:B9:8F:FE@@@453832335F384641365F424635335F303030315F303031425F343434415F343643365F333638332" +
            "@@@@@@6ff673ef74955b38bce2fa8562d95c976ed4758b1227c4e9ee345987cee17bc9"

    /** 听歌明细日志的歌曲与来源信息（对标 ncbl.buildPlv / buildPld 的入参）。 */
    data class ListenSong(val id: String, val timeSec: Int, val bitrate: Int, val level: String)
    data class ListenSource(val id: String, val name: String, val type: String)

    private fun listenCookie(key: String, fallback: String = ""): String =
        synchronized(this) { cookieJar[key] }.orEmpty().ifBlank { fallback }

    /**
     * PC 端设备身份：进程内生成一次后固定不变（对标上游 stableDevice）。
     * 每次请求都换一套会被 clientlog 判 401。
     */
    private val listenDevice by lazy {
        val rnd = java.security.SecureRandom()
        fun hex(n: Int) = ByteArray(n).also { rnd.nextBytes(it) }.joinToString("") { "%02x".format(it) }
        val nuid = hex(32)
        mapOf(
            "WNMCID" to "${hex(3)}.${System.currentTimeMillis()}.01.0",
            "_ntes_nuid" to nuid,
            "_ntes_nnid" to "$nuid,${System.currentTimeMillis()}",
            "NMTID" to "00O${hex(19)}",
            "deviceId" to hex(16),
        )
    }

    private fun listenDeviceCookie(key: String, fallback: String = ""): String =
        listenCookie(key).ifBlank { listenDevice[key].orEmpty() }.ifBlank { fallback }

    /** 桌面客户端形态的 cookie 上下文；缺失项用上游同一套默认值补齐。 */
    private fun listenMetaJson(): String {
        val cid = listenDeviceCookie("WNMCID")
        return JSONObject()
            .put("JSESSIONID-WYYY", listenCookie("JSESSIONID-WYYY"))
            .put("MUSIC_U", listenCookie("MUSIC_U"))
            .put("NMTID", listenDeviceCookie("NMTID"))
            .put("WEVNSM", listenCookie("WEVNSM", "1.0.0"))
            .put("WNMCID", cid)
            .put("__csrf", listenCookie("__csrf"))
            .put("_iuqxldmzr_", "33")
            .put("_ntes_nnid", listenDeviceCookie("_ntes_nnid"))
            .put("_ntes_nuid", listenDeviceCookie("_ntes_nuid"))
            .put("appver", "${listenCookie("appver", "3.1.35")}.${listenCookie("versioncode", "205293")}")
            .put("channel", "netease")
            .put("clientSign", listenCookie("clientSign", LISTEN_CLIENT_SIGN))
            .put("deviceId", listenCookie("deviceId").ifBlank { listenCookie("sDeviceId") }.ifBlank { listenDevice.getValue("deviceId") })
            .put("mode", listenCookie("mode").ifBlank { listenCookie("mobilename") })
            .put("ntes_kaola_ad", "1")
            // 上游强制伪装成 PC 桌面客户端：os / osver / channel 不跟随登录时的移动端取值。
            .put("os", "pc")
            .put(
                "osver",
                if (listenCookie("os") == "pc") {
                    listenCookie("osver", LISTEN_PC_OSVER)
                } else {
                    LISTEN_PC_OSVER
                },
            )
            .toString()
    }

    private fun listenCookieHeader(meta: JSONObject): String = buildString {
        val keys = listOf(
            "JSESSIONID-WYYY", "MUSIC_U", "NMTID", "WEVNSM", "WNMCID", "__csrf",
            "_iuqxldmzr_", "_ntes_nnid", "_ntes_nuid", "appver", "channel",
            "clientSign", "deviceId", "mode", "ntes_kaola_ad", "os", "osver",
        )
        keys.forEach { key -> append("$key=${meta.optString(key)}; ") }
        append("__remember_me=true")
    }

    private fun listenPlv(song: ListenSong, source: ListenSource): JSONObject {
        val now = System.currentTimeMillis()
        val version = listenCookie("appver", "3.1.35")
        val versionCode = listenCookie("versioncode", "205293")
        val refer = "[F:63][$now#933#$version#$versionCode#c9156c3][e][2][23]" +
            "[cell_pc_songlist_song:2|page_pc_songlist_songflow|page_mine_like_music]" +
            "[${song.id}:song:x:x|:::|${source.id}:list::]"
        return JSONObject()
            .put("mode", "circulation").put("download", 0).put("alg", "").put("status", "front")
            .put("id", song.id).put("bitrate", song.bitrate).put("type", "song")
            .put("is_listentogether", 0).put("source", source.name).put("is_heart", 0)
            .put("resource_ratio", "").put("resource_time", song.timeSec).put("musiceffect_id", "")
            .put("app_mode", 2).put("bitrate_level", song.level).put("_addrefer", refer)
            .put("_multirefers", JSONArray(listOf(
                "[F:26][s][18][_ai]", "[F:26][s][12][_ai]",
                "[F:63][$now#933#$version#$versionCode#c9156c3][e][2][8][cell_pc_main_tab_entrance:6|page_pc_main_tab][我喜欢的音乐:spm::|:::]",
                "[F:26][s][5][_ai]", "[F:26][s][0][_ai]",
            )))
            .put("vipType", listenCookie("vipType")).put("fee", 1).put("file", 4).put("rightSource", 0)
            .put("sourceId", source.id).put("sourcetype", source.type).put("libra_abt", "")
            .put("channel", listenCookie("channel", "netease")).put("curStartChannel", "")
    }

    private fun listenPld(song: ListenSong, source: ListenSource, playedSec: Int, ended: Boolean): JSONObject {
        val now = System.currentTimeMillis()
        val version = listenCookie("appver", "3.1.35")
        val versionCode = listenCookie("versioncode", "205293")
        val refer = "[F:63][$now#616#$version#$versionCode#c9156c3][e][2][92]" +
            "[btn_pc_cover_play|cell_pc_songlist_song:6|page_pc_songlist_songflow|page_mine_like_music]" +
            "[:::|${song.id}:song:x:x|:::|${source.id}:list::]"
        return JSONObject()
            .put("mode", "circulation").put("download", 0).put("alg", "").put("status", "front")
            .put("id", song.id).put("time", playedSec).put("type", "song")
            .put("is_listentogether", 0).put("source", source.name).put("is_heart", 0)
            .put("realtime", playedSec).put("resource_ratio", "").put("resource_time", song.timeSec)
            .put("musiceffect_id", "1001").put("app_mode", 1).put("lyriceffect", "default")
            .put("displayMode", "classic").put("bitrate", song.bitrate).put("bitrate_level", song.level)
            .put("_addrefer", refer)
            .put("_multirefers", JSONArray(listOf(
                "[F:26][s][87][_ai]", "[F:26][s][81][_ai]", "[F:26][s][75][_ai]",
                "[F:26][s][69][_ai]", "[F:26][s][63][_ai]",
            )))
            .put("vipType", listenCookie("vipType")).put("fee", 8).put("file", 4).put("rightSource", 0)
            .put("sourceId", source.id).put("sourcetype", source.type)
            .put("end", if (ended) "playend" else "interrupt").put("libra_abt", "")
            .put("channel", listenCookie("channel", "netease")).put("curStartChannel", "")
    }

    /** NCBL 加密后 multipart 上传到 clientlog3；成功判据是响应里回执了本次文件名。 */
    private fun uploadListenLog(action: String, dataJson: String, timeSec: Long): Boolean {
        val meta = listenMetaJson()
        val metaJson = JSONObject(meta)
        val record = NeteaseNcbl.buildRecord(timeSec, action, dataJson)
        val payload = NeteaseNcbl.encryptNcbl(meta, record)
        val part = NeteaseNcbl.buildMultipart(payload)
        val request = Request.Builder()
            .url("https://clientlog3.music.163.com/api/clientlog/encrypt/upload?multiupload=true")
            .header("Referer", "https://music.163.com/di")
            .header(
                "User-Agent",
                "Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) " +
                    "Safari/537.36 Chrome/91.0.4472.164 NeteaseMusicDesktop/${listenCookie("appver", "3.1.35")}",
            )
            .header("Accept-Language", "zh-CN,zh;q=0.8")
            .header("Cookie", listenCookieHeader(metaJson))
            // boundary 必须写进 RequestBody 的 MediaType：OkHttp 的 BridgeInterceptor
            // 会用它覆盖手设的 Content-Type 头，写在 header 里会被丢掉。
            .post(part.body.toRequestBody("multipart/form-data; boundary=${part.boundary}".toMediaType()))
            .build()
        return runCatching {
            client.newCall(request).execute().use { res ->
                val text = res.body?.string().orEmpty()
                val json = if (text.trimStart().startsWith("{")) JSONObject(text) else JSONObject()
                val files = json.optJSONObject("data")?.optJSONArray("successfiles")
                var hit = false
                if (files != null) {
                    for (i in 0 until files.length()) if (files.optString(i) == part.fileName) hit = true
                }
                val ok = json.optInt("code", -1) == 200 && hit
                Log.i("RhineNetease", "listenLog $action code=${json.optInt("code", -1)} ok=$ok")
                ok
            }
        }.getOrDefault(false)
    }

    /** 起播明细（`_plv`）。 */
    suspend fun reportListenStart(
        song: ListenSong,
        source: ListenSource,
        startedAtSec: Long,
    ): Boolean = withContext(Dispatchers.IO) {
        if (!hasLoginCookie()) return@withContext false
        uploadListenLog("_plv", listenPlv(song, source).toString(), startedAtSec)
    }

    /** 结算明细（`_pld`）：自然结束标 playend，切歌 / 停止标 interrupt。 */
    suspend fun reportListenFinish(
        song: ListenSong,
        source: ListenSource,
        playedSec: Int,
        endAtSec: Long,
        ended: Boolean,
    ): Boolean = withContext(Dispatchers.IO) {
        if (!hasLoginCookie()) return@withContext false
        uploadListenLog("_pld", listenPld(song, source, playedSec, ended).toString(), endAtSec)
    }

    /**
     * 听歌打卡（eapi `/api/feedback/weblog`，对标上游 scrobble 模块，桌面 osx 形态）：
     * `startplay` 进「最近播放」，`play` 带 `time` 秒数涨「听歌排行 / 听歌时长」。
     * 这是听歌时长真正入库的接口；relay/NCBL 只维持播放状态与客户端明细。
     */
    private fun scrobbleEapiPost(data: JSONObject): JSONObject {
        val uri = "/api/feedback/weblog"
        val now = System.currentTimeMillis()
        val (cookieHeader, headerObj) = synchronized(this) {
            val csrf = cookieJar["__csrf"].orEmpty()
            val h = JSONObject()
                .put("osver", "15.5")
                .put("deviceId", deviceId)
                .put("os", "osx")
                .put("appver", "3.1.10.5100")
                .put("versioncode", "140")
                .put("mobilename", "")
                .put("buildver", (now / 1000L).toString())
                .put("resolution", "1920x1080")
                .put("__csrf", csrf)
                .put("channel", "netease")
                .put("requestId", "${now}_${1000 + Random.nextInt(9000)}")
            cookieJar["MUSIC_U"]?.let { h.put("MUSIC_U", it) }
            cookieJar["MUSIC_A"]?.let { h.put("MUSIC_A", it) }
            // 按上游把 cookie 的 os 强制成 osx（桌面客户端形态），登录下发的移动端字段不覆盖。
            val merged = LinkedHashMap<String, String>()
            merged.putAll(cookieJar)
            merged["os"] = "osx"
            merged["appver"] = "3.1.10.5100"
            merged["osver"] = "15.5"
            merged["channel"] = "netease"
            merged["__remember_me"] = "true"
            merged["ntes_kaola_ad"] = "1"
            merged["deviceId"] = deviceId
            merged.entries.joinToString("; ") { "${it.key}=${it.value}" } to h
        }
        val payloadJson = JSONObject(data.toString())
            .put("header", headerObj.toString())
            .put("e_r", false)
        val params = NeteaseCrypto.eapi(uri, payloadJson.toString())
        val form = FormBody.Builder().add("params", params).build()
        val req = Request.Builder()
            .url("https://interfacepc.music.163.com/eapi/feedback/weblog")
            .header("Referer", webOrigin)
            .header(
                "User-Agent",
                "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36",
            )
            .header("Cookie", cookieHeader)
            .post(form)
            .build()
        client.newCall(req).execute().use { res ->
            val raw = res.body?.bytes() ?: return JSONObject()
            val asText = raw.toString(Charsets.UTF_8)
            if (asText.trimStart().startsWith("{")) return JSONObject(asText)
            val decrypted = runCatching { NeteaseCrypto.eapiDecrypt(raw) }.getOrDefault("{}")
            return if (decrypted.trimStart().startsWith("{")) JSONObject(decrypted) else JSONObject()
        }
    }

    /** `startplay`：把歌曲写进「最近播放」。 */
    suspend fun reportScrobbleStart(songId: String, sourceId: String): Boolean =
        withContext(Dispatchers.IO) {
            if (!hasLoginCookie() || songId.isBlank()) return@withContext false
            val logs = JSONArray(listOf(
                JSONObject()
                    .put("action", "startplay")
                    .put(
                        "json",
                        JSONObject()
                            .put("id", songId)
                            .put("type", "song")
                            .put("mainsite", "1")
                            .put("mainsiteWeb", "1")
                            .put("content", "id=$sourceId"),
                    ),
            )).toString()
            val code = runCatching {
                scrobbleEapiPost(JSONObject().put("logs", logs)).optInt("code", -1)
            }.getOrDefault(-1)
            Log.i("RhineNetease", "scrobble startplay id=$songId code=$code")
            code == 200
        }

    /** `play`：按真实播放秒数累加听歌时长 / 听歌排行。 */
    suspend fun reportScrobblePlay(songId: String, sourceId: String, playedSec: Int): Boolean =
        withContext(Dispatchers.IO) {
            if (!hasLoginCookie() || songId.isBlank() || playedSec <= 0) return@withContext false
            val logs = JSONArray(listOf(
                JSONObject()
                    .put("action", "play")
                    .put(
                        "json",
                        JSONObject()
                            .put("download", 0)
                            .put("end", "playend")
                            .put("id", songId)
                            .put("sourceId", sourceId)
                            .put("time", playedSec)
                            .put("type", "song")
                            .put("wifi", 0)
                            .put("source", "list")
                            .put("mainsite", "1")
                            .put("mainsiteWeb", "1")
                            .put("content", "id=$sourceId"),
                    ),
            )).toString()
            val code = runCatching {
                scrobbleEapiPost(JSONObject().put("logs", logs)).optInt("code", -1)
            }.getOrDefault(-1)
            Log.i("RhineNetease", "scrobble play id=$songId time=${playedSec}s code=$code")
            code == 200
        }

    /**
     * 上报播放状态（weapi `/api/relay/play/state/submit`，对标上游 relay_play_state_submit）。
     *
     * 这是听歌记录真正落到网易云的那一步：`start` 报进度 0，`progress` 报累计秒数，
     * 切歌 / 自然结束时再报一次最终进度。sessionId 同一首歌保持不变。
     */
    suspend fun submitPlayState(
        songId: String,
        sessionId: String,
        progressSeconds: Int,
        playMode: String = "list_loop",
    ): Boolean = withContext(Dispatchers.IO) {
        if (!hasLoginCookie() || songId.isBlank()) return@withContext false
        val req = JSONObject()
            .put("resource", JSONObject().put("id", songId).put("type", "song"))
            .put("progress", progressSeconds.coerceAtLeast(0))
            .put("sessionId", sessionId)
            .put("playMode", playMode)
            .toString()
        val resp = runCatching {
            weapiPost("/api/relay/play/state/submit", JSONObject().put("playStateSubmitReq", req))
        }.getOrNull() ?: return@withContext false
        val code = resp.optInt("code", -1)
        Log.i("RhineNetease", "playState id=$songId progress=$progressSeconds code=$code")
        code == 200
    }

    /** 新建歌单（isPrivate=true 时 privacy=10）。 */
    suspend fun createPlaylist(name: String, isPrivate: Boolean = false): Result<MusicPlaylistSummary> =
        withContext(Dispatchers.IO) {
            runMutation(
                {
                    weapiPost(
                        "/api/playlist/create",
                        JSONObject()
                            .put("name", name)
                            .put("privacy", if (isPrivate) "10" else "0")
                            .put("type", "NORMAL"),
                    )
                },
            ) { resp ->
                val playlist = resp.optJSONObject("playlist") ?: resp
                MusicPlaylistSummary(
                    id = playlist.optLong("id", 0L).toString(),
                    title = playlist.optString("name", name),
                    creator = playlist.optJSONObject("creator")?.optString("nickname").orEmpty().ifBlank { "我" },
                    coverUrl = normalizeCoverUrl(playlist.optString("coverImgUrl")),
                    trackCount = playlist.optInt("trackCount", 0),
                    platform = MusicPlatform.NETEASE,
                )
            }
        }

    /** 重命名歌单（对标插件 playlist_name_update → eapi `/api/playlist/update/name`）。 */
    suspend fun renamePlaylist(playlistId: String, name: String): Result<Unit> = withContext(Dispatchers.IO) {
        runMutation(
            {
                eapiPost(
                    "/api/playlist/update/name",
                    JSONObject().put("id", playlistId).put("name", name),
                )
            },
        ) { }
    }

    /**
     * 删除歌单：自建歌单走 weapi `/api/playlist/remove`（对标插件 playlist_delete，
     * 参数是 `ids` 字符串数组）；收藏的歌单不是自己的，删除等价于取消收藏；
     * 系统歌单服务端不允许删除。
     */
    suspend fun deletePlaylist(playlist: MusicPlaylistSummary): Result<Unit> = withContext(Dispatchers.IO) {
        val id = playlist.id.trim().toLongOrNull()
            ?: return@withContext Result.failure(IllegalArgumentException("歌单 id 无效"))
        when {
            playlist.subscribed -> setPlaylistSubscribed(playlist.id, false)
            playlist.special -> Result.failure(IllegalStateException("系统歌单不能删除"))
            else -> runMutation(
                { weapiPost("/api/playlist/remove", JSONObject().put("ids", "[$id]")) },
            ) { }
        }
    }

    /** 向歌单添加歌曲。 */
    suspend fun addTracksToPlaylist(playlistId: String, songIds: List<String>): Result<Unit> =
        withContext(Dispatchers.IO) {
            runMutation(
                { playlistTracksMutation(playlistId, songIds, "add") },
            ) { }
        }

    /** 从歌单移除歌曲。 */
    suspend fun removeTracksFromPlaylist(playlistId: String, songIds: List<String>): Result<Unit> =
        withContext(Dispatchers.IO) {
            runMutation(
                { playlistTracksMutation(playlistId, songIds, "del") },
            ) { }
        }

    private fun playlistTracksMutation(playlistId: String, songIds: List<String>, op: String): JSONObject {
        // 对标插件 playlist_tracks → eapi `/api/playlist/manipulate/tracks`：
        // 参数名是 `trackIds`（JSON 数组字符串）且要带 `imme`。
        return eapiPost(
            "/api/playlist/manipulate/tracks",
            JSONObject()
                .put("op", op)
                .put("pid", playlistId)
                .put("trackIds", songIds.joinToString(prefix = "[", postfix = "]") { "\"$it\"" })
                .put("imme", "true"),
        )
    }

    /**
     * 统一的写操作封装：未登录直接失败；网络异常或服务端 code != 200 时返回带服务端消息的失败结果。
     */
    private fun <T> runMutation(call: () -> JSONObject, transform: (JSONObject) -> T): Result<T> {
        if (!hasLoginCookie()) return Result.failure(IllegalStateException("未登录"))
        return try {
            val resp = call()
            val code = resp.optInt("code", -1)
            if (code != 200) {
                val serverMessage = resp.optString("message")
                    .ifBlank { resp.optString("msg") }
                val message = when {
                    code == 301 || code == 302 -> "登录状态已失效，请重新登录"
                    serverMessage.isBlank() -> "操作失败($code)"
                    else -> serverMessage
                }
                throw IllegalStateException(message)
            }
            Result.success(transform(resp))
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun resolvePlayback(track: MusicTrack, quality: SoundQuality): ResolvedPlaybackSource =
        withContext(Dispatchers.IO) {
            val targetLevels = listOf(quality.apiLevel, SoundQuality.EXHIGH.apiLevel, SoundQuality.STANDARD.apiLevel)
                .distinct()
            var streamUrl = ""
            var tag = quality.label

            for (lvl in targetLevels) {
                val resp = runCatching {
                    eapiPost(
                        "/api/song/enhance/player/url/v1",
                        JSONObject()
                            .put("ids", "[${track.id}]")
                            .put("level", lvl)
                            .put("encodeType", "flac"),
                    )
                }.getOrNull() ?: continue
                val first = resp.optJSONArray("data")?.optJSONObject(0) ?: continue
                val candidate = first.optString("url")
                if (candidate.startsWith("http")) {
                    streamUrl = candidate.replace("http://", "https://")
                    val brKbps = first.optInt("br", 0) / 1000
                    val typeExt = first.optString("type").uppercase()
                    tag = buildString {
                        if (typeExt.isNotBlank()) append(typeExt) else append("NETEASE")
                        if (brKbps > 0) append(" · ${brKbps}kbps")
                    }
                    break
                }
            }

            if (streamUrl.isBlank()) {
                val outerUrl = "https://music.163.com/song/media/outer/url?id=${track.id}.mp3"
                val playable = runCatching {
                    val probeReq = Request.Builder()
                        .url(outerUrl)
                        .header("User-Agent", webUa)
                        .header("Range", "bytes=0-0")
                        .get()
                        .build()
                    client.newCall(probeReq).execute().use { resp ->
                        val finalPath = resp.request.url.encodedPath
                        resp.isSuccessful &&
                            !finalPath.endsWith("/404") &&
                            isPlayableAudioContentType(resp.header("Content-Type"))
                    }
                }.getOrDefault(false)
                if (playable) {
                    streamUrl = outerUrl
                    tag = "OUTER MP3"
                } else {
                    streamUrl = ""
                    tag = "UNAVAILABLE"
                }
            }

            val document = runCatching { fetchLyrics(track.id) }.getOrDefault(LyricDocument.EMPTY)
            ResolvedPlaybackSource(
                streamUrl = streamUrl,
                coverUrl = track.coverUrl,
                albumName = track.album,
                lrcText = document.raw,
                qualityTag = tag,
                lyrics = document,
            )
        }

    /**
     * 拉取歌曲歌词：优先走 EAPI `/api/song/lyric/v1`（可返回 YRC 逐字歌词与 ytlrc 翻译），
     * 若主 LRC 与 YRC 均为空则回退至 WEAPI `/api/song/lyric`。
     */
    suspend fun fetchLyrics(songId: String): LyricDocument = withContext(Dispatchers.IO) {
        val eapiResp = runCatching {
            eapiPost(
                "/api/song/lyric/v1",
                JSONObject()
                    .put("id", songId)
                    .put("cp", false)
                    .put("tv", 0)
                    .put("lv", 0)
                    .put("rv", 0)
                    .put("kv", 0)
                    .put("yv", 0)
                    .put("ytv", 0)
                    .put("yrv", 0),
            )
        }.getOrNull()
        val eapiLrc = eapiResp?.optJSONObject("lrc")?.optString("lyric").orEmpty()
        val eapiYrc = eapiResp?.optJSONObject("yrc")?.optString("lyric").orEmpty()
        val resp = if (eapiLrc.isNotBlank() || eapiYrc.isNotBlank()) {
            eapiResp!!
        } else {
            runCatching {
                weapiPost(
                    "/api/song/lyric",
                    JSONObject()
                        .put("id", songId)
                        .put("tv", -1)
                        .put("lv", -1)
                        .put("rv", -1)
                        .put("kv", -1)
                        .put("yv", -1)
                        .put("ytv", -1)
                        .put("yrv", -1),
                )
            }.getOrNull() ?: return@withContext LyricDocument.EMPTY
        }
        val lrc = resp.optJSONObject("lrc")?.optString("lyric").orEmpty()
        val yrc = resp.optJSONObject("yrc")?.optString("lyric").orEmpty()
        val karaoke = yrc.ifBlank { resp.optJSONObject("klyric")?.optString("lyric").orEmpty() }
        val translation = (if (yrc.isNotBlank()) resp.optJSONObject("ytlrc")?.optString("lyric").orEmpty() else "")
            .ifBlank { resp.optJSONObject("tlyric")?.optString("lyric").orEmpty() }
        LyricsParser.parse(raw = lrc, translationRaw = translation, karaokeRaw = karaoke)
    }

    private fun weapiPost(uri: String, data: JSONObject): JSONObject = weapiPostWithCookies(uri, data).first

    private fun weapiPostWithCookies(uri: String, data: JSONObject): Pair<JSONObject, List<String>> {
        val cleanPath = uri.removePrefix("/api/")
        val csrf = synchronized(this) { cookieJar["__csrf"].orEmpty() }
        val bodyJson = JSONObject(data.toString()).put("csrf_token", csrf)
        val encrypted = NeteaseCrypto.weapi(bodyJson.toString())

        val form = FormBody.Builder()
            .add("params", encrypted.params)
            .add("encSecKey", encrypted.encSecKey)
            .build()
        val cookieHeader = synchronized(this) { buildCookieHeaderLocked("pc") }

        val req = Request.Builder()
            .url("$webOrigin/weapi/$cleanPath?csrf_token=$csrf")
            .header("Referer", webOrigin)
            .header("User-Agent", webUa)
            .header("Cookie", cookieHeader)
            .post(form)
            .build()

        client.newCall(req).execute().use { res ->
            val setCookies = res.headers("Set-Cookie")
            synchronized(this) {
                setCookies.forEach { line ->
                    val nameVal = line.substringBefore(';').trim()
                    mergeCookieStringLocked(nameVal)
                }
            }
            val text = res.body?.string().orEmpty()
            val obj = if (text.trimStart().startsWith("{")) JSONObject(text) else JSONObject()
            return obj to setCookies.map { it.substringBefore(';').trim() }
        }
    }

    private fun eapiPost(uri: String, data: JSONObject): JSONObject {
        val cleanPath = uri.removePrefix("/api/")
        val (cookieHeader, headerObj) = synchronized(this) {
            val csrf = cookieJar["__csrf"].orEmpty()
            val h = JSONObject()
                .put("osver", "14")
                .put("deviceId", deviceId)
                .put("os", "android")
                .put("appver", "9.1.65")
                .put("versioncode", "140")
                .put("channel", "netease")
                .put("__csrf", csrf)
                .put("requestId", "${System.currentTimeMillis()}_0123")
            cookieJar["MUSIC_U"]?.let { h.put("MUSIC_U", it) }
            cookieJar["MUSIC_A"]?.let { h.put("MUSIC_A", it) }
            buildCookieHeaderLocked("android") to h
        }

        val payloadJson = JSONObject(data.toString())
            .put("header", headerObj.toString())
            .put("e_r", false)
        val encryptedParams = NeteaseCrypto.eapi(uri, payloadJson.toString())

        val form = FormBody.Builder()
            .add("params", encryptedParams)
            .build()
        val req = Request.Builder()
            .url("$eapiOrigin/eapi/$cleanPath")
            .header("Referer", webOrigin)
            .header("User-Agent", webUa)
            .header("Cookie", cookieHeader)
            .post(form)
            .build()

        client.newCall(req).execute().use { res ->
            val raw = res.body?.bytes() ?: return JSONObject()
            val asText = raw.toString(Charsets.UTF_8)
            if (asText.trimStart().startsWith("{")) {
                return JSONObject(asText)
            }
            val decrypted = runCatching { NeteaseCrypto.eapiDecrypt(raw) }.getOrDefault("{}")
            return if (decrypted.trimStart().startsWith("{")) JSONObject(decrypted) else JSONObject()
        }
    }

    companion object {
        private val IGNORE_COOKIE_ATTRS = setOf("PATH", "EXPIRES", "MAX-AGE", "DOMAIN", "SECURE", "HTTPONLY", "SAMESITE")

        /** 现行红心接口路径（对标插件 like 模块）。 */
        const val LIKE_ENDPOINT = "/api/radio/like"

        /** 红心请求体：参数名必须是 `trackId`，`time` 按插件约定传字符串 "3"。 */
        fun likeRequestPayload(songId: String, liked: Boolean): JSONObject = JSONObject()
            .put("trackId", songId.trim())
            .put("like", liked)
            .put("alg", "itembased")
            .put("time", "3")

        /**
         * 提取歌单 `trackIds` 的完整顺序与尚未出现在 `directTracks` 中的缺失 ID（不做 50/500 条截断）。
         * 返回 `(allOrderedIds, missingIds)`。
         */
        internal fun collectMissingTrackIds(
            directTracks: List<MusicTrack>,
            trackIds: JSONArray?,
        ): Pair<List<String>, List<String>> {
            if (trackIds == null || trackIds.length() == 0) return emptyList<String>() to emptyList()
            val directIds = HashSet<String>(directTracks.size * 2 + 1)
            directTracks.forEach { directIds += it.id }
            val allIds = ArrayList<String>(trackIds.length())
            val seenAll = HashSet<String>(trackIds.length() * 2 + 1)
            val missingIds = ArrayList<String>()
            for (i in 0 until trackIds.length()) {
                val tid = trackIds.optJSONObject(i)?.optLong("id", 0L) ?: 0L
                if (tid <= 0L) continue
                val idText = tid.toString()
                if (!seenAll.add(idText)) continue
                allIds += idText
                if (idText !in directIds) missingIds += idText
            }
            return allIds to missingIds
        }

        internal fun shouldContinuePlaylistPagination(
            hasMore: Boolean,
            seenCountAfter: Int,
            seenCountBefore: Int,
        ): Boolean = hasMore && seenCountAfter > seenCountBefore

        /** 解析 `/api/album/sublist` 单页结果，返回 `(albums, hasMore)`。 */
        internal fun parseSubscribedAlbumsPage(resp: JSONObject): Pair<List<MusicAlbum>, Boolean> {
            val arr = resp.optJSONArray("data") ?: return emptyList<MusicAlbum>() to false
            val albums = parseAlbumArray(arr)
            val total = resp.optInt("count", 0)
            val hasMore = if (resp.has("hasMore")) {
                resp.optBoolean("hasMore", false)
            } else {
                total > 0 && albums.size < total
            }
            return albums to hasMore
        }

        fun parseSongArray(arr: JSONArray): List<MusicTrack> {
            val out = ArrayList<MusicTrack>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optLong("id", 0L)
                if (id <= 0L) continue
                val artistsArr = obj.optJSONArray("ar") ?: obj.optJSONArray("artists")
                val artist = if (artistsArr != null && artistsArr.length() > 0) {
                    (0 until artistsArr.length()).joinToString(" / ") {
                        artistsArr.optJSONObject(it)?.optString("name").orEmpty()
                    }.trim('/').trim()
                } else {
                    "未知艺术家"
                }
                val artistId = artistsArr?.optJSONObject(0)?.optLong("id", 0L)?.takeIf { it > 0L }?.toString().orEmpty()
                val alObj = obj.optJSONObject("al") ?: obj.optJSONObject("album")
                val albumName = alObj?.optString("name").orEmpty()
                val albumId = alObj?.optLong("id", 0L)?.toString().orEmpty()
                val coverUrl = normalizeCoverUrl(alObj?.optString("picUrl").orEmpty())
                val durationMs = obj.optLong("dt", obj.optLong("duration", 0L))
                out += MusicTrack(
                    id = id.toString(),
                    title = obj.optString("name", "未命名歌曲"),
                    artist = artist.ifBlank { "未知艺术家" },
                    album = albumName,
                    albumId = albumId,
                    coverUrl = coverUrl,
                    durationMs = durationMs,
                    platform = MusicPlatform.NETEASE,
                    artistId = artistId,
                )
            }
            return out
        }

        /**
         * 解析专辑数组（搜索结果 / 歌手专辑列表 / 最新专辑）。
         */
        fun parseAlbumArray(arr: JSONArray): List<MusicAlbum> {
            val out = ArrayList<MusicAlbum>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optLong("id", 0L)
                if (id <= 0L) continue
                val artist = obj.optJSONObject("artist")?.optString("name").orEmpty().ifBlank {
                    obj.optJSONArray("artists")?.optJSONObject(0)?.optString("name").orEmpty()
                }
                out += MusicAlbum(
                    id = id.toString(),
                    title = obj.optString("name", "未命名专辑"),
                    artist = artist.ifBlank { "未知艺术家" },
                    coverUrl = normalizeCoverUrl(obj.optString("picUrl")),
                    platform = MusicPlatform.NETEASE,
                    trackCount = obj.optInt("size", 0),
                    publishTimeMs = obj.optLong("publishTime", 0L),
                )
            }
            return out
        }

        /**
         * 解析歌手数组（搜索结果）。
         */
        fun parseArtistArray(arr: JSONArray): List<MusicArtist> {
            val out = ArrayList<MusicArtist>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optLong("id", 0L)
                if (id <= 0L) continue
                val cover = obj.optString("picUrl")
                    .ifBlank { obj.optString("img1v1Url") }
                out += MusicArtist(
                    id = id.toString(),
                    name = obj.optString("name", "未知歌手"),
                    coverUrl = normalizeCoverUrl(cover),
                    platform = MusicPlatform.NETEASE,
                    songCount = obj.optInt("musicSize", 0),
                    albumCount = obj.optInt("albumSize", 0),
                )
            }
            return out
        }

        /**
         * 解析歌单数组（搜索结果 / 分类歌单 / 排行榜）。
         */
        fun parsePlaylistArray(arr: JSONArray): List<MusicPlaylistSummary> {
            val out = ArrayList<MusicPlaylistSummary>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optLong("id", 0L)
                if (id <= 0L) continue
                val creator = obj.optJSONObject("creator")?.optString("nickname").orEmpty()
                    .ifBlank { "网易云音乐" }
                out += MusicPlaylistSummary(
                    id = id.toString(),
                    title = obj.optString("name", "未命名歌单"),
                    creator = creator,
                    coverUrl = normalizeCoverUrl(obj.optString("coverImgUrl")),
                    trackCount = obj.optInt("trackCount", 0),
                    platform = MusicPlatform.NETEASE,
                )
            }
            return out
        }

        /**
         * 解析评论数组（hot 标记用于区分热门评论）。
         */
        fun parseCommentArray(arr: JSONArray, hot: Boolean = false): List<MusicComment> {
            val out = ArrayList<MusicComment>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val content = obj.optString("content")
                if (content.isBlank()) continue
                val user = obj.optJSONObject("user")
                out += MusicComment(
                    id = obj.optLong("commentId", 0L).toString(),
                    userName = user?.optString("nickname").orEmpty().ifBlank { "网易云用户" },
                    avatarUrl = user?.optString("avatarUrl").orEmpty().replace("http://", "https://"),
                    content = content,
                    likeCount = obj.optInt("likedCount", 0),
                    timeMs = obj.optLong("time", 0L),
                    hot = hot,
                    replyCount = obj.optInt("replyCount", 0),
                )
            }
            return out
        }

        fun parsePersonalizedNewSongs(arr: JSONArray): List<MusicTrack> {
            val out = ArrayList<MusicTrack>(arr.length())
            for (i in 0 until arr.length()) {
                val wrapper = arr.optJSONObject(i) ?: continue
                val song = wrapper.optJSONObject("song") ?: wrapper
                val id = song.optLong("id", wrapper.optLong("id", 0L))
                if (id <= 0L) continue
                val artistsArr = song.optJSONArray("artists") ?: song.optJSONArray("ar")
                val artist = if (artistsArr != null && artistsArr.length() > 0) {
                    (0 until artistsArr.length()).joinToString(" / ") {
                        artistsArr.optJSONObject(it)?.optString("name").orEmpty()
                    }
                } else {
                    "网易云音乐"
                }
                val artistId = artistsArr?.optJSONObject(0)?.optLong("id", 0L)?.takeIf { it > 0L }?.toString().orEmpty()
                val al = song.optJSONObject("album") ?: song.optJSONObject("al")
                val picUrl = normalizeCoverUrl(
                    wrapper.optString("picUrl").ifBlank { al?.optString("picUrl").orEmpty() },
                )
                out += MusicTrack(
                    id = id.toString(),
                    title = wrapper.optString("name", song.optString("name")),
                    artist = artist.ifBlank { "网易云音乐" },
                    album = al?.optString("name").orEmpty(),
                    albumId = al?.optLong("id", 0L)?.toString().orEmpty(),
                    coverUrl = picUrl,
                    durationMs = song.optLong("duration", 0L),
                    platform = MusicPlatform.NETEASE,
                    artistId = artistId,
                )
            }
            return out
        }

        private fun normalizeCoverUrl(raw: String): String {
            if (raw.isBlank()) return ""
            val https = raw.replace("http://", "https://")
            return if (https.contains("126.net") && !https.contains("?")) "$https?param=512y512" else https
        }
    }
}

/** 登录密码按 md5 十六进制提交（网易云手机号登录约定）。 */
private fun loginMd5Hex(value: String): String {
    val digest = MessageDigest.getInstance("MD5").digest(value.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }
}

/** 手机号登录失败文案：优先用已知的网易云业务码，兜底用服务端 message。 */
internal fun neteaseLoginErrorMessage(code: Int, serverMessage: String, sms: Boolean = false): String = when (code) {
    400 -> "参数错误，请检查手机号"
    501 -> "账号不存在"
    502 -> if (sms) "验证码错误" else "密码错误"
    503, 509 -> if (sms) "验证码错误或已过期，请重新获取" else "密码错误次数过多，请稍后再试"
    401 -> "登录已失效，请重新登录"
    461 -> "需要完成安全验证，请改用扫码登录"
    250 -> if (sms) "登录失败，请检查手机号或验证码" else "登录失败，请检查账号或密码"
    else -> serverMessage.ifBlank { "登录失败（code=$code）" }
}

/** 网易云的提示有的放在 `message`、有的放在 `msg`，统一取非空的那个。 */
internal fun neteaseServerMessage(resp: JSONObject): String =
    resp.optString("message").ifBlank { resp.optString("msg") }

/**
 * 发码请求体：参数名必须是 `cellphone`。
 * 传 `phone` 时服务端对任何号码都返回 `{"msg":"参数错误","code":400}`。
 */
internal fun neteaseSmsSendPayload(mobile: String): JSONObject =
    JSONObject()
        .put("cellphone", mobile)
        .put("ctcode", "86")
        // PC 登录发码场景的固定标记（对标插件 captcha_sent）。
        .put("secrete", "music_middleuser_pclogin")

/** 验证码发送失败文案：优先用服务端原文，不把所有参数错误都说成「手机号格式不对」。 */
internal fun neteaseSmsSendErrorMessage(code: Int, serverMessage: String): String = when {
    serverMessage.isNotBlank() -> "验证码发送失败：$serverMessage（code=$code）"
    code == 505 -> "验证码发送过于频繁，请稍后再试"
    code == 400 -> "验证码发送失败：参数被拒绝（code=400），请确认手机号无误"
    else -> "验证码发送失败（code=$code）"
}

/** 清理手机号：去掉空格 / 短横线 / +86 前缀，必须是 11 位且以 1 开头的数字。 */
internal fun normalizePhone(raw: String): String? {
    val digits = raw.filter { it.isDigit() }.removePrefix("86")
    return if (digits.length == 11 && digits.startsWith("1")) digits else null
}

/** 外链兜底探测：仅接受音频类 MIME，过滤 404/HTML 错误页，避免 ExoPlayer 陷入 Source error 重试循环。 */
internal fun isPlayableAudioContentType(contentType: String?): Boolean {
    val mime = contentType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
    return mime.startsWith("audio/") || mime == "application/ogg" || mime == "application/octet-stream"
}
