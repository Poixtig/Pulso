package com.poixtig.rilo.ui.live

import android.graphics.Bitmap
import android.net.Uri
import android.view.KeyEvent
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.poixtig.rilo.RiloApp
import com.poixtig.rilo.brand.RiloMiniLoader
import com.poixtig.rilo.data.api.DouyinExploreApi
import com.poixtig.rilo.data.api.DouyinSessionManager
import com.poixtig.rilo.ui.theme.RiloColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalTvMaterial3Api::class)
@Composable
fun RiloLiveScreen(
    directRoom: DouyinExploreApi.DouyinLiveRoom? = null,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val app = remember(ctx) { ctx.applicationContext as RiloApp }
    val scope = rememberCoroutineScope()

    if (directRoom != null) {
        BackHandler(enabled = true) { onDismiss() }
        DouyinLivePlayerOverlay(
            app = app,
            rooms = listOf(directRoom),
            initialIdx = 0,
            onExit = onDismiss
        )
        return
    }

    var rooms by remember { mutableStateOf<List<DouyinExploreApi.DouyinLiveRoom>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var activeRoomIdx by remember { mutableIntStateOf(-1) }
    var refreshNonce by remember { mutableIntStateOf(0) }
    val firstCardFocus = remember { FocusRequester() }
    val retryFocus = remember { FocusRequester() }

    LaunchedEffect(refreshNonce) {
        loading = true; errorMsg = null
        val list = try {
            kotlinx.coroutines.withTimeoutOrNull(14_000L) {
                DouyinExploreApi.fetchLiveRooms(app.httpClient, app.sessionManager, app.webBridge, offset = 0)
            } ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        } finally {
            loading = false
        }
        rooms = list
        if (list.isEmpty()) errorMsg = "暂未拉取到正在直播的房间（请检查网络或按刷新重试）"
        delay(60)
        if (list.isNotEmpty()) runCatching { firstCardFocus.requestFocus() }
        else runCatching { retryFocus.requestFocus() }
    }

    BackHandler(enabled = true) {
        if (activeRoomIdx >= 0) activeRoomIdx = -1 else onDismiss()
    }

    if (activeRoomIdx in rooms.indices) {
        DouyinLivePlayerOverlay(
            app = app,
            rooms = rooms,
            initialIdx = activeRoomIdx,
            onExit = { activeRoomIdx = -1 }
        )
        return
    }

    Box(
        Modifier.fillMaxSize().background(Color(0xFF161823)).padding(26.dp)
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK) {
                    onDismiss(); true
                } else false
            }
    ) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.background(RiloColors.CinemaRed, RoundedCornerShape(6.dp)).padding(horizontal = 8.dp, vertical = 3.dp)) {
                        Text("LIVE", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                    }
                    Text("抖音热门直播", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LiveActionPill("刷新直播", modifier = Modifier.focusRequester(retryFocus)) { refreshNonce++ }
                    LiveActionPill("返回视频流") { onDismiss() }
                }
            }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { RiloMiniLoader(size = 38.dp) }
                    errorMsg != null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(errorMsg!!, color = Color(0xAAFFFFFF), fontSize = 15.sp)
                    }
                    else -> LazyVerticalGrid(
                        columns = GridCells.Fixed(4),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        contentPadding = PaddingValues(4.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(rooms, key = { i, r -> "${r.roomId}_$i" }) { idx, room ->
                            LiveRoomCard(
                                room = room,
                                modifier = if (idx == 0) Modifier.focusRequester(firstCardFocus) else Modifier
                            ) { activeRoomIdx = idx }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun DouyinLivePlayerOverlay(
    app: RiloApp,
    rooms: List<DouyinExploreApi.DouyinLiveRoom>,
    initialIdx: Int,
    onExit: () -> Unit
) {
    val ctx = LocalContext.current
    var curIdx by remember { mutableIntStateOf(initialIdx.coerceIn(0, rooms.lastIndex)) }
    var backupIdx by remember { mutableIntStateOf(0) }
    var buffering by remember { mutableStateOf(true) }
    var errText by remember { mutableStateOf<String?>(null) }
    var showHud by remember { mutableStateOf(true) }
    val playerFocus = remember { FocusRequester() }

    val dsFactory = remember {
        OkHttpDataSource.Factory(app.httpClient)
            .setUserAgent(DouyinSessionManager.DESKTOP_USER_AGENT)
            .setDefaultRequestProperties(mapOf("Referer" to "https://live.douyin.com/"))
    }
    val exo = remember { ExoPlayer.Builder(ctx).build() }

    fun startRoom(r: DouyinExploreApi.DouyinLiveRoom, bIdx: Int) {
        val url = if (bIdx == 0) r.streamUrl else r.backupUrls.getOrElse(bIdx - 1) { r.streamUrl }
        val isHls = url.contains(".m3u8", ignoreCase = true)
        val mi = MediaItem.fromUri(Uri.parse(url))
        val src = if (isHls) HlsMediaSource.Factory(dsFactory).createMediaSource(mi)
        else ProgressiveMediaSource.Factory(dsFactory).createMediaSource(mi)
        buffering = true; errText = null
        exo.setMediaSource(src)
        exo.prepare()
        exo.playWhenReady = true
    }

    DisposableEffect(Unit) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                buffering = (state == Player.STATE_BUFFERING)
            }
            override fun onPlayerError(error: PlaybackException) {
                com.poixtig.rilo.diag.RiloDiagnostics.log("Live", "player err code=${error.errorCodeName} backup=$backupIdx msg=${error.message?.take(60)}")
                val r = rooms.getOrNull(curIdx)
                if (r != null && backupIdx < r.backupUrls.size) {
                    backupIdx++
                    startRoom(r, backupIdx)
                } else {
                    buffering = false
                    errText = "直播流连接失败（${error.errorCodeName}），按上下键切换其他直播间"
                }
            }
        }
        exo.addListener(listener)
        onDispose {
            exo.removeListener(listener)
            runCatching { exo.stop(); exo.release() }
        }
    }

    LaunchedEffect(curIdx) {
        backupIdx = 0
        showHud = true
        rooms.getOrNull(curIdx)?.let { startRoom(it, 0) }
        runCatching { playerFocus.requestFocus() }
        delay(3_500L)
        showHud = false
    }

    val room = rooms[curIdx]
    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .focusRequester(playerFocus).focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown) {
                    when (ev.nativeKeyEvent.keyCode) {
                        KeyEvent.KEYCODE_BACK -> { onExit(); true }
                        KeyEvent.KEYCODE_DPAD_DOWN -> { curIdx = (curIdx + 1) % rooms.size; true }
                        KeyEvent.KEYCODE_DPAD_UP -> { curIdx = (curIdx - 1 + rooms.size) % rooms.size; true }
                        KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> { showHud = !showHud; true }
                        else -> false
                    }
                } else false
            }
    ) {
        AndroidView(
            factory = { c -> SurfaceView(c).also { exo.setVideoSurfaceView(it) } },
            onRelease = { exo.clearVideoSurfaceView(it) },
            modifier = Modifier.fillMaxSize()
        )
        if (buffering) Box(Modifier.align(Alignment.Center)) { RiloMiniLoader(size = 36.dp) }
        errText?.let { e ->
            Box(Modifier.align(Alignment.Center).background(Color(0xDD161823), RoundedCornerShape(12.dp)).padding(20.dp)) {
                Text(e, color = Color.White, fontSize = 14.sp)
            }
        }
        if (showHud) {
            Row(
                Modifier.align(Alignment.BottomStart).fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xDD0B0D14))))
                    .padding(horizontal = 36.dp, vertical = 22.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.background(RiloColors.CinemaRed, RoundedCornerShape(5.dp)).padding(horizontal = 7.dp, vertical = 2.dp)) {
                            Text("LIVE · ${room.userCountStr}", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        Text("@${room.anchorName}", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                    Text(room.title, color = Color(0xCCFFFFFF), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text("上下键切换直播间 · 返回键退出", color = Color(0x99FFFFFF), fontSize = 12.sp)
            }
        }
    }
}

