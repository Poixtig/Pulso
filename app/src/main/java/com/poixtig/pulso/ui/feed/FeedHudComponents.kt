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
import androidx.compose.ui.graphics.graphicsLayer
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

@Composable
internal fun PulsoClockCapsule(modifier: Modifier = Modifier) {
    var clockText by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        val fmt = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
        while (true) {
            clockText = fmt.format(java.util.Date())
            delay(15_000L)
        }
    }
    if (clockText.isNotBlank()) {
        Box(
            modifier
                .background(Color(0x660E1013), RoundedCornerShape(999.dp))
                .border(0.75.dp, Color(0x26FFFFFF), RoundedCornerShape(999.dp))
                .padding(horizontal = 12.dp, vertical = 4.dp)
        ) {
            Text(
                text = clockText,
                color = Color(0xCCFFFFFF),
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}


@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun ObsidianCapsule(text: String, accentDot: Boolean = false) {
    Row(Modifier.background(PulsoColors.SurfaceCapsule, RoundedCornerShape(6.dp)).border(1.dp, PulsoColors.BorderHairline, RoundedCornerShape(6.dp)).padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (accentDot) { Box(Modifier.size(5.dp).background(Color(0xCCFFFFFF), CircleShape)); Spacer(Modifier.width(6.dp)) }
        Text(text, color = PulsoColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}


@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun TopLeftSearchCircleButton(modifier: Modifier, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    val s by animateFloatAsState(
        targetValue = if (f) 1.1f else 1.0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        label = "search_btn_scale"
    )
    Box(
        modifier = modifier
            .graphicsLayer { scaleX = s; scaleY = s }
            .size(46.dp)
            .onFocusChanged { f = it.isFocused }
            .focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                    onClick(); true
                } else false
            }
            .shadow(if (f) 16.dp else 8.dp, CircleShape)
            .background(if (f) PulsoColors.ItemFocusedWhite else PulsoColors.GlassSurface, CircleShape)
            .border(if (f) 2.dp else 1.dp, if (f) Color.White else Color(0x38FFFFFF), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        androidx.compose.foundation.Canvas(Modifier.size(20.dp)) {
            val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.4.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)
            val tint = if (f) PulsoColors.TextOnWhite else Color.White
            val r = size.minDimension * 0.34f
            val cx = size.width * 0.42f
            val cy = size.height * 0.42f
            drawCircle(color = tint, radius = r, center = androidx.compose.ui.geometry.Offset(cx, cy), style = stroke)
            drawLine(
                color = tint,
                start = androidx.compose.ui.geometry.Offset(cx + r * 0.72f, cy + r * 0.72f),
                end = androidx.compose.ui.geometry.Offset(size.width * 0.88f, size.height * 0.88f),
                strokeWidth = 2.4.dp.toPx(),
                cap = androidx.compose.ui.graphics.StrokeCap.Round
            )
        }
    }
}


@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun FramelessStatItem(label: String, icon: @Composable () -> Unit) {
    Column(
        Modifier.heightIn(min = 44.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        icon()
        Text(label.ifBlank { " " }, color = Color(0xE8FFFFFF), fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun ChannelSquareTab(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (f) 1.06f else 1f, spring(0.82f, 400f), label = "ch_sq_sc")
    val bg = when {
        f -> Color.White
        selected -> Color(0x28FFFFFF)
        else -> Color.Transparent
    }
    val fg = when {
        f -> Color(0xFF0E1015)
        selected -> Color.White
        else -> Color(0xB8FFFFFF)
    }
    Row(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .shadow(if (f) 10.dp else 0.dp, RoundedCornerShape(999.dp))
            .onFocusChanged { f = it.isFocused }
            .focusable()
            .background(bg, RoundedCornerShape(999.dp))
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) { onClick(); true } else false
            }
            .padding(horizontal = 16.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (selected && !f) {
            Box(Modifier.size(5.dp).background(Color(0xFFFE2C55), CircleShape))
        }
        Text(label, color = fg, fontSize = 15.sp, fontWeight = if (f || selected) FontWeight.SemiBold else FontWeight.Medium)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun QuickBarChip(label: String, primary: Boolean, modifier: Modifier, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (f) 1.06f else 1.0f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f),
        label = "qbar_chip_scale"
    )
    val bg = when {
        f -> Color.White
        primary -> Color(0x2BFFFFFF)
        else -> Color(0x18FFFFFF)
    }
    val fg = if (f) Color(0xFF0E1015) else Color(0xF0FFFFFF)
    Box(
        modifier = modifier
            .graphicsLayer(scaleX = scale, scaleY = scale)
            .shadow(if (f) 12.dp else 0.dp, RoundedCornerShape(999.dp))
            .onFocusChanged { f = it.isFocused }
            .focusable()
            .background(bg, RoundedCornerShape(999.dp))
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) { onClick(); true } else false
            }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = fg, fontSize = 15.sp, fontWeight = if (f) FontWeight.SemiBold else FontWeight.Medium)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun ScopedBottomProgressBar(
    visible: Boolean,
    positionFlow: StateFlow<Long>,
    seekPreviewMs: Long,
    rawDur: Long,
    seekBarActive: Boolean,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(visible = visible, enter = fadeIn(tween(120)), exit = fadeOut(tween(180)), modifier = modifier) {
        val posMs by positionFlow.collectAsState()
        val livePosMs = if (seekPreviewMs >= 0L) seekPreviewMs else posMs
        val frac = (livePosMs.toFloat() / rawDur.coerceAtLeast(1L)).coerceIn(0f, 1f)
        Column(Modifier.fillMaxWidth().padding(horizontal = 48.dp, vertical = 18.dp)) {
            if (rawDur > 0L) {
                Row(Modifier.fillMaxWidth().padding(bottom = 5.dp), horizontalArrangement = Arrangement.End) {
                    Text("${formatMs(livePosMs)} / ${formatMs(rawDur)}", color = PulsoColors.TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
            val barH = if (seekBarActive) 6.dp else 2.5.dp
            Box(Modifier.fillMaxWidth().height(14.dp), contentAlignment = Alignment.CenterStart) {
                Box(Modifier.fillMaxWidth().height(barH).background(PulsoColors.ProgressTrack, RoundedCornerShape(3.dp))) {
                    Box(Modifier.fillMaxWidth(frac).height(barH).background(PulsoColors.ProgressFill, RoundedCornerShape(3.dp)))
                }
                if (seekBarActive) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (frac > 0.005f) Spacer(Modifier.weight(frac.coerceIn(0.005f, 0.995f)))
                        Box(Modifier.size(12.dp).background(Color.White, CircleShape))
                        if (frac < 0.995f) Spacer(Modifier.weight((1f - frac).coerceIn(0.005f, 0.995f)))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun ScopedAutoplayPreviewPill(
    positionFlow: StateFlow<Long>,
    rawDur: Long,
    dirText: String,
    nextTitle: String,
    modifier: Modifier = Modifier
) {
    val showPill by remember(positionFlow, rawDur) {
        positionFlow.map { pos -> pos > 0L && (rawDur - pos) in 200L..4_000L }.distinctUntilChanged()
    }.collectAsState(initial = false)
    AnimatedVisibility(visible = showPill, enter = fadeIn(tween(180)), exit = fadeOut(tween(180)), modifier = modifier) {
        Row(Modifier.background(Color(0xD812151C), RoundedCornerShape(12.dp)).border(1.dp, Color(0x38FFFFFF), RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(5.dp).background(Color.White, CircleShape))
            Text("$dirText：《$nextTitle》", color = PulsoColors.TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun RightRailActionItem(
    label: String,
    onClick: () -> Unit,
    icon: @Composable () -> Unit
) {
    var f by remember { mutableStateOf(false) }
    val sc by animateFloatAsState(if (f) 1.12f else 1f, spring(0.75f, Spring.StiffnessMediumLow), label = "rr_sc")
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(
            Modifier.size(42.dp)
                .graphicsLayer { scaleX = sc; scaleY = sc }
                .background(if (f) PulsoColors.ItemFocused else Color.Transparent, CircleShape)
                .border(if (f) 1.5.dp else 0.dp, if (f) PulsoColors.BorderFocused else Color.Transparent, CircleShape)
                .onFocusChanged { f = it.isFocused }
                .focusable()
                .onPreviewKeyEvent { ev ->
                    if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                        onClick(); true
                    } else false
                },
            contentAlignment = Alignment.Center
        ) { icon() }
        Text(label, color = if (f) Color.White else Color(0xDDFFFFFF), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}
