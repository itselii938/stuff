package com.eli.translate

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapHoriz
import android.widget.Toast
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.zIndex
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.eli.translate.ui.theme.TranslateTheme
import com.google.mlkit.nl.translate.TranslateLanguage
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

open class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TranslateTheme {
                val navController = rememberNavController()
                val viewModel: MainViewModel = viewModel()
                
                NavHost(
                    navController = navController,
                    startDestination = "main",
                    enterTransition = { slideInHorizontally(initialOffsetX = { it }, animationSpec = tween(300)) },
                    exitTransition = { slideOutHorizontally(targetOffsetX = { -it }, animationSpec = tween(300)) },
                    popEnterTransition = { slideInHorizontally(initialOffsetX = { -it }, animationSpec = tween(300)) },
                    popExitTransition = { slideOutHorizontally(targetOffsetX = { it }, animationSpec = tween(300)) }
                ) {
                    composable("main") {
                        TranslatorApp(viewModel, navController)
                    }
                    composable(
                        "language_selection/{isSource}",
                        enterTransition = { slideInHorizontally(initialOffsetX = { it }, animationSpec = tween(300)) },
                        exitTransition = { slideOutHorizontally(targetOffsetX = { it }, animationSpec = tween(300)) },
                        popEnterTransition = { slideInHorizontally(initialOffsetX = { -it }, animationSpec = tween(300)) },
                        popExitTransition = { slideOutHorizontally(targetOffsetX = { it }, animationSpec = tween(300)) }
                    ) { backStackEntry ->
                        val isSource = backStackEntry.arguments?.getString("isSource")?.toBoolean() ?: true
                        LanguageSelectionScreen(viewModel, navController, isSource)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TranslatorApp(viewModel: MainViewModel, navController: NavHostController) {
    val uiState by viewModel.uiState.collectAsState()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .padding(horizontal = 20.dp)
                .padding(top = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                "Translate",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold
            )

            LanguageSelectionRow(
                sourceLang = uiState.sourceLang,
                targetLang = uiState.targetLang,
                onSelectClick = { isSource ->
                    navController.navigate("language_selection/$isSource")
                },
                onSwapClick = { viewModel.swapLanguages() }
            )

            TextField(
                value = uiState.sourceText,
                onValueChange = viewModel::onSourceTextChange,
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Type or paste text", color = MaterialTheme.colorScheme.onSurfaceVariant) },
                trailingIcon = {
                    if (uiState.sourceText.isNotEmpty()) {
                        IconButton(onClick = { viewModel.onSourceTextChange("") }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear text")
                        }
                    }
                },
                minLines = 4,
                shape = RoundedCornerShape(24.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent
                )
            )

            if (uiState.isTranslating) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(2.dp))
                )
            }

