package com.yilai.stuff.kit

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.yilai.stuff.core.StuffSprings
import com.yilai.stuff.core.StuffGlassHost

/**
 * The skeleton of every mini-app screen: glass chrome over an edge-to-edge list.
 *
 * A screen never builds its own top bar, its own insets or its own content padding. It passes a
 * title, optional search, optional actions, optional FAB and the list content. Everything else is
 * here, identical in every app.
 */
@Composable
fun StuffMiniAppScreen(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    search: StuffSearchSpec? = null,
    actions: @Composable RowScope.() -> Unit = {},
    fab: (@Composable () -> Unit)? = null,
    bottomBar: (@Composable () -> Unit)? = null,
    state: StuffScreenState = StuffScreenState.Ready,
    offline: String? = null,
    aboveContent: (LazyListScope.() -> Unit)? = null,
    listState: LazyListState = rememberLazyListState(),
    listContent: LazyListScope.() -> Unit
) {
    val collapse by remember(listState) {
        derivedStateOf {
            if (listState.firstVisibleItemIndex > 0) {
                1f
            } else {
                (listState.firstVisibleItemScrollOffset / 96f).coerceIn(0f, 1f)
            }
        }
    }

    // The band only exists while the search is open. When it folds away its space goes with it,
    // and the list moves up by exactly the same amount, so nothing is left floating in a gap.
    var searchFocused by remember { mutableStateOf(false) }
    val pinned = searchFocused || search?.query?.isNotEmpty() == true
    val pinT by animateFloatAsState(
        targetValue = if (pinned) 0f else 1f,
        animationSpec = StuffSprings.spatial(),
        label = "chromePin"
    )
    val chromeT = (if (pinned) pinT else collapse).coerceIn(0f, 1f)

    val topInset = androidx.compose.foundation.layout.WindowInsets.statusBars
        .asPaddingValues().calculateTopPadding()
    val bottomInset = androidx.compose.foundation.layout.WindowInsets.navigationBars
        .asPaddingValues().calculateBottomPadding()
    val chrome = StuffSpace.header +
        if (search != null) StuffSpace.gapTight + StuffSpace.searchBand else 0.dp

    StuffGlassHost(
        modifier = modifier.fillMaxSize(),
        overlay = {
            StuffMiniAppHeader(
                title = title,
                subtitle = subtitle,
                onBack = onBack,
                search = search,
                collapse = collapse,
                onFocusChange = { searchFocused = it },
                actions = actions,
                modifier = Modifier.align(Alignment.TopCenter)
            )
            if (fab != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(end = StuffSpace.gutter, bottom = StuffSpace.gutter)
                ) {
                    fab()
                }
            }
            // A mode that replaces the chrome actions puts its own bar down here, so the header
            // keeps its single action and the bar stays within thumb reach.
            if (bottomBar != null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = StuffSpace.gutter, vertical = StuffSpace.gutter)
                ) {
                    bottomBar()
                }
            }
        }
    ) { sourceModifier ->
        LazyColumn(
            state = listState,
            modifier = sourceModifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = StuffSpace.gutter,
                end = StuffSpace.gutter,
                top = topInset + lerp(chrome, StuffSpace.header, chromeT) + StuffSpace.gap,
                bottom = bottomInset + 96.dp
            ),
            verticalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)
        ) {
            // Stays put even when the screen is empty or failed: a control strip that filters the
            // content has to survive having nothing to filter.
            aboveContent?.invoke(this)
            if (offline != null) {
                item(key = "stuff_offline") {
                    StuffOfflineBanner(message = offline, modifier = Modifier.padding(bottom = 4.dp))
                }
            }
            when (state) {
                is StuffScreenState.Ready -> listContent()
                is StuffScreenState.Loading -> item(key = "stuff_loading") {
                    StuffSkeletonRows(modifier = Modifier.fillMaxWidth())
                }
                is StuffScreenState.Empty -> item(key = "stuff_empty") {
                    StuffStateView(state = state, modifier = Modifier.fillMaxWidth())
                }
                is StuffScreenState.Error -> item(key = "stuff_error") {
                    StuffStateView(state = state, modifier = Modifier.fillMaxWidth())
                }
                is StuffScreenState.Denied -> item(key = "stuff_denied") {
                    StuffStateView(
                        state = state,
                        modifier = Modifier.fillMaxWidth(),
                        compact = true
                    )
                }
            }
        }
    }
}
