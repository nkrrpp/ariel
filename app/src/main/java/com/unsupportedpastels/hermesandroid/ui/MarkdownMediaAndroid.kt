package com.unsupportedpastels.hermesandroid.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

// 공유 화면은 미디어 렌더러를 슬롯으로 받는다. 안드로이드 쪽 구현을 한 곳에 모아
// MainActivity 와 테스트가 같은 조립을 쓰게 한다.
internal fun androidMarkdownMediaRenderers(): MarkdownMediaRenderers = MarkdownMediaRenderers(
    image = { source, load -> RemoteMediaImage(source = source, loadManagedImage = load) },
    video = { source, load, peek -> ManagedVideoBlock(
        source = source,
        onLoadManagedVideo = load,
        onPeekManagedVideo = peek,
    ) },
)

@Composable
internal fun ProvideAndroidMarkdownMedia(content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalMarkdownMediaRenderers provides androidMarkdownMediaRenderers(),
        content = content,
    )
}
