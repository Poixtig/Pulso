package com.poixtig.pulso.ui.feed

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.bitmapConfig
import coil3.request.crossfade
import com.poixtig.pulso.data.api.ShortVideoItem
import com.poixtig.pulso.ui.icons.CommentVectorIcon
import com.poixtig.pulso.ui.icons.HeartVectorIcon
import com.poixtig.pulso.ui.icons.ShareVectorIcon
import com.poixtig.pulso.ui.icons.StarVectorIcon

/**
 * TV-calibrated frameless right-side Author Avatar + Interaction Stats rail.
 * Positioned with bottom=58.dp, spacedBy=22.dp, and +6.dp lift under Avatar per real TV display feedback.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun FeedRightRail(
    ctx: Context,
    item: ShortVideoItem,
    isPortraitVideo: Boolean = false,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(end = if (isPortraitVideo) 56.dp else 42.dp, bottom = 96.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(28.dp)
    ) {
        Column(
            modifier = Modifier.padding(bottom = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                Modifier.size(48.dp)
                    .clip(CircleShape)
                    .background(Color(0xCC161823), CircleShape)
                    .border(1.5.dp, Color(0xCCFFFFFF), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (item.authorAvatarUrl.isNotBlank()) {
                    val avReq = remember(item.authorAvatarUrl) {
                        ImageRequest.Builder(ctx).data(item.authorAvatarUrl).size(96, 96)
                            .bitmapConfig(android.graphics.Bitmap.Config.RGB_565).crossfade(false).build()
                    }
                    AsyncImage(
                        model = avReq,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        item.authorName.take(1).ifBlank { "抖" },
                        color = Color(0xFFE4E7EE),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        FramelessStatItem(label = formatCount(item.likeCount)) {
            HeartVectorIcon(
                color = if (item.isLiked) Color(0xFFFE2C55) else Color(0xE8FFFFFF),
                filled = item.isLiked,
                size = 26.dp
            )
        }
        FramelessStatItem(label = formatCount(item.commentCount)) {
            CommentVectorIcon(color = Color(0xE8FFFFFF), filled = false, size = 26.dp)
        }
        FramelessStatItem(label = formatCount(item.collectCount)) {
            StarVectorIcon(
                color = if (item.isCollected) Color(0xFFFFD046) else Color(0xE8FFFFFF),
                filled = item.isCollected,
                size = 26.dp
            )
        }
        FramelessStatItem(label = formatCount(item.shareCount)) {
            ShareVectorIcon(color = Color(0xE8FFFFFF), size = 26.dp)
        }
    }
}