@kotlin.OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun LiveRoomCard(room: DouyinExploreApi.DouyinLiveRoom, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val ctx = LocalContext.current
    var f by remember { mutableStateOf(false) }
    val sc by animateFloatAsState(if (f) 1.04f else 1f, spring(0.75f, Spring.StiffnessMediumLow), label = "lr_sc")
    val coverSrc = room.coverUrl.ifBlank { room.avatarUrl }
    val imgReq = remember(coverSrc) {
        ImageRequest.Builder(ctx).data(coverSrc)
            .setHeader("Referer", "https://live.douyin.com/")
            .setHeader("User-Agent", DouyinSessionManager.DESKTOP_USER_AGENT)
            .size(320, 180).bitmapConfig(Bitmap.Config.RGB_565).crossfade(false).build()
    }
    Column(
        modifier
            .graphicsLayer { scaleX = sc; scaleY = sc }
            .background(if (f) Color(0xFF25293A) else Color(0xFF1D202E), RoundedCornerShape(12.dp))
            .border(if (f) 1.8.dp else 1.dp, if (f) RiloColors.BorderFocused else RiloColors.BorderHairline, RoundedCornerShape(12.dp))
            .onFocusChanged { f = it.isFocused }
            .focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                    onClick(); true
                } else false
            }
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(Color(0xFF12141E))) {
            AsyncImage(model = imgReq, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Box(Modifier.align(Alignment.TopStart).padding(5.dp).background(RiloColors.CinemaRed, RoundedCornerShape(5.dp)).padding(horizontal = 6.dp, vertical = 2.dp)) {
                Text("LIVE · ${room.userCountStr}", color = Color.White, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
            }
        }
        Text(room.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("@${room.anchorName}", color = Color(0xAAFFFFFF), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@kotlin.OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun LiveActionPill(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    Box(
        modifier
            .background(if (f) RiloColors.ItemFocused else Color(0xFF222430), RoundedCornerShape(999.dp))
            .border(1.5.dp, if (f) Color.White else Color(0x28FFFFFF), RoundedCornerShape(999.dp))
            .onFocusChanged { f = it.isFocused }
            .focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                    onClick(); true
                } else false
            }
            .padding(horizontal = 16.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) { Text(label, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
}
