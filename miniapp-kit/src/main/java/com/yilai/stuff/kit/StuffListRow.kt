package com.yilai.stuff.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import com.yilai.stuff.core.StuffConcentricScope
import com.yilai.stuff.core.StuffRadii

/**
 * The one row every list in every mini-app uses.
 *
 * 72dp tall, 22dp leading slot (or a larger one for artwork), 12dp gap, title 16, secondary 13 on
 * one line, optional trailing slot. [selected] marks the row the screen is currently about, for
 * a playing track or an open conversation. Content is solid; only chrome floats.
 */
@Composable
fun StuffListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    leadingSize: Dp = StuffSpace.leading,
    trailing: (@Composable () -> Unit)? = null,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val shape: RoundedCornerShape = StuffRadii.largeShape
    StuffConcentricScope(
        outerRadius = StuffRadii.large,
        borderWidth = StuffSpace.hairline,
        padding = StuffSpace.gap
    ) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = StuffSpace.row)
            .clip(shape)
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
                else MaterialTheme.colorScheme.surfaceContainerLow
            )
            .border(StuffSpace.hairline, stuffHairline(), shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = StuffSpace.gutterTight, vertical = StuffSpace.gap),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(StuffSpace.gap)
    ) {
        if (leading != null) {
            Box(
                modifier = Modifier.size(leadingSize),
                contentAlignment = Alignment.Center
            ) {
                leading()
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = com.yilai.stuff.core.rememberImmersed(title),
                style = StuffType.body,
                fontWeight = FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = com.yilai.stuff.core.rememberImmersed(subtitle),
                    style = StuffType.secondary,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (trailing != null) {
            Box(contentAlignment = Alignment.Center) { trailing() }
        }
    }
    }
}
