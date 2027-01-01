package com.eli.thekeyboard

import com.yilai.stuff.core.StuffRadii
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.media.AudioManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.RecognizerIntent
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.CorrectionInfo
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputMethodManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.eli.thekeyboard.ime.TextOperator
import com.eli.thekeyboard.language.en.EnglishEngine
import com.eli.thekeyboard.language.ko.HangulEngine
import com.eli.thekeyboard.language.zh.PinyinEngine
import com.eli.thekeyboard.layout.ImeActionType
import com.eli.thekeyboard.layout.InputVariationMode
import com.eli.thekeyboard.layout.KeyLayer
import com.eli.thekeyboard.layout.KeySpec
import com.eli.thekeyboard.layout.KeyboardLayoutData
import com.eli.thekeyboard.ui.KeyboardIcons
import com.eli.thekeyboard.ui.theme.KeyboardTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

enum class KeyboardMode {
    TEXT,
    EMOJI,
    CLIPBOARD,
    TEXT_EDIT,
    PINYIN_EXPANDED
}

data class ActiveKeyPopup(
    val keySpec: KeySpec,
    val anchorRect: Rect,
    val showAlternates: Boolean = false,
    val selectedAltIndex: Int = -1
)

data class LastAutocorrectRecord(
    val originalTyped: String,
    val committedCorrection: String,
    val trailingText: String
)

class IMEService : InputMethodService(), LifecycleOwner, ViewModelStoreOwner, SavedStateRegistryOwner {

    private lateinit var keyboardSettings: KeyboardSettings
    private lateinit var vibrator: Vibrator
    private lateinit var audioManager: AudioManager
    private lateinit var clipboardManager: ClipboardManager
    private var bgExecutor: ExecutorService? = null

    private val englishEngine = EnglishEngine()
    private val pinyinEngine = PinyinEngine()
    private val hangulEngine = HangulEngine()

    // Composing & suggestion states
    private var composingWord by mutableStateOf("")
    private var pinyinPreEdit by mutableStateOf("")
    private val suggestions = mutableStateListOf<String>()
    private val pinyinCandidates = mutableStateListOf<PinyinEngine.Candidate>()
    private var autoCommitTarget by mutableStateOf<String?>(null)
    private var previousCommittedWord by mutableStateOf("")

    // Undo states for Backspace
    private var lastAutocorrect by mutableStateOf<LastAutocorrectRecord?>(null)
    private var lastSwipedWord by mutableStateOf<String?>(null)
    private var lastDoubleSpacePeriod by mutableStateOf(false)

    // Shift & EditorInfo states
    private var shiftState by mutableStateOf(0) // 0: lower, 1: one-shot upper, 2: caps lock
    private var autoShift by mutableStateOf(false)
    private var lastShiftTapTime: Long = 0L
    private var lastSpaceTime: Long = 0L

    // Local cursor tracking for rock-solid spacebar scrubbing (avoids stale Binder getExtractedText IPC)
    private var trackedCursorPos: Int? = null
    private var trackedTextLength: Int = 0
    private var lastKnownSelEnd: Int = -1

    // Inline confirmation bar when user long-presses a suggestion to remove/save it
    private var pendingSuggestionActionWord by mutableStateOf<String?>(null)

    private var editorInspection by mutableStateOf(TextOperator.inspectEditorInfo(null))
    private var currentMode by mutableStateOf(KeyboardMode.TEXT)
    private var keyLayer by mutableStateOf(KeyLayer.ALPHA)
    private var quickPasteChipText by mutableStateOf<String?>(null)
    private var chineseAsciiSubMode by mutableStateOf(false) // Quick 英/中 toggle inside ZH_CN mode
    private var chineseLeftQuoteOpen = true

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val store = ViewModelStore()
    private val savedStateRegistryController = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val viewModelStore: ViewModelStore get() = store
    override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry

    private val clipChangedListener = ClipboardManager.OnPrimaryClipChangedListener {
        capturePrimaryClip()
    }

    override fun onCreate() {
        super.onCreate()
        savedStateRegistryController.performRestore(null)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        keyboardSettings = KeyboardSettings(this)

        val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
        vibrator = vm.defaultVibrator
        audioManager = getSystemService(AUDIO_SERVICE) as AudioManager
        clipboardManager = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        runCatching { clipboardManager.addPrimaryClipChangedListener(clipChangedListener) }

        bgExecutor = Executors.newSingleThreadExecutor().also { executor ->
            executor.execute {
                englishEngine.loadValidWords(assets)
            }
        }
    }

    override fun onDestroy() {
        bgExecutor?.shutdownNow()
        bgExecutor = null
        runCatching { clipboardManager.removePrimaryClipChangedListener(clipChangedListener) }
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        store.clear()
        super.onDestroy()
    }

    override fun onEvaluateFullscreenMode(): Boolean {
        // Never force opaque fullscreen extract mode; keep underlying app visible
        return false
    }

    override fun onComputeInsets(outInsets: Insets?) {
        super.onComputeInsets(outInsets)
        if (outInsets == null) return
        // Ensure full touchable frame and accurate visible content height
        outInsets.contentTopInsets = outInsets.visibleTopInsets
        outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_CONTENT
    }

