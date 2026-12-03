package rhine.music.database.kotlin.protocol

import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * 纯 Kotlin 酷狗音乐协议客户端（对标 Rhine-Plugin-Market plugins/kugou/plugin.cjs）。
 * 实现 Android/Web 参数 MD5 签名、signKey 音轨校验、gateway/mobilecdn 双路搜索、榜单拉取、试听/正式播放、LRC 歌词与二维码登录。
 */
class KugouApiClient(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build(),
) {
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

    suspend fun searchSongs(keyword: String, limit: Int = 30): List<MusicTrack> = withContext(Dispatchers.IO) {
        val q = keyword.trim()
        if (q.isEmpty()) return@withContext emptyList()

        // 1. 主路由：gateway.kugou.com/v2/search/song（Android 参数签名）
        val gatewayTracks = runCatching {
            val params = linkedMapOf(
                "keyword" to q,
                "page" to "1",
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
        if (gatewayTracks.isNotEmpty()) return@withContext gatewayTracks

        // 2. 备用路由：mobilecdn 公开检索接口
        val fallbackUrl = "http://mobilecdn.kugou.com/api/v3/search/song?keyword=${urlEnc(q)}&page=1&pagesize=$limit"
        val req = Request.Builder().url(fallbackUrl).build()
        val raw = runCatching { client.newCall(req).execute().use { it.body?.string().orEmpty() } }.getOrDefault("")
        val arr = runCatching { JSONObject(raw).optJSONObject("data")?.optJSONArray("info") }.getOrNull()
            ?: return@withContext emptyList()
        parseMobileCdnSongs(arr)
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
            ResolvedPlaybackSource(
                streamUrl = resolvedUrl,
                coverUrl = resolvedCover,
                albumName = track.album,
                lrcText = lrc,
                qualityTag = tag,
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
            )
        }
        return out
    }

    companion object {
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

        private fun normalizeCover(raw: String): String {
            return raw.replace("{size}", "480").replace("http://", "https://")
        }

        private fun urlEnc(s: String): String = URLEncoder.encode(s, "UTF-8")
    }
}
