package com.yilai.stuff.core

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.pow

/**
 * Safe inline expression evaluator for Global Spotlight & App Drawer search.
 * Only evaluates inputs that contain at least one arithmetic operator.
 */
object StuffSpotlightMath {
    private val operatorChars = setOf('+', '-', '*', '/', '^', '%')

    fun evaluate(raw: String): String? {
        val expr = raw.trim().replace("×", "*").replace("÷", "/")
        if (expr.isEmpty() || expr.none { it in operatorChars }) return null
        val parser = Parser(expr)
        val result = parser.parseExpression() ?: return null
        parser.skipWhitespace()
        if (!parser.isAtEnd) return null
        if (!result.isFinite()) return null
        return formatResult(result)
    }

    private fun formatResult(value: Double): String {
        val bd = BigDecimal.valueOf(value).setScale(8, RoundingMode.HALF_UP).stripTrailingZeros()
        return bd.toPlainString()
    }

    private class Parser(private val src: String) {
        private var pos = 0

        val isAtEnd: Boolean get() = pos >= src.length

        fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        fun parseExpression(): Double? {
            var left = parseTerm() ?: return null
            while (true) {
                skipWhitespace()
                if (pos >= src.length) break
                val op = src[pos]
                if (op != '+' && op != '-') break
                pos++
                val right = parseTerm() ?: return null
                left = if (op == '+') left + right else left - right
            }
            return left
        }

        private fun parseTerm(): Double? {
            var left = parsePower() ?: return null
            while (true) {
                skipWhitespace()
                if (pos >= src.length) break
                val op = src[pos]
                if (op != '*' && op != '/' && op != '%') break
                pos++
                val right = parsePower() ?: return null
                left = when (op) {
                    '*' -> left * right
                    '/' -> if (right == 0.0) return null else left / right
                    '%' -> if (right == 0.0) return null else left % right
                    else -> left
                }
            }
            return left
        }

        private fun parsePower(): Double? {
            val base = parseUnary() ?: return null
            skipWhitespace()
            if (pos < src.length && src[pos] == '^') {
                pos++
                val exp = parsePower() ?: return null
                return base.pow(exp)
            }
            return base
        }

        private fun parseUnary(): Double? {
            skipWhitespace()
            if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) {
                val sign = if (src[pos] == '-') -1.0 else 1.0
                pos++
                val v = parseUnary() ?: return null
                return sign * v
            }
            return parsePrimary()
        }

        private fun parsePrimary(): Double? {
            skipWhitespace()
            if (pos >= src.length) return null
            if (src[pos] == '(') {
                pos++
                val inner = parseExpression() ?: return null
                skipWhitespace()
                if (pos >= src.length || src[pos] != ')') return null
                pos++
                return inner
            }
            val start = pos
            var seenDot = false
            while (pos < src.length && (src[pos].isDigit() || (src[pos] == '.' && !seenDot))) {
                if (src[pos] == '.') seenDot = true
                pos++
            }
            if (pos == start) return null
            return src.substring(start, pos).toDoubleOrNull()
        }
    }
}

/**
 * Hands a prompt (and optional staged URI) directly to ShallowFind.
 * ShallowFind persists pending shares across sign-in / Temp Chat / Local Mode walls.
 */
