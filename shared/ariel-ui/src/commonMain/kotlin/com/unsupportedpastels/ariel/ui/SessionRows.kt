package com.unsupportedpastels.ariel.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.unsupportedpastels.ariel.ui.model.SessionSummary
import com.unsupportedpastels.ariel.ui.model.validProjectWorkspacePath

/** Pulse period for the running indicator; the phone's instrumentation test asserts this value. */
public const val SESSION_STATUS_PULSE_MILLIS: Int = 900

/** Current pulse alpha, published on the dot so tests can watch the animation. */
public val SessionStatusPulseAlpha: SemanticsPropertyKey<Float> =
    SemanticsPropertyKey("SessionStatusPulseAlpha")

public var SemanticsPropertyReceiver.sessionStatusPulseAlpha by SessionStatusPulseAlpha

/**
 * Everything one session row needs, already resolved to strings. The same state is built
 * on the phone (from the gateway snapshot) and on the desktop (from its own store), so the
 * row layout below is drawn from identical inputs.
 */
public data class SessionRowState(
    public val key: String,
    public val ownerLabel: String,
    public val title: String,
    public val preview: String? = null,
    public val metadata: String? = null,
    public val workspaceLabel: String? = null,
    public val workspaceMissing: Boolean = false,
    public val recencyLabel: String? = null,
    public val isWorking: Boolean = false,
    public val isUnreadComplete: Boolean = false,
    public val isDraft: Boolean = false,
    public val isCurrentController: Boolean = false,
)

/** Server timestamps are epoch seconds; the label is the only place that turns them into text. */
public fun sessionRecencyLabel(epochSeconds: Double, nowMillis: Long): String {
    val elapsed = nowMillis - (epochSeconds * 1_000.0).toLong()
    val minutes = elapsed / 60_000L
    return when {
        minutes < 1L -> "0 min. ago"
        minutes < 60L -> "$minutes min. ago"
        minutes < 60L * 24L -> "${minutes / 60L} hr. ago"
        minutes < 60L * 24L * 7L -> {
            val days = minutes / (60L * 24L)
            if (days == 1L) "1 day ago" else "$days days ago"
        }
        else -> {
            val weeks = minutes / (60L * 24L * 7L)
            if (weeks == 1L) "1 week ago" else "$weeks weeks ago"
        }
    }
}

/** Resolves one [SessionSummary] into the row state the shared layout renders. */
public fun sessionRowState(
    session: SessionSummary,
    ownerLabel: String,
    isWorking: Boolean,
    isUnreadComplete: Boolean,
    nowMillis: Long,
    isCurrentController: Boolean = false,
): SessionRowState {
    val workspace = validProjectWorkspacePath(session.workspacePath)
    val metadata = listOfNotNull(
        session.model?.trim()?.takeIf(String::isNotEmpty),
        session.messageCount?.let { count -> "$count ${if (count == 1) "message" else "messages"}" },
    ).joinToString(" · ")
    return SessionRowState(
        key = session.id.value,
        ownerLabel = ownerLabel,
        title = session.title,
        preview = session.preview?.trim()?.takeIf(String::isNotEmpty),
        metadata = metadata.ifEmpty { null },
        workspaceLabel = workspace ?: "No workspace",
        workspaceMissing = workspace == null,
        recencyLabel = session.lastActiveEpochSeconds?.let { sessionRecencyLabel(it, nowMillis) },
        isWorking = isWorking,
        isUnreadComplete = isUnreadComplete,
        isDraft = session.isLocalDraft,
        isCurrentController = isCurrentController,
    )
}

@Composable
public fun SessionRow(
    state: SessionRowState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    completedColor: Color = MaterialTheme.colorScheme.tertiary,
) {
    val rowDescription = buildString {
        append("Session ${state.title}, ${state.workspaceLabel}")
        if (state.isWorking) append(", running")
        if (state.isUnreadComplete) append(", completed unread")
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(
                if (state.isCurrentController) activeColor.copy(alpha = 0.10f) else Color.Transparent,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .semantics {
                contentDescription = rowDescription
                if (state.isCurrentController) stateDescription = "Current controller session"
            },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier.padding(top = 5.dp),
            contentAlignment = Alignment.Center,
        ) {
            when {
                state.isWorking -> PulsingSessionStatusIndicator(
                    color = activeColor,
                    contentDescription = "${state.title} is running",
                    size = 10.dp,
                )
                state.isUnreadComplete -> Box(
                    modifier = Modifier
                        .size(10.dp)
                        .background(completedColor, CircleShape)
                        .semantics { contentDescription = "${state.title} completed; unread" },
                )
                else -> Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant, CircleShape),
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    state.ownerLabel,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelMedium,
                )
                state.recencyLabel?.let { recency ->
                    Text(
                        recency,
                        maxLines = 1,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.semantics {
                            contentDescription = "Last active time available"
                        },
                    )
                }
            }
            Text(
                state.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium,
            )
            state.preview?.let { preview ->
                Text(
                    preview,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            val metadata = state.metadata
            if (metadata != null) {
                Text(
                    metadata,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelMedium,
                )
            } else {
                Text(
                    state.workspaceLabel.orEmpty(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (state.workspaceMissing) {
                        MaterialTheme.colorScheme.tertiary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (state.isDraft) {
                Text("Draft", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun PulsingSessionStatusIndicator(
    color: Color,
    contentDescription: String,
    size: Dp = 14.dp,
) {
    val pulse = rememberInfiniteTransition(label = "Session running pulse")
    val alpha by pulse.animateFloat(
        initialValue = 1f,
        targetValue = 0.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = SESSION_STATUS_PULSE_MILLIS, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "Session running indicator alpha",
    )
    Box(
        modifier = Modifier
            .size(size)
            .alpha(alpha)
            .background(color, CircleShape)
            .semantics {
                this.contentDescription = contentDescription
                sessionStatusPulseAlpha = alpha
            },
    )
}
