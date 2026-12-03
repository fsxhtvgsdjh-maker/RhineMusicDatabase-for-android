package rhine.music.database.kotlin

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.util.LruCache
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import rhine.music.database.kotlin.audio.RhineAudioPlayer
import rhine.music.database.kotlin.data.RhineAppSettings
import rhine.music.database.kotlin.data.RhineSettingsStore
import rhine.music.database.kotlin.protocol.AaMode
import rhine.music.database.kotlin.protocol.ArchiveLane2Mode
import rhine.music.database.kotlin.protocol.ArchiveLane3Mode
import rhine.music.database.kotlin.protocol.AudioOutputPolicy
import rhine.music.database.kotlin.protocol.BodianApiClient
import rhine.music.database.kotlin.protocol.CdDetailScope
import rhine.music.database.kotlin.protocol.KugouApiClient
import rhine.music.database.kotlin.protocol.LocalMediaScanner
import rhine.music.database.kotlin.protocol.MotionMode
import rhine.music.database.kotlin.protocol.MusicPlatform
import rhine.music.database.kotlin.protocol.MusicPlaylistSummary
import rhine.music.database.kotlin.protocol.MusicTrack
import rhine.music.database.kotlin.protocol.NeteaseApiClient
import rhine.music.database.kotlin.protocol.NeteaseCrypto
import rhine.music.database.kotlin.protocol.QqMusicApiClient
import rhine.music.database.kotlin.protocol.SirenApiClient
import rhine.music.database.kotlin.protocol.SinglePlayMode
import rhine.music.database.kotlin.protocol.SoundQuality
import rhine.music.database.kotlin.protocol.ThemeMode
import rhine.music.database.kotlin.scene3d.OpticalArchiveGlView
import rhine.music.database.kotlin.scene3d.OpticalSceneController
import rhine.music.database.kotlin.ui.ArchiveScreen
import rhine.music.database.kotlin.ui.ArchiveSlotKey
import rhine.music.database.kotlin.ui.BottomPlayerAndNav
import rhine.music.database.kotlin.ui.DetailSheet
import rhine.music.database.kotlin.ui.DiscoverScreen
import rhine.music.database.kotlin.ui.MainNavTab
import rhine.music.database.kotlin.ui.PerformanceHudCard
import rhine.music.database.kotlin.ui.PlatformLoginOverlay
import rhine.music.database.kotlin.ui.PlatformPickerOverlay
import rhine.music.database.kotlin.ui.PlaybackMode
import rhine.music.database.kotlin.ui.QueueOverlay
import rhine.music.database.kotlin.ui.RhineColors
import rhine.music.database.kotlin.ui.RhineFonts
import rhine.music.database.kotlin.ui.SearchScreen
import rhine.music.database.kotlin.ui.SettingsCallbacks
import rhine.music.database.kotlin.ui.SettingsScreen
import rhine.music.database.kotlin.ui.buildArchiveTabs
import kotlin.random.Random

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val regularTf = android.graphics.Typeface.createFromAsset(assets, "RhineMiSans-regular.otf")
        val boldTf = android.graphics.Typeface.createFromAsset(assets, "RhineMiSans-bold.otf")
        val fonts = RhineFonts(
            regular = FontFamily(androidx.compose.ui.text.font.Typeface(regularTf)),
            bold = FontFamily(androidx.compose.ui.text.font.Typeface(boldTf)),
        )

        setContent {
            RhineDatabaseApp(fonts = fonts)
        }
    }
}

