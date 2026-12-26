package com.poixtig.pulso.ui.feed

import android.content.Context
import android.view.SurfaceView
import android.view.TextureView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.bitmapConfig
import coil3.request.crossfade
import com.poixtig.pulso.data.api.ShortVideoItem
import com.poixtig.pulso.player.PlayerUiState
import com.poixtig.pulso.player.SinglePlayerHost

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun FeedMediaLayer(
    ctx: Context,
    cur: ShortVideoItem?,
    playerHost: SinglePlayerHost,
    playerState: PlayerUiState,
    useTextureViewFallback: Boolean,
    hasModalOverlay: Boolean,
    focusReq: FocusRequester,
    ratio: Float,
    isPortraitVideo: Boolean,
    commentDrawerOpen: Boolean,
    commentRightShift: Dp,
    pauseVideoScale: Float,
    imageSlideIndex: Int,
    imageSlideManualPaused: Boolean
) {
    val bgCoverUrl = cur?.coverUrl.orEmpty()
    val landscapeEndPad = if (!isPortraitVideo && commentDrawerOpen) 412.dp else 0.dp
    val portraitShift = if (isPortraitVideo) commentRightShift else 0.dp
    val effectiveScale = if (!isPortraitVideo && commentDrawerOpen) 1.0f else pauseVideoScale
    Box(
        Modifier.fillMaxSize()
            .padding(end = landscapeEndPad)
            .graphicsLayer {
                translationX = -portraitShift.toPx()
                scaleX = effectiveScale
                scaleY = effectiveScale
            }
    ) {
        val fitByWidth = (commentDrawerOpen && !isPortraitVideo) || ratio >= 16f / 9f
        val surfaceMod = if (fitByWidth) Modifier.align(Alignment.Center).fillMaxWidth().aspectRatio(ratio)
        else Modifier.align(Alignment.Center).fillMaxHeight().aspectRatio(ratio)

        Box(surfaceMod.focusRequester(focusReq).focusable(enabled = !hasModalOverlay)) {
            if (useTextureViewFallback) {
                AndroidView(
                    factory = { c -> TextureView(c).also { playerHost.exoPlayer.setVideoTextureView(it) } },
                    onRelease = { playerHost.exoPlayer.clearVideoTextureView(it) },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                AndroidView(
                    factory = { c -> SurfaceView(c).also { playerHost.exoPlayer.setVideoSurfaceView(it) } },
                    onRelease = { playerHost.exoPlayer.clearVideoSurfaceView(it) },
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Full-screen image post carousel (RGB_565 1080p cap + fallback + page indicator pill)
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
                            val hint = if (imageSlideManualPaused) "已暂停轮播 · 左右键翻页" else "左右键翻页"
                            Text(
                                "${safeIdx + 1} / ${cur.imageUrls.size} · $hint",
                                color = Color(0xE6FFFFFF),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            // Instant-snap anti-black-screen cover curtain (0ms entry, 180ms smooth crossfade once first frame renders)
            AnimatedVisibility(
                visible = cur?.isImagePost != true && !playerState.firstFrameRendered && bgCoverUrl.isNotBlank(),
                enter = EnterTransition.None,
                exit = fadeOut(tween(180)),
                modifier = Modifier.fillMaxSize()
            ) {
                val coverReq = remember(bgCoverUrl) {
                    ImageRequest.Builder(ctx).data(bgCoverUrl).size(540, 960)
                        .bitmapConfig(android.graphics.Bitmap.Config.RGB_565).crossfade(false).build()
                }
                AsyncImage(
                    model = coverReq,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}
