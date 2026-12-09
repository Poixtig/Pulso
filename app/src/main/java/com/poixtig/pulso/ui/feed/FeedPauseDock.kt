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
internal fun QuickPauseActionBar(
    item: ShortVideoItem,
    isPlayingNow: Boolean = false,
    activeSubFeedTitle: String?,
    playbackSpeed: Float,
    positionFlow: StateFlow<Long>,
    seekPreviewMs: Long,
    rawDur: Long,
    activeChannel: FeedChannel,
    cleanScreenMode: Boolean,
    danmakuEnabled: Boolean,
    isTempDoubleSpeed: Boolean,
    onSwitchChannel: (FeedChannel) -> Unit,
    onToggleCleanScreen: () -> Unit,
    showAutoplayDirection: Boolean,
    autoplayShortLabel: String,
    resumeFocus: FocusRequester,
    searchBtnFocus: FocusRequester,
    onResume: () -> Unit,
    onComment: () -> Unit,
    onFullDesc: () -> Unit = {},
    onAuthor: () -> Unit,
    onMix: () -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    onCancelTemp2x: () -> Unit,
    onToggleDanmaku: () -> Unit,
    onCycleAutoplay: () -> Unit,
    onFocusUpToChannels: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val ctx = LocalContext.current
    val posMs by positionFlow.collectAsState()
    val livePosMs = if (seekPreviewMs >= 0L) seekPreviewMs else posMs
    val frac = (livePosMs.toFloat() / rawDur.coerceAtLeast(1L)).coerceIn(0f, 1f)
    LaunchedEffect(Unit) { delay(50); runCatching { resumeFocus.requestFocus() } }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(Color.Transparent, Color(0x8A0A0B0F), Color(0xE80A0B0F))
                )
            )
            .padding(start = 44.dp, end = 44.dp, top = 46.dp, bottom = 28.dp)
    ) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Brio-style Work Details Header (Avatar + Author + Time + Tags + Description)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    Modifier.size(34.dp)
                        .clip(CircleShape)
                        .background(Color(0xCC161823), CircleShape)
                        .border(1.5.dp, Color(0x44FFFFFF), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    if (item.authorAvatarUrl.isNotBlank()) {
                        val avReq = remember(item.authorAvatarUrl) {
                            ImageRequest.Builder(ctx).data(item.authorAvatarUrl).size(96, 96)
                                .bitmapConfig(android.graphics.Bitmap.Config.RGB_565).crossfade(false).build()
                        }
                        AsyncImage(model = avReq, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    } else {
                        Text(item.authorName.take(1).ifBlank { "抖" }, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Text(
                    "@${item.authorName}",
                    color = PulsoColors.TextPrimary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val pub = formatPublishTime(item.createTimeSec)
                if (pub.isNotBlank()) {
                    Text("· $pub", color = PulsoColors.TextMuted, fontSize = 12.sp)
                }
                Spacer(Modifier.width(4.dp))
                if (activeSubFeedTitle != null) {
                    ObsidianCapsule("$activeSubFeedTitle · 返回回推荐", accentDot = true)
                }
                if (item.mixName.isNotBlank()) {
                    ObsidianCapsule("合集 · ${item.mixName}", accentDot = true)
                }
                Text(
                    "${item.resolutionLabel} · ${item.codecLabel}${if (playbackSpeed != 1.0f) " · ${playbackSpeed}x" else ""}",
                    color = Color(0x88FFFFFF),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            if (item.desc.isNotBlank()) {
                Text(
                    item.desc,
                    color = Color(0xF0FFFFFF),
                    fontSize = 15.sp,
                    lineHeight = 21.sp,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // 2. Slim Playback Progress Bar + Timestamp
        if (rawDur > 0L) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(Modifier.weight(1f).height(3.dp).background(PulsoColors.ProgressTrack, RoundedCornerShape(2.dp))) {
                    Box(Modifier.fillMaxWidth(frac).height(3.dp).background(PulsoColors.ProgressFill, RoundedCornerShape(2.dp)))
                }
                Text(
                    "${formatMs(livePosMs)} / ${formatMs(rawDur)}",
                    color = PulsoColors.TextSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        // 3. Unified Single-Row Control Chips (DPAD_UP jumps deterministically to top-left channels!)
        Row(
            Modifier.fillMaxWidth().onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_UP) {
                    onFocusUpToChannels(); true
                } else false
            },
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                QuickBarChip(if (isPlayingNow) "暂停播放" else "继续播放", primary = true, modifier = Modifier.focusRequester(resumeFocus), onClick = onResume)
                Box(Modifier.width(1.dp).height(18.dp).background(Color(0x2EFFFFFF)))
                QuickBarChip(if (item.commentCount > 0L) "评论 ${formatCount(item.commentCount)}" else "评论", primary = false, modifier = Modifier, onClick = onComment)
                if (item.desc.isNotBlank()) QuickBarChip("完整简介", primary = false, modifier = Modifier, onClick = onFullDesc)
                if (item.authorId.isNotBlank()) QuickBarChip("作者主页", primary = false, modifier = Modifier, onClick = onAuthor)
                if (item.mixId.isNotBlank()) QuickBarChip("合集", primary = false, modifier = Modifier, onClick = onMix)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (isTempDoubleSpeed) QuickBarChip("恢复 1.0x", primary = false, modifier = Modifier, onClick = onCancelTemp2x)
                QuickBarChip("倍速 ${playbackSpeed}x", primary = false, modifier = Modifier, onClick = onCycleAutoplay)
                QuickBarChip("更多设置", primary = false, modifier = Modifier, onClick = onSettings)
            }
        }
    }
    }
}