fun launchShallowFindPrompt(
    context: Context,
    prompt: String,
    uriString: String? = null,
    mimeType: String? = null
) {
    val cleanPrompt = prompt.trim()
    MiniAppWindowLauncher.launch(context, "shallowseek") {
        action = Intent.ACTION_SEND
        type = mimeType ?: if (uriString != null) "*/*" else "text/plain"
        if (cleanPrompt.isNotBlank()) {
            putExtra(Intent.EXTRA_TEXT, cleanPrompt)
        }
        if (!uriString.isNullOrBlank()) {
            putExtra(Intent.EXTRA_STREAM, Uri.parse(uriString))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}

fun buildSuperHubAiPrompt(items: List<StuffSuperHubItem>): Pair<String, StuffSuperHubItem?> {
    val firstMedia = items.firstOrNull { !it.uriString.isNullOrBlank() }
    val summaryLines = items.take(5).mapNotNull { item ->
        val body = item.text.trim().ifBlank { item.title.trim() }
        if (body.isBlank()) null else "- $body"
    }
    val prompt = if (summaryLines.isEmpty()) {
        "Help me with these staged SuperHub items."
    } else {
        "Help me summarize or work with these staged items:\n${summaryLines.joinToString("\n")}"
    }
    return prompt to firstMedia
}

private data class SpotlightQuickAction(
    val id: String,
    val title: String,
    val subtitle: String,
    val keywords: String,
    val icon: ImageVector,
    val onRun: () -> Unit
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StuffSpotlightOverlay(
    visible: Boolean,
    initialQuery: String = "",
    superHubItems: List<StuffSuperHubItem> = emptyList(),
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf(initialQuery) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(visible, initialQuery) {
        if (visible) {
            query = initialQuery
            runCatching { focusRequester.requestFocus() }
        }
    }

    BackHandler(enabled = visible) { onDismiss() }

    val quickActions = remember(context, onDismiss) {
        listOf(
            SpotlightQuickAction(
                id = "superhub",
                title = "Open SuperHub",
                subtitle = "Floating cross-app staging tray",
                keywords = "superhub tray clipboard drag stage",
                icon = Icons.Rounded.Layers,
                onRun = { onDismiss(); StuffOsShell.openSuperHub() }
            ),
            SpotlightQuickAction(
                id = "control_center",
                title = "Control Center",
                subtitle = "Quick toggles, brightness & volume",
                keywords = "control center quick settings wifi bluetooth",
                icon = Icons.Rounded.Tune,
                onRun = { onDismiss(); StuffOsShell.openShade(1) }
            ),
            SpotlightQuickAction(
                id = "notifications",
                title = "Notification Center",
                subtitle = "View recent alerts",
                keywords = "notifications alerts shade",
                icon = Icons.Rounded.Notifications,
                onRun = { onDismiss(); StuffOsShell.openShade(0) }
            ),
            SpotlightQuickAction(
                id = "settings",
                title = "Stuff Settings",
                subtitle = "Theme, glass, SuperHub & permissions",
                keywords = "settings preferences theme glass",
                icon = Icons.Rounded.Settings,
                onRun = { onDismiss(); MiniAppWindowLauncher.launch(context, "settings") }
            )
        )
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(StuffSprings.effect()) + slideInVertically(StuffSprings.spatialFast()) { -it / 8 },
        exit = fadeOut(StuffSprings.effect()) + slideOutVertically(StuffSprings.spatialFast()) { -it / 8 }
    ) {
        val trimmed = query.trim()
        val mathResult = remember(trimmed) { StuffSpotlightMath.evaluate(trimmed) }
        val matchingApps = remember(trimmed) {
            if (trimmed.isBlank()) {
                MiniAppRegistry.allApps.filter { MiniAppController.isEnabled(context, it.id) }.take(8)
            } else {
                MiniAppRegistry.allApps.filter {
                    MiniAppController.isEnabled(context, it.id) && (
                        it.name.contains(trimmed, ignoreCase = true) ||
                            it.id.contains(trimmed, ignoreCase = true) ||
                            it.defaultFolder.contains(trimmed, ignoreCase = true)
                        )
                }.take(6)
            }
        }
        val matchingHubItems = remember(trimmed, superHubItems) {
            if (trimmed.isBlank()) emptyList()
            else superHubItems.filter {
                it.title.contains(trimmed, ignoreCase = true) ||
                    it.text.contains(trimmed, ignoreCase = true) ||
                    it.sourceAppId.contains(trimmed, ignoreCase = true)
            }.take(4)
        }
        val matchingActions = remember(trimmed, quickActions) {
            if (trimmed.isBlank()) quickActions
            else quickActions.filter {
                it.title.contains(trimmed, ignoreCase = true) ||
                    it.keywords.contains(trimmed, ignoreCase = true)
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.58f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .imePadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                StuffLiquidGlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    variant = StuffGlassVariant.REGULAR
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Box(modifier = Modifier.weight(1f)) {
                            if (query.isEmpty()) {
                                Text(
                                    text = "Search apps, SuperHub, math, or ask AI…",
                                    color = Color.White.copy(alpha = 0.62f),
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = query,
                                onValueChange = { query = it },
                                singleLine = true,
                                textStyle = TextStyle(
                                    color = Color.White,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(
                                    onSearch = {
                                        val topApp = matchingApps.firstOrNull()
                                        if (trimmed.isNotEmpty() && topApp != null && topApp.name.equals(trimmed, ignoreCase = true)) {
                                            onDismiss()
                                            MiniAppWindowLauncher.launch(context, topApp.id)
                                        } else if (trimmed.isNotEmpty()) {
                                            onDismiss()
                                            launchShallowFindPrompt(context, trimmed)
                                        }
                                    }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(focusRequester)
                            )
                        }
                        if (query.isNotEmpty()) {
                            IconButton(
                                onClick = { query = "" },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear",
                                    tint = Color.White.copy(alpha = 0.8f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        } else {
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Close Spotlight",
                                    tint = Color.White.copy(alpha = 0.8f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (mathResult != null) {
                        item(key = "math") {
                            StuffLiquidGlassSurface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        cm?.setPrimaryClip(ClipData.newPlainText("Calculation", mathResult))
                                        Toast.makeText(context, "Copied $mathResult", Toast.LENGTH_SHORT).show()
                                    },
                                shape = RoundedCornerShape(20.dp),
                                variant = StuffGlassVariant.REGULAR
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Calculate,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "= $mathResult",
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                        Text(
                                            text = "Tap to copy result",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White.copy(alpha = 0.65f)
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = "Copy",
                                        tint = Color.White.copy(alpha = 0.75f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (trimmed.isNotEmpty()) {
                        item(key = "ask_ai") {
                            StuffLiquidGlassSurface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onDismiss()
                                        launchShallowFindPrompt(context, trimmed)
                                    },
                                shape = RoundedCornerShape(20.dp),
                                variant = StuffGlassVariant.REGULAR
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.AutoAwesome,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Ask ShallowFind",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color.White
                                        )
                                        Text(
                                            text = "\"$trimmed\"",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color.White.copy(alpha = 0.75f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        item(key = "ai_chips") {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SpotlightChip(
                                    label = "Ask ShallowFind",
                                    icon = Icons.Rounded.AutoAwesome,
                                    onClick = {
                                        onDismiss()
                                        MiniAppWindowLauncher.launch(context, "shallowseek")
                                    }
                                )
                                if (superHubItems.isNotEmpty()) {
                                    SpotlightChip(
                                        label = "Ask AI about SuperHub (${superHubItems.size})",
                                        icon = Icons.Rounded.Layers,
                                        onClick = {
                                            val (prompt, mediaItem) = buildSuperHubAiPrompt(superHubItems)
                                            onDismiss()
                                            launchShallowFindPrompt(
                                                context = context,
                                                prompt = prompt,
                                                uriString = mediaItem?.uriString,
                                                mimeType = mediaItem?.mimeType
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }

                    if (matchingApps.isNotEmpty()) {
                        item(key = "apps") {
                            StuffLiquidGlassSurface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(22.dp),
                                variant = StuffGlassVariant.REGULAR
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = if (trimmed.isBlank()) "Quick Apps" else "Apps",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White.copy(alpha = 0.7f)
                                    )
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        matchingApps.forEach { app ->
                                            Column(
                                                modifier = Modifier
                                                    .width(70.dp)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .clickable {
                                                        onDismiss()
                                                        MiniAppWindowLauncher.launch(context, app.id)
                                                    }
                                                    .padding(vertical = 6.dp, horizontal = 4.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(40.dp)
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .background(Color.White.copy(alpha = 0.14f)),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    val iconBitmap = remember(app.iconRes) {
                                                        runCatching {
                                                            val d = ContextCompat.getDrawable(context, app.iconRes)
                                                                ?: return@runCatching null
                                                            val px = 96
                                                            val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
                                                            val c = android.graphics.Canvas(bmp)
                                                            d.setBounds(0, 0, px, px)
                                                            d.draw(c)
                                                            bmp.asImageBitmap()
                                                        }.getOrNull()
                                                    }
                                                    if (iconBitmap != null) {
                                                        Image(
                                                            bitmap = iconBitmap,
                                                            contentDescription = app.name,
                                                            modifier = Modifier.size(30.dp)
                                                        )
                                                    } else {
                                                        Icon(
                                                            imageVector = Icons.Rounded.AutoAwesome,
                                                            contentDescription = app.name,
                                                            tint = Color.White,
                                                            modifier = Modifier.size(20.dp)
                                                        )
                                                    }
                                                }
                                                Text(
                                                    text = app.name,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = Color.White,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (matchingHubItems.isNotEmpty()) {
                        item(key = "hub_header") {
                            Text(
                                text = "SuperHub",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White.copy(alpha = 0.72f),
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }
                        items(matchingHubItems, key = { "hub_${it.id}" }) { hubItem ->
                            StuffLiquidGlassSurface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onDismiss()
                                        StuffOsShell.openSuperHub()
                                    },
                                shape = RoundedCornerShape(18.dp),
                                variant = StuffGlassVariant.REGULAR
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Layers,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = hubItem.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = Color.White,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (hubItem.text.isNotBlank() && hubItem.text != hubItem.title) {
                                            Text(
                                                text = hubItem.text,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = Color.White.copy(alpha = 0.7f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (matchingActions.isNotEmpty()) {
                        item(key = "actions") {
                            StuffLiquidGlassSurface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(22.dp),
                                variant = StuffGlassVariant.REGULAR
                            ) {
                                Column(modifier = Modifier.padding(vertical = 6.dp)) {
                                    matchingActions.forEach { action ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable(onClick = action.onRun)
                                                .padding(horizontal = 14.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Icon(
                                                imageVector = action.icon,
                                                contentDescription = null,
                                                tint = Color.White.copy(alpha = 0.9f),
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = action.title,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.Medium,
                                                    color = Color.White
                                                )
                                                Text(
                                                    text = action.subtitle,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = Color.White.copy(alpha = 0.65f)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpotlightChip(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50.dp))
            .background(Color.White.copy(alpha = 0.14f))
            .border(1.dp, Color(0x38FFFFFF), RoundedCornerShape(50.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
            color = Color.White
        )
    }
}
