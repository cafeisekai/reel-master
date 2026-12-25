package com.kerneldroid.karchiver.text.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.kerneldroid.karchiver.text.theme.LocalTextAppearance
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val SCROLLBAR_IDLE_HIDE_DELAY_MS = 1600L
private const val SCROLLBAR_FADE_IN_MS = 140
private const val SCROLLBAR_FADE_OUT_MS = 320
private const val MIN_SCROLLABLE_PX = 4
private const val DEFAULT_MATCH_BUCKETS = 72

internal data class ScrollbarMetrics(
    val thumbTopPx: Float,
    val thumbHeightPx: Float,
    val progress: Float
)

internal fun computeScrollbarMetrics(
    scrollOffsetPx: Float,
    maxScrollPx: Float,
    viewportHeightPx: Float,
    trackHeightPx: Float,
    minThumbPx: Float,
    maxThumbFraction: Float = 0.45f
): ScrollbarMetrics {
    if (trackHeightPx <= 0f || maxScrollPx <= 0f) {
        return ScrollbarMetrics(0f, 0f, 0f)
    }
    val safeViewport = viewportHeightPx.coerceAtLeast(1f)
    val totalContent = safeViewport + maxScrollPx
    val rawThumb = (safeViewport / totalContent) * trackHeightPx
    val maxThumb = (trackHeightPx * maxThumbFraction.coerceIn(0.1f, 0.9f)).coerceAtLeast(minThumbPx)
    val thumbHeight = rawThumb.coerceIn(minThumbPx.coerceAtMost(trackHeightPx), maxThumb.coerceAtMost(trackHeightPx))
    val progress = (scrollOffsetPx / maxScrollPx).coerceIn(0f, 1f)
    val travel = (trackHeightPx - thumbHeight).coerceAtLeast(0f)
    return ScrollbarMetrics(
        thumbTopPx = travel * progress,
        thumbHeightPx = thumbHeight,
        progress = progress
    )
}

internal fun scrollTargetForDrag(
    pointerY: Float,
    anchorOffsetInThumb: Float,
    trackHeightPx: Float,
    thumbHeightPx: Float,
    maxScrollPx: Float
): Int {
    if (maxScrollPx <= 0f || trackHeightPx <= thumbHeightPx) return 0
    val travel = (trackHeightPx - thumbHeightPx).coerceAtLeast(1f)
    val desiredTop = (pointerY - anchorOffsetInThumb).coerceIn(0f, travel)
    val fraction = (desiredTop / travel).coerceIn(0f, 1f)
    return (fraction * maxScrollPx).roundToInt().coerceIn(0, maxScrollPx.roundToInt())
}

internal fun scrollTargetForTrackTap(
    tapY: Float,
    trackHeightPx: Float,
    thumbHeightPx: Float,
    maxScrollPx: Float
): Int = scrollTargetForDrag(
    pointerY = tapY,
    anchorOffsetInThumb = thumbHeightPx * 0.5f,
    trackHeightPx = trackHeightPx,
    thumbHeightPx = thumbHeightPx,
    maxScrollPx = maxScrollPx
)

internal fun bucketSearchMatchFractions(
    fractions: List<Float>,
    bucketCount: Int = DEFAULT_MATCH_BUCKETS
): List<Float> {
    if (fractions.isEmpty() || bucketCount <= 0) return emptyList()
    val seen = BooleanArray(bucketCount + 1)
    val out = ArrayList<Float>(minOf(fractions.size, bucketCount + 1))
    for (raw in fractions) {
        val clamped = raw.coerceIn(0f, 1f)
        val bucket = (clamped * bucketCount).roundToInt().coerceIn(0, bucketCount)
        if (!seen[bucket]) {
            seen[bucket] = true
            out.add(bucket.toFloat() / bucketCount.toFloat())
        }
    }
    return out
}

internal fun buildLineStarts(text: String): IntArray {
    var count = 1
    for (i in 0 until text.length) {
        if (text[i] == '\n') count++
    }
    val starts = IntArray(count)
    var idx = 1
    for (i in 0 until text.length) {
        if (text[i] == '\n') {
            starts[idx++] = i + 1
        }
    }
    return starts
}