@Composable
private fun RhineDatabaseApp(fonts: RhineFonts) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    val settingsStore = remember { RhineSettingsStore(context) }
    var settings by remember { mutableStateOf(settingsStore.load()) }
    val systemDark = isSystemInDarkTheme()
    val effectiveDark = remember(settings.themeMode, settings.isDark, systemDark) {
        settings.resolveDark(systemDark)
    }

    val controller = remember {
        OpticalSceneController().apply { setThemeDark(effectiveDark) }
    }
    val audioPlayer = remember { RhineAudioPlayer(context) }
    val sirenClient = remember { SirenApiClient() }
    val neteaseClient = remember {
        NeteaseApiClient().apply {
            if (settings.neteaseCookie.isNotBlank()) setCookieString(settings.neteaseCookie)
        }
    }
    val qqClient = remember {
        QqMusicApiClient().apply {
            if (settings.qqCookie.isNotBlank()) setCredentialCookie(settings.qqCookie)
        }
    }
    val kugouClient = remember {
        KugouApiClient().apply {
            if (settings.kugouCookie.isNotBlank()) setCredentialCookie(settings.kugouCookie)
        }
    }
    val bodianClient = remember {
        BodianApiClient().apply {
            if (settings.bodianCookie.isNotBlank()) setCredentialString(settings.bodianCookie)
        }
    }
    val localScanner = remember { LocalMediaScanner(context) }
    val coverHttp = remember { OkHttpClient() }

    fun updateSettings(transform: (RhineAppSettings) -> RhineAppSettings) {
        val next = transform(settings)
        settings = next
        settingsStore.save(next)
    }

    val offlineFallback = remember {
        List(16) { idx ->
            MusicTrack(
                id = "offline-$idx",
                title = "ARCHIVE SLOT %02d".format(idx + 1),
                artist = "RHINE LAB / OFFLINE",
                album = "OFFLINE CACHE",
                platform = MusicPlatform.SIREN,
            )
        }
    }

    var neteaseDailyTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var neteaseRadarTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var neteaseMyPlaylistTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var neteaseSubPlaylistTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var neteaseAlbumTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var neteaseLikedTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var neteasePlaylists by remember { mutableStateOf<List<MusicPlaylistSummary>>(emptyList()) }
    var neteaseUserPlaylists by remember { mutableStateOf<List<MusicPlaylistSummary>>(emptyList()) }

    var qqHotTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var qqSurgeTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var qqPlaylists by remember { mutableStateOf<List<MusicPlaylistSummary>>(emptyList()) }

    var kugouHotTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var kugouSurgeTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var kugouPlaylists by remember { mutableStateOf<List<MusicPlaylistSummary>>(emptyList()) }

    var bodianHotTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var bodianNewTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var bodianPlaylists by remember { mutableStateOf<List<MusicPlaylistSummary>>(emptyList()) }

    var onlineSearchResults by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var customPlaylistTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var sirenCatalog by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var localTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }

    val visibleArchiveTabs = remember(settings) { buildArchiveTabs(settings) }
    var activeArchiveKey by remember { mutableStateOf(ArchiveSlotKey.LANE2) }
    val activeArchiveTab = remember(visibleArchiveTabs, activeArchiveKey) {
        visibleArchiveTabs.firstOrNull { it.key == activeArchiveKey } ?: visibleArchiveTabs.first()
    }

    var activeNavTab by remember { mutableStateOf(MainNavTab.ARCHIVE) }
    var selectedIdx by remember { mutableIntStateOf(0) }
    var isDetail by remember { mutableStateOf(false) }
    var detailTargetPlaying by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var showPlatformPicker by remember { mutableStateOf(false) }
    var showLoginOverlay by remember { mutableStateOf(false) }
    var isSearchingOnline by remember { mutableStateOf(false) }

    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var qrSessionKey by remember { mutableStateOf("") }
    var qrStatusText by remember { mutableStateOf("准备生成二维码...") }

    var isPlaying by remember { mutableStateOf(false) }
    var playbackMode by remember { mutableStateOf(PlaybackMode.ORDER) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }

    var eapiOk by remember { mutableStateOf(false) }
    var fps by remember { mutableIntStateOf(0) }
    var renderWidth by remember { mutableIntStateOf(0) }
    var renderHeight by remember { mutableIntStateOf(0) }
    var heroCdCount by remember { mutableIntStateOf(1) }
    var rackCdCount by remember { mutableIntStateOf(0) }
    var settingsBanner by remember { mutableStateOf("") }
    var showInitOverlay by remember { mutableStateOf(settings.startupAnimation) }
    var cacheSummaryText by remember { mutableStateOf("统计本地封面与临时缓存中…") }

    var currentPlayingTrack by remember { mutableStateOf<MusicTrack?>(null) }
    var currentTrackKey by remember { mutableStateOf("") }
    var currentTrackTitle by remember { mutableStateOf("等待音轨") }
    var currentTrackSubtitle by remember { mutableStateOf("") }
    var currentAlbumName by remember { mutableStateOf("") }
    var currentQualityTag by remember { mutableStateOf("MEDIA3 + FADE") }
    var currentLyrics by remember { mutableStateOf("") }
    var currentCoverBmp by remember { mutableStateOf<Bitmap?>(null) }

    val coverCache = remember { LruCache<String, Bitmap>(16) }
    var glViewRef by remember { mutableStateOf<OpticalArchiveGlView?>(null) }
    val trackListState = rememberLazyListState()
    val colors = remember(effectiveDark) { RhineColors.of(effectiveDark) }

    fun refreshCacheSummary() {
        val dirBytes = context.cacheDir?.walkTopDown()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
        val mb = dirBytes / 1_048_576.0
        cacheSummaryText = "内存封面 ${coverCache.size()} 张 · 磁盘缓存 %.2f MiB".format(mb)
    }

    LaunchedEffect(effectiveDark) {
        controller.setThemeDark(effectiveDark)
    }

    SideEffect {
        controller.detailScope = settings.cdDetailScope
        controller.discRotationEnabled = settings.discRotation
        controller.reducedMotion = settings.motionMode == MotionMode.REDUCED
        glViewRef?.renderer?.let { r ->
            r.renderScalePercent = settings.renderScalePercent
            r.aaMode = settings.aaMode
            r.aaScalePercent = settings.aaScalePercent
            r.archiveMaskAlpha = settings.archiveMaskPercent / 100f
            r.vsyncEnabled = settings.vsyncEnabled
        }
    }

    val audioPermName = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            scope.launch { localTracks = localScanner.scanTracks() }
        }
    }

    val currentFallbackTracks = when (settings.platform) {
        MusicPlatform.NETEASE -> neteaseDailyTracks.ifEmpty { offlineFallback }
        MusicPlatform.QQ -> qqHotTracks.ifEmpty { offlineFallback }
        MusicPlatform.KUGOU -> kugouHotTracks.ifEmpty { offlineFallback }
        MusicPlatform.BODIAN -> bodianHotTracks.ifEmpty { offlineFallback }
        MusicPlatform.SIREN -> sirenCatalog.ifEmpty { offlineFallback }
        MusicPlatform.LOCAL -> localTracks
    }

    // 所有 6 大平台均严格尊重用户「04 资料库显示」各栏选择（每日推荐/雷达歌单等不会因切平台而重置）
    val archiveTracks = remember(
        settings.platform,
        activeArchiveTab,
        neteaseDailyTracks,
        neteaseRadarTracks,
        neteaseMyPlaylistTracks,
        neteaseSubPlaylistTracks,
        neteaseAlbumTracks,
        neteaseLikedTracks,
        qqHotTracks,
        qqSurgeTracks,
        kugouHotTracks,
        kugouSurgeTracks,
        bodianHotTracks,
        bodianNewTracks,
        onlineSearchResults,
        customPlaylistTracks,
        sirenCatalog,
        localTracks,
        offlineFallback,
    ) {
        if (settings.platform == MusicPlatform.LOCAL) {
            localTracks.ifEmpty {
                listOf(
                    MusicTrack(
                        id = "local-empty",
                        title = "未发现本地音频文件",
                        artist = "请确认已授予音频读取权限",
                        album = "本地设备",
                        platform = MusicPlatform.LOCAL,
                    ),
                )
            }
        } else if (customPlaylistTracks.isNotEmpty() && activeArchiveTab.key != ArchiveSlotKey.SEARCH) {
            customPlaylistTracks
        } else {
            when (settings.platform) {
                MusicPlatform.SIREN -> {
                    val base = sirenCatalog.ifEmpty { offlineFallback }
                    when (activeArchiveTab.key) {
                        ArchiveSlotKey.LANE2 -> base.take(30)
                        ArchiveSlotKey.LANE3 -> sliceLoop(base, 30, 30)
                        ArchiveSlotKey.LIKED -> sliceLoop(base, 60, 30)
                        ArchiveSlotKey.ALBUMS -> sliceLoop(base, 90, 30)
                        ArchiveSlotKey.SEARCH -> offlineFallback.takeIf { base.isEmpty() } ?: sliceLoop(base, 120, 30)
                    }
                }
                MusicPlatform.NETEASE -> {
                    val base = neteaseDailyTracks.ifEmpty { offlineFallback }
                    when (activeArchiveTab.dataSource) {
                        "liked" -> neteaseLikedTracks.ifEmpty { base }
                        "daily" -> base
                        "my_playlists" -> neteaseMyPlaylistTracks.ifEmpty { base }
                        "radar" -> neteaseRadarTracks.ifEmpty { base }
                        "sub_playlists" -> neteaseSubPlaylistTracks.ifEmpty { neteaseRadarTracks.ifEmpty { base } }
                        "albums" -> neteaseAlbumTracks.ifEmpty { base }
                        "search" -> onlineSearchResults.ifEmpty { base }
                        else -> base
                    }
                }
                MusicPlatform.QQ -> {
                    val base = qqHotTracks.ifEmpty { offlineFallback }
                    when (activeArchiveTab.dataSource) {
                        "radar", "sub_playlists" -> qqSurgeTracks.ifEmpty { base }
                        "search" -> onlineSearchResults.ifEmpty { base }
                        else -> base
                    }
                }
                MusicPlatform.KUGOU -> {
                    val base = kugouHotTracks.ifEmpty { offlineFallback }
                    when (activeArchiveTab.dataSource) {
                        "radar", "sub_playlists" -> kugouSurgeTracks.ifEmpty { base }
                        "search" -> onlineSearchResults.ifEmpty { base }
                        else -> base
                    }
                }
                MusicPlatform.BODIAN -> {
                    val base = bodianHotTracks.ifEmpty { offlineFallback }
                    when (activeArchiveTab.dataSource) {
                        "radar", "sub_playlists" -> bodianNewTracks.ifEmpty { base }
                        "search" -> onlineSearchResults.ifEmpty { base }
                        else -> base
                    }
                }
                MusicPlatform.LOCAL -> localTracks
            }
        }
    }

    val discoverPlaylists = remember(
        settings.platform,
        neteasePlaylists,
        neteaseUserPlaylists,
        qqPlaylists,
        kugouPlaylists,
        bodianPlaylists,
    ) {
        when (settings.platform) {
            MusicPlatform.NETEASE -> neteaseUserPlaylists.ifEmpty { neteasePlaylists }
            MusicPlatform.QQ -> qqPlaylists
            MusicPlatform.KUGOU -> kugouPlaylists
            MusicPlatform.BODIAN -> bodianPlaylists
            else -> emptyList()
        }
    }

    val activeAccountLabel = remember(settings) {
        when (settings.platform) {
            MusicPlatform.NETEASE -> settings.neteaseAccount?.nickname.orEmpty()
            MusicPlatform.QQ -> qqClient.getCredentialSummary().accountLabel
            MusicPlatform.KUGOU -> kugouClient.getCredentialSummary().accountLabel
            MusicPlatform.BODIAN -> bodianClient.getCredentialSummary().accountLabel
            else -> ""
        }
    }
    val isPlatformLoggedIn = remember(settings) {
        when (settings.platform) {
            MusicPlatform.NETEASE -> settings.neteaseAccount != null
            MusicPlatform.QQ -> qqClient.hasCredential()
            MusicPlatform.KUGOU -> kugouClient.hasCredential()
            MusicPlatform.BODIAN -> bodianClient.hasCredential()
            else -> false
        }
    }

    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !effectiveDark
            insetsController.isAppearanceLightNavigationBars = !effectiveDark
        }
    }

    suspend fun downloadScaledCover(url: String, maxDim: Int = 512): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val bytes = coverHttp.newCall(Request.Builder().url(url).build()).execute().use { res ->
                res.body?.bytes()
            } ?: return@withContext null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / sample > maxDim * 2 || bounds.outHeight / sample > maxDim * 2) {
                sample *= 2
            }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        }.getOrNull()
    }

    suspend fun fetchTrackCoverBitmap(track: MusicTrack): Bitmap? {
        coverCache.get(track.cacheKey)?.let { if (!it.isRecycled) return it }
        val bmp = when {
            track.platform == MusicPlatform.LOCAL -> localScanner.loadEmbeddedCover(track.localCoverSongId, track.albumId)
            track.coverUrl.isNotEmpty() -> downloadScaledCover(track.coverUrl)
            else -> null
        }
        if (bmp != null) coverCache.put(track.cacheKey, bmp)
        return bmp
    }

    fun prefetchCoverForIndex(songIdx: Int, track: MusicTrack) {
        if (track.id.startsWith("offline-") || track.id == "local-empty") return
        scope.launch {
            val bmp = fetchTrackCoverBitmap(track) ?: return@launch
            glViewRef?.renderer?.setSongCover(songIdx, bmp)
            if (songIdx == selectedIdx) {
                glViewRef?.renderer?.setCoverBitmap(bmp)
                if (track.cacheKey == currentTrackKey) {
                    currentCoverBmp = bmp
                }
            }
        }
    }

    fun loadAndPlayTrack(
        index: Int,
        autoPlay: Boolean,
        overrideList: List<MusicTrack> = archiveTracks,
    ) {
        val track = overrideList.getOrNull(index) ?: return
        if (track.id == "local-empty") return
        if (autoPlay) {
            currentPlayingTrack = track
            currentTrackKey = track.cacheKey
            currentTrackTitle = track.title
            currentTrackSubtitle = track.artist
            currentAlbumName = track.album.ifBlank { track.platform.displayName }
            currentLyrics = ""
        }
        if (track.id.startsWith("offline-")) {
            if (autoPlay) {
                isPlaying = !isPlaying
                controller.isPlaying = isPlaying
            }
            return
        }
        scope.launch {
            runCatching {
                var coverBmp = fetchTrackCoverBitmap(track)
                var resolved = when (track.platform) {
                    MusicPlatform.LOCAL -> null
                    MusicPlatform.SIREN -> sirenClient.resolveTrack(track)
                    MusicPlatform.NETEASE -> neteaseClient.resolvePlayback(track, settings.soundQuality)
                    MusicPlatform.QQ -> qqClient.resolvePlayback(track, settings.soundQuality)
                    MusicPlatform.KUGOU -> kugouClient.resolvePlayback(track, settings.soundQuality)
                    MusicPlatform.BODIAN -> bodianClient.resolvePlayback(track, settings.soundQuality)
                }

                // 开启「替代音源」且主源未解析到可播流时，跨平台回退检索试听/可播直链
                if (autoPlay && settings.alternateSource && (resolved == null || resolved.streamUrl.isBlank()) &&
                    track.platform != MusicPlatform.LOCAL
                ) {
                    val query = "${track.title} ${track.artist}".trim()
                    val altTracks = runCatching {
                        kugouClient.searchSongs(query, 3) +
                            bodianClient.searchSongs(query, 3) +
                            qqClient.searchSongs(query, 3)
                    }.getOrDefault(emptyList())
                    for (cand in altTracks) {
                        val altResolved = runCatching {
                            when (cand.platform) {
                                MusicPlatform.KUGOU -> kugouClient.resolvePlayback(cand, settings.soundQuality)
                                MusicPlatform.BODIAN -> bodianClient.resolvePlayback(cand, settings.soundQuality)
                                MusicPlatform.QQ -> qqClient.resolvePlayback(cand, settings.soundQuality)
                                else -> null
                            }
                        }.getOrNull()
                        if (altResolved != null && altResolved.streamUrl.isNotBlank()) {
                            resolved = altResolved.copy(
                                qualityTag = "ALT · ${cand.platform.displayName}",
                                albumName = resolved?.albumName?.ifBlank { track.album } ?: track.album,
                                lrcText = resolved?.lrcText?.ifBlank { altResolved.lrcText } ?: altResolved.lrcText,
                            )
                            break
                        }
                    }
                }

                if (coverBmp == null && resolved?.coverUrl?.isNotEmpty() == true) {
                    coverBmp = downloadScaledCover(resolved.coverUrl)
                    if (coverBmp != null) coverCache.put(track.cacheKey, coverBmp)
                }

                if (coverBmp != null) {
                    glViewRef?.renderer?.setSongCover(index, coverBmp)
                    if (index == selectedIdx) glViewRef?.renderer?.setCoverBitmap(coverBmp)
                    if (autoPlay) currentCoverBmp = coverBmp
                }

                if (autoPlay && resolved != null) {
                    currentAlbumName = resolved.albumName.ifBlank { track.album.ifBlank { track.platform.displayName } }
                    currentQualityTag = resolved.qualityTag
                    currentLyrics = resolved.lrcText
                } else if (track.platform == MusicPlatform.LOCAL && autoPlay) {
                    currentQualityTag = "LOCAL · PCM"
                    currentLyrics = ""
                }

                val streamUrl = resolved?.streamUrl?.ifBlank { track.directAudioUrl } ?: track.directAudioUrl
                if (autoPlay && streamUrl.isNotEmpty()) {
                    audioPlayer.playTrack(
                        url = streamUrl,
                        title = track.title,
                        artist = track.artist,
                        album = resolved?.albumName?.ifBlank { track.album } ?: track.album,
                        coverUrl = resolved?.coverUrl?.ifBlank { track.coverUrl } ?: track.coverUrl,
                    )
                } else if (autoPlay) {
                    Log.w("RhinePlayback", "Empty streamUrl for ${track.platform}: ${track.title} (${track.id})")
                }
            }.onFailure { err ->
                Log.w("RhinePlayback", "resolvePlayback failed for ${track.platform}: ${track.title}", err)
            }
        }
    }

    fun stepPlayback(delta: Int) {
        if (archiveTracks.isEmpty()) return
        val nextIndex = when (playbackMode) {
            PlaybackMode.SHUFFLE -> Random.nextInt(archiveTracks.size)
            PlaybackMode.LOOP_ONE -> selectedIdx
            else -> ((selectedIdx + delta) % archiveTracks.size + archiveTracks.size) % archiveTracks.size
        }
        selectedIdx = nextIndex
        controller.selectTrack(nextIndex)
        loadAndPlayTrack(nextIndex, autoPlay = true)
    }

    fun loadPlatformData(platform: MusicPlatform) {
        when (platform) {
            MusicPlatform.NETEASE -> scope.launch {
                runCatching {
                    val daily = neteaseClient.fetchDailySongs()
                    if (daily.isNotEmpty()) neteaseDailyTracks = daily
                }
                runCatching {
                    val pls = neteaseClient.fetchPersonalizedPlaylists(18)
                    if (pls.isNotEmpty()) {
                        neteasePlaylists = pls
                        pls.firstOrNull()?.let { radarPl ->
                            val radar = runCatching { neteaseClient.fetchPlaylistTracks(radarPl.id) }.getOrDefault(emptyList())
                            if (radar.isNotEmpty()) neteaseRadarTracks = radar.take(30)
                        }
                    }
                }
                runCatching {
                    val albumTracks = neteaseClient.fetchNewAlbumTracks()
                    if (albumTracks.isNotEmpty()) neteaseAlbumTracks = albumTracks
                }
                val acc = runCatching { neteaseClient.fetchAccount() }.getOrNull()
                if (acc != null) {
                    updateSettings { it.copy(neteaseAccount = acc) }
                    runCatching {
                        val userPls = neteaseClient.fetchUserPlaylists(acc.uid)
                        neteaseUserPlaylists = userPls
                        userPls.firstOrNull { it.creator == acc.nickname || it.creator.isBlank() }?.let { myPl ->
                            neteaseMyPlaylistTracks = runCatching { neteaseClient.fetchPlaylistTracks(myPl.id) }.getOrDefault(emptyList())
                        }
                        userPls.firstOrNull { it.creator != acc.nickname && it.creator.isNotBlank() }?.let { subPl ->
                            neteaseSubPlaylistTracks = runCatching { neteaseClient.fetchPlaylistTracks(subPl.id) }.getOrDefault(emptyList())
                        }
                    }
                    runCatching { neteaseLikedTracks = neteaseClient.fetchLikedSongs(acc.uid) }
                }
            }

            MusicPlatform.QQ -> scope.launch {
                runCatching { qqPlaylists = qqClient.fetchToplists() }
                runCatching { qqHotTracks = qqClient.fetchToplistTracks(26, 30) }
                runCatching { qqSurgeTracks = qqClient.fetchToplistTracks(62, 30) }
            }

            MusicPlatform.KUGOU -> scope.launch {
                runCatching { kugouPlaylists = kugouClient.fetchRankCharts() }
                runCatching { kugouHotTracks = kugouClient.fetchRankTracks("8888", 30) }
                runCatching { kugouSurgeTracks = kugouClient.fetchRankTracks("6666", 30) }
            }

            MusicPlatform.BODIAN -> scope.launch {
                bodianPlaylists = bodianClient.fetchCharts()
                runCatching { bodianHotTracks = bodianClient.fetchChartTracks("16", 30) }
                runCatching { bodianNewTracks = bodianClient.fetchChartTracks("17", 30) }
            }

            MusicPlatform.SIREN -> if (sirenCatalog.isEmpty()) {
                scope.launch {
                    runCatching {
                        val siren = sirenClient.fetchMusicCatalog()
                        if (siren.isNotEmpty()) sirenCatalog = siren
                    }
                }
            }

            MusicPlatform.LOCAL -> {
                val granted = ContextCompat.checkSelfPermission(context, audioPermName) == PackageManager.PERMISSION_GRANTED
                if (granted) {
                    scope.launch { localTracks = localScanner.scanTracks() }
                } else {
                    permissionLauncher.launch(audioPermName)
                }
            }
        }
    }

    fun startQrFlow(platform: MusicPlatform) {
        scope.launch {
            qrBitmap = null
            qrSessionKey = ""
            qrStatusText = "正在生成 ${platform.displayName} 登录二维码..."
            runCatching {
                when (platform) {
                    MusicPlatform.NETEASE -> {
                        val s = neteaseClient.createQrLogin()
                        qrSessionKey = s.unikey
                        qrBitmap = withContext(Dispatchers.Default) { neteaseClient.renderQrBitmap(s.qrUrl) }
                        qrStatusText = "请使用网易云音乐 App 扫码确认"
                    }
                    MusicPlatform.QQ -> {
                        val q = qqClient.createPtloginQr()
                        qrSessionKey = q.qrSig
                        qrBitmap = q.bitmap
                        qrStatusText = "请使用手机 QQ 扫码确认"
                    }
                    MusicPlatform.KUGOU -> {
                        val s = kugouClient.createQrLogin()
                        qrSessionKey = s.unikey
                        qrBitmap = withContext(Dispatchers.Default) { neteaseClient.renderQrBitmap(s.qrUrl) }
                        qrStatusText = "请使用酷狗音乐 App 扫码确认"
                    }
                    MusicPlatform.BODIAN -> {
                        val s = bodianClient.createQrLogin()
                        qrSessionKey = s.unikey
                        qrBitmap = withContext(Dispatchers.Default) { neteaseClient.renderQrBitmap(s.qrUrl) }
                        qrStatusText = "请使用波点音乐 App 扫码确认"
                    }
                    else -> qrStatusText = "当前平台无需扫码"
                }
            }.onFailure { err ->
                qrStatusText = "获取二维码失败: ${err.message}"
            }
        }
    }

    // 统一扫码轮询（支持网易云 / QQ Ptlogin / 酷狗 / 波点）
    LaunchedEffect(showLoginOverlay, qrSessionKey, settings.platform) {
        if (!showLoginOverlay || qrSessionKey.isEmpty()) return@LaunchedEffect
        val targetPlat = settings.platform
        while (showLoginOverlay && qrSessionKey.isNotEmpty() && settings.platform == targetPlat) {
            delay(2200L)
            val status = runCatching {
                when (targetPlat) {
                    MusicPlatform.NETEASE -> neteaseClient.checkQrStatus(qrSessionKey)
                    MusicPlatform.QQ -> qqClient.checkPtloginQr(qrSessionKey)
                    MusicPlatform.KUGOU -> kugouClient.checkQrStatus(qrSessionKey)
                    MusicPlatform.BODIAN -> bodianClient.checkQrStatus(qrSessionKey)
                    else -> break
                }
            }.getOrNull() ?: continue

            when (status.code) {
                800 -> {
                    qrStatusText = "二维码已过期，点击二维码重新获取"
                    qrSessionKey = ""
                }
                801, 802 -> qrStatusText = status.message
                803 -> {
                    val cred = status.cookie
                    when (targetPlat) {
                        MusicPlatform.NETEASE -> {
                            neteaseClient.setCookieString(cred)
                            val acc = runCatching { neteaseClient.fetchAccount() }.getOrNull()
                            updateSettings { it.copy(neteaseCookie = cred, neteaseAccount = acc) }
                        }
                        MusicPlatform.QQ -> updateSettings { it.copy(qqCookie = cred) }
                        MusicPlatform.KUGOU -> updateSettings { it.copy(kugouCookie = cred) }
                        MusicPlatform.BODIAN -> updateSettings { it.copy(bodianCookie = cred) }
                        else -> Unit
                    }
                    qrStatusText = status.message
                    showLoginOverlay = false
                    loadPlatformData(targetPlat)
                }
            }
        }
    }

    DisposableEffect(Unit) {
        audioPlayer.onStateChanged = { playing ->
            isPlaying = playing
            controller.isPlaying = playing
        }
        audioPlayer.onTrackEnded = {
            if (playbackMode == PlaybackMode.ORDER && selectedIdx >= archiveTracks.lastIndex) {
                isPlaying = false
                controller.isPlaying = false
            } else {
                stepPlayback(1)
            }
        }
        controller.onTrackChanged = { idx ->
            selectedIdx = idx
            loadAndPlayTrack(idx, autoPlay = false)
        }
        onDispose {
            audioPlayer.release()
        }
    }

    LaunchedEffect(Unit) {
        eapiOk = runCatching {
            NeteaseCrypto.eapi("/api/song/enhance/player/url/v1", """{"ids":"[1]"}""").isNotEmpty()
        }.getOrDefault(false)
        loadPlatformData(settings.platform)
        if (settings.platform != MusicPlatform.SIREN) {
            scope.launch {
                runCatching {
                    val siren = sirenClient.fetchMusicCatalog()
                    if (siren.isNotEmpty()) sirenCatalog = siren
                }
            }
        }
    }

    LaunchedEffect(selectedIdx, archiveTracks) {
        controller.trackCount = archiveTracks.size.coerceAtLeast(1)
        if (selectedIdx in archiveTracks.indices) {
            for (delta in -2..4) {
                val neighborIdx = ((selectedIdx + delta) % archiveTracks.size + archiveTracks.size) % archiveTracks.size
                archiveTracks.getOrNull(neighborIdx)?.let { prefetchCoverForIndex(neighborIdx, it) }
            }
        }
    }

    LaunchedEffect(showInitOverlay) {
        if (showInitOverlay) {
            controller.replayInitAnimation()
            delay(1350L)
            showInitOverlay = false
        }
    }

    LaunchedEffect(activeNavTab) {
        if (activeNavTab == MainNavTab.SETTINGS) {
            refreshCacheSummary()
        }
    }

    LaunchedEffect(isPlaying, isDetail, settings.showPerformanceHud) {
        while (true) {
            val renderer = glViewRef?.renderer
            fps = renderer?.currentFps ?: 0
            renderWidth = renderer?.lastRenderWidth ?: 0
            renderHeight = renderer?.lastRenderHeight ?: 0
            heroCdCount = renderer?.lastHeroCount ?: 1
            rackCdCount = renderer?.lastRackCount ?: 0
            positionMs = audioPlayer.currentPositionMs
            durationMs = audioPlayer.durationMs
            delay(if (isPlaying || isDetail || settings.showPerformanceHud) 250L else 500L)
        }
    }

    BackHandler(
        enabled = showLoginOverlay || showPlatformPicker || showQueue || isDetail || activeNavTab != MainNavTab.ARCHIVE,
    ) {
        when {
            showLoginOverlay -> showLoginOverlay = false
            showPlatformPicker -> showPlatformPicker = false
            showQueue -> showQueue = false
            isDetail -> {
                isDetail = false
                controller.targetDetailMode = false
            }
            activeNavTab != MainNavTab.ARCHIVE -> activeNavTab = MainNavTab.ARCHIVE
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper),
    ) {
        AndroidView(
            factory = { ctx -> OpticalArchiveGlView(ctx, controller).also { glViewRef = it } },
            modifier = Modifier.fillMaxSize(),
        )

        if (isDetail) {
            val selectedTrack = archiveTracks.getOrNull(selectedIdx)
            val detailTrack = if (detailTargetPlaying && currentPlayingTrack != null) {
                currentPlayingTrack
            } else {
                selectedTrack ?: currentPlayingTrack
            }
            val detailIsPlayingTrack = detailTrack != null && detailTrack.cacheKey == currentTrackKey
            val detailIdx = detailTrack?.let { dt ->
                archiveTracks.indexOfFirst { it.cacheKey == dt.cacheKey }.takeIf { it >= 0 }
            } ?: selectedIdx
            DetailSheet(
                colors = colors,
                fonts = fonts,
                track = detailTrack,
                selectedIdx = detailIdx,
                totalCount = archiveTracks.size,
                albumName = if (detailIsPlayingTrack) currentAlbumName else detailTrack?.album.orEmpty(),
                qualityTag = if (detailIsPlayingTrack) currentQualityTag else "ARCHIVE",
                isPlaying = detailIsPlayingTrack && isPlaying,
                positionMs = if (detailIsPlayingTrack) positionMs else 0L,
                durationMs = if (detailIsPlayingTrack) durationMs else (detailTrack?.durationMs ?: 0L),
                playbackMode = playbackMode,
                lyricsRaw = if (detailIsPlayingTrack) currentLyrics else "",
                onClose = {
                    isDetail = false
                    controller.targetDetailMode = false
                },
                onTogglePlay = {
                    if (detailTrack != null && !detailIsPlayingTrack) {
                        loadAndPlayTrack(detailIdx, autoPlay = true, overrideList = archiveTracks)
                    } else if (audioPlayer.isPlaying) {
                        audioPlayer.togglePlayPause()
                    } else if (currentTrackTitle == "等待音轨" || durationMs == 0L) {
                        loadAndPlayTrack(detailIdx, autoPlay = true)
                    } else {
                        audioPlayer.togglePlayPause()
                    }
                },
                onPrev = { stepPlayback(-1) },
                onNext = { stepPlayback(1) },
                onSeekTo = { ms ->
                    audioPlayer.seekTo(ms)
                    positionMs = ms
                },
                onCycleMode = { playbackMode = playbackMode.next() },
                onOpenQueue = { showQueue = true },
            )
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    when (activeNavTab) {
                        MainNavTab.ARCHIVE -> {
                            ArchiveScreen(
                                colors = colors,
                                fonts = fonts,
                                visibleTabs = visibleArchiveTabs,
                                activeTab = activeArchiveTab,
                                onSelectTab = { tab ->
                                    activeArchiveKey = tab.key
                                    customPlaylistTracks = emptyList()
                                    selectedIdx = 0
                                    controller.selectTrack(0)
                                },
                                tracks = archiveTracks,
                                selectedIdx = selectedIdx,
                                listState = trackListState,
                                onPlayAll = {
                                    selectedIdx = 0
                                    controller.selectTrack(0)
                                    loadAndPlayTrack(0, autoPlay = true)
                                },
                                onSelectTrack = { idx ->
                                    selectedIdx = idx
                                    controller.selectTrack(idx)
                                    loadAndPlayTrack(idx, autoPlay = settings.keepListOnSwitch)
                                },
                                onOpenDetail = {
                                    detailTargetPlaying = false
                                    isDetail = true
                                    controller.targetDetailMode = true
                                    val sel = archiveTracks.getOrNull(selectedIdx)
                                    if (settings.detailAutoplay && sel != null && sel.cacheKey != currentTrackKey) {
                                        loadAndPlayTrack(selectedIdx, autoPlay = true)
                                    }
                                },
                                onScrollStep = { delta -> controller.stepTrack(delta) },
                                archiveMaskPercent = settings.archiveMaskPercent,
                            )
                        }

                        MainNavTab.DISCOVER -> {
                            DiscoverScreen(
                                colors = colors,
                                fonts = fonts,
                                platform = settings.platform,
                                playlists = discoverPlaylists,
                                catalogTracks = currentFallbackTracks,
                                onSelectPlaylist = { pl ->
                                    scope.launch {
                                        val plTracks = runCatching {
                                            when (pl.platform) {
                                                MusicPlatform.NETEASE -> neteaseClient.fetchPlaylistTracks(pl.id)
                                                MusicPlatform.QQ -> qqClient.fetchToplistTracks(pl.id.toIntOrNull() ?: 26, 30)
                                                MusicPlatform.KUGOU -> kugouClient.fetchRankTracks(pl.id, 30)
                                                MusicPlatform.BODIAN -> bodianClient.fetchChartTracks(pl.id, 30)
                                                else -> emptyList()
                                            }
                                        }.getOrDefault(emptyList())
                                        if (plTracks.isNotEmpty()) {
                                            customPlaylistTracks = plTracks
                                            if (activeArchiveKey == ArchiveSlotKey.SEARCH) {
                                                activeArchiveKey = ArchiveSlotKey.LANE2
                                            }
                                            selectedIdx = 0
                                            controller.trackCount = plTracks.size
                                            controller.selectTrack(0)
                                            activeNavTab = MainNavTab.ARCHIVE
                                            loadAndPlayTrack(0, autoPlay = true, overrideList = plTracks)
                                        }
                                    }
                                },
                                onPlayTrack = { idx ->
                                    val list = if (settings.platform == MusicPlatform.LOCAL) localTracks else sirenCatalog
                                    customPlaylistTracks = emptyList()
                                    if (activeArchiveKey == ArchiveSlotKey.SEARCH) {
                                        activeArchiveKey = ArchiveSlotKey.LANE2
                                    }
                                    selectedIdx = idx % maxOf(1, list.size.coerceAtMost(30))
                                    controller.selectTrack(selectedIdx)
                                    loadAndPlayTrack(idx, autoPlay = true, overrideList = list)
                                },
                            )
                        }

                        MainNavTab.SEARCH -> {
                            SearchScreen(
                                colors = colors,
                                fonts = fonts,
                                platform = settings.platform,
                                fallbackTracks = currentFallbackTracks,
                                onlineSearchResults = onlineSearchResults,
                                isSearching = isSearchingOnline,
                                onRunOnlineSearch = { keyword ->
                                    scope.launch {
                                        isSearchingOnline = true
                                        onlineSearchResults = runCatching {
                                            when (settings.platform) {
                                                MusicPlatform.NETEASE -> neteaseClient.searchSongs(keyword)
                                                MusicPlatform.QQ -> qqClient.searchSongs(keyword)
                                                MusicPlatform.KUGOU -> kugouClient.searchSongs(keyword)
                                                MusicPlatform.BODIAN -> bodianClient.searchSongs(keyword)
                                                else -> emptyList()
                                            }
                                        }.getOrDefault(emptyList())
                                        isSearchingOnline = false
                                    }
                                },
                                onPlayTrack = { track ->
                                    if (settings.singlePlayMode == SinglePlayMode.APPEND) {
                                        val appended = (archiveTracks.filter { it.id != track.id } + track).takeLast(30)
                                        val appendedIdx = appended.lastIndex.coerceAtLeast(0)
                                        customPlaylistTracks = appended
                                        if (activeArchiveKey == ArchiveSlotKey.SEARCH) {
                                            activeArchiveKey = ArchiveSlotKey.LANE2
                                        }
                                        selectedIdx = appendedIdx
                                        controller.selectTrack(appendedIdx)
                                        loadAndPlayTrack(appendedIdx, autoPlay = true, overrideList = appended)
                                    } else if (onlineSearchResults.isNotEmpty()) {
                                        val clickedIdx = onlineSearchResults.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
                                        customPlaylistTracks = emptyList()
                                        activeArchiveKey = ArchiveSlotKey.SEARCH
                                        updateSettings { it.copy(showSearchTab = true) }
                                        selectedIdx = clickedIdx
                                        controller.selectTrack(clickedIdx)
                                        loadAndPlayTrack(clickedIdx, autoPlay = true, overrideList = onlineSearchResults)
                                    } else {
                                        val baseList = currentFallbackTracks
                                        val clickedIdx = baseList.indexOfFirst { it.id == track.id }
                                        if (clickedIdx >= 0) {
                                            customPlaylistTracks = emptyList()
                                            if (activeArchiveKey == ArchiveSlotKey.SEARCH) {
                                                activeArchiveKey = ArchiveSlotKey.LANE2
                                            }
                                            selectedIdx = clickedIdx
                                            controller.selectTrack(clickedIdx)
                                            loadAndPlayTrack(clickedIdx, autoPlay = true, overrideList = baseList)
                                        } else {
                                            customPlaylistTracks = listOf(track) + baseList.filter { it.id != track.id }.take(29)
                                            activeArchiveKey = ArchiveSlotKey.LANE2
                                            selectedIdx = 0
                                            controller.selectTrack(0)
                                            loadAndPlayTrack(0, autoPlay = true, overrideList = customPlaylistTracks)
                                        }
                                    }
                                    activeNavTab = MainNavTab.ARCHIVE
                                },
                            )
                        }

                        MainNavTab.SETTINGS -> {
                            val renderScaleSteps = listOf(50, 60, 75, 85, 90, 100)
                            val versionName = runCatching {
                                @Suppress("DEPRECATION")
                                context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.3.31-kt"
                            }.getOrDefault("1.3.31-kt")
                            SettingsScreen(
                                colors = colors,
                                fonts = fonts,
                                settings = settings,
                                accountDisplayLabel = activeAccountLabel,
                                isPlatformLoggedIn = isPlatformLoggedIn,
                                fps = fps,
                                renderWidth = renderWidth,
                                renderHeight = renderHeight,
                                heroCdCount = heroCdCount,
                                cacheSummaryText = cacheSummaryText,
                                eapiOk = eapiOk,
                                loadedTrackCount = archiveTracks.size,
                                versionLabel = versionName,
                                statusBanner = settingsBanner,
                                callbacks = SettingsCallbacks(
                                    onOpenPlatformPicker = { showPlatformPicker = true },
                                    onOpenLogin = {
                                        showLoginOverlay = true
                                        startQrFlow(settings.platform)
                                    },
                                    onLogout = {
                                        when (settings.platform) {
                                            MusicPlatform.NETEASE -> {
                                                neteaseClient.setCookieString("")
                                                updateSettings { it.copy(neteaseCookie = "", neteaseAccount = null) }
                                                neteaseLikedTracks = emptyList()
                                                neteaseUserPlaylists = emptyList()
                                            }
                                            MusicPlatform.QQ -> {
                                                qqClient.setCredentialCookie("")
                                                updateSettings { it.copy(qqCookie = "") }
                                            }
                                            MusicPlatform.KUGOU -> {
                                                kugouClient.setCredentialCookie("")
                                                updateSettings { it.copy(kugouCookie = "") }
                                            }
                                            MusicPlatform.BODIAN -> {
                                                bodianClient.setCredentialString("")
                                                updateSettings { it.copy(bodianCookie = "") }
                                            }
                                            else -> Unit
                                        }
                                        loadPlatformData(settings.platform)
                                    },
                                    onCycleQuality = {
                                        val values = SoundQuality.entries
                                        val next = values[(settings.soundQuality.ordinal + 1) % values.size]
                                        updateSettings { it.copy(soundQuality = next) }
                                    },
                                    onToggleAudioOutputPolicy = {
                                        val next = if (settings.audioOutputPolicy == AudioOutputPolicy.SYSTEM) {
                                            AudioOutputPolicy.SOURCE
                                        } else {
                                            AudioOutputPolicy.SYSTEM
                                        }
                                        updateSettings { it.copy(audioOutputPolicy = next) }
                                    },
                                    onToggleAlternateSource = {
                                        updateSettings { it.copy(alternateSource = !it.alternateSource) }
                                    },
                                    onToggleSinglePlayMode = {
                                        val next = if (settings.singlePlayMode == SinglePlayMode.REPLACE) {
                                            SinglePlayMode.APPEND
                                        } else {
                                            SinglePlayMode.REPLACE
                                        }
                                        updateSettings { it.copy(singlePlayMode = next) }
                                    },
                                    onToggleDetailAutoplay = {
                                        updateSettings { it.copy(detailAutoplay = !it.detailAutoplay) }
                                    },
                                    onToggleKeepListOnSwitch = {
                                        updateSettings { it.copy(keepListOnSwitch = !it.keepListOnSwitch) }
                                    },
                                    onToggleShowLiked = { updateSettings { it.copy(showLikedTab = !it.showLikedTab) } },
                                    onCycleLane2 = {
                                        val vals = ArchiveLane2Mode.entries
                                        val next = vals[(settings.lane2Mode.ordinal + 1) % vals.size]
                                        updateSettings { it.copy(lane2Mode = next) }
                                    },
                                    onCycleLane3 = {
                                        val vals = ArchiveLane3Mode.entries
                                        val next = vals[(settings.lane3Mode.ordinal + 1) % vals.size]
                                        updateSettings { it.copy(lane3Mode = next) }
                                    },
                                    onToggleShowAlbums = { updateSettings { it.copy(showAlbumsTab = !it.showAlbumsTab) } },
                                    onToggleShowSearch = { updateSettings { it.copy(showSearchTab = !it.showSearchTab) } },
                                    onCycleThemeMode = {
                                        val vals = ThemeMode.entries
                                        val nextMode = vals[(settings.themeMode.ordinal + 1) % vals.size]
                                        val nextDark = when (nextMode) {
                                            ThemeMode.SYSTEM -> systemDark
                                            ThemeMode.DARK -> true
                                            ThemeMode.LIGHT -> false
                                        }
                                        updateSettings { it.copy(themeMode = nextMode, isDark = nextDark) }
                                    },
                                    onStepArchiveMask = { delta ->
                                        val nextVal = (settings.archiveMaskPercent + delta).coerceIn(0, 100)
                                        updateSettings { it.copy(archiveMaskPercent = nextVal) }
                                    },
                                    onToggleStartupAnimation = {
                                        updateSettings { it.copy(startupAnimation = !it.startupAnimation) }
                                    },
                                    onReplayInit = {
                                        activeNavTab = MainNavTab.ARCHIVE
                                        showInitOverlay = true
                                    },
                                    onToggleVsync = {
                                        updateSettings { it.copy(vsyncEnabled = !it.vsyncEnabled) }
                                    },
                                    onStepRenderScale = { dir ->
                                        val curIdx = renderScaleSteps.indexOfFirst { it == settings.renderScalePercent }
                                            .let { if (it >= 0) it else 3 }
                                        val nextScale = renderScaleSteps[(curIdx + dir).coerceIn(0, renderScaleSteps.lastIndex)]
                                        updateSettings { it.copy(renderScalePercent = nextScale) }
                                    },
                                    onCycleAaMode = {
                                        val vals = AaMode.entries
                                        val next = vals[(settings.aaMode.ordinal + 1) % vals.size]
                                        updateSettings { it.copy(aaMode = next) }
                                    },
                                    onStepAaScale = { delta ->
                                        val nextScale = (settings.aaScalePercent + delta).coerceIn(100, 200)
                                        updateSettings { it.copy(aaScalePercent = nextScale) }
                                    },
                                    onCycleCdDetailScope = {
                                        val vals = CdDetailScope.entries
                                        val next = vals[(settings.cdDetailScope.ordinal + 1) % vals.size]
                                        updateSettings { it.copy(cdDetailScope = next) }
                                        settingsBanner = "CD 细节视野已切换：${next.label}"
                                    },
                                    onToggleMotionMode = {
                                        val next = if (settings.motionMode == MotionMode.FULL) {
                                            MotionMode.REDUCED
                                        } else {
                                            MotionMode.FULL
                                        }
                                        updateSettings { it.copy(motionMode = next) }
                                    },
                                    onToggleDiscRotation = {
                                        updateSettings { it.copy(discRotation = !it.discRotation) }
                                    },
                                    onClearCache = {
                                        coverCache.evictAll()
                                        glViewRef?.renderer?.clearCoverTextures()
                                        context.cacheDir?.listFiles()?.forEach { it.deleteRecursively() }
                                        refreshCacheSummary()
                                        settingsBanner = "已清理封面纹理与磁盘临时缓存"
                                    },
                                    onClearHistory = {
                                        onlineSearchResults = emptyList()
                                        customPlaylistTracks = emptyList()
                                        settingsBanner = "已清空搜索与临时队列历史"
                                    },
                                    onTogglePerformanceHud = {
                                        updateSettings { it.copy(showPerformanceHud = !it.showPerformanceHud) }
                                    },
                                    onRestoreDefaults = {
                                        val restored = settings.restoredDefaults()
                                        updateSettings { restored }
                                        settingsBanner = "已恢复默认终端与渲染设置（登录状态已保留）"
                                    },
                                    onToggleCheckUpdate = {
                                        updateSettings { it.copy(checkUpdateOnStartup = !it.checkUpdateOnStartup) }
                                    },
                                ),
                            )
                        }
                    }
                }

                BottomPlayerAndNav(
                    colors = colors,
                    fonts = fonts,
                    currentTitle = currentTrackTitle,
                    currentSubtitle = currentTrackSubtitle,
                    currentCover = currentCoverBmp,
                    isPlaying = isPlaying,
                    activeNavTab = activeNavTab,
                    onOpenDetail = {
                        detailTargetPlaying = true
                        currentPlayingTrack?.let { playing ->
                            val idx = archiveTracks.indexOfFirst { it.cacheKey == playing.cacheKey }
                            if (idx >= 0) {
                                selectedIdx = idx
                                controller.selectTrack(idx)
                            }
                        }
                        isDetail = true
                        controller.targetDetailMode = true
                    },
                    onTogglePlay = {
                        if (audioPlayer.isPlaying) {
                            audioPlayer.togglePlayPause()
                        } else if (currentTrackTitle == "等待音轨" || durationMs == 0L) {
                            loadAndPlayTrack(selectedIdx, autoPlay = true)
                        } else {
                            audioPlayer.togglePlayPause()
                        }
                    },
                    onNext = { stepPlayback(1) },
                    onOpenQueue = { showQueue = true },
                    onSelectNavTab = { navTab -> activeNavTab = navTab },
                )
            }
        }

        if (showQueue) {
            QueueOverlay(
                colors = colors,
                fonts = fonts,
                tracks = archiveTracks,
                selectedIdx = selectedIdx,
                playbackMode = playbackMode,
                onCycleMode = { playbackMode = playbackMode.next() },
                onJumpToTrack = { idx ->
                    selectedIdx = idx
                    controller.selectTrack(idx)
                    loadAndPlayTrack(idx, autoPlay = true)
                    showQueue = false
                },
                onClose = { showQueue = false },
            )
        }

        if (showPlatformPicker) {
            PlatformPickerOverlay(
                colors = colors,
                fonts = fonts,
                currentPlatform = settings.platform,
                onSelectPlatform = { targetPlatform ->
                    showPlatformPicker = false
                    if (targetPlatform != settings.platform) {
                        customPlaylistTracks = emptyList()
                        onlineSearchResults = emptyList()
                        if (activeArchiveKey == ArchiveSlotKey.SEARCH) {
                            activeArchiveKey = ArchiveSlotKey.LANE2
                        }
                        updateSettings { it.copy(platform = targetPlatform) }
                        selectedIdx = 0
                        controller.selectTrack(0)
                        loadPlatformData(targetPlatform)
                    }
                },
                onClose = { showPlatformPicker = false },
            )
        }

        if (showLoginOverlay) {
            PlatformLoginOverlay(
                colors = colors,
                fonts = fonts,
                platform = settings.platform,
                qrBitmap = qrBitmap,
                statusText = qrStatusText,
                onRefreshQr = { startQrFlow(settings.platform) },
                onImportCookie = { rawCookie ->
                    scope.launch {
                        val plat = settings.platform
                        when (plat) {
                            MusicPlatform.NETEASE -> {
                                neteaseClient.setCookieString(rawCookie)
                                val acc = runCatching { neteaseClient.fetchAccount() }.getOrNull()
                                if (acc != null) {
                                    updateSettings { it.copy(neteaseCookie = rawCookie, neteaseAccount = acc) }
                                    showLoginOverlay = false
                                    loadPlatformData(plat)
                                } else {
                                    qrStatusText = "Cookie 校验失败，请检查 MUSIC_U"
                                }
                            }
                            MusicPlatform.QQ -> {
                                qqClient.setCredentialCookie(rawCookie)
                                if (qqClient.hasCredential()) {
                                    updateSettings { it.copy(qqCookie = rawCookie) }
                                    showLoginOverlay = false
                                    loadPlatformData(plat)
                                } else {
                                    qrStatusText = "请包含 uin 与 qm_keyst"
                                }
                            }
                            MusicPlatform.KUGOU -> {
                                kugouClient.setCredentialCookie(rawCookie)
                                if (kugouClient.hasCredential()) {
                                    updateSettings { it.copy(kugouCookie = rawCookie) }
                                    showLoginOverlay = false
                                    loadPlatformData(plat)
                                } else {
                                    qrStatusText = "请包含 userid 与 token"
                                }
                            }
                            MusicPlatform.BODIAN -> {
                                bodianClient.setCredentialString(rawCookie)
                                if (bodianClient.hasCredential()) {
                                    updateSettings { it.copy(bodianCookie = rawCookie) }
                                    showLoginOverlay = false
                                    loadPlatformData(plat)
                                } else {
                                    qrStatusText = "请包含 bodian_uid 与 bodian_token"
                                }
                            }
                            else -> Unit
                        }
                    }
                },
                onClose = { showLoginOverlay = false },
            )
        }

        if (settings.showPerformanceHud) {
            PerformanceHudCard(
                colors = colors,
                fonts = fonts,
                fps = fps,
                renderWidth = renderWidth,
                renderHeight = renderHeight,
                heroCount = heroCdCount,
                rackCount = rackCdCount,
                aaLabel = if (settings.aaMode == AaMode.SSAA) "SSAA ${settings.aaScalePercent}%" else settings.aaMode.label,
                scopeLabel = settings.cdDetailScope.label,
                modifier = Modifier.align(Alignment.TopEnd),
            )
        }

        if (showInitOverlay) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.paper.copy(alpha = 0.84f)),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .padding(horizontal = 32.dp)
                        .background(colors.surface)
                        .border(0.8.dp, colors.amber)
                        .padding(horizontal = 24.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "RHINE LAB // RL-004",
                        color = colors.amber,
                        fontFamily = fonts.bold,
                        fontSize = 11.sp,
                        letterSpacing = 1.sp,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "OPTICAL ARCHIVE INITIALIZING…",
                        color = colors.ink,
                        fontFamily = fonts.bold,
                        fontSize = 15.sp,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "纯 Kotlin OpenGL ES 3.0 光学曲库正在同步",
                        color = colors.muted,
                        fontFamily = fonts.regular,
                        fontSize = 10.5.sp,
                    )
                }
            }
        }
    }
}

private fun sliceLoop(source: List<MusicTrack>, start: Int, count: Int): List<MusicTrack> {
    if (source.isEmpty()) return emptyList()
    return List(minOf(count, source.size)) { offset ->
        source[(start + offset) % source.size]
    }
}
