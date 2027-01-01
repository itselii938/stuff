package com.eli.calculator

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eli.calculator.ui.theme.CalculatorTheme
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.kit.StuffMiniAppHeader
import com.yilai.stuff.kit.StuffSpace
import com.yilai.stuff.kit.stuffHeaderHeight
import com.yilai.stuff.core.StuffFloatingPillRow
import com.yilai.stuff.core.StuffGlassHost
import com.yilai.stuff.core.StuffGlassIconButton
import com.yilai.stuff.core.StuffGlassSegmentTab
import com.yilai.stuff.core.StuffLiquidGlassSurface
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

internal enum class CalcMode(val label: String) {
    STANDARD("Standard"),
    SCIENTIFIC("Scientific"),
    CONVERTER("Convert")
}


@Composable
fun CalculatorApp(modifier: Modifier = Modifier) {
    var mode by remember { mutableStateOf(CalcMode.STANDARD) }
    var expression by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var useDegrees by remember { mutableStateOf(true) }
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val scheme = MaterialTheme.colorScheme

    // Real-time evaluation as the user types!
    val liveEval = remember(expression, useDegrees) {
        if (expression.isBlank()) null
        else ScientificEvaluator.evaluateDetailed(expression, useDegrees)
    }
    val liveResult = when (liveEval) {
        is ScientificEvaluator.EvalResult.Ok -> ScientificEvaluator.formatNumber(liveEval.value)
        is ScientificEvaluator.EvalResult.Error -> errorMessage ?: ""
        null -> ""
    }

    StuffGlassHost(
        modifier = modifier
            .fillMaxSize()
            .background(scheme.background),
        overlay = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
            ) {
                StuffMiniAppHeader(
                    title = "Calculator",
                    subtitle = mode.label
                )
                StuffFloatingPillRow {
                    CalcMode.entries.forEach { m ->
                        StuffGlassSegmentTab(
                            label = m.label,
                            selected = mode == m,
                            onClick = { mode = m }
                        )
                    }
                }
            }
        }
    ) { glassSource ->
        Column(
            modifier = glassSource
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars)
                .padding(
                    top = stuffHeaderHeight(false) + StuffSpace.gapTight + StuffSpace.control + StuffSpace.gap,
                    start = StuffSpace.gutterTight,
                    end = StuffSpace.gutterTight,
                    bottom = 12.dp
                ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (mode == CalcMode.CONVERTER) {
                UnitConverterPane(
                    onCopy = { value ->
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        clipboard.setText(AnnotatedString(value))
                        android.widget.Toast.makeText(context, "Copied", android.widget.Toast.LENGTH_SHORT).show()
                    }
                )
            } else {
                // Expression + Real-time Result display
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.Bottom,
                    horizontalAlignment = Alignment.End
                ) {
                    Text(
                        text = expression.ifEmpty { "0" },
                        style = MaterialTheme.typography.headlineMedium,
                        color = scheme.onSurface,
                        textAlign = TextAlign.End,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = liveResult,
                        style = MaterialTheme.typography.displayMedium.copy(fontSize = 46.sp),
                        color = if (errorMessage != null) scheme.error else scheme.primary,
                        fontWeight = FontWeight.Light,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = errorMessage == null && liveResult.isNotEmpty() && liveResult != "Error") {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                clipboard.setText(AnnotatedString(liveResult))
                                android.widget.Toast.makeText(context, "Copied", android.widget.Toast.LENGTH_SHORT).show()
                            }
                    )
                }

                // Scientific function rows
                if (mode == CalcMode.SCIENTIFIC) {
                    val sciRows = listOf(
                        listOf(if (useDegrees) "DEG" else "RAD", "sin", "cos", "tan", "π"),
                        listOf("ln", "log", "√", "^", "e"),
                        listOf("(", ")", "!", "asin", "acos")
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        sciRows.forEach { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                row.forEach { token ->
                                    CalcKey(
                                        label = token,
                                        containerColor = scheme.surfaceContainerHigh,
                                        contentColor = if (token == "DEG" || token == "RAD") scheme.primary else scheme.onSurface,
                                        heightDp = 42,
                                        fontSizeSp = 14,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            when (token) {
                                                "DEG", "RAD" -> useDegrees = !useDegrees
                                                "sin", "cos", "tan", "asin", "acos", "ln", "log" -> expression += "$token("
                                                else -> expression += token
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Standard keypad
                val rows = listOf(
                    listOf("AC", "⌫", "%", "÷"),
                    listOf("7", "8", "9", "×"),
                    listOf("4", "5", "6", "−"),
                    listOf("1", "2", "3", "+"),
                    listOf("±", "0", ".", "=")
                )
                val keyHeight = if (mode == CalcMode.SCIENTIFIC) 56 else 72
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    rows.forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            row.forEach { key ->
                                val isOp = key in listOf("÷", "×", "−", "+")
                                val isEq = key == "="
                                val isTop = key in listOf("AC", "⌫", "%")
                                val bg = when {
                                    isEq -> scheme.primary
                                    isOp -> scheme.primary.copy(alpha = 0.18f)
                                    isTop -> scheme.surfaceContainerHighest
                                    else -> scheme.surfaceContainerLow
                                }
                                val fg = when {
                                    isEq -> scheme.onPrimary
                                    isOp -> scheme.primary
                                    else -> scheme.onSurface
                                }
                                CalcKey(
                                    label = key,
                                    containerColor = bg,
                                    contentColor = fg,
                                    heightDp = keyHeight,
                                    fontSizeSp = if (mode == CalcMode.SCIENTIFIC) 20 else 24,
                                    isBackspace = key == "⌫",
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            when (key) {
                                                "AC" -> {
                                                    expression = ""
                                                    errorMessage = null
                                                }
                                                "⌫" -> {
                                                    errorMessage = null
                                                    if (expression.isNotEmpty()) expression = expression.dropLast(1)
                                                }
                                                "±" -> {
                                                    errorMessage = null
                                                    if (expression.isNotEmpty()) {
                                                        expression = if (expression.startsWith("-") || expression.startsWith("−")) expression.drop(1)
                                                        else "-$expression"
                                                    }
                                                }
                                                "." -> {
                                                    errorMessage = null
                                                    val currentToken = expression.takeLastWhile { it.isDigit() || it == '.' }
                                                    if (!currentToken.contains('.')) {
                                                        expression += if (currentToken.isEmpty()) "0." else "."
                                                    }
                                                }
                                                "=" -> {
                                                    when (val outcome = liveEval) {
                                                        is ScientificEvaluator.EvalResult.Ok -> {
                                                            errorMessage = null
                                                            expression = ScientificEvaluator.formatNumber(outcome.value)
                                                        }
                                                        is ScientificEvaluator.EvalResult.Error -> {
                                                            errorMessage = outcome.message.ifBlank { "Error" }
                                                        }
                                                        null -> Unit
                                                    }
                                                }
                                                else -> {
                                                    errorMessage = null
                                                    expression += key
                                                }
                                            }
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UnitConverterPane(
    onCopy: (String) -> Unit
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current

    var category by remember { mutableStateOf(ConverterCategory.LENGTH) }
    var currencyRates by remember { mutableStateOf(UnitConverterEngine.loadCachedRates(context)) }
    var inputText by remember { mutableStateOf("1") }
    var fromIndex by remember(category) { mutableIntStateOf(0) }
    var toIndex by remember(category) { mutableIntStateOf(1) }
    var showFromMenu by remember { mutableStateOf(false) }
    var showToMenu by remember { mutableStateOf(false) }

    LaunchedEffect(category) {
        if (category == ConverterCategory.CURRENCY) {
            // Rates were prefetched at app open; just pick up whatever landed in the cache.
            currencyRates = UnitConverterEngine.loadCachedRates(context)
        }
    }

    val units = remember(category, currencyRates) {
        UnitConverterEngine.unitsFor(category, currencyRates)
    }
    val fromUnit = units.getOrElse(fromIndex) { units.first() }
    val toUnit = units.getOrElse(toIndex) { units.getOrElse(1) { units.first() } }

    // Real-time live conversion as user types (also supports inline math like 12+5!)
    val convertedText = remember(inputText, fromUnit, toUnit) {
        if (inputText.isBlank()) return@remember ""
        val parsed = ScientificEvaluator.evaluate(inputText) ?: inputText.toDoubleOrNull()
        if (parsed == null) "Invalid"
        else {
            val result = UnitConverterEngine.convert(parsed, fromUnit, toUnit)
            if (result.isNaN() || result.isInfinite()) "N/A"
            else ScientificEvaluator.formatNumber(result)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Scrollable ALL-units category row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ConverterCategory.entries.forEach { cat ->
                FilterChip(
                    selected = category == cat,
                    onClick = {
                        category = cat
                        fromIndex = 0
                        toIndex = if (UnitConverterEngine.unitsFor(cat, currencyRates).size > 1) 1 else 0
                    },
                    label = { Text(cat.label) }
                )
            }
        }

        // From Card
        Surface(
            shape = StuffRadii.largeShape,
            color = scheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(StuffRadii.smallShape)
                            .clickable { showFromMenu = true }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "${fromUnit.name} (${fromUnit.symbol})",
                            style = MaterialTheme.typography.labelLarge,
                            color = scheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Icon(Icons.Rounded.ArrowDropDown, contentDescription = null, tint = scheme.primary)
                    }
                    DropdownMenu(expanded = showFromMenu, onDismissRequest = { showFromMenu = false }) {
                        units.forEachIndexed { idx, u ->
                            DropdownMenuItem(
                                text = { Text("${u.name} (${u.symbol})") },
                                onClick = {
                                    fromIndex = idx
                                    showFromMenu = false
                                }
                            )
                        }
                    }
                }
                Text(
                    text = inputText.ifEmpty { "0" },
                    style = MaterialTheme.typography.headlineLarge,
                    color = scheme.onSurface,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Swap button
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            StuffGlassIconButton(
                icon = Icons.Rounded.SwapVert,
                contentDescription = "Swap units",
                onClick = {
                    val tmp = fromIndex
                    fromIndex = toIndex
                    toIndex = tmp
                },
                size = 40.dp,
                iconSize = 20.dp
            )
        }

        // To Card (live real-time answer!)
        Surface(
            shape = StuffRadii.largeShape,
            color = scheme.surfaceContainerHigh,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = convertedText != "Invalid") { onCopy(convertedText) }
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Box {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(StuffRadii.smallShape)
                            .clickable { showToMenu = true }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "${toUnit.name} (${toUnit.symbol})",
                            style = MaterialTheme.typography.labelLarge,
                            color = scheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Icon(Icons.Rounded.ArrowDropDown, contentDescription = null, tint = scheme.primary)
                    }
                    DropdownMenu(expanded = showToMenu, onDismissRequest = { showToMenu = false }) {
                        units.forEachIndexed { idx, u ->
                            DropdownMenuItem(
                                text = { Text("${u.name} (${u.symbol})") },
                                onClick = {
                                    toIndex = idx
                                    showToMenu = false
                                }
                            )
                        }
                    }
                }
                Text(
                    text = convertedText,
                    style = MaterialTheme.typography.headlineLarge,
                    color = scheme.primary,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        Spacer(Modifier.weight(1f))

        // Built-in numeric keypad for instant live conversion (no '=' needed)
        val padRows = listOf(
            listOf("7", "8", "9", "⌫"),
            listOf("4", "5", "6", "AC"),
            listOf("1", "2", "3", "−"),
            listOf("00", "0", ".", "+")
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            padRows.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    row.forEach { key ->
                        val isAction = key in listOf("⌫", "AC", "−", "+")
                        CalcKey(
                            label = key,
                            containerColor = if (isAction) scheme.surfaceContainerHighest else scheme.surfaceContainerLow,
                            contentColor = scheme.onSurface,
                            heightDp = 56,
                            fontSizeSp = 21,
                            isBackspace = key == "⌫",
                            modifier = Modifier.weight(1f),
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                when (key) {
                                    "AC" -> inputText = ""
                                    "⌫" -> if (inputText.isNotEmpty()) inputText = inputText.dropLast(1)
                                    "−" -> inputText = if (inputText.isEmpty()) "-" else "$inputText-"
                                    else -> inputText += key
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CalcKey(
    label: String,
    containerColor: Color,
    contentColor: Color,
    heightDp: Int,
    fontSizeSp: Int,
    modifier: Modifier = Modifier,
    isBackspace: Boolean = false,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .height(heightDp.dp)
            .clip(CircleShape)
            .background(containerColor)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (isBackspace) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.Backspace,
                contentDescription = "Backspace",
                tint = contentColor,
                modifier = Modifier.size(22.dp)
            )
        } else {
            Text(
                text = label,
                fontSize = fontSizeSp.sp,
                fontWeight = FontWeight.Medium,
                color = contentColor,
                maxLines = 1
            )
        }
    }
}
