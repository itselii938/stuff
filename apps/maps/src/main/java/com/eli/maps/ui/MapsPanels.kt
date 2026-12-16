package com.eli.maps.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.eli.maps.MapPlace
import com.eli.maps.MapRoute
import com.eli.maps.TravelMode
import com.yilai.stuff.core.StuffFloatingPillRow
import com.yilai.stuff.core.StuffGlassIconButton
import com.yilai.stuff.core.StuffGlassPillButton
import com.yilai.stuff.core.StuffGlassSegmentTab
import com.yilai.stuff.core.StuffLiquidGlassSurface
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.kit.StuffScreenState
import com.yilai.stuff.kit.StuffSkeletonRows
import com.yilai.stuff.kit.StuffSpace
import com.yilai.stuff.kit.StuffStateView
import com.yilai.stuff.kit.StuffType
import com.yilai.stuff.kit.stuffHairline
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
    onPlaceClick: (MapPlace) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (state is PlaceSearchState.Idle) return
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(StuffRadii.largeShape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(StuffSpace.hairline, stuffHairline(), StuffRadii.largeShape)
    ) {
        when (state) {
            PlaceSearchState.Idle -> Unit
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
    route: MapRoute?,
    travelMode: TravelMode,
    onTravelModeChange: (TravelMode) -> Unit,
    onDirections: () -> Unit,
    onStartNavigation: () -> Unit,
    modifier: Modifier = Modifier
) {
    StuffLiquidGlassSurface(
        modifier = modifier.fillMaxWidth(),
        shape = StuffRadii.largeShape
    ) {
        Column(
            modifier = Modifier.padding(StuffSpace.gutterTight),
            verticalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)
        ) {
            Text(
                text = place.displayName,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = StuffType.body,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            StuffFloatingPillRow {
                TravelMode.entries.forEach { mode ->
                    StuffGlassSegmentTab(
                        label = mode.label,
                        selected = travelMode == mode,
                        onClick = { onTravelModeChange(mode) }
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (route != null) {
                    val km = (route.distanceMeters / 100.0).roundToInt() / 10.0
                    val min = (route.durationSeconds / 60.0).roundToInt().coerceAtLeast(1)
                    Text(
                        text = "$km km • $min min",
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
                        text = "${place.lat.toString().take(7)}, ${place.lon.toString().take(7)}",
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