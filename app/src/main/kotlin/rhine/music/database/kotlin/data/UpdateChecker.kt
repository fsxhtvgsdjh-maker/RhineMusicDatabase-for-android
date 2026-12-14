package rhine.music.database.kotlin.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 原项目版本检查：读取 GitHub Releases 的 Atom 订阅（无需 API token，不受 api.github.com 限流影响）。
 */
object UpdateChecker {

    data class ReleaseInfo(
        val tagName: String,
        val title: String,
        val publishedAt: String,
        val htmlUrl: String,
    )

    private val http: OkHttpClient by lazy { OkHttpClient() }

    private val ENTRY = Regex("<entry>(.*?)</entry>", RegexOption.DOT_MATCHES_ALL)
    private val ID = Regex("<id>[^<]*/([^</]+)</id>")
    private val UPDATED = Regex("<updated>([^<]+)</updated>")
    private val LINK = Regex("<link[^>]*href=\"([^\"]+)\"")
    private val TITLE = Regex("<title>([^<]*)</title>")

    /**
     * @param repo 形如 "owner/name" 的 GitHub 仓库。
     * @return 最新一条 Release；网络或解析失败时返回 null。
     */
    suspend fun fetchLatestRelease(repo: String): ReleaseInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val url = "https://github.com/$repo/releases.atom"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "RhineMusicDatabase-Android")
                .header("Accept", "application/atom+xml")
                .build()
            val body = http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@runCatching null
                response.body?.string().orEmpty()
            }
            parseAtom(body)
        }.getOrNull()
    }

    internal fun parseAtom(body: String): ReleaseInfo? {
        if (body.isBlank()) return null
        val entry = ENTRY.find(body)?.groupValues?.getOrNull(1) ?: return null
        val tag = ID.find(entry)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        if (tag.isBlank()) return null
        return ReleaseInfo(
            tagName = tag,
            title = TITLE.find(entry)?.groupValues?.getOrNull(1)?.trim().orEmpty(),
            publishedAt = UPDATED.find(entry)?.groupValues?.getOrNull(1)?.trim().orEmpty(),
            htmlUrl = LINK.find(entry)?.groupValues?.getOrNull(1)?.trim().orEmpty(),
        )
    }
}
