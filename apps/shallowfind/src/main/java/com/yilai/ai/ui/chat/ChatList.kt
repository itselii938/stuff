package com.yilai.ai.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yilai.ai.bluetooth.LMStudioBleClient
import com.yilai.ai.ui.ChatMessage
import com.yilai.ai.ui.components.BrandMark
import com.yilai.ai.ui.components.PulsingDots
import kotlinx.coroutines.launch

@Composable
fun ChatList(
    messages: List<ChatMessage>,
    isGenerating: Boolean,
    modifier: Modifier = Modifier,
    isTypingNextBubble: Boolean = false,
    aiOutputStarted: Boolean = false,
    thinking: String = "",
    connectionState: LMStudioBleClient.ConnectionStatus = LMStudioBleClient.ConnectionStatus.READY,
    isTempChat: Boolean = false,
    textingMode: Boolean = false,
    greeting: String = "Start a chat.",
    needsLocalModel: Boolean = false,
    onOpenSettings: () -> Unit = {},
    onRegenerate: () -> Unit = {},
    topContentPadding: androidx.compose.ui.unit.Dp = 12.dp,
    bottomContentPadding: androidx.compose.ui.unit.Dp = 12.dp,
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    // Track whether user is near the bottom so we don't hijack manual upward reading
    val isAtBottom by remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val total = layoutInfo.totalItemsCount
            if (total == 0) true
            else {
                val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()
                lastVisible != null && lastVisible.index >= total - 2
            }
        }
    }

    // Scroll when a new message is added or when typing indicator appears
    LaunchedEffect(messages.size, isTypingNextBubble) {
        val total = listState.layoutInfo.totalItemsCount
        if (total > 0) {
            listState.animateScrollToItem(total - 1)
        }
    }

    // While tokens stream in, keep the bottom pinned softly if user hasn't scrolled away
    val lastContentLen = messages.lastOrNull()?.content?.length ?: 0
    val thinkingLen = thinking.length
    LaunchedEffect(lastContentLen, thinkingLen) {
        if (messages.isNotEmpty() && isGenerating && isAtBottom) {
            val targetIdx = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
            listState.scrollToItem(targetIdx, scrollOffset = Int.MAX_VALUE)
        }
    }

    if (messages.isEmpty()) {
        EmptyChatHero(
            connectionState = connectionState,
            isTempChat = isTempChat,
            textingMode = textingMode,
            greeting = greeting,
            needsLocalModel = needsLocalModel,
            onOpenSettings = onOpenSettings,
            modifier = modifier,
        )
    } else {
        Box(modifier = modifier.fillMaxSize()) {
            val lastAssistantIndex = messages.indexOfLast { it.isAssistant }
            val lastNonErrorIndex = messages.indexOfLast { !it.isError }
            val showTypingIndicator = if (textingMode) {
                (isGenerating && aiOutputStarted && messages.lastOrNull()?.isAssistant == false) || isTypingNextBubble
            } else {
                (isGenerating && messages.lastOrNull()?.isAssistant == false) || isTypingNextBubble
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = if (textingMode) 12.dp else 16.dp,
                    end = if (textingMode) 12.dp else 16.dp,
                    top = topContentPadding,
                    bottom = bottomContentPadding,
                ),
                verticalArrangement = Arrangement.spacedBy(if (textingMode) 4.dp else 16.dp),
            ) {
                itemsIndexed(messages, key = { _, msg -> msg.id }) { index, message ->
                    val prev = messages.getOrNull(index - 1)
                    val next = messages.getOrNull(index + 1)
                    val isFirstInGroup = prev == null || prev.isAssistant != message.isAssistant || prev.isError != message.isError
                    val isLastInGroup = next == null || next.isAssistant != message.isAssistant || next.isError != message.isError
                    if (textingMode && index > 0 && isFirstInGroup) {
                        Spacer(Modifier.height(8.dp))
                    }
                    ChatBubble(
                        message = message,
                        isLastAssistant = index == lastAssistantIndex,
                        isGenerating = isGenerating,
                        textingMode = textingMode,
                        isFirstInGroup = isFirstInGroup,
                        isLastInGroup = isLastInGroup && !(message.isAssistant && isTypingNextBubble && index == lastAssistantIndex),
                        showReceipt = textingMode && !message.isAssistant && !message.isError && index == lastNonErrorIndex,
                        isTempChat = isTempChat,
                        onRegenerate = onRegenerate,
                    )
                }

                if (showTypingIndicator) {
                    item(key = "generating_indicator") {
                        if (thinking.isNotEmpty() && !textingMode) {
                            ThinkingBubble(
                                reasoning = thinking,
                                isLive = true,
                            )
                        } else if (textingMode || isTypingNextBubble) {
                            TextingTypingBubble(isTempChat = isTempChat)
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                BrandMark(
                                    size = 24.dp,
                                    circular = false,
                                    isTempChat = isTempChat,
                                )
                                PulsingDots()
                            }
                        }
                    }
                }
            }

            // Floating "Scroll to bottom" button
            AnimatedVisibility(
                visible = !isAtBottom && messages.size > 1,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = bottomContentPadding),
            ) {
                com.yilai.stuff.core.StuffGlassIconButton(
                    icon = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "Scroll to bottom",
                    size = 42.dp,
                    onClick = {
                        scope.launch {
                            val total = listState.layoutInfo.totalItemsCount
                            if (total > 0) listState.animateScrollToItem(total - 1)
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun TextingTypingBubble(
    isTempChat: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 4.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        BrandMark(
            size = 26.dp,
            circular = true,
            isTempChat = isTempChat,
        )
        Surface(
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomEnd = 18.dp,
                bottomStart = 4.dp,
            ),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Box(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                PulsingDots()
            }
        }
    }
}
