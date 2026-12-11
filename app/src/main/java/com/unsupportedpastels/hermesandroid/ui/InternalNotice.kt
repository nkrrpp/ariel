package com.unsupportedpastels.hermesandroid.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.unsupportedpastels.mercury.core.transcript.InternalCompletionNotice

/**
 * An internal notice (a background process that ended, a finished delegation) as one quiet line: a
 * glyph saying which kind it is, a one-line summary, and the envelope itself behind a tap.
 *
 * The gateway writes these into the session as `user` rows, so without this they read as something
 * the person typed. They are not: they are the host telling the session a job ended. The full text
 * stays available because it carries the exit code, the command and the child's result.
 */
@Composable
internal fun InternalNoticeRow(text: String, modifier: Modifier = Modifier) {
    var expanded by rememberSaveable(text.hashCode()) { mutableStateOf(false) }
    val kind = noticeKind(text)
    val summary = noticeSummary(text)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .clickable { expanded = !expanded }
            .padding(vertical = 4.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = "${kind.label}, $summary, ${if (expanded) "expanded" else "collapsed"}"
            },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = kind.glyph,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = summary,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
            Text(
                text = if (expanded) "▴" else "▾",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (expanded) {
            SelectionContainer {
                Text(
                    text = text,
                    modifier = Modifier.padding(top = 6.dp, start = 20.dp),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                )
            }
        }
    }
}

private enum class NoticeKind(val glyph: String, val label: String) {
    Process("⚙", "백그라운드 작업"),
    Delegation("⑂", "서브에이전트"),
    Other("•", "알림"),
}

private fun noticeKind(text: String): NoticeKind = when {
    text.startsWith("[ASYNC DELEGATION") -> NoticeKind.Delegation
    text.startsWith("[IMPORTANT: Background process") -> NoticeKind.Process
    text.startsWith("[auto-route]") -> NoticeKind.Other
    else -> NoticeKind.Other
}

/**
 * The one line a collapsed notice shows: what happened, in the words the envelope already used.
 *
 * It reads the first line of the envelope rather than re-deriving state from it, so a wording change
 * on the host side shortens the summary instead of hiding the notice.
 */
private fun noticeSummary(text: String): String {
    val header = text.lineSequence().firstOrNull().orEmpty().trim()

    val short = when {
        header.startsWith("[IMPORTANT: Background process") -> {
            val exited = Regex("""\(exit code (-?\d+|\?)[^)]*\)""").find(header)?.groupValues?.get(1)
            val command = Regex("""Command: (.+)""").find(text)?.groupValues?.get(1)?.trim()
            buildString {
                append("백그라운드 작업 종료")
                if (exited != null) append(" · 종료 코드 $exited")
                if (!command.isNullOrBlank()) append(" · ").append(command.take(48))
            }
        }
        header.startsWith("[ASYNC DELEGATION BATCH COMPLETE") -> {
            val tasks = Regex("""--- [✓✗⚠] TASK \d+/\d+""").findAll(text).count()
            if (tasks > 0) "서브에이전트 완료 · 결과 $tasks" else "서브에이전트 완료"
        }
        header.startsWith("[ASYNC DELEGATION COMPLETE") -> "서브에이전트 완료"
        header.startsWith("[auto-route]") -> "자동 라우팅 · ${header.removePrefix("[auto-route]").trim().take(60)}"
        else -> header.take(80)
    }

    return short.ifBlank { "알림" }
}

/** True when this row is one of the host's own notices rather than something a person typed. */
internal fun isInternalNotice(role: String, text: String, displayKind: String?): Boolean =
    InternalCompletionNotice.isNotice(role, text, displayKind)