    private fun capturePrimaryClip() {
        if (editorInspection.isIncognito) return
        val clip = runCatching { clipboardManager.primaryClip }.getOrNull() ?: return
        if (clip.itemCount <= 0) return
        val desc = clip.description
        val isSensitive = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            desc?.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false) == true
        } else {
            desc?.extras?.getBoolean("android.content.extra.IS_SENSITIVE", false) == true
        }
        // Respect Android 13+ sensitive clipboard flag (never store passwords in plain text)
        if (isSensitive) return

        val text = clip.getItemAt(0).text?.toString()?.trim()
        if (!text.isNullOrEmpty()) {
            keyboardSettings.addClipItem(text)
            quickPasteChipText = text.take(36)
        }
    }

    override fun onCreateInputView(): View {
        window?.window?.decorView?.let { decorView ->
            decorView.setViewTreeLifecycleOwner(this)
            decorView.setViewTreeViewModelStoreOwner(this)
            decorView.setViewTreeSavedStateRegistryOwner(this)
        }

        val composeView = ComposeView(this)
        composeView.setViewTreeLifecycleOwner(this)
        composeView.setViewTreeViewModelStoreOwner(this)
        composeView.setViewTreeSavedStateRegistryOwner(this)

        composeView.setContent {
            val themeOption by keyboardSettings.themeOption.collectAsState()
            val dynamicColor by keyboardSettings.dynamicColor.collectAsState()
            val colorTheme by keyboardSettings.colorTheme.collectAsState()
            val keyShape by keyboardSettings.keyShape.collectAsState()
            val showBorders by keyboardSettings.showKeyBorders.collectAsState()
            val showShadows by keyboardSettings.showKeyShadows.collectAsState()
            val heightScale by keyboardSettings.keyboardHeightScale.collectAsState()
            val leftInsetDp by keyboardSettings.keyboardLeftInsetDp.collectAsState()
            val rightInsetDp by keyboardSettings.keyboardRightInsetDp.collectAsState()
            val fontSizeScale by keyboardSettings.keyFontSizeScale.collectAsState()
            val bottomPaddingDp by keyboardSettings.bottomPaddingDp.collectAsState()
            val oneHandedMode by keyboardSettings.oneHandedMode.collectAsState()
            var isResizing by remember { mutableStateOf(false) }

            LaunchedEffect(quickPasteChipText) {
                if (quickPasteChipText != null) {
                    delay(45_000L)
                    quickPasteChipText = null
                }
            }

            val activeLanguage by keyboardSettings.activeLanguage.collectAsState()
            val showNumberRow by keyboardSettings.showNumberRow.collectAsState()
            val showSecondaryHints by keyboardSettings.showSecondaryKeyHints.collectAsState()

            val showSuggestions by keyboardSettings.showSuggestions.collectAsState()
            val glideTyping by keyboardSettings.glideTyping.collectAsState()
            val showGlideTrail by keyboardSettings.showGlideTrail.collectAsState()

            val vibrationMs by keyboardSettings.vibrationMs.collectAsState()
            val showPopups by keyboardSettings.keyPopups.collectAsState()
            val longPressMs by keyboardSettings.longPressMs.collectAsState()
            val swipeToDelete by keyboardSettings.swipeToDelete.collectAsState()
            val spacebarCursorControl by keyboardSettings.spacebarCursorControl.collectAsState()

            val recentEmojis by keyboardSettings.recentEmojis.collectAsState()
            val clipboardItems by keyboardSettings.clipboardHistory.collectAsState()
            val pinnedClips by keyboardSettings.pinnedClips.collectAsState()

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
                val config = LocalConfiguration.current
                val isLandscape = config.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
                val baseKeyHeight = (if (isLandscape) 40f else 48f) * heightScale
                val effectiveNumberRow = showNumberRow && keyLayer == KeyLayer.ALPHA
                val rowsCount = if (effectiveNumberRow) 5 else 4
                val topBarHeight = 46.dp
                val gridHeight = (rowsCount * (baseKeyHeight + 5f) + 8f).dp
                val totalHeight = topBarHeight + gridHeight + bottomPaddingDp.dp

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .height(totalHeight),
                    color = MaterialTheme.colorScheme.surfaceContainerLow
                ) {
                    OneHandedWrapper(
                        mode = if (isLandscape) OneHandedMode.OFF else oneHandedMode,
                        onSwitchSide = {
                            val next = if (oneHandedMode == OneHandedMode.LEFT) OneHandedMode.RIGHT else OneHandedMode.LEFT
                            keyboardSettings.setOneHandedMode(next)
                        },
                        onExpandFull = {
                            keyboardSettings.setOneHandedMode(OneHandedMode.OFF)
                        }
                    ) {
                        val effectiveStartInset = if (isLandscape || oneHandedMode != OneHandedMode.OFF) 0 else leftInsetDp
                        val effectiveEndInset = if (isLandscape || oneHandedMode != OneHandedMode.OFF) 0 else rightInsetDp
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(
                                    start = effectiveStartInset.dp,
                                    end = effectiveEndInset.dp,
                                    bottom = bottomPaddingDp.dp
                                )
                        ) {
                            when (currentMode) {
                                KeyboardMode.TEXT -> {
                                    KeyboardMainPanel(
                                        activeLanguage = activeLanguage,
                                        chineseAsciiSubMode = chineseAsciiSubMode,
                                        keyLayer = keyLayer,
                                        editorInspection = editorInspection,
                                        shiftState = effectiveShift(),
                                        keyShape = keyShape,
                                        showBorders = showBorders,
                                        showShadows = showShadows,
                                        showPopups = showPopups,
                                        showNumberRow = showNumberRow,
                                        showSecondaryHints = showSecondaryHints,
                                        showSuggestions = showSuggestions && !editorInspection.isPasswordOrNoSuggestions,
                                        glideTypingEnabled = glideTyping &&
                                            keyLayer == KeyLayer.ALPHA &&
                                            (activeLanguage == LanguageMode.EN_US || chineseAsciiSubMode) &&
                                            !editorInspection.isPasswordOrNoSuggestions,
                                        showGlideTrail = showGlideTrail,
                                        swipeToDelete = swipeToDelete,
                                        spacebarCursorControl = spacebarCursorControl,
                                        longPressMs = longPressMs,
                                        keyHeightDp = baseKeyHeight.dp,
                                        fontSizeScale = fontSizeScale,
                                        composingWord = composingWord,
                                        pinyinPreEdit = pinyinPreEdit,
                                        suggestions = suggestions,
                                        pinyinCandidates = pinyinCandidates,
                                        autoCommitTarget = autoCommitTarget,
                                        quickPasteChipText = quickPasteChipText,
                                        hasClipboardBadge = clipboardItems.isNotEmpty(),
                                        onPressFeedback = {
                                            vibrate(vibrationMs)
                                            playKeyClickSound()
                                        },
                                        onSubtleTick = {
                                            vibrate((vibrationMs / 3).coerceAtLeast(4))
                                        },
                                        onModeChange = { currentMode = it },
                                        onLayerChange = { keyLayer = it },
                                        onLanguageCycle = {
                                            commitActiveComposing()
                                            chineseAsciiSubMode = false
                                            keyboardSettings.cycleNextLanguage()
                                            refreshPredictions()
                                        },
                                        onLanguageLongPress = {
                                            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                                            imm.showInputMethodPicker()
                                        },
                                        onToggleChineseAscii = {
                                            commitActiveComposing()
                                            chineseAsciiSubMode = !chineseAsciiSubMode
                                            refreshPredictions()
                                        },
                                        onToggleOneHanded = {
                                            val next = if (oneHandedMode == OneHandedMode.OFF) OneHandedMode.RIGHT else OneHandedMode.OFF
                                            keyboardSettings.setOneHandedMode(next)
                                        },
                                        onStartResize = {
                                            keyboardSettings.setOneHandedMode(OneHandedMode.OFF)
                                            isResizing = true
                                        },
                                        onOpenSettings = { openSettingsActivity() },
                                        onVoiceInput = { triggerVoiceInput() },
                                        onShiftTap = { handleShiftTap() },
                                        onShiftLongPress = {
                                            autoShift = false
                                            shiftState = if (shiftState == 2) 0 else 2
                                        },
                                        onCharacterInput = { text -> handleCharacterInput(text) },
                                        onGlidePointsUpdate = { pts, centers ->
                                            val matches = englishEngine.decodeGlidePath(
                                                rawPoints = pts,
                                                keyCenters = centers,
                                                shiftState = effectiveShift(),
                                                personalDictionary = keyboardSettings.personalDictionary.value,
                                                blockedSuggestions = keyboardSettings.blockedSuggestions.value
                                            )
                                            if (matches.isNotEmpty()) {
                                                suggestions.clear()
                                                suggestions.addAll(matches)
                                            }
                                        },
                                        onGlideFinish = { pts, centers ->
                                            handleGlideCommit(pts, centers)
                                        },
                                        onBackspaceTap = { handleBackspaceTap() },
                                        onDeleteWord = { handleDeleteWord() },
                                        onSpaceTap = { handleSpaceTap() },
                                        onCursorTrackStart = { beginSpacebarCursorTrack() },
                                        onCursorMove = { delta -> stepSpacebarCursor(delta) },
                                        onCursorTrackEnd = { endSpacebarCursorTrack() },
                                        onEnterTap = { handleEnterAction() },
                                        pendingSuggestionActionWord = pendingSuggestionActionWord,
                                        onSuggestionClick = { idx, text -> handleSuggestionClick(idx, text) },
                                        onSuggestionLongClick = { text ->
                                            pendingSuggestionActionWord = text
                                            vibrate(25)
                                        },
                                        onForgetSuggestion = { word ->
                                            forgetAndBlockWord(word)
                                            pendingSuggestionActionWord = null
                                            vibrate(20)
                                        },
                                        onSaveSuggestionToDict = { word ->
                                            keyboardSettings.unblockSuggestion(word)
                                            keyboardSettings.addWordToDictionary(word)
                                            pendingSuggestionActionWord = null
                                            vibrate(25)
                                        },
                                        onDismissSuggestionAction = {
                                            pendingSuggestionActionWord = null
                                        },
                                        onPinyinCandidateClick = { cand -> handlePinyinCandidateClick(cand) },
                                        onQuickPasteClick = { clipText ->
                                            commitActiveComposing()
                                            currentInputConnection?.commitText(clipText, 1)
                                            quickPasteChipText = null
                                        },
                                        onDismissQuickPaste = {
                                            quickPasteChipText = null
                                        }
                                    )
                                }

                                KeyboardMode.PINYIN_EXPANDED -> {
                                    ExpandedPinyinCandidatePanel(
                                        preEdit = pinyinPreEdit,
                                        candidates = pinyinCandidates,
                                        onCandidateClick = { cand ->
                                            handlePinyinCandidateClick(cand)
                                            if (!pinyinEngine.isComposing) {
                                                currentMode = KeyboardMode.TEXT
                                            }
                                        },
                                        onBackspace = {
                                            vibrate(vibrationMs)
                                            handleBackspaceTap()
                                            if (!pinyinEngine.isComposing) {
                                                currentMode = KeyboardMode.TEXT
                                            }
                                        },
                                        onCollapse = { currentMode = KeyboardMode.TEXT }
                                    )
                                }

                                KeyboardMode.EMOJI -> {
                                    EmojiPickerPanel(
                                        recentEmojis = recentEmojis,
                                        onEmojiCommit = { emoji ->
                                            vibrate(vibrationMs)
                                            playKeyClickSound()
                                            commitActiveComposing()
                                            currentInputConnection?.commitText(emoji, 1)
                                            keyboardSettings.recordRecentEmoji(emoji)
                                        },
                                        onBackspace = {
                                            vibrate(vibrationMs)
                                            handleBackspaceTap()
                                        },
                                        onBackToKeyboard = { currentMode = KeyboardMode.TEXT }
                                    )
                                }

                                KeyboardMode.CLIPBOARD -> {
                                    ClipboardPanel(
                                        history = clipboardItems,
                                        pinned = pinnedClips,
                                        onPasteClip = { text ->
                                            vibrate(vibrationMs)
                                            commitActiveComposing()
                                            currentInputConnection?.commitText(text, 1)
                                        },
                                        onTogglePin = { keyboardSettings.togglePinClip(it) },
                                        onDeleteClip = { keyboardSettings.removeClipItem(it) },
                                        onClearUnpinned = { keyboardSettings.clearUnpinnedClips() },
                                        onBackToKeyboard = { currentMode = KeyboardMode.TEXT }
                                    )
                                }

                                KeyboardMode.TEXT_EDIT -> {
                                    TextEditingDPadPanel(
                                        onMoveLeft = { selectMode ->
                                            vibrate(vibrationMs)
                                            moveCursorOrSelection(-1, 0, selectMode)
                                        },
                                        onMoveRight = { selectMode ->
                                            vibrate(vibrationMs)
                                            moveCursorOrSelection(1, 0, selectMode)
                                        },
                                        onMoveUp = {
                                            vibrate(vibrationMs)
                                            sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_UP)
                                        },
                                        onMoveDown = {
                                            vibrate(vibrationMs)
                                            sendDownUpKeyEvents(KeyEvent.KEYCODE_DPAD_DOWN)
                                        },
                                        onJumpStart = {
                                            vibrate(vibrationMs)
                                            sendDownUpKeyEvents(KeyEvent.KEYCODE_MOVE_HOME)
                                        },
                                        onJumpEnd = {
                                            vibrate(vibrationMs)
                                            sendDownUpKeyEvents(KeyEvent.KEYCODE_MOVE_END)
                                        },
                                        onSelectAll = {
                                            vibrate(vibrationMs)
                                            currentInputConnection?.performContextMenuAction(android.R.id.selectAll)
                                        },
                                        onCopy = {
                                            vibrate(vibrationMs)
                                            currentInputConnection?.performContextMenuAction(android.R.id.copy)
                                            capturePrimaryClip()
                                        },
                                        onCut = {
                                            vibrate(vibrationMs)
                                            currentInputConnection?.performContextMenuAction(android.R.id.cut)
                                            capturePrimaryClip()
                                        },
                                        onPaste = {
                                            vibrate(vibrationMs)
                                            currentInputConnection?.performContextMenuAction(android.R.id.paste)
                                        },
                                        onBackspace = {
                                            vibrate(vibrationMs)
                                            handleBackspaceTap()
                                        },
                                        onBackToKeyboard = { currentMode = KeyboardMode.TEXT }
                                    )
                                }
                            }

                            if (isResizing) {
                                LiveResizeOverlay(
                                    heightScale = heightScale,
                                    leftInsetDp = leftInsetDp,
                                    rightInsetDp = rightInsetDp,
                                    bottomPaddingDp = bottomPaddingDp,
                                    onHeightScaleChange = { keyboardSettings.setKeyboardHeightScale(it) },
                                    onLeftInsetChange = { keyboardSettings.setKeyboardLeftInsetDp(it) },
                                    onRightInsetChange = { keyboardSettings.setKeyboardRightInsetDp(it) },
                                    onBottomPaddingChange = { keyboardSettings.setBottomPaddingDp(it) },
                                    onReset = { keyboardSettings.resetKeyboardSize() },
                                    onDone = { isResizing = false }
                                )
                            }
                        }
                    }
                }
            }
        }
        return composeView
    }

    private fun effectiveLanguage(): LanguageMode {
        val active = keyboardSettings.activeLanguage.value
        return if (active == LanguageMode.ZH_CN && chineseAsciiSubMode) LanguageMode.EN_US else active
    }

    private fun vibrate(ms: Int) {
        if (ms <= 0 || !vibrator.hasVibrator()) return
        runCatching {
            val amplitude = (ms * 2 + 55).coerceIn(45, 255)
            vibrator.vibrate(VibrationEffect.createOneShot(ms.toLong().coerceAtMost(60L), amplitude))
        }
    }

    private fun playKeyClickSound() {
        if (!keyboardSettings.keypressSounds.value) return
        if (audioManager.ringerMode == AudioManager.RINGER_MODE_NORMAL) {
            audioManager.playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD)
        }
    }

    private fun handleShiftTap() {
        val ic = currentInputConnection
        val selected = ic?.getSelectedText(0)?.toString()
        if (!selected.isNullOrEmpty() && selected.any { it.isLetter() }) {
            // Cycle selected text case: lowercase -> Title Case -> UPPERCASE
            val cycled = TextOperator.cycleCase(selected)
            ic.beginBatchEdit()
            val extracted = ic.getExtractedText(ExtractedTextRequest(), 0)
            val selStart = extracted?.selectionStart ?: -1
            ic.commitText(cycled, 1)
            if (selStart >= 0) {
                ic.setSelection(selStart, selStart + cycled.length)
            }
            ic.endBatchEdit()
            return
        }

        val now = System.currentTimeMillis()
        autoShift = false
        if (shiftState == 1 && (now - lastShiftTapTime) < 360L) {
            shiftState = 2 // Double-tap Shift -> Caps Lock
        } else if (shiftState == 2) {
            shiftState = 0
        } else {
            shiftState = if (shiftState == 0) 1 else 0
        }
        lastShiftTapTime = now
    }

    private fun handleCharacterInput(rawText: String) {
        val ic = currentInputConnection ?: return
        lastAutocorrect = null
        lastSwipedWord = null
        lastDoubleSpacePeriod = false

        // In Numeric or Phone pad mode or Password/NoSuggestions mode, commit directly without composing
        if (keyLayer == KeyLayer.NUMBER_PAD || keyLayer == KeyLayer.PHONE_PAD) {
            ic.commitText(rawText, 1)
            return
        }

        val lang = effectiveLanguage()

        // Check if input is punctuation or multi-char domain (.com)
        val isSingleLetter = rawText.length == 1 && rawText[0].isLetter()
        val isHangulJamo = rawText.length == 1 && (rawText[0] in HangulEngine.CONSONANTS || rawText[0] in HangulEngine.VOWELS)
        val isPinyinSep = lang == LanguageMode.ZH_CN && rawText == "'" && pinyinEngine.isComposing

        if (!isSingleLetter && !isHangulJamo && !isPinyinSep) {
            handlePunctuationOrSymbol(rawText)
            return
        }

        if (editorInspection.isPasswordOrNoSuggestions) {
            val out = if (lang == LanguageMode.KO_KR && isHangulJamo) {
                val res = hangulEngine.inputJamo(rawText[0], keyboardSettings.koreanDoubleTapTwin.value)
                ic.beginBatchEdit()
                if (res.committedPrefix.isNotEmpty()) {
                    ic.commitText(res.committedPrefix, 1)
                }
                ic.setComposingText(res.composingSyllable, 1)
                ic.endBatchEdit()
                if (shiftState == 1) shiftState = 0
                return
            } else {
                applyShiftToChar(rawText)
            }
            ic.commitText(out, 1)
            if (shiftState == 1) shiftState = 0
            autoShift = false
            return
        }

        when (lang) {
            LanguageMode.EN_US -> {
                val cased = applyShiftToChar(rawText)
                composingWord += cased
                ic.setComposingText(composingWord, 1)
                if (shiftState == 1) shiftState = 0
                autoShift = false
                refreshPredictions()
            }

            LanguageMode.ZH_CN -> {
                if (shiftState > 0 && isSingleLetter) {
                    // Uppercase letter in Pinyin mode commits English capital letter or starts English
                    commitActiveComposing()
                    ic.commitText(rawText.uppercase(), 1)
                    if (shiftState == 1) shiftState = 0
                } else {
                    pinyinEngine.appendChar(rawText[0])
                    pinyinPreEdit = pinyinEngine.getPreEditDisplay()
                    ic.setComposingText(pinyinPreEdit, 1)
                    refreshPredictions()
                }
            }

            LanguageMode.KO_KR -> {
                val jamo = rawText[0]
                val res = hangulEngine.inputJamo(
                    jamo = jamo,
                    allowDoubleTapTwin = keyboardSettings.koreanDoubleTapTwin.value
                )
                ic.beginBatchEdit()
                if (res.committedPrefix.isNotEmpty()) {
                    composingWord += res.committedPrefix
                    ic.commitText(res.committedPrefix, 1)
                }
                ic.setComposingText(res.composingSyllable, 1)
                ic.endBatchEdit()
                if (shiftState == 1) shiftState = 0
                autoShift = false
                refreshPredictions()
            }
        }
    }

    private fun handlePunctuationOrSymbol(mark: String) {
        val ic = currentInputConnection ?: return
        val lang = keyboardSettings.activeLanguage.value
        val useChinesePunct = lang == LanguageMode.ZH_CN &&
            !chineseAsciiSubMode &&
            keyboardSettings.chineseFullWidthPunctuation.value &&
            keyLayer != KeyLayer.NUMBER_PAD &&
            keyLayer != KeyLayer.PHONE_PAD &&
            editorInspection.variation != InputVariationMode.EMAIL &&
            editorInspection.variation != InputVariationMode.URL

        val before = ic.getTextBeforeCursor(2, 0)?.toString().orEmpty()
        val precededByDigit = before.lastOrNull()?.isDigit() == true && composingWord.isEmpty() && !pinyinEngine.isComposing

        // Commit any active composing word first (applying autocorrect in English if armed and mark is sentence punctuation)
        val applyAutocorrect = mark in listOf(".", ",", "!", "?", ";", ":")
        commitActiveComposing(allowAutocorrect = applyAutocorrect)

        val mapped = if (useChinesePunct) {
            if (mark == "\"") {
                val q = if (chineseLeftQuoteOpen) "“" else "”"
                chineseLeftQuoteOpen = !chineseLeftQuoteOpen
                q
            } else {
                PinyinEngine.mapPunctuation(mark, precededByDigit)
            }
        } else {
            mark
        }

        // Literal punctuation by default (so 3.14 and example.com never break!)
        val trailingSpace = if (
            keyboardSettings.autoSpaceAfterPunctuation.value &&
            !useChinesePunct &&
            !precededByDigit &&
            editorInspection.variation == InputVariationMode.NORMAL &&
            mapped in listOf(",", "!", "?", ";", ":")
        ) " " else ""

        ic.commitText(mapped + trailingSpace, 1)
        lastSpaceTime = 0L
        if (shiftState == 1) shiftState = 0
        updateAutoShift()
        refreshPredictions()
    }

    private fun handleGlideCommit(points: List<Offset>, keyCenters: Map<Char, Offset>) {
        val ic = currentInputConnection ?: return
        val decoded = englishEngine.decodeGlidePath(
            rawPoints = points,
            keyCenters = keyCenters,
            shiftState = effectiveShift(),
            personalDictionary = keyboardSettings.personalDictionary.value,
            blockedSuggestions = keyboardSettings.blockedSuggestions.value
        )
        if (decoded.isEmpty()) return

        val topWord = decoded.first()
        commitActiveComposing(allowAutocorrect = false)

        val before = ic.getTextBeforeCursor(2, 0)?.toString().orEmpty()
        val needsLeadingSpace = before.isNotEmpty() &&
            !before.last().isWhitespace() &&
            before.last() !in "([{\"“‘/"

        val textToCommit = if (needsLeadingSpace) " $topWord" else topWord
        ic.commitText(textToCommit, 1)

        val prev = previousCommittedWord
        previousCommittedWord = topWord
        lastSwipedWord = textToCommit
        lastAutocorrect = null
        englishEngine.recordCommittedWord(topWord, prev, editorInspection.isIncognito)
        if (!editorInspection.isIncognito) {
            keyboardSettings.recordLearnedWord(topWord)
        }

        if (shiftState == 1) shiftState = 0
        autoShift = false
        updateAutoShift()

        suggestions.clear()
        suggestions.addAll(decoded)
    }

    private fun handleBackspaceTap() {
        val ic = currentInputConnection ?: return

        // 1. If text is currently highlighted/selected, delete selection first
        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            ic.commitText("", 1)
            resetAllComposingStates()
            updateAutoShift()
            return
        }

        // 2. If user just triggered double-space period (". "), revert back to "  "
        if (lastDoubleSpacePeriod) {
            ic.beginBatchEdit()
            ic.deleteSurroundingText(2, 0)
            ic.commitText(" ", 1)
            ic.endBatchEdit()
            lastDoubleSpacePeriod = false
            updateAutoShift()
            return
        }

        // 3. If user just had a word autocorrected and undoAutocorrectOnBackspace is enabled, restore original word!
        val undoRecord = lastAutocorrect
        if (undoRecord != null && keyboardSettings.undoAutocorrectOnBackspace.value) {
            val expectedSuffix = undoRecord.committedCorrection + undoRecord.trailingText
            val before = ic.getTextBeforeCursor(expectedSuffix.length + 2, 0)?.toString().orEmpty()
            if (before.endsWith(expectedSuffix)) {
                ic.beginBatchEdit()
                ic.deleteSurroundingText(expectedSuffix.length, 0)
                composingWord = undoRecord.originalTyped
                ic.setComposingText(composingWord, 1)
                ic.endBatchEdit()
                lastAutocorrect = null
                refreshPredictions()
                return
            }
            lastAutocorrect = null
        }

        // 4. If user just swiped a word with Glide Typing, delete the whole swiped word in one tap
        val swiped = lastSwipedWord
        if (swiped != null) {
            val before = ic.getTextBeforeCursor(swiped.length + 1, 0)?.toString().orEmpty()
            if (before.endsWith(swiped)) {
                ic.deleteSurroundingText(swiped.length, 0)
                lastSwipedWord = null
                updateAutoShift()
                refreshPredictions()
                return
            }
            lastSwipedWord = null
        }

        // 5. Language-specific composing backspace
        val lang = effectiveLanguage()
        when (lang) {
            LanguageMode.ZH_CN -> {
                if (pinyinEngine.backspace()) {
                    pinyinPreEdit = pinyinEngine.getPreEditDisplay()
                    if (pinyinPreEdit.isEmpty()) {
                        ic.commitText("", 1)
                    } else {
                        ic.setComposingText(pinyinPreEdit, 1)
                    }
                    refreshPredictions()
                    return
                }
            }

            LanguageMode.KO_KR -> {
                if (hangulEngine.backspace()) {
                    val syl = hangulEngine.currentSyllable()
                    if (syl.isEmpty()) {
                        ic.commitText("", 1)
                    } else {
                        ic.setComposingText(syl, 1)
                    }
                    refreshPredictions()
                    return
                } else if (composingWord.isNotEmpty()) {
                    composingWord = composingWord.dropLast(1)
                }
            }

            LanguageMode.EN_US -> {
                if (composingWord.isNotEmpty()) {
                    composingWord = composingWord.dropLast(1)
                    if (composingWord.isEmpty()) {
                        ic.commitText("", 1)
                    } else {
                        ic.setComposingText(composingWord, 1)
                    }
                    updateAutoShift()
                    refreshPredictions()
                    return
                }
            }
        }

        // 6. Standard committed text deletion: Grapheme-Cluster-Safe via BreakIterator!
        val before = ic.getTextBeforeCursor(24, 0)
        if (!before.isNullOrEmpty()) {
            val unitsToDelete = TextOperator.lastGraphemeClusterLength(before)
            ic.deleteSurroundingText(unitsToDelete, 0)
        } else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
        }
        updateAutoShift()
        refreshPredictions()
    }

    private fun handleDeleteWord() {
        val ic = currentInputConnection ?: return
        lastAutocorrect = null
        lastSwipedWord = null

        if (pinyinEngine.isComposing || hangulEngine.isComposing || composingWord.isNotEmpty()) {
            resetAllComposingStates()
            ic.commitText("", 1)
            updateAutoShift()
            refreshPredictions()
            return
        }

        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            ic.commitText("", 1)
            return
        }

        val before = ic.getTextBeforeCursor(48, 0)
        if (!before.isNullOrEmpty()) {
            val len = TextOperator.lastWordDeleteLength(before)
            ic.deleteSurroundingText(len, 0)
        }
        updateAutoShift()
        refreshPredictions()
    }

    private fun handleSpaceTap() {
        val ic = currentInputConnection ?: return
        val lang = effectiveLanguage()

        // In Chinese Pinyin mode, tapping Space selects Candidate #1!
        if (lang == LanguageMode.ZH_CN && pinyinEngine.isComposing) {
            val top = pinyinCandidates.firstOrNull()
            if (top != null) {
                handlePinyinCandidateClick(top)
                return
            }
        }

        val now = System.currentTimeMillis()
        val isQuickSecondSpace = keyboardSettings.doubleSpacePeriod.value &&
            (now - lastSpaceTime) < 480L &&
            composingWord.isEmpty() &&
            !hangulEngine.isComposing &&
            !pinyinEngine.isComposing

        if (isQuickSecondSpace) {
            val before = ic.getTextBeforeCursor(4, 0)
            if (TextOperator.shouldInsertDoubleSpacePeriod(before)) {
                val periodText = if (
                    keyboardSettings.activeLanguage.value == LanguageMode.ZH_CN &&
                    !chineseAsciiSubMode &&
                    keyboardSettings.chineseFullWidthPunctuation.value
                ) "。" else ". "
                ic.beginBatchEdit()
                ic.deleteSurroundingText(1, 0)
                ic.commitText(periodText, 1)
                ic.endBatchEdit()
                lastSpaceTime = 0L
                lastDoubleSpacePeriod = periodText == ". "
                lastAutocorrect = null
                updateAutoShift()
                refreshPredictions()
                return
            }
        }

        lastDoubleSpacePeriod = false
        lastAutocorrect = null
        lastSwipedWord = null
        commitActiveComposing(allowAutocorrect = true, trailingText = " ")
        ic.commitText(" ", 1)
        lastSpaceTime = now
        if (shiftState == 1) shiftState = 0
        autoShift = false
        updateAutoShift()
        refreshPredictions()
    }

    private fun handleEnterAction() {
        val ic = currentInputConnection ?: return
        lastDoubleSpacePeriod = false
        lastAutocorrect = null
        lastSwipedWord = null
        commitActiveComposing(allowAutocorrect = false)

        if (editorInspection.performActionOnEnter && editorInspection.actionId != EditorInfo.IME_ACTION_NONE) {
            ic.performEditorAction(editorInspection.actionId)
        } else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        }
        if (keyLayer == KeyLayer.SYMBOLS_1 || keyLayer == KeyLayer.SYMBOLS_2) {
            keyLayer = KeyLayer.ALPHA
        }
        if (shiftState == 1) shiftState = 0
        autoShift = false
        updateAutoShift()
        refreshPredictions()
    }

    private fun handleSuggestionClick(index: Int, suggestion: String) {
        val ic = currentInputConnection ?: return
        lastAutocorrect = null
        lastSwipedWord = null

        val lang = effectiveLanguage()
        if (lang == LanguageMode.KO_KR) {
            val before = ic.getTextBeforeCursor(20, 0)?.toString().orEmpty()
            ic.beginBatchEdit()
            hangulEngine.reset()
            ic.setComposingText("", 1)
            var prefixLen = 0
            for (len in minOf(before.length, suggestion.length) downTo 1) {
                val suffix = before.takeLast(len)
                if (suggestion.startsWith(suffix)) {
                    prefixLen = len
                    break
                }
            }
            if (prefixLen > 0) {
                ic.deleteSurroundingText(prefixLen, 0)
            }
            ic.commitText("$suggestion ", 1)
            ic.finishComposingText()
            ic.endBatchEdit()
            previousCommittedWord = suggestion
            composingWord = ""
        } else {
            val wasIdlePrediction = composingWord.isEmpty()
            ic.beginBatchEdit()
            ic.commitText("$suggestion ", 1)
            ic.finishComposingText()
            ic.endBatchEdit()
            englishEngine.recordCommittedWord(suggestion, previousCommittedWord, editorInspection.isIncognito)
            previousCommittedWord = suggestion
            composingWord = ""
            if (wasIdlePrediction) {
                lastSpaceTime = System.currentTimeMillis()
            }
        }

        if (shiftState == 1) shiftState = 0
        autoShift = false
        updateAutoShift()
        refreshPredictions()
    }

    private fun handlePinyinCandidateClick(candidate: PinyinEngine.Candidate) {
        val ic = currentInputConnection ?: return
        val step = pinyinEngine.selectCandidate(candidate)
        if (step.committedText != null) {
            lastDoubleSpacePeriod = false
            lastAutocorrect = null
            lastSwipedWord = null
            ic.beginBatchEdit()
            ic.commitText(step.committedText, 1)
            ic.finishComposingText()
            ic.endBatchEdit()
            previousCommittedWord = step.committedText
            pinyinPreEdit = ""
        } else {
            pinyinPreEdit = step.preEditDisplay
            ic.setComposingText(pinyinPreEdit, 1)
        }
        refreshPredictions()
    }

    private fun commitActiveComposing(allowAutocorrect: Boolean = false, trailingText: String = "") {
        val ic = currentInputConnection ?: return
        when (effectiveLanguage()) {
            LanguageMode.EN_US -> {
                if (composingWord.isNotEmpty()) {
                    val original = composingWord
                    val target = if (allowAutocorrect && keyboardSettings.autoCorrect.value) autoCommitTarget else null
                    val wordToCommit = target ?: original
                    ic.beginBatchEdit()
                    if (target != null && target != original) {
                        runCatching {
                            ic.commitCorrection(CorrectionInfo(0, original, target))
                        }
                        lastAutocorrect = LastAutocorrectRecord(
                            originalTyped = original,
                            committedCorrection = target,
                            trailingText = trailingText
                        )
                    }
                    ic.commitText(wordToCommit, 1)
                    ic.finishComposingText()
                    ic.endBatchEdit()
                    englishEngine.recordCommittedWord(wordToCommit, previousCommittedWord, editorInspection.isIncognito)
                    if (!editorInspection.isIncognito && wordToCommit.length >= 2) {
                        keyboardSettings.recordLearnedWord(wordToCommit)
                    }
                    previousCommittedWord = wordToCommit
                    composingWord = ""
                    autoCommitTarget = null
                }
            }

            LanguageMode.ZH_CN -> {
                if (pinyinEngine.isComposing) {
                    val raw = pinyinEngine.getRawPinyin().replace("'", "")
                    pinyinEngine.reset()
                    pinyinPreEdit = ""
                    ic.commitText(raw, 1)
                    ic.finishComposingText()
                }
            }

            LanguageMode.KO_KR -> {
                val flushed = hangulEngine.flush()
                if (flushed.isNotEmpty()) {
                    ic.commitText(flushed, 1)
                    ic.finishComposingText()
                    val fullKoWord = composingWord + flushed
                    hangulEngine.recordCommittedWord(fullKoWord, editorInspection.isIncognito)
                    if (!editorInspection.isIncognito && fullKoWord.length >= 2) {
                        keyboardSettings.recordLearnedWord(fullKoWord)
                    }
                    previousCommittedWord = fullKoWord
                }
                composingWord = ""
            }
        }
    }

    private fun resetAllComposingStates() {
        composingWord = ""
        pinyinPreEdit = ""
        autoCommitTarget = null
        pinyinEngine.reset()
        hangulEngine.reset()
    }

    private fun forgetAndBlockWord(word: String) {
        englishEngine.forgetWord(word)
        pinyinEngine.forgetCandidate(word)
        hangulEngine.forgetWord(word)
        keyboardSettings.blockSuggestion(word)
        refreshPredictions()
    }

    private fun refreshPredictions() {
        if (editorInspection.isPasswordOrNoSuggestions || !keyboardSettings.showSuggestions.value) {
            suggestions.clear()
            pinyinCandidates.clear()
            autoCommitTarget = null
            return
        }

        val blocked = keyboardSettings.blockedSuggestions.value

        when (effectiveLanguage()) {
            LanguageMode.EN_US -> {
                pinyinCandidates.clear()
                val res = englishEngine.getPredictions(
                    composing = composingWord,
                    previousWord = previousCommittedWord,
                    personalDictionary = keyboardSettings.personalDictionary.value,
                    shortcuts = keyboardSettings.textShortcuts.value,
                    blockedSuggestions = blocked,
                    autoCorrectEnabled = keyboardSettings.autoCorrect.value
                )
                suggestions.clear()
                suggestions.addAll(res.suggestions)
                autoCommitTarget = res.autoCommitTarget
            }

            LanguageMode.ZH_CN -> {
                suggestions.clear()
                val cands = pinyinEngine.getCandidates(
                    fuzzyPinyin = keyboardSettings.fuzzyPinyin.value,
                    previousCommittedText = previousCommittedWord,
                    blockedSuggestions = blocked
                )
                pinyinCandidates.clear()
                pinyinCandidates.addAll(cands)
                autoCommitTarget = cands.firstOrNull()?.text
            }

            LanguageMode.KO_KR -> {
                pinyinCandidates.clear()
                val activeWord = composingWord + hangulEngine.currentSyllable()
                val koSuggestions = hangulEngine.getSuggestions(
                    currentWord = activeWord,
                    previousWord = previousCommittedWord,
                    blockedSuggestions = blocked
                )
                suggestions.clear()
                suggestions.addAll(koSuggestions)
                autoCommitTarget = null
            }
        }
    }

    private fun beginSpacebarCursorTrack() {
        val ic = currentInputConnection ?: return
        commitActiveComposing(allowAutocorrect = false)
        val extracted = ic.getExtractedText(ExtractedTextRequest(), 0)
        if (extracted != null && extracted.text != null) {
            trackedTextLength = extracted.text.length
            trackedCursorPos = extracted.selectionEnd.coerceIn(0, trackedTextLength)
        } else {
            trackedCursorPos = null
            trackedTextLength = 0
        }
    }

    private fun stepSpacebarCursor(delta: Int) {
        val ic = currentInputConnection ?: return
        val localPos = trackedCursorPos
        if (localPos != null) {
            val next = (localPos + delta).coerceIn(0, trackedTextLength)
            trackedCursorPos = next
            ic.setSelection(next, next)
        } else {
            val key = if (delta > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
            sendDownUpKeyEvents(key)
        }
    }

    private fun endSpacebarCursorTrack() {
        trackedCursorPos = null
        updateAutoShift()
    }

    private fun moveCursorOrSelection(deltaChars: Int, deltaLines: Int, extendSelection: Boolean) {
        val ic = currentInputConnection ?: return
        commitActiveComposing(allowAutocorrect = false)
        val extracted = ic.getExtractedText(ExtractedTextRequest(), 0)
        if (extracted != null && extracted.text != null && deltaLines == 0) {
            val len = extracted.text.length
            val start = extracted.selectionStart.coerceIn(0, len)
            val end = extracted.selectionEnd.coerceIn(0, len)
            val newEnd = (end + deltaChars).coerceIn(0, len)
            if (extendSelection) {
                ic.setSelection(start, newEnd)
            } else {
                ic.setSelection(newEnd, newEnd)
            }
        } else {
            val key = if (deltaChars > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
            sendDownUpKeyEvents(key)
        }
    }

    private fun openSettingsActivity() {
        runCatching {
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        }
    }

    private fun triggerVoiceInput() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val switched = runCatching { switchToNextInputMethod(false) }.getOrDefault(false)
        if (!switched) {
            runCatching {
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                }
                startActivity(intent)
            }.onFailure {
                imm.showInputMethodPicker()
            }
        }
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        editorInspection = TextOperator.inspectEditorInfo(attribute)
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        editorInspection = TextOperator.inspectEditorInfo(info)
        resetAllComposingStates()
        lastAutocorrect = null
        lastSwipedWord = null
        lastDoubleSpacePeriod = false
        currentMode = KeyboardMode.TEXT

        keyLayer = when (editorInspection.variation) {
            InputVariationMode.PHONE -> KeyLayer.PHONE_PAD
            InputVariationMode.NUMBER, InputVariationMode.DECIMAL -> KeyLayer.NUMBER_PAD
            else -> KeyLayer.ALPHA
        }

        shiftState = 0
        updateAutoShift()
        window?.window?.decorView?.post {
            updateAutoShift()
            refreshPredictions()
        }
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        resetAllComposingStates()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        super.onFinishInputView(finishingInput)
    }

    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        lastKnownSelEnd = newSelEnd
        // Do not fight active spacebar cursor tracking
        if (trackedCursorPos != null) return
        // If user manually moved cursor outside the active composing span, reset composing state cleanly
        val hasComposing = composingWord.isNotEmpty() || pinyinEngine.isComposing || hangulEngine.isComposing
        if (hasComposing && candidatesEnd >= 0 && (newSelStart != candidatesEnd || newSelEnd != candidatesEnd)) {
            resetAllComposingStates()
            currentInputConnection?.finishComposingText()
            refreshPredictions()
        } else if (!hasComposing && (oldSelStart != newSelStart || oldSelEnd != newSelEnd)) {
            val prev = TextOperator.extractPreviousWord(currentInputConnection?.getTextBeforeCursor(32, 0))
            if (prev != previousCommittedWord) {
                previousCommittedWord = prev
                refreshPredictions()
            }
        }
        updateAutoShift()
    }

    private fun effectiveShift(): Int = when {
        shiftState == 2 -> 2
        shiftState == 1 || autoShift -> 1
        else -> 0
    }

    private fun applyShiftToChar(raw: String): String {
        if (effectiveShift() == 0 || raw.length != 1) return raw
        val ch = raw[0]
        return if (ch.isLetter()) ch.uppercase() else raw
    }

    private fun updateAutoShift() {
        if (!keyboardSettings.autoCapitalize.value ||
            keyboardSettings.activeLanguage.value != LanguageMode.EN_US ||
            editorInspection.isPasswordOrNoSuggestions
        ) {
            autoShift = false
            return
        }
        if (composingWord.isNotEmpty() || shiftState != 0) return

        val inputType = currentInputEditorInfo?.inputType ?: 0
        val capsMask = EditorInfo.TYPE_TEXT_FLAG_CAP_CHARACTERS or
            EditorInfo.TYPE_TEXT_FLAG_CAP_WORDS or
            EditorInfo.TYPE_TEXT_FLAG_CAP_SENTENCES
        val requested = inputType and capsMask
        autoShift = requested != 0 &&
            ((currentInputConnection?.getCursorCapsMode(requested) ?: 0) != 0)
    }
}

