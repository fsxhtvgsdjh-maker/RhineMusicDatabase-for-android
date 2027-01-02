package rhine.music.database.kotlin.ui

import android.graphics.Bitmap
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private val PILL_TABS = listOf(
    MainNavTab.ARCHIVE,
    MainNavTab.MINE,
    MainNavTab.DISCOVER,
    MainNavTab.SETTINGS,
)

private val ALL_DOCK_TABS = PILL_TABS + MainNavTab.SEARCH
private val LIQUID_ACTIVE_BLUE = Color(0xFF4CA8FF)

/**
 * iOS 26 风格交互式液态玻璃底栏：
 * - 上方悬浮迷你播放器胶囊（3D 页走 GLES3 折射，2D 页 Android 13+ 走 AGSL 折射 / 12 走 RenderEffect 模糊）
 * - 下方「左主胶囊（资料库 / 我的 / 发现 / 设置）+ 右独立圆形搜索键」拆分导航
 * - 支持点按与按住拖动切换，带果冻速度拉伸、靠近间隙 smin 融球粘连、双层图标半边变蓝与光学凸透镜折射。
 */
@Composable
fun InteractiveGlassBottomDock(
    colors: RhineColors,
    fonts: RhineFonts,
    currentTitle: String,
    currentSubtitle: String,
    currentCover: Bitmap?,
    isPlaying: Boolean,
    activeNavTab: MainNavTab,
    progress: Float,
    onOpenDetail: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onOpenQueue: () -> Unit,
    onSelectNavTab: (MainNavTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val capsule = RoundedCornerShape(50)
    val glassHost3d = LocalGlassPanelHost.current
    val backdrop2d = LocalGlass2dBackdrop.current
    val hasLive3dGlass = glassHost3d != null && backdrop2d == null
    val hasLive2dGlass = backdrop2d != null
    val isApi33 = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val isApi31 = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val density = LocalDensity.current
    val densityVal = density.density
    val scope = rememberCoroutineScope()

    val miniDockShader = remember {
        if (isApi33) LiquidGlassShaders.compileDockBackdropShader() else null
    }
    val navDockShader = remember {
        if (isApi33) LiquidGlassShaders.compileDockBackdropShader() else null
    }
    val dropletLensShader = remember {
        if (isApi33) LiquidGlassShaders.compileDropletLensShader() else null
    }

    var miniWidthPx by remember { mutableFloatStateOf(0f) }
    var miniHeightPx by remember { mutableFloatStateOf(0f) }
    var miniPosInRoot by remember { mutableStateOf(Offset.Zero) }

    var navWidthPx by remember { mutableFloatStateOf(0f) }
    var navHeightPx by remember { mutableFloatStateOf(0f) }
    var navPosInRoot by remember { mutableStateOf(Offset.Zero) }
    var rootWidthPx by remember { mutableFloatStateOf(0f) }
    var rootHeightPx by remember { mutableFloatStateOf(0f) }

    val sidePadPx = with(density) { 4.dp.toPx() }
    val barHeightPx = with(density) { 62.dp.toPx() }
    val gapPx = with(density) { 10.dp.toPx() }
    val insetPadPx = with(density) { 4.dp.toPx() }
    val circleRadiusPx = barHeightPx * 0.5f

    val circleCx = (navWidthPx - sidePadPx - circleRadiusPx).coerceAtLeast(circleRadiusPx)
    val circleLeft = circleCx - circleRadiusPx
    val pillLeft = sidePadPx
    val pillRight = (circleLeft - gapPx).coerceAtLeast(pillLeft + barHeightPx)
    val pillWidth = (pillRight - pillLeft).coerceAtLeast(1f)
    val pillTop = ((navHeightPx - barHeightPx) * 0.5f).coerceAtLeast(0f)
    val pillBottom = pillTop + barHeightPx
    val centerY = (pillTop + pillBottom) * 0.5f
    val slotWidth = pillWidth / PILL_TABS.size.toFloat()

    fun slotCenterX(tab: MainNavTab): Float = when (tab) {
        MainNavTab.SEARCH -> circleCx
        else -> {
            val idx = PILL_TABS.indexOf(tab).coerceAtLeast(0)
            pillLeft + slotWidth * (idx + 0.5f)
        }
    }

    fun nearestTab(x: Float): MainNavTab {
        if (x >= (pillRight + circleLeft) * 0.5f) return MainNavTab.SEARCH
        val raw = ((x - pillLeft) / slotWidth).toInt().coerceIn(0, PILL_TABS.lastIndex)
        return PILL_TABS[raw]
    }

    val dropletX = remember { Animatable(0f) }
    val liftAnim = remember { Animatable(0f) }
    val stretchAnim = remember { Animatable(0f) }
    var isDragging by remember { mutableStateOf(false) }
    var initializedX by remember { mutableStateOf(false) }

    val latestTab by rememberUpdatedState(activeNavTab)
    val latestOnSelect by rememberUpdatedState(onSelectNavTab)
    val latestWidth by rememberUpdatedState(navWidthPx)
    val latestPillLeft by rememberUpdatedState(pillLeft)
    val latestPillRight by rememberUpdatedState(pillRight)
    val latestCircleCx by rememberUpdatedState(circleCx)
    val latestCircleLeft by rememberUpdatedState(circleLeft)
    val latestSlotWidth by rememberUpdatedState(slotWidth)

    LaunchedEffect(activeNavTab, navWidthPx) {
        if (navWidthPx <= 1f) return@LaunchedEffect
        val target = slotCenterX(activeNavTab)
        if (!initializedX) {
            dropletX.snapTo(target)
            initializedX = true
        } else if (!isDragging) {
            dropletX.animateTo(
                targetValue = target,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
            )
        }
    }

    val curLift = liftAnim.value.coerceIn(0f, 1f)
    val curStretch = stretchAnim.value.coerceIn(0f, 0.24f)
    val curDropletX = if (initializedX) dropletX.value else slotCenterX(activeNavTab)
    val inSearchProgress = if (circleCx > pillRight) {
        ((curDropletX - (pillRight - slotWidth * 0.5f)) / (circleCx - (pillRight - slotWidth * 0.5f))).coerceIn(0f, 1f)
    } else {
        if (activeNavTab == MainNavTab.SEARCH) 1f else 0f
    }

    val restHalfW = ((slotWidth * 0.5f - insetPadPx) * (1f - inSearchProgress) +
        (circleRadiusPx - insetPadPx) * inSearchProgress).coerceAtLeast(18f)
    val restHalfH = (barHeightPx * 0.5f - insetPadPx).coerceAtLeast(18f)
    val liftExpandPx = with(density) { 7.dp.toPx() }
    val dropletHalfW = (restHalfW + liftExpandPx * curLift) * (1f + curStretch)
    val dropletHalfH = (restHalfH + liftExpandPx * curLift) * (1f - curStretch * 0.42f)
    val dropletCornerR = min(dropletHalfW, dropletHalfH)

    val mergePx = if (navWidthPx > 1f) {
        LiquidGlassShaders.computeMetaballMergePx(
            dropletRightPx = curDropletX + dropletHalfW,
            circleLeftPx = circleLeft,
            circleRadiusPx = circleRadiusPx,
            lift = curLift,
        )
    } else {
        0f
    }

    DisposableEffect(glassHost3d, hasLive3dGlass) {
        if (!hasLive3dGlass) glassHost3d?.clearDockMetaball()
        onDispose { glassHost3d?.clearDockMetaball() }
    }

    LaunchedEffect(hasLive3dGlass, glassHost3d, navPosInRoot, navWidthPx, navHeightPx, rootWidthPx, rootHeightPx, mergePx) {
        if (!hasLive3dGlass || rootWidthPx <= 1f || rootHeightPx <= 1f || navWidthPx <= 1f) {
            glassHost3d?.clearDockMetaball()
            return@LaunchedEffect
        }
        glassHost3d.updateDockMetaball(
            pillLeft = (navPosInRoot.x + pillLeft) / rootWidthPx,
            pillTop = (navPosInRoot.y + pillTop) / rootHeightPx,
            pillRight = (navPosInRoot.x + pillRight) / rootWidthPx,
            pillBottom = (navPosInRoot.y + pillBottom) / rootHeightPx,
            circleCx = (navPosInRoot.x + circleCx) / rootWidthPx,
            circleCy = (navPosInRoot.y + centerY) / rootHeightPx,
            circleRadiusUvY = circleRadiusPx / rootHeightPx,
            mergeKUvY = mergePx / rootHeightPx,
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // 1. 悬浮迷你播放器胶囊
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp)
                .height(60.dp)
                .onGloballyPositioned { coords ->
                    if (!coords.isAttached) return@onGloballyPositioned
                    val b = coords.boundsInRoot()
                    miniWidthPx = b.width
                    miniHeightPx = b.height
                    miniPosInRoot = Offset(b.left, b.top)
                }
                .liquidGlassBackdrop("glass_mini_player", 30.dp, enabled = hasLive3dGlass)
                .clip(capsule)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onOpenDetail,
                ),
        ) {
            // 2D 背景采样层
            if (hasLive2dGlass) {
                if (isApi33 && miniDockShader != null && miniWidthPx > 1f && miniHeightPx > 1f) {
                    val effect = LiquidGlassShaders.createDockBackdropRenderEffect(
                        shader = miniDockShader,
                        width = miniWidthPx,
                        height = miniHeightPx,
                        pillLeft = 0f,
                        pillTop = 0f,
                        pillRight = miniWidthPx,
                        pillBottom = miniHeightPx,
                        circleCx = 0f,
                        circleCy = 0f,
                        circleRadius = 0f,
                        mergeK = 0f,
                        cornerR = miniHeightPx * 0.5f,
                        blurStep = 22f * densityVal * 0.45f,
                    )?.asComposeRenderEffect()
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { renderEffect = effect },
                    ) {
                        translate(left = -miniPosInRoot.x, top = -miniPosInRoot.y) {
                            drawLayer(backdrop2d)
                        }
                    }
                } else if (isApi31) {
                    val blurEffect = remember(densityVal) {
                        AndroidRenderEffect.createBlurEffect(
                            26f * densityVal * 0.45f,
                            26f * densityVal * 0.45f,
                            Shader.TileMode.CLAMP,
                        ).asComposeRenderEffect()
                    }
                    Canvas(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(capsule)
                            .graphicsLayer { renderEffect = blurEffect },
                    ) {
                        translate(left = -miniPosInRoot.x, top = -miniPosInRoot.y) {
                            drawLayer(backdrop2d)
                        }
                    }
                }
            }

            // 玻璃膜与高光边框层
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .liquidGlass(
                        shape = capsule,
                        base = colors.paper,
                        opacity = if (hasLive2dGlass && isApi31) 0.56f else 0.72f,
                        borderAlpha = 0.36f,
                        liveBackdrop = hasLive3dGlass || (hasLive2dGlass && isApi33 && miniDockShader != null),
                    ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 11.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.10f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (currentCover != null && !currentCover.isRecycled) {
                            Image(
                                bitmap = currentCover.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Text(text = "♪", color = colors.muted, fontSize = 16.sp)
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = currentTitle.ifBlank { "未在播放" },
                            color = colors.ink,
                            fontFamily = fonts.demibold,
                            fontSize = 13.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (currentSubtitle.isNotBlank()) {
                            Spacer(Modifier.height(1.dp))
                            Text(
                                text = currentSubtitle,
                                color = colors.ink.copy(alpha = 0.70f),
                                fontFamily = fonts.regular,
                                fontSize = 10.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onTogglePlay,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isPlaying) {
                            RhinePauseIcon(color = GlassHighlightColor, size = 16.dp, barWidth = 2.2.dp)
                        } else {
                            RhineTriangleIcon(color = GlassHighlightColor, filled = true, size = 16.dp)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onNext,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        RhineSkipIcon(color = GlassHighlightColor, isNext = true, size = 17.dp, strokeWidth = 1.6.dp)
                    }
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onOpenQueue,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        RhineQueueIcon(color = GlassHighlightColor.copy(alpha = 0.88f), size = 16.dp, strokeWidth = 1.5.dp)
                    }
                }
                if (progress > 0f) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(horizontal = 24.dp, vertical = 2.dp)
                            .fillMaxWidth()
                            .height(2.dp)
                            .clip(capsule)
                            .background(Color.White.copy(alpha = 0.14f)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(progress)
                                .fillMaxHeight()
                                .background(colors.amber),
                        )
                    }
                }
            }
        }

        // 2. iOS 26 拆分式交互融球导航栏：左主胶囊（资料库/我的/发现/设置）+ 右圆形搜索键
        val dropletShape = GenericShape { _, _ ->
            addRoundRect(
                RoundRect(
                    left = curDropletX - dropletHalfW,
                    top = centerY - dropletHalfH,
                    right = curDropletX + dropletHalfW,
                    bottom = centerY + dropletHalfH,
                    cornerRadius = CornerRadius(dropletCornerR, dropletCornerR),
                ),
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(76.dp)
                .onGloballyPositioned { coords ->
                    if (!coords.isAttached) return@onGloballyPositioned
                    val root = coords.findRootCoordinates()
                    rootWidthPx = root.size.width.toFloat()
                    rootHeightPx = root.size.height.toFloat()
                    val b = coords.boundsInRoot()
                    navWidthPx = b.width
                    navHeightPx = b.height
                    navPosInRoot = Offset(b.left, b.top)
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val w = latestWidth
                        if (w <= 1f) return@awaitEachGesture
                        val tracker = VelocityTracker()
                        tracker.addPosition(down.uptimeMillis, down.position)
                        val minX = latestPillLeft + latestSlotWidth * 0.5f - 8f
                        val maxX = latestCircleCx
                        val startX = down.position.x.coerceIn(minX, maxX)
                        val downTab = run {
                            if (startX >= (latestPillRight + latestCircleLeft) * 0.5f) MainNavTab.SEARCH
                            else PILL_TABS[((startX - latestPillLeft) / latestSlotWidth).toInt().coerceIn(0, PILL_TABS.lastIndex)]
                        }
                        var moved = false
                        var cancelled = false
                        val touchSlop = viewConfiguration.touchSlop

                        val liftJob = scope.launch {
                            liftAnim.animateTo(1f, spring(dampingRatio = 0.68f, stiffness = 520f))
                        }
                        isDragging = true
                        scope.launch {
                            dropletX.animateTo(startX, spring(dampingRatio = 0.78f, stiffness = 620f))
                        }

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                tracker.addPosition(change.uptimeMillis, change.position)
                                change.consume()
                                break
                            }
                            val dx = abs(change.position.x - down.position.x)
                            if (dx > touchSlop) moved = true
                            tracker.addPosition(change.uptimeMillis, change.position)
                            val clampedX = change.position.x.coerceIn(minX, maxX)
                            val velX = tracker.calculateVelocity().x
                            val targetStretch = LiquidGlassShaders.computeDropletVelocityStretch(velX, 1f)
                            scope.launch {
                                dropletX.snapTo(clampedX)
                                stretchAnim.snapTo(targetStretch)
                            }
                            if (moved) change.consume()
                        }

                        liftJob.cancel()
                        isDragging = false
                        val targetTab = if (!moved) downTab else {
                            val releaseX = dropletX.value
                            if (releaseX >= (latestPillRight + latestCircleLeft) * 0.5f) MainNavTab.SEARCH
                            else PILL_TABS[((releaseX - latestPillLeft) / latestSlotWidth).toInt().coerceIn(0, PILL_TABS.lastIndex)]
                        }
                        val targetCenter = if (targetTab == MainNavTab.SEARCH) {
                            latestCircleCx
                        } else {
                            latestPillLeft + latestSlotWidth * (PILL_TABS.indexOf(targetTab).coerceAtLeast(0) + 0.5f)
                        }
                        if (!cancelled && targetTab != latestTab) {
                            latestOnSelect(targetTab)
                        }
                        scope.launch {
                            stretchAnim.animateTo(0f, spring(dampingRatio = 0.62f, stiffness = 460f))
                        }
                        scope.launch {
                            dropletX.animateTo(targetCenter, spring(dampingRatio = 0.68f, stiffness = 400f))
                        }
                        scope.launch {
                            if (!moved) {
                                liftAnim.animateTo(0.55f, tween(90))
                            }
                            liftAnim.animateTo(0f, spring(dampingRatio = 0.72f, stiffness = 360f))
                        }
                    }
                },
        ) {
            val useLensAgsl = isApi33 && dropletLensShader != null && curLift > 0.005f && navWidthPx > 1f
            val lensEffect = if (useLensAgsl) {
                LiquidGlassShaders.createDropletLensRenderEffect(
                    shader = dropletLensShader!!,
                    width = navWidthPx,
                    height = navHeightPx,
                    centerX = curDropletX,
                    centerY = centerY,
                    halfW = dropletHalfW,
                    halfH = dropletHalfH,
                    cornerR = dropletCornerR,
                    lift = curLift,
                    density = densityVal,
                )?.asComposeRenderEffect()
            } else {
                null
            }

            // 组合层：AGSL 液滴透镜包裹背景玻璃层与双层图标文字层，实现真实光学弯曲放大。
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { renderEffect = lensEffect },
            ) {
                // Layer A: 合并胶囊 + 搜索圆键融球背景壳
                if (hasLive2dGlass && navWidthPx > 1f && navHeightPx > 1f) {
                    if (isApi33 && navDockShader != null) {
                        val dockEffect = LiquidGlassShaders.createDockBackdropRenderEffect(
                            shader = navDockShader,
                            width = navWidthPx,
                            height = navHeightPx,
                            pillLeft = pillLeft,
                            pillTop = pillTop,
                            pillRight = pillRight,
                            pillBottom = pillBottom,
                            circleCx = circleCx,
                            circleCy = centerY,
                            circleRadius = circleRadiusPx,
                            mergeK = mergePx,
                            cornerR = circleRadiusPx,
                            blurStep = 22f * densityVal * 0.45f,
                        )?.asComposeRenderEffect()
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { renderEffect = dockEffect },
                        ) {
                            translate(left = -navPosInRoot.x, top = -navPosInRoot.y) {
                                drawLayer(backdrop2d)
                            }
                        }
                    } else {
                        val pillRect = Rect(pillLeft, pillTop, pillRight, pillBottom)
                        val metaballPath = LiquidGlassShaders.buildMetaballDockPath(
                            pillRect = pillRect,
                            circleCenter = Offset(circleCx, centerY),
                            circleRadius = circleRadiusPx,
                            mergePx = mergePx,
                        )
                        if (isApi31) {
                            val metaballShape = GenericShape { _, _ -> addPath(metaballPath) }
                            val blurEffect = remember(densityVal) {
                                AndroidRenderEffect.createBlurEffect(
                                    24f * densityVal * 0.45f,
                                    24f * densityVal * 0.45f,
                                    Shader.TileMode.CLAMP,
                                ).asComposeRenderEffect()
                            }
                            Canvas(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(metaballShape)
                                    .graphicsLayer { renderEffect = blurEffect },
                            ) {
                                translate(left = -navPosInRoot.x, top = -navPosInRoot.y) {
                                    drawLayer(backdrop2d)
                                }
                            }
                        }
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawPath(
                                path = metaballPath,
                                brush = Brush.verticalGradient(
                                    0f to colors.paper.copy(alpha = if (isApi31) 0.44f else 0.72f),
                                    0.5f to colors.paper.copy(alpha = if (isApi31) 0.56f else 0.84f),
                                    1f to colors.paper.copy(alpha = if (isApi31) 0.64f else 0.90f),
                                ),
                            )
                            drawPath(
                                path = metaballPath,
                                brush = Brush.linearGradient(
                                    0f to Color.White.copy(alpha = 0.42f),
                                    0.45f to GlassAccentColor.copy(alpha = 0.18f),
                                    1f to Color.White.copy(alpha = 0.22f),
                                ),
                                style = Stroke(width = 1.dp.toPx()),
                            )
                        }
                    }
                } else {
                    // 3D 页：GLES3 FINAL_FRAG 已在下方完成真实模糊 + smin 融球折射，这里仅叠细腻高光描边。
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        if (navWidthPx > 1f) {
                            val metaballPath = LiquidGlassShaders.buildMetaballDockPath(
                                pillRect = Rect(pillLeft, pillTop, pillRight, pillBottom),
                                circleCenter = Offset(circleCx, centerY),
                                circleRadius = circleRadiusPx,
                                mergePx = mergePx,
                            )
                            drawPath(
                                path = metaballPath,
                                brush = Brush.verticalGradient(
                                    0f to Color.White.copy(alpha = 0.11f),
                                    1f to colors.paper.copy(alpha = 0.16f),
                                ),
                            )
                            drawPath(
                                path = metaballPath,
                                brush = Brush.linearGradient(
                                    0f to Color.White.copy(alpha = 0.34f),
                                    0.45f to GlassAccentColor.copy(alpha = 0.16f),
                                    1f to Color.White.copy(alpha = 0.20f),
                                ),
                                style = Stroke(width = 0.85.dp.toPx()),
                            )
                        }
                    }
                }

                // 静息态液滴底盘：轻透高亮底托
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (navWidthPx > 1f) {
                        val rr = RoundRect(
                            left = curDropletX - dropletHalfW,
                            top = centerY - dropletHalfH,
                            right = curDropletX + dropletHalfW,
                            bottom = centerY + dropletHalfH,
                            cornerRadius = CornerRadius(dropletCornerR, dropletCornerR),
                        )
                        val p = Path().apply { addRoundRect(rr) }
                        drawPath(
                            path = p,
                            color = Color.White.copy(alpha = 0.08f + 0.06f * curLift),
                        )
                        drawPath(
                            path = p,
                            color = LIQUID_ACTIVE_BLUE.copy(alpha = 0.10f * (1f - curLift * 0.45f)),
                        )
                    }
                }

                // Layer B1: 基础白银色图标与文字
                DockTabContentRow(
                    fonts = fonts,
                    color = GlassHighlightColor.copy(alpha = 0.88f),
                    activeTint = GlassHighlightColor.copy(alpha = 0.88f),
                    activeTab = null,
                    semanticsEnabled = true,
                    modifier = Modifier.fillMaxSize(),
                )

                // Layer B2: 被液滴气泡轮廓裁切的冰蓝高亮层（拖动跨越边界时实现半边变蓝）
                val pivotX = if (navWidthPx > 1f) (curDropletX / navWidthPx).coerceIn(0f, 1f) else 0.5f
                val fallbackZoom = if (!isApi33) 1f + 0.11f * curLift else 1f
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(dropletShape)
                        .graphicsLayer {
                            scaleX = fallbackZoom
                            scaleY = fallbackZoom
                            transformOrigin = TransformOrigin(pivotX, 0.5f)
                        },
                ) {
                    DockTabContentRow(
                        fonts = fonts,
                        color = LIQUID_ACTIVE_BLUE,
                        activeTint = LIQUID_ACTIVE_BLUE,
                        activeTab = activeNavTab,
                        semanticsEnabled = false,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            // API < 33 液滴外壳高光与投影补强（API 33+ 已由 DROPLET_LENS_AGSL 原生渲染）
            if (!useLensAgsl) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    if (navWidthPx > 1f) {
                        val rr = RoundRect(
                            left = curDropletX - dropletHalfW,
                            top = centerY - dropletHalfH,
                            right = curDropletX + dropletHalfW,
                            bottom = centerY + dropletHalfH,
                            cornerRadius = CornerRadius(dropletCornerR, dropletCornerR),
                        )
                        val p = Path().apply { addRoundRect(rr) }
                        if (curLift > 0.02f) {
                            drawPath(
                                path = p,
                                brush = Brush.verticalGradient(
                                    0f to Color.White.copy(alpha = 0.20f * curLift),
                                    0.45f to Color.Transparent,
                                    1f to LIQUID_ACTIVE_BLUE.copy(alpha = 0.08f * curLift),
                                ),
                            )
                        }
                        drawPath(
                            path = p,
                            brush = Brush.linearGradient(
                                0f to Color.White.copy(alpha = 0.34f + 0.40f * curLift),
                                0.5f to LIQUID_ACTIVE_BLUE.copy(alpha = 0.22f + 0.28f * curLift),
                                1f to Color.White.copy(alpha = 0.20f + 0.30f * curLift),
                            ),
                            style = Stroke(width = (0.85f + 0.55f * curLift).dp.toPx()),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DockTabContentRow(
    fonts: RhineFonts,
    color: Color,
    activeTint: Color,
    activeTab: MainNavTab?,
    semanticsEnabled: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 左主胶囊 4 个槽位：资料库 / 我的 / 发现 / 设置
        Row(
            modifier = Modifier
                .weight(1f)
                .height(62.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PILL_TABS.forEach { tab ->
                val fg = if (tab == activeTab) activeTint else color
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .then(
                            if (semanticsEnabled) {
                                Modifier.semantics {
                                    contentDescription = tab.zh
                                    role = Role.Tab
                                }
                            } else {
                                Modifier
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        GlassTabIcon(tab = tab, color = fg, iconSize = 19.dp)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = tab.zh,
                            color = fg,
                            fontFamily = if (tab == activeTab) fonts.bold else fonts.regular,
                            fontSize = 9.8.sp,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.width(10.dp))

        // 右独立圆形搜索按钮
        Box(
            modifier = Modifier
                .size(62.dp)
                .then(
                    if (semanticsEnabled) {
                        Modifier.semantics {
                            contentDescription = MainNavTab.SEARCH.zh
                            role = Role.Tab
                        }
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            GlassTabIcon(
                tab = MainNavTab.SEARCH,
                color = if (activeTab == MainNavTab.SEARCH) activeTint else color,
                iconSize = 23.dp,
            )
        }
    }
}
