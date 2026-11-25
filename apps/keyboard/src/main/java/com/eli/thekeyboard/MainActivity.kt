package com.eli.thekeyboard

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.eli.thekeyboard.ui.KeyboardIcons
import com.eli.thekeyboard.ui.theme.KeyboardTheme
import kotlin.math.roundToInt

open class MainActivity : ComponentActivity() {
    private lateinit var keyboardSettings: KeyboardSettings
    private val windowFocusTick = mutableIntStateOf(0)

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        keyboardSettings = KeyboardSettings(this)
        enableEdgeToEdge()
        setContent {
            val themeOption by keyboardSettings.themeOption.collectAsState()
            val dynamicColor by keyboardSettings.dynamicColor.collectAsState()
            val colorTheme by keyboardSettings.colorTheme.collectAsState()

            val systemDark = isSystemInDarkTheme()
            val isDark = when (themeOption) {
                KeyboardThemeOption.LIGHT -> false
                KeyboardThemeOption.DARK, KeyboardThemeOption.AMOLED_BLACK -> true
                KeyboardThemeOption.AUTO -> systemDark
            }
            val amoledBlack = themeOption == KeyboardThemeOption.AMOLED_BLACK
            val seedColor = Color(if (isDark) colorTheme.darkColor else colorTheme.lightColor)

            KeyboardTheme(
                darkTheme = isDark,
                amoledBlack = amoledBlack,
                dynamicColor = dynamicColor,
                seedColor = seedColor
            ) {
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    topBar = {
                        TopAppBar(
                            title = {
                                Column {
                                    Text("The Keyboard", fontWeight = FontWeight.Bold)
                                    Text(
                                        text = "English · 中文拼音 · 한국어 두벌식",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        )
                    }
                ) { innerPadding ->
                    MainSettingsScreen(
                        modifier = Modifier
                            .padding(innerPadding)
                            .imePadding(),
                        keyboardSettings = keyboardSettings,
                        focusTick = windowFocusTick.intValue,
                        isDark = isDark
                    )
                }
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            windowFocusTick.intValue++
        }
    }
}

private enum class SettingsTab(val title: String) {
    APPEARANCE("Look & Layout"),
    LANGUAGES("Languages & AI"),
    FEEDBACK("Feel & Gestures"),
    DICTIONARY("Words & Shortcuts")
}

private enum class PlaygroundFieldType(val label: String) {
    CHAT("Chat"),
    EMAIL("Email"),
    URL("URL"),
    NUMBER("Number"),
    PASSWORD("Password")
}

@Composable
private fun MainSettingsScreen(
    modifier: Modifier = Modifier,
    keyboardSettings: KeyboardSettings,
    focusTick: Int,
    isDark: Boolean
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var isEnabled by remember { mutableStateOf(isKeyboardEnabled(context)) }
    var isSelected by remember { mutableStateOf(isKeyboardSelected(context)) }

    LaunchedEffect(focusTick) {
        isEnabled = isKeyboardEnabled(context)
        isSelected = isKeyboardSelected(context)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isEnabled = isKeyboardEnabled(context)
                isSelected = isKeyboardSelected(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var selectedTab by remember { mutableStateOf(SettingsTab.APPEARANCE) }
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Setup / Status Banner
        SetupStatusBanner(
            isEnabled = isEnabled,
            isSelected = isSelected,
            onEnableClick = {
                context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
            },
            onSelectClick = {
                val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showInputMethodPicker()
            }
        )

        // 2. Live Multi-Mode Test Playground
        TestPlaygroundCard(keyboardSettings = keyboardSettings)

        // 3. Category Tabs
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SettingsTab.entries.forEach { tab ->
                FilterChip(
                    selected = selectedTab == tab,
                    onClick = { selectedTab = tab },
                    label = { Text(tab.title, fontWeight = FontWeight.SemiBold) }
                )
            }
        }

        // 4. Active Settings Tab Content
        when (selectedTab) {
            SettingsTab.APPEARANCE -> AppearanceAndLayoutTab(keyboardSettings, isDark)
            SettingsTab.LANGUAGES -> LanguagesAndSmartTypingTab(keyboardSettings)
            SettingsTab.FEEDBACK -> FeedbackAndGesturesTab(keyboardSettings)
            SettingsTab.DICTIONARY -> DictionaryAndShortcutsTab(keyboardSettings)
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun SetupStatusBanner(
    isEnabled: Boolean,
    isSelected: Boolean,
    onEnableClick: () -> Unit,
    onSelectClick: () -> Unit
) {
    if (!isEnabled || !isSelected) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
            shape = RoundedCornerShape(20.dp)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Finish Activating The Keyboard",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
                Text(
                    text = if (!isEnabled) {
                        "Step 1: Enable 'The Keyboard' in Android Input Settings, then select it as your default keyboard."
                    } else {
                        "Step 2: Tap below to switch your active input method to 'The Keyboard'."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!isEnabled) {
                        Button(
                            onClick = onEnableClick,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("1. Enable Keyboard")
                        }
                    }
                    Button(
                        onClick = onSelectClick,
                        enabled = isEnabled,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("2. Select Default")
                    }
                }
            }
        }
    } else {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = KeyboardIcons.CheckDone,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Active & ready! Tap the test box below to try it out.",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }
    }
}

@Composable
private fun TestPlaygroundCard(keyboardSettings: KeyboardSettings) {
    val activeLanguage by keyboardSettings.activeLanguage.collectAsState()
    var fieldType by remember { mutableStateOf(PlaygroundFieldType.CHAT) }
    var testText by remember { mutableStateOf("") }

    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Live Test Playground",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    LanguageMode.entries.forEach { lang ->
                        val selected = activeLanguage == lang
                        Surface(
                            onClick = { keyboardSettings.setActiveLanguage(lang) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            }
                        ) {
                            Text(
                                text = lang.shortBadge,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PlaygroundFieldType.entries.forEach { type ->
                    AssistChip(
                        onClick = { fieldType = type },
                        label = { Text(type.label, fontSize = 12.sp) },
                        colors = AssistChipDefaults.assistChipColors(
                            containerColor = if (fieldType == type) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                Color.Transparent
                            }
                        )
                    )
                }
            }

            OutlinedTextField(
                value = testText,
                onValueChange = { testText = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Test ${fieldType.label} Input (${activeLanguage.displayName})") },
                placeholder = {
                    Text(
                        when (activeLanguage) {
                            LanguageMode.EN_US -> "Try typing, gliding, or double-space..."
                            LanguageMode.ZH_CN -> "输入拼音如 nihao, zhongguoren, wsm..."
                            LanguageMode.KO_KR -> "한글 입력: 안녕하세요, 감사합니다, 값+아..."
                        }
                    )
                },
                trailingIcon = {
                    if (testText.isNotEmpty()) {
                        IconButton(onClick = { testText = "" }) {
                            Icon(
                                imageVector = KeyboardIcons.Close,
                                contentDescription = "Clear text",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                },
                visualTransformation = if (fieldType == PlaygroundFieldType.PASSWORD) {
                    PasswordVisualTransformation()
                } else {
                    VisualTransformation.None
                },
                keyboardOptions = when (fieldType) {
                    PlaygroundFieldType.CHAT -> KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        keyboardType = KeyboardType.Text
                    )
                    PlaygroundFieldType.EMAIL -> KeyboardOptions(keyboardType = KeyboardType.Email)
                    PlaygroundFieldType.URL -> KeyboardOptions(keyboardType = KeyboardType.Uri)
                    PlaygroundFieldType.NUMBER -> KeyboardOptions(keyboardType = KeyboardType.Decimal)
                    PlaygroundFieldType.PASSWORD -> KeyboardOptions(keyboardType = KeyboardType.Password)
                }
            )
        }
    }
}

@Composable
private fun AppearanceAndLayoutTab(
    keyboardSettings: KeyboardSettings,
    isDark: Boolean
) {
    val themeOption by keyboardSettings.themeOption.collectAsState()
    val dynamicColor by keyboardSettings.dynamicColor.collectAsState()
    val colorTheme by keyboardSettings.colorTheme.collectAsState()
    val keyShape by keyboardSettings.keyShape.collectAsState()
    val showBorders by keyboardSettings.showKeyBorders.collectAsState()
    val showShadows by keyboardSettings.showKeyShadows.collectAsState()
    val showNumberRow by keyboardSettings.showNumberRow.collectAsState()
    val showSecondaryHints by keyboardSettings.showSecondaryKeyHints.collectAsState()
    val oneHandedMode by keyboardSettings.oneHandedMode.collectAsState()
    val heightScale by keyboardSettings.keyboardHeightScale.collectAsState()
    val leftInsetDp by keyboardSettings.keyboardLeftInsetDp.collectAsState()
    val rightInsetDp by keyboardSettings.keyboardRightInsetDp.collectAsState()
    val fontSizeScale by keyboardSettings.keyFontSizeScale.collectAsState()
    val bottomPaddingDp by keyboardSettings.bottomPaddingDp.collectAsState()

    SettingsSectionCard(title = "Size & Position (Stretch & Squeeze)") {
        Text(
            text = "Drag the blue handles on the preview below (or tap Resize in the keyboard toolbar) to stretch or squeeze height, width, and bottom lift.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        InteractiveKeyboardResizePreview(
            heightScale = heightScale,
            leftInsetDp = leftInsetDp,
            rightInsetDp = rightInsetDp,
            bottomPaddingDp = bottomPaddingDp,
            fontSizeScale = fontSizeScale,
            keyShape = keyShape,
            showNumberRow = showNumberRow,
            onHeightScaleChange = { keyboardSettings.setKeyboardHeightScale(it) },
            onLeftInsetChange = { keyboardSettings.setKeyboardLeftInsetDp(it) },
            onRightInsetChange = { keyboardSettings.setKeyboardRightInsetDp(it) },
            onBottomPaddingChange = { keyboardSettings.setBottomPaddingDp(it) }
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "H ${(heightScale * 100).roundToInt()}% · L ${leftInsetDp}dp · R ${rightInsetDp}dp · B ${bottomPaddingDp}dp",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
            TextButton(onClick = { keyboardSettings.resetKeyboardSize() }) {
                Icon(KeyboardIcons.Reset, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Reset Size")
            }
        }

        Column {
            Text(
                text = "Key Font Size: ${(fontSizeScale * 100).roundToInt()}%",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Slider(
                value = fontSizeScale,
                onValueChange = { keyboardSettings.setKeyFontSizeScale(it) },
                valueRange = 0.80f..1.35f
            )
        }
    }

    SettingsSectionCard(title = "Theme & Colours") {
        Text("Theme Mode", style = MaterialTheme.typography.labelLarge)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            KeyboardThemeOption.entries.forEach { option ->
                FilterChip(
                    selected = themeOption == option,
                    onClick = { keyboardSettings.setTheme(option) },
                    label = { Text(option.displayName) }
                )
            }
        }

        SettingsSwitchRow(
            title = "Material You (Dynamic Wallpaper Colours)",
            subtitle = "Use Android 12+ system monet palette",
            checked = dynamicColor,
            onCheckedChange = { keyboardSettings.setDynamicColor(it) }
        )

        Text("Custom Accent Palette", style = MaterialTheme.typography.labelLarge)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            KeyboardColorTheme.entries.forEach { palette ->
                val swatchColor = Color(if (isDark) palette.darkColor else palette.lightColor)
                val selected = colorTheme == palette
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.clickable {
                        keyboardSettings.setDynamicColor(false)
                        keyboardSettings.setColorTheme(palette)
                    }
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(swatchColor)
                            .then(
                                if (selected) {
                                    Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                } else Modifier
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) {
                            Icon(
                                imageVector = KeyboardIcons.CheckDone,
                                contentDescription = null,
                                tint = Color.Black,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Text(palette.displayName, fontSize = 11.sp)
                }
            }
        }
    }

    SettingsSectionCard(title = "Key Shape & Layout") {
        Text("Keycap Geometry", style = MaterialTheme.typography.labelLarge)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            KeyShapeOption.entries.forEach { shape ->
                FilterChip(
                    selected = keyShape == shape,
                    onClick = { keyboardSettings.setKeyShape(shape) },
                    label = { Text(shape.displayName) }
                )
            }
        }

        SettingsSwitchRow(
            title = "Show Key Borders",
            subtitle = "Display distinct keycap containers",
            checked = showBorders,
            onCheckedChange = { keyboardSettings.setShowKeyBorders(it) }
        )

        SettingsSwitchRow(
            title = "Show Key Elevation Shadows",
            subtitle = "Subtle tactile depth under keycaps",
            checked = showShadows,
            onCheckedChange = { keyboardSettings.setShowKeyShadows(it) }
        )

        SettingsSwitchRow(
            title = "Dedicated Number Row",
            subtitle = "Keep digits 1–0 visible above the top letter row",
            checked = showNumberRow,
            onCheckedChange = { keyboardSettings.setShowNumberRow(it) }
        )

        SettingsSwitchRow(
            title = "Secondary Key Hints",
            subtitle = "Show top-right long-press symbols & Korean double-jamo hints",
            checked = showSecondaryHints,
            onCheckedChange = { keyboardSettings.setShowSecondaryKeyHints(it) }
        )

        Text("One-Handed Mode", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OneHandedMode.entries.forEach { mode ->
                FilterChip(
                    selected = oneHandedMode == mode,
                    onClick = { keyboardSettings.setOneHandedMode(mode) },
                    label = { Text(mode.displayName) }
                )
            }
        }

        Column {
            Text(
                text = "Keyboard Height: ${(heightScale * 100).roundToInt()}%",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Slider(
                value = heightScale,
                onValueChange = { keyboardSettings.setKeyboardHeightScale(it) },
                valueRange = 0.75f..1.40f
            )
        }

        Column {
            Text(
                text = "Bottom Navigation Offset: ${bottomPaddingDp}dp",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Slider(
                value = bottomPaddingDp.toFloat(),
                onValueChange = { keyboardSettings.setBottomPaddingDp(it.roundToInt()) },
                valueRange = 0f..96f
            )
        }
    }
}

@Composable
private fun InteractiveKeyboardResizePreview(
    heightScale: Float,
    leftInsetDp: Int,
    rightInsetDp: Int,
    bottomPaddingDp: Int,
    fontSizeScale: Float,
    keyShape: KeyShapeOption,
    showNumberRow: Boolean,
    onHeightScaleChange: (Float) -> Unit,
    onLeftInsetChange: (Int) -> Unit,
    onRightInsetChange: (Int) -> Unit,
    onBottomPaddingChange: (Int) -> Unit
) {
    val density = LocalDensity.current
    val curHeight by rememberUpdatedState(heightScale)
    val curLeft by rememberUpdatedState(leftInsetDp)
    val curRight by rememberUpdatedState(rightInsetDp)
    val curBottom by rememberUpdatedState(bottomPaddingDp)

    // Preview canvas representing the bottom portion of the phone screen
    val previewHeight = (128f * heightScale).coerceIn(98f, 185f).dp
    val previewLeftPad = (leftInsetDp * 0.75f).coerceIn(0f, 82f).dp
    val previewRightPad = (rightInsetDp * 0.75f).coerceIn(0f, 82f).dp
    val previewBottomPad = (bottomPaddingDp * 0.55f).coerceIn(0f, 52f).dp

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(250.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)),
        contentAlignment = Alignment.BottomCenter
    ) {
        // Simulated screen wallpaper / app area label at top
        Text(
            text = "App Screen Area",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 10.dp)
        )

        // Draggable Keyboard Frame
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = previewLeftPad,
                    end = previewRightPad,
                    bottom = previewBottomPad
                )
                .height(previewHeight)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp))
        ) {
            // Mini Keycap Grid inside Preview
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                val rows = buildList {
                    if (showNumberRow) add(listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"))
                    add(listOf("Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P"))
                    add(listOf("A", "S", "D", "F", "G", "H", "J", "K", "L"))
                    add(listOf("⇧", "Z", "X", "C", "V", "B", "N", "M", "⌫"))
                }
                val corner = (keyShape.cornerDp * 0.5f).coerceAtLeast(3f).dp
                rows.forEach { row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        row.forEach { label ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(corner))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    fontSize = (9f * fontSizeScale).coerceIn(7f, 13f).sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
                // Mini Bottom Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1.5f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(corner))
                            .background(MaterialTheme.colorScheme.secondaryContainer)
                    )
                    Box(
                        modifier = Modifier
                            .weight(4.5f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(corner))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    )
                    Box(
                        modifier = Modifier
                            .weight(1.5f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(corner))
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
            }

            // TOP Drag Handle (Height Stretch / Squeeze)
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .size(width = 76.dp, height = 24.dp)
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            val deltaScale = -dragAmount.y / with(density) { 140.dp.toPx() }
                            onHeightScaleChange((curHeight + deltaScale).coerceIn(0.75f, 1.40f))
                        }
                    },
                contentAlignment = Alignment.TopCenter
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(width = 44.dp, height = 6.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                )
            }

            // BOTTOM Drag Handle (Lift / Lower)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .size(width = 76.dp, height = 24.dp)
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            val deltaDp = (-dragAmount.y / (density.density * 0.55f)).roundToInt()
                            if (deltaDp != 0) {
                                onBottomPaddingChange((curBottom + deltaDp).coerceIn(0, 96))
                            }
                        }
                    },
                contentAlignment = Alignment.BottomCenter
            ) {
                Box(
                    modifier = Modifier
                        .padding(bottom = 2.dp)
                        .size(width = 44.dp, height = 6.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                )
            }

            // LEFT Drag Handle (Squeeze / Stretch Left Edge)
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .size(width = 24.dp, height = 64.dp)
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            val deltaDp = (dragAmount.x / (density.density * 0.75f)).roundToInt()
                            if (deltaDp != 0) {
                                onLeftInsetChange((curLeft + deltaDp).coerceIn(0, 110))
                            }
                        }
                    },
                contentAlignment = Alignment.CenterStart
            ) {
                Box(
                    modifier = Modifier
                        .padding(start = 2.dp)
                        .size(width = 6.dp, height = 38.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                )
            }

            // RIGHT Drag Handle (Squeeze / Stretch Right Edge)
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .size(width = 24.dp, height = 64.dp)
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            val deltaDp = (-dragAmount.x / (density.density * 0.75f)).roundToInt()
                            if (deltaDp != 0) {
                                onRightInsetChange((curRight + deltaDp).coerceIn(0, 110))
                            }
                        }
                    },
                contentAlignment = Alignment.CenterEnd
            ) {
                Box(
                    modifier = Modifier
                        .padding(end = 2.dp)
                        .size(width = 6.dp, height = 38.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                )
            }
        }
    }
}

