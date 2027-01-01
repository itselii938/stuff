package com.yilai.stuff.kit

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import com.yilai.stuff.core.StuffGlassIconButton
import com.yilai.stuff.core.StuffLiquidGlassSurface
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.core.StuffSprings
import kotlinx.coroutines.delay

/** Everything a screen needs to offer search, without owning the field. */
data class StuffSearchSpec(
    val query: String,
    val onQueryChange: (String) -> Unit,
    val placeholder: String = "Search"
)

/**
 * The floating glass header, and the only header in the product.
 *
 * Search is one element that changes shape, never two elements cross-fading. At rest it is a
 * full-width band under the title. As the screen collapses it slides up and right, shrinks to a
 * 44dp circle at radius 22, and the header actions move left to make room. Tapping the circle
 * expands it back and focuses it.
 *
 * It never collapses while there is a query or the field has focus, so typing can never be
 * interrupted by the user scrolling.
 */
@Composable
fun StuffMiniAppHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    search: StuffSearchSpec? = null,
    collapse: Float = 0f,
    onFocusChange: ((Boolean) -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    val pinned = focused || (search?.query?.isNotEmpty() == true)

    val pinT by animateFloatAsState(
        targetValue = if (pinned) 0f else 1f,
        animationSpec = StuffSprings.spatial(),
        label = "searchPin"
    )
    // Springs are allowed to overshoot, the geometry is not: a negative fraction here turns into
    // negative padding or a negative width and Compose throws.
    val t = (if (pinned) pinT else collapse).coerceIn(0f, 1f)

    LaunchedEffect(focused) {
        onFocusChange?.invoke(focused)
        if (focused) {
            delay(60)
            runCatching { focusRequester.requestFocus() }
        }
    }

    // Closing the keyboard is a dismissal: drop focus so the field stops pinning itself open.
    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    var imeWasVisible by remember { mutableStateOf(false) }
    LaunchedEffect(imeVisible) {
        if (imeWasVisible && !imeVisible && focused) {
            focused = false
            focusManager.clearFocus()
        }
        imeWasVisible = imeVisible
    }

    BackHandler(enabled = focused) {
        focused = false
        focusManager.clearFocus()
    }

    val chromeHeight = StuffSpace.header +
        if (search != null) StuffSpace.gapTight + StuffSpace.searchBand else 0.dp

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .height(lerp(chromeHeight, StuffSpace.header, t))
    ) {
        val bubble = StuffSpace.control
        val horizontal = StuffSpace.gutter
        val bandTop = StuffSpace.header + StuffSpace.gapTight

        val expandedWidth = (maxWidth - horizontal * 2).coerceAtLeast(bubble)
        val fieldWidth = lerp(expandedWidth, bubble, t)
        val fieldX = lerp(horizontal, maxWidth - horizontal - bubble, t)
        val fieldY = lerp(bandTop, (StuffSpace.header - bubble) / 2f, t)
        val fieldRadius = lerp(StuffRadii.pill, StuffRadii.large, t)
        val fieldPadding = lerp(14.dp, 12.dp, t)
        val textAlpha = (1f - t * 1.6f).coerceIn(0f, 1f)

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(StuffSpace.header)
                .padding(horizontal = horizontal),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)
        ) {
            if (onBack != null) {
                StuffGlassIconButton(
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    onClick = onBack
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = com.yilai.stuff.core.rememberImmersed(title),
                    style = StuffType.title,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = com.yilai.stuff.core.rememberImmersed(subtitle),
                        style = StuffType.label,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(
                modifier = Modifier.padding(
                    end = if (search != null) lerp(0.dp, bubble + StuffSpace.gapTight, t) else 0.dp
                ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(StuffSpace.gapTight),
                content = actions
            )
        }

        if (search != null) {
            StuffLiquidGlassSurface(
                modifier = Modifier
                    .offset(x = fieldX, y = fieldY)
                    .width(fieldWidth)
                    .height(bubble)
                    .then(
                        if (t > 0.5f) {
                            Modifier.clickable { focused = true }
                        } else {
                            Modifier
                        }
                    ),
                shape = RoundedCornerShape(fieldRadius),
                elevation = 6.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = fieldPadding),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Search",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .alpha(textAlpha)
                            .padding(start = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        androidx.compose.foundation.layout.Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (search.query.isEmpty()) {
                                Text(
                                    text = search.placeholder,
                                    style = StuffType.secondary,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = search.query,
                                onValueChange = search.onQueryChange,
                                singleLine = true,
                                textStyle = StuffType.secondary.copy(
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(
                                    onSearch = { focusManager.clearFocus() }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(focusRequester)
                                    .onFocusChanged {
                                        if (focused != it.isFocused) {
                                            focused = it.isFocused
                                        }
                                    }
                            )
                        }
                        if (search.query.isNotEmpty()) {
                            IconButton(
                                onClick = { search.onQueryChange("") },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
