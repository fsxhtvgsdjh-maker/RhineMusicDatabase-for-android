package rhine.music.database.kotlin

import kotlinx.coroutines.NonCancellable
import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.util.LruCache
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import rhine.music.database.kotlin.audio.DspConfig
import rhine.music.database.kotlin.audio.RhineAudioPlayer
import rhine.music.database.kotlin.audio.RhineMediaService
import rhine.music.database.kotlin.audio.CachedAudioExporter
import rhine.music.database.kotlin.audio.SongCacheCancelledException
import rhine.music.database.kotlin.audio.SongCacheEngine
import rhine.music.database.kotlin.audio.PlaybackFailurePolicy
import rhine.music.database.kotlin.audio.PlaybackRetry
import rhine.music.database.kotlin.audio.SongCacheKeys
import rhine.music.database.kotlin.audio.UiSoundFeedback
import rhine.music.database.kotlin.data.CachedSong
import rhine.music.database.kotlin.data.CachedSongsStore
import rhine.music.database.kotlin.data.PlaylistCatalog
import rhine.music.database.kotlin.data.PlaylistFavorite
import rhine.music.database.kotlin.data.LikedSongsStore
import rhine.music.database.kotlin.data.LyricOffsetStore
import rhine.music.database.kotlin.data.LyricsCacheStore
import rhine.music.database.kotlin.data.PlaybackSession
import rhine.music.database.kotlin.data.RhineAppSettings
import rhine.music.database.kotlin.data.RhineHistoryStore
import rhine.music.database.kotlin.data.RhineSessionStore
import rhine.music.database.kotlin.data.RhineSettingsStore
import rhine.music.database.kotlin.data.SessionTrack
import rhine.music.database.kotlin.data.AppUpdateDownloader
import rhine.music.database.kotlin.data.AppUpdatePhase
import rhine.music.database.kotlin.data.AppUpdateUiState
import rhine.music.database.kotlin.data.DownloadResult
import rhine.music.database.kotlin.data.InstallLaunchResult
import rhine.music.database.kotlin.data.UpdateChecker
import java.io.File
import kotlinx.coroutines.Job
import rhine.music.database.kotlin.data.toMusicTrack
import rhine.music.database.kotlin.data.toSessionTrack
import rhine.music.database.kotlin.data.toTrack
import rhine.music.database.kotlin.protocol.AaMode
import rhine.music.database.kotlin.protocol.AnimationSpeed
import rhine.music.database.kotlin.protocol.ArchiveLane2Mode
import rhine.music.database.kotlin.protocol.ArchiveTheme
import rhine.music.database.kotlin.protocol.ArchiveLane3Mode
import rhine.music.database.kotlin.protocol.ArchiveSearchSlotMode
import rhine.music.database.kotlin.protocol.AudioEngineMode
import rhine.music.database.kotlin.protocol.AudioOutputPolicy
import rhine.music.database.kotlin.protocol.BootAnimationStyle
import rhine.music.database.kotlin.protocol.BodianApiClient
import rhine.music.database.kotlin.protocol.CdDetailScope
import rhine.music.database.kotlin.protocol.KugouApiClient
import rhine.music.database.kotlin.protocol.LocalMediaScanner
import rhine.music.database.kotlin.protocol.LikeCapable
import rhine.music.database.kotlin.protocol.LyricDocument
import rhine.music.database.kotlin.protocol.LyricsParser
import rhine.music.database.kotlin.protocol.MotionMode
import rhine.music.database.kotlin.protocol.MusicAlbum
import rhine.music.database.kotlin.protocol.MusicArtist
import rhine.music.database.kotlin.protocol.MusicComment
import rhine.music.database.kotlin.protocol.MusicPlatform
import rhine.music.database.kotlin.protocol.PlaylistTrackOrder
import rhine.music.database.kotlin.protocol.MusicPlaylistSummary
import rhine.music.database.kotlin.protocol.MusicSource
import rhine.music.database.kotlin.protocol.MusicTrack
import rhine.music.database.kotlin.protocol.NeteaseApiClient
import rhine.music.database.kotlin.protocol.NeteaseCrypto
import rhine.music.database.kotlin.protocol.QqMusicApiClient
import rhine.music.database.kotlin.protocol.ResolvedPlaybackSource
import rhine.music.database.kotlin.protocol.SearchResult
import rhine.music.database.kotlin.protocol.SearchType
import rhine.music.database.kotlin.protocol.SirenApiClient
import rhine.music.database.kotlin.protocol.SinglePlayMode
import rhine.music.database.kotlin.protocol.SoundQuality
import rhine.music.database.kotlin.protocol.ThemeMode
import rhine.music.database.kotlin.scene3d.AutoQuality
import rhine.music.database.kotlin.scene3d.AutoQualityPreset
import rhine.music.database.kotlin.scene3d.OpticalArchiveGlView
import rhine.music.database.kotlin.scene3d.isArchiveSceneOccluded
import rhine.music.database.kotlin.scene3d.OpticalSceneController
import rhine.music.database.kotlin.scene3d.SceneColumnSpec
import rhine.music.database.kotlin.data.CollectionOrderStore
import rhine.music.database.kotlin.data.PlaybackQueueOps
import rhine.music.database.kotlin.data.ScrollMemoryStore
import rhine.music.database.kotlin.data.ShuffleDeck
import rhine.music.database.kotlin.ui.AlbumOverlay
import rhine.music.database.kotlin.ui.ArchiveScreen
import rhine.music.database.kotlin.ui.ArchiveSlotKey
import rhine.music.database.kotlin.ui.ArchiveTabSlot
import rhine.music.database.kotlin.ui.ArtistOverlay
import rhine.music.database.kotlin.ui.BottomPlayerAndNav
import rhine.music.database.kotlin.ui.CachedSongRow
import rhine.music.database.kotlin.ui.CachedSongsPage
import rhine.music.database.kotlin.ui.CollectionDetailOverlay
import rhine.music.database.kotlin.ui.CollectionDetailTarget
import rhine.music.database.kotlin.ui.CommentsOverlay
import rhine.music.database.kotlin.ui.DetailSheet
import rhine.music.database.kotlin.ui.DetailSubPanel
import rhine.music.database.kotlin.ui.FloatingGlassDockLayout
import rhine.music.database.kotlin.ui.GlassPanelHost
import rhine.music.database.kotlin.ui.LocalGlass2dBackdrop
import rhine.music.database.kotlin.ui.LocalGlassBottomInset
import rhine.music.database.kotlin.ui.LocalGlassPanelHost
import rhine.music.database.kotlin.ui.LyricsPage
import rhine.music.database.kotlin.ui.MineScreen
import rhine.music.database.kotlin.ui.PlaylistNameEditMode
import rhine.music.database.kotlin.ui.PlaylistNameEditorOverlay
import rhine.music.database.kotlin.ui.SearchBrowseCategory
import rhine.music.database.kotlin.ui.DiscoverCategory
import rhine.music.database.kotlin.ui.DiscoverEntry
import rhine.music.database.kotlin.ui.DiscoverEntryKind
import rhine.music.database.kotlin.ui.DiscoverScreen
import rhine.music.database.kotlin.ui.DiscoverTab
import rhine.music.database.kotlin.ui.DiscoverTool
import rhine.music.database.kotlin.ui.toDiscoverAlbumEntries
import rhine.music.database.kotlin.protocol.PlatformLoginResult
import rhine.music.database.kotlin.ui.LoginFeedback
import rhine.music.database.kotlin.ui.DiscoverFavoriteState
import rhine.music.database.kotlin.ui.CenterNoticeEvents
import rhine.music.database.kotlin.ui.LikeToastEvents
import rhine.music.database.kotlin.ui.CenterNoticeHost
import rhine.music.database.kotlin.ui.LikeToastHost
import rhine.music.database.kotlin.ui.toDiscoverEntries
import rhine.music.database.kotlin.ui.toDiscoverTrackEntries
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
import rhine.music.database.kotlin.ui.LocalUiScale
import rhine.music.database.kotlin.ui.glassBackdrop
import rhine.music.database.kotlin.ui.liquidGlass
import rhine.music.database.kotlin.ui.LocalWideStage
import rhine.music.database.kotlin.ui.WideModalInfo
import rhine.music.database.kotlin.ui.WideStage
import rhine.music.database.kotlin.ui.WideArchiveHud
import rhine.music.database.kotlin.ui.WideOverviewHud
import rhine.music.database.kotlin.ui.WidePlayerBar
import rhine.music.database.kotlin.ui.isLandscapeUi
import rhine.music.database.kotlin.ui.RhineFonts
import rhine.music.database.kotlin.ui.SearchScreen
import rhine.music.database.kotlin.ui.SettingsCallbacks
import rhine.music.database.kotlin.ui.SettingsScreen
import rhine.music.database.kotlin.ui.archiveSlotAfterPlaylistLoad
import rhine.music.database.kotlin.ui.searchSlotModeOnPlaylistLoad
import rhine.music.database.kotlin.ui.buildArchiveTabs
import kotlin.math.roundToInt
import kotlin.random.Random

class MainActivity : ComponentActivity() {
    /** 3D 机架视图（由 Compose 树注册）：随界面生命周期暂停 / 恢复渲染线程。 */
    private var archiveGlView: OpticalArchiveGlView? = null

    /** 界面是否处于前台（onResume 之后、onPause 之前）；后台时轮询循环据此休眠。 */
    @Volatile
    private var uiResumed = false

    internal fun attachArchiveGlView(view: OpticalArchiveGlView?) {
        archiveGlView = view
    }

    internal val isUiResumed: Boolean get() = uiResumed

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = RhineAppSettings.requestedOrientationFor(
            RhineSettingsStore.loadAutoRotate(this),
        )
        enableEdgeToEdge()
        // 「启动时不要默认继续播放」：是否算启动要等旧界面实例销毁后才能判定，
        // 判定放在 RhineDatabaseApp 的启动 effect 里（先建后拆的顺序下 onCreate 会早于旧实例的 onDestroy）。
        val liveBefore = uiLiveInstances
        uiLiveInstances = liveBefore + 1
        if (liveBefore == 0) {
            uiCreatedAtMs = System.currentTimeMillis()
        }
        Log.i("RhineStartup", "onCreate liveBefore=$liveBefore live=$uiLiveInstances createdAt=$uiCreatedAtMs")
        val regularTf = android.graphics.Typeface.createFromAsset(assets, "RhineMiSans-regular.otf")
        val demiboldTf = android.graphics.Typeface.createFromAsset(assets, "RhineMiSans-demibold.otf")
        val boldTf = android.graphics.Typeface.createFromAsset(assets, "RhineMiSans-bold.otf")
        val fonts = RhineFonts(
            regular = FontFamily(androidx.compose.ui.text.font.Typeface(regularTf)),
            demibold = FontFamily(androidx.compose.ui.text.font.Typeface(demiboldTf)),
            bold = FontFamily(androidx.compose.ui.text.font.Typeface(boldTf)),
        )

        setContent {
            val scale = uiScaleState.floatValue
            val base = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(base.density * scale, base.fontScale * scale),
                LocalUiScale provides scale,
            ) {
                RhineDatabaseApp(fonts = fonts, uiScale = uiScaleState)
            }
        }
    }

    /** 界面整体缩放：由 RhineDatabaseApp 按设置写入，setContent 侧据此改 LocalDensity。 */
    private val uiScaleState = mutableFloatStateOf(1f)

    /** 恢复前台回调：用于用户在系统设置中开启「安装未知应用」权限后返回 App 自动拉起安装。 */
    internal var onActivityResumed: (() -> Unit)? = null

    override fun onResume() {
        super.onResume()
        uiResumed = true
        archiveGlView?.onResume()
        onActivityResumed?.invoke()
    }

    override fun onPause() {
        uiResumed = false
        // 后台不再渲染 3D 机架：GLSurfaceView 暂停渲染线程，回到前台再恢复。
        archiveGlView?.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        Log.i("RhineStartup", "onDestroy changing=$isChangingConfigurations")
        if (!isChangingConfigurations) {
            uiLiveInstances = (uiLiveInstances - 1).coerceAtLeast(0)
            uiDestroyedAtMs = System.currentTimeMillis()
            uiDestroyWasConfigChange = false
        } else {
            uiDestroyWasConfigChange = true
        }
        archiveGlView = null
        super.onDestroy()
    }

    internal companion object {
        /** 进程内存活的界面实例数（判断这次算不算「启动」）。 */
        @Volatile
        var uiLiveInstances = 0

        /** 界面最近一次被真正销毁的时刻（毫秒）；与服务的「准备播放」时刻比较。 */
        @Volatile
        var uiDestroyedAtMs = 0L

        /** 进程内首个界面实例创建的时刻（毫秒）；进程被强停未触发 onDestroy 时作为遗留播放判定基准。 */
        @Volatile
        var uiCreatedAtMs = 0L

        /** 最近一次销毁是否只是配置变更（旋转等）：配置变更不算「退出界面」。 */
        @Volatile
        var uiDestroyWasConfigChange = false
    }
}

