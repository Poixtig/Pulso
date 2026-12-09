package com.poixtig.pulso.ui.feed

import android.content.Context
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import android.view.SurfaceView
import android.view.TextureView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.scale
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.poixtig.pulso.brand.PulsoMiniLoader
import com.poixtig.pulso.brand.PulsoNetworkBufferLoader
import com.poixtig.pulso.brand.PulsoTimelineLoader
import com.poixtig.pulso.data.api.CookieHealth
import com.poixtig.pulso.data.api.FeedApiError
import com.poixtig.pulso.data.api.FeedChannel
import com.poixtig.pulso.data.api.FeedFetchDiagnostic
import com.poixtig.pulso.data.api.ShortVideoItem
import com.poixtig.pulso.data.dedup.ThreeLayerDedupEngine
import com.poixtig.pulso.data.pairing.LanCookieServer
import com.poixtig.pulso.data.prefs.PulsoPreferences
import com.poixtig.pulso.data.prefs.PulsoSettings
import com.poixtig.pulso.diag.PulsoDiagnostics
import com.poixtig.pulso.player.PlayerUiState
import com.poixtig.pulso.player.SinglePlayerHost
import com.poixtig.pulso.ui.drawer.DouyinQrLoginDialog
import com.poixtig.pulso.ui.drawer.UpdateDialog
import com.poixtig.pulso.update.PulsoUpdater
import com.poixtig.pulso.update.UpdateReleaseInfo
import com.poixtig.pulso.ui.drawer.PulsoSettingsDrawer
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import coil.imageLoader
import coil.request.ImageRequest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import com.poixtig.pulso.ui.icons.CommentVectorIcon
import com.poixtig.pulso.ui.icons.StarVectorIcon
import com.poixtig.pulso.ui.icons.HeartVectorIcon
import com.poixtig.pulso.ui.icons.MenuVectorIcon
import com.poixtig.pulso.ui.icons.SearchVectorIcon
import com.poixtig.pulso.ui.icons.ShareVectorIcon
import com.poixtig.pulso.ui.icons.PauseVectorIcon
import com.poixtig.pulso.data.prefs.VideoCodecPref
import com.poixtig.pulso.data.prefs.VideoQualityPref
import com.poixtig.pulso.ui.icons.PlayVectorIcon
import com.poixtig.pulso.ui.icons.SeekDirectionVectorIcon
import com.poixtig.pulso.ui.theme.PulsoColors
import com.poixtig.pulso.ui.theme.pulsoLiquidGlassBackdrop
import com.poixtig.pulso.ui.theme.pulsoTvOsGlass
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import kotlin.math.abs

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun FeedPlayerScreen(viewModel: FeedViewModel, playerHost: SinglePlayerHost) {
    val screenState by viewModel.screenState.collectAsState()
    val playerState by viewModel.playerState.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val diagnostic by viewModel.diagnostic.collectAsState()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val focusReq = remember { FocusRequester() }
    androidx.compose.runtime.CompositionLocalProvider(
        com.poixtig.pulso.ui.theme.LocalPulsoGlassMode provides settings.liquidGlassMode
    ) {
    BackHandler(enabled = true) {
        when {
            screenState.dlnaCastActive -> viewModel.exitDlnaCast()
            screenState.searchScreenOpen -> viewModel.closeSearchScreen()
            screenState.jingxuanOpen -> viewModel.closeJingxuanScreen()
            screenState.commentDrawerOpen -> viewModel.closeCommentDrawer()
            screenState.exploreTitle != null -> viewModel.dismissExploreDrawer()
            screenState.isUserPaused -> viewModel.togglePlayPause()
            else -> viewModel.handleBackPress()
        }
    }
        var cleanScreenMode by remember { mutableStateOf(false) }
    var shareDialogItem by remember { mutableStateOf<ShortVideoItem?>(null) }
    var fullDescDialogItem by remember { mutableStateOf<ShortVideoItem?>(null) }
    val curItemForSlides = screenState.currentItem
    var imageSlideIndex by remember(curItemForSlides?.awemeId) { mutableStateOf(0) }
    var imageSlideNonce by remember(curItemForSlides?.awemeId) { mutableStateOf(0) }
    val hasModalOverlay = (shareDialogItem != null) || (fullDescDialogItem != null) || screenState.drawerOpen || screenState.showExitDialog || screenState.showQrLogin || screenState.availableUpdate != null || screenState.infoDialogTitle != null || screenState.exploreTitle != null || screenState.commentDrawerOpen || screenState.searchScreenOpen || screenState.jingxuanOpen
    var menuQuickBarVisible by remember { mutableStateOf(false) }
    val jingxuanState = remember { PulsoJingxuanState() }
    LaunchedEffect(hasModalOverlay) {
        if (hasModalOverlay) menuQuickBarVisible = false
    }
    var menuQuickBarTouchNonce by remember { mutableStateOf(0) }
    var lastModalCloseMs by remember { mutableStateOf(0L) }
    LaunchedEffect(hasModalOverlay) {
        if (!hasModalOverlay) lastModalCloseMs = System.currentTimeMillis()
    }
    LaunchedEffect(screenState.currentItem?.awemeId) {
        menuQuickBarVisible = false
    }
    LaunchedEffect(menuQuickBarVisible, screenState.isUserPaused, menuQuickBarTouchNonce) {
        if (menuQuickBarVisible && !screenState.isUserPaused) {
            delay(6_000L)
            if (menuQuickBarVisible && !screenState.isUserPaused) {
                menuQuickBarVisible = false
                runCatching { focusReq.requestFocus() }
            }
        }
    }
    val isPausedQuickBar = !hasModalOverlay && (screenState.isUserPaused || menuQuickBarVisible) && playerState.errorMessage == null && screenState.feedError == null
    LaunchedEffect(hasModalOverlay, isPausedQuickBar) {
        if (!hasModalOverlay && !isPausedQuickBar) {
            runCatching { focusReq.requestFocus() }
        }
    }

    val cur = screenState.currentItem
    LaunchedEffect(cur?.awemeId, playerState.firstFrameRendered, playerState.isPlaying, settings.syncCloudHistory) {
        if (cur != null && playerState.firstFrameRendered && playerState.isPlaying && settings.syncCloudHistory && !screenState.dlnaCastActive) {
            val app = ctx.applicationContext as com.poixtig.pulso.PulsoApp
            viewModel.scheduleCloudHistorySync(cur, app.feedApi)
        }
    }
    val tint = remember(cur?.awemeId) { AmbientColorExtractor.sideTintFor(cur?.awemeId.orEmpty()) }
    val keyScope = rememberCoroutineScope()
    val searchBtnFocus = remember { FocusRequester() }
    val resumeBtnFocus = remember { FocusRequester() }
    val topChannelFocus = remember { FocusRequester() }
    DisposableEffect(playerState.isPlaying) {
        val win = (ctx as? android.app.Activity)?.window
        if (playerState.isPlaying) win?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else win?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { win?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
    var centerDownAt by remember { mutableStateOf(0L) }
    var centerLongFired by remember { mutableStateOf(false) }
    var centerHoldJob by remember { mutableStateOf<Job?>(null) }
    var lastLeftTapMs by remember { mutableStateOf(0L) }
    var leftHoldJob by remember { mutableStateOf<Job?>(null) }
    var leftSeeking by remember { mutableStateOf(false) }
    var lastRightTapMs by remember { mutableStateOf(0L) }
    var rightHoldJob by remember { mutableStateOf<Job?>(null) }
    var rightSeeking by remember { mutableStateOf(false) }
    var lastVertRepeatMs by remember { mutableStateOf(0L) }
    Box(
        Modifier.fillMaxSize()
            .background(Brush.horizontalGradient(listOf(tint, PulsoColors.Obsidian, PulsoColors.Obsidian, tint)))
            .onPreviewKeyEvent { ev ->
                val code = ev.nativeKeyEvent.keyCode
                if (ev.type == KeyEventType.KeyUp) {
                    if (!hasModalOverlay && !isPausedQuickBar && (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER)) {
                        centerHoldJob?.cancel()
                        centerHoldJob = null
                        val fired = centerLongFired
                        centerLongFired = false
                        val heldMs = if (centerDownAt > 0L) System.currentTimeMillis() - centerDownAt else 0L
                        centerDownAt = 0L
                        if (!fired && heldMs in 1L..399L) {
                            viewModel.togglePlayPause()
                        }
                        return@onPreviewKeyEvent true
                    }
                    if (!hasModalOverlay && !isPausedQuickBar && curItemForSlides?.isImagePost == true && code == KeyEvent.KEYCODE_DPAD_LEFT) {
                        val sz = curItemForSlides.imageUrls.size
                        if (sz > 1) {
                            imageSlideIndex = (imageSlideIndex - 1 + sz) % sz
                            imageSlideNonce++
                        }
                        return@onPreviewKeyEvent true
                    }
                    if (!hasModalOverlay && !isPausedQuickBar && curItemForSlides?.isImagePost == true && code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                        val sz = curItemForSlides.imageUrls.size
                        if (sz > 1) {
                            imageSlideIndex = (imageSlideIndex + 1) % sz
                            imageSlideNonce++
                        }
                        return@onPreviewKeyEvent true
                    }
                    if (!hasModalOverlay && !isPausedQuickBar && code == KeyEvent.KEYCODE_DPAD_LEFT) {
                        leftHoldJob?.cancel()
                        leftHoldJob = null
                        if (!leftSeeking) {
                            viewModel.seekStep(false, 0)
                        }
                        leftSeeking = false
                        return@onPreviewKeyEvent true
                    }
                    if (!hasModalOverlay && !isPausedQuickBar && code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                        rightHoldJob?.cancel()
                        rightHoldJob = null
                        if (!rightSeeking) {
                            viewModel.seekStep(true, 0)
                        }
                        rightSeeking = false
                        return@onPreviewKeyEvent true
                    }
                    return@onPreviewKeyEvent false
                }
                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                if (code == KeyEvent.KEYCODE_BACK) {
                    if (fullDescDialogItem != null) { fullDescDialogItem = null; return@onPreviewKeyEvent true }
                    if (shareDialogItem != null) { shareDialogItem = null; return@onPreviewKeyEvent true }
                    if (screenState.searchScreenOpen || screenState.commentDrawerOpen || screenState.jingxuanOpen) {
                        return@onPreviewKeyEvent false
                    }
                    if (screenState.exploreTitle != null) { viewModel.dismissExploreDrawer(); return@onPreviewKeyEvent true }
                    if (screenState.dlnaCastActive) { viewModel.exitDlnaCast(); return@onPreviewKeyEvent true }
                    if (isPausedQuickBar) {
                        if (menuQuickBarVisible && !screenState.isUserPaused) {
                            menuQuickBarVisible = false
                            runCatching { focusReq.requestFocus() }
                        } else {
                            menuQuickBarVisible = false
                            viewModel.togglePlayPause()
                        }
                        return@onPreviewKeyEvent true
                    }
                    if (System.currentTimeMillis() - lastModalCloseMs < 250L) return@onPreviewKeyEvent true
                    return@onPreviewKeyEvent viewModel.handleBackPress()
                }
                if (code == KeyEvent.KEYCODE_MENU) {
                    if (screenState.exploreTitle != null || screenState.commentDrawerOpen || screenState.searchScreenOpen || screenState.jingxuanOpen || screenState.dlnaCastActive) return@onPreviewKeyEvent false
                    if (screenState.drawerOpen) {
                        viewModel.closeDrawer()
                        runCatching { focusReq.requestFocus() }
                        return@onPreviewKeyEvent true
                    }
                    if (isPausedQuickBar) {
                        menuQuickBarVisible = false
                        if (screenState.isUserPaused) viewModel.togglePlayPause()
                        runCatching { focusReq.requestFocus() }
                    } else {
                        menuQuickBarVisible = true
                        menuQuickBarTouchNonce++
                    }
                    return@onPreviewKeyEvent true
                }
                if (hasModalOverlay) return@onPreviewKeyEvent false
                if (isPausedQuickBar) {
                    if (menuQuickBarVisible && !screenState.isUserPaused) menuQuickBarTouchNonce++
                    // Let all D-Pad & OK keys flow natively to QuickPauseActionBar so every button is 100% focusable & clickable!
                    return@onPreviewKeyEvent false
                }
                when (code) {
                    KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                        if (ev.nativeKeyEvent.repeatCount == 0) viewModel.togglePlayPause()
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN -> {
                        if (screenState.dlnaCastActive) return@onPreviewKeyEvent true
                        val rep = ev.nativeKeyEvent.repeatCount
                        val now = System.currentTimeMillis()
                        if (rep == 0 || now - lastVertRepeatMs >= 480L) { lastVertRepeatMs = now; viewModel.nextVideo() }
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP -> {
                        if (screenState.dlnaCastActive) return@onPreviewKeyEvent true
                        val rep = ev.nativeKeyEvent.repeatCount
                        val now = System.currentTimeMillis()
                        if (rep == 0 || now - lastVertRepeatMs >= 480L) { lastVertRepeatMs = now; viewModel.previousVideo() }
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                        if (ev.nativeKeyEvent.repeatCount == 0) {
                            centerDownAt = System.currentTimeMillis()
                            centerLongFired = false
                            centerHoldJob?.cancel()
                            // Pure OK = Play/Pause (no accidental long-press comment trigger)
                        }
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_RIGHT -> {
                        if (curItemForSlides?.isImagePost == true) return@onPreviewKeyEvent true
                        if (ev.nativeKeyEvent.repeatCount == 0) {
                            rightSeeking = false
                            rightHoldJob?.cancel()
                            rightHoldJob = keyScope.launch {
                                delay(220L)
                                rightSeeking = true
                                var tick = 0
                                while (true) {
                                    viewModel.seekStep(true, tick)
                                    tick++
                                    delay(110L)
                                }
                            }
                        }
                        true
                    }
                    KeyEvent.KEYCODE_DPAD_LEFT -> {
                        if (curItemForSlides?.isImagePost == true) return@onPreviewKeyEvent true
                        if (ev.nativeKeyEvent.repeatCount == 0) {
                            leftSeeking = false
                            leftHoldJob?.cancel()
                            leftHoldJob = keyScope.launch {
                                delay(220L)
                                leftSeeking = true
                                var tick = 0
                                while (true) {
                                    viewModel.seekStep(false, tick)
                                    tick++
                                    delay(110L)
                                }
                            }
                        }
                        true
                    }
                    else -> false
                }
            }
    ) {
        val ratio = (if (playerState.videoHeight > 0) playerState.videoWidth.toFloat() / playerState.videoHeight else 9f / 16f).coerceIn(0.42f, 2.4f)
        val isPortraitVideo = ratio < 1.15f
        val rawCommentShift by animateDpAsState(
            targetValue = if (screenState.commentDrawerOpen) 380.dp else 0.dp,
            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 340f),
            label = "tvos_comment_shift"
        )
        val commentRightShift = rawCommentShift.coerceAtLeast(0.dp)
        val pauseVideoScale by animateFloatAsState(
            targetValue = if (isPausedQuickBar) 0.985f else 1.0f,
            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 320f),
            label = "tvos_pause_scale"
        )
        var showIntroHud by remember(cur?.awemeId) { mutableStateOf(true) }
        LaunchedEffect(cur?.awemeId) {
            showIntroHud = true
            delay(4_200L)
            showIntroHud = false
        }

        // Pure Douyin Default Dark Backdrop (#161823) — ZERO stretched cover background!
        val bgCoverUrl = cur?.coverUrl.orEmpty()
        Box(Modifier.fillMaxSize().background(Color(0xFF161823)))

        LaunchedEffect(cur?.awemeId, imageSlideIndex, imageSlideNonce, screenState.isUserPaused, hasModalOverlay) {
            val item = cur ?: return@LaunchedEffect
            if (!item.isImagePost || item.imageUrls.size <= 1) return@LaunchedEffect
            val nextImg = item.imageUrls[(imageSlideIndex + 1) % item.imageUrls.size]
            ctx.imageLoader.enqueue(
                ImageRequest.Builder(ctx).data(nextImg).size(1920, 1080)
                    .bitmapConfig(android.graphics.Bitmap.Config.RGB_565).build()
            )
            if (screenState.isUserPaused || hasModalOverlay) return@LaunchedEffect
            delay(3800L)
            imageSlideIndex = (imageSlideIndex + 1) % item.imageUrls.size
        }

        Box(Modifier.fillMaxSize().padding(end = commentRightShift).graphicsLayer(scaleX = pauseVideoScale, scaleY = pauseVideoScale)) {
            val surfaceMod = if (ratio < 16f / 9f) Modifier.align(Alignment.Center).fillMaxHeight().aspectRatio(ratio)
                else Modifier.align(Alignment.Center).fillMaxWidth().aspectRatio(ratio)
            val hasModalOverlay = screenState.drawerOpen || screenState.searchOpen || screenState.commentDrawerOpen || screenState.exploreDrawerOpen || screenState.jingxuanOpen || screenState.showQrLogin || screenState.showExitDialog || screenState.availableUpdate != null || screenState.infoDialogTitle != null
            Box(surfaceMod.focusRequester(focusReq).focusable(enabled = !hasModalOverlay)) {
                if (settings.useTextureViewFallback) {
                    AndroidView(factory = { ctx -> TextureView(ctx).also { playerHost.exoPlayer.setVideoTextureView(it) } },
                        onRelease = { playerHost.exoPlayer.clearVideoTextureView(it) }, modifier = Modifier.fillMaxSize())
                } else {
                    AndroidView(factory = { ctx -> SurfaceView(ctx).also { playerHost.exoPlayer.setVideoSurfaceView(it) } },
                        onRelease = { playerHost.exoPlayer.clearVideoSurfaceView(it) }, modifier = Modifier.fillMaxSize())
                }
                // Image-post full-screen carousel overlay (low-memory Coil RGB_565 1080p cap + fallback)
                if (cur?.isImagePost == true && cur.imageUrls.isNotEmpty()) {
                    val safeIdx = imageSlideIndex.coerceIn(0, cur.imageUrls.lastIndex)
                    val slideUrl = cur.imageUrls[safeIdx]
                    var useFallbackCover by remember(slideUrl) { mutableStateOf(false) }
                    val activeImgUrl = if (useFallbackCover && cur.coverUrl.isNotBlank()) cur.coverUrl else slideUrl
                    val slideReq = remember(activeImgUrl) {
                        ImageRequest.Builder(ctx).data(activeImgUrl).size(1920, 1080)
                            .bitmapConfig(android.graphics.Bitmap.Config.RGB_565).crossfade(160).build()
                    }
                    Box(Modifier.fillMaxSize().background(Color(0xFF161823)), contentAlignment = Alignment.Center) {
                        AsyncImage(
                            model = slideReq,
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            onError = { if (!useFallbackCover) useFallbackCover = true },
                            modifier = Modifier.fillMaxSize()
                        )
                        if (cur.imageUrls.size > 1) {
                            Box(
                                Modifier.align(Alignment.BottomCenter).padding(bottom = 26.dp)
                                    .background(Color(0xB80E1013), RoundedCornerShape(999.dp))
                                    .border(1.dp, Color(0x30FFFFFF), RoundedCornerShape(999.dp))
                                    .padding(horizontal = 14.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    "${safeIdx + 1} / ${cur.imageUrls.size} · 左右键翻页",
                                    color = Color(0xE6FFFFFF),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }
                // Instant-snap cover curtain (0ms entry, silky 180ms melt into live first frame!)
                AnimatedVisibility(
                    visible = cur?.isImagePost != true && !playerState.firstFrameRendered && bgCoverUrl.isNotBlank(),
                    enter = EnterTransition.None,
                    exit = fadeOut(tween(180)),
                    modifier = Modifier.fillMaxSize()
                ) {
                    val coverReq = remember(bgCoverUrl) {
                        ImageRequest.Builder(ctx).data(bgCoverUrl).size(540, 960).bitmapConfig(android.graphics.Bitmap.Config.RGB_565).crossfade(false).build()
                    }
                    AsyncImage(model = coverReq, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
            }
        }

        // Danmaku layer strictly above Video SurfaceView, shifting in lockstep with commentRightShift!
        Box(Modifier.fillMaxSize().padding(end = commentRightShift)) {
        cur?.let { item ->
            PulsoDanmakuOverlay(
                awemeId = item.awemeId,
                durationMs = if (playerState.durationMs > 0L) playerState.durationMs else item.durationMs,
                firstFrameRendered = playerState.firstFrameRendered,
                exoPlayer = playerHost.exoPlayer,
                enabled = settings.danmakuEnabled && !cleanScreenMode && !screenState.dlnaCastActive,
                isPlaying = playerState.isPlaying,
                opacity = settings.danmakuOpacity,
                areaRatio = settings.danmakuAreaRatio,
                fontSizeSp = settings.danmakuFontSizeSp,
                speedLevel = settings.danmakuSpeedLevel,
                dedupEnabled = settings.danmakuDedupEnabled,
                mergeCount = settings.danmakuMergeCount,
                offsetMs = settings.danmakuOffsetMs
            )
        }
        LaunchedEffect(cur?.awemeId) {
            val app = ctx.applicationContext as com.poixtig.pulso.PulsoApp
            viewModel.scheduleSmartPrefetch(app, cur)
            // Pre-warm next 2 video covers into Coil memory cache for truly instant zero-black-flash transitions
            val curI = screenState.currentIndex
            val loader = ctx.imageLoader
            for (off in 1..3) {
                val cUrl = screenState.items.getOrNull(curI + off)?.coverUrl.orEmpty()
                if (cUrl.isNotBlank()) {
                    loader.enqueue(
                        ImageRequest.Builder(ctx).data(cUrl).size(540, 960)
                            .bitmapConfig(android.graphics.Bitmap.Config.RGB_565).build()
                    )
                }
            }
        }
        }

        val isBlockingFeedLoad = screenState.isLoadingFeed && (screenState.items.isEmpty() || !playerState.firstFrameRendered)
        val isSceneASwitching = !(playerState.isPlaying && !playerState.isBuffering && playerState.firstFrameRendered) && (isBlockingFeedLoad || (!playerState.firstFrameRendered && playerState.isBuffering))
        val isSceneBPlayingBuffer = !isSceneASwitching && playerState.firstFrameRendered && playerState.isBuffering
        var showDelayedSwitchLoader by remember { mutableStateOf(false) }
        LaunchedEffect(isSceneASwitching) {
            if (isSceneASwitching) { delay(450L); showDelayedSwitchLoader = true } else showDelayedSwitchLoader = false
        }
        var showDelayedBufLoader by remember { mutableStateOf(false) }
        LaunchedEffect(isSceneBPlayingBuffer, screenState.seekBarActive) {
                  if (isSceneBPlayingBuffer && !screenState.seekBarActive) { delay(450L); showDelayedBufLoader = true } else showDelayedBufLoader = false
        }
        var liveBufBytesPerSec by remember { mutableStateOf(0L) }
        LaunchedEffect(showDelayedBufLoader, showDelayedSwitchLoader) {
            if (showDelayedBufLoader || showDelayedSwitchLoader) {
                while (true) {
                    liveBufBytesPerSec = playerHost.sampleRealtimeSpeed()
                    delay(600L)
                }
            } else {
                liveBufBytesPerSec = 0L
            }
        }
        val bufSpeedText = when {
            liveBufBytesPerSec >= 1_048_576L -> " · %.1f MB/s".format(liveBufBytesPerSec / 1_048_576.0)
            liveBufBytesPerSec >= 1024L -> " · ${liveBufBytesPerSec / 1024L} KB/s"
            else -> ""
        }
        AnimatedVisibility(visible = showDelayedBufLoader && !screenState.seekCapsuleVisible && cur?.isImagePost != true, enter = fadeIn(tween(220)), exit = fadeOut(tween(180)), modifier = Modifier.align(Alignment.Center)) {
            Row(Modifier.background(Color(0xB80E1013), RoundedCornerShape(18.dp)).border(1.dp, Color(0x30FFFFFF), RoundedCornerShape(18.dp)).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PulsoNetworkBufferLoader(size = 20.dp)
                Text("缓冲中$bufSpeedText", color = PulsoColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
        } 
        AnimatedVisibility(visible = showDelayedSwitchLoader && cur?.isImagePost != true, enter = fadeIn(tween(220)), exit = fadeOut(tween(180)), modifier = Modifier.align(Alignment.Center)) {
            Box(Modifier.background(Color(0x9E0E1013), RoundedCornerShape(16.dp)).border(1.dp, Color(0x24FFFFFF), RoundedCornerShape(16.dp)).padding(horizontal = 16.dp, vertical = 10.dp)) {
                PulsoMiniLoader(size = 34.dp)
            }
        }
        // Centered compact seek animation HUD (aligned with Brio, zero bottom-center yellow timestamp)
        AnimatedVisibility(
            visible = !isSceneASwitching && screenState.seekCapsuleVisible,
            enter = fadeIn(tween(120)) + scaleIn(initialScale = 0.90f, animationSpec = spring(0.84f, 480f)),
            exit = fadeOut(tween(140)) + scaleOut(targetScale = 0.92f, animationSpec = tween(140)),
            modifier = Modifier.align(Alignment.Center)
        ) {
            val totalD = (if (playerState.durationMs > 0L) playerState.durationMs else (cur?.durationMs ?: 0L)).coerceAtLeast(1L)
            val dispPos = (if (screenState.seekPreviewMs >= 0L) screenState.seekPreviewMs else playerHost.positionMs.value).coerceIn(0L, totalD)
            val ratio = (dispPos.toFloat() / totalD.toFloat()).coerceIn(0f, 1f)
            Column(
                Modifier.background(Color(0xD810131A), RoundedCornerShape(16.dp))
                    .border(1.dp, Color(0x30FFFFFF), RoundedCornerShape(16.dp))
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (screenState.seekForward) "▸▸ 快进" else "◂◂ 快退",
                        color = Color(0xFF7CE8FF),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(formatMs(dispPos), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("/ ${formatMs(totalD)}", color = Color(0x99FFFFFF), fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
                Box(Modifier.width(220.dp).height(4.dp).clip(RoundedCornerShape(999.dp)).background(Color(0x38FFFFFF))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(ratio).background(Color(0xFF7CE8FF), RoundedCornerShape(999.dp)))
                }
            }
        }


        // Unified vector Play/Pause center indicator (zero Emoji)
        val showPausedBadge = false
        val showPlayPulse = false
        AnimatedVisibility(
            visible = showPausedBadge || showPlayPulse,
            enter = fadeIn() + scaleIn(initialScale = 0.86f),
            exit = fadeOut() + scaleOut(targetScale = 0.92f),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Box(
                Modifier.size(52.dp).background(Color(0xA60E1013), RoundedCornerShape(16.dp)).border(1.dp, Color(0x2EFFFFFF), RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (showPlayPulse) PlayVectorIcon(PulsoColors.TextPrimary.copy(alpha = 0.94f), 24.dp)
                else PauseVectorIcon(PulsoColors.TextPrimary.copy(alpha = 0.88f), 24.dp)
            }
        }

        if (settings.showClockCapsule && !cleanScreenMode && settings.detailDisplayMode != com.poixtig.pulso.data.prefs.DetailDisplayMode.CLEAN && !hasModalOverlay && !isPausedQuickBar) {
            PulsoClockCapsule(modifier = Modifier.align(Alignment.TopEnd).padding(end = 36.dp, top = 34.dp))
        }
        val showLandscapeLoadingOrSeek = !isPortraitVideo && (isSceneASwitching || isSceneBPlayingBuffer || screenState.seekBarActive)
        val allowDetailsByMode = when (settings.detailDisplayMode) {
            com.poixtig.pulso.data.prefs.DetailDisplayMode.CLEAN -> false
            com.poixtig.pulso.data.prefs.DetailDisplayMode.ALWAYS_SHOW -> true
            com.poixtig.pulso.data.prefs.DetailDisplayMode.AUTO_HIDE -> (showIntroHud || screenState.hudVisible || showLandscapeLoadingOrSeek)
        }
        AnimatedVisibility(visible = !cleanScreenMode && !screenState.commentDrawerOpen && !screenState.dlnaCastActive && allowDetailsByMode && !isPausedQuickBar && cur != null, enter = fadeIn(tween(260)), exit = fadeOut(tween(340)), modifier = Modifier.fillMaxSize()) {
            val v = cur ?: return@AnimatedVisibility
            Box(Modifier.fillMaxSize()) {
                if (!isPortraitVideo) {
                    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(176.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC0E1013)))))
                }
                if (!isPausedQuickBar) {
                    Row(Modifier.align(Alignment.TopStart).padding(start = 48.dp, top = 36.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ObsidianCapsule(screenState.activeSubFeedTitle?.let { "$it · 返回键回推荐" } ?: settings.activeChannel.label, accentDot = true)
                        if (diagnostic.cookieHealth != CookieHealth.VALID) ObsidianCapsule(diagnostic.cookieHealth.label)
                        if (screenState.sleepRemainingMinutes > 0) ObsidianCapsule("定时 ${screenState.sleepRemainingMinutes}m")
                    }
                }
                val leftInfoMod = if (isPortraitVideo) {
                    Modifier.align(Alignment.BottomStart).width(292.dp).padding(start = 32.dp, bottom = 44.dp)
                } else {
                    Modifier.align(Alignment.BottomStart).padding(start = 48.dp, bottom = 44.dp, end = 140.dp)
                }
                Column(leftInfoMod) {
                    if (isPausedQuickBar && screenState.activeSubFeedTitle != null) {
                        ObsidianCapsule("${screenState.activeSubFeedTitle} · 返回键回推荐", accentDot = true)
                        Spacer(Modifier.height(8.dp))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("@${v.authorName}", color = PulsoColors.TextPrimary, fontSize = if (isPortraitVideo) 20.sp else 24.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        val pub = formatPublishTime(v.createTimeSec)
                        if (pub.isNotBlank()) Text("· $pub", color = PulsoColors.TextMuted, fontSize = 12.sp)
                    }
                    if (v.desc.isNotBlank()) {
                        Spacer(Modifier.height(5.dp))
                        Text(v.desc, color = PulsoColors.TextSecondary, fontSize = if (isPortraitVideo) 14.sp else 16.sp, lineHeight = if (isPortraitVideo) 19.sp else 22.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        if (v.desc.length > 48) {
                            Text("按确认键查看完整简介", color = Color(0x88FFFFFF), fontSize = 11.sp)
                        }
                    }
                    if (v.mixId.isNotBlank() || v.mixName.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        var mixFocused by remember { mutableStateOf(false) }
                        Row(
                            Modifier
                                .onFocusChanged { mixFocused = it.isFocused }
                                .focusable()
                                .onPreviewKeyEvent { ev ->
                                    if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.repeatCount == 0 && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                                        val app = ctx.applicationContext as com.poixtig.pulso.PulsoApp
                                        viewModel.openCurrentMixVideos(app); true
                                    } else false
                                }
                                .background(if (mixFocused) PulsoColors.ItemFocused else Color(0x18FFFFFF), RoundedCornerShape(8.dp))
                                .border(1.dp, if (mixFocused) PulsoColors.BorderFocused else PulsoColors.BorderHairline, RoundedCornerShape(8.dp))
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("合集", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            Text(v.mixName.ifBlank { "查看剧集" }, color = PulsoColors.TextSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("›", color = PulsoColors.TextMuted, fontSize = 13.sp)
                        }
                    }
                    if (settings.playbackSpeed != 1.0f) {
                        Spacer(Modifier.height(6.dp))
                        ObsidianCapsule("${settings.playbackSpeed}x")
                    }
                }
                // Unified right-side frameless Author Avatar + Interaction Stats (100% synced fade, safely above progress bar!)
                Column(
                    Modifier.align(Alignment.BottomEnd).padding(end = 34.dp, bottom = 104.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Box(
                        Modifier.size(42.dp)
                            .clip(CircleShape)
                            .background(Color(0xCC161823), CircleShape)
                            .border(1.5.dp, Color(0xCCFFFFFF), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        if (v.authorAvatarUrl.isNotBlank()) {
                            val avReq = remember(v.authorAvatarUrl) {
                                ImageRequest.Builder(ctx).data(v.authorAvatarUrl).size(96, 96)
                                    .bitmapConfig(android.graphics.Bitmap.Config.RGB_565).crossfade(false).build()
                            }
                            AsyncImage(model = avReq, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        } else {
                            Text(v.authorName.take(1).ifBlank { "抖" }, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    FramelessStatItem(label = formatCount(v.likeCount)) {
                        HeartVectorIcon(color = if (v.isLiked) Color(0xFFFE2C55) else Color(0xE8FFFFFF), filled = v.isLiked, size = 24.dp)
                    }
                    FramelessStatItem(label = formatCount(v.commentCount)) {
                        CommentVectorIcon(color = Color(0xE8FFFFFF), filled = false, size = 24.dp)
                    }
                    FramelessStatItem(label = formatCount(v.collectCount)) {
                        StarVectorIcon(color = if (v.isCollected) Color(0xFFFFD046) else Color(0xE8FFFFFF), filled = v.isCollected, size = 24.dp)
                    }
                    FramelessStatItem(label = formatCount(v.shareCount)) {
                        ShareVectorIcon(color = Color(0xE8FFFFFF), size = 24.dp)
                    }
                }
                if (false) Column(
                    Modifier.align(Alignment.BottomEnd).padding(end = 34.dp, bottom = 86.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(13.dp)
                ) {
                    // Author real avatar (clickable -> Author Profile)
                    var avFocused by remember { mutableStateOf(false) }
                    Box(
                        Modifier.size(48.dp)
                            .graphicsLayer { val sc = if (avFocused) 1.12f else 1f; scaleX = sc; scaleY = sc }
                            .clip(CircleShape)
                            .background(Color(0xFF222533), CircleShape)
                            .border(if (avFocused) 2.2.dp else 1.5.dp, if (avFocused) Color.White else Color(0x55FFFFFF), CircleShape)
                            .onFocusChanged { avFocused = it.isFocused }
                            .focusable()
                            .onPreviewKeyEvent { ev ->
                                if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.repeatCount == 0 && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                                    val app = ctx.applicationContext as com.poixtig.pulso.PulsoApp
                                    viewModel.openCurrentAuthorVideos(app)
                                    true
                                } else false
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (v.authorAvatarUrl.isNotBlank()) {
                            val avReq = remember(v.authorAvatarUrl) {
                                ImageRequest.Builder(ctx).data(v.authorAvatarUrl).size(96, 96)
                                    .bitmapConfig(android.graphics.Bitmap.Config.RGB_565).crossfade(false).build()
                            }
                            AsyncImage(model = avReq, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        } else {
                            Text(v.authorName.take(1).ifBlank { "抖" }, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    // Native Douyin solid white Like count (zero dark circle backdrop!)
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                            HeartVectorIcon(Color.White, filled = true, size = 28.dp)
                        }
                        Text(formatCount(v.likeCount), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    // Solid white Comment (focusable -> opens Comment Drawer)
                    RightRailActionItem(
                        label = if (v.commentCount > 0L) formatCount(v.commentCount) else "评论",
                        onClick = { val app = ctx.applicationContext as com.poixtig.pulso.PulsoApp; viewModel.openCommentDrawer(app) }
                    ) { CommentVectorIcon(Color.White, filled = true, size = 28.dp) }
                    // Solid white Collect count (always shown, zero dark backdrop!)
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                            StarVectorIcon(Color.White, filled = true, size = 28.dp)
                        }
                        Text(if (v.collectCount > 0L) formatCount(v.collectCount) else "收藏", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    // Solid white Share count + QR Share dialog
                    RightRailActionItem(
                        label = if (v.shareCount > 0L) formatCount(v.shareCount) else "分享",
                        onClick = { shareDialogItem = v }
                    ) { ShareVectorIcon(Color.White, size = 26.dp) }
                    // Right rail kept strictly clean to native 5 items (Avatar, Like, Comment, Collect, Share)
                }
            }
        }

        val rawDur = if (playerState.durationMs > 0L) playerState.durationMs else (cur?.durationMs ?: 0L)
        val showBottomProgress = !isPausedQuickBar && !screenState.commentDrawerOpen && !screenState.seekCapsuleVisible && (screenState.hudVisible || isSceneBPlayingBuffer)
        if (cur != null) {
            ScopedBottomProgressBar(
                visible = showBottomProgress,
                positionFlow = playerHost.positionMs,
                seekPreviewMs = screenState.seekPreviewMs,
                rawDur = rawDur,
                seekBarActive = screenState.seekBarActive,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }

        val err = playerState.errorMessage ?: screenState.feedError
        if (err != null) {
            Box(Modifier.align(Alignment.Center).background(Color(0xE614171E), RoundedCornerShape(10.dp)).border(1.dp, PulsoColors.BorderHairline, RoundedCornerShape(10.dp)).padding(24.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(err, color = PulsoColors.TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(6.dp))
                    Text("按确认键重试 · 暂停后点击右下角「设置」查看诊断", color = PulsoColors.TextSecondary, fontSize = 12.sp)
                }
            }
        }
        val inSub = screenState.playContext != PlayContext.FEED
        val effUp = settings.autoplayMode == com.poixtig.pulso.data.prefs.AutoplayMode.UP && inSub
        val nextPreviewItem = if (effUp) screenState.items.getOrNull(screenState.currentIndex - 1) else screenState.items.getOrNull(screenState.currentIndex + 1)
        if (!hasModalOverlay && !screenState.dlnaCastActive && !isPausedQuickBar && !screenState.autoplayCancelledForCurrent && settings.autoplayMode != com.poixtig.pulso.data.prefs.AutoplayMode.OFF && playerState.isPlaying && nextPreviewItem != null && rawDur > 5_000L) {
            ScopedAutoplayPreviewPill(
                positionFlow = playerHost.positionMs,
                rawDur = rawDur,
                dirText = if (effUp) "即将向上连播" else "即将连播",
                nextTitle = nextPreviewItem.desc.take(16).ifBlank { "@${nextPreviewItem.authorName}" },
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 112.dp, bottom = 46.dp)
            )
        }
        if (screenState.isTempDoubleSpeed && !isPausedQuickBar && !hasModalOverlay) {
            Row(
                Modifier.align(Alignment.TopCenter).padding(top = 26.dp)
                    .background(Color(0xCC12161E), RoundedCornerShape(16.dp))
                    .border(1.dp, Color(0x44FFFFFF), RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(Modifier.size(6.dp).background(Color.White, CircleShape))
                Text("2.0x 倍速中 · 双击左键恢复", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
        }
        // Top-right standalone native magnifying glass Search icon
        if (screenState.dlnaCastActive) {
            Row(
                Modifier.align(Alignment.TopStart).padding(start = 48.dp, top = 34.dp)
                    .background(Color(0xCC12161E), RoundedCornerShape(10.dp))
                    .border(1.dp, Color(0x38FFFFFF), RoundedCornerShape(10.dp))
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(Modifier.size(7.dp).background(Color(0xFF34D399), CircleShape))
                Text("原生投屏中 · ${screenState.dlnaCastTitle.take(24)} · 按返回退出", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
        }

        // Share QR Dialog (scan with phone to open/share original Douyin video)
        shareDialogItem?.let { sv ->
            val shareUrl = "https://www.douyin.com/video/${sv.awemeId}"
            val closeFocus = remember { FocusRequester() }
            LaunchedEffect(sv.awemeId) { runCatching { closeFocus.requestFocus() } }
            Box(Modifier.fillMaxSize().background(Color(0xB8000000)), contentAlignment = Alignment.Center) {
                Column(
                    Modifier.width(360.dp)
                        .background(Color(0xF51B1C24), RoundedCornerShape(16.dp))
                        .border(1.dp, PulsoColors.BorderHairline, RoundedCornerShape(16.dp))
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("扫码分享 / 手机打开", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    com.poixtig.pulso.ui.drawer.QrCodeCanvas(content = shareUrl, size = 168.dp)
                    Text("@${sv.authorName} · ${sv.desc.take(28).ifBlank { "抖音视频" }}", color = PulsoColors.TextSecondary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(shareUrl, color = PulsoColors.TextMuted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    var cf by remember { mutableStateOf(false) }
                    Box(
                        Modifier.focusRequester(closeFocus)
                            .background(if (cf) PulsoColors.ItemFocused else PulsoColors.ItemIdle, RoundedCornerShape(999.dp))
                            .border(1.5.dp, if (cf) PulsoColors.BorderFocused else PulsoColors.BorderHairline, RoundedCornerShape(999.dp))
                            .onFocusChanged { cf = it.isFocused }.focusable()
                            .onPreviewKeyEvent { ev ->
                                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK)) {
                                    shareDialogItem = null; true
                                } else false
                            }
                            .padding(horizontal = 28.dp, vertical = 8.dp)
                    ) { Text("关闭", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                }
            }
        }
        // Apple tvOS Frameless Top Channel Bar (zero outer box cage!)
        AnimatedVisibility(
            visible = isPausedQuickBar && !screenState.dlnaCastActive && cur != null,
            enter = fadeIn(tween(220)) + slideInVertically(animationSpec = spring(0.86f, 360f)) { -it / 2 },
            exit = fadeOut(tween(180)) + slideOutVertically(animationSpec = tween(180)) { -it / 2 },
            modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth()
        ) {
            val downToBarMod = Modifier.onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_DOWN) {
                    runCatching { resumeBtnFocus.requestFocus() }; true
                } else false
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color(0xB8080A0E), Color.Transparent)))
                    .padding(start = 44.dp, end = 44.dp, top = 26.dp, bottom = 28.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ChannelSquareTab("推荐", selected = (settings.activeChannel == FeedChannel.RECOMMEND), modifier = downToBarMod.then(if (settings.activeChannel == FeedChannel.RECOMMEND) Modifier.focusRequester(topChannelFocus) else Modifier)) { menuQuickBarVisible = false; viewModel.switchChannel(FeedChannel.RECOMMEND) }
                ChannelSquareTab("关注", selected = (settings.activeChannel == FeedChannel.FOLLOW), modifier = downToBarMod.then(if (settings.activeChannel == FeedChannel.FOLLOW) Modifier.focusRequester(topChannelFocus) else Modifier)) { menuQuickBarVisible = false; viewModel.switchChannel(FeedChannel.FOLLOW) }
                ChannelSquareTab("精选", selected = (settings.activeChannel == FeedChannel.FEATURED || screenState.jingxuanOpen), modifier = downToBarMod.then(if (settings.activeChannel == FeedChannel.FEATURED) Modifier.focusRequester(topChannelFocus) else Modifier)) { menuQuickBarVisible = false; jingxuanState.activeChannel = FeedChannel.FEATURED; viewModel.openJingxuanScreen() }
                Box(Modifier.width(1.dp).height(18.dp).background(Color(0x33FFFFFF)))
                ChannelSquareTab("搜索", selected = false, modifier = downToBarMod.focusRequester(searchBtnFocus)) { menuQuickBarVisible = false; viewModel.openSearchScreen() }
            }
        }
        // Apple tvOS Frameless Bottom Scrim Control Bar
        AnimatedVisibility(
            visible = isPausedQuickBar && !screenState.dlnaCastActive && cur != null,
            enter = fadeIn(tween(220)) + slideInVertically(animationSpec = spring(0.88f, 360f)) { it / 3 },
            exit = fadeOut(tween(180)) + slideOutVertically(animationSpec = tween(180)) { it / 3 },
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
        ) {
            val activeCur = cur ?: return@AnimatedVisibility
            QuickPauseActionBar(
                item = activeCur,
                isPlayingNow = playerState.isPlaying,
                activeSubFeedTitle = screenState.activeSubFeedTitle,
                playbackSpeed = settings.playbackSpeed,
                positionFlow = playerHost.positionMs,
                seekPreviewMs = screenState.seekPreviewMs,
                rawDur = rawDur,
                activeChannel = settings.activeChannel,
                cleanScreenMode = cleanScreenMode,
                danmakuEnabled = settings.danmakuEnabled,
                isTempDoubleSpeed = screenState.isTempDoubleSpeed,
                onSwitchChannel = { ch ->
                    menuQuickBarVisible = false
                    if (ch == com.poixtig.pulso.data.api.FeedChannel.FEATURED) {
                        jingxuanState.activeChannel = ch
                        viewModel.openJingxuanScreen()
                    } else {
                        viewModel.switchChannel(ch)
                    }
                },
                onToggleCleanScreen = { cleanScreenMode = !cleanScreenMode; viewModel.showToast(if (cleanScreenMode) "已开启清屏模式（暂停可关闭）" else "已关闭清屏模式") },
                showAutoplayDirection = screenState.playContext != PlayContext.FEED,
                autoplayShortLabel = settings.autoplayMode.shortLabel,
                resumeFocus = resumeBtnFocus,
                searchBtnFocus = searchBtnFocus,
                onResume = { menuQuickBarVisible = false; viewModel.togglePlayPause() },
                onComment = { menuQuickBarVisible = false; val app = ctx.applicationContext as com.poixtig.pulso.PulsoApp; viewModel.openCommentDrawer(app) },
                onFullDesc = { fullDescDialogItem = activeCur },
                onAuthor = { menuQuickBarVisible = false; val app = ctx.applicationContext as com.poixtig.pulso.PulsoApp; viewModel.openCurrentAuthorVideos(app) },
                onMix = { menuQuickBarVisible = false; val app = ctx.applicationContext as com.poixtig.pulso.PulsoApp; viewModel.openCurrentMixVideos(app) },
                onSearch = { menuQuickBarVisible = false; viewModel.openSearchScreen() },
                onSettings = { menuQuickBarVisible = false; viewModel.openDrawer() },
                onCancelTemp2x = { viewModel.toggleTempDoubleSpeed() },
                onToggleDanmaku = { viewModel.toggleDanmaku() },
                onCycleAutoplay = { viewModel.cyclePlaybackSpeed() },
                onFocusUpToChannels = { runCatching { topChannelFocus.requestFocus() } },
                modifier = Modifier.fillMaxWidth()
            )
        }
        // Auto-sync comment drawer when video changes (manual or autoplay next)
        LaunchedEffect(cur?.awemeId, screenState.commentDrawerOpen) {
            if (screenState.commentDrawerOpen && cur != null) {
                delay(280L)
                val app = ctx.applicationContext as com.poixtig.pulso.PulsoApp
                viewModel.syncCommentDrawerForCurrent(app)
            }
        }
        // Periodic cache quota enforcement every 15 videos
        LaunchedEffect(screenState.currentIndex) {
            if (screenState.currentIndex > 0 && screenState.currentIndex % 15 == 0) {
                viewModel.enforceCacheQuota(ctx)
            }
        }
        // Full scrollable work description modal (triggered from Pause Bar "完整简介")
        fullDescDialogItem?.let { dItem ->
            val dScroll = rememberScrollState()
            val dFocus = remember { FocusRequester() }
            val dScope = rememberCoroutineScope()
            LaunchedEffect(dItem.awemeId) { delay(40); runCatching { dFocus.requestFocus() } }
            BackHandler(enabled = true) { fullDescDialogItem = null }
            Box(
                Modifier.fillMaxSize().background(Color(0xD80A0C12))
                    .focusRequester(dFocus)
                    .focusable()
                    .onPreviewKeyEvent { ev ->
                        if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (ev.nativeKeyEvent.keyCode) {
                            KeyEvent.KEYCODE_DPAD_DOWN -> { dScope.launch { dScroll.animateScrollBy(220f) }; true }
                            KeyEvent.KEYCODE_DPAD_UP -> { dScope.launch { dScroll.animateScrollBy(-220f) }; true }
                            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                                fullDescDialogItem = null; true
                            }
                            else -> true
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Column(
                    Modifier.fillMaxWidth(0.70f).heightIn(max = 460.dp)
                        .pulsoTvOsGlass(RoundedCornerShape(22.dp))
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("@${dItem.authorName}", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text("上下键滚动 · 返回/确认关闭", color = Color(0x99FFFFFF), fontSize = 12.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ObsidianCapsule(dItem.resolutionLabel)
                        ObsidianCapsule(dItem.codecLabel)
                        val pub = formatPublishTime(dItem.createTimeSec)
                        if (pub.isNotBlank()) ObsidianCapsule(pub)
                    }
                    Column(Modifier.weight(1f, fill = false).verticalScroll(dScroll)) {
                        Text(dItem.desc.ifBlank { "该作品暂无简介" }, color = Color(0xF2FFFFFF), fontSize = 16.sp, lineHeight = 26.sp)
                    }
                }
            }
        }
        // Apple tvOS silky slide + fade transition for Comment Drawer
        AnimatedVisibility(
            visible = screenState.commentDrawerOpen,
            enter = fadeIn(tween(240)) + slideInHorizontally(animationSpec = spring(0.86f, 340f)) { it },
            exit = fadeOut(tween(180)) + slideOutHorizontally(animationSpec = tween(220)) { it },
            modifier = Modifier.fillMaxSize()
        ) {
            val app = ctx.applicationContext as com.poixtig.pulso.PulsoApp
            com.poixtig.pulso.ui.drawer.PulsoCommentDrawer(
                totalCount = screenState.commentTotalCount,
                comments = screenState.commentItems,
                isLoading = screenState.isLoadingComments,
                isLoadingMore = screenState.isLoadingMoreComments,
                hasMore = screenState.commentHasMore,
                error = screenState.commentError,
                replyThreads = screenState.commentReplyThreads,
                onLoadMore = { viewModel.loadMoreComments(app) },
                onRetry = { viewModel.openCommentDrawer(app) },
                onToggleReplies = { c -> viewModel.toggleCommentReplies(app, c) },
                onLoadMoreReplies = { c -> viewModel.loadMoreCommentReplies(app, c) },
                onDismiss = { viewModel.closeCommentDrawer() }
            )
        }
        LaunchedEffect(playerState.isHttpStatusError, cur?.awemeId) {
            if (playerState.isHttpStatusError && !screenState.dlnaCastActive && cur != null) {
                val app = ctx.applicationContext as com.poixtig.pulso.PulsoApp
                viewModel.recoverExpiredCurrentVideo(app)
            }
        }
        if (screenState.searchScreenOpen || screenState.playContext == PlayContext.SEARCH) {
            val app = ctx.applicationContext as com.poixtig.pulso.PulsoApp
            Box(if (screenState.searchScreenOpen) Modifier.fillMaxSize() else Modifier.size(0.dp)) {
                com.poixtig.pulso.ui.search.PulsoSearchScreen(
                    visible = screenState.searchScreenOpen,
                    qualityPref = settings.qualityPref,
                    codecPref = settings.codecPref,
                    onSelectVideo = { list, idx, title -> viewModel.playFromSearch(list, idx, title) },
                    onSelectAuthor = { secUid, nick -> viewModel.openAuthorById(app, secUid, nick) },
                    onDismiss = { viewModel.closeSearchScreen() }
                )
            }
        }
        if (screenState.jingxuanOpen) {
            val app = ctx.applicationContext as com.poixtig.pulso.PulsoApp
            Box(Modifier.fillMaxSize().pulsoLiquidGlassBackdrop(active = screenState.searchScreenOpen || screenState.drawerOpen)) {
            PulsoJingxuanScreen(
                app = app,
                state = jingxuanState,
                qualityPref = settings.qualityPref,
                codecPref = settings.codecPref,
                onPlayQueue = { list, idx, title ->
                    viewModel.playFromJingxuan(list, idx, title)
                },
                onOpenSearch = { viewModel.openSearchScreen() },
                onOpenSettings = { viewModel.openDrawer() },
                onToast = { viewModel.showToast(it) },
                onDismiss = { viewModel.closeJingxuanScreen() }
            )
            }
        }
        AnimatedVisibility(
            visible = screenState.drawerOpen,
            enter = fadeIn(tween(220)) + scaleIn(initialScale = 0.94f, animationSpec = spring(0.86f, 380f)),
            exit = fadeOut(tween(160)) + scaleOut(targetScale = 0.96f, animationSpec = tween(160)),
            modifier = Modifier.fillMaxSize()
        ) { PulsoSettingsDrawer(viewModel, screenState, settings, diagnostic) }
        if (screenState.showQrLogin) DouyinQrLoginDialog(onLoginSuccess = { ck -> val app = ctx.applicationContext as com.poixtig.pulso.PulsoApp; viewModel.onQrLoginSuccess(ck, app.webBridge) }, onDismiss = { viewModel.closeQrLogin() })
        LaunchedEffect(Unit) {
            delay(5_000L)
            val app = ctx.applicationContext as com.poixtig.pulso.PulsoApp
            viewModel.checkForUpdates(app.httpClient, manual = false)
            // Lazy-load WebView bridge strictly on demand (zero cold-start lag!)
        }
        screenState.availableUpdate?.let { uInfo -> UpdateDialog(uInfo, screenState.isDownloadingUpdate, screenState.updateProgress, onDownloadAndInstall = { val app = ctx.applicationContext as com.poixtig.pulso.PulsoApp; viewModel.startUpdateDownload(ctx, app.httpClient) }, onDismiss = { viewModel.dismissUpdateDialog() }) }
        AnimatedVisibility(
            visible = screenState.showExitDialog,
            enter = fadeIn(tween(160)) + scaleIn(initialScale = 0.92f, animationSpec = spring(0.84f, 450f)),
            exit = fadeOut(tween(130)) + scaleOut(targetScale = 0.94f, animationSpec = tween(130)),
            modifier = Modifier.fillMaxSize()
        ) { ExitConfirmDialog({ viewModel.dismissExitDialog() }, { viewModel.confirmExit() }) }
        var cachedExploreTitle by remember { mutableStateOf("") }
        if (screenState.exploreTitle != null) cachedExploreTitle = screenState.exploreTitle!!
        AnimatedVisibility(
            visible = screenState.exploreTitle != null,
            enter = fadeIn(tween(180)) + slideInHorizontally(animationSpec = spring(0.88f, 460f)) { it / 2 } + scaleIn(initialScale = 0.96f, animationSpec = spring(0.88f, 460f)),
            exit = fadeOut(tween(140)) + slideOutHorizontally(animationSpec = tween(150)) { it / 2 } + scaleOut(targetScale = 0.97f, animationSpec = tween(150)),
            modifier = Modifier.fillMaxSize()
        ) {
            val app = ctx.applicationContext as com.poixtig.pulso.PulsoApp
            com.poixtig.pulso.ui.drawer.PulsoExploreDrawer(title = screenState.exploreTitle ?: cachedExploreTitle, authorProfile = screenState.exploreAuthorProfile, isMixMode = screenState.exploreIsMix, currentAwemeId = cur?.awemeId.orEmpty(), items = screenState.exploreItems, isLoading = screenState.isLoadingExplore, isLoadingMore = screenState.isLoadingMoreExplore, isAutoLoading = screenState.isAutoLoadingExplore, isAutoLoadCapped = screenState.exploreAutoLoadCapped, hasMore = screenState.exploreHasMore, error = screenState.exploreError, autoplayModeLabel = settings.autoplayMode.label, autoplayActive = settings.autoplayMode != com.poixtig.pulso.data.prefs.AutoplayMode.OFF, onCycleAutoplayMode = { viewModel.stepAutoplayMode(1) }, onSelect = { list, i -> viewModel.playFromExplore(list, i) }, onLoadMore = { viewModel.loadMoreExplore(app) }, onRetry = { if (screenState.exploreIsMix) viewModel.openCurrentMixVideos(app) else viewModel.openCurrentAuthorVideos(app) }, onDismiss = { viewModel.dismissExploreDrawer() })
        }
        if (screenState.infoDialogTitle != null) InfoResultDialog(screenState.infoDialogTitle!!, screenState.infoDialogBody.orEmpty()) { viewModel.dismissInfoDialog() }
        // SmartTube-style compact Stats-for-Nerds HUD (zero overhead when disabled)
        if (settings.showPlayerStats && !isPausedQuickBar && !hasModalOverlay && cur != null) {
            var statsLine by remember { mutableStateOf("") }
            LaunchedEffect(cur.awemeId, settings.showPlayerStats) {
                while (true) {
                    val bps = playerHost.sampleRealtimeSpeed()
                    val spd = when {
                        bps >= 1_048_576L -> "%.1f MB/s".format(bps / 1_048_576.0)
                        bps >= 1024L -> "${bps / 1024L} KB/s"
                        else -> "0 KB/s"
                    }
                    val host = playerHost.currentLoadedHost().ifBlank { "-" }
                    val buf = "%.1fs".format(playerHost.bufferedAheadSec())
                    statsLine = "${playerState.videoWidth}×${playerState.videoHeight} · ${cur.codecLabel} · ${settings.playbackSpeed}x\nCDN: $host\n网速: $spd · 缓冲: $buf"
                    delay(1_000L)
                }
            }
            if (statsLine.isNotBlank()) {
                Box(
                    Modifier.align(Alignment.TopStart)
                        .padding(start = 24.dp, top = 74.dp)
                        .background(Color(0xAA0B0E14), RoundedCornerShape(10.dp))
                        .border(0.8.dp, Color(0x28FFFFFF), RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(statsLine, color = Color(0xDD7CE8FF), fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
        screenState.toastMessage?.let { msg ->
            Box(Modifier.align(Alignment.TopCenter).padding(top = 24.dp).background(Color(0xF212151B), RoundedCornerShape(8.dp)).border(1.dp, Color(0x44FFFFFF), RoundedCornerShape(8.dp)).padding(horizontal = 20.dp, vertical = 10.dp)) {
                Text(msg, color = PulsoColors.TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
    }
}

