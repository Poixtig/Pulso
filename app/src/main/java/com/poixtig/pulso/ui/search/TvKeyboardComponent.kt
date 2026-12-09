package com.poixtig.pulso.ui.search

import android.view.KeyEvent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import kotlinx.coroutines.delay

/**
 * Scope-isolated Apple tvOS Search Keyboard panel.
 * Typing here only recomposes this panel (zero full-screen recomposition),
 * with silky spring keycaps, AnimatedContent 9-key/full-keyboard switch,
 * and an ergonomic animated Pinyin Candidate Bar that returns focus to the keyboard after selection.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun TvKeyboardPanel(
    query: String,
    errorMsg: String?,
    pinyinCandidates: List<String>,
    imeMode: Boolean,
    nineKeyMode: Boolean,
    crossWheelKey: Pair<String, String>?,
    lastWheelDigit: String,
    searchBtnFocus: FocusRequester,
    inputBoxFocus: FocusRequester,
    imeFocus: FocusRequester,
    crossWheelFocus: FocusRequester,
    nineKeyFocusMap: MutableMap<String, FocusRequester>,
    onQueryChange: (String) -> Unit,
    onToggleNineKey: () -> Unit,
    onEnterIme: () -> Unit,
    onRunSearch: () -> Unit,
    onOpenCrossWheel: (String, String) -> Unit,
    onCloseCrossWheel: () -> Unit,
    onCommitCandidate: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val fullKeyFirstFocus = remember { FocusRequester() }

    Box(
        Modifier.width(380.dp).fillMaxHeight()
            .background(Color(0xEB12141B), RoundedCornerShape(24.dp))
            .border(0.75.dp, Color(0x1EFFFFFF), RoundedCornerShape(24.dp))
            .padding(18.dp)
    ) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("搜索抖音", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                SearchPill(if (nineKeyMode) "全键盘" else "九宫格") { onToggleNineKey() }
            }

            if (imeMode) {
                Box(
                    Modifier.fillMaxWidth()
                        .background(Color(0xCC181B26), RoundedCornerShape(12.dp))
                        .border(1.5.dp, Color.White, RoundedCornerShape(12.dp))
                        .padding(horizontal = 13.dp, vertical = 10.dp)
                ) {
                    BasicTextField(
                        value = query,
                        onValueChange = { if (it.length <= 32) onQueryChange(it) },
                        singleLine = true,
                        textStyle = TextStyle(color = Color.White, fontSize = 14.5.sp),
                        cursorBrush = SolidColor(Color.White),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { onRunSearch() }),
                        modifier = Modifier.fillMaxWidth().focusRequester(imeFocus).onPreviewKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_SEARCH)) {
                                onRunSearch(); true
                            } else false
                        }
                    )
                }
            } else {
                var bf by remember { mutableStateOf(false) }
                Box(
                    Modifier.fillMaxWidth().focusRequester(inputBoxFocus)
                        .background(if (bf) Color.White else Color(0x16FFFFFF), RoundedCornerShape(12.dp))
                        .onFocusChanged { bf = it.isFocused }.focusable()
                        .onPreviewKeyEvent { ev ->
                            if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                                onEnterIme(); true
                            } else false
                        }
                        .padding(horizontal = 13.dp, vertical = 10.dp)
                ) {
                    Text(
                        if (query.isBlank()) "输拼音首字母、呼出输入法或扫码" else query,
                        color = if (bf) Color(0xFF0E1015) else if (query.isBlank()) Color(0x80FFFFFF) else Color.White,
                        fontSize = 14.sp,
                        fontWeight = if (query.isNotBlank()) FontWeight.Medium else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Spacious Animated Pinyin Candidate Bar directly above the keyboard
            AnimatedVisibility(
                visible = query.isNotBlank() && pinyinCandidates.isNotEmpty(),
                enter = fadeIn(tween(150)) + expandVertically(tween(180)),
                exit = fadeOut(tween(100)) + shrinkVertically(tween(140))
            ) {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    items(pinyinCandidates.size, key = { "${pinyinCandidates[it]}_$it" }) { idx ->
                        val word = pinyinCandidates[idx]
                        TvOsCandidateChip(word) {
                            onCommitCandidate(word)
                            // Return focus back to the keyboard immediately for effortless continuous input
                            runCatching {
                                if (nineKeyMode) nineKeyFocusMap[lastWheelDigit]?.requestFocus()
                                else fullKeyFirstFocus.requestFocus()
                            }
                        }
                    }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SearchPill("搜索", active = true, modifier = Modifier.weight(1.1f).focusRequester(searchBtnFocus)) { onRunSearch() }
                SearchPill("退格", modifier = Modifier.weight(0.9f)) { if (query.isNotEmpty()) onQueryChange(query.dropLast(1)) }
                SearchPill("清空", modifier = Modifier.weight(0.9f)) { onQueryChange("") }
            }
            if (!errorMsg.isNullOrBlank()) {
                Text(errorMsg, color = Color(0xFFFF7B8E), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }

            // Smooth Apple tvOS animated switch between 9-Key and Full Keyboard
            AnimatedContent(
                targetState = nineKeyMode,
                transitionSpec = {
                    (fadeIn(tween(180)) + scaleIn(initialScale = 0.96f, animationSpec = tween(180))) togetherWith
                        (fadeOut(tween(120)) + scaleOut(targetScale = 0.97f, animationSpec = tween(120)))
                },
                modifier = Modifier.fillMaxWidth().weight(1f),
                label = "pulso_kbd_mode"
            ) { isNine ->
                if (isNine) {
                    val t9Rows = remember {
                        listOf(
                            listOf("1" to "", "2" to "ABC", "3" to "DEF"),
                            listOf("4" to "GHI", "5" to "JKL", "6" to "MNO"),
                            listOf("7" to "PQRS", "8" to "TUV", "9" to "WXYZ"),
                            listOf("清空" to "", "0" to "", "退格" to "")
                        )
                    }
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        t9Rows.forEach { row ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { (digit, letters) ->
                                    val req = nineKeyFocusMap.getOrPut(digit) { FocusRequester() }
                                    TvOsKeyCap(
                                        primary = digit,
                                        secondary = letters,
                                        height = 50.dp,
                                        modifier = Modifier.weight(1f).focusRequester(req)
                                    ) {
                                        when (digit) {
                                            "清空" -> onQueryChange("")
                                            "退格" -> if (query.isNotEmpty()) onQueryChange(query.dropLast(1))
                                            "1", "0" -> if (query.length < 32) onQueryChange(query + digit)
                                            else -> onOpenCrossWheel(digit, letters)
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val qwertyRows = remember {
                        listOf(
                            listOf("A", "B", "C", "D", "E", "F"),
                            listOf("G", "H", "I", "J", "K", "L"),
                            listOf("M", "N", "O", "P", "Q", "R"),
                            listOf("S", "T", "U", "V", "W", "X"),
                            listOf("Y", "Z", "1", "2", "3", "4"),
                            listOf("5", "6", "7", "8", "9", "0")
                        )
                    }
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        qwertyRows.forEachIndexed { rIdx, rKeys ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                rKeys.forEachIndexed { cIdx, k ->
                                    val mod = if (rIdx == 0 && cIdx == 0) Modifier.weight(1f).focusRequester(fullKeyFirstFocus) else Modifier.weight(1f)
                                    TvOsKeyCap(primary = k, secondary = "", height = 34.dp, modifier = mod) {
                                        if (query.length < 32) onQueryChange(query + k)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            SearchPill("返回视频流", modifier = Modifier.fillMaxWidth()) { onDismiss() }
        }

        // Animated Apple tvOS Cross-Wheel Letter Picker
        AnimatedVisibility(
            visible = crossWheelKey != null,
            enter = fadeIn(tween(140)) + scaleIn(initialScale = 0.90f, animationSpec = spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMedium)),
            exit = fadeOut(tween(100)) + scaleOut(targetScale = 0.92f, animationSpec = tween(100)),
            modifier = Modifier.fillMaxSize()
        ) {
            val cw = crossWheelKey ?: return@AnimatedVisibility
            val (digit, letters) = cw
            val lUp = letters.getOrNull(0)?.toString().orEmpty()
            val lLeft = letters.getOrNull(1)?.toString().orEmpty()
            val lRight = letters.getOrNull(2)?.toString().orEmpty()
            val lDown = letters.getOrNull(3)?.toString().orEmpty()
            LaunchedEffect(cw) {
                delay(20)
                runCatching { crossWheelFocus.requestFocus() }
            }
            Box(
                Modifier.fillMaxSize()
                    .background(Color(0xBF090B10), RoundedCornerShape(18.dp))
                    .focusRequester(crossWheelFocus)
                    .focusable()
                    .onPreviewKeyEvent { ev ->
                        if (ev.type == KeyEventType.KeyDown) {
                            val picked = when (ev.nativeKeyEvent.keyCode) {
                                KeyEvent.KEYCODE_DPAD_UP -> lUp
                                KeyEvent.KEYCODE_DPAD_LEFT -> lLeft
                                KeyEvent.KEYCODE_DPAD_RIGHT -> lRight
                                KeyEvent.KEYCODE_DPAD_DOWN -> lDown
                                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> digit
                                KeyEvent.KEYCODE_BACK -> { onCloseCrossWheel(); return@onPreviewKeyEvent true }
                                else -> ""
                            }
                            if (picked.isNotBlank()) {
                                if (query.length < 32) onQueryChange(query + picked)
                                onCloseCrossWheel()
                            }
                            true
                        } else false
                    },
                contentAlignment = Alignment.Center
            ) {
                Column(
                    Modifier
                        .background(Color(0xF51A1D26), RoundedCornerShape(22.dp))
                        .border(0.75.dp, Color(0x33FFFFFF), RoundedCornerShape(22.dp))
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("方向键选字母 · 确认输 $digit", color = Color(0xBBFFFFFF), fontSize = 11.5.sp)
                    WheelKeyBubble(lUp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        WheelKeyBubble(lLeft)
                        Box(
                            Modifier.size(46.dp)
                                .background(Color(0x28FFFFFF), RoundedCornerShape(12.dp))
                                .border(1.dp, Color(0x66FFFFFF), RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(digit, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        }
                        WheelKeyBubble(lRight)
                    }
                    if (lDown.isNotBlank()) WheelKeyBubble(lDown)
                }
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun WheelKeyBubble(letter: String) {
    Box(
        Modifier.size(46.dp).shadow(6.dp, RoundedCornerShape(12.dp)).background(Color.White, RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center
    ) {
        Text(letter, color = Color(0xFF0E1015), fontSize = 17.sp, fontWeight = FontWeight.Bold)
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvOsKeyCap(
    primary: String,
    secondary: String,
    height: Dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        if (focused) 1.08f else 1f,
        spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMedium),
        label = "keycap_sc"
    )
    Box(
        modifier = modifier.height(height)
            .graphicsLayer(scaleX = scale, scaleY = scale)
            .shadow(if (focused) 10.dp else 0.dp, RoundedCornerShape(10.dp))
            .background(if (focused) Color.White else Color(0x16FFFFFF), RoundedCornerShape(10.dp))
            .onFocusChanged { focused = it.isFocused }.focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                    onClick(); true
                } else false
            },
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(
                primary,
                color = if (focused) Color(0xFF0E1015) else Color.White,
                fontSize = if (secondary.isNotBlank()) 15.sp else 13.5.sp,
                fontWeight = FontWeight.Bold
            )
            if (secondary.isNotBlank()) {
                Text(
                    secondary,
                    color = if (focused) Color(0xFF4A5060) else Color(0x88FFFFFF),
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvOsCandidateChip(word: String, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        if (focused) 1.08f else 1f,
        spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMedium),
        label = "cand_sc"
    )
    Box(
        Modifier
            .graphicsLayer(scaleX = scale, scaleY = scale)
            .shadow(if (focused) 8.dp else 0.dp, RoundedCornerShape(999.dp))
            .background(if (focused) Color.White else Color(0x24FFFFFF), RoundedCornerShape(999.dp))
            .onFocusChanged { focused = it.isFocused }.focusable()
            .onPreviewKeyEvent { ev ->
                if (ev.type == KeyEventType.KeyDown && (ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || ev.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_ENTER)) {
                    onClick(); true
                } else false
            }
            .padding(horizontal = 13.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            word,
            color = if (focused) Color(0xFF0E1015) else Color.White,
            fontSize = 13.sp,
            fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
    }
}