@Composable
private fun RhineDatabaseApp(fonts: RhineFonts, uiScale: MutableFloatState) {
    val wideNow = isLandscapeUi()
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()

    val settingsStore = remember { RhineSettingsStore(context) }
    var settings by remember { mutableStateOf(settingsStore.load()) }
    LaunchedEffect(settings.uiScalePercent) {
        uiScale.floatValue = settings.uiScalePercent / 100f
    }
    LaunchedEffect(settings.autoRotate) {
        val activity = context as? Activity ?: return@LaunchedEffect
        val target = settings.resolveRequestedOrientation()
        if (activity.requestedOrientation != target) {
            activity.requestedOrientation = target
        }
    }
    val systemDark = isSystemInDarkTheme()
    // 透明主题按上游约定固定暗色画面；只影响最终呈现，不改动已保存的「界面配色」设置项。
    val effectiveDark = remember(settings.themeMode, settings.isDark, systemDark, settings.archiveTheme) {
        if (settings.archiveTheme == ArchiveTheme.GLASS) true else settings.resolveDark(systemDark)
    }

    val controller = remember {
        OpticalSceneController().apply { setThemeDark(effectiveDark, immediate = true) }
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
        KugouApiClient(context = context).apply {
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
    val likedStore = remember { LikedSongsStore(context) }
    val lyricOffsetStore = remember { LyricOffsetStore(context) }
    val collectionOrderStore = remember { CollectionOrderStore(context) }
    val shuffleDeck = remember { ShuffleDeck() }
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
    var neteaseRadarTitle by remember { mutableStateOf("") }
    var neteaseMyPlaylistTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var neteaseSubPlaylistTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var neteaseAlbumTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var neteaseLikedTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var neteasePlaylists by remember { mutableStateOf<List<MusicPlaylistSummary>>(emptyList()) }
    /** 当前平台的「我的歌单」：网易云是账号歌单，QQ 是自建 + 收藏歌单。 */
    var myPlaylists by remember { mutableStateOf<List<MusicPlaylistSummary>>(emptyList()) }

    var qqHotTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var qqSurgeTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var qqDailyTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var qqMyPlaylistTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var qqSubPlaylistTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var qqAlbumTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var qqRecommendedPlaylists by remember { mutableStateOf<List<MusicPlaylistSummary>>(emptyList()) }
    var qqPlaylists by remember { mutableStateOf<List<MusicPlaylistSummary>>(emptyList()) }

    var kugouHotTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var kugouSurgeTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var kugouDailyTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var kugouMyPlaylistTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var kugouSubPlaylistTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var kugouRecommendedPlaylists by remember { mutableStateOf<List<MusicPlaylistSummary>>(emptyList()) }
    var kugouPlaylists by remember { mutableStateOf<List<MusicPlaylistSummary>>(emptyList()) }
    /** 酷狗账号「我喜欢」云歌单的曲目（资料库第 1 栏）：与 App 内红心同一份数据。 */
    var kugouLikedTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    /** QQ「我喜欢」（系统歌单 dirId=201）的曲目：资料库第 1 栏，与红心同一份数据。 */
    var qqLikedTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    /** 波点「我喜欢」（`service/playlist/fond`）的曲目：资料库第 1 栏，与红心同一份数据。 */
    var bodianLikedTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }

    var bodianHotTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var bodianNewTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var bodianDailyTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var bodianGuessTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var bodianMyPlaylistTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var bodianSubPlaylistTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var bodianAlbumTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var bodianRecommendedPlaylists by remember { mutableStateOf<List<MusicPlaylistSummary>>(emptyList()) }
    var bodianPlaylists by remember { mutableStateOf<List<MusicPlaylistSummary>>(emptyList()) }
    var sirenAlbums by remember { mutableStateOf<List<MusicAlbum>>(emptyList()) }

    var onlineSearchResults by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var customPlaylistTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    /** 自定义栏当前是否顶替资料库选项显示；停用后内容仍保留给「当前歌单」栏。 */
    var customColumnActive by remember { mutableStateOf(false) }
    // 3D 场景栏位：每栏一个歌单，切歌单时选中 CD 移到新栏，旧歌单仍留在原栏
    var customColumnKey by remember { mutableStateOf("") }
    var customColumnTitle by remember { mutableStateOf("") }
    var customColumnSeq by remember { mutableIntStateOf(0) }
    /** 自定义栏是否来自可写的账号歌单：切栏重建时要带回去，否则删曲键会消失。 */
    var customColumnAccount by remember { mutableStateOf(false) }
    var activeColumnKey by remember { mutableStateOf("") }
    var sirenCatalog by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var localTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }

    /** 载入歌单后临时补出「当前歌单」栏：搜索栏被设为「隐藏此栏」时只在内存生效，不写回设置。 */
    var revealPlaylistSlot by remember { mutableStateOf(false) }
    // 载入过歌单就必须有一栏显示它，否则歌单没有任何可见的去处。
    val visibleArchiveTabs = remember(settings, revealPlaylistSlot) {
        buildArchiveTabs(settings, revealCurrentPlaylist = revealPlaylistSlot)
    }
    var activeArchiveKey by remember { mutableStateOf(ArchiveSlotKey.LANE2) }
    val activeArchiveTab = remember(visibleArchiveTabs, activeArchiveKey) {
        visibleArchiveTabs.firstOrNull { it.key == activeArchiveKey } ?: visibleArchiveTabs.first()
    }
    /** 搜索栏当前是否仍承载「搜索结果」（换成「当前歌单」后，播放队列类操作不必再避开它）。 */
    val searchSlotIsResults = settings.searchSlotMode == ArchiveSearchSlotMode.SEARCH

    fun newCustomColumnKey(): String = "custom:" + settings.platform.id + ":" + customColumnSeq++

    /** 全局临时状态行：3.2 秒后自动清空（见文件末尾同名的 LaunchedEffect），载入歌单等动作在这里提示。 */
    var settingsBanner by remember { mutableStateOf("") }

    /** 歌单语境标记：载入歌单后资料库第 2 栏按「我的歌单」呈现（只在内存生效，不写回设置）。 */
    fun setPlaylistContext(active: Boolean) {
        if (settings.playlistContext != active) settings = settings.copy(playlistContext = active)
    }

    /**
     * 以指定 key 打开一个自定义歌单栏（同一歌单复用同一栏）。
     * [announce] 为真时在全局状态行播报「已载入歌单」：用户主动载入歌单（搜索页 / 发现页 / 歌单管理页）
     * 都走这里，所以横幅不再只存在于搜索路径；切换到既有歌单栏属于浏览动作，用 announce = false 不播报。
     */
    fun openCustomColumn(
        tracks: List<MusicTrack>,
        key: String,
        title: String,
        accountPlaylist: Boolean = false,
        announce: Boolean = true,
    ) {
        customPlaylistTracks = tracks
        customColumnKey = key
        customColumnTitle = title
        customColumnAccount = accountPlaylist
        customColumnActive = true
        // 队列顶部的「收藏来源歌单」：只有从歌单打开的栏（custom:<平台>:pl:<id>）才有来源。
        val parts = key.split(":")
        val fromPlaylist = parts.size >= 4 && parts[0] == "custom" && parts[2] == "pl"
        val fromAlbum = parts.size >= 4 && parts[0] == "custom" && parts[2] == "album"
        setPlaylistContext(fromPlaylist)
        if (fromPlaylist || fromAlbum) {
            // 播放歌单 / 专辑都落在「当前歌单」栏：搜索栏直接换成它，设为隐藏时临时补出这一栏。
            revealPlaylistSlot = true
            val nextSlotMode = searchSlotModeOnPlaylistLoad(settings.searchSlotMode)
            if (nextSlotMode != settings.searchSlotMode) {
                updateSettings { it.copy(searchSlotMode = nextSlotMode) }
            }
        }
        if (fromPlaylist) {
            PlaylistFavorite.setQueueSource(MusicPlatform.fromId(parts[1]), parts[3], title, accountPlaylist)
            PlaylistCatalog.setCurrentKeys(tracks.map { it.cacheKey }.toSet())
            if (announce) settingsBanner = "已载入歌单「" + title + "」"
        } else {
            PlaylistFavorite.clearQueueSource()
            PlaylistCatalog.setCurrentKeys(if (fromAlbum) tracks.map { it.cacheKey }.toSet() else emptySet())
            if (fromAlbum && announce) settingsBanner = "已载入专辑「" + title + "」"
        }
    }

    /** 打开临时歌单栏：内容与当前自定义栏相同时复用，否则新建一栏。 */
    fun openAdhocColumn(tracks: List<MusicTrack>, title: String) {
        val same = customColumnKey.isNotBlank() &&
            customPlaylistTracks.size == tracks.size &&
            customPlaylistTracks.firstOrNull()?.cacheKey == tracks.firstOrNull()?.cacheKey
        if (same) {
            customPlaylistTracks = tracks
            customColumnActive = true
        } else {
            openCustomColumn(tracks, newCustomColumnKey(), title)
        }
    }

    fun closeCustomColumn() {
        customPlaylistTracks = emptyList()
        customColumnKey = ""
        customColumnTitle = ""
        customColumnAccount = false
        customColumnActive = false
        setPlaylistContext(false)
        PlaylistFavorite.clearQueueSource()
        PlaylistCatalog.setCurrentKeys(emptySet())
    }

    /** 停用自定义栏但保留内容：浏览其它资料库选项时「当前歌单」栏仍能看到正在播放的歌单。 */
    fun parkCustomColumn() {
        customColumnActive = false
        setPlaylistContext(false)
    }

    /** 拖到另一栏时切换到该栏对应的歌单来源。 */
    fun switchToColumn(column: SceneColumn) {
        activeColumnKey = column.key
        if (column.tabKey != null) {
            if (searchSlotIsResults) {
                closeCustomColumn()
            } else if (column.tabKey != ArchiveSlotKey.SEARCH) {
                // 「当前歌单」栏本身就是播放队列所在的栏：切到它或切走都不能清空队列。
                parkCustomColumn()
            }
            activeArchiveKey = column.tabKey
        } else {
            openCustomColumn(column.tracks, column.key, column.title, column.accountPlaylist, announce = false)
        }
    }

    var activeNavTab by remember { mutableStateOf(MainNavTab.ARCHIVE) }
    var selectedIdx by remember { mutableIntStateOf(0) }
    var archiveOverviewActive by remember { mutableStateOf(false) }
    var archiveHeightAdjusting by remember { mutableStateOf(false) }
    var archiveHeightDraftDp by remember { mutableIntStateOf(settings.archiveTrackListHeightDp) }
    var collectionOverview by remember { mutableStateOf<CollectionOverviewState?>(null) }
    var discoverStartTab by remember { mutableStateOf<String?>(null) }
    var archiveDirectoryRequest by remember { mutableIntStateOf(0) }
    var archiveDirectoryKind by remember { mutableStateOf<String?>(null) }
    var isDetail by remember { mutableStateOf(false) }
    var detailTargetPlaying by remember { mutableStateOf(false) }
    var detailSnapToken by remember { mutableIntStateOf(0) }
    var handledDetailSnapToken by remember { mutableIntStateOf(0) }
    var showQueue by remember { mutableStateOf(false) }
    var showLyricsPage by remember { mutableStateOf(false) }
    var showPlatformPicker by remember { mutableStateOf(false) }
    var showLoginOverlay by remember { mutableStateOf(false) }
    var isSearchingOnline by remember { mutableStateOf(false) }

    /** 切换资料库页签：歌单语境下第 2 栏就是「我的歌单」，点它继续看已载入的歌单。 */
    fun selectArchiveTab(tab: ArchiveTabSlot) {
        activeArchiveKey = tab.key
        when {
            // 「当前歌单」栏直接显示正在播放的歌单，选中它不能动队列。
            tab.dataSource == "current_playlist" -> Unit
            // 歌单语境下第 2 栏呈现「我的歌单」，继续看已载入的歌单，不动自定义栏。
            tab.dataSource == "my_playlists" && settings.playlistContext -> Unit
            // 搜索栏换成「当前歌单」后，浏览其它选项只停用自定义栏，内容留给「当前歌单」栏。
            searchSlotIsResults -> closeCustomColumn()
            else -> parkCustomColumn()
        }
        selectedIdx = 0
        controller.selectTrack(0)
        archiveDirectoryKind = when (tab.dataSource) {
            "sub_playlists", "albums" -> tab.dataSource
            else -> null
        }
        if (archiveDirectoryKind != null) archiveDirectoryRequest++
    }

    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var qrSessionKey by remember { mutableStateOf("") }
    var qrStatusText by remember { mutableStateOf("准备生成二维码...") }

    var isPlaying by remember { mutableStateOf(false) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }

    var eapiOk by remember { mutableStateOf(false) }
    var fps by remember { mutableIntStateOf(0) }
    var renderWidth by remember { mutableIntStateOf(0) }
    var renderHeight by remember { mutableIntStateOf(0) }
    var heroCdCount by remember { mutableIntStateOf(1) }
    var rackCdCount by remember { mutableIntStateOf(0) }
    var showInitOverlay by remember { mutableStateOf(settings.startupAnimation) }
    /** 选择自研声学引擎时弹出的可爱版支持原作者提示框。 */
    var showSupportAuthorDialog by remember { mutableStateOf(false) }
    /** 连续多次点击 ENTER SYSTEM 跳过完整开屏后弹出的简短版切换提示。 */
    var showShortBootHintDialog by remember { mutableStateOf(false) }
    /** GL 上下文重建清空封面纹理后的代数：变化时把可见封面重新预取一遍。 */
    var coverGeneration by remember { mutableIntStateOf(0) }
    var cacheSummaryText by remember { mutableStateOf("统计本地封面与临时缓存中…") }
    var audioCacheBytes by remember { mutableLongStateOf(0L) }
    var updateStatus by remember { mutableStateOf("") }
    var projectUpdateStatus by remember { mutableStateOf("") }
    var projectUpdateState by remember { mutableStateOf(AppUpdateUiState()) }
    var updateDownloadJob by remember { mutableStateOf<Job?>(null) }
    var pendingInstallApkPath by remember { mutableStateOf<String?>(null) }
    var playbackError by remember { mutableStateOf("") }
    var volume by remember { mutableFloatStateOf(settings.volume) }

    var searchQuery by remember { mutableStateOf("") }
    var searchType by remember { mutableStateOf(SearchType.SONG) }
    var searchResult by remember { mutableStateOf<SearchResult?>(null) }
    var searchJob by remember { mutableStateOf<Job?>(null) }
    var searchRequestToken by remember { mutableIntStateOf(0) }
    var searchHistory by remember { mutableStateOf(historyStore.searchHistory()) }
    var playHistory by remember { mutableStateOf(historyStore.playHistory()) }
    /** 统一红心状态：键为 `平台id:歌曲id`，与服务端成功写入后落本地（塞壬 / 本地音乐仅落本地）。 */
    var likedKeys by remember { mutableStateOf(likedStore.likedKeys()) }
    var neteaseLikedIds by remember { mutableStateOf<Set<String>>(emptySet()) }

    var showComments by remember { mutableStateOf(false) }
    var commentsTrack by remember { mutableStateOf<MusicTrack?>(null) }
    var comments by remember { mutableStateOf<List<MusicComment>>(emptyList()) }
    var commentsHot by remember { mutableStateOf(true) }
    var commentsPage by remember { mutableIntStateOf(1) }
    var commentReplies by remember { mutableStateOf<Map<String, List<MusicComment>>>(emptyMap()) }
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
    var artistRequestToken by remember { mutableIntStateOf(0) }

    var albumOverlay by remember { mutableStateOf<MusicAlbum?>(null) }
    var albumTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var albumLoading by remember { mutableStateOf(false) }

    var detailSubPanel by remember { mutableStateOf(DetailSubPanel.COVER) }
    var collectionDetailTarget by remember { mutableStateOf<CollectionDetailTarget?>(null) }
    var collectionDetailTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var collectionDetailLoading by remember { mutableStateOf(false) }
    var collectionDetailRequestToken by remember { mutableIntStateOf(0) }
    var collectionDetailHasCustomOrder by remember { mutableStateOf(false) }
    var playlistNameEditor by remember { mutableStateOf<Triple<PlaylistNameEditMode, MusicPlaylistSummary?, String>?>(null) }
    var batchAddTracks by remember { mutableStateOf<List<MusicTrack>>(emptyList()) }
    var mineAlbums by remember { mutableStateOf<List<MusicAlbum>>(emptyList()) }
    var searchBrowseCharts by remember { mutableStateOf<List<DiscoverEntry>>(emptyList()) }
    var searchActiveCategory by remember { mutableStateOf<SearchBrowseCategory?>(null) }
    var searchCategoryPlaylists by remember { mutableStateOf<List<DiscoverEntry>>(emptyList()) }
    var searchCategoryPodcasts by remember { mutableStateOf<List<DiscoverEntry>>(emptyList()) }
    var searchBrowseLoading by remember { mutableStateOf(false) }

    val accountKey = when (settings.platform) {
        MusicPlatform.NETEASE -> settings.neteaseAccount?.uid?.toString().orEmpty()
        else -> settings.platform.id
    }
    val searchBrowseCategories = remember(settings.platform, searchBrowseCharts) {
        val base = listOf(
            SearchBrowseCategory("pop", "流行华语", "POP / MANDOPOP", 0xFFD48B2FL, searchBrowseCharts.getOrNull(0)?.coverUrl.orEmpty()),
            SearchBrowseCategory("acg", "ACG / 游戏原声", "SOUNDTRACK", 0xFF4F89C9L, searchBrowseCharts.getOrNull(1)?.coverUrl.orEmpty()),
            SearchBrowseCategory("electronic", "电子节奏", "ELECTRONIC", 0xFF3E9E89L, searchBrowseCharts.getOrNull(2)?.coverUrl.orEmpty()),
            SearchBrowseCategory("rock", "摇滚 / 独立", "ROCK / INDIE", 0xFFB85A43L, searchBrowseCharts.getOrNull(3)?.coverUrl.orEmpty()),
            SearchBrowseCategory("classical", "纯音乐 / 古典", "INSTRUMENTAL", 0xFF7B6BA8L, searchBrowseCharts.getOrNull(4)?.coverUrl.orEmpty()),
            SearchBrowseCategory("focus", "夜间专注", "AMBIENT / LO-FI", 0xFF52718CL, searchBrowseCharts.getOrNull(5)?.coverUrl.orEmpty()),
            SearchBrowseCategory("dj_talk", "播客 / 电台", "RADIO / TALK", 0xFFC27248L, isPodcast = true),
            SearchBrowseCategory("dj_story", "音乐电台", "MUSIC SHOW", 0xFF6B8A56L, isPodcast = true),
        )
        base
    }

    /** 红心图标的数据源（沿用既有参数名 neteaseLikedKeys，避免牵动各页面模板）。 */
    val neteaseLikedKeys = likedKeys
    val supportsLibraryActions = when (settings.platform) {
        MusicPlatform.NETEASE -> neteaseClient.hasLoginCookie()
        MusicPlatform.KUGOU -> kugouClient.hasCredential()
        else -> false
    }
    // 只有网易云与酷狗真正实现了评论接口；其余平台 fetchComments 返回空，
    // 给入口只会打开一个永远空的面板。
    val supportsComments = settings.platform == MusicPlatform.NETEASE ||
        settings.platform == MusicPlatform.KUGOU

    var currentPlayingTrack by remember { mutableStateOf<MusicTrack?>(null) }
    var currentTrackKey by remember { mutableStateOf("") }
    var currentTrackTitle by remember { mutableStateOf("等待音轨") }
    var currentTrackSubtitle by remember { mutableStateOf("") }
    var currentAlbumName by remember { mutableStateOf("") }
    var currentQualityTag by remember { mutableStateOf("MEDIA3 + FADE") }
    var currentLyricDoc by remember { mutableStateOf(LyricDocument.EMPTY) }
    var lyricOffsetMs by remember { mutableLongStateOf(0L) }
    /** 歌词页提示文案：非 null 时歌词页底部给出「重新查找歌词」。 */
    var lyricMessage by remember { mutableStateOf<String?>(null) }
    /** 播放请求代数：切歌即递增，旧请求不再改写播放状态与加载指示。 */
    val playSeq = remember { java.util.concurrent.atomic.AtomicInteger(0) }
    /** 歌词请求代数：切歌或重取歌词都会递增，旧异步结果不再改写歌词文档。 */
    val lyricSeq = remember { java.util.concurrent.atomic.AtomicInteger(0) }
    /** 音源解析中（歌词页中央键显示「更多」图标）。 */
    var playbackLoading by remember { mutableStateOf(false) }
    var currentCoverBmp by remember { mutableStateOf<Bitmap?>(null) }
    val displayLyrics = remember(currentLyricDoc, lyricOffsetMs) {
        if (lyricOffsetMs == 0L) currentLyricDoc else currentLyricDoc.withOffset(lyricOffsetMs)
    }

    val coverCache = remember { LruCache<String, Bitmap>(72) }
    val inFlightCovers = remember { java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.Deferred<Bitmap?>>() }
    var glViewRef by remember { mutableStateOf<OpticalArchiveGlView?>(null) }

    // ── 手动缓存（独立配额：与播放时的流式缓存互不挤占） ────────────────
    val cachedStore = remember { CachedSongsStore(context) }
    var cachedSongs by remember { mutableStateOf(cachedStore.load()) }
    /** 进行中 / 失败的手动缓存任务（键 = 曲目身份键 platform:id）。 */
    var cacheTasks by remember { mutableStateOf<Map<String, SongCacheTask>>(emptyMap()) }
    var showCachedPage by remember { mutableStateOf(false) }
    var songCacheBytes by remember { mutableLongStateOf(0L) }
    /** 整单缓存批次令牌：清空手动缓存时递增，让还在排队的下载任务直接收工。 */
    var cacheBatch by remember { mutableIntStateOf(0) }
    /** 下载进度回调来自 IO 线程：统一投递回主线程再改写状态。 */
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val cachedTrackKeys = remember(cachedSongs) { cachedSongs.map { it.trackKey }.toSet() }
    val trackListState = rememberLazyListState()
    val colors = remember(effectiveDark, settings.archiveTheme) {
        if (settings.archiveTheme == ArchiveTheme.GLASS) RhineColors.glass() else RhineColors.of(effectiveDark)
    }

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

    LaunchedEffect(settings.audioEngineMode, settings.dspConfig) {
        RhineMediaService.applyDspState(
            enabled = settings.audioEngineMode == AudioEngineMode.RHINE_DSP,
            config = settings.dspConfig,
        )
    }

    LaunchedEffect(settings, glViewRef) {
        controller.detailScope = settings.cdDetailScope
        controller.trackLoopEnabled = settings.archiveTrackLoop
        controller.discRotationEnabled = settings.discRotation
        controller.reducedMotion = settings.motionMode == MotionMode.REDUCED
        controller.animationSpeed = settings.animationSpeed
        controller.cdRotationSpeed = settings.cdRotationSpeed
        controller.breathingAmplitude = settings.cdBreathingAmplitudePercent / 100f
        controller.setDynamicResolution(settings.dynamicResolution)
        glViewRef?.renderer?.let { r ->
            r.renderScalePercent = settings.renderScalePercent
            r.motionResolutionPercent = settings.dynamicResolutionPercent
            r.aaMode = settings.aaMode
            r.aaScalePercent = settings.aaScalePercent
            r.fsrSharpnessPercent = settings.fsrSharpnessPercent
            r.profilingEnabled = settings.renderProfiling
            r.archiveMaskAlpha = settings.archiveMaskPercent / 100f
            r.glassTheme = settings.archiveTheme == ArchiveTheme.GLASS
            r.glassBoxOpacity = ((100 - settings.glassBoxTransparencyPercent) / 40f).coerceIn(0f, 2.5f)
            r.spineTitlesEnabled = settings.spineTitle
            r.vsyncEnabled = settings.vsyncEnabled
        }
    }

    // 首次启动：关闭垂直同步实测各候选画质档的未封顶帧率，自动选择可稳定 60 FPS 的最佳画面设置。
    LaunchedEffect(Unit) {
        if (settings.autoPerformanceTuned) return@LaunchedEffect
        var waitTicks = 0
        while (glViewRef?.renderer == null && waitTicks < 100) {
            delay(50)
            waitTicks++
        }
        val renderer = glViewRef?.renderer ?: return@LaunchedEffect
        waitTicks = 0
        while (renderer.renderedFrameCount < 3 && waitTicks < 120) {
            delay(50)
            waitTicks++
        }
        if (renderer.renderedFrameCount < 1) return@LaunchedEffect
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo().also { activityManager?.getMemoryInfo(it) }
        val cores = Runtime.getRuntime().availableProcessors()
        val ramMb = if (memInfo.totalMem > 0L) (memInfo.totalMem / 1_048_576L).toInt() else 0
        val measurements = mutableListOf<Pair<AutoQualityPreset, Double>>()
        renderer.autoBenchmarkActive = true
        renderer.vsyncEnabled = false
        controller.setDynamicResolution(false)
        try {
            for (preset in AutoQuality.presets) {
                val before = renderer.renderedFrameCount
                renderer.renderScalePercent = preset.renderScalePercent
                renderer.aaMode = preset.aaMode
                renderer.aaScalePercent = preset.aaScalePercent
                // 预热：等待新 FBO / 后处理着色器编译生效并有至少 4 帧输出。
                val warmStart = SystemClock.elapsedRealtime()
                var guard = 0
                while (guard < 60 && (
                        renderer.renderedFrameCount < before + 4 ||
                            SystemClock.elapsedRealtime() - warmStart < 140
                        )
                ) {
                    delay(20)
                    guard++
                }
                val frames0 = renderer.renderedFrameCount
                val time0 = SystemClock.elapsedRealtimeNanos()
                delay(380)
                val frames1 = renderer.renderedFrameCount
                val time1 = SystemClock.elapsedRealtimeNanos()
                val seconds = (time1 - time0) / 1_000_000_000.0
                val fps = if (seconds > 0.05) (frames1 - frames0) / seconds else 0.0
                measurements += preset to fps
                if (fps >= AutoQuality.HEADROOM_FPS) break
            }
        } finally {
            val chosen = AutoQuality.choose(measurements, renderer.rendererInfo, cores, ramMb)
            renderer.vsyncEnabled = true
            renderer.autoBenchmarkActive = false
            updateSettings {
                it.copy(
                    renderScalePercent = chosen.renderScalePercent,
                    aaMode = chosen.aaMode,
                    aaScalePercent = chosen.aaScalePercent,
                    dynamicResolution = true,
                    autoPerformanceTuned = true,
                )
            }
            controller.setDynamicResolution(true)
            val summary = measurements.joinToString { (preset, fps) ->
                "${preset.renderScalePercent}%/${preset.aaMode.id}=${"%.0f".format(fps)}"
            }
            Log.i("RhineAutoQuality", "renderer=${renderer.rendererInfo} cores=$cores ramMb=$ramMb $summary -> ${chosen.label}")
            settingsBanner = "已检测设备性能，自动选择画面设置：${chosen.label}"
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

    var localImporting by remember { mutableStateOf(false) }
    val localImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty() && !localImporting) {
            localImporting = true
            settingsBanner = "正在导入 ${uris.size} 首本地音频…"
            scope.launch {
                try {
                    val summary = localScanner.importAudio(uris)
                    localTracks = localScanner.scanTracks()
                    settingsBanner = when {
                        summary.imported == 0 && summary.failed > 0 -> "导入失败：未能识别选中的音频文件"
                        summary.failed > 0 -> "已导入 ${summary.imported} 首本地音频，${summary.failed} 首失败"
                        else -> "已导入 ${summary.imported} 首本地音频"
                    }
                } catch (err: Throwable) {
                    settingsBanner = "导入本地音频失败：${err.message ?: "未知错误"}"
                } finally {
                    localImporting = false
                }
            }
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
    fun tracksForTab(tab: ArchiveTabSlot): List<MusicTrack> {
        // 「当前歌单」栏直接镜像正在播放的歌单，与平台数据无关。
        if (tab.dataSource == "current_playlist") return customPlaylistTracks
        if (settings.platform == MusicPlatform.LOCAL) {
            return localTracks.ifEmpty {
                listOf(
                    MusicTrack(
                        id = "local-empty",
                        title = "未发现本地音频文件",
                        artist = "请授予音频权限，或在 设置 → 01 音乐平台 导入本地音频",
                        album = "本地设备",
                        platform = MusicPlatform.LOCAL,
                    ),
                )
            }
        } else {
            return when (settings.platform) {
                MusicPlatform.SIREN -> {
                    val base = sirenCatalog
                    when (tab.key) {
                        // 塞壬没有账号体系：喜欢栏按本地红心清单过滤；其余栏展示完整目录，不再 30 首切片。
                        ArchiveSlotKey.LIKED -> base.filter { likedKeys.contains(it.cacheKey) }
                        ArchiveSlotKey.SEARCH -> onlineSearchResults.ifEmpty { base }
                        else -> base
                    }
                }
                MusicPlatform.NETEASE -> {
                    val base = neteaseDailyTracks
                    when (tab.dataSource) {
                        // 不再回落热歌：没有红心就应该是空的，否则「喜欢的歌曲」名不副实（V2.7 §7 D2）。
                        "liked" -> neteaseLikedTracks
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
                    val base = qqDailyTracks.ifEmpty { qqHotTracks }
                    when (tab.dataSource) {
                        "liked" -> qqLikedTracks
                        "daily" -> base
                        "my_playlists" -> qqMyPlaylistTracks.ifEmpty { base }
                        "radar" -> qqSurgeTracks.ifEmpty { qqHotTracks }
                        "sub_playlists" -> qqSubPlaylistTracks.ifEmpty { qqSurgeTracks.ifEmpty { base } }
                        "albums" -> qqAlbumTracks.ifEmpty { qqHotTracks }
                        "search" -> onlineSearchResults.ifEmpty { base }
                        else -> base
                    }
                }
                MusicPlatform.KUGOU -> {
                    val base = kugouDailyTracks.ifEmpty { kugouHotTracks }
                    when (tab.dataSource) {
                        "liked" -> kugouLikedTracks
                        "daily" -> base
                        "my_playlists" -> kugouMyPlaylistTracks.ifEmpty { base }
                        "radar" -> kugouSurgeTracks.ifEmpty { kugouHotTracks }
                        "sub_playlists" -> kugouSubPlaylistTracks.ifEmpty { kugouSurgeTracks.ifEmpty { base } }
                        "search" -> onlineSearchResults.ifEmpty { base }
                        else -> base
                    }
                }
                MusicPlatform.BODIAN -> {
                    val base = bodianDailyTracks.ifEmpty { bodianHotTracks }
                    when (tab.dataSource) {
                        "liked" -> bodianLikedTracks
                        "daily" -> base
                        "my_playlists" -> bodianMyPlaylistTracks.ifEmpty { base }
                        "radar" -> bodianGuessTracks.ifEmpty { bodianNewTracks.ifEmpty { bodianHotTracks } }
                        "sub_playlists" -> bodianSubPlaylistTracks.ifEmpty { bodianNewTracks.ifEmpty { base } }
                        "albums" -> bodianAlbumTracks.ifEmpty { bodianHotTracks }
                        "search" -> onlineSearchResults.ifEmpty { base }
                        else -> base
                    }
                }
                // 本地音乐同理：喜欢栏只看本地红心。
                MusicPlatform.LOCAL -> if (tab.key == ArchiveSlotKey.LIKED) {
                    localTracks.filter { likedKeys.contains(it.cacheKey) }
                } else {
                    localTracks
                }
            }
        }
    }

    // 当前列表所属的 3D 栏位：自定义歌单用 custom key，资料库各栏用「平台 + 栏位」
    // 「当前歌单」栏在时，载入的歌单归那一栏：自定义栏不再覆盖用户停留的选项。
    val hasCurrentPlaylistSlot = visibleArchiveTabs.any { it.dataSource == "current_playlist" }
    val isCustomColumn = customColumnActive && !hasCurrentPlaylistSlot && activeArchiveTab.key != ArchiveSlotKey.SEARCH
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
    // 列表：自定义歌单/队列激活时显示自定义列表（含本地平台），否则显示当前选项的曲目。
    val archiveTracks = if (isCustomColumn) {
        customPlaylistTracks
    } else {
        tracksForTab(activeArchiveTab)
    }
    // 3D 场景栏位：资料库每个可见选项固定对应一栏（按 Qt 栏号排序：搜索 0 / 喜欢 1 / 每日 2 / 雷达 3 / 专辑 4），
    // 自定义歌单作为额外一栏追加在末尾。切换选项时镜头移到该选项的栏，不再是「访问过才有栏」。
    val concreteRadarTitle = neteaseRadarTitle.takeIf {
        settings.platform == MusicPlatform.NETEASE && it.isNotBlank()
    }
    val sceneColumns: List<SceneColumn> = buildList {
        visibleArchiveTabs.sortedBy { it.key.archiveLane }.forEach { tab ->
            add(
                SceneColumn(
                    key = "tab:" + settings.platform.id + ":" + tab.key,
                    title = if (tab.dataSource == "radar" && concreteRadarTitle != null) {
                        concreteRadarTitle + " · " + settings.platform.displayName
                    } else {
                        tab.title + " · " + settings.platform.displayName
                    },
                    tracks = tracksForTab(tab),
                    tabKey = tab.key,
                    isAlbum = tab.dataSource == "albums",
                    folder = tab.dataSource == "albums" || tab.dataSource == "my_playlists" ||
                        tab.dataSource == "sub_playlists",
                ),
            )
        }
        if (isCustomColumn) {
            add(
                SceneColumn(
                    key = currentColumnKey,
                    title = currentColumnTitle,
                    tracks = customPlaylistTracks,
                    tabKey = null,
                    accountPlaylist = customColumnAccount,
                ),
            )
        }
    }
    // 俯瞰标签只展示栏位本名（对齐上游 ArchiveHudLabel：平台由页头统一标注，不重复进标题）。
    val platformTitleSuffix = " · " + settings.platform.displayName
    val columnSpecs = sceneColumns.map {
        SceneColumnSpec(
            it.key, it.title.removeSuffix(platformTitleSuffix), it.tracks.size, it.isAlbum, it.folder,
        )
    }

    /**
     * 让资料库栏对齐「正在播放」的曲目（从播放条进详情页时调用）。
     *
     * 切过栏、或会话恢复后又换了栏时，当前栏里可能没有这首曲目；此时详情页的标题属于播放曲目，
     * 而序号与 3D 唱片仍停在栏内选中行，看起来就是「歌和详情页不匹配」。
     * 这里先在当前栏定位，找不到就切回包含它的播放队列列，让三者重新指向同一首。
     */
    fun alignArchiveToPlaying() {
        val playing = currentPlayingTrack ?: return
        fun pushPlayingVisuals(columnKey: String, idx: Int) {
            glViewRef?.renderer?.setActiveLabel(playing.title, playing.artist, "MUSIC", playing.id)
            val cid = controller.coverId(columnKey, idx)
            if (cid >= 0) {
                glViewRef?.renderer?.setLabelForId(cid, playing.title, playing.artist, "MUSIC", playing.id)
            }
            val cachedBmp = currentCoverBmp?.takeIf { currentTrackKey == playing.cacheKey }
            if (cachedBmp != null) {
                glViewRef?.renderer?.setCoverBitmap(cachedBmp)
                if (cid >= 0) glViewRef?.renderer?.setCoverForId(cid, cachedBmp)
            } else {
                // 封面尚未就绪时触发一次预取与视角对齐（交由后续 LaunchedEffect 完成封面预取）。
                detailSnapToken++
            }
        }
        val inColumn = archiveTracks.indexOfFirst { it.cacheKey == playing.cacheKey }
        if (inColumn >= 0) {
            selectedIdx = inColumn
            controller.selectTrack(inColumn)
            pushPlayingVisuals(currentColumnKey, inColumn)
            return
        }
        // 播放队列列：搜索结果 / 载入的歌单 / 会话恢复播的曲目都落在这里。
        val inQueue = customPlaylistTracks.indexOfFirst { it.cacheKey == playing.cacheKey }
        if (inQueue >= 0 && hasCurrentPlaylistSlot && activeArchiveTab.key != ArchiveSlotKey.SEARCH) {
            activeArchiveKey = ArchiveSlotKey.SEARCH
            selectedIdx = inQueue
            controller.selectTrack(inQueue)
            detailSnapToken++
            pushPlayingVisuals("tab:" + settings.platform.id + ":" + ArchiveSlotKey.SEARCH, inQueue)
            return
        }
        // 再退一步：资料库其它栏里有它就切回那一栏并选中，避免详情页显示别人的唱片。
        val ownerTab = visibleArchiveTabs.firstOrNull { tab ->
            tab.dataSource != "current_playlist" && tracksForTab(tab).any { it.cacheKey == playing.cacheKey }
        } ?: return
        selectArchiveTab(ownerTab)
        val idx = tracksForTab(ownerTab).indexOfFirst { it.cacheKey == playing.cacheKey }
        if (idx >= 0) {
            selectedIdx = idx
            controller.selectTrack(idx)
            detailSnapToken++
            pushPlayingVisuals("tab:" + settings.platform.id + ":" + ownerTab.key, idx)
        }
    }

    val discoverPlaylists = remember(
        settings.platform,
        neteasePlaylists,
        myPlaylists,
        qqRecommendedPlaylists,
        qqPlaylists,
        kugouRecommendedPlaylists,
        kugouPlaylists,
        bodianRecommendedPlaylists,
        bodianPlaylists,
    ) {
        discoverPlaylistsFor(
            settings.platform,
            neteasePlaylists,
            myPlaylists,
            qqRecommendedPlaylists.ifEmpty { qqPlaylists },
            kugouRecommendedPlaylists.ifEmpty { kugouPlaylists },
            bodianRecommendedPlaylists.ifEmpty { bodianPlaylists },
        )
    }

    LaunchedEffect(settings.platform) {
        myPlaylists = emptyList()
        searchBrowseCharts = emptyList()
        mineAlbums = emptyList()
        searchActiveCategory = null
        searchCategoryPlaylists = emptyList()
        searchCategoryPodcasts = emptyList()
        searchResult = null
        onlineSearchResults = emptyList()
        discoverStartTab = null
    }
    LaunchedEffect(isDetail) {
        if (!isDetail) detailSubPanel = DetailSubPanel.COVER
    }
    LaunchedEffect(activeNavTab, settings.platform, discoverPlaylists, qqPlaylists, kugouPlaylists, bodianPlaylists) {
        if (activeNavTab == MainNavTab.SEARCH && searchBrowseCharts.isEmpty()) {
            searchBrowseCharts = when (settings.platform) {
                MusicPlatform.NETEASE -> runCatching { neteaseClient.fetchToplists() }.getOrDefault(emptyList()).toDiscoverEntries()
                MusicPlatform.QQ -> qqPlaylists.toDiscoverEntries()
                MusicPlatform.KUGOU -> kugouPlaylists.toDiscoverEntries()
                MusicPlatform.BODIAN -> bodianPlaylists.toDiscoverEntries()
                else -> emptyList()
            }
        }
        if (activeNavTab == MainNavTab.MINE && mineAlbums.isEmpty()) {
            mineAlbums = when (settings.platform) {
                MusicPlatform.NETEASE -> if (settings.neteaseAccount != null) {
                    runCatching { neteaseClient.fetchSubscribedAlbums() }.getOrDefault(emptyList())
                } else {
                    emptyList()
                }
                MusicPlatform.QQ -> if (qqClient.hasCredential()) {
                    runCatching { qqClient.fetchFavoriteAlbums() }.getOrDefault(emptyList())
                } else {
                    emptyList()
                }
                MusicPlatform.BODIAN -> if (bodianClient.hasCredential()) {
                    runCatching { bodianClient.fetchFavedAlbums() }.getOrDefault(emptyList())
                } else {
                    emptyList()
                }
                MusicPlatform.SIREN -> sirenAlbums.ifEmpty {
                    runCatching { sirenClient.fetchAlbums() }.getOrDefault(emptyList()).also { sirenAlbums = it }
                }
                else -> emptyList()
            }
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

    suspend fun downloadScaledCover(url: String, maxDim: Int = 512): Bitmap? =
        downloadCoverBitmap(coverHttp, url, maxDim)

    suspend fun fetchTrackCoverBitmap(track: MusicTrack, maxDim: Int = 384): Bitmap? {
        val key = track.cacheKey
        coverCache.get(key)?.let { if (!it.isRecycled) return it }
        val holder = arrayOfNulls<kotlinx.coroutines.Deferred<Bitmap?>>(1)
        val created = scope.async(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            try {
                val bmp = when {
                    track.platform == MusicPlatform.LOCAL -> localScanner.loadEmbeddedCover(
                        track.localCoverSongId, track.albumId, track.directAudioUrl,
                    )
                    track.coverUrl.isNotEmpty() -> downloadScaledCover(track.coverUrl, maxDim)
                    else -> null
                }
                if (bmp != null) coverCache.put(key, bmp)
                bmp
            } finally {
                holder[0]?.let { inFlightCovers.remove(key, it) }
            }
        }
        holder[0] = created
        val active = inFlightCovers.putIfAbsent(key, created) ?: created
        if (active !== created) created.cancel()
        return active.await()
    }

    fun prefetchCoverForColumn(columnKey: String, trackIdx: Int, track: MusicTrack) {
        if (track.id == "local-empty") return
        val coverId = controller.coverId(columnKey, trackIdx)
        if (coverId >= 0) {
            glViewRef?.renderer?.setLabelForId(coverId, track.title, track.artist, "MUSIC", track.id)
        }
        if (columnKey == activeColumnKey && trackIdx == selectedIdx) {
            glViewRef?.renderer?.setActiveLabel(track.title, track.artist, "MUSIC", track.id)
        }
        // 命中内存缓存时同步直投 GL 队列，避免拖动切格时多一次协程调度延迟。
        val cachedBmp = coverCache.get(track.cacheKey)?.takeIf { !it.isRecycled }
        if (cachedBmp != null) {
            if (coverId >= 0) {
                glViewRef?.renderer?.setCoverForId(coverId, cachedBmp)
            }
            if (columnKey == activeColumnKey && trackIdx == selectedIdx) {
                glViewRef?.renderer?.setCoverBitmap(cachedBmp)
                if (track.cacheKey == currentTrackKey) {
                    currentCoverBmp = cachedBmp
                }
            }
            return
        }
        scope.launch {
            val bmp = fetchTrackCoverBitmap(track) ?: return@launch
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

    /** 当前音质档下的稳定缓存键（换音质即视为另一个槽位）。 */
    fun songCacheKeyFor(track: MusicTrack): String = SongCacheKeys.key(track, settings.soundQuality.name)

    suspend fun refreshCachedSongs() {
        val list = withContext(Dispatchers.IO) { cachedStore.load() }
        val bytes = withContext(Dispatchers.IO) { SongCacheEngine.sizeBytes() }
        cachedSongs = list
        songCacheBytes = bytes
    }

    /** 当前音质档下已完整落盘的缓存条目（没有则 null）。 */
    fun cachedEntryFor(track: MusicTrack): CachedSong? =
        cachedSongs.firstOrNull { it.cacheKey == songCacheKeyFor(track) && SongCacheEngine.isCached(it.cacheKey) }

    /** 各平台播放直链解析（播放与手动缓存共用）。 */
    suspend fun resolvePlaybackFor(track: MusicTrack): ResolvedPlaybackSource? = when (track.platform) {
        MusicPlatform.LOCAL -> null
        MusicPlatform.SIREN -> sirenClient.resolvePlaybackSource(track)
        MusicPlatform.NETEASE -> neteaseClient.resolvePlayback(track, settings.soundQuality)
        MusicPlatform.QQ -> qqClient.resolvePlayback(track, settings.soundQuality)
        MusicPlatform.KUGOU -> kugouClient.resolvePlayback(track, settings.soundQuality)
        MusicPlatform.BODIAN -> bodianClient.resolvePlayback(track, settings.soundQuality)
    }

    fun cacheableTrack(track: MusicTrack): Boolean =
        track.id.isNotBlank() && track.id != "local-empty" && track.platform != MusicPlatform.LOCAL

    /** 手动缓存一首：解析直链 → 写入手动缓存实例 → 落清单。 */
    suspend fun cacheOne(track: MusicTrack) {
        if (!cacheableTrack(track)) return
        val key = songCacheKeyFor(track)
        val trackKey = track.cacheKey
        if (cacheTasks.containsKey(trackKey)) return
        val already = withContext(Dispatchers.IO) { SongCacheEngine.isCached(key) && cachedStore.find(key) != null }
        if (already) {
            refreshCachedSongs()
            return
        }
        cacheTasks = cacheTasks + (trackKey to SongCacheTask(track))
        val resolved = runCatching { resolvePlaybackFor(track) }.getOrNull()
        val url = resolved?.streamUrl.orEmpty()
        if (url.isBlank()) {
            cacheTasks = cacheTasks + (trackKey to SongCacheTask(track, failed = true, message = "无法解析播放地址"))
            return
        }
        val result = SongCacheEngine.download(context, url, key) { fraction ->
            mainHandler.post {
                val current = cacheTasks[trackKey] ?: return@post
                if (current.failed) return@post
                cacheTasks = cacheTasks + (trackKey to current.copy(progress = fraction))
            }
        }
        val bytes = result.getOrNull()
        if (bytes != null) {
            withContext(Dispatchers.IO) {
                cachedStore.upsert(
                    CachedSong(
                        platform = track.platform,
                        id = track.id,
                        title = track.title,
                        artist = track.artist,
                        album = resolved?.albumName?.ifBlank { track.album } ?: track.album,
                        coverUrl = resolved?.coverUrl?.ifBlank { track.coverUrl } ?: track.coverUrl,
                        durationMs = track.durationMs,
                        qualityLevel = settings.soundQuality.name,
                        qualityTag = resolved?.qualityTag?.ifBlank { settings.soundQuality.label } ?: settings.soundQuality.label,
                        streamUrl = url,
                        sizeBytes = bytes,
                        cachedAtMs = System.currentTimeMillis(),
                    ),
                )
            }
            cacheTasks = cacheTasks - trackKey
            refreshCachedSongs()
        } else {
            val err = result.exceptionOrNull()
            if (err is SongCacheCancelledException) {
                cacheTasks = cacheTasks - trackKey
            } else {
                cacheTasks = cacheTasks + (
                    trackKey to SongCacheTask(
                        track,
                        failed = true,
                        message = err?.message?.take(40)?.ifBlank { "缓存失败" } ?: "缓存失败",
                    )
                    )
            }
        }
    }

    fun cacheTracks(tracks: List<MusicTrack>) {
        val targets = tracks.filter { cacheableTrack(it) }
        if (targets.isEmpty()) {
            settingsBanner = "没有可缓存的在线曲目"
            return
        }
        settingsBanner = "开始缓存 ${targets.size} 首（进度见 设置 → 已缓存歌曲）"
        // 只读当前令牌：多个批次可以并存（重复曲目由 cacheOne 去重），清空时才统一作废。
        val token = cacheBatch
        scope.launch {
            targets.forEach { track ->
                if (token != cacheBatch) return@launch
                cacheOne(track)
            }
        }
    }

    fun cancelCacheTask(trackKey: String) {
        val task = cacheTasks[trackKey] ?: return
        SongCacheEngine.cancel(songCacheKeyFor(task.track))
        cacheTasks = cacheTasks - trackKey
    }

    fun removeCached(cacheKey: String) {
        val song = cachedSongs.firstOrNull { it.cacheKey == cacheKey } ?: return
        scope.launch {
            val next = withContext(Dispatchers.IO) {
                SongCacheEngine.remove(song.cacheKey)
                cachedStore.remove(song.cacheKey)
            }
            cachedSongs = next
            songCacheBytes = withContext(Dispatchers.IO) { SongCacheEngine.sizeBytes() }
            settingsBanner = "已删除缓存「${song.title}」"
        }
    }

    fun clearAllCached() {
        cacheBatch += 1
        scope.launch {
            withContext(Dispatchers.IO) {
                SongCacheEngine.clearAll()
                cachedStore.clear()
            }
            cachedSongs = emptyList()
            songCacheBytes = 0L
            settingsBanner = "已清空手动缓存"
        }
    }

    fun loadAndPlayTrack(
        index: Int,
        autoPlay: Boolean,
        overrideList: List<MusicTrack> = archiveTracks,
        fromRetry: Boolean = false,
    ) {
        val track = overrideList.getOrNull(index) ?: return
        if (track.id == "local-empty") return
        // 错误重试 / 重播同一首时续播到中断位置；换歌则从 0 开始。
        val previousKey = currentTrackKey
        // 用户主动播放会打断进行中的失败重试；重试自己发起的加载不能取消自己。
        if (autoPlay && !fromRetry) PlaybackRetry.cancel()
        if (autoPlay) {
            currentPlayingTrack = track
            currentTrackKey = track.cacheKey
            currentTrackTitle = track.title
            currentTrackSubtitle = track.artist
            currentAlbumName = track.album.ifBlank { track.platform.displayName }
            currentLyricDoc = LyricDocument.EMPTY
            lyricMessage = null
            playbackError = ""
        }
        if (autoPlay) playbackLoading = true
        val playToken = if (autoPlay) playSeq.incrementAndGet() else -1
        val lyricToken = if (autoPlay) lyricSeq.incrementAndGet() else -1
        glViewRef?.renderer?.setActiveLabel(track.title, track.artist, "MUSIC", track.id)
        val labelCoverId = controller.coverId(activeColumnKey, index)
        if (labelCoverId >= 0) {
            glViewRef?.renderer?.setLabelForId(labelCoverId, track.title, track.artist, "MUSIC", track.id)
        }
        scope.launch {
            // 切歌或重取歌词后，旧请求的结果一律丢弃（对齐 Qt 的 generation 守卫）。
            val stalePlay = { playToken >= 0 && playToken != playSeq.get() }
            val staleLyrics = { lyricToken >= 0 && lyricToken != lyricSeq.get() }
            runCatching {
                // 封面是独立网络请求：与直链解析并行，避免封面下载拖慢起播（塞壬封面较大时尤其明显）。
                val coverTask = async { fetchTrackCoverBitmap(track) }
                // 手动缓存命中（当前音质档）：离线也能播，不再依赖在线解析。
                val cachedHit = cachedEntryFor(track)
                var resolved = if (cachedHit != null) null else resolvePlaybackFor(track)
                if (stalePlay()) return@runCatching

                // 开启「替代音源」且主源未解析到可播流（或重试回落）时，跨平台回退检索试听/可播直链
                if (autoPlay && settings.alternateSource && cachedHit == null &&
                    (resolved == null || resolved.streamUrl.isBlank() || fromRetry) &&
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

                var coverBmp = coverTask.await()
                if (coverBmp == null && resolved?.coverUrl?.isNotEmpty() == true) {
                    coverBmp = downloadScaledCover(resolved.coverUrl)
                    if (coverBmp != null) coverCache.put(track.cacheKey, coverBmp)
                }

                if (stalePlay()) return@runCatching
                if (coverBmp != null) {
                    val coverId = controller.coverId(activeColumnKey, index)
                    if (coverId >= 0) glViewRef?.renderer?.setCoverForId(coverId, coverBmp)
                    if (!stalePlay() && index == selectedIdx) glViewRef?.renderer?.setCoverBitmap(coverBmp)
                    if (autoPlay && !stalePlay()) currentCoverBmp = coverBmp
                }

                if (autoPlay && !stalePlay() && resolved != null) {
                    currentAlbumName = resolved.albumName.ifBlank { track.album.ifBlank { track.platform.displayName } }
                    currentQualityTag = resolved.qualityTag
                } else if (autoPlay && !stalePlay() && cachedHit != null) {
                    currentAlbumName = cachedHit.album.ifBlank { track.album.ifBlank { track.platform.displayName } }
                    currentQualityTag = cachedHit.qualityTag.ifBlank { "OFFLINE" }
                } else if (autoPlay && !stalePlay() && track.platform == MusicPlatform.LOCAL) {
                    currentQualityTag = "LOCAL · PCM"
                }
                if (autoPlay && !staleLyrics()) {
                    val onlineDoc = resolved?.lyrics
                    val doc = onlineDoc ?: lyricsCache.load(track.cacheKey) ?: LyricDocument.EMPTY
                    currentLyricDoc = doc
                    lyricMessage = when {
                        doc.lines.isNotEmpty() -> null
                        // 塞壬起播不再等待歌词下载：先显示加载中，播放在后台补词。
                        track.platform == MusicPlatform.SIREN -> "歌词加载中…"
                        else -> "暂无歌词 / 纯音乐"
                    }
                    lyricOffsetMs = lyricOffsetStore.get(track.cacheKey)
                    if (onlineDoc != null && onlineDoc.lines.isNotEmpty()) {
                        lyricsCache.save(track.cacheKey, onlineDoc)
                    }
                }

                val streamUrl = cachedHit?.streamUrl?.takeIf { it.isNotBlank() }
                    ?: resolved?.streamUrl?.ifBlank { track.directAudioUrl }
                    ?: track.directAudioUrl
                if (autoPlay && !stalePlay() && streamUrl.isNotEmpty()) {
                    val playCacheKey = cachedHit?.cacheKey.orEmpty()
                    if (playCacheKey.isNotBlank()) SongCacheEngine.registerUrlKey(streamUrl, playCacheKey)
                    val resumeMs = if (track.cacheKey.isNotBlank() && track.cacheKey == previousKey) {
                        audioPlayer.resumePositionOnErrorMs
                    } else {
                        0L
                    }
                    audioPlayer.playTrack(
                        url = streamUrl,
                        title = track.title,
                        artist = track.artist,
                        album = resolved?.albumName?.ifBlank { track.album }
                            ?: cachedHit?.album?.ifBlank { track.album }
                            ?: track.album,
                        coverUrl = resolved?.coverUrl?.ifBlank { track.coverUrl }
                            ?: cachedHit?.coverUrl?.ifBlank { track.coverUrl }
                            ?: track.coverUrl,
                        cacheKey = playCacheKey,
                        resumeAtMs = resumeMs,
                    )
                    PlaybackRetry.cancel()
                    historyStore.addPlay(track.toSessionTrack())
                    playHistory = historyStore.playHistory()
                } else if (autoPlay && !stalePlay()) {
                    Log.w("RhinePlayback", "Empty streamUrl for ${track.platform}: ${track.title} (${track.id})")
                    playbackError = "该曲目暂无可用音源（可能受版权或会员限制）"
                    isPlaying = false
                    controller.isPlaying = false
                    PlaybackRetry.cancel()
                }

                // 塞壬：播放已启动后再补歌词，不占用起播等待时间（详情与歌词文本均有缓存）。
                if (autoPlay && track.platform == MusicPlatform.SIREN && !staleLyrics() &&
                    currentLyricDoc.lines.isEmpty()
                ) {
                    scope.launch {
                        val doc = runCatching { sirenClient.fetchLyrics(track) }.getOrNull()
                        if (staleLyrics()) return@launch
                        if (doc == null) {
                            lyricMessage = "歌词暂不可用，点击重试"
                        } else {
                            currentLyricDoc = doc
                            lyricMessage = if (doc.lines.isEmpty()) "暂无歌词 / 纯音乐" else null
                            if (doc.lines.isNotEmpty()) lyricsCache.save(track.cacheKey, doc)
                        }
                    }
                }
            }.onFailure { err ->
                Log.w("RhinePlayback", "resolvePlayback failed for ${track.platform}: ${track.title}", err)
            }
            if (autoPlay && !stalePlay()) playbackLoading = false
        }
    }

    fun stepPlayback(delta: Int, userInitiated: Boolean = true) {
        if (archiveTracks.isEmpty()) return
        if (userInitiated) PlaybackRetry.cancel()
        val nextIndex = when (settings.playbackMode) {
            PlaybackMode.SHUFFLE -> shuffleDeck.nextIndex(archiveTracks.size, selectedIdx, delta)
            else -> ((selectedIdx + delta) % archiveTracks.size + archiveTracks.size) % archiveTracks.size
        }
        selectedIdx = nextIndex
        controller.selectTrack(nextIndex)
        controller.requestArchivePlaybackScroll()
        loadAndPlayTrack(nextIndex, autoPlay = true)
        if (userInitiated && !settings.keepListOnSwitch) {
            detailTargetPlaying = true
            isDetail = true
            controller.targetDetailMode = true
        }
    }

    fun saveSession(
        overrideList: List<MusicTrack> = archiveTracks,
        overrideIndex: Int = selectedIdx,
    ) {
        val track = currentPlayingTrack ?: return
        val list = overrideList
        if (list.isEmpty()) return
        // 优先保留真实行号，避免重复曲目重启后跳回第一次出现的位置（对齐上游 1b9424e）。
        val idx = if (overrideIndex in list.indices && list[overrideIndex].cacheKey == track.cacheKey) {
            overrideIndex
        } else {
            list.indexOfFirst { it.cacheKey == track.cacheKey }.takeIf { it >= 0 } ?: overrideIndex
        }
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

    fun cancelInFlightPlatformRequests() {
        searchRequestToken++
        searchJob?.cancel()
        searchJob = null
        isSearchingOnline = false
        collectionDetailRequestToken++
        artistRequestToken++
    }

    fun resetPlatformTransientUi(closeDetailAndQueue: Boolean) {
        cancelInFlightPlatformRequests()
        closeCustomColumn()
        revealPlaylistSlot = false
        onlineSearchResults = emptyList()
        searchResult = null
        searchActiveCategory = null
        searchCategoryPlaylists = emptyList()
        searchCategoryPodcasts = emptyList()
        collectionDetailTarget = null
        collectionDetailTracks = emptyList()
        collectionDetailLoading = false
        artistOverlay = null
        artistSongs = emptyList()
        artistAlbums = emptyList()
        artistLoading = false
        albumOverlay = null
        albumTracks = emptyList()
        albumLoading = false
        if (collectionOverview != null || archiveOverviewActive) {
            collectionOverview = null
            archiveOverviewActive = false
            controller.cancelOverview()
        }
        activeColumnKey = ""
        if (activeArchiveKey == ArchiveSlotKey.SEARCH) {
            activeArchiveKey = ArchiveSlotKey.LANE2
        }
        if (closeDetailAndQueue) {
            showQueue = false
            showLyricsPage = false
            showComments = false
            showPlaylistManager = false
            isDetail = false
            detailTargetPlaying = false
            controller.targetDetailMode = false
            selectedIdx = 0
            controller.selectTrack(0)
        } else if (!detailTargetPlaying) {
            isDetail = false
            controller.targetDetailMode = false
        }
    }

    fun openDetailForPlayback(targetPlaying: Boolean = true, snapCamera: Boolean = true) {
        val fromOtherPage = activeNavTab != MainNavTab.ARCHIVE ||
            artistOverlay != null ||
            albumOverlay != null ||
            collectionDetailTarget != null ||
            showCachedPage ||
            showPlaylistManager ||
            showComments ||
            showQueue ||
            showLyricsPage ||
            collectionOverview != null
        artistRequestToken++
        artistOverlay = null
        artistLoading = false
        albumOverlay = null
        collectionDetailRequestToken++
        collectionDetailTarget = null
        collectionDetailLoading = false
        showCachedPage = false
        showPlaylistManager = false
        showComments = false
        showQueue = false
        showLyricsPage = false
        if (collectionOverview != null) {
            collectionOverview = null
            controller.cancelOverview()
        }
        activeNavTab = MainNavTab.ARCHIVE
        if (!settings.keepListOnSwitch) {
            detailTargetPlaying = targetPlaying
            if (snapCamera && fromOtherPage) detailSnapToken++
            isDetail = true
            controller.targetDetailMode = true
        }
    }

    fun playFromList(track: MusicTrack, list: List<MusicTrack>) {
        val base = list.ifEmpty { listOf(track) }
        if (settings.singlePlayMode == SinglePlayMode.APPEND && archiveTracks.isNotEmpty()) {
            val appended = (archiveTracks.filter { it.cacheKey != track.cacheKey } + track).takeLast(100)
            val idx = appended.lastIndex.coerceAtLeast(0)
            if (customColumnKey.isBlank() ||
                customColumnKey.contains(":pl:") ||
                customColumnKey.contains(":album:") ||
                !customColumnKey.startsWith("custom:${settings.platform.id}:")
            ) {
                customColumnKey = newCustomColumnKey()
                customColumnTitle = "播放队列"
            }
            customPlaylistTracks = appended
            customColumnAccount = false
            customColumnActive = true
            setPlaylistContext(false)
            PlaylistFavorite.clearQueueSource()
            PlaylistCatalog.setCurrentKeys(emptySet())
            activeArchiveKey = if (hasCurrentPlaylistSlot) {
                archiveSlotAfterPlaylistLoad()
            } else if (activeArchiveKey == ArchiveSlotKey.SEARCH && searchSlotIsResults) {
                ArchiveSlotKey.LANE2
            } else {
                activeArchiveKey
            }
            selectedIdx = idx
            controller.selectTrack(idx)
            loadAndPlayTrack(idx, autoPlay = true, overrideList = appended)
        } else {
            val idx = base.indexOfFirst { it.cacheKey == track.cacheKey }.coerceAtLeast(0)
            openAdhocColumn(base, "播放队列")
            activeArchiveKey = if (hasCurrentPlaylistSlot) {
                archiveSlotAfterPlaylistLoad()
            } else if (activeArchiveKey == ArchiveSlotKey.SEARCH && searchSlotIsResults) {
                ArchiveSlotKey.LANE2
            } else {
                activeArchiveKey
            }
            selectedIdx = idx
            controller.selectTrack(idx)
            loadAndPlayTrack(idx, autoPlay = true, overrideList = base)
        }
        openDetailForPlayback(targetPlaying = true)
    }

    fun playCachedSong(song: CachedSong) {
        if (song.streamUrl.isBlank()) return
        showCachedPage = false
        playFromList(song.toTrack(), cachedSongs.map { it.toTrack() })
    }

    fun playAllCached() {
        cachedSongs.firstOrNull { it.streamUrl.isNotBlank() }?.let { playCachedSong(it) }
    }

    fun runSearch(keyword: String, type: SearchType, page: Int) {
        if (keyword.isBlank()) return
        val token = ++searchRequestToken
        val reqPlatform = settings.platform
        searchJob?.cancel()
        searchJob = scope.launch {
            isSearchingOnline = true
            try {
                val res = runCatching { musicSource.search(keyword, type, page, 30) }.getOrNull()
                if (token != searchRequestToken || settings.platform != reqPlatform) return@launch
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
            } finally {
                if (token == searchRequestToken) {
                    isSearchingOnline = false
                }
            }
        }
    }

    fun collectionScopeFor(target: CollectionDetailTarget): String =
        CollectionOrderStore.scopeKey(target.platform, accountKey, target.archiveKind, target.id)

    fun openCollectionDetail(target: CollectionDetailTarget) {
        val token = ++collectionDetailRequestToken
        collectionDetailTarget = target
        collectionDetailTracks = emptyList()
        collectionDetailLoading = true
        val scopeKey = collectionScopeFor(target)
        val savedOrder = collectionOrderStore.loadOrder(scopeKey)
        collectionDetailHasCustomOrder = savedOrder.isNotEmpty()
        scope.launch {
            val raw = runCatching {
                when (target) {
                    is CollectionDetailTarget.Playlist ->
                        fetchPlaylistTracksOf(target.summary, neteaseClient, qqClient, kugouClient, bodianClient)
                    is CollectionDetailTarget.Album ->
                        fetchAlbumTracksOf(target.album, neteaseClient, qqClient, kugouClient, bodianClient, sirenClient)
                }
            }.getOrDefault(emptyList())
            val ordered = if (savedOrder.isNotEmpty()) {
                CollectionOrderStore.applyManualOrder(raw, savedOrder)
            } else if (settings.playlistTrackOrder == PlaylistTrackOrder.DESC && target is CollectionDetailTarget.Playlist) {
                raw.reversed()
            } else {
                raw
            }
            if (token == collectionDetailRequestToken &&
                collectionDetailTarget?.platform == target.platform &&
                collectionDetailTarget?.id == target.id &&
                collectionDetailTarget?.archiveKind == target.archiveKind
            ) {
                collectionDetailTracks = ordered
                collectionDetailLoading = false
            }
        }
    }

    fun openAlbum(album: MusicAlbum) {
        openCollectionDetail(CollectionDetailTarget.Album(album))
    }

    fun openArtist(artist: MusicArtist) {
        val token = ++artistRequestToken
        val reqPlatform = settings.platform
        artistOverlay = artist
        artistSongs = emptyList()
        artistAlbums = emptyList()
        artistSongsPage = 1
        artistAlbumsPage = 1
        artistHasMoreSongs = false
        artistHasMoreAlbums = false
        artistLoading = true
        scope.launch {
            try {
                val songs = runCatching { musicSource.fetchArtistSongs(artist.id, 1, 30) }.getOrNull()
                val albums = runCatching { musicSource.fetchArtistAlbums(artist.id, 1, 30) }.getOrNull()
                if (token != artistRequestToken || settings.platform != reqPlatform || artistOverlay?.id != artist.id) {
                    return@launch
                }
                artistSongs = songs?.tracks.orEmpty()
                artistAlbums = albums?.albums.orEmpty()
                artistHasMoreSongs = songs?.hasMore == true
                artistHasMoreAlbums = albums?.hasMore == true
            } finally {
                if (token == artistRequestToken) {
                    artistLoading = false
                }
            }
        }
    }

    fun loadMoreArtistSongs() {
        val artist = artistOverlay ?: return
        if (artistLoading) return
        val token = ++artistRequestToken
        val reqPlatform = settings.platform
        val artistId = artist.id
        val page = artistSongsPage + 1
        scope.launch {
            artistLoading = true
            try {
                val res = runCatching { musicSource.fetchArtistSongs(artistId, page, 30) }.getOrNull()
                if (token != artistRequestToken || settings.platform != reqPlatform || artistOverlay?.id != artistId) {
                    return@launch
                }
                if (res != null) {
                    artistSongs = artistSongs + res.tracks
                    artistHasMoreSongs = res.hasMore
                    artistSongsPage = page
                }
            } finally {
                if (token == artistRequestToken) {
                    artistLoading = false
                }
            }
        }
    }

    fun loadMoreArtistAlbums() {
        val artist = artistOverlay ?: return
        if (artistLoading) return
        val token = ++artistRequestToken
        val reqPlatform = settings.platform
        val artistId = artist.id
        val page = artistAlbumsPage + 1
        scope.launch {
            artistLoading = true
            try {
                val res = runCatching { musicSource.fetchArtistAlbums(artistId, page, 30) }.getOrNull()
                if (token != artistRequestToken || settings.platform != reqPlatform || artistOverlay?.id != artistId) {
                    return@launch
                }
                if (res != null) {
                    artistAlbums = artistAlbums + res.albums
                    artistHasMoreAlbums = res.hasMore
                    artistAlbumsPage = page
                }
            } finally {
                if (token == artistRequestToken) {
                    artistLoading = false
                }
            }
        }
    }

    fun openPlaylist(playlist: MusicPlaylistSummary) {
        scope.launch {
            val fetched = runCatching {
                fetchPlaylistTracksOf(playlist, neteaseClient, qqClient, kugouClient, bodianClient)
            }.getOrDefault(emptyList())
            val tracks = if (settings.playlistTrackOrder == PlaylistTrackOrder.DESC) fetched.reversed() else fetched
            if (tracks.isNotEmpty()) {
                openCustomColumn(
                    tracks,
                    "custom:" + playlist.platform.id + ":pl:" + playlist.id,
                    playlist.title,
                    playlist.accountPlaylist,
                )
                // 载入歌单后回到资料库：停在「我的歌单」栏并高亮它。
                activeArchiveKey = archiveSlotAfterPlaylistLoad()
                selectedIdx = 0
                controller.selectTrack(0)
                loadAndPlayTrack(0, autoPlay = true, overrideList = tracks)
                openDetailForPlayback(targetPlaying = true)
            } else {
                settingsBanner = "歌单「${playlist.title}」暂无可播曲目"
            }
        }
    }

    /** 收藏歌单 / 我的歌单 / 专辑目录：供「选择专辑」俯瞰场景使用的条目列表。 */
    suspend fun loadArchiveDirectoryEntries(kind: String): List<DiscoverEntry> = when (kind) {
        "my_playlists", "sub_playlists" -> {
            val subscribed = kind == "sub_playlists"
            val fetched = when (settings.platform) {
                MusicPlatform.NETEASE -> settings.neteaseAccount?.uid?.takeIf { it > 0L }?.let { uid ->
                    runCatching { neteaseClient.fetchUserPlaylists(uid, subscribed = subscribed) }.getOrDefault(emptyList())
                } ?: emptyList()
                MusicPlatform.QQ -> runCatching {
                    if (subscribed) qqClient.fetchFavedPlaylists() else qqClient.fetchCreatedPlaylists()
                }.getOrDefault(emptyList())
                MusicPlatform.KUGOU -> runCatching {
                    kugouClient.fetchCloudPlaylists().filter { it.collected == subscribed }.map { it.toSummary() }
                }.getOrDefault(emptyList())
                MusicPlatform.BODIAN -> runCatching {
                    if (subscribed) bodianClient.fetchFavedPlaylists() else bodianClient.fetchCreatedPlaylists()
                }.getOrDefault(emptyList())
                else -> emptyList()
            }
            val fallback = myPlaylists.filter { if (subscribed) it.subscribed else !it.subscribed }
            fetched.ifEmpty { fallback }
                .filterNot { settings.hiddenArchiveCollections.contains("${it.platform.id}:pl:${it.id}") }
                .toDiscoverEntries()
        }
        "albums" -> when (settings.platform) {
            MusicPlatform.NETEASE -> if (settings.neteaseAccount != null) {
                runCatching { neteaseClient.fetchSubscribedAlbums() }.getOrDefault(emptyList())
            } else {
                emptyList()
            }
            MusicPlatform.QQ -> if (qqClient.hasCredential()) {
                runCatching { qqClient.fetchFavoriteAlbums() }.getOrDefault(emptyList())
            } else {
                emptyList()
            }
            MusicPlatform.BODIAN -> if (bodianClient.hasCredential()) {
                runCatching { bodianClient.fetchFavedAlbums() }.getOrDefault(emptyList())
            } else {
                emptyList()
            }
            MusicPlatform.SIREN -> sirenAlbums.ifEmpty {
                runCatching { sirenClient.fetchAlbums() }.getOrDefault(emptyList()).also { sirenAlbums = it }
            }
            else -> emptyList()
        }
            .filterNot { settings.hiddenArchiveCollections.contains("${it.platform.id}:album:${it.id}") }
            .toDiscoverAlbumEntries()
        else -> emptyList()
    }

    fun openCollectionOverview(entries: List<DiscoverEntry>, sourceTab: String? = null): Boolean {
        // 只选具体歌单/专辑：目录聚合行（没有实际 playlist/album 对象）不进入俯瞰。
        val collections = entries.filter {
            (it.kind == DiscoverEntryKind.PLAYLIST && it.playlist != null) ||
                (it.kind == DiscoverEntryKind.ALBUM && it.album != null)
        }
        if (collections.size < 2 || controller.overviewActive) return false
        if (archiveOverviewActive) {
            archiveOverviewActive = false
            controller.cancelOverview()
        }
        val specs = collections.map { entry ->
            val count = (entry.playlist?.trackCount ?: entry.album?.trackCount ?: 1).coerceAtLeast(1)
            SceneColumnSpec("overview:${entry.key}", entry.title, count, entry.kind == DiscoverEntryKind.ALBUM)
        }
        if (!controller.openDatasetOverview(specs)) return false
        collectionOverview = CollectionOverviewState(collections, sourceTab)
        return true
    }

    fun openCollectionEntry(entry: DiscoverEntry) {
        val playlist = entry.playlist
        val album = entry.album
        when {
            playlist != null -> scope.launch {
                val fetched = runCatching {
                    fetchPlaylistTracksOf(playlist, neteaseClient, qqClient, kugouClient, bodianClient)
                }.getOrDefault(emptyList())
                val tracks = if (settings.playlistTrackOrder == PlaylistTrackOrder.DESC) fetched.reversed() else fetched
                if (tracks.isEmpty()) {
                    settingsBanner = "歌单「${playlist.title}」暂无可播曲目"
                    return@launch
                }
                openCustomColumn(
                    tracks,
                    "custom:${playlist.platform.id}:pl:${playlist.id}",
                    playlist.title,
                    playlist.accountPlaylist,
                )
                activeArchiveKey = archiveSlotAfterPlaylistLoad()
                selectedIdx = 0
                controller.selectTrack(0)
                loadAndPlayTrack(0, true, overrideList = tracks)
                openDetailForPlayback(targetPlaying = true)
            }
            album != null -> scope.launch {
                val tracks = runCatching {
                    fetchAlbumTracksOf(album, neteaseClient, qqClient, kugouClient, bodianClient, sirenClient)
                }.getOrDefault(emptyList())
                if (tracks.isEmpty()) {
                    settingsBanner = "专辑「${album.title}」暂无可播曲目"
                    return@launch
                }
                openCustomColumn(
                    tracks,
                    "custom:${album.platform.id}:album:${album.id}",
                    album.title,
                )
                activeArchiveKey = archiveSlotAfterPlaylistLoad()
                selectedIdx = 0
                controller.selectTrack(0)
                loadAndPlayTrack(0, true, overrideList = tracks)
                openDetailForPlayback(targetPlaying = true)
            }
        }
    }

    fun cancelCollectionOverview() {
        val state = collectionOverview ?: return
        collectionOverview = null
        controller.cancelOverview()
        if (state.sourceTab != null) {
            discoverStartTab = state.sourceTab
            activeNavTab = MainNavTab.DISCOVER
        } else {
            activeNavTab = MainNavTab.ARCHIVE
        }
    }

    fun confirmCollectionOverview(columnKey: String, @Suppress("UNUSED_PARAMETER") trackIndex: Int) {
        val state = collectionOverview ?: return
        collectionOverview = null
        val entry = state.entries.firstOrNull { "overview:${it.key}" == columnKey } ?: return
        openCollectionEntry(entry)
    }

    fun confirmArchiveOverview(columnKey: String, trackIndex: Int) {
        archiveOverviewActive = false
        val tab = visibleArchiveTabs.firstOrNull {
            "tab:${settings.platform.id}:${it.key}" == columnKey
        }
        if (tab != null) {
            activeArchiveKey = tab.key
            when {
                tab.dataSource == "current_playlist" -> Unit
                tab.dataSource == "my_playlists" && settings.playlistContext -> Unit
                searchSlotIsResults -> closeCustomColumn()
                else -> parkCustomColumn()
            }
            val count = tracksForTab(tab).size
            selectedIdx = trackIndex.coerceIn(0, (count - 1).coerceAtLeast(0))
        }
        uiSounds.playSurfaceOpen()
    }

    /**
     * 「切换专辑」俯瞰的数据源：把目录展开成具体歌单（我的 / 收藏 / 私人雷达），
     * 直接显示「云村村民…」这类歌单名，而不是「雷达歌单」「我的收藏」这类目录名。
     */
    suspend fun loadArchiveOverviewPlaylists(): List<DiscoverEntry> {
        val lists = mutableListOf<MusicPlaylistSummary>()
        when (settings.platform) {
            MusicPlatform.NETEASE -> settings.neteaseAccount?.let { acc ->
                runCatching { neteaseClient.fetchUserPlaylists(acc.uid) }.getOrNull()?.let { lists += it }
            }
            MusicPlatform.QQ -> {
                runCatching { qqClient.fetchCreatedPlaylists() }.getOrNull()?.let { lists += it }
                runCatching { qqClient.fetchFavedPlaylists() }.getOrNull()?.let { lists += it }
            }
            MusicPlatform.KUGOU -> runCatching {
                kugouClient.fetchCloudPlaylists().map { it.toSummary() }
            }.getOrNull()?.let { lists += it }
            MusicPlatform.BODIAN -> {
                runCatching { bodianClient.fetchCreatedPlaylists() }.getOrNull()?.let { lists += it }
                runCatching { bodianClient.fetchFavedPlaylists() }.getOrNull()?.let { lists += it }
            }
            else -> Unit
        }
        if (settings.platform == MusicPlatform.NETEASE) lists += neteasePlaylists
        val entries = (lists.toDiscoverEntries() + myPlaylists.toDiscoverEntries())
            .filter { it.playlist != null }
            .distinctBy { "${it.playlist?.platform?.id}:${it.playlist?.id}" }
        return entries
    }

    /** 已有内存数据的俯瞰候选：雷达个性化歌单 + 账号歌单，无需等待网络。 */
    fun cachedArchiveOverviewPlaylists(): List<DiscoverEntry> {
        val lists = mutableListOf<MusicPlaylistSummary>()
        lists += myPlaylists
        if (settings.platform == MusicPlatform.NETEASE) lists += neteasePlaylists
        return lists.toDiscoverEntries()
            .filter { it.playlist != null }
            .distinctBy { "${it.playlist?.platform?.id}:${it.playlist?.id}" }
    }

    /** 打开「选择专辑」俯瞰：优先具体歌单，取不到时退回资料库栏位俯瞰。 */
    fun openArchiveCollectionOverview() {
        if (collectionOverview != null || controller.overviewActive || isDetail || showLyricsPage) return
        val cached = cachedArchiveOverviewPlaylists()
        if (cached.size >= 2 && openCollectionOverview(cached, sourceTab = null)) {
            uiSounds.playSurfaceOpen()
            return
        }
        scope.launch {
            settingsBanner = "正在读取歌单列表…"
            val entries = runCatching { loadArchiveOverviewPlaylists() }.getOrDefault(emptyList())
            if (entries.size >= 2 && openCollectionOverview(entries, sourceTab = null)) {
                uiSounds.playSurfaceOpen()
                return@launch
            }
            settingsBanner = ""
            // 离线或没有歌单目录时退回资料库栏位俯瞰（竖屏与横屏统一启用）。
            if (controller.openOverview()) {
                archiveOverviewActive = true
                uiSounds.playSurfaceOpen()
            } else {
                settingsBanner = "当前可切换的歌单不足 2 个"
            }
        }
    }

    LaunchedEffect(archiveDirectoryRequest) {
        val request = archiveDirectoryRequest
        if (request == 0) return@LaunchedEffect
        val kind = archiveDirectoryKind ?: return@LaunchedEffect
        val entries = runCatching { loadArchiveDirectoryEntries(kind) }.getOrDefault(emptyList())
        if (request != archiveDirectoryRequest) return@LaunchedEffect
        if (settings.autoCollectionOverview && activeNavTab == MainNavTab.ARCHIVE &&
            collectionOverview == null && !isDetail && !showLyricsPage &&
            entries.count { it.kind != DiscoverEntryKind.SONG } >= 2
        ) {
            openCollectionOverview(entries, sourceTab = null)
        }
    }

    LaunchedEffect(collectionOverview) {
        val state = collectionOverview ?: return@LaunchedEffect
        var lastKey: String? = null
        while (true) {
            val key = controller.overviewSelectedKey()
            if (key != null && key != lastKey) {
                lastKey = key
                val centerIdx = state.entries.indexOfFirst { "overview:${it.key}" == key }
                if (centerIdx >= 0) {
                    val indices = listOf(centerIdx, centerIdx - 1, centerIdx + 1)
                        .filter { it in state.entries.indices }
                    for (idx in indices) {
                        val entry = state.entries[idx]
                        val entryKey = "overview:${entry.key}"
                        val coverId = controller.coverId(entryKey, 0)
                        if (coverId >= 0) {
                            glViewRef?.renderer?.setLabelForId(
                                coverId,
                                entry.title,
                                entry.artist.ifBlank { entry.kind.fallback },
                                "MUSIC",
                                entry.key,
                            )
                            val url = entry.coverUrl
                            if (url.isNotBlank()) {
                                val ovKey = "ov:$url"
                                val bmp = coverCache.get(ovKey)?.takeIf { !it.isRecycled }
                                    ?: downloadCoverBitmap(coverHttp, url, 512)?.also { coverCache.put(ovKey, it) }
                                if (bmp != null) glViewRef?.renderer?.setCoverForId(coverId, bmp)
                            }
                        }
                    }
                }
            }
            delay(140L)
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

    /** 楼层回复：只有酷狗实现了该接口；再点一次收起。 */
    fun loadCommentReplies(commentId: String) {
        val track = commentsTrack ?: return
        if (commentReplies.containsKey(commentId)) {
            commentReplies = commentReplies - commentId
            return
        }
        if (track.platform != MusicPlatform.KUGOU) return
        scope.launch {
            val list = runCatching { kugouClient.fetchCommentReplies(track.id, commentId) }.getOrDefault(emptyList())
            commentReplies = commentReplies + (commentId to list)
        }
    }

    fun openComments(track: MusicTrack) {
        commentsTrack = track
        comments = emptyList()
        commentReplies = emptyMap()
        commentsPage = 1
        commentsHasMore = false
        commentsHot = true
        showComments = true
        loadComments(page = 1)
    }

    /**
     * 喜欢失败事件：详情页 / 歌词页的心形图标收到后闪红震动一下。
     * 用 SharedFlow 而不是 state 计数：跨层 state 计数在实测中不会触发子层重组。
     */
    val likeFailFlow = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val likeFailEvents: SharedFlow<Unit> = likeFailFlow

    // 歌单加歌 / 删曲的失败反馈与红心一致：图标闪红抖动，不弹字；
    // 连续失败到阈值才在屏幕正中说明原因。
    val playlistFailFlow = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val playlistFailEvents: SharedFlow<Unit> = playlistFailFlow
    var playlistFailStreak = 0

    fun playlistWriteFailed(reason: String) {
        playlistFailStreak++
        playlistFailFlow.tryEmit(Unit)
        if (playlistFailStreak >= 3) {
            CenterNoticeEvents.emit(reason)
            playlistFailStreak = 0
        }
    }

    /**
     * 红心 / 取消红心。
     *
     * 统一走当前音源的 [LikeCapable] 实现（网易云 / QQ / 酷狗 / 波点）；
     * 没有账号体系的平台（塞壬唱片 / 本地音乐）只落本地清单，
     * 红心反馈与在线平台保持一致。
     */
    fun toggleLike(track: MusicTrack) {
        val liked = likedKeys.contains(track.cacheKey)
        val source = musicSource
        fun applyLocal() {
            likedKeys = likedStore.setLiked(track.platform.id, track.id, !liked)
            if (track.platform == MusicPlatform.NETEASE) {
                neteaseLikedIds = if (liked) neteaseLikedIds - track.id else neteaseLikedIds + track.id
            }
            // 云端写入成功后立刻反馈到「喜欢」栏，省掉一次整单重取。
            fun toggledLane(list: List<MusicTrack>) =
                if (liked) list.filterNot { it.cacheKey == track.cacheKey } else list + track
            when (track.platform) {
                MusicPlatform.KUGOU -> kugouLikedTracks = toggledLane(kugouLikedTracks)
                MusicPlatform.QQ -> qqLikedTracks = toggledLane(qqLikedTracks)
                MusicPlatform.BODIAN -> bodianLikedTracks = toggledLane(bodianLikedTracks)
                else -> Unit
            }
            LikeToastEvents.emit(liked = !liked, title = track.title, subtitle = track.artist)
        }
        if (source !is LikeCapable) {
            applyLocal()
            return
        }
        scope.launch {
            source.setSongLiked(track, !liked)
                .onSuccess { applyLocal() }
                // 失败不弹字：只让图标闪红震动一下。
                .onFailure { err ->
                    Log.i("RhineLike", "setSongLiked failed: ${err.message}")
                    likeFailFlow.tryEmit(Unit)
                }
        }
    }

    fun refreshUserPlaylists() {
        scope.launch {
            val list = when (settings.platform) {
                MusicPlatform.NETEASE -> settings.neteaseAccount?.let { acc ->
                    runCatching { neteaseClient.fetchUserPlaylists(acc.uid) }.getOrNull()
                }
                MusicPlatform.QQ -> runCatching { qqClient.fetchMyPlaylists() }.getOrNull()
                MusicPlatform.KUGOU -> runCatching {
                    kugouClient.fetchCloudPlaylists().map { it.toSummary() }
                }.getOrNull()
                MusicPlatform.BODIAN -> runCatching { bodianClient.fetchMyPlaylists() }.getOrNull()
                else -> null
            }
            if (list != null) myPlaylists = list
        }
    }

    LaunchedEffect(activeNavTab, settings.platform, isPlatformLoggedIn) {
        if (activeNavTab == MainNavTab.MINE && myPlaylists.isEmpty() && isPlatformLoggedIn) {
            refreshUserPlaylists()
        }
    }

    suspend fun createPlaylistResult(name: String): Result<Unit> {
        if (settings.platform != MusicPlatform.NETEASE && settings.platform != MusicPlatform.KUGOU) {
            return Result.failure(IllegalStateException("当前平台暂不支持新建歌单"))
        }
        if (name.isBlank()) return Result.failure(IllegalArgumentException("歌单名称不能为空"))
        playlistBusy = true
        return try {
            val res = if (settings.platform == MusicPlatform.KUGOU) {
                kugouClient.createCloudPlaylist(name).map { listId ->
                    var confirmed = false
                    for (delayMs in listOf(0L, 300L, 900L, 1800L)) {
                        if (delayMs > 0) delay(delayMs)
                        val rows = runCatching { kugouClient.fetchCloudPlaylists() }.getOrDefault(emptyList())
                        val hit = rows.firstOrNull { !it.collected && (listId.isBlank() || it.listId == listId) && it.name == name }
                            ?: rows.firstOrNull { !it.collected && listId.isNotBlank() && it.listId == listId }
                        if (hit != null) {
                            myPlaylists = rows.map { it.toSummary() }
                            confirmed = true
                            break
                        }
                    }
                    if (!confirmed) refreshUserPlaylists()
                    PlaylistCatalog.bump()
                    settingsBanner = if (confirmed) "已创建歌单「$name」" else "已提交创建「$name」，列表稍后刷新"
                }
            } else {
                neteaseClient.createPlaylist(name).map {
                    refreshUserPlaylists()
                    PlaylistCatalog.bump()
                    settingsBanner = "已创建歌单「$name」"
                }
            }
            res
        } finally {
            playlistBusy = false
        }
    }

    suspend fun renamePlaylistResult(playlist: MusicPlaylistSummary, name: String): Result<Unit> {
        val kugou = settings.platform == MusicPlatform.KUGOU
        if (settings.platform != MusicPlatform.NETEASE && !kugou) {
            return Result.failure(IllegalStateException("当前平台暂不支持重命名歌单"))
        }
        if (name.isBlank()) return Result.failure(IllegalArgumentException("歌单名称不能为空"))
        playlistBusy = true
        return try {
            val result = if (kugou) {
                kugouClient.renameCloudPlaylist(playlist.id, name)
            } else {
                neteaseClient.renamePlaylist(playlist.id, name)
            }
            result.onSuccess {
                refreshUserPlaylists()
                PlaylistCatalog.bump()
                collectionDetailTarget?.let { cur ->
                    if (cur is CollectionDetailTarget.Playlist && cur.id == playlist.id) {
                        collectionDetailTarget = cur.copy(summary = cur.summary.copy(title = name))
                    }
                }
                settingsBanner = "已重命名为「$name」"
            }
        } finally {
            playlistBusy = false
        }
    }

    fun createPlaylist(name: String) {
        scope.launch {
            createPlaylistResult(name).onFailure { err ->
                settingsBanner = "创建歌单失败：${err.message ?: "未知错误"}"
            }
        }
    }

    fun renamePlaylist(playlist: MusicPlaylistSummary, name: String) {
        scope.launch {
            renamePlaylistResult(playlist, name).onFailure { err ->
                settingsBanner = "重命名失败：${err.message ?: "未知错误"}"
            }
        }
    }

    fun deletePlaylist(playlist: MusicPlaylistSummary) {
        if (settings.platform != MusicPlatform.NETEASE && settings.platform != MusicPlatform.QQ &&
            settings.platform != MusicPlatform.KUGOU
        ) {
            settingsBanner = "当前平台暂不支持删除歌单"
            return
        }
        scope.launch {
            playlistBusy = true
            val result = when (settings.platform) {
                MusicPlatform.QQ -> qqClient.deletePlaylist(playlist.id)
                MusicPlatform.KUGOU -> kugouClient.deleteCloudPlaylist(playlist.id, if (playlist.subscribed) 1 else 0)
                else -> neteaseClient.deletePlaylist(playlist)
            }
            result
                .onSuccess {
                    refreshUserPlaylists()
                    PlaylistCatalog.bump()
                    settingsBanner = playlistDeleteBanner(playlist)
                }
                .onFailure { err -> playlistWriteFailed("从歌单删除失败：${err.message ?: "未知错误"}") }
            playlistBusy = false
        }
    }

    fun addTrackToPlaylist(playlist: MusicPlaylistSummary, track: MusicTrack) {
        val kugou = settings.platform == MusicPlatform.KUGOU
        if (settings.platform != MusicPlatform.NETEASE && !kugou) {
            settingsBanner = "当前平台暂不支持加入歌单"
            return
        }
        if (!playlist.accountPlaylist) {
            // 确定性拒绝，重试也没用：直接说明原因。
            CenterNoticeEvents.emit("收藏或公开的歌单不能加歌，请先另存为自己的歌单")
            return
        }
        scope.launch {
            playlistBusy = true
            val result = if (kugou) {
                kugouClient.addCloudPlaylistTracks(playlist.id, listOf(track))
            } else {
                neteaseClient.addTracksToPlaylist(playlist.id, listOf(track.id))
            }
            result
                .onSuccess {
                    playlistFailStreak = 0
                    PlaylistCatalog.bump()
                    LikeToastEvents.emitPlaylistAdded(track.title, playlist.title)
                }
                .onFailure { err -> playlistWriteFailed("加入歌单失败：${err.message ?: "未知错误"}") }
            playlistBusy = false
        }
    }

    /** 详情页「缓存 / 删除缓存」：已缓存就删，否则加入缓存。 */
    fun toggleDetailCache(track: MusicTrack?, entry: CachedSong?) {
        if (track == null) return
        if (entry != null) removeCached(entry.cacheKey) else cacheTracks(listOf(track))
    }

    /**
     * 网易云听歌上报：真实播放满 3 秒报一次 start，之后每 30 秒报一次进度，
     * 切歌 / 离开时补最终进度。本地曲目、未登录、非网易云源一律不报。
     */
    @Composable
    fun PlaybackReportSection() {
        val track = currentPlayingTrack
        val playing by rememberUpdatedState(isPlaying)
        val netease = settings.platform == MusicPlatform.NETEASE
        LaunchedEffect(track?.cacheKey, netease) {
            if (track == null || !netease) return@LaunchedEffect
            if (track.platform != MusicPlatform.NETEASE) return@LaunchedEffect
            if (!neteaseClient.hasLoginCookie()) return@LaunchedEffect
            val session = buildString {
                val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
                repeat(12) { append(alphabet[Random.nextInt(alphabet.length)]) }
            }
            val quality = settings.soundQuality
            val song = NeteaseApiClient.ListenSong(
                id = track.id,
                timeSec = (track.durationMs / 1000L).toInt(),
                bitrate = when (quality) {
                    SoundQuality.STANDARD -> 128000
                    SoundQuality.EXHIGH -> 320000
                    SoundQuality.LOSSLESS -> 999000
                    SoundQuality.HIRES -> 1999000
                },
                level = quality.apiLevel,
            )
            val queue = PlaylistFavorite.queueSource.value
            val source = NeteaseApiClient.ListenSource(
                id = queue?.playlistId ?: "0",
                name = queue?.title.orEmpty(),
                type = if (queue != null) "list" else "",
            )
            val startedAtSec = System.currentTimeMillis() / 1000L
            var played = 0
            var started = false
            var plvSent = false
            var lastSent = 0
            try {
                while (true) {
                    delay(1000)
                    if (!playing) continue
                    played++
                    if (!started && played >= 3) {
                        started = neteaseClient.submitPlayState(track.id, session, 0)
                        // relay / 明细 / 打卡三条链路互相独立：任何一条慢请求都不能堵住另外两条。
                        scope.launch { plvSent = neteaseClient.reportListenStart(song, source, startedAtSec) }
                        scope.launch { neteaseClient.reportScrobbleStart(track.id, source.id) }
                    }
                    if (started && played - lastSent >= 30) {
                        lastSent = played
                        neteaseClient.submitPlayState(track.id, session, played)
                    }
                }
            } finally {
                if (played >= 3) {
                    withContext(NonCancellable) {
                        if (started) neteaseClient.submitPlayState(track.id, session, played)
                    }
                    // 听歌时长入库：按真实播放秒数提交 play 打卡（独立于 relay / NCBL 成败）。
                    scope.launch { neteaseClient.reportScrobblePlay(track.id, source.id, played) }
                    if (started) {
                        scope.launch {
                            // 上游要求先有 _plv 才结算 _pld；起播明细没成功就补一次。
                            if (!plvSent) {
                                plvSent = neteaseClient.reportListenStart(song, source, startedAtSec)
                            }
                            if (plvSent) {
                                neteaseClient.reportListenFinish(
                                    song = song,
                                    source = source,
                                    playedSec = played,
                                    endAtSec = System.currentTimeMillis() / 1000L,
                                    ended = false,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    /** 评论浮层单独成一个 composable：RhineDatabaseApp 的字节码已逼近 JVM 单方法上限。 */
    @Composable
    fun CommentsSection() {
        if (showComments) {
            CommentsOverlayHost(
                colors = colors, fonts = fonts, commentsTrack = commentsTrack, comments = comments, commentsLoading = commentsLoading, commentsHot = commentsHot,
                commentsHasMore = commentsHasMore, commentsPage = commentsPage, uiSounds = uiSounds, onCommentsHot = { value -> commentsHot = value },
                onComments = { list -> comments = list }, onLoadComments = { page -> loadComments(page) }, onShowComments = { value -> showComments = value },
                commentReplies = commentReplies,
                onLoadReplies = if (commentsTrack?.platform == MusicPlatform.KUGOU) { id -> loadCommentReplies(id) } else null,
            )
        }
    }

    /** 从当前队列的来源歌单里删掉一首（目前只支持酷狗账号歌单）。 */
    fun removeTrackFromCurrentPlaylist(track: MusicTrack) {
        val source = PlaylistFavorite.queueSource.value
        if (source == null) {
            CenterNoticeEvents.emit("当前队列不是歌单，无法删除曲目")
            return
        }
        val kugou = source.platform == MusicPlatform.KUGOU
        if (!kugou && source.platform != MusicPlatform.NETEASE) {
            CenterNoticeEvents.emit("当前平台暂不支持删除歌单曲目")
            return
        }
        if (!source.accountPlaylist) {
            CenterNoticeEvents.emit("收藏或公开的歌单不能删曲，请先另存为自己的歌单")
            return
        }
        if (kugou && track.fileId.isBlank()) {
            CenterNoticeEvents.emit("该曲目缺少歌单文件 id，无法删除")
            return
        }
        val removedIdx = customPlaylistTracks.indexOfFirst { it.cacheKey == track.cacheKey }
        scope.launch {
            playlistBusy = true
            val result = if (kugou) {
                kugouClient.deleteCloudPlaylistTracks(source.playlistId, listOf(track.fileId))
            } else {
                neteaseClient.removeTracksFromPlaylist(source.playlistId, listOf(track.id))
            }
            result
                .onSuccess {
                    val tracks = runCatching {
                        if (kugou) {
                            kugouClient.fetchCloudPlaylistTracks(source.playlistId)
                        } else {
                            neteaseClient.fetchPlaylistTracks(source.playlistId)
                        }
                    }.getOrDefault(emptyList())
                    playlistFailStreak = 0
                    customPlaylistTracks = tracks
                    PlaylistCatalog.setCurrentKeys(tracks.map { it.cacheKey }.toSet())
                    PlaylistCatalog.bump()
                    LikeToastEvents.emitPlaylistRemoved(track.title, source.title)
                    // 删掉的正是正在播的那首时，顺着列表往下播一首。
                    if (currentPlayingTrack?.cacheKey == track.cacheKey && tracks.isNotEmpty()) {
                        val next = selectedIdx.coerceIn(0, tracks.size - 1)
                        selectedIdx = next
                        controller.selectTrack(next)
                        loadAndPlayTrack(next, autoPlay = true, overrideList = tracks)
                    } else if (tracks.isNotEmpty()) {
                        // 选中项必须跟着列表收缩：越界后详情页会回落到正在播的那首，
                        // 表现为「删掉末尾一首就被弹回列表开头」。
                        val kept = if (removedIdx in 0 until selectedIdx) selectedIdx - 1 else selectedIdx
                        val next = kept.coerceIn(0, tracks.size - 1)
                        if (next != selectedIdx) {
                            selectedIdx = next
                            controller.selectTrack(next)
                        }
                    }
                }
                .onFailure { err -> playlistWriteFailed("删除曲目失败：${err.message ?: "未知错误"}") }
            playlistBusy = false
        }
    }

    fun adjustLyricOffset(delta: Long) {
        val track = currentPlayingTrack ?: return
        val next = (lyricOffsetMs + delta).coerceIn(-1000L, 1000L)
        lyricOffsetMs = next
        lyricOffsetStore.set(track.cacheKey, next)
    }

    /** 逐平台取歌词文档（本地歌曲返回 null）；只走歌词接口，不触发播放地址解析（避免「重新查找歌词」带副作用）。 */
    suspend fun fetchLyricsForPlatform(track: MusicTrack): LyricDocument? = when (track.platform) {
        MusicPlatform.NETEASE -> neteaseClient.fetchLyrics(track.id)
        MusicPlatform.SIREN -> sirenClient.fetchLyrics(track)
        MusicPlatform.QQ -> qqClient.fetchLyricDocument(track.id)
        MusicPlatform.KUGOU -> {
            val hash = track.id.lowercase()
            val lyricKeyword = if (track.artist.isNotBlank()) "${track.artist} - ${track.title}" else track.title
            val lrc = kugouClient.fetchLyrics(hash, lyricKeyword, track.durationMs)
            val karaoke = runCatching { kugouClient.fetchKaraokeLyric(hash, lyricKeyword, track.durationMs) }
                .getOrDefault("")
            LyricsParser.parse(raw = lrc, karaokeRaw = karaoke)
        }
        MusicPlatform.BODIAN -> LyricsParser.parse(raw = bodianClient.fetchLyrics(track.id))
        MusicPlatform.LOCAL -> null
    }

    /** 本地歌曲缺词时按「歌名 歌手」跨平台补词，只接受同名、同歌手、时长接近的录音（对齐 Qt sameRecording）。 */
    suspend fun matchLyricsOnline(track: MusicTrack): LyricDocument? {
        val query = "${track.title} ${track.artist}".trim()
        if (query.isBlank()) return null
        val candidates = runCatching {
            kugouClient.searchSongs(query, 3) + bodianClient.searchSongs(query, 3) + qqClient.searchSongs(query, 3)
        }.getOrDefault(emptyList())
        for (candidate in candidates) {
            if (!sameRecordingForLyrics(track, candidate)) continue
            val doc = runCatching { fetchLyricsForPlatform(candidate) }.getOrNull()
            if (doc != null && doc.lines.isNotEmpty()) return doc
        }
        return null
    }

    /** 「重新查找歌词」的取词入口：本地歌曲走跨平台补词，其余平台直接取词。 */
    suspend fun fetchLyricsOnline(track: MusicTrack): LyricDocument? =
        if (track.platform == MusicPlatform.LOCAL) matchLyricsOnline(track) else fetchLyricsForPlatform(track)

    /** 「重新查找歌词」：清空当前显示并回源重取；磁盘缓存不预删，成功后覆盖、失败保留（对齐 Qt）。 */
    fun refetchLyrics() {
        val track = currentPlayingTrack ?: return
        val lyricToken = lyricSeq.incrementAndGet()
        scope.launch {
            lyricMessage = when (track.platform) {
                MusicPlatform.SIREN -> "正在匹配歌词来源…"
                MusicPlatform.LOCAL -> "本地缺少歌词，正在匹配…"
                else -> "正在读取歌词…"
            }
            currentLyricDoc = LyricDocument.EMPTY
            val doc = runCatching { fetchLyricsOnline(track) }.getOrNull()
            if (lyricToken != lyricSeq.get()) return@launch
            if (doc == null) {
                lyricMessage = "歌词暂不可用，点击重试"
                return@launch
            }
            currentLyricDoc = doc
            lyricOffsetMs = lyricOffsetStore.get(track.cacheKey)
            lyricMessage = if (doc.lines.isEmpty()) "暂无歌词 / 纯音乐" else null
            if (doc.lines.isNotEmpty()) lyricsCache.save(track.cacheKey, doc)
        }
    }

    /** 详情页「歌手作品」：用曲目自带的歌手 id 打开歌手浮层。 */
    fun openArtistForTrack(track: MusicTrack) {
        val artistId = track.artistId
        if (artistId.isBlank()) return
        openArtist(
            MusicArtist(
                id = artistId,
                name = track.artist.substringBefore(" / ").trim().ifBlank { track.artist },
                platform = track.platform,
            ),
        )
    }

    /** 将队列编辑结果统一提交到可见播放队列栏并立即落盘会话。 */
    fun commitEditedQueue(updated: List<MusicTrack>, nextIdx: Int) {
        val editingExistingQueue = isCustomColumn || activeArchiveTab.dataSource == "current_playlist"
        if (!editingExistingQueue || customColumnKey.isBlank()) {
            customColumnKey = newCustomColumnKey()
            customColumnTitle = "播放队列"
            customColumnAccount = false
            setPlaylistContext(false)
            PlaylistFavorite.clearQueueSource()
            PlaylistCatalog.setCurrentKeys(emptySet())
        }
        customPlaylistTracks = updated
        customColumnActive = true
        if (hasCurrentPlaylistSlot) {
            activeArchiveKey = archiveSlotAfterPlaylistLoad()
        } else if (activeArchiveKey == ArchiveSlotKey.SEARCH && searchSlotIsResults) {
            activeArchiveKey = ArchiveSlotKey.LANE2
        }
        if (nextIdx != selectedIdx) {
            selectedIdx = nextIdx
            controller.selectTrack(nextIdx)
        }
        saveSession(overrideList = updated, overrideIndex = nextIdx)
    }

    /** 批量加入队列或下一首播放：保留传入顺序并在随机模式下优先消费插队行号。 */
    fun enqueueBatchTracks(additions: List<MusicTrack>, playNext: Boolean) {
        if (additions.isEmpty()) return
        val (list, nextIdx, inserted) = PlaybackQueueOps.enqueueBatch(
            tracks = archiveTracks,
            currentIdx = selectedIdx,
            additions = additions,
            playNext = playNext,
            allowDuplicates = false,
        )
        if (inserted.isEmpty()) {
            settingsBanner = "已在播放队列中"
            return
        }
        if (playNext) shuffleDeck.enqueuePriorityNext(inserted)
        commitEditedQueue(list, nextIdx)
        settingsBanner = if (playNext) {
            if (inserted.size == 1) "已设为下一首播放" else "已将 ${inserted.size} 首插入下一首"
        } else {
            if (inserted.size == 1) "已加入播放队列" else "已将 ${inserted.size} 首加入播放队列"
        }
    }

    /** 详情页「加入队列」/「下一首播放」：不打断当前播放，只改当前播放列表。 */
    fun enqueueTrack(track: MusicTrack, playNext: Boolean) {
        enqueueBatchTracks(listOf(track), playNext)
    }

    fun moveQueueItem(from: Int, to: Int) {
        val (moved, nextIdx) = PlaybackQueueOps.moveItem(archiveTracks, selectedIdx, from, to)
        if (moved === archiveTracks) return
        shuffleDeck.onItemMoved(from, to)
        commitEditedQueue(moved, nextIdx)
    }

    fun setVolume(value: Float) {
        val next = value.coerceIn(0f, 1f)
        volume = next
        audioPlayer.volume = next
        updateSettings { it.copy(volume = next) }
    }

    fun stepVolume(delta: Float) {
        setVolume(volume + delta)
    }

    fun removeFromQueue(index: Int) {
        val removed = PlaybackQueueOps.removeItem(archiveTracks, selectedIdx, index) ?: return
        val (updated, nextIdx) = removed
        shuffleDeck.onItemRemoved(index, updated.size)
        commitEditedQueue(updated, nextIdx)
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

    /** 拉起已下载并校验通过的 APK 系统覆盖安装；若缺少未知来源权限则引导授权并在返回后自动继续。 */
    fun installDownloadedUpdate() {
        val path = projectUpdateState.apkFilePath ?: return
        val apkFile = File(path)
        when (AppUpdateDownloader.launchApkInstall(context, apkFile)) {
            InstallLaunchResult.LAUNCHED -> {
                pendingInstallApkPath = null
                settingsBanner = "已唤起系统安装器，确认后即可覆盖升级"
            }
            InstallLaunchResult.NEEDS_UNKNOWN_SOURCES_PERMISSION -> {
                pendingInstallApkPath = path
                val msg = "请在系统设置中允许本应用安装未知应用，开启后返回即可自动继续安装"
                projectUpdateState = projectUpdateState.copy(statusText = msg)
                settingsBanner = msg
            }
            InstallLaunchResult.FILE_MISSING -> {
                pendingInstallApkPath = null
                val msg = "安装包缓存已失效，请重新下载"
                projectUpdateState = projectUpdateState.copy(
                    phase = AppUpdatePhase.FAILED,
                    apkFilePath = null,
                    statusText = msg,
                    errorMessage = msg,
                )
                settingsBanner = msg
            }
            InstallLaunchResult.FAILED -> {
                pendingInstallApkPath = null
                val msg = "无法拉起系统安装器，可尝试「前往 GitHub ↗」"
                projectUpdateState = projectUpdateState.copy(statusText = msg, errorMessage = msg)
                settingsBanner = msg
            }
        }
    }

    DisposableEffect(context) {
        val activity = context as? MainActivity
        val listener: () -> Unit = {
            val pending = pendingInstallApkPath
            if (pending != null &&
                (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls())
            ) {
                pendingInstallApkPath = null
                installDownloadedUpdate()
            }
        }
        activity?.onActivityResumed = listener
        onDispose {
            if (activity?.onActivityResumed === listener) activity.onActivityResumed = null
        }
    }

    /** 本项目（RMDKOTLIN）版本检查：优先请求 GitHub releases/latest JSON，获取 APK 直链与 SHA-256。 */
    fun checkForProjectUpdate(silent: Boolean) {
        val busy = projectUpdateState.phase == AppUpdatePhase.DOWNLOADING ||
            projectUpdateState.phase == AppUpdatePhase.VERIFYING
        if (busy) {
            if (!silent) settingsBanner = "正在下载或校验更新，请稍候"
            return
        }
        scope.launch {
            if (!silent) {
                projectUpdateStatus = "正在检查本项目最新版本…"
                projectUpdateState = projectUpdateState.copy(
                    phase = AppUpdatePhase.CHECKING,
                    statusText = "正在检查本项目最新版本…",
                    errorMessage = null,
                )
            }
            val release = runCatching {
                UpdateChecker.fetchLatestProjectRelease("fsxhtvgsdjh-maker/RhineMusicDatabase-for-android")
            }.getOrNull()
            val current = runCatching {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
            }.getOrDefault("")
            val hasNewer = release != null && isNewerVersion(release.tagName, current)
            projectUpdateStatus = when {
                release == null -> "无法获取本项目版本信息"
                hasNewer -> "发现新版本 ${release.tagName} · ${release.publishedAt.take(10)}"
                else -> "已是最新版本 $current"
            }
            val stillBusy = projectUpdateState.phase == AppUpdatePhase.DOWNLOADING ||
                projectUpdateState.phase == AppUpdatePhase.VERIFYING
            if (!stillBusy) {
                val keepReady = release != null &&
                    projectUpdateState.latestRelease?.tagName == release.tagName &&
                    projectUpdateState.phase == AppUpdatePhase.READY_TO_INSTALL &&
                    projectUpdateState.apkFilePath?.let { File(it).isFile } == true
                projectUpdateState = when {
                    release == null -> projectUpdateState.copy(
                        phase = AppUpdatePhase.IDLE,
                        hasNewerVersion = false,
                        statusText = "无法获取本项目版本信息，请检查网络后重试",
                        errorMessage = "无法获取本项目版本信息",
                    )
                    keepReady -> projectUpdateState.copy(
                        latestRelease = release,
                        hasNewerVersion = hasNewer,
                        statusText = projectUpdateState.statusText,
                        errorMessage = null,
                    )
                    else -> AppUpdateUiState(
                        phase = AppUpdatePhase.IDLE,
                        latestRelease = release,
                        hasNewerVersion = hasNewer,
                        statusText = projectUpdateStatus,
                        totalBytes = release.apkSizeBytes,
                    )
                }
            }
        }
    }

    /** 应用内流式下载最新版本 APK，校验魔数 / SHA-256 / 包名后自动唤起系统覆盖安装。 */
    fun startProjectUpdateDownload(forceRedownload: Boolean = false) {
        if (projectUpdateState.phase == AppUpdatePhase.DOWNLOADING ||
            projectUpdateState.phase == AppUpdatePhase.VERIFYING
        ) {
            return
        }
        updateDownloadJob?.cancel()
        updateDownloadJob = scope.launch {
            var release = projectUpdateState.latestRelease
            if (release == null || release.apkDownloadUrl.isNullOrBlank()) {
                projectUpdateState = projectUpdateState.copy(
                    phase = AppUpdatePhase.CHECKING,
                    statusText = "正在获取最新安装包信息…",
                    errorMessage = null,
                )
                release = runCatching {
                    UpdateChecker.fetchLatestProjectRelease("fsxhtvgsdjh-maker/RhineMusicDatabase-for-android")
                }.getOrNull()
            }
            val url = release?.apkDownloadUrl
            if (release == null || url.isNullOrBlank()) {
                val msg = "未能获取 APK 下载地址，请稍后重试或点击「前往 GitHub ↗」"
                projectUpdateState = projectUpdateState.copy(
                    phase = AppUpdatePhase.FAILED,
                    statusText = msg,
                    errorMessage = msg,
                )
                settingsBanner = msg
                return@launch
            }
            val fileName = release.apkAssetName ?: "RMDKOTLIN-${release.tagName}.apk"
            val candidates = UpdateChecker.buildDownloadCandidates(url, useMirrorFallback = true)
            projectUpdateState = projectUpdateState.copy(
                phase = AppUpdatePhase.DOWNLOADING,
                latestRelease = release,
                downloadedBytes = 0L,
                totalBytes = release.apkSizeBytes,
                speedBytesPerSec = 0L,
                sourceLabel = candidates.firstOrNull()?.label.orEmpty(),
                statusText = "正在连接下载节点…",
                errorMessage = null,
            )
            val result = AppUpdateDownloader.downloadApk(
                targetDir = AppUpdateDownloader.updatesDir(context),
                fileName = fileName,
                candidates = candidates,
                expectedSizeBytes = release.apkSizeBytes,
                expectedSha256 = release.expectedSha256,
                forceRedownload = forceRedownload,
                apkValidator = { f -> AppUpdateDownloader.validateAndroidApk(context, f) },
                onProgress = { downloaded, total, speedBps, sourceLabel ->
                    scope.launch {
                        projectUpdateState = projectUpdateState.copy(
                            phase = AppUpdatePhase.DOWNLOADING,
                            downloadedBytes = downloaded,
                            totalBytes = total,
                            speedBytesPerSec = speedBps,
                            sourceLabel = sourceLabel,
                            statusText = "正在通过 $sourceLabel 下载…",
                        )
                    }
                },
                onVerifying = {
                    scope.launch {
                        projectUpdateState = projectUpdateState.copy(
                            phase = AppUpdatePhase.VERIFYING,
                            speedBytesPerSec = 0L,
                            statusText = "正在校验 SHA-256 与安装包完整性…",
                        )
                    }
                },
            )
            when (result) {
                is DownloadResult.Success -> {
                    val readyText = if (result.reusedCache) {
                        "已复用本地已校验安装包（${release.tagName}）"
                    } else {
                        "下载并校验完成（${result.sourceLabel}）"
                    }
                    projectUpdateState = projectUpdateState.copy(
                        phase = AppUpdatePhase.READY_TO_INSTALL,
                        downloadedBytes = result.file.length(),
                        totalBytes = result.file.length(),
                        speedBytesPerSec = 0L,
                        sourceLabel = result.sourceLabel,
                        apkFilePath = result.file.absolutePath,
                        statusText = readyText,
                        errorMessage = null,
                    )
                    settingsBanner = readyText
                    installDownloadedUpdate()
                }
                is DownloadResult.Failure -> {
                    projectUpdateState = projectUpdateState.copy(
                        phase = AppUpdatePhase.FAILED,
                        speedBytesPerSec = 0L,
                        statusText = "下载失败",
                        errorMessage = result.message,
                    )
                    settingsBanner = "更新包下载失败：${result.message}"
                }
            }
        }
    }

    fun cancelProjectUpdateDownload() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        projectUpdateState = projectUpdateState.copy(
            phase = AppUpdatePhase.IDLE,
            speedBytesPerSec = 0L,
            statusText = "已取消下载",
            errorMessage = null,
        )
        settingsBanner = "已取消下载更新包"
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
                            neteaseRadarTitle = radarPl.title
                            val radar = runCatching { neteaseClient.fetchPlaylistTracks(radarPl.id) }.getOrDefault(emptyList())
                            if (radar.isNotEmpty()) neteaseRadarTracks = radar
                        }
                    }
                }
                val acc = runCatching { neteaseClient.fetchAccount() }.getOrNull()
                if (acc != null) {
                    updateSettings { it.copy(neteaseAccount = acc) }
                    runCatching {
                        val userPls = neteaseClient.fetchUserPlaylists(acc.uid)
                        if (settings.platform == MusicPlatform.NETEASE) myPlaylists = userPls
                        val myPl = userPls.firstOrNull { !it.subscribed && !it.special }
                            ?: userPls.firstOrNull { !it.subscribed }
                        myPl?.let {
                            neteaseMyPlaylistTracks = runCatching { neteaseClient.fetchPlaylistTracks(it.id) }.getOrDefault(emptyList())
                        }
                        userPls.firstOrNull { it.subscribed }?.let { subPl ->
                            neteaseSubPlaylistTracks = runCatching { neteaseClient.fetchPlaylistTracks(subPl.id) }.getOrDefault(emptyList())
                        }
                    }
                    runCatching {
                        val subAlbums = neteaseClient.fetchSubscribedAlbums()
                        if (settings.platform == MusicPlatform.NETEASE) mineAlbums = subAlbums
                        subAlbums.firstOrNull()?.let { firstAlbum ->
                            val tracks = runCatching { neteaseClient.fetchAlbumTracks(firstAlbum.id) }.getOrDefault(emptyList())
                            if (tracks.isNotEmpty()) neteaseAlbumTracks = tracks
                        }
                    }
                    if (neteaseAlbumTracks.isEmpty()) {
                        runCatching {
                            val albumTracks = neteaseClient.fetchNewAlbumTracks()
                            if (albumTracks.isNotEmpty()) neteaseAlbumTracks = albumTracks
                        }
                    }
                    runCatching { neteaseLikedTracks = neteaseClient.fetchAllLikedSongs(acc.uid) }
                    runCatching {
                        val ids = neteaseClient.fetchLikedSongIds(acc.uid).toSet()
                        neteaseLikedIds = ids
                        likedKeys = likedStore.mergePlatform(MusicPlatform.NETEASE.id, ids)
                    }
                } else {
                    runCatching {
                        val albumTracks = neteaseClient.fetchNewAlbumTracks()
                        if (albumTracks.isNotEmpty()) neteaseAlbumTracks = albumTracks
                    }
                }
            }

            MusicPlatform.QQ -> scope.launch {
                val charts = runCatching { qqClient.fetchToplists() }.getOrDefault(emptyList())
                qqPlaylists = charts
                runCatching {
                    val rec = qqClient.fetchRecommendedPlaylists(30)
                    if (rec.isNotEmpty()) qqRecommendedPlaylists = rec
                }
                val hotId = charts.pickChartId("巅峰")?.toIntOrNull() ?: 26
                val surgeId = charts.pickChartId("飙升")?.toIntOrNull() ?: 62
                runCatching { qqHotTracks = qqClient.fetchToplistTracks(hotId, 100) }
                runCatching { qqSurgeTracks = qqClient.fetchToplistTracks(surgeId, 100) }
                if (qqClient.hasCredential()) {
                    runCatching {
                        val daily = qqClient.fetchDailySongs()
                        if (daily.isNotEmpty()) qqDailyTracks = daily
                    }
                    runCatching {
                        val userPls = qqClient.fetchMyPlaylists()
                        if (settings.platform == MusicPlatform.QQ) myPlaylists = userPls
                        userPls.firstOrNull { !it.subscribed }?.let { myPl ->
                            qqMyPlaylistTracks = runCatching { qqClient.fetchPlaylistTracks(myPl.id) }.getOrDefault(emptyList())
                        }
                        userPls.firstOrNull { it.subscribed }?.let { subPl ->
                            qqSubPlaylistTracks = runCatching { qqClient.fetchPlaylistTracks(subPl.id) }.getOrDefault(emptyList())
                        }
                    }
                    runCatching {
                        val favAlbums = qqClient.fetchFavoriteAlbums()
                        if (settings.platform == MusicPlatform.QQ) mineAlbums = favAlbums
                        favAlbums.firstOrNull()?.let { firstAlbum ->
                            val tracks = runCatching { qqClient.fetchAlbumTracks(firstAlbum.id) }.getOrDefault(emptyList())
                            if (tracks.isNotEmpty()) qqAlbumTracks = tracks
                        }
                    }
                    // 与酷狗同口径：「喜欢」栏以服务端为准，只有读成功才覆盖本地红心。
                    qqClient.fetchLikedTracks().onSuccess { liked ->
                        qqLikedTracks = liked
                        likedKeys = likedStore.mergePlatform(MusicPlatform.QQ.id, liked.map { it.id })
                    }
                }
            }

            MusicPlatform.KUGOU -> scope.launch {
                // 上游读账号前先续期 token；失败不打断后续拉取，只是这次不更新凭据。
                if (kugouClient.hasCredential()) {
                    kugouClient.refreshLoginToken().onSuccess { credential ->
                        updateSettings { it.copy(kugouCookie = credential) }
                    }
                }
                val charts = runCatching { kugouClient.fetchRankCharts() }.getOrDefault(emptyList())
                kugouPlaylists = charts
                runCatching {
                    val rec = kugouClient.fetchCategoryPlaylists("0", 1)
                    if (rec.isNotEmpty()) kugouRecommendedPlaylists = rec
                }
                val hotId = charts.pickChartId("TOP500", "热歌") ?: "8888"
                val surgeId = charts.pickChartId("飙升") ?: "6666"
                runCatching { kugouHotTracks = kugouClient.fetchRankTracks(hotId, 100) }
                runCatching { kugouSurgeTracks = kugouClient.fetchRankTracks(surgeId, 100) }
                if (kugouClient.hasCredential()) {
                    runCatching {
                        val daily = kugouClient.fetchDailyRecommend()
                        if (daily.isNotEmpty()) kugouDailyTracks = daily
                    }
                    runCatching {
                        val userPls = kugouClient.fetchCloudPlaylists().map { it.toSummary() }
                        if (settings.platform == MusicPlatform.KUGOU) myPlaylists = userPls
                        val myPl = userPls.firstOrNull { !it.subscribed && !it.special }
                            ?: userPls.firstOrNull { !it.subscribed }
                        myPl?.let {
                            kugouMyPlaylistTracks = runCatching { kugouClient.fetchCloudPlaylistTracks(it.id) }.getOrDefault(emptyList())
                        }
                        userPls.firstOrNull { it.subscribed }?.let { subPl ->
                            kugouSubPlaylistTracks = runCatching { kugouClient.fetchCloudPlaylistTracks(subPl.id) }.getOrDefault(emptyList())
                        }
                    }
                }
                // 「喜欢」栏以云端「我喜欢」歌单为准：只有读成功才用服务端 id 覆盖本地红心，
                // 读失败（未登录 / 断网）保留上一份，避免一次失败把本地红心清空。
                kugouClient.fetchLikedTracks().onSuccess { liked ->
                    kugouLikedTracks = liked
                    likedKeys = likedStore.mergePlatform(MusicPlatform.KUGOU.id, liked.map { it.id })
                }
            }

            MusicPlatform.BODIAN -> scope.launch {
                val charts = runCatching { bodianClient.fetchCharts() }.getOrDefault(emptyList())
                bodianPlaylists = charts
                runCatching {
                    val rec = bodianClient.fetchRecommendedPlaylists()
                    if (rec.isNotEmpty()) bodianRecommendedPlaylists = rec
                }
                runCatching {
                    val daily = bodianClient.fetchDailySongs()
                    if (daily.isNotEmpty()) bodianDailyTracks = daily
                }
                runCatching {
                    val guess = bodianClient.fetchGuessTracks()
                    if (guess.isNotEmpty()) bodianGuessTracks = guess
                }
                val hotId = charts.firstOrNull()?.id ?: "16"
                val newId = charts.getOrNull(1)?.id ?: "17"
                runCatching { bodianHotTracks = bodianClient.fetchChartTracks(hotId, 100) }
                runCatching { bodianNewTracks = bodianClient.fetchChartTracks(newId, 100) }
                if (bodianClient.hasCredential()) {
                    runCatching {
                        val userPls = bodianClient.fetchMyPlaylists()
                        if (settings.platform == MusicPlatform.BODIAN) myPlaylists = userPls
                        val myPl = userPls.firstOrNull { !it.subscribed && !it.special }
                            ?: userPls.firstOrNull { !it.subscribed }
                        myPl?.let {
                            bodianMyPlaylistTracks = runCatching { bodianClient.fetchPlaylistTracks(it.id) }.getOrDefault(emptyList())
                        }
                        userPls.firstOrNull { it.subscribed }?.let { subPl ->
                            bodianSubPlaylistTracks = runCatching { bodianClient.fetchPlaylistTracks(subPl.id) }.getOrDefault(emptyList())
                        }
                    }
                    runCatching {
                        val favAlbums = bodianClient.fetchFavedAlbums()
                        if (settings.platform == MusicPlatform.BODIAN) mineAlbums = favAlbums
                        favAlbums.firstOrNull()?.let { firstAlbum ->
                            val tracks = runCatching { bodianClient.fetchAlbumTracks(firstAlbum.id) }.getOrDefault(emptyList())
                            if (tracks.isNotEmpty()) bodianAlbumTracks = tracks
                        }
                    }
                }
                // 与酷狗同口径：「喜欢」栏以服务端「我喜欢」歌单为准，读失败保留本地。
                bodianClient.fetchLikedTracks().onSuccess { liked ->
                    bodianLikedTracks = liked
                    likedKeys = likedStore.mergePlatform(MusicPlatform.BODIAN.id, liked.map { it.id })
                }
            }

            MusicPlatform.SIREN -> scope.launch {
                if (sirenCatalog.isEmpty()) {
                    runCatching {
                        val siren = sirenClient.fetchMusicCatalog()
                        if (siren.isNotEmpty()) sirenCatalog = siren
                    }
                }
                if (sirenAlbums.isEmpty()) {
                    runCatching {
                        val albums = sirenClient.fetchAlbums()
                        if (albums.isNotEmpty()) {
                            sirenAlbums = albums
                            if (settings.platform == MusicPlatform.SIREN) mineAlbums = albums
                        }
                    }
                }
            }

            MusicPlatform.LOCAL -> {
                // 先扫描一次：应用私有目录里导入的本地音频不依赖媒体读取权限。
                scope.launch { localTracks = localScanner.scanTracks() }
                val granted = ContextCompat.checkSelfPermission(context, audioPermName) == PackageManager.PERMISSION_GRANTED
                if (!granted) {
                    permissionLauncher.launch(audioPermName)
                }
            }
        }
    }

    fun logoutCurrentPlatform() {
        val platform = settings.platform
        when (platform) {
            MusicPlatform.NETEASE -> {
                neteaseClient.setCookieString("")
                updateSettings { it.copy(neteaseCookie = "", neteaseAccount = null) }
                neteaseLikedIds = emptySet()
                neteaseLikedTracks = emptyList()
                neteaseDailyTracks = emptyList()
                neteaseMyPlaylistTracks = emptyList()
                neteaseSubPlaylistTracks = emptyList()
                neteaseAlbumTracks = emptyList()
                neteaseRadarTracks = emptyList()
                neteaseRadarTitle = ""
            }
            MusicPlatform.QQ -> {
                qqClient.setCredentialCookie("")
                updateSettings { it.copy(qqCookie = "") }
                qqLikedTracks = emptyList()
                qqDailyTracks = emptyList()
                qqMyPlaylistTracks = emptyList()
                qqSubPlaylistTracks = emptyList()
                qqAlbumTracks = emptyList()
            }
            MusicPlatform.KUGOU -> {
                kugouClient.setCredentialCookie("")
                updateSettings { it.copy(kugouCookie = "") }
                kugouLikedTracks = emptyList()
                kugouDailyTracks = emptyList()
                kugouMyPlaylistTracks = emptyList()
                kugouSubPlaylistTracks = emptyList()
            }
            MusicPlatform.BODIAN -> {
                bodianClient.setCredentialString("")
                updateSettings { it.copy(bodianCookie = "") }
                bodianLikedTracks = emptyList()
                bodianMyPlaylistTracks = emptyList()
                bodianSubPlaylistTracks = emptyList()
                bodianAlbumTracks = emptyList()
            }
            else -> Unit
        }
        if (platform.supportsLogin) {
            likedKeys = likedStore.mergePlatform(platform.id, emptyList())
        }
        myPlaylists = emptyList()
        mineAlbums = emptyList()
        resetPlatformTransientUi(closeDetailAndQueue = true)
        loadPlatformData(platform)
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
    val liveSceneColumns by rememberUpdatedState(sceneColumns)

    // 拖动 3D 场景时每跨一格都会回调一次：曲目解析（网络）与封面预取都推迟到停手后，
    // 否则快速划过几栏会连续发起几十次解析与几十轮纹理上传，主线程与 GL 线程都会被拖住。
    val scrollSettleJob = remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var lastSelectionSoundAt by remember { mutableLongStateOf(0L) }

    fun playSelectionThrottled() {
        val now = System.currentTimeMillis()
        if (now - lastSelectionSoundAt < 70L) return
        lastSelectionSoundAt = now
        uiSounds.playSelection()
    }

    fun scheduleScrollSettleLoad() {
        scrollSettleJob.value?.cancel()
        scrollSettleJob.value = scope.launch {
            delay(160L)
            if (controller.isUserScrolling) delay(200L)
            if (controller.isUserScrolling) return@launch
            val column = liveSceneColumns.firstOrNull { it.key == activeColumnKey }
            if (column != null) {
                loadAndPlayTrack(selectedIdx, autoPlay = false, overrideList = column.tracks)
            } else {
                loadAndPlayTrack(selectedIdx, autoPlay = false)
            }
        }
    }

    // 播放器回调在 DisposableEffect(Unit) 里只注册一次：闭包若直接捕获 stepPlayback / archiveTracks，
    // 拿到的是首次组合时的实例（那时列表还没加载完，archiveTracks 还是空的），结果就是「播完不自动下一首」，
    // 通知栏 / 耳机线控的上一首、下一首同样失效。统一改为读最新一次组合的回调。
    val latestOnTrackEnded by rememberUpdatedState<() -> Unit> {
        Log.i(
            "RhinePlayback",
            "track ended mode=${settings.playbackMode} idx=$selectedIdx size=${liveArchiveTracks.size}",
        )
        when (settings.playbackMode) {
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
    val latestOnNext by rememberUpdatedState<() -> Unit> { stepPlayback(1) }
    val latestOnPrev by rememberUpdatedState<() -> Unit> { stepPlayback(-1) }
    val latestOnPlaybackError by rememberUpdatedState<(String) -> Unit> { message ->
        playbackError = message
        PlaybackRetry.start(
            scope = scope,
            policy = settings.playbackFailurePolicy,
            track = currentPlayingTrack,
            list = liveArchiveTracks,
            index = selectedIdx,
            cachedSongs = cachedSongs,
            onRetry = { loadAndPlayTrack(selectedIdx, autoPlay = true, fromRetry = true) },
            onPlayCached = { entry -> playCachedSong(entry) },
            onMessage = { text -> playbackError = text },
            onGiveUp = {
                isPlaying = false
                controller.isPlaying = false
            },
        )
    }

    DisposableEffect(Unit) {
        uiSounds.preload()
        audioPlayer.onStateChanged = { playing ->
            if (playing) uiSounds.cancelStartupVoice()
            isPlaying = playing
            controller.isPlaying = playing
        }
        audioPlayer.onTrackEnded = { latestOnTrackEnded() }
        audioPlayer.onNextRequested = { latestOnNext() }
        audioPlayer.onPrevRequested = { latestOnPrev() }
        audioPlayer.onPlaybackError = { message -> latestOnPlaybackError(message) }
        controller.onCellChanged = { key, idx ->
            val column = liveSceneColumns.firstOrNull { it.key == key }
            if (key != activeColumnKey && column != null) {
                switchToColumn(column)
            }
            selectedIdx = idx
            playSelectionThrottled()
            // 曲目解析推迟到停手后：拖动时每跨一格都解析一次会把网络与主线程都拖住。
            scheduleScrollSettleLoad()
        }
        controller.onCellTapped = { key, idx ->
            val column = liveSceneColumns.firstOrNull { it.key == key }
            if (column != null) {
                scrollSettleJob.value?.cancel()
                if (key != activeColumnKey) switchToColumn(column)
                selectedIdx = idx
                uiSounds.playSelection()
                loadAndPlayTrack(idx, autoPlay = true, overrideList = column.tracks)
            }
        }
        controller.onOverviewOpened = {
            archiveOverviewActive = true
        }
        controller.onOverviewHold = {
            mainHandler.post { openArchiveCollectionOverview() }
        }
        controller.onOverviewTappedSelected = {
            mainHandler.post {
                val confirmed = controller.confirmOverview()
                if (confirmed != null) {
                    if (collectionOverview != null) {
                        confirmCollectionOverview(confirmed.columnKey, confirmed.trackIndex)
                    } else if (archiveOverviewActive) {
                        confirmArchiveOverview(confirmed.columnKey, confirmed.trackIndex)
                    }
                }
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
        SongCacheEngine.rememberContext(context)
        refreshCachedSongs()
    }

    LaunchedEffect(settings.songCacheLimitMb) {
        SongCacheEngine.applyLimitMb(context, settings.songCacheLimitMb)
    }

    LaunchedEffect(showCachedPage, activeNavTab) {
        if (showCachedPage || activeNavTab == MainNavTab.SETTINGS) refreshCachedSongs()
    }

    // 启动时不续播：媒体服务里若还留着「界面关闭之前就在播」的播放，立即停掉（带淡出）。
    // 界面关闭后由通知栏新起的播放不动。
    LaunchedEffect(Unit) {
        // 「先建后拆」的启动顺序（任务被清掉后重建、系统替换界面）下，旧实例的 onDestroy
        // 发生在本次 onCreate 之后：销毁时刻要等它跑完才写进 uiDestroyedAtMs，所以先等一拍。
        delay(400L)
        val live = MainActivity.uiLiveInstances
        val configChange = MainActivity.uiDestroyWasConfigChange
        Log.i("RhineStartup", "effect live=$live configChange=$configChange destroyedAt=${MainActivity.uiDestroyedAtMs}")
        // 还有别的界面实例在跑（不是启动）；只是旋转 / 配置变更（不算退出界面）。
        if (live > 1 || configChange) return@LaunchedEffect
        if (RhineMediaService.pauseLegacyPlayback(MainActivity.uiDestroyedAtMs, MainActivity.uiCreatedAtMs)) {
            delay(260L)
            isPlaying = false
            controller.isPlaying = false
        }
    }

    LaunchedEffect(Unit) {
        val restored = sessionStore.load()
        if (restored != null && restored.tracks.isNotEmpty()) {
            val list = restored.tracks.map { it.toMusicTrack() }
            val idx = restored.index.coerceIn(0, list.lastIndex)
            openCustomColumn(list, "custom:session", "上次播放")
            val restoredColumnKey = if (hasCurrentPlaylistSlot) {
                activeArchiveKey = archiveSlotAfterPlaylistLoad()
                "tab:" + settings.platform.id + ":" + archiveSlotAfterPlaylistLoad()
            } else {
                "custom:session"
            }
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
            lyricMessage = if (currentLyricDoc.lines.isEmpty()) "暂无歌词 / 纯音乐" else null
            lyricOffsetMs = lyricOffsetStore.get(track.cacheKey)
            glViewRef?.renderer?.setActiveLabel(track.title, track.artist, "MUSIC", track.id)
            val restoredCoverId = controller.coverId(restoredColumnKey, idx)
            if (restoredCoverId >= 0) {
                glViewRef?.renderer?.setLabelForId(restoredCoverId, track.title, track.artist, "MUSIC", track.id)
            }
            detailSnapToken++
            scope.launch {
                val bmp = fetchTrackCoverBitmap(track) ?: return@launch
                if (currentTrackKey == track.cacheKey) {
                    currentCoverBmp = bmp
                    glViewRef?.renderer?.setCoverBitmap(bmp)
                    val cid = controller.coverId(activeColumnKey.ifBlank { restoredColumnKey }, idx)
                    if (cid >= 0) glViewRef?.renderer?.setCoverForId(cid, bmp)
                }
            }
            // 启动时不续播：这里只重建队列、选中项与封面/歌词，播放一律留给用户点播放键。
        }
        if (settings.checkUpdateOnStartup) {
            checkForUpdate(silent = true)
            checkForProjectUpdate(silent = true)
        }
    }

    LaunchedEffect(currentTrackKey, isPlaying) {
        saveSession()
    }

    LaunchedEffect(currentTrackKey, isPlaying) {
        if (!isPlaying || currentPlayingTrack == null) return@LaunchedEffect
        while (isPlaying && currentPlayingTrack != null) {
            delay(5000L)
            if (!isPlaying || currentPlayingTrack == null) break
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
            if (!PlaybackRetry.isActive()) playbackError = ""
        }
    }

    LaunchedEffect(columnSpecs, currentColumnKey, selectedIdx, coverGeneration, detailSnapToken) {
        activeColumnKey = currentColumnKey
        controller.syncColumns(columnSpecs, currentColumnKey)
        if (!controller.isUserScrolling && !controller.overviewActive) {
            controller.selectTrack(selectedIdx)
        }
        val activeNow = sceneColumns.firstOrNull { it.key == currentColumnKey }
        if (detailSnapToken != handledDetailSnapToken) {
            handledDetailSnapToken = detailSnapToken
            controller.snapCameraToSelection()
            if (activeNow != null && selectedIdx in activeNow.tracks.indices) {
                prefetchCoverForColumn(activeNow.key, selectedIdx, activeNow.tracks[selectedIdx])
            }
        }
        // Tier 1（零延迟）：当前栏精模窗口由中心向外立即投递，避免持续滑动时被 delay(120ms) 饿死。
        val active = sceneColumns.firstOrNull { it.key == currentColumnKey }
        if (active != null && active.tracks.isNotEmpty()) {
            for (delta in centerOutDeltas(OpticalSceneController.HERO_MIN, OpticalSceneController.HERO_MAX)) {
                val rawIdx = selectedIdx + delta
                if (!settings.archiveTrackLoop && rawIdx !in active.tracks.indices) continue
                val idx = ((rawIdx) % active.tracks.size + active.tracks.size) % active.tracks.size
                prefetchCoverForColumn(active.key, idx, active.tracks[idx])
            }
        }
        // Tier 2（滑停后）：扩大前后预取缓冲带与邻栏窗口，提前预热内存与 GPU 纹理。
        delay(90L)
        if (active != null && active.tracks.isNotEmpty()) {
            val lookMin = OpticalSceneController.HERO_MIN - 10
            val lookMax = OpticalSceneController.HERO_MAX + 14
            for (delta in centerOutDeltas(lookMin, lookMax)) {
                if (delta in OpticalSceneController.HERO_MIN..OpticalSceneController.HERO_MAX) continue
                val rawIdx = selectedIdx + delta
                if (!settings.archiveTrackLoop && rawIdx !in active.tracks.indices) continue
                val idx = ((rawIdx) % active.tracks.size + active.tracks.size) % active.tracks.size
                prefetchCoverForColumn(active.key, idx, active.tracks[idx])
            }
        }
        // 其它栏：扩大窗口预取，保证横向切换栏位时邻栏细节也已就绪
        for (other in sceneColumns) {
            if (other.key == currentColumnKey || other.tracks.isEmpty()) continue
            val focus = selectedIdx.coerceIn(0, other.tracks.lastIndex)
            for (delta in centerOutDeltas(-5, 10)) {
                val idx = ((focus + delta) % other.tracks.size + other.tracks.size) % other.tracks.size
                prefetchCoverForColumn(other.key, idx, other.tracks[idx])
            }
        }
    }

    LaunchedEffect(showInitOverlay) {
        if (showInitOverlay) {
            // 开屏时间轴由场景控制器持有；BootOverlay 读到对应时长后回调关闭浮层。
            controller.startBoot(settings.bootAnimationStyle)
            uiSounds.playStartupVoice()
        }
    }

    LaunchedEffect(activeNavTab) {
        if (activeNavTab == MainNavTab.SETTINGS) {
            refreshCacheSummary()
            audioCacheBytes = audioPlayer.audioCacheBytes()
        }
    }

    LaunchedEffect(isPlaying, isDetail, showLyricsPage, settings.showPerformanceHud) {
        val activity = context as? MainActivity
        while (true) {
            // 后台不再轮询渲染器与播放进度，省掉无意义的唤醒。
            if (activity?.isUiResumed != false) {
                val renderer = glViewRef?.renderer
                // 这五个只被性能 HUD 与设置页消费。fps 每次轮询都在变，无条件写会让
                // 整个界面每秒重组 4 次 —— 哪怕 HUD 关着、人只是在资料库听歌。
                if (settings.showPerformanceHud || activeNavTab == MainNavTab.SETTINGS) {
                    fps = renderer?.currentFps ?: 0
                    renderWidth = renderer?.lastRenderWidth ?: 0
                    renderHeight = renderer?.lastRenderHeight ?: 0
                    heroCdCount = renderer?.lastHeroCount ?: 1
                    rackCdCount = renderer?.lastRackCount ?: 0
                }
                // 底部迷你播放条也会显示播放进度，前台始终同步 positionMs（未变化时 Compose 不会重组）。
                positionMs = audioPlayer.currentPositionMs
                durationMs = audioPlayer.durationMs
                // GL 上下文重建后封面纹理全部失效：让预取 effect 重跑一遍。
                if (renderer?.consumeCoverTexturesLost() == true) coverGeneration++
            }
            delay(
                when {
                    showLyricsPage && isPlaying -> 50L
                    isPlaying || isDetail || showLyricsPage || settings.showPerformanceHud -> 250L
                    else -> 1000L
                },
            )
        }
    }

    LaunchedEffect(wideNow, activeNavTab) {
        if (archiveHeightAdjusting && (wideNow || activeNavTab != MainNavTab.ARCHIVE)) {
            archiveHeightAdjusting = false
        }
    }

    BackHandler(
        enabled = playlistNameEditor != null || collectionDetailTarget != null || showCachedPage || showLoginOverlay ||
            showPlatformPicker || showQueue || showComments || playlistPickerTrack != null || showPlaylistManager ||
            artistOverlay != null || albumOverlay != null || showInitOverlay || showLyricsPage ||
            (isDetail && detailSubPanel != DetailSubPanel.COVER) || isDetail || archiveHeightAdjusting ||
            archiveOverviewActive || collectionOverview != null || activeNavTab != MainNavTab.ARCHIVE,
    ) {
        when {
            // 启动动画重播层是最顶层的整屏浮层，先于其它状态处理。
            showInitOverlay -> {
                showInitOverlay = false
                controller.skipBoot()
            }
            playlistNameEditor != null -> playlistNameEditor = null
            playlistPickerTrack != null -> {
                playlistPickerTrack = null
                batchAddTracks = emptyList()
                uiSounds.playSurfaceClose()
            }
            collectionDetailTarget != null -> {
                collectionDetailRequestToken++
                collectionDetailTarget = null
                collectionDetailLoading = false
                uiSounds.playSurfaceClose()
            }
            collectionOverview != null -> {
                cancelCollectionOverview()
                uiSounds.playSurfaceClose()
            }
            archiveHeightAdjusting -> {
                archiveHeightAdjusting = false
                uiSounds.playSurfaceClose()
            }
            archiveOverviewActive -> {
                archiveOverviewActive = false
                controller.cancelOverview()
                uiSounds.playSurfaceClose()
            }
            showCachedPage -> {
                showCachedPage = false
                uiSounds.playSurfaceClose()
            }
            showLyricsPage -> showLyricsPage = false
            showLoginOverlay -> showLoginOverlay = false
            showPlatformPicker -> showPlatformPicker = false
            showComments -> {
                showComments = false
                uiSounds.playSurfaceClose()
            }
            showPlaylistManager -> {
                showPlaylistManager = false
                uiSounds.playSurfaceClose()
            }
            artistOverlay != null -> {
                artistRequestToken++
                artistOverlay = null
                artistLoading = false
                uiSounds.playSurfaceClose()
            }
            albumOverlay != null -> {
                albumOverlay = null
                uiSounds.playSurfaceClose()
            }
            showQueue -> showQueue = false
            isDetail && detailSubPanel != DetailSubPanel.COVER -> detailSubPanel = DetailSubPanel.COVER
            isDetail -> {
                isDetail = false
                controller.targetDetailMode = false
            }
            activeNavTab != MainNavTab.ARCHIVE -> activeNavTab = MainNavTab.ARCHIVE
        }
    }

    val selectedTrack = archiveTracks.getOrNull(selectedIdx)
    val detailTrack = if (detailTargetPlaying && currentPlayingTrack != null) {
        currentPlayingTrack
    } else {
        selectedTrack ?: currentPlayingTrack
    }
    val detailIsPlayingTrack = detailTrack != null && detailTrack.cacheKey == currentTrackKey
    // 详情曲目不在当前栏时给 -1，而不是借用 selectedIdx：
    // 借用会把序号指到另一首曲目上（从播放条打开跨栏曲目时就变成「歌和详情页不匹配」）。
    val detailIdx = detailTrack?.let { dt ->
        archiveTracks.indexOfFirst { it.cacheKey == dt.cacheKey }
    } ?: -1

    // 详情模式 HUD 过渡直接跟随 3D 控制器的 detail 视觉进度：资料库层随选中 CD 盒抬起淡出、
    // 停下后淡入；退出时随 CD 盒收起同步恢复，避免 HUD 与 3D 盒子的节奏脱节。
    var detailUiProgress by remember { mutableFloatStateOf(0f) }
    val latestCanDetailSwipeUp by rememberUpdatedState(
        isDetail && !showLyricsPage && detailSubPanel == DetailSubPanel.COVER && detailIsPlayingTrack,
    )
    DisposableEffect(controller) {
        controller.onDetailSwipeUp = {
            mainHandler.post {
                if (latestCanDetailSwipeUp) showLyricsPage = true
            }
        }
        onDispose {
            controller.onDetailSwipeUp = null
        }
    }
    LaunchedEffect(isDetail, showLyricsPage) {
        if (showLyricsPage) {
            // 歌词页覆盖在详情之上：过渡直接收尾（宽屏歌词需要资料库 chrome 显示）。
            detailUiProgress = 0f
            return@LaunchedEffect
        }
        if (isDetail) {
            while (true) {
                val progress = controller.detailVisualProgress
                detailUiProgress = progress
                if (progress >= 0.999f) {
                    detailUiProgress = 1f
                    break
                }
                withFrameNanos { }
            }
        } else {
            while (true) {
                val progress = controller.detailVisualProgress
                detailUiProgress = progress
                if (progress <= 0.001f) {
                    detailUiProgress = 0f
                    break
                }
                withFrameNanos { }
            }
        }
    }

    LaunchedEffect(isDetail, showLyricsPage) {
        if (collectionOverview != null && (isDetail || showLyricsPage)) {
            collectionOverview = null
            controller.cancelOverview()
        }
    }

    LaunchedEffect(isDetail, showLyricsPage, activeNavTab) {
        if (archiveOverviewActive && (isDetail || showLyricsPage || activeNavTab != MainNavTab.ARCHIVE)) {
            archiveOverviewActive = false
            controller.cancelOverview()
        }
    }

    // 详情页与歌词页按 Qt 安卓端做全屏沉浸：详情完全显现后再隐藏系统栏（避免淡出中的资料库
    // 顶栏因 insets 突变上跳），退出时立即恢复系统栏（此时资料库层尚透明，不会看到布局跳变）。
    val immersivePage = showLyricsPage || wideNow || (isDetail && detailUiProgress > 0.98f)
    LaunchedEffect(showLyricsPage, wideNow) {
        // 横屏歌词页同样贴底显示通栏播放条：关掉 3D 底部的亚克力模糊带。
        if (wideNow && showLyricsPage) controller.panelTopRatio = 1.2f
    }

    LaunchedEffect(immersivePage) {
        val window = (view.context as? Activity)?.window ?: return@LaunchedEffect
        val insetsController = WindowCompat.getInsetsController(window, view)
        if (immersivePage) {
            insetsController.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insetsController.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            insetsController.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
            insetsController.show(WindowInsetsCompat.Type.systemBars())
            ViewCompat.requestApplyInsets(view)
        }
    }

    // 「歌曲操作」面板的百科正文：网易云歌曲百科接口在 weapi / eapi 两侧都探测为 404，
    // 这里与 Qt 取不到百科时一致，直接给占位文案；本地曲目给文件路径。
    val detailBody = remember(detailTrack?.cacheKey) {
        val track = detailTrack
        when {
            track == null -> ""
            track.platform == MusicPlatform.LOCAL -> track.directAudioUrl.ifBlank { "暂无歌曲百科" }
            else -> "暂无歌曲百科"
        }
    }

    val detailCanCache = detailTrack?.let { cacheableTrack(it) } == true
    val detailCacheEntry = detailTrack?.let { track ->
        cachedSongs.firstOrNull { it.cacheKey == songCacheKeyFor(track) }
    }
    val detailCacheBusy = detailTrack?.let { cacheTasks.containsKey(it.cacheKey) } == true

    // 「已缓存」列表页：进行中 / 失败的任务排前面，已完成的按清单顺序。
    val cachedRows = remember(cachedSongs, cacheTasks, settings.soundQuality) {
        buildList {
            cacheTasks.values.forEach { task ->
                add(
                    CachedSongRow(
                        trackKey = task.track.cacheKey,
                        cacheKey = songCacheKeyFor(task.track),
                        title = task.track.title,
                        artist = task.track.artist,
                        meta = when {
                            task.failed -> task.message
                            task.progress >= 0f -> "下载中 · %d%%".format((task.progress * 100f).toInt())
                            else -> "下载中"
                        },
                        progress = if (task.failed) null else task.progress,
                        failed = task.failed,
                    ),
                )
            }
            cachedSongs.forEach { song ->
                if (cacheTasks.containsKey(song.trackKey)) return@forEach
                add(
                    CachedSongRow(
                        trackKey = song.trackKey,
                        cacheKey = song.cacheKey,
                        title = song.title,
                        artist = song.artist,
                        meta = listOf(song.qualityTag, "%.1f MiB".format(song.sizeBytes / 1_048_576.0))
                            .filter { it.isNotBlank() }
                            .joinToString(" · "),
                    ),
                )
            }
        }
    }

    val sceneOccluded = isArchiveSceneOccluded(
        wideNow = wideNow,
        isGlassTheme = settings.archiveTheme == ArchiveTheme.GLASS,
        activeNavTab = activeNavTab,
        showInitOverlay = showInitOverlay,
        showQueue = showQueue,
        showLyricsPage = showLyricsPage,
        showCachedPage = showCachedPage,
        showComments = showComments,
        showPlaylistManager = showPlaylistManager,
        hasPlaylistPicker = playlistPickerTrack != null,
        hasArtistOverlay = artistOverlay != null,
        hasAlbumOverlay = albumOverlay != null || collectionDetailTarget != null || playlistNameEditor != null,
        showPlatformPicker = showPlatformPicker,
        showLoginOverlay = showLoginOverlay,
        collectionOverviewActive = collectionOverview != null,
        detailUiProgress = detailUiProgress,
        isDetail = isDetail,
    )
    LaunchedEffect(sceneOccluded) {
        if (sceneOccluded) fps = 0
    }

    /** 歌词页单独成一个 composable：RhineDatabaseApp 的字节码已逼近 JVM 单方法上限。 */
    @Composable
    fun LyricsSection() {
    if (showLyricsPage) {
        LyricsPageHost(
            colors = colors, fonts = fonts, currentPlayingTrack = currentPlayingTrack, detailTrack = detailTrack, currentCoverBmp = currentCoverBmp,
            currentTrackTitle = currentTrackTitle,
            displayLyrics = displayLyrics, lyricDocKey = currentLyricDoc, settings = settings, positionMs = positionMs, durationMs = durationMs, isPlaying = isPlaying,
            playbackLoading = playbackLoading, neteaseLikedKeys = neteaseLikedKeys, supportsLibraryActions = supportsLibraryActions,
            currentQualityTag = currentQualityTag, playbackMode = settings.playbackMode, lyricMessage = lyricMessage, lyricOffsetMs = lyricOffsetMs,
            audioPlayer = audioPlayer, detailIdx = detailIdx, uiSounds = uiSounds, onLoadAndPlayTrack = { idx, autoPlay -> loadAndPlayTrack(idx, autoPlay) },
            onStepPlayback = { delta -> stepPlayback(delta) }, onPositionMs = { value -> positionMs = value }, onToggleLikeTrack = { track -> toggleLike(track) }, likeFailEvents = likeFailEvents,
            onPlaybackMode = { value -> updateSettings { it.copy(playbackMode = value) } }, onShowQueue = { alignArchiveToPlaying(); showQueue = true }, onAdjustLyricOffset = { delta -> adjustLyricOffset(delta) },
            onRefetchLyrics = { refetchLyrics() }, onShowLyricsPage = { value -> showLyricsPage = value },
            wideDrawChrome = false,
        )
    }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper),
    ) {
        val wideStage = if (wideNow) {
            val unitDp = maxHeight.value / 1080f
            if (unitDp > 0f) WideStage(unitDp, maxWidth.value / unitDp) else null
        } else {
            null
        }
        // 详情模式过渡：跟随 3D 控制器的 detail 进度（淡入 + 轻微滑入，退出随 CD 盒收回淡出）。
        val detailSlideX = with(LocalDensity.current) { 34.dp.toPx() }
        val detailSlideY = with(LocalDensity.current) { 24.dp.toPx() }
        val glassPanelHost = remember(glViewRef, colors.isGlass, sceneOccluded) {
            val view = glViewRef
            if (colors.isGlass && !sceneOccluded && view != null) {
                object : GlassPanelHost {
                    override fun update(
                        id: String,
                        left: Float,
                        top: Float,
                        right: Float,
                        bottom: Float,
                        cornerRadiusUvY: Float,
                        accent: Float,
                        alpha: Float,
                    ) {
                        view.renderer.updateGlassPanel(id, left, top, right, bottom, cornerRadiusUvY, accent, alpha)
                    }

                    override fun remove(id: String) {
                        view.renderer.removeGlassPanel(id)
                    }

                    override fun updateDockMetaball(
                        pillLeft: Float,
                        pillTop: Float,
                        pillRight: Float,
                        pillBottom: Float,
                        circleCx: Float,
                        circleCy: Float,
                        circleRadiusUvY: Float,
                        mergeKUvY: Float,
                    ) {
                        view.renderer.updateGlassDockMetaball(
                            pillLeft, pillTop, pillRight, pillBottom,
                            circleCx, circleCy, circleRadiusUvY, mergeKUvY,
                        )
                    }

                    override fun clearDockMetaball() {
                        view.renderer.clearGlassDockMetaball()
                    }
                }
            } else {
                null
            }
        }
        val glass2dBackdrop = rememberGraphicsLayer()
        val floatingGlassDock = colors.isGlass && !wideNow
        val active2dBackdrop = if (floatingGlassDock && activeNavTab != MainNavTab.ARCHIVE) glass2dBackdrop else null
        LaunchedEffect(glassPanelHost, glViewRef) {
            if (glassPanelHost == null) glViewRef?.renderer?.clearGlassPanels()
        }
        CompositionLocalProvider(
            LocalWideStage provides wideStage,
            LocalGlassPanelHost provides glassPanelHost,
            LocalGlass2dBackdrop provides active2dBackdrop,
            LocalGlassBottomInset provides if (floatingGlassDock) 152.dp else 0.dp,
        ) {
        AndroidView(
            factory = { ctx ->
                OpticalArchiveGlView(ctx, controller).also {
                    it.sceneOccluded = sceneOccluded
                    glViewRef = it
                    (ctx as? MainActivity)?.attachArchiveGlView(it)
                }
            },
            update = { view ->
                view.sceneOccluded = sceneOccluded
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (!showLyricsPage && detailUiProgress > 0.001f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(1f)
                    .graphicsLayer {
                        alpha = detailUiProgress.coerceIn(0f, 1f)
                        if (wideNow) {
                            translationX = (1f - detailUiProgress) * detailSlideX
                        } else {
                            translationY = (1f - detailUiProgress) * detailSlideY
                        }
                    },
            ) {
                DetailHudHost(
                    colors = colors, fonts = fonts, detailTrack = detailTrack, detailIdx = detailIdx, archiveTracks = archiveTracks, currentAlbumName = currentAlbumName,
                    currentTrackTitle = currentTrackTitle,
                    detailIsPlayingTrack = detailIsPlayingTrack, currentQualityTag = currentQualityTag, isPlaying = isPlaying, playbackLoading = playbackLoading,
                    positionMs = positionMs, durationMs = durationMs, playbackMode = settings.playbackMode, neteaseLikedKeys = neteaseLikedKeys,
                    volume = volume,
                    onVolumeChange = { next -> setVolume(next) },
                    supportsLibraryActions = supportsLibraryActions, supportsComments = supportsComments, detailBody = detailBody, settings = settings,
                    controller = controller, audioPlayer = audioPlayer, uiSounds = uiSounds, onLoadAndPlayTrack = { idx, autoPlay -> loadAndPlayTrack(idx, autoPlay) },
                    onLoadAndPlayTrackIn = { idx, autoPlay, list -> loadAndPlayTrack(idx, autoPlay, overrideList = list) },
                    onStepPlayback = { delta -> stepPlayback(delta) }, onToggleLikeTrack = { track -> toggleLike(track) }, likeFailEvents = likeFailEvents,
                    onRefreshUserPlaylists = { refreshUserPlaylists() }, onEnqueueTrack = { track, playNext -> enqueueTrack(track, playNext) },
                    onOpenArtistForTrack = { track -> openArtistForTrack(track) }, onOpenCommentsTrack = { track -> openComments(track) },
                    onIsDetail = { value -> isDetail = value }, onPlaybackMode = { value -> updateSettings { it.copy(playbackMode = value) } }, onPositionMs = { value -> positionMs = value },
                    onShowQueue = { alignArchiveToPlaying(); showQueue = true }, onShowLyricsPage = { showLyricsPage = true }, onPlaylistPickerTrack = { track -> playlistPickerTrack = track },
                    canCache = detailCanCache, isCached = detailCacheEntry != null, cacheBusy = detailCacheBusy,
                    onToggleCache = { toggleDetailCache(detailTrack, detailCacheEntry) },
                    onRemoveFromPlaylist = { track -> removeTrackFromCurrentPlaylist(track) },
                    playlistFailEvents = playlistFailEvents,
                    subPanel = detailSubPanel,
                    onSubPanelChange = { next ->
                        detailSubPanel = next
                        if (next == DetailSubPanel.COMMENTS && detailTrack != null &&
                            (commentsTrack?.cacheKey != detailTrack.cacheKey || (comments.isEmpty() && !commentsLoading))
                        ) {
                            commentsTrack = detailTrack
                            comments = emptyList()
                            commentReplies = emptyMap()
                            commentsPage = 1
                            commentsHasMore = false
                            commentsHot = true
                            loadComments(page = 1)
                        }
                    },
                    onMoveQueueTrack = { from, to -> moveQueueItem(from, to) },
                    onRemoveQueueTrack = { idx -> removeFromQueue(idx) },
                    comments = comments,
                    commentsLoading = commentsLoading,
                    commentsHotSort = commentsHot,
                    commentsHasMore = commentsHasMore,
                    commentReplies = commentReplies,
                    onToggleCommentSort = {
                        commentsHot = !commentsHot
                        comments = emptyList()
                        loadComments(1)
                    },
                    onLoadMoreComments = { loadComments(commentsPage + 1) },
                    onLoadCommentReplies = if (detailTrack?.platform == MusicPlatform.KUGOU) { id -> loadCommentReplies(id) } else null,
                )
            }
        }

        if (collectionOverview != null || (archiveOverviewActive && wideStage == null)) {
            val overview = collectionOverview
            if (wideStage != null) {
                WideOverviewHud(
                    colors = colors,
                    fonts = fonts,
                    stage = wideStage,
                    controller = controller,
                    onCancel = { cancelCollectionOverview() },
                    onConfirm = { key, idx -> confirmCollectionOverview(key, idx) },
                )
            } else {
                // 竖屏俯瞰：专注全屏选单页，移除底部叠压的播放条/导航，释放空间给 3D 机架与防碰撞标签。
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val unitDp = if (maxHeight.value > 0f) maxHeight.value / 1080f else 0f
                    val portraitStage = if (unitDp > 0f) WideStage(unitDp, maxWidth.value / unitDp) else null
                    if (portraitStage != null) {
                        WideOverviewHud(
                            colors = colors,
                            fonts = fonts,
                            stage = portraitStage,
                            controller = controller,
                            onCancel = {
                                if (overview != null) {
                                    cancelCollectionOverview()
                                } else {
                                    archiveOverviewActive = false
                                    controller.cancelOverview()
                                    uiSounds.playSurfaceClose()
                                }
                            },
                            onConfirm = { key, idx ->
                                if (overview != null) {
                                    confirmCollectionOverview(key, idx)
                                } else {
                                    confirmArchiveOverview(key, idx)
                                }
                            },
                            portrait = true,
                        )
                    }
                }
            }
        }

        if (collectionOverview == null && !(archiveOverviewActive && wideStage == null) && !(showLyricsPage && !wideNow) && detailUiProgress < 0.999f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = (1f - detailUiProgress).coerceIn(0f, 1f) },
            ) {
                FloatingGlassDockLayout(
                    floating = floatingGlassDock,
                    record2d = active2dBackdrop != null,
                    backdrop = glass2dBackdrop,
                    showBottomBar = !wideNow,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (colors.isGlass && !wideNow && activeNavTab != MainNavTab.ARCHIVE) {
                                Modifier.glassBackdrop(colors)
                            } else {
                                Modifier
                            },
                        ),
                    content = {
                    AnimatedContent(
                        targetState = activeNavTab,
                        transitionSpec = {
                            val dir = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                            val ms = if (settings.motionMode == MotionMode.REDUCED) 0 else (240f / settings.animationSpeed.coerceIn(0.25f, 4f)).roundToInt().coerceIn(40, 960)
                            (slideInHorizontally(tween(ms)) { it / 7 * dir } + fadeIn(tween(ms))) togetherWith
                                (slideOutHorizontally(tween(ms)) { -it / 7 * dir } + fadeOut(tween(ms)))
                        },
                        label = "navTab",
                    ) { tab ->
                        when (tab) {
                            MainNavTab.ARCHIVE -> {
                                ArchiveTabHost(
                                    colors = colors, fonts = fonts, visibleArchiveTabs = visibleArchiveTabs, activeArchiveTab = activeArchiveTab, archiveTracks = archiveTracks,
                                    selectedIdx = selectedIdx, trackListState = trackListState, settings = settings, controller = controller, currentTrackKey = currentTrackKey,
                                    onSelectTab = { tab -> selectArchiveTab(tab) }, onSelectedIdx = { idx -> selectedIdx = idx },
                                    onDetailTargetPlaying = { value -> detailTargetPlaying = value }, onIsDetail = { value -> isDetail = value },
                                    onLoadAndPlayTrack = { idx, autoPlay -> loadAndPlayTrack(idx, autoPlay) },
                                    onCacheAll = { cacheTracks(archiveTracks) },
                                    wideStage = wideStage,
                                    wideChromeOnly = showLyricsPage,
                                    onActiveNavTab = { tab -> activeNavTab = tab },
                                    overviewActive = archiveOverviewActive,
                                    onOpenOverview = { openArchiveCollectionOverview() },
                                    onOverviewCancel = {
                                        archiveOverviewActive = false
                                        controller.cancelOverview()
                                        uiSounds.playSurfaceClose()
                                    },
                                    onOverviewConfirm = { columnKey, trackIndex ->
                                        confirmArchiveOverview(columnKey, trackIndex)
                                    },
                                    archiveTrackListHeightDp = if (archiveHeightAdjusting) archiveHeightDraftDp else settings.archiveTrackListHeightDp,
                                    isAdjustingArchiveHeight = archiveHeightAdjusting,
                                    onPreviewArchiveHeight = { dp -> archiveHeightDraftDp = dp },
                                    onConfirmArchiveHeight = { confirmedDp ->
                                        updateSettings { it.copy(archiveTrackListHeightDp = confirmedDp) }
                                        archiveHeightAdjusting = false
                                        uiSounds.playSurfaceClose()
                                    },
                                    onCancelArchiveHeight = {
                                        archiveHeightAdjusting = false
                                        uiSounds.playSurfaceClose()
                                    },
                                    onResetArchiveHeight = {
                                        archiveHeightDraftDp = RhineAppSettings.DEFAULT_ARCHIVE_TRACK_LIST_HEIGHT_DP
                                    },
                                )
                            }

                            MainNavTab.MINE -> {
                                val platformLikedCount = platformLikedCountFor(
                                    platform = settings.platform,
                                    isLoggedIn = isPlatformLoggedIn,
                                    likedKeys = likedKeys,
                                    platformLikedTracksCount = when (settings.platform) {
                                        MusicPlatform.NETEASE -> neteaseLikedTracks.size
                                        MusicPlatform.QQ -> qqLikedTracks.size
                                        MusicPlatform.KUGOU -> kugouLikedTracks.size
                                        MusicPlatform.BODIAN -> bodianLikedTracks.size
                                        else -> 0
                                    },
                                )
                                MineScreen(
                                    colors = colors,
                                    fonts = fonts,
                                    platform = settings.platform,
                                    isLoggedIn = isPlatformLoggedIn,
                                    likedCount = platformLikedCount,
                                    cachedCount = cachedSongs.size,
                                    playlists = myPlaylists,
                                    albums = mineAlbums,
                                    hiddenKeys = settings.hiddenArchiveCollections,
                                    canCreatePlaylist = settings.platform == MusicPlatform.NETEASE || settings.platform == MusicPlatform.KUGOU,
                                    scrollMemoryKeyPrefix = ScrollMemoryStore.key(settings.platform.id, accountKey, "mine"),
                                    onOpenLogin = { showLoginOverlay = true },
                                    onOpenLikedInArchive = {
                                        activeArchiveKey = ArchiveSlotKey.LIKED
                                        activeNavTab = MainNavTab.ARCHIVE
                                    },
                                    onOpenCachedSongs = { showCachedPage = true },
                                    onCreatePlaylist = {
                                        playlistNameEditor = Triple(PlaylistNameEditMode.CREATE, null, "")
                                    },
                                    onOpenPlaylistDetail = { pl ->
                                        val writable = (settings.platform == MusicPlatform.NETEASE || settings.platform == MusicPlatform.KUGOU) && pl.accountPlaylist
                                        openCollectionDetail(CollectionDetailTarget.Playlist(pl, writable))
                                    },
                                    onOpenAlbumDetail = { al ->
                                        openCollectionDetail(CollectionDetailTarget.Album(al))
                                    },
                                    onOpenPlaylistInArchive = { pl -> openPlaylist(pl) },
                                    onOpenAlbumInArchive = { al ->
                                        scope.launch {
                                            val fetched = runCatching {
                                                fetchAlbumTracksOf(al, neteaseClient, qqClient, kugouClient, bodianClient, sirenClient)
                                            }.getOrDefault(emptyList())
                                            if (fetched.isNotEmpty()) {
                                                openCustomColumn(fetched, "custom:${al.platform.id}:album:${al.id}", al.title, false)
                                                activeArchiveKey = archiveSlotAfterPlaylistLoad()
                                                selectedIdx = 0
                                                controller.selectTrack(0)
                                                loadAndPlayTrack(0, autoPlay = true, overrideList = fetched)
                                                openDetailForPlayback(targetPlaying = true)
                                            }
                                        }
                                    },
                                    onToggleHidden = { key ->
                                        updateSettings { prev ->
                                            val next = if (prev.hiddenArchiveCollections.contains(key)) {
                                                prev.hiddenArchiveCollections - key
                                            } else {
                                                prev.hiddenArchiveCollections + key
                                            }
                                            prev.copy(hiddenArchiveCollections = next)
                                        }
                                    },
                                    wideModal = wideStage?.let { st ->
                                        WideModalInfo(st, "RHINE LAB / MUSIC DATABASE / MY LIBRARY", "我的", "MY LIBRARY / ${settings.platform.displayName}") {
                                            activeNavTab = MainNavTab.ARCHIVE
                                        }
                                    },
                                )
                            }

                            MainNavTab.DISCOVER -> {
                                DiscoverTabHost(
                                    colors = colors, fonts = fonts, settings = settings, discoverPlaylists = discoverPlaylists, currentFallbackTracks = currentFallbackTracks,
                                    playHistory = playHistory, scope = scope, neteaseClient = neteaseClient, qqClient = qqClient, kugouClient = kugouClient, bodianClient = bodianClient, sirenClient = sirenClient,
                                    activeArchiveKey = activeArchiveKey, controller = controller, coverHttp = coverHttp,
                                    onActiveArchiveKey = { key -> activeArchiveKey = key }, onSelectedIdx = { idx -> selectedIdx = idx }, onActiveNavTab = { tab -> activeNavTab = tab },
                                    onCloseCustomColumn = { closeCustomColumn() }, onOpenCustomColumn = { tracks, key, title, account -> openCustomColumn(tracks, key, title, account) },
                                    onLoadAndPlayTrackIn = { idx, autoPlay, list -> loadAndPlayTrack(idx, autoPlay, overrideList = list) },
                                    onPlayFromList = { track, list -> playFromList(track, list) },
                                    onOpenDetailForPlayback = { openDetailForPlayback(targetPlaying = true) },
                                    initialTab = discoverStartTab,
                                    onConsumeInitialTab = { discoverStartTab = null },
                                    onCollectionOverview = { entries, tab -> openCollectionOverview(entries, tab) },
                                    wideModal = wideStage?.let { st ->
                                        WideModalInfo(st, "RHINE LAB / MUSIC DATABASE / MUSIC DIRECTORY", "发现音乐", "DISCOVER / 音乐档案与榜单") {
                                            activeNavTab = MainNavTab.ARCHIVE
                                        }
                                    },
                                )
                            }

                            MainNavTab.SEARCH -> {
                                SearchTabHost(
                                    colors = colors, fonts = fonts, settings = settings, searchQuery = searchQuery, searchType = searchType, searchResult = searchResult,
                                    isSearchingOnline = isSearchingOnline, searchHistory = searchHistory, historyStore = historyStore, currentFallbackTracks = currentFallbackTracks,
                                    neteaseLikedKeys = neteaseLikedKeys, supportsLibraryActions = supportsLibraryActions, supportsComments = supportsComments,
                                    onQueryChange = { query -> searchQuery = query }, onSelectType = { type -> searchType = type }, onApplyHistory = { query -> searchQuery = query },
                                    onSearchHistory = { list -> searchHistory = list }, onRunSearchPage = { keyword, type, page -> runSearch(keyword, type, page) },
                                    onPlayFromList = { track, list -> playFromList(track, list) }, onAlbumOpened = { album -> openAlbum(album) },
                                    onPlaylistOpened = { pl ->
                                        val writable = (settings.platform == MusicPlatform.NETEASE || settings.platform == MusicPlatform.KUGOU) && pl.accountPlaylist
                                        openCollectionDetail(CollectionDetailTarget.Playlist(pl, writable))
                                    }, onArtistOpened = { artist -> openArtist(artist) }, onLikeToggled = { track -> toggleLike(track) },
                                    browseCharts = searchBrowseCharts,
                                    browseCategories = searchBrowseCategories,
                                    activeBrowseCategory = searchActiveCategory,
                                    browseCategoryPlaylists = searchCategoryPlaylists,
                                    browseCategoryPodcasts = searchCategoryPodcasts,
                                    browseLoading = searchBrowseLoading,
                                    onSelectBrowseCategory = { cat ->
                                        searchActiveCategory = cat
                                        if (cat == null) {
                                            searchCategoryPlaylists = emptyList()
                                            searchCategoryPodcasts = emptyList()
                                        } else {
                                            searchBrowseLoading = true
                                            scope.launch {
                                                val plRes = runCatching {
                                                    when (settings.platform) {
                                                        MusicPlatform.NETEASE -> neteaseClient.fetchCategoryPlaylists(cat.name.substringBefore(" /"), 1, 20)
                                                        MusicPlatform.QQ -> {
                                                            val label = cat.name.substringBefore(" /").trim()
                                                            val cats = runCatching { qqClient.fetchPlaylistCategories() }.getOrDefault(emptyList())
                                                            val matchedId = cats.firstOrNull {
                                                                it.second == label || it.second.contains(label) || label.contains(it.second)
                                                            }?.first
                                                            if (matchedId != null) {
                                                                qqClient.fetchCategoryPlaylists(matchedId, 1, 30)
                                                            } else {
                                                                qqClient.fetchRecommendedPlaylists(30)
                                                            }
                                                        }
                                                        MusicPlatform.KUGOU -> kugouClient.fetchCategoryPlaylists("0", 1)
                                                        MusicPlatform.BODIAN -> {
                                                            val label = cat.name.substringBefore(" /").trim()
                                                            val cats = runCatching { bodianClient.fetchPlaylistCategories() }.getOrDefault(emptyList())
                                                            val matchedId = cats.firstOrNull {
                                                                it.second == label || it.second.contains(label) || label.contains(it.second)
                                                            }?.first
                                                            if (matchedId != null) {
                                                                bodianClient.fetchCategoryPlaylists(matchedId, 1, 30)
                                                            } else {
                                                                bodianClient.fetchRecommendedPlaylists()
                                                            }
                                                        }
                                                        else -> discoverPlaylists.take(12)
                                                    }
                                                }.getOrDefault(emptyList())
                                                val entries = plRes.toDiscoverEntries()
                                                if (cat.isPodcast) {
                                                    searchCategoryPodcasts = entries
                                                    searchCategoryPlaylists = emptyList()
                                                } else {
                                                    searchCategoryPlaylists = entries
                                                    searchCategoryPodcasts = emptyList()
                                                }
                                                searchBrowseLoading = false
                                            }
                                        }
                                    },
                                    scrollMemoryKey = ScrollMemoryStore.key(settings.platform.id, accountKey, "search"),
                                    onPlaylistPickerTrack = { track -> playlistPickerTrack = track }, onRefreshUserPlaylists = { refreshUserPlaylists() },
                                    onCommentsOpened = { track -> openComments(track) },
                                    suggest = if (settings.platform == MusicPlatform.KUGOU) { k -> kugouClient.fetchSearchSuggestions(k) } else null,
                                    cachedKeys = cachedTrackKeys,
                                    onCacheTrack = { track ->
                                        val entry = cachedSongs.firstOrNull { it.trackKey == track.cacheKey }
                                        if (entry != null) removeCached(entry.cacheKey) else cacheTracks(listOf(track))
                                    },
                                    wideModal = wideStage?.let { st ->
                                        WideModalInfo(st, "RHINE LAB / MUSIC DATABASE / MUSIC DIRECTORY", "音乐检索", "SEARCH / ${settings.platform.displayName}") {
                                            activeNavTab = MainNavTab.ARCHIVE
                                        }
                                    },
                                )
                            }

                            MainNavTab.SETTINGS -> {
                                SettingsTabHost(
                                    colors = colors, fonts = fonts, settings = settings, context = context, activeAccountLabel = activeAccountLabel,
                                    isPlatformLoggedIn = isPlatformLoggedIn, fps = fps, renderWidth = renderWidth, renderHeight = renderHeight, heroCdCount = heroCdCount,
                                    cacheSummaryText = cacheSummaryText, audioCacheBytes = audioCacheBytes, updateStatus = updateStatus, searchHistory = searchHistory,
                                    songCacheSummaryText = "已缓存 %d 首 · %.1f MiB / 上限 %d MiB".format(cachedSongs.size, songCacheBytes / 1_048_576.0, settings.songCacheLimitMb),
                                    playHistory = playHistory, myPlaylists = myPlaylists, neteaseLikedIds = neteaseLikedIds, neteaseLikedTracks = neteaseLikedTracks,
                                    onlineSearchResults = onlineSearchResults, archiveTracks = archiveTracks, settingsBanner = settingsBanner, eapiOk = eapiOk, scope = scope, controller = controller,
                                    audioPlayer = audioPlayer, historyStore = historyStore, coverCache = coverCache, uiSounds = uiSounds, glViewRef = glViewRef,
                                    neteaseClient = neteaseClient, qqClient = qqClient, kugouClient = kugouClient, bodianClient = bodianClient, systemDark = systemDark,
                                    onSettingsBanner = { text -> settingsBanner = text }, onShowPlatformPicker = { showPlatformPicker = true },
                                    onShowLoginOverlay = { showLoginOverlay = true }, onShowPlaylistManager = { showPlaylistManager = true },
                                    onShowInitOverlay = { showInitOverlay = true },
                                    onShowSupportAuthorDialog = { showSupportAuthorDialog = true },
                                    onActiveNavTab = { tab -> activeNavTab = tab }, onSearchHistory = { list -> searchHistory = list },
                                    onPlayHistory = { list -> playHistory = list }, onAudioCacheBytes = { bytes -> audioCacheBytes = bytes },
                                    onOnlineSearchResults = { list -> onlineSearchResults = list }, onNeteaseLikedIds = { ids ->
                                        neteaseLikedIds = ids
                                        likedKeys = likedStore.mergePlatform(MusicPlatform.NETEASE.id, ids)
                                    },
                                    onNeteaseLikedTracks = { list -> neteaseLikedTracks = list }, onNeteaseUserPlaylists = { list -> myPlaylists = list },
                                    onLogoutPlatform = { logoutCurrentPlatform() },
                                    onUpdateSettings = { transform -> updateSettings(transform) }, onLoadPlatformData = { platform -> loadPlatformData(platform) },
                                    onStartQrFlow = { platform -> startQrFlow(platform) }, onStepVolumeAction = { delta -> stepVolume(delta) },
                                    onCheckUpdate = { silent -> checkForUpdate(silent) }, onRefreshCacheSummary = { refreshCacheSummary() },
                                    onCheckProjectUpdate = { silent -> checkForProjectUpdate(silent) }, projectUpdateStatusText = projectUpdateStatus,
                                    projectUpdateState = projectUpdateState,
                                    onDownloadProjectUpdate = { force -> startProjectUpdateDownload(force) },
                                    onCancelProjectUpdateDownload = { cancelProjectUpdateDownload() },
                                    onInstallProjectUpdate = { installDownloadedUpdate() },
                                    onRefreshUserPlaylists = { refreshUserPlaylists() },
                                    onSelectSongCacheLimit = { next ->
                                        updateSettings { it.copy(songCacheLimitMb = next) }
                                        settingsBanner = "手动缓存上限 $next MiB"
                                    },
                                    onOpenCachedSongs = { showCachedPage = true },
                                    onImportLocalAudio = {
                                        if (!localImporting) {
                                            localImportLauncher.launch(arrayOf("audio/*", "application/octet-stream", "application/x-flac"))
                                        }
                                    },
                                    onClearSongCache = { clearAllCached() },
                                    onStartArchiveHeightAdjust = {
                                        if (wideNow) {
                                            settingsBanner = "播放队列高度调节仅在竖屏资料库生效，请切换竖屏后调节"
                                        } else {
                                            archiveHeightDraftDp = settings.archiveTrackListHeightDp
                                            archiveHeightAdjusting = true
                                            isDetail = false
                                            controller.targetDetailMode = false
                                            archiveOverviewActive = false
                                            activeNavTab = MainNavTab.ARCHIVE
                                            uiSounds.playSurfaceOpen()
                                        }
                                    },
                                    // 这些浮层都在根层渲染、由本文件的 BackHandler 关闭；
                                    // 开着时必须先关浮层，而不是把被盖住的二级设置页退掉。
                                    thirdLevelOpen = showCachedPage || showPlaylistManager || showPlatformPicker ||
                                        showLoginOverlay || showInitOverlay || collectionDetailTarget != null || playlistNameEditor != null,
                                    wideModal = wideStage?.let { st ->
                                        WideModalInfo(st, "RHINE LAB / MUSIC DATABASE / SYSTEM PREFERENCES", "系统设置", "SYSTEM PREFERENCES / 面板与音频") {
                                            activeNavTab = MainNavTab.ARCHIVE
                                        }
                                    },
                                )
                            }
                        }
                    }
                    },
                    bottomBar = {
                        BottomPlayerHost(
                            colors = colors, fonts = fonts, currentTrackTitle = currentTrackTitle, currentTrackSubtitle = currentTrackSubtitle, currentCoverBmp = currentCoverBmp,
                            isPlaying = isPlaying, activeNavTab = activeNavTab,
                            selectedIdx = selectedIdx, controller = controller, audioPlayer = audioPlayer, positionMs = positionMs, durationMs = durationMs,
                            onDetailTargetPlaying = { value -> detailTargetPlaying = value }, onAlignArchiveToPlaying = { alignArchiveToPlaying() }, onIsDetail = { value -> isDetail = value }, onShowQueue = { alignArchiveToPlaying(); showQueue = true },
                            onBeforeOpenDetail = {
                                if (activeNavTab != MainNavTab.ARCHIVE) {
                                    detailSnapToken++
                                    activeNavTab = MainNavTab.ARCHIVE
                                }
                            },
                            onActiveNavTab = { tab -> activeNavTab = tab }, onLoadAndPlayTrack = { idx, autoPlay -> loadAndPlayTrack(idx, autoPlay) },
                            onStepPlayback = { delta -> stepPlayback(delta) },
                        )
                    },
                )
            }
        }

        LyricsSection()

        if (wideStage != null) {
            WidePlayerBarHost(
                colors = colors, fonts = fonts, stage = wideStage,
                currentTrackTitle = currentTrackTitle, currentTrackSubtitle = currentTrackSubtitle, currentCoverBmp = currentCoverBmp,
                isPlaying = isPlaying, playbackLoading = playbackLoading, positionMs = positionMs, durationMs = durationMs,
                currentTrack = currentPlayingTrack,
                isLiked = currentPlayingTrack?.let { likedKeys.contains("${it.platform.id}:${it.id}") } == true,
                playbackMode = settings.playbackMode,
                statusText = when {
                    playbackLoading -> "正在载入"
                    isPlaying -> "正在播放"
                    currentTrackTitle == "等待音轨" -> ""
                    else -> "播放已暂停"
                },
                selectedIdx = selectedIdx, audioPlayer = audioPlayer, controller = controller,
                onOpenLyrics = { showLyricsPage = true }, onShowQueue = { alignArchiveToPlaying(); showQueue = true },
                onDetailTargetPlaying = { value -> detailTargetPlaying = value },
                onAlignArchiveToPlaying = { alignArchiveToPlaying() },
                onIsDetail = { value -> isDetail = value },
                onBeforeOpenDetail = {
                    if (activeNavTab != MainNavTab.ARCHIVE) {
                        detailSnapToken++
                        activeNavTab = MainNavTab.ARCHIVE
                    }
                },
                onLoadAndPlayTrack = { idx, autoPlay -> loadAndPlayTrack(idx, autoPlay) },
                onStepPlayback = { delta -> stepPlayback(delta) },
                onPositionMs = { value -> positionMs = value },
                onPlaybackMode = { value -> updateSettings { it.copy(playbackMode = value) } },
                onToggleLike = { track -> toggleLike(track) },
            )
        }

        if (showQueue) {
            // 详情 UI 带 zIndex(1)：队列浮层必须显式抬到更高层，否则从详情页打开时会被面板遮住。
            Box(modifier = Modifier.fillMaxSize().zIndex(2f)) {
                QueueOverlayHost(
                    colors = colors, fonts = fonts, archiveTracks = archiveTracks, selectedIdx = selectedIdx, playbackMode = settings.playbackMode, controller = controller,
                    onPlaybackMode = { value -> updateSettings { it.copy(playbackMode = value) } }, onSelectedIdx = { idx -> selectedIdx = idx },
                    onLoadAndPlayTrack = { idx, autoPlay -> loadAndPlayTrack(idx, autoPlay) }, onShowQueue = { value -> showQueue = value },
                    onOpenFromOtherPage = {
                        if (activeNavTab != MainNavTab.ARCHIVE) openDetailForPlayback(targetPlaying = true)
                    },
                    onRemoveFromQueue = { idx -> removeFromQueue(idx) },
                    onMoveTrack = { from, to -> moveQueueItem(from, to) },
                )
            }
        }

        if (showCachedPage) {
            CachedSongsPageHost(
                colors = colors, fonts = fonts, rows = cachedRows, totalBytes = songCacheBytes, songs = cachedSongs,
                onPlayRow = { row -> cachedSongs.firstOrNull { it.cacheKey == row.cacheKey }?.let { playCachedSong(it) } },
                onPlayAll = { playAllCached() },
                onRemoveRow = { row ->
                    if (cacheTasks.containsKey(row.trackKey)) {
                        cacheTasks = cacheTasks - row.trackKey
                    } else {
                        removeCached(row.cacheKey)
                    }
                },
                onCancelRow = { row -> cancelCacheTask(row.trackKey) },
                onClearAll = { clearAllCached() },
                onClose = {
                    showCachedPage = false
                    uiSounds.playSurfaceClose()
                },
            )
        }

        PlaybackReportSection()
        CommentsSection()

        playlistPickerTrack?.let { pickTrack ->
            PlaylistPickerHost(
                colors = colors, fonts = fonts, pickTrack = pickTrack, myPlaylists = myPlaylists, playlistBusy = playlistBusy, uiSounds = uiSounds,
                onAddTrackToPlaylist = { pl, track ->
                    if (batchAddTracks.isNotEmpty()) {
                        val toAdd = batchAddTracks
                        batchAddTracks = emptyList()
                        scope.launch {
                            var okCount = 0
                            for (item in toAdd) {
                                val res = if (settings.platform == MusicPlatform.KUGOU) {
                                    kugouClient.addCloudPlaylistTracks(pl.id, listOf(item))
                                } else {
                                    neteaseClient.addTracksToPlaylist(pl.id, listOf(item.id))
                                }
                                if (res.isSuccess) okCount++ else break
                            }
                            PlaylistCatalog.bump()
                            settingsBanner = "已加入 $okCount / ${toAdd.size} 首到「${pl.title}」"
                        }
                    } else {
                        addTrackToPlaylist(pl, track)
                    }
                },
                onPlaylistPickerTrack = { track ->
                    playlistPickerTrack = track
                    if (track == null) batchAddTracks = emptyList()
                },
                onCreatePlaylist = { name -> createPlaylist(name) },
            )
        }

        collectionDetailTarget?.let { target ->
            Box(modifier = Modifier.fillMaxSize().zIndex(3f)) {
                val favIds by PlaylistFavorite.favoritedIds.collectAsState()
                val plTarget = target as? CollectionDetailTarget.Playlist
                val scopeKey = collectionScopeFor(target)
                CollectionDetailOverlay(
                    colors = colors,
                    fonts = fonts,
                    target = target,
                    tracks = collectionDetailTracks,
                    isLoading = collectionDetailLoading,
                    hasCustomOrder = collectionDetailHasCustomOrder,
                    canAddToPlaylist = settings.platform == MusicPlatform.NETEASE || settings.platform == MusicPlatform.KUGOU,
                    isFavorited = plTarget != null && favIds.contains(plTarget.id),
                    supportsFavorite = plTarget != null && PlaylistFavorite.supportsToggle(plTarget.platform),
                    onToggleFavorite = {
                        plTarget?.let {
                            PlaylistFavorite.toggle(it.platform, it.id, "col:${it.id}", it.title)
                        }
                    },
                    onRenamePlaylist = if (plTarget != null && plTarget.isWritable) {
                        { playlistNameEditor = Triple(PlaylistNameEditMode.RENAME, plTarget.summary, plTarget.title) }
                    } else {
                        null
                    },
                    onOpenInArchive = {
                        val list = collectionDetailTracks
                        collectionDetailRequestToken++
                        collectionDetailTarget = null
                        collectionDetailLoading = false
                        if (list.isNotEmpty()) {
                            openCustomColumn(list, "custom:${target.platform.id}:${target.archiveKind}:${target.id}", target.title, plTarget?.isWritable == true)
                            activeArchiveKey = archiveSlotAfterPlaylistLoad()
                            selectedIdx = 0
                            controller.selectTrack(0)
                            activeNavTab = MainNavTab.ARCHIVE
                            loadAndPlayTrack(0, autoPlay = true, overrideList = list)
                        }
                    },
                    onPlayAll = {
                        val list = collectionDetailTracks
                        if (list.isNotEmpty()) {
                            openCustomColumn(list, "custom:${target.platform.id}:${target.archiveKind}:${target.id}", target.title, plTarget?.isWritable == true)
                            activeArchiveKey = archiveSlotAfterPlaylistLoad()
                            selectedIdx = 0
                            controller.selectTrack(0)
                            loadAndPlayTrack(0, autoPlay = true, overrideList = list)
                            openDetailForPlayback(targetPlaying = true)
                        }
                    },
                    onPlayTrack = { idx ->
                        val list = collectionDetailTracks
                        if (idx in list.indices) {
                            openCustomColumn(list, "custom:${target.platform.id}:${target.archiveKind}:${target.id}", target.title, plTarget?.isWritable == true)
                            activeArchiveKey = archiveSlotAfterPlaylistLoad()
                            selectedIdx = idx
                            controller.selectTrack(idx)
                            loadAndPlayTrack(idx, autoPlay = true, overrideList = list)
                            openDetailForPlayback(targetPlaying = true)
                        }
                    },
                    onCacheAll = { cacheTracks(collectionDetailTracks) },
                    onReorderTrack = { from, to ->
                        val reordered = CollectionOrderStore.moveTrack(collectionDetailTracks, from, to)
                        if (reordered !== collectionDetailTracks) {
                            collectionDetailTracks = reordered
                            val saved = collectionOrderStore.loadOrder(scopeKey)
                            val merged = CollectionOrderStore.mergePartialReorder(saved, reordered.map { it.cacheKey })
                            collectionOrderStore.saveKeys(scopeKey, merged)
                            collectionDetailHasCustomOrder = true
                        }
                    },
                    onResetOrder = {
                        collectionOrderStore.clearOrder(scopeKey)
                        collectionDetailHasCustomOrder = false
                        openCollectionDetail(target)
                    },
                    onBatchPlayNext = { selected -> enqueueBatchTracks(selected, playNext = true) },
                    onBatchEnqueue = { selected -> enqueueBatchTracks(selected, playNext = false) },
                    onBatchAddToPlaylist = { selected ->
                        batchAddTracks = selected
                        playlistPickerTrack = selected.firstOrNull()
                        refreshUserPlaylists()
                    },
                    onBatchRemoveFromPlaylist = if (plTarget != null && plTarget.isWritable) {
                        { indices, selected ->
                            val unfinished = LinkedHashSet<Int>()
                            var stopped = false
                            val removedIndices = ArrayList<Int>()
                            for (i in indices.indices) {
                                val rowIdx = indices[i]
                                val item = selected.getOrNull(i) ?: continue
                                if (stopped) {
                                    unfinished.add(rowIdx)
                                    continue
                                }
                                val res = if (plTarget.platform == MusicPlatform.KUGOU) {
                                    if (item.fileId.isBlank()) Result.failure(IllegalStateException("缺少 fileId"))
                                    else kugouClient.deleteCloudPlaylistTracks(plTarget.id, listOf(item.fileId))
                                } else {
                                    neteaseClient.removeTracksFromPlaylist(plTarget.id, listOf(item.id))
                                }
                                if (res.isSuccess) {
                                    removedIndices.add(rowIdx)
                                } else {
                                    stopped = true
                                    unfinished.add(rowIdx)
                                }
                            }
                            if (removedIndices.isNotEmpty()) {
                                val kept = collectionDetailTracks.filterIndexed { idx, _ -> idx !in removedIndices }
                                collectionDetailTracks = kept
                                if (collectionDetailHasCustomOrder) {
                                    collectionOrderStore.saveOrder(scopeKey, kept)
                                }
                                PlaylistCatalog.bump()
                            }
                            unfinished
                        }
                    } else {
                        null
                    },
                    onBatchCache = { selected -> cacheTracks(selected) },
                    onClose = {
                        collectionDetailRequestToken++
                        collectionDetailTarget = null
                        collectionDetailLoading = false
                        uiSounds.playSurfaceClose()
                    },
                )
            }
        }

        playlistNameEditor?.let { (mode, targetPlaylist, initialName) ->
            Box(modifier = Modifier.fillMaxSize().zIndex(4f)) {
                PlaylistNameEditorOverlay(
                    colors = colors,
                    fonts = fonts,
                    mode = mode,
                    platform = settings.platform,
                    initialName = initialName,
                    onSubmit = { newName ->
                        if (mode == PlaylistNameEditMode.CREATE) {
                            createPlaylistResult(newName)
                        } else if (targetPlaylist != null) {
                            renamePlaylistResult(targetPlaylist, newName)
                        } else {
                            Result.failure(IllegalStateException("未选中歌单"))
                        }
                    },
                    onClose = { playlistNameEditor = null },
                )
            }
        }

        if (showPlaylistManager) {
            PlaylistManagerHost(
                colors = colors, fonts = fonts, myPlaylists = myPlaylists, playlistBusy = playlistBusy, uiSounds = uiSounds,
                onShowPlaylistManager = { value -> showPlaylistManager = value }, onOpenPlaylist = { pl -> openPlaylist(pl) },
                onCreatePlaylist = { name -> createPlaylist(name) }, onRenamePlaylist = { pl, name -> renamePlaylist(pl, name) },
                onDeletePlaylist = { pl -> deletePlaylist(pl) },
            )
        }

        artistOverlay?.let { artist ->
            ArtistOverlayHost(
                colors = colors, fonts = fonts, artist = artist, artistSongs = artistSongs, artistAlbums = artistAlbums, artistLoading = artistLoading,
                artistHasMoreSongs = artistHasMoreSongs, artistHasMoreAlbums = artistHasMoreAlbums, uiSounds = uiSounds,
                onPlayFromList = { track, list -> playFromList(track, list) }, onArtistOverlay = { value ->
                    if (value == null) {
                        artistRequestToken++
                        artistLoading = false
                    }
                    artistOverlay = value
                },
                onCacheAll = { cacheTracks(artistSongs) },
                onAlbumOpened = { album -> openAlbum(album) }, onLoadMoreArtistSongs = { loadMoreArtistSongs() }, onLoadMoreArtistAlbums = { loadMoreArtistAlbums() },
            )
        }

        albumOverlay?.let { album ->
            AlbumOverlayHost(
                colors = colors, fonts = fonts, album = album, albumTracks = albumTracks, albumLoading = albumLoading, uiSounds = uiSounds,
                onPlayFromList = { track, list -> playFromList(track, list) }, onAlbumOverlay = { value -> albumOverlay = value },
                onCacheAll = { cacheTracks(albumTracks) },
            )
        }

        if (showPlatformPicker) {
            PlatformPickerHost(
                colors = colors, fonts = fonts, settings = settings, activeArchiveKey = activeArchiveKey, controller = controller,
                onShowPlatformPicker = { value -> showPlatformPicker = value }, onCloseCustomColumn = { closeCustomColumn() },
                onOnlineSearchResults = { list -> onlineSearchResults = list }, onActiveArchiveKey = { key -> activeArchiveKey = key },
                onUpdateSettings = { transform -> updateSettings(transform) }, onSelectedIdx = { idx -> selectedIdx = idx },
                onLoadPlatformData = { platform -> loadPlatformData(platform) },
                onResetForPlatformSwitch = { resetPlatformTransientUi(closeDetailAndQueue = false) },
            )
        }

        if (showLoginOverlay) {
            LoginOverlayHost(
                colors = colors, fonts = fonts, settings = settings, qrBitmap = qrBitmap, qrStatusText = qrStatusText, scope = scope, neteaseClient = neteaseClient,
                qqClient = qqClient, kugouClient = kugouClient, bodianClient = bodianClient, onUpdateSettings = { transform -> updateSettings(transform) },
                onShowLoginOverlay = { value -> showLoginOverlay = value }, onLoadPlatformData = { platform -> loadPlatformData(platform) },
                onQrStatusText = { text -> qrStatusText = text }, onStartQrFlow = { platform -> startQrFlow(platform) },
            )
        }

        val likeToastVisible by LikeToastEvents.visible.collectAsState()
        val bannerText = playbackError.ifBlank {
            if (activeNavTab == MainNavTab.SETTINGS || likeToastVisible) "" else settingsBanner
        }
        if (bannerText.isNotBlank()) {
            BannerHost(
                colors = colors, fonts = fonts, bannerText = bannerText, playbackError = playbackError, modifier = Modifier.align(Alignment.TopCenter),
            )
        }

        LikeToastHost(colors = colors, fonts = fonts, modifier = Modifier.align(Alignment.TopCenter))
        CenterNoticeHost(colors = colors, fonts = fonts, modifier = Modifier.align(Alignment.Center))

        if (settings.showPerformanceHud) {
            PerformanceHudHost(
                colors = colors, fonts = fonts, fps = fps, renderWidth = renderWidth, renderHeight = renderHeight, heroCdCount = heroCdCount,
                rackCdCount = rackCdCount, settings = settings, modifier = Modifier.align(Alignment.TopEnd),
            )
        }

        if (showInitOverlay) {
            InitOverlayHost(
                controller = controller,
                style = settings.bootAnimationStyle,
                nickname = settings.neteaseAccount?.nickname.orEmpty(),
                colors = colors,
                fonts = fonts,
                onShowInitOverlay = { value -> showInitOverlay = value },
                onFullBootSkipped = {
                    val nextCount = settings.bootSkipCount + 1
                    if (nextCount >= 3) {
                        updateSettings { it.copy(bootSkipCount = 0) }
                        showShortBootHintDialog = true
                    } else {
                        updateSettings { it.copy(bootSkipCount = nextCount) }
                    }
                },
            )
        }

        if (showSupportAuthorDialog) {
            AlertDialog(
                onDismissRequest = { showSupportAuthorDialog = false },
                containerColor = colors.paper,
                titleContentColor = colors.ink,
                textContentColor = colors.ink,
                title = {
                    Text(
                        text = "解锁自研声学引擎啦 ♪",
                        fontFamily = fonts.bold,
                        fontSize = 16.sp,
                        color = colors.ink,
                    )
                },
                text = {
                    Text(
                        text = "哒哒～(｡•ᴗ•｡)✧\n这套超好听的音频链路和 Rhine DSP / Flick 调音引擎，是上游贡献者 迢辰（Aibeto）和原作者 MikeQu223 一起爆肝打磨出来的喔！\n\n如果它有悄悄戳中你的耳朵，有空去 GitHub 给他们点颗小星星吧 ⭐\n你的每一份喜欢，都会变成大家继续更新的能量小电池哟 (つ´ω`)つ♡",
                        fontFamily = fonts.regular,
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                        color = colors.ink.copy(alpha = 0.88f),
                    )
                },
                confirmButton = {
                    TextButton(onClick = { showSupportAuthorDialog = false }) {
                        Text("收到啦，开心调音 ♪", color = colors.amber, fontFamily = fonts.bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = {
                        showSupportAuthorDialog = false
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/MikeQu223/Rhine-Music-Database")),
                            )
                        }
                    }) {
                        Text("去给他们点星星 ⭐", color = colors.muted, fontFamily = fonts.regular)
                    }
                },
            )
        }

        if (showShortBootHintDialog) {
            AlertDialog(
                onDismissRequest = { showShortBootHintDialog = false },
                containerColor = colors.paper,
                titleContentColor = colors.ink,
                textContentColor = colors.ink,
                title = {
                    Text(
                        text = "跳过好几次啦，要不要换个轻快的开屏？",
                        fontFamily = fonts.bold,
                        fontSize = 16.sp,
                        color = colors.ink,
                    )
                },
                text = {
                    Text(
                        text = "检测到你已经多次点击 ENTER SYSTEM 跳过完整开屏动画（约 22 秒）啦。\n\n我们保留了原来的简短开屏动画（约 3 秒扫描版），切换后进界面会更快哦！之后随时可以在「设置 → 05 终端偏好 → 开屏动画版本」里切回来。",
                        fontFamily = fonts.regular,
                        fontSize = 13.sp,
                        lineHeight = 20.sp,
                        color = colors.ink.copy(alpha = 0.88f),
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        updateSettings { it.copy(bootAnimationStyle = BootAnimationStyle.SHORT, bootSkipCount = 0) }
                        settingsBanner = "开屏动画已切换为「简短开屏动画（约 3 秒）」"
                        showShortBootHintDialog = false
                    }) {
                        Text("切到简短版", color = colors.amber, fontFamily = fonts.bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showShortBootHintDialog = false }) {
                        Text("继续用完整版", color = colors.muted, fontFamily = fonts.regular)
                    }
                },
            )
        }
        }
    }
}

/** 导出反馈进程级持有：关闭页面后导出继续，结果文案保留到下一次导出。 */
private object CachedExportFeedback {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    var exporting by mutableStateOf(false)
    var text by mutableStateOf("")
}

/** 「已缓存」列表页 UI 宿主。 */
@Composable
private fun CachedSongsPageHost(
    colors: RhineColors,
    fonts: RhineFonts,
    rows: List<CachedSongRow>,
    totalBytes: Long,
    songs: List<CachedSong>,
    onPlayRow: (CachedSongRow) -> Unit,
    onPlayAll: () -> Unit,
    onRemoveRow: (CachedSongRow) -> Unit,
    onCancelRow: (CachedSongRow) -> Unit,
    onClearAll: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    CachedSongsPage(
        colors = colors,
        fonts = fonts,
        rows = rows,
        totalBytes = totalBytes,
        exportText = CachedExportFeedback.text,
        exporting = CachedExportFeedback.exporting,
        onPlayRow = onPlayRow,
        onPlayAll = onPlayAll,
        onExportAll = {
            if (!CachedExportFeedback.exporting) {
                CachedExportFeedback.exporting = true
                CachedExportFeedback.text = "正在导出 0/${songs.size}"
                CachedExportFeedback.scope.launch {
                    try {
                        val result = CachedAudioExporter.exportAll(context.applicationContext, songs) { done, total ->
                            CachedExportFeedback.text = "正在导出 $done/$total"
                        }
                        CachedExportFeedback.text = result.fold(
                            onSuccess = { summary ->
                                if (summary.failed == 0) {
                                    "已导出 ${summary.exported} 首 → ${summary.location}"
                                } else {
                                    "已导出 ${summary.exported} 首，${summary.failed} 首失败 → ${summary.location}"
                                }
                            },
                            onFailure = { err -> "导出失败：${err.message ?: "未知错误"}" },
                        )
                    } finally {
                        CachedExportFeedback.exporting = false
                    }
                }
            }
        },
        onRemoveRow = onRemoveRow,
        onCancelRow = onCancelRow,
        onClearAll = onClearAll,
        onClose = onClose,
    )
}

/** 详情页 UI 宿主：承载 DetailSheet 的 UI 树，父级状态经参数与回调读写。 */
@Composable
private fun DetailHudHost(
    colors: RhineColors,
    fonts: RhineFonts,
    detailTrack: MusicTrack?,
    detailIdx: Int,
    archiveTracks: List<MusicTrack>,
    currentAlbumName: String,
    currentTrackTitle: String,
    detailIsPlayingTrack: Boolean,
    currentQualityTag: String,
    isPlaying: Boolean,
    playbackLoading: Boolean,
    positionMs: Long,
    durationMs: Long,
    playbackMode: PlaybackMode,
    volume: Float = 1f,
    onVolumeChange: (Float) -> Unit = {},
    neteaseLikedKeys: Set<String>,
    supportsLibraryActions: Boolean,
    supportsComments: Boolean,
    canCache: Boolean,
    isCached: Boolean,
    cacheBusy: Boolean,
    detailBody: String,
    settings: RhineAppSettings,
    controller: OpticalSceneController,
    audioPlayer: RhineAudioPlayer,
    uiSounds: UiSoundFeedback,
    onLoadAndPlayTrack: (Int, Boolean) -> Unit,
    onLoadAndPlayTrackIn: (Int, Boolean, List<MusicTrack>) -> Unit,
    onStepPlayback: (Int) -> Unit,
    onToggleLikeTrack: (MusicTrack) -> Unit,
    likeFailEvents: SharedFlow<Unit>,
    onRefreshUserPlaylists: () -> Unit,
    onEnqueueTrack: (MusicTrack, Boolean) -> Unit,
    onOpenArtistForTrack: (MusicTrack) -> Unit,
    onOpenCommentsTrack: (MusicTrack) -> Unit,
    onIsDetail: (Boolean) -> Unit,
    onPlaybackMode: (PlaybackMode) -> Unit,
    onPositionMs: (Long) -> Unit,
    onShowQueue: () -> Unit,
    onShowLyricsPage: () -> Unit,
    onPlaylistPickerTrack: (MusicTrack?) -> Unit,
    onToggleCache: () -> Unit,
    onRemoveFromPlaylist: (MusicTrack) -> Unit = {},
    playlistFailEvents: SharedFlow<Unit>? = null,
    subPanel: DetailSubPanel = DetailSubPanel.COVER,
    onSubPanelChange: (DetailSubPanel) -> Unit = {},
    onMoveQueueTrack: (Int, Int) -> Unit = { _, _ -> },
    onRemoveQueueTrack: (Int) -> Unit = {},
    comments: List<MusicComment> = emptyList(),
    commentsLoading: Boolean = false,
    commentsHotSort: Boolean = true,
    commentsHasMore: Boolean = false,
    commentReplies: Map<String, List<MusicComment>> = emptyMap(),
    onToggleCommentSort: () -> Unit = {},
    onLoadMoreComments: () -> Unit = {},
    onLoadCommentReplies: ((String) -> Unit)? = null,
) {
    val queueSource = PlaylistFavorite.queueSource.collectAsState().value
    val canRemoveFromPlaylist = queueSource != null &&
        queueSource.accountPlaylist &&
        when (queueSource.platform) {
            MusicPlatform.KUGOU -> detailTrack?.fileId?.isNotBlank() == true
            MusicPlatform.NETEASE -> true
            else -> false
        }
    // 歌单收藏键：只对真正能写歌单的平台开放（QQ / 波点没有写接口）。
    val canPlaylistAction = settings.platform == MusicPlatform.NETEASE ||
        settings.platform == MusicPlatform.KUGOU
    val playlistKeys by PlaylistCatalog.currentKeys.collectAsState()
    // 只读歌单（收藏副本 / 公开歌单）不给「移除」，圆键退回「收藏到歌单」。
    val inCurrentPlaylist = queueSource != null &&
        queueSource.accountPlaylist &&
        detailTrack != null &&
        detailTrack.cacheKey in playlistKeys
    DetailSheet(
        colors = colors,
        fonts = fonts,
        track = detailTrack,
        selectedIdx = detailIdx,
        totalCount = archiveTracks.size,
        albumName = if (detailIsPlayingTrack) currentAlbumName else detailTrack?.album.orEmpty(),
        qualityTag = if (detailIsPlayingTrack) currentQualityTag else "",
        isCurrent = detailIsPlayingTrack,
        isPlaying = detailIsPlayingTrack && isPlaying,
        isLoading = detailIsPlayingTrack && playbackLoading,
        positionMs = if (detailIsPlayingTrack) positionMs else 0L,
        durationMs = if (detailIsPlayingTrack) durationMs else (detailTrack?.durationMs ?: 0L),
        idleDurationText = stampDuration(detailTrack?.durationMs ?: 0L),
        playbackMode = playbackMode,
        queueCount = archiveTracks.size,
        isLiked = detailTrack != null &&
            neteaseLikedKeys.contains("${detailTrack.platform.id}:${detailTrack.id}"),
        canLike = supportsLibraryActions,
        canLikeTrack = true,
        supportsComments = supportsComments,
        hasArtist = detailTrack?.artistId?.isNotBlank() == true,
        canCache = canCache,
        isCached = isCached,
        cacheBusy = cacheBusy,
        detailBody = detailBody,
        cdRotationSpeed = settings.cdRotationSpeed,
        volume = volume,
        volumeLocked = RhineMediaService.outputState.collectAsState().value.direct,
        onVolumeChange = onVolumeChange,
        onClose = {
            onIsDetail(false)
            controller.targetDetailMode = false
        },
        onTogglePlay = {
            if (detailIdx >= 0 && detailTrack != null && !detailIsPlayingTrack) {
                onLoadAndPlayTrackIn(detailIdx, true, archiveTracks)
            } else if (audioPlayer.isPlaying) {
                audioPlayer.togglePlayPause()
            } else if (currentTrackTitle == "等待音轨" || durationMs == 0L) {
                onLoadAndPlayTrack(detailIdx.coerceAtLeast(0), true)
            } else {
                audioPlayer.togglePlayPause()
            }
        },
        onPrev = { onStepPlayback(-1) },
        onNext = { onStepPlayback(1) },
        onSeekTo = { ms ->
            audioPlayer.seekTo(ms)
            onPositionMs(ms)
        },
        onCycleMode = { onPlaybackMode(playbackMode.next()) },
        onOpenQueue = {
            onShowQueue()
            uiSounds.playSurfaceOpen()
        },
        onOpenLyrics = { onShowLyricsPage() },
        onToggleLike = { detailTrack?.let { track -> onToggleLikeTrack(track) } },
        likeFailEvents = likeFailEvents,
        onAddToPlaylist = {
            detailTrack?.let { track ->
                onPlaylistPickerTrack(track)
                onRefreshUserPlaylists()
                uiSounds.playSurfaceOpen()
            }
        },
        onEnqueue = { detailTrack?.let { track -> onEnqueueTrack(track, false) } },
        onPlayNext = { detailTrack?.let { track -> onEnqueueTrack(track, true) } },
        onOpenArtist = { detailTrack?.let { track -> onOpenArtistForTrack(track) } },
        onOpenComments = { detailTrack?.let { track -> onOpenCommentsTrack(track) } },
        onToggleCache = onToggleCache,
        canRemoveFromPlaylist = canRemoveFromPlaylist,
        onRemoveFromPlaylist = { detailTrack?.let { track -> onRemoveFromPlaylist(track) } },
        subPanel = subPanel,
        onSubPanelChange = onSubPanelChange,
        queueTracks = archiveTracks,
        queueSource = queueSource,
        onJumpToQueueIndex = { idx ->
            onSubPanelChange(DetailSubPanel.COVER)
            controller.selectTrack(idx)
            onLoadAndPlayTrack(idx, true)
        },
        onMoveQueueTrack = onMoveQueueTrack,
        onRemoveQueueTrack = onRemoveQueueTrack,
        comments = comments,
        commentsLoading = commentsLoading,
        commentsHotSort = commentsHotSort,
        commentsHasMore = commentsHasMore,
        commentReplies = commentReplies,
        onToggleCommentSort = onToggleCommentSort,
        onLoadMoreComments = onLoadMoreComments,
        onLoadCommentReplies = onLoadCommentReplies,
        canPlaylistAction = canPlaylistAction,
        inCurrentPlaylist = inCurrentPlaylist,
        playlistFailEvents = playlistFailEvents,
        wideTracks = archiveTracks,
        footerSession = settings.platform.displayName,
        onWideTrackClick = { idx -> onLoadAndPlayTrackIn(idx, true, archiveTracks) },
        onSongPanelTop = { ratio -> controller.panelTopRatio = ratio },
    )
}

/** 资料库页签 UI 宿主。 */
@Composable
private fun ArchiveTabHost(
    colors: RhineColors,
    fonts: RhineFonts,
    visibleArchiveTabs: List<ArchiveTabSlot>,
    activeArchiveTab: ArchiveTabSlot,
    archiveTracks: List<MusicTrack>,
    selectedIdx: Int,
    trackListState: LazyListState,
    settings: RhineAppSettings,
    controller: OpticalSceneController,
    currentTrackKey: String,
    onSelectTab: (ArchiveTabSlot) -> Unit,
    onSelectedIdx: (Int) -> Unit,
    onDetailTargetPlaying: (Boolean) -> Unit,
    onIsDetail: (Boolean) -> Unit,
    onLoadAndPlayTrack: (Int, Boolean) -> Unit,
    onCacheAll: () -> Unit,
    wideStage: WideStage? = null,
    wideChromeOnly: Boolean = false,
    onActiveNavTab: (MainNavTab) -> Unit = {},
    overviewActive: Boolean = false,
    onOpenOverview: () -> Unit = {},
    onOverviewCancel: () -> Unit = {},
    onOverviewConfirm: (String, Int) -> Unit = { _, _ -> },
    archiveTrackListHeightDp: Int = RhineAppSettings.DEFAULT_ARCHIVE_TRACK_LIST_HEIGHT_DP,
    isAdjustingArchiveHeight: Boolean = false,
    onPreviewArchiveHeight: (Int) -> Unit = {},
    onConfirmArchiveHeight: (Int) -> Unit = {},
    onCancelArchiveHeight: () -> Unit = {},
    onResetArchiveHeight: () -> Unit = {},
) {
    if (wideStage != null) {
        if (overviewActive) {
            WideOverviewHud(
                colors = colors,
                fonts = fonts,
                stage = wideStage,
                controller = controller,
                onCancel = onOverviewCancel,
                onConfirm = onOverviewConfirm,
            )
            return
        }
        val tabIndex = visibleArchiveTabs.indexOfFirst { it.key == activeArchiveTab.key }.coerceAtLeast(0)
        val selectedTrack = archiveTracks.getOrNull(selectedIdx)
        WideArchiveHud(
            colors = colors, fonts = fonts, stage = wideStage, chromeOnly = wideChromeOnly,
            tabTitles = visibleArchiveTabs.map { it.title },
            activeTabIndex = tabIndex,
            activeTabTitle = activeArchiveTab.title,
            onSelectTabIndex = { idx -> visibleArchiveTabs.getOrNull(idx)?.let(onSelectTab) },
            tracks = archiveTracks,
            selectedIdx = selectedIdx,
            selectedTitle = selectedTrack?.title.orEmpty(),
            selectedMeta = selectedTrack?.let { t ->
                t.artist + if (t.album.isNotBlank()) " / " + t.album else ""
            }.orEmpty(),
            loadingLabel = "暂无曲目",
            footerSession = settings.platform.displayName,
            onPlayAll = {
                onSelectedIdx(0)
                controller.selectTrack(0)
                onLoadAndPlayTrack(0, true)
            },
            onOpenDetail = {
                onDetailTargetPlaying(false)
                onIsDetail(true)
                controller.targetDetailMode = true
                val sel = archiveTracks.getOrNull(selectedIdx)
                if (settings.detailAutoplay && sel != null && sel.cacheKey != currentTrackKey) {
                    onLoadAndPlayTrack(selectedIdx, true)
                }
            },
            onStepTrack = { delta -> controller.stepTrack(delta) },
            onOpenNavTab = onActiveNavTab,
            onOpenOverview = onOpenOverview,
        )
        return
    }
    ArchiveScreen(
        colors = colors,
        fonts = fonts,
        visibleTabs = visibleArchiveTabs,
        activeTab = activeArchiveTab,
        onSelectTab = onSelectTab,
        tracks = archiveTracks,
        onCacheAll = onCacheAll,
        selectedIdx = selectedIdx,
        listState = trackListState,
        onPlayAll = {
            onSelectedIdx(0)
            controller.selectTrack(0)
            onLoadAndPlayTrack(0, true)
        },
        onSelectTrack = { idx ->
            onSelectedIdx(idx)
            controller.selectTrack(idx)
            onLoadAndPlayTrack(idx, true)
            if (!settings.keepListOnSwitch) {
                onDetailTargetPlaying(true)
                onIsDetail(true)
                controller.targetDetailMode = true
            }
        },
        onOpenDetail = {
            onDetailTargetPlaying(false)
            onIsDetail(true)
            controller.targetDetailMode = true
            val sel = archiveTracks.getOrNull(selectedIdx)
            if (settings.detailAutoplay && sel != null && sel.cacheKey != currentTrackKey) {
                onLoadAndPlayTrack(selectedIdx, true)
            }
        },
        onScrollStep = { delta -> controller.stepTrack(delta) },
        trackLoop = settings.archiveTrackLoop,
        archiveMaskPercent = settings.archiveMaskPercent,
        trackListHeightDp = archiveTrackListHeightDp,
        isAdjustingHeight = isAdjustingArchiveHeight,
        onPreviewHeightChange = onPreviewArchiveHeight,
        onConfirmHeight = onConfirmArchiveHeight,
        onCancelHeight = onCancelArchiveHeight,
        onResetHeight = onResetArchiveHeight,
        onQueueTopRatio = { ratio -> controller.archivePanelTopRatio = ratio },
    )
}

/** 发现页签 UI 宿主：按平台装配标签页；宿主侧已载入的数据直接派生，其余标签按需拉取。 */
@Composable
private fun DiscoverTabHost(
    colors: RhineColors,
    fonts: RhineFonts,
    settings: RhineAppSettings,
    discoverPlaylists: List<MusicPlaylistSummary>,
    currentFallbackTracks: List<MusicTrack>,
    playHistory: List<SessionTrack>,
    scope: CoroutineScope,
    neteaseClient: NeteaseApiClient,
    qqClient: QqMusicApiClient,
    kugouClient: KugouApiClient,
    bodianClient: BodianApiClient,
    sirenClient: SirenApiClient,
    activeArchiveKey: ArchiveSlotKey,
    controller: OpticalSceneController,
    coverHttp: OkHttpClient,
    onActiveArchiveKey: (ArchiveSlotKey) -> Unit,
    onSelectedIdx: (Int) -> Unit,
    onActiveNavTab: (MainNavTab) -> Unit,
    onCloseCustomColumn: () -> Unit,
    onOpenCustomColumn: (List<MusicTrack>, String, String, Boolean) -> Unit,
    onLoadAndPlayTrackIn: (Int, Boolean, List<MusicTrack>) -> Unit,
    onPlayFromList: (MusicTrack, List<MusicTrack>) -> Unit = { _, _ -> },
    onOpenDetailForPlayback: () -> Unit = {},
    wideModal: WideModalInfo? = null,
    initialTab: String? = null,
    onConsumeInitialTab: () -> Unit = {},
    onCollectionOverview: (List<DiscoverEntry>, String) -> Unit = { _, _ -> },
) {
    val platform = settings.platform
    /** 发现页网格封面单独缓存，避免挤掉播放封面。 */
    val coverCache = remember { LruCache<String, Bitmap>(48) }
    val loadCover: suspend (String) -> Bitmap? = { url -> downloadCoverBitmap(coverHttp, url, 256) }
    val tabs = remember(platform) { discoverTabsFor(platform) }
    var selectedTab by remember(platform) {
        mutableStateOf(initialTab?.takeIf { id -> tabs.any { it.id == id } } ?: tabs.first().id)
    }
    LaunchedEffect(initialTab) {
        if (initialTab != null) {
            initialTab.takeIf { id -> tabs.any { it.id == id } }?.let { selectedTab = it }
            onConsumeInitialTab()
        }
    }
    var overviewRequestTab by remember(platform) { mutableStateOf<String?>(null) }
    var categoryPicker by remember(platform) { mutableStateOf(false) }
    var category by remember(platform) { mutableStateOf("全部") }
    var categoryNames by remember(platform) { mutableStateOf<List<String>>(emptyList()) }
    var remoteEntries by remember { mutableStateOf<List<DiscoverEntry>>(emptyList()) }
    var remoteStatus by remember { mutableStateOf("") }
    var remoteLoading by remember { mutableStateOf(false) }
    var remoteMore by remember { mutableStateOf(false) }
    var remotePage by remember { mutableIntStateOf(1) }
    var refreshSeed by remember { mutableIntStateOf(0) }
    var platformCategoryIds by remember(platform) { mutableStateOf<Map<String, String>>(emptyMap()) }
    /** 榜单 / 新专辑 / 分类歌单 / 我的歌单 / 收藏歌单 / 雷达歌单 / 猜你喜欢 / 新歌速递 / 非网易云每日推荐都按需拉取。 */
    val remoteTab = selectedTab == "charts" || selectedTab == "albums" || selectedTab == "categories" ||
        selectedTab == "my" || selectedTab == "fav" || selectedTab == "radar" ||
        selectedTab == "guess" || selectedTab == "new-songs" ||
        (selectedTab == "daily" && platform != MusicPlatform.NETEASE)
    val isLoggedInForTab = when (platform) {
        MusicPlatform.NETEASE -> settings.neteaseAccount != null
        MusicPlatform.QQ -> qqClient.hasCredential()
        MusicPlatform.KUGOU -> kugouClient.hasCredential()
        MusicPlatform.BODIAN -> bodianClient.hasCredential()
        else -> true
    }

    suspend fun fetchCollectionTracks(playlist: MusicPlaylistSummary): List<MusicTrack> = runCatching {
        fetchPlaylistTracksOf(playlist, neteaseClient, qqClient, kugouClient, bodianClient)
    }.getOrDefault(emptyList())

    /** 我的歌单：各平台的自建歌单（酷狗暂无用户歌单接口，返回空）。 */
    suspend fun fetchMyPlaylists(): List<MusicPlaylistSummary> = when (platform) {
        MusicPlatform.NETEASE -> settings.neteaseAccount?.let { acc ->
            runCatching { neteaseClient.fetchUserPlaylists(acc.uid, subscribed = false) }.getOrDefault(emptyList())
        } ?: emptyList()
        MusicPlatform.QQ -> runCatching { qqClient.fetchCreatedPlaylists() }.getOrDefault(emptyList())
        MusicPlatform.KUGOU -> runCatching {
            kugouClient.fetchCloudPlaylists().filter { !it.collected }.map { it.toSummary() }
        }.getOrDefault(emptyList())
        MusicPlatform.BODIAN -> runCatching { bodianClient.fetchCreatedPlaylists() }.getOrDefault(emptyList())
        else -> emptyList()
    }

    /** 收藏歌单。 */
    suspend fun fetchFavedPlaylists(): List<MusicPlaylistSummary> = when (platform) {
        MusicPlatform.NETEASE -> settings.neteaseAccount?.let { acc ->
            runCatching { neteaseClient.fetchUserPlaylists(acc.uid, subscribed = true) }.getOrDefault(emptyList())
        } ?: emptyList()
        MusicPlatform.QQ -> runCatching { qqClient.fetchFavedPlaylists() }.getOrDefault(emptyList())
        MusicPlatform.KUGOU -> runCatching {
            kugouClient.fetchCloudPlaylists().filter { it.collected }.map { it.toSummary() }
        }.getOrDefault(emptyList())
        MusicPlatform.BODIAN -> runCatching { bodianClient.fetchFavedPlaylists() }.getOrDefault(emptyList())
        else -> emptyList()
    }

    /**
     * 雷达歌单：只有网易云有私人雷达（个性化推荐歌单第一张 + 它的曲目）。
     * QQ / 酷狗 / 波点没有对应接口（酷狗的每日推荐已有独立标签页），原来用榜单顶替会让
     * 「雷达歌单」和「排行榜」内容一模一样（V2.7 §7 D5）；用户 2026-12-13 拍板「没有就删掉」，
     * 所以发现页对这三家不再给这一栏。资料库第 3 栏的 `ArchiveLane3Mode.RADAR` 是另一个界面，未动。
     */
    suspend fun fetchRadarEntries(): List<DiscoverEntry> = when (platform) {
        MusicPlatform.NETEASE -> {
            val playlist = runCatching { neteaseClient.fetchPersonalizedPlaylists(18).firstOrNull() }.getOrNull()
            if (playlist == null) {
                emptyList()
            } else {
                val tracks = runCatching { neteaseClient.fetchPlaylistTracks(playlist.id) }
                    .getOrDefault(emptyList())
                listOf(playlist).toDiscoverEntries() +
                    tracks.toDiscoverTrackEntries().map { it.copy(index = it.index + 1) }
            }
        }
        else -> emptyList()
    }

    suspend fun fetchRemotePage(tab: String, page: Int): Pair<List<DiscoverEntry>, Boolean> = when (tab) {
        "charts" -> when (platform) {
            MusicPlatform.QQ -> qqClient.fetchToplists()
            MusicPlatform.KUGOU -> kugouClient.fetchRankCharts()
            MusicPlatform.BODIAN -> bodianClient.fetchCharts()
            else -> neteaseClient.fetchToplists()
        }.toDiscoverEntries() to false
        "daily" -> when (platform) {
            MusicPlatform.QQ -> qqClient.fetchDailySongs()
            MusicPlatform.KUGOU -> kugouClient.fetchDailyRecommend()
            MusicPlatform.BODIAN -> bodianClient.fetchDailySongs()
            else -> emptyList()
        }.toDiscoverTrackEntries() to false
        "guess" -> when (platform) {
            MusicPlatform.QQ -> qqClient.fetchGuessYouLikeTracks()
            MusicPlatform.BODIAN -> bodianClient.fetchGuessTracks()
            else -> emptyList()
        }.toDiscoverTrackEntries() to false
        "new-songs" -> when (platform) {
            MusicPlatform.QQ -> qqClient.fetchNewSongs(5)
            else -> emptyList()
        }.toDiscoverTrackEntries() to false
        "albums" -> when (platform) {
            MusicPlatform.QQ -> {
                val albums = qqClient.fetchNewAlbums(page = page, pageSize = 20)
                albums.toDiscoverAlbumEntries() to (albums.size >= 20)
            }
            MusicPlatform.KUGOU -> kugouClient.fetchNewAlbums().toDiscoverAlbumEntries() to false
            MusicPlatform.SIREN -> sirenClient.fetchAlbums().toDiscoverAlbumEntries() to false
            else -> {
                val albums = neteaseClient.fetchNewAlbums(page = page, pageSize = 30)
                albums.toDiscoverAlbumEntries() to (albums.size >= 30)
            }
        }
        "categories" -> {
            val lists = when (platform) {
                MusicPlatform.QQ -> qqClient.fetchCategoryPlaylists(platformCategoryIds[category].orEmpty(), page, 30)
                MusicPlatform.KUGOU -> kugouClient.fetchCategoryPlaylists(platformCategoryIds[category] ?: "0", page)
                MusicPlatform.BODIAN -> bodianClient.fetchCategoryPlaylists(platformCategoryIds[category] ?: "全部", page, 30)
                else -> neteaseClient.fetchCategoryPlaylists(category, page, 30)
            }
            val hasMore = if (platform == MusicPlatform.QQ) {
                platformCategoryIds[category] != null && lists.size >= 30
            } else {
                lists.size >= 30
            }
            lists.toDiscoverEntries() to hasMore
        }
        "my" -> fetchMyPlaylists().toDiscoverEntries() to false
        "fav" -> fetchFavedPlaylists().toDiscoverEntries() to false
        "radar" -> fetchRadarEntries() to false
        else -> emptyList<DiscoverEntry>() to false
    }

    LaunchedEffect(platform, selectedTab) {
        categoryPicker = false
        if (selectedTab == "categories" && categoryNames.isEmpty()) {
            when (platform) {
                MusicPlatform.QQ -> {
                    val pairs = runCatching { qqClient.fetchPlaylistCategories() }.getOrDefault(emptyList())
                    platformCategoryIds = pairs.associate { it.second to it.first }
                    categoryNames = pairs.map { it.second }
                }
                MusicPlatform.KUGOU -> {
                    val pairs = runCatching { kugouClient.fetchPlaylistCategories() }.getOrDefault(emptyList())
                    platformCategoryIds = pairs.associate { it.second to it.first }
                    categoryNames = pairs.map { it.second }
                }
                MusicPlatform.BODIAN -> {
                    val pairs = runCatching { bodianClient.fetchPlaylistCategories() }.getOrDefault(emptyList())
                    platformCategoryIds = pairs.associate { it.second to it.first }
                    categoryNames = pairs.map { it.second }
                }
                else -> {
                    platformCategoryIds = emptyMap()
                    categoryNames = runCatching { neteaseClient.fetchPlaylistCategories() }.getOrDefault(emptyList())
                }
            }
        }
    }

    val tabDisplayTitle = tabs.firstOrNull { it.id == selectedTab }?.label ?: "发现音乐"
    val catalogRevision by PlaylistCatalog.revision.collectAsState()
    LaunchedEffect(platform, selectedTab, category, catalogRevision, refreshSeed) {
        remoteEntries = emptyList()
        remoteMore = false
        remotePage = 1
        if (!remoteTab) {
            remoteStatus = ""
            remoteLoading = false
            return@LaunchedEffect
        }
        remoteLoading = true
        remoteStatus = "正在读取…"
        val (list, hasMore) = runCatching { fetchRemotePage(selectedTab, 1) }
            .getOrElse { emptyList<DiscoverEntry>() to false }
        remoteEntries = list
        remoteMore = hasMore
        remoteStatus = when {
            list.isNotEmpty() -> "已载入 ${list.size} 条"
            selectedTab in setOf("daily", "guess", "my", "fav") && !isLoggedInForTab ->
                "请先登录 ${platform.displayName} 查看$tabDisplayTitle"
            else -> "暂无内容"
        }
        remoteLoading = false
    }

    val entries = when {
        remoteTab -> remoteEntries
        selectedTab == "playlists" -> discoverPlaylists.toDiscoverEntries()
        selectedTab == "history" -> playHistory.filter { it.platform == platform }
            .map { it.toMusicTrack() }
            .toDiscoverTrackEntries()
        else -> currentFallbackTracks.toDiscoverTrackEntries()
    }
    LaunchedEffect(selectedTab, remoteEntries, remoteLoading, overviewRequestTab) {
        if (remoteLoading || overviewRequestTab != selectedTab) return@LaunchedEffect
        val collections = remoteEntries.filter { it.kind != DiscoverEntryKind.SONG }
        overviewRequestTab = null
        if (settings.autoCollectionOverview && collections.size >= 2) onCollectionOverview(collections, selectedTab)
    }
    val entryTracks = remember(entries) { entries.mapNotNull { it.track } }
    // 分类页的工具 chip 常驻：选择器打开时变成「← 返回列表」（上游同一 discover:categories 动作）。
    val tools = when {
        selectedTab == "daily" || selectedTab == "radar" || selectedTab == "new-songs" ->
            listOf(DiscoverTool("open", "在资料库打开 ↗"))
        selectedTab == "guess" -> listOf(
            DiscoverTool("refresh", "换一批 ↻"),
            DiscoverTool("open", "在资料库打开 ↗"),
        )
        selectedTab == "categories" ->
            listOf(DiscoverTool("categories", if (categoryPicker) "← 返回列表" else "分类：$category ↓"))
        else -> emptyList()
    }
    val categories = remember(categoryNames, category) {
        (listOf("全部") + categoryNames.filter { it != "全部" })
            .map { DiscoverCategory(it, it, it == category) }
    }
    val title = when (selectedTab) {
        "playlists" -> if (tabs.firstOrNull()?.label == "排行榜") "发现 · 排行榜" else "发现音乐"
        "history" -> "播放历史"
        else -> tabDisplayTitle
    }
    val status = if (remoteTab) remoteStatus else if (entries.isEmpty()) "暂无内容" else "已载入 ${entries.size} 条"

    fun openInArchive(
        tracks: List<MusicTrack>,
        key: String,
        columnTitle: String,
        accountPlaylist: Boolean = false,
        switchTab: Boolean = true,
    ) {
        if (tracks.isEmpty()) return
        onOpenCustomColumn(tracks, key, columnTitle, accountPlaylist)
        // 载入歌单后回到资料库：停在「我的歌单」栏并高亮它。
        onActiveArchiveKey(archiveSlotAfterPlaylistLoad())
        onSelectedIdx(0)
        controller.selectTrack(0)
        if (switchTab) onActiveNavTab(MainNavTab.ARCHIVE)
    }

    fun playFrom(tracks: List<MusicTrack>, index: Int) {
        if (tracks.isEmpty()) return
        onCloseCustomColumn()
        if (activeArchiveKey == ArchiveSlotKey.SEARCH) onActiveArchiveKey(ArchiveSlotKey.LANE2)
        onSelectedIdx(index)
        controller.selectTrack(index)
        onLoadAndPlayTrackIn(index, true, tracks)
    }

    /** 歌单收藏状态跨发现页 / 搜索页 / 歌单管理页共享。 */
    val favoritedIds by PlaylistFavorite.favoritedIds.collectAsState()

    LaunchedEffect(platform) {
        PlaylistFavorite.bind(neteaseClient, qqClient, kugouClient)
        PlaylistFavorite.refresh(platform, settings.neteaseAccount?.uid ?: 0L)
    }

    DiscoverScreen(
        colors = colors,
        fonts = fonts,
        wideModal = wideModal,
        title = title,
        badgeSubtitle = "DISCOVER / ${platform.displayName}",
        scrollMemoryKey = "discover:${platform.id}:${settings.neteaseAccount?.uid ?: 0L}:$selectedTab",
        tabs = tabs,
        selectedTab = selectedTab,
        entries = entries,
        tools = tools,
        status = status,
        loading = remoteLoading,
        more = remoteMore,
        categoryPicker = categoryPicker,
        categories = categories,
        coverCache = coverCache,
        loadCover = loadCover,
        onSelectTab = { id ->
            selectedTab = id
            overviewRequestTab = id.takeIf { it == "fav" || it == "albums" }
        },
        onOpenEntry = { entry ->
            val playlist = entry.playlist
            val album = entry.album
            val track = entry.track
            when {
                playlist != null -> scope.launch {
                    val tracks = fetchCollectionTracks(playlist)
                    if (tracks.isEmpty()) {
                        remoteStatus = "歌单「${playlist.title}」暂无可播曲目"
                    } else {
                        openInArchive(
                            tracks,
                            "custom:${playlist.platform.id}:pl:${playlist.id}",
                            playlist.title,
                            playlist.accountPlaylist,
                            switchTab = false,
                        )
                        onLoadAndPlayTrackIn(0, true, tracks)
                        onOpenDetailForPlayback()
                    }
                }
                album != null -> scope.launch {
                    val tracks = runCatching {
                        fetchAlbumTracksOf(album, neteaseClient, qqClient, kugouClient, bodianClient, sirenClient)
                    }.getOrDefault(emptyList())
                    if (tracks.isEmpty()) {
                        remoteStatus = "专辑「${album.title}」暂无可播曲目"
                    } else {
                        openInArchive(tracks, "custom:${album.platform.id}:album:${album.id}", album.title, switchTab = false)
                        onLoadAndPlayTrackIn(0, true, tracks)
                        onOpenDetailForPlayback()
                    }
                }
                track != null -> {
                    onPlayFromList(track, entryTracks)
                }
            }
        },
        onPlayEntry = { entry ->
            entry.playlist?.let { playlist ->
                scope.launch {
                    val tracks = fetchCollectionTracks(playlist)
                    if (tracks.isEmpty()) {
                        remoteStatus = "歌单「${playlist.title}」暂无可播曲目"
                    } else {
                        openInArchive(
                            tracks,
                            "custom:${playlist.platform.id}:pl:${playlist.id}",
                            playlist.title,
                            playlist.accountPlaylist,
                            switchTab = false,
                        )
                        onLoadAndPlayTrackIn(0, true, tracks)
                        onOpenDetailForPlayback()
                    }
                }
            }
        },
        favorite = DiscoverFavoriteState(
            enabled = PlaylistFavorite.supportsToggle(platform),
            favoritedIds = favoritedIds,
            failEvents = PlaylistFavorite.failEvents,
            onToggle = { entry ->
                val playlist = entry.playlist ?: return@DiscoverFavoriteState
                PlaylistFavorite.toggle(platform, playlist.id, entry.key, playlist.title)
            },
        ),
        onSelectTool = { tool ->
            when (tool.id) {
                "open" -> openInArchive(entryTracks, "custom:${platform.id}:discover:$selectedTab", title)
                "refresh" -> refreshSeed++
                "categories" -> categoryPicker = !categoryPicker
            }
        },
        onSelectCategory = { picked ->
            category = picked.id
            categoryPicker = false
        },
        onLoadMore = {
            scope.launch {
                if (remoteLoading || !remoteMore) return@launch
                remoteLoading = true
                val next = remotePage + 1
                val (list, hasMore) = runCatching { fetchRemotePage(selectedTab, next) }
                    .getOrElse { emptyList<DiscoverEntry>() to false }
                val merged = (remoteEntries + list).distinctBy { it.key }
                remoteEntries = merged.mapIndexed { index, item -> item.copy(index = index) }
                remoteMore = hasMore
                remotePage = next
                remoteLoading = false
            }
        },
    )
}

/**
 * 各平台的发现页标签：网易云九标签；QQ / 酷狗 / 波点给排行榜、雷达（榜单顶替）、我的歌单、收藏歌单与历史；
 * 塞壬与本地不需要登录，保持「全部档案 + 历史」。
 */
/**
 * 发现页首标签的数据源：
 * 各平台首标签均优先使用各自推荐歌单，为空时回退账号歌单 / 榜单列表，避免整页空白。
 */
internal fun discoverPlaylistsFor(
    platform: MusicPlatform,
    recommended: List<MusicPlaylistSummary>,
    accountPlaylists: List<MusicPlaylistSummary>,
    qqPlaylists: List<MusicPlaylistSummary>,
    kugouPlaylists: List<MusicPlaylistSummary>,
    bodianPlaylists: List<MusicPlaylistSummary>,
): List<MusicPlaylistSummary> = when (platform) {
    MusicPlatform.NETEASE -> recommended.ifEmpty { accountPlaylists }
    MusicPlatform.QQ -> qqPlaylists
    MusicPlatform.KUGOU -> kugouPlaylists
    MusicPlatform.BODIAN -> bodianPlaylists
    else -> emptyList()
}

/** 发现页标签页（按平台真实能力与术语适配；雷达歌单仅对网易云提供）。 */
internal fun discoverTabsFor(platform: MusicPlatform): List<DiscoverTab> = when (platform) {
    MusicPlatform.NETEASE -> listOf(
        DiscoverTab("playlists", "推荐歌单"),
        DiscoverTab("daily", "每日推荐"),
        DiscoverTab("radar", "雷达歌单"),
        DiscoverTab("charts", "排行榜"),
        DiscoverTab("albums", "新专辑"),
        DiscoverTab("categories", "分类歌单"),
        DiscoverTab("my", "我的歌单"),
        DiscoverTab("fav", "收藏歌单"),
        DiscoverTab("history", "历史"),
    )
    MusicPlatform.QQ -> listOf(
        DiscoverTab("playlists", "推荐歌单"),
        DiscoverTab("daily", "每日 30 首"),
        DiscoverTab("guess", "猜你喜欢"),
        DiscoverTab("new-songs", "新歌速递"),
        DiscoverTab("charts", "排行榜"),
        DiscoverTab("albums", "新专辑"),
        DiscoverTab("categories", "分类歌单"),
        DiscoverTab("my", "我的歌单"),
        DiscoverTab("fav", "收藏歌单"),
        DiscoverTab("history", "历史"),
    )
    MusicPlatform.KUGOU -> listOf(
        DiscoverTab("playlists", "推荐歌单"),
        DiscoverTab("daily", "每日推荐"),
        DiscoverTab("charts", "排行榜"),
        DiscoverTab("albums", "新专辑"),
        DiscoverTab("categories", "分类歌单"),
        DiscoverTab("my", "我的歌单"),
        DiscoverTab("fav", "收藏歌单"),
        DiscoverTab("history", "历史"),
    )
    MusicPlatform.BODIAN -> listOf(
        DiscoverTab("playlists", "推荐歌单"),
        DiscoverTab("daily", "每日推荐"),
        DiscoverTab("guess", "猜你想听"),
        DiscoverTab("charts", "排行榜"),
        DiscoverTab("categories", "分类歌单"),
        DiscoverTab("my", "我的歌单"),
        DiscoverTab("fav", "收藏歌单"),
        DiscoverTab("history", "历史"),
    )
    MusicPlatform.SIREN -> listOf(
        DiscoverTab("catalog", "全部曲目"),
        DiscoverTab("albums", "全部专辑"),
        DiscoverTab("history", "历史"),
    )
    MusicPlatform.LOCAL -> listOf(
        DiscoverTab("catalog", "本地音乐"),
        DiscoverTab("history", "历史"),
    )
}

/** 下载封面并按目标边长降采样；独立于根 composable，避免单方法字节码超限。 */
private fun centerOutDeltas(minDelta: Int, maxDelta: Int): IntArray {
    if (minDelta > maxDelta) return IntArray(0)
    val result = IntArray(maxDelta - minDelta + 1)
    var count = 0
    if (0 in minDelta..maxDelta) {
        result[count++] = 0
    }
    var dist = 1
    while (count < result.size) {
        if (dist in minDelta..maxDelta) result[count++] = dist
        if (-dist in minDelta..maxDelta) result[count++] = -dist
        dist++
    }
    return result
}

private suspend fun downloadCoverBitmap(client: OkHttpClient, url: String, maxDim: Int): Bitmap? =
    withContext(Dispatchers.IO) {
        runCatching {
            val bytes = client.newCall(Request.Builder().url(url).build()).execute().use { res ->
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

/** 搜索页签 UI 宿主。 */
@Composable
private fun SearchTabHost(
    colors: RhineColors,
    fonts: RhineFonts,
    settings: RhineAppSettings,
    searchQuery: String,
    searchType: SearchType,
    searchResult: SearchResult?,
    isSearchingOnline: Boolean,
    searchHistory: List<String>,
    historyStore: RhineHistoryStore,
    currentFallbackTracks: List<MusicTrack>,
    neteaseLikedKeys: Set<String>,
    supportsLibraryActions: Boolean,
    supportsComments: Boolean,
    cachedKeys: Set<String>,
    onCacheTrack: (MusicTrack) -> Unit,
    onQueryChange: (String) -> Unit,
    onSelectType: (SearchType) -> Unit,
    onApplyHistory: (String) -> Unit,
    onSearchHistory: (List<String>) -> Unit,
    onRunSearchPage: (String, SearchType, Int) -> Unit,
    onPlayFromList: (MusicTrack, List<MusicTrack>) -> Unit,
    onAlbumOpened: (MusicAlbum) -> Unit,
    onPlaylistOpened: (MusicPlaylistSummary) -> Unit,
    onArtistOpened: (MusicArtist) -> Unit,
    onLikeToggled: (MusicTrack) -> Unit,
    onPlaylistPickerTrack: (MusicTrack?) -> Unit,
    onRefreshUserPlaylists: () -> Unit,
    onCommentsOpened: (MusicTrack) -> Unit,
    suggest: (suspend (String) -> List<String>)? = null,
    browseCharts: List<DiscoverEntry> = emptyList(),
    browseCategories: List<SearchBrowseCategory> = emptyList(),
    activeBrowseCategory: SearchBrowseCategory? = null,
    browseCategoryPlaylists: List<DiscoverEntry> = emptyList(),
    browseCategoryPodcasts: List<DiscoverEntry> = emptyList(),
    browseLoading: Boolean = false,
    onSelectBrowseCategory: (SearchBrowseCategory?) -> Unit = {},
    scrollMemoryKey: String = "",
    wideModal: WideModalInfo? = null,
) {
    SearchScreen(
        colors = colors,
        fonts = fonts,
        wideModal = wideModal,
        platform = settings.platform,
        query = searchQuery,
        onQueryChange = { query -> onQueryChange(query) },
        searchType = searchType,
        onSelectType = { type -> onSelectType(type) },
        result = searchResult,
        isSearching = isSearchingOnline,
        history = searchHistory,
        onApplyHistory = { query -> onApplyHistory(query) },
        onClearHistory = {
            historyStore.clearSearch()
            onSearchHistory(historyStore.searchHistory())
        },
        fallbackTracks = currentFallbackTracks,
        likedKeys = neteaseLikedKeys,
        supportsLibraryActions = supportsLibraryActions,
        supportsComments = supportsComments,
        onRunSearch = { keyword, type -> onRunSearchPage(keyword, type, 1) },
        suggest = suggest,
        onLoadMore = {
            val q = searchQuery.trim()
            if (q.isNotEmpty()) {
                onRunSearchPage(q, searchType, (searchResult?.page ?: 1) + 1)
            }
        },
        onPlayTrack = { track ->
            val songs = searchResult?.takeIf { it.type == SearchType.SONG }?.tracks.orEmpty()
            val list = when {
                songs.any { it.cacheKey == track.cacheKey } -> songs
                currentFallbackTracks.any { it.cacheKey == track.cacheKey } -> currentFallbackTracks
                else -> listOf(track)
            }
            onPlayFromList(track, list)
        },
        onOpenAlbum = { album -> onAlbumOpened(album) },
        onOpenPlaylist = { pl -> onPlaylistOpened(pl) },
        favorite = DiscoverFavoriteState(
            enabled = PlaylistFavorite.supportsToggle(settings.platform),
            favoritedIds = PlaylistFavorite.favoritedIds.collectAsState().value,
            failEvents = PlaylistFavorite.failEvents,
            onToggle = { entry ->
                val playlist = entry.playlist ?: return@DiscoverFavoriteState
                PlaylistFavorite.toggle(settings.platform, playlist.id, entry.key, playlist.title)
            },
        ),
        onOpenArtist = { artist -> onArtistOpened(artist) },
        onToggleLike = { track -> onLikeToggled(track) },
        onAddToPlaylist = { track ->
            onPlaylistPickerTrack(track)
            onRefreshUserPlaylists()
        },
        onOpenComments = { track -> onCommentsOpened(track) },
        cachedKeys = cachedKeys,
        onCacheTrack = { track -> onCacheTrack(track) },
        browseCharts = browseCharts,
        browseCategories = browseCategories,
        activeBrowseCategory = activeBrowseCategory,
        browseCategoryPlaylists = browseCategoryPlaylists,
        browseCategoryPodcasts = browseCategoryPodcasts,
        browseLoading = browseLoading,
        onSelectBrowseCategory = onSelectBrowseCategory,
        scrollMemoryKey = scrollMemoryKey,
    )
}

/** 设置页签 UI 宿主。 */
@Composable
private fun SettingsTabHost(
    colors: RhineColors,
    fonts: RhineFonts,
    settings: RhineAppSettings,
    context: Context,
    activeAccountLabel: String,
    isPlatformLoggedIn: Boolean,
    fps: Int,
    renderWidth: Int,
    renderHeight: Int,
    heroCdCount: Int,
    cacheSummaryText: String,
    audioCacheBytes: Long,
    songCacheSummaryText: String,
    updateStatus: String,
    searchHistory: List<String>,
    playHistory: List<SessionTrack>,
    myPlaylists: List<MusicPlaylistSummary>,
    neteaseLikedIds: Set<String>,
    neteaseLikedTracks: List<MusicTrack>,
    onlineSearchResults: List<MusicTrack>,
    archiveTracks: List<MusicTrack>,
    settingsBanner: String,
    eapiOk: Boolean,
    scope: CoroutineScope,
    controller: OpticalSceneController,
    audioPlayer: RhineAudioPlayer,
    historyStore: RhineHistoryStore,
    coverCache: LruCache<String, Bitmap>,
    uiSounds: UiSoundFeedback,
    glViewRef: OpticalArchiveGlView?,
    neteaseClient: NeteaseApiClient,
    qqClient: QqMusicApiClient,
    kugouClient: KugouApiClient,
    bodianClient: BodianApiClient,
    systemDark: Boolean,
    onSettingsBanner: (String) -> Unit,
    onShowPlatformPicker: () -> Unit,
    onShowLoginOverlay: () -> Unit,
    onShowPlaylistManager: () -> Unit,
    onShowInitOverlay: () -> Unit,
    onShowSupportAuthorDialog: () -> Unit,
    onActiveNavTab: (MainNavTab) -> Unit,
    onSearchHistory: (List<String>) -> Unit,
    onPlayHistory: (List<SessionTrack>) -> Unit,
    onAudioCacheBytes: (Long) -> Unit,
    onOnlineSearchResults: (List<MusicTrack>) -> Unit,
    onNeteaseLikedIds: (Set<String>) -> Unit,
    onNeteaseLikedTracks: (List<MusicTrack>) -> Unit,
    onNeteaseUserPlaylists: (List<MusicPlaylistSummary>) -> Unit,
    onLogoutPlatform: () -> Unit,
    onUpdateSettings: ((RhineAppSettings) -> RhineAppSettings) -> Unit,
    onLoadPlatformData: (MusicPlatform) -> Unit,
    onStartQrFlow: (MusicPlatform) -> Unit,
    onStepVolumeAction: (Float) -> Unit,
    onCheckUpdate: (Boolean) -> Unit,
    onCheckProjectUpdate: (Boolean) -> Unit,
    projectUpdateStatusText: String,
    projectUpdateState: AppUpdateUiState,
    onDownloadProjectUpdate: (Boolean) -> Unit,
    onCancelProjectUpdateDownload: () -> Unit,
    onInstallProjectUpdate: () -> Unit,
    onRefreshCacheSummary: () -> Unit,
    onRefreshUserPlaylists: () -> Unit,
    onSelectSongCacheLimit: (Int) -> Unit,
    onOpenCachedSongs: () -> Unit,
    onImportLocalAudio: () -> Unit,
    onClearSongCache: () -> Unit,
    onStartArchiveHeightAdjust: () -> Unit = {},
    thirdLevelOpen: Boolean,
    wideModal: WideModalInfo? = null,
) {
    val renderScaleSteps = listOf(50, 60, 75, 85, 90, 100)
    val versionName = remember(context) {
        runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "V1.4"
        }.getOrDefault("V1.1.8")
    }
    SettingsScreen(
        colors = colors,
        fonts = fonts,
        wideModal = wideModal,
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
        songCacheSummaryText = songCacheSummaryText,
        updateStatusText = updateStatus,
        projectUpdateStatusText = projectUpdateStatusText,
        projectUpdateState = projectUpdateState,
        searchHistoryCount = searchHistory.size,
        playHistoryCount = playHistory.size,
        playlistCount = myPlaylists.size,
        eapiOk = eapiOk,
        loadedTrackCount = archiveTracks.size,
        versionLabel = versionName,
        statusBanner = settingsBanner,
        thirdLevelOpen = thirdLevelOpen,
        callbacks = SettingsCallbacks(
            onOpenPlatformPicker = { onShowPlatformPicker() },
            onOpenLogin = {
                onShowLoginOverlay()
                onStartQrFlow(settings.platform)
            },
            onLogout = { onLogoutPlatform() },
            onOpenPlaylistManager = {
                onRefreshUserPlaylists()
                onShowPlaylistManager()
                uiSounds.playSurfaceOpen()
            },
            onSelectQuality = { next ->
                onUpdateSettings { it.copy(soundQuality = next) }
            },
            onSelectAudioOutputPolicy = { next ->
                onUpdateSettings { it.copy(audioOutputPolicy = next) }
                // 音频汇在播放器创建时定型：重建播放器并续播，不用重启应用。
                RhineMediaService.requestOutputPolicyRebuild()
                onSettingsBanner("输出格式已切换为「${next.label}」")
            },
            onSelectAudioEngineMode = { next ->
                onUpdateSettings { it.copy(audioEngineMode = next) }
                RhineMediaService.applyDspState(next == AudioEngineMode.RHINE_DSP, settings.dspConfig)
                if (next == AudioEngineMode.RHINE_DSP) {
                    onShowSupportAuthorDialog()
                    onSettingsBanner("已启用自研声学引擎（Rhine DSP）")
                } else {
                    onSettingsBanner("已切换回默认音频链路（Media3）")
                }
            },
            onUpdateDspConfig = { transform ->
                val nextDsp = transform(settings.dspConfig)
                onUpdateSettings { it.copy(dspConfig = nextDsp) }
                RhineMediaService.applyDspState(settings.audioEngineMode == AudioEngineMode.RHINE_DSP, nextDsp)
            },
            onResetDspConfig = {
                val reset = DspConfig()
                onUpdateSettings { it.copy(dspConfig = reset) }
                RhineMediaService.applyDspState(settings.audioEngineMode == AudioEngineMode.RHINE_DSP, reset)
                onSettingsBanner("声学调音参数已重置为平直默认")
            },
            onSelectAlternateSource = { enabled ->
                onUpdateSettings { it.copy(alternateSource = enabled) }
            },
            onSelectPlaybackFailurePolicy = { policy ->
                onUpdateSettings { it.copy(playbackFailurePolicy = policy) }
            },
            onSelectSinglePlayMode = { next ->
                onUpdateSettings { it.copy(singlePlayMode = next) }
            },
            onSelectDetailAutoplay = { enabled ->
                onUpdateSettings { it.copy(detailAutoplay = enabled) }
            },
            onSelectKeepListOnSwitch = { enabled ->
                onUpdateSettings { it.copy(keepListOnSwitch = enabled) }
            },
            onStepVolume = { delta -> onStepVolumeAction(delta / 100f) },
            onSelectLyricsTranslation = { enabled ->
                onUpdateSettings { it.copy(lyricsTranslation = enabled) }
            },
            onSelectLyricsWordHighlight = { enabled ->
                onUpdateSettings { it.copy(lyricsWordHighlight = enabled) }
            },
            onSelectUiSounds = { enabled ->
                onUpdateSettings { it.copy(uiSounds = enabled) }
            },
            onSelectShowLiked = { enabled -> onUpdateSettings { it.copy(showLikedTab = enabled) } },
            onSelectLane2 = { next ->
                onUpdateSettings { it.copy(lane2Mode = next) }
            },
            onSelectLane3 = { next ->
                onUpdateSettings { it.copy(lane3Mode = next) }
            },
            onSelectShowAlbums = { enabled -> onUpdateSettings { it.copy(showAlbumsTab = enabled) } },
            onSelectSearchSlot = { mode -> onUpdateSettings { it.copy(searchSlotMode = mode) } },
            onSelectArchiveTrackLoop = { enabled ->
                onUpdateSettings { it.copy(archiveTrackLoop = enabled) }
                onSettingsBanner(if (enabled) "资料库歌曲滚动：首尾循环" else "资料库歌曲滚动：滑到底停住")
            },
            onStartArchiveHeightAdjust = onStartArchiveHeightAdjust,
            onSelectAutoCollectionOverview = { enabled ->
                onUpdateSettings { it.copy(autoCollectionOverview = enabled) }
                onSettingsBanner(if (enabled) "进入歌单/专辑目录时自动打开选择专辑" else "选择专辑改为手动切换")
            },
            onSelectThemeMode = { nextMode ->
                val nextDark = when (nextMode) {
                    ThemeMode.SYSTEM -> systemDark
                    ThemeMode.DARK -> true
                    ThemeMode.LIGHT -> false
                }
                onUpdateSettings { it.copy(themeMode = nextMode, isDark = nextDark) }
            },
            onSelectArchiveTheme = { next ->
                onUpdateSettings { it.copy(archiveTheme = next) }
                onSettingsBanner("归档主题已切换为「${next.label}」")
            },
            onStepGlassBoxTransparency = { delta ->
                val nextVal = (settings.glassBoxTransparencyPercent + delta).coerceIn(0, 100)
                onUpdateSettings { it.copy(glassBoxTransparencyPercent = nextVal) }
                onSettingsBanner("CD 盒透明度已调整为 $nextVal%")
            },
            onSelectSpineTitle = { enabled ->
                onUpdateSettings { it.copy(spineTitle = enabled) }
            },
            onStepArchiveMask = { delta ->
                val nextVal = (settings.archiveMaskPercent + delta).coerceIn(0, 100)
                onUpdateSettings { it.copy(archiveMaskPercent = nextVal) }
            },
            onSelectStartupAnimation = { enabled ->
                onUpdateSettings { it.copy(startupAnimation = enabled) }
            },
            onSelectBootAnimationStyle = { next ->
                onUpdateSettings { it.copy(bootAnimationStyle = next, bootSkipCount = 0) }
                onSettingsBanner("开屏动画已切换为「${next.label}」")
            },
            onReplayInit = {
                onActiveNavTab(MainNavTab.ARCHIVE)
                // 浮层正在播时 showInitOverlay 不变，LaunchedEffect 不会重跑，这里直接重置时间轴。
                controller.startBoot(settings.bootAnimationStyle)
                onShowInitOverlay()
            },
            onSelectVsync = { enabled ->
                onUpdateSettings { it.copy(vsyncEnabled = enabled) }
            },
            onStepRenderScale = { dir ->
                val curIdx = renderScaleSteps.indexOfFirst { it == settings.renderScalePercent }
                    .let { if (it >= 0) it else 3 }
                val nextScale = renderScaleSteps[(curIdx + dir).coerceIn(0, renderScaleSteps.lastIndex)]
                onUpdateSettings { it.copy(renderScalePercent = nextScale) }
            },
            onSelectDynamicResolution = { enabled ->
                onUpdateSettings { it.copy(dynamicResolution = enabled) }
            },
            onSelectDynamicResolutionPercent = { percent ->
                onUpdateSettings { it.copy(dynamicResolutionPercent = percent) }
                onSettingsBanner("可变分辨率运动档：$percent%")
            },
            onSelectAaMode = { next ->
                onUpdateSettings { it.copy(aaMode = next) }
            },
            onStepAaScale = { delta ->
                val nextScale = (settings.aaScalePercent + delta).coerceIn(100, 200)
                onUpdateSettings { it.copy(aaScalePercent = nextScale) }
            },
            onStepFsrSharpness = { delta ->
                val next = (settings.fsrSharpnessPercent + delta).coerceIn(0, 100)
                onUpdateSettings { it.copy(fsrSharpnessPercent = next) }
            },
            onSelectCdDetailScope = { next ->
                onUpdateSettings { it.copy(cdDetailScope = next) }
                onSettingsBanner("CD 细节视野已切换：${next.label}")
            },
            onSelectMotionMode = { next ->
                onUpdateSettings { it.copy(motionMode = next) }
            },
            onChangeAnimationSpeed = { next ->
                val normalized = AnimationSpeed.normalize(next)
                onUpdateSettings { it.copy(animationSpeed = normalized) }
            },
            onChangeCdRotationSpeed = { next ->
                val normalized = AnimationSpeed.normalize(next)
                onUpdateSettings { it.copy(cdRotationSpeed = normalized) }
            },
            onChangeCdBreathingAmplitude = { next ->
                val normalized = RhineAppSettings.normalizeCdBreathingAmplitudePercent(next)
                onUpdateSettings { it.copy(cdBreathingAmplitudePercent = normalized) }
            },
            onSelectDiscRotation = { enabled ->
                onUpdateSettings { it.copy(discRotation = enabled) }
            },
            onClearCache = {
                coverCache.evictAll()
                glViewRef?.renderer?.clearCoverTextures()
                glViewRef?.renderer?.clearLabelTextures()
                context.cacheDir?.listFiles()
                    ?.filter { it.name != "audio" && it.name != "lyrics" }
                    ?.forEach { it.deleteRecursively() }
                onRefreshCacheSummary()
                onSettingsBanner("已清理封面与标签纹理及磁盘临时缓存")
            },
            onSelectAudioCacheLimit = { next ->
                onUpdateSettings { it.copy(audioCacheLimitMb = next) }
                onSettingsBanner(if (next <= 0) "音频缓存已关闭" else "音频缓存上限 $next MiB")
            },
            onClearAudioCache = {
                scope.launch {
                    audioPlayer.clearAudioCache()
                    onAudioCacheBytes(audioPlayer.audioCacheBytes())
                    onSettingsBanner("已清除音频缓存")
                }
            },
            onSelectSongCacheLimit = { next -> onSelectSongCacheLimit(next) },
            onOpenCachedSongs = { onOpenCachedSongs() },
            onImportLocalAudio = { onImportLocalAudio() },
            onClearSongCache = { onClearSongCache() },
            onClearSearchHistory = {
                historyStore.clearSearch()
                onSearchHistory(historyStore.searchHistory())
                onOnlineSearchResults(emptyList())
                onSettingsBanner("已清空搜索历史")
            },
            onClearPlayHistory = {
                historyStore.clearPlay()
                onPlayHistory(historyStore.playHistory())
                onSettingsBanner("已清空播放历史")
            },
            onSelectPerformanceHud = { enabled ->
                onUpdateSettings { it.copy(showPerformanceHud = enabled) }
            },
            onSelectRenderProfiling = { enabled ->
                onUpdateSettings { it.copy(renderProfiling = enabled) }
            },
            onRestoreDefaults = {
                val restored = settings.restoredDefaults()
                onUpdateSettings { restored }
                onSettingsBanner("已恢复默认终端与渲染设置（登录状态已保留）")
            },
            onSelectCheckUpdate = { enabled ->
                onUpdateSettings { it.copy(checkUpdateOnStartup = enabled) }
            },
            onCheckUpdateNow = { onCheckUpdate(false) },
            onCheckProjectUpdateNow = { onCheckProjectUpdate(false) },
            onDownloadProjectUpdate = onDownloadProjectUpdate,
            onCancelProjectUpdateDownload = onCancelProjectUpdateDownload,
            onInstallProjectUpdate = onInstallProjectUpdate,
            onSelectPlaylistTrackOrder = { order ->
                onUpdateSettings { it.copy(playlistTrackOrder = order) }
            },
            onUiScale = { fraction ->
                onUpdateSettings { it.copy(uiScalePercent = (70 + fraction * 80).roundToInt().coerceIn(70, 150)) }
            },
            onSelectAutoRotate = { enabled ->
                onUpdateSettings { it.copy(autoRotate = enabled) }
                onSettingsBanner(
                    if (enabled) "横竖屏自动旋转已开启（跟随手机系统自动旋转）" else "已关闭自动旋转并锁定竖屏",
                )
            },
            onSelectArchiveAtlasHighRes = { high ->
                onUpdateSettings { it.copy(archiveAtlasHighRes = high) }
            },
        ),
    )
}

/** 底部播放条与导航栏 UI 宿主。 */
@Composable
private fun BottomPlayerHost(
    colors: RhineColors,
    fonts: RhineFonts,
    currentTrackTitle: String,
    currentTrackSubtitle: String,
    currentCoverBmp: Bitmap?,
    isPlaying: Boolean,
    activeNavTab: MainNavTab,
    selectedIdx: Int,
    controller: OpticalSceneController,
    audioPlayer: RhineAudioPlayer,
    positionMs: Long = 0L,
    durationMs: Long,
    onDetailTargetPlaying: (Boolean) -> Unit,
    onAlignArchiveToPlaying: () -> Unit,
    onIsDetail: (Boolean) -> Unit,
    onBeforeOpenDetail: () -> Unit = {},
    onShowQueue: () -> Unit,
    onActiveNavTab: (MainNavTab) -> Unit,
    onLoadAndPlayTrack: (Int, Boolean) -> Unit,
    onStepPlayback: (Int) -> Unit,
) {
    BottomPlayerAndNav(
        colors = colors,
        fonts = fonts,
        currentTitle = currentTrackTitle,
        currentSubtitle = currentTrackSubtitle,
        currentCover = currentCoverBmp,
        isPlaying = isPlaying,
        activeNavTab = activeNavTab,
        positionMs = positionMs,
        durationMs = durationMs,
        onOpenDetail = {
            onBeforeOpenDetail()
            onDetailTargetPlaying(true)
            // 对齐当前栏到正在播放的曲目；对不上就切回它的播放队列，避免序号 / 3D 唱片指向别的歌。
            onAlignArchiveToPlaying()
            onIsDetail(true)
            controller.targetDetailMode = true
        },
        onTogglePlay = {
            if (audioPlayer.isPlaying) {
                audioPlayer.togglePlayPause()
            } else if (currentTrackTitle == "等待音轨" || durationMs == 0L) {
                onLoadAndPlayTrack(selectedIdx, true)
            } else {
                audioPlayer.togglePlayPause()
            }
        },
        onNext = { onStepPlayback(1) },
        onOpenQueue = { onShowQueue() },
        onSelectNavTab = { navTab -> onActiveNavTab(navTab) },
    )
}

/** 横屏通栏播放条宿主（原项目 wide PlayerBar）。 */
@Composable
private fun WidePlayerBarHost(
    colors: RhineColors,
    fonts: RhineFonts,
    stage: WideStage,
    currentTrackTitle: String,
    currentTrackSubtitle: String,
    currentCoverBmp: Bitmap?,
    isPlaying: Boolean,
    playbackLoading: Boolean,
    positionMs: Long,
    durationMs: Long,
    currentTrack: MusicTrack?,
    isLiked: Boolean,
    playbackMode: PlaybackMode,
    statusText: String,
    selectedIdx: Int,
    audioPlayer: RhineAudioPlayer,
    controller: OpticalSceneController,
    onOpenLyrics: () -> Unit,
    onShowQueue: () -> Unit,
    onDetailTargetPlaying: (Boolean) -> Unit,
    onAlignArchiveToPlaying: () -> Unit,
    onIsDetail: (Boolean) -> Unit,
    onBeforeOpenDetail: () -> Unit = {},
    onLoadAndPlayTrack: (Int, Boolean) -> Unit,
    onStepPlayback: (Int) -> Unit,
    onPositionMs: (Long) -> Unit,
    onPlaybackMode: (PlaybackMode) -> Unit,
    onToggleLike: (MusicTrack) -> Unit,
) {
    WidePlayerBar(
        colors = colors,
        fonts = fonts,
        stage = stage,
        title = currentTrackTitle,
        subtitle = currentTrackSubtitle,
        cover = currentCoverBmp,
        isPlaying = isPlaying,
        isLoading = playbackLoading,
        positionMs = positionMs,
        durationMs = durationMs,
        isLiked = isLiked,
        playbackMode = playbackMode,
        statusText = statusText,
        onOpenDetail = {
            onBeforeOpenDetail()
            onDetailTargetPlaying(true)
            onAlignArchiveToPlaying()
            onIsDetail(true)
            controller.targetDetailMode = true
        },
        onOpenLyrics = onOpenLyrics,
        onPrev = { onStepPlayback(-1) },
        onTogglePlay = {
            if (audioPlayer.isPlaying) {
                audioPlayer.togglePlayPause()
            } else if (currentTrackTitle == "等待音轨" || durationMs == 0L) {
                onLoadAndPlayTrack(selectedIdx, true)
            } else {
                audioPlayer.togglePlayPause()
            }
        },
        onNext = { onStepPlayback(1) },
        onCycleMode = { onPlaybackMode(playbackMode.next()) },
        onToggleLike = { currentTrack?.let(onToggleLike) },
        onOpenQueue = onShowQueue,
        onSeekTo = { ms ->
            audioPlayer.seekTo(ms)
            onPositionMs(ms)
        },
    )
}

/** 歌词页 UI 宿主。 */
@Composable
private fun LyricsPageHost(
    colors: RhineColors,
    fonts: RhineFonts,
    currentPlayingTrack: MusicTrack?,
    detailTrack: MusicTrack?,
    currentCoverBmp: Bitmap?,
    currentTrackTitle: String,
    displayLyrics: LyricDocument,
    lyricDocKey: Any?,
    settings: RhineAppSettings,
    positionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    playbackLoading: Boolean,
    neteaseLikedKeys: Set<String>,
    supportsLibraryActions: Boolean,
    currentQualityTag: String,
    playbackMode: PlaybackMode,
    lyricMessage: String?,
    lyricOffsetMs: Long,
    audioPlayer: RhineAudioPlayer,
    detailIdx: Int,
    uiSounds: UiSoundFeedback,
    onLoadAndPlayTrack: (Int, Boolean) -> Unit,
    onStepPlayback: (Int) -> Unit,
    onPositionMs: (Long) -> Unit,
    onToggleLikeTrack: (MusicTrack) -> Unit,
    likeFailEvents: SharedFlow<Unit>,
    onPlaybackMode: (PlaybackMode) -> Unit,
    onShowQueue: () -> Unit,
    onAdjustLyricOffset: (Long) -> Unit,
    onRefetchLyrics: () -> Unit,
    onShowLyricsPage: (Boolean) -> Unit,
    wideDrawChrome: Boolean = false,
) {
    val lyricsTrack = currentPlayingTrack ?: detailTrack
    LyricsPage(
        colors = colors,
        fonts = fonts,
        track = lyricsTrack,
        cover = currentCoverBmp,
        lyrics = displayLyrics,
        documentKey = lyricDocKey,
        showTranslation = settings.lyricsTranslation,
        showWordHighlight = settings.lyricsWordHighlight,
        positionMs = positionMs,
        durationMs = durationMs,
        isPlaying = isPlaying,
        isLoading = playbackLoading,
        isLiked = lyricsTrack != null &&
            neteaseLikedKeys.contains("${lyricsTrack.platform.id}:${lyricsTrack.id}"),
        canLike = true,
        qualityTag = currentQualityTag,
        playbackMode = playbackMode,
        lyricMessage = lyricMessage,
        lyricSourceLabel = null,
        lyricOffsetMs = lyricOffsetMs,
        onClose = { onShowLyricsPage(false) },
        onTogglePlay = {
            if (audioPlayer.isPlaying) {
                audioPlayer.togglePlayPause()
            } else if (currentTrackTitle == "等待音轨" || durationMs == 0L) {
                onLoadAndPlayTrack(detailIdx.coerceAtLeast(0), true)
            } else {
                audioPlayer.togglePlayPause()
            }
        },
        onPrev = { onStepPlayback(-1) },
        onNext = { onStepPlayback(1) },
        onSeekTo = { ms ->
            audioPlayer.seekTo(ms)
            onPositionMs(ms)
        },
        onToggleLike = { lyricsTrack?.let { track -> onToggleLikeTrack(track) } },
        likeFailEvents = likeFailEvents,
        onCycleMode = { onPlaybackMode(playbackMode.next()) },
        onOpenQueue = {
            onShowQueue()
            uiSounds.playSurfaceOpen()
        },
        onAdjustOffset = { delta -> onAdjustLyricOffset(delta) },
        onResetOffset = { onAdjustLyricOffset(-lyricOffsetMs) },
        onRefetchLyrics = { onRefetchLyrics() },
        onCycleLyricSource = {},
        wideDrawChrome = wideDrawChrome,
    )
}

/** 播放队列浮层 UI 宿主。 */
@Composable
private fun QueueOverlayHost(
    colors: RhineColors,
    fonts: RhineFonts,
    archiveTracks: List<MusicTrack>,
    selectedIdx: Int,
    playbackMode: PlaybackMode,
    controller: OpticalSceneController,
    onPlaybackMode: (PlaybackMode) -> Unit,
    onSelectedIdx: (Int) -> Unit,
    onLoadAndPlayTrack: (Int, Boolean) -> Unit,
    onShowQueue: (Boolean) -> Unit,
    onOpenFromOtherPage: () -> Unit = {},
    onRemoveFromQueue: (Int) -> Unit,
    onMoveTrack: (Int, Int) -> Unit = { _, _ -> },
) {
    val queueSource = PlaylistFavorite.queueSource.collectAsState().value
    val favoritedIds = PlaylistFavorite.favoritedIds.collectAsState().value
    QueueOverlay(
        colors = colors,
        fonts = fonts,
        tracks = archiveTracks,
        queueSource = queueSource,
        favorite = DiscoverFavoriteState(
            // 队列浮层里的收藏目标就是当前队列来源歌单；没有来源时不给入口。
            enabled = queueSource?.let { PlaylistFavorite.supportsToggle(it.platform) } ?: false,
            favoritedIds = favoritedIds,
            failEvents = PlaylistFavorite.failEvents,
            onToggle = { entry ->
                val playlist = entry.playlist ?: return@DiscoverFavoriteState
                PlaylistFavorite.toggle(playlist.platform, playlist.id, entry.key, playlist.title)
            },
        ),
        selectedIdx = selectedIdx,
        playbackMode = playbackMode,
        onCycleMode = { onPlaybackMode(playbackMode.next()) },
        onJumpToTrack = { idx ->
            onSelectedIdx(idx)
            controller.selectTrack(idx)
            onLoadAndPlayTrack(idx, true)
            onShowQueue(false)
            onOpenFromOtherPage()
        },
        onRemoveTrack = { idx -> onRemoveFromQueue(idx) },
        onMoveTrack = onMoveTrack,
        onClose = { onShowQueue(false) },
    )
}

/** 评论浮层 UI 宿主。 */
@Composable
private fun CommentsOverlayHost(
    colors: RhineColors,
    fonts: RhineFonts,
    commentsTrack: MusicTrack?,
    comments: List<MusicComment>,
    commentsLoading: Boolean,
    commentsHot: Boolean,
    commentsHasMore: Boolean,
    commentsPage: Int,
    uiSounds: UiSoundFeedback,
    onCommentsHot: (Boolean) -> Unit,
    onComments: (List<MusicComment>) -> Unit,
    onLoadComments: (Int) -> Unit,
    onShowComments: (Boolean) -> Unit,
    commentReplies: Map<String, List<MusicComment>> = emptyMap(),
    onLoadReplies: ((String) -> Unit)? = null,
) {
    CommentsOverlay(
        colors = colors,
        fonts = fonts,
        trackTitle = commentsTrack?.title.orEmpty(),
        comments = comments,
        isLoading = commentsLoading,
        hotSort = commentsHot,
        hasMore = commentsHasMore,
        onToggleSort = {
            onCommentsHot(!commentsHot)
            onComments(emptyList())
            onLoadComments(1)
        },
        onLoadMore = { onLoadComments(commentsPage + 1) },
        replies = commentReplies,
        onLoadReplies = onLoadReplies,
        onClose = {
            onShowComments(false)
            uiSounds.playSurfaceClose()
        },
    )
}

/** 歌单选择浮层 UI 宿主。 */
@Composable
private fun PlaylistPickerHost(
    colors: RhineColors,
    fonts: RhineFonts,
    pickTrack: MusicTrack,
    myPlaylists: List<MusicPlaylistSummary>,
    playlistBusy: Boolean,
    uiSounds: UiSoundFeedback,
    onAddTrackToPlaylist: (MusicPlaylistSummary, MusicTrack) -> Unit,
    onPlaylistPickerTrack: (MusicTrack?) -> Unit,
    onCreatePlaylist: (String) -> Unit,
) {
    PlaylistPickerOverlay(
        colors = colors,
        fonts = fonts,
        trackTitle = pickTrack.title,
        // 只列可写的歌单：收藏副本 / 公开歌单选了也加不进去。
        playlists = myPlaylists.filter { it.accountPlaylist },
        isBusy = playlistBusy,
        onSelect = { pl ->
            onAddTrackToPlaylist(pl, pickTrack)
            onPlaylistPickerTrack(null)
        },
        onCreate = { name -> onCreatePlaylist(name) },
        onClose = {
            onPlaylistPickerTrack(null)
            uiSounds.playSurfaceClose()
        },
    )
}

/** 歌单管理浮层 UI 宿主。 */
@Composable
private fun PlaylistManagerHost(
    colors: RhineColors,
    fonts: RhineFonts,
    myPlaylists: List<MusicPlaylistSummary>,
    playlistBusy: Boolean,
    uiSounds: UiSoundFeedback,
    onShowPlaylistManager: (Boolean) -> Unit,
    onOpenPlaylist: (MusicPlaylistSummary) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onRenamePlaylist: (MusicPlaylistSummary, String) -> Unit,
    onDeletePlaylist: (MusicPlaylistSummary) -> Unit,
) {
    PlaylistManagerOverlay(
        colors = colors,
        fonts = fonts,
        playlists = myPlaylists,
        isBusy = playlistBusy,
        onOpen = { pl ->
            onShowPlaylistManager(false)
            onOpenPlaylist(pl)
        },
        onCreate = { name -> onCreatePlaylist(name) },
        onRename = { pl, name -> onRenamePlaylist(pl, name) },
        onDelete = { pl -> onDeletePlaylist(pl) },
        onClose = {
            onShowPlaylistManager(false)
            uiSounds.playSurfaceClose()
        },
    )
}

/** 歌手浮层 UI 宿主。 */
@Composable
private fun ArtistOverlayHost(
    colors: RhineColors,
    fonts: RhineFonts,
    artist: MusicArtist,
    artistSongs: List<MusicTrack>,
    artistAlbums: List<MusicAlbum>,
    artistLoading: Boolean,
    artistHasMoreSongs: Boolean,
    artistHasMoreAlbums: Boolean,
    uiSounds: UiSoundFeedback,
    onPlayFromList: (MusicTrack, List<MusicTrack>) -> Unit,
    onCacheAll: () -> Unit,
    onArtistOverlay: (MusicArtist?) -> Unit,
    onAlbumOpened: (MusicAlbum) -> Unit,
    onLoadMoreArtistSongs: () -> Unit,
    onLoadMoreArtistAlbums: () -> Unit,
) {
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
            artistSongs.firstOrNull()?.let { track -> onPlayFromList(track, artistSongs) }
        },
        onCacheAll = onCacheAll,
        onPlayTrack = { idx ->
            artistSongs.getOrNull(idx)?.let { track -> onPlayFromList(track, artistSongs) }
        },
        onOpenAlbum = { album ->
            onArtistOverlay(null)
            onAlbumOpened(album)
        },
        onLoadMoreSongs = { onLoadMoreArtistSongs() },
        onLoadMoreAlbums = { onLoadMoreArtistAlbums() },
        onClose = {
            onArtistOverlay(null)
            uiSounds.playSurfaceClose()
        },
    )
}

/** 专辑浮层 UI 宿主。 */
@Composable
private fun AlbumOverlayHost(
    colors: RhineColors,
    fonts: RhineFonts,
    album: MusicAlbum,
    albumTracks: List<MusicTrack>,
    albumLoading: Boolean,
    uiSounds: UiSoundFeedback,
    onPlayFromList: (MusicTrack, List<MusicTrack>) -> Unit,
    onCacheAll: () -> Unit,
    onAlbumOverlay: (MusicAlbum?) -> Unit,
) {
    AlbumOverlay(
        colors = colors,
        fonts = fonts,
        album = album,
        tracks = albumTracks,
        isLoading = albumLoading,
        onPlayAll = {
            albumTracks.firstOrNull()?.let { track -> onPlayFromList(track, albumTracks) }
        },
        onCacheAll = onCacheAll,
        onPlayTrack = { idx ->
            albumTracks.getOrNull(idx)?.let { track -> onPlayFromList(track, albumTracks) }
        },
        onClose = {
            onAlbumOverlay(null)
            uiSounds.playSurfaceClose()
        },
    )
}

/** 平台切换浮层 UI 宿主。 */
@Composable
private fun PlatformPickerHost(
    colors: RhineColors,
    fonts: RhineFonts,
    settings: RhineAppSettings,
    activeArchiveKey: ArchiveSlotKey,
    controller: OpticalSceneController,
    onShowPlatformPicker: (Boolean) -> Unit,
    onCloseCustomColumn: () -> Unit,
    onOnlineSearchResults: (List<MusicTrack>) -> Unit,
    onActiveArchiveKey: (ArchiveSlotKey) -> Unit,
    onUpdateSettings: ((RhineAppSettings) -> RhineAppSettings) -> Unit,
    onSelectedIdx: (Int) -> Unit,
    onLoadPlatformData: (MusicPlatform) -> Unit,
    onResetForPlatformSwitch: () -> Unit,
) {
    PlatformPickerOverlay(
        colors = colors,
        fonts = fonts,
        currentPlatform = settings.platform,
        onSelectPlatform = { targetPlatform ->
            onShowPlatformPicker(false)
            if (targetPlatform != settings.platform) {
                onResetForPlatformSwitch()
                onUpdateSettings { it.copy(platform = targetPlatform) }
                onSelectedIdx(0)
                controller.selectTrack(0)
                onLoadPlatformData(targetPlatform)
            }
        },
        onClose = { onShowPlatformPicker(false) },
    )
}

/** 平台登录浮层 UI 宿主。 */
@Composable
private fun LoginOverlayHost(
    colors: RhineColors,
    fonts: RhineFonts,
    settings: RhineAppSettings,
    qrBitmap: Bitmap?,
    qrStatusText: String,
    scope: CoroutineScope,
    neteaseClient: NeteaseApiClient,
    qqClient: QqMusicApiClient,
    kugouClient: KugouApiClient,
    bodianClient: BodianApiClient,
    onUpdateSettings: ((RhineAppSettings) -> RhineAppSettings) -> Unit,
    onShowLoginOverlay: (Boolean) -> Unit,
    onLoadPlatformData: (MusicPlatform) -> Unit,
    onQrStatusText: (String) -> Unit,
    onStartQrFlow: (MusicPlatform) -> Unit,
) {
    val plat = settings.platform
    /** 目前只有网易云与酷狗实现了账号密码 / 验证码登录。 */
    val supportsDirectLogin = plat == MusicPlatform.NETEASE || plat == MusicPlatform.KUGOU
    var busy by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<LoginFeedback?>(null) }
    var smsCooldown by remember { mutableIntStateOf(0) }

    LaunchedEffect(smsCooldown) {
        if (smsCooldown > 0) {
            delay(1000)
            smsCooldown -= 1
        }
    }

    /** 登录成功：落库凭据 → 浮层显示成功文案 → 稍后自动关闭并刷新数据；失败只显示红字。 */
    fun applyLoginResult(result: PlatformLoginResult) {
        if (!result.ok) {
            feedback = LoginFeedback(result.message, isError = true)
            onQrStatusText(result.message)
            return
        }
        feedback = LoginFeedback(result.message, isError = false)
        scope.launch {
            when (plat) {
                MusicPlatform.NETEASE -> {
                    neteaseClient.setCookieString(result.credential)
                    val account = runCatching { neteaseClient.fetchAccount() }.getOrNull()
                    onUpdateSettings { it.copy(neteaseCookie = result.credential, neteaseAccount = account) }
                }
                MusicPlatform.KUGOU -> onUpdateSettings { it.copy(kugouCookie = result.credential) }
                else -> Unit
            }
            delay(1200)
            onShowLoginOverlay(false)
            onLoadPlatformData(plat)
        }
    }

    PlatformLoginOverlay(
        colors = colors,
        fonts = fonts,
        platform = plat,
        qrBitmap = qrBitmap,
        statusText = qrStatusText,
        feedback = feedback,
        busy = busy,
        supportsPassword = supportsDirectLogin,
        supportsSms = supportsDirectLogin,
        smsCooldownSeconds = smsCooldown,
        onRefreshQr = { onStartQrFlow(plat) },
        onPasswordLogin = { account, password ->
            if (!busy) {
                scope.launch {
                    busy = true
                    feedback = null
                    val result = when (plat) {
                        MusicPlatform.NETEASE -> neteaseClient.loginWithPassword(account, password)
                        MusicPlatform.KUGOU -> kugouClient.loginWithPassword(account, password)
                        else -> PlatformLoginResult(false, "当前平台暂不支持密码登录")
                    }
                    applyLoginResult(result)
                    busy = false
                }
            }
        },
        onSendSms = { mobile ->
            if (!busy) {
                scope.launch {
                    busy = true
                    feedback = null
                    val result = when (plat) {
                        MusicPlatform.NETEASE -> neteaseClient.sendLoginSms(mobile)
                        MusicPlatform.KUGOU -> kugouClient.sendLoginSms(mobile)
                        else -> PlatformLoginResult(false, "当前平台暂不支持验证码登录")
                    }
                    if (result.ok) smsCooldown = 60
                    feedback = LoginFeedback(result.message, isError = !result.ok)
                    busy = false
                }
            }
        },
        onSmsLogin = { mobile, code ->
            if (!busy) {
                scope.launch {
                    busy = true
                    feedback = null
                    val result = when (plat) {
                        MusicPlatform.NETEASE -> neteaseClient.loginWithSms(mobile, code)
                        MusicPlatform.KUGOU -> kugouClient.loginWithSms(mobile, code)
                        else -> PlatformLoginResult(false, "当前平台暂不支持验证码登录")
                    }
                    applyLoginResult(result)
                    busy = false
                }
            }
        },
        onImportCookie = { rawCookie ->
            scope.launch {
                val plat = settings.platform
                when (plat) {
                    MusicPlatform.NETEASE -> {
                        neteaseClient.setCookieString(rawCookie)
                        val acc = runCatching { neteaseClient.fetchAccount() }.getOrNull()
                        if (acc != null) {
                            onUpdateSettings { it.copy(neteaseCookie = rawCookie, neteaseAccount = acc) }
                            onShowLoginOverlay(false)
                            onLoadPlatformData(plat)
                        } else {
                            onQrStatusText("Cookie 校验失败，请检查 MUSIC_U")
                        }
                    }
                    MusicPlatform.QQ -> {
                        qqClient.setCredentialCookie(rawCookie)
                        if (qqClient.hasCredential()) {
                            onUpdateSettings { it.copy(qqCookie = rawCookie) }
                            onShowLoginOverlay(false)
                            onLoadPlatformData(plat)
                        } else {
                            onQrStatusText("请包含 uin 与 qm_keyst")
                        }
                    }
                    MusicPlatform.KUGOU -> {
                        kugouClient.setCredentialCookie(rawCookie)
                        if (kugouClient.hasCredential()) {
                            onUpdateSettings { it.copy(kugouCookie = rawCookie) }
                            onShowLoginOverlay(false)
                            onLoadPlatformData(plat)
                        } else {
                            onQrStatusText("请包含 userid 与 token")
                        }
                    }
                    MusicPlatform.BODIAN -> {
                        bodianClient.setCredentialString(rawCookie)
                        if (bodianClient.hasCredential()) {
                            onUpdateSettings { it.copy(bodianCookie = rawCookie) }
                            onShowLoginOverlay(false)
                            onLoadPlatformData(plat)
                        } else {
                            onQrStatusText("请包含 bodian_uid 与 bodian_token")
                        }
                    }
                    else -> Unit
                }
            }
        },
        onClose = { onShowLoginOverlay(false) },
    )
}

/** 顶部横幅提示 UI 宿主。 */
@Composable
private fun BannerHost(
    colors: RhineColors,
    fonts: RhineFonts,
    bannerText: String,
    playbackError: String,
    modifier: Modifier,
) {
    val isError = playbackError.isNotBlank()
    val accent = if (isError) colors.amber else colors.ink.copy(alpha = 0.72f)
    val shape = if (colors.isGlass) RoundedCornerShape(50) else RoundedCornerShape(12.dp)
    val bgModifier = if (colors.isGlass) {
        Modifier
            .liquidGlass(shape, base = colors.surface, opacity = 0.92f, borderAlpha = if (isError) 0.50f else 0.34f, accentBorder = isError)
    } else {
        Modifier
            .background(colors.surface.copy(alpha = 0.96f), shape)
            .border(0.8.dp, if (isError) colors.amber.copy(alpha = 0.55f) else colors.line, shape)
    }
    Row(
        modifier = modifier
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top))
            .padding(horizontal = 20.dp, vertical = 10.dp)
            .then(bgModifier)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .background(accent, CircleShape),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = bannerText,
            color = colors.ink,
            fontFamily = fonts.regular,
            fontSize = 11.5.sp,
            maxLines = 2,
        )
    }
}

/** 性能 HUD 卡片 UI 宿主。 */
@Composable
private fun PerformanceHudHost(
    colors: RhineColors,
    fonts: RhineFonts,
    fps: Int,
    renderWidth: Int,
    renderHeight: Int,
    heroCdCount: Int,
    rackCdCount: Int,
    settings: RhineAppSettings,
    modifier: Modifier,
) {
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
        modifier = modifier,
    )
}

/** 开屏浮层 UI 宿主。 */
@Composable
private fun InitOverlayHost(
    controller: OpticalSceneController,
    style: BootAnimationStyle,
    nickname: String,
    colors: RhineColors,
    fonts: RhineFonts,
    onShowInitOverlay: (Boolean) -> Unit,
    onFullBootSkipped: () -> Unit,
) {
    BootOverlay(
        bootElapsed = { controller.bootElapsed },
        bootActive = { controller.bootActive },
        style = style,
        nickname = nickname,
        colors = colors,
        fonts = fonts,
        onSkip = {
            controller.skipBoot()
            onShowInitOverlay(false)
            if (style == BootAnimationStyle.FULL) onFullBootSkipped()
        },
        onFinished = { onShowInitOverlay(false) },
    )
}

/** 3D 场景的一栏：一个歌单及其来源（资料库栏位或自定义歌单）。 */
private data class CollectionOverviewState(
    val entries: List<DiscoverEntry>,
    /** 来自发现页目录时记录来源标签页，返回时回到该目录列表。 */
    val sourceTab: String? = null,
)

private data class SceneColumn(
    val key: String,
    val title: String,
    val tracks: List<MusicTrack>,
    val tabKey: ArchiveSlotKey?,
    val accountPlaylist: Boolean = false,
    val isAlbum: Boolean = false,
    val folder: Boolean = false,
)

/** 按标题关键字从已拉取的榜单列表里挑出榜单 ID，避免在界面层写死各平台榜单 ID。 */
private fun List<MusicPlaylistSummary>.pickChartId(vararg keywords: String): String? =
    firstOrNull { chart -> keywords.any { chart.title.contains(it, ignoreCase = true) } }?.id

/** mm:ss（详情页非当前曲目的时长文本）。 */
/** 跨平台补词时的同录音判定：标题一致、歌手有交集、时长差不超过 2 秒（对齐 Qt sameRecording）。 */
private fun sameRecordingForLyrics(track: MusicTrack, candidate: MusicTrack): Boolean {
    fun norm(text: String): String = text.lowercase().filter { it.isLetterOrDigit() }
    if (norm(track.title) != norm(candidate.title)) return false
    val sourceArtists = track.artist.split('/', '&', ',', '、').map { norm(it) }.filter { it.isNotEmpty() }
    val candidateArtists = candidate.artist.split('/', '&', ',', '、').map { norm(it) }.filter { it.isNotEmpty() }
    if (sourceArtists.isNotEmpty() && candidateArtists.isNotEmpty() &&
        sourceArtists.none { it in candidateArtists } && candidateArtists.none { it in sourceArtists }
    ) {
        return false
    }
    if (track.durationMs > 0L && candidate.durationMs > 0L &&
        kotlin.math.abs(track.durationMs - candidate.durationMs) > 2000L
    ) {
        return false
    }
    return true
}

/** 一个进行中 / 失败的手动缓存任务。 */
private data class SongCacheTask(
    val track: MusicTrack,
    val progress: Float = 0f,
    val failed: Boolean = false,
    val message: String = "",
)

private fun stampDuration(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L).toInt()
    return "%02d:%02d".format(totalSec / 60, totalSec % 60)
}

private fun sliceLoop(source: List<MusicTrack>, start: Int, count: Int): List<MusicTrack> {
    if (source.isEmpty()) return emptyList()
    return List(minOf(count, source.size)) { offset ->
        source[(start + offset) % source.size]
    }
}

/** 删除成功后的提示：收藏的歌单实际执行的是取消收藏。 */
private fun playlistDeleteBanner(playlist: MusicPlaylistSummary): String =
    if (playlist.subscribed) "已取消收藏「${playlist.title}」" else "已删除歌单「${playlist.title}」"

/**
 * 歌单取轨：同一平台下「榜单」与「用户歌单」是两套接口，混用会取不到歌。
 *
 * - QQ：榜单走 `ToplistInfoServer/GetDetail`（topid），用户歌单走 `srfDissInfo`（tid）；
 * - 酷狗：榜单走 `rank/info`，用户歌单接口未开放；
 * - 波点：榜单走 `service/bang/{id}/musics`，用户歌单接口未开放；
 * - 网易云：两者都是 `/api/v6/playlist/detail`。
 */
private suspend fun fetchPlaylistTracksOf(
    playlist: MusicPlaylistSummary,
    netease: NeteaseApiClient,
    qq: QqMusicApiClient,
    kugou: KugouApiClient,
    bodian: BodianApiClient,
): List<MusicTrack> = when (playlistTrackRoute(playlist)) {
    PlaylistTrackRoute.NETEASE_PLAYLIST -> netease.fetchPlaylistTracks(playlist.id)
    PlaylistTrackRoute.QQ_CHART -> qq.fetchToplistTracks(playlist.id.toIntOrNull() ?: 26, 300)
    PlaylistTrackRoute.QQ_PLAYLIST -> qq.fetchPlaylistTracks(playlist.id)
    PlaylistTrackRoute.KUGOU_CHART -> kugou.fetchRankTracks(playlist.id, 300)
    PlaylistTrackRoute.KUGOU_PLAYLIST -> kugou.fetchPublicPlaylistTracks(playlist.id, playlist.specialId)
    PlaylistTrackRoute.KUGOU_ACCOUNT_PLAYLIST -> kugou.fetchCloudPlaylistTracks(playlist.id)
    PlaylistTrackRoute.BODIAN_CHART -> bodian.fetchChartTracks(playlist.id, 300)
    PlaylistTrackRoute.BODIAN_PLAYLIST -> bodian.fetchPlaylistTracks(playlist.id)
    PlaylistTrackRoute.NONE -> emptyList()
}

private suspend fun fetchAlbumTracksOf(
    album: MusicAlbum,
    netease: NeteaseApiClient,
    qq: QqMusicApiClient,
    kugou: KugouApiClient,
    bodian: BodianApiClient,
    siren: SirenApiClient,
): List<MusicTrack> = when (album.platform) {
    MusicPlatform.QQ -> qq.fetchAlbumTracks(album.id)
    MusicPlatform.KUGOU -> kugou.fetchAlbumTracks(album.id)
    MusicPlatform.BODIAN -> bodian.fetchAlbumTracks(album.id)
    MusicPlatform.SIREN -> siren.fetchAlbumTracks(album.id)
    else -> netease.fetchAlbumTracks(album.id)
}

internal fun platformLikedCountFor(
    platform: MusicPlatform,
    isLoggedIn: Boolean,
    likedKeys: Set<String>,
    platformLikedTracksCount: Int,
): Int {
    val prefixCount = likedKeys.count { it.startsWith("${platform.id}:") }
    return if (platform.supportsLogin) {
        if (!isLoggedIn) 0 else maxOf(platformLikedTracksCount, prefixCount)
    } else {
        prefixCount
    }
}

/** 酷狗云歌单 → 发现页 / 资料库用的歌单条目（账号歌单，取轨走 listid 接口）。 */
private fun KugouApiClient.CloudPlaylist.toSummary(): MusicPlaylistSummary = MusicPlaylistSummary(
    id = listId,
    title = name.ifBlank { "未命名歌单" },
    creator = when {
        favorite -> "酷狗 · 我喜欢"
        collected -> "酷狗 · 收藏歌单"
        else -> "酷狗 · 我的歌单"
    },
    coverUrl = coverUrl.replace("http://", "https://"),
    trackCount = count,
    platform = MusicPlatform.KUGOU,
    subscribed = collected,
    special = favorite,
    // 收藏副本来的是引用，服务端拒绝增删曲目（30205）。
    accountPlaylist = !collected,
)

/** 歌单取轨的接口选择。 */
internal enum class PlaylistTrackRoute {
    NETEASE_PLAYLIST,
    QQ_CHART,
    QQ_PLAYLIST,
    KUGOU_CHART,
    KUGOU_PLAYLIST,
    KUGOU_ACCOUNT_PLAYLIST,
    BODIAN_CHART,
    BODIAN_PLAYLIST,
    NONE,
}

/** 按平台 + 是否榜单决定取轨接口：只有标记为榜单的条目才走榜单接口。 */
internal fun playlistTrackRoute(playlist: MusicPlaylistSummary): PlaylistTrackRoute = when (playlist.platform) {
    MusicPlatform.NETEASE -> PlaylistTrackRoute.NETEASE_PLAYLIST
    MusicPlatform.QQ -> if (playlist.isChart) PlaylistTrackRoute.QQ_CHART else PlaylistTrackRoute.QQ_PLAYLIST
    MusicPlatform.KUGOU -> when {
        playlist.isChart -> PlaylistTrackRoute.KUGOU_CHART
        // 收藏副本只读，但取轨仍走 listid（云歌单接口按 type=1 返回原歌单内容）。
        playlist.subscribed || playlist.accountPlaylist -> PlaylistTrackRoute.KUGOU_ACCOUNT_PLAYLIST
        else -> PlaylistTrackRoute.KUGOU_PLAYLIST
    }
    MusicPlatform.BODIAN -> if (playlist.isChart) PlaylistTrackRoute.BODIAN_CHART else PlaylistTrackRoute.BODIAN_PLAYLIST
    else -> PlaylistTrackRoute.NONE
}

/** 比较形如 `V2.0` / `v1.3.31` 的版本号：候选是否比当前新。 */
internal fun isNewerVersion(candidate: String, current: String): Boolean {
    fun parts(value: String): List<Int> =
        value.trim().removePrefix("V").removePrefix("v").split(".").map { it.toIntOrNull() ?: 0 }
    val a = parts(candidate)
    val b = parts(current)
    for (i in 0 until maxOf(a.size, b.size)) {
        val x = a.getOrElse(i) { 0 }
        val y = b.getOrElse(i) { 0 }
        if (x != y) return x > y
    }
    return false
}