internal fun logicalLineForCharOffset(lineStarts: IntArray, charOffset: Int): Int {
    if (lineStarts.isEmpty()) return 1
    var lo = 0
    var hi = lineStarts.lastIndex
    val clamped = charOffset.coerceAtLeast(0)
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        if (lineStarts[mid] <= clamped) {
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    return (hi + 1).coerceIn(1, lineStarts.size)
}

internal fun estimateLogicalLineAtScroll(
    lineStarts: IntArray,
    layout: TextLayoutResult?,
    scrollOffsetPx: Float,
    maxScrollPx: Float,
    topPaddingPx: Float
): Int {
    val totalLines = lineStarts.size.coerceAtLeast(1)
    if (layout != null && layout.lineCount > 0) {
        val yInText = (scrollOffsetPx - topPaddingPx).coerceAtLeast(0f)
        val visualLine = layout.getLineForVerticalPosition(yInText)
            .coerceIn(0, layout.lineCount - 1)
        val offset = layout.getLineStart(visualLine)
        return logicalLineForCharOffset(lineStarts, offset)
    }
    if (maxScrollPx <= 0f) return 1
    val fraction = (scrollOffsetPx / maxScrollPx).coerceIn(0f, 1f)
    return (1 + (fraction * (totalLines - 1)).roundToInt()).coerceIn(1, totalLines)
}

internal fun computeSearchMatchFractions(
    matches: List<IntRange>,
    textLength: Int,
    layout: TextLayoutResult?
): List<Float> {
    if (matches.isEmpty() || textLength <= 0) return emptyList()
    val layoutHeight = layout?.size?.height?.toFloat()?.takeIf { it > 0f }
    val layoutLen = layout?.layoutInput?.text?.length ?: 0
    return matches.map { range ->
        val start = range.first.coerceIn(0, textLength)
        if (layout != null && layoutHeight != null && layoutLen == textLength) {
            val visualLine = layout.getLineForOffset(start.coerceIn(0, layoutLen))
            (layout.getLineTop(visualLine) / layoutHeight).coerceIn(0f, 1f)
        } else {
            (start.toFloat() / textLength.toFloat()).coerceIn(0f, 1f)
        }
    }
}

@Composable
internal fun KtSmartEditorScrollbar(
    scrollState: ScrollState,
    text: String,
    textLayoutResult: TextLayoutResult?,
    searchMatches: List<IntRange>,
    currentMatchIndex: Int,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val appearance = LocalTextAppearance.current
    val scope = rememberCoroutineScope()

    val canScroll by remember(scrollState) {
        derivedStateOf { scrollState.maxValue > MIN_SCROLLABLE_PX }
    }
    if (!canScroll) return

    val lineStarts = remember(text) { buildLineStarts(text) }
    val totalLines = lineStarts.size.coerceAtLeast(1)

    val matchFractions = remember(searchMatches, text.length, textLayoutResult) {
        bucketSearchMatchFractions(
            computeSearchMatchFractions(searchMatches, text.length, textLayoutResult)
        )
    }
    val activeMatchFraction = remember(searchMatches, currentMatchIndex, text.length, textLayoutResult) {
        if (currentMatchIndex in searchMatches.indices && text.isNotEmpty()) {
            computeSearchMatchFractions(
                listOf(searchMatches[currentMatchIndex]),
                text.length,
                textLayoutResult
            ).firstOrNull()
        } else {
            null
        }
    }

    var isDragging by remember { mutableStateOf(false) }
    var isVisible by remember { mutableStateOf(false) }
    var containerHeightPx by remember { mutableIntStateOf(0) }
    var dragEdgeState by remember { mutableIntStateOf(0) }

    val hasSearchTicks = matchFractions.isNotEmpty()
    val isScrolling by remember(scrollState) {
        derivedStateOf { scrollState.isScrollInProgress }
    }

    // Draw/layout read the position. Restarting a coroutine on every pixel
    // would recompose the scrollbar throughout an otherwise smooth fling.
    LaunchedEffect(scrollState, isScrolling, isDragging) {
        if (isScrolling || isDragging) {
            isVisible = true
        } else if (isVisible) {
            delay(SCROLLBAR_IDLE_HIDE_DELAY_MS)
            if (!isDragging && !scrollState.isScrollInProgress) {
                isVisible = false
            }
        }
    }

    val targetAlpha = when {
        isDragging -> 1f
        isVisible -> 0.92f
        hasSearchTicks -> 0.72f
        else -> 0f
    }
    val barAlpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = if (!appearance.microAnimations) {
            snap()
        } else if (targetAlpha > 0f) {
            tween(SCROLLBAR_FADE_IN_MS)
        } else {
            tween(SCROLLBAR_FADE_OUT_MS)
        },
        label = "editorScrollbarAlpha"
    )
    val thumbWidth by animateDpAsState(
        targetValue = if (isDragging) 8.dp else 4.dp,
        animationSpec = if (appearance.microAnimations) tween(140) else snap(),
        label = "editorScrollbarWidth"
    )
    val thumbColor by animateColorAsState(
        targetValue = if (isDragging) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.58f),
        animationSpec = if (appearance.microAnimations) tween(140) else snap(),
        label = "editorScrollbarColor"
    )
    val trackAlpha by animateFloatAsState(
        targetValue = when {
            isDragging -> 0.55f
            hasSearchTicks -> 0.28f
            else -> 0f
        },
        animationSpec = if (appearance.microAnimations) tween(160) else snap(),
        label = "editorScrollbarTrackAlpha"
    )

    val verticalInsetPx = with(density) { 8.dp.toPx() }
    val endInsetPx = with(density) { 3.dp.toPx() }
    val minThumbPx = with(density) { 44.dp.toPx() }
    val topTextPaddingPx = with(density) { 12.dp.toPx() }
    val hitWidth = 28.dp

    val metrics by remember(scrollState, containerHeightPx, verticalInsetPx, minThumbPx) {
        derivedStateOf {
            val trackH = (containerHeightPx.toFloat() - verticalInsetPx * 2f).coerceAtLeast(0f)
            val viewportH = scrollState.viewportSize.toFloat().takeIf { it > 0f }
                ?: containerHeightPx.toFloat()
            computeScrollbarMetrics(
                scrollOffsetPx = scrollState.value.toFloat(),
                maxScrollPx = scrollState.maxValue.toFloat(),
                viewportHeightPx = viewportH,
                trackHeightPx = trackH,
                minThumbPx = minThumbPx
            )
        }
    }

    val currentLine by remember(lineStarts, textLayoutResult, scrollState, topTextPaddingPx) {
        derivedStateOf {
            estimateLogicalLineAtScroll(
                lineStarts = lineStarts,
                layout = textLayoutResult,
                scrollOffsetPx = scrollState.value.toFloat(),
                maxScrollPx = scrollState.maxValue.toFloat(),
                topPaddingPx = topTextPaddingPx
            )
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { containerHeightPx = it.height }
    ) {
        if (barAlpha > 0.01f || isDragging) {
            val bubbleVisible = isDragging && containerHeightPx > 0
            AnimatedVisibility(
                visible = bubbleVisible,
                enter = fadeIn(if (appearance.microAnimations) tween(110) else snap()),
                exit = fadeOut(if (appearance.microAnimations) tween(160) else snap()),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 36.dp)
                    .offset {
                        val bubbleHalfH = with(density) { 18.dp.roundToPx() }
                        val rawY = (verticalInsetPx + metrics.thumbTopPx + metrics.thumbHeightPx * 0.5f).roundToInt() - bubbleHalfH
                        val minY = verticalInsetPx.roundToInt()
                        val maxY = (containerHeightPx - bubbleHalfH * 2 - verticalInsetPx.roundToInt()).coerceAtLeast(minY)
                        IntOffset(0, rawY.coerceIn(minY, maxY))
                    }
            ) {
                val pct = (metrics.progress * 100f).roundToInt().coerceIn(0, 100)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.primaryContainer,
                    contentColor = colors.onPrimaryContainer,
                    tonalElevation = 4.dp,
                    shadowElevation = 3.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "L $currentLine / $totalLines",
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "$pct%",
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = colors.onPrimaryContainer.copy(alpha = 0.78f)
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(hitWidth)
                .systemGestureExclusion { coords ->
                    val trackH = (coords.size.height.toFloat() - verticalInsetPx * 2f).coerceAtLeast(0f)
                    val viewportH = scrollState.viewportSize.toFloat().takeIf { it > 0f }
                        ?: coords.size.height.toFloat()
                    val m = computeScrollbarMetrics(
                        scrollOffsetPx = scrollState.value.toFloat(),
                        maxScrollPx = scrollState.maxValue.toFloat(),
                        viewportHeightPx = viewportH,
                        trackHeightPx = trackH,
                        minThumbPx = minThumbPx
                    )
                    if (m.thumbHeightPx <= 0f) {
                        Rect.Zero
                    } else {
                        val top = (verticalInsetPx + m.thumbTopPx - 8f).coerceAtLeast(0f)
                        val bottom = (verticalInsetPx + m.thumbTopPx + m.thumbHeightPx + 8f)
                            .coerceAtMost(coords.size.height.toFloat())
                        Rect(0f, top, coords.size.width.toFloat(), bottom)
                    }
                }
                .pointerInput(scrollState, containerHeightPx, verticalInsetPx, minThumbPx) {
                    detectTapGestures { tapOffset ->
                        val trackH = (containerHeightPx.toFloat() - verticalInsetPx * 2f).coerceAtLeast(0f)
                        val maxScroll = scrollState.maxValue.toFloat()
                        if (trackH <= 0f || maxScroll <= 0f) return@detectTapGestures
                        val viewportH = scrollState.viewportSize.toFloat().takeIf { it > 0f }
                            ?: containerHeightPx.toFloat()
                        val m = computeScrollbarMetrics(
                            scrollOffsetPx = scrollState.value.toFloat(),
                            maxScrollPx = maxScroll,
                            viewportHeightPx = viewportH,
                            trackHeightPx = trackH,
                            minThumbPx = minThumbPx
                        )
                        val target = scrollTargetForTrackTap(
                            tapY = tapOffset.y - verticalInsetPx,
                            trackHeightPx = trackH,
                            thumbHeightPx = m.thumbHeightPx,
                            maxScrollPx = maxScroll
                        )
                        isVisible = true
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        scope.launch {
                            scrollState.animateScrollTo(target)
                        }
                    }
                }
                .pointerInput(scrollState, containerHeightPx, verticalInsetPx, minThumbPx) {
                    var pointerY = 0f
                    var anchorInThumb = 0f
                    detectVerticalDragGestures(
                        onDragStart = { startOffset ->
                            val trackH = (containerHeightPx.toFloat() - verticalInsetPx * 2f).coerceAtLeast(0f)
                            val maxScroll = scrollState.maxValue.toFloat()
                            if (trackH <= 0f || maxScroll <= 0f) return@detectVerticalDragGestures
                            val viewportH = scrollState.viewportSize.toFloat().takeIf { it > 0f }
                                ?: containerHeightPx.toFloat()
                            val m = computeScrollbarMetrics(
                                scrollOffsetPx = scrollState.value.toFloat(),
                                maxScrollPx = maxScroll,
                                viewportHeightPx = viewportH,
                                trackHeightPx = trackH,
                                minThumbPx = minThumbPx
                            )
                            val localY = startOffset.y - verticalInsetPx
                            pointerY = localY
                            val hitPadding = 12f
                            anchorInThumb = if (localY in (m.thumbTopPx - hitPadding)..(m.thumbTopPx + m.thumbHeightPx + hitPadding)) {
                                (localY - m.thumbTopPx).coerceIn(0f, m.thumbHeightPx)
                            } else {
                                val target = scrollTargetForTrackTap(localY, trackH, m.thumbHeightPx, maxScroll)
                                scope.launch { scrollState.scrollTo(target) }
                                m.thumbHeightPx * 0.5f
                            }
                            isDragging = true
                            isVisible = true
                            dragEdgeState = 0
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                        },
                        onDragEnd = {
                            isDragging = false
                            dragEdgeState = 0
                        },
                        onDragCancel = {
                            isDragging = false
                            dragEdgeState = 0
                        },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            val trackH = (containerHeightPx.toFloat() - verticalInsetPx * 2f).coerceAtLeast(0f)
                            val maxScroll = scrollState.maxValue.toFloat()
                            if (trackH <= 0f || maxScroll <= 0f) return@detectVerticalDragGestures
                            val viewportH = scrollState.viewportSize.toFloat().takeIf { it > 0f }
                                ?: containerHeightPx.toFloat()
                            val m = computeScrollbarMetrics(
                                scrollOffsetPx = scrollState.value.toFloat(),
                                maxScrollPx = maxScroll,
                                viewportHeightPx = viewportH,
                                trackHeightPx = trackH,
                                minThumbPx = minThumbPx
                            )
                            pointerY += dragAmount
                            val target = scrollTargetForDrag(
                                pointerY = pointerY,
                                anchorOffsetInThumb = anchorInThumb,
                                trackHeightPx = trackH,
                                thumbHeightPx = m.thumbHeightPx,
                                maxScrollPx = maxScroll
                            )
                            val nextEdge = when {
                                target <= 0 -> -1
                                target >= scrollState.maxValue -> 1
                                else -> 0
                            }
                            if (nextEdge != 0 && nextEdge != dragEdgeState) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            dragEdgeState = nextEdge
                            scope.launch {
                                scrollState.scrollTo(target)
                            }
                        }
                    )
                }
        ) {
            val trackColor = colors.surfaceContainerHighest
            val matchTickColor = colors.tertiary
            val activeTickColor = colors.primary
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = barAlpha }
            ) {
                val trackH = (size.height - verticalInsetPx * 2f).coerceAtLeast(0f)
                if (trackH <= 0f) return@Canvas
                val thumbW = thumbWidth.toPx()
                val railW = maxOf(thumbW, 4.dp.toPx())
                val railLeft = size.width - endInsetPx - railW

                if (trackAlpha > 0.01f) {
                    val corner = CornerRadius(railW * 0.5f, railW * 0.5f)
                    drawRoundRect(
                        color = trackColor.copy(alpha = trackAlpha),
                        topLeft = Offset(railLeft, verticalInsetPx),
                        size = Size(railW, trackH),
                        cornerRadius = corner
                    )
                }

                if (matchFractions.isNotEmpty()) {
                    val tickH = 3.dp.toPx()
                    val tickW = maxOf(railW, 6.dp.toPx())
                    val tickLeft = size.width - endInsetPx - tickW
                    val tickRadius = CornerRadius(tickH * 0.5f, tickH * 0.5f)
                    for (frac in matchFractions) {
                        val y = verticalInsetPx + frac * (trackH - tickH).coerceAtLeast(0f)
                        drawRoundRect(
                            color = matchTickColor.copy(alpha = 0.85f),
                            topLeft = Offset(tickLeft, y),
                            size = Size(tickW, tickH),
                            cornerRadius = tickRadius
                        )
                    }
                    if (activeMatchFraction != null) {
                        val activeH = 4.dp.toPx()
                        val activeW = tickW + 2.dp.toPx()
                        val activeLeft = size.width - endInsetPx - activeW
                        val y = verticalInsetPx + activeMatchFraction * (trackH - activeH).coerceAtLeast(0f)
                        drawRoundRect(
                            color = activeTickColor,
                            topLeft = Offset(activeLeft, y),
                            size = Size(activeW, activeH),
                            cornerRadius = CornerRadius(activeH * 0.5f, activeH * 0.5f)
                        )
                    }
                }

                val m = metrics
                if (m.thumbHeightPx > 0f) {
                    val thumbLeft = size.width - endInsetPx - thumbW
                    val corner = CornerRadius(thumbW * 0.5f, thumbW * 0.5f)
                    drawRoundRect(
                        color = thumbColor,
                        topLeft = Offset(thumbLeft, verticalInsetPx + m.thumbTopPx),
                        size = Size(thumbW, m.thumbHeightPx),
                        cornerRadius = corner
                    )
                }
            }
        }
    }
}

