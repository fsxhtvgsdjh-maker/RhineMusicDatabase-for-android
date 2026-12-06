package rhine.music.database.kotlin.protocol

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 纯 Kotlin Android 本地音乐扫描器（替代 Qt/C++ LocalMusicStore）。
 * 使用 MediaStore.Audio.Media 读取本机音轨，并通过专辑 ID 与内嵌 ID3 标签提取封面。
 */
class LocalMediaScanner(private val context: Context) : MusicSource {
    override val platform: MusicPlatform = MusicPlatform.LOCAL

    /** 最近一次扫描结果，供 [search] 在本地过滤。 */
    @Volatile
    private var lastScan: List<MusicTrack> = emptyList()

    suspend fun scanTracks(limit: Int = 200): List<MusicTrack> = withContext(Dispatchers.IO) {
        val result = ArrayList<MusicTrack>()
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

                while (cursor.moveToNext() && result.size < limit) {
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
                }
            }
        }
        lastScan = result
        result
    }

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

    suspend fun loadEmbeddedCover(songId: Long, albumId: String): Bitmap? = withContext(Dispatchers.IO) {
        if (songId <= 0L) return@withContext null
        val songUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, songId)
        runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, songUri)
                val embedded = retriever.embeddedPicture
                if (embedded != null && embedded.isNotEmpty()) {
                    return@withContext BitmapFactory.decodeByteArray(embedded, 0, embedded.size)
                }
            } finally {
                runCatching { retriever.release() }
            }
        }

        val parsedAlbumId = albumId.toLongOrNull() ?: return@withContext null
        val albumArtUri = ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), parsedAlbumId)
        runCatching {
            context.contentResolver.openInputStream(albumArtUri)?.use { stream ->
                BitmapFactory.decodeStream(stream)
            }
        }.getOrNull()
    }
}
