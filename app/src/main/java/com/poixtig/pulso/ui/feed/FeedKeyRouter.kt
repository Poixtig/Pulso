package com.poixtig.pulso.ui.feed

import android.view.KeyEvent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.type
import com.poixtig.pulso.data.api.ShortVideoItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Decoupled D-Pad key router for Pulso FeedPlayerScreen:
 * - Instant KeyDown response for OK (zero KeyUp lag)
 * - Instant KeyDown 1s tap + 220ms hold adaptive linear scrubbing (commit on KeyUp, reverse instant reset)
 * - Image post left/right page flip with automatic carousel pause
 * - Strict single-layer Back stack & non-pausing Menu quick bar
 */
internal class FeedKeyState {
    var rightHoldJob: Job? = null
    var leftHoldJob: Job? = null
    var rightHeldActive: Boolean = false
    var leftHeldActive: Boolean = false
    var lastVertRepeatMs: Long = 0L

    fun cancelSeekJobs() {
        rightHoldJob?.cancel(); rightHoldJob = null; rightHeldActive = false
        leftHoldJob?.cancel(); leftHoldJob = null; leftHeldActive = false
    }
}

internal fun handleFeedPreviewKeyEvent(
    ev: androidx.compose.ui.input.key.KeyEvent,
    keyState: FeedKeyState,
    keyScope: CoroutineScope,
    viewModel: FeedViewModel,
    screenState: FeedScreenState,
    curItem: ShortVideoItem?,
    hasModalOverlay: Boolean,
    isPausedQuickBar: Boolean,
    menuQuickBarVisible: Boolean,
    lastModalCloseMs: Long,
    focusReq: FocusRequester,
    hasFullDescDialog: Boolean,
    hasShareDialog: Boolean,
    onDismissFullDesc: () -> Unit,
    onDismissShare: () -> Unit,
    onSetMenuQuickBarVisible: (Boolean) -> Unit,
    onBumpMenuTouchNonce: () -> Unit,
    onImageSlideStep: (Int) -> Unit,
    onOpenComments: () -> Unit = {}
): Boolean {
    val code = ev.nativeKeyEvent.keyCode

    if (ev.type == KeyEventType.KeyUp) {
        if (!hasModalOverlay && !isPausedQuickBar && curItem?.isImagePost != true) {
            if (code == KeyEvent.KEYCODE_MEDIA_REWIND) {
                keyState.leftHoldJob?.cancel(); keyState.leftHoldJob = null
                if (keyState.leftHeldActive) {
                    keyState.leftHeldActive = false
                    viewModel.commitSeek()
                }
                return true
            }
            if (code == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD) {
                keyState.rightHoldJob?.cancel(); keyState.rightHoldJob = null
                if (keyState.rightHeldActive) {
                    keyState.rightHeldActive = false
                    viewModel.commitSeek()
                }
                return true
            }
        }
        return false
    }

    if (ev.type != KeyEventType.KeyDown) return false

    if (code == KeyEvent.KEYCODE_BACK) {
        keyState.cancelSeekJobs()
        if (hasFullDescDialog) { onDismissFullDesc(); return true }
        if (hasShareDialog) { onDismissShare(); return true }
        if (screenState.searchScreenOpen || screenState.commentDrawerOpen || screenState.jingxuanOpen) {
            return false
        }
        if (screenState.exploreTitle != null) { viewModel.dismissExploreDrawer(); return true }
        if (screenState.dlnaCastActive) { viewModel.exitDlnaCast(); return true }
        if (isPausedQuickBar) {
            if (menuQuickBarVisible && !screenState.isUserPaused) {
                onSetMenuQuickBarVisible(false)
                runCatching { focusReq.requestFocus() }
            } else {
                onSetMenuQuickBarVisible(false)
                viewModel.togglePlayPause()
            }
            return true
        }
        if (System.currentTimeMillis() - lastModalCloseMs < 250L) return true
        return viewModel.handleBackPress()
    }

    if (code == KeyEvent.KEYCODE_MENU || code == KeyEvent.KEYCODE_SETTINGS || code == KeyEvent.KEYCODE_INFO) {
        if (screenState.exploreTitle != null || screenState.commentDrawerOpen || screenState.searchScreenOpen || screenState.jingxuanOpen || screenState.dlnaCastActive) return false
        if (screenState.drawerOpen) {
            viewModel.closeDrawer()
            runCatching { focusReq.requestFocus() }
            return true
        }
        if (isPausedQuickBar) {
            onSetMenuQuickBarVisible(false)
            if (screenState.isUserPaused) viewModel.togglePlayPause()
            runCatching { focusReq.requestFocus() }
        } else {
            onSetMenuQuickBarVisible(true)
            onBumpMenuTouchNonce()
        }
        return true
    }

    if (hasModalOverlay) return false
    if (isPausedQuickBar) {
        if (menuQuickBarVisible && !screenState.isUserPaused) onBumpMenuTouchNonce()
        return false
    }

    return when (code) {
        KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
        KeyEvent.KEYCODE_DPAD_CENTER,
        KeyEvent.KEYCODE_ENTER -> {
            if (ev.nativeKeyEvent.repeatCount == 0) {
                keyState.cancelSeekJobs()
                viewModel.togglePlayPause()
            }
            true
        }
        KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_CHANNEL_DOWN, KeyEvent.KEYCODE_MEDIA_NEXT -> {
            if (screenState.dlnaCastActive) return true
            val rep = ev.nativeKeyEvent.repeatCount
            val now = System.currentTimeMillis()
            if (rep == 0 || now - keyState.lastVertRepeatMs >= 420L) {
                keyState.cancelSeekJobs()
                keyState.lastVertRepeatMs = now
                viewModel.nextVideo()
            }
            true
        }
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
            if (screenState.dlnaCastActive) return true
            val rep = ev.nativeKeyEvent.repeatCount
            val now = System.currentTimeMillis()
            if (rep == 0 || now - keyState.lastVertRepeatMs >= 420L) {
                keyState.cancelSeekJobs()
                keyState.lastVertRepeatMs = now
                viewModel.previousVideo()
            }
            true
        }
        KeyEvent.KEYCODE_DPAD_RIGHT -> {
            if (curItem?.isImagePost == true) {
                if (ev.nativeKeyEvent.repeatCount == 0) onImageSlideStep(1)
                return true
            }
            if (ev.nativeKeyEvent.repeatCount == 0 && !screenState.dlnaCastActive) {
                keyState.cancelSeekJobs()
                onOpenComments()
            }
            true
        }
        KeyEvent.KEYCODE_DPAD_LEFT -> {
            if (curItem?.isImagePost == true) {
                if (ev.nativeKeyEvent.repeatCount == 0) onImageSlideStep(-1)
                return true
            }
            if (ev.nativeKeyEvent.repeatCount == 0 && !screenState.dlnaCastActive) {
                keyState.cancelSeekJobs()
                onSetMenuQuickBarVisible(true)
                onBumpMenuTouchNonce()
            }
            true
        }
        KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
            if (curItem?.isImagePost == true) return true
            if (ev.nativeKeyEvent.repeatCount == 0) {
                keyState.leftHoldJob?.cancel(); keyState.leftHoldJob = null; keyState.leftHeldActive = false
                keyState.rightHoldJob?.cancel()
                keyState.rightHeldActive = false
                viewModel.seekTap(true)
                keyState.rightHoldJob = keyScope.launch {
                    delay(220L)
                    keyState.rightHeldActive = true
                    var heldMs = 0L
                    while (true) {
                        viewModel.seekHoldTick(true, heldMs)
                        delay(50L)
                        heldMs += 50L
                    }
                }
            }
            true
        }
        KeyEvent.KEYCODE_MEDIA_REWIND -> {
            if (curItem?.isImagePost == true) return true
            if (ev.nativeKeyEvent.repeatCount == 0) {
                keyState.rightHoldJob?.cancel(); keyState.rightHoldJob = null; keyState.rightHeldActive = false
                keyState.leftHoldJob?.cancel()
                keyState.leftHeldActive = false
                viewModel.seekTap(false)
                keyState.leftHoldJob = keyScope.launch {
                    delay(220L)
                    keyState.leftHeldActive = true
                    var heldMs = 0L
                    while (true) {
                        viewModel.seekHoldTick(false, heldMs)
                        delay(50L)
                        heldMs += 50L
                    }
                }
            }
            true
        }
        else -> false
    }
}
