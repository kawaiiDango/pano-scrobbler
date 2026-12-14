package com.arn.scrobble.main

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import com.arn.scrobble.utils.PlatformStuff

@Composable
fun PanoPager(
    selectedPage: Int,
    onSelectPage: (Int) -> Unit,
    totalPages: Int,
    modifier: Modifier = Modifier,
    content: @Composable (page: Int) -> Unit,
) {
    val initialPage by rememberSaveable { mutableIntStateOf(selectedPage) }
    val validSelectedPage = selectedPage.coerceIn(0, totalPages - 1)
    // rememberSaveable does not work with items scrolled away in HorizontalPager, so
    val pageStateHolder = rememberSaveableStateHolder()

    if (!PlatformStuff.isTv) {
        var firstPageChange by rememberSaveable { mutableStateOf(false) }

        val pagerState = rememberPagerState(
            initialPage = initialPage,
            pageCount = { totalPages }
        )

        LaunchedEffect(validSelectedPage) {
            if (!firstPageChange) {
                firstPageChange = true
            } else if (pagerState.settledPage != validSelectedPage || pagerState.isScrollInProgress) {
                pagerState.animateScrollToPage(validSelectedPage)
            }
        }

        LaunchedEffect(pagerState) {
            onSelectPage(pagerState.settledPage)

            snapshotFlow { pagerState.isScrollInProgress }
                .collect { scrolling ->
                    if (!scrolling) {
                        onSelectPage(pagerState.currentPage)
                    }
                }
        }

        HorizontalPager(
            state = pagerState,
            key = { it },
            modifier = modifier,
            userScrollEnabled = PlatformStuff.touchMode,
        ) { page ->
            pageStateHolder.SaveableStateProvider(page) {
                content(page)
            }
        }
    } else {
        LaunchedEffect(validSelectedPage) {
            onSelectPage(validSelectedPage)
        }

        Box(modifier = modifier) {
            pageStateHolder.SaveableStateProvider(validSelectedPage) {
                content(validSelectedPage)
            }
        }
    }
}