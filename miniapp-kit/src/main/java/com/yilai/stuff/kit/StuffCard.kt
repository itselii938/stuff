package com.yilai.stuff.kit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.yilai.stuff.core.StuffConcentricScope
import com.yilai.stuff.core.StuffRadii

/**
 * Content card: solid, radius 22, 13 percent hairline, 16dp inside. Chrome floats, content does
 * not, which is why this is not glass.
 */
@Composable
fun StuffCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    StuffConcentricScope(
        outerRadius = StuffRadii.large,
        borderWidth = StuffSpace.hairline,
        padding = StuffSpace.gutterTight
    ) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .clip(StuffRadii.largeShape)
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .border(StuffSpace.hairline, stuffHairline(), StuffRadii.largeShape)
                .padding(StuffSpace.gutterTight),
            verticalArrangement = Arrangement.spacedBy(StuffSpace.gapTight),
            content = content
        )
    }
}

/** Uppercase tracked label that starts a section. 11/14, not 13. */
@Composable
fun StuffSectionLabel(
    text: String,
    modifier: Modifier = Modifier
) {
    androidx.compose.material3.Text(
        text = com.yilai.stuff.core.rememberImmersed(text).uppercase(),
        style = StuffType.label,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(top = StuffSpace.gapTight)
    )
}
