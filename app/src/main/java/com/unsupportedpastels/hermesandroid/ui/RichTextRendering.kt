package com.unsupportedpastels.hermesandroid.ui

import android.annotation.SuppressLint
import android.util.Base64
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

/** Fenced blocks that need a real renderer instead of a monospace pre block. */
internal enum class RichTextMode { Mermaid, Math }

internal fun richTextMode(language: String?): RichTextMode? = when (language?.trim()?.lowercase()) {
    "mermaid" -> RichTextMode.Mermaid
    "math", "latex", "katex", "tex" -> RichTextMode.Math
    else -> null
}

/**
 * Renders a Mermaid diagram or a TeX expression offline.
 *
 * Both libraries ship as assets, so rendering never touches the network, and
 * the JS bridge only reports a height — the page has no other channel to the
 * app. A source the library refuses to parse falls back to the raw text inside
 * the same frame, so a broken diagram degrades to text, never to a blank box.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun RichTextBlock(
    source: String,
    mode: RichTextMode,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val textColor = MaterialTheme.colorScheme.onSurface.toArgb()
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    val surfaceColor = MaterialTheme.colorScheme.surfaceVariant.toArgb()
    val accentColor = MaterialTheme.colorScheme.primary.toArgb()
    var heightPx by remember(source, mode) { mutableIntStateOf(0) }
    val bridge = remember { HeightBridge { px -> heightPx = px } }
    val html = remember(source, mode, textColor, mutedColor, surfaceColor, accentColor) {
        richTextHtml(
            source = source,
            mode = mode,
            textColorArgb = textColor,
            mutedColorArgb = mutedColor,
            surfaceColorArgb = surfaceColor,
            accentColorArgb = accentColor,
        )
    }
    val resolvedHeight = with(density) { heightPx.toDp() }.coerceAtLeast(MIN_HEIGHT_DP)

    AndroidView(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .height(resolvedHeight),
        factory = { context ->
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                settings.blockNetworkLoads = true
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
                addJavascriptInterface(bridge, HEIGHT_BRIDGE)
                tag = html
                loadDataWithBaseURL(ASSET_BASE_URL, html, "text/html", "utf-8", null)
            }
        },
        update = { webView ->
            // Source or theme changed: reload rather than patch the live page.
            if (webView.tag != html) {
                webView.tag = html
                webView.loadDataWithBaseURL(ASSET_BASE_URL, html, "text/html", "utf-8", null)
            }
        },
        onRelease = { webView ->
            // Long transcripts recycle items constantly; a WebView left alive
            // keeps a renderer process per diagram.
            webView.removeJavascriptInterface(HEIGHT_BRIDGE)
            webView.destroy()
        },
    )
}

private const val HEIGHT_BRIDGE = "HermesRichText"
private const val ASSET_BASE_URL = "file:///android_asset/richtext/"
private val MIN_HEIGHT_DP = 48.dp

private class HeightBridge(private val onHeight: (Int) -> Unit) {
    @JavascriptInterface
    fun resize(heightCssPx: Int) {
        onHeight(heightCssPx.coerceIn(0, MAX_REPORTED_HEIGHT_PX))
    }

    private companion object {
        const val MAX_REPORTED_HEIGHT_PX = 20_000
    }
}

private fun argbHex(argb: Int): String = (argb.toLong() and 0xFFFFFFFFL).toString(16).padStart(8, '0')

private fun richTextHtml(
    source: String,
    mode: RichTextMode,
    textColorArgb: Int,
    mutedColorArgb: Int,
    surfaceColorArgb: Int,
    accentColorArgb: Int,
): String {
    val encoded = Base64.encodeToString(
        com.unsupportedpastels.mercury.core.watch.WatchTagParser.strip(source)
            .toByteArray(Charsets.UTF_8),
        Base64.NO_WRAP,
    )
    val body = when (mode) {
        RichTextMode.Mermaid -> """
            <div id="out" class="diagram"></div>
            <script src="mermaid.min.js"></script>
            <script>
              mermaid.initialize({
                startOnLoad: false,
                securityLevel: 'strict',
                theme: 'base',
                themeVariables: {
                  background: 'transparent',
                  primaryColor: cssVar('--surface'),
                  primaryTextColor: cssVar('--fg'),
                  primaryBorderColor: cssVar('--accent'),
                  lineColor: cssVar('--accent'),
                  secondaryColor: cssVar('--surface'),
                  tertiaryColor: 'transparent',
                  fontSize: '14px'
                },
                fontFamily: 'sans-serif'
              });
              const mermaidSource = decodeSource();
              if (!mermaidSource.trim()) {
                renderFallback('');
              } else {
                mermaid.render('diagram', mermaidSource).then(({ svg }) => {
                  document.getElementById('out').innerHTML = svg;
                  report();
                }).catch(() => renderFallback(mermaidSource));
              }
            </script>
        """.trimIndent()
        RichTextMode.Math -> """
            <div id="out" class="math"></div>
            <script src="katex.min.js"></script>
            <script>
              const mathSource = decodeSource();
              if (mathSource.trim()) {
                katex.render(mathSource, document.getElementById('out'), {
                  displayMode: true,
                  throwOnError: false,
                  trust: false
                });
              }
              report();
            </script>
        """.trimIndent()
    }
    return """
        <!doctype html>
        <html>
        <head>
          <meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1">
          <link rel="stylesheet" href="katex.min.css">
          <style>
            :root {
              --fg: #${argbHex(textColorArgb)};
              --muted: #${argbHex(mutedColorArgb)};
              --surface: #${argbHex(surfaceColorArgb)};
              --accent: #${argbHex(accentColorArgb)};
            }
            html, body {
              margin: 0;
              padding: 10px 12px;
              background: transparent;
              color: var(--fg);
              font-family: sans-serif;
              font-size: 14px;
              overflow: hidden;
              -webkit-text-size-adjust: 100%;
            }
            .diagram svg { max-width: 100% !important; height: auto !important; }
            .math { text-align: center; overflow-x: auto; }
            pre.fallback {
              margin: 0;
              white-space: pre-wrap;
              word-break: break-word;
              font-family: monospace;
              font-size: 12px;
              color: var(--muted);
            }
          </style>
          <script>
            const PAYLOAD = "$encoded";
            function decodeSource() {
              const bytes = Uint8Array.from(atob(PAYLOAD), c => c.charCodeAt(0));
              return new TextDecoder().decode(bytes);
            }
            function cssVar(name) {
              return getComputedStyle(document.documentElement).getPropertyValue(name).trim();
            }
            function renderFallback(text) {
              const pre = document.createElement('pre');
              pre.className = 'fallback';
              pre.textContent = text;
              document.getElementById('out').replaceChildren(pre);
              report();
            }
            let lastReported = -1;
            function report() {
              const height = Math.ceil(document.body.getBoundingClientRect().height);
              if (Math.abs(height - lastReported) < 2) return;
              lastReported = height;
              window.$HEIGHT_BRIDGE.resize(height + 2);
            }
            new ResizeObserver(report).observe(document.body);
            window.addEventListener('load', report);
            setTimeout(report, 60);
            setTimeout(report, 400);
          </script>
        </head>
        <body>
        $body
        </body>
        </html>
    """.trimIndent()
}
