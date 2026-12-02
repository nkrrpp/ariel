package com.unsupportedpastels.ariel.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.unsupportedpastels.hermesandroid.ui.LocalMarkdownMediaRenderers
import com.unsupportedpastels.hermesandroid.ui.MarkdownMediaRenderers
import org.jetbrains.skia.Image as SkiaImage

/**
 * 데스크톱의 마크다운 미디어. 이미지는 Skia 로 디코딩해 그리고, 영상은 아직 재생기를
 * 붙이지 않아 자리만 표시한다(조용히 사라지는 것보다 낫다).
 */
@Composable
internal fun DesktopMarkdownMedia(
    loadManagedImage: suspend (String) -> ByteArray,
    content: @Composable () -> Unit,
) {
    val renderers = MarkdownMediaRenderers(
        image = { source, _ -> DesktopManagedImage(source, loadManagedImage) },
        video = { source, _, _ -> UnsupportedVideo(source) },
    )
    CompositionLocalProvider(LocalMarkdownMediaRenderers provides renderers, content = content)
}

@Composable
private fun DesktopManagedImage(source: String, loadManagedImage: suspend (String) -> ByteArray) {
    var bytes by remember(source) { mutableStateOf<ByteArray?>(null) }
    var failed by remember(source) { mutableStateOf(false) }
    LaunchedEffect(source) {
        failed = false
        bytes = runCatching { loadManagedImage(source) }.getOrNull()
        failed = bytes == null
    }
    val data = bytes
    val bitmap = remember(data) {
        data?.let { runCatching { SkiaImage.makeFromEncoded(it).toComposeImageBitmap() }.getOrNull() }
    }
    when {
        bitmap != null -> Image(
            bitmap = bitmap,
            contentDescription = "Image",
            modifier = Modifier.fillMaxWidth(),
        )
        failed -> Text(
            "이미지를 볼 수 없습니다",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        else -> Text(
            "이미지 불러오는 중…",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun UnsupportedVideo(source: String) {
    Text(
        "영상은 데스크톱에서 아직 지원하지 않습니다 · $source",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
