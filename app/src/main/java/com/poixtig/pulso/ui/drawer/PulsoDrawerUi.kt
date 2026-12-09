package com.poixtig.pulso.ui.drawer

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.poixtig.pulso.BuildConfig
import com.poixtig.pulso.data.api.FeedChannel
import com.poixtig.pulso.data.api.FeedFetchDiagnostic
import com.poixtig.pulso.data.prefs.PulsoSettings
import com.poixtig.pulso.ui.feed.FeedScreenState
import com.poixtig.pulso.ui.feed.FeedViewModel
import com.poixtig.pulso.ui.feed.*
import com.poixtig.pulso.ui.icons.SearchVectorIcon
import com.poixtig.pulso.ui.theme.LocalPulsoPalette

private var lastDrawerCategory: DrawerCategory = DrawerCategory.PLAYBACK

@OptIn(ExperimentalTvMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun PulsoSettingsDrawer(
    viewModel: FeedViewModel,
    screenState: FeedScreenState,
    settings: PulsoSettings,
    diagnostic: FeedFetchDiagnostic,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val pal = LocalPulsoPalette.current
    var activeCategory by remember { mutableStateOf(lastDrawerCategory) }
    val catFocusRequesters = remember { DrawerCategory.entries.associateWith { FocusRequester() } }
    val subpageFirstFocus = remember { FocusRequester() }

    BackHandler(enabled = true) { viewModel.closeDrawer() }
    LaunchedEffect(Unit) { runCatching { catFocusRequesters[activeCategory]?.requestFocus() } }

    Box(
        modifier = modifier.fillMaxSize().background(Color(0xA805060A))
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_MENU)) {
                    viewModel.closeDrawer(); true
                } else false
            },
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth(0.88f)
                .fillMaxHeight(0.88f)
                .clip(RoundedCornerShape(26.dp))
                .background(Color(0xF512141A), RoundedCornerShape(26.dp))
                .border(0.75.dp, Color(0x1EFFFFFF), RoundedCornerShape(26.dp))
        ) {
            // Left Sidebar: Pinned non-scrolling header + scrollable bounded category list
            Column(
                modifier = Modifier.weight(0.32f).fillMaxHeight()
                    .background(Color(0xFF0E1015))
                    .padding(horizontal = 20.dp, vertical = 22.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Pulso", color = pal.textPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(2.dp))
                        Text(diagnostic.cookieHealth.label, color = pal.textMuted, fontSize = 11.5.sp)
                    }
                    var sf by remember { mutableStateOf(false) }
                    Box(
                        Modifier.size(38.dp)
                            .background(if (sf) Color.White else Color(0x18FFFFFF), CircleShape)
                            .focusProperties { up = FocusRequester.Cancel; left = FocusRequester.Cancel }
                            .onFocusChanged { sf = it.isFocused }.focusable()
                            .onPreviewKeyEvent { ev ->
                                if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.repeatCount == 0 && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                                    viewModel.closeDrawer(); viewModel.openSearchScreen(); true
                                } else false
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        SearchVectorIcon(if (sf) Color(0xFF0E1015) else pal.textPrimary, 17.dp)
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChannelPill(
                        "推荐", settings.activeChannel == FeedChannel.RECOMMEND,
                        Modifier.weight(1f).focusProperties { left = FocusRequester.Cancel }
                    ) { viewModel.switchChannel(FeedChannel.RECOMMEND) }
                    ChannelPill(
                        "关注", settings.activeChannel == FeedChannel.FOLLOW,
                        Modifier.weight(1f)
                    ) { viewModel.switchChannel(FeedChannel.FOLLOW) }
                    ChannelPill(
                        "精选", settings.activeChannel == FeedChannel.FEATURED || screenState.jingxuanOpen,
                        Modifier.weight(1f)
                    ) { viewModel.openJingxuanScreen() }
                }
                Spacer(Modifier.height(10.dp))
                DrawerRow(
                    "刷新当前推荐流", "#${diagnostic.refreshIndex}",
                    modifier = Modifier.focusProperties { left = FocusRequester.Cancel }
                ) { viewModel.manualRefreshPool() }
                Spacer(Modifier.height(12.dp))
                Box(Modifier.fillMaxWidth().height(0.75.dp).background(Color(0x14FFFFFF)))
                Spacer(Modifier.height(10.dp))

                Column(
                    modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val entries = DrawerCategory.entries
                    entries.forEachIndexed { idx, cat ->
                        val subtitle = when (cat) {
                            DrawerCategory.ACCOUNT -> if (settings.cachedNickname.isNotBlank()) "@${settings.cachedNickname}" else if (settings.hasUserCookie) "待校验" else "访客态"
                            DrawerCategory.PLAYBACK -> "${settings.playbackSpeed}x · ${settings.qualityPref.label}"
                            DrawerCategory.DISPLAY -> "玻璃·${settings.liquidGlassMode.label} · ${if (settings.danmakuEnabled) "弹幕开" else "清屏"}"
                            DrawerCategory.STORAGE -> "已看 ${screenState.watchedRecordCount} 条"
                            DrawerCategory.DIAGNOSTICS -> "v${BuildConfig.VERSION_NAME}"
                        }
                        val isLast = idx == entries.lastIndex
                        CategoryNavItem(
                            category = cat, subtitle = subtitle, selected = activeCategory == cat,
                            modifier = Modifier.focusRequester(catFocusRequesters[cat]!!)
                                .focusProperties {
                                    left = FocusRequester.Cancel
                                    if (isLast) down = FocusRequester.Cancel
                                }
                                .onFocusChanged { if (it.isFocused) { activeCategory = cat; lastDrawerCategory = cat } }
                                .onPreviewKeyEvent { ev ->
                                    if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                                        activeCategory = cat; lastDrawerCategory = cat
                                        runCatching { subpageFirstFocus.requestFocus() }
                                        true
                                    } else false
                                }
                        )
                    }
                }
            }

            Box(Modifier.width(0.75.dp).fillMaxHeight().background(Color(0x1AFFFFFF)))

            // Right Detail Pane: Smooth AnimatedContent + guaranteed DPAD_LEFT return to sidebar
            Column(
                modifier = Modifier.weight(0.68f).fillMaxHeight()
                    .padding(horizontal = 30.dp, vertical = 24.dp)
                    .onKeyEvent { ev ->
                        if (ev.type == KeyEventType.KeyDown && ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                            runCatching { catFocusRequesters[activeCategory]?.requestFocus() }
                            true
                        } else false
                    }
            ) {
                Text(activeCategory.title, color = pal.textPrimary, fontSize = 23.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text("确认键/右键切换选项 · 左键返回分类 · 返回键一键关闭", color = pal.textMuted, fontSize = 12.5.sp)
                Spacer(Modifier.height(14.dp))

                AnimatedContent(
                    targetState = activeCategory,
                    transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(100)) },
                    modifier = Modifier.weight(1f),
                    label = "settings_category_pane"
                ) { cat ->
                    Column(
                        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        when (cat) {
                            DrawerCategory.ACCOUNT -> AccountSettingsPanel(context, viewModel, screenState, settings, diagnostic, subpageFirstFocus)
                            DrawerCategory.PLAYBACK -> PlaybackSettingsPanel(viewModel, screenState, settings, subpageFirstFocus)
                            DrawerCategory.DISPLAY -> DisplaySettingsPanel(context, viewModel, screenState, settings, subpageFirstFocus)
                            DrawerCategory.STORAGE -> StorageSettingsPanel(context, viewModel, screenState, settings, diagnostic, subpageFirstFocus)
                            DrawerCategory.DIAGNOSTICS -> DiagnosticsSettingsPanel(context, viewModel, screenState, subpageFirstFocus)
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        }
    }
}
