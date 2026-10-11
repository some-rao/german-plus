package com.germanflow.app.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.germanflow.app.ui.theme.IOS
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * iOS-style scrolling wheel (UIDatePicker style) — one column of values
 * that snaps to a single selection.
 *
 * Built on [LazyColumn] + [rememberSnapFlingBehavior] rather than a custom
 * layout: snapping is the entire wheel metaphor, and a free-scrolling list
 * would rest BETWEEN two values, leaving the caller to guess which one the
 * user meant. Item height is fixed and the list is padded by half a window
 * so the first and last values can reach the centre line.
 *
 * Generic over [T] so hours, minutes or any other bounded enumeration reuse
 * it verbatim. The selection is DERIVED from layout (whichever item sits
 * closest to the centre), never from raw scroll offsets — so it stays
 * correct whatever the snapping implementation aligns to.
 *
 * Accessibility: rows are tappable (D-pad/switch-access users select without
 * a fling), each row carries `selected`, and the centred row is a polite
 * live region so TalkBack speaks the value the wheel settles on instead of
 * leaving a blind user to guess.
 *
 * @param items values to wheel through, in display order.
 * @param selectedIndex the centred value; the wheel scrolls to it on open.
 * @param onSelected called whenever the centred value changes.
 * @param label display text for one value.
 * @param itemHeight height of a single row — the wheel shows [visibleRows].
 */
@Composable
fun <T> WheelPicker(
    items: List<T>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    label: (T) -> String = { it.toString() },
    itemHeight: Dp = 34.dp,
    visibleRows: Int = 5
) {
    val colors = IOS.colors
    val scope = rememberCoroutineScope()

    val safeIndex = selectedIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))
    // Latest values for the long-lived collectors below: LaunchedEffect
    // blocks capture the composition they launched in, so reading a stale
    // index would either re-fire on every settle or never fire at all, and
    // a stale callback would write through an old lambda.
    val currentSafeIndex by rememberUpdatedState(safeIndex)
    val currentOnSelected by rememberUpdatedState(onSelected)

    val listState = rememberLazyListState(initialFirstVisibleItemIndex = safeIndex)
    val flingBehavior = rememberSnapFlingBehavior(lazyListState = listState)

    // Centre item = the selection. viewportStart/End span the padded content
    // area, so "closest to the middle" IS "sitting on the wheel's cursor".
    LaunchedEffect(listState) {
        snapshotFlow {
            val info = listState.layoutInfo
            val centre = (info.viewportStartOffset + info.viewportEndOffset) / 2
            info.visibleItemsInfo.minByOrNull { item ->
                abs(item.offset + item.size / 2 - centre)
            }?.index ?: currentSafeIndex
        }
            .distinctUntilChanged()
            .collect { index ->
                if (index != currentSafeIndex) currentOnSelected(index)
            }
    }

    // A caller may wheel into this picker on a different value (Profile
    // reopens it on the stored time). Guarded so it never fights a live fling.
    LaunchedEffect(safeIndex) {
        if (!listState.isScrollInProgress) listState.scrollToItem(safeIndex)
    }

    val halfWindow = (visibleRows - 1) / 2
    LazyColumn(
        state = listState,
        flingBehavior = flingBehavior,
        horizontalAlignment = Alignment.CenterHorizontally,
        contentPadding = PaddingValues(vertical = itemHeight * halfWindow),
        modifier = modifier.height(itemHeight * visibleRows)
    ) {
        itemsIndexed(items) { index, item ->
            val isSelected = index == safeIndex
            // Fade with distance — the same depth cue the tour's page dots
            // use, so a wheel reads as one calm stack rather than a list.
            val distance = abs(index - safeIndex)
            val rowAlpha = when (distance) {
                0 -> 1f
                1 -> 0.6f
                2 -> 0.35f
                else -> 0.2f
            }
            Box(
                modifier = Modifier
                    .height(itemHeight)
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            onSelected(index)
                            scope.launch { listState.animateScrollToItem(index) }
                        }
                    )
                    .semantics { selected = isSelected },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label(item),
                    style = if (isSelected) IOS.typography.title else IOS.typography.body,
                    color = if (isSelected) colors.textPrimary else colors.textTertiary,
                    modifier = Modifier
                        .alpha(rowAlpha)
                        .then(
                            if (isSelected) {
                                Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                            } else {
                                Modifier
                            }
                        )
                )
            }
        }
    }
}