@Composable
private fun OneHandedWrapper(
    mode: OneHandedMode,
    onSwitchSide: () -> Unit,
    onExpandFull: () -> Unit,
    content: @Composable () -> Unit
) {
    if (mode == OneHandedMode.OFF) {
        content()
        return
    }
    Row(
        modifier = Modifier.fillMaxSize(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (mode == OneHandedMode.RIGHT) {
            OneHandedSideGutter(
                isLeftGutter = true,
                onSwitchSide = onSwitchSide,
                onExpandFull = onExpandFull,
                modifier = Modifier
                    .weight(0.18f)
                    .fillMaxHeight()
            )
        }
        Box(
            modifier = Modifier
                .weight(0.82f)
                .fillMaxHeight()
        ) {
            content()
        }
        if (mode == OneHandedMode.LEFT) {
            OneHandedSideGutter(
                isLeftGutter = false,
                onSwitchSide = onSwitchSide,
                onExpandFull = onExpandFull,
                modifier = Modifier
                    .weight(0.18f)
                    .fillMaxHeight()
            )
        }
    }
}

@Composable
private fun OneHandedSideGutter(
    isLeftGutter: Boolean,
    onSwitchSide: () -> Unit,
    onExpandFull: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly
    ) {
        FilledTonalIconButton(
            onClick = onExpandFull,
            modifier = Modifier.size(40.dp)
        ) {
            Icon(
                imageVector = KeyboardIcons.OneHanded,
                contentDescription = "Full width keyboard",
                modifier = Modifier.size(20.dp)
            )
        }
        FilledTonalIconButton(
            onClick = onSwitchSide,
            modifier = Modifier.size(40.dp)
        ) {
            Icon(
                imageVector = if (isLeftGutter) KeyboardIcons.ArrowBack else KeyboardIcons.ArrowForward,
                contentDescription = "Switch one-handed side",
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
fun KeyboardMainPanel(
    activeLanguage: LanguageMode,
    chineseAsciiSubMode: Boolean,
    keyLayer: KeyLayer,
    editorInspection: TextOperator.EditorInspection,
    shiftState: Int,
    keyShape: KeyShapeOption,
    showBorders: Boolean,
    showShadows: Boolean,
    showPopups: Boolean,
    showNumberRow: Boolean,
    showSecondaryHints: Boolean,
    showSuggestions: Boolean,
    glideTypingEnabled: Boolean,
    showGlideTrail: Boolean,
    swipeToDelete: Boolean,
    spacebarCursorControl: Boolean,
    longPressMs: Int,
    keyHeightDp: Dp,
    fontSizeScale: Float,
    composingWord: String,
    pinyinPreEdit: String,
    suggestions: List<String>,
    pinyinCandidates: List<PinyinEngine.Candidate>,
    autoCommitTarget: String?,
    quickPasteChipText: String?,
    hasClipboardBadge: Boolean,
    onPressFeedback: () -> Unit,
    onSubtleTick: () -> Unit,
    onModeChange: (KeyboardMode) -> Unit,
    onLayerChange: (KeyLayer) -> Unit,
    onLanguageCycle: () -> Unit,
    onLanguageLongPress: () -> Unit,
    onToggleChineseAscii: () -> Unit,
    onToggleOneHanded: () -> Unit,
    onStartResize: () -> Unit,
    onOpenSettings: () -> Unit,
    onVoiceInput: () -> Unit,
    onShiftTap: () -> Unit,
    onShiftLongPress: () -> Unit,
    onCharacterInput: (String) -> Unit,
    onGlidePointsUpdate: (List<Offset>, Map<Char, Offset>) -> Unit,
    onGlideFinish: (List<Offset>, Map<Char, Offset>) -> Unit,
    onBackspaceTap: () -> Unit,
    onDeleteWord: () -> Unit,
    onSpaceTap: () -> Unit,
    onCursorTrackStart: () -> Unit,
    onCursorMove: (Int) -> Unit,
    onCursorTrackEnd: () -> Unit,
    onEnterTap: () -> Unit,
    pendingSuggestionActionWord: String?,
    onSuggestionClick: (Int, String) -> Unit,
    onSuggestionLongClick: (String) -> Unit,
    onForgetSuggestion: (String) -> Unit,
    onSaveSuggestionToDict: (String) -> Unit,
    onDismissSuggestionAction: () -> Unit,
    onPinyinCandidateClick: (PinyinEngine.Candidate) -> Unit,
    onQuickPasteClick: (String) -> Unit,
    onDismissQuickPaste: () -> Unit
) {
    var activePopup by remember { mutableStateOf<ActiveKeyPopup?>(null) }
    val glidePathPoints = remember { mutableStateListOf<Offset>() }
    val keyCenterCoords = remember { mutableStateMapOf<Char, Offset>() }
    val keyRectCoords = remember { mutableStateMapOf<String, Pair<KeySpec, Rect>>() }
    var rootOffsetInWindow by remember { mutableStateOf(Offset.Zero) }
    var alphaGridOffsetInWindow by remember { mutableStateOf(Offset.Zero) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                rootOffsetInWindow = coords.boundsInRoot().topLeft
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            // Top Bar: Tools + Suggestions / Pinyin Candidates
            TopSuggestionAndToolsBar(
                activeLanguage = activeLanguage,
                chineseAsciiSubMode = chineseAsciiSubMode,
                isIncognito = editorInspection.isIncognito,
                showSuggestions = showSuggestions,
                composingWord = composingWord,
                pinyinPreEdit = pinyinPreEdit,
                suggestions = suggestions,
                pinyinCandidates = pinyinCandidates,
                autoCommitTarget = autoCommitTarget,
                quickPasteChipText = quickPasteChipText,
                hasClipboardBadge = hasClipboardBadge,
                onModeChange = onModeChange,
                onLanguageCycle = onLanguageCycle,
                onToggleChineseAscii = onToggleChineseAscii,
                onToggleOneHanded = onToggleOneHanded,
                onStartResize = onStartResize,
                onOpenSettings = onOpenSettings,
                onVoiceInput = onVoiceInput,
                pendingSuggestionActionWord = pendingSuggestionActionWord,
                onSuggestionClick = onSuggestionClick,
                onSuggestionLongClick = onSuggestionLongClick,
                onForgetSuggestion = onForgetSuggestion,
                onSaveSuggestionToDict = onSaveSuggestionToDict,
                onDismissSuggestionAction = onDismissSuggestionAction,
                onPinyinCandidateClick = onPinyinCandidateClick,
                onExpandPinyinCandidates = { onModeChange(KeyboardMode.PINYIN_EXPANDED) },
                onQuickPasteClick = onQuickPasteClick,
                onDismissQuickPaste = onDismissQuickPaste
            )

            when (keyLayer) {
                KeyLayer.NUMBER_PAD -> {
                    PadGrid(
                        rows = KeyboardLayoutData.numberPadRows,
                        keyHeightDp = keyHeightDp * 1.15f,
                        keyShape = keyShape,
                        showBorders = showBorders,
                        showShadows = showShadows,
                        actionType = editorInspection.actionType,
                        onPressFeedback = onPressFeedback,
                        onCharacterInput = onCharacterInput,
                        onBackspaceTap = onBackspaceTap,
                        onEnterTap = onEnterTap
                    )
                }

                KeyLayer.PHONE_PAD -> {
                    PadGrid(
                        rows = KeyboardLayoutData.phonePadRows,
                        keyHeightDp = keyHeightDp * 1.15f,
                        keyShape = keyShape,
                        showBorders = showBorders,
                        showShadows = showShadows,
                        actionType = editorInspection.actionType,
                        onPressFeedback = onPressFeedback,
                        onCharacterInput = onCharacterInput,
                        onBackspaceTap = onBackspaceTap,
                        onEnterTap = onEnterTap
                    )
                }

                KeyLayer.ALPHA, KeyLayer.SYMBOLS_1, KeyLayer.SYMBOLS_2 -> {
                    val effectiveLang = if (activeLanguage == LanguageMode.ZH_CN && chineseAsciiSubMode) {
                        LanguageMode.EN_US
                    } else {
                        activeLanguage
                    }

                    val mainRows = when (keyLayer) {
                        KeyLayer.ALPHA -> KeyboardLayoutData.getAlphaRows(effectiveLang, shiftState, showNumberRow)
                        KeyLayer.SYMBOLS_1 -> KeyboardLayoutData.getSymbolsPage1(effectiveLang)
                        KeyLayer.SYMBOLS_2 -> KeyboardLayoutData.getSymbolsPage2(effectiveLang)
                        else -> emptyList()
                    }

                    // Dedicated Number Row
                    if (showNumberRow && keyLayer == KeyLayer.ALPHA) {
                        Row(
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            KeyboardLayoutData.numberRowDigits.forEach { spec ->
                                InteractiveKeyCap(
                                    spec = spec,
                                    keyHeightDp = (keyHeightDp.value * 0.86f).dp,
                                    fontSizeScale = fontSizeScale,
                                    keyShape = keyShape,
                                    showBorders = showBorders,
                                    showShadows = showShadows,
                                    showSecondaryHints = showSecondaryHints,
                                    showPopup = showPopups,
                                    longPressMs = longPressMs,
                                    rootOffset = rootOffsetInWindow,
                                    alphaGridOffset = alphaGridOffsetInWindow,
                                    onPressFeedback = onPressFeedback,
                                    onKeyCommit = onCharacterInput,
                                    onPopupChange = { popup ->
                                        if (popup != null) activePopup = popup
                                        else if (activePopup?.keySpec?.id == spec.id) activePopup = null
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    // Alpha / Symbol Rows with Glide Typing support
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onGloballyPositioned { coords ->
                                alphaGridOffsetInWindow = coords.boundsInRoot().topLeft
                            }
                            .pointerInput(glideTypingEnabled, effectiveLang, shiftState) {
                                if (!glideTypingEnabled) return@pointerInput
                                val glideThresholdPx = 38.dp.toPx()
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                    val startLocal = down.position
                                    var isGliding = false
                                    glidePathPoints.clear()
                                    glidePathPoints.add(startLocal + alphaGridOffsetInWindow)

                                    while (true) {
                                        val event = awaitPointerEvent(PointerEventPass.Initial)
                                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                        if (!change.pressed) break

                                        val posLocal = change.position
                                        val distFromStart = hypot(posLocal.x - startLocal.x, posLocal.y - startLocal.y)
                                        if (!isGliding && distFromStart > glideThresholdPx && activePopup?.showAlternates != true) {
                                            isGliding = true
                                            activePopup = null
                                        }
                                        if (isGliding) {
                                            change.consume()
                                            val rootPt = posLocal + alphaGridOffsetInWindow
                                            val last = glidePathPoints.lastOrNull()
                                            if (last == null || hypot(rootPt.x - last.x, rootPt.y - last.y) > 7f) {
                                                glidePathPoints.add(rootPt)
                                                if (glidePathPoints.size % 3 == 0) {
                                                    onGlidePointsUpdate(glidePathPoints.toList(), keyCenterCoords.toMap())
                                                }
                                            }
                                        }
                                    }

                                    if (isGliding && glidePathPoints.size >= 3) {
                                        onGlideFinish(glidePathPoints.toList(), keyCenterCoords.toMap())
                                    }
                                    glidePathPoints.clear()
                                }
                            },
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        // Row 1
                        Row(
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            mainRows[0].forEach { spec ->
                                InteractiveKeyCap(
                                    spec = spec,
                                    keyHeightDp = keyHeightDp,
                                    fontSizeScale = fontSizeScale,
                                    keyShape = keyShape,
                                    showBorders = showBorders,
                                    showShadows = showShadows,
                                    showSecondaryHints = showSecondaryHints,
                                    showPopup = showPopups,
                                    longPressMs = longPressMs,
                                    rootOffset = rootOffsetInWindow,
                                    alphaGridOffset = alphaGridOffsetInWindow,
                                    onRegisterCenter = { ch, center -> keyCenterCoords[ch] = center },
                                    onRegisterRect = { id, r -> keyRectCoords[id] = spec to r },
                                    onPressFeedback = onPressFeedback,
                                    onKeyCommit = {
                                        if (glidePathPoints.size < 3) onCharacterInput(it)
                                    },
                                    onPopupChange = { popup ->
                                        if (glidePathPoints.size < 3) {
                                            if (popup != null) activePopup = popup
                                            else if (activePopup?.keySpec?.id == spec.id) activePopup = null
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        // Row 2
                        Row(
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (keyLayer == KeyLayer.ALPHA) {
                                Spacer(modifier = Modifier.weight(0.45f))
                            }
                            mainRows[1].forEach { spec ->
                                InteractiveKeyCap(
                                    spec = spec,
                                    keyHeightDp = keyHeightDp,
                                    fontSizeScale = fontSizeScale,
                                    keyShape = keyShape,
                                    showBorders = showBorders,
                                    showShadows = showShadows,
                                    showSecondaryHints = showSecondaryHints,
                                    showPopup = showPopups,
                                    longPressMs = longPressMs,
                                    rootOffset = rootOffsetInWindow,
                                    alphaGridOffset = alphaGridOffsetInWindow,
                                    onRegisterCenter = { ch, center -> keyCenterCoords[ch] = center },
                                    onRegisterRect = { id, r -> keyRectCoords[id] = spec to r },
                                    onPressFeedback = onPressFeedback,
                                    onKeyCommit = {
                                        if (glidePathPoints.size < 3) onCharacterInput(it)
                                    },
                                    onPopupChange = { popup ->
                                        if (glidePathPoints.size < 3) {
                                            if (popup != null) activePopup = popup
                                            else if (activePopup?.keySpec?.id == spec.id) activePopup = null
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (keyLayer == KeyLayer.ALPHA) {
                                Spacer(modifier = Modifier.weight(0.45f))
                            }
                        }

                        // Row 3: Shift / Secondary-Page-Switch + Row 3 Keys + Backspace
                        Row(
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (keyLayer == KeyLayer.ALPHA) {
                                ShiftKeyButton(
                                    shiftState = shiftState,
                                    keyHeightDp = keyHeightDp,
                                    keyShape = keyShape,
                                    showBorders = showBorders,
                                    showShadows = showShadows,
                                    onPressFeedback = onPressFeedback,
                                    onTap = onShiftTap,
                                    onLongPress = onShiftLongPress,
                                    modifier = Modifier.weight(1.45f).padding(horizontal = 2.dp)
                                )
                            } else {
                                val toggleLabel = if (keyLayer == KeyLayer.SYMBOLS_1) "=\\<" else "?123"
                                ModifierKeyButton(
                                    label = toggleLabel,
                                    contentDesc = "Switch symbols page",
                                    keyHeightDp = keyHeightDp,
                                    keyShape = keyShape,
                                    showBorders = showBorders,
                                    showShadows = showShadows,
                                    onPressFeedback = onPressFeedback,
                                    onClick = {
                                        onLayerChange(
                                            if (keyLayer == KeyLayer.SYMBOLS_1) KeyLayer.SYMBOLS_2 else KeyLayer.SYMBOLS_1
                                        )
                                    },
                                    modifier = Modifier.weight(1.45f).padding(horizontal = 2.dp)
                                )
                            }

                            mainRows[2].forEach { spec ->
                                InteractiveKeyCap(
                                    spec = spec,
                                    keyHeightDp = keyHeightDp,
                                    fontSizeScale = fontSizeScale,
                                    keyShape = keyShape,
                                    showBorders = showBorders,
                                    showShadows = showShadows,
                                    showSecondaryHints = showSecondaryHints,
                                    showPopup = showPopups,
                                    longPressMs = longPressMs,
                                    rootOffset = rootOffsetInWindow,
                                    alphaGridOffset = alphaGridOffsetInWindow,
                                    onRegisterCenter = { ch, center -> keyCenterCoords[ch] = center },
                                    onRegisterRect = { id, r -> keyRectCoords[id] = spec to r },
                                    onPressFeedback = onPressFeedback,
                                    onKeyCommit = {
                                        if (glidePathPoints.size < 3) onCharacterInput(it)
                                    },
                                    onPopupChange = { popup ->
                                        if (glidePathPoints.size < 3) {
                                            if (popup != null) activePopup = popup
                                            else if (activePopup?.keySpec?.id == spec.id) activePopup = null
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            BackspaceKeyButton(
                                keyHeightDp = keyHeightDp,
                                keyShape = keyShape,
                                showBorders = showBorders,
                                showShadows = showShadows,
                                longPressMs = longPressMs,
                                swipeToDelete = swipeToDelete,
                                onPressFeedback = onPressFeedback,
                                onSubtleTick = onSubtleTick,
                                onDeleteChar = onBackspaceTap,
                                onDeleteWord = onDeleteWord,
                                modifier = Modifier.weight(1.45f).padding(horizontal = 2.dp)
                            )
                        }
                    }

                    // Row 4: Bottom Bar (?123/ABC, Language Pill, Comma/@/Slash, Spacebar, Period, Action/Enter)
                    BottomControlRow(
                        activeLanguage = activeLanguage,
                        chineseAsciiSubMode = chineseAsciiSubMode,
                        keyLayer = keyLayer,
                        variation = editorInspection.variation,
                        actionType = editorInspection.actionType,
                        keyHeightDp = keyHeightDp,
                        fontSizeScale = fontSizeScale,
                        keyShape = keyShape,
                        showBorders = showBorders,
                        showShadows = showShadows,
                        showPopups = showPopups,
                        longPressMs = longPressMs,
                        spacebarCursorControl = spacebarCursorControl,
                        rootOffset = rootOffsetInWindow,
                        alphaGridOffset = alphaGridOffsetInWindow,
                        onPressFeedback = onPressFeedback,
                        onSubtleTick = onSubtleTick,
                        onLayerToggle = {
                            onLayerChange(if (keyLayer == KeyLayer.ALPHA) KeyLayer.SYMBOLS_1 else KeyLayer.ALPHA)
                        },
                        onLanguageCycle = onLanguageCycle,
                        onLanguageLongPress = onLanguageLongPress,
                        onCharacterInput = onCharacterInput,
                        onSpaceTap = onSpaceTap,
                        onCursorTrackStart = onCursorTrackStart,
                        onCursorMove = onCursorMove,
                        onCursorTrackEnd = onCursorTrackEnd,
                        onEnterTap = onEnterTap,
                        onPopupChange = { activePopup = it }
                    )
                }
            }
        }

        // Glide Typing Trail Overlay (root coordinates converted to Box-local coordinates)
        if (showGlideTrail && glidePathPoints.size >= 2) {
            val trailColor = MaterialTheme.colorScheme.primary
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(15f)
            ) {
                val path = Path()
                val firstPt = glidePathPoints.first() - rootOffsetInWindow
                path.moveTo(firstPt.x, firstPt.y)
                for (i in 1 until glidePathPoints.size) {
                    val prev = glidePathPoints[i - 1] - rootOffsetInWindow
                    val curr = glidePathPoints[i] - rootOffsetInWindow
                    val midX = (prev.x + curr.x) / 2f
                    val midY = (prev.y + curr.y) / 2f
                    path.quadraticTo(prev.x, prev.y, midX, midY)
                }
                drawPath(
                    path = path,
                    brush = Brush.linearGradient(
                        colors = listOf(trailColor.copy(alpha = 0.25f), trailColor.copy(alpha = 0.88f))
                    ),
                    style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
        }

        // Unclipped Key Preview & Long-Press Alternates Overlay
        val popup = activePopup
        if (popup != null && showPopups) {
            KeyPreviewOverlay(
                popup = popup,
                modifier = Modifier.zIndex(25f)
            )
        }
    }
}

@Composable
private fun TopSuggestionAndToolsBar(
    activeLanguage: LanguageMode,
    chineseAsciiSubMode: Boolean,
    isIncognito: Boolean,
    showSuggestions: Boolean,
    composingWord: String,
    pinyinPreEdit: String,
    suggestions: List<String>,
    pinyinCandidates: List<PinyinEngine.Candidate>,
    autoCommitTarget: String?,
    quickPasteChipText: String?,
    hasClipboardBadge: Boolean,
    onModeChange: (KeyboardMode) -> Unit,
    onLanguageCycle: () -> Unit,
    onToggleChineseAscii: () -> Unit,
    onToggleOneHanded: () -> Unit,
    onStartResize: () -> Unit,
    onOpenSettings: () -> Unit,
    onVoiceInput: () -> Unit,
    pendingSuggestionActionWord: String?,
    onSuggestionClick: (Int, String) -> Unit,
    onSuggestionLongClick: (String) -> Unit,
    onForgetSuggestion: (String) -> Unit,
    onSaveSuggestionToDict: (String) -> Unit,
    onDismissSuggestionAction: () -> Unit,
    onPinyinCandidateClick: (PinyinEngine.Candidate) -> Unit,
    onExpandPinyinCandidates: () -> Unit,
    onQuickPasteClick: (String) -> Unit,
    onDismissQuickPaste: () -> Unit
) {
    var toolsExpanded by remember { mutableStateOf(false) }
    val isPinyinMode = activeLanguage == LanguageMode.ZH_CN && !chineseAsciiSubMode
    val hasActiveComposing = composingWord.isNotEmpty() || pinyinPreEdit.isNotEmpty()

    // Inline Remove / Save action bar when user long-pressed a suggestion
    if (pendingSuggestionActionWord != null) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(StuffRadii.mediumShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "\"$pendingSuggestionActionWord\"",
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Surface(
                onClick = { onForgetSuggestion(pendingSuggestionActionWord) },
                shape = StuffRadii.mediumShape,
                color = MaterialTheme.colorScheme.error.copy(alpha = 0.18f),
                modifier = Modifier.height(30.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = KeyboardIcons.TrashDelete,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Remove",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            Surface(
                onClick = { onSaveSuggestionToDict(pendingSuggestionActionWord) },
                shape = StuffRadii.mediumShape,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                modifier = Modifier.height(30.dp)
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Save",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            IconButton(
                onClick = onDismissSuggestionAction,
                modifier = Modifier.size(30.dp)
            ) {
                Icon(
                    imageVector = KeyboardIcons.Close,
                    contentDescription = "Cancel",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        return
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(StuffRadii.mediumShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left Expand/Collapse Tools Pill Button
        IconButton(
            onClick = { toolsExpanded = !toolsExpanded },
            modifier = Modifier.size(36.dp)
        ) {
            Icon(
                imageVector = if (toolsExpanded && !hasActiveComposing) KeyboardIcons.Close else KeyboardIcons.ChevronDown,
                contentDescription = "Toggle keyboard tools",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }

        // If user toggled Tools strip (and isn't actively composing), show full Quick-Tools Pill Strip
        if (toolsExpanded && !hasActiveComposing) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ToolPillChip(icon = KeyboardIcons.EmojiFace, label = "Emoji") {
                    onModeChange(KeyboardMode.EMOJI)
                }
                ToolPillChip(icon = KeyboardIcons.Clipboard, label = "Clips") {
                    onModeChange(KeyboardMode.CLIPBOARD)
                }
                ToolPillChip(icon = KeyboardIcons.CursorEdit, label = "Edit") {
                    onModeChange(KeyboardMode.TEXT_EDIT)
                }
                ToolPillChip(icon = KeyboardIcons.Globe, label = activeLanguage.shortBadge) {
                    onLanguageCycle()
                }
                ToolPillChip(icon = KeyboardIcons.Resize, label = "Resize") {
                    toolsExpanded = false
                    onStartResize()
                }
                ToolPillChip(icon = KeyboardIcons.OneHanded, label = "1-Hand") {
                    onToggleOneHanded()
                }
                ToolPillChip(icon = KeyboardIcons.Mic, label = "Voice") {
                    onVoiceInput()
                }
                ToolPillChip(icon = KeyboardIcons.SettingsGear, label = "Settings") {
                    onOpenSettings()
                }
            }
            return@Row
        }

        // Compact Left Shortcut Icons (Emoji, Clipboard, D-Pad Edit)
        if (!hasActiveComposing) {
            IconButton(
                onClick = { onModeChange(KeyboardMode.EMOJI) },
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = KeyboardIcons.EmojiFace,
                    contentDescription = "Emoji picker",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            Box {
                IconButton(
                    onClick = { onModeChange(KeyboardMode.CLIPBOARD) },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = KeyboardIcons.Clipboard,
                        contentDescription = "Clipboard manager",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                }
                if (hasClipboardBadge) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
            }
            IconButton(
                onClick = { onModeChange(KeyboardMode.TEXT_EDIT) },
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = KeyboardIcons.CursorEdit,
                    contentDescription = "Text cursor & selection panel",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(19.dp)
                )
            }
            Spacer(
                modifier = Modifier
                    .width(1.dp)
                    .fillMaxHeight(0.55f)
                    .background(MaterialTheme.colorScheme.outlineVariant)
            )
        }

        // Quick-Paste Chip if user recently copied text and isn't mid-word
        if (!hasActiveComposing && quickPasteChipText != null) {
            Surface(
                onClick = { onQuickPasteClick(quickPasteChipText) },
                shape = StuffRadii.mediumShape,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                modifier = Modifier
                    .padding(horizontal = 6.dp)
                    .height(32.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = KeyboardIcons.Clipboard,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = quickPasteChipText,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 120.dp)
                    )
                    Icon(
                        imageVector = KeyboardIcons.Close,
                        contentDescription = "Dismiss clip",
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                        modifier = Modifier
                            .size(14.dp)
                            .clickable { onDismissQuickPaste() }
                    )
                }
            }
        }

        // Suggestions / Pinyin Candidates Area
        if (isPinyinMode && showSuggestions) {
            // Pre-edit pill when typing Pinyin
            if (pinyinPreEdit.isNotEmpty()) {
                Surface(
                    shape = StuffRadii.smallShape,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                    modifier = Modifier.padding(horizontal = 4.dp)
                ) {
                    Text(
                        text = pinyinPreEdit,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically
            ) {
                pinyinCandidates.take(16).forEachIndexed { idx, cand ->
                    Box(
                        modifier = Modifier
                            .clip(StuffRadii.smallShape)
                            .pointerInput(cand) {
                                detectTapGestures(
                                    onTap = { onPinyinCandidateClick(cand) },
                                    onLongPress = { onSuggestionLongClick(cand.text) }
                                )
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = cand.text,
                            color = if (idx == 0 && pinyinPreEdit.isNotEmpty()) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            fontSize = 16.sp,
                            fontWeight = if (idx == 0) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }

            if (pinyinPreEdit.isNotEmpty() && pinyinCandidates.size > 4) {
                IconButton(
                    onClick = onExpandPinyinCandidates,
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = KeyboardIcons.ChevronDown,
                        contentDescription = "More Chinese candidates",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        } else if (showSuggestions) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                suggestions.take(3).forEachIndexed { index, suggestion ->
                    val isAutoCommit = index == 0 && autoCommitTarget != null && suggestion == autoCommitTarget
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .padding(horizontal = 2.dp, vertical = 4.dp)
                            .clip(StuffRadii.smallShape)
                            .background(
                                if (isAutoCommit) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                else Color.Transparent
                            )
                            .pointerInput(suggestion, index) {
                                detectTapGestures(
                                    onTap = { onSuggestionClick(index, suggestion) },
                                    onLongPress = { onSuggestionLongClick(suggestion) }
                                )
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = suggestion,
                            color = if (isAutoCommit) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = if (index == 0) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                    if (index < suggestions.size - 1) {
                        Spacer(
                            modifier = Modifier
                                .width(1.dp)
                                .fillMaxHeight(0.45f)
                                .background(MaterialTheme.colorScheme.outlineVariant)
                        )
                    }
                }
                repeat((3 - suggestions.size).coerceAtLeast(0)) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        } else {
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isIncognito) "Incognito Mode" else activeLanguage.displayName,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    fontSize = 12.sp
                )
            }
        }

        // Right quick toggle: 中/英 pill in ZH_CN mode, or Voice Mic in other modes
        if (activeLanguage == LanguageMode.ZH_CN) {
            Surface(
                onClick = onToggleChineseAscii,
                shape = StuffRadii.smallShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .padding(start = 2.dp)
                    .height(30.dp)
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (chineseAsciiSubMode) "英" else "中",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        } else {
            IconButton(
                onClick = onVoiceInput,
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    imageVector = KeyboardIcons.Mic,
                    contentDescription = "Voice input",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun ToolPillChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = StuffRadii.mediumShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.height(32.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = label,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun InteractiveKeyCap(
    spec: KeySpec,
    keyHeightDp: Dp,
    fontSizeScale: Float = 1.0f,
    keyShape: KeyShapeOption,
    showBorders: Boolean,
    showShadows: Boolean,
    showSecondaryHints: Boolean,
    showPopup: Boolean,
    longPressMs: Int,
    rootOffset: Offset,
    alphaGridOffset: Offset = Offset.Zero,
    onRegisterCenter: ((Char, Offset) -> Unit)? = null,
    onRegisterRect: ((String, Rect) -> Unit)? = null,
    onPressFeedback: () -> Unit,
    onKeyCommit: (String) -> Unit,
    onPopupChange: (ActiveKeyPopup?) -> Unit,
    modifier: Modifier = Modifier
) {
    var isPressed by remember { mutableStateOf(false) }
    var keyRectInRoot by remember { mutableStateOf(Rect.Zero) }
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = tween(durationMillis = 50),
        label = "keyScale"
    )
    val scope = rememberCoroutineScope()

    val shape = RoundedCornerShape(keyShape.cornerDp.dp)
    val bgColor = when {
        isPressed -> MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
        !showBorders && keyShape == KeyShapeOption.FLAT_BORDERLESS -> Color.Transparent
        else -> MaterialTheme.colorScheme.surfaceContainerHighest
    }

    // Outer touch box fills 100% of slot width (zero dead gaps between keys!)
    Box(
        modifier = modifier
            .height(keyHeightDp)
            .semantics {
                contentDescription = spec.label
            }
            .onGloballyPositioned { coords ->
                val b = coords.boundsInRoot()
                val localRect = Rect(
                    left = b.left - rootOffset.x,
                    top = b.top - rootOffset.y,
                    right = b.right - rootOffset.x,
                    bottom = b.bottom - rootOffset.y
                )
                keyRectInRoot = localRect
                onRegisterRect?.invoke(spec.id, localRect)
                if (spec.label.length == 1) {
                    val ch = spec.label[0].lowercaseChar()
                    // Register exact root-window center so glide matching is immune to layout pass order
                    onRegisterCenter?.invoke(ch, b.center)
                }
            }
            .pointerInput(spec, longPressMs, showPopup) {
                val altSlotWidthPx = 38.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    isPressed = true
                    onPressFeedback() // Immediate pointer-down haptics + sound (<10ms feel!)

                    var showAlts = false
                    var selectedAltIdx = -1
                    if (showPopup) {
                        onPopupChange(
                            ActiveKeyPopup(
                                keySpec = spec,
                                anchorRect = keyRectInRoot,
                                showAlternates = false
                            )
                        )
                    }

                    val longPressJob: Job? = if (spec.longPressOptions.isNotEmpty()) {
                        scope.launch {
                            delay(longPressMs.toLong())
                            showAlts = true
                            selectedAltIdx = 0
                            onPopupChange(
                                ActiveKeyPopup(
                                    keySpec = spec,
                                    anchorRect = keyRectInRoot,
                                    showAlternates = true,
                                    selectedAltIndex = 0
                                )
                            )
                        }
                    } else null

                    var cancelled = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.isConsumed && !showAlts) {
                            cancelled = true
                            break
                        }
                        if (!change.pressed) break

                        if (showAlts && spec.longPressOptions.isNotEmpty()) {
                            val dx = change.position.x - down.position.x
                            val offsetIdx = (dx / altSlotWidthPx).roundToInt()
                            selectedAltIdx = offsetIdx.coerceIn(0, spec.longPressOptions.lastIndex)
                            onPopupChange(
                                ActiveKeyPopup(
                                    keySpec = spec,
                                    anchorRect = keyRectInRoot,
                                    showAlternates = true,
                                    selectedAltIndex = selectedAltIdx
                                )
                            )
                        } else {
                            // Cancel tap if finger drags far outside key bounds (and not into glide)
                            if (change.position.x < -30f || change.position.x > size.width + 30f ||
                                change.position.y < -45f || change.position.y > size.height + 45f
                            ) {
                                cancelled = true
                                break
                            }
                        }
                    }

                    longPressJob?.cancel()
                    isPressed = false
                    onPopupChange(null)

                    if (!cancelled) {
                        if (showAlts && selectedAltIdx in spec.longPressOptions.indices) {
                            onKeyCommit(spec.longPressOptions[selectedAltIdx])
                        } else {
                            onKeyCommit(spec.outputText)
                        }
                    }
                }
            }
            .padding(horizontal = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        // Inner visual keycap
        Box(
            modifier = Modifier
                .fillMaxSize()
                .scale(scale)
                .then(
                    if (showShadows && showBorders && !isPressed) {
                        Modifier.shadow(1.2.dp, shape, clip = false)
                    } else Modifier
                )
                .clip(shape)
                .background(bgColor)
                .then(
                    if (showBorders) {
                        Modifier.border(
                            width = 0.6.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                            shape = shape
                        )
                    } else Modifier
                ),
            contentAlignment = Alignment.Center
        ) {
            if (showSecondaryHints && spec.secondaryLabel != null) {
                Text(
                    text = spec.secondaryLabel,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                    fontSize = (9f * fontSizeScale).coerceIn(7.5f, 12f).sp,
                    lineHeight = (9f * fontSizeScale).coerceIn(7.5f, 12f).sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 2.dp, end = 3.5.dp)
                )
            }
            val mainSp = (18f * fontSizeScale).coerceIn(13f, 25f)
            Text(
                text = spec.label,
                color = if (isPressed) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface,
                fontSize = mainSp.sp,
                lineHeight = mainSp.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(top = if (showSecondaryHints && spec.secondaryLabel != null) 3.dp else 0.dp)
            )
        }
    }
}

@Composable
private fun KeyPreviewOverlay(
    popup: ActiveKeyPopup,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val options = popup.keySpec.longPressOptions
    val isTray = popup.showAlternates && options.isNotEmpty()

    val bubbleWidthDp = if (isTray) (options.size * 38 + 16).coerceAtLeast(56).dp else 52.dp
    val bubbleHeightDp = 52.dp

    val bubbleWidthPx = with(density) { bubbleWidthDp.toPx() }
    val bubbleHeightPx = with(density) { bubbleHeightDp.toPx() }

    val rawX = popup.anchorRect.center.x - bubbleWidthPx / 2f
    val rawY = (popup.anchorRect.top - bubbleHeightPx - with(density) { 6.dp.toPx() })
        .coerceAtLeast(with(density) { 2.dp.toPx() }) // Never clip above the top of the IME window!

    Box(
        modifier = modifier
            .offset {
                IntOffset(
                    x = rawX.roundToInt().coerceAtLeast(8),
                    y = rawY.roundToInt()
                )
            }
            .height(bubbleHeightDp)
            .widthIn(min = 52.dp)
            .shadow(6.dp, StuffRadii.mediumShape)
            .clip(StuffRadii.mediumShape)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.22f))
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f), StuffRadii.mediumShape)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        if (isTray) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                options.forEachIndexed { idx, opt ->
                    val selected = idx == popup.selectedAltIndex
                    Box(
                        modifier = Modifier
                            .size(width = 34.dp, height = 38.dp)
                            .clip(StuffRadii.smallShape)
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = opt,
                            color = if (selected) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            fontSize = if (opt.length > 2) 12.sp else 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        } else {
            Text(
                text = popup.keySpec.label,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun ShiftKeyButton(
    shiftState: Int,
    keyHeightDp: Dp,
    keyShape: KeyShapeOption,
    showBorders: Boolean,
    showShadows: Boolean,
    onPressFeedback: () -> Unit,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(keyShape.cornerDp.dp)
    val active = shiftState > 0
    val bgColor = if (active) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val iconColor = if (active) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    Box(
        modifier = modifier
            .height(keyHeightDp)
            .then(if (showShadows && showBorders) Modifier.shadow(1.dp, shape) else Modifier)
            .clip(shape)
            .background(bgColor)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = { onPressFeedback() },
                    onTap = { onTap() },
                    onLongPress = { onLongPress() }
                )
            }
            .semantics {
                contentDescription = when (shiftState) {
                    2 -> "Caps Lock active"
                    1 -> "Shift active"
                    else -> "Shift"
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = when (shiftState) {
                2 -> KeyboardIcons.CapsLock
                1 -> KeyboardIcons.ShiftFilled
                else -> KeyboardIcons.ShiftOutline
            },
            contentDescription = null,
            tint = iconColor,
            modifier = Modifier.size(21.dp)
        )
    }
}

@Composable
private fun BackspaceKeyButton(
    keyHeightDp: Dp,
    keyShape: KeyShapeOption,
    showBorders: Boolean,
    showShadows: Boolean,
    longPressMs: Int,
    swipeToDelete: Boolean,
    onPressFeedback: () -> Unit,
    onSubtleTick: () -> Unit,
    onDeleteChar: () -> Unit,
    onDeleteWord: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isPressed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val shape = RoundedCornerShape(keyShape.cornerDp.dp)
    val bgColor = if (isPressed) {
        MaterialTheme.colorScheme.error.copy(alpha = 0.18f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }

    Box(
        modifier = modifier
            .height(keyHeightDp)
            .then(if (showShadows && showBorders) Modifier.shadow(1.dp, shape) else Modifier)
            .clip(shape)
            .background(bgColor)
            .semantics { contentDescription = "Backspace" }
            .pointerInput(longPressMs, swipeToDelete) {
                val wordStepPx = 28.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    isPressed = true
                    onPressFeedback()
                    onDeleteChar()

                    var swipedWords = 0
                    var dragAccumX = 0f

                    val repeatJob = scope.launch {
                        delay(longPressMs.toLong())
                        var ticks = 0
                        while (true) {
                            if (swipedWords == 0) {
                                if (ticks < 10) {
                                    onDeleteChar()
                                    delay(48)
                                } else {
                                    onDeleteWord()
                                    onSubtleTick()
                                    delay(95)
                                }
                                ticks++
                            } else {
                                delay(60)
                            }
                        }
                    }

                    var lastX = down.position.x
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break

                        val dx = change.position.x - lastX
                        lastX = change.position.x
                        if (swipeToDelete) {
                            dragAccumX += dx
                            if (dragAccumX <= -wordStepPx) {
                                swipedWords++
                                dragAccumX = 0f
                                onSubtleTick()
                                onDeleteWord()
                            }
                        }
                    }

                    repeatJob.cancel()
                    isPressed = false
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = KeyboardIcons.Backspace,
            contentDescription = null,
            tint = if (isPressed) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            modifier = Modifier.size(21.dp)
        )
    }
}

@Composable
private fun ModifierKeyButton(
    label: String,
    contentDesc: String,
    keyHeightDp: Dp,
    keyShape: KeyShapeOption,
    showBorders: Boolean,
    showShadows: Boolean,
    onPressFeedback: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(keyShape.cornerDp.dp)
    Box(
        modifier = modifier
            .height(keyHeightDp)
            .then(if (showShadows && showBorders) Modifier.shadow(1.dp, shape) else Modifier)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .pointerInput(label) {
                detectTapGestures(
                    onPress = { onPressFeedback() },
                    onTap = { onClick() }
                )
            }
            .semantics { contentDescription = contentDesc },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun BottomControlRow(
    activeLanguage: LanguageMode,
    chineseAsciiSubMode: Boolean,
    keyLayer: KeyLayer,
    variation: InputVariationMode,
    actionType: ImeActionType,
    keyHeightDp: Dp,
    fontSizeScale: Float,
    keyShape: KeyShapeOption,
    showBorders: Boolean,
    showShadows: Boolean,
    showPopups: Boolean,
    longPressMs: Int,
    spacebarCursorControl: Boolean,
    rootOffset: Offset,
    alphaGridOffset: Offset,
    onPressFeedback: () -> Unit,
    onSubtleTick: () -> Unit,
    onLayerToggle: () -> Unit,
    onLanguageCycle: () -> Unit,
    onLanguageLongPress: () -> Unit,
    onCharacterInput: (String) -> Unit,
    onSpaceTap: () -> Unit,
    onCursorTrackStart: () -> Unit,
    onCursorMove: (Int) -> Unit,
    onCursorTrackEnd: () -> Unit,
    onEnterTap: () -> Unit,
    onPopupChange: (ActiveKeyPopup?) -> Unit
) {
    val shape = RoundedCornerShape(keyShape.cornerDp.dp)
    val leftPunctChar = when (variation) {
        InputVariationMode.EMAIL -> "@"
        InputVariationMode.URL -> "/"
        else -> if (activeLanguage == LanguageMode.ZH_CN && !chineseAsciiSubMode) "，" else ","
    }
    val rightPeriodChar = if (activeLanguage == LanguageMode.ZH_CN && !chineseAsciiSubMode &&
        variation != InputVariationMode.EMAIL && variation != InputVariationMode.URL
    ) "。" else "."

    val periodSpec = remember(activeLanguage, chineseAsciiSubMode, variation) {
        KeySpec(
            id = "key_period",
            label = rightPeriodChar,
            outputText = ".",
            secondaryLabel = "?",
            longPressOptions = KeyboardLayoutData.getPeriodLongPressOptions(activeLanguage, variation)
        )
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 1. ?123 / ABC Toggle
        ModifierKeyButton(
            label = if (keyLayer == KeyLayer.ALPHA) "?123" else "ABC",
            contentDesc = "Toggle symbols and numbers",
            keyHeightDp = keyHeightDp,
            keyShape = keyShape,
            showBorders = showBorders,
            showShadows = showShadows,
            onPressFeedback = onPressFeedback,
            onClick = onLayerToggle,
            modifier = Modifier.weight(1.35f)
        )

        // 2. Language Switcher Key (EN / 中 / 한)
        Box(
            modifier = Modifier
                .weight(1.1f)
                .height(keyHeightDp)
                .then(if (showShadows && showBorders) Modifier.shadow(1.dp, shape) else Modifier)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = { onPressFeedback() },
                        onTap = { onLanguageCycle() },
                        onLongPress = { onLanguageLongPress() }
                    )
                }
                .semantics { contentDescription = "Switch language (${activeLanguage.displayName})" },
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Icon(
                    imageVector = KeyboardIcons.Globe,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = activeLanguage.shortBadge,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // 3. Left Punctuation Key (Comma / @ / Slash)
        InteractiveKeyCap(
            spec = KeySpec(
                id = "key_left_punct",
                label = leftPunctChar,
                outputText = leftPunctChar,
                longPressOptions = listOf(",", "@", "/", "'", "\"", ";")
            ),
            keyHeightDp = keyHeightDp,
            fontSizeScale = fontSizeScale,
            keyShape = keyShape,
            showBorders = showBorders,
            showShadows = showShadows,
            showSecondaryHints = false,
            showPopup = showPopups,
            longPressMs = longPressMs,
            rootOffset = rootOffset,
            alphaGridOffset = alphaGridOffset,
            onPressFeedback = onPressFeedback,
            onKeyCommit = onCharacterInput,
            onPopupChange = onPopupChange,
            modifier = Modifier.weight(0.95f)
        )

        // 4. Spacebar with Rock-Solid Trackpad Cursor Gliding (immediate slide OR hold-then-slide)
        var isSpacePressed by remember { mutableStateOf(false) }
        var isScrubbingCursor by remember { mutableStateOf(false) }
        val spaceScope = rememberCoroutineScope()
        Box(
            modifier = Modifier
                .weight(4.2f)
                .height(keyHeightDp)
                .then(if (showShadows && showBorders) Modifier.shadow(1.2.dp, shape) else Modifier)
                .clip(shape)
                .background(
                    if (isSpacePressed) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                    else MaterialTheme.colorScheme.surfaceContainerHighest
                )
                .then(
                    if (showBorders) {
                        Modifier.border(
                            0.6.dp,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                            shape
                        )
                    } else Modifier
                )
                .semantics { contentDescription = "Space (${activeLanguage.displayName})" }
                .pointerInput(spacebarCursorControl) {
                    val startSlopPx = 10.dp.toPx()
                    val stepPx = 13.dp.toPx()
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        isSpacePressed = true
                        isScrubbingCursor = false
                        onPressFeedback()

                        var totalDx = 0f
                        var stepAccum = 0f
                        var lastX = down.position.x
                        var trackStarted = false

                        fun enterScrubMode() {
                            if (!trackStarted) {
                                trackStarted = true
                                isScrubbingCursor = true
                                stepAccum = 0f
                                onCursorTrackStart()
                                onSubtleTick()
                            }
                        }

                        // Holding spacebar still for 240ms also arms cursor trackpad mode reliably
                        val holdJob = if (spacebarCursorControl) {
                            spaceScope.launch {
                                delay(240L)
                                enterScrubMode()
                            }
                        } else null

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break

                            val dx = change.position.x - lastX
                            lastX = change.position.x
                            totalDx += dx

                            if (spacebarCursorControl) {
                                if (!trackStarted && abs(totalDx) > startSlopPx) {
                                    holdJob?.cancel()
                                    enterScrubMode()
                                }
                                if (trackStarted) {
                                    change.consume()
                                    stepAccum += dx
                                    while (abs(stepAccum) >= stepPx) {
                                        val dir = if (stepAccum > 0) 1 else -1
                                        onCursorMove(dir)
                                        onSubtleTick()
                                        stepAccum -= dir * stepPx
                                    }
                                }
                            }
                        }

                        holdJob?.cancel()
                        val wasScrub = trackStarted
                        isSpacePressed = false
                        isScrubbingCursor = false
                        if (wasScrub) {
                            onCursorTrackEnd()
                        } else {
                            onSpaceTap()
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (isScrubbingCursor) {
                    Text(
                        text = "◀  Cursor  ▶",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                } else {
                    Text(
                        text = if (activeLanguage == LanguageMode.ZH_CN && chineseAsciiSubMode) {
                            "English (CN)"
                        } else {
                            activeLanguage.spacebarLabel
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // 5. Right Period Key (with long-press quick punctuation fan + .com)
        InteractiveKeyCap(
            spec = periodSpec,
            keyHeightDp = keyHeightDp,
            fontSizeScale = fontSizeScale,
            keyShape = keyShape,
            showBorders = showBorders,
            showShadows = showShadows,
            showSecondaryHints = true,
            showPopup = showPopups,
            longPressMs = longPressMs,
            rootOffset = rootOffset,
            alphaGridOffset = alphaGridOffset,
            onPressFeedback = onPressFeedback,
            onKeyCommit = onCharacterInput,
            onPopupChange = onPopupChange,
            modifier = Modifier.weight(0.95f)
        )

        // 6. Primary Action / Enter Key (Search, Send, Next, Done, Go, Return)
        ActionEnterButton(
            actionType = actionType,
            keyHeightDp = keyHeightDp,
            keyShape = keyShape,
            showShadows = showShadows,
            onPressFeedback = onPressFeedback,
            onClick = onEnterTap,
            modifier = Modifier.weight(1.45f)
        )
    }
}

@Composable
private fun ActionEnterButton(
    actionType: ImeActionType,
    keyHeightDp: Dp,
    keyShape: KeyShapeOption,
    showShadows: Boolean,
    onPressFeedback: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pillCorner = maxOf(keyShape.cornerDp, 18).dp
    val shape = RoundedCornerShape(pillCorner)
    Box(
        modifier = modifier
            .height(keyHeightDp)
            .then(if (showShadows) Modifier.shadow(1.5.dp, shape) else Modifier)
            .clip(shape)
            .background(MaterialTheme.colorScheme.primary)
            .pointerInput(actionType) {
                detectTapGestures(
                    onPress = { onPressFeedback() },
                    onTap = { onClick() }
                )
            }
            .semantics { contentDescription = actionType.label },
        contentAlignment = Alignment.Center
    ) {
        val icon = when (actionType) {
            ImeActionType.SEARCH -> KeyboardIcons.Search
            ImeActionType.SEND -> KeyboardIcons.Send
            ImeActionType.DONE -> KeyboardIcons.CheckDone
            ImeActionType.NEXT, ImeActionType.GO -> KeyboardIcons.ArrowForward
            ImeActionType.PREVIOUS -> KeyboardIcons.ArrowBack
            ImeActionType.ENTER -> KeyboardIcons.EnterReturn
        }
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(21.dp)
        )
    }
}

@Composable
private fun PadGrid(
    rows: List<List<KeySpec>>,
    keyHeightDp: Dp,
    keyShape: KeyShapeOption,
    showBorders: Boolean,
    showShadows: Boolean,
    actionType: ImeActionType,
    onPressFeedback: () -> Unit,
    onCharacterInput: (String) -> Unit,
    onBackspaceTap: () -> Unit,
    onEnterTap: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        rows.forEach { row ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                row.forEach { spec ->
                    when (spec.outputText) {
                        "BACKSPACE" -> {
                            BackspaceKeyButton(
                                keyHeightDp = keyHeightDp,
                                keyShape = keyShape,
                                showBorders = showBorders,
                                showShadows = showShadows,
                                longPressMs = 260,
                                swipeToDelete = false,
                                onPressFeedback = onPressFeedback,
                                onSubtleTick = {},
                                onDeleteChar = onBackspaceTap,
                                onDeleteWord = onBackspaceTap,
                                modifier = Modifier
                                    .weight(spec.weight)
                                    .fillMaxHeight()
                            )
                        }
                        "ENTER" -> {
                            ActionEnterButton(
                                actionType = actionType,
                                keyHeightDp = keyHeightDp,
                                keyShape = keyShape,
                                showShadows = showShadows,
                                onPressFeedback = onPressFeedback,
                                onClick = onEnterTap,
                                modifier = Modifier
                                    .weight(spec.weight)
                                    .fillMaxHeight()
                            )
                        }
                        else -> {
                            val shape = RoundedCornerShape(keyShape.cornerDp.dp)
                            val bg = if (spec.isModifier) {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            }
                            Box(
                                modifier = Modifier
                                    .weight(spec.weight)
                                    .fillMaxHeight()
                                    .clip(shape)
                                    .background(bg)
                                    .pointerInput(spec) {
                                        detectTapGestures(
                                            onPress = { onPressFeedback() },
                                            onTap = { onCharacterInput(spec.outputText) },
                                            onLongPress = {
                                                val alt = spec.longPressOptions.firstOrNull()
                                                if (alt != null) onCharacterInput(alt)
                                            }
                                        )
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        text = spec.label,
                                        fontSize = 22.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    if (!spec.secondaryLabel.isNullOrBlank()) {
                                        Text(
                                            text = spec.secondaryLabel,
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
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

@Composable
private fun ExpandedPinyinCandidatePanel(
    preEdit: String,
    candidates: List<PinyinEngine.Candidate>,
    onCandidateClick: (PinyinEngine.Candidate) -> Unit,
    onBackspace: () -> Unit,
    onCollapse: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .clip(StuffRadii.mediumShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = preEdit.ifEmpty { "候选词 (Candidates)" },
                color = MaterialTheme.colorScheme.primary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
            IconButton(onClick = onCollapse, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = KeyboardIcons.ChevronUp,
                    contentDescription = "Collapse candidates",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        LazyVerticalGrid(
            columns = GridCells.Adaptive(72.dp),
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(candidates) { cand ->
                Surface(
                    onClick = { onCandidateClick(cand) },
                    shape = StuffRadii.smallShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.height(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = cand.text,
                            fontSize = 17.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            FilledTonalButton(onClick = onCollapse) {
                Text("返回键盘 (ABC)")
            }
            FilledTonalButton(onClick = onBackspace) {
                Icon(
                    imageVector = KeyboardIcons.Backspace,
                    contentDescription = "Backspace",
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
fun EmojiPickerPanel(
    recentEmojis: List<String>,
    onEmojiCommit: (String) -> Unit,
    onBackspace: () -> Unit,
    onBackToKeyboard: () -> Unit
) {
    val allCategories = remember(recentEmojis) {
        if (recentEmojis.isNotEmpty()) {
            listOf("Recents" to recentEmojis) + EmojiData.categories
        } else {
            EmojiData.categories
        }
    }
    var selectedCategory by remember { mutableStateOf(allCategories.first().first) }
    var searchQuery by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var skinToneTarget by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(horizontal = 6.dp, vertical = 4.dp)
    ) {
        // Top Header: Category Tabs or Inline Search Query Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    isSearching = !isSearching
                    if (!isSearching) searchQuery = ""
                },
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = if (isSearching) KeyboardIcons.Close else KeyboardIcons.Search,
                    contentDescription = "Search emojis",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }

            if (isSearching) {
                // Inline search filter chips so we never steal IME focus with an EditText
                val quickTags = listOf("smile", "love", "laugh", "cry", "fire", "party", "thumbs", "food", "cat", "dog", "flag")
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    quickTags.forEach { tag ->
                        FilterChip(
                            selected = searchQuery == tag,
                            onClick = { searchQuery = if (searchQuery == tag) "" else tag },
                            label = { Text(tag, fontSize = 12.sp) },
                            modifier = Modifier.height(30.dp)
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    allCategories.forEach { (catName, _) ->
                        val selected = selectedCategory == catName
                        Surface(
                            onClick = { selectedCategory = catName },
                            shape = StuffRadii.mediumShape,
                            color = if (selected) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                            } else {
                                Color.Transparent
                            }
                        ) {
                            Text(
                                text = catName,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }
        }

        // Skin Tone Selector Bar if user long-pressed a gesture emoji
        val targetBase = skinToneTarget
        if (targetBase != null) {
            Surface(
                shape = StuffRadii.mediumShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    EmojiData.skinToneModifiers.forEach { (mod, _) ->
                        val variant = EmojiData.applySkinTone(targetBase, mod)
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .clickable {
                                    onEmojiCommit(variant)
                                    skinToneTarget = null
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(text = variant, fontSize = 22.sp)
                        }
                    }
                    IconButton(onClick = { skinToneTarget = null }, modifier = Modifier.size(28.dp)) {
                        Icon(
                            imageVector = KeyboardIcons.Close,
                            contentDescription = "Close skin tone selector",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        val itemsToDisplay = remember(isSearching, searchQuery, selectedCategory, allCategories) {
            if (isSearching && searchQuery.isNotEmpty()) {
                EmojiData.search(searchQuery)
            } else {
                allCategories.find { it.first == selectedCategory }?.second
                    ?: allCategories.first().second
            }
        }

        val isKaomoji = !isSearching && selectedCategory == "Kaomoji"

        LazyVerticalGrid(
            columns = if (isKaomoji) GridCells.Adaptive(115.dp) else GridCells.Adaptive(44.dp),
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(itemsToDisplay) { item ->
                Box(
                    modifier = Modifier
                        .height(42.dp)
                        .clip(StuffRadii.smallShape)
                        .background(
                            if (isKaomoji) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent
                        )
                        .pointerInput(item) {
                            detectTapGestures(
                                onTap = { onEmojiCommit(item) },
                                onLongPress = {
                                    if (EmojiData.supportsSkinTone(item)) {
                                        skinToneTarget = item
                                    } else {
                                        onEmojiCommit(item)
                                    }
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = item,
                        fontSize = if (isKaomoji) 13.sp else 24.sp,
                        maxLines = 1,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // Bottom Persistent Control Bar (ABC + Backspace)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .padding(top = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalButton(
                onClick = onBackToKeyboard,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                modifier = Modifier.height(36.dp)
            ) {
                Text("ABC", fontWeight = FontWeight.Bold)
            }

            Text(
                text = if (isKaomoji) "Tap to insert Kaomoji" else "Long-press hand emojis for skin tones",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
            )

            FilledTonalIconButton(
                onClick = onBackspace,
                modifier = Modifier.size(width = 52.dp, height = 36.dp)
            ) {
                Icon(
                    imageVector = KeyboardIcons.Backspace,
                    contentDescription = "Backspace",
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}

@Composable
fun ClipboardPanel(
    history: List<String>,
    pinned: List<String>,
    onPasteClip: (String) -> Unit,
    onTogglePin: (String) -> Unit,
    onDeleteClip: (String) -> Unit,
    onClearUnpinned: () -> Unit,
    onBackToKeyboard: () -> Unit
) {
    val combined = remember(history, pinned) {
        val pinSet = pinned.toSet()
        val unpinned = history.filter { it !in pinSet }
        pinned.map { it to true } + unpinned.map { it to false }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onBackToKeyboard,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    modifier = Modifier.height(34.dp)
                ) {
                    Text("ABC", fontWeight = FontWeight.Bold)
                }
                Text(
                    text = "Clipboard (${combined.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            if (combined.any { !it.second }) {
                TextButton(onClick = onClearUnpinned) {
                    Text("Clear Unpinned", fontSize = 12.sp)
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        if (combined.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Copied text clips will appear here.\nSensitive passwords are automatically excluded.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(combined, key = { it.first }) { (clipText, isPinned) ->
                    Surface(
                        onClick = { onPasteClip(clipText) },
                        shape = StuffRadii.mediumShape,
                        color = if (isPinned) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = clipText,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 14.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { onTogglePin(clipText) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = KeyboardIcons.Pin,
                                    contentDescription = if (isPinned) "Unpin clip" else "Pin clip",
                                    tint = if (isPinned) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                    },
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            IconButton(
                                onClick = { onDeleteClip(clipText) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = KeyboardIcons.TrashDelete,
                                    contentDescription = "Delete clip",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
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

@Composable
fun TextEditingDPadPanel(
    onMoveLeft: (Boolean) -> Unit,
    onMoveRight: (Boolean) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onJumpStart: () -> Unit,
    onJumpEnd: () -> Unit,
    onSelectAll: () -> Unit,
    onCopy: () -> Unit,
    onCut: () -> Unit,
    onPaste: () -> Unit,
    onBackspace: () -> Unit,
    onBackToKeyboard: () -> Unit
) {
    var selectActive by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalButton(
                onClick = onBackToKeyboard,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                modifier = Modifier.height(34.dp)
            ) {
                Text("ABC", fontWeight = FontWeight.Bold)
            }
            Text(
                text = "Text Navigation & Selection",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            FilledTonalIconButton(
                onClick = onBackspace,
                modifier = Modifier.size(width = 48.dp, height = 34.dp)
            ) {
                Icon(
                    imageVector = KeyboardIcons.Backspace,
                    contentDescription = "Backspace",
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Left Action Column
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                EditActionPill("Select All", Modifier.weight(1f), onClick = onSelectAll)
                EditActionPill("Copy", Modifier.weight(1f), onClick = onCopy)
                EditActionPill("Cut", Modifier.weight(1f), onClick = onCut)
                EditActionPill("Paste", Modifier.weight(1f), onClick = onPaste)
            }

            // Center 4-Way D-Pad + Select Lock
            Column(
                modifier = Modifier
                    .weight(1.6f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    EditActionPill("Home", Modifier.weight(1f), onClick = onJumpStart)
                    DPadArrowButton(KeyboardIcons.ArrowUp, "Move up", Modifier.weight(1f), onClick = onMoveUp)
                    EditActionPill("End", Modifier.weight(1f), onClick = onJumpEnd)
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DPadArrowButton(
                        icon = KeyboardIcons.ArrowBack,
                        contentDesc = "Move left",
                        modifier = Modifier.weight(1f),
                        onClick = { onMoveLeft(selectActive) }
                    )
                    Surface(
                        onClick = { selectActive = !selectActive },
                        shape = StuffRadii.mediumShape,
                        color = if (selectActive) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = if (selectActive) "SELECT ON" else "Select",
                                color = if (selectActive) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    DPadArrowButton(
                        icon = KeyboardIcons.ArrowForward,
                        contentDesc = "Move right",
                        modifier = Modifier.weight(1f),
                        onClick = { onMoveRight(selectActive) }
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Spacer(modifier = Modifier.weight(1f))
                    DPadArrowButton(KeyboardIcons.ArrowDown, "Move down", Modifier.weight(1f), onClick = onMoveDown)
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun EditActionPill(
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = StuffRadii.mediumShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = modifier
            .fillMaxWidth()
            .fillMaxHeight()
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun DPadArrowButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDesc: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = StuffRadii.mediumShape,
        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
        modifier = modifier.fillMaxHeight()
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDesc,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun LiveResizeOverlay(
    heightScale: Float,
    leftInsetDp: Int,
    rightInsetDp: Int,
    bottomPaddingDp: Int,
    onHeightScaleChange: (Float) -> Unit,
    onLeftInsetChange: (Int) -> Unit,
    onRightInsetChange: (Int) -> Unit,
    onBottomPaddingChange: (Int) -> Unit,
    onReset: () -> Unit,
    onDone: () -> Unit
) {
    val density = LocalDensity.current
    val currentHeight by rememberUpdatedState(heightScale)
    val currentLeft by rememberUpdatedState(leftInsetDp)
    val currentRight by rememberUpdatedState(rightInsetDp)
    val currentBottom by rememberUpdatedState(bottomPaddingDp)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(40f)
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.28f))
            .border(2.5.dp, MaterialTheme.colorScheme.primary, StuffRadii.mediumShape)
    ) {
        // Top Handle: Drag UP to stretch taller, DOWN to squeeze shorter
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 2.dp)
                .size(width = 76.dp, height = 26.dp)
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        val deltaScale = -dragAmount.y / with(density) { 260.dp.toPx() }
                        onHeightScaleChange((currentHeight + deltaScale).coerceIn(0.75f, 1.40f))
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(width = 48.dp, height = 8.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
            )
        }

        // Bottom Handle: Drag UP to lift keyboard, DOWN to lower keyboard
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 2.dp)
                .size(width = 76.dp, height = 26.dp)
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        val deltaDp = (-dragAmount.y / density.density).roundToInt()
                        if (deltaDp != 0) {
                            onBottomPaddingChange((currentBottom + deltaDp).coerceIn(0, 96))
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(width = 48.dp, height = 8.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
            )
        }

        // Left Handle: Drag RIGHT to squeeze inward, LEFT to stretch outward
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 2.dp)
                .size(width = 26.dp, height = 76.dp)
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        val deltaDp = (dragAmount.x / density.density).roundToInt()
                        if (deltaDp != 0) {
                            onLeftInsetChange((currentLeft + deltaDp).coerceIn(0, 110))
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(width = 8.dp, height = 48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
            )
        }

        // Right Handle: Drag LEFT to squeeze inward, RIGHT to stretch outward
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 2.dp)
                .size(width = 26.dp, height = 76.dp)
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        val deltaDp = (-dragAmount.x / density.density).roundToInt()
                        if (deltaDp != 0) {
                            onRightInsetChange((currentRight + deltaDp).coerceIn(0, 110))
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(width = 8.dp, height = 48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
            )
        }

        // Center Controls (Live Readout + Reset + Done)
        Surface(
            shape = StuffRadii.largeShape,
            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.96f),
            shadowElevation = 6.dp,
            modifier = Modifier.align(Alignment.Center)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Drag handles to stretch or squeeze",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "H ${(heightScale * 100).roundToInt()}% · L ${leftInsetDp}dp · R ${rightInsetDp}dp · B ${bottomPaddingDp}dp",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilledTonalButton(
                        onClick = onReset,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Icon(KeyboardIcons.Reset, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Reset", fontSize = 12.sp)
                    }
                    Button(
                        onClick = onDone,
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Icon(KeyboardIcons.CheckDone, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Done", fontSize = 12.sp)
                    }
                }
            }
        }
    }
}