            if (uiState.translatedText.isNotEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    Column(modifier = Modifier.padding(start = 20.dp, end = 8.dp, top = 14.dp, bottom = 18.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                getLanguageName(uiState.targetLang),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = {
                                clipboard.setText(AnnotatedString(uiState.translatedText))
                                Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                            }) {
                                Icon(
                                    Icons.Default.ContentCopy,
                                    contentDescription = "Copy translation",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Text(
                            text = uiState.translatedText,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        uiState.romanization?.let { romanized ->
                            Spacer(Modifier.height(6.dp))
                            Text(
                                romanized,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else if (uiState.sourceText.isBlank()) {
                Text(
                    "Translation appears as you type",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.weight(1f))
        }
    }

    if (uiState.showProgressPopup) {
        DownloadProgressPopup(
            percent = uiState.progressPercent
        )
    }

    if (uiState.showDownloadRequiredPopup) {
        DownloadRequiredPopup(
            language = uiState.languagePendingDownload ?: "",
            onConfirm = viewModel::onConfirmDownload,
            onCancel = viewModel::onCancelDownload
        )
    }
}

@Composable
fun LanguageSelectionScreen(
    viewModel: MainViewModel,
    navController: NavHostController,
    isSource: Boolean
) {
    val uiState by viewModel.uiState.collectAsState()
    var searchQuery by remember { mutableStateOf("") }
    val allLanguages = remember { TranslateLanguage.getAllLanguages() }
    val filteredLanguages = remember(searchQuery, allLanguages) {
        val q = searchQuery.trim()
        if (q.isEmpty()) allLanguages
        else allLanguages.filter { getLanguageName(it).contains(q, ignoreCase = true) || it.contains(q, ignoreCase = true) }
    }
    val pinnedLanguages = remember(uiState.pinnedLanguages, filteredLanguages) {
        uiState.pinnedLanguages.filter { it in filteredLanguages }
    }
    val regularLanguages = remember(pinnedLanguages, filteredLanguages) {
        filteredLanguages.filterNot { pinnedLanguages.contains(it) }
    }
    
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    
    // Drag-and-drop state for pinned section
    var draggingItemIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffset by remember { mutableStateOf(0f) }

    Scaffold(
        topBar = {
            @OptIn(ExperimentalMaterial3Api::class)
            CenterAlignedTopAppBar(
                title = { 
                    Text(
                        if (isSource) "Select Source" else "Select Target",
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold)
                    ) 
                },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search languages...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear")
                        }
                    }
                },
                singleLine = true,
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (pinnedLanguages.isNotEmpty()) {
                    item {
                        Text(
                            "Pinned",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                    itemsIndexed(pinnedLanguages, key = { _, lang -> "pinned_$lang" }) { index, langCode ->
                        val isDragging = draggingItemIndex == index
                        val verticalOffset = if (isDragging) dragOffset else 0f
                        
                        DraggableLanguageItem(
                            langCode = langCode,
                            isPinned = true,
                            onTogglePin = { viewModel.togglePin(it) },
                            onSelect = {
                                viewModel.onLanguageSelected(langCode, isSource)
                                navController.popBackStack()
                            },
                            modifier = Modifier
                                .zIndex(if (isDragging) 1f else 0f)
                                .graphicsLayer { translationY = verticalOffset }
                                .pointerInput(Unit) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { draggingItemIndex = index },
                                        onDragEnd = { draggingItemIndex = null; dragOffset = 0f },
                                        onDragCancel = { draggingItemIndex = null; dragOffset = 0f },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            dragOffset += dragAmount.y
                                            
                                            // Basic reorder logic based on threshold
                                            val threshold = 50f
                                            if (dragOffset > threshold && index < pinnedLanguages.size - 1) {
                                                viewModel.reorderPinnedLanguages(index, index + 1)
                                                draggingItemIndex = index + 1
                                                dragOffset -= threshold * 1.5f // Adjust for item height
                                            } else if (dragOffset < -threshold && index > 0) {
                                                viewModel.reorderPinnedLanguages(index, index - 1)
                                                draggingItemIndex = index - 1
                                                dragOffset += threshold * 1.5f
                                            }
                                        }
                                    )
                                }
                        )
                    }
                }

                item {
                    Text(
                        "All Languages",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                }

                itemsIndexed(regularLanguages, key = { _, lang -> "regular_$lang" }) { _, langCode ->
                    DraggableLanguageItem(
                        langCode = langCode,
                        isPinned = false,
                        onTogglePin = { viewModel.togglePin(it) },
                        onSelect = {
                            viewModel.onLanguageSelected(langCode, isSource)
                            navController.popBackStack()
                        }
                    )
                }
                
                item { Spacer(modifier = Modifier.height(64.dp)) }
            }

            // Fade overlays
            val fadeBrush = Brush.verticalGradient(
                0f to MaterialTheme.colorScheme.background,
                1f to Color.Transparent
            )
            val bottomFadeBrush = Brush.verticalGradient(
                0f to Color.Transparent,
                1f to MaterialTheme.colorScheme.background
            )

            Box(modifier = Modifier.fillMaxWidth().height(60.dp).background(fadeBrush).align(Alignment.TopCenter))
            Box(modifier = Modifier.fillMaxWidth().height(60.dp).background(bottomFadeBrush).align(Alignment.BottomCenter))
        }
        }
    }
}

enum class DragValue { Resting, Revealed }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DraggableLanguageItem(
    langCode: String,
    isPinned: Boolean,
    onTogglePin: (String) -> Unit,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val anchorWidth = 80.dp
    val anchorWidthPx = with(density) { anchorWidth.toPx() }
    val scope = rememberCoroutineScope()

    val state = remember {
        AnchoredDraggableState(
            initialValue = DragValue.Resting,
            positionalThreshold = { distance -> distance * 0.5f },
            velocityThreshold = { with(density) { 100.dp.toPx() } },
            snapAnimationSpec = tween(300),
            decayAnimationSpec = exponentialDecay()
        )
    }

    val anchors = remember(anchorWidthPx) {
        DraggableAnchors {
            DragValue.Resting at 0f
            DragValue.Revealed at anchorWidthPx
        }
    }

    SideEffect {
        state.updateAnchors(anchors)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(72.dp)
    ) {
        // Action Button
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .width(anchorWidth)
                .fillMaxHeight(),
            contentAlignment = Alignment.Center
        ) {
            IconButton(
                onClick = {
                    onTogglePin(langCode)
                    scope.launch { state.animateTo(DragValue.Resting) }
                },
                modifier = Modifier
                    .size(48.dp)
                    .background(
                        MaterialTheme.colorScheme.primaryContainer,
                        CircleShape
                    )
            ) {
                Icon(
                    Icons.Default.PushPin,
                    contentDescription = if (isPinned) "Unpin" else "Pin",
                    tint = if (isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                )
            }
        }

        // Content
        Card(
            shape = RoundedCornerShape(32.dp),
            modifier = Modifier
                .fillMaxSize()
                .offset {
                    IntOffset(
                        try { state.requireOffset().roundToInt() } catch (e: Exception) { 0 },
                        0
                    )
                }
                .anchoredDraggable(state, Orientation.Horizontal)
                .clickable { onSelect() },
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f)
            )
        ) {
            ListItem(
                headlineContent = { Text(getLanguageName(langCode)) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
            )
        }
    }
}

