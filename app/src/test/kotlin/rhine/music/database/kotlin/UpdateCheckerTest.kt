package rhine.music.database.kotlin

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import rhine.music.database.kotlin.data.AppUpdateDownloader
import rhine.music.database.kotlin.data.DownloadResult
import rhine.music.database.kotlin.data.UpdateChecker
import java.io.File
import java.net.InetSocketAddress
import java.security.MessageDigest

class UpdateCheckerTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun fakeApkBytes(payload: String = "fake-apk-payload"): ByteArray =
        byteArrayOf(0x50, 0x4B, 0x03, 0x04) + payload.toByteArray(Charsets.UTF_8)

    @Test
    fun `parseGitHubReleaseJson prefers arm64 apk and reads digest sha256`() {
        val digestHex = "00fb3666608eb469c7c325969b3961b6be4bb88a947d4e52c5acdd4205caf325"
        val json = """
            {
              "tag_name": "V4.2",
              "name": "RMDKOTLIN V4.2",
              "draft": false,
              "published_at": "2026-12-29T04:47:18Z",
              "html_url": "https://github.com/fsxhtvgsdjh-maker/RhineMusicDatabase-for-android/releases/tag/V4.2",
              "body": "更新说明正文",
              "assets": [
                {
                  "name": "other-universal.apk",
                  "size": 100,
                  "browser_download_url": "https://example.com/other.apk"
                },
                {
                  "name": "RMDKOTLIN.V4.2-android-arm64-v8a-signed.apk",
                  "size": 30277588,
                  "digest": "sha256:$digestHex",
                  "browser_download_url": "https://github.com/fsxhtvgsdjh-maker/RhineMusicDatabase-for-android/releases/download/V4.2/RMDKOTLIN.V4.2-android-arm64-v8a-signed.apk"
                }
              ]
            }
        """.trimIndent()
        val info = UpdateChecker.parseGitHubReleaseJson(json)
        assertNotNull(info)
        assertEquals("V4.2", info!!.tagName)
        assertEquals("RMDKOTLIN.V4.2-android-arm64-v8a-signed.apk", info.apkAssetName)
        assertEquals(30277588L, info.apkSizeBytes)
        assertEquals(digestHex, info.expectedSha256)
        assertTrue(info.apkDownloadUrl!!.endsWith("arm64-v8a-signed.apk"))
    }

    @Test
    fun `parseGitHubReleaseJson falls back to body sha256 and skips drafts`() {
        val bodyHex = "34EA41C7AA537A24FF1311FFC9969B684D58E3D0C81D96F4C2DE6E5B95F27B7E"
        val json = """
            {
              "tag_name": "V4.3",
              "draft": false,
              "body": "校验\nSHA-256: $bodyHex",
              "assets": [
                { "name": "app.apk", "size": 1234, "browser_download_url": "https://example.com/app.apk" }
              ]
            }
        """.trimIndent()
        val parsed = UpdateChecker.parseGitHubReleaseJson(json)
        assertNotNull(parsed)
        assertEquals(bodyHex.lowercase(), parsed!!.expectedSha256)

        val draftJson = """{ "tag_name": "V9.9", "draft": true, "assets": [] }"""
        assertNull(UpdateChecker.parseGitHubReleaseJson(draftJson))
    }

    @Test
    fun `parseGitHubReleaseJson accepts shortened release apk filename`() {
        val digestHex = "9212c75c536784b0118e46fc2785bfc47e355e9c05b0552292db97857b304731"
        val json = """
            {
              "tag_name": "V4.7",
              "name": "RMDKOTLIN V4.7",
              "draft": false,
              "published_at": "2026-12-30T12:15:00Z",
              "html_url": "https://github.com/fsxhtvgsdjh-maker/RhineMusicDatabase-for-android/releases/tag/V4.7",
              "body": "精简安装包文件名",
              "assets": [
                {
                  "name": "RMDKOTLIN-V4.7.apk",
                  "size": 30854161,
                  "digest": "sha256:$digestHex",
                  "browser_download_url": "https://github.com/fsxhtvgsdjh-maker/RhineMusicDatabase-for-android/releases/download/V4.7/RMDKOTLIN-V4.7.apk"
                }
              ]
            }
        """.trimIndent()
        val info = UpdateChecker.parseGitHubReleaseJson(json)
        assertNotNull(info)
        assertEquals("V4.7", info!!.tagName)
        assertEquals("RMDKOTLIN-V4.7.apk", info.apkAssetName)
        assertEquals(30854161L, info.apkSizeBytes)
        assertEquals(digestHex, info.expectedSha256)
        assertEquals(
            "https://github.com/fsxhtvgsdjh-maker/RhineMusicDatabase-for-android/releases/download/V4.7/RMDKOTLIN-V4.7.apk",
            info.apkDownloadUrl,
        )
    }

    @Test
    fun `buildDownloadCandidates adds mirrors only for github urls when enabled`() {
        val gh = "https://github.com/owner/repo/releases/download/V4.2/app.apk"
        val withMirrors = UpdateChecker.buildDownloadCandidates(gh, useMirrorFallback = true)
        assertEquals(3, withMirrors.size)
        assertEquals("GitHub 直连", withMirrors[0].label)
        assertEquals(gh, withMirrors[0].url)
        assertTrue(withMirrors[1].url.endsWith(gh))
        assertTrue(withMirrors[2].url.endsWith(gh))

        val directOnly = UpdateChecker.buildDownloadCandidates(gh, useMirrorFallback = false)
        assertEquals(1, directOnly.size)

        val nonGh = UpdateChecker.buildDownloadCandidates("https://example.com/app.apk", useMirrorFallback = true)
        assertEquals(1, nonGh.size)
    }

    @Test
    fun `downloadApk succeeds cleans stale apks and reuses verified cache`() = runBlocking {
        val data = fakeApkBytes("ok-release-v43")
        val hash = sha256Hex(data)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        var hits = 0
        server.createContext("/ok.apk") { ex ->
            hits++
            ex.sendResponseHeaders(200, data.size.toLong())
            ex.responseBody.use { it.write(data) }
        }
        server.start()
        try {
            val dir = tempFolder.newFolder("updates")
            val stale = File(dir, "old.apk").apply { writeBytes(fakeApkBytes("stale")) }
            val url = "http://127.0.0.1:${server.address.port}/ok.apk"
            var progressCalls = 0
            var verifyingCalled = false
            val first = AppUpdateDownloader.downloadApk(
                targetDir = dir,
                fileName = "../evil/new.apk",
                candidates = listOf(UpdateChecker.DownloadCandidate("Local", url)),
                expectedSizeBytes = data.size.toLong(),
                expectedSha256 = hash,
                onProgress = { _, _, _, _ -> progressCalls++ },
                onVerifying = { verifyingCalled = true },
            )
            assertTrue(first is DownloadResult.Success)
            val ok = first as DownloadResult.Success
            assertFalse(ok.reusedCache)
            assertEquals("new.apk", ok.file.name)
            assertEquals(hash, ok.sha256)
            assertTrue(verifyingCalled)
            assertTrue(progressCalls >= 1)
            assertFalse("过期 APK 应被清理", stale.exists())
            assertEquals(1, hits)

            val second = AppUpdateDownloader.downloadApk(
                targetDir = dir,
                fileName = "new.apk",
                candidates = listOf(UpdateChecker.DownloadCandidate("Local", url)),
                expectedSizeBytes = data.size.toLong(),
                expectedSha256 = hash,
            )
            assertTrue(second is DownloadResult.Success)
            assertTrue((second as DownloadResult.Success).reusedCache)
            assertEquals("命中缓存不应再次请求网络", 1, hits)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `downloadApk falls back when first mirror returns html or bad sha256`() = runBlocking {
        val good = fakeApkBytes("good-mirror-data")
        val goodHash = sha256Hex(good)
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/html") { ex ->
            val html = "<html><body>Mirror Error</body></html>".toByteArray(Charsets.UTF_8)
            ex.sendResponseHeaders(200, html.size.toLong())
            ex.responseBody.use { it.write(html) }
        }
        server.createContext("/badsha") { ex ->
            val bad = fakeApkBytes("corrupted-bytes")
            ex.sendResponseHeaders(200, bad.size.toLong())
            ex.responseBody.use { it.write(bad) }
        }
        server.createContext("/good") { ex ->
            ex.sendResponseHeaders(200, good.size.toLong())
            ex.responseBody.use { it.write(good) }
        }
        server.start()
        try {
            val port = server.address.port
            val dir = tempFolder.newFolder("updates_fb")
            val result = AppUpdateDownloader.downloadApk(
                targetDir = dir,
                fileName = "app.apk",
                candidates = listOf(
                    UpdateChecker.DownloadCandidate("NodeHTML", "http://127.0.0.1:$port/html"),
                    UpdateChecker.DownloadCandidate("NodeBadSha", "http://127.0.0.1:$port/badsha"),
                    UpdateChecker.DownloadCandidate("NodeGood", "http://127.0.0.1:$port/good"),
                ),
                expectedSizeBytes = good.size.toLong(),
                expectedSha256 = goodHash,
            )
            assertTrue(result is DownloadResult.Success)
            val ok = result as DownloadResult.Success
            assertEquals("NodeGood", ok.sourceLabel)
            assertEquals(goodHash, ok.sha256)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `downloadApk deletes part file and returns failure when all candidates fail`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/bad") { ex ->
            val bad = fakeApkBytes("wrong")
            ex.sendResponseHeaders(200, bad.size.toLong())
            ex.responseBody.use { it.write(bad) }
        }
        server.start()
        try {
            val port = server.address.port
            val dir = tempFolder.newFolder("updates_fail")
            val result = AppUpdateDownloader.downloadApk(
                targetDir = dir,
                fileName = "fail.apk",
                candidates = listOf(
                    UpdateChecker.DownloadCandidate("Bad", "http://127.0.0.1:$port/bad"),
                ),
                expectedSha256 = "0".repeat(64),
            )
            assertTrue(result is DownloadResult.Failure)
            assertFalse(File(dir, "fail.apk.part").exists())
            assertFalse(File(dir, "fail.apk").exists())
        } finally {
            server.stop(0)
        }
    }
}
