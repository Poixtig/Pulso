package com.poixtig.pulso.ui.feed

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.poixtig.pulso.data.api.FeedChannel
import com.poixtig.pulso.data.api.ShortVideoItem
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.bitmapConfig
import coil3.request.crossfade
import com.poixtig.pulso.ui.theme.PulsoColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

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
    settingsFocus: FocusRequester = remember { FocusRequester() },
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
    onFocusUpToSearch: () -> Unit = onFocusUpToChannels,
    onFocusDownNextVideo: () -> Unit = {},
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
                    Text("· $pub", color = PulsoColors.TextMuted, fontSize = 13.sp)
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
                    color = PulsoColors.TextMuted,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }
            if (item.desc.isNotBlank()) {
                Text(
                    item.desc,
                    color = PulsoColors.TextPrimary,
                    fontSize = 16.sp,
                    lineHeight = 23.sp,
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
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        // 3. Streamlined Single-Row Control Chips with spatial left/right DPAD_UP continuity
        val leftUpMod = Modifier.onPreviewKeyEvent { ev ->
            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (ev.nativeKeyEvent.keyCode) {
                KeyEvent.KEYCODE_DPAD_UP -> { onFocusUpToChannels(); true }
                KeyEvent.KEYCODE_DPAD_DOWN -> { onFocusDownNextVideo(); true }
                else -> false
            }
        }
        val rightUpMod = Modifier.onPreviewKeyEvent { ev ->
            if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (ev.nativeKeyEvent.keyCode) {
                KeyEvent.KEYCODE_DPAD_UP -> { onFocusUpToSearch(); true }
                KeyEvent.KEYCODE_DPAD_DOWN -> { onFocusDownNextVideo(); true }
                else -> false
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(modifier = leftUpMod, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                QuickBarChip(if (isPlayingNow) "暂停播放" else "继续播放", primary = true, modifier = Modifier.focusRequester(resumeFocus), onClick = onResume)
                Box(Modifier.width(1.dp).height(18.dp).background(Color(0x2EFFFFFF)))
                QuickBarChip(if (item.commentCount > 0L) "评论 ${formatCount(item.commentCount)}" else "评论", primary = false, modifier = Modifier, onClick = onComment)
                if (item.desc.isNotBlank()) QuickBarChip("简介", primary = false, modifier = Modifier, onClick = onFullDesc)
                if (item.authorId.isNotBlank()) QuickBarChip("作者主页", primary = false, modifier = Modifier, onClick = onAuthor)
                if (item.mixId.isNotBlank()) QuickBarChip("合集", primary = false, modifier = Modifier, onClick = onMix)
            }
            Row(modifier = rightUpMod, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                val speedLabel = if (isTempDoubleSpeed) "倍速 2.0x · 恢复" else "倍速 ${playbackSpeed}x"
                QuickBarChip(speedLabel, primary = false, modifier = Modifier, onClick = if (isTempDoubleSpeed) onCancelTemp2x else onCycleAutoplay)
                QuickBarChip("更多设置", primary = false, modifier = Modifier.focusRequester(settingsFocus), onClick = onSettings)
            }
        }
    }
    }
}

