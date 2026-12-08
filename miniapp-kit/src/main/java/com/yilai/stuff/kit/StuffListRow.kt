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
import com.yilai.stuff.core.StuffConcentricScope
import com.yilai.stuff.core.StuffRadii

/**
 * The one row every list in every mini-app uses.
 *
 * 72dp tall, 22dp leading slot, 12dp gap, title 16, secondary 13 on one line, optional trailing
 * slot. Content is solid; only chrome floats.
 */
@Composable
fun StuffListRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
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
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(StuffSpace.hairline, stuffHairline(), shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = StuffSpace.gutterTight, vertical = StuffSpace.gap),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(StuffSpace.gap)
    ) {
        if (leading != null) {
            Box(
                modifier = Modifier.size(StuffSpace.leading),
                contentAlignment = Alignment.Center
            ) {
                leading()
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = StuffType.body,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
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
