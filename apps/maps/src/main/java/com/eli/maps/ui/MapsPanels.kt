package com.eli.maps.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eli.maps.MapPlace
import com.eli.maps.MapRoute
import com.eli.maps.TravelMode
import com.eli.maps.domain.SavedPlaceData
import com.yilai.stuff.core.StuffFloatingPillRow
import com.yilai.stuff.core.StuffGlassIconButton
import com.yilai.stuff.core.StuffGlassPillButton
import com.yilai.stuff.core.StuffGlassSegmentTab
import com.yilai.stuff.core.StuffLiquidGlassSurface
import com.yilai.stuff.core.StuffPopupSheet
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.kit.StuffScreenState
import com.yilai.stuff.kit.StuffSkeletonRows
import com.yilai.stuff.kit.StuffSpace
import com.yilai.stuff.kit.StuffStateView
import com.yilai.stuff.kit.StuffType
import com.yilai.stuff.kit.stuffHairline
import java.util.Locale
import kotlin.math.roundToInt

internal sealed interface PlaceSearchState {
    data object Idle : PlaceSearchState
    data object Searching : PlaceSearchState
    data class Results(val places: List<MapPlace>) : PlaceSearchState
    data object Empty : PlaceSearchState
    data class Failed(val offline: Boolean) : PlaceSearchState
}

private val SearchPanelMaxHeight = StuffSpace.row * 3

@Composable
internal fun PlaceSearchPanel(
    state: PlaceSearchState,
    query: String,
    recentSearches: List<String>,
    onRecentClick: (String) -> Unit,
    onPlaceClick: (MapPlace) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (state is PlaceSearchState.Idle && recentSearches.isEmpty()) return
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(StuffRadii.largeShape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(StuffSpace.hairline, stuffHairline(), StuffRadii.largeShape)
    ) {
        when (state) {
            PlaceSearchState.Idle -> LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = SearchPanelMaxHeight)
            ) {
                items(recentSearches) { recent ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = StuffSpace.row)
                            .clickable { onRecentClick(recent) }
                            .padding(horizontal = StuffSpace.gutterTight, vertical = StuffSpace.gap),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(StuffSpace.gap)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(StuffSpace.leading)
                        )
                        Text(
                            text = recent,
                            style = StuffType.body,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            PlaceSearchState.Searching -> StuffSkeletonRows(
                count = 2,
                modifier = Modifier.padding(StuffSpace.gutterTight)
            )
            PlaceSearchState.Empty -> StuffStateView(
                state = StuffScreenState.Empty(
                    glyph = Icons.Rounded.SearchOff,
                    message = "No places match \"$query\"."
                ),
                compact = true
            )
            is PlaceSearchState.Failed -> StuffStateView(
                state = StuffScreenState.Error(
                    message = if (state.offline) "You're offline. Searching needs a connection."
                    else "Could not search places.",
                    onRetry = onRetry
                ),
                compact = true
            )
            is PlaceSearchState.Results -> LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = SearchPanelMaxHeight)
            ) {
                items(state.places) { place ->
                    PlaceResultRow(place = place, onClick = { onPlaceClick(place) })
                }
            }
        }
    }
}

@Composable
internal fun PlaceResultRow(place: MapPlace, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = StuffSpace.row)
            .clickable(onClick = onClick)
            .padding(horizontal = StuffSpace.gutterTight, vertical = StuffSpace.gap),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(StuffSpace.gap)
    ) {
        Icon(
            imageVector = Icons.Rounded.LocationOn,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(StuffSpace.leading)
        )
        Text(
            text = place.displayName,
            style = StuffType.body,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
internal fun NavigationBanner(
    instruction: String,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    StuffLiquidGlassSurface(
        modifier = modifier.fillMaxWidth(),
        shape = StuffRadii.largeShape
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = StuffSpace.gutterTight, vertical = StuffSpace.gap),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Navigation,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(StuffSpace.leading)
            )
            Spacer(Modifier.width(StuffSpace.gap))
            Text(
                text = instruction,
                style = StuffType.body,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(StuffSpace.gapTight))
            StuffGlassIconButton(
                icon = Icons.Rounded.Close,
                contentDescription = "Stop navigation",
                onClick = onStop
            )
        }
    }
}

