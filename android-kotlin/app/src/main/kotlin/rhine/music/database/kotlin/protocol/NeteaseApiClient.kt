package rhine.music.database.kotlin.protocol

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
import java.util.UUID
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
) {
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

    suspend fun fetchUserPlaylists(uid: Long, limit: Int = 40): List<MusicPlaylistSummary> = withContext(Dispatchers.IO) {
        if (uid <= 0L) return@withContext emptyList()
        val resp = weapiPost(
            "/api/user/playlist",
            JSONObject().put("uid", uid).put("limit", limit).put("offset", 0).put("includeVideo", false),
        )
        val arr = resp.optJSONArray("playlist") ?: return@withContext emptyList()
        val out = ArrayList<MusicPlaylistSummary>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val creatorName = item.optJSONObject("creator")?.optString("nickname").orEmpty()
            out += MusicPlaylistSummary(
                id = item.optLong("id").toString(),
                title = item.optString("name"),
                creator = creatorName,
                coverUrl = item.optString("coverImgUrl"),
                trackCount = item.optInt("trackCount", 0),
                platform = MusicPlatform.NETEASE,
            )
        }
        out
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

    suspend fun fetchLikedSongs(uid: Long): List<MusicTrack> = withContext(Dispatchers.IO) {
        if (uid <= 0L) return@withContext emptyList()
        val resp = weapiPost("/api/song/like/get", JSONObject().put("uid", uid))
        val ids = resp.optJSONArray("ids") ?: return@withContext emptyList()
        val idList = ArrayList<String>()
        for (i in 0 until minOf(40, ids.length())) {
            idList += ids.optLong(i).toString()
        }
        if (idList.isEmpty()) return@withContext emptyList()
        fetchSongDetails(idList)
    }

    suspend fun fetchPlaylistTracks(playlistId: String): List<MusicTrack> = withContext(Dispatchers.IO) {
        val resp = weapiPost(
            "/api/v6/playlist/detail",
            JSONObject().put("id", playlistId).put("n", 1000).put("s", 8),
        )
        val playlist = resp.optJSONObject("playlist") ?: return@withContext emptyList()
        val directTracks = playlist.optJSONArray("tracks")?.let { parseSongArray(it) }.orEmpty()
        val trackIds = playlist.optJSONArray("trackIds")
        if (trackIds == null || trackIds.length() <= directTracks.size) {
            return@withContext directTracks
        }
        val extraIds = ArrayList<String>()
        for (i in directTracks.size until minOf(50, trackIds.length())) {
            val tid = trackIds.optJSONObject(i)?.optLong("id", 0L) ?: 0L
            if (tid > 0L) extraIds += tid.toString()
        }
        if (extraIds.isEmpty()) return@withContext directTracks
        directTracks + fetchSongDetails(extraIds)
    }

    suspend fun fetchSongDetails(ids: List<String>): List<MusicTrack> = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext emptyList()
        val cArray = ids.joinToString(prefix = "[", postfix = "]") { """{"id":$it}""" }
        val resp = weapiPost("/api/v3/song/detail", JSONObject().put("c", cArray))
        val songs = resp.optJSONArray("songs") ?: return@withContext emptyList()
        parseSongArray(songs)
    }

    suspend fun searchSongs(keywords: String, limit: Int = 35): List<MusicTrack> = withContext(Dispatchers.IO) {
        val query = keywords.trim()
        if (query.isEmpty()) return@withContext emptyList()
        val payload = JSONObject()
            .put("s", query)
            .put("type", 1)
            .put("limit", limit)
            .put("offset", 0)
            .put("total", true)

        val pcResp = runCatching { eapiPost("/api/cloudsearch/pc", payload) }.getOrNull()
        val pcSongs = pcResp?.optJSONObject("result")?.optJSONArray("songs")
        if (pcSongs != null && pcSongs.length() > 0) {
            return@withContext parseSongArray(pcSongs)
        }

        val searchResp = runCatching { eapiPost("/api/search/get", payload) }.getOrNull()
        val searchSongsArr = searchResp?.optJSONObject("result")?.optJSONArray("songs")
        if (searchSongsArr != null && searchSongsArr.length() > 0) {
            val basic = parseSongArray(searchSongsArr)
            val ids = basic.map { it.id }.take(25)
            val detailed = runCatching { fetchSongDetails(ids) }.getOrDefault(emptyList())
            return@withContext if (detailed.isNotEmpty()) detailed else basic
        }
        emptyList()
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
                streamUrl = "https://music.163.com/song/media/outer/url?id=${track.id}.mp3"
                tag = "OUTER MP3"
            }

            val lrc = runCatching { fetchLyrics(track.id) }.getOrDefault("")
            ResolvedPlaybackSource(
                streamUrl = streamUrl,
                coverUrl = track.coverUrl,
                albumName = track.album,
                lrcText = lrc,
                qualityTag = tag,
            )
        }

    suspend fun fetchLyrics(songId: String): String = withContext(Dispatchers.IO) {
        val resp = weapiPost(
            "/api/song/lyric",
            JSONObject()
                .put("id", songId)
                .put("tv", -1)
                .put("lv", -1)
                .put("rv", -1)
                .put("kv", -1),
        )
        resp.optJSONObject("lrc")?.optString("lyric").orEmpty()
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