@Composable
private fun LanguagesAndSmartTypingTab(keyboardSettings: KeyboardSettings) {
    val activeLang by keyboardSettings.activeLanguage.collectAsState()
    val enabledLangs by keyboardSettings.enabledLanguages.collectAsState()
    val autoCap by keyboardSettings.autoCapitalize.collectAsState()
    val autoCorrect by keyboardSettings.autoCorrect.collectAsState()
    val showSuggestions by keyboardSettings.showSuggestions.collectAsState()
    val undoAutocorrect by keyboardSettings.undoAutocorrectOnBackspace.collectAsState()
    val doubleSpace by keyboardSettings.doubleSpacePeriod.collectAsState()
    val autoSpacePunct by keyboardSettings.autoSpaceAfterPunctuation.collectAsState()
    val glideTyping by keyboardSettings.glideTyping.collectAsState()
    val showGlideTrail by keyboardSettings.showGlideTrail.collectAsState()
    val fuzzyPinyin by keyboardSettings.fuzzyPinyin.collectAsState()
    val chineseFullPunct by keyboardSettings.chineseFullWidthPunctuation.collectAsState()
    val koreanDoubleTap by keyboardSettings.koreanDoubleTapTwin.collectAsState()

    SettingsSectionCard(title = "Enabled Input Languages (English + 中文 + 한국어)") {
        LanguageMode.entries.forEach { lang ->
            val enabled = lang in enabledLangs
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(lang.displayName, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = if (activeLang == lang) "Currently active" else "Tap badge to activate",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = { keyboardSettings.setActiveLanguage(lang) },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Text(if (activeLang == lang) "Active (${lang.shortBadge})" else "Use ${lang.shortBadge}")
                    }
                    Switch(
                        checked = enabled,
                        onCheckedChange = { keyboardSettings.toggleLanguageEnabled(lang, it) }
                    )
                }
            }
        }
    }

    SettingsSectionCard(title = "Smart Typing & Glide-to-Type") {
        SettingsSwitchRow(
            title = "Show Suggestion & Prediction Strip",
            subtitle = "Real-time completions, next-word bigrams & Pinyin candidates",
            checked = showSuggestions,
            onCheckedChange = { keyboardSettings.setShowSuggestions(it) }
        )

        SettingsSwitchRow(
            title = "Auto-Correction",
            subtitle = "Fix QWERTY proximity typos and contractions (don't, I'm) on Space",
            checked = autoCorrect,
            onCheckedChange = { keyboardSettings.setAutoCorrect(it) }
        )

        SettingsSwitchRow(
            title = "Undo Autocorrect on Backspace",
            subtitle = "Pressing Backspace right after an autocorrect restores your exact typed word",
            checked = undoAutocorrect,
            onCheckedChange = { keyboardSettings.setUndoAutocorrectOnBackspace(it) }
        )

        SettingsSwitchRow(
            title = "Glide / Swipe-to-Type",
            subtitle = "Slide across keys to form words smoothly",
            checked = glideTyping,
            onCheckedChange = { keyboardSettings.setGlideTyping(it) }
        )

        SettingsSwitchRow(
            title = "Show Glide Gesture Ribbon",
            subtitle = "Draw a smooth color trail while swipe-typing",
            checked = showGlideTrail,
            onCheckedChange = { keyboardSettings.setShowGlideTrail(it) }
        )

        SettingsSwitchRow(
            title = "Auto-Capitalization",
            subtitle = "Capitalize the start of sentences automatically",
            checked = autoCap,
            onCheckedChange = { keyboardSettings.setAutoCapitalize(it) }
        )

        SettingsSwitchRow(
            title = "Double-Space for Period",
            subtitle = "Double-tap spacebar after a word to insert '. ' (or '。' in Chinese)",
            checked = doubleSpace,
            onCheckedChange = { keyboardSettings.setDoubleSpacePeriod(it) }
        )

        SettingsSwitchRow(
            title = "Auto-Space After Punctuation",
            subtitle = "Insert a space after commas/exclamations in normal text fields",
            checked = autoSpacePunct,
            onCheckedChange = { keyboardSettings.setAutoSpaceAfterPunctuation(it) }
        )
    }

    SettingsSectionCard(title = "中文 (Pinyin) & 한국어 (Hangul) Options") {
        SettingsSwitchRow(
            title = "Fuzzy Pinyin (模糊音)",
            subtitle = "Match z=zh, c=ch, s=sh, an=ang, en=eng, in=ing, n=l",
            checked = fuzzyPinyin,
            onCheckedChange = { keyboardSettings.setFuzzyPinyin(it) }
        )

        SettingsSwitchRow(
            title = "Chinese Full-Width Punctuation",
            subtitle = "Use ，。？！；：“”（） automatically in 中文 mode",
            checked = chineseFullPunct,
            onCheckedChange = { keyboardSettings.setChineseFullWidthPunctuation(it) }
        )

        SettingsSwitchRow(
            title = "Korean Double-Tap Twin Consonants (쌍자음)",
            subtitle = "Rapidly tapping ㄱ/ㄷ/ㅂ/ㅅ/ㅈ twice forms ㄲ/ㄸ/ㅃ/ㅆ/ㅉ (in addition to Shift & long-press)",
            checked = koreanDoubleTap,
            onCheckedChange = { keyboardSettings.setKoreanDoubleTapTwin(it) }
        )
    }
}

