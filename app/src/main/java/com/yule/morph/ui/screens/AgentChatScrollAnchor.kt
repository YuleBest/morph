package com.yule.morph.ui.screens

import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.IntState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.yule.morph.agent.core.ChatRow

/**
 * Scroll anchor inspired by RikkaHub's pinned-user-message approach (clean-room implementation):
 * - New user prompt is scrolled to top of viewport and pinned there while reply streams below.
 * - Dynamic bottom min-height spacer on the last content row keeps the anchor physically scrollable to top
 *   even when the reply is shorter than one screen (no bounce-back on card collapse).
 * - Any user-initiated scroll releases pinning immediately.
 * - On entering an existing conversation, jump to the bottom of the latest answer instead.
 */
private val AnchorPeekHeight = 140.dp
internal const val CHAT_BOTTOM_MARKER_KEY = "chat_bottom_marker"

@Stable
class AgentScrollAnchorState {
    var anchorKey: String? by mutableStateOf(null)
        private set

    internal var anchorItemHeightPx: Int by mutableIntStateOf(0)
    internal var pinned: Boolean = false
    internal var selfScrolling: Boolean = false
    internal var scrollPending: Boolean = false
    internal var scrollRequest: Int by mutableIntStateOf(0)
        private set

    private var waitingForNewUser = false
    private var lastUserKeyBeforeSend: String? = null

    /** Called by Send button ONLY (never on approval clicks or page re-entry). */
    fun requestAnchorOnNextUserMessage(rows: List<ChatRow>) {
        waitingForNewUser = true
        lastUserKeyBeforeSend = rows.filterIsInstance<ChatRow.UserMsg>().lastOrNull()?.key
        onRowsChanged(rows)
    }

    internal fun onRowsChanged(rows: List<ChatRow>) {
        if (!waitingForNewUser) return
        val lastUser = rows.filterIsInstance<ChatRow.UserMsg>().lastOrNull() ?: return
        if (lastUser.key != lastUserKeyBeforeSend) {
            waitingForNewUser = false
            anchorKey = lastUser.key
            anchorItemHeightPx = 0
            pinned = false
            scrollPending = true
            scrollRequest++
        }
    }

    fun resetAnchor() {
        waitingForNewUser = false
        anchorKey = null
        pinned = false
        scrollPending = false
    }
}

@Composable
internal fun rememberAnchorBottomMinHeight(
    listState: LazyListState,
    rows: List<ChatRow>,
    anchor: AgentScrollAnchorState
): IntState {
    val minHeight = remember { mutableIntStateOf(0) }
    val currentRows by rememberUpdatedState(rows)
    val density = LocalDensity.current
    val peekPx = with(density) { AnchorPeekHeight.roundToPx() }

    LaunchedEffect(rows) { anchor.onRowsChanged(rows) }

    // 1. User-initiated scrolling releases pinning immediately.
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (scrolling && !anchor.selfScrolling) anchor.pinned = false
        }
    }

    // 2. Programmatic anchor animation only on explicit new-user-message scroll requests.
    LaunchedEffect(anchor.scrollRequest) {
        if (anchor.scrollRequest == 0) return@LaunchedEffect
        try {
            withFrameNanos {}
            withFrameNanos {}
            val key = anchor.anchorKey ?: return@LaunchedEffect
            val index = currentRows.indexOfFirst { it.key == key }
            if (index < 0) return@LaunchedEffect

            fun targetOffset(): Int = (anchor.anchorItemHeightPx - peekPx).coerceAtLeast(0)

            anchor.selfScrolling = true
            try {
                listState.animateScrollToItem(index, targetOffset())
                withFrameNanos {}
                val off = targetOffset()
                if (listState.firstVisibleItemIndex != index || listState.firstVisibleItemScrollOffset != off) {
                    listState.animateScrollToItem(index, off)
                }
            } finally {
                anchor.selfScrolling = false
            }
            anchor.pinned = true
        } finally {
            anchor.scrollPending = false
        }
    }

    // 3. Dynamic bottom spacer & pinned correction (keeps anchor steady on card collapse/expand).
    LaunchedEffect(listState) {
        val anchorIndexState = derivedStateOf { anchor.anchorKey?.let { key -> currentRows.indexOfFirst { it.key == key } } ?: -1 }
        snapshotFlow {
            AnchorFrameState(
                layout = listState.layoutInfo,
                anchorIndex = anchorIndexState.value,
                lastIndex = currentRows.lastIndex,
                anchorHeight = anchor.anchorItemHeightPx,
                peek = peekPx
            )
        }.collect { frame ->
            val active = anchor.pinned || anchor.scrollPending
            val idx = frame.anchorIndex
            val lastIdx = frame.lastIndex
            if (!active || idx < 0 || lastIdx < idx) {
                if (minHeight.intValue != 0) minHeight.intValue = 0
            } else {
                val targetOffset = (frame.anchorHeight - frame.peek).coerceAtLeast(0)
                val needed = computeBottomMinHeight(frame.layout, idx, lastIdx, targetOffset)
                if (needed != null) {
                    minHeight.intValue = needed
                    if (anchor.pinned && !listState.isScrollInProgress) {
                        val anchorItem = frame.layout.visibleItemsInfo.firstOrNull { it.index == idx }
                        val markerVisible = frame.layout.visibleItemsInfo.any { it.key == CHAT_BOTTOM_MARKER_KEY }
                        if (anchorItem != null && markerVisible && anchorItem.offset != -targetOffset) {
                            listState.requestScrollToItem(idx, targetOffset)
                        }
                    }
                }
            }
        }
    }
    return minHeight
}

private data class AnchorFrameState(
    val layout: LazyListLayoutInfo,
    val anchorIndex: Int,
    val lastIndex: Int,
    val anchorHeight: Int,
    val peek: Int
)

private fun computeBottomMinHeight(
    info: LazyListLayoutInfo,
    anchorIndex: Int,
    lastIndex: Int,
    anchorOffset: Int
): Int? {
    val items = info.visibleItemsInfo
    if (items.isEmpty() || anchorIndex < 0 || lastIndex < anchorIndex) return 0
    val neededViewport = info.viewportSize.height - info.beforeContentPadding - info.afterContentPadding + anchorOffset
    if (anchorIndex > items.last().index) return neededViewport.coerceAtLeast(0)
    val anchorItem = items.firstOrNull { it.index == anchorIndex } ?: return null
    val lastItem = items.firstOrNull { it.index == lastIndex } ?: return null
    val marker = items.lastOrNull { it.key == CHAT_BOTTOM_MARKER_KEY }
    val otherHeight = if (marker != null) {
        marker.offset + marker.size - anchorItem.offset - lastItem.size
    } else {
        lastItem.offset - anchorItem.offset
    }
    return (neededViewport - otherHeight).coerceAtLeast(0)
}

internal fun Modifier.agentBottomMinHeight(minHeight: IntState): Modifier =
    this.layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val h = maxOf(placeable.height, minHeight.intValue).coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(placeable.width, h) { placeable.place(0, 0) }
    }
