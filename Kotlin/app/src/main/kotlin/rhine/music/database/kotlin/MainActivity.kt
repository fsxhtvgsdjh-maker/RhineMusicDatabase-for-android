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
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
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
import rhine.music.database.kotlin.audio.UiSoundFeedback
import rhine.music.database.kotlin.data.LyricOffsetStore
import rhine.music.database.kotlin.data.LyricsCacheStore
import rhine.music.database.kotlin.data.PlaybackSession
import rhine.music.database.kotlin.data.RhineAppSettings
import rhine.music.database.kotlin.data.RhineHistoryStore
import rhine.music.database.kotlin.data.RhineSessionStore
import rhine.music.database.kotlin.data.RhineSettingsStore
import rhine.music.database.kotlin.data.UpdateChecker
import rhine.music.database.kotlin.data.toMusicTrack
import rhine.music.database.kotlin.data.toSessionTrack
import rhine.music.database.kotlin.protocol.AaMode
import rhine.music.database.kotlin.protocol.AnimationSpeed
import rhine.music.database.kotlin.protocol.ArchiveLane2Mode
import rhine.music.database.kotlin.protocol.ArchiveLane3Mode
import rhine.music.database.kotlin.protocol.AudioOutputPolicy
import rhine.music.database.kotlin.protocol.BodianApiClient
import rhine.music.database.kotlin.protocol.CdDetailScope
import rhine.music.database.kotlin.protocol.KugouApiClient
import rhine.music.database.kotlin.protocol.LocalMediaScanner
import rhine.music.database.kotlin.protocol.LyricDocument
import rhine.music.database.kotlin.protocol.MotionMode
import rhine.music.database.kotlin.protocol.MusicAlbum
import rhine.music.database.kotlin.protocol.MusicArtist
import rhine.music.database.kotlin.protocol.MusicComment
import rhine.music.database.kotlin.protocol.MusicPlatform
import rhine.music.database.kotlin.protocol.MusicPlaylistSummary
import rhine.music.database.kotlin.protocol.MusicSource
import rhine.music.database.kotlin.protocol.MusicTrack
import rhine.music.database.kotlin.protocol.NeteaseApiClient
import rhine.music.database.kotlin.protocol.NeteaseCrypto
import rhine.music.database.kotlin.protocol.QqMusicApiClient
import rhine.music.database.kotlin.protocol.SearchResult
import rhine.music.database.kotlin.protocol.SearchType
import rhine.music.database.kotlin.protocol.SirenApiClient
import rhine.music.database.kotlin.protocol.SinglePlayMode
import rhine.music.database.kotlin.protocol.SoundQuality
import rhine.music.database.kotlin.protocol.ThemeMode
import rhine.music.database.kotlin.scene3d.OpticalArchiveGlView
import rhine.music.database.kotlin.scene3d.OpticalSceneController
import rhine.music.database.kotlin.scene3d.SceneColumnSpec
import rhine.music.database.kotlin.ui.AlbumOverlay
import rhine.music.database.kotlin.ui.ArchiveScreen
import rhine.music.database.kotlin.ui.ArchiveSlotKey
import rhine.music.database.kotlin.ui.ArtistOverlay
import rhine.music.database.kotlin.ui.BottomPlayerAndNav
import rhine.music.database.kotlin.ui.CommentsOverlay
import rhine.music.database.kotlin.ui.DetailSheet
import rhine.music.database.kotlin.ui.DiscoverScreen
import rhine.music.database.kotlin.ui.MainNavTab
import rhine.music.database.kotlin.ui.PerformanceHudCard
import rhine.music.database.kotlin.ui.PlatformLoginOverlay
import rhine.music.database.kotlin.ui.PlatformPickerOverlay
import rhine.music.database.kotlin.ui.PlaybackMode
import rhine.music.database.kotlin.ui.PlaylistManagerOverlay
import rhine.music.database.kotlin.ui.PlaylistPickerOverlay
import rhine.music.database.kotlin.ui.QueueOverlay
import rhine.music.database.kotlin.ui.RhineColors
import rhine.music.database.kotlin.ui.BootOverlay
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
        val demiboldTf = android.graphics.Typeface.createFromAsset(assets, "RhineMiSans-demibold.otf")
        val boldTf = android.graphics.Typeface.createFromAsset(assets, "RhineMiSans-bold.otf")
        val fonts = RhineFonts(
            regular = FontFamily(androidx.compose.ui.text.font.Typeface(regularTf)),
            demibold = FontFamily(androidx.compose.ui.text.font.Typeface(demiboldTf)),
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
    val sessionStore = remember { RhineSessionStore(context) }
    val historyStore = remember { RhineHistoryStore(context) }
    val lyricsCache = remember { LyricsCacheStore(context) }
    val lyricOffsetStore = remember { LyricOffsetStore(context) }
    val uiSounds = remember { UiSoundFeedback(context) }
    val musicSource: MusicSource = when (settings.platform) {
        MusicPlatform.NETEASE -> neteaseClient
        MusicPlatform.QQ -> qqClient
        MusicPlatform.KUGOU -> kugouClient
        MusicPlatform.BODIAN -> bodianClient
        MusicPlatform.SIREN -> sirenClient
        MusicPlatform.LOCAL -> localScanner
    }

    fun updateSettings(transform: (RhineAppSettings) -> RhineAppSettings) {
        val next = transform(settings)
        settings = next
        settingsStore.save(next)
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
    // 3D 场景栏位：每栏一个歌单，切歌单时选中 CD 移到新栏，旧歌单仍留在原栏
    var customColumnKey by remember { mutableStateOf("") }
    var customColumnTitle by remember { mutableStateOf("") }
    var customColumnSeq by remember { mutableIntStateOf(0) }
    val sceneColumns = remember { mutableStateListOf<SceneColumn>() }
    var activeColumnKey by remember { mutableStateOf("") }
    var sceneColumnPlatform by remember { mutableStateOf(settings.platform) }
    var sirenCatalog by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var localTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }

    val visibleArchiveTabs = remember(settings) { buildArchiveTabs(settings) }
    var activeArchiveKey by remember { mutableStateOf(ArchiveSlotKey.LANE2) }
    val activeArchiveTab = remember(visibleArchiveTabs, activeArchiveKey) {
        visibleArchiveTabs.firstOrNull { it.key == activeArchiveKey } ?: visibleArchiveTabs.first()
    }

    fun newCustomColumnKey(): String = "custom:" + settings.platform.id + ":" + customColumnSeq++

    /** 以指定 key 打开一个自定义歌单栏（同一歌单复用同一栏）。 */
    fun openCustomColumn(tracks: List<MusicTrack>, key: String, title: String) {
        customPlaylistTracks = tracks
        customColumnKey = key
        customColumnTitle = title
    }

    /** 打开临时歌单栏：内容与当前自定义栏相同时复用，否则新建一栏。 */
    fun openAdhocColumn(tracks: List<MusicTrack>, title: String) {
        val same = customColumnKey.isNotBlank() &&
            customPlaylistTracks.size == tracks.size &&
            customPlaylistTracks.firstOrNull()?.cacheKey == tracks.firstOrNull()?.cacheKey
        if (same) {
            customPlaylistTracks = tracks
        } else {
            openCustomColumn(tracks, newCustomColumnKey(), title)
        }
    }

    fun closeCustomColumn() {
        customPlaylistTracks = emptyList()
        customColumnKey = ""
        customColumnTitle = ""
    }

    /** 拖到另一栏时切换到该栏对应的歌单来源。 */
    fun switchToColumn(column: SceneColumn) {
        activeColumnKey = column.key
        if (column.tabKey != null) {
            closeCustomColumn()
            activeArchiveKey = column.tabKey
        } else {
            openCustomColumn(column.tracks, column.key, column.title)
        }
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
    var audioCacheBytes by remember { mutableLongStateOf(0L) }
    var updateStatus by remember { mutableStateOf("") }
    var playbackError by remember { mutableStateOf("") }
    var consecutiveErrors by remember { mutableIntStateOf(0) }
    var volume by remember { mutableFloatStateOf(settings.volume) }

    var searchQuery by remember { mutableStateOf("") }
    var searchType by remember { mutableStateOf(SearchType.SONG) }
    var searchResult by remember { mutableStateOf<SearchResult?>(null) }
    var searchHistory by remember { mutableStateOf(historyStore.searchHistory()) }
    var playHistory by remember { mutableStateOf(historyStore.playHistory()) }
    var neteaseLikedIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    var showComments by remember { mutableStateOf(false) }
    var commentsTrack by remember { mutableStateOf<MusicTrack?>(null) }
    var comments by remember { mutableStateOf<List<MusicComment>>(emptyList()) }
    var commentsHot by remember { mutableStateOf(true) }
    var commentsPage by remember { mutableIntStateOf(1) }
    var commentsHasMore by remember { mutableStateOf(false) }
    var commentsLoading by remember { mutableStateOf(false) }

    var playlistPickerTrack by remember { mutableStateOf<MusicTrack?>(null) }
    var showPlaylistManager by remember { mutableStateOf(false) }
    var playlistBusy by remember { mutableStateOf(false) }

    var artistOverlay by remember { mutableStateOf<MusicArtist?>(null) }
    var artistSongs by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var artistAlbums by remember { mutableStateOf<List<MusicAlbum>>(emptyList()) }
    var artistSongsPage by remember { mutableIntStateOf(1) }
    var artistAlbumsPage by remember { mutableIntStateOf(1) }
    var artistHasMoreSongs by remember { mutableStateOf(false) }
    var artistHasMoreAlbums by remember { mutableStateOf(false) }
    var artistLoading by remember { mutableStateOf(false) }

    var albumOverlay by remember { mutableStateOf<MusicAlbum?>(null) }
    var albumTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var albumLoading by remember { mutableStateOf(false) }

    val neteaseLikedKeys = remember(neteaseLikedIds) {
        neteaseLikedIds.map { "${MusicPlatform.NETEASE.id}:$it" }.toSet()
    }
    val supportsLibraryActions = settings.platform == MusicPlatform.NETEASE && neteaseClient.hasLoginCookie()
    val supportsComments = settings.platform.supportsLogin

    var currentPlayingTrack by remember { mutableStateOf<MusicTrack?>(null) }
    var currentTrackKey by remember { mutableStateOf("") }
    var currentTrackTitle by remember { mutableStateOf("等待音轨") }
    var currentTrackSubtitle by remember { mutableStateOf("") }
    var currentAlbumName by remember { mutableStateOf("") }
    var currentQualityTag by remember { mutableStateOf("MEDIA3 + FADE") }
    var currentLyricDoc by remember { mutableStateOf(LyricDocument.EMPTY) }
    var lyricOffsetMs by remember { mutableLongStateOf(0L) }
    var currentIsCached by remember { mutableStateOf(false) }
    var currentCoverBmp by remember { mutableStateOf<Bitmap?>(null) }
    val displayLyrics = remember(currentLyricDoc, lyricOffsetMs) {
        if (lyricOffsetMs == 0L) currentLyricDoc else currentLyricDoc.withOffset(lyricOffsetMs)
    }

    val coverCache = remember { LruCache<String, Bitmap>(16) }
    var glViewRef by remember { mutableStateOf<OpticalArchiveGlView?>(null) }
    val trackListState = rememberLazyListState()
    val colors = remember(effectiveDark) { RhineColors.of(effectiveDark) }

    fun refreshCacheSummary() {
        val dirBytes = context.cacheDir?.listFiles()
            ?.filter { it.isFile || (it.isDirectory && it.name != "audio" && it.name != "lyrics") }
            ?.sumOf { entry ->
                if (entry.isFile) entry.length() else entry.walkTopDown().filter { it.isFile }.sumOf { it.length() }
            } ?: 0L
        val mb = dirBytes / 1_048_576.0
        val lyricsMb = lyricsCache.sizeBytes() / 1_048_576.0
        cacheSummaryText = "内存封面 ${coverCache.size()} 张 · 临时缓存 %.2f MiB · 歌词缓存 %.2f MiB".format(mb, lyricsMb)
    }

    LaunchedEffect(effectiveDark) {
        controller.setThemeDark(effectiveDark)
    }

    SideEffect {
        controller.detailScope = settings.cdDetailScope
        controller.discRotationEnabled = settings.discRotation
        controller.reducedMotion = settings.motionMode == MotionMode.REDUCED
        controller.animationSpeed = settings.animationSpeed.scale
        controller.cdRotationSpeed = settings.cdRotationSpeed.scale
        glViewRef?.renderer?.let { r ->
            r.renderScalePercent = settings.renderScalePercent
            r.aaMode = settings.aaMode
            r.aaScalePercent = settings.aaScalePercent
            r.fsrSharpnessPercent = settings.fsrSharpnessPercent
            r.profilingEnabled = settings.renderProfiling
            r.archiveMaskAlpha = settings.archiveMaskPercent / 100f
            r.vsyncEnabled = settings.vsyncEnabled
        }
    }

    SideEffect {
        uiSounds.enabled = settings.uiSounds
        uiSounds.musicActive = isPlaying
        audioPlayer.volume = volume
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
        MusicPlatform.NETEASE -> neteaseDailyTracks
        MusicPlatform.QQ -> qqHotTracks
        MusicPlatform.KUGOU -> kugouHotTracks
        MusicPlatform.BODIAN -> bodianHotTracks
        MusicPlatform.SIREN -> sirenCatalog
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
                    val base = sirenCatalog
                    when (activeArchiveTab.key) {
                        ArchiveSlotKey.LANE2 -> base.take(30)
                        ArchiveSlotKey.LANE3 -> sliceLoop(base, 30, 30)
                        ArchiveSlotKey.LIKED -> sliceLoop(base, 60, 30)
                        ArchiveSlotKey.ALBUMS -> sliceLoop(base, 90, 30)
                        ArchiveSlotKey.SEARCH -> sliceLoop(base, 120, 30)
                    }
                }
                MusicPlatform.NETEASE -> {
                    val base = neteaseDailyTracks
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
                    val base = qqHotTracks
                    when (activeArchiveTab.dataSource) {
                        "radar", "sub_playlists" -> qqSurgeTracks.ifEmpty { base }
                        "search" -> onlineSearchResults.ifEmpty { base }
                        else -> base
                    }
                }
                MusicPlatform.KUGOU -> {
                    val base = kugouHotTracks
                    when (activeArchiveTab.dataSource) {
                        "radar", "sub_playlists" -> kugouSurgeTracks.ifEmpty { base }
                        "search" -> onlineSearchResults.ifEmpty { base }
                        else -> base
                    }
                }
                MusicPlatform.BODIAN -> {
                    val base = bodianHotTracks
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

    // 当前列表所属的 3D 栏位：自定义歌单用 custom key，资料库各栏用「平台 + 栏位」
    val isCustomColumn = customPlaylistTracks.isNotEmpty() && activeArchiveTab.key != ArchiveSlotKey.SEARCH
    val currentColumnKey = if (isCustomColumn) {
        customColumnKey.ifBlank { "custom:pending" }
    } else {
        "tab:" + settings.platform.id + ":" + activeArchiveTab.key
    }
    val currentColumnTitle = if (isCustomColumn) {
        customColumnTitle.ifBlank { "当前歌单" }
    } else {
        activeArchiveTab.title + " · " + settings.platform.displayName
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

    fun prefetchCoverForColumn(columnKey: String, trackIdx: Int, track: MusicTrack) {
        if (track.id == "local-empty") return
        scope.launch {
            val bmp = fetchTrackCoverBitmap(track) ?: return@launch
            val coverId = controller.coverId(columnKey, trackIdx)
            if (coverId >= 0) {
                glViewRef?.renderer?.setCoverForId(coverId, bmp)
            }
            if (columnKey == activeColumnKey && trackIdx == selectedIdx) {
                glViewRef?.renderer?.setCoverBitmap(bmp)
                if (track.cacheKey == currentTrackKey) {
                    currentCoverBmp = bmp
                }
            }
        }
    }

    fun prefetchCoverForIndex(songIdx: Int, track: MusicTrack) {
        prefetchCoverForColumn(activeColumnKey, songIdx, track)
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
            currentLyricDoc = LyricDocument.EMPTY
            currentIsCached = false
            playbackError = ""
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
                    val coverId = controller.coverId(activeColumnKey, index)
                    if (coverId >= 0) glViewRef?.renderer?.setCoverForId(coverId, coverBmp)
                    if (index == selectedIdx) glViewRef?.renderer?.setCoverBitmap(coverBmp)
                    if (autoPlay) currentCoverBmp = coverBmp
                }

                if (autoPlay && resolved != null) {
                    currentAlbumName = resolved.albumName.ifBlank { track.album.ifBlank { track.platform.displayName } }
                    currentQualityTag = resolved.qualityTag
                } else if (track.platform == MusicPlatform.LOCAL && autoPlay) {
                    currentQualityTag = "LOCAL · PCM"
                }
                if (autoPlay) {
                    val onlineDoc = resolved?.lyrics
                    val doc = onlineDoc ?: lyricsCache.load(track.cacheKey) ?: LyricDocument.EMPTY
                    currentLyricDoc = doc
                    lyricOffsetMs = lyricOffsetStore.get(track.cacheKey)
                    if (onlineDoc != null && onlineDoc.lines.isNotEmpty()) {
                        lyricsCache.save(track.cacheKey, onlineDoc)
                    }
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
                    consecutiveErrors = 0
                    historyStore.addPlay(track.toSessionTrack())
                    playHistory = historyStore.playHistory()
                } else if (autoPlay) {
                    Log.w("RhinePlayback", "Empty streamUrl for ${track.platform}: ${track.title} (${track.id})")
                }
            }.onFailure { err ->
                Log.w("RhinePlayback", "resolvePlayback failed for ${track.platform}: ${track.title}", err)
            }
        }
    }

    fun stepPlayback(delta: Int, userInitiated: Boolean = true) {
        if (archiveTracks.isEmpty()) return
        val nextIndex = when (playbackMode) {
            PlaybackMode.SHUFFLE -> {
                if (archiveTracks.size > 1) {
                    var candidate = Random.nextInt(archiveTracks.size)
                    if (candidate == selectedIdx) candidate = (candidate + 1) % archiveTracks.size
                    candidate
                } else {
                    0
                }
            }
            else -> ((selectedIdx + delta) % archiveTracks.size + archiveTracks.size) % archiveTracks.size
        }
        selectedIdx = nextIndex
        controller.selectTrack(nextIndex)
        loadAndPlayTrack(nextIndex, autoPlay = true)
        if (userInitiated && !settings.keepListOnSwitch) {
            detailTargetPlaying = true
            isDetail = true
            controller.targetDetailMode = true
        }
    }

    fun saveSession() {
        val track = currentPlayingTrack ?: return
        val list = archiveTracks
        if (list.isEmpty()) return
        val idx = list.indexOfFirst { it.cacheKey == track.cacheKey }.takeIf { it >= 0 } ?: selectedIdx
        sessionStore.save(
            PlaybackSession(
                tracks = list.take(200).map { it.toSessionTrack() },
                index = idx.coerceIn(0, list.lastIndex),
                positionMs = audioPlayer.currentPositionMs,
                wasPlaying = isPlaying,
                savedAtMs = System.currentTimeMillis(),
            ),
        )
    }

    fun playFromList(track: MusicTrack, list: List<MusicTrack>) {
        val base = list.ifEmpty { listOf(track) }
        if (settings.singlePlayMode == SinglePlayMode.APPEND && archiveTracks.isNotEmpty()) {
            val appended = (archiveTracks.filter { it.cacheKey != track.cacheKey } + track).takeLast(100)
            val idx = appended.lastIndex.coerceAtLeast(0)
            if (customColumnKey.isBlank()) {
                customColumnKey = newCustomColumnKey()
                customColumnTitle = "播放队列"
            }
            customPlaylistTracks = appended
            if (activeArchiveKey == ArchiveSlotKey.SEARCH) activeArchiveKey = ArchiveSlotKey.LANE2
            selectedIdx = idx
            controller.selectTrack(idx)
            loadAndPlayTrack(idx, autoPlay = true, overrideList = appended)
        } else {
            val idx = base.indexOfFirst { it.cacheKey == track.cacheKey }.coerceAtLeast(0)
            openAdhocColumn(base, "播放队列")
            if (activeArchiveKey == ArchiveSlotKey.SEARCH) activeArchiveKey = ArchiveSlotKey.LANE2
            selectedIdx = idx
            controller.selectTrack(idx)
            loadAndPlayTrack(idx, autoPlay = true, overrideList = base)
        }
        activeNavTab = MainNavTab.ARCHIVE
        if (!settings.keepListOnSwitch) {
            detailTargetPlaying = false
            isDetail = true
            controller.targetDetailMode = true
        }
    }

    fun runSearch(keyword: String, type: SearchType, page: Int) {
        if (keyword.isBlank()) return
        scope.launch {
            isSearchingOnline = true
            val res = runCatching { musicSource.search(keyword, type, page, 30) }.getOrNull()
            if (res != null) {
                val previous = searchResult?.takeIf { it.type == type && page > 1 }
                searchResult = if (previous == null) {
                    res
                } else {
                    res.copy(
                        tracks = previous.tracks + res.tracks,
                        albums = previous.albums + res.albums,
                        artists = previous.artists + res.artists,
                        playlists = previous.playlists + res.playlists,
                    )
                }
                if (page <= 1 && res.itemCount > 0) {
                    historyStore.addSearch(keyword)
                    searchHistory = historyStore.searchHistory()
                }
                if (type == SearchType.SONG && page <= 1) {
                    onlineSearchResults = res.tracks
                }
            }
            isSearchingOnline = false
        }
    }

    fun openAlbum(album: MusicAlbum) {
        albumOverlay = album
        albumTracks = emptyList()
        albumLoading = true
        scope.launch {
            albumTracks = runCatching { musicSource.fetchAlbumTracks(album.id) }.getOrDefault(emptyList())
            albumLoading = false
        }
    }

    fun openArtist(artist: MusicArtist) {
        artistOverlay = artist
        artistSongs = emptyList()
        artistAlbums = emptyList()
        artistSongsPage = 1
        artistAlbumsPage = 1
        artistHasMoreSongs = false
        artistHasMoreAlbums = false
        artistLoading = true
        scope.launch {
            val songs = runCatching { musicSource.fetchArtistSongs(artist.id, 1, 30) }.getOrNull()
            val albums = runCatching { musicSource.fetchArtistAlbums(artist.id, 1, 30) }.getOrNull()
            artistSongs = songs?.tracks.orEmpty()
            artistAlbums = albums?.albums.orEmpty()
            artistHasMoreSongs = songs?.hasMore == true
            artistHasMoreAlbums = albums?.hasMore == true
            artistLoading = false
        }
    }

    fun loadMoreArtistSongs() {
        val artist = artistOverlay ?: return
        if (artistLoading) return
        val page = artistSongsPage + 1
        scope.launch {
            artistLoading = true
            val res = runCatching { musicSource.fetchArtistSongs(artist.id, page, 30) }.getOrNull()
            if (res != null) {
                artistSongs = artistSongs + res.tracks
                artistHasMoreSongs = res.hasMore
                artistSongsPage = page
            }
            artistLoading = false
        }
    }

    fun loadMoreArtistAlbums() {
        val artist = artistOverlay ?: return
        if (artistLoading) return
        val page = artistAlbumsPage + 1
        scope.launch {
            artistLoading = true
            val res = runCatching { musicSource.fetchArtistAlbums(artist.id, page, 30) }.getOrNull()
            if (res != null) {
                artistAlbums = artistAlbums + res.albums
                artistHasMoreAlbums = res.hasMore
                artistAlbumsPage = page
            }
            artistLoading = false
        }
    }

    fun openPlaylist(playlist: MusicPlaylistSummary) {
        scope.launch {
            val tracks = runCatching { musicSource.fetchPlaylistTracks(playlist.id) }.getOrDefault(emptyList())
            if (tracks.isNotEmpty()) {
                openCustomColumn(tracks, "custom:" + playlist.platform.id + ":pl:" + playlist.id, playlist.title)
                if (activeArchiveKey == ArchiveSlotKey.SEARCH) activeArchiveKey = ArchiveSlotKey.LANE2
                selectedIdx = 0
                controller.selectTrack(0)
                activeNavTab = MainNavTab.ARCHIVE
                loadAndPlayTrack(0, autoPlay = true, overrideList = tracks)
                settingsBanner = "已载入歌单「${playlist.title}」"
                if (!settings.keepListOnSwitch) {
                    detailTargetPlaying = true
                    isDetail = true
                    controller.targetDetailMode = true
                }
            } else {
                settingsBanner = "歌单「${playlist.title}」暂无可播曲目"
            }
        }
    }

    fun loadComments(page: Int) {
        val track = commentsTrack ?: return
        scope.launch {
            commentsLoading = true
            val list = runCatching { musicSource.fetchComments(track.id, commentsHot, page, 20) }.getOrDefault(emptyList())
            comments = if (page <= 1) list else comments + list
            commentsHasMore = list.size >= 20
            commentsPage = page
            commentsLoading = false
        }
    }

    fun openComments(track: MusicTrack) {
        commentsTrack = track
        comments = emptyList()
        commentsPage = 1
        commentsHasMore = false
        commentsHot = true
        showComments = true
        loadComments(page = 1)
    }

    fun toggleLike(track: MusicTrack) {
        if (track.platform != MusicPlatform.NETEASE) return
        val liked = neteaseLikedIds.contains(track.id)
        scope.launch {
            neteaseClient.setSongLiked(track.id, !liked)
                .onSuccess {
                    neteaseLikedIds = if (liked) neteaseLikedIds - track.id else neteaseLikedIds + track.id
                    settingsBanner = if (liked) "已取消喜欢「${track.title}」" else "已添加到喜欢的歌曲"
                }
                .onFailure { err -> settingsBanner = "操作失败：${err.message ?: "请先登录"}" }
        }
    }

    fun refreshUserPlaylists() {
        val acc = settings.neteaseAccount ?: return
        scope.launch {
            runCatching { neteaseClient.fetchUserPlaylists(acc.uid) }
                .onSuccess { neteaseUserPlaylists = it }
        }
    }

    fun createPlaylist(name: String) {
        if (name.isBlank()) return
        scope.launch {
            playlistBusy = true
            neteaseClient.createPlaylist(name)
                .onSuccess {
                    refreshUserPlaylists()
                    settingsBanner = "已创建歌单「$name」"
                }
                .onFailure { err -> settingsBanner = "创建歌单失败：${err.message ?: "未知错误"}" }
            playlistBusy = false
        }
    }

    fun renamePlaylist(playlist: MusicPlaylistSummary, name: String) {
        if (name.isBlank()) return
        scope.launch {
            playlistBusy = true
            neteaseClient.renamePlaylist(playlist.id, name)
                .onSuccess {
                    refreshUserPlaylists()
                    settingsBanner = "已重命名为「$name」"
                }
                .onFailure { err -> settingsBanner = "重命名失败：${err.message ?: "未知错误"}" }
            playlistBusy = false
        }
    }

    fun deletePlaylist(playlist: MusicPlaylistSummary) {
        scope.launch {
            playlistBusy = true
            neteaseClient.deletePlaylist(playlist.id)
                .onSuccess {
                    refreshUserPlaylists()
                    settingsBanner = "已删除歌单「${playlist.title}」"
                }
                .onFailure { err -> settingsBanner = "删除失败：${err.message ?: "未知错误"}" }
            playlistBusy = false
        }
    }

    fun addTrackToPlaylist(playlist: MusicPlaylistSummary, track: MusicTrack) {
        scope.launch {
            playlistBusy = true
            neteaseClient.addTracksToPlaylist(playlist.id, listOf(track.id))
                .onSuccess { settingsBanner = "已添加到歌单「${playlist.title}」" }
                .onFailure { err -> settingsBanner = "添加失败：${err.message ?: "未知错误"}" }
            playlistBusy = false
        }
    }

    fun adjustLyricOffset(delta: Long) {
        val track = currentPlayingTrack ?: return
        val next = (lyricOffsetMs + delta).coerceIn(-1000L, 1000L)
        lyricOffsetMs = next
        lyricOffsetStore.set(track.cacheKey, next)
    }

    fun stepVolume(delta: Float) {
        val next = (volume + delta).coerceIn(0f, 1f)
        volume = next
        updateSettings { it.copy(volume = next) }
    }

    fun removeFromQueue(index: Int) {
        if (index !in archiveTracks.indices || index == selectedIdx) return
        val updated = archiveTracks.toMutableList().apply { removeAt(index) }
        if (customColumnKey.isBlank()) {
            customColumnKey = newCustomColumnKey()
            customColumnTitle = "播放队列"
        }
        customPlaylistTracks = updated
        if (activeArchiveKey == ArchiveSlotKey.SEARCH) activeArchiveKey = ArchiveSlotKey.LANE2
        if (index < selectedIdx) {
            selectedIdx -= 1
            controller.selectTrack(selectedIdx)
        }
    }

    fun checkForUpdate(silent: Boolean) {
        scope.launch {
            if (!silent) updateStatus = "正在检查原项目最新版本…"
            val release = runCatching {
                UpdateChecker.fetchLatestRelease("Rhine-Music-Database/Rhine-Music-Database")
            }.getOrNull()
            updateStatus = if (release == null) {
                "无法获取原项目版本信息"
            } else {
                "原项目最新版本 ${release.tagName} · ${release.publishedAt.take(10)}"
            }
        }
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
                    runCatching { neteaseLikedIds = neteaseClient.fetchLikedSongIds(acc.uid).toSet() }
                }
            }

            MusicPlatform.QQ -> scope.launch {
                val charts = runCatching { qqClient.fetchToplists() }.getOrDefault(emptyList())
                qqPlaylists = charts
                val hotId = charts.pickChartId("巅峰")?.toIntOrNull() ?: 26
                val surgeId = charts.pickChartId("飙升")?.toIntOrNull() ?: 62
                runCatching { qqHotTracks = qqClient.fetchToplistTracks(hotId, 30) }
                runCatching { qqSurgeTracks = qqClient.fetchToplistTracks(surgeId, 30) }
            }

            MusicPlatform.KUGOU -> scope.launch {
                val charts = runCatching { kugouClient.fetchRankCharts() }.getOrDefault(emptyList())
                kugouPlaylists = charts
                val hotId = charts.pickChartId("TOP500", "热歌") ?: "8888"
                val surgeId = charts.pickChartId("飙升") ?: "6666"
                runCatching { kugouHotTracks = kugouClient.fetchRankTracks(hotId, 30) }
                runCatching { kugouSurgeTracks = kugouClient.fetchRankTracks(surgeId, 30) }
            }

            MusicPlatform.BODIAN -> scope.launch {
                val charts = runCatching { bodianClient.fetchCharts() }.getOrDefault(emptyList())
                bodianPlaylists = charts
                val hotId = charts.firstOrNull()?.id ?: "16"
                val newId = charts.getOrNull(1)?.id ?: "17"
                runCatching { bodianHotTracks = bodianClient.fetchChartTracks(hotId, 30) }
                runCatching { bodianNewTracks = bodianClient.fetchChartTracks(newId, 30) }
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

    val liveArchiveTracks by rememberUpdatedState(archiveTracks)

    DisposableEffect(Unit) {
        uiSounds.preload()
        audioPlayer.onStateChanged = { playing ->
            isPlaying = playing
            controller.isPlaying = playing
        }
        audioPlayer.onTrackEnded = {
            when (playbackMode) {
                PlaybackMode.LOOP_ONE -> audioPlayer.replayCurrent()
                PlaybackMode.ORDER -> {
                    if (selectedIdx >= liveArchiveTracks.lastIndex) {
                        isPlaying = false
                        controller.isPlaying = false
                    } else {
                        stepPlayback(1, userInitiated = false)
                    }
                }
                else -> stepPlayback(1, userInitiated = false)
            }
        }
        audioPlayer.onNextRequested = { stepPlayback(1) }
        audioPlayer.onPrevRequested = { stepPlayback(-1) }
        audioPlayer.onPlaybackError = { message ->
            playbackError = message
            consecutiveErrors += 1
            if (consecutiveErrors <= 2 && liveArchiveTracks.size > 1) {
                stepPlayback(1, userInitiated = false)
            } else {
                isPlaying = false
                controller.isPlaying = false
            }
        }
        controller.onCellChanged = { key, idx ->
            val column = sceneColumns.firstOrNull { it.key == key }
            if (key != activeColumnKey && column != null) {
                switchToColumn(column)
                selectedIdx = idx
                uiSounds.playSelection()
                loadAndPlayTrack(idx, autoPlay = false, overrideList = column.tracks)
            } else {
                selectedIdx = idx
                uiSounds.playSelection()
                loadAndPlayTrack(idx, autoPlay = false)
            }
        }
        controller.onCellTapped = { key, idx ->
            val column = sceneColumns.firstOrNull { it.key == key }
            if (column != null) {
                if (key != activeColumnKey) switchToColumn(column)
                selectedIdx = idx
                uiSounds.playSelection()
                loadAndPlayTrack(idx, autoPlay = true, overrideList = column.tracks)
            }
        }
        onDispose {
            audioPlayer.release()
            uiSounds.release()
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

    LaunchedEffect(settings.audioCacheLimitMb) {
        audioPlayer.configureAudioCache(settings.audioCacheLimitMb)
    }

    LaunchedEffect(Unit) {
        val restored = sessionStore.load()
        if (restored != null && restored.tracks.isNotEmpty()) {
            val list = restored.tracks.map { it.toMusicTrack() }
            val idx = restored.index.coerceIn(0, list.lastIndex)
            openCustomColumn(list, "custom:session", "上次播放")
            selectedIdx = idx
            controller.selectTrack(idx)
            val track = list[idx]
            currentPlayingTrack = track
            currentTrackKey = track.cacheKey
            currentTrackTitle = track.title
            currentTrackSubtitle = track.artist
            currentAlbumName = track.album.ifBlank { track.platform.displayName }
            currentQualityTag = "RESTORED"
            currentLyricDoc = lyricsCache.load(track.cacheKey) ?: LyricDocument.EMPTY
            lyricOffsetMs = lyricOffsetStore.get(track.cacheKey)
            if (restored.wasPlaying && track.platform == MusicPlatform.LOCAL) {
                loadAndPlayTrack(idx, autoPlay = true, overrideList = list)
            }
        }
        if (settings.checkUpdateOnStartup) {
            checkForUpdate(silent = true)
        }
    }

    LaunchedEffect(currentTrackKey, isPlaying) {
        saveSession()
    }

    LaunchedEffect(currentTrackKey) {
        while (currentPlayingTrack != null) {
            delay(5000L)
            saveSession()
        }
    }

    LaunchedEffect(settingsBanner) {
        if (settingsBanner.isNotBlank()) {
            delay(3200L)
            settingsBanner = ""
        }
    }

    LaunchedEffect(playbackError) {
        if (playbackError.isNotBlank()) {
            delay(4000L)
            playbackError = ""
        }
    }

    LaunchedEffect(currentColumnKey, archiveTracks, selectedIdx) {
        if (sceneColumnPlatform != settings.platform) {
            sceneColumnPlatform = settings.platform
            sceneColumns.clear()
        }
        val column = SceneColumn(
            key = currentColumnKey,
            title = currentColumnTitle,
            tracks = archiveTracks,
            tabKey = if (isCustomColumn) null else activeArchiveTab.key,
        )
        val existing = sceneColumns.indexOfFirst { it.key == currentColumnKey }
        if (existing >= 0) sceneColumns[existing] = column else sceneColumns.add(column)
        while (sceneColumns.size > 8) {
            val drop = sceneColumns.firstOrNull { it.key != currentColumnKey } ?: break
            sceneColumns.remove(drop)
        }
        activeColumnKey = currentColumnKey
        controller.syncColumns(
            sceneColumns.map { SceneColumnSpec(it.key, it.title, it.tracks.size) },
            activeColumnKey,
        )
        if (!controller.isUserScrolling) {
            controller.selectTrack(selectedIdx)
        }
        // 当前栏：左 4 右 10 邻卡封面
        if (archiveTracks.isNotEmpty()) {
            for (delta in OpticalSceneController.HERO_MIN..OpticalSceneController.HERO_MAX) {
                val idx = ((selectedIdx + delta) % archiveTracks.size + archiveTracks.size) % archiveTracks.size
                prefetchCoverForColumn(currentColumnKey, idx, archiveTracks[idx])
            }
        }
        // 其它栏：缩小窗口预取，旧歌单留在原栏时也有封面
        for (other in sceneColumns) {
            if (other.key == currentColumnKey || other.tracks.isEmpty()) continue
            val focus = selectedIdx.coerceIn(0, other.tracks.lastIndex)
            for (delta in -2..4) {
                val idx = ((focus + delta) % other.tracks.size + other.tracks.size) % other.tracks.size
                prefetchCoverForColumn(other.key, idx, other.tracks[idx])
            }
        }
    }

    LaunchedEffect(showInitOverlay) {
        if (showInitOverlay) {
            // 开屏时间轴由场景控制器持有；BootOverlay 读到 BootTimeline.DURATION 后回调关闭浮层。
            controller.startBoot()
            uiSounds.playStartupVoice()
        }
    }

    LaunchedEffect(activeNavTab) {
        if (activeNavTab == MainNavTab.SETTINGS) {
            refreshCacheSummary()
            audioCacheBytes = audioPlayer.audioCacheBytes()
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
            currentIsCached = audioPlayer.isCurrentCached()
            delay(if (isPlaying || isDetail || settings.showPerformanceHud) 250L else 500L)
        }
    }

    BackHandler(
        enabled = showLoginOverlay || showPlatformPicker || showQueue || showComments ||
            playlistPickerTrack != null || showPlaylistManager || artistOverlay != null ||
            albumOverlay != null || isDetail || activeNavTab != MainNavTab.ARCHIVE,
    ) {
        when {
            showLoginOverlay -> showLoginOverlay = false
            showPlatformPicker -> showPlatformPicker = false
            showComments -> {
                showComments = false
                uiSounds.playSurfaceClose()
            }
            playlistPickerTrack != null -> {
                playlistPickerTrack = null
                uiSounds.playSurfaceClose()
            }
            showPlaylistManager -> {
                showPlaylistManager = false
                uiSounds.playSurfaceClose()
            }
            artistOverlay != null -> {
                artistOverlay = null
                uiSounds.playSurfaceClose()
            }
            albumOverlay != null -> {
                albumOverlay = null
                uiSounds.playSurfaceClose()
            }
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
                lyrics = if (detailIsPlayingTrack) displayLyrics else LyricDocument.EMPTY,
                showTranslation = settings.lyricsTranslation,
                showWordHighlight = settings.lyricsWordHighlight,
                lyricOffsetMs = if (detailIsPlayingTrack) lyricOffsetMs else 0L,
                volume = volume,
                isLiked = detailTrack != null &&
                    neteaseLikedKeys.contains("${detailTrack.platform.id}:${detailTrack.id}"),
                isCached = detailIsPlayingTrack && currentIsCached,
                supportsLibraryActions = supportsLibraryActions,
                supportsComments = supportsComments,
                cdRotationSpeed = settings.cdRotationSpeed.scale,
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
                onOpenQueue = {
                    showQueue = true
                    uiSounds.playSurfaceOpen()
                },
                onToggleLike = { detailTrack?.let { track -> toggleLike(track) } },
                onOpenAddToPlaylist = {
                    detailTrack?.let { track ->
                        playlistPickerTrack = track
                        refreshUserPlaylists()
                        uiSounds.playSurfaceOpen()
                    }
                },
                onOpenComments = { detailTrack?.let { track -> openComments(track) } },
                onAdjustOffset = { delta -> adjustLyricOffset(delta) },
                onResetOffset = { adjustLyricOffset(-lyricOffsetMs) },
                onStepVolume = { delta -> stepVolume(delta) },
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
                                    closeCustomColumn()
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
                                    loadAndPlayTrack(idx, autoPlay = true)
                                    if (!settings.keepListOnSwitch) {
                                        detailTargetPlaying = true
                                        isDetail = true
                                        controller.targetDetailMode = true
                                    }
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
                                            openCustomColumn(plTracks, "custom:" + pl.platform.id + ":pl:" + pl.id, pl.title)
                                            if (activeArchiveKey == ArchiveSlotKey.SEARCH) {
                                                activeArchiveKey = ArchiveSlotKey.LANE2
                                            }
                                            selectedIdx = 0
                                            controller.selectTrack(0)
                                            activeNavTab = MainNavTab.ARCHIVE
                                            loadAndPlayTrack(0, autoPlay = true, overrideList = plTracks)
                                        }
                                    }
                                },
                                onPlayTrack = { idx ->
                                    val list = if (settings.platform == MusicPlatform.LOCAL) localTracks else sirenCatalog
                                    closeCustomColumn()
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
                                query = searchQuery,
                                onQueryChange = { searchQuery = it },
                                searchType = searchType,
                                onSelectType = { searchType = it },
                                result = searchResult,
                                isSearching = isSearchingOnline,
                                history = searchHistory,
                                onApplyHistory = { searchQuery = it },
                                onClearHistory = {
                                    historyStore.clearSearch()
                                    searchHistory = historyStore.searchHistory()
                                },
                                fallbackTracks = currentFallbackTracks,
                                likedKeys = neteaseLikedKeys,
                                supportsLibraryActions = supportsLibraryActions,
                                supportsComments = supportsComments,
                                onRunSearch = { keyword, type -> runSearch(keyword, type, 1) },
                                onLoadMore = {
                                    val q = searchQuery.trim()
                                    if (q.isNotEmpty()) {
                                        runSearch(q, searchType, (searchResult?.page ?: 1) + 1)
                                    }
                                },
                                onPlayTrack = { track ->
                                    val songs = searchResult?.takeIf { it.type == SearchType.SONG }?.tracks.orEmpty()
                                    val list = when {
                                        songs.any { it.cacheKey == track.cacheKey } -> songs
                                        currentFallbackTracks.any { it.cacheKey == track.cacheKey } -> currentFallbackTracks
                                        else -> listOf(track)
                                    }
                                    playFromList(track, list)
                                },
                                onOpenAlbum = { album -> openAlbum(album) },
                                onOpenPlaylist = { pl -> openPlaylist(pl) },
                                onOpenArtist = { artist -> openArtist(artist) },
                                onToggleLike = { track -> toggleLike(track) },
                                onAddToPlaylist = { track ->
                                    playlistPickerTrack = track
                                    refreshUserPlaylists()
                                },
                                onOpenComments = { track -> openComments(track) },
                            )
                        }

                        MainNavTab.SETTINGS -> {
                            val renderScaleSteps = listOf(50, 60, 75, 85, 90, 100)
                            val versionName = runCatching {
                                @Suppress("DEPRECATION")
                                context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "V1.1.0"
                            }.getOrDefault("V1.1.0")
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
                                audioCacheSummaryText = if (settings.audioCacheLimitMb <= 0) {
                                    "音频缓存 %.1f MiB · 已关闭".format(audioCacheBytes / 1_048_576.0)
                                } else {
                                    "音频缓存 %.1f MiB / 上限 %d MiB".format(
                                        audioCacheBytes / 1_048_576.0,
                                        settings.audioCacheLimitMb,
                                    )
                                },
                                updateStatusText = updateStatus,
                                searchHistoryCount = searchHistory.size,
                                playHistoryCount = playHistory.size,
                                playlistCount = neteaseUserPlaylists.size,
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
                                        neteaseLikedIds = emptySet()
                                        loadPlatformData(settings.platform)
                                    },
                                    onOpenPlaylistManager = {
                                        refreshUserPlaylists()
                                        showPlaylistManager = true
                                        uiSounds.playSurfaceOpen()
                                    },
                                    onSelectQuality = { next ->
                                        updateSettings { it.copy(soundQuality = next) }
                                    },
                                    onSelectAudioOutputPolicy = { next ->
                                        updateSettings { it.copy(audioOutputPolicy = next) }
                                        settingsBanner = "输出格式已切换为「${next.label}」，重新启动应用后生效"
                                    },
                                    onSelectAlternateSource = { enabled ->
                                        updateSettings { it.copy(alternateSource = enabled) }
                                    },
                                    onSelectSinglePlayMode = { next ->
                                        updateSettings { it.copy(singlePlayMode = next) }
                                    },
                                    onSelectDetailAutoplay = { enabled ->
                                        updateSettings { it.copy(detailAutoplay = enabled) }
                                    },
                                    onSelectKeepListOnSwitch = { enabled ->
                                        updateSettings { it.copy(keepListOnSwitch = enabled) }
                                    },
                                    onStepVolume = { delta -> stepVolume(delta / 100f) },
                                    onSelectLyricsTranslation = { enabled ->
                                        updateSettings { it.copy(lyricsTranslation = enabled) }
                                    },
                                    onSelectLyricsWordHighlight = { enabled ->
                                        updateSettings { it.copy(lyricsWordHighlight = enabled) }
                                    },
                                    onSelectUiSounds = { enabled ->
                                        updateSettings { it.copy(uiSounds = enabled) }
                                    },
                                    onSelectShowLiked = { enabled -> updateSettings { it.copy(showLikedTab = enabled) } },
                                    onSelectLane2 = { next ->
                                        updateSettings { it.copy(lane2Mode = next) }
                                    },
                                    onSelectLane3 = { next ->
                                        updateSettings { it.copy(lane3Mode = next) }
                                    },
                                    onSelectShowAlbums = { enabled -> updateSettings { it.copy(showAlbumsTab = enabled) } },
                                    onSelectShowSearch = { enabled -> updateSettings { it.copy(showSearchTab = enabled) } },
                                    onSelectThemeMode = { nextMode ->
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
                                    onSelectStartupAnimation = { enabled ->
                                        updateSettings { it.copy(startupAnimation = enabled) }
                                    },
                                    onReplayInit = {
                                        activeNavTab = MainNavTab.ARCHIVE
                                        // 浮层正在播时 showInitOverlay 不变，LaunchedEffect 不会重跑，这里直接重置时间轴。
                                        controller.startBoot()
                                        showInitOverlay = true
                                    },
                                    onSelectVsync = { enabled ->
                                        updateSettings { it.copy(vsyncEnabled = enabled) }
                                    },
                                    onStepRenderScale = { dir ->
                                        val curIdx = renderScaleSteps.indexOfFirst { it == settings.renderScalePercent }
                                            .let { if (it >= 0) it else 3 }
                                        val nextScale = renderScaleSteps[(curIdx + dir).coerceIn(0, renderScaleSteps.lastIndex)]
                                        updateSettings { it.copy(renderScalePercent = nextScale) }
                                    },
                                    onSelectAaMode = { next ->
                                        updateSettings { it.copy(aaMode = next) }
                                    },
                                    onStepAaScale = { delta ->
                                        val nextScale = (settings.aaScalePercent + delta).coerceIn(100, 200)
                                        updateSettings { it.copy(aaScalePercent = nextScale) }
                                    },
                                    onStepFsrSharpness = { delta ->
                                        val next = (settings.fsrSharpnessPercent + delta).coerceIn(0, 100)
                                        updateSettings { it.copy(fsrSharpnessPercent = next) }
                                    },
                                    onSelectCdDetailScope = { next ->
                                        updateSettings { it.copy(cdDetailScope = next) }
                                        settingsBanner = "CD 细节视野已切换：${next.label}"
                                    },
                                    onSelectMotionMode = { next ->
                                        updateSettings { it.copy(motionMode = next) }
                                    },
                                    onSelectAnimationSpeed = { next ->
                                        updateSettings { it.copy(animationSpeed = next) }
                                        settingsBanner = "其他动画播放速度已切换为 ${next.label}"
                                    },
                                    onSelectCdRotationSpeed = { next ->
                                        updateSettings { it.copy(cdRotationSpeed = next) }
                                        settingsBanner = "CD 与暂停键圆圈旋转速度已切换为 ${next.label}"
                                    },
                                    onSelectDiscRotation = { enabled ->
                                        updateSettings { it.copy(discRotation = enabled) }
                                    },
                                    onClearCache = {
                                        coverCache.evictAll()
                                        glViewRef?.renderer?.clearCoverTextures()
                                        context.cacheDir?.listFiles()
                                            ?.filter { it.name != "audio" && it.name != "lyrics" }
                                            ?.forEach { it.deleteRecursively() }
                                        refreshCacheSummary()
                                        settingsBanner = "已清理封面纹理与磁盘临时缓存"
                                    },
                                    onSelectAudioCacheLimit = { next ->
                                        updateSettings { it.copy(audioCacheLimitMb = next) }
                                        settingsBanner = if (next <= 0) "音频缓存已关闭" else "音频缓存上限 $next MiB"
                                    },
                                    onClearAudioCache = {
                                        scope.launch {
                                            audioPlayer.clearAudioCache()
                                            audioCacheBytes = audioPlayer.audioCacheBytes()
                                            settingsBanner = "已清除音频缓存"
                                        }
                                    },
                                    onClearSearchHistory = {
                                        historyStore.clearSearch()
                                        searchHistory = historyStore.searchHistory()
                                        onlineSearchResults = emptyList()
                                        settingsBanner = "已清空搜索历史"
                                    },
                                    onClearPlayHistory = {
                                        historyStore.clearPlay()
                                        playHistory = historyStore.playHistory()
                                        settingsBanner = "已清空播放历史"
                                    },
                                    onSelectPerformanceHud = { enabled ->
                                        updateSettings { it.copy(showPerformanceHud = enabled) }
                                    },
                                    onSelectRenderProfiling = { enabled ->
                                        updateSettings { it.copy(renderProfiling = enabled) }
                                    },
                                    onRestoreDefaults = {
                                        val restored = settings.restoredDefaults()
                                        updateSettings { restored }
                                        settingsBanner = "已恢复默认终端与渲染设置（登录状态已保留）"
                                    },
                                    onSelectCheckUpdate = { enabled ->
                                        updateSettings { it.copy(checkUpdateOnStartup = enabled) }
                                    },
                                    onCheckUpdateNow = { checkForUpdate(silent = false) },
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
                onRemoveTrack = { idx -> removeFromQueue(idx) },
                onClose = { showQueue = false },
            )
        }

        if (showComments) {
            CommentsOverlay(
                colors = colors,
                fonts = fonts,
                trackTitle = commentsTrack?.title.orEmpty(),
                comments = comments,
                isLoading = commentsLoading,
                hotSort = commentsHot,
                hasMore = commentsHasMore,
                onToggleSort = {
                    commentsHot = !commentsHot
                    comments = emptyList()
                    loadComments(page = 1)
                },
                onLoadMore = { loadComments(commentsPage + 1) },
                onClose = {
                    showComments = false
                    uiSounds.playSurfaceClose()
                },
            )
        }

        playlistPickerTrack?.let { pickTrack ->
            PlaylistPickerOverlay(
                colors = colors,
                fonts = fonts,
                trackTitle = pickTrack.title,
                playlists = neteaseUserPlaylists,
                isBusy = playlistBusy,
                onSelect = { pl ->
                    addTrackToPlaylist(pl, pickTrack)
                    playlistPickerTrack = null
                },
                onCreate = { name -> createPlaylist(name) },
                onClose = {
                    playlistPickerTrack = null
                    uiSounds.playSurfaceClose()
                },
            )
        }

        if (showPlaylistManager) {
            PlaylistManagerOverlay(
                colors = colors,
                fonts = fonts,
                playlists = neteaseUserPlaylists,
                isBusy = playlistBusy,
                onOpen = { pl ->
                    showPlaylistManager = false
                    openPlaylist(pl)
                },
                onCreate = { name -> createPlaylist(name) },
                onRename = { pl, name -> renamePlaylist(pl, name) },
                onDelete = { pl -> deletePlaylist(pl) },
                onClose = {
                    showPlaylistManager = false
                    uiSounds.playSurfaceClose()
                },
            )
        }

        artistOverlay?.let { artist ->
            ArtistOverlay(
                colors = colors,
                fonts = fonts,
                artist = artist,
                songs = artistSongs,
                albums = artistAlbums,
                isLoading = artistLoading,
                hasMoreSongs = artistHasMoreSongs,
                hasMoreAlbums = artistHasMoreAlbums,
                onPlayAll = {
                    artistSongs.firstOrNull()?.let { track -> playFromList(track, artistSongs) }
                },
                onPlayTrack = { idx ->
                    artistSongs.getOrNull(idx)?.let { track -> playFromList(track, artistSongs) }
                },
                onOpenAlbum = { album ->
                    artistOverlay = null
                    openAlbum(album)
                },
                onLoadMoreSongs = { loadMoreArtistSongs() },
                onLoadMoreAlbums = { loadMoreArtistAlbums() },
                onClose = {
                    artistOverlay = null
                    uiSounds.playSurfaceClose()
                },
            )
        }

        albumOverlay?.let { album ->
            AlbumOverlay(
                colors = colors,
                fonts = fonts,
                album = album,
                tracks = albumTracks,
                isLoading = albumLoading,
                onPlayAll = {
                    albumTracks.firstOrNull()?.let { track -> playFromList(track, albumTracks) }
                },
                onPlayTrack = { idx ->
                    albumTracks.getOrNull(idx)?.let { track -> playFromList(track, albumTracks) }
                },
                onClose = {
                    albumOverlay = null
                    uiSounds.playSurfaceClose()
                },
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
                        closeCustomColumn()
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

        val bannerText = playbackError.ifBlank {
            if (activeNavTab == MainNavTab.SETTINGS) "" else settingsBanner
        }
        if (bannerText.isNotBlank()) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .background(colors.surface)
                    .border(0.8.dp, if (playbackError.isNotBlank()) colors.amber else colors.line)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Text(
                    text = bannerText,
                    color = colors.ink,
                    fontFamily = fonts.regular,
                    fontSize = 11.sp,
                )
            }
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
            BootOverlay(
                bootElapsed = { controller.bootElapsed },
                bootActive = { controller.bootActive },
                colors = colors,
                fonts = fonts,
                onSkip = {
                    controller.skipBoot()
                    showInitOverlay = false
                },
                onFinished = { showInitOverlay = false },
            )
        }
    }
}

/** 3D 场景的一栏：一个歌单及其来源（资料库栏位或自定义歌单）。 */
private data class SceneColumn(
    val key: String,
    val title: String,
    val tracks: List<MusicTrack>,
    val tabKey: ArchiveSlotKey?,
)

/** 按标题关键字从已拉取的榜单列表里挑出榜单 ID，避免在界面层写死各平台榜单 ID。 */
private fun List<MusicPlaylistSummary>.pickChartId(vararg keywords: String): String? =
    firstOrNull { chart -> keywords.any { chart.title.contains(it, ignoreCase = true) } }?.id

private fun sliceLoop(source: List<MusicTrack>, start: Int, count: Int): List<MusicTrack> {
    if (source.isEmpty()) return emptyList()
    return List(minOf(count, source.size)) { offset ->
        source[(start + offset) % source.size]
    }
}
