package rhine.music.database.kotlin.protocol

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import java.util.concurrent.ConcurrentHashMap
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * 纯 Kotlin Android 本地音乐扫描器（替代 Qt/C++ LocalMusicStore）。
 * 使用 MediaStore.Audio.Media 读取本机音轨，并通过专辑 ID 与内嵌 ID3 标签提取封面；
 * 同时合并应用私有目录 imported_audio 下通过「导入本地音频」复制进来的文件。
 */
class LocalMediaScanner(private val context: Context) : MusicSource {
    override val platform: MusicPlatform = MusicPlatform.LOCAL

    /** 最近一次扫描结果，供 [search] 在本地过滤。 */
    @Volatile
    private var lastScan: List<MusicTrack> = emptyList()

    /** 一次导入的结果汇总。 */
    data class ImportSummary(val imported: Int, val failed: Int, val failedNames: List<String> = emptyList())

    suspend fun scanTracks(limit: Int = 200): List<MusicTrack> = withContext(Dispatchers.IO) {
        // 先列导入到应用私有目录的本地音频（最近导入的在前），再追加 MediaStore 扫描结果。
        val result = ArrayList<MusicTrack>()
        result += scanImportedTracks()
        var mediaCount = 0
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        val sortOrder = "${MediaStore.Audio.Media.DATE_ADDED} DESC"

        runCatching {
            context.contentResolver.query(
                collection,
                projection,
                selection,
                null,
                sortOrder,
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)

                while (cursor.moveToNext() && mediaCount < limit) {
                    val id = cursor.getLong(idCol)
                    val title = cursor.getString(titleCol).orEmpty().ifBlank { "未知曲目 #$id" }
                    val artistRaw = cursor.getString(artistCol).orEmpty()
                    val artist = if (artistRaw.isBlank() || artistRaw == "<unknown>") "本地音乐" else artistRaw
                    val album = cursor.getString(albumCol).orEmpty()
                    val albumId = cursor.getLong(albumIdCol)
                    val durationMs = cursor.getLong(durationCol).coerceAtLeast(0L)
                    val contentUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)

                    result += MusicTrack(
                        id = id.toString(),
                        title = title,
                        artist = artist,
                        album = album.ifBlank { "本地设备" },
                        albumId = albumId.toString(),
                        coverUrl = "",
                        durationMs = durationMs,
                        platform = MusicPlatform.LOCAL,
                        directAudioUrl = contentUri.toString(),
                        localCoverSongId = id,
                    )
                    mediaCount++
                }
            }
        }
        lastScan = result
        result
    }

    private fun importedDir(): File =
        File(context.applicationContext.filesDir, IMPORT_DIR_NAME).also {
            if (!it.isDirectory) it.mkdirs()
        }

    private data class CachedImportedTrack(
        val length: Long,
        val lastModified: Long,
        val track: MusicTrack,
    )

    private val importedMetaCache = ConcurrentHashMap<String, CachedImportedTrack>()

    private fun scanImportedTracks(): List<MusicTrack> {
        val files = runCatching {
            importedDir().listFiles { file -> file.isFile && !file.name.startsWith(".") }
        }.getOrNull() ?: run {
            importedMetaCache.clear()
            return emptyList()
        }
        val activeNames = HashSet<String>(files.size)
        val result = files
            .sortedWith(compareByDescending<File> { it.lastModified() }.thenBy { it.name })
            .map { file ->
                activeNames += file.name
                val length = file.length()
                val lastModified = file.lastModified()
                val cached = importedMetaCache[file.name]
                if (cached != null && cached.length == length && cached.lastModified == lastModified) {
                    cached.track
                } else {
                    val track = importedTrackFor(file)
                    importedMetaCache[file.name] = CachedImportedTrack(length, lastModified, track)
                    track
                }
            }
        importedMetaCache.keys.retainAll(activeNames)
        return result
    }

    private fun importedTrackFor(file: File): MusicTrack {
        var title = ""
        var artist = ""
        var album = ""
        var durationMs = 0L
        runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(file.absolutePath)
                title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty().trim()
                artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty().trim()
                album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM).orEmpty().trim()
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            } finally {
                runCatching { retriever.release() }
            }
        }
        return MusicTrack(
            id = importIdFor(file.name),
            title = title.ifBlank { file.nameWithoutExtension.ifBlank { "未知曲目" } },
            artist = if (artist.isBlank() || artist == "<unknown>") "本地音乐" else artist,
            album = album.ifBlank { "本地设备" },
            albumId = "",
            coverUrl = "",
            durationMs = durationMs.coerceAtLeast(0L),
            platform = MusicPlatform.LOCAL,
            directAudioUrl = Uri.fromFile(file).toString(),
            localCoverSongId = -1L,
        )
    }

    /**
     * 把系统文件选择器选中的音频复制进应用私有目录（[IMPORT_DIR_NAME]）。
     * 逐个复制后用 MediaMetadataRetriever 验证可解析，非音频文件直接丢弃；不改动原文件，
     * 不需要存储权限。完成后重新 [scanTracks] 即可出现在本地音乐列表里。
     */
    suspend fun importAudio(
        uris: List<Uri>,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): ImportSummary = withContext(Dispatchers.IO) {
        val dir = importedDir()
        val failedNames = ArrayList<String>()
        var imported = 0
        uris.forEachIndexed { index, uri ->
            onProgress(index, uris.size)
            val ok = runCatching { importOne(uri, dir) }.getOrDefault(false)
            if (ok) {
                imported++
            } else {
                failedNames += runCatching { displayNameOf(uri) }.getOrNull()?.takeIf { it.isNotBlank() }
                    ?: uri.lastPathSegment?.substringAfterLast('/').orEmpty().ifBlank { "未知文件" }
            }
        }
        onProgress(uris.size, uris.size)
        ImportSummary(imported = imported, failed = failedNames.size, failedNames = failedNames)
    }

    private fun importOne(uri: Uri, dir: File): Boolean {
        val resolver = context.contentResolver
        val displayName = displayNameOf(uri)
        val mime = runCatching { resolver.getType(uri) }.getOrNull()
        val fileName = sanitizeAudioFileName(displayName ?: uri.lastPathSegment, mime)
        val target = uniqueImportFile(dir, fileName)
        val temp = File(dir, ".${target.name}.part")
        try {
            val copied = runCatching {
                resolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(temp).use { out -> input.copyTo(out, 128 * 1024) }
                    true
                } ?: false
            }.getOrDefault(false)
            if (!copied || temp.length() <= 0L) return false
            // 验证能按音频解析；无音轨（如纯视频文件）或损坏文件会在这里被拒绝。
            val retriever = MediaMetadataRetriever()
            val isValidAudio = try {
                retriever.setDataSource(temp.absolutePath)
                val hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
                val hasVideo = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)
                val durationRaw = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                isValidAudioMetadata(hasAudio, hasVideo, durationRaw)
            } finally {
                runCatching { retriever.release() }
            }
            if (!isValidAudio) return false
            if (target.exists()) return false
            if (!temp.renameTo(target)) {
                try {
                    temp.copyTo(target, overwrite = false)
                } catch (t: Throwable) {
                    // 复制失败时不要留下半截文件被下次扫描当成曲目。
                    if (target.exists()) runCatching { target.delete() }
                    throw t
                }
            }
            return target.isFile && target.length() > 0L
        } finally {
            if (temp.exists()) runCatching { temp.delete() }
        }
    }

    private fun displayNameOf(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()

    /**
     * 在最近一次扫描到的本地曲目里检索（曲名 / 艺术家 / 专辑，大小写不敏感）。
     */
    override suspend fun search(
        query: String,
        type: SearchType,
        page: Int,
        pageSize: Int,
    ): SearchResult = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isEmpty()) return@withContext SearchResult(type = type, page = page, pageSize = pageSize)
        val matched = lastScan.filter { track ->
            track.title.contains(q, ignoreCase = true) ||
                track.artist.contains(q, ignoreCase = true) ||
                track.album.contains(q, ignoreCase = true)
        }
        val offset = (page - 1).coerceAtLeast(0) * pageSize
        val pageItems = matched.drop(offset).take(pageSize)
        SearchResult(
            type = type,
            tracks = pageItems,
            page = page,
            pageSize = pageSize,
            total = matched.size,
        )
    }

    /**
     * 本地音乐没有歌单，返回空列表。
     */
    override suspend fun fetchPlaylistTracks(playlistId: String): List<MusicTrack> = withContext(Dispatchers.IO) {
        emptyList()
    }

    /**
     * 本地音乐没有专辑接口，返回空列表。
     */
    override suspend fun fetchAlbumTracks(albumId: String): List<MusicTrack> = withContext(Dispatchers.IO) {
        emptyList()
    }

    /**
     * 本地音乐没有歌手接口，返回空结果。
     */
    override suspend fun fetchArtistSongs(
        artistId: String,
        page: Int,
        pageSize: Int,
    ): SearchResult = withContext(Dispatchers.IO) {
        SearchResult(type = SearchType.SONG, page = page, pageSize = pageSize)
    }

    /**
     * 本地音乐没有歌手专辑接口，返回空结果。
     */
    override suspend fun fetchArtistAlbums(
        artistId: String,
        page: Int,
        pageSize: Int,
    ): SearchResult = withContext(Dispatchers.IO) {
        SearchResult(type = SearchType.ALBUM, page = page, pageSize = pageSize)
    }

    /**
     * 本地音乐没有评论，返回空列表。
     */
    override suspend fun fetchComments(
        trackId: String,
        hot: Boolean,
        page: Int,
        pageSize: Int,
    ): List<MusicComment> = withContext(Dispatchers.IO) {
        emptyList()
    }

    suspend fun loadEmbeddedCover(songId: Long, albumId: String, directAudioUrl: String = ""): Bitmap? = withContext(Dispatchers.IO) {
        if (songId <= 0L) {
            // 导入到应用私有目录的曲目：localCoverSongId 为 -1，直接从 file:// 音频里取内嵌封面。
            return@withContext loadEmbeddedCoverFromUri(directAudioUrl)
        }
        val songUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, songId)
        runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, songUri)
                val embedded = retriever.embeddedPicture
                if (embedded != null && embedded.isNotEmpty()) {
                    return@withContext decodeSampledBitmap(embedded)
                }
            } finally {
                runCatching { retriever.release() }
            }
        }

        val parsedAlbumId = albumId.toLongOrNull() ?: return@withContext null
        val albumArtUri = ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), parsedAlbumId)
        runCatching {
            context.contentResolver.openInputStream(albumArtUri)?.use { stream ->
                val bytes = stream.readBytes()
                if (bytes.isNotEmpty()) decodeSampledBitmap(bytes) else null
            }
        }.getOrNull()
    }

    private fun loadEmbeddedCoverFromUri(url: String): Bitmap? {
        if (url.isBlank()) return null
        return runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, Uri.parse(url))
                val embedded = retriever.embeddedPicture
                if (embedded != null && embedded.isNotEmpty()) {
                    decodeSampledBitmap(embedded)
                } else {
                    null
                }
            } finally {
                runCatching { retriever.release() }
            }
        }.getOrNull()
    }

    private fun decodeSampledBitmap(bytes: ByteArray, maxDim: Int = COVER_MAX_DIM): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val sample = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
        return BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample },
        )
    }

    companion object {
        /** 导入音频在应用私有目录下的子目录。 */
        const val IMPORT_DIR_NAME = "imported_audio"
        /** 导入曲目 id 前缀，避免与 MediaStore 的数字 id 冲突。 */
        const val IMPORT_ID_PREFIX = "imp-"
        /** 本地封面降采样目标边长（与网络封面一致，避免高分嵌图占用几十 MB 内存）。 */
        const val COVER_MAX_DIM = 512

        internal fun isValidAudioMetadata(hasAudio: String?, hasVideo: String?, durationRaw: String?): Boolean {
            if (hasAudio != null) return hasAudio.equals("yes", ignoreCase = true)
            if (hasVideo != null && hasVideo.equals("yes", ignoreCase = true)) return false
            val durationMs = durationRaw?.toLongOrNull() ?: 0L
            return durationMs > 0L
        }

        internal fun calculateInSampleSize(width: Int, height: Int, maxDim: Int): Int {
            if (width <= 0 || height <= 0 || maxDim <= 0) return 1
            var sample = 1
            while (width / sample > maxDim * 2 || height / sample > maxDim * 2) {
                sample *= 2
            }
            return sample
        }

        private val INVALID_NAME_CHARS = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")
        private val MULTI_SPACE = Regex("\\s+")

        /** 把选择器返回的显示名清洗成单层、无非法字符的文件名；缺少扩展名时按 MIME 补一个。 */
        internal fun sanitizeAudioFileName(rawName: String?, mimeType: String? = null): String {
            val leaf = rawName.orEmpty().substringAfterLast('/').substringAfterLast('\\')
            val cleaned = leaf
                .replace(INVALID_NAME_CHARS, "_")
                .replace(MULTI_SPACE, " ")
                .trim()
                .trim('.')
                .ifBlank { "audio" }
            val dot = cleaned.lastIndexOf('.')
            if (dot > 0 && dot < cleaned.length - 1) {
                val base = cleaned.substring(0, dot).trim().take(96).ifBlank { "audio" }
                val ext = cleaned.substring(dot + 1).lowercase().filter { it.isLetterOrDigit() }.take(8)
                if (ext.isNotBlank()) return "$base.$ext"
            }
            val base = if (dot > 0) cleaned.substring(0, dot).take(96).ifBlank { "audio" } else cleaned.take(96)
            val guessedExt = extensionForMime(mimeType)
            return if (guessedExt.isBlank()) base else "$base.$guessedExt"
        }

        private fun extensionForMime(mime: String?): String = when (mime?.lowercase()?.substringBefore(';')?.trim()) {
            "audio/mpeg", "audio/mp3", "audio/x-mpeg" -> "mp3"
            "audio/flac", "audio/x-flac" -> "flac"
            "audio/mp4", "audio/m4a", "audio/x-m4a" -> "m4a"
            "audio/aac", "audio/aacp", "audio/x-aac" -> "aac"
            "audio/ogg", "application/ogg" -> "ogg"
            "audio/opus" -> "opus"
            "audio/wav", "audio/x-wav", "audio/wave", "audio/vnd.wave" -> "wav"
            "audio/webm" -> "webm"
            "audio/x-ms-wma", "audio/wma" -> "wma"
            else -> ""
        }

        /** 目标目录里已有同名文件时，按「名字 (1).ext」找下一个空位。 */
        internal fun uniqueImportFile(dir: File, fileName: String): File {
            val direct = File(dir, fileName)
            if (!direct.exists()) return direct
            val dot = fileName.lastIndexOf('.')
            val base = if (dot > 0) fileName.substring(0, dot) else fileName
            val ext = if (dot > 0) fileName.substring(dot) else ""
            var index = 1
            while (true) {
                val candidate = File(dir, "$base ($index)$ext")
                if (!candidate.exists()) return candidate
                index++
            }
        }

        /** 导入曲目的稳定 id：文件名取 SHA-1 前 8 字节；重名文件在复制时已改成不同文件名。 */
        internal fun importIdFor(fileName: String): String {
            val digest = runCatching {
                MessageDigest.getInstance("SHA-1").digest(fileName.toByteArray(Charsets.UTF_8))
            }.getOrNull()
            val suffix = if (digest != null) {
                digest.take(8).joinToString("") { b -> "%02x".format(b.toInt() and 0xff) }
            } else {
                Integer.toHexString(fileName.hashCode())
            }
            return IMPORT_ID_PREFIX + suffix
        }
    }
}
