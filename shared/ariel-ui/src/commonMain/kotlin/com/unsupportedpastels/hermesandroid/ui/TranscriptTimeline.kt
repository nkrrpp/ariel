package com.unsupportedpastels.hermesandroid.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.unsupportedpastels.hermesandroid.files.ManagedVideoMedia
import com.unsupportedpastels.hermesandroid.gateway.ChatMessageRole
import com.unsupportedpastels.hermesandroid.gateway.ChatSessionSnapshot

/**
 * 전사 타임라인의 읽기 경로: 접힌 턴 → 도구 행 → 사용자 말풍선 → 어시스턴트 마크다운.
 *
 * 주석 달기·인용·점프 버튼은 화면(안드로이드)이 자기 상태로 얹는다. 여기에는 두 플랫폼이
 * 공유할 수 있는 렌더링만 둔다 — 데스크톱이 먼저 이걸 쓰고, 안드로이드 화면도 같은 경로로
 * 옮겨온다.
 */
@Composable
public fun TranscriptTimeline(
    chat: ChatSessionSnapshot,
    sessionKey: String,
    modifier: Modifier = Modifier,
    turnActive: Boolean = chat.isSending,
    listState: LazyListState = rememberLazyListState(),
    onLoadManagedImage: suspend (String) -> ByteArray,
    loadManagedVideo: (suspend (String) -> Result<ManagedVideoMedia>)? = null,
    peekManagedVideo: (suspend (String) -> ManagedVideoMedia?)? = null,
    /** 그 메시지에서 이미 주석이 달린 블록 인덱스 — 폰은 주석을, 데스크톱은 비워 둔다. */
    annotatedBlockIndices: (messageKey: String) -> Set<Int> = { emptySet() },
    onBlockTap: ((messageKey: String, blockIndex: Int, quote: String) -> Unit)? = null,
    onBlockQuote: ((messageKey: String, blockIndex: Int, quote: String) -> Unit)? = null,
    /** 목록 끝에 덧붙이는 항목(폰의 실행 상태 카드 등). */
    footer: (LazyListScope.() -> Unit)? = null,
) {
    val entries = remember(chat.messages, turnActive) {
        foldTranscriptTurns(chat.messages.collapseRepeatedReplies(), turnActive)
    }
    LazyColumn(
        state = listState,
        modifier = modifier.testTag("Session timeline"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(items = entries, key = { entry -> foldedEntryKey(entry, chat) }) { entry ->
            if (entry is FoldedEntry.TurnActivity) {
                TurnActivityGroup(
                    entry = entry,
                    expanded = true,
                    onToggle = {},
                    sessionKey = sessionKey,
                    loadManagedImage = onLoadManagedImage,
                    loadManagedVideo = loadManagedVideo,
                    peekManagedVideo = peekManagedVideo,
                    showHeader = false,
                    showReasoning = false,
                )
                return@items
            }
            entry as FoldedEntry.Single
            val message = entry.message
            val renderedText = message.text.ifEmpty { if (message.isStreaming) "…" else "" }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (message.role == ChatMessageRole.System) {
                    Text(
                        "System",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                when {
                    message.role == ChatMessageRole.Tool -> {
                        var expanded by rememberSaveable(sessionKey, foldedEntryKey(entry, chat)) {
                            mutableStateOf(false)
                        }
                        ToolMessageBlock(
                            text = renderedText,
                            expanded = expanded,
                            onToggle = { expanded = !expanded },
                            loadManagedImage = onLoadManagedImage,
                            loadManagedVideo = loadManagedVideo,
                            peekManagedVideo = peekManagedVideo,
                        )
                    }
                    message.role == ChatMessageRole.User -> {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.TopEnd,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(
                                    topStart = 18.dp,
                                    topEnd = 18.dp,
                                    bottomEnd = 4.dp,
                                    bottomStart = 18.dp,
                                ),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier
                                    .padding(start = 48.dp)
                                    .width(IntrinsicSize.Max),
                            ) {
                                MarkdownMessage(
                                    renderedText,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    loadManagedImage = onLoadManagedImage,
                                    loadManagedVideo = loadManagedVideo,
                                    peekManagedVideo = peekManagedVideo,
                                )
                            }
                        }
                    }
                    message.role == ChatMessageRole.Assistant && message.isStreaming -> {
                        // 아직 닫히지 않은 블록은 파싱하면 깨지므로, 완결된 접두부만 마크다운으로
                        // 그리고 나머지는 평문으로 흘린다.
                        val stableLength = remember(renderedText) {
                            stableMarkdownPrefixLength(renderedText)
                        }
                        if (stableLength > 0) {
                            MarkdownMessage(
                                renderedText.substring(0, stableLength),
                                loadManagedImage = onLoadManagedImage,
                                loadManagedVideo = loadManagedVideo,
                                peekManagedVideo = peekManagedVideo,
                            )
                        }
                        val streamingTail = renderedText.substring(stableLength)
                        if (streamingTail.isNotEmpty()) {
                            Text(
                                streamingTail,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.testTag("Streaming assistant text"),
                            )
                        }
                    }
                    else -> {
                        val messageKey = foldedEntryKey(entry, chat)
                        MarkdownMessage(
                            renderedText,
                            loadManagedImage = onLoadManagedImage,
                            loadManagedVideo = loadManagedVideo,
                            peekManagedVideo = peekManagedVideo,
                            annotatedBlocks = annotatedBlockIndices(messageKey),
                            onBlockTap = onBlockTap?.let { tap ->
                                { blockIndex, quote -> tap(messageKey, blockIndex, quote) }
                            },
                            onBlockQuote = onBlockQuote?.let { quoteHandler ->
                                { blockIndex, quote -> quoteHandler(messageKey, blockIndex, quote) }
                            },
                        )
                    }
                }
            }
        }
        footer?.invoke(this)
    }
}