@Composable
internal fun KtSmartLazyScrollbar(
    listState: LazyListState,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val appearance = LocalTextAppearance.current
    val scope = rememberCoroutineScope()

    val canScroll by remember(listState) {
        derivedStateOf { listState.canScrollForward || listState.canScrollBackward }
    }
    if (!canScroll) return

    var isDragging by remember { mutableStateOf(false) }
    var isVisible by remember { mutableStateOf(false) }
    var containerHeightPx by remember { mutableIntStateOf(0) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val isScrolling by remember(listState) {
        derivedStateOf { listState.isScrollInProgress }
    }

    LaunchedEffect(listState, isScrolling, isDragging) {
        if (isScrolling || isDragging) {
            isVisible = true
        } else if (isVisible) {
            delay(SCROLLBAR_IDLE_HIDE_DELAY_MS)
            if (!isDragging && !listState.isScrollInProgress) {
                isVisible = false
            }
        }
    }

    val targetAlpha = when {
        isDragging -> 1f
        isVisible -> 0.92f
        else -> 0f
    }
    val barAlpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = if (!appearance.microAnimations) {
            snap()
        } else if (targetAlpha > 0f) {
            tween(SCROLLBAR_FADE_IN_MS)
        } else {
            tween(SCROLLBAR_FADE_OUT_MS)
        },
        label = "lazyScrollbarAlpha"
    )
    val thumbWidth by animateDpAsState(
        targetValue = if (isDragging) 8.dp else 4.dp,
        animationSpec = if (appearance.microAnimations) tween(140) else snap(),
        label = "lazyScrollbarWidth"
    )
    val thumbColor by animateColorAsState(
        targetValue = if (isDragging) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.58f),
        animationSpec = if (appearance.microAnimations) tween(140) else snap(),
        label = "lazyScrollbarColor"
    )

    val verticalInsetPx = with(density) { 8.dp.toPx() }
    val endInsetPx = with(density) { 3.dp.toPx() }
    val minThumbPx = with(density) { 44.dp.toPx() }

    val metrics by remember(listState, containerHeightPx, isDragging, dragFraction) {
        derivedStateOf {
            val info = listState.layoutInfo
            val totalItems = info.totalItemsCount
            val visible = info.visibleItemsInfo
            val trackH = (containerHeightPx.toFloat() - verticalInsetPx * 2f).coerceAtLeast(0f)
            if (totalItems <= 0 || visible.isEmpty() || trackH <= 0f) {
                ScrollbarMetrics(0f, 0f, 0f)
            } else {
                val avgSize = visible.sumOf { it.size }.toFloat() / visible.size.toFloat()
                val estTotal = (avgSize * totalItems).coerceAtLeast(1f)
                val viewport = info.viewportSize.height.toFloat().coerceAtLeast(1f)
                val maxScroll = (estTotal - viewport).coerceAtLeast(1f)
                val rawProgress = if (isDragging) {
                    dragFraction
                } else if (!listState.canScrollForward) {
                    1f
                } else if (!listState.canScrollBackward) {
                    0f
                } else {
                    val estOffset = listState.firstVisibleItemIndex * avgSize + listState.firstVisibleItemScrollOffset
                    (estOffset / maxScroll).coerceIn(0f, 1f)
                }
                val rawThumb = (viewport / estTotal) * trackH
                val maxThumb = (trackH * 0.45f).coerceAtLeast(minThumbPx)
                val thumbH = rawThumb.coerceIn(minThumbPx.coerceAtMost(trackH), maxThumb.coerceAtMost(trackH))
                val travel = (trackH - thumbH).coerceAtLeast(0f)
                ScrollbarMetrics(
                    thumbTopPx = travel * rawProgress,
                    thumbHeightPx = thumbH,
                    progress = rawProgress
                )
            }
        }
    }

    fun jumpToFraction(fraction: Float) {
        val info = listState.layoutInfo
        val totalItems = info.totalItemsCount
        if (totalItems <= 0) return
        val clamped = fraction.coerceIn(0f, 1f)
        val exact = clamped * (totalItems - 1).coerceAtLeast(0)
        val index = exact.toInt().coerceIn(0, totalItems - 1)
        val visible = info.visibleItemsInfo
        val avgSize = if (visible.isNotEmpty()) visible.sumOf { it.size } / visible.size else 0
        val subOffset = ((exact - index) * avgSize).roundToInt().coerceAtLeast(0)
        scope.launch {
            listState.scrollToItem(index, subOffset)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { containerHeightPx = it.height }
    ) {
        if (barAlpha > 0.01f || isDragging) {
            AnimatedVisibility(
                visible = isDragging && containerHeightPx > 0,
                enter = fadeIn(if (appearance.microAnimations) tween(110) else snap()),
                exit = fadeOut(if (appearance.microAnimations) tween(160) else snap()),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 36.dp)
                    .offset {
                        val bubbleHalfH = with(density) { 16.dp.roundToPx() }
                        val rawY = (verticalInsetPx + metrics.thumbTopPx + metrics.thumbHeightPx * 0.5f).roundToInt() - bubbleHalfH
                        val minY = verticalInsetPx.roundToInt()
                        val maxY = (containerHeightPx - bubbleHalfH * 2 - verticalInsetPx.roundToInt()).coerceAtLeast(minY)
                        IntOffset(0, rawY.coerceIn(minY, maxY))
                    }
            ) {
                val pct = (metrics.progress * 100f).roundToInt().coerceIn(0, 100)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.primaryContainer,
                    contentColor = colors.onPrimaryContainer,
                    tonalElevation = 4.dp,
                    shadowElevation = 3.dp
                ) {
                    Text(
                        text = "$pct%",
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(28.dp)
                .systemGestureExclusion { coords ->
                    val m = metrics
                    if (m.thumbHeightPx <= 0f) {
                        Rect.Zero
                    } else {
                        val top = (verticalInsetPx + m.thumbTopPx - 8f).coerceAtLeast(0f)
                        val bottom = (verticalInsetPx + m.thumbTopPx + m.thumbHeightPx + 8f)
                            .coerceAtMost(coords.size.height.toFloat())
                        Rect(0f, top, coords.size.width.toFloat(), bottom)
                    }
                }
                .pointerInput(listState, containerHeightPx) {
                    detectTapGestures { tapOffset ->
                        val trackH = (containerHeightPx.toFloat() - verticalInsetPx * 2f).coerceAtLeast(1f)
                        val m = metrics
                        val travel = (trackH - m.thumbHeightPx).coerceAtLeast(1f)
                        val frac = ((tapOffset.y - verticalInsetPx - m.thumbHeightPx * 0.5f) / travel).coerceIn(0f, 1f)
                        isVisible = true
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        jumpToFraction(frac)
                    }
                }
                .pointerInput(listState, containerHeightPx) {
                    var pointerY = 0f
                    var anchorInThumb = 0f
                    detectVerticalDragGestures(
                        onDragStart = { startOffset ->
                            val trackH = (containerHeightPx.toFloat() - verticalInsetPx * 2f).coerceAtLeast(1f)
                            val m = metrics
                            val localY = startOffset.y - verticalInsetPx
                            pointerY = localY
                            anchorInThumb = if (localY in (m.thumbTopPx - 12f)..(m.thumbTopPx + m.thumbHeightPx + 12f)) {
                                (localY - m.thumbTopPx).coerceIn(0f, m.thumbHeightPx)
                            } else {
                                m.thumbHeightPx * 0.5f
                            }
                            val travel = (trackH - m.thumbHeightPx).coerceAtLeast(1f)
                            dragFraction = ((pointerY - anchorInThumb) / travel).coerceIn(0f, 1f)
                            isDragging = true
                            isVisible = true
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
                            jumpToFraction(dragFraction)
                        },
                        onDragEnd = { isDragging = false },
                        onDragCancel = { isDragging = false },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            val trackH = (containerHeightPx.toFloat() - verticalInsetPx * 2f).coerceAtLeast(1f)
                            val m = metrics
                            val travel = (trackH - m.thumbHeightPx).coerceAtLeast(1f)
                            pointerY += dragAmount
                            dragFraction = ((pointerY - anchorInThumb) / travel).coerceIn(0f, 1f)
                            jumpToFraction(dragFraction)
                        }
                    )
                }
        ) {
            val trackColor = colors.surfaceContainerHighest
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = barAlpha }
            ) {
                val trackH = (size.height - verticalInsetPx * 2f).coerceAtLeast(0f)
                if (trackH <= 0f) return@Canvas
                val thumbW = thumbWidth.toPx()
                if (isDragging) {
                    val railLeft = size.width - endInsetPx - thumbW
                    drawRoundRect(
                        color = trackColor.copy(alpha = 0.5f),
                        topLeft = Offset(railLeft, verticalInsetPx),
                        size = Size(thumbW, trackH),
                        cornerRadius = CornerRadius(thumbW * 0.5f, thumbW * 0.5f)
                    )
                }
                val m = metrics
                if (m.thumbHeightPx > 0f) {
                    val thumbLeft = size.width - endInsetPx - thumbW
                    drawRoundRect(
                        color = thumbColor,
                        topLeft = Offset(thumbLeft, verticalInsetPx + m.thumbTopPx),
                        size = Size(thumbW, m.thumbHeightPx),
                        cornerRadius = CornerRadius(thumbW * 0.5f, thumbW * 0.5f)
                    )
                }
            }
        }
    }
}
