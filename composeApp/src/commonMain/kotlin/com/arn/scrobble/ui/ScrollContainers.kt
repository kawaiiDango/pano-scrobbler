package com.arn.scrobble.ui

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconButtonDefaults.IconButtonWidthOption
import androidx.compose.material3.interactiveScrollbar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.arn.scrobble.icons.ArrowLeftAutoMirrored
import com.arn.scrobble.icons.ArrowRightAutoMirrored
import com.arn.scrobble.icons.Icons
import com.arn.scrobble.themes.LocalThemeAttributes
import com.arn.scrobble.utils.PlatformStuff
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import pano_scrobbler.composeapp.generated.resources.Res
import pano_scrobbler.composeapp.generated.resources.move_left
import pano_scrobbler.composeapp.generated.resources.move_right
import kotlin.math.max
import kotlin.math.min

@get:Composable
private val margin
    get() =
        if (PlatformStuff.isDesktop && LocalThemeAttributes.current.isTranslucent)
            8.dp
        else
            0.dp

private val scrollbarThickness = 10.dp

@Composable
fun PanoLazyColumn(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = panoContentPadding(),
    reverseLayout: Boolean = false,
    verticalArrangement: Arrangement.Vertical = if (!reverseLayout) Arrangement.Top else Arrangement.Bottom,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: LazyListScope.() -> Unit,
) {
    val coroutineScope = rememberCoroutineScope()
    val scrollIndicatorState = state.scrollIndicatorState
    val scrollToPositionFraction: suspend (Float) -> Unit = { positionFraction ->
        if (scrollIndicatorState != null) {
            val maxScrollOffset =
                scrollIndicatorState.contentSize - scrollIndicatorState.viewportSize
            val targetPx = positionFraction * maxScrollOffset
            val deltaPx = targetPx - scrollIndicatorState.scrollOffset
            state.scrollBy(deltaPx)
        }
    }
    val scrollbarModifier =
        if (scrollIndicatorState != null) {
            Modifier
                .padding(end = margin)
                .interactiveScrollbar(
                    state = scrollIndicatorState,
                    thickness = scrollbarThickness,
                    orientation = Orientation.Vertical,
                    onThumbDrag = { coroutineScope.launch { scrollToPositionFraction(it) } },
                    onTrackPress = { coroutineScope.launch { scrollToPositionFraction(it) } },
                )
        } else {
            Modifier
        }

    LazyColumn(
        state = state,
        contentPadding = contentPadding,
        reverseLayout = reverseLayout,
        verticalArrangement = verticalArrangement,
        horizontalAlignment = horizontalAlignment,
        modifier = modifier then scrollbarModifier,
        content = content
    )
}

@Composable
fun PanoLazyVerticalGrid(
    modifier: Modifier = Modifier,
    state: LazyGridState = rememberLazyGridState(),
    columns: GridCells,
    contentPadding: PaddingValues = panoContentPadding(),
    reverseLayout: Boolean = false,
    verticalArrangement: Arrangement.Vertical = if (!reverseLayout) Arrangement.Top else Arrangement.Bottom,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    content: LazyGridScope.() -> Unit,
) {
    val coroutineScope = rememberCoroutineScope()
    val scrollIndicatorState = state.scrollIndicatorState
    val scrollToPositionFraction: suspend (Float) -> Unit = { positionFraction ->
        if (scrollIndicatorState != null) {
            val maxScrollOffset =
                scrollIndicatorState.contentSize - scrollIndicatorState.viewportSize
            val targetPx = positionFraction * maxScrollOffset
            val deltaPx = targetPx - scrollIndicatorState.scrollOffset
            state.scrollBy(deltaPx)
        }
    }
    val scrollbarModifier =
        if (scrollIndicatorState != null) {
            Modifier
                .padding(end = margin)
                .interactiveScrollbar(
                    state = scrollIndicatorState,
                    thickness = scrollbarThickness,
                    orientation = Orientation.Vertical,
                    onThumbDrag = { coroutineScope.launch { scrollToPositionFraction(it) } },
                    onTrackPress = { coroutineScope.launch { scrollToPositionFraction(it) } },
                )
        } else {
            Modifier
        }

    LazyVerticalGrid(
        state = state,
        columns = columns,
        contentPadding = contentPadding,
        reverseLayout = reverseLayout,
        verticalArrangement = verticalArrangement,
        horizontalArrangement = horizontalArrangement,
        modifier = modifier then scrollbarModifier,
        content = content
    )
}

