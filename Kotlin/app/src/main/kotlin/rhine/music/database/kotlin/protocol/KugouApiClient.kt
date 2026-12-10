package rhine.music.database.kotlin.protocol

import android.content.Context
import android.util.Log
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
    context: Context? = null,
) : MusicSource {
    override val platform: MusicPlatform = MusicPlatform.KUGOU

    private val gatewayOrigin = "https://gateway.kugou.com"
    private val loginOrigin = "https://login-user.kugou.com"
    private val appid = 1005
    private val srcAppId = 2919
    private val clientVer = 20489

    /**
     * 设备指纹与登录 Cookie 必须跨启动保持：酷狗把账号态绑在这套指纹上，
     * 指纹每次启动都换（或不带 Cookie），云歌单接口就会判参数错误。
     *
     * [FINGERPRINT_VERSION]：mid 算法与插件对齐后，旧指纹（guid/dfid/cookie）必须作废，
     * 否则 dfid 与新 mid 不匹配，云歌单接口依旧回 30227。
     */
    private val devicePrefs = context?.getSharedPreferences("rhine_kugou_device", Context.MODE_PRIVATE)
        ?.also { prefs ->
            if (prefs.getInt("fingerprint_version", 0) != FINGERPRINT_VERSION) {
                prefs.edit().clear().putInt("fingerprint_version", FINGERPRINT_VERSION).apply()
            }
        }

    /** 插件的 getGuid()：带连字符的随机 UUID（8-4-4-4-12）。 */
    private val guid: String = devicePrefs?.getString("guid", null)
        ?: UUID.randomUUID().toString().also {
            devicePrefs?.edit()?.putString("guid", it)?.apply()
        }

    /**
     * 插件的 KUGOU_API_MID = calculateMid(md5(guid))：
     * 把 md5 的 32 位十六进制当作 **128 位无符号大整数**、转成十进制字符串（最长 39 位）。
     *
     * 之前这里直接发 md5 十六进制，云歌单接口（`/v7/get_all_list` 等）会回 `error_code=30227`
     * ——mid 同时出现在 query 与请求头里，服务端校验它的格式。
     */
    private val mid: String = BigInteger(md5Hex(guid), 16).toString()

    private var dfid: String = devicePrefs?.getString("dfid", null) ?: "-"
    private var sessionCookie: String = devicePrefs?.getString("cookie", null).orEmpty()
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
        parsed["dfid"]?.takeIf { it.isNotBlank() && it != "-" }?.let {
            dfid = it
            devicePrefs?.edit()?.putString("dfid", it)?.apply()
        }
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

    /** 酷狗账号云歌单条目：自建 / 收藏，取歌用 `listid`（与公开歌单的 `specialid` 不是一套 id）。 */
    data class CloudPlaylist(
        val listId: String,
        val name: String,
        val count: Int,
        val coverUrl: String,
        val collected: Boolean,
        /** 收藏副本对应的原歌单 global_collection_id（自建歌单为空）。 */
        val originId: String = "",
        /** 官方「我喜欢」歌单（is_def=2），服务端不允许删除。 */
        val favorite: Boolean = false,
    )

    /**
     * 账号云歌单（自建 + 收藏）：`/v7/get_all_list`（type=2）。
     *
     * 酷狗的「我的歌单 / 收藏歌单」走云歌单体系（listid），和公开歌单（specialid，mobilecdn）不是一套 id，
     * 混用就会出现「歌单列得出来、歌曲取不到 / 对不上」。
     *
     * 请求形态与插件 `module/user_playlist.js` 逐项对齐：明文 body + android 签名、
     * `plat/userid/token` 进 query、`x-router: cloudlist.service.kugou.com`（**必须带**）。
     * 列表在 `data.info` 里，超过一页要翻页取全。
     */
    suspend fun fetchCloudPlaylists(): List<CloudPlaylist> = withContext(Dispatchers.IO) {
        if (!hasCredential()) return@withContext emptyList()
        ensureDeviceId()
        val out = LinkedHashMap<String, CloudPlaylist>()
        var page = 1
        while (page <= CLOUD_PLAYLIST_MAX_PAGES) {
            val body = JSONObject()
                .put("userid", userId)
                .put("token", token)
                .put("total_ver", 979)
                .put("type", 2)
                .put("page", page)
                .put("pagesize", CLOUD_PLAYLIST_PAGE_SIZE)
                .toString()
            val resp = runCatching {
                loginPost(
                    CLOUD_LIST_ORIGIN,
                    "/v7/get_all_list",
                    body,
                    mapOf("x-router" to "cloudlist.service.kugou.com"),
                    extraQuery = mapOf("plat" to "1", "userid" to userId.toString(), "token" to token),
                )
            }.getOrElse {
                Log.i("RhineKugou", "cloudPlaylists EX=${it.javaClass.simpleName}: ${it.message}")
                break
            }
            val rows = parseCloudPlaylists(resp)
            Log.i(
                "RhineKugou",
                "cloudPlaylists page=$page status=${resp.optInt("status", -1)} code=${resp.optInt("error_code", 0)} rows=${rows.size}",
            )
            if (rows.isEmpty()) break
            val before = out.size
            rows.forEach { out[it.listId] = it }
            if (rows.size < CLOUD_PLAYLIST_PAGE_SIZE || out.size == before) break
            page++
        }
        out.values.toList()
    }

    /** 云歌单内的曲目：`/v4/get_list_all_file_v3`（按 listid，翻页取全）。 */
    suspend fun fetchCloudPlaylistTracks(listId: String): List<MusicTrack> = withContext(Dispatchers.IO) {
        if (!hasCredential()) return@withContext emptyList()
        ensureDeviceId()
        val out = ArrayList<MusicTrack>()
        val seen = HashSet<String>()
        var page = 1
        while (page <= CLOUD_TRACK_MAX_PAGES) {
            val body = JSONObject()
                .put("listid", listId)
                .put("userid", userId)
                .put("type", 0)
                .put("page", page)
                .put("pagesize", CLOUD_TRACK_PAGE_SIZE)
                .put("area_code", 1)
                .put("allplatform", 1)
                .put("show_cover", 1)
                .put("token", token)
                .toString()
            val resp = runCatching {
                loginPost(
                    CLOUD_LIST_ORIGIN,
                    "/v4/get_list_all_file_v3",
                    body,
                    mapOf("x-router" to "cloudlist.service.kugou.com"),
                    // 插件这条接口的 query 只有默认参数 + userid/token，**不带 plat**。
                    extraQuery = mapOf("userid" to userId.toString(), "token" to token),
                )
            }.getOrElse {
                Log.i("RhineKugou", "cloudTracks EX=${it.javaClass.simpleName}: ${it.message}")
                break
            }
            val rows = parseCloudTracks(resp)
            Log.i(
                "RhineKugou",
                "cloudTracks list=$listId page=$page status=${resp.optInt("status", -1)} code=${resp.optInt("error_code", 0)} rows=${rows.size}",
            )
            if (rows.isEmpty()) break
            val before = out.size
            rows.forEach { if (seen.add(it.id)) out += it }
            if (rows.size < CLOUD_TRACK_PAGE_SIZE || out.size == before) break
            page++
        }
        out
    }

    /**
     * 收藏公开歌单：先取源歌单信息，再以 type=1 复制一份进云歌单（对标插件 playlist_subscribe）。
     *
     * 源歌单信息走 `/pubsongs/v2/get_other_list_file_nofilt`（`data.list_info`），
     * 新建请求的 query 只有默认参数 + userid/token（type=1 不带 last_time / last_area）。
     */
    suspend fun subscribeCloudPlaylist(globalId: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!hasCredential()) return@withContext Result.failure(IllegalStateException("请先登录酷狗音乐"))
        val id = globalId.trim()
        if (id.isBlank()) return@withContext Result.failure(IllegalArgumentException("歌单 id 无效"))
        ensureDeviceId()
        val detail = runCatching {
            androidGet(
                "/pubsongs/v2/get_other_list_file_nofilt",
                mapOf(
                    "area_code" to "1",
                    "begin_idx" to "0",
                    "plat" to "1",
                    "type" to "1",
                    "mode" to "1",
                    "personal_switch" to "1",
                    "extend_fields" to "abtags,hot_cmt,popularization",
                    "pagesize" to "1",
                    "global_collection_id" to id,
                ),
            )
        }.getOrElse { return@withContext Result.failure(IllegalStateException("网络请求失败：${it.message}")) }
        val info = detail.optJSONObject("data")?.optJSONObject("list_info")
            ?: return@withContext Result.failure(
                IllegalStateException("未取到歌单信息（error_code=${detail.optInt("error_code", 0)}）"),
            )
        val name = info.optString("name")
        val createUserId = info.optLong("list_create_userid", 0L)
        val createListId = info.optLong("list_create_listid", 0L)
        if (name.isBlank() || createUserId <= 0L || createListId <= 0L) {
            return@withContext Result.failure(
                IllegalStateException("歌单信息不完整（error_code=${detail.optInt("error_code", 0)}）"),
            )
        }
        val body = JSONObject()
            .put("userid", userId)
            .put("token", token)
            .put("total_ver", 0)
            .put("name", name)
            .put("type", 1)
            .put("source", info.optInt("source", 1))
            .put("list_create_userid", createUserId)
            .put("list_create_listid", createListId)
            .put("list_create_gid", info.optString("list_create_gid").ifBlank { id })
            .put("from_shupinmv", 0)
            .toString()
        val resp = runCatching {
            loginPost(
                CLOUD_LIST_ORIGIN,
                "/cloudlist.service/v5/add_list",
                body,
                emptyMap(),
                extraQuery = mapOf("userid" to userId.toString(), "token" to token),
            )
        }.getOrElse { return@withContext Result.failure(IllegalStateException("网络请求失败：${it.message}")) }
        Log.i("RhineKugou", "subscribe status=${resp.optInt("status", -1)} code=${resp.optInt("error_code", 0)}")
        if (resp.optInt("status", 1) != 1) {
            return@withContext Result.failure(
                IllegalStateException(
                    resp.optString("message").ifBlank { "收藏失败（error_code=${resp.optInt("error_code", 0)}）" },
                ),
            )
        }
        Result.success(Unit)
    }

    /** 新建歌单（`/cloudlist.service/v5/add_list`，type=0）。 */
    suspend fun createCloudPlaylist(name: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!hasCredential()) return@withContext Result.failure(IllegalStateException("请先登录酷狗音乐"))
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return@withContext Result.failure(IllegalArgumentException("歌单名为空"))
        val body = JSONObject()
            .put("userid", userId)
            .put("token", token)
            .put("total_ver", 0)
            .put("name", trimmed)
            .put("type", 0)
            .put("source", 1)
            .put("is_pri", 0)
            .put("from_shupinmv", 0)
            .toString()
        val clienttime = System.currentTimeMillis() / 1000L
        val resp = runCatching {
            loginPost(
                CLOUD_LIST_ORIGIN,
                "/cloudlist.service/v5/add_list",
                body,
                emptyMap(),
                extraQuery = mapOf(
                    "last_time" to clienttime.toString(),
                    "last_area" to "gztx",
                    "userid" to userId.toString(),
                    "token" to token,
                ),
            )
        }.getOrElse { return@withContext Result.failure(IllegalStateException("网络请求失败：${it.message}")) }
        Log.i("RhineKugou", "createCloud status=${resp.optInt("status", -1)} code=${resp.optInt("error_code", 0)}")
        if (resp.optInt("status", 1) != 1) {
            return@withContext Result.failure(
                IllegalStateException(resp.optString("message").ifBlank { "新建歌单失败（error_code=${resp.optInt("error_code", 0)}）" }),
            )
        }
        Result.success(Unit)
    }

    /**
     * 删除歌单 / 取消收藏（`/v2/delete_list`；type=1 取消收藏，type=0 删除自建）。
     *
     * 这条接口和 get_all_list 一样走 **android 签名**，但 body 是云歌单 AES 的 Base64 密文，
     * 且 query 要带 `last_area/last_time/key`（对标插件 playlist_del，之前用无签名 cloudRequest 会失败）。
     */
    suspend fun deleteCloudPlaylist(listId: String, type: Int): Result<Unit> = withContext(Dispatchers.IO) {
        if (!hasCredential()) return@withContext Result.failure(IllegalStateException("请先登录酷狗音乐"))
        val id = listId.trim().toLongOrNull()
            ?: return@withContext Result.failure(IllegalArgumentException("歌单 id 无效"))
        ensureDeviceId()
        val resp = runCatching {
            deleteListRequest(JSONObject().put("listid", id).put("total_ver", 0).put("type", type))
        }.getOrElse { return@withContext Result.failure(IllegalStateException("网络请求失败：${it.message}")) }
        Log.i("RhineKugou", "deleteCloud status=${resp.optInt("status", -1)} code=${resp.optInt("error_code", 0)}")
        if (resp.optInt("status", 1) != 1) {
            return@withContext Result.failure(
                IllegalStateException(resp.optString("message").ifBlank { "删除歌单失败（error_code=${resp.optInt("error_code", 0)}）" }),
            )
        }
        Result.success(Unit)
    }

    /**
     * 注册设备拿真实 dfid：`userservice.kugou.com/risk/v3/r_register_dev`。
     *
     * 云歌单接口（用户歌单 / 歌单曲目）对 dfid 敏感，一直用占位 "-" 会被判参数错误（30227），
     * 所以第一次调云歌单前先注册一次设备。响应体用同一把歌单 AES 解密。
     */
    private suspend fun ensureDeviceId() {
        if (dfid != "-") return
        val alphabet = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"
        val aes = (1..6).map { alphabet[Random.nextInt(alphabet.length)] }.joinToString("")
        val digest = md5Hex(aes)
        val aesKey = digest.substring(0, 16)
        val aesIv = digest.substring(16, 32)
        val deviceInfo = JSONObject()
            .put("availableRamSize", 4983533568L)
            .put("availableRomSize", 48114719L)
            .put("availableSDSize", 48114717L)
            .put("basebandVer", "")
            .put("batteryLevel", 100)
            .put("batteryStatus", 3)
            .put("brand", "Xiaomi")
            .put("buildSerial", "unknown")
            .put("device", "marble")
            .put("imei", guid)
            .put("imsi", "")
            .put("manufacturer", "Xiaomi")
            .put("uuid", guid)
            .put("accelerometer", false)
            .put("accelerometerValue", "")
            .put("gravity", false)
            .put("gravityValue", "")
            .put("gyroscope", false)
            .put("gyroscopeValue", "")
            .put("light", false)
            .put("lightValue", "")
            .put("magnetic", false)
            .put("magneticValue", "")
            .put("orientation", false)
            .put("orientationValue", "")
            .put("pressure", false)
            .put("pressureValue", "")
            .put("step_counter", false)
            .put("step_counterValue", "")
            .put("temperature", false)
            .put("temperatureValue", "")
            .toString()
        val cipherText = aesCbcEncryptBase64(aesKey, aesIv, deviceInfo)
        val p = rsaPkcs1EncryptHex(JSONObject().put("aes", aes).put("uid", userId).put("token", token).toString())
        val ts = (System.currentTimeMillis() / 1000L).toString()
        val params = linkedMapOf(
            "dfid" to dfid,
            "mid" to mid,
            "uuid" to "-",
            "appid" to appid.toString(),
            "clientver" to clientVer.toString(),
            "clienttime" to ts,
            "part" to "1",
            "platid" to "1",
            "p" to p,
        )
        params["signature"] = signatureAndroidParams(params, cipherText)
        val qs = params.entries.joinToString("&") { "${it.key}=${urlEnc(it.value)}" }
        val request = Request.Builder()
            .url("$USER_SERVICE_ORIGIN/risk/v3/r_register_dev?$qs")
            .header("User-Agent", LOGIN_UA)
            .header("dfid", dfid)
            .header("mid", mid)
            .header("clienttime", ts)
            .header("kg-rc", "1")
            .header("kg-thash", "5d816a0")
            .header("kg-rec", "1")
            .header("kg-rf", "B9EDA08A64250DEFFBCADDEE00F8F25F")
            .post(cipherText.toRequestBody("application/json".toMediaType()))
            .build()
        val bytes = runCatching {
            client.newCall(request).execute().use { it.body?.bytes() ?: ByteArray(0) }
        }.getOrDefault(ByteArray(0))
        if (bytes.isEmpty()) return
        val text = if (bytes[0].toInt().toChar() == '{') {
            String(bytes, Charsets.UTF_8)
        } else {
            aesCbcDecryptBytes(aesKey, aesIv, bytes)
        }
        Log.i("RhineKugou", "registerDev ok=${runCatching { JSONObject(text).optInt("status", -1) }.getOrDefault(-2)}")
        val obj = runCatching { JSONObject(text) }.getOrNull() ?: return
        val data = obj.optJSONObject("data") ?: obj
        val newDfid = data.optString("dfid").ifBlank { obj.optString("dfid") }
        if (newDfid.isNotBlank() && newDfid != "-") {
            dfid = newDfid
            devicePrefs?.edit()?.putString("dfid", newDfid)?.apply()
        }
    }

    /**
     * 云歌单请求（cloudlist 加密协议）：请求体歌单 AES 加密，查询带 `key` 签名与 `p`（RSA 会话串），
     * 响应体同用该 AES 解密。网关入口 + `x-router: cloudlist.service.kugou.com`。
     */
    private fun cloudRequest(path: String, dataMap: JSONObject): JSONObject {
        val alphabet = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"
        val aes = (1..6).map { alphabet[Random.nextInt(alphabet.length)] }.joinToString("")
        val digest = md5Hex(aes)
        val aesKey = digest.substring(0, 16)
        val aesIv = digest.substring(16, 32)
        val clienttime = System.currentTimeMillis() / 1000L
        val key = md5Hex("$appid$CLOUD_APPKEY$clientVer$clienttime")
        val portrait = rsaPkcs1EncryptHex(
            JSONObject().put("aes", aes).put("uid", userId).put("token", token).toString(),
        ).uppercase()
        val params = linkedMapOf(
            "appid" to appid.toString(),
            "clientver" to clientVer.toString(),
            "mid" to mid,
            "clienttime" to clienttime.toString(),
            "key" to key,
            "dfid" to dfid,
            "p" to portrait,
        )
        val qs = params.entries.joinToString("&") { "${it.key}=${urlEnc(it.value)}" }
        val body = aesCbcEncryptBytes(aesKey, aesIv, dataMap.toString())
        val request = Request.Builder()
            .url("$CLOUD_LIST_ORIGIN$path?$qs")
            .header("x-router", "cloudlist.service.kugou.com")
            .header("dfid", dfid)
            .header("clienttime", clienttime.toString())
            .header("mid", mid)
            .header("kg-rc", "1")
            .header("kg-thash", "5d816a0")
            .header("kg-rec", "1")
            .header("kg-rf", "B9EDA08A64250DEFFBCADDEE00F8F25F")
            .apply { if (sessionCookie.isNotBlank()) header("Cookie", sessionCookie) }
            .post(body.toRequestBody("application/json;charset=utf-8".toMediaType()))
            .build()
        client.newCall(request).execute().use { res ->
            val bytes = res.body?.bytes() ?: ByteArray(0)
            val text = if (bytes.isNotEmpty() && bytes[0].toInt().toChar() == '{') {
                String(bytes, Charsets.UTF_8)
            } else {
                aesCbcDecryptBytes(aesKey, aesIv, bytes)
            }
            return if (text.trimStart().startsWith("{")) JSONObject(text) else JSONObject()
        }
    }

    /**
     * `/v2/delete_list` 专用请求：android 签名 + 云歌单 AES 会话。
     *
     * 与 [cloudRequest] 的差异（对标插件 playlist_del）：body 为 AES 的 **Base64 字符串**、
     * query 额外带 `last_area:"gztx"` / `last_time` / `key`（signParamsKey），并按合并后的参数签名。
     */
    private fun deleteListRequest(dataMap: JSONObject): JSONObject {
        val alphabet = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"
        val aes = (1..6).map { alphabet[Random.nextInt(alphabet.length)] }.joinToString("").lowercase()
        val digest = md5Hex(aes)
        val aesKey = digest.substring(0, 16)
        val aesIv = digest.substring(16, 32)
        val clienttime = System.currentTimeMillis() / 1000L
        // signParamsKey：md5(appid + appkey + clientver + clienttime)
        val key = md5Hex("$appid$CLOUD_APPKEY$clientVer$clienttime").lowercase()
        val portrait = rsaPkcs1EncryptHex(
            JSONObject().put("aes", aes).put("uid", userId).put("token", token).toString(),
        ).uppercase()
        val bodyText = Base64.getEncoder().encodeToString(
            aesCbcEncryptBytes(aesKey, aesIv, dataMap.toString()),
        )
        val params = linkedMapOf(
            "dfid" to dfid,
            "mid" to mid,
            "uuid" to "-",
            "appid" to appid.toString(),
            "clientver" to clientVer.toString(),
            "clienttime" to clienttime.toString(),
            "key" to key,
            "last_area" to "gztx",
            "last_time" to clienttime.toString(),
            "p" to portrait,
        )
        if (token.isNotBlank()) params["token"] = token
        if (userId > 0L) params["userid"] = userId.toString()
        params["signature"] = signatureAndroidParams(params, bodyText)
        val qs = params.entries.joinToString("&") { "${it.key}=${urlEnc(it.value)}" }
        val request = Request.Builder()
            .url("$CLOUD_LIST_ORIGIN/v2/delete_list?$qs")
            .header("x-router", "cloudlist.service.kugou.com")
            .header("dfid", dfid)
            .header("clienttime", clienttime.toString())
            .header("mid", mid)
            .header("kg-rc", "1")
            .header("kg-thash", "5d816a0")
            .header("kg-rec", "1")
            .header("kg-rf", "B9EDA08A64250DEFFBCADDEE00F8F25F")
            .header("User-Agent", LOGIN_UA)
            .apply { if (sessionCookie.isNotBlank()) header("Cookie", sessionCookie) }
            .post(bodyText.toRequestBody("application/json;charset=utf-8".toMediaType()))
            .build()
        client.newCall(request).execute().use { res ->
            val bytes = res.body?.bytes() ?: ByteArray(0)
            val text = if (bytes.isNotEmpty() && bytes[0].toInt().toChar() == '{') {
                String(bytes, Charsets.UTF_8)
            } else {
                aesCbcDecryptBytes(aesKey, aesIv, bytes)
            }
            return if (text.trimStart().startsWith("{")) JSONObject(text) else JSONObject()
        }
    }

    /** AES/CBC/PKCS7 加密（云歌单请求体，输出原始字节）。 */
    private fun aesCbcEncryptBytes(key: String, iv: String, plain: String): ByteArray {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(key.toByteArray(Charsets.UTF_8), "AES"),
            IvParameterSpec(iv.toByteArray(Charsets.UTF_8)),
        )
        return cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
    }

    /** AES/CBC/PKCS7 加密（Base64 输出）：设备注册请求体用。 */
    private fun aesCbcEncryptBase64(key: String, iv: String, plain: String): String {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(key.toByteArray(Charsets.UTF_8), "AES"),
            IvParameterSpec(iv.toByteArray(Charsets.UTF_8)),
        )
        return Base64.getEncoder().encodeToString(cipher.doFinal(plain.toByteArray(Charsets.UTF_8)))
    }

    /** AES/CBC/PKCS7 解密（云歌单响应体）。 */
    private fun aesCbcDecryptBytes(key: String, iv: String, cipherBytes: ByteArray): String {
        if (cipherBytes.isEmpty()) return ""
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(key.toByteArray(Charsets.UTF_8), "AES"),
            IvParameterSpec(iv.toByteArray(Charsets.UTF_8)),
        )
        return runCatching { String(cipher.doFinal(cipherBytes), Charsets.UTF_8) }.getOrDefault("")
    }

    /** RSA/ECB/PKCS1Padding 加密（云歌单 `p` 字段，十六进制）。 */
    private fun rsaPkcs1EncryptHex(plain: String): String {
        val key = KeyFactory.getInstance("RSA")
            .generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(PUBLIC_RAS_KEY))) as RSAPublicKey
        val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        return cipher.doFinal(plain.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    }

    private fun parseCloudPlaylists(resp: JSONObject): List<CloudPlaylist> {
        val data = resp.optJSONObject("data")
        val arr = data?.optJSONArray("info")
            ?: data?.optJSONArray("lists")
            ?: data?.optJSONArray("list")
            ?: resp.optJSONArray("list")
            ?: return emptyList()
        val out = ArrayList<CloudPlaylist>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val listId = firstNonBlank(item.optString("listid"), item.optString("list_id"))
            if (listId.isBlank()) continue
            val type = item.optInt("type", 0)
            out += CloudPlaylist(
                listId = listId,
                name = firstNonBlank(
                    item.optString("specialname"),
                    item.optString("listname"),
                    item.optString("list_name"),
                    item.optString("name"),
                ),
                count = firstPositive(
                    item.optInt("count", 0),
                    item.optInt("songcount", 0),
                    item.optInt("song_count", 0),
                ),
                coverUrl = normalizeCover(
                    firstNonBlank(
                        item.optString("sizable_cover"),
                        item.optString("cover"),
                        item.optString("imgurl"),
                        item.optString("img_cover"),
                        item.optString("flexible_cover"),
                        item.optString("pic"),
                        item.optString("img"),
                    ),
                ),
                collected = type == 1,
                originId = if (type == 1) {
                    firstNonBlank(
                        item.optString("list_create_gid"),
                        item.optString("parent_global_collection_id"),
                        item.optString("global_collection_id"),
                    )
                } else {
                    ""
                },
                favorite = item.optInt("is_def", 0) == 2,
            )
        }
        return out
    }

    private fun parseCloudTracks(resp: JSONObject): List<MusicTrack> {
        val data = resp.optJSONObject("data")
        val arr = resp.optJSONArray("data")
            ?: data?.optJSONArray("songs")
            ?: data?.optJSONArray("songlist")
            ?: data?.optJSONArray("info")
            ?: data?.optJSONArray("files")
            ?: return emptyList()
        val out = ArrayList<MusicTrack>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            parseCloudTrackRow(item)?.let { out += it }
        }
        return out
    }

    private fun parseCloudTrackRow(item: JSONObject): MusicTrack? {
        val audio = item.optJSONObject("audio_info")
        val base = item.optJSONObject("base")
        val album = item.optJSONObject("album_info") ?: item.optJSONObject("albuminfo")
        val hash = firstNonBlank(
            item.optString("hash"),
            item.optString("FileHash"),
            audio?.optString("hash").orEmpty(),
            audio?.optString("hash_128").orEmpty(),
        )
        if (hash.isBlank()) return null
        val title = firstNonBlank(
            item.optString("songname"),
            item.optString("audio_name"),
            base?.optString("audio_name").orEmpty(),
            item.optString("remark"),
            item.optString("SongName"),
            item.optString("filename"),
            item.optString("FileName"),
            item.optString("name"),
        )
        val artist = firstNonBlank(
            joinAuthors(item.optJSONArray("authors") ?: item.optJSONArray("singerinfo")),
            item.optString("author_name"),
            item.optString("singername"),
            item.optString("SingerName"),
            item.optString("singer"),
            item.optString("nickname"),
        )
        val durationMs = firstPositiveLong(
            item.optLong("timelen", 0L),
            item.optLong("timelength", 0L),
            audio?.optLong("duration", 0L) ?: 0L,
            audio?.optLong("duration_128", 0L) ?: 0L,
            audio?.optLong("timelength", 0L) ?: 0L,
            audio?.optLong("timelength_128", 0L) ?: 0L,
        ).takeIf { it > 0L }
            ?: firstPositiveLong(item.optLong("Duration", 0L), item.optLong("time_length", 0L)) * 1000L
        return MusicTrack(
            id = hash,
            title = title.ifBlank { "未命名曲目" },
            artist = artist.ifBlank { "酷狗音乐" },
            album = firstNonBlank(
                album?.optString("album_name").orEmpty(),
                album?.optString("name").orEmpty(),
                item.optString("album_name"),
                item.optString("albumname"),
                item.optString("AlbumName"),
            ),
            albumId = firstNonBlank(
                item.optString("album_id"),
                item.optString("albumid"),
                base?.optString("album_id").orEmpty(),
                item.optString("AlbumID"),
                album?.optString("id").orEmpty(),
            ),
            coverUrl = normalizeCover(
                firstNonBlank(
                    item.optString("sizable_cover"),
                    item.optString("cover"),
                    item.optString("imgurl"),
                    item.optString("img_cover"),
                    item.optString("flexible_cover"),
                    item.optString("pic"),
                    item.optString("img"),
                    item.optString("Image"),
                    item.optJSONObject("trans_param")?.optString("union_cover").orEmpty(),
                    album?.optString("sizable_cover").orEmpty(),
                    album?.optString("cover").orEmpty(),
                ),
            ),
            durationMs = durationMs,
            platform = MusicPlatform.KUGOU,
            albumAudioId = firstNonBlank(
                item.optString("album_audio_id"),
                base?.optString("album_audio_id").orEmpty(),
                item.optString("mixsongid"),
                item.optString("MixSongID"),
                item.optString("add_mixsongid"),
            ),
        )
    }

    private fun joinAuthors(arr: JSONArray?): String {
        if (arr == null) return ""
        val names = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val entry = arr.optJSONObject(i) ?: continue
            val author = entry.optJSONObject("base") ?: entry
            val name = firstNonBlank(author.optString("author_name"), author.optString("name"), author.optString("AuthorName"))
            if (name.isNotBlank()) names += name
        }
        return names.joinToString(" / ")
    }

    private fun firstNonBlank(vararg values: String): String =
        values.firstOrNull { it.isNotBlank() }.orEmpty()

    private fun firstPositive(vararg values: Int): Int = values.firstOrNull { it > 0 } ?: 0

    private fun firstPositiveLong(vararg values: Long): Long = values.firstOrNull { it > 0L } ?: 0L

    /**
     * 歌单（special）内的曲目。
     */
    override suspend fun fetchPlaylistTracks(playlistId: String): List<MusicTrack> =
        fetchPublicPlaylistTracks(playlistId, "")

    /** 公开歌单取轨：id 可能是 global_collection_id，取轨要回到 specialid。 */
    suspend fun fetchPublicPlaylistTracks(globalId: String, specialId: String): List<MusicTrack> =
        withContext(Dispatchers.IO) {
            val id = specialId.trim().ifBlank { globalId.trim() }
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
    private fun loginPost(
        origin: String,
        path: String,
        body: String,
        extraHeaders: Map<String, String>,
        extraQuery: Map<String, String> = emptyMap(),
    ): JSONObject {
        val ts = (System.currentTimeMillis() / 1000L).toString()
        val params = linkedMapOf(
            "dfid" to dfid,
            "mid" to mid,
            "uuid" to "-",
            "appid" to appid.toString(),
            "clientver" to clientVer.toString(),
            "clienttime" to ts,
        )
        params.putAll(extraQuery)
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
        if (sessionCookie.isNotBlank()) builder.header("Cookie", sessionCookie)
        extraHeaders.forEach { (name, value) -> builder.header(name, value) }
        val request = builder.post(body.toRequestBody("application/json".toMediaType())).build()
        client.newCall(request).execute().use { res ->
            val raw = res.body?.string().orEmpty()
            if (!raw.trimStart().startsWith("{")) {
                Log.i("RhineKugou", "loginPost $path -> HTTP ${res.code} ${raw.take(300)}")
                return JSONObject()
            }
            return JSONObject(raw)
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
        if (sessionCookie.isNotBlank()) reqBuilder.header("Cookie", sessionCookie)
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
            captureSessionCookie(res)
            val raw = res.body?.string().orEmpty()
            return if (raw.trimStart().startsWith("{")) JSONObject(raw) else JSONObject()
        }
    }

    /** 登录响应里的 Set-Cookie 要留存：云歌单接口靠它认会话（与 Qt 插件同款做法）。 */
    private fun unusedMarker(): Unit = Unit

/** 占位：登录响应里的 Set-Cookie 要留���：云歌单接口靠它认会话（与 Qt 插件同款做法）。 */
    private fun captureSessionCookie(res: okhttp3.Response) {
        val pairs = res.headers("Set-Cookie").mapNotNull { line ->
            val kv = line.substringBefore(';').trim()
            if (kv.contains('=')) kv else null
        }
        if (pairs.isEmpty()) return
        sessionCookie = pairs.joinToString("; ")
        devicePrefs?.edit()?.putString("cookie", sessionCookie)?.apply()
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
         *
         * id 存 `gid`（global_collection_id）：收藏歌单时云歌单里的副本就是按它匹配的；
         * 取轨仍要 specialid，单独放在 [MusicPlaylistSummary.specialId]。
         */
        fun parseMobileCdnPlaylists(arr: JSONArray?): List<MusicPlaylistSummary> {
            if (arr == null) return emptyList()
            val out = ArrayList<MusicPlaylistSummary>(arr.length())
            for (i in 0 until arr.length()) {
                val r = arr.optJSONObject(i) ?: continue
                val specialId = r.optString("specialid")
                if (specialId.isBlank()) continue
                val gid = r.optString("gid").ifBlank { r.optString("global_collection_id") }
                out += MusicPlaylistSummary(
                    id = gid.ifBlank { specialId },
                    title = r.optString("specialname").ifBlank { "未命名歌单" },
                    creator = r.optString("singername").ifBlank { r.optString("nickname") }.ifBlank { "酷狗音乐" },
                    coverUrl = normalizeCover(r.optString("imgurl")),
                    trackCount = r.optInt("songcount", 0),
                    platform = MusicPlatform.KUGOU,
                    specialId = specialId,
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

        /** 云歌单翻页：列表 30 条一页（与插件一致），曲目 100 条一页。 */
        private const val CLOUD_PLAYLIST_PAGE_SIZE = 30
        private const val CLOUD_PLAYLIST_MAX_PAGES = 20
        private const val CLOUD_TRACK_PAGE_SIZE = 100
        private const val CLOUD_TRACK_MAX_PAGES = 20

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
        /**
         * 云歌单服务：直接连 cloudlist.service.kugou.com 会因证书只覆盖 `*.kugou.com`（一段）而主机名校验失败，
         * 因此走网关 gateway.kugou.com + `x-router` 转发（与登录同一套路）。
         */
        private const val CLOUD_LIST_ORIGIN = "https://gateway.kugou.com"

        /**
         * 设备指纹版本：mid 改成插件的十进制大整数编码后，旧 guid/dfid/cookie 全部作废，
         * 启动时清一次 `rhine_kugou_device`，强制重新注册设备（并让旧登录 Cookie 失效）。
         */
        private const val FINGERPRINT_VERSION = 2

        /** 设备注册服务（拿真实 dfid）。 */
        private const val USER_SERVICE_ORIGIN = "https://userservice.kugou.com"

        /** 云歌单协议的内置 appkey（与普通 android 签名的盐不同）。 */
        private const val CLOUD_APPKEY = "OIlwieks28dk2k092lksi2UIkp"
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
