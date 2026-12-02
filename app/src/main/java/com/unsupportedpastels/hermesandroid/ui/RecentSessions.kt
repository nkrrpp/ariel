package com.unsupportedpastels.hermesandroid.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.dropUnlessResumed
import com.unsupportedpastels.ariel.ui.SessionListScreen
import com.unsupportedpastels.ariel.ui.SessionListState
import com.unsupportedpastels.ariel.ui.sessionRowState
import com.unsupportedpastels.hermesandroid.app.DurableSessionId
import com.unsupportedpastels.hermesandroid.app.ProjectSummary
import com.unsupportedpastels.hermesandroid.gateway.AuthenticationState
import com.unsupportedpastels.hermesandroid.gateway.ConnectionState
import com.unsupportedpastels.hermesandroid.gateway.HermesGatewaySnapshot
import com.unsupportedpastels.hermesandroid.gateway.RuntimeAccess
import com.unsupportedpastels.hermesandroid.theme.LocalHermesSemanticColors
import kotlinx.coroutines.delay

@Composable
internal fun RecentSessionsScreen(
    snapshot: HermesGatewaySnapshot,
    projects: List<ProjectSummary>,
    showBack: Boolean,
    onBack: () -> Unit,
    onLoad: () -> Unit,
    onLoadMore: () -> Unit,
    onRefreshWorkingPresence: () -> Unit = {},
    onSessionSelected: (DurableSessionId) -> Unit,
    clock: () -> Long = System::currentTimeMillis,
) {
    val nowMillis = rememberSessionRecencyTime(clock)
    val semanticColors = LocalHermesSemanticColors.current
    val state = snapshot.recentSessions
    val projectBySessionId = buildMap {
        snapshot.projectSessions.forEach { (projectId, sessions) ->
            sessions.forEach { session -> put(session.id, projectId) }
        }
    }
    val projectById = projects.associateBy(ProjectSummary::id)
    val sessions = state.sessions.map { session ->
        val projectId = session.projectId
            ?: projectBySessionId[session.id]
            ?: projectForSessionWorkspace(session, projects)?.id
        val projectSession = projectId?.let { id ->
            snapshot.projectSessions[id]?.firstOrNull { it.id == session.id }
        }
        session.copy(
            projectId = projectId,
            workspacePath = session.workspacePath ?: projectSession?.workspacePath,
        )
    }
    val activeControllerSessionIds = snapshot.activeRuntimes
        .filter { it.access == RuntimeAccess.Controller }
        .mapNotNull { it.durableSessionId }
        .toSet()
    val activeWorkingSessionIds = snapshot.activeWorkingSessionIds

    // Same silent presence poll as Home so the full list stays live.
    LaunchedEffect(snapshot.connectionState, snapshot.authenticationState) {
        if (snapshot.connectionState != ConnectionState.Connected ||
            snapshot.authenticationState !in setOf(
                AuthenticationState.Authenticated,
                AuthenticationState.NotRequired,
            )
        ) {
            return@LaunchedEffect
        }
        onRefreshWorkingPresence()
        while (true) {
            delay(WORKING_PRESENCE_POLL_MILLIS)
            onRefreshWorkingPresence()
        }
    }

    LaunchedEffect(snapshot.selectedProfile, snapshot.authenticationState) {
        if (snapshot.authenticationState in setOf(
                AuthenticationState.Authenticated,
                AuthenticationState.NotRequired,
            )
        ) onLoad()
    }

    // The list, its paging trigger and its empty/loading states all live in :shared:ariel-ui.
    val rows = sessions.map { session ->
        val projectLabel = session.projectId
            ?.let(projectById::get)
            ?.label
            ?: session.projectId?.value
            ?: "No project"
        sessionRowState(
            session = session,
            // All-project rows must identify the project even when a profile is present.
            ownerLabel = projectLabel,
            isWorking = session.id in activeWorkingSessionIds,
            // Completion-unread state is owned by the project inbox, not this snapshot.
            isUnreadComplete = false,
            nowMillis = nowMillis,
            isCurrentController = session.id in activeControllerSessionIds,
        )
    }

    val guardedBack = dropUnlessResumed { onBack() }
    SessionListScreen(
        state = SessionListState(
            rows = rows,
            totalCount = state.total,
            isLoading = state.isLoading,
            isLoadingMore = state.isLoadingMore,
            error = state.error,
            hasMore = state.hasMore,
        ),
        onRowClick = { id -> onSessionSelected(DurableSessionId(id)) },
        onBack = if (showBack) guardedBack else null,
        onRetry = onLoad,
        onLoadMore = onLoadMore,
        activeColor = semanticColors.active,
        completedColor = semanticColors.completed,
    )
}