@Composable
fun PanoLazyRow(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = panoContentPadding(bottom = false),
    reverseLayout: Boolean = false,
    horizontalArrangement: Arrangement.Horizontal = if (!reverseLayout) Arrangement.Start else Arrangement.End,
    verticalAlignment: Alignment.Vertical = Alignment.Top,
    content: LazyListScope.() -> Unit,
) {
    val coroutineScope = rememberCoroutineScope()
    val scrollButtonSize =
        IconButtonDefaults.extraSmallContainerSize(IconButtonWidthOption.Wide)
    val scrollButtonPadding = 8.dp
    val scrollIndicatorState = state.scrollIndicatorState
    val scrollToPositionFraction: suspend (Float) -> Unit = { positionFraction ->
        if (scrollIndicatorState != null) {
            val maxScrollOffset =
                scrollIndicatorState.contentSize - scrollIndicatorState.viewportSize
            val targetPx = positionFraction * maxScrollOffset
            val deltaPx = targetPx - scrollIndicatorState.scrollOffset
            state.scrollBy(deltaPx)
        }
    }
    val scrollbarModifier =
        if (scrollIndicatorState != null) {
            Modifier
                .interactiveScrollbar(
                    state = scrollIndicatorState,
                    thickness = scrollbarThickness,
                    orientation = Orientation.Horizontal,
                    mainAxisTrackInset = scrollButtonPadding + (if (PlatformStuff.touchMode) 0.dp else scrollButtonSize.width),
                    onThumbDrag = { coroutineScope.launch { scrollToPositionFraction(it) } },
                    onTrackPress = { coroutineScope.launch { scrollToPositionFraction(it) } },
                )
                .padding(
                    bottom = if (PlatformStuff.touchMode)
                        2.dp
                    else
                        8.dp
                )
        } else {
            Modifier
        }

    fun scroll(forward: Boolean) {
        val lastFullyVisibleIdx =
            state.layoutInfo.visibleItemsInfo.findLast {
                it.offset + it.size <= state.layoutInfo.viewportEndOffset
            }?.index
                ?: 0

        val targetIdx = if (forward) {
            min(lastFullyVisibleIdx + 1, state.layoutInfo.totalItemsCount - 1)
        } else {
            val firstFullyVisibleIdx =
                state.layoutInfo.visibleItemsInfo.find { it.offset >= state.layoutInfo.viewportStartOffset }?.index
                    ?: 0
            max(
                firstFullyVisibleIdx - (lastFullyVisibleIdx - firstFullyVisibleIdx) - 1,
                0
            )
        }

        coroutineScope.launch {
            state.animateScrollToItem(targetIdx)
        }
    }

    Box(
        modifier = modifier
    ) {
        LazyRow(
            state = state,
            contentPadding = contentPadding,
            reverseLayout = reverseLayout,
            horizontalArrangement = horizontalArrangement,
            verticalAlignment = verticalAlignment,
            modifier = scrollbarModifier,
            content = content
        )

        if (!PlatformStuff.touchMode && state.scrollIndicatorState != null) {
            Row(
                modifier = Modifier
                    .padding(horizontal = scrollButtonPadding)
                    .align(Alignment.BottomCenter),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.canScrollBackward)
                    FilledTonalIconButton(
                        shapes = IconButtonDefaults.shapes(),
                        onClick = {
                            scroll(false)
                        },
                        modifier = Modifier
                            .requiredSize(scrollButtonSize)
                    ) {
                        Icon(
                            imageVector = Icons.ArrowLeftAutoMirrored,
                            contentDescription = stringResource(Res.string.move_left),
                        )
                    }

                Spacer(modifier = Modifier.weight(1f))

                if (state.canScrollForward)
                    FilledTonalIconButton(
                        shapes = IconButtonDefaults.shapes(),
                        onClick = {
                            scroll(true)
                        },
                        modifier = Modifier
                            .size(scrollButtonSize)
                    ) {
                        Icon(
                            imageVector = Icons.ArrowRightAutoMirrored,
                            contentDescription = stringResource(Res.string.move_right),
                        )
                    }
            }
        }
    }
}