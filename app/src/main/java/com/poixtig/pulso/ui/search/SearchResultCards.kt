package com.poixtig.pulso.ui.search

import android.graphics.Bitmap
import android.view.KeyEvent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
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
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.poixtig.pulso.data.api.SearchUserItem
import com.poixtig.pulso.data.api.ShortVideoItem
import com.poixtig.pulso.ui.icons.HeartVectorIcon
import com.poixtig.pulso.ui.theme.PulsoColors

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun SearchVideoCard(item: ShortVideoItem, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val ctx = LocalContext.current
    var f by remember { mutableStateOf(false) }
    val sc by animateFloatAsState(if (f) 1.05f else 1f, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow), label = "svc_sc")
    val imgReq = remember(item.coverUrl) {
        ImageRequest.Builder(ctx).data(item.coverUrl).size(360, 202).bitmapConfig(Bitmap.Config.RGB_565).crossfade(false).build()
    }
    Column(
        modifier
            .graphicsLayer { scaleX = sc; scaleY = sc }
            .shadow(if (f) 12.dp else 0.dp, RoundedCornerShape(14.dp))
            .background(if (f) Color(0xFF252936) else Color(0xFF161820), RoundedCornerShape(14.dp))
            .border(if (f) 2.dp else 0.75.dp, if (f) Color.White else Color(0x18FFFFFF), RoundedCornerShape(14.dp))
            .onFocusChanged { f = it.isFocused }.focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                    onClick(); true
                } else false
            }
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(9.dp)).background(Color(0xFF10121A))) {
            AsyncImage(model = imgReq, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Row(
                Modifier.align(Alignment.BottomEnd).padding(5.dp).background(Color(0x99000000), RoundedCornerShape(5.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                HeartVectorIcon(Color.White, filled = false, size = 10.dp)
                Text(formatSearchNum(item.likeCount), color = Color.White, fontSize = 10.sp)
            }
        }
        Text(item.desc.ifBlank { "@${item.authorName}" }, color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 16.5.sp)
        Text("@${item.authorName}", color = Color(0x99FFFFFF), fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun SearchUserCard(user: SearchUserItem, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val ctx = LocalContext.current
    var f by remember { mutableStateOf(false) }
    val sc by animateFloatAsState(if (f) 1.04f else 1f, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow), label = "suc_sc")
    val imgReq = remember(user.avatarUrl) {
        ImageRequest.Builder(ctx).data(user.avatarUrl).size(96, 96).bitmapConfig(Bitmap.Config.RGB_565).crossfade(false).build()
    }
    Row(
        modifier.fillMaxWidth()
            .graphicsLayer { scaleX = sc; scaleY = sc }
            .shadow(if (f) 10.dp else 0.dp, RoundedCornerShape(14.dp))
            .background(if (f) Color.White else Color(0xFF161820), RoundedCornerShape(14.dp))
            .border(0.75.dp, if (f) Color.White else Color(0x18FFFFFF), RoundedCornerShape(14.dp))
            .onFocusChanged { f = it.isFocused }.focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                    onClick(); true
                } else false
            }
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(model = imgReq, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(48.dp).clip(CircleShape).background(Color(0xFF10121A)))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(user.nickname, color = if (f) Color(0xFF0E1015) else Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (user.followerCount > 0L) {
                Text("粉丝 ${formatSearchNum(user.followerCount)}", color = if (f) Color(0xFF4A5060) else PulsoColors.TextSecondary, fontSize = 11.5.sp, fontWeight = FontWeight.Medium)
            }
            if (user.signature.isNotBlank()) {
                Text(user.signature, color = if (f) Color(0xFF5A6070) else Color(0x99FFFFFF), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun SearchPill(label: String, active: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var f by remember { mutableStateOf(false) }
    val sc by animateFloatAsState(if (f) 1.06f else 1f, spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMedium), label = "pill_sc")
    Box(
        modifier
            .graphicsLayer { scaleX = sc; scaleY = sc }
            .shadow(if (f) 8.dp else 0.dp, RoundedCornerShape(999.dp))
            .background(when { f -> Color.White; active -> Color(0x2EFFFFFF); else -> Color(0x16FFFFFF) }, RoundedCornerShape(999.dp))
            .onFocusChanged { f = it.isFocused }.focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                    onClick(); true
                } else false
            }
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (f) Color(0xFF0E1015) else Color.White,
            fontSize = 13.sp,
            fontWeight = if (f || active) FontWeight.Bold else FontWeight.Medium
        )
    }
}

internal fun formatSearchNum(n: Long): String = when {
    n >= 100_000_000L -> String.format("%.1f亿", n / 100_000_000f)
    n >= 10_000L -> String.format("%.1fw", n / 10_000f)
    else -> n.toString()
}