val CircleShape = RoundedCornerShape(50)

@Composable
fun LanguageSelectionRow(
    sourceLang: String,
    targetLang: String,
    onSelectClick: (Boolean) -> Unit,
    onSwapClick: () -> Unit
) {
    var sourceX by remember { mutableStateOf(0f) }
    var targetX by remember { mutableStateOf(0f) }
    
    val sourceOffset = remember { Animatable(0f) }
    val targetOffset = remember { Animatable(0f) }
    
    var visualSourceLang by remember { mutableStateOf(sourceLang) }
    var visualTargetLang by remember { mutableStateOf(targetLang) }

    LaunchedEffect(sourceLang, targetLang) {
        if (sourceLang == visualTargetLang && targetLang == visualSourceLang && sourceX != 0f && targetX != 0f) {
            val travelDistance = targetX - sourceX
            
            sourceOffset.snapTo(travelDistance)
            targetOffset.snapTo(-travelDistance)
            
            visualSourceLang = sourceLang
            visualTargetLang = targetLang

            launch { sourceOffset.animateTo(0f, animationSpec = tween(300)) }
            launch { targetOffset.animateTo(0f, animationSpec = tween(300)) }
        } else {
            visualSourceLang = sourceLang
            visualTargetLang = targetLang
            sourceOffset.snapTo(0f)
            targetOffset.snapTo(0f)
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .onGloballyPositioned { coordinates ->
                    sourceX = coordinates.localToWindow(androidx.compose.ui.geometry.Offset.Zero).x
                }
                .offset { IntOffset(sourceOffset.value.roundToInt(), 0) },
            contentAlignment = Alignment.CenterStart
        ) {
            FilledTonalButton(
                onClick = { onSelectClick(true) },
                shape = RoundedCornerShape(22.dp)
            ) {
                Text(getLanguageName(visualSourceLang), maxLines = 1)
            }
        }
        
        IconButton(onClick = onSwapClick) {
            Icon(Icons.Default.SwapHoriz, contentDescription = "Swap languages")
        }
        
        Box(
            modifier = Modifier
                .weight(1f)
                .onGloballyPositioned { coordinates ->
                    targetX = coordinates.localToWindow(androidx.compose.ui.geometry.Offset.Zero).x
                }
                .offset { IntOffset(targetOffset.value.roundToInt(), 0) },
            contentAlignment = Alignment.CenterStart
        ) {
            FilledTonalButton(
                onClick = { onSelectClick(false) },
                shape = RoundedCornerShape(22.dp)
            ) {
                Text(getLanguageName(visualTargetLang), maxLines = 1)
            }
        }
    }
}

fun getLanguageName(code: String): String {
    return Locale.forLanguageTag(code).displayLanguage
}

@Composable
fun DownloadProgressPopup(
    percent: Int
) {
    Dialog(onDismissRequest = {}) {
        Surface(
            shape = RoundedCornerShape(32.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.padding(16.dp)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "Downloading required files",
                    style = MaterialTheme.typography.titleLarge
                )
                
                LinearProgressIndicator(
                    progress = { percent / 100f },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(text = "$percent%")
            }
        }
    }
}

@Composable
fun DownloadRequiredPopup(
    language: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    Dialog(onDismissRequest = onCancel) {
        Surface(
            shape = RoundedCornerShape(32.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.padding(16.dp)
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "The required model for ${getLanguageName(language)} hasn't been downloaded",
                    style = MaterialTheme.typography.bodyLarge
                )
                
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onCancel) {
                        Text("Cancel")
                    }
                    Button(onClick = onConfirm) {
                        Text("Download")
                    }
                }
            }
        }
    }
}
