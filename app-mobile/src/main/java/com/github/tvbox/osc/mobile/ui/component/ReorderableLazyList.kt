package com.github.tvbox.osc.mobile.ui.component

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp

/**
 * LazyColumn 拖拽排序状态：按住手柄拖动实时换位，靠近上下边缘自动滚动，松手提交最终顺序。
 */
@Stable
class ReorderableLazyListState<T>(
    val listState: LazyListState,
    initialItems: List<T>,
    private val keyOf: (T) -> Any,
    private val edgeThresholdPx: Float,
    private val maxScrollPerFramePx: Float,
    private val onSwapHaptic: () -> Unit,
    private val onCommit: (List<T>) -> Unit,
) {
    var workingItems by mutableStateOf(initialItems)
        internal set

    var draggingKey by mutableStateOf<Any?>(null)
        private set

    var dragOffsetY by mutableFloatStateOf(0f)
        private set

    internal var autoScrollSpeed by mutableFloatStateOf(0f)
        private set

    private var latestSourceItems: List<T> = initialItems

    internal fun syncExternalItems(items: List<T>) {
        latestSourceItems = items
        if (draggingKey == null) {
            workingItems = items
        }
    }

    fun isDragging(key: Any): Boolean = draggingKey == key

    fun onDragStart(key: Any) {
        if (workingItems.none { keyOf(it) == key }) return
        draggingKey = key
        dragOffsetY = 0f
        autoScrollSpeed = 0f
    }

    fun onDrag(deltaY: Float) {
        if (draggingKey == null) return
        dragOffsetY += deltaY
        checkSwapAndEdgeScroll()
    }

    fun onDragEnd() {
        val currentKey = draggingKey ?: return
        val finalOrder = workingItems
        draggingKey = null
        dragOffsetY = 0f
        autoScrollSpeed = 0f
        if (finalOrder.any { keyOf(it) == currentKey } &&
            finalOrder.map(keyOf) != latestSourceItems.map(keyOf)
        ) {
            onCommit(finalOrder)
        } else {
            workingItems = latestSourceItems
        }
    }

    fun onDragCancel() {
        onDragEnd()
    }

    internal suspend fun stepAutoScroll() {
        val speed = autoScrollSpeed
        if (speed == 0f || draggingKey == null) return
        val consumed = listState.scrollBy(speed)
        if (consumed != 0f) {
            dragOffsetY += consumed
            checkSwapAndEdgeScroll()
        }
    }

    private fun checkSwapAndEdgeScroll() {
        val key = draggingKey ?: return
        val layoutInfo = listState.layoutInfo
        val visible = layoutInfo.visibleItemsInfo
        val current = visible.firstOrNull { it.key == key } ?: return
        val currentIndex = current.index
        if (currentIndex !in workingItems.indices || keyOf(workingItems[currentIndex]) != key) return

        val draggedTop = current.offset + dragOffsetY
        val draggedBottom = draggedTop + current.size
        val draggedCenter = draggedTop + current.size / 2f

        if (dragOffsetY > 0f) {
            val next = visible.firstOrNull { it.index == currentIndex + 1 }
            if (next != null && next.index in workingItems.indices &&
                draggedCenter > next.offset + next.size / 2f
            ) {
                swapItems(currentIndex, next.index)
                dragOffsetY -= (next.offset - current.offset)
                onSwapHaptic()
            }
        } else if (dragOffsetY < 0f) {
            val prev = visible.firstOrNull { it.index == currentIndex - 1 }
            if (prev != null && prev.index in workingItems.indices &&
                draggedCenter < prev.offset + prev.size / 2f
            ) {
                swapItems(currentIndex, prev.index)
                dragOffsetY += (current.offset - prev.offset)
                onSwapHaptic()
            }
        }

        val viewportStart = layoutInfo.viewportStartOffset.toFloat()
        val viewportEnd = layoutInfo.viewportEndOffset.toFloat()
        val topOverlap = (viewportStart + edgeThresholdPx) - draggedTop
        val bottomOverlap = draggedBottom - (viewportEnd - edgeThresholdPx)
        autoScrollSpeed = when {
            topOverlap > 0f && listState.canScrollBackward ->
                -(topOverlap / edgeThresholdPx).coerceIn(0.15f, 1f) * maxScrollPerFramePx
            bottomOverlap > 0f && listState.canScrollForward ->
                (bottomOverlap / edgeThresholdPx).coerceIn(0.15f, 1f) * maxScrollPerFramePx
            else -> 0f
        }
    }

    private fun swapItems(fromIndex: Int, toIndex: Int) {
        if (fromIndex !in workingItems.indices || toIndex !in workingItems.indices || fromIndex == toIndex) return
        val updated = workingItems.toMutableList()
        val item = updated.removeAt(fromIndex)
        updated.add(toIndex, item)
        // LazyColumn 交换涉及 index 0 时会跟随原首项 key 滚动，锁定当前首项位置避免列表跳动
        if (fromIndex == 0 || toIndex == 0) {
            listState.requestScrollToItem(
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset,
            )
        }
        workingItems = updated
    }
}

@Composable
fun <T> rememberReorderableLazyListState(
    listState: LazyListState,
    items: List<T>,
    keyOf: (T) -> Any,
    onCommit: (List<T>) -> Unit,
): ReorderableLazyListState<T> {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val latestCommit by rememberUpdatedState(onCommit)
    val latestKeyOf by rememberUpdatedState(keyOf)
    val edgeThresholdPx = with(density) { 52.dp.toPx() }
    val maxScrollPerFramePx = with(density) { 14.dp.toPx() }

    val state = remember(listState, edgeThresholdPx, maxScrollPerFramePx) {
        ReorderableLazyListState(
            listState = listState,
            initialItems = items,
            keyOf = { latestKeyOf(it) },
            edgeThresholdPx = edgeThresholdPx,
            maxScrollPerFramePx = maxScrollPerFramePx,
            onSwapHaptic = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) },
            onCommit = { latestCommit(it) },
        )
    }

    LaunchedEffect(items) {
        state.syncExternalItems(items)
    }

    LaunchedEffect(state.draggingKey) {
        while (state.draggingKey != null) {
            withFrameNanos { }
            state.stepAutoScroll()
        }
    }

    return state
}

/** 绑在排序手柄上的拖动手势 Modifier。 */
fun <T> Modifier.reorderDragHandle(
    state: ReorderableLazyListState<T>,
    key: Any,
    enabled: Boolean = true,
): Modifier = if (!enabled) this else pointerInput(state, key) {
    detectDragGestures(
        onDragStart = { state.onDragStart(key) },
        onDrag = { change, dragAmount ->
            change.consume()
            state.onDrag(dragAmount.y)
        },
        onDragEnd = { state.onDragEnd() },
        onDragCancel = { state.onDragCancel() },
    )
}

/** 长按整行拖动排序：短按仍走行自己的点击，长按住上下拖换位，松手提交。 */
@Composable
fun <T> Modifier.reorderLongPressDragHandle(
    state: ReorderableLazyListState<T>,
    key: Any,
    enabled: Boolean = true,
): Modifier {
    if (!enabled) return this
    val haptic = LocalHapticFeedback.current
    return pointerInput(state, key) {
        detectDragGesturesAfterLongPress(
            onDragStart = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                state.onDragStart(key)
            },
            onDrag = { change, dragAmount ->
                change.consume()
                state.onDrag(dragAmount.y)
            },
            onDragEnd = { state.onDragEnd() },
            onDragCancel = { state.onDragCancel() },
        )
    }
}