@Composable
private fun FeedbackAndGesturesTab(keyboardSettings: KeyboardSettings) {
    val vibrationMs by keyboardSettings.vibrationMs.collectAsState()
    val keySounds by keyboardSettings.keypressSounds.collectAsState()
    val keyPopups by keyboardSettings.keyPopups.collectAsState()
    val longPressMs by keyboardSettings.longPressMs.collectAsState()
    val spacebarCursor by keyboardSettings.spacebarCursorControl.collectAsState()
    val swipeDelete by keyboardSettings.swipeToDelete.collectAsState()

    SettingsSectionCard(title = "Tactile & Visual Feedback") {
        Column {
            Text(
                text = if (vibrationMs == 0) "Haptic Vibration: Off" else "Haptic Vibration (on key-down): ${vibrationMs}ms",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Slider(
                value = vibrationMs.toFloat(),
                onValueChange = { keyboardSettings.setVibration(it.roundToInt()) },
                valueRange = 0f..80f
            )
        }

        SettingsSwitchRow(
            title = "Keypress Click Sounds",
            subtitle = "Play system click sound on pointer-down when ringer is on",
            checked = keySounds,
            onCheckedChange = { keyboardSettings.setKeypressSounds(it) }
        )

        SettingsSwitchRow(
            title = "Floating Key Preview Popups",
            subtitle = "Show unclipped key bubble & slide-to-select long-press character tray",
            checked = keyPopups,
            onCheckedChange = { keyboardSettings.setKeyPopups(it) }
        )

        Column {
            Text(
                text = "Long-Press Alternate Tray Delay: ${longPressMs}ms",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Slider(
                value = longPressMs.toFloat(),
                onValueChange = { keyboardSettings.setLongPressMs(it.roundToInt()) },
                valueRange = 150f..600f
            )
        }
    }

    SettingsSectionCard(title = "Smart Gestures") {
        SettingsSwitchRow(
            title = "Immediate Spacebar Cursor Trackpad",
            subtitle = "Slide left/right on the spacebar to scrub the cursor smoothly",
            checked = spacebarCursor,
            onCheckedChange = { keyboardSettings.setSpacebarCursorControl(it) }
        )

        SettingsSwitchRow(
            title = "Swipe Left on Backspace to Delete Words",
            subtitle = "Slide left from Backspace to rapidly scrub whole words",
            checked = swipeDelete,
            onCheckedChange = { keyboardSettings.setSwipeToDelete(it) }
        )
    }
}

@Composable
private fun DictionaryAndShortcutsTab(keyboardSettings: KeyboardSettings) {
    val personalDict by keyboardSettings.personalDictionary.collectAsState()
    val learnedWords by keyboardSettings.learnedWords.collectAsState()
    val blockedWords by keyboardSettings.blockedSuggestions.collectAsState()
    val shortcuts by keyboardSettings.textShortcuts.collectAsState()

    var newWord by remember { mutableStateOf("") }
    var shortcutTrigger by remember { mutableStateOf("") }
    var shortcutExpansion by remember { mutableStateOf("") }

    SettingsSectionCard(title = "Learned Words (${learnedWords.size})") {
        Text(
            text = "Tap any learned word to remove it, or long-press any suggestion directly on the keyboard to forget it.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (learnedWords.isEmpty()) {
            Text(
                text = "No learned words recorded yet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
            )
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                learnedWords.sorted().forEach { word ->
                    InputChip(
                        selected = false,
                        onClick = { keyboardSettings.removeLearnedWord(word) },
                        label = { Text(word) },
                        trailingIcon = {
                            Icon(
                                imageVector = KeyboardIcons.Close,
                                contentDescription = "Remove learned word $word",
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    )
                }
            }
            TextButton(
                onClick = { keyboardSettings.clearAllLearnedWords() },
                modifier = Modifier.align(Alignment.End)
            ) {
                Icon(KeyboardIcons.TrashDelete, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Clear All Learned Words")
            }
        }
    }

    if (blockedWords.isNotEmpty()) {
        SettingsSectionCard(title = "Removed / Hidden Suggestions (${blockedWords.size})") {
            Text(
                text = "These words will never appear in predictions. Tap a word to restore it.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                blockedWords.sorted().forEach { word ->
                    InputChip(
                        selected = false,
                        onClick = { keyboardSettings.unblockSuggestion(word) },
                        label = { Text(word) },
                        trailingIcon = {
                            Icon(
                                imageVector = KeyboardIcons.Reset,
                                contentDescription = "Restore $word",
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    )
                }
            }
            TextButton(
                onClick = { keyboardSettings.clearBlockedSuggestions() },
                modifier = Modifier.align(Alignment.End)
            ) {
                Text("Restore All Hidden Suggestions")
            }
        }
    }

    SettingsSectionCard(title = "Text Expansion Shortcuts (${shortcuts.size})") {
        Text(
            text = "Type a short trigger and press Space to automatically expand it.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = shortcutTrigger,
                onValueChange = { shortcutTrigger = it },
                label = { Text("Trigger (e.g. omw)") },
                singleLine = true,
                modifier = Modifier.weight(0.9f)
            )
            OutlinedTextField(
                value = shortcutExpansion,
                onValueChange = { shortcutExpansion = it },
                label = { Text("Expansion (e.g. On my way!)") },
                singleLine = true,
                modifier = Modifier.weight(1.4f)
            )
        }
        Button(
            onClick = {
                keyboardSettings.setShortcut(shortcutTrigger, shortcutExpansion)
                shortcutTrigger = ""
                shortcutExpansion = ""
            },
            enabled = shortcutTrigger.isNotBlank() && shortcutExpansion.isNotBlank(),
            modifier = Modifier.align(Alignment.End)
        ) {
            Text("Save Shortcut")
        }

        shortcuts.entries.forEach { (trigger, expansion) ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "$trigger  →  $expansion",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { keyboardSettings.removeShortcut(trigger) },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = KeyboardIcons.TrashDelete,
                            contentDescription = "Remove shortcut",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }

    SettingsSectionCard(title = "Personal Dictionary (${personalDict.size})") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = newWord,
                onValueChange = { newWord = it },
                label = { Text("Add custom name or word") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = {
                    keyboardSettings.addWordToDictionary(newWord)
                    newWord = ""
                },
                enabled = newWord.isNotBlank()
            ) {
                Text("Add")
            }
        }

        if (personalDict.isEmpty()) {
            Text(
                text = "No custom words saved yet. You can also long-press any suggestion on the keyboard to save it.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                personalDict.sorted().forEach { word ->
                    InputChip(
                        selected = false,
                        onClick = { keyboardSettings.removeWordFromDictionary(word) },
                        label = { Text(word) },
                        trailingIcon = {
                            Icon(
                                imageVector = KeyboardIcons.Close,
                                contentDescription = "Remove $word",
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            content()
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

fun isKeyboardEnabled(context: Context): Boolean {
    val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
    return imm.enabledInputMethodList.any { it.packageName == context.packageName }
}

fun isKeyboardSelected(context: Context): Boolean {
    val currentIme = Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
    return currentIme?.startsWith(context.packageName) == true
}
