package rhine.music.database.kotlin.protocol

import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.Inflater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigInteger
import java.net.URLEncoder
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.interfaces.RSAPublicKey
import java.security.spec.X509EncodedKeySpec
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.random.Random

/**
 * 纯 Kotlin 酷狗音乐协议客户端（对标 Rhine-Plugin-Market plugins/kugou/plugin.cjs）。
 * 实现 Android/Web 参数 MD5 签名、signKey 音轨校验、gateway/mobilecdn 双路搜索、榜单拉取、试听/正式播放、LRC 歌词与二维码登录。
 */
class KugouApiClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build(),
) : MusicSource {
    override val platform: MusicPlatform = MusicPlatform.KUGOU

    private val gatewayOrigin = "https://gateway.kugou.com"
    private val loginOrigin = "https://login-user.kugou.com"
    private val appid = 1005
    private val srcAppId = 2919
    private val clientVer = 20489

    private val guid = UUID.randomUUID().toString().replace("-", "")
    private val mid = md5Hex(guid)
    private var dfid = "-"
    private var userId: Long = 0L
    private var token: String = ""
    private var rawCookie: String = ""

    @Synchronized
    fun setCredentialCookie(cookie: String) {
        rawCookie = cookie.trim()
        val parsed = linkedMapOf<String, String>()
        rawCookie.split(';').forEach { part ->
            val eq = part.indexOf('=')
            if (eq > 0) parsed[part.substring(0, eq).trim()] = part.substring(eq + 1).trim()
        }
        userId = parsed["userid"]?.toLongOrNull() ?: 0L
        token = parsed["token"].orEmpty()
        parsed["dfid"]?.takeIf { it.isNotBlank() && it != "-" }?.let { dfid = it }
    }

    @Synchronized
    fun getCredentialSummary(): PlatformAuthSession {
        return if (hasCredential()) {
            PlatformAuthSession(
                cookieOrToken = rawCookie,
                accountLabel = "酷狗用户 ($userId)",
            )
        } else {
            PlatformAuthSession()
        }
    }

    @Synchronized
    fun hasCredential(): Boolean = userId > 0L && token.isNotBlank()

    suspend fun fetchRankCharts(): List<MusicPlaylistSummary> = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("https://m.kugou.com/rank/list&json=true")
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/125.0 Mobile Safari/537.36")
            .build()
        val body = runCatching {
            client.newCall(req).execute().use { it.body?.string().orEmpty() }
        }.getOrDefault("")
        val list = runCatching { JSONObject(body).optJSONObject("rank")?.optJSONArray("list") }.getOrNull()
        val out = ArrayList<MusicPlaylistSummary>()
        if (list != null) {
            for (i in 0 until list.length()) {
                val r = list.optJSONObject(i) ?: continue
                val id = r.optInt("rankid", 0)
                if (id <= 0) continue
                out += MusicPlaylistSummary(
                    id = id.toString(),
                    title = r.optString("rankname"),
                    creator = "酷狗官方榜 · ${r.optString("update_frequency").ifBlank { "每日更新" }}",
                    coverUrl = normalizeCover(r.optString("imgurl").ifBlank { r.optString("bannerurl") }),
                    trackCount = 30,
                    platform = MusicPlatform.KUGOU,
                    isChart = true,
                )
            }
        }
        if (out.isEmpty()) {
            out += MusicPlaylistSummary("8888", "酷狗TOP500", "酷狗官方排行榜", "", 30, MusicPlatform.KUGOU)
            out += MusicPlaylistSummary("6666", "酷狗飙升榜", "酷狗官方排行榜", "", 30, MusicPlatform.KUGOU)
        }
        out
    }

    suspend fun fetchRankTracks(rankId: String = "8888", limit: Int = 30): List<MusicTrack> = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("https://m.kugou.com/rank/info/?rankid=$rankId&page=1&json=true")
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/125.0 Mobile Safari/537.36")
            .build()
        val text = runCatching {
            client.newCall(req).execute().use { it.body?.string().orEmpty() }
        }.getOrDefault("")
        val arr = runCatching {
            JSONObject(text).optJSONObject("songs")?.optJSONArray("list")
        }.getOrNull() ?: return@withContext emptyList()
        parseRankSongs(arr).take(limit)
    }

    /**
     * 单曲搜索（兼容旧接口，内部走 [search]）。
     */
    suspend fun searchSongs(keyword: String, limit: Int = 30): List<MusicTrack> =
        search(keyword, SearchType.SONG, 1, limit).tracks

    /**
     * 多类型分页搜索：
     *  - 单曲：gateway 签名接口，失败时回退 mobilecdn 公开检索
     *  - 专辑：mobilecdn /api/v3/search/album
     *  - 歌手：mobilecdn /api/v3/search/singer
     *  - 歌单：mobilecdn /api/v3/search/special
     */
    override suspend fun search(
        query: String,
        type: SearchType,
        page: Int,
        pageSize: Int,
    ): SearchResult = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isEmpty()) return@withContext SearchResult(type = type, page = page, pageSize = pageSize)
        val currentPage = page.coerceAtLeast(1)
        when (type) {
            SearchType.SONG -> {
                val tracks = searchSongsInternal(q, pageSize, currentPage)
                SearchResult(
                    type = type,
                    tracks = tracks,
                    page = page,
                    pageSize = pageSize,
                    total = tracks.size,
                )
            }
            SearchType.ALBUM -> {
                val json = mobileCdnGet("/api/v3/search/album", mapOf("keyword" to q, "page" to currentPage.toString(), "pagesize" to pageSize.toString()))
                val albums = parseMobileCdnAlbums(json.optJSONObject("data")?.optJSONArray("info"))
                SearchResult(type = type, albums = albums, page = page, pageSize = pageSize, total = albums.size)
            }
            SearchType.ARTIST -> {
                val json = mobileCdnGet("/api/v3/search/singer", mapOf("keyword" to q, "page" to currentPage.toString(), "pagesize" to pageSize.toString()))
                val artists = parseMobileCdnArtists(json.optJSONArray("data") ?: json.optJSONObject("data")?.optJSONArray("info"))
                SearchResult(type = type, artists = artists, page = page, pageSize = pageSize, total = artists.size)
            }
            SearchType.PLAYLIST -> {
                val json = mobileCdnGet("/api/v3/search/special", mapOf("keyword" to q, "page" to currentPage.toString(), "pagesize" to pageSize.toString()))
                val playlists = parseMobileCdnPlaylists(json.optJSONObject("data")?.optJSONArray("info"))
                SearchResult(type = type, playlists = playlists, page = page, pageSize = pageSize, total = playlists.size)
            }
        }
    }

    /**
     * 歌单（special）内的曲目。
     */
    override suspend fun fetchPlaylistTracks(playlistId: String): List<MusicTrack> = withContext(Dispatchers.IO) {
        val id = playlistId.trim()
        if (id.isEmpty()) return@withContext emptyList()
        val json = mobileCdnGet("/api/v3/special/song", mapOf("specialid" to id, "page" to "1", "pagesize" to "100"))
        parseMobileCdnDetailSongs(json.optJSONObject("data")?.optJSONArray("info"))
    }

    /**
     * 专辑内的曲目。
     */
    override suspend fun fetchAlbumTracks(albumId: String): List<MusicTrack> = withContext(Dispatchers.IO) {
        val id = albumId.trim()
        if (id.isEmpty()) return@withContext emptyList()
        val json = mobileCdnGet("/api/v3/album/song", mapOf("albumid" to id, "page" to "1", "pagesize" to "100"))
        parseMobileCdnDetailSongs(json.optJSONObject("data")?.optJSONArray("info"))
    }

    /**
     * 歌手的歌曲列表（mobilecdn /api/v3/singer/song）。
     */
    override suspend fun fetchArtistSongs(
        artistId: String,
        page: Int,
        pageSize: Int,
    ): SearchResult = withContext(Dispatchers.IO) {
        val id = artistId.trim()
        if (id.isEmpty()) return@withContext SearchResult(type = SearchType.SONG, page = page, pageSize = pageSize)
        val currentPage = page.coerceAtLeast(1)
        val json = mobileCdnGet(
            "/api/v3/singer/song",
            mapOf("singerid" to id, "page" to currentPage.toString(), "pagesize" to pageSize.toString()),
        )
        val data = json.optJSONObject("data")
        val tracks = parseMobileCdnDetailSongs(data?.optJSONArray("info"))
        SearchResult(
            type = SearchType.SONG,
            tracks = tracks,
            page = page,
            pageSize = pageSize,
            total = data?.optInt("total", 0) ?: tracks.size,
        )
    }

    /**
     * 酷狗暂未提供稳定的歌手专辑列表接口，返回空结果。
     */
    override suspend fun fetchArtistAlbums(
        artistId: String,
        page: Int,
        pageSize: Int,
    ): SearchResult = withContext(Dispatchers.IO) {
        SearchResult(type = SearchType.ALBUM, page = page, pageSize = pageSize)
    }

    /**
     * 酷狗评论接口未开放，返回空列表。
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
        val currentPage = page.coerceAtLeast(1)

        // 1. 主路由：gateway.kugou.com/v2/search/song（Android 参数签名）
        val gatewayTracks = runCatching {
            val params = linkedMapOf(
                "keyword" to q,
                "page" to currentPage.toString(),
                "pagesize" to limit.toString(),
                "platform" to "AndroidFilter",
                "iscorrection" to "1",
                "privilegefilter" to "0",
                "area_code" to "1",
                "dopicfull" to "1",
            )
            val json = androidGet("/v2/search/song", params, mapOf("x-router" to "complexsearch.kugou.com"))
            val arr = json.optJSONObject("data")?.optJSONArray("lists") ?: JSONArray()
            parseGatewaySearchSongs(arr)
        }.getOrDefault(emptyList())
        if (gatewayTracks.isNotEmpty()) return gatewayTracks

        // 2. 备用路由：mobilecdn 公开检索接口
        val json = mobileCdnGet(
            "/api/v3/search/song",
            mapOf("keyword" to q, "page" to currentPage.toString(), "pagesize" to limit.toString()),
        )
        val arr = json.optJSONObject("data")?.optJSONArray("info") ?: return emptyList()
        return parseMobileCdnSongs(arr)
    }

    /**
     * mobilecdn.kugou.com 公开接口（需要 User-Agent，否则会返回 404）。
     */
    private suspend fun mobileCdnGet(path: String, params: Map<String, String>): JSONObject {
        val query = params.entries.joinToString("&") { "${it.key}=${urlEnc(it.value)}" }
        val url = "http://mobilecdn.kugou.com$path" + if (query.isNotEmpty()) "?$query" else ""
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/125.0 Mobile Safari/537.36")
            .build()
        val raw = runCatching {
            client.newCall(req).execute().use { it.body?.string().orEmpty() }
        }.getOrDefault("")
        if (!raw.trimStart().startsWith("{")) return JSONObject()
        return runCatching { JSONObject(raw) }.getOrDefault(JSONObject())
    }

    suspend fun resolvePlayback(track: MusicTrack, quality: SoundQuality): ResolvedPlaybackSource =
        withContext(Dispatchers.IO) {
            val hash = track.id.lowercase()
            val qualityLevels = when (quality) {
                SoundQuality.HIRES, SoundQuality.LOSSLESS -> listOf("flac", "320", "128")
                SoundQuality.EXHIGH -> listOf("320", "128")
                SoundQuality.STANDARD -> listOf("128")
            }

            var resolvedUrl = ""
            var tag = "KUGOU · MP3"
            var resolvedCover = track.coverUrl

            for (qLvl in qualityLevels) {
                val url = queryV5PlayUrl(hash, track.albumId, track.albumAudioId, qLvl, freePart = false)
                if (url.isNotEmpty()) {
                    resolvedUrl = url
                    tag = "KUGOU · ${qLvl.uppercase()}"
                    break
                }
            }

            if (resolvedUrl.isEmpty()) {
                val trackerFallback = queryLegacyTrackerUrl(hash, track.albumId)
                if (trackerFallback.isNotEmpty()) {
                    resolvedUrl = trackerFallback
                    tag = "KUGOU · 128K"
                } else {
                    val trial = queryV5PlayUrl(hash, track.albumId, track.albumAudioId, "128", freePart = true)
                    if (trial.isNotEmpty()) {
                        resolvedUrl = trial
                        tag = "KUGOU · 试听"
                    }
                }
            }

            if (resolvedCover.isBlank()) {
                resolvedCover = fetchSongCoverIfMissing(hash).ifBlank { track.coverUrl }
            }

            val lrc = runCatching { fetchLyrics(hash, track.title, track.durationMs) }.getOrDefault("")
            val karaoke = runCatching {
                fetchKaraokeLyric(hash, track.title, track.durationMs)
            }.getOrDefault("")
            val document = LyricsParser.parse(raw = lrc, karaokeRaw = karaoke)
            ResolvedPlaybackSource(
                streamUrl = resolvedUrl,
                coverUrl = resolvedCover,
                albumName = track.album,
                lrcText = lrc,
                qualityTag = tag,
                lyrics = document,
            )
        }

    private fun queryV5PlayUrl(
        hash: String,
        albumId: String,
        albumAudioId: String,
        quality: String,
        freePart: Boolean,
    ): String {
        val params = linkedMapOf(
            "album_id" to (albumId.toLongOrNull() ?: 0L).toString(),
            "area_code" to "1",
            "hash" to hash,
            "ssa_flag" to "is_fromtrack",
            "version" to "11430",
            "page_id" to "151369488",
            "quality" to quality,
            "album_audio_id" to (albumAudioId.toLongOrNull() ?: 0L).toString(),
            "behavior" to "play",
            "pid" to "2",
            "cmd" to "26",
            "pidversion" to "3001",
            "IsFreePart" to if (freePart) "1" else "0",
            "ppage_id" to "463467626,350369493,788954147",
            "cdnBackup" to "1",
            "module" to "",
            "key" to signKey(hash, mid, userId, appid),
        )
        val obj = runCatching {
            androidGet("/v5/url", params, mapOf("x-router" to "trackercdn.kugou.com"), overrideClientVer = 11430)
        }.getOrNull() ?: return ""
        val urls = obj.optJSONArray("url") ?: obj.optJSONArray("backupUrl") ?: return ""
        for (i in 0 until urls.length()) {
            val cand = urls.optString(i)
            if (cand.startsWith("http")) return cand.replace("http://", "https://")
        }
        return ""
    }

    private fun queryLegacyTrackerUrl(hash: String, albumId: String): String {
        val key = md5Hex("${hash}kgcloudv2")
        val url = "https://trackercdn.kugou.com/i/v2/?key=$key&hash=$hash&appid=1005&pid=2&cmd=25&behavior=play&album_id=${albumId.toLongOrNull() ?: 0L}"
        val req = Request.Builder().url(url).build()
        val body = runCatching { client.newCall(req).execute().use { it.body?.string().orEmpty() } }.getOrDefault("")
        val urls = runCatching { JSONObject(body).optJSONArray("url") }.getOrNull() ?: return ""
        return urls.optString(0).takeIf { it.startsWith("http") }?.replace("http://", "https://").orEmpty()
    }

    private fun fetchSongCoverIfMissing(hash: String): String {
        val url = "https://m.kugou.com/app/i/getSongInfo.php?cmd=playInfo&hash=$hash"
        val body = runCatching {
            client.newCall(Request.Builder().url(url).build()).execute().use { it.body?.string().orEmpty() }
        }.getOrDefault("")
        if (!body.trimStart().startsWith("{")) return ""
        val obj = JSONObject(body)
        return normalizeCover(obj.optString("album_img").ifBlank { obj.optString("imgUrl") })
    }

    suspend fun fetchLyrics(hash: String, keyword: String, durationMs: Long): String = withContext(Dispatchers.IO) {
        val dur = if (durationMs > 0L) durationMs else 200_000L
        val searchUrl = "https://krcs.kugou.com/search?ver=1&man=yes&client=mobi&keyword=${urlEnc(keyword)}&duration=$dur&hash=$hash"
        val searchRaw = runCatching {
            client.newCall(Request.Builder().url(searchUrl).build()).execute().use { it.body?.string().orEmpty() }
        }.getOrDefault("")
        if (!searchRaw.trimStart().startsWith("{")) return@withContext ""
        val cand = JSONObject(searchRaw).optJSONArray("candidates")?.optJSONObject(0) ?: return@withContext ""
        val id = cand.optString("id")
        val accesskey = cand.optString("accesskey")
        if (id.isBlank() || accesskey.isBlank()) return@withContext ""

        val dlUrl = "https://lyrics.kugou.com/download?ver=1&client=pc&id=$id&accesskey=$accesskey&fmt=lrc&charset=utf8"
        val dlRaw = runCatching {
            client.newCall(Request.Builder().url(dlUrl).build()).execute().use { it.body?.string().orEmpty() }
        }.getOrDefault("")
        if (!dlRaw.trimStart().startsWith("{")) return@withContext ""
        val b64 = JSONObject(dlRaw).optString("content")
        if (b64.isBlank()) return@withContext ""
        runCatching {
            val cleanB64 = b64.replace("\r", "").replace("\n", "").trim()
            String(Base64.getDecoder().decode(cleanB64), Charsets.UTF_8)
        }.getOrDefault("")
    }

    /**
     * 拉取酷狗逐字歌词（KRC）。
     *
     * 返回空串表示该歌曲没有可解析的逐字歌词：酷狗下载接口返回的是 "krc18" 二进制容器，
     * 本实现尝试直接解码为文本或 zlib 解压，成功才返回 KRC 文本，否则留空并退化为 LRC。
     */
    suspend fun fetchKaraokeLyric(hash: String, keyword: String, durationMs: Long): String =
        withContext(Dispatchers.IO) {
            val dur = if (durationMs > 0L) durationMs else 200_000L
            val searchUrl = "https://krcs.kugou.com/search?ver=1&man=yes&client=mobi" +
                "&keyword=${urlEnc(keyword)}&duration=$dur&hash=$hash"
            val searchRaw = runCatching {
                client.newCall(Request.Builder().url(searchUrl).build()).execute().use { it.body?.string().orEmpty() }
            }.getOrDefault("")
            if (!searchRaw.trimStart().startsWith("{")) return@withContext ""
            val cand = runCatching {
                JSONObject(searchRaw).optJSONArray("candidates")?.optJSONObject(0)
            }.getOrNull() ?: return@withContext ""
            val id = cand.optString("id")
            val accesskey = cand.optString("accesskey")
            if (id.isBlank() || accesskey.isBlank()) return@withContext ""

            val dlUrl = "https://lyrics.kugou.com/download?ver=1&client=pc" +
                "&id=$id&accesskey=$accesskey&fmt=krc&charset=utf8"
            val dlRaw = runCatching {
                client.newCall(Request.Builder().url(dlUrl).build()).execute().use { it.body?.string().orEmpty() }
            }.getOrDefault("")
            if (!dlRaw.trimStart().startsWith("{")) return@withContext ""
            val content = runCatching { JSONObject(dlRaw).optString("content") }.getOrDefault("")
            if (content.isBlank()) return@withContext ""
            decodeKrcPayload(content)
        }

    /**
     * 解码 KRC 内容：优先按纯文本处理，其次尝试解压 "krc18" 二进制容器。
     */
    private fun decodeKrcPayload(content: String): String {
        val bytes = runCatching {
            Base64.getDecoder().decode(content.replace("\r", "").replace("\n", "").trim())
        }.getOrNull() ?: return ""
        if (bytes.isEmpty()) return ""
        val text = String(bytes, Charsets.UTF_8)
        if (!text.startsWith("krc")) {
            return if (text.contains('[')) text else ""
        }
        return inflateKrc(bytes)
    }

    private fun inflateKrc(bytes: ByteArray): String {
        val maxOffset = minOf(12, bytes.size - 1)
        for (offset in 5..maxOffset) {
            for (nowrap in listOf(false, true)) {
                val text = runCatching {
                    val inflater = Inflater(nowrap)
                    inflater.setInput(bytes, offset, bytes.size - offset)
                    val out = ByteArrayOutputStream()
                    val buffer = ByteArray(4096)
                    while (!inflater.finished()) {
                        val n = inflater.inflate(buffer)
                        if (n == 0) break
                        out.write(buffer, 0, n)
                    }
                    inflater.end()
                    String(out.toByteArray(), Charsets.UTF_8)
                }.getOrNull() ?: continue
                if (text.contains('[')) return text
            }
        }
        return ""
    }

    /** 手机号 + 密码登录（`/v9/login_by_pwd`，参数经 AES + RSA 加密）。 */
    suspend fun loginWithPassword(username: String, password: String): PlatformLoginResult = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val tempKey = randomLoginKey()
        val plain = JSONObject()
            .put("pwd", password)
            .put("code", "")
            .put("clienttime_ms", now)
            .toString()
        val body = JSONObject()
            .put("plat", 1)
            .put("support_multi", 1)
            .put("clienttime_ms", now)
            .put("t1", LOGIN_T1)
            .put("t2", LOGIN_T2)
            .put("t3", LOGIN_T3)
            .put("username", username.trim())
            .put("params", aesEncryptHex(plain, tempKey))
            .put("pk", rsaRawEncryptHex(JSONObject().put("clienttime_ms", now).put("key", tempKey).toString()))
            .toString()
        val resp = runCatching {
            loginPost(LOGIN_GATEWAY_ORIGIN, "/v9/login_by_pwd", body, mapOf("x-router" to "login.user.kugou.com"))
        }.getOrNull() ?: return@withContext PlatformLoginResult(false, "网络请求失败，请检查网络")
        parseLoginResponse(resp, tempKey, "密码登录")
    }

    /** 发送登录短信验证码（`/v7/send_mobile_code`）。 */
    suspend fun sendLoginSms(mobile: String): PlatformLoginResult = withContext(Dispatchers.IO) {
        val normalized = normalizePhone(mobile)
            ?: return@withContext PlatformLoginResult(false, "请输入 11 位手机号（纯数字，可带 +86）")
        val body = JSONObject()
            .put("businessid", 5)
            .put("mobile", normalized)
            .put("plat", 3)
            .toString()
        val resp = runCatching {
            loginPost(LOGIN_GATEWAY_ORIGIN, "/v7/send_mobile_code", body, mapOf("x-router" to "login.user.kugou.com"))
        }.getOrNull() ?: return@withContext PlatformLoginResult(false, "网络请求失败，请检查网络")
        val status = resp.optInt("status", -1)
        if (status == 1) {
            PlatformLoginResult(true, "验证码已发送，请查看手机短信")
        } else {
            PlatformLoginResult(false, kugouSmsSendErrorMessage(status, resp.optInt("error_code", 0), resp.optString("message")))
        }
    }

    /** 手机号 + 短信验证码登录（`/v7/login_by_verifycode`）。 */
    suspend fun loginWithSms(mobile: String, code: String): PlatformLoginResult = withContext(Dispatchers.IO) {
        val normalized = normalizePhone(mobile)
            ?: return@withContext PlatformLoginResult(false, "请输入 11 位手机号（纯数字，可带 +86）")
        val now = System.currentTimeMillis()
        val tempKey = randomLoginKey()
        val trimmed = normalized
        val plain = JSONObject().put("mobile", trimmed).put("code", code.trim()).toString()
        val body = JSONObject()
            .put("plat", 1)
            .put("support_multi", 1)
            .put("t1", 0)
            .put("t2", 0)
            .put("clienttime_ms", now)
            .put("mobile", maskLoginMobile(trimmed))
            .put("key", signParamsKey(now, appid, clientVer))
            .put("pk", rsaRawEncryptHex(JSONObject().put("clienttime_ms", now).put("key", tempKey).toString()))
            .put("params", aesEncryptHex(plain, tempKey))
            .put("t3", LOGIN_T3)
            .toString()
        val resp = runCatching {
            loginPost(
                LOGIN_RETRY_ORIGIN,
                "/v7/login_by_verifycode",
                body,
                mapOf("support-calm" to "1", "User-Agent" to LOGIN_SMS_UA),
            )
        }.getOrNull() ?: return@withContext PlatformLoginResult(false, "网络请求失败，请检查网络")
        parseLoginResponse(resp, tempKey, "验证码登录")
    }

    /** 登录接口统一出口：查询参数带 android 签名，JSON body 原样参与签名。 */
    private fun loginPost(origin: String, path: String, body: String, extraHeaders: Map<String, String>): JSONObject {
        val ts = (System.currentTimeMillis() / 1000L).toString()
        val params = linkedMapOf(
            "dfid" to dfid,
            "mid" to mid,
            "uuid" to "-",
            "appid" to appid.toString(),
            "clientver" to clientVer.toString(),
            "clienttime" to ts,
        )
        params["signature"] = signatureAndroidParams(params, body)
        val qs = params.entries.joinToString("&") { "${it.key}=${urlEnc(it.value)}" }
        val builder = Request.Builder()
            .url("$origin$path?$qs")
            .header("User-Agent", LOGIN_UA)
            .header("dfid", dfid)
            .header("mid", mid)
            .header("clienttime", ts)
            .header("kg-rc", "1")
            .header("kg-thash", "5d816a0")
            .header("kg-rec", "1")
            .header("kg-rf", "B9EDA08A64250DEFFBCADDEE00F8F25F")
        extraHeaders.forEach { (name, value) -> builder.header(name, value) }
        val request = builder.post(body.toRequestBody("application/json".toMediaType())).build()
        client.newCall(request).execute().use { res ->
            val raw = res.body?.string().orEmpty()
            return if (raw.trimStart().startsWith("{")) JSONObject(raw) else JSONObject()
        }
    }

    /** 解析登录响应：`status=1` 时凭据在 `data.secu_params`（AES 加密）或直接给出。 */
    private fun parseLoginResponse(resp: JSONObject, tempKey: String, label: String): PlatformLoginResult {
        val status = resp.optInt("status", -1)
        if (status != 1) {
            return PlatformLoginResult(false, kugouLoginErrorMessage(status, resp.optInt("error_code", 0), resp.optString("message")))
        }
        val data = resp.optJSONObject("data") ?: return PlatformLoginResult(false, "登录响应缺少凭据数据")
        val decrypted = data.optString("secu_params").takeIf { it.isNotBlank() }
            ?.let { runCatching { aesDecryptHex(it, tempKey) }.getOrNull() }
        val decryptedJson = decrypted?.takeIf { it.trimStart().startsWith("{") }
            ?.let { runCatching { JSONObject(it) }.getOrNull() }
        val token = data.optString("token")
            .ifBlank { decryptedJson?.optString("token").orEmpty() }
            .ifBlank { decrypted?.takeIf { decryptedJson == null }.orEmpty() }
        val userId = data.optLong("userid", 0L).takeIf { it > 0L }
            ?: decryptedJson?.optLong("userid", 0L)?.takeIf { it > 0L }
            ?: 0L
        if (token.isBlank() || userId <= 0L) return PlatformLoginResult(false, "登录成功但未取到凭据")
        val credential = "userid=$userId; token=$token; dfid=$dfid"
        setCredentialCookie(credential)
        return PlatformLoginResult(true, "${label}成功", credential)
    }

    suspend fun createQrLogin(): NeteaseQrSession = withContext(Dispatchers.IO) {
        val params = linkedMapOf(
            "appid" to "1001",
            "type" to "1",
            "plat" to "4",
            "qrcode_txt" to "https://h5.kugou.com/apps/loginQRCode/html/index.html?appid=$appid&",
            "srcappid" to srcAppId.toString(),
        )
        val obj = webGet(loginOrigin, "/v2/qrcode", params)
        val qrcode = obj.optJSONObject("data")?.optString("qrcode").orEmpty()
        require(qrcode.isNotEmpty()) { "酷狗获取二维码 key 失败" }
        NeteaseQrSession(
            unikey = qrcode,
            qrUrl = "https://h5.kugou.com/apps/loginQRCode/html/index.html?qrcode=$qrcode",
        )
    }

    suspend fun checkQrStatus(qrKey: String): NeteaseQrCheckResult = withContext(Dispatchers.IO) {
        val params = linkedMapOf(
            "plat" to "4",
            "appid" to appid.toString(),
            "srcappid" to srcAppId.toString(),
            "qrcode" to qrKey,
        )
        val obj = webGet(loginOrigin, "/v2/get_userinfo_qrcode", params)
        val data = obj.optJSONObject("data") ?: return@withContext NeteaseQrCheckResult(801, "等待扫码中...")
        val status = data.optInt("status", 1)
        when (status) {
            0 -> NeteaseQrCheckResult(800, "二维码已过期，点击刷新")
            1 -> NeteaseQrCheckResult(801, "请使用酷狗音乐 App 扫码确认")
            2 -> NeteaseQrCheckResult(802, "已扫码，请在手机端确认登录")
            4 -> {
                val tok = data.optString("token")
                val uid = data.optLong("userid", 0L)
                if (tok.isNotBlank() && uid > 0L) {
                    val cred = "userid=$uid; token=$tok; dfid=$dfid"
                    setCredentialCookie(cred)
                    NeteaseQrCheckResult(803, "酷狗登录成功", cred)
                } else {
                    NeteaseQrCheckResult(801, "等待扫码完成...")
                }
            }
            else -> NeteaseQrCheckResult(801, "扫码状态: $status")
        }
    }

    private fun androidGet(
        path: String,
        extraParams: Map<String, String>,
        extraHeaders: Map<String, String> = emptyMap(),
        overrideClientVer: Int = clientVer,
    ): JSONObject {
        val ts = (System.currentTimeMillis() / 1000L).toString()
        val all = linkedMapOf<String, String>()
        all["dfid"] = dfid
        all["mid"] = mid
        all["uuid"] = "-"
        all["appid"] = appid.toString()
        all["clientver"] = overrideClientVer.toString()
        all["clienttime"] = ts
        if (token.isNotBlank()) all["token"] = token
        if (userId > 0L) all["userid"] = userId.toString()
        all.putAll(extraParams)
        all["signature"] = signatureAndroidParams(all)

        val qs = all.entries.joinToString("&") { "${it.key}=${urlEnc(it.value)}" }
        val reqBuilder = Request.Builder()
            .url("$gatewayOrigin$path?$qs")
            .header("User-Agent", "Android15-1070-11083-46-0-DiscoveryDRADProtocol-wifi")
            .header("dfid", dfid)
            .header("mid", mid)
            .header("clienttime", ts)
            .header("kg-rc", "1")
            .header("kg-thash", "5d816a0")
            .header("kg-rec", "1")
        extraHeaders.forEach { (k, v) -> reqBuilder.header(k, v) }

        client.newCall(reqBuilder.build()).execute().use { res ->
            val raw = res.body?.string().orEmpty()
            return if (raw.trimStart().startsWith("{")) JSONObject(raw) else JSONObject()
        }
    }

    private fun webGet(origin: String, path: String, extraParams: Map<String, String>): JSONObject {
        val ts = System.currentTimeMillis().toString()
        val all = linkedMapOf<String, String>()
        all["dfid"] = dfid
        all["mid"] = mid
        all["uuid"] = "-"
        all["appid"] = appid.toString()
        all["clientver"] = clientVer.toString()
        all["clienttime"] = ts
        all.putAll(extraParams)
        all["signature"] = signatureWebParams(all)

        val qs = all.entries.joinToString("&") { "${it.key}=${urlEnc(it.value)}" }
        val req = Request.Builder()
            .url("$origin$path?$qs")
            .header("User-Agent", "Android15-1070-11083-46-0-DiscoveryDRADProtocol-wifi")
            .build()
        client.newCall(req).execute().use { res ->
            val raw = res.body?.string().orEmpty()
            return if (raw.trimStart().startsWith("{")) JSONObject(raw) else JSONObject()
        }
    }

    private fun parseRankSongs(arr: JSONArray): List<MusicTrack> {
        val out = ArrayList<MusicTrack>(arr.length())
        for (i in 0 until arr.length()) {
            val r = arr.optJSONObject(i) ?: continue
            val hash = r.optString("hash")
            if (hash.isBlank()) continue
            val filename = r.optString("filename")
            val splitIdx = filename.indexOf(" - ")
            val artist = if (splitIdx > 0) filename.substring(0, splitIdx).trim() else "酷狗音乐"
            val title = if (splitIdx > 0) filename.substring(splitIdx + 3).trim() else filename.ifBlank { "未知曲目" }
            val cover = normalizeCover(
                r.optJSONObject("trans_param")?.optString("union_cover").orEmpty()
                    .ifBlank { r.optString("album_sizable_cover") },
            )
            out += MusicTrack(
                id = hash,
                title = title,
                artist = artist,
                album = r.optString("remark").ifBlank { "酷狗排行榜" },
                albumId = r.optString("album_id"),
                coverUrl = cover,
                durationMs = r.optLong("duration", 0L) * 1000L,
                platform = MusicPlatform.KUGOU,
                albumAudioId = r.optString("album_audio_id"),
            )
        }
        return out
    }

    private fun parseGatewaySearchSongs(arr: JSONArray): List<MusicTrack> {
        val out = ArrayList<MusicTrack>(arr.length())
        for (i in 0 until arr.length()) {
            val r = arr.optJSONObject(i) ?: continue
            val hash = r.optString("FileHash")
            if (hash.isBlank()) continue
            val artist = r.optString("SingerName").replace("、", " / ").ifBlank { "酷狗音乐" }
            val rawName = r.optString("SongName").ifBlank { r.optString("FileName") }
            val cover = normalizeCover(
                r.optString("Image")
                    .ifBlank { r.optJSONObject("trans_param")?.optString("union_cover").orEmpty() },
            )
            out += MusicTrack(
                id = hash,
                title = rawName.ifBlank { "未命名曲目" },
                artist = artist,
                album = r.optString("AlbumName"),
                albumId = r.optString("AlbumID"),
                coverUrl = cover,
                durationMs = r.optLong("Duration", 0L) * 1000L,
                platform = MusicPlatform.KUGOU,
                albumAudioId = r.optString("MixSongID"),
                artistId = r.optString("SingerId").ifBlank { r.optString("singerid") },
            )
        }
        return out
    }

    private fun parseMobileCdnSongs(arr: JSONArray): List<MusicTrack> {
        val out = ArrayList<MusicTrack>(arr.length())
        for (i in 0 until arr.length()) {
            val r = arr.optJSONObject(i) ?: continue
            val hash = r.optString("hash")
            if (hash.isBlank()) continue
            out += MusicTrack(
                id = hash,
                title = r.optString("songname").ifBlank { r.optString("filename") },
                artist = r.optString("singername").replace("、", " / ").ifBlank { "酷狗音乐" },
                album = r.optString("album_name"),
                albumId = r.optString("album_id"),
                coverUrl = normalizeCover(r.optJSONObject("trans_param")?.optString("union_cover").orEmpty()),
                durationMs = r.optLong("duration", 0L) * 1000L,
                platform = MusicPlatform.KUGOU,
                albumAudioId = r.optString("album_audio_id"),
                artistId = r.optString("singerid").ifBlank { r.optString("SingerId") },
            )
        }
        return out
    }

    companion object {
        /**
         * 解析 mobilecdn 专辑检索结果。
         */
        fun parseMobileCdnAlbums(arr: JSONArray?): List<MusicAlbum> {
            if (arr == null) return emptyList()
            val out = ArrayList<MusicAlbum>(arr.length())
            for (i in 0 until arr.length()) {
                val r = arr.optJSONObject(i) ?: continue
                val id = r.optString("albumid")
                if (id.isBlank()) continue
                out += MusicAlbum(
                    id = id,
                    title = r.optString("albumname").ifBlank { "未命名专辑" },
                    artist = r.optString("singername").ifBlank { "未知艺术家" },
                    coverUrl = normalizeCover(r.optString("imgurl")),
                    platform = MusicPlatform.KUGOU,
                    trackCount = r.optInt("songcount", 0),
                    publishTimeMs = normalizePublishTime(r.optLong("publishtime", 0L)),
                )
            }
            return out
        }

        /**
         * 解析 mobilecdn 歌手检索结果（data 为扁平数组）。
         */
        fun parseMobileCdnArtists(arr: JSONArray?): List<MusicArtist> {
            if (arr == null) return emptyList()
            val out = ArrayList<MusicArtist>(arr.length())
            for (i in 0 until arr.length()) {
                val r = arr.optJSONObject(i) ?: continue
                val id = r.optString("singerid")
                if (id.isBlank()) continue
                out += MusicArtist(
                    id = id,
                    name = r.optString("singername").ifBlank { "未知歌手" },
                    coverUrl = normalizeCover(r.optString("imgurl")),
                    platform = MusicPlatform.KUGOU,
                    songCount = r.optInt("songcount", 0),
                    albumCount = r.optInt("albumcount", 0),
                )
            }
            return out
        }

        /**
         * 解析 mobilecdn 歌单（special）检索结果。
         */
        fun parseMobileCdnPlaylists(arr: JSONArray?): List<MusicPlaylistSummary> {
            if (arr == null) return emptyList()
            val out = ArrayList<MusicPlaylistSummary>(arr.length())
            for (i in 0 until arr.length()) {
                val r = arr.optJSONObject(i) ?: continue
                val id = r.optString("specialid")
                if (id.isBlank()) continue
                out += MusicPlaylistSummary(
                    id = id,
                    title = r.optString("specialname").ifBlank { "未命名歌单" },
                    creator = r.optString("singername").ifBlank { "酷狗音乐" },
                    coverUrl = normalizeCover(r.optString("imgurl")),
                    trackCount = r.optInt("songcount", 0),
                    platform = MusicPlatform.KUGOU,
                )
            }
            return out
        }

        /**
         * 解析 mobilecdn 专辑 / 歌单 / 歌手 曲目列表（只有 filename，格式为「歌手 - 歌名」）。
         */
        fun parseMobileCdnDetailSongs(arr: JSONArray?): List<MusicTrack> {
            if (arr == null) return emptyList()
            val out = ArrayList<MusicTrack>(arr.length())
            for (i in 0 until arr.length()) {
                val r = arr.optJSONObject(i) ?: continue
                val hash = r.optString("hash")
                if (hash.isBlank()) continue
                val fileName = r.optString("filename")
                val artistFromName = fileName.substringBefore(" - ")
                val titleFromName = fileName.substringAfter(" - ", fileName)
                out += MusicTrack(
                    id = hash,
                    title = r.optString("songname").ifBlank { titleFromName }.ifBlank { "未命名曲目" },
                    artist = r.optString("singername").ifBlank { artistFromName }.ifBlank { "酷狗音乐" },
                    album = r.optString("album_name"),
                    albumId = r.optString("album_id"),
                    coverUrl = normalizeCover(r.optJSONObject("trans_param")?.optString("union_cover").orEmpty()),
                    durationMs = r.optLong("duration", 0L) * 1000L,
                    platform = MusicPlatform.KUGOU,
                    albumAudioId = r.optString("album_audio_id"),
                )
            }
            return out
        }

        /**
         * 酷狗的发行时间多为秒级，这里统一换算成毫秒。
         */
        private fun normalizePublishTime(value: Long): Long {
            if (value <= 0L) return 0L
            return if (value < 100_000_000_000L) value * 1000L else value
        }

        private const val ANDROID_SALT = "OIlwieks28dk2k092lksi2UIkp"
        private const val WEB_SALT = "NVPh5oo715z5DIWAeQlhMDsWXXQV4hwt"
        private const val SONG_KEY_SALT = "57ae12eb6890223e355ccfcb74edf70d"

        fun signatureAndroidParams(params: Map<String, String>, data: String = ""): String {
            val joined = params.keys.sorted().joinToString("") { "$it=${params[it]}" }
            return md5Hex("$ANDROID_SALT$joined$data$ANDROID_SALT")
        }

        fun signatureWebParams(params: Map<String, String>, data: String = ""): String {
            val joined = params.keys.sorted().joinToString("") { "$it=${params[it]}" }
            return md5Hex("$WEB_SALT$joined$data$WEB_SALT")
        }

        fun signKey(hash: String, mid: String, userid: Long, appid: Int): String {
            return md5Hex("$hash$SONG_KEY_SALT$appid$mid$userid")
        }

        fun md5Hex(input: String): String {
            val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }

        /** 登录接口固定指纹串（与酷狗客户端一致）。 */
        private const val LOGIN_T1 =
            "562a6f12a6e803453647d16a08f5f0c2ff7eee692cba2ab74cc4c8ab47fc467561a7c6b586ce7dc46a63613b246737c03a1dc8f8d162d8ce1d2c71893d19f1d4b797685a4c6d3d81341cbde65e488c4829a9b4d42ef2df470eb102979fa5adcdd9b4eecfea8b909ff7599abeb49867640f10c3c70fc444effca9d15db44a9a6c907731e2bb0f22cd9b3536380169995693e5f0e2424e3378097d3813186e3fe96bbe7023808a0981b4e2b6135a76faac"
        private const val LOGIN_T2 =
            "31c4daf4cf480169ccea1cb7d4a209295865a9d2b788510301694db229b87807469ea0d41b4d4b9173c2151da7294aeebfc9738df154bbdf11a4e117bb5dff6a3af8ce5ce333e681c1f29a44038f27567d58992eb81283e080778ac77db1400fdf49b7cf7e26be2e5af4da7830cc3be4"
        private const val LOGIN_T3 = "MCwwLDAsMCwwLDAsMCwwLDA="
        private const val LOGIN_UA = "Android15-1070-11083-46-0-DiscoveryDRADProtocol-wifi"
        private const val LOGIN_SMS_UA = "Android16-1070-11440-130-0-LOGIN-wifi"
        private const val LOGIN_GATEWAY_ORIGIN = "https://gateway.kugou.com"
        private const val LOGIN_RETRY_ORIGIN = "https://loginserviceretry.kugou.com"
        private const val PUBLIC_RAS_KEY =
            "MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQDIAG7QOELSYoIJvTFJhMpe1s/gbjDJX51HBNnEl5HXqTW6lQ7LC8jr9fWZTwusknp+sVGzwd40MwP6U5yDE27M/X1+UR4tvOGOqp94TJtQ1EPnWGWXngpeIW5GxoQGao1rmYWAu6oi1z9XkChrsUdC6DJE5E221wf/4WLFxwAtRQIDAQAB"

        /** 登录参数加密用的随机 16 位小写 key。 */
        internal fun randomLoginKey(): String {
            val pool = "abcdefghijklmnopqrstuvwxyz0123456789"
            return (1..16).map { pool[Random.nextInt(pool.length)] }.joinToString("")
        }

        /** AES/CBC/PKCS7：key = md5(tempKey)，iv = key 末 16 字符，输出十六进制。 */
        internal fun aesEncryptHex(plain: String, tempKey: String): String {
            val cipher = loginAesCipher(Cipher.ENCRYPT_MODE, tempKey)
            val out = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            return out.joinToString("") { "%02x".format(it) }
        }

        /** 与 [aesEncryptHex] 对应的解密。 */
        internal fun aesDecryptHex(hex: String, tempKey: String): String {
            val cipher = loginAesCipher(Cipher.DECRYPT_MODE, tempKey)
            val bytes = ByteArray(hex.length / 2) { hex.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
            return String(cipher.doFinal(bytes), Charsets.UTF_8)
        }

        private fun loginAesCipher(mode: Int, tempKey: String): Cipher {
            val key = md5Hex(tempKey)
            val iv = key.substring(key.length - 16)
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(
                mode,
                SecretKeySpec(key.toByteArray(Charsets.UTF_8), "AES"),
                IvParameterSpec(iv.toByteArray(Charsets.UTF_8)),
            )
            return cipher
        }

        /** RSA 原始模幂：明文左对齐补零到密钥长度，输出定长十六进制（与酷狗客户端一致）。 */
        internal fun rsaRawEncryptHex(plain: String): String {
            val key = KeyFactory.getInstance("RSA")
                .generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(PUBLIC_RAS_KEY))) as RSAPublicKey
            val keyLength = (key.modulus.bitLength() + 7) / 8
            val data = plain.toByteArray(Charsets.UTF_8)
            require(data.size <= keyLength) { "登录参数超出 RSA 密钥长度" }
            val padded = ByteArray(keyLength)
            System.arraycopy(data, 0, padded, 0, data.size)
            val encrypted = BigInteger(1, padded).modPow(key.publicExponent, key.modulus)
            return encrypted.toString(16).padStart(keyLength * 2, '0').uppercase()
        }

        /** 登录 `key` 字段：md5(appid + 盐 + clientver + 毫秒时间戳)。 */
        internal fun signParamsKey(data: Long, appid: Int, clientver: Int): String =
            md5Hex("$appid$ANDROID_SALT$clientver$data")

        /** 验证码登录时上报的脱敏手机号：前 2 位 + ***** + 第 11 位。 */
        internal fun maskLoginMobile(mobile: String): String =
            if (mobile.length < 11) mobile else mobile.substring(0, 2) + "*****" + mobile.substring(10, 11)

        /** 酷狗登录失败文案：服务端 message 优先，其次按 error_code 提示，兜底带状态码。 */
        internal fun kugouLoginErrorMessage(status: Int, errorCode: Int, serverMessage: String): String = when {
            serverMessage.isNotBlank() -> serverMessage
            errorCode == 20006 || errorCode == 20010 -> "参数错误，请检查账号或密码"
            else -> "登录失败（status=$status，error_code=$errorCode），请检查账号或密码"
        }

        /** 酷狗验证码发送失败文案。 */
        internal fun kugouSmsSendErrorMessage(status: Int, errorCode: Int, serverMessage: String): String = when {
            serverMessage.isNotBlank() -> serverMessage
            errorCode == 20006 || errorCode == 20010 -> "验证码发送失败：请求参数被拒绝（错误码 $errorCode）"
            else -> "验证码发送失败（status=$status，error_code=$errorCode），请检查手机号"
        }

        private fun normalizeCover(raw: String): String {
            return raw.replace("{size}", "480").replace("http://", "https://")
        }

        private fun urlEnc(s: String): String = URLEncoder.encode(s, "UTF-8")
    }
}