@Composable
internal fun SelectedPlaceCard(
    place: MapPlace,
    isSaved: Boolean,
    routes: List<MapRoute>,
    selectedRouteIndex: Int,
    routeLoading: Boolean,
    travelMode: TravelMode,
    onTravelModeChange: (TravelMode) -> Unit,
    onSelectRouteIndex: (Int) -> Unit,
    onToggleSave: () -> Unit,
    onShare: () -> Unit,
    onCopy: () -> Unit,
    onClose: () -> Unit,
    onDirections: () -> Unit,
    onStartNavigation: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeRoute = routes.getOrNull(selectedRouteIndex)
    StuffLiquidGlassSurface(
        modifier = modifier.fillMaxWidth(),
        shape = StuffRadii.largeShape
    ) {
        Column(
            modifier = Modifier.padding(StuffSpace.gutterTight),
            verticalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = place.displayName,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = StuffType.body,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onToggleSave, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = if (isSaved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        contentDescription = if (isSaved) "Remove saved place" else "Save place",
                        tint = if (isSaved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onCopy, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = "Copy location",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onShare, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = "Share location",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Clear pin",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            StuffFloatingPillRow {
                TravelMode.entries.forEach { mode ->
                    StuffGlassSegmentTab(
                        label = mode.label,
                        selected = travelMode == mode,
                        onClick = { onTravelModeChange(mode) }
                    )
                }
            }

            if (routes.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    routes.forEachIndexed { idx, r ->
                        val min = (r.durationSeconds / 60.0).roundToInt().coerceAtLeast(1)
                        val selected = idx == selectedRouteIndex
                        Surface(
                            shape = StuffRadii.pillShape,
                            color = if (selected) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            modifier = Modifier
                                .clip(StuffRadii.pillShape)
                                .clickable { onSelectRouteIndex(idx) }
                        ) {
                            Text(
                                text = "Route ${idx + 1} · $min min",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (routeLoading) {
                    Text(
                        text = "Finding routes...",
                        style = StuffType.secondary,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                } else if (activeRoute != null) {
                    val km = (activeRoute.distanceMeters / 100.0).roundToInt() / 10.0
                    val min = (activeRoute.durationSeconds / 60.0).roundToInt().coerceAtLeast(1)
                    Text(
                        text = "$km km · $min min",
                        style = StuffType.body.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = StuffSpace.gapTight)
                    )
                    StuffGlassPillButton(
                        label = "Start navigation",
                        leadingIcon = Icons.Rounded.Navigation,
                        onClick = onStartNavigation
                    )
                } else {
                    Text(
                        text = String.format(Locale.US, "%.4f, %.4f", place.lat, place.lon),
                        style = StuffType.secondary.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = StuffSpace.gapTight)
                    )
                    StuffGlassPillButton(
                        label = "Directions",
                        leadingIcon = Icons.Rounded.Directions,
                        onClick = onDirections
                    )
                }
            }
        }
    }
}

@Composable
internal fun SavedPlacesSheet(
    savedPlaces: List<SavedPlaceData>,
    onSelect: (SavedPlaceData) -> Unit,
    onRemove: (SavedPlaceData) -> Unit,
    onDismiss: () -> Unit
) {
    StuffPopupSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 460.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Saved places",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            if (savedPlaces.isEmpty()) {
                StuffStateView(
                    state = StuffScreenState.Empty(
                        glyph = Icons.Rounded.BookmarkBorder,
                        message = "No saved places yet. Tap the bookmark on any place card."
                    ),
                    compact = true
                )
            } else {
                savedPlaces.forEach { place ->
                    Surface(
                        shape = StuffRadii.mediumShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(StuffRadii.mediumShape)
                            .clickable {
                                onDismiss()
                                onSelect(place)
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = place.displayName,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = String.format(Locale.US, "%.4f, %.4f", place.lat, place.lon),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { onRemove(place) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove saved place")
                            }
                        }
                    }
                }
            }
        }
    }
}
