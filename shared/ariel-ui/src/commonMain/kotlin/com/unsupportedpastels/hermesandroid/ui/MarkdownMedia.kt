package com.unsupportedpastels.hermesandroid.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import com.unsupportedpastels.hermesandroid.files.ManagedVideoMedia

// 이미지·영상은 플랫폼 API(비트맵 디코딩, 미디어 재생)를 타므로 화면 코드와 함께 옮기지 않는다.
// 공유 화면은 이 슬롯만 호출하고, 실제 렌더러는 앱/데스크톱이 테마 루트에서 주입한다.
public class MarkdownMediaRenderers(
    public val image: @Composable (
        source: String,
        loadManagedImage: (suspend (String) -> ByteArray)?,
    ) -> Unit = { _, _ -> },
    public val video: @Composable (
        source: String,
        onLoadManagedVideo: (suspend (String) -> Result<ManagedVideoMedia>)?,
        onPeekManagedVideo: (suspend (String) -> ManagedVideoMedia?)?,
    ) -> Unit = { _, _, _ -> },
)

public val LocalMarkdownMediaRenderers: ProvidableCompositionLocal<MarkdownMediaRenderers> =
    staticCompositionLocalOf { MarkdownMediaRenderers() }
